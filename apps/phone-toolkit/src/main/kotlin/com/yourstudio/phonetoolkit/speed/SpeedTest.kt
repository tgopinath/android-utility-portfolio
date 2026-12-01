package com.yourstudio.phonetoolkit.speed

import com.yourstudio.phonetoolkit.domain.SpeedMath
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.atomic.AtomicLong
import kotlin.coroutines.coroutineContext
import kotlin.random.Random

enum class SpeedPhase(val label: String) { Latency("Ping"), Download("Download"), Upload("Upload") }

data class SpeedProgress(val phase: SpeedPhase, val mbps: Double? = null, val pingMs: Double? = null, val fraction: Float = 0f)

data class SpeedResult(
    val downloadMbps: Double,
    val uploadMbps: Double,
    val pingMs: Double,
    val jitterMs: Double,
    val server: String,
    val bytesUsed: Long,
)

/** A speed-test backend. Only real measurements are returned; any failure throws. */
interface SpeedTestProvider {
    val name: String
    suspend fun run(limits: SpeedLimits, onProgress: (SpeedProgress) -> Unit): SpeedResult
}

/**
 * How long each direction runs and the most data it may use (protects mobile data plans). Downloads stop
 * exactly at the cap; uploads can overshoot by one 8 MB chunk per stream.
 */
data class SpeedLimits(val phaseMs: Long, val maxBytesPerPhase: Long, val streams: Int) {
    companion object {
        val Full = SpeedLimits(phaseMs = 10_000, maxBytesPerPhase = 480_000_000, streams = 4)
        val Light = SpeedLimits(phaseMs = 6_000, maxBytesPerPhase = 50_000_000, streams = 2)
    }
}

/**
 * Cloudflare's public speed-test endpoints, the ones used by speed.cloudflare.com and documented in
 * Cloudflare's open-source speedtest library (github.com/cloudflare/speedtest):
 * GET /__down?bytes=N returns N bytes, POST /__up accepts a body. No key, no account.
 */
class CloudflareSpeedTest(private val base: String = "https://speed.cloudflare.com") : SpeedTestProvider {
    override val name = "Cloudflare"

    private companion object {
        const val WARMUP_MS = 1_500L
        const val DOWN_CHUNK = 25_000_000
        const val UP_CHUNK = 8_000_000
        const val BUFFER = 64 * 1024
        const val TIMEOUT_MS = 10_000
    }

    override suspend fun run(limits: SpeedLimits, onProgress: (SpeedProgress) -> Unit): SpeedResult = withContext(Dispatchers.IO) {
        val (pings, server) = latency(onProgress)
        val down = transfer(SpeedPhase.Download, limits, onProgress) { bytes -> download(bytes, limits.maxBytesPerPhase) }
        val up = transfer(SpeedPhase.Upload, limits, onProgress) { bytes -> upload(bytes) }
        SpeedResult(
            downloadMbps = down.first,
            uploadMbps = up.first,
            pingMs = SpeedMath.median(pings),
            jitterMs = SpeedMath.jitter(pings),
            server = server,
            bytesUsed = down.second + up.second,
        )
    }

    private fun open(path: String): HttpURLConnection =
        (URL(base + path).openConnection() as HttpURLConnection).apply {
            connectTimeout = TIMEOUT_MS; readTimeout = TIMEOUT_MS; useCaches = false
            setRequestProperty("Cache-Control", "no-store")
        }

    /** Round-trip time of empty requests on a warm connection, minus the time the server says it spent. */
    private suspend fun latency(onProgress: (SpeedProgress) -> Unit): Pair<List<Double>, String> {
        val samples = mutableListOf<Double>()
        var server = ""
        repeat(13) { i ->
            coroutineContext.ensureActive()
            val c = open("/__down?bytes=0")
            try {
                val t0 = System.nanoTime()
                val code = c.responseCode
                val ms = (System.nanoTime() - t0) / 1e6
                if (code !in 200..299) throw IOException("Speed-test server answered $code")
                c.inputStream.use { it.readBytes() }
                server = c.getHeaderField("colo") ?: c.getHeaderField("cf-meta-colo") ?: server
                val serverTime = SpeedMath.serverMillis(c.headerFields["Server-Timing"]?.filterNot { "desc=" in it }?.joinToString(","))
                if (i > 0) { // the first request includes connection set-up
                    samples += (ms - serverTime).takeIf { it > 0 } ?: ms
                    onProgress(SpeedProgress(SpeedPhase.Latency, pingMs = SpeedMath.median(samples), fraction = i / 12f))
                }
            } finally { c.disconnect() }
        }
        return samples to server
    }

