package dev.dev1ce.client.gui.settings;


import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.dev1ce.client.inventory.ItemPolicyService;
import dev.dev1ce.client.render.world.LoadedChunkAccess;
import dev.dev1ce.inject.Platform;
import dev.dev1ce.module.Module;
import dev.dev1ce.module.ModuleManager;
import dev.dev1ce.module.catalog.ModuleCatalog;
import dev.dev1ce.module.combat.WeaponsModule;
import dev.dev1ce.setting.BooleanSetting;
import dev.dev1ce.setting.ChoiceSetting;
import dev.dev1ce.setting.ColorSetting;
import dev.dev1ce.setting.NamedColorListSetting;
import dev.dev1ce.setting.NumberSetting;
import dev.dev1ce.setting.RangeSetting;
import dev.dev1ce.setting.Setting;
import dev.dev1ce.setting.StringListSetting;
import dev.dev1ce.setting.TextSetting;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;

import static dev.dev1ce.inject.NativeBridge.*;

public final class HatModuleSettings {
   private static final JsonObject METADATA = readMetadata();
   private static final List<String> ITEMS = readItems(false);
   private static final List<String> BLOCKS = readItems(true);
   private final ModuleManager manager;
   private final Consumer<String> report;
   private final Map<Setting<?>, String[]> options = new IdentityHashMap<>();
   private final Map<Setting<?>, Entries> lists = new IdentityHashMap<>();
   private final Map<Setting<?>, String> queries = new IdentityHashMap<>();
   private final Map<Setting<?>, JsonObject> schemas = new IdentityHashMap<>();

   public HatModuleSettings(ModuleManager manager, Consumer<String> report) {
      this.manager = manager;
      this.report = report;
   }

   public void draw(Module module) {
      for (ModuleSettingsLayout.Control control : ModuleSettingsLayout.controls(module)) {
         Setting<?> setting = control.setting;
         if (setting == null) {
            hatText(control.section.toUpperCase(Locale.ROOT));
            continue;
         }
         hatContainer(7, setting.getKey());
         try {
            if (module instanceof WeaponsModule && setting.getKey().equals("extra_items")) {
               WeaponsModule weapons = (WeaponsModule)module;
               boolean enabled = hatCheck("Sticks", weapons.sticksEnabled());
               if (enabled != weapons.sticksEnabled()) {
                  weapons.setSticksEnabled(enabled);
                  changed(module, setting, true);
               }
            }
            drawSetting(module, setting);
         } catch (IllegalArgumentException error) {
            this.report.accept(error.getMessage());
         } finally {
            hatContainer(8, null);
         }
      }
   }

   private void drawSetting(Module module, Setting<?> setting) {
      JsonObject info = metadata(module, setting);
      String label = text(info, "label", setting.getLabel());
      if (setting instanceof BooleanSetting) {
         BooleanSetting value = (BooleanSetting)setting;
         boolean next = hatCheck(label, value.isEnabled());
         if (next != value.isEnabled()) {
            value.set(next);
            changed(module, setting, true);
         }
      } else if (setting instanceof TextSetting) {
         TextSetting value = (TextSetting)setting;
         if (!value.get().isEmpty()) hatText(value.get());
         String submitted = hatEdit(label + " (Enter)", "");
         if (submitted != null && !submitted.trim().equals(value.get())) {
            value.parseAndSet(submitted);
            changed(module, setting, true);
         }
      } else if (setting instanceof ChoiceSetting) {
         ChoiceSetting value = (ChoiceSetting)setting;
         String[] choices = this.options.computeIfAbsent(setting, key -> value.getOptions().toArray(new String[0]));
         int selected = hatCombo(label, choices, value.index());
         if (selected != value.index()) {
            value.set(selected);
            changed(module, setting, true);
         }
      } else if (setting instanceof NumberSetting) {
         NumberSetting value = (NumberSetting)setting;
         JsonObject schema = this.schemas.computeIfAbsent(setting, key -> schema(module, key));
         double old = value.doubleValue();
         float step = parameter(schema, "step_observation");
         double next = isTickTiming(schema)
            ? hatTickSlider(label, (float)old, (float)value.getMinimum(), (float)value.getMaximum(), step)
            : slider(label, old, value.getMinimum(), value.getMaximum(), step);
         if (next != old) {
            value.set(next);
            changed(module, setting, true);
         }
      } else if (setting instanceof RangeSetting) {
         RangeSetting value = (RangeSetting)setting;
         RangeSetting.Value old = value.get();
         JsonObject extra = this.schemas.computeIfAbsent(setting, key -> schema(module, key)).getAsJsonObject("extra_ui_parameter_observations");
         double step = extra == null ? 0 : parameter(extra, "0x30");
         double lower = slider(label + " (min)", old.lower, value.minimum(), value.maximum(), step);
         double upper = slider(label + " (max)", old.upper, value.minimum(), value.maximum(), step);
         if (lower != old.lower || upper != old.upper) {
            value.set(new RangeSetting.Value(Math.min(lower, upper), Math.max(lower, upper)));
            changed(module, setting, true);
         }
      } else if (setting instanceof ColorSetting) {
         ColorSetting value = (ColorSetting)setting;
         ColorSetting.Value rgb = value.get();
         float[] channels = {rgb.red, rgb.green, rgb.blue};
         if (hatColor(label, channels)) {
            value.set(new ColorSetting.Value(channels[0], channels[1], channels[2]));
            changed(module, setting, true);
         }
      } else if (setting instanceof StringListSetting || setting instanceof NamedColorListSetting) {
         drawList(module, setting, label, info.get("suggestions_endpoint_present").getAsBoolean());
      }
   }

