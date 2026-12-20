package com.astra.studio.importer

import com.astra.studio.model.AstraAnimationClip
import com.astra.studio.model.AstraBone
import com.astra.studio.model.AstraKeyframe
import com.astra.studio.model.AstraObject
import com.astra.studio.model.AstraRig
import org.json.JSONArray
import org.json.JSONObject
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Imports binary glTF 2.0 (GLB) triangle meshes, PBR base material values,
 * node transforms, ASTRA-compatible rigid bone attachments and rotation clips.
 * External .gltf URIs and arbitrary multi-weight skins are intentionally rejected
 * rather than silently producing a misleading result.
 */
object GltfImporter {
    data class ImportResult(
        val objects: List<AstraObject>,
        val rig: AstraRig,
        val animations: List<AstraAnimationClip>
    )

    private data class Accessor(
        val view: Int,
        val byteOffset: Int,
        val componentType: Int,
        val count: Int,
        val components: Int,
        val normalized: Boolean
    )

    fun read(input: InputStream): ImportResult {
        val bytes = input.use { readBounded(it, MAX_GLB_BYTES) }
        require(bytes.size >= 20) { "File terlalu kecil untuk GLB." }
        val header = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        require(header.int == 0x46546C67) { "File bukan GLB." }
        require(header.int == 2) { "Hanya glTF 2.0 yang didukung." }
        val declaredLength = header.int
        require(declaredLength <= bytes.size && declaredLength >= 20) { "Header GLB tidak valid." }

        var jsonChunk: String? = null
        var binaryChunk: ByteArray? = null
        var offset = 12
        while (offset + 8 <= declaredLength) {
            val chunkHeader = ByteBuffer.wrap(bytes, offset, 8).order(ByteOrder.LITTLE_ENDIAN)
            val length = chunkHeader.int
            val type = chunkHeader.int
            offset += 8
            require(length >= 0 && offset + length <= declaredLength) { "Panjang chunk GLB tidak valid." }
            when (type) {
                0x4E4F534A -> jsonChunk = String(bytes, offset, length, Charsets.UTF_8).trimEnd(' ', '\u0000')
                0x004E4942 -> binaryChunk = bytes.copyOfRange(offset, offset + length)
            }
            offset += length
        }
        val json = JSONObject(jsonChunk ?: error("Chunk JSON tidak ditemukan."))
        val bin = binaryChunk ?: error("Chunk BIN tidak ditemukan.")
        val bufferViews = json.optJSONArray("bufferViews") ?: JSONArray()
        val accessors = json.optJSONArray("accessors") ?: JSONArray()
        val nodes = json.optJSONArray("nodes") ?: JSONArray()
        val meshes = json.optJSONArray("meshes") ?: JSONArray()
        val materials = json.optJSONArray("materials") ?: JSONArray()
        val parents = IntArray(nodes.length()) { -1 }
        for (parentIndex in 0 until nodes.length()) {
            val children = nodes.getJSONObject(parentIndex).optJSONArray("children") ?: continue
            for (i in 0 until children.length()) {
                val child = children.optInt(i, -1)
                if (child in 0 until nodes.length()) parents[child] = parentIndex
            }
        }

        val skins = json.optJSONArray("skins")
        val skin = if (skins != null && skins.length() > 0) skins.optJSONObject(0) else null
        val jointNodes = skin?.optJSONArray("joints") ?: JSONArray()
        val jointNames = (0 until jointNodes.length()).map { jointIndex ->
            val nodeIndex = jointNodes.getInt(jointIndex)
            nodes.optJSONObject(nodeIndex)?.optString("name").orEmpty().ifBlank { "Bone_$jointIndex" }
        }
        val jointNodeIndices = (0 until jointNodes.length()).map { jointNodes.getInt(it) }
        require(jointNodeIndices.size <= MAX_IMPORTED_BONES) {
            "Armature memiliki lebih dari $MAX_IMPORTED_BONES tulang; impor dibatasi untuk perangkat mobile."
        }
        val jointSet = jointNodeIndices.toSet()
        val boneNameByNode = jointNodeIndices.mapIndexed { jointIndex, nodeIndex ->
            nodeIndex to jointNames[jointIndex]
        }.toMap()

        val bones = ArrayList<AstraBone>()
        jointNodeIndices.forEach { nodeIndex ->
            val node = nodes.getJSONObject(nodeIndex)
            var parentNode = parents[nodeIndex]
            while (parentNode >= 0 && parentNode !in jointSet) parentNode = parents[parentNode]
            val boneName = boneNameByNode.getValue(nodeIndex)
            val parentName = if (parentNode >= 0) boneNameByNode[parentNode] else null
            bones.add(AstraBone(
                name = boneName,
                parent = parentName,
                position = vec3(node, "translation", listOf(0f, 0f, 0f)),
                rotation = quaternionToEuler(node.optJSONArray("rotation")),
                scale = vec3(node, "scale", listOf(1f, 1f, 1f))
            ))
        }
        val rigName = skin?.optString("name").orEmpty().ifBlank { "Imported Armature" }
        val rig = AstraRig(rigName, bones)

        val objects = ArrayList<AstraObject>()
        var totalImportedVertices = 0
        for (nodeIndex in 0 until nodes.length()) {
            val node = nodes.getJSONObject(nodeIndex)
            val meshIndex = node.optInt("mesh", -1)
            if (meshIndex !in 0 until meshes.length()) continue
            val mesh = meshes.getJSONObject(meshIndex)
            val primitives = mesh.optJSONArray("primitives") ?: continue
            for (primitiveIndex in 0 until primitives.length()) {
                val primitive = primitives.getJSONObject(primitiveIndex)
                if (primitive.optInt("mode", 4) != 4) continue
                val attributes = primitive.optJSONObject("attributes") ?: continue
                val positionAccessor = attributes.optInt("POSITION", -1)
                if (positionAccessor !in 0 until accessors.length()) continue
                val positions = readFloatAccessor(positionAccessor, accessors, bufferViews, bin)
                val vertexCount = positions.size / 3
                if (vertexCount == 0) continue
                val uvAccessor = attributes.optInt("TEXCOORD_0", -1)
                val rawUvs = if (uvAccessor in 0 until accessors.length()) {
                    readFloatAccessor(uvAccessor, accessors, bufferViews, bin)
                } else FloatArray(0)
                val hasUvs = rawUvs.size >= vertexCount * 2

                val normalAccessor = attributes.optInt("NORMAL", -1)
                val normals = if (normalAccessor in 0 until accessors.length()) {
                    readFloatAccessor(normalAccessor, accessors, bufferViews, bin)
                } else FloatArray(0)
                val indicesAccessor = primitive.optInt("indices", -1)
                val indices = if (indicesAccessor in 0 until accessors.length()) {
                    readIntegerAccessor(indicesAccessor, accessors, bufferViews, bin)
                } else IntArray(vertexCount) { it }
                if (indices.size < 3 || indices.size % 3 != 0) continue
                totalImportedVertices += indices.size
                require(totalImportedVertices <= MAX_IMPORTED_TRIANGLE_VERTICES) {
                    "Scene GLB terlalu padat untuk impor aman di perangkat mobile."
                }

                val materialIndex = primitive.optInt("material", -1)
                val material = if (materialIndex in 0 until materials.length()) materials.getJSONObject(materialIndex) else null
                val pbr = material?.optJSONObject("pbrMetallicRoughness")
                val color = readFloatArray(pbr?.optJSONArray("baseColorFactor"), listOf(0.7f, 0.7f, 0.7f, 1f))
                val metallic = pbr?.optDouble("metallicFactor", 0.0)?.toFloat() ?: 0f
                val roughness = pbr?.optDouble("roughnessFactor", 0.65)?.toFloat() ?: 0.65f

                val skinIndex = node.optInt("skin", -1)
                if (skinIndex > 0) {
                    error("GLB dengan beberapa skin per-scene belum didukung.")
                }
                val jointsAccessor = attributes.optInt("JOINTS_0", -1)
                val weightsAccessor = attributes.optInt("WEIGHTS_0", -1)
                val rawJoints = if (jointsAccessor in 0 until accessors.length()) {
                    readIntegerAccessor(jointsAccessor, accessors, bufferViews, bin)
                } else IntArray(0)
                val rawWeights = if (weightsAccessor in 0 until accessors.length()) {
                    readFloatAccessor(weightsAccessor, accessors, bufferViews, bin)
                } else FloatArray(0)
                val hasMultiWeightSkin = skinIndex == 0 && jointNames.isNotEmpty() &&
                    rawJoints.size >= vertexCount * 4 && rawWeights.size >= vertexCount * 4
                if (skinIndex == 0) {
                    require(hasMultiWeightSkin) { "Skin GLB harus menyediakan JOINTS_0 dan WEIGHTS_0." }
                }
                val importedJointIndices = ArrayList<Int>(indices.size * 4)
                val importedSkinWeights = ArrayList<Float>(indices.size * 4)

                val meshVertices = ArrayList<Float>(indices.size * 6)
                val importedUvs = ArrayList<Float>(if (hasUvs) indices.size * 2 else 0)
                var index = 0
                while (index + 2 < indices.size) {
                    val ia = indices[index]
                    val ib = indices[index + 1]
                    val ic = indices[index + 2]
                    if (ia !in 0 until vertexCount || ib !in 0 until vertexCount || ic !in 0 until vertexCount) {
                        index += 3
                        continue
                    }
                    val faceNormal = if (normals.size >= vertexCount * 3) null else computeNormal(positions, ia, ib, ic)
                    for (vertexIndex in intArrayOf(ia, ib, ic)) {
                        val p = vertexIndex * 3
                        meshVertices.add(positions[p])
                        meshVertices.add(positions[p + 1])
                        meshVertices.add(positions[p + 2])
                        if (faceNormal != null) {
                            meshVertices.add(faceNormal[0]); meshVertices.add(faceNormal[1]); meshVertices.add(faceNormal[2])
                        } else {
                            meshVertices.add(normals[p]); meshVertices.add(normals[p + 1]); meshVertices.add(normals[p + 2])
                        }
                        if (hasUvs) {
                            importedUvs.add(rawUvs[vertexIndex * 2])
                            importedUvs.add(rawUvs[vertexIndex * 2 + 1])
                        }
                        if (hasMultiWeightSkin) {
                            for (slot in 0 until 4) {
                                importedJointIndices.add(rawJoints[vertexIndex * 4 + slot])
                                importedSkinWeights.add(rawWeights[vertexIndex * 4 + slot])
                            }
                        }
                    }
                    index += 3
                }
                if (meshVertices.size < 18) continue

                val nodePosition = vec3(node, "translation", listOf(0f, 0f, 0f))
                val nodeRotation = quaternionToEuler(node.optJSONArray("rotation"))
                val nodeScale = vec3(node, "scale", listOf(1f, 1f, 1f))
                val useBoneSpace = hasMultiWeightSkin
                val objectName = node.optString("name").ifBlank {
                    mesh.optString("name").ifBlank { "Imported Mesh $meshIndex" }
                } + if (primitives.length() > 1) " #${primitiveIndex + 1}" else ""

                objects.add(AstraObject(
                    name = objectName,
                    kind = "CUSTOM",
                    position = if (useBoneSpace) listOf(0f, 0f, 0f) else nodePosition,
                    rotation = if (useBoneSpace) listOf(0f, 0f, 0f) else nodeRotation,
                    scale = if (useBoneSpace) listOf(1f, 1f, 1f) else nodeScale,
                    color = color,
                    boneName = null,
                    skinBoneNames = if (hasMultiWeightSkin) jointNames else emptyList(),
                    skinJointIndices = if (hasMultiWeightSkin) importedJointIndices else emptyList(),
                    skinWeights = if (hasMultiWeightSkin) importedSkinWeights else emptyList(),
                    customVertices = meshVertices,
                    uvCoordinates = if (hasUvs) importedUvs else emptyList(),
                    metallic = metallic.coerceIn(0f, 1f),
                    roughness = roughness.coerceIn(0.04f, 1f)
                ))
            }
        }

        val animations = readAnimations(json.optJSONArray("animations"), nodes, accessors, bufferViews, bin)
        return ImportResult(objects, rig, animations)
    }


