package com.tensei.ytxtube

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * YouTube auto-translates titles and descriptions into the hl language of the request.
 * The owner's original text is available from two places that ignore the app language:
 * the public oEmbed endpoint (title) and the player response videoDetails (title and
 * description, read from the extractor after a load). Lists, search and related use the
 * oEmbed title, fetched lazily for the cards that are on screen and cached.
 */
object OriginalText {
    private val titles = ConcurrentHashMap<String, String>()
    private val descriptions = ConcurrentHashMap<String, String>()
    private val missing = ConcurrentHashMap.newKeySet<String>()
    private val gate = Semaphore(4)
    private val http = OkHttpClient.Builder()
        .connectTimeout(4, TimeUnit.SECONDS).readTimeout(4, TimeUnit.SECONDS).build()

    fun cachedTitle(id: String): String? = titles[id]
    fun cachedDescription(id: String): String? = descriptions[id]

    fun put(id: String, title: String?, description: String?) {
        if (!title.isNullOrBlank()) titles[id] = title
        if (!description.isNullOrBlank()) descriptions[id] = description
    }

    /** Reads videoDetails from the extractor's player response, if the field is reachable. */
    fun harvest(id: String, extractor: Any?) {
        if (extractor == null) return
        runCatching {
            val f = extractor.javaClass.getDeclaredField("playerResponse")
            f.isAccessible = true
            val pr = f.get(extractor) as? Map<*, *> ?: return
            val vd = pr["videoDetails"] as? Map<*, *> ?: return
            val t = vd["title"] as? String
            val d = vd["shortDescription"] as? String
            // The oEmbed title wins if we already have it.
            if (!t.isNullOrBlank() && !titles.containsKey(id)) titles[id] = t
            if (!d.isNullOrBlank()) descriptions[id] = d
            Diag.add("ORIGINAL ${Diag.short(id)} from player: title ${!t.isNullOrBlank()}, description ${!d.isNullOrBlank()}")
        }
    }

    /** Original title from oEmbed. Null when it could not be fetched. */
    suspend fun title(id: String): String? {
        titles[id]?.let { return it }
        if (id in missing) return null
        return withContext(Dispatchers.IO) {
            gate.withPermit {
                titles[id]?.let { return@withPermit it }
                runCatching {
                    val url = "https://www.youtube.com/oembed?format=json&url=https://www.youtube.com/watch?v=$id"
                    http.newCall(Request.Builder().url(url).header("User-Agent", Net.USER_AGENT).build()).execute().use { r ->
                        if (!r.isSuccessful) { if (r.code in 400..404) missing.add(id); return@use null }
                        JSONObject(r.body?.string().orEmpty()).optString("title").ifBlank { null }
                    }
                }.getOrNull()?.also { titles[id] = it }
            }
        }
    }
}

@Composable
fun rememberOriginalTitle(id: String, fallback: String): String {
    if (id.isBlank()) return fallback
    val t by produceState(OriginalText.cachedTitle(id) ?: fallback, id, fallback) {
        value = OriginalText.cachedTitle(id) ?: OriginalText.title(id) ?: fallback
    }
    return t
}
