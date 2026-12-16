package com.watchreader.app

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.watchreader.core.Preferences
import com.watchreader.device.GearVibration
import com.watchreader.reading.Rsvp
import com.watchreader.reading.RsvpCrownInput
import com.watchreader.reading.StrongDamper
import com.watchreader.transfer.HttpTransferServer
import com.watchreader.transfer.TransferState
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.collectLatest

@Composable
fun RsvpScreen(open: OpenBook, prefs: Preferences, crown: MutableSharedFlow<Float>, vibration: GearVibration, onBack: () -> Unit, pad: PaddingValues) {
    val source = remember(open.book.id) { open.document.read(open.book.progress, 64 * 1024) }
    val tokens = remember(source) { Rsvp.tokenize(source, open.book.progress) }
    var index by remember(open.book.id) { mutableIntStateOf(0) }
    var rate by remember { mutableIntStateOf(prefs.readingSpeed) }
    var playing by remember { mutableStateOf(true) }
    val crownInput = remember { RsvpCrownInput() }
    LaunchedEffect(playing, index, rate, tokens) {
        if (playing && tokens.isNotEmpty()) {
            kotlinx.coroutines.delay(Rsvp.millis(tokens[index.coerceIn(tokens.indices)], rate))
            if (index + 1 < tokens.size) index++ else playing = false
        }
    }
    LaunchedEffect(open.book.id, prefs.haptics) {
        crown.collectLatest { delta ->
            val response = crownInput.consume(delta, System.currentTimeMillis(), prefs.haptics)
            if (response.rateDelta != 0) rate = (rate + response.rateDelta * 20).coerceIn(60, 900)
            if (response.vibrationPixels != 0) vibration.onConsumed(response.vibrationPixels)
        }
    }
    Column(Modifier.padding(pad).fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("闪读 · ${rate} WPM", color = MaterialTheme.colorScheme.primary)
        Text(tokens.getOrNull(index)?.text ?: "没有可读文本", Modifier.fillMaxWidth().weight(1f).padding(8.dp), textAlign = TextAlign.Center, fontSize = 24.sp)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) { FilledTonalButton({ playing = !playing }, Modifier.weight(1f).height(48.dp)) { Text(if (playing) "暂停" else "继续") }; OutlinedButton({ index = (index - 5).coerceAtLeast(0) }, Modifier.weight(1f).height(48.dp)) { Text("回退") }; Button(onBack, Modifier.weight(1f).height(48.dp)) { Text("正文") } }
    }
}

@Composable
fun ChapterScreen(open: OpenBook, onBack: () -> Unit, select: (Int) -> Unit, pad: PaddingValues) {
    Column(Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) { Text("目录", style = MaterialTheme.typography.headlineSmall); open.document.index.chapters.forEach { chapter -> OutlinedButton({ select(chapter.start) }, Modifier.fillMaxWidth().height(48.dp)) { Text(chapter.title, maxLines = 1) } }; OutlinedButton(onBack, Modifier.fillMaxWidth().height(48.dp)) { Text("返回") } }
}

@Composable
fun BookmarkScreen(open: OpenBook, onBack: () -> Unit, select: (Int) -> Unit, pad: PaddingValues) {
    Column(Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) { Text("书签", style = MaterialTheme.typography.headlineSmall); if (open.book.bookmarks.isEmpty()) Text("还没有书签") else open.book.bookmarks.forEach { mark -> OutlinedButton({ select(mark.offset) }, Modifier.fillMaxWidth().height(48.dp)) { Text("${mark.offset} · ${mark.label.ifBlank { "未命名" }}") } }; OutlinedButton(onBack, Modifier.fillMaxWidth().height(48.dp)) { Text("返回") } }
}

@Composable
fun TransferScreen(model: ReaderViewModel, pad: PaddingValues) {
    var running by remember { mutableStateOf(false) }
    var state by remember { mutableStateOf(com.watchreader.transfer.TransferState()) }
    val server = remember {
        HttpTransferServer(model.transferStaging()) { name, input -> model.importStreamBlocking(name, input) }
    }
    val lifecycleOwner = LocalLifecycleOwner.current
    androidx.compose.runtime.DisposableEffect(lifecycleOwner, server) {
        val binding = ForegroundTransferBinding(lifecycleOwner, server) {
            running = false
            state = TransferState()
        }
        onDispose { binding.dispose() }
    }
    Column(Modifier.padding(pad).fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("无线传书", style = MaterialTheme.typography.headlineSmall)
        Text("仅在此页面监听，离开页面自动关闭。")
        FilledTonalButton({
            running = !running
            if (running) server.start { state = it } else server.stop()
        }, Modifier.fillMaxWidth().height(48.dp)) { Text(if (running) "停止服务" else "开启服务") }
        state.address?.let { Text(it, color = MaterialTheme.colorScheme.primary) }
        if (state.received > 0) Text("已接收 ${state.received / 1024} KiB")
        state.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
    }
}
