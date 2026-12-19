package com.wb.attendance.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.wb.attendance.R

/**
 * Renders the Mal Municipality crest softly centered behind screen content
 * as an official watermark without affecting foreground contrast or touch events.
 */
@Composable
fun MunicipalityWatermarkBackground(
    modifier: Modifier = Modifier,
    alpha: Float = 0.06f,
    content: @Composable BoxScope.() -> Unit
) {
    Box(modifier = modifier.fillMaxSize()) {
        Image(
            painter = painterResource(id = R.drawable.ic_mal_municipality_logo),
            contentDescription = null,
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .align(Alignment.Center)
                .size(280.dp)
                .alpha(alpha)
        )
        content()
    }
}
