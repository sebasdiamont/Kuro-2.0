package com.example.data.reader

import android.graphics.Bitmap
import android.os.Build
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Detected unclaimed region candidate that Pass-1 OCR likely skipped:
 * speech bubbles, rectangular narration boxes, dark dialogue boxes, gray/colored
 * captions, or isolated high-contrast lettering clusters.
 */
data class MissedTextRegionCandidate(
    val cropBox: MangaBox,
    val isDarkInterior: Boolean,
    val confidenceScore: Float,
    val isFramedBox: Boolean
)

/**
 * Pure-Kotlin + fast scanline Android vision engine powering the "Experimental"
 * manga translator mode.
 *
 * Strategy (zero slowdown on normal pages, huge recall boost on missed boxes):
 * 1. Scans the already-computed [FastPageLuminanceGrid] (~2–5 ms in memory) to locate
 *    enclosed light/dark bubbles & narration rectangles that contain real glyph-stroke
 *    energy (transition density + ink contrast) but ZERO overlap with Pass-1 OCR boxes.
 * 2. Generates tiny cropped bitmaps ONLY for those missed regions (never re-running OCR
 *    on the full page), applying adaptive contrast stretch for faded/gray text and
 *    luminance inversion for white-on-black narration boxes so ML Kit reads them cleanly.
 * 3. Fuses multi-pass candidates seamlessly without duplicating Pass-1 detections.
 */
object ExperimentalMangaVisionEngine {

    private const val SCAN_MAX_GRID_W = 220
    private const val SCAN_MAX_GRID_H = 320
    private const val DEFAULT_MAX_REGIONS = 12
    private const val MIN_REGION_PX_W = 30
    private const val MIN_REGION_PX_H = 22

    /**
     * Scans [sampler] for unclaimed speech balloons, narration rectangles, and dark/inverted
     * dialogue boxes that contain text-like stroke energy and do not overlap [existingCandidates].
     */
    fun findMissedBubbleRegions(
        sampler: LuminanceSampler,
        existingCandidates: List<RawTextLineCandidate>,
        maxRegions: Int = DEFAULT_MAX_REGIONS
    ): List<MissedTextRegionCandidate> {
        val w = sampler.width
        val h = sampler.height
        if (w < 80 || h < 80 || maxRegions <= 0) return emptyList()

        // Tall webtoon/manhwa strips scan in overlapping vertical bands so thin borders stay crisp.
        if (h > (w * 2.4f).toInt() && h > 1900) {
            return scanTallStripInBands(sampler, existingCandidates, w, h, maxRegions)
        }

        return scanBand(
            sampler = sampler,
            existingCandidates = existingCandidates,
            pageW = w,
            bandTop = 0,
            bandHeight = h,
            maxRegions = maxRegions
        )
    }

    private fun scanTallStripInBands(
        sampler: LuminanceSampler,
        existingCandidates: List<RawTextLineCandidate>,
        w: Int,
        h: Int,
        maxRegions: Int
    ): List<MissedTextRegionCandidate> {
        val bandH = max(1600, (w * 2.1f).toInt()).coerceAtMost(h)
        val overlap = (bandH * 0.20f).roundToInt().coerceIn(240, 560)
        val step = (bandH - overlap).coerceAtLeast(600)
        val collected = ArrayList<MissedTextRegionCandidate>()

        var top = 0
        while (top < h) {
            val bot = min(h, top + bandH)
            val actualH = bot - top
            val found = scanBand(
                sampler = sampler,
                existingCandidates = existingCandidates,
                pageW = w,
                bandTop = top,
                bandHeight = actualH,
                maxRegions = maxRegions
            )
            collected.addAll(found)
            if (bot >= h) break
            val next = top + step
            top = if (next + bandH >= h) max(top + 1, h - bandH) else next
        }
        return deduplicateRegions(collected)
            .sortedByDescending { it.confidenceScore }
            .take(maxRegions)
    }

