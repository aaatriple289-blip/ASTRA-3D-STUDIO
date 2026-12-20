package com.astra.studio.viewport

import android.opengl.GLES20
import android.opengl.GLSurfaceView
import android.opengl.Matrix
import com.astra.studio.model.AstraAnimationClip
import com.astra.studio.model.AstraBone
import com.astra.studio.model.AstraKeyframe
import com.astra.studio.model.AstraMeshFactory
import com.astra.studio.model.AstraMeshTopology
import com.astra.studio.model.AstraObject
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.cos
import kotlin.math.sin

class AstraRenderer : GLSurfaceView.Renderer {
    @Volatile private var objects: List<AstraObject> = emptyList()
    @Volatile private var bones: List<AstraBone> = emptyList()
    @Volatile private var clip: AstraAnimationClip? = null
    @Volatile private var frame = 0f

    private data class CachedMesh(val revision: Int, val buffer: FloatBuffer, val count: Int)
    private val meshCache = HashMap<String, CachedMesh>()

    private var program = 0
    private var aPosition = 0
    private var aNormal = 0
    private var aJoints = 0
    private var aWeights = 0
    private var uMvp = 0
    private var uModelView = 0
    private var uNormalMatrix = 0
    private var uView = 0
    private var uProjection = 0
    private var uColor = 0
    private var uMetallic = 0
    private var uRoughness = 0
    private var uUseSkinning = 0
    private var uBoneMatrices = 0

    private val projection = FloatArray(16)
    private val view = FloatArray(16)
    private val viewProjection = FloatArray(16)
    private val objectLocal = FloatArray(16)
    private val model = FloatArray(16)
    private val modelView = FloatArray(16)
    private val normalMatrix = FloatArray(16)
    private val inverseNormalMatrix = FloatArray(16)
    private val mvp = FloatArray(16)
    private val skinMatrices = FloatArray(MAX_BONES * 16)

    @Volatile private var yaw = 0.65f
    @Volatile private var pitch = 0.32f
    @Volatile private var distance = 7f

    fun setScene(
        sceneObjects: List<AstraObject>,
        rigBones: List<AstraBone>,
        animation: AstraAnimationClip?,
        animationFrame: Float
    ) {
        objects = sceneObjects.toList()
        bones = rigBones.toList()
        clip = animation
        frame = animationFrame
    }

    fun setFrame(animationFrame: Float) {
        frame = animationFrame
    }

    data class PickResult(
        val objectId: String,
        val componentIndex: Int,
        val localHitPoint: List<Float>,
        val isSkinned: Boolean
    )

