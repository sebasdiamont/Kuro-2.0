package com.example.ui.screens

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.view.ViewGroup
import android.webkit.ConsoleMessage
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ClearAll
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SaveAlt
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.web.ChromeExtensionCompatibility
import com.example.data.web.ChromeExtensionEngine
import com.example.data.web.InstalledChromeExtension
import com.example.ui.theme.KuroMonoFont
import com.example.ui.theme.LocalKuroColors
import com.example.ui.theme.LocalKuroStrings
import com.example.ui.theme.t
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ChromeExtensionsManagerSheet(
    onOpenChromeWebStore: () -> Unit,
    onOpenExtensionModal: (ext: InstalledChromeExtension, openOptions: Boolean) -> Unit,
    onReloadActiveTab: () -> Unit,
    onShowMessage: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val kuro = LocalKuroColors.current
    val s = LocalKuroStrings.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    LaunchedEffect(Unit) {
        ChromeExtensionEngine.ensureInitialized(context)
    }

    val extensions by ChromeExtensionEngine.extensionsFlow.collectAsState()
    var inputQuery by remember { mutableStateOf("") }
    var isInstalling by remember { mutableStateOf(false) }
    var installStatus by remember { mutableStateOf<String?>(null) }
    var installError by remember { mutableStateOf<String?>(null) }
    var showCompatibilityInfo by remember { mutableStateOf(false) }
    var expandedExtId by remember { mutableStateOf<String?>(null) }

    val localPackageLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null && !isInstalling) {
            isInstalling = true
            installError = null
            installStatus = s.t("Leyendo archivo local...", "Reading local file...")
            scope.launch {
                val res = ChromeExtensionEngine.installFromUri(context, uri) { st ->
                    installStatus = st
                }
                isInstalling = false
                installStatus = null
                res.onSuccess { ext ->
                    onShowMessage(s.t("Extensión instalada: ${ext.name}", "Extension installed: ${ext.name}"))
                    onReloadActiveTab()
                }.onFailure { err ->
                    installError = err.message ?: s.t("No se pudo instalar el archivo.", "Could not install file.")
                }
            }
        }
    }

    fun startInstallFromText() {
        val raw = inputQuery.trim()
        if (raw.isBlank() || isInstalling) return
        isInstalling = true
        installError = null
        installStatus = s.t("Preparando descarga CRX/ZIP...", "Preparing CRX/ZIP download...")
        scope.launch {
            val res = ChromeExtensionEngine.installFromInput(context, raw) { st ->
                installStatus = st
            }
            isInstalling = false
            installStatus = null
            res.onSuccess { ext ->
                inputQuery = ""
                onShowMessage(s.t("Extensión instalada: ${ext.name}", "Extension installed: ${ext.name}"))
                onReloadActiveTab()
            }.onFailure { err ->
                installError = err.message ?: s.t("No se pudo instalar la extensión.", "Could not install extension.")
            }
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = kuro.bgCard,
        dragHandle = null
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp, vertical = 16.dp)
                .testTag("chrome_extensions_sheet")
        ) {
            // Header
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Default.Extension,
                        contentDescription = null,
                        tint = kuro.accent,
                        modifier = Modifier.size(22.dp)
                    )
                    Column {
                        Text(
                            text = s.t("Extensiones de Chrome", "Chrome Extensions"),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = kuro.textPrimary
                        )
                        Text(
                            text = s.t(
                                "${extensions.count { it.enabled }} activas · ${extensions.size} instaladas",
                                "${extensions.count { it.enabled }} active · ${extensions.size} installed"
                            ),
                            fontFamily = KuroMonoFont,
                            style = MaterialTheme.typography.labelSmall,
                            color = kuro.textMuted
                        )
                    }
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            onDismiss()
                            onOpenChromeWebStore()
                        },
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.heightIn(min = 40.dp)
                    ) {
                        Icon(Icons.Default.Public, null, tint = kuro.accent, modifier = Modifier.size(15.dp))
                        Spacer(modifier = Modifier.width(5.dp))
                        Text(
                            text = "Web Store",
                            style = MaterialTheme.typography.labelSmall,
                            color = kuro.accent,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                    IconButton(onClick = onDismiss, modifier = Modifier.size(44.dp)) {
                        Icon(Icons.Default.Close, null, tint = kuro.textSecondary, modifier = Modifier.size(20.dp))
                    }
                }
            }
            HorizontalDivider(thickness = 0.75.dp, color = kuro.borderSubtle)

            // Install Section
            Surface(
                color = kuro.bgSurface,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(0.75.dp, kuro.border, RoundedCornerShape(14.dp))
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.padding(14.dp)
                ) {
                    Text(
                        text = s.t("Agregar cualquier extensión de Chrome", "Add any Chrome extension"),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = kuro.textPrimary
                    )
                    OutlinedTextField(
                        value = inputQuery,
                        onValueChange = {
                            inputQuery = it
                            if (installError != null) installError = null
                        },
                        singleLine = true,
                        enabled = !isInstalling,
                        placeholder = {
                            Text(
                                text = s.t(
                                    "URL de Chrome Web Store, ID (32 letras) o enlace .crx/.zip",
                                    "Chrome Web Store URL, 32-char ID, or .crx/.zip link"
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = kuro.textMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = kuro.accent,
                            unfocusedBorderColor = kuro.border,
                            focusedTextColor = kuro.textPrimary,
                            unfocusedTextColor = kuro.textPrimary,
                            cursorColor = kuro.accent
                        ),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("chrome_ext_input")
                    )

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Button(
                            onClick = { startInstallFromText() },
                            enabled = inputQuery.isNotBlank() && !isInstalling,
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = kuro.accent,
                                contentColor = Color.White
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 42.dp)
                                .testTag("chrome_ext_install_btn")
                        ) {
                            if (isInstalling) {
                                CircularProgressIndicator(
                                    color = Color.White,
                                    strokeWidth = 2.dp,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = s.t("Instalando...", "Installing..."),
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold
                                )
                            } else {
                                Icon(Icons.Default.SaveAlt, null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = s.t("Instalar URL / ID", "Install URL / ID"),
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }

                        OutlinedButton(
                            onClick = {
                                if (!isInstalling) {
                                    localPackageLauncher.launch(
                                        arrayOf(
                                            "application/x-chrome-extension",
                                            "application/zip",
                                            "application/octet-stream",
                                            "*/*"
                                        )
                                    )
                                }
                            },
                            enabled = !isInstalling,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .heightIn(min = 42.dp)
                                .testTag("chrome_ext_import_file_btn")
                        ) {
                            Icon(Icons.Default.UploadFile, null, tint = kuro.textPrimary, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = s.t(".crx / .zip", ".crx / .zip"),
                                style = MaterialTheme.typography.labelMedium,
                                color = kuro.textPrimary,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }

                    if (!installStatus.isNullOrBlank()) {
                        Text(
                            text = installStatus.orEmpty(),
                            style = MaterialTheme.typography.labelSmall,
                            color = kuro.accent
                        )
                    }
                    if (!installError.isNullOrBlank()) {
                        Surface(
                            color = kuro.danger.copy(alpha = 0.12f),
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = installError.orEmpty(),
                                style = MaterialTheme.typography.labelSmall,
                                color = kuro.danger,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { showCompatibilityInfo = !showCompatibilityInfo }
                            .padding(vertical = 2.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(Icons.Default.Info, null, tint = kuro.textMuted, modifier = Modifier.size(15.dp))
                            Text(
                                text = s.t("Compatibilidad del motor WebView en Android", "Android WebView engine compatibility"),
                                style = MaterialTheme.typography.labelSmall,
                                color = kuro.textSecondary
                            )
                        }
                        Icon(
                            imageVector = if (showCompatibilityInfo) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                            contentDescription = null,
                            tint = kuro.textMuted,
                            modifier = Modifier.size(18.dp)
                        )
                    }

                    AnimatedVisibility(visible = showCompatibilityInfo) {
                        Surface(
                            color = kuro.bgElevated,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(0.75.dp, kuro.border, RoundedCornerShape(10.dp))
                        ) {
                            Text(
                                text = s.t(
                                    "Puedes instalar cualquier extensión (Chrome Web Store, .crx o .zip). Kuro ejecuta de forma real scripts de contenido (document_start/end/idle), CSS, popups, páginas de opciones, chrome.storage persistente, mensajería runtime/tabs, i18n, scripts de fondo y reglas estáticas declarativeNetRequest. Las extensiones que dependan exclusivamente de APIs nativas C++ de Chrome escritorio (como debugger, proxy o nativeMessaging) se mostrarán como Limitadas.",
                                    "You can install any extension (Chrome Web Store, .crx, or .zip). Kuro executes real content scripts (document_start/end/idle), CSS, interactive popups, options pages, persistent chrome.storage, runtime/tabs messaging, i18n, background scripts, and static declarativeNetRequest rules. Extensions depending solely on desktop Chromium C++ APIs (like debugger, proxy, or nativeMessaging) will be flagged as Limited."
                                ),
                                style = MaterialTheme.typography.labelSmall,
                                color = kuro.textMuted,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    }
                }
            }

            // Installed List
            if (extensions.isEmpty()) {
                Surface(
                    color = kuro.bgSurface,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(0.75.dp, kuro.border, RoundedCornerShape(14.dp))
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(22.dp)
                    ) {
                        Icon(Icons.Default.Extension, null, tint = kuro.textMuted, modifier = Modifier.size(34.dp))
                        Text(
                            text = s.t("Aún no hay extensiones instaladas", "No extensions installed yet"),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = kuro.textPrimary
                        )
                        Text(
                            text = s.t(
                                "Abre la Chrome Web Store desde aquí o pega el enlace de cualquier extensión para instalarla.",
                                "Open Chrome Web Store from here or paste any extension link to install it."
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            color = kuro.textMuted
                        )
                    }
                }
            } else {
                Text(
                    text = s.t("Instaladas", "Installed"),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = kuro.textSecondary
                )

                extensions.forEach { ext ->
                    val expanded = expandedExtId == ext.id
                    val iconBmp = remember(ext.id, ext.iconRelPath) {
                        ChromeExtensionEngine.resolveIconFile(context, ext)?.let { f ->
                            runCatching { BitmapFactory.decodeFile(f.absolutePath) }.getOrNull()
                        }
                    }
                    val compatColor = when (ext.compatibility) {
                        ChromeExtensionCompatibility.FULL -> kuro.success
                        ChromeExtensionCompatibility.PARTIAL -> Color(0xFFF59E0B)
                        ChromeExtensionCompatibility.LIMITED -> kuro.danger
                    }
                    val compatLabel = when (ext.compatibility) {
                        ChromeExtensionCompatibility.FULL -> s.t("Compatible", "Compatible")
                        ChromeExtensionCompatibility.PARTIAL -> s.t("Parcial", "Partial")
                        ChromeExtensionCompatibility.LIMITED -> s.t("Limitada", "Limited")
                    }

                    Surface(
                        color = kuro.bgSurface,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(
                                width = if (ext.enabled) 1.dp else 0.75.dp,
                                color = if (ext.enabled) kuro.accent.copy(alpha = 0.65f) else kuro.border,
                                shape = RoundedCornerShape(14.dp)
                            )
                    ) {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.padding(12.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .size(40.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(kuro.bgElevated)
                                        .border(0.75.dp, kuro.border, RoundedCornerShape(10.dp))
                                ) {
                                    if (iconBmp != null) {
                                        Image(
                                            bitmap = iconBmp.asImageBitmap(),
                                            contentDescription = ext.name,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize().padding(4.dp)
                                        )
                                    } else {
                                        Icon(
                                            imageVector = Icons.Default.Extension,
                                            contentDescription = null,
                                            tint = if (ext.enabled) kuro.accent else kuro.textMuted,
                                            modifier = Modifier.size(22.dp)
                                        )
                                    }
                                }

                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = ext.name,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = kuro.textPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(
                                            text = "v${ext.version} · MV${ext.manifestVersion}",
                                            fontFamily = KuroMonoFont,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = kuro.textMuted
                                        )
                                        Text(
                                            text = "·",
                                            fontFamily = KuroMonoFont,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = kuro.textMuted
                                        )
                                        Text(
                                            text = compatLabel.uppercase(),
                                            fontFamily = KuroMonoFont,
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = compatColor
                                        )
                                    }
                                }

                                Switch(
                                    checked = ext.enabled,
                                    onCheckedChange = { enabled ->
                                        ChromeExtensionEngine.setExtensionEnabled(context, ext.id, enabled)
                                        onReloadActiveTab()
                                    },
                                    colors = SwitchDefaults.colors(
                                        checkedThumbColor = Color.White,
                                        checkedTrackColor = kuro.accent
                                    )
                                )
                            }

                            if (ext.description.isNotBlank()) {
                                Text(
                                    text = ext.description,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = kuro.textSecondary,
                                    maxLines = if (expanded) 6 else 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

                            HorizontalDivider(thickness = 0.75.dp, color = kuro.borderSubtle)

                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                if (ext.hasPopup) {
                                    OutlinedButton(
                                        onClick = { onOpenExtensionModal(ext, false) },
                                        enabled = ext.enabled,
                                        shape = RoundedCornerShape(10.dp),
                                        modifier = Modifier.heightIn(min = 38.dp)
                                    ) {
                                        Icon(Icons.Default.OpenInNew, null, tint = kuro.accent, modifier = Modifier.size(14.dp))
                                        Spacer(modifier = Modifier.width(5.dp))
                                        Text(
                                            text = s.t("Abrir popup", "Open popup"),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = kuro.accent,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            softWrap = false
                                        )
                                    }
                                }
                                if (ext.hasOptions) {
                                    OutlinedButton(
                                        onClick = { onOpenExtensionModal(ext, true) },
                                        enabled = ext.enabled,
                                        shape = RoundedCornerShape(10.dp),
                                        modifier = Modifier.heightIn(min = 38.dp)
                                    ) {
                                        Icon(Icons.Default.Settings, null, tint = kuro.textPrimary, modifier = Modifier.size(14.dp))
                                        Spacer(modifier = Modifier.width(5.dp))
                                        Text(
                                            text = s.t("Opciones", "Options"),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = kuro.textPrimary,
                                            maxLines = 1,
                                            softWrap = false
                                        )
                                    }
                                }
                                TextButton(
                                    onClick = { expandedExtId = if (expanded) null else ext.id },
                                    modifier = Modifier.heightIn(min = 38.dp)
                                ) {
                                    Text(
                                        text = if (expanded) s.t("Ocultar detalles", "Hide details") else s.t("Detalles", "Details"),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = kuro.textSecondary,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                                IconButton(
                                    onClick = {
                                        ChromeExtensionEngine.uninstallExtension(context, ext.id)
                                        onShowMessage(s.t("Extensión eliminada", "Extension removed"))
                                        onReloadActiveTab()
                                    },
                                    modifier = Modifier.size(40.dp)
                                ) {
                                    Icon(Icons.Default.DeleteOutline, s.t("Eliminar", "Delete"), tint = kuro.danger, modifier = Modifier.size(18.dp))
                                }
                            }

                            AnimatedVisibility(visible = expanded) {
                                Surface(
                                    color = kuro.bgElevated,
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .border(0.75.dp, kuro.border, RoundedCornerShape(10.dp))
                                ) {
                                    Column(
                                        verticalArrangement = Arrangement.spacedBy(5.dp),
                                        modifier = Modifier.padding(10.dp)
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Icon(
                                                imageVector = if (ext.compatibility == ChromeExtensionCompatibility.FULL) Icons.Default.CheckCircle else Icons.Default.Warning,
                                                contentDescription = null,
                                                tint = compatColor,
                                                modifier = Modifier.size(14.dp)
                                            )
                                            Text(
                                                text = ext.compatibilitySummary,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = kuro.textPrimary
                                            )
                                        }
                                        Text(
                                            text = "ID: ${ext.id} · ${ext.sourceLabel}",
                                            fontFamily = KuroMonoFont,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = kuro.textMuted
                                        )
                                        Text(
                                            text = s.t(
                                                "Scripts: ${ext.contentScripts.size} · Reglas DNR: ${ext.dnrRuleCount} · Fondo: ${if (ext.hasBackground) "Sí" else "No"}",
                                                "Scripts: ${ext.contentScripts.size} · DNR rules: ${ext.dnrRuleCount} · Background: ${if (ext.hasBackground) "Yes" else "No"}"
                                            ),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = kuro.textSecondary
                                        )
                                        if (ext.permissions.isNotEmpty()) {
                                            Text(
                                                text = s.t("Permisos: ", "Permissions: ") + ext.permissions.joinToString(", "),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = kuro.textMuted
                                            )
                                        }
                                        if (ext.unsupportedApis.isNotEmpty()) {
                                            Text(
                                                text = s.t("No disponible en WebView: ", "Unavailable in WebView: ") + ext.unsupportedApis.joinToString(", "),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = kuro.danger
                                            )
                                        }
                                        TextButton(
                                            onClick = {
                                                ChromeExtensionEngine.clearExtensionStorage(context, ext.id)
                                                onShowMessage(s.t("Datos de ${ext.name} borrados", "Cleared storage for ${ext.name}"))
                                            }
                                        ) {
                                            Icon(Icons.Default.ClearAll, null, tint = kuro.textSecondary, modifier = Modifier.size(15.dp))
                                            Spacer(modifier = Modifier.width(5.dp))
                                            Text(
                                                text = s.t("Limpiar almacenamiento de extensión", "Clear extension storage"),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = kuro.textSecondary
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(6.dp))
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun ChromeExtensionWebModalDialog(
    extension: InstalledChromeExtension,
    openOptions: Boolean,
    onOpenTab: (String) -> Unit,
    onNavigateActiveTab: (String) -> Unit,
    onReloadActiveTab: () -> Unit,
    onSwitchToOptions: () -> Unit,
    onDismiss: () -> Unit
) {
    val kuro = LocalKuroColors.current
    val s = LocalKuroStrings.current
    val context = LocalContext.current

    val relPath = remember(extension.id, openOptions) {
        if (openOptions && extension.hasOptions) extension.optionsRelPath
        else extension.popupRelPath.ifBlank { extension.optionsRelPath }
    }
    val targetUrl = remember(extension.id, relPath) {
        ChromeExtensionEngine.getExtensionPageUrl(extension.id, relPath)
    }

    var reloadSeq by remember { mutableIntStateOf(0) }
    val webViewRef = remember { mutableStateOf<WebView?>(null) }

    DisposableEffect(extension.id) {
        onDispose {
            webViewRef.value?.let { wv ->
                ChromeExtensionEngine.unregisterWebView(wv)
                runCatching { wv.removeJavascriptInterface(ChromeExtensionEngine.JS_BRIDGE_NAME) }
                runCatching { wv.webViewClient = WebViewClient() }
                runCatching { wv.webChromeClient = null }
                runCatching { wv.stopLoading() }
                runCatching { (wv.parent as? ViewGroup)?.removeView(wv) }
                runCatching { wv.destroy() }
            }
            webViewRef.value = null
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            color = kuro.bgCard,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .heightIn(min = 340.dp, max = 560.dp)
                .border(0.75.dp, kuro.border, RoundedCornerShape(16.dp))
                .testTag("chrome_ext_modal_dialog")
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Default.Extension, null, tint = kuro.accent, modifier = Modifier.size(18.dp))
                        Column {
                            Text(
                                text = extension.name,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = kuro.textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = if (openOptions) s.t("Opciones", "Options") else "Popup",
                                fontFamily = KuroMonoFont,
                                style = MaterialTheme.typography.labelSmall,
                                color = kuro.textMuted
                            )
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = {
                                reloadSeq++
                                webViewRef.value?.reload()
                            },
                            modifier = Modifier.size(40.dp)
                        ) {
                            Icon(Icons.Default.Refresh, null, tint = kuro.textSecondary, modifier = Modifier.size(18.dp))
                        }
                        IconButton(
                            onClick = onDismiss,
                            modifier = Modifier.size(40.dp)
                        ) {
                            Icon(Icons.Default.Close, null, tint = kuro.textSecondary, modifier = Modifier.size(18.dp))
                        }
                    }
                }
                HorizontalDivider(thickness = 0.75.dp, color = kuro.borderSubtle)

                Box(modifier = Modifier.fillMaxWidth().weight(1f)) {
                    AndroidView(
                        factory = { ctx ->
                            WebView(ctx).apply {
                                layoutParams = ViewGroup.LayoutParams(
                                    ViewGroup.LayoutParams.MATCH_PARENT,
                                    ViewGroup.LayoutParams.MATCH_PARENT
                                )
                                settings.apply {
                                    javaScriptEnabled = true
                                    domStorageEnabled = true
                                    databaseEnabled = true
                                    allowFileAccess = false
                                    allowContentAccess = true
                                    mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                                    useWideViewPort = true
                                    loadWithOverviewMode = true
                                }
                                val bridge = ChromeExtensionEngine.createJavascriptBridge(
                                    context = ctx,
                                    onOpenTab = { url ->
                                        onOpenTab(url)
                                        onDismiss()
                                    },
                                    onNavigateActiveTab = onNavigateActiveTab,
                                    onReloadActiveTab = onReloadActiveTab,
                                    onOpenExtensionOptions = { onSwitchToOptions() }
                                )
                                addJavascriptInterface(bridge, ChromeExtensionEngine.JS_BRIDGE_NAME)
                                ChromeExtensionEngine.registerPopupWebView(extension.id, this)
                                webChromeClient = object : WebChromeClient() {
                                    override fun onCloseWindow(window: WebView?) {
                                        onDismiss()
                                    }

                                    override fun onConsoleMessage(consoleMessage: ConsoleMessage?): Boolean = true
                                }
                                webViewClient = object : WebViewClient() {
                                    override fun shouldInterceptRequest(
                                        view: WebView?,
                                        request: WebResourceRequest?
                                    ): WebResourceResponse? {
                                        val reqUrl = request?.url?.toString().orEmpty()
                                        return ChromeExtensionEngine.maybeInterceptRequest(
                                            context = ctx,
                                            reqUrl = reqUrl,
                                            pageUrl = targetUrl,
                                            resourceType = request?.requestHeaders?.get("Sec-Fetch-Dest").orEmpty()
                                        )
                                    }

                                    override fun shouldOverrideUrlLoading(
                                        view: WebView?,
                                        request: WebResourceRequest?
                                    ): Boolean {
                                        val next = request?.url?.toString().orEmpty()
                                        if (next.startsWith("http://", true) || next.startsWith("https://", true)) {
                                            val host = request?.url?.host.orEmpty()
                                            if (!host.equals(ChromeExtensionEngine.EXT_VIRTUAL_HOST, ignoreCase = true)) {
                                                onOpenTab(next)
                                                onDismiss()
                                                return true
                                            }
                                        }
                                        return false
                                    }
                                }
                                webViewRef.value = this
                                loadUrl(targetUrl)
                            }
                        },
                        update = { wv ->
                            if (wv.url != targetUrl && reloadSeq >= 0) {
                                // Initial or option switch
                                if (wv.url.isNullOrBlank()) {
                                    wv.loadUrl(targetUrl)
                                }
                            }
                        },
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun ChromeExtensionBackgroundHost(
    enabledBackgroundSignature: String,
    onOpenTab: (String) -> Unit,
    onNavigateActiveTab: (String) -> Unit,
    onReloadActiveTab: () -> Unit,
    onOpenExtensionOptions: (String) -> Unit
) {
    val context = LocalContext.current
    val hostUrl = remember { ChromeExtensionEngine.getAllBackgroundsHostUrl() }
    val webViewRef = remember { mutableStateOf<WebView?>(null) }

    DisposableEffect(Unit) {
        onDispose {
            webViewRef.value?.let { wv ->
                ChromeExtensionEngine.unregisterWebView(wv)
                runCatching { wv.removeJavascriptInterface(ChromeExtensionEngine.JS_BRIDGE_NAME) }
                runCatching { wv.webViewClient = WebViewClient() }
                runCatching { wv.stopLoading() }
                runCatching { (wv.parent as? ViewGroup)?.removeView(wv) }
                runCatching { wv.destroy() }
            }
            webViewRef.value = null
        }
    }

    LaunchedEffect(enabledBackgroundSignature) {
        if (enabledBackgroundSignature.isNotBlank()) {
            webViewRef.value?.loadUrl(hostUrl)
        }
    }

    Box(modifier = Modifier.size(1.dp).alpha(0f)) {
        AndroidView(
            factory = { ctx ->
                WebView(ctx).apply {
                    layoutParams = ViewGroup.LayoutParams(1, 1)
                    settings.apply {
                        javaScriptEnabled = true
                        domStorageEnabled = true
                        databaseEnabled = true
                        allowFileAccess = false
                        mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                    }
                    val bridge = ChromeExtensionEngine.createJavascriptBridge(
                        context = ctx,
                        onOpenTab = onOpenTab,
                        onNavigateActiveTab = onNavigateActiveTab,
                        onReloadActiveTab = onReloadActiveTab,
                        onOpenExtensionOptions = onOpenExtensionOptions
                    )
                    addJavascriptInterface(bridge, ChromeExtensionEngine.JS_BRIDGE_NAME)
                    ChromeExtensionEngine.registerBackgroundHostWebView(this)
                    webViewClient = object : WebViewClient() {
                        override fun shouldInterceptRequest(
                            view: WebView?,
                            request: WebResourceRequest?
                        ): WebResourceResponse? {
                            val reqUrl = request?.url?.toString().orEmpty()
                            return ChromeExtensionEngine.maybeInterceptRequest(
                                context = ctx,
                                reqUrl = reqUrl,
                                pageUrl = hostUrl,
                                resourceType = "script"
                            )
                        }
                    }
                    webViewRef.value = this
                    loadUrl(hostUrl)
                }
            },
            modifier = Modifier.size(1.dp)
        )
    }
}
