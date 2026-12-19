package com.razmera.locator

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.IBinder
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import com.razmera.locator.data.Arabic
import com.razmera.locator.data.PersonName
import com.razmera.locator.data.Repo
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * A small bubble that floats over any app. Tap it and a compact search panel opens over the
 * current app; tapping a result copies «الاسم — راك N» and closes. Nothing is polled: a search
 * runs only while he is typing.
 */
class OverlayService : Service() {
    private lateinit var window: WindowManager
    private var bubble: View? = null
    private var panel: View? = null
    private lateinit var params: WindowManager.LayoutParams
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val repo by lazy { Repo(applicationContext) }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startForeground(NOTIFICATION_ID, notification())
        if (bubble == null) showBubble()
        return START_STICKY
    }

    private fun notification(): Notification {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= 26) {
            val channel = NotificationChannel(CHANNEL, "الفقاعة", NotificationManager.IMPORTANCE_LOW)
            manager.createNotificationChannel(channel)
        }
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val stop = PendingIntent.getService(
            this, 1, Intent(this, OverlayService::class.java).setAction("stop"),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val builder = if (Build.VERSION.SDK_INT >= 26) Notification.Builder(this, CHANNEL)
        else @Suppress("DEPRECATION") Notification.Builder(this)
        return builder
            .setContentTitle("الفقاعة شغالة")
            .setContentText("دوس على الدايرة في أي مكان للبحث")
            .setSmallIcon(R.drawable.ic_search)
            .setContentIntent(open)
            .addAction(Notification.Action.Builder(null, "اقفلها", stop).build())
            .setOngoing(true)
            .build()
    }

    private fun showBubble() {
        window = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        val size = (56 * resources.displayMetrics.density).toInt()
        val view = TextView(this).apply {
            text = "؟"
            setTextColor(Color.WHITE)
            textSize = 22f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor("#111114"))
                setStroke((1 * resources.displayMetrics.density).toInt(), Color.parseColor("#3A3A40"))
            }
        }
        params = WindowManager.LayoutParams(
            size, size,
            if (Build.VERSION.SDK_INT >= 26) WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            else @Suppress("DEPRECATION") WindowManager.LayoutParams.TYPE_PHONE,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = resources.displayMetrics.widthPixels - size - (16 * resources.displayMetrics.density).toInt()
            y = resources.displayMetrics.heightPixels / 3
        }
        var startX = 0
        var startY = 0
        var touchX = 0f
        var touchY = 0f
        view.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    startX = params.x
                    startY = params.y
                    touchX = event.rawX
                    touchY = event.rawY
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    params.x = startX + (event.rawX - touchX).toInt()
                    params.y = startY + (event.rawY - touchY).toInt()
                    window.updateViewLayout(view, params)
                    true
                }
                MotionEvent.ACTION_UP -> {
                    val moved = abs(event.rawX - touchX) > 12 || abs(event.rawY - touchY) > 12
                    // Snap to the nearest edge.
                    val width = resources.displayMetrics.widthPixels
                    params.x = if (params.x + size / 2 < width / 2) 0 else width - size
                    window.updateViewLayout(view, params)
                    if (!moved) openPanel()
                    true
                }
                else -> false
            }
        }
        bubble = view
        window.addView(view, params)
    }

    private fun openPanel() {
        if (panel != null) {
            closePanel()
            return
        }
        val density = resources.displayMetrics.density
        fun dp(value: Int) = (value * density).toInt()
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(12), dp(14), dp(12))
            background = GradientDrawable().apply {
                cornerRadius = dp(20).toFloat()
                setColor(Color.WHITE)
                setStroke(dp(1), Color.parseColor("#E6E6EB"))
            }
        }
        val field = EditText(this).apply {
            hint = "اسم الزبونة"
            setSingleLine()
            textSize = 16f
            setTextColor(Color.parseColor("#111114"))
            setHintTextColor(Color.parseColor("#8A8A8E"))
            setBackgroundColor(Color.TRANSPARENT)
        }
        val results = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        container.addView(field)
        container.addView(results)

        val layoutParams = WindowManager.LayoutParams(
            (resources.displayMetrics.widthPixels * 0.9).toInt(),
            WindowManager.LayoutParams.WRAP_CONTENT,
            if (Build.VERSION.SDK_INT >= 26) WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            else @Suppress("DEPRECATION") WindowManager.LayoutParams.TYPE_PHONE,
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.CENTER
        }

        var job: kotlinx.coroutines.Job? = null
        field.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: Editable?) {
                val text = s?.toString().orEmpty()
                job?.cancel()
                results.removeAllViews()
                if (text.trim().length < 2) return
                job = scope.launch {
                    val all = repo.allNames()
                    val needle = Arabic.fold(text.trim())
                    val hits = all.filter { Arabic.matchesAll(it, needle) }.take(6)
                    if (hits.isEmpty()) {
                        results.addView(row("مفيش نتيجة", null))
                    } else {
                        hits.forEach { person -> results.addView(row(label(person), person)) }
                    }
                }
            }
        })

        panel = container
        window.addView(container, layoutParams)
        field.requestFocus()
    }

    private fun label(person: PersonName): String =
        if (person.container > 0) "${person.name} — راك ${person.container}"
        else "${person.name} — شحن ومرتجعات"

    private fun row(text: String, person: PersonName?): View {
        val density = resources.displayMetrics.density
        return TextView(this).apply {
            this.text = text
            textSize = 15f
            setTextColor(if (person != null) Color.parseColor("#111114") else Color.parseColor("#8A8A8E"))
            setPadding(0, (10 * density).toInt(), 0, (10 * density).toInt())
            setOnClickListener {
                if (person != null) {
                    val manager = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    manager.setPrimaryClip(ClipData.newPlainText("زبونة", label(person)))
                    Toast.makeText(this@OverlayService, "اتنسخ", Toast.LENGTH_SHORT).show()
                }
                closePanel()
            }
        }
    }

    private fun closePanel() {
        panel?.let { view -> runCatching { window.removeView(view) } }
        panel = null
    }

    override fun onDestroy() {
        closePanel()
        bubble?.let { view -> runCatching { window.removeView(view) } }
        bubble = null
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL = "bubble"
        private const val NOTIFICATION_ID = 41

        fun start(context: Context) {
            val intent = Intent(context, OverlayService::class.java)
            if (Build.VERSION.SDK_INT >= 26) context.startForegroundService(intent)
            else context.startService(intent)
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, OverlayService::class.java))
        }
    }
}
