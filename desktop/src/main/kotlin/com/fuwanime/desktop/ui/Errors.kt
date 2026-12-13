package com.fuwanime.desktop.ui

import androidx.compose.runtime.Composable
import com.fuwanime.data.SourceError
import com.fuwanime.data.SourceException
import com.fuwanime.desktop.res.Res
import com.fuwanime.desktop.res.common_error_anime_not_found
import com.fuwanime.desktop.res.common_error_connect
import com.fuwanime.desktop.res.common_error_generic
import com.fuwanime.desktop.res.common_error_no_internet
import com.fuwanime.desktop.res.common_error_stream_unavailable
import com.fuwanime.desktop.res.common_error_timeout
import com.fuwanime.desktop.res.desktop_error_from_source
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

/** Catalogue ids as the names people know. They are brand names, so they are not translated. */
fun sourceName(id: String?): String? = when (id) {
    "od" -> "Otakudesu"
    "kr" -> "Kuramanime"
    "ak" -> "Animekompi"
    "rj" -> "Rajadonghua"
    else -> null
}

/** The message for a failure and, when the failure belongs to one catalogue, that catalogue's name. */
fun errorMessage(error: Throwable): Pair<StringResource, String?> = when (error) {
    is SourceException -> Pair(
        when (error.error) {
            SourceError.NotFound -> Res.string.common_error_anime_not_found
            SourceError.StreamUnavailable -> Res.string.common_error_stream_unavailable
        },
        sourceName(error.source),
    )
    is java.net.UnknownHostException -> Res.string.common_error_no_internet to null
    is java.net.SocketTimeoutException -> Res.string.common_error_timeout to null
    is java.io.IOException -> Res.string.common_error_connect to null
    else -> Res.string.common_error_generic to null
}

/** Every error says which source failed when one did ("Kuramanime: Stream tidak tersedia"). */
@Composable
fun errorText(error: Throwable): String {
    val (message, source) = errorMessage(error)
    return if (source == null) stringResource(message) else stringResource(Res.string.desktop_error_from_source, source, stringResource(message))
}
