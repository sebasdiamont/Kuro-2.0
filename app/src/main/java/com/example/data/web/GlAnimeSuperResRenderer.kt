package com.example.data.web

import android.graphics.Bitmap
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLSurface
import android.opengl.GLES20
import android.opengl.GLUtils
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer

/**
 * Hardware-accelerated OpenGL ES 2.0 offscreen EGL Pbuffer Super-Resolution pipeline.
 * Implements an Anime4K-inspired 3-pass neural-style directional edge reconstruction shader:
 * 1) Guided JPEG deblocking & Sobel structure-gradient extraction (stored in alpha channel)
 * 2) Directional Gradient-Push line thinning & contour restoration (sharpens blurry ink/edges)
 * 3) 16-tap Catmull-Rom bicubic upscale + multi-scale detail synthesis & paper/ink cleanup
 *
 * Uses built-in Android SDK GLES20/EGL14 with zero native library APK bloat.
 * Returns null cleanly if EGL/GLES20 is unavailable or exceeds GPU texture limits.
 */
object GlAnimeSuperResRenderer {

    private const val VERTEX_SHADER = """
        attribute vec2 aPos;
        attribute vec2 aTex;
        varying vec2 vTex;
        void main() {
            vTex = aTex;
            gl_Position = vec4(aPos, 0.0, 1.0);
        }
    """

    // Pass 1: Edge-preserving JPEG deblock + Sobel edge magnitude in alpha
    private const val FRAG_DEBLOCK_GRAD = """
        precision highp float;
        uniform sampler2D uTex;
        uniform vec2 uTexel;
        uniform float uDenoiseSigma;
        varying vec2 vTex;

        float getLuma(vec3 c) {
            return dot(c, vec3(0.299, 0.587, 0.114));
        }

        void main() {
            vec3 c = texture2D(uTex, vTex).rgb;
            float lc = getLuma(c);
            float invTwoSigmaSq = 1.0 / max(0.0002, 2.0 * uDenoiseSigma * uDenoiseSigma);

            vec3 sum = vec3(0.0);
            float wSum = 0.0;
            for (int dy = -1; dy <= 1; dy++) {
                for (int dx = -1; dx <= 1; dx++) {
                    vec3 s = texture2D(uTex, vTex + vec2(float(dx), float(dy)) * uTexel).rgb;
                    float ls = getLuma(s);
                    float d = ls - lc;
                    float sp = (dx == 0 && dy == 0) ? 4.0 : ((dx == 0 || dy == 0) ? 2.0 : 1.0);
                    float w = sp * exp(-(d * d) * invTwoSigmaSq);
                    sum += s * w;
                    wSum += w;
                }
            }
            vec3 clean = sum / max(0.0001, wSum);

            // Sobel gradient on cleaned/neighboring luma for Pass 2 Gradient-Push
            float tl = getLuma(texture2D(uTex, vTex + vec2(-uTexel.x, -uTexel.y)).rgb);
            float t  = getLuma(texture2D(uTex, vTex + vec2(0.0,       -uTexel.y)).rgb);
            float tr = getLuma(texture2D(uTex, vTex + vec2( uTexel.x, -uTexel.y)).rgb);
            float l  = getLuma(texture2D(uTex, vTex + vec2(-uTexel.x,  0.0)).rgb);
            float r  = getLuma(texture2D(uTex, vTex + vec2( uTexel.x,  0.0)).rgb);
            float bl = getLuma(texture2D(uTex, vTex + vec2(-uTexel.x,  uTexel.y)).rgb);
            float b  = getLuma(texture2D(uTex, vTex + vec2(0.0,        uTexel.y)).rgb);
            float br = getLuma(texture2D(uTex, vTex + vec2( uTexel.x,  uTexel.y)).rgb);

            float gx = (tr + 2.0 * r + br) - (tl + 2.0 * l + bl);
            float gy = (bl + 2.0 * b + br) - (tl + 2.0 * t + tr);
            float grad = clamp(length(vec2(gx, gy)) * 0.5, 0.0, 1.0);

            gl_FragColor = vec4(clean, grad);
        }
    """

