package com.example.soowiged

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

// One row on the Indicators list screen.
data class IndicatorRow(
    val indicator: IndicatorEntity,
    val enabled: Boolean
)

// State of the Add / Edit screen.
data class EditorState(
    val id: Long? = null, // null = new indicator
    val name: String = "",
    val code: String = "",
    val originalName: String = "",
    val originalCode: String = ""
) {
    val hasUnsavedChanges: Boolean
        get() = name != originalName || code != originalCode
}

@OptIn(ExperimentalCoroutinesApi::class)
class IndicatorsViewModel(application: Application) : AndroidViewModel(application) {

    // FIXED: AppDatabase's accessor is get(), not getInstance().
    private val repository: IndicatorRepository by lazy {
        val db = AppDatabase.get(getApplication())
        IndicatorRepository(db.indicatorDao())
    }

    // ---------- Current coin ----------

    private val _symbol = MutableStateFlow("")
    val symbol: StateFlow<String> = _symbol.asStateFlow()

    fun setSymbol(newSymbol: String) {
        _symbol.value = newSymbol
    }

    // ---------- List screen ----------

    // All indicators plus the on/off state for the currently opened coin.
    val rows: StateFlow<List<IndicatorRow>> = _symbol
        .flatMapLatest { sym ->
            repository.observeAll().let { allFlow ->
                if (sym.isEmpty()) {
                    allFlow.map { list -> list.map { IndicatorRow(it, false) } }
                } else {
                    kotlinx.coroutines.flow.combine(
                        allFlow,
                        repository.observeEnabledIds(sym)
                    ) { list, enabledIds ->
                        val enabledSet = enabledIds.toSet()
                        list.map { IndicatorRow(it, it.id in enabledSet) }
                    }
                }
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    init {
        viewModelScope.launch { repository.seedBuiltInsIfNeeded() }
    }

    fun setEnabled(indicatorId: Long, enabled: Boolean) {
        val sym = _symbol.value
        if (sym.isEmpty()) return
        viewModelScope.launch { repository.setEnabled(sym, indicatorId, enabled) }
    }

    fun rename(id: Long, newName: String) {
        if (newName.isBlank()) return
        viewModelScope.launch { repository.rename(id, newName) }
    }

    fun duplicate(id: Long) {
        viewModelScope.launch { repository.duplicate(id) }
    }

    fun delete(id: Long) {
        viewModelScope.launch { repository.delete(id) }
    }

    // ---------- Editor screen ----------

    private val _editor = MutableStateFlow(EditorState())
    val editor: StateFlow<EditorState> = _editor.asStateFlow()

    private val _editorError = MutableStateFlow<String?>(null)
    val editorError: StateFlow<String?> = _editorError.asStateFlow()

    // Open a blank editor for a new indicator.
    fun startNewIndicator() {
        _editorError.value = null
        _editor.value = EditorState()
    }

    // Open an existing indicator for editing.
    fun startEditing(id: Long) {
        _editorError.value = null
        viewModelScope.launch {
            val item = repository.getById(id) ?: return@launch
            _editor.value = EditorState(
                id = item.id,
                name = item.name,
                code = item.code,
                originalName = item.name,
                originalCode = item.code
            )
        }
    }

    fun onNameChange(value: String) {
        _editor.update { it.copy(name = value) }
    }

    fun onCodeChange(value: String) {
        _editor.update { it.copy(code = value) }
    }

    // Saves the indicator. Validation (Step E) will be plugged in here later.
    // onDone(true) = saved, onDone(false) = not saved, see editorError.
    fun save(onDone: (Boolean) -> Unit) {
        val state = _editor.value
        if (state.name.isBlank()) {
            _editorError.value = "Please enter a name"
            onDone(false)
            return
        }
        if (state.code.isBlank()) {
            _editorError.value = "Code is empty"
            onDone(false)
            return
        }
        viewModelScope.launch {
            if (state.id == null) {
                repository.add(state.name, state.code)
            } else {
                repository.update(state.id, state.name, state.code)
            }
            _editorError.value = null
            _editor.update { it.copy(originalName = it.name, originalCode = it.code) }
            onDone(true)
        }
    }

    fun clearEditor() {
        _editorError.value = null
        _editor.value = EditorState()
    }
}