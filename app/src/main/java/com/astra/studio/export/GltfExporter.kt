package com.astra.studio.export

import android.opengl.Matrix
import com.astra.studio.model.AstraAnimationClip
import com.astra.studio.model.AstraBone
import com.astra.studio.model.AstraMeshFactory
import com.astra.studio.model.AstraObject
import com.astra.studio.model.AstraRig
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.OutputStream
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Writes a glTF 2.0 binary file. Rigidly bone-attached scene parts are exported
 * as skinned primitives with one full-weight joint influence per vertex.
 */
object GltfExporter {
    private class BinaryData {
        private val stream = ByteArrayOutputStream()
        val size: Int get() = stream.size()
        fun align4() { while (size % 4 != 0) stream.write(0) }
        fun floats(values: FloatArray): Pair<Int, Int> {
            align4()
            val offset = size
            val buffer = java.nio.ByteBuffer.allocate(values.size * 4).order(java.nio.ByteOrder.LITTLE_ENDIAN)
            values.forEach { buffer.putFloat(it) }
            stream.write(buffer.array())
            return offset to (values.size * 4)
        }
        fun ushorts(values: IntArray): Pair<Int, Int> {
            align4()
            val offset = size
            val buffer = java.nio.ByteBuffer.allocate(values.size * 2).order(java.nio.ByteOrder.LITTLE_ENDIAN)
            values.forEach { buffer.putShort(it.toShort()) }
            stream.write(buffer.array())
            return offset to (values.size * 2)
        }
        fun uints(values: IntArray): Pair<Int, Int> {
            align4()
            val offset = size
            val buffer = java.nio.ByteBuffer.allocate(values.size * 4).order(java.nio.ByteOrder.LITTLE_ENDIAN)
            values.forEach { buffer.putInt(it) }
            stream.write(buffer.array())
            return offset to (values.size * 4)
        }
        fun bytes(): ByteArray = stream.toByteArray()
    }

    private data class ExportPart(
        val objectData: AstraObject,
        val positionAccessor: Int,
        val normalAccessor: Int,
        val indexAccessor: Int,
        val jointAccessor: Int?,
        val weightAccessor: Int?,
        val materialIndex: Int
    )

