package com.ayemoon.fmcrubik.ui

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.compose.ui.platform.LocalLifecycleOwner
import com.ayemoon.fmcrubik.core.CubieCube
import com.ayemoon.fmcrubik.render.CubeGLView
import com.ayemoon.fmcrubik.solver.Explainer

class MainActivity : ComponentActivity() {

    private val vm: FmcViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    FmcApp(vm)
                }
            }
        }
    }
}

@Composable
fun FmcApp(vm: FmcViewModel) {
    val st by vm.ui.collectAsState()

    var glView by remember { mutableStateOf<CubeGLView?>(null) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val obs = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE -> glView?.onPause()
                Lifecycle.Event.ON_RESUME -> glView?.onResume()
                else -> {}
            }
        }
        lifecycle.addObserver(obs)
        onDispose { lifecycle.removeObserver(obs) }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize().padding(8.dp)) {

        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = st.scrambleText,
                onValueChange = vm::updateScrambleText,
                modifier = Modifier.weight(1f),
                label = { Text("打乱序列") },
                singleLine = true,
                textStyle = MaterialTheme.typography.bodySmall
            )
            Spacer(Modifier.width(6.dp))
            OutlinedButton(onClick = vm::randomScramble) { Text("随机") }
            Spacer(Modifier.width(6.dp))
            Button(onClick = vm::applyScrambleText) { Text("载入") }
            Spacer(Modifier.width(6.dp))
            Button(onClick = vm::solve, enabled = st.tablesReady && !st.solving) { Text("求解") }
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("深搜(更优更慢)", fontSize = 12.sp)
            Switch(checked = st.deepMode, onCheckedChange = { vm.toggleDeepMode() })
            Spacer(Modifier.width(10.dp))
            Text(
                "总步数: ${st.totalMoves}",
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                color = Color(0xFF8FD18F)
            )
            Spacer(Modifier.weight(1f))
            if (st.hasPlan && st.flat.isNotEmpty()) {
                Text("第 ${st.cursor + 1}/${st.flat.size} 步", fontSize = 13.sp)
            }
        }

        Box(modifier = Modifier.fillMaxWidth().weight(1f)) {
            AndroidView(
                factory = { ctx ->
                    CubeGLView(ctx).also { view -> glView = view; vm.renderer = view.renderer }
                },
                modifier = Modifier.fillMaxSize()
            )
            Column(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(6.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                ProjectionPanel("D", st.facelets, 3)
                Spacer(Modifier.height(6.dp))
                ProjectionPanel("L", st.facelets, 4)
                Spacer(Modifier.height(6.dp))
                ProjectionPanel("B", st.facelets, 5)
            }
            if (st.solved) {
                Text(
                    "🎉 已还原！",
                    color = Color(0xFFFFD54F),
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.align(Alignment.Center)
                )
            }
            if (st.solving) {
                Column(
                    modifier = Modifier.align(Alignment.Center),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    CircularProgressIndicator()
                    Spacer(Modifier.height(8.dp))
                    Text(
                        if (st.deepMode) "深搜求解中（可达几十秒）…" else "求解中…",
                        color = Color.White
                    )
                }
            }
        }

        DragonDiagram(st.flat, st.cursor, st.niss, Modifier.fillMaxWidth().height(58.dp))

        val curMove = st.flat.getOrNull(st.cursor)
        Text(
            text = when {
                curMove == null -> if (st.hasPlan) "起点（尚未转动）" else "载入打乱后点击求解"
                else -> "第 ${st.cursor + 1} 步 · ${CubieCube.moveName(curMove.id)} · ${curMove.note}"
            },
            fontSize = 12.sp,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp)
        )

        PhaseCards(st, vm)

        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedButton(onClick = vm::prev, enabled = st.cursor >= 0) { Text("⟵ 上一步") }
            Spacer(Modifier.width(8.dp))
            Button(
                onClick = vm::togglePlay,
                enabled = st.hasPlan && st.flat.isNotEmpty()
            ) { Text(if (st.playing) "⏸ 暂停" else "▶ 播放") }
            Spacer(Modifier.width(8.dp))
            OutlinedButton(
                onClick = vm::next,
                enabled = st.flat.isNotEmpty() && st.cursor + 1 < st.flat.size
            ) { Text("下一步 ⟶") }
            Spacer(Modifier.width(8.dp))
            Text("速度", fontSize = 11.sp)
            Slider(
                value = 900f - st.speedMs,
                onValueChange = { vm.setSpeed(900f - it) },
                valueRange = 100f..700f,
                modifier = Modifier.weight(1f)
            )
        }

        if (st.message != null) {
            Text(st.message!!, color = Color(0xFFEF9A9A), fontSize = 12.sp)
        }

        ExplanationCard(st)
        }

    if (!st.tablesReady) {
        Box(
            modifier = Modifier.fillMaxSize().background(Color(0xE0050609)),
            contentAlignment = Alignment.Center
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                CircularProgressIndicator()
                Spacer(Modifier.height(10.dp))
                Text("构建剪枝表：${st.buildProgress}", color = Color.White)
                Text("首次约 10~30 秒", color = Color.Gray, fontSize = 12.sp)
            }
        }
    }
}
}

