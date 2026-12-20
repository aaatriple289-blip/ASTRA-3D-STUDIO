package com.astra.studio.export
import com.astra.studio.model.AstraMeshFactory
import com.astra.studio.model.AstraObject
import org.json.JSONArray
import org.json.JSONObject
import java.io.OutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.cos
import kotlin.math.sin

object GltfExporter {
    private data class Part(
        val obj: AstraObject, val positionOffset: Int, val indexOffset: Int,
        val count: Int, val min: FloatArray, val max: FloatArray
    )

    fun write(objects: List<AstraObject>, output: OutputStream) {
        val capacity = objects.sumOf { AstraMeshFactory.create(it.kind).vertexCount * 14 + 12 }.coerceAtLeast(4)
        val binary = ByteBuffer.allocate(capacity).order(ByteOrder.LITTLE_ENDIAN)
        val parts = ArrayList<Part>()
        objects.forEach { obj ->
            while (binary.position() % 4 != 0) binary.put(0)
            val data = AstraMeshFactory.create(obj.kind).vertices
            val count = data.size / 6
            val posOffset = binary.position()
            val min = floatArrayOf(Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY)
            val max = floatArrayOf(Float.NEGATIVE_INFINITY, Float.NEGATIVE_INFINITY, Float.NEGATIVE_INFINITY)
            for (i in 0 until count) {
                val x = data[i * 6]; val y = data[i * 6 + 1]; val z = data[i * 6 + 2]
                binary.putFloat(x); binary.putFloat(y); binary.putFloat(z)
                min[0] = minOf(min[0], x); min[1] = minOf(min[1], y); min[2] = minOf(min[2], z)
                max[0] = maxOf(max[0], x); max[1] = maxOf(max[1], y); max[2] = maxOf(max[2], z)
            }
            while (binary.position() % 4 != 0) binary.put(0)
            val indexOffset = binary.position()
            for (i in 0 until count) binary.putShort(i.toShort())
            parts.add(Part(obj, posOffset, indexOffset, count, min, max))
        }

        val nodes = JSONArray()
        val meshes = JSONArray()
        val materials = JSONArray()
        val views = JSONArray()
        val accessors = JSONArray()
        val sceneNodes = JSONArray()

        parts.forEachIndexed { i, part ->
            views.put(JSONObject().put("buffer", 0).put("byteOffset", part.positionOffset)
                .put("byteLength", part.count * 12).put("target", 34962))
            views.put(JSONObject().put("buffer", 0).put("byteOffset", part.indexOffset)
                .put("byteLength", part.count * 2).put("target", 34963))
            accessors.put(JSONObject().put("bufferView", i * 2).put("componentType", 5126)
                .put("count", part.count).put("type", "VEC3")
                .put("min", JSONArray(part.min.toList())).put("max", JSONArray(part.max.toList())))
            accessors.put(JSONObject().put("bufferView", i * 2 + 1).put("componentType", 5123)
                .put("count", part.count).put("type", "SCALAR"))
            val c = part.obj.color
            materials.put(JSONObject().put("name", part.obj.name).put("pbrMetallicRoughness",
                JSONObject().put("baseColorFactor", JSONArray(listOf(
                    c.getOrElse(0) { 0.7f }, c.getOrElse(1) { 0.7f },
                    c.getOrElse(2) { 0.7f }, c.getOrElse(3) { 1f }
                ))).put("metallicFactor", 0.0).put("roughnessFactor", 0.65)))
            meshes.put(JSONObject().put("name", part.obj.name).put("primitives",
                JSONArray().put(JSONObject().put("attributes", JSONObject().put("POSITION", i * 2))
                    .put("indices", i * 2 + 1).put("material", i))))
            val e = part.obj.rotation
            val hx = e.getOrElse(0) { 0f } * Math.PI / 360.0
            val hy = e.getOrElse(1) { 0f } * Math.PI / 360.0
            val hz = e.getOrElse(2) { 0f } * Math.PI / 360.0
            val sx = sin(hx); val cx = cos(hx)
            val sy = sin(hy); val cy = cos(hy)
            val sz = sin(hz); val cz = cos(hz)
            val qx = (sx * cy * cz - cx * sy * sz).toFloat()
            val qy = (cx * sy * cz + sx * cy * sz).toFloat()
            val qz = (cx * cy * sz - sx * sy * cz).toFloat()
            val qw = (cx * cy * cz + sx * sy * sz).toFloat()
            nodes.put(JSONObject().put("name", part.obj.name).put("mesh", i)
                .put("translation", JSONArray(part.obj.position))
                .put("rotation", JSONArray(listOf(qx, qy, qz, qw)))
                .put("scale", JSONArray(part.obj.scale)))
            sceneNodes.put(i)
        }

        val json = JSONObject()
            .put("asset", JSONObject().put("version", "2.0").put("generator", "ASTRA 3D STUDIO"))
            .put("scene", 0)
            .put("scenes", JSONArray().put(JSONObject().put("nodes", sceneNodes)))
            .put("nodes", nodes).put("meshes", meshes).put("materials", materials)
            .put("bufferViews", views).put("accessors", accessors)
            .put("buffers", JSONArray().put(JSONObject().put("byteLength", binary.position())))

        val jsonBytes = json.toString().toByteArray(Charsets.UTF_8)
        val jsonSize = (jsonBytes.size + 3) and -4
        val binSize = (binary.position() + 3) and -4
        val total = 12 + 8 + jsonSize + 8 + binSize
        val glb = ByteBuffer.allocate(total).order(ByteOrder.LITTLE_ENDIAN)
        glb.putInt(0x46546C67); glb.putInt(2); glb.putInt(total)
        glb.putInt(jsonSize); glb.putInt(0x4E4F534A)
        glb.put(jsonBytes)
        repeat(jsonSize - jsonBytes.size) { glb.put(0x20) }
        glb.putInt(binSize); glb.putInt(0x004E4942)
        binary.flip(); glb.put(binary)
        repeat(binSize - binary.limit()) { glb.put(0) }
        output.write(glb.array())
        output.flush()
    }
}
