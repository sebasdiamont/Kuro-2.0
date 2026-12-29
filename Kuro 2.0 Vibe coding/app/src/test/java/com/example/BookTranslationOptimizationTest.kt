package com.example

import com.example.data.model.DEFAULT_TRANSLATION_PROVIDERS
import com.example.data.model.FREE_BUILTIN_PROVIDER_ID
import com.example.data.model.GEMINI_BUILTIN_PROVIDER_ID
import com.example.data.model.MLKIT_OFFLINE_PROVIDER_ID
import com.example.data.model.TranslationProviderProfile
import com.example.data.reader.AdaptiveConcurrencyController
import com.example.data.reader.BookChapterSource
import com.example.data.reader.BookChapterTranslationOptions
import com.example.data.reader.BookChapterTranslationRun
import com.example.data.reader.BookChapterTranslator
import com.example.data.reader.BookChunkStatus
import com.example.data.reader.BookChunkWorkItem
import com.example.data.reader.BookGlossaryTracker
import com.example.data.reader.BookSegmentTranslationInput
import com.example.data.reader.BookTranslationCache
import com.example.data.reader.BookTranslationContext
import com.example.data.reader.BookTranslationCoordinator
import com.example.data.reader.BookTranslationJobStatus
import com.example.data.reader.BookTranslationPauseGate
import com.example.data.reader.BookTranslationStartRequest
import com.example.data.reader.BoundedResourcePool
import com.example.data.reader.ExtractedBookBlock
import com.example.data.reader.MlKitLocalTranslationManager
import com.example.data.reader.PartialTranslationException
import com.example.data.reader.SecureTranslationCredentialStore
import com.example.data.reader.TranslationErrorCategory
import com.example.data.reader.TranslationFailureException
import com.example.data.reader.UnifiedTranslationClient
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

/**
 * Pure JVM unit tests covering the book translation optimization (cases 1-9):
 * 1. Short chapter translation (HTML, inline formatting, images, order).
 * 2. Multi-chapter translation with cross-chapter context & glossary propagation.
 * 3. Gemini optimization helpers (thinking budget, prompt rules, chunk sizing, completeness).
 * 4. Local ML Kit offline contract (pair models, marker spacing, bounded LRU pool, fatal abort).
 * 5. Recovery after interrupting a translation (disk checkpoint + segment cache, no duplicate calls).
 * 6. HTTP 429 & connection failures (Retry-After parsing, real concurrency cap, retry, fatal auth abort).
 * 7. Pause, resume, and cancel (gate blocks work, paused duration excluded from speed/ETA, cache kept).
 * 8. Original paragraph order preserved under out-of-order concurrent chunk completion.
 * 9. No omitted or duplicated content (missing-ID retry, bisection, split-paragraph counting, cache isolation).
 */
class BookTranslationOptimizationTest {

    private fun geminiProfile(maxConcurrency: Int = 3): TranslationProviderProfile {
        return DEFAULT_TRANSLATION_PROVIDERS.first { it.id == GEMINI_BUILTIN_PROVIDER_ID }
            .copy(maxConcurrency = maxConcurrency)
    }

    private fun mlKitProfile(): TranslationProviderProfile {
        return DEFAULT_TRANSLATION_PROVIDERS.first { it.id == MLKIT_OFFLINE_PROVIDER_ID }
    }

    private fun withTempDir(block: (File) -> Unit) {
        val dir = Files.createTempDirectory("kuro_book_tx_test_").toFile()
        try {
            block(dir)
        } finally {
            dir.deleteRecursively()
        }
    }

    private fun makeHtml(vararg paragraphs: String, includeImage: Boolean = false): String {
        val body = buildString {
            if (includeImage) append("<img src=\"cover.jpg\" alt=\"cover\"/>")
            for (p in paragraphs) {
                append("<p>").append(p).append("</p>")
            }
        }
        return "<html><head><title>Test</title></head><body>$body</body></html>"
    }

