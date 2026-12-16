package com.example.stroy_app.ui.photos

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import coil.load
import com.example.stroy_app.R
import com.example.stroy_app.StroyApp
import com.example.stroy_app.data.db.PhotoWithContext
import com.example.stroy_app.data.repository.StroyRepository
import com.example.stroy_app.databinding.FragmentListBinding
import com.example.stroy_app.ui.common.RepoVmFactory
import com.example.stroy_app.ui.common.collectFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

data class PhotosState(val data: List<PhotoWithContext> = emptyList(), val loading: Boolean = false, val error: String? = null)

class PhotosViewModel(repo: StroyRepository) : ViewModel() {
    val state = repo.observePhotos()
        .map { PhotosState(data = it) }
        .catch { emit(PhotosState(error = it.message ?: "Ошибка")) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), PhotosState(loading = true))
}

class PhotosFragment : Fragment() {
    private var _binding: FragmentListBinding? = null
    private val binding get() = _binding!!
    private val vm: PhotosViewModel by viewModels { RepoVmFactory((requireActivity().application as StroyApp).repository) }
    private lateinit var adapter: PhotosAdapter
    private var all: List<PhotoWithContext> = emptyList()

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentListBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        adapter = PhotosAdapter()
        val span = if (resources.configuration.screenWidthDp >= 600) 3 else 2
        binding.recycler.layoutManager = GridLayoutManager(requireContext(), span)
        binding.recycler.adapter = adapter
        binding.state.emptyIcon.setImageResource(R.drawable.ic_photos)
        binding.state.emptyText.text = getString(R.string.empty_photos)
        binding.fab.visibility = View.GONE
        binding.searchInput.hint = "Поиск по адресу / услуге"
        binding.searchInput.doAfterTextChanged { applyFilter() }

        collectFlow(vm.state) { st ->
            binding.state.progress.visibility = if (st.loading) View.VISIBLE else View.GONE
            binding.state.errorText.visibility = if (st.error != null) View.VISIBLE else View.GONE
            binding.state.errorText.text = st.error ?: ""
            all = st.data
            applyFilter()
        }
    }

    private fun applyFilter() {
        val q = binding.searchInput.text?.toString()?.trim()?.lowercase().orEmpty()
        val filtered = if (q.isEmpty()) all else all.filter { it.orderAddress.lowercase().contains(q) || it.serviceName.lowercase().contains(q) }
        adapter.submitList(filtered)
        binding.state.emptyContainer.visibility = if (!vm.state.value.loading && vm.state.value.error == null && filtered.isEmpty()) View.VISIBLE else View.GONE
    }

    override fun onDestroyView() { super.onDestroyView(); _binding = null }
}

class PhotosAdapter : ListAdapter<PhotoWithContext, PhotosAdapter.VH>(Diff) {
    object Diff : DiffUtil.ItemCallback<PhotoWithContext>() {
        override fun areItemsTheSame(o: PhotoWithContext, n: PhotoWithContext) = o.id == n.id
        override fun areContentsTheSame(o: PhotoWithContext, n: PhotoWithContext) = o == n
    }
    class VH(v: View) : RecyclerView.ViewHolder(v) {
        val img: ImageView = v.findViewById(R.id.image)
        val title: TextView = v.findViewById(R.id.title)
        val sub: TextView = v.findViewById(R.id.subtitle)
    }
    override fun onCreateViewHolder(p: ViewGroup, vt: Int) = VH(LayoutInflater.from(p.context).inflate(R.layout.item_photo, p, false))
    override fun onBindViewHolder(h: VH, pos: Int) {
        val item = getItem(pos)
        h.title.text = item.serviceName
        h.sub.text = item.orderAddress
        h.img.load(item.filePath) {
            crossfade(true)
            placeholder(R.drawable.ic_photos)
            error(R.drawable.ic_photos)
        }
    }
}
