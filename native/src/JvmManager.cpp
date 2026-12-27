#include "JvmManager.hpp"
#include "Logger.hpp"

typedef jint(JNICALL* pfn_JNI_GetCreatedJavaVMs)(JavaVM** vmBuf, jsize bufLen, jsize* nVMs);

namespace Dev1ceNative {

JavaVM* JvmManager::s_JavaVM = nullptr;
JNIEnv* JvmManager::s_JniEnv = nullptr;
jvmtiEnv* JvmManager::s_JvmtiEnv = nullptr;

std::mutex JvmManager::s_HookMutex;
jclass JvmManager::s_CaptureTarget = nullptr;
std::vector<unsigned char> JvmManager::s_CapturedBytes;

jclass JvmManager::s_ReplacementTarget = nullptr;
const unsigned char* JvmManager::s_ReplacementData = nullptr;
jint JvmManager::s_ReplacementLength = 0;
bool JvmManager::s_ReplacementApplied = false;

bool JvmManager::Initialize() {
    HMODULE hJvm = nullptr;
    for (int i = 0; i < 60; ++i) {
        hJvm = GetModuleHandleW(L"jvm.dll");
        if (hJvm) break;
        Sleep(100);
    }

    if (!hJvm) {
        Logger::Log(L"[D-101]");
        return false;
    }

    auto pJNI_GetCreatedJavaVMs = (pfn_JNI_GetCreatedJavaVMs)GetProcAddress(hJvm, "JNI_GetCreatedJavaVMs");
    if (!pJNI_GetCreatedJavaVMs) {
        Logger::Log(L"[D-102]");
        return false;
    }

    jsize nVMs = 0;
    jint res = 0;
    for (int i = 0; i < 60; ++i) {
        res = pJNI_GetCreatedJavaVMs(&s_JavaVM, 1, &nVMs);
        if (res == JNI_OK && nVMs > 0 && s_JavaVM) break;
        Sleep(100);
    }

    if (res != JNI_OK || nVMs == 0 || !s_JavaVM) {
        Logger::Log(L"[D-103]");
        return false;
    }

    res = s_JavaVM->AttachCurrentThread((void**)&s_JniEnv, nullptr);
    if (res != JNI_OK || !s_JniEnv) {
        Logger::Log(L"[D-104]");
        return false;
    }

    res = s_JavaVM->GetEnv((void**)&s_JvmtiEnv, JVMTI_VERSION_1_2);
    if (res != JNI_OK || !s_JvmtiEnv) {
        Logger::Log(L"[D-105]");
        return false;
    }

    jvmtiCapabilities potentialCaps = { 0 };
    jvmtiError err = s_JvmtiEnv->GetPotentialCapabilities(&potentialCaps);
    if (err != JVMTI_ERROR_NONE) {
        Logger::Log(L"[D-106:%d]", err);
        return false;
    }

    if (!potentialCaps.can_retransform_classes) {
        Logger::Log(L"[D-107]");
        return false;
    }

    jvmtiCapabilities neededCaps = { 0 };
    neededCaps.can_retransform_classes = 1;
    neededCaps.can_retransform_any_class = potentialCaps.can_retransform_any_class;
    neededCaps.can_get_bytecodes = potentialCaps.can_get_bytecodes;
    neededCaps.can_generate_all_class_hook_events = potentialCaps.can_generate_all_class_hook_events;

    err = s_JvmtiEnv->AddCapabilities(&neededCaps);
    if (err != JVMTI_ERROR_NONE) {
        Logger::Log(L"[D-108:%d]", err);
        return false;
    }

    jvmtiEventCallbacks callbacks = { 0 };
    callbacks.ClassFileLoadHook = &OnClassFileLoadHook;
    err = s_JvmtiEnv->SetEventCallbacks(&callbacks, sizeof(callbacks));
    if (err != JVMTI_ERROR_NONE) {
        Logger::Log(L"[D-109:%d]", err);
        return false;
    }

    return true;
}

void JvmManager::Shutdown() {
    if (s_JvmtiEnv) {
        s_JvmtiEnv->SetEventNotificationMode(JVMTI_DISABLE, JVMTI_EVENT_CLASS_FILE_LOAD_HOOK, nullptr);
        s_JvmtiEnv = nullptr;
    }

    s_JavaVM = nullptr;
    s_JniEnv = nullptr;
}

JavaVM* JvmManager::GetJavaVM() { return s_JavaVM; }
JNIEnv* JvmManager::GetEnv() { return s_JniEnv; }
jvmtiEnv* JvmManager::GetJvmti() { return s_JvmtiEnv; }

void JvmManager::SetCaptureTarget(jclass targetClass) {
    std::lock_guard<std::mutex> lock(s_HookMutex);
    s_CaptureTarget = targetClass;
    s_CapturedBytes.clear();
}

std::vector<unsigned char> JvmManager::GetCapturedBytes() {
    std::lock_guard<std::mutex> lock(s_HookMutex);
    return s_CapturedBytes;
}

void JvmManager::ClearCapturedBytes() {
    std::lock_guard<std::mutex> lock(s_HookMutex);
    s_CaptureTarget = nullptr;
    s_CapturedBytes.clear();
}

void JvmManager::SetReplacementData(jclass targetClass, const unsigned char* data, jint length) {
    std::lock_guard<std::mutex> lock(s_HookMutex);
    s_ReplacementTarget = targetClass;
    s_ReplacementData = data;
    s_ReplacementLength = length;
    s_ReplacementApplied = false;
}

bool JvmManager::WasReplacementApplied() {
    std::lock_guard<std::mutex> lock(s_HookMutex);
    return s_ReplacementApplied;
}

void JvmManager::ClearReplacementData() {
    std::lock_guard<std::mutex> lock(s_HookMutex);
    s_ReplacementTarget = nullptr;
    s_ReplacementData = nullptr;
    s_ReplacementLength = 0;
    s_ReplacementApplied = false;
}

void JNICALL JvmManager::OnClassFileLoadHook(
    jvmtiEnv* jvmti_env,
    JNIEnv* jni_env,
    jclass class_being_redefined,
    jobject loader,
    const char* name,
    jobject protection_domain,
    jint class_data_len,
    const unsigned char* class_data,
    jint* new_class_data_len,
    unsigned char** new_class_data)
{
    std::lock_guard<std::mutex> lock(s_HookMutex);

    if (s_CaptureTarget && class_being_redefined && jni_env->IsSameObject(s_CaptureTarget, class_being_redefined)) {
        if (class_data && class_data_len > 0) {
            s_CapturedBytes.assign(class_data, class_data + class_data_len);
        }
    }

    if (s_ReplacementTarget && class_being_redefined && jni_env->IsSameObject(s_ReplacementTarget, class_being_redefined)) {
        if (s_ReplacementData && s_ReplacementLength > 0) {
            unsigned char* jvmMemory = nullptr;
            jvmtiError err = jvmti_env->Allocate(s_ReplacementLength, &jvmMemory);
            if (err == JVMTI_ERROR_NONE && jvmMemory) {
                memcpy(jvmMemory, s_ReplacementData, s_ReplacementLength);
                *new_class_data_len = s_ReplacementLength;
                *new_class_data = jvmMemory;
                s_ReplacementApplied = true;
            }
        }
    }
}

} // namespace Dev1ceNative
