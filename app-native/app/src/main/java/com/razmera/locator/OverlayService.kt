package com.razmera.locator

import android.app.Activity
import android.app.Application
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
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
import com.razmera.locator.data.PersonLabel
import com.razmera.locator.data.PersonName
import com.razmera.locator.data.Repo
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * A draggable bubble that floats over other apps. Tap it for a small search panel that sits next
 * to the bubble; tap a result to copy «الاسم — راك N» or open the customer sheet. It hides itself
 * while the app is on screen, remembers where he left it, and never polls in the background.
 */
class OverlayService : Service() {
    private lateinit var window: WindowManager
    private var bubble: View? = null
    private var panel: View? = null
    private var panelRoot: LinearLayout? = null
    private var undoBar: View? = null
    private var params: WindowManager.LayoutParams? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val repo by lazy { Repo(applicationContext) }
    private val handler = Handler(Looper.getMainLooper())
    private var dimmed = false
    private var insideApp = false
    private lateinit var prefs: SharedPreferences
    private val dimmer = Runnable {
        if (panel == null) {
            bubble?.animate()?.alpha(0.35f)?.setDuration(220)?.start()
            dimmed = true
        }
    }

    /** Speech results come back here so the mic works without leaving the overlay. */
    private val speechReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val words = intent?.getStringExtra("text")
            if (!words.isNullOrBlank()) {
                openPanel(words)
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        // A second instance can only ever be a mistake; the first one owns the bubble.
        if (live != null && live !== this) {
            stopSelf()
            return
        }
        live = this
        prefs = getSharedPreferences("bubble", Context.MODE_PRIVATE)
        window = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(speechReceiver, IntentFilter(SpeechProxyActivity.RESULT_ACTION), RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("UnspecifiedRegisterReceiverFlag")
            registerReceiver(speechReceiver, IntentFilter(SpeechProxyActivity.RESULT_ACTION))
        }
        (application as? Application)?.registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
            override fun onActivityResumed(activity: Activity) {
                insideApp = true
                closePanel()
                setBubbleVisible(false)
            }
            override fun onActivityPaused(activity: Activity) {
                insideApp = false
                setBubbleVisible(true)
            }
            override fun onActivityCreated(activity: Activity, bundle: Bundle?) {}
            override fun onActivityStarted(activity: Activity) {}
            override fun onActivityStopped(activity: Activity) {}
            override fun onActivitySaveInstanceState(activity: Activity, bundle: Bundle) {}
            override fun onActivityDestroyed(activity: Activity) {}
        })
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (live !== this) {
            stopSelf()
            return START_NOT_STICKY
        }
        startForeground(NOTIFICATION_ID, notification())
        when (intent?.action) {
            "stop" -> {
                stopSelf()
                return START_NOT_STICKY
            }
            "show" -> setBubbleVisible(true)
            // Idempotent: an already attached bubble is left exactly where it is.
            else -> if (bubble?.isAttachedToWindow != true) showBubble()
        }
        return START_STICKY
    }

    private fun notification(): Notification {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= 26) {
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL, "الفقاعة", NotificationManager.IMPORTANCE_LOW)
            )
        }
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val show = PendingIntent.getService(
            this, 2, Intent(this, OverlayService::class.java).setAction("show"),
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
            .addAction(Notification.Action.Builder(null, "رجّع الفقاعة", show).build())
            .addAction(Notification.Action.Builder(null, "اقفلها", stop).build())
            .setOngoing(true)
            .build()
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private fun showBubble() {
        if (bubble?.isAttachedToWindow == true) return
        val size = dp(56)
        val view = TextView(this).apply {
            text = "؟"
            setTextColor(Color.WHITE)
            textSize = 22f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor("#111114"))
                setStroke(dp(1), Color.parseColor("#3A3A40"))
            }
        }
        val width = resources.displayMetrics.widthPixels
        val height = resources.displayMetrics.heightPixels
        val statusBar = resources.getIdentifier("status_bar_height", "dimen", "android")
            .takeIf { it > 0 }?.let { resources.getDimensionPixelSize(it) } ?: dp(24)
        val savedX = prefs.getInt("x", width - size - dp(8))
        val savedY = prefs.getInt("y", statusBar + dp(12))
        val layout = WindowManager.LayoutParams(
            size, size,
            if (Build.VERSION.SDK_INT >= 26) WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            else @Suppress("DEPRECATION") WindowManager.LayoutParams.TYPE_PHONE,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = savedX.coerceIn(0, maxOf(0, width - size))
            y = savedY.coerceIn(0, maxOf(0, height - size))
        }
        params = layout
        var startX = 0
        var startY = 0
        var touchX = 0f
        var touchY = 0f
        var movedFar = false
        val dismiss = TextView(this).apply {
            text = "✕"
            setTextColor(Color.WHITE)
            textSize = 22f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor("#C0392B"))
            }
            visibility = View.GONE
        }
        var dismissAdded = false
        val dismissParams = WindowManager.LayoutParams(
            dp(56), dp(56),
            if (Build.VERSION.SDK_INT >= 26) WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            else @Suppress("DEPRECATION") WindowManager.LayoutParams.TYPE_PHONE,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            y = dp(120)
        }
        view.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    startX = layout.x
                    startY = layout.y
                    touchX = event.rawX
                    touchY = event.rawY
                    movedFar = false
                    if (dimmed) {
                        view.animate().alpha(1f).setDuration(120).start()
                        dimmed = false
                    }
                    handler.removeCallbacks(dimmer)
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (event.rawX - touchX).toInt()
                    val dy = (event.rawY - touchY).toInt()
                    if (kotlin.math.abs(dx) > 12 || kotlin.math.abs(dy) > 12) movedFar = true
                    layout.x = (startX + dx).coerceIn(0, maxOf(0, width - size))
                    layout.y = (startY + dy).coerceIn(0, maxOf(0, height - size))
                    runCatching { window.updateViewLayout(view, layout) }
                    // Dragging down offers a target to throw it away.
                    if (dy > dp(80)) {
                        if (!dismissAdded) {
                            dismissAdded = true
                            dismiss.visibility = View.VISIBLE
                            runCatching { window.addView(dismiss, dismissParams) }
                        }
                    } else if (dismissAdded) {
                        dismissAdded = false
                        runCatching { window.removeView(dismiss) }
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    val droppedOnDismiss = dismissAdded &&
                        event.rawY > height - dp(200) &&
                        kotlin.math.abs(event.rawX - width / 2f) < dp(90)
                    if (dismissAdded) {
                        dismissAdded = false
                        runCatching { window.removeView(dismiss) }
                    }
                    if (droppedOnDismiss) {
                        prefs.edit().putInt("x", layout.x).putInt("y", layout.y).apply()
                        setBubbleVisible(false)
                        closePanel()
                    } else if (!movedFar) {
                        if (panel == null) openPanel(null) else closePanel()
                    } else {
                        // Snap to the nearest side and keep the vertical position.
                        val target = if (layout.x + size / 2 < width / 2) 0 else width - size
                        val animator = android.animation.ValueAnimator.ofInt(layout.x, target).apply {
                            duration = 180
                            addUpdateListener { value ->
                                layout.x = value.animatedValue as Int
                                runCatching { window.updateViewLayout(view, layout) }
                            }
                        }
                        animator.start()
                        prefs.edit().putInt("x", target).putInt("y", layout.y).apply()
                    }
                    handler.removeCallbacks(dimmer)
                    handler.postDelayed(dimmer, 10_000)
                    true
                }
                else -> false
            }
        }
        bubble = view
        handler.postDelayed(dimmer, 10_000)
        if (!insideApp) runCatching { window.addView(view, layout) }
    }

    private fun setBubbleVisible(visible: Boolean) {
        if (visible) {
            if (insideApp) return
            val view = bubble
            if (view == null || !view.isAttachedToWindow) {
                // Detach the old one first so two windows can never exist at once.
                bubble?.let { old -> runCatching { window.removeView(old) } }
                bubble = null
                showBubble()
            }
            return
        }
        bubble?.let { view -> if (view.isAttachedToWindow) runCatching { window.removeView(view) } }
    }

    private fun closePanel() {
        panel?.let { view -> runCatching { window.removeView(view) } }
        panel = null
        panelRoot = null
        undoBar = null
    }

    /** A compact panel next to the bubble: field, close, up to three results. */
    private fun openPanel(initial: String?) {
        closePanel()
        val layout = params ?: return
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(10), dp(14), dp(10))
            background = GradientDrawable().apply {
                cornerRadius = dp(18).toFloat()
                setColor(Color.WHITE)
                setStroke(dp(1), Color.parseColor("#E6E6EB"))
            }
            elevation = dp(8).toFloat()
        }
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val field = EditText(this).apply {
            hint = "اسم الزبونة"
            setSingleLine()
            textSize = 15f
            setTextColor(Color.parseColor("#111114"))
            setHintTextColor(Color.parseColor("#8A8A8E"))
            setBackgroundColor(Color.TRANSPARENT)
        }
        val mic = TextView(this).apply {
            text = "🎙"
            textSize = 17f
            setPadding(dp(8), 0, dp(8), 0)
            setOnClickListener {
                runCatching {
                    startActivity(
                        Intent(this@OverlayService, SpeechProxyActivity::class.java)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    )
                }
            }
        }
        val close = TextView(this).apply {
            text = "✕"
            textSize = 16f
            setTextColor(Color.parseColor("#8A8A8E"))
            setPadding(dp(8), 0, 0, 0)
            setOnClickListener { closePanel() }
        }
        header.addView(field, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        header.addView(mic)
        header.addView(close)
        val results = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        container.addView(header, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        container.addView(results, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))

        var job: Job? = null
        fun render(text: String) {
            job?.cancel()
            results.removeAllViews()
            if (text.trim().length < 2) {
                val recent = prefs.getString("recent", "").orEmpty()
                    .split("|").filter { it.isNotBlank() }.take(3)
                if (recent.isEmpty()) {
                    results.addView(hint("اكتب حرفين على الأقل"))
                } else {
                    results.addView(hint("آخر بحث"))
                    recent.forEach { item ->
                        results.addView(line(item, null) { field.setText(item); field.setSelection(item.length) })
                    }
                }
                return
            }
            job = scope.launch {
                val all = repo.allNames()
                val needle = Arabic.fold(text.trim())
                val hits = all.filter { Arabic.matchesAll(it, needle) }.take(3)
                results.removeAllViews()
                if (hits.isEmpty()) {
                    results.addView(hint("مفيش نتيجة"), LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
                } else {
                    hits.forEach { person ->
                        results.addView(
                            resultRow(person),
                            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
                        )
                    }
                }
            }
        }
        field.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: Editable?) { render(s?.toString().orEmpty()) }
        })
        if (!initial.isNullOrBlank()) {
            field.setText(initial)
            field.setSelection(initial.length)
        }
        render(initial.orEmpty())

        val screenWidth = resources.displayMetrics.widthPixels
        val panelWidth = minOf(dp(280), screenWidth - dp(24))
        // The panel always opens toward the middle of the screen, never off the edge.
        val above = layout.y > resources.displayMetrics.heightPixels / 2
        val panelParams = WindowManager.LayoutParams(
            panelWidth,
            WindowManager.LayoutParams.WRAP_CONTENT,
            if (Build.VERSION.SDK_INT >= 26) WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            else @Suppress("DEPRECATION") WindowManager.LayoutParams.TYPE_PHONE,
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            val stickRight = layout.x > screenWidth / 2
            x = if (stickRight) maxOf(0, screenWidth - panelWidth - dp(8))
                else minOf(dp(8), maxOf(0, screenWidth - panelWidth))
            y = if (above) maxOf(0, layout.y - dp(220)) else layout.y + dp(66)
        }
        panel = container
        panelRoot = container
        window.addView(container, panelParams)
        field.requestFocus()
    }

    private fun hint(text: String): View = TextView(this).apply {
        this.text = text
        textSize = 12f
        setTextColor(Color.parseColor("#8A8A8E"))
        setPadding(0, dp(6), 0, dp(2))
    }

    private fun line(text: String, person: PersonName?, onClick: () -> Unit): View = TextView(this).apply {
        this.text = text
        textSize = 14f
        setTextColor(Color.parseColor("#111114"))
        setPadding(0, dp(7), 0, dp(7))
        setOnClickListener { onClick() }
    }

    /** Same path as the app: repo.setDone, so it is stored locally and synced later. */
    private fun toggle(person: PersonName, done: Boolean) {
        scope.launch {
            repo.setDone(person, done)
            showUndo(person, !done)
        }
    }

    private fun showUndo(person: PersonName, previous: Boolean) {
        val root = panelRoot ?: return
        undoBar?.let { runCatching { root.removeView(it) } }
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(6), 0, 0)
        }
        val text = TextView(this).apply {
            this.text = if (previous) "اتغيّرت لـ«ما استلم» — رجّع" else "اتغيّرت لـ«استلم» — رجّع"
            textSize = 12f
            setTextColor(Color.parseColor("#8A8A8E"))
        }
        val undo = TextView(this).apply {
            this.text = "رجّع"
            textSize = 12f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.parseColor("#111114"))
            setPadding(dp(8), 0, 0, 0)
            setOnClickListener {
                scope.launch { repo.setDone(person, previous) }
                runCatching { root.removeView(bar) }
                undoBar = null
            }
        }
        bar.addView(text, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        bar.addView(undo)
        root.addView(bar)
        undoBar = bar
        handler.postDelayed({
            runCatching { root.removeView(bar) }
            if (undoBar === bar) undoBar = null
        }, 4000)
    }

    /**
     * One result: the name on its own full-width line, the actions on a line under it.
     * Nothing that carries the name is weighted — a weighted child inside a wrapping parent
     * measured to zero width, which is exactly how the name disappeared before.
     */
    private fun resultRow(person: PersonName): View {
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
            setPadding(0, dp(6), 0, dp(6))
        }
        val name = TextView(this).apply {
            text = PersonLabel.line(person)
            textSize = 15f
            setTextColor(Color.parseColor("#111114"))
            maxLines = 2
            includeFontPadding = true
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
            setOnClickListener { copy(person) }
        }
        val actions = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }
        val yes = TextView(this).apply {
            text = if (person.done) "✓ استلم" else "✓ استلم"
            textSize = 12f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(if (person.done) Color.parseColor("#111114") else Color.parseColor("#9AA0AA"))
            setPadding(dp(10), dp(4), dp(10), dp(4))
            setOnClickListener { toggle(person, true) }
        }
        val no = TextView(this).apply {
            text = "✗ ما استلم"
            textSize = 12f
            setTextColor(if (!person.done) Color.parseColor("#C0392B") else Color.parseColor("#D9B3AE"))
            setPadding(dp(4), dp(4), dp(10), dp(4))
            setOnClickListener { toggle(person, false) }
        }
        val open = TextView(this).apply {
            text = "›"
            textSize = 18f
            setTextColor(Color.parseColor("#8A8A8E"))
            setPadding(dp(4), 0, dp(2), 0)
            setOnClickListener {
                closePanel()
                startActivity(
                    Intent(this@OverlayService, MainActivity::class.java)
                        .putExtra("person", person.id)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                )
            }
        }
        actions.addView(yes)
        actions.addView(no)
        actions.addView(open)
        column.addView(name)
        column.addView(actions)
        // Proof for the next report: the name's measured width must not be zero.
        name.post {
            android.util.Log.d(
                "OverlayPanel",
                "name width=" + name.width + " height=" + name.height + " text=" + name.text
            )
        }
        return column
    }

    private fun label(person: PersonName): String = PersonLabel.line(person)

    private fun copy(person: PersonName) {
        val manager = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        manager.setPrimaryClip(ClipData.newPlainText("زبونة", label(person)))
        Toast.makeText(this, "اتنسخ", Toast.LENGTH_SHORT).show()
        val recent = (listOf(person.name) + prefs.getString("recent", "").orEmpty()
            .split("|").filter { it.isNotBlank() }).distinct().take(3)
        prefs.edit().putString("recent", recent.joinToString("|")).apply()
        closePanel()
    }

    override fun onDestroy() {
        if (live === this) live = null
        handler.removeCallbacks(dimmer)
        runCatching { unregisterReceiver(speechReceiver) }
        closePanel()
        bubble?.let { view -> runCatching { window.removeView(view) } }
        bubble = null
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL = "bubble"
        private const val NOTIFICATION_ID = 41

        /** One bubble per process, checked before anything is added to the window. */
        @Volatile
        private var live: OverlayService? = null

        fun isRunning(): Boolean = live != null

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
