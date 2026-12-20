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
            roughness = 0.24f
        )
        val project = AstraProject(
            objects = listOf(source),
            rig = character.rig,
            animations = character.animations
        )

        val decoded = AstraProjectStore.decode(AstraProjectStore.encode(project))

        assertEquals(project.rig, decoded.rig)
        assertEquals(project.animations, decoded.animations)
        assertEquals(source.customVertices, decoded.objects.single().customVertices)
        assertEquals(source.meshRevision, decoded.objects.single().meshRevision)
        assertEquals(source.metallic, decoded.objects.single().metallic, 0f)
        assertEquals(source.roughness, decoded.objects.single().roughness, 0f)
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
