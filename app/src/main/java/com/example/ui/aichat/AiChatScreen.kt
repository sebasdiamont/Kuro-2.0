package com.example.ui.aichat

import android.net.Uri
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.example.data.aichat.AI_CHAT_PROVIDER_ON_DEVICE_ID
import com.example.data.aichat.AiChatAppearance
import com.example.data.aichat.AiChatCharacter
import com.example.data.aichat.AiChatConversationSummary
import com.example.data.aichat.AiChatMessage
import com.example.data.aichat.AiChatPromptBuilder
import com.example.data.aichat.AiChatProviderFormat
import com.example.data.model.TranslationProviderProfile
import com.example.ui.theme.KuroMonoFont
import com.example.ui.theme.LocalKuroColors
import com.example.ui.theme.parseHexColor
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File
import kotlin.math.roundToInt

@Composable
fun AiChatScreen(
    aiChatViewModel: AiChatViewModel,
    translationProviders: List<TranslationProviderProfile>,
    modifier: Modifier = Modifier
) {
    val state by aiChatViewModel.uiState.collectAsStateWithLifecycle()
    val kuro = LocalKuroColors.current
    val effective = state.effectiveConfig
    val appearance = effective.appearance
    val activeCharacter = state.activeCharacter
    val activeConversation = state.activeConversation
    val activeStreaming = state.activeStreaming
    val isGenerating = activeStreaming != null

    var drawerOpen by remember { mutableStateOf(false) }
    var composerText by remember { mutableStateOf("") }
    var editingCharacter by remember { mutableStateOf<AiChatCharacter?>(null) }
    var creatingCharacter by remember { mutableStateOf(false) }
    var showCharacterSettings by remember { mutableStateOf(false) }
    var showChatModelsSheet by remember { mutableStateOf(false) }
    var showPromptInspector by remember { mutableStateOf(false) }
    var showGeneralSettings by remember { mutableStateOf(false) }
    var generalSettingsInitialTab by remember { mutableStateOf(0) }
    var editingMessage by remember { mutableStateOf<AiChatMessage?>(null) }
    var renamingConversation by remember { mutableStateOf<AiChatConversationSummary?>(null) }
    var selectedMessageId by remember { mutableStateOf<String?>(null) }

    val importCharacterLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) aiChatViewModel.importCharacterFromUri(uri)
    }

    val listState = rememberLazyListState()
    val coroutineScope = rememberCoroutineScope()
    val messages = activeConversation?.messages.orEmpty()
    val messageCount = messages.size
    val streamingLen = activeStreaming?.partialText?.length ?: 0
    val lastMsgIsError = messages.lastOrNull()?.isError == true

    val showScrollToBottom by remember {
        derivedStateOf {
            val total = listState.layoutInfo.totalItemsCount
            val lastVisible = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            total > 0 && lastVisible < total - 2
        }
    }

    LaunchedEffect(activeConversation?.id, messageCount, streamingLen, appearance.autoScroll) {
        if (appearance.autoScroll) {
            val totalItems = messageCount + (if (activeStreaming != null) 1 else 0)
            if (totalItems > 0) {
                listState.scrollToItem(totalItems - 1)
            }
        }
    }

    BackHandler(enabled = drawerOpen) {
        drawerOpen = false
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(kuro.bgBase)
    ) {
        // Optional user background image behind the conversation
        val bgPath = appearance.backgroundImagePath
        val hasBg = remember(bgPath) { !bgPath.isNullOrBlank() && File(bgPath).exists() }
        if (hasBg) {
            val bgModifier = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && appearance.backgroundBlurDp > 0.5f) {
                Modifier
                    .fillMaxSize()
                    .alpha(appearance.backgroundOpacity)
                    .blur(appearance.backgroundBlurDp.dp)
            } else {
                Modifier
                    .fillMaxSize()
                    .alpha(appearance.backgroundOpacity)
            }
            AsyncImage(
                model = File(bgPath!!),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = bgModifier
            )
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S && appearance.backgroundBlurDp > 0.5f) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(kuro.bgBase.copy(alpha = (appearance.backgroundBlurDp / 24f) * 0.5f))
                )
            }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(kuro.bgBase.copy(alpha = 0.28f))
            )
        }

        // Main ultra-clean conversation layout
        Column(modifier = Modifier.fillMaxSize()) {
            // Minimal, calm single-line chat header
            Surface(
                color = kuro.bgBase.copy(alpha = if (hasBg) 0.78f else 0.96f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(58.dp)
                            .padding(horizontal = 6.dp)
                    ) {
                        IconButton(
                            onClick = { drawerOpen = true },
                            modifier = Modifier.size(40.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Menu,
                                contentDescription = "Abrir personajes",
                                tint = kuro.textSecondary,
                                modifier = Modifier.size(22.dp)
                            )
                        }

                        if (activeCharacter != null) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable { showChatModelsSheet = true }
                                    .padding(horizontal = 4.dp, vertical = 4.dp)
                            ) {
                                CharacterAvatarBadge(
                                    name = activeCharacter.name,
                                    avatarPath = activeCharacter.avatarPath,
                                    size = 34.dp,
                                    highlightBorder = isGenerating
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = activeCharacter.name,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = kuro.textPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    val statusSubtitle = when {
                                        isGenerating && state.isLoadingLocalModel && activeStreaming?.partialText.isNullOrEmpty() ->
                                            "Cargando modelo local…"
                                        isGenerating -> "Escribiendo…"
                                        else -> state.activeChatModelDisplayLabel
                                    }
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                                    ) {
                                        Text(
                                            text = statusSubtitle,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (isGenerating) kuro.accentSecondary else kuro.textMuted,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f, fill = false)
                                        )
                                        if (!isGenerating) {
                                            Icon(
                                                imageVector = Icons.Default.ExpandMore,
                                                contentDescription = "Cambiar modelo",
                                                tint = kuro.textMuted.copy(alpha = 0.7f),
                                                modifier = Modifier.size(13.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        } else {
                            Text(
                                text = "Conversación IA",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = kuro.textPrimary,
                                modifier = Modifier.weight(1f)
                            )
                        }

                        if (activeCharacter != null) {
                            IconButton(
                                onClick = { aiChatViewModel.startNewConversation(activeCharacter.id) },
                                modifier = Modifier.size(38.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Add,
                                    contentDescription = "Nueva conversación",
                                    tint = kuro.textSecondary,
                                    modifier = Modifier.size(21.dp)
                                )
                            }
                            IconButton(
                                onClick = { showCharacterSettings = true },
                                modifier = Modifier.size(38.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Tune,
                                    contentDescription = "Ajustes",
                                    tint = kuro.textSecondary,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                    HorizontalDivider(color = kuro.border.copy(alpha = 0.45f))
                }
            }

            // Quiet single-strip notice (only setup needed OR transient error/status — never double-stacked noise)
            val needsSetup = state.activeLocalModelMissing ||
                state.activeProviderMissingUrl ||
                state.activeProviderMissingModel ||
                state.activeProviderMissingKey
            val transientText = state.errorMessage ?: state.statusMessage
            val showSetupStrip = state.isLoaded && needsSetup && transientText.isNullOrBlank()
            AnimatedVisibility(visible = showSetupStrip || !transientText.isNullOrBlank()) {
                val isErr = state.errorMessage != null
                val accentTint = when {
                    isErr -> kuro.danger
                    showSetupStrip -> kuro.warning
                    else -> kuro.accentSecondary
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(accentTint.copy(alpha = 0.10f))
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                ) {
                    if (isErr || showSetupStrip) {
                        Icon(
                            imageVector = Icons.Default.Warning,
                            contentDescription = null,
                            tint = accentTint,
                            modifier = Modifier.size(15.dp)
                        )
                    }
                    val stripCopy = if (!transientText.isNullOrBlank()) {
                        transientText
                    } else {
                        when {
                            state.activeLocalModelMissing -> "Elige o descarga un modelo local para chatear."
                            state.activeProviderMissingUrl -> "Falta la URL base de «${effective.provider.name}»."
                            state.activeProviderMissingModel -> "Indica un modelo para «${effective.provider.name}»."
                            else -> "Añade tu clave API de «${effective.provider.name}»."
                        }
                    }
                    Text(
                        text = stripCopy,
                        style = MaterialTheme.typography.labelSmall,
                        color = kuro.textPrimary,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    if (showSetupStrip) {
                        Text(
                            text = if (state.activeLocalModelMissing) "Modelos" else "Configurar",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = kuro.accentSecondary,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable {
                                    generalSettingsInitialTab = if (state.activeLocalModelMissing) 1 else 2
                                    showGeneralSettings = true
                                }
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    } else {
                        IconButton(
                            onClick = aiChatViewModel::clearBanners,
                            modifier = Modifier.size(24.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "Cerrar",
                                tint = kuro.textMuted,
                                modifier = Modifier.size(14.dp)
                            )
                        }
                    }
                }
            }

            // Message feed or sleek empty state
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                if (activeCharacter == null) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(32.dp)
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(64.dp)
                                    .clip(CircleShape)
                                    .background(kuro.accentSubtle)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.AutoAwesome,
                                    contentDescription = null,
                                    tint = kuro.accentSecondary,
                                    modifier = Modifier.size(30.dp)
                                )
                            }
                            Text(
                                text = "Empieza una conversación",
                                style = MaterialTheme.typography.titleMedium,
                                color = kuro.textPrimary,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = "Crea un personaje o importa uno para chatear con modelos en la nube o locales.",
                                style = MaterialTheme.typography.bodySmall,
                                color = kuro.textMuted
                            )
                            Spacer(Modifier.height(4.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Button(
                                    onClick = { creatingCharacter = true },
                                    shape = RoundedCornerShape(14.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = kuro.accent)
                                ) {
                                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Crear personaje")
                                }
                                OutlinedButton(
                                    onClick = { aiChatViewModel.openImportCharacterSheet() },
                                    shape = RoundedCornerShape(14.dp)
                                ) {
                                    Text("Importar")
                                }
                            }
                        }
                    }
                } else {
                    val lastAssistantId = remember(messages) {
                        messages.lastOrNull { it.role == "assistant" && !it.isGreeting && !it.isError }?.id
                    }
                    val characterGreetings = remember(
                        activeCharacter.id,
                        activeCharacter.firstMessage,
                        activeCharacter.alternateGreetings
                    ) {
                        activeCharacter.allGreetings()
                    }
                    val hasUserMessage = remember(messages) { messages.any { it.role == "user" } }

                    LazyColumn(
                        state = listState,
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        val currentTxModelKey = "${effective.translationProvider.id}:${effective.translationModelId}"
                        itemsIndexed(messages, key = { _, m -> m.id }) { index, msg ->
                            val isSelected = selectedMessageId == msg.id
                            val isLastAssistant = msg.id == lastAssistantId
                            val isGreetingMsg = msg.isGreeting ||
                                (index == 0 && msg.role == "assistant" && !msg.isError && msg.editedAtMs == null && !hasUserMessage && characterGreetings.size > 1)
                            val effectiveSwipes = if (isGreetingMsg && msg.swipes.isEmpty() && characterGreetings.isNotEmpty()) {
                                characterGreetings
                            } else {
                                msg.resolvedSwipes
                            }
                            val effectiveSwipeIndex = msg.activeSwipeIndex.coerceIn(0, effectiveSwipes.lastIndex.coerceAtLeast(0))
                            val canRegen = !isGenerating && msg.role == "assistant" && !isGreetingMsg
                            val canContinue = !isGenerating && msg.role == "assistant" && !msg.isError && isLastAssistant

                            AiChatMessageBubble(
                                message = msg,
                                character = activeCharacter,
                                userName = state.effectiveUserName,
                                appearance = appearance,
                                showActions = isSelected || msg.isError || (isLastAssistant && !isGenerating),
                                isGenerating = isGenerating,
                                isGreetingMessage = isGreetingMsg,
                                swipeList = effectiveSwipes,
                                swipeIndex = effectiveSwipeIndex,
                                canRegenerate = canRegen,
                                canContinue = canContinue,
                                translation = state.translationsByMessageId[msg.id],
                                currentTxModelKey = currentTxModelKey,
                                onToggleActions = {
                                    selectedMessageId = if (isSelected) null else msg.id
                                },
                                onLongPressActions = {
                                    selectedMessageId = msg.id
                                },
                                onTranslate = { aiChatViewModel.translateMessage(msg.id) },
                                onRetranslate = { aiChatViewModel.translateMessage(msg.id, forceRetranslate = true) },
                                onToggleTranslationVisible = { aiChatViewModel.toggleMessageTranslationVisibility(msg.id) },
                                onDismissTranslation = { aiChatViewModel.dismissMessageTranslation(msg.id) },
                                onEdit = { editingMessage = msg },
                                onRegenerate = { aiChatViewModel.regenerateLastAssistantMessage(msg.id) },
                                onContinue = { aiChatViewModel.continueLastAssistantMessage(msg.id) },
                                onRetryError = { aiChatViewModel.retryFailedTurn(msg.id) },
                                onSwipePrev = {
                                    aiChatViewModel.switchMessageSwipe(
                                        messageId = msg.id,
                                        delta = -1,
                                        syncSwipes = if (isGreetingMsg) effectiveSwipes else null
                                    )
                                },
                                onSwipeNext = {
                                    aiChatViewModel.switchMessageSwipe(
                                        messageId = msg.id,
                                        delta = +1,
                                        syncSwipes = if (isGreetingMsg) effectiveSwipes else null
                                    )
                                },
                                onDelete = { aiChatViewModel.deleteMessage(msg.id) }
                            )
                        }

                        if (activeStreaming != null) {
                            item(key = "streaming_${activeStreaming.conversationId}") {
                                AiChatStreamingBubble(
                                    streaming = activeStreaming,
                                    character = activeCharacter,
                                    appearance = appearance,
                                    isLoadingModel = state.isLoadingLocalModel
                                )
                            }
                        }
                    }

                    // Clean floating jump-to-bottom button
                    androidx.compose.animation.AnimatedVisibility(
                        visible = showScrollToBottom,
                        enter = fadeIn(),
                        exit = fadeOut(),
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(end = 16.dp, bottom = 12.dp)
                    ) {
                        Surface(
                            color = kuro.bgElevated.copy(alpha = 0.94f),
                            shadowElevation = 6.dp,
                            shape = CircleShape,
                            modifier = Modifier
                                .size(38.dp)
                                .border(1.dp, kuro.border.copy(alpha = 0.6f), CircleShape)
                                .clip(CircleShape)
                                .clickable {
                                    coroutineScope.launch {
                                        val total = messageCount + (if (activeStreaming != null) 1 else 0)
                                        if (total > 0) listState.animateScrollToItem(total - 1)
                                    }
                                }
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Default.KeyboardArrowDown,
                                    contentDescription = "Ir al final",
                                    tint = kuro.textPrimary,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                }
            }

            // Sleek, uncluttered floating pill composer
            if (activeCharacter != null) {
                var composerMenuOpen by remember { mutableStateOf(false) }
                var personaSubmenuOpen by remember { mutableStateOf(false) }
                val activePersona = state.activePersona
                val defaultPersona = state.globalConfig.defaultPersonaId?.let { defId ->
                    state.globalConfig.personas.firstOrNull { it.id == defId }
                }
                val liveInspection = remember(
                    activeCharacter,
                    activeConversation,
                    state.globalConfig,
                    composerText
                ) {
                    state.inspectPrompt(composerText.takeIf { it.isNotBlank() })
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(kuro.bgBase.copy(alpha = if (hasBg) 0.72f else 0.96f))
                        .padding(start = 12.dp, end = 12.dp, top = 6.dp, bottom = 10.dp)
                ) {
                    if (liveInspection?.exceedsLimit == true) {
                        Text(
                            text = "Límite de contexto excedido (~${liveInspection.totalInputTokens} tok). Toca para ajustar.",
                            style = MaterialTheme.typography.labelSmall,
                            color = kuro.danger,
                            modifier = Modifier
                                .padding(start = 14.dp, bottom = 6.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { showPromptInspector = true }
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }

                    Surface(
                        color = kuro.bgSurface.copy(alpha = 0.95f),
                        shape = RoundedCornerShape(26.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(
                                width = 1.dp,
                                color = if (isGenerating) kuro.accent.copy(alpha = 0.4f) else kuro.border.copy(alpha = 0.7f),
                                shape = RoundedCornerShape(26.dp)
                            )
                    ) {
                        Row(
                            verticalAlignment = Alignment.Bottom,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 6.dp, end = 6.dp, top = 6.dp, bottom = 6.dp)
                        ) {
                            // Subtle compact tools menu inside the composer (replaces heavy chip row)
                            Box {
                                IconButton(
                                    onClick = { composerMenuOpen = true },
                                    modifier = Modifier.size(40.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.MoreHoriz,
                                        contentDescription = "Opciones del mensaje",
                                        tint = kuro.textSecondary,
                                        modifier = Modifier.size(22.dp)
                                    )
                                }

                                DropdownMenu(
                                    expanded = composerMenuOpen,
                                    onDismissRequest = {
                                        composerMenuOpen = false
                                        personaSubmenuOpen = false
                                    },
                                    containerColor = kuro.bgElevated,
                                    modifier = Modifier.widthIn(min = 230.dp, max = 300.dp)
                                ) {
                                    if (!personaSubmenuOpen) {
                                        DropdownMenuItem(
                                            text = {
                                                Column {
                                                    Text(
                                                        text = "Persona",
                                                        style = MaterialTheme.typography.bodySmall,
                                                        fontWeight = FontWeight.SemiBold,
                                                        color = kuro.textPrimary
                                                    )
                                                    Text(
                                                        text = activePersona?.name ?: state.globalConfig.userDisplayName,
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = kuro.textMuted,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                }
                                            },
                                            leadingIcon = {
                                                Icon(Icons.Default.Person, contentDescription = null, tint = kuro.accentSecondary, modifier = Modifier.size(18.dp))
                                            },
                                            trailingIcon = {
                                                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = kuro.textMuted, modifier = Modifier.size(18.dp))
                                            },
                                            onClick = { personaSubmenuOpen = true }
                                        )
                                        if (liveInspection != null) {
                                            val limitLabel = liveInspection.totalContextLimitTokens?.let { " / $it" }.orEmpty()
                                            DropdownMenuItem(
                                                text = {
                                                    Column {
                                                        Text(
                                                            text = "Inspector de contexto",
                                                            style = MaterialTheme.typography.bodySmall,
                                                            fontWeight = FontWeight.SemiBold,
                                                            color = kuro.textPrimary
                                                        )
                                                        Text(
                                                            text = "~${liveInspection.totalInputTokens}$limitLabel tokens",
                                                            style = MaterialTheme.typography.labelSmall,
                                                            fontFamily = KuroMonoFont,
                                                            color = if (liveInspection.exceedsLimit) kuro.danger else kuro.textMuted
                                                        )
                                                    }
                                                },
                                                leadingIcon = {
                                                    Icon(Icons.Default.Visibility, contentDescription = null, tint = kuro.textSecondary, modifier = Modifier.size(18.dp))
                                                },
                                                onClick = {
                                                    composerMenuOpen = false
                                                    showPromptInspector = true
                                                }
                                            )
                                        }
                                        DropdownMenuItem(
                                            text = {
                                                Text(
                                                    text = "Cambiar modelo",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = kuro.textPrimary
                                                )
                                            },
                                            leadingIcon = {
                                                Icon(Icons.Default.Memory, contentDescription = null, tint = kuro.textSecondary, modifier = Modifier.size(18.dp))
                                            },
                                            onClick = {
                                                composerMenuOpen = false
                                                showChatModelsSheet = true
                                            }
                                        )
                                        if (!isGenerating) {
                                            HorizontalDivider(color = kuro.border.copy(alpha = 0.6f))
                                            DropdownMenuItem(
                                                text = {
                                                    Text(
                                                        text = if (lastMsgIsError) "Reintentar último mensaje" else "Enviar vacío (continuar)",
                                                        style = MaterialTheme.typography.bodySmall,
                                                        fontWeight = FontWeight.SemiBold,
                                                        color = kuro.accentSecondary
                                                    )
                                                },
                                                leadingIcon = {
                                                    Icon(
                                                        imageVector = if (lastMsgIsError) Icons.Default.Refresh else Icons.Default.FastForward,
                                                        contentDescription = null,
                                                        tint = kuro.accentSecondary,
                                                        modifier = Modifier.size(18.dp)
                                                    )
                                                },
                                                onClick = {
                                                    composerMenuOpen = false
                                                    aiChatViewModel.sendMessage("", allowEmpty = true)
                                                }
                                            )
                                        }
                                    } else {
                                        DropdownMenuItem(
                                            text = {
                                                Text(
                                                    text = "Volver",
                                                    style = MaterialTheme.typography.labelMedium,
                                                    color = kuro.textSecondary
                                                )
                                            },
                                            leadingIcon = {
                                                Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = null, tint = kuro.textSecondary, modifier = Modifier.size(18.dp))
                                            },
                                            onClick = { personaSubmenuOpen = false }
                                        )
                                        HorizontalDivider(color = kuro.border.copy(alpha = 0.6f))
                                        DropdownMenuItem(
                                            text = {
                                                Text(
                                                    text = "Solo nombre (${state.globalConfig.userDisplayName})",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = kuro.textPrimary
                                                )
                                            },
                                            leadingIcon = {
                                                if (activePersona == null) {
                                                    Icon(Icons.Default.Check, contentDescription = null, tint = kuro.accentSecondary, modifier = Modifier.size(16.dp))
                                                }
                                            },
                                            onClick = {
                                                composerMenuOpen = false
                                                personaSubmenuOpen = false
                                                aiChatViewModel.selectConversationPersona("")
                                            }
                                        )
                                        if (defaultPersona != null) {
                                            DropdownMenuItem(
                                                text = {
                                                    Text(
                                                        text = "Predeterminada (${defaultPersona.name})",
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = kuro.accentSecondary,
                                                        fontWeight = FontWeight.SemiBold
                                                    )
                                                },
                                                leadingIcon = {
                                                    if (activeConversation?.activePersonaId == null) {
                                                        Icon(Icons.Default.Check, contentDescription = null, tint = kuro.accentSecondary, modifier = Modifier.size(16.dp))
                                                    }
                                                },
                                                onClick = {
                                                    composerMenuOpen = false
                                                    personaSubmenuOpen = false
                                                    aiChatViewModel.selectConversationPersona(null)
                                                }
                                            )
                                        }
                                        state.globalConfig.personas.forEach { persona ->
                                            val isChosen = activePersona?.id == persona.id
                                            DropdownMenuItem(
                                                text = {
                                                    Text(
                                                        text = persona.name,
                                                        style = MaterialTheme.typography.bodySmall,
                                                        fontWeight = if (isChosen) FontWeight.Bold else FontWeight.Normal,
                                                        color = kuro.textPrimary,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                },
                                                leadingIcon = {
                                                    if (isChosen) {
                                                        Icon(Icons.Default.Check, contentDescription = null, tint = kuro.accentSecondary, modifier = Modifier.size(16.dp))
                                                    }
                                                },
                                                onClick = {
                                                    composerMenuOpen = false
                                                    personaSubmenuOpen = false
                                                    aiChatViewModel.selectConversationPersona(persona.id)
                                                }
                                            )
                                        }
                                        HorizontalDivider(color = kuro.border.copy(alpha = 0.6f))
                                        DropdownMenuItem(
                                            text = {
                                                Text(
                                                    text = "Gestionar personas…",
                                                    style = MaterialTheme.typography.labelMedium,
                                                    color = kuro.accentSecondary,
                                                    fontWeight = FontWeight.SemiBold
                                                )
                                            },
                                            onClick = {
                                                composerMenuOpen = false
                                                personaSubmenuOpen = false
                                                generalSettingsInitialTab = 3
                                                showGeneralSettings = true
                                            }
                                        )
                                    }
                                }
                            }

                            // Clean borderless auto-growing input
                            Box(
                                contentAlignment = Alignment.CenterStart,
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 40.dp, max = 140.dp)
                                    .padding(horizontal = 4.dp, vertical = 9.dp)
                            ) {
                                if (composerText.isEmpty()) {
                                    Text(
                                        text = when {
                                            lastMsgIsError -> "Escribe o pulsa reintentar…"
                                            else -> "Mensaje a ${activeCharacter.name}…"
                                        },
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = kuro.textMuted,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                BasicTextField(
                                    value = composerText,
                                    onValueChange = { composerText = it },
                                    textStyle = TextStyle(
                                        color = kuro.textPrimary,
                                        fontSize = 15.sp,
                                        lineHeight = 21.sp
                                    ),
                                    cursorBrush = SolidColor(kuro.accent),
                                    maxLines = 6,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }

                            // Smart primary action: Stop / Send / Retry / Empty-Continue
                            if (isGenerating) {
                                Surface(
                                    color = kuro.danger,
                                    shape = CircleShape,
                                    modifier = Modifier
                                        .size(40.dp)
                                        .clip(CircleShape)
                                        .clickable { aiChatViewModel.stopGeneration(activeConversation?.id) }
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = Icons.Default.Stop,
                                            contentDescription = "Detener respuesta",
                                            tint = Color.White,
                                            modifier = Modifier.size(19.dp)
                                        )
                                    }
                                }
                            } else {
                                val hasText = composerText.isNotBlank()
                                val actionBg = when {
                                    hasText -> kuro.accent
                                    lastMsgIsError -> kuro.danger.copy(alpha = 0.85f)
                                    else -> kuro.bgElevated
                                }
                                val actionTint = when {
                                    hasText || lastMsgIsError -> Color.White
                                    else -> kuro.accentSecondary
                                }
                                Surface(
                                    color = actionBg,
                                    shape = CircleShape,
                                    modifier = Modifier
                                        .size(40.dp)
                                        .clip(CircleShape)
                                        .clickable {
                                            val payload = composerText
                                            composerText = ""
                                            aiChatViewModel.sendMessage(payload, allowEmpty = true)
                                        }
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = if (!hasText && lastMsgIsError) {
                                                Icons.Default.Refresh
                                            } else {
                                                Icons.AutoMirrored.Filled.Send
                                            },
                                            contentDescription = when {
                                                hasText -> "Enviar mensaje"
                                                lastMsgIsError -> "Reintentar"
                                                else -> "Enviar vacío / continuar"
                                            },
                                            tint = actionTint,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Partial slide-in left drawer (keeps chat partially visible behind scrim, never resets state)
        AiChatCharactersDrawerOverlay(
            isOpen = drawerOpen,
            state = state,
            onDismiss = { drawerOpen = false },
            onSelectCharacter = { id ->
                aiChatViewModel.selectCharacter(id)
                drawerOpen = false
            },
            onCreateCharacter = {
                drawerOpen = false
                creatingCharacter = true
            },
            onEditCharacter = { ch ->
                drawerOpen = false
                editingCharacter = ch
            },
            onImportCharacter = {
                drawerOpen = false
                aiChatViewModel.openImportCharacterSheet()
            },
            onNewConversation = { charId ->
                aiChatViewModel.startNewConversation(charId)
                drawerOpen = false
            },
            onSelectConversation = { charId, convId ->
                aiChatViewModel.selectConversation(charId, convId)
                drawerOpen = false
            },
            onRenameConversation = { summary -> renamingConversation = summary },
            onDeleteConversation = { convId -> aiChatViewModel.deleteConversation(convId) },
            onOpenGeneralSettings = {
                drawerOpen = false
                generalSettingsInitialTab = 0
                showGeneralSettings = true
            }
        )
    }

    // Create / Edit character modal
    if (creatingCharacter || editingCharacter != null) {
        AiChatCharacterEditorSheet(
            initialCharacter = editingCharacter,
            onDismiss = {
                creatingCharacter = false
                editingCharacter = null
            },
            onSave = { updated, avatarUri, removeAvatar ->
                aiChatViewModel.saveCharacter(updated, avatarUri, removeAvatar)
                creatingCharacter = false
                editingCharacter = null
            },
            onDelete = { charId ->
                aiChatViewModel.deleteCharacter(charId)
                editingCharacter = null
            },
            onExportToUri = { ch, uri ->
                aiChatViewModel.exportCharacterToUri(ch, uri)
            }
        )
    }

    // Quick dual picker for Message model & Translation model right in the chat zone
    if (showChatModelsSheet && activeCharacter != null) {
        AiChatQuickModelsSheet(
            state = state,
            aiChatViewModel = aiChatViewModel,
            onDismiss = { showChatModelsSheet = false },
            onManageLocalModels = {
                showChatModelsSheet = false
                generalSettingsInitialTab = 1
                showGeneralSettings = true
            },
            onManageProviders = {
                showChatModelsSheet = false
                generalSettingsInitialTab = 2
                showGeneralSettings = true
            }
        )
    }

    // App-wide chat settings sheet
    if (showCharacterSettings && activeCharacter != null) {
        AiChatCharacterSettingsSheet(
            state = state,
            aiChatViewModel = aiChatViewModel,
            onDismiss = { showCharacterSettings = false },
            onOpenGeneralProviders = {
                showCharacterSettings = false
                generalSettingsInitialTab = 2
                showGeneralSettings = true
            },
            onOpenLocalModels = {
                showCharacterSettings = false
                generalSettingsInitialTab = 1
                showGeneralSettings = true
            },
            onOpenPromptInspector = {
                showCharacterSettings = false
                showPromptInspector = true
            }
        )
    }

    // Live transparency & control over what is sent to the bot
    if (showPromptInspector && activeCharacter != null) {
        AiChatPromptInspectorSheet(
            state = state,
            draftMessage = composerText,
            aiChatViewModel = aiChatViewModel,
            onDismiss = { showPromptInspector = false }
        )
    }

    // General AI Chat module settings sheet (drawer gear button)
    if (showGeneralSettings) {
        AiChatGeneralSettingsSheet(
            state = state,
            aiChatViewModel = aiChatViewModel,
            translationProviders = translationProviders,
            onImportCharacter = {
                showGeneralSettings = false
                aiChatViewModel.openImportCharacterSheet()
            },
            onDismiss = { showGeneralSettings = false },
            initialTab = generalSettingsInitialTab
        )
    }

    // Unified tabbed Import Character sheet (Con enlace vs Con JSON / PNG)
    if (state.showImportCharacterSheet) {
        AiChatImportCharacterSheet(
            state = state,
            onDismiss = { aiChatViewModel.dismissImportCharacterSheet() },
            onPickJsonFile = { importCharacterLauncher.launch(arrayOf("application/json", "image/png", "*/*")) },
            onImportRawJson = { raw -> aiChatViewModel.importCharacterFromRawJson(raw) },
            onImportFromUrl = { url -> aiChatViewModel.importCharacterFromUrl(url) }
        )
    }

    // Interactive browser verification dialog when Cloudflare/age-gate blocks hidden link scraping
    state.pendingLinkVerificationUrl?.let { verifyUrl ->
        AiChatInteractiveLinkImportDialog(
            url = verifyUrl,
            reason = state.pendingLinkVerificationReason,
            onCancel = { aiChatViewModel.cancelPendingLinkVerification() },
            onExtracted = { result -> aiChatViewModel.completeLinkImportResult(result) }
        )
    }

    // Edit message dialog
    editingMessage?.let { msg ->
        var draft by remember(msg.id) { mutableStateOf(msg.content) }
        AlertDialog(
            onDismissRequest = { editingMessage = null },
            containerColor = kuro.bgElevated,
            title = { Text("Editar mensaje", color = kuro.textPrimary) },
            text = {
                OutlinedTextField(
                    value = draft,
                    onValueChange = { draft = it },
                    minLines = 3,
                    maxLines = 8,
                    colors = kuroTextFieldColors(kuro),
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        aiChatViewModel.editMessage(msg.id, draft)
                        editingMessage = null
                    },
                    enabled = draft.isNotBlank(),
                    colors = ButtonDefaults.buttonColors(containerColor = kuro.accent)
                ) { Text("Guardar") }
            },
            dismissButton = {
                TextButton(onClick = { editingMessage = null }) {
                    Text("Cancelar", color = kuro.textSecondary)
                }
            }
        )
    }

    // Rename conversation dialog
    renamingConversation?.let { summary ->
        var draftTitle by remember(summary.id) { mutableStateOf(summary.title) }
        AlertDialog(
            onDismissRequest = { renamingConversation = null },
            containerColor = kuro.bgElevated,
            title = { Text("Renombrar conversación", color = kuro.textPrimary) },
            text = {
                OutlinedTextField(
                    value = draftTitle,
                    onValueChange = { draftTitle = it.take(80) },
                    singleLine = true,
                    colors = kuroTextFieldColors(kuro),
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        aiChatViewModel.renameConversation(summary.id, draftTitle)
                        renamingConversation = null
                    },
                    enabled = draftTitle.isNotBlank(),
                    colors = ButtonDefaults.buttonColors(containerColor = kuro.accent)
                ) { Text("Guardar") }
            },
            dismissButton = {
                TextButton(onClick = { renamingConversation = null }) {
                    Text("Cancelar", color = kuro.textSecondary)
                }
            }
        )
    }
}

@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
private fun AiChatMessageBubble(
    message: AiChatMessage,
    character: AiChatCharacter,
    userName: String,
    appearance: AiChatAppearance,
    showActions: Boolean,
    isGenerating: Boolean,
    isGreetingMessage: Boolean,
    swipeList: List<String>,
    swipeIndex: Int,
    canRegenerate: Boolean,
    canContinue: Boolean,
    translation: AiChatMessageTranslation?,
    currentTxModelKey: String,
    onToggleActions: () -> Unit,
    onLongPressActions: () -> Unit,
    onTranslate: () -> Unit,
    onRetranslate: () -> Unit,
    onToggleTranslationVisible: () -> Unit,
    onDismissTranslation: () -> Unit,
    onEdit: () -> Unit,
    onRegenerate: () -> Unit,
    onContinue: () -> Unit,
    onRetryError: () -> Unit,
    onSwipePrev: () -> Unit,
    onSwipeNext: () -> Unit,
    onDelete: () -> Unit
) {
    val kuro = LocalKuroColors.current
    val isUser = message.role == "user"
    @Suppress("DEPRECATION")
    val clipboard = LocalClipboardManager.current
    val haptic = LocalHapticFeedback.current
    var copiedFeedback by remember(message.id) { mutableStateOf(false) }

    LaunchedEffect(copiedFeedback) {
        if (copiedFeedback) {
            delay(1400L)
            copiedFeedback = false
        }
    }

    val activeRawText = swipeList.getOrNull(swipeIndex) ?: message.content
    val renderedText = remember(activeRawText, character.name, userName) {
        AiChatPromptBuilder.replacePlaceholders(activeRawText, character.name, userName)
    }

    val bubbleShape = if (isUser) {
        RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp, bottomStart = 20.dp, bottomEnd = 6.dp)
    } else {
        RoundedCornerShape(topStart = 6.dp, topEnd = 20.dp, bottomStart = 20.dp, bottomEnd = 20.dp)
    }

    val bubbleColor = when {
        message.isError -> kuro.danger.copy(alpha = 0.11f)
        isUser -> parseHexColor(appearance.userBubbleHex, kuro.accentSubtle).copy(alpha = 0.96f)
        else -> parseHexColor(appearance.assistantBubbleHex, kuro.bgSurface).copy(alpha = 0.92f)
    }

    Column(
        horizontalAlignment = if (isUser) Alignment.End else Alignment.Start,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxWidth(if (isUser) 0.84f else 0.96f)
        ) {
            if (!isUser) {
                CharacterAvatarBadge(
                    name = character.name,
                    avatarPath = character.avatarPath,
                    size = 28.dp,
                    modifier = Modifier.padding(top = 2.dp)
                )
            }
            Column(
                horizontalAlignment = if (isUser) Alignment.End else Alignment.Start,
                modifier = Modifier.weight(1f, fill = !isUser)
            ) {
                if (!isUser) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.padding(start = 2.dp, bottom = 3.dp)
                    ) {
                        Text(
                            text = character.name,
                            style = MaterialTheme.typography.labelSmall,
                            color = kuro.textSecondary,
                            fontWeight = FontWeight.SemiBold
                        )
                        if (message.editedAtMs != null) {
                            Text(
                                text = "· editado",
                                style = MaterialTheme.typography.labelSmall,
                                fontStyle = FontStyle.Italic,
                                color = kuro.textMuted
                            )
                        }
                    }
                }

                // Airy borderless bubble (subtle border only on error cards)
                Surface(
                    color = bubbleColor,
                    shape = bubbleShape,
                    modifier = Modifier
                        .then(
                            if (message.isError) {
                                Modifier.border(1.dp, kuro.danger.copy(alpha = 0.35f), bubbleShape)
                            } else {
                                Modifier
                            }
                        )
                        .clip(bubbleShape)
                        .combinedClickable(
                            onClick = { onToggleActions() },
                            onLongClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                onLongPressActions()
                            }
                        )
                ) {
                    if (message.isError) {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.Top,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Warning,
                                    contentDescription = null,
                                    tint = kuro.danger,
                                    modifier = Modifier.size(16.dp).padding(top = 1.dp)
                                )
                                Text(
                                    text = renderedText,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = kuro.textPrimary,
                                    lineHeight = 19.sp
                                )
                            }
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Surface(
                                    color = kuro.accent.copy(alpha = 0.22f),
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(10.dp))
                                        .clickable(enabled = !isGenerating) { onRetryError() }
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Refresh,
                                            contentDescription = null,
                                            tint = kuro.accentSecondary,
                                            modifier = Modifier.size(14.dp)
                                        )
                                        Text(
                                            text = "Reintentar",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            color = kuro.accentSecondary
                                        )
                                    }
                                }
                                Text(
                                    text = "Descartar",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = kuro.textMuted,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable { onDelete() }
                                        .padding(horizontal = 8.dp, vertical = 6.dp)
                                )
                                Spacer(Modifier.weight(1f))
                                IconButton(
                                    onClick = {
                                        clipboard.setText(AnnotatedString(renderedText))
                                        copiedFeedback = true
                                    },
                                    modifier = Modifier.size(28.dp)
                                ) {
                                    Icon(
                                        imageVector = if (copiedFeedback) Icons.Default.Check else Icons.Default.ContentCopy,
                                        contentDescription = "Copiar error",
                                        tint = if (copiedFeedback) kuro.success else kuro.textMuted,
                                        modifier = Modifier.size(14.dp)
                                    )
                                }
                            }
                        }
                    } else {
                        val hasCachedTranslation = translation != null &&
                            translation.translatedText.isNotBlank() &&
                            translation.error == null
                        val isShowingTranslation = hasCachedTranslation && translation!!.isVisible
                        val displayedText = if (isShowingTranslation) translation!!.translatedText else renderedText

                        Column {
                            AiChatRichMessageContent(
                                text = displayedText,
                                appearance = appearance,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 11.dp)
                            )
                            if (translation?.isLoading == true) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                                    modifier = Modifier.padding(start = 14.dp, end = 14.dp, bottom = 10.dp)
                                ) {
                                    CircularProgressIndicator(
                                        strokeWidth = 2.dp,
                                        color = kuro.accent,
                                        modifier = Modifier.size(12.dp)
                                    )
                                    Text(
                                        text = "Traduciendo…",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = kuro.accentSecondary
                                    )
                                }
                            } else if (translation?.error != null) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(start = 14.dp, end = 14.dp, bottom = 9.dp)
                                ) {
                                    Text(
                                        text = translation.error,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = kuro.danger,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Text(
                                        text = "Cerrar",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = kuro.textSecondary,
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(6.dp))
                                            .clickable { onDismissTranslation() }
                                            .padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                            } else if (hasCachedTranslation) {
                                val matchesCurrentTxModel = translation?.modelKey == currentTxModelKey
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    modifier = Modifier.padding(start = 10.dp, end = 10.dp, bottom = 8.dp)
                                ) {
                                    Text(
                                        text = if (isShowingTranslation) "Traducido · Ver original" else "Original · Ver traducción",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Medium,
                                        color = kuro.accentSecondary,
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(8.dp))
                                            .clickable { onToggleTranslationVisible() }
                                            .padding(horizontal = 6.dp, vertical = 3.dp)
                                    )
                                    if (!matchesCurrentTxModel) {
                                        Text(
                                            text = "Retraducir",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            color = kuro.textMuted,
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(8.dp))
                                                .clickable { onRetranslate() }
                                                .padding(horizontal = 6.dp, vertical = 3.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Single compact row combining version switcher + subtle icon actions (no double clutter!)
                if (!message.isError && (showActions || (isGreetingMessage && swipeList.size > 1) || (!isUser && swipeList.size > 1))) {
                    val hasCachedTranslation = translation != null &&
                        translation.translatedText.isNotBlank() &&
                        translation.error == null
                    val matchesCurrentTxModel = hasCachedTranslation && translation?.modelKey == currentTxModelKey
                    val isShowingTranslation = hasCachedTranslation && translation!!.isVisible
                    val displayedText = if (isShowingTranslation) translation!!.translatedText else renderedText

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                        verticalArrangement = Arrangement.Center,
                        modifier = Modifier.padding(top = 3.dp, start = 2.dp, end = 2.dp)
                    ) {
                        if (!isUser && (swipeList.size > 1 || (isGreetingMessage && swipeList.size > 1))) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(end = 4.dp)
                            ) {
                                IconButton(
                                    onClick = onSwipePrev,
                                    enabled = !isGenerating && swipeIndex > 0,
                                    modifier = Modifier.size(28.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                                        contentDescription = "Versión anterior",
                                        tint = if (!isGenerating && swipeIndex > 0) kuro.textSecondary else kuro.textMuted.copy(alpha = 0.35f),
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                                Text(
                                    text = "${swipeIndex + 1}/${swipeList.size}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = kuro.textMuted,
                                    fontFamily = KuroMonoFont
                                )
                                val canGoRight = !isGenerating && (swipeIndex < swipeList.lastIndex || canRegenerate)
                                IconButton(
                                    onClick = {
                                        if (swipeIndex < swipeList.lastIndex) onSwipeNext() else if (canRegenerate) onRegenerate()
                                    },
                                    enabled = canGoRight,
                                    modifier = Modifier.size(28.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                        contentDescription = if (swipeIndex < swipeList.lastIndex) "Siguiente versión" else "Regenerar",
                                        tint = if (canGoRight) kuro.textSecondary else kuro.textMuted.copy(alpha = 0.35f),
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        }

                        if (showActions) {
                            if (canRegenerate) {
                                IconButton(onClick = onRegenerate, modifier = Modifier.size(30.dp)) {
                                    Icon(
                                        imageVector = Icons.Default.Refresh,
                                        contentDescription = "Regenerar respuesta",
                                        tint = kuro.textSecondary,
                                        modifier = Modifier.size(15.dp)
                                    )
                                }
                            }
                            if (canContinue) {
                                IconButton(onClick = onContinue, modifier = Modifier.size(30.dp)) {
                                    Icon(
                                        imageVector = Icons.Default.FastForward,
                                        contentDescription = "Continuar respuesta",
                                        tint = kuro.textSecondary,
                                        modifier = Modifier.size(15.dp)
                                    )
                                }
                            }
                            IconButton(
                                onClick = {
                                    clipboard.setText(AnnotatedString(displayedText))
                                    copiedFeedback = true
                                },
                                modifier = Modifier.size(30.dp)
                            ) {
                                Icon(
                                    imageVector = if (copiedFeedback) Icons.Default.Check else Icons.Default.ContentCopy,
                                    contentDescription = "Copiar",
                                    tint = if (copiedFeedback) kuro.success else kuro.textMuted,
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                            IconButton(
                                onClick = {
                                    if (matchesCurrentTxModel) onToggleTranslationVisible() else onTranslate()
                                },
                                enabled = translation?.isLoading != true,
                                modifier = Modifier.size(30.dp)
                            ) {
                                if (translation?.isLoading == true) {
                                    CircularProgressIndicator(
                                        strokeWidth = 1.6.dp,
                                        color = kuro.accent,
                                        modifier = Modifier.size(13.dp)
                                    )
                                } else {
                                    Icon(
                                        imageVector = Icons.Default.Translate,
                                        contentDescription = "Traducir",
                                        tint = if (isShowingTranslation) kuro.accentSecondary else kuro.textMuted,
                                        modifier = Modifier.size(14.dp)
                                    )
                                }
                            }
                            IconButton(onClick = onEdit, modifier = Modifier.size(30.dp)) {
                                Icon(Icons.Default.Edit, contentDescription = "Editar", tint = kuro.textMuted, modifier = Modifier.size(14.dp))
                            }
                            IconButton(onClick = onDelete, modifier = Modifier.size(30.dp)) {
                                Icon(Icons.Default.Delete, contentDescription = "Eliminar", tint = kuro.textMuted, modifier = Modifier.size(14.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AiChatStreamingBubble(
    streaming: AiChatStreamingState,
    character: AiChatCharacter,
    appearance: AiChatAppearance,
    isLoadingModel: Boolean = false
) {
    val kuro = LocalKuroColors.current
    val pulse = rememberInfiniteTransition(label = "stream_pulse")
    val dotAlpha by pulse.animateFloat(
        initialValue = 0.28f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(550, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "dot_alpha"
    )
    Row(
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxWidth(0.96f)
    ) {
        CharacterAvatarBadge(
            name = character.name,
            avatarPath = character.avatarPath,
            size = 28.dp,
            highlightBorder = true,
            modifier = Modifier.padding(top = 2.dp)
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = character.name,
                style = MaterialTheme.typography.labelSmall,
                color = kuro.textSecondary,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(start = 2.dp, bottom = 3.dp)
            )
            Surface(
                color = parseHexColor(appearance.assistantBubbleHex, kuro.bgSurface).copy(alpha = 0.94f),
                shape = RoundedCornerShape(topStart = 6.dp, topEnd = 20.dp, bottomStart = 20.dp, bottomEnd = 20.dp)
            ) {
                if (streaming.partialText.isEmpty()) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.padding(horizontal = 15.dp, vertical = 13.dp)
                    ) {
                        repeat(3) { idx ->
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .alpha(((dotAlpha + idx * 0.22f) % 1f).coerceIn(0.25f, 1f))
                                    .clip(CircleShape)
                                    .background(kuro.accentSecondary)
                            )
                        }
                        if (isLoadingModel) {
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = "Cargando modelo…",
                                style = MaterialTheme.typography.labelSmall,
                                color = kuro.textMuted
                            )
                        }
                    }
                } else {
                    AiChatRichMessageContent(
                        text = streaming.partialText,
                        appearance = appearance,
                        isStreaming = true,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 11.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun AiChatCharactersDrawerOverlay(
    isOpen: Boolean,
    state: AiChatUiState,
    onDismiss: () -> Unit,
    onSelectCharacter: (String) -> Unit,
    onCreateCharacter: () -> Unit,
    onEditCharacter: (AiChatCharacter) -> Unit,
    onImportCharacter: () -> Unit,
    onNewConversation: (String) -> Unit,
    onSelectConversation: (String, String) -> Unit,
    onRenameConversation: (AiChatConversationSummary) -> Unit,
    onDeleteConversation: (String) -> Unit,
    onOpenGeneralSettings: () -> Unit
) {
    val kuro = LocalKuroColors.current
    var dragOffsetPx by remember { mutableFloatStateOf(0f) }
    val progress by animateFloatAsState(
        targetValue = if (isOpen) 1f else 0f,
        animationSpec = tween(durationMillis = 260, easing = FastOutSlowInEasing),
        label = "drawer_progress"
    )

    if (progress <= 0.005f && !isOpen) return

    var searchQuery by remember { mutableStateOf("") }
    var expandedCharIds by remember(state.activeCharacterId) {
        mutableStateOf(setOfNotNull(state.activeCharacterId))
    }

    val filteredCharacters = remember(state.characters, searchQuery) {
        val q = searchQuery.trim().lowercase()
        if (q.isEmpty()) state.characters
        else state.characters.filter {
            it.name.lowercase().contains(q) || it.description.lowercase().contains(q)
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val density = LocalDensity.current
        val drawerWidthDp = (maxWidth * 0.84f).coerceAtMost(336.dp).coerceAtLeast(260.dp)
        val drawerWidthPx = with(density) { drawerWidthDp.toPx() }
        val baseOffset = -drawerWidthPx * (1f - progress)
        val effectiveOffset = (baseOffset + dragOffsetPx).coerceIn(-drawerWidthPx, 0f)

        // Dim scrim leaving the open conversation partially visible behind
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.58f * progress))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    enabled = isOpen
                ) { onDismiss() }
        )

        // Slide-in partial panel
        Surface(
            color = kuro.bgSurface,
            shadowElevation = 16.dp,
            shape = RoundedCornerShape(topEnd = 18.dp, bottomEnd = 18.dp),
            modifier = Modifier
                .widthIn(min = 260.dp, max = 336.dp)
                .width(drawerWidthDp)
                .fillMaxHeight()
                .offset { IntOffset(effectiveOffset.roundToInt(), 0) }
                .border(1.dp, kuro.border, RoundedCornerShape(topEnd = 18.dp, bottomEnd = 18.dp))
                .pointerInput(isOpen) {
                    detectHorizontalDragGestures(
                        onDragEnd = {
                            if (dragOffsetPx < -drawerWidthPx * 0.28f) {
                                onDismiss()
                            }
                            dragOffsetPx = 0f
                        },
                        onDragCancel = { dragOffsetPx = 0f },
                        onHorizontalDrag = { _, dragAmount ->
                            dragOffsetPx = (dragOffsetPx + dragAmount).coerceAtMost(0f)
                        }
                    )
                }
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Drawer header
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 8.dp, top = 14.dp, bottom = 8.dp)
                ) {
                    Text(
                        text = "Personajes",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = kuro.textPrimary
                    )
                    Row {
                        IconButton(onClick = onImportCharacter, modifier = Modifier.size(38.dp)) {
                            Icon(Icons.Default.FileUpload, contentDescription = "Importar personaje (enlace o JSON)", tint = kuro.textSecondary, modifier = Modifier.size(19.dp))
                        }
                        IconButton(onClick = onDismiss, modifier = Modifier.size(38.dp)) {
                            Icon(Icons.Default.Close, contentDescription = "Cerrar panel", tint = kuro.textSecondary, modifier = Modifier.size(19.dp))
                        }
                    }
                }

                // Search characters
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("Buscar personaje…", maxLines = 1) },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = kuro.textMuted, modifier = Modifier.size(18.dp)) },
                    trailingIcon = if (searchQuery.isNotEmpty()) {
                        {
                            IconButton(onClick = { searchQuery = "" }, modifier = Modifier.size(28.dp)) {
                                Icon(Icons.Default.Close, contentDescription = "Limpiar búsqueda", tint = kuro.textMuted, modifier = Modifier.size(15.dp))
                            }
                        }
                    } else null,
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    colors = kuroTextFieldColors(kuro),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 4.dp)
                )

                // Create character button
                Button(
                    onClick = onCreateCharacter,
                    colors = ButtonDefaults.buttonColors(containerColor = kuro.accent),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Crear personaje", fontWeight = FontWeight.SemiBold)
                }

                HorizontalDivider(color = kuro.border, modifier = Modifier.padding(top = 4.dp))

                // Characters list & previous conversations
                LazyColumn(
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    if (filteredCharacters.isEmpty()) {
                        item {
                            Text(
                                text = "No se encontraron personajes.",
                                style = MaterialTheme.typography.bodySmall,
                                color = kuro.textMuted,
                                modifier = Modifier.padding(16.dp)
                            )
                        }
                    }
                    items(filteredCharacters, key = { it.id }) { character ->
                        val isActive = state.activeCharacterId == character.id
                        val isExpanded = character.id in expandedCharIds
                        val chats = remember(state.conversationSummaries, character.id) {
                            state.summariesForCharacter(character.id)
                        }
                        Surface(
                            color = if (isActive) kuro.accentSubtle else kuro.bgCard,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(1.dp, if (isActive) kuro.accent else kuro.border, RoundedCornerShape(12.dp))
                        ) {
                            Column(modifier = Modifier.fillMaxWidth()) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { onSelectCharacter(character.id) }
                                        .padding(horizontal = 10.dp, vertical = 8.dp)
                                ) {
                                    Box {
                                        CharacterAvatarBadge(
                                            name = character.name,
                                            avatarPath = character.avatarPath,
                                            size = 38.dp,
                                            highlightBorder = isActive
                                        )
                                        if (isActive) {
                                            Box(
                                                modifier = Modifier
                                                    .size(10.dp)
                                                    .align(Alignment.BottomEnd)
                                                    .clip(CircleShape)
                                                    .background(kuro.success)
                                                    .border(1.5.dp, kuro.bgSurface, CircleShape)
                                            )
                                        }
                                    }
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = character.name,
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = if (isActive) FontWeight.Bold else FontWeight.SemiBold,
                                            color = kuro.textPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "${chats.size} conversación${if (chats.size == 1) "" else "es"}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = kuro.textSecondary
                                        )
                                    }
                                    IconButton(
                                        onClick = { onEditCharacter(character) },
                                        modifier = Modifier.size(30.dp)
                                    ) {
                                        Icon(Icons.Default.Edit, contentDescription = "Editar personaje", tint = kuro.textSecondary, modifier = Modifier.size(16.dp))
                                    }
                                    IconButton(
                                        onClick = {
                                            expandedCharIds = if (isExpanded) expandedCharIds - character.id else expandedCharIds + character.id
                                        },
                                        modifier = Modifier.size(30.dp)
                                    ) {
                                        Icon(
                                            imageVector = if (isExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                            contentDescription = "Ver conversaciones",
                                            tint = kuro.textSecondary,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }

                                AnimatedVisibility(visible = isExpanded) {
                                    Column(
                                        verticalArrangement = Arrangement.spacedBy(2.dp),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .background(kuro.bgBase.copy(alpha = 0.45f))
                                            .padding(horizontal = 8.dp, vertical = 6.dp)
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(8.dp))
                                                .clickable { onNewConversation(character.id) }
                                                .padding(horizontal = 8.dp, vertical = 6.dp)
                                        ) {
                                            Icon(Icons.Default.Add, contentDescription = null, tint = kuro.accentSecondary, modifier = Modifier.size(15.dp))
                                            Text(
                                                text = "Nueva conversación",
                                                style = MaterialTheme.typography.labelMedium,
                                                color = kuro.accentSecondary,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                        }
                                        chats.forEach { summary ->
                                            val isCurrentChat = state.activeConversation?.id == summary.id
                                            val isChatStreaming = state.streamingByConversation.containsKey(summary.id)
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .clip(RoundedCornerShape(8.dp))
                                                    .background(if (isCurrentChat) kuro.bgElevated else Color.Transparent)
                                                    .clickable { onSelectConversation(character.id, summary.id) }
                                                    .padding(horizontal = 8.dp, vertical = 6.dp)
                                            ) {
                                                Box(
                                                    modifier = Modifier
                                                        .size(6.dp)
                                                        .clip(CircleShape)
                                                        .background(
                                                            when {
                                                                isChatStreaming -> kuro.warning
                                                                isCurrentChat -> kuro.accent
                                                                else -> kuro.textMuted.copy(alpha = 0.5f)
                                                            }
                                                        )
                                                )
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(
                                                        text = summary.title,
                                                        style = MaterialTheme.typography.bodySmall,
                                                        fontWeight = if (isCurrentChat) FontWeight.SemiBold else FontWeight.Normal,
                                                        color = if (isCurrentChat) kuro.textPrimary else kuro.textSecondary,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                    Text(
                                                        text = "${summary.messageCount} mensajes",
                                                        fontSize = 10.sp,
                                                        color = kuro.textMuted
                                                    )
                                                }
                                                IconButton(
                                                    onClick = { onRenameConversation(summary) },
                                                    modifier = Modifier.size(26.dp)
                                                ) {
                                                    Icon(Icons.Default.Edit, contentDescription = "Renombrar", tint = kuro.textMuted, modifier = Modifier.size(13.dp))
                                                }
                                                IconButton(
                                                    onClick = { onDeleteConversation(summary.id) },
                                                    modifier = Modifier.size(26.dp)
                                                ) {
                                                    Icon(Icons.Default.Delete, contentDescription = "Eliminar", tint = kuro.textMuted, modifier = Modifier.size(13.dp))
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Bottom pinned gear button -> General AI Chat module settings
                HorizontalDivider(color = kuro.border)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onOpenGeneralSettings() }
                        .padding(horizontal = 16.dp, vertical = 14.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Settings,
                        contentDescription = "Ajustes generales del chat IA",
                        tint = kuro.textSecondary,
                        modifier = Modifier.size(22.dp)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Ajustes de Conversación IA",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = kuro.textPrimary
                        )
                        Text(
                            text = "Proveedores, modelos y ajustes generales",
                            style = MaterialTheme.typography.labelSmall,
                            color = kuro.textMuted
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun AiChatQuickModelsSheet(
    state: AiChatUiState,
    aiChatViewModel: AiChatViewModel,
    onDismiss: () -> Unit,
    onManageLocalModels: () -> Unit,
    onManageProviders: () -> Unit
) {
    val kuro = LocalKuroColors.current
    val character = state.activeCharacter ?: return
    val effective = state.effectiveConfig
    val providers = state.globalConfig.normalizedProviders()
    val localModels = state.globalConfig.localModels
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    // 0 = Modelo para mensajes, 1 = Modelo para traducción
    var activeSlot by remember { mutableIntStateOf(0) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = kuro.bgSurface,
        dragHandle = null
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.84f)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp)
            ) {
                Icon(Icons.Default.Memory, contentDescription = null, tint = kuro.accentSecondary, modifier = Modifier.size(22.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Modelos de Conversación IA",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = kuro.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "Se aplican a toda la app (mensajes y traducción)",
                        style = MaterialTheme.typography.labelSmall,
                        color = kuro.textSecondary
                    )
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Default.Close, contentDescription = "Cerrar", tint = kuro.textSecondary)
                }
            }

            // Simple 2-slot toggle: Mensajes vs Traducción
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp)
            ) {
                val slots = listOf(
                    0 to ("Para mensajes" to state.activeChatModelDisplayLabel),
                    1 to ("Para traducir" to if (effective.usesSeparateTranslationModel) state.activeTranslationModelDisplayLabel else "Igual que mensajes")
                )
                slots.forEach { (idx, pair) ->
                    val sel = activeSlot == idx
                    Surface(
                        color = if (sel) kuro.accentSubtle else kuro.bgCard,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .border(1.dp, if (sel) kuro.accent else kuro.border, RoundedCornerShape(12.dp))
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { activeSlot = idx }
                    ) {
                        Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp)) {
                            Text(
                                text = pair.first,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (sel) kuro.accentSecondary else kuro.textMuted,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = pair.second,
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Bold,
                                color = kuro.textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            HorizontalDivider(color = kuro.border, modifier = Modifier.padding(top = 8.dp))

            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp)
            ) {
                if (activeSlot == 0) {
                    val activeProvider = effective.provider
                    val activeHint = state.keyHintsByProviderId[activeProvider.id]
                    val missingKey = activeProvider.requiresApiKey && activeHint.isNullOrBlank()
                    val missingUrl = activeProvider.requiresBaseUrl && activeProvider.baseUrl.isBlank()

                    if (missingKey || missingUrl) {
                        Surface(
                            color = kuro.warning.copy(alpha = 0.14f),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(1.dp, kuro.warning.copy(alpha = 0.5f), RoundedCornerShape(12.dp))
                        ) {
                            Column(
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.padding(12.dp)
                            ) {
                                Text(
                                    text = if (missingUrl) {
                                        "Falta configurar la URL base de «${activeProvider.name}»."
                                    } else {
                                        "Falta guardar la clave API de «${activeProvider.name}»."
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = kuro.textPrimary
                                )
                                OutlinedButton(onClick = onManageProviders, modifier = Modifier.fillMaxWidth()) {
                                    Icon(Icons.Default.Key, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.size(6.dp))
                                    Text("Configurar clave / URL ahora")
                                }
                            }
                        }
                    }

                    AiChatSectionCard(
                        title = "Modelo para mensajes (toda la app)",
                        subtitle = "Proveedor activo: ${activeProvider.name}"
                    ) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            providers.forEach { p ->
                                val sel = activeProvider.id == p.id
                                Surface(
                                    color = if (sel) kuro.accentSubtle else kuro.bgElevated,
                                    shape = RoundedCornerShape(9.dp),
                                    modifier = Modifier
                                        .border(1.dp, if (sel) kuro.accent else kuro.border, RoundedCornerShape(9.dp))
                                        .clip(RoundedCornerShape(9.dp))
                                        .clickable {
                                            aiChatViewModel.selectGlobalProvider(p.id)
                                        }
                                ) {
                                    Text(
                                        text = p.name,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = if (sel) kuro.accentSecondary else kuro.textSecondary,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                    )
                                }
                            }
                        }

                        if (activeProvider.format == AiChatProviderFormat.LOCAL_PRIVATE_MODEL) {
                            if (localModels.isEmpty()) {
                                OutlinedButton(onClick = onManageLocalModels, modifier = Modifier.fillMaxWidth()) {
                                    Icon(Icons.Default.FileDownload, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.size(6.dp))
                                    Text("Descargar o importar modelo privado")
                                }
                            } else {
                                localModels.forEach { m ->
                                    val isSel = effective.modelId == m.id
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(if (isSel) kuro.accentSubtle else kuro.bgElevated)
                                            .border(1.dp, if (isSel) kuro.accent else kuro.border, RoundedCornerShape(10.dp))
                                            .clickable {
                                                aiChatViewModel.selectDefaultLocalModel(m.id)
                                            }
                                            .padding(10.dp)
                                    ) {
                                        if (isSel) {
                                            Icon(Icons.Default.Check, contentDescription = null, tint = kuro.accentSecondary, modifier = Modifier.size(16.dp))
                                        }
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(m.displayName, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold, color = kuro.textPrimary)
                                            Text("${formatByteSize(m.fileSizeBytes)} · ${m.contextTokens} ctx", style = MaterialTheme.typography.labelSmall, color = kuro.textSecondary)
                                        }
                                    }
                                }
                            }
                        } else {
                            var modelDraft by remember(activeProvider.id, effective.modelId) {
                                mutableStateOf(effective.modelId)
                            }
                            OutlinedTextField(
                                value = modelDraft,
                                onValueChange = { raw ->
                                    modelDraft = raw.take(120)
                                    aiChatViewModel.updateGlobalModelId(raw)
                                },
                                label = { Text("ID del modelo (${activeProvider.name})") },
                                singleLine = true,
                                colors = kuroTextFieldColors(kuro),
                                modifier = Modifier.fillMaxWidth()
                            )
                            if (activeProvider.modelExamples.isNotEmpty()) {
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    activeProvider.modelExamples.forEach { ex ->
                                        Surface(
                                            color = kuro.bgElevated,
                                            shape = RoundedCornerShape(8.dp),
                                            modifier = Modifier
                                                .border(1.dp, kuro.border, RoundedCornerShape(8.dp))
                                                .clip(RoundedCornerShape(8.dp))
                                                .clickable {
                                                    modelDraft = ex
                                                    aiChatViewModel.updateGlobalModelId(ex)
                                                }
                                        ) {
                                            Text(ex, style = MaterialTheme.typography.labelSmall, fontFamily = KuroMonoFont, color = kuro.textSecondary, modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp))
                                        }
                                    }
                                }
                            }
                        }
                    }
                } else {
                    val hasSeparateTx = effective.usesSeparateTranslationModel
                    val txProvider = effective.translationProvider
                    AiChatSectionCard(
                        title = "Modelo para traducir mensajes (toda la app)",
                        subtitle = if (hasSeparateTx) {
                            "Al traducir un mensaje se usará este modelo en todos los chats."
                        } else {
                            "Actualmente usa el mismo modelo de mensajes."
                        }
                    ) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Surface(
                                color = if (!hasSeparateTx) kuro.accentSubtle else kuro.bgElevated,
                                shape = RoundedCornerShape(9.dp),
                                modifier = Modifier
                                    .border(1.dp, if (!hasSeparateTx) kuro.accent else kuro.border, RoundedCornerShape(9.dp))
                                    .clip(RoundedCornerShape(9.dp))
                                    .clickable {
                                        aiChatViewModel.setGlobalTranslationModel(null, null)
                                    }
                            ) {
                                Text(
                                    text = "Igual que mensajes",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (!hasSeparateTx) kuro.accentSecondary else kuro.textSecondary,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                )
                            }
                            providers.forEach { p ->
                                val sel = hasSeparateTx && txProvider.id == p.id
                                Surface(
                                    color = if (sel) kuro.accentSubtle else kuro.bgElevated,
                                    shape = RoundedCornerShape(9.dp),
                                    modifier = Modifier
                                        .border(1.dp, if (sel) kuro.accent else kuro.border, RoundedCornerShape(9.dp))
                                        .clip(RoundedCornerShape(9.dp))
                                        .clickable {
                                            val defaultModel = if (p.format == AiChatProviderFormat.LOCAL_PRIVATE_MODEL) {
                                                p.modelId.ifBlank { localModels.firstOrNull()?.id.orEmpty() }
                                            } else {
                                                p.modelId.ifBlank { p.modelExamples.firstOrNull().orEmpty() }
                                            }
                                            aiChatViewModel.setGlobalTranslationModel(p.id, defaultModel.ifBlank { null })
                                        }
                                ) {
                                    Text(
                                        text = p.name,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = if (sel) kuro.accentSecondary else kuro.textSecondary,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                    )
                                }
                            }
                        }

                        if (txProvider.format == AiChatProviderFormat.LOCAL_PRIVATE_MODEL) {
                            if (localModels.isEmpty()) {
                                OutlinedButton(onClick = onManageLocalModels, modifier = Modifier.fillMaxWidth()) {
                                    Icon(Icons.Default.FileDownload, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.size(6.dp))
                                    Text("Descargar o importar modelo privado")
                                }
                            } else {
                                localModels.forEach { m ->
                                    val isSel = effective.translationModelId == m.id && hasSeparateTx
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(if (isSel) kuro.accentSubtle else kuro.bgElevated)
                                            .border(1.dp, if (isSel) kuro.accent else kuro.border, RoundedCornerShape(10.dp))
                                            .clickable {
                                                aiChatViewModel.setGlobalTranslationModel(AI_CHAT_PROVIDER_ON_DEVICE_ID, m.id)
                                            }
                                            .padding(10.dp)
                                    ) {
                                        if (isSel) {
                                            Icon(Icons.Default.Check, contentDescription = null, tint = kuro.accentSecondary, modifier = Modifier.size(16.dp))
                                        }
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(m.displayName, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold, color = kuro.textPrimary)
                                            Text("${formatByteSize(m.fileSizeBytes)} · ${m.contextTokens} ctx", style = MaterialTheme.typography.labelSmall, color = kuro.textSecondary)
                                        }
                                    }
                                }
                            }
                        } else if (hasSeparateTx) {
                            var txModelDraft by remember(txProvider.id, effective.translationModelId) {
                                mutableStateOf(effective.translationModelId)
                            }
                            OutlinedTextField(
                                value = txModelDraft,
                                onValueChange = { raw ->
                                    txModelDraft = raw.take(120)
                                    aiChatViewModel.setGlobalTranslationModel(txProvider.id, raw.trim())
                                },
                                label = { Text("ID del modelo para traducir (${txProvider.name})") },
                                singleLine = true,
                                colors = kuroTextFieldColors(kuro),
                                modifier = Modifier.fillMaxWidth()
                            )
                            if (txProvider.modelExamples.isNotEmpty()) {
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    txProvider.modelExamples.forEach { ex ->
                                        Surface(
                                            color = kuro.bgElevated,
                                            shape = RoundedCornerShape(8.dp),
                                            modifier = Modifier
                                                .border(1.dp, kuro.border, RoundedCornerShape(8.dp))
                                                .clip(RoundedCornerShape(8.dp))
                                                .clickable {
                                                    txModelDraft = ex
                                                    aiChatViewModel.setGlobalTranslationModel(txProvider.id, ex)
                                                }
                                        ) {
                                            Text(ex, style = MaterialTheme.typography.labelSmall, fontFamily = KuroMonoFont, color = kuro.textSecondary, modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp))
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(onClick = onManageLocalModels, modifier = Modifier.weight(1f)) {
                        Text("Modelos locales", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    OutlinedButton(onClick = onManageProviders, modifier = Modifier.weight(1f)) {
                        Text("Claves y APIs", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}
