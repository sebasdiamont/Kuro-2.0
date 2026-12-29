package com.example.ui.gen

import android.app.Application
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.gen.CloudImageGenClient
import com.example.data.gen.CustomGenModelInspector
import com.example.data.gen.GenCustomInspectionResult
import com.example.data.gen.GenCustomSourceKind
import com.example.data.gen.GenDeviceCapabilities
import com.example.data.gen.GenDeviceProfiler
import com.example.data.gen.GenDownloadState
import com.example.data.gen.GenDownloadStatus
import com.example.data.gen.GenGenerationProgress
import com.example.data.gen.GenGenerationRequest
import com.example.data.gen.GenMeasuredBenchmark
import com.example.data.gen.GenModelCatalog
import com.example.data.gen.GenModelDeviceRating
import com.example.data.gen.GenModelDownloadManager
import com.example.data.gen.GenModelSpec
import com.example.data.gen.GenSchedulerType
import com.example.data.gen.GenSpecialty
import com.example.data.gen.GeneratedImageRecord
import com.example.data.gen.GeneratedImageStore
import com.example.data.gen.IMAGE_PROVIDER_LOCAL_ONNX_ID
import com.example.data.gen.ImageAspectOption
import com.example.data.gen.ImageCreditInfo
import com.example.data.gen.ImageGenerationBatchRequest
import com.example.data.gen.ImageProviderCredentialVault
import com.example.data.gen.ImageProviderKind
import com.example.data.gen.ImageProviderPresets
import com.example.data.gen.ImageProviderProfile
import com.example.data.gen.ImageProviderSettingsConfig
import com.example.data.gen.ImageProviderStore
import com.example.data.gen.LocalDiffusionEngine
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import okhttp3.Call
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicReference
import kotlin.random.Random

enum class GenSectionTab(val labelEs: String) {
    CREATE("Crear"),
    MODELS("Proveedores y modelos"),
    HISTORY("Historial")
}

enum class GenModelsSubTab(val labelEs: String) {
    PROVIDERS("APIs Cloud y URLs"),
    LOCAL_ONNX("Modelos locales (ONNX)")
}

data class GenUiState(
    val activeSection: GenSectionTab = GenSectionTab.CREATE,
    val activeModelsSubTab: GenModelsSubTab = GenModelsSubTab.PROVIDERS,
    val device: GenDeviceCapabilities? = null,
    val models: List<GenModelSpec> = GenModelCatalog.curatedModels,
    val ratingsByModelId: Map<String, GenModelDeviceRating> = emptyMap(),
    val selectedModelId: String = "tiny_sd_fp16",
    // Unified image provider configuration
    val providerConfig: ImageProviderSettingsConfig = ImageProviderSettingsConfig(),
    val keyHintsByProviderId: Map<String, String> = emptyMap(),
    val creditsByProviderId: Map<String, ImageCreditInfo> = emptyMap(),
    val testingProviderId: String? = null,
    val fetchingModelsProviderId: String? = null,
    val checkingCreditsProviderId: String? = null,
    // Prompt & generation parameters
    val positivePrompt: String = "",
    val negativePrompt: String = "blurry, low quality, deformed, watermark, text",
    val selectedStyleId: String = "none",
    val selectedResolutionId: String = "384_sq",
    val selectedAspectOption: ImageAspectOption = ImageAspectOption.SQUARE,
    val batchCount: Int = 1,
    val allowNsfwFictional: Boolean = false,
    val steps: Int = 14,
    val guidanceScale: Float = 7.0f,
    val seedText: String = "",
    val useRandomSeed: Boolean = true,
    val scheduler: GenSchedulerType = GenSchedulerType.EULER,
    val referenceImageUri: String? = null,
    val referenceStrength: Float = 0.65f,
    val isGenerating: Boolean = false,
    val generationProgress: GenGenerationProgress? = null,
    val lastGeneratedRecord: GeneratedImageRecord? = null,
    val lastGeneratedBatch: List<GeneratedImageRecord> = emptyList(),
    val generationError: String? = null,
    val statusBannerMessage: String? = null,
    val pendingWebBridgeProvider: ImageProviderProfile? = null,
    val pendingWebBridgeRequest: ImageGenerationBatchRequest? = null,
    val history: List<GeneratedImageRecord> = emptyList(),
    val benchmarks: List<GenMeasuredBenchmark> = emptyList(),
    val managedStorageBytes: Long = 0L,
    // Catalog filters
    val searchQuery: String = "",
    val selectedSpecialty: GenSpecialty? = null,
    val onlyDownloadedFilter: Boolean = false,
    val showIncompatibleCatalog: Boolean = true,
    // Custom import
    val customSourceInput: String = "",
    val isInspectingCustom: Boolean = false,
    val customInspection: GenCustomInspectionResult? = null,
    val customError: String? = null
)

class GenViewModel(application: Application) : AndroidViewModel(application) {

    private val appCtx = application.applicationContext
    private val _uiState = MutableStateFlow(GenUiState())
    val uiState: StateFlow<GenUiState> = _uiState.asStateFlow()

    val downloadStates: StateFlow<Map<String, GenDownloadState>> = GenModelDownloadManager.states

    private val downloadJobs = ConcurrentHashMap<String, Job>()
    private var generationJob: Job? = null
    private val activeCloudCall = AtomicReference<Call?>(null)
    private val credentialVault by lazy { ImageProviderCredentialVault(appCtx) }

    init {
        refreshEverything()
        viewModelScope.launch {
            GeneratedImageStore.historyVersion.drop(1).collect {
                val latest = GeneratedImageStore.loadHistory(appCtx)
                val validIds = latest.mapTo(mutableSetOf()) { it.id }
                _uiState.update { s ->
                    s.copy(
                        history = latest,
                        lastGeneratedRecord = s.lastGeneratedRecord?.takeIf { it.id in validIds },
                        lastGeneratedBatch = s.lastGeneratedBatch.filter { it.id in validIds }
                    )
                }
            }
        }
    }