    /**
     * CPU ray picker. Called on the GL thread so the scene snapshot and pose matrices
     * match the renderer. Component index is -1 in Object Mode.
     */
    fun pickComponent(
        screenX: Float,
        screenY: Float,
        viewportWidth: Int,
        viewportHeight: Int,
        selectionMode: String
    ): PickResult? {
        if (viewportWidth <= 0 || viewportHeight <= 0) return null

        val eyeX = distance * sin(yaw) * cos(pitch)
        val eyeY = distance * sin(pitch)
        val eyeZ = distance * cos(yaw) * cos(pitch)
        Matrix.setLookAtM(view, 0, eyeX, eyeY, eyeZ, 0f, 0f, 0f, 0f, 1f, 0f)
        Matrix.multiplyMM(viewProjection, 0, projection, 0, view, 0)

        val inverseViewProjection = FloatArray(16)
        if (!Matrix.invertM(inverseViewProjection, 0, viewProjection, 0)) return null
        val ndcX = (screenX / viewportWidth.toFloat()) * 2f - 1f
        val ndcY = 1f - (screenY / viewportHeight.toFloat()) * 2f

        fun unproject(depth: Float): FloatArray {
            val clipPosition = floatArrayOf(ndcX, ndcY, depth, 1f)
            val worldPosition = FloatArray(4)
            Matrix.multiplyMV(worldPosition, 0, inverseViewProjection, 0, clipPosition, 0)
            val w = worldPosition[3].takeIf { kotlin.math.abs(it) > 0.000001f } ?: 1f
            return floatArrayOf(worldPosition[0] / w, worldPosition[1] / w, worldPosition[2] / w)
        }

        val rayOrigin = unproject(-1f)
        val farPoint = unproject(1f)
        val rayDirection = floatArrayOf(
            farPoint[0] - rayOrigin[0],
            farPoint[1] - rayOrigin[1],
            farPoint[2] - rayOrigin[2]
        )
        val directionLength = kotlin.math.sqrt(
            rayDirection[0] * rayDirection[0] +
                rayDirection[1] * rayDirection[1] +
                rayDirection[2] * rayDirection[2]
        ).coerceAtLeast(0.000001f)
        for (axis in 0..2) rayDirection[axis] /= directionLength

        val currentBoneWorld = buildBoneMatrices(bones, clip, frame, applyPose = true)
        val restBoneWorld = buildBoneMatrices(bones, null, 0f, applyPose = false)
        val boneIndices = bones.mapIndexed { index, bone -> bone.name to index }.toMap()
        buildSkinMatrices(bones, currentBoneWorld, restBoneWorld)

        var nearestDistance = Float.POSITIVE_INFINITY
        var bestObject: AstraObject? = null
        var bestTriangle = -1
        var bestPoints: List<FloatArray> = emptyList()
        var bestHit = FloatArray(3)
        var bestModelMatrix = FloatArray(16)
        var bestIsSkinned = false
        var bestVertexIndex = -1

        objects.forEach { obj ->
            val source = if (obj.customVertices.isEmpty()) {
                AstraMeshFactory.create(obj.kind).vertices
            } else {
                obj.customVertices.toFloatArray()
            }
            if (source.size < 18 || source.size % 18 != 0) return@forEach

            val skinned = obj.skinBoneNames.isNotEmpty() &&
                obj.skinJointIndices.isNotEmpty() &&
                obj.skinWeights.isNotEmpty()
            buildTransform(objectLocal, obj.position, obj.rotation, obj.scale)
            val legacyBone = if (!skinned) obj.boneName?.let { currentBoneWorld[it] } else null
            if (skinned) {
                Matrix.setIdentityM(model, 0)
            } else if (legacyBone != null) {
                Matrix.multiplyMM(model, 0, legacyBone, 0, objectLocal, 0)
            } else {
                System.arraycopy(objectLocal, 0, model, 0, 16)
            }

            val triangleCount = source.size / 18
            for (triangleIndex in 0 until triangleCount) {
                val worldPoints = ArrayList<FloatArray>(3)
                for (corner in 0..2) {
                    val vertexIndex = triangleIndex * 3 + corner
                    val offset = vertexIndex * 6
                    val position = floatArrayOf(
                        source[offset], source[offset + 1], source[offset + 2], 1f
                    )
                    val world = if (skinned) {
                        transformSkinnedPosition(obj, vertexIndex, boneIndices, position)
                    } else {
                        val transformed = FloatArray(4)
                        Matrix.multiplyMV(transformed, 0, model, 0, position, 0)
                        floatArrayOf(transformed[0], transformed[1], transformed[2])
                    }
                    worldPoints.add(world)
                }

                val distanceAlongRay = rayTriangleDistance(
                    rayOrigin,
                    rayDirection,
                    worldPoints[0],
                    worldPoints[1],
                    worldPoints[2]
                ) ?: continue

                if (distanceAlongRay < nearestDistance) {
                    nearestDistance = distanceAlongRay
                    bestObject = obj
                    bestTriangle = triangleIndex
                    bestPoints = worldPoints
                    bestHit = floatArrayOf(
                        rayOrigin[0] + rayDirection[0] * distanceAlongRay,
                        rayOrigin[1] + rayDirection[1] * distanceAlongRay,
                        rayOrigin[2] + rayDirection[2] * distanceAlongRay
                    )
                    if (skinned) {
                        var closestCorner = 0
                        var closestSquared = Float.POSITIVE_INFINITY
                        for (corner in 0..2) {
                            val point = worldPoints[corner]
                            val dx = point[0] - bestHit[0]
                            val dy = point[1] - bestHit[1]
                            val dz = point[2] - bestHit[2]
                            val squared = dx * dx + dy * dy + dz * dz
                            if (squared < closestSquared) {
                                closestSquared = squared
                                closestCorner = corner
                            }
                        }
                        bestVertexIndex = triangleIndex * 3 + closestCorner
                    } else {
                        bestVertexIndex = -1
                    }
                    System.arraycopy(model, 0, bestModelMatrix, 0, 16)
                    bestIsSkinned = skinned || obj.boneName != null
                }
            }
        }

        val hitObject = bestObject ?: return null
        val component = if (selectionMode.equals("OBJECT", ignoreCase = true)) {
            -1
        } else {
            val data = if (hitObject.customVertices.isEmpty()) {
                AstraMeshFactory.create(hitObject.kind).vertices.toList()
            } else {
                hitObject.customVertices
            }
            AstraMeshTopology.componentIndexForTriangle(
                data,
                selectionMode,
                bestTriangle,
                bestPoints,
                bestHit
            )
        }
        val localHit = FloatArray(4)
        val inverseModel = FloatArray(16)
        val worldHit = floatArrayOf(bestHit[0], bestHit[1], bestHit[2], 1f)
        val localPoint = if (bestIsSkinned && bestVertexIndex >= 0) {
            transformSkinnedPointToBind(hitObject, bestVertexIndex, boneIndices, worldHit)
                .toList()
        } else if (Matrix.invertM(inverseModel, 0, bestModelMatrix, 0)) {
            Matrix.multiplyMV(localHit, 0, inverseModel, 0, worldHit, 0)
            val w = localHit[3].takeIf { kotlin.math.abs(it) > 0.000001f } ?: 1f
            listOf(localHit[0] / w, localHit[1] / w, localHit[2] / w)
        } else {
            listOf(bestHit[0], bestHit[1], bestHit[2])
        }
        return PickResult(hitObject.id, component, localPoint, bestIsSkinned)
    }


