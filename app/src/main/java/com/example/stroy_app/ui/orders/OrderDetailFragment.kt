package com.example.stroy_app.ui.orders

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.core.os.bundleOf
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.fragment.findNavController
import com.example.stroy_app.R
import com.example.stroy_app.StroyApp
import com.example.stroy_app.data.db.MaterialEntity
import com.example.stroy_app.data.db.ServiceWithCategory
import com.example.stroy_app.data.repository.StroyRepository
import com.example.stroy_app.databinding.DialogPositionBinding
import com.example.stroy_app.databinding.FragmentOrderDetailBinding
import com.example.stroy_app.ui.common.RepoVmFactory
import com.example.stroy_app.ui.common.collectFlow
import com.example.stroy_app.ui.common.formatMoney
import com.google.android.material.snackbar.Snackbar
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class OrderDetailViewModel(private val repo: StroyRepository) : ViewModel() {
    fun order(id: Int) = repo.observeOrder(id).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)
    fun positions(id: Int) = repo.observePositions(id).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    fun usages(id: Int) = repo.observeMaterialUsages(id).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val services = repo.observeServices().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val materials = repo.observeMaterials().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun deleteOrder(id: Int, onDone: () -> Unit, onError: (String) -> Unit) = viewModelScope.launch {
        try { repo.deleteOrder(id); onDone() } catch (e: Exception) { onError(e.message ?: "Ошибка удаления") }
    }
    fun addPosition(orderId: Int, serviceId: Int, qty: Int, price: Double, onError: (String) -> Unit) = viewModelScope.launch {
        try { repo.addPosition(orderId, serviceId, qty, price) } catch (e: Exception) { onError(e.message ?: "Ошибка") }
    }
    fun deletePosition(id: Int, onError: (String) -> Unit) = viewModelScope.launch {
        try { repo.deletePosition(id) } catch (e: Exception) { onError(e.message ?: "Ошибка") }
    }
    fun addUsage(orderId: Int, materialId: Int, qty: Int, price: Double, onError: (String) -> Unit) = viewModelScope.launch {
        try { repo.addMaterialUsage(orderId, materialId, qty, price) } catch (e: Exception) { onError(e.message ?: "Ошибка") }
    }
    fun deleteUsage(id: Int, onError: (String) -> Unit) = viewModelScope.launch {
        try { repo.deleteMaterialUsage(id) } catch (e: Exception) { onError(e.message ?: "Ошибка") }
    }
}

class OrderDetailFragment : Fragment() {
    private var _binding: FragmentOrderDetailBinding? = null
    private val binding get() = _binding!!
    private val vm: OrderDetailViewModel by viewModels { RepoVmFactory((requireActivity().application as StroyApp).repository) }
    private var orderId: Int = -1
    private var services: List<ServiceWithCategory> = emptyList()
    private var materials: List<MaterialEntity> = emptyList()

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentOrderDetailBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        orderId = arguments?.getInt("orderId", -1) ?: -1
        if (orderId == -1) { findNavController().popBackStack(); return }

        binding.btnEditOrder.setOnClickListener {
            findNavController().navigate(R.id.orderEditFragment, bundleOf("orderId" to orderId))
        }
        binding.btnDeleteOrder.setOnClickListener { confirmDeleteOrder() }
        binding.btnAddPosition.setOnClickListener { showAddPositionDialog() }
        binding.btnAddMaterial.setOnClickListener { showAddMaterialDialog() }

        collectFlow(vm.services) { services = it }
        collectFlow(vm.materials) { materials = it }

        collectFlow(vm.order(orderId)) { order ->
            if (order == null) {
                binding.progress.visibility = View.VISIBLE
                return@collectFlow
            }
            binding.progress.visibility = View.GONE
            binding.detailTitle.text = "Заказ №${order.id}"
            binding.detailStatus.text = order.status
            val colorRes = when (order.status) {
                "Новый" -> R.color.status_new
                "В работе" -> R.color.status_in_progress
                "Завершён" -> R.color.status_done
                else -> R.color.status_cancelled
            }
            binding.detailStatus.background?.mutate()?.setTint(requireContext().getColor(colorRes))
            binding.detailClient.text = "Клиент: ${order.clientName}"
            binding.detailBrigadier.text = "Бригадир: ${order.brigadierName}"
            binding.detailAddress.text = "Адрес: ${order.address}"
            binding.detailDates.text = "Сроки: ${order.startDate} — ${order.endDate} (создан ${order.createdDate})"
            binding.detailUnforeseen.text = "Непредвиденные расходы: ${order.unforeseenExpenses.formatMoney()}"
            binding.detailTotal.text = "Итого: ${order.total.formatMoney()}"
        }

        collectFlow(vm.positions(orderId)) { list ->
            binding.positionsContainer.removeAllViews()
            binding.positionsEmpty.visibility = if (list.isEmpty()) View.VISIBLE else View.GONE
            list.forEach { p ->
                binding.positionsContainer.addView(makeLine(
                    title = p.serviceName,
                    subtitle = "${p.quantity} ${p.unit} × ${p.price.formatMoney()} = ${(p.quantity * p.price).formatMoney()}",
                    onDelete = { confirmDeletePosition(p.id) }
                ))
            }
        }