    private fun scanBand(
        sampler: LuminanceSampler,
        existingCandidates: List<RawTextLineCandidate>,
        pageW: Int,
        bandTop: Int,
        bandHeight: Int,
        maxRegions: Int
    ): List<MissedTextRegionCandidate> {
        val pageH = sampler.height
        val scale = max(1f, max(pageW.toFloat() / SCAN_MAX_GRID_W, bandHeight.toFloat() / SCAN_MAX_GRID_H))
        val gw = max(24, (pageW / scale).roundToInt())
        val gh = max(24, (bandHeight / scale).roundToInt())
        val total = gw * gh

        // Build compact luminance grid + local gradient grid in one pass
        val lum = IntArray(total)
        for (gy in 0 until gh) {
            val py = (bandTop + (gy * scale).roundToInt()).coerceIn(0, pageH - 1)
            val rowOff = gy * gw
            for (gx in 0 until gw) {
                val px = (gx * scale).roundToInt().coerceIn(0, pageW - 1)
                lum[rowOff + gx] = sampler.luminanceAt(px, py)
            }
        }

        // Pre-mark cells covered by existing OCR candidates (slightly expanded so we don't re-crop them)
        val covered = BooleanArray(total)
        val bandBot = bandTop + bandHeight
        for (cand in existingCandidates) {
            val b = cand.box
            if (b.bottom <= bandTop || b.top >= bandBot) continue
            val gx0 = ((b.left - 4) / scale).toInt().coerceIn(0, gw - 1)
            val gx1 = ((b.right + 4) / scale).toInt().coerceIn(gx0, gw - 1)
            val gy0 = ((b.top - bandTop - 4) / scale).toInt().coerceIn(0, gh - 1)
            val gy1 = ((b.bottom - bandTop + 4) / scale).toInt().coerceIn(gy0, gh - 1)
            for (gy in gy0..gy1) {
                val rowOff = gy * gw
                for (gx in gx0..gx1) {
                    covered[rowOff + gx] = true
                }
            }
        }

        val candidates = ArrayList<MissedTextRegionCandidate>()
        // Pass A: Enclosed LIGHT bubbles / cream-or-white narration boxes (dark strokes on bright fill)
        candidates += findEnclosedPolarityRegions(
            sampler = sampler,
            lum = lum,
            covered = covered,
            gw = gw,
            gh = gh,
            scale = scale,
            pageW = pageW,
            pageH = pageH,
            bandTop = bandTop,
            bandHeight = bandHeight,
            isDarkInterior = false
        )
        // Pass B: Enclosed DARK narration boxes / black dialogue balloons (light text on dark fill)
        candidates += findEnclosedPolarityRegions(
            sampler = sampler,
            lum = lum,
            covered = covered,
            gw = gw,
            gh = gh,
            scale = scale,
            pageW = pageW,
            pageH = pageH,
            bandTop = bandTop,
            bandHeight = bandHeight,
            isDarkInterior = true
        )
        // Pass C: Mid-tone / gray / colored rectangular caption boxes with crisp frame edges
        candidates += findFramedMidtoneCaptionBoxes(
            sampler = sampler,
            lum = lum,
            covered = covered,
            gw = gw,
            gh = gh,
            scale = scale,
            pageW = pageW,
            pageH = pageH,
            bandTop = bandTop,
            bandHeight = bandHeight
        )

        val existingInBand = existingCandidates.filter { it.box.bottom > bandTop && it.box.top < bandBot }
        val filtered = candidates.filter { reg ->
            existingInBand.none { ex ->
                overlapRatioOverSmaller(reg.cropBox, ex.box) >= 0.45f
            }
        }

        return deduplicateRegions(filtered)
            .sortedByDescending { it.confidenceScore }
            .take(maxRegions)
    }

