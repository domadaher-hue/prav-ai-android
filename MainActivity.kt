package com.prav.ai.offline

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.animation.LinearInterpolator
import android.view.animation.TranslateAnimation
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.work.WorkInfo
import androidx.work.WorkManager

class MainActivity : AppCompatActivity() {
    private lateinit var status: TextView
    private lateinit var progress: ProgressBar
    private lateinit var downloadButton: Button
    private lateinit var webView: WebView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = Color.rgb(8, 8, 13)
        window.navigationBarColor = Color.rgb(8, 8, 13)
        requestNotificationPermissionIfNeeded()
        buildScreen()
        observeDownload()
    }

    private fun glass(bg: Int, stroke: Int, radius: Float = 24f) =
        GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = radius
            setColor(bg)
            setStroke(1, stroke)
        }

    private fun buildScreen() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(12, 8, 12, 0)
            background = GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                intArrayOf(0xFF08080D.toInt(), 0xFF160B1B.toInt(), 0xFF08080D.toInt())
            )
        }

        val top = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(14, 10, 14, 10)
            background = glass(0xCC191522.toInt(), 0x55FF4BB8, 22f)
            elevation = 10f
        }

        val brand = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        brand.addView(TextView(this).apply {
            text = "PRAV AI"
            textSize = 19f
            typeface = Typeface.create("sans-serif-black", Typeface.BOLD)
            setTextColor(Color.WHITE)
            letterSpacing = .08f
        })
        brand.addView(TextView(this).apply {
            text = "المدرس الذكي • عالمك للتعلّم"
            textSize = 10f
            setTextColor(0xFFDBB9D8.toInt())
        })

        val badge = TextView(this).apply {
            text = "✦ 3D"
            textSize = 11f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            background = glass(0xFF4B1745.toInt(), 0xFFFF5DBB.toInt(), 30f)
            setPadding(13, 8, 13, 8)
        }
        top.addView(brand, LinearLayout.LayoutParams(0, -2, 1f))
        top.addView(badge)
        root.addView(top, LinearLayout.LayoutParams(-1, -2))

        val hero = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(14, 10, 14, 10)
            background = glass(0xAA21152A.toInt(), 0x66D94AAE, 26f)
            elevation = 12f
        }

        val mascotFrame = FrameLayout(this).apply {
            background = glass(0xFF321B3C.toInt(), 0xFFFF75C8.toInt(), 28f)
            elevation = 14f
        }
        val mascot = ThreeDMascot(this)
        mascotFrame.addView(mascot, FrameLayout.LayoutParams(88, 88, Gravity.CENTER))
        val floatAnim = TranslateAnimation(0f, 0f, 0f, -5f).apply {
            duration = 1800
            repeatMode = TranslateAnimation.REVERSE
            repeatCount = TranslateAnimation.INFINITE
            interpolator = LinearInterpolator()
        }
        mascotFrame.startAnimation(floatAnim)
        hero.addView(mascotFrame, LinearLayout.LayoutParams(92, 92))

        val welcome = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(14, 0, 0, 0)
        }
        welcome.addView(TextView(this).apply {
            text = "أهلاً بيك في PRAV AI"
            textSize = 16f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE)
        })
        welcome.addView(TextView(this).apply {
            text = "دميمو جاهز يساعدك تفهم وتتعلم ✨"
            textSize = 11f
            setTextColor(0xFFE9CDE5.toInt())
            setPadding(0, 5, 0, 0)
        })
        hero.addView(welcome, LinearLayout.LayoutParams(0, -2, 1f))
        val heroParams = LinearLayout.LayoutParams(-1, -2)
        heroParams.topMargin = 10
        heroParams.bottomMargin = 8
        root.addView(hero, heroParams)

        val controls = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(10, 5, 10, 5)
            background = glass(0xCC15131C.toInt(), 0x44FFFFFF, 18f)
        }
        status = TextView(this).apply {
            text = "● جاهز للتشغيل"
            textSize = 11f
            setTextColor(0xFFFFB8E2.toInt())
        }
        downloadButton = Button(this).apply {
            text = "تنزيل الذكاء"
            textSize = 10f
            isAllCaps = false
            setTextColor(Color.WHITE)
            background = GradientDrawable(
                GradientDrawable.Orientation.LEFT_RIGHT,
                intArrayOf(0xFFB52B83.toInt(), 0xFF7136B8.toInt())
            ).apply { cornerRadius = 40f }
            setOnClickListener { startModelDownload() }
        }
        controls.addView(status, LinearLayout.LayoutParams(0, -2, 1f))
        controls.addView(downloadButton, LinearLayout.LayoutParams(-2, 42))
        val controlsParams = LinearLayout.LayoutParams(-1, -2)
        controlsParams.bottomMargin = 5
        root.addView(controls, controlsParams)

        progress = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
            progress = 0
            visibility = View.GONE
        }
        root.addView(progress, LinearLayout.LayoutParams(-1, 4))

        webView = WebView(this).apply {
            setBackgroundColor(0xFF09090D.toInt())
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.databaseEnabled = true
            settings.allowFileAccess = false
            settings.cacheMode = WebSettings.LOAD_DEFAULT
            webViewClient = WebViewClient()
            webChromeClient = WebChromeClient()
            loadUrl("https://domadaher-hue.github.io/prav-ai/")
        }
        root.addView(webView, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)
    }

    private fun startModelDownload() {
        if (BuildConfig.MODEL_URL.isBlank()) {
            status.text = "رابط النموذج غير محدد"
            return
        }
        ModelDownloadWorker.enqueue(this, BuildConfig.MODEL_URL, BuildConfig.MODEL_SHA256)
        status.text = "جاري بدء التنزيل في الخلفية…"
    }

    private fun observeDownload() {
        WorkManager.getInstance(this)
            .getWorkInfosForUniqueWorkLiveData(ModelDownloadWorker.UNIQUE_WORK)
            .observe(this) { infos ->
                val info = infos?.firstOrNull() ?: return@observe
                when (info.state) {
                    WorkInfo.State.ENQUEUED -> status.text = "التنزيل في قائمة الانتظار"
                    WorkInfo.State.RUNNING -> {
                        val pct = info.progress.getInt(ModelDownloadWorker.KEY_PROGRESS, 0)
                        progress.visibility = View.VISIBLE
                        progress.progress = pct
                        status.text = "تنزيل النموذج: $pct%"
                        downloadButton.text = "جاري التنزيل"
                    }
                    WorkInfo.State.SUCCEEDED -> {
                        progress.visibility = View.GONE
                        status.text = "تم تنزيل النموذج والتحقق منه"
                        downloadButton.text = "النموذج جاهز"
                    }
                    WorkInfo.State.FAILED -> {
                        status.text = "فشل التنزيل: ${info.outputData.getString(ModelDownloadWorker.KEY_ERROR) ?: "حاول مرة أخرى"}"
                        downloadButton.text = "إعادة المحاولة"
                    }
                    WorkInfo.State.CANCELLED -> {
                        status.text = "تم إيقاف التنزيل"
                        downloadButton.text = "تنزيل الذكاء"
                    }
                    else -> Unit
                }
            }
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.POST_NOTIFICATIONS), 71)
        }
    }

    @Deprecated("Deprecated in Android")
    override fun onBackPressed() {
        if (::webView.isInitialized && webView.canGoBack()) webView.goBack() else super.onBackPressed()
    }
}

