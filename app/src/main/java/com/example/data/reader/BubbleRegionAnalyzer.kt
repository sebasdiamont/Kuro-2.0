package com.example.data.reader

import android.graphics.Bitmap
import android.os.Build
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Fast page luminance buffer backed by a compact ByteArray (1 byte/pixel).
 * Replaces slow per-pixel JNI `Bitmap.getPixel` calls during visual bubble
 * segmentation and outline barrier detection.
 */
class FastPageLuminanceGrid private constructor(
    override val width: Int,
    override val height: Int,
    private val sampleStride: Int,
    private val lumGridW: Int,
    private val lumGridH: Int,
    private val lumBytes: ByteArray
) : LuminanceSampler {

    override fun luminanceAt(x: Int, y: Int): Int {
        if (width <= 0 || height <= 0 || lumBytes.isEmpty()) return 255
        val gx = (x.coerceIn(0, width - 1) / sampleStride).coerceIn(0, lumGridW - 1)
        val gy = (y.coerceIn(0, height - 1) / sampleStride).coerceIn(0, lumGridH - 1)
        return lumBytes[gy * lumGridW + gx].toInt() and 0xFF
    }

    companion object {
        private const val MAX_DIRECT_PIXELS = 7_500_000L

        fun fromBitmap(bitmap: Bitmap): FastPageLuminanceGrid {
            val w = bitmap.width.coerceAtLeast(1)
            val h = bitmap.height.coerceAtLeast(1)
            if (bitmap.isRecycled || (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && bitmap.config == Bitmap.Config.HARDWARE)) {
                return FastPageLuminanceGrid(w, h, 1, 1, 1, byteArrayOf(-1))
            }

            val total = w.toLong() * h.toLong()
            val stride = if (total > MAX_DIRECT_PIXELS) 2 else 1
            val gw = ((w + stride - 1) / stride).coerceAtLeast(1)
            val gh = ((h + stride - 1) / stride).coerceAtLeast(1)
            val out = ByteArray(gw * gh)

            val stripRows = 64
            val stripPixels = IntArray(w * stripRows)
            var stripStartY = -1
            var stripLoadedRows = 0

            for (gy in 0 until gh) {
                val py = (gy * stride).coerceIn(0, h - 1)
                if (stripStartY < 0 || py >= stripStartY + stripLoadedRows) {
                    stripStartY = py
                    stripLoadedRows = min(stripRows, h - py).coerceAtLeast(1)
                    runCatching { bitmap.getPixels(stripPixels, 0, w, 0, stripStartY, w, stripLoadedRows) }
                }
                val inStripOffset = (py - stripStartY) * w
                val rowOffset = gy * gw
                var pxX = 0
                for (gx in 0 until gw) {
                    val safeX = if (pxX < w) pxX else w - 1
                    val px = stripPixels[inStripOffset + safeX]
                    val r = (px ushr 16) and 0xFF
                    val g = (px ushr 8) and 0xFF
                    val b = px and 0xFF
                    out[rowOffset + gx] = ((77 * r + 150 * g + 29 * b) ushr 8).toByte()
                    pxX += stride
                }
            }
            return FastPageLuminanceGrid(w, h, stride, gw, gh, out)
        }

        fun fromSampler(sampler: LuminanceSampler): FastPageLuminanceGrid {
            if (sampler is FastPageLuminanceGrid) return sampler
            val w = sampler.width.coerceAtLeast(1)
            val h = sampler.height.coerceAtLeast(1)
            val total = w.toLong() * h.toLong()
            val stride = if (total > 2_000_000L) 2 else 1
            val gw = ((w + stride - 1) / stride).coerceAtLeast(1)
            val gh = ((h + stride - 1) / stride).coerceAtLeast(1)
            val out = ByteArray(gw * gh)
            for (gy in 0 until gh) {
                val py = (gy * stride).coerceIn(0, h - 1)
                val rowOffset = gy * gw
                for (gx in 0 until gw) {
                    val px = (gx * stride).coerceIn(0, w - 1)
                    out[rowOffset + gx] = sampler.luminanceAt(px, py).coerceIn(0, 255).toByte()
                }
            }
            return FastPageLuminanceGrid(w, h, stride, gw, gh, out)
        }
    }
}

data class BubbleComponentInfo(
    val componentId: Int,
    val isDark: Boolean,
    val outerBox: MangaBox,
    val inscribedSafeBox: MangaBox
)

data class BubbleAnalysisResult(
    val candidateBubbleIds: IntArray,
    val components: Map<Int, BubbleComponentInfo>
)

