package com.example.ui.aichat

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SaveAlt
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.example.data.aichat.AiChatMessage
import com.example.data.aichat.AiChatPromptBuilder
import com.example.data.gen.GenDownloadStatus
import com.example.data.gen.GenGenerationProgress
import com.example.data.gen.GeneratedImageRecord
import com.example.data.gen.GeneratedImageStore
import com.example.data.gen.ImageAspectOption
import com.example.data.gen.ImageGenerationBatchRequest
import com.example.data.gen.ImageProviderKind
import com.example.ui.components.KuroHairlineChip
import com.example.ui.gen.ControlledImageWebBridgeDialog
import com.example.ui.gen.GenModelsSubTab
import com.example.ui.gen.GenSectionTab
import com.example.ui.gen.GenViewModel
import com.example.ui.gen.ProvidersManagementContent
import com.example.ui.gen.QuickImageProviderPickerDialog
import com.example.ui.theme.KuroMonoFont
import com.example.ui.theme.LocalKuroColors
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

enum class ChatImageLaunchOrigin {
    COMPOSER_BAR,
    MESSAGE_CONTEXT
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AiChatImageGenDialog(
    origin: ChatImageLaunchOrigin,
    lockedMessage: AiChatMessage?,
    allChatMessages: List<AiChatMessage>,
    characterName: String?,
    userName: String,
    aiChatViewModel: AiChatViewModel,
    genViewModel: GenViewModel,
    onDismiss: () -> Unit
) {
    val kuro = LocalKuroColors.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val genState by genViewModel.uiState.collectAsStateWithLifecycle()
    val dlStates by genViewModel.downloadStates.collectAsStateWithLifecycle()

    val candidateMessages = remember(allChatMessages) {
        allChatMessages.filter { !it.isError && !it.isImageMessage && it.content.isNotBlank() }
    }
    val defaultUserMessage = remember(candidateMessages) {
        candidateMessages.lastOrNull { it.role == "user" }
    }

    var useManualPromptOnly by remember(origin, lockedMessage?.id) {
        mutableStateOf(origin == ChatImageLaunchOrigin.COMPOSER_BAR && defaultUserMessage == null)
    }
    var activeSourceMessage by remember(origin, lockedMessage?.id) {
        mutableStateOf(
            if (origin == ChatImageLaunchOrigin.MESSAGE_CONTEXT) lockedMessage else defaultUserMessage
        )
    }

    val rawSingleMessageText = remember(activeSourceMessage?.id, useManualPromptOnly, characterName, userName) {
        if (useManualPromptOnly) ""
        else activeSourceMessage?.let { msg ->
            AiChatPromptBuilder.replacePlaceholders(
                msg.resolvedSwipes.getOrNull(msg.resolvedSwipeIndex) ?: msg.content,
                characterName ?: "Personaje",
                userName
            ).trim()
        }.orEmpty()
    }

    var positivePrompt by remember { mutableStateOf(rawSingleMessageText) }
    var negativePrompt by remember { mutableStateOf(genState.negativePrompt) }
    var selectedStyleId by remember { mutableStateOf(genState.selectedStyleId) }
    var customStyleText by remember { mutableStateOf("") }
    var selectedAspect by remember { mutableStateOf(genState.selectedAspectOption) }
    var useHdResolution by remember { mutableStateOf(false) }
    var batchCount by remember { mutableIntStateOf(1) }
    var steps by remember { mutableIntStateOf(20) }
    var guidanceScale by remember { mutableFloatStateOf(7.0f) }
    var seedText by remember { mutableStateOf("") }
    var allowNsfw by remember { mutableStateOf(genState.allowNsfwFictional) }
    var showAdvanced by remember { mutableStateOf(false) }
    var showMessagePicker by remember { mutableStateOf(false) }
    var showProviderPicker by remember { mutableStateOf(false) }
    var showProvidersManager by remember { mutableStateOf(false) }

    var isInterpreting by remember { mutableStateOf(false) }
    var interpretNote by remember { mutableStateOf<String?>(null) }
    var interpretedWithAi by remember { mutableStateOf(false) }

    var isGenerating by remember { mutableStateOf(false) }
    var progressState by remember { mutableStateOf<GenGenerationProgress?>(null) }
    var generationError by remember { mutableStateOf<String?>(null) }
    var generationJob by remember { mutableStateOf<Job?>(null) }

    var showWebBridge by remember { mutableStateOf(false) }
    var webBridgeRequest by remember { mutableStateOf<ImageGenerationBatchRequest?>(null) }

    var results by remember { mutableStateOf<List<GeneratedImageRecord>>(emptyList()) }
    var selectedResultIndex by remember { mutableIntStateOf(0) }
    var zoomRecord by remember { mutableStateOf<GeneratedImageRecord?>(null) }

    val activeProvider = genState.providerConfig.resolveActiveProvider()
    val validAspects = remember(activeProvider.id, activeProvider.supportedAspectRatios) {
        activeProvider.resolvedAspectOptions()
    }
    LaunchedEffect(activeProvider.id) {
        if (selectedAspect !in validAspects) {
            selectedAspect = validAspects.first()
        }
        batchCount = batchCount.coerceIn(1, activeProvider.maxBatchCount.coerceIn(1, 4))
    }

    val autoInterpret = genState.providerConfig.autoInterpretChatContextWithAi
    LaunchedEffect(activeSourceMessage?.id, useManualPromptOnly, autoInterpret) {
        if (useManualPromptOnly || rawSingleMessageText.isBlank()) {
            interpretedWithAi = false
            interpretNote = null
            if (!useManualPromptOnly) positivePrompt = ""
            return@LaunchedEffect
        }
        if (!autoInterpret) {
            positivePrompt = rawSingleMessageText
            interpretedWithAi = false
            interpretNote = "Modo directo (interpretación automática desactivada). Puedes editar el prompt."
            return@LaunchedEffect
        }
        isInterpreting = true
        interpretNote = "Extrayendo escena visual de este mensaje con tu IA…"
        val res = aiChatViewModel.interpretMessageAsImagePrompt(rawSingleMessageText, characterName)
        isInterpreting = false
        res.onSuccess { promptOut ->
            positivePrompt = promptOut
            interpretedWithAi = true
            interpretNote = "Escena interpretada por tu IA de chat (editable antes de generar)."
        }.onFailure { err ->
            positivePrompt = rawSingleMessageText
            interpretedWithAi = false
            interpretNote = "Sin interpretación IA (${err.message ?: "no disponible"}); cargado texto del mensaje para editar."
        }
    }

    val resolvedModelName = remember(activeProvider, genState.providerConfig, genState.selectedModelId) {
        genState.providerConfig.resolveModelFor(activeProvider, genState.selectedModelId)
    }

    fun buildBatchRequest(): ImageGenerationBatchRequest {
        val w = if (useHdResolution) selectedAspect.width1024 else selectedAspect.width512
        val h = if (useHdResolution) selectedAspect.height1024 else selectedAspect.height512
        return ImageGenerationBatchRequest(
            providerId = activeProvider.id,
            modelId = resolvedModelName,
            positivePrompt = positivePrompt.trim(),
            negativePrompt = if (activeProvider.supportsNegativePrompt) negativePrompt.trim() else "",
            styleId = selectedStyleId,
            customStyleText = customStyleText.trim(),
            aspectOption = selectedAspect,
            width = w,
            height = h,
            count = batchCount.coerceIn(1, activeProvider.maxBatchCount.coerceIn(1, 4)),
            steps = steps,
            guidanceScale = guidanceScale,
            seed = seedText.toLongOrNull(),
            allowNsfwFictional = allowNsfw
        )
    }

    fun triggerGeneration() {
        if (isGenerating) return
        val req = buildBatchRequest()
        if (activeProvider.kind == ImageProviderKind.PERCHANCE_WEB ||
            activeProvider.kind == ImageProviderKind.CUSTOM_WEB_URL
        ) {
            generationError = null
            webBridgeRequest = req
            showWebBridge = true
            return
        }
        if (req.positivePrompt.isBlank()) {
            generationError = "Escribe o edita el prompt visual antes de generar."
            return
        }
        generationError = null
        isGenerating = true
        progressState = GenGenerationProgress(
            stageLabel = "Iniciando generación en ${activeProvider.name}…",
            stepIndex = 0,
            totalSteps = req.count,
            elapsedMs = 0L,
            estimatedRemainingMs = null
        )
        generationJob = scope.launch {
            val res = genViewModel.generateUnifiedBatch(req) { prog ->
                progressState = prog
            }
            isGenerating = false
            progressState = null
            res.onSuccess { list ->
                results = list
                selectedResultIndex = 0
            }.onFailure { err ->
                if (err !is CancellationException) {
                    generationError = err.message ?: "No se pudieron generar imágenes."
                }
            }
        }
    }

    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = kuro.accent,
        unfocusedBorderColor = kuro.border,
        focusedTextColor = kuro.textPrimary,
        unfocusedTextColor = kuro.textPrimary,
        focusedLabelColor = kuro.accent,
        unfocusedLabelColor = kuro.textSecondary
    )