private class ThreeDMascot(context: android.content.Context) : View(context) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()
    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val s = width / 100f
        canvas.save()
        canvas.scale(s, s)
        // soft halo
        p.shader = RadialGradient(50f, 52f, 49f,
            intArrayOf(0x99FF68C8.toInt(), 0x227B39B7, 0x007B39B7),
            null, Shader.TileMode.CLAMP)
        canvas.drawCircle(50f, 52f, 49f, p)
        p.shader = null
        // 3D body shadow
        p.color = 0x66300038
        canvas.drawOval(17f, 78f, 83f, 94f, p)
        // ears
        p.shader = LinearGradient(14f, 35f, 86f, 68f,
            0xFFE8E9F5.toInt(), 0xFF8C91AA.toInt(), Shader.TileMode.CLAMP)
        rect.set(12f, 37f, 27f, 66f); canvas.drawRoundRect(rect, 8f, 8f, p)
        rect.set(73f, 37f, 88f, 66f); canvas.drawRoundRect(rect, 8f, 8f, p)
        // head shell
        p.shader = LinearGradient(20f, 15f, 78f, 83f,
            intArrayOf(0xFFFFFFFF.toInt(), 0xFFE6E8F4.toInt(), 0xFF9299B8.toInt()),
            floatArrayOf(0f, .55f, 1f), Shader.TileMode.CLAMP)
        rect.set(18f, 22f, 82f, 82f); canvas.drawRoundRect(rect, 22f, 22f, p)
        p.shader = null
        // face screen
        p.shader = LinearGradient(26f, 34f, 73f, 72f, 0xFF22213A.toInt(), 0xFF080A18.toInt(), Shader.TileMode.CLAMP)
        rect.set(25f, 35f, 75f, 70f); canvas.drawRoundRect(rect, 13f, 13f, p)
        p.shader = null
        // eyes
        p.color = 0xFFFF78D0.toInt()
        p.setShadowLayer(8f, 0f, 0f, 0xFFFF4DBB.toInt())
        canvas.drawRoundRect(35f, 47f, 43f, 56f, 4f, 4f, p)
        canvas.drawRoundRect(57f, 47f, 65f, 56f, 4f, 4f, p)
        p.clearShadowLayer()
        // smile
        p.color = 0xFFB7F5FF.toInt()
        p.style = Paint.Style.STROKE; p.strokeWidth = 2.5f
        canvas.drawArc(42f, 51f, 58f, 65f, 15f, 150f, false, p)
        p.style = Paint.Style.FILL
        // graduation cap
        p.shader = LinearGradient(25f, 10f, 75f, 27f, 0xFFB83A91.toInt(), 0xFF54246F.toInt(), Shader.TileMode.CLAMP)
        val cap = Path().apply { moveTo(18f, 25f); lineTo(50f, 9f); lineTo(83f, 25f); lineTo(50f, 39f); close() }
        canvas.drawPath(cap, p)
        p.shader = null
        p.color = 0xFFFF9AD9.toInt()
        canvas.drawLine(80f, 25f, 83f, 39f, p)
        canvas.drawCircle(83f, 41f, 3f, p)
        // glossy highlight
        p.color = 0x99FFFFFF.toInt()
        canvas.drawOval(29f, 26f, 48f, 31f, p)
        canvas.restore()
    }
}
