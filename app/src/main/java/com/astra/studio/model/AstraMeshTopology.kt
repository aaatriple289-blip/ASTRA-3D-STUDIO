package com.astra.studio.model

import kotlin.math.cos
import kotlin.math.roundToLong
import kotlin.math.sin

data class AstraTopologySummary(
    val vertices: Int,
    val edges: Int,
    val faces: Int
)

object AstraMeshTopology {
    private data class PositionKey(val x: Long, val y: Long, val z: Long)
    private data class EdgeKey(val a: Int, val b: Int)
    private data class Topology(
        val expandedToUnique: IntArray,
        val uniquePositions: List<FloatArray>,
        val edges: List<EdgeKey>,
        val faces: List<IntArray>
    )

    fun summary(vertices: List<Float>): AstraTopologySummary {
        val topology = build(vertices)
        return AstraTopologySummary(
            vertices = topology.uniquePositions.size,
            edges = topology.edges.size,
            faces = topology.faces.size
        )
    }

    /**
     * Applies a transform to a selected vertex, edge or triangular face.
     * The expanded triangle-list representation is retained for the renderer,
     * while coincident corners are treated as one editable logical vertex.
     */
    fun transformComponent(
        vertices: List<Float>,
        selectionMode: String,
        componentIndex: Int,
        transformMode: String,
        axis: Int,
        amount: Float
    ): List<Float> {
        require(axis in 0..2) { "Axis harus X, Y atau Z." }
        require(vertices.size >= 18 && vertices.size % 18 == 0) {
            "Mesh harus berupa triangle list position+normal."
        }
        val topology = build(vertices)
        val selected = selectedVertices(topology, selectionMode, componentIndex)
        require(selected.isNotEmpty()) { "Komponen mesh tidak ditemukan." }

        val pivot = FloatArray(3)
        selected.forEach { vertex ->
            val position = topology.uniquePositions[vertex]
            for (i in 0..2) pivot[i] += position[i]
        }
        for (i in 0..2) pivot[i] /= selected.size.toFloat()

        val output = vertices.toFloatArray()
        for (expandedIndex in topology.expandedToUnique.indices) {
            if (topology.expandedToUnique[expandedIndex] !in selected) continue
            val offset = expandedIndex * 6
            val x = output[offset]
            val y = output[offset + 1]
            val z = output[offset + 2]
            when (transformMode.uppercase()) {
                "MOVE" -> {
                    if (axis == 0) output[offset] = x + amount
                    if (axis == 1) output[offset + 1] = y + amount
                    if (axis == 2) output[offset + 2] = z + amount
                }
                "SCALE" -> {
                    val factor = amount.coerceIn(0.01f, 100f)
                    output[offset] = pivot[0] + (x - pivot[0]) * if (axis == 0) factor else 1f
                    output[offset + 1] = pivot[1] + (y - pivot[1]) * if (axis == 1) factor else 1f
                    output[offset + 2] = pivot[2] + (z - pivot[2]) * if (axis == 2) factor else 1f
                }
                "ROTATE" -> {
                    val radians = Math.toRadians(amount.toDouble())
                    val c = cos(radians).toFloat()
                    val s = sin(radians).toFloat()
                    val dx = x - pivot[0]
                    val dy = y - pivot[1]
                    val dz = z - pivot[2]
                    when (axis) {
                        0 -> {
                            output[offset + 1] = pivot[1] + dy * c - dz * s
                            output[offset + 2] = pivot[2] + dy * s + dz * c
                        }
                        1 -> {
                            output[offset] = pivot[0] + dx * c + dz * s
                            output[offset + 2] = pivot[2] - dx * s + dz * c
                        }
                        2 -> {
                            output[offset] = pivot[0] + dx * c - dy * s
                            output[offset + 1] = pivot[1] + dx * s + dy * c
                        }
                    }
                }
                else -> error("Transform komponen tidak didukung: $transformMode")
            }
        }
        return AstraMeshEditing.inflate(output.toList(), 0f)
    }

