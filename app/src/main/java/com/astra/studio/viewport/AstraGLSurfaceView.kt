package com.astra.studio.viewport

import android.content.Context
import android.opengl.GLSurfaceView
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import com.astra.studio.model.AstraAnimationClip
import com.astra.studio.model.AstraBone
import com.astra.studio.model.AstraObject

class AstraGLSurfaceView(context: Context) : GLSurfaceView(context) {
    private val sceneRenderer = AstraRenderer()
    private var previousX = 0f
    private var previousY = 0f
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

    override fun onTouchEvent(event: MotionEvent): Boolean {
        scaleDetector.onTouchEvent(event)
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                previousX = event.x
                previousY = event.y
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                if (!scaleDetector.isInProgress && event.pointerCount == 1) {
                    sceneRenderer.orbit(event.x - previousX, event.y - previousY)
                    requestRender()
                }
                previousX = event.x
                previousY = event.y
                return true
            }
        }
        return true
    }
}
