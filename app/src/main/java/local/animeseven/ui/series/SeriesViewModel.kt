package local.animeseven.ui.series

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import local.animeseven.AppContainer
import local.animeseven.data.SeriesDetail
import local.animeseven.ui.SeriesCache
import local.animeseven.ui.errorText

class SeriesViewModel(private val c: AppContainer, private val id: Int) : ViewModel() {
    sealed interface Ui {
        data object Loading : Ui
        data class Error(val message: String) : Ui
        data class Ready(val detail: SeriesDetail) : Ui
    }

    private val _ui = MutableStateFlow<Ui>(SeriesCache.peek(id)?.let { Ui.Ready(it) } ?: Ui.Loading)
    val ui: StateFlow<Ui> = _ui.asStateFlow()

    init {
        load()
    }

    /** Shows the cached page at once (if any) and refreshes it from the web. */
    fun load() {
        if (_ui.value is Ui.Error) _ui.value = Ui.Loading
        viewModelScope.launch {
            try {
                _ui.value = Ui.Ready(SeriesCache.fetch(c.client, id))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (_ui.value !is Ui.Ready) _ui.value = Ui.Error(errorText(e))
            }
        }
    }
}
