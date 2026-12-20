package com.astra.studio

import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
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
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.astra.studio.ai.OpenAICompatibleAdapter
import com.astra.studio.export.GltfExporter
import com.astra.studio.importer.GltfImporter
import com.astra.studio.model.AstraAnimationClip
import com.astra.studio.model.AstraAnimationFactory
import com.astra.studio.model.AstraBone
import com.astra.studio.model.AstraColors
import com.astra.studio.model.AstraKeyframe
import com.astra.studio.model.AstraMeshEditing
import com.astra.studio.model.AstraMeshFactory
import com.astra.studio.model.AstraMeshTopology
import com.astra.studio.model.AstraWeightPainting
import com.astra.studio.model.AstraTopologySummary
import com.astra.studio.model.AstraUVMapping
import com.astra.studio.model.AstraObject
import com.astra.studio.model.AstraProject
import com.astra.studio.model.AstraRig
import com.astra.studio.model.HumanoidFactory
import com.astra.studio.storage.AstraProjectStore
import com.astra.studio.storage.AstraProjectHistory
import com.astra.studio.viewport.AstraGLSurfaceView
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.collect
import androidx.compose.runtime.snapshotFlow

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { AstraStudioApp() }
    }
}

@Composable
private fun AstraStudioApp() {
    MaterialTheme(colorScheme = darkColorScheme(
        primary = Color(0xFF74A9FF),
        secondary = Color(0xFF7EE0C3),
        background = Color(0xFF0B1018),
        surface = Color(0xFF151D29)
    )) {
        Surface(Modifier.fillMaxSize(), color = Color(0xFF0B1018)) {
            EditorScreen()
        }
    }
}

