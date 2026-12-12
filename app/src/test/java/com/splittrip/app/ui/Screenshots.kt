package com.splittrip.app.ui

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.github.takahirom.roborazzi.captureRoboImage
import com.splittrip.app.ui.theme.SplitTripTheme
import org.robolectric.RuntimeEnvironment
import java.io.File
import java.util.Locale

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
            capture(screen, dark, scale, device, content = content)
        }
    }

    /**
     * The translations (M6): [screen] in Korean and French, light theme, into `<screen>_<lang>_light_<scale>[_<device>].png`.
     * French is also rendered at font scale 1.5 because it is the longest of the three languages.
     */
    fun translated(screen: String, devices: List<Device> = listOf(Device.PHONE), content: @Composable () -> Unit) {
        for (device in devices) {
            capture("${screen}_ko", dark = false, fontScale = 1.0f, device = device, language = "ko", content = content)
            for (scale in listOf(1.0f, 1.5f)) {
                capture("${screen}_fr", dark = false, fontScale = scale, device = device, language = "fr", content = content)
            }
        }
    }

    fun capture(
        screen: String,
        dark: Boolean,
        fontScale: Float,
        device: Device = Device.PHONE,
        language: String? = null,
        content: @Composable () -> Unit,
    ) {
        RuntimeEnvironment.setQualifiers(device.qualifiers)
        RuntimeEnvironment.setQualifiers(if (dark) "+night" else "+notnight")
        language?.let { RuntimeEnvironment.setQualifiers("+$it") }
        RuntimeEnvironment.setFontScale(fontScale)
        val name = buildString {
            append(screen).append('_').append(if (dark) "dark" else "light").append('_').append(fontScale.toString())
            device.suffix?.let { append('_').append(it) }
            append(".png")
        }
        val previous = Locale.getDefault()
        language?.let { Locale.setDefault(Locale.forLanguageTag(it)) }
        try {
            captureRoboImage(File(dir, name).path) {
                SplitTripTheme(darkTheme = dark) {
                    Surface(Modifier.fillMaxSize(), color = SplitTripTheme.colors.paper) { content() }
                }
            }
        } finally {
            Locale.setDefault(previous)
        }
    }
}
