package com.astra.studio.storage
import android.content.Context
import com.astra.studio.model.AstraProject
import kotlinx.serialization.json.Json
import java.io.File

object AstraProjectStore {
    private val codec = Json { prettyPrint = true; ignoreUnknownKeys = true }
    fun save(context: Context, project: AstraProject): File {
        val file = File(context.filesDir, "last-project.astra")
        file.writeText(codec.encodeToString(AstraProject.serializer(), project))
        return file
    }
    fun decode(json: String): AstraProject = codec.decodeFromString(AstraProject.serializer(), json)
}
