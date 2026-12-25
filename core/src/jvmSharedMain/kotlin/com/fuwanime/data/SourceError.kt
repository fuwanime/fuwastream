package com.fuwanime.data

/** Why a catalogue could not answer; each app maps these to its own translated text. */
enum class SourceError { NotFound, StreamUnavailable }

/** [source] is the catalogue id ("od", "kr", "ak", "rj", "opl", "ab") when the failure belongs to one, so the UI can name it. */
class SourceException(val error: SourceError, val source: String? = null) : Exception("$error${source?.let { " ($it)" }.orEmpty()}")
