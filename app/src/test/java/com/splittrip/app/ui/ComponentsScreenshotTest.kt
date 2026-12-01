package com.splittrip.app.ui

import com.splittrip.app.ui.gallery.GalleryControls
import com.splittrip.app.ui.gallery.GalleryData
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ComponentsScreenshotTest {
    @Test
    fun controls() = Screenshots.matrix("components_controls") { GalleryControls() }

    @Test
    fun data() = Screenshots.matrix("components_data") { GalleryData() }
}
