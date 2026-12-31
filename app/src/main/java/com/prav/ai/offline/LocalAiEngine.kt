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
    private val nativeLock = Any()

    external fun nativeLoad(path: String): Boolean
    external fun nativeGenerate(prompt: String, maxTokens: Int): String
    external fun nativeUnload()

    fun loadAsync(context: Context, callback: (Boolean) -> Unit) {
        executor.execute {
            val success = try {
                val file = getModelFile(context)
                libraryReady && file.isFile && file.length() > 0L &&
                    synchronized(nativeLock) { nativeLoad(file.absolutePath).also { loaded = it } }
            } catch (_: Throwable) {
                loaded = false
                false
            }
            mainHandler.post { callback(success) }
        }
    }

    fun isReady(): Boolean = loaded

    fun askBlocking(question: String): String = synchronized(nativeLock) {
        if (!libraryReady) return@synchronized "محرك الذكاء الاصطناعي المحلي غير متاح في هذه النسخة."
        if (!loaded) return@synchronized "النموذج لم يجهز بعد. انتظر اكتمال تحميله ثم أعد المحاولة."
        nativeGenerate(
            "<|im_start|>system\\nأنت دميمو، مساعد تعليمي مصري. أجب بالعربية الواضحة وبشرح مناسب للطالب، وكن دقيقاً.\\n<|im_end|>\\n<|im_start|>user\\n$question\\n<|im_end|>\\n<|im_start|>assistant\\n",
            384
        ).ifBlank { "لم أتمكن من إنشاء إجابة. جرّب صياغة السؤال بطريقة أخرى." }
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
                        "<|im_start|>system\nأنت دميمو، مساعد تعليمي عربي داخل PRAV AI. أجب بالعربية المصرية الواضحة، واشرح خطوة بخطوة عند الحاجة، وكن دقيقاً ولا تخترع معلومات. إذا كان السؤال بالإنجليزية فأجب بالإنجليزية.\n<|im_end|>\n<|im_start|>user\n$question\n<|im_end|>\n<|im_start|>assistant\n",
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
                if (libraryReady && loaded) synchronized(nativeLock) { nativeUnload() }
            } catch (_: Throwable) {
            } finally {
                loaded = false
            }
        }
    }
}
