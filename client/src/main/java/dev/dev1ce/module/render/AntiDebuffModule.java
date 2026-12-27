package dev.dev1ce.module.render;

import dev.dev1ce.client.ClientContext;
import dev.dev1ce.client.MinecraftFields;
import dev.dev1ce.client.event.SemanticEvent;
import dev.dev1ce.module.CatalogModule;
import dev.dev1ce.module.ModuleCategory;
import net.minecraft.potion.Potion;
import net.minecraft.potion.PotionEffect;

public final class AntiDebuffModule extends CatalogModule {
   public AntiDebuffModule() {
      super("antidebuff", "Anti Debuff", ModuleCategory.RENDER);
   }

   @Override
   public boolean listens(int type) {
      return type == 18;
   }

   @Override
   public void onEvent(ClientContext context, SemanticEvent event) {
      if (context.ready()) {
         if (this.flag("blindness")) {
            PotionEffect effect = context.player().getActivePotionEffect(Potion.blindness);
            if (effect != null) {
               MinecraftFields.setPotionDuration(effect, 0);
            }
         }

         if (this.flag("nausea")) {
            context.player().timeInPortal = 0.0F;
            context.player().prevTimeInPortal = 0.0F;
         }
      }
   }
}