    // 1. Short chapter translation
    @Test
    fun shortChapter_singleBatch_preservesHtmlFormattingAndImages() = runBlocking {
        val html = makeHtml(
            "Captain Aldric stepped into the <em>silent</em> hall.",
            "\"Stand down,\" whispered <strong>Lyra</strong>.",
            includeImage = true
        )
        val calls = AtomicInteger(0)
        val result = BookChapterTranslator.translateChapterHtmlWithProvider(
            chapterHtml = html,
            chapterTitle = "Prologue",
            profile = geminiProfile(maxConcurrency = 1),
            apiKey = "test-key",
            modelOverride = "",
            sourceLang = "en",
            targetLang = "es",
            options = BookChapterTranslationOptions(
                segmentTranslator = { segs, _ ->
                    calls.incrementAndGet()
                    Result.success(segs.associate { it.id to "[ES] ${it.text}" })
                }
            ),
            onProgress = {}
        )

        assertTrue(result.isSuccess)
        val completed = result.getOrThrow() as BookChapterTranslationRun.Completed
        assertEquals(1, calls.get())
        assertEquals(2, completed.outcome.translatedSegmentsCount)
        assertTrue(completed.outcome.translatedHtml.contains("<img src=\"cover.jpg\""))
        assertTrue(completed.outcome.translatedHtml.contains("<em>") || completed.outcome.translatedHtml.contains("<i>"))
        assertTrue(completed.outcome.translatedHtml.contains("<strong>") || completed.outcome.translatedHtml.contains("<b>"))
        val idxFirst = completed.outcome.translatedHtml.indexOf("Captain Aldric")
        val idxSecond = completed.outcome.translatedHtml.indexOf("Stand down")
        assertTrue(idxFirst in 0 until idxSecond)
    }

    // 2. Multi-chapter translation with cross-chapter context & glossary propagation
    @Test
    fun multiChapter_propagatesContextAndGlossaryAcrossChapters() {
        withTempDir { dir ->
            runBlocking {
                val cache = BookTranslationCache(dir)
                val coordinator = BookTranslationCoordinator(
                    cache = cache,
                    dispatcher = Dispatchers.Default,
                    onReleaseOfflineTranslators = {}
                )
                val persisted = ConcurrentHashMap<Int, String>()
                val contextsSeenByChapter = ConcurrentHashMap<Int, BookTranslationContext?>()

                val ch0Html = makeHtml(
                    "In the morning, Kaelen Vance arrived at Silverkeep before sunrise.",
                    "Everyone told Kaelen Vance that the gates of Silverkeep never opened twice."
                )
                val ch1Html = makeHtml(
                    "Later that night, Kaelen Vance crossed the courtyard of Silverkeep.",
                    "Only the wind answered him."
                )

                val sources = listOf(
                    BookChapterSource(
                        chapterIndex = 0,
                        title = "Chapter 1",
                        readOriginalHtml = { ch0Html },
                        persistTranslatedHtml = { _, out -> persisted[0] = out.translatedHtml }
                    ),
                    BookChapterSource(
                        chapterIndex = 1,
                        title = "Chapter 2",
                        readOriginalHtml = { ch1Html },
                        persistTranslatedHtml = { _, out -> persisted[1] = out.translatedHtml }
                    )
                )

                val job = coordinator.startOrResume(
                    BookTranslationStartRequest(
                        bookId = "book_multi",
                        bookTitle = "Chronicles",
                        chapters = sources,
                        sourceLang = "en",
                        targetLang = "es",
                        profile = geminiProfile(maxConcurrency = 1),
                        apiKey = "key",
                        modelOverride = "",
                        autoReplaceOriginal = true,
                        segmentTranslatorOverride = { segs, ctx ->
                            val isCh1 = segs.any { it.text.contains("Later that night") }
                            contextsSeenByChapter[if (isCh1) 1 else 0] = ctx
                            Result.success(segs.associate { it.id to "ES:${it.text}" })
                        }
                    )
                )
                job.join()

                assertEquals(setOf(0, 1), persisted.keys)
                val ch1Ctx = contextsSeenByChapter[1]
                assertNotNull(ch1Ctx)
                assertTrue(ch1Ctx!!.previousContextExcerpt.contains("Silverkeep"))
                assertTrue(ch1Ctx.glossary.containsKey("Kaelen Vance") || ch1Ctx.glossary.containsKey("Silverkeep"))
                val live = coordinator.liveStates.value["book_multi"]
                assertEquals(BookTranslationJobStatus.COMPLETED, live?.status)
                assertNull(cache.loadLatestResumableJobForBook("book_multi"))
            }
        }
    }

