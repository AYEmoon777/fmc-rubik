package com.ayemoon.fmcrubik.solver

import com.ayemoon.fmcrubik.core.CubieCube

/**
 * FMC solver following the domino-reduction route:
 *
 *   EO  (orient all edges)
 *   -> DR (domino reduction: corners oriented + E-slice placed)
 *   -> HTR (domino moves until only half turns remain)
 *   -> FIN (half-turn-only finish)
 *
 * The finish runs IDA* over the domino group with admissible pruning tables; the displayed
 * HTR/FIN split is taken at the last U/D quarter turn of the finish solution, so the FIN
 * suffix is genuinely half-turn-only. FIN alternatives are re-solved with half-turn-only IDA*.
 * Both scramble directions (normal and inverse — the "NISS" perspective) are searched and
 * the better one is chosen.
 */
class FmcSolver(private val tables: Tables) {

    data class Alt(val seq: List<Int>, val stateAfter: CubieCube, val note: String)

    data class PhasePlan(
        val key: String,
        val title: String,
        val alts: List<Alt>,
        val chosen: Int,
        val note: String = ""
    )

    data class SolutionPlan(
        val scramble: List<Int>,
        val phases: List<PhasePlan>,
        val totalMoves: Int,
        val niss: Boolean = false
    )

    data class Chain(
        val eo: List<Int>,
        val dr: List<Int>,
        val finish: List<Int>,
        val inverseSide: Boolean
    ) {
        val length: Int get() = eo.size + dr.size + finish.size
    }

    var deepMode: Boolean = false
    var timeBudgetMs: Long = 60_000

    fun solve(scramble: List<Int>): SolutionPlan {
        val budget = if (deepMode) timeBudgetMs else 10_000
        val t0 = System.currentTimeMillis()
        val deadline = t0 + budget
        val evalDeadline = t0 + budget * 7 / 10
        val eoMax = 7
        val eoWant = if (deepMode) 8 else 5
        val drMax = if (deepMode) 10 else 9
        val drWant = if (deepMode) 24 else 12
        val finishMargin = if (deepMode) 3 else 2
        val perComboMs = if (deepMode) 2_000L else 400L

        data class Cand(
            val eo: List<Int>, val dr: List<Int>,
            val afterDr: CubieCube, val proj: Int, val inverseSide: Boolean
        )

        val cands = ArrayList<Cand>()
        var best: Chain? = null
        var bestFins: List<List<Int>> = emptyList()

        for (inverseSide in listOf(false, true)) {
            if (best != null && System.currentTimeMillis() > evalDeadline) break
            val side = if (inverseSide) CubieCube.invertSequence(scramble) else scramble
            val base = CubieCube(); base.applySequence(side)

            val eoSols = eoSearch(base, eoMax, eoWant)
            for (eo in eoSols.sortedBy { it.size }.take(if (deepMode) 6 else 4)) {
                if (best != null && System.currentTimeMillis() > evalDeadline) break
                val afterEo = base.clone(); afterEo.applySequence(eo)
                val drSols = drSearch(afterEo, drMax, drWant)
                for (dr in drSols) {
                    val afterDr = afterEo.clone(); afterDr.applySequence(dr)
                    cands.add(
                        Cand(eo, dr, afterDr, eo.size + dr.size + tables.finishLowerBound(afterDr), inverseSide)
                    )
                }
            }
        }
        cands.sortBy { it.proj }

        val evaluated = HashSet<String>()
        for (c in cands) {
            if (best != null && best!!.length <= c.proj) break
            if (System.currentTimeMillis() >= if (best == null) deadline else evalDeadline) break
            val key = c.afterDr.cp.toList().toString() + c.afterDr.ep.toList().toString()
            if (!evaluated.add(key)) continue
            val cap = minOf(System.currentTimeMillis() + perComboMs, deadline)
            val fins = collectFinishes(c.afterDr, finishMargin, cap)
            if (fins.isEmpty()) continue
            for (fin in fins) {
                val chain = Chain(c.eo, c.dr, fin, c.inverseSide)
                if (best == null || chain.length < best!!.length) {
                    best = chain
                    bestFins = fins
                }
            }
        }

        if (best == null) {
            for (c in cands.take(3)) {
                if (System.currentTimeMillis() >= deadline) break
                val fins = collectFinisesRelaxed(c.afterDr, deadline)
                if (fins.isEmpty()) continue
                for (fin in fins) {
                    val chain = Chain(c.eo, c.dr, fin, c.inverseSide)
                    if (best == null || chain.length < best!!.length) {
                        best = chain
                        bestFins = fins
                    }
                }
                if (best != null) break
            }
        }

        val chosen = best
            ?: return SolutionPlan(
                scramble,
                listOf(PhasePlan("EO", "\u68ad\u671d\u5411 EO", listOf(Alt(emptyList(), CubieCube(), "\u672a\u627e\u5230\u89e3")), 0)),
                0
            )
        return buildPlan(scramble, chosen, bestFins, eoMax, eoWant, drMax, drWant)
    }