    fun refreshEverything() {
        viewModelScope.launch {
            GenModelDownloadManager.cleanupOrphanTempDirs(appCtx)
            val device = GenDeviceProfiler.inspectDevice(appCtx)
            val custom = GenModelDownloadManager.loadCustomModels(appCtx)
            val combined = GenModelCatalog.curatedModels + custom
            GenModelDownloadManager.refreshStates(appCtx, combined)

            val providerCfg = ImageProviderStore.loadConfig(appCtx)
            val normalizedProviders = providerCfg.normalizedProviders()
            val keyHints = normalizedProviders.associate { p ->
                p.id to credentialVault.getMaskedHint(p.id)
            }

            val dlMap = GenModelDownloadManager.states.value
            val downloadedIds = dlMap.filterValues { it.status == GenDownloadStatus.READY }.keys
            val sorted = GenDeviceProfiler.sortRecommendedFirst(combined, device, downloadedIds)
            val ratings = sorted.associate { it.id to GenDeviceProfiler.evaluateModel(it, device) }

            val defaultSelected = _uiState.value.selectedModelId.takeIf { curId ->
                sorted.any { it.id == curId && it.isCompatible }
            } ?: sorted.firstOrNull { it.id in downloadedIds && it.isCompatible }?.id
                ?: sorted.firstOrNull { it.isCompatible }?.id
                ?: "tiny_sd_fp16"

            val selectedSpec = sorted.firstOrNull { it.id == defaultSelected }
            val defaultResId = if (device.totalRamMb >= 5600L) "512_sq" else "384_sq"

            _uiState.update { state ->
                val keepRes = state.selectedResolutionId.takeIf {
                    GenModelCatalog.resolutionPresets.any { p -> p.id == it }
                } ?: defaultResId
                state.copy(
                    device = device,
                    models = sorted,
                    ratingsByModelId = ratings,
                    selectedModelId = defaultSelected,
                    providerConfig = providerCfg.copy(providers = normalizedProviders),
                    keyHintsByProviderId = keyHints,
                    selectedResolutionId = keepRes,
                    steps = if (state.models == GenModelCatalog.curatedModels && selectedSpec != null) {
                        selectedSpec.recommendedSteps
                    } else state.steps,
                    guidanceScale = if (state.models == GenModelCatalog.curatedModels && selectedSpec != null) {
                        selectedSpec.recommendedCfg
                    } else state.guidanceScale,
                    scheduler = if (state.models == GenModelCatalog.curatedModels && selectedSpec != null) {
                        selectedSpec.defaultScheduler
                    } else state.scheduler,
                    history = GeneratedImageStore.loadHistory(appCtx),
                    benchmarks = GenDeviceProfiler.loadMeasuredBenchmarks(appCtx),
                    managedStorageBytes = GenModelDownloadManager.totalManagedStorageBytes(appCtx)
                )
            }
        }
    }

    fun selectSection(tab: GenSectionTab) {
        _uiState.update { it.copy(activeSection = tab) }
    }

    fun selectModelsSubTab(subTab: GenModelsSubTab) {
        _uiState.update { it.copy(activeModelsSubTab = subTab) }
    }

    fun selectProvider(providerId: String) {
        val currentCfg = _uiState.value.providerConfig
        val target = currentCfg.normalizedProviders().firstOrNull { it.id == providerId } ?: return
        val enabledTarget = if (!target.enabled) target.copy(enabled = true) else target
        val updatedProviders = currentCfg.normalizedProviders().map {
            if (it.id == enabledTarget.id) enabledTarget else it
        }
        val nextCfg = currentCfg.copy(
            providers = updatedProviders,
            activeProviderId = enabledTarget.id
        )
        viewModelScope.launch { ImageProviderStore.saveConfig(appCtx, nextCfg) }

        val validAspects = enabledTarget.resolvedAspectOptions()
        _uiState.update { s ->
            val nextAspect = if (s.selectedAspectOption in validAspects) {
                s.selectedAspectOption
            } else {
                validAspects.first()
            }
            s.copy(
                providerConfig = nextCfg,
                selectedAspectOption = nextAspect,
                batchCount = s.batchCount.coerceIn(1, enabledTarget.maxBatchCount.coerceIn(1, 4)),
                generationError = null
            )
        }
    }

    fun selectProviderModel(providerId: String, modelId: String) {
        val cleanModel = modelId.trim()
        if (providerId == IMAGE_PROVIDER_LOCAL_ONNX_ID) {
            val localModel = _uiState.value.models.firstOrNull { it.id == cleanModel && it.isCompatible }
            if (localModel != null) {
                _uiState.update { s ->
                    s.copy(
                        selectedModelId = localModel.id,
                        steps = localModel.recommendedSteps,
                        guidanceScale = localModel.recommendedCfg,
                        scheduler = localModel.defaultScheduler
                    )
                }
            }
        }
        val currentCfg = _uiState.value.providerConfig
        val nextMap = currentCfg.activeModelByProviderId.toMutableMap().apply {
            put(providerId, cleanModel)
        }
        val nextProviders = currentCfg.normalizedProviders().map { p ->
            if (p.id == providerId && cleanModel.isNotEmpty() && cleanModel !in p.availableModels && p.kind == ImageProviderKind.CUSTOM_REST_API) {
                p.copy(modelId = cleanModel, availableModels = (p.availableModels + cleanModel).distinct())
            } else if (p.id == providerId && cleanModel.isNotEmpty()) {
                p.copy(modelId = cleanModel)
            } else {
                p
            }
        }
        val nextCfg = currentCfg.copy(providers = nextProviders, activeModelByProviderId = nextMap)
        viewModelScope.launch { ImageProviderStore.saveConfig(appCtx, nextCfg) }
        _uiState.update { it.copy(providerConfig = nextCfg) }
    }

    fun setAutoInterpretChatContext(enabled: Boolean) {
        val currentCfg = _uiState.value.providerConfig
        val nextCfg = currentCfg.copy(autoInterpretChatContextWithAi = enabled)
        viewModelScope.launch { ImageProviderStore.saveConfig(appCtx, nextCfg) }
        _uiState.update { it.copy(providerConfig = nextCfg) }
    }

