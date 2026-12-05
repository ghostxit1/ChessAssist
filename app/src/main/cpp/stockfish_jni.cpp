#include <jni.h>
#include <string>
#include <vector>
#include <thread>
#include <mutex>
#include <condition_variable>
#include <atomic>
#include <android/log.h>

#include "uci.h"
#include "search.h"
#include "thread.h"
#include "tt.h"
#include "syzygy/tbprobe.h"

#define LOG_TAG "ChessAssist_JNI"
#define LOGD(...) __android_log_print(ANDROID_LOG_DEBUG, LOG_TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)

using namespace Stockfish;

static std::mutex engine_mutex;
static std::condition_variable engine_cv;
static std::atomic<bool> engine_running{false};
static std::atomic<bool> search_stopped{false};
static std::thread search_thread;
static std::string last_best_move;
static std::string last_ponder_move;
static int last_depth = 0;
static int last_multipv = 1;
static int last_elo = 0;
static Position pos;
static Search::LimitsType limits;
static StateInfoPtr states[256];

// Callback interface
static JavaVM* g_jvm = nullptr;
static jobject g_callback = nullptr;
static jmethodID g_on_best_move = nullptr;
static jmethodID g_on_info = nullptr;

extern "C" JNIEXPORT jint JNICALL JNI_OnLoad(JavaVM* vm, void* reserved) {
    g_jvm = vm;
    JNIEnv* env;
    if (vm->GetEnv(reinterpret_cast<void**>(&env), JNI_VERSION_1_6) != JNI_OK) {
        return JNI_ERR;
    }
    return JNI_VERSION_1_6;
}

static void java_callback_on_best_move(JNIEnv* env, const std::string& move, const std::string& ponder) {
    if (g_callback && g_on_best_move) {
        jstring jmove = env->NewStringUTF(move.c_str());
        jstring jponder = env->NewStringUTF(ponder.c_str());
        env->CallVoidMethod(g_callback, g_on_best_move, jmove, jponder);
        env->DeleteLocalRef(jmove);
        env->DeleteLocalRef(jponder);
    }
}

static void java_callback_on_info(JNIEnv* env, int depth, int seldepth, int score_cp, int score_mate,
                                   uint64_t nodes, uint64_t nps, uint64_t tbhits, int time_ms,
                                   const std::string& pv, int multipv) {
    if (g_callback && g_on_info) {
        jstring jpv = env->NewStringUTF(pv.c_str());
        env->CallVoidMethod(g_callback, g_on_info, depth, seldepth, score_cp, score_mate,
                           static_cast<jlong>(nodes), static_cast<jlong>(nps), static_cast<jlong>(tbhits),
                           time_ms, jpv, multipv);
        env->DeleteLocalRef(jpv);
    }
}

static void uci_info_handler(const Search::Info& info) {
    JNIEnv* env;
    bool attached = false;
    if (g_jvm->GetEnv(reinterpret_cast<void**>(&env), JNI_VERSION_1_6) != JNI_OK) {
        if (g_jvm->AttachCurrentThread(&env, nullptr) != JNI_OK) {
            return;
        }
        attached = true;
    }

    std::string pv_str;
    for (const auto& move : info.pv) {
        if (!pv_str.empty()) pv_str += " ";
        pv_str += UCI::move(move, info.pos.is_chess960());
    }

    int score_cp = 0;
    int score_mate = 0;
    if (info.score) {
        if (info.score->type() == Value::VALUE_NONE) {
            score_cp = 0;
        } else if (info.score->type() == Value::VALUE_MATE) {
            score_mate = info.score->mate();
        } else {
            score_cp = info.score->cp();
        }
    }

    java_callback_on_info(env, info.depth, info.seldepth, score_cp, score_mate,
                          info.nodes, info.nps, info.tbhits, info.time, pv_str, info.multiPV);

    if (attached) g_jvm->DetachCurrentThread();
}

static void search_worker(const std::string& fen, int depth, int elo, int multipv) {
    JNIEnv* env;
    bool attached = false;
    if (g_jvm->GetEnv(reinterpret_cast<void**>(&env), JNI_VERSION_1_6) != JNI_OK) {
        if (g_jvm->AttachCurrentThread(&env, nullptr) != JNI_OK) {
            return;
        }
        attached = true;
    }

    std::unique_lock<std::mutex> lock(engine_mutex);
    search_stopped = false;
    engine_running = true;

    // Set up position
    pos.set(fen, true, Threads.main(), &states[0]);

    // Configure limits
    limits = Search::LimitsType();
    limits.depth = depth > 0 ? depth : 0;
    limits.nodes = 0;
    limits.mate = 0;
    limits.movetime = 0;
    limits.time = TimePoint(0);
    limits.inc = 0;
    limits.nuance = 0;
    limits.perft = false;

    // ELO limitation (approximate via depth/nodes scaling)
    if (elo > 0 && elo < 3000) {
        int elo_depth = std::max(1, (elo - 1000) / 150);
        if (depth <= 0 || elo_depth < depth) {
            limits.depth = elo_depth;
        }
    }

    limits.infinite = (depth <= 0 && elo <= 0);

    // MultiPV
    Threads.set(multipv > 0 ? multipv : 1);

    // Register info handler
    Search::Signals.stop = false;
    Search::Signals.stopOnPonderhit = false;

    lock.unlock();

    // Start search
    Search::init();
    Search::Position pos_copy = pos;
    Search::SearchStack stack[256];
    Search::StateStackPtr states_ptr[256];
    for (int i = 0; i < 256; ++i) states_ptr[i] = &states[i];

    Search::ThreadData thread_data;
    thread_data.mainThread = true;
    thread_data.idx = 0;
    thread_data.thread = std::thread();

    Search::search(thread_data, pos_copy, &stack[0], states_ptr, limits);

    lock.lock();
    engine_running = false;

    // Get best move
    Move best = Search::rootMoves.empty() ? MOVE_NONE : Search::rootMoves[0].pv[0];
    Move ponder = Search::rootMoves.empty() ? MOVE_NONE : (Search::rootMoves[0].pv.size() > 1 ? Search::rootMoves[0].pv[1] : MOVE_NONE);

    if (best != MOVE_NONE) {
        last_best_move = UCI::move(best, pos.is_chess960());
    }
    if (ponder != MOVE_NONE) {
        last_ponder_move = UCI::move(ponder, pos.is_chess960());
    }

    java_callback_on_best_move(env, last_best_move, last_ponder_move);

    if (attached) g_jvm->DetachCurrentThread();
}

