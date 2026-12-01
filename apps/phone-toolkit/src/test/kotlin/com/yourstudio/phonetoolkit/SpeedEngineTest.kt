package com.yourstudio.phonetoolkit

import com.sun.net.httpserver.HttpServer
import com.yourstudio.phonetoolkit.speed.CloudflareSpeedTest
import com.yourstudio.phonetoolkit.speed.SpeedLimits
import com.yourstudio.phonetoolkit.speed.SpeedPhase
import com.yourstudio.phonetoolkit.speed.SpeedProgress
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.IOException
import java.net.InetSocketAddress
import java.util.concurrent.atomic.AtomicLong

/**
 * Runs the real speed-test engine against a local server that speaks the same two endpoints,
 * so the measurement code is exercised end to end without touching the internet.
 */
class SpeedEngineTest {
    private lateinit var server: HttpServer
    private val uploaded = AtomicLong()
    private var failAll = false

    @Before fun start() {
        server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/__down") { ex ->
            if (failAll) { ex.sendResponseHeaders(503, -1); ex.close(); return@createContext }
            val bytes = ex.requestURI.query.substringAfter("bytes=").toLong()
            ex.responseHeaders.add("colo", "TST")
            ex.responseHeaders.add("Server-Timing", "cfSpeedWorker;dur=1")
            ex.sendResponseHeaders(200, if (bytes == 0L) -1 else bytes)
            if (bytes > 0) ex.responseBody.use { out ->
                val buf = ByteArray(64 * 1024); var left = bytes
                while (left > 0) { val n = minOf(buf.size.toLong(), left).toInt(); try { out.write(buf, 0, n) } catch (_: IOException) { break }; left -= n }
            }
            ex.close()
        }
        server.createContext("/__up") { ex ->
            val n = ex.requestBody.use { it.readBytes().size }
            uploaded.addAndGet(n.toLong())
            ex.sendResponseHeaders(200, -1); ex.close()
        }
        server.executor = java.util.concurrent.Executors.newFixedThreadPool(8)
        server.start()
    }

    @After fun stop() = server.stop(0)

    private fun base() = "http://127.0.0.1:${server.address.port}"

    @Test fun measuresAllThreePhases() = runBlocking {
        val phases = mutableSetOf<SpeedPhase>()
        val r = CloudflareSpeedTest(base()).run(SpeedLimits(phaseMs = 2_500, maxBytesPerPhase = 60_000_000, streams = 2)) { p: SpeedProgress -> phases += p.phase }
        assertEquals(setOf(SpeedPhase.Latency, SpeedPhase.Download, SpeedPhase.Upload), phases)
        assertEquals("TST", r.server)
        assertTrue("download ${r.downloadMbps}", r.downloadMbps > 0)
        assertTrue("upload ${r.uploadMbps}", r.uploadMbps > 0)
        assertTrue(r.pingMs >= 0 && r.jitterMs >= 0)
        assertTrue(uploaded.get() > 0)
        assertTrue(r.bytesUsed > uploaded.get())
    }

    @Test fun dataCapStopsEarly() = runBlocking {
        val t0 = System.nanoTime()
        val r = CloudflareSpeedTest(base()).run(SpeedLimits(phaseMs = 20_000, maxBytesPerPhase = 3_000_000, streams = 1)) {}
        assertTrue("took ${(System.nanoTime() - t0) / 1e9}s", System.nanoTime() - t0 < 15_000_000_000L)
        assertTrue("used ${r.bytesUsed}", r.bytesUsed < 3_000_000 + 64 * 1024 + 8_000_000 + 1)
    }

    @Test fun serverErrorFailsInsteadOfInventingAResult() {
        failAll = true
        assertThrows(IOException::class.java) { runBlocking { CloudflareSpeedTest(base()).run(SpeedLimits.Light) {} } }
    }
}
