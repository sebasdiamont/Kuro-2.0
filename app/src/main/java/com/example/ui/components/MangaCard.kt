package com.example.ui.components

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.size.Precision
import com.example.data.model.MangaItem
import com.example.data.model.StorageType
import com.example.data.model.ViewMode
import com.example.data.parser.BookLanguageDetector
import com.example.ui.theme.KuroMonoFont
import com.example.ui.theme.LocalKuroColors
import java.io.File

@Composable
fun MangaCoverImage(
    coverPath: String,
    title: String,
    modifier: Modifier = Modifier
) {
    val kuro = LocalKuroColors.current
    val context = LocalContext.current
    var loadFailed by remember(coverPath) { mutableStateOf(false) }

    if (coverPath.isNotBlank() && !loadFailed) {
        val request = remember(coverPath) {
            ImageRequest.Builder(context)
                .data(File(coverPath))
                .size(360, 520)
                .precision(Precision.INEXACT)
                .build()
        }
        AsyncImage(
            model = request,
            contentDescription = "Portada de $title",
            contentScale = ContentScale.Crop,
            onError = { loadFailed = true },
            modifier = modifier
        )
    } else {
        Box(
            contentAlignment = Alignment.Center,
            modifier = modifier.background(
                Brush.linearGradient(listOf(kuro.bgElevated, kuro.bgBase))
            )
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = "讀",
                    fontSize = 26.sp,
                    fontWeight = FontWeight.Bold,
                    color = kuro.accent.copy(alpha = 0.55f)
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Sin portada",
                    style = MaterialTheme.typography.labelSmall,
                    color = kuro.textMuted,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun MangaCard(
    manga: MangaItem,
    viewMode: ViewMode,
    onOpen: (MangaItem) -> Unit,
    onRead: (MangaItem) -> Unit,
    onToggleFavorite: (MangaItem) -> Unit,
    onToggleRead: (MangaItem) -> Unit,
    onEdit: (MangaItem) -> Unit,
    onDelete: (MangaItem) -> Unit,
    onAddToCollection: (MangaItem) -> Unit,
    isOfflineIncomplete: Boolean = false,
    onTranslate: ((MangaItem) -> Unit)? = null,
    onEnhance: ((MangaItem) -> Unit)? = null,
    onMoveToVault: ((MangaItem) -> Unit)? = null,
    selectionMode: Boolean = false,
    isSelected: Boolean = false,
    onLongSelect: ((MangaItem) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val kuro = LocalKuroColors.current
    var showMenu by remember { mutableStateOf(false) }
    val progress = manga.progressPercent
    val progressFraction = (progress / 100f).coerceIn(0f, 1f)
    val isFinished = manga.isFinished
    val isInternal = manga.storageType == StorageType.INTERNAL
    val isBook = manga.format.isTextOrPdfBook
    val langCode = remember(manga.language, manga.title, manga.description, manga.tags, manga.format) {
        BookLanguageDetector.resolveBadgeCode(manga)
    }
    val typeAccent = if (isBook) kuro.infoAccent else kuro.accent
    val unitLabel = if (manga.format.isBookFormat) "Cap." else "Pág."
    val borderColor = if (isSelected) kuro.accent else kuro.border.copy(alpha = 0.7f)
    val borderWidth = if (isSelected) 2.dp else 0.8.dp

    if (viewMode == ViewMode.LIST) {
        Surface(
            color = if (isSelected) kuro.accentSubtle.copy(alpha = 0.38f) else kuro.bgCard,
            shape = RoundedCornerShape(20.dp),
            tonalElevation = 2.dp,
            modifier = modifier
                .fillMaxWidth()
                .border(borderWidth, borderColor, RoundedCornerShape(20.dp))
                .clip(RoundedCornerShape(20.dp))
                .combinedClickable(
                    onClick = { onOpen(manga) },
                    onLongClick = { onLongSelect?.invoke(manga) }
                )
                .testTag("manga_card_${manga.id}")
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .width(66.dp)
                        .height(94.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(kuro.bgBase)
                ) {
                    MangaCoverImage(manga.coverPath, manga.title, Modifier.fillMaxSize())
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(5.dp)
                    ) {
                        val listTopLabel = if (isBook && langCode.isNotBlank()) {
                            "${manga.format.ext.uppercase()}·$langCode"
                        } else {
                            manga.format.ext.uppercase()
                        }
                        BadgePill(
                            text = listTopLabel,
                            bg = if (isBook) kuro.infoAccent.copy(alpha = 0.92f) else Color.Black.copy(alpha = 0.78f),
                            fg = Color.White
                        )
                    }
                    if (progress > 0) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomStart)
                                .fillMaxWidth()
                                .height(3.5.dp)
                                .background(Color.Black.copy(alpha = 0.65f))
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxHeight()
                                    .fillMaxWidth(progressFraction)
                                    .background(if (isFinished) kuro.success else typeAccent)
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.width(14.dp))

                Column(
                    verticalArrangement = Arrangement.spacedBy(5.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = manga.title,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = kuro.textPrimary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (manga.isFavorite) {
                            Icon(
                                imageVector = Icons.Default.Favorite,
                                contentDescription = "Favorito",
                                tint = kuro.warning,
                                modifier = Modifier.size(14.dp)
                            )
                        }
                    }

                    Text(
                        text = buildString {
                            append(manga.author.ifBlank { "Autor desconocido" })
                            if (!manga.volumeLabel.isNullOrBlank()) append(" · ${manga.volumeLabel}")
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = kuro.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(5.dp)
                                .clip(RoundedCornerShape(99.dp))
                                .background(kuro.bgElevated)
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxHeight()
                                    .fillMaxWidth(progressFraction.coerceAtLeast(if (progress > 0) 0.04f else 0f))
                                    .clip(RoundedCornerShape(99.dp))
                                    .background(if (isFinished) kuro.success else typeAccent)
                            )
                        }
                        Text(
                            text = "$unitLabel ${manga.currentPage}/${manga.pageCount} · ${if (isFinished) "100%" else "$progress%"}",
                            fontFamily = KuroMonoFont,
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (isFinished) kuro.success else kuro.textMuted,
                            maxLines = 1,
                            softWrap = false
                        )
                    }

                    if (!manga.isAvailable || isOfflineIncomplete) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                            if (!manga.isAvailable) {
                                Icon(
                                    imageVector = Icons.Default.ErrorOutline,
                                    contentDescription = "Archivo no disponible",
                                    tint = kuro.danger,
                                    modifier = Modifier.size(14.dp)
                                )
                                Text("Archivo sin acceso", style = MaterialTheme.typography.labelSmall, color = kuro.danger)
                            } else if (isOfflineIncomplete) {
                                BadgePill(
                                    text = "Incompleta",
                                    bg = kuro.warning.copy(alpha = 0.2f),
                                    fg = kuro.warning
                                )
                            }
                        }
                    }
                }

                if (selectionMode) {
                    Icon(
                        imageVector = if (isSelected) Icons.Default.CheckCircle else Icons.Default.RadioButtonUnchecked,
                        contentDescription = if (isSelected) "Seleccionado" else "No seleccionado",
                        tint = if (isSelected) kuro.accent else kuro.textMuted,
                        modifier = Modifier.padding(8.dp).size(24.dp)
                    )
                } else {
                    IconButton(
                        onClick = { onRead(manga) },
                        modifier = Modifier
                            .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                            .testTag("read_button_${manga.id}")
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(typeAccent)
                        ) {
                            Icon(
                                imageVector = if (isBook) Icons.AutoMirrored.Filled.MenuBook else Icons.Default.PlayArrow,
                                contentDescription = "Leer ahora",
                                tint = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }

                    Box {
                        IconButton(
                            onClick = { showMenu = true },
                            modifier = Modifier
                                .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                                .testTag("menu_button_${manga.id}")
                        ) {
                            Icon(
                                imageVector = Icons.Default.MoreVert,
                                contentDescription = "Más opciones",
                                tint = kuro.textMuted
                            )
                        }
                        MangaCardDropdown(
                            expanded = showMenu,
                            onDismiss = { showMenu = false },
                            manga = manga,
                            onToggleFavorite = onToggleFavorite,
                            onToggleRead = onToggleRead,
                            onAddToCollection = onAddToCollection,
                            onEdit = onEdit,
                            onTranslate = onTranslate,
                            onEnhance = onEnhance,
                            onMoveToVault = onMoveToVault,
                            onDelete = onDelete
                        )
                    }
                }
            }
        }
        return
    }

    val isCompact = viewMode == ViewMode.GRID_COMPACT

    Surface(
        color = if (isSelected) kuro.accentSubtle.copy(alpha = 0.34f) else kuro.bgCard,
        shape = RoundedCornerShape(18.dp),
        tonalElevation = 1.dp,
        modifier = modifier
            .fillMaxWidth()
            .border(borderWidth, borderColor, RoundedCornerShape(18.dp))
            .clip(RoundedCornerShape(18.dp))
            .combinedClickable(
                onClick = { onOpen(manga) },
                onLongClick = { onLongSelect?.invoke(manga) }
            )
            .testTag("manga_card_${manga.id}")
    ) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(if (isCompact) 3f / 4.1f else 3f / 4.3f)
                    .background(kuro.bgBase)
            ) {
                MangaCoverImage(manga.coverPath, manga.title, Modifier.fillMaxSize())

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(64.dp)
                        .align(Alignment.BottomCenter)
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.Transparent, Color.Black.copy(alpha = 0.78f))
                            )
                        )
                )

                Row(
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(8.dp)
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        BadgePill(
                            text = manga.format.ext.uppercase(),
                            bg = if (isBook) kuro.infoAccent.copy(alpha = 0.92f) else Color.Black.copy(alpha = 0.75f),
                            fg = Color.White
                        )
                        if (isBook && langCode.isNotBlank()) {
                            BadgePill(
                                text = langCode,
                                bg = Color.Black.copy(alpha = 0.78f),
                                fg = Color.White,
                                modifier = Modifier.testTag("manga_lang_badge_${manga.id}")
                            )
                        }
                    }
                    when {
                        selectionMode -> {
                            Icon(
                                imageVector = if (isSelected) Icons.Default.CheckCircle else Icons.Default.RadioButtonUnchecked,
                                contentDescription = if (isSelected) "Seleccionado" else "No seleccionado",
                                tint = if (isSelected) kuro.accent else Color.White,
                                modifier = Modifier
                                    .size(22.dp)
                                    .clip(CircleShape)
                                    .background(Color.Black.copy(alpha = 0.65f))
                            )
                        }
                        !manga.isAvailable -> {
                            BadgePill(text = "Falta", bg = kuro.danger, fg = Color.White)
                        }
                        isOfflineIncomplete -> {
                            BadgePill(text = "Inc.", bg = kuro.warning, fg = Color.White)
                        }
                    }
                }

                if (!selectionMode) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(3.dp)
                            .size(48.dp)
                            .clip(CircleShape)
                            .clickable { onRead(manga) }
                            .testTag("read_button_${manga.id}")
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(typeAccent)
                                .border(1.dp, Color.White.copy(alpha = 0.35f), CircleShape)
                        ) {
                            Icon(
                                imageVector = if (isBook) Icons.AutoMirrored.Filled.MenuBook else Icons.Default.PlayArrow,
                                contentDescription = "Leer ${manga.title}",
                                tint = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }

                Box(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth()
                        .height(3.dp)
                        .background(Color.Black.copy(alpha = 0.42f))
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .fillMaxWidth(progressFraction)
                            .background(if (isFinished) kuro.success else typeAccent)
                    )
                }
            }

            Column(modifier = Modifier.padding(start = 10.dp, end = 2.dp, top = 8.dp, bottom = 4.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.padding(end = 8.dp)
                ) {
                    Text(
                        text = manga.title,
                        style = if (isCompact) MaterialTheme.typography.bodySmall else MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = kuro.textPrimary,
                        maxLines = if (isCompact) 1 else 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (manga.isFavorite) {
                        Icon(
                            imageVector = Icons.Default.Favorite,
                            contentDescription = "Favorito",
                            tint = kuro.warning,
                            modifier = Modifier.size(12.dp)
                        )
                    }
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = buildString {
                            val sub = manga.volumeLabel?.takeIf { it.isNotBlank() }
                                ?: manga.author.ifBlank { if (isInternal) "Offline" else "Ref." }
                            append(sub)
                            append(" · ")
                            append(if (isFinished) "100%" else "$progress%")
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isFinished) kuro.success else kuro.textMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    if (!selectionMode) {
                        Box {
                            IconButton(
                                onClick = { showMenu = true },
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("menu_button_${manga.id}")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.MoreVert,
                                    contentDescription = "Opciones de ${manga.title}",
                                    tint = kuro.textMuted,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            MangaCardDropdown(
                                expanded = showMenu,
                                onDismiss = { showMenu = false },
                                manga = manga,
                                onToggleFavorite = onToggleFavorite,
                                onToggleRead = onToggleRead,
                                onAddToCollection = onAddToCollection,
                                onEdit = onEdit,
                                onTranslate = onTranslate,
                                onEnhance = onEnhance,
                                onMoveToVault = onMoveToVault,
                                onDelete = onDelete
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BadgePill(
    text: String,
    bg: Color,
    fg: Color,
    modifier: Modifier = Modifier
) {
    val compact = text.length > 6
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(bg)
            .padding(horizontal = if (compact) 4.dp else 6.dp, vertical = 2.5.dp)
    ) {
        Text(
            text = text,
            fontFamily = KuroMonoFont,
            fontSize = if (compact) 8.sp else 9.sp,
            fontWeight = FontWeight.Bold,
            color = fg,
            maxLines = 1,
            softWrap = false
        )
    }
}

@Composable
private fun MangaCardDropdown(
    expanded: Boolean,
    onDismiss: () -> Unit,
    manga: MangaItem,
    onToggleFavorite: (MangaItem) -> Unit,
    onToggleRead: (MangaItem) -> Unit,
    onAddToCollection: (MangaItem) -> Unit,
    onEdit: (MangaItem) -> Unit,
    onTranslate: ((MangaItem) -> Unit)? = null,
    onEnhance: ((MangaItem) -> Unit)? = null,
    onMoveToVault: ((MangaItem) -> Unit)? = null,
    onDelete: (MangaItem) -> Unit
) {
    val kuro = LocalKuroColors.current
    val supportsTranslate = manga.format.isTextOrPdfBook && onTranslate != null
    val supportsEnhance = manga.format.isMangaFormat && onEnhance != null
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismiss,
        containerColor = kuro.bgCard
    ) {
        if (supportsEnhance) {
            DropdownMenuItem(
                text = { Text("Mejorar calidad (HD)", color = kuro.accent, fontWeight = FontWeight.SemiBold) },
                leadingIcon = { Icon(Icons.Default.AutoAwesome, null, tint = kuro.accent) },
                onClick = { onEnhance?.invoke(manga); onDismiss() },
                modifier = Modifier.testTag("menu_enhance_${manga.id}")
            )
        }
        if (supportsTranslate) {
            DropdownMenuItem(
                text = { Text("Traducir ${manga.format.ext.uppercase()}", color = kuro.accent, fontWeight = FontWeight.SemiBold) },
                leadingIcon = { Icon(Icons.Default.Translate, null, tint = kuro.accent) },
                onClick = { onTranslate?.invoke(manga); onDismiss() },
                modifier = Modifier.testTag("menu_translate_${manga.id}")
            )
        }
        DropdownMenuItem(
            text = { Text(if (manga.isFavorite) "Quitar de favoritos" else "Añadir a favoritos", color = kuro.textPrimary) },
            leadingIcon = {
                Icon(
                    imageVector = if (manga.isFavorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                    contentDescription = null,
                    tint = if (manga.isFavorite) kuro.warning else kuro.textMuted
                )
            },
            onClick = { onToggleFavorite(manga); onDismiss() }
        )
        DropdownMenuItem(
            text = { Text(if (manga.isFinished) "Marcar como no leído" else "Marcar como completado", color = kuro.textPrimary) },
            leadingIcon = { Icon(Icons.Default.CheckCircle, null, tint = kuro.textMuted) },
            onClick = { onToggleRead(manga); onDismiss() }
        )
        DropdownMenuItem(
            text = { Text("Añadir a colección", color = kuro.textPrimary) },
            leadingIcon = { Icon(Icons.Default.CreateNewFolder, null, tint = kuro.textMuted) },
            onClick = { onAddToCollection(manga); onDismiss() }
        )
        if (onMoveToVault != null) {
            DropdownMenuItem(
                text = { Text("Mover a Baúl Privado", color = kuro.accent, fontWeight = FontWeight.SemiBold) },
                leadingIcon = { Icon(Icons.Default.Lock, null, tint = kuro.accent) },
                onClick = { onMoveToVault(manga); onDismiss() },
                modifier = Modifier.testTag("menu_move_vault_${manga.id}")
            )
        }
        DropdownMenuItem(
            text = { Text("Editar metadatos / tomo", color = kuro.textPrimary) },
            leadingIcon = { Icon(Icons.Default.Edit, null, tint = kuro.textMuted) },
            onClick = { onEdit(manga); onDismiss() }
        )
        DropdownMenuItem(
            text = { Text("Eliminar de biblioteca", color = kuro.danger) },
            leadingIcon = { Icon(Icons.Default.Delete, null, tint = kuro.danger) },
            onClick = { onDelete(manga); onDismiss() }
        )
    }
}
