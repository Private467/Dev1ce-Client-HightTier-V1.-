package dev.dev1ce.module.combat;

import dev.dev1ce.client.ClientContext;
import dev.dev1ce.client.action.ActionAccess;
import dev.dev1ce.client.event.SemanticEvent;
import dev.dev1ce.client.input.InputActivity;
import dev.dev1ce.client.input.KeyState;
import dev.dev1ce.client.target.RelationshipService;
import dev.dev1ce.module.CatalogModule;
import dev.dev1ce.module.ModuleCategory;
import dev.dev1ce.setting.NumberSetting;
import java.util.concurrent.ThreadLocalRandom;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.client.settings.GameSettings;
import net.minecraft.client.settings.KeyBinding;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.item.ItemSword;
import net.minecraft.util.MovingObjectPosition;

/**
 * Raid0 BlockHit port: triggers short distance-scaled sword blocks aligned to movement ticks
 * when hitting or trading while attacking, yields before Jump Reset / knockback ticks, and
 * releases precisely after expiry or before the next vanilla attack input.
 */
public final class AutoBlockModule extends CatalogModule {
   private static final int MODE_PASSIVE = 0;
   private static final int MODE_ACTIVE = 1;
   private static final long NANOS_PER_MS = 1_000_000L;
   private static final long RECENT_CLICK_NS = 250_000_000L;
   private static final long RECENT_ARM_NS = 100_000_000L;
   private static final long TICK_RELEASE_GRACE_NS = 4_000_000L;
   private static final int UNBLOCK_COOLDOWN_TICKS = 2;

   private EntityPlayerSP owner;
   private ItemStack sword;
   private long blockUntil;
   private long blockDurationMs;
   private int blockStartTick;
   private int lastUnblockTick = Integer.MIN_VALUE;
   private EntityPlayer attackTarget;
   private long lastAttackNs;
   private boolean armed;
   private boolean armedSelfDamaged;
   private EntityPlayer armedTarget;
   private long armedNs;

   public AutoBlockModule() {
      super("autoblock", "Auto Block", ModuleCategory.COMBAT);
   }

   private static boolean ready(ClientContext c) {
      return c.inputReady() && c.minecraft().currentScreen == null && c.minecraft().playerController != null
         && c.player().isEntityAlive() && !c.player().isSpectator();
   }

   private static boolean holdingSword(ClientContext c) {
      ItemStack held = c.player().getHeldItem();
      return held != null && held.getItem() instanceof ItemSword;
   }

   private static boolean validTarget(ClientContext c, Entity target) {
      return target instanceof EntityPlayer && target != c.player() && target.worldObj == c.world()
         && target.isEntityAlive() && !((EntityPlayer)target).isSpectator() && RelationshipService.hostile(target);
   }

   private boolean attackInputActive(ClientContext c) {
      GameSettings keys = c.minecraft().gameSettings;
      return KeyState.physical(keys.keyBindAttack)
         || this.lastAttackTargetAlive(c) && System.nanoTime() - this.lastAttackNs <= RECENT_CLICK_NS;
   }

   private boolean lastAttackTargetAlive(ClientContext c) {
      return this.attackTarget != null && validTarget(c, this.attackTarget);
   }

   @Override
   public boolean afterSettingControl(String key, ClientContext context) {
      if ("block_min".equals(key) && this.number("block_min") > this.number("block_max")) {
         ((NumberSetting)this.findSetting("block_max")).loadNumber(this.number("block_min"));
      } else if ("block_max".equals(key) && this.number("block_max") < this.number("block_min")) {
         ((NumberSetting)this.findSetting("block_min")).loadNumber(this.number("block_max"));
      } else if ("require_right_click".equals(key) && context.ready()) {
         this.syncUseKey(context);
      }
      return super.afterSettingControl(key, context);
   }

   public void onAttack(ClientContext c, Entity target) {
      if (!ready(c) || !holdingSword(c) || !validTarget(c, target)) {
         this.attackTarget = null;
         this.lastAttackNs = 0L;
         return;
      }
      this.attackTarget = (EntityPlayer)target;
      this.lastAttackNs = System.nanoTime();
   }