    private fun collectFinisesRelaxed(afterDr: CubieCube, deadline: Long): List<List<Int>> {
        if (afterDr.isSolved()) return listOf(emptyList())
        val out = ArrayList<List<Int>>()
        val lb = tables.finishLowerBound(afterDr)
        for (d in lb..(lb + 5)) {
            idaDomino(afterDr, d, -1, IntArray(d) { -1 }, 0, out, 5, deadline) ?: return out
            if (out.size >= 5) break
            if (System.currentTimeMillis() > deadline) break
        }
        return out
    }

    /**
     * Build a linear plan the user can apply directly to the scrambled cube.
     * Normal side: EO -> DR -> HTR -> FIN. On the inverse (NISS) side the chain solves the
     * inverse scramble, so the displayed plan is the inverted chain: inv(fin) -> inv(dr) ->
     * inv(eo), with inv(fin) split into an HTR prefix and a half-turn-only FIN suffix.
     */
    private fun buildPlan(
        scramble: List<Int>,
        chosen: Chain,
        fins: List<List<Int>>,
        eoMax: Int, eoWant: Int, drMax: Int, drWant: Int
    ): SolutionPlan {
        return if (!chosen.inverseSide) {
            val base = CubieCube(); base.applySequence(scramble)
            val afterEo = base.clone(); afterEo.applySequence(chosen.eo)
            val afterDr = afterEo.clone(); afterDr.applySequence(chosen.dr)

            val eoList = eoSearch(base, eoMax, eoWant)
            val eoAlts = (listOf(chosen.eo) + eoList).distinct().take(5)
                .map { s -> Alt(s, base.clone().also { c -> c.applySequence(s) }, "") }
            val drList = drSearch(afterEo, drMax, drWant)
                .map { dr ->
                    val st = afterEo.clone(); st.applySequence(dr)
                    Triple(dr, st, tables.finishLowerBound(st))
                }
                .sortedBy { it.third }
                .map { it.first }
            val drAlts = (listOf(chosen.dr) + drList).distinct().take(5)
                .map { s -> Alt(s, afterEo.clone().also { c -> c.applySequence(s) }, "") }

            val (htrPlan, finPlan) = htrFinPhases(afterDr, fins, "", false)
            val phases = listOf(
                PhasePlan("EO", "\u68ad\u671d\u5411 EO", eoAlts, 0),
                PhasePlan("DR", "\u591a\u7c73\u8bfa\u964d\u7fa4 DR", drAlts, 0),
                htrPlan,
                finPlan
            )
            SolutionPlan(scramble, phases, chosen.length)
        } else {
            val base = CubieCube(); base.applySequence(scramble)
            var cursor = base.clone()

            val invFins = fins.map { CubieCube.invertSequence(it) }
            val (htrPlan, finPlan) = htrFinPhases(cursor, invFins, "\u207b\u00b9", true)
            val htrState = htrPlan.alts[htrPlan.chosen].stateAfter
            val finSeq = htrPlan.alts[htrPlan.chosen].seq.let { h ->
                (finPlan.alts.getOrNull(finPlan.chosen)?.seq ?: emptyList())
            }
            cursor = htrState.clone(); cursor.applySequence(finSeq)

            val invDr = CubieCube.invertSequence(chosen.dr)
            val drAlts = (listOf(invDr) + drSearch(cursor, drMax, drWant)).distinct().take(5)
                .map { s -> Alt(s, cursor.clone().also { c -> c.applySequence(s) }, "") }
            cursor = cursor.clone(); cursor.applySequence(invDr)

            val invEo = CubieCube.invertSequence(chosen.eo)
            val eoAlts = (listOf(invEo) + eoSearch(cursor, eoMax, eoWant)).distinct().take(5)
                .map { s -> Alt(s, cursor.clone().also { c -> c.applySequence(s) }, "") }

            val nissNote = "NISS\uff1a\u672c\u89e3\u5728\u9006\u5e8f\u6253\u4e71\u4e0a\u641c\u5f97\uff0c\u76f8\u4f4d\u987a\u5e8f\u76f8\u5e94\u53cd\u5411"
            val phases = listOf(htrPlan, finPlan, drAlts.let { d ->
                PhasePlan("DR", "DR\u207b\u00b9", d, 0, nissNote)
            }, eoAlts.let { e ->
                PhasePlan("EO", "EO\u207b\u00b9", e, 0, nissNote)
            })
            SolutionPlan(scramble, phases, chosen.length, niss = true)
        }
    }

