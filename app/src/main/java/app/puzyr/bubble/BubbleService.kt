package app.puzyr.bubble

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.DisplayMetrics
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.res.ResourcesCompat
import app.puzyr.MainActivity
import app.puzyr.R
import app.puzyr.capture.CaptureActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.abs
import kotlin.math.hypot

/**
 * Ekranda duran baloncuk (Axon tarzı: grafit daire, altın halka).
 * Dokun: ekranı yakalar. Basılı tut ya da sürükle: altta X çıkar, X'in üstüne bırakınca kapanır.
 */
class BubbleService : Service() {

    companion object {
        const val EXTRA_RESULT_CODE = "resultCode"
        const val EXTRA_RESULT_DATA = "resultData"
        const val ACTION_STOP = "app.puzyr.STOP"
        private const val CHANNEL = "bubble"
        private const val NOTIF_ID = 1

        private const val GRAPHITE = 0xFF111113.toInt()
        private const val TRAIT = 0xFF24242A.toInt()
        private const val ENCRE = 0xFFECECEF.toInt()
        private const val HALO = 0xFFD9C7A3.toInt()

        @Volatile var isRunning = false
            private set

        fun captureFile(context: Context) = File(context.cacheDir, "capture.png")
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val handler = Handler(Looper.getMainLooper())
    private lateinit var wm: WindowManager
    private var bubble: View? = null
    private var closeTarget: TextView? = null
    private lateinit var params: WindowManager.LayoutParams
    private var grabber: ScreenGrabber? = null
    private var busy = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) { stopSelf(); return START_NOT_STICKY }

