package com.ayemoon.fmcrubik.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ayemoon.fmcrubik.core.CubieCube
import com.ayemoon.fmcrubik.render.CubeRenderer
import com.ayemoon.fmcrubik.solver.Explainer
import com.ayemoon.fmcrubik.solver.FmcSolver
import com.ayemoon.fmcrubik.solver.Tables
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class FmcViewModel : ViewModel() {

    data class AltUi(val seq: List<Int>, val note: String)

    data class PhaseUi(
        val key: String,
        val title: String,
        val note: String,
        val alts: List<AltUi>,
        val chosen: Int,
        val moveNotes: List<String>
    )

    data class FlatMove(val id: Int, val phaseIdx: Int, val note: String, val phaseKey: String)

    data class UiState(
        val tablesReady: Boolean = false,
        val buildProgress: String = "准备中…",
        val scrambleText: String = "",
        val solving: Boolean = false,
        val hasPlan: Boolean = false,
        val niss: Boolean = false,
        val phases: List<PhaseUi> = emptyList(),
        val flat: List<FlatMove> = emptyList(),
        val cursor: Int = -1,
        val playing: Boolean = false,
        val speedMs: Float = 400f,
        val deepMode: Boolean = false,
        val totalMoves: Int = 0,
        val facelets: IntArray = solvedFacelets(),
        val solved: Boolean = false,
        val message: String? = null
    )

    private val tables = Tables()
    private val solver = FmcSolver(tables)

    private val _ui = MutableStateFlow(UiState())
    val ui = _ui.asStateFlow()

    var renderer: CubeRenderer? = null

    private var scramble: List<Int> = emptyList()
    private var cube = CubieCube()
    private var playJob: Job? = null

    init {
        viewModelScope.launch(Dispatchers.Default) {
            tables.build { p -> _ui.update { it.copy(buildProgress = p) } }
            _ui.update { it.copy(tablesReady = true) }
        }
    }

    fun updateScrambleText(text: String) = _ui.update { it.copy(scrambleText = text) }

    fun randomScramble() {
        loadScramble(FmcSolver.randomScramble(25))
    }

    fun applyScrambleText() {
        val text = _ui.value.scrambleText
        val seq = CubieCube.parseSequence(text)
        if (seq == null || seq.isEmpty()) {
            _ui.update { it.copy(message = "打乱格式无法识别，例如：R U2 F' D L2 B") }
            return
        }
        loadScramble(seq)
    }

    private fun loadScramble(seq: List<Int>) {
        stopPlay()
        scramble = seq
        resetPlayback()
        renderer?.resetAndApply(seq)
        _ui.update {
            it.copy(
                hasPlan = false,
                phases = emptyList(),
                flat = emptyList(),
                cursor = -1,
                totalMoves = 0,
                solved = false,
                message = null,
                facelets = cube.toFacelets()
            )
        }
    }

    fun toggleDeepMode() = _ui.update { it.copy(deepMode = !it.deepMode) }

    fun setSpeed(ms: Float) = _ui.update { it.copy(speedMs = ms) }

    fun solve() {
        val st = _ui.value
        if (!st.tablesReady || st.solving || scramble.isEmpty()) return
        stopPlay()
        _ui.update { it.copy(solving = true, message = null) }
        viewModelScope.launch(Dispatchers.Default) {
            val t0 = System.currentTimeMillis()
            solver.deepMode = _ui.value.deepMode
            val plan = solver.solve(scramble)
            val pair = planToUi(plan)
            withContext(Dispatchers.Main) {
                resetPlayback()
                renderer?.resetAndApply(scramble)
                _ui.update {
                    it.copy(
                        solving = false,
                        hasPlan = true,
                        niss = plan.niss,
                        phases = pair.first,
                        flat = pair.second,
                        totalMoves = plan.totalMoves,
                        cursor = -1,
                        facelets = cube.toFacelets(),
                        message = if (pair.second.isEmpty()) "未找到解，可重试或切换深搜模式" else null
                    )
                }
            }
        }
    }

    fun next() {
        val st = _ui.value
        if (!st.tablesReady || st.flat.isEmpty()) return
        if (st.cursor + 1 >= st.flat.size) return
        val mv = st.flat[st.cursor + 1]
        cube.applyMoveById(mv.id)
        val nowSolved = cube.isSolved()
        renderer?.enqueueMove(mv.id, st.speedMs.toLong())
        if (nowSolved) renderer?.celebrate()
        _ui.update {
            it.copy(
                cursor = st.cursor + 1,
                facelets = cube.toFacelets(),
                solved = nowSolved
            )
        }
    }

    fun prev() {
        val st = _ui.value
        if (!st.tablesReady || st.flat.isEmpty()) return
        if (st.cursor < 0) return
        val mv = st.flat[st.cursor]
        val inv = FmcSolver.opposite(mv.id)
        cube.applyMoveById(inv)
        renderer?.enqueueMove(inv, st.speedMs.toLong())
        _ui.update {
            it.copy(cursor = st.cursor - 1, facelets = cube.toFacelets(), solved = false)
        }
    }

    fun togglePlay() {
        if (_ui.value.playing) {
            stopPlay()
            return
        }
        val st = _ui.value
        if (st.flat.isEmpty() || st.cursor + 1 >= st.flat.size) return
        _ui.update { it.copy(playing = true) }
        playJob = viewModelScope.launch {
            while (_ui.value.playing && _ui.value.cursor + 1 < _ui.value.flat.size) {
                next()
                delay(_ui.value.speedMs.toLong())
            }
            _ui.update { it.copy(playing = false) }
        }
    }

    fun stopPlay() {
        playJob?.cancel()
        playJob = null
        _ui.update { it.copy(playing = false) }
    }

    fun resetPlayback() {
        stopPlay()
        val c = CubieCube()
        c.applySequence(scramble)
        cube = c
    }

    /**
     * Switch the chosen alternative of [phaseIdx] and recompute downstream phases from
     * the resulting state, then fast-forward the display to the end of that phase.
     */
    fun selectAlternative(phaseIdx: Int, altIdx: Int) {
        val st = _ui.value
        if (!st.hasPlan || st.solving) return
        val old = st.phases.getOrNull(phaseIdx) ?: return
        if (altIdx == old.chosen) return
        stopPlay()
        _ui.update { it.copy(message = null) }
        viewModelScope.launch {
            val newPhases = st.phases.toMutableList()
            newPhases[phaseIdx] = old.copy(chosen = altIdx)

            var c = CubieCube()
            c.applySequence(scramble)
            for (i in 0..phaseIdx) {
                val p = newPhases[i]
                c.applySequence(p.alts[p.chosen].seq)
            }

            var phasesOut = newPhases.toList()
            var prefixLen = phasesOut.take(phaseIdx + 1).sumOf { p -> p.alts[p.chosen].seq.size }
            var state = c

            if (!c.isSolved()) {
                val cont = withContext(Dispatchers.Default) {
                    solver.continueFrom(c.clone(), 20_000)
                }
                if (cont.isEmpty()) {
                    _ui.update {
                        it.copy(message = "该备选暂时算不出后续（状态较难），请换一个备选")
                    }
                    return@launch
                }
                val contUi = phasesToUi(cont, c.clone())
                val prefix = newPhases.take(phaseIdx + 1)
                phasesOut = prefix + contUi.first
                prefixLen = prefix.sumOf { p -> p.alts[p.chosen].seq.size }
                state = c
            }

            val flat = flatOf(phasesOut)
            renderer?.resetAndApply(scramble + phasesOut.take(phaseIdx + 1).flatMap { p ->
                p.alts[p.chosen].seq
            })
            _ui.update {
                it.copy(
                    hasPlan = true,
                    phases = phasesOut,
                    flat = flat,
                    cursor = prefixLen - 1,
                    totalMoves = phasesOut.sumOf { p -> p.alts[p.chosen].seq.size },
                    facelets = state.toFacelets(),
                    solved = state.isSolved(),
                    message = null
                )
            }
            if (state.isSolved()) renderer?.celebrate()
        }
    }

    // ---------- plan -> UI mapping ----------

    private fun planToUi(plan: FmcSolver.SolutionPlan): Pair<List<PhaseUi>, List<FlatMove>> {
        val start = CubieCube()
        start.applySequence(plan.scramble)
        val pair = phasesToUi(plan.phases, start)
        return pair
    }

    private fun phasesToUi(
        phases: List<FmcSolver.PhasePlan>,
        startState: CubieCube
    ): Pair<List<PhaseUi>, List<FlatMove>> {
        val outPhases = ArrayList<PhaseUi>(phases.size)
        val outFlat = ArrayList<FlatMove>()
        var cur = startState.clone()
        for (p in phases) {
            val alt = p.alts.getOrNull(p.chosen) ?: continue
            val notes = Explainer.annotate(p.key, cur.clone(), alt.seq).map { it.text }
            outPhases.add(
                PhaseUi(p.key, p.title, p.note, p.alts.map { a -> AltUi(a.seq, a.note) }, p.chosen, notes)
            )
            val phaseIdx = outPhases.size - 1
            alt.seq.forEachIndexed { i, id ->
                outFlat.add(FlatMove(id, phaseIdx, notes[i], p.key))
            }
            cur.applySequence(alt.seq)
        }
        return outPhases to outFlat
    }

    private fun flatOf(phases: List<PhaseUi>): List<FlatMove> {
        val out = ArrayList<FlatMove>()
        phases.forEachIndexed { pi, p ->
            val chosen = p.alts.getOrNull(p.chosen) ?: return@forEachIndexed
            chosen.seq.forEachIndexed { i, id ->
                out.add(FlatMove(id, pi, p.moveNotes.getOrNull(i) ?: "", p.key))
            }
        }
        return out
    }

    companion object {
        fun solvedFacelets(): IntArray {
            val f = IntArray(54)
            for (i in 0 until 6) for (j in 0 until 9) f[i * 9 + j] = i
            return f
        }
    }
}
