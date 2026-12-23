package com.fuwanime.ui.manga

import androidx.lifecycle.viewModelScope
import com.fuwanime.data.manga.KakaMangaSource
import com.fuwanime.data.manga.MangaRepository
import com.fuwanime.data.manga.ShChapterListDto
import com.fuwanime.data.manga.ShDetailDto
import com.fuwanime.data.manga.ShListDto
import com.fuwanime.data.manga.ShMangaDto
import com.fuwanime.data.manga.ShMetaDto
import com.fuwanime.data.manga.ShPagesDto
import com.fuwanime.data.manga.ShinigamiApi
import com.fuwanime.data.manga.ShinigamiSource
import java.io.IOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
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
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** The Explore search with Shinigami answering at once and every KakaManga mirror hanging until the test ends. */
@OptIn(ExperimentalCoroutinesApi::class)
class MangaExploreSearchTest {
    private val main = Executors.newSingleThreadExecutor().asCoroutineDispatcher()
    private val release = CountDownLatch(1)
    private val started = mutableListOf<MangaExploreViewModel>()

    private class FakeApi(private val pages: Int = 1) : ShinigamiApi {
        override suspend fun list(offset: Int, limit: Int, sort: String?, query: String?, format: String?): ShListDto {
            val page = offset / limit + 1
            if (query == null || page > pages) return ShListDto()
            return ShListDto(List(limit) { ShMangaDto(mangaId = "$query-$page-$it", title = "$query $page $it") }, ShMetaDto(hasNext = page < pages))
        }
        override suspend fun detail(id: String) = ShDetailDto()
        override suspend fun chapters(id: String, limit: Int, sortBy: String, sortOrder: String) = ShChapterListDto()
        override suspend fun pages(chapterId: String) = ShPagesDto()
    }

    private val hanging = OkHttpClient.Builder().addInterceptor {
        release.await(10, TimeUnit.SECONDS)
        throw IOException("connect timed out")
    }.build()

    private fun viewModel(api: FakeApi, kaka: Boolean = true) =
        MangaExploreViewModel(MangaRepository({ "id" }, shinigami = ShinigamiSource(api), kakaManga = if (kaka) KakaMangaSource(hanging) else null)).also { started += it }

    /** The first state that matches; fails when it takes longer than a stuck source would be worth waiting for. */
    private suspend fun MangaExploreViewModel.await(match: (MangaExploreState) -> Boolean) = withTimeout(5_000) { state.first(match) }

    @Before fun setMain() = Dispatchers.setMain(main)
    @After fun tearDown() {
        release.countDown()
        // A search still running when Main goes away throws uncaught, and the next runTest in the JVM fails for it.
        runBlocking { started.forEach { it.viewModelScope.coroutineContext.job.cancelAndJoin() } }
        Dispatchers.resetMain()
        main.close()
    }

    @Test fun showsHitsWhileAnotherSourceHangs() = runBlocking {
        val vm = viewModel(FakeApi())
        withContext(main) { vm.onQueryChange("naruto"); vm.start() }
        val s = vm.await { it.results.isNotEmpty() }
        assertEquals("naruto 1 0", s.results.first().title)
        assertTrue(s.loading)
        assertFalse("the footer still says more is coming", s.endReached)
    }

    @Test fun aNewQueryDoesNotWaitForTheOldOne() = runBlocking {
        val vm = viewModel(FakeApi())
        withContext(main) { vm.onQueryChange("naruto"); vm.start() }
        vm.await { it.results.isNotEmpty() }
        withContext(main) { vm.onQueryChange("bleach") }
        val s = vm.await { it.results.any { m -> m.title.startsWith("bleach") } }
        assertTrue(s.results.none { it.title.startsWith("naruto") })
    }

    @Test fun laterPagesStillLoadOnceEverySourceAnswered() = runBlocking {
        val vm = viewModel(FakeApi(pages = 2), kaka = false)
        withContext(main) { vm.onQueryChange("naruto"); vm.start() }
        val first = vm.await { !it.loading && it.results.isNotEmpty() }
        assertEquals(30, first.results.size)
        assertFalse(first.endReached)
        withContext(main) { vm.loadMore(first.generation) }
        val second = vm.await { it.results.size == 60 && !it.loadingMore }
        assertTrue(second.endReached)
        assertEquals(first.results, second.results.take(30))
    }

    @Test fun noHitsAnywhereEndsAsAnEmptyList() = runBlocking {
        val vm = viewModel(FakeApi(pages = 0), kaka = false)
        withContext(main) { vm.onQueryChange("zzz"); vm.start() }
        val s = vm.await { !it.loading }
        assertTrue(s.results.isEmpty() && s.endReached)
    }
}
