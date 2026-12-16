package com.example.stroy_app.ui.services

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.fragment.findNavController
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.example.stroy_app.R
import com.example.stroy_app.StroyApp
import com.example.stroy_app.data.db.ServiceCategoryEntity
import com.example.stroy_app.data.db.ServiceWithCategory
import com.example.stroy_app.data.repository.StroyRepository
import com.example.stroy_app.databinding.DialogServiceBinding
import com.example.stroy_app.databinding.FragmentServicesBinding
import com.example.stroy_app.ui.common.RepoVmFactory
import com.example.stroy_app.ui.common.collectFlow
import com.example.stroy_app.ui.common.formatMoney
import com.google.android.material.snackbar.Snackbar
import com.google.android.material.textfield.TextInputEditText
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class ServicesState(
    val data: List<ServiceWithCategory> = emptyList(),
    val categories: List<ServiceCategoryEntity> = emptyList(),
    val loading: Boolean = false,
    val error: String? = null
)

class ServicesViewModel(private val repo: StroyRepository) : ViewModel() {
    val state = combine(repo.observeServices(), repo.observeCategories()) { services, cats ->
        ServicesState(data = services, categories = cats)
    }.catch { emit(ServicesState(error = it.message ?: "Ошибка загрузки")) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), ServicesState(loading = true))

    fun save(id: Int?, categoryId: Int, name: String, unit: String, price: Double, onDone: () -> Unit, onError: (String) -> Unit) {
        viewModelScope.launch { try { repo.saveService(id, categoryId, name, unit, price); onDone() } catch (e: Exception) { onError(e.message ?: "Ошибка сохранения") } }
    }
    fun delete(id: Int, onError: (String) -> Unit) { viewModelScope.launch { try { repo.deleteService(id) } catch (e: Exception) { onError(e.message ?: "Нельзя удалить: услуга используется") } } }

    fun saveCategory(id: Int?, name: String, onDone: () -> Unit, onError: (String) -> Unit) {
        viewModelScope.launch { try { repo.saveCategory(id, name); onDone() } catch (e: Exception) { onError(e.message ?: "Ошибка сохранения") } }
    }
    fun deleteCategory(id: Int, onError: (String) -> Unit) {
        viewModelScope.launch { try { repo.deleteCategory(id) } catch (e: Exception) { onError(e.message ?: "Нельзя удалить: категория используется") } }
    }
}

