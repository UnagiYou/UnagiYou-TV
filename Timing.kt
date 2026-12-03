package com.tensei.ytxtube

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** In-memory ring of recent diagnostic lines (no account data, no query strings, ids shortened). */
object Diag {
    private val lines = java.util.concurrent.ConcurrentLinkedDeque<String>()
    private val t0 = android.os.Process.getStartElapsedRealtime()
    fun short(id: String?) = if (id.isNullOrEmpty()) "-" else id.take(4) + "…"
    fun add(msg: String) {
        val t = (android.os.SystemClock.elapsedRealtime() - t0) / 1000f
        lines.add(String.format("[%7.2fs] %s", t, msg))
        while (lines.size > 400) lines.pollFirst()
    }
    fun dump(): String = buildString {
        append("UnagiYou ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}) ${if (BuildConfig.FORCE_TV) "TV" else "phone"}\n")
        append("Android ${android.os.Build.VERSION.RELEASE} / SDK ${android.os.Build.VERSION.SDK_INT}, ${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL}\n")
        append("Quality profile: ${QualityPreference.profileLabel}, HDR ${QualityPreference.hdrEnabled}\n")
        append("Times are seconds since app start. Hosts and paths only, no query strings.\n\n")
        lines.forEach { append(it).append('\n') }
    }
}

/** Test aid: shows how long each stage of opening a video took, in seconds. */
object OpenTiming {
    private const val KEY = "open_timing_overlay"
    private var prefs: android.content.SharedPreferences? = null

    var enabled by mutableStateOf(true)
        private set
    var streams by mutableStateOf<Long?>(null)
        private set
    var details by mutableStateOf<Long?>(null)
        private set
    var firstFrame by mutableStateOf<Long?>(null)
        private set
    var videoId by mutableStateOf("")
        private set

    fun init(context: Context) {
        prefs = context.getSharedPreferences("appearance", Context.MODE_PRIVATE)
        enabled = prefs!!.getBoolean(KEY, true)
    }

    fun setOn(value: Boolean) {
        enabled = value
        prefs?.edit()?.putBoolean(KEY, value)?.apply()
    }

    fun start(id: String) { videoId = id; streams = null; details = null; firstFrame = null; Diag.add("OPEN video ${Diag.short(id)}") }
    fun streamsReady(ms: Long) { if (streams == null) { streams = ms; Diag.add("  streams ready +${ms}ms") } }
    fun detailsReady(ms: Long) { if (details == null) { details = ms; Diag.add("  details ready +${ms}ms") } }
    fun firstFrame(ms: Long) { if (firstFrame == null) { firstFrame = ms; Diag.add("  FIRST FRAME +${ms}ms") } }
}

@Composable
fun OpenTimingOverlay() {
    if (!OpenTiming.enabled) return
    fun s(v: Long?) = v?.let { String.format("%.1fs", it / 1000f) } ?: "…"
    val chip = Modifier
        .clip(RoundedCornerShape(6.dp))
        .background(Color.Black.copy(alpha = 0.65f))
        .padding(horizontal = 6.dp, vertical = 2.dp)
    Box(Modifier.fillMaxSize().statusBarsPadding(), contentAlignment = Alignment.TopStart) {
        androidx.compose.foundation.layout.Column(Modifier.padding(start = 6.dp, top = 2.dp), verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(2.dp)) {
            Text(
                "start: app ${s(ColdStart.appMs)} · ui ${s(ColdStart.uiMs)} · home ${s(ColdStart.homeMs)}${if (ColdStart.homeCached) " (saved)" else ""} · fresh ${s(ColdStart.freshMs)}",
                color = Color.White, fontSize = 10.sp, modifier = chip,
            )
            if (TvMode.isTv) Text(TvNav.info, color = Color.White, fontSize = 10.sp, modifier = chip)
            if (OpenTiming.videoId.isNotEmpty()) Text(
                "streams ${s(OpenTiming.streams)} · details ${s(OpenTiming.details)} · first frame ${s(OpenTiming.firstFrame)}",
                color = Color.White, fontSize = 10.sp, modifier = chip,
            )
        }
    }
}
