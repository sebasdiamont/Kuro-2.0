package com.example.data.ai

import android.content.Context
import com.example.data.system.AdaptiveResourceManager
import com.example.data.web.EnhancementPreset
import com.example.data.web.FileQualityScanReport
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

enum class AiOutputScale(
    val factor: Int,
    val labelEs: String,
    val detailEs: String
) {
    RESTORE_1X(
        factor = 1,
        labelEs = "1× Restaurar",
        detailEs = "Restauración neural 1× sin reescalar (elimina ruido, desenfoque o compresión JPEG)"
    ),
    X2_FROM_4X(
        factor = 2,
        labelEs = "2× IA",
        detailEs = "Ampliación neural 2× (nativa o supermuestreo desde 4× para máxima nitidez)"
    ),
    X3_NATIVE(
        factor = 3,
        labelEs = "3× IA",
        detailEs = "Superresolución neural nativa 3×"
    ),
    X4_NATIVE(
        factor = 4,
        labelEs = "4× IA",
        detailEs = "Superresolución neural nativa 4× (máxima ampliación)"
    );

    companion object {
        fun supportedFor(spec: LocalAiModelSpec): List<AiOutputScale> = when (spec.nativeScaleFactor) {
            1 -> listOf(RESTORE_1X)
            2 -> listOf(X2_FROM_4X)
            3 -> listOf(X3_NATIVE)
            else -> listOf(X2_FROM_4X, X4_NATIVE)
        }
    }
}

enum class AiTileQualityMode(
    val tileSize: Int,
    val overlap: Int,
    val labelEs: String,
    val detailEs: String
) {
    CONSERVATIVE(
        tileSize = 128,
        overlap = 12,
        labelEs = "Bajo consumo",
        detailEs = "Bloques compactos (0.75× del límite de RAM) para priorizar estabilidad"
    ),
    BALANCED(
        tileSize = 192,
        overlap = 16,
        labelEs = "Equilibrado (Rápido)",
        detailEs = "Adapta el tamaño de bloque automáticamente a la RAM permitida"
    ),
    HIGH(
        tileSize = 256,
        overlap = 16,
        labelEs = "Bloques grandes",
        detailEs = "Máximo tamaño de bloque permitido por tu RAM (mínimas pasadas ONNX)"
    )
}

enum class AiModelSpecialty(val labelEs: String) {
    MANGA("Manga"),
    ANIME("Anime / Ilustración"),
    PHOTO("Fotografía"),
    FACES("Rostros"),
    RESTORATION("Restauración"),
    SHARPEN("Nitidez"),
    DENOISE("Sin ruido"),
    DEBLUR("Desenfoque"),
    DEJPEG("Sin JPEG"),
    SUPERRES("Superresolución")
}

enum class AiSpeedTier(val rank: Int, val labelEs: String) {
    MUY_RAPIDO(0, "Muy rápido"),
    RAPIDO(1, "Rápido"),
    EQUILIBRADO(2, "Equilibrado"),
    PESADO(3, "Pesado")
}

data class LocalAiModelSpec(
    val id: String,
    val displayName: String,
    val family: String,
    val author: String,
    val shortBadge: String,
    val architecture: String,
    val formatLabel: String,
    val recommendedFor: String,
    val specialties: Set<AiModelSpecialty>,
    val downloadUrl: String,
    val repoUrl: String,
    val updatedDate: String,
    val fileName: String,
    val expectedBytes: Long,
    val sha256: String,
    val opsetVersion: Int,
    val nativeScaleFactor: Int,
    val padMultiple: Int = 1,
    val minRecommendedRamMb: Int,
    val estimatedRamMb: Int,
    val qualityScore: Int,
    val speedTier: AiSpeedTier,
    val licenseName: String,
    val licenseRestrictionsEs: String,
    val safetyFilterNoteEs: String,
    val isLocalExecution: Boolean = true,
    val isCompatible: Boolean = true,
    val incompatibilityReason: String = "",
    val sampleNoteEs: String = "Sin pre-render estático del repositorio; usa «Mejorar imagen» para comparar Antes/Después real sobre tu página.",
    val description: String
) {
    val approximateSizeMb: String
        get() = String.format(java.util.Locale.US, "%.1f MB", expectedBytes / (1024.0 * 1024.0))

    val supportedScales: List<AiOutputScale>
        get() = AiOutputScale.supportedFor(this)
}

enum class LocalAiModelInstallStatus {
    NOT_DOWNLOADED,
    DOWNLOADING,
    READY,
    ERROR
}

data class LocalAiModelState(
    val spec: LocalAiModelSpec,
    val status: LocalAiModelInstallStatus,
    val downloadedBytes: Long = 0L,
    val totalBytes: Long = spec.expectedBytes,
    val sha256Verified: Boolean = false,
    val activeProvider: String = "",
    val errorMessage: String? = null
)

object AiModelCatalog {

    private const val REPO_HUGGINGWORLD = "https://huggingface.co/huggingworld/onnx-image-models"
    private const val REPO_DEEPGHS_IMGUTILS = "https://huggingface.co/deepghs/imgutils-models"
    private const val REPO_DEEPGHS_RESTORE = "https://huggingface.co/deepghs/image_restoration"
    private const val REPO_TIDUS = "https://huggingface.co/tidus2102/Real-ESRGAN"
    private const val REPO_ULTRASHARP_V2 = "https://huggingface.co/Kim2091/UltraSharpV2"
    private const val REPO_FACEFUSION = "https://huggingface.co/facefusion/models-3.0.0"

