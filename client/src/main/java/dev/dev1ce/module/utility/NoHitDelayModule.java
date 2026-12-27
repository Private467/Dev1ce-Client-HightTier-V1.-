package dev.dev1ce.module.utility;

import dev.dev1ce.client.ClientContext;
import dev.dev1ce.client.MinecraftFields;
import dev.dev1ce.client.event.SemanticEvent;
import dev.dev1ce.client.hook.GameHooks;
import dev.dev1ce.module.CatalogModule;
import dev.dev1ce.module.ModuleCategory;
import dev.dev1ce.module.catalog.StatusText;
import net.minecraft.util.MovingObjectPosition;

public final class NoHitDelayModule extends CatalogModule {
   public NoHitDelayModule() {
      super("nohitdelay", "No Hit Delay", ModuleCategory.UTILITY);
   }

   @Override
   public boolean listens(int type) {
      return type == 14;
   }

   @Override
   public void onEvent(ClientContext context, SemanticEvent event) {
      if (event.active) {
         MovingObjectPosition hit = context.minecraft().objectMouseOver;
         int kind = hit == null ? -1 : hit.typeOfHit.ordinal();
         int action = decide(
            this.choice("mode"), true, MinecraftFields.leftClickCounter(context.minecraft()), kind,
            context.player() != null && context.player().isUsingItem() && !GameHooks.autoBlockOwnsUse()
         );
         if (action == 1) {
            MinecraftFields.setLeftClickCounter(context.minecraft(), 0);
         } else if (action == 2 && context.player() != null) {
            GameHooks.baseSwing(context.player());
         }
      }
   }

   public static int decide(int mode, boolean attack, int delay, int hitKind, boolean using) {
      if (attack && delay > 0) {
         if (mode == 1 && (hitKind == -1 || hitKind == 0)) {
            return using ? 0 : 2;
         } else {
            return 1;
         }
      } else {
         return 0;
      }
   }

   @Override
   public String statusText() {
      if (!this.findSetting("mode").isConfigured()) {
         return null;
      } else {
         int index = this.choice("mode");
         return StatusText.label(this.getName(), index);
      }
   }
}