    fun write(
        objects: List<AstraObject>,
        rig: AstraRig,
        animations: List<AstraAnimationClip>,
        output: OutputStream
    ) {
        val binary = BinaryData()
        val views = JSONArray()
        val accessors = JSONArray()
        val nodes = JSONArray()
        val meshes = JSONArray()
        val materials = JSONArray()
        val sceneRoots = JSONArray()
        val exportedParts = ArrayList<ExportPart>()

        fun addView(offset: Int, length: Int, target: Int? = null): Int {
            val view = JSONObject().put("buffer", 0).put("byteOffset", offset).put("byteLength", length)
            if (target != null) view.put("target", target)
            views.put(view)
            return views.length() - 1
        }

        fun addAccessor(
            viewIndex: Int,
            componentType: Int,
            count: Int,
            type: String,
            min: FloatArray? = null,
            max: FloatArray? = null
        ): Int {
            val accessor = JSONObject()
                .put("bufferView", viewIndex)
                .put("componentType", componentType)
                .put("count", count)
                .put("type", type)
            if (min != null) accessor.put("min", JSONArray(min.toList()))
            if (max != null) accessor.put("max", JSONArray(max.toList()))
            accessors.put(accessor)
            return accessors.length() - 1
        }

        val boneIndex = rig.bones.mapIndexed { index, bone -> bone.name to index }.toMap()
        val boneNodeIndex = rig.bones.mapIndexed { index, bone -> bone.name to index }.toMap()
        val boneWorld = buildRestBoneMatrices(rig.bones)
        val inverseBindAccessor: Int? = if (rig.bones.isNotEmpty()) {
            val matrices = FloatArray(rig.bones.size * 16)
            rig.bones.forEachIndexed { index, bone ->
                val world = boneWorld[bone.name] ?: identityMatrix()
                val inverse = FloatArray(16)
                if (!Matrix.invertM(inverse, 0, world, 0)) Matrix.setIdentityM(inverse, 0)
                System.arraycopy(inverse, 0, matrices, index * 16, 16)
            }
            val (offset, length) = binary.floats(matrices)
            val view = addView(offset, length)
            addAccessor(view, 5126, rig.bones.size, "MAT4")
        } else null

        rig.bones.forEachIndexed { index, bone ->
            val children = JSONArray()
            rig.bones.forEachIndexed { childIndex, child ->
                if (child.parent == bone.name) children.put(childIndex)
            }
            val node = JSONObject()
                .put("name", bone.name)
                .put("translation", JSONArray(bone.position))
                .put("rotation", JSONArray(eulerQuaternion(bone.rotation)))
                .put("scale", JSONArray(bone.scale))
            if (children.length() > 0) node.put("children", children)
            nodes.put(node)
            if (bone.parent == null || bone.parent !in boneIndex) sceneRoots.put(index)
        }

        objects.forEachIndexed { partIndex, obj ->
            val mesh = if (obj.customVertices.isEmpty()) AstraMeshFactory.create(obj.kind).vertices else obj.customVertices.toFloatArray()
            val count = mesh.size / 6
            val assignedBone = obj.boneName?.let { boneIndex[it] }
            val weightedSkin = obj.skinBoneNames.isNotEmpty() && obj.skinWeights.isNotEmpty()
            val hasSkin = assignedBone != null || weightedSkin
            val objectMatrix = if (weightedSkin) identityMatrix() else buildTransform(obj.position, obj.rotation, obj.scale)
            val positions = FloatArray(count * 3)
            val normals = FloatArray(count * 3)
            val minimum = floatArrayOf(Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY)
            val maximum = floatArrayOf(Float.NEGATIVE_INFINITY, Float.NEGATIVE_INFINITY, Float.NEGATIVE_INFINITY)
            val normalMatrix = FloatArray(16)
            val inverse = FloatArray(16)
            if (hasSkin && Matrix.invertM(inverse, 0, objectMatrix, 0)) {
                Matrix.transposeM(normalMatrix, 0, inverse, 0)
            } else {
                Matrix.setIdentityM(normalMatrix, 0)
            }

            for (vertex in 0 until count) {
                val base = vertex * 6
                val p = floatArrayOf(mesh[base], mesh[base + 1], mesh[base + 2], 1f)
                val n = floatArrayOf(mesh[base + 3], mesh[base + 4], mesh[base + 5], 0f)
                if (hasSkin) {
                    val transformedPosition = FloatArray(4)
                    val transformedNormal = FloatArray(4)
                    Matrix.multiplyMV(transformedPosition, 0, objectMatrix, 0, p, 0)
                    Matrix.multiplyMV(transformedNormal, 0, normalMatrix, 0, n, 0)
                    positions[vertex * 3] = transformedPosition[0]
                    positions[vertex * 3 + 1] = transformedPosition[1]
                    positions[vertex * 3 + 2] = transformedPosition[2]
                    val length = sqrt(
                        transformedNormal[0] * transformedNormal[0] +
                        transformedNormal[1] * transformedNormal[1] +
                        transformedNormal[2] * transformedNormal[2]
                    ).coerceAtLeast(0.00001f)
                    normals[vertex * 3] = transformedNormal[0] / length
                    normals[vertex * 3 + 1] = transformedNormal[1] / length
                    normals[vertex * 3 + 2] = transformedNormal[2] / length
                } else {
                    positions[vertex * 3] = p[0]
                    positions[vertex * 3 + 1] = p[1]
                    positions[vertex * 3 + 2] = p[2]
                    normals[vertex * 3] = n[0]
                    normals[vertex * 3 + 1] = n[1]
                    normals[vertex * 3 + 2] = n[2]
                }
                for (axis in 0..2) {
                    minimum[axis] = minOf(minimum[axis], positions[vertex * 3 + axis])
                    maximum[axis] = maxOf(maximum[axis], positions[vertex * 3 + axis])
                }
            }

            val (positionOffset, positionLength) = binary.floats(positions)
            val positionView = addView(positionOffset, positionLength, 34962)
            val positionAccessor = addAccessor(positionView, 5126, count, "VEC3", minimum, maximum)

            val (normalOffset, normalLength) = binary.floats(normals)
            val normalView = addView(normalOffset, normalLength, 34962)
            val normalAccessor = addAccessor(normalView, 5126, count, "VEC3")

            val indexData = IntArray(count) { it }
            val indexOffsetAndLength = if (count <= 65535) {
                val value = binary.ushorts(indexData)
                Triple(value.first, value.second, 5123)
            } else {
                val value = binary.uints(indexData)
                Triple(value.first, value.second, 5125)
            }
            val indexView = addView(indexOffsetAndLength.first, indexOffsetAndLength.second, 34963)
            val indexAccessor = addAccessor(indexView, indexOffsetAndLength.third, count, "SCALAR")

            var jointAccessor: Int? = null
            var weightAccessor: Int? = null
            if (hasSkin) {
                val jointValues = IntArray(count * 4)
                val weightValues = FloatArray(count * 4)
                for (vertex in 0 until count) {
                    for (slot in 0 until 4) {
                        val target = vertex * 4 + slot
                        if (weightedSkin) {
                            val localJoint = obj.skinJointIndices.getOrElse(target) { 0 }
                            val jointName = obj.skinBoneNames.getOrNull(localJoint)
                            jointValues[target] = jointName?.let { boneIndex[it] } ?: 0
                            weightValues[target] = obj.skinWeights.getOrElse(target) { 0f }
                        } else if (slot == 0) {
                            jointValues[target] = assignedBone ?: 0
                            weightValues[target] = 1f
                        }
                    }
                }
                val (jointOffset, jointLength) = binary.ushorts(jointValues)
                val jointView = addView(jointOffset, jointLength, 34962)
                jointAccessor = addAccessor(jointView, 5123, count, "VEC4")
                val (weightOffset, weightLength) = binary.floats(weightValues)
                val weightView = addView(weightOffset, weightLength, 34962)
                weightAccessor = addAccessor(weightView, 5126, count, "VEC4")
            }

            val c = obj.color
            materials.put(JSONObject()
                .put("name", obj.name)
                .put("pbrMetallicRoughness", JSONObject()
                    .put("baseColorFactor", JSONArray(listOf(
                        c.getOrElse(0) { 0.7f }, c.getOrElse(1) { 0.7f },
                        c.getOrElse(2) { 0.7f }, c.getOrElse(3) { 1f }
                    )))
                    .put("metallicFactor", obj.metallic.coerceIn(0f, 1f))
                    .put("roughnessFactor", obj.roughness.coerceIn(0.04f, 1f))))

            val attributes = JSONObject()
                .put("POSITION", positionAccessor)
                .put("NORMAL", normalAccessor)
            if (obj.uvCoordinates.size == count * 2 && obj.uvCoordinates.all { it.isFinite() }) {
                val (uvOffset, uvLength) = binary.floats(obj.uvCoordinates.toFloatArray())
                val uvView = addView(uvOffset, uvLength, 34962)
                val uvAccessor = addAccessor(uvView, 5126, count, "VEC2")
                attributes.put("TEXCOORD_0", uvAccessor)
            }
            if (jointAccessor != null && weightAccessor != null) {
                attributes.put("JOINTS_0", jointAccessor)
                attributes.put("WEIGHTS_0", weightAccessor)
            }
            meshes.put(JSONObject()
                .put("name", obj.name)
                .put("primitives", JSONArray().put(JSONObject()
                    .put("attributes", attributes)
                    .put("indices", indexAccessor)
                    .put("material", partIndex))))

            val node = JSONObject().put("name", obj.name).put("mesh", partIndex)
            if (hasSkin) {
                node.put("skin", 0)
                node.put("translation", JSONArray(listOf(0f, 0f, 0f)))
                node.put("rotation", JSONArray(listOf(0f, 0f, 0f, 1f)))
                node.put("scale", JSONArray(listOf(1f, 1f, 1f)))
            } else {
                node.put("translation", JSONArray(obj.position))
                node.put("rotation", JSONArray(eulerQuaternion(obj.rotation)))
                node.put("scale", JSONArray(obj.scale))
            }
            nodes.put(node)
            sceneRoots.put(nodes.length() - 1)

            exportedParts.add(ExportPart(
                obj, positionAccessor, normalAccessor, indexAccessor,
                jointAccessor, weightAccessor, partIndex
            ))
        }


        val exportedAnimations = JSONArray()
        if (rig.bones.isNotEmpty()) {
            animations.forEach { animation ->
                val samplers = JSONArray()
                val channels = JSONArray()
                animation.keyframes.groupBy { it.boneName }.forEach { (boneName, keysRaw) ->
                    val targetNode = boneNodeIndex[boneName] ?: return@forEach
                    val keys = keysRaw.distinctBy { it.frame }.sortedBy { it.frame }
                    if (keys.size < 2) return@forEach

                    fun addTrack(path: String, values: FloatArray, components: Int, type: String) {
                        val times = FloatArray(keys.size) {
                            keys[it].frame.toFloat() / animation.framesPerSecond.coerceAtLeast(1)
                        }
                        val (timeOffset, timeLength) = binary.floats(times)
                        val timeView = addView(timeOffset, timeLength)
                        val timeAccessor = addAccessor(
                            timeView, 5126, times.size, "SCALAR",
                            floatArrayOf(times.minOrNull() ?: 0f),
                            floatArrayOf(times.maxOrNull() ?: 0f)
                        )
                        val (valueOffset, valueLength) = binary.floats(values)
                        val valueView = addView(valueOffset, valueLength)
                        val valueAccessor = addAccessor(valueView, 5126, keys.size, type)
                        val samplerIndex = samplers.length()
                        samplers.put(JSONObject()
                            .put("input", timeAccessor)
                            .put("output", valueAccessor)
                            .put("interpolation", "LINEAR"))
                        channels.put(JSONObject()
                            .put("sampler", samplerIndex)
                            .put("target", JSONObject().put("node", targetNode).put("path", path)))
                    }

                    val rotations = FloatArray(keys.size * 4)
                    keys.forEachIndexed { index, key ->
                        val quat = eulerQuaternion(key.rotation)
                        System.arraycopy(quat, 0, rotations, index * 4, 4)
                    }
                    addTrack("rotation", rotations, 4, "VEC4")

                    if (keys.all { it.translation != null }) {
                        val translations = FloatArray(keys.size * 3)
                        keys.forEachIndexed { index, key ->
                            val value = key.translation ?: listOf(0f, 0f, 0f)
                            for (axis in 0..2) translations[index * 3 + axis] = value.getOrElse(axis) { 0f }
                        }
                        addTrack("translation", translations, 3, "VEC3")
                    }
                }
                if (channels.length() > 0) {
                    exportedAnimations.put(JSONObject()
                        .put("name", animation.name)
                        .put("samplers", samplers)
                        .put("channels", channels))
                }
            }
        }

        val gltf = JSONObject()
            .put("asset", JSONObject().put("version", "2.0").put("generator", "ASTRA 3D STUDIO"))
            .put("scene", 0)
            .put("scenes", JSONArray().put(JSONObject().put("nodes", sceneRoots)))
            .put("nodes", nodes)
            .put("meshes", meshes)
            .put("materials", materials)
            .put("bufferViews", views)
            .put("accessors", accessors)
            .put("buffers", JSONArray().put(JSONObject().put("byteLength", binary.size)))
        if (inverseBindAccessor != null && rig.bones.isNotEmpty() && objects.any {
            (it.boneName != null && boneIndex.containsKey(it.boneName)) ||
                it.skinBoneNames.any { name -> boneIndex.containsKey(name) }
        }) {
            val rootBone = rig.bones.firstOrNull { it.parent == null }?.let { boneNodeIndex[it.name] }
            val skin = JSONObject()
                .put("joints", JSONArray(rig.bones.map { boneNodeIndex.getValue(it.name) }))
                .put("inverseBindMatrices", inverseBindAccessor)
            if (rootBone != null) skin.put("skeleton", rootBone)
            gltf.put("skins", JSONArray().put(skin))
        }
        if (exportedAnimations.length() > 0) gltf.put("animations", exportedAnimations)

        val jsonBytes = gltf.toString().toByteArray(Charsets.UTF_8)
        val jsonLength = (jsonBytes.size + 3) and -4
        val binBytes = binary.bytes()
        val binLength = (binBytes.size + 3) and -4
        val totalLength = 12 + 8 + jsonLength + 8 + binLength
        val glb = java.nio.ByteBuffer.allocate(totalLength).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        glb.putInt(0x46546C67)
        glb.putInt(2)
        glb.putInt(totalLength)
        glb.putInt(jsonLength)
        glb.putInt(0x4E4F534A)
        glb.put(jsonBytes)
        repeat(jsonLength - jsonBytes.size) { glb.put(0x20) }
        glb.putInt(binLength)
        glb.putInt(0x004E4942)
        glb.put(binBytes)
        repeat(binLength - binBytes.size) { glb.put(0) }
        output.write(glb.array())
        output.flush()
    }