    private fun findEnclosedPolarityRegions(
        sampler: LuminanceSampler,
        lum: IntArray,
        covered: BooleanArray,
        gw: Int,
        gh: Int,
        scale: Float,
        pageW: Int,
        pageH: Int,
        bandTop: Int,
        bandHeight: Int,
        isDarkInterior: Boolean
    ): List<MissedTextRegionCandidate> {
        val total = gw * gh
        val visited = BooleanArray(total)
        val queue = IntArray(total)
        val compCells = IntArray(total)
        val results = ArrayList<MissedTextRegionCandidate>()

        val minCells = max(14, ((MIN_REGION_PX_W * MIN_REGION_PX_H) / (scale * scale * 2.2f)).roundToInt())
        val maxCells = (total * 0.16f).roundToInt().coerceAtLeast(180)
        val minBoxW = max(MIN_REGION_PX_W, (pageW * 0.032f).roundToInt())
        val minBoxH = max(MIN_REGION_PX_H, (min(pageW * 1.6f, bandHeight.toFloat()) * 0.022f).roundToInt())
        val maxBoxW = (pageW * 0.62f).roundToInt()
        val maxBoxH = (min(pageW * 1.6f, bandHeight.toFloat()) * 0.48f).roundToInt()

        for (startIdx in 0 until total) {
            if (visited[startIdx] || covered[startIdx]) continue
            val startLum = lum[startIdx]
            val matchesInterior = if (!isDarkInterior) startLum >= 205 else startLum <= 55
            if (!matchesInterior) continue

            var qHead = 0
            var qTail = 0
            var count = 0
            var minX = gw
            var maxX = 0
            var minY = gh
            var maxY = 0
            var touchedBorderSides = 0
            var tL = false
            var tR = false
            var tT = false
            var tB = false
            var coveredHits = 0
            var leaked = false

            visited[startIdx] = true
            queue[qTail++] = startIdx

            while (qHead < qTail) {
                val cur = queue[qHead++]
                if (count >= maxCells) {
                    leaked = true
                    break
                }
                compCells[count++] = cur
                if (covered[cur]) coveredHits++
                val cx = cur % gw
                val cy = cur / gw
                if (cx < minX) minX = cx
                if (cx > maxX) maxX = cx
                if (cy < minY) minY = cy
                if (cy > maxY) maxY = cy
                if (cx == 0 && !tL) { tL = true; touchedBorderSides++ }
                if (cx == gw - 1 && !tR) { tR = true; touchedBorderSides++ }
                if (cy == 0 && !tT) { tT = true; touchedBorderSides++ }
                if (cy == gh - 1 && !tB) { tB = true; touchedBorderSides++ }

                if (touchedBorderSides >= 2) {
                    val spanW = (maxX - minX + 1).toFloat() / gw.toFloat()
                    val spanH = (maxY - minY + 1).toFloat() / gh.toFloat()
                    if (spanW > 0.58f || spanH > 0.45f) {
                        leaked = true
                        break
                    }
                }

                // 4-connected neighbors
                if (cx > 0) {
                    val nxt = cur - 1
                    if (!visited[nxt] && isFillCell(lum[nxt], isDarkInterior)) {
                        visited[nxt] = true
                        if (qTail < total) queue[qTail++] = nxt else { leaked = true; break }
                    }
                }
                if (cx + 1 < gw) {
                    val nxt = cur + 1
                    if (!visited[nxt] && isFillCell(lum[nxt], isDarkInterior)) {
                        visited[nxt] = true
                        if (qTail < total) queue[qTail++] = nxt else { leaked = true; break }
                    }
                }
                if (cy > 0) {
                    val nxt = cur - gw
                    if (!visited[nxt] && isFillCell(lum[nxt], isDarkInterior)) {
                        visited[nxt] = true
                        if (qTail < total) queue[qTail++] = nxt else { leaked = true; break }
                    }
                }
                if (cy + 1 < gh) {
                    val nxt = cur + gw
                    if (!visited[nxt] && isFillCell(lum[nxt], isDarkInterior)) {
                        visited[nxt] = true
                        if (qTail < total) queue[qTail++] = nxt else { leaked = true; break }
                    }
                }
            }

            if (leaked || count < minCells) continue
            // Skip regions already substantially covered by Pass-1 OCR
            if (coveredHits.toFloat() / count.toFloat() >= 0.25f) continue

            val rawL = (minX * scale).roundToInt().coerceIn(0, pageW - 2)
            val rawR = ((maxX + 1) * scale).roundToInt().coerceIn(rawL + 2, pageW)
            val rawT = (bandTop + (minY * scale).roundToInt()).coerceIn(0, pageH - 2)
            val rawB = (bandTop + ((maxY + 1) * scale).roundToInt()).coerceIn(rawT + 2, pageH)
            val bw = rawR - rawL
            val bh = rawB - rawT
            if (bw < minBoxW || bh < minBoxH || bw > maxBoxW || bh > maxBoxH) continue

            // Ignore extreme slivers (panel gutters, borders, lines)
            val aspect = max(bw.toFloat() / bh.toFloat(), bh.toFloat() / bw.toFloat())
            if (aspect > 6.5f) continue

            // Measure fill compactness (reject huge hollow rings / background leaks)
            val bboxCells = ((maxX - minX + 1) * (maxY - minY + 1)).coerceAtLeast(1)
            val fillRatio = count.toFloat() / bboxCells.toFloat()
            if (fillRatio < 0.26f) continue

            // Measure high-resolution text-stroke energy inside the interior of this candidate box
            val textEnergy = measureInteriorTextEnergy(sampler, rawL, rawT, rawR, rawB, isDarkInterior)
            if (textEnergy <= 0f) continue

            val padX = (bw * 0.08f).roundToInt().coerceIn(6, 22)
            val padY = (bh * 0.08f).roundToInt().coerceIn(6, 22)
            val cropBox = MangaBox(
                left = (rawL - padX).coerceAtLeast(0),
                top = (rawT - padY).coerceAtLeast(0),
                right = (rawR + padX).coerceAtMost(pageW),
                bottom = (rawB + padY).coerceAtMost(pageH)
            )
            val isFramed = looksLikeRectangle(fillRatio)
            val areaBoost = (bw.toFloat() * bh.toFloat() / (pageW.toFloat() * min(pageW * 1.4f, pageH.toFloat()))).coerceIn(0f, 0.2f) * 30f
            val framedBoost = if (isFramed) 8f else 0f
            val score = textEnergy + areaBoost + framedBoost

            results += MissedTextRegionCandidate(
                cropBox = cropBox,
                isDarkInterior = isDarkInterior,
                confidenceScore = score,
                isFramedBox = isFramed
            )
        }
        return results
    }

