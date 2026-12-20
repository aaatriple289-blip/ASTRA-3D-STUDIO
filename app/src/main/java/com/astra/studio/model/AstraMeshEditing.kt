package com.astra.studio.model

import kotlin.math.sqrt

/**
 * Small, deterministic mesh operations for mobile sculpt/blockout workflows.
 * Vertices use an interleaved position(3)+normal(3) triangle-list layout.
 */
object AstraMeshEditing {
    private data class Key(val x: Int, val y: Int, val z: Int)

    fun inflate(vertices: List<Float>, amount: Float): List<Float> {
        requireMesh(vertices)
        val output = vertices.toFloatArray()
        var i = 0
        while (i < output.size) {
            output[i] += output[i + 3] * amount
            output[i + 1] += output[i + 4] * amount
            output[i + 2] += output[i + 5] * amount
            i += 6
        }
        return recalculateNormals(output).toList()
    }

    /**
     * Localized sculpt dab in mesh-local coordinates.
     * The input is a triangle list; coincident corners move together.
     */
    fun sculptBrush(
        vertices: List<Float>,
        center: List<Float>,
        radius: Float,
        strength: Float,
        mode: String
    ): List<Float> {
        requireMesh(vertices)
        require(center.size >= 3 && center.take(3).all { it.isFinite() }) {
            "Titik brush tidak valid."
        }
        require(radius.isFinite() && radius > 0.001f) { "Radius brush harus lebih besar dari nol." }
        require(strength.isFinite()) { "Strength brush tidak valid." }

        val data = vertices.toFloatArray()
        val neighbors = HashMap<Key, MutableSet<Key>>()
        val positions = HashMap<Key, FloatArray>()
        val normals = HashMap<Key, FloatArray>()
        val expandedKeys = ArrayList<Key>(data.size / 6)

        fun keyAt(offset: Int): Key {
            val key = Key(
                (data[offset] * 10000f).toInt(),
                (data[offset + 1] * 10000f).toInt(),
                (data[offset + 2] * 10000f).toInt()
            )
            positions.putIfAbsent(key, floatArrayOf(data[offset], data[offset + 1], data[offset + 2]))
            val n = normals.getOrPut(key) { FloatArray(3) }
            n[0] += data[offset + 3]
            n[1] += data[offset + 4]
            n[2] += data[offset + 5]
            return key
        }

        var offset = 0
        while (offset < data.size) {
            val a = keyAt(offset)
            val b = keyAt(offset + 6)
            val c = keyAt(offset + 12)
            expandedKeys.add(a)
            expandedKeys.add(b)
            expandedKeys.add(c)
            neighbors.getOrPut(a) { linkedSetOf() }.addAll(listOf(b, c))
            neighbors.getOrPut(b) { linkedSetOf() }.addAll(listOf(a, c))
            neighbors.getOrPut(c) { linkedSetOf() }.addAll(listOf(a, b))
            offset += 18
        }

        normals.forEach { (_, n) ->
            val length = sqrt(n[0] * n[0] + n[1] * n[1] + n[2] * n[2]).coerceAtLeast(0.00001f)
            n[0] /= length
            n[1] /= length
            n[2] /= length
        }

        val centerX = center[0]
        val centerY = center[1]
        val centerZ = center[2]
        val brushRadius = radius.coerceIn(0.001f, 100f)
        val amount = strength.coerceIn(-1f, 1f)
        val newPositions = HashMap<Key, FloatArray>()
        val modeName = mode.uppercase()

        positions.forEach { (key, position) ->
            val dx = position[0] - centerX
            val dy = position[1] - centerY
            val dz = position[2] - centerZ
            val distance = sqrt(dx * dx + dy * dy + dz * dz)
            if (distance >= brushRadius) {
                newPositions[key] = position
                return@forEach
            }

            val normalizedDistance = (distance / brushRadius).coerceIn(0f, 1f)
            val linearFalloff = 1f - normalizedDistance
            val falloff = linearFalloff * linearFalloff * (3f - 2f * linearFalloff)
            val influence = amount * falloff
            val updated = position.copyOf()

            when (modeName) {
                "INFLATE", "DEFLATE" -> {
                    val normal = normals.getValue(key)
                    val direction = if (modeName == "DEFLATE") -1f else 1f
                    updated[0] += normal[0] * influence * direction
                    updated[1] += normal[1] * influence * direction
                    updated[2] += normal[2] * influence * direction
                }
                "PINCH" -> {
                    val directionLength = distance.coerceAtLeast(0.00001f)
                    updated[0] -= (dx / directionLength) * influence
                    updated[1] -= (dy / directionLength) * influence
                    updated[2] -= (dz / directionLength) * influence
                }
                "SMOOTH" -> {
                    val adjacent = neighbors[key].orEmpty()
                    if (adjacent.isNotEmpty()) {
                        var ax = 0f
                        var ay = 0f
                        var az = 0f
                        var count = 0
                        adjacent.forEach { neighbor ->
                            val p = positions[neighbor]
                            if (p != null) {
                                ax += p[0]
                                ay += p[1]
                                az += p[2]
                                count++
                            }
                        }
                        if (count > 0) {
                            val blend = influence.coerceIn(0f, 1f)
                            updated[0] = position[0] * (1f - blend) + (ax / count) * blend
                            updated[1] = position[1] * (1f - blend) + (ay / count) * blend
                            updated[2] = position[2] * (1f - blend) + (az / count) * blend
                        }
                    }
                }
                else -> error("Brush sculpt tidak dikenal: $mode")
            }
            newPositions[key] = updated
        }

        val output = data.copyOf()
        for (vertex in expandedKeys.indices) {
            val key = expandedKeys[vertex]
            val position = newPositions[key] ?: continue
            val base = vertex * 6
            output[base] = position[0]
            output[base + 1] = position[1]
            output[base + 2] = position[2]
        }
        return recalculateNormals(output).toList()
    }