class ServicesFragment : Fragment() {
    private var _binding: FragmentServicesBinding? = null
    private val binding get() = _binding!!
    private val vm: ServicesViewModel by viewModels { RepoVmFactory((requireActivity().application as StroyApp).repository) }
    private lateinit var adapter: ServicesAdapter
    private var all: List<ServiceWithCategory> = emptyList()

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentServicesBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        adapter = ServicesAdapter({ showDialog(it) }, { confirmDelete(it) })
        binding.recycler.layoutManager = LinearLayoutManager(requireContext())
        binding.recycler.adapter = adapter
        binding.state.emptyIcon.setImageResource(R.drawable.ic_services)
        binding.state.emptyText.text = getString(R.string.empty_services)
        binding.fab.setOnClickListener { showDialog(null) }
        binding.searchInput.doAfterTextChanged { applyFilter() }
        binding.btnCategories.setOnClickListener { showCategoriesDialog() }
        binding.btnPhotos.setOnClickListener { findNavController().navigate(R.id.nav_photos) }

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
        val filtered = if (q.isEmpty()) all else all.filter { it.name.lowercase().contains(q) || it.categoryName.lowercase().contains(q) }
        adapter.submitList(filtered)
        binding.state.emptyContainer.visibility = if (!vm.state.value.loading && vm.state.value.error == null && filtered.isEmpty()) View.VISIBLE else View.GONE
    }

    private fun showDialog(existing: ServiceWithCategory?) {
        val cats = vm.state.value.categories
        val d = DialogServiceBinding.inflate(layoutInflater)
        val names = cats.map { it.name }
        d.inputCategory.setAdapter(ArrayAdapter(requireContext(), android.R.layout.simple_list_item_1, names))
        var selectedCatId = existing?.categoryId ?: cats.firstOrNull()?.id ?: -1
        val existingCatName = cats.find { it.id == selectedCatId }?.name ?: names.firstOrNull().orEmpty()
        d.inputCategory.setText(existingCatName, false)
        d.inputCategory.setOnItemClickListener { _, _, pos, _ -> selectedCatId = cats[pos].id }
        existing?.let { d.inputName.setText(it.name); d.inputUnit.setText(it.unit); d.inputPrice.setText(it.price.toString()) }

        AlertDialog.Builder(requireContext())
            .setTitle(if (existing == null) R.string.new_service else R.string.edit_service)
            .setView(d.root)
            .setNegativeButton(R.string.cancel, null)
            .setPositiveButton(R.string.save) { _, _ ->
                val name = d.inputName.text?.toString()?.trim().orEmpty()
                val unit = d.inputUnit.text?.toString()?.trim().orEmpty()
                val price = d.inputPrice.text?.toString()?.replace(',', '.')?.toDoubleOrNull()
                val catName = d.inputCategory.text?.toString()?.trim().orEmpty()
                val catId = cats.find { it.name == catName }?.id ?: selectedCatId
                if (name.isEmpty() || unit.isEmpty() || price == null || catId == -1) {
                    Snackbar.make(binding.root, if (catId == -1) "Сначала добавьте категорию" else getString(R.string.field_required), Snackbar.LENGTH_SHORT).show(); return@setPositiveButton
                }
                vm.save(existing?.id, catId, name, unit, price,
                    { Snackbar.make(binding.root, R.string.saved, Snackbar.LENGTH_SHORT).show() },
                    { Snackbar.make(binding.root, it, Snackbar.LENGTH_LONG).show() })
            }.show()
    }

    private fun showCategoriesDialog() {
        val cats = vm.state.value.categories
        val labels = (cats.map { it.name } + "+ Добавить категорию").toTypedArray()
        AlertDialog.Builder(requireContext())
            .setTitle("Категории услуг")
            .setItems(labels) { _, which ->
                if (which == cats.size) showCategoryEditDialog(null)
                else showCategoryActions(cats[which])
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun showCategoryActions(cat: ServiceCategoryEntity) {
        val actions = arrayOf("Переименовать", "Удалить")
        AlertDialog.Builder(requireContext())
            .setTitle(cat.name)
            .setItems(actions) { _, which ->
                if (which == 0) showCategoryEditDialog(cat) else confirmDeleteCategory(cat)
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun showCategoryEditDialog(existing: ServiceCategoryEntity?) {
        val input = TextInputEditText(requireContext()).apply {
            hint = "Название категории"
            setText(existing?.name.orEmpty())
            setPadding(48, 32, 48, 16)
        }
        AlertDialog.Builder(requireContext())
            .setTitle(if (existing == null) "Новая категория" else "Переименовать категорию")
            .setView(input)
            .setNegativeButton(R.string.cancel, null)
            .setPositiveButton(R.string.save) { _, _ ->
                val name = input.text?.toString()?.trim().orEmpty()
                if (name.isEmpty()) { Snackbar.make(binding.root, R.string.field_required, Snackbar.LENGTH_SHORT).show(); return@setPositiveButton }
                vm.saveCategory(existing?.id, name,
                    { Snackbar.make(binding.root, R.string.saved, Snackbar.LENGTH_SHORT).show() },
                    { Snackbar.make(binding.root, it, Snackbar.LENGTH_LONG).show() })
            }.show()
    }

    private fun confirmDeleteCategory(cat: ServiceCategoryEntity) {
        AlertDialog.Builder(requireContext())
            .setTitle(R.string.confirm_delete)
            .setMessage("Удалить категорию \"${cat.name}\"?")
            .setNegativeButton(R.string.cancel, null)
            .setPositiveButton(R.string.delete) { _, _ -> vm.deleteCategory(cat.id) { Snackbar.make(binding.root, it, Snackbar.LENGTH_LONG).show() } }
            .show()
    }

    private fun confirmDelete(item: ServiceWithCategory) {
        AlertDialog.Builder(requireContext()).setTitle(R.string.confirm_delete).setMessage(R.string.confirm_delete_message)
            .setNegativeButton(R.string.cancel, null)
            .setPositiveButton(R.string.delete) { _, _ -> vm.delete(item.id) { Snackbar.make(binding.root, it, Snackbar.LENGTH_LONG).show() } }
            .show()
    }

    override fun onDestroyView() { super.onDestroyView(); _binding = null }
}

class ServicesAdapter(private val onClick: (ServiceWithCategory) -> Unit, private val onLongClick: (ServiceWithCategory) -> Unit) :
    ListAdapter<ServiceWithCategory, ServicesAdapter.VH>(Diff) {
    object Diff : DiffUtil.ItemCallback<ServiceWithCategory>() {
        override fun areItemsTheSame(o: ServiceWithCategory, n: ServiceWithCategory) = o.id == n.id
        override fun areContentsTheSame(o: ServiceWithCategory, n: ServiceWithCategory) = o == n
    }
    class VH(v: View) : RecyclerView.ViewHolder(v) { val t: TextView = v.findViewById(R.id.title); val s: TextView = v.findViewById(R.id.subtitle); val l3: TextView = v.findViewById(R.id.line3) }
    override fun onCreateViewHolder(p: ViewGroup, vt: Int) = VH(LayoutInflater.from(p.context).inflate(R.layout.item_simple, p, false))
    override fun onBindViewHolder(h: VH, pos: Int) {
        val i = getItem(pos)
        h.t.text = i.name
        h.s.text = i.categoryName
        h.l3.text = "${i.price.formatMoney()} / ${i.unit}"
        h.itemView.setOnClickListener { onClick(i) }
        h.itemView.setOnLongClickListener { onLongClick(i); true }
    }
}
