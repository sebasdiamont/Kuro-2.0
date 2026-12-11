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
import com.example.data.model.Collection
import com.example.data.model.DEFAULT_COLLECTION_IDS
import com.example.data.model.MangaItem
import com.example.data.model.ReadingStatus
import com.example.data.model.ViewMode
import com.example.ui.components.MangaCard
import com.example.ui.components.MangaCoverImage
import com.example.ui.theme.KuroMonoFont
import com.example.ui.theme.LocalKuroColors
import com.example.ui.theme.LocalKuroStrings
import com.example.ui.theme.parseHexColor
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

        Column(modifier = modifier.fillMaxSize()) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier
                    .fillMaxWidth()
                    .background(kuro.bgSurface)
                    .border(0.5.dp, kuro.border)
                    .padding(horizontal = 8.dp, vertical = 6.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                    IconButton(
                        onClick = { onSelectCollection(null) },
                        modifier = Modifier.size(48.dp).testTag("collection_back_button")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, "Volver a colecciones", tint = kuro.textPrimary)
                    }
                    Box(
                        modifier = Modifier
                            .size(12.dp)
                            .clip(CircleShape)
                            .background(colColor)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(activeCol.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = kuro.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("${matching.size} título(s)", fontFamily = KuroMonoFont, style = MaterialTheme.typography.bodySmall, color = kuro.textMuted)
                    }
                }
                if (!DEFAULT_COLLECTION_IDS.contains(activeCol.id)) {
                    Row {
                        IconButton(
                            onClick = {
                                isCreatingCollection = false
                                editingCollection = activeCol
                            },
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(Icons.Default.Edit, "Editar colección", tint = kuro.textSecondary)
                        }
                        IconButton(
                            onClick = { deleteConfirmCol = activeCol },
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(Icons.Default.Delete, "Eliminar colección", tint = kuro.danger)
                        }
                    }
                }
            }

            if (matching.isEmpty()) {
                Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize().padding(24.dp)) {
                    Text(
                        text = "No hay títulos en esta colección todavía.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = kuro.textMuted
                    )
                }
            } else {
                BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                    val columns = (maxWidth / 166.dp).toInt().coerceIn(2, 6)
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(columns),
                        contentPadding = PaddingValues(16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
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
        Column(modifier = modifier.fillMaxSize()) {
            Surface(
                color = kuro.bgCard,
                shape = RoundedCornerShape(24.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp)
                    .border(1.dp, kuro.accent.copy(alpha = 0.25f), RoundedCornerShape(24.dp))
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            Brush.horizontalGradient(
                                colors = listOf(kuro.accent.copy(alpha = 0.14f), Color.Transparent)
                            )
                        )
                        .padding(horizontal = 18.dp, vertical = 14.dp)
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(s.collectionsTitle, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.ExtraBold, color = kuro.textPrimary)
                        Text("${collections.size} estanterías activas", fontFamily = KuroMonoFont, style = MaterialTheme.typography.bodySmall, color = kuro.textMuted)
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
                        shape = RoundedCornerShape(99.dp),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("create_collection_button")
                    ) {
                        Icon(Icons.Default.Add, null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(s.newCollection, maxLines = 1, softWrap = false)
                    }
                }
            }

            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val columns = (maxWidth / 230.dp).toInt().coerceIn(1, 3)
                LazyVerticalGrid(
                    columns = GridCells.Fixed(columns),
                    contentPadding = PaddingValues(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(collections, key = { it.id }) { col ->
                        val items = mangasForCollection(col)
                        val colColor = parseHexColor(col.color, kuro.accent)
                        Surface(
                            color = kuro.bgCard,
                            shape = RoundedCornerShape(18.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .animateItem()
                                .border(1.dp, colColor.copy(alpha = 0.28f), RoundedCornerShape(18.dp))
                                .clip(RoundedCornerShape(18.dp))
                                .clickable { onSelectCollection(col.id) }
                                .testTag("collection_card_${col.id}")
                        ) {
                            Column(modifier = Modifier.padding(16.dp)) {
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
                                        Box(
                                            contentAlignment = Alignment.Center,
                                            modifier = Modifier
                                                .size(38.dp)
                                                .clip(RoundedCornerShape(12.dp))
                                                .background(colColor.copy(alpha = 0.18f))
                                        ) {
                                            Icon(Icons.Default.FolderSpecial, null, tint = colColor, modifier = Modifier.size(20.dp))
                                        }
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(col.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = kuro.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            Text("${items.size} ${if (items.size == 1) s.titleSingular else s.titlePlural}", fontFamily = KuroMonoFont, style = MaterialTheme.typography.bodySmall, color = kuro.textMuted)
                                        }
                                    }
                                    if (col.isPinned) {
                                        Icon(Icons.Default.PushPin, "Fijada", tint = colColor, modifier = Modifier.size(16.dp))
                                    }
                                }
                                if (col.description.isNotBlank()) {
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Text(col.description, style = MaterialTheme.typography.bodySmall, color = kuro.textSecondary, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                }
                                if (items.isNotEmpty()) {
                                    Spacer(modifier = Modifier.height(10.dp))
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        items.take(4).forEach { m ->
                                            MangaCoverImage(
                                                coverPath = m.coverPath,
                                                title = m.title,
                                                modifier = Modifier
                                                    .width(46.dp)
                                                    .height(64.dp)
                                                    .clip(RoundedCornerShape(8.dp))
                                                    .border(0.5.dp, kuro.border, RoundedCornerShape(8.dp))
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

    editingCollection?.let { target ->
        var name by remember(target.id) { mutableStateOf(target.name) }
        var desc by remember(target.id) { mutableStateOf(target.description) }
        var selectedColor by remember(target.id) { mutableStateOf(target.color) }

        AlertDialog(
            onDismissRequest = { editingCollection = null },
            containerColor = kuro.bgCard,
            title = { Text(if (isCreatingCollection) "Nueva Colección" else "Editar Colección", color = kuro.textPrimary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Nombre") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = desc, onValueChange = { desc = it }, label = { Text("Descripción") }, maxLines = 2, modifier = Modifier.fillMaxWidth())
                    Text("Color distintivo", style = MaterialTheme.typography.labelMedium, color = kuro.textSecondary)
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
                ) { Text(if (isCreatingCollection) "Crear" else "Guardar") }
            },
            dismissButton = {
                TextButton(onClick = { editingCollection = null }) { Text("Cancelar", color = kuro.textSecondary) }
            }
        )
    }

    deleteConfirmCol?.let { col ->
        AlertDialog(
            onDismissRequest = { deleteConfirmCol = null },
            containerColor = kuro.bgCard,
            title = { Text("¿Eliminar colección \"${col.name}\"?", color = kuro.textPrimary) },
            text = { Text("Los títulos no se eliminarán de tu biblioteca.", color = kuro.textSecondary) },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteCollection(col.id)
                        deleteConfirmCol = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = kuro.danger)
                ) { Text("Eliminar") }
            },
            dismissButton = {
                TextButton(onClick = { deleteConfirmCol = null }) { Text("Cancelar", color = kuro.textSecondary) }
            }
        )
    }
}
