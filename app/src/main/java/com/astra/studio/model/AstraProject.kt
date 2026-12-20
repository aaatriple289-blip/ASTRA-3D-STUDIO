package com.astra.studio.model

import kotlinx.serialization.Serializable
import java.util.UUID

@Serializable
data class AstraProject(
    val title: String = "Untitled Scene",
    val schemaVersion: Int = 3,
    val objects: List<AstraObject> = emptyList(),
    val rig: AstraRig = AstraRig(),
    val animations: List<AstraAnimationClip> = emptyList()
)

@Serializable
data class AstraObject(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val kind: String,
    val position: List<Float> = listOf(0f, 0f, 0f),
    val rotation: List<Float> = listOf(0f, 0f, 0f),
    val scale: List<Float> = listOf(1f, 1f, 1f),
    val color: List<Float> = listOf(0.34f, 0.62f, 0.95f, 1f),
    val boneName: String? = null,
    val skinBoneNames: List<String> = emptyList(),
    val skinJointIndices: List<Int> = emptyList(),
    val skinWeights: List<Float> = emptyList(),
    val customVertices: List<Float> = emptyList(),
    val uvCoordinates: List<Float> = emptyList(),
    val meshRevision: Int = 0,
    val metallic: Float = 0f,
    val roughness: Float = 0.65f
) {
    companion object {
        fun create(kind: String, name: String) = AstraObject(name = name, kind = kind.uppercase())
    }
}

@Serializable
data class AstraRig(
    val name: String = "Armature",
    val bones: List<AstraBone> = emptyList()
)

@Serializable
data class AstraBone(
    val name: String,
    val parent: String? = null,
    val position: List<Float> = listOf(0f, 0f, 0f),
    val rotation: List<Float> = listOf(0f, 0f, 0f),
    val poseRotation: List<Float> = listOf(0f, 0f, 0f),
    val scale: List<Float> = listOf(1f, 1f, 1f)
)

@Serializable
data class AstraKeyframe(
    val frame: Int,
    val boneName: String,
    val rotation: List<Float> = listOf(0f, 0f, 0f),
    val translation: List<Float>? = null
)

@Serializable
data class AstraAnimationClip(
    val name: String,
    val durationFrames: Int = 24,
    val framesPerSecond: Int = 24,
    val loop: Boolean = true,
    val keyframes: List<AstraKeyframe> = emptyList()
)

object AstraAnimationFactory {
    fun idle(): AstraAnimationClip = AstraAnimationClip(
        name = "Idle",
        durationFrames = 48,
        framesPerSecond = 24,
        loop = true,
        keyframes = listOf(
            AstraKeyframe(0, "head", listOf(0f, 0f, -1.5f)),
            AstraKeyframe(24, "head", listOf(0f, 0f, 1.5f)),
            AstraKeyframe(48, "head", listOf(0f, 0f, -1.5f))
        )
    )

    fun walk(): AstraAnimationClip {
        val keys = ArrayList<AstraKeyframe>()
        val poses = listOf(
            mapOf("upperArm.L" to -28f, "upperArm.R" to 28f, "thigh.L" to 30f, "thigh.R" to -30f, "shin.L" to 12f, "shin.R" to 12f),
            mapOf("upperArm.L" to 0f, "upperArm.R" to 0f, "thigh.L" to 0f, "thigh.R" to 0f, "shin.L" to 25f, "shin.R" to 25f),
            mapOf("upperArm.L" to 28f, "upperArm.R" to -28f, "thigh.L" to -30f, "thigh.R" to 30f, "shin.L" to 12f, "shin.R" to 12f),
            mapOf("upperArm.L" to 0f, "upperArm.R" to 0f, "thigh.L" to 0f, "thigh.R" to 0f, "shin.L" to 25f, "shin.R" to 25f),
            mapOf("upperArm.L" to -28f, "upperArm.R" to 28f, "thigh.L" to 30f, "thigh.R" to -30f, "shin.L" to 12f, "shin.R" to 12f)
        )
        poses.forEachIndexed { index, pose ->
            pose.forEach { (bone, angle) ->
                keys.add(AstraKeyframe(index * 6, bone, listOf(angle, 0f, 0f)))
            }
        }
        return AstraAnimationClip("Walk", 24, 24, true, keys)
    }

    fun run(): AstraAnimationClip {
        val keys = ArrayList<AstraKeyframe>()
        val poses = listOf(
            mapOf("upperArm.L" to -55f, "upperArm.R" to 55f, "thigh.L" to 48f, "thigh.R" to -48f, "shin.L" to 42f, "shin.R" to 42f),
            mapOf("upperArm.L" to 0f, "upperArm.R" to 0f, "thigh.L" to 0f, "thigh.R" to 0f, "shin.L" to 65f, "shin.R" to 65f),
            mapOf("upperArm.L" to 55f, "upperArm.R" to -55f, "thigh.L" to -48f, "thigh.R" to 48f, "shin.L" to 42f, "shin.R" to 42f),
            mapOf("upperArm.L" to 0f, "upperArm.R" to 0f, "thigh.L" to 0f, "thigh.R" to 0f, "shin.L" to 65f, "shin.R" to 65f),
            mapOf("upperArm.L" to -55f, "upperArm.R" to 55f, "thigh.L" to 48f, "thigh.R" to -48f, "shin.L" to 42f, "shin.R" to 42f)
        )
        poses.forEachIndexed { index, pose ->
            pose.forEach { (bone, angle) ->
                keys.add(AstraKeyframe(index * 6, bone, listOf(angle, 0f, 0f)))
            }
        }
        return AstraAnimationClip("Run", 24, 24, true, keys)
    }

