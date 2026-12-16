package com.example.stroy_app.ui.materials

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.example.stroy_app.R
import com.example.stroy_app.StroyApp
import com.example.stroy_app.data.db.MaterialEntity
import com.example.stroy_app.data.repository.StroyRepository
import com.example.stroy_app.databinding.DialogMaterialBinding
import com.example.stroy_app.databinding.FragmentListBinding
import com.example.stroy_app.ui.common.RepoVmFactory
import com.example.stroy_app.ui.common.collectFlow
import com.example.stroy_app.ui.common.formatMoney
import com.google.android.material.snackbar.Snackbar
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class MaterialsState(val data: List<MaterialEntity> = emptyList(), val loading: Boolean = false, val error: String? = null)

class MaterialsViewModel(private val repo: StroyRepository) : ViewModel() {
    val state = repo.observeMaterials()
        .map { MaterialsState(data = it) }
        .catch { emit(MaterialsState(error = it.message ?: "Ошибка")) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), MaterialsState(loading = true))

    fun save(id: Int?, name: String, unit: String, price: Double, stock: Int, onDone: () -> Unit, onError: (String) -> Unit) {
        viewModelScope.launch { try { repo.saveMaterial(id, name, unit, price, stock); onDone() } catch (e: Exception) { onError(e.message ?: "Ошибка сохранения") } }
    }
    fun delete(id: Int, onError: (String) -> Unit) { viewModelScope.launch { try { repo.deleteMaterial(id) } catch (e: Exception) { onError(e.message ?: "Нельзя удалить: материал используется") } } }
}

class MaterialsFragment : Fragment() {
    private var _binding: FragmentListBinding? = null
    private val binding get() = _binding!!
    private val vm: MaterialsViewModel by viewModels { RepoVmFactory((requireActivity().application as StroyApp).repository) }
    private lateinit var adapter: MaterialsAdapter
    private var all: List<MaterialEntity> = emptyList()

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentListBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        adapter = MaterialsAdapter({ showDialog(it) }, { confirmDelete(it) })
        binding.recycler.layoutManager = LinearLayoutManager(requireContext())
        binding.recycler.adapter = adapter
        binding.state.emptyIcon.setImageResource(R.drawable.ic_materials)
        binding.state.emptyText.text = getString(R.string.empty_materials)
        binding.fab.setOnClickListener { showDialog(null) }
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
        val filtered = if (q.isEmpty()) all else all.filter { it.name.lowercase().contains(q) }
        adapter.submitList(filtered)
        binding.state.emptyContainer.visibility = if (!vm.state.value.loading && vm.state.value.error == null && filtered.isEmpty()) View.VISIBLE else View.GONE
    }

    private fun showDialog(existing: MaterialEntity?) {
        val d = DialogMaterialBinding.inflate(layoutInflater)
        existing?.let { d.inputName.setText(it.name); d.inputUnit.setText(it.unit); d.inputPrice.setText(it.price.toString()); d.inputStock.setText(it.stock.toString()) }
        AlertDialog.Builder(requireContext())
            .setTitle(if (existing == null) R.string.new_material else R.string.edit_material)
            .setView(d.root)
            .setNegativeButton(R.string.cancel, null)
            .setPositiveButton(R.string.save) { _, _ ->
                val name = d.inputName.text?.toString()?.trim().orEmpty()
                val unit = d.inputUnit.text?.toString()?.trim().orEmpty()
                val price = d.inputPrice.text?.toString()?.replace(',', '.')?.toDoubleOrNull()
                val stock = d.inputStock.text?.toString()?.toIntOrNull()
                if (name.isEmpty() || unit.isEmpty() || price == null || stock == null) {
                    Snackbar.make(binding.root, R.string.field_required, Snackbar.LENGTH_SHORT).show(); return@setPositiveButton
                }
                vm.save(existing?.id, name, unit, price, stock,
                    { Snackbar.make(binding.root, R.string.saved, Snackbar.LENGTH_SHORT).show() },
                    { Snackbar.make(binding.root, it, Snackbar.LENGTH_LONG).show() })
            }.show()
    }

    private fun confirmDelete(item: MaterialEntity) {
        AlertDialog.Builder(requireContext()).setTitle(R.string.confirm_delete).setMessage(R.string.confirm_delete_message)
            .setNegativeButton(R.string.cancel, null)
            .setPositiveButton(R.string.delete) { _, _ -> vm.delete(item.id) { Snackbar.make(binding.root, it, Snackbar.LENGTH_LONG).show() } }
            .show()
    }

    override fun onDestroyView() { super.onDestroyView(); _binding = null }
}

class MaterialsAdapter(private val onClick: (MaterialEntity) -> Unit, private val onLongClick: (MaterialEntity) -> Unit) :
    ListAdapter<MaterialEntity, MaterialsAdapter.VH>(Diff) {
    object Diff : DiffUtil.ItemCallback<MaterialEntity>() {
        override fun areItemsTheSame(o: MaterialEntity, n: MaterialEntity) = o.id == n.id
        override fun areContentsTheSame(o: MaterialEntity, n: MaterialEntity) = o == n
    }
    class VH(v: View) : RecyclerView.ViewHolder(v) { val t: TextView = v.findViewById(R.id.title); val s: TextView = v.findViewById(R.id.subtitle); val l3: TextView = v.findViewById(R.id.line3) }
    override fun onCreateViewHolder(p: ViewGroup, vt: Int) = VH(LayoutInflater.from(p.context).inflate(R.layout.item_simple, p, false))
    override fun onBindViewHolder(h: VH, pos: Int) {
        val i = getItem(pos)
        h.t.text = i.name
        h.s.text = "${i.price.formatMoney()} / ${i.unit}"
        h.l3.text = "Остаток: ${i.stock} ${i.unit}"
        h.itemView.setOnClickListener { onClick(i) }
        h.itemView.setOnLongClickListener { onLongClick(i); true }
    }
}
