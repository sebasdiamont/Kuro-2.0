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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.ai.AiDeviceCompatibilityGrade
import com.example.data.ai.AiDeviceHardwareInfo
import com.example.data.ai.AiModelCompatibilityAssessment
import com.example.data.ai.AiModelSpecialty
import com.example.data.ai.AiSpeedTier
import com.example.data.ai.LocalAiModelInstallStatus
import com.example.data.ai.LocalAiModelSpec
import com.example.data.ai.LocalAiModelState
import com.example.ui.theme.KuroMonoFont
import com.example.ui.theme.LocalKuroColors
import java.util.Locale

enum class AiSizeFilter(val labelEs: String) {
    ALL("Cualquier tamaño"),
    SMALL("≤ 10 MB"),
    MEDIUM("≤ 40 MB"),
    LARGE("> 40 MB")
}

enum class AiRamFilter(val labelEs: String) {
    ALL("Cualquier RAM"),
    LOW("≤ 640 MB"),
    MID("≤ 1.2 GB"),
    HIGH("≤ 2 GB")
}

data class AiHubFilterState(
    val query: String = "",
    val specialty: AiModelSpecialty? = null,
    val scaleFilter: Int? = null, // 1, 2, 3, 4 or null
    val sizeFilter: AiSizeFilter = AiSizeFilter.ALL,
    val speedFilter: AiSpeedTier? = null,
    val minQuality: Int = 0,
    val familyFilter: String? = null,
    val ramFilter: AiRamFilter = AiRamFilter.ALL,
    val onlyCompatible: Boolean = true,
    val onlyDownloaded: Boolean = false
) {
    val activeFilterCount: Int
        get() = listOfNotNull(
            specialty,
            scaleFilter,
            sizeFilter.takeIf { it != AiSizeFilter.ALL },
            speedFilter,
            minQuality.takeIf { it > 0 },
            familyFilter,
            ramFilter.takeIf { it != AiRamFilter.ALL },
            onlyDownloaded.takeIf { it },
            (!onlyCompatible).takeIf { it }
        ).size

    fun matches(
        spec: LocalAiModelSpec,
        installStatus: LocalAiModelInstallStatus,
        grade: AiDeviceCompatibilityGrade
    ): Boolean {
        if (onlyCompatible && (!spec.isCompatible || grade == AiDeviceCompatibilityGrade.INCOMPATIBLE)) {
            return false
        }
        if (onlyDownloaded && installStatus != LocalAiModelInstallStatus.READY) {
            return false
        }
        if (specialty != null && specialty !in spec.specialties) {
            return false
        }
        if (scaleFilter != null && spec.nativeScaleFactor != scaleFilter &&
            spec.supportedScales.none { it.factor == scaleFilter }
        ) {
            return false
        }
        val mb = spec.expectedBytes / (1024.0 * 1024.0)
        when (sizeFilter) {
            AiSizeFilter.ALL -> Unit
            AiSizeFilter.SMALL -> if (mb > 10.0) return false
            AiSizeFilter.MEDIUM -> if (mb > 40.0) return false
            AiSizeFilter.LARGE -> if (mb <= 40.0) return false
        }
        if (speedFilter != null && spec.speedTier != speedFilter) {
            return false
        }
        if (minQuality > 0 && spec.qualityScore < minQuality) {
            return false
        }
        if (familyFilter != null && !spec.family.equals(familyFilter, ignoreCase = true)) {
            return false
        }
        when (ramFilter) {
            AiRamFilter.ALL -> Unit
            AiRamFilter.LOW -> if (spec.estimatedRamMb > 640) return false
            AiRamFilter.MID -> if (spec.estimatedRamMb > 1280) return false
            AiRamFilter.HIGH -> if (spec.estimatedRamMb > 2048) return false
        }
        val q = query.trim().lowercase(Locale.ROOT)
        if (q.isNotEmpty()) {
            val haystack = buildString {
                append(spec.displayName).append(' ')
                append(spec.family).append(' ')
                append(spec.author).append(' ')
                append(spec.architecture).append(' ')
                append(spec.formatLabel).append(' ')
                append(spec.recommendedFor).append(' ')
                append(spec.description).append(' ')
                spec.specialties.forEach { append(it.labelEs).append(' ') }
            }.lowercase(Locale.ROOT)
            if (!haystack.contains(q)) return false
        }
        return true
    }
}

