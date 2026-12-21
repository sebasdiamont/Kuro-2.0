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
import androidx.compose.material.icons.filled.SaveAlt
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
import com.example.ui.theme.LocalKuroStrings
import com.example.ui.theme.t
import java.io.File

@Composable
fun MangaCoverImage(
    coverPath: String,
    title: String,
    modifier: Modifier = Modifier
) {
    val kuro = LocalKuroColors.current
    val s = LocalKuroStrings.current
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
            contentDescription = s.t("Portada de $title", "Cover of $title"),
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
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Bold,
                    color = kuro.accent.copy(alpha = 0.5f)
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = s.t("Sin portada", "No cover"),
                    style = MaterialTheme.typography.labelSmall,
                    fontSize = 10.sp,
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
    onSaveToDevice: ((MangaItem) -> Unit)? = null,
    selectionMode: Boolean = false,
    isSelected: Boolean = false,
    onLongSelect: ((MangaItem) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val kuro = LocalKuroColors.current
    val s = LocalKuroStrings.current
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
    val unitLabel = if (manga.format.isBookFormat) s.t("Cap.", "Ch.") else s.t("Pág.", "Pg.")
    val borderColor = if (isSelected) kuro.accent else kuro.border
    val borderWidth = if (isSelected) 1.75.dp else 1.dp

    if (viewMode == ViewMode.LIST) {
        Surface(
            color = if (isSelected) kuro.accentSubtle.copy(alpha = 0.42f) else kuro.bgCard,
            shape = RoundedCornerShape(16.dp),
            modifier = modifier
                .fillMaxWidth()
                .border(borderWidth, borderColor, RoundedCornerShape(16.dp))
                .clip(RoundedCornerShape(16.dp))
                .combinedClickable(
                    onClick = { onOpen(manga) },
                    onLongClick = { onLongSelect?.invoke(manga) }
                )
                .testTag("manga_card_${manga.id}")
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .width(62.dp)
                        .height(88.dp)
                        .clip(RoundedCornerShape(11.dp))
                        .background(kuro.bgBase)
                ) {
                    MangaCoverImage(manga.coverPath, manga.title, Modifier.fillMaxSize())
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(4.dp)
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
                                .height(3.dp)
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

                Spacer(modifier = Modifier.width(12.dp))

                Column(
                    verticalArrangement = Arrangement.spacedBy(4.dp),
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
                                contentDescription = s.t("Favorito", "Favorite"),
                                tint = kuro.warning,
                                modifier = Modifier.size(14.dp)
                            )
                        }
                    }

                    Text(
                        text = buildString {
                            if (manga.author.isNotBlank()) {
                                append(manga.author)
                                append(" · ")
                            }
                            append(if (isBook) "$unitLabel ${manga.currentPage}/${manga.pageCount.coerceAtLeast(1)}" else s.t("${manga.pageCount} págs.", "${manga.pageCount} pp."))
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = kuro.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        BadgePill(
                            text = if (isFinished) s.t("Leído", "Done") else if (progress > 0) "$progress%" else s.t("Nuevo", "New"),
                            bg = if (isFinished) kuro.success.copy(alpha = 0.16f) else kuro.bgElevated,
                            fg = if (isFinished) kuro.success else if (progress > 0) typeAccent else kuro.textSecondary
                        )
                        BadgePill(
                            text = if (isInternal) s.t("Interno", "Internal") else s.t("Ref.", "Ref."),
                            bg = kuro.bgElevated,
                            fg = kuro.textMuted
                        )
                        if (!manga.isAvailable) {
                            BadgePill(text = s.t("Falta", "Missing"), bg = kuro.danger.copy(alpha = 0.18f), fg = kuro.danger)
                        } else if (isOfflineIncomplete) {
                            BadgePill(text = s.t("Inc.", "Inc."), bg = kuro.warning.copy(alpha = 0.18f), fg = kuro.warning)
                        }
                    }
                }

                if (selectionMode) {
                    Icon(
                        imageVector = if (isSelected) Icons.Default.CheckCircle else Icons.Default.RadioButtonUnchecked,
                        contentDescription = if (isSelected) s.t("Seleccionado", "Selected") else s.t("No seleccionado", "Not selected"),
                        tint = if (isSelected) kuro.accent else kuro.textMuted,
                        modifier = Modifier
                            .padding(end = 6.dp)
                            .size(24.dp)
                    )
                } else {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = { onRead(manga) },
                            modifier = Modifier
                                .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                                .testTag("read_button_${manga.id}")
                        ) {
                            Icon(
                                imageVector = Icons.Default.PlayArrow,
                                contentDescription = s.t("Leer ${manga.title}", "Read ${manga.title}"),
                                tint = typeAccent
                            )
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
                                    contentDescription = s.t("Más opciones", "More options"),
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
                                onSaveToDevice = onSaveToDevice,
                                onDelete = onDelete
                            )
                        }
                    }
                }
            }
        }
    } else {
        val compact = viewMode == ViewMode.GRID_COMPACT
        val cornerRadius = if (compact) 14.dp else 16.dp
        Surface(
            color = if (isSelected) kuro.accentSubtle.copy(alpha = 0.36f) else kuro.bgCard,
            shape = RoundedCornerShape(cornerRadius),
            modifier = modifier
                .fillMaxWidth()
                .border(borderWidth, borderColor, RoundedCornerShape(cornerRadius))
                .clip(RoundedCornerShape(cornerRadius))
                .combinedClickable(
                    onClick = { onOpen(manga) },
                    onLongClick = { onLongSelect?.invoke(manga) }
                )
                .testTag("manga_card_${manga.id}")
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(0.70f)
                        .background(kuro.bgBase)
                ) {
                    MangaCoverImage(manga.coverPath, manga.title, Modifier.fillMaxSize())

                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    colors = listOf(
                                        Color.Black.copy(alpha = 0.28f),
                                        Color.Transparent,
                                        Color.Transparent,
                                        Color.Black.copy(alpha = 0.72f)
                                    )
                                )
                            )
                    )

                    // Top bar badges (format & status)
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(if (compact) 6.dp else 8.dp)
                    ) {
                        val topFormatLabel = if (isBook && langCode.isNotBlank() && !compact) {
                            "${manga.format.ext.uppercase()}·$langCode"
                        } else {
                            manga.format.ext.uppercase()
                        }
                        BadgePill(
                            text = topFormatLabel,
                            bg = if (isBook) kuro.infoAccent.copy(alpha = 0.92f) else Color.Black.copy(alpha = 0.78f),
                            fg = Color.White
                        )
                        if (isFinished && !compact) {
                            BadgePill(text = "OK", bg = kuro.success.copy(alpha = 0.92f), fg = Color.White)
                        }
                    }

                    // Top-right favorite / error / selection
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(if (compact) 6.dp else 8.dp)
                    ) {
                        when {
                            selectionMode -> {
                                Icon(
                                    imageVector = if (isSelected) Icons.Default.CheckCircle else Icons.Default.RadioButtonUnchecked,
                                    contentDescription = if (isSelected) s.t("Seleccionado", "Selected") else s.t("No seleccionado", "Not selected"),
                                    tint = if (isSelected) kuro.accent else Color.White,
                                    modifier = Modifier
                                        .size(22.dp)
                                        .clip(CircleShape)
                                        .background(Color.Black.copy(alpha = 0.65f))
                                )
                            }
                            !manga.isAvailable -> {
                                BadgePill(text = s.t("Falta", "Missing"), bg = kuro.danger, fg = Color.White)
                            }
                            isOfflineIncomplete -> {
                                BadgePill(text = s.t("Inc.", "Inc."), bg = kuro.warning, fg = Color.White)
                            }
                            manga.isFavorite -> {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .size(24.dp)
                                        .clip(CircleShape)
                                        .background(Color.Black.copy(alpha = 0.65f))
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Favorite,
                                        contentDescription = s.t("Favorito", "Favorite"),
                                        tint = kuro.warning,
                                        modifier = Modifier.size(13.dp)
                                    )
                                }
                            }
                        }
                    }

                    if (!manga.isAvailable && !compact) {
                        Icon(
                            imageVector = Icons.Default.ErrorOutline,
                            contentDescription = s.t("Archivo no disponible", "File unavailable"),
                            tint = kuro.danger,
                            modifier = Modifier
                                .align(Alignment.Center)
                                .size(34.dp)
                        )
                    }

                    // Bottom bar: quick read + progress
                    if (!selectionMode) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier
                                .align(Alignment.BottomStart)
                                .fillMaxWidth()
                                .padding(horizontal = if (compact) 6.dp else 8.dp, vertical = if (compact) 6.dp else 8.dp)
                        ) {
                            if (progress > 0) {
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(Color.Black.copy(alpha = 0.72f))
                                        .padding(horizontal = 6.dp, vertical = 2.dp)
                                ) {
                                    Text(
                                        text = "$progress%",
                                        fontFamily = KuroMonoFont,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (isFinished) kuro.success else Color.White,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                            } else {
                                Spacer(Modifier.width(1.dp))
                            }
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(if (compact) 28.dp else 32.dp)
                                    .clip(CircleShape)
                                    .background(typeAccent)
                                    .clickable { onRead(manga) }
                                    .testTag("read_button_${manga.id}")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.PlayArrow,
                                    contentDescription = s.t("Leer", "Read"),
                                    tint = Color.White,
                                    modifier = Modifier.size(if (compact) 15.dp else 18.dp)
                                )
                            }
                        }
                    }

                    if (progress > 0) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomStart)
                                .fillMaxWidth()
                                .height(3.dp)
                                .background(Color.Black.copy(alpha = 0.55f))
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

                // Footer metadata
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(
                            start = if (compact) 8.dp else 10.dp,
                            end = 2.dp,
                            top = if (compact) 7.dp else 8.dp,
                            bottom = if (compact) 7.dp else 8.dp
                        )
                ) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(
                            text = manga.title,
                            style = if (compact) MaterialTheme.typography.labelLarge else MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = kuro.textPrimary,
                            maxLines = if (compact) 1 else 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = buildString {
                                if (!compact && manga.author.isNotBlank()) {
                                    append(manga.author)
                                    append(" · ")
                                }
                                append(
                                    if (manga.format.isBookFormat) {
                                        s.t("${manga.currentPage}/${manga.pageCount.coerceAtLeast(1)} caps", "${manga.currentPage}/${manga.pageCount.coerceAtLeast(1)} ch")
                                    } else {
                                        s.t("${manga.pageCount} págs.", "${manga.pageCount} pp.")
                                    }
                                )
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isFinished) kuro.success else kuro.textMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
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
                                    contentDescription = s.t("Opciones de ${manga.title}", "Options for ${manga.title}"),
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
                                onSaveToDevice = onSaveToDevice,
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
            .clip(RoundedCornerShape(7.dp))
            .background(bg)
            .padding(horizontal = if (compact) 4.dp else 6.dp, vertical = 2.dp)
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
    onSaveToDevice: ((MangaItem) -> Unit)? = null,
    onDelete: (MangaItem) -> Unit
) {
    val kuro = LocalKuroColors.current
    val s = LocalKuroStrings.current
    val supportsTranslate = manga.format.isTextOrPdfBook && onTranslate != null
    val supportsEnhance = manga.format.isMangaFormat && onEnhance != null
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismiss,
        containerColor = kuro.bgCard
    ) {
        if (supportsEnhance) {
            DropdownMenuItem(
                text = { Text(s.t("Mejorar con IA", "Enhance with AI"), color = kuro.accent, fontWeight = FontWeight.SemiBold) },
                leadingIcon = { Icon(Icons.Default.AutoAwesome, null, tint = kuro.accent) },
                onClick = { onEnhance?.invoke(manga); onDismiss() },
                modifier = Modifier.testTag("menu_enhance_${manga.id}")
            )
        }
        if (supportsTranslate) {
            DropdownMenuItem(
                text = { Text(s.t("Traducir ${manga.format.ext.uppercase()}", "Translate ${manga.format.ext.uppercase()}"), color = kuro.accent, fontWeight = FontWeight.SemiBold) },
                leadingIcon = { Icon(Icons.Default.Translate, null, tint = kuro.accent) },
                onClick = { onTranslate?.invoke(manga); onDismiss() },
                modifier = Modifier.testTag("menu_translate_${manga.id}")
            )
        }
        DropdownMenuItem(
            text = { Text(if (manga.isFavorite) s.removeFromFavorites else s.addToFavorites, color = kuro.textPrimary) },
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
            text = { Text(if (manga.isFinished) s.t("Marcar como no leído", "Mark as unread") else s.markCompleted, color = kuro.textPrimary) },
            leadingIcon = { Icon(Icons.Default.CheckCircle, null, tint = kuro.textMuted) },
            onClick = { onToggleRead(manga); onDismiss() }
        )
        DropdownMenuItem(
            text = { Text(s.addToCollection, color = kuro.textPrimary) },
            leadingIcon = { Icon(Icons.Default.CreateNewFolder, null, tint = kuro.textMuted) },
            onClick = { onAddToCollection(manga); onDismiss() }
        )
        if (onMoveToVault != null) {
            DropdownMenuItem(
                text = { Text(s.t("Mover a Baúl Privado", "Move to Private Vault"), color = kuro.accent, fontWeight = FontWeight.SemiBold) },
                leadingIcon = { Icon(Icons.Default.Lock, null, tint = kuro.accent) },
                onClick = { onMoveToVault(manga); onDismiss() },
                modifier = Modifier.testTag("menu_move_vault_${manga.id}")
            )
        }
        if (onSaveToDevice != null && manga.isAvailable) {
            DropdownMenuItem(
                text = { Text(s.t("Guardar en el dispositivo", "Save to device"), color = kuro.textPrimary) },
                leadingIcon = { Icon(Icons.Default.SaveAlt, null, tint = kuro.accent) },
                onClick = { onSaveToDevice(manga); onDismiss() },
                modifier = Modifier.testTag("menu_save_device_${manga.id}")
            )
        }
        DropdownMenuItem(
            text = { Text(s.t("Editar metadatos / tomo", "Edit metadata / volume"), color = kuro.textPrimary) },
            leadingIcon = { Icon(Icons.Default.Edit, null, tint = kuro.textMuted) },
            onClick = { onEdit(manga); onDismiss() }
        )
        DropdownMenuItem(
            text = { Text(s.removeFromLibrary, color = kuro.danger) },
            leadingIcon = { Icon(Icons.Default.Delete, null, tint = kuro.danger) },
            onClick = { onDelete(manga); onDismiss() }
        )
    }
}