    /**
     * Finds rectangular narration/caption boxes with gray/colored/mid-tone fills
     * bounded by crisp horizontal + vertical border lines (often missed by pure
     * bright-white / pitch-black thresholding).
     */
    private fun findFramedMidtoneCaptionBoxes(
        sampler: LuminanceSampler,
        lum: IntArray,
        covered: BooleanArray,
        gw: Int,
        gh: Int,
        scale: Float,
        pageW: Int,
        pageH: Int,
        bandTop: Int,
        bandHeight: Int
    ): List<MissedTextRegionCandidate> {
        val total = gw * gh
        val visited = BooleanArray(total)
        val queue = IntArray(total)
        val compCells = IntArray(total)
        val results = ArrayList<MissedTextRegionCandidate>()

        val minBoxW = max(48, (pageW * 0.06f).roundToInt())
        val minBoxH = max(32, (min(pageW * 1.5f, bandHeight.toFloat()) * 0.03f).roundToInt())
        val maxBoxW = (pageW * 0.58f).roundToInt()
        val maxBoxH = (min(pageW * 1.5f, bandHeight.toFloat()) * 0.35f).roundToInt()
        val maxCells = (total * 0.12f).roundToInt().coerceAtLeast(120)

        for (startIdx in 0 until total) {
            if (visited[startIdx] || covered[startIdx]) continue
            val seedLum = lum[startIdx]
            // Only target true mid-tone fills (70..195) that Pass A & B skip
            if (seedLum !in 72..192) continue

            var qHead = 0
            var qTail = 0
            var count = 0
            var minX = gw
            var maxX = 0
            var minY = gh
            var maxY = 0
            var coveredHits = 0
            var leaked = false

            visited[startIdx] = true
            queue[qTail++] = startIdx

            while (qHead < qTail) {
                val cur = queue[qHead++]
                if (count >= maxCells) {
                    leaked = true
                    break
                }
                compCells[count++] = cur
                if (covered[cur]) coveredHits++
                val cx = cur % gw
                val cy = cur / gw
                if (cx < minX) minX = cx
                if (cx > maxX) maxX = cx
                if (cy < minY) minY = cy
                if (cy > maxY) maxY = cy

                if (cx == 0 || cx == gw - 1 || cy == 0 || cy == gh - 1) {
                    if (maxX - minX > gw * 0.55f || maxY - minY > gh * 0.45f) {
                        leaked = true
                        break
                    }
                }

                val lo = seedLum - 22
                val hi = seedLum + 22
                if (cx > 0) {
                    val nxt = cur - 1
                    if (!visited[nxt] && lum[nxt] in lo..hi) {
                        visited[nxt] = true
                        if (qTail < total) queue[qTail++] = nxt else { leaked = true; break }
                    }
                }
                if (cx + 1 < gw) {
                    val nxt = cur + 1
                    if (!visited[nxt] && lum[nxt] in lo..hi) {
                        visited[nxt] = true
                        if (qTail < total) queue[qTail++] = nxt else { leaked = true; break }
                    }
                }
                if (cy > 0) {
                    val nxt = cur - gw
                    if (!visited[nxt] && lum[nxt] in lo..hi) {
                        visited[nxt] = true
                        if (qTail < total) queue[qTail++] = nxt else { leaked = true; break }
                    }
                }
                if (cy + 1 < gh) {
                    val nxt = cur + gw
                    if (!visited[nxt] && lum[nxt] in lo..hi) {
                        visited[nxt] = true
                        if (qTail < total) queue[qTail++] = nxt else { leaked = true; break }
                    }
                }
            }

            if (leaked || count < 18) continue
            if (coveredHits.toFloat() / count.toFloat() >= 0.25f) continue

            val bboxW = maxX - minX + 1
            val bboxH = maxY - minY + 1
            val fillRatio = count.toFloat() / (bboxW * bboxH).coerceAtLeast(1).toFloat()
            // Mid-tone captions must be compact rectangular shapes (not messy artwork shading)
            if (fillRatio < 0.52f) continue

            val rawL = (minX * scale).roundToInt().coerceIn(0, pageW - 2)
            val rawR = ((maxX + 1) * scale).roundToInt().coerceIn(rawL + 2, pageW)
            val rawT = (bandTop + (minY * scale).roundToInt()).coerceIn(0, pageH - 2)
            val rawB = (bandTop + ((maxY + 1) * scale).roundToInt()).coerceIn(rawT + 2, pageH)
            val bw = rawR - rawL
            val bh = rawB - rawT
            if (bw < minBoxW || bh < minBoxH || bw > maxBoxW || bh > maxBoxH) continue

            val aspect = max(bw.toFloat() / bh.toFloat(), bh.toFloat() / bw.toFloat())
            if (aspect > 5.5f) continue

            val hasFrame = hasContrastingRectBorder(sampler, rawL, rawT, rawR, rawB, seedLum)
            if (!hasFrame) continue

            val darkTextOnMid = seedLum >= 128
            val textEnergy = measureInteriorTextEnergy(sampler, rawL, rawT, rawR, rawB, !darkTextOnMid)
            if (textEnergy <= 0f) continue

            val padX = (bw * 0.08f).roundToInt().coerceIn(6, 20)
            val padY = (bh * 0.08f).roundToInt().coerceIn(6, 20)
            results += MissedTextRegionCandidate(
                cropBox = MangaBox(
                    left = (rawL - padX).coerceAtLeast(0),
                    top = (rawT - padY).coerceAtLeast(0),
                    right = (rawR + padX).coerceAtMost(pageW),
                    bottom = (rawB + padY).coerceAtMost(pageH)
                ),
                isDarkInterior = !darkTextOnMid,
                confidenceScore = textEnergy + 12f,
                isFramedBox = true
            )
        }
        return results
    }

    private fun isFillCell(cellLum: Int, isDarkInterior: Boolean): Boolean {
        return if (!isDarkInterior) cellLum >= 182 else cellLum <= 78
    }

    private fun looksLikeRectangle(fillRatio: Float): Boolean = fillRatio >= 0.72f

    private fun hasContrastingRectBorder(
        sampler: LuminanceSampler,
        left: Int,
        top: Int,
        right: Int,
        bottom: Int,
        interiorLum: Int
    ): Boolean {
        val w = sampler.width
        val h = sampler.height
        val pad = 3
        val tY = (top - pad).coerceIn(0, h - 1)
        val bY = (bottom + pad).coerceIn(0, h - 1)
        val lX = (left - pad).coerceIn(0, w - 1)
        val rX = (right + pad).coerceIn(0, w - 1)
        val bw = (right - left).coerceAtLeast(1)
        val bh = (bottom - top).coerceAtLeast(1)

        var hHits = 0
        for (i in 1..7) {
            val x = (left + (bw * i) / 8).coerceIn(0, w - 1)
            if (abs(sampler.luminanceAt(x, tY) - interiorLum) >= 48 &&
                abs(sampler.luminanceAt(x, bY) - interiorLum) >= 48
            ) {
                hHits++
            }
        }
        var vHits = 0
        for (i in 1..5) {
            val y = (top + (bh * i) / 6).coerceIn(0, h - 1)
            if (abs(sampler.luminanceAt(lX, y) - interiorLum) >= 48 &&
                abs(sampler.luminanceAt(rX, y) - interiorLum) >= 48
            ) {
                vHits++
            }
        }
        return hHits >= 4 && vHits >= 3
    }

