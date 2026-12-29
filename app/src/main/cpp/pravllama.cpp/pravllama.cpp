#include <jni.h>
#include <string>
#include <vector>
#include <mutex>
#include <android/log.h>
#include "llama.h"

#define TAG "PRAV_AI"
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, TAG, __VA_ARGS__)

static llama_model* model = nullptr;
static llama_context* ctx = nullptr;
static std::mutex engine_mutex;

extern "C"
JNIEXPORT jboolean JNICALL
Java_com_prav_ai_offline_LocalAiEngine_nativeLoad(
        JNIEnv* env,
        jobject,
        jstring path) {

    std::lock_guard<std::mutex> lock(engine_mutex);

    const char* filePath = env->GetStringUTFChars(path, nullptr);

    if (ctx) {
        llama_free(ctx);
        ctx = nullptr;
    }

    if (model) {
        llama_model_free(model);
        model = nullptr;
    }

    llama_model_params model_params = llama_model_default_params();

    model = llama_model_load_from_file(
            filePath,
            model_params
    );

    env->ReleaseStringUTFChars(path, filePath);

    if (!model) {
        LOGE("Model loading failed");
        return JNI_FALSE;
    }

    llama_context_params params = llama_context_default_params();
    params.n_ctx = 2048;
    params.n_batch = 512;

    ctx = llama_init_from_model(model, params);

    if (!ctx) {
        llama_model_free(model);
        model = nullptr;
        LOGE("Context initialization failed");
        return JNI_FALSE;
    }

    return JNI_TRUE;
}

extern "C"
JNIEXPORT jstring JNICALL
Java_com_prav_ai_offline_LocalAiEngine_nativeGenerate(
        JNIEnv* env,
        jobject,
        jstring prompt,
        jint maxTokens) {

    std::lock_guard<std::mutex> lock(engine_mutex);

    if (!model || !ctx) {
        return env->NewStringUTF(
                "النموذج غير جاهز. حمّله أولاً."
        );
    }

    const char* input = env->GetStringUTFChars(prompt, nullptr);
    std::string text(input);
    env->ReleaseStringUTFChars(prompt, input);

    const llama_vocab* vocab = llama_model_get_vocab(model);

    std::vector<llama_token> tokens(
            text.size() + 16
    );

    int n_tokens = llama_tokenize(
            vocab,
            text.c_str(),
            text.size(),
            tokens.data(),
            tokens.size(),
            true,
            true
    );

    if (n_tokens < 0) {
        tokens.resize(-n_tokens);

        n_tokens = llama_tokenize(
                vocab,
                text.c_str(),
                text.size(),
                tokens.data(),
                tokens.size(),
                true,
                true
        );
    }

    if (n_tokens <= 0) {
        return env->NewStringUTF("تعذر قراءة السؤال.");
    }

    tokens.resize(n_tokens);

    llama_memory_clear(
            llama_get_memory(ctx),
            true
    );

    llama_batch batch = llama_batch_get_one(
            tokens.data(),
            tokens.size()
    );

    if (llama_decode(ctx, batch) != 0) {
        return env->NewStringUTF("حدث خطأ أثناء معالجة السؤال.");
    }

    llama_sampler* sampler = llama_sampler_chain_init(
            llama_sampler_chain_default_params()
    );

    llama_sampler_chain_add(
            sampler,
            llama_sampler_init_temp(0.7f)
    );

    llama_sampler_chain_add(
            sampler,
            llama_sampler_init_dist(1234)
    );

    std::string answer;

    for (int i = 0; i < maxTokens; i++) {

        llama_token token = llama_sampler_sample(
                sampler,
                ctx,
                -1
        );

        if (llama_vocab_is_eog(vocab, token)) {
            break;
        }

        char piece[256];

        int length = llama_token_to_piece(
                vocab,
                token,
                piece,
                sizeof(piece),
                0,
                true
        );

        if (length > 0) {
            answer.append(piece, length);
        }

        batch = llama_batch_get_one(&token, 1);

        if (llama_decode(ctx, batch) != 0) {
            break;
        }
    }

    llama_sampler_free(sampler);

    return env->NewStringUTF(answer.c_str());
}

extern "C"
JNIEXPORT void JNICALL
Java_com_prav_ai_offline_LocalAiEngine_nativeUnload(
        JNIEnv*,
        jobject) {

    std::lock_guard<std::mutex> lock(engine_mutex);

    if (ctx) {
        llama_free(ctx);
        ctx = nullptr;
    }

    if (model) {
        llama_model_free(model);
        model = nullptr;
    }
}
