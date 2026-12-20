package com.astra.studio.model

import kotlin.math.sqrt

/**
 * Produces an inexpensive deformable base human. Geometry is baked into bind-pose
 * character space and each vertex receives up to two smooth joint influences.
 */
object HumanoidFactory {
    data class Result(
        val objects: List<AstraObject>,
        val rig: AstraRig,
        val animations: List<AstraAnimationClip>
    )

    fun create(name: String = "ASTRA Human"): Result {
        val bones = listOf(
            AstraBone("root"),
            AstraBone("hips", "root", listOf(0f, 0f, 0f)),
            AstraBone("spine", "hips", listOf(0f, 0.08f, 0f)),
            AstraBone("neck", "spine", listOf(0f, 0.72f, 0f)),
            AstraBone("head", "neck", listOf(0f, 0.24f, 0f)),
            AstraBone("upperArm.L", "spine", listOf(-0.51f, 0.47f, 0f)),
            AstraBone("forearm.L", "upperArm.L", listOf(0f, -0.66f, 0f)),
            AstraBone("hand.L", "forearm.L", listOf(0f, -0.62f, 0f)),
            AstraBone("upperArm.R", "spine", listOf(0.51f, 0.47f, 0f)),
            AstraBone("forearm.R", "upperArm.R", listOf(0f, -0.66f, 0f)),
            AstraBone("hand.R", "forearm.R", listOf(0f, -0.62f, 0f)),
            AstraBone("thigh.L", "hips", listOf(-0.22f, -0.12f, 0f)),
            AstraBone("shin.L", "thigh.L", listOf(0f, -0.84f, 0f)),
            AstraBone("foot.L", "shin.L", listOf(0f, -0.82f, 0f)),
            AstraBone("thigh.R", "hips", listOf(0.22f, -0.12f, 0f)),
            AstraBone("shin.R", "thigh.R", listOf(0f, -0.84f, 0f)),
            AstraBone("foot.R", "shin.R", listOf(0f, -0.82f, 0f))
        )

        val worldPositions = HashMap<String, List<Float>>()
        bones.forEach { bone ->
            val parent = bone.parent?.let { worldPositions[it] } ?: listOf(0f, 0f, 0f)
            worldPositions[bone.name] = List(3) { axis ->
                parent[axis] + bone.position.getOrElse(axis) { 0f }
            }
        }

        val skin = listOf(0.55f, 0.33f, 0.23f, 1f)
        val shirt = listOf(0.08f, 0.30f, 0.66f, 1f)
        val pants = listOf(0.10f, 0.13f, 0.19f, 1f)
        val shoe = listOf(0.035f, 0.04f, 0.05f, 1f)
        val eyeWhite = listOf(0.92f, 0.92f, 0.88f, 1f)
        val dark = listOf(0.025f, 0.02f, 0.02f, 1f)
        val parts = ArrayList<AstraObject>()

        fun part(
            label: String,
            boneName: String,
            neighborBoneName: String?,
            localPosition: List<Float>,
            scale: List<Float>,
            color: List<Float>
        ) {
            val source = AstraMeshFactory.createHumanoidPart().vertices
            val vertexCount = source.size / 6
            val boneOrigin = worldPositions[boneName] ?: error("Bone not found: $boneName")
            val custom = FloatArray(source.size)
            val jointIndices = IntArray(vertexCount * 4)
            val weights = FloatArray(vertexCount * 4)
            val boneNames = if (neighborBoneName == null) listOf(boneName) else listOf(boneName, neighborBoneName)

            for (vertex in 0 until vertexCount) {
                val base = vertex * 6
                val p = base
                custom[p] = boneOrigin[0] + localPosition[0] + source[p] * scale[0]
                custom[p + 1] = boneOrigin[1] + localPosition[1] + source[p + 1] * scale[1]
                custom[p + 2] = boneOrigin[2] + localPosition[2] + source[p + 2] * scale[2]

                var nx = source[p + 3] / scale[0].coerceAtLeast(0.0001f)
                var ny = source[p + 4] / scale[1].coerceAtLeast(0.0001f)
                var nz = source[p + 5] / scale[2].coerceAtLeast(0.0001f)
                val normalLength = sqrt(nx * nx + ny * ny + nz * nz).coerceAtLeast(0.00001f)
                nx /= normalLength
                ny /= normalLength
                nz /= normalLength
                custom[p + 3] = nx
                custom[p + 4] = ny
                custom[p + 5] = nz

                val weightOffset = vertex * 4
                jointIndices[weightOffset] = 0
                if (neighborBoneName != null) {
                    jointIndices[weightOffset + 1] = 1
                    val blend = ((1f - source[p + 1]) * 0.5f).coerceIn(0f, 1f)
                    val neighborWeight = blend * blend * (3f - 2f * blend)
                    weights[weightOffset] = 1f - neighborWeight
                    weights[weightOffset + 1] = neighborWeight
                } else {
                    weights[weightOffset] = 1f
                }
            }

            parts.add(AstraObject(
                name = "$name • $label",
                kind = "CUSTOM",
                position = listOf(0f, 0f, 0f),
                rotation = listOf(0f, 0f, 0f),
                scale = listOf(1f, 1f, 1f),
                color = color,
                skinBoneNames = boneNames,
                skinJointIndices = jointIndices.toList(),
                skinWeights = weights.toList(),
                customVertices = custom.toList(),
                uvCoordinates = AstraUVMapping.generate(custom.toList(), "SPHERICAL"),
                metallic = 0f,
                roughness = 0.78f
            ))
        }

        part("Pelvis", "hips", null, listOf(0f, 0f, 0f), listOf(0.39f, 0.31f, 0.27f), pants)
        part("Torso", "spine", "hips", listOf(0f, 0.35f, 0f), listOf(0.49f, 0.64f, 0.30f), shirt)
        part("Neck", "neck", "head", listOf(0f, 0.04f, 0f), listOf(0.15f, 0.22f, 0.15f), skin)
        part("Head", "head", null, listOf(0f, 0.08f, 0f), listOf(0.30f, 0.39f, 0.27f), skin)
        part("Hair Cap", "head", null, listOf(0f, 0.34f, -0.015f), listOf(0.305f, 0.17f, 0.28f), dark)
        part("Nose", "head", null, listOf(0f, 0.00f, 0.265f), listOf(0.055f, 0.095f, 0.07f), skin)
        part("Ear L", "head", null, listOf(-0.30f, 0.08f, 0f), listOf(0.07f, 0.11f, 0.055f), skin)
        part("Ear R", "head", null, listOf(0.30f, 0.08f, 0f), listOf(0.07f, 0.11f, 0.055f), skin)
        part("Eye L", "head", null, listOf(-0.105f, 0.17f, 0.239f), listOf(0.046f, 0.035f, 0.025f), eyeWhite)
        part("Eye R", "head", null, listOf(0.105f, 0.17f, 0.239f), listOf(0.046f, 0.035f, 0.025f), eyeWhite)
        part("Eyebrow L", "head", null, listOf(-0.105f, 0.225f, 0.25f), listOf(0.065f, 0.018f, 0.018f), dark)
        part("Eyebrow R", "head", null, listOf(0.105f, 0.225f, 0.25f), listOf(0.065f, 0.018f, 0.018f), dark)
        part("Pupil L", "head", null, listOf(-0.105f, 0.17f, 0.262f), listOf(0.018f, 0.022f, 0.012f), dark)
        part("Pupil R", "head", null, listOf(0.105f, 0.17f, 0.262f), listOf(0.018f, 0.022f, 0.012f), dark)
        part("Mouth", "head", null, listOf(0f, -0.12f, 0.254f), listOf(0.07f, 0.018f, 0.012f), dark)

        listOf("L", "R").forEach { side ->
            part("Upper Arm $side", "upperArm.$side", "forearm.$side",
                listOf(0f, -0.32f, 0f), listOf(0.145f, 0.40f, 0.145f), shirt)
            part("Forearm $side", "forearm.$side", "hand.$side",
                listOf(0f, -0.31f, 0f), listOf(0.125f, 0.37f, 0.125f), skin)
            part("Hand $side", "hand.$side", null,
                listOf(0f, -0.08f, 0.02f), listOf(0.12f, 0.16f, 0.075f), skin)
            part("Thigh $side", "thigh.$side", "shin.$side",
                listOf(0f, -0.41f, 0f), listOf(0.20f, 0.46f, 0.22f), pants)
            part("Shin $side", "shin.$side", "foot.$side",
                listOf(0f, -0.40f, 0f), listOf(0.145f, 0.44f, 0.17f), pants)
            part("Foot $side", "foot.$side", null,
                listOf(0f, -0.045f, 0.13f), listOf(0.16f, 0.13f, 0.29f), shoe)
        }

        return Result(
            objects = parts,
            rig = AstraRig("$name Rig", bones),
            animations = listOf(AstraAnimationFactory.idle(), AstraAnimationFactory.walk(), AstraAnimationFactory.run())
        )
    }
}
