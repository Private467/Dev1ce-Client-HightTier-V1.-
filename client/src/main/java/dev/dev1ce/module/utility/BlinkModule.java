package dev.dev1ce.module.utility;

import dev.dev1ce.client.ClientContext;
import dev.dev1ce.client.event.SemanticEvent;
import dev.dev1ce.client.numeric.NumericMath;
import dev.dev1ce.client.packet.PacketKinds;
import dev.dev1ce.module.CatalogModule;
import dev.dev1ce.module.ModuleCategory;
import dev.dev1ce.module.ModuleManager;
import dev.dev1ce.module.catalog.StatusText;
import net.minecraft.util.MovingObjectPosition.MovingObjectType;
import net.minecraft.util.MovingObjectPosition;

public final class BlinkModule extends CatalogModule {
   private final ModuleManager modules;
   private int previous;
   private int remaining;
   private volatile int direction;

   public BlinkModule(ModuleManager modules) {
      super("blink", "Blink", ModuleCategory.UTILITY);
      this.modules = modules;
   }

   public boolean delaysInbound() {
      return this.isEnabled() && this.direction != 1;
   }

   @Override
   public boolean listens(int type) {
      return type == 0 || type == 2 || type == 3 || type == 14;
   }

   @Override
   protected synchronized void onEnable(ClientContext c) {
      this.remaining = (int)NumericMath.truncateLong(this.number("max_duration"));
      this.previous = c.inputReady() ? c.player().getLastAttackerTime() : Integer.MAX_VALUE;
      this.direction = this.choice("direction");
   }

   @Override
   public synchronized void onClientTickStart(ClientContext c) {
      if (c.ready() && this.remaining > 0 && --this.remaining == 0) {
         this.modules.requestEnabled(this, false);
      }
   }

   @Override
   public synchronized void onEvent(ClientContext c, SemanticEvent e) {
      if (e.type == 2 && this.direction != 1) {
         e.dispatchMode = !PacketKinds.realtimeDamage(e.packet) && !PacketKinds.blinkImmediate(e.packet) ? 1 : 3;
      } else if (e.type == 3 && this.direction != 0) {
         e.dispatchMode = 1;
      } else if (e.type == 0 && c.inputReady()) {
         int current = c.player().getLastAttackerTime();
         boolean rising = current > this.previous && this.flag("disable_on_attack");
         this.previous = current;
         if (rising) {
            this.modules.requestEnabled(this, false);
         }
      } else if (e.type == 14 && this.flag(e.active ? "disable_on_block_dig" : "disable_on_block_interact")) {
         MovingObjectPosition hit = c.minecraft().objectMouseOver;
         if (hit != null && hit.typeOfHit == MovingObjectType.BLOCK) {
            this.modules.requestEnabled(this, false);
         }
      }
   }

   @Override
   public synchronized void onWorldUnload(ClientContext c) {
      this.remaining = 0;
      this.previous = Integer.MAX_VALUE;
      this.modules.requestEnabled(this, false);
   }

   @Override
   public String statusText() {
      if (!this.findSetting("direction").isConfigured()) {
         return null;
      } else {
         int index = this.choice("direction");
         return StatusText.label(this.getName(), index);
      }
   }
}