    /**
     * Evaluates the true full-resolution interior of a candidate region to confirm it
     * actually contains crisp lettering strokes (NOT empty white space or flat shading).
     * Returns 0f if empty/unlikely to contain text, otherwise a positive confidence score.
     */
    internal fun measureInteriorTextEnergy(
        sampler: LuminanceSampler,
        left: Int,
        top: Int,
        right: Int,
        bottom: Int,
        isDarkInterior: Boolean
    ): Float {
        val bw = right - left
        val bh = bottom - top
        if (bw < 16 || bh < 14) return 0f

        val insetX = max(3, (bw * 0.14f).roundToInt())
        val insetY = max(3, (bh * 0.14f).roundToInt())
        val x0 = (left + insetX).coerceIn(0, sampler.width - 1)
        val x1 = (right - insetX).coerceIn(x0, sampler.width - 1)
        val y0 = (top + insetY).coerceIn(0, sampler.height - 1)
        val y1 = (bottom - insetY).coerceIn(y0, sampler.height - 1)
        val innerW = x1 - x0 + 1
        val innerH = y1 - y0 + 1
        if (innerW < 10 || innerH < 8) return 0f

        val stepX = max(1, innerW / 32)
        val stepY = max(1, innerH / 24)

        var totalSamples = 0
        var inkSamples = 0
        var transitions = 0
        var rowsWithInk = 0
        var colsChecked = 0
        var colsWithInk = 0
        val colInk = BooleanArray(((innerW + stepX - 1) / stepX).coerceAtLeast(1))

        var y = y0
        while (y <= y1) {
            var prevIsInk = false
            var rowHasInk = false
            var x = x0
            var cIdx = 0
            while (x <= x1) {
                val lum = sampler.luminanceAt(x, y)
                val isInk = if (!isDarkInterior) lum < 128 else lum > 142
                totalSamples++
                if (isInk) {
                    inkSamples++
                    rowHasInk = true
                    if (cIdx < colInk.size) colInk[cIdx] = true
                }
                if (x > x0 && isInk != prevIsInk) {
                    transitions++
                }
                prevIsInk = isInk
                x += stepX
                cIdx++
            }
            if (rowHasInk) rowsWithInk++
            if (cIdx > colsChecked) colsChecked = cIdx
            y += stepY
        }
        for (i in 0 until colsChecked.coerceAtMost(colInk.size)) {
            if (colInk[i]) colsWithInk++
        }

        if (totalSamples < 36 || inkSamples < 4) return 0f
        val inkRatio = inkSamples.toFloat() / totalSamples.toFloat()
        // Real text occupies roughly 1.5%–52% of the interior (blank space <1.5%, solid art >55%)
        if (inkRatio < 0.015f || inkRatio > 0.56f) return 0f

        val transitionRate = transitions.toFloat() / totalSamples.toFloat()
        // Lettering has crisp repeated ink<->background transitions
        if (transitionRate < 0.035f) return 0f

        // Reject single hairline border streaks glued to one row or column
        val rowSpanOk = rowsWithInk >= 2
        val colSpanOk = colsWithInk >= 2
        if (!rowSpanOk || !colSpanOk) return 0f

        val balanceScore = (1f - abs(inkRatio - 0.16f) / 0.42f).coerceIn(0f, 1f) * 28f
        val strokeScore = min(transitionRate * 140f, 45f)
        val spreadScore = min((rowsWithInk + colsWithInk).toFloat(), 25f)
        return balanceScore + strokeScore + spreadScore
    }

    /**
     * Fuses primary OCR detections with targeted Experimental rescue detections,
     * preserving every unique box while upgrading overlapping hits to whichever
     * recognition has richer, cleaner translatable text.
     */
    fun fuseMultiPassCandidates(
        primary: List<RawTextLineCandidate>,
        rescued: List<RawTextLineCandidate>
    ): List<RawTextLineCandidate> {
        if (rescued.isEmpty()) return primary
        if (primary.isEmpty()) return rescued
        val merged = ArrayList<RawTextLineCandidate>(primary.size + rescued.size)
        merged.addAll(primary)

        for (cand in rescued) {
            val cleanCand = cand.text.trim()
            if (cleanCand.isEmpty()) continue
            var dupIdx = -1
            for (i in merged.indices) {
                val ex = merged[i]
                if (!cand.box.intersects(ex.box)) continue
                val inter = cand.box.intersectionArea(ex.box)
                val minArea = min(cand.box.area, ex.box.area).coerceAtLeast(1L)
                val overlap = inter.toFloat() / minArea.toFloat()
                if (overlap >= 0.35f) {
                    dupIdx = i
                    break
                }
            }
            if (dupIdx < 0) {
                merged += cand
            } else {
                val ex = merged[dupIdx]
                val candLetters = cand.text.count { it.isLetterOrDigit() }
                val exLetters = ex.text.count { it.isLetterOrDigit() }
                // Only replace primary detection if rescue pass read meaningfully more real text
                if (candLetters >= exLetters + 2 && exLetters <= 4) {
                    merged[dupIdx] = cand
                }
            }
        }
        return merged
    }