    /**
     * Converts a posed hit back into bind-pose mesh coordinates using the
     * strongest influence on the nearest triangle vertex. This keeps sculpt
     * brush coordinates stable while a rigged character is being previewed.
     */
    private fun transformSkinnedPointToBind(
        obj: AstraObject,
        vertexIndex: Int,
        boneIndices: Map<String, Int>,
        posedPoint: FloatArray
    ): FloatArray {
        var strongestSlot = -1
        var strongestWeight = 0f
        for (slot in 0 until 4) {
            val weight = obj.skinWeights.getOrElse(vertexIndex * 4 + slot) { 0f }
            if (weight > strongestWeight) {
                strongestWeight = weight
                strongestSlot = slot
            }
        }
        if (strongestSlot < 0) return floatArrayOf(posedPoint[0], posedPoint[1], posedPoint[2])
        val localJoint = obj.skinJointIndices.getOrElse(vertexIndex * 4 + strongestSlot) { 0 }
        val boneName = obj.skinBoneNames.getOrNull(localJoint) ?: return floatArrayOf(posedPoint[0], posedPoint[1], posedPoint[2])
        val boneIndex = boneIndices[boneName] ?: return floatArrayOf(posedPoint[0], posedPoint[1], posedPoint[2])
        if (boneIndex !in 0 until MAX_BONES) return floatArrayOf(posedPoint[0], posedPoint[1], posedPoint[2])
        val inverseSkin = FloatArray(16)
        if (!Matrix.invertM(inverseSkin, 0, skinMatrices, boneIndex * 16)) {
            return floatArrayOf(posedPoint[0], posedPoint[1], posedPoint[2])
        }
        val bindPoint = FloatArray(4)
        Matrix.multiplyMV(bindPoint, 0, inverseSkin, 0, posedPoint, 0)
        val w = bindPoint[3].takeIf { kotlin.math.abs(it) > 0.000001f } ?: 1f
        return floatArrayOf(bindPoint[0] / w, bindPoint[1] / w, bindPoint[2] / w)
    }

    private fun transformSkinnedPosition(
        obj: AstraObject,
        vertexIndex: Int,
        boneIndices: Map<String, Int>,
        position: FloatArray
    ): FloatArray {
        val result = FloatArray(3)
        var totalWeight = 0f
        for (slot in 0 until 4) {
            val attributeIndex = vertexIndex * 4 + slot
            val weight = obj.skinWeights.getOrElse(attributeIndex) { 0f }.coerceAtLeast(0f)
            if (weight <= 0f) continue
            val localJoint = obj.skinJointIndices.getOrElse(attributeIndex) { 0 }
            val name = obj.skinBoneNames.getOrNull(localJoint) ?: continue
            val boneIndex = boneIndices[name] ?: continue
            if (boneIndex !in 0 until MAX_BONES) continue
            val transformed = FloatArray(4)
            Matrix.multiplyMV(transformed, 0, skinMatrices, boneIndex * 16, position, 0)
            result[0] += transformed[0] * weight
            result[1] += transformed[1] * weight
            result[2] += transformed[2] * weight
            totalWeight += weight
        }
        if (totalWeight <= 0.00001f) {
            return floatArrayOf(position[0], position[1], position[2])
        }
        if (kotlin.math.abs(totalWeight - 1f) > 0.0001f) {
            for (axis in 0..2) result[axis] /= totalWeight
        }
        return result
    }