    fun smooth(vertices: List<Float>, amount: Float = 0.25f): List<Float> {
        requireMesh(vertices)
        val data = vertices.toFloatArray()
        val neighbors = HashMap<Key, MutableSet<Key>>()
        val positions = HashMap<Key, FloatArray>()

        fun keyAt(index: Int): Key {
            val key = Key(
                (data[index] * 10000f).toInt(),
                (data[index + 1] * 10000f).toInt(),
                (data[index + 2] * 10000f).toInt()
            )
            positions.putIfAbsent(key, floatArrayOf(data[index], data[index + 1], data[index + 2]))
            return key
        }

        var tri = 0
        while (tri < data.size) {
            val a = keyAt(tri)
            val b = keyAt(tri + 6)
            val c = keyAt(tri + 12)
            neighbors.getOrPut(a) { linkedSetOf() }.addAll(listOf(b, c))
            neighbors.getOrPut(b) { linkedSetOf() }.addAll(listOf(a, c))
            neighbors.getOrPut(c) { linkedSetOf() }.addAll(listOf(a, b))
            tri += 18
        }

        val output = data.copyOf()
        var i = 0
        while (i < data.size) {
            val key = keyAt(i)
            val adjacent = neighbors[key].orEmpty()
            if (adjacent.isNotEmpty()) {
                var ax = 0f; var ay = 0f; var az = 0f
                adjacent.forEach { neighbor ->
                    val p = positions.getValue(neighbor)
                    ax += p[0]; ay += p[1]; az += p[2]
                }
                val count = adjacent.size.toFloat()
                val blend = amount.coerceIn(0f, 1f)
                output[i] = data[i] * (1f - blend) + (ax / count) * blend
                output[i + 1] = data[i + 1] * (1f - blend) + (ay / count) * blend
                output[i + 2] = data[i + 2] * (1f - blend) + (az / count) * blend
            }
            i += 6
        }
        return recalculateNormals(output).toList()
    }

    fun subdivide(vertices: List<Float>, maximumVertices: Int = 100000): List<Float> {
        requireMesh(vertices)
        val currentCount = vertices.size / 6
        require(currentCount * 4 <= maximumVertices) {
            "Subdivision dibatasi pada $maximumVertices vertex untuk menjaga RAM perangkat."
        }
        val source = vertices.toFloatArray()
        val output = FloatArray(source.size * 4)
        var cursor = 0

        fun midpoint(a: Int, b: Int): FloatArray = floatArrayOf(
            (source[a] + source[b]) * 0.5f,
            (source[a + 1] + source[b + 1]) * 0.5f,
            (source[a + 2] + source[b + 2]) * 0.5f,
            (source[a + 3] + source[b + 3]) * 0.5f,
            (source[a + 4] + source[b + 4]) * 0.5f,
            (source[a + 5] + source[b + 5]) * 0.5f
        )

        fun writeVertex(value: FloatArray) {
            for (component in 0 until 6) output[cursor++] = value[component]
        }
        fun writeTriangle(a: FloatArray, b: FloatArray, c: FloatArray) {
            writeVertex(a); writeVertex(b); writeVertex(c)
        }

        var i = 0
        while (i < source.size) {
            val a = source.copyOfRange(i, i + 6)
            val b = source.copyOfRange(i + 6, i + 12)
            val c = source.copyOfRange(i + 12, i + 18)
            val ab = midpoint(i, i + 6)
            val bc = midpoint(i + 6, i + 12)
            val ca = midpoint(i + 12, i)
            writeTriangle(a, ab, ca)
            writeTriangle(ab, b, bc)
            writeTriangle(ca, bc, c)
            writeTriangle(ab, bc, ca)
            i += 18
        }
        return recalculateNormals(output).toList()
    }

    private fun recalculateNormals(data: FloatArray): FloatArray {
        val sums = HashMap<Key, FloatArray>()
        fun keyAt(i: Int) = Key(
            (data[i] * 10000f).toInt(),
            (data[i + 1] * 10000f).toInt(),
            (data[i + 2] * 10000f).toInt()
        )
        var i = 0
        while (i < data.size) {
            val ax = data[i + 6] - data[i]
            val ay = data[i + 7] - data[i + 1]
            val az = data[i + 8] - data[i + 2]
            val bx = data[i + 12] - data[i]
            val by = data[i + 13] - data[i + 1]
            val bz = data[i + 14] - data[i + 2]
            val nx = ay * bz - az * by
            val ny = az * bx - ax * bz
            val nz = ax * by - ay * bx
            for (offset in listOf(i, i + 6, i + 12)) {
                val sum = sums.getOrPut(keyAt(offset)) { FloatArray(3) }
                sum[0] += nx; sum[1] += ny; sum[2] += nz
            }
            i += 18
        }
        val output = data.copyOf()
        i = 0
        while (i < output.size) {
            val sum = sums[keyAt(i)] ?: floatArrayOf(0f, 1f, 0f)
            val length = sqrt(sum[0] * sum[0] + sum[1] * sum[1] + sum[2] * sum[2]).coerceAtLeast(0.00001f)
            output[i + 3] = sum[0] / length
            output[i + 4] = sum[1] / length
            output[i + 5] = sum[2] / length
            i += 6
        }
        return output
    }

    private fun requireMesh(vertices: List<Float>) {
        require(vertices.size >= 18 && vertices.size % 18 == 0) {
            "Mesh harus berisi triangle list dengan format position+normal."
        }
    }
}
