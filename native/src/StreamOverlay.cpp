#include "StreamOverlay.hpp"
#include "Logger.hpp"
#include <windows.h>
#include <GL/gl.h>
#include <cstdint>
#include <string>

namespace {
constexpr DWORD excludeFromCapture = 0x00000011;
constexpr GLenum bgra = 0x80E1;

// All operations run on the Minecraft render thread. The system STATIC window
// class keeps the window procedure independent of the injected DLL.
struct Overlay {
    HWND window = nullptr;
    HWND owner = nullptr;
    HDC surface = nullptr;
    HBITMAP bitmap = nullptr;
    HGDIOBJ previousBitmap = nullptr;
    void* pixels = nullptr;
    int width = 0, height = 0;
    ULONGLONG lastPresent = 0;
    ULONGLONG nextCreate = 0;

    void hide() {
        if (window && IsWindowVisible(window)) ShowWindow(window, SW_HIDE);
        lastPresent = 0;
    }

    void releaseBitmap() {
        if (bitmap) {
            SelectObject(surface, previousBitmap);
            DeleteObject(bitmap);
        }
        bitmap = nullptr;
        previousBitmap = nullptr;
        pixels = nullptr;
        width = height = 0;
    }

    void close() {
        if (window) DestroyWindow(window);
        window = owner = nullptr;
        releaseBitmap();
        if (surface) DeleteDC(surface);
        surface = nullptr;
        lastPresent = nextCreate = 0;
    }

    bool create(HWND game, int w, int h) {
        const auto now = GetTickCount64();
        if (now < nextCreate) return false;
        HWND popup = CreateWindowExW(WS_EX_LAYERED | WS_EX_TRANSPARENT | WS_EX_NOACTIVATE | WS_EX_TOOLWINDOW,
            L"STATIC", L"", WS_POPUP, 0, 0, w, h, game, nullptr, GetModuleHandleW(nullptr), nullptr);
        DWORD affinity = 0;
        if (!popup || !SetWindowDisplayAffinity(popup, excludeFromCapture)
                || !GetWindowDisplayAffinity(popup, &affinity) || affinity != excludeFromCapture) {
            const DWORD error = GetLastError();
            if (popup) DestroyWindow(popup);
            nextCreate = now + 3000;
            Dev1ceNative::Logger::Log(L"[D-301:%lu]", error);
            return false;
        }
        window = popup;
        owner = game;
        return true;
    }