    private fun rayTriangleDistance(
        origin: FloatArray,
        direction: FloatArray,
        a: FloatArray,
        b: FloatArray,
        c: FloatArray
    ): Float? {
        val edge1 = floatArrayOf(b[0] - a[0], b[1] - a[1], b[2] - a[2])
        val edge2 = floatArrayOf(c[0] - a[0], c[1] - a[1], c[2] - a[2])
        val p = floatArrayOf(
            direction[1] * edge2[2] - direction[2] * edge2[1],
            direction[2] * edge2[0] - direction[0] * edge2[2],
            direction[0] * edge2[1] - direction[1] * edge2[0]
        )
        val determinant = edge1[0] * p[0] + edge1[1] * p[1] + edge1[2] * p[2]
        if (kotlin.math.abs(determinant) < 0.000001f) return null
        val inverseDeterminant = 1f / determinant
        val tVector = floatArrayOf(origin[0] - a[0], origin[1] - a[1], origin[2] - a[2])
        val u = (tVector[0] * p[0] + tVector[1] * p[1] + tVector[2] * p[2]) * inverseDeterminant
        if (u < 0f || u > 1f) return null
        val q = floatArrayOf(
            tVector[1] * edge1[2] - tVector[2] * edge1[1],
            tVector[2] * edge1[0] - tVector[0] * edge1[2],
            tVector[0] * edge1[1] - tVector[1] * edge1[0]
        )
        val v = (direction[0] * q[0] + direction[1] * q[1] + direction[2] * q[2]) * inverseDeterminant
        if (v < 0f || u + v > 1f) return null
        val distance = (edge2[0] * q[0] + edge2[1] * q[1] + edge2[2] * q[2]) * inverseDeterminant
        return distance.takeIf { it > 0f }
    }

    fun orbit(dx: Float, dy: Float) {
        yaw += dx * 0.008f
        pitch = (pitch + dy * 0.008f).coerceIn(-1.35f, 1.35f)
    }

