package com.example.stroy_app.ui.clients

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
import com.example.stroy_app.data.db.ClientEntity
import com.example.stroy_app.data.repository.StroyRepository
import com.example.stroy_app.databinding.DialogClientBinding
import com.example.stroy_app.databinding.FragmentListBinding
import com.example.stroy_app.ui.common.RepoVmFactory
import com.example.stroy_app.ui.common.collectFlow
import com.google.android.material.snackbar.Snackbar
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class ClientsState(val data: List<ClientEntity> = emptyList(), val loading: Boolean = false, val error: String? = null)

class ClientsViewModel(private val repo: StroyRepository) : ViewModel() {
    val state = repo.observeClients()
        .map { ClientsState(data = it) }
        .catch { emit(ClientsState(error = it.message ?: "Ошибка")) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), ClientsState(loading = true))

    fun save(id: Int?, name: String, phone: String, email: String, address: String, onDone: () -> Unit, onError: (String) -> Unit) {
        viewModelScope.launch {
            try { repo.saveClient(id, name, phone, email, address); onDone() }
            catch (e: Exception) { onError(e.message ?: "Ошибка сохранения") }
        }
    }
    fun delete(id: Int, onError: (String) -> Unit) {
        viewModelScope.launch {
            try { repo.deleteClient(id) } catch (e: Exception) { onError(e.message ?: "Не удалось удалить (возможно, есть связанные заказы)") }
        }
    }
}

class ClientsFragment : Fragment() {
    private var _binding: FragmentListBinding? = null
    private val binding get() = _binding!!
    private val vm: ClientsViewModel by viewModels { RepoVmFactory((requireActivity().application as StroyApp).repository) }
    private lateinit var adapter: ClientsAdapter
    private var all: List<ClientEntity> = emptyList()

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentListBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        adapter = ClientsAdapter(
            onClick = { showDialog(it) },
            onLongClick = { confirmDelete(it) }
        )
        binding.recycler.layoutManager = LinearLayoutManager(requireContext())
        binding.recycler.adapter = adapter
        binding.state.emptyIcon.setImageResource(R.drawable.ic_clients)
        binding.state.emptyText.text = getString(R.string.empty_clients)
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
        val filtered = if (q.isEmpty()) all else all.filter { it.fullName.lowercase().contains(q) || it.phone.contains(q) || it.email.lowercase().contains(q) }
        adapter.submitList(filtered)
        val showEmpty = !vm.state.value.loading && vm.state.value.error == null && filtered.isEmpty()
        binding.state.emptyContainer.visibility = if (showEmpty) View.VISIBLE else View.GONE
    }

    private fun showDialog(existing: ClientEntity?) {
        val d = DialogClientBinding.inflate(layoutInflater)
        if (existing != null) {
            d.inputName.setText(existing.fullName)
            d.inputPhone.setText(existing.phone)
            d.inputEmail.setText(existing.email)
            d.inputAddress.setText(existing.address)
        }
        AlertDialog.Builder(requireContext())
            .setTitle(if (existing == null) R.string.new_client else R.string.edit_client)
            .setView(d.root)
            .setNegativeButton(R.string.cancel, null)
            .setPositiveButton(R.string.save) { _, _ ->
                val name = d.inputName.text?.toString()?.trim().orEmpty()
                val phone = d.inputPhone.text?.toString()?.trim().orEmpty()
                val email = d.inputEmail.text?.toString()?.trim().orEmpty()
                val addr = d.inputAddress.text?.toString()?.trim().orEmpty()
                if (name.isEmpty() || phone.isEmpty()) {
                    Snackbar.make(binding.root, R.string.field_required, Snackbar.LENGTH_SHORT).show()
                    return@setPositiveButton
                }
                vm.save(existing?.id, name, phone, email, addr,
                    onDone = { Snackbar.make(binding.root, R.string.saved, Snackbar.LENGTH_SHORT).show() },
                    onError = { Snackbar.make(binding.root, it, Snackbar.LENGTH_LONG).show() })
            }
            .show()
    }

    private fun confirmDelete(item: ClientEntity) {
        AlertDialog.Builder(requireContext())
            .setTitle(R.string.confirm_delete)
            .setMessage(R.string.confirm_delete_message)
            .setNegativeButton(R.string.cancel, null)
            .setPositiveButton(R.string.delete) { _, _ ->
                vm.delete(item.id) { Snackbar.make(binding.root, it, Snackbar.LENGTH_LONG).show() }
            }
            .show()
    }

    override fun onDestroyView() { super.onDestroyView(); _binding = null }
}

class ClientsAdapter(private val onClick: (ClientEntity) -> Unit, private val onLongClick: (ClientEntity) -> Unit) :
    ListAdapter<ClientEntity, ClientsAdapter.VH>(Diff) {
    object Diff : DiffUtil.ItemCallback<ClientEntity>() {
        override fun areItemsTheSame(o: ClientEntity, n: ClientEntity) = o.id == n.id
        override fun areContentsTheSame(o: ClientEntity, n: ClientEntity) = o == n
    }
    class VH(v: View) : RecyclerView.ViewHolder(v) {
        val t: TextView = v.findViewById(R.id.title); val s: TextView = v.findViewById(R.id.subtitle); val l3: TextView = v.findViewById(R.id.line3)
    }
    override fun onCreateViewHolder(p: ViewGroup, vt: Int) = VH(LayoutInflater.from(p.context).inflate(R.layout.item_simple, p, false))
    override fun onBindViewHolder(h: VH, pos: Int) {
        val i = getItem(pos)
        h.t.text = i.fullName
        h.s.text = "${i.phone} • ${i.email}"
        h.l3.text = i.address
        h.itemView.setOnClickListener { onClick(i) }
        h.itemView.setOnLongClickListener { onLongClick(i); true }
    }
}