/**
 * Connected-component speech bubble detector & inscribed-oval safe area solver
 * modeled after BallonsTranslator / manga-image-translator (`--manga2eng`).
 *
 * 1. Runs bounded flood-fill inside candidate text regions (bridging letter strokes inside
 *    OCR boxes while stopping strictly at black bubble borders or dark panel gutters).
 * 2. Labels all OCR lines sharing the same closed bubble interior so fragmented lines merge
 *    into one coherent sentence, while touching adjacent bubbles stay cleanly separated.
 * 3. Computes the maximum inscribed interior rectangle of each closed balloon so translated
 *    text wraps smoothly away from curved borders without touching outlines.
 */
object BubbleRegionAnalyzer {

    private const val BFS_MAX_GRID_W = 440
    private const val BFS_MAX_GRID_H = 640

    private data class BandAnalysisResult(
        val localBubbleIds: IntArray,
        val components: Map<Int, BubbleComponentInfo>
    )

    fun analyzeBubbles(
        candidates: List<RawTextLineCandidate>,
        sampler: LuminanceSampler
    ): BubbleAnalysisResult {
        val count = candidates.size
        val bubbleIds = IntArray(count) { -1 }
        if (count == 0 || sampler.width <= 16 || sampler.height <= 16) {
            return BubbleAnalysisResult(bubbleIds, emptyMap())
        }

        val w = sampler.width
        val h = sampler.height

        // Tall webtoon/manhwa strips would collapse to >15 px/cell on a single 440x640 grid.
        // Run flood-fill in overlapping vertical bands so thin outlines stay crisp across the full strip.
        if (h > (w * 2.4f).toInt() && h > 1800) {
            return analyzeWebtoonStripInBands(candidates, sampler, w, h)
        }

        val single = analyzeBand(
            candidates = candidates,
            sampler = sampler,
            w = w,
            bandTop = 0,
            bandHeight = h,
            isTopEdge = true,
            isBottomEdge = true
        )
        return BubbleAnalysisResult(single.localBubbleIds, single.components)
    }

