package moe.n4tsu.ash

import android.content.pm.ActivityInfo
import android.graphics.BitmapFactory
import android.opengl.*
import android.opengl.GLES30.*
import android.os.SystemClock
import android.util.Log
import android.view.Surface
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.ViewGroup
import android.view.WindowManager
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.math.*

/**
 * The phone in one's hand opens or closes: between HarmonyOS' two screens a Mate X7 is drawn that carries both pictures. It begins with exactly the picture that is seen and ends with exactly the one that comes.
 * Everything of it is there only while it moves: one mesh, drawn with one call, straight to a surface that lies over HarmonyOS' own.
 */
internal class Flip private constructor(private val m: Main, private val open: Boolean) : SurfaceHolder.Callback2 {
    private val view = SurfaceView(m); @Volatile private var width = 0; @Volatile private var height = 0; @Volatile private var turned = 0; @Volatile private var over = false; private val there = CountDownLatch(1); private val ask = Object(); private var wanted = 0; private var drawn = 0; private var moved = 0L
    private val fold = Main.fold!!; private val starts = m.display?.rotation ?: 0
    /** The side the phone lies on when it is open or was open: that of Android's window, else how it is held. */
    private val side = if (starts % 2 == 1) starts else if (m.natural == 0 && m.shake.side() != 0) m.shake.side() else Surface.ROTATION_90

    private fun aside(on: Boolean) { for (v in listOf(m.knob, m.overlay)) v?.animate()?.alpha(if (on) 0f else 1f)?.setDuration(120)?.start() }
    private fun begin() {
        aside(true); view.setZOrderMediaOverlay(true); view.holder.addCallback(this); view.setOnTouchListener { _, _ -> true }
        m.window.attributes = m.window.attributes.apply { rotationAnimation = WindowManager.LayoutParams.ROTATION_ANIMATION_JUMPCUT }
        (m.view.parent as ViewGroup).let { it.addView(view, it.indexOfChild(m.view) + 1, ViewGroup.LayoutParams(-1, -1)) }
        Thread({ try { run() } catch (e: Exception) { Log.w("msh", "fold", e) }; m.h.post(::end) }, "fold").start()
    }
    override fun surfaceCreated(h: SurfaceHolder) {}
    override fun surfaceChanged(h: SurfaceHolder, f: Int, w: Int, hh: Int) { synchronized(ask) { width = w; height = hh; turned = m.display?.rotation ?: 0; moved = System.nanoTime() }; there.countDown() }
    /** Android waits here with the turned window until the phone is drawn for it. */
    override fun surfaceRedrawNeeded(h: SurfaceHolder) { synchronized(ask) { val n = ++wanted; val t = SystemClock.uptimeMillis() + 300; while (!over && drawn < n && there.count == 0L && SystemClock.uptimeMillis() < t) ask.wait(20) } }
    override fun surfaceDestroyed(h: SurfaceHolder) { synchronized(ask) { over = true; ask.notifyAll() } }

    @Volatile private var changed = false; private var before = 0L
    /** HarmonyOS changes its screen, below the phone that is drawn. What the new one showed when it was last used does not count. */
    private fun change() { if (!changed) { m.unfolds(open); before = Main.shown(); changed = true } }
    private fun end() { over = true; change(); (view.parent as? ViewGroup)?.removeView(view); m.window.attributes = m.window.attributes.apply { rotationAnimation = WindowManager.LayoutParams.ROTATION_ANIMATION_ROTATE }; m.turns(); aside(false); now = null; Main.hinge() }

    // ---- drawing ----
    private fun texture(unit: Int, kind: Int, repeats: Boolean, small: Int = GL_LINEAR): Int { val t = IntArray(1); glGenTextures(1, t, 0); glActiveTexture(GL_TEXTURE0 + unit); glBindTexture(kind, t[0]); val w = if (repeats) GL_REPEAT else GL_CLAMP_TO_EDGE
        for (k in intArrayOf(GL_TEXTURE_WRAP_S, GL_TEXTURE_WRAP_T, GL_TEXTURE_WRAP_R)) glTexParameteri(kind, k, w); glTexParameteri(kind, GL_TEXTURE_MIN_FILTER, small); glTexParameteri(kind, GL_TEXTURE_MAG_FILTER, GL_LINEAR); return t[0] }
    private fun room(unit: Int, w: Int, h: Int) = texture(unit, GL_TEXTURE_2D, false, GL_LINEAR_MIPMAP_LINEAR).also { glTexStorage2D(GL_TEXTURE_2D, Copy.levels(w, h), GL_RGBA8, w, h) }
    /** No picture needs more dots than the window has. */
    private fun size(inner: Boolean): IntArray { val w = if (inner) fold.panelW else fold.outerW; val h = if (inner) fold.panelH else fold.outerH; val k = min(1f, min(width, height).toFloat() / min(w, h)); return intArrayOf((w * k).roundToInt(), (h * k).roundToInt()) }

