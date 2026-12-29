package com.example.data.editor

import android.graphics.Bitmap
import java.io.ByteArrayOutputStream
import java.io.OutputStream
import kotlin.math.min

/**
 * Pure Kotlin GIF89a LZW animated encoder for exporting Kuro Studio timelines
 * into looping animated GIFs without native JNI binaries.
 */
class AnimatedGifEncoder(
    private val delayMs: Int = 67, // ~15 fps default
    private val repeatCount: Int = 0 // 0 = loop forever
) {
    private var width = 0
    private var height = 0
    private var out: OutputStream? = null
    private var started = false
    private var firstFrame = true

    // Fixed 6x6x6 RGB cube (216 colors) + 40 grayscale shades = 256 palette
    private val colorPaletteBytes = ByteArray(256 * 3).apply {
        var idx = 0
        for (r in 0..5) {
            for (g in 0..5) {
                for (b in 0..5) {
                    this[idx++] = (r * 51).toByte()
                    this[idx++] = (g * 51).toByte()
                    this[idx++] = (b * 51).toByte()
                }
            }
        }
        for (i in 0 until 40) {
            val v = (i * 255 / 39).toByte()
            this[idx++] = v
            this[idx++] = v
            this[idx++] = v
        }
    }

    fun start(os: OutputStream, w: Int, h: Int): Boolean {
        width = w.coerceAtLeast(16)
        height = h.coerceAtLeast(16)
        out = os
        firstFrame = true
        return try {
            os.write("GIF89a".toByteArray(Charsets.US_ASCII))
            writeShort(width)
            writeShort(height)
            // Global Color Table Flag=1, Color Res=7, Sort=0, Size=7 (256 colors) -> 0xF7
            os.write(0xF7)
            os.write(0) // Background color index
            os.write(0) // Pixel aspect ratio
            os.write(colorPaletteBytes)
            writeNetscapeLoopExt()
            started = true
            true
        } catch (_: Throwable) {
            started = false
            false
        }
    }

    fun addFrame(bitmap: Bitmap): Boolean {
        if (!started || out == null) return false
        val scaled = if (bitmap.width != width || bitmap.height != height) {
            Bitmap.createScaledBitmap(bitmap, width, height, true)
        } else {
            bitmap
        }
        return try {
            val pixels = IntArray(width * height)
            scaled.getPixels(pixels, 0, width, 0, 0, width, height)
            val indexed = ByteArray(pixels.size)
            for (i in pixels.indices) {
                val argb = pixels[i]
                val r = (argb shr 16) and 0xFF
                val g = (argb shr 8) and 0xFF
                val b = argb and 0xFF
                val ri = (r * 5 + 127) / 255
                val gi = (g * 5 + 127) / 255
                val bi = (b * 5 + 127) / 255
                indexed[i] = (ri * 36 + gi * 6 + bi).toByte()
            }

            writeGraphicCtrlExt()
            writeImageDesc()
            writePixelsLzw(indexed)
            firstFrame = false
            true
        } catch (_: Throwable) {
            false
        } finally {
            if (scaled !== bitmap) scaled.recycle()
        }
    }

    fun finish(): Boolean {
        if (!started || out == null) return false
        return try {
            out?.write(0x3B) // GIF Trailer
            out?.flush()
            true
        } catch (_: Throwable) {
            false
        } finally {
            started = false
        }
    }

    private fun writeNetscapeLoopExt() {
        val os = out ?: return
        os.write(0x21)
        os.write(0xFF)
        os.write(11)
        os.write("NETSCAPE2.0".toByteArray(Charsets.US_ASCII))
        os.write(3)
        os.write(1)
        writeShort(repeatCount)
        os.write(0)
    }

    private fun writeGraphicCtrlExt() {
        val os = out ?: return
        os.write(0x21)
        os.write(0xF9)
        os.write(4)
        os.write(0) // disposal=0, no transparency
        val delayCentis = (delayMs / 10).coerceIn(2, 600)
        writeShort(delayCentis)
        os.write(0)
        os.write(0)
    }

    private fun writeImageDesc() {
        val os = out ?: return
        os.write(0x2C)
        writeShort(0)
        writeShort(0)
        writeShort(width)
        writeShort(height)
        os.write(0) // Use Global Color Table
    }

    private fun writePixelsLzw(indexedPixels: ByteArray) {
        val os = out ?: return
        val initCodeSize = 8
        os.write(initCodeSize)
        val lzwData = LzwGifCompressor(width, height, indexedPixels, initCodeSize).encode()
        os.write(lzwData)
        os.write(0) // block terminator
    }

    private fun writeShort(value: Int) {
        out?.write(value and 0xFF)
        out?.write((value shr 8) and 0xFF)
    }
}