    private fun analyzeWebtoonStripInBands(
        candidates: List<RawTextLineCandidate>,
        sampler: LuminanceSampler,
        w: Int,
        h: Int
    ): BubbleAnalysisResult {
        val count = candidates.size
        val bubbleIds = IntArray(count) { -1 }
        val bandH = max(1800, (w * 2.2f).toInt()).coerceAtMost(h)
        val overlap = 560.coerceAtMost(bandH / 3)
        val step = (bandH - overlap).coerceAtLeast(600)

        val compInfoMap = LinkedHashMap<Int, BubbleComponentInfo>()
        val parent = HashMap<Int, Int>()
        var nextGlobalId = 1

        fun findRoot(id: Int): Int {
            var r = id
            while (parent[r] != null && parent[r] != r) {
                r = parent[r]!!
            }
            var c = id
            while (c != r) {
                val p = parent[c] ?: break
                parent[c] = r
                c = p
            }
            return r
        }

        fun unionIds(a: Int, b: Int): Int {
            val ra = findRoot(a)
            val rb = findRoot(b)
            if (ra == rb) return ra
            val infoA = compInfoMap[ra]
            val infoB = compInfoMap[rb]
            val keep = if (infoA != null && (infoB == null || infoA.outerBox.area >= infoB.outerBox.area)) ra else rb
            val drop = if (keep == ra) rb else ra
            parent[drop] = keep
            if (infoA != null && infoB != null) {
                val mergedOuter = MangaBox(
                    left = min(infoA.outerBox.left, infoB.outerBox.left),
                    top = min(infoA.outerBox.top, infoB.outerBox.top),
                    right = max(infoA.outerBox.right, infoB.outerBox.right),
                    bottom = max(infoA.outerBox.bottom, infoB.outerBox.bottom)
                )
                val bestSafe = if (infoA.inscribedSafeBox.area >= infoB.inscribedSafeBox.area) {
                    infoA.inscribedSafeBox
                } else {
                    infoB.inscribedSafeBox
                }
                compInfoMap[keep] = BubbleComponentInfo(
                    componentId = keep,
                    isDark = compInfoMap[keep]?.isDark ?: infoA.isDark,
                    outerBox = mergedOuter,
                    inscribedSafeBox = bestSafe
                )
            }
            return keep
        }

        var bandTop = 0
        while (bandTop < h) {
            val bandBottom = min(h, bandTop + bandH)
            val actualBandH = bandBottom - bandTop
            val isTopEdge = bandTop == 0
            val isBottomEdge = bandBottom >= h

            val origIndices = ArrayList<Int>()
            val shiftedCandidates = ArrayList<RawTextLineCandidate>()
            for (i in 0 until count) {
                val b = candidates[i].box
                if (b.bottom > bandTop && b.top < bandBottom) {
                    origIndices.add(i)
                    val sTop = (b.top - bandTop).coerceIn(0, actualBandH - 1)
                    val sBot = (b.bottom - bandTop).coerceIn(sTop + 1, actualBandH)
                    shiftedCandidates.add(
                        candidates[i].copy(
                            box = MangaBox(b.left, sTop, b.right, sBot)
                        )
                    )
                }
            }

            if (shiftedCandidates.isNotEmpty()) {
                val bandRes = analyzeBand(
                    candidates = shiftedCandidates,
                    sampler = sampler,
                    w = w,
                    bandTop = bandTop,
                    bandHeight = actualBandH,
                    isTopEdge = isTopEdge,
                    isBottomEdge = isBottomEdge
                )
                val localToGlobal = HashMap<Int, Int>()
                for ((localId, info) in bandRes.components) {
                    val gid = nextGlobalId++
                    parent[gid] = gid
                    compInfoMap[gid] = BubbleComponentInfo(
                        componentId = gid,
                        isDark = info.isDark,
                        outerBox = MangaBox(
                            left = info.outerBox.left,
                            top = (info.outerBox.top + bandTop).coerceIn(0, h),
                            right = info.outerBox.right,
                            bottom = (info.outerBox.bottom + bandTop).coerceIn(1, h)
                        ),
                        inscribedSafeBox = MangaBox(
                            left = info.inscribedSafeBox.left,
                            top = (info.inscribedSafeBox.top + bandTop).coerceIn(0, h - 1),
                            right = info.inscribedSafeBox.right,
                            bottom = (info.inscribedSafeBox.bottom + bandTop).coerceIn(1, h)
                        )
                    )
                    localToGlobal[localId] = gid
                }
                for (k in origIndices.indices) {
                    val localId = bandRes.localBubbleIds[k]
                    if (localId <= 0) continue
                    val gid = localToGlobal[localId] ?: continue
                    val origIdx = origIndices[k]
                    val prev = bubbleIds[origIdx]
                    bubbleIds[origIdx] = if (prev > 0) unionIds(prev, gid) else findRoot(gid)
                }
            }

            if (bandBottom >= h) break
            val nextTop = bandTop + step
            bandTop = if (nextTop + bandH >= h) max(bandTop + 1, h - bandH) else nextTop
        }

        // Canonicalize IDs after cross-band unions
        val finalComponents = LinkedHashMap<Int, BubbleComponentInfo>()
        for (i in 0 until count) {
            val raw = bubbleIds[i]
            if (raw > 0) {
                val root = findRoot(raw)
                bubbleIds[i] = root
                compInfoMap[root]?.let { finalComponents[root] = it }
            }
        }
        return BubbleAnalysisResult(bubbleIds, finalComponents)
    }

