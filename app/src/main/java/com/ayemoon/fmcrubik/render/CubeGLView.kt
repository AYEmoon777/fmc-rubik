package com.ayemoon.fmcrubik.render

import android.content.Context
import android.opengl.GLSurfaceView
import android.view.MotionEvent

class CubeGLView(context: Context) : GLSurfaceView(context) {

    val renderer = CubeRenderer()
    private var lastX = 0f
    private var lastY = 0f

    init {
        setEGLContextClientVersion(2)
        setRenderer(renderer)
        renderMode = RENDERMODE_CONTINUOUSLY
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.action) {
            MotionEvent.ACTION_DOWN -> {
                lastX = event.x
                lastY = event.y
            }
            MotionEvent.ACTION_MOVE -> {
                renderer.orbit(event.x - lastX, event.y - lastY)
                lastX = event.x
                lastY = event.y
            }
        }
        return true
    }
}