    val MODELS: List<LocalAiModelSpec> = listOf(
        // --- 4 Original Preserved Default & Core Anime/Manga/Webtoon Models ---
        LocalAiModelSpec(
            id = "realesr_animevideo_v3_x4",
            displayName = "RealESR AnimeVideo v3 (4×)",
            family = "Real-ESRGAN",
            author = "xinntao / tidus2102",
            shortBadge = "Ligero · Rápido",
            architecture = "SRVGGNetCompact · ONNX float32 (Opset 16)",
            formatLabel = "ONNX Float32",
            recommendedFor = "Manga, lineart y páginas escaneadas",
            specialties = setOf(AiModelSpecialty.MANGA, AiModelSpecialty.ANIME, AiModelSpecialty.SUPERRES, AiModelSpecialty.DEJPEG),
            downloadUrl = "https://huggingface.co/tidus2102/Real-ESRGAN/resolve/main/RealESR-AnimeVideo-v3_x4.onnx",
            repoUrl = REPO_TIDUS,
            updatedDate = "2024-03-14",
            fileName = "RealESR-AnimeVideo-v3_x4.onnx",
            expectedBytes = 2_495_473L,
            sha256 = "00ece3ac21c43ee31459216b5174b2cea0c5325044c5142aeb840f4890e175ff",
            opsetVersion = 16,
            nativeScaleFactor = 4,
            padMultiple = 1,
            minRecommendedRamMb = 2048,
            estimatedRamMb = 512,
            qualityScore = 4,
            speedTier = AiSpeedTier.MUY_RAPIDO,
            licenseName = "BSD-3-Clause",
            licenseRestrictionsEs = "Permitido uso personal y comercial conservando aviso BSD-3-Clause.",
            safetyFilterNoteEs = "Sin filtros de censura integrados; modelo determinista de superresolución ejecutado 100% en tu dispositivo.",
            description = "Red neuronal compacta de superresolución local (~2.4 MB). Limpia ruido JPEG, reconstruye trazos de tinta y duplica o cuadruplica resolución con bajo consumo de RAM."
        ),
        LocalAiModelSpec(
            id = "upscayl_lite_4x",
            displayName = "Upscayl Lite 4× (Art & Webtoon)",
            family = "Real-ESRGAN",
            author = "Upscayl / huggingworld",
            shortBadge = "Color y Fotos",
            architecture = "Compact ESRGAN · ONNX float32 (Opset 17)",
            formatLabel = "ONNX Float32",
            recommendedFor = "Webtoons a color, portadas y fotografías",
            specialties = setOf(AiModelSpecialty.ANIME, AiModelSpecialty.PHOTO, AiModelSpecialty.SUPERRES),
            downloadUrl = "https://huggingface.co/huggingworld/onnx-image-models/resolve/main/upscayl-lite-4x.onnx",
            repoUrl = REPO_HUGGINGWORLD,
            updatedDate = "2026-04-23",
            fileName = "upscayl-lite-4x.onnx",
            expectedBytes = 4_868_758L,
            sha256 = "b5c3a495c002ed4828d96fbe2f31ab7542d3738298a2f2aac6dd181d514cd30f",
            opsetVersion = 17,
            nativeScaleFactor = 4,
            padMultiple = 1,
            minRecommendedRamMb = 3072,
            estimatedRamMb = 640,
            qualityScore = 4,
            speedTier = AiSpeedTier.RAPIDO,
            licenseName = "MIT (repo ONNX) / AGPL-3.0 (proyecto Upscayl)",
            licenseRestrictionsEs = "Verifica cumplimiento AGPL-3.0 si redistribuyes derivados de Upscayl.",
            safetyFilterNoteEs = "Sin filtros de contenido ni conexión externa; procesado pixel a pixel localmente.",
            description = "Modelo neuronal ligero (~4.6 MB) entrenado para ilustración digital a color, webtoons y fotografía con reconstrucción equilibrada de texturas."
        ),
        LocalAiModelSpec(
            id = "realesrgan_anime_4b",
            displayName = "RealESRGAN Anime 4B (4×)",
            family = "Real-ESRGAN",
            author = "xinntao / deepghs",
            shortBadge = "Equilibrado",
            architecture = "RRDBNet 4-Block · ONNX float32 (Opset 13)",
            formatLabel = "ONNX Float32",
            recommendedFor = "Manga B/N e ilustración de alto detalle",
            specialties = setOf(AiModelSpecialty.MANGA, AiModelSpecialty.ANIME, AiModelSpecialty.SUPERRES, AiModelSpecialty.SHARPEN),
            downloadUrl = "https://huggingface.co/deepghs/imgutils-models/resolve/main/real_esrgan/RealESRGAN_x4plus_anime_4B32F.onnx",
            repoUrl = REPO_DEEPGHS_IMGUTILS,
            updatedDate = "2024-09-12",
            fileName = "RealESRGAN_x4plus_anime_4B32F.onnx",
            expectedBytes = 5_156_099L,
            sha256 = "2208c7ae8db793330abf1248fbce15585ad317e921c456265572836b92926c9a",
            opsetVersion = 13,
            nativeScaleFactor = 4,
            padMultiple = 1,
            minRecommendedRamMb = 3072,
            estimatedRamMb = 768,
            qualityScore = 4,
            speedTier = AiSpeedTier.RAPIDO,
            licenseName = "BSD-3-Clause",
            licenseRestrictionsEs = "Uso libre y comercial bajo condiciones BSD-3-Clause.",
            safetyFilterNoteEs = "Sin bloqueos de seguridad ni envío a red; inferencia directa sobre RGB.",
            description = "Red residual RRDB de 4 bloques (~4.9 MB) orientada a recuperación de tramas, bordes finos y eliminación de artefactos de compresión."
        ),
        LocalAiModelSpec(
            id = "realesrgan_anime_6b",
            displayName = "RealESRGAN x4plus Anime 6B",
            family = "Real-ESRGAN",
            author = "xinntao / deepghs",
            shortBadge = "Máximo detalle",
            architecture = "RRDBNet 6-Block · ONNX float32 (Opset 13)",
            formatLabel = "ONNX Float32",
            recommendedFor = "Reconstrucción profunda (gama media/alta)",
            specialties = setOf(AiModelSpecialty.MANGA, AiModelSpecialty.ANIME, AiModelSpecialty.SUPERRES),
            downloadUrl = "https://huggingface.co/deepghs/imgutils-models/resolve/main/real_esrgan/RealESRGAN_x4plus_anime_6B.onnx",
            repoUrl = REPO_DEEPGHS_IMGUTILS,
            updatedDate = "2024-09-12",
            fileName = "RealESRGAN_x4plus_anime_6B.onnx",
            expectedBytes = 17_906_556L,
            sha256 = "2648cab4c4343541c1aa291c6754e9e8edbe7a813fffc2a677423dd12cb6b7f7",
            opsetVersion = 13,
            nativeScaleFactor = 4,
            padMultiple = 1,
            minRecommendedRamMb = 4096,
            estimatedRamMb = 1024,
            qualityScore = 5,
            speedTier = AiSpeedTier.EQUILIBRADO,
            licenseName = "BSD-3-Clause",
            licenseRestrictionsEs = "Permitido uso personal y comercial bajo BSD-3-Clause.",
            safetyFilterNoteEs = "Ejecución local sin censura artificial ni telemetría.",
            description = "Arquitectura RRDB completa de 6 bloques (~17.1 MB) para máxima fidelidad en manga y arte lineal. Requiere mayor tiempo de cómputo por bloque."
        ),

        // --- SPAN Family (Ultra-Fast Mobile-Friendly Super-Resolution & 1x Restoration) ---
        LocalAiModelSpec(
            id = "span_2x_ch48",
            displayName = "SPAN x2 CH48 (2×)",
            family = "SPAN",
            author = "hongyuanyu / huggingworld",
            shortBadge = "2× Ultra rápido",
            architecture = "SPAN 48ch · ONNX float32 (Opset 17)",
            formatLabel = "ONNX Float32",
            recommendedFor = "Ampliación 2× veloz para manga, webtoon y fotos",
            specialties = setOf(AiModelSpecialty.PHOTO, AiModelSpecialty.ANIME, AiModelSpecialty.MANGA, AiModelSpecialty.SUPERRES),
            downloadUrl = "https://huggingface.co/huggingworld/onnx-image-models/resolve/main/2x-spanx2-ch48.onnx",
            repoUrl = REPO_HUGGINGWORLD,
            updatedDate = "2026-04-23",
            fileName = "2x-spanx2-ch48.onnx",
            expectedBytes = 1_659_067L,
            sha256 = "7856a5386629b8e46cbf8a75b3446ed1ba20338c91d92d2ec961b0414b8d2d3a",
            opsetVersion = 17,
            nativeScaleFactor = 2,
            padMultiple = 1,
            minRecommendedRamMb = 2048,
            estimatedRamMb = 448,
            qualityScore = 4,
            speedTier = AiSpeedTier.MUY_RAPIDO,
            licenseName = "MIT",
            licenseRestrictionsEs = "Licencia permisiva MIT sin restricciones de uso.",
            safetyFilterNoteEs = "Modelo convolucional local puro; sin filtros de moderación.",
            description = "Red de atención rápida sin parámetros pesados (~1.6 MB). Ideal para escalado 2× en segundos con mínimo consumo de batería y memoria."
        ),
        LocalAiModelSpec(
            id = "span_clearreality_4x",
            displayName = "4× ClearReality V1 (SPAN)",
            family = "SPAN",
            author = "Kim2091 / huggingworld",
            shortBadge = "4× Fotos realistas",
            architecture = "SPAN · ONNX float32 (Opset 17)",
            formatLabel = "ONNX Float32",
            recommendedFor = "Fotografía nítida, personas y capturas reales",
            specialties = setOf(AiModelSpecialty.PHOTO, AiModelSpecialty.FACES, AiModelSpecialty.SHARPEN, AiModelSpecialty.SUPERRES),
            downloadUrl = "https://huggingface.co/huggingworld/onnx-image-models/resolve/main/4x-ClearRealityV1-fp32-opset17.onnx",
            repoUrl = REPO_HUGGINGWORLD,
            updatedDate = "2026-04-23",
            fileName = "4x-ClearRealityV1-fp32-opset17.onnx",
            expectedBytes = 1_718_947L,
            sha256 = "bbce9d5a653281cfae07788d620bd4ec45712709bdf6349a06a893159efd97ce",
            opsetVersion = 17,
            nativeScaleFactor = 4,
            padMultiple = 1,
            minRecommendedRamMb = 2048,
            estimatedRamMb = 512,
            qualityScore = 4,
            speedTier = AiSpeedTier.MUY_RAPIDO,
            licenseName = "MIT (repo ONNX)",
            licenseRestrictionsEs = "Consulta el aviso de Kim2091 antes de uso comercial masivo.",
            safetyFilterNoteEs = "Sin filtros de moderación; procesado 100% local en el dispositivo.",
            description = "Modelo SPAN de ~1.6 MB afinado para fotografía natural, retratos y escenas reales evitando aspecto plástico y con gran velocidad."
        ),
        LocalAiModelSpec(
            id = "span_purephoto_4x",
            displayName = "4× PurePhoto (SPAN)",
            family = "SPAN",
            author = "OpenModelDB / huggingworld",
            shortBadge = "4× Foto natural",
            architecture = "SPAN · ONNX float32 (Opset 17)",
            formatLabel = "ONNX Float32",
            recommendedFor = "Fotografías sin compresión artificial ni halos",
            specialties = setOf(AiModelSpecialty.PHOTO, AiModelSpecialty.RESTORATION, AiModelSpecialty.SUPERRES),
            downloadUrl = "https://huggingface.co/huggingworld/onnx-image-models/resolve/main/4xPurePhoto-Span.onnx",
            repoUrl = REPO_HUGGINGWORLD,
            updatedDate = "2026-04-23",
            fileName = "4xPurePhoto-Span.onnx",
            expectedBytes = 1_721_421L,
            sha256 = "9fb885d13aa928ac4d28b6b9bd25d0ffafb3c149c52d64889c49222553b6ccb1",
            opsetVersion = 17,
            nativeScaleFactor = 4,
            padMultiple = 1,
            minRecommendedRamMb = 2048,
            estimatedRamMb = 512,
            qualityScore = 4,
            speedTier = AiSpeedTier.MUY_RAPIDO,
            licenseName = "MIT",
            licenseRestrictionsEs = "Uso libre bajo licencia MIT del paquete ONNX.",
            safetyFilterNoteEs = "Modelo matemático sin moderación ni acceso a internet durante inferencia.",
            description = "Variante SPAN (~1.6 MB) entrenada exclusivamente sobre fotografía limpia para conservar textura orgánica de piel, tela y paisajes."
        ),
        LocalAiModelSpec(
            id = "span_kendata_4x",
            displayName = "4× SPAN Kendata",
            family = "SPAN",
            author = "OpenModelDB / huggingworld",
            shortBadge = "4× Versátil",
            architecture = "SPAN · ONNX float32 (Opset 17)",
            formatLabel = "ONNX Float32",
            recommendedFor = "Uso general rápido (cómic color, portadas y foto)",
            specialties = setOf(AiModelSpecialty.PHOTO, AiModelSpecialty.ANIME, AiModelSpecialty.SUPERRES, AiModelSpecialty.DENOISE),
            downloadUrl = "https://huggingface.co/huggingworld/onnx-image-models/resolve/main/4xSPANkendata_fp32.onnx",
            repoUrl = REPO_HUGGINGWORLD,
            updatedDate = "2026-04-23",
            fileName = "4xSPANkendata_fp32.onnx",
            expectedBytes = 1_718_947L,
            sha256 = "7478c40953a5902efd785ef1fe8e07a8bb7e7ee9b1977273550813ceefae6348",
            opsetVersion = 17,
            nativeScaleFactor = 4,
            padMultiple = 1,
            minRecommendedRamMb = 2048,
            estimatedRamMb = 512,
            qualityScore = 4,
            speedTier = AiSpeedTier.MUY_RAPIDO,
            licenseName = "MIT",
            licenseRestrictionsEs = "Licencia MIT; redistribución y uso permitido conservando crédito.",
            safetyFilterNoteEs = "Procesamiento local estricto sin filtros de seguridad externos.",
            description = "Modelo SPAN liviano (~1.6 MB) con buen balance entre reducción de ruido ligero y definición de detalle."
        ),
        LocalAiModelSpec(
            id = "span_superscale_1x",
            displayName = "1× SuperScale (SPAN)",
            family = "SPAN",
            author = "OpenModelDB / huggingworld",
            shortBadge = "1× Limpieza rápida",
            architecture = "SPAN 1× · ONNX float32 (Opset 17)",
            formatLabel = "ONNX Float32",
            recommendedFor = "Limpiar artefactos manteniendo resolución original 1×",
            specialties = setOf(AiModelSpecialty.RESTORATION, AiModelSpecialty.SHARPEN, AiModelSpecialty.DEJPEG, AiModelSpecialty.PHOTO, AiModelSpecialty.MANGA),
            downloadUrl = "https://huggingface.co/huggingworld/onnx-image-models/resolve/main/1x-SuperScale_SPAN.onnx",
            repoUrl = REPO_HUGGINGWORLD,
            updatedDate = "2026-04-23",
            fileName = "1x-SuperScale_SPAN.onnx",
            expectedBytes = 1_643_127L,
            sha256 = "8aa72ec6913e7255f96cecc37eec05d078be82a63ced271c0fa532108f1d4a2d",
            opsetVersion = 17,
            nativeScaleFactor = 1,
            padMultiple = 1,
            minRecommendedRamMb = 2048,
            estimatedRamMb = 448,
            qualityScore = 4,
            speedTier = AiSpeedTier.MUY_RAPIDO,
            licenseName = "MIT",
            licenseRestrictionsEs = "Licencia MIT sin restricciones comerciales.",
            safetyFilterNoteEs = "Ejecución local sin filtros censores; conserva el tamaño original en píxeles.",
            description = "Restaurador 1× ultrarrápido (~1.6 MB). No agranda la imagen: mejora microcontraste, limpia compresión web y recupera nitidez en páginas ya grandes."
        ),

        // --- Real-ESRGAN / Compact / Upscayl Family ---
        LocalAiModelSpec(
            id = "nomos_uni_compact_2x",
            displayName = "2× NomosUni Compact OTF",
            family = "Real-ESRGAN",
            author = "helaman / huggingworld",
            shortBadge = "2× Degradaciones",
            architecture = "SRVGGNetCompact · ONNX float32 (Opset 17)",
            formatLabel = "ONNX Float32",
            recommendedFor = "Escaneos degradados, fotos con ruido y compresión",
            specialties = setOf(AiModelSpecialty.PHOTO, AiModelSpecialty.RESTORATION, AiModelSpecialty.DENOISE, AiModelSpecialty.DEJPEG, AiModelSpecialty.SUPERRES),
            downloadUrl = "https://huggingface.co/huggingworld/onnx-image-models/resolve/main/2xNomosUni_compact_otf_medium.onnx",
            repoUrl = REPO_HUGGINGWORLD,
            updatedDate = "2026-04-23",
            fileName = "2xNomosUni_compact_otf_medium.onnx",
            expectedBytes = 2_411_189L,
            sha256 = "75c3f46fb2efd5866d35a39ccd15ffed3277c5afe6da16e6351276a8a087b5e7",
            opsetVersion = 17,
            nativeScaleFactor = 2,
            padMultiple = 1,
            minRecommendedRamMb = 2048,
            estimatedRamMb = 512,
            qualityScore = 4,
            speedTier = AiSpeedTier.MUY_RAPIDO,
            licenseName = "CC-BY-4.0 / MIT repo",
            licenseRestrictionsEs = "Requiere atribución (CC-BY-4.0) en redistribuciones públicas.",
            safetyFilterNoteEs = "Inferencia 100% en el dispositivo sin moderación de contenido.",
            description = "Compacto (~2.3 MB) entrenado con degradaciones reales (desenfoque, ruido y JPEG) para duplicar resolución limpiando imperfecciones."
        ),
        LocalAiModelSpec(
            id = "realesr_general_x4v3",
            displayName = "Real-ESR General x4v3",
            family = "Real-ESRGAN",
            author = "xinntao / huggingworld",
            shortBadge = "4× Todo terreno",
            architecture = "SRVGGNetCompact · ONNX float32 (Opset 17)",
            formatLabel = "ONNX Float32",
            recommendedFor = "Fotos generales, capturas y gráficas rápidas",
            specialties = setOf(AiModelSpecialty.PHOTO, AiModelSpecialty.SUPERRES, AiModelSpecialty.SHARPEN),
            downloadUrl = "https://huggingface.co/huggingworld/onnx-image-models/resolve/main/realesr-general-x4v3.onnx",
            repoUrl = REPO_HUGGINGWORLD,
            updatedDate = "2026-04-23",
            fileName = "realesr-general-x4v3.onnx",
            expectedBytes = 4_868_759L,
            sha256 = "e8db65652ed421c2f8c92645d8f6fc6b07fd2868a916fdaa1a99c8d28091f097",
            opsetVersion = 17,
            nativeScaleFactor = 4,
            padMultiple = 1,
            minRecommendedRamMb = 3072,
            estimatedRamMb = 640,
            qualityScore = 4,
            speedTier = AiSpeedTier.RAPIDO,
            licenseName = "BSD-3-Clause",
            licenseRestrictionsEs = "Uso personal y comercial permitido conservando licencia BSD-3-Clause.",
            safetyFilterNoteEs = "Sin filtros censores ni llamadas a servidores.",
            description = "Modelo oficial compacto de Real-ESRGAN (~4.6 MB) optimizado para imágenes reales y uso general rápido en hardware móvil."
        ),
        LocalAiModelSpec(
            id = "realesr_general_wdn_x4v3",
            displayName = "Real-ESR General WDN x4v3 (Denoise)",
            family = "Real-ESRGAN",
            author = "xinntao / huggingworld",
            shortBadge = "4× Reduce ruido",
            architecture = "SRVGGNetCompact Denoise · ONNX float32 (Opset 17)",
            formatLabel = "ONNX Float32",
            recommendedFor = "Fotos nocturnas con grano o escaneos con mucho ruido",
            specialties = setOf(AiModelSpecialty.PHOTO, AiModelSpecialty.DENOISE, AiModelSpecialty.RESTORATION, AiModelSpecialty.SUPERRES),
            downloadUrl = "https://huggingface.co/huggingworld/onnx-image-models/resolve/main/realesr-general-wdn-x4v3.onnx",
            repoUrl = REPO_HUGGINGWORLD,
            updatedDate = "2026-04-23",
            fileName = "realesr-general-wdn-x4v3.onnx",
            expectedBytes = 4_868_759L,
            sha256 = "5073c57599850fe59320473ab5e07a91ac7de3af916ef44d5eef2218c7d0b33a",
            opsetVersion = 17,
            nativeScaleFactor = 4,
            padMultiple = 1,
            minRecommendedRamMb = 3072,
            estimatedRamMb = 640,
            qualityScore = 4,
            speedTier = AiSpeedTier.RAPIDO,
            licenseName = "BSD-3-Clause",
            licenseRestrictionsEs = "Libre bajo licencia BSD-3-Clause.",
            safetyFilterNoteEs = "Procesamiento local puro sin filtros externos.",
            description = "Variante con supresión intensa de ruido (~4.6 MB) pensada para fotografía con ISO alto o escaneos granulados."
        ),
        LocalAiModelSpec(
            id = "upscayl_digital_art_4x",
            displayName = "Upscayl Digital Art 4×",
            family = "Real-ESRGAN",
            author = "Upscayl / huggingworld",
            shortBadge = "4× Arte digital",
            architecture = "RRDBNet 6-Block · ONNX float32 (Opset 17)",
            formatLabel = "ONNX Float32",
            recommendedFor = "Ilustración digital, portadas color y webtoon HD",
            specialties = setOf(AiModelSpecialty.ANIME, AiModelSpecialty.MANGA, AiModelSpecialty.SUPERRES),
            downloadUrl = "https://huggingface.co/huggingworld/onnx-image-models/resolve/main/upscayl-digital-art-4x.onnx",
            repoUrl = REPO_HUGGINGWORLD,
            updatedDate = "2026-04-23",
            fileName = "upscayl-digital-art-4x.onnx",
            expectedBytes = 17_970_916L,
            sha256 = "fbd5eb7b091326ba4b29f217ef1f064a5598bd2b264617d77d5647a9445702d7",
            opsetVersion = 17,
            nativeScaleFactor = 4,
            padMultiple = 1,
            minRecommendedRamMb = 4096,
            estimatedRamMb = 1024,
            qualityScore = 5,
            speedTier = AiSpeedTier.EQUILIBRADO,
            licenseName = "MIT (repo ONNX) / AGPL-3.0 (Upscayl)",
            licenseRestrictionsEs = "Aplica AGPL-3.0 si integras código Upscayl; pesos ONNX publicados bajo repo MIT.",
            safetyFilterNoteEs = "Inferencia local en dispositivo sin filtros de censura.",
            description = "Modelo de arte digital de 17.1 MB especializado en degradados suaves, pinceladas limpias e ilustraciones a color sin ruido."
        ),
        LocalAiModelSpec(
            id = "realesrgan_x2plus",
            displayName = "Real-ESRGAN x2plus",
            family = "Real-ESRGAN",
            author = "xinntao / huggingworld",
            shortBadge = "2× Clásico RRDB",
            architecture = "RRDBNet 23-Block · ONNX float32 (Opset 17)",
            formatLabel = "ONNX Float32",
            recommendedFor = "Fotografía compleja que requiere 2× de alta fidelidad",
            specialties = setOf(AiModelSpecialty.PHOTO, AiModelSpecialty.SUPERRES, AiModelSpecialty.RESTORATION),
            downloadUrl = "https://huggingface.co/huggingworld/onnx-image-models/resolve/main/2x-realesrgan-x2plus.onnx",
            repoUrl = REPO_HUGGINGWORLD,
            updatedDate = "2026-04-23",
            fileName = "2x-realesrgan-x2plus.onnx",
            expectedBytes = 67_191_666L,
            sha256 = "c4c0b7430ebb554f3939a720f9e8445fdeca3d15edb69979c7ace39b997f3483",
            opsetVersion = 17,
            nativeScaleFactor = 2,
            padMultiple = 1,
            minRecommendedRamMb = 6144,
            estimatedRamMb = 1536,
            qualityScore = 5,
            speedTier = AiSpeedTier.PESADO,
            licenseName = "BSD-3-Clause",
            licenseRestrictionsEs = "Permitido uso personal y comercial bajo BSD-3-Clause.",
            safetyFilterNoteEs = "Sin moderación de imágenes; procesamiento local intensivo en CPU.",
            description = "Arquitectura RRDB completa de 23 bloques (~64.1 MB) entrenada nativamente a 2× para fotografía de alta complejidad."
        ),
        LocalAiModelSpec(
            id = "realesrgan_x4plus",
            displayName = "Real-ESRGAN x4plus",
            family = "Real-ESRGAN",
            author = "xinntao / huggingworld",
            shortBadge = "4× Referencia foto",
            architecture = "RRDBNet 23-Block · ONNX float32 (Opset 17)",
            formatLabel = "ONNX Float32",
            recommendedFor = "Fotografía general de referencia (gama alta)",
            specialties = setOf(AiModelSpecialty.PHOTO, AiModelSpecialty.SUPERRES, AiModelSpecialty.DENOISE),
            downloadUrl = "https://huggingface.co/huggingworld/onnx-image-models/resolve/main/RealESRGAN_x4plus.onnx",
            repoUrl = REPO_HUGGINGWORLD,
            updatedDate = "2026-04-23",
            fileName = "RealESRGAN_x4plus.onnx",
            expectedBytes = 67_167_471L,
            sha256 = "cd0ec097469c94c903e6f74d4f43f545683250ec0a54bc0c2ab1ff4c6364d8da",
            opsetVersion = 17,
            nativeScaleFactor = 4,
            padMultiple = 1,
            minRecommendedRamMb = 6144,
            estimatedRamMb = 1536,
            qualityScore = 5,
            speedTier = AiSpeedTier.PESADO,
            licenseName = "BSD-3-Clause",
            licenseRestrictionsEs = "Uso libre y comercial bajo BSD-3-Clause.",
            safetyFilterNoteEs = "Sin filtros de seguridad integrados; ejecutado offline.",
            description = "El estándar clásico de 23 bloques (~64.1 MB) para restauración y ampliación fotográfica 4× con eliminación robusta de compresión."
        ),
        LocalAiModelSpec(
            id = "upscayl_ultrasharp_4x",
            displayName = "4× UltraSharp (Upscayl / ESRGAN)",
            family = "Real-ESRGAN",
            author = "Kim2091 / huggingworld",
            shortBadge = "4× Alta nitidez",
            architecture = "RRDBNet 23-Block · ONNX float32 (Opset 17)",
            formatLabel = "ONNX Float32",
            recommendedFor = "Fotografía, texturas finas, arquitectura e ilustración",
            specialties = setOf(AiModelSpecialty.PHOTO, AiModelSpecialty.SHARPEN, AiModelSpecialty.SUPERRES),
            downloadUrl = "https://huggingface.co/huggingworld/onnx-image-models/resolve/main/upscayl-ultrasharp-4x.onnx",
            repoUrl = REPO_HUGGINGWORLD,
            updatedDate = "2026-04-23",
            fileName = "upscayl-ultrasharp-4x.onnx",
            expectedBytes = 67_167_470L,
            sha256 = "ce644ea0c08e8b37c81ade5bbf1034f47ca5173c8171682a226d085409a319a1",
            opsetVersion = 17,
            nativeScaleFactor = 4,
            padMultiple = 1,
            minRecommendedRamMb = 6144,
            estimatedRamMb = 1536,
            qualityScore = 5,
            speedTier = AiSpeedTier.PESADO,
            licenseName = "MIT (repo ONNX) / CC-BY-NC-SA (modelo original)",
            licenseRestrictionsEs = "Uso personal recomendado; la versión original de Kim2091 es no comercial.",
            safetyFilterNoteEs = "Sin filtros externos; inferencia local sobre tu imagen.",
            description = "Uno de los modelos RRDB (~64.1 MB) más populares para maximizar nitidez en detalles complejos y fotografía."
        ),
        LocalAiModelSpec(
            id = "upscayl_remacri_4x",
            displayName = "4× Remacri (Foolhardy)",
            family = "Real-ESRGAN",
            author = "Foolhardy / huggingworld",
            shortBadge = "4× Textura fina",
            architecture = "RRDBNet 23-Block · ONNX float32 (Opset 17)",
            formatLabel = "ONNX Float32",
            recommendedFor = "Fotografía con follaje, piedra, telas e ilustración",
            specialties = setOf(AiModelSpecialty.PHOTO, AiModelSpecialty.SHARPEN, AiModelSpecialty.SUPERRES),
            downloadUrl = "https://huggingface.co/huggingworld/onnx-image-models/resolve/main/upscayl-remacri-4x.onnx",
            repoUrl = REPO_HUGGINGWORLD,
            updatedDate = "2026-04-23",
            fileName = "upscayl-remacri-4x.onnx",
            expectedBytes = 67_167_470L,
            sha256 = "09dd5b3426096067b212d11d69921762ff5b08b8987aa449ded3e026a259c6d9",
            opsetVersion = 17,
            nativeScaleFactor = 4,
            padMultiple = 1,
            minRecommendedRamMb = 6144,
            estimatedRamMb = 1536,
            qualityScore = 5,
            speedTier = AiSpeedTier.PESADO,
            licenseName = "MIT (repo ONNX) / CC-BY-NC-SA-4.0",
            licenseRestrictionsEs = "Restringido a uso no comercial en redistribución.",
            safetyFilterNoteEs = "Sin filtros censores ni red externa.",
            description = "Modelo clásico de comunidad (~64.1 MB) muy valorado por reconstruir microtexturas nítidas en fotografía y arte realista."
        ),
        LocalAiModelSpec(
            id = "upscayl_high_fidelity_4x",
            displayName = "4× High Fidelity",
            family = "Real-ESRGAN",
            author = "Upscayl / huggingworld",
            shortBadge = "4× Fiel al original",
            architecture = "RRDBNet 23-Block · ONNX float32 (Opset 17)",
            formatLabel = "ONNX Float32",
            recommendedFor = "Fotografía sin inventar texturas exageradas",
            specialties = setOf(AiModelSpecialty.PHOTO, AiModelSpecialty.RESTORATION, AiModelSpecialty.SUPERRES),
            downloadUrl = "https://huggingface.co/huggingworld/onnx-image-models/resolve/main/upscayl-high-fidelity-4x.onnx",
            repoUrl = REPO_HUGGINGWORLD,
            updatedDate = "2026-04-23",
            fileName = "upscayl-high-fidelity-4x.onnx",
            expectedBytes = 67_167_470L,
            sha256 = "d6a2a43a991e83449c7c858cc87080fe09a18d19f5f1d086798a23ba3ed879dd",
            opsetVersion = 17,
            nativeScaleFactor = 4,
            padMultiple = 1,
            minRecommendedRamMb = 6144,
            estimatedRamMb = 1536,
            qualityScore = 5,
            speedTier = AiSpeedTier.PESADO,
            licenseName = "MIT (repo ONNX) / AGPL-3.0 (Upscayl)",
            licenseRestrictionsEs = "Uso personal y estudio sin coste; revisa AGPL-3.0 para productos derivados.",
            safetyFilterNoteEs = "Ejecución local sin censura artificial.",
            description = "Variante RRDB de 64.1 MB equilibrada para preservar geometría y tonos originales con mínima alucinación de ruido."
        ),
        LocalAiModelSpec(
            id = "nmkd_siax_4x",
            displayName = "4× NMKD Siax 200k",
            family = "Real-ESRGAN",
            author = "nmkd / huggingworld",
            shortBadge = "4× Mixto Foto/Arte",
            architecture = "RRDBNet 23-Block · ONNX float32 (Opset 17)",
            formatLabel = "ONNX Float32",
            recommendedFor = "Fotografía antigua, cómics occidentales e ilustración",
            specialties = setOf(AiModelSpecialty.PHOTO, AiModelSpecialty.ANIME, AiModelSpecialty.RESTORATION, AiModelSpecialty.SUPERRES),
            downloadUrl = "https://huggingface.co/huggingworld/onnx-image-models/resolve/main/4x_NMKD-Siax_200k.onnx",
            repoUrl = REPO_HUGGINGWORLD,
            updatedDate = "2026-04-23",
            fileName = "4x_NMKD-Siax_200k.onnx",
            expectedBytes = 67_167_471L,
            sha256 = "ef23e2889916c6d15896a2eb836c6a3f93232eabe777db5cd0b880595a8f85c1",
            opsetVersion = 17,
            nativeScaleFactor = 4,
            padMultiple = 1,
            minRecommendedRamMb = 6144,
            estimatedRamMb = 1536,
            qualityScore = 5,
            speedTier = AiSpeedTier.PESADO,
            licenseName = "WTFPL / MIT (repo ONNX)",
            licenseRestrictionsEs = "Libre de restricciones comerciales según publicación original WTFPL.",
            safetyFilterNoteEs = "Ejecución directa en dispositivo sin filtros externos.",
            description = "Modelo generalista (~64.1 MB) muy equilibrado para imágenes comprimidas, cómics pintados y fotografías."
        ),

        // --- SwinIR Family (Transformer Window Size = 8 -> padMultiple = 8) ---
        LocalAiModelSpec(
            id = "swinir_s_x2",
            displayName = "SwinIR-S Lightweight (2×)",
            family = "SwinIR",
            author = "JingyunLiang / huggingworld",
            shortBadge = "2× Transformer",
            architecture = "SwinIR-S s64w8 · ONNX float32 (Opset 17, múltiplo 8 px)",
            formatLabel = "ONNX Float32",
            recommendedFor = "Fotografía nítida con atención visual sin artefactos",
            specialties = setOf(AiModelSpecialty.PHOTO, AiModelSpecialty.SHARPEN, AiModelSpecialty.SUPERRES),
            downloadUrl = "https://huggingface.co/huggingworld/onnx-image-models/resolve/main/002_lightweightSR_DIV2K_s64w8_SwinIR-S_x2.onnx",
            repoUrl = REPO_HUGGINGWORLD,
            updatedDate = "2026-04-23",
            fileName = "002_lightweightSR_DIV2K_s64w8_SwinIR-S_x2.onnx",
            expectedBytes = 7_870_734L,
            sha256 = "33706e22f983dfe2a16d10482392a957b22e342d106adf1a7886ef161903540a",
            opsetVersion = 17,
            nativeScaleFactor = 2,
            padMultiple = 8,
            minRecommendedRamMb = 3072,
            estimatedRamMb = 896,
            qualityScore = 4,
            speedTier = AiSpeedTier.EQUILIBRADO,
            licenseName = "Apache-2.0",
            licenseRestrictionsEs = "Licencia Apache-2.0 (libre para uso personal y comercial).",
            safetyFilterNoteEs = "Transformer visual local; Kuro ajusta automáticamente el relleno de ventana (×8 px).",
            description = "Transformer ligero de reconstrucción 2× (~7.5 MB) sobre DIV2K. Excelente coherencia de líneas y bordes geométricos."
        ),
        LocalAiModelSpec(
            id = "swinir_s_x3",
            displayName = "SwinIR-S Lightweight (3×)",
            family = "SwinIR",
            author = "JingyunLiang / huggingworld",
            shortBadge = "3× Transformer",
            architecture = "SwinIR-S s64w8 · ONNX float32 (Opset 17, múltiplo 8 px)",
            formatLabel = "ONNX Float32",
            recommendedFor = "Ampliación intermedia 3× de fotografía e ilustración",
            specialties = setOf(AiModelSpecialty.PHOTO, AiModelSpecialty.ANIME, AiModelSpecialty.SUPERRES),
            downloadUrl = "https://huggingface.co/huggingworld/onnx-image-models/resolve/main/002_lightweightSR_DIV2K_s64w8_SwinIR-S_x3.onnx",
            repoUrl = REPO_HUGGINGWORLD,
            updatedDate = "2026-04-23",
            fileName = "002_lightweightSR_DIV2K_s64w8_SwinIR-S_x3.onnx",
            expectedBytes = 7_903_195L,
            sha256 = "78eb9907ad65a540afc712fe66ef61c7592fa62b0330d2b71e491d8877d01e28",
            opsetVersion = 17,
            nativeScaleFactor = 3,
            padMultiple = 8,
            minRecommendedRamMb = 3072,
            estimatedRamMb = 896,
            qualityScore = 4,
            speedTier = AiSpeedTier.EQUILIBRADO,
            licenseName = "Apache-2.0",
            licenseRestrictionsEs = "Licencia Apache-2.0 sin restricciones comerciales.",
            safetyFilterNoteEs = "Inferencia local sin filtros externos ni envío a nube.",
            description = "Modelo SwinIR nativo 3× (~7.5 MB): ofrece un punto medio ideal entre 2× y 4× para páginas medianas."
        ),
        LocalAiModelSpec(
            id = "swinir_s_x4",
            displayName = "SwinIR-S Lightweight (4×)",
            family = "SwinIR",
            author = "JingyunLiang / huggingworld",
            shortBadge = "4× Transformer",
            architecture = "SwinIR-S s64w8 · ONNX float32 (Opset 17, múltiplo 8 px)",
            formatLabel = "ONNX Float32",
            recommendedFor = "Fotografía y capturas limpias a 4×",
            specialties = setOf(AiModelSpecialty.PHOTO, AiModelSpecialty.SUPERRES, AiModelSpecialty.SHARPEN),
            downloadUrl = "https://huggingface.co/huggingworld/onnx-image-models/resolve/main/002_lightweightSR_DIV2K_s64w8_SwinIR-S_x4.onnx",
            repoUrl = REPO_HUGGINGWORLD,
            updatedDate = "2026-04-23",
            fileName = "002_lightweightSR_DIV2K_s64w8_SwinIR-S_x4.onnx",
            expectedBytes = 7_948_640L,
            sha256 = "052d17a1ba08fa625f64305c9bf7e9ea5cf738e8fcd3a4e0b8160bce1c4ee7c2",
            opsetVersion = 17,
            nativeScaleFactor = 4,
            padMultiple = 8,
            minRecommendedRamMb = 4096,
            estimatedRamMb = 1024,
            qualityScore = 4,
            speedTier = AiSpeedTier.EQUILIBRADO,
            licenseName = "Apache-2.0",
            licenseRestrictionsEs = "Licencia Apache-2.0 libre para uso personal y comercial.",
            safetyFilterNoteEs = "Ejecución 100% local sin filtros de censura.",
            description = "Versión ligera (~7.6 MB) de SwinIR para ampliación 4× con atención por ventanas de 8 px."
        ),
        LocalAiModelSpec(
            id = "swinir_m_realsr_x4",
            displayName = "SwinIR-M RealSR BSRGAN (4×)",
            family = "SwinIR",
            author = "JingyunLiang / huggingworld",
            shortBadge = "4× Restauración real",
            architecture = "SwinIR-M RealSR GAN · ONNX float32 (Opset 17, múltiplo 8 px)",
            formatLabel = "ONNX Float32",
            recommendedFor = "Fotografías reales degradadas, desenfocadas o comprimidas",
            specialties = setOf(AiModelSpecialty.PHOTO, AiModelSpecialty.RESTORATION, AiModelSpecialty.DENOISE, AiModelSpecialty.DEJPEG, AiModelSpecialty.SUPERRES),
            downloadUrl = "https://huggingface.co/huggingworld/onnx-image-models/resolve/main/003_realSR_BSRGAN_DFO_s64w8_SwinIR-M_x4_GAN.onnx",
            repoUrl = REPO_HUGGINGWORLD,
            updatedDate = "2026-04-23",
            fileName = "003_realSR_BSRGAN_DFO_s64w8_SwinIR-M_x4_GAN.onnx",
            expectedBytes = 52_681_177L,
            sha256 = "dcbf59275523bdb1684e5a46a5d429e7533a4be2947f6b02a1e65f051dffa525",
            opsetVersion = 17,
            nativeScaleFactor = 4,
            padMultiple = 8,
            minRecommendedRamMb = 6144,
            estimatedRamMb = 1792,
            qualityScore = 5,
            speedTier = AiSpeedTier.PESADO,
            licenseName = "Apache-2.0",
            licenseRestrictionsEs = "Licencia Apache-2.0 sin restricciones de uso.",
            safetyFilterNoteEs = "Sin moderación externa ni transmisión a la nube.",
            description = "Transformer SwinIR-M de 50.2 MB entrenado con degradaciones reales BSRGAN para recuperar fotos difíciles y con compresión severa."
        ),

        // --- RealPLKSR Family ---
        LocalAiModelSpec(
            id = "rplksr_superscale_1x",
            displayName = "1× SuperScale RPLKSR-S",
            family = "RealPLKSR",
            author = "neggles / huggingworld",
            shortBadge = "1× Nitidez pro",
            architecture = "RealPLKSR-S 1× · ONNX float32 (Opset 17)",
            formatLabel = "ONNX Float32",
            recommendedFor = "Restaurar detalle y nitidez 1× en fotos e ilustraciones",
            specialties = setOf(AiModelSpecialty.RESTORATION, AiModelSpecialty.SHARPEN, AiModelSpecialty.PHOTO, AiModelSpecialty.DEJPEG),
            downloadUrl = "https://huggingface.co/huggingworld/onnx-image-models/resolve/main/1x-SuperScale_RPLKSR_S.onnx",
            repoUrl = REPO_HUGGINGWORLD,
            updatedDate = "2026-04-23",
            fileName = "1x-SuperScale_RPLKSR_S.onnx",
            expectedBytes = 9_544_993L,
            sha256 = "90c43e0a3642da19e5ed84f5e621c72fa80eb62b11373996e85693a3b4c4ec85",
            opsetVersion = 17,
            nativeScaleFactor = 1,
            padMultiple = 1,
            minRecommendedRamMb = 3072,
            estimatedRamMb = 768,
            qualityScore = 5,
            speedTier = AiSpeedTier.RAPIDO,
            licenseName = "MIT",
            licenseRestrictionsEs = "Licencia permisiva MIT.",
            safetyFilterNoteEs = "Ejecución local sin censura artificial.",
            description = "Convolución de gran kernel parcial (~9.1 MB) que restaura textura fina y corrige compresión manteniendo resolución 1×."
        ),
        LocalAiModelSpec(
            id = "realplksr_purephoto_4x",
            displayName = "4× PurePhoto RealPLKSR",
            family = "RealPLKSR",
            author = "OpenModelDB / huggingworld",
            shortBadge = "4× Foto alta calidad",
            architecture = "RealPLKSR · ONNX float32 (Opset 17)",
            formatLabel = "ONNX Float32",
            recommendedFor = "Fotografía realista con alto detalle y poco ruido",
            specialties = setOf(AiModelSpecialty.PHOTO, AiModelSpecialty.SUPERRES, AiModelSpecialty.SHARPEN),
            downloadUrl = "https://huggingface.co/huggingworld/onnx-image-models/resolve/main/4xPurePhoto-RealPLSKR.onnx",
            repoUrl = REPO_HUGGINGWORLD,
            updatedDate = "2026-04-23",
            fileName = "4xPurePhoto-RealPLSKR.onnx",
            expectedBytes = 29_943_222L,
            sha256 = "c03da555c9c7ff58425fb9e6f812b7c23c40e06efc31c13145fab78e44b8aad8",
            opsetVersion = 17,
            nativeScaleFactor = 4,
            padMultiple = 1,
            minRecommendedRamMb = 4096,
            estimatedRamMb = 1152,
            qualityScore = 5,
            speedTier = AiSpeedTier.EQUILIBRADO,
            licenseName = "MIT",
            licenseRestrictionsEs = "Licencia MIT libre de restricciones.",
            safetyFilterNoteEs = "Procesamiento local estricto sin telemetría ni bloqueos.",
            description = "RealPLKSR (~28.6 MB) entrenado en fotografía pura para ampliar 4× con gran fidelidad de texturas y menor coste que HAT/DAT."
        ),
        LocalAiModelSpec(
            id = "realplksr_nomos_webphoto_4x",
            displayName = "4× NomosWebPhoto RealPLKSR",
            family = "Real-PLKSR",
            author = "helaman / huggingworld",
            shortBadge = "4× Fotos web",
            architecture = "RealPLKSR · ONNX float32 (Opset 17)",
            formatLabel = "ONNX Float32",
            recommendedFor = "Fotos descargadas de internet (WebP/JPEG comprimido)",
            specialties = setOf(AiModelSpecialty.PHOTO, AiModelSpecialty.DEJPEG, AiModelSpecialty.RESTORATION, AiModelSpecialty.SUPERRES),
            downloadUrl = "https://huggingface.co/huggingworld/onnx-image-models/resolve/main/4xNomosWebPhoto_RealPLKSR.onnx",
            repoUrl = REPO_HUGGINGWORLD,
            updatedDate = "2026-04-23",
            fileName = "4xNomosWebPhoto_RealPLKSR.onnx",
            expectedBytes = 29_943_222L,
            sha256 = "012c34d6223af4cc65f30f3aae26b63e1eea101652471cbbaff83066651ccbe5",
            opsetVersion = 17,
            nativeScaleFactor = 4,
            padMultiple = 1,
            minRecommendedRamMb = 4096,
            estimatedRamMb = 1152,
            qualityScore = 5,
            speedTier = AiSpeedTier.EQUILIBRADO,
            licenseName = "CC-BY-4.0 / MIT repo",
            licenseRestrictionsEs = "Licencia CC-BY-4.0: conservar atribución al redistribuir.",
            safetyFilterNoteEs = "Sin filtros de moderación ni red externa.",
            description = "Especializado en fotografías reales comprimidas para web (~28.6 MB): elimina bloques JPEG/WebP y reconstruye detalle."
        ),
        LocalAiModelSpec(
            id = "ultrasharp_v2_lite_4x",
            displayName = "4× UltraSharp V2 Lite (RealPLKSR)",
            family = "RealPLKSR",
            author = "Kim2091",
            shortBadge = "4× UltraSharp V2",
            architecture = "RealPLKSR · ONNX float32 (Opset 17)",
            formatLabel = "ONNX Float32",
            recommendedFor = "Fotografía, arte y escaneos buscando nitidez moderna",
            specialties = setOf(AiModelSpecialty.PHOTO, AiModelSpecialty.SHARPEN, AiModelSpecialty.ANIME, AiModelSpecialty.SUPERRES),
            downloadUrl = "https://huggingface.co/Kim2091/UltraSharpV2/resolve/main/4x-UltraSharpV2_Lite_fp32_op17.onnx",
            repoUrl = REPO_ULTRASHARP_V2,
            updatedDate = "2025-06-05",
            fileName = "4x-UltraSharpV2_Lite_fp32_op17.onnx",
            expectedBytes = 29_911_078L,
            sha256 = "ba692ad6c7b59bdebbaa9951c9ef5295a6d69e7444f1c46824c3cafdaab067a8",
            opsetVersion = 17,
            nativeScaleFactor = 4,
            padMultiple = 1,
            minRecommendedRamMb = 4096,
            estimatedRamMb = 1152,
            qualityScore = 5,
            speedTier = AiSpeedTier.EQUILIBRADO,
            licenseName = "CC-BY-NC-SA-4.0",
            licenseRestrictionsEs = "Uso personal y no comercial bajo CC-BY-NC-SA-4.0.",
            safetyFilterNoteEs = "Modelo local oficial de Kim2091 sin filtros de censura.",
            description = "Nueva generación UltraSharp V2 en arquitectura RealPLKSR (~28.5 MB): gran equilibrio entre velocidad móvil y definición superior."
        ),

        // --- DAT / DAT2 Family (padMultiple = 8) ---
        LocalAiModelSpec(
            id = "ultrasharp_v2_4x",
            displayName = "4× UltraSharp V2 (DAT)",
            family = "DAT",
            author = "Kim2091",
            shortBadge = "4× Calidad extrema",
            architecture = "Dual Aggregation Transformer · ONNX float32 (Opset 17, múltiplo 8 px)",
            formatLabel = "ONNX Float32",
            recommendedFor = "Máxima definición en fotografía e ilustración (gama alta)",
            specialties = setOf(AiModelSpecialty.PHOTO, AiModelSpecialty.SHARPEN, AiModelSpecialty.SUPERRES),
            downloadUrl = "https://huggingface.co/Kim2091/UltraSharpV2/resolve/main/4x-UltraSharpV2_fp32_op17.onnx",
            repoUrl = REPO_ULTRASHARP_V2,
            updatedDate = "2025-06-05",
            fileName = "4x-UltraSharpV2_fp32_op17.onnx",
            expectedBytes = 51_800_517L,
            sha256 = "6c0201e3403745f39a9aa5273c50ed084cf6c4af5a71a4654c30252cf19bf0a5",
            opsetVersion = 17,
            nativeScaleFactor = 4,
            padMultiple = 8,
            minRecommendedRamMb = 6144,
            estimatedRamMb = 1792,
            qualityScore = 5,
            speedTier = AiSpeedTier.PESADO,
            licenseName = "CC-BY-NC-SA-4.0",
            licenseRestrictionsEs = "Uso personal y no comercial (CC-BY-NC-SA-4.0).",
            safetyFilterNoteEs = "Ejecución local completa sin moderación ni nube.",
            description = "Versión completa DAT de UltraSharp V2 (~49.4 MB). Calidad excepcional en detalles complejos; más lento en CPU móvil."
        ),
        LocalAiModelSpec(
            id = "dat2_nomos2_hq_4x",
            displayName = "4× Nomos2 HQ (DAT2)",
            family = "DAT",
            author = "helaman / huggingworld",
            shortBadge = "4× DAT2 HQ",
            architecture = "DAT2 · ONNX float32 (Opset 17, múltiplo 8 px)",
            formatLabel = "ONNX Float32",
            recommendedFor = "Fotografía HQ y reconstrucción fiel sin suavizado",
            specialties = setOf(AiModelSpecialty.PHOTO, AiModelSpecialty.RESTORATION, AiModelSpecialty.SUPERRES),
            downloadUrl = "https://huggingface.co/huggingworld/onnx-image-models/resolve/main/4xNomos2_hq_dat2_fp32.onnx",
            repoUrl = REPO_HUGGINGWORLD,
            updatedDate = "2026-04-23",
            fileName = "4xNomos2_hq_dat2_fp32.onnx",
            expectedBytes = 52_855_546L,
            sha256 = "f5b0b05f767ebc4b85431df6743f52995824eb3f965a8b9b97d94e5b896df5ca",
            opsetVersion = 17,
            nativeScaleFactor = 4,
            padMultiple = 8,
            minRecommendedRamMb = 6144,
            estimatedRamMb = 1792,
            qualityScore = 5,
            speedTier = AiSpeedTier.PESADO,
            licenseName = "CC-BY-4.0 / MIT repo",
            licenseRestrictionsEs = "Atribución requerida (CC-BY-4.0).",
            safetyFilterNoteEs = "Procesamiento local estricto.",
            description = "Transformer DAT2 (~50.4 MB) entrenado sobre Nomos v2 para fotografía de alta gama y texturas finas."
        ),
        LocalAiModelSpec(
            id = "dat2_x2",
            displayName = "DAT2 x2 (2× Transformer)",
            family = "DAT",
            author = "zhengchen1999 / huggingworld",
            shortBadge = "2× DAT2",
            architecture = "DAT2 · ONNX float32 (Opset 17, múltiplo 8 px)",
            formatLabel = "ONNX Float32",
            recommendedFor = "Duplicación 2× fotográfica con precisión Transformer",
            specialties = setOf(AiModelSpecialty.PHOTO, AiModelSpecialty.SHARPEN, AiModelSpecialty.SUPERRES),
            downloadUrl = "https://huggingface.co/huggingworld/onnx-image-models/resolve/main/DAT_2_x2.onnx",
            repoUrl = REPO_HUGGINGWORLD,
            updatedDate = "2026-04-23",
            fileName = "DAT_2_x2.onnx",
            expectedBytes = 57_386_350L,
            sha256 = "aaadac88a0e4f4a18353691846e6222c4f031d852715e3444f53dd4dcca58c39",
            opsetVersion = 17,
            nativeScaleFactor = 2,
            padMultiple = 8,
            minRecommendedRamMb = 6144,
            estimatedRamMb = 1792,
            qualityScore = 5,
            speedTier = AiSpeedTier.PESADO,
            licenseName = "Apache-2.0",
            licenseRestrictionsEs = "Licencia Apache-2.0 libre para uso personal y comercial.",
            safetyFilterNoteEs = "Sin filtros de seguridad integrados; ejecución local.",
            description = "Modelo oficial DAT2 nativo 2× (~54.7 MB) para máxima fidelidad geométrica en fotografía sin excesiva ganancia sintética."
        ),
        LocalAiModelSpec(
            id = "faceup_dat_4x",
            displayName = "4× FaceUpDAT (Rostros y Retratos)",
            family = "DAT",
            author = "OpenModelDB / huggingworld",
            shortBadge = "4× Rostros/Retratos",
            architecture = "DAT · ONNX float32 (Opset 17, múltiplo 8 px)",
            formatLabel = "ONNX Float32",
            recommendedFor = "Retratos, primeros planos y reconstrucción natural de rostros",
            specialties = setOf(AiModelSpecialty.FACES, AiModelSpecialty.PHOTO, AiModelSpecialty.RESTORATION, AiModelSpecialty.SUPERRES),
            downloadUrl = "https://huggingface.co/huggingworld/onnx-image-models/resolve/main/4xFaceUpDAT.onnx",
            repoUrl = REPO_HUGGINGWORLD,
            updatedDate = "2026-04-23",
            fileName = "4xFaceUpDAT.onnx",
            expectedBytes = 72_337_416L,
            sha256 = "f13ab30edcb6863d70d35dd369096e5197acac98c740fcbd3206df30fc5dbf5a",
            opsetVersion = 17,
            nativeScaleFactor = 4,
            padMultiple = 8,
            minRecommendedRamMb = 6144,
            estimatedRamMb = 2048,
            qualityScore = 5,
            speedTier = AiSpeedTier.PESADO,
            licenseName = "MIT (repo ONNX)",
            licenseRestrictionsEs = "Uso personal recomendado; respeta licencias de terceros sobre retratos.",
            safetyFilterNoteEs = "Funciona sobre la foto completa sin requerir detector facial externo ni censura.",
            description = "Modelo DAT especializado en rostros y piel natural (~69.0 MB). A diferencia de GFPGAN/CodeFormer, acepta resolución dinámica de imagen completa."
        ),

        // --- HAT Family (padMultiple = 16) ---
        LocalAiModelSpec(
            id = "hat_s_nomos8k_4x",
            displayName = "4× Nomos8kS HAT-S",
            family = "HAT",
            author = "helaman / huggingworld",
            shortBadge = "4× HAT Ligero",
            architecture = "HAT-S · ONNX float32 (Opset 17, múltiplo 16 px)",
            formatLabel = "ONNX Float32",
            recommendedFor = "Fotografía compleja aprovechando atención híbrida HAT",
            specialties = setOf(AiModelSpecialty.PHOTO, AiModelSpecialty.SUPERRES, AiModelSpecialty.SHARPEN),
            downloadUrl = "https://huggingface.co/huggingworld/onnx-image-models/resolve/main/4xNomos8kSCHAT-S.onnx",
            repoUrl = REPO_HUGGINGWORLD,
            updatedDate = "2026-04-23",
            fileName = "4xNomos8kSCHAT-S.onnx",
            expectedBytes = 59_211_624L,
            sha256 = "62cbce18bc865bb0332b3edac437c75f5f1b6baf1594d8258167431835d124b5",
            opsetVersion = 17,
            nativeScaleFactor = 4,
            padMultiple = 16,
            minRecommendedRamMb = 6144,
            estimatedRamMb = 2048,
            qualityScore = 5,
            speedTier = AiSpeedTier.PESADO,
            licenseName = "CC-BY-4.0 / Apache-2.0",
            licenseRestrictionsEs = "Requiere atribución CC-BY-4.0 en redistribución.",
            safetyFilterNoteEs = "Inferencia local en dispositivo; Kuro rellena bordes automáticamente a ×16 px.",
            description = "Hybrid Attention Transformer (~56.5 MB) más compacto que Real_HAT_GAN, diseñado para detalle fotográfico muy nítido."
        ),
        LocalAiModelSpec(
            id = "hat_gan_x4",
            displayName = "Real HAT GAN 4× (Referencia)",
            family = "HAT",
            author = "XPixelGroup / facefusion",
            shortBadge = "4× Máxima escala HAT",
            architecture = "HAT-L GAN · ONNX float32 (Opset 17, múltiplo 16 px)",
            formatLabel = "ONNX Float32",
            recommendedFor = "Imágenes clave en teléfonos ≥8 GB RAM (muy exigente)",
            specialties = setOf(AiModelSpecialty.PHOTO, AiModelSpecialty.RESTORATION, AiModelSpecialty.SUPERRES),
            downloadUrl = "https://huggingface.co/facefusion/models-3.0.0/resolve/main/real_hatgan_x4.onnx",
            repoUrl = REPO_FACEFUSION,
            updatedDate = "2024-11-07",
            fileName = "real_hatgan_x4.onnx",
            expectedBytes = 160_689_081L,
            sha256 = "5e7d652fa82b16ad60b825a1c290bd020c082a45b7cbd617b9cb321934ee707f",
            opsetVersion = 17,
            nativeScaleFactor = 4,
            padMultiple = 16,
            minRecommendedRamMb = 8192,
            estimatedRamMb = 2816,
            qualityScore = 5,
            speedTier = AiSpeedTier.PESADO,
            licenseName = "Apache-2.0 / MIT",
            licenseRestrictionsEs = "Permitido uso personal y comercial bajo Apache-2.0.",
            safetyFilterNoteEs = "Sin filtros de moderación; requiere espacio de almacenamiento y alta RAM.",
            description = "Modelo HAT-L GAN completo (~153.2 MB). Altísima capacidad reconstructiva; recomendable solo para imágenes puntuales en gama alta."
        ),

        // --- 1x Restoration / DeJPEG / Deblur / Sharpen / SCUNet / NAFNet ---
        LocalAiModelSpec(
            id = "dejpg_omnisr_1x",
            displayName = "1× DeJPG OmniSR",
            family = "OmniSR",
            author = "OpenModelDB / huggingworld",
            shortBadge = "1× Quita JPEG",
            architecture = "OmniSR 1× · ONNX float32 (Opset 17)",
            formatLabel = "ONNX Float32",
            recommendedFor = "Limpiar artefactos JPEG en scans y web sin reescalar",
            specialties = setOf(AiModelSpecialty.DEJPEG, AiModelSpecialty.RESTORATION, AiModelSpecialty.MANGA, AiModelSpecialty.PHOTO),
            downloadUrl = "https://huggingface.co/huggingworld/onnx-image-models/resolve/main/1xDeJPG_OmniSR.onnx",
            repoUrl = REPO_HUGGINGWORLD,
            updatedDate = "2026-04-23",
            fileName = "1xDeJPG_OmniSR.onnx",
            expectedBytes = 5_479_776L,
            sha256 = "431702b12d55c7ecbb218d226d7cd1549444a5af50a6738e52486f8f881ed255",
            opsetVersion = 17,
            nativeScaleFactor = 1,
            padMultiple = 1,
            minRecommendedRamMb = 2048,
            estimatedRamMb = 640,
            qualityScore = 4,
            speedTier = AiSpeedTier.RAPIDO,
            licenseName = "MIT",
            licenseRestrictionsEs = "Licencia MIT libre.",
            safetyFilterNoteEs = "Ejecución local sin censura artificial.",
            description = "Elimina rápidamente artefactos de bloques y halos de compresión JPEG (~5.2 MB) manteniendo intactas las dimensiones originales."
        ),
        LocalAiModelSpec(
            id = "kim2091_dejpeg_1x",
            displayName = "1× Kim2091 DeJpeg v0",
            family = "DeJPEG",
            author = "Kim2091 / huggingworld",
            shortBadge = "1× DeJPEG limpio",
            architecture = "Compact Restore 1× · ONNX float32 (Opset 17)",
            formatLabel = "ONNX Float32",
            recommendedFor = "Páginas o fotos muy comprimidas conservando resolución 1×",
            specialties = setOf(AiModelSpecialty.DEJPEG, AiModelSpecialty.RESTORATION, AiModelSpecialty.PHOTO, AiModelSpecialty.ANIME),
            downloadUrl = "https://huggingface.co/huggingworld/onnx-image-models/resolve/main/1x-Kim2091-DeJpeg-v0.onnx",
            repoUrl = REPO_HUGGINGWORLD,
            updatedDate = "2026-04-23",
            fileName = "1x-Kim2091-DeJpeg-v0.onnx",
            expectedBytes = 9_234_496L,
            sha256 = "e83f0d7b18079a395ac01847ff0825fc1a9d2bce632c25c9fe4c8389fe83632d",
            opsetVersion = 17,
            nativeScaleFactor = 1,
            padMultiple = 1,
            minRecommendedRamMb = 3072,
            estimatedRamMb = 768,
            qualityScore = 5,
            speedTier = AiSpeedTier.RAPIDO,
            licenseName = "CC-BY-NC-SA-4.0 / MIT repo",
            licenseRestrictionsEs = "Preferiblemente uso no comercial conforme a Kim2091.",
            safetyFilterNoteEs = "Sin moderación externa ni salida de red.",
            description = "Especializado en limpiar compresión JPEG agresiva (~8.8 MB) sin difuminar texto ni líneas delgadas."
        ),
        LocalAiModelSpec(
            id = "fatality_deblur_1x",
            displayName = "1× Fatality DeBlur",
            family = "ESRGAN-1x",
            author = "OpenModelDB / huggingworld",
            shortBadge = "1× Desenfoque",
            architecture = "RRDBNet 1× · ONNX float32 (Opset 17)",
            formatLabel = "ONNX Float32",
            recommendedFor = "Corregir desenfoque suave o falta de foco sin cambiar tamaño",
            specialties = setOf(AiModelSpecialty.DEBLUR, AiModelSpecialty.SHARPEN, AiModelSpecialty.RESTORATION, AiModelSpecialty.PHOTO),
            downloadUrl = "https://huggingface.co/huggingworld/onnx-image-models/resolve/main/1x-Fatality-DeBlur.onnx",
            repoUrl = REPO_HUGGINGWORLD,
            updatedDate = "2026-04-23",
            fileName = "1x-Fatality-DeBlur.onnx",
            expectedBytes = 66_870_328L,
            sha256 = "4ce978edc3c65c56be22a1d6eb5415997d79dbf52ed09a67605e56de6ef7aaa0",
            opsetVersion = 17,
            nativeScaleFactor = 1,
            padMultiple = 1,
            minRecommendedRamMb = 6144,
            estimatedRamMb = 1536,
            qualityScore = 5,
            speedTier = AiSpeedTier.PESADO,
            licenseName = "MIT (repo ONNX)",
            licenseRestrictionsEs = "Uso personal y de estudio; revisar crédito del autor.",
            safetyFilterNoteEs = "Ejecución local determinista.",
            description = "Modelo 1× de recuperación de foco (~63.8 MB) para imágenes ligeramente borrosas conservando sus dimensiones."
        ),
        LocalAiModelSpec(
            id = "desharpen_1x",
            displayName = "1× DeSharpen (Quitar sobre-enfoque)",
            family = "ESRGAN-1x",
            author = "OpenModelDB / huggingworld",
            shortBadge = "1× Quita halos",
            architecture = "RRDBNet 1× · ONNX float32 (Opset 17)",
            formatLabel = "ONNX Float32",
            recommendedFor = "Eliminar halos blancos por filtros de nitidez excesivos",
            specialties = setOf(AiModelSpecialty.RESTORATION, AiModelSpecialty.PHOTO, AiModelSpecialty.MANGA),
            downloadUrl = "https://huggingface.co/huggingworld/onnx-image-models/resolve/main/1x_DeSharpen.onnx",
            repoUrl = REPO_HUGGINGWORLD,
            updatedDate = "2026-04-23",
            fileName = "1x_DeSharpen.onnx",
            expectedBytes = 66_870_328L,
            sha256 = "cc4fd6fb0ff3b7836d3e721e4d1df964644f78b5d4ca75d4640d4cc596e7e72a",
            opsetVersion = 17,
            nativeScaleFactor = 1,
            padMultiple = 1,
            minRecommendedRamMb = 6144,
            estimatedRamMb = 1536,
            qualityScore = 4,
            speedTier = AiSpeedTier.PESADO,
            licenseName = "MIT (repo ONNX)",
            licenseRestrictionsEs = "Licencia permisiva según catálogo ONNX.",
            safetyFilterNoteEs = "Sin filtros censores ni nube.",
            description = "Preprocesador/restaurador 1× (~63.8 MB) para suavizar artefactos de 'oversharpening' y halos en bordes."
        ),
        LocalAiModelSpec(
            id = "scunet_psnr_1x",
            displayName = "SCUNet-PSNR (1× Denoise fiel)",
            family = "SCUNet",
            author = "cszn / deepghs",
            shortBadge = "1× Sin ruido PSNR",
            architecture = "Swin-Conv UNet · ONNX float32 (múltiplo 16 px)",
            formatLabel = "ONNX Float32",
            recommendedFor = "Eliminar ruido fotográfico y grano manteniendo fidelidad",
            specialties = setOf(AiModelSpecialty.DENOISE, AiModelSpecialty.RESTORATION, AiModelSpecialty.PHOTO),
            downloadUrl = "https://huggingface.co/deepghs/image_restoration/resolve/main/SCUNet-PSNR.onnx",
            repoUrl = REPO_DEEPGHS_RESTORE,
            updatedDate = "2025-11-17",
            fileName = "SCUNet-PSNR.onnx",
            expectedBytes = 91_264_256L,
            sha256 = "b0f8c12f1575bb49e39a85924152f1c6d4b527a4aae0432c9e5c7397123465e3",
            opsetVersion = 17,
            nativeScaleFactor = 1,
            padMultiple = 16,
            minRecommendedRamMb = 6144,
            estimatedRamMb = 1792,
            qualityScore = 5,
            speedTier = AiSpeedTier.PESADO,
            licenseName = "MIT",
            licenseRestrictionsEs = "Licencia MIT libre de uso personal y comercial.",
            safetyFilterNoteEs = "Ejecución local; Kuro adapta bordes a múltiplo de 16 px automáticamente.",
            description = "Red híbrida Swin+Conv UNet (~87.0 MB) para limpieza profunda de ruido real en fotografías sin inventar texturas."
        ),
        LocalAiModelSpec(
            id = "scunet_gan_1x",
            displayName = "SCUNet-GAN (1× Denoise con detalle)",
            family = "SCUNet",
            author = "cszn / deepghs",
            shortBadge = "1× Sin ruido GAN",
            architecture = "Swin-Conv UNet GAN · ONNX float32 (múltiplo 16 px)",
            formatLabel = "ONNX Float32",
            recommendedFor = "Fotos con ruido intenso donde quieres conservar textura",
            specialties = setOf(AiModelSpecialty.DENOISE, AiModelSpecialty.RESTORATION, AiModelSpecialty.PHOTO, AiModelSpecialty.SHARPEN),
            downloadUrl = "https://huggingface.co/deepghs/image_restoration/resolve/main/SCUNet-GAN.onnx",
            repoUrl = REPO_DEEPGHS_RESTORE,
            updatedDate = "2025-11-17",
            fileName = "SCUNet-GAN.onnx",
            expectedBytes = 91_264_256L,
            sha256 = "79ae6073c91c2d25d1f199137a67c8d0f0807df27219cdd7d890f3cc6d5b43e7",
            opsetVersion = 17,
            nativeScaleFactor = 1,
            padMultiple = 16,
            minRecommendedRamMb = 6144,
            estimatedRamMb = 1792,
            qualityScore = 5,
            speedTier = AiSpeedTier.PESADO,
            licenseName = "MIT",
            licenseRestrictionsEs = "Licencia MIT abierta.",
            safetyFilterNoteEs = "Ejecución 100% local en dispositivo.",
            description = "Variante GAN de SCUNet (~87.0 MB) que limpia ruido y compresión reconstruyendo microtexturas más vivas."
        ),
        LocalAiModelSpec(
            id = "nafnet_reds_1x",
            displayName = "NAFNet REDS-width64 (1× Deblur)",
            family = "NAFNet",
            author = "megvii-research / deepghs",
            shortBadge = "1× Desenfoque movimiento",
            architecture = "NAFNet width64 · ONNX float32 (múltiplo 16 px)",
            formatLabel = "ONNX Float32",
            recommendedFor = "Fotos movidas, capturas de vídeo y desenfoque severo (gama alta)",
            specialties = setOf(AiModelSpecialty.DEBLUR, AiModelSpecialty.RESTORATION, AiModelSpecialty.PHOTO),
            downloadUrl = "https://huggingface.co/deepghs/image_restoration/resolve/main/NAFNet-REDS-width64_v1.onnx",
            repoUrl = REPO_DEEPGHS_RESTORE,
            updatedDate = "2025-11-17",
            fileName = "NAFNet-REDS-width64_v1.onnx",
            expectedBytes = 275_396_149L,
            sha256 = "955ce037ed78e1a5b3203acf774ad7e4747679427693567ff011e04e7cc112a1",
            opsetVersion = 17,
            nativeScaleFactor = 1,
            padMultiple = 16,
            minRecommendedRamMb = 8192,
            estimatedRamMb = 2560,
            qualityScore = 5,
            speedTier = AiSpeedTier.PESADO,
            licenseName = "MIT",
            licenseRestrictionsEs = "Licencia MIT; archivo pesado (~262.6 MB).",
            safetyFilterNoteEs = "Sin bloqueos ni salida a red; exige bastante almacenamiento y RAM.",
            description = "Arquitectura NAFNet width64 entrenada en REDS (~262.6 MB) para recuperar nitidez frente a desenfoque de movimiento."
        ),
        LocalAiModelSpec(
            id = "nafnet_gopro_1x",
            displayName = "NAFNet GoPro-width64 (1× Deblur foto)",
            family = "NAFNet",
            author = "megvii-research / deepghs",
            shortBadge = "1× Desenfoque cámara",
            architecture = "NAFNet width64 · ONNX float32 (múltiplo 16 px)",
            formatLabel = "ONNX Float32",
            recommendedFor = "Desenfoque de cámara en exteriores y fotos móviles (gama alta)",
            specialties = setOf(AiModelSpecialty.DEBLUR, AiModelSpecialty.RESTORATION, AiModelSpecialty.PHOTO),
            downloadUrl = "https://huggingface.co/deepghs/image_restoration/resolve/main/NAFNet-GoPro-width64_v1.onnx",
            repoUrl = REPO_DEEPGHS_RESTORE,
            updatedDate = "2025-11-17",
            fileName = "NAFNet-GoPro-width64_v1.onnx",
            expectedBytes = 275_396_149L,
            sha256 = "00af5c38c2ed2cbe3412d9783da696db8daecef8e93b950b05489ddcf1b6162a",
            opsetVersion = 17,
            nativeScaleFactor = 1,
            padMultiple = 16,
            minRecommendedRamMb = 8192,
            estimatedRamMb = 2560,
            qualityScore = 5,
            speedTier = AiSpeedTier.PESADO,
            licenseName = "MIT",
            licenseRestrictionsEs = "Licencia MIT; archivo pesado (~262.6 MB).",
            safetyFilterNoteEs = "Inferencia local en dispositivo.",
            description = "Versión GoPro (~262.6 MB) de NAFNet enfocada en corregir fotos borrosas por movimiento de cámara."
        ),

        // --- Verified Incompatible Reference Catalog Entries (Honest technical reporting, non-downloadable) ---
        LocalAiModelSpec(
            id = "incompat_real_cugan_pro_2x",
            displayName = "Real-CUGAN Pro 2× (Referencia)",
            family = "Real-CUGAN",
            author = "bilibili / Hoshino-Yumetsuki",
            shortBadge = "Incompatible · 2 entradas",
            architecture = "Real-CUGAN Pro ONNX (image + alpha scalar · UINT8)",
            formatLabel = "ONNX Dual-Input / UINT8",
            recommendedFor = "Anime 2× (no ejecutable directamente en el motor actual)",
            specialties = setOf(AiModelSpecialty.ANIME, AiModelSpecialty.MANGA, AiModelSpecialty.DENOISE, AiModelSpecialty.SUPERRES),
            downloadUrl = "https://huggingface.co/Hoshino-Yumetsuki/Real-CUGAN-ONNX/resolve/main/weights_pro/pro-conservative-up2x.onnx",
            repoUrl = "https://huggingface.co/Hoshino-Yumetsuki/Real-CUGAN-ONNX",
            updatedDate = "2024-05-19",
            fileName = "pro-conservative-up2x.onnx",
            expectedBytes = 5_167_729L,
            sha256 = "",
            opsetVersion = 17,
            nativeScaleFactor = 2,
            padMultiple = 1,
            minRecommendedRamMb = 3072,
            estimatedRamMb = 768,
            qualityScore = 4,
            speedTier = AiSpeedTier.RAPIDO,
            licenseName = "MIT",
            licenseRestrictionsEs = "Licencia MIT del proyecto original.",
            safetyFilterNoteEs = "Deshabilitado en Kuro por firma de grafo incompatible (no se descarga ni ejecuta).",
            isLocalExecution = false,
            isCompatible = false,
            incompatibilityReason = "Este ONNX exige 2 entradas («image» + escalar «alpha») y devuelve tensor UINT8; el motor de mosaicos de Kuro espera 1 tensor FLOAT32 [1,3,H,W]. Usa RealESRGAN Anime o SPAN/SwinIR.",
            description = "Listado informativo de Real-CUGAN Pro 2×. No descargable en esta versión porque su interfaz ONNX requiere parámetro adicional alpha y salida UINT8."
        ),
        LocalAiModelSpec(
            id = "incompat_gfpgan_v1_4",
            displayName = "GFPGAN v1.4 (Rostros 512×512)",
            family = "GFPGAN",
            author = "TencentARC / HowToSD",
            shortBadge = "Incompatible · Requiere recorte facial",
            architecture = "GFPGAN v1.4 ONNX (Tensor fijo [1,3,512,512] [-1,1])",
            formatLabel = "ONNX 512×512 fijo",
            recommendedFor = "Restauración de rostros alineados (requiere detector facial)",
            specialties = setOf(AiModelSpecialty.FACES, AiModelSpecialty.RESTORATION),
            downloadUrl = "https://huggingface.co/HowToSD/GFPGAN-ONNX/resolve/main/GFPGANv1.4.onnx",
            repoUrl = "https://huggingface.co/HowToSD/GFPGAN-ONNX",
            updatedDate = "2024-02-10",
            fileName = "GFPGANv1.4.onnx",
            expectedBytes = 340_357_025L,
            sha256 = "15c36ba1a8304e077a9d99954427eac3fb604bb790636dd5e34e72cdeb0830d8",
            opsetVersion = 15,
            nativeScaleFactor = 1,
            padMultiple = 1,
            minRecommendedRamMb = 6144,
            estimatedRamMb = 2048,
            qualityScore = 5,
            speedTier = AiSpeedTier.PESADO,
            licenseName = "Apache-2.0 (código) / Restricciones modelo TencentARC",
            licenseRestrictionsEs = "Restricciones específicas de uso comercial en los pesos de TencentARC.",
            safetyFilterNoteEs = "No descargable en Kuro por requerir pipeline previo de detección y alineado facial.",
            isLocalExecution = false,
            isCompatible = false,
            incompatibilityReason = "GFPGAN exige entrada fija 512×512 centrada en un rostro ya alineado mediante detector de landmarks y normalización [-1,1]. Usa «4× FaceUpDAT» para retratos completos.",
            description = "Referencia verificada de GFPGAN v1.4 (~324.6 MB). Incompatible con superresolución directa de páginas completas sin pipeline de recorte facial."
        ),
        LocalAiModelSpec(
            id = "incompat_codeformer",
            displayName = "CodeFormer (Rostros 512×512)",
            family = "CodeFormer",
            author = "sczhou / bluefoxcreation",
            shortBadge = "Incompatible · 2 entradas + licencia NC",
            architecture = "CodeFormer ONNX ([1,3,512,512] + weight DOUBLE)",
            formatLabel = "ONNX Dual-Input 512×512",
            recommendedFor = "Rostros alineados con fidelidad variable",
            specialties = setOf(AiModelSpecialty.FACES, AiModelSpecialty.RESTORATION),
            downloadUrl = "https://huggingface.co/bluefoxcreation/Codeformer-ONNX/resolve/main/codeformer.onnx",
            repoUrl = "https://huggingface.co/bluefoxcreation/Codeformer-ONNX",
            updatedDate = "2023-11-28",
            fileName = "codeformer.onnx",
            expectedBytes = 376_821_950L,
            sha256 = "91e7e881c5001fea4a535e8f96eaeaa672d30c963a678a3e27f0429a6620f57a",
            opsetVersion = 15,
            nativeScaleFactor = 1,
            padMultiple = 1,
            minRecommendedRamMb = 6144,
            estimatedRamMb = 2200,
            qualityScore = 5,
            speedTier = AiSpeedTier.PESADO,
            licenseName = "S-Lab License 1.0 (Solo no comercial)",
            licenseRestrictionsEs = "Estrictamente no comercial bajo S-Lab License 1.0.",
            safetyFilterNoteEs = "Deshabilitado por requerir recorte facial alineado y entrada secundaria DOUBLE.",
            isLocalExecution = false,
            isCompatible = false,
            incompatibilityReason = "Requiere rostro recortado fijo 512×512, parámetro escalar DOUBLE «weight» y pipeline de pegado inverso. Usa «4× FaceUpDAT» en su lugar.",
            description = "Referencia verificada de CodeFormer (~359.4 MB). No compatible con la canalización por mosaicos de imagen completa de Kuro."
        ),
        LocalAiModelSpec(
            id = "incompat_hat_pth",
            displayName = "HAT SRx4 ImageNet (.pth PyTorch)",
            family = "HAT",
            author = "XPixelGroup / Acly",
            shortBadge = "Incompatible · Formato .pth",
            architecture = "PyTorch Checkpoint (.pth)",
            formatLabel = "PyTorch .pth (Sin ONNX)",
            recommendedFor = "Entornos de escritorio Python / PyTorch",
            specialties = setOf(AiModelSpecialty.PHOTO, AiModelSpecialty.SUPERRES),
            downloadUrl = "https://huggingface.co/Acly/hat/resolve/main/HAT_SRx4_ImageNet-pretrain.pth",
            repoUrl = "https://huggingface.co/Acly/hat",
            updatedDate = "2024-06-18",
            fileName = "HAT_SRx4_ImageNet-pretrain.pth",
            expectedBytes = 85_137_601L,
            sha256 = "",
            opsetVersion = 0,
            nativeScaleFactor = 4,
            padMultiple = 16,
            minRecommendedRamMb = 8192,
            estimatedRamMb = 2500,
            qualityScore = 5,
            speedTier = AiSpeedTier.PESADO,
            licenseName = "Apache-2.0",
            licenseRestrictionsEs = "Licencia Apache-2.0.",
            safetyFilterNoteEs = "Archivo de pesos PyTorch no ejecutable directamente en Android sin runtime LibTorch.",
            isLocalExecution = false,
            isCompatible = false,
            incompatibilityReason = "Kuro incluye ONNX Runtime y no empaqueta PyTorch/LibTorch (.pth). Usa los modelos HAT compatibles exportados a ONNX («4× Nomos8kS HAT-S» o «Real HAT GAN 4×»).",
            description = "Checkpoint original PyTorch (.pth) de 81.2 MB. Marcado como incompatible para evitar descargas inútiles en Android."
        ),
        LocalAiModelSpec(
            id = "incompat_swin2sr_fp16",
            displayName = "Swin2SR RealWorld x4 (ONNX FP16)",
            family = "Swin2SR",
            author = "mv-lab / onnx-community",
            shortBadge = "Incompatible · FP16",
            architecture = "Swin2SR · ONNX float16",
            formatLabel = "ONNX Float16",
            recommendedFor = "GPUs de escritorio con aceleración FP16",
            specialties = setOf(AiModelSpecialty.PHOTO, AiModelSpecialty.RESTORATION, AiModelSpecialty.SUPERRES),
            downloadUrl = "https://huggingface.co/onnx-community/swin2SR-realworld-sr-x4-64-bsrgan-psnr-ONNX/resolve/main/onnx/model_fp16.onnx",
            repoUrl = "https://huggingface.co/onnx-community/swin2SR-realworld-sr-x4-64-bsrgan-psnr-ONNX",
            updatedDate = "2024-10-08",
            fileName = "swin2sr_model_fp16.onnx",
            expectedBytes = 28_281_426L,
            sha256 = "",
            opsetVersion = 17,
            nativeScaleFactor = 4,
            padMultiple = 8,
            minRecommendedRamMb = 4096,
            estimatedRamMb = 1280,
            qualityScore = 4,
            speedTier = AiSpeedTier.EQUILIBRADO,
            licenseName = "Apache-2.0",
            licenseRestrictionsEs = "Licencia Apache-2.0.",
            safetyFilterNoteEs = "No ejecutable porque declara tensores de entrada/salida en Float16.",
            isLocalExecution = false,
            isCompatible = false,
            incompatibilityReason = "Este grafo usa precisión FP16 (Float16) incompatible con el contrato FLOAT32 de Kuro. Usa «SwinIR-M RealSR BSRGAN (4×)» en Float32.",
            description = "Exportación ONNX FP16 de Swin2SR (~27.0 MB). Bloqueada por tipo de tensor incompatible."
        ),
        LocalAiModelSpec(
            id = "incompat_qai_tflite",
            displayName = "Qualcomm Real-ESRGAN x4plus (TFLite 128px)",
            family = "Real-ESRGAN",
            author = "qualcomm",
            shortBadge = "Incompatible · TFLite no incluido",
            architecture = "TensorFlow Lite (.tflite · 128×128 estático)",
            formatLabel = "TFLite (.tflite)",
            recommendedFor = "Entornos con LiteRT/TFLite y recorte fijo 128×128",
            specialties = setOf(AiModelSpecialty.PHOTO, AiModelSpecialty.SUPERRES),
            downloadUrl = "https://huggingface.co/qualcomm/Real-ESRGAN-x4plus",
            repoUrl = "https://huggingface.co/qualcomm/Real-ESRGAN-x4plus",
            updatedDate = "2025-02-14",
            fileName = "Real-ESRGAN-x4plus.tflite",
            expectedBytes = 67_000_000L,
            sha256 = "",
            opsetVersion = 0,
            nativeScaleFactor = 4,
            padMultiple = 128,
            minRecommendedRamMb = 3072,
            estimatedRamMb = 768,
            qualityScore = 4,
            speedTier = AiSpeedTier.RAPIDO,
            licenseName = "BSD-3-Clause (Qualcomm AI Hub)",
            licenseRestrictionsEs = "Términos Qualcomm AI Hub / BSD-3-Clause.",
            safetyFilterNoteEs = "El APK no incluye intérprete TensorFlow Lite/LiteRT.",
            isLocalExecution = false,
            isCompatible = false,
            incompatibilityReason = "El APK solo integra ONNX Runtime (sin TFLite/LiteRT) y este grafo fija forma estática 128×128. Usa las variantes ONNX de Real-ESRGAN o SPAN.",
            description = "Paquete TFLite de Qualcomm AI Hub. Incompatible porque Kuro no incluye el runtime TensorFlow Lite."
        )
    )

