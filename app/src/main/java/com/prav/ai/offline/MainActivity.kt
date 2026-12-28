package com.prav.ai.offline

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.webkit.WebChromeClient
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

    private lateinit var webView: WebView
    private lateinit var statusText: TextView
    private lateinit var progressBar: ProgressBar

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }

        statusText = TextView(this).apply {
            text = "PRAV AI"
            textSize = 16f
            setPadding(16, 12, 16, 12)
        }

        progressBar = ProgressBar(
            this,
            null,
            android.R.attr.progressBarStyleHorizontal
        ).apply {
            max = 100
            progress = 0
        }

        val downloadButton = Button(this).apply {
            text = "تنزيل النموذج"
            setOnClickListener {
                statusText.text = "رابط النموذج غير محدد بعد"
            }
        }

        webView = WebView(this).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            webViewClient = WebViewClient()
            webChromeClient = WebChromeClient()
        }

        layout.addView(statusText)
        layout.addView(progressBar)
        layout.addView(downloadButton)

        layout.addView(
            webView,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
        )

        setContentView(layout)

        webView.loadUrl("https://domadaher-hue.github.io/prav-ai/")

        requestNotificationPermission()
        observeDownload()
    }

    private fun requestNotificationPermission() {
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
                100
            )
        }
    }

    private fun observeDownload() {
        WorkManager.getInstance(this)
            .getWorkInfosForUniqueWorkLiveData("prav_model_download")
            .observe(this) { works ->

                val work = works.firstOrNull() ?: return@observe

                when (work.state) {
                    WorkInfo.State.RUNNING -> {
                        val percent =
                            work.progress.getInt("progress", 0)

                        progressBar.progress = percent
                        statusText.text = "جاري التنزيل: $percent%"
                    }

                    WorkInfo.State.SUCCEEDED -> {
                        progressBar.progress = 100
                        statusText.text = "اكتمل تنزيل النموذج"
                    }

                    WorkInfo.State.FAILED -> {
                        statusText.text = "فشل التنزيل"
                    }

                    WorkInfo.State.ENQUEUED -> {
                        statusText.text = "التنزيل في الانتظار"
                    }

                    else -> {}
                }
            }
    }

    override fun onBackPressed() {
        if (::webView.isInitialized && webView.canGoBack()) {
            webView.goBack()
        } else {
            super.onBackPressed()
        }
    }

    override fun onDestroy() {
        if (::webView.isInitialized) {
            webView.destroy()
        }
        super.onDestroy()
    }
}
