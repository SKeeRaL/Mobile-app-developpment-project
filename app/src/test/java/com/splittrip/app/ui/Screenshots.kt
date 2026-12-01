package com.splittrip.app.ui

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.github.takahirom.roborazzi.captureRoboImage
import com.splittrip.app.ui.theme.SplitTripTheme
import org.robolectric.RuntimeEnvironment
import java.io.File

/** Devices of the DESIGN §6 matrix. [suffix] is appended to the file name for the non-default device. */
enum class Device(val qualifiers: String, val suffix: String?) {
    PHONE("w360dp-h800dp-xxhdpi", null),
    SMALL("w320dp-h640dp-xhdpi", "320x640"),

    /** Not a real device: a 360dp-wide, very tall window that shows a long form in one image for review. */
    TALL("w360dp-h1800dp-xhdpi", "full"),
}

/**
 * Renders [content] for every (theme × font scale × device) combination of DESIGN §6 into
 * `docs/screenshots/<screen>_<theme>_<scale>[_<device>].png`. Images are written by `recordRoborazziDebug` and compared by
 * `verifyRoborazziDebug`; a plain test run only exercises the composition.
 * Test classes must be annotated with `@GraphicsMode(GraphicsMode.Mode.NATIVE)` and run with Robolectric.
 */
object Screenshots {
    private val dir: File = File(System.getProperty("splittrip.screenshots.dir") ?: "build/screenshots")

    fun matrix(
        screen: String,
        devices: List<Device> = listOf(Device.PHONE),
        scales: List<Float> = listOf(1.0f, 1.5f),
        content: @Composable () -> Unit,
    ) {
        for (device in devices) for (dark in listOf(false, true)) for (scale in scales) {
            capture(screen, dark, scale, device, content)
        }
    }

    fun capture(screen: String, dark: Boolean, fontScale: Float, device: Device = Device.PHONE, content: @Composable () -> Unit) {
        RuntimeEnvironment.setQualifiers(device.qualifiers)
        RuntimeEnvironment.setQualifiers(if (dark) "+night" else "+notnight")
        RuntimeEnvironment.setFontScale(fontScale)
        val name = buildString {
            append(screen).append('_').append(if (dark) "dark" else "light").append('_').append(fontScale.toString())
            device.suffix?.let { append('_').append(it) }
            append(".png")
        }
        captureRoboImage(File(dir, name).path) {
            SplitTripTheme(darkTheme = dark) {
                Surface(Modifier.fillMaxSize(), color = SplitTripTheme.colors.paper) { content() }
            }
        }
    }
}
