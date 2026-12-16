package com.example.stroy_app.ui.orders

import android.app.DatePickerDialog
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.ViewModel
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewModelScope
import androidx.navigation.fragment.findNavController
import com.example.stroy_app.R
import com.example.stroy_app.StroyApp
import com.example.stroy_app.data.db.BrigadierEntity
import com.example.stroy_app.data.db.ClientEntity
import com.example.stroy_app.data.repository.StroyRepository
import com.example.stroy_app.databinding.FragmentOrderEditBinding
import com.example.stroy_app.ui.common.RepoVmFactory
import com.example.stroy_app.ui.common.collectFlow
import com.google.android.material.snackbar.Snackbar
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

data class OrderEditState(
    val clients: List<ClientEntity> = emptyList(),
    val brigadiers: List<BrigadierEntity> = emptyList(),
    val loading: Boolean = false
)

class OrderEditViewModel(private val repo: StroyRepository) : ViewModel() {
    val state = combine(repo.observeClients(), repo.observeBrigadiers()) { c, b ->
        OrderEditState(clients = c, brigadiers = b)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), OrderEditState(loading = true))

    suspend fun loadOrder(id: Int) = repo.getOrderEntity(id)

    fun save(
        id: Int?, clientId: Int, brigadierId: Int, address: String,
        created: String, start: String, end: String, unforeseen: Double, status: String,
        onDone: (Int) -> Unit, onError: (String) -> Unit
    ) {
        viewModelScope.launch {
            try {
                val total = if (id == null) 0.0 else (repo.getOrderEntity(id)?.total ?: 0.0)
                val newId = repo.saveOrder(id, clientId, brigadierId, address, created, start, end, unforeseen, status, total)
                if (id != null) repo.recalcTotal(id)
                onDone(newId)
            } catch (e: Exception) { onError(e.message ?: "Ошибка сохранения") }
        }
    }
}

class OrderEditFragment : Fragment() {
    private var _binding: FragmentOrderEditBinding? = null
    private val binding get() = _binding!!
    private val vm: OrderEditViewModel by viewModels { RepoVmFactory((requireActivity().application as StroyApp).repository) }
    private var orderId: Int = -1
    private var selectedClientId: Int? = null
    private var selectedBrigadierId: Int? = null
    private var existingLoaded = false
    private val dateFmt = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault())

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentOrderEditBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        orderId = arguments?.getInt("orderId", -1) ?: -1

        val statuses = listOf("Новый", "В работе", "Завершён", "Отменён")
        binding.inputStatus.setAdapter(ArrayAdapter(requireContext(), android.R.layout.simple_list_item_1, statuses))
        if (orderId == -1) {
            binding.inputStatus.setText("Новый", false)
            val today = dateFmt.format(Calendar.getInstance().time)
            binding.inputCreated.setText(today)
            binding.inputStart.setText(today)
            binding.inputEnd.setText(today)
            binding.inputUnforeseen.setText("0")
        }

        fun pickDate(target: (String) -> Unit) {
            val cal = Calendar.getInstance()
            DatePickerDialog(requireContext(), { _, y, m, d ->
                cal.set(y, m, d); target(dateFmt.format(cal.time))
            }, cal.get(Calendar.YEAR), cal.get(Calendar.MONTH), cal.get(Calendar.DAY_OF_MONTH)).show()
        }
        binding.inputCreated.setOnClickListener { pickDate { binding.inputCreated.setText(it) } }
        binding.inputStart.setOnClickListener { pickDate { binding.inputStart.setText(it) } }
        binding.inputEnd.setOnClickListener { pickDate { binding.inputEnd.setText(it) } }

        collectFlow(vm.state) { st ->
            val clientNames = st.clients.map { it.fullName }
            binding.inputClient.setAdapter(ArrayAdapter(requireContext(), android.R.layout.simple_list_item_1, clientNames))
            binding.inputClient.setOnItemClickListener { _, _, pos, _ -> selectedClientId = st.clients[pos].id }

            val brigNames = st.brigadiers.map { "${it.fullName} (${it.position})" }
            binding.inputBrigadier.setAdapter(ArrayAdapter(requireContext(), android.R.layout.simple_list_item_1, brigNames))
            binding.inputBrigadier.setOnItemClickListener { _, _, pos, _ -> selectedBrigadierId = st.brigadiers[pos].id }

            if (orderId != -1 && !existingLoaded && st.clients.isNotEmpty() && st.brigadiers.isNotEmpty()) {
                existingLoaded = true
                loadExisting(st.clients, st.brigadiers)
            }
        }

        binding.btnSave.setOnClickListener { save() }
    }

    private fun loadExisting(clients: List<ClientEntity>, brigadiers: List<BrigadierEntity>) {
        viewLifecycleOwner.lifecycleScope.launch {
            val order = vm.loadOrder(orderId) ?: return@launch
            binding.inputAddress.setText(order.address)
            binding.inputCreated.setText(order.createdDate)
            binding.inputStart.setText(order.startDate)
            binding.inputEnd.setText(order.endDate)
            binding.inputUnforeseen.setText(order.unforeseenExpenses.toString())
            binding.inputStatus.setText(order.status, false)
            selectedClientId = order.clientId
            selectedBrigadierId = order.brigadierId
            clients.find { it.id == order.clientId }?.let { binding.inputClient.setText(it.fullName, false) }
            brigadiers.find { it.id == order.brigadierId }?.let { binding.inputBrigadier.setText("${it.fullName} (${it.position})", false) }
        }
    }

    private fun save() {
        val address = binding.inputAddress.text?.toString()?.trim().orEmpty()
        val created = binding.inputCreated.text?.toString()?.trim().orEmpty()
        val start = binding.inputStart.text?.toString()?.trim().orEmpty()
        val end = binding.inputEnd.text?.toString()?.trim().orEmpty()
        val unforeseen = binding.inputUnforeseen.text?.toString()?.replace(',', '.')?.toDoubleOrNull() ?: 0.0
        val status = binding.inputStatus.text?.toString()?.trim().orEmpty().ifEmpty { "Новый" }
        val clientId = selectedClientId
        val brigId = selectedBrigadierId
        if (address.isEmpty() || created.isEmpty() || start.isEmpty() || end.isEmpty() || clientId == null || brigId == null) {
            Snackbar.make(binding.root, R.string.field_required, Snackbar.LENGTH_SHORT).show()
            return
        }
        vm.save(if (orderId == -1) null else orderId, clientId, brigId, address, created, start, end, unforeseen, status,
            onDone = {
                Snackbar.make(binding.root, R.string.saved, Snackbar.LENGTH_SHORT).show()
                findNavController().popBackStack()
            },
            onError = { Snackbar.make(binding.root, it, Snackbar.LENGTH_LONG).show() }
        )
    }

    override fun onDestroyView() { super.onDestroyView(); _binding = null }
}
