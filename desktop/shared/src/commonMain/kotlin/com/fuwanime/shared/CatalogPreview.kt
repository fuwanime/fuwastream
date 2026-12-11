package com.fuwanime.shared

/**
 * Small, platform-free catalogue slice used by the desktop UI while the Android repositories are
 * still being split into a shared module. Values mirror the current FuwaStream home screen; once
 * the real data layer is portable, this object is replaced by a repository.
 */
data class PreviewTitle(
    val id: String,
    val title: String,
    val meta: String,
    val episodeLabel: String,
    val badge: String? = null,
    val posterColor: Long,
    val progress: Float = 0f,
    val synopsis: String = "",
)

data class PreviewSection(
    val title: String,
    val subtitle: String? = null,
    val items: List<PreviewTitle>,
)

object PreviewCatalog {
    val hero = PreviewTitle(
        id = "xian-ni",
        title = "Xian Ni",
        meta = "4 musim ini · Action · Adventure · Fantasy",
        episodeLabel = "Episode 45",
        badge = "TRENDING",
        posterColor = 0xFF174EA6,
        progress = 0.62f,
        synopsis = "Perjalanan seorang pemuda menembus dunia kultivasi, dari debu sampai ke puncak.",
    )

    val continueWatching = listOf(
        PreviewTitle(
            id = "one-piece",
            title = "One Piece",
            meta = "Episode 1180 · 23 menit tersisa",
            episodeLabel = "EP 1180",
            badge = "LANJUT",
            posterColor = 0xFFB42318,
            progress = 0.41f,
        ),
        PreviewTitle(
            id = "shen-yin",
            title = "Shen Yin Wangzuo",
            meta = "Episode 48 · 7 menit tersisa",
            episodeLabel = "EP 48",
            posterColor = 0xFF6D28D9,
            progress = 0.78f,
        ),
        PreviewTitle(
            id = "my-disciples",
            title = "My Disciples Are All Big Villains",
            meta = "Chapter 586 · 3 menit tersisa",
            episodeLabel = "CH 586",
            badge = "MANGA",
            posterColor = 0xFF0F766E,
            progress = 0.24f,
        ),
    )

    val latest = listOf(
        PreviewTitle("aquarion", "Aquarion Evol", "Episode 1.2 · 5 jam lalu", "EP 1.2", "BARU", 0xFF075985),
        PreviewTitle("kikansha", "Kikansha no Mahou wa Tokubetsu desu", "Episode 10 · 7 jam lalu", "EP 10", "BARU", 0xFF7C2D12),
        PreviewTitle("juuou", "Juuou Mujin Dandivine", "Episode 10 · 16 jam lalu", "EP 10", "BARU", 0xFF1E3A8A),
        PreviewTitle("xian-ni-2", "Xian Ni", "Episode 45 · 1 hari lalu", "EP 45", null, 0xFF374151),
        PreviewTitle("throne", "Throne of Seal", "Episode 208 · 1 hari lalu", "EP 208", "1080P", 0xFF854D0E),
        PreviewTitle("supreme", "Wu Shang Shen Di", "Episode 664 · 2 hari lalu", "EP 664", null, 0xFF3F6212),
        PreviewTitle("perfect-world", "Perfect World", "Episode 201 · 2 hari lalu", "EP 201", "1080P", 0xFF7E22CE),
        PreviewTitle("swallowed", "Swallowed Star", "Episode 153 · 3 hari lalu", "EP 153", null, 0xFF0C4A6E),
    )

    val genres = listOf("Semua", "Action", "Adventure", "Fantasy", "Romance", "Sci-Fi")
}