    fun saveCustomProvider(
        profile: ImageProviderProfile,
        newApiKeyOrNull: String?,
        clearApiKey: Boolean = false
    ): String? {
        val validationError = CloudImageGenClient.validateProfile(profile)
        if (validationError != null) return validationError

        val cleanProfile = profile.copy(
            name = profile.name.trim(),
            endpointUrl = profile.endpointUrl.trim(),
            pollEndpointTemplate = profile.pollEndpointTemplate.trim(),
            modelsEndpointUrl = profile.modelsEndpointUrl.trim(),
            creditsEndpointUrl = profile.creditsEndpointUrl.trim(),
            modelId = profile.modelId.trim()
        )

        if (clearApiKey) {
            credentialVault.deleteApiKey(cleanProfile.id)
        } else if (!newApiKeyOrNull.isNullOrBlank()) {
            credentialVault.saveApiKey(cleanProfile.id, newApiKeyOrNull.trim())
        }

        val currentCfg = _uiState.value.providerConfig
        val existing = currentCfg.normalizedProviders()
        val replaced = if (existing.any { it.id == cleanProfile.id }) {
            existing.map { if (it.id == cleanProfile.id) cleanProfile else it }
        } else {
            existing + cleanProfile
        }
        val nextCfg = currentCfg.copy(
            providers = replaced,
            activeProviderId = if (cleanProfile.enabled) cleanProfile.id else currentCfg.activeProviderId
        )
        viewModelScope.launch { ImageProviderStore.saveConfig(appCtx, nextCfg) }

        val updatedHints = replaced.associate { p ->
            p.id to credentialVault.getMaskedHint(p.id)
        }

        _uiState.update {
            it.copy(
                providerConfig = nextCfg,
                keyHintsByProviderId = updatedHints,
                statusBannerMessage = "Proveedor «${cleanProfile.name}» guardado correctamente."
            )
        }
        return null
    }

    fun toggleProviderEnabled(providerId: String, enabled: Boolean) {
        val currentCfg = _uiState.value.providerConfig
        val list = currentCfg.normalizedProviders()
        val enabledCount = list.count { it.enabled }
        if (!enabled && enabledCount <= 1 && list.firstOrNull { it.id == providerId }?.enabled == true) {
            _uiState.update { it.copy(statusBannerMessage = "Debe permanecer al menos un proveedor activo.") }
            return
        }
        val updated = list.map { if (it.id == providerId) it.copy(enabled = enabled) else it }
        val nextActive = if (currentCfg.activeProviderId == providerId && !enabled) {
            updated.firstOrNull { it.enabled }?.id ?: IMAGE_PROVIDER_LOCAL_ONNX_ID
        } else {
            currentCfg.activeProviderId
        }
        val nextCfg = currentCfg.copy(providers = updated, activeProviderId = nextActive)
        viewModelScope.launch { ImageProviderStore.saveConfig(appCtx, nextCfg) }
        _uiState.update { it.copy(providerConfig = nextCfg) }
    }

    fun deleteProvider(providerId: String) {
        if (providerId == IMAGE_PROVIDER_LOCAL_ONNX_ID || providerId == "provider_perchance_web") {
            _uiState.update { it.copy(statusBannerMessage = "Los motores base de Kuro se pueden desactivar, no eliminar.") }
            return
        }
        credentialVault.deleteApiKey(providerId)
        val currentCfg = _uiState.value.providerConfig
        val remaining = currentCfg.normalizedProviders().filterNot { it.id == providerId }
        val nextActive = if (currentCfg.activeProviderId == providerId) {
            remaining.firstOrNull { it.enabled }?.id ?: IMAGE_PROVIDER_LOCAL_ONNX_ID
        } else {
            currentCfg.activeProviderId
        }
        val nextCfg = currentCfg.copy(
            providers = remaining,
            activeProviderId = nextActive,
            activeModelByProviderId = currentCfg.activeModelByProviderId - providerId
        )
        viewModelScope.launch { ImageProviderStore.saveConfig(appCtx, nextCfg) }
        _uiState.update { s ->
            s.copy(
                providerConfig = nextCfg,
                keyHintsByProviderId = s.keyHintsByProviderId - providerId,
                creditsByProviderId = s.creditsByProviderId - providerId,
                statusBannerMessage = "Proveedor eliminado."
            )
        }
    }

    fun restoreBuiltInProviders() {
        val currentCfg = _uiState.value.providerConfig
        val customOnly = currentCfg.normalizedProviders().filterNot { it.isBuiltInPreset }
        val merged = ImageProviderPresets.defaultProviders() + customOnly
        val nextCfg = currentCfg.copy(providers = merged)
        viewModelScope.launch { ImageProviderStore.saveConfig(appCtx, nextCfg) }
        _uiState.update {
            it.copy(
                providerConfig = nextCfg,
                statusBannerMessage = "Proveedores preconfigurados restaurados (tus APIs/URLs personalizadas se conservan)."
            )
        }
    }

    fun testProviderConnection(
        profile: ImageProviderProfile,
        pendingApiKeyOrNull: String? = null,
        onResult: (Result<String>) -> Unit = {}
    ) {
        viewModelScope.launch {
            _uiState.update { it.copy(testingProviderId = profile.id) }
            val resolvedKey = pendingApiKeyOrNull?.trim()?.takeIf { it.isNotEmpty() }
                ?: credentialVault.getApiKey(profile.id)
            val result = if (profile.kind == ImageProviderKind.PERCHANCE_WEB || profile.kind == ImageProviderKind.CUSTOM_WEB_URL) {
                val err = CloudImageGenClient.validateProfile(profile)
                if (err != null) Result.failure(IllegalArgumentException(err))
                else Result.success("URL válida para WebView aislada: ${profile.endpointUrl}")
            } else if (profile.kind == ImageProviderKind.LOCAL_ONNX) {
                val ready = downloadStates.value.values.count { it.status == GenDownloadStatus.READY }
                Result.success("Motor ONNX local operativo ($ready modelo(s) descargado(s)).")
            } else {
                CloudImageGenClient.testConnection(profile, resolvedKey)
            }
            _uiState.update {
                it.copy(
                    testingProviderId = null,
                    statusBannerMessage = result.getOrElse { e -> e.message ?: "Error de conexión." }
                )
            }
            onResult(result)
        }
    }

    fun refreshProviderModels(
        profile: ImageProviderProfile,
        pendingApiKeyOrNull: String? = null,
        onResult: (Result<List<String>>) -> Unit = {}
    ) {
        viewModelScope.launch {
            _uiState.update { it.copy(fetchingModelsProviderId = profile.id) }
            val resolvedKey = pendingApiKeyOrNull?.trim()?.takeIf { it.isNotEmpty() }
                ?: credentialVault.getApiKey(profile.id)
            val res = CloudImageGenClient.fetchRemoteModels(profile, resolvedKey)
            res.onSuccess { discovered ->
                val currentCfg = _uiState.value.providerConfig
                val updatedProviders = currentCfg.normalizedProviders().map { p ->
                    if (p.id == profile.id) {
                        val nextModel = p.modelId.takeIf { it in discovered } ?: discovered.firstOrNull().orEmpty()
                        p.copy(availableModels = discovered, modelId = nextModel)
                    } else p
                }
                val nextCfg = currentCfg.copy(providers = updatedProviders)
                ImageProviderStore.saveConfig(appCtx, nextCfg)
                _uiState.update {
                    it.copy(
                        fetchingModelsProviderId = null,
                        providerConfig = nextCfg,
                        statusBannerMessage = "Se obtuvieron ${discovered.size} modelos de ${profile.name}."
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        fetchingModelsProviderId = null,
                        statusBannerMessage = err.message ?: "No se pudieron obtener modelos."
                    )
                }
            }
            onResult(res)
        }
    }