    /**
     * Builds a tiny cropped Bitmap for a missed region with optional adaptive contrast
     * stretch and/or luminance inversion (for white-on-black text).
     * Caller owns the returned Bitmap and MUST recycle it when finished.
     */
    fun createEnhancedCropBitmap(
        source: Bitmap,
        box: MangaBox,
        invertLuminance: Boolean,
        boostContrast: Boolean
    ): Bitmap? {
        if (source.isRecycled || source.width <= 4 || source.height <= 4) return null
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && source.config == Bitmap.Config.HARDWARE) {
            return null
        }
        val safeL = box.left.coerceIn(0, source.width - 2)
        val safeT = box.top.coerceIn(0, source.height - 2)
        val safeW = box.width.coerceIn(2, source.width - safeL)
        val safeH = box.height.coerceIn(2, source.height - safeT)

        // Upscale very small missed bubbles (~<120px) so ML Kit reads tiny glyphs crisply!
        val upscale = when {
            max(safeW, safeH) < 110 -> 2.4f
            max(safeW, safeH) < 220 -> 1.8f
            else -> 1.0f
        }
        val targetW = (safeW * upscale).roundToInt().coerceIn(8, 1200)
        val targetH = (safeH * upscale).roundToInt().coerceIn(8, 1200)

        val rawCrop = runCatching { Bitmap.createBitmap(source, safeL, safeT, safeW, safeH) }.getOrNull()
            ?: return null
        val sized = if (targetW != safeW || targetH != safeH) {
            val scaled = runCatching { Bitmap.createScaledBitmap(rawCrop, targetW, targetH, true) }.getOrNull()
            if (scaled != null && scaled !== rawCrop) {
                rawCrop.recycle()
                scaled
            } else {
                rawCrop
            }
        } else {
            rawCrop
        }

        if (!invertLuminance && !boostContrast) return sized

        val out = runCatching { Bitmap.createBitmap(sized.width, sized.height, Bitmap.Config.ARGB_8888) }.getOrNull()
        if (out == null) {
            sized.recycle()
            return null
        }
        val pixels = IntArray(sized.width * sized.height)
        sized.getPixels(pixels, 0, sized.width, 0, 0, sized.width, sized.height)
        sized.recycle()

        // Fast 256-bin luminance histogram for robust percentile contrast stretch
        var pLow = 0
        var pHigh = 255
        if (boostContrast && pixels.size >= 64) {
            val hist = IntArray(256)
            for (px in pixels) {
                val r = (px ushr 16) and 0xFF
                val g = (px ushr 8) and 0xFF
                val b = px and 0xFF
                val y = (77 * r + 150 * g + 29 * b) ushr 8
                hist[y]++
            }
            val lowCut = (pixels.size * 0.03f).toInt().coerceAtLeast(1)
            val highCut = (pixels.size * 0.97f).toInt().coerceAtLeast(lowCut + 1)
            var acc = 0
            for (i in 0..255) {
                acc += hist[i]
                if (acc >= lowCut) { pLow = i; break }
            }
            acc = 0
            for (i in 0..255) {
                acc += hist[i]
                if (acc >= highCut) { pHigh = i; break }
            }
            if (pHigh - pLow < 32) {
                pLow = 0
                pHigh = 255
            }
        }
        val invSpan = 255f / (pHigh - pLow).coerceAtLeast(1).toFloat()

        for (i in pixels.indices) {
            val px = pixels[i]
            val r = (px ushr 16) and 0xFF
            val g = (px ushr 8) and 0xFF
            val b = px and 0xFF
            var y = (77 * r + 150 * g + 29 * b) ushr 8
            if (boostContrast) {
                y = ((y - pLow) * invSpan).roundToInt().coerceIn(0, 255)
            }
            if (invertLuminance) {
                y = 255 - y
            }
            // Subtle crispness push toward pure white/black while keeping anti-aliased edges smooth
            if (boostContrast) {
                y = when {
                    y < 85 -> (y * 0.65f).roundToInt()
                    y > 185 -> min(255, (y + (255 - y) * 0.55f).roundToInt())
                    else -> y
                }
            }
            pixels[i] = (0xFF shl 24) or (y shl 16) or (y shl 8) or y
        }
        out.setPixels(pixels, 0, out.width, 0, 0, out.width, out.height)
        return out
    }

    /**
     * Maps a crop-space detection box back into full analysis-bitmap coordinates,
     * properly accounting for any upscaling done in [createEnhancedCropBitmap].
     */
    fun mapCropBoxToAnalysisSpace(
        boxInCrop: MangaBox,
        cropRegion: MangaBox,
        cropBitmapWidth: Int,
        cropBitmapHeight: Int,
        analysisWidth: Int,
        analysisHeight: Int
    ): MangaBox {
        val sx = cropRegion.width.toFloat() / cropBitmapWidth.coerceAtLeast(1).toFloat()
        val sy = cropRegion.height.toFloat() / cropBitmapHeight.coerceAtLeast(1).toFloat()
        val l = (cropRegion.left + (boxInCrop.left * sx).roundToInt()).coerceIn(0, analysisWidth - 1)
        val t = (cropRegion.top + (boxInCrop.top * sy).roundToInt()).coerceIn(0, analysisHeight - 1)
        val r = (cropRegion.left + (boxInCrop.right * sx).roundToInt()).coerceIn(l + 1, analysisWidth)
        val b = (cropRegion.top + (boxInCrop.bottom * sy).roundToInt()).coerceIn(t + 1, analysisHeight)
        return MangaBox(l, t, r, b)
    }

    private fun deduplicateRegions(regions: List<MissedTextRegionCandidate>): List<MissedTextRegionCandidate> {
        if (regions.size <= 1) return regions
        val sorted = regions.sortedByDescending { it.confidenceScore }
        val kept = ArrayList<MissedTextRegionCandidate>(sorted.size)
        for (cand in sorted) {
            if (kept.none { overlapRatioOverSmaller(cand.cropBox, it.cropBox) >= 0.45f }) {
                kept += cand
            }
        }
        return kept
    }

    private fun overlapRatioOverSmaller(a: MangaBox, b: MangaBox): Float {
        if (!a.intersects(b)) return 0f
        val inter = a.intersectionArea(b)
        val minArea = min(a.area, b.area).coerceAtLeast(1L)
        return inter.toFloat() / minArea.toFloat()
    }
}

