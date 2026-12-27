package dev.dev1ce.module.combat;

import dev.dev1ce.client.ClientContext;
import dev.dev1ce.client.MinecraftFields;
import dev.dev1ce.client.event.SemanticEvent;
import dev.dev1ce.client.input.InputActivity;
import dev.dev1ce.client.input.KeyState;
import dev.dev1ce.client.target.RelationshipService;
import dev.dev1ce.module.CatalogModule;
import dev.dev1ce.module.ModuleCategory;
import java.util.concurrent.ThreadLocalRandom;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.network.Packet;
import net.minecraft.network.play.server.S12PacketEntityVelocity;
import net.minecraft.util.MovementInput;
import net.minecraft.util.MovingObjectPosition;

public final class VelocityModule extends CatalogModule {
   private final WeaponsModule weapons;
   private final PendingJump jump = new PendingJump();
   private EntityPlayerSP pendingPlayer;

   public VelocityModule(WeaponsModule weapons) {
      super("velocity", "Velocity", ModuleCategory.COMBAT);
      this.weapons = weapons;
   }

   // Called on the game thread after vanilla applies the velocity packet.
   public void afterKnockback(ClientContext c, Packet<?> packet) {
      if (!(packet instanceof S12PacketEntityVelocity) || !c.ready()) return;
      EntityPlayerSP player = c.player();
      S12PacketEntityVelocity velocity = (S12PacketEntityVelocity)packet;
      if (velocity.getEntityID() != player.getEntityId()) return;

      if (!eligible(c, player)) {
         this.cancelPending();
         return;
      }
      long now = System.nanoTime();
      if (!this.jump.canArm(now) || !meetsHorizontalThreshold(velocity.getMotionX(), velocity.getMotionZ(),
            (int)this.number("min_horizontal_kb"))) return;

      float chance = this.number("jump_chance");
      if (chance <= 0.0F || chance < 100.0F && ThreadLocalRandom.current().nextFloat() * 100.0F >= chance) return;

      this.jump.arm(now);
      this.pendingPlayer = player;
   }

   private static boolean eligible(ClientContext c, EntityPlayerSP player) {
      return c.inputReady() && c.minecraft().currentScreen == null && player.onGround && player.isEntityAlive()
         && !player.isInWater() && !player.isInLava() && !player.isRiding() && !player.isOnLadder()
         && !player.capabilities.isFlying && !player.isSpectator();
   }

   public static boolean meetsHorizontalThreshold(int x, int z, int minimum) {
      return minimum <= 0 || (long)x * x + (long)z * z >= (long)minimum * minimum;
   }

   public void applyJump(ClientContext c, MovementInput input) {
      if (this.pendingPlayer == null) return;
      EntityPlayerSP player = c.player();
      if (player != this.pendingPlayer || !eligible(c, player)) {
         this.cancelPending();
         return;
      }
      if (input != player.movementInput) return;
      if (!this.jump.holdForUpdate((int)this.number("jump_tick"))) {
         this.pendingPlayer = null;
         return;
      }

      if (RelationshipService.friendlyCrosshair(c) || input.jump || input.sneak || MinecraftFields.jumpTicks(player) > 1
            || this.flag("require_sprinting_jump") && !willSprint(c, player, input)
            || this.flag("require_forward") && input.moveForward <= 0.0F
            || this.flag("require_mouse") && !KeyState.physical(c.minecraft().gameSettings.keyBindAttack)
            || this.flag("require_weapon") && !this.weapons.isWeapon(player)
            || this.flag("require_target") && !hasTarget(c)) {
         this.cancelPending();
         return;
      }

      input.jump = true;
      InputActivity.jumpReset();
   }

   public boolean hasPendingJump() {
      return this.pendingPlayer != null && this.jump.isPending();
   }

   private static boolean willSprint(ClientContext c, EntityPlayerSP player, MovementInput input) {
      return player.isSprinting() || canSprintJump(
         false,
         player.isUsingItem(),
         input.sneak,
         input.moveForward,
         player.isCollidedHorizontally,
         player.isPotionActive(net.minecraft.potion.Potion.blindness),
         player.getFoodStats().getFoodLevel(),
         player.capabilities.allowFlying,
         c.minecraft().gameSettings.keyBindSprint.isKeyDown()
      );
   }

   public static boolean canSprintJump(boolean alreadySprinting, boolean usingItem, boolean sneak,
         float moveForward, boolean collidedHorizontally, boolean blindness, int foodLevel,
         boolean allowFlying, boolean sprintKeyDown) {
      if (alreadySprinting) return true;
      return !usingItem && !sneak && moveForward >= 0.8F && !collidedHorizontally && !blindness
         && (foodLevel > 6 || allowFlying) && sprintKeyDown;
   }

   private static boolean hasTarget(ClientContext c) {
      MovingObjectPosition hit = c.minecraft().objectMouseOver;
      return hit != null && hit.typeOfHit == MovingObjectPosition.MovingObjectType.ENTITY
         && hit.entityHit instanceof EntityPlayer && hit.entityHit != c.player() && hit.entityHit.isEntityAlive()
         && RelationshipService.hostile(hit.entityHit);
   }

   private void cancelPending() {
      this.pendingPlayer = null;
      this.jump.cancel();
   }

   private void clear() {
      this.pendingPlayer = null;
      this.jump.reset();
   }

   @Override
   public boolean listens(int type) {
      return type == SemanticEvent.INPUT_RESET;
   }

   @Override
   public void onEvent(ClientContext c, SemanticEvent event) {
      if (event.type == SemanticEvent.INPUT_RESET) this.clear();
   }

   @Override
   protected void onDisable(ClientContext c) {
      this.clear();
   }

   @Override
   public void onWorldUnload(ClientContext c) {
      this.clear();
   }

   @Override
   public String statusText() {
      return "Jump Reset";
   }

   public static final class PendingJump {
      private static final long EVENT_INTERVAL_NANOS = 50_000_000L;
      private boolean pending;
      private boolean hasAcceptedEvent;
      private int callbacks;
      private long lastEvent;

      public boolean isPending() {
         return this.pending;
      }

      public boolean canArm(long now) {
         return !this.hasAcceptedEvent || now - this.lastEvent >= EVENT_INTERVAL_NANOS;
      }

      public void arm(long now) {
         this.pending = true;
         this.callbacks = 0;
         this.hasAcceptedEvent = true;
         this.lastEvent = now;
      }

      public boolean holdForUpdate(int tick) {
         if (!this.pending) return false;
         // As in the native timer, the comparison uses the pre-increment counter.
         if (this.callbacks++ >= tick) this.pending = false;
         return this.pending;
      }

      private void cancel() {
         this.pending = false;
      }

      private void reset() {
         this.cancel();
         this.hasAcceptedEvent = false;
      }
   }
}
