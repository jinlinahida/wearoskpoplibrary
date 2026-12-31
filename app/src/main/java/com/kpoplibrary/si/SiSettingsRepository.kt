package com.kpoplibrary.si

import android.content.Context
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import java.util.UUID
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject

private val Context.siSettingsDataStore by preferencesDataStore(name = "si_settings")

class SiSettingsRepository(private val context: Context) {
    val settings: Flow<SiSettings> = context.siSettingsDataStore.data
        .map { preferences -> readSettings(preferences) }

    suspend fun activeProfile(): SiProfile? {
        val current = settings.first()
        return current.profiles.firstOrNull { it.id == current.activeProfileId }
    }

    suspend fun saveProfile(profile: SiProfile, makeActive: Boolean = false) {
        context.siSettingsDataStore.edit { preferences ->
            val current = readSettings(preferences)
            val existing = current.profiles.firstOrNull { it.id == profile.id }
            val stored = profile.copy(createdAt = existing?.createdAt ?: profile.createdAt)
            val profiles = current.profiles.filterNot { it.id == stored.id } + stored
            val activeId = when {
                makeActive || current.activeProfileId == null -> stored.id
                current.activeProfileId !in profiles.map { it.id } -> stored.id
                else -> current.activeProfileId
            }
            writeSettings(preferences, current.schemaVersion, profiles, activeId)
        }
    }

    suspend fun setActiveProfile(id: UUID) {
        context.siSettingsDataStore.edit { preferences ->
            val current = readSettings(preferences)
            if (current.profiles.none { it.id == id }) return@edit
            writeSettings(preferences, current.schemaVersion, current.profiles, id)
        }
    }

    suspend fun deleteProfile(id: UUID) {
        context.siSettingsDataStore.edit { preferences ->
            val current = readSettings(preferences)
            val profiles = current.profiles.filterNot { it.id == id }
            val activeId = if (current.activeProfileId == id) {
                profiles.firstOrNull()?.id
            } else {
                current.activeProfileId?.takeIf { active -> profiles.any { it.id == active } }
            }
            writeSettings(preferences, current.schemaVersion, profiles, activeId)
        }
    }

    private fun readSettings(preferences: Preferences): SiSettings {
        val schemaVersion = preferences[SCHEMA_VERSION] ?: CURRENT_SCHEMA_VERSION
        if (schemaVersion > CURRENT_SCHEMA_VERSION) throw SiConfigurationException("不支持的 SI 配置版本")
        val profiles = SiProfileJsonCodec.decode(preferences[PROFILES].orEmpty())
        val activeId = preferences[ACTIVE_PROFILE]
            ?.takeIf { it.isNotBlank() }
            ?.let { UUID.fromString(it) }
            ?.takeIf { id -> profiles.any { it.id == id } }
        return SiSettings(schemaVersion, profiles, activeId)
    }

    private fun writeSettings(
        preferences: MutablePreferences,
        schemaVersion: Int,
        profiles: List<SiProfile>,
        activeId: UUID?,
    ) {
        preferences[SCHEMA_VERSION] = schemaVersion.coerceAtLeast(CURRENT_SCHEMA_VERSION)
        preferences[PROFILES] = SiProfileJsonCodec.encode(profiles)
        if (activeId == null) preferences.remove(ACTIVE_PROFILE) else preferences[ACTIVE_PROFILE] = activeId.toString()
    }

    private companion object {
        const val CURRENT_SCHEMA_VERSION = 1
        val SCHEMA_VERSION = intPreferencesKey("si_schema_version")
        val PROFILES = stringPreferencesKey("si_profiles_v1")
        val ACTIVE_PROFILE = stringPreferencesKey("si_active_profile_v1")
    }
}

internal object SiProfileJsonCodec {
    fun encode(profiles: List<SiProfile>): String = JSONArray().apply {
        profiles.forEach { profile ->
            put(JSONObject().apply {
                put("id", profile.id.toString())
                put("providerId", profile.providerId.id)
                put("protocol", profile.protocol.id)
                put("baseUrl", profile.baseUrl)
                put("model", profile.model ?: JSONObject.NULL)
                put("encryptedApiKey", profile.encryptedApiKey)
                put("createdAt", profile.createdAt)
                put("updatedAt", profile.updatedAt)
            })
        }
    }.toString()

    fun decode(raw: String): List<SiProfile> {
        if (raw.isBlank()) return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            List(array.length()) { index ->
                val item = array.getJSONObject(index)
                val providerId = SiProviderId.fromId(item.getString("providerId"))
                    ?: throw SiConfigurationException("未知服务商")
                val protocol = SiProtocol.fromId(item.getString("protocol"))
                    ?: throw SiConfigurationException("未知协议")
                val encryptedKey = item.getString("encryptedApiKey")
                if (!encryptedKey.startsWith("enc:v1:")) throw SiConfigurationException("密钥格式无效")
                SiProfile(
                    id = UUID.fromString(item.getString("id")),
                    providerId = providerId,
                    protocol = protocol,
                    baseUrl = item.getString("baseUrl"),
                    model = if (item.isNull("model")) null else item.getString("model"),
                    encryptedApiKey = encryptedKey,
                    createdAt = item.getLong("createdAt"),
                    updatedAt = item.getLong("updatedAt"),
                )
            }
        }.getOrElse { error ->
            if (error is SiConfigurationException) throw error
            throw SiConfigurationException("SI 配置损坏", error.cause)
        }
    }
}
