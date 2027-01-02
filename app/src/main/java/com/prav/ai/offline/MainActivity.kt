package com.prav.ai.offline

import android.graphics.Color
import android.graphics.BitmapFactory
import android.util.Base64
import android.provider.OpenableColumns
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.content.Intent
import android.speech.RecognizerIntent
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.view.Gravity
import android.view.inputmethod.EditorInfo
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import androidx.work.WorkManager
import androidx.work.WorkInfo
import org.json.JSONObject
import org.json.JSONArray
import java.net.HttpURLConnection
import java.net.URL
import java.io.OutputStreamWriter
import java.io.ByteArrayOutputStream
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import java.util.concurrent.Executors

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
    private val authPrefs by lazy { getSharedPreferences("prav_auth", MODE_PRIVATE) }
    private val apiExecutor = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())
    private val apiBase = "https://prav-ai-api-new.domadaher.workers.dev"
    private var registerMode = false
    private var proActive = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = Color.rgb(8, 7, 13)
        window.navigationBarColor = Color.rgb(8, 7, 13)
        window.decorView.layoutDirection = android.view.View.LAYOUT_DIRECTION_RTL
        displayName = intent.getStringExtra("user_name") ?: authPrefs.getString("user_name", null) ?: "ضيف"
        aiEngine = LocalAiEngine()
        val token = authPrefs.getString("token", null)
        if (!token.isNullOrBlank()) verifySession(token) else showAuthScreen()
    }



    private fun startVoiceInput() {
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ar-EG")
            putExtra(RecognizerIntent.EXTRA_PROMPT, "اتكلم ودميمو هيكتب كلامك")
        }
        try { startActivityForResult(intent, 7101) }
        catch (_: Exception) { Toast.makeText(this, "الإملاء الصوتي غير متاح على الجهاز حالياً", Toast.LENGTH_LONG).show() }
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == 7101 && resultCode == RESULT_OK) {
            val spoken = data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
            if (!spoken.isNullOrBlank()) {
                val existing = input.text.toString()
                input.setText(if (existing.isBlank()) spoken else "$existing $spoken")
                input.setSelection(input.text.length)
            }
        } else if (requestCode == 7102 && resultCode == RESULT_OK) {
            data?.data?.let { uri -> runCatching { writeConversationPdf(uri) }
                .onFailure { Toast.makeText(this, "تعذر حفظ ملف PDF: " + (it.localizedMessage ?: "خطأ"), Toast.LENGTH_LONG).show() } }
        } else if (requestCode == 7103 && resultCode == RESULT_OK) {
            data?.data?.let { uri -> analyzePickedFile(uri) }
        } else if (requestCode == 7104 && resultCode == RESULT_OK) {
            data?.data?.let { uri -> uploadPaymentProof(uri) }
        }
    }

    private fun createConversationPdf() {
        val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "application/pdf"
            putExtra(Intent.EXTRA_TITLE, "PRAV-AI-Conversation.pdf")
        }
        startActivityForResult(intent, 7102)
    }

    private fun writeConversationPdf(uri: android.net.Uri) {
        val pdf = PdfDocument()
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 13f; color = Color.BLACK }
        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 20f; color = Color.rgb(190, 20, 120); typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD) }
        var pageNumber = 1
        var page = pdf.startPage(PdfDocument.PageInfo.Builder(595, 842, pageNumber).create())
        var canvas = page.canvas
        canvas.drawText("PRAV AI - Damimo Conversation", 36f, 48f, titlePaint)
        var y = 82f
        val content = (0 until messages.childCount).mapNotNull { index ->
            (messages.getChildAt(index) as? TextView)?.text?.toString()?.takeIf { it.isNotBlank() && it != "دميمو بيفكر..." }
        }
        content.forEach { line ->
            val words = line.split(Regex("\\s+"))
            var current = ""
            val wrapped = mutableListOf<String>()
            words.forEach { word ->
                val candidate = if (current.isEmpty()) word else "$current $word"
                if (paint.measureText(candidate) > 510f && current.isNotEmpty()) { wrapped.add(current); current = word }
                else current = candidate
            }
            if (current.isNotEmpty()) wrapped.add(current)
            wrapped.forEach { segment ->
                if (y > 790f) {
                    pdf.finishPage(page)
                    pageNumber++
                    page = pdf.startPage(PdfDocument.PageInfo.Builder(595, 842, pageNumber).create())
                    canvas = page.canvas
                    y = 55f
                }
                canvas.drawText(segment, 559f - paint.measureText(segment), y, paint)
                y += 21f
            }
            y += 10f
        }
        pdf.finishPage(page)
        contentResolver.openOutputStream(uri)?.use { pdf.writeTo(it) } ?: throw IllegalStateException("تعذر فتح الملف للحفظ")
        pdf.close()
        Toast.makeText(this, "تم حفظ المحادثة بصيغة PDF", Toast.LENGTH_LONG).show()
    }

    private fun apiRequest(path: String, body: JSONObject?, token: String? = null): JSONObject {
        val connection = (URL(apiBase + path).openConnection() as HttpURLConnection).apply {
            requestMethod = if (body == null) "GET" else "POST"
            connectTimeout = 15000
            readTimeout = 45000
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
            if (!token.isNullOrBlank()) setRequestProperty("Authorization", "Bearer $token")
            if (body != null) doOutput = true
        }
        try {
            if (body != null) OutputStreamWriter(connection.outputStream, Charsets.UTF_8).use { it.write(body.toString()) }
            val stream = if (connection.responseCode in 200..299) connection.inputStream else connection.errorStream
            val raw = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            val json = runCatching { JSONObject(raw) }.getOrElse { JSONObject().put("message", raw) }
            if (connection.responseCode !in 200..299) throw IllegalStateException(json.optString("error", json.optString("message", "تعذر إتمام الطلب")))
            return json
        } finally { connection.disconnect() }
    }

    private fun verifySession(token: String) {
        apiExecutor.execute {
            val result = runCatching { apiRequest("/auth/me", null, token) }
            mainHandler.post {
                val data = result.getOrNull()
                if (data == null) {
                    authPrefs.edit().remove("token").apply()
                    showAuthScreen()
                } else {
                    val user = data.optJSONObject("user") ?: data
                    displayName = user.optString("name", "ضيف")
                    authPrefs.edit().putString("user_name", displayName).apply()
                    enterApp()
                }
            }
        }
    }

    private fun enterApp() {
        buildApp()
        restoreConversation()
        observeModelDownload()
        val localModel = LocalAiEngine.getModelFile(this)
        if (!localModel.isFile || localModel.length() == 0L) {
            ModelDownloadWorker.enqueue(this, BuildConfig.MODEL_URL, BuildConfig.MODEL_SHA256)
            modelStatus.text = "جاري تنزيل نموذج دميمو لأول مرة — التنزيل مستمر في الخلفية"
        } else {
            aiEngine.loadAsync(this) { ready ->
                if (::modelStatus.isInitialized) modelStatus.text =
                    if (ready) "● دميمو جاهز — يعمل دون إنترنت" else "تعذّر تشغيل النموذج المحلي"
            }
        }
    }

    private fun showAuthScreen() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(24), dp(24), dp(24), dp(24))
            setBackgroundColor(Color.rgb(8, 7, 13))
            layoutDirection = android.view.View.LAYOUT_DIRECTION_RTL
        }
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(22), dp(20), dp(22))
            background = bg(Color.rgb(24, 18, 31), Color.rgb(139, 57, 111), 25f)
        }
        card.addView(text("PRAV AI", 27f, pink, true).apply { gravity = Gravity.CENTER })
        card.addView(text("سجّل دخولك عشان تبدأ مع دميمو", 14f, muted).apply { gravity = Gravity.CENTER; setPadding(0, dp(8), 0, dp(18)) })
        val name = EditText(this).apply { hint = "الاسم بالكامل"; setTextColor(white); setHintTextColor(muted); background = bg(Color.rgb(12,10,17), Color.rgb(75,55,78)); setPadding(dp(12), dp(12), dp(12), dp(12)) }
        val phone = EditText(this).apply { hint = "رقم الهاتف"; inputType = android.text.InputType.TYPE_CLASS_PHONE; setTextColor(white); setHintTextColor(muted); background = bg(Color.rgb(12,10,17), Color.rgb(75,55,78)); setPadding(dp(12), dp(12), dp(12), dp(12)) }
        val password = EditText(this).apply { hint = "كلمة المرور"; inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD; setTextColor(white); setHintTextColor(muted); background = bg(Color.rgb(12,10,17), Color.rgb(75,55,78)); setPadding(dp(12), dp(12), dp(12), dp(12)) }
        val message = text("", 12f, Color.rgb(255,150,190)).apply { gravity = Gravity.CENTER; setPadding(0, dp(8), 0, dp(8)) }
        val submit = TextView(this).apply { text = "تسجيل الدخول"; gravity = Gravity.CENTER; setTextColor(white); textSize = 16f; background = bg(pink, Color.rgb(255,140,200), 15f); setPadding(dp(12), dp(14), dp(12), dp(14)) }
        val switch = TextView(this).apply { text = "ليس لديك حساب؟ إنشاء حساب"; gravity = Gravity.CENTER; setTextColor(Color.rgb(255,160,210)); setPadding(0, dp(15), 0, dp(5)) }
        fun refreshMode() {
            name.visibility = if (registerMode) android.view.View.VISIBLE else android.view.View.GONE
            submit.text = if (registerMode) "إنشاء الحساب" else "تسجيل الدخول"
            switch.text = if (registerMode) "لديك حساب بالفعل؟ تسجيل الدخول" else "ليس لديك حساب؟ إنشاء حساب"
        }
        card.addView(name, LinearLayout.LayoutParams(-1, dp(50)).apply { bottomMargin = dp(10) })
        card.addView(phone, LinearLayout.LayoutParams(-1, dp(50)).apply { bottomMargin = dp(10) })
        card.addView(password, LinearLayout.LayoutParams(-1, dp(50)))
        card.addView(message)
        card.addView(submit, LinearLayout.LayoutParams(-1, dp(50)))
        card.addView(switch)
        switch.setOnClickListener { registerMode = !registerMode; refreshMode(); message.text = "" }
        submit.setOnClickListener {
            val p = phone.text.toString().trim()
            val pass = password.text.toString()
            val n = name.text.toString().trim()
            if (p.isBlank() || pass.isBlank() || (registerMode && n.isBlank())) { message.text = "اكتب البيانات المطلوبة أولاً."; return@setOnClickListener }
            submit.isEnabled = false
            message.text = "جارٍ الاتصال بالخادم..."
            apiExecutor.execute {
                val result = runCatching {
                    val body = JSONObject().put("phone", p).put("password", pass)
                    if (registerMode) body.put("name", n)
                    apiRequest(if (registerMode) "/auth/register" else "/auth/login", body)
                }
                mainHandler.post {
                    submit.isEnabled = true
                    val data = result.getOrNull()
                    val token = data?.optString("token").orEmpty()
                    if (data == null || token.isBlank()) {
                        message.text = result.exceptionOrNull()?.message ?: "لم يصل رمز الدخول من الخادم."
                    } else {
                        val user = data.optJSONObject("user") ?: JSONObject()
                        displayName = user.optString("name", n.ifBlank { p })
                        authPrefs.edit().putString("token", token).putString("user_name", displayName).apply()
                        enterApp()
                    }
                }
            }
        }
        refreshMode()
        root.addView(card, LinearLayout.LayoutParams(-1, -2))
        setContentView(root)
    }

    private fun logout() {
        val token = authPrefs.getString("token", null)
        apiExecutor.execute { runCatching { apiRequest("/auth/logout", JSONObject(), token) } }
        authPrefs.edit().clear().apply()
        showAuthScreen()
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
        val history = railButton("☷", "سجل المحادثات") { showHistory() }
        rail.addView(history, railLp())
        val exportPdf = railButton("PDF", "تصدير المحادثة PDF") { createConversationPdf() }
        rail.addView(exportPdf, railLp())
        rail.addView(railButton("📎", "تحليل ملف PDF أو نص") { chooseFileForAnalysis() }, railLp())
        rail.addView(railButton("PRO", "اشتراك دميمو PRO") { showProCenter() }, railLp())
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
        avatar.setOnClickListener {
            android.app.AlertDialog.Builder(this).setTitle(displayName)
                .setItems(arrayOf("تسجيل الخروج", "إلغاء")) { _, which -> if (which == 0) logout() }.show()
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
            background = GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, intArrayOf(Color.rgb(39, 25, 48), Color.rgb(17, 22, 37))).apply { cornerRadius = dp(18).toFloat(); setStroke(dp(1), Color.rgb(83, 58, 99)) }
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
            background = GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, intArrayOf(Color.rgb(35, 25, 45), Color.rgb(18, 22, 36))).apply { cornerRadius = dp(25).toFloat(); setStroke(dp(1), Color.rgb(143, 66, 122)) }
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
        val mic = TextView(this).apply {
            text = "🎙"; textSize = 18f; setTextColor(white); gravity = Gravity.CENTER
            background = bg(Color.rgb(53, 37, 60), Color.rgb(112, 75, 117), 15f)
            contentDescription = "إملاء صوتي"
            setOnClickListener { startVoiceInput() }
        }
        composer.addView(mic, LinearLayout.LayoutParams(dp(42), dp(42)).apply { marginEnd = dp(6) })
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
            setPadding(dp(12), dp(12), dp(12), dp(14))
        }
        val hero = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(14), dp(18), dp(14), dp(18))
            background = GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                intArrayOf(Color.rgb(47, 20, 53), Color.rgb(20, 17, 34), Color.rgb(12, 21, 37))
            ).apply { cornerRadius = dp(28).toFloat(); setStroke(dp(1), Color.rgb(112, 72, 130)) }
        }
        val logo = ImageView(this).apply {
            setImageResource(com.prav.ai.offline.R.drawable.prav_launcher)
            scaleType = ImageView.ScaleType.FIT_CENTER
            contentDescription = "شعار دميمو ثلاثي الأبعاد"
            elevation = dp(12).toFloat()
        }
        hero.addView(logo, LinearLayout.LayoutParams(dp(124), dp(124)))
        hero.addView(text("PRAV AI", 14f, Color.rgb(255, 145, 211), true).apply {
            gravity = Gravity.CENTER
            letterSpacing = .22f
            setPadding(0, dp(3), 0, dp(4))
        })
        hero.addView(text("أهلاً $displayName 👋", 24f, white, true).apply { gravity = Gravity.CENTER })
        hero.addView(text("أنا دميمو، معلمك الذكي ✨", 17f, Color.rgb(226, 204, 241), true).apply {
            gravity = Gravity.CENTER
            setPadding(0, dp(6), 0, dp(3))
        })
        hero.addView(text("اسألني أو اختار أداة وهنبدأ فوراً", 12f, muted).apply { gravity = Gravity.CENTER })
        welcome.addView(hero, LinearLayout.LayoutParams(-1, -2))
        modelStatus = text("جاري فحص النموذج المحلي...", 11f, muted, true).apply {
            gravity = Gravity.CENTER
            background = bg(Color.rgb(23, 28, 25), Color.rgb(56, 91, 69), 14f)
            setPadding(dp(12), dp(9), dp(12), dp(9))
        }
        welcome.addView(modelStatus, LinearLayout.LayoutParams(-2, dp(38)).apply { topMargin = dp(12) })
        val tools = listOf(
            "📚" to "شرح الدروس",
            "🧮" to "حل المسائل",
            "🌍" to "الترجمة",
            "🎨" to "إنشاء الصور",
            "📄" to "تحليل الملفات",
            "💡" to "اسأل دميمو"
        )
        tools.chunked(2).forEach { rowItems ->
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            rowItems.forEachIndexed { itemIndex, pair ->
                val (icon, label) = pair
                val chip = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER
                    setPadding(dp(8), dp(12), dp(8), dp(12))
                    background = GradientDrawable(
                        GradientDrawable.Orientation.TL_BR,
                        intArrayOf(Color.rgb(37, 25, 48), Color.rgb(20, 22, 38))
                    ).apply { cornerRadius = dp(19).toFloat(); setStroke(dp(1), Color.rgb(91, 57, 104)) }
                    isClickable = true
                    isFocusable = true
                }
                chip.addView(text(icon, 25f, Color.rgb(255, 164, 220), true).apply { gravity = Gravity.CENTER })
                chip.addView(text(label, 12f, white, true).apply { gravity = Gravity.CENTER; setPadding(0, dp(5), 0, 0) })
                chip.setOnClickListener {
                    val prompt = when (label) {
                        "شرح الدروس" -> "اشرحلي درس بطريقة سهلة وبالتفصيل"
                        "حل المسائل" -> "ساعدني أحل مسألة خطوة بخطوة"
                        "الترجمة" -> "ترجملي النص التالي"
                        "إنشاء الصور" -> "عايز أعمل صورة: "
                        "تحليل الملفات" -> { chooseFileForAnalysis(); return@setOnClickListener }
                        else -> ""
                    }
                    input.setText(prompt); input.setSelection(input.text.length); input.requestFocus()
                }
                val lp = LinearLayout.LayoutParams(0, dp(88), 1f).apply {
                    if (itemIndex > 0) marginStart = dp(7)
                }
                row.addView(chip, lp)
            }
            val rowLp = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) }
            welcome.addView(row, rowLp)
        }
        val proInfo = TextView(this).apply {
            text = "✨ دميمو PRO • إنشاء الصور • 50 جنيه / شهر"
            textSize = 12f
            setTextColor(Color.rgb(255, 174, 216))
            gravity = Gravity.CENTER
            setPadding(dp(8), dp(12), dp(8), dp(8))
            setOnClickListener { showProCenter() }
        }
        welcome.addView(proInfo, LinearLayout.LayoutParams(-1, -2))
        val download = TextView(this).apply {
            text = "تنزيل نموذج المحادثة المحلي Qwen3 • نحو 1.07 GB"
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
                else bg(Color.rgb(25, 23, 39), Color.rgb(103, 75, 130), 17f)
        }
        val lp = LinearLayout.LayoutParams(if (user) -2 else -1, -2)
        lp.gravity = if (user) Gravity.LEFT else Gravity.RIGHT
        lp.topMargin = dp(8)
        messages.addView(bubble, lp)
        if (save) saveConversation()
        chatScroll.post { chatScroll.fullScroll(ScrollView.FOCUS_DOWN) }
        return bubble
    }


    private fun chooseFileForAnalysis() {
        val intent = Intent(Intent.ACTION_GET_CONTENT).apply {
            type = "*/*"
            putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("application/pdf","text/plain","text/markdown","text/csv"))
            addCategory(Intent.CATEGORY_OPENABLE)
        }
        startActivityForResult(Intent.createChooser(intent,"اختار ملف PDF أو نص"),7103)
    }

    private fun choosePaymentProof() {
        val intent = Intent(Intent.ACTION_GET_CONTENT).apply { type="image/*"; addCategory(Intent.CATEGORY_OPENABLE) }
        startActivityForResult(Intent.createChooser(intent,"اختار صورة إيصال التحويل"),7104)
    }

    private fun showProCenter() {
        val token=authPrefs.getString("token",null)
        apiExecutor.execute {
            val status=runCatching { apiRequest("/api/account/subscription",null,token) }.getOrNull()
            mainHandler.post {
                proActive=status?.optBoolean("isPro",false)==true
                val expiry=status?.optString("expiresAt").orEmpty()
                val msg=if(proActive) "اشتراكك نشط حتى $expiry." else "اشترك في دميمو PRO مقابل 50 جنيهًا شهريًا.\nحوّل المبلغ إلى 01069323268 ثم ارفع صورة إثبات التحويل.\nلن يتفعل الاشتراك إلا بعد مراجعة المالك."
                android.app.AlertDialog.Builder(this).setTitle(if(proActive) "دميمو PRO — نشط ✨" else "دميمو PRO")
                    .setMessage(msg).setPositiveButton(if(proActive) "تمام" else "رفع إثبات التحويل") { _,_ -> if(!proActive) choosePaymentProof() }
                    .setNegativeButton("إغلاق",null).show()
            }
        }
    }

    private fun uploadPaymentProof(uri: android.net.Uri) {
        val token=authPrefs.getString("token",null)
        apiExecutor.execute {
            val result=runCatching {
                val bitmap=contentResolver.openInputStream(uri).use { BitmapFactory.decodeStream(it) } ?: throw IllegalStateException("تعذر قراءة الصورة.")
                val scaled=if(bitmap.width>1400 || bitmap.height>1400) { val ratio=minOf(1400f/bitmap.width,1400f/bitmap.height); android.graphics.Bitmap.createScaledBitmap(bitmap,(bitmap.width*ratio).toInt(),(bitmap.height*ratio).toInt(),true) } else bitmap
                val output=ByteArrayOutputStream(); scaled.compress(android.graphics.Bitmap.CompressFormat.JPEG,78,output)
                val encoded=Base64.encodeToString(output.toByteArray(),Base64.NO_WRAP)
                apiRequest("/api/subscription/proof",JSONObject().put("imageData","data:image/jpeg;base64,$encoded").put("contentType","image/jpeg"),token)
            }
            mainHandler.post { Toast.makeText(this,result.fold({"تم إرسال إثبات الدفع للمراجعة."},{it.message ?: "تعذر رفع الإثبات."}),Toast.LENGTH_LONG).show() }
        }
    }

    private fun analyzePickedFile(uri: android.net.Uri) {
        val token=authPrefs.getString("token",null)
        val fileName=contentResolver.query(uri,null,null,null,null)?.use { cur -> val i=cur.getColumnIndex(OpenableColumns.DISPLAY_NAME); if(i>=0 && cur.moveToFirst()) cur.getString(i) else "ملف" } ?: "ملف"
        val waiting=addBubble("جارٍ قراءة وتحليل $fileName ...",false,false)
        apiExecutor.execute {
            val result=runCatching {
                val extracted=contentResolver.openInputStream(uri).use { stream ->
                    if(fileName.endsWith(".pdf",true)) { PDFBoxResourceLoader.init(applicationContext); PDDocument.load(stream).use { PDFTextStripper().getText(it) } }
                    else stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: ""
                }
                if(extracted.isBlank()) throw IllegalStateException("الملف لا يحتوي على نص قابل للقراءة.")
                apiRequest("/api/ai/analyze",JSONObject().put("fileName",fileName).put("text",extracted.take(18000)),token).optString("reply")
            }
            mainHandler.post { waiting.text=result.getOrNull() ?: (result.exceptionOrNull()?.message ?: "تعذر تحليل الملف."); saveConversation(); chatScroll.post { chatScroll.fullScroll(ScrollView.FOCUS_DOWN) } }
        }
    }

    private fun addGeneratedImage(dataUrl: String, explanation: String) {
        val encoded = dataUrl.substringAfter("base64,", "")
        val bytes = runCatching { Base64.decode(encoded, Base64.DEFAULT) }.getOrNull() ?: return
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = bg(Color.rgb(25, 23, 39), Color.rgb(103, 75, 130), 18f)
            setPadding(dp(10), dp(10), dp(10), dp(10))
        }
        val imageData = if (dataUrl.startsWith("data:image/svg+xml", true)) {
            val svg = runCatching { String(bytes, Charsets.UTF_8) }.getOrNull().orEmpty()
            android.webkit.WebView(this).apply {
                setBackgroundColor(Color.TRANSPARENT)
                settings.javaScriptEnabled = false
                loadDataWithBaseURL(null, svg, "image/svg+xml", "UTF-8", null)
            }
        } else {
            val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return
            ImageView(this).apply {
                setImageBitmap(bitmap)
                adjustViewBounds = true
                scaleType = ImageView.ScaleType.FIT_CENTER
            }
        }
        card.addView(imageData, LinearLayout.LayoutParams(-1, dp(310)))
        if (explanation.isNotBlank()) {
            card.addView(text(explanation, 13f, white).apply {
                setPadding(dp(6), dp(10), dp(6), dp(6))
                gravity = Gravity.RIGHT
            })
        }
        val lp = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) }
        messages.addView(card, lp)
        saveConversation()
        chatScroll.post { chatScroll.fullScroll(ScrollView.FOCUS_DOWN) }
    }

    private fun sendMessage() {
        val question = input.text.toString().trim()
        if (question.isEmpty()) return
        if (messages.childCount == 1 && messages.getChildAt(0).tag == "welcome") messages.removeAllViews()
        addBubble(question, true)
        input.text.clear()
        val waiting = addBubble("دميمو بيفكر...", false, false)

        val imageRequest = question.startsWith("عايز أعمل صورة:") ||
            Regex("(?i)(ارسم|ارسمي|ارسملي|ارسم\\\\s+لي|اعمل\\\\s+صورة|اعمللي\\\\s+صورة|صمم\\\\s+صورة|أنشئ\\\\s+صورة|انشئ\\\\s+صورة|generate\\\\s+(an?\\\\s+)?image|draw\\\\s+)").containsMatchIn(question)
        if (imageRequest) {
            val token = authPrefs.getString("token", null)
            val imagePrompt = question.removePrefix("عايز أعمل صورة:").trim()
            apiExecutor.execute {
                val result = runCatching {
                    apiRequest(
                        "/api/ai/image",
                        JSONObject().put("prompt", imagePrompt),
                        token
                    )
                }
                mainHandler.post {
                    val response = result.getOrNull()
                    val imageData = response?.optString("imageData").orEmpty()
                    if (imageData.isBlank()) {
                        waiting.text = result.exceptionOrNull()?.message ?: "تعذر إنشاء الصورة."
                    } else {
                        waiting.text = response?.optString("text").orEmpty().ifBlank { "تم إنشاء الرسم التعليمي." }
                        addGeneratedImage(imageData, waiting.text.toString())
                    }
                    saveConversation()
                    chatScroll.post { chatScroll.fullScroll(ScrollView.FOCUS_DOWN) }
                }
            }
        } else {
                        waiting.text = "تم إنشاء الصورة ✨"
                        showGeneratedImage(imageData)
                    }
                    saveConversation()
                    chatScroll.post { chatScroll.fullScroll(ScrollView.FOCUS_DOWN) }
                }
            }
        } else {
            // Ordinary chat runs entirely on the downloaded local model: no API quota and works offline.
            aiEngine.askAsync(question) { answer ->
                waiting.text = answer
                saveConversation()
                chatScroll.post { chatScroll.fullScroll(ScrollView.FOCUS_DOWN) }
            }
        }
    }

    private fun clearConversation() {
        val current = prefs.getString("conversation", "").orEmpty()
        if (current.isNotBlank()) {
            val history = runCatching { JSONArray(prefs.getString("history", "[]")) }.getOrElse { JSONArray() }
            val entry = JSONObject().put("title", current.lineSequence().firstOrNull().orEmpty().take(48))
                .put("content", current).put("time", System.currentTimeMillis())
            history.put(entry)
            val trimmed = JSONArray()
            for (i in (history.length() - 20).coerceAtLeast(0) until history.length()) trimmed.put(history.getJSONObject(i))
            prefs.edit().putString("history", trimmed.toString()).remove("conversation").apply()
        } else {
            prefs.edit().remove("conversation").apply()
        }
        showWelcome()
        Toast.makeText(this, "بدأت محادثة جديدة", Toast.LENGTH_SHORT).show()
    }

    private fun showHistory() {
        val history = runCatching { JSONArray(prefs.getString("history", "[]")) }.getOrElse { JSONArray() }
        if (history.length() == 0) {
            android.app.AlertDialog.Builder(this).setTitle("سجل المحادثات")
                .setMessage("لسه مفيش محادثات محفوظة. اضغط محادثة جديدة بعد ما تخلص كلامك عشان تتحفظ هنا.")
                .setPositiveButton("تمام", null).show()
            return
        }
        val entries = (0 until history.length()).map { history.getJSONObject(history.length() - 1 - it) }
        val labels = entries.mapIndexed { index, item ->
            "${index + 1}. ${item.optString("title", "محادثة سابقة")}"
        }.toTypedArray()
        android.app.AlertDialog.Builder(this).setTitle("محادثاتك السابقة")
            .setItems(labels) { _, which ->
                val content = entries[which].optString("content")
                prefs.edit().putString("conversation", content).apply()
                restoreConversation()
                Toast.makeText(this, "تم فتح المحادثة المحفوظة", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("إغلاق", null).show()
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