    fun zoom(factor: Float) {
        distance = (distance * factor).coerceIn(2.5f, 30f)
    }

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        GLES20.glClearColor(0.055f, 0.07f, 0.10f, 1f)
        GLES20.glEnable(GLES20.GL_DEPTH_TEST)
        GLES20.glEnable(GLES20.GL_CULL_FACE)
        program = createProgram(VERTEX_SHADER, FRAGMENT_SHADER)
        aPosition = GLES20.glGetAttribLocation(program, "aPosition")
        aNormal = GLES20.glGetAttribLocation(program, "aNormal")
        aJoints = GLES20.glGetAttribLocation(program, "aJoints")
        aWeights = GLES20.glGetAttribLocation(program, "aWeights")
        uMvp = GLES20.glGetUniformLocation(program, "uMvp")
        uModelView = GLES20.glGetUniformLocation(program, "uModelView")
        uNormalMatrix = GLES20.glGetUniformLocation(program, "uNormalMatrix")
        uView = GLES20.glGetUniformLocation(program, "uView")
        uProjection = GLES20.glGetUniformLocation(program, "uProjection")
        uColor = GLES20.glGetUniformLocation(program, "uColor")
        uMetallic = GLES20.glGetUniformLocation(program, "uMetallic")
        uRoughness = GLES20.glGetUniformLocation(program, "uRoughness")
        uUseSkinning = GLES20.glGetUniformLocation(program, "uUseSkinning")
        uBoneMatrices = GLES20.glGetUniformLocation(program, "uBoneMatrices[0]")
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        GLES20.glViewport(0, 0, width, height)
        Matrix.perspectiveM(projection, 0, 45f, width.toFloat() / height.coerceAtLeast(1), 0.1f, 100f)
    }

    override fun onDrawFrame(gl: GL10?) {
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT)
        val eyeX = distance * sin(yaw) * cos(pitch)
        val eyeY = distance * sin(pitch)
        val eyeZ = distance * cos(yaw) * cos(pitch)
        Matrix.setLookAtM(view, 0, eyeX, eyeY, eyeZ, 0f, 0f, 0f, 0f, 1f, 0f)
        Matrix.multiplyMM(viewProjection, 0, projection, 0, view, 0)
        GLES20.glUseProgram(program)
        GLES20.glUniformMatrix4fv(uView, 1, false, view, 0)
        GLES20.glUniformMatrix4fv(uProjection, 1, false, projection, 0)

        val currentBoneWorld = buildBoneMatrices(bones, clip, frame, applyPose = true)
        val restBoneWorld = buildBoneMatrices(bones, null, 0f, applyPose = false)
        val boneIndices = bones.mapIndexed { index, bone -> bone.name to index }.toMap()
        buildSkinMatrices(bones, currentBoneWorld, restBoneWorld)
        GLES20.glUniformMatrix4fv(uBoneMatrices, MAX_BONES, false, skinMatrices, 0)

        objects.forEach { obj ->
            val hasWeightedSkin = obj.skinBoneNames.isNotEmpty() &&
                obj.skinJointIndices.isNotEmpty() && obj.skinWeights.isNotEmpty()
            buildTransform(objectLocal, obj.position, obj.rotation, obj.scale)
            val legacyBone = if (!hasWeightedSkin) obj.boneName?.let { currentBoneWorld[it] } else null

            if (hasWeightedSkin) {
                Matrix.setIdentityM(model, 0)
            } else if (legacyBone != null) {
                Matrix.multiplyMM(model, 0, legacyBone, 0, objectLocal, 0)
            } else {
                System.arraycopy(objectLocal, 0, model, 0, 16)
            }

            Matrix.multiplyMM(mvp, 0, viewProjection, 0, model, 0)
            Matrix.multiplyMM(modelView, 0, view, 0, model, 0)
            if (Matrix.invertM(inverseNormalMatrix, 0, modelView, 0)) {
                Matrix.transposeM(normalMatrix, 0, inverseNormalMatrix, 0)
            } else {
                Matrix.setIdentityM(normalMatrix, 0)
            }
            GLES20.glUniformMatrix4fv(uMvp, 1, false, mvp, 0)
            GLES20.glUniformMatrix4fv(uModelView, 1, false, modelView, 0)
            GLES20.glUniformMatrix4fv(uNormalMatrix, 1, false, normalMatrix, 0)
            GLES20.glUniform1f(uUseSkinning, if (hasWeightedSkin) 1f else 0f)

            val color = obj.color
            GLES20.glUniform4f(
                uColor,
                color.getOrElse(0) { 0.7f },
                color.getOrElse(1) { 0.7f },
                color.getOrElse(2) { 0.7f },
                color.getOrElse(3) { 1f }
            )
            GLES20.glUniform1f(uMetallic, obj.metallic.coerceIn(0f, 1f))
            GLES20.glUniform1f(uRoughness, obj.roughness.coerceIn(0.04f, 1f))

            val cacheKey = if (obj.customVertices.isEmpty()) "primitive:" + obj.kind else "mesh:" + obj.id
            val revision = if (obj.customVertices.isEmpty()) 0 else obj.meshRevision
            val cached = meshCache[cacheKey]?.takeIf { it.revision == revision } ?: run {
                val source = if (obj.customVertices.isEmpty()) {
                    AstraMeshFactory.create(obj.kind).vertices
                } else {
                    obj.customVertices.toFloatArray()
                }
                require(source.size >= 18 && source.size % 18 == 0) {
                    "Invalid custom mesh for " + obj.name
                }
                val packed = packVertices(source, source.size / 6, obj, boneIndices)
                val buffer = ByteBuffer.allocateDirect(packed.size * 4)
                    .order(ByteOrder.nativeOrder())
                    .asFloatBuffer()
                    .apply { put(packed); position(0) }
                CachedMesh(revision, buffer, source.size / 6).also { meshCache[cacheKey] = it }
            }

            val buffer = cached.buffer
            buffer.position(0)
            GLES20.glEnableVertexAttribArray(aPosition)
            GLES20.glEnableVertexAttribArray(aNormal)
            GLES20.glEnableVertexAttribArray(aJoints)
            GLES20.glEnableVertexAttribArray(aWeights)
            GLES20.glVertexAttribPointer(aPosition, 3, GLES20.GL_FLOAT, false, STRIDE_BYTES, buffer)
            buffer.position(3)
            GLES20.glVertexAttribPointer(aNormal, 3, GLES20.GL_FLOAT, false, STRIDE_BYTES, buffer)
            buffer.position(6)
            GLES20.glVertexAttribPointer(aJoints, 4, GLES20.GL_FLOAT, false, STRIDE_BYTES, buffer)
            buffer.position(10)
            GLES20.glVertexAttribPointer(aWeights, 4, GLES20.GL_FLOAT, false, STRIDE_BYTES, buffer)
            GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, cached.count)
            GLES20.glDisableVertexAttribArray(aPosition)
            GLES20.glDisableVertexAttribArray(aNormal)
            GLES20.glDisableVertexAttribArray(aJoints)
            GLES20.glDisableVertexAttribArray(aWeights)
        }
    }

    private fun packVertices(
        source: FloatArray,
        count: Int,
        obj: AstraObject,
        boneIndices: Map<String, Int>
    ): FloatArray {
        val packed = FloatArray(count * FLOATS_PER_VERTEX)
        for (vertex in 0 until count) {
            val sourceOffset = vertex * 6
            val targetOffset = vertex * FLOATS_PER_VERTEX
            for (component in 0 until 6) packed[targetOffset + component] = source[sourceOffset + component]
            for (slot in 0 until 4) {
                val localJoint = obj.skinJointIndices.getOrElse(vertex * 4 + slot) { 0 }
                val jointName = obj.skinBoneNames.getOrNull(localJoint)
                packed[targetOffset + 6 + slot] = (jointName?.let { boneIndices[it] } ?: 0).toFloat()
                packed[targetOffset + 10 + slot] = obj.skinWeights.getOrElse(vertex * 4 + slot) { 0f }
            }
        }
        return packed
    }

    private fun buildSkinMatrices(
        rigBones: List<AstraBone>,
        current: Map<String, FloatArray>,
        rest: Map<String, FloatArray>
    ) {
        for (i in 0 until MAX_BONES) Matrix.setIdentityM(skinMatrices, i * 16)
        rigBones.take(MAX_BONES).forEachIndexed { index, bone ->
            val currentWorld = current[bone.name] ?: return@forEachIndexed
            val restWorld = rest[bone.name] ?: return@forEachIndexed
            val inverseRest = FloatArray(16)
            if (!Matrix.invertM(inverseRest, 0, restWorld, 0)) return@forEachIndexed
            Matrix.multiplyMM(skinMatrices, index * 16, currentWorld, 0, inverseRest, 0)
        }
    }

    private fun buildBoneMatrices(
        rigBones: List<AstraBone>,
        animation: AstraAnimationClip?,
        currentFrame: Float,
        applyPose: Boolean
    ): Map<String, FloatArray> {
        val byName = rigBones.associateBy { it.name }
        val result = HashMap<String, FloatArray>()
        val visiting = HashSet<String>()

        fun resolve(name: String): FloatArray? {
            result[name]?.let { return it }
            val bone = byName[name] ?: return null
            if (!visiting.add(name)) return null
            val rotation = sampleRotation(animation, name, currentFrame) ?: if (applyPose) bone.poseRotation else bone.rotation
            val translation = sampleTranslation(animation, name, currentFrame) ?: bone.position
            val local = FloatArray(16)
            buildTransform(local, translation, rotation, bone.scale)
            val parent = bone.parent?.let { resolve(it) }
            val world = FloatArray(16)
            if (parent != null) Matrix.multiplyMM(world, 0, parent, 0, local, 0)
            else System.arraycopy(local, 0, world, 0, 16)
            visiting.remove(name)
            result[name] = world
            return world
        }

        rigBones.forEach { resolve(it.name) }
        return result
    }


    private fun sampleTranslation(
        animation: AstraAnimationClip?,
        boneName: String,
        currentFrame: Float
    ): List<Float>? {
        if (animation == null) return null
        val track = animation.keyframes
            .asSequence()
            .filter { it.boneName == boneName && it.translation != null }
            .sortedBy { it.frame }
            .toList()
        if (track.isEmpty()) return null
        val sample = if (animation.loop && animation.durationFrames > 0) {
            currentFrame % animation.durationFrames.toFloat()
        } else {
            currentFrame.coerceIn(0f, animation.durationFrames.toFloat())
        }
        if (sample <= track.first().frame) return track.first().translation
        if (sample >= track.last().frame) return track.last().translation
        val upperIndex = track.indexOfFirst { it.frame >= sample }.coerceAtLeast(1)
        val left = track[upperIndex - 1]
        val right = track[upperIndex]
        val span = (right.frame - left.frame).coerceAtLeast(1)
        val t = ((sample - left.frame) / span).coerceIn(0f, 1f)
        val a = left.translation ?: return null
        val b = right.translation ?: return a
        return List(3) { axis ->
            val av = a.getOrElse(axis) { 0f }
            val bv = b.getOrElse(axis) { av }
            av + (bv - av) * t
        }
    }

    private fun sampleRotation(
        animation: AstraAnimationClip?,
        boneName: String,
        currentFrame: Float
    ): List<Float>? {
        if (animation == null) return null
        val track = animation.keyframes
            .asSequence()
            .filter { it.boneName == boneName }
            .sortedBy { it.frame }
            .toList()
        if (track.isEmpty()) return null
        val sample = if (animation.loop && animation.durationFrames > 0) {
            currentFrame % animation.durationFrames.toFloat()
        } else {
            currentFrame.coerceIn(0f, animation.durationFrames.toFloat())
        }
        if (sample <= track.first().frame) return track.first().rotation
        if (sample >= track.last().frame) return track.last().rotation
        val upperIndex = track.indexOfFirst { it.frame >= sample }.coerceAtLeast(1)
        val left: AstraKeyframe = track[upperIndex - 1]
        val right: AstraKeyframe = track[upperIndex]
        val span = (right.frame - left.frame).coerceAtLeast(1)
        val t = ((sample - left.frame) / span).coerceIn(0f, 1f)
        return List(3) { axis ->
            val a = left.rotation.getOrElse(axis) { 0f }
            val b = right.rotation.getOrElse(axis) { a }
            a + (b - a) * t
        }
    }

    private fun buildTransform(
        target: FloatArray,
        position: List<Float>,
        rotation: List<Float>,
        scale: List<Float>
    ) {
        Matrix.setIdentityM(target, 0)
        Matrix.translateM(target, 0,
            position.getOrElse(0) { 0f },
            position.getOrElse(1) { 0f },
            position.getOrElse(2) { 0f })
        Matrix.rotateM(target, 0, rotation.getOrElse(0) { 0f }, 1f, 0f, 0f)
        Matrix.rotateM(target, 0, rotation.getOrElse(1) { 0f }, 0f, 1f, 0f)
        Matrix.rotateM(target, 0, rotation.getOrElse(2) { 0f }, 0f, 0f, 1f)
        Matrix.scaleM(target, 0,
            scale.getOrElse(0) { 1f },
            scale.getOrElse(1) { 1f },
            scale.getOrElse(2) { 1f })
    }

    private fun createProgram(vertex: String, fragment: String): Int {
        val vertexShader = compileShader(GLES20.GL_VERTEX_SHADER, vertex)
        val fragmentShader = compileShader(GLES20.GL_FRAGMENT_SHADER, fragment)
        val linked = GLES20.glCreateProgram()
        GLES20.glAttachShader(linked, vertexShader)
        GLES20.glAttachShader(linked, fragmentShader)
        GLES20.glLinkProgram(linked)
        val status = IntArray(1)
        GLES20.glGetProgramiv(linked, GLES20.GL_LINK_STATUS, status, 0)
        if (status[0] == 0) {
            val log = GLES20.glGetProgramInfoLog(linked)
            GLES20.glDeleteProgram(linked)
            throw IllegalStateException("OpenGL link failed: $log")
        }
        GLES20.glDeleteShader(vertexShader)
        GLES20.glDeleteShader(fragmentShader)
        return linked
    }

    private fun compileShader(type: Int, source: String): Int {
        val shader = GLES20.glCreateShader(type)
        GLES20.glShaderSource(shader, source)
        GLES20.glCompileShader(shader)
        val status = IntArray(1)
        GLES20.glGetShaderiv(shader, GLES20.GL_COMPILE_STATUS, status, 0)
        if (status[0] == 0) {
            val log = GLES20.glGetShaderInfoLog(shader)
            GLES20.glDeleteShader(shader)
            throw IllegalStateException("OpenGL shader failed: $log")
        }
        return shader
    }

    companion object {
        private const val MAX_BONES = 24
        private const val FLOATS_PER_VERTEX = 14
        private const val STRIDE_BYTES = FLOATS_PER_VERTEX * 4

        private const val VERTEX_SHADER = """
            uniform mat4 uMvp;
            uniform mat4 uModelView;
            uniform mat4 uNormalMatrix;
            uniform mat4 uView;
            uniform mat4 uProjection;
            uniform mat4 uBoneMatrices[24];
            uniform float uUseSkinning;
            attribute vec3 aPosition;
            attribute vec3 aNormal;
            attribute vec4 aJoints;
            attribute vec4 aWeights;
            varying vec3 vNormal;
            varying vec3 vViewPosition;
            void main() {
                if (uUseSkinning > 0.5) {
                    mat4 skin =
                        aWeights.x * uBoneMatrices[int(aJoints.x)] +
                        aWeights.y * uBoneMatrices[int(aJoints.y)] +
                        aWeights.z * uBoneMatrices[int(aJoints.z)] +
                        aWeights.w * uBoneMatrices[int(aJoints.w)];
                    vec4 worldPosition = skin * vec4(aPosition, 1.0);
                    vec4 viewPosition = uView * worldPosition;
                    gl_Position = uProjection * viewPosition;
                    vViewPosition = viewPosition.xyz;
                    vNormal = mat3(uView * skin) * aNormal;
                } else {
                    vec4 viewPosition = uModelView * vec4(aPosition, 1.0);
                    gl_Position = uMvp * vec4(aPosition, 1.0);
                    vViewPosition = viewPosition.xyz;
                    vNormal = mat3(uNormalMatrix) * aNormal;
                }
            }
        """
        private const val FRAGMENT_SHADER = """
            precision mediump float;
            uniform vec4 uColor;
            uniform float uMetallic;
            uniform float uRoughness;
            varying vec3 vNormal;
            varying vec3 vViewPosition;

            const float PI = 3.14159265359;

            float distributionGGX(vec3 n, vec3 h, float roughness) {
                float a = roughness * roughness;
                float a2 = a * a;
                float nDotH = max(dot(n, h), 0.0);
                float nDotH2 = nDotH * nDotH;
                float denominator = nDotH2 * (a2 - 1.0) + 1.0;
                return a2 / max(PI * denominator * denominator, 0.0001);
            }

            float geometrySchlickGGX(float nDotV, float roughness) {
                float r = roughness + 1.0;
                float k = (r * r) / 8.0;
                return nDotV / max(nDotV * (1.0 - k) + k, 0.0001);
            }

            float geometrySmith(vec3 n, vec3 v, vec3 l, float roughness) {
                float nDotV = max(dot(n, v), 0.0);
                float nDotL = max(dot(n, l), 0.0);
                return geometrySchlickGGX(nDotV, roughness) *
                       geometrySchlickGGX(nDotL, roughness);
            }

            vec3 fresnelSchlick(float cosTheta, vec3 f0) {
                return f0 + (1.0 - f0) * pow(1.0 - clamp(cosTheta, 0.0, 1.0), 5.0);
            }

            vec3 evaluateLight(
                vec3 n, vec3 v, vec3 l, vec3 radiance,
                vec3 albedo, vec3 f0, float metallic, float roughness
            ) {
                vec3 h = normalize(v + l);
                float nDotL = max(dot(n, l), 0.0);
                float nDotV = max(dot(n, v), 0.001);
                float ndf = distributionGGX(n, h, roughness);
                float geometry = geometrySmith(n, v, l, roughness);
                vec3 fresnel = fresnelSchlick(max(dot(h, v), 0.0), f0);
                vec3 specular = (ndf * geometry * fresnel) /
                    max(4.0 * nDotV * max(nDotL, 0.001), 0.001);
                vec3 kS = fresnel;
                vec3 kD = (vec3(1.0) - kS) * (1.0 - metallic);
                return (kD * albedo / PI + specular) * radiance * nDotL;
            }

            void main() {
                vec3 n = normalize(vNormal);
                vec3 v = normalize(-vViewPosition);
                vec3 albedo = max(uColor.rgb, vec3(0.0));
                float metallic = clamp(uMetallic, 0.0, 1.0);
                float roughness = clamp(uRoughness, 0.06, 1.0);
                vec3 f0 = mix(vec3(0.04), albedo, metallic);

                vec3 keyLight = normalize(vec3(-0.45, 0.82, 0.58));
                vec3 fillLight = normalize(vec3(0.55, 0.28, -0.62));
                vec3 direct = evaluateLight(
                    n, v, keyLight, vec3(2.8, 2.65, 2.45),
                    albedo, f0, metallic, roughness
                );
                direct += evaluateLight(
                    n, v, fillLight, vec3(0.42, 0.55, 0.78),
                    albedo, f0, metallic, roughness
                );

                vec3 ambient = albedo * vec3(0.035, 0.042, 0.055);
                vec3 color = ambient + direct;
                color = color / (color + vec3(1.0));
                color = pow(max(color, vec3(0.0)), vec3(1.0 / 2.2));
                gl_FragColor = vec4(color, uColor.a);
            }
        """
    }
}
