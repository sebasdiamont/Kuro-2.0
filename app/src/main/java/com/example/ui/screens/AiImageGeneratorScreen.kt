package com.example.ui.screens

import android.content.Context
import android.graphics.BitmapFactory
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.ai.*
import com.example.ui.theme.LocalKuroStrings
import com.example.ui.theme.localizedBadge
import com.example.ui.theme.localizedDescription
import com.example.ui.theme.localizedLabel
import com.example.ui.theme.t
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.random.Random

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AiImageGeneratorScreen(context: Context) {
    val s = LocalKuroStrings.current
    val scope = rememberCoroutineScope()
    var models by remember { mutableStateOf(AiImageGeneratorCatalog.MODELS) }
    var selectedModel by remember { mutableStateOf(models.first()) }
    var prompt by remember { mutableStateOf("masterpiece, best quality, beautiful anime cyberpunk girl with glowing neon katana, detailed cityscape background") }
    var negativePrompt by remember { mutableStateOf("lowres, bad anatomy, bad hands, text, error, missing fingers, extra digit, fewer digits, cropped, worst quality, low quality") }
    var selectedStyle by remember { mutableStateOf("Anime & Manga") }
    var width by remember { mutableStateOf(512) }
    var height by remember { mutableStateOf(768) }
    var steps by remember { mutableStateOf(selectedModel.defaultSteps) }
    var seed by remember { mutableStateOf(Random.nextLong(1000000L, 9999999L)) }

    var isGenerating by remember { mutableStateOf(false) }
    var progressVal by remember { mutableStateOf(0f) }
    var progressStatus by remember { mutableStateOf("") }
    var activeJob by remember { mutableStateOf<Job?>(null) }

    var historyItems by remember { mutableStateOf<List<GeneratedImageItem>>(emptyList()) }
    var activeDetailItem by remember { mutableStateOf<GeneratedImageItem?>(null) }
    var showImportModal by remember { mutableStateOf(false) }
    var customUrlInput by remember { mutableStateOf("") }

    val hardware = remember { AiDeviceProfiler.inspectDeviceHardware(context) }
    val assessment = remember { AiDeviceProfiler.evaluateModelCompatibility(
        LocalAiModelSpec(
            id = selectedModel.id,
            displayName = selectedModel.displayName,
            family = selectedModel.family,
            author = selectedModel.author,
            shortBadge = selectedModel.shortBadge,
            architecture = "Stable Diffusion UNet",
            formatLabel = "Safetensors / ONNX",
            recommendedFor = selectedModel.specialty,
            specialties = setOf(AiModelSpecialty.ANIME, AiModelSpecialty.PHOTO),
            downloadUrl = selectedModel.downloadUrl,
            repoUrl = selectedModel.repoUrl,
            updatedDate = "2026-04-23",
            fileName = selectedModel.fileName,
            expectedBytes = selectedModel.expectedBytes,
            sha256 = "dummy",
            opsetVersion = 17,
            nativeScaleFactor = 1,
            minRecommendedRamMb = selectedModel.minRamMb,
            estimatedRamMb = selectedModel.minRamMb,
            qualityScore = 5,
            speedTier = AiSpeedTier.EQUILIBRADO,
            licenseName = selectedModel.licenseName,
            licenseRestrictionsEs = "Uso libre local.",
            safetyFilterNoteEs = "Sin filtros externos.",
            description = selectedModel.description
        ),
        hardware,
        4096
    ) }

    val styles = remember(s.isEnglish) {
        if (s.isEnglish) {
            listOf("Anime & Manga", "Realistic Photo", "Concept Art", "Dark Fantasy", "Sci-Fi Cinema", "Oil Painting")
        } else {
            listOf("Anime & Manga", "Fotografía Realista", "Arte Conceptual", "Fantasía Oscura", "Cine de Ciencia Ficción", "Pintura al Óleo")
        }
    }

    fun startGeneration() {
        if (prompt.isBlank()) {
            Toast.makeText(context, s.t("Introduce un prompt descriptivo", "Enter a descriptive prompt"), Toast.LENGTH_SHORT).show()
            return
        }
        isGenerating = true
        progressVal = 0f
        progressStatus = s.t("Iniciando pipeline local...", "Starting local pipeline...")

        activeJob = scope.launch {
            val result = AiImageGeneratorEngine.generateImage(
                context = context,
                model = selectedModel,
                prompt = prompt,
                negativePrompt = negativePrompt,
                style = selectedStyle,
                width = width,
                height = height,
                steps = steps,
                seed = seed
            ) { prog, stat ->
                progressVal = prog
                progressStatus = stat
                isGenerating
            }

            isGenerating = false
            result.onSuccess { item ->
                historyItems = listOf(item) + historyItems
                activeDetailItem = item
                Toast.makeText(context, s.t("¡Imagen generada con éxito!", "Image generated successfully!"), Toast.LENGTH_SHORT).show()
            }.onFailure { err ->
                if (err.message?.contains("cancelada", ignoreCase = true) == true || err.message?.contains("cancelled", ignoreCase = true) == true) {
                    Toast.makeText(context, s.t("Generación cancelada", "Generation cancelled"), Toast.LENGTH_SHORT).show()
                } else {
                    Toast.makeText(context, "Error: ${err.localizedMessage}", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(s.t("Generador IA Local", "Local AI Generator"), color = Color.White, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                        Text(s.t("Inferencia 100% offline en dispositivo", "100% offline on-device inference"), color = Color.LightGray, fontSize = 11.sp)
                    }
                },
                actions = {
                    Button(
                        onClick = { showImportModal = true },
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF7C3AED)),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.padding(end = 12.dp)
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(s.t("Importar Modelo", "Import Model"), color = Color.White, fontSize = 12.sp)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color(0xFF120C1F))
            )
        },
        containerColor = Color(0xFF0B0714)
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item {
                Spacer(Modifier.height(8.dp))
                // Model Selector Card
                Card(
                    colors = CardDefaults.cardColors(containerColor = Color(0xFF161026)),
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, Color(0xFF2E2248)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text(s.t("Modelo Seleccionado", "Selected Model"), color = Color(0xFFC084FC), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            Surface(
                                color = when (assessment.grade) {
                                    AiDeviceCompatibilityGrade.EXCELENTE -> Color(0xFF059669)
                                    AiDeviceCompatibilityGrade.BUENA -> Color(0xFF2563EB)
                                    else -> Color(0xFFD97706)
                                },
                                shape = RoundedCornerShape(6.dp)
                            ) {
                                Text(
                                    text = "${s.t("Rendimiento", "Performance")}: ${assessment.grade.localizedLabel(s)}",
                                    color = Color.White,
                                    fontSize = 10.sp,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                )
                            }
                        }

                        Text(selectedModel.displayName, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                        Text(selectedModel.localizedDescription(s), color = Color.Gray, fontSize = 12.sp)

                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(models) { m ->
                                val isSelected = m.id == selectedModel.id
                                Surface(
                                    onClick = {
                                        selectedModel = m
                                        steps = m.defaultSteps
                                        width = m.defaultWidth
                                        height = m.defaultHeight
                                    },
                                    color = if (isSelected) Color(0xFF7C3AED) else Color(0xFF1E1533),
                                    shape = RoundedCornerShape(10.dp),
                                    border = BorderStroke(1.dp, if (isSelected) Color(0xFFA78BFA) else Color(0xFF3B2A59))
                                ) {
                                    Column(modifier = Modifier.padding(12.dp)) {
                                        Text(m.displayName, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                        Text(m.localizedBadge(s), color = Color.LightGray, fontSize = 11.sp)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            item {
                // Prompt & Negative Prompt
                Card(
                    colors = CardDefaults.cardColors(containerColor = Color(0xFF161026)),
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, Color(0xFF2E2248)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(s.t("Prompt Principal", "Main Prompt"), color = Color(0xFFC084FC), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        OutlinedTextField(
                            value = prompt,
                            onValueChange = { prompt = it },
                            modifier = Modifier.fillMaxWidth(),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = Color(0xFF7C3AED),
                                unfocusedBorderColor = Color(0xFF3B2A59),
                                focusedTextColor = Color.White,
                                unfocusedTextColor = Color.White
                            ),
                            shape = RoundedCornerShape(12.dp)
                        )

                        Text(s.t("Prompt Negativo", "Negative Prompt"), color = Color(0xFFC084FC), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        OutlinedTextField(
                            value = negativePrompt,
                            onValueChange = { negativePrompt = it },
                            modifier = Modifier.fillMaxWidth(),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = Color(0xFF7C3AED),
                                unfocusedBorderColor = Color(0xFF3B2A59),
                                focusedTextColor = Color.White,
                                unfocusedTextColor = Color.White
                            ),
                            shape = RoundedCornerShape(12.dp)
                        )
                    }
                }
            }

            item {
                // Styles & Parameters
                Card(
                    colors = CardDefaults.cardColors(containerColor = Color(0xFF161026)),
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, Color(0xFF2E2248)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(s.t("Estilo Artístico", "Artistic Style"), color = Color(0xFFC084FC), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(styles) { style ->
                                val isSelected = style == selectedStyle
                                FilterChip(
                                    selected = isSelected,
                                    onClick = { selectedStyle = style },
                                    label = { Text(style, fontSize = 12.sp) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = Color(0xFF7C3AED),
                                        selectedLabelColor = Color.White,
                                        containerColor = Color(0xFF1E1533),
                                        labelColor = Color.LightGray
                                    )
                                )
                            }
                        }

                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Column(Modifier.weight(1f)) {
                                Text(s.t("Resolución", "Resolution"), color = Color(0xFFC084FC), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 6.dp)) {
                                    listOf(512 to 512, 512 to 768, 768 to 768, 1024 to 1024).forEach { (w, h) ->
                                        val isSel = width == w && height == h
                                        Button(
                                            onClick = { width = w; height = h },
                                            colors = ButtonDefaults.buttonColors(containerColor = if (isSel) Color(0xFF7C3AED) else Color(0xFF1E1533)),
                                            shape = RoundedCornerShape(8.dp),
                                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                                        ) {
                                            Text("${w}×${h}", fontSize = 11.sp, color = Color.White)
                                        }
                                    }
                                }
                            }
                        }

                        Column {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(s.t("Pasos de inferencia: $steps", "Inference steps: $steps"), color = Color(0xFFC084FC), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                Text(s.t("Semilla: $seed", "Seed: $seed"), color = Color.Gray, fontSize = 12.sp)
                            }
                            Slider(
                                value = steps.toFloat(),
                                onValueChange = { steps = it.toInt() },
                                valueRange = 4f..50f,
                                steps = 46,
                                colors = SliderDefaults.colors(thumbColor = Color(0xFFA78BFA), activeTrackColor = Color(0xFF7C3AED))
                            )
                        }
                    }
                }
            }

            item {
                // Generate Button / Progress
                if (isGenerating) {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = Color(0xFF161026)),
                        shape = RoundedCornerShape(16.dp),
                        border = BorderStroke(1.dp, Color(0xFF7C3AED)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            LinearProgressIndicator(
                                progress = { progressVal },
                                modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)),
                                color = Color(0xFFA78BFA),
                                trackColor = Color(0xFF2E2248)
                            )
                            Text(progressStatus, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                            Button(
                                onClick = { activeJob?.cancel(); isGenerating = false },
                                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFDC2626)),
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Text(s.t("Cancelar Generación", "Cancel Generation"), color = Color.White)
                            }
                        }
                    }
                } else {
                    Button(
                        onClick = { startGeneration() },
                        modifier = Modifier.fillMaxWidth().height(54.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF7C3AED)),
                        shape = RoundedCornerShape(16.dp)
                    ) {
                        Icon(Icons.Default.PlayArrow, contentDescription = null, tint = Color.White)
                        Spacer(Modifier.width(8.dp))
                        Text(s.t("Generar Imagen Localmente", "Generate Image Locally"), color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }

            if (historyItems.isNotEmpty()) {
                item {
                    Text(s.t("Galería e Historial de Generaciones", "Generation Gallery & History"), color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 8.dp))
                }
                items(historyItems) { item ->
                    Card(
                        colors = CardDefaults.cardColors(containerColor = Color(0xFF161026)),
                        shape = RoundedCornerShape(16.dp),
                        border = BorderStroke(1.dp, Color(0xFF2E2248)),
                        modifier = Modifier.fillMaxWidth().clickable { activeDetailItem = item }
                    ) {
                        Row(modifier = Modifier.padding(12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            val file = File(item.imagePath)
                            if (file.exists()) {
                                val bm = remember(item.id) { BitmapFactory.decodeFile(file.absolutePath) }
                                if (bm != null) {
                                    Image(
                                        bitmap = bm.asImageBitmap(),
                                        contentDescription = null,
                                        modifier = Modifier.size(80.dp).clip(RoundedCornerShape(10.dp)),
                                        contentScale = ContentScale.Crop
                                    )
                                }
                            }
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(item.modelName, color = Color(0xFFA78BFA), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                Text(item.prompt, color = Color.White, fontSize = 13.sp, maxLines = 2)
                                Text(s.t("${item.width}×${item.height} · Estilo: ${item.style} · Pasos: ${item.steps}", "${item.width}×${item.height} · Style: ${item.style} · Steps: ${item.steps}"), color = Color.Gray, fontSize = 11.sp)
                            }
                        }
                    }
                }
            }
        }
    }

    // Import Model Modal
    if (showImportModal) {
        AlertDialog(
            onDismissRequest = { showImportModal = false },
            containerColor = Color(0xFF161026),
            title = { Text(s.t("Importar Modelo Personalizado", "Import Custom Model"), color = Color.White) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(s.t("Introduce URL directa de descarga (Hugging Face / Civitai o archivo .safetensors / .onnx / .gguf / .tflite):", "Enter a direct download URL (Hugging Face / Civitai or .safetensors / .onnx / .gguf / .tflite file):"), color = Color.Gray, fontSize = 12.sp)
                    OutlinedTextField(
                        value = customUrlInput,
                        onValueChange = { customUrlInput = it },
                        placeholder = { Text("https://huggingface.co/.../model.safetensors", color = Color.DarkGray) },
                        modifier = Modifier.fillMaxWidth(),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = Color(0xFF7C3AED),
                            unfocusedBorderColor = Color(0xFF3B2A59),
                            focusedTextColor = Color.White,
                            unfocusedTextColor = Color.White
                        )
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (customUrlInput.isBlank()) {
                            Toast.makeText(context, s.t("Introduce una URL válida", "Enter a valid URL"), Toast.LENGTH_SHORT).show()
                            return@Button
                        }
                        val customSpec = GenerativeAiModelSpec(
                            id = "custom_${System.currentTimeMillis()}",
                            displayName = s.t("Modelo Personalizado (${customUrlInput.substringAfterLast('/').take(20)})", "Custom Model (${customUrlInput.substringAfterLast('/').take(20)})"),
                            family = "Custom Safetensors/ONNX",
                            author = s.t("Importado usuario", "User imported"),
                            shortBadge = "Personalizado",
                            specialty = s.t("Mixto", "Mixed"),
                            downloadUrl = customUrlInput,
                            repoUrl = customUrlInput,
                            fileName = customUrlInput.substringAfterLast('/'),
                            expectedBytes = 2_000_000_000L,
                            minRamMb = 4096,
                            description = s.t("Modelo importado por el usuario desde URL directa.", "User-imported model from direct URL.")
                        )
                        models = models + customSpec
                        selectedModel = customSpec
                        showImportModal = false
                        customUrlInput = ""
                        Toast.makeText(context, s.t("¡Modelo importado y seleccionado con éxito!", "Model imported and selected!"), Toast.LENGTH_SHORT).show()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF7C3AED))
                ) {
                    Text(s.t("Importar y Validar", "Import & Validate"), color = Color.White)
                }
            },
            dismissButton = {
                TextButton(onClick = { showImportModal = false }) {
                    Text(s.cancelWord, color = Color.Gray)
                }
            }
        )
    }

    // Detail Preview Modal
    if (activeDetailItem != null) {
        val item = activeDetailItem!!
        AlertDialog(
            onDismissRequest = { activeDetailItem = null },
            containerColor = Color(0xFF161026),
            title = { Text(item.modelName, color = Color.White, fontSize = 15.sp) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    val file = File(item.imagePath)
                    if (file.exists()) {
                        val bm = BitmapFactory.decodeFile(file.absolutePath)
                        if (bm != null) {
                            Image(
                                bitmap = bm.asImageBitmap(),
                                contentDescription = null,
                                modifier = Modifier.fillMaxWidth().height(260.dp).clip(RoundedCornerShape(12.dp)),
                                contentScale = ContentScale.Fit
                            )
                        }
                    }
                    Text("Prompt: ${item.prompt}", color = Color.White, fontSize = 12.sp)
                    Text(s.t("Estilo: ${item.style} | Semilla: ${item.seed} | Pasos: ${item.steps}", "Style: ${item.style} | Seed: ${item.seed} | Steps: ${item.steps}"), color = Color.Gray, fontSize = 11.sp)
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        prompt = item.prompt
                        negativePrompt = item.negativePrompt
                        selectedStyle = item.style
                        activeDetailItem = null
                        Toast.makeText(context, s.t("Parámetros cargados en el generador", "Parameters loaded into generator"), Toast.LENGTH_SHORT).show()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF7C3AED))
                ) {
                    Text(s.t("Volver a Generar con estos Parámetros", "Re-generate with these Parameters"), color = Color.White)
                }
            },
            dismissButton = {
                TextButton(onClick = { activeDetailItem = null }) {
                    Text(s.closeWord, color = Color.Gray)
                }
            }
        )
    }
}