private class LzwGifCompressor(
    private val imgW: Int,
    private val imgH: Int,
    private val pixAry: ByteArray,
    private val initCodeSize: Int
) {
    private val EOF = -1
    private val BITS = 12
    private val HSIZE = 5003

    private var remaining = imgW * imgH
    private var curPixel = 0

    private var nBits = 0
    private val maxBits = BITS
    private var maxCode = 0
    private val maxMaxCode = 1 shl BITS

    private val htab = IntArray(HSIZE)
    private val codetab = IntArray(HSIZE)
    private var freeEnt = 0
    private var clearFlg = false
    private var gInitBits = 0
    private var clearCode = 0
    private var eofCode = 0

    private var curAccum = 0
    private var curBits = 0
    private val masks = intArrayOf(
        0x0000, 0x0001, 0x0003, 0x0007, 0x000F, 0x001F, 0x003F, 0x007F,
        0x00FF, 0x01FF, 0x03FF, 0x07FF, 0x0FFF, 0x1FFF, 0x3FFF, 0x7FFF, 0xFFFF
    )
    private var aCount = 0
    private val accum = ByteArray(256)
    private val outStream = ByteArrayOutputStream()

    fun encode(): ByteArray {
        compress(initCodeSize + 1)
        return outStream.toByteArray()
    }

    private fun nextPixel(): Int {
        if (remaining == 0) return EOF
        remaining--
        return pixAry[curPixel++].toInt() and 0xFF
    }

    private fun compress(initBits: Int) {
        gInitBits = initBits
        clearFlg = false
        nBits = gInitBits
        maxCode = (1 shl nBits) - 1
        clearCode = 1 shl (initBits - 1)
        eofCode = clearCode + 1
        freeEnt = clearCode + 2
        aCount = 0

        var ent = nextPixel()
        var hshift = 0
        var fcode = HSIZE
        while (fcode < 65536) {
            hshift++
            fcode *= 2
        }
        hshift = 8 - hshift
        val hsizeReg = HSIZE
        clHash(hsizeReg)
        output(clearCode)

        outer@ while (true) {
            val c = nextPixel()
            if (c == EOF) break
            fcode = (c shl maxBits) + ent
            var i = (c shl hshift) xor ent
            if (htab[i] == fcode) {
                ent = codetab[i]
                continue
            } else if (htab[i] >= 0) {
                var disp = hsizeReg - i
                if (i == 0) disp = 1
                do {
                    i -= disp
                    if (i < 0) i += hsizeReg
                    if (htab[i] == fcode) {
                        ent = codetab[i]
                        continue@outer
                    }
                } while (htab[i] >= 0)
            }
            output(ent)
            ent = c
            if (freeEnt < maxMaxCode) {
                codetab[i] = freeEnt++
                htab[i] = fcode
            } else {
                clHash(HSIZE)
                freeEnt = clearCode + 2
                clearFlg = true
                output(clearCode)
            }
        }
        output(ent)
        output(eofCode)
    }

    private fun clHash(hsize: Int) {
        for (i in 0 until hsize) htab[i] = -1
    }

    private fun output(code: Int) {
        curAccum = curAccum and masks[curBits]
        if (curBits > 0) curAccum = curAccum or (code shl curBits) else curAccum = code
        curBits += nBits
        while (curBits >= 8) {
            charOut((curAccum and 0xFF).toByte())
            curAccum = curAccum shr 8
            curBits -= 8
        }
        if (freeEnt > maxCode || clearFlg) {
            if (clearFlg) {
                nBits = gInitBits
                maxCode = (1 shl nBits) - 1
                clearFlg = false
            } else {
                nBits++
                maxCode = if (nBits == maxBits) maxMaxCode else (1 shl nBits) - 1
            }
        }
        if (code == eofCode) {
            while (curBits > 0) {
                charOut((curAccum and 0xFF).toByte())
                curAccum = curAccum shr 8
                curBits -= 8
            }
            flushChar()
        }
    }

    private fun charOut(c: Byte) {
        accum[aCount++] = c
        if (aCount >= 254) flushChar()
    }

    private fun flushChar() {
        if (aCount > 0) {
            outStream.write(min(aCount, 255))
            outStream.write(accum, 0, aCount)
            aCount = 0
        }
    }
}
