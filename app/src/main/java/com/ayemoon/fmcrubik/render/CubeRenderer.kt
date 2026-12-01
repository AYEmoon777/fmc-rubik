package com.ayemoon.fmcrubik.render

import android.opengl.GLES20
import android.opengl.GLSurfaceView
import android.opengl.Matrix
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.util.concurrent.ConcurrentLinkedQueue
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/**
 * OpenGL ES 2.0 cube renderer.
 *
 * 26 cubies, each tracked by an integer grid position (-1..1 per axis) and a rotation
 * matrix. Layer turns animate with easing; the turning layer glows. A solved celebration
 * plays a rainbow brightness wave plus a scale bounce. Touch orbiting is delegated from
 * the GLSurfaceView via [orbit].
 */
class CubeRenderer : GLSurfaceView.Renderer {

    private class Cubie(gx0: Int, gy0: Int, gz0: Int) {
        var gx = gx0
        var gy = gy0
        var gz = gz0
        val m = FloatArray(16)
        val faceColor = IntArray(6) { DARK }
    }

    private var cubies: List<Cubie> = createSolved()

    private class Anim(val moveId: Int, val startMs: Long, val durationMs: Long) {
        val face = moveId / 3
        val quarters = when (moveId % 3) { 0 -> 1; 1 -> 2; else -> 3 }
        val targetAngle = -90f * quarters
    }

    @Volatile
    private var anim: Anim? = null

    private val queue = ConcurrentLinkedQueue<Pair<Int, Long>>()

    @Volatile
    private var pendingCelebrate = false
    private var celebrateStartMs = 0L

    @Volatile
    var yaw = -28f
    @Volatile
    var pitch = 22f

    fun orbit(dx: Float, dy: Float) {
        yaw += dx * 0.35f
        pitch = (pitch + dy * 0.35f).coerceIn(-85f, 85f)
    }

    /** Queue an animated move (move id, duration ms). */
    fun enqueueMove(id: Int, durationMs: Long) {
        queue.add(id to durationMs.coerceIn(80L, 2000L))
    }

    /** Update the live facelet colors shown on the 3D projection panels (D, L, B). */
    fun setFacelets(f: IntArray) {
        panelFacelets = f.copyOf(54)
    }

    /** Clear all state and instantly apply [seq] to the display cube. */
    fun resetAndApply(seq: List<Int>) {
        queue.clear()
        anim = null
        pendingCelebrate = false
        cubies = createSolved()
        for (id in seq) commitMove(id)
    }

    /** Schedule the solved celebration; it starts once the move queue drains. */
    fun celebrate() {
        pendingCelebrate = true
    }

    // ---------- GL lifecycle ----------

    private var program = 0
    private var aPos = 0
    private var aNormal = 0
    private var uVP = 0
    private var uModel = 0
    private var uNormalM = 0
    private var uColor = 0
    private var uGlow = 0
    private var uRainbow = 0
    private var uTime = 0
    private var uScale = 0
    private var uEye = 0
    private var baseBuffer: FloatBuffer? = null
    private var stickerBuffer: FloatBuffer? = null
    private var vertexCount = 0
    private val cellM = FloatArray(16)
    private val cellM2 = FloatArray(16)

    @Volatile
    private var panelFacelets = IntArray(54) { i -> i / 9 }
    private val panelBase = Array(3) { FloatArray(16) }
    private val panelFaces = intArrayOf(3, 4, 5)

    private var bgProgram = 0
    private var bgPos = 0
    private var bgTop = 0
    private var bgBottom = 0
    private var bgBuffer: FloatBuffer? = null

    private val pMatrix = FloatArray(16)
    private val vMatrix = FloatArray(16)
    private val vpMatrix = FloatArray(16)
    private val tmpM = FloatArray(16)
    private val tmpM2 = FloatArray(16)
    private val rotM = FloatArray(16)