    /**
     * HTR/FIN phase pair from a domino-reduced state and a pool of domino-group solutions.
     * The HTR prefix runs to the last U/D quarter turn; the FIN suffix is half-turn-only.
     */
    private fun htrFinPhases(
        afterDr: CubieCube,
        dominoSeqs: List<List<Int>>,
        titleSuffix: String,
        niss: Boolean
    ): Pair<PhasePlan, PhasePlan> {
        val note = if (niss) "NISS\uff1a\u672c\u89e3\u5728\u9006\u5e8f\u6253\u4e71\u4e0a\u641c\u5f97\uff0c\u76f8\u4f4d\u987a\u5e8f\u76f8\u5e94\u53cd\u5411" else ""
        val htrAlts = ArrayList<Alt>()
        val finByHtr = LinkedHashMap<String, MutableList<List<Int>>>()
        for (s in dominoSeqs) {
            val (htr, finPart) = splitHtr(s)
            val key = htr.joinToString(" ")
            if (!finByHtr.containsKey(key)) {
                finByHtr[key] = ArrayList()
                val st = afterDr.clone(); st.applySequence(htr)
                htrAlts.add(Alt(htr, st, if (htr.isEmpty()) "\u0044\u0052 \u72b6\u6001\u5df2\u5904\u4e8e\u534a\u8f6c\u7fa4" else ""))
            }
            finByHtr[key]!!.add(finPart)
        }
        val chosenKey = splitHtr(dominoSeqs.first()).first.joinToString(" ")
        var idx = htrAlts.indexOfFirst { it.seq.joinToString(" ") == chosenKey }
        if (idx < 0) idx = 0
        val finAlts = (finByHtr[chosenKey] ?: finByHtr.values.firstOrNull() ?: ArrayList())
            .take(5)
            .map { fin ->
                val st = htrAlts[idx].stateAfter.clone(); st.applySequence(fin)
                Alt(fin, st, "")
            }
        return Pair(
            PhasePlan("HTR", "\u534a\u8f6c\u5f52\u7ea6 HTR" + titleSuffix, htrAlts, idx, note),
            PhasePlan("FIN", "\u534a\u8f6c\u6536\u5c3e FIN" + titleSuffix, finAlts, 0, note)
        )
    }