    private fun readAnimations(
        source: JSONArray?,
        nodes: JSONArray,
        accessors: JSONArray,
        views: JSONArray,
        bin: ByteArray
    ): List<AstraAnimationClip> {
        if (source == null) return emptyList()
        val result = ArrayList<AstraAnimationClip>()
        for (animationIndex in 0 until source.length()) {
            val animation = source.getJSONObject(animationIndex)
            val samplers = animation.optJSONArray("samplers") ?: continue
            val channels = animation.optJSONArray("channels") ?: continue
            val keyMap = LinkedHashMap<Pair<String, Int>, AstraKeyframe>()
            var maxFrame = 1
            for (channelIndex in 0 until channels.length()) {
                val channel = channels.getJSONObject(channelIndex)
                val target = channel.optJSONObject("target") ?: continue
                val path = target.optString("path")
                if (path != "rotation" && path != "translation") continue
                val nodeIndex = target.optInt("node", -1)
                if (nodeIndex !in 0 until nodes.length()) continue
                val boneName = nodes.getJSONObject(nodeIndex).optString("name")
                if (boneName.isBlank()) continue
                val samplerIndex = channel.optInt("sampler", -1)
                if (samplerIndex !in 0 until samplers.length()) continue
                val sampler = samplers.getJSONObject(samplerIndex)
                if (sampler.optString("interpolation", "LINEAR") == "CUBICSPLINE") continue
                val inputIndex = sampler.optInt("input", -1)
                val outputIndex = sampler.optInt("output", -1)
                if (inputIndex !in 0 until accessors.length() || outputIndex !in 0 until accessors.length()) continue
                val times = readFloatAccessor(inputIndex, accessors, views, bin)
                val values = readFloatAccessor(outputIndex, accessors, views, bin)
                val components = if (path == "rotation") 4 else 3
                val count = min(times.size, values.size / components)
                for (keyIndex in 0 until count) {
                    val frame = (times[keyIndex] * 24f).roundToInt().coerceAtLeast(0)
                    val offset = keyIndex * components
                    val mapKey = boneName to frame
                    val previous = keyMap[mapKey] ?: AstraKeyframe(frame, boneName)
                    keyMap[mapKey] = if (path == "rotation") {
                        previous.copy(rotation = quaternionToEuler(floatArrayOf(
                            values[offset], values[offset + 1], values[offset + 2], values[offset + 3]
                        )))
                    } else {
                        previous.copy(translation = listOf(
                            values[offset], values[offset + 1], values[offset + 2]
                        ))
                    }
                    maxFrame = max(maxFrame, frame)
                }
            }
            val keys = keyMap.values.sortedWith(compareBy<AstraKeyframe> { it.boneName }.thenBy { it.frame })
            if (keys.isNotEmpty()) {
                result.add(AstraAnimationClip(
                    name = animation.optString("name").ifBlank { "Imported Animation ${animationIndex + 1}" },
                    durationFrames = maxFrame.coerceAtLeast(1),
                    framesPerSecond = 24,
                    loop = true,
                    keyframes = keys
                ))
            }
        }
        return result
    }

