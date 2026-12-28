package com.prav.ai.offline

import android.Manifest
import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.webkit.CookieManager
import android.webkit.URLUtil
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.webkit.DownloadListener
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.work.WorkInfo
import androidx.work.WorkManager

class MainActivity : AppCompatActivity() {

    private lateinit var webView: WebView
    private lateinit var statusText: TextView
    private lateinit var progressBar: ProgressBar

    private var fileCallback:
        android.webkit.ValueCallback<Array<Uri>>? = null

    private val FILE_REQUEST = 2001

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(android.graphics.Color.BLACK)
        }

        statusText = TextView(this).apply {
            text = "PRAV AI"
            textSize = 16f
            setTextColor(android.graphics.Color.WHITE)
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
                statusText.text =
                    "ميزة تنزيل النموذج تحتاج إلى تحديد رابط النموذج أولاً"
                Toast.makeText(
                    this@MainActivity,
                    "سيتم إعداد التنزيل في خطوة لاحقة",
                    Toast.LENGTH_LONG
                ).show()
            }
        }

        webView = WebView(this).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.allowFileAccess = true
            settings.allowContentAccess = true
            settings.loadsImagesAutomatically = true
            settings.javaScriptCanOpenWindowsAutomatically = true

            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(
                    view: WebView?,
                    request: WebResourceRequest?
                ): Boolean {
                    return false
                }
            }

            webChromeClient = object : WebChromeClient() {

                override fun onShowFileChooser(
                    webView: WebView?,
                    callback: android.webkit.ValueCallback<Array<Uri>>?,
                    params: FileChooserParams?
                ): Boolean {

                    fileCallback?.onReceiveValue(null)
                    fileCallback = callback

                    val intent = Intent(
                        Intent.ACTION_OPEN_DOCUMENT
                    ).apply {
                        addCategory(Intent.CATEGORY_OPENABLE)
                        type = "*/*"
                        putExtra(
                            Intent.EXTRA_MIME_TYPES,
                            arrayOf(
                                "image/*",
                                "application/pdf"
                            )
                        )
                        putExtra(
                            Intent.EXTRA_ALLOW_MULTIPLE,
                            true
                        )
                    }

                    return try {
                        startActivityForResult(
                            intent,
                            FILE_REQUEST
                        )
                        true
                    } catch (e: Exception) {
                        fileCallback?.onReceiveValue(null)
                        fileCallback = null
                        false
                    }
                }
            }

            setDownloadListener(
                DownloadListener {
                    url,
                    userAgent,
                    contentDisposition,
                    mimeType,
                    contentLength ->

                    try {
                        if (url.startsWith("blob:")) {
                            Toast.makeText(
                                this@MainActivity,
                                "هذا النوع من التنزيل يحتاج إلى دعم من الموقع",
                                Toast.LENGTH_LONG
                            ).show()
                            return@DownloadListener
                        }

                        val request = DownloadManager.Request(
                            Uri.parse(url)
                        )

                        val fileName = URLUtil.guessFileName(
                            url,
                            contentDisposition,
                            mimeType
                        )

                        request.setTitle(fileName)
                        request.setDescription("تنزيل من PRAV AI")
                        request.setMimeType(mimeType)

                        val cookies = CookieManager
                            .getInstance()
                            .getCookie(url)

                        if (cookies != null) {
                            request.addRequestHeader(
                                "Cookie",
                                cookies
                            )
                        }

                        request.addRequestHeader(
                            "User-Agent",
                            userAgent
                        )

                        request.setNotificationVisibility(
                            DownloadManager.Request
                                .VISIBILITY_VISIBLE_NOTIFY_COMPLETED
                        )

                        request.setDestinationInExternalPublicDir(
                            Environment.DIRECTORY_DOWNLOADS,
                            fileName
                        )

                        val manager =
                            getSystemService(
                                Context.DOWNLOAD_SERVICE
                            ) as DownloadManager

                        manager.enqueue(request)

                        Toast.makeText(
                            this@MainActivity,
                            "بدأ تنزيل الملف",
                            Toast.LENGTH_SHORT
                        ).show()

                    } catch (e: Exception) {
                        Toast.makeText(
                            this@MainActivity,
                            "تعذر تنزيل الملف",
                            Toast.LENGTH_LONG
                        ).show()
                    }
                }
            }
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

        webView.loadUrl(
            "https://domadaher-hue.github.io/prav-ai/"
        )

        requestNotificationPermission()
        observeDownload()
    }

    override fun onActivityResult(
        requestCode: Int,
        resultCode: Int,
        data: Intent?
    ) {
        super.onActivityResult(
            requestCode,
            resultCode,
            data
        )

        if (requestCode == FILE_REQUEST) {

            val results: Array<Uri>? =
                if (resultCode == RESULT_OK) {

                    val clipData = data?.clipData

                    if (clipData != null) {
                        Array(clipData.itemCount) { index ->
                            clipData.getItemAt(index).uri
                        }
                    } else {
                        data?.data?.let {
                            arrayOf(it)
                        }
                    }

                } else {
                    null
                }

            fileCallback?.onReceiveValue(results)
            fileCallback = null
        }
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
                arrayOf(
                    Manifest.permission.POST_NOTIFICATIONS
                ),
                100
            )
        }
    }

    private fun observeDownload() {
        WorkManager.getInstance(this)
            .getWorkInfosForUniqueWorkLiveData(
                "prav_model_download"
            )
            .observe(this) { works ->

                val work = works.firstOrNull()
                    ?: return@observe

                when (work.state) {

                    WorkInfo.State.RUNNING -> {
                        val percent =
                            work.progress.getInt(
                                "progress",
                                0
                            )

                        progressBar.progress = percent
                        statusText.text =
                            "جاري التنزيل: $percent%"
                    }

                    WorkInfo.State.SUCCEEDED -> {
                        progressBar.progress = 100
                        statusText.text =
                            "اكتمل تنزيل النموذج"
                    }

                    WorkInfo.State.FAILED -> {
                        statusText.text =
                            "فشل التنزيل"
                    }

                    WorkInfo.State.ENQUEUED -> {
                        statusText.text =
                            "التنزيل في الانتظار"
                    }

                    else -> {}
                }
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

    override fun onDestroy() {
        fileCallback?.onReceiveValue(null)
        fileCallback = null

        if (::webView.isInitialized) {
            webView.destroy()
        }

        super.onDestroy()
    }
}
