package com.example.ui.modals

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.FormatListBulleted
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Save
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextButton
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.material.icons.filled.Compress
import com.example.data.model.MangaItem
import com.example.data.model.PrivateVaultFolder
import com.example.data.model.Series
import com.example.data.model.StorageType
import com.example.data.model.SupportedFormat
import com.example.data.repository.OfflineCompletenessRecord
import com.example.data.web.MangaCompressionPreset
import com.example.data.web.MangaStorageOptimizer
import com.example.ui.components.MangaCoverImage
import com.example.ui.theme.KuroMonoFont
import com.example.ui.theme.LocalKuroColors
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun MangaDetailsModal(
    manga: MangaItem,
    series: Series?,
    onDismiss: () -> Unit,
    onRead: () -> Unit,
    onToggleFavorite: () -> Unit,
    onToggleRead: () -> Unit,
    onEdit: () -> Unit,
    onEditBookText: (() -> Unit)? = null,
    onManageCollections: () -> Unit,
    onManageChapters: () -> Unit,
    onChangeCover: () -> Unit,
    onConvertToInternal: () -> Unit,
    onRelinkFile: () -> Unit,
    onDelete: () -> Unit,
    offlineRecord: OfflineCompletenessRecord? = null,
    onRetryMissingItems: (() -> Unit)? = null,
    onTranslate: (() -> Unit)? = null,
    onEnhanceQuality: (() -> Unit)? = null,
    vaultConfigured: Boolean = false,
    vaultUnlocked: Boolean = false,
    vaultFolders: List<PrivateVaultFolder> = emptyList(),
    onMoveToVault: ((String?) -> Unit)? = null,
    onUnlockVault: (suspend (CharArray) -> Boolean)? = null,
    onGoToPrivateVault: (() -> Unit)? = null,
    isOptimizingStorage: Boolean = false,
    storageOptimizeProgress: Pair<Int, Int>? = null,
    storageOptimizeDetail: String = "",
    onOptimizeStorage: ((MangaCompressionPreset) -> Unit)? = null
) {
    val kuro = LocalKuroColors.current
    val scope = rememberCoroutineScope()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val fileSizeText = if (manga.fileSize > 0) MangaStorageOptimizer.formatBytesReadable(manga.fileSize) else "Demo"
    var showVaultDialog by remember { mutableStateOf(false) }
    var inlineVaultPass by remember { mutableStateOf("") }
    var inlineShowPass by remember { mutableStateOf(false) }
    var inlineVaultError by remember { mutableStateOf(false) }
    var showOptimizeDialog by remember { mutableStateOf(false) }
    var selectedOptimizePreset by remember { mutableStateOf(MangaCompressionPreset.HIGH_FIDELITY) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = kuro.bgCard,
        dragHandle = null
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(18.dp)
        ) {
            // Top bar
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "${manga.format.ext.uppercase()} · $fileSizeText",
                    fontFamily = KuroMonoFont,
                    style = MaterialTheme.typography.labelSmall,
                    color = kuro.accent
                )
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .defaultMinSize(48.dp, 48.dp)
                        .testTag("details_close_button")
                ) {
                    Icon(Icons.Default.Close, "Cerrar detalles", tint = kuro.textMuted)
                }
            }

            // Cover + Meta
            Row(modifier = Modifier.fillMaxWidth()) {
                MangaCoverImage(
                    coverPath = manga.coverPath,
                    title = manga.title,
                    modifier = Modifier
                        .width(106.dp)
                        .height(152.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .clickable(onClick = onChangeCover)
                )
                Spacer(modifier = Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = manga.title,
                        style = MaterialTheme.typography.titleLarge,
                        color = kuro.textPrimary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = manga.author,
                        style = MaterialTheme.typography.bodyMedium,
                        color = kuro.textSecondary
                    )
                    if (series != null) {
                        Spacer(modifier = Modifier.height(6.dp))
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(kuro.accentSubtle)
                                .padding(horizontal = 8.dp, vertical = 3.dp)
                        ) {
                            Text(
                                text = "${series.title}${manga.volumeLabel?.let { " · $it" } ?: ""}",
                                style = MaterialTheme.typography.labelSmall,
                                color = kuro.accent
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "Estado: ${manga.status.label}",
                        style = MaterialTheme.typography.bodySmall,
                        color = kuro.textMuted
                    )
                    Text(
                        text = if (manga.storageType == StorageType.INTERNAL) "Almacenamiento: Copia interna" else "Almacenamiento: Referencia al archivo",
                        style = MaterialTheme.typography.bodySmall,
                        color = if (manga.storageType == StorageType.INTERNAL) kuro.accentSecondary else kuro.success
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    LinearProgressIndicator(
                        progress = { manga.progressPercent / 100f },
                        color = if (manga.isFinished) kuro.success else kuro.accent,
                        trackColor = kuro.bgElevated,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(99.dp))
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Página ${manga.currentPage} de ${manga.pageCount} (${manga.progressPercent}%)",
                        fontFamily = KuroMonoFont,
                        style = MaterialTheme.typography.labelSmall,
                        color = kuro.textMuted
                    )
                }
            }

            if (!manga.isAvailable) {
                Spacer(modifier = Modifier.height(14.dp))
                Surface(
                    color = kuro.danger.copy(alpha = 0.14f),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, kuro.danger.copy(alpha = 0.4f), RoundedCornerShape(14.dp))
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Default.ErrorOutline, null, tint = kuro.danger)
                            Text("Archivo original no accesible", style = MaterialTheme.typography.titleSmall, color = kuro.danger)
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "El archivo \"${manga.originalFilename}\" fue movido o perdió permisos de acceso.",
                            style = MaterialTheme.typography.bodySmall,
                            color = kuro.textSecondary
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Button(
                            onClick = onRelinkFile,
                            colors = ButtonDefaults.buttonColors(containerColor = kuro.danger),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) {
                            Icon(Icons.Default.FolderOpen, null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Localizar archivo", maxLines = 1, softWrap = false)
                        }
                    }
                }
            }

            if (offlineRecord != null) {
                Spacer(modifier = Modifier.height(12.dp))
                val complete = offlineRecord.isComplete && offlineRecord.failedItems.isEmpty()
                val tone = if (complete) kuro.success else kuro.warning
                Surface(
                    color = tone.copy(alpha = 0.12f),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, tone.copy(alpha = 0.4f), RoundedCornerShape(14.dp))
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = if (complete) Icons.Default.CloudDone else Icons.Default.ErrorOutline,
                                contentDescription = null,
                                tint = tone,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = if (complete) "Completa offline" else "Incompleta / Pendiente de reintento",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = tone
                            )
                        }
                        Text(
                            text = buildString {
                                append("Elementos locales: ${offlineRecord.downloadedCount}/${offlineRecord.expectedCount.coerceAtLeast(offlineRecord.downloadedCount)}")
                                if (offlineRecord.originalResCount > 0 || offlineRecord.smallOnlyCount > 0) {
                                    append(" · Alta res.: ${offlineRecord.originalResCount}")
                                    if (offlineRecord.smallOnlyCount > 0) {
                                        append(" · Baja res./miniatura: ${offlineRecord.smallOnlyCount}")
                                    }
                                }
                                if (offlineRecord.failedItems.isNotEmpty()) {
                                    append("\nPendientes por descargar: ${offlineRecord.failedItems.size}")
                                }
                                if (offlineRecord.lastError.isNotBlank() && !complete) {
                                    append("\n${offlineRecord.lastError}")
                                }
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = kuro.textSecondary
                        )
                        if (!complete && offlineRecord.failedItems.isNotEmpty() && onRetryMissingItems != null) {
                            Button(
                                onClick = onRetryMissingItems,
                                colors = ButtonDefaults.buttonColors(containerColor = kuro.accent),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("details_retry_missing_button")
                            ) {
                                Icon(Icons.Default.Refresh, null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Reintentar faltantes (${offlineRecord.failedItems.size})", maxLines = 1, softWrap = false)
                            }
                        }
                        if (offlineRecord.smallOnlyCount > 0 && manga.format.isMangaFormat && onEnhanceQuality != null) {
                            OutlinedButton(
                                onClick = onEnhanceQuality,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("details_enhance_lowres_button")
                            ) {
                                Icon(Icons.Default.AutoAwesome, null, tint = kuro.accent, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Mejorar con IA (${offlineRecord.smallOnlyCount})", color = kuro.accent, maxLines = 1, softWrap = false)
                            }
                        }
                    }
                }
            }

            if (isOptimizingStorage) {
                Spacer(modifier = Modifier.height(12.dp))
                Surface(
                    color = kuro.accentSubtle.copy(alpha = 0.35f),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, kuro.accent.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "Optimizando almacenamiento sin pérdida visual...",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = kuro.accent
                        )
                        if (storageOptimizeDetail.isNotBlank()) {
                            Text(
                                text = storageOptimizeDetail,
                                style = MaterialTheme.typography.bodySmall,
                                color = kuro.textSecondary
                            )
                        }
                        val prog = storageOptimizeProgress
                        if (prog != null && prog.second > 0) {
                            LinearProgressIndicator(
                                progress = { (prog.first.toFloat() / prog.second.toFloat()).coerceIn(0f, 1f) },
                                color = kuro.accent,
                                trackColor = kuro.bgElevated,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(6.dp)
                                    .clip(RoundedCornerShape(99.dp))
                            )
                            Text(
                                text = "${prog.first} / ${prog.second}",
                                fontFamily = KuroMonoFont,
                                style = MaterialTheme.typography.labelSmall,
                                color = kuro.textMuted
                            )
                        } else {
                            LinearProgressIndicator(
                                color = kuro.accent,
                                trackColor = kuro.bgElevated,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(6.dp)
                                    .clip(RoundedCornerShape(99.dp))
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Primary Read Button
            Button(
                onClick = onRead,
                colors = ButtonDefaults.buttonColors(containerColor = kuro.accent),
                shape = RoundedCornerShape(14.dp),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 52.dp)
                    .testTag("details_read_button")
            ) {
                Icon(Icons.Default.PlayArrow, null)
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = if (manga.currentPage > 1) "Continuar lectura (Pág. ${manga.currentPage})" else "Empezar a leer",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Quick Actions Grid (FlowRow evita scroll horizontal oculto)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                QuickActionChip(
                    icon = if (manga.isFavorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                    label = if (manga.isFavorite) "Favorito" else "Favoritos",
                    active = manga.isFavorite,
                    onClick = onToggleFavorite
                )
                QuickActionChip(
                    icon = Icons.Default.CheckCircle,
                    label = if (manga.isFinished) "Completado" else "Completar",
                    active = manga.isFinished,
                    onClick = onToggleRead
                )
                QuickActionChip(
                    icon = Icons.Default.CreateNewFolder,
                    label = "Colecciones",
                    onClick = onManageCollections
                )
                QuickActionChip(
                    icon = Icons.AutoMirrored.Filled.FormatListBulleted,
                    label = "Capítulos (${manga.chapters.size})",
                    onClick = onManageChapters
                )
                QuickActionChip(
                    icon = Icons.Default.Image,
                    label = "Portada",
                    onClick = onChangeCover
                )
                QuickActionChip(
                    icon = Icons.Default.Edit,
                    label = "Metadatos",
                    onClick = onEdit
                )
                if (manga.format.isBookFormat && onEditBookText != null) {
                    QuickActionChip(
                        icon = Icons.Default.EditNote,
                        label = "Editar texto",
                        active = true,
                        onClick = onEditBookText
                    )
                }
                if (manga.format.isMangaFormat && onEnhanceQuality != null) {
                    QuickActionChip(
                        icon = Icons.Default.AutoAwesome,
                        label = "Mejorar con IA",
                        active = (offlineRecord?.smallOnlyCount ?: 0) > 0,
                        onClick = onEnhanceQuality,
                        modifier = Modifier.testTag("details_enhance_button")
                    )
                }
                if (manga.format.isMangaFormat && manga.format != SupportedFormat.PDF && onOptimizeStorage != null) {
                    QuickActionChip(
                        icon = Icons.Default.Compress,
                        label = "Optimizar peso",
                        active = manga.fileSize >= 100L * 1024L * 1024L,
                        onClick = { showOptimizeDialog = true },
                        modifier = Modifier.testTag("details_optimize_storage_button")
                    )
                }
                if (manga.format.isTextOrPdfBook && onTranslate != null) {
                    QuickActionChip(
                        icon = Icons.Default.Translate,
                        label = "Traducir ${manga.format.ext.uppercase()}",
                        active = true,
                        onClick = onTranslate
                    )
                }
                if (onMoveToVault != null) {
                    QuickActionChip(
                        icon = Icons.Default.Lock,
                        label = "Baúl Privado",
                        onClick = { showVaultDialog = true },
                        modifier = Modifier.testTag("details_move_vault_button")
                    )
                }
            }

            if (manga.storageType == StorageType.REFERENCE) {
                Spacer(modifier = Modifier.height(10.dp))
                OutlinedButton(
                    onClick = onConvertToInternal,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                ) {
                    Icon(Icons.Default.Save, null, tint = kuro.accent, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Guardar copia interna en Kuro Library", color = kuro.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }

            if (manga.description.isNotBlank()) {
                Spacer(modifier = Modifier.height(16.dp))
                Text("Sinopsis / Notas", style = MaterialTheme.typography.labelLarge, color = kuro.textPrimary)
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = manga.description,
                    style = MaterialTheme.typography.bodyMedium,
                    color = kuro.textSecondary
                )
            }

            if (manga.tags.isNotEmpty()) {
                Spacer(modifier = Modifier.height(12.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    manga.tags.forEach { tag ->
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(kuro.bgElevated)
                                .border(1.dp, kuro.border, RoundedCornerShape(8.dp))
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            Text(tag, style = MaterialTheme.typography.labelSmall, color = kuro.textSecondary, maxLines = 1, softWrap = false)
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
            OutlinedButton(
                onClick = onDelete,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("details_delete_button")
            ) {
                Icon(Icons.Default.Delete, null, tint = kuro.danger, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("Eliminar de biblioteca", color = kuro.danger, maxLines = 1, softWrap = false)
            }
            Spacer(modifier = Modifier.navigationBarsPadding().height(16.dp))
        }
    }

    if (showVaultDialog && onMoveToVault != null) {
        AlertDialog(
            onDismissRequest = {
                showVaultDialog = false
                inlineVaultPass = ""
                inlineVaultError = false
            },
            containerColor = kuro.bgCard,
            title = { Text("Mover \"${manga.title}\" al Baúl Privado", color = kuro.textPrimary) },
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
                                "El Baúl Privado aún no tiene contraseña configurada. Configúralo en la sección Privado para cifrar y proteger tus mangas y libros.",
                                style = MaterialTheme.typography.bodySmall,
                                color = kuro.textSecondary
                            )
                            if (onGoToPrivateVault != null) {
                                Button(
                                    onClick = {
                                        showVaultDialog = false
                                        onGoToPrivateVault()
                                    },
                                    colors = ButtonDefaults.buttonColors(containerColor = kuro.accent),
                                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                                ) {
                                    Icon(Icons.Default.Lock, null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Configurar Baúl Privado")
                                }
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
                            if (onUnlockVault != null) {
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
                        }
                        else -> {
                            Text(
                                "Se cifrará una copia local AES-256-GCM y se retirará de la biblioteca normal.",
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
                                        onMoveToVault(null)
                                        showVaultDialog = false
                                    }
                                    .testTag("details_move_vault_root")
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
                                            onMoveToVault(vf.id)
                                            showVaultDialog = false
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
                TextButton(onClick = { showVaultDialog = false }) {
                    Text("Cerrar", color = kuro.textSecondary)
                }
            }
        )
    }

    if (showOptimizeDialog && onOptimizeStorage != null) {
        AlertDialog(
            onDismissRequest = { showOptimizeDialog = false },
            containerColor = kuro.bgCard,
            title = {
                Text(
                    "Optimizar peso de \"${manga.title}\"",
                    color = kuro.textPrimary
                )
            },
            text = {
                Column(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 380.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    Text(
                        text = "Peso actual: $fileSizeText · Resolución 100% original (sin reescalar páginas ni perder nitidez).",
                        style = MaterialTheme.typography.bodySmall,
                        color = kuro.textSecondary
                    )
                    if (manga.storageType != StorageType.INTERNAL) {
                        Text(
                            text = "Este título es una referencia externa: se creará una copia interna optimizada sin tocar tu archivo original.",
                            style = MaterialTheme.typography.bodySmall,
                            color = kuro.accent
                        )
                    }
                    MangaCompressionPreset.entries.forEach { preset ->
                        val selected = selectedOptimizePreset == preset
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (selected) kuro.accentSubtle else kuro.bgElevated)
                                .border(
                                    width = 1.dp,
                                    color = if (selected) kuro.accent else kuro.border,
                                    shape = RoundedCornerShape(12.dp)
                                )
                                .clickable { selectedOptimizePreset = preset }
                                .padding(12.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = preset.labelEs,
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = if (selected) kuro.accent else kuro.textPrimary,
                                    modifier = Modifier.weight(1f)
                                )
                                if (preset == MangaCompressionPreset.HIGH_FIDELITY) {
                                    Text(
                                        text = "Recomendado",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = kuro.accent
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = preset.descriptionEs,
                                style = MaterialTheme.typography.bodySmall,
                                color = kuro.textSecondary
                            )
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    enabled = !isOptimizingStorage,
                    onClick = {
                        showOptimizeDialog = false
                        onOptimizeStorage(selectedOptimizePreset)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = kuro.accent),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Icon(Icons.Default.Compress, null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Optimizar ahora")
                }
            },
            dismissButton = {
                TextButton(onClick = { showOptimizeDialog = false }) {
                    Text("Cancelar", color = kuro.textSecondary)
                }
            }
        )
    }
}

@Composable
private fun QuickActionChip(
    icon: ImageVector,
    label: String,
    active: Boolean = false,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val kuro = LocalKuroColors.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        modifier = modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(if (active) kuro.accentSubtle else kuro.bgElevated)
            .border(1.dp, if (active) kuro.accent else kuro.border, RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp)
    ) {
        Icon(icon, null, tint = if (active) kuro.accent else kuro.textSecondary, modifier = Modifier.size(16.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = if (active) kuro.accent else kuro.textPrimary,
            maxLines = 1,
            softWrap = false
        )
    }
}
