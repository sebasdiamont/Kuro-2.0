package com.example.data.gen

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

class CustomModelSafetensorsInspectorTest {

    @Test
    fun urlParsers_extractHuggingFaceAndCivitaiIdentifiers() {
        assertEquals(
            "RanaLLC/DreamShaper8",
            CustomGenModelInspector.parseHuggingFaceRepoId("https://huggingface.co/RanaLLC/DreamShaper8/tree/main")
        )
        assertEquals(
            "akameswa/lcm-tiny-sd-onnx-fp16",
            CustomGenModelInspector.parseHuggingFaceRepoId("akameswa/lcm-tiny-sd-onnx-fp16")
        )
        assertNull(CustomGenModelInspector.parseHuggingFaceRepoId("https://huggingface.co/datasets/foo/bar"))
        assertNull(CustomGenModelInspector.parseHuggingFaceRepoId("https://example.com/model.onnx"))

        assertEquals(
            "4384",
            CustomGenModelInspector.parseCivitaiModelId("https://civitai.com/models/4384/dreamshaper")
        )
        assertEquals(
            "123456",
            CustomGenModelInspector.parseCivitaiModelId("https://civitai.com/api/v1/models/123456")
        )
        assertNull(CustomGenModelInspector.parseCivitaiModelId("https://civitai.com/images/999"))
    }

    @Test
    fun parseSafetensorsHeader_detectsSd15SdxlFluxLoraAndRejectsInvalidStreams() {
        val sd15Header = """{"model.diffusion_model.input_blocks.0.0.weight":{"dtype":"F16","shape":[320,4,3,3],"data_offsets":[0,100]}}"""
        val sd15 = CustomGenModelInspector.parseSafetensorsHeaderJson(sd15Header)
        assertEquals(GenArchitecture.SD_1_5, sd15.architecture)
        assertEquals(GenPrecision.FP16, sd15.precision)
        assertEquals(1, sd15.tensorCount)
        assertFalse(sd15.isLora)

        val sdxlHeader = """{"conditioner.embedders.1.model.transformer.resblocks.0.attn.in_proj_weight":{"dtype":"F16","shape":[1],"data_offsets":[0,2]}}"""
        val sdxl = CustomGenModelInspector.parseSafetensorsHeaderJson(sdxlHeader)
        assertEquals(GenArchitecture.SDXL, sdxl.architecture)
        assertEquals(GenPrecision.FP16, sdxl.precision)

        val fluxHeader = """{"double_blocks.0.img_attn.qkv.weight":{"dtype":"BF16","shape":[1],"data_offsets":[0,2]},"img_in.weight":{"dtype":"BF16","shape":[1],"data_offsets":[2,4]}}"""
        val flux = CustomGenModelInspector.parseSafetensorsHeaderJson(fluxHeader)
        assertEquals(GenArchitecture.FLUX, flux.architecture)
        assertEquals(GenPrecision.FP16, flux.precision)
        assertEquals(2, flux.tensorCount)

        val loraHeader = """{"__metadata__":{"ss_base_model":"v1-5"},"lora_unet_down_blocks_0_attentions_0.lora_up.weight":{"dtype":"F32","shape":[4,320],"data_offsets":[0,16]}}"""
        val lora = CustomGenModelInspector.parseSafetensorsHeaderJson(loraHeader)
        assertTrue(lora.isLora)
        assertEquals(GenPrecision.FP32, lora.precision)
        assertEquals(1, lora.tensorCount)

        // Binary Safetensors stream test: 8-byte little-endian header length + UTF-8 JSON
        val headerBytes = sdxlHeader.toByteArray(Charsets.UTF_8)
        val streamBytes = ByteBuffer.allocate(8 + headerBytes.size)
            .order(ByteOrder.LITTLE_ENDIAN)
            .putLong(headerBytes.size.toLong())
            .put(headerBytes)
            .array()
        val parsedStream = CustomGenModelInspector.inspectSafetensorsStream(ByteArrayInputStream(streamBytes))
        assertNotNull(parsedStream)
        assertEquals(GenArchitecture.SDXL, parsedStream!!.architecture)

        // Malformed / oversized length must safely return null
        val corruptLen = ByteBuffer.allocate(8)
            .order(ByteOrder.LITTLE_ENDIAN)
            .putLong(500_000_000L)
            .array()
        assertNull(CustomGenModelInspector.inspectSafetensorsStream(ByteArrayInputStream(corruptLen)))
    }
}