    // 3. Gemini optimization helpers
    @Test
    fun geminiHelpers_thinkingBudgetPromptSizingAndCompleteness() {
        assertTrue(UnifiedTranslationClient.shouldDisableGeminiThinking("gemini-2.5-flash"))
        assertTrue(UnifiedTranslationClient.shouldDisableGeminiThinking("models/gemini-2.5-flash-lite"))
        assertFalse(UnifiedTranslationClient.shouldDisableGeminiThinking("gemini-2.5-pro"))
        assertFalse(UnifiedTranslationClient.shouldDisableGeminiThinking("gemini-2.0-flash"))

        val autoGemini = geminiProfile(maxConcurrency = 0)
        assertTrue(UnifiedTranslationClient.recommendedBookChunkMaxChars(autoGemini) >= 10_000)
        assertTrue(UnifiedTranslationClient.recommendedBookSegmentsPerChunk(autoGemini) >= 40)
        assertEquals(3, UnifiedTranslationClient.recommendedMaxConcurrency(autoGemini, isLowRamDevice = false))
        assertEquals(2, UnifiedTranslationClient.recommendedMaxConcurrency(autoGemini, isLowRamDevice = true))
        assertEquals(5, UnifiedTranslationClient.recommendedMaxConcurrency(geminiProfile(maxConcurrency = 5), isLowRamDevice = false))
        assertEquals(1, UnifiedTranslationClient.recommendedMaxConcurrency(mlKitProfile().copy(maxConcurrency = 6), isLowRamDevice = false))

        val prompt = UnifiedTranslationClient.buildBookSystemPrompt(
            sourceLabel = "Inglés",
            targetLabel = "Español",
            chapterTitle = "The Tower",
            contextWindow = BookTranslationContext(
                previousContextExcerpt = "Mira entered.",
                glossary = mapOf("Mira" to "Mira")
            )
        )
        assertTrue(prompt.contains("NO resumas"))
        assertTrue(prompt.contains("previousContext"))
        assertTrue(prompt.contains("glossary"))
        assertTrue(prompt.contains("nombres propios"))

        val incomplete = UnifiedTranslationClient.validateParsedCompleteness(
            parsed = mapOf("p0" to "Hola"),
            expectedIds = setOf("p0", "p1", "p2"),
            modelLabel = "gemini-2.5-flash"
        )
        assertTrue(incomplete.isFailure)
        val partialEx = incomplete.exceptionOrNull() as? PartialTranslationException
        assertNotNull(partialEx)
        assertEquals(mapOf("p0" to "Hola"), partialEx!!.partialTranslations)

        val resolved = SecureTranslationCredentialStore.resolvePreferredGeminiProvider(
            providers = DEFAULT_TRANSLATION_PROVIDERS,
            hasApiKey = { false }
        )
        assertEquals(GEMINI_BUILTIN_PROVIDER_ID, resolved.id)
    }

