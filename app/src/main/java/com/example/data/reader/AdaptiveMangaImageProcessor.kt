package com.example.data.reader

import android.graphics.Bitmap
import android.os.Build
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

data class TileRegionSpec(
    val index: Int,
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int
) {
    val width: Int get() = (right - left).coerceAtLeast(0)
    val height: Int get() = (bottom - top).coerceAtLeast(0)
}

data class MangaImageInspection(
    val originalWidth: Int,
    val originalHeight: Int,
    val analysisWidth: Int,
    val analysisHeight: Int,
    val megapixels: Float,
    val isExtremeLongStrip: Boolean,
    val isExtremeWide: Boolean,
    val needsTiling: Boolean,
    val tiles: List<TileRegionSpec>
)

data class PreparedMangaAnalysisBitmap(
    val bitmap: Bitmap,
    val ownsBitmap: Boolean,
    val originalWidth: Int,
    val originalHeight: Int,
    val inspection: MangaImageInspection
)

/**
 * Inspects manga page dimensions and aspect ratios prior to OCR without modifying
 * the original file on disk. Generates overlapping tiles for long webtoons, ultra-wide
 * double spreads, or very large images so text bubbles along seams are cleanly detected.
 */
object AdaptiveMangaImageProcessor {

    private const val MAX_ANALYSIS_WIDTH = 3000
    private const val MAX_ANALYSIS_PIXELS = 22_000_000L
    private const val SINGLE_PASS_MAX_W = 2200
    private const val SINGLE_PASS_MAX_H = 2600
    private const val SINGLE_PASS_MAX_PIXELS = 5_400_000L

    fun inspectAndPlanTiles(
        originalWidth: Int,
        originalHeight: Int,
        tileMaxWidth: Int = 2000,
        tileMaxHeight: Int = 2000,
        overlapFraction: Float = 0.14f
    ): MangaImageInspection {
        val safeW = originalWidth.coerceAtLeast(1)
        val safeH = originalHeight.coerceAtLeast(1)
        val mp = (safeW.toLong() * safeH.toLong()) / 1_000_000f

        var scale = 1f
        if (safeW > MAX_ANALYSIS_WIDTH) {
            scale = min(scale, MAX_ANALYSIS_WIDTH.toFloat() / safeW.toFloat())
        }
        val totalPixels = safeW.toLong() * safeH.toLong()
        if (totalPixels > MAX_ANALYSIS_PIXELS) {
            val pxScale = kotlin.math.sqrt(MAX_ANALYSIS_PIXELS.toFloat() / totalPixels.toFloat())
            scale = min(scale, pxScale)
        }

        val analysisW = (safeW * scale).roundToInt().coerceAtLeast(1)
        val analysisH = (safeH * scale).roundToInt().coerceAtLeast(1)
        val ratioHOverW = analysisH.toFloat() / analysisW.toFloat()
        val ratioWOverH = analysisW.toFloat() / analysisH.toFloat()

        val isLongStrip = analysisH > SINGLE_PASS_MAX_H || (ratioHOverW > 2.8f && analysisH > 1900)
        val isWide = analysisW > SINGLE_PASS_MAX_W || (ratioWOverH > 2.2f && analysisW > 1800)
        val isLargePx = (analysisW.toLong() * analysisH.toLong()) > SINGLE_PASS_MAX_PIXELS
        val needsTiling = isLongStrip || isWide || isLargePx

        val tiles = if (!needsTiling) {
            listOf(TileRegionSpec(0, 0, 0, analysisW, analysisH))
        } else {
            planOverlappingGridTiles(
                width = analysisW,
                height = analysisH,
                tileMaxWidth = tileMaxWidth.coerceAtLeast(512),
                tileMaxHeight = tileMaxHeight.coerceAtLeast(512),
                overlapFraction = overlapFraction.coerceIn(0.05f, 0.30f)
            )
        }

        return MangaImageInspection(
            originalWidth = safeW,
            originalHeight = safeH,
            analysisWidth = analysisW,
            analysisHeight = analysisH,
            megapixels = mp,
            isExtremeLongStrip = isLongStrip,
            isExtremeWide = isWide,
            needsTiling = tiles.size > 1,
            tiles = tiles
        )
    }

    internal fun planOverlappingGridTiles(
        width: Int,
        height: Int,
        tileMaxWidth: Int,
        tileMaxHeight: Int,
        overlapFraction: Float
    ): List<TileRegionSpec> {
        val xSpans = axisSpans(width, tileMaxWidth, overlapFraction)
        val ySpans = axisSpans(height, tileMaxHeight, overlapFraction)
        val out = ArrayList<TileRegionSpec>(xSpans.size * ySpans.size)
        var idx = 0
        for ((y0, y1) in ySpans) {
            for ((x0, x1) in xSpans) {
                out += TileRegionSpec(
                    index = idx++,
                    left = x0,
                    top = y0,
                    right = x1,
                    bottom = y1
                )
            }
        }
        return out
    }