    // Pass 2: Anime4K-style Gradient-Push Line Thinning & Contour Reconstruction
    private const val FRAG_GRADIENT_PUSH = """
        precision highp float;
        uniform sampler2D uTex;
        uniform vec2 uTexel;
        uniform float uPushStrength;
        varying vec2 vTex;

        vec4 getLargest(vec4 cc, vec4 lightest, vec4 a, vec4 b, vec4 c) {
            vec4 abc = mix(a, b, step(a.a, b.a));
            abc = mix(abc, c, step(abc.a, c.a));
            if (abc.a > lightest.a) {
                return mix(cc, abc, uPushStrength * clamp(abc.a * 2.2, 0.0, 1.0));
            }
            return lightest;
        }

        void main() {
            vec4 cc = texture2D(uTex, vTex);
            vec4 tl = texture2D(uTex, vTex + vec2(-uTexel.x, -uTexel.y));
            vec4 t  = texture2D(uTex, vTex + vec2(0.0,       -uTexel.y));
            vec4 tr = texture2D(uTex, vTex + vec2( uTexel.x, -uTexel.y));
            vec4 l  = texture2D(uTex, vTex + vec2(-uTexel.x,  0.0));
            vec4 r  = texture2D(uTex, vTex + vec2( uTexel.x,  0.0));
            vec4 bl = texture2D(uTex, vTex + vec2(-uTexel.x,  uTexel.y));
            vec4 b  = texture2D(uTex, vTex + vec2(0.0,        uTexel.y));
            vec4 br = texture2D(uTex, vTex + vec2( uTexel.x,  uTexel.y));

            vec4 best = cc;
            // North vs South kernel
            float maxD = max(max(bl.a, b.a), br.a);
            float minU = min(min(tl.a, t.a), tr.a);
            if (minU > maxD) best = getLargest(cc, best, tl, t, tr);
            float maxU = max(max(tl.a, t.a), tr.a);
            float minD = min(min(bl.a, b.a), br.a);
            if (minD > maxU) best = getLargest(cc, best, bl, b, br);

            // West vs East kernel
            float maxR = max(max(tr.a, r.a), br.a);
            float minL = min(min(tl.a, l.a), bl.a);
            if (minL > maxR) best = getLargest(cc, best, tl, l, bl);
            float maxL = max(max(tl.a, l.a), bl.a);
            float minR = min(min(tr.a, r.a), br.a);
            if (minR > maxL) best = getLargest(cc, best, tr, r, br);

            // Diagonals
            float minNW = min(min(t.a, tl.a), l.a);
            float maxSE = max(max(r.a, br.a), b.a);
            if (minNW > maxSE) best = getLargest(cc, best, t, tl, l);
            float minSE = min(min(r.a, br.a), b.a);
            float maxNW = max(max(t.a, tl.a), l.a);
            if (minSE > maxNW) best = getLargest(cc, best, r, br, b);

            float minNE = min(min(t.a, tr.a), r.a);
            float maxSW = max(max(l.a, bl.a), b.a);
            if (minNE > maxSW) best = getLargest(cc, best, t, tr, r);
            float minSW = min(min(l.a, bl.a), b.a);
            float maxNE = max(max(t.a, tr.a), r.a);
            if (minSW > maxNE) best = getLargest(cc, best, l, bl, b);

            gl_FragColor = vec4(best.rgb, 1.0);
        }
    """