    // face base matrices: local face -> world-aligned quad, sticker and dark variants
    private val faceSticker = Array(6) { FloatArray(16) }
    private val faceDark = Array(6) { FloatArray(16) }

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        GLES20.glClearColor(0.05f, 0.06f, 0.09f, 1f)
        GLES20.glEnable(GLES20.GL_DEPTH_TEST)
        GLES20.glEnable(GLES20.GL_CULL_FACE)
        GLES20.glCullFace(GLES20.GL_BACK)

        program = buildProgram()
        aPos = GLES20.glGetAttribLocation(program, "aPos")
        aNormal = GLES20.glGetAttribLocation(program, "aNormal")
        uVP = GLES20.glGetUniformLocation(program, "uVP")
        uModel = GLES20.glGetUniformLocation(program, "uModel")
        uNormalM = GLES20.glGetUniformLocation(program, "uNormalM")
        uColor = GLES20.glGetUniformLocation(program, "uColor")
        uGlow = GLES20.glGetUniformLocation(program, "uGlow")
        uRainbow = GLES20.glGetUniformLocation(program, "uRainbow")
        uTime = GLES20.glGetUniformLocation(program, "uTime")
        uScale = GLES20.glGetUniformLocation(program, "uScale")
        uEye = GLES20.glGetUniformLocation(program, "uEye")

        bgProgram = buildBgProgram()
        bgPos = GLES20.glGetAttribLocation(bgProgram, "aPos")
        bgTop = GLES20.glGetUniformLocation(bgProgram, "uTop")
        bgBottom = GLES20.glGetUniformLocation(bgProgram, "uBottom")
        val bgVerts = floatArrayOf(
            -1f, -1f, 1f, -1f, 1f, 1f,
            -1f, -1f, 1f, 1f, -1f, 1f
        )
        bgBuffer = ByteBuffer.allocateDirect(bgVerts.size * 4)
            .order(ByteOrder.nativeOrder())
            .asFloatBuffer()
            .also { it.put(bgVerts); it.position(0) }

        vertexCount = 6
        baseBuffer = makeQuad(0.495f)
        stickerBuffer = makeQuad(0.40f)

