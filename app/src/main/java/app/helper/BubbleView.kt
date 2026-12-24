package app.helper

import android.content.Context
import android.graphics.*
import android.os.SystemClock
import android.view.Gravity
import android.view.animation.OvershootInterpolator
import android.widget.TextView

/** Круглая кнопка QH с вращающимся кольцом во время поиска. */
class BubbleView(context: Context) : TextView(context) {
    var loading = false
        set(value) { field = value; invalidate() }
    private val body = Paint(Paint.ANTI_ALIAS_FLAG)
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }

    private val logo = BitmapFactory.decodeResource(resources, R.drawable.logo)
    private val art = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

    init {
        gravity = Gravity.CENTER
        typeface = Typeface.DEFAULT_BOLD
        setTextColor(Color.WHITE)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        body.shader = LinearGradient(0f, 0f, w.toFloat(), h.toFloat(),
            Color.rgb(139, 92, 246), Color.rgb(46, 0, 120), Shader.TileMode.CLAMP)
        ring.strokeWidth = w * .07f
        art.shader = BitmapShader(logo, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply {
            setLocalMatrix(Matrix().apply { setScale(w.toFloat() / logo.width, h.toFloat() / logo.height) })
        }
    }

    override fun onDraw(canvas: Canvas) {
        val c = width / 2f
        canvas.drawCircle(c, c, width * .42f, if (text.isNullOrEmpty()) art else body)
        super.onDraw(canvas)
        val r = width * .455f
        ring.color = Color.argb(200, 167, 139, 250)
        canvas.drawCircle(c, c, r, ring)
        if (loading) {
            val angle = SystemClock.uptimeMillis() % 900 * .4f
            ring.color = Color.rgb(216, 180, 254)
            canvas.drawArc(c - r, c - r, c + r, c + r, angle, 100f, false, ring)
            ring.color = Color.WHITE
            canvas.drawArc(c - r, c - r, c + r, c + r, angle + 180f, 60f, false, ring)
            postInvalidateOnAnimation()
        }
    }

    fun pop() {
        scaleX = 1.3f; scaleY = 1.3f
        animate().scaleX(1f).scaleY(1f).setInterpolator(OvershootInterpolator()).setDuration(350).start()
    }
}
