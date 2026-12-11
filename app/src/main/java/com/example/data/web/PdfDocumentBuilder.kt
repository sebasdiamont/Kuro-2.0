package com.example.data.web

import android.content.Context
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import com.example.data.audio.AudiobookChapterText
import com.example.data.model.MangaChapter
import com.example.data.model.MangaItem
import com.example.data.model.ReadingDirection
import com.example.data.model.ReadingStatus
import com.example.data.model.StorageType
import com.example.data.model.SupportedFormat
import com.example.data.system.AdaptiveResourceManager
import com.example.data.system.KuroDiagnostics
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.UUID

/**
 * Pure-Android PdfDocument generator that lays out translated UTF-8 sections/paragraphs
 * across crisp A4 pages with line-accurate pagination and atomic file commits.
 */
object PdfDocumentBuilder {

    private const val PAGE_WIDTH = 595
    private const val PAGE_HEIGHT = 842
    private const val MARGIN_LEFT = 46f
    private const val MARGIN_RIGHT = 46f
    private const val MARGIN_TOP = 54f
    private const val MARGIN_BOTTOM = 52f

    suspend fun createTranslatedPdfFile(
        context: Context,
        destFile: File,
        title: String,
        subtitle: String,
        sections: List<AudiobookChapterText>,
        onProgress: (done: Int, total: Int) -> Unit = { _, _ -> },
        isCancelledOrPaused: () -> Boolean = { false }
    ): Int = withContext(Dispatchers.IO) {
        if (sections.isEmpty() || sections.all { it.paragraphs.isEmpty() }) {
            throw IllegalArgumentException("No hay contenido de texto para generar el PDF.")
        }
        destFile.parentFile?.mkdirs()

        val estimatedBytes = sections.sumOf { s -> s.paragraphs.sumOf { it.length.toLong() } } * 3L + 512L * 1024L
        val diskCheck = AdaptiveResourceManager.ensureFreeSpace(context, estimatedBytes.coerceAtLeast(2L * 1024L * 1024L))
        if (!diskCheck.hasEnoughSpace) {
            throw IOException("Espacio insuficiente para generar el PDF (${diskCheck.availableBytes / (1024 * 1024)} MB libres).")
        }

        val contentWidth = (PAGE_WIDTH - MARGIN_LEFT - MARGIN_RIGHT).toInt()
        val maxY = PAGE_HEIGHT - MARGIN_BOTTOM

        val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(18, 18, 24)
            textSize = 20f
            typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD)
        }
        val subtitlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(92, 92, 108)
            textSize = 11f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        }
        val headingPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(28, 24, 48)
            textSize = 14.5f
            typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD)
        }
        val bodyPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(28, 28, 32)
            textSize = 11.5f
            typeface = Typeface.create(Typeface.SERIF, Typeface.NORMAL)
        }
        val chromePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(120, 120, 132)
            textSize = 9f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        }
        val dividerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(212, 212, 222)
            strokeWidth = 1f
        }

        var pageNumber = 0
        val doc = PdfDocument()
        try {
            var currentPage: PdfDocument.Page? = null
            var canvas: android.graphics.Canvas? = null
            var cursorY = MARGIN_TOP

            fun startNewPage() {
                currentPage?.let { prev ->
                    val footer = "Página $pageNumber"
                    val footerWidth = chromePaint.measureText(footer)
                    canvas?.drawText(footer, (PAGE_WIDTH - footerWidth) / 2f, PAGE_HEIGHT - 24f, chromePaint)
                    doc.finishPage(prev)
                }
                pageNumber++
                val pageInfo = PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, pageNumber).create()
                val newPage = doc.startPage(pageInfo)
                val c = newPage.canvas
                c.drawColor(Color.WHITE)
                if (pageNumber > 1) {
                    val header = title.take(64)
                    c.drawText(header, MARGIN_LEFT, 32f, chromePaint)
                    c.drawLine(MARGIN_LEFT, 38f, PAGE_WIDTH - MARGIN_RIGHT, 38f, dividerPaint)
                }
                currentPage = newPage
                canvas = c
                cursorY = MARGIN_TOP
            }

            fun drawStaticLayoutLineByLine(layout: StaticLayout, extraBottomGap: Float) {
                val lineCount = layout.lineCount
                for (lineIdx in 0 until lineCount) {
                    val lineTop = layout.getLineTop(lineIdx)
                    val lineBottom = layout.getLineBottom(lineIdx)
                    val lineHeight = (lineBottom - lineTop).toFloat()
                    if (cursorY + lineHeight > maxY) {
                        startNewPage()
                    }
                    val c = canvas ?: return
                    c.save()
                    c.clipRect(MARGIN_LEFT, cursorY - 1f, PAGE_WIDTH - MARGIN_RIGHT, cursorY + lineHeight + 1f)
                    c.translate(MARGIN_LEFT, cursorY - lineTop)
                    layout.draw(c)
                    c.restore()
                    cursorY += lineHeight
                }
                cursorY += extraBottomGap
            }

            startNewPage()

            // Page 1 cover header
            val titleLayout = StaticLayout.Builder.obtain(title.ifBlank { "Documento traducido" }, 0, title.ifBlank { "Documento traducido" }.length, titlePaint, contentWidth)
                .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                .setLineSpacing(2f, 1.15f)
                .build()
            drawStaticLayoutLineByLine(titleLayout, 6f)

            if (subtitle.isNotBlank()) {
                val subLayout = StaticLayout.Builder.obtain(subtitle, 0, subtitle.length, subtitlePaint, contentWidth)
                    .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                    .setLineSpacing(1f, 1.15f)
                    .build()
                drawStaticLayoutLineByLine(subLayout, 10f)
            }
            canvas?.drawLine(MARGIN_LEFT, cursorY, PAGE_WIDTH - MARGIN_RIGHT, cursorY, dividerPaint)
            cursorY += 16f

            val totalUnits = sections.sumOf { it.paragraphs.size }.coerceAtLeast(1)
            var doneUnits = 0

            sections.forEachIndexed { secIdx, section ->
                if (isCancelledOrPaused()) throw InterruptedException("Pausado o cancelado")

                val headingText = section.title.trim()
                if (headingText.isNotBlank() && (sections.size > 1 || !headingText.equals("Sección 1", ignoreCase = true))) {
                    if (cursorY > maxY - 96f) {
                        startNewPage()
                    } else if (secIdx > 0) {
                        cursorY += 10f
                    }
                    val headingLayout = StaticLayout.Builder.obtain(headingText, 0, headingText.length, headingPaint, contentWidth)
                        .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                        .setLineSpacing(2f, 1.2f)
                        .build()
                    drawStaticLayoutLineByLine(headingLayout, 8f)
                }

                section.paragraphs.forEach { para ->
                    if (isCancelledOrPaused()) throw InterruptedException("Pausado o cancelado")
                    val cleanPara = para.trim()
                    if (cleanPara.isNotEmpty()) {
                        val paraLayout = StaticLayout.Builder.obtain(cleanPara, 0, cleanPara.length, bodyPaint, contentWidth)
                            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                            .setLineSpacing(1.5f, 1.28f)
                            .build()
                        drawStaticLayoutLineByLine(paraLayout, 8f)
                    }
                    doneUnits++
                    if (doneUnits % 12 == 0 || doneUnits == totalUnits) {
                        onProgress(doneUnits, totalUnits)
                    }
                }
            }

            currentPage?.let { last ->
                val footer = "Página $pageNumber"
                val footerWidth = chromePaint.measureText(footer)
                canvas?.drawText(footer, (PAGE_WIDTH - footerWidth) / 2f, PAGE_HEIGHT - 24f, chromePaint)
                doc.finishPage(last)
            }

            AdaptiveResourceManager.writeFileAtomically(
                targetFile = destFile,
                validateStaging = ::validatePdfFile
            ) { tmp ->
                FileOutputStream(tmp).buffered(128 * 1024).use { bos ->
                    doc.writeTo(bos)
                    bos.flush()
                }
            }
        } finally {
            runCatching { doc.close() }
        }

        val verifiedPages = validateAndCountPdfPages(destFile)
        KuroDiagnostics.record(
            operation = "pdf_builder",
            stage = "GUARDADO_PDF",
            message = "PDF generado atómicamente ($verifiedPages págs., ${destFile.length() / 1024} KB)"
        )
        verifiedPages
    }

    suspend fun createTranslatedPdfMangaItem(
        context: Context,
        outputBaseName: String,
        displayTitle: String,
        author: String,
        description: String,
        coverPath: String,
        seriesId: String?,
        targetLang: String,
        sections: List<AudiobookChapterText>,
        onProgress: (done: Int, total: Int) -> Unit = { _, _ -> },
        isCancelledOrPaused: () -> Boolean = { false }
    ): MangaItem = withContext(Dispatchers.IO) {
        val id = "manga_tr_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(6)}"
        val cleanBase = outputBaseName.trim().ifBlank { displayTitle }
            .replace(Regex("[^a-zA-Z0-9._-]"), "_")
            .take(48)
            .ifBlank { "documento_traducido" }
        val filesDir = File(context.filesDir, "kuro_files").apply { mkdirs() }
        val pdfFile = File(filesDir, "${id}_${cleanBase}.pdf")

        val pageCount = createTranslatedPdfFile(
            context = context,
            destFile = pdfFile,
            title = displayTitle,
            subtitle = "Traducido en Kuro (${targetLang.uppercase()}) · ${author.ifBlank { "Documento" }}",
            sections = sections,
            onProgress = onProgress,
            isCancelledOrPaused = isCancelledOrPaused
        )

        val chapters = if (sections.size > 1) {
            sections.mapIndexed { idx, s ->
                MangaChapter(
                    id = "${id}_ch${idx + 1}",
                    mangaId = id,
                    title = s.title.ifBlank { "Sección ${idx + 1}" },
                    chapterNumber = idx + 1,
                    pageCount = 1,
                    currentPage = 1
                )
            }
        } else emptyList()

        MangaItem(
            id = id,
            title = displayTitle.trim().ifBlank { cleanBase },
            originalFilename = "$cleanBase.pdf",
            author = author.ifBlank { "Autor desconocido" },
            description = description,
            format = SupportedFormat.PDF,
            coverPath = coverPath,
            pageCount = pageCount,
            currentPage = 1,
            addedDate = System.currentTimeMillis(),
            status = ReadingStatus.PLAN_TO_READ,
            collections = listOf("manga"),
            tags = listOf("PDF", "Traducido"),
            readingDirection = ReadingDirection.LTR,
            fileSize = pdfFile.length(),
            chapters = chapters,
            seriesId = seriesId,
            storageType = StorageType.INTERNAL,
            isAvailable = true,
            fileUri = null,
            internalFilePath = pdfFile.absolutePath
        )
    }

    fun validatePdfFile(file: File): Boolean = validateAndCountPdfPages(file) > 0

    fun validateAndCountPdfPages(file: File): Int = runCatching {
        if (!file.exists() || !file.isFile || file.length() < 128L) return 0
        ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
            PdfRenderer(pfd).use { renderer -> renderer.pageCount }
        }
    }.getOrDefault(0)
}
