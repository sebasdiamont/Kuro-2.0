package com.example.ui.components

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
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
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Collections
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.MoreVert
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.data.model.MangaItem
import com.example.data.model.StorageType
import com.example.data.model.SupportedFormat
import com.example.data.model.ViewMode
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
    val file = remember(coverPath) { coverPath.takeIf { it.isNotBlank() }?.let { File(it) }?.takeIf { it.exists() } }
    if (file != null) {
        val request = remember(file.absolutePath) {
            ImageRequest.Builder(context)
                .data(file)
                .size(360, 520)
                .crossfade(true)
                .build()
        }
        AsyncImage(
            model = request,
            contentDescription = "Portada de $title",
            contentScale = ContentScale.Crop,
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
                    style = MaterialTheme.typography.bodySmall,
                    color = kuro.textMuted
                )
            }
        }
    }
}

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
    modifier: Modifier = Modifier
) {
    val kuro = LocalKuroColors.current
    var showMenu by remember { mutableStateOf(false) }
    val progress = manga.progressPercent
    val animatedProgress by animateFloatAsState(
        targetValue = progress / 100f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "card_progress"
    )
    val isFinished = manga.isFinished
    val isInternal = manga.storageType == StorageType.INTERNAL
    val isBook = manga.format == SupportedFormat.EPUB
    val typeAccent = if (isBook) kuro.infoAccent else kuro.accent
    val unitLabel = if (isBook) "Cap." else "Pág."

    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed) 0.965f else 1f,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMedium),
        label = "card_press_scale"
    )

    if (viewMode == ViewMode.LIST) {
        Surface(
            color = kuro.bgCard,
            shape = RoundedCornerShape(18.dp),
            tonalElevation = 1.dp,
            modifier = modifier
                .fillMaxWidth()
                .graphicsLayer { scaleX = scale; scaleY = scale }
                .border(1.dp, kuro.border, RoundedCornerShape(18.dp))
                .clip(RoundedCornerShape(18.dp))
                .clickable(interactionSource = interactionSource, indication = null) { onOpen(manga) }
                .testTag("manga_card_${manga.id}")
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .width(58.dp)
                        .height(82.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(kuro.bgBase)
                        .border(0.5.dp, kuro.borderSubtle, RoundedCornerShape(12.dp))
                ) {
                    MangaCoverImage(manga.coverPath, manga.title, Modifier.fillMaxSize())
                    if (progress > 0) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomStart)
                                .fillMaxWidth()
                                .height(4.dp)
                                .background(Color.Black.copy(alpha = 0.65f))
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxHeight()
                                    .fillMaxWidth(animatedProgress)
                                    .background(if (isFinished) kuro.success else kuro.accent)
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.width(12.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = manga.title,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = kuro.textPrimary,
                            maxLines = 1,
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

                    Spacer(modifier = Modifier.height(6.dp))

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(typeAccent.copy(alpha = 0.16f))
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = if (isBook) "LIBRO · EPUB" else manga.format.ext.uppercase(),
                                fontFamily = KuroMonoFont,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = typeAccent
                            )
                        }
                        Text(
                            text = "$unitLabel ${manga.currentPage}/${manga.pageCount}",
                            fontFamily = KuroMonoFont,
                            fontSize = 11.sp,
                            color = kuro.textMuted
                        )
                        Text("·", color = kuro.textMuted, fontSize = 11.sp)
                        Text(
                            text = if (isFinished) "Completado" else "$progress%",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (isFinished) kuro.success else typeAccent
                        )
                        if (!manga.isAvailable) {
                            Icon(
                                imageVector = Icons.Default.ErrorOutline,
                                contentDescription = "Archivo no disponible",
                                tint = kuro.danger,
                                modifier = Modifier.size(14.dp)
                            )
                        } else if (isOfflineIncomplete) {
                            BadgePill(
                                text = "Incompleta",
                                bg = kuro.warning.copy(alpha = 0.2f),
                                fg = kuro.warning
                            )
                        }
                    }
                }

                IconButton(
                    onClick = { onRead(manga) },
                    modifier = Modifier
                        .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                        .testTag("read_button_${manga.id}")
                ) {
                    Icon(
                        imageVector = if (isBook) Icons.AutoMirrored.Filled.MenuBook else Icons.Default.Collections,
                        contentDescription = "Leer ahora",
                        tint = typeAccent
                    )
                }

                Box {
                    IconButton(
                        onClick = { showMenu = true },
                        modifier = Modifier
                            .sizeIn(minWidth = 44.dp, minHeight = 44.dp)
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
                        onDelete = onDelete
                    )
                }
            }
        }
        return
    }

    val isCompact = viewMode == ViewMode.GRID_COMPACT

    Surface(
        color = kuro.bgCard,
        shape = RoundedCornerShape(18.dp),
        tonalElevation = 1.dp,
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .border(1.dp, kuro.border, RoundedCornerShape(18.dp))
            .clip(RoundedCornerShape(18.dp))
            .clickable(interactionSource = interactionSource, indication = null) { onOpen(manga) }
            .testTag("manga_card_${manga.id}")
    ) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(if (isCompact) 3f / 4.1f else 3f / 4.4f)
                    .background(kuro.bgBase)
            ) {
                MangaCoverImage(manga.coverPath, manga.title, Modifier.fillMaxSize())

                // Subtle top & bottom gradient scrims for crisp badge contrast
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .align(Alignment.TopCenter)
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.Black.copy(alpha = 0.55f), Color.Transparent)
                            )
                        )
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(64.dp)
                        .align(Alignment.BottomCenter)
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.Transparent, Color.Black.copy(alpha = 0.72f))
                            )
                        )
                )

                // Top badges
                Row(
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(8.dp)
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        BadgePill(
                            text = if (isBook) "LIBRO" else manga.format.ext.uppercase(),
                            bg = if (isBook) kuro.infoAccent.copy(alpha = 0.88f) else Color.Black.copy(alpha = 0.78f),
                            fg = Color.White
                        )
                        BadgePill(
                            text = if (isInternal) "Copia" else "Original",
                            bg = if (isInternal) kuro.accent.copy(alpha = 0.85f) else Color(0xD9111827),
                            fg = Color.White
                        )
                    }
                    if (!manga.isAvailable) {
                        BadgePill(
                            text = "Falta",
                            bg = Color(0xE6E11D48),
                            fg = Color.White
                        )
                    } else if (isOfflineIncomplete) {
                        BadgePill(
                            text = "Incompleta",
                            bg = Color(0xE6B45309),
                            fg = Color.White
                        )
                    } else if (manga.isFavorite) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(24.dp)
                                .clip(CircleShape)
                                .background(Color.Black.copy(alpha = 0.75f))
                        ) {
                            Icon(
                                imageVector = Icons.Default.Favorite,
                                contentDescription = "Favorito",
                                tint = kuro.warning,
                                modifier = Modifier.size(13.dp)
                            )
                        }
                    }
                }

                if (!manga.volumeLabel.isNullOrBlank()) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(start = 8.dp, bottom = 12.dp)
                    ) {
                        BadgePill(
                            text = manga.volumeLabel,
                            bg = Color.Black.copy(alpha = 0.85f),
                            fg = Color.White
                        )
                    }
                }

                // Quick Read Floating Button bottom-right (48dp touch target)
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(6.dp)
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(
                            if (isBook) Brush.linearGradient(listOf(kuro.infoAccent, kuro.accent))
                            else Brush.linearGradient(listOf(kuro.accent, kuro.accentSecondary))
                        )
                        .border(1.dp, Color.White.copy(alpha = 0.35f), CircleShape)
                        .clickable { onRead(manga) }
                ) {
                    Icon(
                        imageVector = if (isBook) Icons.AutoMirrored.Filled.MenuBook else Icons.Default.Collections,
                        contentDescription = "Leer ${manga.title}",
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(19.dp)
                    )
                }

                // Animated Progress strip
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth()
                        .height(4.dp)
                        .background(Color.Black.copy(alpha = 0.45f))
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .fillMaxWidth(animatedProgress)
                            .background(if (isFinished) kuro.success else typeAccent)
                    )
                }
            }

            Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp)) {
                Text(
                    text = manga.title,
                    style = if (isCompact) MaterialTheme.typography.bodySmall else MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = kuro.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = manga.author.ifBlank { "Autor desconocido" },
                    style = MaterialTheme.typography.bodySmall,
                    color = kuro.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "${manga.currentPage}/${manga.pageCount} ${if (isBook) "cap." else "pág."}",
                        fontFamily = KuroMonoFont,
                        fontSize = 11.sp,
                        color = kuro.textMuted
                    )
                    Box {
                        IconButton(
                            onClick = { showMenu = true },
                            modifier = Modifier
                                .sizeIn(minWidth = 44.dp, minHeight = 44.dp)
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
                            onDelete = onDelete
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun BadgePill(text: String, bg: Color, fg: Color) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(7.dp))
            .background(bg)
            .padding(horizontal = 6.dp, vertical = 2.dp)
    ) {
        Text(
            text = text,
            fontFamily = KuroMonoFont,
            fontSize = 9.sp,
            fontWeight = FontWeight.SemiBold,
            color = fg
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
    onDelete: (MangaItem) -> Unit
) {
    val kuro = LocalKuroColors.current
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismiss,
        containerColor = kuro.bgCard
    ) {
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