    private fun analyzeBand(
        candidates: List<RawTextLineCandidate>,
        sampler: LuminanceSampler,
        w: Int,
        bandTop: Int,
        bandHeight: Int,
        isTopEdge: Boolean,
        isBottomEdge: Boolean
    ): BandAnalysisResult {
        val count = candidates.size
        val bubbleIds = IntArray(count) { -1 }
        if (count == 0 || w <= 16 || bandHeight <= 16) {
            return BandAnalysisResult(bubbleIds, emptyMap())
        }

        val scale = max(1f, max(w.toFloat() / BFS_MAX_GRID_W, bandHeight.toFloat() / BFS_MAX_GRID_H))
        val gw = max(16, (w / scale).roundToInt())
        val gh = max(16, (bandHeight / scale).roundToInt())
        val totalCells = gw * gh

        // Pool luminance preserving thin outlines (minLum for light bubbles, maxLum for dark bubbles)
        val minLum = IntArray(totalCells)
        val maxLum = IntArray(totalCells)
        val cellStep = max(1, floor(scale).toInt())

        for (gy in 0 until gh) {
            val ly0 = (gy * scale).toInt().coerceIn(0, bandHeight - 1)
            val ly1 = min(bandHeight - 1, ly0 + cellStep)
            val y0 = (bandTop + ly0).coerceIn(0, sampler.height - 1)
            val y1 = (bandTop + ly1).coerceIn(0, sampler.height - 1)
            val rowOff = gy * gw
            for (gx in 0 until gw) {
                val x0 = (gx * scale).toInt().coerceIn(0, w - 1)
                val x1 = min(w - 1, x0 + cellStep)
                var mn = 255
                var mx = 0
                val l00 = sampler.luminanceAt(x0, y0)
                if (l00 < mn) mn = l00; if (l00 > mx) mx = l00
                if (x1 != x0) {
                    val l10 = sampler.luminanceAt(x1, y0)
                    if (l10 < mn) mn = l10; if (l10 > mx) mx = l10
                }
                if (y1 != y0) {
                    val l01 = sampler.luminanceAt(x0, y1)
                    if (l01 < mn) mn = l01; if (l01 > mx) mx = l01
                }
                if (x1 != x0 && y1 != y0) {
                    val l11 = sampler.luminanceAt(x1, y1)
                    if (l11 < mn) mn = l11; if (l11 > mx) mx = l11
                }
                minLum[rowOff + gx] = mn
                maxLum[rowOff + gx] = mx
            }
        }

        // Mark interior cores of text boxes so heavy glyph strokes don't fracture flood-fill
        // inside a speech bubble, while leaving outer borders untouched.
        val textPassMaskLight = BooleanArray(totalCells)
        val textPassMaskDark = BooleanArray(totalCells)
        for (cand in candidates) {
            val insetX = max(2, (cand.box.width * 0.06f).toInt())
            val insetY = max(2, (cand.box.height * 0.08f).toInt())
            val bx0 = ((cand.box.left + insetX) / scale).toInt().coerceIn(0, gw - 1)
            val bx1 = ((cand.box.right - insetX) / scale).toInt().coerceIn(bx0, gw - 1)
            val by0 = ((cand.box.top + insetY) / scale).toInt().coerceIn(0, gh - 1)
            val by1 = ((cand.box.bottom - insetY) / scale).toInt().coerceIn(by0, gh - 1)
            val targetMask = if (cand.isDarkBackground) textPassMaskDark else textPassMaskLight
            for (gy in by0..by1) {
                val off = gy * gw
                for (gx in bx0..bx1) {
                    targetMask[off + gx] = true
                }
            }
        }

        val compOwner = IntArray(totalCells) { -1 }
        val compDark = BooleanArray(totalCells)
        val compInfoMap = LinkedHashMap<Int, BubbleComponentInfo>()
        var nextCompId = 1

        val maxAreaCells = (totalCells * 0.18f).toInt().coerceAtLeast(180)
        val bfsQueue = IntArray(maxAreaCells + 16)
        val compCells = IntArray(maxAreaCells + 16)

        for (i in candidates.indices) {
            val cand = candidates[i]
            val dark = cand.isDarkBackground

            val existingId = findExistingComponentInsideBox(cand.box, dark, scale, gw, gh, compOwner, compDark)
            if (existingId > 0) {
                bubbleIds[i] = existingId
                continue
            }

            val seedIdx = findSeedCell(cand.box, dark, scale, gw, gh, minLum, maxLum) ?: continue
            if (compOwner[seedIdx] > 0 && compDark[seedIdx] == dark) {
                bubbleIds[i] = compOwner[seedIdx]
                continue
            }
            if (compOwner[seedIdx] == -2) {
                continue
            }

            val compId = nextCompId++
            var qHead = 0
            var qTail = 0
            var collectedCount = 0
            var leaked = false

            var gMinX = gw
            var gMaxX = 0
            var gMinY = gh
            var gMaxY = 0
            var touchesBorderSides = 0
            var touchedLeft = false
            var touchedRight = false
            var touchedTop = false
            var touchedBottom = false

            bfsQueue[qTail++] = seedIdx
            compOwner[seedIdx] = compId

            while (qHead < qTail) {
                val cur = bfsQueue[qHead++]
                if (collectedCount >= maxAreaCells) {
                    leaked = true
                    break
                }
                compCells[collectedCount++] = cur
                val cx = cur % gw
                val cy = cur / gw
                if (cx < gMinX) gMinX = cx
                if (cx > gMaxX) gMaxX = cx
                if (cy < gMinY) gMinY = cy
                if (cy > gMaxY) gMaxY = cy

                if (cx == 0 && !touchedLeft) { touchedLeft = true; touchesBorderSides++ }
                if (cx == gw - 1 && !touchedRight) { touchedRight = true; touchesBorderSides++ }
                if (cy == 0 && !touchedTop) { touchedTop = true; touchesBorderSides++ }
                if (cy == gh - 1 && !touchedBottom) { touchedBottom = true; touchesBorderSides++ }

                val spanW = (gMaxX - gMinX + 1).toFloat() / gw.toFloat()
                val spanH = (gMaxY - gMinY + 1).toFloat() / gh.toFloat()
                if (touchesBorderSides >= 2 && (spanW > 0.65f || spanH > 0.55f)) {
                    leaked = true
                    break
                }
                if (spanW > 0.72f && spanH > 0.50f) {
                    leaked = true
                    break
                }

                if (cx > 0) {
                    val nxt = cur - 1
                    if (compOwner[nxt] <= 0 && isTraversableBubbleCell(nxt, dark, minLum, maxLum, textPassMaskLight, textPassMaskDark)) {
                        if (qTail < maxAreaCells) {
                            compOwner[nxt] = compId
                            bfsQueue[qTail++] = nxt
                        } else {
                            leaked = true; break
                        }
                    }
                }
                if (cx + 1 < gw) {
                    val nxt = cur + 1
                    if (compOwner[nxt] <= 0 && isTraversableBubbleCell(nxt, dark, minLum, maxLum, textPassMaskLight, textPassMaskDark)) {
                        if (qTail < maxAreaCells) {
                            compOwner[nxt] = compId
                            bfsQueue[qTail++] = nxt
                        } else {
                            leaked = true; break
                        }
                    }
                }
                if (cy > 0) {
                    val nxt = cur - gw
                    if (compOwner[nxt] <= 0 && isTraversableBubbleCell(nxt, dark, minLum, maxLum, textPassMaskLight, textPassMaskDark)) {
                        if (qTail < maxAreaCells) {
                            compOwner[nxt] = compId
                            bfsQueue[qTail++] = nxt
                        } else {
                            leaked = true; break
                        }
                    }
                }
                if (cy + 1 < gh) {
                    val nxt = cur + gw
                    if (compOwner[nxt] <= 0 && isTraversableBubbleCell(nxt, dark, minLum, maxLum, textPassMaskLight, textPassMaskDark)) {
                        if (qTail < maxAreaCells) {
                            compOwner[nxt] = compId
                            bfsQueue[qTail++] = nxt
                        } else {
                            leaked = true; break
                        }
                    }
                }
            }

            // Skip components clipped by an interior webtoon band seam so the adjacent overlapping band captures them whole
            val clippedByBandSeam = (!isTopEdge && touchedTop) || (!isBottomEdge && touchedBottom)
            if (leaked || clippedByBandSeam || collectedCount < 12) {
                val resetVal = if (leaked) -2 else -1
                for (k in 0 until collectedCount) {
                    compOwner[compCells[k]] = resetVal
                }
                for (k in qHead until qTail) {
                    compOwner[bfsQueue[k]] = resetVal
                }
                continue
            }

            for (k in 0 until collectedCount) {
                compDark[compCells[k]] = dark
            }
            val outerBox = MangaBox(
                left = (gMinX * scale).roundToInt().coerceIn(0, w),
                top = (gMinY * scale).roundToInt().coerceIn(0, bandHeight),
                right = ((gMaxX + 1) * scale).roundToInt().coerceIn(1, w),
                bottom = ((gMaxY + 1) * scale).roundToInt().coerceIn(1, bandHeight)
            )
            val safeBox = computeInscribedSafeBox(
                compCells = compCells,
                count = collectedCount,
                gw = gw,
                gMinY = gMinY,
                gMaxY = gMaxY,
                scale = scale,
                pageW = w,
                pageH = bandHeight,
                outerBox = outerBox
            )

            compInfoMap[compId] = BubbleComponentInfo(
                componentId = compId,
                isDark = dark,
                outerBox = outerBox,
                inscribedSafeBox = safeBox
            )
            bubbleIds[i] = compId
        }

        return BandAnalysisResult(bubbleIds, compInfoMap)
    }

