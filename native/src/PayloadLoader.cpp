#include "PayloadLoader.hpp"
#include "JvmManager.hpp"
#include "NativeBridge.hpp"
#include "Logger.hpp"
#include <fstream>
#include <vector>
#include <string>
#include <cstdint>
#include <cstring>

namespace Dev1ceNative {

namespace {

bool ReadFileBytes(const std::wstring& path, std::vector<unsigned char>& outBytes) {
    std::ifstream file(path, std::ios::binary | std::ios::ate);
    if (!file.is_open()) return false;
    std::streamsize size = file.tellg();
    if (size <= 0) return false;
    file.seekg(0, std::ios::beg);
    outBytes.resize(static_cast<size_t>(size));
    return file.read(reinterpret_cast<char*>(outBytes.data()), size).good();
}

std::wstring WideFromAscii(const std::string& text) {
    return std::wstring(text.begin(), text.end());
}

} // namespace

bool PayloadLoader::LoadLocalPayload(HMODULE hModule, const MinecraftInfo& mcInfo, std::vector<unsigned char>& outJarBytes, std::wstring& outSourcePath) {
    wchar_t dllPathBuf[MAX_PATH] = { 0 };
    GetModuleFileNameW(hModule, dllPathBuf, MAX_PATH);
    std::wstring dllPath(dllPathBuf);
    std::wstring dllDir = dllPath;
    size_t slash = dllDir.find_last_of(L"\\/");
    if (slash != std::wstring::npos) {
        dllDir = dllDir.substr(0, slash);
    }

    std::wstring jarName = L"dev1ce-" + WideFromAscii(mcInfo.mappingName) + L".jar";
    const std::wstring candidates[] = {
        dllDir + L"\\payload\\" + jarName,
        dllDir + L"\\" + jarName
    };

    for (const auto& candidate : candidates) {
        if (ReadFileBytes(candidate, outJarBytes)) {
            outSourcePath = candidate;
            return true;
        }
    }

    HRSRC hRes = FindResourceW(hModule, MAKEINTRESOURCEW(mcInfo.resourceId), MAKEINTRESOURCEW(10));
    if (hRes) {
        DWORD resSize = SizeofResource(hModule, hRes);
        HGLOBAL hLoaded = LoadResource(hModule, hRes);
        if (hLoaded && resSize > 0) {
            const unsigned char* data = static_cast<const unsigned char*>(LockResource(hLoaded));
            if (data) {
                outJarBytes.assign(data, data + resSize);
                outSourcePath = dllPath;
                return true;
            }
        }
    }

    Logger::Log(L"Payload jar not found for mapping %hs", mcInfo.mappingName.c_str());
    return false;
}

InjectionStatus PayloadLoader::LoadAndStart(HMODULE hModule, const MinecraftInfo& mcInfo) {
    JNIEnv* env = JvmManager::GetEnv();
    if (!env) {
        Logger::Log(L"[D-232]");
        Logger::Log(L"FINAL STATUS: FAILED");
        return InjectionStatus::Failed;
    }

    bool alreadyRunning = false;
    if (CheckPreviousState(env, mcInfo.classLoader, alreadyRunning) && alreadyRunning) {
        Logger::Log(L"FINAL STATUS: ALREADY_RUNNING");
        return InjectionStatus::AlreadyRunning;
    }

    std::vector<unsigned char> jarBytes;
    std::wstring payloadSource;
    if (!LoadLocalPayload(hModule, mcInfo, jarBytes, payloadSource)) {
        Logger::Log(L"[D-233]");
        Logger::Log(L"FINAL STATUS: FAILED");
        return InjectionStatus::Failed;
    }

    bool defined = DefinePayloadFromMemory(env, mcInfo.classLoader, jarBytes);
    jarBytes.clear();

    if (!defined) {
        Logger::Log(L"[D-234]");
        Logger::Log(L"FINAL STATUS: FAILED");
        return InjectionStatus::Failed;
    }

    if (!NativeBridge::Register(env, mcInfo.classLoader)) {
        Logger::Log(L"[D-235]");
        Logger::Log(L"FINAL STATUS: FAILED");
        return InjectionStatus::Failed;
    }

    if (!LaunchBootstrap(env, mcInfo.classLoader, mcInfo, payloadSource)) {
        Logger::Log(L"[D-236]");
        Logger::Log(L"FINAL STATUS: FAILED");
        return InjectionStatus::Failed;
    }

    jclass systemClass = env->FindClass("java/lang/System");
    if (systemClass) {
        jmethodID setPropertyMethod = env->GetStaticMethodID(systemClass, "setProperty", "(Ljava/lang/String;Ljava/lang/String;)Ljava/lang/String;");
        if (setPropertyMethod) {
            jstring key1 = env->NewStringUTF("dev1ce.injected");
            jstring val1 = env->NewStringUTF("true");
            env->CallStaticObjectMethod(systemClass, setPropertyMethod, key1, val1);
            env->DeleteLocalRef(key1);
            env->DeleteLocalRef(val1);

            jstring key2 = env->NewStringUTF("dev1ce.patches.installed");
            jstring val2 = env->NewStringUTF("true");
            env->CallStaticObjectMethod(systemClass, setPropertyMethod, key2, val2);
            env->DeleteLocalRef(key2);
            env->DeleteLocalRef(val2);
        }
        env->DeleteLocalRef(systemClass);
    }
    env->ExceptionClear();

    Logger::Log(L"FINAL STATUS: RUNNING");
    return InjectionStatus::Success;
}

bool PayloadLoader::CheckPreviousState(JNIEnv* env, jobject classLoader, bool& outAlreadyRunning) {
    outAlreadyRunning = false;

    jclass bootstrapClass = nullptr;
    if (classLoader) {
        jclass clClass = env->GetObjectClass(classLoader);
        jmethodID findLoadedClassMethod = env->GetMethodID(clClass, "findLoadedClass", "(Ljava/lang/String;)Ljava/lang/Class;");
        if (findLoadedClassMethod) {
            jstring className = env->NewStringUTF("dev.dev1ce.inject.Bootstrap");
            bootstrapClass = (jclass)env->CallObjectMethod(classLoader, findLoadedClassMethod, className);
            env->DeleteLocalRef(className);
            env->ExceptionClear();
        }
        env->DeleteLocalRef(clClass);
    }

    if (!bootstrapClass) {
        bootstrapClass = env->FindClass("dev/dev1ce/inject/Bootstrap");
        env->ExceptionClear();
    }

    if (!bootstrapClass) {
        return false;
    }

    jclass hooksClass = env->FindClass("dev/dev1ce/client/hook/GameHooks");
    env->ExceptionClear();
    if (hooksClass) {
        jfieldID modulesField = env->GetStaticFieldID(hooksClass, "modules", "Ldev/dev1ce/module/ModuleManager;");
        env->ExceptionClear();
        if (modulesField) {
            jobject moduleManager = env->GetStaticObjectField(hooksClass, modulesField);
            if (moduleManager) {
                jclass mmClass = env->GetObjectClass(moduleManager);
                jfieldID shutdownField = env->GetFieldID(mmClass, "shutdown", "Ljava/util/concurrent/atomic/AtomicBoolean;");
                env->ExceptionClear();
                if (shutdownField) {
                    jobject shutdownObj = env->GetObjectField(moduleManager, shutdownField);
                    if (shutdownObj) {
                        jclass abClass = env->GetObjectClass(shutdownObj);
                        jmethodID getMethod = env->GetMethodID(abClass, "get", "()Z");
                        if (getMethod) {
                            jboolean isShutdown = env->CallBooleanMethod(shutdownObj, getMethod);
                            if (!isShutdown) {
                                outAlreadyRunning = true;
                            }
                        }
                        env->DeleteLocalRef(abClass);
                        env->DeleteLocalRef(shutdownObj);
                    }
                }
                env->DeleteLocalRef(mmClass);
                env->DeleteLocalRef(moduleManager);
            }
        }
        env->DeleteLocalRef(hooksClass);
    }

    env->DeleteLocalRef(bootstrapClass);
    return true;
}

bool PayloadLoader::DefinePayloadFromMemory(JNIEnv* env, jobject classLoader, const std::vector<unsigned char>& jarBytes) {
    jclass baisClass = env->FindClass("java/io/ByteArrayInputStream");
    jclass zisClass = env->FindClass("java/util/zip/ZipInputStream");
    jclass zipEntryClass = env->FindClass("java/util/zip/ZipEntry");
    jclass baosClass = env->FindClass("java/io/ByteArrayOutputStream");

    if (!baisClass || !zisClass || !zipEntryClass || !baosClass) {
        return false;
    }

    jmethodID baisInit = env->GetMethodID(baisClass, "<init>", "([B)V");
    jmethodID zisInit = env->GetMethodID(zisClass, "<init>", "(Ljava/io/InputStream;)V");
    jmethodID zisGetNextEntry = env->GetMethodID(zisClass, "getNextEntry", "()Ljava/util/zip/ZipEntry;");
    jmethodID zisRead = env->GetMethodID(zisClass, "read", "([B)I");
    jmethodID zisCloseEntry = env->GetMethodID(zisClass, "closeEntry", "()V");
    jmethodID zisClose = env->GetMethodID(zisClass, "close", "()V");

    jmethodID entryGetName = env->GetMethodID(zipEntryClass, "getName", "()Ljava/lang/String;");
    jmethodID entryIsDir = env->GetMethodID(zipEntryClass, "isDirectory", "()Z");

    jmethodID baosInit = env->GetMethodID(baosClass, "<init>", "()V");
    jmethodID baosWrite = env->GetMethodID(baosClass, "write", "([BII)V");
    jmethodID baosToByteArray = env->GetMethodID(baosClass, "toByteArray", "()[B");

    jbyteArray rawJarArr = env->NewByteArray((jsize)jarBytes.size());
    if (!rawJarArr) return false;
    env->SetByteArrayRegion(rawJarArr, 0, (jsize)jarBytes.size(), (const jbyte*)jarBytes.data());

    jobject baisObj = env->NewObject(baisClass, baisInit, rawJarArr);
    jobject zisObj = baisObj ? env->NewObject(zisClass, zisInit, baisObj) : nullptr;
    if (!zisObj || env->ExceptionCheck()) {
        env->ExceptionClear();
        return false;
    }

    struct MemEntry {
        std::string name;
        std::vector<jbyte> bytes;
        bool resolved = false;
    };

    std::vector<MemEntry> classEntries;
    std::vector<MemEntry> resourceEntries;

    jbyteArray readBuf = env->NewByteArray(8192);

    while (true) {
        jobject entry = env->CallObjectMethod(zisObj, zisGetNextEntry);
        if (!entry || env->ExceptionCheck()) {
            env->ExceptionClear();
            break;
        }

        jboolean isDir = env->CallBooleanMethod(entry, entryIsDir);
        if (!isDir) {
            jstring nameStr = (jstring)env->CallObjectMethod(entry, entryGetName);
            if (nameStr) {
                const char* nameChars = env->GetStringUTFChars(nameStr, nullptr);
                std::string entryName = nameChars ? nameChars : "";
                if (nameChars) env->ReleaseStringUTFChars(nameStr, nameChars);

                jobject baos = env->NewObject(baosClass, baosInit);
                jint n = 0;
                while ((n = env->CallIntMethod(zisObj, zisRead, readBuf)) > 0) {
                    env->CallVoidMethod(baos, baosWrite, readBuf, 0, n);
                }

                jbyteArray entryArr = (jbyteArray)env->CallObjectMethod(baos, baosToByteArray);
                if (entryArr && !entryName.empty()) {
                    jsize len = env->GetArrayLength(entryArr);
                    std::vector<jbyte> data(len);
                    if (len > 0) {
                        env->GetByteArrayRegion(entryArr, 0, len, data.data());
                    }

                    if (entryName.size() > 6 && entryName.substr(entryName.size() - 6) == ".class") {
                        classEntries.push_back({ entryName.substr(0, entryName.size() - 6), std::move(data), false });
                    } else {
                        resourceEntries.push_back({ entryName, std::move(data), false });
                    }
                    env->DeleteLocalRef(entryArr);
                }
                env->DeleteLocalRef(baos);
                env->DeleteLocalRef(nameStr);
            }
        }
        env->CallVoidMethod(zisObj, zisCloseEntry);
        env->DeleteLocalRef(entry);
    }

    env->CallVoidMethod(zisObj, zisClose);
    env->DeleteLocalRef(readBuf);
    env->DeleteLocalRef(zisObj);
    env->DeleteLocalRef(baisObj);
    env->DeleteLocalRef(rawJarArr);

    jmethodID findLoadedClassMethod = nullptr;
    if (classLoader) {
        jclass clClass = env->GetObjectClass(classLoader);
        findLoadedClassMethod = env->GetMethodID(clClass, "findLoadedClass", "(Ljava/lang/String;)Ljava/lang/Class;");
        env->DeleteLocalRef(clClass);
        env->ExceptionClear();
    }

    size_t definedCount = 0;
    for (int pass = 0; pass < 10; ++pass) {
        size_t passProgress = 0;
        for (auto& ce : classEntries) {
            if (ce.resolved) continue;

            if (classLoader && findLoadedClassMethod) {
                std::string dotName = ce.name;
                for (char& c : dotName) if (c == '/') c = '.';
                jstring jDotName = env->NewStringUTF(dotName.c_str());
                jobject existing = env->CallObjectMethod(classLoader, findLoadedClassMethod, jDotName);
                env->DeleteLocalRef(jDotName);
                env->ExceptionClear();
                if (existing) {
                    env->DeleteLocalRef(existing);
                    ce.resolved = true;
                    ce.bytes.clear();
                    passProgress++;
                    continue;
                }
            }

            jclass defined = env->DefineClass(ce.name.c_str(), classLoader, ce.bytes.data(), (jsize)ce.bytes.size());
            if (!defined) {
                env->ExceptionClear();
                defined = env->DefineClass(nullptr, classLoader, ce.bytes.data(), (jsize)ce.bytes.size());
            }
            if (defined) {
                env->DeleteLocalRef(defined);
                ce.resolved = true;
                ce.bytes.clear();
                definedCount++;
                passProgress++;
            } else {
                env->ExceptionClear();
            }
        }
        if (passProgress == 0) break;
    }

    jclass platformClass = nullptr;
    if (classLoader) {
        jclass clClass = env->GetObjectClass(classLoader);
        jmethodID loadClassMethod = env->GetMethodID(clClass, "loadClass", "(Ljava/lang/String;)Ljava/lang/Class;");
        if (loadClassMethod) {
            jstring jName = env->NewStringUTF("dev.dev1ce.inject.Platform");
            platformClass = (jclass)env->CallObjectMethod(classLoader, loadClassMethod, jName);
            env->DeleteLocalRef(jName);
            env->ExceptionClear();
        }
        env->DeleteLocalRef(clClass);
    }
    if (!platformClass) {
        platformClass = env->FindClass("dev/dev1ce/inject/Platform");
        env->ExceptionClear();
    }

    if (platformClass) {
        jmethodID putResMethod = env->GetStaticMethodID(platformClass, "putResource", "(Ljava/lang/String;[B)V");
        env->ExceptionClear();
        if (putResMethod) {
            for (auto& re : resourceEntries) {
                jstring jPath = env->NewStringUTF(re.name.c_str());
                jbyteArray jData = env->NewByteArray((jsize)re.bytes.size());
                if (jPath && jData) {
                    if (!re.bytes.empty()) {
                        env->SetByteArrayRegion(jData, 0, (jsize)re.bytes.size(), re.bytes.data());
                    }
                    env->CallStaticVoidMethod(platformClass, putResMethod, jPath, jData);
                    env->ExceptionClear();
                }
                if (jPath) env->DeleteLocalRef(jPath);
                if (jData) env->DeleteLocalRef(jData);
                re.bytes.clear();
            }
        }
        env->DeleteLocalRef(platformClass);
    }

    if (definedCount == 0) Logger::Log(L"[D-234A:%zu]", classEntries.size());
    return definedCount > 0;
}

bool PayloadLoader::LaunchBootstrap(JNIEnv* env, jobject classLoader, const MinecraftInfo& mcInfo, const std::wstring& payloadSource) {
    jclass bootstrapClass = nullptr;

    if (classLoader) {
        jclass clClass = env->GetObjectClass(classLoader);
        jmethodID loadClassMethod = env->GetMethodID(clClass, "loadClass", "(Ljava/lang/String;)Ljava/lang/Class;");
        if (loadClassMethod) {
            jstring className = env->NewStringUTF("dev.dev1ce.inject.Bootstrap");
            bootstrapClass = (jclass)env->CallObjectMethod(classLoader, loadClassMethod, className);
            env->DeleteLocalRef(className);
            env->ExceptionClear();
        }
        env->DeleteLocalRef(clClass);
    }

    if (!bootstrapClass) {
        bootstrapClass = env->FindClass("dev/dev1ce/inject/Bootstrap");
        env->ExceptionClear();
    }

    if (!bootstrapClass) {
        Logger::Log(L"[D-236A]");
        return false;
    }

    jmethodID startMethod = env->GetStaticMethodID(bootstrapClass, "start", "(Ljava/lang/String;Ljava/lang/String;)V");
    if (!startMethod) {
        Logger::Log(L"[D-236B]");
        env->ExceptionClear();
        env->DeleteLocalRef(bootstrapClass);
        return false;
    }

    int u8Len = WideCharToMultiByte(CP_UTF8, 0, payloadSource.c_str(), -1, nullptr, 0, nullptr, nullptr);
    std::vector<char> u8Path(u8Len);
    WideCharToMultiByte(CP_UTF8, 0, payloadSource.c_str(), -1, u8Path.data(), u8Len, nullptr, nullptr);

    jstring jMapping = env->NewStringUTF(mcInfo.mappingName.c_str());
    jstring jPayloadPath = env->NewStringUTF(u8Path.data());

    env->CallStaticVoidMethod(bootstrapClass, startMethod, jMapping, jPayloadPath);

    env->DeleteLocalRef(jMapping);
    env->DeleteLocalRef(jPayloadPath);
    env->DeleteLocalRef(bootstrapClass);

    if (env->ExceptionCheck()) {
        jthrowable ex = env->ExceptionOccurred();
        env->ExceptionClear();
        if (ex) {
            jclass thrClass = env->GetObjectClass(ex);
            jmethodID toStr = thrClass ? env->GetMethodID(thrClass, "toString", "()Ljava/lang/String;") : nullptr;
            jstring jMsg = toStr ? (jstring)env->CallObjectMethod(ex, toStr) : nullptr;
            if (jMsg) {
                const char* cMsg = env->GetStringUTFChars(jMsg, nullptr);
                if (cMsg) {
                    Logger::LogA("[D-236C] %s", cMsg);
                    env->ReleaseStringUTFChars(jMsg, cMsg);
                }
                env->DeleteLocalRef(jMsg);
            } else {
                Logger::Log(L"[D-236C]");
            }
            if (thrClass) env->DeleteLocalRef(thrClass);
            env->DeleteLocalRef(ex);
        } else {
            Logger::Log(L"[D-236C]");
        }
        env->ExceptionClear();
        return false;
    }

    return true;
}

} // namespace Dev1ceNative
