package dev.dev1ce.module.catalog;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.dev1ce.inject.Platform;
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
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class ModuleCatalog {
   private static final String[][] MENU_MODULES = {
      {"Hit Select", "Sprint Reset", "Backtrack", "Auto Weapon", "Weapons", "Velocity", "Aim Assist", "Auto Clicker", "Auto Block"},
      {"Right Clicker", "Bridge Assist", "Auto Tool", "Strafe Helper", "Click Sound"},
      {"No Jump Delay", "Sprint", "Anti Bot", "Teams", "No Hit Delay", "Blink", "Instant Stop", "Block Overlay", "Fullbright", "Keystrokes", "FPS Boost"},
      {"Streamer Mode", "Player ESP", "Block ESP", "Hit Particles", "Combo Counter", "Anti Debuff", "Free Look", "GUI", "Indicators", "No Hurt Cam", "Notifications", "Skin Changer"}
   };
   private static final Map<String, JsonObject> MODULES = read();
   private static final Map<String, JsonObject> DESCRIPTORS = readDescriptors();

   private ModuleCatalog() {
   }

   public static List<String> menuModules(int page) {
      return Collections.unmodifiableList(Arrays.asList(MENU_MODULES[page]));
   }

   public static boolean appearsInMenu(String name) {
      for (String[] page : MENU_MODULES) {
         for (String module : page) {
            if (module.equals(name)) return true;
         }
      }
      return false;
   }

   private static Map<String, JsonObject> readDescriptors() {
      InputStream stream = Platform.resource("/assets/dev1ce/ModuleDescriptors.json");
      if (stream == null) {
         throw new IllegalStateException("Missing module role metadata");
      } else {
         try (Reader reader = new InputStreamReader(stream, StandardCharsets.UTF_8)) {
            Map<String, JsonObject> result = new LinkedHashMap<>();

            for (JsonElement element : new JsonParser().parse(reader).getAsJsonArray()) {
               JsonObject row = element.getAsJsonObject();
               result.put(row.get("module").getAsString(), row);
            }

            return Collections.unmodifiableMap(result);
         } catch (IOException var17) {
            throw new IllegalStateException(var17);
         }
      }
   }

   public static int descriptorFlags(String name) {
      JsonArray observations = DESCRIPTORS.get(name).getAsJsonArray("observations");
      return observations.size() == 0 ? 0 : observations.get(0).getAsJsonObject().get("flags").getAsInt();
   }

   public static int descriptorCategory(String name) {
      JsonArray observations = DESCRIPTORS.get(name).getAsJsonArray("observations");
      return observations.size() == 0 ? -1 : observations.get(0).getAsJsonObject().get("category").getAsInt();
   }

   private static Map<String, JsonObject> read() {
      InputStream stream = Platform.resource("/assets/dev1ce/MetadataCatalog.json");
      if (stream == null) {
         throw new IllegalStateException("Missing module catalogue");
      } else {
         try (Reader reader = new InputStreamReader(stream, StandardCharsets.UTF_8)) {
            JsonObject root = new JsonParser().parse(reader).getAsJsonObject();
            Map<String, JsonObject> modules = new LinkedHashMap<>();

            for (JsonElement row : root.getAsJsonArray("modules")) {
               JsonObject m = row.getAsJsonObject();
               if (modules.put(m.get("module").getAsString(), m) != null) {
                  throw new IllegalStateException("Duplicate module descriptor");
               }
            }

            return Collections.unmodifiableMap(modules);
         } catch (IOException var18) {
            throw new IllegalStateException(var18);
         }
      }
   }

   public static JsonObject module(String name) {
      JsonObject record = MODULES.get(name);
      if (record == null) {
         throw new IllegalArgumentException("Unknown module " + name);
      } else {
         return record;
      }
   }

   public static String displayName(String name) {
      return text(module(name), "display_name", name);
   }

   public static String description(String name) {
      JsonArray observations = module(name).getAsJsonArray("descriptor_observations");
      return observations.size() == 0 ? "" : text(observations.get(0).getAsJsonObject(), "description", "");
   }

   public static boolean showHelp(String name) {
      JsonElement value = module(name).get("show_help");
      return value != null && value.getAsBoolean();
   }

   public static String settingHelp(String name, String key) {
      JsonObject help = module(name).getAsJsonObject("setting_help");
      return help == null ? "" : text(help, key, "");
   }

   public static List<String> moduleNames() {
      return Collections.unmodifiableList(new ArrayList<>(MODULES.keySet()));
   }

   public static List<Setting<?>> settings(String name) {
      List<Setting<?>> result = new ArrayList<>();

      for (JsonElement element : module(name).getAsJsonArray("settings")) {
         JsonObject row = element.getAsJsonObject();
         String key = row.get("key").getAsString();
         String label = text(row, "label", text(row, "format", key));
         String type = row.get("type").getAsString();
         double min = observation(row, "minimum_observation", 0.0);
         double max = observation(row, "maximum_observation", 0.0);
         Setting<?> setting;
         if (type.equals("boolean")) {
            setting = new BooleanSetting(key, label, false);
         } else if (type.equals("text")) {
            setting = new TextSetting(key, label);
         } else if (type.equals("number")) {
            double step = row.has("step") ? row.get("step").getAsDouble() : 0.0;
            setting = new NumberSetting(key, label, min, min, max, step);
         } else if (type.equals("range")) {
            setting = new RangeSetting(key, label, min, min, min, max);
         } else if (!type.equals("choice")) {
            if (type.equals("list")) {
               setting = (Setting<?>)(row.get("kind_observation").getAsInt() == 1
                  ? new NamedColorListSetting(key, label)
                  : new StringListSetting(key, label, Collections.emptyList()));
            } else {
               if (!type.equals("color")) {
                  throw new IllegalStateException("Unmodelled setting type " + type);
               }

               setting = new ColorSetting(key, label);
            }
         } else {
            JsonArray choices = row.getAsJsonArray("options");
            String[] options = new String[choices.size()];

            for (int i = 0; i < choices.size(); i++) {
               JsonObject choice = choices.get(i).getAsJsonObject();
               if (choice.get("value").getAsInt() != i) {
                  throw new IllegalStateException("Non-contiguous choice");
               }

               options[i] = choice.get("label").getAsString();
            }

            setting = new ChoiceSetting(key, label, 0, options);
         }

         setting.markUnconfigured();
         result.add(setting);
      }

      return result;
   }

   private static String text(JsonObject object, String key, String fallback) {
      JsonElement value = object.get(key);
      return value != null && !value.isJsonNull() ? value.getAsString() : fallback;
   }

   private static double observation(JsonObject row, String key, double fallback) {
      JsonElement value = row.get(key);
      return value != null && !value.isJsonNull() ? value.getAsJsonObject().get("value").getAsDouble() : fallback;
   }

   public static int priority(String name, int event) {
      for (JsonElement descriptor : module(name).getAsJsonArray("descriptor_observations")) {
         for (JsonElement callback : descriptor.getAsJsonObject().getAsJsonArray("callbacks")) {
            JsonObject c = callback.getAsJsonObject();
            if (c.get("event").getAsInt() == event) {
               return c.get("priority_signed").getAsInt();
            }
         }
      }

      return 0;
   }
}
