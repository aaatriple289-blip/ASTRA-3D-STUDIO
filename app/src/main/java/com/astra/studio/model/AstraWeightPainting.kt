package com.astra.studio.model

import kotlin.math.sqrt

/**
 * Mobile-friendly four-influence weight painting for meshes that already have skin data.
 * Mesh vertices use an expanded triangle-list layout: position(3) + normal(3) per corner.
 * Joint indices are local to the mesh skinBoneNames list.
 */
object AstraWeightPainting {
    data class Result(
        val boneNames: List<String>,
        val jointIndices: List<Int>,
        val skinWeights: List<Float>,
        val affectedVertices: Int
    )

    fun paint(
        vertices: List<Float>,
        boneNames: List<String>,
        jointIndices: List<Int>,
        weights: List<Float>,
        boneName: String,
        center: List<Float>,
        radius: Float,
        strength: Float,
        mode: String
    ): Result {
        require(vertices.size >= 18 && vertices.size % 18 == 0) {
            "Weight Paint membutuhkan mesh triangle-list dengan position dan normal."
        }
        require(vertices.all { it.isFinite() }) { "Mesh berisi koordinat tidak valid." }
        require(center.size >= 3 && center.take(3).all { it.isFinite() }) { "Titik brush tidak valid." }
        require(radius.isFinite() && radius > 0.001f) { "Radius brush harus lebih besar dari nol." }
        require(strength.isFinite()) { "Strength brush tidak valid." }
        require(boneName.isNotBlank()) { "Pilih tulang sebelum melukis bobot." }
        require(boneNames.isNotEmpty() && boneNames.all { it.isNotBlank() }) {
            "Mesh belum memiliki data skinning."
        }
        require(boneNames.distinct().size == boneNames.size) { "Daftar tulang mesh mengandung nama duplikat." }
        require(boneNames.size <= MAX_BONES) { "Mesh melampaui batas $MAX_BONES tulang per skin." }

        val vertexCount = vertices.size / 6
        require(jointIndices.size == vertexCount * INFLUENCE_COUNT &&
            weights.size == vertexCount * INFLUENCE_COUNT) {
            "Data joint dan weight tidak cocok dengan jumlah vertex mesh."
        }
        require(weights.all { it.isFinite() && it >= 0f }) { "Data weight mengandung angka yang tidak valid." }
        require(jointIndices.all { it in boneNames.indices }) { "Indeks joint berada di luar daftar tulang mesh." }

        val outputBoneNames = if (boneName in boneNames) boneNames.toList() else {
            require(boneNames.size < MAX_BONES) { "Skin sudah mencapai batas $MAX_BONES tulang." }
            boneNames + boneName
        }
        val selectedJoint = outputBoneNames.indexOf(boneName)
        val outputJoints = IntArray(jointIndices.size)
        val outputWeights = FloatArray(weights.size)
        val brushRadius = radius.coerceIn(0.001f, 100f)
        val brushStrength = strength.coerceIn(0f, 1f)
        val operation = mode.uppercase()
        require(operation in setOf("ADD", "SUBTRACT", "REPLACE")) { "Mode Weight Paint tidak dikenal: $mode" }

        val cx = center[0]
        val cy = center[1]
        val cz = center[2]
        var affected = 0

        for (vertex in 0 until vertexCount) {
            val offset = vertex * INFLUENCE_COUNT
            val p = vertex * 6
            val dx = vertices[p] - cx
            val dy = vertices[p + 1] - cy
            val dz = vertices[p + 2] - cz
            val distance = sqrt(dx * dx + dy * dy + dz * dz)
            val insideBrush = distance < brushRadius

            val combined = LinkedHashMap<Int, Float>()
            for (slot in 0 until INFLUENCE_COUNT) {
                val joint = jointIndices[offset + slot]
                val value = weights[offset + slot]
                if (value > WEIGHT_EPSILON) combined[joint] = (combined[joint] ?: 0f) + value
            }
            val oldTotal = combined.values.sum()
            require(oldTotal.isFinite() && oldTotal > WEIGHT_EPSILON) {
                "Setiap vertex harus mempunyai minimal satu pengaruh tulang."
            }
            val normalized = LinkedHashMap<Int, Float>()
            combined.forEach { (joint, value) -> normalized[joint] = value / oldTotal }

            if (insideBrush) {
                val t = (1f - distance / brushRadius).coerceIn(0f, 1f)
                val falloff = t * t * (3f - 2f * t)
                val previous = normalized[selectedJoint] ?: 0f
                val proposed = when (operation) {
                    "ADD" -> (previous + brushStrength * falloff).coerceIn(0f, 1f)
                    "SUBTRACT" -> (previous - brushStrength * falloff).coerceIn(0f, 1f)
                    else -> previous + (brushStrength - previous) * falloff
                }
                val otherTotal = normalized.filterKeys { it != selectedJoint }.values.sum()

                // A single-influence vertex stays at 1.0 because no other bone can receive
                // the redistributed weight without creating an invalid zero-sum skin.
                val selectedValue = if (otherTotal <= WEIGHT_EPSILON) 1f else proposed
                val updated = LinkedHashMap<Int, Float>()
                normalized.forEach { (joint, value) ->
                    if (joint != selectedJoint && value > WEIGHT_EPSILON) {
                        updated[joint] = value * ((1f - selectedValue) / otherTotal)
                    }
                }
                if (selectedValue > WEIGHT_EPSILON) updated[selectedJoint] = selectedValue
                normalized.clear()
                normalized.putAll(updated)
                affected++
            }

            // Preserve the painted bone and keep only the strongest three competitors.
            val selectedEntry = normalized.entries.firstOrNull { it.key == selectedJoint }
            val others = normalized.entries
                .filter { it.key != selectedJoint }
                .sortedByDescending { it.value }
            val kept = if (selectedEntry != null) {
                listOf(selectedEntry) + others.take(INFLUENCE_COUNT - 1)
            } else {
                normalized.entries.sortedByDescending { it.value }.take(INFLUENCE_COUNT)
            }
            val keptTotal = kept.sumOf { it.value.toDouble() }.toFloat()
            require(keptTotal.isFinite() && keptTotal > WEIGHT_EPSILON) {
                "Weight Paint menghasilkan vertex tanpa pengaruh."
            }
            for (slot in 0 until minOf(INFLUENCE_COUNT, kept.size)) {
                outputJoints[offset + slot] = kept[slot].key
                outputWeights[offset + slot] = kept[slot].value / keptTotal
            }
        }

        return Result(outputBoneNames, outputJoints.toList(), outputWeights.toList(), affected)
    }

    private const val INFLUENCE_COUNT = 4
    private const val MAX_BONES = 24
    private const val WEIGHT_EPSILON = 0.000001f
}
