#include <jni.h>
#include "engine.h"

// Text crosses as UTF-8 byte arrays: JNI's modified UTF-8 aborts on emoji.
static std::string bytes(JNIEnv * env, jbyteArray a) {
    std::string s(env->GetArrayLength(a), '\0');
    env->GetByteArrayRegion(a, 0, (jsize) s.size(), reinterpret_cast<jbyte *>(s.data()));
    return s;
}
static jbyteArray bytes(JNIEnv * env, const std::string & s) {
    jbyteArray a = env->NewByteArray((jsize) s.size());
    if (a) env->SetByteArrayRegion(a, 0, (jsize) s.size(), reinterpret_cast<const jbyte *>(s.data()));
    return a;
}

extern "C" JNIEXPORT jlong JNICALL
Java_app_coconut_llm_NativeLlm_load(JNIEnv * env, jobject, jbyteArray backends, jbyteArray path, jint n_ctx, jint n_threads) {
    std::string error;
    Engine * e = Engine::load(bytes(env, backends), bytes(env, path), n_ctx, n_threads, error);
    if (!e) env->ThrowNew(env->FindClass("java/io/IOException"), error.c_str());
    return reinterpret_cast<jlong>(e);
}

extern "C" JNIEXPORT jbyteArray JNICALL
Java_app_coconut_llm_NativeLlm_generate(JNIEnv * env, jobject, jlong handle, jobjectArray roles, jobjectArray contents, jint max_tokens, jobject sink) {
    std::vector<std::pair<std::string, std::string>> messages;
    for (jsize i = 0; i < env->GetArrayLength(roles); i++) {
        auto r = (jbyteArray) env->GetObjectArrayElement(roles, i);
        auto c = (jbyteArray) env->GetObjectArrayElement(contents, i);
        messages.emplace_back(bytes(env, r), bytes(env, c));
        env->DeleteLocalRef(r);
        env->DeleteLocalRef(c);
    }
    auto * engine = reinterpret_cast<Engine *>(handle);
    jmethodID on_text = env->GetMethodID(env->GetObjectClass(sink), "onText", "([B)V");
    const std::string error = engine->generate(messages, max_tokens, [&](const std::string & text) {
        if (env->ExceptionCheck()) return;
        jbyteArray a = bytes(env, text);
        env->CallVoidMethod(sink, on_text, a);
        if (env->ExceptionCheck()) engine->stop(); else env->DeleteLocalRef(a);
    });
    return env->ExceptionCheck() ? nullptr : bytes(env, error);
}

extern "C" JNIEXPORT void JNICALL
Java_app_coconut_llm_NativeLlm_stop(JNIEnv *, jobject, jlong handle) { reinterpret_cast<Engine *>(handle)->stop(); }

extern "C" JNIEXPORT void JNICALL
Java_app_coconut_llm_NativeLlm_free(JNIEnv *, jobject, jlong handle) { delete reinterpret_cast<Engine *>(handle); }
