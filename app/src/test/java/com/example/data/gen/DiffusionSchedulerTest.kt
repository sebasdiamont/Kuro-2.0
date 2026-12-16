package com.example.data.gen

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class DiffusionSchedulerTest {

    @Test
    fun gaussianNoise_isDeterministicForSeedAndVariesAcrossSeeds() {
        val a1 = DiffusionSchedulers.gaussianNoise(1024, seed = 42L)
        val a2 = DiffusionSchedulers.gaussianNoise(1024, seed = 42L)
        val b = DiffusionSchedulers.gaussianNoise(1024, seed = 43L)

        assertArrayEquals(a1, a2, 0.0f)
        assertTrue(a1.all { it.isFinite() })
        var diffs = 0
        for (i in a1.indices) {
            if (a1[i] != b[i]) diffs++
        }
        assertTrue("Different seeds must produce different noise", diffs > 1000)
    }

    @Test
    fun allSchedulers_produceValidSchedulesAndFiniteSteps() {
        val latentSize = 4 * 16 * 16
        val schedulers = listOf(
            GenSchedulerType.LCM to 6,
            GenSchedulerType.EULER to 12,
            GenSchedulerType.EULER_ANCESTRAL to 12,
            GenSchedulerType.DDIM to 12
        )

        for ((type, steps) in schedulers) {
            val schedule = DiffusionSchedulers.createSchedule(
                schedulerType = type,
                numInferenceSteps = steps,
                strength = 1.0f,
                isImg2Img = false
            )
            assertEquals(steps, schedule.timesteps.size)
            assertEquals(steps + 1, schedule.sigmas.size)
            assertEquals(0f, schedule.sigmas.last(), 0.0001f)
            for (i in 0 until schedule.timesteps.size - 1) {
                assertTrue(
                    "${type.name} timesteps should descend",
                    schedule.timesteps[i] >= schedule.timesteps[i + 1]
                )
            }

            var latents = DiffusionSchedulers.gaussianNoise(latentSize, 1234L)
            for (i in latents.indices) {
                latents[i] *= schedule.initialNoiseSigma
            }
            val zeroPred = FloatArray(latentSize) { 0.01f }
            val rng = Random(99L)
            for (stepIdx in schedule.timesteps.indices) {
                val scaled = DiffusionSchedulers.scaleModelInput(latents, stepIdx, schedule)
                assertEquals(latentSize, scaled.size)
                assertTrue(scaled.all { it.isFinite() })
                latents = DiffusionSchedulers.step(zeroPred, stepIdx, latents, schedule, rng)
                assertTrue("${type.name} produced non-finite values at step $stepIdx", latents.all { it.isFinite() })
            }
        }
    }

    @Test
    fun img2ImgSchedule_slicesStepsByStrengthAndAddsFiniteNoise() {
        val schedule = DiffusionSchedulers.createSchedule(
            schedulerType = GenSchedulerType.EULER,
            numInferenceSteps = 20,
            strength = 0.5f,
            isImg2Img = true
        )
        assertEquals(10, schedule.timesteps.size)
        val initLatents = FloatArray(256) { 0.25f }
        val noise = DiffusionSchedulers.gaussianNoise(256, 7L)
        val noisy = DiffusionSchedulers.addNoiseForImg2Img(initLatents, noise, schedule)
        assertEquals(256, noisy.size)
        assertTrue(noisy.all { it.isFinite() })
    }

    @Test
    fun guidanceScaleEmbedding_producesExpectedDimAndFiniteSinusoidalValues() {
        val emb = DiffusionSchedulers.buildGuidanceScaleEmbedding(guidanceScale = 7.5f, embeddingDim = 256)
        assertEquals(256, emb.size)
        assertTrue(emb.all { it.isFinite() && it in -1.0001f..1.0001f })
    }
}
