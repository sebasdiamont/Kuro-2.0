package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.TrendingUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.model.MangaItem
import com.example.data.model.ReadingStatus
import com.example.ui.components.MangaCoverImage
import com.example.ui.theme.KuroMonoFont
import com.example.ui.theme.LocalKuroColors
import com.example.ui.theme.LocalKuroStrings
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

@Composable
fun HistoryScreen(
    mangas: List<MangaItem>,
    onRead: (MangaItem) -> Unit,
    onOpenDetails: (MangaItem) -> Unit,
    onResetProgress: (MangaItem) -> Unit,
    modifier: Modifier = Modifier
) {
    val kuro = LocalKuroColors.current
    val s = LocalKuroStrings.current
    var resetTarget by remember { mutableStateOf<MangaItem?>(null) }

    val historyItems = remember(mangas) {
        mangas.filter { it.lastReadDate > 0L || it.currentPage > 1 }
            .sortedByDescending { it.lastReadDate }
    }

    val totalReadPages = remember(mangas) { mangas.sumOf { it.currentPage.coerceAtMost(it.pageCount) } }
    val completedCount = remember(mangas) { mangas.count { it.isFinished } }
    val avgProgress = remember(mangas) {
        if (mangas.isEmpty()) 0 else mangas.sumOf { it.progressPercent } / mangas.size
    }

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = modifier.fillMaxSize()
    ) {
        item {
            Text(s.historyTitle, style = MaterialTheme.typography.titleLarge, color = kuro.textPrimary)
            Spacer(modifier = Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                StatCard(
                    title = s.statsRead,
                    value = "${historyItems.size}",
                    icon = Icons.AutoMirrored.Filled.MenuBook,
                    tint = kuro.accent,
                    modifier = Modifier.weight(1f)
                )
                StatCard(
                    title = s.statsPages,
                    value = "$totalReadPages",
                    icon = Icons.Default.Layers,
                    tint = kuro.accentSecondary,
                    modifier = Modifier.weight(1f)
                )
            }
            Spacer(modifier = Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                StatCard(
                    title = s.statsCompleted,
                    value = "$completedCount",
                    icon = Icons.Default.CheckCircle,
                    tint = kuro.success,
                    modifier = Modifier.weight(1f)
                )
                StatCard(
                    title = s.statsAvgProgress,
                    value = "$avgProgress%",
                    icon = Icons.Default.TrendingUp,
                    tint = kuro.warning,
                    modifier = Modifier.weight(1f)
                )
            }
            Spacer(modifier = Modifier.height(16.dp))
            Text(s.recentActivity, style = MaterialTheme.typography.titleMedium, color = kuro.textPrimary)
        }

        if (historyItems.isEmpty()) {
            item {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 36.dp)
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(Icons.Default.History, null, tint = kuro.textMuted, modifier = Modifier.size(44.dp))
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(s.noHistoryYet, style = MaterialTheme.typography.bodyMedium, color = kuro.textMuted)
                    }
                }
            }
        } else {
            items(historyItems, key = { it.id }) { manga ->
                Surface(
                    color = kuro.bgCard,
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .animateItem()
                        .border(1.dp, kuro.border, RoundedCornerShape(18.dp))
                        .clip(RoundedCornerShape(18.dp))
                        .clickable { onOpenDetails(manga) }
                        .testTag("history_item_${manga.id}")
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(12.dp)
                    ) {
                        MangaCoverImage(
                            coverPath = manga.coverPath,
                            title = manga.title,
                            modifier = Modifier
                                .width(54.dp)
                                .height(76.dp)
                                .clip(RoundedCornerShape(10.dp))
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = formatRelativeDate(manga.lastReadDate),
                                fontFamily = KuroMonoFont,
                                style = MaterialTheme.typography.labelSmall,
                                color = kuro.accent
                            )
                            Text(
                                text = manga.title,
                                style = MaterialTheme.typography.titleSmall,
                                color = kuro.textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "Pág. ${manga.currentPage}/${manga.pageCount} · ${manga.progressPercent}%",
                                fontFamily = KuroMonoFont,
                                style = MaterialTheme.typography.bodySmall,
                                color = kuro.textMuted
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            LinearProgressIndicator(
                                progress = { manga.progressPercent / 100f },
                                color = if (manga.isFinished) kuro.success else kuro.accent,
                                trackColor = kuro.bgElevated,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(4.dp)
                                    .clip(RoundedCornerShape(99.dp))
                            )
                        }
                        IconButton(onClick = { resetTarget = manga }) {
                            Icon(Icons.Default.RestartAlt, "Reiniciar progreso", tint = kuro.textMuted)
                        }
                        IconButton(onClick = { onRead(manga) }) {
                            Icon(Icons.Default.PlayArrow, "Continuar lectura", tint = kuro.accent)
                        }
                    }
                }
            }
        }
    }

    resetTarget?.let { m ->
        AlertDialog(
            onDismissRequest = { resetTarget = null },
            containerColor = kuro.bgCard,
            title = { Text("Reiniciar progreso", color = kuro.textPrimary) },
            text = { Text("¿Volver a la página 1 en \"${m.title}\"?", color = kuro.textSecondary) },
            confirmButton = {
                Button(
                    onClick = {
                        onResetProgress(m.copy(currentPage = 1, scrollPosition = 0, status = ReadingStatus.PLAN_TO_READ))
                        resetTarget = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = kuro.accent)
                ) { Text("Reiniciar") }
            },
            dismissButton = {
                TextButton(onClick = { resetTarget = null }) { Text("Cancelar", color = kuro.textSecondary) }
            }
        )
    }
}

@Composable
private fun StatCard(
    title: String,
    value: String,
    icon: ImageVector,
    tint: Color,
    modifier: Modifier = Modifier
) {
    val kuro = LocalKuroColors.current
    Surface(
        color = kuro.bgCard,
        shape = RoundedCornerShape(16.dp),
        modifier = modifier.border(1.dp, kuro.border, RoundedCornerShape(16.dp))
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(14.dp)
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(38.dp)
                    .clip(RoundedCornerShape(11.dp))
                    .background(tint.copy(alpha = 0.16f))
            ) {
                Icon(icon, null, tint = tint, modifier = Modifier.size(20.dp))
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column {
                Text(value, fontFamily = KuroMonoFont, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = kuro.textPrimary)
                Text(title, style = MaterialTheme.typography.bodySmall, color = kuro.textMuted)
            }
        }
    }
}

private fun formatRelativeDate(timestamp: Long): String {
    if (timestamp <= 0L) return "Sin fecha"
    val diffMs = System.currentTimeMillis() - timestamp
    val days = TimeUnit.MILLISECONDS.toDays(diffMs)
    return when {
        days <= 0L -> "Hoy"
        days == 1L -> "Ayer"
        days < 7L -> "Hace $days días"
        else -> SimpleDateFormat("dd MMM yyyy", Locale("es", "ES")).format(Date(timestamp))
    }
}
