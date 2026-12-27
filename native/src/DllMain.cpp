#include <windows.h>
#include "Logger.hpp"
#include "JvmManager.hpp"
#include "MinecraftDetector.hpp"
#include "PayloadLoader.hpp"

static HMODULE g_hModule = nullptr;

static DWORD RunWorker(HMODULE hModule) {
    if (!Dev1ceNative::JvmManager::Initialize()) {
        Dev1ceNative::Logger::Log(L"FINAL STATUS: FAILED");
        return 1;
    }

    Dev1ceNative::MinecraftInfo mcInfo;
    if (!Dev1ceNative::MinecraftDetector::Detect(mcInfo)) {
        Dev1ceNative::Logger::Log(L"FINAL STATUS: FAILED");
        return 1;
    }

    Dev1ceNative::InjectionStatus status = Dev1ceNative::PayloadLoader::LoadAndStart(hModule, mcInfo);

    return (status == Dev1ceNative::InjectionStatus::Success || status == Dev1ceNative::InjectionStatus::AlreadyRunning) ? 0 : 1;
}

DWORD WINAPI Dev1ceNativeWorkerThread(LPVOID lpParam) {
    HMODULE hModule = (HMODULE)lpParam;
    Dev1ceNative::Logger::Initialize(hModule);

    DWORD ret = 1;
    __try {
        ret = RunWorker(hModule);
    }
    __except (EXCEPTION_EXECUTE_HANDLER) {
        Dev1ceNative::Logger::Log(L"[D-001:0x%08X]", GetExceptionCode());
        Dev1ceNative::Logger::Log(L"FINAL STATUS: FAILED");
        ret = 1;
    }
    return ret;
}

BOOL WINAPI DllMain(HINSTANCE hinstDLL, DWORD fdwReason, LPVOID lpReserved) {
    switch (fdwReason) {
    case DLL_PROCESS_ATTACH:
        g_hModule = (HMODULE)hinstDLL;
        DisableThreadLibraryCalls(hinstDLL);
        CreateThread(nullptr, 0, Dev1ceNativeWorkerThread, (LPVOID)hinstDLL, 0, nullptr);
        break;
    case DLL_PROCESS_DETACH:
        if (!lpReserved) {
            Dev1ceNative::JvmManager::Shutdown();
            Dev1ceNative::Logger::Shutdown();
        }
        break;
    }
    return TRUE;
}