    /**
     * Maps a ray-hit triangle to the nearest editable vertex or edge.
     * triangleWorldPoints and hitWorldPoint are in the same world-space coordinate system.
     */
    fun componentIndexForTriangle(
        vertices: List<Float>,
        selectionMode: String,
        triangleIndex: Int,
        triangleWorldPoints: List<FloatArray>,
        hitWorldPoint: FloatArray
    ): Int {
        val topology = build(vertices)
        require(triangleIndex in topology.faces.indices) { "Triangle index di luar rentang." }
        require(triangleWorldPoints.size == 3 && hitWorldPoint.size >= 3) {
            "Data posisi hasil picking tidak lengkap."
        }
        if (selectionMode.equals("FACE", ignoreCase = true)) return triangleIndex

        val expandedBase = triangleIndex * 3
        val uniqueIds = List(3) { topology.expandedToUnique[expandedBase + it] }
        if (selectionMode.equals("VERTEX", ignoreCase = true)) {
            return (0..2).minBy { corner ->
                squaredDistance(triangleWorldPoints[corner], hitWorldPoint)
            }.let { uniqueIds[it] }
        }
        require(selectionMode.equals("EDGE", ignoreCase = true)) {
            "Mode komponen picking tidak didukung: $selectionMode"
        }

        val pairs = listOf(
            uniqueIds[0] to uniqueIds[1],
            uniqueIds[1] to uniqueIds[2],
            uniqueIds[2] to uniqueIds[0]
        )
        return pairs.indices.minBy { edgeIndex ->
            segmentDistanceSquared(
                hitWorldPoint,
                triangleWorldPoints[edgeIndex],
                triangleWorldPoints[(edgeIndex + 1) % 3]
            )
        }.let { localEdge ->
            val (first, second) = pairs[localEdge]
            val edge = if (first < second) EdgeKey(first, second) else EdgeKey(second, first)
            topology.edges.indexOf(edge).also { require(it >= 0) { "Edge hasil picking tidak ditemukan." } }
        }
    }

    private fun squaredDistance(a: FloatArray, b: FloatArray): Float {
        val dx = a[0] - b[0]
        val dy = a[1] - b[1]
        val dz = a[2] - b[2]
        return dx * dx + dy * dy + dz * dz
    }

    private fun segmentDistanceSquared(point: FloatArray, start: FloatArray, end: FloatArray): Float {
        val dx = end[0] - start[0]
        val dy = end[1] - start[1]
        val dz = end[2] - start[2]
        val lengthSquared = dx * dx + dy * dy + dz * dz
        if (lengthSquared <= 0.0000001f) return squaredDistance(point, start)
        val projection = (
            (point[0] - start[0]) * dx +
            (point[1] - start[1]) * dy +
            (point[2] - start[2]) * dz
        ) / lengthSquared
        val t = projection.coerceIn(0f, 1f)
        val closest = floatArrayOf(start[0] + dx * t, start[1] + dy * t, start[2] + dz * t)
        return squaredDistance(point, closest)
    }

    private fun selectedVertices(
        topology: Topology,
        selectionMode: String,
        componentIndex: Int
    ): Set<Int> = when (selectionMode.uppercase()) {
        "VERTEX" -> {
            require(componentIndex in topology.uniquePositions.indices) { "Indeks vertex di luar rentang." }
            setOf(componentIndex)
        }
        "EDGE" -> {
            require(componentIndex in topology.edges.indices) { "Indeks edge di luar rentang." }
            val edge = topology.edges[componentIndex]
            setOf(edge.a, edge.b)
        }
        "FACE" -> {
            require(componentIndex in topology.faces.indices) { "Indeks face di luar rentang." }
            topology.faces[componentIndex].toSet()
        }
        else -> error("Mode seleksi tidak didukung: $selectionMode")
    }

    private fun build(vertices: List<Float>): Topology {
        require(vertices.size >= 18 && vertices.size % 18 == 0) {
            "Mesh harus berisi triangle list dengan 18 nilai per segitiga."
        }
        val uniqueByKey = LinkedHashMap<PositionKey, Int>()
        val uniquePositions = ArrayList<FloatArray>()
        val expandedToUnique = IntArray(vertices.size / 6)

        fun uniqueIndex(expandedIndex: Int): Int {
            val offset = expandedIndex * 6
            val x = vertices[offset]
            val y = vertices[offset + 1]
            val z = vertices[offset + 2]
            val key = PositionKey(
                (x * POSITION_PRECISION).roundToLong(),
                (y * POSITION_PRECISION).roundToLong(),
                (z * POSITION_PRECISION).roundToLong()
            )
            return uniqueByKey.getOrPut(key) {
                uniquePositions.add(floatArrayOf(x, y, z))
                uniquePositions.lastIndex
            }
        }

        for (index in expandedToUnique.indices) {
            expandedToUnique[index] = uniqueIndex(index)
        }

        val edgeSet = LinkedHashSet<EdgeKey>()
        val faces = ArrayList<IntArray>()
        var cursor = 0
        while (cursor < expandedToUnique.size) {
            val a = expandedToUnique[cursor]
            val b = expandedToUnique[cursor + 1]
            val c = expandedToUnique[cursor + 2]
            faces.add(intArrayOf(a, b, c))
            fun addEdge(first: Int, second: Int) {
                if (first != second) {
                    edgeSet.add(if (first < second) EdgeKey(first, second) else EdgeKey(second, first))
                }
            }
            addEdge(a, b)
            addEdge(b, c)
            addEdge(c, a)
            cursor += 3
        }
        return Topology(expandedToUnique, uniquePositions, edgeSet.toList(), faces)
    }

    private const val POSITION_PRECISION = 100000f
}
