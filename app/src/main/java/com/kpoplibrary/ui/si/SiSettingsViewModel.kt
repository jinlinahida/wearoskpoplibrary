package com.kpoplibrary.ui.si

import android.app.Application
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.compose.ui.graphics.ImageBitmap
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.kpoplibrary.si.SiConfigurationException
import com.kpoplibrary.si.SiError
import com.kpoplibrary.si.SiErrorCode
import com.kpoplibrary.si.SiEvent
import com.kpoplibrary.si.SiFeature
import com.kpoplibrary.si.SiFinishReason
import com.kpoplibrary.si.SiKeyStoreCrypto
import com.kpoplibrary.si.SiPairingPayload
import com.kpoplibrary.si.SiPairingSaveResult
import com.kpoplibrary.si.SiProfile
import com.kpoplibrary.si.SiPromptBuilder
import com.kpoplibrary.si.SiProviderPresets
import com.kpoplibrary.si.SiProtocol
import com.kpoplibrary.si.SiRequest
import com.kpoplibrary.si.SiSecureStorageException
import com.kpoplibrary.si.SiSettingsRepository
import com.kpoplibrary.si.SiUsage
import com.kpoplibrary.si.SiUsageRecord
import com.kpoplibrary.si.SiUsageStatus
import com.kpoplibrary.si.SiUsageStore
import com.kpoplibrary.si.SiUsageSummarizer
import com.kpoplibrary.si.SiUsageSummary
import com.kpoplibrary.si.pairing.LocalKeySyncServer
import com.kpoplibrary.si.pairing.QrCodeGenerator
import com.kpoplibrary.si.provider.DeepSeekSiProvider
import com.kpoplibrary.si.OkHttpSiTransport
import com.kpoplibrary.si.SiClient
import java.net.Inet4Address
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class SiProfileUi(
    val profile: SiProfile,
    val keyHint: String,
    val needsRepair: Boolean,
)

sealed interface SiSettingsUiState {
    data object Loading : SiSettingsUiState
    data object Empty : SiSettingsUiState
    data class Ready(
        val profiles: List<SiProfileUi>,
        val activeProfileId: UUID?,
    ) : SiSettingsUiState

    data object Error : SiSettingsUiState
}

sealed interface SiPairingUiState {
    data object Idle : SiPairingUiState
    data object Starting : SiPairingUiState
    data class Ready(val qrCode: ImageBitmap?, val expiresAt: Long) : SiPairingUiState
    data object Receiving : SiPairingUiState
    data object Success : SiPairingUiState
    data object NoNetwork : SiPairingUiState
    data object Timeout : SiPairingUiState
    data object SaveFailed : SiPairingUiState
    data object SecureStorageFailed : SiPairingUiState
    data object Error : SiPairingUiState
}

sealed interface SiTestState {
    data object Idle : SiTestState
    data object Testing : SiTestState
    data class Success(
        val model: String,
        val latencyMs: Long,
        val usage: SiUsage?,
        val finishReason: SiFinishReason,
    ) : SiTestState

    data class Error(val error: SiError) : SiTestState
}

sealed interface SiUsageUiState {
    data object Loading : SiUsageUiState
    data class Ready(val summary: SiUsageSummary, val days: Int) : SiUsageUiState
    data object Error : SiUsageUiState
}

class SiSettingsViewModel(app: Application) : AndroidViewModel(app) {
    private val repository = SiSettingsRepository(app)
    private val usageStore = SiUsageStore(app)
    private val client = SiClient(
        mapOf(SiProtocol.DEEPSEEK_CHAT to DeepSeekSiProvider(OkHttpSiTransport()))
    )
    private var server: LocalKeySyncServer? = null

    private val _settingsState = MutableStateFlow<SiSettingsUiState>(SiSettingsUiState.Loading)
    val settingsState: StateFlow<SiSettingsUiState> = _settingsState.asStateFlow()

    private val _pairingState = MutableStateFlow<SiPairingUiState>(SiPairingUiState.Idle)
    val pairingState: StateFlow<SiPairingUiState> = _pairingState.asStateFlow()

    private val _testState = MutableStateFlow<SiTestState>(SiTestState.Idle)
    val testState: StateFlow<SiTestState> = _testState.asStateFlow()

    private val _usageState = MutableStateFlow<SiUsageUiState>(SiUsageUiState.Loading)
    val usageState: StateFlow<SiUsageUiState> = _usageState.asStateFlow()

    private var settingsJob: Job? = null
    private var pairingJob: Job? = null
    private var testJob: Job? = null
    private var usageJob: Job? = null
    private var usageDays = 1
    @Volatile private var pairingActive = false

    init {
        observeSettings()
        observeUsage()
    }

    fun retryLoad() = observeSettings()

    fun setActiveProfile(id: UUID) {
        testJob?.cancel()
        _testState.value = SiTestState.Idle
        viewModelScope.launch {
            runCatching { repository.setActiveProfile(id) }
                .onFailure { _settingsState.value = SiSettingsUiState.Error }
        }
    }

