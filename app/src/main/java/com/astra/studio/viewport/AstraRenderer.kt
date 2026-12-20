package com.astra.studio.viewport

import android.opengl.GLES20
import android.opengl.GLSurfaceView
import android.opengl.Matrix
import com.astra.studio.model.AstraAnimationClip
import com.astra.studio.model.AstraBone
import com.astra.studio.model.AstraKeyframe
import com.astra.studio.model.AstraMeshFactory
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

    private var program = 0
    private var aPosition = 0
    private var aNormal = 0
    private var uMvp = 0
    private var uModel = 0
    private var uColor = 0
    private val meshCache = HashMap<String, Pair<FloatBuffer, Int>>()

    private val projection = FloatArray(16)
    private val view = FloatArray(16)
    private val viewProjection = FloatArray(16)
    private val objectLocal = FloatArray(16)
    private val model = FloatArray(16)
    private val mvp = FloatArray(16)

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
        uMvp = GLES20.glGetUniformLocation(program, "uMvp")
        uModel = GLES20.glGetUniformLocation(program, "uModel")
        uColor = GLES20.glGetUniformLocation(program, "uColor")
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

        val boneWorld = buildBoneMatrices(bones, clip, frame)
        objects.forEach { obj ->
            buildTransform(objectLocal, obj.position, obj.rotation, obj.scale)
            val boneMatrix = obj.boneName?.let { boneWorld[it] }
            if (boneMatrix != null) {
                Matrix.multiplyMM(model, 0, boneMatrix, 0, objectLocal, 0)
            } else {
                System.arraycopy(objectLocal, 0, model, 0, 16)
            }

            Matrix.multiplyMM(mvp, 0, viewProjection, 0, model, 0)
            GLES20.glUniformMatrix4fv(uMvp, 1, false, mvp, 0)
            GLES20.glUniformMatrix4fv(uModel, 1, false, model, 0)
            val color = obj.color
            GLES20.glUniform4f(
                uColor,
                color.getOrElse(0) { 0.7f },
                color.getOrElse(1) { 0.7f },
                color.getOrElse(2) { 0.7f },
                color.getOrElse(3) { 1f }
            )

            val cached = meshCache.getOrPut(obj.kind) {
                val data = AstraMeshFactory.create(obj.kind).vertices
                val buffer = ByteBuffer.allocateDirect(data.size * 4)
                    .order(ByteOrder.nativeOrder())
                    .asFloatBuffer()
                    .apply { put(data); position(0) }
                Pair(buffer, data.size / 6)
            }
            val buffer = cached.first
            buffer.position(0)
            GLES20.glEnableVertexAttribArray(aPosition)
            GLES20.glEnableVertexAttribArray(aNormal)
            GLES20.glVertexAttribPointer(aPosition, 3, GLES20.GL_FLOAT, false, 24, buffer)
            buffer.position(3)
            GLES20.glVertexAttribPointer(aNormal, 3, GLES20.GL_FLOAT, false, 24, buffer)
            GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, cached.second)
            GLES20.glDisableVertexAttribArray(aPosition)
            GLES20.glDisableVertexAttribArray(aNormal)
        }
    }

    private fun buildBoneMatrices(
        rigBones: List<AstraBone>,
        animation: AstraAnimationClip?,
        currentFrame: Float
    ): Map<String, FloatArray> {
        val byName = rigBones.associateBy { it.name }
        val result = HashMap<String, FloatArray>()
        val visiting = HashSet<String>()

        fun resolve(name: String): FloatArray? {
            result[name]?.let { return it }
            val bone = byName[name] ?: return null
            if (!visiting.add(name)) return null
            val rotation = sampleRotation(animation, name, currentFrame) ?: bone.rotation
            val local = FloatArray(16)
            buildTransform(local, bone.position, rotation, bone.scale)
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
        private const val VERTEX_SHADER = """
            uniform mat4 uMvp;
            uniform mat4 uModel;
            attribute vec3 aPosition;
            attribute vec3 aNormal;
            varying vec3 vNormal;
            void main() {
                gl_Position = uMvp * vec4(aPosition, 1.0);
                vNormal = mat3(uModel) * aNormal;
            }
        """
        private const val FRAGMENT_SHADER = """
            precision mediump float;
            uniform vec4 uColor;
            varying vec3 vNormal;
            void main() {
                vec3 n = normalize(vNormal);
                vec3 lightDir = normalize(vec3(-0.4, 0.8, 0.6));
                float diffuse = max(dot(n, lightDir), 0.0);
                float light = 0.28 + diffuse * 0.72;
                gl_FragColor = vec4(uColor.rgb * light, uColor.a);
            }
        """
    }
}