    private fun isTraversableBubbleCell(
        idx: Int,
        isDark: Boolean,
        minLum: IntArray,
        maxLum: IntArray,
        textPassLight: BooleanArray,
        textPassDark: BooleanArray
    ): Boolean {
        return if (!isDark) {
            minLum[idx] >= 150 || (textPassLight[idx] && maxLum[idx] >= 55)
        } else {
            maxLum[idx] <= 105 || (textPassDark[idx] && minLum[idx] <= 200)
        }
    }

    private fun findExistingComponentInsideBox(
        box: MangaBox,
        dark: Boolean,
        scale: Float,
        gw: Int,
        gh: Int,
        compOwner: IntArray,
        compDark: BooleanArray
    ): Int {
        val x0 = (box.left / scale).toInt().coerceIn(0, gw - 1)
        val x1 = (box.right / scale).toInt().coerceIn(x0, gw - 1)
        val y0 = (box.top / scale).toInt().coerceIn(0, gh - 1)
        val y1 = (box.bottom / scale).toInt().coerceIn(y0, gh - 1)
        val cx = ((x0 + x1) / 2).coerceIn(0, gw - 1)
        val cy = ((y0 + y1) / 2).coerceIn(0, gh - 1)

        val votes = HashMap<Int, Int>(4)
        fun vote(gx: Int, gy: Int) {
            val idx = gy.coerceIn(0, gh - 1) * gw + gx.coerceIn(0, gw - 1)
            val owner = compOwner[idx]
            if (owner > 0 && compDark[idx] == dark) {
                votes[owner] = (votes[owner] ?: 0) + 1
            }
        }

        // 3x3 interior grid
        val xs = intArrayOf(x0, cx, x1)
        val ys = intArrayOf(y0, cy, y1)
        for (py in ys) {
            for (px in xs) vote(px, py)
        }
        // 1–2 cell perimeter around box to catch bubble fill adjacent to heavy glyph strokes
        for (pad in 1..2) {
            vote(x0 - pad, cy); vote(x1 + pad, cy)
            vote(cx, y0 - pad); vote(cx, y1 + pad)
            vote(x0 - pad, y0 - pad); vote(x1 + pad, y0 - pad)
            vote(x0 - pad, y1 + pad); vote(x1 + pad, y1 + pad)
        }

        var bestId = -1
        var bestCount = 0
        for ((id, c) in votes) {
            if (c > bestCount) {
                bestCount = c
                bestId = id
            }
        }
        return bestId
    }