   private static double slider(String label, double old, double min, double max, double step) {
      float next = hatSlider(label, (float)old, (float)min, (float)max, step >= 1 && Math.rint(step) == step);
      if (next == (float)old) {
         return old;
      }
      double value = step > 0 ? min + Math.rint((next - min) / step) * step : next;
      return Math.max(min, Math.min(max, value));
   }

   private static boolean isTickTiming(JsonObject schema) {
      String format = text(schema, "format", "");
      float multiplier = parameter(schema, "extra_ui_parameter_observation");
      // Timing values are stored in ticks even when displayed in ms or seconds.
      return format.endsWith(" ticks")
         || (format.endsWith(" ms") && multiplier == 50.0F)
         || (format.endsWith(" s") && multiplier == 0.05F);
   }

   private void drawList(Module module, Setting<?> setting, String label, boolean suggest) {
      Entries entries = this.lists.computeIfAbsent(setting, key -> list(module, key));
      hatText(label);
      if (suggest) {
         String query = hatFilter("Search catalog", this.queries.getOrDefault(setting, "")).trim();
         this.queries.put(setting, query);
         if (!query.isEmpty()) {
            String needle = query.toLowerCase(Locale.ROOT);
            int count = 0;
            for (String candidate : suggestions(module)) {
               if (candidate.toLowerCase(Locale.ROOT).contains(needle)) {
                  if (hatButton("+ " + candidate)) {
                     entries.add(candidate, new float[]{1, 1, 1});
                     break;
                  }
                  if (++count == 6) {
                     break;
                  }
               }
            }
         }
      } else {
         String name = hatEdit("Add entry", "");
         if (name != null && !name.trim().isEmpty()) {
            String value = name.trim();
            if (!module.getName().equals("Friends") || value.matches("[a-zA-Z0-9_]{1,16}")) {
               entries.add(value, new float[]{1, 1, 1});
            } else {
               this.report.accept("Invalid player name");
            }
         }
      }

      for (long i = 0; i < entries.size(); i++) {
         String name = entries.name(i);
         hatContainer(7, Long.toString(i));
         try {
            if (setting instanceof NamedColorListSetting) {
               float[] color = entries.color(i);
               if (hatColor(name, color)) {
                  entries.color(i, color);
               }
            }
            if (hatButton("Remove " + name)) {
               entries.remove(i);
               break;
            }
         } finally {
            hatContainer(8, null);
         }
      }
   }

   private void changed(Module module, Setting<?> setting, boolean dirty) {
      module.afterSettingControl(setting.getKey(), this.manager.context());
      if (dirty) {
         this.manager.configurationSession().controlChanged();
      }
      this.manager.persist();
   }

   private static JsonObject readMetadata() {
      try (InputStreamReader reader = new InputStreamReader(Platform.resource("/assets/dev1ce/WidgetMetadata.json"), StandardCharsets.UTF_8)) {
         return new JsonParser().parse(reader).getAsJsonObject();
      } catch (IOException var14) {
         throw new ExceptionInInitializerError(var14);
      }
   }

   private static String text(JsonObject row, String key, String fallback) {
      JsonElement value = row.get(key);
      return value != null && !value.isJsonNull() ? value.getAsString() : fallback;
   }

   private static float parameter(JsonObject row, String key) {
      JsonElement value = row.get(key);
      return value == null ? 0.0F : value.getAsJsonObject().get("value").getAsFloat();
   }

