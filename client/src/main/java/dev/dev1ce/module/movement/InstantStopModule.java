package dev.dev1ce.module.movement;

import dev.dev1ce.client.ClientContext;
import dev.dev1ce.client.event.SemanticEvent;
import dev.dev1ce.client.input.KeyState;
import dev.dev1ce.client.rotation.RotationMath;
import dev.dev1ce.module.CatalogModule;
import dev.dev1ce.module.ModuleCategory;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.client.settings.GameSettings;

public final strictfp class InstantStopModule extends CatalogModule {
   private boolean wasMoving;

   public InstantStopModule() {
      super("instantstop", "Instant Stop", ModuleCategory.MOVEMENT);
   }

   @Override
   public strictfp boolean listens(int type) {
      return type == 16 || type == SemanticEvent.INPUT_RESET;
   }

   public static strictfp int choose(double origin, double right, double straight, double left) {
      double minimum = RotationMath.min(right, origin);
      int index = origin > right ? -1 : 999;
      double previousMinimum = minimum;
      minimum = RotationMath.min(straight, previousMinimum);
      if (previousMinimum > straight) {
         index = 0;
      }

      if (minimum > left) {
         index = 1;
      }

      return index;
   }

   public static strictfp int stoppingDirection(double x, double z, float yaw, float speed) {
      double[] scores = new double[3];

      for (int i = 0; i < 3; i++) {
         double[] movement = RotationMath.movement(yaw, -1.0F, (float)(i - 1), speed);
         double sumX = x + movement[0];
         double sumZ = movement[1] + z;
         scores[i] = sumX * sumX + sumZ * sumZ;
      }

      return choose(x * x + z * z, scores[0], scores[1], scores[2]);
   }

   @Override
   public strictfp void onEvent(ClientContext context, SemanticEvent event) {
      if (event.type == SemanticEvent.INPUT_RESET) {
         this.restore(context);
         return;
      }
      if (event.type != 16) return;
      release(context);
      if (!context.inputReady() || context.minecraft().currentScreen != null) {
         this.wasMoving = false;
         return;
      }
      GameSettings keys = context.minecraft().gameSettings;
      boolean moving = KeyState.physical(keys.keyBindForward) || KeyState.physical(keys.keyBindBack)
         || KeyState.physical(keys.keyBindLeft) || KeyState.physical(keys.keyBindRight);
      boolean released = this.wasMoving && !moving;
      this.wasMoving = moving;
      EntityPlayerSP player = context.player();
      if (!released || !player.isEntityAlive() || !player.onGround || player.hurtTime > 0 || keys.keyBindJump.isKeyDown()
            || player.isInWater() || player.isInLava() || player.isRiding() || player.isOnLadder()
            || player.capabilities.isFlying || player.isSpectator()) return;
      // Do not overwrite movement still owned by another input module.
      if (keys.keyBindForward.isKeyDown() || keys.keyBindBack.isKeyDown()
            || keys.keyBindLeft.isKeyDown() || keys.keyBindRight.isKeyDown()) return;
      float speed = player.getAIMoveSpeed();
      if (player.isSprinting()) speed /= 1.3F;
      if (player.isSneaking()) speed *= 0.3F;
      double x = player.motionX, z = player.motionZ;
      double best = x*x + z*z;
      int forward = 0, side = 0;
      for (int f=-1; f<=1; f++) {
         for (int l=-1; l<=1; l++) {
            if (f == 0 && l == 0) continue;
            double[] step = RotationMath.movement(player.rotationYaw, f, l, speed);
            double score = (x+step[0])*(x+step[0]) + (z+step[1])*(z+step[1]);
            if (score + 0.000001 < best) { best=score; forward=f; side=l; }
         }
      }
      if (forward>0) KeyState.claim(this,keys.keyBindForward,true);
      if (forward<0) KeyState.claim(this,keys.keyBindBack,true);
      if (side>0) KeyState.claim(this,keys.keyBindLeft,true);
      if (side<0) KeyState.claim(this,keys.keyBindRight,true);
   }

   private strictfp void release(ClientContext context) {
      KeyState.release(this);
   }

   private strictfp void restore(ClientContext context) {
      release(context);
      this.wasMoving = false;
   }

   @Override
   protected strictfp void onDisable(ClientContext context) {
      this.restore(context);
   }

   @Override
   public strictfp void onWorldUnload(ClientContext context) {
      this.restore(context);
   }
}