    // 4. Local ML Kit offline contract
    @Test
    fun mlKitOffline_pairModelsMarkerSpacingPoolEvictionAndMissingModelAbort() = runBlocking {
        assertEquals(listOf("en", "es"), MlKitLocalTranslationManager.requiredModelCodesForPair("en", "es"))
        assertEquals(listOf("es"), MlKitLocalTranslationManager.requiredModelCodesForPair("auto", "es"))
        assertEquals(emptyList<String>(), MlKitLocalTranslationManager.requiredModelCodesForPair("es", "es"))
        assertEquals("ja", MlKitLocalTranslationManager.mapDetectorCodeToMlKit("JPN"))
        assertEquals("en", MlKitLocalTranslationManager.mapDetectorCodeToMlKit("ENG"))

        val encoded = MlKitLocalTranslationManager.encodeMlKitMarkers("Look at [[i]]him[[/i]] and [[b]]run[[/b]][[br]]now")
        val restored = MlKitLocalTranslationManager.restoreMlKitMarkers(encoded)
        assertTrue(restored.contains("at [[i]]him[[/i]] and"))
        assertTrue(restored.contains("[[b]]run[[/b]]"))
        assertTrue(restored.contains("[[br]]"))

        val evicted = mutableListOf<String>()
        val pool = BoundedResourcePool<String, String>(maxSize = 2) { k, _ -> evicted.add(k) }
        pool.getOrPut("en|es") { "t1" }
        pool.getOrPut("ja|es") { "t2" }
        pool.getOrPut("en|es") { "should_not_create" } // Touch en|es so ja|es is eldest
        pool.getOrPut("fr|es") { "t3" }
        assertEquals(listOf("ja|es"), evicted)
        assertEquals(2, pool.size())
        pool.clear()
        assertEquals(0, pool.size())
        assertEquals(3, evicted.size)

        val html = makeHtml(
            "Paragraph one text.",
            "Paragraph two text.",
            "Paragraph three text.",
            "Paragraph four text."
        )
        val attempts = AtomicInteger(0)
        val res = BookChapterTranslator.translateChapterHtmlWithProvider(
            chapterHtml = html,
            chapterTitle = "Offline",
            profile = mlKitProfile(),
            apiKey = "",
            modelOverride = "",
            sourceLang = "en",
            targetLang = "es",
            options = BookChapterTranslationOptions(
                maxSegmentsPerChunkOverride = 2,
                segmentTranslator = { _, _ ->
                    attempts.incrementAndGet()
                    Result.failure(
                        TranslationFailureException(
                            category = TranslationErrorCategory.OFFLINE_MODEL_MISSING,
                            userMessageEs = "Faltan modelos sin conexión de ML Kit: Inglés.",
                            retryable = false
                        )
                    )
                }
            ),
            onProgress = {}
        )
        assertTrue(res.isSuccess)
        val partial = res.getOrThrow() as BookChapterTranslationRun.PartialFailure
        assertEquals(0, partial.completedChunks)
        assertEquals(1, attempts.get())
    }

    // 5. Recovery after interrupting a translation
    @Test
    fun recoveryAfterInterruption_resumesWithoutRetranslatingCompletedBlocks() {
        withTempDir { dir ->
            runBlocking {
                val ch0Html = makeHtml(
                    "First paragraph alpha.",
                    "Second paragraph beta.",
                    "Third paragraph gamma.",
                    "Fourth paragraph delta."
                )
                val ch1Html = makeHtml(
                    "Chapter two first line.",
                    "Chapter two second line."
                )

                val requestedTextsRun1 = Collections.synchronizedList(mutableListOf<String>())
                val cache1 = BookTranslationCache(dir)
                val coord1 = BookTranslationCoordinator(
                    cache = cache1,
                    dispatcher = Dispatchers.Default,
                    onReleaseOfflineTranslators = {}
                )
                val chunk0Done = CompletableDeferred<Unit>()
                val sources1 = listOf(
                    BookChapterSource(0, "Ch 1", { ch0Html }),
                    BookChapterSource(1, "Ch 2", { ch1Html })
                )

                val job1 = coord1.startOrResume(
                    BookTranslationStartRequest(
                        bookId = "book_rec",
                        bookTitle = "Recoverable",
                        chapters = sources1,
                        sourceLang = "en",
                        targetLang = "es",
                        profile = geminiProfile(maxConcurrency = 1),
                        apiKey = "key",
                        modelOverride = "",
                        maxSegmentsPerChunkOverride = 2,
                        segmentTranslatorOverride = { segs, _ ->
                            segs.forEach { requestedTextsRun1.add(it.text) }
                            if (segs.any { it.text.contains("First paragraph") }) {
                                Result.success(segs.associate { it.id to "ES:${it.text}" })
                                    .also { launch { delay(30); chunk0Done.complete(Unit) } }
                            } else {
                                chunk0Done.await()
                                delay(5_000L) // Will be cancelled simulating interruption
                                Result.success(segs.associate { it.id to "ES:${it.text}" })
                            }
                        }
                    )
                )
                chunk0Done.await()
                delay(80)
                coord1.cancel("book_rec")
                job1.join()

                // Simulate fresh app restart: brand new cache & coordinator pointing to same dir
                val cache2 = BookTranslationCache(dir)
                val savedJob = cache2.loadLatestResumableJobForBook("book_rec")
                assertNotNull(savedJob)
                assertTrue(savedJob!!.isResumable)

                val requestedTextsRun2 = Collections.synchronizedList(mutableListOf<String>())
                val persisted = ConcurrentHashMap<Int, String>()
                val coord2 = BookTranslationCoordinator(
                    cache = cache2,
                    dispatcher = Dispatchers.Default,
                    onReleaseOfflineTranslators = {}
                )
                val sources2 = listOf(
                    BookChapterSource(0, "Ch 1", { ch0Html }, { _, o -> persisted[0] = o.translatedHtml }),
                    BookChapterSource(1, "Ch 2", { ch1Html }, { _, o -> persisted[1] = o.translatedHtml })
                )
                val job2 = coord2.startOrResume(
                    BookTranslationStartRequest(
                        bookId = "book_rec",
                        bookTitle = "Recoverable",
                        chapters = sources2,
                        sourceLang = savedJob.sourceLang,
                        targetLang = savedJob.targetLang,
                        profile = geminiProfile(maxConcurrency = 1),
                        apiKey = "key",
                        modelOverride = "",
                        maxSegmentsPerChunkOverride = 2,
                        existingJobState = savedJob,
                        segmentTranslatorOverride = { segs, _ ->
                            segs.forEach { requestedTextsRun2.add(it.text) }
                            Result.success(segs.associate { it.id to "ES:${it.text}" })
                        }
                    )
                )
                job2.join()

                assertFalse("First chunk must not be re-requested", requestedTextsRun2.contains("First paragraph alpha."))
                assertFalse("Second paragraph must not be re-requested", requestedTextsRun2.contains("Second paragraph beta."))
                assertTrue(requestedTextsRun2.contains("Chapter two first line."))
                assertEquals(setOf(0, 1), persisted.keys)
                assertEquals(BookTranslationJobStatus.COMPLETED, coord2.liveStates.value["book_rec"]?.status)
            }
        }
    }

