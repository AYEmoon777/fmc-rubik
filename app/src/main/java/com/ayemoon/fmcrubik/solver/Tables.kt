package com.ayemoon.fmcrubik.solver

import com.ayemoon.fmcrubik.core.CubieCube

/**
 * Runtime-computed pruning tables (byte arrays; 15 marks "unvisited").
 * Tables store exact BFS distances from the phase goal.
 */
class Tables {

    /** Edge orientation only: 2048 coords, all 18 moves. */
    val eoTable = ByteArray(2048) { 15 }

    /** Corner orientation (2187) x UD-slice slot set (495): drives the DR search. */
    val coSliceTable = ByteArray(2187 * 495) { 15 }

    /** Domino group: corner permutation (40320), moves U D R2 L2 F2 B2. */
    val cornerTable = ByteArray(40320) { 15 }

    /** Domino group: permutation of the 8 UD-edge cubies among the 8 UD slots (40320). */
    val udEdgeTable = ByteArray(40320) { 15 }

    /** Domino group: corner permutation (40320) x E-slice cubie order (24). */
    val cornerETable = ByteArray(40320 * 24) { 15 }

    /** Domino group: UD-edge permutation (40320) x E-slice cubie order (24). */
    val udETable = ByteArray(40320 * 24) { 15 }

    /** Half-turn-only group: corner permutation (40320) — used for the FIN phase. */
    val htCornerTable = ByteArray(40320) { 15 }

    /** Half-turn-only group: UD-edge permutation (40320). */
    val htUdEdgeTable = ByteArray(40320) { 15 }

    @Volatile
    var ready: Boolean = false
        private set

    private val allMoves: List<CubieCube> = (0 until 18).map { CubieCube.moveCube(it) }
    private val dominoMoves: List<CubieCube> = DOMINO_MOVE_IDS.map { CubieCube.moveCube(it) }
    private val halfTurnMoves: List<CubieCube> = HT_MOVE_IDS.map { CubieCube.moveCube(it) }

    fun build(onProgress: (String) -> Unit = {}) {
        onProgress("EO 表 (2048)")
        bfs(eoTable, ::unrankEo, allMoves, { it.eoCoord() }, 0)
        onProgress("CO×Slice 表 (1.08M)")
        bfs(coSliceTable, ::unrankCoSlice, allMoves, { it.coCoord() * 495 + it.sliceCoord() }, 494)
        onProgress("角块排列表 (40320)")
        bfs(cornerTable, ::unrankCorners, dominoMoves, { it.cornerPermCoord() }, 0)
        onProgress("棱块排列表 (40320)")
        bfs(udEdgeTable, ::unrankUdEdges, dominoMoves, { it.udEdgePermCoord() }, 0)
        onProgress("角×E 表 (967K)")
        bfs(cornerETable, ::unrankCornerE, dominoMoves, { it.cornerPermCoord() * 24 + Tables.ePermCoordOf(it.ep) }, 0)
        onProgress("棱×E 表 (967K)")
        bfs(udETable, ::unrankUdE, dominoMoves, { it.udEdgePermCoord() * 24 + Tables.ePermCoordOf(it.ep) }, 0)
        onProgress("半转群表 (2×40320)")
        bfs(htCornerTable, ::unrankCorners, halfTurnMoves, { it.cornerPermCoord() }, 0)
        bfs(htUdEdgeTable, ::unrankUdEdges, halfTurnMoves, { it.udEdgePermCoord() }, 0)
        ready = true
        onProgress("完成")
    }

    private fun bfs(
        table: ByteArray,
        unrank: (Int) -> CubieCube,
        moves: List<CubieCube>,
        coordOf: (CubieCube) -> Int,
        goalCoord: Int = 0
    ) {
        var frontier = ArrayList<Int>()
        table[goalCoord] = 0
        frontier.add(goalCoord)
        var depth = 0
        while (frontier.isNotEmpty()) {
            depth++
            val next = ArrayList<Int>(frontier.size * 5)
            for (coord in frontier) {
                val c = unrank(coord)
                for (m in moves) {
                    c.applyMove(m)
                    val n = coordOf(c)
                    if (table[n] == 15.toByte()) {
                        table[n] = depth.toByte()
                        next.add(n)
                    }
                    c.applyMove(m.inverse())
                }
            }
            frontier = next
        }
    }

