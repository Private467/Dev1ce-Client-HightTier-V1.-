package dev.dev1ce.module.render;

import dev.dev1ce.client.ClientContext;
import dev.dev1ce.module.CatalogModule;
import dev.dev1ce.module.ModuleCategory;
import net.minecraft.client.Minecraft;

public final class StreamerModeModule extends CatalogModule {
   private static volatile StreamerModeModule active;

   public StreamerModeModule() {
      super("streamer_mode", "Streamer Mode", ModuleCategory.RENDER);
   }

   @Override
   protected void onEnable(ClientContext context) { active = this; refreshChat(); }

   @Override
   protected void onDisable(ClientContext context) {
      if (active == this) active = null; refreshChat();
   }

   private static void refreshChat() {
      Minecraft mc = Minecraft.getMinecraft();
      if (mc != null && mc.ingameGUI != null) mc.ingameGUI.getChatGUI().refreshChat();
   }

   public static String filterText(String text) {
      StreamerModeModule module = active;
      if (module == null || !module.isEnabled() || text == null || text.isEmpty()) return text;
      Minecraft mc = Minecraft.getMinecraft();
      if (mc == null) return text;
      String account = mc.getSession() == null ? null : mc.getSession().getUsername();
      text = maskName(text, account);
      if (mc.thePlayer != null) {
         String player = mc.thePlayer.getName();
         if (!player.equals(account)) text = maskName(text, player);
      }
      return text;
   }

   // Preserve formatting and string indices used by vanilla chat wrapping.
   public static String maskName(String text, String name) {
      if (text == null || name == null || name.isEmpty() || text.length() < name.length()) return text;
      StringBuilder result = null;
      for (int start = 0; start < text.length(); start++) {
         if (text.charAt(start) == '\u00a7' && start + 1 < text.length()) { start++; continue; }
         int end = start, matched = 0;
         while (end < text.length() && matched < name.length()) {
            char c = text.charAt(end);
            if (c == '\u00a7' && end + 1 < text.length()) { end += 2; continue; }
            if (Character.toLowerCase(c) != Character.toLowerCase(name.charAt(matched))) break;
            end++;
            matched++;
         }
         if (matched != name.length()) continue;
         if (result == null) result = new StringBuilder(text);
         for (int i = start; i < end; i++) {
            if (text.charAt(i) == '\u00a7' && i + 1 < end) i++;
            else result.setCharAt(i, '*');
         }
         start = end - 1;
      }
      return result == null ? text : result.toString();
   }
}