        startForegroundNow()
        if (grabber == null) {
            val code = intent?.getIntExtra(EXTRA_RESULT_CODE, Activity.RESULT_CANCELED) ?: Activity.RESULT_CANCELED
            @Suppress("DEPRECATION")
            val data: Intent? = intent?.getParcelableExtra(EXTRA_RESULT_DATA)
            if (code != Activity.RESULT_OK || data == null) { stopSelf(); return START_NOT_STICKY }
            val mpm = getSystemService(MediaProjectionManager::class.java)
            val projection = mpm.getMediaProjection(code, data)
            val m = realMetrics()
            grabber = ScreenGrabber(projection, m.widthPixels, m.heightPixels, m.densityDpi).also {
                it.start { scope.launch { stopSelf() } }
            }
        }
        if (bubble == null) showBubble()
        isRunning = true
        return START_NOT_STICKY
    }

    private fun startForegroundNow() {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "Puzyr baloncuğu", NotificationManager.IMPORTANCE_LOW))
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val stop = PendingIntent.getService(
            this, 1, Intent(this, BubbleService::class.java).setAction(ACTION_STOP), PendingIntent.FLAG_IMMUTABLE,
        )
        val notif = Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_bubble)
            .setContentTitle("Puzyr açık")
            .setContentText("Çevirmek için baloncuğa dokun.")
            .setContentIntent(open)
            .addAction(Notification.Action.Builder(null, "Kapat", stop).build())
            .setOngoing(true)
            .build()
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(NOTIF_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
        } else {
            startForeground(NOTIF_ID, notif)
        }
    }

    @Suppress("DEPRECATION")
    private fun realMetrics(): DisplayMetrics {
        val m = DisplayMetrics()
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        wm.defaultDisplay.getRealMetrics(m)
        return m
    }

    private fun dp(v: Float) = (v * resources.displayMetrics.density).toInt()

    private fun circle(fill: Int, stroke: Int, strokeDp: Float) = GradientDrawable().apply {
        shape = GradientDrawable.OVAL
        setColor(fill)
        setStroke(dp(strokeDp).coerceAtLeast(1), stroke)
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun showBubble() {
        val size = dp(52f)
        val geist = runCatching { ResourcesCompat.getFont(this, R.font.geist) }.getOrNull()
        val view = FrameLayout(this).apply {
            background = circle(GRAPHITE, HALO, 1.5f)
            alpha = 0.82f
            addView(TextView(context).apply {
                text = "П"
                setTextColor(HALO)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 21f)
                typeface = geist
                gravity = Gravity.CENTER
                includeFontPadding = false
            }, FrameLayout.LayoutParams(size, size))
        }
        params = WindowManager.LayoutParams(
            size, size,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = resources.displayMetrics.widthPixels - size - dp(6f)
            y = resources.displayMetrics.heightPixels / 3
        }

        var downX = 0f; var downY = 0f; var startX = 0; var startY = 0
        var moved = false; var targetShown = false; var overTarget = false
        val showTargetLater = Runnable { targetShown = true; showCloseTarget() }

        view.setOnTouchListener { v, e ->
            when (e.action) {
                MotionEvent.ACTION_DOWN -> {
                    downX = e.rawX; downY = e.rawY; startX = params.x; startY = params.y
                    moved = false; targetShown = false; overTarget = false
                    v.alpha = 1f
                    handler.postDelayed(showTargetLater, 350)
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = e.rawX - downX; val dy = e.rawY - downY
                    if (!moved && (abs(dx) > dp(8f) || abs(dy) > dp(8f))) {
                        moved = true
                        if (!targetShown) { handler.removeCallbacks(showTargetLater); targetShown = true; showCloseTarget() }
                    }
                    if (moved) {
                        params.x = startX + dx.toInt(); params.y = startY + dy.toInt()
                        wm.updateViewLayout(v, params)
                        overTarget = isOverTarget(e.rawX, e.rawY)
                        highlightTarget(overTarget)
                    }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    handler.removeCallbacks(showTargetLater)
                    v.alpha = 0.82f
                    hideCloseTarget()
                    when {
                        overTarget -> { Toast.makeText(this, "Puzyr kapatıldı", Toast.LENGTH_SHORT).show(); stopSelf() }
                        moved -> snapToEdge(v, size)
                        targetShown -> Unit // basılı tutup bıraktı: hiçbir şey yapma
                        e.action == MotionEvent.ACTION_UP -> onBubbleTap()
                    }
                }
            }
            true
        }
        wm.addView(view, params)
        bubble = view
    }

    // ---- Alttaki X ----

    private fun showCloseTarget() {
        if (closeTarget != null) return
        val size = dp(60f)
        val t = TextView(this).apply {
            text = "✕"
            setTextColor(ENCRE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 22f)
            gravity = Gravity.CENTER
            background = circle(GRAPHITE, TRAIT, 1f)
            alpha = 0f
        }
        val lp = WindowManager.LayoutParams(
            size, size,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            y = dp(72f)
        }
        wm.addView(t, lp)
        t.animate().alpha(1f).setDuration(150).start()
        closeTarget = t
    }

    private fun isOverTarget(rawX: Float, rawY: Float): Boolean {
        val t = closeTarget ?: return false
        if (!t.isAttachedToWindow) return false
        val loc = IntArray(2); t.getLocationOnScreen(loc)
        val cx = loc[0] + t.width / 2f; val cy = loc[1] + t.height / 2f
        return hypot(rawX - cx, rawY - cy) < dp(64f)
    }

    private fun highlightTarget(on: Boolean) {
        val t = closeTarget ?: return
        t.background = if (on) circle(GRAPHITE, HALO, 1.5f) else circle(GRAPHITE, TRAIT, 1f)
        t.setTextColor(if (on) HALO else ENCRE)
        val s = if (on) 1.15f else 1f
        t.scaleX = s; t.scaleY = s
    }

    private fun hideCloseTarget() {
        closeTarget?.let { runCatching { wm.removeView(it) } }
        closeTarget = null
    }

    private fun snapToEdge(v: View, size: Int) {
        val screenW = resources.displayMetrics.widthPixels
        val margin = dp(6f)
        val target = if (params.x + size / 2 < screenW / 2) margin else screenW - size - margin
        ValueAnimator.ofInt(params.x, target).apply {
            duration = 180
            addUpdateListener {
                params.x = it.animatedValue as Int
                if (v.isAttachedToWindow) wm.updateViewLayout(v, params)
            }
            start()
        }
    }

    private fun onBubbleTap() {
        val g = grabber ?: return
        if (busy) return
        busy = true
        val b = bubble
        b?.visibility = View.INVISIBLE
        val before = g.frameNumber()
        scope.launch {
            val bmp: Bitmap? = withContext(Dispatchers.IO) {
                Thread.sleep(80)
                g.grab(before)
            }
            b?.visibility = View.VISIBLE
            if (bmp == null) {
                Toast.makeText(this@BubbleService, "Ekran yakalanamadı, tekrar dene", Toast.LENGTH_SHORT).show()
            } else {
                withContext(Dispatchers.IO) {
                    captureFile(this@BubbleService).outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
                    bmp.recycle()
                }
                startActivity(
                    Intent(this@BubbleService, CaptureActivity::class.java)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
                )
            }
            busy = false
        }
    }

    override fun onDestroy() {
        isRunning = false
        handler.removeCallbacksAndMessages(null)
        hideCloseTarget()
        bubble?.let { runCatching { wm.removeView(it) } }
        bubble = null
        grabber?.stop()
        grabber = null
        scope.cancel()
        super.onDestroy()
    }
}
