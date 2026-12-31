package com.prav.ai.offline

import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import androidx.work.WorkInfo
import androidx.work.WorkManager

class MainActivity : AppCompatActivity() {
    private val bg = Color.rgb(8, 8, 13)
    private val panel = Color.rgb(22, 21, 31)
    private val pink = Color.rgb(255, 35, 150)
    private val purple = Color.rgb(145, 95, 255)
    private val engine by lazy { LocalAiEngine() }
    private lateinit var messages: LinearLayout
    private lateinit var scroll: ScrollView
    private lateinit var input: EditText
    private lateinit var status: TextView
    private lateinit var download: TextView
    private lateinit var send: TextView
    private var loading = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = bg
        window.navigationBarColor = bg
        window.decorView.systemUiVisibility = 0
        window.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        buildNativeScreen()
        observeDownload()
        if (LocalAiEngine.getModelFile(this).exists()) loadModel()
    }

    private fun buildNativeScreen() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(bg)
            setPadding(dp(16), dp(12), dp(16), dp(10))
        }
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val logo = TextView(this).apply {
            text = "P"
            textSize = 25f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            background = gradient(GradientDrawable.Orientation.TL_BR, 18)
        }
        header.addView(logo, LinearLayout.LayoutParams(dp(48), dp(48)))
        val brand = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(12),0,0,0) }
        brand.addView(label("PRAV AI", 19f, Color.WHITE, true))
        brand.addView(label("رفيقك الذكي للتعلّم", 11f, Color.LTGRAY))
        header.addView(brand, LinearLayout.LayoutParams(0, -2, 1f))
        val badge = TextView(this).apply {
            text = "● محلي"
            textSize = 11f
            setTextColor(Color.rgb(130, 245, 190))
            setPadding(dp(11), dp(8), dp(11), dp(8))
            background = rounded(Color.rgb(25, 48, 39), 30)
        }
        header.addView(badge)
        root.addView(header)

        val hero = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(18), dp(18), dp(18), dp(18))
            background = rounded(panel, 24, Color.rgb(55, 43, 73))
        }
        val orb = TextView(this).apply {
            text = "✦"
            textSize = 38f
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            background = GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(pink, purple)).apply { shape = GradientDrawable.OVAL }
        }
        hero.addView(orb, LinearLayout.LayoutParams(dp(76), dp(76)))
        hero.addView(label("أهلاً! أنا دميمو 👋", 21f, Color.WHITE, true).apply { gravity = Gravity.CENTER; setPadding(0, dp(12), 0, dp(4)) })
        hero.addView(label("اسألني في دراستك أو اطلب شرح أي موضوع", 12f, Color.LTGRAY).apply { gravity = Gravity.CENTER })
        root.addView(hero, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(18) })

        val modelCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(12), dp(14), dp(12))
            background = rounded(Color.rgb(25, 23, 34), 18)
        }
        status = label("النموذج المحلي غير محمّل", 12f, Color.LTGRAY)
        download = TextView(this).apply {
            text = "⬇ تنزيل نموذج دميمو"
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            setPadding(dp(12), dp(12), dp(12), dp(12))
            background = gradient(GradientDrawable.Orientation.LEFT_RIGHT, 14)
            setOnClickListener {
                isEnabled = false
                text = "جاري بدء التنزيل..."
                ModelDownloadWorker.enqueue(this@MainActivity, BuildConfig.MODEL_URL, BuildConfig.MODEL_SHA256)
            }
        }
        modelCard.addView(status)
        modelCard.addView(download, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(9) })
        root.addView(modelCard, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(12) })

        val chatTitle = label("محادثة دميمو", 15f, Color.WHITE, true)
        chatTitle.setPadding(dp(3), dp(15), 0, dp(7))
        root.addView(chatTitle)
        scroll = ScrollView(this).apply { isFillViewport = true; overScrollMode = View.OVER_SCROLL_NEVER }
        messages = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(0, dp(4), 0, dp(8)) }
        scroll.addView(messages)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        addMessage("دميمو", "اكتب سؤالك هنا، وسأساعدك خطوة بخطوة. بعد تنزيل النموذج أقدر أجاوبك دون إنترنت.", false)

        val composer = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(8), dp(5), dp(5), dp(5))
            background = rounded(Color.rgb(30, 28, 40), 25, Color.rgb(75, 64, 91))
        }
        input = EditText(this).apply {
            hint = "اكتب سؤالك لدميمو..."
            setHintTextColor(Color.rgb(160, 155, 170))
            setTextColor(Color.WHITE)
            textSize = 14f
            maxLines = 4
            minLines = 1
            background = null
            imeOptions = EditorInfo.IME_ACTION_SEND
            setPadding(dp(10), dp(8), dp(8), dp(8))
            setOnEditorActionListener { _, action, _ ->
                if (action == EditorInfo.IME_ACTION_SEND) { sendQuestion(); true } else false
            }
        }
        send = TextView(this).apply {
            text = "➤"
            textSize = 21f
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            background = gradient(GradientDrawable.Orientation.TL_BR, 22)
            setOnClickListener { sendQuestion() }
        }
        composer.addView(input, LinearLayout.LayoutParams(0, -2, 1f))
        composer.addView(send, LinearLayout.LayoutParams(dp(48), dp(48)))
        root.addView(composer, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })
        root.addView(label("by adam daher  ·  PRAV AI", 10f, Color.rgb(105, 101, 118)).apply {
            gravity = Gravity.CENTER
            setPadding(0, dp(9), 0, 0)
        })
        setContentView(root)
    }

    private fun sendQuestion() {
        val question = input.text.toString().trim()
        if (question.isEmpty() || loading) return
        input.setText("")
        addMessage("أنت", question, true)
        if (!engine.isReady()) {
            addMessage("دميمو", "حمّل النموذج المحلي أولاً وانتظر حتى يصبح جاهزاً.", false)
            return
        }
        loading = true
        send.isEnabled = false
        val waiting = addMessage("دميمو", "بفكر في سؤالك…", false)
        engine.askAsync(question) { answer ->
            waiting.text = answer
            loading = false
            send.isEnabled = true
            scroll.post { scroll.fullScroll(View.FOCUS_DOWN) }
        }
    }

    private fun addMessage(who: String, body: String, mine: Boolean): TextView {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(13), dp(10), dp(13), dp(10))
            background = rounded(if (mine) Color.rgb(55, 34, 68) else panel, 17)
        }
        box.addView(label(who, 10f, if (mine) Color.rgb(255, 130, 195) else Color.rgb(180, 150, 255), true))
        val text = label(body, 14f, Color.WHITE)
        text.setPadding(0, dp(5), 0, 0)
        box.addView(text)
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = if (mine) Gravity.END else Gravity.START }
        row.addView(box, LinearLayout.LayoutParams(-2, -2).apply { width = (resources.displayMetrics.widthPixels * .78f).toInt(); bottomMargin = dp(9) })
        messages.addView(row)
        scroll.post { scroll.fullScroll(View.FOCUS_DOWN) }
        return text
    }

    private fun observeDownload() {
        WorkManager.getInstance(this).getWorkInfosForUniqueWorkLiveData("prav_model_download").observe(this) { infos ->
            val model = LocalAiEngine.getModelFile(this)
            val info = infos?.firstOrNull()
            if (model.isFile && model.length() > 0) {
                status.text = "النموذج محفوظ — جاري تشغيل دميمو"
                download.text = "✓ تم تنزيل النموذج"
                download.isEnabled = false
                loadModel()
                return@observe
            }
            when (info?.state) {
                WorkInfo.State.RUNNING -> {
                    val p = info.progress.getInt("progress", 0)
                    status.text = if (p > 0) "جاري تنزيل النموذج: $p%" else "جاري الاتصال بمصدر النموذج..."
                    download.text = "جاري التنزيل $p%"
                    download.isEnabled = false
                }
                WorkInfo.State.ENQUEUED, WorkInfo.State.BLOCKED -> {
                    status.text = "التنزيل في الانتظار"
                    download.text = "التنزيل في الانتظار"
                    download.isEnabled = false
                }
                WorkInfo.State.FAILED, WorkInfo.State.CANCELLED -> {
                    status.text = "تعذر التنزيل — حاول مرة أخرى"
                    download.text = "إعادة تنزيل النموذج"
                    download.isEnabled = true
                }
                else -> {
                    status.text = "النموذج المحلي غير محمّل"
                    download.text = "⬇ تنزيل نموذج دميمو"
                    download.isEnabled = true
                }
            }
        }
    }

    private fun loadModel() {
        if (loading || engine.isReady()) return
        loading = true
        engine.loadAsync(this) { ready ->
            loading = false
            status.text = if (ready) "دميمو جاهز — الأسئلة النصية تعمل دون إنترنت" else "تعذر تشغيل المحرك المحلي على هذا الجهاز"
            if (ready) addMessage("دميمو", "أنا جاهز! تقدر تسألني حتى بدون إنترنت. ✨", false)
        }
    }

    private fun label(value: String, size: Float, color: Int, bold: Boolean = false) = TextView(this).apply {
        text = value
        textSize = size
        setTextColor(color)
        if (bold) typeface = Typeface.DEFAULT_BOLD
    }

    private fun rounded(color: Int, radius: Int, stroke: Int? = null) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(radius).toFloat()
        stroke?.let { setStroke(dp(1), it) }
    }

    private fun gradient(orientation: GradientDrawable.Orientation, radius: Int) =
        GradientDrawable(orientation, intArrayOf(pink, purple)).apply { cornerRadius = dp(radius).toFloat() }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()

    override fun onDestroy() {
        engine.close()
        super.onDestroy()
    }
}
