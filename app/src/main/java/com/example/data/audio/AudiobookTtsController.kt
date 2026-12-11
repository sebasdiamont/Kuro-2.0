package com.example.data.audio

import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import com.example.data.model.TtsEngineInfo
import com.example.data.model.TtsVoiceInfo
import com.example.data.system.KuroDiagnostics
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale
import java.util.UUID

data class AudiobookPlaybackState(
    val isReady: Boolean = false,
    val isPlaying: Boolean = false,
    val mangaId: String? = null,
    val bookTitle: String = "",
    val chapterIndex: Int = 0,
    val chapterTitle: String = "",
    val totalChapters: Int = 0,
    val paragraphIndex: Int = 0,
    val paragraphs: List<String> = emptyList(),
    val speechRate: Float = 1.0f,
    val pitch: Float = 1.0f,
    val autoNextChapter: Boolean = true,
    val sleepMinutesRemaining: Int = 0, // 0 = off
    val stopAtChapterEnd: Boolean = false,
    val selectedEnginePackage: String = "",
    val selectedVoiceName: String = "",
    val availableEngines: List<TtsEngineInfo> = emptyList(),
    val availableVoices: List<TtsVoiceInfo> = emptyList(),
    val statusMessage: String? = null
)

class AudiobookTtsController private constructor(private val context: Context) {

    companion object {
        @Volatile
        private var instance: AudiobookTtsController? = null

        fun getInstance(context: Context): AudiobookTtsController {
            return instance ?: synchronized(this) {
                instance ?: AudiobookTtsController(context.applicationContext).also { instance = it }
            }
        }
    }

    private val mainHandler = Handler(Looper.getMainLooper())
    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private var tts: TextToSpeech? = null
    private var chaptersCatalog: List<AudiobookChapterText> = emptyList()
    private var activeFocusRequest: AudioFocusRequest? = null
    private var sleepTickerRunnable: Runnable? = null
    private var onChapterChangedCallback: ((Int) -> Unit)? = null

    private val _state = MutableStateFlow(AudiobookPlaybackState())
    val state: StateFlow<AudiobookPlaybackState> = _state.asStateFlow()

    init {
        initTts(preferredEnginePackage = "")
    }