    // Pass 3: 16-Tap Catmull-Rom Bicubic Upscale (with Anti-Ringing) + Multi-Scale Detail Synthesis
    private const val FRAG_UPSCALE_RECONSTRUCT = """
        precision highp float;
        uniform sampler2D uTex;
        uniform vec2 uSrcSize;
        uniform vec2 uSrcTexel;
        uniform vec2 uDstTexel;
        uniform float uDetailAmount;
        uniform float uCoring;
        uniform float uCleanPaper;
        varying vec2 vTex;

        vec4 catmullWeights(float f) {
            float f2 = f * f;
            float f3 = f2 * f;
            return vec4(
                -0.5 * f + f2 - 0.5 * f3,
                 1.0 - 2.5 * f2 + 1.5 * f3,
                 0.5 * f + 2.0 * f2 - 1.5 * f3,
                -0.5 * f2 + 0.5 * f3
            );
        }

        vec3 sampleCatmullRom(vec2 uv) {
            vec2 pos = uv * uSrcSize - 0.5;
            vec2 base = floor(pos);
            vec2 f = pos - base;
            vec4 wx = catmullWeights(f.x);
            vec4 wy = catmullWeights(f.y);

            vec3 acc = vec3(0.0);
            vec3 minCenter = vec3(1.0);
            vec3 maxCenter = vec3(0.0);
            for (int j = -1; j <= 2; j++) {
                vec3 row = vec3(0.0);
                for (int i = -1; i <= 2; i++) {
                    vec2 coord = clamp((base + vec2(float(i), float(j)) + 0.5) * uSrcTexel, vec2(0.0), vec2(1.0));
                    vec3 s = texture2D(uTex, coord).rgb;
                    if (i >= 0 && i <= 1 && j >= 0 && j <= 1) {
                        minCenter = min(minCenter, s);
                        maxCenter = max(maxCenter, s);
                    }
                    float wxi = (i == -1) ? wx.x : ((i == 0) ? wx.y : ((i == 1) ? wx.z : wx.w));
                    row += s * wxi;
                }
                float wyj = (j == -1) ? wy.x : ((j == 0) ? wy.y : ((j == 1) ? wy.z : wy.w));
                acc += row * wyj;
            }
            return clamp(acc, minCenter, maxCenter);
        }

        float getLuma(vec3 c) {
            return dot(c, vec3(0.299, 0.587, 0.114));
        }

        void main() {
            vec3 center = sampleCatmullRom(vTex);
            vec3 n  = sampleCatmullRom(vTex + vec2(0.0, -uDstTexel.y));
            vec3 s  = sampleCatmullRom(vTex + vec2(0.0,  uDstTexel.y));
            vec3 w  = sampleCatmullRom(vTex + vec2(-uDstTexel.x, 0.0));
            vec3 e  = sampleCatmullRom(vTex + vec2( uDstTexel.x, 0.0));

            vec3 blur = (center * 4.0 + n + s + w + e) * 0.125;
            float lc = getLuma(center);
            float lb = getLuma(blur);
            float diff = lc - lb;
            float absDiff = abs(diff);
            vec3 res = center;
            if (absDiff > uCoring) {
                float wScale = (absDiff > 0.16) ? (uDetailAmount * 0.65) : uDetailAmount;
                float signedDelta = (diff - sign(diff) * uCoring) * wScale;
                res = clamp(center + clamp(signedDelta, -0.18, 0.18), 0.0, 1.0);
            }

            if (uCleanPaper > 0.5) {
                float maxC = max(res.r, max(res.g, res.b));
                float minC = min(res.r, min(res.g, res.b));
                if ((maxC - minC) <= 0.075) {
                    float lumNow = getLuma(res);
                    if (lumNow >= 0.945) {
                        res = clamp(res + (lumNow - 0.945) * 1.8, 0.0, 1.0);
                    } else if (lumNow <= 0.13) {
                        res = clamp(res - (0.13 - lumNow) * 0.35, 0.0, 1.0);
                    }
                }
            }
            gl_FragColor = vec4(res, 1.0);
        }
    """

    private val QUAD_COORDS = floatArrayOf(
        -1f, -1f, 0f, 0f,
         1f, -1f, 1f, 0f,
        -1f,  1f, 0f, 1f,
         1f,  1f, 1f, 1f
    )