    // 6. HTTP 429 & connection failures
    @Test
    fun rateLimitAndFailures_parseRetryAfterEnforceConcurrencyRetryAndAbortOnAuth() = runBlocking {
        assertEquals(25_000L, UnifiedTranslationClient.parseRetryAfterMs("25"))
        assertEquals(2_500L, UnifiedTranslationClient.parseRetryAfterMs("2.5"))
        assertEquals(120_000L, UnifiedTranslationClient.parseRetryAfterMs("999"))
        assertEquals(
            42_000L,
            UnifiedTranslationClient.parseRetryAfterMs(null, """{"error":{"details":[{"retryDelay":"42s"}]}}""")
        )
        assertEquals(
            1_000L, // Clamped to minimum 1s cooldown
            UnifiedTranslationClient.parseRetryAfterMs(null, """{"error":{"details":[{"retryDelay":"500ms"}]}}""")
        )
        assertEquals(
            18_500L,
            UnifiedTranslationClient.parseRetryAfterMs(null, "Quota exceeded. Please retry in 18.5s.")
        )

        val now = AtomicLong(1_000L)
        val controller = AdaptiveConcurrencyController(
            maxUpperBound = 4,
            initialWorkers = 4,
            clock = { now.get() },
            sleeper = { ms -> now.addAndGet(ms) }
        )
        controller.recordFailure(
            TranslationFailureException(
                category = TranslationErrorCategory.RATE_LIMIT,
                userMessageEs = "429",
                retryable = true,
                suggestedRetryAfterMs = 15_000L
            )
        )
        assertEquals(1, controller.currentConcurrency())
        assertEquals(15_000L, controller.remainingCooldownMs())

        // Verify withAdaptivePermit genuinely restricts in-flight workers to 1 after 429
        val maxObserved = AtomicInteger(0)
        val current = AtomicInteger(0)
        (1..4).map {
            async(Dispatchers.Default) {
                controller.withAdaptivePermit {
                    val active = current.incrementAndGet()
                    maxObserved.updateAndGet { prev -> maxOf(prev, active) }
                    delay(20)
                    current.decrementAndGet()
                }
            }
        }.awaitAll()
        assertEquals(1, maxObserved.get())

        // 3 healthy calls scale concurrency back up from 1 -> 2
        controller.recordSuccess(500L)
        controller.recordSuccess(600L)
        controller.recordSuccess(700L)
        assertEquals(2, controller.currentConcurrency())

        // Retry 429 then timeout then succeed
        val html = makeHtml("Retryable sentence one.", "Retryable sentence two.")
        val attempt = AtomicInteger(0)
        val clock = AtomicLong(10_000L)
        val retryRes = BookChapterTranslator.translateChapterHtmlWithProvider(
            chapterHtml = html,
            chapterTitle = "Retry",
            profile = geminiProfile(maxConcurrency = 1),
            apiKey = "key",
            modelOverride = "",
            sourceLang = "en",
            targetLang = "es",
            options = BookChapterTranslationOptions(
                clock = { clock.get() },
                sleeper = { ms -> clock.addAndGet(ms) },
                concurrencyController = AdaptiveConcurrencyController(
                    maxUpperBound = 2,
                    initialWorkers = 1,
                    clock = { clock.get() },
                    sleeper = { ms -> clock.addAndGet(ms) }
                ),
                segmentTranslator = { segs, _ ->
                    when (attempt.incrementAndGet()) {
                        1 -> Result.failure(TranslationFailureException(TranslationErrorCategory.RATE_LIMIT, "429", true, 3_000L))
                        2 -> Result.failure(TranslationFailureException(TranslationErrorCategory.TIMEOUT, "timeout", true))
                        else -> Result.success(segs.associate { it.id to "OK:${it.text}" })
                    }
                }
            ),
            onProgress = {}
        )
        assertTrue(retryRes.isSuccess)
        val ok = retryRes.getOrThrow() as BookChapterTranslationRun.Completed
        assertEquals(3, attempt.get())
        assertTrue(ok.outcome.retryCount >= 2)

        // Fatal AUTH stops immediately without retrying
        val authAttempts = AtomicInteger(0)
        val authRes = BookChapterTranslator.translateChapterHtmlWithProvider(
            chapterHtml = html,
            chapterTitle = "Auth",
            profile = geminiProfile(maxConcurrency = 1),
            apiKey = "bad",
            modelOverride = "",
            sourceLang = "en",
            targetLang = "es",
            options = BookChapterTranslationOptions(
                segmentTranslator = { _, _ ->
                    authAttempts.incrementAndGet()
                    Result.failure(TranslationFailureException(TranslationErrorCategory.AUTH, "Clave API inválida (401)", false))
                }
            ),
            onProgress = {}
        )
        assertTrue(authRes.getOrThrow() is BookChapterTranslationRun.PartialFailure)
        assertEquals(1, authAttempts.get())
    }

