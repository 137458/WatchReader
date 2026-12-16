package com.watchreader.ui

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalConfiguration
import com.watchreader.device.RoundLayout

@Composable
fun WatchScaffold(content: @Composable (PaddingValues) -> Unit) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val configuration = LocalConfiguration.current
        val inset = RoundLayout.insets(
            widthDp = maxWidth.value,
            heightDp = maxHeight.value,
            round = configuration.isScreenRound
        )
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = MaterialTheme.colorScheme.background,
            contentWindowInsets = WindowInsets(0.dp)
        ) {
            content(PaddingValues(
                start = inset.horizontal.dp,
                end = inset.horizontal.dp,
                top = inset.top.dp,
                bottom = inset.bottom.dp
            ))
        }
    }
}
