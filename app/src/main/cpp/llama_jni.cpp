#include <jni.h>
#include <string>
#include <vector>
#include <thread>
#include <algorithm>
#include "llama.h"

static llama_model *model = nullptr;
static llama_context *ctx = nullptr;
static std::string loaded;

extern "C" JNIEXPORT jboolean JNICALL
Java_app_arabizer_Llama_load(JNIEnv *env, jclass, jstring path) {
    llama_backend_init();
    const char *p = env->GetStringUTFChars(path, nullptr);
    if (ctx && loaded == p) { env->ReleaseStringUTFChars(path, p); return JNI_TRUE; }
    if (ctx) { llama_free(ctx); llama_model_free(model); ctx = nullptr; model = nullptr; }
    loaded = p;
    model = llama_model_load_from_file(p, llama_model_default_params());
    env->ReleaseStringUTFChars(path, p);
    if (!model) return JNI_FALSE;
    llama_context_params cp = llama_context_default_params();
    cp.n_ctx = 1024;
    cp.n_batch = 1024;
    cp.n_threads = cp.n_threads_batch = std::max(2, std::min(4, (int) std::thread::hardware_concurrency() - 2));
    ctx = llama_init_from_model(model, cp);
    if (!ctx) { llama_model_free(model); model = nullptr; }
    return ctx ? JNI_TRUE : JNI_FALSE;
}

// النص يدخل ويطلع bytes حتى ما تخرب الإيموجي بـModified UTF-8
extern "C" JNIEXPORT jbyteArray JNICALL
Java_app_arabizer_Llama_run(JNIEnv *env, jclass, jbyteArray input) {
    if (!ctx) return nullptr;
    std::string user(env->GetArrayLength(input), 0);
    env->GetByteArrayRegion(input, 0, (jsize) user.size(), (jbyte *) &user[0]);
    llama_chat_message msg = {"user", user.c_str()};
    std::vector<char> prompt(user.size() + 1024);
    int n = llama_chat_apply_template(llama_model_chat_template(model, nullptr), &msg, 1, true,
                                      prompt.data(), (int) prompt.size());
    if (n < 0 || n > (int) prompt.size()) return nullptr;
    const llama_vocab *vocab = llama_model_get_vocab(model);
    std::vector<llama_token> tokens(n + 8);
    int count = llama_tokenize(vocab, prompt.data(), n, tokens.data(), (int) tokens.size(), true, true);
    if (count <= 0 || count > 700) return nullptr;
    llama_memory_clear(llama_get_memory(ctx), true);
    llama_sampler *sampler = llama_sampler_init_greedy();
    std::string out;
    bool done = false;
    llama_batch batch = llama_batch_get_one(tokens.data(), count);
    llama_token next;
    for (int i = 0; i < 300 && llama_decode(ctx, batch) == 0; i++) {
        next = llama_sampler_sample(sampler, ctx, -1);
        if (llama_vocab_is_eog(vocab, next)) { done = true; break; }
        char piece[256];
        int len = llama_token_to_piece(vocab, next, piece, sizeof piece, 0, false);
        if (len > 0) out.append(piece, len);
        batch = llama_batch_get_one(&next, 1);
    }
    llama_sampler_free(sampler);
    if (!done) return nullptr; // ترجمة مقطوعة ما ننفعها
    jbyteArray result = env->NewByteArray((jsize) out.size());
    env->SetByteArrayRegion(result, 0, (jsize) out.size(), (const jbyte *) out.data());
    return result;
}
