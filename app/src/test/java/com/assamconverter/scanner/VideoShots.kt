package com.assamconverter.scanner

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import org.junit.Rule
import org.junit.Test

/**
 * Full-size screens for the promo video. Snapshots are shrunk to fit 1000 px, so each 1080 × 2400 screen
 * is drawn as three 1000 px tall strips (top, middle, bottom) that are joined again afterwards.
 */
class VideoShots {
    @get:Rule
    val paparazzi = Paparazzi(deviceConfig = DeviceConfig.PIXEL_6.copy(screenHeight = 1000), theme = "AppTheme")

    private val noop = object : Screen.Actions {
        override fun scanDocument() {}
        override fun scanIdCard() {}
        override fun readQr() {}
        override fun settings() {}
        override fun link() {}
        override fun unlink() {}
        override fun open(index: Int) {}
        override fun more(anchor: View?, index: Int) {}
    }
    private val qrNoop = object : QrResult.Actions {
        override fun open(info: Qr.Info?) {}
        override fun copy(info: Qr.Info?) {}
        override fun share(info: Qr.Info?) {}
        override fun close() {}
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

    private val now = System.currentTimeMillis()
    private val hour = 3_600_000L
    private fun rows(): List<Screen.Row> = listOf(
        Screen.Row().apply { name = "Aadhaar card"; info = "ID card · 412 kB · today, 11:52 AM"; status = "done"; idCard = true; thumb = page(true); `when` = now - hour },
        Screen.Row().apply { name = "Scan 10-12-2026 11.40"; info = "3 pages · 1.2 MB · today, 11:40 AM"; status = "sending"; thumb = page(false); `when` = now - 2 * hour },
        Screen.Row().apply { name = "Land record Dhemaji"; info = "1 page · 380 kB · yesterday, 6:15 PM"; status = ""; thumb = page(false); `when` = now - 26 * hour },
        Screen.Row().apply { name = "PAN card"; info = "ID card · 298 kB · 5 Dec, 10:05 AM"; status = ""; idCard = true; thumb = page(true); `when` = now - 9 * 24 * hour },
        Screen.Row().apply { name = "Electricity bill"; info = "2 pages · 760 kB · 2 Dec, 10:05 AM"; status = ""; thumb = page(false); `when` = now - 12 * 24 * hour },
    )

    private fun home(link: Int, list: List<Screen.Row>, query: String = ""): View {
        val s = Screen(paparazzi.context, noop, 0)
        s.setLink(link); s.setRows(list)
        if (query.isNotEmpty()) s.setQuery(query)
        return s.view()
    }

    private fun withQr(raw: String): View {
        val ctx = paparazzi.context
        val f = FrameLayout(ctx)
        f.addView(home(Screen.LINK_OFF, rows()))
        val dim = View(ctx); dim.setBackgroundColor(0x80000000.toInt())
        f.addView(dim, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        val card = QrResult.build(ctx, Qr.read(raw), null, qrNoop)
        val pad = Ui.dp(ctx, 10f)
        card.setPadding(pad, 0, pad, pad)
        f.addView(card, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM))
        return f
    }

    /** the whole 1080 × 2400 screen, moved up so strip [k] shows */
    private fun strips(name: String, make: () -> View) {
        for (k in 0 until 3) {
            val holder = FrameLayout(paparazzi.context)
            val v = make()
            holder.addView(v, FrameLayout.LayoutParams(1080, 2400))
            v.translationY = -1000f * k
            paparazzi.snapshot(holder, "${name}_$k")
        }
    }

    @Test fun home_empty() = strips("home_empty") { home(Screen.LINK_OFF, emptyList()) }
    @Test fun home_list() = strips("home_list") { home(Screen.LINK_ON, rows()) }
    @Test fun search() = strips("search") { home(Screen.LINK_ON, rows(), "land") }
    @Test fun qr_link() = strips("qr_link") { withQr("https://www.assamconverter.com/pdf/pdf_compress.php") }
    @Test fun qr_short() = strips("qr_short") { withQr("http://bit.ly/3xFree-Gift") }
    @Test fun qr_upi() = strips("qr_upi") { withQr("upi://pay?pa=ramstore@sbi&pn=Ram%20General%20Store&am=150&cu=INR") }
}
