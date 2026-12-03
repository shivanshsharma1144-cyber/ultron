package com.example.di

import android.content.Context
import com.example.ai.AssistantOrchestrator
import com.example.ai.GeminiLiveClient
import com.example.ai.GeminiRestClient
import com.example.audio.AudioRoutingController
import com.example.audio.LiveAudioEngine
import com.example.audio.SpeechController
import com.example.data.local.ApiKeyVault
import com.example.data.local.ConversationRepository
import com.example.data.local.SettingsRepository
import com.example.data.local.UltronDatabase
import com.example.device.DeviceCommandExecutor
import com.example.device.ScreenCaptureManager
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

class UltronContainer(context: Context) {
    private val appContext = context.applicationContext

    val okHttpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(45, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .build()
    }

    val database: UltronDatabase by lazy { UltronDatabase.getInstance(appContext) }
    val settingsRepository: SettingsRepository by lazy { SettingsRepository(appContext) }
    val apiKeyVault: ApiKeyVault by lazy { ApiKeyVault(appContext) }
    val conversationRepository: ConversationRepository by lazy {
        ConversationRepository(database.chatDao(), settingsRepository)
    }

    val screenCaptureManager: ScreenCaptureManager by lazy { ScreenCaptureManager(appContext) }
    val deviceCommandExecutor: DeviceCommandExecutor by lazy {
        DeviceCommandExecutor(appContext, settingsRepository, screenCaptureManager)
    }

    val audioRoutingController: AudioRoutingController by lazy { AudioRoutingController(appContext) }
    val liveAudioEngine: LiveAudioEngine by lazy { LiveAudioEngine(audioRoutingController) }
    val speechController: SpeechController by lazy { SpeechController(appContext, audioRoutingController) }

    val geminiLiveClient: GeminiLiveClient by lazy { GeminiLiveClient(okHttpClient) }
    val geminiRestClient: GeminiRestClient by lazy { GeminiRestClient(okHttpClient) }

    val orchestrator: AssistantOrchestrator by lazy {
        AssistantOrchestrator(
            settingsRepository = settingsRepository,
            apiKeyVault = apiKeyVault,
            conversationRepository = conversationRepository,
            deviceCommandExecutor = deviceCommandExecutor,
            audioRoutingController = audioRoutingController,
            liveAudioEngine = liveAudioEngine,
            speechController = speechController,
            liveClient = geminiLiveClient,
            restClient = geminiRestClient
        )
    }
}
