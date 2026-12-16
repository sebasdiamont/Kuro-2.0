package com.example.data.gen

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * Pure Kotlin diffusion noise generator and schedulers matching Hugging Face Diffusers math.
 */
object DiffusionSchedulers {

    const val LATENT_CHANNELS = 4
    const val LATENT_SCALE_FACTOR = 0.18215f

    data class ScheduleState(
        val schedulerType: GenSchedulerType,
        val timesteps: IntArray,
        val sigmas: FloatArray,
        val alphasCumprod: DoubleArray,
        val initialNoiseSigma: Float
    )

    fun gaussianNoise(size: Int, seed: Long): FloatArray {
        val rng = Random(seed)
        val out = FloatArray(size)
        var i = 0
        while (i < size) {
            val u1 = rng.nextDouble().coerceIn(1e-7, 1.0 - 1e-7)
            val u2 = rng.nextDouble()
            val mag = sqrt(-2.0 * ln(u1))
            val z0 = (mag * cos(2.0 * PI * u2)).toFloat()
            val z1 = (mag * sin(2.0 * PI * u2)).toFloat()
            out[i] = z0
            if (i + 1 < size) {
                out[i + 1] = z1
            }
            i += 2
        }
        return out
    }

    fun computeAlphasCumprod(
        numTrainTimesteps: Int = 1000,
        betaStart: Double = 0.00085,
        betaEnd: Double = 0.012
    ): DoubleArray {
        val sqrtStart = sqrt(betaStart)
        val sqrtEnd = sqrt(betaEnd)
        val alphasCumprod = DoubleArray(numTrainTimesteps)
        var prod = 1.0
        for (i in 0 until numTrainTimesteps) {
            val frac = i.toDouble() / (numTrainTimesteps - 1).coerceAtLeast(1)
            val beta = (sqrtStart + (sqrtEnd - sqrtStart) * frac).pow(2.0)
            val alpha = 1.0 - beta
            prod *= alpha
            alphasCumprod[i] = prod
        }
        return alphasCumprod
    }

    fun createSchedule(
        schedulerType: GenSchedulerType,
        numInferenceSteps: Int,
        strength: Float = 1.0f,
        isImg2Img: Boolean = false
    ): ScheduleState {
        val steps = numInferenceSteps.coerceIn(1, 60)
        val numTrain = 1000
        val alphasCumprod = computeAlphasCumprod(numTrain)

        val fullTimesteps: IntArray = when (schedulerType) {
            GenSchedulerType.LCM -> {
                val originalSteps = 50
                val c = numTrain / originalSteps // 20
                val origin = IntArray(originalSteps) { idx ->
                    ((idx + 1) * c - 1).coerceIn(0, numTrain - 1)
                }
                val skippingStep = (originalSteps.toFloat() / steps).coerceAtLeast(1f)
                IntArray(steps) { idx ->
                    val revIdx = (originalSteps - 1 - (idx * skippingStep).toInt()).coerceIn(0, originalSteps - 1)
                    origin[revIdx]
                }
            }
            GenSchedulerType.EULER,
            GenSchedulerType.EULER_ANCESTRAL -> {
                IntArray(steps) { idx ->
                    if (steps == 1) numTrain - 1
                    else ((numTrain - 1).toDouble() * (steps - 1 - idx) / (steps - 1)).roundToInt().coerceIn(0, numTrain - 1)
                }
            }
            GenSchedulerType.DDIM -> {
                val ratio = (numTrain / steps).coerceAtLeast(1)
                IntArray(steps) { idx ->
                    ((steps - 1 - idx) * ratio + 1).coerceIn(0, numTrain - 1)
                }
            }
        }

        val activeTimesteps = if (isImg2Img && strength < 0.999f) {
            val clampedStrength = strength.coerceIn(0.05f, 1.0f)
            val initTimestep = (steps * clampedStrength).roundToInt().coerceIn(1, steps)
            val tStart = (steps - initTimestep).coerceIn(0, steps - 1)
            fullTimesteps.copyOfRange(tStart, steps)
        } else {
            fullTimesteps
        }

        val sigmas = FloatArray(activeTimesteps.size + 1)
        for (i in activeTimesteps.indices) {
            val acp = alphasCumprod[activeTimesteps[i]]
            sigmas[i] = sqrt(((1.0 - acp) / acp).coerceAtLeast(0.0)).toFloat()
        }
        sigmas[activeTimesteps.size] = 0f

        val initSigma = when (schedulerType) {
            GenSchedulerType.EULER,
            GenSchedulerType.EULER_ANCESTRAL -> {
                if (isImg2Img) sigmas.firstOrNull() ?: 1f
                else {
                    val maxSig = sigmas.firstOrNull() ?: 14.6f
                    sqrt(maxSig * maxSig + 1f)
                }
            }
            GenSchedulerType.LCM,
            GenSchedulerType.DDIM -> 1.0f
        }

        return ScheduleState(
            schedulerType = schedulerType,
            timesteps = activeTimesteps,
            sigmas = sigmas,
            alphasCumprod = alphasCumprod,
            initialNoiseSigma = initSigma
        )
    }

