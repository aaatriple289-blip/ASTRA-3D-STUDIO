package com.astra.studio.viewport

import android.content.Context
import android.opengl.GLSurfaceView
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.ViewConfiguration
import com.astra.studio.model.AstraAnimationClip
import com.astra.studio.model.AstraBone
import com.astra.studio.model.AstraObject

class AstraGLSurfaceView(context: Context) : GLSurfaceView(context) {
    private val sceneRenderer = AstraRenderer()
    private var previousX = 0f
    private var previousY = 0f
    private var downX = 0f
    private var downY = 0f
    private var movedSinceDown = false
    private var lastSculptX = 0f
    private var lastSculptY = 0f
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    @Volatile private var pickMode = "OBJECT"
    @Volatile private var pickListener: ((AstraRenderer.PickResult) -> Unit)? = null
    private val scaleDetector = ScaleGestureDetector(context,
        object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
            override fun onScale(detector: ScaleGestureDetector): Boolean {
                sceneRenderer.zoom(1f / detector.scaleFactor)
                requestRender()
                return true
            }
        })

    init {
        setEGLContextClientVersion(2)
        setRenderer(sceneRenderer)
        renderMode = RENDERMODE_WHEN_DIRTY
        preserveEGLContextOnPause = true
    }

    fun syncScene(
        objects: List<AstraObject>,
        bones: List<AstraBone>,
        animation: AstraAnimationClip?,
        frame: Float
    ) {
        sceneRenderer.setScene(objects, bones, animation, frame)
        requestRender()
    }

    fun updateAnimationFrame(frame: Float) {
        sceneRenderer.setFrame(frame)
        requestRender()
    }

    fun configurePicking(editorMode: String, selectionMode: String) {
        pickMode = when (editorMode.uppercase()) {
            "EDIT" -> selectionMode
            "SCULPT" -> "SCULPT"
            "WEIGHT_PAINT" -> "WEIGHT_PAINT"
            else -> "OBJECT"
        }
    }

    fun setPickListener(listener: ((AstraRenderer.PickResult) -> Unit)?) {
        pickListener = listener
    }

    private fun queuePick(x: Float, y: Float) {
        val mode = if (pickMode == "SCULPT" || pickMode == "WEIGHT_PAINT") "OBJECT" else pickMode
        queueEvent {
            val hit = sceneRenderer.pickComponent(x, y, width, height, mode)
            if (hit != null) post { pickListener?.invoke(hit) }
        }
        requestRender()
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        scaleDetector.onTouchEvent(event)
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                parent?.requestDisallowInterceptTouchEvent(true)
                previousX = event.x
                previousY = event.y
                downX = event.x
                downY = event.y
                lastSculptX = event.x
                lastSculptY = event.y
                movedSinceDown = false
                return true
            }
            MotionEvent.ACTION_POINTER_DOWN -> {
                movedSinceDown = true
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                val dxFromDown = event.x - downX
                val dyFromDown = event.y - downY
                if (dxFromDown * dxFromDown + dyFromDown * dyFromDown > touchSlop * touchSlop) {
                    movedSinceDown = true
                }
                if (!scaleDetector.isInProgress && event.pointerCount == 1 && movedSinceDown) {
                    if (pickMode == "SCULPT" || pickMode == "WEIGHT_PAINT") {
                        val dx = event.x - lastSculptX
                        val dy = event.y - lastSculptY
                        if (dx * dx + dy * dy >= 9f) {
                            queuePick(event.x, event.y)
                            lastSculptX = event.x
                            lastSculptY = event.y
                        }
                    } else {
                        sceneRenderer.orbit(event.x - previousX, event.y - previousY)
                        requestRender()
                    }
                }
                previousX = event.x
                previousY = event.y
                return true
            }
            MotionEvent.ACTION_UP -> {
                parent?.requestDisallowInterceptTouchEvent(false)
                if (!scaleDetector.isInProgress && (!movedSinceDown || pickMode == "SCULPT" || pickMode == "WEIGHT_PAINT")) {
                    queuePick(event.x, event.y)
                }
                return true
            }
            MotionEvent.ACTION_CANCEL -> {
                parent?.requestDisallowInterceptTouchEvent(false)
                movedSinceDown = true
                return true
            }
        }
        return true
    }
}
