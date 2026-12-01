package com.splittrip.app.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.splittrip.app.R
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

/**
 * DESIGN §5: the adaptive launcher icon under two launcher masks plus its themed (monochrome) layer, and the splash
 * icon on `paper` in both themes. The platform draws these itself, so this is the only way to see them in review.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class BrandScreenshotTest {
    @Composable
    private fun AdaptiveIcon(shape: Shape, monochrome: Boolean = false) {
        val background = if (monochrome) Color(0xFFDCE2FF) else colorResource(R.color.launcher_background)
        Box(Modifier.size(108.dp).clip(shape).background(background)) {
            Image(
                painterResource(if (monochrome) R.drawable.ic_launcher_monochrome else R.drawable.ic_launcher_foreground),
                contentDescription = null,
                colorFilter = if (monochrome) ColorFilter.tint(Color(0xFF1A2A7A)) else null,
            )
        }
    }

    @Test
    fun launcherIcon() = Screenshots.capture("launcher_icon", dark = false, fontScale = 1.0f) {
        Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(24.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                AdaptiveIcon(CircleShape)
                AdaptiveIcon(RoundedCornerShape(28.dp))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                AdaptiveIcon(CircleShape, monochrome = true)
                Box(Modifier.size(48.dp).clip(CircleShape).background(colorResource(R.color.launcher_background))) {
                    Image(painterResource(R.drawable.ic_launcher_foreground), null, Modifier.size(48.dp))
                }
            }
        }
    }

    @Test
    fun splash() {
        for (dark in listOf(false, true)) {
            Screenshots.capture("splash", dark = dark, fontScale = 1.0f) {
                Box(Modifier.fillMaxSize().background(colorResource(R.color.brand_paper)), contentAlignment = Alignment.Center) {
                    Image(painterResource(R.drawable.splash_icon), contentDescription = null, Modifier.size(240.dp))
                }
            }
        }
    }
}
