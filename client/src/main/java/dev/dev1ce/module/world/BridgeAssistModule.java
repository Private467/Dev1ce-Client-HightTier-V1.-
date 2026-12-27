package dev.dev1ce.module.world;

import dev.dev1ce.client.ClientContext;
import dev.dev1ce.client.action.ActionAccess;
import dev.dev1ce.client.action.ActionConstants;
import dev.dev1ce.client.event.SemanticEvent;
import dev.dev1ce.client.input.KeyState;
import dev.dev1ce.client.numeric.DoubleNumeric;
import dev.dev1ce.client.placement.PlacementSelection;
import dev.dev1ce.client.rotation.RotationMath;
import dev.dev1ce.client.rotation.RotationRandom;
import dev.dev1ce.module.CatalogModule;
import dev.dev1ce.module.ModuleCategory;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.util.BlockPos;
import net.minecraft.util.MovingObjectPosition;
import net.minecraft.util.Vec3;

public final strictfp class BridgeAssistModule extends CatalogModule {
   private final BridgeAssistModule.State state = new BridgeAssistModule.State();

   public BridgeAssistModule() {
      super("bridgeassist", "Bridge Assist", ModuleCategory.UTILITY);
   }

   private strictfp BridgeAssistModule.Settings settings() {
      BridgeAssistModule.Settings s = new BridgeAssistModule.Settings();
      s.requireSneak = this.flag("require_sneak");
      s.down = this.flag("require_looking_down");
      s.notForward = this.flag("require_not_forward");
      s.holding = this.flag("require_holding_blocks");
      s.jump = this.flag("sneak_on_jump");
      s.randomize = this.flag("randomize");
      s.avoidDouble = this.flag("avoid_double_sneak");
      s.edge = this.number("edge_offset");
      s.unsneak = this.number("unsneak_delay");
      s.select = this.choice("select_blocks");
      return s;
   }

   private strictfp BridgeAssistModule.Input input(final ClientContext c) {
      return new BridgeAssistModule.Input() {
         @Override
         public strictfp boolean ready() {
            return c.inputReady() && c.minecraft().currentScreen == null && c.player().isEntityAlive()
               && !c.player().isRiding() && !c.player().isSpectator() && !c.player().capabilities.isFlying
               && !c.player().isOnLadder() && !c.player().isInWater() && !c.player().isInLava();
         }

         @Override
         public strictfp boolean physicalSneak() {
            return KeyState.physical(c.minecraft().gameSettings.keyBindSneak);
         }

         @Override
         public strictfp boolean sneak() {
            return c.minecraft().gameSettings.keyBindSneak.isKeyDown();
         }

         @Override
         public strictfp boolean ground() {
            return c.player().onGround;
         }

         @Override
         public strictfp boolean block() {
            return ActionAccess.isBlock(c.player().getHeldItem());
         }

         @Override
         public strictfp float pitch() {
            return c.player().rotationPitch;
         }

         @Override
         public strictfp float yaw() {
            return c.player().rotationYaw;
         }

         @Override
         public strictfp float forward() {
            return (forwardKey() ? 1.0F : 0.0F) - (backward() ? 1.0F : 0.0F);
         }

         @Override
         public strictfp double vertical() {
            return c.player().motionY;
         }

         @Override
         public strictfp AxisAlignedBB box() {
            return c.player().getEntityBoundingBox();
         }

         @Override
         public strictfp double[] velocity() {
            return new double[]{c.player().motionX, c.player().motionY, c.player().motionZ};
         }

         @Override
         public strictfp boolean backward() {
            return c.minecraft().gameSettings.keyBindBack.isKeyDown();
         }

         @Override
         public strictfp boolean forwardKey() {
            return c.minecraft().gameSettings.keyBindForward.isKeyDown();
         }

         @Override
         public strictfp boolean left() {
            return c.minecraft().gameSettings.keyBindLeft.isKeyDown();
         }

         @Override
         public strictfp boolean right() {
            return c.minecraft().gameSettings.keyBindRight.isKeyDown();
         }

         @Override
         public strictfp float speed() {
            return c.player().getAIMoveSpeed();
         }

         @Override
         public strictfp boolean unsupported(AxisAlignedBB probe) {
            return c.world().getCollidingBoundingBoxes(c.player(), probe).isEmpty();
         }

         @Override
         public strictfp void sneak(boolean v) {
            KeyState.claim(BridgeAssistModule.this, c.minecraft().gameSettings.keyBindSneak, v);
         }

         @Override
         public strictfp void restore() {
            KeyState.release(BridgeAssistModule.this);
         }

         @Override
         public strictfp MovingObjectPosition hit() {
            return c.minecraft().objectMouseOver;
         }

         @Override
         public strictfp Vec3 position() {
            return new Vec3(c.player().posX, c.player().posY, c.player().posZ);
         }
      };
   }

   @Override
   public strictfp boolean listens(int type) {
      return type == 5 || type == 14 || type == 17 || type == 18 || type == 26 || type == SemanticEvent.INPUT_RESET;
   }

   @Override
   public strictfp void onEvent(ClientContext c, SemanticEvent e) {
      BridgeAssistModule.Input i = this.input(c);
      if (e.type == SemanticEvent.INPUT_RESET) {
         this.state.clear(i);
         PlacementSelection.release(this);
         return;
      }
      if (e.type != 26 && (e.type != 5 || e.module != this || e.enabled)) {
         if (e.type == 17) {
            this.state.update(i, this.settings(), RotationRandom.SHARED, RotationRandom.now());
         } else if (e.type == 14 && !e.active && c.inputReady() && this.state.filter(i)) {
            e.cancelled = true;
         } else if (e.type == 18) {
            int selectMode = this.choice("select_blocks");
            if (selectMode != 0 && this.state.actionGate && c.inputReady()) {
               PlacementSelection.select(c, this, selectMode == 2, false, selectMode == 2);
            } else {
               PlacementSelection.release(this);
            }
         }
      } else {
         this.state.clear(i);
         PlacementSelection.release(this);
      }
   }

   @Override
   protected strictfp void onDisable(ClientContext c) {
      this.state.clear(this.input(c));
      PlacementSelection.release(this);
   }

   @Override
   public strictfp void onWorldUnload(ClientContext c) {
      this.onDisable(c);
   }

   public interface Input {
      boolean ready();

      boolean physicalSneak();

      boolean sneak();

      boolean ground();

      boolean block();

      float pitch();

      float yaw();

      float forward();

      double vertical();

      AxisAlignedBB box();

      double[] velocity();

      boolean backward();

      boolean forwardKey();

      boolean left();

      boolean right();

      float speed();

      boolean unsupported(AxisAlignedBB probe);

      void sneak(boolean var1);

      void restore();

      MovingObjectPosition hit();

      Vec3 position();
   }

   public static final class Settings {
      public boolean requireSneak;
      public boolean down;
      public boolean notForward;
      public boolean holding;
      public boolean jump;
      public boolean randomize;
      public boolean avoidDouble;
      public float edge;
      public float unsneak;
      public int select;
   }

   public static final class State {
      public boolean owned;
      private boolean atEdgeLastTick;
      public boolean inputGate;
      public boolean actionGate;
      public int cooldown;
      public int grace;
      public float countdown;
      private final RotationRandom.Smooth edge = new RotationRandom.Smooth();
      private final RotationRandom.Smooth unsneak = new RotationRandom.Smooth();
      private final RotationRandom.Smooth extra = new RotationRandom.Smooth();

      public strictfp boolean footprintAir(BridgeAssistModule.Input i, BridgeAssistModule.Settings s, RotationRandom r, double now) {
         AxisAlignedBB b = i.box();
         double baseX = (b.minX + b.maxX) * ActionConstants.d(1378288);
         double baseZ = (b.minZ + b.maxZ) * ActionConstants.d(1378288);
         double radius = (double)s.edge;
         if (s.randomize) {
            radius -= (double)this.edge.sample(0.0F, ActionConstants.f(1378304), ActionConstants.d(1378312), now, r);
            if (0.0 > radius) {
               radius = 0.0;
            }
         }

         float sideways = (i.left() ? 1.0F : 0.0F) - (i.right() ? 1.0F : 0.0F);
         double[] generated = RotationMath.movement(i.yaw(), i.forward(), sideways, i.speed());
         double[] velocity = i.velocity();
         double x = baseX + velocity[0] + generated[0];
         double z = baseZ + velocity[2] + generated[1];
         radius = Math.max(0.001, Math.min(radius, (b.maxX - b.minX) * 0.5));
         double minY = i.ground() ? b.minY - 0.08 : b.minY - 1.35;
         return i.unsupported(new AxisAlignedBB(x - radius, minY, z - radius,
               x + radius, b.minY, z + radius));
      }

      public strictfp void update(BridgeAssistModule.Input i, BridgeAssistModule.Settings s, RotationRandom r, double now) {
         this.inputGate = this.actionGate = false;
         if (!i.ready()) {
            this.clear(i);
            return;
         }
         if (this.cooldown > 0) {
            this.cooldown--;
         }
         // With automatic activation, a manually held sneak key always takes priority.
         if (s.requireSneak != i.physicalSneak() || (s.down && i.pitch() < ActionConstants.f(1378240))
               || (s.notForward && i.forward() > 0.0F)) {
            this.release(i);
            this.grace = 0;
            return;
         }
         this.actionGate = s.select != 0;
         if (s.holding) {
            if (i.block()) {
               this.grace = 2;
            } else if (this.grace > 0) {
               this.grace--;
            } else {
               this.release(i);
               return;
            }
         }

         boolean atEdge = (i.ground() || (s.jump && i.vertical() >= 0.0)) && this.footprintAir(i, s, r, now);
         if (atEdge && !this.atEdgeLastTick) {
            this.countdown = s.unsneak;
            if (s.randomize) {
               this.countdown += this.unsneak.sample(ActionConstants.f(1378248), ActionConstants.f(1378252), ActionConstants.d(1378256), now, r);
               if (this.extra.gate(ActionConstants.f(1378264), ActionConstants.f(1378268), ActionConstants.d(1378272), now, r)) {
                  this.countdown += r.interval(0.0F, ActionConstants.f(1378280));
               }
            }
         }
         this.atEdgeLastTick = atEdge;
         boolean manualHold = s.requireSneak && !i.backward() && !i.left() && !i.right();
         boolean hold = atEdge || this.countdown > 0.0F || manualHold;
         if (!atEdge && this.countdown > 0.0F) {
            this.countdown -= 1.0F;
         }
         if (hold || s.requireSneak) {
            this.owned = true;
            i.sneak(hold);
         } else {
            this.release(i);
         }
         this.inputGate = hold && s.avoidDouble;
      }

      public strictfp void release(BridgeAssistModule.Input i) {
         if (this.owned) {
            i.restore();
         }

         this.owned = false;
         this.countdown = 0.0F;
         this.atEdgeLastTick = false;
      }

      private static strictfp double absolute(double v) {
         return Double.longBitsToDouble(Double.doubleToRawLongBits(v) & ActionConstants.longAt(1378192));
      }

      public strictfp boolean filter(BridgeAssistModule.Input i) {
         if (this.cooldown == 20) {
            return false;
         } else {
            MovingObjectPosition hit = i.hit();
            boolean cancel = false;
            if (this.inputGate
               && hit != null
               && ActionAccess.hitKind(hit) == 1
               && hit.sideHit != null && hit.hitVec != null && hit.getBlockPos() != null
               && hit.sideHit.ordinal() >= 2
               && i.ground()
               && i.backward()
               && !i.left()
               && !i.right()) {
               float folded = Float.intBitsToFloat(
                  Float.floatToRawIntBits((float)DoubleNumeric.remainder((double)i.yaw(), ActionConstants.d(1378144))) & ActionConstants.intAt(1378160)
               );
               if (!(ActionConstants.f(1378176) > folded) && !(folded > ActionConstants.f(1378180))) {
                  Vec3 self = i.position();
                  Vec3 point = hit.hitVec;
                  double dy = point.yCoord - self.yCoord;
                  if (!(absolute(point.xCoord - self.xCoord) > ActionConstants.d(1378208))
                     && !(ActionConstants.d(1378216) > dy)
                     && !(dy > 0.0)
                     && !(absolute(point.zCoord - self.zCoord) > ActionConstants.d(1378208))) {
                     BlockPos block = hit.getBlockPos().offset(hit.sideHit);
                     double unit = ActionConstants.d(1378208);
                     boolean inside = (double)block.getX() < self.xCoord
                        && self.xCoord < (double)block.getX() + unit
                        && (double)block.getZ() < self.zCoord
                        && self.zCoord < (double)block.getZ() + unit;
                     double margin = ActionConstants.d(inside ? 1378224 : 1378232);
                     double upper = unit - margin;
                     double rx = absolute(DoubleNumeric.remainder(point.xCoord, unit));
                     double rz = absolute(DoubleNumeric.remainder(point.zCoord, unit));
                     cancel = !(upper < rx) && !(rx < margin) || !(upper < rz) && !(rz < margin);
                  }
               }
            }

            if (!cancel && i.block()) {
               this.cooldown = 20;
            }

            return cancel;
         }
      }

      public strictfp void clear(BridgeAssistModule.Input i) {
         this.release(i);
         this.inputGate = this.actionGate = false;
         this.cooldown = this.grace = 0;
         this.countdown = 0.0F;
      }
   }
}
