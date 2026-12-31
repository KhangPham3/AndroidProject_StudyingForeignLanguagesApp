package com.dnc.ailang

import android.app.Application
import com.dnc.ailang.data.audio.AmericanTtsManager
import com.dnc.ailang.data.audio.PcmAudioPlayer
import com.dnc.ailang.data.audio.UiSoundManager
import com.dnc.ailang.data.local.AilangDatabase
import com.dnc.ailang.data.local.TokenStore
import com.dnc.ailang.data.local.UiPreferencesStore
import com.dnc.ailang.data.remote.ApiService
import com.dnc.ailang.data.remote.AuthInterceptor
import com.dnc.ailang.data.remote.DynamicBaseUrlInterceptor
import com.dnc.ailang.data.remote.ServerAutoDiscoverer
import com.dnc.ailang.data.remote.SpeechWebSocketClient
import com.dnc.ailang.data.repository.AdminRepositoryImpl
import com.dnc.ailang.data.repository.AssignmentRepositoryImpl
import com.dnc.ailang.data.repository.AuthRepositoryImpl
import com.dnc.ailang.data.repository.PlacementRepositoryImpl
import com.dnc.ailang.data.repository.StudyRepositoryImpl
import com.dnc.ailang.domain.repository.AdminRepository
import com.dnc.ailang.domain.repository.AssignmentRepository
import com.dnc.ailang.domain.repository.AuthRepository
import com.dnc.ailang.domain.repository.PlacementRepository
import com.dnc.ailang.domain.repository.StudyRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.util.concurrent.TimeUnit

class AilangApplication : Application() {
    lateinit var tokenStore: TokenStore
        private set
    lateinit var database: AilangDatabase
        private set
    lateinit var okHttpClient: OkHttpClient
        private set
    lateinit var apiService: ApiService
        private set
    lateinit var speechWebSocketClient: SpeechWebSocketClient
        private set
    lateinit var serverAutoDiscoverer: ServerAutoDiscoverer
        private set
    lateinit var ttsManager: AmericanTtsManager
        private set
    lateinit var pcmAudioPlayer: PcmAudioPlayer
        private set
    lateinit var uiPreferencesStore: UiPreferencesStore
        private set
    lateinit var uiSoundManager: UiSoundManager
        private set

    lateinit var authRepository: AuthRepository
        private set
    lateinit var studyRepository: StudyRepository
        private set
    lateinit var assignmentRepository: AssignmentRepository
        private set
    lateinit var adminRepository: AdminRepository
        private set
    lateinit var placementRepository: PlacementRepository
        private set

    override fun onCreate() {
        super.onCreate()
        tokenStore = TokenStore(this)
        database = AilangDatabase.getInstance(this)
        serverAutoDiscoverer = ServerAutoDiscoverer(tokenStore)

        val logging = HttpLoggingInterceptor { msg ->
            val sanitized = msg
                .replace(Regex("(?i)(Authorization:\\s*Bearer\\s+)\\S+"), "$1<redacted>")
                .replace(Regex("([?&]token=)[^&\\s]+"), "$1<redacted>")
            android.util.Log.d("EFE-HTTP", sanitized)
        }.apply {
            level = if (BuildConfig.DEBUG) {
                HttpLoggingInterceptor.Level.BASIC
            } else {
                HttpLoggingInterceptor.Level.NONE
            }
        }
        okHttpClient = OkHttpClient.Builder()
            .addInterceptor(DynamicBaseUrlInterceptor(tokenStore, serverAutoDiscoverer))
            .addInterceptor(AuthInterceptor(tokenStore, serverAutoDiscoverer))
            .addInterceptor(logging)
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .pingInterval(20, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()

        apiService = Retrofit.Builder()
            .baseUrl(tokenStore.getServerBaseUrl())
            .client(okHttpClient)
            .addConverterFactory(GsonConverterFactory.create())
            .build()
            .create(ApiService::class.java)

        speechWebSocketClient = SpeechWebSocketClient(okHttpClient, tokenStore, serverAutoDiscoverer)
        uiPreferencesStore = UiPreferencesStore(this)
        uiSoundManager = UiSoundManager(this, uiPreferencesStore)
        ttsManager = AmericanTtsManager(this)
        ttsManager.setBaseSpeechRate(uiPreferencesStore.preferences.value.ttsSpeechRate)
        pcmAudioPlayer = PcmAudioPlayer(this)

        val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        appScope.launch {
            uiPreferencesStore.preferences.collect { prefs ->
                ttsManager.setBaseSpeechRate(prefs.ttsSpeechRate)
            }
        }

        authRepository = AuthRepositoryImpl(this, apiService, tokenStore, database, serverAutoDiscoverer)
        studyRepository = StudyRepositoryImpl(this, apiService, database.learningDao(), tokenStore, serverAutoDiscoverer)
        assignmentRepository = AssignmentRepositoryImpl(this, apiService, database.assignmentDao(), tokenStore, serverAutoDiscoverer)
        adminRepository = AdminRepositoryImpl(apiService, serverAutoDiscoverer)
        placementRepository = PlacementRepositoryImpl(apiService, serverAutoDiscoverer)

        // Warm-discover reachable backend in background (full 254-IP scan remains debug-only inside ServerAutoDiscoverer)
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            serverAutoDiscoverer.discoverAndSave(forceRefresh = false)
        }
    }
}
