package com.example.ui.components

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.focus.onFocusEvent
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

/**
 * Automatically scrolls the containing scrollable container so the focused field
 * (plus [extraBottomDp] of breathing room for the label/action button below it)
 * remains visible above the on-screen keyboard.
 */
@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
fun Modifier.bringIntoViewOnFocus(extraBottomDp: Dp = 72.dp): Modifier = composed {
    val requester = remember { BringIntoViewRequester() }
    val density = LocalDensity.current
    var isFocused by remember { mutableStateOf(false) }
    var fieldSize by remember { mutableStateOf(IntSize.Zero) }
    val imeVisible = WindowInsets.isImeVisible

    suspend fun scrollFieldIntoView() {
        val extraPx = with(density) { extraBottomDp.toPx() }
        val rect = if (fieldSize.width > 0 && fieldSize.height > 0) {
            Rect(
                left = 0f,
                top = 0f,
                right = fieldSize.width.toFloat(),
                bottom = fieldSize.height.toFloat() + extraPx
            )
        } else {
            null
        }
        requester.bringIntoView(rect)
    }

    LaunchedEffect(isFocused, imeVisible) {
        if (isFocused) {
            delay(110)
            scrollFieldIntoView()
            if (imeVisible) {
                delay(180)
                scrollFieldIntoView()
            }
        }
    }

    this
        .onSizeChanged { fieldSize = it }
        .bringIntoViewRequester(requester)
        .onFocusEvent { focusState ->
            isFocused = focusState.isFocused
        }
}

/**
 * Scrollable, IME-safe Column for AlertDialog form bodies so inputs and validation
 * messages remain accessible when the soft keyboard opens inside a dialog window.
 */
@Composable
fun ScrollableDialogColumn(
    modifier: Modifier = Modifier,
    verticalArrangement: Arrangement.Vertical = Arrangement.spacedBy(10.dp),
    content: @Composable ColumnScope.() -> Unit
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .imePadding()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = verticalArrangement,
        content = content
    )
}
