package com.example.data.parser

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import com.example.data.model.MangaChapter
import com.example.data.model.MangaItem
import com.example.data.model.ReadingDirection
import com.example.data.model.ReadingStatus
import com.example.data.model.Series
import com.example.data.model.StorageType
import com.example.data.model.SupportedFormat
import java.io.File
import java.io.FileOutputStream

object SampleMangaGenerator {

    fun createSamplePageBitmap(
        pageNumber: Int,
        totalPages: Int,
        title: String,
        isWebtoon: Boolean = false
    ): Bitmap {
        val width = if (isWebtoon) 800 else 900
        val height = if (isWebtoon) 1500 else 1280
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)

        if (isWebtoon) {
            paint.shader = LinearGradient(
                0f, 0f, 0f, height.toFloat(),
                intArrayOf(Color.parseColor("#0A0A14"), Color.parseColor("#161329"), Color.parseColor("#0A0A14")),
                floatArrayOf(0f, 0.5f, 1f),
                Shader.TileMode.CLAMP
            )
            canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), paint)
            paint.shader = null

            val panelColors = listOf("#1E1B4B", "#2E1065", "#312E81", "#172554")
            val pColor = Color.parseColor(panelColors[pageNumber % panelColors.size])

            // Panel 1
            paint.style = Paint.Style.FILL
            paint.color = pColor
            canvas.drawRoundRect(RectF(40f, 60f, 760f, 460f), 20f, 20f, paint)
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 4f
            paint.color = Color.parseColor("#8B5CF6")
            canvas.drawRoundRect(RectF(40f, 60f, 760f, 460f), 20f, 20f, paint)

            paint.style = Paint.Style.FILL
            paint.color = Color.parseColor("#A78BFA")
            canvas.drawCircle(400f, 230f, 88f, paint)

            paint.color = Color.WHITE
            paint.textSize = 28f
            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            paint.textAlign = Paint.Align.CENTER
            canvas.drawText("$title — Panel $pageNumber.1", 400f, 410f, paint)

            // Panel 2
            paint.style = Paint.Style.FILL
            paint.color = Color.parseColor("#0F172A")
            canvas.drawRoundRect(RectF(40f, 500f, 760f, 980f), 20f, 20f, paint)
            paint.style = Paint.Style.STROKE
            paint.color = Color.parseColor("#38BDF8")
            canvas.drawRoundRect(RectF(40f, 500f, 760f, 980f), 20f, 20f, paint)

            // Speech bubble
            paint.style = Paint.Style.FILL
            paint.color = Color.WHITE
            canvas.drawRoundRect(RectF(95f, 555f, 545f, 680f), 26f, 26f, paint)

            paint.color = Color.parseColor("#0F172A")
            paint.textSize = 22f
            paint.textAlign = Paint.Align.LEFT
            canvas.drawText("¡El portal dimensional se ha abierto!", 122f, 605f, paint)
            canvas.drawText("Página $pageNumber de $totalPages.", 122f, 642f, paint)

            // Action lines
            paint.color = Color.argb(110, 236, 72, 153)
            paint.strokeWidth = 3f
            for (i in 0 until 8) {
                canvas.drawLine(80f + i * 80f, 720f, 120f + i * 80f, 940f, paint)
            }

            // Panel 3
            paint.style = Paint.Style.FILL
            paint.color = Color.parseColor("#18181B")
            canvas.drawRoundRect(RectF(40f, 1020f, 760f, 1410f), 20f, 20f, paint)
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 4f
            paint.color = Color.parseColor("#EC4899")
            canvas.drawRoundRect(RectF(40f, 1020f, 760f, 1410f), 20f, 20f, paint)

            paint.style = Paint.Style.FILL
            paint.color = Color.parseColor("#F472B6")
            paint.textSize = 28f
            paint.textAlign = Paint.Align.CENTER
            canvas.drawText("⚡ ¡DESPERTAR NIVEL ${pageNumber + 2}! ⚡", 400f, 1215f, paint)

            paint.color = Color.parseColor("#71717A")
            paint.textSize = 18f
            paint.typeface = Typeface.MONOSPACE
            canvas.drawText("Kuro Library Reader · Scroll Vertical · $pageNumber/$totalPages", 400f, 1465f, paint)
        } else {
            // B&W Manga Style
            canvas.drawColor(Color.WHITE)

            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 4f
            paint.color = Color.BLACK
            canvas.drawRect(36f, 36f, width - 36f, height - 36f, paint)

            // Top Right Panel (RTL)
            paint.style = Paint.Style.FILL
            paint.color = Color.parseColor("#18181B")
            canvas.drawRect(480f, 50f, 850f, 410f, paint)
            paint.style = Paint.Style.STROKE
            paint.color = Color.BLACK
            canvas.drawRect(480f, 50f, 850f, 410f, paint)

            paint.style = Paint.Style.FILL
            paint.color = Color.parseColor("#F43F5E")
            canvas.drawCircle(665f, 200f, 70f, paint)

            paint.color = Color.WHITE
            paint.textSize = 24f
            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            paint.textAlign = Paint.Align.CENTER
            canvas.drawText("¡GIRI GIRI!", 665f, 330f, paint)

            // Top Left Panel
            paint.style = Paint.Style.FILL
            paint.color = Color.parseColor("#F4F4F5")
            canvas.drawRect(50f, 50f, 460f, 410f, paint)
            paint.style = Paint.Style.STROKE
            paint.color = Color.BLACK
            canvas.drawRect(50f, 50f, 460f, 410f, paint)

            paint.style = Paint.Style.FILL
            paint.color = Color.BLACK
            paint.textSize = 20f
            paint.typeface = Typeface.create(Typeface.SERIF, Typeface.ITALIC)
            canvas.drawText("«El silencio envolvía la academia...»", 255f, 235f, paint)

            // Center Big Panel
            paint.shader = RadialGradient(
                450f, 650f, 350f,
                Color.WHITE, Color.parseColor("#D4D4D8"),
                Shader.TileMode.CLAMP
            )
            canvas.drawRect(52f, 432f, 848f, 868f, paint)
            paint.shader = null
            paint.style = Paint.Style.STROKE
            paint.color = Color.BLACK
            canvas.drawRect(50f, 430f, 850f, 870f, paint)

            // Katakana SFX
            paint.style = Paint.Style.FILL
            paint.color = Color.BLACK
            paint.textSize = 68f
            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            canvas.drawText("ドドドドド", 450f, 660f, paint)
            paint.textSize = 22f
            canvas.drawText("$title — Página $pageNumber / $totalPages", 450f, 730f, paint)

            // Speech bubble
            paint.color = Color.WHITE
            canvas.drawOval(RectF(160f, 480f, 480f, 590f), paint)
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 2.5f
            paint.color = Color.BLACK
            canvas.drawOval(RectF(160f, 480f, 480f, 590f), paint)

            paint.style = Paint.Style.FILL
            paint.textSize = 18f
            paint.typeface = Typeface.DEFAULT
            canvas.drawText("\"No permitiré que caiga", 320f, 526f, paint)
            canvas.drawText("este santuario ancestral.\"", 320f, 554f, paint)

            // Bottom Panel
            paint.color = Color.parseColor("#09090B")
            canvas.drawRect(50f, 890f, 850f, 1210f, paint)
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 4f
            paint.color = Color.BLACK
            canvas.drawRect(50f, 890f, 850f, 1210f, paint)

            paint.style = Paint.Style.FILL
            paint.color = Color.parseColor("#A855F7")
            paint.textSize = 26f
            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            canvas.drawText("KATANA DE LA LUNA NEGRA · CORTE FINAL", 450f, 1040f, paint)

            paint.color = Color.parseColor("#71717A")
            paint.textSize = 15f
            paint.typeface = Typeface.MONOSPACE
            canvas.drawText("Página $pageNumber · Kuro Library Manga Reader", 450f, 1180f, paint)
        }

        return bitmap
    }

    fun saveCoverToDisk(context: Context, id: String, title: String, isWebtoon: Boolean, totalPages: Int): String {
        val coversDir = File(context.filesDir, "kuro_covers").apply { mkdirs() }
        val file = File(coversDir, "${id}_cover.jpg")
        val bmp = createSamplePageBitmap(1, totalPages, title, isWebtoon)
        FileOutputStream(file).use { out ->
            bmp.compress(Bitmap.CompressFormat.JPEG, 85, out)
        }
        bmp.recycle()
        return file.absolutePath
    }

    fun create500PageSample(context: Context): MangaItem {
        val coverPath = saveCoverToDisk(context, "sample-manga-500", "Kuro Chronicles: Tomo Maestro", false, 500)
        val now = System.currentTimeMillis()
        return MangaItem(
            id = "sample-manga-500",
            title = "Kuro Chronicles: Tomo Maestro (500 Páginas)",
            originalFilename = "Kuro_Chronicles_Tomo_Maestro_500P.cbz",
            author = "Kenji Takahashi & Kuro Studio",
            description = "Edición especial de 500 páginas continuas para verificar la navegación completa: avance más allá de la página 15, saltos a páginas intermedias (pág 15, 250, 480, 500) y cero saturación de memoria.",
            format = SupportedFormat.CBZ,
            coverPath = coverPath,
            pageCount = 500,
            currentPage = 1,
            lastReadDate = now,
            addedDate = now - 3600_000L * 12,
            status = ReadingStatus.READING,
            collections = listOf("manga", "favorites"),
            tags = listOf("500 Páginas", "Tomo Completo", "Acción", "Seinen"),
            genre = "Acción y Fantasía",
            readingDirection = ReadingDirection.RTL,
            fileSize = 49_500_000L,
            isFavorite = true,
            seriesId = "series-kuro-no-ha",
            volumeNumber = 3,
            volumeLabel = "Tomo Especial — 500 Páginas",
            orderIndex = 2,
            storageType = StorageType.INTERNAL,
            isAvailable = true,
            chapters = listOf(
                MangaChapter(
                    id = "sample-500-ch-1",
                    mangaId = "sample-manga-500",
                    title = "Tomo Maestro Completo (500 Páginas)",
                    chapterNumber = 3,
                    pageCount = 500,
                    currentPage = 1,
                    isRead = false
                )
            )
        )
    }

    fun generateSamplePack(context: Context): Pair<List<MangaItem>, List<Series>> {
        val now = System.currentTimeMillis()
        val cover1 = saveCoverToDisk(context, "sample-manga-1", "Kuro no Ha: Tomo 1", false, 12)
        val cover1b = saveCoverToDisk(context, "sample-manga-1b", "Kuro no Ha: Tomo 2", false, 10)
        val cover2 = saveCoverToDisk(context, "sample-manga-2", "Solo Reborn", true, 10)
        val manga500 = create500PageSample(context)

        val manga1 = MangaItem(
            id = "sample-manga-1",
            title = "Kuro no Ha: Tomo 1",
            originalFilename = "Kuro_no_Ha_Tomo_01.cbz",
            author = "Kenji Takahashi",
            description = "En un Japón feudal sumido en la oscuridad, un guerrero maldito empuña la katana de la luna negra para liberar a los pueblos de los espíritus errantes.",
            format = SupportedFormat.CBZ,
            coverPath = cover1,
            pageCount = 12,
            currentPage = 4,
            lastReadDate = now - 3600_000L * 2,
            addedDate = now - 3600_000L * 72,
            status = ReadingStatus.READING,
            collections = listOf("manga", "favorites"),
            tags = listOf("Acción", "Samuráis", "Sobrenatural", "Seinen"),
            genre = "Acción y Fantasía",
            readingDirection = ReadingDirection.RTL,
            fileSize = 18_450_000L,
            isFavorite = true,
            seriesId = "series-kuro-no-ha",
            volumeNumber = 1,
            volumeLabel = "Tomo 1 — El Despertar",
            orderIndex = 0,
            storageType = StorageType.INTERNAL,
            isAvailable = true,
            chapters = listOf(
                MangaChapter(
                    id = "sample-1-ch-1",
                    mangaId = "sample-manga-1",
                    title = "Capítulo 01: La Hoja Que Despierta",
                    chapterNumber = 1,
                    pageCount = 12,
                    currentPage = 4,
                    isRead = false
                )
            )
        )

        val manga1b = MangaItem(
            id = "sample-manga-1b",
            title = "Kuro no Ha: Tomo 2",
            originalFilename = "Kuro_no_Ha_Tomo_02.cbz",
            author = "Kenji Takahashi",
            description = "Continuación del viaje de Kenji adentrándose en el bosque de los diez mil cuervos donde aguardan los doce generales de sombra.",
            format = SupportedFormat.CBZ,
            coverPath = cover1b,
            pageCount = 10,
            currentPage = 1,
            lastReadDate = 0L,
            addedDate = now - 3600_000L * 48,
            status = ReadingStatus.PLAN_TO_READ,
            collections = listOf("manga"),
            tags = listOf("Acción", "Samuráis", "Seinen"),
            genre = "Acción y Fantasía",
            readingDirection = ReadingDirection.RTL,
            fileSize = 16_200_000L,
            isFavorite = false,
            seriesId = "series-kuro-no-ha",
            volumeNumber = 2,
            volumeLabel = "Tomo 2 — El Bosque de los Cuervos",
            orderIndex = 1,
            storageType = StorageType.INTERNAL,
            isAvailable = true,
            chapters = listOf(
                MangaChapter(
                    id = "sample-1b-ch-1",
                    mangaId = "sample-manga-1b",
                    title = "Capítulo 02: Los Cuervos Carmesí",
                    chapterNumber = 2,
                    pageCount = 10,
                    currentPage = 1,
                    isRead = false
                )
            )
        )

        val manga2 = MangaItem(
            id = "sample-manga-2",
            title = "Solo Reborn: El Despertar del Monarca",
            originalFilename = "Solo_Reborn_Ch001.pdf",
            author = "Sung Jin & Studio Red",
            description = "Tras la aparición de mazmorras colosales en Seúl, un cazador de rango E recibe un sistema secreto que le permite subir de nivel sin límites.",
            format = SupportedFormat.PDF,
            coverPath = cover2,
            pageCount = 10,
            currentPage = 3,
            lastReadDate = now - 3600_000L * 8,
            addedDate = now - 3600_000L * 24,
            status = ReadingStatus.READING,
            collections = listOf("manhwa"),
            tags = listOf("Webtoon", "Mazmorras", "Superación", "Manhwa", "Aventuras"),
            genre = "Manhwa / Webtoon",
            readingDirection = ReadingDirection.WEBTOON,
            fileSize = 24_500_000L,
            isFavorite = false,
            storageType = StorageType.REFERENCE,
            isAvailable = true,
            chapters = listOf(
                MangaChapter(
                    id = "sample-2-ch-1",
                    mangaId = "sample-manga-2",
                    title = "Prólogo & Capítulo 01: El Rango Más Débil",
                    chapterNumber = 1,
                    pageCount = 10,
                    currentPage = 3,
                    isRead = false
                )
            )
        )

        val seriesKuro = Series(
            id = "series-kuro-no-ha",
            title = "Kuro no Ha: Espada Carmesí",
            author = "Kenji Takahashi",
            description = "La saga épica de los guerreros de la luna negra luchando contra espíritus malditos en el Japón feudal.",
            coverPath = cover1,
            genre = "Acción y Fantasía",
            tomeIds = listOf("sample-manga-1", "sample-manga-1b", "sample-manga-500"),
            sortBy = "manual",
            createdAt = now - 3600_000L * 72,
            updatedAt = now
        )

        return listOf(manga1, manga1b, manga2, manga500) to listOf(seriesKuro)
    }
}