@Composable
fun ProjectionPanel(name: String, facelets: IntArray, face: Int) {
    Column(
        modifier = Modifier
            .background(Color(0xB310141C), RoundedCornerShape(8.dp))
            .padding(4.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(name, color = Color(0xFFB0BEC5), fontSize = 10.sp)
        for (r in 0 until 3) {
            Row {
                for (c in 0 until 3) {
                    Box(
                        modifier = Modifier
                            .size(13.dp)
                            .padding(1.dp)
                            .background(faceColor(facelets.getOrElse(face * 9 + r * 3 + c) { -1 }), RoundedCornerShape(2.dp))
                    )
                }
            }
        }
    }
}

fun faceColor(f: Int): Color = when (f) {
    0 -> Color(0xFFF5F5F5)
    1 -> Color(0xFFD32F2F)
    2 -> Color(0xFF43A047)
    3 -> Color(0xFFFDD835)
    4 -> Color(0xFFFB8C00)
    5 -> Color(0xFF1E88E5)
    else -> Color(0xFF37474F)
}

private sealed class DragonItem {
    data class Marker(val label: String) : DragonItem()
    data class Move(val index: Int) : DragonItem()
}

@Composable
fun DragonDiagram(flat: List<FmcViewModel.FlatMove>, cursor: Int, niss: Boolean, modifier: Modifier) {
    if (flat.isEmpty()) return
    val listState = rememberLazyListState()
    LaunchedEffect(cursor) {
        if (cursor >= 0) listState.animateScrollToItem((cursor - 1).coerceAtLeast(0))
    }
    val items = remember(flat, niss) {
        ArrayList<DragonItem>().apply {
            flat.forEachIndexed { i, mv ->
                if (i == 0 || mv.phaseIdx != flat[i - 1].phaseIdx) {
                    add(DragonItem.Marker(if (i == 0) "⟲" else "⟲ NISS"))
                }
                add(DragonItem.Move(i))
            }
        }
    }
    LazyRow(
        state = listState,
        modifier = modifier,
        contentPadding = PaddingValues(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        itemsIndexed(items) { _, item ->
            when (item) {
                is DragonItem.Marker -> Text(
                    item.label,
                    fontSize = 10.sp,
                    color = Color(0xFF7FA6C9),
                    fontWeight = FontWeight.Bold
                )
                is DragonItem.Move -> {
                    val mv = flat[item.index]
                    val isCur = item.index == cursor
                    val done = item.index <= cursor
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(phaseColor(mv.phaseKey).copy(alpha = if (done) 0.95f else 0.35f))
                            .border(
                                width = if (isCur) 2.dp else 0.dp,
                                color = if (isCur) Color.White else Color.Transparent,
                                shape = RoundedCornerShape(6.dp)
                            )
                            .padding(horizontal = 6.dp, vertical = 4.dp)
                    ) {
                        Text(
                            CubieCube.moveName(mv.id),
                            color = Color.White,
                            fontSize = 12.sp,
                            fontWeight = if (isCur) FontWeight.Bold else FontWeight.Normal
                        )
                    }
                }
            }
        }
    }
}

fun phaseColor(key: String): Color = when (key) {
    "EO" -> Color(0xFF1E88E5)
    "DR" -> Color(0xFF43A047)
    "HTR" -> Color(0xFFFB8C00)
    else -> Color(0xFF8E24AA)
}

@Composable
fun PhaseCards(st: FmcViewModel.UiState, vm: FmcViewModel) {
    if (st.phases.isEmpty()) return
    LazyRow(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp)
    ) {
        itemsIndexed(st.phases) { pi, phase ->
            Card(
                colors = CardDefaults.cardColors(containerColor = Color(0xFF161B26)),
                modifier = Modifier.width(240.dp)
            ) {
                Column(modifier = Modifier.padding(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(phase.title, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.width(4.dp))
                        Text(
                            "${phase.alts.getOrNull(phase.chosen)?.seq?.size ?: 0} 步",
                            fontSize = 10.sp,
                            color = Color(0xFF8FD18F)
                        )
                    }
                    if (phase.note.isNotEmpty()) {
                        Text(phase.note, fontSize = 9.sp, color = Color(0xFF7FA6C9), maxLines = 2)
                    }
                    Spacer(Modifier.height(4.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        phase.alts.forEachIndexed { ai, alt ->
                            val selected = ai == phase.chosen
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(
                                        if (selected) phaseColor(phase.key) else Color(0xFF232A38)
                                    )
                                    .border(
                                        1.dp,
                                        if (selected) Color.White else Color(0xFF39414F),
                                        RoundedCornerShape(6.dp)
                                    )
                                    .clickable { vm.selectAlternative(pi, ai) }
                                    .padding(horizontal = 6.dp, vertical = 4.dp)
                            ) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text(
                                        "方案${'①' + ai}",
                                        fontSize = 10.sp,
                                        color = Color.White,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal
                                    )
                                    Text(
                                        "${alt.seq.size}步",
                                        fontSize = 9.sp,
                                        color = Color(0xFFB0BEC5)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ExplanationCard(st: FmcViewModel.UiState) {
    var expanded by remember { mutableStateOf(false) }
    val curPhase = st.phases.getOrNull(
        st.flat.getOrNull(st.cursor)?.phaseIdx ?: 0
    )
    if (!st.hasPlan) return
    Card(
        colors = CardDefaults.cardColors(containerColor = Color(0xFF141926)),
        modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp)
    ) {
        Column(modifier = Modifier.padding(8.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().clickable { expanded = !expanded }
            ) {
                Text(
                    "原理 · ${curPhase?.title ?: ""}",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color(0xFF8FD18F)
                )
                Spacer(Modifier.weight(1f))
                Text(if (expanded) "收起 ▲" else "展开 ▼", fontSize = 11.sp, color = Color.Gray)
            }
            if (expanded) {
                Text(
                    Explainer.phasePrinciple(curPhase?.key ?: "EO"),
                    fontSize = 11.sp,
                    lineHeight = 15.sp,
                    color = Color(0xFFCFD8DC)
                )
                if (st.niss) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        Explainer.nissPrinciple(),
                        fontSize = 11.sp,
                        lineHeight = 15.sp,
                        color = Color(0xFF7FA6C9)
                    )
                }
            }
        }
    }
}
