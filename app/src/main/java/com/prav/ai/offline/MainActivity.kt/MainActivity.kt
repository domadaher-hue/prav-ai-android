package com.prav.ai.offline

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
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

        requestNotificationPermissionIfNeeded()
        buildScreen()
        observeDownload()
    }

    private fun buildScreen() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(0xFF09090D.toInt())
        }

        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(12, 8, 12, 8)
            setBackgroundColor(0xFF17131B.toInt())
        }

        status = TextView(this).apply {
            text = "PRAV AI • جاهز"
            setTextColor(0xFFFFFFFF.toInt())
            textSize = 13f
        }

        downloadButton = Button(this).apply {
            text = "تنزيل النموذج"
            setOnClickListener {
                startModelDownload()
            }
        }

        bar.addView(
            status,
            LinearLayout.LayoutParams(0, -2, 1f)
        )

        bar.addView(downloadButton)

        progress = ProgressBar(
            this,
            null,
            android.R.attr.progressBarStyleHorizontal
        ).apply {
            max = 100
            progress = 0
            visibility = View.GONE
        }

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

        root.addView(bar)

        root.addView(
            progress,
            LinearLayout.LayoutParams(-1, 5)
        )

        root.addView(
            webView,
            LinearLayout.LayoutParams(-1, 0, 1f)
        )

        setContentView(root)
    }

    private fun startModelDownload() {
        if (BuildConfig.MODEL_URL.isBlank()) {
            status.text = "رابط النموذج لم يُحدد بعد — لم يبدأ التنزيل"
            return
        }

        ModelDownloadWorker.enqueue(
            this,
            BuildConfig.MODEL_URL,
            BuildConfig.MODEL_SHA256
        )

        status.text = "جاري تجهيز التنزيل في الخلفية…"
    }

    private fun observeDownload() {
        WorkManager.getInstance(this)
            .getWorkInfosForUniqueWorkLiveData(
                ModelDownloadWorker.UNIQUE_WORK
            )
            .observe(this) { infos ->

                val info = infos?.firstOrNull()
                    ?: return@observe

                when (info.state) {

                    WorkInfo.State.ENQUEUED -> {
                        status.text = "التنزيل في قائمة الانتظار"
                    }

                    WorkInfo.State.RUNNING -> {
                        val pct = info.progress.getInt(
                            ModelDownloadWorker.KEY_PROGRESS,
                            0
                        )

                        progress.visibility = View.VISIBLE
                        progress.progress = pct

                        status.text = "تنزيل النموذج: $pct%"
                        downloadButton.text = "التنزيل مستمر"
                    }

                    WorkInfo.State.SUCCEEDED -> {
                        progress.visibility = View.GONE
                        status.text = "تم تنزيل النموذج والتحقق منه"
                        downloadButton.text = "النموذج جاهز"
                    }

                    WorkInfo.State.FAILED -> {
                        status.text = "فشل التنزيل: ${
                            info.outputData.getString(
                                ModelDownloadWorker.KEY_ERROR
                            ) ?: "حاول مرة أخرى"
                        }"

                        downloadButton.text = "إعادة التنزيل"
                    }

                    WorkInfo.State.CANCELLED -> {
                        status.text = "تم إيقاف التنزيل"
                        downloadButton.text = "تنزيل النموذج"
                    }

                    else -> Unit
                }
            }
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (
            Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            ActivityCompat.requestPermissions(
                this,
                arrayOf(Manifest.permission.POST_NOTIFICATIONS),
                71
            )
        }
    }

    @Deprecated("Deprecated in Android")
    override fun onBackPressed() {
        if (
            ::webView.isInitialized &&
            webView.canGoBack()
        ) {
            webView.goBack()
        } else {
            super.onBackPressed()
        }
    }
}
