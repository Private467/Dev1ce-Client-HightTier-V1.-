package dev.dev1ce.module.render;

import dev.dev1ce.client.ClientContext;
import dev.dev1ce.module.CatalogModule;
import dev.dev1ce.module.ModuleCategory;
import net.minecraft.client.settings.GameSettings;

public final class FullbrightModule extends CatalogModule {
   private GameSettings owner;
   private float previous;

   public FullbrightModule() {
      super("fullbright", "Fullbright", ModuleCategory.RENDER);
   }

   @Override
   public void onRenderTickStart(ClientContext c) {
      restore();
      if (c.ready()) {
         this.owner = c.minecraft().gameSettings;
         this.previous = this.owner.gammaSetting;
         this.owner.gammaSetting = Math.max(this.previous, this.number("brightness"));
      }
   }

   @Override
   public void onRenderTick(ClientContext c) { restore(); }

   private void restore() {
      if (this.owner != null) {
         this.owner.gammaSetting = this.previous;
         this.owner = null;
      }
   }

   @Override
   protected void onDisable(ClientContext c) { restore(); }

   @Override
   public void onWorldUnload(ClientContext c) { restore(); }
}
