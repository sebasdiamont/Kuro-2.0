package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.Collections
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.RemoveDone
import androidx.compose.material.icons.filled.SaveAlt
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.web.InteractiveImageSelectionState
import com.example.data.web.InteractiveSelectionChapter
import com.example.ui.theme.KuroMonoFont
import com.example.ui.theme.LocalKuroColors
import com.example.ui.theme.LocalKuroStrings
import com.example.ui.theme.t

@Composable
fun BoxScope.WebImageSelectionHud(
    state: InteractiveImageSelectionState,
    isDownloading: Boolean,
    downloadProgress: Pair<Int, Int>?,
    onSelectAll: () -> Unit,
    onDeselectAll: () -> Unit,
    onSwitchChapter: (String) -> Unit,
    onAddChapter: () -> Unit,
    onRenameChapter: (chapterId: String, newTitle: String) -> Unit,
    onRenameMangaTitle: (newTitle: String) -> Unit,
    onDownload: () -> Unit,
    onFastZip: () -> Unit = {},
    onTestAuto1: () -> Unit = {},
    showLegacyDownloadButtons: Boolean = false,
    onClose: () -> Unit,
    onBackground: () -> Unit = onClose,
    onCancelDownload: () -> Unit
) {
    val kuro = LocalKuroColors.current
    val s = LocalKuroStrings.current
    var renamingChapter by remember { mutableStateOf<InteractiveSelectionChapter?>(null) }
    var renameChapterText by remember { mutableStateOf("") }
    var editingMangaTitle by remember { mutableStateOf(false) }
    var mangaTitleDraft by remember { mutableStateOf("") }

    val busy = state.isPreparingDownload || isDownloading

    // Top compact HUD: title, counts, chapter switcher/creator + rename pencil + Cerrar
    Surface(
        color = kuro.bgSurface.copy(alpha = 0.96f),
        shape = RoundedCornerShape(14.dp),
        shadowElevation = 6.dp,
        modifier = Modifier
            .align(Alignment.TopCenter)
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 6.dp)
            .border(0.75.dp, kuro.border, RoundedCornerShape(14.dp))
            .testTag("web_sel_hud")
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(
                    imageVector = Icons.Default.Collections,
                    contentDescription = null,
                    tint = kuro.accent,
                    modifier = Modifier.size(16.dp)
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(enabled = !busy) {
                            mangaTitleDraft = state.mangaTitle
                            editingMangaTitle = true
                        }
                        .padding(vertical = 2.dp, horizontal = 4.dp)
                ) {
                    Text(
                        text = state.mangaTitle.ifBlank { "Manga Web" },
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = kuro.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    Spacer(Modifier.width(4.dp))
                    Icon(
                        imageVector = Icons.Default.Edit,
                        contentDescription = s.t("Editar título del manga", "Edit manga title"),
                        tint = kuro.textMuted,
                        modifier = Modifier.size(12.dp)
                    )
                }

                Text(
                    text = if (state.chapters.size > 1) {
                        s.t("${state.activeChapterCount} cap · ${state.totalSelectedCount} tot", "${state.activeChapterCount} ch · ${state.totalSelectedCount} tot")
                    } else {
                        "${state.totalSelectedCount} sel."
                    },
                    fontFamily = KuroMonoFont,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = kuro.accent,
                    maxLines = 1,
                    softWrap = false
                )

                TextButton(
                    onClick = {
                        if (busy) {
                            onCancelDownload()
                        }
                        onClose()
                    },
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                    modifier = Modifier
                        .heightIn(min = 36.dp)
                        .testTag("web_sel_close")
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = if (busy) s.t("Cancelar y cerrar", "Cancel & close") else s.t("Cerrar selección", "Close selection"),
                        tint = kuro.danger,
                        modifier = Modifier.size(15.dp)
                    )
                    Spacer(Modifier.width(3.dp))
                    Text(
                        text = s.t("Cerrar", "Close"),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = kuro.danger,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }

            // Chapter organizer row
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
            ) {
                state.chapters.forEach { ch ->
                    val isSelectedCh = ch.id == state.activeChapterId
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .heightIn(min = 38.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(
                                if (isSelectedCh) kuro.accent.copy(alpha = 0.14f) else kuro.bgElevated
                            )
                            .border(
                                width = if (isSelectedCh) 1.dp else 0.75.dp,
                                color = if (isSelectedCh) kuro.accent.copy(alpha = 0.85f) else kuro.border,
                                shape = RoundedCornerShape(8.dp)
                            )
                            .clickable(enabled = !busy) { onSwitchChapter(ch.id) }
                            .padding(start = 10.dp, end = 4.dp, top = 4.dp, bottom = 4.dp)
                    ) {
                        Text(
                            text = "${ch.title} (${ch.items.size})",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = if (isSelectedCh) FontWeight.Bold else FontWeight.Medium,
                            color = if (isSelectedCh) kuro.accent else kuro.textPrimary,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(Modifier.width(4.dp))
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(28.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .clickable(enabled = !busy) {
                                    renamingChapter = ch
                                    renameChapterText = ch.title
                                }
                                .testTag("web_sel_rename_chapter_${ch.id}")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Edit,
                                contentDescription = s.t("Renombrar ${ch.title}", "Rename ${ch.title}"),
                                tint = if (isSelectedCh) kuro.accent else kuro.textMuted,
                                modifier = Modifier.size(13.dp)
                            )
                        }
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .heightIn(min = 38.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(kuro.bgSurface)
                        .border(0.75.dp, kuro.accent.copy(alpha = 0.65f), RoundedCornerShape(8.dp))
                        .clickable(enabled = !busy) { onAddChapter() }
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                        .testTag("web_sel_add_chapter")
                ) {
                    Icon(
                        imageVector = Icons.Default.Add,
                        contentDescription = s.t("Agregar capítulo", "Add chapter"),
                        tint = kuro.accent,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(Modifier.width(3.dp))
                    Text(
                        text = s.t("Agregar capítulo", "Add chapter"),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = kuro.accent,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }
    }

    // Bottom discrete action strip: Seleccionar todo, Deseleccionar todo, Descargar + real progress
    Surface(
        color = kuro.bgSurface.copy(alpha = 0.96f),
        shape = RoundedCornerShape(14.dp),
        shadowElevation = 8.dp,
        modifier = Modifier
            .align(Alignment.BottomCenter)
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 8.dp)
            .border(0.75.dp, kuro.border, RoundedCornerShape(14.dp))
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp)
        ) {
            if (busy) {
                val done = downloadProgress?.first ?: 0
                val total = downloadProgress?.second ?: 0
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    CircularProgressIndicator(
                        color = kuro.accent,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(18.dp)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = when {
                                state.isPreparingDownload -> state.prepareStatusText ?: s.t("Preparando imágenes seleccionadas…", "Preparing selected images…")
                                total > 0 && done >= total -> s.t("Empaquetando .cbz ($done/$total págs.)…", "Packaging .cbz ($done/$total pages)…")
                                total > 0 -> s.t("Descargando imágenes: $done / $total", "Downloading images: $done / $total")
                                else -> s.t("Descargando y empaquetando .cbz…", "Downloading & packaging .cbz…")
                            },
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = kuro.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(Modifier.height(4.dp))
                        if (!state.isPreparingDownload && total > 0) {
                            LinearProgressIndicator(
                                progress = { (done.toFloat() / total.coerceAtLeast(1)).coerceIn(0f, 1f) },
                                color = kuro.accent,
                                trackColor = kuro.bgElevated,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(5.dp)
                                    .clip(RoundedCornerShape(4.dp))
                            )
                        } else {
                            LinearProgressIndicator(
                                color = kuro.accent,
                                trackColor = kuro.bgElevated,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(5.dp)
                                    .clip(RoundedCornerShape(4.dp))
                            )
                        }
                    }
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    OutlinedButton(
                        onClick = onBackground,
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 44.dp)
                            .testTag("web_sel_top_background")
                    ) {
                        Text(
                            text = s.t("Segundo plano", "Background"),
                            color = kuro.accent,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    OutlinedButton(
                        onClick = onCancelDownload,
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 44.dp)
                            .testTag("web_sel_cancel_download")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = null,
                            tint = kuro.danger,
                            modifier = Modifier.size(15.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = s.t("Cancelar", "Cancel"),
                            color = kuro.danger,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            } else {
                Column(
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        OutlinedButton(
                            onClick = onSelectAll,
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 40.dp)
                                .testTag("web_sel_select_all")
                        ) {
                            Icon(Icons.Default.SelectAll, null, tint = kuro.accent, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = s.t("Seleccionar todo", "Select all"),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = kuro.textPrimary,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        OutlinedButton(
                            onClick = onDeselectAll,
                            enabled = state.activeChapterCount > 0,
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 40.dp)
                                .testTag("web_sel_deselect_all")
                        ) {
                            Icon(Icons.Default.RemoveDone, null, tint = kuro.textSecondary, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = s.t("Deseleccionar todo", "Deselect all"),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = if (state.activeChapterCount > 0) kuro.textPrimary else kuro.textMuted,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    val onAccent = MaterialTheme.colorScheme.onPrimary
                    if (showLegacyDownloadButtons) {
                        // Legacy buttons preserved for quick rollback (disabled by default)
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            OutlinedButton(
                                onClick = onFastZip,
                                shape = RoundedCornerShape(10.dp),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 40.dp)
                                    .testTag("web_sel_fast_zip")
                            ) {
                                Icon(Icons.Default.SaveAlt, null, tint = kuro.success, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(5.dp))
                                Text(
                                    text = if (state.totalSelectedCount > 0) {
                                        s.t("ZIP rápido (${state.totalSelectedCount})", "Fast ZIP (${state.totalSelectedCount})")
                                    } else {
                                        s.t("ZIP rápido", "Fast ZIP")
                                    },
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = kuro.success,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

                            Button(
                                onClick = onDownload,
                                enabled = state.totalSelectedCount > 0,
                                shape = RoundedCornerShape(10.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = kuro.accent,
                                    contentColor = onAccent
                                ),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 40.dp)
                                    .testTag("web_sel_download_legacy")
                            ) {
                                Icon(Icons.Default.CloudDownload, null, tint = onAccent, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(5.dp))
                                Text(
                                    text = s.t("Descargar (${state.totalSelectedCount})", "Download (${state.totalSelectedCount})"),
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = onAccent,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        OutlinedButton(
                            onClick = onTestAuto1,
                            enabled = state.totalSelectedCount > 0,
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 40.dp)
                                .testTag("web_sel_test_auto_1")
                        ) {
                            Icon(
                                imageVector = Icons.Default.PlayArrow,
                                contentDescription = null,
                                tint = if (state.totalSelectedCount > 0) kuro.accent else kuro.textMuted,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(5.dp))
                            Text(
                                text = "Prueba 1 auto",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = if (state.totalSelectedCount > 0) kuro.accent else kuro.textMuted,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    } else {
                        // Default action: launches the sequential auto-downloader under the standard Seleccionar imágenes styling
                        Button(
                            onClick = onTestAuto1,
                            enabled = state.totalSelectedCount > 0,
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = kuro.accent,
                                contentColor = onAccent
                            ),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 44.dp)
                                .testTag("web_sel_download")
                        ) {
                            Icon(Icons.Default.CloudDownload, null, tint = onAccent, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = s.t("Descargar (${state.totalSelectedCount})", "Download (${state.totalSelectedCount})"),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = onAccent,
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

    val targetChapter = renamingChapter
    if (targetChapter != null) {
        AlertDialog(
            onDismissRequest = { renamingChapter = null },
            containerColor = kuro.bgCard,
            shape = RoundedCornerShape(16.dp),
            title = {
                Text(s.t("Renombrar capítulo", "Rename chapter"), color = kuro.textPrimary, fontWeight = FontWeight.Bold)
            },
            text = {
                OutlinedTextField(
                    value = renameChapterText,
                    onValueChange = { renameChapterText = it },
                    singleLine = true,
                    label = { Text(s.t("Nombre del capítulo", "Chapter name")) },
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val cleaned = renameChapterText.trim()
                        if (cleaned.isNotBlank()) {
                            onRenameChapter(targetChapter.id, cleaned)
                        }
                        renamingChapter = null
                    },
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = kuro.accent,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    )
                ) {
                    Text(s.t("Guardar", "Save"), maxLines = 1, softWrap = false)
                }
            },
            dismissButton = {
                TextButton(onClick = { renamingChapter = null }) {
                    Text(s.t("Cancelar", "Cancel"), color = kuro.textMuted, maxLines = 1, softWrap = false)
                }
            }
        )
    }

    if (editingMangaTitle) {
        AlertDialog(
            onDismissRequest = { editingMangaTitle = false },
            containerColor = kuro.bgCard,
            shape = RoundedCornerShape(16.dp),
            title = {
                Text(s.t("Nombre del manga (.cbz)", "Manga title (.cbz)"), color = kuro.textPrimary, fontWeight = FontWeight.Bold)
            },
            text = {
                OutlinedTextField(
                    value = mangaTitleDraft,
                    onValueChange = { mangaTitleDraft = it },
                    singleLine = true,
                    label = { Text(s.t("Título", "Title")) },
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val cleaned = mangaTitleDraft.trim()
                        if (cleaned.isNotBlank()) {
                            onRenameMangaTitle(cleaned)
                        }
                        editingMangaTitle = false
                    },
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = kuro.accent,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    )
                ) {
                    Text(s.t("Guardar", "Save"), maxLines = 1, softWrap = false)
                }
            },
            dismissButton = {
                TextButton(onClick = { editingMangaTitle = false }) {
                    Text(s.t("Cancelar", "Cancel"), color = kuro.textMuted, maxLines = 1, softWrap = false)
                }
            }
        )
    }
}
