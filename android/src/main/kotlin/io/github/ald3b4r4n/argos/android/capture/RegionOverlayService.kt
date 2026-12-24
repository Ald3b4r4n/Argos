package io.github.ald3b4r4n.argos.android.capture

import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RectF
import android.os.IBinder
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import io.github.ald3b4r4n.argos.android.MainActivity
import io.github.ald3b4r4n.argos.core.NormalizedCropRect
import kotlin.math.hypot

/**
 * Seletor flutuante sobre outros apps (SYSTEM_ALERT_WINDOW) para escolher uma área específica
 * diretamente sobre qualquer aplicativo aberto no celular antes de gravar.
 */
class RegionOverlayService : Service() {

    private var rootView: View? = null
    private lateinit var wm: WindowManager

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!Settings.canDrawOverlays(this)) {
            stopSelf()
            return START_NOT_STICKY
        }
        wm = getSystemService(WindowManager::class.java)
        showOverlay()
        return START_NOT_STICKY
    }

    private fun showOverlay() {
        removeOverlay()
        val cropView = InteractiveCropOverlayView(this, RecordingController.cropRect.value)
        val container = FrameLayout(this).apply {
            addView(cropView, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        }

        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setBackgroundColor(Color.argb(225, 14, 20, 38))
            setPadding(24, 18, 24, 18)
        }

        val cancelBtn = Button(this).apply {
            text = "Cancelar"
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.argb(255, 45, 58, 92))
            setOnClickListener {
                removeOverlay()
                reopenArgos()
                stopSelf()
            }
        }

        val confirmBtn = Button(this).apply {
            text = "Confirmar área"
            setTextColor(Color.argb(255, 4, 20, 33))
            setBackgroundColor(Color.argb(255, 0, 212, 255))
            setOnClickListener {
                RecordingController.updateCrop(cropView.currentNormalized())
                RecordingController.postNotice("Área de captura selecionada!")
                removeOverlay()
                reopenArgos()
                stopSelf()
            }
        }

        val lp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            setMargins(12, 0, 12, 0)
        }
        bar.addView(cancelBtn, lp)
        bar.addView(confirmBtn, lp)

        container.addView(
            bar,
            FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM),
        )

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT,
        )
        rootView = container
        wm.addView(container, params)
    }

    private fun reopenArgos() {
        runCatching {
            startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP))
        }
    }

    private fun removeOverlay() {
        rootView?.let { runCatching { wm.removeView(it) } }
        rootView = null
    }

    override fun onDestroy() {
        removeOverlay()
        super.onDestroy()
    }

    private class InteractiveCropOverlayView(context: Context, initial: NormalizedCropRect) : View(context) {
        private var nLeft = if (initial.isFullScreen) 0.1f else initial.left
        private var nTop = if (initial.isFullScreen) 0.18f else initial.top
        private var nRight = if (initial.isFullScreen) 0.9f else initial.right
        private var nBottom = if (initial.isFullScreen) 0.72f else initial.bottom

        private val dimPaint = Paint().apply { color = Color.argb(135, 6, 10, 22) }
        private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(0, 212, 255)
            style = Paint.Style.STROKE
            strokeWidth = 6f
        }
        private val handlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(0, 212, 255)
            style = Paint.Style.FILL
        }
        private val labelBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(225, 10, 14, 28)
        }
        private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 36f
            isFakeBoldText = true
        }

        private var activeHandle = -1 // 0=TL, 1=TR, 2=BL, 3=BR, 4=MOVE
        private var lastX = 0f
        private var lastY = 0f

        fun currentNormalized(): NormalizedCropRect = NormalizedCropRect(nLeft, nTop, nRight, nBottom).sanitized()

        override fun onDraw(canvas: Canvas) {
            val w = width.toFloat().coerceAtLeast(1f)
            val h = height.toFloat().coerceAtLeast(1f)
            val r = RectF(nLeft * w, nTop * h, nRight * w, nBottom * h)

            // Escurece área fora do recorte
            canvas.drawRect(0f, 0f, w, r.top, dimPaint)
            canvas.drawRect(0f, r.bottom, w, h, dimPaint)
            canvas.drawRect(0f, r.top, r.left, r.bottom, dimPaint)
            canvas.drawRect(r.right, r.top, w, r.bottom, dimPaint)

            canvas.drawRect(r, borderPaint)
            val hr = 22f
            canvas.drawCircle(r.left, r.top, hr, handlePaint)
            canvas.drawCircle(r.right, r.top, hr, handlePaint)
            canvas.drawCircle(r.left, r.bottom, hr, handlePaint)
            canvas.drawCircle(r.right, r.bottom, hr, handlePaint)

            val region = currentNormalized().toPixelRegion(width, height)
            val label = "Área: ${region.width} × ${region.height} px"
            val tw = textPaint.measureText(label)
            val lx = ((r.left + r.right) / 2f - tw / 2f).coerceIn(24f, w - tw - 24f)
            val ly = (r.top - 24f).coerceAtLeast(96f)
            canvas.drawRoundRect(lx - 18f, ly - 40f, lx + tw + 18f, ly + 14f, 18f, 18f, labelBgPaint)
            canvas.drawText(label, lx, ly, textPaint)
        }

        override fun onTouchEvent(event: MotionEvent): Boolean {
            val w = width.toFloat().coerceAtLeast(1f)
            val h = height.toFloat().coerceAtLeast(1f)
            val x = event.x
            val y = event.y
            val l = nLeft * w; val t = nTop * h; val r = nRight * w; val b = nBottom * h

            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    val tol = 72f
                    activeHandle = when {
                        hypot(x - l, y - t) < tol -> 0
                        hypot(x - r, y - t) < tol -> 1
                        hypot(x - l, y - b) < tol -> 2
                        hypot(x - r, y - b) < tol -> 3
                        x in l..r && y in t..b -> 4
                        else -> -1
                    }
                    lastX = x; lastY = y
                    return activeHandle >= 0
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (x - lastX) / w
                    val dy = (y - lastY) / h
                    lastX = x; lastY = y
                    when (activeHandle) {
                        0 -> { nLeft = (nLeft + dx).coerceIn(0f, nRight - 0.12f); nTop = (nTop + dy).coerceIn(0f, nBottom - 0.12f) }
                        1 -> { nRight = (nRight + dx).coerceIn(nLeft + 0.12f, 1f); nTop = (nTop + dy).coerceIn(0f, nBottom - 0.12f) }
                        2 -> { nLeft = (nLeft + dx).coerceIn(0f, nRight - 0.12f); nBottom = (nBottom + dy).coerceIn(nTop + 0.12f, 1f) }
                        3 -> { nRight = (nRight + dx).coerceIn(nLeft + 0.12f, 1f); nBottom = (nBottom + dy).coerceIn(nTop + 0.12f, 1f) }
                        4 -> {
                            val rw = nRight - nLeft
                            val rh = nBottom - nTop
                            nLeft = (nLeft + dx).coerceIn(0f, 1f - rw)
                            nTop = (nTop + dy).coerceIn(0f, 1f - rh)
                            nRight = nLeft + rw
                            nBottom = nTop + rh
                        }
                    }
                    invalidate()
                    return true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    activeHandle = -1
                    return true
                }
            }
            return super.onTouchEvent(event)
        }
    }

    companion object {
        fun launch(context: Context) {
            context.startService(Intent(context, RegionOverlayService::class.java))
        }
    }
}
