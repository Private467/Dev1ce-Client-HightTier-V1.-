#include "MinecraftDetector.hpp"
#include "JvmManager.hpp"
#include "Logger.hpp"

namespace Dev1ceNative {

bool MinecraftDetector::Detect(MinecraftInfo& outInfo) {
    JNIEnv* env = JvmManager::GetEnv();
    jvmtiEnv* jvmti = JvmManager::GetJvmti();

    if (!env || !jvmti) {
        Logger::Log(L"[D-111]");
        return false;
    }

    ULONGLONG startTime = GetTickCount64();
    const ULONGLONG timeoutMs = 120000;
    const std::string mcDesc = "Lnet/minecraft/client/Minecraft;";
    const std::string aveDesc = "Lave;";

    while (GetTickCount64() - startTime < timeoutMs) {
        bool pushedFrame = (env->PushLocalFrame(4096) == JNI_OK);
        jint classCount = 0;
        jclass* classes = nullptr;
        jvmtiError err = jvmti->GetLoadedClasses(&classCount, &classes);

        if (err == JVMTI_ERROR_NONE && classes) {
            auto promote = [&](jclass target, MappingType mapping, const std::string& name, int resId) {
                outInfo.mapping = mapping;
                outInfo.mappingName = name;
                outInfo.resourceId = resId;
                outInfo.minecraftClass = (jclass)env->NewGlobalRef(target);
                jobject localLoader = nullptr;
                jvmti->GetClassLoader(target, &localLoader);
                if (localLoader) {
                    outInfo.classLoader = env->NewGlobalRef(localLoader);
                }
                if (pushedFrame) env->PopLocalFrame(nullptr);
                jvmti->Deallocate((unsigned char*)classes);
            };

            jclass candidateMinecraft = nullptr;
            jclass candidateAve = nullptr;

            for (jint i = 0; i < classCount; ++i) {
                char* signature = nullptr;
                char* generic = nullptr;
                if (jvmti->GetClassSignature(classes[i], &signature, &generic) == JVMTI_ERROR_NONE && signature) {
                    if (strcmp(signature, mcDesc.c_str()) == 0) {
                        candidateMinecraft = classes[i];
                    } else if (strcmp(signature, aveDesc.c_str()) == 0) {
                        candidateAve = classes[i];
                    }
                    jvmti->Deallocate((unsigned char*)signature);
                    if (generic) jvmti->Deallocate((unsigned char*)generic);
                }
            }

            if (candidateMinecraft) {
                jfieldID fId = env->GetStaticFieldID(candidateMinecraft, "theMinecraft", mcDesc.c_str());
                if (fId) {
                    promote(candidateMinecraft, MappingType::Named, "named", 101);
                    return true;
                }
                env->ExceptionClear();

                fId = env->GetStaticFieldID(candidateMinecraft, "field_71432_P", mcDesc.c_str());
                if (fId) {
                    promote(candidateMinecraft, MappingType::Srg, "srg", 102);
                    return true;
                }
                env->ExceptionClear();

                if (pushedFrame) env->PopLocalFrame(nullptr);
                jvmti->Deallocate((unsigned char*)classes);
                Logger::Log(L"[D-112]");
                return false;
            }

            if (candidateAve) {
                jfieldID fId = env->GetStaticFieldID(candidateAve, "S", aveDesc.c_str());
                if (fId) {
                    promote(candidateAve, MappingType::Official, "official", 103);
                    return true;
                }
                env->ExceptionClear();

                if (pushedFrame) env->PopLocalFrame(nullptr);
                jvmti->Deallocate((unsigned char*)classes);
                Logger::Log(L"[D-113]");
                return false;
            }

            jvmti->Deallocate((unsigned char*)classes);
        }

        if (pushedFrame) env->PopLocalFrame(nullptr);
        Sleep(500);
    }

    Logger::Log(L"[D-114]");
    return false;
}

} // namespace Dev1ceNative
