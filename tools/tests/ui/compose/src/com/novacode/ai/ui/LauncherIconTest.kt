package com.novacode.ai.ui

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.AdaptiveIconDrawable
import androidx.test.core.app.ApplicationProvider
import com.novacode.ai.R
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
@GraphicsMode(GraphicsMode.Mode.LEGACY)
class LauncherIconTest {
    private fun renderIcon() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val icon = context.getDrawable(R.mipmap.novacode_launcher)
        assertTrue(icon is AdaptiveIconDrawable)
        assertNotNull((icon as AdaptiveIconDrawable).background)
        icon.setBounds(0, 0, 192, 192)
        val bitmap = Bitmap.createBitmap(192, 192, Bitmap.Config.ARGB_8888)
        try { icon.draw(Canvas(bitmap)) } finally { bitmap.recycle() }
    }

    @Test @Config(qualifiers = "mdpi")
    fun launcherIconLoadsAndDrawsAtMediumDensity() = renderIcon()

    @Test @Config(qualifiers = "xxxhdpi")
    fun launcherIconLoadsAndDrawsAtHighDensity() = renderIcon()
}