/**
 * Block-level coherence engine for manga translation.
 *
 * 1. Prevents ambiguous short words, pronouns, or split-bubble halves from ever hitting
 *    the global phrase cache out of context.
 * 2. Joins linked continuation chains (`continuesFromId` / shared `bubbleGroup`) into a
 *    single coherent sentence for non-LLM engines (Google GTX / ML Kit) and maps the
 *    natural translated clauses cleanly back to each individual bubble block.
 * 3. Builds a lightweight cross-page consistency glossary of recurring names/terms so
 *    LLM providers keep tone, gender, and character terminology uniform across the chapter.
 */
object CoherentMangaBlockEngine {

    private val AMBIGUOUS_SINGLE_WORDS = hashSetOf(
        "i", "me", "my", "you", "your", "he", "him", "his", "she", "her", "it", "its",
        "we", "us", "they", "them", "this", "that", "these", "those", "here", "there",
        "yes", "no", "ok", "oh", "ah", "eh", "uh", "hm", "hmm", "well", "now", "then",
        "what", "why", "who", "how", "wait", "stop", "hey", "go", "come", "one", "right",
        "left", "more", "so", "but", "and", "or", "if", "not", "just", "all", "too"
    )

    data class CoherentDialogueChain(
        val items: List<MangaBlockTranslationInput>,
        val isLinkedChain: Boolean
    )

    /**
     * Returns true ONLY when [item]'s text is self-contained enough to safely reuse
     * across pages without risking out-of-context mistranslation.
     */
    fun isSafeForGlobalPhraseCache(item: MangaBlockTranslationInput): Boolean {
        if (!item.continuesFromId.isNullOrBlank() || item.bubbleGroup != null) return false
        val clean = item.text.trim()
        if (clean.length < 4 || clean.length > 160) return false
        // Reject incomplete trailing/leading fragments
        if (clean.endsWith("...") || clean.endsWith("…") || clean.endsWith(",") ||
            clean.endsWith("、") || clean.endsWith("-") || clean.endsWith("—") ||
            clean.startsWith("...") || clean.startsWith("…") || clean.startsWith("-") ||
            clean.startsWith("—")
        ) {
            return false
        }
        val words = clean.split(Regex("\\s+")).filter { it.isNotBlank() }
        if (words.size == 1) {
            val bare = words[0].lowercase().replace(Regex("[^\\p{L}\\p{N}]"), "")
            if (bare.length <= 2 || bare in AMBIGUOUS_SINGLE_WORDS) return false
            // Short single-word dialogue depends heavily on speaker/scene gender & tone
            if (item.regionType != MangaTextRegionType.SFX_ONOMATOPOEIA.name &&
                !MangaTranslationTextUtils.hasCjkScript(clean) &&
                bare.length < 7
            ) {
                return false
            }
        }
        // Short 2-word English phrases containing pronouns often flip meaning/gender by context
        if (words.size == 2 && words.any { it.lowercase().replace(Regex("[^\\p{L}]"), "") in AMBIGUOUS_SINGLE_WORDS }) {
            return false
        }
        return true
    }

    /**
     * Groups ordered page blocks into coherent dialogue chains so connected bubbles
     * translate as one natural thought instead of disconnected fragments.
     */
    fun groupCoherentChains(items: List<MangaBlockTranslationInput>): List<CoherentDialogueChain> {
        if (items.isEmpty()) return emptyList()
        val chains = ArrayList<CoherentDialogueChain>(items.size)
        var current = ArrayList<MangaBlockTranslationInput>()
        for (item in items) {
            val prev = current.lastOrNull()
            val continuesPrev = prev != null && (
                (!item.continuesFromId.isNullOrBlank() && item.continuesFromId == prev.id) ||
                    (item.bubbleGroup != null && item.bubbleGroup == prev.bubbleGroup)
                )
            val canJoin = continuesPrev &&
                current.size < 4 &&
                item.regionType != MangaTextRegionType.SFX_ONOMATOPOEIA.name &&
                prev.regionType != MangaTextRegionType.SFX_ONOMATOPOEIA.name
            if (canJoin) {
                current.add(item)
            } else {
                if (current.isNotEmpty()) {
                    chains += CoherentDialogueChain(current, isLinkedChain = current.size > 1)
                    current = ArrayList()
                }
                current.add(item)
            }
        }
        if (current.isNotEmpty()) {
            chains += CoherentDialogueChain(current, isLinkedChain = current.size > 1)
        }
        return chains
    }