    private fun buildRestBoneMatrices(bones: List<AstraBone>): Map<String, FloatArray> {
        val byName = bones.associateBy { it.name }
        val result = HashMap<String, FloatArray>()
        val visiting = HashSet<String>()

        fun resolve(name: String): FloatArray? {
            result[name]?.let { return it }
            val bone = byName[name] ?: return null
            if (!visiting.add(name)) return null
            val local = buildTransform(bone.position, bone.rotation, bone.scale)
            val parent = bone.parent?.let { resolve(it) }
            val world = FloatArray(16)
            if (parent != null) Matrix.multiplyMM(world, 0, parent, 0, local, 0)
            else System.arraycopy(local, 0, world, 0, 16)
            visiting.remove(name)
            result[name] = world
            return world
        }
        bones.forEach { resolve(it.name) }
        return result
    }

    private fun buildTransform(position: List<Float>, rotation: List<Float>, scale: List<Float>): FloatArray {
        val matrix = identityMatrix()
        Matrix.translateM(matrix, 0,
            position.getOrElse(0) { 0f },
            position.getOrElse(1) { 0f },
            position.getOrElse(2) { 0f })
        Matrix.rotateM(matrix, 0, rotation.getOrElse(0) { 0f }, 1f, 0f, 0f)
        Matrix.rotateM(matrix, 0, rotation.getOrElse(1) { 0f }, 0f, 1f, 0f)
        Matrix.rotateM(matrix, 0, rotation.getOrElse(2) { 0f }, 0f, 0f, 1f)
        Matrix.scaleM(matrix, 0,
            scale.getOrElse(0) { 1f },
            scale.getOrElse(1) { 1f },
            scale.getOrElse(2) { 1f })
        return matrix
    }

    private fun identityMatrix(): FloatArray = FloatArray(16).also { Matrix.setIdentityM(it, 0) }

    private fun eulerQuaternion(euler: List<Float>): FloatArray {
        val hx = euler.getOrElse(0) { 0f } * Math.PI / 360.0
        val hy = euler.getOrElse(1) { 0f } * Math.PI / 360.0
        val hz = euler.getOrElse(2) { 0f } * Math.PI / 360.0
        val sx = sin(hx); val cx = cos(hx)
        val sy = sin(hy); val cy = cos(hy)
        val sz = sin(hz); val cz = cos(hz)
        return floatArrayOf(
            (sx * cy * cz - cx * sy * sz).toFloat(),
            (cx * sy * cz + sx * cy * sz).toFloat(),
            (cx * cy * sz - sx * sy * cz).toFloat(),
            (cx * cy * cz + sx * sy * sz).toFloat()
        )
    }
}
