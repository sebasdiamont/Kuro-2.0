package com.example.ui.aichat

import android.app.Application
import android.content.ContentValues
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.aichat.AI_CHAT_MAX_PERSONAS
import com.example.data.aichat.AI_CHAT_PROVIDER_ON_DEVICE_ID
import com.example.data.aichat.AI_CHAT_ROLE_SYSTEM_IMAGE
import com.example.data.aichat.AiChatApiClient
import com.example.data.aichat.AiChatGeneratedImageMeta
import com.example.data.aichat.AiChatAppearance
import com.example.data.aichat.AiChatBuiltPrompt
import com.example.data.aichat.AiChatCharacter
import com.example.data.aichat.AiChatCharacterOverrides
import com.example.data.aichat.AiChatCompletionResult
import com.example.data.aichat.AiChatConversation
import com.example.data.aichat.AiChatConversationMemory
import com.example.data.aichat.AiChatConversationSummary
import com.example.data.aichat.AiChatCredentialVault
import com.example.data.aichat.AiChatEffectiveConfig
import com.example.data.aichat.AiChatExtraInstructions
import com.example.data.aichat.AiChatGenerationParams
import com.example.data.aichat.AiChatGlobalConfig
import com.example.data.aichat.AiChatLinkImportOutcome
import com.example.data.aichat.AiChatLinkImportResult
import com.example.data.aichat.AiChatLinkImporter
import com.example.data.aichat.AiChatGgufEngine
import com.example.data.aichat.AiChatLocalApiServerStatus
import com.example.data.aichat.AiChatLocalMetrics
import com.example.data.aichat.AiChatLocalModel
import com.example.data.aichat.AiChatLocalModelEngine
import com.example.data.aichat.AiChatLocalModelValidator
import com.example.data.aichat.AiChatLocalOpenAiServer
import com.example.data.aichat.GgufMetadataParser
import com.example.data.aichat.AiChatMemoryConfig
import com.example.data.aichat.AiChatMessage
import com.example.data.aichat.AiChatPromptBuilder
import com.example.data.aichat.AiChatPromptControlConfig
import com.example.data.aichat.AiChatPromptInspection
import com.example.data.aichat.AiChatPromptMessage
import com.example.data.aichat.AiChatProviderFormat
import com.example.data.aichat.AiChatProviderProfile
import com.example.data.aichat.AiChatProxyConfig
import com.example.data.aichat.AiChatRepoDownloadState
import com.example.data.aichat.AiChatRepoDownloadStatus
import com.example.data.aichat.AiChatStore
import com.example.data.aichat.AiChatThinkingLevel
import com.example.data.aichat.AiChatUncensoredRepoModel
import com.example.data.aichat.AiChatUrlValidator
import com.example.data.aichat.AiChatUserPersona
import com.example.data.aichat.DEFAULT_AI_CHAT_PROVIDERS
import com.example.data.gen.ChatImageCleanupTarget
import com.example.data.gen.GeneratedImageRecord
import com.example.data.gen.GeneratedImageStore
import com.example.data.model.TranslationApiFormat
import com.example.data.model.TranslationProviderProfile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.Call
import java.io.File
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

data class AiChatStreamingState(
    val conversationId: String,
    val partialText: String = "",
    val startedAtMs: Long = System.currentTimeMillis()
)

