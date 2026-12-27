package dev.dev1ce.module.render;

import dev.dev1ce.client.ClientContext;
import dev.dev1ce.client.gui.ClickGuiScreen;
import dev.dev1ce.client.render.RenderConstants;
import dev.dev1ce.module.CatalogModule;
import dev.dev1ce.module.ModuleCategory;
import dev.dev1ce.module.ModuleManager;
import dev.dev1ce.setting.BooleanSetting;
import dev.dev1ce.setting.ColorSetting;
import dev.dev1ce.setting.Setting;
import net.minecraft.client.Minecraft;

public final class GuiModule extends CatalogModule {
   private static final ColorSetting.Value DEFAULT_ACCENT = new ColorSetting.Value(1.0F, 0.5058824F, 0.8470588F);
   private final ModuleManager manager;

   public GuiModule(ModuleManager manager) {
      super("gui", "GUI", ModuleCategory.RENDER);
      this.manager = manager;
   }

   public float scale() {
      return RenderConstants.f(1381616 + this.choice("scale") * 4);
   }

   public ColorSetting.Value accent() {
      Setting<?> setting = this.findSetting("accent_color");
      return setting instanceof ColorSetting ? ((ColorSetting)setting).get() : DEFAULT_ACCENT;
   }

   public boolean wide() {
      Setting<?> setting = this.findSetting("wide");
      return setting instanceof BooleanSetting && ((BooleanSetting)setting).isEnabled();
   }

   @Override
   protected void onEnable(ClientContext context) {
      if (context == null || this.manager == null) {
         return;
      }
      Minecraft mc = context.minecraft();
      if (mc != null && !(mc.currentScreen instanceof ClickGuiScreen)) {
         mc.displayGuiScreen(new ClickGuiScreen(this.manager, this));
      }
   }

   @Override
   protected void onDisable(ClientContext context) {
      if (context == null) {
         return;
      }
      Minecraft mc = context.minecraft();
      if (mc != null && mc.currentScreen instanceof ClickGuiScreen) {
         mc.displayGuiScreen(null);
      }
   }
}