    fun deleteProfile(id: UUID) {
        testJob?.cancel()
        _testState.value = SiTestState.Idle
        viewModelScope.launch {
            runCatching { repository.deleteProfile(id) }
                .onFailure { _settingsState.value = SiSettingsUiState.Error }
        }
    }

    fun testConnection() {
        if (testJob?.isActive == true) return
        _testState.value = SiTestState.Testing
        testJob = viewModelScope.launch {
            val startedAt = System.currentTimeMillis()
            val recordId = UUID.randomUUID()
            var model = "未知"
            var usage: SiUsage? = null
            var status = SiUsageStatus.FAILED
            var recorded = false
            try {
                val profile = repository.activeProfile()
                    ?: throw SiError(SiErrorCode.NO_ACTIVE_PROFILE, "请先配置并选择 SI 服务商")
                model = profile.model ?: SiProviderPresets.find(profile.providerId).defaultModel ?: "未知"
                if (profile.protocol != SiProtocol.DEEPSEEK_CHAT) {
                    throw SiError(SiErrorCode.UNSUPPORTED_PROVIDER, "阶段 2 仅支持 DeepSeek 测试")
                }
                val apiKey = SiKeyStoreCrypto.decrypt(profile.encryptedApiKey)
                val prompts = SiPromptBuilder.testConnection()
                usageStore.recordStarted(
                    SiUsageRecord(
                        id = recordId,
                        startedAt = startedAt,
                        finishedAt = null,
                        feature = SiFeature.TEST,
                        providerId = profile.providerId,
                        model = model,
                        status = SiUsageStatus.STARTED,
                        latencyMs = null,
                        usage = null,
                    )
                )
                recorded = true
                client.stream(
                    SiRequest(
                        profile = profile,
                        apiKey = apiKey,
                        systemPrompt = prompts.first,
                        userPrompt = prompts.second,
                        enableSearch = false,
                        maxOutputTokens = 8,
                        timeoutMs = 60_000,
                    )
                ).collect { event ->
                    when (event) {
                        is SiEvent.Completed -> {
                            usage = event.usage
                            if (event.finishReason == SiFinishReason.LENGTH ||
                                event.finishReason == SiFinishReason.CONTENT_FILTER ||
                                event.text.isBlank()
                            ) {
                                throw SiError(SiErrorCode.INVALID_RESPONSE, "SI 测试响应不完整")
                            }
                            status = SiUsageStatus.SUCCEEDED
                            _testState.value = SiTestState.Success(
                                model = model,
                                latencyMs = System.currentTimeMillis() - startedAt,
                                usage = event.usage,
                                finishReason = event.finishReason,
                            )
                        }

                        is SiEvent.Failed -> {
                            status = SiUsageStatus.FAILED
                            _testState.value = SiTestState.Error(event.error)
                        }

                        else -> Unit
                    }
                }
                if (status != SiUsageStatus.SUCCEEDED && _testState.value !is SiTestState.Error) {
                    throw SiError(SiErrorCode.INVALID_RESPONSE, "SI 测试未返回完整响应")
                }
            } catch (error: CancellationException) {
                status = SiUsageStatus.CANCELLED
                _testState.value = SiTestState.Idle
                throw error
            } catch (error: SiSecureStorageException) {
                _testState.value = SiTestState.Error(
                    SiError(SiErrorCode.SECURE_STORAGE, "无法读取 API Key，请重新配对", error)
                )
            } catch (error: SiError) {
                _testState.value = SiTestState.Error(error)
            } catch (error: SiConfigurationException) {
                _testState.value = SiTestState.Error(
                    SiError(SiErrorCode.INVALID_REQUEST, "SI 配置无效", error)
                )
            } catch (error: Exception) {
                _testState.value = SiTestState.Error(SiError(SiErrorCode.UNKNOWN, "SI 测试失败", error))
            } finally {
                if (recorded) {
                    withContext(NonCancellable) {
                        runCatching {
                            usageStore.recordFinished(
                                id = recordId,
                                status = status,
                                finishedAt = System.currentTimeMillis(),
                                latencyMs = System.currentTimeMillis() - startedAt,
                                usage = usage,
                            )
                        }.onFailure { _usageState.value = SiUsageUiState.Error }
                    }
                }
            }
        }
    }

    fun cancelTestConnection() {
        testJob?.cancel()
        _testState.value = SiTestState.Idle
    }

    fun setUsageDays(days: Int) {
        usageDays = days.coerceIn(1, 7)
        observeUsage()
    }

    fun retryUsage() = observeUsage()

