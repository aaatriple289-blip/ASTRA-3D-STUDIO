package com.astra.studio.model
import kotlinx.serialization.Serializable
import java.util.UUID

@Serializable
data class AstraProject(val title: String = "Untitled Scene", val schemaVersion: Int = 1, val objects: List<AstraObject> = emptyList())

@Serializable
data class AstraObject(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val kind: String,
    val position: List<Float> = listOf(0f, 0f, 0f),
    val rotation: List<Float> = listOf(0f, 0f, 0f),
    val scale: List<Float> = listOf(1f, 1f, 1f),
    val color: List<Float> = listOf(0.34f, 0.62f, 0.95f, 1f)
) {
    companion object { fun create(kind: String, name: String) = AstraObject(name = name, kind = kind.uppercase()) }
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
