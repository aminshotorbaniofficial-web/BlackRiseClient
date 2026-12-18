package ir.blackrise.client

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.util.AttributeSet
import android.view.View
import android.widget.ImageButton
import com.journeyapps.barcodescanner.CaptureActivity
import com.journeyapps.barcodescanner.DecoratedBarcodeView

/** Portrait full-screen QR scanner with torch + close buttons and corner frame. */
class PortraitCaptureActivity : CaptureActivity() {
    override fun initializeContent(): DecoratedBarcodeView {
        setContentView(R.layout.activity_scan)
        val v = findViewById<DecoratedBarcodeView>(R.id.zxing_barcode_scanner)
        v.setStatusText("")
        var on = false
        val torch = findViewById<ImageButton>(R.id.scan_torch)
        if (!packageManager.hasSystemFeature(android.content.pm.PackageManager.FEATURE_CAMERA_FLASH)) {
            torch.visibility = View.GONE
        }
        torch.setOnClickListener {
            on = !on
            if (on) v.setTorchOn() else v.setTorchOff()
            torch.alpha = if (on) 1f else 0.7f
        }
        findViewById<ImageButton>(R.id.scan_close).setOnClickListener { finish() }
        return v
    }
}

/** Four rounded corner brackets in the centre (the scan area). */
class ScanFrameView @JvmOverloads constructor(c: Context, a: AttributeSet? = null) : View(c, a) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#C6F24E")
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeWidth = resources.displayMetrics.density * 4f
    }

    override fun onDraw(canvas: Canvas) {
        val d = resources.displayMetrics.density
        val s = 260f * d
        val l = (width - s) / 2f
        val t = (height - s) / 2f
        val r = l + s
        val b = t + s
        val len = 34f * d
        val rad = 18f * d
        val h = p.strokeWidth / 2f
        fun corner(x: Float, y: Float, dx: Float, dy: Float) {
            // arc + two arms
            val path = android.graphics.Path()
            path.moveTo(x + dx * len, y)
            path.lineTo(x + dx * rad, y)
            path.quadTo(x, y, x, y + dy * rad)
            path.lineTo(x, y + dy * len)
            canvas.drawPath(path, p)
        }
        corner(l - h, t - h, 1f, 1f)
        corner(r + h, t - h, -1f, 1f)
        corner(l - h, b + h, 1f, -1f)
        corner(r + h, b + h, -1f, -1f)
    }
}