    fun refreshProviderCredits(
        profile: ImageProviderProfile,
        pendingApiKeyOrNull: String? = null
    ) {
        viewModelScope.launch {
            _uiState.update { it.copy(checkingCreditsProviderId = profile.id) }
            val resolvedKey = pendingApiKeyOrNull?.trim()?.takeIf { it.isNotEmpty() }
                ?: credentialVault.getApiKey(profile.id)
            val res = CloudImageGenClient.checkCredits(profile, resolvedKey)
            _uiState.update { s ->
                val info = res.getOrElse { err ->
                    ImageCreditInfo(
                        pricingSummary = profile.pricingNote,
                        lastCheckedMs = System.currentTimeMillis(),
                        errorMessage = err.message
                    )
                }
                s.copy(
                    checkingCreditsProviderId = null,
                    creditsByProviderId = s.creditsByProviderId + (profile.id to info),
                    statusBannerMessage = info.errorMessage ?: if (info.balanceLabel.isNotBlank()) {
                        "${profile.name}: ${info.balanceLabel}"
                    } else null
                )
            }
        }
    }

    fun selectModel(model: GenModelSpec) {
        if (!model.isCompatible) {
            _uiState.update {
                it.copy(
                    statusBannerMessage = model.incompatibilityReason.ifBlank {
                        "Este modelo no es compatible con la ejecución local en Android."
                    }
                )
            }
            return
        }
        val currentState = _uiState.value
        val validRes = GenModelCatalog.compatibleResolutionsFor(
            model,
            currentState.device?.totalRamMb ?: 4096L
        )
        val resId = if (validRes.any { it.id == currentState.selectedResolutionId }) {
            currentState.selectedResolutionId
        } else {
            validRes.firstOrNull()?.id ?: "384_sq"
        }

        val cfg = currentState.providerConfig
        val nextCfg = cfg.copy(
            activeProviderId = IMAGE_PROVIDER_LOCAL_ONNX_ID,
            activeModelByProviderId = cfg.activeModelByProviderId + (IMAGE_PROVIDER_LOCAL_ONNX_ID to model.id)
        )
        viewModelScope.launch { ImageProviderStore.saveConfig(appCtx, nextCfg) }

        _uiState.update {
            it.copy(
                providerConfig = nextCfg,
                selectedModelId = model.id,
                steps = model.recommendedSteps,
                guidanceScale = model.recommendedCfg,
                scheduler = model.defaultScheduler,
                selectedResolutionId = resId,
                referenceImageUri = if (model.supportsImg2Img) it.referenceImageUri else null,
                activeSection = GenSectionTab.CREATE
            )
        }
    }

    fun updatePrompt(value: String) {
        _uiState.update { it.copy(positivePrompt = value, generationError = null) }
    }

    fun updateNegativePrompt(value: String) {
        _uiState.update { it.copy(negativePrompt = value) }
    }

    fun selectStyle(styleId: String) {
        _uiState.update { it.copy(selectedStyleId = styleId) }
    }

    fun selectResolution(resolutionId: String) {
        _uiState.update { it.copy(selectedResolutionId = resolutionId) }
    }

    fun selectAspectOption(aspect: ImageAspectOption) {
        _uiState.update { it.copy(selectedAspectOption = aspect) }
    }

    fun updateBatchCount(count: Int) {
        val active = _uiState.value.providerConfig.resolveActiveProvider()
        _uiState.update { it.copy(batchCount = count.coerceIn(1, active.maxBatchCount.coerceIn(1, 4))) }
    }

    fun toggleNsfwFictional(enabled: Boolean) {
        _uiState.update { it.copy(allowNsfwFictional = enabled) }
    }

    fun updateSteps(steps: Int) {
        _uiState.update { it.copy(steps = steps) }
    }

    fun updateGuidance(cfg: Float) {
        _uiState.update { it.copy(guidanceScale = cfg) }
    }

    fun updateScheduler(scheduler: GenSchedulerType) {
        _uiState.update { it.copy(scheduler = scheduler) }
    }

    fun updateSeedText(seed: String) {
        val digits = seed.filter { it.isDigit() }.take(12)
        _uiState.update { it.copy(seedText = digits, useRandomSeed = digits.isBlank()) }
    }

    fun toggleRandomSeed(random: Boolean) {
        _uiState.update { it.copy(useRandomSeed = random) }
    }

    fun setReferenceImageUri(uri: Uri?) {
        _uiState.update { it.copy(referenceImageUri = uri?.toString()) }
    }

    fun updateReferenceStrength(strength: Float) {
        _uiState.update { it.copy(referenceStrength = strength.coerceIn(0.15f, 0.95f)) }
    }

    fun updateSearchQuery(q: String) {
        _uiState.update { it.copy(searchQuery = q) }
    }

    fun selectSpecialtyFilter(specialty: GenSpecialty?) {
        _uiState.update { it.copy(selectedSpecialty = specialty) }
    }

    fun toggleOnlyDownloadedFilter() {
        _uiState.update { it.copy(onlyDownloadedFilter = !it.onlyDownloadedFilter) }
    }

    fun toggleShowIncompatible() {
        _uiState.update { it.copy(showIncompatibleCatalog = !it.showIncompatibleCatalog) }
    }

    fun clearBanner() {
        _uiState.update { it.copy(statusBannerMessage = null, generationError = null) }
    }

    fun dismissWebBridge() {
        _uiState.update { it.copy(pendingWebBridgeProvider = null, pendingWebBridgeRequest = null) }
    }

