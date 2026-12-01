package com.ayemoon.fmcrubik.ui

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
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
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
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
import androidx.compose.ui.graphics.Brush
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

private val BgTop = Color(0xFF111A30)
private val BgBottom = Color(0xFF080B14)
private val PanelBg = Color(0xFF131A2A)
private val PanelBorder = Color(0xFF26304A)
private val TextMain = Color(0xFFE8EDF7)
private val TextDim = Color(0xFF93A0B8)
private val TextFaint = Color(0xFF66738C)
private val AccentBlue = Color(0xFF7FB3FF)
private val AccentGreen = Color(0xFF8FD18F)
private val AccentGold = Color(0xFFFFD54F)

class MainActivity : ComponentActivity() {

    private val vm: FmcViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(
                colorScheme = darkColorScheme(
                    primary = AccentBlue,
                    onPrimary = Color(0xFF06122B),
                    secondary = AccentGreen,
                    background = BgBottom,
                    surface = PanelBg,
                    surfaceVariant = Color(0xFF1A2233),
                    onBackground = TextMain,
                    onSurface = TextMain,
                    onSurfaceVariant = TextDim,
                    outline = PanelBorder
                )
            ) {
                Surface(modifier = Modifier.fillMaxSize(), color = BgBottom) {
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

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(BgTop, BgBottom)))
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .systemBarsPadding()
                .padding(horizontal = 14.dp)
        ) {

            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 8.dp)
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(34.dp)
                        .clip(RoundedCornerShape(9.dp))
                        .background(Brush.linearGradient(listOf(Color(0xFF2A4A8F), AccentBlue)))
                ) {
                    Text("F", fontSize = 18.sp, fontWeight = FontWeight.Black, color = Color(0xFF0A1226))
                }
                Spacer(Modifier.width(10.dp))
                Column {
                    Text("FMC 魔方最少步", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = TextMain)
                    Text("DR 降群 · NISS · 构块", fontSize = 10.sp, color = TextFaint)
                }
                Spacer(Modifier.weight(1f))
                if (st.niss) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(Color(0xFF1A2C4A))
                            .border(1.dp, Color(0xFF3D5A8A), RoundedCornerShape(6.dp))
                            .padding(horizontal = 8.dp, vertical = 3.dp)
                    ) {
                        Text("NISS", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = AccentBlue)
                    }
                }
            }

            Card(
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(containerColor = PanelBg),
                modifier = Modifier.fillMaxWidth().border(1.dp, PanelBorder, RoundedCornerShape(14.dp))
            ) {
                Column(Modifier.padding(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            value = st.scrambleText,
                            onValueChange = vm::updateScrambleText,
                            modifier = Modifier.weight(1f),
                            placeholder = { Text("输入打乱序列，如 R U2 F' D L2 B", fontSize = 11.sp, color = TextFaint) },
                            singleLine = true,
                            textStyle = MaterialTheme.typography.bodySmall.copy(color = TextMain),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = AccentBlue,
                                unfocusedBorderColor = PanelBorder,
                                cursorColor = AccentBlue
                            ),
                            shape = RoundedCornerShape(10.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        OutlinedButton(
                            onClick = vm::randomScramble,
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                        ) { Text("随机", fontSize = 12.sp) }
                        Spacer(Modifier.width(6.dp))
                        OutlinedButton(
                            onClick = vm::applyScrambleText,
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                        ) { Text("载入", fontSize = 12.sp) }
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Button(
                            onClick = vm::solve,
                            enabled = st.tablesReady && !st.solving,
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = AccentBlue, contentColor = Color(0xFF06122B)),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(if (st.solving) "求解中…" else "⚡ 求解 FMC", fontSize = 14.sp, fontWeight = FontWeight.Bold)
                        }
                        Spacer(Modifier.width(10.dp))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(Color(0xFF0F1522))
                                .border(1.dp, if (st.deepMode) AccentGold.copy(alpha = 0.5f) else PanelBorder, RoundedCornerShape(10.dp))
                                .padding(horizontal = 10.dp, vertical = 2.dp)
                        ) {
                            Text("深搜", fontSize = 12.sp, fontWeight = if (st.deepMode) FontWeight.Bold else FontWeight.Normal, color = if (st.deepMode) AccentGold else TextDim)
                            Switch(
                                checked = st.deepMode,
                                onCheckedChange = { vm.toggleDeepMode() },
                                colors = SwitchDefaults.colors(checkedTrackColor = AccentGold.copy(alpha = 0.7f))
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(8.dp))

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StatChip("总步数", "${st.totalMoves}", AccentGreen, Modifier.weight(1f))
                StatChip(
                    "进度",
                    if (st.flat.isEmpty()) "—" else "${st.cursor + 1}/${st.flat.size}",
                    AccentBlue,
                    Modifier.weight(1f)
                )
                StatChip("模式", if (st.deepMode) "深搜" else "快速", AccentGold, Modifier.weight(1f))
            }

            Spacer(Modifier.height(8.dp))

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .clip(RoundedCornerShape(18.dp))
                    .background(Color(0xFF0A0E19))
                    .border(1.dp, PanelBorder, RoundedCornerShape(18.dp))
            ) {
                AndroidView(
                    factory = { ctx ->
                        CubeGLView(ctx).also { view -> glView = view; vm.renderer = view.renderer }
                    },
                    modifier = Modifier.fillMaxSize()
                )
                Column(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    ProjectionPanel("D", st.facelets, 3)
                    Spacer(Modifier.height(5.dp))
                    ProjectionPanel("L", st.facelets, 4)
                    Spacer(Modifier.height(5.dp))
                    ProjectionPanel("B", st.facelets, 5)
                }
                if (st.solved) {
                    Box(Modifier.fillMaxSize().background(Color(0x22000000)), contentAlignment = Alignment.Center) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier
                                .clip(RoundedCornerShape(18.dp))
                                .background(Color(0xCC0D1424))
                                .border(1.dp, AccentGold.copy(alpha = 0.55f), RoundedCornerShape(18.dp))
                                .padding(horizontal = 28.dp, vertical = 18.dp)
                        ) {
                            Text("🎉", fontSize = 38.sp)
                            Text("已还原！", fontSize = 20.sp, fontWeight = FontWeight.Black, color = AccentGold, modifier = Modifier.padding(top = 6.dp))
                            Text("共 ${st.totalMoves} 步", fontSize = 13.sp, color = TextDim, modifier = Modifier.padding(top = 2.dp))
                        }
                    }
                }
                if (st.solving) {
                    Box(Modifier.fillMaxSize().background(Color(0x66050810)), contentAlignment = Alignment.Center) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier
                                .clip(RoundedCornerShape(16.dp))
                                .background(Color(0xE60D1424))
                                .border(1.dp, PanelBorder, RoundedCornerShape(16.dp))
                                .padding(horizontal = 30.dp, vertical = 20.dp)
                        ) {
                            CircularProgressIndicator(color = AccentBlue)
                            Spacer(Modifier.height(12.dp))
                            Text(
                                if (st.deepMode) "深搜求解中（可达几十秒）…" else "求解中…",
                                color = TextMain,
                                fontSize = 13.sp
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(8.dp))
            DragonDiagram(st.flat, st.cursor, st.niss, Modifier.fillMaxWidth().height(54.dp))

            val curMove = st.flat.getOrNull(st.cursor)
            val curPhase = curMove?.let { m -> st.phases.getOrNull(m.phaseIdx) }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color(0xE6101626))
                    .border(1.dp, curPhase?.let { phaseColor(it.key).copy(alpha = 0.45f) } ?: PanelBorder, RoundedCornerShape(10.dp))
                    .padding(horizontal = 10.dp, vertical = 6.dp)
            ) {
                if (curMove != null && curPhase != null) {
                    Box(Modifier.size(7.dp).clip(CircleShape).background(phaseColor(curPhase.key)))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        "${CubieCube.moveName(curMove.id)}",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Black,
                        color = TextMain
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(curMove.note, fontSize = 11.sp, color = TextDim, maxLines = 2, overflow = TextOverflow.Ellipsis)
                } else {
                    Text(
                        if (st.hasPlan) "起点（尚未转动）" else "载入打乱后点击「求解 FMC」",
                        fontSize = 12.sp,
                        color = TextFaint
                    )
                }
            }

            Spacer(Modifier.height(6.dp))
            PhaseCards(st, vm)

            Spacer(Modifier.height(6.dp))
            ControlBar(st, vm)

            if (st.message != null) {
                Spacer(Modifier.height(6.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color(0xFF2A1B20))
                        .border(1.dp, Color(0xFFEF9A9A).copy(alpha = 0.45f), RoundedCornerShape(10.dp))
                        .padding(horizontal = 10.dp, vertical = 7.dp)
                ) {
                    Text("⚠", fontSize = 12.sp, color = Color(0xFFEF9A9A))
                    Spacer(Modifier.width(8.dp))
                    Text(st.message!!, fontSize = 11.sp, color = Color(0xFFFFCDD2))
                }
            }

            Spacer(Modifier.height(6.dp))
            ExplanationCard(st)
            Spacer(Modifier.height(4.dp))
        }

        if (!st.tablesReady) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0xFA080B14)),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(32.dp)) {
                    Text("FMC", fontSize = 40.sp, fontWeight = FontWeight.Black, color = AccentBlue)
                    Text("魔方最少步求解器", fontSize = 14.sp, color = TextDim, modifier = Modifier.padding(top = 4.dp))
                    Spacer(Modifier.height(28.dp))
                    CircularProgressIndicator(color = AccentBlue)
                    Spacer(Modifier.height(18.dp))
                    Text("构建剪枝表：${st.buildProgress}", color = TextMain, fontSize = 12.sp)
                    Text("首次约 10~30 秒，之后秒开", color = TextFaint, fontSize = 11.sp, modifier = Modifier.padding(top = 4.dp))
                }
            }
        }
    }
}