@Composable
fun DeviceHardwareSummaryCard(
    hardware: AiDeviceHardwareInfo?,
    activeRamBudgetMb: Int,
    modifier: Modifier = Modifier
) {
    val kuro = LocalKuroColors.current
    var expanded by remember { mutableStateOf(false) }

    Surface(
        color = kuro.bgCard,
        shape = RoundedCornerShape(14.dp),
        modifier = modifier
            .fillMaxWidth()
            .border(1.dp, kuro.border, RoundedCornerShape(14.dp))
            .clip(RoundedCornerShape(14.dp))
            .clickable { expanded = !expanded }
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.padding(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Default.Memory, null, tint = kuro.accent, modifier = Modifier.size(18.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (hardware != null) {
                                "${hardware.manufacturer} ${hardware.model}"
                            } else {
                                "Analizando hardware del dispositivo…"
                            },
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = kuro.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (hardware != null) {
                            Text(
                                text = "${hardware.cpuCores} núcleos · ${hardware.totalRamMb} MB RAM (${hardware.availableRamMb} libre) · ${hardware.freeStorageMb} MB disco",
                                fontFamily = KuroMonoFont,
                                style = MaterialTheme.typography.labelSmall,
                                color = kuro.textMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
                Icon(
                    imageVector = if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                    contentDescription = "Ver detalles de hardware",
                    tint = kuro.textSecondary
                )
            }

            if (expanded && hardware != null) {
                HorizontalDivider(color = kuro.border, thickness = 0.5.dp)
                HardwareMetaRow("Android / ABI", "API ${hardware.androidSdk} (${hardware.androidRelease}) · ${hardware.primaryAbi}")
                HardwareMetaRow("GPU / OpenGL", "${hardware.gpuRenderer} (${hardware.glVersion})")
                HardwareMetaRow(
                    "NNAPI",
                    if (hardware.nnapiAvailable) "Disponible en sistema (prioridad CPU XNNPACK estable)" else "No disponible (< API 28)"
                )
                HardwareMetaRow("RAM IA asignada", "$activeRamBudgetMb MB")
                HardwareMetaRow("Motores activos", hardware.activeRuntimes.joinToString(" · "))
                HardwareMetaRow("No incluidos en APK", hardware.missingRuntimes.joinToString(" · "))
            }
        }
    }
}

@Composable
private fun HardwareMetaRow(label: String, value: String) {
    val kuro = LocalKuroColors.current
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(
            text = "$label:",
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = kuro.textSecondary,
            modifier = Modifier.width(116.dp)
        )
        Text(
            text = value,
            fontFamily = KuroMonoFont,
            style = MaterialTheme.typography.labelSmall,
            color = kuro.textPrimary,
            modifier = Modifier.weight(1f)
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AiHubSearchAndFilters(
    filter: AiHubFilterState,
    availableFamilies: List<String>,
    totalMatchedCount: Int,
    totalCatalogCount: Int,
    onFilterChange: (AiHubFilterState) -> Unit
) {
    val kuro = LocalKuroColors.current
    var showAdvancedFilters by remember { mutableStateOf(false) }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
            value = filter.query,
            onValueChange = { onFilterChange(filter.copy(query = it)) },
            singleLine = true,
            leadingIcon = { Icon(Icons.Default.Search, null, tint = kuro.textMuted) },
            trailingIcon = {
                if (filter.query.isNotEmpty()) {
                    IconButton(onClick = { onFilterChange(filter.copy(query = "")) }) {
                        Icon(Icons.Default.Close, "Limpiar búsqueda", tint = kuro.textMuted)
                    }
                }
            },
            placeholder = { Text("Buscar modelo, familia (HAT, SwinIR, SPAN, SCUNet)…") },
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("enhancer_hub_search")
        )

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                text = "Mostrando $totalMatchedCount de $totalCatalogCount modelos",
                fontFamily = KuroMonoFont,
                style = MaterialTheme.typography.labelSmall,
                color = kuro.textMuted
            )
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (filter.activeFilterCount > 0) {
                    TextButton(onClick = { onFilterChange(AiHubFilterState(query = filter.query)) }) {
                        Text("Limpiar (${filter.activeFilterCount})", color = kuro.accent)
                    }
                }
                OutlinedButton(
                    onClick = { showAdvancedFilters = !showAdvancedFilters },
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.heightIn(min = 40.dp)
                ) {
                    Icon(Icons.Default.FilterList, null, tint = kuro.accent, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = if (showAdvancedFilters) "Ocultar filtros" else "Filtros",
                        style = MaterialTheme.typography.labelSmall,
                        color = kuro.accent
                    )
                }
            }
        }

        // Quick core specialty + scale row always one tap away
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            FilterChip(
                selected = filter.onlyCompatible,
                onClick = { onFilterChange(filter.copy(onlyCompatible = !filter.onlyCompatible)) },
                label = { Text("Solo compatibles") },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = kuro.accentSubtle,
                    selectedLabelColor = kuro.accent
                )
            )
            FilterChip(
                selected = filter.onlyDownloaded,
                onClick = { onFilterChange(filter.copy(onlyDownloaded = !filter.onlyDownloaded)) },
                label = { Text("Instalados") },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = kuro.accentSubtle,
                    selectedLabelColor = kuro.accent
                )
            )
            listOf(1, 2, 3, 4).forEach { scale ->
                FilterChip(
                    selected = filter.scaleFilter == scale,
                    onClick = {
                        onFilterChange(filter.copy(scaleFilter = if (filter.scaleFilter == scale) null else scale))
                    },
                    label = { Text("${scale}×") },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = kuro.accentSubtle,
                        selectedLabelColor = kuro.accent
                    )
                )
            }
        }

        if (showAdvancedFilters) {
            Surface(
                color = kuro.bgElevated,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, kuro.border, RoundedCornerShape(12.dp))
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(10.dp)
                ) {
                    Text("Especialidad / tipo de imagen", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = kuro.textSecondary)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        AiModelSpecialty.entries.forEach { sp ->
                            FilterChip(
                                selected = filter.specialty == sp,
                                onClick = {
                                    onFilterChange(filter.copy(specialty = if (filter.specialty == sp) null else sp))
                                }
                                ,
                                label = { Text(sp.labelEs) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = kuro.accentSubtle,
                                    selectedLabelColor = kuro.accent
                                )
                            )
                        }
                    }

                    Text("Familia / arquitectura", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = kuro.textSecondary)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        availableFamilies.forEach { fam ->
                            FilterChip(
                                selected = filter.familyFilter == fam,
                                onClick = {
                                    onFilterChange(filter.copy(familyFilter = if (filter.familyFilter == fam) null else fam))
                                },
                                label = { Text(fam) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = kuro.accentSubtle,
                                    selectedLabelColor = kuro.accent
                                )
                            )
                        }
                    }

                    Text("Tamaño del archivo y RAM máxima", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = kuro.textSecondary)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        AiSizeFilter.entries.filter { it != AiSizeFilter.ALL }.forEach { sz ->
                            FilterChip(
                                selected = filter.sizeFilter == sz,
                                onClick = {
                                    onFilterChange(filter.copy(sizeFilter = if (filter.sizeFilter == sz) AiSizeFilter.ALL else sz))
                                },
                                label = { Text(sz.labelEs) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = kuro.accentSubtle,
                                    selectedLabelColor = kuro.accent
                                )
                            )
                        }
                        AiRamFilter.entries.filter { it != AiRamFilter.ALL }.forEach { rf ->
                            FilterChip(
                                selected = filter.ramFilter == rf,
                                onClick = {
                                    onFilterChange(filter.copy(ramFilter = if (filter.ramFilter == rf) AiRamFilter.ALL else rf))
                                },
                                label = { Text("RAM ${rf.labelEs}") },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = kuro.accentSubtle,
                                    selectedLabelColor = kuro.accent
                                )
                            )
                        }
                    }

                    Text("Velocidad y calidad", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = kuro.textSecondary)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        AiSpeedTier.entries.forEach { st ->
                            FilterChip(
                                selected = filter.speedFilter == st,
                                onClick = {
                                    onFilterChange(filter.copy(speedFilter = if (filter.speedFilter == st) null else st))
                                },
                                label = { Text(st.labelEs) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = kuro.accentSubtle,
                                    selectedLabelColor = kuro.accent
                                )
                            )
                        }
                        FilterChip(
                            selected = filter.minQuality >= 5,
                            onClick = {
                                onFilterChange(filter.copy(minQuality = if (filter.minQuality >= 5) 0 else 5))
                            },
                            label = { Text("Calidad 5★") },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = kuro.accentSubtle,
                                selectedLabelColor = kuro.accent
                            )
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun AiModelHubCard(
    mState: LocalAiModelState,
    assessment: AiModelCompatibilityAssessment,
    isSelected: Boolean,
    isProcessing: Boolean,
    downloadingModelId: String?,
    onSelect: () -> Unit,
    onOpenDetails: () -> Unit,
    onDownload: () -> Unit,
    onCancelDownload: () -> Unit,
    onDelete: () -> Unit
) {
    val kuro = LocalKuroColors.current
    val spec = mState.spec
    val isReady = mState.status == LocalAiModelInstallStatus.READY
    val isDownloading = mState.status == LocalAiModelInstallStatus.DOWNLOADING
    val gradeColor = compatibilityGradeColor(assessment.grade, kuro.success, kuro.accent, kuro.warning, kuro.danger)

    val borderColor = when {
        !spec.isCompatible -> kuro.danger.copy(alpha = 0.4f)
        isSelected -> kuro.accent
        isReady -> kuro.success.copy(alpha = 0.45f)
        else -> kuro.border
    }

    Surface(
        color = if (isSelected) kuro.accentSubtle.copy(alpha = 0.28f) else kuro.bgElevated,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, borderColor, RoundedCornerShape(12.dp))
            .clip(RoundedCornerShape(12.dp))
            .clickable(enabled = !isProcessing) {
                if (spec.isCompatible) onSelect() else onOpenDetails()
            }
            .testTag("enhancer_model_card_${spec.id}")
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.padding(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = spec.displayName,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = if (isSelected) kuro.accent else kuro.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (isReady) {
                            Icon(Icons.Default.Verified, "Listo", tint = kuro.success, modifier = Modifier.size(16.dp))
                        }
                    }
                    Text(
                        text = "${spec.family} · ${spec.nativeScaleFactor}× · ${spec.approximateSizeMb} · RAM ~${spec.estimatedRamMb} MB · ${spec.qualityScore}★",
                        fontFamily = KuroMonoFont,
                        style = MaterialTheme.typography.labelSmall,
                        color = kuro.textMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(gradeColor.copy(alpha = 0.16f))
                        .padding(horizontal = 8.dp, vertical = 3.dp)
                ) {
                    Text(
                        text = assessment.grade.labelEs,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = gradeColor
                    )
                }
            }

            // Speed / Measurement vs Estimate separation
            val measured = assessment.measuredBenchmark
            Text(
                text = if (measured != null) {
                    String.format(
                        Locale.US,
                        "Medido aquí: %.2f s/MP (%d ejec. · %s)",
                        measured.msPerMegapixel / 1000.0,
                        measured.sampleRuns,
                        measured.providerLabel.ifBlank { "CPU" }
                    )
                } else {
                    assessment.estimatedSpeedEs
                },
                fontFamily = KuroMonoFont,
                style = MaterialTheme.typography.labelSmall,
                color = if (measured != null) kuro.success else kuro.textSecondary
            )

            Text(
                text = if (spec.isCompatible) spec.recommendedFor else spec.incompatibilityReason,
                style = MaterialTheme.typography.bodySmall,
                color = if (spec.isCompatible) kuro.textSecondary else kuro.danger,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )

            if (mState.errorMessage != null) {
                Text(
                    text = mState.errorMessage,
                    style = MaterialTheme.typography.labelSmall,
                    color = kuro.danger
                )
            }

            if (isDownloading) {
                val dlPct = if (mState.totalBytes > 0L) {
                    (mState.downloadedBytes.toFloat() / mState.totalBytes.toFloat()).coerceIn(0f, 1f)
                } else 0f
                val doneMb = mState.downloadedBytes / (1024f * 1024f)
                val totMb = mState.totalBytes.coerceAtLeast(1L) / (1024f * 1024f)
                LinearProgressIndicator(
                    progress = { dlPct },
                    color = kuro.accent,
                    trackColor = kuro.bgBase,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(5.dp)
                        .clip(RoundedCornerShape(99.dp))
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = String.format(Locale.US, "Descargando %.1f / %.1f MB…", doneMb, totMb),
                        fontFamily = KuroMonoFont,
                        style = MaterialTheme.typography.labelSmall,
                        color = kuro.accent
                    )
                    TextButton(
                        onClick = onCancelDownload,
                        modifier = Modifier
                            .heightIn(min = 40.dp)
                            .testTag("enhancer_cancel_model_dl_${spec.id}")
                    ) {
                        Text("Cancelar", color = kuro.danger)
                    }
                }
            } else {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    TextButton(
                        onClick = onOpenDetails,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                        modifier = Modifier.heightIn(min = 40.dp)
                    ) {
                        Icon(Icons.Default.Info, null, tint = kuro.textSecondary, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Ficha", color = kuro.textSecondary)
                    }
                    Spacer(Modifier.weight(1f))
                    when {
                        !spec.isCompatible -> {
                            Text(
                                text = "No descargable",
                                style = MaterialTheme.typography.labelSmall,
                                color = kuro.danger
                            )
                        }
                        isReady -> {
                            if (!isProcessing) {
                                TextButton(
                                    onClick = onDelete,
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                    modifier = Modifier
                                        .heightIn(min = 40.dp)
                                        .testTag("enhancer_delete_model_${spec.id}")
                                ) {
                                    Icon(Icons.Default.Delete, null, tint = kuro.danger, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Eliminar", color = kuro.danger)
                                }
                            }
                            Button(
                                enabled = !isProcessing,
                                onClick = onSelect,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = if (isSelected) kuro.success else kuro.accent
                                ),
                                shape = RoundedCornerShape(10.dp),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                                modifier = Modifier.heightIn(min = 40.dp)
                            ) {
                                Text(if (isSelected) "Seleccionado" else "Usar", fontWeight = FontWeight.Bold)
                            }
                        }
                        !isProcessing -> {
                            OutlinedButton(
                                enabled = downloadingModelId == null,
                                onClick = onDownload,
                                shape = RoundedCornerShape(10.dp),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                                modifier = Modifier
                                    .heightIn(min = 40.dp)
                                    .testTag("enhancer_download_model_${spec.id}")
                            ) {
                                Icon(Icons.Default.Download, null, tint = kuro.accent, modifier = Modifier.size(15.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Descargar (${spec.approximateSizeMb})", color = kuro.accent)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun AiModelDetailDialog(
    mState: LocalAiModelState,
    assessment: AiModelCompatibilityAssessment,
    isSelected: Boolean,
    downloadingModelId: String?,
    isProcessing: Boolean,
    onSelect: () -> Unit,
    onDownload: () -> Unit,
    onCancelDownload: () -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit
) {
    val kuro = LocalKuroColors.current
    val uriHandler = LocalUriHandler.current
    val spec = mState.spec
    val isReady = mState.status == LocalAiModelInstallStatus.READY
    val isDownloading = mState.status == LocalAiModelInstallStatus.DOWNLOADING
    val gradeColor = compatibilityGradeColor(assessment.grade, kuro.success, kuro.accent, kuro.warning, kuro.danger)

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = kuro.bgCard,
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(spec.displayName, fontWeight = FontWeight.Bold, color = kuro.textPrimary)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(gradeColor.copy(alpha = 0.16f))
                            .padding(horizontal = 8.dp, vertical = 3.dp)
                    ) {
                        Text(
                            text = "Compatibilidad: ${assessment.grade.labelEs}",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = gradeColor
                        )
                    }
                    Text(
                        text = "${spec.family} · ${spec.qualityScore}/5 ★",
                        fontFamily = KuroMonoFont,
                        style = MaterialTheme.typography.labelSmall,
                        color = kuro.textMuted
                    )
                }
            }
        },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 460.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                Text(spec.description, style = MaterialTheme.typography.bodySmall, color = kuro.textSecondary)

                // Device compatibility rationale
                Surface(
                    color = gradeColor.copy(alpha = 0.10f),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, gradeColor.copy(alpha = 0.4f), RoundedCornerShape(10.dp))
                ) {
                    Row(
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(10.dp)
                    ) {
                        Icon(
                            imageVector = if (spec.isCompatible) Icons.Default.CheckCircle else Icons.Default.Warning,
                            contentDescription = null,
                            tint = gradeColor,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(assessment.reasonEs, style = MaterialTheme.typography.bodySmall, color = kuro.textPrimary)
                    }
                }

                // Real Measured vs Analytical Estimate (explicitly separated)
                Surface(
                    color = kuro.bgElevated,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, kuro.border, RoundedCornerShape(10.dp))
                ) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier.padding(10.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(Icons.Default.Speed, null, tint = kuro.accent, modifier = Modifier.size(16.dp))
                            Text("Velocidad en tu dispositivo", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = kuro.textPrimary)
                        }
                        val measured = assessment.measuredBenchmark
                        if (measured != null) {
                            Text(
                                text = String.format(
                                    Locale.US,
                                    "MEDIDA REAL (%d ejec.): %.2f s/MP · última: %d ms (%.2f MP) vía %s",
                                    measured.sampleRuns,
                                    measured.msPerMegapixel / 1000.0,
                                    measured.lastDurationMs,
                                    measured.lastInputMegapixels,
                                    measured.providerLabel.ifBlank { "CPU XNNPACK" }
                                ),
                                fontFamily = KuroMonoFont,
                                style = MaterialTheme.typography.labelSmall,
                                color = kuro.success
                            )
                        } else {
                            Text(
                                text = "MEDIDA REAL: Sin ejecuciones previas registradas en este teléfono.",
                                fontFamily = KuroMonoFont,
                                style = MaterialTheme.typography.labelSmall,
                                color = kuro.textMuted
                            )
                        }
                        Text(
                            text = "PREDICCIÓN ESTIMADA (${spec.speedTier.labelEs}): ${assessment.estimatedSpeedEs}",
                            fontFamily = KuroMonoFont,
                            style = MaterialTheme.typography.labelSmall,
                            color = kuro.textSecondary
                        )
                    }
                }

                HorizontalDivider(color = kuro.border, thickness = 0.5.dp)
                DetailRow("Autor", spec.author)
                DetailRow("Especialidades", spec.specialties.joinToString(" · ") { it.labelEs })
                DetailRow("Tamaño exacto", "${spec.approximateSizeMb} (${spec.expectedBytes} bytes)")
                DetailRow("Arquitectura y formato", "${spec.architecture} · ${spec.formatLabel}")
                DetailRow(
                    "Escala soportada",
                    "${spec.nativeScaleFactor}× nativa (${spec.supportedScales.joinToString { it.labelEs }}) · múltiplo borde ${spec.padMultiple} px"
                )
                DetailRow("RAM estimada", "~${spec.estimatedRamMb} MB trabajo (mín. teléfono ${spec.minRecommendedRamMb} MB)")
                DetailRow("Calidad esperada", "${spec.qualityScore}/5 ★")
                DetailRow("Licencia y restricciones", "${spec.licenseName} — ${spec.licenseRestrictionsEs}")
                DetailRow(
                    "Ejecución y filtros",
                    (if (spec.isLocalExecution) "100% local sin conexión. " else "Solo referencia (no ejecutable). ") + spec.safetyFilterNoteEs
                )
                DetailRow("Muestras visuales", spec.sampleNoteEs)
                DetailRow("Actualización catálogo", spec.updatedDate)
                if (spec.sha256.isNotBlank()) {
                    DetailRow("SHA-256 verificado", spec.sha256.take(16) + "…" + spec.sha256.takeLast(8))
                }

                OutlinedButton(
                    onClick = { runCatching { uriHandler.openUri(spec.repoUrl) } },
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.AutoMirrored.Filled.OpenInNew, null, tint = kuro.accent, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Abrir repositorio original", color = kuro.accent)
                }

                if (isDownloading) {
                    val dlPct = if (mState.totalBytes > 0L) {
                        (mState.downloadedBytes.toFloat() / mState.totalBytes.toFloat()).coerceIn(0f, 1f)
                    } else 0f
                    LinearProgressIndicator(
                        progress = { dlPct },
                        color = kuro.accent,
                        trackColor = kuro.bgBase,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        },
        confirmButton = {
            when {
                !spec.isCompatible -> {
                    TextButton(onClick = onDismiss) {
                        Text("Entendido", color = kuro.accent)
                    }
                }
                isDownloading -> {
                    TextButton(onClick = onCancelDownload) {
                        Text("Cancelar descarga", color = kuro.danger)
                    }
                }
                isReady -> {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (!isProcessing) {
                            TextButton(onClick = {
                                onDelete()
                            }) {
                                Text("Eliminar", color = kuro.danger)
                            }
                        }
                        Button(
                            enabled = !isProcessing,
                            onClick = {
                                onSelect()
                                onDismiss()
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (isSelected) kuro.success else kuro.accent
                            )
                        ) {
                            Icon(Icons.Default.AutoAwesome, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(if (isSelected) "Seleccionado" else "Seleccionar")
                        }
                    }
                }
                else -> {
                    Button(
                        enabled = !isProcessing && downloadingModelId == null,
                        onClick = onDownload,
                        colors = ButtonDefaults.buttonColors(containerColor = kuro.accent)
                    ) {
                        Icon(Icons.Default.Download, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Descargar (${spec.approximateSizeMb})")
                    }
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cerrar", color = kuro.textSecondary)
            }
        }
    )
}

@Composable
private fun DetailRow(label: String, value: String) {
    val kuro = LocalKuroColors.current
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(label, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = kuro.textSecondary)
        Text(value, style = MaterialTheme.typography.bodySmall, color = kuro.textPrimary)
    }
}

private fun compatibilityGradeColor(
    grade: AiDeviceCompatibilityGrade,
    success: Color,
    accent: Color,
    warning: Color,
    danger: Color
): Color = when (grade) {
    AiDeviceCompatibilityGrade.EXCELENTE -> success
    AiDeviceCompatibilityGrade.BUENA -> accent
    AiDeviceCompatibilityGrade.LIMITADA -> warning
    AiDeviceCompatibilityGrade.NO_RECOMENDADA -> Color(0xFFFF8A3D)
    AiDeviceCompatibilityGrade.INCOMPATIBLE -> danger
}