    // 7. Pause, resume, and cancel
    @Test
    fun pauseResumeAndCancel_gateBlocksWorkExcludesPausedTimeAndKeepsCache() {
        withTempDir { dir ->
            runBlocking {
                val fakeNow = AtomicLong(1_000L)
                val gate = BookTranslationPauseGate(clock = { fakeNow.get() })
                gate.pause()
                assertTrue(gate.isPaused)
                fakeNow.addAndGet(5_000L)
                gate.resume()
                assertFalse(gate.isPaused)
                assertEquals(5_000L, gate.totalPausedMs())

                // Speed/ETA returns null below threshold (1.5s or <2 segments)
                val early = BookChapterTranslator.computeSpeedAndEta(
                    activeElapsedMs = 800L,
                    newlyTranslatedSegments = 1,
                    newlyTranslatedChars = 100L,
                    remainingSegments = 10
                )
                assertNull(early.first)
                assertNull(early.third)

                // Above threshold returns accurate estimates
                val steady = BookChapterTranslator.computeSpeedAndEta(
                    activeElapsedMs = 10_000L,
                    newlyTranslatedSegments = 10,
                    newlyTranslatedChars = 1_000L,
                    remainingSegments = 20
                )
                assertNotNull(steady.first)
                assertEquals(60.0, steady.first!!, 0.5)
                assertEquals(20_000L, steady.third)

                // Pause during live chapter translation blocks chunk 1 until resumed
                val cache = BookTranslationCache(dir)
                val liveGate = BookTranslationPauseGate()
                val html = makeHtml("Alpha one.", "Alpha two.", "Beta one.", "Beta two.")
                val secondStarted = AtomicInteger(0)
                val firstFinished = CompletableDeferred<Unit>()

                val job = async(Dispatchers.Default) {
                    BookChapterTranslator.translateChapterHtmlWithProvider(
                        chapterHtml = html,
                        chapterTitle = "Pause",
                        profile = geminiProfile(maxConcurrency = 1),
                        apiKey = "key",
                        modelOverride = "",
                        sourceLang = "en",
                        targetLang = "es",
                        options = BookChapterTranslationOptions(
                            cache = cache,
                            pauseGate = liveGate,
                            maxSegmentsPerChunkOverride = 2,
                            segmentTranslator = { segs, _ ->
                                if (segs.any { it.text.contains("Alpha one") }) {
                                    liveGate.pause()
                                    firstFinished.complete(Unit)
                                } else {
                                    secondStarted.incrementAndGet()
                                }
                                Result.success(segs.associate { it.id to "ES:${it.text}" })
                            }
                        ),
                        onProgress = {}
                    )
                }

                firstFinished.await()
                delay(120)
                assertEquals(0, secondStarted.get())
                liveGate.resume()
                val finished = job.await()
                assertTrue(finished.getOrThrow() is BookChapterTranslationRun.Completed)
                assertEquals(1, secondStarted.get())
                assertTrue(cache.getStats().entryCount >= 4)
            }
        }
    }

