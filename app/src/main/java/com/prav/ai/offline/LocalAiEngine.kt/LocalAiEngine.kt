package com.prav.ai.offline

import android.content.Context
import java.io.File
import java.util.concurrent.Executors

class LocalAiEngine {

    companion object {
        init {
            System.loadLibrary("pravllama")
        }

        fun getModelFile(context: Context): File {
            return File(
                context.filesDir,
                "models/model.gguf"
            )
        }
    }

    external fun nativeLoad(path: String): Boolean

    external fun nativeGenerate(
        prompt: String,
        maxTokens: Int
    ): String

    external fun nativeUnload()

    private val executor = Executors.newSingleThreadExecutor()

    fun loadAsync(
        context: Context,
        callback: (Boolean) -> Unit
    ) {
        executor.execute {
            val file = getModelFile(context)

            val success = file.exists() &&
                    nativeLoad(file.absolutePath)

            callback(success)
        }
    }

    fun askAsync(
        question: String,
        callback: (String) -> Unit
    ) {
        executor.execute {
            callback(nativeGenerate(question, 384))
        }
    }

    fun close() {
        executor.execute {
            nativeUnload()
        }
    }
}
