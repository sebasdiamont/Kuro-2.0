package com.example.ui.gen

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.gen.IMAGE_PROVIDER_LOCAL_ONNX_ID
import com.example.data.gen.IMAGE_PROVIDER_PERCHANCE_ID
import com.example.data.gen.ImageAspectOption
import com.example.data.gen.ImageCreditInfo
import com.example.data.gen.ImageProviderAuthMode
import com.example.data.gen.ImageProviderKind
import com.example.data.gen.ImageProviderProfile
import com.example.data.gen.ImageResponseFormat
import com.example.ui.components.KuroHairlineChip
import com.example.ui.theme.KuroMonoFont
import com.example.ui.theme.LocalKuroColors
import java.util.UUID

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ProvidersManagementContent(
    state: GenUiState,
    onSelectProvider: (String) -> Unit,
    onToggleEnabled: (String, Boolean) -> Unit,
    onSaveProvider: (ImageProviderProfile, String?, Boolean) -> String?,
    onDeleteProvider: (String) -> Unit,
    onRestoreBuiltIns: () -> Unit,
    onTestConnection: (ImageProviderProfile, String?) -> Unit,
    onFetchModels: (ImageProviderProfile, String?) -> Unit,
    onCheckCredits: (ImageProviderProfile, String?) -> Unit,
    onToggleAutoInterpret: (Boolean) -> Unit
) {
    val kuro = LocalKuroColors.current
    val providers = state.providerConfig.normalizedProviders()
    val activeProvider = state.providerConfig.resolveActiveProvider()
    var editingProfile by remember { mutableStateOf<ImageProviderProfile?>(null) }

    Column(
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        // Add custom provider action buttons (API REST vs Custom Web URL)
        Surface(
            color = kuro.bgCard,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .border(0.75.dp, kuro.borderSubtle, RoundedCornerShape(14.dp))
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.padding(12.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Proveedores de generación e integración",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = kuro.textPrimary
                        )
                        Text(
                            text = "Configura APIs personalizadas, URLs web, Perchance AI, AI Horde, Pollinations, Venice AI o motor local ONNX.",
                            style = MaterialTheme.typography.labelSmall,
                            color = kuro.textSecondary
                        )
                    }
                    IconButton(onClick = onRestoreBuiltIns) {
                        Icon(Icons.Default.Restore, contentDescription = "Restaurar predefinidos", tint = kuro.textSecondary)
                    }
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Button(
                        onClick = {
                            editingProfile = ImageProviderProfile(
                                id = "custom_api_${UUID.randomUUID().toString().take(8)}",
                                name = "Mi API personalizada",
                                kind = ImageProviderKind.CUSTOM_REST_API,
                                enabled = true,
                                endpointUrl = "https://",
                                httpMethod = "POST",
                                authMode = ImageProviderAuthMode.BEARER,
                                bodyTemplateJson = "{\n  \"model\": \"{{model}}\",\n  \"prompt\": {{prompt_json}},\n  \"negative_prompt\": {{negative_prompt_json}},\n  \"width\": {{width}},\n  \"height\": {{height}},\n  \"n\": {{count}}\n}",
                                responseFormat = ImageResponseFormat.AUTO_JSON,
                                imageJsonPath = "data[*].url",
                                maxBatchCount = 4
                            )
                        },
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = kuro.accent),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Default.Add, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("API REST", fontSize = 12.sp, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                    }
                    OutlinedButton(
                        onClick = {
                            editingProfile = ImageProviderProfile(
                                id = "custom_web_${UUID.randomUUID().toString().take(8)}",
                                name = "Generador Web URL",
                                kind = ImageProviderKind.CUSTOM_WEB_URL,
                                enabled = true,
                                endpointUrl = "https://",
                                supportsNegativePrompt = true,
                                supportsSeed = false,
                                supportsSteps = false,
                                supportsCfg = false,
                                supportsResolution = false,
                                maxBatchCount = 4,
                                pricingNote = "Servicio abierto mediante visor WebView aislado dentro de Kuro."
                            )
                        },
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Default.Language, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("URL Web", fontSize = 12.sp, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                    }
                }

                // Auto AI chat scene interpretation setting
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(kuro.bgElevated)
                        .border(0.75.dp, kuro.borderSubtle, RoundedCornerShape(10.dp))
                        .padding(horizontal = 10.dp, vertical = 8.dp)
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Interpretar mensajes del chat con tu IA",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = kuro.textPrimary
                        )
                        Text(
                            text = "Usa tu modelo de conversación solo al abrir el diálogo de imagen (puedes editarlo antes de generar).",
                            style = MaterialTheme.typography.labelSmall,
                            color = kuro.textSecondary
                        )
                    }
                    Switch(
                        checked = state.providerConfig.autoInterpretChatContextWithAi,
                        onCheckedChange = onToggleAutoInterpret
                    )
                }
            }
        }

        // Provider cards
        providers.forEach { profile ->
            val isActive = profile.id == activeProvider.id
            val keyHint = state.keyHintsByProviderId[profile.id].orEmpty()
            val creditInfo = state.creditsByProviderId[profile.id]
            ProviderProfileCard(
                profile = profile,
                isActive = isActive,
                keyHint = keyHint,
                creditInfo = creditInfo,
                isTesting = state.testingProviderId == profile.id,
                isFetchingModels = state.fetchingModelsProviderId == profile.id,
                isCheckingCredits = state.checkingCreditsProviderId == profile.id,
                onSelect = { onSelectProvider(profile.id) },
                onToggleEnabled = { onToggleEnabled(profile.id, it) },
                onEdit = { editingProfile = profile },
                onTest = { onTestConnection(profile, null) },
                onFetchModels = { onFetchModels(profile, null) },
                onCheckCredits = { onCheckCredits(profile, null) },
                onDelete = { onDeleteProvider(profile.id) }
            )
        }

        // Verified commercial & technical reference card (includes Perchance & Sogni notes cleanly)
        Surface(
            color = kuro.bgCard,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .border(0.75.dp, kuro.borderSubtle, RoundedCornerShape(14.dp))
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.padding(12.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(Icons.Default.Info, null, tint = kuro.accentSecondary, modifier = Modifier.size(16.dp))
                    Text(
                        text = "Notas verificadas de proveedores (API vs Web)",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = kuro.textPrimary
                    )
                }
                Text(
                    text = "• Perchance AI: no dispone de API REST oficial con clave. Funciona gratis vía WebView aislada con asistencia para copiar/rellenar prompt y capturar las imágenes resultantes sin salir del chat.",
                    style = MaterialTheme.typography.labelSmall,
                    color = kuro.textSecondary
                )
                Text(
                    text = "• AI Horde: API REST asíncrona realmente gratuita (clave anónima o gratuita de aihorde.net) con opción NSFW para ficción adulta en nodos opt-in.",
                    style = MaterialTheme.typography.labelSmall,
                    color = kuro.textSecondary
                )
                Text(
                    text = "• Venice AI: su API REST requiere créditos API de pago (los límites gratuitos web no incluyen API). Admite safe_mode=false y modelos sin censura.",
                    style = MaterialTheme.typography.labelSmall,
                    color = kuro.textSecondary
                )
                Text(
                    text = "• Sogni AI: ofrece 400 Spark gratuitos/mes en modelos limitados vía SDK WebSocket / flujos SSE (no una REST síncrona fija); los modelos NSFW completos requieren Spark de pago o Sogni Unlimited. Puedes abrir app.sogni.ai con «URL Web» o conectar un endpoint personalizado.",
                    style = MaterialTheme.typography.labelSmall,
                    color = kuro.textSecondary
                )
            }
        }
    }

    editingProfile?.let { profileToEdit ->
        ProviderEditorDialog(
            initialProfile = profileToEdit,
            existingKeyHint = state.keyHintsByProviderId[profileToEdit.id].orEmpty(),
            isTesting = state.testingProviderId == profileToEdit.id,
            isFetchingModels = state.fetchingModelsProviderId == profileToEdit.id,
            onDismiss = { editingProfile = null },
            onSave = { updated, newKey, clearKey ->
                val err = onSaveProvider(updated, newKey, clearKey)
                if (err == null) {
                    editingProfile = null
                }
                err
            },
            onTest = { updated, pendingKey -> onTestConnection(updated, pendingKey) },
            onFetchModels = { updated, pendingKey -> onFetchModels(updated, pendingKey) }
        )
    }
}

