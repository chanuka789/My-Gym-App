package com.spotter.coach.three

import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.GLES20

/** Asks the graphics chip for its name. It is only shown in the settings, so a problem with one chip can be found faster. */
object Chip {
    val name: String? by lazy {
        runCatching {
            val d = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY); EGL14.eglInitialize(d, IntArray(2), 0, IntArray(2), 0); val c = arrayOfNulls<EGLConfig>(1)
            EGL14.eglChooseConfig(d, intArrayOf(EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT, EGL14.EGL_SURFACE_TYPE, EGL14.EGL_PBUFFER_BIT, EGL14.EGL_NONE), 0, c, 0, 1, IntArray(1), 0)
            val x = EGL14.eglCreateContext(d, c[0], EGL14.EGL_NO_CONTEXT, intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE), 0); val s = EGL14.eglCreatePbufferSurface(d, c[0], intArrayOf(EGL14.EGL_WIDTH, 1, EGL14.EGL_HEIGHT, 1, EGL14.EGL_NONE), 0)
            try { if (EGL14.eglMakeCurrent(d, s, s, x)) GLES20.glGetString(GLES20.GL_RENDERER) else null } finally { EGL14.eglMakeCurrent(d, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT); EGL14.eglDestroySurface(d, s); EGL14.eglDestroyContext(d, x) }
        }.getOrNull()?.takeIf { it.isNotBlank() }
    }
}