    val COMPATIBLE_MODELS: List<LocalAiModelSpec> = MODELS.filter { it.isCompatible }

    val DEFAULT_MODEL: LocalAiModelSpec = MODELS.first()

    fun findById(id: String?): LocalAiModelSpec =
        MODELS.firstOrNull { it.id == id } ?: DEFAULT_MODEL

    fun recommendBestModelForReport(
        report: FileQualityScanReport?,
        hardware: AiDeviceHardwareInfo?,
        installedStates: List<LocalAiModelState>,
        effectiveRamBudgetMb: Int
    ): String {
        val readyIds = installedStates
            .filter { it.status == LocalAiModelInstallStatus.READY && it.spec.isCompatible }
            .map { it.spec.id }
            .toSet()

        val desiredSpecialty = when (report?.recommendedPreset) {
            EnhancementPreset.PHOTO_DETAIL -> AiModelSpecialty.PHOTO
            EnhancementPreset.WEBTOON_COLOR -> AiModelSpecialty.ANIME
            EnhancementPreset.MANGA_LINEART, null -> AiModelSpecialty.MANGA
        }

        val candidates = COMPATIBLE_MODELS.filter { spec ->
            if (hardware == null) {
                true
            } else {
                val grade = AiDeviceProfiler.evaluateModelCompatibility(spec, hardware, effectiveRamBudgetMb).grade
                grade != AiDeviceCompatibilityGrade.INCOMPATIBLE && grade != AiDeviceCompatibilityGrade.NO_RECOMENDADA
            }
        }.ifEmpty { COMPATIBLE_MODELS }

        val ranked = candidates.sortedWith(
            compareBy<LocalAiModelSpec>(
                { if (it.id in readyIds) 0 else 1 },
                { if (desiredSpecialty in it.specialties) 0 else 1 },
                {
                    if (hardware != null) {
                        AiDeviceProfiler.evaluateModelCompatibility(it, hardware, effectiveRamBudgetMb).grade.rank
                    } else 0
                },
                { -it.qualityScore },
                { it.speedTier.rank },
                { it.expectedBytes }
            )
        )
        return ranked.firstOrNull()?.id ?: DEFAULT_MODEL.id
    }
}

