package dev.dev1ce.client.gui;

import dev.dev1ce.client.input.NativeKeyMap;
import dev.dev1ce.module.Module;
import dev.dev1ce.module.ModuleManager;
import dev.dev1ce.setting.Setting;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

public final class GuiAppearance {
   public static final String[] TABS = new String[]{"Combat", "Move", "Visual", "Block", "Utility", "Profiles", "Unload"};
   private static final int[] CATEGORIES = new int[]{0, 1, 2, 3, 4, 5};

   public static int category(int tab) {
      return CATEGORIES[tab];
   }

   public static int tab(int category) {
      for (int i = 0; i < CATEGORIES.length; i++) {
         if (CATEGORIES[i] == category) {
            return i;
         }
      }

      return tab(4);
   }

   public static boolean includes(int page, int category) {
      return page == category;
   }

   public static List<Module> entries(ModuleManager manager, int page) {
      List<Module> entries = new ArrayList<>();

      for (Module module : manager.all()) {
         if (includes(page, module.metadataCategory())) {
            entries.add(module);
         }
      }

      Collections.sort(entries, Comparator.comparing(Module::getName, String.CASE_INSENSITIVE_ORDER));
      return entries;
   }

   public static void configureMissing(Module gui) {
      if (gui != null) {
         boolean fresh = true;

         for (Setting<?> setting : gui.getSettings()) {
            fresh &= !setting.isConfigured();
         }

         if (fresh && gui.getBinding() == 0) {
            gui.setBinding(NativeKeyMap.MENU_F8);
         }

         configure(gui, "scale", "Medium (100%)");
         configure(gui, "accent_color", "1.0,0.5058824,0.8470588");
         configure(gui, "allow_input", "false");
         configure(gui, "wide", "false");
         configure(gui, "ui_size", "100");
      }
   }

   private static void configure(Module gui, String key, String value) {
      Setting<?> setting = gui.findSetting(key);
      if (setting != null && !setting.isConfigured()) {
         setting.parseAndSet(value);
         setting.saveCurrent();
      }
   }

   private GuiAppearance() {
   }
}
