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
        override fun readQr() {}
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

    private val now = System.currentTimeMillis()
    private val hour = 3_600_000L

    private fun rows(): List<Screen.Row> = listOf(
        Screen.Row().apply { name = "Aadhaar card"; info = "ID card · 412 kB · today, 11:52 AM"; status = "done"; idCard = true; thumb = page(true); `when` = now - hour },
        Screen.Row().apply { name = "Scan 10-12-2026 11.40"; info = "3 pages · 1.2 MB · today, 11:40 AM"; status = "sending"; thumb = page(false); `when` = now - 2 * hour },
        Screen.Row().apply { name = "Land record Dhemaji"; info = "1 page · 380 kB · yesterday, 6:15 PM"; status = ""; thumb = page(false); `when` = now - 26 * hour },
        Screen.Row().apply { name = "PAN card"; info = "ID card · 298 kB · 5 Dec, 10:05 AM"; status = "failed:away"; idCard = true; thumb = page(true); `when` = now - 9 * 24 * hour },
        Screen.Row().apply { name = "Electricity bill"; info = "2 pages · 760 kB · 2 Dec, 10:05 AM"; status = ""; thumb = page(false); `when` = now - 12 * 24 * hour },
    )

    private fun shot(name: String, link: Int, list: List<Screen.Row>, query: String = "", filter: Int = Screen.SHOW_ALL) {
        val s = Screen(paparazzi.context, noop, 0)
        s.setLink(link)
        s.setRows(list)
        if (filter != Screen.SHOW_ALL) s.setFilter(filter)
        if (query.isNotEmpty()) s.setQuery(query)
        paparazzi.snapshot(s.view(), name)
    }

    private val qrNoop = object : QrResult.Actions {
        override fun open(info: Qr.Info?) {}
        override fun copy(info: Qr.Info?) {}
        override fun share(info: Qr.Info?) {}
        override fun close() {}
    }

    /** the result card as it looks over the home screen */
    private fun qrShot(name: String, raw: String, heading: String? = null) {
        val ctx = paparazzi.context
        val f = FrameLayout(ctx)
        val home = Screen(ctx, noop, 0)
        home.setRows(rows())
        f.addView(home.view())
        val dim = View(ctx); dim.setBackgroundColor(0x80000000.toInt())
        f.addView(dim, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        val card = QrResult.build(ctx, Qr.read(raw), heading, qrNoop)
        val pad = Ui.dp(ctx, 10f)
        card.setPadding(pad, 0, pad, pad)
        f.addView(card, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM))
        paparazzi.snapshot(f, name)
    }

    @Test fun light_linked() = shot("light_linked", Screen.LINK_ON, rows())
    @Test fun light_first_open() = shot("light_first_open", Screen.LINK_OFF, emptyList())
    @Test fun light_computer_closed() = shot("light_computer_closed", Screen.LINK_AWAY, rows().take(2))
    @Test fun light_search() = shot("light_search", Screen.LINK_OFF, rows(), query = "card")
    @Test fun light_search_none() = shot("light_search_none", Screen.LINK_OFF, rows(), query = "passport")
    @Test fun light_filter_docs() = shot("light_filter_docs", Screen.LINK_ON, rows(), filter = Screen.SHOW_DOCS)
    @Test fun qr_link() = qrShot("qr_link", "https://www.assamconverter.com/pdf/pdf_compress.php")
    @Test fun qr_short_link() = qrShot("qr_short_link", "http://bit.ly/3xFree-Gift")
    @Test fun qr_upi() = qrShot("qr_upi", "upi://pay?pa=ramstore@sbi&pn=Ram%20General%20Store&am=150&cu=INR")
    @Test fun qr_wifi() = qrShot("qr_wifi", "WIFI:T:WPA;S:Konch Home;P:dhemaji2026;;")
    @Test fun qr_not_link_code() = qrShot("qr_not_link_code", "Hello from Dhemaji!", "This isn't a computer link code. On the computer, open assamconverter.com/scan. Here is what this code says:")

    @Test fun dark_linked() {
        paparazzi.unsafeUpdateConfig(deviceConfig = DeviceConfig.PIXEL_6.copy(nightMode = NightMode.NIGHT))
        shot("dark_linked", Screen.LINK_ON, rows())
    }

    @Test fun dark_qr_link() {
        paparazzi.unsafeUpdateConfig(deviceConfig = DeviceConfig.PIXEL_6.copy(nightMode = NightMode.NIGHT))
        qrShot("dark_qr_link", "https://www.youtube.com/@assamconverter")
    }

    // ---------------- check your pages / edit a page
    private fun reviewPages(): MutableList<Review.Page> = (0 until 5).map { k ->
        Review.Page().apply { file = java.io.File("p$k.jpg"); thumb = page(k == 2); rot = if (k == 3) 90 else 0 }
    }.toMutableList()

    private val reviewNoop = object : Review.Actions {
        override fun back() {}
        override fun addPages() {}
        override fun edit(index: Int) {}
        override fun delete(index: Int) {}
        override fun save(name: String?) {}
    }

    @Test fun review_pages() {
        val r = Review(paparazzi.context, reviewPages(), "Land record Dhemaji", 0, reviewNoop)
        paparazzi.snapshot(r.view(), "review_pages")
    }

    @Test fun dark_review_pages() {
        paparazzi.unsafeUpdateConfig(deviceConfig = DeviceConfig.PIXEL_6.copy(nightMode = NightMode.NIGHT))
        val r = Review(paparazzi.context, reviewPages(), "Scan 11-12-2026 13.40", 0, reviewNoop)
        paparazzi.snapshot(r.view(), "dark_review_pages")
    }

    @Test fun edit_page() {
        val big = android.graphics.Bitmap.createScaledBitmap(page(false), 640, 905, true)
        val e = Editor(paparazzi.context, big, "Page 2 of 5", 0, object : Editor.Actions {
            override fun cancel() {}
            override fun done(r: Editor.Result) {}
            override fun retake() {}
            override fun delete() {}
        })
        e.cropView().crop.set(0.06f, 0.05f, 0.94f, 0.88f)
        paparazzi.snapshot(e.view(), "edit_page")
    }

    @Test fun edit_colour() {
        val big = android.graphics.Bitmap.createScaledBitmap(page(false), 640, 905, true).copy(Bitmap.Config.ARGB_8888, true)
        val shade = Paint().apply {
            shader = android.graphics.LinearGradient(0f, 0f, 640f, 905f, 0xFFE9DCC0.toInt(), 0xFF9A8A70.toInt(), android.graphics.Shader.TileMode.CLAMP)
            xfermode = android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.MULTIPLY)
        }
        Canvas(big).drawRect(0f, 0f, 640f, 905f, shade)
        val e = Editor(paparazzi.context, big, "Page 2 of 5", 0, object : Editor.Actions {
            override fun cancel() {}
            override fun done(r: Editor.Result) {}
            override fun retake() {}
            override fun delete() {}
        })
        e.tab(1)
        e.lookNow(Filters.CLEAN)
        paparazzi.snapshot(e.view(), "edit_colour")
    }

    @Test fun edit_remove() {
        val big = android.graphics.Bitmap.createScaledBitmap(page(false), 640, 905, true)
        val e = Editor(paparazzi.context, big, "Page 2 of 5", 0, object : Editor.Actions {
            override fun cancel() {}
            override fun done(r: Editor.Result) {}
            override fun retake() {}
            override fun delete() {}
        })
        e.tab(3)
        val s = CropView.Stroke(0.05f, 0xFFFFFFFF.toInt())
        for (i in 0..20) s.pts.add(floatArrayOf(0.2f + i * 0.02f, 0.5f + (i % 3) * 0.004f))
        e.cropView().strokes.add(s)
        paparazzi.snapshot(e.view(), "edit_remove")
    }
}
