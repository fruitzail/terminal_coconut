#include "engine.h"
#include <algorithm>

static constexpr int BATCH = 512;

/** Length of the longest prefix of s that does not end inside a UTF-8 sequence. */
static size_t complete_utf8(const std::string & s) {
    for (size_t back = 1; back <= 4 && back <= s.size(); back++) {
        const unsigned char c = s[s.size() - back];
        if ((c & 0xC0) == 0x80) continue;
        const size_t need = c >= 0xF0 ? 4 : c >= 0xE0 ? 3 : c >= 0xC0 ? 2 : 1;
        return need > back ? s.size() - back : s.size();
    }
    return s.size();
}

Engine * Engine::load(const std::string & backends, const std::string & path, int n_ctx, int n_threads, std::string & error) {
    static const bool ready = [&] { ggml_backend_load_all_from_path(backends.c_str()); llama_backend_init(); return true; }();
    (void) ready;
    auto * e = new Engine();
    auto mp = llama_model_default_params();
    mp.n_gpu_layers = 0;
    e->model = llama_model_load_from_file(path.c_str(), mp);
    if (!e->model) { error = "This file is not a model llama.cpp can load."; delete e; return nullptr; }
    auto cp = llama_context_default_params();
    cp.n_ctx = n_ctx;
    cp.n_batch = BATCH;
    cp.n_threads = n_threads;
    cp.n_threads_batch = n_threads;
    e->ctx = llama_init_from_model(e->model, cp);
    if (!e->ctx) { error = "Not enough memory for this model."; delete e; return nullptr; }
    llama_set_abort_callback(e->ctx, [](void * d) { return static_cast<Engine *>(d)->cancelled.load(); }, e);
    e->batch = llama_batch_ext_init(e->ctx);
    e->sampler = llama_sampler_chain_init(llama_sampler_chain_default_params());
    // Low temperature: a wrong flag in a shell command costs more than a dull sentence.
    llama_sampler_chain_add(e->sampler, llama_sampler_init_min_p(0.05f, 1));
    llama_sampler_chain_add(e->sampler, llama_sampler_init_temp(0.3f));
    llama_sampler_chain_add(e->sampler, llama_sampler_init_dist(LLAMA_DEFAULT_SEED));
    return e;
}

Engine::~Engine() {
    if (sampler) llama_sampler_free(sampler);
    if (batch) llama_batch_ext_free(batch);
    if (ctx) llama_free(ctx);
    if (model) llama_model_free(model);
}

std::string Engine::process(const std::vector<llama_token> & tokens, size_t from) {
    for (size_t at = from; at < tokens.size(); at += BATCH) {
        const size_t end = std::min(tokens.size(), at + BATCH);
        llama_batch_ext_clear(batch);
        for (size_t i = at; i < end; i++) {
            const int32_t idx = llama_batch_ext_add_token(batch, 0, tokens[i]);
            if (idx < 0) return "Could not queue the prompt.";
            const llama_pos pos = static_cast<llama_pos>(i);
            llama_batch_ext_set_pos(batch, idx, &pos);
        }
        llama_batch_ext_set_output_logits(batch, static_cast<int32_t>(end - at) - 1, true);
        const int ret = llama_process(ctx, LLAMA_PROCESS_TYPE_DECODE, batch);
        if (cancelled) return "";
        if (ret != 0) return "The model failed while reading the prompt (" + std::to_string(ret) + ").";
    }
    return "";
}

std::string Engine::generate(const std::vector<std::pair<std::string, std::string>> & messages, int max_tokens,
                             const std::function<void(const std::string &)> & on_text) {
    cancelled = false;
    std::vector<llama_chat_message> chat;
    size_t chars = 256;
    for (auto & m : messages) { chat.push_back({m.first.c_str(), m.second.c_str()}); chars += 2 * (m.second.size() + 64); }
    std::string prompt(chars, '\0');
    const char * tmpl = llama_model_chat_template(model, nullptr);
    int len = llama_chat_apply_template(tmpl ? tmpl : "chatml", chat.data(), chat.size(), true, prompt.data(), (int) prompt.size());
    // Templates outside llama.cpp's built-in list return < 0; ChatML is the closest common format.
    if (len < 0) len = llama_chat_apply_template("chatml", chat.data(), chat.size(), true, prompt.data(), (int) prompt.size());
    if (len < 0 || len > (int) prompt.size()) return "Could not format the conversation for this model.";
    prompt.resize(len);

    const llama_vocab * vocab = llama_model_get_vocab(model);
    const int n = -llama_tokenize(vocab, prompt.c_str(), len, nullptr, 0, true, true);
    if (n <= 0) return "Could not tokenize the conversation.";
    std::vector<llama_token> tokens(n);
    llama_tokenize(vocab, prompt.c_str(), len, tokens.data(), n, true, true);
    const int n_ctx = (int) llama_n_ctx(ctx);
    if (n + 64 > n_ctx) return "This conversation is too long for the model. Start a new chat.";

    // Keep the shared prefix, but always re-read one token so there are logits to sample from.
    size_t keep = 0;
    while (keep < cached.size() && keep + 1 < tokens.size() && cached[keep] == tokens[keep]) keep++;
    auto * memory = llama_get_memory(ctx);
    if (!llama_memory_seq_rm(memory, 0, (llama_pos) keep, -1)) { llama_memory_clear(memory, true); keep = 0; }
    cached.clear();

    std::string pending;
    std::string error = process(tokens, keep);
    for (int i = 0; error.empty() && !cancelled && i < max_tokens && (int) tokens.size() < n_ctx; i++) {
        const llama_token t = llama_sampler_sample(sampler, ctx, -1);
        if (llama_vocab_is_eog(vocab, t)) break;
        char buf[512];
        const int k = llama_token_to_piece(vocab, t, buf, sizeof buf, 0, false);
        if (k > 0) pending.append(buf, k);
        const size_t whole = complete_utf8(pending);
        if (whole > 0) { on_text(pending.substr(0, whole)); pending.erase(0, whole); }
        tokens.push_back(t);
        error = process(tokens, tokens.size() - 1);
    }
    // After a stop or failure the cache contents are uncertain, so the next turn starts clean.
    if (error.empty() && !cancelled) cached = tokens; else llama_memory_clear(memory, true);
    return error;
}
