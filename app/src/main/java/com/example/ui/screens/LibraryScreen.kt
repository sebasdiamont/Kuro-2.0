package com.example.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Checklist
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.CloudQueue
import androidx.compose.material.icons.filled.Collections
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.SearchOff
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.model.Collection
import com.example.data.model.KuroFeatureFlags
import com.example.data.model.MangaItem
import com.example.data.model.PrivateVaultFolder
import com.example.data.model.ViewMode
import com.example.ui.components.MangaCard
import com.example.ui.theme.KuroMonoFont
import com.example.ui.theme.LocalKuroColors
import com.example.ui.theme.LocalKuroStrings
import kotlinx.coroutines.launch

@Composable
fun LibraryScreen(
    mangas: List<MangaItem>,
    viewMode: ViewMode,
    hasActiveQueryOrFilter: Boolean,
    onClearFilters: () -> Unit,
    onOpenImport: () -> Unit,
    onOpenDetails: (MangaItem) -> Unit,
    onRead: (MangaItem) -> Unit,
    onToggleFavorite: (MangaItem) -> Unit,
    onToggleRead: (MangaItem) -> Unit,
    onEdit: (MangaItem) -> Unit,
    onDelete: (MangaItem) -> Unit,
    onAddToCollection: (MangaItem) -> Unit,
    incompleteMangaIds: Set<String> = emptySet(),
    activeShelf: String = "all",
    onShelfChange: (String) -> Unit = {},
    collections: List<Collection> = emptyList(),
    onTranslate: ((MangaItem) -> Unit)? = null,
    onTranslateExternalBook: () -> Unit = {},
    onOpenWordBridgeCloud: () -> Unit = {},
    onOpenAutoManga: () -> Unit = {},
    onOpenAutoNovel: () -> Unit = {},
    onOpenEnhancer: () -> Unit = {},
    onEnhanceItem: ((MangaItem) -> Unit)? = null,
    onBatchFavorite: (Set<String>, Boolean) -> Unit = { _, _ -> },
    onBatchAssignCollections: (Set<String>, Set<String>) -> Unit = { _, _ -> },
    onBatchDelete: (Set<String>) -> Unit = {},
    vaultConfigured: Boolean = false,
    vaultUnlocked: Boolean = false,
    vaultFolders: List<PrivateVaultFolder> = emptyList(),
    onMoveToVault: (Set<String>, String?) -> Unit = { _, _ -> },
    onUnlockVault: suspend (CharArray) -> Boolean = { false },
    onGoToPrivateVault: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val kuro = LocalKuroColors.current
    val s = LocalKuroStrings.current
    val scope = rememberCoroutineScope()

    val normalizedShelf = when (activeShelf) {
        "manga", "books" -> activeShelf
        else -> "all"
    }

    val displayList = remember(mangas, normalizedShelf) {
        when (normalizedShelf) {
            "manga" -> mangas.filter { !it.format.isTextOrPdfBook }
            "books" -> mangas.filter { it.format.isTextOrPdfBook }
            else -> mangas
        }
    }

    var selectionMode by remember { mutableStateOf(false) }
    var selectedIds by remember { mutableStateOf(emptySet<String>()) }
    var showBatchCollectionDialog by remember { mutableStateOf(false) }
    var showBatchDeleteConfirm by remember { mutableStateOf(false) }
    var moveVaultIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var inlineVaultPass by remember { mutableStateOf("") }
    var inlineShowPass by remember { mutableStateOf(false) }
    var inlineVaultError by remember { mutableStateOf(false) }

    fun toggleSelect(manga: MangaItem) {
        selectedIds = if (manga.id in selectedIds) selectedIds - manga.id else selectedIds + manga.id
        if (selectedIds.isEmpty()) selectionMode = false
    }

    Column(modifier = modifier.fillMaxSize()) {
        LibrarySectionSwitcherStrip(
            activeSection = normalizedShelf,
            onSelectSection = onShelfChange
        )

        if (!selectionMode) {
            when (normalizedShelf) {
                "manga" -> {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 4.dp)
                    ) {
                        if (KuroFeatureFlags.ENABLE_AUTO_MANGA_URL) {
                            Surface(
                                color = kuro.accentSubtle.copy(alpha = 0.55f),
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .border(1.dp, kuro.accent.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
                                    .clip(RoundedCornerShape(14.dp))
                                    .clickable(onClick = onOpenAutoManga)
                                    .testTag("library_manga_url_download_btn")
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.Center,
                                    modifier = Modifier
                                        .background(
                                            Brush.horizontalGradient(
                                                listOf(kuro.accent.copy(alpha = 0.12f), Color.Transparent)
                                            )
                                        )
                                        .padding(horizontal = 10.dp, vertical = 10.dp)
                                ) {
                                    Icon(Icons.Default.CloudDownload, null, tint = kuro.accent, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        text = "Manga por URL",
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = kuro.textPrimary,
                                        maxLines = 1,
                                        softWrap = false,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                        Surface(
                            color = kuro.bgCard,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .border(1.dp, kuro.accent.copy(alpha = 0.40f), RoundedCornerShape(14.dp))
                                .clip(RoundedCornerShape(14.dp))
                                .clickable(onClick = onOpenEnhancer)
                                .testTag("library_enhancer_btn")
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp)
                            ) {
                                Icon(Icons.Default.AutoAwesome, null, tint = kuro.accent, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = "Mejorar HD",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = kuro.textPrimary,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
                "books" -> {
                    Surface(
                        color = kuro.infoAccent.copy(alpha = 0.14f),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 4.dp)
                            .heightIn(min = 48.dp)
                            .border(1.dp, kuro.infoAccent.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
                            .clip(RoundedCornerShape(14.dp))
                            .clickable(onClick = onOpenAutoNovel)
                            .testTag("library_novel_url_download_btn")
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                        ) {
                            Icon(Icons.Default.CloudDownload, null, tint = kuro.infoAccent, modifier = Modifier.size(20.dp))
                            Text(
                                text = "Descargar novela o libro por enlace (URL)",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = kuro.textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = "EPUB",
                                style = MaterialTheme.typography.labelSmall,
                                color = kuro.textMuted,
                                maxLines = 1
                            )
                        }
                    }
                }
                else -> {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 4.dp)
                    ) {
                        if (KuroFeatureFlags.ENABLE_AUTO_MANGA_URL) {
                            Surface(
                                color = kuro.accentSubtle.copy(alpha = 0.55f),
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .border(1.dp, kuro.accent.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
                                    .clip(RoundedCornerShape(14.dp))
                                    .clickable(onClick = onOpenAutoManga)
                                    .testTag("library_manga_url_download_btn")
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.Center,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp)
                                ) {
                                    Icon(Icons.Default.CloudDownload, null, tint = kuro.accent, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        text = "Manga por URL",
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = kuro.textPrimary,
                                        maxLines = 1,
                                        softWrap = false,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                        Surface(
                            color = kuro.bgCard,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .border(1.dp, kuro.border.copy(alpha = 0.8f), RoundedCornerShape(14.dp))
                                .clip(RoundedCornerShape(14.dp))
                                .clickable(onClick = onOpenAutoNovel)
                                .testTag("library_novel_url_download_btn")
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp)
                            ) {
                                Icon(Icons.AutoMirrored.Filled.MenuBook, null, tint = kuro.infoAccent, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = "Novela por URL",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold,
                                    color = kuro.textPrimary,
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

        if (!selectionMode && (normalizedShelf == "books" || normalizedShelf == "all")) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp)
            ) {
                OutlinedButton(
                    onClick = onTranslateExternalBook,
                    shape = RoundedCornerShape(14.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("library_translate_external_btn")
                ) {
                    Icon(Icons.Default.Translate, null, tint = kuro.infoAccent, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "Traducir archivo",
                        style = MaterialTheme.typography.labelMedium,
                        color = kuro.textPrimary,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                OutlinedButton(
                    onClick = onOpenWordBridgeCloud,
                    shape = RoundedCornerShape(14.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("library_wordbridge_cloud_btn")
                ) {
                    Icon(Icons.Default.CloudQueue, null, tint = kuro.accent, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "Nube WordBridge",
                        style = MaterialTheme.typography.labelMedium,
                        color = kuro.textPrimary,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            if (normalizedShelf == "all") {
                OutlinedButton(
                    onClick = onOpenEnhancer,
                    shape = RoundedCornerShape(14.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp)
                        .heightIn(min = 48.dp)
                        .testTag("library_enhancer_btn")
                ) {
                    Icon(Icons.Default.AutoAwesome, null, tint = kuro.accent, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "Mejorar calidad de archivo (HD)",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = kuro.textPrimary,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp)
        ) {
            Text(
                text = when (normalizedShelf) {
                    "books" -> "${displayList.size} libro(s)"
                    "manga" -> "${displayList.size} manga(s)"
                    else -> "${displayList.size} obra(s)"
                },
                fontFamily = KuroMonoFont,
                style = MaterialTheme.typography.labelSmall,
                color = kuro.textMuted,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (displayList.isNotEmpty()) {
                    IconButton(
                        onClick = {
                            selectionMode = !selectionMode
                            if (!selectionMode) selectedIds = emptySet()
                        },
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(if (selectionMode) kuro.accentSubtle else kuro.bgCard)
                            .testTag("library_multiselect_toggle")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Checklist,
                            contentDescription = "Selección múltiple",
                            tint = if (selectionMode) kuro.accent else kuro.textSecondary
                        )
                    }
                }
            }
        }

        AnimatedVisibility(visible = selectionMode) {
            Surface(
                color = kuro.accentSubtle.copy(alpha = 0.55f),
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp)
                    .border(1.dp, kuro.accent.copy(alpha = 0.50f), RoundedCornerShape(18.dp))
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = "${selectedIds.size} selec.",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = kuro.accent,
                        maxLines = 1,
                        softWrap = false
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = {
                                selectedIds = if (selectedIds.size == displayList.size) {
                                    emptySet()
                                } else {
                                    displayList.map { it.id }.toSet()
                                }
                            },
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(Icons.Default.SelectAll, "Seleccionar todo", tint = kuro.textPrimary)
                        }
                        IconButton(
                            enabled = selectedIds.isNotEmpty(),
                            onClick = {
                                val allFav = displayList.filter { it.id in selectedIds }.all { it.isFavorite }
                                onBatchFavorite(selectedIds, !allFav)
                                selectionMode = false
                                selectedIds = emptySet()
                            },
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(Icons.Default.Favorite, "Favoritos", tint = if (selectedIds.isNotEmpty()) kuro.warning else kuro.textMuted)
                        }
                        if (collections.isNotEmpty()) {
                            IconButton(
                                enabled = selectedIds.isNotEmpty(),
                                onClick = { showBatchCollectionDialog = true },
                                modifier = Modifier.size(48.dp)
                            ) {
                                Icon(Icons.Default.CreateNewFolder, "Mover a colección", tint = if (selectedIds.isNotEmpty()) kuro.accent else kuro.textMuted)
                            }
                        }
                        IconButton(
                            enabled = selectedIds.isNotEmpty(),
                            onClick = { moveVaultIds = selectedIds },
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("library_batch_move_vault_btn")
                        ) {
                            Icon(Icons.Default.Lock, "Mover a Baúl Privado", tint = if (selectedIds.isNotEmpty()) kuro.accent else kuro.textMuted)
                        }
                        IconButton(
                            enabled = selectedIds.isNotEmpty(),
                            onClick = { showBatchDeleteConfirm = true },
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(Icons.Default.Delete, "Eliminar selección", tint = if (selectedIds.isNotEmpty()) kuro.danger else kuro.textMuted)
                        }
                        IconButton(
                            onClick = { selectionMode = false; selectedIds = emptySet() },
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(Icons.Default.Close, "Cancelar selección", tint = kuro.textMuted)
                        }
                    }
                }
            }
        }

        if (mangas.isEmpty()) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(24.dp)
            ) {
                Surface(
                    color = kuro.bgCard,
                    shape = RoundedCornerShape(24.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, kuro.border.copy(alpha = 0.7f), RoundedCornerShape(24.dp))
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.padding(28.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.SearchOff,
                            contentDescription = s.noMatchesTitle,
                            tint = kuro.textMuted,
                            modifier = Modifier.size(50.dp)
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = if (hasActiveQueryOrFilter) s.noMatchesTitle else s.emptyLibraryTitle,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = kuro.textPrimary,
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = if (hasActiveQueryOrFilter) s.noMatchesDesc else s.emptyLibraryDesc,
                            style = MaterialTheme.typography.bodyMedium,
                            color = kuro.textSecondary,
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(18.dp))
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (!hasActiveQueryOrFilter && KuroFeatureFlags.ENABLE_AUTO_MANGA_URL) {
                                Button(
                                    onClick = if (normalizedShelf == "books") onOpenAutoNovel else onOpenAutoManga,
                                    colors = ButtonDefaults.buttonColors(containerColor = kuro.accent),
                                    shape = CircleShape,
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("library_empty_url_action")
                                ) {
                                    Icon(Icons.Default.CloudDownload, null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(if (normalizedShelf == "books") "Novela URL" else "Manga URL", maxLines = 1, softWrap = false)
                                }
                            }
                            OutlinedButton(
                                onClick = if (hasActiveQueryOrFilter) onClearFilters else onOpenImport,
                                shape = CircleShape,
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("library_empty_action")
                            ) {
                                Text(
                                    text = if (hasActiveQueryOrFilter) s.resetFilters else s.importFilesBtn,
                                    color = kuro.textPrimary,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                    }
                }
            }
            return@Column
        }

        if (displayList.isEmpty()) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(24.dp)
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        imageVector = if (normalizedShelf == "books") Icons.AutoMirrored.Filled.MenuBook else Icons.Default.Collections,
                        contentDescription = null,
                        tint = kuro.textMuted,
                        modifier = Modifier.size(46.dp)
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = if (normalizedShelf == "books") "Sin libros EPUB o PDF en esta vista" else "Sin mangas ni cómics en esta vista",
                        style = MaterialTheme.typography.titleSmall,
                        color = kuro.textPrimary,
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (normalizedShelf == "manga" && KuroFeatureFlags.ENABLE_AUTO_MANGA_URL) {
                            Button(
                                onClick = onOpenAutoManga,
                                colors = ButtonDefaults.buttonColors(containerColor = kuro.accent),
                                shape = CircleShape,
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) {
                                Icon(Icons.Default.CloudDownload, null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Descargar manga URL", maxLines = 1, softWrap = false)
                            }
                        } else if (normalizedShelf == "books") {
                            Button(
                                onClick = onOpenAutoNovel,
                                colors = ButtonDefaults.buttonColors(containerColor = kuro.infoAccent),
                                shape = CircleShape,
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) {
                                Icon(Icons.Default.CloudDownload, null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Novela URL", maxLines = 1, softWrap = false)
                            }
                        }
                        OutlinedButton(
                            onClick = { onShelfChange("all") },
                            shape = CircleShape,
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) {
                            Text("Ver todo", color = kuro.textPrimary, maxLines = 1, softWrap = false)
                        }
                    }
                }
            }
            return@Column
        }

        AnimatedContent(
            targetState = viewMode,
            transitionSpec = { fadeIn(tween(200)) togetherWith fadeOut(tween(150)) },
            label = "library_view_mode",
            modifier = Modifier.weight(1f).fillMaxWidth()
        ) { mode ->
            if (mode == ViewMode.LIST) {
                LazyColumn(
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(displayList, key = { it.id }, contentType = { "manga_list_card" }) { manga ->
                        MangaCard(
                            manga = manga,
                            viewMode = ViewMode.LIST,
                            onOpen = { item -> if (selectionMode) toggleSelect(item) else onOpenDetails(item) },
                            onRead = onRead,
                            onToggleFavorite = onToggleFavorite,
                            onToggleRead = onToggleRead,
                            onEdit = onEdit,
                            onDelete = onDelete,
                            onAddToCollection = onAddToCollection,
                            isOfflineIncomplete = manga.id in incompleteMangaIds,
                            onTranslate = onTranslate,
                            onEnhance = onEnhanceItem,
                            onMoveToVault = { item -> moveVaultIds = setOf(item.id) },
                            selectionMode = selectionMode,
                            isSelected = manga.id in selectedIds,
                            onLongSelect = { item ->
                                selectionMode = true
                                selectedIds = selectedIds + item.id
                            }
                        )
                    }
                }
            } else {
                BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                    val minCardWidth = if (mode == ViewMode.GRID_COMPACT) 132.dp else 166.dp
                    val columns = (maxWidth / minCardWidth).toInt().coerceIn(2, 6)
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(columns),
                        contentPadding = PaddingValues(16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        items(displayList, key = { it.id }, contentType = { "manga_grid_card" }) { manga ->
                            MangaCard(
                                manga = manga,
                                viewMode = mode,
                                onOpen = { item -> if (selectionMode) toggleSelect(item) else onOpenDetails(item) },
                                onRead = onRead,
                                onToggleFavorite = onToggleFavorite,
                                onToggleRead = onToggleRead,
                                onEdit = onEdit,
                                onDelete = onDelete,
                                onAddToCollection = onAddToCollection,
                                isOfflineIncomplete = manga.id in incompleteMangaIds,
                                onTranslate = onTranslate,
                                onEnhance = onEnhanceItem,
                                onMoveToVault = { item -> moveVaultIds = setOf(item.id) },
                                selectionMode = selectionMode,
                                isSelected = manga.id in selectedIds,
                                onLongSelect = { item ->
                                    selectionMode = true
                                    selectedIds = selectedIds + item.id
                                }
                            )
                        }
                    }
                }
            }
        }
    }

    if (showBatchCollectionDialog) {
        var pickedCols by remember { mutableStateOf(emptySet<String>()) }
        AlertDialog(
            onDismissRequest = { showBatchCollectionDialog = false },
            containerColor = kuro.bgCard,
            title = { Text("Añadir ${selectedIds.size} obra(s) a colecciones", color = kuro.textPrimary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    collections.forEach { col ->
                        val checked = col.id in pickedCols
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable {
                                    pickedCols = if (checked) pickedCols - col.id else pickedCols + col.id
                                }
                                .padding(vertical = 4.dp)
                        ) {
                            Checkbox(
                                checked = checked,
                                onCheckedChange = {
                                    pickedCols = if (checked) pickedCols - col.id else pickedCols + col.id
                                }
                            )
                            Text(col.name, color = kuro.textPrimary, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    enabled = pickedCols.isNotEmpty(),
                    onClick = {
                        onBatchAssignCollections(selectedIds, pickedCols)
                        showBatchCollectionDialog = false
                        selectionMode = false
                        selectedIds = emptySet()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = kuro.accent)
                ) { Text("Aplicar") }
            },
            dismissButton = {
                TextButton(onClick = { showBatchCollectionDialog = false }) {
                    Text("Cancelar", color = kuro.textSecondary)
                }
            }
        )
    }

    if (showBatchDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showBatchDeleteConfirm = false },
            containerColor = kuro.bgCard,
            title = { Text("Eliminar ${selectedIds.size} elemento(s)", color = kuro.textPrimary) },
            text = {
                Text(
                    "Se eliminarán las obras seleccionadas de la biblioteca (y sus copias internas locales).",
                    color = kuro.textSecondary
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onBatchDelete(selectedIds)
                        showBatchDeleteConfirm = false
                        selectionMode = false
                        selectedIds = emptySet()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = kuro.danger)
                ) { Text("Eliminar") }
            },
            dismissButton = {
                TextButton(onClick = { showBatchDeleteConfirm = false }) {
                    Text("Cancelar", color = kuro.textSecondary)
                }
            }
        )
    }

    if (moveVaultIds.isNotEmpty()) {
        AlertDialog(
            onDismissRequest = {
                moveVaultIds = emptySet()
                inlineVaultPass = ""
                inlineVaultError = false
            },
            containerColor = kuro.bgCard,
            title = { Text("Mover ${moveVaultIds.size} obra(s) al Baúl Privado", color = kuro.textPrimary) },
            text = {
                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 360.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    when {
                        !vaultConfigured -> {
                            Text(
                                "El Baúl Privado aún no tiene contraseña configurada. Configúralo en Privado para cifrar y proteger mangas y libros.",
                                style = MaterialTheme.typography.bodySmall,
                                color = kuro.textSecondary
                            )
                            Button(
                                onClick = {
                                    moveVaultIds = emptySet()
                                    onGoToPrivateVault()
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = kuro.accent),
                                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                            ) {
                                Icon(Icons.Default.Lock, null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Configurar Privado")
                            }
                        }
                        !vaultUnlocked -> {
                            Text(
                                "Desbloquea el baúl privado para elegir la carpeta de destino:",
                                style = MaterialTheme.typography.bodySmall,
                                color = kuro.textSecondary
                            )
                            OutlinedTextField(
                                value = inlineVaultPass,
                                onValueChange = { inlineVaultPass = it; inlineVaultError = false },
                                label = { Text("Contraseña privada") },
                                singleLine = true,
                                visualTransformation = if (inlineShowPass) VisualTransformation.None else PasswordVisualTransformation(),
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                                trailingIcon = {
                                    IconButton(onClick = { inlineShowPass = !inlineShowPass }, modifier = Modifier.size(48.dp)) {
                                        Icon(if (inlineShowPass) Icons.Default.VisibilityOff else Icons.Default.Visibility, "Mostrar/ocultar")
                                    }
                                },
                                modifier = Modifier.fillMaxWidth()
                            )
                            if (inlineVaultError) {
                                Text("Contraseña incorrecta.", color = kuro.danger, style = MaterialTheme.typography.labelSmall)
                            }
                            Button(
                                onClick = {
                                    scope.launch {
                                        val ok = onUnlockVault(inlineVaultPass.toCharArray())
                                        if (!ok) inlineVaultError = true else inlineVaultPass = ""
                                    }
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = kuro.accent),
                                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                            ) {
                                Icon(Icons.Default.Lock, null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Desbloquear baúl")
                            }
                        }
                        else -> {
                            Text(
                                "Se cifrarán copias locales AES-256-GCM y se retirarán de la biblioteca normal.",
                                style = MaterialTheme.typography.bodySmall,
                                color = kuro.textSecondary
                            )
                            Surface(
                                color = kuro.accentSubtle.copy(alpha = 0.45f),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .border(1.dp, kuro.accent.copy(alpha = 0.35f), RoundedCornerShape(10.dp))
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable {
                                        onMoveToVault(moveVaultIds, null)
                                        moveVaultIds = emptySet()
                                        selectionMode = false
                                        selectedIds = emptySet()
                                    }
                                    .testTag("library_move_vault_root")
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                                ) {
                                    Icon(Icons.Default.Shield, null, tint = kuro.accent, modifier = Modifier.size(18.dp))
                                    Text("Baúl Privado (Raíz)", color = kuro.textPrimary, fontWeight = FontWeight.SemiBold)
                                }
                            }
                            vaultFolders.forEach { vf ->
                                Surface(
                                    color = kuro.accentSubtle.copy(alpha = 0.30f),
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp)
                                        .border(1.dp, kuro.accent.copy(alpha = 0.25f), RoundedCornerShape(10.dp))
                                        .clip(RoundedCornerShape(10.dp))
                                        .clickable {
                                            onMoveToVault(moveVaultIds, vf.id)
                                            moveVaultIds = emptySet()
                                            selectionMode = false
                                            selectedIds = emptySet()
                                        }
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                                    ) {
                                        Icon(Icons.Default.Lock, null, tint = kuro.accent, modifier = Modifier.size(18.dp))
                                        Text("Privado · ${vf.name}", color = kuro.textPrimary)
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { moveVaultIds = emptySet() }) {
                    Text("Cerrar", color = kuro.textSecondary)
                }
            }
        )
    }
}
