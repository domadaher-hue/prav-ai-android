package com.prav.ai.offline

import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.webkit.CookieManager
import android.webkit.URLUtil
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity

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
            text = "PRAV AI - by adam daher"
            textSize = 17f
            setTextColor(android.graphics.Color.WHITE)
            setPadding(16, 14, 16, 14)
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
            text = "PRAV AI"
            setOnClickListener {
                webView.reload()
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

                override fun onPageStarted(
                    view: WebView?,
                    url: String?,
                    favicon: android.graphics.Bitmap?
                ) {
                    progressBar.visibility = android.view.View.VISIBLE
                    statusText.text = "جاري تشغيل PRAV AI..."
                }

                override fun onPageFinished(
                    view: WebView?,
                    url: String?
                ) {
                    progressBar.visibility = android.view.View.GONE
                    statusText.text = "PRAV AI جاهز"
                }
            }

            webChromeClient = object : WebChromeClient() {

                override fun onProgressChanged(
                    view: WebView?,
                    newProgress: Int
                ) {
                    progressBar.progress = newProgress
                }

                override fun onShowFileChooser(
                    webView: WebView?,
                    callback: android.webkit.ValueCallback<Array<Uri>>?,
                    params: FileChooserParams?
                ): Boolean {

                    fileCallback?.onReceiveValue(null)
                    fileCallback = callback

                    val intent = params?.createIntent()
                        ?: Intent(Intent.ACTION_GET_CONTENT).apply {
                            type = "*/*"
                            addCategory(Intent.CATEGORY_OPENABLE)
                        }

                    return try {
                        startActivityForResult(intent, FILE_REQUEST)
                        true
                    } catch (e: Exception) {
                        fileCallback?.onReceiveValue(null)
                        fileCallback = null
                        Toast.makeText(
                            this@MainActivity,
                            "تعذر فتح الملفات",
                            Toast.LENGTH_SHORT
                        ).show()
                        false
                    }
                }
            }

            setDownloadListener {
                    url,
                    userAgent,
                    contentDisposition,
                    mimeType,
                    _ ->

                try {
                    val request = DownloadManager.Request(
                        Uri.parse(url)
                    )

                    val fileName = URLUtil.guessFileName(
                        url,
                        contentDisposition,
                        mimeType
                    )

                    request.setTitle(fileName)
                    request.setDescription("تحميل من PRAV AI")
                    request.setMimeType(mimeType)

                    request.addRequestHeader(
                        "Cookie",
                        CookieManager.getInstance().getCookie(url) ?: ""
                    )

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

                    val manager = getSystemService(
                        Context.DOWNLOAD_SERVICE
                    ) as DownloadManager

                    manager.enqueue(request)

                    Toast.makeText(
                        this@MainActivity,
                        "بدأ تحميل الملف",
                        Toast.LENGTH_SHORT
                    ).show()

                } catch (e: Exception) {
                    Toast.makeText(
                        this@MainActivity,
                        "فشل تحميل الملف",
                        Toast.LENGTH_SHORT
                    ).show()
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
    }

    @Deprecated("Deprecated in Android")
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

            val result = if (
                resultCode == RESULT_OK && data != null
            ) {
                WebChromeClient.FileChooserParams
                    .parseResult(resultCode, data)
            } else {
                null
            }

            fileCallback?.onReceiveValue(result)
            fileCallback = null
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
        fileCallback?.onReceiveValue(null)
        fileCallback = null

        if (::webView.isInitialized) {
            webView.destroy()
        }

        super.onDestroy()
    }
}
