#pragma once
#include "imgui.h"

class c_colors
{
public:

	ImVec4 accent = ImColor(255, 129, 216);

	struct
	{
		ImVec4 background = ImColor(18, 21, 29);
		ImVec4 name = ImColor(244, 246, 252);
		ImVec4 year = ImColor(166, 176, 197);
	} window;

	struct
	{
		ImVec4 label = ImColor(244, 246, 252);
		ImVec4 background = ImColor(26, 30, 41);
		ImVec4 stroke = ImColor(52, 60, 78);
		ImVec4 line = ImColor(255, 129, 216);
		ImVec4 favorite_inactive = ImColor(144, 155, 180);
		ImVec4 favorite_active = ImColor(255, 129, 216);
	} child;

	struct
	{
		ImVec4 label = ImColor(235, 238, 255);
		ImVec4 label_inactive = ImColor(166, 176, 197);
		ImVec4 background = ImColor(44, 51, 67);
	} widgets;

	struct
	{
		ImVec4 icon = ImColor(166, 176, 197);
	} section;

	struct
	{
		ImVec4 label = ImColor(166, 176, 197);
	} favorite_button;

	struct
	{
		ImVec4 background = ImColor(26, 30, 41);
	} dropdown;

	struct
	{
		ImVec4 background = ImColor(26, 30, 41);
	} colorpicker;

	struct
	{
		ImVec4 background = ImColor(26, 30, 41);
		ImVec4 button_bg = ImColor(44, 51, 67);
	} keybind;

	struct
	{
		ImVec4 background = ImColor(1, 1, 1);
		ImVec4 label = ImColor(255, 129, 216);
	} notify;

	struct
	{
		ImVec4 background = ImColor(1, 1, 1);
		ImVec4 text = ImColor(235, 238, 255);
		ImVec4 line = ImColor(255, 129, 216);
	} watermark;
};

inline c_colors clr_instance;
inline c_colors* clr = &clr_instance;
