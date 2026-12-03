package com.tensei.ytxtube

import android.app.Application
import android.content.Context
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.memory.MemoryCache
import com.tensei.ytxtube.potoken.PoTokenGenerator
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.services.youtube.extractors.YoutubeStreamExtractor

class YTXTubeApplication : Application(), ImageLoaderFactory {

    companion object {
        lateinit var appContext: Context
            private set
    }

    override fun onCreate() {
        super.onCreate()
        appContext = applicationContext
        TvMode.init(this)
        LanguageSettings.init(this)
        GlassQuality.init(this)
        GlassSettings.init(this)
        OpenTiming.init(this)
        NetworkSpeed.init(this)
        PlaybackBandwidth.init(this)
        NewPipe.init(NewPipeDownloader.instance)


        val poTokenGenerator = PoTokenGenerator()
        // Creating the token WebView on the main thread at launch delays the first frames.
        ColdStart.afterHome(8_000) { poTokenGenerator.initialize(YtxPoTokenProvider.sessionId()) }
        YoutubeStreamExtractor.setPoTokenProvider(YtxPoTokenProvider(poTokenGenerator))


        FastStart.init(this)
        HdrItags.install()
        ThemeSettings.init(this)
        HdrSupport.init(this)
        QualityPreference.init(this)
        PlaybackSpeed.init(this)
        AudioOnly.init(this)
        AudioTrackPreference.init(this)
        CaptionPreference.init(this)
        VideoGestureSettings.init(this)
        PlayerControlSettings.init(this)
        PipSettings.init(this)
        MiniPlayerSettings.init(this)
        ShortsSuggestionSettings.init(this)
        ResumeStore.init(this)
        Account.init(this)
        SponsorBlock.init(this)
        SearchHistory.init(this)
        Downloads.init(this)
        ColdStart.appReady()

        // Warm the extractor (player script download and parse, TLS connections) in the background so the
        // first video the user opens does not pay that cost. A normal public video lookup, nothing is played.
        ColdStart.afterHome(9_000) {
            Thread {
                runCatching { StreamCache.getOrLoad("jNQXAC9IVRw") }
            }.apply { priority = Thread.MIN_PRIORITY; isDaemon = true }.start()
        }

        getSystemService(android.net.ConnectivityManager::class.java)?.registerDefaultNetworkCallback(
            object : android.net.ConnectivityManager.NetworkCallback() {
                private var last: android.net.Network? = null
                override fun onAvailable(network: android.net.Network) {
                    if (last != null && last != network) StreamCache.invalidateAll()
                    last = network
                    QualityPreference.refreshProfile()
                }
                override fun onCapabilitiesChanged(network: android.net.Network, caps: android.net.NetworkCapabilities) {
                    QualityPreference.refreshProfile()
                }
            },
        )
    }


    override fun newImageLoader(): ImageLoader = ImageLoader.Builder(this)
        .crossfade(100)
        // Thumbnails come from YouTube with short cache headers; keep them anyway so lists
        // and back-navigation do not refetch them.
        .respectCacheHeaders(false)
        .callFactory { Net.client }
        .memoryCache { MemoryCache.Builder(this).maxSizePercent(0.35).build() }
        .build()
}
