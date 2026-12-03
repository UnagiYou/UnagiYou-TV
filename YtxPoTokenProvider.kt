package com.tensei.ytxtube

import android.util.Log
import com.tensei.ytxtube.potoken.PoTokenGenerator
import org.schabi.newpipe.extractor.services.youtube.PoTokenProvider
import org.schabi.newpipe.extractor.services.youtube.PoTokenResult

class YtxPoTokenProvider(private val generator: PoTokenGenerator) : PoTokenProvider {
    companion object {
        private const val TAG = "YtxPoTokenProvider"
        // One stable guest id per app run; a new id each call forced a new token WebView every time.
        private val GUEST_SESSION = "guest_" + System.currentTimeMillis()
        /** The session id the provider will use, so the pre-initialised token WebView is reused by the first video. */
        fun sessionId(): String = Account.visitorData() ?: GUEST_SESSION
        private class Cached(val at: Long, val result: PoTokenResult)
        private val cache = java.util.concurrent.ConcurrentHashMap<String, Cached>()
    }

    private fun resolvePoToken(videoId: String?): PoTokenResult? {
        videoId ?: return null
        val sessionId = sessionId()
        val key = "$sessionId|$videoId"
        // One extraction asks for the token once per client; reuse it for a few minutes.
        cache[key]?.takeIf { System.currentTimeMillis() - it.at < 5 * 60_000L }?.let { return it.result }
        if (cache.size > 64) cache.clear()
        val tPo = android.os.SystemClock.elapsedRealtime()
        return try {
            val res = generator.getWebClientPoToken(videoId, sessionId)
            Diag.add("POTOKEN ${Diag.short(videoId)} ${if (res == null) "none" else "ok"} in ${android.os.SystemClock.elapsedRealtime() - tPo}ms")
            res ?: return null
            PoTokenResult(
                sessionId,
                res.playerRequestPoToken,
                res.streamingDataPoToken
            ).also { cache[key] = Cached(System.currentTimeMillis(), it) }
        } catch (e: Exception) {
            Diag.add("POTOKEN ${Diag.short(videoId)} FAILED ${e.javaClass.simpleName} after ${android.os.SystemClock.elapsedRealtime() - tPo}ms")
            Log.w(TAG, "Failed to generate PoToken for $videoId: ${e.message}")
            null
        }
    }

    override fun getWebClientPoToken(videoId: String?): PoTokenResult? = resolvePoToken(videoId)

    override fun getWebEmbedClientPoToken(videoId: String?): PoTokenResult? = resolvePoToken(videoId)

    override fun getAndroidClientPoToken(videoId: String?): PoTokenResult? = resolvePoToken(videoId)

    override fun getIosClientPoToken(videoId: String?): PoTokenResult? = resolvePoToken(videoId)
}

/** Lets background work see whether the token generator is in use. */
object PoHolder { @Volatile var gen: PoTokenGenerator? = null }