    fun initTts(preferredEnginePackage: String, preferredVoiceName: String = "", rate: Float = _state.value.speechRate, pitch: Float = _state.value.pitch) {
        runCatching { tts?.stop(); tts?.shutdown() }
        val onInit = TextToSpeech.OnInitListener { status ->
            if (status == TextToSpeech.SUCCESS) {
                val engine = tts ?: return@OnInitListener
                val engines = engine.engines.map { TtsEngineInfo(it.name, it.label ?: it.name) }
                val voices = runCatching {
                    engine.voices.orEmpty()
                        .sortedWith(compareBy<android.speech.tts.Voice> { it.locale.language }.thenBy { it.isNetworkConnectionRequired }.thenBy { it.name })
                        .map { v ->
                            TtsVoiceInfo(
                                name = v.name,
                                localeTag = v.locale.toLanguageTag(),
                                displayLocale = v.locale.displayName,
                                isNetworkRequired = v.isNetworkConnectionRequired,
                                quality = v.quality
                            )
                        }
                }.getOrDefault(emptyList())

                val chosenVoice = preferredVoiceName.ifBlank { _state.value.selectedVoiceName }
                if (chosenVoice.isNotBlank()) {
                    engine.voices?.firstOrNull { it.name == chosenVoice }?.let { engine.voice = it }
                } else {
                    val esLocal = engine.voices?.firstOrNull { it.locale.language.equals("es", true) && !it.isNetworkConnectionRequired }
                        ?: engine.voices?.firstOrNull { it.locale.language.equals("es", true) }
                    if (esLocal != null) engine.voice = esLocal else engine.language = Locale.getDefault()
                }
                engine.setSpeechRate(rate.coerceIn(0.5f, 2.5f))
                engine.setPitch(pitch.coerceIn(0.5f, 2.0f))

                engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {}
                    override fun onError(utteranceId: String?) {
                        KuroDiagnostics.record("audiobook_tts", "UTTERANCE_ERR", "Error en locución $utteranceId")
                    }

                    override fun onDone(utteranceId: String?) {
                        if (utteranceId?.startsWith("sample_") == true) return
                        mainHandler.post { handleUtteranceCompleted() }
                    }
                })

                _state.value = _state.value.copy(
                    isReady = true,
                    speechRate = rate,
                    pitch = pitch,
                    selectedEnginePackage = preferredEnginePackage.ifBlank { engine.defaultEngine.orEmpty() },
                    selectedVoiceName = engine.voice?.name ?: chosenVoice,
                    availableEngines = engines,
                    availableVoices = voices,
                    statusMessage = if (voices.isEmpty()) "Motor TTS activo (sin catálogo de voces detallado)." else null
                )
            } else {
                _state.value = _state.value.copy(
                    isReady = false,
                    statusMessage = "No se encontró un motor de Text-to-Speech activo en Android. Instala Google Speech Services o un motor TTS."
                )
            }
        }
        tts = if (preferredEnginePackage.isNotBlank()) {
            TextToSpeech(context, onInit, preferredEnginePackage)
        } else {
            TextToSpeech(context, onInit)
        }
    }

    fun refreshVoices() {
        initTts(_state.value.selectedEnginePackage, _state.value.selectedVoiceName, _state.value.speechRate, _state.value.pitch)
    }

    fun loadBook(
        mangaId: String,
        extraction: AudiobookExtractionResult,
        startChapterIndex: Int = 0,
        startParagraphIndex: Int = 0,
        autoPlay: Boolean = false,
        onChapterChanged: ((Int) -> Unit)? = null
    ) {
        onChapterChangedCallback = onChapterChanged
        chaptersCatalog = extraction.chapters
        if (chaptersCatalog.isEmpty()) {
            _state.value = _state.value.copy(
                mangaId = mangaId,
                bookTitle = extraction.bookTitle,
                paragraphs = emptyList(),
                statusMessage = extraction.warningMessage ?: "No hay texto legible para audiolibro."
            )
            return
        }
        val clampedCh = startChapterIndex.coerceIn(0, chaptersCatalog.lastIndex)
        val ch = chaptersCatalog[clampedCh]
        val clampedPara = startParagraphIndex.coerceIn(0, ch.paragraphs.lastIndex.coerceAtLeast(0))
        _state.value = _state.value.copy(
            mangaId = mangaId,
            bookTitle = extraction.bookTitle,
            chapterIndex = clampedCh,
            chapterTitle = ch.title,
            totalChapters = chaptersCatalog.size,
            paragraphIndex = clampedPara,
            paragraphs = ch.paragraphs,
            statusMessage = extraction.warningMessage
        )
        if (autoPlay) play()
    }

    fun play() {
        if (!_state.value.isReady || chaptersCatalog.isEmpty()) return
        if (!requestAudioFocus()) return
        _state.value = _state.value.copy(isPlaying = true)
        speakCurrentParagraph()
        AudiobookPlaybackService.updateNotification(
            context = context,
            title = _state.value.bookTitle.ifBlank { "Kuro Audiolibro" },
            subtitle = "${_state.value.chapterTitle} · Párrafo ${_state.value.paragraphIndex + 1}/${_state.value.paragraphs.size.coerceAtLeast(1)}",
            isPlaying = true
        )
    }

    fun pause() {
        runCatching { tts?.stop() }
        _state.value = _state.value.copy(isPlaying = false)
        AudiobookPlaybackService.updateNotification(
            context = context,
            title = _state.value.bookTitle.ifBlank { "Kuro Audiolibro" },
            subtitle = "En pausa · ${_state.value.chapterTitle}",
            isPlaying = false
        )
    }

    fun togglePlayPause() {
        if (_state.value.isPlaying) pause() else play()
    }

    fun stop() {
        runCatching { tts?.stop() }
        cancelSleepTimer()
        abandonAudioFocus()
        _state.value = _state.value.copy(isPlaying = false, stopAtChapterEnd = false)
        AudiobookPlaybackService.stopService(context)
    }

    fun jumpToParagraph(index: Int) {
        val paras = _state.value.paragraphs
        if (paras.isEmpty()) return
        val target = index.coerceIn(0, paras.lastIndex)
        _state.value = _state.value.copy(paragraphIndex = target)
        if (_state.value.isPlaying) speakCurrentParagraph()
    }

    fun nextParagraph() {
        val s = _state.value
        if (s.paragraphIndex + 1 < s.paragraphs.size) {
            jumpToParagraph(s.paragraphIndex + 1)
        } else if (s.chapterIndex + 1 < chaptersCatalog.size) {
            jumpToChapter(s.chapterIndex + 1, autoContinue = s.isPlaying)
        }
    }

    fun previousParagraph() {
        val s = _state.value
        if (s.paragraphIndex > 0) {
            jumpToParagraph(s.paragraphIndex - 1)
        } else if (s.chapterIndex > 0) {
            jumpToChapter(s.chapterIndex - 1, autoContinue = s.isPlaying)
        }
    }

    fun jumpToChapter(chapterIdx: Int, autoContinue: Boolean = _state.value.isPlaying) {
        if (chaptersCatalog.isEmpty()) return
        val target = chapterIdx.coerceIn(0, chaptersCatalog.lastIndex)
        val ch = chaptersCatalog[target]
        _state.value = _state.value.copy(
            chapterIndex = target,
            chapterTitle = ch.title,
            paragraphIndex = 0,
            paragraphs = ch.paragraphs
        )
        onChapterChangedCallback?.invoke(target)
        if (autoContinue) {
            speakCurrentParagraph()
            AudiobookPlaybackService.updateNotification(
                context, _state.value.bookTitle, "${ch.title} · Párrafo 1/${ch.paragraphs.size}", true
            )
        }
    }

    fun setSpeechRate(rate: Float) {
        val clamped = rate.coerceIn(0.5f, 2.5f)
        tts?.setSpeechRate(clamped)
        _state.value = _state.value.copy(speechRate = clamped)
        if (_state.value.isPlaying) speakCurrentParagraph()
    }

    fun setPitch(pitch: Float) {
        val clamped = pitch.coerceIn(0.5f, 2.0f)
        tts?.setPitch(clamped)
        _state.value = _state.value.copy(pitch = clamped)
        if (_state.value.isPlaying) speakCurrentParagraph()
    }

    fun setAutoNextChapter(enabled: Boolean) {
        _state.value = _state.value.copy(autoNextChapter = enabled)
    }

    fun selectVoice(voiceName: String) {
        val engine = tts ?: return
        engine.voices?.firstOrNull { it.name == voiceName }?.let { v ->
            engine.voice = v
            _state.value = _state.value.copy(selectedVoiceName = v.name)
            if (_state.value.isPlaying) speakCurrentParagraph()
        }
    }

    fun speakSample(sampleText: String = "Hola, esta es una muestra de lectura en voz alta en Kuro Library.") {
        val engine = tts ?: return
        if (!_state.value.isReady) return
        engine.speak(sampleText, TextToSpeech.QUEUE_FLUSH, Bundle(), "sample_${UUID.randomUUID()}")
    }

    fun setSleepTimerMinutes(minutes: Int, atChapterEnd: Boolean = false) {
        cancelSleepTimer()
        _state.value = _state.value.copy(sleepMinutesRemaining = minutes, stopAtChapterEnd = atChapterEnd)
        if (minutes > 0) {
            val runnable = object : Runnable {
                override fun run() {
                    val cur = _state.value.sleepMinutesRemaining
                    if (cur <= 1) {
                        pause()
                        _state.value = _state.value.copy(sleepMinutesRemaining = 0)
                    } else {
                        _state.value = _state.value.copy(sleepMinutesRemaining = cur - 1)
                        mainHandler.postDelayed(this, 60_000L)
                    }
                }
            }
            sleepTickerRunnable = runnable
            mainHandler.postDelayed(runnable, 60_000L)
        }
    }

    fun openInstallTtsDataIntent(): Intent = Intent(TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    fun openSystemTtsSettingsIntent(): Intent = Intent("com.android.settings.TTS_SETTINGS").apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    private fun handleUtteranceCompleted() {
        val s = _state.value
        if (!s.isPlaying) return
        if (s.paragraphIndex + 1 < s.paragraphs.size) {
            val nextIdx = s.paragraphIndex + 1
            _state.value = s.copy(paragraphIndex = nextIdx)
            speakCurrentParagraph()
            if (nextIdx % 2 == 0) {
                AudiobookPlaybackService.updateNotification(
                    context, s.bookTitle, "${s.chapterTitle} · ${nextIdx + 1}/${s.paragraphs.size}", true
                )
            }
        } else {
            if (s.stopAtChapterEnd) {
                pause()
                _state.value = _state.value.copy(stopAtChapterEnd = false)
                return
            }
            if (s.autoNextChapter && s.chapterIndex + 1 < chaptersCatalog.size) {
                jumpToChapter(s.chapterIndex + 1, autoContinue = true)
            } else {
                pause()
            }
        }
    }

    private fun speakCurrentParagraph() {
        val engine = tts ?: return
        val s = _state.value
        val text = s.paragraphs.getOrNull(s.paragraphIndex)?.trim().orEmpty()
        if (text.isEmpty()) {
            mainHandler.post { handleUtteranceCompleted() }
            return
        }
        val maxLen = TextToSpeech.getMaxSpeechInputLength().coerceIn(800, 3800)
        val clipped = if (text.length > maxLen) text.take(maxLen) else text
        engine.speak(clipped, TextToSpeech.QUEUE_FLUSH, Bundle(), "para_${s.chapterIndex}_${s.paragraphIndex}")
    }

    private fun requestAudioFocus(): Boolean {
        val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            )
            .setOnAudioFocusChangeListener { change ->
                if (change == AudioManager.AUDIOFOCUS_LOSS || change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) {
                    mainHandler.post { pause() }
                }
            }
            .build()
        activeFocusRequest = req
        return audioManager.requestAudioFocus(req) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
    }

    private fun abandonAudioFocus() {
        activeFocusRequest?.let { runCatching { audioManager.abandonAudioFocusRequest(it) } }
        activeFocusRequest = null
    }

    private fun cancelSleepTimer() {
        sleepTickerRunnable?.let { mainHandler.removeCallbacks(it) }
        sleepTickerRunnable = null
    }
}