@Composable
private fun EditorScreen() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val objects = remember { mutableStateListOf(AstraObject.create("CUBE", "Cube 1")) }
    var rig by remember { mutableStateOf(AstraRig()) }
    var animations by remember { mutableStateOf(emptyList<AstraAnimationClip>()) }
    var selectedId by remember { mutableStateOf(objects.first().id) }
    var selectedBone by remember { mutableStateOf("root") }
    var transformMode by remember { mutableStateOf("MOVE") }
    var editorMode by remember { mutableStateOf("OBJECT") }
    var selectionMode by remember { mutableStateOf("VERTEX") }
    var componentIndex by remember { mutableIntStateOf(0) }
    var brushMode by remember { mutableStateOf("INFLATE") }
    var weightPaintMode by remember { mutableStateOf("ADD") }
    var brushRadius by remember { mutableFloatStateOf(0.55f) }
    var brushStrength by remember { mutableFloatStateOf(0.18f) }
    val projectHistory = remember { AstraProjectHistory() }
    var historyCanUndo by remember { mutableStateOf(false) }
    var historyCanRedo by remember { mutableStateOf(false) }
    var activeAnimationIndex by remember { mutableIntStateOf(0) }
    var currentFrame by remember { mutableFloatStateOf(0f) }
    var playing by remember { mutableStateOf(false) }
    var aiPrompt by remember { mutableStateOf("") }
    var aiKey by remember { mutableStateOf("") }
    var aiAnswer by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    val glView = remember { AstraGLSurfaceView(context) }
    val selectedIndex = objects.indexOfFirst { it.id == selectedId }
    val selected = objects.getOrNull(selectedIndex)
    val activeAnimation = animations.getOrNull(activeAnimationIndex)
    val maxFrame = (activeAnimation?.durationFrames ?: 24).coerceAtLeast(1).toFloat()
    val activeBone = rig.bones.firstOrNull { it.name == selectedBone }
    val selectedMesh = remember(selected?.id, selected?.meshRevision, selected?.kind) {
        selected?.let {
            if (it.customVertices.isEmpty()) AstraMeshFactory.create(it.kind).vertices.toList()
            else it.customVertices
        } ?: emptyList()
    }
    val topologySummary = remember(selected?.id, selected?.meshRevision, selected?.kind) {
        if (selected == null) AstraTopologySummary(0, 0, 0) else AstraMeshTopology.summary(selectedMesh)
    }
    val componentCount = when (selectionMode) {
        "EDGE" -> topologySummary.edges
        "FACE" -> topologySummary.faces
        else -> topologySummary.vertices
    }
    val selectedUvs = selected?.uvCoordinates ?: emptyList()
    val uvIsReady = selected != null && selectedUvs.size == selectedMesh.size / 3 && selectedUvs.isNotEmpty()
    val activeComponentIndex = if (componentCount > 0) componentIndex.coerceIn(0, componentCount - 1) else 0

    fun makeProject() = AstraProject(objects = objects.toList(), rig = rig, animations = animations)

    fun restoreProject(project: AstraProject) {
        objects.clear()
        objects.addAll(project.objects)
        rig = project.rig
        animations = project.animations
        selectedId = objects.firstOrNull()?.id.orEmpty()
        selectedBone = rig.bones.firstOrNull()?.name ?: "root"
        activeAnimationIndex = 0
        currentFrame = 0f
        playing = false
        editorMode = "OBJECT"
        componentIndex = 0
    }

    fun undoProject() {
        projectHistory.undo(makeProject())?.let { restoreProject(it) }
        historyCanUndo = projectHistory.canUndo()
        historyCanRedo = projectHistory.canRedo()
    }

    fun redoProject() {
        projectHistory.redo(makeProject())?.let { restoreProject(it) }
        historyCanUndo = projectHistory.canUndo()
        historyCanRedo = projectHistory.canRedo()
    }

    val saveProject = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri: Uri? ->
        if (uri != null) runCatching {
            context.contentResolver.openOutputStream(uri)?.bufferedWriter()?.use {
                it.write(AstraProjectStore.encode(makeProject()))
            } ?: error("Tidak dapat menulis file")
            scope.launch { snackbar.showSnackbar("Proyek ASTRA berhasil disimpan") }
        }.onFailure { error ->
            scope.launch { snackbar.showSnackbar("Simpan gagal: " + error.message) }
        }
    }

    val openProject = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) runCatching {
            val text = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                ?: error("File tidak dapat dibuka")
            val project = AstraProjectStore.decode(text)
            objects.clear()
            objects.addAll(project.objects)
            rig = project.rig
            animations = project.animations
            selectedId = objects.firstOrNull()?.id.orEmpty()
            selectedBone = rig.bones.firstOrNull()?.name ?: "root"
            activeAnimationIndex = 0
            currentFrame = 0f
            playing = false
            scope.launch { snackbar.showSnackbar("Proyek " + project.title + " berhasil dibuka") }
        }.onFailure { error ->
            scope.launch { snackbar.showSnackbar("Buka gagal: " + error.message) }
        }
    }

    val importGlb = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) runCatching {
            val imported = context.contentResolver.openInputStream(uri)?.use { GltfImporter.read(it) }
                ?: error("Tidak dapat membuka GLB")
            objects.clear()
            objects.addAll(imported.objects)
            rig = imported.rig
            animations = imported.animations
            selectedId = objects.firstOrNull()?.id.orEmpty()
            selectedBone = rig.bones.firstOrNull()?.name ?: "root"
            activeAnimationIndex = 0
            currentFrame = 0f
            playing = false
            scope.launch {
                snackbar.showSnackbar(
                    "Impor GLB selesai: ${objects.size} mesh, ${rig.bones.size} bone, ${animations.size} clip"
                )
            }
        }.onFailure { error ->
            scope.launch { snackbar.showSnackbar("Impor GLB gagal: " + error.message) }
        }
    }

    val exportGlb = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("model/gltf-binary")) { uri: Uri? ->
        if (uri != null) runCatching {
            context.contentResolver.openOutputStream(uri)?.use {
                GltfExporter.write(objects.toList(), rig, animations, it)
            } ?: error("Tidak dapat menulis file")
            scope.launch { snackbar.showSnackbar("GLB scene berhasil diekspor; skin dan animasi disertakan untuk karakter yang ter-rig.") }
        }.onFailure { error ->
            scope.launch { snackbar.showSnackbar("Ekspor gagal: " + error.message) }
        }
    }

    LaunchedEffect(Unit) {
        snapshotFlow { Triple(objects.toList(), rig, activeAnimation) }.collect { (scene, currentRig, currentClip) ->
            glView.syncScene(scene, currentRig.bones, currentClip, 0f)
        }
    }

    LaunchedEffect(Unit) {
        snapshotFlow { makeProject() }.collectLatest { snapshot ->
            delay(350L)
            projectHistory.record(snapshot)
            historyCanUndo = projectHistory.canUndo()
            historyCanRedo = projectHistory.canRedo()
        }
    }

    LaunchedEffect(currentFrame) {
        glView.updateAnimationFrame(currentFrame)
    }

    LaunchedEffect(
        editorMode, selectionMode, brushMode, brushRadius, brushStrength,
        weightPaintMode, selectedBone
    ) {
        glView.configurePicking(editorMode, selectionMode)
        glView.setPickListener { hit ->
            if (editorMode == "SCULPT") {
                val targetIndex = objects.indexOfFirst { it.id == hit.objectId }
                if (targetIndex >= 0) {
                    val old = objects[targetIndex]
                    val source = if (old.customVertices.isEmpty()) {
                        AstraMeshFactory.create(old.kind).vertices.toList()
                    } else {
                        old.customVertices
                    }
                    runCatching {
                        AstraMeshEditing.sculptBrush(
                            vertices = source,
                            center = hit.localHitPoint,
                            radius = brushRadius,
                            strength = brushStrength,
                            mode = brushMode
                        )
                    }.onSuccess { mesh ->
                        objects[targetIndex] = old.copy(
                            customVertices = mesh,
                            meshRevision = old.meshRevision + 1
                        )
                    }.onFailure { error ->
                        scope.launch { snackbar.showSnackbar("Sculpt: " + error.message) }
                    }
                }
            } else if (editorMode == "WEIGHT_PAINT") {
                val targetIndex = objects.indexOfFirst { it.id == hit.objectId }
                if (targetIndex >= 0) {
                    selectedId = hit.objectId
                    val old = objects[targetIndex]
                    if (rig.bones.none { it.name == selectedBone }) {
                        scope.launch { snackbar.showSnackbar("Tulang aktif tidak ada dalam armature.") }
                    } else if (old.skinBoneNames.isEmpty() || old.skinWeights.isEmpty()) {
                        scope.launch { snackbar.showSnackbar("Mesh ini belum memiliki skinning. Pilih karakter yang sudah di-rig.") }
                    } else {
                        val source = if (old.customVertices.isEmpty()) {
                            AstraMeshFactory.create(old.kind).vertices.toList()
                        } else {
                            old.customVertices
                        }
                        runCatching {
                            AstraWeightPainting.paint(
                                vertices = source,
                                boneNames = old.skinBoneNames,
                                jointIndices = old.skinJointIndices,
                                weights = old.skinWeights,
                                boneName = selectedBone,
                                center = hit.localHitPoint,
                                radius = brushRadius,
                                strength = brushStrength,
                                mode = weightPaintMode
                            )
                        }.onSuccess { result ->
                            objects[targetIndex] = old.copy(
                                skinBoneNames = result.boneNames,
                                skinJointIndices = result.jointIndices,
                                skinWeights = result.skinWeights,
                                meshRevision = old.meshRevision + 1
                            )
                        }.onFailure { error ->
                            scope.launch { snackbar.showSnackbar("Weight Paint: " + error.message) }
                        }
                    }
                }
            } else {
                selectedId = hit.objectId
                componentIndex = if (hit.componentIndex >= 0) hit.componentIndex else 0
            }
        }
    }

    LaunchedEffect(playing, activeAnimationIndex, animations) {
        while (playing && activeAnimation != null) {
            delay(42L)
            currentFrame = if (currentFrame + 1f >= maxFrame) {
                if (activeAnimation.loop) 0f else maxFrame
            } else currentFrame + 1f
            if (!activeAnimation.loop && currentFrame >= maxFrame) playing = false
        }
    }

    fun editSelectedMesh(operation: (List<Float>) -> List<Float>) {
        if (selectedIndex < 0) return
        val old = objects[selectedIndex]
        val source = if (old.customVertices.isEmpty()) {
            AstraMeshFactory.create(old.kind).vertices.toList()
        } else old.customVertices
        runCatching { operation(source) }
            .onSuccess { mesh ->
                objects[selectedIndex] = old.copy(
                    customVertices = mesh,
                    uvCoordinates = if (old.uvCoordinates.size == mesh.size / 3) old.uvCoordinates else emptyList(),
                    meshRevision = old.meshRevision + 1
                )
            }
            .onFailure { error ->
                scope.launch { snackbar.showSnackbar("Mesh edit: " + error.message) }
            }
    }

    fun updateBoneRotation(axis: Int, amount: Float) {
        rig = rig.copy(bones = rig.bones.map { bone ->
            if (bone.name == selectedBone) {
                val rotation = bone.poseRotation.toMutableList()
                rotation[axis] = rotation[axis] + amount
                bone.copy(poseRotation = rotation)
            } else bone
        })
    }

    fun addKeyframe() {
        val animation = activeAnimation ?: return
        val bone = activeBone ?: return
        val key = AstraKeyframe(currentFrame.toInt(), bone.name, bone.poseRotation)
        val updated = animation.copy(
            keyframes = animation.keyframes.filterNot {
                it.frame == key.frame && it.boneName == key.boneName
            } + key
        )
        animations = animations.toMutableList().also { it[activeAnimationIndex] = updated }
        scope.launch { snackbar.showSnackbar("Keyframe dibuat: ${bone.name}, frame ${key.frame}") }
    }

    fun transformObjectAxis(axis: Int, direction: Float) {
        if (selectedIndex < 0) return
        val old = objects[selectedIndex]
        val values = when (transformMode) {
            "MOVE" -> old.position.toMutableList()
            "ROTATE" -> old.rotation.toMutableList()
            else -> old.scale.toMutableList()
        }
        val step = when (transformMode) {
            "SCALE" -> 0.1f
            "ROTATE" -> 15f
            else -> 0.25f
        }
        values[axis] = if (transformMode == "SCALE") {
            (values[axis] + step * direction).coerceAtLeast(0.05f)
        } else values[axis] + step * direction
        objects[selectedIndex] = when (transformMode) {
            "MOVE" -> old.copy(position = values)
            "ROTATE" -> old.copy(rotation = values)
            else -> old.copy(scale = values)
        }
    }

    fun changeSelectedFaceTopology(extrude: Boolean) {
        if (selectedIndex < 0 || selectionMode != "FACE" || componentCount <= 0) return
        val old = objects[selectedIndex]
        if (old.boneName != null || old.skinBoneNames.isNotEmpty()) {
            scope.launch { snackbar.showSnackbar("Topology edit pada mesh rigged belum tersedia.") }
            return
        }
        runCatching {
            if (extrude) AstraMeshTopology.extrudeFace(selectedMesh, activeComponentIndex, 0.25f)
            else AstraMeshTopology.insetFace(selectedMesh, activeComponentIndex, 0.15f)
        }.onSuccess { mesh ->
            objects[selectedIndex] = old.copy(
                customVertices = mesh,
                uvCoordinates = emptyList(),
                meshRevision = old.meshRevision + 1
            )
            componentIndex = 0
        }.onFailure { error ->
            scope.launch { snackbar.showSnackbar("Topology edit: " + error.message) }
        }
    }

    fun transformEditComponent(axis: Int, direction: Float) {
        if (selectedIndex < 0 || componentCount <= 0) return
        val old = objects[selectedIndex]
        val amount = when (transformMode) {
            "SCALE" -> if (direction > 0f) 1.1f else 0.9f
            "ROTATE" -> 15f * direction
            else -> 0.25f * direction
        }
        runCatching {
            AstraMeshTopology.transformComponent(
                vertices = selectedMesh,
                selectionMode = selectionMode,
                componentIndex = activeComponentIndex,
                transformMode = transformMode,
                axis = axis,
                amount = amount
            )
        }.onSuccess { edited ->
            objects[selectedIndex] = old.copy(
                customVertices = edited,
                meshRevision = old.meshRevision + 1
            )
        }.onFailure { error ->
            scope.launch { snackbar.showSnackbar("Edit Mode: " + error.message) }
        }
    }

    Scaffold(snackbarHost = { SnackbarHost(snackbar) }, containerColor = Color(0xFF0B1018)) { padding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(padding)
                .verticalScroll(rememberScrollState()).padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween) {
                Column {
                    Text("ASTRA", color = Color.White, fontSize = 25.sp, fontWeight = FontWeight.Black)
                    Text("3D STUDIO • MOBILE CREATOR", color = Color(0xFF8FA4C1), fontSize = 11.sp, letterSpacing = 1.2.sp)
                }
                Text("DEVELOPMENT", color = Color(0xFF7EE0C3), fontSize = 10.sp, fontWeight = FontWeight.Bold)
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                Button(onClick = { saveProject.launch("astra-project.astra") }) { Text("Save Project") }
                OutlinedButton(onClick = { undoProject() }, enabled = historyCanUndo) { Text("Undo") }
                OutlinedButton(onClick = { redoProject() }, enabled = historyCanRedo) { Text("Redo") }
                OutlinedButton(onClick = {
                    openProject.launch(arrayOf("application/json", "text/plain", "*/*"))
                }) { Text("Open") }
                OutlinedButton(onClick = { importGlb.launch(arrayOf("model/gltf-binary", "application/octet-stream", "*/*")) }) { Text("Import GLB") }
                OutlinedButton(onClick = { exportGlb.launch("astra-character.glb") }) { Text("Export GLB") }
            }

            SectionTitle("REAL-TIME 3D VIEWPORT")
            AndroidView(
                factory = { glView },
                modifier = Modifier.fillMaxWidth().height(330.dp)
                    .background(Color(0xFF111A27), RoundedCornerShape(18.dp))
            )
            Text("Drag untuk orbit • Cubit untuk zoom", color = Color(0xFF7E90A8), fontSize = 11.sp)

            SectionTitle("PROCEDURAL CHARACTER / RIG BUILDER")
            Button(
                onClick = {
                    val character = HumanoidFactory.create("ASTRA Human")
                    objects.clear()
                    objects.addAll(character.objects)
                    rig = character.rig
                    animations = character.animations
                    selectedId = character.objects.firstOrNull()?.id.orEmpty()
                    selectedBone = "root"
                    activeAnimationIndex = 0
                    currentFrame = 0f
                    playing = false
                },
                modifier = Modifier.fillMaxWidth()
            ) { Text("Create Rigged Human Base") }
            Text(
                "Membuat base human low-cost dengan 17 tulang, bobot skin dua-tulang per vertex, serta klip Idle, Walk, Run. Ini karakter prosedural untuk pengembangan, belum model fotorealistis atau auto-rig untuk mesh sembarang.",
                color = Color(0xFF8FA4C1), fontSize = 11.sp
            )

            SectionTitle("SKELETON / BONE EDITOR")
            if (rig.bones.isEmpty()) {
                Text("Belum ada armature.", color = Color(0xFF8FA4C1))
            } else {
                Text("Tulang aktif: $selectedBone", color = Color(0xFFB8C8DD), fontSize = 12.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.horizontalScroll(rememberScrollState())) {
                    rig.bones.forEach { bone ->
                        OutlinedButton(
                            onClick = { selectedBone = bone.name },
                            colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = if (selectedBone == bone.name) Color(0xFF315B8C) else Color(0xFF151D29),
                                contentColor = Color.White
                            )
                        ) { Text(bone.name, fontSize = 10.sp) }
                    }
                }
                Text("Rotate selected bone", color = Color(0xFF8FA4C1), fontSize = 11.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.horizontalScroll(rememberScrollState())) {
                    listOf("X", "Y", "Z").forEachIndexed { axis, label ->
                        OutlinedButton(onClick = { updateBoneRotation(axis, -15f) }) { Text("-$label") }
                        OutlinedButton(onClick = { updateBoneRotation(axis, 15f) }) { Text("+$label") }
                    }
                    OutlinedButton(onClick = {
                        rig = rig.copy(bones = rig.bones.map {
                            if (it.name == selectedBone) it.copy(poseRotation = listOf(0f, 0f, 0f)) else it
                        })
                    }) { Text("Reset") }
                }
            }

            SectionTitle("ANIMATION CLIPS / TIMELINE")
            if (animations.isEmpty()) {
                Text("Buat karakter rigged untuk memulai.", color = Color(0xFF8FA4C1))
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(7.dp),
                    modifier = Modifier.horizontalScroll(rememberScrollState())) {
                    animations.forEachIndexed { index, animation ->
                        Button(
                            onClick = {
                                playing = false
                                activeAnimationIndex = index
                                currentFrame = 0f
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (index == activeAnimationIndex) Color(0xFF315B8C) else Color(0xFF202A38)
                            )
                        ) { Text(animation.name) }
                    }
                    OutlinedButton(onClick = {
                        animations = animations + AstraAnimationClip(
                            name = "Custom ${animations.size + 1}",
                            durationFrames = 48,
                            framesPerSecond = 24,
                            loop = false
                        )
                        activeAnimationIndex = animations.size
                        currentFrame = 0f
                        playing = false
                    }) { Text("+ Clip") }
                    OutlinedButton(onClick = {
                        val existing = animations.map { it.name }.toSet()
                        val added = AstraAnimationFactory.motionPack().filter { it.name !in existing }
                        animations = animations + added
                        if (added.isNotEmpty()) {
                            activeAnimationIndex = animations.lastIndex
                            currentFrame = 0f
                            playing = false
                        }
                    }) { Text("Motion Pack +3") }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { playing = !playing }) { Text(if (playing) "Pause" else "Play") }
                    OutlinedButton(onClick = { playing = false; currentFrame = 0f }) { Text("Rewind") }
                    OutlinedButton(onClick = { addKeyframe() }, enabled = activeBone != null) { Text("Set Keyframe") }
                }
                Text(
                    "Frame ${currentFrame.toInt()} / ${maxFrame.toInt()} • ${activeAnimation?.framesPerSecond ?: 24} FPS • ${activeAnimation?.keyframes?.size ?: 0} keys",
                    color = Color(0xFFB8C8DD), fontSize = 12.sp
                )
                Slider(
                    value = currentFrame.coerceIn(0f, maxFrame),
                    onValueChange = { playing = false; currentFrame = it },
                    valueRange = 0f..maxFrame
                )
            }

            SectionTitle("ADD MESH")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.horizontalScroll(rememberScrollState())) {
                listOf("CUBE", "SPHERE", "PLANE", "CYLINDER").forEach { kind ->
                    OutlinedButton(onClick = {
                        val obj = AstraObject.create(kind, "$kind ${objects.size + 1}")
                        objects.add(obj)
                        selectedId = obj.id
                    }) { Text("+ $kind") }
                }
            }

            SectionTitle("SCENE OBJECTS")
            Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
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
                        Text((if (active) "●  " else "○  ") + obj.name, modifier = Modifier.fillMaxWidth())
                    }
                }
            }

            SectionTitle("OBJECT / EDIT MODE")
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.horizontalScroll(rememberScrollState())
            ) {
                listOf("OBJECT", "EDIT", "SCULPT", "WEIGHT_PAINT").forEach { mode ->
                    Button(
                        onClick = { editorMode = mode },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (editorMode == mode) Color(0xFF315B8C) else Color(0xFF202A38)
                        )
                    ) {
                        Text(when (mode) {
                            "OBJECT" -> "Object"
                            "EDIT" -> "Edit"
                            "SCULPT" -> "Sculpt"
                            else -> "Weight Paint"
                        })
                    }
                }
            }
            if (editorMode == "EDIT") {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.horizontalScroll(rememberScrollState())) {
                    listOf("VERTEX", "EDGE", "FACE").forEach { mode ->
                        OutlinedButton(
                            onClick = { selectionMode = mode; componentIndex = 0 },
                            colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = if (selectionMode == mode) Color(0xFF315B8C) else Color(0xFF151D29),
                                contentColor = Color.White
                            )
                        ) { Text(mode) }
                    }
                }
                Text(
                    "Mesh: ${topologySummary.vertices} vertex • ${topologySummary.edges} edge • ${topologySummary.faces} face",
                    color = Color(0xFFB8C8DD), fontSize = 11.sp
                )
                Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    OutlinedButton(
                        onClick = { if (componentCount > 0) componentIndex = (activeComponentIndex - 1 + componentCount) % componentCount },
                        enabled = componentCount > 0
                    ) { Text("Previous") }
                    OutlinedButton(
                        onClick = { if (componentCount > 0) componentIndex = (activeComponentIndex + 1) % componentCount },
                        enabled = componentCount > 0
                    ) { Text("Next") }
                    Text(
                        "Selected ${selectionMode.lowercase()} #${activeComponentIndex + 1} / $componentCount",
                        color = Color(0xFFB8C8DD), modifier = Modifier.padding(top = 12.dp), fontSize = 11.sp
                    )
                }
            }
            if (editorMode == "SCULPT") {
                SectionTitle("SCULPT BRUSH")
                Text(
                    "Sentuh dan geser untuk membentuk permukaan. Pada karakter rigged, sculpt mengubah bind mesh dan mempertahankan bobot tulangnya.",
                    color = Color(0xFF8FA4C1), fontSize = 11.sp
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.horizontalScroll(rememberScrollState())) {
                    listOf("INFLATE", "DEFLATE", "SMOOTH", "PINCH").forEach { mode ->
                        OutlinedButton(
                            onClick = { brushMode = mode },
                            colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = if (brushMode == mode) Color(0xFF315B8C) else Color(0xFF151D29),
                                contentColor = Color.White
                            )
                        ) { Text(mode) }
                    }
                }
                Text("Radius: ${"%.2f".format(brushRadius)}", color = Color(0xFFB8C8DD), fontSize = 11.sp)
                Slider(
                    value = brushRadius,
                    onValueChange = { brushRadius = it },
                    valueRange = 0.12f..1.8f
                )
                Text("Strength: ${"%.2f".format(brushStrength)}", color = Color(0xFFB8C8DD), fontSize = 11.sp)
                Slider(
                    value = brushStrength,
                    onValueChange = { brushStrength = it },
                    valueRange = 0.02f..0.65f
                )
            }
            if (editorMode == "WEIGHT_PAINT") {
                SectionTitle("WEIGHT PAINT BRUSH")
                Text(
                    "Tulang aktif: $selectedBone. Brush bekerja pada mesh yang sudah memiliki skin weights. Overlay heatmap belum tersedia.",
                    color = Color(0xFF8FA4C1), fontSize = 11.sp
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.horizontalScroll(rememberScrollState())
                ) {
                    listOf("ADD", "SUBTRACT", "REPLACE").forEach { mode ->
                        OutlinedButton(
                            onClick = { weightPaintMode = mode },
                            colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = if (weightPaintMode == mode) Color(0xFF315B8C) else Color(0xFF151D29),
                                contentColor = Color.White
                            )
                        ) { Text(mode) }
                    }
                }
                Text("Radius: ${"%.2f".format(brushRadius)}", color = Color(0xFFB8C8DD), fontSize = 11.sp)
                Slider(
                    value = brushRadius,
                    onValueChange = { brushRadius = it },
                    valueRange = 0.12f..1.8f
                )
                Text("Strength: ${"%.2f".format(brushStrength)}", color = Color(0xFFB8C8DD), fontSize = 11.sp)
                Slider(
                    value = brushStrength,
                    onValueChange = { brushStrength = it },
                    valueRange = 0.02f..1f
                )
                Text(
                    "Bobot dinormalisasi setiap sapuan; maksimum 4 pengaruh per vertex. Auto-rig untuk mesh umum belum tersedia.",
                    color = Color(0xFF8FA4C1), fontSize = 10.sp
                )
            }

            if (editorMode == "EDIT" && selectionMode == "FACE") {
                SectionTitle("FACE TOPOLOGY")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = { changeSelectedFaceTopology(extrude = true) },
                        enabled = selectedIndex >= 0 && componentCount > 0 &&
                            selected?.boneName == null && selected?.skinBoneNames?.isEmpty() == true
                    ) { Text("Extrude Face") }
                    OutlinedButton(
                        onClick = { changeSelectedFaceTopology(extrude = false) },
                        enabled = selectedIndex >= 0 && componentCount > 0 &&
                            selected?.boneName == null && selected?.skinBoneNames?.isEmpty() == true
                    ) { Text("Inset Face") }
                }
            }

            SectionTitle("TRANSFORM")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("MOVE", "ROTATE", "SCALE").forEach { mode ->
                    Button(
                        onClick = { transformMode = mode },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (transformMode == mode) Color(0xFF315B8C) else Color(0xFF202A38)
                        )
                    ) { Text(mode) }
                }
                OutlinedButton(
                    onClick = {
                        if (selectedIndex >= 0) {
                            objects.removeAt(selectedIndex)
                            selectedId = objects.firstOrNull()?.id.orEmpty()
                        }
                    },
                    enabled = selectedIndex >= 0 && editorMode == "OBJECT"
                ) { Text("Delete") }
            }
            Text("Object: ${selected?.name ?: "None"}", color = Color(0xFFB8C8DD), fontSize = 12.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(7.dp),
                modifier = Modifier.horizontalScroll(rememberScrollState())) {
                listOf("X", "Y", "Z").forEachIndexed { axis, label ->
                    OutlinedButton(onClick = {
                        if (editorMode == "EDIT") transformEditComponent(axis, 1f)
                        else transformObjectAxis(axis, 1f)
                    }, enabled = selectedIndex >= 0 && editorMode != "SCULPT" && (editorMode == "OBJECT" || componentCount > 0)) { Text("+$label") }
                    OutlinedButton(onClick = {
                        if (editorMode == "EDIT") transformEditComponent(axis, -1f)
                        else transformObjectAxis(axis, -1f)
                    }, enabled = selectedIndex >= 0 && editorMode != "SCULPT" && (editorMode == "OBJECT" || componentCount > 0)) { Text("-$label") }
                }
            }

            SectionTitle("SCULPT / MESH EDIT TOOLS")
            Text(
                "Operasi bekerja langsung pada triangle mesh terpilih. Subdivision dibatasi 100.000 vertex.",
                color = Color(0xFF8FA4C1), fontSize = 11.sp
            )
            Row(horizontalArrangement = Arrangement.spacedBy(7.dp),
                modifier = Modifier.horizontalScroll(rememberScrollState())) {
                OutlinedButton(onClick = { editSelectedMesh { AstraMeshEditing.inflate(it, 0.035f) } }, enabled = selectedIndex >= 0) { Text("Inflate") }
                OutlinedButton(onClick = { editSelectedMesh { AstraMeshEditing.inflate(it, -0.035f) } }, enabled = selectedIndex >= 0) { Text("Deflate") }
                OutlinedButton(onClick = { editSelectedMesh { AstraMeshEditing.smooth(it, 0.22f) } }, enabled = selectedIndex >= 0) { Text("Smooth") }
                OutlinedButton(
                    onClick = { editSelectedMesh { AstraMeshEditing.subdivide(it) } },
                    enabled = selectedIndex >= 0
                ) { Text("Subdivide") }
                OutlinedButton(onClick = {
                    if (selectedIndex >= 0) {
                        val old = objects[selectedIndex]
                        objects[selectedIndex] = old.copy(customVertices = emptyList(), meshRevision = old.meshRevision + 1)
                    }
                }, enabled = selected?.customVertices?.isNotEmpty() == true && selected?.skinBoneNames?.isEmpty() == true) { Text("Reset Mesh") }
            }

            SectionTitle("UV EDITOR")
            Text(
                "Proyeksi planar, cylindrical dan spherical; preview wireframe serta transform UV dasar. Seam/island unwrap dan packing belum tersedia.",
                color = Color(0xFF8FA4C1), fontSize = 11.sp
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.horizontalScroll(rememberScrollState())
            ) {
                listOf("PLANAR", "CYLINDRICAL", "SPHERICAL").forEach { projection ->
                    OutlinedButton(
                        enabled = selectedIndex >= 0,
                        onClick = {
                            if (selectedIndex >= 0) {
                                val old = objects[selectedIndex]
                                runCatching { AstraUVMapping.generate(selectedMesh, projection) }
                                    .onSuccess { uvs ->
                                        objects[selectedIndex] = old.copy(uvCoordinates = uvs)
                                    }
                                    .onFailure { error ->
                                        scope.launch { snackbar.showSnackbar("UV projection: " + error.message) }
                                    }
                            }
                        }
                    ) { Text(projection) }
                }
            }
            if (uvIsReady) {
                Canvas(
                    modifier = Modifier.fillMaxWidth().height(220.dp)
                        .background(Color(0xFF101A28), RoundedCornerShape(14.dp))
                ) {
                    val tileSize = size.minDimension
                    val left = (size.width - tileSize) * 0.5f
                    val top = (size.height - tileSize) * 0.5f
                    val tileOrigin = Offset(left, top)
                    val gridColor = Color(0xFF34455B)
                    for (line in 0..10) {
                        val x = left + tileSize * line / 10f
                        val y = top + tileSize * line / 10f
                        drawLine(gridColor, Offset(x, top), Offset(x, top + tileSize), strokeWidth = 1f)
                        drawLine(gridColor, Offset(left, y), Offset(left + tileSize, y), strokeWidth = 1f)
                    }
                    drawRect(
                        color = Color(0xFF74A9FF),
                        topLeft = tileOrigin,
                        size = androidx.compose.ui.geometry.Size(tileSize, tileSize),
                        style = androidx.compose.ui.graphics.drawscope.Stroke(width = 2f)
                    )
                    val vertexCount = selectedMesh.size / 6
                    for (vertex in 0 until vertexCount step 3) {
                        val points = (0..2).map { corner ->
                            val uvIndex = (vertex + corner) * 2
                            Offset(
                                left + selectedUvs[uvIndex] * tileSize,
                                top + (1f - selectedUvs[uvIndex + 1]) * tileSize
                            )
                        }
                        for (edge in 0..2) {
                            drawLine(
                                color = Color(0xFFB7D0F0),
                                start = points[edge],
                                end = points[(edge + 1) % 3],
                                strokeWidth = 1.3f
                            )
                        }
                    }
                }
                Text(
                    "${selectedUvs.size / 2} UV corners • ${selectedMesh.size / 6} mesh vertices",
                    color = Color(0xFF8FA4C1), fontSize = 11.sp
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.horizontalScroll(rememberScrollState())
                ) {
                    OutlinedButton(onClick = {
                        if (selectedIndex >= 0) {
                            val old = objects[selectedIndex]
                            objects[selectedIndex] = old.copy(uvCoordinates = AstraUVMapping.translate(old.uvCoordinates, -0.05f, 0f))
                        }
                    }) { Text("U-") }
                    OutlinedButton(onClick = {
                        if (selectedIndex >= 0) {
                            val old = objects[selectedIndex]
                            objects[selectedIndex] = old.copy(uvCoordinates = AstraUVMapping.translate(old.uvCoordinates, 0.05f, 0f))
                        }
                    }) { Text("U+") }
                    OutlinedButton(onClick = {
                        if (selectedIndex >= 0) {
                            val old = objects[selectedIndex]
                            objects[selectedIndex] = old.copy(uvCoordinates = AstraUVMapping.translate(old.uvCoordinates, 0f, -0.05f))
                        }
                    }) { Text("V-") }
                    OutlinedButton(onClick = {
                        if (selectedIndex >= 0) {
                            val old = objects[selectedIndex]
                            objects[selectedIndex] = old.copy(uvCoordinates = AstraUVMapping.translate(old.uvCoordinates, 0f, 0.05f))
                        }
                    }) { Text("V+") }
                    OutlinedButton(onClick = {
                        if (selectedIndex >= 0) {
                            val old = objects[selectedIndex]
                            objects[selectedIndex] = old.copy(uvCoordinates = AstraUVMapping.scale(old.uvCoordinates, 1.1f, 1.1f))
                        }
                    }) { Text("Scale +") }
                    OutlinedButton(onClick = {
                        if (selectedIndex >= 0) {
                            val old = objects[selectedIndex]
                            objects[selectedIndex] = old.copy(uvCoordinates = AstraUVMapping.rotate(old.uvCoordinates, 15f))
                        }
                    }) { Text("Rotate 15°") }
                }
                OutlinedButton(onClick = {
                    if (selectedIndex >= 0) {
                        objects[selectedIndex] = objects[selectedIndex].copy(uvCoordinates = emptyList())
                    }
                }) { Text("Clear UVs") }
            } else {
                Text(
                    if (selected == null) "Pilih mesh untuk membuat UV." else "Belum ada UV map pada objek ini. Pilih salah satu proyeksi di atas.",
                    color = Color(0xFF8FA4C1), fontSize = 11.sp
                )
            }

            SectionTitle("PBR MATERIAL")
            if (selected != null) {
                Text("Metallic: ${"%.2f".format(selected.metallic)}", color = Color(0xFFB8C8DD), fontSize = 11.sp)
                Slider(
                    value = selected.metallic.coerceIn(0f, 1f),
                    onValueChange = { value ->
                        if (selectedIndex >= 0) objects[selectedIndex] = objects[selectedIndex].copy(metallic = value)
                    },
                    valueRange = 0f..1f
                )
                Text("Roughness: ${"%.2f".format(selected.roughness)}", color = Color(0xFFB8C8DD), fontSize = 11.sp)
                Slider(
                    value = selected.roughness.coerceIn(0.04f, 1f),
                    onValueChange = { value ->
                        if (selectedIndex >= 0) objects[selectedIndex] = objects[selectedIndex].copy(roughness = value)
                    },
                    valueRange = 0.04f..1f
                )
            }

            SectionTitle("MATERIAL COLOR PRESETS")
            Row(horizontalArrangement = Arrangement.spacedBy(7.dp),
                modifier = Modifier.horizontalScroll(rememberScrollState())) {
                AstraColors.presets.forEach { (name, color) ->
                    Button(
                        onClick = {
                            if (selectedIndex >= 0) {
                                objects[selectedIndex] = objects[selectedIndex].copy(color = color)
                            }
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color(
                                (color[0] * 255).toInt(),
                                (color[1] * 255).toInt(),
                                (color[2] * 255).toInt()
                            )
                        ),
                        modifier = Modifier.height(40.dp)
                    ) { Text(name, fontSize = 11.sp) }
                }
            }

            SectionTitle("AI COMMAND CENTER")
            Text("Provider cloud opsional; editor dapat digunakan tanpa AI key.",
                color = Color(0xFF8FA4C1), fontSize = 11.sp)
            OutlinedTextField(
                value = aiPrompt,
                onValueChange = { aiPrompt = it },
                label = { Text("Prompt / pertanyaan") },
                modifier = Modifier.fillMaxWidth(),
                minLines = 2
            )
            OutlinedTextField(
                value = aiKey,
                onValueChange = { aiKey = it },
                label = { Text("OpenAI API key (opsional)") },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true
            )
            Button(
                enabled = !busy && aiPrompt.isNotBlank() && aiKey.isNotBlank(),
                onClick = {
                    busy = true
                    scope.launch {
                        runCatching { OpenAICompatibleAdapter(aiKey.trim()).complete(aiPrompt.trim()) }
                            .onSuccess { aiAnswer = it }
                            .onFailure { aiAnswer = "Provider error: " + it.message }
                        busy = false
                    }
                }
            ) { Text(if (busy) "Connecting..." else "Ask AI") }
            if (aiAnswer.isNotBlank()) {
                Surface(color = Color(0xFF151D29), shape = RoundedCornerShape(12.dp)) {
                    Text(aiAnswer, color = Color(0xFFD5E0EF), modifier = Modifier.padding(12.dp), fontSize = 13.sp)
                }
            }
            Spacer(Modifier.height(12.dp))
            Text("ASTRA 3D STUDIO • INTERNAL DEVELOPMENT BUILD", color = Color(0xFF52657D), fontSize = 10.sp)
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(text, color = Color(0xFF8FA4C1), fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
}
