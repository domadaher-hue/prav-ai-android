package com.prav.ai.offline

import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Bundle
import android.view.Gravity
import android.view.inputmethod.EditorInfo
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import androidx.work.WorkManager
import androidx.work.WorkInfo

class MainActivity : AppCompatActivity() {
    private val pink = Color.rgb(255, 20, 147)
    private val white = Color.WHITE
    private val muted = Color.rgb(174, 166, 185)
    private val panel = Color.rgb(22, 19, 29)
    private lateinit var messages: LinearLayout
    private lateinit var input: EditText
    private lateinit var chatScroll: ScrollView
    private lateinit var modelStatus: TextView
    private lateinit var connectionStatus: TextView
    private lateinit var aiEngine: LocalAiEngine
    private lateinit var displayName: String
    private val prefs by lazy { getSharedPreferences("prav_chat", MODE_PRIVATE) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = Color.rgb(8, 7, 13)
        window.navigationBarColor = Color.rgb(8, 7, 13)
        window.decorView.layoutDirection = android.view.View.LAYOUT_DIRECTION_RTL
        displayName = intent.getStringExtra("user_name")
            ?: getSharedPreferences("prav_auth", MODE_PRIVATE).getString("user_name", null)
            ?: "ضيف"
        aiEngine = LocalAiEngine()
        buildApp()
        restoreConversation()
        observeModelDownload()
        aiEngine.loadAsync(this) { ready ->
            if (::modelStatus.isInitialized) modelStatus.text =
                if (ready) "● دميمو جاهز — يعمل دون إنترنت" else "النموذج المحلي غير محمّل"
        }
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun isOnline(): Boolean = runCatching {
        val manager = getSystemService(CONNECTIVITY_SERVICE) as ConnectivityManager
        val network = manager.activeNetwork ?: return@runCatching false
        val capabilities = manager.getNetworkCapabilities(network) ?: return@runCatching false
        capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }.getOrDefault(false)

    override fun onResume() {
        super.onResume()
        if (::connectionStatus.isInitialized) {
            val online = isOnline()
            connectionStatus.text = if (online) "● متصل" else "● دون اتصال"
            connectionStatus.setTextColor(if (online) Color.rgb(100, 220, 150) else Color.rgb(255, 174, 120))
        }
    }
    private fun bg(color: Int, stroke: Int = Color.TRANSPARENT, radius: Float = 18f) =
        GradientDrawable().apply {
            setColor(color)
            cornerRadius = dp(radius.toInt()).toFloat()
            if (stroke != Color.TRANSPARENT) setStroke(dp(1), stroke)
        }

    private fun text(value: String, size: Float, color: Int = white, bold: Boolean = false) =
        TextView(this).apply {
            text = value
            textSize = size
            setTextColor(color)
            if (bold) setTypeface(typeface, Typeface.BOLD)
            gravity = Gravity.CENTER_VERTICAL
        }

    private fun buildApp() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = android.view.View.LAYOUT_DIRECTION_LTR
            setBackgroundColor(Color.rgb(8, 7, 13))
        }

