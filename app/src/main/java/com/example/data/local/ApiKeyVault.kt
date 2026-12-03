package com.example.data.local

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject
import java.nio.charset.StandardCharsets
import java.security.KeyStore
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

private val Context.vaultDataStore: DataStore<Preferences> by preferencesDataStore(name = "ultron_key_vault")

data class ApiKeyEntry(
    val id: String,
    val label: String,
    val maskedPreview: String,
    val isEnabled: Boolean,
    val isActive: Boolean,
    val lastStatus: String,
    val createdAt: Long
)

private data class StoredKeyRecord(
    val id: String,
    val label: String,
    val encryptedPayload: String,
    val maskedPreview: String,
    val isEnabled: Boolean,
    val lastStatus: String,
    val createdAt: Long
)

/**
 * Encrypts user-supplied Gemini API keys using Android Keystore AES-256-GCM.
 * Raw keys are never logged, never hardcoded, and never returned in UI models.
 */
class ApiKeyVault(private val context: Context) {

    private val recordsJsonKey = stringPreferencesKey("encrypted_key_records")
    private val activeKeyIdPref = stringPreferencesKey("active_key_id")

    val keyEntries: Flow<List<ApiKeyEntry>> = context.vaultDataStore.data.map { prefs ->
        val activeId = prefs[activeKeyIdPref]
        val records = parseRecords(prefs[recordsJsonKey])
        records.map { record ->
            ApiKeyEntry(
                id = record.id,
                label = record.label,
                maskedPreview = record.maskedPreview,
                isEnabled = record.isEnabled,
                isActive = record.id == activeId,
                lastStatus = record.lastStatus,
                createdAt = record.createdAt
            )
        }
    }

    suspend fun addKey(label: String, rawApiKey: String): Result<ApiKeyEntry> {
        val cleanedKey = rawApiKey.trim()
        if (cleanedKey.length < 12 || cleanedKey.contains(" ")) {
            return Result.failure(IllegalArgumentException("Enter a valid API key without spaces."))
        }
        val cleanLabel = label.trim().ifBlank { "Gemini Key" }
        val encrypted = encrypt(cleanedKey)
            ?: return Result.failure(IllegalStateException("Could not encrypt key with device Keystore."))
        val id = UUID.randomUUID().toString()
        val masked = maskKey(cleanedKey)
        val record = StoredKeyRecord(
            id = id,
            label = cleanLabel,
            encryptedPayload = encrypted,
            maskedPreview = masked,
            isEnabled = true,
            lastStatus = "Configured",
            createdAt = System.currentTimeMillis()
        )

        context.vaultDataStore.edit { prefs ->
            val current = parseRecords(prefs[recordsJsonKey]).toMutableList()
            current.add(record)
            prefs[recordsJsonKey] = serializeRecords(current)
            if (prefs[activeKeyIdPref].isNullOrBlank()) {
                prefs[activeKeyIdPref] = id
            }
        }

        val currentActive = context.vaultDataStore.data.first()[activeKeyIdPref] == id
        return Result.success(
            ApiKeyEntry(
                id = record.id,
                label = record.label,
                maskedPreview = record.maskedPreview,
                isEnabled = record.isEnabled,
                isActive = currentActive,
                lastStatus = record.lastStatus,
                createdAt = record.createdAt
            )
        )
    }

    suspend fun setActiveKey(id: String) {
        context.vaultDataStore.edit { prefs ->
            val records = parseRecords(prefs[recordsJsonKey])
            if (records.any { it.id == id }) {
                prefs[activeKeyIdPref] = id
            }
        }
    }

    suspend fun toggleKeyEnabled(id: String, enabled: Boolean) {
        context.vaultDataStore.edit { prefs ->
            val updated = parseRecords(prefs[recordsJsonKey]).map {
                if (it.id == id) it.copy(isEnabled = enabled) else it
            }
            prefs[recordsJsonKey] = serializeRecords(updated)
            if (!enabled && prefs[activeKeyIdPref] == id) {
                val fallback = updated.firstOrNull { it.isEnabled }?.id
                if (fallback != null) {
                    prefs[activeKeyIdPref] = fallback
                }
            }
        }
    }

    suspend fun deleteKey(id: String) {
        context.vaultDataStore.edit { prefs ->
            val remaining = parseRecords(prefs[recordsJsonKey]).filterNot { it.id == id }
            prefs[recordsJsonKey] = serializeRecords(remaining)
            if (prefs[activeKeyIdPref] == id) {
                val nextId = remaining.firstOrNull { it.isEnabled }?.id ?: remaining.firstOrNull()?.id
                if (nextId != null) {
                    prefs[activeKeyIdPref] = nextId
                } else {
                    prefs.remove(activeKeyIdPref)
                }
            }
        }
    }

