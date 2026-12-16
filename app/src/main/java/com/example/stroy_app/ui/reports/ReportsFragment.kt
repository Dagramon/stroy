package com.example.stroy_app.ui.reports

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.ViewModel
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewModelScope
import com.example.stroy_app.R
import com.example.stroy_app.StroyApp
import com.example.stroy_app.data.db.BrigadierEntity
import com.example.stroy_app.data.db.OrderWithNames
import com.example.stroy_app.data.repository.StroyRepository
import com.example.stroy_app.databinding.FragmentReportsBinding
import com.example.stroy_app.ui.common.RepoVmFactory
import com.example.stroy_app.ui.common.collectFlow
import com.example.stroy_app.ui.common.formatMoney
import com.google.android.material.snackbar.Snackbar
import com.google.android.material.textfield.TextInputEditText
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class ReportsViewModel(private val repo: StroyRepository) : ViewModel() {
    val services = repo.observeServices().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val orders = repo.observeOrders().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val brigadiers = repo.observeBrigadiers().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val documents = repo.observeDocuments().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val samples = repo.observeRepairSamples().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    fun positions(orderId: Int) = repo.observePositions(orderId)
    fun usages(orderId: Int) = repo.observeMaterialUsages(orderId)

    fun saveBrigadier(id: Int?, name: String, position: String, percent: Int, phone: String, onDone: () -> Unit, onError: (String) -> Unit) {
        viewModelScope.launch { try { repo.saveBrigadier(id, name, position, percent, phone); onDone() } catch (e: Exception) { onError(e.message ?: "Ошибка сохранения") } }
    }
    fun deleteBrigadier(id: Int, onError: (String) -> Unit) {
        viewModelScope.launch { try { repo.deleteBrigadier(id) } catch (e: Exception) { onError(e.message ?: "Нельзя удалить: бригадир используется") } }
    }
}

class ReportsFragment : Fragment() {
    private var _binding: FragmentReportsBinding? = null
    private val binding get() = _binding!!
    private val vm: ReportsViewModel by viewModels { RepoVmFactory((requireActivity().application as StroyApp).repository) }
    private var selectedOrderId: Int? = null
    private var estimateJob: Job? = null

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentReportsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        binding.btnAddBrigadier.setOnClickListener { showBrigadierDialog(null) }

        collectFlow(vm.services) { services ->
            binding.priceListContainer.removeAllViews()
            val grouped = services.groupBy { it.categoryName }
            grouped.forEach { (cat, items) ->
                binding.priceListContainer.addView(sectionHeader(cat))
                items.forEach { s ->
                    binding.priceListContainer.addView(row(s.name, "${s.price.formatMoney()} / ${s.unit}", bold = false))
                }
            }
            if (services.isEmpty()) {
                binding.priceListContainer.addView(row("Услуги не добавлены", "", false))
            }
        }

        collectFlow(vm.orders) { orders ->
            val names = orders.map { "№${it.id} — ${it.clientName} (${it.status})" }
            binding.inputOrder.setAdapter(ArrayAdapter(requireContext(), android.R.layout.simple_list_item_1, names))
            binding.inputOrder.setOnItemClickListener { _, _, pos, _ ->
                selectedOrderId = orders[pos].id
                subscribeEstimate(orders[pos])
            }
            if (selectedOrderId == null && orders.isNotEmpty()) {
                selectedOrderId = orders.first().id
                binding.inputOrder.setText(names.first(), false)
                subscribeEstimate(orders.first())
            } else if (selectedOrderId != null) {
                val current = orders.find { it.id == selectedOrderId }
                if (current != null) {
                    val idx = orders.indexOf(current)
                    if (idx >= 0) binding.inputOrder.setText(names[idx], false)
                    subscribeEstimate(current)
                } else if (orders.isNotEmpty()) {
                    selectedOrderId = orders.first().id
                    binding.inputOrder.setText(names.first(), false)
                    subscribeEstimate(orders.first())
                } else {
                    binding.estimateContainer.removeAllViews()
                    binding.estimateHeader.text = ""
                    binding.estimateTotal.text = ""
                }
            }
        }

        collectFlow(vm.brigadiers) { list ->
            binding.brigadiersContainer.removeAllViews()
            if (list.isEmpty()) {
                binding.brigadiersContainer.addView(row("Нет бригадиров", "", false))
            } else {
                list.forEach { b ->
                    val v = row("${b.fullName} — ${b.position}", "${b.deductionPercent}% • ${b.phone}", false)
                    v.setOnClickListener { showBrigadierActions(b) }
                    binding.brigadiersContainer.addView(v)
                }
            }
        }

        collectFlow(vm.documents) { docs ->
            binding.documentsContainer.removeAllViews()
            if (docs.isEmpty()) binding.documentsContainer.addView(row("Нет документов", "", false))
            else docs.forEach { d -> binding.documentsContainer.addView(row("${d.type} (заказ №${d.orderId})", d.createdDate, false)) }
        }

