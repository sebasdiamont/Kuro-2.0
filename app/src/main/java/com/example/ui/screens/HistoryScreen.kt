package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.RestartAlt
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.model.MangaItem
import com.example.data.model.ReadingStatus
import com.example.ui.components.KuroEmptyStateCard
import com.example.ui.components.KuroSectionHeader
import com.example.ui.components.KuroStatMetricTile
import com.example.ui.components.LocalLiquidGlassActive
import com.example.ui.components.MangaCoverImage
import com.example.ui.components.LocalFloatingGlassDockBottomPadding
import com.example.ui.theme.KuroMonoFont
import com.example.ui.theme.KuroStrings
import com.example.ui.theme.LocalKuroColors
import com.example.ui.theme.LocalKuroStrings
import com.example.ui.theme.t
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
    onSwitchShelf: (String) -> Unit = {},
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

    Column(
        modifier = modifier
            .fillMaxSize()
            .then(if (LocalLiquidGlassActive.current) Modifier else Modifier.background(kuro.bgBase))
    ) {
        LibrarySectionSwitcherStrip(
            activeSection = "history",
            onSelectSection = onSwitchShelf
        )

        LazyColumn(
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 12.dp + LocalFloatingGlassDockBottomPadding.current),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    KuroSectionHeader(
                        title = s.historyTitle,
                        subtitle = s.t("${historyItems.size} registro(s) con actividad", "${historyItems.size} active record(s)")
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        KuroStatMetricTile(
                            label = s.statsRead,
                            value = "${historyItems.size}",
                            accent = kuro.accent,
                            modifier = Modifier.weight(1f)
                        )
                        KuroStatMetricTile(
                            label = s.statsPages,
                            value = "$totalReadPages",
                            accent = kuro.accentSecondary,
                            modifier = Modifier.weight(1f)
                        )
                        KuroStatMetricTile(
                            label = s.statsCompleted,
                            value = "$completedCount",
                            accent = kuro.success,
                            modifier = Modifier.weight(1f)
                        )
                        KuroStatMetricTile(
                            label = s.statsAvgProgress,
                            value = "$avgProgress%",
                            accent = kuro.warning,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            item {
                KuroSectionHeader(title = s.recentActivity)
            }

            if (historyItems.isEmpty()) {
                item {
                    KuroEmptyStateCard(
                        icon = Icons.Default.History,
                        title = s.noHistoryYet,
                        subtitle = s.t(
                            "Las obras que abras o avances aparecerán ordenadas aquí automáticamente.",
                            "Works you open or read will appear sorted here automatically."
                        )
                    )
                }
            } else {
                items(historyItems, key = { it.id }) { manga ->
                    Surface(
                        color = kuro.bgSurface,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .animateItem()
                            .border(0.75.dp, kuro.border.copy(alpha = 0.72f), RoundedCornerShape(16.dp))
                            .clip(RoundedCornerShape(16.dp))
                            .clickable { onOpenDetails(manga) }
                            .testTag("history_item_${manga.id}")
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp)
                        ) {
                            MangaCoverImage(
                                coverPath = manga.coverPath,
                                title = manga.title,
                                modifier = Modifier
                                    .width(54.dp)
                                    .height(78.dp)
                                    .clip(RoundedCornerShape(11.dp))
                                    .border(0.75.dp, kuro.border.copy(alpha = 0.7f), RoundedCornerShape(11.dp))
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(
                                    text = manga.title,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = kuro.textPrimary,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${formatRelativeDate(manga.lastReadDate, s)} · ${s.t("Pág.", "Page")} ${manga.currentPage}/${manga.pageCount} · ${manga.progressPercent}%",
                                    fontFamily = KuroMonoFont,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = kuro.accent.copy(alpha = 0.9f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Spacer(modifier = Modifier.height(1.dp))
                                LinearProgressIndicator(
                                    progress = { manga.progressPercent / 100f },
                                    color = if (manga.isFinished) kuro.success else kuro.accent,
                                    trackColor = kuro.bgElevated,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(4.dp)
                                        .clip(CircleShape)
                                )
                            }
                            IconButton(onClick = { resetTarget = manga }, modifier = Modifier.size(44.dp)) {
                                Icon(Icons.Default.RestartAlt, s.t("Reiniciar progreso", "Reset progress"), tint = kuro.textMuted)
                            }
                            androidx.compose.foundation.layout.Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(RoundedCornerShape(11.dp))
                                    .background(kuro.accentSubtle)
                                    .clickable { onRead(manga) }
                            ) {
                                Icon(Icons.Default.PlayArrow, s.t("Continuar lectura", "Continue reading"), tint = kuro.accent, modifier = Modifier.size(20.dp))
                            }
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
            title = { Text(s.t("Reiniciar progreso", "Reset progress"), color = kuro.textPrimary) },
            text = {
                Text(
                    s.t("¿Volver a la página 1 en \"${m.title}\"?", "Go back to page 1 in \"${m.title}\"?"),
                    color = kuro.textSecondary
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onResetProgress(m.copy(currentPage = 1, scrollPosition = 0, status = ReadingStatus.PLAN_TO_READ))
                        resetTarget = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = kuro.accent)
                ) { Text(s.t("Reiniciar", "Reset")) }
            },
            dismissButton = {
                TextButton(onClick = { resetTarget = null }) { Text(s.t("Cancelar", "Cancel"), color = kuro.textSecondary) }
            }
        )
    }
}

private fun formatRelativeDate(timestamp: Long, s: KuroStrings): String {
    if (timestamp <= 0L) return s.t("Sin fecha", "No date")
    val diffMs = System.currentTimeMillis() - timestamp
    val days = TimeUnit.MILLISECONDS.toDays(diffMs)
    return when {
        days <= 0L -> s.t("Hoy", "Today")
        days == 1L -> s.t("Ayer", "Yesterday")
        days < 7L -> s.t("Hace $days días", "$days days ago")
        else -> SimpleDateFormat("dd MMM yyyy", if (s.isEnglish) Locale.ENGLISH else Locale("es", "ES")).format(Date(timestamp))
    }
}
