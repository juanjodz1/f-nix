// Puente JNI entre Kotlin (com.fenixasistente.app.llm.LlamaNativo) y llama.cpp.
// Mantiene el modelo cargado y reutiliza la caché KV del inicio común del prompt
// (el prompt de sistema), para no recalcularlo en cada pregunta.

#include <jni.h>
#include <android/log.h>
#include <string>
#include <vector>
#include <algorithm>

#include "llama.h"

#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, "Fenix", __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, "Fenix", __VA_ARGS__)

namespace {

struct Sesion {
    llama_model * modelo = nullptr;
    llama_context * ctx = nullptr;
    const llama_vocab * vocab = nullptr;
    llama_batch_ext * lote = nullptr;
    int32_t tam_lote = 512;
    std::vector<llama_token> en_cache;   // tokens que ya están en la caché KV (secuencia 0)
};

std::string a_utf8(JNIEnv * env, jstring s) {
    if (s == nullptr) return {};
    // GetStringUTFChars da "UTF-8 modificado" (rompe emojis); pedimos los bytes reales con String.getBytes("UTF-8").
    jclass clase = env->GetObjectClass(s);
    jmethodID getBytes = env->GetMethodID(clase, "getBytes", "(Ljava/lang/String;)[B");
    jstring utf8 = env->NewStringUTF("UTF-8");
    auto bytes = (jbyteArray) env->CallObjectMethod(s, getBytes, utf8);
    jsize n = env->GetArrayLength(bytes);
    std::string r(n, '\0');
    env->GetByteArrayRegion(bytes, 0, n, reinterpret_cast<jbyte *>(r.data()));
    env->DeleteLocalRef(bytes);
    env->DeleteLocalRef(utf8);
    env->DeleteLocalRef(clase);
    return r;
}

// Cuántos bytes del final forman un carácter UTF-8 incompleto (para no partir letras como "ñ" o emojis).
size_t incompletos_al_final(const std::string & s) {
    size_t n = s.size();
    for (size_t i = 1; i <= std::min<size_t>(3, n); ++i) {
        auto c = static_cast<unsigned char>(s[n - i]);
        if ((c & 0xC0) == 0x80) continue;                 // byte de continuación
        size_t largo = (c & 0x80) == 0 ? 1 : (c & 0xE0) == 0xC0 ? 2 : (c & 0xF0) == 0xE0 ? 3 : 4;
        return largo > i ? i : 0;
    }
    return 0;
}

// Procesa tokens[desde..] en trozos del tamaño del lote; pide logits solo del último.
bool procesar(Sesion * s, const std::vector<llama_token> & tokens, size_t desde) {
    for (size_t i = desde; i < tokens.size(); i += s->tam_lote) {
        size_t fin = std::min(tokens.size(), i + s->tam_lote);
        llama_batch_ext_clear(s->lote);
        for (size_t j = i; j < fin; ++j) {
            int32_t idx = llama_batch_ext_add_token(s->lote, 0, tokens[j]);
            llama_pos pos = (llama_pos) j;
            llama_batch_ext_set_pos(s->lote, idx, &pos);
            if (j == tokens.size() - 1) llama_batch_ext_set_output_logits(s->lote, idx, true);
        }
        if (llama_process(s->ctx, LLAMA_PROCESS_TYPE_DECODE, s->lote) != 0) return false;
    }
    return true;
}

}  // namespace

extern "C" JNIEXPORT jlong JNICALL
Java_com_fenixasistente_app_llm_LlamaNativo_nCargar(JNIEnv * env, jobject, jstring jruta, jint hilos, jint contexto) {
    static bool iniciado = false;
    if (!iniciado) { llama_backend_init(); iniciado = true; }

    std::string ruta = a_utf8(env, jruta);
    auto mp = llama_model_default_params();
    llama_model * modelo = llama_model_load_from_file(ruta.c_str(), mp);
    if (!modelo) { LOGE("no se pudo cargar %s", ruta.c_str()); return 0; }

    auto cp = llama_context_default_params();
    cp.n_ctx = (uint32_t) contexto;
    cp.n_batch = 512;
    cp.n_threads = hilos;
    cp.n_threads_batch = hilos;
    llama_context * ctx = llama_init_from_model(modelo, cp);
    if (!ctx) { LOGE("no se pudo crear el contexto"); llama_model_free(modelo); return 0; }

    auto * s = new Sesion();
    s->modelo = modelo;
    s->ctx = ctx;
    s->vocab = llama_model_get_vocab(modelo);
    s->lote = llama_batch_ext_init(ctx);
    LOGI("modelo cargado: %s (ctx %d, %d hilos)", ruta.c_str(), contexto, hilos);
    return reinterpret_cast<jlong>(s);
}

