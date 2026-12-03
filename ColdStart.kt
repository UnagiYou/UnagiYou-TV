package com.tensei.ytxtube

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.atomic.AtomicBoolean

/** Cold-start timings (since process start) and the "after the home feed" gate for background work. */
object ColdStart {
    private val handler = Handler(Looper.getMainLooper())
    private val waiting = java.util.concurrent.CopyOnWriteArrayList<() -> Unit>()

    @Volatile var homeReady = false
        private set

    var appMs by mutableStateOf<Long?>(null)
        private set
    var uiMs by mutableStateOf<Long?>(null)
        private set
    var homeMs by mutableStateOf<Long?>(null)
        private set
    var homeCached by mutableStateOf(false)
        private set
    var freshMs by mutableStateOf<Long?>(null)
        private set

    fun sinceStart(): Long = SystemClock.elapsedRealtime() - android.os.Process.getStartElapsedRealtime()

    fun appReady() { appMs = sinceStart(); Diag.add("COLD application ready at ${appMs}ms since process start") }
    fun uiFrame() { if (uiMs == null) { uiMs = sinceStart(); Diag.add("COLD first UI frame at ${uiMs}ms") } }

    /** First time the home list has content: from the saved copy or from the network. */
    fun homeShown(cached: Boolean) {
        if (homeMs == null) {
            homeMs = sinceStart(); homeCached = cached
            Diag.add("COLD home list visible at ${homeMs}ms (${if (cached) "saved copy" else "network"})")
        }
    }

    /** The fresh home feed finished (success or failure): background work may start. */
    fun homeFresh(ok: Boolean, items: Int) {
        if (freshMs == null) { freshMs = sinceStart(); Diag.add("COLD fresh home feed ${if (ok) "loaded ($items items)" else "FAILED"} at ${freshMs}ms") }
        open()
    }

    private fun open() {
        if (homeReady) return
        homeReady = true
        waiting.forEach { handler.post(it) }
        waiting.clear()
    }

    /** Run [action] on the main thread once the home feed is done, or after [maxWaitMs] at the latest. */
    fun afterHome(maxWaitMs: Long, action: () -> Unit) {
        val once = AtomicBoolean(false)
        val run = { if (once.compareAndSet(false, true)) action() }
        if (homeReady) { handler.post(run); return }
        waiting.add(run)
        handler.postDelayed(run, maxWaitMs)
    }

    suspend fun awaitHome(maxMs: Long) {
        var waited = 0L
        while (!homeReady && waited < maxMs) { kotlinx.coroutines.delay(100); waited += 100 }
    }
}

/** Last home feed saved to disk, shown at once on the next launch while the fresh feed loads. */
object HomeCache {
    private const val PREFS = "home_cache"

    fun save(context: Context, signedIn: Boolean, videos: List<VideoItem>, shorts: List<VideoItem>) {
        if (videos.isEmpty()) return
        runCatching {
            fun arr(list: List<VideoItem>) = JSONArray().also { a ->
                list.take(40).forEach { v ->
                    a.put(JSONObject().put("id", v.id).put("t", v.title).put("c", v.channel).put("cu", v.channelUrl ?: JSONObject.NULL)
                        .put("th", v.thumbnail ?: JSONObject.NULL).put("av", v.avatar ?: JSONObject.NULL)
                        .put("d", v.durationSec).put("v", v.views).put("u", v.uploaded ?: JSONObject.NULL)
                        .put("l", v.isLive).put("s", v.isShort))
                }
            }
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putBoolean("signedIn", signedIn).putString("videos", arr(videos).toString())
                .putString("shorts", arr(shorts).toString()).apply()
        }
    }

    fun load(context: Context, signedIn: Boolean): Pair<List<VideoItem>, List<VideoItem>>? = runCatching {
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (!p.contains("videos") || p.getBoolean("signedIn", false) != signedIn) return null
        fun parse(s: String?): List<VideoItem> {
            val a = JSONArray(s ?: return emptyList())
            return (0 until a.length()).map { i ->
                val o = a.getJSONObject(i)
                fun str(k: String) = if (o.isNull(k)) null else o.getString(k)
                VideoItem(o.getString("id"), o.getString("t"), o.getString("c"), str("cu"), str("th"), str("av"),
                    o.getLong("d"), o.getLong("v"), str("u"), isLive = o.optBoolean("l"), isShort = o.optBoolean("s"))
            }
        }
        val videos = parse(p.getString("videos", null))
        if (videos.isEmpty()) null else videos to parse(p.getString("shorts", null))
    }.getOrNull()
}

/** "Fast start" test switch: skip the extractor's iOS-client lookup (one fewer request per video). Default off. */
object FastStart {
    private const val KEY = "fast_start_skip_ios"
    private var prefs: android.content.SharedPreferences? = null
    var enabled by mutableStateOf(false)
        private set

    fun init(context: Context) {
        prefs = context.getSharedPreferences("appearance", Context.MODE_PRIVATE)
        enabled = prefs!!.getBoolean(KEY, false)
        apply()
    }

    fun setOn(value: Boolean) {
        enabled = value
        prefs?.edit()?.putBoolean(KEY, value)?.apply()
        apply()
        StreamCache.invalidateAll()
    }

    private fun apply() {
        org.schabi.newpipe.extractor.services.youtube.extractors.YoutubeStreamExtractor.setFetchIosClient(!enabled)
        Diag.add("SETTING fast start (skip iOS client) = $enabled")
    }
}
