package com.astra.studio.model

import kotlin.math.PI
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Lightweight per-triangle UV projection and transform utilities.
 * Mesh input is an expanded triangle list with position(3)+normal(3).
 */
object AstraUVMapping {
    fun generate(vertices: List<Float>, projection: String = "PLANAR"): List<Float> {
        require(vertices.size >= 18 && vertices.size % 18 == 0) {
            "UV mapping membutuhkan mesh triangle list."
        }

        val vertexCount = vertices.size / 6
        val min = FloatArray(3) { Float.POSITIVE_INFINITY }
        val max = FloatArray(3) { Float.NEGATIVE_INFINITY }
        val center = FloatArray(3)
        for (vertex in 0 until vertexCount) {
            val offset = vertex * 6
            for (axis in 0..2) {
                val value = vertices[offset + axis]
                min[axis] = minOf(min[axis], value)
                max[axis] = maxOf(max[axis], value)
            }
        }
        for (axis in 0..2) center[axis] = (min[axis] + max[axis]) * 0.5f
        val extent = FloatArray(3) { axis -> (max[axis] - min[axis]).coerceAtLeast(0.00001f) }

        val planarAxes = when {
            extent[0] <= extent[1] && extent[0] <= extent[2] -> 1 to 2
            extent[1] <= extent[0] && extent[1] <= extent[2] -> 0 to 2
            else -> 0 to 1
        }
        val mode = projection.uppercase()
        require(mode == "PLANAR" || mode == "CYLINDRICAL" || mode == "SPHERICAL") {
            "Projection UV tidak didukung: $projection"
        }

        val output = FloatArray(vertexCount * 2)
        var vertex = 0
        while (vertex < vertexCount) {
            val triangle = ArrayList<FloatArray>(3)
            for (corner in 0..2) {
                val offset = (vertex + corner) * 6
                val x = vertices[offset]
                val y = vertices[offset + 1]
                val z = vertices[offset + 2]
                val uv = when (mode) {
                    "PLANAR" -> floatArrayOf(
                        ((vertices[offset + planarAxes.first] - min[planarAxes.first]) / extent[planarAxes.first]).coerceIn(0f, 1f),
                        ((vertices[offset + planarAxes.second] - min[planarAxes.second]) / extent[planarAxes.second]).coerceIn(0f, 1f)
                    )
                    "CYLINDRICAL" -> {
                        val angle = atan2(z - center[2], x - center[0])
                        floatArrayOf(
                            angle / (2f * PI.toFloat()) + 0.5f,
                            ((y - min[1]) / extent[1]).coerceIn(0f, 1f)
                        )
                    }
                    else -> {
                        val dx = x - center[0]
                        val dy = y - center[1]
                        val dz = z - center[2]
                        val length = sqrt(dx * dx + dy * dy + dz * dz).coerceAtLeast(0.00001f)
                        val longitude = atan2(dz, dx)
                        val latitude = asin((dy / length).coerceIn(-1f, 1f))
                        floatArrayOf(
                            longitude / (2f * PI.toFloat()) + 0.5f,
                            latitude / PI.toFloat() + 0.5f
                        )
                    }
                }
                triangle.add(uv)
            }

            if (mode != "PLANAR") {
                val us = triangle.map { it[0] }
                if ((us.maxOrNull() ?: 0f) - (us.minOrNull() ?: 0f) > 0.5f) {
                    triangle.forEach { uv -> if (uv[0] < 0.5f) uv[0] += 1f }
                }
            }

            for (corner in 0..2) {
                val target = (vertex + corner) * 2
                output[target] = triangle[corner][0]
                output[target + 1] = triangle[corner][1]
            }
            vertex += 3
        }
        return output.toList()
    }

    fun translate(uvs: List<Float>, deltaU: Float, deltaV: Float): List<Float> {
        requireValid(uvs)
        return uvs.mapIndexed { index, value ->
            value + if (index % 2 == 0) deltaU else deltaV
        }
    }

    fun scale(uvs: List<Float>, scaleU: Float, scaleV: Float): List<Float> {
        requireValid(uvs)
        val centerU = uvs.filterIndexed { index, _ -> index % 2 == 0 }.average().toFloat()
        val centerV = uvs.filterIndexed { index, _ -> index % 2 == 1 }.average().toFloat()
        return uvs.mapIndexed { index, value ->
            if (index % 2 == 0) centerU + (value - centerU) * scaleU
            else centerV + (value - centerV) * scaleV
        }
    }

    fun rotate(uvs: List<Float>, degrees: Float): List<Float> {
        requireValid(uvs)
        val centerU = uvs.filterIndexed { index, _ -> index % 2 == 0 }.average().toFloat()
        val centerV = uvs.filterIndexed { index, _ -> index % 2 == 1 }.average().toFloat()
        val radians = degrees * PI.toFloat() / 180f
        val c = cos(radians)
        val s = sin(radians)
        val result = uvs.toMutableList()
        var i = 0
        while (i < result.size) {
            val x = uvs[i] - centerU
            val y = uvs[i + 1] - centerV
            result[i] = centerU + x * c - y * s
            result[i + 1] = centerV + x * s + y * c
            i += 2
        }
        return result
    }

    private fun requireValid(uvs: List<Float>) {
        require(uvs.isNotEmpty() && uvs.size % 2 == 0 && uvs.all { it.isFinite() }) {
            "UV coordinates tidak valid."
        }
    }
}
