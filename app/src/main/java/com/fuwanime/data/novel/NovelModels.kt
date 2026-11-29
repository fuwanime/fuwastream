package com.fuwanime.data.novel

/** One light-novel catalogue entry. [slug] is the source's URL slug (the stable id). */
data class Novel(
    val slug: String,
    val title: String,
    val cover: String = "",
    val synopsis: String = "",
    val genres: List<String> = emptyList(),
    val status: String = "",
    val rating: String = "",
)

/** A chapter is just its number; chapter titles are optional and often absent on the source. */
data class NovelChapter(val number: Int, val title: String = "")
