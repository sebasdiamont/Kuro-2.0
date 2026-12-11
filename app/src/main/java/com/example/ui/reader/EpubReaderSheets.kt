package com.example.ui.reader

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.model.BookBookmark
import com.example.data.model.BookNote
import com.example.data.model.BookReadingProfile
import com.example.data.model.ReaderSettings
import com.example.data.model.ReadingTimeStats
import com.example.ui.theme.KuroMonoFont
import com.example.ui.theme.LocalKuroColors
import com.example.ui.theme.parseHexColor
import java.io.File
import java.util.Locale

data class EpubSearchHit(
    val chapterIndex: Int,
    val chapterTitle: String,
    val snippet: String,
    val matchCount: Int
)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun EpubTypographyAdvancedSheet(
    readerSettings: ReaderSettings,
    bookProfiles: List<BookReadingProfile>,
    readingStats: ReadingTimeStats?,
    liveSessionSeconds: Long,
    onUpdateSettings: ((ReaderSettings) -> ReaderSettings) -> Unit,
    onLivePreviewStyle: (ReaderSettings) -> Unit,
    onApplyProfile: (BookReadingProfile) -> Unit,
    onSaveCustomProfile: (String) -> Unit,
    onDeleteCustomProfile: (String) -> Unit,
    onImportCustomFont: () -> Unit,
    onDismiss: () -> Unit
) {
    val kuro = LocalKuroColors.current
    var tab by remember { mutableIntStateOf(0) }
    val tabs = listOf("Perfiles", "Texto", "Diseño", "Lectura")
    var showNewProfileDialog by remember { mutableStateOf(false) }
    var confirmDeleteProfile by remember { mutableStateOf<BookReadingProfile?>(null) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = kuro.bgCard
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp)
                .padding(bottom = 18.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    "Ajustes avanzados del libro",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = kuro.textPrimary
                )
                val totalSec = (readingStats?.totalReadingSeconds ?: 0L) + liveSessionSeconds
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(kuro.bgElevated)
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                ) {
                    Icon(Icons.Default.Timer, null, tint = kuro.accent, modifier = Modifier.size(14.dp))
                    Text(
                        text = formatDurationLabel(totalSec),
                        fontFamily = KuroMonoFont,
                        style = MaterialTheme.typography.labelSmall,
                        color = kuro.textSecondary
                    )
                }
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                tabs.forEachIndexed { idx, label ->
                    val sel = tab == idx
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (sel) kuro.accentSubtle else kuro.bgElevated)
                            .border(1.dp, if (sel) kuro.accent else kuro.border, RoundedCornerShape(12.dp))
                            .clickable { tab = idx }
                            .padding(horizontal = 14.dp, vertical = 10.dp)
                            .testTag("epub_sheet_tab_$idx")
                    ) {
                        Text(
                            label,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = if (sel) FontWeight.Bold else FontWeight.Normal,
                            color = if (sel) kuro.accent else kuro.textSecondary,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }

            when (tab) {
                0 -> {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Perfiles de lectura (Libros)", style = MaterialTheme.typography.labelMedium, color = kuro.textSecondary)
                        TextButton(
                            onClick = { showNewProfileDialog = true },
                            modifier = Modifier.testTag("epub_save_profile_button")
                        ) {
                            Icon(Icons.Default.Add, null, tint = kuro.accent, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Guardar actual", color = kuro.accent)
                        }
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        bookProfiles.forEach { prof ->
                            val isActive = readerSettings.activeBookProfileId == prof.id
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(if (isActive) kuro.accentSubtle else kuro.bgElevated)
                                    .border(1.dp, if (isActive) kuro.accent else kuro.border, RoundedCornerShape(12.dp))
                                    .clickable { onApplyProfile(prof) }
                                    .padding(horizontal = 12.dp, vertical = 10.dp)
                                    .testTag("epub_profile_${prof.id}")
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        prof.name,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = if (isActive) FontWeight.Bold else FontWeight.Medium,
                                        color = if (isActive) kuro.accent else kuro.textPrimary
                                    )
                                    Text(
                                        "Tema: ${prof.theme.uppercase()} · ${prof.fontSize}% · Interlineado ${String.format(Locale.US, "%.1f", prof.lineHeight)}",
                                        fontFamily = KuroMonoFont,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = kuro.textMuted
                                    )
                                }
                                if (!prof.isBuiltIn) {
                                    IconButton(
                                        onClick = { confirmDeleteProfile = prof },
                                        modifier = Modifier.defaultMinSize(48.dp, 48.dp)
                                    ) {
                                        Icon(Icons.Default.Delete, "Eliminar perfil", tint = kuro.danger, modifier = Modifier.size(18.dp))
                                    }
                                }
                            }
                        }
                    }

                    Text("Tema de lectura", style = MaterialTheme.typography.labelMedium, color = kuro.textSecondary)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        listOf(
                            "sepia" to "Sepia",
                            "light" to "Claro",
                            "dark" to "Oscuro",
                            "amoled" to "AMOLED",
                            "custom" to "Personalizado"
                        ).forEach { (key, label) ->
                            val sel = readerSettings.epubTheme == key
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (sel) kuro.accentSubtle else kuro.bgElevated)
                                    .border(1.dp, if (sel) kuro.accent else kuro.border, RoundedCornerShape(10.dp))
                                    .clickable { onUpdateSettings { it.copy(epubTheme = key) } }
                                    .padding(horizontal = 14.dp, vertical = 10.dp)
                                    .testTag("epub_theme_$key")
                            ) {
                                Text(label, style = MaterialTheme.typography.labelMedium, color = if (sel) kuro.accent else kuro.textPrimary, maxLines = 1, softWrap = false)
                            }
                        }
                    }

                    if (readerSettings.epubTheme == "custom") {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            var bgHex by remember(readerSettings.epubCustomBgHex) { mutableStateOf(readerSettings.epubCustomBgHex) }
                            var fgHex by remember(readerSettings.epubCustomTextHex) { mutableStateOf(readerSettings.epubCustomTextHex) }
                            OutlinedTextField(
                                value = bgHex,
                                onValueChange = {
                                    bgHex = it
                                    if (it.matches(Regex("^#[0-9A-Fa-f]{6}$"))) {
                                        onUpdateSettings { s -> s.copy(epubCustomBgHex = it) }
                                    }
                                },
                                label = { Text("Fondo #HEX") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedTextField(
                                value = fgHex,
                                onValueChange = {
                                    fgHex = it
                                    if (it.matches(Regex("^#[0-9A-Fa-f]{6}$"))) {
                                        onUpdateSettings { s -> s.copy(epubCustomTextHex = it) }
                                    }
                                },
                                label = { Text("Texto #HEX") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(
                                Triple("Verde Papel", "#E7F2E4", "#1B2E1E"),
                                Triple("Azul Noche", "#0B1324", "#DCE6F8"),
                                Triple("Gris Suave", "#202124", "#E8EAED")
                            ).forEach { (name, bg, fg) ->
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(parseHexColor(bg, kuro.bgElevated))
                                        .border(1.dp, kuro.border, RoundedCornerShape(8.dp))
                                        .clickable {
                                            onUpdateSettings { it.copy(epubCustomBgHex = bg, epubCustomTextHex = fg) }
                                        }
                                        .padding(horizontal = 10.dp, vertical = 6.dp)
                                ) {
                                    Text(name, style = MaterialTheme.typography.labelSmall, color = parseHexColor(fg, kuro.textPrimary))
                                }
                            }
                        }
                    }
                }

                1 -> {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                        Text("Tamaño de letra (${readerSettings.epubFontSize}%)", style = MaterialTheme.typography.labelMedium, color = kuro.textSecondary)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = {
                                    onUpdateSettings { it.copy(epubFontSize = (it.epubFontSize - 10).coerceAtLeast(70)) }
                                },
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) { Text("A-", color = kuro.textPrimary, maxLines = 1, softWrap = false) }
                            OutlinedButton(
                                onClick = {
                                    onUpdateSettings { it.copy(epubFontSize = (it.epubFontSize + 10).coerceAtMost(240)) }
                                },
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) { Text("A+", color = kuro.textPrimary, maxLines = 1, softWrap = false) }
                        }
                    }

                    var sliderLineHeight by remember(readerSettings.epubLineHeight) { mutableFloatStateOf(readerSettings.epubLineHeight) }
                    Text("Interlineado (${String.format(Locale.US, "%.1f", sliderLineHeight)})", style = MaterialTheme.typography.labelMedium, color = kuro.textSecondary)
                    Slider(
                        value = sliderLineHeight,
                        onValueChange = { v ->
                            sliderLineHeight = v
                            onLivePreviewStyle(readerSettings.copy(epubLineHeight = v))
                        },
                        onValueChangeFinished = { onUpdateSettings { it.copy(epubLineHeight = sliderLineHeight) } },
                        valueRange = 1.0f..2.6f,
                        colors = SliderDefaults.colors(thumbColor = kuro.accent, activeTrackColor = kuro.accent)
                    )

                    Text("Grosor de fuente (${readerSettings.epubFontWeight})", style = MaterialTheme.typography.labelMedium, color = kuro.textSecondary)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        listOf(300 to "Ligero", 400 to "Normal", 500 to "Medio", 700 to "Negrita").forEach { (w, lbl) ->
                            val sel = readerSettings.epubFontWeight == w
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (sel) kuro.accentSubtle else kuro.bgElevated)
                                    .border(1.dp, if (sel) kuro.accent else kuro.border, RoundedCornerShape(10.dp))
                                    .clickable { onUpdateSettings { it.copy(epubFontWeight = w) } }
                                    .padding(horizontal = 14.dp, vertical = 10.dp)
                            ) {
                                Text(lbl, style = MaterialTheme.typography.labelMedium, color = if (sel) kuro.accent else kuro.textPrimary, maxLines = 1, softWrap = false)
                            }
                        }
                    }

                    Text("Fuente", style = MaterialTheme.typography.labelMedium, color = kuro.textSecondary)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        listOf(
                            "Georgia, serif" to "Serif",
                            "sans-serif" to "Sans",
                            "monospace" to "Mono",
                            "'Palatino Linotype', Palatino, serif" to "Clásica"
                        ).forEach { (fam, title) ->
                            val sel = readerSettings.epubFontFamily == fam
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (sel) kuro.accentSubtle else kuro.bgElevated)
                                    .border(1.dp, if (sel) kuro.accent else kuro.border, RoundedCornerShape(10.dp))
                                    .clickable { onUpdateSettings { it.copy(epubFontFamily = fam) } }
                                    .padding(horizontal = 14.dp, vertical = 10.dp)
                            ) {
                                Text(title, style = MaterialTheme.typography.labelMedium, color = if (sel) kuro.accent else kuro.textPrimary, maxLines = 1, softWrap = false)
                            }
                        }
                        readerSettings.savedCustomFonts.filter { File(it.filePath).exists() }.forEach { customFont ->
                            val sel = readerSettings.epubFontFamily.contains("KuroCustomFont") &&
                                readerSettings.epubCustomFontPath == customFont.filePath
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (sel) kuro.accentSubtle else kuro.bgElevated)
                                    .border(1.dp, if (sel) kuro.accent else kuro.border, RoundedCornerShape(10.dp))
                                    .clickable {
                                        onUpdateSettings {
                                            it.copy(
                                                epubCustomFontPath = customFont.filePath,
                                                epubFontFamily = "'KuroCustomFont', serif"
                                            )
                                        }
                                    }
                                    .padding(horizontal = 14.dp, vertical = 10.dp)
                            ) {
                                Text(customFont.name, style = MaterialTheme.typography.labelMedium, color = if (sel) kuro.accent else kuro.textPrimary, maxLines = 1, softWrap = false)
                            }
                        }
                    }

                    OutlinedButton(
                        onClick = onImportCustomFont,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                    ) {
                        Text("Importar fuente (.ttf / .otf)", color = kuro.accent, maxLines = 1, softWrap = false)
                    }
                }

                2 -> {
                    var marginVal by remember(readerSettings.epubMarginDp) { mutableFloatStateOf(readerSettings.epubMarginDp.toFloat()) }
                    Text("Márgenes laterales (${marginVal.toInt()} px)", style = MaterialTheme.typography.labelMedium, color = kuro.textSecondary)
                    Slider(
                        value = marginVal,
                        onValueChange = { v ->
                            marginVal = v
                            onLivePreviewStyle(readerSettings.copy(epubMarginDp = v.toInt()))
                        },
                        onValueChangeFinished = { onUpdateSettings { it.copy(epubMarginDp = marginVal.toInt()) } },
                        valueRange = 8f..48f,
                        colors = SliderDefaults.colors(thumbColor = kuro.accent, activeTrackColor = kuro.accent)
                    )

                    var paraVal by remember(readerSettings.epubParagraphSpacing) { mutableFloatStateOf(readerSettings.epubParagraphSpacing) }
                    Text("Espacio entre párrafos (${String.format(Locale.US, "%.2f", paraVal)} em)", style = MaterialTheme.typography.labelMedium, color = kuro.textSecondary)
                    Slider(
                        value = paraVal,
                        onValueChange = { v ->
                            paraVal = v
                            onLivePreviewStyle(readerSettings.copy(epubParagraphSpacing = v))
                        },
                        onValueChangeFinished = { onUpdateSettings { it.copy(epubParagraphSpacing = paraVal) } },
                        valueRange = 0.2f..2.0f,
                        colors = SliderDefaults.colors(thumbColor = kuro.accent, activeTrackColor = kuro.accent)
                    )

                    var indentVal by remember(readerSettings.epubTextIndentEm) { mutableFloatStateOf(readerSettings.epubTextIndentEm) }
                    Text("Sangría primera línea (${String.format(Locale.US, "%.1f", indentVal)} em)", style = MaterialTheme.typography.labelMedium, color = kuro.textSecondary)
                    Slider(
                        value = indentVal,
                        onValueChange = { v ->
                            indentVal = v
                            onLivePreviewStyle(readerSettings.copy(epubTextIndentEm = v))
                        },
                        onValueChangeFinished = { onUpdateSettings { it.copy(epubTextIndentEm = indentVal) } },
                        valueRange = 0f..2.5f,
                        colors = SliderDefaults.colors(thumbColor = kuro.accent, activeTrackColor = kuro.accent)
                    )

                    Text("Alineación de texto", style = MaterialTheme.typography.labelMedium, color = kuro.textSecondary)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        listOf("left" to "Izquierda", "justify" to "Justificado", "start" to "Natural").forEach { (key, lbl) ->
                            val sel = readerSettings.epubTextAlign == key
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (sel) kuro.accentSubtle else kuro.bgElevated)
                                    .border(1.dp, if (sel) kuro.accent else kuro.border, RoundedCornerShape(10.dp))
                                    .clickable { onUpdateSettings { it.copy(epubTextAlign = key) } }
                                    .padding(horizontal = 14.dp, vertical = 10.dp)
                            ) {
                                Text(lbl, style = MaterialTheme.typography.labelMedium, color = if (sel) kuro.accent else kuro.textPrimary, maxLines = 1, softWrap = false)
                            }
                        }
                    }

                    Text("Ancho máximo de columna (${readerSettings.epubMaxWidthDp}px)", style = MaterialTheme.typography.labelMedium, color = kuro.textSecondary)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        listOf(540 to "Estrecho", 720 to "Normal", 960 to "Amplio", 1400 to "Completo").forEach { (w, lbl) ->
                            val sel = readerSettings.epubMaxWidthDp == w
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (sel) kuro.accentSubtle else kuro.bgElevated)
                                    .border(1.dp, if (sel) kuro.accent else kuro.border, RoundedCornerShape(10.dp))
                                    .clickable { onUpdateSettings { it.copy(epubMaxWidthDp = w) } }
                                    .padding(horizontal = 14.dp, vertical = 10.dp)
                            ) {
                                Text(lbl, style = MaterialTheme.typography.labelMedium, color = if (sel) kuro.accent else kuro.textPrimary, maxLines = 1, softWrap = false)
                            }
                        }
                    }
                }

                3 -> {
                    EpubSwitchRow(
                        title = "Modo paginado por hojas",
                        checked = readerSettings.epubPaginatedMode,
                        onCheckedChange = { v ->
                            onUpdateSettings { it.copy(epubPaginatedMode = v, epubAutoScrollEnabled = if (v) false else it.epubAutoScrollEnabled) }
                        }
                    )

                    EpubSwitchRow(
                        title = "Avance automático de capítulo al terminar",
                        checked = readerSettings.epubAutoNextChapter,
                        onCheckedChange = { v -> onUpdateSettings { it.copy(epubAutoNextChapter = v) } }
                    )

                    if (!readerSettings.epubPaginatedMode) {
                        EpubSwitchRow(
                            title = "Desplazamiento automático (Auto-scroll)",
                            checked = readerSettings.epubAutoScrollEnabled,
                            onCheckedChange = { v -> onUpdateSettings { it.copy(epubAutoScrollEnabled = v) } }
                        )
                        var scrollSpd by remember(readerSettings.epubAutoScrollSpeed) { mutableFloatStateOf(readerSettings.epubAutoScrollSpeed) }
                        Text("Velocidad de auto-scroll (${String.format(Locale.US, "%.1fx", scrollSpd)})", style = MaterialTheme.typography.labelMedium, color = kuro.textSecondary)
                        Slider(
                            value = scrollSpd,
                            onValueChange = { scrollSpd = it },
                            onValueChangeFinished = { onUpdateSettings { it.copy(epubAutoScrollSpeed = scrollSpd) } },
                            valueRange = 0.4f..3.0f,
                            colors = SliderDefaults.colors(thumbColor = kuro.accent, activeTrackColor = kuro.accent)
                        )
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        val bLabel = if (readerSettings.tempWindowBrightness < 0f) "Sistema" else "${(readerSettings.tempWindowBrightness * 100).toInt()}%"
                        Text("Brillo temporal ventana ($bLabel)", style = MaterialTheme.typography.labelMedium, color = kuro.textSecondary)
                        if (readerSettings.tempWindowBrightness >= 0f) {
                            TextButton(onClick = { onUpdateSettings { it.copy(tempWindowBrightness = -1f) } }) {
                                Text("Usar sistema", color = kuro.accent)
                            }
                        }
                    }
                    Slider(
                        value = if (readerSettings.tempWindowBrightness < 0f) 0.5f else readerSettings.tempWindowBrightness,
                        onValueChange = { v -> onUpdateSettings { it.copy(tempWindowBrightness = v.coerceIn(0.05f, 1.0f)) } },
                        valueRange = 0.05f..1.0f,
                        colors = SliderDefaults.colors(thumbColor = kuro.accent, activeTrackColor = kuro.accent)
                    )

                    Text("Bloqueo de orientación (al salir restaura)", style = MaterialTheme.typography.labelMedium, color = kuro.textSecondary)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        listOf("auto" to "Auto", "portrait" to "Vertical", "landscape" to "Horizontal").forEach { (key, lbl) ->
                            val sel = readerSettings.orientationLock == key
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (sel) kuro.accentSubtle else kuro.bgElevated)
                                    .border(1.dp, if (sel) kuro.accent else kuro.border, RoundedCornerShape(10.dp))
                                    .clickable { onUpdateSettings { it.copy(orientationLock = key) } }
                                    .padding(horizontal = 16.dp, vertical = 10.dp)
                            ) {
                                Text(lbl, style = MaterialTheme.typography.labelMedium, color = if (sel) kuro.accent else kuro.textPrimary, maxLines = 1, softWrap = false)
                            }
                        }
                    }
                }
            }
        }
    }

    if (showNewProfileDialog) {
        var name by remember { mutableStateOf("Mi perfil libro") }
        AlertDialog(
            onDismissRequest = { showNewProfileDialog = false },
            containerColor = kuro.bgCard,
            title = { Text("Guardar perfil de lectura", color = kuro.textPrimary) },
            text = {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    singleLine = true,
                    label = { Text("Nombre del perfil") },
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    enabled = name.trim().isNotEmpty(),
                    onClick = {
                        onSaveCustomProfile(name.trim())
                        showNewProfileDialog = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = kuro.accent)
                ) { Text("Guardar") }
            },
            dismissButton = {
                TextButton(onClick = { showNewProfileDialog = false }) { Text("Cancelar", color = kuro.textSecondary) }
            }
        )
    }

    confirmDeleteProfile?.let { prof ->
        AlertDialog(
            onDismissRequest = { confirmDeleteProfile = null },
            containerColor = kuro.bgCard,
            title = { Text("¿Eliminar perfil?", color = kuro.textPrimary, fontWeight = FontWeight.Bold) },
            text = { Text("Se eliminará el perfil personalizado «${prof.name}».", color = kuro.textSecondary) },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteCustomProfile(prof.id)
                        confirmDeleteProfile = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = kuro.danger)
                ) { Text("Eliminar") }
            },
            dismissButton = {
                TextButton(onClick = { confirmDeleteProfile = null }) {
                    Text("Cancelar", color = kuro.textSecondary)
                }
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EpubBookmarksAndNotesSheet(
    currentChapterIndex: Int,
    currentChapterTitle: String,
    selectedTextExcerpt: String,
    bookmarks: List<BookBookmark>,
    notes: List<BookNote>,
    onAddBookmark: (String) -> Unit,
    onDeleteBookmark: (String) -> Unit,
    onJumpToChapter: (Int) -> Unit,
    onAddNote: (excerpt: String, note: String) -> Unit,
    onDeleteNote: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val kuro = LocalKuroColors.current
    var tab by remember { mutableIntStateOf(if (selectedTextExcerpt.isNotBlank()) 1 else 0) }
    var bookmarkLabel by remember { mutableStateOf("Cap. ${currentChapterIndex + 1} · $currentChapterTitle") }
    var excerptInput by remember(selectedTextExcerpt) { mutableStateOf(selectedTextExcerpt) }
    var noteInput by remember { mutableStateOf("") }
    var confirmDeleteBookmark by remember { mutableStateOf<BookBookmark?>(null) }
    var confirmDeleteNote by remember { mutableStateOf<BookNote?>(null) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = kuro.bgCard
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                listOf("Marcadores (${bookmarks.size})", "Notas (${notes.size})").forEachIndexed { idx, label ->
                    val sel = tab == idx
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (sel) kuro.accentSubtle else kuro.bgElevated)
                            .border(1.dp, if (sel) kuro.accent else kuro.border, RoundedCornerShape(10.dp))
                            .clickable { tab = idx }
                            .padding(horizontal = 10.dp, vertical = 10.dp)
                    ) {
                        Text(label, style = MaterialTheme.typography.labelMedium, color = if (sel) kuro.accent else kuro.textPrimary, maxLines = 1, softWrap = false)
                    }
                }
            }

            if (tab == 0) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = bookmarkLabel,
                        onValueChange = { bookmarkLabel = it },
                        label = { Text("Etiqueta del marcador") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    Button(
                        onClick = { onAddBookmark(bookmarkLabel.trim().ifBlank { currentChapterTitle }) },
                        colors = ButtonDefaults.buttonColors(containerColor = kuro.accent),
                        modifier = Modifier.heightIn(min = 48.dp).testTag("epub_save_bookmark_button")
                    ) { Text("Guardar", maxLines = 1, softWrap = false) }
                }

                LazyColumn(modifier = Modifier.heightIn(max = 280.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(bookmarks, key = { it.id }) { bm ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(kuro.bgElevated)
                                .clickable {
                                    onJumpToChapter(bm.chapterIndex)
                                    onDismiss()
                                }
                                .padding(10.dp)
                        ) {
                            Icon(Icons.Default.Bookmark, null, tint = kuro.accent, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(bm.label.ifBlank { bm.chapterTitle }, style = MaterialTheme.typography.bodyMedium, color = kuro.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text("Capítulo ${bm.chapterIndex + 1}", fontFamily = KuroMonoFont, style = MaterialTheme.typography.labelSmall, color = kuro.textMuted)
                            }
                            IconButton(
                                onClick = { confirmDeleteBookmark = bm },
                                modifier = Modifier.defaultMinSize(48.dp, 48.dp)
                            ) {
                                Icon(Icons.Default.Delete, "Eliminar", tint = kuro.danger)
                            }
                        }
                    }
                }
            } else {
                OutlinedTextField(
                    value = excerptInput,
                    onValueChange = { excerptInput = it },
                    label = { Text("Cita o fragmento (opcional)") },
                    maxLines = 2,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = noteInput,
                        onValueChange = { noteInput = it },
                        label = { Text("Tu nota personal") },
                        maxLines = 3,
                        modifier = Modifier.weight(1f)
                    )
                    Button(
                        enabled = noteInput.isNotBlank() || excerptInput.isNotBlank(),
                        onClick = {
                            onAddNote(excerptInput.trim(), noteInput.trim())
                            noteInput = ""
                            excerptInput = ""
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = kuro.accent),
                        modifier = Modifier.heightIn(min = 48.dp).testTag("epub_save_note_button")
                    ) { Text("Añadir", maxLines = 1, softWrap = false) }
                }

                LazyColumn(modifier = Modifier.heightIn(max = 260.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(notes, key = { it.id }) { note ->
                        Row(
                            verticalAlignment = Alignment.Top,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(kuro.bgElevated)
                                .clickable {
                                    onJumpToChapter(note.chapterIndex)
                                    onDismiss()
                                }
                                .padding(10.dp)
                        ) {
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Text("Cap. ${note.chapterIndex + 1} · ${note.chapterTitle}", fontFamily = KuroMonoFont, style = MaterialTheme.typography.labelSmall, color = kuro.accent)
                                if (note.excerpt.isNotBlank()) {
                                    Text("«${note.excerpt}»", style = MaterialTheme.typography.bodySmall, color = kuro.textSecondary, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                }
                                if (note.note.isNotBlank()) {
                                    Text(note.note, style = MaterialTheme.typography.bodyMedium, color = kuro.textPrimary)
                                }
                            }
                            IconButton(
                                onClick = { confirmDeleteNote = note },
                                modifier = Modifier.defaultMinSize(48.dp, 48.dp)
                            ) {
                                Icon(Icons.Default.Delete, "Eliminar nota", tint = kuro.danger)
                            }
                        }
                    }
                }
            }
        }
    }

    confirmDeleteBookmark?.let { bm ->
        AlertDialog(
            onDismissRequest = { confirmDeleteBookmark = null },
            containerColor = kuro.bgCard,
            title = { Text("¿Eliminar marcador?", color = kuro.textPrimary, fontWeight = FontWeight.Bold) },
            text = { Text("Se borrará el marcador «${bm.label.ifBlank { bm.chapterTitle }}».", color = kuro.textSecondary) },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteBookmark(bm.id)
                        confirmDeleteBookmark = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = kuro.danger)
                ) { Text("Eliminar") }
            },
            dismissButton = {
                TextButton(onClick = { confirmDeleteBookmark = null }) {
                    Text("Cancelar", color = kuro.textSecondary)
                }
            }
        )
    }

    confirmDeleteNote?.let { note ->
        AlertDialog(
            onDismissRequest = { confirmDeleteNote = null },
            containerColor = kuro.bgCard,
            title = { Text("¿Eliminar nota?", color = kuro.textPrimary, fontWeight = FontWeight.Bold) },
            text = { Text("Se borrará esta nota del capítulo ${note.chapterIndex + 1}.", color = kuro.textSecondary) },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteNote(note.id)
                        confirmDeleteNote = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = kuro.danger)
                ) { Text("Eliminar") }
            },
            dismissButton = {
                TextButton(onClick = { confirmDeleteNote = null }) {
                    Text("Cancelar", color = kuro.textSecondary)
                }
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun EpubSearchAndDictionarySheet(
    selectedText: String,
    searchQuery: String,
    onQueryChange: (String) -> Unit,
    searchResults: List<EpubSearchHit>,
    isSearching: Boolean,
    onRunSearch: () -> Unit,
    onJumpToMatch: (Int, String) -> Unit,
    onCopySelection: (String) -> Unit,
    onLookupExternalDictionary: (String) -> Unit,
    onAddSelectionAsNote: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val kuro = LocalKuroColors.current
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = kuro.bgCard
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text("Buscar en el libro & Diccionario", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = kuro.textPrimary)

            if (selectedText.isNotBlank()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(kuro.bgElevated)
                        .border(1.dp, kuro.accent.copy(alpha = 0.5f), RoundedCornerShape(12.dp))
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text("Texto seleccionado:", style = MaterialTheme.typography.labelSmall, color = kuro.accent)
                    Text(selectedText, style = MaterialTheme.typography.bodyMedium, color = kuro.textPrimary, maxLines = 3, overflow = TextOverflow.Ellipsis)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = { onLookupExternalDictionary(selectedText) },
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) {
                            Icon(Icons.Default.Translate, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Definir / Buscar", maxLines = 1, softWrap = false)
                        }
                        OutlinedButton(
                            onClick = { onCopySelection(selectedText) },
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) {
                            Icon(Icons.Default.ContentCopy, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Copiar", maxLines = 1, softWrap = false)
                        }
                        OutlinedButton(
                            onClick = { onAddSelectionAsNote(selectedText) },
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) {
                            Icon(Icons.Default.MenuBook, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Guardar nota", maxLines = 1, softWrap = false)
                        }
                    }
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = onQueryChange,
                    label = { Text("Buscar palabra o frase en todo el libro") },
                    singleLine = true,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("epub_search_input")
                )
                Button(
                    enabled = searchQuery.trim().length >= 2 && !isSearching,
                    onClick = onRunSearch,
                    colors = ButtonDefaults.buttonColors(containerColor = kuro.accent),
                    modifier = Modifier.testTag("epub_search_run_button")
                ) {
                    Icon(Icons.Default.Search, "Buscar")
                }
            }

            if (isSearching) {
                Text("Buscando en todos los capítulos...", style = MaterialTheme.typography.bodySmall, color = kuro.textSecondary)
            } else if (searchResults.isNotEmpty()) {
                Text("${searchResults.size} capítulos con coincidencias", fontFamily = KuroMonoFont, style = MaterialTheme.typography.labelSmall, color = kuro.accent)
                LazyColumn(modifier = Modifier.heightIn(max = 280.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(searchResults, key = { it.chapterIndex }) { hit ->
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(kuro.bgElevated)
                                .clickable {
                                    onJumpToMatch(hit.chapterIndex, searchQuery.trim())
                                    onDismiss()
                                }
                                .padding(10.dp)
                        ) {
                            Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                                Text(
                                    "Cap. ${hit.chapterIndex + 1} · ${hit.chapterTitle}",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = kuro.accent,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Text("${hit.matchCount}x", fontFamily = KuroMonoFont, style = MaterialTheme.typography.labelSmall, color = kuro.textMuted)
                            }
                            Spacer(Modifier.height(3.dp))
                            Text(hit.snippet, style = MaterialTheme.typography.bodySmall, color = kuro.textSecondary, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            } else if (searchQuery.trim().length >= 2) {
                Text("Sin coincidencias para \"$searchQuery\".", style = MaterialTheme.typography.bodySmall, color = kuro.textMuted)
            }
        }
    }
}

@Composable
private fun EpubSwitchRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    val kuro = LocalKuroColors.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 4.dp)
    ) {
        Text(title, style = MaterialTheme.typography.bodyMedium, color = kuro.textPrimary, modifier = Modifier.weight(1f))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = kuro.accent)
        )
    }
}

private fun formatDurationLabel(totalSeconds: Long): String {
    val hrs = totalSeconds / 3600
    val mins = (totalSeconds % 3600) / 60
    val secs = totalSeconds % 60
    return if (hrs > 0) "${hrs}h ${mins}m" else if (mins > 0) "${mins}m ${secs}s" else "${secs}s"
}