   public void onDamage(ClientContext c, Entity entity) {
      if (!ready(c) || !holdingSword(c)) return;
      MovingObjectPosition crosshair = c.minecraft().objectMouseOver;
      if (crosshair == null || crosshair.typeOfHit != MovingObjectPosition.MovingObjectType.ENTITY
            || !validTarget(c, crosshair.entityHit)) {
         return;
      }

      EntityPlayer focused = (EntityPlayer)crosshair.entityHit;
      int mode = this.choice("mode");
      boolean selfDamaged = entity == c.player();
      GameSettings keys = c.minecraft().gameSettings;
      if (dev.dev1ce.client.hook.GameHooks.velocityPending()
            || !useInputReady(this.requireRightClick(), KeyState.physical(keys.keyBindUseItem))) {
         return;
      }
      if (selfDamaged) {
         if (!shouldBlockOnSelfDamage(mode, KeyState.physical(keys.keyBindAttack), keys.keyBindJump.isKeyDown(), false)) {
            return;
         }
      } else if (entity != focused || !this.attackInputActive(c)) {
         return;
      }

      double chance = this.number("chance");
      if (chance <= 0.0D || chance < 100.0D && ThreadLocalRandom.current().nextDouble(100.0D) >= chance) return;

      this.armedTarget = focused;
      this.armedSelfDamaged = selfDamaged;
      this.armedNs = System.nanoTime();
      this.armed = true;
   }

   public static boolean shouldBlockOnSelfDamage(int mode, boolean attackDown, boolean jumpDown, boolean velocityPending) {
      return mode == MODE_ACTIVE && !velocityPending && attackDown && !jumpDown;
   }

   public static boolean shouldRelease(long now, long blockUntil, long durationMs, int currentTick, int startTick, boolean tickBoundary) {
      if (currentTick == startTick) return false;
      if (now - blockUntil >= 0L) return true;
      return tickBoundary && durationMs <= 50L && blockUntil - now <= TICK_RELEASE_GRACE_NS;
   }

   public static boolean canStartBlock(int currentTick, int lastUnblockTick) {
      return lastUnblockTick == Integer.MIN_VALUE || currentTick - lastUnblockTick >= UNBLOCK_COOLDOWN_TICKS;
   }

   public static boolean canAttackThisTick(boolean ownsBlock, int currentTick, int lastUnblockTick) {
      return !ownsBlock && currentTick != lastUnblockTick;
   }

   public static boolean useInputReady(boolean requireRightClick, boolean rightPhysical) {
      return !requireRightClick || rightPhysical;
   }

   private boolean requireRightClick() {
      return this.flag("require_right_click");
   }

   public boolean blocksUse(ClientContext c) {
      return this.requireRightClick() && ready(c) && holdingSword(c) && !this.ownsBlock(c);
   }

   public boolean suppressUsePress(ClientContext c, KeyBinding key) {
      if (!this.blocksUse(c)) return false;
      while (key.isPressed()) {}
      KeyState.claim(this, key, false);
      return true;
   }

   private void syncUseKey(ClientContext c) {
      if (this.ownsBlock(c)) return;
      KeyBinding use = c.minecraft() != null && c.minecraft().gameSettings != null
         ? c.minecraft().gameSettings.keyBindUseItem : null;
      if (use != null && this.blocksUse(c) && KeyState.physical(use)) {
         KeyState.claim(this, use, false);
      } else {
         KeyState.release(this);
      }
   }

   public void yieldToVelocity(ClientContext c) {
      this.armed = false;
      this.armedSelfDamaged = false;
      this.armedTarget = null;
      this.armedNs = 0L;
      if (this.owner != null && c.ready() && this.owner == c.player() && c.player().ticksExisted != this.blockStartTick) {
         this.release(c, true);
      }
   }

