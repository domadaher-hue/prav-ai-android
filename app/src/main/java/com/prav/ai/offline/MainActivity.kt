package com.prav.ai.offline

import android.annotation.SuppressLint
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import androidx.work.WorkManager
import androidx.work.WorkInfo
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity

class MainActivity : AppCompatActivity() {
    private lateinit var webView: WebView
    private lateinit var progress: ProgressBar
    private var fileChooserCallback: ValueCallback<Array<Uri>>? = null
    private lateinit var modelButton: TextView
    private lateinit var modelStatus: TextView
    private val aiEngine by lazy { LocalAiEngine() }
    private var localModelLoadStarted = false
    private val siteUrl = "https://domadaher-hue.github.io/prav-ai/"

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = android.graphics.Color.rgb(5, 4, 7)
        window.navigationBarColor = android.graphics.Color.rgb(5, 4, 7)
        androidx.core.view.WindowCompat.setDecorFitsSystemWindows(window, true)
        window.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)

        val root = FrameLayout(this)
        webView = WebView(this).apply {
            setBackgroundColor(android.graphics.Color.rgb(5, 4, 7))
            overScrollMode = View.OVER_SCROLL_NEVER
            settings.javaScriptEnabled = true
            addJavascriptInterface(PravBridge(), "PravNative")
            settings.domStorageEnabled = true
            settings.databaseEnabled = true
            settings.allowFileAccess = true
            settings.allowContentAccess = true
            settings.loadsImagesAutomatically = true
            settings.javaScriptCanOpenWindowsAutomatically = true
            settings.mediaPlaybackRequiresUserGesture = false
            settings.setSupportMultipleWindows(false)
            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                    val url = request?.url ?: return false
                    return if (url.host == "domadaher-hue.github.io" || url.host == "prav-ai-api-new.domaher.workers.dev") {
                        false
                    } else {
                        try { startActivity(Intent(Intent.ACTION_VIEW, url)); true }
                        catch (_: Exception) { false }
                    }
                }

                override fun onPageFinished(view: WebView?, url: String?) {
                    super.onPageFinished(view, url)
                    view?.evaluateJavascript("""
                        (function(){
                          var id='prav-android-screen-fix';
                          if(!document.getElementById(id)){
                            var s=document.createElement('style'); s.id=id;
                            s.textContent='html,body{width:100%;max-width:100%;overflow-x:hidden!important;margin:0!important;}body{min-height:100vh;min-height:100dvh;padding-left:env(safe-area-inset-left);padding-right:env(safe-area-inset-right);padding-bottom:env(safe-area-inset-bottom);}#prav-layout{width:100%!important;max-width:1720px!important;min-width:0!important;margin-left:auto!important;margin-right:auto!important;box-sizing:border-box!important;}#prav-main,#prav-app-content{min-width:0!important;max-width:100%!important;}img,video,canvas,iframe{max-width:100%;}';
                            document.head.appendChild(s);
                          }
                          if(!window.__pravOfflineBridgeInstalled){
                            window.__pravOfflineBridgeInstalled=true;
                            var originalFetch=window.fetch.bind(window);
                            window.fetch=function(input,init){
                              var method=((init&&init.method)||'GET').toUpperCase();
                              if(!navigator.onLine && method==='POST' && init && typeof init.body==='string'){
                                try{
                                  var payload=JSON.parse(init.body);
                                  if(payload && typeof payload.question==='string'){
                                    if(payload.attachments && payload.attachments.length){
                                      return Promise.resolve(new Response(JSON.stringify({reply:'تحليل الصور والملفات يحتاج اتصالاً بالإنترنت حالياً. الأسئلة النصية تعمل محلياً.'}),{status:200,headers:{'Content-Type':'application/json'}}));
                                    }
                                    var reply=window.PravNative.askLocal(payload.question);
                                    return Promise.resolve(new Response(JSON.stringify({reply:reply}),{status:200,headers:{'Content-Type':'application/json'}}));
                                  }
                                }catch(e){
                                  return Promise.resolve(new Response(JSON.stringify({error:'تعذر تشغيل دميمو دون إنترنت: '+(e.message||'خطأ')}),{status:503,headers:{'Content-Type':'application/json'}}));
                                }
                              }
                              return originalFetch(input,init);
                            };
                          }
                        })();
                    """.trimIndent(), null)
                }
            }
            webChromeClient = object : WebChromeClient() {
                override fun onProgressChanged(view: WebView?, newProgress: Int) {
                    this@MainActivity.progress.progress = newProgress
                    this@MainActivity.progress.visibility = if (newProgress >= 100) View.GONE else View.VISIBLE
                }
                override fun onShowFileChooser(
                    webView: WebView?,
                    filePathCallback: ValueCallback<Array<Uri>>?,
                    fileChooserParams: FileChooserParams?
                ): Boolean {
                    fileChooserCallback?.onReceiveValue(null)
                    fileChooserCallback = filePathCallback
                    return try {
                        val intent = fileChooserParams?.createIntent()
                            ?: Intent(Intent.ACTION_GET_CONTENT).apply { type = "*/*"; addCategory(Intent.CATEGORY_OPENABLE) }
                        startActivityForResult(intent, 8101)
                        true
                    } catch (_: Exception) {
                        fileChooserCallback = null
                        Toast.makeText(this@MainActivity, "تعذر فتح الملفات", Toast.LENGTH_SHORT).show()
                        false
                    }
                }
            }
        }
        progress = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
            progress = 0
            progressTintList = android.content.res.ColorStateList.valueOf(android.graphics.Color.rgb(255, 20, 147))
            progressBackgroundTintList = android.content.res.ColorStateList.valueOf(android.graphics.Color.TRANSPARENT)
        }
        root.addView(webView, FrameLayout.LayoutParams(-1, -1))
        root.addView(progress, FrameLayout.LayoutParams(-1, dp(3)))
        val downloadPanel = android.widget.LinearLayout(this).apply {
            orientation = android.widget.LinearLayout.VERTICAL
            setPadding(dp(14), dp(10), dp(14), dp(10))
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(18).toFloat()
                setColor(Color.rgb(30, 20, 38))
                setStroke(dp(1), Color.rgb(130, 75, 135))
            }
            elevation = dp(10).toFloat()
        }
        modelStatus = TextView(this).apply {
            text = "النموذج المحلي غير محمّل"
            textSize = 11f
            setTextColor(Color.rgb(235, 205, 230))
            gravity = android.view.Gravity.CENTER
        }
        modelButton = TextView(this).apply {
            text = "⬇ تنزيل نموذج دميمو (398 MB)"
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE)
            gravity = android.view.Gravity.CENTER
            setPadding(dp(10), dp(10), dp(10), dp(10))
            background = GradientDrawable(
                GradientDrawable.Orientation.LEFT_RIGHT,
                intArrayOf(Color.rgb(255, 20, 147), Color.rgb(135, 90, 255))
            ).apply { cornerRadius = dp(13).toFloat() }
            setOnClickListener {
                isEnabled = false
                text = "جاري تجهيز التنزيل..."
                ModelDownloadWorker.enqueue(this@MainActivity, BuildConfig.MODEL_URL, BuildConfig.MODEL_SHA256)
                observeModelDownload()
            }
        }
        downloadPanel.addView(modelStatus)
        downloadPanel.addView(modelButton, android.widget.LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(6) })
        val panelLp = FrameLayout.LayoutParams(-2, -2, android.view.Gravity.TOP or android.view.Gravity.END).apply {
            marginEnd = dp(12)
            topMargin = dp(76)
        }
        root.addView(downloadPanel, panelLp)
        setContentView(root)
        observeModelDownload()

        if (savedInstanceState == null) webView.loadUrl(siteUrl) else webView.restoreState(savedInstanceState)

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (webView.canGoBack()) webView.goBack() else finish()
            }
        })
    }

    private fun loadLocalModel() {
        if (localModelLoadStarted || aiEngine.isReady()) return
        localModelLoadStarted = true
        aiEngine.loadAsync(this) { ready ->
            if (ready) modelStatus.text = "دميمو جاهز — الأسئلة النصية تعمل دون إنترنت"
            else {
                localModelLoadStarted = false
                modelStatus.text = "النموذج موجود لكن تعذر تشغيل المحرك المحلي"
            }
        }
    }

    private inner class PravBridge {
        @JavascriptInterface
        fun askLocal(question: String): String = try {
            if (!aiEngine.isReady()) "النموذج المحلي لم يجهز بعد. افتح التطبيق وانتظر لحظات ثم أعد المحاولة."
            else aiEngine.askBlocking(question)
        } catch (error: Throwable) {
            "حدث خطأ في دميمو المحلي: ${error.localizedMessage ?: "خطأ غير معروف"}"
        }

        @JavascriptInterface
        fun isModelReady(): Boolean = aiEngine.isReady()
    }

    private fun observeModelDownload() {
        WorkManager.getInstance(this)
            .getWorkInfosForUniqueWorkLiveData("prav_model_download")
            .observe(this) { infos ->
                val info = infos?.firstOrNull()
                val model = LocalAiEngine.getModelFile(this)
                if (model.isFile && model.length() > 0L) {
                    modelStatus.text = "النموذج محفوظ على الجهاز — جاري تجهيز دميمو"
                    loadLocalModel()
                    modelButton.text = "✓ النموذج تم تنزيله"
                    modelButton.isEnabled = false
                    return@observe
                }
                if (info == null) {
                    modelStatus.text = "النموذج المحلي غير محمّل"
                    modelButton.text = "⬇ تنزيل نموذج دميمو (491 MB)"
                    modelButton.isEnabled = true
                    return@observe
                }
                when (info.state) {
                    WorkInfo.State.ENQUEUED, WorkInfo.State.BLOCKED -> {
                        modelStatus.text = "في انتظار اتصال الإنترنت..."
                        modelButton.text = "التنزيل في الانتظار"
                        modelButton.isEnabled = false
                    }
                    WorkInfo.State.RUNNING -> {
                        val percent = info.progress.getInt("progress", 0)
                        modelStatus.text = if (percent > 0) "جاري تنزيل النموذج: $percent%" else "جاري الاتصال بمصدر النموذج..."
                        modelButton.text = "جاري التنزيل $percent%"
                        modelButton.isEnabled = false
                    }
                    WorkInfo.State.SUCCEEDED -> {
                        modelStatus.text = "اكتمل تنزيل النموذج"
                        modelButton.text = "✓ النموذج تم تنزيله"
                        modelButton.isEnabled = false
                    }
                    WorkInfo.State.FAILED -> {
                        modelStatus.text = "فشل التنزيل. اضغط لإعادة المحاولة"
                        modelButton.text = "إعادة تنزيل النموذج"
                        modelButton.isEnabled = true
                    }
                    WorkInfo.State.CANCELLED -> {
                        modelStatus.text = "تم إلغاء التنزيل"
                        modelButton.text = "إعادة تنزيل النموذج"
                        modelButton.isEnabled = true
                    }
                }
            }
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == 8101) {
            val result = if (resultCode == RESULT_OK) {
                data?.data?.let { arrayOf(it) } ?: data?.clipData?.let { clip ->
                    Array(clip.itemCount) { index -> clip.getItemAt(index).uri }
                }
            } else null
            fileChooserCallback?.onReceiveValue(result)
            fileChooserCallback = null
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        webView.saveState(outState)
        super.onSaveInstanceState(outState)
    }

    override fun onDestroy() {
        fileChooserCallback?.onReceiveValue(null)
        webView.destroy()
        aiEngine.close()
        super.onDestroy()
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
}
