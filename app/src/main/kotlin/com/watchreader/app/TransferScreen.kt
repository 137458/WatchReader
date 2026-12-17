package com.watchreader.app

import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.wear.compose.material3.FilledTonalButton
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.CompactButton as WearCompactButton
import com.watchreader.device.GearVibration
import com.watchreader.device.CrownEventCollector
import com.watchreader.device.CrownFocusStepper
import com.watchreader.transfer.HttpTransferServer
import com.watchreader.transfer.TransferQrCode
import com.watchreader.transfer.TransferState
import com.watchreader.ui.CrownScalingList
import kotlinx.coroutines.flow.MutableSharedFlow
import androidx.wear.compose.foundation.lazy.rememberScalingLazyListState

@Composable
fun TransferScreen(
    model: ReaderViewModel,
    crown: MutableSharedFlow<Float>,
    focusCrown: MutableSharedFlow<Float>,
    hapticsEnabled: Boolean,
    vibration: GearVibration,
    pad: PaddingValues,
    onBack: () -> Unit
) {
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
    val layoutDirection = LocalLayoutDirection.current
    val listState = rememberScalingLazyListState()
    var focusedAction by rememberSaveable { mutableIntStateOf(0) }
    val focusStepper = remember { CrownFocusStepper() }
    val returnItemIndex = 4 +
        (if (state.address != null) 2 else 0) +
        (if (state.received > 0) 1 else 0) +
        (if (state.error != null) 1 else 0)
    val focusColor = MaterialTheme.colorScheme.primary
    fun Modifier.actionFocus(index: Int): Modifier =
        border(
            2.dp,
            if (focusedAction == index) focusColor else Color.Transparent,
            CircleShape
        ).semantics { selected = focusedAction == index }
    LaunchedEffect(focusCrown, hapticsEnabled, vibration, listState, returnItemIndex) {
        CrownEventCollector.collect(focusCrown) { delta ->
            val next = focusStepper.consume(delta, focusedAction, itemCount = 2)
            if (next != focusedAction) {
                focusedAction = next
                listState.scrollToItem(if (next == 0) 3 else returnItemIndex)
                if (hapticsEnabled) vibration.onFocusStep()
            }
        }
    }
    LaunchedEffect(state.address) {
        if (state.address != null) listState.scrollToItem(4)
    }
    CrownScalingList(
        crown = crown,
        hapticsEnabled = hapticsEnabled,
        vibration = vibration,
        modifier = Modifier.fillMaxSize().padding(
            start = pad.calculateLeftPadding(layoutDirection),
            end = pad.calculateRightPadding(layoutDirection)
        ),
        contentPadding = PaddingValues(
            top = pad.calculateTopPadding() + 8.dp,
            bottom = pad.calculateBottomPadding() + 8.dp
        ),
        rotaryEnabled = false,
        state = listState
    ) {
        item {
            Text(
                "无线传书",
                Modifier.fillMaxWidth().padding(vertical = 3.dp),
                style = MaterialTheme.typography.titleMedium,
                textAlign = TextAlign.Center
            )
        }
        item {
            Text(
                if (running) "服务已开启" else "服务已关闭",
                Modifier.fillMaxWidth().padding(vertical = 3.dp),
                color = if (running) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.labelLarge,
                textAlign = TextAlign.Center
            )
        }
        item {
            Text(
                "手机扫码上传；离开此页后服务自动关闭。",
                Modifier.fillMaxWidth().padding(vertical = 3.dp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
        item {
            FilledTonalButton(
                onClick = {
                    if (running) {
                        server.stop()
                        running = false
                        state = state.copy(running = false, address = null, error = null)
                    } else {
                        try {
                            server.start { state = it }
                            running = true
                        } catch (error: Exception) {
                            running = false
                            state = TransferState(error = error.message ?: "服务启动失败")
                        }
                    }
                },
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).actionFocus(0)
            ) {
                Text(if (running) "停止服务" else "开启服务", maxLines = 1)
            }
        }
        state.address?.let { address ->
            item {
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    TransferQrImage(address)
                }
            }
            item {
                Text(
                    address,
                    Modifier.fillMaxWidth().padding(vertical = 3.dp),
                    color = MaterialTheme.colorScheme.primary,
                    style = MaterialTheme.typography.labelMedium,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        if (state.received > 0) {
            item {
                Text(
                    "已接收 ${state.received / 1024} KiB",
                    Modifier.fillMaxWidth().padding(vertical = 3.dp),
                    style = MaterialTheme.typography.labelSmall,
                    textAlign = TextAlign.Center
                )
            }
        }
        state.error?.let { message ->
            item {
                Text(
                    message,
                    Modifier.fillMaxWidth().padding(vertical = 3.dp),
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.labelSmall,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        item {
            WearCompactButton(
                onClick = onBack,
                modifier = Modifier.fillMaxWidth().actionFocus(1)
            ) {
                Text("返回书架")
            }
        }
    }
}

@Composable
private fun TransferQrImage(address: String) {
    val image = remember(address) {
        runCatching {
            val matrix = TransferQrCode.encode(address, 240)
            val size = matrix.width
            val pixels = IntArray(size * size) { index ->
                if (matrix[index % size, index / size]) AndroidColor.BLACK else AndroidColor.WHITE
            }
            Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888).apply {
                setPixels(pixels, 0, size, 0, 0, size, size)
            }.asImageBitmap()
        }.getOrNull()
    }
    if (image != null) {
        Image(
            bitmap = image,
            contentDescription = "扫描二维码，在手机打开传书页面",
            modifier = Modifier.size(120.dp).background(androidx.compose.ui.graphics.Color.White)
        )
    } else {
        Text(
            "二维码生成失败",
            color = MaterialTheme.colorScheme.error,
            style = MaterialTheme.typography.bodySmall
        )
    }
}
