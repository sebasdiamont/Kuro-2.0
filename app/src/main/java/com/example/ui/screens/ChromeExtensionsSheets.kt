package com.example.ui.screens

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.view.View
import android.view.ViewGroup
import android.webkit.ConsoleMessage
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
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
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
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
import androidx.compose.material.icons.filled.OpenInBrowser
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SaveAlt
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Tab
import androidx.compose.material.icons.filled.UploadFile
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
import androidx.compose.ui.graphics.Brush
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
    onOpenExtensionInTab: (ext: InstalledChromeExtension, openOptions: Boolean) -> Unit = { _, _ -> },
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
            verticalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp, vertical = 18.dp)
                .navigationBarsPadding()
                .testTag("chrome_extensions_sheet")
        ) {
            // Atmospheric Vibe Header
            Surface(
                color = kuro.bgElevated,
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(0.75.dp, kuro.accent.copy(alpha = 0.35f), RoundedCornerShape(18.dp))
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            Brush.horizontalGradient(
                                listOf(
                                    kuro.accent.copy(alpha = 0.14f),
                                    kuro.accentSecondary.copy(alpha = 0.08f),
                                    Color.Transparent
                                )
                            )
                        )
                        .padding(14.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(42.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(kuro.accent.copy(alpha = 0.16f))
                                    .border(0.75.dp, kuro.accent.copy(alpha = 0.4f), RoundedCornerShape(12.dp))
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Extension,
                                    contentDescription = null,
                                    tint = kuro.accent,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                            Column {
                                Text(
                                    text = s.t("Extensiones Chrome", "Chrome Extensions"),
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
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            OutlinedButton(
                                onClick = {
                                    onDismiss()
                                    onOpenChromeWebStore()
                                },
                                shape = RoundedCornerShape(10.dp),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                modifier = Modifier.heightIn(min = 38.dp)
                            ) {
                                Icon(Icons.Default.Public, null, tint = kuro.accent, modifier = Modifier.size(15.dp))
                                Spacer(modifier = Modifier.width(5.dp))
                                Text(
                                    text = "Store",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = kuro.accent,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                            IconButton(onClick = onDismiss, modifier = Modifier.size(40.dp)) {
                                Icon(Icons.Default.Close, null, tint = kuro.textSecondary, modifier = Modifier.size(20.dp))
                            }
                        }
                    }
                }
            }

            // Install Section
            Surface(
                color = kuro.bgSurface,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(0.75.dp, kuro.border, RoundedCornerShape(16.dp))
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.padding(14.dp)
                ) {
                    Text(
                        text = s.t("Instalar extensión", "Install extension"),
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
                                    "URL de Web Store, ID (32 letras) o enlace .crx/.zip",
                                    "Web Store URL, 32-char ID, or .crx/.zip link"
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
                                .heightIn(min = 44.dp)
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
                                .heightIn(min = 44.dp)
                                .testTag("chrome_ext_import_file_btn")
                        ) {
                            Icon(Icons.Default.UploadFile, null, tint = kuro.textPrimary, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = ".crx / .zip",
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
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(start = 10.dp, end = 4.dp, top = 6.dp, bottom = 6.dp)
                            ) {
                                Text(
                                    text = installError.orEmpty(),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = kuro.danger,
                                    modifier = Modifier.weight(1f)
                                )
                                IconButton(
                                    onClick = { installError = null },
                                    modifier = Modifier.size(28.dp)
                                ) {
                                    Icon(Icons.Default.Close, contentDescription = s.close, tint = kuro.danger, modifier = Modifier.size(16.dp))
                                }
                            }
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
                                text = s.t("Compatibilidad del motor WebView", "WebView engine compatibility"),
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
                                    "Cada extensión corre en su propio origen virtual seguro. Puedes abrir su Popup rápido o lanzarla en una pestaña dedicada del navegador para usarla a pantalla completa.",
                                    "Each extension runs inside its own isolated virtual origin. Open its quick Popup or launch it in a dedicated browser tab for full-screen use."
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
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(0.75.dp, kuro.border, RoundedCornerShape(16.dp))
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(24.dp)
                    ) {
                        Icon(Icons.Default.Extension, null, tint = kuro.textMuted, modifier = Modifier.size(36.dp))
                        Text(
                            text = s.t("Aún no hay extensiones instaladas", "No extensions installed yet"),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = kuro.textPrimary
                        )
                        Text(
                            text = s.t(
                                "Abre Chrome Web Store o importa un paquete .crx / .zip.",
                                "Open Chrome Web Store or import a .crx / .zip package."
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            color = kuro.textMuted
                        )
                    }
                }
            } else {
                Text(
                    text = s.t("INSTALADAS", "INSTALLED"),
                    fontFamily = KuroMonoFont,
                    style = MaterialTheme.typography.labelSmall,
                    color = kuro.textMuted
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
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(
                                width = if (ext.enabled) 1.dp else 0.75.dp,
                                color = if (ext.enabled) kuro.accent.copy(alpha = 0.55f) else kuro.border,
                                shape = RoundedCornerShape(16.dp)
                            )
                    ) {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.padding(14.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .size(44.dp)
                                        .clip(RoundedCornerShape(11.dp))
                                        .background(kuro.bgElevated)
                                        .border(0.75.dp, kuro.border, RoundedCornerShape(11.dp))
                                ) {
                                    if (iconBmp != null) {
                                        Image(
                                            bitmap = iconBmp.asImageBitmap(),
                                            contentDescription = ext.name,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize().padding(5.dp)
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
                                    Button(
                                        onClick = { onOpenExtensionModal(ext, false) },
                                        enabled = ext.enabled,
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = kuro.accent.copy(alpha = 0.14f),
                                            contentColor = kuro.accent
                                        ),
                                        shape = RoundedCornerShape(10.dp),
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                        modifier = Modifier.heightIn(min = 38.dp)
                                    ) {
                                        Icon(Icons.Default.OpenInNew, null, modifier = Modifier.size(14.dp))
                                        Spacer(modifier = Modifier.width(5.dp))
                                        Text(
                                            text = s.t("Popup", "Popup"),
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            softWrap = false
                                        )
                                    }
                                }
                                if (ext.hasPopup || ext.hasOptions) {
                                    OutlinedButton(
                                        onClick = {
                                            onOpenExtensionInTab(ext, !ext.hasPopup && ext.hasOptions)
                                        },
                                        enabled = ext.enabled,
                                        shape = RoundedCornerShape(10.dp),
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                        modifier = Modifier.heightIn(min = 38.dp)
                                    ) {
                                        Icon(Icons.Default.Tab, null, tint = kuro.accentSecondary, modifier = Modifier.size(14.dp))
                                        Spacer(modifier = Modifier.width(5.dp))
                                        Text(
                                            text = s.t("En pestaña", "New tab"),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = kuro.accentSecondary,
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
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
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
                                        text = if (expanded) s.t("Ocultar", "Hide") else s.t("Detalles", "Details"),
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
                                    modifier = Modifier.size(38.dp)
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
    var loadProgress by remember { mutableIntStateOf(10) }
    var lastErrorMsg by remember(targetUrl) { mutableStateOf<String?>(null) }
    val webViewRef = remember { mutableStateOf<WebView?>(null) }

    LaunchedEffect(targetUrl) {
        val wv = webViewRef.value
        if (wv != null && wv.url != targetUrl) {
            lastErrorMsg = null
            loadProgress = 10
            wv.loadUrl(targetUrl)
        }
    }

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
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier
                .fillMaxWidth(0.95f)
                .fillMaxHeight(0.78f)
                .border(0.75.dp, kuro.border, RoundedCornerShape(18.dp))
                .testTag("chrome_ext_modal_dialog")
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(kuro.bgElevated)
                        .padding(start = 14.dp, end = 6.dp, top = 8.dp, bottom = 8.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(32.dp)
                                .clip(RoundedCornerShape(9.dp))
                                .background(kuro.accent.copy(alpha = 0.14f))
                        ) {
                            Icon(Icons.Default.Extension, null, tint = kuro.accent, modifier = Modifier.size(18.dp))
                        }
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
                                text = if (openOptions) s.t("Opciones", "Options") else "Popup · v${extension.version}",
                                fontFamily = KuroMonoFont,
                                style = MaterialTheme.typography.labelSmall,
                                color = kuro.textMuted
                            )
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        OutlinedButton(
                            onClick = {
                                onOpenTab(targetUrl)
                                onDismiss()
                            },
                            shape = RoundedCornerShape(9.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                            modifier = Modifier.heightIn(min = 34.dp)
                        ) {
                            Icon(Icons.Default.OpenInBrowser, null, tint = kuro.accent, modifier = Modifier.size(14.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = s.t("Pestaña", "Tab"),
                                style = MaterialTheme.typography.labelSmall,
                                color = kuro.accent,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                        IconButton(
                            onClick = {
                                reloadSeq++
                                lastErrorMsg = null
                                loadProgress = 10
                                webViewRef.value?.loadUrl(targetUrl)
                            },
                            modifier = Modifier.size(38.dp)
                        ) {
                            Icon(Icons.Default.Refresh, null, tint = kuro.textSecondary, modifier = Modifier.size(18.dp))
                        }
                        IconButton(
                            onClick = onDismiss,
                            modifier = Modifier.size(38.dp)
                        ) {
                            Icon(Icons.Default.Close, null, tint = kuro.textSecondary, modifier = Modifier.size(18.dp))
                        }
                    }
                }
                if (loadProgress in 1..99) {
                    LinearProgressIndicator(
                        progress = { loadProgress / 100f },
                        color = kuro.accent,
                        trackColor = kuro.bgCard,
                        modifier = Modifier.fillMaxWidth().height(2.dp)
                    )
                } else {
                    HorizontalDivider(thickness = 0.75.dp, color = kuro.borderSubtle)
                }

                if (!lastErrorMsg.isNullOrBlank()) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(kuro.danger.copy(alpha = 0.12f))
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        Icon(Icons.Default.Warning, null, tint = kuro.danger, modifier = Modifier.size(16.dp))
                        Text(
                            text = lastErrorMsg.orEmpty(),
                            style = MaterialTheme.typography.labelSmall,
                            color = kuro.danger,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = s.t("Recargar", "Reload"),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = kuro.danger,
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .clickable {
                                    lastErrorMsg = null
                                    loadProgress = 10
                                    reloadSeq += 1
                                    webViewRef.value?.loadUrl(targetUrl)
                                }
                                .padding(horizontal = 6.dp, vertical = 4.dp)
                        )
                        Text(
                            text = s.t("Abrir en pestaña", "Open in tab"),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = kuro.accent,
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .clickable {
                                    onOpenTab(targetUrl)
                                    onDismiss()
                                }
                                .padding(horizontal = 6.dp, vertical = 4.dp)
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .background(Color.White)
                ) {
                    AndroidView(
                        factory = { ctx ->
                            WebView(ctx).apply {
                                layoutParams = ViewGroup.LayoutParams(
                                    ViewGroup.LayoutParams.MATCH_PARENT,
                                    ViewGroup.LayoutParams.MATCH_PARENT
                                )
                                setBackgroundColor(android.graphics.Color.WHITE)
                                settings.apply {
                                    javaScriptEnabled = true
                                    domStorageEnabled = true
                                    databaseEnabled = true
                                    allowFileAccess = false
                                    allowContentAccess = true
                                    mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                                    useWideViewPort = false
                                    loadWithOverviewMode = false
                                    builtInZoomControls = false
                                    displayZoomControls = false
                                    textZoom = 100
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
                                    override fun onProgressChanged(view: WebView?, newProgress: Int) {
                                        loadProgress = newProgress
                                    }

                                    override fun onCloseWindow(window: WebView?) {
                                        onDismiss()
                                    }

                                    override fun onConsoleMessage(consoleMessage: ConsoleMessage?): Boolean {
                                        if (consoleMessage?.messageLevel() == ConsoleMessage.MessageLevel.ERROR) {
                                            val txt = consoleMessage.message().orEmpty()
                                            if (txt.isNotBlank() && lastErrorMsg == null) {
                                                lastErrorMsg = txt.take(140)
                                            }
                                        }
                                        return true
                                    }
                                }
                                webViewClient = object : WebViewClient() {
                                    override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                                        lastErrorMsg = null
                                        loadProgress = 25
                                    }

                                    override fun onPageFinished(view: WebView?, url: String?) {
                                        loadProgress = 100
                                    }

                                    override fun onReceivedError(
                                        view: WebView?,
                                        request: WebResourceRequest?,
                                        error: WebResourceError?
                                    ) {
                                        if (request?.isForMainFrame == true) {
                                            lastErrorMsg = error?.description?.toString()
                                                ?: s.t("Error al cargar la extensión", "Failed to load extension")
                                        }
                                    }

                                    override fun onRenderProcessGone(
                                        view: WebView?,
                                        detail: RenderProcessGoneDetail?
                                    ): Boolean {
                                        lastErrorMsg = s.t(
                                            "El motor web reinició esta extensión.",
                                            "The web engine restarted this extension."
                                        )
                                        return true
                                    }

                                    override fun shouldInterceptRequest(
                                        view: WebView?,
                                        request: WebResourceRequest?
                                    ): WebResourceResponse? {
                                        return try {
                                            val reqUrl = request?.url?.toString().orEmpty()
                                            ChromeExtensionEngine.maybeInterceptRequest(
                                                context = ctx,
                                                reqUrl = reqUrl,
                                                pageUrl = targetUrl,
                                                resourceType = request?.requestHeaders?.get("Sec-Fetch-Dest").orEmpty()
                                            )
                                        } catch (_: Throwable) {
                                            null
                                        }
                                    }

                                    override fun shouldOverrideUrlLoading(
                                        view: WebView?,
                                        request: WebResourceRequest?
                                    ): Boolean {
                                        val next = request?.url?.toString().orEmpty()
                                        if (next.startsWith("http://", true) || next.startsWith("https://", true)) {
                                            val host = request?.url?.host.orEmpty()
                                            if (!ChromeExtensionEngine.isExtensionHost(host)) {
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
                            if ((wv.url.isNullOrBlank() || wv.url != targetUrl) && reloadSeq >= 0) {
                                wv.loadUrl(targetUrl)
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

    val lastLoadedSig = remember { mutableStateOf("") }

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
            lastLoadedSig.value = ""
        }
    }

    LaunchedEffect(enabledBackgroundSignature) {
        if (enabledBackgroundSignature.isNotBlank() && lastLoadedSig.value != enabledBackgroundSignature) {
            lastLoadedSig.value = enabledBackgroundSignature
            runCatching { webViewRef.value?.loadUrl(hostUrl) }
        }
    }

    Box(modifier = Modifier.size(1.dp).alpha(0f)) {
        AndroidView(
            factory = { ctx ->
                runCatching {
                    WebView(ctx).apply {
                        layoutParams = ViewGroup.LayoutParams(1, 1)
                        runCatching {
                            settings.apply {
                                javaScriptEnabled = true
                                domStorageEnabled = true
                                databaseEnabled = true
                                allowFileAccess = false
                                mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                            }
                        }
                        runCatching {
                            val bridge = ChromeExtensionEngine.createJavascriptBridge(
                                context = ctx,
                                onOpenTab = onOpenTab,
                                onNavigateActiveTab = onNavigateActiveTab,
                                onReloadActiveTab = onReloadActiveTab,
                                onOpenExtensionOptions = onOpenExtensionOptions
                            )
                            addJavascriptInterface(bridge, ChromeExtensionEngine.JS_BRIDGE_NAME)
                        }
                        ChromeExtensionEngine.registerBackgroundHostWebView(this)
                        webViewClient = object : WebViewClient() {
                            override fun onRenderProcessGone(
                                view: WebView?,
                                detail: RenderProcessGoneDetail?
                            ): Boolean {
                                ChromeExtensionEngine.unregisterWebView(view)
                                webViewRef.value = null
                                lastLoadedSig.value = ""
                                return true
                            }

                            override fun shouldInterceptRequest(
                                view: WebView?,
                                request: WebResourceRequest?
                            ): WebResourceResponse? {
                                return try {
                                    val reqUrl = request?.url?.toString().orEmpty()
                                    ChromeExtensionEngine.maybeInterceptRequest(
                                        context = ctx,
                                        reqUrl = reqUrl,
                                        pageUrl = hostUrl,
                                        resourceType = "script"
                                    )
                                } catch (_: Throwable) {
                                    null
                                }
                            }
                        }
                        webViewRef.value = this
                        lastLoadedSig.value = enabledBackgroundSignature
                        runCatching { loadUrl(hostUrl) }
                    }
                }.getOrElse {
                    View(ctx).apply {
                        layoutParams = ViewGroup.LayoutParams(1, 1)
                    }
                }
            },
            modifier = Modifier.size(1.dp)
        )
    }
}