    /**
     * Recompute the remaining phases from an arbitrary cube state that is EO-reduced
     * (used when the user switches an alternative mid-solution). Returns DR+HTR+FIN
     * phases if the state is not yet domino-reduced, otherwise HTR+FIN.
     */
    fun continueFrom(state: CubieCube, budgetMs: Long): List<PhasePlan> {
        val deadline = System.currentTimeMillis() + budgetMs
        if (state.isSolved()) return emptyList()
        val perCombo = if (deepMode) 1_500L else 500L
        val down = searchDownstream(state, deadline, perCombo) ?: return emptyList()

        val phases = ArrayList<PhasePlan>()
        var cursor = state.clone()

        down.eo?.let { eo ->
            val sols = eoSearch(state, 7, 5)
            val alts = (listOf(eo) + sols).distinct().take(5)
                .map { s -> Alt(s, state.clone().also { c -> c.applySequence(s) }, "") }
            phases.add(PhasePlan("EO", "\u68ad\u671d\u5411 EO", alts, 0))
            cursor.applySequence(eo)
        }
        down.dr?.let { dr ->
            val ranked = drSearch(cursor, 9, 12)
                .map { s ->
                    val st = cursor.clone(); st.applySequence(s)
                    Pair(s, tables.finishLowerBound(st))
                }
                .sortedBy { it.second }
                .map { it.first }
            val alts = (listOf(dr) + ranked).distinct().take(5)
                .map { s -> Alt(s, cursor.clone().also { c -> c.applySequence(s) }, "") }
            phases.add(PhasePlan("DR", "\u591a\u7c73\u8bfa\u964d\u7fa4 DR", alts, 0))
            cursor.applySequence(dr)
        }

        val (htr, fin) = htrFinPhases(cursor, down.fins, "", false)
        phases.add(htr)
        phases.add(fin)
        return phases
    }

    private data class Downstream(
        val eo: List<Int>?,
        val dr: List<Int>?,
        val afterDr: CubieCube,
        val fins: List<List<Int>>
    )

    /** EO (if needed) -> DR (if needed) -> finish, candidates ranked by the admissible bound. */
    private fun searchDownstream(state: CubieCube, deadline: Long, perComboMs: Long): Downstream? {
        data class Step(val eo: List<Int>?, val dr: List<Int>?, val afterDr: CubieCube, val proj: Int)

        val steps = ArrayList<Step>()
        val base = state.clone()
        val eoSols: List<List<Int>> = if (tables.eoDistance(base) > 0) {
            val s = eoSearch(base, 7, 5).sortedBy { it.size }.take(4)
            if (s.isEmpty()) return null
            s
        } else listOf(emptyList())

        for (eo in eoSols) {
            val afterEo = base.clone(); afterEo.applySequence(eo)
            if (afterEo.isSolved()) {
                return Downstream(eo.ifEmpty { null }, null, afterEo, listOf(emptyList()))
            }
            val drSols: List<List<Int>> =
                if (afterEo.eo.sum() == 0 && tables.coSliceDistance(afterEo) == 0) listOf(emptyList())
                else drSearch(afterEo, 9, 12)
            for (dr in drSols) {
                val afterDr = afterEo.clone(); afterDr.applySequence(dr)
                steps.add(
                    Step(eo.ifEmpty { null }, dr.ifEmpty { null }, afterDr,
                        eo.size + dr.size + tables.finishLowerBound(afterDr))
                )
            }
        }
        steps.sortBy { it.proj }
        for (s in steps) {
            if (System.currentTimeMillis() >= deadline) break
            val cap = if (steps.size == 1) {
                minOf(System.currentTimeMillis() + (deadline - System.currentTimeMillis()) * 4 / 10, deadline)
            } else {
                minOf(System.currentTimeMillis() + perComboMs, deadline)
            }
            val fins = collectFinishes(s.afterDr, 2, cap)
            if (fins.isNotEmpty()) return Downstream(s.eo, s.dr, s.afterDr, fins)
        }
        for (s in steps.take(3)) {
            if (System.currentTimeMillis() >= deadline) break
            val fins = collectFinishes(s.afterDr, 5, deadline)
            if (fins.isNotEmpty()) return Downstream(s.eo, s.dr, s.afterDr, fins)
        }
        return null
    }

