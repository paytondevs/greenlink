package dev.payton.betterblue

import android.graphics.RectF
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.payton.betterblue.widget.WidgetShapeGeometry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(application = TestBetterBlueApplication::class)
class WidgetShapesAndRenderersTest {

    @Test
    fun materialShapes_cloverAndCookie_produceNormalizedBoundedPaths() {
        val clover = WidgetShapeGeometry.clover4LeafPolygon()
        val cloverPath = WidgetShapeGeometry.polygonToNormalizedPath(clover, 200f, 200f, insetPx = 4f)
        val cloverBounds = RectF()
        @Suppress("DEPRECATION")
        cloverPath.computeBounds(cloverBounds, true)
        assertTrue("Clover width should fill bounds: $cloverBounds", cloverBounds.width() > 150f)
        assertTrue("Clover height should fill bounds: $cloverBounds", cloverBounds.height() > 150f)
        assertTrue("Clover should respect inset: $cloverBounds", cloverBounds.left >= 3f && cloverBounds.top >= 3f)

        val cookie = WidgetShapeGeometry.cookie12SidedPolygon()
        val cookiePath = WidgetShapeGeometry.polygonToNormalizedPath(cookie, 200f, 200f, insetPx = 4f)
        val cookieBounds = RectF()
        @Suppress("DEPRECATION")
        cookiePath.computeBounds(cookieBounds, true)
        assertTrue("Cookie width should fill bounds: $cookieBounds", cookieBounds.width() > 150f)
        assertTrue("Cookie height should fill bounds: $cookieBounds", cookieBounds.height() > 150f)
    }

    @Test
    fun rangeRenderers_cookieRingAndExpressiveProgressBar_renderBitmapsForAllStates() {
        val context = ApplicationProvider.getApplicationContext<TestBetterBlueApplication>()

        val ringCharging = WidgetShapeGeometry.renderCookieRingGaugeBitmap(
            context = context,
            percent = 74.0,
            isCharging = true,
            isLowBattery = false,
            targetSocPercent = 80.0,
            sizePx = 200,
        )
        assertEquals(200, ringCharging.width)
        assertEquals(200, ringCharging.height)

        val ringLow = WidgetShapeGeometry.renderCookieRingGaugeBitmap(
            context = context,
            percent = 12.0,
            isCharging = false,
            isLowBattery = true,
            targetSocPercent = null,
            sizePx = 160,
        )
        assertEquals(160, ringLow.width)

        val wavyBar = WidgetShapeGeometry.renderExpressiveProgressBarBitmap(
            context = context,
            percent = 65.0,
            isCharging = true,
            isLowBattery = false,
            targetSocPercent = 80.0,
            widthPx = 420,
            heightPx = 36,
        )
        assertEquals(420, wavyBar.width)
        assertEquals(36, wavyBar.height)

        val idleBar = WidgetShapeGeometry.renderExpressiveProgressBarBitmap(
            context = context,
            percent = 82.0,
            isCharging = false,
            isLowBattery = false,
            targetSocPercent = 80.0,
            widthPx = 420,
            heightPx = 36,
        )
        assertEquals(420, idleBar.width)
        assertEquals(36, idleBar.height)
    }
}