object LocalAiModelManager {

    private const val MODELS_DIR_NAME = "kuro_ai_models"

    private val inFlightDownloads = ConcurrentHashMap<String, Boolean>()

    private val downloadClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .followRedirects(true)
            .followSslRedirects(true)
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(45, TimeUnit.SECONDS)
            .build()
    }

    fun getModelsDir(context: Context): File =
        File(context.filesDir, MODELS_DIR_NAME).apply { mkdirs() }

    fun getModelFile(context: Context, spec: LocalAiModelSpec): File =
        File(getModelsDir(context), spec.fileName)

    private fun getVerifiedMarkerFile(context: Context, spec: LocalAiModelSpec): File =
        File(getModelsDir(context), "${spec.fileName}.sha256")

    fun inspectAllModels(context: Context): List<LocalAiModelState> {
        return AiModelCatalog.MODELS.map { spec ->
            inspectModel(context, spec)
        }
    }

    fun inspectModel(context: Context, spec: LocalAiModelSpec): LocalAiModelState {
        if (!spec.isCompatible) {
            return LocalAiModelState(
                spec = spec,
                status = LocalAiModelInstallStatus.NOT_DOWNLOADED,
                downloadedBytes = 0L,
                totalBytes = spec.expectedBytes,
                sha256Verified = false,
                errorMessage = null
            )
        }
        val file = getModelFile(context, spec)
        if (!file.exists() || file.length() <= 0L) {
            return LocalAiModelState(
                spec = spec,
                status = LocalAiModelInstallStatus.NOT_DOWNLOADED,
                downloadedBytes = 0L,
                totalBytes = spec.expectedBytes,
                sha256Verified = false
            )
        }
        val actualLen = file.length()
        if (actualLen != spec.expectedBytes) {
            return LocalAiModelState(
                spec = spec,
                status = LocalAiModelInstallStatus.ERROR,
                downloadedBytes = actualLen,
                totalBytes = spec.expectedBytes,
                sha256Verified = false,
                errorMessage = "Archivo incompleto o corrupto ($actualLen / ${spec.expectedBytes} bytes). Vuelve a descargarlo."
            )
        }
        val marker = getVerifiedMarkerFile(context, spec)
        val markerMatches = marker.exists() && runCatching { marker.readText().trim().equals(spec.sha256, ignoreCase = true) }.getOrDefault(false)
        return LocalAiModelState(
            spec = spec,
            status = LocalAiModelInstallStatus.READY,
            downloadedBytes = actualLen,
            totalBytes = spec.expectedBytes,
            sha256Verified = markerMatches,
            activeProvider = OnnxSuperResEngine.cachedProviderFor(spec.id).orEmpty()
        )
    }

    suspend fun downloadAndVerifyModel(
        context: Context,
        spec: LocalAiModelSpec,
        onProgress: (downloadedBytes: Long, totalBytes: Long) -> Unit
    ): LocalAiModelState = withContext(Dispatchers.IO) {
        if (!spec.isCompatible) {
            throw IllegalStateException(
                spec.incompatibilityReason.ifBlank {
                    "El modelo ${spec.displayName} no es compatible con este dispositivo/motor."
                }
            )
        }
        if (inFlightDownloads.putIfAbsent(spec.id, true) != null) {
            throw IllegalStateException("Ya hay una descarga activa para ${spec.displayName}.")
        }
        try {
            val dir = getModelsDir(context)
            val diskCheck = AdaptiveResourceManager.ensureFreeSpace(
                context = context,
                estimatedBytes = spec.expectedBytes + 16L * 1024L * 1024L
            )
            if (!diskCheck.hasEnoughSpace) {
                throw IOException(
                    "Espacio insuficiente en el dispositivo para descargar ${spec.displayName} " +
                        "(${diskCheck.availableBytes / (1024 * 1024)} MB libres)."
                )
            }

            val finalFile = getModelFile(context, spec)
            val markerFile = getVerifiedMarkerFile(context, spec)
            val tempFile = File(dir, "${spec.fileName}.${System.nanoTime()}.tmp")

            try {
                val req = Request.Builder()
                    .url(spec.downloadUrl)
                    .header("Accept", "application/octet-stream,*/*")
                    .header("User-Agent", "KuroLibrary-Android/2.5")
                    .get()
                    .build()

                val call = downloadClient.newCall(req)
                call.execute().use { resp ->
                    if (!resp.isSuccessful) {
                        throw IOException("El servidor devolvió HTTP ${resp.code} al descargar ${spec.displayName}.")
                    }
                    val body = resp.body ?: throw IOException("Respuesta vacía al descargar ${spec.displayName}.")
                    val contentLen = body.contentLength().takeIf { it > 0L } ?: spec.expectedBytes
                    val digest = MessageDigest.getInstance("SHA-256")
                    var totalRead = 0L

                    body.byteStream().use { input ->
                        FileOutputStream(tempFile).buffered(64 * 1024).use { output ->
                            val buffer = ByteArray(64 * 1024)
                            while (true) {
                                currentCoroutineContext().ensureActive()
                                val read = input.read(buffer)
                                if (read < 0) break
                                if (read > 0) {
                                    output.write(buffer, 0, read)
                                    digest.update(buffer, 0, read)
                                    totalRead += read
                                    onProgress(totalRead, contentLen)
                                }
                            }
                            output.flush()
                        }
                    }

                    currentCoroutineContext().ensureActive()
                    if (tempFile.length() != spec.expectedBytes) {
                        throw IOException(
                            "Tamaño verificado inválido (${tempFile.length()} bytes vs esperados ${spec.expectedBytes} bytes)."
                        )
                    }

                    val actualSha = digest.digest().joinToString("") { "%02x".format(it) }
                    if (!actualSha.equals(spec.sha256, ignoreCase = true)) {
                        throw IOException("La firma SHA-256 del modelo descargado no coincide con el catálogo verificado.")
                    }
                }

                currentCoroutineContext().ensureActive()
                if (finalFile.exists()) finalFile.delete()
                if (!tempFile.renameTo(finalFile)) {
                    tempFile.copyTo(finalFile, overwrite = true)
                    tempFile.delete()
                }

                // Verify actual ONNX Runtime tensor compatibility right on device
                val compat = OnnxSuperResEngine.verifyModelCompatibility(context, spec, finalFile)
                markerFile.writeText(spec.sha256)

                LocalAiModelState(
                    spec = spec,
                    status = LocalAiModelInstallStatus.READY,
                    downloadedBytes = finalFile.length(),
                    totalBytes = spec.expectedBytes,
                    sha256Verified = true,
                    activeProvider = compat.providerLabel
                )
            } catch (t: Throwable) {
                runCatching { tempFile.delete() }
                throw t
            }
        } finally {
            inFlightDownloads.remove(spec.id)
        }
    }

    suspend fun deleteModel(context: Context, spec: LocalAiModelSpec): LocalAiModelState = withContext(Dispatchers.IO) {
        OnnxSuperResEngine.releaseModelSessionIfLoaded(spec.id)
        val file = getModelFile(context, spec)
        val marker = getVerifiedMarkerFile(context, spec)
        runCatching { file.delete() }
        runCatching { marker.delete() }
        getModelsDir(context)
            .listFiles { f -> f.name.startsWith(spec.fileName) && f.name.endsWith(".tmp") }
            ?.forEach { runCatching { it.delete() } }
        inspectModel(context, spec)
    }

    fun verifyFileSha256(file: File, expectedSha256: String): Boolean {
        if (!file.exists() || !file.isFile || expectedSha256.isBlank()) return false
        return runCatching {
            val digest = MessageDigest.getInstance("SHA-256")
            FileInputStream(file).buffered(64 * 1024).use { inp ->
                val buf = ByteArray(64 * 1024)
                while (true) {
                    val r = inp.read(buf)
                    if (r < 0) break
                    if (r > 0) digest.update(buf, 0, r)
                }
            }
            val hex = digest.digest().joinToString("") { "%02x".format(it) }
            hex.equals(expectedSha256, ignoreCase = true)
        }.getOrDefault(false)
    }
}