    // ---------- EO phase ----------

    fun eoSearch(start: CubieCube, maxLen: Int, wanted: Int): List<List<Int>> {
        if (tables.eoDistance(start) == 0) return listOf(emptyList())
        val sols = ArrayList<List<Int>>()
        for (d in 1..maxLen) {
            dfs(start, d, -1, IntArray(d) { -1 }, 0, { tables.eoDistance(it) }, sols, wanted, ALL_MOVES)
            if (sols.size >= wanted) break
        }
        return dedup(sols)
    }

    // ---------- DR phase ----------

    fun drSearch(start: CubieCube, maxLen: Int, wanted: Int): List<List<Int>> {
        if (tables.coSliceDistance(start) == 0 && start.eo.sum() == 0) return listOf(emptyList())
        val sols = ArrayList<List<Int>>()
        for (d in 1..maxLen) {
            dfs(start, d, -1, IntArray(d) { -1 }, 0, { tables.coSliceDistance(it) }, sols, wanted, DR_MOVES)
            if (sols.size >= wanted) break
        }
        return dedup(sols)
    }

    private fun dfs(
        state: CubieCube,
        depth: Int,
        lastFace: Int,
        path: IntArray,
        depthIdx: Int,
        distance: (CubieCube) -> Int,
        sols: MutableList<List<Int>>,
        wanted: Int,
        moves: List<Int> = ALL_MOVES
    ) {
        if (sols.size >= wanted) return
        val dist = distance(state)
        if (dist > depth) return
        if (dist == 0) {
            if (depthIdx > 0) sols.add(path.take(depthIdx))
            return
        }
        if (depth == 0) return
        for (m in moves) {
            val face = m / 3
            if (face == lastFace) continue
            if (lastFace >= 0 && faceAxis(face) == faceAxis(lastFace) && face < lastFace) continue
            state.applyMoveById(m)
            path[depthIdx] = m
            dfs(state, depth - 1, face, path, depthIdx + 1, distance, sols, wanted, moves)
            state.applyMoveById(opposite(m))
            if (sols.size >= wanted) return
        }
    }

    // ---------- finish (domino group IDA*) ----------

    private fun collectFinishes(afterDr: CubieCube, margin: Int, deadline: Long): List<List<Int>> {
        if (afterDr.isSolved()) return listOf(emptyList())
        val out = ArrayList<List<Int>>()
        val lb = tables.finishLowerBound(afterDr)
        for (d in lb..(lb + margin)) {
            val path = IntArray(d) { -1 }
            idaDomino(afterDr, d, -1, path, 0, out, 5, deadline) ?: return out
            if (out.size >= 5) break
            if (System.currentTimeMillis() > deadline) break
        }
        return out
    }

    /** Public single-entry finish search (domino group IDA*), used by the app too. */
    fun finishSearch(start: CubieCube, wanted: Int, margin: Int, deadline: Long): List<List<Int>>? {
        if (start.isSolved()) return listOf(emptyList())
        val out = ArrayList<List<Int>>()
        val lb = tables.finishLowerBound(start)
        for (d in lb..(lb + margin)) {
            idaDomino(start, d, -1, IntArray(d) { -1 }, 0, out, wanted, deadline) ?: break
            if (out.size >= wanted) break
            if (System.currentTimeMillis() > deadline) break
        }
        return out.ifEmpty { null }
    }

