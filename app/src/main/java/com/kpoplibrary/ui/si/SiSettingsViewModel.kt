package com.kpoplibrary.ui.si

import android.app.Application
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import com.google.zxing.common.BitMatrix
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
import com.kpoplibrary.si.SiRequestRunner
import com.kpoplibrary.si.SiRunOutcome
import com.kpoplibrary.si.SiRunSpec
import com.kpoplibrary.si.SiSecureStorageException
import com.kpoplibrary.si.SiSettingsRepository
import com.kpoplibrary.si.SiUsage
import com.kpoplibrary.si.SiUsageStore
import com.kpoplibrary.si.SiUsageSummarizer
import com.kpoplibrary.si.SiUsageSummary
import com.kpoplibrary.si.pairing.LocalKeySyncServer
import com.kpoplibrary.si.pairing.QrCodeGenerator
import java.net.Inet4Address
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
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
    data class Ready(val qrCode: BitMatrix, val expiresAt: Long) : SiPairingUiState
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
    private var server: LocalKeySyncServer? = null

    private val _settingsState = MutableStateFlow<SiSettingsUiState>(SiSettingsUiState.Loading)
    val settingsState: StateFlow<SiSettingsUiState> = _settingsState.asStateFlow()

    private val _pairingState = MutableStateFlow<SiPairingUiState>(SiPairingUiState.Idle)
    val pairingState: StateFlow<SiPairingUiState> = _pairingState.asStateFlow()

    private val _testState = MutableStateFlow<SiTestState>(SiTestState.Idle)
    val testState: StateFlow<SiTestState> = _testState.asStateFlow()

    private val _usageState = MutableStateFlow<SiUsageUiState>(SiUsageUiState.Loading)
    val usageState: StateFlow<SiUsageUiState> = _usageState.asStateFlow()

    private val runner = SiRequestRunner(
        settings = repository,
        usageStore = usageStore,
        onUsageStorageError = { _usageState.value = SiUsageUiState.Error },
    )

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
            val prompts = SiPromptBuilder.testConnection()
            val outcome = runner.run(
                SiRunSpec(
                    feature = SiFeature.TEST,
                    systemPrompt = prompts.first,
                    userPrompt = prompts.second,
                    enableSearch = false,
                    maxOutputTokens = SiPromptBuilder.TEST_MAX_OUTPUT_TOKENS,
                    timeoutMs = SiPromptBuilder.REQUEST_TIMEOUT_MS,
                )
            ) { event ->
                if (event is SiEvent.Completed &&
                    (event.finishReason == SiFinishReason.CONTENT_FILTER || event.text.isBlank())
                ) {
                    throw SiError(SiErrorCode.INVALID_RESPONSE, "SI 测试响应不完整")
                }
            }
            _testState.value = when (outcome) {
                is SiRunOutcome.Completed -> SiTestState.Success(
                    model = outcome.model,
                    latencyMs = outcome.latencyMs,
                    usage = outcome.usage,
                    finishReason = outcome.finishReason,
                )

                is SiRunOutcome.Failed -> SiTestState.Error(outcome.error)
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
                val matrix = QrCodeGenerator.encode(info.url)
                if (matrix == null) {
                    pairingServer.stop()
                    server = null
                    pairingActive = false
                    _pairingState.value = SiPairingUiState.Error
                    return@launch
                }
                _pairingState.value = SiPairingUiState.Ready(
                    qrCode = matrix,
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