@Composable
fun StatChip(label: String, value: String, accent: Color, modifier: Modifier = Modifier) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(PanelBg)
            .border(1.dp, PanelBorder, RoundedCornerShape(10.dp))
            .padding(vertical = 7.dp)
    ) {
        Text(value, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = accent)
        Text(label, fontSize = 9.sp, color = TextFaint)
    }
}

@Composable
fun ControlBar(st: FmcViewModel.UiState, vm: FmcViewModel) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(PanelBg)
            .border(1.dp, PanelBorder, RoundedCornerShape(14.dp))
            .padding(horizontal = 10.dp, vertical = 7.dp)
    ) {
        OutlinedButton(
            onClick = vm::prev,
            enabled = st.cursor >= 0,
            shape = RoundedCornerShape(10.dp),
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 4.dp)
        ) { Text("⟲", fontSize = 16.sp, fontWeight = FontWeight.Bold) }
        Spacer(Modifier.width(8.dp))
        Button(
            onClick = vm::togglePlay,
            enabled = st.hasPlan && st.flat.isNotEmpty(),
            shape = RoundedCornerShape(10.dp),
            colors = ButtonDefaults.buttonColors(containerColor = AccentGreen, contentColor = Color(0xFF0A1420)),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp)
        ) { Text(if (st.playing) "⏸" else "▶", fontSize = 15.sp, fontWeight = FontWeight.Bold) }
        Spacer(Modifier.width(8.dp))
        OutlinedButton(
            onClick = vm::next,
            enabled = st.flat.isNotEmpty() && st.cursor + 1 < st.flat.size,
            shape = RoundedCornerShape(10.dp),
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 4.dp)
        ) { Text("⟳", fontSize = 16.sp, fontWeight = FontWeight.Bold) }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Row {
                Text("速度", fontSize = 9.sp, color = TextFaint)
                Spacer(Modifier.weight(1f))
                Text("${(1000f / st.speedMs).toInt()} 步/秒", fontSize = 9.sp, color = TextDim)
            }
            Slider(
                value = 900f - st.speedMs,
                onValueChange = { vm.setSpeed(900f - it) },
                valueRange = 100f..700f,
                colors = SliderDefaults.colors(thumbColor = AccentBlue, activeTrackColor = AccentBlue),
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
fun ProjectionPanel(name: String, facelets: IntArray, face: Int) {
    Column(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(Color(0xCC0C1220))
            .border(1.dp, Color(0xFF2A3348), RoundedCornerShape(10.dp))
            .padding(5.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(name, color = TextDim, fontSize = 9.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(bottom = 3.dp))
        for (r in 0 until 3) {
            Row {
                for (c in 0 until 3) {
                    Box(
                        modifier = Modifier
                            .size(15.dp)
                            .padding(1.5.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(faceColor(facelets.getOrElse(face * 9 + r * 3 + c) { -1 }))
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
    if (flat.isEmpty()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = modifier
                .clip(RoundedCornerShape(10.dp))
                .background(Color(0x660D1420))
                .padding(horizontal = 10.dp)
        ) {
            Text("长龙图：求解后在此展示完整步骤时间线", fontSize = 10.sp, color = TextFaint)
        }
        return
    }
    val listState = rememberLazyListState()
    LaunchedEffect(cursor) {
        if (cursor >= 0) listState.animateScrollToItem((cursor - 1).coerceAtLeast(0))
    }
    val items = remember(flat, niss) {
        ArrayList<DragonItem>().apply {
            flat.forEachIndexed { i, mv ->
                if (i == 0 || mv.phaseIdx != flat[i - 1].phaseIdx) {
                    add(DragonItem.Marker(if (i == 0) "⭯" else "⭯ NISS"))
                }
                add(DragonItem.Move(i))
            }
        }
    }
    LazyRow(
        state = listState,
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(Color(0x660D1420)),
        contentPadding = PaddingValues(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        itemsIndexed(items) { _, item ->
            when (item) {
                is DragonItem.Marker -> Text(
                    item.label,
                    fontSize = 11.sp,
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
                            .clip(RoundedCornerShape(7.dp))
                            .background(phaseColor(mv.phaseKey).copy(alpha = if (done) 0.95f else 0.30f))
                            .border(
                                width = if (isCur) 2.dp else 1.dp,
                                color = if (isCur) Color.White else Color(0x2226304A),
                                shape = RoundedCornerShape(7.dp)
                            )
                            .padding(horizontal = 7.dp, vertical = 4.dp)
                    ) {
                        Text(
                            CubieCube.moveName(mv.id),
                            color = if (done) Color.White else Color(0xFFB8C2D4),
                            fontSize = 12.sp,
                            fontWeight = if (isCur) FontWeight.Black else FontWeight.Normal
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
    if (st.phases.isEmpty()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(Color(0x660D1420))
                .padding(horizontal = 10.dp, vertical = 8.dp)
        ) {
            Text("阶段方案卡：求解后每个阶段提供 5 种备选，点击实时切换", fontSize = 10.sp, color = TextFaint)
        }
        return
    }
    LazyRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        itemsIndexed(st.phases) { pi, phase ->
            Card(
                shape = RoundedCornerShape(13.dp),
                colors = CardDefaults.cardColors(containerColor = Color(0xFF101828)),
                modifier = Modifier
                    .width(252.dp)
                    .border(1.dp, phaseColor(phase.key).copy(alpha = 0.4f), RoundedCornerShape(13.dp))
            ) {
                Column {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(phaseColor(phase.key).copy(alpha = 0.15f))
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Box(Modifier.size(8.dp).clip(CircleShape).background(phaseColor(phase.key)))
                        Spacer(Modifier.width(6.dp))
                        Text(phase.title, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = TextMain)
                        Spacer(Modifier.weight(1f))
                        Text(
                            "${phase.alts.getOrNull(phase.chosen)?.seq?.size ?: 0} 步",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = AccentGreen
                        )
                    }
                    Column(Modifier.padding(8.dp)) {
                        if (phase.note.isNotEmpty()) {
                            Text(phase.note, fontSize = 9.sp, color = Color(0xFF7FA6C9), maxLines = 2)
                            Spacer(Modifier.height(5.dp))
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                            phase.alts.forEachIndexed { ai, alt ->
                                val selected = ai == phase.chosen
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(if (selected) phaseColor(phase.key) else Color(0xFF1B2334))
                                        .border(
                                            if (selected) 1.5.dp else 1.dp,
                                            if (selected) Color.White.copy(alpha = 0.85f) else Color(0xFF2A3348),
                                            RoundedCornerShape(8.dp)
                                        )
                                        .clickable { vm.selectAlternative(pi, ai) }
                                        .padding(horizontal = 9.dp, vertical = 6.dp)
                                ) {
                                    Text(
                                        "方案${'①' + ai}",
                                        fontSize = 10.sp,
                                        color = Color.White,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal
                                    )
                                    Text("${alt.seq.size}步", fontSize = 9.sp, color = Color(0xFFB0BEC5))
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
        shape = RoundedCornerShape(13.dp),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF101828)),
        modifier = Modifier.fillMaxWidth().border(1.dp, PanelBorder, RoundedCornerShape(13.dp))
    ) {
        Column(Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().clickable { expanded = !expanded }
            ) {
                if (curPhase != null) {
                    Box(Modifier.size(7.dp).clip(CircleShape).background(phaseColor(curPhase.key)))
                    Spacer(Modifier.width(7.dp))
                }
                Text(
                    "原理 · ${curPhase?.title ?: ""}",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = AccentGreen
                )
                Spacer(Modifier.weight(1f))
                Text(if (expanded) "收起 ▲" else "展开 ▼", fontSize = 11.sp, color = TextFaint)
            }
            if (expanded) {
                Spacer(Modifier.height(6.dp))
                LinearProgressIndicator(
                    progress = {
                        if (st.flat.isEmpty()) 0f
                        else (st.cursor + 1).toFloat() / st.flat.size
                    },
                    color = AccentBlue,
                    trackColor = Color(0xFF1B2334),
                    modifier = Modifier.fillMaxWidth().height(3.dp)
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    Explainer.phasePrinciple(curPhase?.key ?: "EO"),
                    fontSize = 11.sp,
                    lineHeight = 16.sp,
                    color = Color(0xFFCFD8DC)
                )
                if (st.niss) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        Explainer.nissPrinciple(),
                        fontSize = 11.sp,
                        lineHeight = 16.sp,
                        color = Color(0xFF7FA6C9)
                    )
                }
            }
        }
    }
}
