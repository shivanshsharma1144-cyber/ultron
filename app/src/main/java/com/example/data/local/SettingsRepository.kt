package com.example.data.local

import android.app.ActivityManager
import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.util.UUID

private val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(name = "ultron_settings")

data class UltronSettings(
    val useLiveApi: Boolean = true,
    val liveModelId: String = DEFAULT_LIVE_MODEL,
    val textModelId: String = DEFAULT_TEXT_MODEL,
    val voiceName: String = "Fenrir",
    val languageCode: String = "en-IN",
    val wakeWordEnabled: Boolean = false,
    val backgroundServiceEnabled: Boolean = false,
    val lowMemoryMode: Boolean = false,
    val contextLength: Int = 14,
    val autoFailoverKeys: Boolean = true,
    val preferBluetoothAudio: Boolean = true,
    val useBackendProxy: Boolean = false,
    val backendProxyUrl: String = "",
    val activeSessionId: String = "default-session",
    val unexpectedServiceStop: Boolean = false,
    val inAppBrightness: Float = -1f
) {
    companion object {
        const val DEFAULT_LIVE_MODEL = "models/gemini-2.5-flash-native-audio-preview-12-2025"
        const val DEFAULT_TEXT_MODEL = "gemini-2.5-flash"
    }
}

class SettingsRepository(private val context: Context) {

    private object Keys {
        val USE_LIVE_API = booleanPreferencesKey("use_live_api")
        val LIVE_MODEL_ID = stringPreferencesKey("live_model_id")
        val TEXT_MODEL_ID = stringPreferencesKey("text_model_id")
        val VOICE_NAME = stringPreferencesKey("voice_name")
        val LANGUAGE_CODE = stringPreferencesKey("language_code")
        val WAKE_WORD_ENABLED = booleanPreferencesKey("wake_word_enabled")
        val BACKGROUND_SERVICE_ENABLED = booleanPreferencesKey("background_service_enabled")
        val LOW_MEMORY_MODE = booleanPreferencesKey("low_memory_mode")
        val CONTEXT_LENGTH = intPreferencesKey("context_length")
        val AUTO_FAILOVER_KEYS = booleanPreferencesKey("auto_failover_keys")
        val PREFER_BLUETOOTH_AUDIO = booleanPreferencesKey("prefer_bluetooth_audio")
        val USE_BACKEND_PROXY = booleanPreferencesKey("use_backend_proxy")
        val BACKEND_PROXY_URL = stringPreferencesKey("backend_proxy_url")
        val ACTIVE_SESSION_ID = stringPreferencesKey("active_session_id")
        val UNEXPECTED_SERVICE_STOP = booleanPreferencesKey("unexpected_service_stop")
        val IN_APP_BRIGHTNESS = floatPreferencesKey("in_app_brightness")
    }

    private val deviceLowRamDefault: Boolean by lazy {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        if (am == null) false
        else {
            val memInfo = ActivityManager.MemoryInfo()
            am.getMemoryInfo(memInfo)
            am.isLowRamDevice || memInfo.totalMem <= 2_600_000_000L
        }
    }

