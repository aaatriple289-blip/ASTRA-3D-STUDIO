package com.astra.studio.viewport
import android.opengl.GLES20
import android.opengl.GLSurfaceView
import android.opengl.Matrix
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
    private var program = 0
    private var aPosition = 0
    private var aNormal = 0
    private var uMvp = 0
    private var uModel = 0
    private var uColor = 0
    private val meshCache = HashMap<String, Pair<FloatBuffer, Int>>()
    private val projection = FloatArray(16)
    private val view = FloatArray(16)
    private val vp = FloatArray(16)
    private val model = FloatArray(16)
    private val mvp = FloatArray(16)
    @Volatile private var yaw = 0.65f
    @Volatile private var pitch = 0.32f
    @Volatile private var distance = 7f

    fun setScene(value: List<AstraObject>) { objects = value.toList() }
    fun orbit(dx: Float, dy: Float) {
        yaw += dx * 0.008f
        pitch = (pitch + dy * 0.008f).coerceIn(-1.35f, 1.35f)
    }
    fun zoom(factor: Float) { distance = (distance * factor).coerceIn(2.5f, 24f) }

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        GLES20.glClearColor(0.055f, 0.07f, 0.10f, 1f)
        GLES20.glEnable(GLES20.GL_DEPTH_TEST)
        program = createProgram(VERTEX_SHADER, FRAGMENT_SHADER)
        aPosition = GLES20.glGetAttribLocation(program, "aPosition")
        aNormal = GLES20.glGetAttribLocation(program, "aNormal")
        uMvp = GLES20.glGetUniformLocation(program, "uMvp")
        uModel = GLES20.glGetUniformLocation(program, "uModel")
        uColor = GLES20.glGetUniformLocation(program, "uColor")
    }

    override fun onSurfaceChanged(gl: GL10?, w: Int, h: Int) {
        GLES20.glViewport(0, 0, w, h)
        Matrix.perspectiveM(projection, 0, 45f, w.toFloat() / h.coerceAtLeast(1), 0.1f, 100f)
    }

    override fun onDrawFrame(gl: GL10?) {
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT)
        val eyeX = distance * sin(yaw) * cos(pitch)
        val eyeY = distance * sin(pitch)
        val eyeZ = distance * cos(yaw) * cos(pitch)
        Matrix.setLookAtM(view, 0, eyeX, eyeY, eyeZ, 0f, 0f, 0f, 0f, 1f, 0f)
        Matrix.multiplyMM(vp, 0, projection, 0, view, 0)
        GLES20.glUseProgram(program)

        objects.forEach { obj ->
            Matrix.setIdentityM(model, 0)
            Matrix.translateM(model, 0, obj.position[0], obj.position[1], obj.position[2])
            Matrix.rotateM(model, 0, obj.rotation[0], 1f, 0f, 0f)
            Matrix.rotateM(model, 0, obj.rotation[1], 0f, 1f, 0f)
            Matrix.rotateM(model, 0, obj.rotation[2], 0f, 0f, 1f)
            Matrix.scaleM(model, 0, obj.scale[0], obj.scale[1], obj.scale[2])
            Matrix.multiplyMM(mvp, 0, vp, 0, model, 0)
            GLES20.glUniformMatrix4fv(uMvp, 1, false, mvp, 0)
            GLES20.glUniformMatrix4fv(uModel, 1, false, model, 0)
            GLES20.glUniform4f(uColor, obj.color.getOrElse(0) { 0.7f }, obj.color.getOrElse(1) { 0.7f },
                obj.color.getOrElse(2) { 0.7f }, obj.color.getOrElse(3) { 1f })
            val cached = meshCache.getOrPut(obj.kind) {
                val data = AstraMeshFactory.create(obj.kind).vertices
                val buffer = ByteBuffer.allocateDirect(data.size * 4)
                    .order(ByteOrder.nativeOrder()).asFloatBuffer().apply { put(data); position(0) }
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

    private fun createProgram(vertex: String, fragment: String): Int {
        val vs = compileShader(GLES20.GL_VERTEX_SHADER, vertex)
        val fs = compileShader(GLES20.GL_FRAGMENT_SHADER, fragment)
        val result = GLES20.glCreateProgram()
        GLES20.glAttachShader(result, vs)
        GLES20.glAttachShader(result, fs)
        GLES20.glLinkProgram(result)
        val status = IntArray(1)
        GLES20.glGetProgramiv(result, GLES20.GL_LINK_STATUS, status, 0)
        if (status[0] == 0) {
            val log = GLES20.glGetProgramInfoLog(result)
            GLES20.glDeleteProgram(result)
            throw IllegalStateException("GL program link failed: " + log)
        }
        GLES20.glDeleteShader(vs); GLES20.glDeleteShader(fs)
        return result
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
            throw IllegalStateException("GL shader compile failed: " + log)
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
