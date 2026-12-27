package dev.dev1ce.module.world;

import dev.dev1ce.client.ClientContext;
import dev.dev1ce.client.action.ActionAccess;
import dev.dev1ce.client.event.SemanticEvent;
import dev.dev1ce.client.input.KeyState;
import dev.dev1ce.client.numeric.NumericMath;
import dev.dev1ce.client.placement.PlacementAssist;
import dev.dev1ce.module.CatalogModule;
import dev.dev1ce.module.ModuleCategory;
import dev.dev1ce.module.catalog.StatusText;
import dev.dev1ce.module.utility.ClickSoundModule;
import net.minecraft.util.MovingObjectPosition;

public final strictfp class FastPlaceModule extends CatalogModule {
   private final FastPlaceModule.State state = new FastPlaceModule.State();
   private final PlacementAssist placementAssist = new PlacementAssist();
   private final ClickSoundModule clickSound;

   public FastPlaceModule() {
      this(null);
   }

   public FastPlaceModule(ClickSoundModule clickSound) {
      super("fastplace", "Right Clicker", ModuleCategory.UTILITY);
      this.clickSound = clickSound;
   }

   @Override
   public strictfp boolean listens(int type) {
      return type == 26 || type == SemanticEvent.INPUT_RESET;
   }

   @Override
   public strictfp void onEvent(final ClientContext c, SemanticEvent e) {
      this.state.clear();
      this.placementAssist.clear();
   }

   @Override
   public void onClientTickStart(ClientContext c) {
      this.state.beginTick();
      if (!this.controlsUse(c)) {
         this.state.clear();
         this.placementAssist.clear();
      }
   }

   private boolean controlsUse(ClientContext c) {
      return c.inputReady() && c.minecraft().currentScreen == null && c.minecraft().playerController != null
         && !c.player().isUsingItem() && KeyState.physical(c.minecraft().gameSettings.keyBindUseItem)
         && ActionAccess.isBlock(c.player().getHeldItem());
   }

   // Called by the vanilla queued-click loop, after the game has polled input.
   public boolean nextUsePress(ClientContext c, boolean queued) {
      if (!this.controlsUse(c)) {
         this.state.clear();
         this.placementAssist.clear();
         return queued;
      }
      this.state.sampleTick(this.number("max_cps"), this.number("activate_delay"));
      if (queued) {
         if (this.state.allowManualPress()) {
            if (this.clickSound != null) this.clickSound.playFastPlace();
            return true;
         }
         return false;
      }
      if (!this.state.hasScheduledPress()) return false;

      MovingObjectPosition hit = c.minecraft().objectMouseOver;
      if (this.flag("placement_assist") && ActionAccess.hitKind(hit) == 0) {
         hit = this.placementAssist.preview(c, hit);
      }
      if (hit == null || hit.typeOfHit != MovingObjectPosition.MovingObjectType.BLOCK || hit.sideHit == null) {
         this.state.discardScheduledPresses();
         return false;
      }
      if (this.state.allowScheduledPress()) {
         if (this.clickSound != null) this.clickSound.playFastPlace();
         return true;
      }
      return false;
   }

   public boolean blocksUse(ClientContext c) {
      return this.state.blocksUse(this.controlsUse(c));
   }

   public MovingObjectPosition beginPlacement(ClientContext c, MovingObjectPosition original) {
      if (this.flag("placement_assist")) return this.placementAssist.begin(c, original);
      this.placementAssist.clear();
      return original;
   }

   public void finishPlacement(ClientContext c) {
      this.placementAssist.finish(c);
   }

   @Override
   protected strictfp void onDisable(ClientContext c) {
      this.state.clear();
      this.placementAssist.clear();
   }

   @Override
   public strictfp void onWorldUnload(ClientContext c) {
      this.state.clear();
      this.placementAssist.clear();
   }

   @Override
   public strictfp String statusText() {
      return !this.findSetting("max_cps").isConfigured() ? null : StatusText.number(this.getName(), (double)this.number("max_cps"));
   }

   public static final class State {
      private double credit;
      private boolean held;
      private boolean sampled;
      private boolean permitted;
      private int activationCountdown;
      private int scheduled;

      public void beginTick() {
         this.sampled = this.permitted = false;
         this.scheduled = 0;
      }

      public void sampleTick(float cps, float activationDelay) {
         if (this.sampled) return;
         if (!Float.isFinite(cps) || cps <= 0) {
            this.clear();
            return;
         }
         this.sampled = true;
         if (!this.held) {
            this.held = true;
            this.activationCountdown = Math.max(0, NumericMath.truncateInt(activationDelay));
            return;
         }
         if (this.activationCountdown > 0) {
            this.activationCountdown--;
            return;
         }
         this.credit += Math.min(50.0, cps) / 20.0;
         this.scheduled = (int)Math.floor(this.credit + 1.0e-9);
         this.credit = Math.max(0.0, this.credit - this.scheduled);
      }

      public boolean hasScheduledPress() {
         return this.scheduled > 0;
      }

      public void discardScheduledPresses() {
         this.scheduled = 0;
      }

      public boolean allowManualPress() {
         this.credit = 0.0;
         this.scheduled = 0;
         this.permitted = true;
         return true;
      }

      public boolean allowScheduledPress() {
         if (!this.hasScheduledPress()) return false;
         this.scheduled--;
         this.permitted = true;
         return true;
      }

      public boolean blocksUse(boolean controlled) {
         boolean allowed = this.permitted;
         this.permitted = false;
         // Without the queued-click hook, leave vanilla use intact.
         return controlled && this.sampled && !allowed;
      }

      public strictfp void clear() {
         this.beginTick();
         this.credit = 0.0;
         this.held = false;
         this.activationCountdown = 0;
      }
   }
}