    fun wave(): AstraAnimationClip = AstraAnimationClip(
        name = "Wave",
        durationFrames = 72,
        framesPerSecond = 24,
        loop = false,
        keyframes = listOf(
            AstraKeyframe(0, "upperArm.R", listOf(0f, 0f, 0f)),
            AstraKeyframe(0, "forearm.R", listOf(0f, 0f, 0f)),
            AstraKeyframe(12, "upperArm.R", listOf(0f, 0f, -125f)),
            AstraKeyframe(12, "forearm.R", listOf(-35f, 0f, 0f)),
            AstraKeyframe(24, "upperArm.R", listOf(0f, 0f, -125f)),
            AstraKeyframe(24, "forearm.R", listOf(-35f, 0f, 0f)),
            AstraKeyframe(36, "upperArm.R", listOf(0f, 0f, -115f)),
            AstraKeyframe(36, "forearm.R", listOf(-35f, 0f, 0f)),
            AstraKeyframe(48, "upperArm.R", listOf(0f, 0f, -135f)),
            AstraKeyframe(48, "forearm.R", listOf(-35f, 0f, 0f)),
            AstraKeyframe(60, "upperArm.R", listOf(0f, 0f, -125f)),
            AstraKeyframe(60, "forearm.R", listOf(-35f, 0f, 0f)),
            AstraKeyframe(72, "upperArm.R", listOf(0f, 0f, 0f)),
            AstraKeyframe(72, "forearm.R", listOf(0f, 0f, 0f))
        )
    )

    fun jump(): AstraAnimationClip = AstraAnimationClip(
        name = "Jump",
        durationFrames = 36,
        framesPerSecond = 24,
        loop = false,
        keyframes = listOf(
            AstraKeyframe(0, "root", translation = listOf(0f, 0f, 0f)),
            AstraKeyframe(8, "root", translation = listOf(0f, 0.16f, 0f)),
            AstraKeyframe(18, "root", translation = listOf(0f, 0.68f, 0f)),
            AstraKeyframe(28, "root", translation = listOf(0f, 0.12f, 0f)),
            AstraKeyframe(36, "root", translation = listOf(0f, 0f, 0f)),
            AstraKeyframe(0, "thigh.L", listOf(0f, 0f, 0f)),
            AstraKeyframe(0, "thigh.R", listOf(0f, 0f, 0f)),
            AstraKeyframe(0, "shin.L", listOf(0f, 0f, 0f)),
            AstraKeyframe(0, "shin.R", listOf(0f, 0f, 0f)),
            AstraKeyframe(8, "thigh.L", listOf(28f, 0f, 0f)),
            AstraKeyframe(8, "thigh.R", listOf(28f, 0f, 0f)),
            AstraKeyframe(8, "shin.L", listOf(48f, 0f, 0f)),
            AstraKeyframe(8, "shin.R", listOf(48f, 0f, 0f)),
            AstraKeyframe(18, "thigh.L", listOf(-18f, 0f, 0f)),
            AstraKeyframe(18, "thigh.R", listOf(-18f, 0f, 0f)),
            AstraKeyframe(18, "shin.L", listOf(8f, 0f, 0f)),
            AstraKeyframe(18, "shin.R", listOf(8f, 0f, 0f)),
            AstraKeyframe(28, "thigh.L", listOf(10f, 0f, 0f)),
            AstraKeyframe(28, "thigh.R", listOf(10f, 0f, 0f)),
            AstraKeyframe(28, "shin.L", listOf(18f, 0f, 0f)),
            AstraKeyframe(28, "shin.R", listOf(18f, 0f, 0f)),
            AstraKeyframe(36, "thigh.L", listOf(0f, 0f, 0f)),
            AstraKeyframe(36, "thigh.R", listOf(0f, 0f, 0f)),
            AstraKeyframe(36, "shin.L", listOf(0f, 0f, 0f)),
            AstraKeyframe(36, "shin.R", listOf(0f, 0f, 0f))
        )
    )

    fun crouch(): AstraAnimationClip = AstraAnimationClip(
        name = "Crouch",
        durationFrames = 24,
        framesPerSecond = 24,
        loop = true,
        keyframes = listOf(
            AstraKeyframe(0, "thigh.L", listOf(0f, 0f, 0f)),
            AstraKeyframe(0, "thigh.R", listOf(0f, 0f, 0f)),
            AstraKeyframe(0, "shin.L", listOf(0f, 0f, 0f)),
            AstraKeyframe(0, "shin.R", listOf(0f, 0f, 0f)),
            AstraKeyframe(12, "thigh.L", listOf(0f, 0f, 55f)),
            AstraKeyframe(12, "thigh.R", listOf(0f, 0f, -55f)),
            AstraKeyframe(12, "shin.L", listOf(0f, 0f, -75f)),
            AstraKeyframe(12, "shin.R", listOf(0f, 0f, 75f)),
            AstraKeyframe(24, "thigh.L", listOf(0f, 0f, 55f)),
            AstraKeyframe(24, "thigh.R", listOf(0f, 0f, -55f)),
            AstraKeyframe(24, "shin.L", listOf(0f, 0f, -75f)),
            AstraKeyframe(24, "shin.R", listOf(0f, 0f, 75f))
        )
    )

    fun motionPack(): List<AstraAnimationClip> = listOf(wave(), jump(), crouch())

}

object AstraColors {
    val presets = listOf(
        "Blue" to listOf(0.22f, 0.48f, 0.92f, 1f),
        "Orange" to listOf(0.96f, 0.38f, 0.14f, 1f),
        "Green" to listOf(0.22f, 0.70f, 0.42f, 1f),
        "Purple" to listOf(0.57f, 0.34f, 0.86f, 1f),
        "Ivory" to listOf(0.88f, 0.86f, 0.78f, 1f),
        "Red" to listOf(0.88f, 0.20f, 0.24f, 1f)
    )
}
