#include "ConsoleUI.hpp"
#include <cstdio>
#include <cstring>

namespace Dev1ce {

CRITICAL_SECTION ConsoleUI::s_CriticalSection;
char ConsoleUI::s_StatusText[512] = { 0 };
int ConsoleUI::s_Progress = -1;
std::atomic<bool> ConsoleUI::s_Running(false);
HANDLE ConsoleUI::s_hAnimationThread = nullptr;
DWORD ConsoleUI::s_OriginalConsoleMode = 0;
HANDLE ConsoleUI::s_hConsole = INVALID_HANDLE_VALUE;

namespace {

bool virtualTerminal = false;

void DrawStatus(HANDLE console, const char* status, int progress, bool final) {
    if (!virtualTerminal) {
        if (final) printf("\n  %s\n", status);
        return;
    }

    CONSOLE_SCREEN_BUFFER_INFO info{};
    int columns = 80;
    if (GetConsoleScreenBufferInfo(console, &info)) {
        columns = info.srWindow.Right - info.srWindow.Left + 1;
    }
    const int indent = columns >= 20 ? 2 : 0;
    printf("\r\x1b[2K%*s", indent, "");

    if (progress >= 0 && columns >= 28) {
        const int width = columns >= 72 ? 28 : (columns - 18) / 2;
        const int percent = progress > 100 ? 100 : progress;
        const int filled = percent * width / 100;
        const int textWidth = columns - indent - width - 8;
        printf("\x1b[48;2;48;218;105m%*s\x1b[48;2;22;50;34m%*s"
               "\x1b[0m\x1b[97m  %3d%%  %.*s\x1b[0m",
               filled, "", width - filled, "", percent, textWidth, status);
    } else {
        const char* label = final ? "" : "\x1b[90mRUN  ";
        const int available = columns - indent - (final ? 0 : 5) - 1;
        printf("%s\x1b[97m%.*s\x1b[0m", label, available > 0 ? available : 0, status);
    }

    if (final) putchar('\n');
}

} // namespace

void ConsoleUI::PrintBanner() {
    const char* banner[] = {
        " ____   _____ __     __  _   ____  _____ ",
        "|  _ \\ | ____|\\ \\   / / / | / ___|| ____|",
        "| | | ||  _|   \\ \\ / /  | || |    |  _|  ",
        "| |_| || |___   \\ V /   | || |___ | |___",
        "|____/ |_____|   \\_/    |_| \\____||_____|"
    };
    CONSOLE_SCREEN_BUFFER_INFO info{};
    const int columns = GetConsoleScreenBufferInfo(s_hConsole, &info)
        ? info.srWindow.Right - info.srWindow.Left + 1 : 80;
    const auto center = [columns](const char* text) {
        const int length = static_cast<int>(strlen(text));
        printf("%*s%s\n", columns > length ? (columns - length) / 2 : 0, "", text);
    };
    printf("\n\n");
    if (virtualTerminal) printf("\x1b[97m");
    if (columns >= 42) {
        for (const char* line : banner) center(line);
    } else {
        center("DEV1CE");
    }
    printf("\n");
    center("Ghost Client");
    if (virtualTerminal) printf("\x1b[0m");
    printf("\n\n");
    fflush(stdout);
}

void ConsoleUI::Initialize() {
    InitializeCriticalSection(&s_CriticalSection);
    s_hConsole = GetStdHandle(STD_OUTPUT_HANDLE);

    virtualTerminal = GetConsoleMode(s_hConsole, &s_OriginalConsoleMode)
        && SetConsoleMode(s_hConsole, s_OriginalConsoleMode | ENABLE_VIRTUAL_TERMINAL_PROCESSING);

    SetConsoleTitleW(L"Dev1ce v1 | Internal");
    strcpy_s(s_StatusText, "Ready");
    PrintBanner();
}

void ConsoleUI::Shutdown() {
    StopAnimation();
    if (virtualTerminal) SetConsoleMode(s_hConsole, s_OriginalConsoleMode);
    DeleteCriticalSection(&s_CriticalSection);
}

void ConsoleUI::SetStatusText(const char* text) {
    EnterCriticalSection(&s_CriticalSection);
    strncpy_s(s_StatusText, text, _TRUNCATE);
    LeaveCriticalSection(&s_CriticalSection);
}

void ConsoleUI::SetProgress(int percent) {
    EnterCriticalSection(&s_CriticalSection);
    s_Progress = percent;
    LeaveCriticalSection(&s_CriticalSection);
}

void ConsoleUI::PrintError(const char* action, DWORD errorCode) {
    wchar_t* msgBuf = nullptr;
    FormatMessageW(
        FORMAT_MESSAGE_ALLOCATE_BUFFER | FORMAT_MESSAGE_FROM_SYSTEM | FORMAT_MESSAGE_IGNORE_INSERTS,
        nullptr, errorCode, MAKELANGID(LANG_NEUTRAL, SUBLANG_DEFAULT),
        (LPWSTR)&msgBuf, 0, nullptr);

    char errorStr[512] = "unknown";
    if (msgBuf) {
        WideCharToMultiByte(CP_UTF8, 0, msgBuf, -1, errorStr, 512, nullptr, nullptr);
        LocalFree(msgBuf);

        size_t len = strlen(errorStr);
        while (len > 0 && (errorStr[len - 1] == '\r' || errorStr[len - 1] == '\n')) {
            errorStr[--len] = '\0';
        }
    }

    EnterCriticalSection(&s_CriticalSection);
    if (virtualTerminal) printf("\r\x1b[2K");
    printf("  [!] %s failed with error %lu: %s\n", action, errorCode, errorStr);
    fflush(stdout);
    LeaveCriticalSection(&s_CriticalSection);
}

void ConsoleUI::StartAnimation() {
    if (s_Running) return;
    s_Running = true;
    if (!virtualTerminal) return;

    s_hAnimationThread = CreateThread(nullptr, 0, AnimationThread, nullptr, 0, nullptr);
}

void ConsoleUI::StopAnimation() {
    if (!s_Running) return;
    s_Running = false;
    if (s_hAnimationThread) {
        WaitForSingleObject(s_hAnimationThread, INFINITE);
        CloseHandle(s_hAnimationThread);
        s_hAnimationThread = nullptr;
    }

    DrawStatus(s_hConsole, s_StatusText, s_Progress, true);
    fflush(stdout);
}

DWORD WINAPI ConsoleUI::AnimationThread(LPVOID) {
    char lastStatus[sizeof(s_StatusText)]{};
    int lastProgress = -2;
    SHORT lastColumns = -1;

    while (s_Running) {
        EnterCriticalSection(&s_CriticalSection);
        CONSOLE_SCREEN_BUFFER_INFO info{};
        GetConsoleScreenBufferInfo(s_hConsole, &info);
        const SHORT columns = info.srWindow.Right - info.srWindow.Left + 1;
        if (lastProgress != s_Progress || lastColumns != columns || strcmp(lastStatus, s_StatusText) != 0) {
            DrawStatus(s_hConsole, s_StatusText, s_Progress, false);
            fflush(stdout);
            strcpy_s(lastStatus, s_StatusText);
            lastProgress = s_Progress;
            lastColumns = columns;
        }
        LeaveCriticalSection(&s_CriticalSection);
        Sleep(50);
    }

    return 0;
}

} // namespace Dev1ce