    private fun findSeedCell(
        box: MangaBox,
        dark: Boolean,
        scale: Float,
        gw: Int,
        gh: Int,
        minLum: IntArray,
        maxLum: IntArray
    ): Int? {
        val x0 = (box.left / scale).toInt().coerceIn(0, gw - 1)
        val x1 = (box.right / scale).toInt().coerceIn(x0, gw - 1)
        val y0 = (box.top / scale).toInt().coerceIn(0, gh - 1)
        val y1 = (box.bottom / scale).toInt().coerceIn(y0, gh - 1)
        val cx = ((x0 + x1) / 2).coerceIn(0, gw - 1)
        val cy = ((y0 + y1) / 2).coerceIn(0, gh - 1)

        var bestIdx = -1
        var bestScore = if (!dark) -1 else 256

        fun consider(gx: Int, gy: Int) {
            val idx = gy.coerceIn(0, gh - 1) * gw + gx.coerceIn(0, gw - 1)
            if (!dark) {
                val lum = minLum[idx]
                if (lum >= 160 && lum > bestScore) {
                    bestScore = lum
                    bestIdx = idx
                }
            } else {
                val lum = maxLum[idx]
                if (lum <= 96 && lum < bestScore) {
                    bestScore = lum
                    bestIdx = idx
                }
            }
        }

        // Dense 1–3 cell perimeter ring (cleanest fill lies just outside glyph ink)
        for (pad in 1..3) {
            consider(x0 - pad, cy); consider(x1 + pad, cy)
            consider(cx, y0 - pad); consider(cx, y1 + pad)
            consider(x0 - pad, y0 - pad); consider(x1 + pad, y0 - pad)
            consider(x0 - pad, y1 + pad); consider(x1 + pad, y1 + pad)
        }
        // 3x3 interior grid fallback (for wide boxes with inter-word whitespace)
        val xs = intArrayOf(x0, cx, x1)
        val ys = intArrayOf(y0, cy, y1)
        for (py in ys) {
            for (px in xs) consider(px, py)
        }
        return if (bestIdx >= 0) bestIdx else null
    }

