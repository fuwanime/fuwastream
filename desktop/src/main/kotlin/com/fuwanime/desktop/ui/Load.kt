package com.fuwanime.desktop.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.produceState
import com.fuwanime.util.runSuspendCatching

/** What a screen knows about one piece of remote data. */
sealed interface Load<out T> {
    data object Loading : Load<Nothing>
    data class Ready<T>(val value: T) : Load<T>
    data class Failed(val error: Throwable) : Load<Nothing>
}

fun <T> Result<T>.toLoad(): Load<T> = fold({ Load.Ready(it) }, { Load.Failed(it) })

/** Loads again whenever a key changes; pass a retry counter as a key to offer "try again". */
@Composable
fun <T> rememberLoad(vararg keys: Any?, block: suspend () -> Result<T>): State<Load<T>> =
    produceState<Load<T>>(Load.Loading, *keys) {
        value = Load.Loading
        value = runSuspendCatching { block().getOrThrow() }.toLoad()
    }