   public boolean blocksAutoClicker(ClientContext c) {
      return this.ownsBlock(c) || c.ready() && c.player().ticksExisted == this.lastUnblockTick;
   }

   public boolean requestReleaseForAttack(ClientContext c) {
      if (!c.ready()) return false;
      if (this.ownsBlock(c)) {
         if (c.player().ticksExisted != this.blockStartTick) {
            this.release(c, false);
         }
         return true;
      }
      return c.player().ticksExisted == this.lastUnblockTick;
   }

   @Override
   public void onClientTickStart(ClientContext c) {
      this.expireIfDone(c, true);
      this.syncUseKey(c);
   }

   @Override
   public void onClientTick(ClientContext c) {
      if (!ready(c) || !holdingSword(c)) {
         this.reset(c);
      } else {
         this.syncUseKey(c);
      }
   }

   private void expireIfDone(ClientContext c, boolean tickBoundary) {
      if (!ready(c) || !holdingSword(c)) {
         this.reset(c);
         return;
      }
      if (this.owner == null) return;
      EntityPlayerSP player = c.player();
      boolean releasedRight = this.requireRightClick() && !KeyState.physical(c.minecraft().gameSettings.keyBindUseItem);
      if (!this.ownsBlock(c) || player.getHeldItem() != this.sword
            || player.ticksExisted != this.blockStartTick && (releasedRight
               || dev.dev1ce.client.hook.GameHooks.velocityPending()
               || shouldRelease(System.nanoTime(), this.blockUntil, this.blockDurationMs, player.ticksExisted, this.blockStartTick, tickBoundary))) {
         this.release(c, true);
      }
   }

   private void onMovementTick(ClientContext c) {
      if (!ready(c) || !holdingSword(c)) {
         this.reset(c);
         return;
      }

      this.expireIfDone(c, true);
      this.syncUseKey(c);
      if (!this.armed) return;
      EntityPlayer target = this.armedTarget;
      boolean selfDamaged = this.armedSelfDamaged;
      long armedAt = this.armedNs;
      this.armed = false;
      this.armedTarget = null;
      this.armedSelfDamaged = false;

      long now = System.nanoTime();
      EntityPlayerSP player = c.player();
      if (this.owner != null || player.isUsingItem() || now - armedAt > RECENT_ARM_NS) return;
      if (!canStartBlock(player.ticksExisted, this.lastUnblockTick)) return;
      if (dev.dev1ce.client.hook.GameHooks.velocityPending() || c.minecraft().playerController.getIsHittingBlock()) return;
      if (!validTarget(c, target) || player.getDistanceToEntity(target) > 4.0F) return;

      GameSettings keys = c.minecraft().gameSettings;
      if (!useInputReady(this.requireRightClick(), KeyState.physical(keys.keyBindUseItem))) return;
      if (selfDamaged) {
         if (!shouldBlockOnSelfDamage(this.choice("mode"), KeyState.physical(keys.keyBindAttack), keys.keyBindJump.isKeyDown(), false)) {
            return;
         }
      } else {
         if (!this.attackInputActive(c)) return;
         if (!KeyState.physical(keys.keyBindAttack)) {
            this.attackTarget = null;
            this.lastAttackNs = 0L;
         }
      }

      KeyBinding use = keys.keyBindUseItem;
      if (this.requireRightClick()) {
         while (use.isPressed()) {}
      } else if (ActionAccess.presses(use) > 0) {
         return;
      }
      MovingObjectPosition crosshair = c.minecraft().objectMouseOver;
      if (crosshair != null && crosshair.typeOfHit == MovingObjectPosition.MovingObjectType.BLOCK) return;

      long durationMs = computeDurationMs(
         player.getDistanceToEntity(target),
         false,
         Math.round(this.number("block_min")),
         Math.round(this.number("block_max"))
      );
      if (durationMs <= 0L) return;

      ItemStack held = player.getHeldItem();
      if (crosshair != null && crosshair.typeOfHit == MovingObjectPosition.MovingObjectType.ENTITY && crosshair.entityHit != null) {
         c.minecraft().playerController.interactWithEntitySendPacket(player, crosshair.entityHit);
      }
      c.minecraft().playerController.sendUseItem(player, c.world(), held);
      if (player.getItemInUse() != held) return;

      long started = System.nanoTime();
      this.owner = player;
      this.sword = held;
      this.blockStartTick = player.ticksExisted;
      this.blockDurationMs = durationMs;
      this.blockUntil = started + durationMs * NANOS_PER_MS;
      KeyState.claim(this, use, true);
      InputActivity.click(true);
   }

