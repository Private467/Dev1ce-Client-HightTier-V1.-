package dev.dev1ce.module.movement;

import dev.dev1ce.client.ClientContext;
import dev.dev1ce.client.MinecraftFields;
import dev.dev1ce.client.event.SemanticEvent;
import dev.dev1ce.module.CatalogModule;
import dev.dev1ce.module.ModuleCategory;

public final class NoJumpDelayModule extends CatalogModule {
   public NoJumpDelayModule() {
      super("nojumpdelay", "No Jump Delay", ModuleCategory.MOVEMENT);
   }

   @Override
   public boolean listens(int type) {
      return type == 17;
   }

   @Override
   public void onEvent(ClientContext context, SemanticEvent event) {
      if (context.inputReady()) {
         MinecraftFields.setJumpTicks(context.player(), 0);
      }
   }
}
