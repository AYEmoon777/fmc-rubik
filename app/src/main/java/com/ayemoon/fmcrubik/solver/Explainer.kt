package com.ayemoon.fmcrubik.solver

import com.ayemoon.fmcrubik.core.CubieCube

/**
 * Per-move annotations and per-phase principle explanations for the FMC route.
 * All texts are in Chinese to match the app UI.
 */
object Explainer {

    data class MoveNote(val move: String, val before: Metrics, val after: Metrics, val text: String)

    data class Metrics(
        val badEdges: Int,
        val badCorners: Int,
        val sliceMisplaced: Int,
        val solvedBlocks: Int,
        val solvedPieces: Int
    )

    fun metrics(c: CubieCube): Metrics {
        var badE = 0
        for (i in 0 until 12) if (c.eo[i] == 1) badE++
        var badC = 0
        for (i in 0 until 8) if (c.co[i] != 0) badC++
        var sliceMis = 0
        for (i in 8 until 12) if (c.ep[i] < 8) sliceMis++
        var blocks = 0
        for ((corner, edge) in BLOCK_PAIRS) {
            if (c.cp[corner] == corner && c.co[corner] == 0 && c.ep[edge] == edge && c.eo[edge] == 0) blocks++
        }
        var pieces = 0
        for (i in 0 until 8) if (c.cp[i] == i && c.co[i] == 0) pieces++
        for (i in 0 until 12) if (c.ep[i] == i && c.eo[i] == 0) pieces++
        return Metrics(badE, badC, sliceMis, blocks, pieces)
    }

    /** (corner, adjacent edge) pairs forming 1x1x2 blocks when both solved. */
    private val BLOCK_PAIRS = listOf(
        0 to 8, 0 to 0, 1 to 9, 1 to 1, 2 to 10, 2 to 2, 3 to 11, 3 to 3,
        4 to 8, 4 to 4, 5 to 9, 5 to 5, 6 to 10, 6 to 6, 7 to 11, 7 to 7
    )

    fun annotate(phaseKey: String, startState: CubieCube, seq: List<Int>): List<MoveNote> {
        val out = ArrayList<MoveNote>()
        val c = startState.clone()
        var prev = metrics(c)
        for (id in seq) {
            c.applyMoveById(id)
            val now = metrics(c)
            val name = CubieCube.moveName(id)
            val text = when (phaseKey) {
                "EO" -> "坏边 ${prev.badEdges}→${now.badEdges}"
                "DR" -> "坏角 ${prev.badCorners}→${now.badCorners} · E层错位 ${prev.sliceMisplaced}→${now.sliceMisplaced}"
                "HTR" -> "块 ${prev.solvedBlocks}→${now.solvedBlocks} · 归位块 ${prev.solvedPieces}→${now.solvedPieces}"
                else -> "归位块 ${prev.solvedPieces}→${now.solvedPieces}"
            }
            out.add(MoveNote(name, prev, now, text))
            prev = now
        }
        return out
    }

    fun phasePrinciple(phaseKey: String): String = when (phaseKey) {
        "EO" -> """棱朝向（EO, Edge Orientation）是多米诺降群路线的第一步。
一条棱是"坏边"，当且仅当把它复位必须用到 F/B 的 1/4 转（F、F'、B、B'）。
判定法：看棱块上的 U/D 色或 F/B 色落在哪个面——口诀"UD 色在 FB 面上，或 FB 色在 UD 面上，即为坏"。
EO 目标：用最少步把 12 条棱的坏边数清零。只有 R/L/U/D 与 F2/B2 允许（它们不产生坏边），坏边清零后整条解法就再也不需要 F/B 的 1/4 转。
NISS 视角：在打乱体的逆序上找 EO 常常更短，本应用会同时搜索正反两个方向取更优者。"""
        "DR" -> """多米诺降群（DR, Domino Reduction）把魔方归约到"多米诺群"：
① 所有角块朝向归零（坏角 = 0）；
② 4 条 E 层棱（FR/FL/BL/BR）回到 E 层；
③ 配合 EO 已完成，状态可只用 U、D、R2、L2、F2、B2 六种转动描述——就像一个 2x3x3 多米诺。
FMC 实战中 DR 平均 6～7 步，是整个解法的关键节点：构块（2x2x2、2x2x3）与"伪块"（pseudo block）技巧都发生在这一段，本应用给出的多个备选 DR 对应不同的构块路线，步数与后续收尾长度各有取舍。"""
        "HTR" -> """半转归约（HTR, Half-Turn Reduction）：从 DR 状态出发，只用 U、D、R2、L2、F2、B2（多米诺转动），把状态进一步归约到"半转群"——只用 6 个面的 180° 转就能复原的状态。
DR 状态里唯一"多余"的转动是 U/D 的 1/4 转：当解法中 U/D 的 1/4 转全部消失（此后只需 180° 转），就到达了 HTR。
实战中 HTR 段常见 3～5 步，判断"还差几次 1/4 转"靠观察角块排列的奇偶与分布（4a1/4a2/4b 等经典分类）。"""
        "FIN" -> """收尾（FIN）：从 HTR 状态只用 180° 转（U2 D2 R2 L2 F2 B2）完成复原。
半转群中每一步都不再改变任何朝向，只做排列交换，因此最后一段通常可以由几个明显的"块交换"组成（如 H 成对换、双对换等）。
本应用用半转群专用距离表做 IDA* 搜索，给出多个等长/近似等长的收尾备选，可点选步数最少的一个。"""
        else -> ""
    }

    fun nissPrinciple(): String = """NISS（Not Inverse Scramble Switch，"切换视角"）技巧：
解到一半时，把整条解法从"打乱体"视角切换到"逆打乱体"视角继续做，最后合并。形式化地，设已做的正常段为 A、逆视角段为 B，则整条解法是 A·B⁻¹；合并条件是两边到达同一状态。
切换的好处：两个视角的"容易结构"不同（例如正序上 2x2x2 好做，逆序上 EO 更短），来回切换能把两边最容易的部分都利用起来。
本应用在求解时同时搜索打乱体与其逆序（即固定的 NISS 视角），自动选择更优的一侧；长龙图中会以"⟲ NISS"标记标出建议的观察切换点。"""
}
