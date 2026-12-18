package com.watchreader.app

import android.graphics.Color as AndroidColor
import android.view.KeyEvent as AndroidKeyEvent
import androidx.core.graphics.createBitmap
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme as M3MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.wear.compose.foundation.lazy.AutoCenteringParams
import androidx.wear.compose.foundation.lazy.rememberScalingLazyListState
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.FilledTonalButton
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import com.watchreader.device.CrownEventCollector
import com.watchreader.device.CrownFocusStepper
import com.watchreader.device.GearVibration
import com.watchreader.transfer.HttpTransferServer
import com.watchreader.transfer.TransferLibraryOps
import com.watchreader.transfer.TransferQrCode
import com.watchreader.transfer.TransferState
import com.watchreader.ui.CrownScalingList
import com.watchreader.ui.WatchMotion
import com.watchreader.ui.rememberRoundMetrics
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun TransferScreen(
    model: ReaderViewModel,
    crown: MutableSharedFlow<Float>,
    focusCrown: MutableSharedFlow<Float>,
    hapticsEnabled: Boolean,
    vibration: GearVibration,
    pad: PaddingValues,
    onBack: () -> Unit,
    libraryOps: TransferLibraryOps? = null,
    onStagedImport: (suspend (String, java.io.File) -> Unit)? = null
) {
    val scope = rememberCoroutineScope()
    var running by remember { mutableStateOf(false) }
    var starting by remember { mutableStateOf(false) }
    val serverStateFlow = remember { MutableStateFlow(TransferState()) }
    val state by serverStateFlow.collectAsState()
    val server = remember(libraryOps, onStagedImport) {
        if (libraryOps == null && onStagedImport == null) {
            HttpTransferServer(model.transferStaging()) { name, input ->
                model.importStreamBlocking(name, input)
            }
        } else {
            HttpTransferServer(
                staging = model.transferStaging(),
                libraryOps = libraryOps ?: object : TransferLibraryOps {},
                onStagedFile = onStagedImport,
                onFile = { name, input -> model.importStreamBlocking(name, input) }
            )
        }
    }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, server) {
        val binding = ForegroundTransferBinding(lifecycleOwner, server) {
            running = false
            starting = false
            serverStateFlow.value = TransferState()
        }
        onDispose { binding.dispose() }
    }
    val toggleServer: () -> Unit = {
        if (!starting) {
            if (running) {
                running = false
                serverStateFlow.value = TransferState()
                scope.launch(Dispatchers.IO) { server.stop() }
            } else {
                starting = true
                scope.launch {
                    val result = runCatching {
                        withContext(Dispatchers.IO) {
                            server.start { next -> serverStateFlow.value = next }
                        }
                    }
                    starting = false
                    result.onSuccess {
                        running = true
                    }.onFailure { error ->
                        running = false
                        serverStateFlow.value = TransferState(error = error.message ?: "服务启动失败")
                    }
                }
            }
        }
    }
    val metrics = rememberRoundMetrics()
    val listHorizontal = metrics.listHorizontalDp.dp
    val listState = rememberScalingLazyListState(initialCenterItemIndex = 1)
    var focusedAction by rememberSaveable { mutableIntStateOf(0) }
    val focusStepper = remember { CrownFocusStepper() }
    val focusRequester = remember { FocusRequester() }
    val itemKeys = buildList {
        add("transfer-title")
        add("transfer-status")
        add("transfer-hint")
        add("transfer-toggle")
        if (state.address != null) {
            add("transfer-qr")
            add("transfer-url")
        }
        if (state.received > 0) add("transfer-received")
        if (state.error != null) add("transfer-error")
        add("transfer-back")
    }
    val toggleItemIndex = itemKeys.indexOf("transfer-toggle")
    val qrItemIndex = itemKeys.indexOf("transfer-qr")
    val returnItemIndex = itemKeys.indexOf("transfer-back")

    LaunchedEffect(Unit) {
        focusRequester.requestFocus()
    }
    LaunchedEffect(focusCrown, hapticsEnabled, vibration, listState, toggleItemIndex, returnItemIndex) {
        CrownEventCollector.collect(focusCrown) { delta ->
            val next = focusStepper.consume(delta, focusedAction, itemCount = 2)
            if (next != focusedAction) {
                focusedAction = next
                listState.scrollToItem(if (next == 0) toggleItemIndex else returnItemIndex)
                if (hapticsEnabled) vibration.onFocusStep()
            }
        }
    }
    LaunchedEffect(state.address, qrItemIndex) {
        if (state.address != null && qrItemIndex >= 0) listState.scrollToItem(qrItemIndex)
    }

    CrownScalingList(
        crown = crown,
        hapticsEnabled = hapticsEnabled,
        vibration = vibration,
        modifier = Modifier
            .fillMaxSize()
            .focusRequester(focusRequester)
            .focusable()
            .onPreviewKeyEvent { keyEvent ->
                val code = keyEvent.nativeKeyEvent.keyCode
                val isConfirm = code == AndroidKeyEvent.KEYCODE_DPAD_CENTER ||
                    code == AndroidKeyEvent.KEYCODE_ENTER ||
                    code == AndroidKeyEvent.KEYCODE_NUMPAD_ENTER
                if (isConfirm && keyEvent.type == KeyEventType.KeyUp) {
                    if (focusedAction == 0) toggleServer() else onBack()
                    true
                } else {
                    false
                }
            },
        showEdgeFade = true,
        contentPadding = PaddingValues(
            start = listHorizontal,
            end = listHorizontal,
            top = (pad.calculateTopPadding() - 16.dp).coerceAtLeast(20.dp),
            bottom = (pad.calculateBottomPadding() - 14.dp).coerceAtLeast(24.dp)
        ),
        rotaryEnabled = false,
        autoCentering = AutoCenteringParams(itemIndex = 0),
        state = listState
    ) {
        item(key = "transfer-title") {
            Text(
                "无线传书",
                Modifier.fillMaxWidth().padding(vertical = 2.dp),
                color = M3MaterialTheme.colorScheme.primary,
                style = MaterialTheme.typography.titleMedium,
                textAlign = TextAlign.Center
            )
        }
        item(key = "transfer-status") {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                Row(
                    Modifier
                        .clip(CircleShape)
                        .background(
                            if (running) M3MaterialTheme.colorScheme.secondaryContainer
                            else M3MaterialTheme.colorScheme.surfaceContainerHigh
                        )
                        .padding(horizontal = 10.dp, vertical = 3.dp),
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(
                                if (running) M3MaterialTheme.colorScheme.secondary
                                else M3MaterialTheme.colorScheme.outline
                            )
                    )
                    Text(
                        if (running) "服务已开启" else "服务已关闭",
                        color = if (running) M3MaterialTheme.colorScheme.onSecondaryContainer else M3MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            }
        }
        item(key = "transfer-hint") {
            Text(
                "手机扫码上传或管理书架（下载/删除）；离开此页后服务自动关闭。",
                Modifier.fillMaxWidth().padding(vertical = 2.dp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
        item(key = "transfer-toggle") {
            TransferFocusButton(
                label = if (running) "停止服务" else if (starting) "启动中..." else "开启服务",
                focused = focusedAction == 0,
                onClick = toggleServer
            )
        }
        state.address?.let { address ->
            item(key = "transfer-qr") {
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    TransferQrImage(address)
                }
            }
            item(key = "transfer-url") {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(M3MaterialTheme.colorScheme.surfaceContainerLow)
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        address,
                        color = MaterialTheme.colorScheme.primary,
                        style = MaterialTheme.typography.labelMedium.copy(fontFamily = FontFamily.Monospace),
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
        if (state.received > 0) {
            item(key = "transfer-received") {
                Text(
                    "已接收 ${state.received / 1024} KiB",
                    Modifier.fillMaxWidth().padding(vertical = 2.dp),
                    style = MaterialTheme.typography.labelSmall,
                    color = M3MaterialTheme.colorScheme.secondary,
                    textAlign = TextAlign.Center
                )
            }
        }
        state.error?.let { message ->
            item(key = "transfer-error") {
                Text(
                    message,
                    Modifier.fillMaxWidth().padding(vertical = 2.dp),
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.labelSmall,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        item(key = "transfer-back") {
            TransferFocusButton(
                label = "返回书架",
                focused = focusedAction == 1,
                onClick = onBack
            )
        }
    }
}

@Composable
private fun TransferFocusButton(
    label: String,
    focused: Boolean,
    onClick: () -> Unit
) {
    val scale by animateFloatAsState(
        targetValue = if (focused) 1.02f else 1f,
        animationSpec = tween(WatchMotion.DUR_CONTENT_CHANGE),
        label = "transfer-focus-scale"
    )
    FilledTonalButton(
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .semantics { selected = focused }
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            },
        shape = CircleShape,
        colors = if (focused) {
            ButtonDefaults.filledTonalButtonColors(
                containerColor = M3MaterialTheme.colorScheme.primaryContainer,
                contentColor = M3MaterialTheme.colorScheme.onPrimaryContainer
            )
        } else {
            ButtonDefaults.filledTonalButtonColors(
                containerColor = M3MaterialTheme.colorScheme.surfaceContainerHigh,
                contentColor = M3MaterialTheme.colorScheme.onSurface
            )
        },
        border = if (focused) {
            BorderStroke(2.dp, M3MaterialTheme.colorScheme.primary)
        } else {
            BorderStroke(1.dp, M3MaterialTheme.colorScheme.outlineVariant)
        }
    ) {
        Text(label, maxLines = 1)
    }
}

private sealed interface QrRenderState {
    data object Loading : QrRenderState
    data class Ready(val bitmap: ImageBitmap) : QrRenderState
    data object Error : QrRenderState
}

@Composable
private fun TransferQrImage(address: String) {
    val renderState by produceState<QrRenderState>(initialValue = QrRenderState.Loading, key1 = address) {
        value = withContext(Dispatchers.Default) {
            runCatching {
                val matrix = TransferQrCode.encode(address, 256)
                val size = matrix.width
                val pixels = IntArray(size * size) { index ->
                    if (matrix[index % size, index / size]) AndroidColor.BLACK else AndroidColor.WHITE
                }
                createBitmap(size, size).apply {
                    setPixels(pixels, 0, size, 0, 0, size, size)
                }.asImageBitmap()
            }.fold(
                onSuccess = { QrRenderState.Ready(it) },
                onFailure = { QrRenderState.Error }
            )
        }
    }
    when (val current = renderState) {
        QrRenderState.Loading -> {
            Box(
                Modifier
                    .size(140.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(M3MaterialTheme.colorScheme.surfaceContainerLow),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    "生成二维码...",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.labelSmall
                )
            }
        }
        is QrRenderState.Ready -> {
            Box(
                Modifier
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color.White)
                    .padding(8.dp)
            ) {
                Image(
                    bitmap = current.bitmap,
                    contentDescription = "扫描二维码，在手机打开传书页面",
                    modifier = Modifier.size(124.dp)
                )
            }
        }
        QrRenderState.Error -> {
            Text(
                "二维码生成失败",
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall
            )
        }
    }
}
