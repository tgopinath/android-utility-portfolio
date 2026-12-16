package com.yourstudio.phonetoolkit.tools

import android.content.Context
import android.opengl.GLES11Ext
import android.opengl.GLES20
import android.opengl.GLSurfaceView
import android.opengl.Matrix
import android.view.Surface
import android.view.WindowManager
import com.google.ar.core.Anchor
import com.google.ar.core.Coordinates2d
import com.google.ar.core.DepthPoint
import com.google.ar.core.Frame
import com.google.ar.core.Plane
import com.google.ar.core.Point
import com.google.ar.core.Session
import com.google.ar.core.TrackingFailureReason
import com.google.ar.core.TrackingState
import com.yourstudio.phonetoolkit.domain.Vec3
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.util.concurrent.ConcurrentLinkedQueue
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10

/** What the AR view tells the screen, about ten times a second. */
data class ArSnapshot(
    val tracking: Boolean = false,
    val hint: String = "Move your phone slowly to find a surface",
    /** A surface is under the centre dot, so a point can be added. */
    val surfaceAtCentre: Boolean = false,
    val points: List<Vec3> = emptyList(),
    /** Where the centre dot meets the surface, for the live distance from the last point. */
    val centre: Vec3? = null,
)

/**
 * Minimal ARCore renderer: camera image as the background, the user's points and the lines between
 * them drawn in the 3D world. Points are ARCore anchors, so they stay put as tracking improves.
 * All GL and Session calls happen on the GL thread; the UI talks to it through [commands].
 */
class ArMeasureRenderer(private val context: Context, private val session: Session, private val onSnapshot: (ArSnapshot) -> Unit) : GLSurfaceView.Renderer {
    sealed interface Command { data object Add : Command; data object Undo : Command; data object Clear : Command }
    val commands = ConcurrentLinkedQueue<Command>()
    @Volatile var closeShape = false

