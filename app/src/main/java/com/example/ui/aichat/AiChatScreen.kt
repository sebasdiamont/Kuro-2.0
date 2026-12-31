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
import androidx.compose.foundation.gestures.detectTransformGestures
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
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.material.icons.filled.ArrowUpward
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
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SaveAlt
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.filled.ZoomIn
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
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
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
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.example.data.aichat.AI_CHAT_PROVIDER_ON_DEVICE_ID
import com.example.data.aichat.AiChatAppearance
import com.example.data.aichat.AiChatCharacter
import com.example.data.aichat.AiChatConversationSummary
import com.example.data.aichat.AiChatGeneratedImageMeta
import com.example.data.aichat.AiChatMessage
import com.example.data.aichat.AiChatPromptBuilder
import com.example.data.aichat.AiChatProviderFormat
import com.example.data.aichat.AiChatTextParser
import com.example.data.aichat.AiChatThinkingLevel
import com.example.data.model.TranslationProviderProfile
import com.example.ui.components.LocalFloatingGlassDockBottomPadding
import com.example.ui.components.LocalLiquidGlassActive
import com.example.ui.gen.GenViewModel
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
    genViewModel: GenViewModel,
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
    var headerOverflowOpen by remember { mutableStateOf(false) }
    var imageDialogLaunch by remember { mutableStateOf<Pair<ChatImageLaunchOrigin, AiChatMessage?>?>(null) }
    var fullscreenImageMeta by remember { mutableStateOf<AiChatGeneratedImageMeta?>(null) }
    var detailsImageMeta by remember { mutableStateOf<AiChatGeneratedImageMeta?>(null) }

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
    val lastMsgIsError = messages.lastOrNull { !it.isImageMessage }?.isError == true

    val isNearBottom by remember {
        derivedStateOf {
            val total = listState.layoutInfo.totalItemsCount
            val lastVisible = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            total == 0 || !listState.canScrollForward || lastVisible >= total - 2
        }
    }

    val showScrollToBottom by remember {
        derivedStateOf {
            val total = listState.layoutInfo.totalItemsCount
            val lastVisible = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            total > 0 && listState.canScrollForward && lastVisible < total - 1
        }
    }

    val lastMessageId = messages.lastOrNull()?.id
    val lastMessageIsUser = messages.lastOrNull()?.role == "user"

    LaunchedEffect(activeConversation?.id) {
        val totalItems = messageCount + (if (activeStreaming != null) 1 else 0)
        if (totalItems > 0) {
            listState.scrollToItem(totalItems - 1)
        }
    }

    LaunchedEffect(lastMessageId) {
        if (appearance.autoScroll && (isNearBottom || lastMessageIsUser)) {
            val totalItems = messageCount + (if (activeStreaming != null) 1 else 0)
            if (totalItems > 0) {
                listState.scrollToItem(totalItems - 1)
            }
        }
    }

    LaunchedEffect(streamingLen) {
        if (appearance.autoScroll && streamingLen > 0 && isNearBottom) {
            val totalItems = messageCount + (if (activeStreaming != null) 1 else 0)
            if (totalItems > 0) {
                listState.scrollToItem(totalItems - 1)
            }
        }
    }

    BackHandler(enabled = drawerOpen) {
        drawerOpen = false
    }

    val liquidGlassActive = LocalLiquidGlassActive.current
    Box(
        modifier = modifier
            .fillMaxSize()
            .then(if (liquidGlassActive) Modifier else Modifier.background(kuro.bgBase))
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
            // Strict structured header: (1) Drawer -> (2) Avatar -> (3) Name -> (4) Status -> (5) Chat Settings -> (6) Overflow Menu
            Surface(
                color = if (liquidGlassActive) {
                    kuro.bgBase.copy(alpha = if (hasBg) 0.42f else 0.24f)
                } else {
                    kuro.bgBase.copy(alpha = if (hasBg) 0.84f else 0.98f)
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Column {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(64.dp)
                            .padding(horizontal = 10.dp)
                    ) {
                        // (1) Drawer button capsule
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(40.dp)
                                .clip(RoundedCornerShape(13.dp))
                                .background(kuro.bgSurface.copy(alpha = 0.9f))
                                .border(0.75.dp, kuro.border.copy(alpha = 0.72f), RoundedCornerShape(13.dp))
                                .clickable { drawerOpen = true }
                        ) {
                            Icon(
                                imageVector = Icons.Default.Menu,
                                contentDescription = "Abrir personajes y chats",
                                tint = kuro.textSecondary,
                                modifier = Modifier.size(20.dp)
                            )
                        }

                        if (activeCharacter != null) {
                            // (2) Character avatar + (3) Character name + (4) Status pill
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(14.dp))
                                    .clickable { showChatModelsSheet = true }
                                    .padding(horizontal = 4.dp, vertical = 4.dp)
                            ) {
                                CharacterAvatarBadge(
                                    name = activeCharacter.name,
                                    avatarPath = activeCharacter.avatarPath,
                                    size = 38.dp,
                                    highlightBorder = true
                                )
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        text = activeCharacter.name,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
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
                                    val dotColor = if (isGenerating) kuro.accentSecondary else kuro.success
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(dotColor.copy(alpha = 0.12f))
                                            .padding(horizontal = 6.dp, vertical = 1.5.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(6.dp)
                                                .clip(CircleShape)
                                                .background(dotColor)
                                        )
                                        Text(
                                            text = statusSubtitle,
                                            fontFamily = KuroMonoFont,
                                            fontSize = 10.sp,
                                            color = if (isGenerating) kuro.accentSecondary else kuro.textSecondary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f, fill = false)
                                        )
                                    }
                                }
                            }

                            // (5) Character / Conversation settings capsule
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(kuro.bgSurface.copy(alpha = 0.9f))
                                    .border(0.75.dp, kuro.border.copy(alpha = 0.72f), RoundedCornerShape(12.dp))
                                    .clickable { showCharacterSettings = true }
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Tune,
                                    contentDescription = "Ajustes del personaje y chat",
                                    tint = kuro.textSecondary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }

                            // (6) Overflow Menu capsule
                            Box {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .size(38.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(kuro.bgSurface.copy(alpha = 0.9f))
                                        .border(0.75.dp, kuro.border.copy(alpha = 0.72f), RoundedCornerShape(12.dp))
                                        .clickable { headerOverflowOpen = true }
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.MoreVert,
                                        contentDescription = "Más opciones de conversación",
                                        tint = kuro.textSecondary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                                DropdownMenu(
                                    expanded = headerOverflowOpen,
                                    onDismissRequest = { headerOverflowOpen = false },
                                    containerColor = kuro.bgElevated
                                ) {
                                    DropdownMenuItem(
                                        text = { Text("Nueva conversación", style = MaterialTheme.typography.bodySmall, color = kuro.textPrimary) },
                                        leadingIcon = { Icon(Icons.Default.Add, contentDescription = null, tint = kuro.accentSecondary, modifier = Modifier.size(18.dp)) },
                                        onClick = {
                                            headerOverflowOpen = false
                                            aiChatViewModel.startNewConversation(activeCharacter.id)
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Cambiar modelo / traductor", style = MaterialTheme.typography.bodySmall, color = kuro.textPrimary) },
                                        leadingIcon = { Icon(Icons.Default.Memory, contentDescription = null, tint = kuro.textSecondary, modifier = Modifier.size(18.dp)) },
                                        onClick = {
                                            headerOverflowOpen = false
                                            showChatModelsSheet = true
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Inspector de contexto", style = MaterialTheme.typography.bodySmall, color = kuro.textPrimary) },
                                        leadingIcon = { Icon(Icons.Default.Visibility, contentDescription = null, tint = kuro.textSecondary, modifier = Modifier.size(18.dp)) },
                                        onClick = {
                                            headerOverflowOpen = false
                                            showPromptInspector = true
                                        }
                                    )
                                    HorizontalDivider(thickness = 0.75.dp, color = kuro.borderSubtle)
                                    DropdownMenuItem(
                                        text = { Text("Ajustes generales IA", style = MaterialTheme.typography.bodySmall, color = kuro.textPrimary) },
                                        leadingIcon = { Icon(Icons.Default.Settings, contentDescription = null, tint = kuro.textSecondary, modifier = Modifier.size(18.dp)) },
                                        onClick = {
                                            headerOverflowOpen = false
                                            generalSettingsInitialTab = 0
                                            showGeneralSettings = true
                                        }
                                    )
                                }
                            }
                        } else {
                            Text(
                                text = "Conversación IA",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = kuro.textPrimary,
                                modifier = Modifier.weight(1f)
                            )
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(kuro.bgSurface.copy(alpha = 0.9f))
                                    .border(0.75.dp, kuro.border.copy(alpha = 0.72f), RoundedCornerShape(12.dp))
                                    .clickable {
                                        generalSettingsInitialTab = 0
                                        showGeneralSettings = true
                                    }
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Settings,
                                    contentDescription = "Ajustes generales IA",
                                    tint = kuro.textSecondary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                    HorizontalDivider(thickness = 0.75.dp, color = kuro.borderSubtle.copy(alpha = 0.65f))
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
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.AutoAwesome,
                                contentDescription = null,
                                tint = kuro.accentSecondary,
                                modifier = Modifier.size(30.dp)
                            )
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
                                    shape = RoundedCornerShape(10.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = kuro.accent)
                                ) {
                                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Crear personaje", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                                }
                                OutlinedButton(
                                    onClick = { aiChatViewModel.openImportCharacterSheet() },
                                    shape = RoundedCornerShape(10.dp)
                                ) {
                                    Text("Importar", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                    }
                } else {
                    val lastAssistantId = remember(messages) {
                        messages.lastOrNull { it.role == "assistant" && !it.isGreeting && !it.isError && !it.isImageMessage }?.id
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
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        val currentTxModelKey = "${effective.translationProvider.id}:${effective.translationModelId}"
                        itemsIndexed(messages, key = { _, m -> m.id }) { index, msg ->
                            val imageMeta = msg.generatedImage
                            if (msg.isImageMessage && imageMeta != null) {
                                AiChatSystemImageCard(
                                    meta = imageMeta,
                                    onZoom = { fullscreenImageMeta = imageMeta },
                                    onDownload = { aiChatViewModel.exportChatImageToPictures(imageMeta) },
                                    onDetails = { detailsImageMeta = imageMeta },
                                    onDelete = { aiChatViewModel.deleteMessage(msg.id) }
                                )
                            } else {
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
                                    onGenerateImage = {
                                        imageDialogLaunch = ChatImageLaunchOrigin.MESSAGE_CONTEXT to msg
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
                            color = kuro.bgElevated,
                            shadowElevation = 2.dp,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .size(38.dp)
                                .border(0.75.dp, if (isGenerating) kuro.accent else kuro.border, RoundedCornerShape(10.dp))
                                .clip(RoundedCornerShape(10.dp))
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
                                    tint = if (isGenerating) kuro.accent else kuro.textPrimary,
                                    modifier = Modifier.size(20.dp)
                                )
                                if (isGenerating) {
                                    Box(
                                        modifier = Modifier
                                            .align(Alignment.TopEnd)
                                            .padding(5.dp)
                                            .size(6.dp)
                                            .clip(CircleShape)
                                            .background(kuro.accent)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // AI Studio-style rounded multi-line composer with thinking-level dropdown
            if (activeCharacter != null) {
                var composerMenuOpen by remember { mutableStateOf(false) }
                var personaSubmenuOpen by remember { mutableStateOf(false) }
                var thinkingMenuOpen by remember { mutableStateOf(false) }
                val activePersona = state.activePersona
                val defaultPersona = state.globalConfig.defaultPersonaId?.let { defId ->
                    state.globalConfig.personas.firstOrNull { it.id == defId }
                }
                val currentThinkingLevel = state.globalConfig.defaultGenerationParams.resolvedThinkingLevel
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
                        .background(
                            if (liquidGlassActive) {
                                kuro.bgBase.copy(alpha = if (hasBg) 0.38f else 0.20f)
                            } else {
                                kuro.bgBase.copy(alpha = if (hasBg) 0.78f else 0.96f)
                            }
                        )
                        .padding(
                            start = 12.dp,
                            end = 12.dp,
                            top = 6.dp,
                            bottom = 10.dp + LocalFloatingGlassDockBottomPadding.current
                        )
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
                        color = kuro.bgSurface.copy(alpha = 0.96f),
                        shape = RoundedCornerShape(20.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(
                                width = if (isGenerating) 1.25.dp else 0.85.dp,
                                color = if (isGenerating) kuro.accent.copy(alpha = 0.65f) else kuro.border.copy(alpha = 0.72f),
                                shape = RoundedCornerShape(20.dp)
                            )
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 14.dp, end = 10.dp, top = 12.dp, bottom = 8.dp)
                        ) {
                            // Top row: spacious multi-line input
                            Box(
                                contentAlignment = Alignment.CenterStart,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 38.dp, max = 140.dp)
                                    .padding(horizontal = 4.dp, vertical = 2.dp)
                            ) {
                                if (composerText.isEmpty()) {
                                    Text(
                                        text = when {
                                            lastMsgIsError -> "Escribe o pulsa reintentar…"
                                            else -> "Mensaje a ${activeCharacter.name}…"
                                        },
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = kuro.textMuted,
                                        maxLines = 2,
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

                            Spacer(Modifier.height(6.dp))

                            // Bottom row: existing left button + thinking level dropdown + circular send/stop button
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                // Preserved existing left tools button (no "+" added)
                                Box {
                                    Surface(
                                        color = kuro.bgInput.copy(alpha = 0.6f),
                                        shape = RoundedCornerShape(10.dp),
                                        modifier = Modifier
                                            .size(36.dp)
                                            .border(0.75.dp, kuro.borderSubtle, RoundedCornerShape(10.dp))
                                            .clip(RoundedCornerShape(10.dp))
                                            .clickable { composerMenuOpen = true }
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(
                                                imageVector = Icons.Default.MoreHoriz,
                                                contentDescription = "Opciones del mensaje",
                                                tint = kuro.textSecondary,
                                                modifier = Modifier.size(20.dp)
                                            )
                                        }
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
                                                HorizontalDivider(thickness = 0.75.dp, color = kuro.borderSubtle)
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
                                            HorizontalDivider(thickness = 0.75.dp, color = kuro.borderSubtle)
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
                                            HorizontalDivider(thickness = 0.75.dp, color = kuro.borderSubtle)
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

                                // Compact icon-only Image Generation button (defaults to last user message)
                                Surface(
                                    color = kuro.accentSubtle.copy(alpha = 0.85f),
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier
                                        .size(36.dp)
                                        .border(0.75.dp, kuro.accent.copy(alpha = 0.5f), RoundedCornerShape(10.dp))
                                        .clip(RoundedCornerShape(10.dp))
                                        .clickable {
                                            imageDialogLaunch = ChatImageLaunchOrigin.COMPOSER_BAR to null
                                        }
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = Icons.Default.Image,
                                            contentDescription = "Generar imagen",
                                            tint = kuro.accentSecondary,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }

                                Spacer(Modifier.weight(1f))

                                // Thinking level dropdown (replaces AI Studio's "Default ▾")
                                Box {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(10.dp))
                                            .clickable { thinkingMenuOpen = true }
                                            .padding(horizontal = 10.dp, vertical = 7.dp)
                                    ) {
                                        Text(
                                            text = currentThinkingLevel.shortLabel,
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.Medium,
                                            color = if (currentThinkingLevel == AiChatThinkingLevel.AUTO || currentThinkingLevel == AiChatThinkingLevel.OFF) {
                                                kuro.textSecondary
                                            } else {
                                                kuro.accentSecondary
                                            }
                                        )
                                        Icon(
                                            imageVector = Icons.Default.KeyboardArrowDown,
                                            contentDescription = "Nivel de pensamiento",
                                            tint = kuro.textSecondary,
                                            modifier = Modifier.size(17.dp)
                                        )
                                    }
                                    DropdownMenu(
                                        expanded = thinkingMenuOpen,
                                        onDismissRequest = { thinkingMenuOpen = false },
                                        containerColor = kuro.bgElevated,
                                        modifier = Modifier.widthIn(min = 215.dp, max = 260.dp)
                                    ) {
                                        Text(
                                            text = "Pensamiento del bot",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            color = kuro.textMuted,
                                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                                        )
                                        HorizontalDivider(thickness = 0.75.dp, color = kuro.borderSubtle)
                                        AiChatThinkingLevel.entries.forEach { level ->
                                            val isSelected = level == currentThinkingLevel
                                            DropdownMenuItem(
                                                text = {
                                                    Column {
                                                        Text(
                                                            text = level.menuLabel,
                                                            style = MaterialTheme.typography.bodySmall,
                                                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                                            color = if (isSelected) kuro.accentSecondary else kuro.textPrimary
                                                        )
                                                        Text(
                                                            text = level.descriptionEs,
                                                            style = MaterialTheme.typography.labelSmall,
                                                            color = kuro.textMuted
                                                        )
                                                    }
                                                },
                                                trailingIcon = {
                                                    if (isSelected) {
                                                        Icon(
                                                            imageVector = Icons.Default.Check,
                                                            contentDescription = null,
                                                            tint = kuro.accentSecondary,
                                                            modifier = Modifier.size(16.dp)
                                                        )
                                                    }
                                                },
                                                onClick = {
                                                    thinkingMenuOpen = false
                                                    aiChatViewModel.setQuickThinkingLevel(level)
                                                }
                                            )
                                        }
                                    }
                                }

                                // Smart primary action: Stop / Send (↑) / Retry
                                if (isGenerating) {
                                    Surface(
                                        color = kuro.danger,
                                        shape = RoundedCornerShape(10.dp),
                                        modifier = Modifier
                                            .size(36.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .clickable { aiChatViewModel.stopGeneration(activeConversation?.id) }
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(
                                                imageVector = Icons.Default.Stop,
                                                contentDescription = "Detener respuesta",
                                                tint = Color.White,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }
                                } else {
                                    val hasText = composerText.isNotBlank()
                                    val actionBg = when {
                                        hasText -> kuro.accent
                                        lastMsgIsError -> kuro.danger.copy(alpha = 0.85f)
                                        else -> kuro.bgInput.copy(alpha = 0.78f)
                                    }
                                    val actionTint = when {
                                        hasText || lastMsgIsError -> Color.White
                                        else -> kuro.textSecondary
                                    }
                                    Surface(
                                        color = actionBg,
                                        shape = RoundedCornerShape(10.dp),
                                        modifier = Modifier
                                            .size(36.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .clickable {
                                                val payload = composerText
                                                if (aiChatViewModel.sendMessage(payload, allowEmpty = true)) {
                                                    composerText = ""
                                                }
                                            }
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(
                                                imageVector = if (!hasText && lastMsgIsError) {
                                                    Icons.Default.Refresh
                                                } else {
                                                    Icons.Default.ArrowUpward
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
            shape = RoundedCornerShape(16.dp),
            containerColor = kuro.bgElevated,
            title = { Text("Editar mensaje", color = kuro.textPrimary) },
            text = {
                OutlinedTextField(
                    value = draft,
                    onValueChange = { draft = it },
                    minLines = 3,
                    maxLines = 8,
                    shape = RoundedCornerShape(10.dp),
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
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = kuro.accent)
                ) { Text("Guardar", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis) }
            },
            dismissButton = {
                TextButton(
                    onClick = { editingMessage = null },
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Text("Cancelar", color = kuro.textSecondary, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                }
            }
        )
    }

    // Rename conversation dialog
    renamingConversation?.let { summary ->
        var draftTitle by remember(summary.id) { mutableStateOf(summary.title) }
        AlertDialog(
            onDismissRequest = { renamingConversation = null },
            shape = RoundedCornerShape(16.dp),
            containerColor = kuro.bgElevated,
            title = { Text("Renombrar conversación", color = kuro.textPrimary) },
            text = {
                OutlinedTextField(
                    value = draftTitle,
                    onValueChange = { draftTitle = it.take(80) },
                    singleLine = true,
                    shape = RoundedCornerShape(10.dp),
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
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = kuro.accent)
                ) { Text("Guardar", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis) }
            },
            dismissButton = {
                TextButton(
                    onClick = { renamingConversation = null },
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Text("Cancelar", color = kuro.textSecondary, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                }
            }
        )
    }

    // Contextual Image Generation modal (from composer bar OR specific message contextual menu)
    imageDialogLaunch?.let { (origin, lockedMsg) ->
        AiChatImageGenDialog(
            origin = origin,
            lockedMessage = lockedMsg,
            allChatMessages = messages,
            characterName = activeCharacter?.name,
            userName = state.effectiveUserName,
            aiChatViewModel = aiChatViewModel,
            genViewModel = genViewModel,
            onDismiss = { imageDialogLaunch = null }
        )
    }

    // Full-screen pinch-zoom viewer for independent chat "Imagen" cards
    fullscreenImageMeta?.let { meta ->
        AiChatSystemImageZoomDialog(
            meta = meta,
            onDownload = { aiChatViewModel.exportChatImageToPictures(meta) },
            onDismiss = { fullscreenImageMeta = null }
        )
    }

    // Technical generation metadata modal for independent chat "Imagen" cards
    detailsImageMeta?.let { meta ->
        AiChatSystemImageDetailsDialog(
            meta = meta,
            onDownload = { aiChatViewModel.exportChatImageToPictures(meta) },
            onDismiss = { detailsImageMeta = null }
        )
    }
}

@Composable
private fun AiChatSystemImageCard(
    meta: AiChatGeneratedImageMeta,
    onZoom: () -> Unit,
    onDownload: () -> Unit,
    onDetails: () -> Unit,
    onDelete: () -> Unit
) {
    val kuro = LocalKuroColors.current
    val shape = RoundedCornerShape(14.dp)
    val file = remember(meta.localFilePath) { File(meta.localFilePath) }
    val fileExists = remember(meta.localFilePath) { file.exists() }
    val ratio = remember(meta.width, meta.height) {
        if (meta.width > 0 && meta.height > 0) (meta.width.toFloat() / meta.height.toFloat()).coerceIn(0.45f, 2.2f)
        else 1f
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp)
    ) {
        Surface(
            color = kuro.bgSurface.copy(alpha = 0.96f),
            shape = shape,
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .widthIn(max = 420.dp)
                .border(0.75.dp, kuro.accent.copy(alpha = 0.42f), shape)
                .clip(shape)
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                // Independent header: strictly inline editorial "Imagen" label (no character identity, no micro-badge)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(kuro.bgElevated.copy(alpha = 0.72f))
                        .padding(horizontal = 12.dp, vertical = 9.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Image,
                        contentDescription = null,
                        tint = kuro.accentSecondary,
                        modifier = Modifier.size(15.dp)
                    )
                    Text(
                        text = "Imagen · ${meta.providerName.ifBlank { "Generador Kuro" }}",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = kuro.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    if (meta.width > 0 && meta.height > 0) {
                        Text(
                            text = "${meta.width}×${meta.height}",
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = KuroMonoFont,
                            color = kuro.textMuted
                        )
                    }
                }

                HorizontalDivider(thickness = 0.75.dp, color = kuro.borderSubtle)

                if (fileExists) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(ratio)
                            .heightIn(max = 460.dp)
                            .background(kuro.bgBase)
                            .clickable { onZoom() }
                    ) {
                        AsyncImage(
                            model = file,
                            contentDescription = meta.positivePrompt.ifBlank { "Imagen generada" },
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxSize()
                        )
                        Surface(
                            color = Color.Black.copy(alpha = 0.62f),
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .padding(8.dp)
                                .border(0.75.dp, Color.White.copy(alpha = 0.22f), RoundedCornerShape(8.dp))
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.ZoomIn,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(12.dp)
                                )
                                Text(
                                    text = "Ampliar",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontSize = 10.sp,
                                    color = Color.White,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                    }
                } else {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(140.dp)
                            .background(kuro.bgBase)
                            .padding(16.dp)
                    ) {
                        Text(
                            text = "El archivo de imagen ya no existe en el almacenamiento local.",
                            style = MaterialTheme.typography.bodySmall,
                            color = kuro.textMuted
                        )
                    }
                }

                val subCaption = listOfNotNull(
                    meta.styleLabel.takeIf { it.isNotBlank() && it != "Sin estilo" },
                    meta.modelName.takeIf { it.isNotBlank() }
                ).joinToString(" · ")
                if (subCaption.isNotBlank() || meta.positivePrompt.isNotBlank()) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        if (subCaption.isNotBlank()) {
                            Text(
                                text = subCaption,
                                style = MaterialTheme.typography.labelSmall,
                                color = kuro.accentSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (meta.positivePrompt.isNotBlank()) {
                            Text(
                                text = meta.positivePrompt,
                                style = MaterialTheme.typography.bodySmall,
                                color = kuro.textSecondary,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                HorizontalDivider(thickness = 0.75.dp, color = kuro.borderSubtle)

                // Independent action bar: Ampliar / Descargar / Detalles / Eliminar
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 6.dp, vertical = 4.dp)
                ) {
                    TextButton(
                        onClick = onZoom,
                        enabled = fileExists,
                        shape = RoundedCornerShape(8.dp),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        Icon(Icons.Default.ZoomIn, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Ampliar", style = MaterialTheme.typography.labelSmall, maxLines = 1, softWrap = false)
                    }
                    TextButton(
                        onClick = onDownload,
                        enabled = fileExists,
                        shape = RoundedCornerShape(8.dp),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        Icon(Icons.Default.SaveAlt, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Guardar", style = MaterialTheme.typography.labelSmall, maxLines = 1, softWrap = false)
                    }
                    TextButton(
                        onClick = onDetails,
                        shape = RoundedCornerShape(8.dp),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        Icon(Icons.Default.Info, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Detalles", style = MaterialTheme.typography.labelSmall, maxLines = 1, softWrap = false)
                    }
                    IconButton(
                        onClick = onDelete,
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Delete,
                            contentDescription = "Eliminar imagen",
                            tint = kuro.danger.copy(alpha = 0.85f),
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AiChatSystemImageZoomDialog(
    meta: AiChatGeneratedImageMeta,
    onDownload: () -> Unit,
    onDismiss: () -> Unit
) {
    val kuro = LocalKuroColors.current
    var scale by remember { mutableFloatStateOf(1f) }
    var offsetX by remember { mutableFloatStateOf(0f) }
    var offsetY by remember { mutableFloatStateOf(0f) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.94f))
                .pointerInput(Unit) {
                    detectTransformGestures { _, pan, zoom, _ ->
                        val nextScale = (scale * zoom).coerceIn(1f, 4.5f)
                        scale = nextScale
                        if (nextScale > 1.05f) {
                            offsetX += pan.x
                            offsetY += pan.y
                        } else {
                            offsetX = 0f
                            offsetY = 0f
                        }
                    }
                }
        ) {
            AsyncImage(
                model = File(meta.localFilePath),
                contentDescription = meta.positivePrompt,
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer(
                        scaleX = scale,
                        scaleY = scale,
                        translationX = offsetX,
                        translationY = offsetY
                    )
            )

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(14.dp)
            ) {
                Surface(
                    color = kuro.bgElevated.copy(alpha = 0.90f),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .border(0.75.dp, kuro.borderSubtle, RoundedCornerShape(10.dp))
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { onDownload() }
                ) {
                    Icon(
                        imageVector = Icons.Default.SaveAlt,
                        contentDescription = "Descargar imagen",
                        tint = Color.White,
                        modifier = Modifier.padding(10.dp).size(20.dp)
                    )
                }
                Surface(
                    color = kuro.bgElevated.copy(alpha = 0.90f),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .border(0.75.dp, kuro.borderSubtle, RoundedCornerShape(10.dp))
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { onDismiss() }
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Cerrar vista",
                        tint = Color.White,
                        modifier = Modifier.padding(10.dp).size(20.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun AiChatSystemImageDetailsDialog(
    meta: AiChatGeneratedImageMeta,
    onDownload: () -> Unit,
    onDismiss: () -> Unit
) {
    val kuro = LocalKuroColors.current
    @Suppress("DEPRECATION")
    val clipboard = LocalClipboardManager.current
    var copiedPrompt by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(16.dp),
        containerColor = kuro.bgElevated,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Default.Image, contentDescription = null, tint = kuro.accentSecondary, modifier = Modifier.size(20.dp))
                Text("Detalles de la imagen", color = kuro.textPrimary)
            }
        },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                val infoLines = listOfNotNull(
                    "Proveedor" to meta.providerName.ifBlank { "—" },
                    "Modelo" to meta.modelName.ifBlank { "Predeterminado" },
                    "Resolución" to if (meta.width > 0 && meta.height > 0) "${meta.width}×${meta.height} (${meta.aspectRatio})" else meta.aspectRatio,
                    meta.styleLabel.takeIf { it.isNotBlank() }?.let { "Estilo" to it },
                    meta.seed?.let { "Seed" to it.toString() },
                    if (meta.steps > 0) "Pasos / CFG" to "${meta.steps} pasos · CFG ${meta.guidanceScale}" else null,
                    "Origen" to when (meta.sourceKind) {
                        "message_context" -> "Mensaje contextual"
                        "manual_prompt" -> "Prompt manual"
                        "composer_last_user" -> "Último mensaje del usuario"
                        "composer_custom_message" -> "Mensaje elegido desde barra"
                        else -> meta.sourceKind.ifBlank { "Chat" }
                    },
                    if (meta.interpretedByAi) "Interpretación IA" to "Activada" else null
                )
                infoLines.forEach { (k, v) ->
                    Row(
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(k, style = MaterialTheme.typography.labelSmall, color = kuro.textMuted)
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = v,
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = if (k in setOf("Resolución", "Seed", "Pasos / CFG")) KuroMonoFont else MaterialTheme.typography.labelSmall.fontFamily,
                            fontWeight = FontWeight.SemiBold,
                            color = kuro.textPrimary
                        )
                    }
                }
                if (meta.positivePrompt.isNotBlank()) {
                    HorizontalDivider(thickness = 0.75.dp, color = kuro.borderSubtle)
                    Text("Prompt utilizado", style = MaterialTheme.typography.labelSmall, color = kuro.accentSecondary, fontWeight = FontWeight.Bold)
                    Text(meta.positivePrompt, style = MaterialTheme.typography.bodySmall, color = kuro.textPrimary)
                }
                if (meta.negativePrompt.isNotBlank()) {
                    Text("Prompt negativo", style = MaterialTheme.typography.labelSmall, color = kuro.textMuted, fontWeight = FontWeight.Bold)
                    Text(meta.negativePrompt, style = MaterialTheme.typography.bodySmall, color = kuro.textSecondary)
                }
                if (meta.sourceExcerpt.isNotBlank()) {
                    HorizontalDivider(thickness = 0.75.dp, color = kuro.borderSubtle)
                    Text("Mensaje de referencia", style = MaterialTheme.typography.labelSmall, color = kuro.textMuted, fontWeight = FontWeight.Bold)
                    Text(meta.sourceExcerpt, style = MaterialTheme.typography.bodySmall, fontStyle = FontStyle.Italic, color = kuro.textSecondary)
                }
            }
        },
        confirmButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(
                    onClick = {
                        clipboard.setText(AnnotatedString(meta.positivePrompt))
                        copiedPrompt = true
                    },
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Text(
                        text = if (copiedPrompt) "Prompt copiado" else "Copiar prompt",
                        color = kuro.accentSecondary,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Button(
                    onClick = {
                        onDownload()
                        onDismiss()
                    },
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = kuro.accent)
                ) {
                    Text("Descargar", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, shape = RoundedCornerShape(10.dp)) {
                Text("Cerrar", color = kuro.textSecondary, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
            }
        }
    )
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
    swipeList: List<String>,
    swipeIndex: Int,
    canRegenerate: Boolean,
    canContinue: Boolean,
    translation: AiChatMessageTranslation?,
    currentTxModelKey: String,
    onToggleActions: () -> Unit,
    onLongPressActions: () -> Unit,
    onGenerateImage: () -> Unit,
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
    var showThinking by remember(message.id) { mutableStateOf(false) }
    var contextMenuOpen by remember(message.id) { mutableStateOf(false) }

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

    // Clean editorial message layout: subtle tonal contrast without double-boxed headers
    val cardShape = RoundedCornerShape(12.dp)
    val cardColor = when {
        message.isError -> kuro.danger.copy(alpha = 0.12f)
        isUser -> parseHexColor(appearance.userBubbleHex, kuro.bgElevated)
        else -> parseHexColor(appearance.assistantBubbleHex, kuro.bgSurface)
    }
    val cardBorderColor = when {
        message.isError -> kuro.danger.copy(alpha = 0.45f)
        isUser -> kuro.border
        else -> kuro.borderSubtle
    }

    val hasCachedTranslationHeader = translation != null &&
        translation.translatedText.isNotBlank() &&
        translation.error == null
    val matchesCurrentTxModelHeader = hasCachedTranslationHeader && translation?.modelKey == currentTxModelKey
    val isShowingTranslationHeader = hasCachedTranslationHeader && translation!!.isVisible
    val displayedCopyText = if (isShowingTranslationHeader) translation!!.translatedText else renderedText

    val copyPayload = remember(displayedCopyText, isUser) {
        if (isUser) {
            displayedCopyText
        } else {
            val parsedCopy = AiChatTextParser.splitThinking(displayedCopyText)
            parsedCopy.answer.ifBlank { parsedCopy.thinking }
        }
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier.fillMaxWidth()
    ) {
        Surface(
            color = cardColor,
            shape = cardShape,
            modifier = Modifier
                .fillMaxWidth()
                .border(0.75.dp, cardBorderColor, cardShape)
                .clip(cardShape)
                .combinedClickable(
                    onClick = { onToggleActions() },
                    onLongClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        onLongPressActions()
                        if (!message.isError) contextMenuOpen = true
                    }
                )
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                // Clean speaker header row with subtle left rail indicator for assistant
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 12.dp, end = 6.dp, top = 8.dp, bottom = 4.dp)
                ) {
                    if (isUser) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(26.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(kuro.bgInput)
                                .border(0.75.dp, kuro.borderSubtle, RoundedCornerShape(8.dp))
                        ) {
                            Text(
                                text = userName.trim().take(1).uppercase().ifEmpty { "U" },
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = kuro.textPrimary
                            )
                        }
                    } else {
                        CharacterAvatarBadge(
                            name = character.name,
                            avatarPath = character.avatarPath,
                            size = 30.dp,
                            highlightBorder = true
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = if (isUser) userName else character.name,
                                style = MaterialTheme.typography.labelLarge,
                                color = if (isUser) kuro.textPrimary else kuro.accentSecondary,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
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

                    if (!message.isError) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(0.dp)
                        ) {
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
                                    onClick = onGenerateImage,
                                    modifier = Modifier.size(30.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Image,
                                        contentDescription = "Generar imagen",
                                        tint = kuro.accentSecondary,
                                        modifier = Modifier.size(15.dp)
                                    )
                                }
                                IconButton(
                                    onClick = {
                                        clipboard.setText(AnnotatedString(copyPayload))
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
                                        if (matchesCurrentTxModelHeader) onToggleTranslationVisible() else onTranslate()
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
                                            tint = if (isShowingTranslationHeader) kuro.accentSecondary else kuro.textMuted,
                                            modifier = Modifier.size(14.dp)
                                        )
                                    }
                                }
                            }

                            // Unified contextual menu available on EVERY message (user & character)
                            Box {
                                IconButton(
                                    onClick = { contextMenuOpen = true },
                                    modifier = Modifier.size(30.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.MoreVert,
                                        contentDescription = "Acciones del mensaje",
                                        tint = kuro.textMuted,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                                DropdownMenu(
                                    expanded = contextMenuOpen,
                                    onDismissRequest = { contextMenuOpen = false },
                                    containerColor = kuro.bgElevated
                                ) {
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                "Generar imagen",
                                                style = MaterialTheme.typography.bodySmall,
                                                fontWeight = FontWeight.SemiBold,
                                                color = kuro.accentSecondary
                                            )
                                        },
                                        leadingIcon = {
                                            Icon(Icons.Default.Image, contentDescription = null, tint = kuro.accentSecondary, modifier = Modifier.size(18.dp))
                                        },
                                        onClick = {
                                            contextMenuOpen = false
                                            onGenerateImage()
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Copiar", style = MaterialTheme.typography.bodySmall, color = kuro.textPrimary) },
                                        leadingIcon = { Icon(Icons.Default.ContentCopy, contentDescription = null, tint = kuro.textSecondary, modifier = Modifier.size(17.dp)) },
                                        onClick = {
                                            contextMenuOpen = false
                                            clipboard.setText(AnnotatedString(copyPayload))
                                            copiedFeedback = true
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                text = if (matchesCurrentTxModelHeader) {
                                                    if (isShowingTranslationHeader) "Ver original" else "Ver traducción"
                                                } else "Traducir",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = kuro.textPrimary
                                            )
                                        },
                                        leadingIcon = { Icon(Icons.Default.Translate, contentDescription = null, tint = kuro.textSecondary, modifier = Modifier.size(17.dp)) },
                                        onClick = {
                                            contextMenuOpen = false
                                            if (matchesCurrentTxModelHeader) onToggleTranslationVisible() else onTranslate()
                                        }
                                    )
                                    if (canRegenerate) {
                                        DropdownMenuItem(
                                            text = { Text("Regenerar", style = MaterialTheme.typography.bodySmall, color = kuro.textPrimary) },
                                            leadingIcon = { Icon(Icons.Default.Refresh, contentDescription = null, tint = kuro.textSecondary, modifier = Modifier.size(17.dp)) },
                                            onClick = {
                                                contextMenuOpen = false
                                                onRegenerate()
                                            }
                                        )
                                    }
                                    if (canContinue) {
                                        DropdownMenuItem(
                                            text = { Text("Continuar", style = MaterialTheme.typography.bodySmall, color = kuro.textPrimary) },
                                            leadingIcon = { Icon(Icons.Default.FastForward, contentDescription = null, tint = kuro.textSecondary, modifier = Modifier.size(17.dp)) },
                                            onClick = {
                                                contextMenuOpen = false
                                                onContinue()
                                            }
                                        )
                                    }
                                    DropdownMenuItem(
                                        text = { Text("Editar", style = MaterialTheme.typography.bodySmall, color = kuro.textPrimary) },
                                        leadingIcon = { Icon(Icons.Default.Edit, contentDescription = null, tint = kuro.textSecondary, modifier = Modifier.size(17.dp)) },
                                        onClick = {
                                            contextMenuOpen = false
                                            onEdit()
                                        }
                                    )
                                    HorizontalDivider(thickness = 0.75.dp, color = kuro.borderSubtle)
                                    DropdownMenuItem(
                                        text = { Text("Eliminar", style = MaterialTheme.typography.bodySmall, color = kuro.danger) },
                                        leadingIcon = { Icon(Icons.Default.Delete, contentDescription = null, tint = kuro.danger, modifier = Modifier.size(17.dp)) },
                                        onClick = {
                                            contextMenuOpen = false
                                            onDelete()
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
                if (!isUser) {
                    HorizontalDivider(
                        thickness = 0.5.dp,
                        color = kuro.accent.copy(alpha = 0.22f),
                        modifier = Modifier.padding(horizontal = 12.dp)
                    )
                }

                Column(modifier = Modifier.fillMaxWidth()) {
                    Box(modifier = Modifier.fillMaxWidth()) {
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
                                        color = kuro.accent.copy(alpha = 0.16f),
                                        shape = RoundedCornerShape(8.dp),
                                        modifier = Modifier
                                            .border(0.75.dp, kuro.accent.copy(alpha = 0.45f), RoundedCornerShape(8.dp))
                                            .clip(RoundedCornerShape(8.dp))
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
                                                color = kuro.accentSecondary,
                                                maxLines = 1,
                                                softWrap = false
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
                            val parsedMsg = remember(displayedText, isUser) {
                                if (isUser) null else AiChatTextParser.splitThinking(displayedText)
                            }
                            val thinkingText = parsedMsg?.thinking.orEmpty()
                            val answerText = parsedMsg?.answer ?: displayedText

                            Column {
                                if (thinkingText.isNotBlank()) {
                                    val arrowRotation by animateFloatAsState(
                                        targetValue = if (showThinking) 180f else 0f,
                                        animationSpec = tween(durationMillis = 180),
                                        label = "think_arrow"
                                    )
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(
                                                start = 10.dp,
                                                end = 10.dp,
                                                top = 8.dp,
                                                bottom = if (answerText.isNotBlank()) 0.dp else 10.dp
                                            )
                                    ) {
                                        Surface(
                                            color = kuro.bgInput.copy(alpha = 0.55f),
                                            shape = RoundedCornerShape(8.dp),
                                            modifier = Modifier
                                                .border(0.75.dp, kuro.borderSubtle, RoundedCornerShape(8.dp))
                                                .clip(RoundedCornerShape(8.dp))
                                                .clickable { showThinking = !showThinking }
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Default.AutoAwesome,
                                                    contentDescription = null,
                                                    tint = kuro.accentSecondary.copy(alpha = 0.85f),
                                                    modifier = Modifier.size(12.dp)
                                                )
                                                Text(
                                                    text = if (showThinking) "Ocultar pensamiento" else "Ver pensamiento",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = kuro.textSecondary,
                                                    fontWeight = FontWeight.Medium
                                                )
                                                Icon(
                                                    imageVector = Icons.Default.ExpandMore,
                                                    contentDescription = if (showThinking) "Contraer pensamiento" else "Expandir pensamiento",
                                                    tint = kuro.textSecondary,
                                                    modifier = Modifier
                                                        .size(15.dp)
                                                        .rotate(arrowRotation)
                                                )
                                            }
                                        }
                                        AnimatedVisibility(visible = showThinking) {
                                            Surface(
                                                color = kuro.bgInput.copy(alpha = 0.38f),
                                                shape = RoundedCornerShape(10.dp),
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(top = 6.dp)
                                                    .border(0.75.dp, kuro.borderSubtle, RoundedCornerShape(10.dp))
                                            ) {
                                                Text(
                                                    text = thinkingText,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    fontStyle = FontStyle.Italic,
                                                    color = kuro.textSecondary,
                                                    lineHeight = 18.sp,
                                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                                if (answerText.isNotBlank()) {
                                    AiChatRichMessageContent(
                                        text = answerText,
                                        appearance = appearance,
                                        modifier = Modifier.padding(
                                            start = 14.dp,
                                            end = 14.dp,
                                            top = if (thinkingText.isNotBlank()) 8.dp else 11.dp,
                                            bottom = 11.dp
                                        )
                                    )
                                } else if (thinkingText.isNotBlank()) {
                                    Text(
                                        text = "Solo generó pensamiento interno.",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontStyle = FontStyle.Italic,
                                        color = kuro.textMuted,
                                        modifier = Modifier.padding(start = 14.dp, end = 14.dp, top = 6.dp, bottom = 10.dp)
                                    )
                                }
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

                    // Bottom swipe/reroll bar for character & greeting versions
                    if (!message.isError && !isUser && (swipeList.size > 1 || (canRegenerate && showActions))) {
                        HorizontalDivider(thickness = 0.75.dp, color = cardBorderColor.copy(alpha = 0.35f))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.End,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 4.dp)
                        ) {
                            IconButton(
                                onClick = onSwipePrev,
                                enabled = !isGenerating && swipeIndex > 0,
                                modifier = Modifier.size(30.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                                    contentDescription = "Versión anterior",
                                    tint = if (!isGenerating && swipeIndex > 0) kuro.textSecondary else kuro.textMuted.copy(alpha = 0.32f),
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            Text(
                                text = "${swipeIndex + 1} / ${swipeList.size}",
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
                                modifier = Modifier.size(30.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                    contentDescription = if (swipeIndex < swipeList.lastIndex) "Siguiente versión" else "Regenerar",
                                    tint = if (canGoRight) kuro.accentSecondary else kuro.textMuted.copy(alpha = 0.32f),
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
    var elapsedSeconds by remember(streaming.conversationId, streaming.startedAtMs) {
        mutableIntStateOf(((System.currentTimeMillis() - streaming.startedAtMs) / 1000L).toInt().coerceAtLeast(0))
    }
    LaunchedEffect(streaming.conversationId, streaming.startedAtMs, streaming.partialText.isEmpty()) {
        while (streaming.partialText.isEmpty()) {
            elapsedSeconds = ((System.currentTimeMillis() - streaming.startedAtMs) / 1000L).toInt().coerceAtLeast(0)
            delay(1_000L)
        }
    }
    val cardShape = RoundedCornerShape(12.dp)
    Surface(
        color = parseHexColor(appearance.assistantBubbleHex, kuro.bgSurface),
        shape = cardShape,
        modifier = Modifier
            .fillMaxWidth()
            .border(0.75.dp, kuro.accent.copy(alpha = 0.38f), cardShape)
            .clip(cardShape)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(9.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp)
            ) {
                CharacterAvatarBadge(
                    name = character.name,
                    avatarPath = character.avatarPath,
                    size = 30.dp,
                    highlightBorder = true
                )
                Text(
                    text = character.name,
                    style = MaterialTheme.typography.labelLarge,
                    color = kuro.accentSecondary,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            HorizontalDivider(
                thickness = 0.5.dp,
                color = kuro.accent.copy(alpha = 0.22f),
                modifier = Modifier.padding(horizontal = 12.dp)
            )
            Box(modifier = Modifier.fillMaxWidth()) {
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
                        val statusLabel = when {
                            isLoadingModel && elapsedSeconds >= 1 -> "Cargando modelo… (${elapsedSeconds}s)"
                            isLoadingModel -> "Cargando modelo…"
                            elapsedSeconds >= 2 -> "Generando respuesta… (${elapsedSeconds}s)"
                            else -> null
                        }
                        if (statusLabel != null) {
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = statusLabel,
                                style = MaterialTheme.typography.labelSmall,
                                color = kuro.textMuted
                            )
                        }
                    }
                } else {
                    val parsedStream = remember(streaming.partialText) {
                        AiChatTextParser.splitThinking(streaming.partialText)
                    }
                    if (parsedStream.answer.isNotBlank()) {
                        Column {
                            if (parsedStream.thinking.isNotBlank()) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                                    modifier = Modifier.padding(start = 12.dp, end = 12.dp, top = 8.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.AutoAwesome,
                                        contentDescription = null,
                                        tint = kuro.accentSecondary.copy(alpha = 0.8f),
                                        modifier = Modifier.size(12.dp)
                                    )
                                    Text(
                                        text = "Pensamiento oculto",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = kuro.textMuted
                                    )
                                }
                            }
                            AiChatRichMessageContent(
                                text = parsedStream.answer,
                                appearance = appearance,
                                isStreaming = true,
                                modifier = Modifier.padding(
                                    start = 14.dp,
                                    end = 14.dp,
                                    top = if (parsedStream.thinking.isNotBlank()) 6.dp else 11.dp,
                                    bottom = 11.dp
                                )
                            )
                        }
                    } else {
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
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = "Pensando…",
                                style = MaterialTheme.typography.labelSmall,
                                color = kuro.textMuted
                            )
                        }
                    }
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
            shadowElevation = 6.dp,
            shape = RoundedCornerShape(topEnd = 16.dp, bottomEnd = 16.dp),
            modifier = Modifier
                .widthIn(min = 260.dp, max = 336.dp)
                .width(drawerWidthDp)
                .fillMaxHeight()
                .offset { IntOffset(effectiveOffset.roundToInt(), 0) }
                .border(0.75.dp, kuro.borderSubtle, RoundedCornerShape(topEnd = 16.dp, bottomEnd = 16.dp))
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
                    shape = RoundedCornerShape(10.dp),
                    colors = kuroTextFieldColors(kuro),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 4.dp)
                )

                // Create character button
                Button(
                    onClick = onCreateCharacter,
                    colors = ButtonDefaults.buttonColors(containerColor = kuro.accent),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Crear personaje", fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                }

                HorizontalDivider(thickness = 0.75.dp, color = kuro.borderSubtle, modifier = Modifier.padding(top = 4.dp))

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
                                .border(
                                    width = if (isActive) 1.25.dp else 0.75.dp,
                                    color = if (isActive) kuro.accent else kuro.borderSubtle,
                                    shape = RoundedCornerShape(12.dp)
                                )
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
                HorizontalDivider(thickness = 0.75.dp, color = kuro.borderSubtle)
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
                    .padding(horizontal = 16.dp, vertical = 14.dp)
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
                        text = if (activeSlot == 0) {
                            "Mensajes: ${state.activeChatModelDisplayLabel}"
                        } else {
                            "Traducción: ${if (effective.usesSeparateTranslationModel) state.activeTranslationModelDisplayLabel else "Igual que mensajes"}"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = kuro.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Default.Close, contentDescription = "Cerrar", tint = kuro.textSecondary)
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 10.dp)
            ) {
                AiChatSegmentedTabs(
                    options = listOf("Para mensajes", "Para traducir"),
                    selectedIndex = activeSlot,
                    onSelect = { activeSlot = it }
                )
            }

            HorizontalDivider(thickness = 0.75.dp, color = kuro.borderSubtle)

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
                            color = kuro.warning.copy(alpha = 0.12f),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(0.75.dp, kuro.warning.copy(alpha = 0.45f), RoundedCornerShape(12.dp))
                        ) {
                            Column(
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.padding(13.dp)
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
                                OutlinedButton(
                                    onClick = onManageProviders,
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Icon(Icons.Default.Key, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.size(6.dp))
                                    Text("Configurar clave / URL ahora", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                    }

                    AiChatSectionCard(
                        title = "Proveedor para mensajes",
                        subtitle = "Activo: ${activeProvider.name}"
                    ) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            providers.forEach { p ->
                                val sel = activeProvider.id == p.id
                                Surface(
                                    color = if (sel) kuro.accentSubtle else kuro.bgElevated,
                                    shape = RoundedCornerShape(8.dp),
                                    modifier = Modifier
                                        .border(
                                            width = if (sel) 1.25.dp else 0.75.dp,
                                            color = if (sel) kuro.accent else kuro.borderSubtle,
                                            shape = RoundedCornerShape(8.dp)
                                        )
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable {
                                            aiChatViewModel.selectGlobalProvider(p.id)
                                        }
                                ) {
                                    Text(
                                        text = p.name,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = if (sel) kuro.accentSecondary else kuro.textSecondary,
                                        maxLines = 1,
                                        softWrap = false,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                    )
                                }
                            }
                        }

                        if (activeProvider.format == AiChatProviderFormat.LOCAL_PRIVATE_MODEL) {
                            if (localModels.isEmpty()) {
                                OutlinedButton(
                                    onClick = onManageLocalModels,
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Icon(Icons.Default.FileDownload, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.size(6.dp))
                                    Text("Descargar o importar modelo privado", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                                }
                            } else {
                                AiChatGroupedListContainer {
                                    localModels.forEachIndexed { idx, m ->
                                        val isSel = effective.modelId == m.id
                                        AiChatProviderChoiceRow(
                                            title = m.displayName,
                                            subtitle = "${formatByteSize(m.fileSizeBytes)} · ${m.contextTokens} ctx",
                                            selected = isSel,
                                            onClick = { aiChatViewModel.selectDefaultLocalModel(m.id) }
                                        )
                                        if (idx < localModels.lastIndex) {
                                            HorizontalDivider(thickness = 0.75.dp, color = kuro.borderSubtle)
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
                                shape = RoundedCornerShape(10.dp),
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
                                                .border(0.75.dp, kuro.borderSubtle, RoundedCornerShape(8.dp))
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
                        title = "Modelo para traducir mensajes",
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
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier
                                    .border(
                                        width = if (!hasSeparateTx) 1.25.dp else 0.75.dp,
                                        color = if (!hasSeparateTx) kuro.accent else kuro.borderSubtle,
                                        shape = RoundedCornerShape(8.dp)
                                    )
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable {
                                        aiChatViewModel.setGlobalTranslationModel(null, null)
                                    }
                            ) {
                                Text(
                                    text = "Igual que mensajes",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (!hasSeparateTx) kuro.accentSecondary else kuro.textSecondary,
                                    maxLines = 1,
                                    softWrap = false,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                )
                            }
                            providers.forEach { p ->
                                val sel = hasSeparateTx && txProvider.id == p.id
                                Surface(
                                    color = if (sel) kuro.accentSubtle else kuro.bgElevated,
                                    shape = RoundedCornerShape(8.dp),
                                    modifier = Modifier
                                        .border(
                                            width = if (sel) 1.25.dp else 0.75.dp,
                                            color = if (sel) kuro.accent else kuro.borderSubtle,
                                            shape = RoundedCornerShape(8.dp)
                                        )
                                        .clip(RoundedCornerShape(8.dp))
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
                                        maxLines = 1,
                                        softWrap = false,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                    )
                                }
                            }
                        }

                        if (txProvider.format == AiChatProviderFormat.LOCAL_PRIVATE_MODEL) {
                            if (localModels.isEmpty()) {
                                OutlinedButton(
                                    onClick = onManageLocalModels,
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Icon(Icons.Default.FileDownload, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.size(6.dp))
                                    Text("Descargar o importar modelo privado", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                                }
                            } else {
                                AiChatGroupedListContainer {
                                    localModels.forEachIndexed { idx, m ->
                                        val isSel = effective.translationModelId == m.id && hasSeparateTx
                                        AiChatProviderChoiceRow(
                                            title = m.displayName,
                                            subtitle = "${formatByteSize(m.fileSizeBytes)} · ${m.contextTokens} ctx",
                                            selected = isSel,
                                            onClick = {
                                                aiChatViewModel.setGlobalTranslationModel(AI_CHAT_PROVIDER_ON_DEVICE_ID, m.id)
                                            }
                                        )
                                        if (idx < localModels.lastIndex) {
                                            HorizontalDivider(thickness = 0.75.dp, color = kuro.borderSubtle)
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
                                shape = RoundedCornerShape(10.dp),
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
                                                .border(0.75.dp, kuro.borderSubtle, RoundedCornerShape(8.dp))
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
                    OutlinedButton(
                        onClick = onManageLocalModels,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Modelos locales", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                    }
                    OutlinedButton(
                        onClick = onManageProviders,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Claves y APIs", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}
