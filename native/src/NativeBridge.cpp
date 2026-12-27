#include "NativeBridge.hpp"
#include "HatGui.hpp"
#include "StreamOverlay.hpp"
#include "JvmManager.hpp"
#include "Logger.hpp"
#include <string>
#include <vector>

namespace Dev1ceNative {

bool NativeBridge::Register(JNIEnv* env, jobject classLoader) {
    jclass bridgeClass = nullptr;

    if (classLoader) {
        jclass clClass = env->GetObjectClass(classLoader);
        jmethodID loadClassMethod = env->GetMethodID(clClass, "loadClass", "(Ljava/lang/String;)Ljava/lang/Class;");
        if (loadClassMethod) {
            jstring className = env->NewStringUTF("dev.dev1ce.inject.NativeBridge");
            bridgeClass = (jclass)env->CallObjectMethod(classLoader, loadClassMethod, className);
            env->DeleteLocalRef(className);
            env->ExceptionClear();
        }
        env->DeleteLocalRef(clClass);
    }

    if (!bridgeClass) {
        bridgeClass = env->FindClass("dev/dev1ce/inject/NativeBridge");
        env->ExceptionClear();
    }

    if (!bridgeClass) {
        return false;
    }

    JNINativeMethod methods[] = {
        { const_cast<char*>("getClassBytes"), const_cast<char*>("(Ljava/lang/Class;)[B"), (void*)&GetClassBytes },
        { const_cast<char*>("retransformClass"), const_cast<char*>("(Ljava/lang/Class;[B)I"), (void*)&RetransformClass },
        { const_cast<char*>("log"), const_cast<char*>("(Ljava/lang/String;)V"), (void*)&Log }
    };

    jint res = env->RegisterNatives(bridgeClass, methods, sizeof(methods) / sizeof(methods[0]));
    bool registered = res == JNI_OK
        && RegisterStreamOverlay(env, bridgeClass)
        && RegisterHatGui(env, bridgeClass);
    env->DeleteLocalRef(bridgeClass);
    return registered;
}

jbyteArray JNICALL NativeBridge::GetClassBytes(JNIEnv* env, jclass clazz, jclass targetClass) {
    if (!targetClass) return nullptr;

    jvmtiEnv* jvmti = JvmManager::GetJvmti();
    if (!jvmti) return nullptr;

    JvmManager::SetCaptureTarget(targetClass);
    jvmti->SetEventNotificationMode(JVMTI_ENABLE, JVMTI_EVENT_CLASS_FILE_LOAD_HOOK, nullptr);
    jvmtiError err = jvmti->RetransformClasses(1, &targetClass);
    jvmti->SetEventNotificationMode(JVMTI_DISABLE, JVMTI_EVENT_CLASS_FILE_LOAD_HOOK, nullptr);

    std::vector<unsigned char> bytes = JvmManager::GetCapturedBytes();
    JvmManager::ClearCapturedBytes();

    if (err != JVMTI_ERROR_NONE || bytes.empty()) {
        Logger::Log(L"[D-120:%d]", err);
        return nullptr;
    }

    jbyteArray result = env->NewByteArray((jsize)bytes.size());
    if (result) {
        env->SetByteArrayRegion(result, 0, (jsize)bytes.size(), (const jbyte*)bytes.data());
    }

    return result;
}

jint JNICALL NativeBridge::RetransformClass(JNIEnv* env, jclass clazz, jclass targetClass, jbyteArray newBytecode) {
    if (!targetClass || !newBytecode) return 0x74;

    jvmtiEnv* jvmti = JvmManager::GetJvmti();
    if (!jvmti) return 0x6e;

    jsize len = env->GetArrayLength(newBytecode);
    jbyte* bytes = env->GetByteArrayElements(newBytecode, nullptr);
    if (!bytes) return 0x6e;

    JvmManager::SetReplacementData(targetClass, (const unsigned char*)bytes, len);
    jvmti->SetEventNotificationMode(JVMTI_ENABLE, JVMTI_EVENT_CLASS_FILE_LOAD_HOOK, nullptr);
    jvmtiError err = jvmti->RetransformClasses(1, &targetClass);
    jvmti->SetEventNotificationMode(JVMTI_DISABLE, JVMTI_EVENT_CLASS_FILE_LOAD_HOOK, nullptr);

    bool applied = JvmManager::WasReplacementApplied();
    JvmManager::ClearReplacementData();
    env->ReleaseByteArrayElements(newBytecode, bytes, JNI_ABORT);

    if (err != JVMTI_ERROR_NONE) {
        Logger::Log(L"[D-121:%d]", err);
        return (jint)err;
    }

    if (!applied) {
        Logger::Log(L"[D-122]");
        return -1;
    }

    return 0;
}

void JNICALL NativeBridge::Log(JNIEnv* env, jclass clazz, jstring message) {
    if (!message) return;

    const char* utfChars = env->GetStringUTFChars(message, nullptr);
    if (utfChars) {
        int wlen = MultiByteToWideChar(CP_UTF8, 0, utfChars, -1, nullptr, 0);
        if (wlen > 0) {
            std::vector<wchar_t> wbuf(wlen);
            MultiByteToWideChar(CP_UTF8, 0, utfChars, -1, wbuf.data(), wlen);
            Logger::Log(L"[java] %ls", wbuf.data());
        }
        env->ReleaseStringUTFChars(message, utfChars);
    }
}

} // namespace Dev1ceNative
