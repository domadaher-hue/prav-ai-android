package com.prav.ai.offline

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.LinearGradient
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.Bitmap
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.speech.RecognizerIntent
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.widget.*
import android.app.AlertDialog
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.io.OutputStreamWriter
import android.graphics.BitmapFactory
import android.util.Base64
import android.net.Uri
import android.provider.MediaStore
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.concurrent.thread
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.WindowCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.work.WorkInfo
import androidx.work.WorkManager
import java.util.Locale

class MainActivity : AppCompatActivity() {
    private val bg = Color.rgb(7, 7, 13)
    private val panel = Color.rgb(22, 20, 34)
    private val pink = Color.rgb(255, 35, 150)
    private val purple = Color.rgb(145, 85, 255)
    private val blue = Color.rgb(65, 120, 255)
    private val engine by lazy { LocalAiEngine() }
    private lateinit var messages: LinearLayout
    private lateinit var scroll: ScrollView
    private lateinit var input: EditText
    private lateinit var status: TextView
    private lateinit var download: TextView
    private lateinit var send: TextView
    private var loading = false
    @Volatile private var modelValidationRunning = false
    @Volatile private var modelVerified = false
    private val apiBase = "https://prav-ai-api-new.domadaher.workers.dev"
    private val prefs by lazy { getSharedPreferences("prav_account", MODE_PRIVATE) }
    private fun token() = prefs.getString("token", "") ?: ""
    private var isOwner = false
    private val bottomNavButtons = mutableListOf<TextView>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        try {
            WindowCompat.setDecorFitsSystemWindows(window, false)
            window.statusBarColor = bg
            window.navigationBarColor = bg
            window.decorView.systemUiVisibility = 0
            window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
            buildNativeScreen()
            if (token().isBlank()) showAccountDialog() else { refreshSubscription(); checkOwner() }
            observeDownload()
        } catch (error: Throwable) {
            android.util.Log.e("PRAV_AI_STARTUP", "Startup failed", error)
            showStartupError(error)
        }
    }

    private fun buildNativeScreen() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(bg)
            setPadding(dp(16), dp(10), dp(16), dp(12))
        }
        ViewCompat.setOnApplyWindowInsetsListener(root) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            view.setPadding(dp(16) + bars.left, dp(10) + bars.top,
                dp(16) + bars.right, dp(12) + bars.bottom)
            insets
        }
        val header = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val logo = TextView(this).apply {
            text = "P"; textSize = 26f; typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER; setTextColor(Color.WHITE)
            background = gradient(GradientDrawable.Orientation.TL_BR, 17)
        }
        header.addView(logo, LinearLayout.LayoutParams(dp(48), dp(48)))
        val brand = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(11), 0, 0, 0) }
        brand.addView(label("PRAV AI", 19f, Color.WHITE, true))
        brand.addView(label("المدرس الذكي • دميمو", 11f, Color.LTGRAY))
        header.addView(brand, LinearLayout.LayoutParams(0, -2, 1f))
        header.addView(glassPill("اشتراك").apply { setOnClickListener { openSubscription() } })
        header.addView(glassPill("حسابي").apply { setOnClickListener { showAccountDialog() } })
        root.addView(header)

        val hero = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(13), dp(15), dp(13), dp(15))
            background = glassSurface(Color.rgb(23, 19, 37), 26, Color.rgb(255, 105, 215))
            elevation = dp(12).toFloat()
        }
        val mascot = RobotMascotView()
        hero.addView(mascot, LinearLayout.LayoutParams(dp(92), dp(92)))
        val welcome = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(13), 0, 0, 0) }
        welcome.addView(label("أهلاً بك 👋", 13f, Color.rgb(205, 180, 255)))
        welcome.addView(label("أنا دميمو", 23f, Color.WHITE, true))
        welcome.addView(label("جاهز أساعدك تتعلم بذكاء", 11f, Color.LTGRAY).apply { setPadding(0, dp(5), 0, 0) })
        hero.addView(welcome, LinearLayout.LayoutParams(0, -2, 1f))
        root.addView(hero, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(16) })

        val toolsTitle = label("مساحتك الذكية", 14f, Color.WHITE, true)
        toolsTitle.setPadding(dp(3), dp(15), 0, dp(8))
        root.addView(toolsTitle)
        val tools = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
        listOf("📚\nالمدرس الذكي", "🌐\nترجمة", "📄\nملفات PDF", "✨\nدميمو").forEachIndexed { index, item ->
            val tile = TextView(this).apply {
                text = item; gravity = Gravity.CENTER; textSize = 11f
                setTextColor(Color.WHITE); setPadding(dp(3), dp(12), dp(3), dp(12))
                background = glassSurface(if (index == 0) Color.rgb(48, 28, 62) else Color.rgb(25, 23, 37), 17,
                    if (index == 0) Color.rgb(255, 105, 215) else Color.rgb(100, 115, 180))
                elevation = dp(9).toFloat()
            }
            tile.setOnClickListener { if (index == 3) openDamimo() }
            tools.addView(tile, LinearLayout.LayoutParams(0, dp(72), 1f).apply {
                marginStart = dp(3); marginEnd = dp(3)
            })
        }
        root.addView(tools)

        val modelCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dp(13), dp(11), dp(13), dp(11))
            background = glassSurface(Color.rgb(20, 22, 35), 19, Color.rgb(105, 145, 255))
            elevation = dp(8).toFloat()
        }
        val modelHead = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        modelHead.addView(label("⚡ وضع الذكاء دون إنترنت", 12f, Color.WHITE, true), LinearLayout.LayoutParams(0, -2, 1f))
        modelHead.addView(glassPill("OFFLINE"))
        modelCard.addView(modelHead)
        status = label("النموذج المحلي غير محمّل", 11f, Color.LTGRAY).apply { setPadding(0, dp(7), 0, 0) }
        modelCard.addView(status)
        download = TextView(this).apply {
            text = "⬇  تنزيل نموذج دميمو"; textSize = 12f; typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER; setTextColor(Color.WHITE); setPadding(dp(12), dp(10), dp(12), dp(10))
            background = gradient(GradientDrawable.Orientation.LEFT_RIGHT, 14)
            setOnClickListener {
                isEnabled = false; text = "جاري بدء التنزيل..."
                ModelDownloadWorker.enqueue(this@MainActivity, BuildConfig.MODEL_URL, BuildConfig.MODEL_SHA256)
            }
        }
        modelCard.addView(download, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })
        root.addView(modelCard, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(11) })

        val chatHead = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        chatHead.addView(label("محادثة دميمو", 15f, Color.WHITE, true), LinearLayout.LayoutParams(0, -2, 1f))
        chatHead.addView(label("● متاح", 10f, Color.rgb(112, 235, 180)))
        chatHead.setPadding(dp(3), dp(14), dp(3), dp(7))
        root.addView(chatHead)
        scroll = ScrollView(this).apply { isFillViewport = true; overScrollMode = View.OVER_SCROLL_NEVER }
        messages = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(0, dp(3), 0, dp(7)) }
        scroll.addView(messages)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        addMessage("دميمو", "أهلاً! اسألني في أي مادة، أو اضغط على الميكروفون وتكلم معي. 💜", false)

        val composer = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(6), dp(5), dp(5), dp(5))
            background = glassSurface(Color.rgb(27, 24, 39), 27, Color.rgb(225, 125, 255))
            elevation = dp(7).toFloat()
        }
        input = EditText(this).apply {
            hint = "اكتب سؤالك لدميمو..."
            setHintTextColor(Color.rgb(160, 155, 175)); setTextColor(Color.WHITE)
            textSize = 14f; maxLines = 4; minLines = 1; background = null
            imeOptions = EditorInfo.IME_ACTION_SEND
            setPadding(dp(10), dp(8), dp(7), dp(8))
            setOnEditorActionListener { _, action, _ ->
                if (action == EditorInfo.IME_ACTION_SEND) { sendQuestion(); true } else false
            }
        }
        val mic = TextView(this).apply {
            text = "🎙"; textSize = 20f; gravity = Gravity.CENTER; setTextColor(Color.WHITE)
            background = GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(purple, pink)).apply {
                shape = GradientDrawable.OVAL; setStroke(dp(1), Color.rgb(210, 145, 255))
            }
            contentDescription = "إدخال صوتي"
            setOnClickListener { startVoiceInput() }
        }
        send = TextView(this).apply {
            text = "➤"; textSize = 20f; gravity = Gravity.CENTER; setTextColor(Color.WHITE)
            background = gradient(GradientDrawable.Orientation.TL_BR, 22)
            setOnClickListener { sendQuestion() }
        }
        composer.addView(input, LinearLayout.LayoutParams(0, -2, 1f))
        composer.addView(mic, LinearLayout.LayoutParams(dp(46), dp(46)).apply { marginEnd = dp(5) })
        composer.addView(send, LinearLayout.LayoutParams(dp(46), dp(46)))
        root.addView(composer, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(7) })
        root.addView(label("by adam daher  ·  PRAV AI", 10f, Color.rgb(112, 105, 128)).apply {
            gravity = Gravity.CENTER; setPadding(0, dp(5), 0, dp(2))
        })
        val bottomNav = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(dp(12), dp(7), dp(12), dp(7))
            background = glassSurface(Color.rgb(28, 23, 43), 28, Color.rgb(160, 105, 220))
            elevation = dp(16).toFloat()
        }
        listOf("⌂" to "الرئيسية", "✦" to "الخدمات", "⚙" to "الإعدادات").forEachIndexed { index, pair ->
            val item = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setPadding(dp(10), 0, dp(10), 0)
            }
            val button = TextView(this).apply {
                text = pair.first
                textSize = 24f
                gravity = Gravity.CENTER
                setTextColor(Color.WHITE)
                background = navCircle(index == 0)
                elevation = dp(if (index == 0) 14 else 4).toFloat()
                contentDescription = pair.second
                setOnClickListener { onBottomNavigation(index) }
            }
            val caption = label(pair.second, 9f, if (index == 0) Color.rgb(255, 150, 220) else Color.LTGRAY, index == 0).apply {
                gravity = Gravity.CENTER
                setPadding(0, dp(3), 0, 0)
            }
            bottomNavButtons.add(button)
            item.addView(button, LinearLayout.LayoutParams(dp(52), dp(52)))
            item.addView(caption, LinearLayout.LayoutParams(-1, -2))
            bottomNav.addView(item, LinearLayout.LayoutParams(dp(104), -2))
        }
        root.addView(bottomNav, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8); bottomMargin = dp(5) })
        setContentView(root)
        ViewCompat.requestApplyInsets(root)
    }


    private fun apiRequest(method: String, path: String, body: JSONObject? = null): JSONObject {
        val conn = URL(apiBase + path).openConnection() as HttpURLConnection
        conn.requestMethod = method
        conn.connectTimeout = 15000; conn.readTimeout = 30000
        conn.setRequestProperty("Accept", "application/json")
        if (token().isNotBlank()) conn.setRequestProperty("Authorization", "Bearer " + token())
        if (body != null) {
            conn.doOutput = true; conn.setRequestProperty("Content-Type", "application/json; charset=utf-8")
            OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { it.write(body.toString()) }
        }
        conn.useCaches = false
        conn.setRequestProperty("Connection", "close")
        val code = conn.responseCode
        val stream = if (code in 200..299) conn.inputStream else conn.errorStream
        val response = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: "{}"
        conn.disconnect()
        val result = try { JSONObject(response) } catch (_: Exception) {
            throw IllegalStateException("استجابة الخادم غير مفهومة (HTTP $code): ${response.take(180)}")
        }
        if (code !in 200..299) throw IllegalStateException(result.optString("error").ifBlank { "فشل الطلب (HTTP $code)" })
        return result
    }

    private fun showAccountDialog() {
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(18), dp(8), dp(18), 0) }
        val name = EditText(this).apply { hint = "الاسم (لإنشاء حساب جديد فقط)"; setTextColor(Color.WHITE); setHintTextColor(Color.LTGRAY) }
        val phone = EditText(this).apply { hint = "رقم الهاتف"; inputType = 3; setTextColor(Color.WHITE); setHintTextColor(Color.LTGRAY) }
        val password = EditText(this).apply { hint = "كلمة المرور"; inputType = 129; setTextColor(Color.WHITE); setHintTextColor(Color.LTGRAY) }
        box.addView(name); box.addView(phone); box.addView(password)
        AlertDialog.Builder(this).setTitle(if (token().isBlank()) "تسجيل الدخول إلى PRAV AI" else "حساب PRAV AI")
            .setView(box)
            .setPositiveButton(if (token().isBlank()) "دخول / إنشاء حساب" else "تحديث الاشتراك") { _, _ ->
                if (token().isBlank()) thread {
                    try {
                        val data = JSONObject().put("phone", phone.text.toString()).put("password", password.text.toString())
                        if (name.text.toString().isNotBlank()) data.put("name", name.text.toString())
                        val result = apiRequest("POST", if (name.text.toString().isBlank()) "/auth/login" else "/auth/register", data)
                        prefs.edit().putString("token", result.optString("token")).putString("name", result.optJSONObject("user")?.optString("name") ?: "").apply()
                        runOnUiThread { Toast.makeText(this, "تم تسجيل الدخول", Toast.LENGTH_LONG).show(); refreshSubscription(); checkOwner() }
                    } catch (e: Exception) { runOnUiThread { Toast.makeText(this, e.message ?: "تعذر تسجيل الدخول", Toast.LENGTH_LONG).show() } }
                } else refreshSubscription()
            }
            .setNegativeButton(if (token().isBlank()) "إلغاء" else "تسجيل خروج") { _, _ ->
                if (token().isNotBlank()) { prefs.edit().clear().apply(); Toast.makeText(this, "تم تسجيل الخروج", Toast.LENGTH_SHORT).show() }
            }.show()
    }


    private fun openSubscription() {
        if (token().isBlank()) { showAccountDialog(); return }
        thread {
            try {
                val sub = apiRequest("GET", "/api/account/subscription")
                runOnUiThread {
                    val active = sub.optBoolean("isPro")
                    val msg = if (active) "اشتراك دميمو PRO نشط حتى " + sub.optString("expiresAt") else "دميمو PRO — 50 جنيه شهريًا. حوّل إلى 01069323268 ثم أرفق صورة الإيصال. التفعيل بعد مراجعة المالك."
                    AlertDialog.Builder(this).setTitle("اشتراك دميمو").setMessage(msg)
                        .setPositiveButton(if (active) "حسنًا" else "إرفاق إيصال التحويل") { _, _ ->
                            if (!active) startActivityForResult(Intent(Intent.ACTION_GET_CONTENT).apply { type = "image/*" }, 72)
                        }.setNegativeButton("إغلاق", null).show()
                }
            } catch (e: Exception) { runOnUiThread { Toast.makeText(this, e.message ?: "تعذر قراءة الاشتراك", Toast.LENGTH_LONG).show() } }
        }
    }

    private fun submitPaymentProof(uri: Uri) {
        thread {
            try {
                val bitmap = MediaStore.Images.Media.getBitmap(contentResolver, uri)
                val scaled = if (bitmap.width > 1200) Bitmap.createScaledBitmap(bitmap, 1200, (bitmap.height * 1200f / bitmap.width).toInt(), true) else bitmap
                val out = ByteArrayOutputStream()
                scaled.compress(Bitmap.CompressFormat.JPEG, 72, out)
                val data = "data:image/jpeg;base64," + Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
                apiRequest("POST", "/api/subscription/proof", JSONObject().put("imageData", data).put("contentType", "image/jpeg"))
                runOnUiThread { Toast.makeText(this, "تم إرسال الإيصال. انتظر مراجعة المالك.", Toast.LENGTH_LONG).show() }
            } catch (e: Exception) { runOnUiThread { Toast.makeText(this, e.message ?: "تعذر إرسال الإيصال", Toast.LENGTH_LONG).show() } }
        }
    }

    private fun checkOwner() {
        if (token().isBlank()) return
        thread {
            val owner = runCatching { apiRequest("GET", "/owner/me").optBoolean("owner") }.getOrDefault(false)
            isOwner = owner
            if (owner) runOnUiThread { showOwnerEntry() }
        }
    }

    private fun showOwnerEntry() {
        val root = (findViewById<android.view.ViewGroup>(android.R.id.content).getChildAt(0) as? LinearLayout) ?: return
        if ((0 until root.childCount).any { (root.getChildAt(it) as? TextView)?.text == "لوحة المالك" }) return
        root.addView(glassPill("لوحة المالك").apply { setOnClickListener { openOwnerPanel() } }, 1,
            LinearLayout.LayoutParams(-1, dp(44)).apply { topMargin = dp(8) })
    }

    private fun openOwnerPanel() {
        if (!isOwner) return
        thread {
            try {
                val users = apiRequest("GET", "/owner/subscriptions").optJSONArray("users")
                val proofs = apiRequest("GET", "/owner/payment-proofs").optJSONArray("proofs")
                val lines = mutableListOf("الاشتراكات: ${users?.length() ?: 0}", "إثباتات معلقة: ${proofs?.length() ?: 0}", "")
                for (i in 0 until minOf(users?.length() ?: 0, 15)) {
                    val u = users!!.getJSONObject(i)
                    lines.add("#${u.optInt("user_id")} • ${u.optString("name")} • ${u.optString("status")} • ${u.optString("expires_at")}")
                }
                runOnUiThread {
                    val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(15), dp(8), dp(15), 0) }
                    box.addView(TextView(this).apply { text = lines.joinToString("\n"); setTextColor(Color.WHITE); textSize = 13f })
                    val id = EditText(this).apply { hint = "رقم المستخدم"; inputType = 2; setTextColor(Color.WHITE); setHintTextColor(Color.LTGRAY) }
                    box.addView(id)
                    AlertDialog.Builder(this).setTitle("لوحة مالك PRAV AI").setView(box)
                        .setPositiveButton("اشتراك شهر") { _, _ -> updateSubscription(id.text.toString(), "active") }
                        .setNeutralButton("إلغاء الاشتراك") { _, _ -> updateSubscription(id.text.toString(), "cancelled") }
                        .setNegativeButton("مراجعة إثبات الدفع") { _, _ -> reviewPaymentProofs() }.show()
                }
            } catch (e: Exception) { runOnUiThread { Toast.makeText(this, e.message ?: "تعذر فتح لوحة المالك", Toast.LENGTH_LONG).show() } }
        }
    }

    private fun updateSubscription(raw: String, state: String) {
        val id = raw.toIntOrNull() ?: return
        thread {
            try {
                apiRequest("POST", "/owner/subscription", JSONObject().put("userId", id).put("status", state).put("plan", "damimo"))
                runOnUiThread { Toast.makeText(this, if (state == "active") "تم تفعيل الاشتراك لشهر" else "تم إلغاء الاشتراك", Toast.LENGTH_LONG).show() }
            } catch (e: Exception) { runOnUiThread { Toast.makeText(this, e.message ?: "فشل تحديث الاشتراك", Toast.LENGTH_LONG).show() } }
        }
    }

    private fun reviewPaymentProofs() {
        thread {
            try {
                val proof = apiRequest("GET", "/owner/payment-proofs").optJSONArray("proofs")?.optJSONObject(0)
                if (proof == null) { runOnUiThread { Toast.makeText(this, "لا توجد إثباتات معلقة", Toast.LENGTH_SHORT).show() }; return@thread }
                val id = proof.optInt("id")
                val raw = proof.optString("image_data")
                val bytes = Base64.decode(raw.substringAfter("base64,"), Base64.DEFAULT)
                val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                runOnUiThread {
                    AlertDialog.Builder(this).setTitle("إثبات دفع • ${proof.optString("name")}")
                        .setView(ImageView(this).apply { setImageBitmap(bitmap); adjustViewBounds = true; maxHeight = dp(420) })
                        .setPositiveButton("موافقة وتفعيل شهر") { _, _ ->
                            thread {
                                try { apiRequest("POST", "/owner/payment-proof/approve", JSONObject().put("proofId", id))
                                    runOnUiThread { Toast.makeText(this, "تم تفعيل الاشتراك", Toast.LENGTH_LONG).show() }
                                } catch (e: Exception) { runOnUiThread { Toast.makeText(this, e.message ?: "تعذر التفعيل", Toast.LENGTH_LONG).show() } }
                            }
                        }.setNegativeButton("إغلاق", null).show()
                }
            } catch (e: Exception) { runOnUiThread { Toast.makeText(this, e.message ?: "تعذر تحميل الإثبات", Toast.LENGTH_LONG).show() } }
        }
    }

    private fun openDamimo() {
        if (token().isBlank()) { showAccountDialog(); return }
        thread {
            try {
                val subscription = apiRequest("GET", "/api/account/subscription")
                if (!subscription.optBoolean("isPro")) {
                    runOnUiThread {
                        AlertDialog.Builder(this).setTitle("دميمو PRO 🔒")
                            .setMessage("ميزة إنشاء الصور والشرح المصوّر متاحة للمشتركين فقط. الاشتراك 50 جنيهًا شهريًا، والتفعيل بعد مراجعة إيصال التحويل.")
                            .setPositiveButton("عرض الاشتراك") { _, _ -> openSubscription() }
                            .setNegativeButton("إغلاق", null).show()
                    }
                    return@thread
                }
                runOnUiThread { showDamimoPrompt() }
            } catch (e: Exception) {
                runOnUiThread { Toast.makeText(this, e.message ?: "تعذر التحقق من الاشتراك", Toast.LENGTH_LONG).show() }
            }
        }
    }

    private fun showDamimoPrompt() {
        val prompt = EditText(this).apply { hint = "اكتب وصف الصورة التي تريد إنشاءها"; setTextColor(Color.WHITE); setHintTextColor(Color.LTGRAY); minLines = 3 }
        AlertDialog.Builder(this).setTitle("دميمو — إنشاء الصور PRO").setView(prompt)
            .setPositiveButton("إنشاء") { _, _ ->
                val description = prompt.text.toString().trim()
                if (description.isNotBlank()) thread {
                    try {
                        val result = apiRequest("POST", "/api/ai/image", JSONObject().put("prompt", description))
                        val raw = result.optString("imageData")
                        val bytes = Base64.decode(raw.substringAfter("base64,"), Base64.DEFAULT)
                        val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                        runOnUiThread {
                            AlertDialog.Builder(this).setTitle("دميمو ✨")
                                .setView(ImageView(this).apply { setImageBitmap(bitmap); adjustViewBounds = true; maxHeight = dp(520) })
                                .setPositiveButton("حسنًا", null).show()
                        }
                    } catch (e: Exception) { runOnUiThread { Toast.makeText(this, e.message ?: "تعذر إنشاء الصورة", Toast.LENGTH_LONG).show() } }
                }
            }.setNegativeButton("إغلاق", null).show()
    }

    private fun refreshSubscription() {
        if (token().isBlank()) return
        thread {
            try {
                val data = apiRequest("GET", "/api/account/subscription")
                val active = data.optBoolean("isPro")
                runOnUiThread {
                    val message = if (active) "اشتراك دميمو PRO نشط حتى " + data.optString("expiresAt") else "الحساب متصل — دميمو PRO يحتاج اشتراكًا"
                    Toast.makeText(this, message, Toast.LENGTH_LONG).show()
                }
            } catch (_: Exception) { }
        }
    }

    private fun startVoiceInput() {
        try {
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ar-EG")
                putExtra(RecognizerIntent.EXTRA_PROMPT, "اتكلم مع دميمو")
            }
            startActivityForResult(intent, 71)
        } catch (_: Exception) {
            Toast.makeText(this, "خدمة الإدخال الصوتي غير متاحة على الجهاز", Toast.LENGTH_LONG).show()
        }
    }

    @Deprecated("Deprecated by Android, retained for broad device compatibility")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == 71 && resultCode == Activity.RESULT_OK) {
            val spoken = data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
            if (!spoken.isNullOrBlank()) { input.setText(spoken); input.setSelection(spoken.length) }
        } else if (requestCode == 72 && resultCode == Activity.RESULT_OK) {
            data?.data?.let { submitPaymentProof(it) }
        }
    }

    private fun sendQuestion() {
        val question = input.text.toString().trim()
        if (question.isEmpty() || loading) return
        input.setText(""); addMessage("أنت", question, true)
        loading = true; send.isEnabled = false
        val waiting = addMessage("دميمو", "بفكر في سؤالك…", false)
        thread {
            val onlineResult = if (token().isNotBlank()) runCatching {
                apiRequest("POST", "/api/ai/chat", JSONObject().put("question", question)).optString("reply")
            } else Result.failure(IllegalStateException("سجّل الدخول أولاً."))
            val online = onlineResult.getOrNull().orEmpty()
            val serverError = onlineResult.exceptionOrNull()?.message ?: ""
            if (online.isNotBlank()) {
                runOnUiThread { waiting.text = online; loading = false; send.isEnabled = true; scroll.post { scroll.fullScroll(View.FOCUS_DOWN) } }
            } else if (engine.isReady()) {
                engine.askAsync(question) { answer -> waiting.text = answer; loading = false; send.isEnabled = true; scroll.post { scroll.fullScroll(View.FOCUS_DOWN) } }
            } else {
                runOnUiThread {
                    waiting.text = if (token().isBlank()) "سجّل الدخول لاستخدام المدرس الذكي أونلاين، أو نزّل النموذج لاستخدامه دون إنترنت." else "تعذر الاتصال بالخادم، والنموذج المحلي غير جاهز.\nسبب الخطأ: ${serverError.ifBlank { "اتصال غير معروف" }}\nتحقق من الإنترنت وحاول مرة أخرى."
                    loading = false; send.isEnabled = true
                }
            }
        }
    }

    private fun addMessage(who: String, body: String, mine: Boolean): TextView {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dp(13), dp(10), dp(13), dp(10))
            background = rounded(if (mine) Color.rgb(54, 31, 69) else panel, 18,
                if (mine) Color.rgb(116, 58, 135) else Color.rgb(58, 49, 80))
            elevation = dp(3).toFloat()
        }
        box.addView(label(who, 10f, if (mine) Color.rgb(255, 130, 195) else Color.rgb(190, 155, 255), true))
        val text = label(body, 14f, Color.WHITE).apply { setPadding(0, dp(5), 0, 0) }
        box.addView(text)
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = if (mine) Gravity.END else Gravity.START }
        row.addView(box, LinearLayout.LayoutParams(-2, -2).apply {
            width = (resources.displayMetrics.widthPixels * .78f).toInt(); bottomMargin = dp(9)
        })
        messages.addView(row)
        scroll.post { scroll.fullScroll(View.FOCUS_DOWN) }
        return text
    }

    private fun observeDownload() {
        WorkManager.getInstance(this).getWorkInfosForUniqueWorkLiveData("prav_model_download").observe(this) { infos ->
            val model = LocalAiEngine.getModelFile(this)
            val info = infos?.firstOrNull()

            if (modelVerified) {
                status.text = "النموذج سليم — جاري تشغيل دميمو"
                download.text = "✓ تم التحقق من النموذج"; download.isEnabled = false
                loadModel()
                return@observe
            }

            if (model.isFile && model.length() > 0L) {
                status.text = "جاري فحص سلامة النموذج..."
                download.text = "جاري التحقق..."; download.isEnabled = false
                if (!modelValidationRunning) {
                    modelValidationRunning = true
                    thread {
                        val valid = ModelDownloadWorker.isModelValid(model, BuildConfig.MODEL_SHA256)
                        runOnUiThread {
                            modelValidationRunning = false
                            if (valid) {
                                modelVerified = true
                                status.text = "النموذج سليم — جاري تشغيل دميمو"
                                download.text = "✓ تم التحقق من النموذج"; download.isEnabled = false
                                loadModel()
                            } else {
                                model.delete()
                                File(model.parentFile, "model.gguf.part").delete()
                                status.text = "ملف النموذج غير مكتمل أو تالف"
                                download.text = "إعادة تنزيل النموذج"; download.isEnabled = true
                            }
                        }
                    }
                }
                return@observe
            }

            when (info?.state) {
                WorkInfo.State.RUNNING -> {
                    val p = info.progress.getInt("progress", 0)
                    status.text = if (p > 0) "جاري تنزيل النموذج: $p%" else "جاري الاتصال بمصدر النموذج..."
                    download.text = "جاري التنزيل $p%"; download.isEnabled = false
                }
                WorkInfo.State.ENQUEUED, WorkInfo.State.BLOCKED -> {
                    status.text = "التنزيل في الانتظار"
                    download.text = "التنزيل في الانتظار"; download.isEnabled = false
                }
                WorkInfo.State.FAILED, WorkInfo.State.CANCELLED -> {
                    status.text = "تعذر التنزيل — اضغط لإعادة المحاولة"
                    download.text = "إعادة تنزيل النموذج"; download.isEnabled = true
                }
                else -> {
                    status.text = "النموذج المحلي غير محمّل"
                    download.text = "⬇  تنزيل نموذج دميمو"; download.isEnabled = true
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



    private inner class RobotMascotView : View(this@MainActivity) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        init { setLayerType(View.LAYER_TYPE_SOFTWARE, null) }
        private fun fill(shader: Shader) { paint.style = Paint.Style.FILL; paint.shader = shader }
        private fun solid(color: Int) { paint.shader = null; paint.style = Paint.Style.FILL; paint.color = color }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val s = minOf(width, height).toFloat()
            val cx = width / 2f
            val cy = height / 2f
            val u = s / 100f
            fun p(v: Float) = v * u

            fill(RadialGradient(cx, cy+p(39f), p(39f),
                intArrayOf(Color.argb(115,255,40,180), Color.argb(25,110,60,255), Color.TRANSPARENT),
                null, Shader.TileMode.CLAMP))
            canvas.drawOval(cx-p(42f),cy+p(29f),cx+p(42f),cy+p(48f),paint)
            fill(RadialGradient(cx-p(10f),cy-p(12f),p(67f),
                intArrayOf(Color.argb(95,255,85,220),Color.argb(35,90,85,255),Color.TRANSPARENT),
                null,Shader.TileMode.CLAMP))
            canvas.drawCircle(cx,cy,p(49f),paint)

            val body=RectF(cx-p(28f),cy+p(22f),cx+p(28f),cy+p(49f))
            paint.setShadowLayer(p(7f),0f,p(4f),Color.argb(180,0,0,0))
            fill(LinearGradient(body.left,body.top,body.right,body.bottom,
                intArrayOf(Color.rgb(242,226,255),Color.rgb(120,89,172),Color.rgb(35,40,88)),null,Shader.TileMode.CLAMP))
            canvas.drawRoundRect(body,p(15f),p(15f),paint); paint.clearShadowLayer()
            solid(Color.rgb(255,135,220))
            canvas.drawRoundRect(cx-p(8f),cy+p(19f),cx+p(8f),cy+p(29f),p(4f),p(4f),paint)
            fill(RadialGradient(cx,cy+p(36f),p(9f),intArrayOf(Color.WHITE,Color.rgb(255,80,200),Color.rgb(90,60,210)),null,Shader.TileMode.CLAMP))
            canvas.drawCircle(cx,cy+p(36f),p(6f),paint)

            for(side in listOf(-1f,1f)){
                val ex=cx+side*p(34f); val ear=RectF(ex-p(10f),cy-p(5f),ex+p(10f),cy+p(18f))
                fill(LinearGradient(ear.left,ear.top,ear.right,ear.bottom,
                    intArrayOf(Color.WHITE,Color.rgb(155,118,205),Color.rgb(48,43,95)),null,Shader.TileMode.CLAMP))
                canvas.drawRoundRect(ear,p(8f),p(8f),paint)
                fill(RadialGradient(ex-p(2f),cy+p(3f),p(8f),intArrayOf(Color.WHITE,Color.rgb(255,80,205),Color.rgb(90,75,220)),null,Shader.TileMode.CLAMP))
                canvas.drawCircle(ex,cy+p(6f),p(5f),paint)
            }

            solid(Color.rgb(205,174,255))
            canvas.drawRoundRect(cx-p(2f),cy-p(47f),cx+p(2f),cy-p(35f),p(2f),p(2f),paint)
            fill(RadialGradient(cx-p(2f),cy-p(49f),p(7f),intArrayOf(Color.WHITE,Color.rgb(255,70,205),Color.rgb(100,80,255)),null,Shader.TileMode.CLAMP))
            canvas.drawCircle(cx,cy-p(48f),p(6f),paint)

            val head=RectF(cx-p(34f),cy-p(39f),cx+p(34f),cy+p(27f))
            paint.setShadowLayer(p(10f),0f,p(6f),Color.argb(210,0,0,0))
            fill(LinearGradient(head.left,head.top,head.right,head.bottom,
                intArrayOf(Color.WHITE,Color.rgb(207,187,240),Color.rgb(103,77,155),Color.rgb(35,35,82)),
                floatArrayOf(0f,.25f,.72f,1f),Shader.TileMode.CLAMP))
            canvas.drawRoundRect(head,p(20f),p(20f),paint); paint.clearShadowLayer()
            paint.style=Paint.Style.STROKE; paint.strokeWidth=p(1.8f)
            paint.shader=LinearGradient(head.left,head.top,head.right,head.bottom,
                intArrayOf(Color.WHITE,Color.rgb(255,110,220),Color.rgb(100,165,255)),null,Shader.TileMode.CLAMP)
            canvas.drawRoundRect(head,p(20f),p(20f),paint); paint.style=Paint.Style.FILL; paint.shader=null

            val visor=RectF(cx-p(27f),cy-p(23f),cx+p(27f),cy+p(13f))
            fill(LinearGradient(visor.left,visor.top,visor.right,visor.bottom,
                intArrayOf(Color.rgb(30,22,65),Color.rgb(8,12,35),Color.rgb(47,24,78)),null,Shader.TileMode.CLAMP))
            canvas.drawRoundRect(visor,p(14f),p(14f),paint)
            solid(Color.argb(75,255,255,255))
            canvas.drawRoundRect(visor.left+p(3f),visor.top+p(2f),visor.right-p(3f),visor.top+p(7f),p(4f),p(4f),paint)

            for(x in listOf(cx-p(13f),cx+p(13f))){
                fill(RadialGradient(x-p(2f),cy-p(8f),p(9f),
                    intArrayOf(Color.WHITE,Color.rgb(120,240,255),Color.rgb(40,120,255)),null,Shader.TileMode.CLAMP))
                canvas.drawOval(x-p(6f),cy-p(14f),x+p(6f),cy-p(2f),paint)
                solid(Color.WHITE); canvas.drawCircle(x-p(2f),cy-p(11f),p(2f),paint)
            }
            paint.shader=null; paint.style=Paint.Style.STROKE; paint.strokeWidth=p(2f); paint.strokeCap=Paint.Cap.ROUND
            paint.color=Color.rgb(255,115,220)
            canvas.drawArc(RectF(cx-p(8f),cy-p(1f),cx+p(8f),cy+p(10f)),15f,150f,false,paint)
            paint.style=Paint.Style.FILL; paint.strokeCap=Paint.Cap.BUTT
            solid(Color.argb(115,255,255,255))
            canvas.drawRoundRect(head.left+p(8f),head.top+p(4f),head.left+p(34f),head.top+p(7f),p(2f),p(2f),paint)
            paint.shader=null
        }
    }

    private fun navCircle(selected: Boolean) = GradientDrawable(
        GradientDrawable.Orientation.TL_BR,
        if (selected) intArrayOf(pink, purple, blue) else intArrayOf(Color.rgb(37, 29, 52), Color.rgb(23, 23, 35))
    ).apply {
        shape = GradientDrawable.OVAL
        setStroke(dp(if (selected) 2 else 1), if (selected) Color.rgb(231, 177, 255) else Color.rgb(91, 71, 119))
    }

    private fun onBottomNavigation(index: Int) {
        bottomNavButtons.forEachIndexed { i, button ->
            val selected = i == index
            button.background = navCircle(selected)
            button.animate().scaleX(if (selected) 1.13f else 0.94f)
                .scaleY(if (selected) 1.13f else 0.94f)
                .translationY(if (selected) -dp(5).toFloat() else 0f)
                .setDuration(180).start()
            button.elevation = dp(if (selected) 16 else 3).toFloat()
        }
        when (index) {
            0 -> {
                val content = findViewById<android.view.ViewGroup>(android.R.id.content).getChildAt(0) as? LinearLayout
                content?.let { it.getChildAt(0)?.requestFocus() }
                scroll.post { scroll.smoothScrollTo(0, 0) }
            }
            1 -> {
                val options = arrayOf("المدرس الذكي", "دميمو PRO", "الترجمة", "ملفات PDF", "الاشتراك")
                AlertDialog.Builder(this).setTitle("خدمات PRAV AI").setItems(options) { _, which ->
                    when (which) {
                        0 -> scroll.post { scroll.smoothScrollTo(0, 0) }
                        1 -> openDamimo()
                        2 -> Toast.makeText(this, "خدمة الترجمة متاحة من موقع PRAV AI حاليًا.", Toast.LENGTH_LONG).show()
                        3 -> Toast.makeText(this, "خدمة ملفات PDF قيد ربطها بالواجهة الأصلية.", Toast.LENGTH_LONG).show()
                        4 -> openSubscription()
                    }
                }.show()
            }
            2 -> {
                val options = arrayOf("حسابي", "الاشتراك", "تسجيل الخروج")
                AlertDialog.Builder(this).setTitle("الإعدادات").setItems(options) { _, which ->
                    when (which) {
                        0 -> showAccountDialog()
                        1 -> openSubscription()
                        2 -> {
                            prefs.edit().clear().apply()
                            Toast.makeText(this, "تم تسجيل الخروج", Toast.LENGTH_SHORT).show()
                            showAccountDialog()
                        }
                    }
                }.show()
            }
        }
    }

    private fun glassPill(value: String) = TextView(this).apply {
        text = value; textSize = 10f; gravity = Gravity.CENTER; setTextColor(Color.rgb(220, 190, 255))
        setPadding(dp(10), dp(7), dp(10), dp(7)); background = rounded(Color.rgb(39, 30, 55), 30, Color.rgb(92, 65, 120))
    }

    private fun label(value: String, size: Float, color: Int, bold: Boolean = false) = TextView(this).apply {
        text = value; textSize = size; setTextColor(color)
        if (bold) typeface = Typeface.DEFAULT_BOLD
    }

    private fun glassSurface(base: Int, radius: Int, edge: Int) = GradientDrawable(
        GradientDrawable.Orientation.TL_BR,
        intArrayOf(
            Color.rgb((Color.red(base)+28).coerceAtMost(255),(Color.green(base)+22).coerceAtMost(255),(Color.blue(base)+35).coerceAtMost(255)),
            base,
            Color.rgb((Color.red(base)*.62f).toInt(),(Color.green(base)*.62f).toInt(),(Color.blue(base)*.72f).toInt())
        )
    ).apply { cornerRadius=dp(radius).toFloat(); setStroke(dp(1),edge) }

    private fun rounded(color: Int, radius: Int, stroke: Int? = null) = GradientDrawable().apply {
        setColor(color); cornerRadius = dp(radius).toFloat()
        stroke?.let { setStroke(dp(1), it) }
    }

    private fun gradient(orientation: GradientDrawable.Orientation, radius: Int) =
        GradientDrawable(orientation, intArrayOf(pink, purple, blue)).apply { cornerRadius = dp(radius).toFloat() }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()

    override fun onDestroy() {
        engine.close()
        super.onDestroy()
    }

    private fun showStartupError(error: Throwable) {
        val details = buildString {
            append(error.javaClass.simpleName)
            append(": ")
            append(error.localizedMessage ?: "No error message")
            error.cause?.let {
                append("\nCause: ")
                append(it.javaClass.simpleName)
                append(": ")
                append(it.localizedMessage ?: "")
            }
        }
        val screen = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(24), dp(24), dp(24), dp(24))
            setBackgroundColor(bg)
        }
        screen.addView(TextView(this).apply {
            text = "PRAV AI — تعذر بدء التشغيل"
            textSize = 20f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
        })
        screen.addView(TextView(this).apply {
            text = "تم تسجيل تفاصيل الخطأ. ابعتلنا النص التالي عشان نحدد المشكلة:\n\n$details"
            textSize = 14f
            setTextColor(Color.LTGRAY)
            setTextIsSelectable(true)
            setPadding(0, dp(18), 0, dp(18))
        })
        screen.addView(TextView(this).apply {
            text = "إغلاق"
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            setPadding(dp(20), dp(12), dp(20), dp(12))
            background = gradient(GradientDrawable.Orientation.LEFT_RIGHT, 16)
            setOnClickListener { finish() }
        })
        setContentView(screen)
    }
}
