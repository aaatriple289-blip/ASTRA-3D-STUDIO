package com.astra.studio.model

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

        val skin = listOf(0.55f, 0.33f, 0.23f, 1f)
        val shirt = listOf(0.08f, 0.30f, 0.66f, 1f)
        val pants = listOf(0.10f, 0.13f, 0.19f, 1f)
        val shoe = listOf(0.035f, 0.04f, 0.05f, 1f)
        val eyeWhite = listOf(0.92f, 0.92f, 0.88f, 1f)
        val dark = listOf(0.025f, 0.02f, 0.02f, 1f)
        val parts = ArrayList<AstraObject>()

        fun part(label: String, bone: String, position: List<Float>, scale: List<Float>, color: List<Float>) {
            parts.add(AstraObject(
                name = "$name • $label",
                kind = "SPHERE",
                position = position,
                scale = scale,
                color = color,
                boneName = bone
            ))
        }

        part("Pelvis", "hips", listOf(0f, 0f, 0f), listOf(0.39f, 0.31f, 0.27f), pants)
        part("Torso", "spine", listOf(0f, 0.35f, 0f), listOf(0.49f, 0.64f, 0.30f), shirt)
        part("Neck", "neck", listOf(0f, 0.04f, 0f), listOf(0.15f, 0.22f, 0.15f), skin)
        part("Head", "head", listOf(0f, 0.08f, 0f), listOf(0.30f, 0.39f, 0.27f), skin)
        part("Nose", "head", listOf(0f, 0.00f, 0.265f), listOf(0.055f, 0.095f, 0.07f), skin)
        part("Ear L", "head", listOf(-0.30f, 0.08f, 0f), listOf(0.07f, 0.11f, 0.055f), skin)
        part("Ear R", "head", listOf(0.30f, 0.08f, 0f), listOf(0.07f, 0.11f, 0.055f), skin)
        part("Eye L", "head", listOf(-0.105f, 0.17f, 0.239f), listOf(0.046f, 0.035f, 0.025f), eyeWhite)
        part("Eye R", "head", listOf(0.105f, 0.17f, 0.239f), listOf(0.046f, 0.035f, 0.025f), eyeWhite)
        part("Pupil L", "head", listOf(-0.105f, 0.17f, 0.262f), listOf(0.018f, 0.022f, 0.012f), dark)
        part("Pupil R", "head", listOf(0.105f, 0.17f, 0.262f), listOf(0.018f, 0.022f, 0.012f), dark)
        part("Mouth", "head", listOf(0f, -0.12f, 0.254f), listOf(0.07f, 0.018f, 0.012f), dark)

        listOf("L", "R").forEach { side ->
            part("Upper Arm $side", "upperArm.$side", listOf(0f, -0.32f, 0f), listOf(0.145f, 0.40f, 0.145f), shirt)
            part("Elbow $side", "upperArm.$side", listOf(0f, -0.65f, 0f), listOf(0.14f, 0.14f, 0.14f), skin)
            part("Forearm $side", "forearm.$side", listOf(0f, -0.31f, 0f), listOf(0.125f, 0.37f, 0.125f), skin)
            part("Hand $side", "hand.$side", listOf(0f, -0.08f, 0.02f), listOf(0.12f, 0.16f, 0.075f), skin)
            part("Thigh $side", "thigh.$side", listOf(0f, -0.41f, 0f), listOf(0.20f, 0.46f, 0.22f), pants)
            part("Knee $side", "thigh.$side", listOf(0f, -0.78f, 0.015f), listOf(0.18f, 0.17f, 0.19f), pants)
            part("Shin $side", "shin.$side", listOf(0f, -0.40f, 0f), listOf(0.145f, 0.44f, 0.17f), pants)
            part("Foot $side", "foot.$side", listOf(0f, -0.045f, 0.13f), listOf(0.16f, 0.13f, 0.29f), shoe)
        }

        return Result(
            objects = parts,
            rig = AstraRig("$name Rig", bones),
            animations = listOf(AstraAnimationFactory.idle(), AstraAnimationFactory.walk(), AstraAnimationFactory.run())
        )
    }
}