    // 8. Original paragraph order preserved under out-of-order concurrent completion
    @Test
    fun concurrentOutOfOrderCompletion_preservesOriginalParagraphOrder() = runBlocking {
        val html = makeHtml(
            "ORDER_0 first line.",
            "ORDER_1 second line.",
            "ORDER_2 third line.",
            "ORDER_3 fourth line.",
            "ORDER_4 fifth line.",
            "ORDER_5 sixth line."
        )
        val res = BookChapterTranslator.translateChapterHtmlWithProvider(
            chapterHtml = html,
            chapterTitle = "Order",
            profile = geminiProfile(maxConcurrency = 3),
            apiKey = "key",
            modelOverride = "",
            sourceLang = "en",
            targetLang = "es",
            options = BookChapterTranslationOptions(
                maxSegmentsPerChunkOverride = 2,
                segmentTranslator = { segs, _ ->
                    // Make earliest chunk finish last
                    when {
                        segs.any { it.text.startsWith("ORDER_0") } -> delay(90)
                        segs.any { it.text.startsWith("ORDER_2") } -> delay(45)
                        else -> delay(5)
                    }
                    Result.success(segs.associate { it.id to "TX_${it.text}" })
                }
            ),
            onProgress = {}
        )
        val outHtml = (res.getOrThrow() as BookChapterTranslationRun.Completed).outcome.translatedHtml
        var prevIdx = -1
        for (i in 0..5) {
            val idx = outHtml.indexOf("TX_ORDER_$i")
            assertTrue("Missing TX_ORDER_$i", idx > prevIdx)
            prevIdx = idx
        }
    }