        // Slim navigation rail: the conversation remains the only main screen.
        val rail = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            setPadding(dp(6), dp(12), dp(6), dp(10))
            background = bg(Color.rgb(15, 13, 20), Color.rgb(48, 36, 52), 0f)
            layoutDirection = android.view.View.LAYOUT_DIRECTION_RTL
        }
        val brand = TextView(this).apply {
            text = "P"
            textSize = 25f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(white)
            gravity = Gravity.CENTER
            background = bg(pink, Color.rgb(255, 135, 202), 15f)
        }
        rail.addView(brand, LinearLayout.LayoutParams(dp(46), dp(46)))
        val newChat = railButton("＋", "محادثة جديدة") { clearConversation() }
        rail.addView(newChat, railLp())
        val history = railButton("◷", "المحادثات") {
            Toast.makeText(this, "المحادثة الحالية محفوظة على هذا الجهاز", Toast.LENGTH_SHORT).show()
        }
        rail.addView(history, railLp())
        val spacer = android.view.View(this)
        rail.addView(spacer, LinearLayout.LayoutParams(1, 0, 1f))
        val avatar = TextView(this).apply {
            text = displayName.trim().take(1).uppercase().ifBlank { "؟" }
            textSize = 17f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(white)
            gravity = Gravity.CENTER
            background = bg(Color.rgb(73, 40, 76), pink, 50f)
            contentDescription = "حساب $displayName"
        }
        rail.addView(avatar, LinearLayout.LayoutParams(dp(44), dp(44)))

        val main = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = android.view.View.LAYOUT_DIRECTION_RTL
            setPadding(dp(12), dp(10), dp(12), dp(10))
        }
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = bg(Color.rgb(20, 17, 27), Color.rgb(65, 46, 67), 18f)
            setPadding(dp(13), dp(5), dp(13), dp(5))
        }
        val titleBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        titleBox.addView(text("PRAV AI", 18f, white, true))
        titleBox.addView(text("مساعدك الذكي • دميمو", 10f, muted))
        header.addView(titleBox, LinearLayout.LayoutParams(0, dp(44), 1f))
        connectionStatus = text(if (isOnline()) "● متصل" else "● دون اتصال", 11f, if (isOnline()) Color.rgb(100, 220, 150) else Color.rgb(255, 174, 120), true)
        header.addView(connectionStatus)
        main.addView(header, LinearLayout.LayoutParams(-1, dp(56)))

        chatScroll = ScrollView(this).apply {
            isFillViewport = true
            clipToPadding = false
            setPadding(0, dp(8), 0, dp(8))
        }
        messages = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(3), dp(5), dp(3), dp(12))
        }
        chatScroll.addView(messages)
        main.addView(chatScroll, LinearLayout.LayoutParams(-1, 0, 1f))

        val composer = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = bg(Color.rgb(25, 21, 32), Color.rgb(112, 48, 91), 24f)
            setPadding(dp(8), dp(5), dp(8), dp(5))
        }
        input = EditText(this).apply {
            hint = "اوصف اللي عايز PRAV AI يعمله..."
            setHintTextColor(Color.rgb(145, 135, 153))
            setTextColor(white)
            textSize = 15f
            background = null
            setSingleLine(false)
            minLines = 1
            maxLines = 4
            imeOptions = EditorInfo.IME_ACTION_SEND
            gravity = Gravity.CENTER_VERTICAL or Gravity.RIGHT
            layoutDirection = android.view.View.LAYOUT_DIRECTION_RTL
            setPadding(dp(8), dp(7), dp(8), dp(7))
            setOnEditorActionListener { _, action, _ ->
                if (action == EditorInfo.IME_ACTION_SEND) { sendMessage(); true } else false
            }
        }
        composer.addView(input, LinearLayout.LayoutParams(0, dp(48), 1f))
        val send = TextView(this).apply {
            text = "↑"
            textSize = 25f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(white)
            gravity = Gravity.CENTER
            background = bg(pink, Color.rgb(255, 130, 195), 17f)
            contentDescription = "إرسال الرسالة"
            setOnClickListener { sendMessage() }
        }
        composer.addView(send, LinearLayout.LayoutParams(dp(46), dp(44)))
        main.addView(composer, LinearLayout.LayoutParams(-1, dp(58)))
        main.addView(text("قد يختلف توفر بعض الأدوات حسب اتصال الإنترنت والنموذج المثبّت.", 9f, Color.rgb(125, 117, 134)).apply {
            gravity = Gravity.CENTER
            setPadding(0, dp(5), 0, 0)
        })

        root.addView(rail, LinearLayout.LayoutParams(dp(62), -1))
        root.addView(main, LinearLayout.LayoutParams(0, -1, 1f))
        setContentView(root)
        showWelcome()
    }

    private fun railLp() = LinearLayout.LayoutParams(dp(46), dp(48)).apply {
        topMargin = dp(10)
    }

    private fun railButton(symbol: String, description: String, action: () -> Unit) =
        TextView(this).apply {
            text = symbol
            textSize = 23f
            setTextColor(muted)
            gravity = Gravity.CENTER
            background = bg(Color.rgb(27, 23, 34), Color.rgb(65, 48, 68), 15f)
            contentDescription = description
            setOnClickListener { action() }
        }

    private fun showWelcome() {
        messages.removeAllViews()
        val welcome = LinearLayout(this).apply {
            tag = "welcome"
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(10), dp(20), dp(10), dp(12))
        }
        val logo = ImageView(this).apply {
            setImageResource(com.prav.ai.offline.R.drawable.prav_launcher)
            scaleType = ImageView.ScaleType.FIT_CENTER
            contentDescription = "شعار PRAV AI"
        }
        welcome.addView(logo, LinearLayout.LayoutParams(dp(94), dp(94)))
        welcome.addView(text("أهلاً $displayName 👋", 23f, white, true).apply { gravity = Gravity.CENTER })
        welcome.addView(text("أنا دميمو، احكيلي عايز تعمل إيه؟", 15f, muted).apply {
            gravity = Gravity.CENTER
            setPadding(0, dp(7), 0, dp(14))
        })
        modelStatus = text("جاري فحص النموذج المحلي...", 11f, muted, true).apply {
            gravity = Gravity.CENTER
            background = bg(Color.rgb(23, 28, 25), Color.rgb(56, 91, 69), 14f)
            setPadding(dp(12), dp(9), dp(12), dp(9))
        }
        welcome.addView(modelStatus, LinearLayout.LayoutParams(-2, dp(38)))
        val suggestions = listOf(
            "📚  اشرحلي درس بطريقة سهلة",
            "🧮  ساعدني أحل مسألة",
            "🌍  ترجملي نص",
            "🎨  عايز أعمل صورة"
        )
        suggestions.forEach { suggestion ->
            val chip = TextView(this).apply {
                text = suggestion
                textSize = 13f
                setTextColor(white)
                gravity = Gravity.CENTER
                background = bg(Color.rgb(26, 22, 33), Color.rgb(78, 48, 76), 16f)
                setPadding(dp(12), dp(11), dp(12), dp(11))
                setOnClickListener { input.setText(suggestion.substringAfter("  ")); input.setSelection(input.text.length); input.requestFocus() }
            }
            val lp = LinearLayout.LayoutParams(-1, -2)
            lp.topMargin = dp(7)
            welcome.addView(chip, lp)
        }
        val download = TextView(this).apply {
            text = "تنزيل نموذج العمل دون إنترنت • نحو 491 MB"
            textSize = 11f
            setTextColor(Color.rgb(255, 174, 216))
            gravity = Gravity.CENTER
            setPadding(dp(8), dp(13), dp(8), dp(8))
            setOnClickListener {
                ModelDownloadWorker.enqueue(this@MainActivity, BuildConfig.MODEL_URL, BuildConfig.MODEL_SHA256)
                modelStatus.text = "بدأ تنزيل النموذج — سيستمر في الخلفية"
            }
        }
        welcome.addView(download, LinearLayout.LayoutParams(-1, -2))
        messages.addView(welcome, LinearLayout.LayoutParams(-1, -2))
    }

    private fun addBubble(value: String, user: Boolean, save: Boolean = true): TextView {
        val bubble = TextView(this).apply {
            text = value
            textSize = 15f
            setTextColor(white)
            gravity = Gravity.RIGHT
            setPadding(dp(14), dp(12), dp(14), dp(12))
            background = if (user) bg(Color.rgb(62, 25, 51), Color.rgb(151, 48, 111), 17f)
                else bg(Color.rgb(25, 31, 29), Color.rgb(59, 104, 78), 17f)
        }
        val lp = LinearLayout.LayoutParams(if (user) -2 else -1, -2)
        lp.gravity = if (user) Gravity.LEFT else Gravity.RIGHT
        lp.topMargin = dp(8)
        messages.addView(bubble, lp)
        if (save) saveConversation()
        chatScroll.post { chatScroll.fullScroll(ScrollView.FOCUS_DOWN) }
        return bubble
    }

    private fun sendMessage() {
        val question = input.text.toString().trim()
        if (question.isEmpty()) return
        if (messages.childCount == 1 && messages.getChildAt(0).tag == "welcome") messages.removeAllViews()
        addBubble(question, true)
        input.text.clear()
        val waiting = addBubble("دميمو بيفكر...", false, false)
        aiEngine.askAsync(question) { answer ->
            waiting.text = answer
            saveConversation()
            chatScroll.post { chatScroll.fullScroll(ScrollView.FOCUS_DOWN) }
        }
    }

    private fun clearConversation() {
        prefs.edit().remove("conversation").apply()
        showWelcome()
        Toast.makeText(this, "بدأت محادثة جديدة", Toast.LENGTH_SHORT).show()
    }

    private fun saveConversation() {
        val lines = (0 until messages.childCount).mapNotNull { i ->
            val v = messages.getChildAt(i) as? TextView ?: return@mapNotNull null
            val s = v.text?.toString()?.trim().orEmpty()
            if (s.isBlank() || s == "دميمو بيفكر...") null else s
        }
        prefs.edit().putString("conversation", lines.takeLast(50).joinToString("\n---\n")).apply()
    }

    private fun restoreConversation() {
        val saved = prefs.getString("conversation", null) ?: return
        if (saved.isBlank()) return
        messages.removeAllViews()
        saved.split("\n---\n").takeLast(50).forEachIndexed { index, line ->
            addBubble(line, index % 2 == 0, false)
        }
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
                                if (ready) "● دميمو جاهز للعمل دون إنترنت" else "تعذّر تحميل النموذج"
                        }
                    }
                    WorkInfo.State.FAILED -> if (::modelStatus.isInitialized) modelStatus.text = "فشل التنزيل — حاول مرة أخرى"
                    else -> Unit
                }
            }
    }

    override fun onDestroy() {
        if (::aiEngine.isInitialized) aiEngine.close()
        super.onDestroy()
    }
}