    private fun run() {
        if (!there.await(1, TimeUnit.SECONDS)) return; val began = SystemClock.uptimeMillis()
        val d = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY); EGL14.eglInitialize(d, IntArray(1), 0, IntArray(1), 0); val c = arrayOfNulls<EGLConfig>(1); val n = IntArray(1)
        for (samples in intArrayOf(4, 0)) { EGL14.eglChooseConfig(d, intArrayOf(EGL14.EGL_RENDERABLE_TYPE, EGLExt.EGL_OPENGL_ES3_BIT_KHR, EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8, EGL14.EGL_BLUE_SIZE, 8, EGL14.EGL_DEPTH_SIZE, 24, EGL14.EGL_SAMPLES, samples, EGL14.EGL_NONE), 0, c, 0, 1, n, 0); if (n[0] > 0) break }
        val first = if (EGL14.eglQueryString(d, EGL14.EGL_EXTENSIONS).orEmpty().contains("EGL_IMG_context_priority")) intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 3, 0x3100, 0x3101, EGL14.EGL_NONE) else intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 3, EGL14.EGL_NONE) // before HarmonyOS, which draws its whole other screen meanwhile
        val x = EGL14.eglCreateContext(d, c[0], EGL14.EGL_NO_CONTEXT, first, 0); val s = EGL14.eglCreateWindowSurface(d, c[0], view.holder.surface, intArrayOf(EGL14.EGL_NONE), 0)
        // the second context brings the pictures of the new screen in while the first one draws
        val y = EGL14.eglCreateContext(d, c[0], x, intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 3, EGL14.EGL_NONE), 0); val none = EGL14.eglCreatePbufferSurface(d, c[0], intArrayOf(EGL14.EGL_WIDTH, 1, EGL14.EGL_HEIGHT, 1, EGL14.EGL_NONE), 0); var carrier: Thread? = null
        try { check(EGL14.eglMakeCurrent(d, s, s, x)) { "no surface: ${EGL14.eglGetError()}" }; val old = if (open) 2 else 3; val new = 5 - old; size(!open).let { (w, h) -> val c = Copy(); val t = room(old, w, h); var n = 0; while (!c.take(t, w, h)) if (++n > 20) return }
            val p = Copy.program(text("fold.vert"), text("fold.frag")); glUseProgram(p); val u = { name: String -> glGetUniformLocation(p, name) }
            val b = ByteBuffer.wrap(m.assets.open("fold/body.mesh").readBytes()).order(ByteOrder.LITTLE_ENDIAN); val points = b.getInt(); val corners = b.getInt(); val wide = b.getInt(); val cube = b.getInt()
            fun part(size: Int): ByteBuffer { val z = b.slice().order(ByteOrder.LITTLE_ENDIAN); z.limit(size); b.position(b.position() + size); return ByteBuffer.allocateDirect(size).order(ByteOrder.nativeOrder()).put(z).flip() as ByteBuffer }
            val v = IntArray(2); glGenBuffers(2, v, 0); glBindBuffer(GL_ARRAY_BUFFER, v[0]); glBufferData(GL_ARRAY_BUFFER, points * 12, part(points * 12), GL_STATIC_DRAW); glBindBuffer(GL_ELEMENT_ARRAY_BUFFER, v[1]); glBufferData(GL_ELEMENT_ARRAY_BUFFER, corners * 2, part(corners * 2), GL_STATIC_DRAW); b.position(b.position() + 3 and 3.inv())
            for (i in 0..2) glEnableVertexAttribArray(i); glVertexAttribIPointer(0, 3, GL_SHORT, 12, 0); glVertexAttribIPointer(1, 2, GL_UNSIGNED_BYTE, 12, 6); glVertexAttribPointer(2, 2, GL_SHORT, true, 12, 8)
            texture(1, GL_TEXTURE_2D, false); glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA16F, wide, 8, 0, GL_RGBA, GL_HALF_FLOAT, part(wide * 64)); texture(4, GL_TEXTURE_3D, false); glTexImage3D(GL_TEXTURE_3D, 0, GL_RGB10_A2, cube, cube, cube, 0, GL_RGBA, GL_UNSIGNED_INT_2_10_10_10_REV, part(cube * cube * cube * 4))
            for ((name, k) in listOf("at" to 30, "light" to 30, "away" to 30, "boxAt" to 5, "boxX" to 5, "boxY" to 5, "boxZ" to 5, "boxC" to 5)) glUniform3fv(u(name), k, part(k * 12).asFloatBuffer()); glUniform2fv(u("boxS"), 5, part(40).asFloatBuffer())
            texture(0, GL_TEXTURE_2D, true, GL_LINEAR_MIPMAP_LINEAR); BitmapFactory.decodeStream(m.assets.open("fold/leather.png"), null, BitmapFactory.Options().apply { inPremultiplied = false }).let { GLUtils.texImage2D(GL_TEXTURE_2D, 0, it, 0) }; glGenerateMipmap(GL_TEXTURE_2D)
            for ((i, name) in listOf("leather", "tables", "outside", "inside", "tone").withIndex()) glUniform1i(u(name), i)
            glEnable(GL_DEPTH_TEST); glEnable(GL_CULL_FACE); val where = listOf("phone", "eye", "cam", "camIn", "fold", "round_", "body_", "back", "glow", "outer", "inner", "turn", "built").associateWith(u)
            val arrived = java.util.concurrent.atomic.AtomicInteger(0); var has = false; var seen = 0f; var frames = 0; var slow = 0L; var start = 0L; var last = 0L; val long = if (open) 2300f else 1600f; var t = 0f; var pace = 1f; var asked = 0L
            while (!over) {
                val w: Int; val h: Int; val r: Int; val need: Int; val turnedAt: Long; synchronized(ask) { w = width; h = height; r = turned; need = wanted; turnedAt = moved }
                arrived.getAndSet(0).takeIf { it != 0 }?.let { glActiveTexture(GL_TEXTURE0 + new); glBindTexture(GL_TEXTURE_2D, it); has = true }
                val at = System.nanoTime(); val ms = if (start == 0L) 0f else (at - last) / 1e6f; last = at; if (start != 0L) { frames++; slow = max(slow, (ms * 1e6f).toLong()) }
                // HarmonyOS needs up to a second for its other screen: the phone then takes its time as well
                val late = t > .6f && !has && at - start < (long + 1500) * 1e6f; pace += ((if (late) .25f else 1f) - pace) * min(1f, ms / 80); t = min(if (late) .97f else 1f, t + ms / long * pace); if (has) seen = min(1f, seen + ms / 130)
                val angle = draw(where, if (open) t else 1 - t, w, h, r, seen); glDrawElements(GL_TRIANGLES, corners, GL_UNSIGNED_SHORT, 0); glInvalidateFramebuffer(GL_FRAMEBUFFER, 1, intArrayOf(GL_DEPTH), 0)
                if (!EGL14.eglSwapBuffers(d, s)) break; synchronized(ask) { drawn = max(drawn, need); ask.notifyAll() }
                if (start == 0L) { Log.i("msh", "fold: first picture after ${SystemClock.uptimeMillis() - began} ms"); start = at; carrier = Thread { bring(d, y, none, new, arrived) }.apply { start() } }
                bend(angle)
                if (t >= 1f) { if (asked == 0L) { asked = at; Log.i("msh", "fold: $frames pictures in ${(at - start) / 1000000} ms, the longest took ${slow / 100000 / 10.0} ms"); m.h.post { change(); if (open) m.requestedOrientation = if (side == Surface.ROTATION_270) ActivityInfo.SCREEN_ORIENTATION_REVERSE_LANDSCAPE else ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE else m.turns() } }
                    // the window turns below the picture, or need not
                    else if (at - max(asked, turnedAt) > 250000000 && (!open || w > h) || at - asked > 1200000000) break }
            }
        } finally { over = true; carrier?.join(1000); EGL14.eglMakeCurrent(d, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT); EGL14.eglDestroySurface(d, s); EGL14.eglDestroySurface(d, none); EGL14.eglDestroyContext(d, y); EGL14.eglDestroyContext(d, x); EGL14.eglReleaseThread() }
    }
    private fun text(name: String) = m.assets.open("fold/$name").readBytes().decodeToString()
    private var told = -1f; private var toldAt = 0L; private var asks = false
    /** HarmonyOS hears the angle of the phone that is drawn. It changes its screen by itself: opening as soon as the magnet lets go, closing at 70 degrees; the window has to be ready for the other one then. The magnet lets go at once: HarmonyOS needs a second until something is on the inner screen. */
    private fun bend(angle: Float) { if (!asks && (open || angle <= 70)) { asks = true; m.h.post(::change) }
        val to = if (open) (if (changed) max(angle, Main.SHUT + 1) else 0f) else if (changed) angle else max(angle, 71f); val at = System.nanoTime(); if (to == told || at - toldAt < 16000000 && to != 0f && to != 180f) return; told = to; toldAt = at; Main.bends(to) }
    /** What HarmonyOS shows on the screen that comes, each new picture until the end. Three textures take turns: one is drawn from, one waits, one is filled. */
    private fun bring(d: EGLDisplay, y: EGLContext, none: EGLSurface, unit: Int, to: java.util.concurrent.atomic.AtomicInteger) { try { if (!EGL14.eglMakeCurrent(d, none, none, y)) return
        val (w, h) = size(open); val c = Copy(); val t = IntArray(3) { room(unit, w, h) }; var had = -1L; var k = 0; var lit = false
        while (!over) { val n = if (changed) Main.shown() else before; if (n == before || n == had || !c.take(t[k], w, h)) { SystemClock.sleep(3); continue }
            had = n; if (!lit) { lit = !c.black(t[k], w, h); if (!lit) { SystemClock.sleep(30); continue }; Log.i("msh", "fold: the other screen after ${n - before} pictures") }; glFinish(); to.set(t[k]); k = (k + 1) % 3; SystemClock.sleep(12) }
        EGL14.eglMakeCurrent(d, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT); EGL14.eglReleaseThread() } catch (e: Exception) { Log.w("msh", "fold", e) } }

    /** The phone at s, 0 closed and 1 open. All of it is in the phone's own upright frame, `r` is how Android's window stands in it. Returns the angle between its halves. */
    private fun draw(u: Map<String, Int>, s: Float, w: Int, h: Int, r: Int, seen: Float): Float {
        val lies = r % 2 == 1; val asp = if (lies) h.toFloat() / w else w.toFloat() / h; val p = path(s, asp, if (side == Surface.ROTATION_270) 1 else -1); glViewport(0, 0, w, h); glClear(GL_DEPTH_BUFFER_BIT or GL_COLOR_BUFFER_BIT)
        val (co, si) = when (r) { 1 -> 0f to 1f; 2 -> -1f to 0f; 3 -> 0f to -1f; else -> 1f to 0f }; val near = 5f; val far = 3000f; val g = 1 / TAN; val a = FloatArray(16); a[0] = co * g / asp; a[1] = si * g / asp; a[4] = -si * g; a[5] = co * g; a[10] = (far + near) / (near - far); a[11] = -1f; a[14] = 2 * far * near / (near - far)
        val e = FloatArray(16); val back = FloatArray(16); Matrix.setIdentityM(back, 0); back[14] = -p.far; Matrix.multiplyMM(e, 0, a, 0, back, 0); val f = p.phone; val c = floatArrayOf(-f[12], -f[13], p.far - f[14])
        glUniformMatrix4fv(u["phone"]!!, 1, false, f, 0); glUniformMatrix4fv(u["eye"]!!, 1, false, e, 0); glUniform3f(u["cam"]!!, 0f, 0f, p.far); glUniform3f(u["camIn"]!!, f[0] * c[0] + f[1] * c[1] + f[2] * c[2], f[4] * c[0] + f[5] * c[1] + f[6] * c[2], f[8] * c[0] + f[9] * c[1] + f[10] * c[2])
        glUniform1f(u["fold"]!!, p.fold); glUniform1f(u["round_"]!!, mix(9f, .1f, p.last)); glUniform1f(u["body_"]!!, ease(0f, .1f, s) * (1 - p.last)); glUniform1f(u["back"]!!, 1 - p.last); glUniformMatrix2fv(u["turn"]!!, 1, false, floatArrayOf(co, si, -si, co), 0)
        val o = 1 - p.fold / PI.toFloat(); glUniform2f(u["glow"]!!, (if (open) 1f else seen) * (1 - ease(.45f, .8f, o)), (if (open) seen else 1f) * ease(.05f, .35f, o))
        // at both ends the picture has exactly its own shape, between them that of the glass
        val near0 = ease(0f, .22f, s); glUniform4f(u["outer"]!!, OUT_W, mix(OUT_W / asp, OUT_H, near0), 0f, 0f); glUniform4f(u["inner"]!!, mix(IN_W, IN_H * fold.innerW / fold.innerH, p.last), IN_H, 0f, 0f)
        val b = floatArrayOf(1f, 0f, 0f, 1f); repeat(fold.mount) { val q = b.copyOf(); b[0] = -q[1]; b[1] = q[0]; b[2] = -q[3]; b[3] = q[2] }; glUniformMatrix2fv(u["built"]!!, 1, false, b, 0); return 180 * o
    }
    private class Pose(val fold: Float, val far: Float, val last: Float, val phone: FloatArray)
    /** The movement: the phone goes away from the eye, once round so that its back is seen (only when it opens), lies down on its side while it unfolds, and comes near again until its inner screen fills the width. Closing it goes the short way. */
    private fun path(s: Float, asp: Float, to: Int): Pose { val o: Float; val turn: Float; val roll: Float; val away: Float; val near: Float; val last: Float; val tilt: Float
        if (open) { val p = ease(.02f, .86f, s); turn = 360 * (p - .55f / (2 * PI.toFloat()) * sin(2 * PI.toFloat() * (p - .5f))); o = ease(.36f, .95f, s); roll = 90 * ease(.42f, .98f, s); away = ease(0f, .2f, s) * (1 - ease(.78f, 1f, s)); near = ease(0f, .22f, s); last = ease(.8f, 1f, s); tilt = 9 * away }
        else { o = ease(.42f, .99f, s); turn = -24 * ease(0f, .25f, s) + 30 * ease(.3f, .75f, s) - 6 * ease(.75f, 1f, s); roll = 90 * ease(.2f, .95f, s); away = ease(0f, .25f, s) * (1 - ease(.75f, 1f, s)); near = ease(0f, .25f, s); last = ease(.78f, 1f, s); tilt = 13 * away }
        val a = Math.toRadians(roll.toDouble()).toFloat(); val wide = mix(HALF, HALF * 2, ease(0f, .85f, o)); val x = cos(a) * wide + sin(a) * HIGH; val y = sin(a) * wide + cos(a) * HIGH; val fits = max(y / 2 / TAN, x / 2 / TAN / asp)
        val d0 = OUT_W / 2 / TAN / asp; val d1 = IN_H / 2 / TAN / asp; val dm = min(fits * mix(1.2f, 1.07f, o), 985f); val far = mix(mix(d0, dm, near), d1, last); val cx = mix(HALF / 2, 0f, ease(0f, .9f, o)); val cz = mix(mix(AXIS * 2 + FACE + .335f, AXIS, near), mix(AXIS, FACE + .06f, o), ease(0f, .3f, o))
        val f = FloatArray(16); Matrix.setIdentityM(f, 0); Matrix.rotateM(f, 0, tilt, 1f, 0f, 0f); Matrix.rotateM(f, 0, roll * to, 0f, 0f, 1f); Matrix.rotateM(f, 0, turn, 0f, 1f, 0f); Matrix.translateM(f, 0, -cx, 0f, -cz); return Pose(PI.toFloat() * (1 - o), far, last, f) }

    companion object {
        /* millimetres: the phone's height, half its width, the hinge's axis and the inner face behind it; the two screens */
        private const val HIGH = 156.8f; private const val HALF = 72.1f; private const val AXIS = 2.5f; private const val FACE = 2.25f; private const val OUT_W = 66.6f; private const val OUT_H = 150.8f; private const val IN_W = 137.2f; private const val IN_H = 149.9f; private const val TAN = 12f / 62
        private fun mix(a: Float, b: Float, t: Float) = a + (b - a) * t
        private fun ease(a: Float, b: Float, x: Float): Float { val t = ((x - a) / (b - a)).coerceIn(0f, 1f); return t * t * t * (t * (6 * t - 15) + 10) }
        @Volatile private var now: Flip? = null
        /** Whether it is shown; if not, the caller changes the screen at once. */
        @JvmStatic fun play(m: Main, open: Boolean): Boolean { if (now != null) return true; if (!android.animation.ValueAnimator.areAnimatorsEnabled()) return false; now = Flip(m, open).apply { begin() }; return true }
        @JvmStatic fun plays() = now != null
        @JvmStatic fun stop() { now?.over = true }
    }
}
