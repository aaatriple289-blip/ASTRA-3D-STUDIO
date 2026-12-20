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
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    @Volatile private var pickMode = "OBJECT"
    @Volatile private var pickListener: ((String, Int) -> Unit)? = null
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

    fun configurePicking(editMode: Boolean, selectionMode: String) {
        pickMode = if (editMode) selectionMode else "OBJECT"
    }

    fun setPickListener(listener: ((String, Int) -> Unit)?) {
        pickListener = listener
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
                    sceneRenderer.orbit(event.x - previousX, event.y - previousY)
                    requestRender()
                }
                previousX = event.x
                previousY = event.y
                return true
            }
            MotionEvent.ACTION_UP -> {
                if (!movedSinceDown && !scaleDetector.isInProgress) {
                    val tapX = event.x
                    val tapY = event.y
                    val mode = pickMode
                    queueEvent {
                        val hit = sceneRenderer.pickComponent(tapX, tapY, width, height, mode)
                        if (hit != null) {
                            post { pickListener?.invoke(hit.objectId, hit.componentIndex) }
                        }
                    }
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
