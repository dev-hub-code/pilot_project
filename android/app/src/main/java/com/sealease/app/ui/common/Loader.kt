package com.sealease.app.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.sealease.app.data.ApiException
import kotlinx.coroutines.launch

sealed interface Load<out T> {
    data object Loading : Load<Nothing>
    data class Ready<T>(val value: T) : Load<T>
    data class Failed(val message: String) : Load<Nothing>
}

/**
 * A screen's data and the actions on it. Kept in a ViewModel, so it survives rotation and coming back to the screen;
 * a refresh keeps showing the old data while the new loads.
 */
class Loader<T>(private val load: suspend () -> T) : ViewModel() {

    var state: Load<T> by mutableStateOf(Load.Loading)
        private set
    var refreshing by mutableStateOf(false)
        private set
    /** An action is running: buttons are disabled meanwhile. */
    var busy by mutableStateOf(false)
        private set
    /** The outcome of the last action, to show once (snackbar). */
    var message by mutableStateOf<String?>(null)

    init {
        refresh()
    }

    fun refresh() {
        viewModelScope.launch {
            refreshing = true
            state = try {
                Load.Ready(load())
            } catch (e: ApiException) {
                if (state is Load.Ready) { message = e.message; state } else Load.Failed(e.message.orEmpty())
            } finally {
                refreshing = false
            }
        }
    }

    /**
     * Runs an action, says how it went, and reloads. onDone gets the action's result, only when it worked. A failure
     * goes to onError when given (a form showing the backend's field errors), and to the snackbar otherwise.
     */
    fun <R> act(
        success: String?,
        action: suspend () -> R,
        onDone: (R) -> Unit = {},
        onError: ((ApiException) -> Unit)? = null,
        reload: Boolean = true,
    ) {
        if (busy) return
        viewModelScope.launch {
            busy = true
            try {
                val result = action()
                message = success
                onDone(result)
                if (reload) refresh()
            } catch (e: ApiException) {
                if (onError != null) onError(e) else message = e.message
            } finally {
                busy = false
            }
        }
    }
}

/**
 * Reloads when the screen comes back into view (back from another screen, or from another app such as the bank's),
 * not when it is first shown.
 */
@Composable
fun RefreshOnResume(loader: Loader<*>) {
    // Saved, not just remembered: opening another screen on top disposes this one, and a plain remember would come
    // back as "not shown yet" and skip the reload it is here for.
    var shown by rememberSaveable { mutableStateOf(false) }
    LifecycleResumeEffect(loader) {
        if (shown) loader.refresh() else shown = true
        onPauseOrDispose { }
    }
}

/** The screen's Loader, one per key and back-stack entry. */
@Composable
fun <T> rememberLoader(key: String, load: suspend () -> T): Loader<T> = viewModel(key = key) { Loader(load) }