    private fun readBounded(input: InputStream, limit: Int): ByteArray {
        val output = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(64 * 1024)
        var total = 0
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            total += count
            require(total <= limit) { "GLB melebihi batas impor ${limit / (1024 * 1024)} MB." }
            output.write(buffer, 0, count)
        }
        return output.toByteArray()
    }

    private fun readFloatAccessor(
        index: Int,
        accessors: JSONArray,
        views: JSONArray,
        bin: ByteArray
    ): FloatArray {
        val accessor = getAccessor(index, accessors)
        require(accessor.count in 1..MAX_ACCESSOR_ELEMENTS) { "Accessor GLB melampaui batas ukuran." }
        val view = views.getJSONObject(accessor.view)
        val componentSize = componentSize(accessor.componentType)
        val packedSize = componentSize * accessor.components
        val stride = view.optInt("byteStride", packedSize)
        require(stride >= packedSize) { "Byte stride accessor GLB tidak valid." }
        val startLong = view.optInt("byteOffset", 0).toLong() + accessor.byteOffset
        val requiredBytes = (accessor.count - 1L) * stride.toLong() + packedSize
        require(startLong >= 0L && requiredBytes >= 0L && startLong + requiredBytes <= bin.size.toLong()) {
            "Rentang accessor GLB berada di luar chunk BIN."
        }
        val start = startLong.toInt()
        val result = FloatArray(accessor.count * accessor.components)
        val data = ByteBuffer.wrap(bin).order(ByteOrder.LITTLE_ENDIAN)
        var outputIndex = 0
        for (element in 0 until accessor.count) {
            var position = start + element * stride
            for (component in 0 until accessor.components) {
                val value = when (accessor.componentType) {
                    5126 -> data.getFloat(position)
                    5120 -> data.get(position).toFloat()
                    5122 -> data.getShort(position).toFloat()
                    5123 -> data.getShort(position).toInt().and(0xFFFF).toFloat()
                    5121 -> data.get(position).toInt().and(0xFF).toFloat()
                    5125 -> data.getInt(position).toLong().and(0xFFFFFFFFL).toFloat()
                    else -> error("Accessor componentType tidak didukung: ${accessor.componentType}")
                }
                result[outputIndex++] = if (accessor.normalized) {
                    when (accessor.componentType) {
                        5120 -> (value / 127f).coerceAtLeast(-1f)
                        5121 -> value / 255f
                        5122 -> (value / 32767f).coerceAtLeast(-1f)
                        5123 -> value / 65535f
                        else -> value
                    }
                } else value
                position += componentSize
            }
        }
        return result
    }

    private fun readIntegerAccessor(
        index: Int,
        accessors: JSONArray,
        views: JSONArray,
        bin: ByteArray
    ): IntArray {
        val accessor = getAccessor(index, accessors)
        require(accessor.count in 1..MAX_ACCESSOR_ELEMENTS) { "Accessor GLB melampaui batas ukuran." }
        val view = views.getJSONObject(accessor.view)
        val componentSize = componentSize(accessor.componentType)
        val packedSize = componentSize * accessor.components
        val stride = view.optInt("byteStride", packedSize)
        require(stride >= packedSize) { "Byte stride accessor integer GLB tidak valid." }
        val startLong = view.optInt("byteOffset", 0).toLong() + accessor.byteOffset
        val requiredBytes = (accessor.count - 1L) * stride.toLong() + packedSize
        require(startLong >= 0L && requiredBytes >= 0L && startLong + requiredBytes <= bin.size.toLong()) {
            "Rentang accessor integer GLB berada di luar chunk BIN."
        }
        val start = startLong.toInt()
        val result = IntArray(accessor.count * accessor.components)
        val data = ByteBuffer.wrap(bin).order(ByteOrder.LITTLE_ENDIAN)
        var out = 0
        for (element in 0 until accessor.count) {
            var position = start + element * stride
            for (component in 0 until accessor.components) {
                result[out++] = when (accessor.componentType) {
                    5121 -> data.get(position).toInt().and(0xFF)
                    5123 -> data.getShort(position).toInt().and(0xFFFF)
                    5125 -> data.getInt(position)
                    else -> error("Accessor integer tidak didukung: ${accessor.componentType}")
                }
                position += componentSize
            }
        }
        return result
    }

    private fun getAccessor(index: Int, accessors: JSONArray): Accessor {
        val json = accessors.getJSONObject(index)
        val type = json.optString("type")
        val components = when (type) {
            "SCALAR" -> 1
            "VEC2" -> 2
            "VEC3" -> 3
            "VEC4" -> 4
            "MAT4" -> 16
            else -> error("Accessor type tidak didukung: $type")
        }
        return Accessor(
            view = json.getInt("bufferView"),
            byteOffset = json.optInt("byteOffset", 0),
            componentType = json.getInt("componentType"),
            count = json.getInt("count"),
            components = components,
            normalized = json.optBoolean("normalized", false)
        )
    }

    private const val MAX_IMPORTED_BONES = 24

    private const val MAX_GLB_BYTES = 128 * 1024 * 1024
    private const val MAX_ACCESSOR_ELEMENTS = 1_000_000
    private const val MAX_IMPORTED_TRIANGLE_VERTICES = 180_000

    private fun componentSize(type: Int): Int = when (type) {
        5120, 5121 -> 1
        5122, 5123 -> 2
        5125, 5126 -> 4
        else -> error("Component type tidak didukung: $type")
    }

    private fun computeNormal(positions: FloatArray, a: Int, b: Int, c: Int): FloatArray {
        val ax = positions[b * 3] - positions[a * 3]
        val ay = positions[b * 3 + 1] - positions[a * 3 + 1]
        val az = positions[b * 3 + 2] - positions[a * 3 + 2]
        val bx = positions[c * 3] - positions[a * 3]
        val by = positions[c * 3 + 1] - positions[a * 3 + 1]
        val bz = positions[c * 3 + 2] - positions[a * 3 + 2]
        val nx = ay * bz - az * by
        val ny = az * bx - ax * bz
        val nz = ax * by - ay * bx
        val length = kotlin.math.sqrt(nx * nx + ny * ny + nz * nz).coerceAtLeast(0.00001f)
        return floatArrayOf(nx / length, ny / length, nz / length)
    }

    private fun vec3(node: JSONObject, key: String, default: List<Float>): List<Float> {
        val array = node.optJSONArray(key) ?: return default
        return List(3) { array.optDouble(it, default[it].toDouble()).toFloat() }
    }

    private fun readFloatArray(array: JSONArray?, default: List<Float>): List<Float> {
        if (array == null) return default
        return List(default.size) { array.optDouble(it, default[it].toDouble()).toFloat() }
    }

    private fun quaternionToEuler(array: JSONArray?): List<Float> {
        if (array == null || array.length() < 4) return listOf(0f, 0f, 0f)
        return quaternionToEuler(floatArrayOf(
            array.optDouble(0).toFloat(),
            array.optDouble(1).toFloat(),
            array.optDouble(2).toFloat(),
            array.optDouble(3).toFloat()
        ))
    }

    private fun quaternionToEuler(q: FloatArray): List<Float> {
        val x = q[0]; val y = q[1]; val z = q[2]; val w = q[3]
        val sinX = 2f * (w * x + y * z)
        val cosX = 1f - 2f * (x * x + y * y)
        val sinY = 2f * (w * y - z * x)
        val sinZ = 2f * (w * z + x * y)
        val cosZ = 1f - 2f * (y * y + z * z)
        val rx = atan2(sinX, cosX)
        val ry = if (kotlin.math.abs(sinY) >= 1f) {
            kotlin.math.sign(sinY) * (Math.PI.toFloat() / 2f)
        } else asin(sinY)
        val rz = atan2(sinZ, cosZ)
        val degrees = 180f / Math.PI.toFloat()
        return listOf(rx * degrees, ry * degrees, rz * degrees)
    }
}
