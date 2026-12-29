package com.example.ui.aichat

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.Image
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.data.aichat.AiChatCharacter
import com.example.data.aichat.AiChatUrlValidator
import com.example.ui.theme.LocalKuroColors

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AiChatCharacterEditorSheet(
    initialCharacter: AiChatCharacter?,
    onDismiss: () -> Unit,
    onSave: (character: AiChatCharacter, pendingAvatarUri: Uri?, removeAvatar: Boolean) -> Unit,
    onDelete: (characterId: String) -> Unit,
    onExportToUri: (AiChatCharacter, Uri) -> Unit
) {
    val kuro = LocalKuroColors.current
    val isEditing = initialCharacter != null
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var name by remember { mutableStateOf(initialCharacter?.name.orEmpty()) }
    var description by remember { mutableStateOf(initialCharacter?.description.orEmpty()) }
    var personality by remember { mutableStateOf(initialCharacter?.personality.orEmpty()) }
    var behavior by remember { mutableStateOf(initialCharacter?.behaviorInstructions.orEmpty()) }
    var scenario by remember { mutableStateOf(initialCharacter?.scenario.orEmpty()) }
    var firstMessage by remember { mutableStateOf(initialCharacter?.firstMessage.orEmpty()) }
    var alternateGreetings by remember { mutableStateOf(initialCharacter?.alternateGreetings.orEmpty()) }
    var exampleDialogues by remember { mutableStateOf(initialCharacter?.exampleDialogues.orEmpty()) }
    var extraModelInstructions by remember { mutableStateOf(initialCharacter?.extraModelInstructions.orEmpty()) }
    var pendingAvatarUri by remember { mutableStateOf<Uri?>(null) }
    var removeAvatar by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }

    val avatarPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        if (uri != null) {
            pendingAvatarUri = uri
            removeAvatar = false
        }
    }

    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri: Uri? ->
        if (uri != null && initialCharacter != null) {
            onExportToUri(initialCharacter, uri)
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = kuro.bgSurface,
        dragHandle = null
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // Pinned header
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp)
            ) {
                Text(
                    text = if (isEditing) "Editar personaje" else "Nuevo personaje",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = kuro.textPrimary
                )
                Row {
                    if (isEditing && initialCharacter != null) {
                        IconButton(
                            onClick = {
                                val slug = AiChatUrlValidator.sanitizeId(initialCharacter.name.ifBlank { "personaje" })
                                exportLauncher.launch("$slug.json")
                            }
                        ) {
                            Icon(Icons.Default.FileDownload, contentDescription = "Exportar JSON", tint = kuro.textSecondary)
                        }
                        IconButton(onClick = { confirmDelete = true }) {
                            Icon(Icons.Default.Delete, contentDescription = "Eliminar personaje", tint = kuro.danger)
                        }
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = "Cerrar", tint = kuro.textSecondary)
                    }
                }
            }
            HorizontalDivider(thickness = 0.75.dp, color = kuro.borderSubtle)

            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 580.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp)
            ) {
                // Avatar picker row
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    if (pendingAvatarUri != null) {
                        AsyncImage(
                            model = pendingAvatarUri,
                            contentDescription = "Avatar seleccionado",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(64.dp)
                                .clip(CircleShape)
                        )
                    } else {
                        CharacterAvatarBadge(
                            name = name.ifBlank { "?" },
                            avatarPath = if (removeAvatar) null else initialCharacter?.avatarPath,
                            size = 64.dp,
                            highlightBorder = true
                        )
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.weight(1f)) {
                        OutlinedButton(
                            shape = RoundedCornerShape(10.dp),
                            onClick = {
                                avatarPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                            }
                        ) {
                            Icon(Icons.Default.Image, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Seleccionar avatar", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                        }
                        if (pendingAvatarUri != null || (!removeAvatar && !initialCharacter?.avatarPath.isNullOrBlank())) {
                            TextButton(
                                onClick = {
                                    pendingAvatarUri = null
                                    removeAvatar = true
                                }
                            ) {
                                Text("Quitar avatar", color = kuro.danger)
                            }
                        }
                    }
                }

                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Nombre *") },
                    singleLine = true,
                    colors = kuroTextFieldColors(kuro),
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = { Text("Descripción") },
                    placeholder = { Text("Apariencia, origen, ocupación o resumen breve.") },
                    minLines = 2,
                    maxLines = 8,
                    colors = kuroTextFieldColors(kuro),
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = personality,
                    onValueChange = { personality = it },
                    label = { Text("Personalidad") },
                    placeholder = { Text("Rasgos, temperamento, forma de hablar, gustos.") },
                    minLines = 2,
                    maxLines = 8,
                    colors = kuroTextFieldColors(kuro),
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = behavior,
                    onValueChange = { behavior = it },
                    label = { Text("Instrucciones de comportamiento") },
                    placeholder = { Text("Cómo debe actuar, límites o pautas de rol.") },
                    minLines = 2,
                    maxLines = 8,
                    colors = kuroTextFieldColors(kuro),
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = scenario,
                    onValueChange = { scenario = it },
                    label = { Text("Escenario o contexto") },
                    placeholder = { Text("Lugar, momento y situación inicial.") },
                    minLines = 2,
                    maxLines = 8,
                    colors = kuroTextFieldColors(kuro),
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = firstMessage,
                    onValueChange = { firstMessage = it },
                    label = { Text("Mensaje inicial #1") },
                    placeholder = { Text("Primer saludo del personaje. Puedes usar {{user}} y {{char}}.") },
                    minLines = 3,
                    maxLines = 8,
                    colors = kuroTextFieldColors(kuro),
                    modifier = Modifier.fillMaxWidth()
                )

                alternateGreetings.forEachIndexed { idx, altText ->
                    Row(
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        OutlinedTextField(
                            value = altText,
                            onValueChange = { updatedText ->
                                alternateGreetings = alternateGreetings.toMutableList().also { list ->
                                    list[idx] = updatedText
                                }
                            },
                            label = { Text("Mensaje inicial #${idx + 2}") },
                            placeholder = { Text("Saludo alternativo (${idx + 2}). Admite {{user}} y {{char}}.") },
                            minLines = 2,
                            maxLines = 8,
                            colors = kuroTextFieldColors(kuro),
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(
                            onClick = {
                                alternateGreetings = alternateGreetings.filterIndexed { i, _ -> i != idx }
                            },
                            modifier = Modifier.padding(top = 6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Delete,
                                contentDescription = "Eliminar saludo alternativo",
                                tint = kuro.danger
                            )
                        }
                    }
                }

                OutlinedButton(
                    onClick = { alternateGreetings = alternateGreetings + "" },
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Añadir otro mensaje inicial", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                }

                OutlinedTextField(
                    value = exampleDialogues,
                    onValueChange = { exampleDialogues = it },
                    label = { Text("Diálogos de ejemplo") },
                    placeholder = { Text("{{user}}: Hola\n{{char}}: *Sonríe.* \"¡Hola!\"") },
                    minLines = 3,
                    maxLines = 8,
                    colors = kuroTextFieldColors(kuro),
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = extraModelInstructions,
                    onValueChange = { extraModelInstructions = it },
                    label = { Text("Instrucciones adicionales para el modelo") },
                    placeholder = { Text("Idioma preferido, extensión o detalles técnicos extra.") },
                    minLines = 2,
                    maxLines = 8,
                    colors = kuroTextFieldColors(kuro),
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(Modifier.height(8.dp))
            }

            HorizontalDivider(thickness = 0.75.dp, color = kuro.borderSubtle)
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp)
            ) {
                OutlinedButton(
                    onClick = onDismiss,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Cancelar", maxLines = 1, softWrap = false)
                }
                Button(
                    onClick = {
                        val base = initialCharacter ?: AiChatCharacter(id = "", name = name)
                        val cleanAlts = alternateGreetings.filter { it.isNotBlank() }
                        onSave(
                            base.copy(
                                name = name,
                                description = description,
                                personality = personality,
                                behaviorInstructions = behavior,
                                scenario = scenario,
                                firstMessage = firstMessage,
                                alternateGreetings = cleanAlts,
                                exampleDialogues = exampleDialogues,
                                extraModelInstructions = extraModelInstructions
                            ),
                            pendingAvatarUri,
                            removeAvatar
                        )
                    },
                    enabled = name.isNotBlank(),
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = kuro.accent),
                    modifier = Modifier.weight(1f)
                ) {
                    Text(if (isEditing) "Guardar cambios" else "Crear", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }

    if (confirmDelete && initialCharacter != null) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            containerColor = kuro.bgCard,
            shape = RoundedCornerShape(16.dp),
            title = { Text("Eliminar personaje", color = kuro.textPrimary) },
            text = {
                Text(
                    "Se eliminará «${initialCharacter.name}» junto con todas sus conversaciones y su memoria. Esta acción no se puede deshacer.",
                    color = kuro.textSecondary
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        confirmDelete = false
                        onDelete(initialCharacter.id)
                    },
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = kuro.danger)
                ) { Text("Eliminar", maxLines = 1, softWrap = false) }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) {
                    Text("Cancelar", color = kuro.textSecondary, maxLines = 1, softWrap = false)
                }
            }
        )
    }
}