        collectFlow(vm.samples) { samples ->
            binding.samplesContainer.removeAllViews()
            if (samples.isEmpty()) binding.samplesContainer.addView(row("Нет образцов", "", false))
            else samples.forEach { s -> binding.samplesContainer.addView(row("Образец №${s.id} (услуга №${s.serviceId})", s.description ?: s.filePath, false)) }
        }
    }

    private fun subscribeEstimate(order: OrderWithNames) {
        binding.estimateHeader.text = "Заказ №${order.id}\nКлиент: ${order.clientName}\nАдрес: ${order.address}\nПериод: ${order.startDate} — ${order.endDate}\nСтатус: ${order.status}"
        estimateJob?.cancel()
        estimateJob = viewLifecycleOwner.lifecycleScope.launch {
            combine(vm.positions(order.id), vm.usages(order.id)) { positions, usages -> positions to usages }
                .collect { (positions, usages) ->
                    val container = binding.estimateContainer
                    container.removeAllViews()
                    container.addView(sectionHeader("Услуги"))
                    var servicesSum = 0.0
                    if (positions.isEmpty()) container.addView(row("Нет позиций", "", false))
                    positions.forEach { p ->
                        val sum = p.quantity * p.price
                        servicesSum += sum
                        container.addView(row("${p.serviceName} (${p.quantity} ${p.unit} × ${p.price.formatMoney()})", sum.formatMoney(), false))
                    }
                    container.addView(row(getString(R.string.services_total), servicesSum.formatMoney(), true))

                    container.addView(sectionHeader("Материалы"))
                    var matsSum = 0.0
                    if (usages.isEmpty()) container.addView(row("Нет материалов", "", false))
                    usages.forEach { m ->
                        val sum = m.quantity * m.price
                        matsSum += sum
                        container.addView(row("${m.materialName} (${m.quantity} ${m.unit} × ${m.price.formatMoney()})", sum.formatMoney(), false))
                    }
                    container.addView(row(getString(R.string.materials_total), matsSum.formatMoney(), true))

                    container.addView(row("Непредвиденные расходы", order.unforeseenExpenses.formatMoney(), false))
                    val grand = servicesSum + matsSum + order.unforeseenExpenses
                    binding.estimateTotal.text = "${getString(R.string.grand_total)}: ${grand.formatMoney()}"
                }
        }
    }

    private fun showBrigadierActions(b: BrigadierEntity) {
        val actions = arrayOf("Редактировать", "Удалить")
        AlertDialog.Builder(requireContext())
            .setTitle(b.fullName)
            .setItems(actions) { _, which -> if (which == 0) showBrigadierDialog(b) else confirmDeleteBrigadier(b) }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun showBrigadierDialog(existing: BrigadierEntity?) {
        val ctx = requireContext()
        val container = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(8), dp(20), 0) }
        fun field(hint: String, value: String = "") = TextInputEditText(ctx).apply { this.hint = hint; setText(value) }.also {
            val wrap = com.google.android.material.textfield.TextInputLayout(ctx).apply { addView(it); this.hint = hint }
            container.addView(wrap)
        }
        val name = field("ФИО", existing?.fullName.orEmpty())
        val pos = field("Должность", existing?.position.orEmpty())
        val percent = field("Процент вычетов", existing?.deductionPercent?.toString() ?: "0")
        val phone = field("Телефон", existing?.phone.orEmpty())
        percent.inputType = android.text.InputType.TYPE_CLASS_NUMBER
        phone.inputType = android.text.InputType.TYPE_CLASS_PHONE

        AlertDialog.Builder(ctx)
            .setTitle(if (existing == null) "Новый бригадир" else "Редактировать бригадира")
            .setView(container)
            .setNegativeButton(R.string.cancel, null)
            .setPositiveButton(R.string.save) { _, _ ->
                val n = name.text?.toString()?.trim().orEmpty()
                val p = pos.text?.toString()?.trim().orEmpty()
                val pct = percent.text?.toString()?.trim()?.toIntOrNull()
                val ph = phone.text?.toString()?.trim().orEmpty()
                if (n.isEmpty() || p.isEmpty() || pct == null) {
                    Snackbar.make(binding.root, R.string.field_required, Snackbar.LENGTH_SHORT).show(); return@setPositiveButton
                }
                vm.saveBrigadier(existing?.id, n, p, pct, ph,
                    { Snackbar.make(binding.root, R.string.saved, Snackbar.LENGTH_SHORT).show() },
                    { Snackbar.make(binding.root, it, Snackbar.LENGTH_LONG).show() })
            }.show()
    }

    private fun confirmDeleteBrigadier(b: BrigadierEntity) {
        AlertDialog.Builder(requireContext())
            .setTitle(R.string.confirm_delete)
            .setMessage("Удалить бригадира \"${b.fullName}\"?")
            .setNegativeButton(R.string.cancel, null)
            .setPositiveButton(R.string.delete) { _, _ -> vm.deleteBrigadier(b.id) { Snackbar.make(binding.root, it, Snackbar.LENGTH_LONG).show() } }
            .show()
    }

    private fun sectionHeader(text: String): View {
        val tv = TextView(requireContext())
        tv.text = text
        tv.setTextAppearance(com.google.android.material.R.style.TextAppearance_Material3_TitleSmall)
        tv.setPadding(0, dp(12), 0, dp(4))
        return tv
    }

    private fun row(left: String, right: String, bold: Boolean): View {
        val row = LinearLayout(requireContext()).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            setPadding(0, dp(4), 0, dp(4))
        }
        val l = TextView(requireContext()).apply {
            text = left; layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            setTextAppearance(com.google.android.material.R.style.TextAppearance_Material3_BodyMedium)
            if (bold) setTypeface(typeface, android.graphics.Typeface.BOLD)
        }
        val r = TextView(requireContext()).apply {
            text = right; setTextAppearance(com.google.android.material.R.style.TextAppearance_Material3_BodyMedium)
            if (bold) setTypeface(typeface, android.graphics.Typeface.BOLD)
        }
        row.addView(l); row.addView(r)
        return row
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    override fun onDestroyView() { super.onDestroyView(); _binding = null }
}
