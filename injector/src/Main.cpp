#include <windows.h>
#include "ConsoleUI.hpp"
#include "Injector.hpp"
#include "ProcessUtil.hpp"
#include <cstdio>
#include <vector>
#include <string>

using namespace Dev1ce;

int main() {
    ConsoleUI::Initialize();
    SetConsoleOutputCP(CP_UTF8);

    ConsoleUI::StartAnimation();
    ConsoleUI::SetStatusText("Searching for Minecraft 1.8.9...");

    std::vector<TargetWindow> windows = ProcessUtil::FindMinecraftWindows();
    if (windows.empty()) {
        ConsoleUI::StopAnimation();
        ConsoleUI::SetStatusText("Minecraft not found. Launch Minecraft 1.8.9 first.");
        printf("\n  Press Enter to exit...\n");
        getchar();
        ConsoleUI::Shutdown();
        return 1;
    }

    TargetWindow target = windows[0];
    if (windows.size() > 1) {
        ConsoleUI::StopAnimation();
        printf("\n  Multiple Java windows detected:\n");
        for (size_t i = 0; i < windows.size(); ++i) {
            printf("    [%zu] PID %lu - %ls\n", i + 1, windows[i].pid, windows[i].title.c_str());
        }
        printf("\n  Select target [1-%zu]: ", windows.size());
        size_t choice = 1;
        if (scanf_s("%zu", &choice) == 1 && choice >= 1 && choice <= windows.size()) {
            target = windows[choice - 1];
        }
        int c;
        while ((c = getchar()) != '\n' && c != EOF) {}
        ConsoleUI::StartAnimation();
    }

    std::wstring dllPath;
    std::wstring logPath;
    if (!Injector::ExtractBundledDll(dllPath, logPath)) {
        ConsoleUI::StopAnimation();
        printf("\n  Press Enter to exit...\n");
        getchar();
        ConsoleUI::Shutdown();
        return 1;
    }

    if (!Injector::InjectDll(target.pid, dllPath)) {
        ConsoleUI::StopAnimation();
        printf("\n  Press Enter to exit...\n");
        getchar();
        ConsoleUI::Shutdown();
        return 1;
    }

    bool ok = Injector::MonitorStartup(target.pid, logPath);
    ConsoleUI::StopAnimation();

    if (ok) {
        ConsoleUI::SetProgress(100);
        ConsoleUI::SetStatusText("Injected! Press F8 (or type !gui in chat) in-game to open the internal menu.");
        Sleep(2500);
    } else {
        printf("\n  Press Enter to exit...\n");
        getchar();
    }

    ConsoleUI::Shutdown();
    return ok ? 0 : 1;
}
