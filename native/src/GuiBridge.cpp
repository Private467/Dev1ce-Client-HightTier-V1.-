#include <windows.h>
#include <GL/gl.h>
#include "HatGui.hpp"
#include "framework/settings/functions.h"
#include "backends/imgui_impl_opengl2.h"
#include "framework/data/fonts.h"
#include <chrono>
#include <unordered_map>

namespace {
ImGuiContext* context = nullptr;
HGLRC glContext = nullptr;
ImFont* headingFont = nullptr;
ImFont* cardFont = nullptr;
float screenScale = 1, columnWidth = 295;
int activeTab = 0;
float tabProgress = 0.f;
jmethodID drawPageMethod = nullptr;
bool showPreview = true, typing = false, cardOpen = false, moduleVisible = false;
constexpr float menuWidth = 960.f;
constexpr float menuHeight = 560.f;
constexpr float sidebarWidth = 190.f;
constexpr float topbarHeight = 54.f;
constexpr float contentTop = 143.f;
constexpr float previewWidth = 222.f;
const char* tabNames[] = {"Combat", "Utility", "Legit", "Render", "Profiles"};
std::chrono::steady_clock::time_point lastFrame;
std::unordered_map<ImGuiID, std::vector<char>> textBuffers;
struct Utf {
    JNIEnv* env; jstring value; const char* chars;
    Utf(JNIEnv* e, jstring v) : env(e), value(v), chars(v ? e->GetStringUTFChars(v, nullptr) : nullptr) {}
    ~Utf() { if (chars) env->ReleaseStringUTFChars(value, chars); }
    const char* get() const { return chars ? chars : ""; }
};
void setupFonts() {
    auto& io = GetIO();
    ImFontConfig cfg;
    cfg.FontDataOwnedByAtlas = false;
    // Keep glyph detail when enlarged, without changing widget metrics.
    cfg.RasterizerDensity = 2.f;
    cfg.OversampleH = 2;
    cfg.OversampleV = 2;
    headingFont = io.Fonts->AddFontFromMemoryTTF(inter_semibold_hex, sizeof inter_semibold_hex, SCALE(30.f), &cfg, io.Fonts->GetGlyphRangesCyrillic());
    cardFont = io.Fonts->AddFontFromMemoryTTF(inter_semibold_hex, sizeof inter_semibold_hex, SCALE(15.f), &cfg, io.Fonts->GetGlyphRangesCyrillic());
            var->font.inter[0] = io.Fonts->AddFontFromMemoryTTF(inter_semibold_hex, sizeof inter_semibold_hex, SCALE(12.f), &cfg, io.Fonts->GetGlyphRangesCyrillic());
            var->font.inter[1] = io.Fonts->AddFontFromMemoryTTF(inter_medium_hex, sizeof inter_medium_hex, SCALE(12.f), &cfg, io.Fonts->GetGlyphRangesCyrillic());
            var->font.inter[2] = io.Fonts->AddFontFromMemoryTTF(inter_medium_hex, sizeof inter_medium_hex, SCALE(10.f), &cfg, io.Fonts->GetGlyphRangesCyrillic());
            var->font.inter[3] = io.Fonts->AddFontFromMemoryTTF(inter_semibold_hex, sizeof inter_semibold_hex, SCALE(13.f), &cfg, io.Fonts->GetGlyphRangesCyrillic());

            var->font.icons[0] = io.Fonts->AddFontFromMemoryTTF(logotype_hex, sizeof logotype_hex, SCALE(30.f), &cfg, io.Fonts->GetGlyphRangesCyrillic());
            var->font.icons[1] = io.Fonts->AddFontFromMemoryTTF(section_icons_hex, sizeof section_icons_hex, SCALE(18.f), &cfg, io.Fonts->GetGlyphRangesCyrillic());
            var->font.icons[2] = io.Fonts->AddFontFromMemoryTTF(icons_hex, sizeof icons_hex, SCALE(10.f), &cfg, io.Fonts->GetGlyphRangesCyrillic());
            var->font.icons[3] = io.Fonts->AddFontFromMemoryTTF(child_icons_hex, sizeof child_icons_hex, SCALE(12.f), &cfg, io.Fonts->GetGlyphRangesCyrillic());
            var->font.icons[4] = io.Fonts->AddFontFromMemoryTTF(icons_hex, sizeof icons_hex, SCALE(8.f), &cfg, io.Fonts->GetGlyphRangesCyrillic());
            var->font.icons[5] = io.Fonts->AddFontFromMemoryTTF(icons_hex, sizeof icons_hex, SCALE(11.f), &cfg, io.Fonts->GetGlyphRangesCyrillic());
            var->font.icons[6] = io.Fonts->AddFontFromMemoryTTF(keybind_icons_hex, sizeof keybind_icons_hex, SCALE(10.f), &cfg, io.Fonts->GetGlyphRangesCyrillic());
            var->font.icons[7] = io.Fonts->AddFontFromMemoryTTF(keybind_icons_hex, sizeof keybind_icons_hex, SCALE(5.f), &cfg, io.Fonts->GetGlyphRangesCyrillic());
            var->font.icons[8] = io.Fonts->AddFontFromMemoryTTF(icons_hex, sizeof icons_hex, SCALE(15.f), &cfg, io.Fonts->GetGlyphRangesCyrillic());
            var->font.icons[9] = io.Fonts->AddFontFromMemoryTTF(color_icons_hex, sizeof color_icons_hex, SCALE(11.f), &cfg, io.Fonts->GetGlyphRangesCyrillic());


}
void setupStyle() {
    clr->window.background = ImColor(0, 0, 0);
    clr->child.background = ImColor(10, 10, 10);
    clr->child.stroke = clr->child.line = ImColor(32, 32, 32);
    clr->child.label = clr->widgets.label = ImColor(237, 237, 237);
    clr->widgets.label_inactive = clr->child.favorite_inactive = ImColor(161, 161, 161);
    clr->widgets.background = ImColor(26, 26, 26);
    clr->dropdown.background = clr->colorpicker.background = ImColor(10, 10, 10);
    clr->keybind.background = clr->dropdown.background;
    clr->keybind.button_bg = clr->widgets.background;
    elements->content.padding = ImVec2(12, 12);
    elements->content.spacing = ImVec2(10, 10);
    elements->widgets.rounding = 5.f;

    StyleColorsDark();
    auto& style = GetStyle();
    style.WindowPadding = ImVec2(0, 0);
    style.ItemSpacing = ImVec2(10, 10);
    style.WindowRounding = 8;
    style.ChildRounding = 5;
    style.FrameRounding = 5;
    style.PopupRounding = 6;
    style.WindowBorderSize = 0;
    style.ScrollbarSize = 6;
    style.Colors[ImGuiCol_Text] = clr->widgets.label;
    style.Colors[ImGuiCol_TextDisabled] = clr->widgets.label_inactive;
    style.Colors[ImGuiCol_WindowBg] = clr->window.background;
    style.Colors[ImGuiCol_ChildBg] = clr->window.background;
    style.Colors[ImGuiCol_PopupBg] = clr->dropdown.background;
    style.Colors[ImGuiCol_Border] = clr->child.stroke;
    style.Colors[ImGuiCol_FrameBg] = clr->child.background;
    style.Colors[ImGuiCol_FrameBgHovered] = clr->widgets.background;
    style.Colors[ImGuiCol_FrameBgActive] = ImColor(35, 35, 35);
    style.Colors[ImGuiCol_Button] = clr->child.background;
    style.Colors[ImGuiCol_ButtonHovered] = clr->widgets.background;
    style.Colors[ImGuiCol_ButtonActive] = ImColor(40, 40, 40);
    style.Colors[ImGuiCol_CheckMark] = clr->widgets.label;
    style.Colors[ImGuiCol_ScrollbarBg] = clr->window.background;
    style.Colors[ImGuiCol_ScrollbarGrab] = clr->child.stroke;
    style.Colors[ImGuiCol_ScrollbarGrabHovered] = ImColor(72, 72, 72);
    style.Colors[ImGuiCol_ScrollbarGrabActive] = ImColor(90, 90, 90);
}
void close() {
    if (!context) return;
    ImGuiContext* previous = GetCurrentContext();
    SetCurrentContext(context);
    if (glContext != wglGetCurrentContext()) ImGui_ImplOpenGL2_ForgetFontTexture();
    ImGui_ImplOpenGL2_Shutdown();
    gui->clear_animations();
    textBuffers.clear();
    tabProgress = 0.f;
    DestroyContext(context);
    SetCurrentContext(previous == context ? nullptr : previous);
    headingFont = cardFont = nullptr;
    context = nullptr; glContext = nullptr; typing = false; drawPageMethod = nullptr;
}
void skinFace(ImDrawList* list, ImTextureID skin, ImVec2 origin, float unit,
              float x, float y, float u, float v, float width, float height) {
    ImVec2 min = origin + ImVec2(x, y) * unit;
    list->AddImage(skin, min, min + ImVec2(width, height) * unit,
                   ImVec2(u, v) / 64, ImVec2(u + width, v + height) / 64);
}
void preview(int skin, int flags, ImU32 color, float lineWidth) {
    if (!showPreview || activeTab != 3 || !skin) return;
    auto* main = FindWindowByName("menu");
    if (!main) return;
    const ImVec2 pos = main->Pos + ImVec2(main->Size.x - SCALE(previewWidth), SCALE(contentTop + 10.f));
    SetNextWindowPos(pos, ImGuiCond_Always);
    SetNextWindowSize(SCALE(212, 373));
    PushStyleColor(ImGuiCol_WindowBg, clr->child.background);
    Begin("ESP Preview", nullptr, ImGuiWindowFlags_NoDecoration | ImGuiWindowFlags_NoSavedSettings);
    auto* list = GetWindowDrawList();
    list->AddRectFilled(pos, pos + SCALE(212, 373), draw->get_clr(clr->child.background), SCALE(5.f));
    list->AddRect(pos, pos + SCALE(212, 373), draw->get_clr(clr->child.stroke), SCALE(5.f));
    list->AddLine(pos + SCALE(0, 30), pos + SCALE(212, 30), draw->get_clr(clr->child.line));
    list->AddText(var->font.inter[0], SCALE(12.f), pos + SCALE(12, 9), draw->get_clr(clr->child.label), "Player Highlight / Steve");
    const ImVec2 origin = pos + SCALE(106, 43), boxMin = pos + SCALE(18, 39), boxMax = pos + SCALE(194, 367);
    auto texture=(ImTextureID)(intptr_t)static_cast<GLuint>(skin);
    skinFace(list,texture,origin,SCALE(10.f),-4,0,8,8,8,8);
    skinFace(list,texture,origin,SCALE(10.f),-4,8,20,20,8,12);
    skinFace(list,texture,origin,SCALE(10.f),-8,8,44,20,4,12);
    skinFace(list,texture,origin,SCALE(10.f),4,8,36,52,4,12);
    skinFace(list,texture,origin,SCALE(10.f),-4,20,4,20,4,12);
    skinFace(list,texture,origin,SCALE(10.f),0,20,20,52,4,12);
    if (flags&1) {
        if (flags&2) list->AddRectFilled(boxMin,boxMax,(color&~IM_COL32_A_MASK)|(38u<<IM_COL32_A_SHIFT));
        list->AddRect(boxMin,boxMax,color,0,0,lineWidth);
        if (flags&8) {
            const ImVec2 offset(6,-4);
            list->AddRect(boxMin+offset,boxMax+offset,color,0,0,lineWidth);
            for(ImVec2 corner : {boxMin,ImVec2(boxMax.x,boxMin.y),boxMax,ImVec2(boxMin.x,boxMax.y)}) list->AddLine(corner,corner+offset,color,lineWidth);
        }
    }
    if (flags&4) { list->AddRectFilled(boxMin-ImVec2(8,0),ImVec2(boxMin.x-5,boxMax.y),IM_COL32(20,20,20,255)); list->AddRectFilled(ImVec2(boxMin.x-8,boxMin.y+100),ImVec2(boxMin.x-5,boxMax.y),IM_COL32(96,220,118,255)); }
    End(); PopStyleColor();
}
void menu(JNIEnv* env, jobject screen, jmethodID drawPage, int brand, bool hasPreview) {
    const ImVec2 dimensions(SCALE(menuWidth), SCALE(menuHeight));
    const ImVec2 display = GetIO().DisplaySize;
    SetNextWindowSize(dimensions, ImGuiCond_Always);
    SetNextWindowPos((display - dimensions) * .5f, ImGuiCond_Once);
    Begin("menu", nullptr, var->window.flags);
    const ImVec2 previousPos = GetWindowPos();
    const ImVec2 bounds = display - dimensions;
    const ImVec2 clamped(ImClamp(previousPos.x, 0.f, ImMax(0.f, bounds.x)),
                         ImClamp(previousPos.y, 0.f, ImMax(0.f, bounds.y)));
    if (previousPos.x != clamped.x || previousPos.y != clamped.y) SetWindowPos(clamped);
    const ImVec2 pos = GetWindowPos(), size = GetWindowSize();
    auto* list = GetWindowDrawList();
    const ImU32 text = draw->get_clr(clr->widgets.label);
    const ImU32 muted = draw->get_clr(clr->widgets.label_inactive);
    const ImU32 border = draw->get_clr(clr->child.stroke);
    list->AddRectFilled(pos, pos + size, draw->get_clr(clr->window.background), SCALE(8.f));
    list->AddRect(pos + ImVec2(.5f, .5f), pos + size - ImVec2(.5f, .5f), border, SCALE(8.f));
    list->AddLine(pos + SCALE(0, topbarHeight), pos + ImVec2(size.x, SCALE(topbarHeight)), border);
    list->AddLine(pos + SCALE(sidebarWidth, 0), pos + ImVec2(SCALE(sidebarWidth), size.y), border);

    if (brand > 0) {
        list->AddImage((ImTextureID)(intptr_t)static_cast<GLuint>(brand), pos + SCALE(15, 13), pos + SCALE(57, 41));
    } else {
        list->AddText(headingFont, SCALE(24.f), pos + SCALE(16, 14), text, "v1");
    }
    list->AddText(var->font.inter[0], SCALE(14.f), pos + SCALE(56, 20), text, "Internal Client");
    list->AddText(var->font.inter[1], var->font.inter[1]->FontSize,
                  pos + SCALE(sidebarWidth + 24.f, 20.f),
                  muted, "v1 Internal Archive");
    SetCursorPos(ImVec2(size.x - SCALE(104.f), SCALE(17.f)));
    Checkbox("Favorites", &var->gui.favorite_childs);

    list->AddText(var->font.inter[0], SCALE(13.f), pos + SCALE(18, 73), text, "Modules");
    for (int i = 0; i < IM_ARRAYSIZE(tabNames); ++i) {
        SetCursorPos(SCALE(10.f, 98.f + 34.f * i));
        PushStyleColor(ImGuiCol_Text, i == activeTab ? clr->widgets.label : clr->widgets.label_inactive);
        PushStyleColor(ImGuiCol_Header, ImVec4(.075f, .075f, .075f, 1));
        PushStyleColor(ImGuiCol_HeaderHovered, clr->widgets.background);
        PushStyleColor(ImGuiCol_HeaderActive, ImVec4(.16f, .16f, .16f, 1));
        if (Selectable(tabNames[i], i == activeTab, ImGuiSelectableFlags_None, SCALE(sidebarWidth - 20, 28))) {
            if (activeTab != i) {
                activeTab = i;
                var->gui.section_count = i;
                tabProgress = 0;
            }
        }
        PopStyleColor(4);
    }

    const float titleX = SCALE(sidebarWidth + 24);
    list->AddText(headingFont, headingFont->FontSize, pos + ImVec2(titleX, SCALE(73.f)), text, tabNames[activeTab]);
    list->AddText(var->font.inter[1], SCALE(13.f), pos + ImVec2(titleX, SCALE(111.f)), muted, "Local settings");
    const float contentY = SCALE(contentTop);
    list->AddLine(pos + ImVec2(SCALE(sidebarWidth), contentY), pos + ImVec2(size.x, contentY), border);

    tabProgress = ImMin(1.f, tabProgress + GetIO().DeltaTime / .15f);
    const float eased = tabProgress * tabProgress * (3.f - 2.f * tabProgress);
    var->gui.content_alpha = ImLerp(.75f, 1.f, eased);
    const float previewSpace = activeTab == 3 && showPreview && hasPreview ? SCALE(previewWidth) : 0.f;
    SetCursorPos(ImVec2(SCALE(sidebarWidth) + 1, contentY + 1));
    PushStyleVar(ImGuiStyleVar_WindowPadding, SCALE(elements->content.padding));
    PushStyleVar(ImGuiStyleVar_ItemSpacing, SCALE(elements->content.spacing));
    PushID(activeTab);
    if (BeginChild("functional", ImVec2(size.x - SCALE(sidebarWidth) - previewSpace - 2, size.y - contentY - 2),
        ImGuiChildFlags_AlwaysUseWindowPadding, ImGuiWindowFlags_NoSavedSettings)) {
        PushStyleVar(ImGuiStyleVar_Alpha, var->gui.content_alpha);
        env->CallVoidMethod(screen, drawPage, activeTab, 0);
        PopStyleVar();
    }
    EndChild();
    PopID();
    PopStyleVar(2);
    End();
}
void JNICALL frame(JNIEnv* env, jclass, jobject screen, jint width, jint height, jint x, jint y,
                   jint skin, jint flags, jint color, jint brand, jfloat scale, jfloat lineWidth, jboolean focused) {
    HGLRC current = wglGetCurrentContext();
    if (!current || width <= 0 || height <= 0 || !screen)
        return;
    ImGuiContext* previous = GetCurrentContext();
    if (context && glContext != current) {
        if (previous == context)
            previous = nullptr;
        close();
    }
    if (!drawPageMethod) {
        auto klass = env->GetObjectClass(screen);
        if (!klass) return;
        drawPageMethod = env->GetMethodID(klass, "drawHatPage", "(II)V");
        env->DeleteLocalRef(klass);
        if (!drawPageMethod) return;
    }
    if (!context) {
        context = CreateContext();
        SetCurrentContext(context);
        glContext = current;
        GetIO().IniFilename = nullptr;
        GetIO().LogFilename = nullptr;
        setupFonts();
        setupStyle();
        GetIO().FontDefault = var->font.inter[0];
        ImGui_ImplOpenGL2_Init();
        lastFrame = std::chrono::steady_clock::now();
    }
    SetCurrentContext(context);
    auto& io = GetIO();
    screenScale = std::max(.01f, std::min({scale * var->stored_dpi / 100.f, width / (SCALE(menuWidth) + 18.f), height / (SCALE(menuHeight) + 18.f)}));
    io.DisplaySize = ImVec2(width / screenScale, height / screenScale);
    io.DisplayFramebufferScale = ImVec2(screenScale, screenScale);
    const auto now = std::chrono::steady_clock::now();
    io.DeltaTime = std::clamp(std::chrono::duration<float>(now - lastFrame).count(), .001f, .1f);
    lastFrame = now;
    io.AddFocusEvent(focused);
    if (focused)
        io.AddMousePosEvent(x / screenScale, y / screenScale);
    ImGui_ImplOpenGL2_NewFrame();
    NewFrame();
    const ImU32 rgba = IM_COL32((color >> 16) & 255, (color >> 8) & 255, color & 255, 255);
    menu(env, screen, drawPageMethod, brand, skin != 0);
    preview(skin, flags, rgba, std::max(.5f, lineWidth));
    Render();
    ImGui_ImplOpenGL2_RenderDrawData(GetDrawData());
    typing = io.WantTextInput;
    SetCurrentContext(previous);
}

ImGuiKey editKey(int key) {
    switch (key) {
        case 26: return ImGuiKey_A;
        case 28: return ImGuiKey_C;
        case 47: return ImGuiKey_V;
        case 49: return ImGuiKey_X;
        case 50: return ImGuiKey_Y;
        case 51: return ImGuiKey_Z;
        case 63: return ImGuiKey_LeftArrow;
        case 64: return ImGuiKey_UpArrow;
        case 65: return ImGuiKey_RightArrow;
        case 66: return ImGuiKey_DownArrow;
        case 83: return ImGuiKey_Backspace;
        case 84: return ImGuiKey_Tab;
        case 85: return ImGuiKey_Enter;
        case 87: return ImGuiKey_Escape;
        case 91: return ImGuiKey_End;
        case 92: return ImGuiKey_Home;
        case 95: return ImGuiKey_Delete;
        case 98: return ImGuiKey_LeftShift;
        case 99: return ImGuiKey_RightShift;
        case 100: return ImGuiKey_LeftCtrl;
        case 101: return ImGuiKey_RightCtrl;
        default: return ImGuiKey_None;
    }
}

void JNICALL input(JNIEnv*, jclass, jint kind, jint key, jboolean down, jint x, jint y, jint character, jfloat wheel) {
    if (!context)
        return;
    ImGuiContext* previous = GetCurrentContext();
    SetCurrentContext(context);
    auto& io = GetIO();
    if (kind == 1 || kind == 3 || (key > 0 && key <= 5))
        io.AddMousePosEvent(x / screenScale, y / screenScale);
    if (kind == 3)
        io.AddMouseWheelEvent(0, wheel / 120);
    else if (kind == 2 && key > 0 && key <= 5)
        io.AddMouseButtonEvent(key - 1, down);
    else if (kind == 2) {
        const ImGuiKey mapped = editKey(key);
        if (mapped != ImGuiKey_None)
            io.AddKeyEvent(mapped, down);
        if (key == 98 || key == 99)
            io.AddKeyEvent(ImGuiMod_Shift, down);
        if (key == 100 || key == 101)
            io.AddKeyEvent(ImGuiMod_Ctrl, down);
        if (down && character >= 32 && character != 127)
            io.AddInputCharacterUTF16(static_cast<ImWchar16>(character));
    }
    SetCurrentContext(previous);
}

void JNICALL closeMenu(JNIEnv*, jclass) { close(); }
jboolean JNICALL wantsText(JNIEnv*, jclass) { return typing; }

jboolean JNICALL visible(JNIEnv*, jclass) { return moduleVisible && !GetCurrentWindow()->SkipItems; }
void JNICALL togglePreview(JNIEnv*, jclass) { showPreview = !showPreview; }
bool beginCard(const char* title, const char* binding = nullptr, bool enabled = false,
               bool canToggle = false, bool collapsible = false) {
    const ImGuiID id = GetID(title);
    bool& favorite = var->gui.child_states[id];
    cardOpen = !var->gui.favorite_childs || favorite;
    moduleVisible = false;
    if (!cardOpen) return false;

    PushStyleVar(ImGuiStyleVar_WindowPadding, SCALE(14, 10));
    PushStyleVar(ImGuiStyleVar_ItemSpacing, SCALE(6, 6));
    PushStyleVar(ImGuiStyleVar_ChildBorderSize, 1.f);
    PushStyleColor(ImGuiCol_ChildBg, clr->child.background);
    const bool visible = BeginChild(id, ImVec2(columnWidth, 0),
        ImGuiChildFlags_Border | ImGuiChildFlags_AutoResizeY | ImGuiChildFlags_AlwaysAutoResize,
        ImGuiWindowFlags_NoScrollbar | ImGuiWindowFlags_NoScrollWithMouse | ImGuiWindowFlags_NoSavedSettings);
    PopStyleColor();
    PopStyleVar(3);
    if (!visible) return false;

    ImGuiWindow* window = GetCurrentWindow();
    ImDrawList* list = GetWindowDrawList();
    const ImVec2 start = GetCursorScreenPos();
    const float width = GetContentRegionAvail().x;
    // Use the same title baseline and allow long names to wrap inside the card.
    const float titleY = SCALE(29.f);
    const float titleWidth = ImMax(1.f, width);
    const ImVec2 titleSize = cardFont->CalcTextSizeA(cardFont->FontSize, FLT_MAX, titleWidth, title);
    const float header = titleY + titleSize.y + SCALE(10.f);
    const float right = start.x + width;
    const ImGuiID expansionId = GetID("##expanded");
    bool expanded = !collapsible || window->StateStorage.GetBool(expansionId);
    bool toggle = false;
    const ImU32 text = draw->get_clr(clr->widgets.label);
    const ImU32 muted = draw->get_clr(clr->widgets.label_inactive);
    const ImU32 border = draw->get_clr(clr->child.stroke);

    if (binding && *binding) {
        ImFont* font = var->font.inter[2];
        const float chipWidth = ImMin(font->CalcTextSizeA(font->FontSize, FLT_MAX, 0, binding).x + SCALE(12.f),
                                      ImMax(SCALE(12.f), width - SCALE(100.f)));
        const ImVec2 end = start + ImVec2(chipWidth, SCALE(20.f));
        list->AddRect(start, end, border, SCALE(4.f));
        list->PushClipRect(start, end, true);
        list->AddText(font, font->FontSize, start + SCALE(6, 4), muted, binding);
        list->PopClipRect();
    }
    if (canToggle) {
        const ImVec2 track(right - SCALE(88.f), start.y + SCALE(2.f));
        const ImVec2 extent = SCALE(31, 16);
        SetCursorScreenPos(track);
        toggle = InvisibleButton("##toggle", extent);
        const ImVec4 fill = enabled ? ImVec4(.86f, .86f, .86f, 1) : ImVec4(.27f, .27f, .27f, 1);
        list->AddRectFilled(track, track + extent, draw->get_clr(fill), extent.y * .5f);
        const float knobX = enabled ? extent.x - extent.y * .5f : extent.y * .5f;
        list->AddCircleFilled(track + ImVec2(knobX, extent.y * .5f), SCALE(5.5f),
                              enabled ? IM_COL32(24, 24, 24, 255) : text);
    }

    const ImVec2 pin(right - SCALE(44.f), start.y);
    SetCursorScreenPos(pin);
    if (InvisibleButton("##favorite", SCALE(20, 20)) && !var->gui.favorite_childs) favorite = !favorite;
    const ImVec2 diamond = pin + SCALE(10, 10);
    const ImVec2 points[] = {diamond + SCALE(0, -4), diamond + SCALE(4, 0),
                             diamond + SCALE(0, 4), diamond + SCALE(-4, 0)};
    if (favorite) list->AddConvexPolyFilled(points, IM_ARRAYSIZE(points), text);
    else list->AddPolyline(points, IM_ARRAYSIZE(points), muted, ImDrawFlags_Closed, 1.f);

    if (collapsible) {
        const ImVec2 arrow(right - SCALE(20.f), start.y);
        SetCursorScreenPos(arrow);
        const bool fold = InvisibleButton("##fold", SCALE(20, 20));
        SetCursorScreenPos(start + ImVec2(0, titleY - SCALE(2.f)));
        if (InvisibleButton("##title", ImVec2(width, titleSize.y + SCALE(4.f))) || fold) {
            expanded = !expanded;
            window->StateStorage.SetBool(expansionId, expanded);
        }
        const ImVec2 center = arrow + SCALE(10, 10);
        const float dy = SCALE(expanded ? -2.f : 2.f);
        const ImVec2 chevron[] = {center + ImVec2(-4, -dy), center + ImVec2(0, dy), center + ImVec2(4, -dy)};
        list->AddPolyline(chevron, IM_ARRAYSIZE(chevron), text, ImDrawFlags_None, 1.f);
    }
    list->AddText(cardFont, cardFont->FontSize, start + ImVec2(0, titleY), text, title, nullptr, titleWidth);
    if (expanded) list->AddLine(start + ImVec2(0, header - 3), ImVec2(right, start.y + header - 3), border);
    SetCursorScreenPos(start);
    Dummy(ImVec2(width, header));
    moduleVisible = expanded;
    return toggle;
}

jboolean JNICALL moduleSection(JNIEnv* env, jclass, jstring title, jstring binding, jboolean enabled, jboolean canToggle) {
    Utf name(env, title), key(env, binding);
    return beginCard(name.get(), key.get(), enabled, canToggle, true);
}

jboolean JNICALL container(JNIEnv* env, jclass, jint op, jstring name) {
    Utf text(env, name);
    switch (op) {
        case 0: return true;
        case 1: break;
        case 2: beginCard(text.get()); return false;
        case 3: if (cardOpen) EndChild(); cardOpen = moduleVisible = false; break;
        case 4:
            columnWidth = (GetCurrentWindow()->WorkRect.GetWidth() - GetStyle().ItemSpacing.x) / 2;
            BeginGroup(); {
                ImVec2 cursor = GetCursorPos();
                Dummy(ImVec2(columnWidth, 0));
                SetCursorPos(cursor);
            } break;
        case 5: EndGroup(); break;
        case 6: SameLine(0, GetStyle().ItemSpacing.x); break;
        case 7: PushID(text.get()); break;
        case 8: PopID(); break;
    }
    return true;
}
void JNICALL caption(JNIEnv* env, jclass, jstring label) {
    Utf text(env, label);
    PushStyleColor(ImGuiCol_Text, clr->widgets.label_inactive);
    TextWrapped("%s", text.get());
    PopStyleColor();
}
jboolean JNICALL action(JNIEnv* env, jclass, jstring label) {
    Utf text(env, label); return gui->button(text.get());
}
jboolean JNICALL keyBinding(JNIEnv* env, jclass, jstring name, jboolean capturing) {
    Utf key(env, name);
    const std::string label = capturing ? "Bind: press a key (Esc clears)" : "Bind: " + std::string(key.get());
    return gui->button(label);
}
jboolean JNICALL check(JNIEnv* env, jclass, jstring label, jboolean value) {
    Utf text(env, label); bool checked = value; gui->checkbox(text.get(), &checked); return checked;
}
jfloat JNICALL number(JNIEnv* env, jclass, jstring label, jfloat value, jfloat min, jfloat max, jboolean integral) {
    Utf text(env, label);
    if (min < max) gui->slider_float(text.get(), &value, min, max, integral ? "%.0f" : "%.2f", ImGuiSliderFlags_NoRoundToFormat);
    return value;
}
jfloat JNICALL tickNumber(JNIEnv* env, jclass, jstring label, jfloat value, jfloat min, jfloat max, jfloat step) {
    Utf text(env, label);
    if (min < max) {
        const char* format = step >= 1.f ? "%.0f" : step >= 0.1f ? "%.1f" : "%.3f";
        gui->slider_float(text.get(), &value, min, max, format, ImGuiSliderFlags_NoRoundToFormat, step);
    }
    return value;
}
jint JNICALL combo(JNIEnv* env, jclass, jstring label, jobjectArray values, jint selected) {
    const int count = env->GetArrayLength(values);
    if (count == 0 || GetCurrentWindow()->SkipItems)
        return selected;
    Utf text(env, label);
    std::vector<std::string> labels;
    std::vector<const char*> options;
    labels.reserve(count);
    options.reserve(count);
    for (int i = 0; i < count; ++i) {
        auto value = static_cast<jstring>(env->GetObjectArrayElement(values, i));
        { Utf item(env, value); labels.emplace_back(item.get()); }
        env->DeleteLocalRef(value);
    }
    for (const auto& option : labels)
        options.push_back(option.c_str());
    int index = std::clamp<int>(selected, 0, count - 1);
    gui->dropdown(text.get(), &index, options.data(), count);
    return index;
}

jboolean JNICALL colorEdit(JNIEnv* env, jclass, jstring label, jfloatArray value) {
    if (!value || env->GetArrayLength(value) < 3) return false;
    Utf text(env, label);
    float color[4] = {0, 0, 0, 1};
    env->GetFloatArrayRegion(value, 0, 3, color);
    const bool changed = gui->color_edit(text.get(), color, ImGuiColorEditFlags_NoAlpha);
    SameLine();
    TextUnformatted(text.get());
    if (changed)
        env->SetFloatArrayRegion(value, 0, 3, color);
    return changed;
}

jint JNICALL appearance(JNIEnv* env, jclass, jboolean apply, jfloatArray rgb, jint dpi) {
    if (!rgb || env->GetArrayLength(rgb) < 3) return var->stored_dpi;
    float channels[3];
    if (apply) {
        env->GetFloatArrayRegion(rgb, 0, 3, channels);
        if (env->ExceptionCheck()) return var->stored_dpi;
        clr->accent = ImVec4(channels[0], channels[1], channels[2], 1);
        clr->child.favorite_active = clr->accent;
        clr->child.line = ImLerp(clr->child.stroke, clr->accent, .55f);
        var->stored_dpi = std::clamp<int>(dpi, 75, 200);
    } else {
        channels[0] = clr->accent.x; channels[1] = clr->accent.y; channels[2] = clr->accent.z;
        env->SetFloatArrayRegion(rgb, 0, 3, channels);
    }
    return var->stored_dpi;
}

jstring editText(JNIEnv* env, jstring label, jstring value, bool submitOnEnter) {
    Utf hint(env, label);
    Utf initial(env, value);
    auto& storage = textBuffers[GetID(hint.get())];
    if (storage.empty()) storage.resize(512, 0);
    char* buffer = storage.data();
    if (!submitOnEnter) strncpy_s(buffer, 512, initial.get(), _TRUNCATE);
    SetNextItemWidth(GetContentRegionAvail().x);
    PushStyleColor(ImGuiCol_FrameBg, clr->widgets.background);
    PushStyleColor(ImGuiCol_FrameBgHovered, clr->dropdown.background);
    PushStyleColor(ImGuiCol_FrameBgActive, clr->dropdown.background);
    PushStyleVar(ImGuiStyleVar_FrameRounding, 4);
    std::string id = "##";
    id += hint.get();
    const bool submitted = gui->text_field(hint.get(), buffer, 512,
                                             submitOnEnter ? ImGuiInputTextFlags_EnterReturnsTrue : 0);
    PopStyleVar();
    PopStyleColor(3);
    if (!submitted) return submitOnEnter ? nullptr : value;
    jstring result = env->NewStringUTF(buffer);
    if (submitOnEnter) buffer[0] = 0;
    return result;
}

jstring JNICALL edit(JNIEnv* env, jclass, jstring label, jstring value) {
    return editText(env, label, value, true);
}

jstring JNICALL filter(JNIEnv* env, jclass, jstring label, jstring value) {
    return editText(env, label, value, false);
}

jint JNICALL confirm(JNIEnv* env, jclass, jstring message, jboolean open, jboolean confirmAction) {
    Utf text(env, message);
    if (open)
        OpenPopup("##hat_confirm");
    SetNextWindowSize(ImVec2(379, 0));
    PushStyleVar(ImGuiStyleVar_WindowPadding, ImVec2(14, 14));
    PushStyleVar(ImGuiStyleVar_WindowRounding, 4);
    PushStyleColor(ImGuiCol_PopupBg, clr->dropdown.background);
    int result = 0;
    if (BeginPopupModal("##hat_confirm", nullptr, ImGuiWindowFlags_NoTitleBar | ImGuiWindowFlags_AlwaysAutoResize)) {
        TextWrapped("%s", text.get());
        if (gui->button(confirmAction ? "Confirm" : "OK")) {
            result = 1;
            CloseCurrentPopup();
        }
        if (confirmAction) {
            if (gui->button("Cancel")) {
                result = -1;
                CloseCurrentPopup();
            }
        }
        EndPopup();
    }
    PopStyleColor();
    PopStyleVar(2);
    return result;
}
}

