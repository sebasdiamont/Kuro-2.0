package com.example.ui.aichat

import android.net.Uri
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Menu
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.AnnotatedString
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
    val messageCount = activeConversation?.messages?.size ?: 0
    val streamingLen = activeStreaming?.partialText?.length ?: 0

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
                    .background(kuro.bgBase.copy(alpha = 0.25f))
            )
        }

        // Main dedicated conversation layout
        Column(modifier = Modifier.fillMaxSize()) {
            // Compact chat header
            Surface(color = kuro.bgSurface.copy(alpha = 0.94f), modifier = Modifier.fillMaxWidth()) {
                Column {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 8.dp)
                    ) {
                        IconButton(
                            onClick = { drawerOpen = true },
                            modifier = Modifier.size(42.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Menu,
                                contentDescription = "Abrir menú de personajes",
                                tint = kuro.textPrimary
                            )
                        }

                        if (activeCharacter != null) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { showCharacterSettings = true }
                                    .padding(horizontal = 4.dp, vertical = 2.dp)
                            ) {
                                CharacterAvatarBadge(
                                    name = activeCharacter.name,
                                    avatarPath = activeCharacter.avatarPath,
                                    size = 36.dp,
                                    highlightBorder = true
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = activeCharacter.name,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = kuro.textPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    val chatLabel = state.activeChatModelDisplayLabel
                                    val txLabel = state.activeTranslationModelDisplayLabel
                                    val statusSubtitle = when {
                                        isGenerating && state.isLoadingLocalModel && activeStreaming?.partialText.isNullOrEmpty() ->
                                            "Cargando modelo local…"
                                        isGenerating -> "Escribiendo…"
                                        effective.usesSeparateTranslationModel -> "Chat: $chatLabel · Trad: $txLabel"
                                        else -> chatLabel
                                    }
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(3.dp),
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(6.dp))
                                            .clickable { showChatModelsSheet = true }
                                            .padding(vertical = 1.dp)
                                    ) {
                                        Text(
                                            text = statusSubtitle,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (isGenerating) kuro.accentSecondary else kuro.textSecondary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f, fill = false)
                                        )
                                        if (!isGenerating) {
                                            Icon(
                                                imageVector = Icons.Default.ExpandMore,
                                                contentDescription = "Elegir modelos de mensaje y traducción",
                                                tint = kuro.textMuted,
                                                modifier = Modifier.size(14.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        } else {
                            Text(
                                text = "Sin personaje activo",
                                style = MaterialTheme.typography.titleSmall,
                                color = kuro.textSecondary,
                                modifier = Modifier.weight(1f)
                            )
                        }

                        if (activeCharacter != null) {
                            IconButton(
                                onClick = { aiChatViewModel.startNewConversation(activeCharacter.id) },
                                modifier = Modifier.size(40.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Add,
                                    contentDescription = "Nueva conversación",
                                    tint = kuro.textSecondary
                                )
                            }
                            IconButton(
                                onClick = { showCharacterSettings = true },
                                modifier = Modifier.size(40.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Tune,
                                    contentDescription = "Ajustes del chat y personaje",
                                    tint = kuro.textPrimary
                                )
                            }
                        }
                    }
                    HorizontalDivider(color = kuro.border)
                }
            }

            // Provider setup prompt banner (non-blocking)
            val needsSetup = state.activeLocalModelMissing ||
                state.activeProviderMissingUrl ||
                state.activeProviderMissingModel ||
                state.activeProviderMissingKey
            AnimatedVisibility(visible = state.isLoaded && needsSetup) {
                Surface(
                    color = kuro.bgElevated.copy(alpha = 0.96f),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                        .border(1.dp, kuro.warning.copy(alpha = 0.45f), RoundedCornerShape(12.dp))
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Warning,
                            contentDescription = null,
                            tint = kuro.warning,
                            modifier = Modifier.size(18.dp)
                        )
                        val reason = when {
                            state.activeLocalModelMissing -> "Importa o selecciona un modelo privado local para chatear sin conexión."
                            state.activeProviderMissingUrl -> "Configura la URL base de «${effective.provider.name}»."
                            state.activeProviderMissingModel -> "Indica un ID de modelo para «${effective.provider.name}»."
                            else -> "Añade una clave API para «${effective.provider.name}» o usa un endpoint sin autenticación."
                        }
                        Text(
                            text = reason,
                            style = MaterialTheme.typography.bodySmall,
                            color = kuro.textPrimary,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(
                            onClick = {
                                generalSettingsInitialTab = if (state.activeLocalModelMissing) 1 else 0
                                showGeneralSettings = true
                            },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                        ) {
                            Text(
                                text = if (state.activeLocalModelMissing) "Importar" else "Configurar",
                                color = kuro.accentSecondary,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }

            // Transient status / error banner
            val bannerText = state.errorMessage ?: state.statusMessage
            val isErrorBanner = state.errorMessage != null
            AnimatedVisibility(visible = !bannerText.isNullOrBlank()) {
                Surface(
                    color = if (isErrorBanner) kuro.danger.copy(alpha = 0.16f) else kuro.accentSubtle,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 4.dp)
                        .border(
                            1.dp,
                            if (isErrorBanner) kuro.danger.copy(alpha = 0.5f) else kuro.accent.copy(alpha = 0.45f),
                            RoundedCornerShape(12.dp)
                        )
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                    ) {
                        Text(
                            text = bannerText.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = kuro.textPrimary,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(onClick = aiChatViewModel::clearBanners, modifier = Modifier.size(28.dp)) {
                            Icon(Icons.Default.Close, contentDescription = "Cerrar aviso", tint = kuro.textSecondary, modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }

            // Message feed or empty state
            if (activeCharacter == null) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(24.dp)
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.Chat,
                            contentDescription = null,
                            tint = kuro.accentSecondary,
                            modifier = Modifier.size(44.dp)
                        )
                        Text(
                            text = "Crea tu primer personaje",
                            style = MaterialTheme.typography.titleMedium,
                            color = kuro.textPrimary,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Define personalidad, escenario, saludo inicial y modelo para comenzar a conversar.",
                            style = MaterialTheme.typography.bodySmall,
                            color = kuro.textSecondary
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Button(
                                onClick = { creatingCharacter = true },
                                colors = ButtonDefaults.buttonColors(containerColor = kuro.accent)
                            ) {
                                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Crear personaje")
                            }
                            OutlinedButton(
                                onClick = { aiChatViewModel.openImportCharacterSheet() }
                            ) {
                                Icon(Icons.Default.FileUpload, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Importar")
                            }
                        }
                    }
                }
            } else {
                val messages = activeConversation?.messages.orEmpty()
                val lastAssistantId = remember(messages) {
                    messages.lastOrNull { it.role == "assistant" && !it.isGreeting && !it.isError }?.id
                }
                val characterGreetings = remember(activeCharacter.id, activeCharacter.firstMessage, activeCharacter.alternateGreetings) {
                    activeCharacter.allGreetings()
                }
                val hasUserMessage = remember(messages) { messages.any { it.role == "user" } }
                LazyColumn(
                    state = listState,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                ) {
                    val currentTxModelKey = "${effective.translationProvider.id}:${effective.translationModelId}"
                    itemsIndexed(messages, key = { _, m -> m.id }) { index, msg ->
                        val isSelected = selectedMessageId == msg.id
                        val isGreetingMsg = msg.isGreeting ||
                            (index == 0 && msg.role == "assistant" && !msg.isError && msg.editedAtMs == null && !hasUserMessage && characterGreetings.size > 1)
                        val effectiveSwipes = if (isGreetingMsg && msg.swipes.isEmpty() && characterGreetings.isNotEmpty()) {
                            characterGreetings
                        } else {
                            msg.resolvedSwipes
                        }
                        val effectiveSwipeIndex = msg.activeSwipeIndex.coerceIn(0, effectiveSwipes.lastIndex.coerceAtLeast(0))
                        AiChatMessageBubble(
                            message = msg,
                            character = activeCharacter,
                            userName = state.effectiveUserName,
                            appearance = appearance,
                            showActions = isSelected || msg.isError,
                            isGenerating = isGenerating,
                            isGreetingMessage = isGreetingMsg,
                            swipeList = effectiveSwipes,
                            swipeIndex = effectiveSwipeIndex,
                            canRegenerate = !isGenerating && msg.role == "assistant" && !isGreetingMsg && msg.id == lastAssistantId,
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
                                appearance = appearance
                            )
                        }
                    }
                }
            }

            // Bottom composer
            Surface(color = kuro.bgSurface.copy(alpha = 0.96f), modifier = Modifier.fillMaxWidth()) {
                Column {
                    HorizontalDivider(color = kuro.border)
                    if (activeCharacter != null) {
                        var personaMenuExpanded by remember { mutableStateOf(false) }
                        val activePersona = state.activePersona
                        val defaultPersona = state.globalConfig.defaultPersonaId?.let { defId ->
                            state.globalConfig.personas.firstOrNull { it.id == defId }
                        }
                        val activePersonaDisplay = when {
                            activePersona != null -> activePersona.name
                            else -> "Solo nombre (${state.globalConfig.userDisplayName})"
                        }
                        val liveInspection = remember(
                            activeCharacter,
                            activeConversation,
                            state.globalConfig,
                            composerText
                        ) {
                            state.inspectPrompt(composerText.takeIf { it.isNotBlank() })
                        }
                        if (liveInspection?.exceedsLimit == true) {
                            Surface(
                                color = kuro.danger.copy(alpha = 0.14f),
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 4.dp)
                                    .border(1.dp, kuro.danger.copy(alpha = 0.45f), RoundedCornerShape(8.dp))
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable { showPromptInspector = true }
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                ) {
                                    Icon(Icons.Default.Warning, contentDescription = null, tint = kuro.danger, modifier = Modifier.size(15.dp))
                                    Text(
                                        text = "Supera el límite local (~${liveInspection.totalInputTokens} / ${liveInspection.availableInputBudgetTokens ?: liveInspection.totalContextLimitTokens} tok disp.). Toca para controlar qué enviar.",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = kuro.textPrimary,
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 12.dp, end = 12.dp, top = 6.dp)
                        ) {
                            Box(modifier = Modifier.weight(1f, fill = false)) {
                                Surface(
                                    color = if (activePersona != null) kuro.accentSubtle else kuro.bgElevated,
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier
                                        .border(
                                            1.dp,
                                            if (activePersona != null) kuro.accent.copy(alpha = 0.55f) else kuro.border,
                                            RoundedCornerShape(10.dp)
                                        )
                                        .clip(RoundedCornerShape(10.dp))
                                        .clickable { personaMenuExpanded = true }
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Person,
                                            contentDescription = "Seleccionar persona",
                                            tint = if (activePersona != null) kuro.accentSecondary else kuro.textSecondary,
                                            modifier = Modifier.size(14.dp)
                                        )
                                        Text(
                                            text = "Persona: $activePersonaDisplay",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Medium,
                                            color = kuro.textPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.widthIn(max = 185.dp)
                                        )
                                        Icon(
                                            imageVector = Icons.Default.ExpandMore,
                                            contentDescription = null,
                                            tint = kuro.textMuted,
                                            modifier = Modifier.size(14.dp)
                                        )
                                    }
                                }

                                DropdownMenu(
                                    expanded = personaMenuExpanded,
                                    onDismissRequest = { personaMenuExpanded = false },
                                    containerColor = kuro.bgElevated,
                                    modifier = Modifier.heightIn(max = 320.dp)
                                ) {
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
                                            personaMenuExpanded = false
                                            aiChatViewModel.selectConversationPersona("")
                                        }
                                    )
                                    if (defaultPersona != null) {
                                        DropdownMenuItem(
                                            text = {
                                                Text(
                                                    text = "Por defecto (${defaultPersona.name})",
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
                                                personaMenuExpanded = false
                                                aiChatViewModel.selectConversationPersona(null)
                                            }
                                        )
                                    }
                                    if (state.globalConfig.personas.isNotEmpty()) {
                                        HorizontalDivider(color = kuro.border)
                                    }
                                    state.globalConfig.personas.forEach { persona ->
                                        val isChosen = activePersona?.id == persona.id
                                        DropdownMenuItem(
                                            text = {
                                                Column {
                                                    Text(
                                                        text = persona.name,
                                                        style = MaterialTheme.typography.bodySmall,
                                                        fontWeight = if (isChosen) FontWeight.Bold else FontWeight.Medium,
                                                        color = kuro.textPrimary,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                    if (persona.description.isNotBlank()) {
                                                        Text(
                                                            text = persona.description,
                                                            style = MaterialTheme.typography.labelSmall,
                                                            color = kuro.textMuted,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis
                                                        )
                                                    }
                                                }
                                            },
                                            leadingIcon = {
                                                if (isChosen) {
                                                    Icon(Icons.Default.Check, contentDescription = null, tint = kuro.accentSecondary, modifier = Modifier.size(16.dp))
                                                }
                                            },
                                            onClick = {
                                                personaMenuExpanded = false
                                                aiChatViewModel.selectConversationPersona(persona.id)
                                            }
                                        )
                                    }
                                    HorizontalDivider(color = kuro.border)
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                text = "Gestionar personas (${state.globalConfig.personas.size}/100)…",
                                                style = MaterialTheme.typography.labelMedium,
                                                color = kuro.accentSecondary,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                        },
                                        onClick = {
                                            personaMenuExpanded = false
                                            generalSettingsInitialTab = 3
                                            showGeneralSettings = true
                                        }
                                    )
                                }
                            }

                            Spacer(Modifier.weight(1f))

                            if (liveInspection != null) {
                                val limit = liveInspection.totalContextLimitTokens
                                val pillBorder = when {
                                    liveInspection.exceedsLimit -> kuro.danger.copy(alpha = 0.7f)
                                    liveInspection.wasAutoTrimmed -> kuro.warning.copy(alpha = 0.65f)
                                    else -> kuro.border
                                }
                                val pillBg = when {
                                    liveInspection.exceedsLimit -> kuro.danger.copy(alpha = 0.14f)
                                    liveInspection.wasAutoTrimmed -> kuro.warning.copy(alpha = 0.12f)
                                    else -> kuro.bgElevated
                                }
                                val pillTint = when {
                                    liveInspection.exceedsLimit -> kuro.danger
                                    liveInspection.wasAutoTrimmed -> kuro.warning
                                    else -> kuro.textSecondary
                                }
                                val pillLabel = if (limit != null) {
                                    "~${liveInspection.totalInputTokens}/$limit tok"
                                } else {
                                    "~${liveInspection.totalInputTokens} tok"
                                }
                                Surface(
                                    color = pillBg,
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier
                                        .border(1.dp, pillBorder, RoundedCornerShape(10.dp))
                                        .clip(RoundedCornerShape(10.dp))
                                        .clickable { showPromptInspector = true }
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Visibility,
                                            contentDescription = "Ver y controlar qué se envía al bot",
                                            tint = pillTint,
                                            modifier = Modifier.size(13.dp)
                                        )
                                        Text(
                                            text = pillLabel,
                                            style = MaterialTheme.typography.labelSmall,
                                            fontFamily = KuroMonoFont,
                                            fontWeight = FontWeight.SemiBold,
                                            color = pillTint,
                                            maxLines = 1
                                        )
                                    }
                                }
                            }
                        }
                    }
                    Row(
                        verticalAlignment = Alignment.Bottom,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        OutlinedTextField(
                            value = composerText,
                            onValueChange = { composerText = it },
                            placeholder = {
                                Text(
                                    text = if (activeCharacter != null) {
                                        "Escribe a ${activeCharacter.name}…"
                                    } else {
                                        "Selecciona o crea un personaje…"
                                    },
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            },
                            enabled = activeCharacter != null,
                            minLines = 1,
                            maxLines = 5,
                            shape = RoundedCornerShape(18.dp),
                            colors = kuroTextFieldColors(kuro),
                            modifier = Modifier.weight(1f)
                        )

                        if (isGenerating) {
                            Surface(
                                color = kuro.danger,
                                shape = CircleShape,
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(CircleShape)
                                    .clickable { aiChatViewModel.stopGeneration(activeConversation?.id) }
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Default.Stop,
                                        contentDescription = "Detener respuesta",
                                        tint = Color.White,
                                        modifier = Modifier.size(22.dp)
                                    )
                                }
                            }
                        } else {
                            val canSend = activeCharacter != null && composerText.isNotBlank()
                            Surface(
                                color = if (canSend) kuro.accent else kuro.bgElevated,
                                shape = CircleShape,
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(CircleShape)
                                    .border(
                                        1.dp,
                                        if (canSend) kuro.accent else kuro.border,
                                        CircleShape
                                    )
                                    .clickable(enabled = canSend) {
                                        val payload = composerText
                                        composerText = ""
                                        aiChatViewModel.sendMessage(payload)
                                    }
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.Send,
                                        contentDescription = "Enviar mensaje",
                                        tint = if (canSend) Color.White else kuro.textMuted,
                                        modifier = Modifier.size(20.dp)
                                    )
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
    onSwipePrev: () -> Unit,
    onSwipeNext: () -> Unit,
    onDelete: () -> Unit
) {
    val kuro = LocalKuroColors.current
    val isUser = message.role == "user"
    @Suppress("DEPRECATION")
    val clipboard = LocalClipboardManager.current
    val haptic = LocalHapticFeedback.current

    val activeRawText = swipeList.getOrNull(swipeIndex) ?: message.content
    val renderedText = remember(activeRawText, character.name, userName) {
        AiChatPromptBuilder.replacePlaceholders(activeRawText, character.name, userName)
    }

    val bubbleColor = when {
        message.isError -> kuro.danger.copy(alpha = 0.16f)
        isUser -> parseHexColor(appearance.userBubbleHex, kuro.accentSubtle).copy(alpha = 0.94f)
        else -> parseHexColor(appearance.assistantBubbleHex, kuro.bgCard).copy(alpha = 0.93f)
    }
    val borderColor = when {
        message.isError -> kuro.danger.copy(alpha = 0.55f)
        isUser -> kuro.accent.copy(alpha = 0.42f)
        else -> kuro.border
    }

    Column(
        horizontalAlignment = if (isUser) Alignment.End else Alignment.Start,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth(if (isUser) 0.88f else 0.95f)
        ) {
            if (isUser) Spacer(Modifier.weight(0.08f, fill = false))
            if (!isUser) {
                CharacterAvatarBadge(
                    name = character.name,
                    avatarPath = character.avatarPath,
                    size = 30.dp,
                    modifier = Modifier.padding(top = 2.dp)
                )
            }
            Column(
                horizontalAlignment = if (isUser) Alignment.End else Alignment.Start,
                modifier = Modifier.weight(1f, fill = !isUser)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = if (isUser) userName.ifBlank { "Tú" } else character.name,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isUser) kuro.accentSecondary else kuro.textSecondary,
                        fontWeight = FontWeight.SemiBold
                    )
                    if (message.editedAtMs != null) {
                        Text(
                            text = "editado",
                            style = MaterialTheme.typography.labelSmall,
                            fontStyle = FontStyle.Italic,
                            color = kuro.textMuted
                        )
                    }
                }
                Surface(
                    color = bubbleColor,
                    shape = RoundedCornerShape(
                        topStart = if (isUser) 16.dp else 6.dp,
                        topEnd = if (isUser) 6.dp else 16.dp,
                        bottomStart = 16.dp,
                        bottomEnd = 16.dp
                    ),
                    modifier = Modifier
                        .border(
                            1.dp,
                            borderColor,
                            RoundedCornerShape(
                                topStart = if (isUser) 16.dp else 6.dp,
                                topEnd = if (isUser) 6.dp else 16.dp,
                                bottomStart = 16.dp,
                                bottomEnd = 16.dp
                            )
                        )
                        .clip(
                            RoundedCornerShape(
                                topStart = if (isUser) 16.dp else 6.dp,
                                topEnd = if (isUser) 6.dp else 16.dp,
                                bottomStart = 16.dp,
                                bottomEnd = 16.dp
                            )
                        )
                        .combinedClickable(
                            onClick = { onToggleActions() },
                            onLongClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                onLongPressActions()
                            }
                        )
                ) {
                    if (message.isError) {
                        Row(
                            verticalAlignment = Alignment.Top,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.padding(12.dp)
                        ) {
                            Icon(Icons.Default.Warning, contentDescription = null, tint = kuro.danger, modifier = Modifier.size(18.dp))
                            Text(renderedText, style = MaterialTheme.typography.bodySmall, color = kuro.textPrimary)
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
                                modifier = Modifier.padding(horizontal = 13.dp, vertical = 10.dp)
                            )
                            if (translation?.isLoading == true) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                                    modifier = Modifier.padding(start = 13.dp, end = 13.dp, bottom = 8.dp)
                                ) {
                                    CircularProgressIndicator(
                                        strokeWidth = 2.dp,
                                        color = kuro.accent,
                                        modifier = Modifier.size(13.dp)
                                    )
                                    Text(
                                        text = "Traduciendo mensaje…",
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
                                        .padding(start = 13.dp, end = 13.dp, bottom = 8.dp)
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
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    modifier = Modifier
                                        .padding(start = 10.dp, end = 10.dp, bottom = 7.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(kuro.bgBase.copy(alpha = 0.35f))
                                        .clickable { onToggleTranslationVisible() }
                                        .padding(horizontal = 8.dp, vertical = 4.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Translate,
                                        contentDescription = null,
                                        tint = kuro.accentSecondary,
                                        modifier = Modifier.size(13.dp)
                                    )
                                    Text(
                                        text = if (isShowingTranslation) {
                                            "Traducido (${translation!!.targetLang}) · Ver original"
                                        } else {
                                            "Original · Ver traducción"
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Medium,
                                        color = kuro.accentSecondary
                                    )
                                }
                            }
                            if (isGreetingMessage && swipeList.size > 1) {
                                HorizontalDivider(
                                    color = kuro.border.copy(alpha = 0.45f),
                                    modifier = Modifier.padding(horizontal = 10.dp)
                                )
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 4.dp, vertical = 2.dp)
                                ) {
                                    IconButton(
                                        onClick = onSwipePrev,
                                        enabled = !isGenerating && swipeIndex > 0,
                                        modifier = Modifier.size(30.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                                            contentDescription = "Saludo anterior",
                                            tint = if (swipeIndex > 0) kuro.textPrimary else kuro.textMuted.copy(alpha = 0.35f),
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                    Text(
                                        text = "${swipeIndex + 1} / ${swipeList.size}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = kuro.textMuted
                                    )
                                    IconButton(
                                        onClick = onSwipeNext,
                                        enabled = !isGenerating && swipeIndex < swipeList.lastIndex,
                                        modifier = Modifier.size(30.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                            contentDescription = "Siguiente saludo",
                                            tint = if (swipeIndex < swipeList.lastIndex) kuro.textPrimary else kuro.textMuted.copy(alpha = 0.35f),
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Regeneration version switcher arrows below normal assistant messages
                if (!isUser && !message.isError && !isGreetingMessage && (canRegenerate || swipeList.size > 1)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                        modifier = Modifier.padding(top = 2.dp)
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
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        Text(
                            text = "${swipeIndex + 1} / ${swipeList.size}",
                            style = MaterialTheme.typography.labelSmall,
                            color = kuro.textMuted
                        )
                        val canGoRight = !isGenerating && (swipeIndex < swipeList.lastIndex || canRegenerate)
                        IconButton(
                            onClick = {
                                if (swipeIndex < swipeList.lastIndex) {
                                    onSwipeNext()
                                } else if (canRegenerate) {
                                    onRegenerate()
                                }
                            },
                            enabled = canGoRight,
                            modifier = Modifier.size(28.dp)
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                contentDescription = if (swipeIndex < swipeList.lastIndex) "Siguiente versión" else "Regenerar nueva versión",
                                tint = if (canGoRight) {
                                    if (swipeIndex < swipeList.lastIndex) kuro.textSecondary else kuro.accentSecondary
                                } else {
                                    kuro.textMuted.copy(alpha = 0.35f)
                                },
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }

                AnimatedVisibility(visible = showActions) {
                    val hasCachedTranslation = translation != null &&
                        translation.translatedText.isNotBlank() &&
                        translation.error == null
                    val matchesCurrentTxModel = hasCachedTranslation && translation?.modelKey == currentTxModelKey
                    val isShowingTranslation = hasCachedTranslation && translation!!.isVisible
                    val displayedText = if (isShowingTranslation) translation!!.translatedText else renderedText

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier.padding(top = 4.dp)
                    ) {
                        if (!message.isError) {
                            IconButton(
                                onClick = {
                                    if (matchesCurrentTxModel) onToggleTranslationVisible() else onTranslate()
                                },
                                enabled = translation?.isLoading != true,
                                modifier = Modifier.size(32.dp)
                            ) {
                                if (translation?.isLoading == true) {
                                    CircularProgressIndicator(
                                        strokeWidth = 1.8.dp,
                                        color = kuro.accent,
                                        modifier = Modifier.size(15.dp)
                                    )
                                } else {
                                    Icon(
                                        imageVector = Icons.Default.Translate,
                                        contentDescription = "Traducir",
                                        tint = if (isShowingTranslation) kuro.accentSecondary else kuro.textMuted,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                            if (hasCachedTranslation && translation?.isLoading != true) {
                                IconButton(
                                    onClick = onRetranslate,
                                    modifier = Modifier.size(32.dp)
                                ) {
                                    Icon(
                                        Icons.Default.Refresh,
                                        contentDescription = "Retraducir con modelo actual",
                                        tint = kuro.textMuted,
                                        modifier = Modifier.size(15.dp)
                                    )
                                }
                            }
                        }
                        IconButton(
                            onClick = { clipboard.setText(AnnotatedString(displayedText)) },
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(Icons.Default.ContentCopy, contentDescription = "Copiar", tint = kuro.textMuted, modifier = Modifier.size(15.dp))
                        }
                        if (!message.isError) {
                            IconButton(onClick = onEdit, modifier = Modifier.size(32.dp)) {
                                Icon(Icons.Default.Edit, contentDescription = "Editar", tint = kuro.textMuted, modifier = Modifier.size(15.dp))
                            }
                        }
                        if (canRegenerate) {
                            IconButton(onClick = onRegenerate, modifier = Modifier.size(32.dp)) {
                                Icon(Icons.Default.Refresh, contentDescription = "Regenerar", tint = kuro.accentSecondary, modifier = Modifier.size(15.dp))
                            }
                        }
                        IconButton(onClick = onDelete, modifier = Modifier.size(32.dp)) {
                            Icon(Icons.Default.Delete, contentDescription = "Eliminar", tint = kuro.danger.copy(alpha = 0.85f), modifier = Modifier.size(15.dp))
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
    appearance: AiChatAppearance
) {
    val kuro = LocalKuroColors.current
    val pulse = rememberInfiniteTransition(label = "stream_pulse")
    val dotAlpha by pulse.animateFloat(
        initialValue = 0.35f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(550, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "dot_alpha"
    )
    Row(
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth(0.95f)
    ) {
        CharacterAvatarBadge(
            name = character.name,
            avatarPath = character.avatarPath,
            size = 30.dp,
            highlightBorder = true,
            modifier = Modifier.padding(top = 2.dp)
        )
        Surface(
            color = parseHexColor(appearance.assistantBubbleHex, kuro.bgCard).copy(alpha = 0.95f),
            shape = RoundedCornerShape(topStart = 6.dp, topEnd = 16.dp, bottomStart = 16.dp, bottomEnd = 16.dp),
            modifier = Modifier
                .weight(1f)
                .border(
                    1.dp,
                    kuro.accent.copy(alpha = 0.5f),
                    RoundedCornerShape(topStart = 6.dp, topEnd = 16.dp, bottomStart = 16.dp, bottomEnd = 16.dp)
                )
        ) {
            if (streaming.partialText.isEmpty()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)
                ) {
                    repeat(3) { idx ->
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .alpha(((dotAlpha + idx * 0.2f) % 1f).coerceIn(0.3f, 1f))
                                .clip(CircleShape)
                                .background(kuro.accentSecondary)
                        )
                    }
                    Spacer(Modifier.width(4.dp))
                    Text("Generando respuesta…", style = MaterialTheme.typography.bodySmall, color = kuro.textSecondary)
                }
            } else {
                AiChatRichMessageContent(
                    text = streaming.partialText,
                    appearance = appearance,
                    isStreaming = true,
                    modifier = Modifier.padding(horizontal = 13.dp, vertical = 10.dp)
                )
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