    fun completeWebBridgeCapture(bitmaps: List<Bitmap>) {
        val state = _uiState.value
        val provider = state.pendingWebBridgeProvider
        val req = state.pendingWebBridgeRequest
        _uiState.update { it.copy(pendingWebBridgeProvider = null, pendingWebBridgeRequest = null) }
        if (provider == null || req == null || bitmaps.isEmpty()) {
            bitmaps.forEach { runCatching { it.recycle() } }
            return
        }
        viewModelScope.launch {
            val saved = saveWebCapturedBitmaps(provider, req, bitmaps, durationMs = 0L)
            _uiState.update { s ->
                s.copy(
                    lastGeneratedBatch = saved,
                    lastGeneratedRecord = saved.firstOrNull() ?: s.lastGeneratedRecord,
                    history = GeneratedImageStore.loadHistory(appCtx),
                    statusBannerMessage = "${saved.size} imagen(es) capturada(s) desde ${provider.name} y guardada(s) en tu historial."
                )
            }
        }
    }

    fun startDownload(model: GenModelSpec) {
        if (!model.isCompatible) return
        if (downloadJobs[model.id]?.isActive == true) {
            _uiState.update { it.copy(statusBannerMessage = "La descarga de ${model.name} ya está en curso.") }
            return
        }
        val job = viewModelScope.launch {
            val result = GenModelDownloadManager.downloadModel(appCtx, model)
            result.onSuccess {
                _uiState.update {
                    it.copy(
                        selectedModelId = model.id,
                        statusBannerMessage = "${model.name} listo para usar sin conexión.",
                        managedStorageBytes = GenModelDownloadManager.totalManagedStorageBytes(appCtx)
                    )
                }
                refreshEverything()
            }.onFailure { err ->
                if (err !is CancellationException) {
                    _uiState.update {
                        it.copy(statusBannerMessage = err.message ?: "Error al descargar ${model.name}.")
                    }
                }
            }
        }
        downloadJobs[model.id] = job
        job.invokeOnCompletion { downloadJobs.remove(model.id) }
    }

    fun cancelDownload(modelId: String) {
        downloadJobs[modelId]?.cancel()
        downloadJobs.remove(modelId)
        _uiState.update { it.copy(statusBannerMessage = "Descarga cancelada y archivos temporales eliminados.") }
    }

    fun deleteModel(model: GenModelSpec) {
        downloadJobs[model.id]?.cancel()
        downloadJobs.remove(model.id)
        val freed = if (model.isCustom) {
            GenModelDownloadManager.removeCustomModel(appCtx, model)
        } else {
            GenModelDownloadManager.deleteModel(appCtx, model)
        }
        val freedMb = String.format("%.1f MB", freed / (1024.0 * 1024.0))
        _uiState.update {
            it.copy(
                statusBannerMessage = "${model.name} eliminado ($freedMb liberados).",
                managedStorageBytes = GenModelDownloadManager.totalManagedStorageBytes(appCtx)
            )
        }
        refreshEverything()
    }