    // ---- coordinate <-> state conversions ----

    private fun unrankEo(coord: Int): CubieCube {
        val eo = IntArray(12)
        var c = coord
        var par = 0
        for (i in 0 until 11) { eo[i] = c and 1; c = c shr 1; par = par xor eo[i] }
        eo[11] = par
        return CubieCube(eo = eo)
    }

    private fun unrankCoSlice(coord: Int): CubieCube {
        val co = IntArray(8)
        var c = coord / 495
        var sum = 0
        for (i in 0 until 7) { co[i] = c % 3; c /= 3; sum += co[i] }
        co[7] = (3 - sum % 3) % 3
        val cube = CubieCube(co = co)
        unrankSliceInto(cube, coord % 495)
        return cube
    }

    /** ep such that slice cubies (8..11) sit in the slots of the colex-ranked 4-subset. */
    private fun unrankSliceInto(cube: CubieCube, sliceCoord: Int) {
        var r = sliceCoord
        val slots = IntArray(4)
        for (j in 4 downTo 1) {
            var s = j - 1
            while (binom(s, j) <= r) s++
            s--
            slots[j - 1] = s
            r -= binom(s, j)
        }
        val inSlice = BooleanArray(12)
        for (s in slots) inSlice[s] = true
        val ep = IntArray(12)
        var ud = 0
        var e = 8
        for (slot in 0 until 12) ep[slot] = if (inSlice[slot]) e++ else ud++
        cube.ep = ep
    }

    private fun unrankCorners(coord: Int): CubieCube {
        val cp = unrankPerm(coord, 8)
        return CubieCube(cp = cp)
    }

    private fun unrankUdEdges(coord: Int): CubieCube {
        val perm = unrankPerm(coord, 8)
        val ep = IntArray(12)
        for (i in 0 until 8) ep[i] = perm[i]
        for (i in 8 until 12) ep[i] = i
        return CubieCube(ep = ep)
    }

    /** corners ranked, E-slice cubies ranked, UD edges canonical. */
    private fun unrankCornerE(coord: Int): CubieCube {
        val cp = unrankPerm(coord / 24, 8)
        val ep = unrankSliceCubies(coord % 24)
        return CubieCube(cp = cp, ep = ep)
    }

    /** UD edges ranked, E-slice cubies ranked, corners canonical. */
    private fun unrankUdE(coord: Int): CubieCube {
        val ud = unrankPerm(coord / 24, 8)
        val ep = IntArray(12)
        for (i in 0 until 8) ep[i] = ud[i]
        val e = unrankSliceCubies(coord % 24)
        for (i in 8 until 12) ep[i] = e[i]
        return CubieCube(ep = ep)
    }

    private fun unrankSliceCubies(rank: Int): IntArray {
        val ep = IntArray(12) { it }
        var r = rank
        for (i in 8 until 12) {
            val f = factorial(11 - i)
            val pos = i + r / f
            r %= f
            val tmp = ep[pos]
            for (j in pos downTo i + 1) ep[j] = ep[j - 1]
            ep[i] = tmp
        }
        return ep
    }

    private fun unrankPerm(rank: Int, n: Int): IntArray {
        val perm = IntArray(n) { it }
        var r = rank
        for (i in 0 until n) {
            val f = factorial(n - 1 - i)
            val pos = i + r / f
            r %= f
            val tmp = perm[pos]
            for (j in pos downTo i + 1) perm[j] = perm[j - 1]
            perm[i] = tmp
        }
        return perm
    }

