package com.metrolist.android

import android.app.Application
import com.metrolist.android.data.LibraryRepository
import com.metrolist.android.data.PoTokenProvider
import com.metrolist.android.data.SettingsRepository
import com.metrolist.android.data.WebViewStreamResolver
import com.metrolist.android.data.YouTubeAuthStore
import com.metrolist.android.data.YouTubeCipherSolver
import com.metrolist.android.data.YouTubeMusicClient
import com.metrolist.android.playback.BassReactiveAudioProcessor
import com.metrolist.android.playback.PlayerController
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

class MetrolistApplication : Application() {
    lateinit var settingsRepository: SettingsRepository
        private set
    lateinit var libraryRepository: LibraryRepository
        private set
    lateinit var youtubeAuthStore: YouTubeAuthStore
        private set
    lateinit var poTokenProvider: PoTokenProvider
        private set
    lateinit var cipherSolver: YouTubeCipherSolver
        private set
    lateinit var webStreamResolver: WebViewStreamResolver
        private set
    lateinit var youtubeMusicClient: YouTubeMusicClient
        private set
    lateinit var bassProcessor: BassReactiveAudioProcessor
        private set
    lateinit var playerController: PlayerController
        private set

    override fun onCreate() {
        super.onCreate()
        settingsRepository = SettingsRepository(this)
        libraryRepository = LibraryRepository(this)
        youtubeAuthStore = YouTubeAuthStore(this)
        val sharedHttp = OkHttpClient.Builder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .build()
        val sharedJson = Json { ignoreUnknownKeys = true }
        poTokenProvider = PoTokenProvider(
            context = this,
            httpClient = sharedHttp,
            json = sharedJson,
        )
        cipherSolver = YouTubeCipherSolver(
            context = this,
            httpClient = sharedHttp,
            json = sharedJson,
        )
        webStreamResolver = WebViewStreamResolver(
            context = this,
            authStore = youtubeAuthStore,
        )
        youtubeMusicClient = YouTubeMusicClient(
            poTokenProvider = poTokenProvider,
            cipherSolver = cipherSolver,
            webStreamResolver = webStreamResolver,
            authStore = youtubeAuthStore,
        )
        bassProcessor = BassReactiveAudioProcessor()
        playerController = PlayerController(
            context = this,
            ytClient = youtubeMusicClient,
            libraryRepo = libraryRepository,
            bassProcessor = bassProcessor,
        )
    }
}