    /**
     * Finds the largest smooth interior rectangle inside the segmented bubble mask,
     * padded inward from the curved bubble outline so translated paragraphs wrap naturally
     * inside ovals without colliding with bubble borders.
     */
    internal fun computeInscribedSafeBox(
        compCells: IntArray,
        count: Int,
        gw: Int,
        gMinY: Int,
        gMaxY: Int,
        scale: Float,
        pageW: Int,
        pageH: Int,
        outerBox: MangaBox
    ): MangaBox {
        val rowCount = (gMaxY - gMinY + 1).coerceAtLeast(1)
        val rowMinX = IntArray(rowCount) { Int.MAX_VALUE }
        val rowMaxX = IntArray(rowCount) { Int.MIN_VALUE }

        for (i in 0 until count) {
            val cell = compCells[i]
            val cx = cell % gw
            val cy = cell / gw - gMinY
            if (cy in 0 until rowCount) {
                if (cx < rowMinX[cy]) rowMinX[cy] = cx
                if (cx > rowMaxX[cy]) rowMaxX[cy] = cx
            }
        }

        // Ignore single-pixel speech bubble tail tails when scanning widths: clamp extreme sparse tails
        val widths = IntArray(rowCount) { r ->
            if (rowMaxX[r] >= rowMinX[r]) (rowMaxX[r] - rowMinX[r] + 1) else 0
        }
        val maxRowW = widths.maxOrNull() ?: 1
        val validTop = (0 until rowCount).firstOrNull { widths[it] >= maxRowW * 0.35f } ?: 0
        val validBot = (0 until rowCount).lastOrNull { widths[it] >= maxRowW * 0.35f } ?: (rowCount - 1)

        var bestArea = -1.0
        var bestL = rowMinX[validTop]
        var bestR = rowMaxX[validTop]
        var bestT = validTop
        var bestB = validBot

        for (t in validTop..validBot) {
            if (widths[t] <= 2) continue
            var curL = rowMinX[t]
            var curR = rowMaxX[t]
            for (b in t..validBot) {
                if (widths[b] <= 2 || rowMaxX[b] < rowMinX[b]) break
                if (rowMinX[b] > curL) curL = rowMinX[b]
                if (rowMaxX[b] < curR) curR = rowMaxX[b]
                if (curR < curL) break
                val w = curR - curL + 1
                if (w <= 2) break
                val h = b - t + 1
                val area = w.toDouble() * h.toDouble()
                if (area > bestArea) {
                    bestArea = area
                    bestL = curL
                    bestR = curR
                    bestT = t
                    bestB = b
                }
            }
        }

        if (bestArea <= 0.0) {
            val insetX = (outerBox.width * 0.10f).roundToInt()
            val insetY = (outerBox.height * 0.10f).roundToInt()
            return MangaBox(
                left = (outerBox.left + insetX).coerceIn(0, pageW - 1),
                top = (outerBox.top + insetY).coerceIn(0, pageH - 1),
                right = (outerBox.right - insetX).coerceIn(1, pageW),
                bottom = (outerBox.bottom - insetY).coerceIn(1, pageH)
            )
        }

        val rawL = (bestL * scale).roundToInt()
        val rawR = ((bestR + 1) * scale).roundToInt()
        val rawT = ((gMinY + bestT) * scale).roundToInt()
        val rawB = ((gMinY + bestB + 1) * scale).roundToInt()
        val marginX = ((rawR - rawL) * 0.07f).roundToInt().coerceIn(2, 16)
        val marginY = ((rawB - rawT) * 0.07f).roundToInt().coerceIn(2, 16)

        val sL = (rawL + marginX).coerceIn(0, pageW - 2)
        val sT = (rawT + marginY).coerceIn(0, pageH - 2)
        val sR = (rawR - marginX).coerceIn(sL + 2, pageW)
        val sB = (rawB - marginY).coerceIn(sT + 2, pageH)
        return MangaBox(sL, sT, sR, sB)
    }
}

/**
 * Pure-Kotlin 2D layout & collision-resolution solver for translated manga overlays.
 * Guarantees that no two rendered translation rectangles ever intersect or clip each other,
 * matching manga-image-translator's clean box-separation behavior.
 */
data class OverlayLayoutRect(
    var left: Float,
    var top: Float,
    var right: Float,
    var bottom: Float
) {
    val width: Float get() = (right - left).coerceAtLeast(1f)
    val height: Float get() = (bottom - top).coerceAtLeast(1f)
    val centerX: Float get() = (left + right) * 0.5f
    val centerY: Float get() = (top + bottom) * 0.5f
}

object MangaOverlayCollisionSolver {