    /**
     * Joins a linked split-bubble chain into one fluent sentence separated by a lightweight
     * pause cue so machine translators preserve grammar across bubble boundaries.
     */
    fun buildJoinedChainPrompt(chain: CoherentDialogueChain): String {
        return chain.items.joinToString(" | ") { item ->
            item.text.trim()
                .replace(Regex("\\s+"), " ")
                .trimEnd('-', '—')
        }
    }

    /**
     * Splits a coherent translated chain back across the original bubbles, preserving
     * delimiter splits when intact or falling back to natural punctuation/word-boundary
     * proportional slicing so every bubble displays the right half cleanly.
     */
    fun splitTranslatedChain(
        translatedJoined: String,
        chain: CoherentDialogueChain
    ): Map<String, String> {
        val out = LinkedHashMap<String, String>(chain.items.size)
        if (chain.items.isEmpty()) return out
        val clean = translatedJoined.trim()
        if (chain.items.size == 1) {
            if (clean.isNotEmpty()) out[chain.items[0].id] = clean
            return out
        }

        val pipeParts = clean.split(Regex("\\s*[|｜]\\s*")).map { it.trim() }.filter { it.isNotEmpty() }
        if (pipeParts.size == chain.items.size) {
            for (i in chain.items.indices) {
                out[chain.items[i].id] = pipeParts[i]
            }
            return out
        }

        // Fallback: split proportionally on natural word/punctuation boundaries matching original weights
        val flatText = clean.replace(Regex("\\s*[|｜]\\s*"), " ").replace(Regex("\\s+"), " ").trim()
        if (flatText.isEmpty()) return out
        val weights = chain.items.map { it.text.trim().length.coerceAtLeast(1) }
        val totalWeight = weights.sum().coerceAtLeast(1).toFloat()
        val words = flatText.split(' ').filter { it.isNotEmpty() }
        if (words.size < chain.items.size) {
            // Very short result: split by character proportion without losing text
            var cursor = 0
            for (i in chain.items.indices) {
                if (i == chain.items.lastIndex) {
                    val tail = flatText.substring(cursor.coerceAtMost(flatText.length)).trim()
                    if (tail.isNotEmpty()) out[chain.items[i].id] = tail
                } else {
                    val target = (flatText.length * (weights[i] / totalWeight)).roundToInt().coerceAtLeast(1)
                    val end = (cursor + target).coerceIn(cursor + 1, flatText.length)
                    out[chain.items[i].id] = flatText.substring(cursor, end).trim()
                    cursor = end
                }
            }
            return out
        }

        var wordCursor = 0
        var consumedWeight = 0f
        for (i in chain.items.indices) {
            if (i == chain.items.lastIndex) {
                out[chain.items[i].id] = words.subList(wordCursor, words.size).joinToString(" ").trim()
            } else {
                consumedWeight += weights[i]
                val desiredEndWord = ((consumedWeight / totalWeight) * words.size).roundToInt()
                    .coerceIn(wordCursor + 1, words.size - (chain.items.size - 1 - i))
                // Prefer splitting right after a natural comma / ellipsis / period if nearby
                var bestEnd = desiredEndWord
                val searchLo = (desiredEndWord - 1).coerceAtLeast(wordCursor + 1)
                val searchHi = (desiredEndWord + 1).coerceAtMost(words.size - (chain.items.size - 1 - i))
                for (candEnd in searchLo..searchHi) {
                    val lastCh = words[candEnd - 1].lastOrNull()
                    if (lastCh == ',' || lastCh == '.' || lastCh == '!' || lastCh == '?' || lastCh == '…' || lastCh == ';') {
                        bestEnd = candEnd
                        break
                    }
                }
                out[chain.items[i].id] = words.subList(wordCursor, bestEnd).joinToString(" ").trim()
                wordCursor = bestEnd
            }
        }
        return out
    }

    /**
     * Extracts recurring proper-noun / term pairs from already-translated pages to keep
     * character names and terminology consistent across the entire chapter.
     */
    fun buildMiniConsistencyGlossary(
        completedPairs: List<Pair<String, String>>,
        maxEntries: Int = 12
    ): Map<String, String> {
        if (completedPairs.isEmpty()) return emptyMap()
        val freq = HashMap<String, Int>()
        val mapping = LinkedHashMap<String, String>()
        val properWordRe = Regex("""\b[A-Z][a-zA-Z]{2,15}\b""")
        for ((src, dst) in completedPairs) {
            val s = src.trim()
            val d = dst.trim()
            if (s.length !in 3..28 || d.isEmpty()) continue
            if (s.equals(d, ignoreCase = true)) continue
            val isNameOrTerm = properWordRe.matches(s) ||
                (MangaTranslationTextUtils.hasCjkScript(s) && s.length in 2..8 && !s.endsWith("。") && !s.endsWith("！"))
            if (isNameOrTerm) {
                val count = (freq[s] ?: 0) + 1
                freq[s] = count
                mapping.putIfAbsent(s, d.take(32))
            }
        }
        return freq.entries
            .filter { it.value >= 1 }
            .sortedByDescending { it.value }
            .take(maxEntries)
            .mapNotNull { (k, _) -> mapping[k]?.let { k to it } }
            .toMap()
    }
}