        for (f in 0 until 6) {
            buildFaceMatrix(faceSticker[f], f, 0.507f)
            buildFaceMatrix(faceDark[f], f, 0.50f)
        }
        buildPanelMatrix(panelBase[0], 0f, -2.35f, 0f, -90f, 1f, 0f)
        buildPanelMatrix(panelBase[1], -2.55f, 0f, 0f, 90f, 0f, 1f)
        buildPanelMatrix(panelBase[2], 2.3f, 0f, -1.6f, -55f, 0f, 1f)
    }

    private fun makeQuad(half: Float): FloatBuffer {
        val v = floatArrayOf(
            -half, -half, 0f, 0f, 0f, 1f,
            half, -half, 0f, 0f, 0f, 1f,
            half, half, 0f, 0f, 0f, 1f,
            -half, -half, 0f, 0f, 0f, 1f,
            half, half, 0f, 0f, 0f, 1f,
            -half, half, 0f, 0f, 0f, 1f
        )
        return ByteBuffer.allocateDirect(v.size * 4)
            .order(ByteOrder.nativeOrder())
            .asFloatBuffer()
            .also { it.put(v); it.position(0) }
    }

    private fun buildPanelMatrix(out: FloatArray, px: Float, py: Float, pz: Float, angle: Float, ax: Float, ay: Float) {
        Matrix.setIdentityM(out, 0)
        Matrix.translateM(out, 0, px, py, pz)
        Matrix.rotateM(out, 0, angle, ax, ay, 0f)
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        GLES20.glViewport(0, 0, width, height)
        val aspect = if (height == 0) 1f else width.toFloat() / height
        Matrix.perspectiveM(pMatrix, 0, 45f, aspect, 0.1f, 100f)
    }

    override fun onDrawFrame(gl: GL10?) {
        val now = System.currentTimeMillis()
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT)

        stepAnimations(now)

        val pitchRad = Math.toRadians(pitch.toDouble())
        val yawRad = Math.toRadians(yaw.toDouble())
        val dist = 8.2f
        val ex = (dist * cos(pitchRad) * sin(yawRad)).toFloat()
        val ey = (dist * sin(pitchRad)).toFloat()
        val ez = (dist * cos(pitchRad) * cos(yawRad)).toFloat()
        Matrix.setLookAtM(vMatrix, 0, ex, ey, ez, 0f, 0f, 0f, 0f, 1f, 0f)
        Matrix.multiplyMM(vpMatrix, 0, pMatrix, 0, vMatrix, 0)

        GLES20.glDisable(GLES20.GL_DEPTH_TEST)
        val bqb = bgBuffer
        if (bqb != null) {
            GLES20.glUseProgram(bgProgram)
            bqb.position(0)
            GLES20.glVertexAttribPointer(bgPos, 2, GLES20.GL_FLOAT, false, 8, bqb)
            GLES20.glEnableVertexAttribArray(bgPos)
            GLES20.glUniform3f(bgTop, 0.075f, 0.105f, 0.19f)
            GLES20.glUniform3f(bgBottom, 0.020f, 0.027f, 0.055f)
            GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, 6)
            GLES20.glDisableVertexAttribArray(bgPos)
        }
        GLES20.glEnable(GLES20.GL_DEPTH_TEST)

        val a = anim
        val layerFace = a?.face ?: -1

        var rainbow = 0f
        var scale = 1f
        val elapsed = (now - celebrateStartMs) / 1000f
        if (elapsed in 0f..3.5f) {
            val amp = sin(Math.PI * elapsed / 3.5).toFloat()
            rainbow = amp
            scale = 1f + 0.06f * abs(sin(elapsed * 6.0).toDouble()).toFloat() * amp
        }

        GLES20.glUseProgram(program)
        GLES20.glUniformMatrix4fv(uVP, 1, false, vpMatrix, 0)
        GLES20.glUniform1f(uRainbow, rainbow)
        GLES20.glUniform1f(uTime, now / 1000f)
        GLES20.glUniform1f(uScale, scale)
        GLES20.glUniform3f(uEye, ex, ey, ez)

        val base = baseBuffer ?: return
        val sticker = stickerBuffer ?: return

        val list = cubies
        for (c in list) {
            val inLayer = layerFace >= 0 && inLayer(c, layerFace)
            val glow = if (inLayer && a != null) {
                val t = ((now - a.startMs).toFloat() / a.durationMs).coerceIn(0f, 1f)
                0.85f * (1f - t)
            } else 0f
            Matrix.setIdentityM(cellM, 0)
            cellM[12] = c.gx.toFloat()
            cellM[13] = c.gy.toFloat()
            cellM[14] = c.gz.toFloat()
            Matrix.multiplyMM(cellM2, 0, cellM, 0, c.m, 0)
            for (lf in 0 until 6) {
                wn[0] = c.m[0] * DIRS[lf][0] + c.m[4] * DIRS[lf][1] + c.m[8] * DIRS[lf][2]
                wn[1] = c.m[1] * DIRS[lf][0] + c.m[5] * DIRS[lf][1] + c.m[9] * DIRS[lf][2]
                wn[2] = c.m[2] * DIRS[lf][0] + c.m[6] * DIRS[lf][1] + c.m[10] * DIRS[lf][2]
                val dot = c.gx * wn[0] + c.gy * wn[1] + c.gz * wn[2]
                val exterior = dot > 0.9f
                if (inLayer && a != null) {
                    Matrix.setIdentityM(rotM, 0)
                    Matrix.rotateM(rotM, 0, animAngle(a, now), AXIS[a.face][0], AXIS[a.face][1], AXIS[a.face][2])
                    Matrix.multiplyMM(tmpM2, 0, rotM, 0, cellM2, 0)
                } else {
                    System.arraycopy(cellM2, 0, tmpM2, 0, 16)
                }
                Matrix.multiplyMM(tmpM, 0, tmpM2, 0, faceDark[lf], 0)
                drawQuad(base, tmpM, COLORS[DARK], glow)
                if (exterior) {
                    Matrix.multiplyMM(tmpM, 0, tmpM2, 0, faceSticker[lf], 0)
                    drawQuad(sticker, tmpM, COLORS[c.faceColor[lf]], glow)
                }
            }
        }
        drawPanels()
        GLES20.glDisableVertexAttribArray(aPos)
        GLES20.glDisableVertexAttribArray(aNormal)
    }

    private fun drawQuad(buf: FloatBuffer, model: FloatArray, col: FloatArray, glow: Float) {
        buf.position(0)
        GLES20.glVertexAttribPointer(aPos, 3, GLES20.GL_FLOAT, false, 24, buf)
        GLES20.glEnableVertexAttribArray(aPos)
        buf.position(3)
        GLES20.glVertexAttribPointer(aNormal, 3, GLES20.GL_FLOAT, false, 24, buf)
        GLES20.glEnableVertexAttribArray(aNormal)
        GLES20.glUniformMatrix4fv(uModel, 1, false, model, 0)
        normalM[0] = model[0]; normalM[1] = model[1]; normalM[2] = model[2]
        normalM[3] = model[4]; normalM[4] = model[5]; normalM[5] = model[6]
        normalM[6] = model[8]; normalM[7] = model[9]; normalM[8] = model[10]
        GLES20.glUniformMatrix3fv(uNormalM, 1, false, normalM, 0)
        GLES20.glUniform3f(uColor, col[0], col[1], col[2])
        GLES20.glUniform1f(uGlow, glow)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, vertexCount)
    }

    private fun drawPanels() {
        val sticker = stickerBuffer ?: return
        val pf = panelFacelets
        GLES20.glUniform1f(uScale, 1f)
        GLES20.glUniform1f(uGlow, 0f)
        for (p in 0 until 3) {
            for (r in 0 until 3) {
                for (cc in 0 until 3) {
                    Matrix.setIdentityM(cellM, 0)
                    cellM[12] = (cc - 1) * 0.9f
                    cellM[13] = (1 - r) * 0.9f
                    Matrix.multiplyMM(tmpM, 0, panelBase[p], 0, cellM, 0)
                    val idx = panelFaces[p] * 9 + r * 3 + cc
                    drawQuad(sticker, tmpM, COLORS[pf.getOrElse(idx) { DARK }], 0f)
                }
            }
        }
    }

    private val wn = FloatArray(3)
    private val normalM = FloatArray(9)

    // ---------- animation ----------

    private fun stepAnimations(now: Long) {
        val a = anim
        if (a != null) {
            if (now - a.startMs >= a.durationMs) {
                commitMove(a.moveId)
                anim = null
            } else {
                return
            }
        }
        if (pendingCelebrate && queue.isEmpty()) {
            pendingCelebrate = false
            celebrateStartMs = now
        }
        val next = queue.poll()
        if (next != null) {
            anim = Anim(next.first, now, next.second)
        }
    }

    private fun animAngle(a: Anim, now: Long): Float {
        val t = ((now - a.startMs).toFloat() / a.durationMs).coerceIn(0f, 1f)
        val e = if (t < 0.5f) 4f * t * t * t else 1f - pow3(-2f * t + 2f) / 2f
        return a.targetAngle * e
    }

    private fun pow3(x: Float): Float = x * x * x

    private fun inLayer(c: Cubie, face: Int): Boolean = when (face) {
        0 -> c.gy == 1
        1 -> c.gx == 1
        2 -> c.gz == 1
        3 -> c.gy == -1
        4 -> c.gx == -1
        else -> c.gz == -1
    }

    /** Instantly commit a move to the cubie grid/orientations. */
    private fun commitMove(id: Int) {
        val face = id / 3
        val n = when (id % 3) { 0 -> 1; 1 -> 2; else -> 3 }
        Matrix.setIdentityM(rotM, 0)
        Matrix.rotateM(rotM, 0, -90f * n, AXIS[face][0], AXIS[face][1], AXIS[face][2])
        for (c in cubies) {
            if (!inLayer(c, face)) continue
            Matrix.multiplyMM(tmpM, 0, rotM, 0, c.m, 0)
            System.arraycopy(tmpM, 0, c.m, 0, 16)
            repeat(n) { rotateGrid(c, face) }
        }
    }

    /** One quarter-turn step (-90 deg about the face's outward axis) on integer grid coords. */
    private fun rotateGrid(c: Cubie, face: Int) {
        when (face) {
            0 -> { val x = c.gx; c.gx = -c.gz; c.gz = x }
            1 -> { val y = c.gy; c.gy = c.gz; c.gz = -y }
            2 -> { val x = c.gx; c.gx = c.gy; c.gy = -x }
            3 -> { val x = c.gx; c.gx = c.gz; c.gz = -x }
            4 -> { val y = c.gy; c.gy = -c.gz; c.gz = y }
            else -> { val x = c.gx; c.gx = -c.gy; c.gy = x }
        }
    }

    // ---------- setup helpers ----------

    private fun createSolved(): List<Cubie> {
        val out = ArrayList<Cubie>(26)
        for (x in -1..1) for (y in -1..1) for (z in -1..1) {
            if (x == 0 && y == 0 && z == 0) continue
            val c = Cubie(x, y, z)
            Matrix.setIdentityM(c.m, 0)
            c.faceColor[0] = if (x == 1) FACE_R else DARK
            c.faceColor[1] = if (x == -1) FACE_L else DARK
            c.faceColor[2] = if (y == 1) FACE_U else DARK
            c.faceColor[3] = if (y == -1) FACE_D else DARK
            c.faceColor[4] = if (z == 1) FACE_F else DARK
            c.faceColor[5] = if (z == -1) FACE_B else DARK
            out.add(c)
        }
        return out
    }

    private fun buildFaceMatrix(out: FloatArray, localFace: Int, offset: Float) {
        Matrix.setIdentityM(out, 0)
        val d = DIRS[localFace]
        Matrix.translateM(out, 0, d[0] * offset, d[1] * offset, d[2] * offset)
        when (localFace) {
            0 -> Matrix.rotateM(out, 0, 90f, 0f, 1f, 0f)
            1 -> Matrix.rotateM(out, 0, -90f, 0f, 1f, 0f)
            2 -> Matrix.rotateM(out, 0, -90f, 1f, 0f, 0f)
            3 -> Matrix.rotateM(out, 0, 90f, 1f, 0f, 0f)
            4 -> Unit
            else -> Matrix.rotateM(out, 0, 180f, 0f, 1f, 0f)
        }
    }

    private fun buildProgram(): Int {
        val vs = """
            attribute vec3 aPos;
            attribute vec3 aNormal;
            uniform mat4 uVP;
            uniform mat4 uModel;
            uniform mat3 uNormalM;
            uniform float uScale;
            uniform vec3 uEye;
            varying vec3 vNormal;
            varying vec3 vPos;
            void main() {
                vec4 world = uModel * vec4(aPos, 1.0);
                world.xyz *= uScale;
                vPos = world.xyz;
                vNormal = uNormalM * aNormal;
                gl_Position = uVP * world;
            }
        """.trimIndent()
        val fs = """
            precision mediump float;
            varying vec3 vNormal;
            varying vec3 vPos;
            uniform vec3 uColor;
            uniform vec3 uEye;
            uniform float uGlow;
            uniform float uRainbow;
            uniform float uTime;
            void main() {
                vec3 n = normalize(vNormal);
                vec3 lightDir = normalize(vec3(0.4, 0.85, 0.5));
                float diff = max(dot(n, lightDir), 0.0);
                float fill = max(dot(n, normalize(vec3(-0.6, -0.2, 0.4))), 0.0);
                vec3 viewDir = normalize(uEye - vPos);
                vec3 h = normalize(lightDir + viewDir);
                float spec = pow(max(dot(n, h), 0.0), 40.0) * 0.45;
                vec3 c = uColor * (0.40 + 0.60 * diff) + uColor * fill * 0.12;
                c += vec3(spec);
                c = mix(c, vec3(1.0, 0.85, 0.35), uGlow * 0.55);
                float wave = sin(uTime * 5.0 - (vPos.x + vPos.y + vPos.z) * 1.5);
                c *= 1.0 + uRainbow * 0.4 * wave;
                c += uRainbow * vec3(
                    0.30 * (0.5 + 0.5 * wave),
                    0.18 * (0.5 - 0.5 * wave),
                    0.25 * (0.5 + 0.5 * sin(uTime * 3.0 + vPos.x))
                );
                gl_FragColor = vec4(c, 1.0);
            }
        """.trimIndent()

        val vShader = compileShader(GLES20.GL_VERTEX_SHADER, vs)
        val fShader = compileShader(GLES20.GL_FRAGMENT_SHADER, fs)
        val p = GLES20.glCreateProgram()
        GLES20.glAttachShader(p, vShader)
        GLES20.glAttachShader(p, fShader)
        GLES20.glLinkProgram(p)
        return p
    }

    private fun compileShader(type: Int, src: String): Int {
        val s = GLES20.glCreateShader(type)
        GLES20.glShaderSource(s, src)
        GLES20.glCompileShader(s)
        return s
    }

    private fun buildBgProgram(): Int {
        val vs = """
            attribute vec2 aPos;
            varying vec2 vUV;
            void main() {
                vUV = aPos * 0.5 + 0.5;
                gl_Position = vec4(aPos, 0.9999, 1.0);
            }
        """.trimIndent()
        val fs = """
            precision mediump float;
            varying vec2 vUV;
            uniform vec3 uTop;
            uniform vec3 uBottom;
            void main() {
                vec3 c = mix(uBottom, uTop, smoothstep(0.0, 1.0, vUV.y));
                float v = length(vUV - vec2(0.5, 0.62));
                c += vec3(0.030, 0.045, 0.085) * max(1.0 - v * 1.6, 0.0);
                gl_FragColor = vec4(c, 1.0);
            }
        """.trimIndent()
        val vShader = compileShader(GLES20.GL_VERTEX_SHADER, vs)
        val fShader = compileShader(GLES20.GL_FRAGMENT_SHADER, fs)
        val p = GLES20.glCreateProgram()
        GLES20.glAttachShader(p, vShader)
        GLES20.glAttachShader(p, fShader)
        GLES20.glLinkProgram(p)
        return p
    }

    companion object {
        // local face indices: 0:+x 1:-x 2:+y 3:-y 4:+z 5:-z
        val DIRS = arrayOf(
            intArrayOf(1, 0, 0), intArrayOf(-1, 0, 0),
            intArrayOf(0, 1, 0), intArrayOf(0, -1, 0),
            intArrayOf(0, 0, 1), intArrayOf(0, 0, -1)
        )

        // move faces: 0 U, 1 R, 2 F, 3 D, 4 L, 5 B -> outward axis
        val AXIS = arrayOf(
            floatArrayOf(0f, 1f, 0f), floatArrayOf(1f, 0f, 0f), floatArrayOf(0f, 0f, 1f),
            floatArrayOf(0f, -1f, 0f), floatArrayOf(-1f, 0f, 0f), floatArrayOf(0f, 0f, -1f)
        )

        const val DARK = 6
        const val FACE_U = 0
        const val FACE_R = 1
        const val FACE_F = 2
        const val FACE_D = 3
        const val FACE_L = 4
        const val FACE_B = 5

        val COLORS = arrayOf(
            floatArrayOf(0.95f, 0.95f, 0.95f),
            floatArrayOf(0.85f, 0.10f, 0.10f),
            floatArrayOf(0.05f, 0.65f, 0.20f),
            floatArrayOf(0.95f, 0.85f, 0.05f),
            floatArrayOf(0.95f, 0.45f, 0.05f),
            floatArrayOf(0.10f, 0.30f, 0.90f),
            floatArrayOf(0.07f, 0.07f, 0.08f)
        )
    }
}
