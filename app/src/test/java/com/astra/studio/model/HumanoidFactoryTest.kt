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
        assertTrue(result.objects.size >= 25)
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