    private fun axisSpans(total: Int, maxTile: Int, overlapFraction: Float): List<Pair<Int, Int>> {
        if (total <= maxTile) return listOf(0 to total)
        val overlap = (maxTile * overlapFraction).roundToInt().coerceIn(48, maxTile / 3)
        val step = (maxTile - overlap).coerceAtLeast(maxTile / 2)
        val spans = ArrayList<Pair<Int, Int>>()
        var start = 0
        while (start < total) {
            val end = (start + maxTile).coerceAtMost(total)
            val adjustedStart = if (end == total) (total - maxTile).coerceAtLeast(0) else start
            if (spans.isEmpty() || spans.last().first != adjustedStart || spans.last().second != end) {
                spans += adjustedStart to end
            }
            if (end >= total) break
            start += step
        }
        return spans
    }

    fun mapTileBoxToAnalysisSpace(
        boxInTile: MangaBox,
        tile: TileRegionSpec,
        analysisWidth: Int,
        analysisHeight: Int
    ): MangaBox {
        return MangaBox(
            left = (boxInTile.left + tile.left).coerceIn(0, analysisWidth),
            top = (boxInTile.top + tile.top).coerceIn(0, analysisHeight),
            right = (boxInTile.right + tile.left).coerceIn(0, analysisWidth),
            bottom = (boxInTile.bottom + tile.top).coerceIn(0, analysisHeight)
        )
    }

    /**
     * Removes duplicate OCR detections captured across overlapping tile boundaries.
     */
    fun deduplicateTileCandidates(candidates: List<RawTextLineCandidate>): List<RawTextLineCandidate> {
        if (candidates.size <= 1) return candidates
        val kept = ArrayList<RawTextLineCandidate>(candidates.size)

        for (candidate in candidates) {
            val normCand = normalizeForDedup(candidate.text)
            var matchedIndex = -1
            for (i in kept.indices) {
                val existing = kept[i]
                if (!candidate.box.intersects(existing.box)) continue
                val interArea = candidate.box.intersectionArea(existing.box)
                val minArea = min(candidate.box.area, existing.box.area).coerceAtLeast(1L)
                val overlapFrac = interArea.toFloat() / minArea.toFloat()
                if (overlapFrac < 0.36f) continue

                val normExist = normalizeForDedup(existing.text)
                val textMatches = normCand == normExist ||
                    (normCand.length >= 3 && normExist.contains(normCand)) ||
                    (normExist.length >= 3 && normCand.contains(normExist)) ||
                    characterOverlapRatio(normCand, normExist) >= 0.65f
                if (textMatches) {
                    matchedIndex = i
                    break
                }
            }

            if (matchedIndex < 0) {
                kept += candidate
            } else {
                val existing = kept[matchedIndex]
                // Prefer candidate with more recognized characters or larger clean box
                val candScore = candidate.text.trim().length * 10L + candidate.box.area / 100L
                val existScore = existing.text.trim().length * 10L + existing.box.area / 100L
                if (candScore > existScore) {
                    kept[matchedIndex] = candidate
                }
            }
        }
        return kept
    }

    private fun normalizeForDedup(text: String): String {
        return text.lowercase()
            .replace(Regex("[\\s\\p{Punct}]+"), "")
            .trim()
    }

    private fun characterOverlapRatio(a: String, b: String): Float {
        if (a.isEmpty() || b.isEmpty()) return 0f
        val shorter = if (a.length <= b.length) a else b
        val longer = if (a.length <= b.length) b else a
        var hits = 0
        for (ch in shorter) {
            if (longer.indexOf(ch) >= 0) hits++
        }
        return hits.toFloat() / shorter.length.toFloat()
    }

    fun prepareAnalysisBitmap(rawBitmap: Bitmap): PreparedMangaAnalysisBitmap {
        val origW = rawBitmap.width.coerceAtLeast(1)
        val origH = rawBitmap.height.coerceAtLeast(1)
        val inspection = inspectAndPlanTiles(origW, origH)

        var softwareBitmap = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            rawBitmap.config == Bitmap.Config.HARDWARE
        ) {
            rawBitmap.copy(Bitmap.Config.ARGB_8888, false)
        } else {
            rawBitmap
        }
        var ownsBitmap = softwareBitmap !== rawBitmap

        if (inspection.analysisWidth != origW || inspection.analysisHeight != origH) {
            val scaled = Bitmap.createScaledBitmap(
                softwareBitmap,
                inspection.analysisWidth,
                inspection.analysisHeight,
                true
            )
            if (ownsBitmap && scaled !== softwareBitmap && !softwareBitmap.isRecycled) {
                softwareBitmap.recycle()
            }
            softwareBitmap = scaled
            ownsBitmap = scaled !== rawBitmap
        }

        return PreparedMangaAnalysisBitmap(
            bitmap = softwareBitmap,
            ownsBitmap = ownsBitmap,
            originalWidth = origW,
            originalHeight = origH,
            inspection = inspection
        )
    }

    fun createTileBitmap(source: Bitmap, tile: TileRegionSpec): Bitmap {
        val safeL = tile.left.coerceIn(0, (source.width - 1).coerceAtLeast(0))
        val safeT = tile.top.coerceIn(0, (source.height - 1).coerceAtLeast(0))
        val safeW = tile.width.coerceIn(1, (source.width - safeL).coerceAtLeast(1))
        val safeH = tile.height.coerceIn(1, (source.height - safeT).coerceAtLeast(1))
        return Bitmap.createBitmap(source, safeL, safeT, safeW, safeH)
    }
}
