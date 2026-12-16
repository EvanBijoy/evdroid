package com.opendroid.ai.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Compatibility wrapper forwarding [CapriPerchSprite] to [CapriCharacterRig]
 * backed by the extracted `capri-desktop` sprite artwork.
 */
@Composable
fun CapriPerchSprite(
    state: CapriSpriteState,
    modifier: Modifier = Modifier,
    size: Dp = 74.dp,
    onPoke: ((String) -> Unit)? = null
) {
    CapriCharacterRig(
        state = state,
        modifier = modifier,
        size = size,
        onPoke = onPoke
    )
}
