package com.fuwanime.data.backup

import com.squareup.moshi.JsonClass

/** The two fields every backup file starts with; read before the body to refuse a newer format. */
@JsonClass(generateAdapter = true)
data class BackupHeader(val format: Int?, val app: String?)
