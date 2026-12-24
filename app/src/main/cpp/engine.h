#pragma once
#include <atomic>
#include <functional>
#include <string>
#include <utility>
#include <vector>
#include "llama.h"

/** One loaded model with a single conversation. Not thread-safe except for stop(). */
class Engine {
public:
    static Engine * load(const std::string & backends, const std::string & path, int n_ctx, int n_threads, std::string & error);
    ~Engine();

    /** Generates a reply to (role, content) messages. Returns an error message, or empty on success. */
    std::string generate(const std::vector<std::pair<std::string, std::string>> & messages, int max_tokens,
                         const std::function<void(const std::string &)> & on_text);
    void stop() { cancelled = true; }

private:
    Engine() = default;
    std::string process(const std::vector<llama_token> & tokens, size_t from);

    llama_model * model = nullptr;
    llama_context * ctx = nullptr;
    llama_sampler * sampler = nullptr;
    llama_batch_ext * batch = nullptr;
    std::vector<llama_token> cached;
    std::atomic<bool> cancelled{false};
};