   public static long computeDurationMs(double distance, boolean fullHold, int minMs, int maxMs) {
      int lo = Math.max(0, minMs);
      int hi = Math.max(lo, maxMs);
      if (fullHold) return hi;
      double d = Double.isFinite(distance) && distance >= 0.0D ? distance : 0.0D;
      double t = Math.max(0.0D, Math.min(1.0D, d / 3.0D));
      return Math.round(lo + (hi - lo) * t);
   }

   // Called after vanilla reads mouse/keyboard events and before it drains attack presses during item use.
   // Never allow an attack (C02) on the same tick that C07 (RELEASE_USE_ITEM) was sent.
   public boolean blocksAttackThisTick(ClientContext c) {
      if (!c.ready()) return false;
      EntityPlayerSP player = c.player();
      if (this.ownsBlock(c)) {
         if (player.ticksExisted != this.blockStartTick
               && ActionAccess.presses(c.minecraft().gameSettings.keyBindAttack) > 0) {
            this.release(c, false);
         }
         return true;
      }
      return player.ticksExisted == this.lastUnblockTick;
   }

   public boolean ownsBlock(ClientContext c) {
      return this.owner != null && c.ready() && this.owner == c.player()
         && this.sword == this.owner.getItemInUse();
   }

   private void release(ClientContext c, boolean allowManualUse) {
      EntityPlayerSP player = this.owner;
      if (player == null) return;
      ItemStack held = this.sword;
      this.owner = null;
      this.sword = null;
      KeyState.release(this);
      if (player.getItemInUse() != held) {
         this.lastUnblockTick = player.ticksExisted;
         this.syncUseKey(c);
         return;
      }
      boolean allowManual = allowManualUse && (!this.isEnabled() || !this.requireRightClick());
      if (c.ready() && player == c.player() && player.worldObj == c.world()
            && c.minecraft().playerController != null) {
         if (allowManual && ready(c) && player.getHeldItem() == held
               && KeyState.physical(c.minecraft().gameSettings.keyBindUseItem)) return;
         this.lastUnblockTick = player.ticksExisted;
         c.minecraft().playerController.onStoppedUsingItem(player);
         this.syncUseKey(c);
      } else {
         player.stopUsingItem();
      }
   }

   @Override
   public String statusText() {
      return this.findSetting("mode").format();
   }

   @Override
   public boolean listens(int type) {
      return type == 16 || type == SemanticEvent.INPUT_RESET;
   }

   @Override
   public void onEvent(ClientContext c, SemanticEvent event) {
      if (event.type == 16) {
         this.onMovementTick(c);
      } else {
         this.reset(c);
         this.lastUnblockTick = Integer.MIN_VALUE;
      }
   }

   @Override
   protected void onEnable(ClientContext c) {
      this.lastUnblockTick = Integer.MIN_VALUE;
   }

   @Override
   protected void onDisable(ClientContext c) {
      this.reset(c);
      this.lastUnblockTick = Integer.MIN_VALUE;
   }

   @Override
   public void onWorldUnload(ClientContext c) {
      this.reset(c);
      this.lastUnblockTick = Integer.MIN_VALUE;
   }

   private void reset(ClientContext c) {
      this.release(c, true);
      this.armed = false;
      this.armedSelfDamaged = false;
      this.armedTarget = null;
      this.armedNs = 0L;
      this.attackTarget = null;
      this.lastAttackNs = 0L;
      this.blockDurationMs = 0L;
      this.blockStartTick = 0;
   }
}