    fun addNoiseForImg2Img(
        initLatents: FloatArray,
        noise: FloatArray,
        schedule: ScheduleState
    ): FloatArray {
        val t0 = schedule.timesteps.firstOrNull() ?: 0
        val out = FloatArray(initLatents.size)
        when (schedule.schedulerType) {
            GenSchedulerType.EULER,
            GenSchedulerType.EULER_ANCESTRAL -> {
                val sigma = schedule.sigmas.firstOrNull() ?: 1f
                for (i in out.indices) {
                    out[i] = initLatents[i] + noise[i] * sigma
                }
            }
            GenSchedulerType.LCM,
            GenSchedulerType.DDIM -> {
                val acp = schedule.alphasCumprod[t0]
                val sqrtAlpha = sqrt(acp).toFloat()
                val sqrtOneMinusAlpha = sqrt((1.0 - acp).coerceAtLeast(0.0)).toFloat()
                for (i in out.indices) {
                    out[i] = sqrtAlpha * initLatents[i] + sqrtOneMinusAlpha * noise[i]
                }
            }
        }
        return out
    }

    fun scaleModelInput(sample: FloatArray, stepIndex: Int, schedule: ScheduleState): FloatArray {
        return when (schedule.schedulerType) {
            GenSchedulerType.EULER,
            GenSchedulerType.EULER_ANCESTRAL -> {
                val sigma = schedule.sigmas[stepIndex]
                val denom = sqrt(sigma * sigma + 1f)
                FloatArray(sample.size) { i -> sample[i] / denom }
            }
            GenSchedulerType.LCM,
            GenSchedulerType.DDIM -> sample.copyOf()
        }
    }

