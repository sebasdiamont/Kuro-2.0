package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FolderSpecial
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.Collection
import com.example.data.model.DEFAULT_COLLECTION_IDS
import com.example.data.model.MangaItem
import com.example.data.model.ReadingStatus
import com.example.data.model.ViewMode
import com.example.ui.components.KuroEmptyStateCard
import com.example.ui.components.LocalLiquidGlassActive
import com.example.ui.components.MangaCard
import com.example.ui.components.MangaCoverImage
import com.example.ui.components.LocalFloatingGlassDockBottomPadding
import com.example.ui.theme.KuroMonoFont
import com.example.ui.theme.LocalKuroColors
import com.example.ui.theme.LocalKuroStrings
import com.example.ui.theme.localizedDescription
import com.example.ui.theme.localizedName
import com.example.ui.theme.parseHexColor
import com.example.ui.theme.t
import java.util.UUID

private val COLLECTION_COLOR_PALETTE = listOf(
    "#8B5CF6", "#EC4899", "#3B82F6", "#10B981",
    "#F59E0B", "#EF4444", "#06B6D4", "#6366F1"
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CollectionsScreen(
    collections: List<Collection>,
    mangas: List<MangaItem>,
    selectedCollectionId: String?,
    onSelectCollection: (String?) -> Unit,
    onSaveCollection: (Collection) -> Unit,
    onDeleteCollection: (String) -> Unit,
    onOpenDetails: (MangaItem) -> Unit,
    onRead: (MangaItem) -> Unit,
    onToggleFavorite: (MangaItem) -> Unit,
    onToggleRead: (MangaItem) -> Unit,
    onEdit: (MangaItem) -> Unit,
    onDelete: (MangaItem) -> Unit,
    onAddToCollection: (MangaItem) -> Unit,
    onTranslate: ((MangaItem) -> Unit)? = null,
    onSwitchShelf: (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val kuro = LocalKuroColors.current
    val s = LocalKuroStrings.current
    var editingCollection by remember { mutableStateOf<Collection?>(null) }
    var isCreatingCollection by remember { mutableStateOf(false) }
    var deleteConfirmCol by remember { mutableStateOf<Collection?>(null) }

    fun mangasForCollection(col: Collection): List<MangaItem> {
        return mangas.filter { m ->
            when (col.id) {
                "favorites" -> m.isFavorite || m.collections.contains("favorites")
                "reading" -> m.status == ReadingStatus.READING || m.collections.contains("reading")
                "completed" -> m.isFinished || m.collections.contains("completed")
                else -> m.collections.contains(col.id)
            }
        }
    }

    val activeCol = remember(collections, selectedCollectionId) {
        collections.firstOrNull { it.id == selectedCollectionId }
    }

    if (activeCol != null) {
        val matching = remember(mangas, activeCol) { mangasForCollection(activeCol) }
        val colColor = parseHexColor(activeCol.color, kuro.accent)

        Column(
            modifier = modifier
                .fillMaxSize()
                .then(if (LocalLiquidGlassActive.current) Modifier else Modifier.background(kuro.bgBase))
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                colColor.copy(alpha = if (LocalLiquidGlassActive.current) 0.16f else 0.14f),
                                if (LocalLiquidGlassActive.current) Color.Transparent else kuro.bgBase
                            )
                        )
                    )
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(40.dp)
                                .clip(RoundedCornerShape(13.dp))
                                .background(kuro.bgSurface)
                                .border(0.75.dp, kuro.border.copy(alpha = 0.72f), RoundedCornerShape(13.dp))
                                .clickable { onSelectCollection(null) }
                                .testTag("collection_back_button")
                        ) {
                            Icon(
                                Icons.AutoMirrored.Filled.ArrowBack,
                                s.t("Volver a colecciones", "Back to collections"),
                                tint = kuro.textPrimary,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                            Text(
                                activeCol.localizedName(s),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = kuro.textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                s.t("${matching.size} TÍTULO(S)", "${matching.size} TITLE(S)"),
                                fontFamily = KuroMonoFont,
                                fontSize = 10.sp,
                                letterSpacing = 0.6.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = colColor
                            )
                        }
                    }
                    if (!DEFAULT_COLLECTION_IDS.contains(activeCol.id)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(RoundedCornerShape(13.dp))
                                    .background(kuro.bgSurface)
                                    .border(0.75.dp, kuro.border.copy(alpha = 0.72f), RoundedCornerShape(13.dp))
                                    .clickable {
                                        isCreatingCollection = false
                                        editingCollection = activeCol
                                    }
                            ) {
                                Icon(Icons.Default.Edit, s.t("Editar colección", "Edit collection"), tint = kuro.textSecondary, modifier = Modifier.size(18.dp))
                            }
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(RoundedCornerShape(13.dp))
                                    .background(kuro.danger.copy(alpha = 0.10f))
                                    .border(0.75.dp, kuro.danger.copy(alpha = 0.35f), RoundedCornerShape(13.dp))
                                    .clickable { deleteConfirmCol = activeCol }
                            ) {
                                Icon(Icons.Default.Delete, s.t("Eliminar colección", "Delete collection"), tint = kuro.danger, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(0.75.dp)
                    .background(kuro.borderSubtle.copy(alpha = 0.7f))
            )

            if (matching.isEmpty()) {
                Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize().padding(24.dp)) {
                    KuroEmptyStateCard(
                        icon = Icons.Default.FolderSpecial,
                        title = s.t("Colección vacía", "Empty collection"),
                        subtitle = s.t("Añade títulos a \"${activeCol.localizedName(s)}\" desde su menú contextual o selección múltiple.", "Add titles to \"${activeCol.localizedName(s)}\" from the context menu or multi-select.")
                    )
                }
            } else {
                BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                    val columns = (maxWidth / 164.dp).toInt().coerceIn(2, 6)
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(columns),
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 16.dp + LocalFloatingGlassDockBottomPadding.current),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        items(matching, key = { it.id }) { manga ->
                            MangaCard(
                                manga = manga,
                                viewMode = ViewMode.GRID_LARGE,
                                onOpen = onOpenDetails,
                                onRead = onRead,
                                onToggleFavorite = onToggleFavorite,
                                onToggleRead = onToggleRead,
                                onEdit = onEdit,
                                onDelete = onDelete,
                                onAddToCollection = onAddToCollection,
                                onTranslate = onTranslate,
                                modifier = Modifier.animateItem()
                            )
                        }
                    }
                }
            }
        }
    } else {
        Column(
            modifier = modifier
                .fillMaxSize()
                .then(if (LocalLiquidGlassActive.current) Modifier else Modifier.background(kuro.bgBase))
        ) {
            LibrarySectionSwitcherStrip(
                activeSection = "collections",
                onSelectSection = onSwitchShelf
            )

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                kuro.accent.copy(alpha = if (LocalLiquidGlassActive.current) 0.12f else 0.09f),
                                if (LocalLiquidGlassActive.current) Color.Transparent else kuro.bgBase
                            )
                        )
                    )
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Box(
                            modifier = Modifier
                                .width(4.dp)
                                .height(30.dp)
                                .clip(CircleShape)
                                .background(Brush.verticalGradient(listOf(kuro.accent, kuro.accentSecondary)))
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                            Text(
                                s.collectionsTitle,
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                color = kuro.textPrimary
                            )
                            Text(
                                s.t("${collections.size} ESTANTERÍAS ACTIVAS", "${collections.size} ACTIVE SHELVES"),
                                fontFamily = KuroMonoFont,
                                fontSize = 10.sp,
                                letterSpacing = 0.6.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = kuro.accent.copy(alpha = 0.85f)
                            )
                        }
                    }
                    Button(
                        onClick = {
                            isCreatingCollection = true
                            editingCollection = Collection(
                                id = "col_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(4)}",
                                name = "",
                                color = COLLECTION_COLOR_PALETTE.first()
                            )
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = kuro.accent),
                        shape = RoundedCornerShape(13.dp),
                        modifier = Modifier
                            .heightIn(min = 42.dp)
                            .testTag("create_collection_button")
                    ) {
                        Icon(Icons.Default.Add, null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(s.newCollection, fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false)
                    }
                }
            }

            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val columns = (maxWidth / 228.dp).toInt().coerceIn(1, 3)
                LazyVerticalGrid(
                    columns = GridCells.Fixed(columns),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 16.dp + LocalFloatingGlassDockBottomPadding.current),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(collections, key = { it.id }) { col ->
                        val items = mangasForCollection(col)
                        val colColor = parseHexColor(col.color, kuro.accent)
                        Surface(
                            color = kuro.bgSurface,
                            shape = RoundedCornerShape(18.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .animateItem()
                                .border(0.8.dp, colColor.copy(alpha = 0.34f), RoundedCornerShape(18.dp))
                                .clip(RoundedCornerShape(18.dp))
                                .clickable { onSelectCollection(col.id) }
                                .testTag("collection_card_${col.id}")
                        ) {
                            Column(
                                modifier = Modifier.background(
                                    Brush.linearGradient(
                                        colors = listOf(colColor.copy(alpha = 0.11f), Color.Transparent)
                                    )
                                )
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(3.dp)
                                        .background(
                                            Brush.horizontalGradient(
                                                colors = listOf(colColor, colColor.copy(alpha = 0.25f))
                                            )
                                        )
                                )
                                Column(modifier = Modifier.padding(14.dp)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                            Text(
                                                col.localizedName(s),
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = FontWeight.Bold,
                                                color = kuro.textPrimary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                "${items.size} ${if (items.size == 1) s.titleSingular else s.titlePlural}".uppercase(),
                                                fontFamily = KuroMonoFont,
                                                fontSize = 10.sp,
                                                letterSpacing = 0.5.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = colColor
                                            )
                                        }
                                        if (col.isPinned) {
                                            Box(
                                                contentAlignment = Alignment.Center,
                                                modifier = Modifier
                                                    .size(28.dp)
                                                    .clip(RoundedCornerShape(9.dp))
                                                    .background(colColor.copy(alpha = 0.14f))
                                            ) {
                                                Icon(Icons.Default.PushPin, s.t("Fijada", "Pinned"), tint = colColor, modifier = Modifier.size(14.dp))
                                            }
                                        }
                                    }
                                    if (col.localizedDescription(s).isNotBlank()) {
                                        Spacer(modifier = Modifier.height(6.dp))
                                        Text(col.localizedDescription(s), style = MaterialTheme.typography.bodySmall, color = kuro.textSecondary, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    }
                                    if (items.isNotEmpty()) {
                                        Spacer(modifier = Modifier.height(12.dp))
                                        Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                                            items.take(4).forEach { m ->
                                                MangaCoverImage(
                                                    coverPath = m.coverPath,
                                                    title = m.title,
                                                    modifier = Modifier
                                                        .width(44.dp)
                                                        .height(62.dp)
                                                        .clip(RoundedCornerShape(9.dp))
                                                        .border(0.6.dp, kuro.border.copy(alpha = 0.8f), RoundedCornerShape(9.dp))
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
        }
    }

    editingCollection?.let { target ->
        var name by remember(target.id) { mutableStateOf(target.name) }
        var desc by remember(target.id) { mutableStateOf(target.description) }
        var selectedColor by remember(target.id) { mutableStateOf(target.color) }

        AlertDialog(
            onDismissRequest = { editingCollection = null },
            containerColor = kuro.bgCard,
            title = { Text(if (isCreatingCollection) s.t("Nueva Colección", "New Collection") else s.t("Editar Colección", "Edit Collection"), color = kuro.textPrimary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text(s.t("Nombre", "Name")) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = desc, onValueChange = { desc = it }, label = { Text(s.t("Descripción", "Description")) }, maxLines = 2, modifier = Modifier.fillMaxWidth())
                    Text(s.t("Color distintivo", "Accent color"), style = MaterialTheme.typography.labelMedium, color = kuro.textSecondary)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        COLLECTION_COLOR_PALETTE.forEach { hex ->
                            val c = parseHexColor(hex, kuro.accent)
                            val isSel = selectedColor == hex
                            Box(
                                modifier = Modifier
                                    .size(32.dp)
                                    .clip(CircleShape)
                                    .background(c)
                                    .border(if (isSel) 2.5.dp else 0.dp, Color.White, CircleShape)
                                    .clickable { selectedColor = hex }
                            )
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    enabled = name.isNotBlank(),
                    onClick = {
                        onSaveCollection(target.copy(name = name.trim(), description = desc.trim(), color = selectedColor))
                        editingCollection = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = kuro.accent)
                ) { Text(if (isCreatingCollection) s.t("Crear", "Create") else s.save) }
            },
            dismissButton = {
                TextButton(onClick = { editingCollection = null }) { Text(s.cancel, color = kuro.textSecondary) }
            }
        )
    }

    deleteConfirmCol?.let { col ->
        AlertDialog(
            onDismissRequest = { deleteConfirmCol = null },
            containerColor = kuro.bgCard,
            title = { Text(s.t("¿Eliminar colección \"${col.localizedName(s)}\"?", "Delete collection \"${col.localizedName(s)}\"?"), color = kuro.textPrimary) },
            text = { Text(s.t("Los títulos no se eliminarán de tu biblioteca.", "Titles will not be deleted from your library."), color = kuro.textSecondary) },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteCollection(col.id)
                        deleteConfirmCol = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = kuro.danger)
                ) { Text(s.delete) }
            },
            dismissButton = {
                TextButton(onClick = { deleteConfirmCol = null }) { Text(s.cancel, color = kuro.textSecondary) }
            }
        )
    }
}
