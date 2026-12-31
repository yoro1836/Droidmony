package moe.n4tsu.ash

import android.opengl.GLES11Ext.GL_TEXTURE_EXTERNAL_OES
import android.opengl.GLES30.*
import java.nio.ByteBuffer
import kotlin.math.*

/** Copies what HarmonyOS shows into a texture. The GPU does it: the CPU takes so long that HarmonyOS meanwhile draws into the same memory again, and the picture is torn. Made and used in one OpenGL context. */
internal class Copy {
    private external fun bind(memory: Long): Long
    private external fun free(image: Long)
    private val outside = IntArray(1).also { glGenTextures(1, it, 0) }[0]; private val to = IntArray(1).also { glGenFramebuffers(1, it, 0) }[0]; private val v = IntArray(13)
    private val p = program("""#version 300 es
        uniform vec4 at; uniform vec2 part[4]; out vec2 uv; void main() { gl_Position = vec4((at.xy + vec2(gl_VertexID & 1, gl_VertexID >> 1) * at.zw) * 2. - 1., 0, 1); uv = part[gl_VertexID]; }""", """#version 300 es
        #extension GL_OES_EGL_image_external_essl3 : require
        precision highp float; uniform samplerExternalOES from; uniform vec4 plain; uniform vec2 how; in vec2 uv; out vec4 o; void main() { if (plain.a > 0.) o = plain; else { o = texture(from, uv); if (how.y > 0.) o.a = 1.; } o *= how.x; }""")
    private val at = glGetUniformLocation(p, "at"); private val part = glGetUniformLocation(p, "part"); private val plain = glGetUniformLocation(p, "plain"); private val how = glGetUniformLocation(p, "how")

    /** What the screen in front shows, `w` x `h`, its first row first, with all smaller sizes. False: HarmonyOS was faster, or nothing is there. */
    fun take(texture: Int, w: Int, h: Int): Boolean {
        val q = Main.hold(false); if (q == 0L) return false; val pw = Main.panelW.toFloat(); val ph = Main.panelH.toFloat()
        glBindFramebuffer(GL_FRAMEBUFFER, to); glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, texture, 0); glViewport(0, 0, w, h); glDisable(GL_DEPTH_TEST); glDisable(GL_CULL_FACE); glClearColor(0f, 0f, 0f, 1f); glClear(GL_COLOR_BUFFER_BIT)
        glEnable(GL_BLEND); glBlendFuncSeparate(GL_ONE, GL_ONE_MINUS_SRC_ALPHA, GL_ZERO, GL_ONE); glUseProgram(p); glActiveTexture(GL_TEXTURE0); val images = ArrayList<Long>()
        for (i in 0..<64) { val m = Main.layer(q, i, v); if (m == -1L) break; if (m == -2L) continue
            if (m != 0L) { glBindTexture(GL_TEXTURE_EXTERNAL_OES, outside); val e = bind(m); if (e == 0L) continue; images += e; for (k in intArrayOf(GL_TEXTURE_WRAP_S, GL_TEXTURE_WRAP_T)) glTexParameteri(GL_TEXTURE_EXTERNAL_OES, k, GL_CLAMP_TO_EDGE); for (k in intArrayOf(GL_TEXTURE_MIN_FILTER, GL_TEXTURE_MAG_FILTER)) glTexParameteri(GL_TEXTURE_EXTERNAL_OES, k, GL_LINEAR) }
            glUniform4f(at, v[0] / pw, v[1] / ph, v[2] / pw, v[3] / ph); val turn = v[10] shr 2 and 3; val c = FloatArray(8)
            for (k in 0..3) { var x = (k and 1).toFloat(); var y = (k shr 1).toFloat(); repeat(turn) { val o = x; x = y; y = 1 - o }; c[2 * k] = (v[4] + x * v[6]) / max(1, v[8]); c[2 * k + 1] = (v[5] + y * v[7]) / max(1, v[9]) }
            glUniform2fv(part, 4, c, 0); val k = v[11]; if (m == 0L) glUniform4f(plain, (k and 255) / 255f, (k shr 8 and 255) / 255f, (k shr 16 and 255) / 255f, 1f) else glUniform4f(plain, 0f, 0f, 0f, 0f)
            glUniform2f(how, Float.fromBits(v[12]), if (v[10] and 2 != 0) 1f else 0f); glDrawArrays(GL_TRIANGLE_STRIP, 0, 4) }
        glFinish(); val whole = Main.drop(q); for (e in images) free(e); glDisable(GL_BLEND)
        if (whole) { glBindTexture(GL_TEXTURE_2D, texture); glGenerateMipmap(GL_TEXTURE_2D) }; glBindFramebuffer(GL_FRAMEBUFFER, 0); return whole
    }
    /** Nothing is to be seen on it: looks at one of its smallest sizes. */
    fun black(texture: Int, w: Int, h: Int): Boolean { val small = max(0, levels(w, h) - 5); val a = max(1, w shr small); val b = max(1, h shr small); val d = ByteBuffer.allocateDirect(a * b * 4)
        glBindFramebuffer(GL_FRAMEBUFFER, to); glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, texture, small); glReadPixels(0, 0, a, b, GL_RGBA, GL_UNSIGNED_BYTE, d); glBindFramebuffer(GL_FRAMEBUFFER, 0); return (0 until a * b * 4).all { it % 4 == 3 || d[it].toInt() == 0 } }

    companion object {
        init { System.loadLibrary("gpu") }
        fun levels(w: Int, h: Int) = 32 - max(w, h).countLeadingZeroBits()
        fun program(vararg text: String): Int { val p = glCreateProgram(); val ok = IntArray(1)
            for ((i, t) in text.withIndex()) { val s = glCreateShader(if (i == 0) GL_VERTEX_SHADER else GL_FRAGMENT_SHADER); glShaderSource(s, t.trimStart()); glCompileShader(s); glGetShaderiv(s, GL_COMPILE_STATUS, ok, 0); check(ok[0] != 0) { glGetShaderInfoLog(s) }; glAttachShader(p, s); glDeleteShader(s) }
            glLinkProgram(p); glGetProgramiv(p, GL_LINK_STATUS, ok, 0); check(ok[0] != 0) { glGetProgramInfoLog(p) }; return p }
    }
}