        collectFlow(vm.usages(orderId)) { list ->
            binding.materialsContainer.removeAllViews()
            binding.materialsEmpty.visibility = if (list.isEmpty()) View.VISIBLE else View.GONE
            list.forEach { u ->
                binding.materialsContainer.addView(makeLine(
                    title = u.materialName,
                    subtitle = "${u.quantity} ${u.unit} × ${u.price.formatMoney()} = ${(u.quantity * u.price).formatMoney()}",
                    onDelete = { confirmDeleteUsage(u.id) }
                ))
            }
        }
    }

    private fun makeLine(title: String, subtitle: String, onDelete: () -> Unit): View {
        val ctx = requireContext()
        val container = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(6) }
            setPadding(0, dp(6), 0, dp(6))
        }
        val textCol = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        val t = TextView(ctx).apply { text = title; setTextAppearance(com.google.android.material.R.style.TextAppearance_Material3_BodyLarge) }
        val s = TextView(ctx).apply { text = subtitle; setTextAppearance(com.google.android.material.R.style.TextAppearance_Material3_BodySmall) }
        textCol.addView(t); textCol.addView(s)
        val del = com.google.android.material.button.MaterialButton(ctx, null, com.google.android.material.R.attr.borderlessButtonStyle).apply {
            text = "✕"
            minimumWidth = 0; minWidth = 0
            setOnClickListener { onDelete() }
        }
        container.addView(textCol); container.addView(del)
        return container
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    private fun showAddPositionDialog() {
        if (services.isEmpty()) { Snackbar.make(binding.root, "Сначала добавьте услуги", Snackbar.LENGTH_SHORT).show(); return }
        val d = DialogPositionBinding.inflate(layoutInflater)
        val names = services.map { "${it.name} (${it.price.formatMoney()}/${it.unit})" }
        d.inputItem.setAdapter(ArrayAdapter(requireContext(), android.R.layout.simple_list_item_1, names))
        var selected: ServiceWithCategory? = null
        d.inputItem.setOnItemClickListener { _, _, pos, _ ->
            selected = services[pos]
            d.inputPrice.setText(services[pos].price.toString())
            if (d.inputQty.text.isNullOrBlank()) d.inputQty.setText("1")
        }
        d.inputItem.setText(names.first(), false)
        selected = services.first()
        d.inputPrice.setText(services.first().price.toString())
        d.inputQty.setText("1")

        AlertDialog.Builder(requireContext())
            .setTitle(R.string.add_position)
            .setView(d.root)
            .setNegativeButton(R.string.cancel, null)
            .setPositiveButton(R.string.save) { _, _ ->
                val svc = selected ?: services.first()
                val qty = d.inputQty.text?.toString()?.toIntOrNull()
                val price = d.inputPrice.text?.toString()?.replace(',', '.')?.toDoubleOrNull()
                if (qty == null || qty <= 0 || price == null) {
                    Snackbar.make(binding.root, R.string.field_required, Snackbar.LENGTH_SHORT).show(); return@setPositiveButton
                }
                vm.addPosition(orderId, svc.id, qty, price) { Snackbar.make(binding.root, it, Snackbar.LENGTH_LONG).show() }
            }.show()
    }

    private fun showAddMaterialDialog() {
        if (materials.isEmpty()) { Snackbar.make(binding.root, "Сначала добавьте материалы", Snackbar.LENGTH_SHORT).show(); return }
        val d = DialogPositionBinding.inflate(layoutInflater)
        // reuse dialog_position layout; relabel hint by setting text on input
        d.inputItem.hint = getString(R.string.nav_materials)
        val names = materials.map { "${it.name} (${it.price.formatMoney()}/${it.unit})" }
        d.inputItem.setAdapter(ArrayAdapter(requireContext(), android.R.layout.simple_list_item_1, names))
        var selected: MaterialEntity? = materials.first()
        d.inputItem.setOnItemClickListener { _, _, pos, _ ->
            selected = materials[pos]
            d.inputPrice.setText(materials[pos].price.toString())
            if (d.inputQty.text.isNullOrBlank()) d.inputQty.setText("1")
        }
        d.inputItem.setText(names.first(), false)
        d.inputPrice.setText(materials.first().price.toString())
        d.inputQty.setText("1")

        AlertDialog.Builder(requireContext())
            .setTitle(R.string.add_material_usage)
            .setView(d.root)
            .setNegativeButton(R.string.cancel, null)
            .setPositiveButton(R.string.save) { _, _ ->
                val mat = selected ?: materials.first()
                val qty = d.inputQty.text?.toString()?.toIntOrNull()
                val price = d.inputPrice.text?.toString()?.replace(',', '.')?.toDoubleOrNull()
                if (qty == null || qty <= 0 || price == null) {
                    Snackbar.make(binding.root, R.string.field_required, Snackbar.LENGTH_SHORT).show(); return@setPositiveButton
                }
                vm.addUsage(orderId, mat.id, qty, price) { Snackbar.make(binding.root, it, Snackbar.LENGTH_LONG).show() }
            }.show()
    }

    private fun confirmDeleteOrder() {
        AlertDialog.Builder(requireContext())
            .setTitle(R.string.confirm_delete)
            .setMessage(R.string.confirm_delete_message)
            .setNegativeButton(R.string.cancel, null)
            .setPositiveButton(R.string.delete) { _, _ ->
                vm.deleteOrder(orderId, onDone = { findNavController().popBackStack() },
                    onError = { Snackbar.make(binding.root, it, Snackbar.LENGTH_LONG).show() })
            }.show()
    }

    private fun confirmDeletePosition(id: Int) {
        vm.deletePosition(id) { Snackbar.make(binding.root, it, Snackbar.LENGTH_LONG).show() }
    }
    private fun confirmDeleteUsage(id: Int) {
        vm.deleteUsage(id) { Snackbar.make(binding.root, it, Snackbar.LENGTH_LONG).show() }
    }

    override fun onDestroyView() { super.onDestroyView(); _binding = null }
}
