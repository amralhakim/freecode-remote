package dev.freecode.remote

import android.animation.ValueAnimator
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.os.SystemClock
import android.view.View
import android.view.WindowManager
import androidx.compose.ui.graphics.toArgb
import com.journeyapps.barcodescanner.CaptureActivity
import com.journeyapps.barcodescanner.DecoratedBarcodeView
import kotlin.math.sin

/** Keep ZXing decoding and its permission flow, with a frame aligned to its real scan region. */
class PairScanner : CaptureActivity() {
    override fun initializeContent(): DecoratedBarcodeView {
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        val scanner = DecoratedBarcodeView(this)
        setContentView(scanner)
        scanner.viewFinder.visibility = View.INVISIBLE
        scanner.statusView?.visibility = View.INVISIBLE
        val density = resources.displayMetrics.density
        val scrimColor = AppColors.Background.copy(alpha = 0.8f).toArgb()
        val accentColor = AppColors.Accent.toArgb()
        val textColor = AppColors.Text.toArgb()

        scanner.addView(
            object : View(this) {
                val paint =
                    Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        typeface = Typeface.DEFAULT_BOLD
                        textSize = 15 * density
                        textAlign = Paint.Align.CENTER
                    }
                val frame = RectF()
                val moving = ValueAnimator.areAnimatorsEnabled()

                override fun onDraw(canvas: Canvas) {
                    val area = scanner.barcodeView.framingRect
                    if (area == null) {
                        postInvalidateDelayed(100)
                        return
                    }
                    frame.set(area)
                    canvas.save()
                    canvas.clipOutRect(frame)
                    canvas.drawColor(scrimColor)
                    canvas.restore()
                    paint.color = accentColor
                    paint.strokeWidth = 3 * density
                    for (x in listOf(frame.left, frame.right)) {
                        for (y in listOf(frame.top, frame.bottom)) {
                            canvas.drawLine(
                                x,
                                y,
                                x + (if (x == frame.left) 24 else -24) * density,
                                y,
                                paint,
                            )
                            canvas.drawLine(
                                x,
                                y,
                                x,
                                y + (if (y == frame.top) 24 else -24) * density,
                                paint,
                            )
                        }
                    }
                    val t = if (moving) sin(SystemClock.uptimeMillis() / 680.0).toFloat() else 0f
                    val y = frame.centerY() + t * frame.height() * 0.43f
                    paint.strokeWidth = 2 * density
                    canvas.drawLine(frame.left, y, frame.right, y, paint)
                    paint.color = textColor
                    canvas.drawText(
                        "Scan bridge QR code",
                        frame.centerX(),
                        frame.top - 20 * density,
                        paint,
                    )
                    if (moving) postInvalidateOnAnimation()
                }
            }
        )
        return scanner
    }
}