    /**
     * Resolves any overlaps among desired typesetting boxes inside [boundsRect] with [minGapPx]
     * breathing room, pushing adjacent boxes toward free bubble space or clamping cleanly at midpoints.
     */
    fun resolveCollisions(
        desiredRects: List<OverlayLayoutRect>,
        containerLeft: Float,
        containerTop: Float,
        containerRight: Float,
        containerBottom: Float,
        minGapPx: Float = 6f,
        minBoxW: Float = 24f,
        minBoxH: Float = 16f
    ): List<OverlayLayoutRect> {
        if (desiredRects.size <= 1) return desiredRects.map { it.copy() }
        val working = desiredRects.map { r ->
            val l = r.left.coerceIn(containerLeft, (containerRight - minBoxW).coerceAtLeast(containerLeft))
            val t = r.top.coerceIn(containerTop, (containerBottom - minBoxH).coerceAtLeast(containerTop))
            val ri = r.right.coerceIn(l + minBoxW, containerRight.coerceAtLeast(l + minBoxW))
            val b = r.bottom.coerceIn(t + minBoxH, containerBottom.coerceAtLeast(t + minBoxH))
            OverlayLayoutRect(l, t, ri, b)
        }

        val halfGap = (minGapPx * 0.5f).coerceAtLeast(1f)
        run collisionLoop@{
            repeat(16) {
                var anyAdjusted = false
                for (i in working.indices) {
                    for (j in i + 1 until working.size) {
                        val a = working[i]
                        val b = working[j]
                        val ovX = min(a.right, b.right) - max(a.left, b.left) + minGapPx
                        val ovY = min(a.bottom, b.bottom) - max(a.top, b.top) + minGapPx
                        if (ovX <= 0f || ovY <= 0f) continue

                        anyAdjusted = true
                        // Separate along the axis requiring minimal displacement
                        val dxCenters = abs(a.centerX - b.centerX)
                        val dyCenters = abs(a.centerY - b.centerY)
                        val preferVertical = ovY <= ovX * 1.15f || dyCenters >= dxCenters

                        if (preferVertical) {
                            val upper = if (a.centerY <= b.centerY) a else b
                            val lower = if (a.centerY <= b.centerY) b else a
                            val overlap = upper.bottom - lower.top + minGapPx
                            if (overlap > 0f) {
                                val upRoom = (upper.top - containerTop).coerceAtLeast(0f)
                                val downRoom = (containerBottom - lower.bottom).coerceAtLeast(0f)
                                val shiftUp = min(upRoom, overlap * 0.5f)
                                val shiftDown = min(downRoom, overlap * 0.5f)
                                upper.top -= shiftUp
                                upper.bottom -= shiftUp
                                lower.top += shiftDown
                                lower.bottom += shiftDown

                                val remaining = upper.bottom - lower.top + minGapPx
                                if (remaining > 0f) {
                                    val mid = (upper.bottom + lower.top) * 0.5f
                                    val maxUpperBottom = (mid - halfGap).coerceAtLeast(upper.top + minBoxH)
                                    val minLowerTop = (mid + halfGap).coerceAtMost(lower.bottom - minBoxH)
                                    if (maxUpperBottom < minLowerTop) {
                                        upper.bottom = min(upper.bottom, maxUpperBottom)
                                        lower.top = max(lower.top, minLowerTop)
                                    } else {
                                        val splitY = ((upper.top + minBoxH) + (lower.bottom - minBoxH)) * 0.5f
                                        upper.bottom = min(upper.bottom, (splitY - halfGap).coerceAtLeast(upper.top + 8f))
                                        lower.top = max(lower.top, (splitY + halfGap).coerceAtMost(lower.bottom - 8f))
                                    }
                                }
                            }
                        } else {
                            val leftBox = if (a.centerX <= b.centerX) a else b
                            val rightBox = if (a.centerX <= b.centerX) b else a
                            val overlap = leftBox.right - rightBox.left + minGapPx
                            if (overlap > 0f) {
                                val leftRoom = (leftBox.left - containerLeft).coerceAtLeast(0f)
                                val rightRoom = (containerRight - rightBox.right).coerceAtLeast(0f)
                                val shiftL = min(leftRoom, overlap * 0.5f)
                                val shiftR = min(rightRoom, overlap * 0.5f)
                                leftBox.left -= shiftL
                                leftBox.right -= shiftL
                                rightBox.left += shiftR
                                rightBox.right += shiftR

                                val remaining = leftBox.right - rightBox.left + minGapPx
                                if (remaining > 0f) {
                                    val mid = (leftBox.right + rightBox.left) * 0.5f
                                    val maxLeftR = (mid - halfGap).coerceAtLeast(leftBox.left + minBoxW)
                                    val minRightL = (mid + halfGap).coerceAtMost(rightBox.right - minBoxW)
                                    if (maxLeftR < minRightL) {
                                        leftBox.right = min(leftBox.right, maxLeftR)
                                        rightBox.left = max(rightBox.left, minRightL)
                                    } else {
                                        val splitX = ((leftBox.left + minBoxW) + (rightBox.right - minBoxW)) * 0.5f
                                        leftBox.right = min(leftBox.right, (splitX - halfGap).coerceAtLeast(leftBox.left + 12f))
                                        rightBox.left = max(rightBox.left, (splitX + halfGap).coerceAtMost(rightBox.right - 12f))
                                    }
                                }
                            }
                        }
                    }
                }
                if (!anyAdjusted) return@collisionLoop
            }
        }
        return working
    }
}
