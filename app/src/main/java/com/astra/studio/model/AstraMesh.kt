package com.astra.studio.model
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

data class MeshData(val vertices: FloatArray) { val vertexCount: Int get() = vertices.size / 6 }

object AstraMeshFactory {
    fun create(kind: String): MeshData = when (kind.uppercase()) {
        "PLANE" -> plane()
        "SPHERE" -> sphere()
        "CYLINDER" -> cylinder()
        else -> cube()
    }

    private class Builder {
        private val values = ArrayList<Float>()
        fun vertex(p: FloatArray, n: FloatArray) {
            values.add(p[0]); values.add(p[1]); values.add(p[2])
            values.add(n[0]); values.add(n[1]); values.add(n[2])
        }
        fun triangle(a: FloatArray, b: FloatArray, c: FloatArray, n: FloatArray) {
            vertex(a, n); vertex(b, n); vertex(c, n)
        }
        fun quad(a: FloatArray, b: FloatArray, c: FloatArray, d: FloatArray, n: FloatArray) {
            triangle(a, b, c, n); triangle(a, c, d, n)
        }
        fun build() = MeshData(values.toFloatArray())
    }

    private fun cube(): MeshData {
        val b = Builder()
        b.quad(floatArrayOf(-1f,-1f,1f), floatArrayOf(1f,-1f,1f), floatArrayOf(1f,1f,1f), floatArrayOf(-1f,1f,1f), floatArrayOf(0f,0f,1f))
        b.quad(floatArrayOf(1f,-1f,-1f), floatArrayOf(-1f,-1f,-1f), floatArrayOf(-1f,1f,-1f), floatArrayOf(1f,1f,-1f), floatArrayOf(0f,0f,-1f))
        b.quad(floatArrayOf(-1f,-1f,-1f), floatArrayOf(-1f,-1f,1f), floatArrayOf(-1f,1f,1f), floatArrayOf(-1f,1f,-1f), floatArrayOf(-1f,0f,0f))
        b.quad(floatArrayOf(1f,-1f,1f), floatArrayOf(1f,-1f,-1f), floatArrayOf(1f,1f,-1f), floatArrayOf(1f,1f,1f), floatArrayOf(1f,0f,0f))
        b.quad(floatArrayOf(-1f,1f,1f), floatArrayOf(1f,1f,1f), floatArrayOf(1f,1f,-1f), floatArrayOf(-1f,1f,-1f), floatArrayOf(0f,1f,0f))
        b.quad(floatArrayOf(-1f,-1f,-1f), floatArrayOf(1f,-1f,-1f), floatArrayOf(1f,-1f,1f), floatArrayOf(-1f,-1f,1f), floatArrayOf(0f,-1f,0f))
        return b.build()
    }

    private fun plane(): MeshData {
        val b = Builder()
        b.quad(floatArrayOf(-1f,0f,-1f), floatArrayOf(-1f,0f,1f), floatArrayOf(1f,0f,1f), floatArrayOf(1f,0f,-1f), floatArrayOf(0f,1f,0f))
        return b.build()
    }

    private fun sphere(): MeshData {
        val b = Builder()
        val stacks = 16
        val slices = 24
        fun point(stack: Int, slice: Int): FloatArray {
            val phi = -PI / 2.0 + PI * stack / stacks
            val theta = 2.0 * PI * slice / slices
            val cp = cos(phi)
            return floatArrayOf((cp * cos(theta)).toFloat(), sin(phi).toFloat(), (cp * sin(theta)).toFloat())
        }
        for (i in 0 until stacks) for (j in 0 until slices) {
            val p00 = point(i, j); val p01 = point(i, j + 1)
            val p10 = point(i + 1, j); val p11 = point(i + 1, j + 1)
            b.triangle(p00, p10, p11, p00)
            b.triangle(p00, p11, p01, p00)
        }
        return b.build()
    }

    private fun cylinder(): MeshData {
        val b = Builder()
        val segments = 32
        for (i in 0 until segments) {
            val a = 2.0 * PI * i / segments
            val c = 2.0 * PI * (i + 1) / segments
            val x0 = cos(a).toFloat(); val z0 = sin(a).toFloat()
            val x1 = cos(c).toFloat(); val z1 = sin(c).toFloat()
            b.triangle(floatArrayOf(x0,-1f,z0), floatArrayOf(x0,1f,z0), floatArrayOf(x1,1f,z1), floatArrayOf(x0,0f,z0))
            b.triangle(floatArrayOf(x0,-1f,z0), floatArrayOf(x1,1f,z1), floatArrayOf(x1,-1f,z1), floatArrayOf(x1,0f,z1))
            b.triangle(floatArrayOf(0f,1f,0f), floatArrayOf(x1,1f,z1), floatArrayOf(x0,1f,z0), floatArrayOf(0f,1f,0f))
            b.triangle(floatArrayOf(0f,-1f,0f), floatArrayOf(x0,-1f,z0), floatArrayOf(x1,-1f,z1), floatArrayOf(0f,-1f,0f))
        }
        return b.build()
    }
}
