#pragma once

#include <windows.h>
#include <string>
#include <vector>
#include "MinecraftDetector.hpp"

namespace Dev1ceNative {

enum class InjectionStatus {
    Success = 0,
    AlreadyRunning,
    Reloaded,
    Failed
};

class PayloadLoader {
public:
    static InjectionStatus LoadAndStart(HMODULE hModule, const MinecraftInfo& mcInfo);

private:
    static bool CheckPreviousState(JNIEnv* env, jobject classLoader, bool& outAlreadyRunning);
    static bool LoadLocalPayload(HMODULE hModule, const MinecraftInfo& mcInfo, std::vector<unsigned char>& outJarBytes, std::wstring& outSourcePath);
    static bool DefinePayloadFromMemory(JNIEnv* env, jobject classLoader, const std::vector<unsigned char>& jarBytes);
    static bool LaunchBootstrap(JNIEnv* env, jobject classLoader, const MinecraftInfo& mcInfo, const std::wstring& payloadSource);
};

} // namespace Dev1ceNative