    fun startPairing(targetId: UUID?) {
        if (pairingActive) return
        pairingActive = true
        _pairingState.value = SiPairingUiState.Starting
        pairingJob = viewModelScope.launch {
            val address = withContext(Dispatchers.IO) { findWifiIpv4() }
            if (address == null) {
                pairingActive = false
                _pairingState.value = SiPairingUiState.NoNetwork
                return@launch
            }
            try {
                val pairingServer = LocalKeySyncServer(address)
                server = pairingServer
                val info = pairingServer.start(
                    onConfigReceived = { payload -> savePairingPayload(payload, targetId) },
                    onTimeout = {
                        pairingActive = false
                        _pairingState.value = SiPairingUiState.Timeout
                    },
                )
                _pairingState.value = SiPairingUiState.Ready(
                    qrCode = QrCodeGenerator.generate(info.url),
                    expiresAt = info.expiresAt,
                )
            } catch (_: Exception) {
                pairingActive = false
                _pairingState.value = SiPairingUiState.Error
            }
        }
    }

    fun stopPairing(resetState: Boolean = true) {
        pairingActive = false
        pairingJob?.cancel()
        server?.stop()
        server = null
        if (resetState) _pairingState.value = SiPairingUiState.Idle
    }

    override fun onCleared() {
        pairingActive = false
        testJob?.cancel()
        server?.stop()
        server = null
        super.onCleared()
    }

    private fun observeSettings() {
        settingsJob?.cancel()
        settingsJob = viewModelScope.launch {
            repository.settings
                .map { settings ->
                    val profiles = settings.profiles
                        .sortedByDescending { it.updatedAt }
                        .map { profile -> profile.toUi() }
                    when {
                        profiles.isEmpty() -> SiSettingsUiState.Empty
                        else -> SiSettingsUiState.Ready(profiles, settings.activeProfileId)
                    }
                }
                .catch { _settingsState.value = SiSettingsUiState.Error }
                .flowOn(Dispatchers.IO)
                .collect { _settingsState.value = it }
        }
    }

    private fun observeUsage() {
        usageJob?.cancel()
        _usageState.value = SiUsageUiState.Loading
        usageJob = viewModelScope.launch {
            usageStore.records
                .map { records ->
                    SiUsageUiState.Ready(
                        summary = SiUsageSummarizer.summarize(records, System.currentTimeMillis(), usageDays),
                        days = usageDays,
                    )
                }
                .catch { _usageState.value = SiUsageUiState.Error }
                .collect { _usageState.value = it }
        }
    }

    private suspend fun savePairingPayload(
        payload: SiPairingPayload,
        targetId: UUID?,
    ): SiPairingSaveResult {
        _pairingState.value = SiPairingUiState.Receiving
        return try {
            val draft = SiProviderPresets.draftFrom(payload)
            val encryptedKey = withContext(Dispatchers.IO) { SiKeyStoreCrypto.encrypt(draft.apiKey) }
            val current = repository.settings.first()
            val existing = targetId?.let { id -> current.profiles.firstOrNull { it.id == id } }
            val now = System.currentTimeMillis()
            val profile = SiProfile(
                id = existing?.id ?: UUID.randomUUID(),
                providerId = draft.providerId,
                protocol = draft.protocol,
                baseUrl = draft.baseUrl,
                model = draft.model,
                encryptedApiKey = encryptedKey,
                createdAt = existing?.createdAt ?: now,
                updatedAt = now,
            )
            repository.saveProfile(profile, makeActive = targetId == null)
            pairingActive = false
            _testState.value = SiTestState.Idle
            _pairingState.value = SiPairingUiState.Success
            SiPairingSaveResult.Success
        } catch (_: SiSecureStorageException) {
            pairingActive = false
            _pairingState.value = SiPairingUiState.SecureStorageFailed
            SiPairingSaveResult.SecureStorageFailure
        } catch (_: SiConfigurationException) {
            pairingActive = false
            _pairingState.value = SiPairingUiState.SaveFailed
            SiPairingSaveResult.StorageFailure
        } catch (_: Exception) {
            pairingActive = false
            _pairingState.value = SiPairingUiState.SaveFailed
            SiPairingSaveResult.StorageFailure
        }
    }

    private fun SiProfile.toUi(): SiProfileUi = try {
        val key = SiKeyStoreCrypto.decrypt(encryptedApiKey)
        val hint = if (key.length <= 4) "••••" else "••••" + key.takeLast(4)
        SiProfileUi(this, hint, needsRepair = false)
    } catch (_: SiSecureStorageException) {
        SiProfileUi(this, "", needsRepair = true)
    }

    private fun findWifiIpv4(): Inet4Address? {
        val manager = getApplication<Application>().getSystemService(ConnectivityManager::class.java)
        val network = manager.activeNetwork ?: return null
        val capabilities = manager.getNetworkCapabilities(network) ?: return null
        if (!capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) return null
        return manager.getLinkProperties(network)
            ?.linkAddresses
            ?.firstOrNull { it.address is Inet4Address && !it.address.isLoopbackAddress }
            ?.address as? Inet4Address
    }
}
