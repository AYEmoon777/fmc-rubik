package com.ayemoon.fmcrubik.core

/**
 * Cubie-level 3x3x3 cube model (Kociemba representation).
 *
 * Corners: 0 URF, 1 UFL, 2 ULB, 3 UBR, 4 DFR, 5 DLF, 6 DBL, 7 DRB
 * Edges:   0 UR, 1 UF, 2 UL, 3 UB, 4 DR, 5 DF, 6 DL, 7 DB, 8 FR, 9 FL, 10 BL, 11 BR
 * Faces:   0 U, 1 R, 2 F, 3 D, 4 L, 5 B
 */
class CubieCube(
    var cp: IntArray = IntArray(8) { it },
    var co: IntArray = IntArray(8),
    var ep: IntArray = IntArray(12) { it },
    var eo: IntArray = IntArray(12)
) : Cloneable {

    public override fun clone(): CubieCube = CubieCube(cp.copyOf(), co.copyOf(), ep.copyOf(), eo.copyOf())

    fun isSolved(): Boolean {
        for (i in 0 until 8) { if (cp[i] != i || co[i] != 0) return false }
        for (i in 0 until 12) { if (ep[i] != i || eo[i] != 0) return false }
        return true
    }

    /** this = this * move (apply move on the right). */
    fun applyMove(m: CubieCube) {
        val newCp = IntArray(8); val newCo = IntArray(8)
        val newEp = IntArray(12); val newEo = IntArray(12)
        for (i in 0 until 8) {
            val ori = m.cp[i]
            newCp[i] = cp[ori]
            var c = co[ori] + m.co[i]
            newCo[i] = if (c >= 3) c - 3 else c
        }
        for (i in 0 until 12) {
            val ori = m.ep[i]
            newEp[i] = ep[ori]
            newEo[i] = (eo[ori] + m.eo[i]) and 1
        }
        System.arraycopy(newCp, 0, cp, 0, 8)
        System.arraycopy(newCo, 0, co, 0, 8)
        System.arraycopy(newEp, 0, ep, 0, 12)
        System.arraycopy(newEo, 0, eo, 0, 12)
    }

    fun applyMoveById(id: Int) {
        val face = id / 3
        val times = when (id % 3) { 0 -> 1; 1 -> 2; else -> 3 }
        repeat(times) { applyMove(MOVES[face]) }
    }

    fun applySequence(seq: List<Int>) { for (m in seq) applyMoveById(m) }

    fun inverse(): CubieCube {
        val ncp = IntArray(8); val nco = IntArray(8)
        val nep = IntArray(12); val neo = IntArray(12)
        for (i in 0 until 8) {
            ncp[cp[i]] = i
            nco[cp[i]] = (3 - co[i]) % 3
        }
        for (i in 0 until 12) {
            nep[ep[i]] = i
            neo[ep[i]] = eo[i]
        }
        return CubieCube(ncp, nco, nep, neo)
    }

    fun toFacelets(): IntArray {
        val f = IntArray(54) { -1 }
        for (i in 0 until 8) {
            val cubie = cp[i]
            var ori = co[i]
            for (n in 0 until 3) {
                val facelet = CORNER_FACELET[i][(n + ori) % 3]
                f[facelet] = CORNER_COLOR[cubie][n]
            }
        }
        for (i in 0 until 12) {
            val cubie = ep[i]
            val ori = eo[i]
            for (n in 0 until 2) {
                val facelet = EDGE_FACELET[i][(n + ori) % 2]
                f[facelet] = EDGE_COLOR[cubie][n]
            }
        }
        return f
    }

    companion object {
        val SOLVED = CubieCube()

        // Kociemba basic move definitions: new position i receives old cubie m.cp[i]
        private fun u() = CubieCube(
            cp = intArrayOf(3, 0, 1, 2, 4, 5, 6, 7),
            co = IntArray(8),
            ep = intArrayOf(3, 0, 1, 2, 4, 5, 6, 7, 8, 9, 10, 11),
            eo = IntArray(12)
        )
        private fun r() = CubieCube(
            cp = intArrayOf(4, 1, 2, 0, 7, 5, 6, 3),
            co = intArrayOf(2, 0, 0, 1, 1, 0, 0, 2),
            ep = intArrayOf(8, 1, 2, 3, 11, 5, 6, 7, 4, 9, 10, 0),
            eo = IntArray(12)
        )
        private fun f() = CubieCube(
            cp = intArrayOf(1, 5, 2, 3, 0, 4, 6, 7),
            co = intArrayOf(1, 2, 0, 0, 2, 1, 0, 0),
            ep = intArrayOf(0, 9, 2, 3, 4, 8, 6, 7, 1, 5, 10, 11),
            eo = intArrayOf(0, 1, 0, 0, 0, 1, 0, 0, 1, 1, 0, 0)
        )
        private fun d() = CubieCube(
            cp = intArrayOf(0, 1, 2, 3, 5, 6, 7, 4),
            co = IntArray(8),
            ep = intArrayOf(0, 1, 2, 3, 5, 6, 7, 4, 8, 9, 10, 11),
            eo = IntArray(12)
        )
        private fun l() = CubieCube(
            cp = intArrayOf(0, 2, 6, 3, 4, 1, 5, 7),
            co = intArrayOf(0, 1, 2, 0, 0, 2, 1, 0),
            ep = intArrayOf(0, 1, 10, 3, 4, 5, 9, 7, 8, 2, 6, 11),
            eo = IntArray(12)
        )
        private fun b() = CubieCube(
            cp = intArrayOf(0, 1, 3, 7, 4, 5, 2, 6),
            co = intArrayOf(0, 0, 1, 2, 0, 0, 2, 1),
            ep = intArrayOf(0, 1, 2, 11, 4, 5, 6, 10, 8, 9, 3, 7),
            eo = intArrayOf(0, 0, 0, 1, 0, 0, 0, 1, 0, 0, 1, 1)
        )

        val MOVES: List<CubieCube> = listOf(u(), r(), f(), d(), l(), b())

        /** id = face*3 + turns (0=quarter CW, 1=half, 2=quarter CCW). face order U R F D L B. */
        fun moveId(face: Int, turns: Int): Int = face * 3 + (turns and 3)

        fun moveCube(id: Int): CubieCube {
            val face = id / 3
            val times = when (id % 3) { 0 -> 1; 1 -> 2; else -> 3 }
            val c = CubieCube()
            repeat(times) { c.applyMove(MOVES[face]) }
            return c
        }

        fun moveName(id: Int): String {
            val face = "URFDLB"[id / 3]
            return when (id % 3) {
                0 -> "$face"
                1 -> "${face}2"
                else -> "$face'"
            }
        }

        fun parseMove(token: String): Int? {
            val t = token.trim()
            if (t.isEmpty()) return null
            val face = when (t[0]) {
                'U' -> 0; 'R' -> 1; 'F' -> 2; 'D' -> 3; 'L' -> 4; 'B' -> 5
                else -> return null
            }
            return when {
                t.length == 1 -> face * 3
                t.length == 2 && t[1] == '\'' -> face * 3 + 2
                t.length == 2 && t[1] == '2' -> face * 3 + 1
                else -> null
            }
        }

        fun parseSequence(text: String): List<Int>? {
            val out = ArrayList<Int>()
            for (tok in text.split(Regex("[\\s,]+"))) {
                if (tok.isBlank() || tok.startsWith("//") || tok.startsWith("#")) continue
                val id = parseMove(tok) ?: return null
                out.add(id)
            }
            return out
        }

        fun invertSequence(seq: List<Int>): List<Int> =
            seq.reversed().map { (it / 3) * 3 + when (it % 3) { 1 -> 1; 0 -> 2; else -> 0 } }

        // Facelet layout: 0..8 U, 9..17 R, 18..26 F, 27..35 D, 36..44 L, 45..53 B (row-major, 1..9)
        val CORNER_FACELET = arrayOf(
            intArrayOf(8, 9, 20), intArrayOf(6, 18, 38), intArrayOf(0, 36, 47), intArrayOf(2, 45, 11),
            intArrayOf(29, 26, 15), intArrayOf(27, 44, 24), intArrayOf(33, 53, 42), intArrayOf(35, 17, 51)
        )
        val CORNER_COLOR = arrayOf(
            intArrayOf(0, 1, 2), intArrayOf(0, 2, 4), intArrayOf(0, 4, 5), intArrayOf(0, 5, 1),
            intArrayOf(3, 2, 1), intArrayOf(3, 4, 2), intArrayOf(3, 5, 4), intArrayOf(3, 1, 5)
        )
        val EDGE_FACELET = arrayOf(
            intArrayOf(5, 10), intArrayOf(7, 19), intArrayOf(3, 37), intArrayOf(1, 46),
            intArrayOf(32, 16), intArrayOf(28, 25), intArrayOf(30, 43), intArrayOf(34, 52),
            intArrayOf(23, 12), intArrayOf(21, 41), intArrayOf(50, 39), intArrayOf(48, 14)
        )
        val EDGE_COLOR = arrayOf(
            intArrayOf(0, 1), intArrayOf(0, 2), intArrayOf(0, 4), intArrayOf(0, 5),
            intArrayOf(3, 1), intArrayOf(3, 2), intArrayOf(3, 4), intArrayOf(3, 5),
            intArrayOf(2, 1), intArrayOf(2, 4), intArrayOf(5, 4), intArrayOf(5, 1)
        )

        fun faceletColorName(color: Int): String =
            arrayOf("U", "R", "F", "D", "L", "B")[color]
    }
}
