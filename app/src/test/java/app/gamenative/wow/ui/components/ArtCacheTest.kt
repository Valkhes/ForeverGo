package app.gamenative.wow.ui.components

import java.io.File
import java.nio.file.Files
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Test

class ArtCacheTest {

    @Test
    fun concurrentLoadsOfOneFileAllSucceed() {
        val file = File(Files.createTempDirectory("art").toFile(), "icon.img")
        val bothWriting = CountDownLatch(2)
        val pool = Executors.newFixedThreadPool(2)
        val results = (1..2).map {
            pool.submit<File?> {
                cacheOnce(file) { temp ->
                    bothWriting.countDown()
                    bothWriting.await(5, TimeUnit.SECONDS)
                    temp.writeText("<svg/>")
                    true
                }
            }
        }.map { it.get(10, TimeUnit.SECONDS) }
        pool.shutdown()
        assertEquals(listOf(file, file), results)
        assertEquals("<svg/>", file.readText())
        assertEquals(listOf("icon.img"), file.parentFile!!.list()!!.toList())
    }

    @Test
    fun computeSampleSizeDownsamplesIconsWithoutUpscalingSmallImages() {
        // 1024px icon targeting ~192px decodes at 1/4 (256px) instead of full 1024px.
        assertEquals(4, ArtCache.computeSampleSize(1024, 1024, 192))
        // 2048px screenshot targeting 1600px stays at 1; 3840px downsamples to 1/2 (1920px).
        assertEquals(1, ArtCache.computeSampleSize(2048, 1080, ArtCache.MAX_WIDTH))
        assertEquals(2, ArtCache.computeSampleSize(3840, 2160, ArtCache.MAX_WIDTH))
        // Small 64px icon stays at 1.
        assertEquals(1, ArtCache.computeSampleSize(64, 64, 192))
    }

    @Test
    fun aCanceledLoadIsTakenOverByTheNextCaller() = runBlocking {
        val calls = AtomicInteger(0)
        val first = launch { ArtCache.deduplicate("canceled") { calls.incrementAndGet(); delay(60_000); null } }
        yield()
        val second = async { ArtCache.deduplicate("canceled") { calls.incrementAndGet(); null } }
        yield()
        first.cancel()
        withTimeout(5_000) { second.await() }
        assertEquals(2, calls.get())
    }

    @Test
    fun deduplicateRunsLoaderOnceForConcurrentCallers() = runBlocking {
        val calls = AtomicInteger(0)
        val a = async {
            ArtCache.deduplicate("https://example.test/icon.png@w192") {
                calls.incrementAndGet()
                delay(50)
                null
            }
        }
        val b = async {
            ArtCache.deduplicate("https://example.test/icon.png@w192") {
                calls.incrementAndGet()
                delay(50)
                null
            }
        }
        a.await()
        b.await()
        assertEquals(1, calls.get())
    }
}