    /** null => deadline hit; false => enough solutions found. */
    private fun idaDomino(
        state: CubieCube,
        remaining: Int,
        lastFace: Int,
        path: IntArray,
        depthIdx: Int,
        sols: MutableList<List<Int>>,
        wanted: Int,
        deadline: Long
    ): Boolean? {
        if (System.currentTimeMillis() > deadline) return null
        val lb = tables.finishLowerBound(state)
        if (lb > remaining) return true
        if (state.isSolved()) {
            sols.add(path.take(depthIdx).toList())
            return sols.size >= wanted
        }
        if (remaining == 0) return true
        for (m in Tables.DOMINO_MOVE_IDS) {
            val face = m / 3
            if (face == lastFace) continue
            if (lastFace >= 0 && faceAxis(face) == faceAxis(lastFace) && face < lastFace) continue
            state.applyMoveById(m)
            path[depthIdx] = m
            val r = idaDomino(state, remaining - 1, face, path, depthIdx + 1, sols, wanted, deadline)
            state.applyMoveById(opposite(m))
            if (r == null) return null
            if (!r) return false
        }
        return true
    }

    // ---------- half-turn-only finish ----------

    fun halfTurnSearch(start: CubieCube, wanted: Int, maxLen: Int): List<List<Int>> {
        if (start.isSolved()) return listOf(emptyList())
        val sols = ArrayList<List<Int>>()
        val lb = tables.finLowerBound(start)
        for (d in lb..maxLen) {
            htDfs(start, d, -1, IntArray(d) { -1 }, 0, sols, wanted)
            if (sols.size >= wanted) break
        }
        return dedup(sols)
    }

    private fun htDfs(
        state: CubieCube,
        remaining: Int,
        lastFace: Int,
        path: IntArray,
        depthIdx: Int,
        sols: MutableList<List<Int>>,
        wanted: Int
    ) {
        if (sols.size >= wanted) return
        if (tables.finLowerBound(state) > remaining) return
        if (state.isSolved()) {
            sols.add(path.take(depthIdx).toList()); return
        }
        if (remaining == 0) return
        for (m in Tables.HT_MOVE_IDS) {
            val face = m / 3
            if (face == lastFace) continue
            if (lastFace >= 0 && faceAxis(face) == faceAxis(lastFace) && face < lastFace) continue
            state.applyMoveById(m)
            path[depthIdx] = m
            htDfs(state, remaining - 1, face, path, depthIdx + 1, sols, wanted)
            state.applyMoveById(opposite(m))
            if (sols.size >= wanted) return
        }
    }

    // ---------- helpers ----------

    /** Split a domino finish into HTR prefix (contains U/D quarter turns) and half-turn-only FIN suffix. */
    fun splitHtr(finish: List<Int>): Pair<List<Int>, List<Int>> {
        var lastUd = -1
        for (i in finish.indices) {
            val face = finish[i] / 3
            if ((face == 0 || face == 3) && finish[i] % 3 != 1) lastUd = i
        }
        return if (lastUd < 0) Pair(emptyList(), finish)
        else Pair(finish.take(lastUd + 1), finish.drop(lastUd + 1))
    }

    private fun dedup(sols: List<List<Int>>): List<List<Int>> {
        val seen = HashSet<String>()
        return sols.filter { seen.add(it.joinToString(" ")) }
    }

    companion object {
        val ALL_MOVES: List<Int> = (0 until 18).toList()

        /** EO-preserving moves for the DR phase: U R L D F2 B2 (all variants, no F/B quarters). */
        val DR_MOVES: List<Int> = listOf(0, 1, 2, 3, 4, 5, 12, 13, 14, 9, 10, 11, 7, 16)

        fun faceAxis(face: Int): Int = when (face) {
            0, 3 -> 0
            1, 4 -> 1
            else -> 2
        }

        fun opposite(id: Int): Int = (id / 3) * 3 + when (id % 3) { 1 -> 1; 0 -> 2; else -> 0 }

        fun randomScramble(n: Int = 25): List<Int> {
            val rnd = java.util.Random()
            val out = ArrayList<Int>(n)
            var lastFace = -1
            var lastAxis = -1
            while (out.size < n) {
                val face = rnd.nextInt(6)
                if (face == lastFace) continue
                if (faceAxis(face) == lastAxis && face < lastFace) continue
                lastFace = face; lastAxis = faceAxis(face)
                out.add(face * 3 + rnd.nextInt(3))
            }
            return out
        }
    }
}