    fun step(
        modelOutput: FloatArray,
        stepIndex: Int,
        sample: FloatArray,
        schedule: ScheduleState,
        stepRng: Random
    ): FloatArray {
        val out = FloatArray(sample.size)
        when (schedule.schedulerType) {
            GenSchedulerType.EULER -> {
                val sigma = schedule.sigmas[stepIndex]
                val sigmaNext = schedule.sigmas[stepIndex + 1]
                val dt = sigmaNext - sigma
                for (i in out.indices) {
                    val predOriginal = sample[i] - sigma * modelOutput[i]
                    val derivative = if (sigma > 1e-6f) (sample[i] - predOriginal) / sigma else modelOutput[i]
                    out[i] = sample[i] + derivative * dt
                }
            }

            GenSchedulerType.EULER_ANCESTRAL -> {
                val sigmaFrom = schedule.sigmas[stepIndex]
                val sigmaTo = schedule.sigmas[stepIndex + 1]
                val sigmaUp = if (sigmaFrom > 1e-6f && sigmaTo > 0f) {
                    sqrt((sigmaTo * sigmaTo * (sigmaFrom * sigmaFrom - sigmaTo * sigmaTo)) / (sigmaFrom * sigmaFrom).coerceAtLeast(1e-8f))
                        .coerceAtLeast(0f)
                } else 0f
                val sigmaDown = sqrt((sigmaTo * sigmaTo - sigmaUp * sigmaUp).coerceAtLeast(0f))
                val dt = sigmaDown - sigmaFrom
                val noise = if (sigmaTo > 0f && sigmaUp > 0f) gaussianNoise(sample.size, stepRng.nextLong()) else null
                for (i in out.indices) {
                    val predOriginal = sample[i] - sigmaFrom * modelOutput[i]
                    val derivative = if (sigmaFrom > 1e-6f) (sample[i] - predOriginal) / sigmaFrom else modelOutput[i]
                    val prev = sample[i] + derivative * dt
                    out[i] = if (noise != null) prev + noise[i] * sigmaUp else prev
                }
            }

            GenSchedulerType.DDIM -> {
                val t = schedule.timesteps[stepIndex]
                val prevT = if (stepIndex + 1 < schedule.timesteps.size) schedule.timesteps[stepIndex + 1] else -1
                val alphaProdT = schedule.alphasCumprod[t]
                val alphaProdTPrev = if (prevT >= 0) schedule.alphasCumprod[prevT] else 1.0
                val sqrtAlphaT = sqrt(alphaProdT).toFloat()
                val sqrtBetaT = sqrt((1.0 - alphaProdT).coerceAtLeast(0.0)).toFloat()
                val sqrtAlphaPrev = sqrt(alphaProdTPrev).toFloat()
                val sqrtBetaPrev = sqrt((1.0 - alphaProdTPrev).coerceAtLeast(0.0)).toFloat()

                for (i in out.indices) {
                    val predX0 = (sample[i] - sqrtBetaT * modelOutput[i]) / sqrtAlphaT
                    out[i] = sqrtAlphaPrev * predX0 + sqrtBetaPrev * modelOutput[i]
                }
            }

            GenSchedulerType.LCM -> {
                val t = schedule.timesteps[stepIndex]
                val prevT = if (stepIndex + 1 < schedule.timesteps.size) schedule.timesteps[stepIndex + 1] else -1
                val alphaProdT = schedule.alphasCumprod[t]
                val alphaProdTPrev = if (prevT >= 0) schedule.alphasCumprod[prevT] else 1.0
                val sqrtAlphaT = sqrt(alphaProdT).toFloat()
                val sqrtBetaT = sqrt((1.0 - alphaProdT).coerceAtLeast(0.0)).toFloat()

                val scaledTime = t * 10.0 // timestep_scaling = 10.0
                val sigmaData = 0.5
                val cSkip = (sigmaData * sigmaData) / (scaledTime * scaledTime + sigmaData * sigmaData)
                val cOut = scaledTime / sqrt(scaledTime * scaledTime + sigmaData * sigmaData)

                val isFinal = stepIndex == schedule.timesteps.lastIndex
                val sqrtAlphaPrev = sqrt(alphaProdTPrev).toFloat()
                val sqrtBetaPrev = sqrt((1.0 - alphaProdTPrev).coerceAtLeast(0.0)).toFloat()
                val noise = if (!isFinal) gaussianNoise(sample.size, stepRng.nextLong()) else null

                for (i in out.indices) {
                    val predX0 = (sample[i] - sqrtBetaT * modelOutput[i]) / sqrtAlphaT
                    val denoised = (cSkip * sample[i] + cOut * predX0).toFloat()
                    out[i] = if (noise != null) {
                        sqrtAlphaPrev * denoised + sqrtBetaPrev * noise[i]
                    } else {
                        denoised
                    }
                }
            }
        }
        return out
    }

    /**
     * Sinusoidal guidance scale embedding [256] matching Diffusers `get_guidance_scale_embedding`.
     */
    fun buildGuidanceScaleEmbedding(guidanceScale: Float, embeddingDim: Int = 256): FloatArray {
        val w = (guidanceScale - 1f) * 1000f
        val halfDim = embeddingDim / 2
        val embScale = ln(10000.0) / (halfDim - 1).coerceAtLeast(1)
        val out = FloatArray(embeddingDim)
        for (i in 0 until halfDim) {
            val freq = kotlin.math.exp(-i * embScale)
            val angle = w * freq
            out[i] = sin(angle).toFloat()
            out[i + halfDim] = cos(angle).toFloat()
        }
        return out
    }
}
