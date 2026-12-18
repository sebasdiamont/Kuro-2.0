package com.example.ui.gen

import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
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
import com.example.data.gen.LocalDiffusionEngine
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap
import kotlin.random.Random

enum class GenSectionTab(val labelEs: String) {
    CREATE("Crear"),
    MODELS("Modelos y equipo"),
    HISTORY("Historial")
}

data class GenUiState(
    val activeSection: GenSectionTab = GenSectionTab.CREATE,
    val device: GenDeviceCapabilities? = null,
    val models: List<GenModelSpec> = GenModelCatalog.curatedModels,
    val ratingsByModelId: Map<String, GenModelDeviceRating> = emptyMap(),
    val selectedModelId: String = "tiny_sd_fp16",
    val positivePrompt: String = "",
    val negativePrompt: String = "blurry, low quality, deformed, watermark, text",
    val selectedStyleId: String = "none",
    val selectedResolutionId: String = "384_sq",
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
    val generationError: String? = null,
    val statusBannerMessage: String? = null,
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

    init {
        refreshEverything()
    }

    fun refreshEverything() {
        viewModelScope.launch {
            GenModelDownloadManager.cleanupOrphanTempDirs(appCtx)
            val device = GenDeviceProfiler.inspectDevice(appCtx)
            val custom = GenModelDownloadManager.loadCustomModels(appCtx)
            val combined = GenModelCatalog.curatedModels + custom
            GenModelDownloadManager.refreshStates(appCtx, combined)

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

        _uiState.update {
            it.copy(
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
                    generationError = "El modelo ${model.name} aún no está descargado. Descárgalo desde la pestaña «Modelos y equipo» para usarlo sin conexión."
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
                    usedReferenceImage = output.usedReferenceImage
                )
                output.bitmap.recycle()
                _uiState.update { s ->
                    s.copy(
                        isGenerating = false,
                        generationProgress = null,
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

    fun cancelGeneration() {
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
                useRandomSeed = useAsReference, // new seed when reusing image as reference, exact seed when regenerating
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
                putExtra(Intent.EXTRA_TEXT, "${record.positivePrompt} · ${record.modelName} · Seed ${record.seed}")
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
        GeneratedImageStore.deleteRecord(appCtx, record.id)
        _uiState.update { s ->
            s.copy(
                history = GeneratedImageStore.loadHistory(appCtx),
                lastGeneratedRecord = if (s.lastGeneratedRecord?.id == record.id) null else s.lastGeneratedRecord,
                statusBannerMessage = "Imagen eliminada del historial."
            )
        }
    }

    // Custom Model Inspection & Import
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
