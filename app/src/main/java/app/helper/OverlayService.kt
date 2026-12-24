package app.helper

import android.animation.ValueAnimator
import android.app.*
import android.content.*
import android.content.pm.ServiceInfo
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.*
import android.view.*
import android.widget.*
import kotlin.math.abs
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first

class OverlayService : Service() {
    companion object { val running = MutableStateFlow(false) }
    private val scope = MainScope()
    private val repo by lazy { SettingsRepository(this) }
    private val wm by lazy { getSystemService(WindowManager::class.java) }
    private var cfg = Cfg()
    private var capture: ScreenCaptureManager? = null
    private var bubble: BubbleView? = null
    private var panel: View? = null
    private var job: Job? = null

    override fun onBind(intent: Intent?) = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            "stop" -> stopSelf()
            "toggle" -> bubble?.let {
                it.visibility = if (it.visibility == View.VISIBLE) View.GONE else View.VISIBLE
                closePanel()
            }
            "start" -> if (capture == null) start(intent)
            else -> stopSelf()
        }
        return START_NOT_STICKY
    }

    private fun start(intent: Intent) {
        try {
            startForeground(1, notification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
            val data = intent.getParcelableExtra<Intent>("data")!!
            val p = getSystemService(MediaProjectionManager::class.java)
                .getMediaProjection(intent.getIntExtra("code", 0), data)!!
            p.registerCallback(object : MediaProjection.Callback() {
                override fun onStop() { stopSelf() }
            }, Handler(Looper.getMainLooper()))
            capture = ScreenCaptureManager(p, wm, resources.displayMetrics.densityDpi)
            running.value = true
            scope.launch {
                repo.flow.collect { cfg = it; if (bubble == null) addBubble() else style() }
            }
        } catch (e: Exception) {
            toast("Не удалось запустить захват. Проверьте разрешения.")
            stopSelf()
        }
    }

    private fun notification(): Notification {
        getSystemService(NotificationManager::class.java)
            .createNotificationChannel(NotificationChannel("s", "Сессия", NotificationManager.IMPORTANCE_LOW))
        fun action(title: String, a: String) = Notification.Action.Builder(null, title,
            PendingIntent.getService(this, a.hashCode(), Intent(this, OverlayService::class.java).setAction(a),
                PendingIntent.FLAG_IMMUTABLE)).build()
        return Notification.Builder(this, "s").setSmallIcon(R.drawable.ic_stat).setColor(Color.rgb(139, 92, 246))
            .setContentTitle("QHelper работает").setOngoing(true)
            .addAction(action("Показать / скрыть кнопку", "toggle"))
            .addAction(action("Остановить помощник", "stop")).build()
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_LONG).show()
    private fun params(w: Int, h: Int) = WindowManager.LayoutParams(w, h,
        WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, PixelFormat.TRANSLUCENT)
        .apply { gravity = Gravity.TOP or Gravity.START }

    private fun drag(handle: View, window: View, lp: WindowManager.LayoutParams, done: (moved: Boolean, held: Long) -> Unit) {
        var sx = 0f; var sy = 0f; var ox = 0; var oy = 0; var moved = false
        handle.setOnTouchListener { _, e ->
            if (handle is BubbleView) {
                if (e.action == MotionEvent.ACTION_DOWN) handle.animate().scaleX(.85f).scaleY(.85f).setDuration(100).start()
                if (e.action == MotionEvent.ACTION_UP || e.action == MotionEvent.ACTION_CANCEL) handle.animate().scaleX(1f).scaleY(1f).setDuration(150).start()
            }
            when (e.action) {
                MotionEvent.ACTION_DOWN -> { sx = e.rawX; sy = e.rawY; ox = lp.x; oy = lp.y; moved = false }
                MotionEvent.ACTION_MOVE -> {
                    if (abs(e.rawX - sx) > dp(8) || abs(e.rawY - sy) > dp(8)) moved = true
                    if (moved && window.isAttachedToWindow) {
                        lp.x = ox + (e.rawX - sx).toInt(); lp.y = oy + (e.rawY - sy).toInt()
                        wm.updateViewLayout(window, lp)
                    }
                }
                MotionEvent.ACTION_UP -> done(moved, e.eventTime - e.downTime)
            }
            true
        }
    }

    private fun addBubble() {
        val v = BubbleView(this).apply { text = ""; textSize = cfg.size * .34f }
        val lp = params(dp(cfg.size), dp(cfg.size)).apply { x = cfg.x; y = cfg.y }
        bubble = v
        v.alpha = cfg.alpha
        wm.addView(v, lp)
        v.pop()
        drag(v, v, lp) { moved, held ->
            if (moved) {
                val max = wm.currentWindowMetrics.bounds.width() - v.width
                val target = if (lp.x > max / 2) max else 0
                ValueAnimator.ofInt(lp.x, target).apply {
                    addUpdateListener { lp.x = it.animatedValue as Int; if (v.isAttachedToWindow) wm.updateViewLayout(v, lp) }
                    start()
                }
                scope.launch { repo.update { it.copy(x = target, y = lp.y) } }
            } else if (held > 500) {
                if (cfg.last.isEmpty()) toast("Сохранённого ответа нет")
                else if (cfg.copyLong) {
                    getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("answer", cfg.last))
                    toast("Скопировано")
                } else showPanel(cfg.last)
            } else analyze()
        }
    }

    private fun style() {
        val v = bubble ?: return
        val lp = v.layoutParams as WindowManager.LayoutParams
        lp.width = dp(cfg.size); lp.height = dp(cfg.size); lp.x = cfg.x; lp.y = cfg.y
        v.alpha = cfg.alpha; v.textSize = cfg.size * .34f
        wm.updateViewLayout(v, lp)
    }

    private fun analyze() {
        if (job?.isActive == true) return
        val v = bubble ?: return
        job = scope.launch {
            try {
                val c = repo.flow.first()
                if (c.model.isEmpty()) error("Проверьте API-ключ и выберите модель в приложении.")
                closePanel()
                v.visibility = View.INVISIBLE
                delay(250)
                val image = capture!!.capture(listOf(1024, 1600, 2200)[c.mode])
                v.visibility = View.VISIBLE
                v.text = ""; v.alpha = 1f; v.loading = true
                val list = GeminiApiClient.analyze(c, image)
                v.text = ""
                if (list.isEmpty()) { toast("Вопрос не найден. Повторите анализ."); return@launch }
                val full = list.joinToString("\n\n") { q ->
                    val head = if (!q.sure) "? (низкая уверенность)\n" else if (q.choice) q.options.joinToString(", ") + "\n" else ""
                    (if (list.size > 1) "${q.number}. " else "") + head + (if (q.choice && q.sure && !c.explain) "" else q.answer)
                }
                repo.update {
                    if (!it.keepLast) return@update it.copy(last = "")
                    val old = org.json.JSONArray(it.history)
                    val h = org.json.JSONArray().put(full)
                    for (i in 0 until minOf(old.length(), 19)) h.put(old.getString(i))
                    it.copy(last = full, history = h.toString())
                }
                if (c.vibrate) getSystemService(Vibrator::class.java)
                    .vibrate(VibrationEffect.createOneShot(40, VibrationEffect.DEFAULT_AMPLITUDE))
                val q = list.singleOrNull()
                if (!c.card && q != null && q.choice && (!q.sure || q.options.size == 1)) {
                    v.text = if (q.sure) q.options[0] else "?"
                    if (!cfg.keepLast && !q.sure) showPanel(full)
                } else showPanel(full)
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { v.text = "!"; toast(e.message ?: "Ошибка анализа") }
            finally { v.visibility = View.VISIBLE; v.loading = false; v.alpha = cfg.alpha; v.pop() }
        }
    }

    private fun showPanel(body: String) {
        closePanel()
        val screen = wm.currentWindowMetrics.bounds
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dp(14), dp(8), dp(14), dp(12))
            background = GradientDrawable().apply { cornerRadius = dp(18).toFloat(); setColor(Color.rgb(30, 18, 56)); setStroke(dp(2), Color.rgb(139, 92, 246)) }
            alpha = cfg.winAlpha
        }
        val bar = LinearLayout(this)
        val title = TextView(this).apply { text = "⠿ Ответ"; setTextColor(Color.LTGRAY) }
        bar.addView(title, LinearLayout.LayoutParams(0, dp(40), 1f))
        bar.addView(Button(this).apply {
            text = "Копировать"
            setOnClickListener {
                getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("answer", body))
            }
        })
        bar.addView(Button(this).apply { text = "✕"; setOnClickListener { closePanel() } }, dp(48), dp(48))
        box.addView(bar)
        val scroll = object : ScrollView(this) {
            override fun onMeasure(w: Int, h: Int) =
                super.onMeasure(w, View.MeasureSpec.makeMeasureSpec(screen.height() * 2 / 5, View.MeasureSpec.AT_MOST))
        }
        scroll.addView(TextView(this).apply { text = body; textSize = cfg.text.toFloat(); setTextColor(Color.WHITE) })
        box.addView(scroll)
        val lp = params(screen.width() * 9 / 10, WindowManager.LayoutParams.WRAP_CONTENT)
            .apply { x = screen.width() / 20; y = screen.height() / 5 }
        wm.addView(box, lp)
        panel = box
        box.translationY = dp(40).toFloat(); box.alpha = 0f
        box.animate().translationY(0f).alpha(cfg.winAlpha).setDuration(320)
            .setInterpolator(android.view.animation.OvershootInterpolator()).start()
        drag(title, box, lp) { _, _ -> }
    }

    private fun closePanel() { panel?.let { wm.removeView(it) }; panel = null }

    override fun onDestroy() {
        running.value = false
        scope.cancel()
        closePanel()
        bubble?.let { wm.removeView(it) }; bubble = null
        capture?.release(); capture = null
        super.onDestroy()
    }
}
