package com.example.ui.reader

import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.HelpOutline
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.NetworkCheck
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.model.FREE_BUILTIN_PROVIDER_ID
import com.example.data.model.GEMINI_BUILTIN_PROVIDER_ID
import com.example.data.model.MLKIT_OFFLINE_PROVIDER_ID
import com.example.data.model.TranslationApiFormat
import com.example.data.model.TranslationAuthMode
import com.example.data.model.TranslationProviderProfile
import com.example.data.reader.ProviderConnectionTestResult
import com.example.data.reader.SecureTranslationCredentialStore
import com.example.data.reader.UnifiedTranslationClient
import com.example.ui.theme.KuroMonoFont
import com.example.ui.theme.LocalKuroColors
import kotlinx.coroutines.launch
import java.util.Locale
import java.util.UUID

enum class ProviderModuleTarget {
    MANGA,
    BOOKS,
    BOTH
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun TranslationProviderManagerSheet(
    providers: List<TranslationProviderProfile>,
    mangaProviderId: String,
    bookProviderId: String,
    moduleScope: ProviderModuleTarget = ProviderModuleTarget.BOTH,
    credentialStore: SecureTranslationCredentialStore,
    onSelectMangaProvider: (String) -> Unit,
    onSelectBookProvider: (String) -> Unit,
    onSaveProvider: (TranslationProviderProfile, newApiKeyOrNull: String?) -> Unit,
    onDeleteProvider: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val kuro = LocalKuroColors.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val mergedProviders = remember(providers) {
        SecureTranslationCredentialStore.ensureBuiltInProviders(providers)
    }

    var editingProfile by remember { mutableStateOf<TranslationProviderProfile?>(null) }
    var isNewProfile by remember { mutableStateOf(false) }
    var showApiInfo by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf<TranslationProviderProfile?>(null) }
    var testingProviderId by remember { mutableStateOf<String?>(null) }
    var testResults by remember { mutableStateOf<Map<String, ProviderConnectionTestResult>>(emptyMap()) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = kuro.bgCard
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 22.dp)
                .verticalScroll(rememberScrollState())
                .testTag("translation_provider_manager_sheet")
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Proveedores y APIs de traducción",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = kuro.textPrimary
                    )
                    Text(
                        text = "El servicio gratuito funciona sin clave. Añadir APIs externas es opcional.",
                        style = MaterialTheme.typography.labelSmall,
                        color = kuro.textSecondary
                    )
                }
                TextButton(onClick = { showApiInfo = !showApiInfo }) {
                    Icon(Icons.Default.HelpOutline, null, tint = kuro.accent, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("¿Qué es?", color = kuro.accent)
                }
            }

            AnimatedVisibility(visible = showApiInfo) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(kuro.accentSubtle)
                        .border(0.75.dp, kuro.accent.copy(alpha = 0.45f), RoundedCornerShape(12.dp))
                        .padding(12.dp)
                ) {
                    Text(
                        text = "¿Qué es una API de traducción?",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = kuro.accent
                    )
                    Text(
                        text = "Una API conecta Kuro con servicios externos (como OpenAI, Gemini, DeepSeek u servidores propios) usando tu propia clave. No la necesitas para empezar: el traductor gratuito integrado ya traduce manga y libros automáticamente.",
                        style = MaterialTheme.typography.bodySmall,
                        color = kuro.textPrimary
                    )
                }
            }

            // Free provider honest disclosure card
            Column(
                verticalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(kuro.bgElevated)
                    .border(0.75.dp, Color(0xFF10B981).copy(alpha = 0.35f), RoundedCornerShape(12.dp))
                    .padding(10.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(Icons.Default.CheckCircle, null, tint = Color(0xFF10B981), modifier = Modifier.size(16.dp))
                    Text(
                        text = "Límites reales del servicio gratuito integrado",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFF10B981)
                    )
                }
                Text(
                    text = "• Sin clave ni cuenta. Requiere internet.\n• Sujeto a límites de frecuencia (si se traduce muy rápido puede pausar brevemente por HTTP 429) y bloques de texto acotados por petición.\n• Si deja de responder temporalmente, puedes reintentar o usar un proveedor propio.",
                    style = MaterialTheme.typography.labelSmall,
                    color = kuro.textSecondary
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "Proveedores configurados (${mergedProviders.size})",
                    style = MaterialTheme.typography.labelMedium,
                    color = kuro.textSecondary
                )
                Button(
                    onClick = {
                        isNewProfile = true
                        editingProfile = TranslationProviderProfile(
                            id = "custom_${UUID.randomUUID().toString().take(8)}",
                            name = "",
                            format = TranslationApiFormat.OPENAI_COMPATIBLE,
                            baseUrl = "https://api.openai.com/v1",
                            endpointPath = "",
                            modelId = "",
                            authMode = TranslationAuthMode.BEARER,
                            authHeaderName = "Authorization",
                            timeoutSeconds = 45,
                            temperature = 0.15f,
                            isBuiltIn = false
                        )
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = kuro.accent),
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    modifier = Modifier.heightIn(min = 42.dp).testTag("add_custom_provider_button")
                ) {
                    Icon(Icons.Default.Add, null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Añadir proveedor", style = MaterialTheme.typography.labelMedium, maxLines = 1, softWrap = false)
                }
            }

            mergedProviders.forEach { profile ->
                val isMangaSelected = mangaProviderId == profile.id
                val isBookSelected = bookProviderId == profile.id
                val hasKey = remember(profile.id, editingProfile) {
                    credentialStore.hasApiKey(profile.id)
                }
                val maskedKey = remember(profile.id, editingProfile) {
                    credentialStore.getMaskedHint(profile.id)
                }
                val result = testResults[profile.id]
                val isTesting = testingProviderId == profile.id

                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(kuro.bgElevated)
                        .border(
                            width = if (isMangaSelected || isBookSelected) 1.25.dp else 0.75.dp,
                            color = if (isMangaSelected || isBookSelected) kuro.accent.copy(alpha = 0.7f) else kuro.borderSubtle,
                            shape = RoundedCornerShape(14.dp)
                        )
                        .padding(12.dp)
                        .testTag("provider_card_${profile.id}")
                ) {
                    Row(
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(
                                    text = profile.name,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = kuro.textPrimary
                                )
                                if (profile.id == FREE_BUILTIN_PROVIDER_ID) {
                                    Text(
                                        text = "GRATIS",
                                        fontFamily = KuroMonoFont,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Color(0xFF10B981)
                                    )
                                } else if (profile.id == MLKIT_OFFLINE_PROVIDER_ID) {
                                    Text(
                                        text = "SIN RED",
                                        fontFamily = KuroMonoFont,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Color(0xFF10B981)
                                    )
                                } else if (profile.id == GEMINI_BUILTIN_PROVIDER_ID) {
                                    Text(
                                        text = "ALTA CALIDAD",
                                        fontFamily = KuroMonoFont,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = kuro.accent
                                    )
                                }
                            }
                            Text(
                                text = profile.format.labelEs,
                                style = MaterialTheme.typography.labelSmall,
                                color = kuro.accent
                            )
                            if (profile.modelId.isNotBlank()) {
                                Text(
                                    text = "Modelo: ${profile.modelId}",
                                    fontFamily = KuroMonoFont,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = kuro.textSecondary
                                )
                            } else if (profile.requiresManualModelId) {
                                Text(
                                    text = "Modelo: pendiente de escribir manualmente",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = kuro.warning
                                )
                            }
                            if (profile.maxConcurrency > 0 && profile.format != TranslationApiFormat.MLKIT_OFFLINE) {
                                Text(
                                    text = "Concurrencia máx.: ${profile.maxConcurrency} en paralelo",
                                    fontFamily = KuroMonoFont,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = kuro.textMuted
                                )
                            }
                            if (!profile.isBuiltIn && profile.baseUrl.isNotBlank()) {
                                Text(
                                    text = profile.baseUrl,
                                    fontFamily = KuroMonoFont,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = kuro.textMuted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (profile.requiresApiKey) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Icon(Icons.Default.Security, null, tint = if (hasKey) Color(0xFF10B981) else kuro.warning, modifier = Modifier.size(13.dp))
                                    Text(
                                        text = if (hasKey) "Clave cifrada: $maskedKey" else "Sin clave API configurada",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (hasKey) Color(0xFF10B981) else kuro.warning
                                    )
                                }
                            }
                        }

                        if (!profile.isBuiltIn || profile.requiresApiKey) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconButton(
                                    onClick = {
                                        isNewProfile = false
                                        editingProfile = profile
                                    },
                                    modifier = Modifier.size(36.dp)
                                ) {
                                    Icon(Icons.Default.Edit, "Editar proveedor", tint = kuro.accent, modifier = Modifier.size(18.dp))
                                }
                                if (!profile.isBuiltIn) {
                                    IconButton(
                                        onClick = { confirmDelete = profile },
                                        modifier = Modifier.size(36.dp)
                                    ) {
                                        Icon(Icons.Default.Delete, "Eliminar proveedor", tint = kuro.danger, modifier = Modifier.size(18.dp))
                                    }
                                }
                            }
                        }
                    }

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        if (profile.supportsMangaTextTranslation &&
                            (moduleScope == ProviderModuleTarget.MANGA || moduleScope == ProviderModuleTarget.BOTH)
                        ) {
                            ModuleSelectChip(
                                label = if (isMangaSelected) "Activo en Manga ✓" else "Usar en Manga",
                                selected = isMangaSelected,
                                onClick = { onSelectMangaProvider(profile.id) }
                            )
                        }
                        if (profile.supportsBookTranslation &&
                            (moduleScope == ProviderModuleTarget.BOOKS || moduleScope == ProviderModuleTarget.BOTH)
                        ) {
                            ModuleSelectChip(
                                label = if (isBookSelected) "Activo en Libros ✓" else "Usar en Libros",
                                selected = isBookSelected,
                                onClick = { onSelectBookProvider(profile.id) }
                            )
                        }

                        OutlinedButton(
                            onClick = {
                                testingProviderId = profile.id
                                scope.launch {
                                    val key = credentialStore.getApiKey(profile.id)
                                    val res = UnifiedTranslationClient.testProviderConnection(
                                        context = context,
                                        profile = profile,
                                        apiKey = key
                                    )
                                    testResults = testResults + (profile.id to res)
                                    if (testingProviderId == profile.id) testingProviderId = null
                                }
                            },
                            enabled = !isTesting,
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.heightIn(min = 36.dp)
                        ) {
                            if (isTesting) {
                                CircularProgressIndicator(color = kuro.accent, strokeWidth = 2.dp, modifier = Modifier.size(14.dp))
                            } else {
                                Icon(Icons.Default.NetworkCheck, null, tint = kuro.accent, modifier = Modifier.size(15.dp))
                            }
                            Spacer(Modifier.width(5.dp))
                            Text("Probar conexión", color = kuro.textPrimary, style = MaterialTheme.typography.labelSmall)
                        }
                    }

                    if (result != null) {
                        Row(
                            verticalAlignment = Alignment.Top,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(
                                    (if (result.success) Color(0xFF10B981) else kuro.danger).copy(alpha = 0.12f)
                                )
                                .padding(horizontal = 8.dp, vertical = 6.dp)
                        ) {
                            Icon(
                                if (result.success) Icons.Default.CheckCircle else Icons.Default.ErrorOutline,
                                null,
                                tint = if (result.success) Color(0xFF10B981) else kuro.danger,
                                modifier = Modifier.size(15.dp)
                            )
                            Column {
                                Text(
                                    text = result.titleEs,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = if (result.success) Color(0xFF10B981) else kuro.danger
                                )
                                Text(
                                    text = result.detailEs,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = kuro.textSecondary
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    editingProfile?.let { draftInit ->
        TranslationProviderEditorDialog(
            initialProfile = draftInit,
            isNew = isNewProfile,
            hasStoredKey = !isNewProfile && credentialStore.hasApiKey(draftInit.id),
            maskedStoredKey = if (isNewProfile) "" else credentialStore.getMaskedHint(draftInit.id),
            onTestConnection = { prof, typedKey ->
                val effectiveKey = typedKey.trim().ifBlank {
                    if (isNewProfile) "" else credentialStore.getApiKey(prof.id)
                }
                UnifiedTranslationClient.testProviderConnection(context, prof, effectiveKey)
            },
            onDeleteStoredKey = {
                credentialStore.deleteApiKey(draftInit.id)
            },
            onSave = { savedProfile, typedKey ->
                onSaveProvider(savedProfile, typedKey.trim().takeIf { it.isNotEmpty() })
                editingProfile = null
            },
            onDismiss = { editingProfile = null }
        )
    }

    confirmDelete?.let { prof ->
        AlertDialog(
            onDismissRequest = { confirmDelete = null },
            containerColor = kuro.bgCard,
            shape = RoundedCornerShape(16.dp),
            title = { Text("¿Eliminar proveedor?", color = kuro.textPrimary, fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    "Se eliminará «${prof.name}» junto con su credencial API guardada en el almacén cifrado.",
                    color = kuro.textSecondary
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteProvider(prof.id)
                        confirmDelete = null
                    },
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = kuro.danger)
                ) { Text("Eliminar", maxLines = 1, softWrap = false) }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = null }) {
                    Text("Cancelar", color = kuro.textSecondary, maxLines = 1, softWrap = false)
                }
            }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun TranslationProviderEditorDialog(
    initialProfile: TranslationProviderProfile,
    isNew: Boolean,
    hasStoredKey: Boolean,
    maskedStoredKey: String,
    onTestConnection: suspend (TranslationProviderProfile, String) -> ProviderConnectionTestResult,
    onDeleteStoredKey: () -> Unit,
    onSave: (TranslationProviderProfile, String) -> Unit,
    onDismiss: () -> Unit
) {
    val kuro = LocalKuroColors.current
    val scope = rememberCoroutineScope()

    var name by remember(initialProfile.id) { mutableStateOf(initialProfile.name) }
    var format by remember(initialProfile.id) { mutableStateOf(initialProfile.format) }
    var baseUrl by remember(initialProfile.id) { mutableStateOf(initialProfile.baseUrl) }
    var endpointPath by remember(initialProfile.id) { mutableStateOf(initialProfile.endpointPath) }
    var modelId by remember(initialProfile.id) { mutableStateOf(initialProfile.modelId) }
    var authMode by remember(initialProfile.id) { mutableStateOf(initialProfile.authMode) }
    var authHeaderName by remember(initialProfile.id) { mutableStateOf(initialProfile.authHeaderName) }
    var extraHeadersJson by remember(initialProfile.id) { mutableStateOf(initialProfile.extraHeadersJson) }
    var timeoutSec by remember(initialProfile.id) { mutableIntStateOf(initialProfile.timeoutSeconds.coerceIn(10, 120)) }
    var temperature by remember(initialProfile.id) { mutableFloatStateOf(initialProfile.temperature.coerceIn(0f, 1.5f)) }
    var maxConcurrency by remember(initialProfile.id) { mutableIntStateOf(initialProfile.maxConcurrency.coerceIn(0, 6)) }

    var newApiKeyInput by remember(initialProfile.id) { mutableStateOf("") }
    var keyRemoved by remember(initialProfile.id) { mutableStateOf(false) }
    var showKeyText by remember { mutableStateOf(false) }
    var showAdvancedGeminiAuth by remember { mutableStateOf(false) }

    var isTesting by remember { mutableStateOf(false) }
    var testResult by remember { mutableStateOf<ProviderConnectionTestResult?>(null) }

    fun buildCurrentProfile(): TranslationProviderProfile {
        return initialProfile.copy(
            name = name.trim().ifBlank { format.labelEs },
            format = format,
            baseUrl = baseUrl.trim(),
            endpointPath = endpointPath.trim(),
            modelId = modelId.trim(),
            authMode = authMode,
            authHeaderName = authHeaderName.trim(),
            extraHeadersJson = extraHeadersJson.trim(),
            timeoutSeconds = timeoutSec,
            temperature = temperature,
            maxConcurrency = maxConcurrency.coerceIn(0, 6)
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = kuro.bgCard,
        shape = RoundedCornerShape(16.dp),
        title = {
            Text(
                text = if (isNew) "Nuevo proveedor de traducción" else "Editar proveedor",
                color = kuro.textPrimary,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Nombre del proveedor") },
                    placeholder = { Text("Ej.: Mi OpenAI, Groq, Ollama local...") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("provider_name_input")
                )

                if (!initialProfile.isBuiltIn) {
                    Text("Formato de API", style = MaterialTheme.typography.labelMedium, color = kuro.textSecondary)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        listOf(
                            TranslationApiFormat.OPENAI_COMPATIBLE,
                            TranslationApiFormat.GEMINI_API,
                            TranslationApiFormat.CUSTOM_REST_JSON
                        ).forEach { fmt ->
                            val sel = format == fmt
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(if (sel) kuro.accentSubtle else kuro.bgElevated)
                                    .border(if (sel) 1.25.dp else 0.75.dp, if (sel) kuro.accent else kuro.borderSubtle, RoundedCornerShape(8.dp))
                                    .clickable {
                                        format = fmt
                                        when (fmt) {
                                            TranslationApiFormat.OPENAI_COMPATIBLE -> {
                                                if (baseUrl.isBlank() || baseUrl.contains("generativelanguage")) {
                                                    baseUrl = "https://api.openai.com/v1"
                                                }
                                                authMode = TranslationAuthMode.BEARER
                                                authHeaderName = "Authorization"
                                            }
                                            TranslationApiFormat.GEMINI_API -> {
                                                if (baseUrl.isBlank() || baseUrl.contains("openai.com")) {
                                                    baseUrl = "https://generativelanguage.googleapis.com/v1beta"
                                                }
                                                authMode = TranslationAuthMode.HEADER_KEY
                                                authHeaderName = "x-goog-api-key"
                                            }
                                            TranslationApiFormat.CUSTOM_REST_JSON -> {
                                                if (baseUrl.contains("generativelanguage") || baseUrl.contains("openai.com")) {
                                                    baseUrl = ""
                                                }
                                            }
                                            else -> Unit
                                        }
                                    }
                                    .padding(horizontal = 10.dp, vertical = 6.dp)
                            ) {
                                Text(
                                    text = fmt.labelEs,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = if (sel) FontWeight.Bold else FontWeight.Normal,
                                    color = if (sel) kuro.accent else kuro.textPrimary
                                )
                            }
                        }
                    }
                }

                OutlinedTextField(
                    value = baseUrl,
                    onValueChange = { baseUrl = it },
                    label = { Text("URL base / Endpoint") },
                    placeholder = {
                        Text(
                            when (format) {
                                TranslationApiFormat.OPENAI_COMPATIBLE -> "https://api.openai.com/v1"
                                TranslationApiFormat.GEMINI_API -> "https://generativelanguage.googleapis.com/v1beta"
                                else -> "https://mi-servidor.com/translate"
                            }
                        )
                    },
                    supportingText = if (format == TranslationApiFormat.GEMINI_API) {
                        {
                            Text(
                                text = "Por defecto: https://generativelanguage.googleapis.com/v1beta (se adapta automáticamente si pegas el enlace completo de Google o AI Studio).",
                                style = MaterialTheme.typography.labelSmall,
                                color = kuro.textMuted
                            )
                        }
                    } else null,
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("provider_url_input")
                )

                if (format != TranslationApiFormat.GEMINI_API) {
                    OutlinedTextField(
                        value = endpointPath,
                        onValueChange = { endpointPath = it },
                        label = { Text("Ruta adicional (opcional)") },
                        placeholder = { Text("/chat/completions") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                // Manual Model Name/ID with quick suggestions for Gemini
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    OutlinedTextField(
                        value = modelId,
                        onValueChange = { modelId = it },
                        label = { Text("Nombre o identificador del modelo") },
                        placeholder = { Text("Ej.: gpt-4.1, gemini-2.5-flash, deepseek-chat") },
                        supportingText = {
                            Text(
                                text = "Escríbelo o selecciona una opción rápida abajo.",
                                style = MaterialTheme.typography.labelSmall,
                                color = kuro.textMuted
                            )
                        },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("provider_model_id_input")
                    )
                    if (format == TranslationApiFormat.GEMINI_API) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier.padding(top = 2.dp)
                        ) {
                            listOf("gemini-2.5-flash", "gemini-2.5-pro", "gemini-2.0-flash", "gemini-1.5-flash").forEach { gModel ->
                                val isCurrent = modelId.trim().equals(gModel, ignoreCase = true)
                                Surface(
                                    color = if (isCurrent) kuro.accentSubtle else kuro.bgElevated,
                                    shape = RoundedCornerShape(8.dp),
                                    modifier = Modifier
                                        .border(if (isCurrent) 1.25.dp else 0.75.dp, if (isCurrent) kuro.accent else kuro.borderSubtle, RoundedCornerShape(8.dp))
                                        .clickable { modelId = gModel }
                                ) {
                                    Text(
                                        text = gModel,
                                        fontFamily = KuroMonoFont,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (isCurrent) kuro.accent else kuro.textSecondary,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                // Encrypted Credential Input (never reveals existing key)
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (hasStoredKey && !keyRemoved) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(Color(0xFF10B981).copy(alpha = 0.12f))
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            Text(
                                text = "Clave guardada cifrada: $maskedStoredKey",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color(0xFF10B981)
                            )
                            TextButton(
                                onClick = {
                                    onDeleteStoredKey()
                                    keyRemoved = true
                                },
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                            ) {
                                Text("Eliminar clave", color = kuro.danger, style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }

                    OutlinedTextField(
                        value = newApiKeyInput,
                        onValueChange = { newApiKeyInput = it },
                        label = {
                            Text(
                                if (hasStoredKey && !keyRemoved) "Reemplazar clave API (opcional)"
                                else "Clave API (se cifrará localmente)"
                            )
                        },
                        placeholder = { Text("Introduce tu clave de API (empieza por AIza... en Google)") },
                        leadingIcon = { Icon(Icons.Default.Key, null, tint = kuro.accent) },
                        trailingIcon = {
                            IconButton(onClick = { showKeyText = !showKeyText }) {
                                Icon(
                                    if (showKeyText) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                    "Mostrar u ocultar mientras escribes"
                                )
                            }
                        },
                        visualTransformation = if (showKeyText) VisualTransformation.None else PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("provider_api_key_input")
                    )
                }

                // Authentication explanation and configuration
                if (format == TranslationApiFormat.GEMINI_API) {
                    Surface(
                        color = Color(0xFF10B981).copy(alpha = 0.12f),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, Color(0xFF10B981).copy(alpha = 0.35f), RoundedCornerShape(12.dp))
                    ) {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier.padding(12.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(Icons.Default.CheckCircle, null, tint = Color(0xFF10B981), modifier = Modifier.size(16.dp))
                                Text(
                                    text = "Autenticación automática de Google Gemini",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = Color(0xFF10B981)
                                )
                            }
                            Text(
                                text = "¿Qué es esto? La autenticación es cómo la app demuestra tu identidad ante el servidor. Para Gemini es 100% automática: Kuro envía tu clave API mediante la cabecera estándar de Google («x-goog-api-key») y el parámetro «?key=». No necesitas configurar tokens Bearer ni cabeceras manuales.",
                                style = MaterialTheme.typography.bodySmall,
                                color = kuro.textPrimary
                            )
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "Opciones avanzadas de red (solo para proxies)",
                            style = MaterialTheme.typography.labelSmall,
                            color = kuro.textMuted
                        )
                        TextButton(
                            onClick = { showAdvancedGeminiAuth = !showAdvancedGeminiAuth },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = if (showAdvancedGeminiAuth) "Ocultar" else "Mostrar",
                                color = kuro.accent,
                                style = MaterialTheme.typography.labelSmall
                            )
                        }
                    }

                    if (showAdvancedGeminiAuth) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            TranslationAuthMode.entries.forEach { mode ->
                                val sel = authMode == mode
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(if (sel) kuro.accentSubtle else kuro.bgElevated)
                                        .border(1.dp, if (sel) kuro.accent else kuro.border, RoundedCornerShape(8.dp))
                                        .clickable { authMode = mode }
                                        .padding(horizontal = 9.dp, vertical = 5.dp)
                                ) {
                                    Text(
                                        text = mode.labelEs,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (sel) kuro.accent else kuro.textPrimary
                                    )
                                }
                            }
                        }
                    }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text("Método de Autenticación", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = kuro.textPrimary)
                            Text(
                                text = "¿Qué es esto? Es la forma en que tu servidor espera recibir la clave:\n" +
                                    "• Bearer: Estándar para OpenAI, Groq, DeepSeek o Mistral (Authorization: Bearer <clave>).\n" +
                                    "• Cabecera API: Para APIs que piden un nombre personalizado como x-api-key.\n" +
                                    "• Parámetro URL: Para APIs que reciben la clave en el enlace (?key=clave).\n" +
                                    "• Sin autenticación: Para servidores locales (como Ollama o LM Studio) sin clave.",
                                style = MaterialTheme.typography.labelSmall,
                                color = kuro.textSecondary
                            )
                        }
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            TranslationAuthMode.entries.forEach { mode ->
                                val sel = authMode == mode
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(if (sel) kuro.accentSubtle else kuro.bgElevated)
                                        .border(1.dp, if (sel) kuro.accent else kuro.border, RoundedCornerShape(8.dp))
                                        .clickable { authMode = mode }
                                        .padding(horizontal = 9.dp, vertical = 5.dp)
                                ) {
                                    Text(
                                        text = mode.labelEs,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (sel) kuro.accent else kuro.textPrimary
                                    )
                                }
                            }
                        }
                    }

                    if (authMode == TranslationAuthMode.HEADER_KEY || authMode == TranslationAuthMode.BEARER) {
                        OutlinedTextField(
                            value = authHeaderName,
                            onValueChange = { authHeaderName = it },
                            label = { Text("Nombre de cabecera auth") },
                            placeholder = { Text("Authorization o x-api-key") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }

                OutlinedTextField(
                    value = extraHeadersJson,
                    onValueChange = { extraHeadersJson = it },
                    label = { Text("Cabeceras extra JSON (opcional)") },
                    placeholder = { Text("{\"HTTP-Referer\":\"https://kuro.local\"}") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Text("Tiempo límite: $timeoutSec s", style = MaterialTheme.typography.labelSmall, color = kuro.textSecondary)
                Slider(
                    value = timeoutSec.toFloat(),
                    onValueChange = { timeoutSec = it.toInt().coerceIn(10, 120) },
                    valueRange = 10f..120f,
                    colors = SliderDefaults.colors(thumbColor = kuro.accent, activeTrackColor = kuro.accent)
                )

                Text(
                    text = "Temperatura: ${String.format(Locale.US, "%.2f", temperature)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = kuro.textSecondary
                )
                Slider(
                    value = temperature,
                    onValueChange = { temperature = it.coerceIn(0f, 1.0f) },
                    valueRange = 0f..1f,
                    colors = SliderDefaults.colors(thumbColor = kuro.accent, activeTrackColor = kuro.accent)
                )

                if (format != TranslationApiFormat.MLKIT_OFFLINE) {
                    Text(
                        text = if (maxConcurrency == 0) {
                            "Concurrencia máxima: Automática"
                        } else {
                            "Concurrencia máxima: $maxConcurrency en paralelo"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = kuro.textSecondary
                    )
                    Slider(
                        value = maxConcurrency.toFloat(),
                        onValueChange = { maxConcurrency = (it + 0.5f).toInt().coerceIn(0, 6) },
                        valueRange = 0f..6f,
                        steps = 5,
                        colors = SliderDefaults.colors(thumbColor = kuro.accent, activeTrackColor = kuro.accent)
                    )
                    Text(
                        text = "Si el proveedor limita solicitudes (HTTP 429), Kuro reduce a 1 y espera automáticamente.",
                        style = MaterialTheme.typography.labelSmall,
                        color = kuro.textMuted
                    )
                }

                OutlinedButton(
                    onClick = {
                        val candidate = buildCurrentProfile()
                        isTesting = true
                        testResult = null
                        scope.launch {
                            testResult = onTestConnection(candidate, newApiKeyInput)
                            isTesting = false
                        }
                    },
                    enabled = !isTesting,
                    modifier = Modifier.fillMaxWidth().testTag("provider_test_connection_button")
                ) {
                    if (isTesting) {
                        CircularProgressIndicator(color = kuro.accent, strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
                    } else {
                        Icon(Icons.Default.NetworkCheck, null, tint = kuro.accent, modifier = Modifier.size(16.dp))
                    }
                    Spacer(Modifier.width(6.dp))
                    Text("Probar conexión con este modelo", color = kuro.textPrimary)
                }

                testResult?.let { res ->
                    Surface(
                        color = (if (res.success) Color(0xFF10B981) else kuro.danger).copy(alpha = 0.14f),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = res.titleEs,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = if (res.success) Color(0xFF10B981) else kuro.danger
                            )
                            Text(
                                text = res.detailEs,
                                style = MaterialTheme.typography.labelSmall,
                                color = kuro.textPrimary
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(buildCurrentProfile(), newApiKeyInput) },
                shape = RoundedCornerShape(10.dp),
                colors = ButtonDefaults.buttonColors(containerColor = kuro.accent),
                modifier = Modifier.testTag("provider_save_button")
            ) {
                Text("Guardar", maxLines = 1, softWrap = false)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancelar", color = kuro.textSecondary, maxLines = 1, softWrap = false)
            }
        }
    )
}

@Composable
private fun ModuleSelectChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    val kuro = LocalKuroColors.current
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .heightIn(min = 40.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(if (selected) kuro.accentSubtle else kuro.bgCard)
            .border(if (selected) 1.25.dp else 0.75.dp, if (selected) kuro.accent else kuro.borderSubtle, RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            color = if (selected) kuro.accent else kuro.textPrimary,
            maxLines = 1,
            softWrap = false
        )
    }
}
