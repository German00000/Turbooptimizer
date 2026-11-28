package com.turbooptimizer.editor.processing

import android.opengl.GLES20

/** Compilación y enlazado de shaders OpenGL ES 2.0. Debe llamarse desde el hilo que tiene el contexto GL. */
internal object GlPrograms {

    fun build(vertexSrc: String, fragmentSrc: String): Int {
        val vertex = compile(GLES20.GL_VERTEX_SHADER, vertexSrc)
        val fragment = compile(GLES20.GL_FRAGMENT_SHADER, fragmentSrc)
        val prog = GLES20.glCreateProgram()
        GLES20.glAttachShader(prog, vertex)
        GLES20.glAttachShader(prog, fragment)
        GLES20.glLinkProgram(prog)
        val status = IntArray(1)
        GLES20.glGetProgramiv(prog, GLES20.GL_LINK_STATUS, status, 0)
        check(status[0] != 0) { "Error al enlazar shaders: ${GLES20.glGetProgramInfoLog(prog)}" }
        GLES20.glDeleteShader(vertex)
        GLES20.glDeleteShader(fragment)
        return prog
    }

    private fun compile(type: Int, source: String): Int {
        val shader = GLES20.glCreateShader(type)
        GLES20.glShaderSource(shader, source)
        GLES20.glCompileShader(shader)
        val status = IntArray(1)
        GLES20.glGetShaderiv(shader, GLES20.GL_COMPILE_STATUS, status, 0)
        check(status[0] != 0) { "Error de shader: ${GLES20.glGetShaderInfoLog(shader)}" }
        return shader
    }
}