extern "C" JNIEXPORT void JNICALL
Java_com_chessassist_app_engine_StockfishEngine_nativeStartEngine(JNIEnv* env, jobject thiz, jobject callback) {
    g_callback = env->NewGlobalRef(callback);
    jclass cls = env->GetObjectClass(callback);
    g_on_best_move = env->GetMethodID(cls, "onBestMove", "(Ljava/lang/String;Ljava/lang/String;)V");
    g_on_info = env->GetMethodID(cls, "onInfo", "(IIIIJJJJILjava/lang/String;I)V");

    // Initialize Stockfish
    Threads.init();
    TT.resize(64); // 64MB transposition table
    Syzygy::Tablebases::init("");
    Bitboards::init();
    Position::init();
    Bitbases::init();
    Search::init();
    Eval::NNUE::init("");

    LOGD("Stockfish engine initialized");
}

extern "C" JNIEXPORT void JNICALL
Java_com_chessassist_app_engine_StockfishEngine_nativeStopEngine(JNIEnv* env, jobject thiz) {
    Search::Signals.stop = true;
    search_stopped = true;

    if (search_thread.joinable()) {
        search_thread.join();
    }

    if (g_callback) {
        env->DeleteGlobalRef(g_callback);
        g_callback = nullptr;
    }

    Syzygy::Tablebases::init("");
    Threads.exit();
    Eval::NNUE::shutdown();

    LOGD("Stockfish engine stopped");
}

extern "C" JNIEXPORT void JNICALL
Java_com_chessassist_app_engine_StockfishEngine_nativeSetPosition(JNIEnv* env, jobject thiz, jstring fen) {
    const char* fen_str = env->GetStringUTFChars(fen, nullptr);
    std::string fen_std(fen_str);
    env->ReleaseStringUTFChars(fen, fen_str);

    std::lock_guard<std::mutex> lock(engine_mutex);
    pos.set(fen_std, true, Threads.main(), &states[0]);
    LOGD("Position set: %s", fen_std.c_str());
}

extern "C" JNIEXPORT void JNICALL
Java_com_chessassist_app_engine_StockfishEngine_nativeGo(JNIEnv* env, jobject thiz, jint depth, jint elo, jint multipv) {
    if (engine_running) return;

    std::lock_guard<std::mutex> lock(engine_mutex);
    last_depth = depth;
    last_multipv = multipv > 0 ? multipv : 1;
    last_elo = elo;

    search_thread = std::thread(search_worker, pos.fen(), depth, elo, multipv);
    search_thread.detach();
}

extern "C" JNIEXPORT void JNICALL
Java_com_chessassist_app_engine_StockfishEngine_nativeStopSearch(JNIEnv* env, jobject thiz) {
    Search::Signals.stop = true;
    search_stopped = true;
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_chessassist_app_engine_StockfishEngine_nativeGetLegalMoves(JNIEnv* env, jobject thiz, jstring fen) {
    const char* fen_str = env->GetStringUTFChars(fen, nullptr);
    std::string fen_std(fen_str);
    env->ReleaseStringUTFChars(fen, fen_str);

    Position test_pos;
    StateInfoPtr test_states[256];
    test_pos.set(fen_std, true, Threads.main(), &test_states[0]);

    MoveList moves(test_pos);
    std::string result;

    for (const auto& m : moves) {
        if (!result.empty()) result += ",";
        result += UCI::move(m, test_pos.is_chess960());
    }

    return env->NewStringUTF(result.c_str());
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_chessassist_app_engine_StockfishEngine_nativeGetBestMove(JNIEnv* env, jobject thiz) {
    return env->NewStringUTF(last_best_move.c_str());
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_chessassist_app_engine_StockfishEngine_nativeGetPonderMove(JNIEnv* env, jobject thiz) {
    return env->NewStringUTF(last_ponder_move.c_str());
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_chessassist_app_engine_StockfishEngine_nativeIsEngineRunning(JNIEnv* env, jobject thiz) {
    return engine_running;
}

extern "C" JNIEXPORT void JNICALL
Java_com_chessassist_app_engine_StockfishEngine_nativeSetTTSize(JNIEnv* env, jobject thiz, jint size_mb) {
    TT.resize(size_mb);
    LOGD("TT size set to %d MB", size_mb);
}

extern "C" JNIEXPORT void JNICALL
Java_com_chessassist_app_engine_StockfishEngine_nativeSetThreads(JNIEnv* env, jobject thiz, jint threads) {
    Threads.set(threads);
    LOGD("Thread count set to %d", threads);
}

extern "C" JNIEXPORT void JNICALL
Java_com_chessassist_app_engine_StockfishEngine_nativeSetSyzygyPath(JNIEnv* env, jobject thiz, jstring path) {
    const char* path_str = env->GetStringUTFChars(path, nullptr);
    Syzygy::Tablebases::init(path_str);
    env->ReleaseStringUTFChars(path, path_str);
}