    fun generateImage() {
        val state = _uiState.value
        if (state.isGenerating) return
        val provider = state.providerConfig.resolveActiveProvider()

        if (provider.kind == ImageProviderKind.PERCHANCE_WEB || provider.kind == ImageProviderKind.CUSTOM_WEB_URL) {
            val req = ImageGenerationBatchRequest(
                providerId = provider.id,
                modelId = provider.modelId,
                positivePrompt = state.positivePrompt,
                negativePrompt = state.negativePrompt,
                styleId = state.selectedStyleId,
                aspectOption = state.selectedAspectOption,
                width = state.selectedAspectOption.width1024,
                height = state.selectedAspectOption.height1024,
                count = state.batchCount.coerceIn(1, 4),
                steps = state.steps,
                guidanceScale = state.guidanceScale,
                allowNsfwFictional = state.allowNsfwFictional
            )
            _uiState.update {
                it.copy(
                    generationError = null,
                    pendingWebBridgeProvider = provider,
                    pendingWebBridgeRequest = req
                )
            }
            return
        }

        if (provider.kind == ImageProviderKind.CUSTOM_REST_API) {
            if (state.positivePrompt.isBlank()) {
                _uiState.update { it.copy(generationError = "Escribe una descripción (prompt) para generar la imagen.") }
                return
            }
            val resolvedSeed = if (state.useRandomSeed || state.seedText.isBlank()) {
                Random.nextLong(1L, 2_147_483_647L)
            } else {
                state.seedText.toLongOrNull() ?: Random.nextLong(1L, 2_147_483_647L)
            }
            val resolvedModel = state.providerConfig.resolveModelFor(provider)
            val aspect = state.selectedAspectOption
            val req = ImageGenerationBatchRequest(
                providerId = provider.id,
                modelId = resolvedModel,
                positivePrompt = state.positivePrompt,
                negativePrompt = state.negativePrompt,
                styleId = state.selectedStyleId,
                aspectOption = aspect,
                width = aspect.width512,
                height = aspect.height512,
                count = state.batchCount.coerceIn(1, provider.maxBatchCount.coerceIn(1, 4)),
                steps = state.steps,
                guidanceScale = state.guidanceScale,
                seed = resolvedSeed,
                allowNsfwFictional = state.allowNsfwFictional
            )
            generationJob = viewModelScope.launch {
                _uiState.update {
                    it.copy(
                        isGenerating = true,
                        generationError = null,
                        seedText = resolvedSeed.toString(),
                        generationProgress = GenGenerationProgress(
                            stageLabel = "Conectando con ${provider.name}…",
                            stepIndex = 0,
                            totalSteps = req.count,
                            elapsedMs = 0L,
                            estimatedRemainingMs = null
                        )
                    )
                }
                val startMs = System.currentTimeMillis()
                val res = generateUnifiedBatch(req) { prog ->
                    _uiState.update { s -> s.copy(generationProgress = prog) }
                }
                res.onSuccess { records ->
                    val elapsed = System.currentTimeMillis() - startMs
                    _uiState.update { s ->
                        s.copy(
                            isGenerating = false,
                            generationProgress = null,
                            lastGeneratedBatch = records,
                            lastGeneratedRecord = records.firstOrNull() ?: s.lastGeneratedRecord,
                            history = GeneratedImageStore.loadHistory(appCtx),
                            statusBannerMessage = "${records.size} imagen(es) generada(s) con ${provider.name} en ${String.format("%.1f s", elapsed / 1000.0)}."
                        )
                    }
                }.onFailure { err ->
                    if (err is CancellationException) {
                        _uiState.update {
                            it.copy(isGenerating = false, generationProgress = null, statusBannerMessage = "Generación cancelada.")
                        }
                    } else {
                        _uiState.update {
                            it.copy(
                                isGenerating = false,
                                generationProgress = null,
                                generationError = err.message ?: "Error al generar en ${provider.name}."
                            )
                        }
                    }
                }
            }
            return
        }

        // Local ONNX execution (preserved full behavior)
        val model = state.models.firstOrNull { it.id == state.selectedModelId }
        if (model == null || !model.isCompatible) {
            _uiState.update { it.copy(generationError = "Selecciona un modelo compatible antes de generar.") }
            return
        }
        val dlState = downloadStates.value[model.id]
        val modelDir = GenModelDownloadManager.resolveExistingModelDir(appCtx, model)
        if (dlState?.status != GenDownloadStatus.READY || modelDir == null) {
            _uiState.update {
                it.copy(
                    generationError = "El modelo ${model.name} aún no está descargado. Descárgalo desde «Proveedores y modelos → Modelos locales (ONNX)»."
                )
            }
            return
        }
        if (state.positivePrompt.isBlank()) {
            _uiState.update { it.copy(generationError = "Escribe una descripción (prompt) para generar la imagen.") }
            return
        }

        val res = GenModelCatalog.resolutionPresets.firstOrNull { it.id == state.selectedResolutionId }
            ?: GenModelCatalog.resolutionPresets[1]
        val resolvedSeed = if (state.useRandomSeed || state.seedText.isBlank()) {
            Random.nextLong(1L, 4_294_967_295L)
        } else {
            state.seedText.toLongOrNull() ?: Random.nextLong(1L, 4_294_967_295L)
        }

        val request = GenGenerationRequest(
            modelId = model.id,
            positivePrompt = state.positivePrompt,
            negativePrompt = state.negativePrompt,
            styleId = state.selectedStyleId,
            width = res.width,
            height = res.height,
            steps = state.steps.coerceIn(model.minSteps, model.maxSteps),
            guidanceScale = state.guidanceScale.coerceIn(model.minCfg, model.maxCfg),
            seed = resolvedSeed,
            scheduler = state.scheduler,
            referenceImageUri = state.referenceImageUri,
            referenceStrength = state.referenceStrength
        )

        generationJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isGenerating = true,
                    generationError = null,
                    seedText = resolvedSeed.toString(),
                    generationProgress = GenGenerationProgress(
                        stageLabel = "Preparando motor local...",
                        stepIndex = 0,
                        totalSteps = request.steps,
                        elapsedMs = 0L,
                        estimatedRemainingMs = null
                    )
                )
            }
            try {
                val output = LocalDiffusionEngine.generate(
                    context = appCtx,
                    model = model,
                    modelDir = modelDir,
                    request = request,
                    onProgress = { prog ->
                        _uiState.update { s -> s.copy(generationProgress = prog) }
                    }
                )
                val record = GeneratedImageStore.saveGeneration(
                    context = appCtx,
                    bitmap = output.bitmap,
                    request = request,
                    modelName = model.name,
                    durationMs = output.durationMs,
                    usedReferenceImage = output.usedReferenceImage,
                    providerId = IMAGE_PROVIDER_LOCAL_ONNX_ID,
                    providerName = "Local (ONNX)"
                )
                output.bitmap.recycle()
                _uiState.update { s ->
                    s.copy(
                        isGenerating = false,
                        generationProgress = null,
                        lastGeneratedBatch = listOf(record),
                        lastGeneratedRecord = record,
                        history = GeneratedImageStore.loadHistory(appCtx),
                        benchmarks = GenDeviceProfiler.loadMeasuredBenchmarks(appCtx),
                        device = GenDeviceProfiler.inspectDevice(appCtx),
                        statusBannerMessage = "Imagen generada localmente en ${String.format("%.1f s", output.durationMs / 1000.0)} (semilla $resolvedSeed)."
                    )
                }
            } catch (_: CancellationException) {
                _uiState.update {
                    it.copy(
                        isGenerating = false,
                        generationProgress = null,
                        statusBannerMessage = "Generación cancelada."
                    )
                }
            } catch (t: Throwable) {
                _uiState.update {
                    it.copy(
                        isGenerating = false,
                        generationProgress = null,
                        generationError = t.message ?: "Error durante la generación local."
                    )
                }
            }
        }
    }

    /**
     * Unified image batch pipeline used by both the main Generator screen AND the
     * contextual AI Chat image modal so there is only one real image generation engine.
     */
    suspend fun generateUnifiedBatch(
        request: ImageGenerationBatchRequest,
        onProgress: (GenGenerationProgress) -> Unit = {}
    ): Result<List<GeneratedImageRecord>> {
        val state = _uiState.value
        val provider = state.providerConfig.normalizedProviders().firstOrNull { it.id == request.providerId }
            ?: return Result.failure(IllegalArgumentException("Proveedor de imágenes no encontrado."))
        val startedAtMs = System.currentTimeMillis()

        return when (provider.kind) {
            ImageProviderKind.CUSTOM_REST_API -> {
                val apiKey = credentialVault.getApiKey(provider.id)
                val cloudRes = CloudImageGenClient.generateImages(
                    profile = provider,
                    apiKey = apiKey,
                    request = request,
                    onCallCreated = { call -> activeCloudCall.set(call) },
                    onProgress = { label, doneCount, totalCount ->
                        onProgress(
                            GenGenerationProgress(
                                stageLabel = label,
                                stepIndex = doneCount,
                                totalSteps = totalCount.coerceAtLeast(1),
                                elapsedMs = System.currentTimeMillis() - startedAtMs,
                                estimatedRemainingMs = null
                            )
                        )
                    }
                )
                activeCloudCall.set(null)
                cloudRes.map { items ->
                    val durationMs = (System.currentTimeMillis() - startedAtMs).coerceAtLeast(1L)
                    val records = items.map { item ->
                        val rec = GeneratedImageStore.saveExternalGeneration(
                            context = appCtx,
                            bitmap = item.bitmap,
                            provider = provider,
                            modelName = request.modelId.ifBlank { provider.modelId },
                            positivePrompt = request.positivePrompt,
                            negativePrompt = request.negativePrompt,
                            styleId = request.styleId,
                            steps = request.steps,
                            guidanceScale = request.guidanceScale,
                            seed = item.resolvedSeed,
                            durationMs = durationMs
                        )
                        runCatching { item.bitmap.recycle() }
                        rec
                    }
                    _uiState.update { it.copy(history = GeneratedImageStore.loadHistory(appCtx)) }
                    records
                }
            }

            ImageProviderKind.LOCAL_ONNX -> {
                val resolvedModelId = request.modelId.ifBlank { state.selectedModelId }
                val model = state.models.firstOrNull { it.id == resolvedModelId && it.isCompatible }
                    ?: state.models.firstOrNull { m ->
                        m.isCompatible && downloadStates.value[m.id]?.status == GenDownloadStatus.READY
                    }
                    ?: return Result.failure(IllegalStateException("No hay ningún modelo local ONNX compatible."))
                val modelDir = GenModelDownloadManager.resolveExistingModelDir(appCtx, model)
                    ?: return Result.failure(
                        IllegalStateException("El modelo local «${model.name}» no está descargado. Descárgalo o elige un proveedor en la nube.")
                    )

                val styleObj = provider.resolvedStyles().firstOrNull { it.id == request.styleId }
                val finalPrompt = buildString {
                    append(request.positivePrompt.trim())
                    val suffix = if (request.styleId == "custom") request.customStyleText.trim() else styleObj?.promptSuffix.orEmpty().trim()
                    if (suffix.isNotEmpty()) {
                        if (isNotEmpty()) append(", ")
                        append(suffix)
                    }
                }.trim()

                val count = request.count.coerceIn(1, 4)
                val baseSeed = request.seed ?: Random.nextLong(1L, 4_294_967_295L)
                val saved = mutableListOf<GeneratedImageRecord>()

                return try {
                    for (idx in 0 until count) {
                        currentCoroutineContext().ensureActive()
                        val itemSeed = baseSeed + idx
                        val req = GenGenerationRequest(
                            modelId = model.id,
                            positivePrompt = finalPrompt,
                            negativePrompt = request.negativePrompt,
                            styleId = request.styleId,
                            width = request.width.coerceIn(256, 768),
                            height = request.height.coerceIn(256, 768),
                            steps = request.steps.coerceIn(model.minSteps, model.maxSteps),
                            guidanceScale = request.guidanceScale.coerceIn(model.minCfg, model.maxCfg),
                            seed = itemSeed,
                            scheduler = model.defaultScheduler
                        )
                        val output = LocalDiffusionEngine.generate(
                            context = appCtx,
                            model = model,
                            modelDir = modelDir,
                            request = req,
                            onProgress = { p ->
                                onProgress(
                                    p.copy(stageLabel = if (count > 1) "(${idx + 1}/$count) ${p.stageLabel}" else p.stageLabel)
                                )
                            }
                        )
                        val rec = GeneratedImageStore.saveGeneration(
                            context = appCtx,
                            bitmap = output.bitmap,
                            request = req,
                            modelName = model.name,
                            durationMs = output.durationMs,
                            usedReferenceImage = output.usedReferenceImage,
                            providerId = IMAGE_PROVIDER_LOCAL_ONNX_ID,
                            providerName = "Local (ONNX)"
                        )
                        output.bitmap.recycle()
                        saved += rec
                    }
                    _uiState.update {
                        it.copy(
                            history = GeneratedImageStore.loadHistory(appCtx),
                            benchmarks = GenDeviceProfiler.loadMeasuredBenchmarks(appCtx)
                        )
                    }
                    Result.success(saved)
                } catch (ce: CancellationException) {
                    throw ce
                } catch (t: Throwable) {
                    if (saved.isNotEmpty()) Result.success(saved)
                    else Result.failure(IllegalStateException(t.message ?: "Error en generación local."))
                }
            }

            ImageProviderKind.PERCHANCE_WEB,
            ImageProviderKind.CUSTOM_WEB_URL -> {
                Result.failure(IllegalStateException("Este proveedor web se ejecuta mediante el visor WebView controlado."))
            }
        }
    }

    fun saveWebCapturedBitmaps(
        provider: ImageProviderProfile,
        request: ImageGenerationBatchRequest,
        bitmaps: List<Bitmap>,
        durationMs: Long
    ): List<GeneratedImageRecord> {
        val records = bitmaps.mapIndexed { idx, bmp ->
            val rec = GeneratedImageStore.saveExternalGeneration(
                context = appCtx,
                bitmap = bmp,
                provider = provider,
                modelName = request.modelId.ifBlank { provider.name },
                positivePrompt = request.positivePrompt,
                negativePrompt = request.negativePrompt,
                styleId = request.styleId,
                steps = request.steps,
                guidanceScale = request.guidanceScale,
                seed = (request.seed ?: System.currentTimeMillis()) + idx,
                durationMs = durationMs
            )
            runCatching { bmp.recycle() }
            rec
        }
        _uiState.update { it.copy(history = GeneratedImageStore.loadHistory(appCtx)) }
        return records
    }

    fun cancelActiveUnifiedBatch() {
        activeCloudCall.getAndSet(null)?.cancel()
    }

    fun cancelGeneration() {
        activeCloudCall.getAndSet(null)?.cancel()
        generationJob?.cancel()
        generationJob = null
    }

    fun reuseParameters(record: GeneratedImageRecord, useAsReference: Boolean = false) {
        val resMatch = GenModelCatalog.resolutionPresets.firstOrNull {
            it.width == record.width && it.height == record.height
        }?.id ?: _uiState.value.selectedResolutionId
        val sched = runCatching { GenSchedulerType.valueOf(record.schedulerName) }
            .getOrDefault(GenSchedulerType.EULER)
        val refUri = if (useAsReference) {
            Uri.fromFile(GeneratedImageStore.imageFileFor(appCtx, record)).toString()
        } else null

        _uiState.update { s ->
            s.copy(
                selectedModelId = record.modelId.takeIf { id -> s.models.any { it.id == id } } ?: s.selectedModelId,
                positivePrompt = record.positivePrompt,
                negativePrompt = record.negativePrompt,
                selectedStyleId = record.styleId,
                selectedResolutionId = resMatch,
                steps = record.steps,
                guidanceScale = record.guidanceScale,
                seedText = record.seed.toString(),
                useRandomSeed = useAsReference,
                scheduler = sched,
                referenceImageUri = refUri,
                referenceStrength = record.referenceStrength,
                activeSection = GenSectionTab.CREATE,
                statusBannerMessage = if (useAsReference) {
                    "Imagen cargada como referencia img2img."
                } else {
                    "Parámetros y semilla (${record.seed}) cargados para regenerar."
                }
            )
        }
    }

    fun exportRecordToGallery(record: GeneratedImageRecord) {
        viewModelScope.launch {
            GeneratedImageStore.exportToDevicePictures(appCtx, record)
                .onSuccess { path ->
                    _uiState.update { it.copy(statusBannerMessage = "Guardada en galería: $path") }
                }
                .onFailure { err ->
                    _uiState.update { it.copy(statusBannerMessage = err.message ?: "No se pudo exportar.") }
                }
        }
    }

    fun shareRecord(record: GeneratedImageRecord) {
        runCatching {
            val uri = GeneratedImageStore.getShareUri(appCtx, record)
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "image/png"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_TEXT, "${record.positivePrompt} · ${record.providerName} (${record.modelName}) · Seed ${record.seed}")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            val chooser = Intent.createChooser(intent, "Compartir imagen generada").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            appCtx.startActivity(chooser)
        }.onFailure { err ->
            _uiState.update { it.copy(statusBannerMessage = err.message ?: "No se pudo compartir la imagen.") }
        }
    }

    fun deleteRecord(record: GeneratedImageRecord) {
        deleteRecordById(record.id)
    }

    fun deleteRecordById(recordId: String) {
        GeneratedImageStore.deleteRecord(appCtx, recordId)
        _uiState.update { s ->
            s.copy(
                history = GeneratedImageStore.loadHistory(appCtx),
                lastGeneratedRecord = if (s.lastGeneratedRecord?.id == recordId) null else s.lastGeneratedRecord,
                lastGeneratedBatch = s.lastGeneratedBatch.filterNot { it.id == recordId },
                statusBannerMessage = "Imagen eliminada del historial."
            )
        }
    }

    // Custom Model Inspection & Import (Local ONNX)
    fun updateCustomSourceInput(value: String) {
        _uiState.update { it.copy(customSourceInput = value, customError = null) }
    }

    fun inspectRemoteCustomSource() {
        val raw = _uiState.value.customSourceInput.trim()
        if (raw.isBlank()) {
            _uiState.update { it.copy(customError = "Pega un enlace de Hugging Face, Civitai o URL directa.") }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isInspectingCustom = true, customError = null, customInspection = null) }
            runCatching { CustomGenModelInspector.inspectRemoteSource(raw) }
                .onSuccess { res ->
                    _uiState.update { it.copy(isInspectingCustom = false, customInspection = res) }
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(
                            isInspectingCustom = false,
                            customError = err.message ?: "Error al inspeccionar el repositorio."
                        )
                    }
                }
        }
    }

    fun inspectLocalFile(uri: Uri) {
        viewModelScope.launch {
            _uiState.update { it.copy(isInspectingCustom = true, customError = null, customInspection = null) }
            runCatching { CustomGenModelInspector.inspectLocalFileUri(appCtx, uri) }
                .onSuccess { res ->
                    _uiState.update { it.copy(isInspectingCustom = false, customInspection = res) }
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(isInspectingCustom = false, customError = err.message ?: "Error al leer archivo.")
                    }
                }
        }
    }

    fun importLocalOnnxFolder(treeUri: Uri) {
        viewModelScope.launch {
            _uiState.update { it.copy(isInspectingCustom = true, customError = null, customInspection = null) }
            runCatching { CustomGenModelInspector.inspectAndImportLocalFolder(appCtx, treeUri) }
                .onSuccess { res ->
                    _uiState.update {
                        it.copy(
                            isInspectingCustom = false,
                            customInspection = res,
                            statusBannerMessage = if (res.isCompatible) {
                                "${res.detectedName} importado localmente y listo para usar sin conexión."
                            } else res.compatibilitySummary
                        )
                    }
                    if (res.isCompatible) refreshEverything()
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(isInspectingCustom = false, customError = err.message ?: "Error al importar carpeta ONNX.")
                    }
                }
        }
    }

    fun installInspectedRemoteModel() {
        val inspection = _uiState.value.customInspection ?: return
        val spec = inspection.importableModelSpec ?: return
        val isLocalNoDownload =
            inspection.sourceKind == GenCustomSourceKind.LOCAL_FILE_OR_DIR && spec.files.isEmpty()

        if (isLocalNoDownload) {
            if (spec.localRootPath.isNullOrBlank()) {
                if (downloadJobs[spec.id]?.isActive == true) {
                    _uiState.update { it.copy(statusBannerMessage = "La importación de ${spec.name} ya está en curso.") }
                    return
                }
                GenModelDownloadManager.saveCustomModel(appCtx, spec)
                refreshEverything()
                _uiState.update {
                    it.copy(
                        customInspection = null,
                        customSourceInput = "",
                        customError = null,
                        statusBannerMessage = "Añadiendo ${spec.name} al dispositivo sin descargar nada..."
                    )
                }
                val job = viewModelScope.launch {
                    val result = GenModelDownloadManager.importLocalFile(appCtx, spec)
                    result.onSuccess { updated ->
                        _uiState.update {
                            it.copy(
                                selectedModelId = updated.id,
                                statusBannerMessage = "${updated.name} añadido al dispositivo sin descargar nada.",
                                managedStorageBytes = GenModelDownloadManager.totalManagedStorageBytes(appCtx)
                            )
                        }
                        refreshEverything()
                    }.onFailure { err ->
                        if (err !is CancellationException) {
                            _uiState.update {
                                it.copy(statusBannerMessage = err.message ?: "No se pudo importar ${spec.name}.")
                            }
                        }
                    }
                }
                downloadJobs[spec.id] = job
                job.invokeOnCompletion { downloadJobs.remove(spec.id) }
            } else {
                GenModelDownloadManager.saveCustomModel(appCtx, spec)
                _uiState.update {
                    it.copy(
                        customInspection = null,
                        customSourceInput = "",
                        customError = null,
                        selectedModelId = spec.id,
                        statusBannerMessage = "${spec.name} añadido localmente sin descargar nada.",
                        managedStorageBytes = GenModelDownloadManager.totalManagedStorageBytes(appCtx)
                    )
                }
                refreshEverything()
            }
            return
        }

        GenModelDownloadManager.saveCustomModel(appCtx, spec)
        refreshEverything()
        _uiState.update { it.copy(customInspection = null, customSourceInput = "") }
        startDownload(spec)
    }

    fun clearCustomInspection() {
        _uiState.update { it.copy(customInspection = null, customError = null) }
    }
}
