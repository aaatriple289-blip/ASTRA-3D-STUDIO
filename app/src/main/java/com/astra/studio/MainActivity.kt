package com.astra.studio

import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.astra.studio.ai.OpenAICompatibleAdapter
import com.astra.studio.export.GltfExporter
import com.astra.studio.model.AstraColors
import com.astra.studio.model.AstraObject
import com.astra.studio.model.AstraProject
import com.astra.studio.storage.AstraProjectStore
import com.astra.studio.viewport.AstraGLSurfaceView
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { AstraStudioApp() }
    }
}

@Composable
private fun AstraStudioApp() {
    MaterialTheme(colorScheme = darkColorScheme(
        primary = Color(0xFF74A9FF), secondary = Color(0xFF7EE0C3),
        background = Color(0xFF0B1018), surface = Color(0xFF151D29)
    )) {
        Surface(Modifier.fillMaxSize(), color = Color(0xFF0B1018)) { EditorScreen() }
    }
}

@Composable
private fun EditorScreen() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val objects = remember { mutableStateListOf(AstraObject.create("CUBE", "Cube 1")) }
    var selectedId by remember { mutableStateOf(objects.first().id) }
    var transformMode by remember { mutableStateOf("MOVE") }
    var aiPrompt by remember { mutableStateOf("") }
    var aiKey by remember { mutableStateOf("") }
    var aiAnswer by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    val glView = remember { AstraGLSurfaceView(context) }
    val selectedIndex = objects.indexOfFirst { it.id == selectedId }
    val selected = objects.getOrNull(selectedIndex)

    val openProject = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) runCatching {
            val text = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                ?: error("File tidak dapat dibuka")
            val project = AstraProjectStore.decode(text)
            objects.clear()
            objects.addAll(project.objects)
            selectedId = objects.firstOrNull()?.id.orEmpty()
            scope.launch { snackbar.showSnackbar("Proyek " + project.title + " berhasil dibuka") }
        }.onFailure { error ->
            scope.launch { snackbar.showSnackbar("Gagal membuka proyek: " + error.message) }
        }
    }

    val exportGlb = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("model/gltf-binary")) { uri: Uri? ->
        if (uri != null) runCatching {
            context.contentResolver.openOutputStream(uri)?.use { GltfExporter.write(objects.toList(), it) }
                ?: error("Tidak dapat menulis file")
            scope.launch { snackbar.showSnackbar("GLB berhasil diekspor") }
        }.onFailure { error ->
            scope.launch { snackbar.showSnackbar("Ekspor gagal: " + error.message) }
        }
    }

    LaunchedEffect(objects.toList()) { glView.syncScene(objects.toList()) }

    Scaffold(snackbarHost = { SnackbarHost(snackbar) }, containerColor = Color(0xFF0B1018)) { padding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween) {
                Column {
                    Text("ASTRA", color = Color.White, fontSize = 25.sp, fontWeight = FontWeight.Black)
                    Text("3D STUDIO  •  V1 EDITOR", color = Color(0xFF8FA4C1), fontSize = 11.sp, letterSpacing = 1.5.sp)
                }
                Text("LOCAL PROJECT", color = Color(0xFF7EE0C3), fontSize = 10.sp, fontWeight = FontWeight.Bold)
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                Button(onClick = {
                    val file = AstraProjectStore.save(context, AstraProject(objects = objects.toList()))
                    scope.launch { snackbar.showSnackbar("Tersimpan: " + file.name) }
                }) { Text("Save") }
                OutlinedButton(onClick = { openProject.launch(arrayOf("application/json", "text/plain", "*/*")) }) { Text("Open") }
                OutlinedButton(onClick = { exportGlb.launch("astra-scene.glb") }) { Text("Export GLB") }
            }

            SectionTitle("3D VIEWPORT")
            AndroidView(factory = { glView }, modifier = Modifier.fillMaxWidth().height(330.dp)
                .background(Color(0xFF111A27), RoundedCornerShape(18.dp)))
            Text("Drag untuk orbit • Cubit untuk zoom", color = Color(0xFF7E90A8), fontSize = 11.sp)

            SectionTitle("ADD OBJECT")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                listOf("CUBE", "SPHERE", "PLANE", "CYLINDER").forEach { kind ->
                    OutlinedButton(onClick = {
                        val obj = AstraObject.create(kind, kind + " " + (objects.size + 1))
                        objects.add(obj); selectedId = obj.id
                    }) { Text("+ " + kind) }
                }
            }

            SectionTitle("SCENE")
            if (objects.isEmpty()) {
                Text("Scene masih kosong. Tambahkan objek untuk mulai.", color = Color(0xFF8FA4C1))
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    objects.forEach { obj ->
                        val active = obj.id == selectedId
                        OutlinedButton(
                            onClick = { selectedId = obj.id },
                            modifier = Modifier.fillMaxWidth(),
                            colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = if (active) Color(0xFF1D3554) else Color(0xFF111A27),
                                contentColor = Color.White
                            )
                        ) {
                            val marker = if (active) "●" else "○"
                            Text(marker + "  " + obj.name + "  •  " + obj.kind, modifier = Modifier.fillMaxWidth())
                        }
                    }
                }
            }

            SectionTitle("TRANSFORM")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("MOVE", "ROTATE", "SCALE").forEach { mode ->
                    Button(onClick = { transformMode = mode },
                        colors = ButtonDefaults.buttonColors(containerColor =
                            if (transformMode == mode) Color(0xFF315B8C) else Color(0xFF202A38))) { Text(mode) }
                }
            }
            Text("Objek aktif: " + (selected?.name ?: "Tidak ada"), color = Color(0xFFB8C8DD), fontSize = 12.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(7.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                listOf("X", "Y", "Z").forEachIndexed { axis, label ->
                    OutlinedButton(onClick = {
                        if (selectedIndex >= 0) {
                            val old = objects[selectedIndex]
                            val values = when (transformMode) {
                                "MOVE" -> old.position.toMutableList()
                                "ROTATE" -> old.rotation.toMutableList()
                                else -> old.scale.toMutableList()
                            }
                            val step = if (transformMode == "SCALE") 0.1f else if (transformMode == "ROTATE") 15f else 0.25f
                            values[axis] = if (transformMode == "SCALE") (values[axis] + step).coerceAtLeast(0.05f) else values[axis] + step
                            objects[selectedIndex] = when (transformMode) {
                                "MOVE" -> old.copy(position = values)
                                "ROTATE" -> old.copy(rotation = values)
                                else -> old.copy(scale = values)
                            }
                        }
                    }) { Text("+" + label) }
                    OutlinedButton(onClick = {
                        if (selectedIndex >= 0) {
                            val old = objects[selectedIndex]
                            val values = when (transformMode) {
                                "MOVE" -> old.position.toMutableList()
                                "ROTATE" -> old.rotation.toMutableList()
                                else -> old.scale.toMutableList()
                            }
                            val step = if (transformMode == "SCALE") 0.1f else if (transformMode == "ROTATE") 15f else 0.25f
                            values[axis] = if (transformMode == "SCALE") (values[axis] - step).coerceAtLeast(0.05f) else values[axis] - step
                            objects[selectedIndex] = when (transformMode) {
                                "MOVE" -> old.copy(position = values)
                                "ROTATE" -> old.copy(rotation = values)
                                else -> old.copy(scale = values)
                            }
                        }
                    }) { Text("-" + label) }
                }
            }

            SectionTitle("MATERIAL PRESETS")
            Row(horizontalArrangement = Arrangement.spacedBy(7.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                AstraColors.presets.forEach { (name, color) ->
                    Button(
                        onClick = {
                            if (selectedIndex >= 0) objects[selectedIndex] = objects[selectedIndex].copy(color = color)
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = Color(
                            (color[0] * 255).toInt(), (color[1] * 255).toInt(), (color[2] * 255).toInt()
                        )),
                        modifier = Modifier.height(40.dp)
                    ) { Text(name, fontSize = 11.sp, color = Color.White) }
                }
            }

            SectionTitle("AI COMMAND CENTER")
            Text("Editor tetap dapat digunakan tanpa API key. Adapter cloud bersifat opsional.",
                color = Color(0xFF8FA4C1), fontSize = 11.sp)
            OutlinedTextField(value = aiPrompt, onValueChange = { aiPrompt = it },
                label = { Text("Prompt atau pertanyaan") }, modifier = Modifier.fillMaxWidth(), minLines = 2)
            OutlinedTextField(value = aiKey, onValueChange = { aiKey = it },
                label = { Text("OpenAI API key (opsional, tidak disimpan)") },
                modifier = Modifier.fillMaxWidth(), singleLine = true)
            Button(enabled = !busy && aiPrompt.isNotBlank() && aiKey.isNotBlank(), onClick = {
                busy = true
                scope.launch {
                    runCatching { OpenAICompatibleAdapter(aiKey.trim()).complete(aiPrompt.trim()) }
                        .onSuccess { aiAnswer = it }
                        .onFailure { aiAnswer = "Provider error: " + it.message }
                    busy = false
                }
            }) { Text(if (busy) "Menghubungkan..." else "Tanya AI") }
            if (aiAnswer.isNotBlank()) {
                Surface(color = Color(0xFF151D29), shape = RoundedCornerShape(12.dp)) {
                    Text(aiAnswer, color = Color(0xFFD5E0EF), modifier = Modifier.padding(12.dp), fontSize = 13.sp)
                }
            }
            Spacer(Modifier.height(10.dp))
            Text("ASTRA 3D STUDIO • V1 FOUNDATION", color = Color(0xFF52657D), fontSize = 10.sp)
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(text, color = Color(0xFF8FA4C1), fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
}