    // 9. No omitted/duplicated content + split-paragraph counting + cache isolation
    @Test
    fun noOmittedOrDuplicatedContent_retriesMissingOnlyBisectsAndIsolatesCache() {
        withTempDir { dir ->
            runBlocking {
                val html = makeHtml(
                    "Seg A unique.",
                    "Seg B unique.",
                    "Seg C unique.",
                    "Seg D unique."
                )
                val callSizes = Collections.synchronizedList(mutableListOf<Int>())
                val requestedIds = Collections.synchronizedList(mutableListOf<List<String>>())
                val firstCall = AtomicInteger(0)

                val res = BookChapterTranslator.translateChapterHtmlWithProvider(
                    chapterHtml = html,
                    chapterTitle = "Integrity",
                    profile = geminiProfile(maxConcurrency = 1),
                    apiKey = "key",
                    modelOverride = "",
                    sourceLang = "en",
                    targetLang = "es",
                    options = BookChapterTranslationOptions(
                        maxSegmentsPerChunkOverride = 4,
                        segmentTranslator = { segs, _ ->
                            callSizes.add(segs.size)
                            requestedIds.add(segs.map { it.id })
                            val n = firstCall.incrementAndGet()
                            if (n == 1) {
                                // Drop the last two segments via PartialTranslationException
                                val partial = segs.take(2).associate { it.id to "ES:${it.text}" }
                                Result.failure(
                                    PartialTranslationException(
                                        partial,
                                        TranslationFailureException(TranslationErrorCategory.PARSE_ERROR, "Omitted", true)
                                    )
                                )
                            } else {
                                Result.success(segs.associate { it.id to "ES:${it.text}" })
                            }
                        }
                    ),
                    onProgress = {}
                )
                val completed = res.getOrThrow() as BookChapterTranslationRun.Completed
                assertEquals(4, completed.outcome.translatedSegmentsCount)
                // Second call must ONLY ask for the 2 missing IDs, not all 4
                assertEquals(2, callSizes[1])
                assertTrue(requestedIds[1].none { it in requestedIds[0].take(2) })
                assertTrue(completed.outcome.translatedHtml.contains("ES:Seg D unique."))

                // Split-paragraph block counting requires ALL __part_X segments
                val blocks = listOf(
                    ExtractedBookBlock("b0", "p", "<!--0-->", "long", "long"),
                    ExtractedBookBlock("b1", "p", "<!--1-->", "short", "short")
                )
                val chunks = listOf(
                    BookChunkWorkItem(
                        chunkIndex = 0,
                        segments = listOf(
                            BookSegmentTranslationInput("b0__part_0", "part 0", "p"),
                            BookSegmentTranslationInput("b0__part_1", "part 1", "p"),
                            BookSegmentTranslationInput("b1", "short", "p")
                        ),
                        status = BookChunkStatus.PENDING
                    )
                )
                assertEquals(
                    1,
                    BookChapterTranslator.countCompletedBlocks(
                        blocks,
                        mapOf("b0__part_0" to "p0", "b1" to "corto"),
                        chunks
                    )
                )
                assertEquals(
                    2,
                    BookChapterTranslator.countCompletedBlocks(
                        blocks,
                        mapOf("b0__part_0" to "p0", "b0__part_1" to "p1", "b1" to "corto"),
                        chunks
                    )
                )

                // Cache isolation by sourceLang, targetLang, and engineKey
                val cache = BookTranslationCache(dir)
                val geminiKey = BookTranslationCache.buildEngineKey(geminiProfile(), "gemini-2.5-flash")
                val mlKitKey = BookTranslationCache.buildEngineKey(mlKitProfile(), "ML Kit (Sin conexión)")
                val freeKey = BookTranslationCache.buildEngineKey(
                    DEFAULT_TRANSLATION_PROVIDERS.first { it.id == FREE_BUILTIN_PROVIDER_ID },
                    ""
                )
                cache.putSegmentsBatch("en", "es", geminiKey, mapOf("Hello world" to "Hola mundo (Gemini)"))
                cache.putSegmentsBatch("en", "es", mlKitKey, mapOf("Hello world" to "Hola mundo (ML Kit)"))
                cache.putSegmentsBatch("en", "fr", geminiKey, mapOf("Hello world" to "Bonjour le monde"))
                cache.putSegmentsBatch("ja", "es", geminiKey, mapOf("Hello world" to "Hola desde JA"))

                assertEquals("Hola mundo (Gemini)", cache.getSegment("en", "es", geminiKey, "Hello world"))
                assertEquals("Hola mundo (ML Kit)", cache.getSegment("en", "es", mlKitKey, "Hello world"))
                assertEquals("Bonjour le monde", cache.getSegment("en", "fr", geminiKey, "Hello world"))
                assertEquals("Hola desde JA", cache.getSegment("ja", "es", geminiKey, "Hello world"))
                assertNull(cache.getSegment("en", "es", freeKey, "Hello world"))

                // Glossary tracker ignores stop words and records recurring proper nouns
                val glossary = BookGlossaryTracker()
                glossary.recordTranslatedPairs(
                    mapOf("1" to "Soon, Elena Frost met Elena Frost in Eldervale."),
                    mapOf("1" to "Pronto, Elena Frost conoció a Elena Frost en Eldervale.")
                )
                glossary.recordTranslatedPairs(
                    mapOf("2" to "And Eldervale remembered The Legend."),
                    mapOf("2" to "Y Eldervale recordó The Legend.")
                )
                val snap = glossary.snapshot()
                assertTrue(snap.containsKey("Eldervale"))
                assertFalse(snap.containsKey("The"))
            }
        }
    }
}
