package com.example.data.ai

import kotlin.math.ceil
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

data class InferenceTileRegion(
    val index: Int,
    val totalTiles: Int,
    val srcX: Int,
    val srcY: Int,
    val width: Int,
    val height: Int,
    val hasLeftNeighbor: Boolean,
    val hasTopNeighbor: Boolean,
    val hasRightNeighbor: Boolean,
    val hasBottomNeighbor: Boolean
)

/**
 * Pure, framework-independent planner for tiled neural super-resolution inference,
 * safe dimension capping (preserving aspect ratio), and overlap feather blending.
 */
object TiledInferencePlanner {

    fun computePreInferenceFitDimensions(
        srcWidth: Int,
        srcHeight: Int,
        requestedOutputScale: Int,
        maxOutputDimension: Int,
        maxOutputPixels: Long
    ): Pair<Int, Int> {
        val w = srcWidth.coerceAtLeast(1)
        val h = srcHeight.coerceAtLeast(1)
        val scale = requestedOutputScale.coerceIn(1, 8)
        val rawOutW = w.toLong() * scale.toLong()
        val rawOutH = h.toLong() * scale.toLong()
        val rawOutPixels = rawOutW * rawOutH

        if (rawOutW <= maxOutputDimension && rawOutH <= maxOutputDimension && rawOutPixels <= maxOutputPixels) {
            return w to h
        }

        val maxSide = maxOf(rawOutW, rawOutH).toDouble()
        val dimRatio = if (maxSide > maxOutputDimension) maxOutputDimension.toDouble() / maxSide else 1.0
        val areaRatio = if (rawOutPixels > maxOutputPixels) sqrt(maxOutputPixels.toDouble() / rawOutPixels.toDouble()) else 1.0
        val fitRatio = minOf(dimRatio, areaRatio).coerceIn(0.05, 1.0)

        val fittedW = (w * fitRatio).roundToInt().coerceAtLeast(16)
        val fittedH = (h * fitRatio).roundToInt().coerceAtLeast(16)
        return fittedW to fittedH
    }

    fun planTiles(
        imageWidth: Int,
        imageHeight: Int,
        tileSize: Int,
        overlap: Int
    ): List<InferenceTileRegion> {
        require(imageWidth > 0 && imageHeight > 0) { "Dimensiones inválidas: ${imageWidth}x${imageHeight}" }
        val safeTile = tileSize.coerceAtLeast(32)
        val safeOverlap = overlap.coerceIn(0, safeTile / 3)
        val step = (safeTile - safeOverlap).coerceAtLeast(16)

        val xStarts = computeAxisStarts(imageWidth, safeTile, step)
        val yStarts = computeAxisStarts(imageHeight, safeTile, step)
        val total = xStarts.size * yStarts.size

        val out = ArrayList<InferenceTileRegion>(total)
        var index = 0
        for (yi in yStarts.indices) {
            val sy = yStarts[yi]
            val th = min(safeTile, imageHeight - sy).coerceAtLeast(1)
            for (xi in xStarts.indices) {
                val sx = xStarts[xi]
                val tw = min(safeTile, imageWidth - sx).coerceAtLeast(1)
                out.add(
                    InferenceTileRegion(
                        index = index++,
                        totalTiles = total,
                        srcX = sx,
                        srcY = sy,
                        width = tw,
                        height = th,
                        hasLeftNeighbor = sx > 0,
                        hasTopNeighbor = sy > 0,
                        hasRightNeighbor = sx + tw < imageWidth,
                        hasBottomNeighbor = sy + th < imageHeight
                    )
                )
            }
        }
        return out
    }

    private fun computeAxisStarts(totalLength: Int, tileSize: Int, step: Int): List<Int> {
        if (totalLength <= tileSize) return listOf(0)
        val starts = mutableListOf<Int>()
        var pos = 0
        while (pos + tileSize < totalLength) {
            starts.add(pos)
            pos += step
        }
        val lastStart = (totalLength - tileSize).coerceAtLeast(0)
        if (starts.isEmpty() || starts.last() != lastStart) {
            starts.add(lastStart)
        }
        return starts
    }

    /**
     * Computes a smooth 0..1 linear feather weight for [localX, localY] inside an output tile.
     * Outer image edges keep full weight (1.0f), while overlapping interior boundaries ramp cleanly
     * so adjacent neural tiles blend seamlessly with zero visible seams.
     */
    fun computeFeatherWeight(
        localX: Int,
        localY: Int,
        tileOutWidth: Int,
        tileOutHeight: Int,
        overlapOut: Int,
        hasLeftNeighbor: Boolean,
        hasTopNeighbor: Boolean,
        hasRightNeighbor: Boolean,
        hasBottomNeighbor: Boolean
    ): Float {
        if (overlapOut <= 0) return 1f
        val wx = when {
            hasLeftNeighbor && localX < overlapOut -> (localX + 0.5f) / overlapOut.toFloat()
            hasRightNeighbor && localX >= tileOutWidth - overlapOut -> ((tileOutWidth - 1 - localX) + 0.5f) / overlapOut.toFloat()
            else -> 1f
        }.coerceIn(0.02f, 1f)

        val wy = when {
            hasTopNeighbor && localY < overlapOut -> (localY + 0.5f) / overlapOut.toFloat()
            hasBottomNeighbor && localY >= tileOutHeight - overlapOut -> ((tileOutHeight - 1 - localY) + 0.5f) / overlapOut.toFloat()
            else -> 1f
        }.coerceIn(0.02f, 1f)

        return wx * wy
    }

    /**
     * Precomputes a 1D axis feather weight lookup table for fast row/column blending
     * without per-pixel branch evaluations inside inner tensor copy loops.
     */
    fun computeFeatherAxisWeights(
        axisOutputLength: Int,
        overlapOut: Int,
        hasStartNeighbor: Boolean,
        hasEndNeighbor: Boolean
    ): FloatArray {
        val len = axisOutputLength.coerceAtLeast(1)
        val out = FloatArray(len) { 1f }
        if (overlapOut <= 0) return out
        val invOverlap = 1f / overlapOut.toFloat()
        if (hasStartNeighbor) {
            val limit = min(overlapOut, len)
            for (i in 0 until limit) {
                out[i] = ((i + 0.5f) * invOverlap).coerceIn(0.02f, 1f)
            }
        }
        if (hasEndNeighbor) {
            val start = (len - overlapOut).coerceAtLeast(0)
            for (i in start until len) {
                val edgeWeight = (((len - 1 - i) + 0.5f) * invOverlap).coerceIn(0.02f, 1f)
                if (edgeWeight < out[i]) {
                    out[i] = edgeWeight
                }
            }
        }
        return out
    }

    fun estimateTotalOutputMegapixels(width: Int, height: Int, scale: Int): Double {
        val outPx = width.toDouble() * scale * height.toDouble() * scale
        return ceil(outPx / 100_000.0) / 10.0
    }
}