    @Synchronized
    fun enhanceBitmapGpu(
        src: Bitmap,
        config: BiggerPicsConfig,
        maxDimension: Int,
        maxPixels: Long
    ): Bitmap? {
        val srcW = src.width
        val srcH = src.height
        if (srcW < 8 || srcH < 8) return null

        val (finalW, finalH) = BiggerPicsPixelCore.computeSafeOutputDimensions(
            srcWidth = srcW,
            srcHeight = srcH,
            requestedScale = config.scale.factor,
            maxDimension = maxDimension,
            maxPixels = maxPixels
        )

        var eglDisplay: EGLDisplay = EGL14.EGL_NO_DISPLAY
        var eglContext: EGLContext = EGL14.EGL_NO_CONTEXT
        var eglSurface: EGLSurface = EGL14.EGL_NO_SURFACE
        val createdTextures = mutableListOf<Int>()
        val createdFbos = mutableListOf<Int>()
        val createdPrograms = mutableListOf<Int>()

        try {
            eglDisplay = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
            if (eglDisplay == EGL14.EGL_NO_DISPLAY) return null
            val versions = IntArray(2)
            if (!EGL14.eglInitialize(eglDisplay, versions, 0, versions, 1)) return null

            val configAttribs = intArrayOf(
                EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
                EGL14.EGL_SURFACE_TYPE, EGL14.EGL_PBUFFER_BIT,
                EGL14.EGL_RED_SIZE, 8,
                EGL14.EGL_GREEN_SIZE, 8,
                EGL14.EGL_BLUE_SIZE, 8,
                EGL14.EGL_ALPHA_SIZE, 8,
                EGL14.EGL_NONE
            )
            val configs = arrayOfNulls<EGLConfig>(1)
            val numConfigs = IntArray(1)
            if (!EGL14.eglChooseConfig(eglDisplay, configAttribs, 0, configs, 0, 1, numConfigs, 0) || numConfigs[0] <= 0) {
                return null
            }
            val eglConfig = configs[0] ?: return null

            val contextAttribs = intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE)
            eglContext = EGL14.eglCreateContext(eglDisplay, eglConfig, EGL14.EGL_NO_CONTEXT, contextAttribs, 0)
            if (eglContext == EGL14.EGL_NO_CONTEXT) return null

            val pbufferAttribs = intArrayOf(
                EGL14.EGL_WIDTH, finalW,
                EGL14.EGL_HEIGHT, finalH,
                EGL14.EGL_NONE
            )
            eglSurface = EGL14.eglCreatePbufferSurface(eglDisplay, eglConfig, pbufferAttribs, 0)
            if (eglSurface == EGL14.EGL_NO_SURFACE) return null

            if (!EGL14.eglMakeCurrent(eglDisplay, eglSurface, eglSurface, eglContext)) return null

            val maxTexArr = IntArray(1)
            GLES20.glGetIntegerv(GLES20.GL_MAX_TEXTURE_SIZE, maxTexArr, 0)
            val maxTex = maxTexArr[0]
            if (maxTex in 1 until maxOf(finalW, finalH)) return null

            val quadBuf: FloatBuffer = ByteBuffer
                .allocateDirect(QUAD_COORDS.size * 4)
                .order(ByteOrder.nativeOrder())
                .asFloatBuffer()
                .apply {
                    put(QUAD_COORDS)
                    position(0)
                }

            val progDeblock = buildProgram(VERTEX_SHADER, FRAG_DEBLOCK_GRAD)?.also { createdPrograms.add(it) } ?: return null
            val progPush = buildProgram(VERTEX_SHADER, FRAG_GRADIENT_PUSH)?.also { createdPrograms.add(it) } ?: return null
            val progUpscale = buildProgram(VERTEX_SHADER, FRAG_UPSCALE_RECONSTRUCT)?.also { createdPrograms.add(it) } ?: return null

            val texSrc = createTextureFromBitmap(src).also { createdTextures.add(it) }
            val (texA, fboA) = createRenderTarget(srcW, srcH)
            createdTextures.add(texA); createdFbos.add(fboA)
            val (texB, fboB) = createRenderTarget(srcW, srcH)
            createdTextures.add(texB); createdFbos.add(fboB)

            // Pass 1: Deblock + Gradient Extraction -> FBO A
            val sigma = (when (config.preset) {
                EnhancementPreset.MANGA_LINEART -> 22f
                EnhancementPreset.WEBTOON_COLOR -> 26f
                EnhancementPreset.PHOTO_DETAIL -> 18f
            } * config.denoise.thresholdScale) / 255f

            GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, fboA)
            GLES20.glViewport(0, 0, srcW, srcH)
            GLES20.glUseProgram(progDeblock)
            bindQuad(progDeblock, quadBuf)
            bindTexture(progDeblock, "uTex", texSrc, 0)
            GLES20.glUniform2f(GLES20.glGetUniformLocation(progDeblock, "uTexel"), 1f / srcW, 1f / srcH)
            GLES20.glUniform1f(GLES20.glGetUniformLocation(progDeblock, "uDenoiseSigma"), sigma)
            GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)

            // Pass 2: Anime4K Gradient-Push Line Thinning -> FBO B
            val pushStrength = when (config.preset) {
                EnhancementPreset.MANGA_LINEART -> 0.58f
                EnhancementPreset.WEBTOON_COLOR -> 0.45f
                EnhancementPreset.PHOTO_DETAIL -> 0.25f
            }
            GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, fboB)
            GLES20.glViewport(0, 0, srcW, srcH)
            GLES20.glUseProgram(progPush)
            bindQuad(progPush, quadBuf)
            bindTexture(progPush, "uTex", texA, 0)
            GLES20.glUniform2f(GLES20.glGetUniformLocation(progPush, "uTexel"), 1f / srcW, 1f / srcH)
            GLES20.glUniform1f(GLES20.glGetUniformLocation(progPush, "uPushStrength"), pushStrength)
            GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)

            // Pass 3: Catmull-Rom 16-tap Bicubic Upscale + Detail Synthesis -> Default Pbuffer Surface (finalW x finalH)
            val detailAmt = when (config.preset) {
                EnhancementPreset.MANGA_LINEART -> 0.90f
                EnhancementPreset.WEBTOON_COLOR -> 0.68f
                EnhancementPreset.PHOTO_DETAIL -> 0.58f
            } * config.sharpenBoost.coerceIn(0.2f, 2.0f)
            val coring = when (config.preset) {
                EnhancementPreset.MANGA_LINEART -> 4f / 255f
                EnhancementPreset.WEBTOON_COLOR -> 5f / 255f
                EnhancementPreset.PHOTO_DETAIL -> 7f / 255f
            }

            GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0)
            GLES20.glViewport(0, 0, finalW, finalH)
            GLES20.glUseProgram(progUpscale)
            bindQuad(progUpscale, quadBuf)
            bindTexture(progUpscale, "uTex", texB, 0)
            GLES20.glUniform2f(GLES20.glGetUniformLocation(progUpscale, "uSrcSize"), srcW.toFloat(), srcH.toFloat())
            GLES20.glUniform2f(GLES20.glGetUniformLocation(progUpscale, "uSrcTexel"), 1f / srcW, 1f / srcH)
            GLES20.glUniform2f(GLES20.glGetUniformLocation(progUpscale, "uDstTexel"), 1f / finalW, 1f / finalH)
            GLES20.glUniform1f(GLES20.glGetUniformLocation(progUpscale, "uDetailAmount"), detailAmt)
            GLES20.glUniform1f(GLES20.glGetUniformLocation(progUpscale, "uCoring"), coring)
            GLES20.glUniform1f(
                GLES20.glGetUniformLocation(progUpscale, "uCleanPaper"),
                if (config.preset == EnhancementPreset.MANGA_LINEART) 1f else 0f
            )
            GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
            GLES20.glFinish()

            val pixelBuf = ByteBuffer.allocateDirect(finalW * finalH * 4).order(ByteOrder.nativeOrder())
            GLES20.glReadPixels(0, 0, finalW, finalH, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, pixelBuf)
            if (GLES20.glGetError() != GLES20.GL_NO_ERROR) return null

            pixelBuf.rewind()
            val outBmp = Bitmap.createBitmap(finalW, finalH, Bitmap.Config.ARGB_8888)
            outBmp.copyPixelsFromBuffer(pixelBuf)
            return outBmp
        } catch (_: Throwable) {
            return null
        } finally {
            runCatching {
                if (eglDisplay != EGL14.EGL_NO_DISPLAY && eglContext != EGL14.EGL_NO_CONTEXT) {
                    if (createdFbos.isNotEmpty()) {
                        val arr = createdFbos.toIntArray()
                        GLES20.glDeleteFramebuffers(arr.size, arr, 0)
                    }
                    if (createdTextures.isNotEmpty()) {
                        val arr = createdTextures.toIntArray()
                        GLES20.glDeleteTextures(arr.size, arr, 0)
                    }
                    createdPrograms.forEach { GLES20.glDeleteProgram(it) }
                    EGL14.eglMakeCurrent(eglDisplay, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
                }
                if (eglSurface != EGL14.EGL_NO_SURFACE) EGL14.eglDestroySurface(eglDisplay, eglSurface)
                if (eglContext != EGL14.EGL_NO_CONTEXT) EGL14.eglDestroyContext(eglDisplay, eglContext)
                if (eglDisplay != EGL14.EGL_NO_DISPLAY) EGL14.eglTerminate(eglDisplay)
            }
        }
    }

    private fun buildProgram(vertSrc: String, fragSrc: String): Int? {
        val vs = compileShader(GLES20.GL_VERTEX_SHADER, vertSrc) ?: return null
        val fs = compileShader(GLES20.GL_FRAGMENT_SHADER, fragSrc) ?: run {
            GLES20.glDeleteShader(vs)
            return null
        }
        val prog = GLES20.glCreateProgram()
        GLES20.glAttachShader(prog, vs)
        GLES20.glAttachShader(prog, fs)
        GLES20.glLinkProgram(prog)
        GLES20.glDeleteShader(vs)
        GLES20.glDeleteShader(fs)
        val linkStatus = IntArray(1)
        GLES20.glGetProgramiv(prog, GLES20.GL_LINK_STATUS, linkStatus, 0)
        if (linkStatus[0] == 0) {
            GLES20.glDeleteProgram(prog)
            return null
        }
        return prog
    }

    private fun compileShader(type: Int, src: String): Int? {
        val shader = GLES20.glCreateShader(type)
        GLES20.glShaderSource(shader, src)
        GLES20.glCompileShader(shader)
        val status = IntArray(1)
        GLES20.glGetShaderiv(shader, GLES20.GL_COMPILE_STATUS, status, 0)
        if (status[0] == 0) {
            GLES20.glDeleteShader(shader)
            return null
        }
        return shader
    }

    private fun createTextureFromBitmap(bmp: Bitmap): Int {
        val ids = IntArray(1)
        GLES20.glGenTextures(1, ids, 0)
        val texId = ids[0]
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texId)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
        GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, bmp, 0)
        return texId
    }

    private fun createRenderTarget(w: Int, h: Int): Pair<Int, Int> {
        val texIds = IntArray(1)
        GLES20.glGenTextures(1, texIds, 0)
        val tex = texIds[0]
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, tex)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexImage2D(GLES20.GL_TEXTURE_2D, 0, GLES20.GL_RGBA, w, h, 0, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, null)

        val fboIds = IntArray(1)
        GLES20.glGenFramebuffers(1, fboIds, 0)
        val fbo = fboIds[0]
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, fbo)
        GLES20.glFramebufferTexture2D(GLES20.GL_FRAMEBUFFER, GLES20.GL_COLOR_ATTACHMENT0, GLES20.GL_TEXTURE_2D, tex, 0)
        return tex to fbo
    }

    private fun bindQuad(prog: Int, buf: FloatBuffer) {
        val posLoc = GLES20.glGetAttribLocation(prog, "aPos")
        val texLoc = GLES20.glGetAttribLocation(prog, "aTex")
        buf.position(0)
        GLES20.glEnableVertexAttribArray(posLoc)
        GLES20.glVertexAttribPointer(posLoc, 2, GLES20.GL_FLOAT, false, 16, buf)
        buf.position(2)
        GLES20.glEnableVertexAttribArray(texLoc)
        GLES20.glVertexAttribPointer(texLoc, 2, GLES20.GL_FLOAT, false, 16, buf)
    }

    private fun bindTexture(prog: Int, uniformName: String, texId: Int, unit: Int) {
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0 + unit)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texId)
        GLES20.glUniform1i(GLES20.glGetUniformLocation(prog, uniformName), unit)
    }
}
