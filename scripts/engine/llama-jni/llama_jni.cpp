// JNI bridge for the MoE and small GGUF cleanup models (llama.cpp at the pin in build-llama.ps1).
// Only the four entry points below are exported; everything else is hidden.
#include <jni.h>
#include <string>
#include <vector>
#include <cstring>

#include "llama.h"

#define EXPORT extern "C" __attribute__((visibility("default")))

namespace {

struct Handle {
    llama_model * model = nullptr;
    llama_context * ctx = nullptr;
    const llama_vocab * vocab = nullptr;
    std::string tmpl;
};

std::string jstr(JNIEnv * env, jstring s) {
    if (!s) return {};
    const char * c = env->GetStringUTFChars(s, nullptr);
    std::string out(c);
    env->ReleaseStringUTFChars(s, c);
    return out;
}

} // namespace

// Returns a handle, or 0 when the file does not load.
EXPORT JNIEXPORT jlong JNICALL
Java_app_talkto_cleanup_LlamaCleanup_nativeLoad(JNIEnv * env, jclass, jstring path, jint threads, jint nCtx) {
    static bool backend = false;
    if (!backend) { llama_backend_init(); backend = true; }

    llama_model_params mp = llama_model_default_params();
    mp.load_mode = LLAMA_LOAD_MODE_MMAP;
    mp.n_gpu_layers = 0;
    llama_model * model = llama_model_load_from_file(jstr(env, path).c_str(), mp);
    if (!model) return 0;

    llama_context_params cp = llama_context_default_params();
    cp.n_ctx = nCtx;
    cp.n_batch = nCtx;
    cp.n_threads = threads;
    cp.n_threads_batch = threads;
    llama_context * ctx = llama_init_from_model(model, cp);
    if (!ctx) { llama_model_free(model); return 0; }

    auto * h = new Handle();
    h->model = model;
    h->ctx = ctx;
    h->vocab = llama_model_get_vocab(model);
    const char * t = llama_model_chat_template(model, nullptr);
    h->tmpl = t ? t : "";
    return reinterpret_cast<jlong>(h);
}

// Runs one chat turn (system = the prompt, user = the text) and returns the reply.
// Returns null on failure. A non-empty grammar constrains the reply; an unparsable grammar fails
// (the caller then asks again without one).
EXPORT JNIEXPORT jstring JNICALL
Java_app_talkto_cleanup_LlamaCleanup_nativeRun(JNIEnv * env, jclass, jlong handle, jstring system, jstring user, jint maxTokens, jstring grammar) {
    auto * h = reinterpret_cast<Handle *>(handle);
    if (!h) return nullptr;

    std::string sys = jstr(env, system);
    std::string usr = jstr(env, user);
    std::string gram = jstr(env, grammar);

    llama_chat_message msgs[2] = { { "system", sys.c_str() }, { "user", usr.c_str() } };
    const char * tmpl = h->tmpl.empty() ? nullptr : h->tmpl.c_str();
    std::vector<char> buf(sys.size() + usr.size() + 1024);
    int32_t n = llama_chat_apply_template(tmpl, msgs, 2, true, buf.data(), (int32_t) buf.size());
    if (n < 0) return nullptr;
    if (n > (int32_t) buf.size()) {
        buf.resize(n);
        n = llama_chat_apply_template(tmpl, msgs, 2, true, buf.data(), (int32_t) buf.size());
        if (n < 0) return nullptr;
    }
    std::string prompt(buf.data(), n);
    // Qwen3-style templates think first unless the reply starts with an empty think block.
    if (h->tmpl.find("enable_thinking") != std::string::npos) prompt += "<think>\n\n</think>\n\n";

    std::vector<llama_token> tokens(prompt.size() + 64);
    int32_t nt = llama_tokenize(h->vocab, prompt.c_str(), (int32_t) prompt.size(), tokens.data(), (int32_t) tokens.size(), true, true);
    if (nt < 0) {
        tokens.resize(-nt);
        nt = llama_tokenize(h->vocab, prompt.c_str(), (int32_t) prompt.size(), tokens.data(), (int32_t) tokens.size(), true, true);
    }
    if (nt <= 0 || nt > (int32_t) llama_n_ctx(h->ctx) - maxTokens) return nullptr;

    llama_memory_clear(llama_get_memory(h->ctx), true);
    if (llama_decode(h->ctx, llama_batch_get_one(tokens.data(), nt)) != 0) return nullptr;

    llama_sampler * chain = llama_sampler_chain_init(llama_sampler_chain_default_params());
    if (!gram.empty()) {
        llama_sampler * g = llama_sampler_init_grammar(h->vocab, gram.c_str(), "root");
        if (!g) { llama_sampler_free(chain); return nullptr; }
        llama_sampler_chain_add(chain, g);
    }
    llama_sampler_chain_add(chain, llama_sampler_init_greedy());

    std::string out;
    char piece[256];
    for (int i = 0; i < maxTokens; i++) {
        llama_token id = llama_sampler_sample(chain, h->ctx, -1);
        if (llama_vocab_is_eog(h->vocab, id)) break;
        int32_t len = llama_token_to_piece(h->vocab, id, piece, sizeof(piece), 0, false);
        if (len > 0) out.append(piece, len);
        if (llama_decode(h->ctx, llama_batch_get_one(&id, 1)) != 0) { llama_sampler_free(chain); return nullptr; }
    }
    llama_sampler_free(chain);
    return env->NewStringUTF(out.c_str());
}

EXPORT JNIEXPORT void JNICALL
Java_app_talkto_cleanup_LlamaCleanup_nativeFree(JNIEnv *, jclass, jlong handle) {
    auto * h = reinterpret_cast<Handle *>(handle);
    if (!h) return;
    llama_free(h->ctx);
    llama_model_free(h->model);
    delete h;
}

EXPORT JNIEXPORT jstring JNICALL
Java_app_talkto_cleanup_LlamaCleanup_nativeSystemInfo(JNIEnv * env, jclass) {
    return env->NewStringUTF(llama_print_system_info());
}
