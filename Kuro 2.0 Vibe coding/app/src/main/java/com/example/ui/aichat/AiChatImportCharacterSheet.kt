package com.example.ui.aichat

import android.graphics.Bitmap
import android.view.ViewGroup
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.aichat.AiChatLinkImporter
import com.example.data.web.HiddenWebViewHost
import com.example.ui.theme.KuroMonoFont
import com.example.ui.theme.LocalKuroColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Unified character import sheet allowing users to cleanly pick between
 * importing from a public character web link (JanitorAI, Chub, PNG/JSON URL)
 * or importing a local JSON / PNG file (or pasting raw JSON).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AiChatImportCharacterSheet(
    state: AiChatUiState,
    onDismiss: () -> Unit,
    onPickJsonFile: () -> Unit,
    onImportRawJson: (String) -> Unit,
    onImportFromUrl: (String) -> Unit
) {
    val kuro = LocalKuroColors.current
    val clipboard = LocalClipboardManager.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    // 0 = Con enlace, 1 = Con JSON / PNG
    var selectedTab by remember { mutableIntStateOf(0) }
    var urlDraft by remember { mutableStateOf("") }
    var rawJsonDraft by remember { mutableStateOf("") }

    ModalBottomSheet(
        onDismissRequest = {
            if (!state.isImportingFromLink) onDismiss()
        },
        sheetState = sheetState,
        containerColor = kuro.bgSurface,
        dragHandle = null
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.84f)
        ) {
            // Header
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.FileUpload,
                    contentDescription = null,
                    tint = kuro.accentSecondary,
                    modifier = Modifier.size(22.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Importar personaje",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = kuro.textPrimary
                    )
                    Text(
                        text = "Elige importar mediante enlace web o archivo JSON / PNG",
                        style = MaterialTheme.typography.labelSmall,
                        color = kuro.textSecondary
                    )
                }
                IconButton(
                    onClick = onDismiss,
                    enabled = !state.isImportingFromLink
                ) {
                    Icon(Icons.Default.Close, contentDescription = "Cerrar", tint = kuro.textSecondary)
                }
            }

            // 2-tab chooser: Con enlace | Con JSON / PNG
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp)
            ) {
                val tabs = listOf(
                    Triple(0, Icons.Default.Link, "Con enlace" to "JanitorAI, Chub, PNG/JSON"),
                    Triple(1, Icons.Default.Description, "Con JSON / PNG" to "Archivo o texto pegado")
                )
                tabs.forEach { (idx, icon, labels) ->
                    val sel = selectedTab == idx
                    Surface(
                        color = if (sel) kuro.accentSubtle else kuro.bgCard,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .border(
                                width = if (sel) 1.25.dp else 0.75.dp,
                                color = if (sel) kuro.accent else kuro.borderSubtle,
                                shape = RoundedCornerShape(10.dp)
                            )
                            .clip(RoundedCornerShape(10.dp))
                            .clickable(enabled = !state.isImportingFromLink) { selectedTab = idx }
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp)
                        ) {
                            Icon(
                                imageVector = icon,
                                contentDescription = null,
                                tint = if (sel) kuro.accentSecondary else kuro.textMuted,
                                modifier = Modifier.size(18.dp)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = labels.first,
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.Bold,
                                    color = if (sel) kuro.accentSecondary else kuro.textPrimary,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = labels.second,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = kuro.textMuted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }

            HorizontalDivider(thickness = 0.75.dp, color = kuro.borderSubtle, modifier = Modifier.padding(top = 10.dp))

            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp)
            ) {
                if (!state.errorMessage.isNullOrBlank()) {
                    Surface(
                        color = kuro.danger.copy(alpha = 0.14f),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(0.75.dp, kuro.danger.copy(alpha = 0.55f), RoundedCornerShape(12.dp))
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.padding(12.dp)
                        ) {
                            Icon(Icons.Default.Warning, contentDescription = null, tint = kuro.danger, modifier = Modifier.size(18.dp))
                            Text(
                                text = state.errorMessage,
                                style = MaterialTheme.typography.bodySmall,
                                color = kuro.textPrimary
                            )
                        }
                    }
                }

                if (selectedTab == 0) {
                    AiChatSectionCard(
                        title = "Importar desde página web o tarjeta",
                        subtitle = "Pega el enlace público del bot. Kuro entra a la página para extraer nombre, avatar, personalidad, escenario, saludos y ejemplos."
                    ) {
                        OutlinedTextField(
                            value = urlDraft,
                            onValueChange = { urlDraft = it },
                            label = { Text("Enlace del personaje") },
                            placeholder = { Text("https://janitorai.com/characters/...") },
                            singleLine = true,
                            enabled = !state.isImportingFromLink,
                            trailingIcon = {
                                Row {
                                    if (urlDraft.isNotEmpty() && !state.isImportingFromLink) {
                                        IconButton(onClick = { urlDraft = "" }) {
                                            Icon(Icons.Default.Close, contentDescription = "Limpiar", tint = kuro.textMuted, modifier = Modifier.size(18.dp))
                                        }
                                    }
                                    IconButton(
                                        onClick = {
                                            val clip = clipboard.getText()?.text?.trim().orEmpty()
                                            if (clip.isNotEmpty()) urlDraft = clip
                                        },
                                        enabled = !state.isImportingFromLink
                                    ) {
                                        Icon(Icons.Default.ContentPaste, contentDescription = "Pegar enlace", tint = kuro.accentSecondary, modifier = Modifier.size(18.dp))
                                    }
                                }
                            },
                            shape = RoundedCornerShape(12.dp),
                            colors = kuroTextFieldColors(kuro),
                            modifier = Modifier.fillMaxWidth()
                        )

                        if (state.isImportingFromLink) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(kuro.bgElevated)
                                    .padding(horizontal = 12.dp, vertical = 10.dp)
                            ) {
                                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = kuro.accentSecondary)
                                Text(
                                    text = state.importProgressMessage ?: "Extrayendo datos del personaje…",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = kuro.textPrimary
                                )
                            }
                        }

                        Button(
                            onClick = { onImportFromUrl(urlDraft) },
                            enabled = !state.isImportingFromLink && urlDraft.isNotBlank(),
                            colors = ButtonDefaults.buttonColors(containerColor = kuro.accent),
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(vertical = 13.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = if (state.isImportingFromLink) "Extrayendo…" else "Extraer e importar personaje",
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    AiChatSectionCard(
                        title = "Compatibilidad y protección Cloudflare",
                        subtitle = "Funciona con JanitorAI, Chub.ai, CharacterHub, JannyAI, SpicyChat, enlaces .json y tarjetas PNG V2/V3."
                    ) {
                        Text(
                            text = "Si una página muestra verificación humana (Cloudflare / +18), se abrirá una vista web integrada para que completes el toque y se extraerá el personaje automáticamente.",
                            style = MaterialTheme.typography.labelSmall,
                            color = kuro.textMuted
                        )
                    }
                } else {
                    AiChatSectionCard(
                        title = "Seleccionar archivo JSON o tarjeta PNG",
                        subtitle = "Compatible con tarjetas de SillyTavern (V2 / V3), TavernAI, Pygmalion y exportaciones de Kuro."
                    ) {
                        Button(
                            onClick = onPickJsonFile,
                            colors = ButtonDefaults.buttonColors(containerColor = kuro.accent),
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(vertical = 13.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Default.FileUpload, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Elegir archivo (.json / .png)", fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                        }
                    }

                    AiChatSectionCard(
                        title = "O pegar JSON directamente",
                        subtitle = "Si copiaste el contenido JSON del personaje, pégalo aquí para crearlo sin guardar un archivo."
                    ) {
                        OutlinedTextField(
                            value = rawJsonDraft,
                            onValueChange = { rawJsonDraft = it },
                            placeholder = { Text("{\"name\": \"...\", \"personality\": \"...\"}") },
                            minLines = 4,
                            maxLines = 8,
                            textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = KuroMonoFont),
                            shape = RoundedCornerShape(12.dp),
                            colors = kuroTextFieldColors(kuro),
                            modifier = Modifier.fillMaxWidth()
                        )
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            OutlinedButton(
                                onClick = {
                                    val clip = clipboard.getText()?.text.orEmpty()
                                    if (clip.isNotBlank()) rawJsonDraft = clip
                                },
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Default.ContentPaste, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Pegar", maxLines = 1, softWrap = false)
                            }
                            Button(
                                onClick = { onImportRawJson(rawJsonDraft) },
                                enabled = rawJsonDraft.isNotBlank(),
                                shape = RoundedCornerShape(10.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = kuro.accent),
                                modifier = Modifier.weight(1.4f)
                            ) {
                                Text("Importar texto JSON", fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Interactive WebView fallback dialog shown when a public character site
 * (e.g. JanitorAI) blocks headless extraction with Cloudflare Turnstile or an age gate.
 * Injects the same fetch/XHR sniffer and automatically imports the character once loaded.
 */
@Composable
fun AiChatInteractiveLinkImportDialog(
    url: String,
    reason: String?,
    onCancel: () -> Unit,
    onExtracted: (com.example.data.aichat.AiChatLinkImportResult) -> Unit
) {
    val kuro = LocalKuroColors.current
    val scope = rememberCoroutineScope()
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var currentPageUrl by remember(url) { mutableStateOf(url) }
    var pageTitle by remember { mutableStateOf("Cargando página…") }
    var isExtractingNow by remember { mutableStateOf(false) }
    var manualFeedback by remember { mutableStateOf<String?>(null) }
    var completed by remember { mutableStateOf(false) }

    DisposableEffect(Unit) {
        onDispose {
            webViewRef?.let { wv ->
                runCatching {
                    wv.stopLoading()
                    wv.destroy()
                }
            }
            webViewRef = null
        }
    }

    // Automatic extraction watcher: checks every 850ms if Cloudflare cleared & character loaded
    LaunchedEffect(url, webViewRef) {
        val wv = webViewRef ?: return@LaunchedEffect
        while (isActive && !completed) {
            delay(850L)
            if (completed) break
            val extracted = AiChatLinkImporter.tryExtractFromLiveWebView(
                webView = wv,
                pageUrl = currentPageUrl,
                allowNetworkApiAssist = true
            )
            if (extracted != null && !completed) {
                completed = true
                onExtracted(extracted)
                break
            }
        }
    }

    Dialog(
        onDismissRequest = onCancel,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            color = kuro.bgBase,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier
                .fillMaxWidth(0.96f)
                .fillMaxHeight(0.92f)
                .border(0.75.dp, kuro.borderSubtle, RoundedCornerShape(16.dp))
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Toolbar
                Surface(color = kuro.bgSurface, modifier = Modifier.fillMaxWidth()) {
                    Column {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 8.dp)
                        ) {
                            Icon(Icons.Default.Public, contentDescription = null, tint = kuro.accentSecondary, modifier = Modifier.size(20.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Verificación web · Extraer personaje",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = kuro.textPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = pageTitle,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = kuro.textSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            TextButton(
                                onClick = {
                                    val wv = webViewRef ?: return@TextButton
                                    if (isExtractingNow || completed) return@TextButton
                                    scope.launch {
                                        isExtractingNow = true
                                        manualFeedback = null
                                        val res = AiChatLinkImporter.tryExtractFromLiveWebView(
                                            webView = wv,
                                            pageUrl = currentPageUrl,
                                            allowNetworkApiAssist = true
                                        )
                                        isExtractingNow = false
                                        if (res != null && !completed) {
                                            completed = true
                                            onExtracted(res)
                                        } else {
                                            manualFeedback = "Aún no se detecta el personaje. Espera a que termine de cargar la ficha e inténtalo de nuevo."
                                        }
                                    }
                                },
                                enabled = !isExtractingNow
                            ) {
                                if (isExtractingNow) {
                                    CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp, color = kuro.accentSecondary)
                                    Spacer(Modifier.width(6.dp))
                                }
                                Text("Extraer", color = kuro.accentSecondary, fontWeight = FontWeight.Bold)
                            }
                            IconButton(
                                onClick = { webViewRef?.reload() },
                                modifier = Modifier.size(34.dp)
                            ) {
                                Icon(Icons.Default.Refresh, contentDescription = "Recargar", tint = kuro.textSecondary, modifier = Modifier.size(18.dp))
                            }
                            IconButton(
                                onClick = onCancel,
                                modifier = Modifier.size(34.dp)
                            ) {
                                Icon(Icons.Default.Close, contentDescription = "Cancelar", tint = kuro.textSecondary, modifier = Modifier.size(18.dp))
                            }
                        }
                        Surface(
                            color = kuro.accentSubtle.copy(alpha = 0.65f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = manualFeedback ?: reason ?: "Completa la verificación o espera a que cargue el personaje. Se extraerá automáticamente.",
                                style = MaterialTheme.typography.labelSmall,
                                color = kuro.textPrimary,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                            )
                        }
                        if (!completed) {
                            LinearProgressIndicator(
                                color = kuro.accent,
                                trackColor = kuro.bgElevated,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(2.dp)
                            )
                        }
                    }
                }

                // Live WebView
                AndroidView(
                    factory = { ctx ->
                        WebView(ctx).apply {
                            layoutParams = ViewGroup.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.MATCH_PARENT
                            )
                            HiddenWebViewHost.configureBrowserParitySettings(this, allowImages = true)
                            webViewClient = object : WebViewClient() {
                                override fun onPageStarted(view: WebView?, startedUrl: String?, favicon: Bitmap?) {
                                    if (!startedUrl.isNullOrBlank()) currentPageUrl = startedUrl
                                    view?.evaluateJavascript(AiChatLinkImporter.WEB_EXTRACTOR_HOOK_JS, null)
                                }

                                override fun onPageFinished(view: WebView?, loadedUrl: String?) {
                                    if (!loadedUrl.isNullOrBlank()) currentPageUrl = loadedUrl
                                    pageTitle = view?.title?.takeIf { it.isNotBlank() } ?: currentPageUrl
                                    view?.evaluateJavascript(AiChatLinkImporter.WEB_EXTRACTOR_HOOK_JS, null)
                                    HiddenWebViewHost.flushCookies()
                                }
                            }
                            loadUrl(url)
                            webViewRef = this
                        }
                    },
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                )
            }
        }
    }
}