    fun eoDistance(c: CubieCube): Int = eoTable[c.eoCoord()].toInt()
    fun coSliceDistance(c: CubieCube): Int = coSliceTable[c.coCoord() * 495 + c.sliceCoord()].toInt()
    fun cornerDistance(c: CubieCube): Int = cornerTable[c.cornerPermCoord()].toInt()
    fun udEdgeDistance(c: CubieCube): Int = udEdgeTable[c.udEdgePermCoord()].toInt()
    fun cornerEDistance(c: CubieCube): Int =
        cornerETable[c.cornerPermCoord() * 24 + Tables.ePermCoordOf(c.ep)].toInt()
    fun udEDistance(c: CubieCube): Int =
        udETable[c.udEdgePermCoord() * 24 + Tables.ePermCoordOf(c.ep)].toInt()
    fun htCornerDistance(c: CubieCube): Int = htCornerTable[c.cornerPermCoord()].toInt()
    fun htUdEdgeDistance(c: CubieCube): Int = htUdEdgeTable[c.udEdgePermCoord()].toInt()
    fun finishLowerBound(c: CubieCube): Int =
        maxOf(cornerDistance(c), udEdgeDistance(c), cornerEDistance(c), udEDistance(c))
    fun finLowerBound(c: CubieCube): Int = maxOf(htCornerDistance(c), htUdEdgeDistance(c))

    companion object {
        /** Domino group generator move ids: U U2 U' R2 L2 F2 B2 D D2 D'. */
        val DOMINO_MOVE_IDS = listOf(0, 1, 2, 4, 13, 7, 16, 9, 10, 11)

        /** Half-turn move ids: U2 D2 R2 L2 F2 B2. */
        val HT_MOVE_IDS = listOf(1, 10, 4, 13, 7, 16)

        private val FACT = intArrayOf(1, 1, 2, 6, 24, 120, 720, 5040, 40320, 362880, 3628800)
        fun factorial(n: Int): Int = FACT[n]
        fun binom(n: Int, k: Int): Int {
            if (k < 0 || k > n) return 0
            var r = 1
            for (i in 0 until k) r = r * (n - i) / (i + 1)
            return r
        }

        fun eoCoordOf(eo: IntArray): Int {
            var c = 0
            for (i in 0 until 11) c = c or (eo[i] shl i)
            return c
        }

        fun coCoordOf(co: IntArray): Int {
            var c = 0
            for (i in 0 until 7) c += co[i] * POW3[i]
            return c
        }

        private val POW3 = intArrayOf(1, 3, 9, 27, 81, 243, 729)

        /** Colex rank of the sorted 4-subset of slots holding E-slice cubies. */
        fun sliceCoordOf(ep: IntArray): Int {
            var rank = 0
            var j = 0
            for (slot in 0 until 12) {
                if (ep[slot] >= 8) {
                    j++
                    rank += binom(slot, j)
                }
            }
            return rank
        }

        fun ePermCoordOf(ep: IntArray): Int {
            var rank = 0
            val v = IntArray(4) { ep[8 + it] - 8 }
            for (i in 0 until 4) {
                var smaller = 0
                for (j in i + 1 until 4) if (v[j] < v[i]) smaller++
                rank += smaller * factorial(3 - i)
            }
            return rank
        }

        fun cornerPermCoordOf(cp: IntArray): Int {
            var rank = 0
            for (i in 0 until 8) {
                var smaller = 0
                for (j in i + 1 until 8) if (cp[j] < cp[i]) smaller++
                rank += smaller * factorial(7 - i)
            }
            return rank
        }

        fun udEdgePermCoordOf(ep: IntArray): Int {
            var rank = 0
            for (i in 0 until 8) {
                var smaller = 0
                for (j in i + 1 until 8) if (ep[j] < ep[i]) smaller++
                rank += smaller * factorial(7 - i)
            }
            return rank
        }
    }
}

fun CubieCube.eoCoord(): Int = Tables.eoCoordOf(eo)
fun CubieCube.coCoord(): Int = Tables.coCoordOf(co)
fun CubieCube.sliceCoord(): Int = Tables.sliceCoordOf(ep)
fun CubieCube.cornerPermCoord(): Int = Tables.cornerPermCoordOf(cp)
fun CubieCube.udEdgePermCoord(): Int = Tables.udEdgePermCoordOf(ep)
