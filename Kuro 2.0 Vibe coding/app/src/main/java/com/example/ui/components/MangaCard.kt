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
                Brush.linearGradient(listOf(kuro.bgElevated, kuro.bgSurface))
            )
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = "讀",
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                    color = kuro.accent.copy(alpha = 0.55f)
                )
                Spacer(modifier = Modifier.height(3.dp))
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
    val liquidGlassActive = LocalLiquidGlassActive.current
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
    val formatTag = if (isBook && langCode.isNotBlank()) {
        "${manga.format.ext.uppercase()} · $langCode"
    } else {
        manga.format.ext.uppercase()
    }

    if (viewMode == ViewMode.LIST) {
        val listShape = RoundedCornerShape(if (liquidGlassActive) 20.dp else 18.dp)
        Surface(
            color = if (liquidGlassActive) Color.Transparent else if (isSelected) kuro.accentSubtle.copy(alpha = 0.35f) else kuro.bgSurface,
            shape = listShape,
            modifier = modifier
                .fillMaxWidth()
                .padding(vertical = 3.dp)
                .vibePressScale()
                .then(
                    if (liquidGlassActive) {
                        Modifier.liquidGlassSurface(
                            active = true,
                            shape = listShape,
                            tintColor = if (isSelected) kuro.accentSubtle else kuro.bgSurface,
                            borderHighlight = Color.White,
                            borderLowlight = if (isSelected) kuro.accent else kuro.border,
                            cornerRadius = 20.dp,
                            accentGlow = if (isSelected) kuro.accent else typeAccent,
                            isDark = kuro.isDark,
                            elevated = isSelected
                        )
                    } else {
                        Modifier
                            .border(
                                width = if (isSelected) 1.25.dp else 0.75.dp,
                                color = if (isSelected) kuro.accent else kuro.glassHighlight.copy(alpha = if (kuro.isDark) 0.55f else 0.75f),
                                shape = listShape
                            )
                            .clip(listShape)
                    }
                )
                .combinedClickable(
                    onClick = { onOpen(manga) },
                    onLongClick = { onLongSelect?.invoke(manga) }
                )
                .testTag("manga_card_${manga.id}")
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(horizontal = 11.dp, vertical = 10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .width(58.dp)
                        .height(84.dp)
                        .clip(RoundedCornerShape(13.dp))
                        .border(0.75.dp, kuro.border.copy(alpha = 0.7f), RoundedCornerShape(13.dp))
                        .background(kuro.bgElevated)
                ) {
                    MangaCoverImage(manga.coverPath, manga.title, Modifier.fillMaxSize())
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

                Spacer(modifier = Modifier.width(13.dp))

                Column(
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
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
                                modifier = Modifier.size(13.dp)
                            )
                        }
                    }

                    Text(
                        text = buildString {
                            if (manga.author.isNotBlank()) {
                                append(manga.author)
                                append(" · ")
                            }
                            append(
                                if (isBook) "$unitLabel ${manga.currentPage}/${manga.pageCount.coerceAtLeast(1)}"
                                else s.t("${manga.pageCount} págs.", "${manga.pageCount} pp.")
                            )
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = kuro.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )

                    val progressText = when {
                        isFinished -> s.t("Leído", "Done")
                        progress > 0 -> "$progress%"
                        else -> s.t("Nuevo", "New")
                    }
                    val storageText = if (isInternal) s.t("Interno", "Internal") else s.t("Ref.", "Ref.")
                    val statusColor = when {
                        !manga.isAvailable -> kuro.danger
                        isOfflineIncomplete -> kuro.warning
                        isFinished -> kuro.success
                        progress > 0 -> typeAccent
                        else -> kuro.textMuted
                    }
                    val metaSummary = buildString {
                        append(formatTag)
                        append(" · ")
                        append(progressText)
                        append(" · ")
                        append(storageText)
                        if (!manga.isAvailable) {
                            append(" · ")
                            append(s.t("Archivo faltante", "Missing file"))
                        } else if (isOfflineIncomplete) {
                            append(" · ")
                            append(s.t("Incompleto", "Incomplete"))
                        }
                    }
                    Text(
                        text = metaSummary,
                        fontFamily = KuroMonoFont,
                        style = MaterialTheme.typography.labelSmall,
                        color = statusColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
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
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(38.dp)
                                .then(
                                    if (liquidGlassActive) {
                                        Modifier.liquidGlassSurface(
                                            active = true,
                                            shape = CircleShape,
                                            tintColor = typeAccent.copy(alpha = 0.34f),
                                            borderHighlight = Color.White,
                                            borderLowlight = typeAccent.copy(alpha = 0.65f),
                                            cornerRadius = 19.dp,
                                            accentGlow = typeAccent,
                                            isDark = kuro.isDark,
                                            elevated = true
                                        )
                                    } else {
                                        Modifier
                                            .clip(RoundedCornerShape(13.dp))
                                            .background(typeAccent.copy(alpha = 0.14f))
                                    }
                                )
                                .clickable { onRead(manga) }
                                .testTag("read_button_${manga.id}")
                        ) {
                            Icon(
                                imageVector = Icons.Default.PlayArrow,
                                contentDescription = s.t("Leer ${manga.title}", "Read ${manga.title}"),
                                tint = typeAccent,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Box {
                            IconButton(
                                onClick = { showMenu = true },
                                modifier = Modifier
                                    .sizeIn(minWidth = 42.dp, minHeight = 42.dp)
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
        val cornerRadius = if (liquidGlassActive) (if (compact) 16.dp else 20.dp) else (if (compact) 14.dp else 17.dp)
        val gridShape = RoundedCornerShape(cornerRadius)
        Surface(
            color = if (liquidGlassActive) Color.Transparent else if (isSelected) kuro.accentSubtle.copy(alpha = 0.3f) else kuro.bgSurface,
            shape = gridShape,
            modifier = modifier
                .fillMaxWidth()
                .vibePressScale()
                .then(
                    if (liquidGlassActive) {
                        Modifier.liquidGlassSurface(
                            active = true,
                            shape = gridShape,
                            tintColor = if (isSelected) kuro.accentSubtle else kuro.bgSurface,
                            borderHighlight = Color.White,
                            borderLowlight = if (isSelected) kuro.accent else kuro.border,
                            cornerRadius = cornerRadius,
                            accentGlow = if (isSelected) kuro.accent else typeAccent,
                            isDark = kuro.isDark,
                            elevated = isSelected
                        )
                    } else {
                        Modifier
                            .border(
                                width = if (isSelected) 1.5.dp else 0.75.dp,
                                color = if (isSelected) kuro.accent else kuro.glassHighlight.copy(alpha = if (kuro.isDark) 0.55f else 0.75f),
                                shape = gridShape
                            )
                            .clip(gridShape)
                    }
                )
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
                        .aspectRatio(0.69f)
                        .background(kuro.bgBase)
                ) {
                    MangaCoverImage(manga.coverPath, manga.title, Modifier.fillMaxSize())

                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    colors = listOf(
                                        Color.Black.copy(alpha = 0.25f),
                                        Color.Transparent,
                                        typeAccent.copy(alpha = 0.14f),
                                        kuro.bgBase.copy(alpha = 0.88f)
                                    )
                                )
                            )
                    )

                    Box(
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(if (compact) 6.dp else 8.dp)
                            .then(
                                if (liquidGlassActive) {
                                    Modifier.liquidGlassSurface(
                                        active = true,
                                        shape = RoundedCornerShape(999.dp),
                                        tintColor = if (isBook) kuro.infoAccent.copy(alpha = 0.72f) else Color.Black.copy(alpha = 0.56f),
                                        borderHighlight = Color.White,
                                        borderLowlight = Color.White.copy(alpha = 0.32f),
                                        cornerRadius = 999.dp,
                                        accentGlow = if (isBook) kuro.infoAccent else kuro.accent,
                                        isDark = true,
                                        elevated = true
                                    )
                                } else {
                                    Modifier
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(
                                            if (isBook) kuro.infoAccent.copy(alpha = 0.92f)
                                            else Color.Black.copy(alpha = 0.72f)
                                        )
                                        .border(0.5.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(10.dp))
                                }
                            )
                            .padding(horizontal = if (liquidGlassActive) 8.dp else 7.dp, vertical = 3.dp)
                    ) {
                        Text(
                            text = if (compact) manga.format.ext.uppercase() else formatTag,
                            fontFamily = KuroMonoFont,
                            fontSize = if (compact) 8.5.sp else 9.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            maxLines = 1,
                            softWrap = false
                        )
                    }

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
                                        .background(Color.Black.copy(alpha = 0.6f))
                                )
                            }
                            !manga.isAvailable -> {
                                Icon(
                                    imageVector = Icons.Default.ErrorOutline,
                                    contentDescription = s.t("Archivo faltante", "Missing file"),
                                    tint = kuro.danger,
                                    modifier = Modifier
                                        .size(22.dp)
                                        .clip(CircleShape)
                                        .background(Color.Black.copy(alpha = 0.75f))
                                        .padding(2.dp)
                                )
                            }
                            manga.isFavorite -> {
                                Icon(
                                    imageVector = Icons.Default.Favorite,
                                    contentDescription = s.t("Favorito", "Favorite"),
                                    tint = kuro.warning,
                                    modifier = Modifier
                                        .size(20.dp)
                                        .clip(CircleShape)
                                        .background(Color.Black.copy(alpha = 0.6f))
                                        .padding(3.dp)
                                )
                            }
                        }
                    }

                    if (!selectionMode) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier
                                .align(Alignment.BottomStart)
                                .fillMaxWidth()
                                .padding(horizontal = if (compact) 7.dp else 9.dp, vertical = if (compact) 7.dp else 9.dp)
                        ) {
                            Text(
                                text = when {
                                    isFinished -> s.t("Leído", "Done")
                                    progress > 0 -> "$progress%"
                                    isOfflineIncomplete -> s.t("Inc.", "Inc.")
                                    else -> ""
                                },
                                fontFamily = KuroMonoFont,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (isFinished) kuro.success else Color.White.copy(alpha = 0.94f),
                                maxLines = 1,
                                softWrap = false
                            )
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
                                .background(Color.Black.copy(alpha = 0.5f))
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

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(
                            start = if (compact) 9.dp else 11.dp,
                            end = 2.dp,
                            top = if (compact) 7.dp else 9.dp,
                            bottom = if (compact) 7.dp else 9.dp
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
                            fontFamily = KuroMonoFont,
                            style = MaterialTheme.typography.labelSmall,
                            fontSize = 10.sp,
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
                                    .size(40.dp)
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
        containerColor = kuro.bgSurface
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
