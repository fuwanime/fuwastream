package com.fuwanime

import android.app.Application
import android.content.Context
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.fuwanime.data.AnimeRepository
import com.fuwanime.data.LibraryRepository
import com.fuwanime.data.local.FuwaDatabase
import com.fuwanime.data.local.SettingsStore
import com.fuwanime.data.manga.MangaRepository
import com.fuwanime.data.remote.AnimeDto
import com.fuwanime.data.remote.ApiResponse
import com.fuwanime.data.remote.MovieListData
import com.fuwanime.data.remote.OtakudesuSource
import com.fuwanime.ui.explore.ExploreUiState
import com.fuwanime.ui.explore.ExploreViewModel
import com.fuwanime.ui.explore.SearchKind
import java.io.IOException
import java.util.concurrent.Executors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** What the Explore search box shows for a keyword, down to the state the screen draws. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class ExploreSearchTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val main = Executors.newSingleThreadExecutor().asCoroutineDispatcher()
    private val settings = SettingsStore(context)
    private lateinit var db: FuwaDatabase
    private val started = mutableListOf<ExploreViewModel>()

    /** The main catalogue: browsing lists Naruto, and the only keyword with a hit is Blue Lock. */
    private class BlueLockApi : FakeAnimeApi() {
        override suspend fun explore(page: Int, sort: String, keyword: String): ApiResponse<MovieListData> {
            super.explore(page, sort, keyword)
            val hits = when {
                page != 0 -> emptyList()
                keyword.isEmpty() -> listOf(AnimeDto(id = "1", title = "Naruto"))
                keyword == "blue lock" -> listOf(AnimeDto(id = "4619", title = "Blue Lock"))
                else -> emptyList()
            }
            return ApiResponse(data = MovieListData(hits))
        }
    }

    private val unreachable = OtakudesuSource(OkHttpClient.Builder().addInterceptor { throw IOException("blocked") }.build())

    @Before fun setUp() {
        Dispatchers.setMain(main)
        db = Room.inMemoryDatabaseBuilder(context, FuwaDatabase::class.java).allowMainThreadQueries().build()
    }

    @After fun tearDown() {
        runBlocking {
            started.forEach { it.viewModelScope.coroutineContext.job.cancelAndJoin() }
            settings.setSearchKind("")
        }
        Dispatchers.resetMain()
        main.close()
        db.close()
    }

    /** Opens Explore, types [query] and returns the state once every catalogue has answered. */
    private suspend fun search(query: String, otakudesu: OtakudesuSource? = null): ExploreUiState {
        val vm = withContext(main) {
            ExploreViewModel(AnimeRepository(BlueLockApi(), otakudesu = otakudesu), LibraryRepository(db), MangaRepository({ "id" }), settings, SavedStateHandle())
        }
        started += vm
        withTimeout(10_000) { vm.state.first { it.endReached || it.results.isNotEmpty() } }
        withContext(main) { vm.submitSearch(query) }
        return withTimeout(10_000) {
            vm.state.first { it.filters.query == query && it.endReached && !it.loading && !it.loadingMore && !it.mangaLoading && !it.kuramanimeLoading && !it.animekompiLoading && !it.otakudesuLoading }
        }
    }

    @Test fun mangaOnlyChoiceSavedByAnOlderVersionDoesNotHideAnime() = runBlocking {
        settings.setSearchKind(SearchKind.MANGA.name)
        assertEquals(listOf("Blue Lock"), search("blue lock").results.map { it.title })
    }

    @Test fun savedChoiceThatStillShowsAnimeIsKept() = runBlocking {
        settings.setSearchKind(SearchKind.ALL.name)
        val s = search("blue lock")
        assertEquals(SearchKind.ALL, s.filters.kind)
        assertEquals(listOf("Blue Lock"), s.results.map { it.title })
    }

    @Test fun anEmptyListSaysWhenACatalogueCouldNotBeReached() = runBlocking {
        val s = search("judul lain", otakudesu = unreachable)
        assertTrue(s.results.isEmpty())
        assertNull(s.error)
        assertTrue(s.sourceFailed)
    }

    @Test fun aTitleNobodyHasIsJustNotFound() = runBlocking {
        val s = search("judul lain")
        assertTrue(s.results.isEmpty())
        assertFalse(s.sourceFailed)
    }
}