    suspend fun updateKeyStatus(id: String, status: String) {
        context.vaultDataStore.edit { prefs ->
            val updated = parseRecords(prefs[recordsJsonKey]).map {
                if (it.id == id) it.copy(lastStatus = status) else it
            }
            prefs[recordsJsonKey] = serializeRecords(updated)
        }
    }

    suspend fun getActiveKeySecret(): Pair<String, String>? {
        val prefs = context.vaultDataStore.data.first()
        val records = parseRecords(prefs[recordsJsonKey]).filter { it.isEnabled }
        if (records.isEmpty()) return null
        val activeId = prefs[activeKeyIdPref]
        val chosen = records.firstOrNull { it.id == activeId } ?: records.first()
        val decrypted = decrypt(chosen.encryptedPayload) ?: return null
        return chosen.id to decrypted
    }

    suspend fun getKeySecretById(id: String): String? {
        val prefs = context.vaultDataStore.data.first()
        val record = parseRecords(prefs[recordsJsonKey]).firstOrNull { it.id == id } ?: return null
        return decrypt(record.encryptedPayload)
    }

    /**
     * Rotates to the next enabled key when a key hits rate limits.
     * Returns the newly activated (id, rawKey) pair or null if no backup exists.
     */
    suspend fun rotateToNextEnabledKey(excludingId: String): Pair<String, String>? {
        val prefs = context.vaultDataStore.data.first()
        val records = parseRecords(prefs[recordsJsonKey]).filter { it.isEnabled && it.id != excludingId }
        val next = records.firstOrNull() ?: return null
        val decrypted = decrypt(next.encryptedPayload) ?: return null
        setActiveKey(next.id)
        return next.id to decrypted
    }

    private fun maskKey(key: String): String {
        if (key.length <= 8) return "••••••••"
        return "${key.take(5)}••••${key.takeLast(4)}"
    }

    private fun getOrCreateAesKey(): SecretKey {
        val keyStore = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
        val existing = keyStore.getKey(KEY_ALIAS, null) as? SecretKey
        if (existing != null) return existing

        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()

        val keyGenerator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE_PROVIDER)
        keyGenerator.init(spec)
        return keyGenerator.generateKey()
    }

    private fun encrypt(plainText: String): String? {
        return try {
            val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, getOrCreateAesKey())
            val iv = cipher.iv
            val cipherBytes = cipher.doFinal(plainText.toByteArray(StandardCharsets.UTF_8))
            val ivB64 = Base64.encodeToString(iv, Base64.NO_WRAP)
            val dataB64 = Base64.encodeToString(cipherBytes, Base64.NO_WRAP)
            "$ivB64:$dataB64"
        } catch (_: Exception) {
            null
        }
    }

    private fun decrypt(payload: String): String? {
        return try {
            val parts = payload.split(":")
            if (parts.size != 2) return null
            val iv = Base64.decode(parts[0], Base64.NO_WRAP)
            val data = Base64.decode(parts[1], Base64.NO_WRAP)
            val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateAesKey(), GCMParameterSpec(128, iv))
            String(cipher.doFinal(data), StandardCharsets.UTF_8)
        } catch (_: Exception) {
            null
        }
    }

    private fun parseRecords(json: String?): List<StoredKeyRecord> {
        if (json.isNullOrBlank()) return emptyList()
        return try {
            val arr = JSONArray(json)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.getJSONObject(i)
                    add(
                        StoredKeyRecord(
                            id = obj.getString("id"),
                            label = obj.getString("label"),
                            encryptedPayload = obj.getString("encryptedPayload"),
                            maskedPreview = obj.getString("maskedPreview"),
                            isEnabled = obj.optBoolean("isEnabled", true),
                            lastStatus = obj.optString("lastStatus", "Configured"),
                            createdAt = obj.optLong("createdAt", 0L)
                        )
                    )
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun serializeRecords(records: List<StoredKeyRecord>): String {
        val arr = JSONArray()
        records.forEach { rec ->
            arr.put(
                JSONObject().apply {
                    put("id", rec.id)
                    put("label", rec.label)
                    put("encryptedPayload", rec.encryptedPayload)
                    put("maskedPreview", rec.maskedPreview)
                    put("isEnabled", rec.isEnabled)
                    put("lastStatus", rec.lastStatus)
                    put("createdAt", rec.createdAt)
                }
            )
        }
        return arr.toString()
    }

    companion object {
        private const val KEYSTORE_PROVIDER = "AndroidKeyStore"
        private const val KEY_ALIAS = "ultron_api_key_vault_v1"
        private const val AES_GCM_TRANSFORMATION = "AES/GCM/NoPadding"
    }
}