@Composable
private fun ProviderProfileCard(
    profile: ImageProviderProfile,
    isActive: Boolean,
    keyHint: String,
    creditInfo: ImageCreditInfo?,
    isTesting: Boolean,
    isFetchingModels: Boolean,
    isCheckingCredits: Boolean,
    onSelect: () -> Unit,
    onToggleEnabled: (Boolean) -> Unit,
    onEdit: () -> Unit,
    onTest: () -> Unit,
    onFetchModels: () -> Unit,
    onCheckCredits: () -> Unit,
    onDelete: () -> Unit
) {
    val kuro = LocalKuroColors.current
    val canDelete = profile.id != IMAGE_PROVIDER_LOCAL_ONNX_ID && profile.id != IMAGE_PROVIDER_PERCHANCE_ID
    val icon = when (profile.kind) {
        ImageProviderKind.LOCAL_ONNX -> Icons.Default.Memory
        ImageProviderKind.PERCHANCE_WEB, ImageProviderKind.CUSTOM_WEB_URL -> Icons.Default.Language
        ImageProviderKind.CUSTOM_REST_API -> Icons.Default.Cloud
    }

    Surface(
        color = kuro.bgCard,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(
                width = if (isActive) 1.25.dp else 0.75.dp,
                color = if (isActive) kuro.accent else kuro.borderSubtle,
                shape = RoundedCornerShape(14.dp)
            )
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = if (isActive) kuro.accent else kuro.textSecondary,
                    modifier = Modifier.size(20.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = profile.name,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = kuro.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        Text(
                            text = "· ${profile.kind.shortLabelEs}",
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = KuroMonoFont,
                            color = kuro.accentSecondary,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                    if (profile.endpointUrl.isNotBlank()) {
                        Text(
                            text = profile.endpointUrl,
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = KuroMonoFont,
                            color = kuro.textMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Switch(
                    checked = profile.enabled,
                    onCheckedChange = onToggleEnabled
                )
            }

            if (profile.pricingNote.isNotBlank()) {
                Text(
                    text = profile.pricingNote,
                    style = MaterialTheme.typography.labelSmall,
                    color = kuro.textSecondary
                )
            }

            // Key / Model / Credits summary row
            if (profile.kind == ImageProviderKind.CUSTOM_REST_API) {
                val keyStatus = when {
                    keyHint.isNotBlank() -> "API Key: $keyHint"
                    profile.allowAnonymousFallbackKey.isNotBlank() -> "Sin clave propia (usa modo anónimo público)"
                    profile.authMode == ImageProviderAuthMode.NONE -> "Sin autenticación requerida"
                    else -> "API Key pendiente de configurar"
                }
                Text(
                    text = buildString {
                        append(keyStatus)
                        if (profile.modelId.isNotBlank()) append(" · Modelo: ${profile.modelId}")
                        if (profile.supportsNsfwToggle) append(" · Admite NSFW")
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = if (profile.requiresApiKey && keyHint.isBlank()) kuro.warning else kuro.textMuted
                )
            }

            creditInfo?.let { info ->
                if (info.balanceLabel.isNotBlank() || !info.errorMessage.isNullOrBlank()) {
                    Text(
                        text = info.errorMessage ?: "Créditos / saldo: ${info.balanceLabel}",
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = KuroMonoFont,
                        color = if (info.errorMessage != null) kuro.danger else kuro.success,
                        fontWeight = FontWeight.Medium
                    )
                }
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
            ) {
                Button(
                    onClick = onSelect,
                    enabled = profile.enabled,
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (isActive) kuro.success else kuro.accent
                    ),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    if (isActive) {
                        Icon(Icons.Default.CheckCircle, null, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(4.dp))
                    }
                    Text(if (isActive) "Activo" else "Usar este", fontSize = 12.sp, maxLines = 1, softWrap = false)
                }

                if (profile.kind != ImageProviderKind.LOCAL_ONNX) {
                    OutlinedButton(
                        onClick = onEdit,
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Icon(Icons.Default.Edit, null, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Configurar", fontSize = 12.sp, maxLines = 1, softWrap = false)
                    }
                }

                if (profile.kind == ImageProviderKind.CUSTOM_REST_API) {
                    OutlinedButton(
                        onClick = onTest,
                        enabled = !isTesting,
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        if (isTesting) {
                            CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(13.dp))
                        } else {
                            Icon(Icons.Default.Sync, null, modifier = Modifier.size(15.dp))
                        }
                        Spacer(Modifier.width(4.dp))
                        Text("Probar", fontSize = 12.sp, maxLines = 1, softWrap = false)
                    }

                    if (profile.modelsEndpointUrl.isNotBlank()) {
                        OutlinedButton(
                            onClick = onFetchModels,
                            enabled = !isFetchingModels,
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            if (isFetchingModels) {
                                CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(13.dp))
                            } else {
                                Icon(Icons.Default.Refresh, null, modifier = Modifier.size(15.dp))
                            }
                            Spacer(Modifier.width(4.dp))
                            Text("Modelos", fontSize = 12.sp, maxLines = 1, softWrap = false)
                        }
                    }

                    if (profile.creditsEndpointUrl.isNotBlank()) {
                        OutlinedButton(
                            onClick = onCheckCredits,
                            enabled = !isCheckingCredits,
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            if (isCheckingCredits) {
                                CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(13.dp))
                            } else {
                                Icon(Icons.Default.Key, null, modifier = Modifier.size(15.dp))
                            }
                            Spacer(Modifier.width(4.dp))
                            Text("Créditos", fontSize = 12.sp, maxLines = 1, softWrap = false)
                        }
                    }
                }

                if (canDelete) {
                    IconButton(onClick = onDelete) {
                        Icon(Icons.Default.DeleteOutline, contentDescription = "Eliminar proveedor", tint = kuro.danger)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ProviderEditorDialog(
    initialProfile: ImageProviderProfile,
    existingKeyHint: String,
    isTesting: Boolean,
    isFetchingModels: Boolean,
    onDismiss: () -> Unit,
    onSave: (profile: ImageProviderProfile, newApiKeyOrNull: String?, clearApiKey: Boolean) -> String?,
    onTest: (ImageProviderProfile, String?) -> Unit,
    onFetchModels: (ImageProviderProfile, String?) -> Unit
) {
    val kuro = LocalKuroColors.current
    var name by remember(initialProfile.id) { mutableStateOf(initialProfile.name) }
    var endpointUrl by remember(initialProfile.id) { mutableStateOf(initialProfile.endpointUrl) }
    var pollEndpoint by remember(initialProfile.id) { mutableStateOf(initialProfile.pollEndpointTemplate) }
    var modelsEndpoint by remember(initialProfile.id) { mutableStateOf(initialProfile.modelsEndpointUrl) }
    var creditsEndpoint by remember(initialProfile.id) { mutableStateOf(initialProfile.creditsEndpointUrl) }
    var httpMethod by remember(initialProfile.id) { mutableStateOf(initialProfile.httpMethod) }
    var authMode by remember(initialProfile.id) { mutableStateOf(initialProfile.authMode) }
    var authHeaderName by remember(initialProfile.id) { mutableStateOf(initialProfile.authHeaderName) }
    var authQueryParam by remember(initialProfile.id) { mutableStateOf(initialProfile.authQueryParamName) }
    var apiKeyInput by remember(initialProfile.id) { mutableStateOf("") }
    var showApiKey by remember { mutableStateOf(false) }
    var clearSavedKey by remember { mutableStateOf(false) }
    var extraHeadersJson by remember(initialProfile.id) { mutableStateOf(initialProfile.extraHeadersJson) }
    var bodyTemplateJson by remember(initialProfile.id) { mutableStateOf(initialProfile.bodyTemplateJson) }
    var responseFormat by remember(initialProfile.id) { mutableStateOf(initialProfile.responseFormat) }
    var imageJsonPath by remember(initialProfile.id) { mutableStateOf(initialProfile.imageJsonPath) }
    var jobIdJsonPath by remember(initialProfile.id) { mutableStateOf(initialProfile.jobIdJsonPath) }
    var pollStatusJsonPath by remember(initialProfile.id) { mutableStateOf(initialProfile.pollStatusJsonPath) }
    var pollDoneValue by remember(initialProfile.id) { mutableStateOf(initialProfile.pollDoneValue) }
    var pollErrorJsonPath by remember(initialProfile.id) { mutableStateOf(initialProfile.pollErrorJsonPath) }
    var pollImageJsonPath by remember(initialProfile.id) { mutableStateOf(initialProfile.pollImageJsonPath) }
    var creditsJsonPath by remember(initialProfile.id) { mutableStateOf(initialProfile.creditsJsonPath) }
    var modelId by remember(initialProfile.id) { mutableStateOf(initialProfile.modelId) }
    var timeoutSeconds by remember(initialProfile.id) { mutableStateOf(initialProfile.timeoutSeconds.toString()) }
    var supportsNegative by remember(initialProfile.id) { mutableStateOf(initialProfile.supportsNegativePrompt) }
    var supportsSeed by remember(initialProfile.id) { mutableStateOf(initialProfile.supportsSeed) }
    var supportsSteps by remember(initialProfile.id) { mutableStateOf(initialProfile.supportsSteps) }
    var supportsCfg by remember(initialProfile.id) { mutableStateOf(initialProfile.supportsCfg) }
    var supportsNsfw by remember(initialProfile.id) { mutableStateOf(initialProfile.supportsNsfwToggle) }
    var selectedAspects by remember(initialProfile.id) {
        mutableStateOf(initialProfile.supportedAspectRatios.toSet())
    }
    var pricingNote by remember(initialProfile.id) { mutableStateOf(initialProfile.pricingNote) }
    var validationError by remember { mutableStateOf<String?>(null) }

    fun buildCandidate(): ImageProviderProfile = initialProfile.copy(
        name = name,
        endpointUrl = endpointUrl,
        pollEndpointTemplate = pollEndpoint,
        modelsEndpointUrl = modelsEndpoint,
        creditsEndpointUrl = creditsEndpoint,
        httpMethod = httpMethod,
        authMode = authMode,
        authHeaderName = authHeaderName,
        authQueryParamName = authQueryParam,
        extraHeadersJson = extraHeadersJson,
        bodyTemplateJson = bodyTemplateJson,
        responseFormat = responseFormat,
        imageJsonPath = imageJsonPath,
        jobIdJsonPath = jobIdJsonPath,
        pollStatusJsonPath = pollStatusJsonPath,
        pollDoneValue = pollDoneValue,
        pollErrorJsonPath = pollErrorJsonPath,
        pollImageJsonPath = pollImageJsonPath,
        creditsJsonPath = creditsJsonPath,
        modelId = modelId,
        availableModels = if (modelId.isNotBlank() && modelId !in initialProfile.availableModels) {
            (listOf(modelId.trim()) + initialProfile.availableModels).distinct()
        } else initialProfile.availableModels,
        timeoutSeconds = timeoutSeconds.toIntOrNull()?.coerceIn(15, 240) ?: 90,
        supportedAspectRatios = ImageAspectOption.entries.map { it.id }.filter { it in selectedAspects }
            .ifEmpty { listOf(ImageAspectOption.SQUARE.id) },
        supportsNegativePrompt = supportsNegative,
        supportsSeed = supportsSeed,
        supportsSteps = supportsSteps,
        supportsCfg = supportsCfg,
        supportsNsfwToggle = supportsNsfw,
        pricingNote = pricingNote
    )

    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = kuro.accent,
        unfocusedBorderColor = kuro.border,
        focusedTextColor = kuro.textPrimary,
        unfocusedTextColor = kuro.textPrimary,
        focusedLabelColor = kuro.accent,
        unfocusedLabelColor = kuro.textSecondary
    )

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            color = kuro.bgSurface,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 20.dp)
                .heightIn(max = 680.dp)
                .border(0.75.dp, kuro.borderSubtle, RoundedCornerShape(16.dp))
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp)
                ) {
                    Text(
                        text = "Configurar: ${initialProfile.kind.labelEs}",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = kuro.textPrimary,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = "Cerrar", tint = kuro.textSecondary)
                    }
                }
                HorizontalDivider(thickness = 0.75.dp, color = kuro.borderSubtle)

                Column(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState())
                        .padding(16.dp)
                ) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it; validationError = null },
                        label = { Text("Nombre del proveedor") },
                        singleLine = true,
                        colors = fieldColors,
                        modifier = Modifier.fillMaxWidth()
                    )

                    OutlinedTextField(
                        value = endpointUrl,
                        onValueChange = { endpointUrl = it; validationError = null },
                        label = {
                            Text(
                                if (initialProfile.kind == ImageProviderKind.CUSTOM_REST_API) {
                                    "URL del endpoint API"
                                } else {
                                    "URL del sitio web"
                                }
                            )
                        },
                        singleLine = true,
                        colors = fieldColors,
                        modifier = Modifier.fillMaxWidth()
                    )

                    if (initialProfile.kind == ImageProviderKind.CUSTOM_REST_API) {
                        // Method selector
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text("Método HTTP:", style = MaterialTheme.typography.labelMedium, color = kuro.textSecondary)
                            listOf("POST", "GET").forEach { m ->
                                KuroHairlineChip(
                                    label = m,
                                    selected = httpMethod.equals(m, ignoreCase = true),
                                    onClick = { httpMethod = m }
                                )
                            }
                        }

                        // Auth mode
                        Text("Autenticación", style = MaterialTheme.typography.labelMedium, color = kuro.textSecondary)
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            ImageProviderAuthMode.entries.forEach { mode ->
                                KuroHairlineChip(
                                    label = mode.labelEs,
                                    selected = authMode == mode,
                                    onClick = { authMode = mode }
                                )
                            }
                        }

                        if (authMode == ImageProviderAuthMode.HEADER_KEY) {
                            OutlinedTextField(
                                value = authHeaderName,
                                onValueChange = { authHeaderName = it },
                                label = { Text("Nombre de cabecera (ej. apikey, X-API-Key)") },
                                singleLine = true,
                                colors = fieldColors,
                                modifier = Modifier.fillMaxWidth()
                            )
                        } else if (authMode == ImageProviderAuthMode.QUERY_PARAM) {
                            OutlinedTextField(
                                value = authQueryParam,
                                onValueChange = { authQueryParam = it },
                                label = { Text("Nombre del parámetro URL (ej. apikey)") },
                                singleLine = true,
                                colors = fieldColors,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }

                        if (authMode != ImageProviderAuthMode.NONE) {
                            OutlinedTextField(
                                value = apiKeyInput,
                                onValueChange = { apiKeyInput = it; clearSavedKey = false },
                                label = {
                                    Text(
                                        if (existingKeyHint.isNotBlank() && !clearSavedKey) {
                                            "API Key (guardada: $existingKeyHint — deja vacío para conservar)"
                                        } else {
                                            "API Key (se cifra en AndroidKeyStore)"
                                        }
                                    )
                                },
                                visualTransformation = if (showApiKey) VisualTransformation.None else PasswordVisualTransformation(),
                                trailingIcon = {
                                    Row {
                                        TextButton(onClick = { showApiKey = !showApiKey }) {
                                            Text(if (showApiKey) "Ocultar" else "Ver", fontSize = 11.sp)
                                        }
                                        if (existingKeyHint.isNotBlank() && !clearSavedKey) {
                                            TextButton(onClick = { clearSavedKey = true; apiKeyInput = "" }) {
                                                Text("Borrar", color = kuro.danger, fontSize = 11.sp)
                                            }
                                        }
                                    }
                                },
                                singleLine = true,
                                colors = fieldColors,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }

                        OutlinedTextField(
                            value = modelId,
                            onValueChange = { modelId = it },
                            label = { Text("Modelo por defecto (opcional)") },
                            singleLine = true,
                            colors = fieldColors,
                            modifier = Modifier.fillMaxWidth()
                        )

                        if (initialProfile.availableModels.isNotEmpty()) {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                initialProfile.availableModels.take(12).forEach { m ->
                                    KuroHairlineChip(
                                        label = m,
                                        selected = modelId == m,
                                        onClick = { modelId = m }
                                    )
                                }
                            }
                        }

                        OutlinedTextField(
                            value = extraHeadersJson,
                            onValueChange = { extraHeadersJson = it },
                            label = { Text("Headers adicionales JSON (opcional)") },
                            placeholder = { Text("{\"Client-Agent\":\"MiApp:1.0\"}") },
                            minLines = 1,
                            maxLines = 3,
                            colors = fieldColors,
                            modifier = Modifier.fillMaxWidth()
                        )

                        if (httpMethod.equals("POST", ignoreCase = true)) {
                            OutlinedTextField(
                                value = bodyTemplateJson,
                                onValueChange = { bodyTemplateJson = it },
                                label = { Text("Plantilla JSON del cuerpo") },
                                minLines = 4,
                                maxLines = 8,
                                colors = fieldColors,
                                modifier = Modifier.fillMaxWidth()
                            )
                            Text(
                                text = "Variables: {{prompt}}, {{prompt_json}}, {{negative_prompt_json}}, {{model}}, {{width}}, {{height}}, {{steps}}, {{cfg}}, {{seed}}, {{count}}, {{style}}, {{aspect_ratio}}, {{nsfw}}, {{censor_nsfw}}",
                                style = MaterialTheme.typography.labelSmall,
                                color = kuro.textMuted
                            )
                        }

                        Text("Formato de respuesta", style = MaterialTheme.typography.labelMedium, color = kuro.textSecondary)
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            ImageResponseFormat.entries.forEach { fmt ->
                                KuroHairlineChip(
                                    label = fmt.labelEs,
                                    selected = responseFormat == fmt,
                                    onClick = { responseFormat = fmt }
                                )
                            }
                        }

                        if (responseFormat != ImageResponseFormat.DIRECT_BINARY) {
                            OutlinedTextField(
                                value = imageJsonPath,
                                onValueChange = { imageJsonPath = it },
                                label = { Text("Ruta JSON de imagen (ej. data[*].url o images[*])") },
                                singleLine = true,
                                colors = fieldColors,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }

                        if (responseFormat == ImageResponseFormat.ASYNC_JOB_POLL) {
                            OutlinedTextField(
                                value = pollEndpoint,
                                onValueChange = { pollEndpoint = it },
                                label = { Text("URL de consulta asíncrona con {{job_id}}") },
                                singleLine = true,
                                colors = fieldColors,
                                modifier = Modifier.fillMaxWidth()
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedTextField(
                                    value = jobIdJsonPath,
                                    onValueChange = { jobIdJsonPath = it },
                                    label = { Text("Ruta JSON del ID") },
                                    singleLine = true,
                                    colors = fieldColors,
                                    modifier = Modifier.weight(1f)
                                )
                                OutlinedTextField(
                                    value = pollStatusJsonPath,
                                    onValueChange = { pollStatusJsonPath = it },
                                    label = { Text("Ruta estado") },
                                    singleLine = true,
                                    colors = fieldColors,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedTextField(
                                    value = pollDoneValue,
                                    onValueChange = { pollDoneValue = it },
                                    label = { Text("Valor completado") },
                                    singleLine = true,
                                    colors = fieldColors,
                                    modifier = Modifier.weight(1f)
                                )
                                OutlinedTextField(
                                    value = pollImageJsonPath,
                                    onValueChange = { pollImageJsonPath = it },
                                    label = { Text("Ruta imagen al terminar") },
                                    singleLine = true,
                                    colors = fieldColors,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = modelsEndpoint,
                                onValueChange = { modelsEndpoint = it },
                                label = { Text("URL catálogo modelos (opcional)") },
                                singleLine = true,
                                colors = fieldColors,
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedTextField(
                                value = timeoutSeconds,
                                onValueChange = { timeoutSeconds = it.filter(Char::isDigit).take(3) },
                                label = { Text("Timeout (s)") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                singleLine = true,
                                colors = fieldColors,
                                modifier = Modifier.width(104.dp)
                            )
                        }

                        OutlinedTextField(
                            value = creditsEndpoint,
                            onValueChange = { creditsEndpoint = it },
                            label = { Text("URL de consulta de créditos (opcional)") },
                            singleLine = true,
                            colors = fieldColors,
                            modifier = Modifier.fillMaxWidth()
                        )
                        if (creditsEndpoint.isNotBlank()) {
                            OutlinedTextField(
                                value = creditsJsonPath,
                                onValueChange = { creditsJsonPath = it },
                                label = { Text("Ruta JSON de saldo (ej. kudos)") },
                                singleLine = true,
                                colors = fieldColors,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }

                    // Aspect ratios & feature flags
                    Text("Proporciones compatibles", style = MaterialTheme.typography.labelMedium, color = kuro.textSecondary)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        ImageAspectOption.entries.forEach { aspect ->
                            val checked = aspect.id in selectedAspects
                            KuroHairlineChip(
                                label = aspect.label,
                                selected = checked,
                                onClick = {
                                    selectedAspects = if (checked && selectedAspects.size > 1) {
                                        selectedAspects - aspect.id
                                    } else {
                                        selectedAspects + aspect.id
                                    }
                                }
                            )
                        }
                    }

                    if (initialProfile.kind == ImageProviderKind.CUSTOM_REST_API) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Mostrar opción NSFW (ficción adulta permitida)", style = MaterialTheme.typography.labelMedium, color = kuro.textPrimary)
                            Switch(checked = supportsNsfw, onCheckedChange = { supportsNsfw = it })
                        }
                    }

                    OutlinedTextField(
                        value = pricingNote,
                        onValueChange = { pricingNote = it },
                        label = { Text("Nota de precios / condiciones (visible en selector)") },
                        minLines = 1,
                        maxLines = 3,
                        shape = RoundedCornerShape(10.dp),
                        colors = fieldColors,
                        modifier = Modifier.fillMaxWidth()
                    )

                    if (!validationError.isNullOrBlank()) {
                        Text(validationError!!, color = kuro.danger, style = MaterialTheme.typography.bodySmall)
                    }

                    if (initialProfile.kind == ImageProviderKind.CUSTOM_REST_API) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = { onTest(buildCandidate(), apiKeyInput.takeIf { it.isNotBlank() }) },
                                enabled = !isTesting,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(if (isTesting) "Probando…" else "Probar conexión", fontSize = 12.sp, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                            }
                            if (modelsEndpoint.isNotBlank()) {
                                OutlinedButton(
                                    onClick = { onFetchModels(buildCandidate(), apiKeyInput.takeIf { it.isNotBlank() }) },
                                    enabled = !isFetchingModels,
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text(if (isFetchingModels) "Buscando…" else "Cargar modelos", fontSize = 12.sp, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                    }
                }

                HorizontalDivider(thickness = 0.75.dp, color = kuro.borderSubtle)
                Row(
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp)
                ) {
                    TextButton(onClick = onDismiss, shape = RoundedCornerShape(10.dp)) {
                        Text("Cancelar", maxLines = 1, softWrap = false)
                    }
                    Spacer(Modifier.width(8.dp))
                    Button(
                        onClick = {
                            val err = onSave(
                                buildCandidate(),
                                apiKeyInput.takeIf { it.isNotBlank() },
                                clearSavedKey
                            )
                            if (err != null) validationError = err
                        },
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = kuro.accent)
                    ) {
                        Text("Guardar proveedor", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}

@Composable
fun QuickImageProviderPickerDialog(
    state: GenUiState,
    onSelectProvider: (String) -> Unit,
    onSelectProviderModel: (String, String) -> Unit,
    onManageProviders: () -> Unit,
    onDismiss: () -> Unit
) {
    val kuro = LocalKuroColors.current
    val providers = state.providerConfig.normalizedProviders().filter { it.enabled }
    val active = state.providerConfig.resolveActiveProvider()

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(16.dp),
        containerColor = kuro.bgElevated,
        title = { Text("Motor / Proveedor de imágenes", color = kuro.textPrimary) },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                providers.forEach { p ->
                    val isSelected = p.id == active.id
                    val hint = state.keyHintsByProviderId[p.id].orEmpty()
                    Surface(
                        color = if (isSelected) kuro.accentSubtle else kuro.bgCard,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(
                                width = if (isSelected) 1.25.dp else 0.75.dp,
                                color = if (isSelected) kuro.accent else kuro.borderSubtle,
                                shape = RoundedCornerShape(12.dp)
                            )
                            .clip(RoundedCornerShape(12.dp))
                            .clickable {
                                onSelectProvider(p.id)
                                if (p.availableModels.isEmpty() && p.kind != ImageProviderKind.LOCAL_ONNX) {
                                    onDismiss()
                                }
                            }
                    ) {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier.padding(10.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(p.name, fontWeight = FontWeight.Bold, color = kuro.textPrimary, modifier = Modifier.weight(1f))
                                Text(
                                    text = p.kind.shortLabelEs,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontFamily = KuroMonoFont,
                                    color = kuro.accentSecondary
                                )
                            }
                            if (p.pricingNote.isNotBlank()) {
                                Text(
                                    text = p.pricingNote,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = kuro.textSecondary,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (p.requiresApiKey && hint.isBlank()) {
                                Text(
                                    text = "Requiere configurar API Key en Proveedores",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = kuro.warning
                                )
                            }
                            if (isSelected && p.availableModels.isNotEmpty()) {
                                val currentModel = state.providerConfig.resolveModelFor(p)
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState())
                                ) {
                                    p.availableModels.take(10).forEach { m ->
                                        KuroHairlineChip(
                                            label = m,
                                            selected = currentModel == m,
                                            onClick = { onSelectProviderModel(p.id, m) }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onManageProviders, shape = RoundedCornerShape(10.dp)) {
                Text("Configurar APIs / URLs", maxLines = 1, softWrap = false)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, shape = RoundedCornerShape(10.dp)) {
                Text("Listo", maxLines = 1, softWrap = false)
            }
        }
    )
}
