package com.prav.ai.offline

import android.content.Context
import android.os.Handler
import android.os.Looper
import java.io.File
import java.util.concurrent.Executors

class LocalAiEngine {
    companion object {
        private val libraryReady: Boolean = runCatching {
            System.loadLibrary("pravllama")
            true
        }.getOrDefault(false)

        fun getModelFile(context: Context): File =
            File(context.filesDir, "models/model.gguf")
    }

    private val executor = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())
    @Volatile private var loaded = false

    external fun nativeLoad(path: String): Boolean
    external fun nativeGenerate(prompt: String, maxTokens: Int): String
    external fun nativeUnload()

    fun loadAsync(context: Context, callback: (Boolean) -> Unit) {
        executor.execute {
            val success = try {
                val file = getModelFile(context)
                libraryReady && file.isFile && file.length() > 0L &&
                    nativeLoad(file.absolutePath).also { loaded = it }
            } catch (_: Throwable) {
                loaded = false
                false
            }
            mainHandler.post { callback(success) }
        }
    }

    fun askAsync(question: String, callback: (String) -> Unit) {
        executor.execute {
            val answer = try {
                if (!libraryReady) {
                    "محرك الذكاء الاصطناعي المحلي غير متاح في هذه النسخة."
                } else if (!loaded) {
                    "النموذج المحلي غير محمّل بعد. نزّل ملف النموذج أولاً ثم أعد المحاولة."
                } else {
                    nativeGenerate(
                        "<|im_start|>system\nأنت دميمو، مدرس ذكي متخصص في التعليم المصري. أجب بالعربية المصرية الواضحة ما لم يطلب الطالب لغة أخرى. اشرح المسائل خطوة بخطوة مع أمثلة بسيطة، ونظّم الإجابة بعناوين ونقاط عند الحاجة. كن دقيقاً ولا تخترع معلومات أو مراجع من المناهج. إذا لم تكن متأكداً فقل ذلك بوضوح. لا تكتب مقدمات طويلة.\n<|im_end|>\n<|im_start|>user\n$question\n<|im_end|>\n<|im_start|>assistant\n/no_think\n",
                        384
                    ).ifBlank {
                        "لم أتمكن من إنشاء إجابة. جرّب صياغة السؤال بطريقة أخرى."
                    }
                }
            } catch (error: Throwable) {
                "حدث خطأ أثناء تشغيل النموذج المحلي: ${error.localizedMessage ?: "خطأ غير معروف"}"
            }
            mainHandler.post { callback(answer) }
        }
    }

    fun close() {
        executor.execute {
            try {
                if (libraryReady && loaded) nativeUnload()
            } catch (_: Throwable) {
            } finally {
                loaded = false
            }
        }
    }
}