    /**
     * Runs [streams] parallel transfers for [SpeedLimits.phaseMs], reporting a rolling speed. The result
     * ignores the first [WARMUP_MS] while TCP ramps up. Returns Mbps and the bytes actually moved.
     */
    private suspend fun transfer(
        phase: SpeedPhase,
        limits: SpeedLimits,
        onProgress: (SpeedProgress) -> Unit,
        oneRequest: suspend (AtomicLong) -> Unit,
    ): Pair<Double, Long> = coroutineScope {
        val bytes = AtomicLong()
        val start = System.nanoTime()
        val deadline = start + limits.phaseMs * 1_000_000
        var warmBytes = -1L; var warmAt = 0L
        val failures = AtomicLong()
        val workers = List(limits.streams) {
            launch {
                while (isActive && System.nanoTime() < deadline && bytes.get() < limits.maxBytesPerPhase) {
                    try { oneRequest(bytes) } catch (e: IOException) {
                        if (failures.incrementAndGet() > 6) throw e
                    }
                }
            }
        }
        var lastBytes = 0L; var lastAt = start; var rolling = 0.0
        while (workers.any { it.isActive }) {
            delay(200)
            val now = System.nanoTime(); val b = bytes.get()
            if (warmBytes < 0 && now - start >= WARMUP_MS * 1_000_000) { warmBytes = b; warmAt = now }
            val instant = SpeedMath.mbps(b - lastBytes, now - lastAt)
            rolling = if (rolling == 0.0) instant else rolling * 0.7 + instant * 0.3
            lastBytes = b; lastAt = now
            onProgress(SpeedProgress(phase, mbps = rolling, fraction = ((now - start) / (limits.phaseMs * 1e6)).toFloat().coerceIn(0f, 1f)))
            if (now >= deadline || b >= limits.maxBytesPerPhase) break
        }
        workers.forEach { it.cancel() }
        val end = System.nanoTime(); val total = bytes.get()
        if (total == 0L) throw IOException("No data could be transferred")
        val mbps = if (warmBytes >= 0 && end - warmAt > 500_000_000) SpeedMath.mbps(total - warmBytes, end - warmAt) else SpeedMath.mbps(total, end - start)
        mbps to total
    }

    private suspend fun download(counter: AtomicLong, cap: Long) {
        val c = open("/__down?bytes=$DOWN_CHUNK")
        try {
            if (c.responseCode !in 200..299) throw IOException("Speed-test server answered ${c.responseCode}")
            c.inputStream.use { input ->
                val buf = ByteArray(BUFFER)
                while (true) {
                    coroutineContext.ensureActive()
                    val n = input.read(buf)
                    if (n < 0) break
                    if (counter.addAndGet(n.toLong()) >= cap) break // data cap reached: drop the rest of this response
                }
            }
        } finally { c.disconnect() }
    }

    private val payload = ByteArray(BUFFER).also { Random.nextBytes(it) } // random so nothing on the path can compress it

    private suspend fun upload(counter: AtomicLong) {
        val c = open("/__up").apply {
            requestMethod = "POST"; doOutput = true
            setFixedLengthStreamingMode(UP_CHUNK)
            setRequestProperty("Content-Type", "application/octet-stream")
        }
        try {
            c.outputStream.use { out ->
                var sent = 0
                while (sent < UP_CHUNK) {
                    coroutineContext.ensureActive()
                    val n = minOf(BUFFER, UP_CHUNK - sent)
                    out.write(payload, 0, n)
                    sent += n; counter.addAndGet(n.toLong())
                }
            }
            if (c.responseCode !in 200..299) throw IOException("Speed-test server answered ${c.responseCode}")
        } finally { c.disconnect() }
    }
}