data class AiChatModelImportState(
    val fileName: String,
    val copiedBytes: Long = 0L,
    val totalBytes: Long = 0L
) {
    val fraction: Float?
        get() = if (totalBytes > 0L) (copiedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else null
}

data class AiChatMessageTranslation(
    val originalContent: String,
    val translatedText: String = "",
    val targetLang: String = "Español",
    val modelKey: String = "",
    val isLoading: Boolean = false,
    val error: String? = null,
    val isVisible: Boolean = true
)

data class AiChatUiState(
    val isLoaded: Boolean = false,
    val globalConfig: AiChatGlobalConfig = AiChatGlobalConfig(),
    val characters: List<AiChatCharacter> = emptyList(),
    val activeCharacterId: String? = null,
    val conversationSummaries: List<AiChatConversationSummary> = emptyList(),
    val activeConversation: AiChatConversation? = null,
    val streamingByConversation: Map<String, AiChatStreamingState> = emptyMap(),
    val translationsByMessageId: Map<String, AiChatMessageTranslation> = emptyMap(),
    val isSummarizing: Boolean = false,
    val isTestingConnection: Boolean = false,
    val showImportCharacterSheet: Boolean = false,
    val isImportingFromLink: Boolean = false,
    val importProgressMessage: String? = null,
    val pendingLinkVerificationUrl: String? = null,
    val pendingLinkVerificationReason: String? = null,
    val modelImportState: AiChatModelImportState? = null,
    val repoDownloads: Map<String, AiChatRepoDownloadState> = emptyMap(),
    val loadedLocalModelId: String? = null,
    val loadedLocalBackendLabel: String = "",
    val isLoadingLocalModel: Boolean = false,
    val localMetrics: AiChatLocalMetrics = AiChatLocalMetrics(),
    val localApiServerStatus: AiChatLocalApiServerStatus = AiChatLocalApiServerStatus(),
    val keyHintsByProviderId: Map<String, String> = emptyMap(),
    val hasProxyPassword: Boolean = false,
    val storageBytes: Long = 0L,
    val lastPromptInspection: AiChatPromptInspection? = null,
    val statusMessage: String? = null,
    val errorMessage: String? = null
) {
    val activeCharacter: AiChatCharacter?
        get() = characters.firstOrNull { it.id == activeCharacterId }

    val activePersona: AiChatUserPersona?
        get() = globalConfig.resolvePersonaFor(activeConversation)

    val effectiveUserName: String
        get() = globalConfig.resolveEffectiveUserName(activeConversation)

    val effectiveConfig: AiChatEffectiveConfig
        get() = AiChatPromptBuilder.resolveEffectiveConfig(globalConfig, activeCharacter)

    val activeStreaming: AiChatStreamingState?
        get() = activeConversation?.id?.let { streamingByConversation[it] }

    val isActiveConversationGenerating: Boolean
        get() = activeStreaming != null

    val isUsingLocalPrivateModel: Boolean
        get() = effectiveConfig.provider.format == AiChatProviderFormat.LOCAL_PRIVATE_MODEL

    val activeLocalModel: AiChatLocalModel?
        get() = if (isUsingLocalPrivateModel) {
            globalConfig.localModels.firstOrNull { it.id == effectiveConfig.modelId }
        } else null

    val activeLocalModelMissing: Boolean
        get() = isUsingLocalPrivateModel && activeLocalModel == null

    val activeProviderMissingKey: Boolean
        get() = effectiveConfig.provider.requiresApiKey &&
            keyHintsByProviderId[effectiveConfig.provider.id].isNullOrBlank()

    val activeProviderMissingUrl: Boolean
        get() = effectiveConfig.provider.requiresBaseUrl && effectiveConfig.provider.baseUrl.isBlank()

    val activeProviderMissingModel: Boolean
        get() = effectiveConfig.provider.requiresManualModelId && effectiveConfig.modelId.isBlank()

    val activeChatModelDisplayLabel: String
        get() = if (effectiveConfig.provider.format == AiChatProviderFormat.LOCAL_PRIVATE_MODEL) {
            activeLocalModel?.displayName ?: "Local privado"
        } else {
            effectiveConfig.modelId.ifBlank { effectiveConfig.provider.format.shortLabelEs }
        }

    val activeTranslationModelDisplayLabel: String
        get() = if (effectiveConfig.translationProvider.format == AiChatProviderFormat.LOCAL_PRIVATE_MODEL) {
            globalConfig.localModels.firstOrNull { it.id == effectiveConfig.translationModelId }?.displayName
                ?: "Local privado"
        } else {
            effectiveConfig.translationModelId.ifBlank { effectiveConfig.translationProvider.format.shortLabelEs }
        }

    fun summariesForCharacter(characterId: String): List<AiChatConversationSummary> =
        conversationSummaries.filter { it.characterId == characterId }

    fun inspectPrompt(draftMessage: String? = null): AiChatPromptInspection? {
        val ch = activeCharacter ?: return null
        val conv = activeConversation ?: return null
        return AiChatPromptBuilder.inspectAndBuildRequest(
            character = ch,
            conversation = conv,
            effective = effectiveConfig,
            userName = effectiveUserName,
            activePersona = activePersona,
            promptControl = globalConfig.promptControl,
            localModel = activeLocalModel,
            draftMessage = draftMessage
        )
    }
}

/**
 * Activity-scoped state controller for the AI Chat module.
 * In-flight streaming jobs and OkHttp calls are keyed per conversation ID so
 * opening the drawer, editing settings, or switching to another conversation/tab
 * never cancels or loses an ongoing reply.
 */
class AiChatViewModel(application: Application) : AndroidViewModel(application) {

    private val store = AiChatStore(application)
    private val vault = AiChatCredentialVault(application)

    private val _uiState = MutableStateFlow(AiChatUiState())
    val uiState: StateFlow<AiChatUiState> = _uiState.asStateFlow()

    private val activeJobs = ConcurrentHashMap<String, Job>()
    private val activeCalls = ConcurrentHashMap<String, Call>()
    private val activeTranslationJobs = ConcurrentHashMap<String, Job>()
    private val repoDownloadJobs = ConcurrentHashMap<String, Job>()
    private val repoDownloadCalls = ConcurrentHashMap<String, Call>()
    private var modelImportJob: Job? = null

    init {
        viewModelScope.launch {
            loadInitialState()
        }
        viewModelScope.launch {
            AiChatLocalModelEngine.loadedModelId.collect { id ->
                _uiState.update { it.copy(loadedLocalModelId = id) }
            }
        }
        viewModelScope.launch {
            AiChatLocalModelEngine.loadedBackendLabel.collect { label ->
                _uiState.update { it.copy(loadedLocalBackendLabel = label) }
            }
        }
        viewModelScope.launch {
            AiChatLocalModelEngine.isLoadingModel.collect { loading ->
                _uiState.update { it.copy(isLoadingLocalModel = loading) }
            }
        }
        viewModelScope.launch {
            AiChatLocalModelEngine.metrics.collect { m ->
                _uiState.update { it.copy(localMetrics = m) }
            }
        }
        viewModelScope.launch {
            AiChatLocalOpenAiServer.status.collect { st ->
                _uiState.update { it.copy(localApiServerStatus = st) }
            }
        }
    }

    private suspend fun loadInitialState() {
        val rawConfig = store.loadConfig()
        val config = if (rawConfig.providers.isEmpty()) {
            rawConfig.copy(providers = DEFAULT_AI_CHAT_PROVIDERS)
        } else {
            rawConfig
        }
        val rawCharacters = store.loadCharacters(seedIfFirstLaunch = true)
        val characters = if (rawCharacters.any { it.overrides.hasAnyOverride }) {
            rawCharacters.map {
                if (it.overrides.hasAnyOverride) it.copy(overrides = AiChatCharacterOverrides()) else it
            }.also { store.saveCharacters(it) }
        } else {
            rawCharacters
        }
        var summaries = store.loadConversationIndex()

        val activeChar = characters.firstOrNull { it.id == config.activeCharacterId }
            ?: characters.firstOrNull()

        var activeConv: AiChatConversation? = null
        var updatedConfig = config
        if (activeChar != null) {
            val savedConvId = config.activeConversationByCharacter[activeChar.id]
            val existingConv = savedConvId?.let { store.loadConversation(it) }
                ?: summaries.firstOrNull { it.characterId == activeChar.id }?.let { store.loadConversation(it.id) }
            val resolvedConv = if (existingConv == null) {
                val created = buildNewConversation(activeChar, config.resolveEffectiveUserName(null))
                summaries = store.saveConversation(created)
                created
            } else {
                existingConv
            }
            activeConv = resolvedConv
            updatedConfig = config.copy(
                activeCharacterId = activeChar.id,
                activeConversationByCharacter = config.activeConversationByCharacter + (activeChar.id to resolvedConv.id)
            )
            if (updatedConfig != rawConfig) {
                store.saveConfig(updatedConfig)
            }
        }

        val hints = computeKeyHints(updatedConfig.normalizedProviders())
        val bytes = store.estimateStorageBytes()

        val previousCrashModel = runCatching {
            AiChatGgufEngine.consumePreviousNativeCrash(getApplication())
        }.getOrNull()
        val crashDiagnostic = previousCrashModel?.let { crashedLabel ->
            "El cierre anterior ocurrió al cargar «$crashedLabel». Suele deberse a memoria RAM insuficiente, descarga incompleta o una arquitectura no compatible con esta versión de llama.cpp (prueba Gemma 2 2B, Llama 3.2 1B o Qwen 2.5 1.5B)."
        }

        _uiState.value = AiChatUiState(
            isLoaded = true,
            globalConfig = updatedConfig,
            characters = characters,
            activeCharacterId = activeChar?.id,
            conversationSummaries = summaries,
            activeConversation = activeConv,
            keyHintsByProviderId = hints,
            hasProxyPassword = vault.hasProxyPassword(),
            storageBytes = bytes,
            errorMessage = crashDiagnostic
        )
        if (updatedConfig.localApiServerEnabled) {
            AiChatLocalOpenAiServer.start(
                context = getApplication(),
                port = updatedConfig.localApiServerPort,
                apiToken = updatedConfig.localApiServerToken,
                modelsProvider = { _uiState.value.globalConfig.localModels },
                activeModelIdProvider = {
                    val cfg = _uiState.value.globalConfig
                    if (cfg.defaultProviderId == AI_CHAT_PROVIDER_ON_DEVICE_ID) cfg.defaultModelId else null
                }
            )
        }
    }

    private fun computeKeyHints(providers: List<AiChatProviderProfile>): Map<String, String> {
        val out = linkedMapOf<String, String>()
        providers.forEach { p ->
            val hint = vault.getMaskedHint(p.id)
            if (hint.isNotBlank()) out[p.id] = hint
        }
        return out
    }

    fun clearBanners() {
        _uiState.update { it.copy(statusMessage = null, errorMessage = null) }
    }

    private fun showStatus(msg: String) {
        _uiState.update { it.copy(statusMessage = msg, errorMessage = null) }
    }

    private fun showError(msg: String) {
        _uiState.update { it.copy(errorMessage = msg, statusMessage = null) }
    }

    // -------------------------------------------------------------------------
    // Characters
    // -------------------------------------------------------------------------

    fun selectCharacter(characterId: String) {
        val state = _uiState.value
        val target = state.characters.firstOrNull { it.id == characterId } ?: return
        if (state.activeCharacterId == characterId && state.activeConversation?.characterId == characterId) return

        viewModelScope.launch {
            val savedConvId = state.globalConfig.activeConversationByCharacter[characterId]
            var summaries = state.conversationSummaries
            val loadedConv = savedConvId?.let { store.loadConversation(it) }
                ?: summaries.firstOrNull { it.characterId == characterId }?.let { store.loadConversation(it.id) }
            val resolvedConv = if (loadedConv == null) {
                val created = buildNewConversation(target, state.globalConfig.userDisplayName)
                summaries = store.saveConversation(created)
                created
            } else {
                loadedConv
            }
            val newConfig = state.globalConfig.copy(
                activeCharacterId = characterId,
                activeConversationByCharacter = state.globalConfig.activeConversationByCharacter + (characterId to resolvedConv.id)
            )
            store.saveConfig(newConfig)
            _uiState.update {
                it.copy(
                    globalConfig = newConfig,
                    activeCharacterId = characterId,
                    conversationSummaries = summaries,
                    activeConversation = resolvedConv,
                    errorMessage = null
                )
            }
        }
    }

    fun saveCharacter(character: AiChatCharacter, pendingAvatarUri: Uri? = null, removeAvatar: Boolean = false) {
        val trimmedName = character.name.trim()
        if (trimmedName.isEmpty()) {
            showError("El personaje necesita un nombre.")
            return
        }
        viewModelScope.launch {
            val state = _uiState.value
            val now = System.currentTimeMillis()
            val existing = state.characters.firstOrNull { it.id == character.id }
            val isNew = existing == null

            var avatarPath = if (removeAvatar) null else character.avatarPath
            if (pendingAvatarUri != null) {
                val copied = store.copyPickedMedia(pendingAvatarUri, "avatar")
                copied.onSuccess { avatarPath = it }
                    .onFailure {
                        showError(it.message ?: "No se pudo guardar el avatar.")
                        return@launch
                    }
            }

            val cleanAlts = character.alternateGreetings.filter { it.isNotBlank() && it != character.firstMessage }
            val finalChar = character.copy(
                id = if (isNew) newId("char") else character.id,
                name = trimmedName,
                avatarPath = avatarPath,
                description = character.description,
                personality = character.personality,
                behaviorInstructions = character.behaviorInstructions,
                scenario = character.scenario,
                firstMessage = character.firstMessage,
                alternateGreetings = cleanAlts,
                exampleDialogues = character.exampleDialogues,
                extraModelInstructions = character.extraModelInstructions,
                createdAtMs = existing?.createdAtMs ?: now,
                updatedAtMs = now
            )

            val updatedChars = if (isNew) {
                state.characters + finalChar
            } else {
                state.characters.map { if (it.id == finalChar.id) finalChar else it }
            }
            store.saveCharacters(updatedChars)

            var summaries = state.conversationSummaries
            var activeConv = state.activeConversation
            var activeCharId = state.activeCharacterId
            var newConfig = state.globalConfig

            if (isNew) {
                val createdConv = buildNewConversation(finalChar, state.globalConfig.resolveEffectiveUserName(null))
                summaries = store.saveConversation(createdConv)
                activeConv = createdConv
                activeCharId = finalChar.id
                newConfig = newConfig.copy(
                    activeCharacterId = finalChar.id,
                    activeConversationByCharacter = newConfig.activeConversationByCharacter + (finalChar.id to createdConv.id)
                )
                store.saveConfig(newConfig)
            } else if (activeConv != null && activeConv.characterId == finalChar.id) {
                val greetings = finalChar.allGreetings()
                val firstMsg = activeConv.messages.firstOrNull()
                if (firstMsg != null && greetings.isNotEmpty() &&
                    (firstMsg.isGreeting || (firstMsg.role == "assistant" && firstMsg.editedAtMs == null && activeConv.messages.none { it.role == "user" }))
                ) {
                    val idx = firstMsg.activeSwipeIndex.coerceIn(0, greetings.lastIndex)
                    val syncedFirst = firstMsg.copy(
                        content = greetings[idx],
                        swipes = greetings,
                        activeSwipeIndex = idx,
                        isGreeting = true
                    )
                    val syncedConv = activeConv.copy(
                        messages = listOf(syncedFirst) + activeConv.messages.drop(1)
                    )
                    summaries = store.saveConversation(syncedConv)
                    activeConv = syncedConv
                }
            }

            if (existing?.avatarPath != null && existing.avatarPath != finalChar.avatarPath) {
                store.deleteManagedMediaIfUnused(existing.avatarPath, collectReferencedMedia(updatedChars, newConfig))
            }

            _uiState.update {
                it.copy(
                    characters = updatedChars,
                    conversationSummaries = summaries,
                    activeConversation = activeConv,
                    activeCharacterId = activeCharId,
                    globalConfig = newConfig,
                    storageBytes = store.estimateStorageBytes(),
                    statusMessage = if (isNew) "Personaje «${finalChar.name}» creado." else "Personaje actualizado.",
                    errorMessage = null
                )
            }
        }
    }

    fun deleteCharacter(characterId: String) {
        viewModelScope.launch {
            val state = _uiState.value
            val target = state.characters.firstOrNull { it.id == characterId } ?: return@launch

            // Cancel any in-flight stream belonging to this character's conversations.
            state.conversationSummaries
                .filter { it.characterId == characterId }
                .forEach { stopGeneration(it.id) }

            val remainingChars = state.characters.filterNot { it.id == characterId }
            store.saveCharacters(remainingChars)
            val targets = state.conversationSummaries
                .filter { it.characterId == characterId }
                .flatMap { sum ->
                    store.loadConversation(sum.id)?.messages.orEmpty().mapNotNull { it.toCleanupTarget() }
                }
            var summaries = store.deleteConversationsForCharacter(characterId)
            GeneratedImageStore.deleteRecordsMatchingChatImages(getApplication(), targets)

            val nextChar = if (state.activeCharacterId == characterId) {
                remainingChars.firstOrNull()
            } else {
                remainingChars.firstOrNull { it.id == state.activeCharacterId }
            }

            var nextConv: AiChatConversation? = if (state.activeCharacterId == characterId) null else state.activeConversation
            if (state.activeCharacterId == characterId && nextChar != null) {
                val savedId = state.globalConfig.activeConversationByCharacter[nextChar.id]
                val existingNext = savedId?.let { store.loadConversation(it) }
                    ?: summaries.firstOrNull { it.characterId == nextChar.id }?.let { store.loadConversation(it.id) }
                nextConv = if (existingNext == null) {
                    val created = buildNewConversation(nextChar, state.globalConfig.userDisplayName)
                    summaries = store.saveConversation(created)
                    created
                } else {
                    existingNext
                }
            }

            val finalNextConv = nextConv
            val updatedMap = state.globalConfig.activeConversationByCharacter - characterId +
                (if (nextChar != null && finalNextConv != null) mapOf(nextChar.id to finalNextConv.id) else emptyMap())
            val newConfig = state.globalConfig.copy(
                activeCharacterId = nextChar?.id,
                activeConversationByCharacter = updatedMap
            )
            store.saveConfig(newConfig)

            val refs = collectReferencedMedia(remainingChars, newConfig)
            store.deleteManagedMediaIfUnused(target.avatarPath, refs)
            store.deleteManagedMediaIfUnused(target.overrides.appearance?.backgroundImagePath, refs)

            _uiState.update {
                it.copy(
                    characters = remainingChars,
                    conversationSummaries = summaries,
                    activeCharacterId = nextChar?.id,
                    activeConversation = nextConv,
                    globalConfig = newConfig,
                    storageBytes = store.estimateStorageBytes(),
                    statusMessage = "Personaje «${target.name}» eliminado.",
                    errorMessage = null
                )
            }
        }
    }

    fun exportCharacterToUri(character: AiChatCharacter, uri: Uri) {
        viewModelScope.launch {
            val json = store.exportCharacterJson(character)
            store.writeUriText(uri, json)
                .onSuccess { showStatus("Personaje «${character.name}» exportado sin claves API.") }
                .onFailure { showError(it.message ?: "No se pudo exportar el personaje.") }
        }
    }

    fun openImportCharacterSheet() {
        _uiState.update {
            it.copy(
                showImportCharacterSheet = true,
                errorMessage = null,
                statusMessage = null
            )
        }
    }

    fun dismissImportCharacterSheet() {
        _uiState.update {
            it.copy(
                showImportCharacterSheet = false,
                importProgressMessage = null
            )
        }
    }

    fun importCharacterFromUri(uri: Uri) {
        viewModelScope.launch {
            val bytes = store.readUriBytesLimited(uri)
                .getOrElse {
                    showError(it.message ?: "No se pudo leer el archivo.")
                    return@launch
                }
            val displayName = store.queryDisplayName(uri)
            val parsedList = store.parseImportedCharactersJson(bytes, fallbackName = displayName)
                .getOrElse {
                    showError(it.message ?: "El archivo JSON no es válido.")
                    return@launch
                }
            val savedAvatar = if (bytes.size >= 8 && bytes[0] == 0x89.toByte() && bytes[1] == 0x50.toByte()) {
                store.saveImportedAvatarBytes(bytes, "image/png", "avatar")
            } else null
            val finalImported = if (savedAvatar != null) {
                parsedList.mapIndexed { idx, ch -> if (idx == 0) ch.copy(avatarPath = savedAvatar) else ch }
            } else parsedList
            applyImportedCharacters(finalImported)
        }
    }

    fun importCharacterFromRawJson(rawJsonText: String) {
        val clean = rawJsonText.trim()
        if (clean.isEmpty()) {
            showError("Pega un JSON válido para importar.")
            return
        }
        viewModelScope.launch {
            val parsedList = store.parseImportedCharactersJson(clean.toByteArray(Charsets.UTF_8))
                .getOrElse {
                    showError(it.message ?: "El texto pegado no es un JSON de personaje válido.")
                    return@launch
                }
            applyImportedCharacters(parsedList)
        }
    }

    fun importCharacterFromUrl(rawUrl: String) {
        if (_uiState.value.isImportingFromLink) return
        val cleanInput = rawUrl.trim()
        if (cleanInput.isEmpty()) {
            showError("Introduce el enlace de un personaje para importar.")
            return
        }
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isImportingFromLink = true,
                    importProgressMessage = "Conectando con el enlace…",
                    errorMessage = null,
                    statusMessage = null
                )
            }
            val outcome = AiChatLinkImporter.importFromUrlDetailed(
                context = getApplication(),
                rawUrl = cleanInput,
                onProgress = { msg ->
                    _uiState.update { st -> st.copy(importProgressMessage = msg) }
                }
            )
            when (outcome) {
                is AiChatLinkImportOutcome.Success -> {
                    completeLinkImportResult(outcome.result)
                }
                is AiChatLinkImportOutcome.NeedsInteractiveVerification -> {
                    _uiState.update {
                        it.copy(
                            isImportingFromLink = false,
                            importProgressMessage = null,
                            pendingLinkVerificationUrl = outcome.url,
                            pendingLinkVerificationReason = outcome.reason
                        )
                    }
                }
                is AiChatLinkImportOutcome.Failure -> {
                    _uiState.update {
                        it.copy(
                            isImportingFromLink = false,
                            importProgressMessage = null,
                            errorMessage = outcome.message
                        )
                    }
                }
            }
        }
    }

    fun cancelPendingLinkVerification() {
        _uiState.update {
            it.copy(
                pendingLinkVerificationUrl = null,
                pendingLinkVerificationReason = null,
                importProgressMessage = null
            )
        }
    }

    fun completeLinkImportResult(imported: AiChatLinkImportResult) {
        viewModelScope.launch {
            val avatarPath = imported.avatarBytes?.let { bytes ->
                store.saveImportedAvatarBytes(bytes, imported.avatarMimeType, "avatar")
            }
            val finalChars = if (avatarPath != null) {
                imported.characters.mapIndexed { idx, ch -> if (idx == 0) ch.copy(avatarPath = avatarPath) else ch }
            } else {
                imported.characters
            }
            _uiState.update {
                it.copy(
                    isImportingFromLink = false,
                    importProgressMessage = null,
                    pendingLinkVerificationUrl = null,
                    pendingLinkVerificationReason = null
                )
            }
            applyImportedCharacters(finalChars)
        }
    }

    private suspend fun applyImportedCharacters(parsedList: List<AiChatCharacter>) {
        if (parsedList.isEmpty()) {
            showError("No se encontraron personajes válidos para importar.")
            return
        }
        val state = _uiState.value
        val updatedChars = state.characters + parsedList
        store.saveCharacters(updatedChars)

        var summaries = state.conversationSummaries
        var selectedChar = parsedList.first()
        var selectedConv = state.activeConversation
        var convMap = state.globalConfig.activeConversationByCharacter

        parsedList.forEachIndexed { index, importedChar ->
            val conv = buildNewConversation(importedChar, state.globalConfig.resolveEffectiveUserName(null))
            summaries = store.saveConversation(conv)
            convMap = convMap + (importedChar.id to conv.id)
            if (index == 0) {
                selectedChar = importedChar
                selectedConv = conv
            }
        }

        val newConfig = state.globalConfig.copy(
            activeCharacterId = selectedChar.id,
            activeConversationByCharacter = convMap
        )
        store.saveConfig(newConfig)
        val statusText = if (parsedList.size == 1) {
            "Personaje «${selectedChar.name}» importado."
        } else {
            "${parsedList.size} personajes importados («${selectedChar.name}» activo)."
        }
        _uiState.update {
            it.copy(
                characters = updatedChars,
                conversationSummaries = summaries,
                activeCharacterId = selectedChar.id,
                activeConversation = selectedConv,
                globalConfig = newConfig,
                storageBytes = store.estimateStorageBytes(),
                showImportCharacterSheet = false,
                pendingLinkVerificationUrl = null,
                pendingLinkVerificationReason = null,
                importProgressMessage = null,
                statusMessage = statusText,
                errorMessage = null
            )
        }
    }

    // -------------------------------------------------------------------------
    // Conversations
    // -------------------------------------------------------------------------

    fun startNewConversation(characterId: String? = null) {
        val state = _uiState.value
        val targetId = characterId ?: state.activeCharacterId ?: return
        val character = state.characters.firstOrNull { it.id == targetId } ?: return
        viewModelScope.launch {
            val created = buildNewConversation(character, state.globalConfig.userDisplayName)
            val summaries = store.saveConversation(created)
            val newConfig = state.globalConfig.copy(
                activeCharacterId = targetId,
                activeConversationByCharacter = state.globalConfig.activeConversationByCharacter + (targetId to created.id)
            )
            store.saveConfig(newConfig)
            _uiState.update {
                it.copy(
                    globalConfig = newConfig,
                    activeCharacterId = targetId,
                    conversationSummaries = summaries,
                    activeConversation = created,
                    statusMessage = "Nueva conversación iniciada.",
                    errorMessage = null
                )
            }
        }
    }

    fun selectConversation(characterId: String, conversationId: String) {
        val state = _uiState.value
        if (state.activeConversation?.id == conversationId && state.activeCharacterId == characterId) return
        viewModelScope.launch {
            val loaded = store.loadConversation(conversationId) ?: return@launch
            val newConfig = state.globalConfig.copy(
                activeCharacterId = characterId,
                activeConversationByCharacter = state.globalConfig.activeConversationByCharacter + (characterId to conversationId)
            )
            store.saveConfig(newConfig)
            _uiState.update {
                it.copy(
                    globalConfig = newConfig,
                    activeCharacterId = characterId,
                    activeConversation = loaded,
                    errorMessage = null
                )
            }
        }
    }

    fun renameConversation(conversationId: String, newTitle: String) {
        val clean = newTitle.trim().take(80)
        if (clean.isEmpty()) return
        viewModelScope.launch {
            val loaded = if (_uiState.value.activeConversation?.id == conversationId) {
                _uiState.value.activeConversation
            } else {
                store.loadConversation(conversationId)
            } ?: return@launch
            val updated = loaded.copy(title = clean, updatedAtMs = System.currentTimeMillis())
            val summaries = store.saveConversation(updated)
            _uiState.update {
                it.copy(
                    conversationSummaries = summaries,
                    activeConversation = if (it.activeConversation?.id == conversationId) updated else it.activeConversation
                )
            }
        }
    }

    fun deleteConversation(conversationId: String) {
        viewModelScope.launch {
            stopGeneration(conversationId)
            val state = _uiState.value
            val summary = state.conversationSummaries.firstOrNull { it.id == conversationId }
            val loadedConv = if (state.activeConversation?.id == conversationId) {
                state.activeConversation
            } else {
                store.loadConversation(conversationId)
            }
            val targets = loadedConv?.messages.orEmpty().mapNotNull { it.toCleanupTarget() }
            var summaries = store.deleteConversation(conversationId)
            GeneratedImageStore.deleteRecordsMatchingChatImages(getApplication(), targets)
            var activeConv = state.activeConversation
            var newConfig = state.globalConfig

            if (activeConv?.id == conversationId) {
                val charId = summary?.characterId ?: state.activeCharacterId
                val character = state.characters.firstOrNull { it.id == charId }
                val fallback = summaries.firstOrNull { it.characterId == charId }?.let { store.loadConversation(it.id) }
                activeConv = fallback ?: character?.let {
                    val created = buildNewConversation(it, state.globalConfig.userDisplayName)
                    summaries = store.saveConversation(created)
                    created
                }
                val currentActiveConv = activeConv
                if (charId != null) {
                    val updatedMap = if (currentActiveConv != null) {
                        newConfig.activeConversationByCharacter + (charId to currentActiveConv.id)
                    } else {
                        newConfig.activeConversationByCharacter - charId
                    }
                    newConfig = newConfig.copy(activeConversationByCharacter = updatedMap)
                    store.saveConfig(newConfig)
                }
            }

            _uiState.update {
                it.copy(
                    conversationSummaries = summaries,
                    activeConversation = activeConv,
                    globalConfig = newConfig,
                    storageBytes = store.estimateStorageBytes(),
                    statusMessage = "Conversación eliminada."
                )
            }
        }
    }

    fun clearAllConversations() {
        viewModelScope.launch {
            activeJobs.keys.toList().forEach { stopGeneration(it) }
            val state = _uiState.value
            val targets = state.conversationSummaries.flatMap { sum ->
                store.loadConversation(sum.id)?.messages.orEmpty().mapNotNull { it.toCleanupTarget() }
            }
            store.deleteAllConversations()
            GeneratedImageStore.deleteRecordsMatchingChatImages(getApplication(), targets)
            val activeChar = state.activeCharacter
            var summaries = emptyList<AiChatConversationSummary>()
            var activeConv: AiChatConversation? = null
            var newConfig = state.globalConfig.copy(activeConversationByCharacter = emptyMap())
            if (activeChar != null) {
                val created = buildNewConversation(activeChar, state.globalConfig.userDisplayName)
                summaries = store.saveConversation(created)
                activeConv = created
                newConfig = newConfig.copy(activeConversationByCharacter = mapOf(activeChar.id to created.id))
            }
            store.saveConfig(newConfig)
            _uiState.update {
                it.copy(
                    conversationSummaries = summaries,
                    activeConversation = activeConv,
                    globalConfig = newConfig,
                    storageBytes = store.estimateStorageBytes(),
                    statusMessage = "Se eliminó todo el historial de conversaciones."
                )
            }
        }
    }

    // -------------------------------------------------------------------------
    // Messaging & streaming
    // -------------------------------------------------------------------------

    fun sendMessage(rawText: String, allowEmpty: Boolean = false): Boolean {
        val text = rawText.trim()
        val state = _uiState.value
        val character = state.activeCharacter ?: return false
        val conversation = state.activeConversation ?: return false
        if (state.streamingByConversation.containsKey(conversation.id)) return false

        if (text.isEmpty()) {
            if (!allowEmpty) return false
            val lastMsg = conversation.messages.lastOrNull { !it.isImageMessage }
            if (lastMsg?.isError == true) {
                retryFailedTurn(lastMsg.id)
            } else {
                // Empty send triggers a natural reply / continuation without polluting chat with a blank user bubble
                val trailingPrompt = if (lastMsg?.role == "assistant" && !lastMsg.isError && lastMsg.content.isNotBlank()) {
                    "Continúa la respuesta o la escena de forma natural desde el punto exacto donde lo dejaste, manteniendo el mismo tono y estilo."
                } else {
                    null
                }
                launchAssistantGeneration(
                    character = character,
                    baseConversation = conversation,
                    syntheticTrailingUserPrompt = trailingPrompt
                )
            }
            return true
        }

        val now = System.currentTimeMillis()
        val userMsg = AiChatMessage(
            id = newId("msg"),
            role = "user",
            content = text,
            createdAtMs = now
        )
        val shouldAutoTitle = conversation.messages.count { it.role == "user" } == 0
        val autoTitle = if (shouldAutoTitle) {
            text.replace('\n', ' ').replace(Regex("\\s+"), " ").trim().take(42).ifEmpty { conversation.title }
        } else {
            conversation.title
        }
        val cleanedPrevious = if (conversation.messages.lastOrNull()?.isError == true) {
            conversation.messages.dropLast(1)
        } else {
            conversation.messages
        }
        val updatedConv = conversation.copy(
            title = autoTitle,
            updatedAtMs = now,
            messages = cleanedPrevious + userMsg
        )

        // Update UI optimistically so the user sees their message immediately even if disk I/O is slow
        _uiState.update {
            it.copy(
                activeConversation = if (it.activeConversation?.id == updatedConv.id) updatedConv else it.activeConversation,
                errorMessage = null
            )
        }
        viewModelScope.launch {
            val savedSummaries = runCatching { store.saveConversation(updatedConv) }.getOrNull()
            if (savedSummaries != null) {
                _uiState.update {
                    it.copy(conversationSummaries = savedSummaries)
                }
            }
        }
        launchAssistantGeneration(character, updatedConv)
        return true
    }

    fun retryFailedTurn(errorMessageId: String? = null) {
        val state = _uiState.value
        val character = state.activeCharacter ?: return
        val conversation = state.activeConversation ?: return
        if (state.streamingByConversation.containsKey(conversation.id)) return

        val cleanedMessages = if (errorMessageId != null) {
            conversation.messages.filterNot { it.id == errorMessageId }
        } else {
            val lastErrIdx = conversation.messages.indexOfLast { it.isError }
            if (lastErrIdx >= 0) conversation.messages.filterIndexed { i, _ -> i != lastErrIdx } else conversation.messages
        }
        val cleanedConv = conversation.copy(
            updatedAtMs = System.currentTimeMillis(),
            messages = cleanedMessages
        )
        viewModelScope.launch {
            val summaries = store.saveConversation(cleanedConv)
            _uiState.update {
                it.copy(
                    conversationSummaries = summaries,
                    activeConversation = if (it.activeConversation?.id == cleanedConv.id) cleanedConv else it.activeConversation,
                    errorMessage = null
                )
            }
            launchAssistantGeneration(character, cleanedConv)
        }
    }

    fun continueLastAssistantMessage(targetMessageId: String? = null) {
        val state = _uiState.value
        val character = state.activeCharacter ?: return
        val conversation = state.activeConversation ?: return
        if (state.streamingByConversation.containsKey(conversation.id)) return

        val msgs = conversation.messages
        val baseMsgs = if (targetMessageId != null) {
            val idx = msgs.indexOfFirst { it.id == targetMessageId }
            if (idx >= 0) msgs.subList(0, idx + 1) else msgs
        } else {
            msgs.filterNot { it.isError }
        }
        val baseConv = conversation.copy(messages = baseMsgs)
        launchAssistantGeneration(
            character = character,
            baseConversation = baseConv,
            syntheticTrailingUserPrompt = "Continúa exactamente donde terminaste en tu último mensaje, sin repetir lo anterior ni añadir introducciones."
        )
    }

    fun switchMessageSwipe(messageId: String, delta: Int, syncSwipes: List<String>? = null) {
        val state = _uiState.value
        val conversation = state.activeConversation ?: return
        if (state.streamingByConversation.containsKey(conversation.id)) return
        val idx = conversation.messages.indexOfFirst { it.id == messageId }
        if (idx < 0) return
        val msg = conversation.messages[idx]
        val swipes = if (!syncSwipes.isNullOrEmpty()) syncSwipes else msg.resolvedSwipes
        if (swipes.isEmpty()) return
        val currentSwipeIdx = msg.activeSwipeIndex.coerceIn(0, swipes.lastIndex)
        val targetSwipeIdx = (currentSwipeIdx + delta).coerceIn(0, swipes.lastIndex)
        if (targetSwipeIdx == currentSwipeIdx && swipes == msg.swipes && msg.content == swipes[targetSwipeIdx]) return

        val updatedMsg = msg.copy(
            content = swipes[targetSwipeIdx],
            swipes = swipes,
            activeSwipeIndex = targetSwipeIdx,
            isError = false
        )
        val updatedConv = conversation.copy(
            updatedAtMs = System.currentTimeMillis(),
            messages = conversation.messages.mapIndexed { i, m -> if (i == idx) updatedMsg else m }
        )
        viewModelScope.launch {
            activeTranslationJobs.remove(messageId)?.cancel()
            val summaries = store.saveConversation(updatedConv)
            _uiState.update {
                it.copy(
                    conversationSummaries = summaries,
                    activeConversation = if (it.activeConversation?.id == updatedConv.id) updatedConv else it.activeConversation,
                    translationsByMessageId = it.translationsByMessageId - messageId
                )
            }
        }
    }

    fun regenerateLastAssistantMessage(targetMessageId: String? = null) {
        val state = _uiState.value
        val character = state.activeCharacter ?: return
        val conversation = state.activeConversation ?: return
        if (state.streamingByConversation.containsKey(conversation.id)) return

        val msgs = conversation.messages
        val targetIdx = if (targetMessageId != null) {
            msgs.indexOfFirst { it.id == targetMessageId }
        } else {
            msgs.indexOfLast { it.role == "assistant" && !it.isGreeting && !it.isImageMessage }
        }
        if (targetIdx < 0) {
            launchAssistantGeneration(character, conversation)
            return
        }
        val targetMsg = msgs[targetIdx]
        if (targetMsg.isError) {
            retryFailedTurn(targetMsg.id)
            return
        }
        val promptConversation = conversation.copy(
            messages = msgs.subList(0, targetIdx)
        )
        launchAssistantGeneration(
            character = character,
            baseConversation = promptConversation,
            targetSwipeMessageId = targetMsg.id
        )
    }

    fun editMessage(messageId: String, newContent: String) {
        val clean = newContent.trim()
        if (clean.isEmpty()) return
        val conversation = _uiState.value.activeConversation ?: return
        if (_uiState.value.streamingByConversation.containsKey(conversation.id)) return

        val now = System.currentTimeMillis()
        val updated = conversation.copy(
            updatedAtMs = now,
            messages = conversation.messages.map { msg ->
                if (msg.id == messageId) {
                    val updatedSwipes = msg.resolvedSwipes.toMutableList().also { list ->
                        val sIdx = msg.resolvedSwipeIndex
                        if (sIdx in list.indices) list[sIdx] = clean else list.add(clean)
                    }
                    msg.copy(content = clean, swipes = updatedSwipes, editedAtMs = now, isError = false)
                } else {
                    msg
                }
            }
        )
        viewModelScope.launch {
            activeTranslationJobs.remove(messageId)?.cancel()
            val summaries = store.saveConversation(updated)
            _uiState.update {
                it.copy(
                    conversationSummaries = summaries,
                    activeConversation = if (it.activeConversation?.id == updated.id) updated else it.activeConversation,
                    translationsByMessageId = it.translationsByMessageId - messageId
                )
            }
        }
    }

    fun deleteMessage(messageId: String) {
        val conversation = _uiState.value.activeConversation ?: return
        if (_uiState.value.streamingByConversation.containsKey(conversation.id)) return

        val removedMessage = conversation.messages.firstOrNull { it.id == messageId }
        val removedImagePath = removedMessage?.generatedImage?.localFilePath
        val cleanupTarget = removedMessage?.toCleanupTarget()
        val updated = conversation.copy(
            updatedAtMs = System.currentTimeMillis(),
            messages = conversation.messages.filterNot { it.id == messageId }
        )
        viewModelScope.launch {
            activeTranslationJobs.remove(messageId)?.cancel()
            val summaries = store.saveConversation(updated)
            if (!removedImagePath.isNullOrBlank()) {
                store.deleteManagedMediaIfUnused(removedImagePath, emptySet())
            }
            if (cleanupTarget != null) {
                GeneratedImageStore.deleteRecordsMatchingChatImages(getApplication(), listOf(cleanupTarget))
            }
            _uiState.update {
                it.copy(
                    conversationSummaries = summaries,
                    activeConversation = if (it.activeConversation?.id == updated.id) updated else it.activeConversation,
                    translationsByMessageId = it.translationsByMessageId - messageId,
                    storageBytes = store.estimateStorageBytes()
                )
            }
        }
    }

    /**
     * Uses the currently active text conversation AI model ONLY when requested by the image modal
     * to convert a SINGLE selected message into a concise visual image generation prompt.
     * Never mixes unrelated history, memories, or character replies, and never modifies chat state.
     */
    suspend fun interpretMessageAsImagePrompt(
        sourceText: String,
        characterName: String?
    ): Result<String> {
        val cleanSource = sourceText.trim()
        if (cleanSource.isEmpty()) {
            return Result.failure(IllegalArgumentException("El mensaje seleccionado no tiene texto para interpretar."))
        }
        val state = _uiState.value
        val global = state.globalConfig
        val effective = AiChatPromptBuilder.resolveEffectiveConfig(global, state.activeCharacter)
        val systemInstruction = buildString {
            appendLine("Eres un asistente especializado exclusivamente en redactar prompts visuales para generación de imágenes.")
            appendLine("Reglas estrictas:")
            appendLine("- Analiza ÚNICAMENTE el fragmento de mensaje proporcionado por el usuario.")
            appendLine("- NO uses historial previo, memoria ni supongas datos externos.")
            appendLine("- Extrae la escena visual, acción, sujeto(s), vestimenta/apariencia implícita en ese texto, entorno, iluminación y encuadre.")
            appendLine("- Devuelve únicamente el prompt visual final en inglés claro y descriptivo (máximo 70 palabras), en una sola línea, sin comillas ni explicaciones.")
        }
        val userPayload = buildString {
            if (!characterName.isNullOrBlank()) {
                appendLine("Personaje referido (si aparece en el fragmento): $characterName")
            }
            appendLine("ÚNICO MENSAJE A INTERPRETAR:")
            append(cleanSource.take(1800))
        }
        val builtPrompt = AiChatBuiltPrompt(
            systemPrompt = systemInstruction,
            messages = listOf(AiChatPromptMessage(role = "user", content = userPayload)),
            omittedEarlierCount = 0
        )
        val params = effective.generationParams.validatedFor(effective.provider.format).copy(
            temperature = 0.3f,
            maxOutputTokens = 220
        )

        val result = if (effective.provider.format == AiChatProviderFormat.LOCAL_PRIVATE_MODEL) {
            val localModel = global.localModels.firstOrNull { it.id == effective.modelId }
            if (localModel == null) {
                AiChatCompletionResult.Failure("No hay un modelo local de chat seleccionado.")
            } else {
                AiChatLocalModelEngine.generateStream(
                    context = getApplication(),
                    conversationId = "img_prompt_${System.currentTimeMillis()}",
                    model = localModel,
                    prompt = builtPrompt,
                    charName = "VisualPrompt",
                    userName = "Usuario",
                    params = params,
                    stream = false,
                    onDelta = {}
                )
            }
        } else {
            AiChatApiClient.streamOrSendChat(
                context = getApplication(),
                provider = effective.provider,
                modelId = effective.modelId,
                apiKey = vault.getApiKey(effective.provider.id),
                proxyConfig = global.proxy,
                proxyPassword = vault.getProxyPassword(),
                prompt = builtPrompt,
                params = params,
                stream = false,
                onCallCreated = {},
                onDelta = {}
            )
        }

        return when (result) {
            is AiChatCompletionResult.Success -> {
                val cleaned = result.text
                    .replace(Regex("^(Prompt|Visual prompt|Scene):\\s*", RegexOption.IGNORE_CASE), "")
                    .trim()
                    .trim('"')
                if (cleaned.isNotBlank()) Result.success(cleaned)
                else Result.failure(IllegalStateException("La IA devolvió un prompt vacío."))
            }
            is AiChatCompletionResult.Failure -> Result.failure(IllegalStateException(result.message))
            is AiChatCompletionResult.Cancelled -> Result.failure(IllegalStateException("Interpretación cancelada."))
        }
    }

    /**
     * Inserts a confirmed generated image as an independent `system_image` message inside the
     * active conversation. Never assigned under the character's role and NEVER triggers a reply.
     */
    fun insertGeneratedImageMessage(
        record: GeneratedImageRecord,
        aspectRatio: String,
        styleLabel: String,
        sourceKind: String,
        sourceMessageId: String?,
        sourceExcerpt: String,
        interpretedByAi: Boolean
    ) {
        val conversation = _uiState.value.activeConversation ?: return
        viewModelScope.launch {
            val srcFile = GeneratedImageStore.imageFileFor(getApplication(), record)
            val savedPathRes = store.saveChatGeneratedImageFromFile(srcFile, "chatimg")
            savedPathRes.onSuccess { chatImagePath ->
                val now = System.currentTimeMillis()
                val msg = AiChatMessage(
                    id = newId("img"),
                    role = AI_CHAT_ROLE_SYSTEM_IMAGE,
                    content = record.positivePrompt.ifBlank { "Imagen generada" },
                    createdAtMs = now,
                    generatedImage = AiChatGeneratedImageMeta(
                        localFilePath = chatImagePath,
                        providerId = record.providerId,
                        providerName = record.providerName,
                        modelName = record.modelName,
                        positivePrompt = record.positivePrompt,
                        negativePrompt = record.negativePrompt,
                        styleId = record.styleId,
                        styleLabel = styleLabel,
                        aspectRatio = aspectRatio,
                        width = record.width,
                        height = record.height,
                        seed = record.seed,
                        steps = record.steps,
                        guidanceScale = record.guidanceScale,
                        sourceKind = sourceKind,
                        sourceMessageId = sourceMessageId,
                        sourceExcerpt = sourceExcerpt.take(280),
                        interpretedByAi = interpretedByAi,
                        sourceRecordId = record.id
                    )
                )
                val updatedConv = conversation.copy(
                    updatedAtMs = now,
                    messages = conversation.messages + msg
                )
                val summaries = store.saveConversation(updatedConv)
                _uiState.update { cur ->
                    cur.copy(
                        conversationSummaries = summaries,
                        activeConversation = if (cur.activeConversation?.id == updatedConv.id) updatedConv else cur.activeConversation,
                        storageBytes = store.estimateStorageBytes(),
                        statusMessage = "Imagen añadida al chat."
                    )
                }
            }.onFailure { err ->
                showError(err.message ?: "No se pudo guardar la imagen en la conversación.")
            }
        }
    }

    fun exportChatImageToPictures(meta: AiChatGeneratedImageMeta) {
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) {
                runCatching {
                    val srcFile = File(meta.localFilePath)
                    require(srcFile.exists()) { "La imagen ya no está disponible en disco." }
                    val seedPart = meta.seed?.toString() ?: System.currentTimeMillis().toString()
                    val exportName = "Kuro_Chat_${seedPart}_${meta.width}x${meta.height}.png"
                    val app = getApplication<Application>()
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        val values = ContentValues().apply {
                            put(MediaStore.Images.Media.DISPLAY_NAME, exportName)
                            put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                            put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/Kuro Generador IA")
                            put(MediaStore.Images.Media.IS_PENDING, 1)
                        }
                        val resolver = app.contentResolver
                        val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                            ?: throw IllegalStateException("No se pudo crear el archivo en Pictures.")
                        resolver.openOutputStream(uri)?.use { out ->
                            srcFile.inputStream().use { input -> input.copyTo(out) }
                        } ?: throw IllegalStateException("No se pudo escribir la imagen exportada.")
                        values.clear()
                        values.put(MediaStore.Images.Media.IS_PENDING, 0)
                        resolver.update(uri, values, null, null)
                        "Pictures/Kuro Generador IA/$exportName"
                    } else {
                        @Suppress("DEPRECATION")
                        val dir = File(
                            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES),
                            "Kuro Generador IA"
                        ).apply { mkdirs() }
                        val dst = File(dir, exportName)
                        srcFile.copyTo(dst, overwrite = true)
                        dst.absolutePath
                    }
                }
            }
            res.onSuccess { showStatus("Imagen descargada en galería: $it") }
                .onFailure { showError(it.message ?: "No se pudo descargar la imagen.") }
        }
    }

    fun translateMessage(
        messageId: String,
        targetLang: String = "Español",
        forceRetranslate: Boolean = false
    ) {
        val state = _uiState.value
        val conversation = state.activeConversation ?: return
        val character = state.activeCharacter
        val message = conversation.messages.firstOrNull { it.id == messageId } ?: return
        val effectiveUserName = state.globalConfig.resolveEffectiveUserName(conversation)
        val renderedSource = AiChatPromptBuilder.replacePlaceholders(
            message.content,
            character?.name ?: "Asistente",
            effectiveUserName
        ).trim()
        if (renderedSource.isEmpty()) return

        val effective = AiChatPromptBuilder.resolveEffectiveConfig(state.globalConfig, character)
        val txProvider = effective.translationProvider
        val txModelId = effective.translationModelId
        val txModelKey = "${txProvider.id}:$txModelId"

        val existing = state.translationsByMessageId[messageId]
        if (!forceRetranslate &&
            existing != null &&
            existing.translatedText.isNotBlank() &&
            existing.originalContent == renderedSource &&
            existing.targetLang == targetLang &&
            existing.modelKey == txModelKey &&
            existing.error == null &&
            !existing.isLoading
        ) {
            _uiState.update {
                it.copy(
                    translationsByMessageId = it.translationsByMessageId +
                        (messageId to existing.copy(isVisible = !existing.isVisible))
                )
            }
            return
        }

        val global = state.globalConfig
        val apiKey = vault.getApiKey(txProvider.id)
        val proxyPassword = vault.getProxyPassword()

        activeTranslationJobs.remove(messageId)?.cancel()
        val job = viewModelScope.launch {
            _uiState.update { current ->
                current.copy(
                    translationsByMessageId = current.translationsByMessageId + (
                        messageId to AiChatMessageTranslation(
                            originalContent = renderedSource,
                            translatedText = existing?.translatedText.orEmpty(),
                            targetLang = targetLang,
                            modelKey = txModelKey,
                            isLoading = true,
                            isVisible = existing?.isVisible ?: false
                        )
                    )
                )
            }

            val txPrompt = AiChatBuiltPrompt(
                systemPrompt = "Eres un traductor preciso y fiel. Traduce el siguiente mensaje al $targetLang conservando el tono, los saltos de línea, los nombres propios y el formato narrativo (*acciones*, \"diálogos\", negritas). Devuelve únicamente el texto traducido, sin explicaciones ni comentarios.",
                messages = listOf(AiChatPromptMessage(role = "user", content = renderedSource)),
                omittedEarlierCount = 0
            )
            val txParams = effective.generationParams.validatedFor(txProvider.format).copy(
                temperature = 0.15f,
                maxOutputTokens = effective.generationParams.maxOutputTokens.coerceAtLeast(1024)
            )

            val result = if (txProvider.format == AiChatProviderFormat.LOCAL_PRIVATE_MODEL) {
                val localModel = global.localModels.firstOrNull { it.id == txModelId }
                if (localModel == null) {
                    AiChatCompletionResult.Failure("No hay ningún modelo privado local seleccionado para traducir.")
                } else {
                    AiChatLocalModelEngine.generateStream(
                        context = getApplication(),
                        conversationId = "msg_tx_$messageId",
                        model = localModel,
                        prompt = txPrompt,
                        charName = character?.name ?: "Asistente",
                        userName = global.resolveEffectiveUserName(conversation),
                        params = txParams,
                        stream = false,
                        onDelta = {}
                    )
                }
            } else {
                AiChatApiClient.streamOrSendChat(
                    context = getApplication(),
                    provider = txProvider,
                    modelId = txModelId,
                    apiKey = apiKey,
                    proxyConfig = global.proxy,
                    proxyPassword = proxyPassword,
                    prompt = txPrompt,
                    params = txParams,
                    stream = false,
                    onCallCreated = {},
                    onDelta = {}
                )
            }

            activeTranslationJobs.remove(messageId)

            _uiState.update { current ->
                val updatedEntry = when (result) {
                    is AiChatCompletionResult.Success -> AiChatMessageTranslation(
                        originalContent = renderedSource,
                        translatedText = result.text.trim(),
                        targetLang = targetLang,
                        modelKey = txModelKey,
                        isLoading = false,
                        error = null,
                        isVisible = true
                    )
                    is AiChatCompletionResult.Cancelled -> AiChatMessageTranslation(
                        originalContent = renderedSource,
                        translatedText = result.partialText.trim(),
                        targetLang = targetLang,
                        modelKey = txModelKey,
                        isLoading = false,
                        error = if (result.partialText.isBlank()) "Traducción cancelada." else null,
                        isVisible = result.partialText.isNotBlank()
                    )
                    is AiChatCompletionResult.Failure -> AiChatMessageTranslation(
                        originalContent = renderedSource,
                        translatedText = existing?.translatedText.orEmpty(),
                        targetLang = targetLang,
                        modelKey = txModelKey,
                        isLoading = false,
                        error = result.message,
                        isVisible = false
                    )
                }
                current.copy(
                    translationsByMessageId = current.translationsByMessageId + (messageId to updatedEntry)
                )
            }
        }
        activeTranslationJobs[messageId] = job
    }

    fun toggleMessageTranslationVisibility(messageId: String) {
        _uiState.update { current ->
            val entry = current.translationsByMessageId[messageId] ?: return@update current
            current.copy(
                translationsByMessageId = current.translationsByMessageId +
                    (messageId to entry.copy(isVisible = !entry.isVisible))
            )
        }
    }

    fun dismissMessageTranslation(messageId: String) {
        activeTranslationJobs.remove(messageId)?.cancel()
        _uiState.update { current ->
            current.copy(translationsByMessageId = current.translationsByMessageId - messageId)
        }
    }

    fun stopGeneration(conversationId: String? = null) {
        val targetId = conversationId ?: _uiState.value.activeConversation?.id ?: return
        activeCalls.remove(targetId)?.cancel()
        AiChatLocalModelEngine.cancelActiveGeneration(targetId)
        activeJobs.remove(targetId)?.cancel()
        _uiState.update { current ->
            current.copy(
                streamingByConversation = current.streamingByConversation - targetId
            )
        }
    }

    private fun launchAssistantGeneration(
        character: AiChatCharacter,
        baseConversation: AiChatConversation,
        targetSwipeMessageId: String? = null,
        syntheticTrailingUserPrompt: String? = null
    ) {
        val convId = baseConversation.id
        val stateSnapshot = _uiState.value
        val global = stateSnapshot.globalConfig
        val activePersona = global.resolvePersonaFor(baseConversation)
        val effectiveUserName = global.resolveEffectiveUserName(baseConversation)
        val effective = AiChatPromptBuilder.resolveEffectiveConfig(global, character)
        val localModel = if (effective.provider.format == AiChatProviderFormat.LOCAL_PRIVATE_MODEL) {
            global.localModels.firstOrNull { it.id == effective.modelId }
        } else null
        val inspection = AiChatPromptBuilder.inspectAndBuildRequest(
            character = character,
            conversation = baseConversation,
            effective = effective,
            userName = effectiveUserName,
            activePersona = activePersona,
            promptControl = global.promptControl,
            localModel = localModel,
            draftMessage = syntheticTrailingUserPrompt
        )
        val builtPrompt = inspection.builtPrompt
        val apiKey = vault.getApiKey(effective.provider.id)
        val proxyPassword = vault.getProxyPassword()

        val job = viewModelScope.launch {
            try {
                _uiState.update {
                    it.copy(
                        streamingByConversation = it.streamingByConversation + (convId to AiChatStreamingState(convId)),
                        lastPromptInspection = inspection,
                        errorMessage = null
                    )
                }

            val result: AiChatCompletionResult = try {
                if (effective.provider.format == AiChatProviderFormat.LOCAL_PRIVATE_MODEL) {
                    if (localModel == null) {
                        AiChatCompletionResult.Failure(
                            "No hay ningún modelo local seleccionado. Descarga o importa un modelo en Modelos locales."
                        )
                    } else {
                        AiChatLocalModelEngine.generateStream(
                            context = getApplication(),
                            conversationId = convId,
                            model = localModel,
                            prompt = builtPrompt,
                            charName = character.name,
                            userName = effectiveUserName,
                            params = effective.generationParams,
                            stream = effective.appearance.streamingEnabled,
                            onDelta = { delta ->
                                _uiState.update { current ->
                                    val existing = current.streamingByConversation[convId] ?: return@update current
                                    current.copy(
                                        streamingByConversation = current.streamingByConversation +
                                            (convId to existing.copy(partialText = existing.partialText + delta))
                                    )
                                }
                            }
                        )
                    }
                } else {
                    AiChatApiClient.streamOrSendChat(
                        context = getApplication(),
                        provider = effective.provider,
                        modelId = effective.modelId,
                        apiKey = apiKey,
                        proxyConfig = global.proxy,
                        proxyPassword = proxyPassword,
                        prompt = builtPrompt,
                        params = effective.generationParams,
                        stream = effective.appearance.streamingEnabled,
                        onCallCreated = { call -> activeCalls[convId] = call },
                        onDelta = { delta ->
                            _uiState.update { current ->
                                val existing = current.streamingByConversation[convId] ?: return@update current
                                current.copy(
                                    streamingByConversation = current.streamingByConversation +
                                        (convId to existing.copy(partialText = existing.partialText + delta))
                                )
                            }
                        }
                    )
                }
            } catch (ce: kotlinx.coroutines.CancellationException) {
                AiChatCompletionResult.Cancelled(
                    _uiState.value.streamingByConversation[convId]?.partialText.orEmpty()
                )
            } catch (t: Throwable) {
                AiChatCompletionResult.Failure(
                    message = t.message?.takeIf { it.isNotBlank() }?.take(220)
                        ?: "No se pudo completar la respuesta. Pulsa Reintentar.",
                    partialText = _uiState.value.streamingByConversation[convId]?.partialText.orEmpty()
                )
            }

            activeCalls.remove(convId)
            activeJobs.remove(convId)

            val now = System.currentTimeMillis()
            val latestConv = store.loadConversation(convId) ?: baseConversation

            when (result) {
                is AiChatCompletionResult.Success -> {
                    val savedConv = persistSwipeOrAppend(convId, latestConv, targetSwipeMessageId, result.text, now)
                    if (effective.provider.format != AiChatProviderFormat.LOCAL_PRIVATE_MODEL) {
                        viewModelScope.launch {
                            runCatching { maybeAutoSummarize(character, savedConv, effective) }
                        }
                    }
                }

                is AiChatCompletionResult.Cancelled -> {
                    val partial = result.partialText.trimEnd()
                    if (partial.isNotEmpty()) {
                        persistSwipeOrAppend(convId, latestConv, targetSwipeMessageId, partial, now)
                    } else {
                        _uiState.update { it.copy(streamingByConversation = it.streamingByConversation - convId) }
                    }
                }

                is AiChatCompletionResult.Failure -> {
                    val partial = result.partialText.trimEnd()
                    if (targetSwipeMessageId != null) {
                        if (partial.isNotEmpty()) {
                            persistSwipeOrAppend(convId, latestConv, targetSwipeMessageId, partial, now)
                        } else {
                            _uiState.update {
                                it.copy(
                                    streamingByConversation = it.streamingByConversation - convId,
                                    errorMessage = result.message
                                )
                            }
                        }
                    } else {
                        val appended = mutableListOf<AiChatMessage>()
                        if (partial.isNotEmpty()) {
                            appended += AiChatMessage(
                                id = newId("msg"),
                                role = "assistant",
                                content = partial,
                                createdAtMs = now,
                                swipes = listOf(partial),
                                activeSwipeIndex = 0
                            )
                        }
                        appended += AiChatMessage(
                            id = newId("msg"),
                            role = "assistant",
                            content = result.message,
                            createdAtMs = now + 1,
                            isError = true
                        )
                        val savedConv = latestConv.copy(
                            updatedAtMs = now,
                            messages = latestConv.messages + appended
                        )
                        val summaries = store.saveConversation(savedConv)
                        _uiState.update { current ->
                            current.copy(
                                conversationSummaries = summaries,
                                activeConversation = if (current.activeConversation?.id == convId) savedConv else current.activeConversation,
                                streamingByConversation = current.streamingByConversation - convId,
                                // Error is rendered cleanly inline inside the chat card with Retry/Dismiss
                                errorMessage = null
                            )
                        }
                    }
                }
            }
        } finally {
            activeCalls.remove(convId)
            activeJobs.remove(convId)
            _uiState.update { current ->
                current.copy(streamingByConversation = current.streamingByConversation - convId)
            }
        }
    }
    activeJobs[convId] = job
}

    // -------------------------------------------------------------------------
    // Memory (strictly isolated per conversation, never alters history)
    // -------------------------------------------------------------------------

    fun updateActiveConversationMemory(summary: String, persistentNotes: String) {
        val conversation = _uiState.value.activeConversation ?: return
        viewModelScope.launch {
            val updated = conversation.copy(
                memory = conversation.memory.copy(
                    summary = summary.take(8000),
                    persistentNotes = persistentNotes.take(8000),
                    updatedAtMs = System.currentTimeMillis()
                )
            )
            val summaries = store.saveConversation(updated)
            _uiState.update {
                it.copy(
                    conversationSummaries = summaries,
                    activeConversation = if (it.activeConversation?.id == updated.id) updated else it.activeConversation,
                    statusMessage = "Memoria guardada sin modificar el historial."
                )
            }
        }
    }

    fun clearActiveConversationMemory() {
        val conversation = _uiState.value.activeConversation ?: return
        viewModelScope.launch {
            val updated = conversation.copy(memory = AiChatConversationMemory())
            val summaries = store.saveConversation(updated)
            _uiState.update {
                it.copy(
                    conversationSummaries = summaries,
                    activeConversation = if (it.activeConversation?.id == updated.id) updated else it.activeConversation,
                    statusMessage = "Memoria de esta conversación limpiada."
                )
            }
        }
    }

    fun summarizeActiveConversationNow() {
        val state = _uiState.value
        val character = state.activeCharacter ?: return
        val conversation = state.activeConversation ?: return
        if (state.isSummarizing) return

        val valid = conversation.messages.filter {
            !it.isError && !it.isImageMessage && it.content.isNotBlank() && (it.role == "user" || it.role == "assistant")
        }
        if (valid.isEmpty()) {
            showError("No hay mensajes todavía para resumir.")
            return
        }
        viewModelScope.launch {
            runSummary(
                character = character,
                conversation = conversation,
                effective = state.effectiveConfig,
                messagesToSummarize = valid,
                silent = false
            )
        }
    }

    private suspend fun maybeAutoSummarize(
        character: AiChatCharacter,
        conversation: AiChatConversation,
        effective: AiChatEffectiveConfig
    ) {
        val cfg = effective.memoryConfig
        if (!cfg.enabled || !cfg.autoSummarizeEnabled) return
        if (_uiState.value.isSummarizing) return

        val valid = conversation.messages.filter {
            !it.isError && !it.isImageMessage && it.content.isNotBlank() && (it.role == "user" || it.role == "assistant")
        }
        val lastSummarizedIdx = conversation.memory.summarizedUpToMessageId?.let { id ->
            valid.indexOfFirst { it.id == id }
        } ?: -1
        val unsummarized = if (lastSummarizedIdx >= 0) valid.drop(lastSummarizedIdx + 1) else valid
        if (unsummarized.size < cfg.autoSummarizeAfterMessages) return

        runSummary(
            character = character,
            conversation = conversation,
            effective = effective,
            messagesToSummarize = unsummarized,
            silent = true
        )
    }

    private suspend fun runSummary(
        character: AiChatCharacter,
        conversation: AiChatConversation,
        effective: AiChatEffectiveConfig,
        messagesToSummarize: List<AiChatMessage>,
        silent: Boolean
    ) {
        val global = _uiState.value.globalConfig
        val effectiveUserName = global.resolveEffectiveUserName(conversation)
        val (sys, user) = AiChatPromptBuilder.buildSummaryPrompt(
            characterName = character.name,
            userName = effectiveUserName,
            existingMemory = conversation.memory,
            messagesToSummarize = messagesToSummarize,
            config = effective.memoryConfig
        )
        val prompt = AiChatBuiltPrompt(
            systemPrompt = sys,
            messages = listOf(AiChatPromptMessage("user", user)),
            omittedEarlierCount = 0
        )
        val summaryParams = AiChatGenerationParams(
            temperature = 0.2f,
            topP = 0.9f,
            topK = null,
            maxOutputTokens = 700
        )
        _uiState.update { it.copy(isSummarizing = true) }
        val result = if (effective.provider.format == AiChatProviderFormat.LOCAL_PRIVATE_MODEL) {
            val localModel = global.localModels.firstOrNull { it.id == effective.modelId }
            if (localModel == null) {
                AiChatCompletionResult.Failure("Selecciona un modelo privado local para generar el resumen.")
            } else {
                AiChatLocalModelEngine.generateStream(
                    context = getApplication(),
                    conversationId = "summary_${conversation.id}",
                    model = localModel,
                    prompt = prompt,
                    charName = "Resumen",
                    userName = effectiveUserName,
                    params = summaryParams,
                    stream = false,
                    onDelta = {}
                )
            }
        } else {
            AiChatApiClient.streamOrSendChat(
                context = getApplication(),
                provider = effective.provider,
                modelId = effective.modelId,
                apiKey = vault.getApiKey(effective.provider.id),
                proxyConfig = global.proxy,
                proxyPassword = vault.getProxyPassword(),
                prompt = prompt,
                params = summaryParams,
                stream = false,
                onCallCreated = {},
                onDelta = {}
            )
        }
        _uiState.update { it.copy(isSummarizing = false) }

        when (result) {
            is AiChatCompletionResult.Success -> {
                val latest = store.loadConversation(conversation.id) ?: conversation
                val lastMsgId = messagesToSummarize.lastOrNull()?.id
                val updated = latest.copy(
                    memory = latest.memory.copy(
                        summary = result.text.trim().take(8000),
                        summarizedUpToMessageId = lastMsgId,
                        updatedAtMs = System.currentTimeMillis()
                    )
                )
                val summaries = store.saveConversation(updated)
                _uiState.update { current ->
                    current.copy(
                        conversationSummaries = summaries,
                        activeConversation = if (current.activeConversation?.id == updated.id) updated else current.activeConversation,
                        statusMessage = if (silent) current.statusMessage else "Resumen de memoria actualizado."
                    )
                }
            }
            is AiChatCompletionResult.Failure -> {
                if (!silent) showError("No se pudo generar el resumen: ${result.message}")
            }
            is AiChatCompletionResult.Cancelled -> Unit
        }
    }

    // -------------------------------------------------------------------------
    // App-wide background & appearance (shared across all characters/chats)
    // -------------------------------------------------------------------------

    fun pickGlobalBackgroundImage(uri: Uri) {
        viewModelScope.launch {
            val copied = store.copyPickedMedia(uri, "bg")
            copied.onSuccess { path ->
                updateGlobalConfig { cfg ->
                    cfg.copy(defaultAppearance = cfg.defaultAppearance.copy(backgroundImagePath = path))
                }
                showStatus("Fondo de Conversación IA actualizado.")
            }.onFailure {
                showError(it.message ?: "No se pudo copiar la imagen de fondo.")
            }
        }
    }

    fun selectGlobalProvider(providerId: String, explicitModelId: String? = null) {
        updateGlobalConfig { cfg ->
            val providers = cfg.normalizedProviders()
            val target = providers.firstOrNull { it.id == providerId } ?: return@updateGlobalConfig cfg
            val resolvedModel = explicitModelId?.trim()?.takeIf { it.isNotEmpty() }
                ?: if (target.format == AiChatProviderFormat.LOCAL_PRIVATE_MODEL) {
                    target.modelId.trim().ifBlank { cfg.localModels.firstOrNull()?.id.orEmpty() }
                } else {
                    target.modelId.trim().ifBlank { target.modelExamples.firstOrNull().orEmpty() }
                }
            val syncedProviders = if (resolvedModel.isNotEmpty() && target.modelId != resolvedModel) {
                providers.map { if (it.id == target.id) it.copy(modelId = resolvedModel) else it }
            } else {
                providers
            }
            cfg.copy(
                providers = syncedProviders,
                defaultProviderId = target.id,
                defaultModelId = resolvedModel
            )
        }
    }

    fun updateGlobalModelId(rawModelId: String) {
        val clean = rawModelId.trim()
        updateGlobalConfig { cfg ->
            val syncedProviders = cfg.normalizedProviders().map { p ->
                if (p.id == cfg.defaultProviderId) p.copy(modelId = clean) else p
            }
            cfg.copy(
                providers = syncedProviders,
                defaultModelId = clean
            )
        }
    }

    fun updatePromptControl(transform: (AiChatPromptControlConfig) -> AiChatPromptControlConfig) {
        updateGlobalConfig { cfg ->
            cfg.copy(promptControl = transform(cfg.promptControl))
        }
    }

    fun setQuickLocalContextTokens(modelId: String, contextTokens: Int) {
        val clampedCtx = AiChatLocalModelValidator.clampContextTokens(contextTokens)
        updateGlobalConfig { cfg ->
            cfg.copy(
                localModels = cfg.localModels.map { m ->
                    if (m.id == modelId) m.copy(contextTokens = clampedCtx) else m
                }
            )
        }
    }

    // -------------------------------------------------------------------------
    // Global config, providers, credentials, proxy
    // -------------------------------------------------------------------------

    fun updateGlobalConfig(transform: (AiChatGlobalConfig) -> AiChatGlobalConfig) {
        val state = _uiState.value
        val updated = transform(state.globalConfig)
        viewModelScope.launch {
            store.saveConfig(updated)
            val oldBg = state.globalConfig.defaultAppearance.backgroundImagePath
            val newBg = updated.defaultAppearance.backgroundImagePath
            if (oldBg != null && oldBg != newBg) {
                store.deleteManagedMediaIfUnused(oldBg, collectReferencedMedia(state.characters, updated))
            }
            _uiState.update {
                it.copy(
                    globalConfig = updated,
                    keyHintsByProviderId = computeKeyHints(updated.normalizedProviders()),
                    storageBytes = store.estimateStorageBytes()
                )
            }
        }
    }

    fun saveProviderProfile(
        profile: AiChatProviderProfile,
        newApiKeyOrNull: String?,
        clearApiKey: Boolean = false
    ) {
        val cleanName = profile.name.trim().take(60)
        if (cleanName.isEmpty()) {
            showError("El proveedor necesita un nombre.")
            return
        }
        val cleanUrl = profile.baseUrl.trim()
        if (cleanUrl.isNotEmpty() && !AiChatUrlValidator.isValidHttpUrl(cleanUrl)) {
            showError("La URL base debe comenzar con http:// o https:// y ser válida.")
            return
        }
        val headersCheck = AiChatUrlValidator.parseExtraHeaders(profile.extraHeadersJson)
        if (headersCheck.errorMessage != null) {
            showError(headersCheck.errorMessage)
            return
        }
        val state = _uiState.value
        val existing = state.globalConfig.providers.firstOrNull { it.id == profile.id }
        val finalId = if (existing == null && profile.id.isBlank()) newId("prov") else profile.id
        val cleanProfile = profile.copy(
            id = finalId,
            name = cleanName,
            baseUrl = cleanUrl,
            endpointPath = profile.endpointPath.trim(),
            modelId = profile.modelId.trim(),
            authHeaderName = profile.authHeaderName.trim(),
            timeoutSeconds = profile.timeoutSeconds.coerceIn(15, 300)
        )

        if (clearApiKey) {
            vault.deleteApiKey(cleanProfile.id)
        } else if (!newApiKeyOrNull.isNullOrBlank()) {
            vault.saveApiKey(cleanProfile.id, newApiKeyOrNull.trim())
        }

        val updatedList = if (existing == null) {
            state.globalConfig.normalizedProviders() + cleanProfile
        } else {
            state.globalConfig.normalizedProviders().map { if (it.id == cleanProfile.id) cleanProfile else it }
        }
        updateGlobalConfig { cfg ->
            val nextDefaultModel = if (cfg.defaultProviderId == cleanProfile.id && cleanProfile.modelId.isNotBlank()) {
                cleanProfile.modelId
            } else {
                cfg.defaultModelId
            }
            cfg.copy(
                providers = updatedList,
                defaultModelId = nextDefaultModel
            )
        }
        showStatus("Proveedor «${cleanProfile.name}» guardado.")
    }

    fun deleteProviderProfile(providerId: String) {
        val state = _uiState.value
        val current = state.globalConfig.normalizedProviders()
        val target = current.firstOrNull { it.id == providerId }
        if (target?.format == AiChatProviderFormat.LOCAL_PRIVATE_MODEL) {
            showError("El proveedor de modelos privados locales es integrado y no se puede eliminar.")
            return
        }
        if (current.size <= 1) {
            showError("Debe quedar al menos un proveedor guardado.")
            return
        }
        val remaining = current.filterNot { it.id == providerId }
        vault.deleteApiKey(providerId)
        val switchingDefault = state.globalConfig.defaultProviderId == providerId
        val newDefaultId = if (switchingDefault) remaining.first().id else state.globalConfig.defaultProviderId
        val clearTx = state.globalConfig.translationProviderId == providerId
        updateGlobalConfig { cfg ->
            cfg.copy(
                providers = remaining,
                defaultProviderId = newDefaultId,
                defaultModelId = if (switchingDefault) remaining.first().modelId else cfg.defaultModelId,
                translationProviderId = if (clearTx) null else cfg.translationProviderId,
                translationModelId = if (clearTx) null else cfg.translationModelId
            )
        }
        showStatus("Proveedor eliminado.")
    }

    fun setGlobalTranslationModel(providerId: String?, modelId: String?) {
        val cleanProvider = providerId?.trim()?.takeIf { it.isNotEmpty() }
        val cleanModel = modelId?.trim()?.takeIf { it.isNotEmpty() }
        updateGlobalConfig { cfg ->
            cfg.copy(
                translationProviderId = cleanProvider,
                translationModelId = cleanModel
            )
        }
    }

    /**
     * Copies a compatible provider (and its encrypted API key) from the existing
     * translation settings into AI Chat without displaying or exposing the raw key.
     */
    fun importFromTranslationProvider(source: TranslationProviderProfile) {
        val mappedFormat = when (source.format) {
            TranslationApiFormat.GEMINI_API -> AiChatProviderFormat.GEMINI_API
            TranslationApiFormat.OPENAI_COMPATIBLE -> AiChatProviderFormat.OPENAI_COMPATIBLE
            TranslationApiFormat.CUSTOM_REST_JSON -> AiChatProviderFormat.CUSTOM_REST_JSON
            TranslationApiFormat.FREE_BUILTIN, TranslationApiFormat.MLKIT_OFFLINE -> {
                showError("Este proveedor es exclusivo de traducción y no soporta conversación con IA.")
                return
            }
        }
        val newProviderId = newId("prov_imp")
        val copiedKey = vault.copyFromTranslationProvider(source.id, newProviderId)
        val imported = AiChatProviderProfile(
            id = newProviderId,
            name = "${source.name} (importado)",
            format = mappedFormat,
            baseUrl = source.baseUrl,
            endpointPath = source.endpointPath,
            modelId = source.modelId,
            authMode = source.authMode,
            authHeaderName = source.authHeaderName,
            extraHeadersJson = source.extraHeadersJson,
            timeoutSeconds = source.timeoutSeconds.coerceIn(15, 300),
            isBuiltInTemplate = false,
            modelExamples = listOfNotNull(source.modelId.takeIf { it.isNotBlank() })
        )
        updateGlobalConfig { cfg ->
            cfg.copy(providers = cfg.normalizedProviders() + imported)
        }
        val suffix = if (copiedKey) " junto con su clave API cifrada." else "."
        showStatus("Proveedor «${source.name}» importado$suffix")
    }

    fun hasTranslationProviderKey(translationProviderId: String): Boolean =
        vault.hasTranslationProviderKey(translationProviderId)

    fun saveProxySettings(proxy: AiChatProxyConfig, newPasswordOrNull: String?, clearPassword: Boolean) {
        AiChatUrlValidator.validateProxy(proxy)?.let { err ->
            showError(err)
            return
        }
        if (clearPassword) {
            vault.deleteProxyPassword()
        } else if (!newPasswordOrNull.isNullOrBlank()) {
            vault.saveProxyPassword(newPasswordOrNull)
        }
        viewModelScope.launch {
            val updated = _uiState.value.globalConfig.copy(
                proxy = proxy.copy(host = proxy.host.trim(), username = proxy.username.trim())
            )
            store.saveConfig(updated)
            _uiState.update {
                it.copy(
                    globalConfig = updated,
                    hasProxyPassword = vault.hasProxyPassword(),
                    statusMessage = "Configuración de proxy guardada.",
                    errorMessage = null
                )
            }
        }
    }

    fun testProviderConnection(provider: AiChatProviderProfile, modelId: String) {
        if (_uiState.value.isTestingConnection) return
        viewModelScope.launch {
            _uiState.update { it.copy(isTestingConnection = true, statusMessage = null, errorMessage = null) }
            val result = if (provider.format == AiChatProviderFormat.LOCAL_PRIVATE_MODEL) {
                val localModel = _uiState.value.globalConfig.localModels.firstOrNull { it.id == modelId }
                if (localModel == null) {
                    Result.failure(IllegalArgumentException("Selecciona primero un modelo privado local importado."))
                } else {
                    AiChatLocalModelEngine.testModel(getApplication(), localModel)
                }
            } else {
                AiChatApiClient.testConnection(
                    context = getApplication(),
                    provider = provider,
                    modelId = modelId,
                    apiKey = vault.getApiKey(provider.id),
                    proxyConfig = _uiState.value.globalConfig.proxy,
                    proxyPassword = vault.getProxyPassword()
                )
            }
            _uiState.update { it.copy(isTestingConnection = false) }
            result.onSuccess { showStatus(it) }
                .onFailure { showError(it.message ?: "Error al probar la conexión.") }
        }
    }

    // -------------------------------------------------------------------------
    // Private on-device local models (LiteRT-LM, isolated from translator)
    // -------------------------------------------------------------------------

    fun importPrivateLocalModel(uri: Uri) {
        if (_uiState.value.modelImportState != null) {
            showError("Ya hay una importación de modelo en curso.")
            return
        }
        modelImportJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    modelImportState = AiChatModelImportState(fileName = "Preparando archivo…"),
                    errorMessage = null,
                    statusMessage = null
                )
            }
            try {
                val result = store.importLocalModel(uri) { name, copied, total ->
                    _uiState.update {
                        it.copy(modelImportState = AiChatModelImportState(name, copied, total))
                    }
                }
                result.onSuccess { imported ->
                    val state = _uiState.value
                    val isFirst = state.globalConfig.localModels.isEmpty()
                    val updatedModels = state.globalConfig.localModels + imported
                    val updatedProviders = state.globalConfig.normalizedProviders().map { p ->
                        if (p.id == AI_CHAT_PROVIDER_ON_DEVICE_ID && (isFirst || p.modelId.isBlank())) {
                            p.copy(modelId = imported.id)
                        } else {
                            p
                        }
                    }
                    val updatedDefaultModel = if (state.globalConfig.defaultProviderId == AI_CHAT_PROVIDER_ON_DEVICE_ID &&
                        state.globalConfig.defaultModelId.isBlank()
                    ) {
                        imported.id
                    } else {
                        state.globalConfig.defaultModelId
                    }
                    val updatedConfig = state.globalConfig.copy(
                        providers = updatedProviders,
                        localModels = updatedModels,
                        defaultModelId = updatedDefaultModel
                    )
                    store.saveConfig(updatedConfig)
                    _uiState.update {
                        it.copy(
                            globalConfig = updatedConfig,
                            modelImportState = null,
                            storageBytes = store.estimateStorageBytes(),
                            statusMessage = "Modelo privado «${imported.displayName}» importado."
                        )
                    }
                }.onFailure { err ->
                    _uiState.update {
                        it.copy(
                            modelImportState = null,
                            errorMessage = err.message ?: "No se pudo importar el modelo privado."
                        )
                    }
                }
            } catch (_: kotlinx.coroutines.CancellationException) {
                _uiState.update {
                    it.copy(
                        modelImportState = null,
                        statusMessage = "Importación cancelada."
                    )
                }
            } finally {
                modelImportJob = null
            }
        }
    }

    fun cancelLocalModelImport() {
        modelImportJob?.cancel()
        modelImportJob = null
    }

    fun downloadUncensoredRepoModel(spec: AiChatUncensoredRepoModel) {
        if (repoDownloadJobs[spec.id]?.isActive == true) return
        val job = viewModelScope.launch {
            _uiState.update { current ->
                current.copy(
                    repoDownloads = current.repoDownloads + (
                        spec.id to AiChatRepoDownloadState(
                            modelId = spec.id,
                            status = AiChatRepoDownloadStatus.DOWNLOADING,
                            downloadedBytes = 0L,
                            totalBytes = spec.sizeBytes
                        )
                    ),
                    errorMessage = null,
                    statusMessage = null
                )
            }
            try {
                val result = store.downloadUncensoredRepoModel(
                    spec = spec,
                    onCallCreated = { call -> repoDownloadCalls[spec.id] = call },
                    onProgress = { downloaded, total, speedBps ->
                        _uiState.update { current ->
                            current.copy(
                                repoDownloads = current.repoDownloads + (
                                    spec.id to AiChatRepoDownloadState(
                                        modelId = spec.id,
                                        status = AiChatRepoDownloadStatus.DOWNLOADING,
                                        downloadedBytes = downloaded,
                                        totalBytes = total,
                                        bytesPerSecond = speedBps
                                    )
                                )
                            )
                        }
                    },
                    onVerifying = {
                        _uiState.update { current ->
                            current.copy(
                                repoDownloads = current.repoDownloads + (
                                    spec.id to AiChatRepoDownloadState(
                                        modelId = spec.id,
                                        status = AiChatRepoDownloadStatus.VERIFYING,
                                        downloadedBytes = spec.sizeBytes,
                                        totalBytes = spec.sizeBytes
                                    )
                                )
                            )
                        }
                    }
                )
                result.onSuccess { imported ->
                    val state = _uiState.value
                    val isFirst = state.globalConfig.localModels.isEmpty()
                    val filteredExisting = state.globalConfig.localModels.filterNot {
                        it.id == imported.id || it.repoCatalogId == spec.id
                    }
                    val updatedModels = filteredExisting + imported
                    val updatedProviders = state.globalConfig.normalizedProviders().map { p ->
                        if (p.id == AI_CHAT_PROVIDER_ON_DEVICE_ID && (isFirst || p.modelId.isBlank())) {
                            p.copy(modelId = imported.id)
                        } else {
                            p
                        }
                    }
                    val updatedDefaultModel = if (
                        state.globalConfig.defaultProviderId == AI_CHAT_PROVIDER_ON_DEVICE_ID &&
                        state.globalConfig.defaultModelId.isBlank()
                    ) {
                        imported.id
                    } else {
                        state.globalConfig.defaultModelId
                    }
                    val updatedConfig = state.globalConfig.copy(
                        providers = updatedProviders,
                        localModels = updatedModels,
                        defaultModelId = updatedDefaultModel
                    )
                    store.saveConfig(updatedConfig)
                    _uiState.update { current ->
                        current.copy(
                            globalConfig = updatedConfig,
                            repoDownloads = current.repoDownloads - spec.id,
                            storageBytes = store.estimateStorageBytes(),
                            statusMessage = "Modelo sin censura «${imported.displayName}» descargado y listo."
                        )
                    }
                }.onFailure { err ->
                    _uiState.update { current ->
                        current.copy(
                            repoDownloads = current.repoDownloads + (
                                spec.id to AiChatRepoDownloadState(
                                    modelId = spec.id,
                                    status = AiChatRepoDownloadStatus.ERROR,
                                    totalBytes = spec.sizeBytes,
                                    errorMessage = err.message ?: "Error al descargar el modelo."
                                )
                            ),
                            errorMessage = err.message ?: "Error al descargar «${spec.displayName}»."
                        )
                    }
                }
            } catch (_: kotlinx.coroutines.CancellationException) {
                store.clearRepoPartialDownload(spec.id)
                _uiState.update { current ->
                    current.copy(
                        repoDownloads = current.repoDownloads - spec.id,
                        storageBytes = store.estimateStorageBytes(),
                        statusMessage = "Descarga de «${spec.displayName}» cancelada."
                    )
                }
            } finally {
                repoDownloadCalls.remove(spec.id)
                repoDownloadJobs.remove(spec.id)
            }
        }
        repoDownloadJobs[spec.id] = job
    }

    fun cancelUncensoredRepoDownload(specId: String) {
        repoDownloadCalls.remove(specId)?.let { call -> runCatching { call.cancel() } }
        repoDownloadJobs.remove(specId)?.cancel()
    }

    fun selectDefaultLocalModel(modelId: String) {
        val state = _uiState.value
        val model = state.globalConfig.localModels.firstOrNull { it.id == modelId } ?: return
        val updatedProviders = state.globalConfig.normalizedProviders().map { p ->
            if (p.id == AI_CHAT_PROVIDER_ON_DEVICE_ID) p.copy(modelId = model.id) else p
        }
        updateGlobalConfig { cfg ->
            cfg.copy(
                providers = updatedProviders,
                defaultProviderId = AI_CHAT_PROVIDER_ON_DEVICE_ID,
                defaultModelId = model.id
            )
        }
        showStatus("Modelo privado predeterminado: «${model.displayName}».")
    }

    fun updateLocalModel(
        modelId: String,
        displayName: String,
        contextTokens: Int,
        preferGpu: Boolean,
        notes: String
    ) {
        val cleanName = displayName.trim().take(60)
        if (cleanName.isEmpty()) {
            showError("El modelo necesita un nombre.")
            return
        }
        val clampedCtx = AiChatLocalModelValidator.clampContextTokens(contextTokens)
        updateGlobalConfig { cfg ->
            cfg.copy(
                localModels = cfg.localModels.map { m ->
                    if (m.id == modelId) {
                        m.copy(
                            displayName = cleanName,
                            contextTokens = clampedCtx,
                            preferGpu = preferGpu,
                            notes = notes.take(300)
                        )
                    } else {
                        m
                    }
                }
            )
        }
        showStatus("Ajustes del modelo «$cleanName» guardados.")
    }

    fun deleteLocalModel(modelId: String) {
        viewModelScope.launch {
            val state = _uiState.value
            val target = state.globalConfig.localModels.firstOrNull { it.id == modelId } ?: return@launch
            if (state.loadedLocalModelId == modelId) {
                AiChatLocalModelEngine.cancelActiveGeneration()
                AiChatLocalModelEngine.unloadModelIfMatches(modelId)
            }
            store.deleteLocalModelFiles(target)

            val remaining = state.globalConfig.localModels.filterNot { it.id == modelId }
            val fallbackId = remaining.firstOrNull()?.id.orEmpty()
            val updatedProviders = state.globalConfig.normalizedProviders().map { p ->
                if (p.format == AiChatProviderFormat.LOCAL_PRIVATE_MODEL && p.modelId == modelId) {
                    p.copy(modelId = fallbackId)
                } else {
                    p
                }
            }
            val updatedDefaultModel = if (state.globalConfig.defaultProviderId == AI_CHAT_PROVIDER_ON_DEVICE_ID &&
                state.globalConfig.defaultModelId == modelId
            ) {
                fallbackId
            } else {
                state.globalConfig.defaultModelId
            }
            val updatedDefaultTxModel = if (state.globalConfig.translationProviderId == AI_CHAT_PROVIDER_ON_DEVICE_ID &&
                state.globalConfig.translationModelId == modelId
            ) {
                fallbackId.takeIf { it.isNotEmpty() }
            } else {
                state.globalConfig.translationModelId
            }
            val updatedConfig = state.globalConfig.copy(
                providers = updatedProviders,
                localModels = remaining,
                defaultModelId = updatedDefaultModel,
                translationModelId = updatedDefaultTxModel
            )
            store.saveConfig(updatedConfig)

            val updatedChars = state.characters.map { ch ->
                val clearChatModel = ch.overrides.modelId == modelId
                val clearTxModel = ch.overrides.translationModelId == modelId
                if (clearChatModel || clearTxModel) {
                    ch.copy(
                        overrides = ch.overrides.copy(
                            modelId = if (clearChatModel) null else ch.overrides.modelId,
                            translationModelId = if (clearTxModel) null else ch.overrides.translationModelId
                        )
                    )
                } else {
                    ch
                }
            }
            if (updatedChars != state.characters) {
                store.saveCharacters(updatedChars)
            }

            _uiState.update {
                it.copy(
                    globalConfig = updatedConfig,
                    characters = updatedChars,
                    storageBytes = store.estimateStorageBytes(),
                    statusMessage = "Modelo privado «${target.displayName}» eliminado."
                )
            }
        }
    }

    fun isLocalModelFilePresent(model: AiChatLocalModel): Boolean = store.isLocalModelFilePresent(model)

    fun unloadActiveLocalModel() {
        viewModelScope.launch {
            AiChatLocalModelEngine.cancelActiveGeneration()
            AiChatLocalModelEngine.unloadModel()
            showStatus("Modelo local descargado de la RAM.")
        }
    }

    fun toggleLocalApiServer(enabled: Boolean, port: Int, apiToken: String) {
        val safePort = port.coerceIn(1024, 65535)
        val cleanToken = apiToken.trim().take(128)
        updateGlobalConfig { cfg ->
            cfg.copy(
                localApiServerEnabled = enabled,
                localApiServerPort = safePort,
                localApiServerToken = cleanToken
            )
        }
        if (enabled) {
            val res = AiChatLocalOpenAiServer.start(
                context = getApplication(),
                port = safePort,
                apiToken = cleanToken,
                modelsProvider = { _uiState.value.globalConfig.localModels },
                activeModelIdProvider = {
                    val cfg = _uiState.value.globalConfig
                    if (cfg.defaultProviderId == AI_CHAT_PROVIDER_ON_DEVICE_ID) cfg.defaultModelId else null
                }
            )
            res.onSuccess { st ->
                showStatus("Servidor local OpenAI activo en ${st.baseUrl}")
            }.onFailure { err ->
                updateGlobalConfig { cfg -> cfg.copy(localApiServerEnabled = false) }
                showError(err.message ?: "No se pudo iniciar el servidor local.")
            }
        } else {
            AiChatLocalOpenAiServer.stop()
            showStatus("Servidor local OpenAI detenido.")
        }
    }

    fun downloadCustomGgufUrl(rawUrl: String) {
        val cleanUrl = rawUrl.trim()
        if (!AiChatUrlValidator.isValidHttpUrl(cleanUrl)) {
            showError("Introduce una URL HTTP/HTTPS válida hacia un archivo .gguf.")
            return
        }
        val fileName = cleanUrl.substringBefore('?').substringAfterLast('/').ifBlank { "custom_model.gguf" }
        val normalizedFileName = if (fileName.endsWith(".gguf", ignoreCase = true)) fileName else "$fileName.gguf"
        val idSlug = AiChatUrlValidator.sanitizeId(normalizedFileName.substringBeforeLast('.').lowercase()).take(32)
        val spec = AiChatUncensoredRepoModel(
            id = "custom_$idSlug",
            displayName = AiChatLocalModelValidator.deriveDisplayName(normalizedFileName),
            author = "URL / Hugging Face",
            license = "Usuario",
            quantizationLabel = GgufMetadataParser.inferQuantFromFileName(normalizedFileName).ifBlank { "GGUF" },
            fileName = normalizedFileName,
            downloadUrl = cleanUrl,
            sizeBytes = 0L,
            sha256 = "",
            contextTokens = 4096,
            minRamMb = 3000L,
            preferGpu = false,
            languagesLabel = "Local offline",
            summaryEs = "Modelo GGUF personalizado descargado por enlace directo.",
            format = "gguf"
        )
        downloadUncensoredRepoModel(spec)
    }

    fun resetGlobalAppearance() {
        updateGlobalConfig { it.copy(defaultAppearance = AiChatAppearance.DEFAULT) }
        showStatus("Apariencia predeterminada restaurada.")
    }

    fun resetGlobalGenerationParams() {
        updateGlobalConfig { it.copy(defaultGenerationParams = AiChatGenerationParams.DEFAULT) }
        showStatus("Parámetros de generación restaurados.")
    }

    fun setQuickThinkingLevel(level: AiChatThinkingLevel) {
        updateGlobalConfig { cfg ->
            cfg.copy(defaultGenerationParams = cfg.defaultGenerationParams.copy(thinkingLevel = level.id))
        }
    }

    fun resetGlobalMemoryConfig() {
        updateGlobalConfig { it.copy(defaultMemoryConfig = AiChatMemoryConfig.DEFAULT) }
        showStatus("Ajustes de memoria predeterminados restaurados.")
    }

    fun resetGlobalInstructions() {
        updateGlobalConfig { it.copy(defaultExtraInstructions = AiChatExtraInstructions.EMPTY) }
        showStatus("Instrucciones generales restauradas.")
    }

    // -------------------------------------------------------------------------
    // User Personas (up to 100)
    // -------------------------------------------------------------------------

    fun saveUserPersona(
        personaId: String?,
        name: String,
        description: String,
        setAsDefault: Boolean = false
    ) {
        val cleanName = name.trim()
        if (cleanName.isEmpty()) {
            showError("La persona necesita un nombre.")
            return
        }
        val state = _uiState.value
        val now = System.currentTimeMillis()
        val existing = personaId?.let { id -> state.globalConfig.personas.firstOrNull { it.id == id } }
        if (existing == null && state.globalConfig.personas.size >= AI_CHAT_MAX_PERSONAS) {
            showError("Has alcanzado el límite de $AI_CHAT_MAX_PERSONAS personas guardadas.")
            return
        }
        val saved = if (existing == null) {
            AiChatUserPersona(
                id = newId("pers"),
                name = cleanName,
                description = description.trim(),
                createdAtMs = now,
                updatedAtMs = now
            )
        } else {
            existing.copy(
                name = cleanName,
                description = description.trim(),
                updatedAtMs = now
            )
        }
        val nextPersonas = if (existing == null) {
            state.globalConfig.personas + saved
        } else {
            state.globalConfig.personas.map { if (it.id == saved.id) saved else it }
        }
        updateGlobalConfig { cfg ->
            cfg.copy(
                personas = nextPersonas,
                defaultPersonaId = if (setAsDefault) saved.id else cfg.defaultPersonaId
            )
        }
        showStatus(if (existing == null) "Persona «${saved.name}» creada." else "Persona «${saved.name}» actualizada.")
    }

    fun deleteUserPersona(personaId: String) {
        val state = _uiState.value
        val target = state.globalConfig.personas.firstOrNull { it.id == personaId } ?: return
        val remaining = state.globalConfig.personas.filterNot { it.id == personaId }
        val nextDefault = if (state.globalConfig.defaultPersonaId == personaId) null else state.globalConfig.defaultPersonaId
        updateGlobalConfig { cfg ->
            cfg.copy(personas = remaining, defaultPersonaId = nextDefault)
        }
        val activeConv = _uiState.value.activeConversation
        if (activeConv != null && activeConv.activePersonaId == personaId) {
            selectConversationPersona(null)
        }
        showStatus("Persona «${target.name}» eliminada.")
    }

    fun setDefaultPersona(personaId: String?) {
        updateGlobalConfig { cfg ->
            val validId = personaId?.takeIf { id -> cfg.personas.any { it.id == id } }
            cfg.copy(defaultPersonaId = validId)
        }
    }

    fun selectConversationPersona(personaId: String?) {
        val conv = _uiState.value.activeConversation ?: return
        viewModelScope.launch {
            val updated = conv.copy(activePersonaId = personaId)
            val summaries = store.saveConversation(updated)
            _uiState.update {
                it.copy(
                    conversationSummaries = summaries,
                    activeConversation = if (it.activeConversation?.id == updated.id) updated else it.activeConversation
                )
            }
        }
    }

    // -------------------------------------------------------------------------
    // Helpers
    // -------------------------------------------------------------------------

    private suspend fun persistSwipeOrAppend(
        convId: String,
        latestConv: AiChatConversation,
        targetSwipeMessageId: String?,
        replyText: String,
        now: Long,
        clearTranslation: Boolean = true
    ): AiChatConversation {
        val swipeIdx = if (targetSwipeMessageId != null) {
            latestConv.messages.indexOfFirst { it.id == targetSwipeMessageId }
        } else -1

        val nextMessages = if (swipeIdx >= 0) {
            val oldMsg = latestConv.messages[swipeIdx]
            val newSwipes = oldMsg.resolvedSwipes + replyText
            val updatedMsg = oldMsg.copy(
                content = replyText,
                swipes = newSwipes,
                activeSwipeIndex = newSwipes.lastIndex,
                isError = false
            )
            latestConv.messages.mapIndexed { i, m -> if (i == swipeIdx) updatedMsg else m }
        } else {
            val assistantMsg = AiChatMessage(
                id = newId("msg"),
                role = "assistant",
                content = replyText,
                createdAtMs = now,
                swipes = listOf(replyText),
                activeSwipeIndex = 0
            )
            latestConv.messages + assistantMsg
        }
        val savedConv = latestConv.copy(updatedAtMs = now, messages = nextMessages)
        val summaries = store.saveConversation(savedConv)
        _uiState.update { current ->
            current.copy(
                conversationSummaries = summaries,
                activeConversation = if (current.activeConversation?.id == convId) savedConv else current.activeConversation,
                streamingByConversation = current.streamingByConversation - convId,
                translationsByMessageId = if (clearTranslation && targetSwipeMessageId != null) {
                    current.translationsByMessageId - targetSwipeMessageId
                } else {
                    current.translationsByMessageId
                }
            )
        }
        return savedConv
    }

    private fun buildNewConversation(character: AiChatCharacter, userName: String): AiChatConversation {
        val now = System.currentTimeMillis()
        val greetings = character.allGreetings()
        val initialMessages = if (greetings.isNotEmpty()) {
            listOf(
                AiChatMessage(
                    id = newId("msg"),
                    role = "assistant",
                    content = greetings.first(),
                    createdAtMs = now,
                    swipes = greetings,
                    activeSwipeIndex = 0,
                    isGreeting = true
                )
            )
        } else {
            emptyList()
        }
        return AiChatConversation(
            id = newId("conv"),
            characterId = character.id,
            title = "Nueva charla",
            createdAtMs = now,
            updatedAtMs = now,
            memory = AiChatConversationMemory(),
            messages = initialMessages
        )
    }

    private fun collectReferencedMedia(characters: List<AiChatCharacter>, config: AiChatGlobalConfig): Set<String> {
        val set = mutableSetOf<String>()
        config.defaultAppearance.backgroundImagePath?.let { set += it }
        characters.forEach { c ->
            c.avatarPath?.let { set += it }
            c.overrides.appearance?.backgroundImagePath?.let { set += it }
        }
        return set
    }

    private fun newId(prefix: String): String =
        "${prefix}_${UUID.randomUUID().toString().replace("-", "").take(14)}"

    override fun onCleared() {
        modelImportJob?.cancel()
        modelImportJob = null
        repoDownloadCalls.values.forEach { runCatching { it.cancel() } }
        repoDownloadJobs.values.forEach { it.cancel() }
        repoDownloadCalls.clear()
        repoDownloadJobs.clear()
        activeCalls.values.forEach { runCatching { it.cancel() } }
        AiChatLocalModelEngine.cancelActiveGeneration()
        activeJobs.values.forEach { it.cancel() }
        activeCalls.clear()
        activeJobs.clear()
        AiChatLocalModelEngine.unloadModelAsync()
        super.onCleared()
    }

    private fun AiChatMessage.toCleanupTarget(): ChatImageCleanupTarget? {
        val meta = generatedImage ?: return null
        return ChatImageCleanupTarget(
            sourceRecordId = meta.sourceRecordId,
            positivePrompt = meta.positivePrompt,
            providerId = meta.providerId,
            seed = meta.seed,
            width = meta.width,
            height = meta.height,
            createdAtMs = createdAtMs
        )
    }
}