    Dialog(
        onDismissRequest = {
            if (!isGenerating) onDismiss()
        },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.65f))
                .padding(horizontal = 14.dp, vertical = 20.dp)
        ) {
            Surface(
                color = kuro.bgSurface,
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(0.75.dp, kuro.borderSubtle),
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 520.dp)
                    .heightIn(max = 720.dp)
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    // Header
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(kuro.bgCard)
                            .padding(horizontal = 16.dp, vertical = 12.dp)
                    ) {
                        Icon(Icons.Default.Image, null, tint = kuro.accentSecondary, modifier = Modifier.size(20.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (results.isNotEmpty()) "Selecciona una imagen" else "Generar imagen para el chat",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = kuro.textPrimary
                            )
                            Text(
                                text = activeProvider.name + if (resolvedModelName.isNotBlank()) " · $resolvedModelName" else "",
                                style = MaterialTheme.typography.labelSmall,
                                color = kuro.accentSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        IconButton(onClick = { showProvidersManager = true }, modifier = Modifier.size(34.dp)) {
                            Icon(Icons.Default.Settings, contentDescription = "Configurar proveedores", tint = kuro.textSecondary, modifier = Modifier.size(18.dp))
                        }
                        IconButton(
                            onClick = {
                                if (isGenerating) {
                                    genViewModel.cancelActiveUnifiedBatch()
                                    generationJob?.cancel()
                                    isGenerating = false
                                }
                                onDismiss()
                            },
                            modifier = Modifier.size(34.dp)
                        ) {
                            Icon(Icons.Default.Close, contentDescription = "Cerrar", tint = kuro.textSecondary, modifier = Modifier.size(19.dp))
                        }
                    }
                    HorizontalDivider(thickness = 0.75.dp, color = kuro.borderSubtle)

                    // Scrollable central card body
                    Column(
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier
                            .weight(1f, fill = false)
                            .verticalScroll(rememberScrollState())
                            .padding(16.dp)
                    ) {
                        if (results.isNotEmpty()) {
                            // -------------------------------------------------
                            // RESULTS GALLERY PHASE (Select 1 image to insert)
                            // -------------------------------------------------
                            Text(
                                text = "Toca una miniatura para elegirla o usa la lupa para ampliarla. Solo la imagen seleccionada se insertará como mensaje independiente «Imagen».",
                                style = MaterialTheme.typography.bodySmall,
                                color = kuro.textSecondary
                            )

                            val rows = results.chunked(2)
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                rows.forEachIndexed { rowIdx, pair ->
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        pair.forEachIndexed { colIdx, rec ->
                                            val absIdx = rowIdx * 2 + colIdx
                                            val selected = absIdx == selectedResultIndex
                                            val file = GeneratedImageStore.imageFileFor(context, rec)
                                            Box(
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .aspectRatio(1f)
                                                    .clip(RoundedCornerShape(12.dp))
                                                    .border(
                                                        width = if (selected) 1.5.dp else 0.75.dp,
                                                        color = if (selected) kuro.accent else kuro.borderSubtle,
                                                        shape = RoundedCornerShape(12.dp)
                                                    )
                                                    .background(kuro.bgBase)
                                                    .clickable { selectedResultIndex = absIdx }
                                            ) {
                                                AsyncImage(
                                                    model = file,
                                                    contentDescription = rec.positivePrompt,
                                                    contentScale = ContentScale.Crop,
                                                    modifier = Modifier.fillMaxSize()
                                                )
                                                // Selection badge
                                                Box(
                                                    contentAlignment = Alignment.Center,
                                                    modifier = Modifier
                                                        .align(Alignment.TopStart)
                                                        .padding(8.dp)
                                                        .size(24.dp)
                                                        .clip(CircleShape)
                                                        .background(if (selected) kuro.accent else Color.Black.copy(alpha = 0.5f))
                                                        .border(1.dp, Color.White.copy(alpha = 0.7f), CircleShape)
                                                ) {
                                                    if (selected) {
                                                        Icon(Icons.Default.Check, null, tint = Color.White, modifier = Modifier.size(14.dp))
                                                    }
                                                }
                                                // Zoom button
                                                IconButton(
                                                    onClick = { zoomRecord = rec },
                                                    modifier = Modifier
                                                        .align(Alignment.BottomEnd)
                                                        .padding(4.dp)
                                                        .size(30.dp)
                                                        .clip(CircleShape)
                                                        .background(Color.Black.copy(alpha = 0.58f))
                                                ) {
                                                    Icon(Icons.Default.ZoomIn, contentDescription = "Ampliar", tint = Color.White, modifier = Modifier.size(16.dp))
                                                }
                                            }
                                        }
                                        if (pair.size == 1) {
                                            Spacer(Modifier.weight(1f))
                                        }
                                    }
                                }
                            }

                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                OutlinedButton(
                                    onClick = {
                                        results = emptyList()
                                        triggerGeneration()
                                    },
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(Icons.Default.Refresh, null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Regenerar", fontSize = 12.sp, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                                }
                                OutlinedButton(
                                    onClick = {
                                        results.forEach { rec -> genViewModel.exportRecordToGallery(rec) }
                                    },
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(Icons.Default.SaveAlt, null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Guardar todas", fontSize = 12.sp, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                                }
                            }
                            TextButton(
                                onClick = { results = emptyList() },
                                modifier = Modifier.align(Alignment.CenterHorizontally)
                            ) {
                                Text("Volver y editar parámetros", color = kuro.textSecondary)
                            }
                        } else {
                            // -------------------------------------------------
                            // CONFIGURE & GENERATE PHASE
                            // -------------------------------------------------

                            // 1. Source message scope card
                            Surface(
                                color = kuro.bgCard,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .border(0.75.dp, kuro.borderSubtle, RoundedCornerShape(14.dp))
                            ) {
                                Column(
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.padding(12.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Text(
                                            text = when {
                                                origin == ChatImageLaunchOrigin.MESSAGE_CONTEXT ->
                                                    "Origen: únicamente este mensaje"
                                                useManualPromptOnly ->
                                                    "Origen: prompt manual libre"
                                                activeSourceMessage?.id == defaultUserMessage?.id ->
                                                    "Origen: tu último mensaje"
                                                else ->
                                                    "Origen: mensaje seleccionado"
                                            },
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = kuro.accentSecondary,
                                            modifier = Modifier.weight(1f)
                                        )
                                        if (origin == ChatImageLaunchOrigin.COMPOSER_BAR) {
                                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                                if (candidateMessages.isNotEmpty()) {
                                                    TextButton(
                                                        onClick = { showMessagePicker = !showMessagePicker },
                                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                                                    ) {
                                                        Text("Otro mensaje", fontSize = 11.sp)
                                                    }
                                                }
                                                TextButton(
                                                    onClick = {
                                                        useManualPromptOnly = !useManualPromptOnly
                                                        if (useManualPromptOnly) positivePrompt = ""
                                                    },
                                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                                                ) {
                                                    Text(if (useManualPromptOnly) "Usar msg" else "Manual", fontSize = 11.sp)
                                                }
                                            }
                                        }
                                    }

                                    if (!useManualPromptOnly && rawSingleMessageText.isNotBlank()) {
                                        val who = if (activeSourceMessage?.role == "user") userName else (characterName ?: "Personaje")
                                        Text(
                                            text = "$who: «${rawSingleMessageText.take(180)}${if (rawSingleMessageText.length > 180) "…" else ""}»",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = kuro.textMuted,
                                            maxLines = 3,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }

                                    AnimatedVisibility(visible = origin == ChatImageLaunchOrigin.COMPOSER_BAR && showMessagePicker) {
                                        Column(
                                            verticalArrangement = Arrangement.spacedBy(6.dp),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .heightIn(max = 160.dp)
                                                .verticalScroll(rememberScrollState())
                                        ) {
                                            candidateMessages.asReversed().take(12).forEach { candidate ->
                                                val isChosen = !useManualPromptOnly && activeSourceMessage?.id == candidate.id
                                                val preview = AiChatPromptBuilder.replacePlaceholders(
                                                    candidate.content,
                                                    characterName ?: "Personaje",
                                                    userName
                                                ).replace('\n', ' ').trim()
                                                val whoLabel = if (candidate.role == "user") userName else (characterName ?: "Personaje")
                                                Surface(
                                                    color = if (isChosen) kuro.accentSubtle else kuro.bgElevated,
                                                    shape = RoundedCornerShape(10.dp),
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .clickable {
                                                            useManualPromptOnly = false
                                                            activeSourceMessage = candidate
                                                            showMessagePicker = false
                                                        }
                                                ) {
                                                    Text(
                                                        text = "$whoLabel: $preview",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = kuro.textPrimary,
                                                        maxLines = 2,
                                                        overflow = TextOverflow.Ellipsis,
                                                        modifier = Modifier.padding(8.dp)
                                                    )
                                                }
                                            }
                                        }
                                    }

                                    // AI Interpretation toggle & status
                                    if (!useManualPromptOnly && rawSingleMessageText.isNotBlank()) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Text(
                                                text = "Interpretar escena con tu IA de chat",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = kuro.textSecondary
                                            )
                                            Switch(
                                                checked = autoInterpret,
                                                onCheckedChange = { genViewModel.setAutoInterpretChatContext(it) }
                                            )
                                        }
                                        if (isInterpreting) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                                            ) {
                                                CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(14.dp))
                                                Text(interpretNote.orEmpty(), style = MaterialTheme.typography.labelSmall, color = kuro.accentSecondary)
                                            }
                                        } else if (!interpretNote.isNullOrBlank()) {
                                            Text(interpretNote!!, style = MaterialTheme.typography.labelSmall, color = kuro.textMuted)
                                        }
                                    }
                                }
                            }

                            // 2. Editable visual prompt
                            OutlinedTextField(
                                value = positivePrompt,
                                onValueChange = { positivePrompt = it; generationError = null },
                                label = { Text("Prompt visual (editable)") },
                                placeholder = { Text("Describe la escena, iluminación, pose y estilo…") },
                                minLines = 3,
                                maxLines = 5,
                                colors = fieldColors,
                                modifier = Modifier.fillMaxWidth()
                            )

                            // 3. Provider & Model card
                            Surface(
                                color = kuro.bgCard,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .border(0.75.dp, kuro.borderSubtle, RoundedCornerShape(14.dp))
                                    .clip(RoundedCornerShape(14.dp))
                                    .clickable { showProviderPicker = true }
                            ) {
                                Column(
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                    modifier = Modifier.padding(12.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        val pIcon = when (activeProvider.kind) {
                                            ImageProviderKind.LOCAL_ONNX -> Icons.Default.Memory
                                            ImageProviderKind.PERCHANCE_WEB, ImageProviderKind.CUSTOM_WEB_URL -> Icons.Default.Language
                                            ImageProviderKind.CUSTOM_REST_API -> Icons.Default.Cloud
                                        }
                                        Icon(pIcon, null, tint = kuro.accent, modifier = Modifier.size(18.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = activeProvider.name,
                                                style = MaterialTheme.typography.labelLarge,
                                                fontWeight = FontWeight.Bold,
                                                color = kuro.textPrimary
                                            )
                                            Text(
                                                text = if (resolvedModelName.isNotBlank()) "Modelo: $resolvedModelName" else activeProvider.kind.labelEs,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = kuro.textSecondary
                                            )
                                        }
                                        TextButton(onClick = { showProviderPicker = true }) {
                                            Text("Cambiar")
                                        }
                                    }

                                    if (activeProvider.pricingNote.isNotBlank()) {
                                        Text(
                                            text = activeProvider.pricingNote,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = kuro.textMuted
                                        )
                                    }
                                    val keyHint = genState.keyHintsByProviderId[activeProvider.id].orEmpty()
                                    if (activeProvider.requiresApiKey && keyHint.isBlank()) {
                                        Text(
                                            text = "Falta configurar tu API Key (pulsa el icono de engranaje arriba).",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = kuro.warning,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }

                                    if (activeProvider.kind == ImageProviderKind.LOCAL_ONNX) {
                                        val readyLocal = genState.models.filter {
                                            it.isCompatible && dlStates[it.id]?.status == GenDownloadStatus.READY
                                        }
                                        if (readyLocal.isEmpty()) {
                                            Text(
                                                text = "No hay modelos ONNX descargados. Usa Perchance/AI Horde o descarga uno en el Generador.",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = kuro.warning
                                            )
                                        } else {
                                            Row(
                                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                modifier = Modifier.horizontalScroll(rememberScrollState())
                                            ) {
                                                readyLocal.forEach { m ->
                                                    KuroHairlineChip(
                                                        label = m.name,
                                                        selected = genState.selectedModelId == m.id,
                                                        onClick = { genViewModel.selectProviderModel(activeProvider.id, m.id) }
                                                    )
                                                }
                                            }
                                        }
                                    } else if (activeProvider.availableModels.isNotEmpty()) {
                                        Row(
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            modifier = Modifier.horizontalScroll(rememberScrollState())
                                        ) {
                                            activeProvider.availableModels.take(12).forEach { m ->
                                                KuroHairlineChip(
                                                    label = m,
                                                    selected = resolvedModelName == m,
                                                    onClick = { genViewModel.selectProviderModel(activeProvider.id, m) }
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            // 4. Styles grid
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text("Estilo", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, color = kuro.textSecondary)
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    activeProvider.resolvedStyles().forEach { style ->
                                        KuroHairlineChip(
                                            label = style.labelEs,
                                            selected = selectedStyleId == style.id,
                                            onClick = { selectedStyleId = style.id }
                                        )
                                    }
                                }
                                if (selectedStyleId == "custom") {
                                    OutlinedTextField(
                                        value = customStyleText,
                                        onValueChange = { customStyleText = it },
                                        label = { Text("Describe el estilo personalizado") },
                                        singleLine = true,
                                        colors = fieldColors,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                            }

                            // 5. Visual Aspect Ratio boxes + Batch count
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text("Proporción", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, color = kuro.textSecondary)
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState())
                                ) {
                                    ImageAspectOption.entries.forEach { aspect ->
                                        val supported = aspect in validAspects
                                        val selected = selectedAspect == aspect
                                        val boxW = (18f * (aspect.widthRatio / aspect.heightRatio).coerceIn(0.6f, 1.6f)).dp
                                        val boxH = (18f / (aspect.widthRatio / aspect.heightRatio).coerceIn(0.6f, 1.6f)).dp
                                        Surface(
                                            color = when {
                                                !supported -> kuro.bgBase.copy(alpha = 0.5f)
                                                selected -> kuro.accentSubtle
                                                else -> kuro.bgCard
                                            },
                                            shape = RoundedCornerShape(10.dp),
                                            modifier = Modifier
                                                .border(
                                                    width = if (selected) 1.25.dp else 0.75.dp,
                                                    color = if (selected) kuro.accent else kuro.borderSubtle.copy(alpha = if (supported) 1f else 0.45f),
                                                    shape = RoundedCornerShape(10.dp)
                                                )
                                                .clip(RoundedCornerShape(10.dp))
                                                .clickable(enabled = supported) { selectedAspect = aspect }
                                        ) {
                                            Column(
                                                horizontalAlignment = Alignment.CenterHorizontally,
                                                verticalArrangement = Arrangement.spacedBy(4.dp),
                                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                                            ) {
                                                Box(
                                                    modifier = Modifier
                                                        .size(width = boxW, height = boxH)
                                                        .border(
                                                            1.4.dp,
                                                            if (selected) kuro.accent else kuro.textMuted.copy(alpha = if (supported) 1f else 0.35f),
                                                            RoundedCornerShape(3.dp)
                                                        )
                                                )
                                                Text(
                                                    text = aspect.label,
                                                    fontSize = 11.sp,
                                                    fontFamily = KuroMonoFont,
                                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                                    color = when {
                                                        !supported -> kuro.textMuted.copy(alpha = 0.45f)
                                                        selected -> kuro.accent
                                                        else -> kuro.textPrimary
                                                    }
                                                )
                                            }
                                        }
                                    }
                                }

                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text("Cantidad de imágenes", style = MaterialTheme.typography.labelMedium, color = kuro.textSecondary)
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        (1..activeProvider.maxBatchCount.coerceIn(1, 4)).forEach { n ->
                                            KuroHairlineChip(
                                                label = "$n",
                                                selected = batchCount == n,
                                                onClick = { batchCount = n }
                                            )
                                        }
                                    }
                                }
                            }

                            // 6. Optional Advanced section
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { showAdvanced = !showAdvanced }
                                    .padding(vertical = 4.dp)
                            ) {
                                Icon(Icons.Default.Tune, null, tint = kuro.textSecondary, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Parámetros avanzados", style = MaterialTheme.typography.labelMedium, color = kuro.textSecondary, modifier = Modifier.weight(1f))
                                Icon(if (showAdvanced) Icons.Default.ExpandLess else Icons.Default.ExpandMore, null, tint = kuro.textSecondary)
                            }

                            AnimatedVisibility(visible = showAdvanced) {
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    if (activeProvider.supportsNegativePrompt) {
                                        OutlinedTextField(
                                            value = negativePrompt,
                                            onValueChange = { negativePrompt = it },
                                            label = { Text("Prompt negativo (qué evitar)") },
                                            minLines = 1,
                                            maxLines = 3,
                                            colors = fieldColors,
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                    }
                                    if (activeProvider.supportsResolution) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Text("Resolución", style = MaterialTheme.typography.labelSmall, color = kuro.textSecondary)
                                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                                KuroHairlineChip(
                                                    label = "Rápida (${selectedAspect.width512}×${selectedAspect.height512})",
                                                    selected = !useHdResolution,
                                                    onClick = { useHdResolution = false }
                                                )
                                                KuroHairlineChip(
                                                    label = "HD (${selectedAspect.width1024}×${selectedAspect.height1024})",
                                                    selected = useHdResolution,
                                                    onClick = { useHdResolution = true }
                                                )
                                            }
                                        }
                                    }
                                    if (activeProvider.supportsSteps) {
                                        Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                                            Text("Pasos", style = MaterialTheme.typography.labelSmall, color = kuro.textSecondary)
                                            Text("$steps", style = MaterialTheme.typography.labelSmall, fontFamily = KuroMonoFont, color = kuro.textPrimary)
                                        }
                                        Slider(
                                            value = steps.toFloat(),
                                            onValueChange = { steps = it.roundToInt() },
                                            valueRange = 8f..40f
                                        )
                                    }
                                    if (activeProvider.supportsCfg) {
                                        Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                                            Text("CFG Scale", style = MaterialTheme.typography.labelSmall, color = kuro.textSecondary)
                                            Text(String.format("%.1f", guidanceScale), style = MaterialTheme.typography.labelSmall, fontFamily = KuroMonoFont, color = kuro.textPrimary)
                                        }
                                        Slider(
                                            value = guidanceScale,
                                            onValueChange = { guidanceScale = it },
                                            valueRange = 1f..14f
                                        )
                                    }
                                    if (activeProvider.supportsSeed) {
                                        OutlinedTextField(
                                            value = seedText,
                                            onValueChange = { seedText = it.filter(Char::isDigit).take(12) },
                                            label = { Text("Semilla (vacío = aleatoria)") },
                                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                            singleLine = true,
                                            colors = fieldColors,
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                    }
                                    if (activeProvider.supportsNsfwToggle) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text("Contenido adulto ficticio (NSFW)", style = MaterialTheme.typography.labelSmall, color = kuro.textPrimary)
                                                if (activeProvider.nsfwParameterNote.isNotBlank()) {
                                                    Text(activeProvider.nsfwParameterNote, style = MaterialTheme.typography.labelSmall, color = kuro.textMuted)
                                                }
                                            }
                                            Switch(checked = allowNsfw, onCheckedChange = { allowNsfw = it })
                                        }
                                    }
                                }
                            }

                            if (!generationError.isNullOrBlank()) {
                                Surface(
                                    color = kuro.danger.copy(alpha = 0.14f),
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .border(0.75.dp, kuro.danger.copy(alpha = 0.55f), RoundedCornerShape(10.dp))
                                ) {
                                    Text(
                                        text = generationError!!,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = kuro.danger,
                                        modifier = Modifier.padding(10.dp)
                                    )
                                }
                            }

                            if (isGenerating) {
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text(
                                        text = progressState?.stageLabel ?: "Generando imagen…",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = kuro.accentSecondary
                                    )
                                    LinearProgressIndicator(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(4.dp)
                                            .clip(RoundedCornerShape(4.dp))
                                    )
                                }
                            }
                        }
                    }

                    HorizontalDivider(thickness = 0.75.dp, color = kuro.borderSubtle)

                    // Fixed dialog bottom footer
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(kuro.bgCard)
                            .padding(horizontal = 16.dp, vertical = 12.dp)
                    ) {
                        if (results.isNotEmpty()) {
                            OutlinedButton(
                                onClick = onDismiss,
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Text("Descartar", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                            }
                            Button(
                                onClick = {
                                    val chosen = results.getOrNull(selectedResultIndex) ?: results.first()
                                    val styleObj = activeProvider.resolvedStyles().firstOrNull { it.id == selectedStyleId }
                                    val styleLabel = if (selectedStyleId == "custom") customStyleText else styleObj?.labelEs.orEmpty()
                                    val sourceKindStr = when {
                                        origin == ChatImageLaunchOrigin.MESSAGE_CONTEXT -> "message_context"
                                        useManualPromptOnly -> "manual"
                                        else -> "composer_last_user"
                                    }
                                    aiChatViewModel.insertGeneratedImageMessage(
                                        record = chosen,
                                        aspectRatio = selectedAspect.label,
                                        styleLabel = styleLabel,
                                        sourceKind = sourceKindStr,
                                        sourceMessageId = if (useManualPromptOnly) null else activeSourceMessage?.id,
                                        sourceExcerpt = rawSingleMessageText,
                                        interpretedByAi = interpretedWithAi
                                    )
                                    onDismiss()
                                },
                                modifier = Modifier.weight(1.8f),
                                shape = RoundedCornerShape(10.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = kuro.accent)
                            ) {
                                Icon(Icons.Default.Check, null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Insertar en chat", fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                            }
                        } else if (isGenerating) {
                            OutlinedButton(
                                onClick = {
                                    genViewModel.cancelActiveUnifiedBatch()
                                    generationJob?.cancel()
                                    isGenerating = false
                                    progressState = null
                                },
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = kuro.danger),
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Text("Cancelar generación", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                            }
                        } else {
                            OutlinedButton(
                                onClick = onDismiss,
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Text("Cancelar", maxLines = 1, softWrap = false)
                            }
                            Button(
                                onClick = ::triggerGeneration,
                                modifier = Modifier.weight(1.8f),
                                shape = RoundedCornerShape(10.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = kuro.accent)
                            ) {
                                Icon(Icons.Default.AutoAwesome, null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = if (activeProvider.kind == ImageProviderKind.PERCHANCE_WEB ||
                                        activeProvider.kind == ImageProviderKind.CUSTOM_WEB_URL
                                    ) {
                                        "Abrir ${activeProvider.name}"
                                    } else {
                                        "Generar imagen"
                                    },
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showProviderPicker) {
        QuickImageProviderPickerDialog(
            state = genState,
            onSelectProvider = genViewModel::selectProvider,
            onSelectProviderModel = genViewModel::selectProviderModel,
            onManageProviders = {
                showProviderPicker = false
                showProvidersManager = true
            },
            onDismiss = { showProviderPicker = false }
        )
    }

    if (showProvidersManager) {
        Dialog(
            onDismissRequest = { showProvidersManager = false },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Surface(
                color = kuro.bgSurface,
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(0.75.dp, kuro.borderSubtle),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 22.dp)
                    .heightIn(max = 680.dp)
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp)
                    ) {
                        Text(
                            text = "Proveedores de imágenes (APIs / URLs)",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = kuro.textPrimary,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(onClick = { showProvidersManager = false }) {
                            Icon(Icons.Default.Close, contentDescription = "Cerrar", tint = kuro.textSecondary)
                        }
                    }
                    HorizontalDivider(thickness = 0.75.dp, color = kuro.borderSubtle)
                    Column(
                        modifier = Modifier
                            .weight(1f, fill = false)
                            .verticalScroll(rememberScrollState())
                            .padding(16.dp)
                    ) {
                        ProvidersManagementContent(
                            state = genState,
                            onSelectProvider = {
                                genViewModel.selectProvider(it)
                                showProvidersManager = false
                            },
                            onToggleEnabled = genViewModel::toggleProviderEnabled,
                            onSaveProvider = genViewModel::saveCustomProvider,
                            onDeleteProvider = genViewModel::deleteProvider,
                            onRestoreBuiltIns = genViewModel::restoreBuiltInProviders,
                            onTestConnection = { p, k -> genViewModel.testProviderConnection(p, k) },
                            onFetchModels = { p, k -> genViewModel.refreshProviderModels(p, k) },
                            onCheckCredits = genViewModel::refreshProviderCredits,
                            onToggleAutoInterpret = genViewModel::setAutoInterpretChatContext
                        )
                    }
                }
            }
        }
    }

    if (showWebBridge && webBridgeRequest != null) {
        ControlledImageWebBridgeDialog(
            provider = activeProvider,
            request = webBridgeRequest!!,
            onDismiss = { showWebBridge = false },
            onImportBitmaps = { bitmaps ->
                showWebBridge = false
                val saved = genViewModel.saveWebCapturedBitmaps(activeProvider, webBridgeRequest!!, bitmaps, 0L)
                if (saved.isNotEmpty()) {
                    results = saved
                    selectedResultIndex = 0
                }
            }
        )
    }

    zoomRecord?.let { rec ->
        var scale by remember(rec.id) { mutableFloatStateOf(1f) }
        var offsetX by remember(rec.id) { mutableFloatStateOf(0f) }
        var offsetY by remember(rec.id) { mutableFloatStateOf(0f) }
        Dialog(
            onDismissRequest = { zoomRecord = null },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Surface(color = Color.Black, modifier = Modifier.fillMaxSize()) {
                Box(modifier = Modifier.fillMaxSize()) {
                    AsyncImage(
                        model = GeneratedImageStore.imageFileFor(context, rec),
                        contentDescription = rec.positivePrompt,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxSize()
                            .pointerInput(rec.id) {
                                detectTransformGestures { _, pan, zoom, _ ->
                                    val ns = (scale * zoom).coerceIn(1f, 4f)
                                    scale = ns
                                    if (ns > 1f) {
                                        offsetX += pan.x
                                        offsetY += pan.y
                                    } else {
                                        offsetX = 0f
                                        offsetY = 0f
                                    }
                                }
                            }
                            .graphicsLayer(
                                scaleX = scale,
                                scaleY = scale,
                                translationX = offsetX,
                                translationY = offsetY
                            )
                    )
                    IconButton(
                        onClick = { zoomRecord = null },
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(16.dp)
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.6f))
                    ) {
                        Icon(Icons.Default.Close, contentDescription = "Cerrar zoom", tint = Color.White)
                    }
                }
            }
        }
    }
}
