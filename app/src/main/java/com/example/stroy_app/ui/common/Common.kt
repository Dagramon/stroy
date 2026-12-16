package com.example.stroy_app.ui.common

import android.view.View
import android.widget.TextView
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.example.stroy_app.data.repository.StroyRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch

class RepoVmFactory(private val repo: StroyRepository) : ViewModelProvider.Factory {
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        @Suppress("UNCHECKED_CAST")
        return modelClass.getDeclaredConstructor(StroyRepository::class.java).newInstance(repo)
    }
}

fun Double.formatMoney(): String {
    val s = String.format("%,.2f", this)
    return s.replace(',', ' ').replace('.', ',') + " ₽"
}

fun <T> Fragment.collectFlow(flow: Flow<T>, block: (T) -> Unit) {
    viewLifecycleOwner.lifecycleScope.launch {
        viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            flow.collect { block(it) }
        }
    }
}

fun View.showIf(show: Boolean) { visibility = if (show) View.VISIBLE else View.GONE }
