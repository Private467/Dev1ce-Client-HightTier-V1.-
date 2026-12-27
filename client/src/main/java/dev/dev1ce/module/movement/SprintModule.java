package dev.dev1ce.module.movement;

import dev.dev1ce.client.ClientContext;
import dev.dev1ce.client.event.SemanticEvent;
import dev.dev1ce.client.input.KeyState;
import dev.dev1ce.module.CatalogModule;
import dev.dev1ce.module.ModuleCategory;
import dev.dev1ce.setting.BooleanSetting;

public final class SprintModule extends CatalogModule {
   public SprintModule() {
      super("sprint", "Sprint", ModuleCategory.MOVEMENT);
      this.add(new BooleanSetting("vanilla_movement", "Vanilla movement", false)).markUnconfigured();
   }

   @Override
   public boolean listens(int type) {
      return type == 17 || type == 21;
   }

   @Override
   public strictfp void onEvent(ClientContext context, SemanticEvent event) {
      if (event.type == 17) {
         boolean active = context.inputReady() && (context.minecraft().currentScreen == null || this.flag("while_in_gui"));
         if (!active) {
            this.restore(context);
            return;
         }
         KeyState.claim(this, context.minecraft().gameSettings.keyBindSprint, true);
      } else if (!this.flag("vanilla_movement") && context.inputReady()) {
         if (event.forward == 0.0F && event.sideways == 0.0F) {
            return;
         }

         boolean using = context.player().isUsingItem();
         if (using && !this.flag("while_using_item")) {
            return;
         }

         if (event.forward < 0.0F) {
            if (!this.flag("while_backwards")) {
               return;
            }
         } else if (event.forward == 0.0F && event.sideways != 0.0F) {
            if (!this.flag("while_sideways")) {
               return;
            }
         } else if (!using) {
            return;
         }

         event.factor = (float)((double)event.factor * 1.3);
         context.player().setSprinting(true);
      }
   }

   private void restore(ClientContext context) {
      KeyState.release(this);
   }

   @Override
   public boolean settingVisible(String key) {
      return !this.flag("vanilla_movement") || !(key.equals("while_using_item")
         || key.equals("while_backwards") || key.equals("while_sideways"));
   }

   @Override
   protected void onDisable(ClientContext context) {
      this.restore(context);
   }

   @Override
   public void onWorldUnload(ClientContext context) {
      this.restore(context);
   }
}
