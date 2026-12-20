package com.astra.studio.storage

import com.astra.studio.model.AstraProject
import com.astra.studio.model.AstraObject
import com.astra.studio.model.HumanoidFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AstraProjectSerializationTest {
    @Test
    fun savesAndRestoresCharacterRigAnimationsAndEditableMeshData() {
        val character = HumanoidFactory.create()
        val source = character.objects.first().copy(
            customVertices = listOf(-1f, 0f, 0f, -1f, 0f, 0f, 1f, 0f, 0f, 1f, 0f, 0f, 0f, 1f, 0f, 0f, 1f, 0f),
            meshRevision = 3,
            metallic = 0.7f,
            roughness = 0.24f,
            uvCoordinates = listOf(0f, 0f, 1f, 0f, 0.5f, 1f)
        )
        val posedRig = character.rig.copy(
            bones = character.rig.bones.map {
                if (it.name == "upperArm.L") it.copy(poseRotation = listOf(17f, 3f, -2f)) else it
            }
        )
        val project = AstraProject(
            objects = listOf(source),
            rig = posedRig,
            animations = character.animations
        )

        val decoded = AstraProjectStore.decode(AstraProjectStore.encode(project))

        assertEquals(project.rig, decoded.rig)
        assertEquals(project.animations, decoded.animations)
        assertEquals(source.customVertices, decoded.objects.single().customVertices)
        assertEquals(source.skinBoneNames, decoded.objects.single().skinBoneNames)
        assertEquals(source.skinJointIndices, decoded.objects.single().skinJointIndices)
        assertEquals(source.skinWeights, decoded.objects.single().skinWeights)
        assertEquals(source.meshRevision, decoded.objects.single().meshRevision)
        assertEquals(source.metallic, decoded.objects.single().metallic, 0f)
        assertEquals(source.roughness, decoded.objects.single().roughness, 0f)
        assertEquals(source.uvCoordinates, decoded.objects.single().uvCoordinates)
        assertEquals(source.uvCoordinates, decoded.objects.single().uvCoordinates)
    }

    @Test
    fun oldSchemaFieldsUseSafeDefaults() {
        val legacy = """{"title":"Old","schemaVersion":1,"objects":[]}"""
        val decoded = AstraProjectStore.decode(legacy)
        assertTrue(decoded.rig.bones.isEmpty())
        assertTrue(decoded.animations.isEmpty())
        assertEquals(3, AstraObject.create("CUBE", "Cube").scale.size)
    }
}