   private static JsonObject schema(Module module, Setting<?> setting) {
      for (JsonElement row : ModuleCatalog.module(module.getName()).getAsJsonArray("settings")) {
         JsonObject value = row.getAsJsonObject();
         if (value.get("key").getAsString().equals(setting.getKey())) {
            return value;
         }
      }

      throw new IllegalStateException("Missing widget schema");
   }

   private static JsonObject metadata(Module module, Setting<?> setting) {
      return METADATA.getAsJsonObject(module.getName()).getAsJsonObject(setting.getKey());
   }

   private static List<String> readItems(boolean blocks) {
      try (InputStreamReader reader = new InputStreamReader(Platform.resource("/assets/dev1ce/ItemCatalog.json"), StandardCharsets.UTF_8)) {
         List<String> names = new ArrayList<>();

         for (JsonElement element : new JsonParser().parse(reader).getAsJsonArray()) {
            JsonObject item = element.getAsJsonObject();
            if (!blocks || item.get("id").getAsInt() < 256) {
               names.add(item.get("name").getAsString());
            }
         }

         return Collections.unmodifiableList(names);
      } catch (IOException var17) {
         throw new ExceptionInInitializerError(var17);
      }
   }

   private static List<String> suggestions(Module module) {
      return module.getName().equals("Block ESP") ? BLOCKS : ITEMS;
   }

   private Entries list(final Module module, final Setting<?> setting) {
      return new Entries() {
         @Override
         public long size() {
            return setting instanceof NamedColorListSetting
               ? (long)((NamedColorListSetting)setting).get().size()
               : (long)((StringListSetting)setting).get().size();
         }

         @Override
         public String name(long index) {
            return setting instanceof NamedColorListSetting
               ? ((NamedColorListSetting)setting).get().get((int)index).name
               : ((StringListSetting)setting).get().get((int)index);
         }

         @Override
         public float[] color(long index) {
            ColorSetting.Value value = ((NamedColorListSetting)setting).get().get((int)index).color;
            return new float[]{value.red, value.green, value.blue};
         }

         @Override
         public void color(long index, float[] rgb) {
            NamedColorListSetting value = (NamedColorListSetting)setting;
            List<NamedColorListSetting.Entry> rows = new ArrayList<>(value.get());
            rows.set((int)index, new NamedColorListSetting.Entry(rows.get((int)index).name, new ColorSetting.Value(rgb[0], rgb[1], rgb[2])));
            value.set(rows);
            HatModuleSettings.this.changed(module, setting, false);
         }

         @Override
         public void add(String name, float[] rgb) {
            if (setting instanceof NamedColorListSetting) {
               int id = module.getName().equals("Block ESP") ? LoadedChunkAccess.blockIdentifier(name) : ItemPolicyService.identifier(name);
               if (id < 0) {
                  return;
               }

               NamedColorListSetting value = (NamedColorListSetting)setting;
               List<NamedColorListSetting.Entry> rows = new ArrayList<>(value.get());

               for (NamedColorListSetting.Entry row : rows) {
                  if (row.name.equals(name)) {
                     return;
                  }
               }

               rows.add(new NamedColorListSetting.Entry(name, new ColorSetting.Value(rgb[0], rgb[1], rgb[2])));
               rows.sort((a, b) -> Integer.compare(ItemPolicyService.identifier(a.name), ItemPolicyService.identifier(b.name)));
               value.set(rows);
            } else {
               StringListSetting value = (StringListSetting)setting;
               List<String> rows = new ArrayList<>(value.get());
               if (rows.contains(name)) {
                  return;
               }

               rows.add(name);
               value.set(rows);
            }

            HatModuleSettings.this.changed(module, setting, false);
         }

         @Override
         public void remove(long index) {
            if (setting instanceof NamedColorListSetting) {
               NamedColorListSetting value = (NamedColorListSetting)setting;
               List<NamedColorListSetting.Entry> rows = new ArrayList<>(value.get());
               rows.remove((int)index);
               value.set(rows);
            } else {
               StringListSetting value = (StringListSetting)setting;
               List<String> rows = new ArrayList<>(value.get());
               rows.remove((int)index);
               value.set(rows);
            }

            HatModuleSettings.this.changed(module, setting, false);
         }
      };
   }

   private interface Entries {
      long size();
      String name(long index);
      float[] color(long index);
      void color(long index, float[] rgb);
      void add(String name, float[] rgb);
      void remove(long index);
   }
}