    bool resize(int w, int h) {
        if (bitmap && width == w && height == h) return true;
        hide();
        releaseBitmap();
        if (!surface) surface = CreateCompatibleDC(nullptr);
        if (!surface) return false;

        BITMAPINFO info{};
        info.bmiHeader.biSize = sizeof(BITMAPINFOHEADER);
        info.bmiHeader.biWidth = w;
        // A bottom-up DIB matches OpenGL's scanline order.
        info.bmiHeader.biHeight = h;
        info.bmiHeader.biPlanes = 1;
        info.bmiHeader.biBitCount = 32;
        info.bmiHeader.biCompression = BI_RGB;
        void* data = nullptr;
        HBITMAP next = CreateDIBSection(surface, &info, DIB_RGB_COLORS, &data, nullptr, 0);
        if (!next || !data) {
            if (next) DeleteObject(next);
            return false;
        }
        HGDIOBJ previous = SelectObject(surface, next);
        if (!previous || previous == HGDI_ERROR) {
            DeleteObject(next);
            return false;
        }
        bitmap = next;
        previousBitmap = previous;
        pixels = data;
        width = w;
        height = h;
        return true;
    }
} overlay;

HWND gameWindow(int width, int height, POINT& origin) {
    const HDC dc = wglGetCurrentDC();
    const HWND client = dc ? WindowFromDC(dc) : nullptr;
    const HWND game = client ? GetAncestor(client, GA_ROOT) : nullptr;
    DWORD process = 0;
    RECT area{};
    if (!game || game != GetForegroundWindow() || IsIconic(game)
            || !GetWindowThreadProcessId(game, &process) || process != GetCurrentProcessId()
            || !GetClientRect(client, &area) || area.right != width || area.bottom != height
            || !ClientToScreen(client, &origin)) return nullptr;
    return game;
}

jlong JNICALL prepare(JNIEnv*, jclass, jint width, jint height) {
    if (width <= 0 || height <= 0 || width > 8192 || height > 8192
            || static_cast<std::int64_t>(width) * height > 32 * 1024 * 1024) {
        overlay.hide();
        return 0;
    }
    const HGLRC context = wglGetCurrentContext();
    POINT origin{};
    const HWND game = context ? gameWindow(width, height, origin) : nullptr;
    if (!game) {
        overlay.hide();
        return 0;
    }
    if (overlay.window && (overlay.owner != game || !IsWindow(overlay.window))) overlay.close();
    if (!overlay.window && !overlay.create(game, width, height)) return 0;
    if (!overlay.resize(width, height)) return 0;
    return reinterpret_cast<jlong>(context);
}

jboolean JNICALL present(JNIEnv*, jclass) {
    POINT destination{};
    if (!overlay.window || !overlay.pixels || !overlay.owner
            || gameWindow(overlay.width, overlay.height, destination) != overlay.owner) {
        overlay.hide();
        return JNI_FALSE;
    }
    const auto now = GetTickCount64();
    if (overlay.lastPresent && now - overlay.lastPresent < 16) return JNI_TRUE;
    DWORD affinity = 0;
    if (!GetWindowDisplayAffinity(overlay.window, &affinity) || affinity != excludeFromCapture) {
        overlay.close();
        return JNI_FALSE;
    }

    // The caller binds the private FBO and unbinds any pixel pack buffer.
    GdiFlush();
    glPushClientAttrib(GL_CLIENT_PIXEL_STORE_BIT);
    glPixelStorei(GL_PACK_ALIGNMENT, 4);
    glPixelStorei(GL_PACK_ROW_LENGTH, 0);
    glPixelStorei(GL_PACK_SKIP_ROWS, 0);
    glPixelStorei(GL_PACK_SKIP_PIXELS, 0);
    glReadPixels(0, 0, overlay.width, overlay.height, bgra, GL_UNSIGNED_BYTE, overlay.pixels);
    glPopClientAttrib();

    POINT source{};
    SIZE size{overlay.width, overlay.height};
    BLENDFUNCTION blend{AC_SRC_OVER, 0, 255, AC_SRC_ALPHA};
    if (!UpdateLayeredWindow(overlay.window, nullptr, &destination, &size, overlay.surface,
            &source, 0, &blend, ULW_ALPHA)) {
        overlay.hide();
        return JNI_FALSE;
    }
    overlay.lastPresent = now;
    if (!IsWindowVisible(overlay.window)) ShowWindow(overlay.window, SW_SHOWNOACTIVATE);
    return IsWindowVisible(overlay.window) ? JNI_TRUE : JNI_FALSE;
}

void JNICALL hide(JNIEnv*, jclass) { overlay.hide(); }
jlong JNICALL close(JNIEnv*, jclass) {
    overlay.close();
    return reinterpret_cast<jlong>(wglGetCurrentContext());
}
}

namespace Dev1ceNative {
bool RegisterStreamOverlay(JNIEnv* env, jclass bridge) {
    const JNINativeMethod methods[] = {
        { const_cast<char*>("streamOverlayPrepare"), const_cast<char*>("(II)J"), reinterpret_cast<void*>(&prepare) },
        { const_cast<char*>("streamOverlayPresent"), const_cast<char*>("()Z"), reinterpret_cast<void*>(&present) },
        { const_cast<char*>("streamOverlayHide"), const_cast<char*>("()V"), reinterpret_cast<void*>(&hide) },
        { const_cast<char*>("streamOverlayClose"), const_cast<char*>("()J"), reinterpret_cast<void*>(&close) }
    };
    return env->RegisterNatives(bridge, methods, sizeof(methods) / sizeof(methods[0])) == JNI_OK;
}
}
