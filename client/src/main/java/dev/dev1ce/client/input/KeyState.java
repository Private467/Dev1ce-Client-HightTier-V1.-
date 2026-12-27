package dev.dev1ce.client.input;

import com.google.gson.JsonArray;
import com.google.gson.JsonParser;
import dev.dev1ce.inject.Platform;
import dev.dev1ce.inject.ReflectionHelper;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.settings.KeyBinding;
import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;

public final class KeyState {
   private static final Field PRESSED = ReflectionHelper.findField(KeyBinding.class, "pressed", "field_74513_e");
   private static final String[] NAMES = readNames();
   // Accessed only on the game thread. The last module to claim a key wins.
   private static final List<Override> overrides = new ArrayList<>();

   private static final class Override {
      final Object owner;
      final KeyBinding key;
      boolean pressed;

      Override(Object owner, KeyBinding key, boolean pressed) {
         this.owner = owner;
         this.key = key;
         this.pressed = pressed;
      }
   }

   private KeyState() {
   }

   private static String[] readNames() {
      InputStream stream = Platform.resource("/assets/dev1ce/KeyNames.json");
      if (stream == null) {
         throw new IllegalStateException("Missing recovered key labels");
      } else {
         try (Reader reader = new InputStreamReader(stream, "UTF-8")) {
            JsonArray rows = new JsonParser().parse(reader).getAsJsonArray();
            String[] result = new String[rows.size()];

            for (int i = 0; i < result.length; i++) {
               result[i] = rows.get(i).getAsString();
            }

            return result;
         } catch (IOException var17) {
            throw new IllegalStateException(var17);
         }
      }
   }

   public static String displayName(int binding) {
      int index = binding - 1;
      return Integer.compareUnsigned(index, 102) > 0 ? NAMES[0] : NAMES[binding];
   }

   public static boolean physical(KeyBinding key) {
      int code = key.getKeyCode();
      if (code < 0) {
         int button = code + 100;
         return Mouse.isCreated() && button >= 0 && button < Mouse.getButtonCount() && Mouse.isButtonDown(button);
      }
      return code > 0 && code < Keyboard.KEYBOARD_SIZE && Keyboard.isCreated() && Keyboard.isKeyDown(code);
   }

   public static void restore(KeyBinding key) {
      for (int i = overrides.size() - 1; i >= 0; i--) {
         Override entry = overrides.get(i);
         if (entry.key == key) {
            set(key, entry.pressed);
            return;
         }
      }
      set(key, physical(key));
   }

   public static void claim(Object owner, KeyBinding key, boolean pressed) {
      Override entry = null;
      for (int i = overrides.size() - 1; i >= 0; i--) {
         Override candidate = overrides.get(i);
         if (candidate.owner == owner && candidate.key == key) {
            entry = overrides.remove(i);
            break;
         }
      }
      if (entry == null) entry = new Override(owner, key, pressed);
      entry.pressed = pressed;
      overrides.add(entry);
      set(key, pressed);
   }

   public static void release(Object owner) {
      for (int i = overrides.size() - 1; i >= 0; i--) {
         Override entry = overrides.get(i);
         if (entry.owner == owner) {
            overrides.remove(i);
            restore(entry.key);
         }
      }
   }

   public static void clearOverrides() {
      while (!overrides.isEmpty()) {
         Override entry = overrides.remove(overrides.size() - 1);
         restore(entry.key);
      }
   }

   public static void set(KeyBinding key, boolean value) {
      try {
         PRESSED.setBoolean(key, value);
      } catch (IllegalAccessException var3) {
         throw new IllegalStateException("Cannot set key pressed state", var3);
      }
   }
}