    private val anchors = mutableListOf<Anchor>()
    private var cameraTexture = 0
    private var bgProgram = 0; private var lineProgram = 0
    private val quad = floatBuffer(floatArrayOf(-1f, -1f, 1f, -1f, -1f, 1f, 1f, 1f))
    private val quadUv = floatBuffer(FloatArray(8))
    private var width = 1; private var height = 1
    private val view = FloatArray(16); private val proj = FloatArray(16); private val vp = FloatArray(16)
    private var lastSnapshot = 0L

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        GLES20.glClearColor(0f, 0f, 0f, 1f)
        val tex = IntArray(1); GLES20.glGenTextures(1, tex, 0); cameraTexture = tex[0]
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, cameraTexture)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
        session.setCameraTextureName(cameraTexture)
        bgProgram = program(
            "attribute vec4 a_Pos; attribute vec2 a_Uv; varying vec2 v_Uv; void main() { gl_Position = a_Pos; v_Uv = a_Uv; }",
            "#extension GL_OES_EGL_image_external : require\nprecision mediump float; varying vec2 v_Uv; uniform samplerExternalOES u_Tex; void main() { gl_FragColor = texture2D(u_Tex, v_Uv); }",
        )
        lineProgram = program(
            "uniform mat4 u_Mvp; uniform float u_Size; attribute vec4 a_Pos; void main() { gl_Position = u_Mvp * a_Pos; gl_PointSize = u_Size; }",
            "precision mediump float; uniform vec4 u_Color; void main() { gl_FragColor = u_Color; }",
        )
    }

    override fun onSurfaceChanged(gl: GL10?, w: Int, h: Int) {
        width = w; height = h
        GLES20.glViewport(0, 0, w, h)
        @Suppress("DEPRECATION")
        val rotation = (context.getSystemService(Context.WINDOW_SERVICE) as WindowManager).defaultDisplay?.rotation ?: Surface.ROTATION_0
        session.setDisplayGeometry(rotation, w, h)
    }

    override fun onDrawFrame(gl: GL10?) {
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT)
        val frame = try { session.update() } catch (_: Exception) { return }
        if (frame.hasDisplayGeometryChanged()) {
            quad.position(0); quadUv.position(0)
            frame.transformCoordinates2d(Coordinates2d.OPENGL_NORMALIZED_DEVICE_COORDINATES, quad, Coordinates2d.TEXTURE_NORMALIZED, quadUv)
        }
        if (frame.timestamp == 0L) return
        drawBackground()

        val camera = frame.camera
        val tracking = camera.trackingState == TrackingState.TRACKING
        val centreHit = if (tracking) hitAtCentre(frame) else null
        while (true) {
            when (commands.poll() ?: break) {
                Command.Add -> centreHit?.let { anchors += it.createAnchor() }
                Command.Undo -> anchors.removeLastOrNull()?.detach()
                Command.Clear -> { anchors.forEach { it.detach() }; anchors.clear() }
            }
        }
        val points = anchors.filter { it.trackingState == TrackingState.TRACKING }.map { it.pose.let { p -> Vec3(p.tx().toDouble(), p.ty().toDouble(), p.tz().toDouble()) } }
        val centre = centreHit?.hitPose?.let { Vec3(it.tx().toDouble(), it.ty().toDouble(), it.tz().toDouble()) }
        if (tracking) {
            camera.getProjectionMatrix(proj, 0, 0.05f, 100f)
            camera.getViewMatrix(view, 0)
            Matrix.multiplyMM(vp, 0, proj, 0, view, 0)
            drawPoints(points, centre)
        }

        val now = System.currentTimeMillis()
        if (now - lastSnapshot > 100) {
            lastSnapshot = now
            val hint = when {
                tracking && centreHit == null -> "Point the centre dot at a surface"
                tracking -> if (anchors.isEmpty()) "Tap + to add the first point" else "Move to the next point and tap +"
                camera.trackingFailureReason == TrackingFailureReason.INSUFFICIENT_LIGHT -> "Too dark: turn on a light"
                camera.trackingFailureReason == TrackingFailureReason.EXCESSIVE_MOTION -> "Move more slowly"
                camera.trackingFailureReason == TrackingFailureReason.INSUFFICIENT_FEATURES -> "Point at something with more texture or detail"
                else -> "Move your phone slowly to find a surface"
            }
            onSnapshot(ArSnapshot(tracking, hint, centreHit != null, points, centre))
        }
    }

    /** First real surface under the centre of the screen: a detected plane, an oriented feature point or a depth point. */
    private fun hitAtCentre(frame: Frame) = frame.hitTest(width / 2f, height / 2f).firstOrNull { hit ->
        when (val t = hit.trackable) {
            is Plane -> t.isPoseInPolygon(hit.hitPose) && hit.distance > 0
            is Point -> t.orientationMode == Point.OrientationMode.ESTIMATED_SURFACE_NORMAL
            is DepthPoint -> true
            else -> false
        }
    }

    private fun drawBackground() {
        GLES20.glDisable(GLES20.GL_DEPTH_TEST); GLES20.glDepthMask(false)
        GLES20.glUseProgram(bgProgram)
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, cameraTexture)
        GLES20.glUniform1i(GLES20.glGetUniformLocation(bgProgram, "u_Tex"), 0)
        val pos = GLES20.glGetAttribLocation(bgProgram, "a_Pos"); val uv = GLES20.glGetAttribLocation(bgProgram, "a_Uv")
        quad.position(0); quadUv.position(0)
        GLES20.glVertexAttribPointer(pos, 2, GLES20.GL_FLOAT, false, 0, quad)
        GLES20.glVertexAttribPointer(uv, 2, GLES20.GL_FLOAT, false, 0, quadUv)
        GLES20.glEnableVertexAttribArray(pos); GLES20.glEnableVertexAttribArray(uv)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
        GLES20.glDisableVertexAttribArray(pos); GLES20.glDisableVertexAttribArray(uv)
        GLES20.glDepthMask(true)
    }

    private fun drawPoints(points: List<Vec3>, centre: Vec3?) {
        GLES20.glUseProgram(lineProgram)
        GLES20.glUniformMatrix4fv(GLES20.glGetUniformLocation(lineProgram, "u_Mvp"), 1, false, vp, 0)
        val color = GLES20.glGetUniformLocation(lineProgram, "u_Color"); val size = GLES20.glGetUniformLocation(lineProgram, "u_Size")
        val pos = GLES20.glGetAttribLocation(lineProgram, "a_Pos")
        fun draw(list: List<Vec3>, mode: Int, r: Float, g: Float, b: Float, px: Float) {
            if (list.isEmpty()) return
            val buf = floatBuffer(list.flatMap { listOf(it.x.toFloat(), it.y.toFloat(), it.z.toFloat()) }.toFloatArray())
            GLES20.glUniform4f(color, r, g, b, 1f); GLES20.glUniform1f(size, px)
            GLES20.glVertexAttribPointer(pos, 3, GLES20.GL_FLOAT, false, 0, buf)
            GLES20.glEnableVertexAttribArray(pos)
            GLES20.glDrawArrays(mode, 0, list.size)
            GLES20.glDisableVertexAttribArray(pos)
        }
        GLES20.glLineWidth(6f)
        val path = if (closeShape && points.size >= 3) points + points.first() else points
        draw(path, GLES20.GL_LINE_STRIP, 1f, 1f, 1f, 1f)
        if (centre != null && points.isNotEmpty() && !closeShape) draw(listOf(points.last(), centre), GLES20.GL_LINES, 1f, 0.8f, 0.2f, 1f)
        draw(points, GLES20.GL_POINTS, 0.25f, 0.55f, 1f, 28f)
        centre?.let { draw(listOf(it), GLES20.GL_POINTS, 1f, 0.8f, 0.2f, 20f) }
    }

    fun release() { anchors.forEach { it.detach() }; anchors.clear() }

    private fun floatBuffer(a: FloatArray): FloatBuffer =
        ByteBuffer.allocateDirect(a.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer().apply { put(a); position(0) }

    private fun program(vs: String, fs: String): Int {
        fun shader(type: Int, src: String) = GLES20.glCreateShader(type).also { GLES20.glShaderSource(it, src); GLES20.glCompileShader(it) }
        return GLES20.glCreateProgram().also { p ->
            GLES20.glAttachShader(p, shader(GLES20.GL_VERTEX_SHADER, vs)); GLES20.glAttachShader(p, shader(GLES20.GL_FRAGMENT_SHADER, fs)); GLES20.glLinkProgram(p)
        }
    }
}