    val settingsFlow: Flow<UltronSettings> = context.settingsDataStore.data.map { prefs ->
        UltronSettings(
            useLiveApi = prefs[Keys.USE_LIVE_API] ?: true,
            liveModelId = prefs[Keys.LIVE_MODEL_ID] ?: UltronSettings.DEFAULT_LIVE_MODEL,
            textModelId = prefs[Keys.TEXT_MODEL_ID] ?: UltronSettings.DEFAULT_TEXT_MODEL,
            voiceName = prefs[Keys.VOICE_NAME] ?: "Fenrir",
            languageCode = prefs[Keys.LANGUAGE_CODE] ?: "en-IN",
            wakeWordEnabled = prefs[Keys.WAKE_WORD_ENABLED] ?: false,
            backgroundServiceEnabled = prefs[Keys.BACKGROUND_SERVICE_ENABLED] ?: false,
            lowMemoryMode = prefs[Keys.LOW_MEMORY_MODE] ?: deviceLowRamDefault,
            contextLength = (prefs[Keys.CONTEXT_LENGTH] ?: 14).coerceIn(6, 30),
            autoFailoverKeys = prefs[Keys.AUTO_FAILOVER_KEYS] ?: true,
            preferBluetoothAudio = prefs[Keys.PREFER_BLUETOOTH_AUDIO] ?: true,
            useBackendProxy = prefs[Keys.USE_BACKEND_PROXY] ?: false,
            backendProxyUrl = prefs[Keys.BACKEND_PROXY_URL] ?: "",
            activeSessionId = prefs[Keys.ACTIVE_SESSION_ID] ?: "default-session",
            unexpectedServiceStop = prefs[Keys.UNEXPECTED_SERVICE_STOP] ?: false,
            inAppBrightness = prefs[Keys.IN_APP_BRIGHTNESS] ?: -1f
        )
    }

    suspend fun current(): UltronSettings = settingsFlow.first()

    suspend fun setUseLiveApi(enabled: Boolean) {
        context.settingsDataStore.edit { it[Keys.USE_LIVE_API] = enabled }
    }

    suspend fun setLiveModelId(modelId: String) {
        context.settingsDataStore.edit { it[Keys.LIVE_MODEL_ID] = modelId }
    }

    suspend fun setTextModelId(modelId: String) {
        context.settingsDataStore.edit { it[Keys.TEXT_MODEL_ID] = modelId }
    }

    suspend fun setVoiceName(voice: String) {
        context.settingsDataStore.edit { it[Keys.VOICE_NAME] = voice }
    }

    suspend fun setLanguageCode(lang: String) {
        context.settingsDataStore.edit { it[Keys.LANGUAGE_CODE] = lang }
    }

    suspend fun setWakeWordEnabled(enabled: Boolean) {
        context.settingsDataStore.edit {
            it[Keys.WAKE_WORD_ENABLED] = enabled
            if (!enabled) {
                it[Keys.UNEXPECTED_SERVICE_STOP] = false
            }
        }
    }

    suspend fun setBackgroundServiceEnabled(enabled: Boolean) {
        context.settingsDataStore.edit { it[Keys.BACKGROUND_SERVICE_ENABLED] = enabled }
    }

    suspend fun setLowMemoryMode(enabled: Boolean) {
        context.settingsDataStore.edit { it[Keys.LOW_MEMORY_MODE] = enabled }
    }

    suspend fun setContextLength(length: Int) {
        context.settingsDataStore.edit { it[Keys.CONTEXT_LENGTH] = length.coerceIn(6, 30) }
    }

    suspend fun setAutoFailoverKeys(enabled: Boolean) {
        context.settingsDataStore.edit { it[Keys.AUTO_FAILOVER_KEYS] = enabled }
    }

    suspend fun setPreferBluetoothAudio(enabled: Boolean) {
        context.settingsDataStore.edit { it[Keys.PREFER_BLUETOOTH_AUDIO] = enabled }
    }

    suspend fun setProxyConfig(enabled: Boolean, url: String) {
        context.settingsDataStore.edit {
            it[Keys.USE_BACKEND_PROXY] = enabled
            it[Keys.BACKEND_PROXY_URL] = url.trim()
        }
    }

    suspend fun setUnexpectedServiceStop(stoppedUnexpectedly: Boolean) {
        context.settingsDataStore.edit { it[Keys.UNEXPECTED_SERVICE_STOP] = stoppedUnexpectedly }
    }

    suspend fun setInAppBrightness(brightness: Float) {
        context.settingsDataStore.edit { it[Keys.IN_APP_BRIGHTNESS] = brightness }
    }

    suspend fun rotateSessionId(): String {
        val nextId = "session-${UUID.randomUUID().toString().take(8)}"
        context.settingsDataStore.edit { it[Keys.ACTIVE_SESSION_ID] = nextId }
        return nextId
    }
}
