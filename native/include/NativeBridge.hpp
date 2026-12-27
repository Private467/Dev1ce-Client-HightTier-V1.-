#pragma once

#include "jdk/jni.h"

namespace Dev1ceNative {

class NativeBridge {
public:
    static bool Register(JNIEnv* env, jobject classLoader);

    static jbyteArray JNICALL GetClassBytes(JNIEnv* env, jclass clazz, jclass targetClass);
    static jint JNICALL RetransformClass(JNIEnv* env, jclass clazz, jclass targetClass, jbyteArray newBytecode);
    static void JNICALL Log(JNIEnv* env, jclass clazz, jstring message);
};

} // namespace Dev1ceNative
