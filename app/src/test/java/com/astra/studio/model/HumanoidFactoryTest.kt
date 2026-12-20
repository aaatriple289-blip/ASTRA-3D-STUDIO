package com.astra.studio.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HumanoidFactoryTest {
    @Test
    fun characterHasSeventeenBonesAndThreeAnimationClips() {
        val result = HumanoidFactory.create()
        assertEquals(17, result.rig.bones.size)
        assertEquals(listOf("Idle", "Walk", "Run"), result.animations.map { it.name })
        assertTrue(result.objects.size >= 27)
        assertTrue(result.objects.any { it.name.endsWith("Hair Cap") })
        assertTrue(result.objects.any { it.name.endsWith("Eyebrow L") })
        assertTrue(result.objects.any { it.skinBoneNames.size == 2 })
        assertTrue(result.objects.all { obj ->
            obj.skinWeights.size == (obj.customVertices.size / 6) * 4 &&
                obj.skinWeights.chunked(4).all { weights -> kotlin.math.abs(weights.sum() - 1f) < 0.001f }
        })
    }

    @Test
    fun motionPackHasUsefulRigTracks() {
        val pack = AstraAnimationFactory.motionPack()
        assertEquals(listOf("Wave", "Jump", "Crouch"), pack.map { it.name })
        assertTrue(pack.first().keyframes.any { it.boneName == "forearm.R" })
        assertTrue(pack[1].keyframes.any { it.boneName == "thigh.L" })
        assertTrue(pack[1].keyframes.any { it.boneName == "root" && (it.translation?.getOrNull(1) ?: 0f) > 0.6f })
        assertTrue(pack[2].keyframes.any { it.boneName == "shin.R" })
        assertTrue(pack.all { it.keyframes.all { key -> key.frame in 0..it.durationFrames } })
    }

    @Test
    fun everyBoneParentExists() {
        val rig = HumanoidFactory.create().rig
        val names = rig.bones.map { it.name }.toSet()
        assertTrue(rig.bones.all { it.parent == null || it.parent in names })
    }

    @Test
    fun walkContainsArmAndLegTracks() {
        val walk = AstraAnimationFactory.walk()
        assertTrue(walk.keyframes.any { it.boneName == "upperArm.L" })
        assertTrue(walk.keyframes.any { it.boneName == "thigh.R" })
    }
}
