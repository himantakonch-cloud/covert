package com.assamconverter.scanner

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.view.View
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import com.android.resources.NightMode
import org.junit.Rule
import org.junit.Test

/** Draws the home screen with sample scans so the design can be checked without a phone. */
class ScreenshotTest {
    @get:Rule
    val paparazzi = Paparazzi(deviceConfig = DeviceConfig.PIXEL_6, theme = "AppTheme")

    private val noop = object : Screen.Actions {
        override fun scanDocument() {}
        override fun scanIdCard() {}
        override fun settings() {}
        override fun link() {}
        override fun unlink() {}
        override fun open(index: Int) {}
        override fun more(anchor: View?, index: Int) {}
    }

    private fun page(card: Boolean): Bitmap {
        val b = Bitmap.createBitmap(160, 226, Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        c.drawColor(Color.WHITE)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        if (card) {
            p.color = 0xFF9DB5E8.toInt(); c.drawRoundRect(38f, 22f, 122f, 74f, 6f, 6f, p)
            p.color = 0xFFC9D3E8.toInt(); c.drawRoundRect(38f, 86f, 122f, 138f, 6f, 6f, p)
        } else {
            p.color = 0xFF333333.toInt(); c.drawRect(20f, 22f, 110f, 30f, p)
            p.color = 0xFF888888.toInt()
            for (i in 0 until 10) c.drawRect(20f, 44f + i * 15f, if (i % 4 == 3) 96f else 140f, 49f + i * 15f, p)
        }
        return b
    }

    private fun rows(): List<Screen.Row> = listOf(
        Screen.Row().apply { name = "ID card 04-12-2026 23.52"; info = "ID card · 412 kB · 4 Dec, 11:52 PM"; status = "done"; idCard = true; thumb = page(true) },
        Screen.Row().apply { name = "Scan 04-12-2026 23.40"; info = "3 pages · 1.2 MB · 4 Dec, 11:40 PM"; status = "sending"; thumb = page(false) },
        Screen.Row().apply { name = "Land record Dhemaji"; info = "1 page · 380 kB · 3 Dec, 6:15 PM"; status = ""; thumb = page(false) },
        Screen.Row().apply { name = "Scan 02-12-2026 10.05"; info = "2 pages · 760 kB · 2 Dec, 10:05 AM"; status = "failed:away"; thumb = page(false) },
    )

    private fun shot(name: String, link: Int, list: List<Screen.Row>) {
        val s = Screen(paparazzi.context, noop, 0)
        s.setLink(link)
        s.setRows(list)
        paparazzi.snapshot(s.view(), name)
    }

    @Test fun light_linked() = shot("light_linked", Screen.LINK_ON, rows())
    @Test fun light_first_open() = shot("light_first_open", Screen.LINK_OFF, emptyList())
    @Test fun light_computer_closed() = shot("light_computer_closed", Screen.LINK_AWAY, rows().take(2))

    @Test fun dark_linked() {
        paparazzi.unsafeUpdateConfig(deviceConfig = DeviceConfig.PIXEL_6.copy(nightMode = NightMode.NIGHT))
        shot("dark_linked", Screen.LINK_ON, rows())
    }
}
