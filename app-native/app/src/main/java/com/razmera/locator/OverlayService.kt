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
import android.widget.ImageView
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
import kotlin.math.abs

/**
 * The floating search bubble.
 *
 * There is exactly one bubble per process: [OverlayController] owns the view reference statically
 * and removes any old view before adding a new one, so no code path can leave two on screen.
 * The look follows the app's own language: white card, soft rounded corners, thin border.
 */
class OverlayService : Service() {
    private lateinit var window: WindowManager
    private var bubble: View? = null
    private var panel: View? = null
    private var panelRoot: LinearLayout? = null
    private var undoBar: View? = null
    /** إعادة رسم نتايج اللوحة بعد ما زبونة تتنقل لراك المستلمين. */
    private var refreshResults: (() -> Unit)? = null
    private var params: WindowManager.LayoutParams? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val repo by lazy { Repo(applicationContext) }
    private val handler = Handler(Looper.getMainLooper())
    private var dimmed = false
    private var insideApp = false
    private lateinit var prefs: SharedPreferences
    private val dimmer = Runnable {
        if (panel == null) {
            bubble?.animate()?.alpha(0.45f)?.setDuration(220)?.start()
            dimmed = true
        }
    }

    private val speechReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val words = intent?.getStringExtra("text")
            if (!words.isNullOrBlank()) openPanel(words)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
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
                hideBubbleView()
            }
            override fun onActivityPaused(activity: Activity) {
                insideApp = false
                if (!insideApp) showBubbleView()
            }
            override fun onActivityCreated(activity: Activity, bundle: Bundle?) {}
            override fun onActivityStarted(activity: Activity) {}
            override fun onActivityStopped(activity: Activity) {}
            override fun onActivitySaveInstanceState(activity: Activity, bundle: Bundle) {}
            override fun onActivityDestroyed(activity: Activity) {}
        })
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startForeground(NOTIFICATION_ID, notification())
        when (intent?.action) {
            "stop" -> {
                stopSelf()
                return START_NOT_STICKY
            }
            "show" -> showBubbleView()
            else -> if (!insideApp) showBubbleView()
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

    private fun isDark(): Boolean =
        (resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK) ==
            android.content.res.Configuration.UI_MODE_NIGHT_YES

    /** Adds the bubble unless one is already attached; always clears a stale view first. */
    private fun showBubbleView() {
        if (insideApp) return
        if (bubble?.isAttachedToWindow == true) return
        OverlayController.attach(bubble)
        bubble = null
        val size = dp(56)
        val dark = isDark()
        val circle = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(if (dark) Color.parseColor("#1C1C1E") else Color.WHITE)
            setStroke(dp(1), if (dark) Color.parseColor("#2C2C2E") else Color.parseColor("#EAEAEA"))
        }
        val icon = ImageView(this).apply {
            setImageResource(R.drawable.ic_search)
            setColorFilter(if (dark) Color.parseColor("#F2F2F7") else Color.parseColor("#111114"))
            setPadding(dp(16), dp(16), dp(16), dp(16))
        }
        val view = android.widget.FrameLayout(this).apply {
            background = circle
            elevation = dp(6).toFloat()
            addView(icon, android.widget.FrameLayout.LayoutParams(dp(56), dp(56)))
        }
        val width = resources.displayMetrics.widthPixels
        val height = resources.displayMetrics.heightPixels
        val statusBar = resources.getIdentifier("status_bar_height", "dimen", "android")
            .takeIf { it > 0 }?.let { resources.getDimensionPixelSize(it) } ?: dp(24)
        val layout = WindowManager.LayoutParams(
            size, size,
            if (Build.VERSION.SDK_INT >= 26) WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            else @Suppress("DEPRECATION") WindowManager.LayoutParams.TYPE_PHONE,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = prefs.getInt("x", width - size - dp(8)).coerceIn(0, maxOf(0, width - size))
            y = prefs.getInt("y", statusBar + dp(12)).coerceIn(0, maxOf(0, height - size))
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
            y = dp(110)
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
                    if (abs(dx) > 12 || abs(dy) > 12) movedFar = true
                    layout.x = (startX + dx).coerceIn(0, maxOf(0, width - size))
                    layout.y = (startY + dy).coerceIn(0, maxOf(0, height - size))
                    runCatching { window.updateViewLayout(view, layout) }
                    if (dy > dp(80)) {
                        if (!dismissAdded) {
                            dismissAdded = true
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
                        abs(event.rawX - width / 2f) < dp(90)
                    if (dismissAdded) {
                        dismissAdded = false
                        runCatching { window.removeView(dismiss) }
                    }
                    if (droppedOnDismiss) {
                        prefs.edit().putInt("x", layout.x).putInt("y", layout.y).apply()
                        hideBubbleView()
                        closePanel()
                    } else if (!movedFar) {
                        if (panel == null) openPanel(null) else closePanel()
                    } else {
                        val target = if (layout.x + size / 2 < width / 2) 0 else width - size
                        android.animation.ValueAnimator.ofInt(layout.x, target).apply {
                            duration = 180
                            addUpdateListener { value ->
                                layout.x = value.animatedValue as Int
                                runCatching { window.updateViewLayout(view, layout) }
                            }
                        }.start()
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
        OverlayController.attach(view)
        runCatching { window.addView(view, layout) }
        handler.postDelayed(dimmer, 10_000)
    }

    private fun hideBubbleView() {
        bubble?.let { view -> runCatching { window.removeView(view) } }
        bubble = null
        OverlayController.attach(null)
    }

    private fun closePanel() {
        panel?.let { view -> runCatching { window.removeView(view) } }
        panel = null
        panelRoot = null
        undoBar = null
    }

    /** The panel: one card, search field, three results, small actions on each row. */
    private fun openPanel(initial: String?) {
        closePanel()
        val layout = params ?: return
        val dark = isDark()
        val ink = if (dark) Color.parseColor("#F2F2F7") else Color.parseColor("#111114")
        val ink2 = if (dark) Color.parseColor("#9A9AA0") else Color.parseColor("#8A8A8E")
        val card = if (dark) Color.parseColor("#1C1C1E") else Color.WHITE
        val field = if (dark) Color.parseColor("#2C2C2E") else Color.parseColor("#F2F2F7")

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(14), dp(14), dp(12))
            background = GradientDrawable().apply {
                cornerRadius = dp(22).toFloat()
                setColor(card)
            }
            elevation = dp(8).toFloat()
            alpha = 0f
            scaleX = 0.94f
            scaleY = 0.94f
        }
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = GradientDrawable().apply {
                cornerRadius = dp(14).toFloat()
                setColor(field)
            }
            setPadding(dp(12), 0, dp(6), 0)
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(44))
        }
        val input = EditText(this).apply {
            hint = "اسم الزبونة"
            setSingleLine()
            textSize = 15f
            setTextColor(ink)
            setHintTextColor(ink2)
            setBackgroundColor(Color.TRANSPARENT)
        }
        val mic = TextView(this).apply {
            text = "🎙"
            textSize = 16f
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
        header.addView(input, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        header.addView(mic)

        val close = TextView(this).apply {
            text = "✕"
            textSize = 15f
            setTextColor(ink2)
            gravity = Gravity.CENTER
            setOnClickListener { closePanel() }
        }
        val topRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
        }
        topRow.addView(header, LinearLayout.LayoutParams(0, dp(44), 1f))
        topRow.addView(close, LinearLayout.LayoutParams(dp(34), dp(44)))

        val results = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
            setPadding(0, dp(6), 0, 0)
        }
        container.addView(topRow)
        container.addView(results)

        var job: Job? = null
        fun render(text: String) {
            job?.cancel()
            results.removeAllViews()
            if (text.trim().length < 2) {
                val recent = prefs.getString("recent", "").orEmpty().split("|").filter { it.isNotBlank() }.take(3)
                if (recent.isEmpty()) {
                    results.addView(empty("اكتب حرفين على الأقل", ink2))
                } else {
                    results.addView(empty("آخر بحث", ink2))
                    recent.forEach { item ->
                        results.addView(chip(item, ink, field) {
                            input.setText(item)
                            input.setSelection(item.length)
                        })
                    }
                }
                return
            }
            job = scope.launch {
                val all = repo.allNames()
                val needle = Arabic.fold(text.trim())
                // اللي استلمت خرجت من الراكات، فمش بتظهر في بحث اللوحة.
                val hits = all.filter { !it.received && Arabic.matchesAll(it, needle) }.take(3)
                results.removeAllViews()
                if (hits.isEmpty()) {
                    results.addView(empty("مفيش نتايج", ink2))
                } else {
                    hits.forEach { person -> results.addView(resultRow(person, ink, ink2)) }
                }
            }
        }
        input.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: Editable?) { render(s?.toString().orEmpty()) }
        })
        if (!initial.isNullOrBlank()) {
            input.setText(initial)
            input.setSelection(initial.length)
        }
        refreshResults = { render(input.text.toString()) }
        render(initial.orEmpty())

        val screenWidth = resources.displayMetrics.widthPixels
        val panelWidth = minOf(dp(300), screenWidth - dp(20))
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
            x = if (stickRight) maxOf(0, screenWidth - panelWidth - dp(6)) else dp(6)
            y = if (above) maxOf(0, layout.y - dp(230)) else layout.y + dp(66)
        }
        panel = container
        panelRoot = container
        window.addView(container, panelParams)
        container.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(150).start()
        input.requestFocus()
    }

    private fun empty(text: String, colour: Int): View = TextView(this).apply {
        this.text = text
        textSize = 12f
        setTextColor(colour)
        gravity = Gravity.CENTER
        setPadding(0, dp(12), 0, dp(12))
        layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
    }

    private fun chip(text: String, ink: Int, background: Int, onClick: () -> Unit): View =
        TextView(this).apply {
            this.text = text
            textSize = 12f
            setTextColor(ink)
            setPadding(dp(10), dp(6), dp(10), dp(6))
            this.background = GradientDrawable().apply {
                cornerRadius = dp(12).toFloat()
                setColor(background)
            }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(4) }
            setOnClickListener { onClick() }
        }

    /** Name on its own full-width line, rack · area under it, three small actions at the end. */
    private fun resultRow(person: PersonName, ink: Int, ink2: Int): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
            setPadding(0, dp(8), 0, dp(8))
        }
        val texts = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val name = TextView(this).apply {
            text = person.name
            textSize = 16f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            setTextColor(ink)
            maxLines = 2
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
            setOnClickListener { copy(person) }
        }
        val subtitle = TextView(this).apply {
            text = buildString {
                append(if (person.container > 0) "راك ${person.container}" else "شحن ومرتجعات")
                if (person.area.isNotEmpty()) append(" · ${person.area}")
            }
            textSize = 12f
            setTextColor(ink2)
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
        }
        texts.addView(name)
        texts.addView(subtitle)

        val actions = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT)
        }
        fun action(glyph: String, colour: Int, onClick: () -> Unit) = TextView(this).apply {
            text = glyph
            textSize = 15f
            setTextColor(colour)
            gravity = Gravity.CENTER
            setPadding(dp(8), dp(6), dp(8), dp(6))
            setOnClickListener { onClick() }
        }
        actions.addView(action("⧉", ink2) { copy(person) })
        actions.addView(action("✓", if (person.done) ink else ink2) { toggle(person, true) })
        actions.addView(action("✗", if (!person.done) Color.parseColor("#C0392B") else ink2) { toggle(person, false) })
        actions.addView(action("›", ink2) {
            closePanel()
            startActivity(
                Intent(this@OverlayService, MainActivity::class.java)
                    .putExtra("person", person.id)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            )
        })

        row.addView(texts)
        row.addView(actions)
        name.post {
            android.util.Log.d("OverlayPanel", "name width=" + name.width + " text=" + name.text)
        }
        return row
    }

    private fun toggle(person: PersonName, done: Boolean) {
        scope.launch {
            // ✓ = استلم: بتتنقل لراك المستلمين وتختفي من النتايج. ✗ = ما استلم.
            if (done) repo.receive(person) else repo.setDone(person, false)
            showUndo(person, !done)
            refreshResults?.invoke()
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
            this.text = if (previous) "اتغيّرت لـ«ما استلم»" else "استلمت — اتنقلت لراك المستلمين"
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
                // Snapshot restore: بترجع لمكانها بالظبط زي ما كانت قبل الحركة.
                scope.launch { repo.restorePeople(listOf(person)) }
                runCatching { root.removeView(bar) }
                undoBar = null
                refreshResults?.invoke()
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

    private fun copy(person: PersonName) {
        val manager = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        manager.setPrimaryClip(ClipData.newPlainText("زبونة", PersonLabel.line(person)))
        Toast.makeText(this, "اتنسخ", Toast.LENGTH_SHORT).show()
        val recent = (listOf(person.name) + prefs.getString("recent", "").orEmpty()
            .split("|").filter { it.isNotBlank() }).distinct().take(3)
        prefs.edit().putString("recent", recent.joinToString("|")).apply()
        closePanel()
    }

    override fun onDestroy() {
        handler.removeCallbacks(dimmer)
        runCatching { unregisterReceiver(speechReceiver) }
        closePanel()
        hideBubbleView()
        scope.cancel()
        OverlayController.onServiceGone()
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
