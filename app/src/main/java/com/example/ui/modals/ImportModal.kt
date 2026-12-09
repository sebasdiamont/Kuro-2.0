package com.example.ui.modals

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.FolderCopy
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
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
import com.example.data.model.ImportItemStatus
import com.example.data.model.ImportQueueItem
import com.example.data.model.StorageType
import com.example.ui.theme.KuroMonoFont
import com.example.ui.theme.LocalKuroColors

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ImportModal(
    defaultStrategy: String,
    isImporting: Boolean,
    queue: List<ImportQueueItem>,
    targetSeriesTitle: String?,
    onPickFiles: (StorageType) -> Unit,
    onPickFolder: (StorageType) -> Unit,
    onDismiss: () -> Unit
) {
    val kuro = LocalKuroColors.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var strategy by remember(defaultStrategy) {
        mutableStateOf(if (defaultStrategy == "reference") StorageType.REFERENCE else StorageType.INTERNAL)
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = kuro.bgCard,
        dragHandle = null
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column {
                    Text("Importar a Kuro Library", style = MaterialTheme.typography.titleLarge, color = kuro.textPrimary)
                    Text(
                        text = if (targetSeriesTitle != null) "Se vinculará a la serie: $targetSeriesTitle" else "CBZ, ZIP, PDF, EPUB, Imágenes o Carpetas",
                        style = MaterialTheme.typography.bodySmall,
                        color = kuro.textSecondary
                    )
                }
                IconButton(onClick = onDismiss, modifier = Modifier.testTag("import_close_button")) {
                    Icon(Icons.Default.Close, "Cerrar", tint = kuro.textMuted)
                }
            }

            Spacer(modifier = Modifier.height(14.dp))
            Text("Estrategia de almacenamiento", style = MaterialTheme.typography.labelLarge, color = kuro.textPrimary)
            Spacer(modifier = Modifier.height(8.dp))

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                StrategyOptionCard(
                    title = "Copia Interna",
                    subtitle = "Duplica el archivo en Kuro. Nunca se pierde si mueves el original.",
                    icon = Icons.Default.FolderCopy,
                    selected = strategy == StorageType.INTERNAL,
                    onClick = { strategy = StorageType.INTERNAL },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("strategy_internal")
                )
                StrategyOptionCard(
                    title = "Referencia",
                    subtitle = "Usa el archivo en su carpeta actual. Ocupa casi 0 MB extra.",
                    icon = Icons.Default.Link,
                    selected = strategy == StorageType.REFERENCE,
                    onClick = { strategy = StorageType.REFERENCE },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("strategy_reference")
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                Button(
                    enabled = !isImporting,
                    onClick = { onPickFiles(strategy) },
                    colors = ButtonDefaults.buttonColors(containerColor = kuro.accent),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(50.dp)
                        .testTag("import_pick_files_button")
                ) {
                    Icon(Icons.Default.UploadFile, null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Elegir Archivos")
                }
                OutlinedButton(
                    enabled = !isImporting,
                    onClick = { onPickFolder(strategy) },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(50.dp)
                        .testTag("import_pick_folder_button")
                ) {
                    Icon(Icons.Default.CreateNewFolder, null, tint = kuro.accent, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Carpeta", color = kuro.textPrimary)
                }
            }

            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = "Nota: Los archivos .CBR (compresión RAR) no son compatibles directamente; conviértelos a .CBZ o .ZIP antes de importarlos.",
                style = MaterialTheme.typography.bodySmall,
                color = kuro.textMuted
            )

            if (queue.isNotEmpty()) {
                Spacer(modifier = Modifier.height(14.dp))
                Text("Cola de importación (${queue.size})", style = MaterialTheme.typography.labelLarge, color = kuro.textPrimary)
                Spacer(modifier = Modifier.height(8.dp))
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(200.dp)
                ) {
                    items(queue, key = { it.id }) { item ->
                        Surface(
                            color = kuro.bgElevated,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(1.dp, kuro.border, RoundedCornerShape(12.dp))
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(10.dp)
                            ) {
                                when (item.status) {
                                    ImportItemStatus.PENDING, ImportItemStatus.PROCESSING ->
                                        CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp, color = kuro.accent)
                                    ImportItemStatus.SUCCESS ->
                                        Icon(Icons.Default.CheckCircle, null, tint = kuro.success, modifier = Modifier.size(20.dp))
                                    ImportItemStatus.ERROR ->
                                        Icon(Icons.Default.Error, null, tint = kuro.danger, modifier = Modifier.size(20.dp))
                                }
                                Spacer(modifier = Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(item.fileName, style = MaterialTheme.typography.labelMedium, color = kuro.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    if (!item.error.isNullOrBlank()) {
                                        Text(item.error, style = MaterialTheme.typography.bodySmall, color = kuro.danger)
                                    } else {
                                        Text(
                                            text = if (item.status == ImportItemStatus.SUCCESS) "Importado (${item.format.ext.uppercase()})" else "Procesando...",
                                            fontFamily = KuroMonoFont,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = kuro.textMuted
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(14.dp))
        }
    }
}

@Composable
private fun StrategyOptionCard(
    title: String,
    subtitle: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val kuro = LocalKuroColors.current
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(if (selected) kuro.accentSubtle else kuro.bgElevated)
            .border(1.5.dp, if (selected) kuro.accent else kuro.border, RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(12.dp)
    ) {
        Icon(icon, null, tint = if (selected) kuro.accent else kuro.textMuted, modifier = Modifier.size(20.dp))
        Spacer(modifier = Modifier.height(6.dp))
        Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = kuro.textPrimary)
        Spacer(modifier = Modifier.height(2.dp))
        Text(subtitle, style = MaterialTheme.typography.bodySmall, color = kuro.textSecondary)
    }
}
