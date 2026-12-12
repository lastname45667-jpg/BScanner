package com.example.core.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class ScanSessionState(
    val sessionId: String = "active",
    val documentTitle: String = defaultTitle(),
    val pages: List<DraftScanPage> = emptyList(),
    val activePageIndex: Int = 0
) {
    val activePage: DraftScanPage?
        get() = pages.getOrNull(activePageIndex)

    companion object {
        fun defaultTitle(): String {
            val fmt = SimpleDateFormat("MMM dd, HH:mm", Locale.getDefault())
            return "Scan ${fmt.format(Date())}"
        }
    }
}

class ScanSessionStore {
    private val _state = MutableStateFlow(ScanSessionState())
    val state: StateFlow<ScanSessionState> = _state.asStateFlow()

    fun startFreshIfEmpty() {
        if (_state.value.pages.isEmpty()) {
            _state.value = ScanSessionState(documentTitle = ScanSessionState.defaultTitle())
        }
    }

    fun reset() {
        _state.value = ScanSessionState(documentTitle = ScanSessionState.defaultTitle())
    }

    fun addPage(page: DraftScanPage, selectNew: Boolean = true) {
        _state.update { current ->
            val updated = current.pages + page
            current.copy(
                pages = updated,
                activePageIndex = if (selectNew) updated.lastIndex else current.activePageIndex
            )
        }
    }

    fun addPages(newPages: List<DraftScanPage>) {
        if (newPages.isEmpty()) return
        _state.update { current ->
            val updated = current.pages + newPages
            current.copy(
                pages = updated,
                activePageIndex = updated.lastIndex
            )
        }
    }

    fun selectPage(index: Int) {
        _state.update { current ->
            if (index in current.pages.indices) current.copy(activePageIndex = index) else current
        }
    }

    fun updatePage(index: Int, updatedPage: DraftScanPage) {
        _state.update { current ->
            if (index !in current.pages.indices) return@update current
            val mutable = current.pages.toMutableList()
            mutable[index] = updatedPage
            current.copy(pages = mutable)
        }
    }

    fun removePage(index: Int) {
        _state.update { current ->
            if (index !in current.pages.indices) return@update current
            val mutable = current.pages.toMutableList()
            mutable.removeAt(index)
            val newActive = if (mutable.isEmpty()) 0 else current.activePageIndex.coerceIn(0, mutable.lastIndex)
            current.copy(pages = mutable, activePageIndex = newActive)
        }
    }

    fun movePage(fromIndex: Int, toIndex: Int) {
        _state.update { current ->
            if (fromIndex !in current.pages.indices || toIndex !in current.pages.indices) return@update current
            val mutable = current.pages.toMutableList()
            val item = mutable.removeAt(fromIndex)
            mutable.add(toIndex, item)
            current.copy(pages = mutable, activePageIndex = toIndex)
        }
    }

    fun updateTitle(title: String) {
        _state.update { it.copy(documentTitle = title) }
    }
}