namespace Dev1ceNative {
bool RegisterHatGui(JNIEnv* env, jclass bridge) {
#define HAT_METHOD(name, signature, handler) {const_cast<char*>(name), const_cast<char*>(signature), reinterpret_cast<void*>(&handler)}
    const JNINativeMethod methods[] = {
        HAT_METHOD("hatFrame", "(Ljava/lang/Object;IIIIIIIIFFZ)V", frame),
        HAT_METHOD("hatInput", "(IIZIIIF)V", input),
        HAT_METHOD("hatClose", "()V", closeMenu),
        HAT_METHOD("hatTyping", "()Z", wantsText),
        HAT_METHOD("hatTogglePreview", "()V", togglePreview),
        HAT_METHOD("hatContainer", "(ILjava/lang/String;)Z", container),
        HAT_METHOD("hatVisible", "()Z", visible),
        HAT_METHOD("hatText", "(Ljava/lang/String;)V", caption),
        HAT_METHOD("hatModule", "(Ljava/lang/String;Ljava/lang/String;ZZ)Z", moduleSection),
        HAT_METHOD("hatButton", "(Ljava/lang/String;)Z", action),
        HAT_METHOD("hatBind", "(Ljava/lang/String;Z)Z", keyBinding),
        HAT_METHOD("hatCheck", "(Ljava/lang/String;Z)Z", check),
        HAT_METHOD("hatSlider", "(Ljava/lang/String;FFFZ)F", number),
        HAT_METHOD("hatTickSlider", "(Ljava/lang/String;FFFF)F", tickNumber),
        HAT_METHOD("hatCombo", "(Ljava/lang/String;[Ljava/lang/String;I)I", combo),
        HAT_METHOD("hatColor", "(Ljava/lang/String;[F)Z", colorEdit),
        HAT_METHOD("hatEdit", "(Ljava/lang/String;Ljava/lang/String;)Ljava/lang/String;", edit),
        HAT_METHOD("hatFilter", "(Ljava/lang/String;Ljava/lang/String;)Ljava/lang/String;", filter),
        HAT_METHOD("hatConfirm", "(Ljava/lang/String;ZZ)I", confirm),
        HAT_METHOD("hatAppearance", "(Z[FI)I", appearance)
    };
#undef HAT_METHOD
    return env->RegisterNatives(bridge, methods, IM_ARRAYSIZE(methods)) == JNI_OK;
}
}

