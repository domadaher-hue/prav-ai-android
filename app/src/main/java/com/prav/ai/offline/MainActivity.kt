package com.prav.ai.offline

import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import androidx.work.WorkManager
import androidx.work.WorkInfo

class MainActivity : AppCompatActivity() {
    private val pink = Color.rgb(255, 20, 147)
    private val white = Color.WHITE
    private val muted = Color.rgb(184, 174, 195)
    private lateinit var messages: LinearLayout
    private lateinit var input: EditText
    private lateinit var content: LinearLayout
    private var current = "الرئيسية"
    private lateinit var aiEngine: LocalAiEngine
    private lateinit var displayName: String
    private lateinit var modelStatus: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = Color.rgb(8, 7, 13)
        window.navigationBarColor = Color.rgb(8, 7, 13)
        window.decorView.layoutDirection = View.LAYOUT_DIRECTION_RTL
        displayName = intent.getStringExtra("user_name") ?: getSharedPreferences("prav_auth", MODE_PRIVATE).getString("user_name", null) ?: "ضيف"
        aiEngine = LocalAiEngine()
        buildApp()
        observeModelDownload()
        aiEngine.loadAsync(this) { ready ->
            modelStatus.text = if (ready) "● النموذج جاهز — يعمل دون إنترنت" else "النموذج غير محمّل بعد"
        }
    }

    private fun bg(color: Int, stroke: Int = Color.TRANSPARENT, radius: Float = 20f): GradientDrawable =
        GradientDrawable().apply {
            setColor(color)
            cornerRadius = dp(radius).toFloat()
            if (stroke != Color.TRANSPARENT) setStroke(dp(1), stroke)
        }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun dp(v: Float) = (v * resources.displayMetrics.density).toInt()

    private fun label(text: String, size: Float, color: Int = white, bold: Boolean = false): TextView =
        TextView(this).apply {
            this.text = text
            textSize = size
            setTextColor(color)
            if (bold) setTypeface(typeface, Typeface.BOLD)
            gravity = Gravity.CENTER_VERTICAL
        }

    private fun buildApp() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setBackgroundColor(Color.rgb(8, 7, 13))
            layoutDirection = View.LAYOUT_DIRECTION_LTR
        }
        val sidebar = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(18), dp(12), dp(14))
            background = bg(Color.rgb(17, 14, 23), Color.rgb(75, 35, 67), 22f)
            layoutDirection = View.LAYOUT_DIRECTION_RTL
        }
        sidebar.addView(label("♟  PRAV AI", 23f, pink, true), LinearLayout.LayoutParams(-1, dp(42)))
        sidebar.addView(label("المدرس الذكي", 12f, muted), LinearLayout.LayoutParams(-1, dp(28)))
        val navItems = listOf("الرئيسية", "المدرس الذكي", "دميمو  👑", "المترجم الإنجليزي", "مخطط المذاكرة", "الأدوات التعليمية", "محادثاتي", "الإعدادات")
        navItems.forEach { item ->
            val b = TextView(this).apply {
                text = item
                textSize = 14f
                setTextColor(if (item == current) white else muted)
                gravity = Gravity.CENTER_VERTICAL or Gravity.RIGHT
                setPadding(dp(12), 0, dp(10), 0)
                background = if (item == current) bg(Color.rgb(62, 20, 49), pink, 13f) else bg(Color.TRANSPARENT)
                setOnClickListener { showSection(item) }
            }
            val lp = LinearLayout.LayoutParams(-1, dp(47)); lp.topMargin = dp(5)
            sidebar.addView(b, lp)
        }
        val spacer = View(this); sidebar.addView(spacer, LinearLayout.LayoutParams(1, 0, 1f))
        val owner = label("♛  لوحة المالك", 14f, Color.rgb(255, 210, 90), true).apply {
            gravity = Gravity.CENTER
            background = bg(Color.rgb(45, 34, 15), Color.rgb(180, 130, 35), 14f)
            setPadding(dp(8), dp(12), dp(8), dp(12))
        }
        sidebar.addView(owner, LinearLayout.LayoutParams(-1, dp(48)))
        sidebar.addView(label("معاً نحو مستقبل أفضل\nby adam daher", 11f, muted).apply { gravity = Gravity.CENTER; setPadding(0, dp(12), 0, 0) })

        val main = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            setPadding(dp(14), dp(12), dp(14), dp(10))
        }
        val top = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = bg(Color.rgb(20, 17, 27), Color.rgb(65, 46, 67), 16f)
            setPadding(dp(12), dp(8), dp(12), dp(8))
        }
        top.addView(label("🇪🇬  ذكاء اصطناعي للتعليم المصري", 12f, white, true), LinearLayout.LayoutParams(0, dp(42), 1f))
        top.addView(label("● متصل  |  $displayName", 11f, Color.rgb(120, 235, 165), true))
        main.addView(top, LinearLayout.LayoutParams(-1, dp(54)))

        val scroll = ScrollView(this).apply { isFillViewport = true }
        content = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(2), dp(14), dp(2), dp(12)) }
        scroll.addView(content)
        main.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))

        val composer = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = bg(Color.rgb(24, 20, 31), Color.rgb(105, 43, 85), 22f)
            setPadding(dp(8), dp(5), dp(8), dp(5))
        }
        val attach = label("🎙  ▧  📎", 18f, muted).apply { gravity = Gravity.CENTER }
        composer.addView(attach, LinearLayout.LayoutParams(dp(76), dp(48)))
        input = EditText(this).apply {
            hint = "اكتب رسالتك هنا..."
            setHintTextColor(Color.rgb(145, 133, 151))
            setTextColor(white)
            textSize = 14f
            background = null
            setSingleLine(false)
            maxLines = 3
            layoutDirection = View.LAYOUT_DIRECTION_RTL
        }
        composer.addView(input, LinearLayout.LayoutParams(0, dp(48), 1f))
        val send = TextView(this).apply {
            text = "➤"; textSize = 21f; setTextColor(white); gravity = Gravity.CENTER
            background = bg(pink, Color.rgb(255, 120, 190), 16f)
            setOnClickListener { sendMessage() }
        }
        composer.addView(send, LinearLayout.LayoutParams(dp(46), dp(44)))
        main.addView(composer, LinearLayout.LayoutParams(-1, dp(58)))

        root.addView(sidebar, LinearLayout.LayoutParams(dp(218), -1))
        root.addView(main, LinearLayout.LayoutParams(0, -1, 1f))
        setContentView(root)
        showHome()
    }

    private fun showHome() {
        content.removeAllViews()
        content.addView(label("مرحباً بك مجدداً 👋", 27f, white, true))
        content.addView(label(displayName, 20f, pink, true))
        content.addView(label("اسأل أي سؤال دراسي... وأنا هنا دائماً لمساعدتك ❤️", 14f, muted))
        modelStatus = label("جاري فحص النموذج المحلي...", 12f, muted, true)
        modelStatus.setPadding(dp(8), dp(10), dp(8), dp(10))
        content.addView(modelStatus)
        val downloadModel = TextView(this).apply {
            text = "⬇  تحميل نموذج دميمو العربي (حوالي 491 MB)"
            textSize = 13f
            setTextColor(white)
            gravity = Gravity.CENTER
            setPadding(dp(12), dp(13), dp(12), dp(13))
            background = bg(Color.rgb(76, 22, 59), pink, 16f)
            setOnClickListener {
                if (BuildConfig.MODEL_URL.isBlank()) {
                    Toast.makeText(this@MainActivity, "رابط النموذج غير مضبوط في هذه النسخة", Toast.LENGTH_LONG).show()
                } else {
                    ModelDownloadWorker.enqueue(this@MainActivity, BuildConfig.MODEL_URL, BuildConfig.MODEL_SHA256)
                    modelStatus.text = "بدأ تنزيل النموذج — يمكنك الخروج وسيستمر في الخلفية"
                    Toast.makeText(this@MainActivity, "بدأ تنزيل النموذج في الخلفية", Toast.LENGTH_LONG).show()
                }
            }
        }
        val downloadLp = LinearLayout.LayoutParams(-1, dp(48))
        downloadLp.topMargin = dp(10)
        content.addView(downloadModel, downloadLp)
        val robot = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            background = bg(Color.rgb(29, 19, 34), Color.rgb(100, 46, 89), 24f)
            setPadding(dp(12), dp(12), dp(12), dp(12))
        }
        robot.addView(label("🎓", 30f, white).apply { gravity = Gravity.CENTER })
        robot.addView(label("🤖", 76f, white, true).apply { gravity = Gravity.CENTER })
        robot.addView(label("PRAV AI  •  دميمو", 15f, pink, true).apply { gravity = Gravity.CENTER })
        robot.addView(label("رفيقك في رحلة التعلّم", 12f, muted).apply { gravity = Gravity.CENTER })
        val robotLp = LinearLayout.LayoutParams(-1, dp(190)); robotLp.topMargin = dp(16); robotLp.bottomMargin = dp(12)
        content.addView(robot, robotLp)
        val cards = listOf("🤖\nالأدوات التعليمية", "▦\nالجدول الدراسي", "📅\nمخطط المذاكرة", "👑\nالدرس السابق")
        val row1 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val row2 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        cards.forEachIndexed { index, text ->
            val card = TextView(this).apply {
                this.text = text
                textSize = 15f
                setTextColor(white)
                gravity = Gravity.CENTER
                background = bg(Color.rgb(25, 21, 32), if (index == 3) Color.rgb(207, 160, 53) else Color.rgb(90, 42, 78), 18f)
                setOnClickListener { showSection(text.substringAfter("\n")) }
            }
            val lp = LinearLayout.LayoutParams(0, dp(104), 1f); lp.setMargins(dp(4), dp(4), dp(4), dp(4))
            (if (index < 2) row1 else row2).addView(card, lp)
        }
        content.addView(row1); content.addView(row2)
        content.addView(label("ابدأ محادثة جديدة مع المدرس الذكي", 15f, muted, true).apply { gravity = Gravity.CENTER; setPadding(0, dp(18), 0, dp(8)) })
        messages = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        content.addView(messages)
    }

    private fun observeModelDownload() {
        WorkManager.getInstance(this)
            .getWorkInfosForUniqueWorkLiveData("prav_model_download")
            .observe(this) { infos ->
                val info = infos.firstOrNull() ?: return@observe
                when (info.state) {
                    WorkInfo.State.ENQUEUED, WorkInfo.State.RUNNING -> {
                        val progress = info.progress.getInt("progress", 0)
                        if (::modelStatus.isInitialized) modelStatus.text = "جاري تنزيل النموذج: $progress%"
                    }
                    WorkInfo.State.SUCCEEDED -> {
                        if (::modelStatus.isInitialized) modelStatus.text = "اكتمل التنزيل — جاري تشغيل النموذج..."
                        aiEngine.loadAsync(this) { ready ->
                            if (::modelStatus.isInitialized) modelStatus.text =
                                if (ready) "● دميمو جاهز للعمل دون إنترنت" else "تم التنزيل لكن تعذّر تحميل النموذج"
                        }
                    }
                    WorkInfo.State.FAILED -> if (::modelStatus.isInitialized) modelStatus.text = "فشل التنزيل — حاول مرة أخرى"
                    else -> Unit
                }
            }
    }

    private fun showSection(name: String) {
        current = name
        if (name == "الرئيسية") { showHome(); return }
        content.removeAllViews()
        content.addView(label(name, 25f, pink, true))
        content.addView(label("أهلاً بك في $name", 16f, white, true))
        content.addView(label("اكتب طلبك في الشريط بالأسفل للبدء.", 14f, muted))
        messages = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        content.addView(messages)
    }

    override fun onDestroy() {
        if (::aiEngine.isInitialized) aiEngine.close()
        super.onDestroy()
    }

    private fun sendMessage() {
        val question = input.text.toString().trim()
        if (question.isEmpty()) return
        val bubble = TextView(this).apply {
            text = question
            textSize = 15f
            setTextColor(white)
            setPadding(dp(14), dp(12), dp(14), dp(12))
            background = bg(Color.rgb(57, 25, 49), pink, 16f)
        }
        val lp = LinearLayout.LayoutParams(-1, -2); lp.topMargin = dp(8)
        messages.addView(bubble, lp)
        input.text.clear()
        val waiting = label("دميمو يفكر الآن...", 14f, Color.rgb(255, 160, 210))
        val answerLp = LinearLayout.LayoutParams(-1, -2)
        answerLp.topMargin = dp(8)
        messages.addView(waiting, answerLp)
        aiEngine.askAsync(question) { answer ->
            waiting.text = answer
            waiting.setTextColor(white)
            waiting.setPadding(dp(14), dp(12), dp(14), dp(12))
            waiting.background = bg(Color.rgb(25, 35, 31), Color.rgb(65, 145, 105), 16f)
        }
    }
}