extern "C" JNIEXPORT jint JNICALL
Java_com_fenixasistente_app_llm_LlamaNativo_nGenerar(JNIEnv * env, jobject, jlong ptr, jstring jprompt,
                                              jstring jgramatica, jint max_tokens, jobject receptor) {
    auto * s = reinterpret_cast<Sesion *>(ptr);
    if (!s) return -1;
    std::string prompt = a_utf8(env, jprompt);

    // 1) Tokenizar. El prompt ya trae los marcadores ChatML, así que se interpretan como especiales.
    int n = -llama_tokenize(s->vocab, prompt.c_str(), (int32_t) prompt.size(), nullptr, 0, false, true);
    std::vector<llama_token> tokens(n);
    if (llama_tokenize(s->vocab, prompt.c_str(), (int32_t) prompt.size(), tokens.data(), n, false, true) < 0) return -2;
    const int n_ctx = (int) llama_n_ctx(s->ctx);
    if ((int) tokens.size() + max_tokens > n_ctx) {
        LOGE("prompt demasiado largo: %zu tokens", tokens.size());
        return -3;
    }

    // 2) Reutilizar la parte de la caché que coincide con el inicio de este prompt.
    size_t comun = 0;
    while (comun < s->en_cache.size() && comun < tokens.size() && s->en_cache[comun] == tokens[comun]) ++comun;
    if (tokens.empty()) return -2;
    if (comun == tokens.size()) --comun;   // hace falta procesar al menos un token para tener logits
    llama_memory_seq_rm(llama_get_memory(s->ctx), 0, (llama_pos) comun, -1);
    s->en_cache.assign(tokens.begin(), tokens.begin() + (long) comun);
    if (!procesar(s, tokens, comun)) { s->en_cache.clear(); return -4; }
    s->en_cache = tokens;

    // 3) Muestreo: gramática (si hay) + top-p 0.9 + temperatura 0.3, como el asistente del PC.
    auto sp = llama_sampler_chain_default_params();
    llama_sampler * cadena = llama_sampler_chain_init(sp);
    if (jgramatica != nullptr) {
        std::string g = a_utf8(env, jgramatica);
        llama_sampler * gram = llama_sampler_init_grammar(s->vocab, g.c_str(), "root");
        if (!gram) { LOGE("gramática inválida"); llama_sampler_free(cadena); return -5; }
        llama_sampler_chain_add(cadena, gram);
    }
    llama_sampler_chain_add(cadena, llama_sampler_init_top_p(0.9f, 1));
    llama_sampler_chain_add(cadena, llama_sampler_init_temp(0.3f));
    llama_sampler_chain_add(cadena, llama_sampler_init_dist(LLAMA_DEFAULT_SEED));

    jclass clase = env->GetObjectClass(receptor);
    jmethodID recibir = env->GetMethodID(clase, "recibir", "([B)Z");

    std::string pendiente;   // bytes de un carácter UTF-8 aún incompleto
    int generados = 0;
    bool seguir = true;
    while (seguir && generados < max_tokens) {
        llama_token t = llama_sampler_sample(cadena, s->ctx, -1);
        if (llama_vocab_is_eog(s->vocab, t)) break;
        ++generados;

        char buf[256];
        int m = llama_token_to_piece(s->vocab, t, buf, sizeof(buf), 0, false);
        if (m > 0) pendiente.append(buf, m);
        size_t corte = pendiente.size() - incompletos_al_final(pendiente);
        if (corte > 0) {
            jbyteArray arr = env->NewByteArray((jsize) corte);
            env->SetByteArrayRegion(arr, 0, (jsize) corte, reinterpret_cast<const jbyte *>(pendiente.data()));
            seguir = env->CallBooleanMethod(receptor, recibir, arr);
            env->DeleteLocalRef(arr);
            pendiente.erase(0, corte);
            if (env->ExceptionCheck()) { env->ExceptionClear(); seguir = false; }
        }

        // Meter el token nuevo en la caché para el siguiente paso.
        s->en_cache.push_back(t);
        llama_batch_ext_clear(s->lote);
        int32_t idx = llama_batch_ext_add_token(s->lote, 0, t);
        llama_pos pos = (llama_pos) (s->en_cache.size() - 1);
        llama_batch_ext_set_pos(s->lote, idx, &pos);
        llama_batch_ext_set_output_logits(s->lote, idx, true);
        if (llama_process(s->ctx, LLAMA_PROCESS_TYPE_DECODE, s->lote) != 0) { generados = -6; break; }
    }
    env->DeleteLocalRef(clase);
    llama_sampler_free(cadena);
    return generados;
}

extern "C" JNIEXPORT void JNICALL
Java_com_fenixasistente_app_llm_LlamaNativo_nLiberar(JNIEnv *, jobject, jlong ptr) {
    auto * s = reinterpret_cast<Sesion *>(ptr);
    if (!s) return;
    llama_batch_ext_free(s->lote);
    llama_free(s->ctx);
    llama_model_free(s->modelo);
    delete s;
    LOGI("modelo liberado");
}
