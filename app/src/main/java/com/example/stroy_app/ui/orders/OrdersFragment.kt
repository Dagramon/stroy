package com.example.stroy_app.ui.orders

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.core.os.bundleOf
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
import com.example.stroy_app.data.db.OrderWithNames
import com.example.stroy_app.data.repository.StroyRepository
import com.example.stroy_app.databinding.FragmentListBinding
import com.example.stroy_app.ui.common.RepoVmFactory
import com.example.stroy_app.ui.common.collectFlow
import com.example.stroy_app.ui.common.formatMoney
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

class OrdersViewModel(repo: StroyRepository) : ViewModel() {
    val orders: StateFlow<UiOrdersState> = repo.observeOrders()
        .map { UiOrdersState(data = it, loading = false) }
        .catch { emit(UiOrdersState(error = it.message ?: "Ошибка загрузки", loading = false)) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), UiOrdersState(loading = true))
}

data class UiOrdersState(
    val data: List<OrderWithNames> = emptyList(),
    val loading: Boolean = false,
    val error: String? = null
)

class OrdersFragment : Fragment() {
    private var _binding: FragmentListBinding? = null
    private val binding get() = _binding!!
    private val vm: OrdersViewModel by viewModels {
        RepoVmFactory((requireActivity().application as StroyApp).repository)
    }
    private lateinit var adapter: OrdersAdapter
    private var allItems: List<OrderWithNames> = emptyList()

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentListBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        adapter = OrdersAdapter { order ->
            findNavController().navigate(R.id.orderDetailFragment, bundleOf("orderId" to order.id))
        }
        binding.recycler.layoutManager = LinearLayoutManager(requireContext())
        binding.recycler.adapter = adapter
        binding.state.emptyIcon.setImageResource(R.drawable.ic_orders)
        binding.state.emptyText.text = getString(R.string.empty_orders)
        binding.fab.setOnClickListener {
            findNavController().navigate(R.id.orderEditFragment, bundleOf("orderId" to -1))
        }
        binding.searchInput.doAfterTextChanged { applyFilter() }

        collectFlow(vm.orders) { state ->
            binding.state.progress.visibility = if (state.loading) View.VISIBLE else View.GONE
            binding.state.errorText.visibility = if (state.error != null) View.VISIBLE else View.GONE
            binding.state.errorText.text = state.error ?: ""
            allItems = state.data
            applyFilter()
        }
    }

    private fun applyFilter() {
        val q = binding.searchInput.text?.toString()?.trim()?.lowercase().orEmpty()
        val filtered = if (q.isEmpty()) allItems else allItems.filter {
            it.clientName.lowercase().contains(q) || it.address.lowercase().contains(q) || it.status.lowercase().contains(q)
        }
        adapter.submitList(filtered)
        val showEmpty = !vm.orders.value.loading && vm.orders.value.error == null && filtered.isEmpty()
        binding.state.emptyContainer.visibility = if (showEmpty) View.VISIBLE else View.GONE
    }

    override fun onDestroyView() { super.onDestroyView(); _binding = null }
}

class OrdersAdapter(private val onClick: (OrderWithNames) -> Unit) :
    ListAdapter<OrderWithNames, OrdersAdapter.VH>(Diff) {

    object Diff : DiffUtil.ItemCallback<OrderWithNames>() {
        override fun areItemsTheSame(old: OrderWithNames, new: OrderWithNames) = old.id == new.id
        override fun areContentsTheSame(old: OrderWithNames, new: OrderWithNames) = old == new
    }

    class VH(view: View) : RecyclerView.ViewHolder(view) {
        val title: TextView = view.findViewById(R.id.title)
        val subtitle: TextView = view.findViewById(R.id.subtitle)
        val line3: TextView = view.findViewById(R.id.line3)
        val amount: TextView = view.findViewById(R.id.amount)
        val status: TextView = view.findViewById(R.id.status_chip)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val v = LayoutInflater.from(parent.context).inflate(R.layout.item_order, parent, false)
        return VH(v)
    }

    override fun onBindViewHolder(holder: VH, position: Int) {
        val item = getItem(position)
        holder.title.text = "Заказ №${item.id} — ${item.clientName}"
        holder.subtitle.text = item.address
        holder.line3.text = "${item.createdDate} • Бригадир: ${item.brigadierName}"
        holder.amount.text = item.total.formatMoney()
        holder.status.text = item.status
        val colorRes = when (item.status) {
            "Новый" -> R.color.status_new
            "В работе" -> R.color.status_in_progress
            "Завершён" -> R.color.status_done
            else -> R.color.status_cancelled
        }
        holder.status.background?.mutate()?.setTint(holder.itemView.context.getColor(colorRes))
        holder.itemView.setOnClickListener { onClick(item) }
    }
}
