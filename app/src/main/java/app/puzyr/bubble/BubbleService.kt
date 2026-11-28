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
import android.os.IBinder
import android.util.DisplayMetrics
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.Toast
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

/**
 * Ekranda duran şeffaf baloncuk. Dokununca ekranı yakalar ve seçim ekranını açar.
 * Uzun basınca kapanır.
 */
class BubbleService : Service() {

    companion object {
        const val EXTRA_RESULT_CODE = "resultCode"
        const val EXTRA_RESULT_DATA = "resultData"
        const val ACTION_STOP = "app.puzyr.STOP"
        private const val CHANNEL = "bubble"
        private const val NOTIF_ID = 1

        @Volatile var isRunning = false
            private set

        fun captureFile(context: Context) = File(context.cacheDir, "capture.png")
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private lateinit var wm: WindowManager
    private var bubble: View? = null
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
        if (Build.VERSION.SDK_INT >= 26) {
            nm.createNotificationChannel(NotificationChannel(CHANNEL, "Puzyr baloncuğu", NotificationManager.IMPORTANCE_LOW))
        }
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val stop = PendingIntent.getService(
            this, 1, Intent(this, BubbleService::class.java).setAction(ACTION_STOP), PendingIntent.FLAG_IMMUTABLE,
        )
        val notif = Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_bubble)
            .setContentTitle("Puzyr açık")
            .setContentText("Çevirmek için baloncuğa dokun. Kapatmak için uzun bas.")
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

    @SuppressLint("ClickableViewAccessibility")
    private fun showBubble() {
        val size = (56 * resources.displayMetrics.density).toInt()
        val view = FrameLayout(this).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(0x993F6FD8.toInt())
                setStroke((2 * resources.displayMetrics.density).toInt(), 0xCCFFFFFF.toInt())
            }
            alpha = 0.85f
            addView(ImageView(context).apply {
                setImageResource(R.drawable.ic_bubble)
                val pad = size / 5
                setPadding(pad, pad, pad, pad)
            }, FrameLayout.LayoutParams(size, size))
        }
        params = WindowManager.LayoutParams(
            size, size,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = resources.displayMetrics.widthPixels - size
            y = resources.displayMetrics.heightPixels / 3
        }

        var downX = 0f; var downY = 0f; var startX = 0; var startY = 0
        var downTime = 0L; var moved = false
        view.setOnTouchListener { v, e ->
            when (e.action) {
                MotionEvent.ACTION_DOWN -> {
                    downX = e.rawX; downY = e.rawY; startX = params.x; startY = params.y
                    downTime = System.currentTimeMillis(); moved = false
                    v.alpha = 1f
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = e.rawX - downX; val dy = e.rawY - downY
                    if (abs(dx) > 12 || abs(dy) > 12) moved = true
                    if (moved) {
                        params.x = startX + dx.toInt(); params.y = startY + dy.toInt()
                        wm.updateViewLayout(v, params)
                    }
                }
                MotionEvent.ACTION_UP -> {
                    v.alpha = 0.85f
                    val held = System.currentTimeMillis() - downTime
                    when {
                        moved -> snapToEdge(v, size)
                        held > 700 -> { Toast.makeText(this, "Puzyr kapatıldı", Toast.LENGTH_SHORT).show(); stopSelf() }
                        else -> onBubbleTap()
                    }
                }
            }
            true
        }
        wm.addView(view, params)
        bubble = view
    }

    private fun snapToEdge(v: View, size: Int) {
        val screenW = resources.displayMetrics.widthPixels
        val target = if (params.x + size / 2 < screenW / 2) 0 else screenW - size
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
        bubble?.let { runCatching { wm.removeView(it) } }
        bubble = null
        grabber?.stop()
        grabber = null
        scope.cancel()
        super.onDestroy()
    }
}
