package dev.dev1ce.module.combat;

import dev.dev1ce.client.ClientContext;
import dev.dev1ce.client.event.SemanticEvent;
import dev.dev1ce.client.input.InputActivity;
import dev.dev1ce.client.input.KeyState;
import dev.dev1ce.client.rotation.RotationMath;
import dev.dev1ce.client.rotation.RotationRandom;
import dev.dev1ce.client.target.RelationshipService;
import dev.dev1ce.module.CatalogModule;
import dev.dev1ce.module.ModuleCategory;
import dev.dev1ce.module.catalog.StatusText;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.client.entity.EntityOtherPlayerMP;
import net.minecraft.client.settings.GameSettings;
import net.minecraft.client.settings.KeyBinding;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.util.MathHelper;
import net.minecraft.util.MovementInput;
import net.minecraft.util.Vec3;

public final strictfp class SprintResetModule extends CatalogModule {
   private final SprintResetModule.State state = new SprintResetModule.State();
   private final AdaptiveSpacing spacing = new AdaptiveSpacing();
   private final WeaponsModule weapons;
   private final BacktrackModule backtrack;
   private KeyBinding heldKey;
   private final Object forwardOwner = new Object();
   private final Object backOwner = new Object();
   private final Object chordOwner = new Object();
   private Entity pendingTarget, comboTarget, spacingTarget, backPending;
   private Entity adaptiveTarget;
   private Vec3 lastServerPosition;
   private int lastPositionTick;
   private double targetSpeedX, targetSpeedZ;
   private boolean adaptiveFollowup, adaptiveArmed;
   private boolean pendingSprint;
   private double pendingAt, comboAt;
   private double wTapAttackAt = Double.NEGATIVE_INFINITY;
   private int lastMode = -1, lastConfiguration = -1;
   private int manualBackSamples;
   private final TraditionalSTap traditional = new TraditionalSTap();
   private Entity traditionalTarget;
   private boolean switchHeld;
   private int manualOverride = -1, previousStyle = -1;
   private String manualTechnique = "WTap";

   public SprintResetModule(WeaponsModule weapons) {
      this(weapons, null);
   }

   public SprintResetModule(WeaponsModule weapons, BacktrackModule backtrack) {
      super("sprintreset", "Sprint Reset", ModuleCategory.COMBAT);
      this.weapons = weapons;
      this.backtrack = backtrack;
   }

   @Override
   public strictfp boolean listens(int type) {
      return type == 17 || type == SemanticEvent.INPUT_RESET;
   }

   private static boolean supportsSpacing(int mode) {
      return mode == 0 || mode == 2;
   }

   private static boolean usingManualItem(EntityPlayerSP player) {
      return player.isUsingItem() && !dev.dev1ce.client.hook.GameHooks.autoBlockOwnsUse();
   }

   private boolean automaticSpacingEnabled() {
      return this.flag("adaptive_spacing") || this.flag("s_tap_followup");
   }

   public strictfp void onPlayerAttack(ClientContext context, Entity target) {
      int mode = this.choice("mode");
      if (mode != 0 && !(mode == 2 && this.automaticSpacingEnabled())) return;
      this.syncMode(context, mode);
      if (this.adaptiveTarget != null && this.adaptiveTarget != target) this.cancelAdaptive(context);
      if (this.pendingTarget != target) this.pendingTarget = null;
      if (target instanceof EntityPlayer && target.isEntityAlive()
            && RelationshipService.hostile(target)
            && this.wTapReady(context) && context.player().isEntityAlive()
            && (context.player().isSprinting() || this.adaptiveTarget == target
               || mode == 2 && this.state.phase == 2 && this.comboTarget == target)) {
         this.pendingTarget = target;
         this.pendingSprint = context.player().isSprinting()
            || mode == 2 && this.state.phase == 2 && this.comboTarget == target;
         this.pendingAt = RotationRandom.now();
      }
   }

   public void onDamage(ClientContext context, Entity target) {
      this.syncConfiguration(context);
      if (target == context.player()) {
         this.traditional.reset();
         this.traditionalTarget = null;
         this.comboTarget = this.spacingTarget = this.backPending = null;
         this.manualBackSamples = 0;
         if (this.adaptiveTarget != null && (this.spacing.started() || !this.flag("wait_for_damage"))) {
            this.cancelAdaptive(context);
         }
         // A previous hit must not keep W released through a new incoming hit.
         if (this.lastMode == 0 && (this.state.phase == 2 || !this.flag("wait_for_damage"))) {
            this.state.reset(this.action(context));
            this.wTapAttackAt = Double.NEGATIVE_INFINITY;
            if (!this.flag("wait_for_damage")) this.pendingTarget = null;
         }
         return;
      }
      if (target != this.pendingTarget) return;
      this.pendingTarget = null;
      if (!RelationshipService.hostile(target)) return;
      double now = RotationRandom.now();
      int mode = this.choice("mode");
      boolean spacingMode = mode == 0 || mode == 2 && this.automaticSpacingEnabled();
      if (now - this.pendingAt > 0.2 || !spacingMode || !this.wTapReady(context)) return;
      if (mode == 0 && this.choice("configuration") == 1) {
         if (this.traditionalTarget != target) this.traditional.reset();
         this.traditionalTarget = target;
         this.traditional.confirm(context.player().ticksExisted);
      }
      boolean canArm = mode == 0 ? this.state.phase == 0 && !this.state.haveState : this.backPending == null;
      if (this.pendingSprint && canArm) {
         this.spacingTarget = this.comboTarget == target && now - this.comboAt <= 0.9 ? target : null;
         if (this.flag("adaptive_spacing") && this.adaptiveTarget != target) {
            this.adaptiveTarget = target;
            this.adaptiveFollowup = this.spacingTarget != null;
            this.adaptiveArmed = true;
            this.lastServerPosition = serverPosition(target);
            this.lastPositionTick = context.player().ticksExisted;
            this.targetSpeedX = this.targetSpeedZ = 0.0;
            this.spacing.reset();
         }
         if (mode == 0) {
            this.wTapAttackAt = now;
         } else if (this.spacingTarget != null && this.flag("s_tap_followup") && !this.flag("adaptive_spacing")
               && (this.state.phase == 2 || this.state.phase == 0 && !this.state.haveState)) {
            this.backPending = this.spacingTarget;
            this.spacingTarget = null;
            this.manualBackSamples = 0;
         }
      }
      if (this.adaptiveTarget == target && this.comboTarget == target) this.adaptiveFollowup = true;
      this.comboTarget = target;
      this.comboAt = now;
   }

   private boolean wTapReady(ClientContext context) {
      if (!context.inputReady() || context.minecraft().currentScreen != null) return false;
      if (RelationshipService.friendlyCrosshair(context)
            || this.comboTarget != null && !RelationshipService.hostile(this.comboTarget)) return false;
      EntityPlayerSP player = context.player();
      GameSettings keys = context.minecraft().gameSettings;
      return KeyState.physical(keys.keyBindForward) && (!KeyState.physical(keys.keyBindBack)
         || this.requiresBackChord() && keys.keyBindBack.getKeyCode() != 0
            && keys.keyBindBack.getKeyCode() != keys.keyBindForward.getKeyCode())
         && !keys.keyBindJump.isKeyDown() && !player.isSneaking() && !player.isRiding()
         && !player.isInWater() && !player.isInLava() && !player.isOnLadder()
         && !player.isSpectator() && !player.capabilities.isFlying;
   }

   private strictfp SprintResetModule.Action action(final ClientContext context) {
      return new SprintResetModule.Action() {
         @Override
         public strictfp void apply(boolean active) {
            if (!active) {
               SprintResetModule.this.releaseKey();
               return;
            }
            int mode = SprintResetModule.this.choice("mode");
            if (supportsSpacing(mode) && SprintResetModule.this.state.phase != 2
                  && (mode == 0 || SprintResetModule.this.flag("s_tap_followup")
                     && !SprintResetModule.this.flag("adaptive_spacing") && SprintResetModule.this.spacingTarget != null)) {
               SprintResetModule.this.backPending = SprintResetModule.this.spacingTarget;
               SprintResetModule.this.spacingTarget = null;
               SprintResetModule.this.manualBackSamples = 0;
            }
            if (mode == 0) {
               return;
            }
            GameSettings keys = context.minecraft().gameSettings;
            KeyBinding key = mode == 2 ? keys.keyBindSprint : keys.keyBindSneak;
            if (SprintResetModule.this.heldKey != null && SprintResetModule.this.heldKey != key) {
               SprintResetModule.this.releaseKey();
            }

            if (mode == 2 && context.player() != null) {
               context.player().setSprinting(false);
            }

            KeyState.claim(SprintResetModule.this, key, mode == 1);
            if (SprintResetModule.this.heldKey != key) {
               InputActivity.sprintReset(mode);
            }
            SprintResetModule.this.heldKey = key;
         }
      };
   }

   /** Release W only while vanilla reads local movement. */
   private boolean requiresBackChord() {
      return this.choice("mode") == 0 && this.choice("configuration") == 1
         && this.effectiveStyle() == 0 && this.flag("s_tap_followup") && this.flag("s_tap_require_ws");
   }

   private boolean backInputAllowed(GameSettings keys) {
      if (this.choice("mode") == 0 && this.choice("configuration") == 1 && this.effectiveStyle() != 0) return false;
      return !this.requiresBackChord()
         || KeyState.physical(keys.keyBindForward) && KeyState.physical(keys.keyBindBack);
   }

   public boolean updateWTapInput(ClientContext context, MovementInput input) {
      this.syncConfiguration(context);
      if (this.choice("configuration") == 0) return this.updateLegacyWTapInput(context, input);
      if (this.requiresBackChord() && this.wTapReady(context)
            && input == context.player().movementInput && context.player().isEntityAlive()
            && this.weaponAllowed(context)) {
         GameSettings keys = context.minecraft().gameSettings;
         if (KeyState.physical(keys.keyBindBack)) {
            sampleChord(this.chordOwner, keys.keyBindBack, input,
               () -> this.updateWTapInputCore(context, input));
            return true;
         }
      }
      return this.updateWTapInputCore(context, input);
   }

   /** While the chord is held, only the chosen BACK phase may sample S. */
   public static void sampleChord(Object owner, KeyBinding back, MovementInput input,
         java.util.function.BooleanSupplier movement) {
      try {
         KeyState.claim(owner, back, false);
         if (!movement.getAsBoolean()) input.updatePlayerMoveState();
      } finally {
         KeyState.release(owner);
      }
   }

   private int effectiveStyle() {
      return this.manualOverride >= 0 ? this.manualOverride : this.choice("manual_style");
   }

   private void pollTechnique(ClientContext c) {
      int style = this.choice("manual_style");
      if (style != this.previousStyle) {
         this.manualOverride = -1;
         this.previousStyle = style;
         this.manualTechnique = style == 1 ? "STap" : "WTap";
         this.traditional.cancelPulse();
      }
      int code = dev.dev1ce.client.input.NativeKeyMap.gameCode(this.choice("technique_key"));
      boolean down = code > 0 && org.lwjgl.input.Keyboard.isCreated()
         && org.lwjgl.input.Keyboard.isKeyDown(code);
      if (code < 0 && org.lwjgl.input.Mouse.isCreated()) {
         int button = code + 100;
         down = button >= 0 && button < org.lwjgl.input.Mouse.getButtonCount() && org.lwjgl.input.Mouse.isButtonDown(button);
      }
      boolean ready = this.choice("configuration") == 1 && this.choice("mode") == 0
         && c.inputReady() && c.minecraft().currentScreen == null;
      if (ready && down && !this.switchHeld) {
         int current = this.effectiveStyle();
         this.manualOverride = current == 1 || current == 2 && "STap".equals(this.manualTechnique) ? 0 : 1;
         this.manualTechnique = this.manualOverride == 1 ? "STap" : "WTap";
         this.state.reset(this.action(c));
         this.clearAdaptive();
         this.traditional.cancelPulse();
      }
      this.switchHeld = down;
      if (!ready) {
         this.manualOverride = -1;
         this.traditional.reset();
         this.traditionalTarget = null;
      }

   }

   public static boolean selectTraditional(int style, boolean facing, boolean safe, boolean close, boolean active) {
      return style == 1 || style == 2 && facing && safe && (close || active);
   }

   private boolean traditionalInput(ClientContext c, MovementInput input) {
      EntityPlayerSP player = c.player();
      GameSettings keys = c.minecraft().gameSettings;
      Entity target = this.traditionalTarget;
      int style = this.effectiveStyle();
      boolean valid = target != null && target.isEntityAlive() && target.worldObj == c.world()
         && c.world().getEntityByID(target.getEntityId()) == target && RelationshipService.hostile(target)
         && this.traditional.combo(player.ticksExisted);
      boolean facing = valid;
      double dx = valid ? target.posX - player.posX : 0, dz = valid ? target.posZ - player.posZ : 0;
      double distance = Math.hypot(dx, dz);
      if (distance < .001) facing = false;
      double yaw = player.rotationYaw * Math.PI / 180;
      double fx = -Math.sin(yaw), fz = Math.cos(yaw);
      double outward = distance > .001 ? ((target.posX - target.prevPosX) * dx + (target.posZ - target.prevPosZ) * dz) / distance : 0;
      if (valid && fx * dx + fz * dz < distance * .85) facing = false;
      double gap = valid ? Math.hypot(distanceToAxis(player.posX, target.getEntityBoundingBox().minX, target.getEntityBoundingBox().maxX),
         distanceToAxis(player.posZ, target.getEntityBoundingBox().minZ, target.getEntityBoundingBox().maxZ)) : 10;
      double approach = distance > .001 ? (player.motionX * dx + player.motionZ * dz) / distance : 0;
      boolean close = gap < 3 && gap - (approach - outward) * 1.5 < this.number("spacing_distance") - .15;
      boolean safe = facing && player.onGround && player.hurtTime == 0 && !usingManualItem(player)
         && gap < (this.traditional.active ? 4.5 : 2.95) && outward < .12
         && (this.traditional.active || gap + Math.max(0, -approach) * 2 < 3.1)
         && !(target.posY - target.prevPosY > .08 && outward < .04)
         && hasLineOfSight(c, player, target, serverPosition(target));
      boolean useS = selectTraditional(style, facing, safe, close, this.traditional.active);
      this.manualTechnique = useS ? "STap" : "WTap";
      if (!useS) {
         this.traditional.cancelPulse();
         return this.updateLegacyWTapInput(c, input);
      }
      boolean retreating = this.traditional.active;
      if (this.traditional.back(player.ticksExisted, safe && safeRetreat(c, player, keys, fx, fz), close,
            Math.round(this.number("delay")), Math.round(this.number("traditional_ticks")))) {
         return sampleBackTap(this.backOwner, keys.keyBindForward, keys.keyBindBack, input);
      }
      if (retreating && safe) {
         input.updatePlayerMoveState();
         resumeManualSprint(player, input);
         return true;
      }
      return false;
   }

   private int manualRetreatUntil;
   private Entity manualRetreatTarget;

   private static void resumeManualSprint(EntityPlayerSP player, MovementInput input) {
      if (input.moveForward > 0.8F && player.onGround && !input.sneak && !usingManualItem(player)
            && !player.isCollidedHorizontally && !player.isPotionActive(net.minecraft.potion.Potion.blindness)
            && (player.getFoodStats().getFoodLevel() > 6 || player.capabilities.allowFlying)) {
         player.setSprinting(true);
      }
   }

   private boolean updateWTapInputCore(ClientContext context, MovementInput input) {
      int mode = this.choice("mode");
      boolean manual = this.choice("configuration") == 1
         && (mode == 0 && this.effectiveStyle() == 0 || mode == 2 && this.automaticSpacingEnabled());
      if (this.manualRetreatTarget != null) {
         EntityPlayerSP player = context.player();
         Entity target = this.manualRetreatTarget;
         GameSettings keys = context.minecraft().gameSettings;
         double yaw = player.rotationYaw * Math.PI / 180;
         boolean safe = manual && input == player.movementInput && this.wTapReady(context)
            && this.weaponAllowed(context) && this.backInputAllowed(keys) && this.flag("s_tap_followup")
            && player.hurtTime == 0 && player.onGround && !usingManualItem(player)
            && target.isEntityAlive() && target.worldObj == context.world()
            && context.world().getEntityByID(target.getEntityId()) == target && RelationshipService.hostile(target)
            && horizontalGap(player.getEntityBoundingBox(), target.getEntityBoundingBox()) < 4.5
            && hasLineOfSight(context, player, target, serverPosition(target))
            && safeRetreat(context, player, keys, -Math.sin(yaw), Math.cos(yaw));
         if (safe && player.ticksExisted < this.manualRetreatUntil) {
            return sampleBackTap(this.backOwner, keys.keyBindForward, keys.keyBindBack, input);
         }
         this.manualRetreatTarget = null;
         if (safe) {
            input.updatePlayerMoveState();
            resumeManualSprint(player, input);
            return true;
         }
      }
      boolean handled = this.updateWTapInputSelected(context, input);
      if (manual && handled && input.moveForward < 0) {
         int duration = Math.round(this.number(this.flag("adaptive_spacing") ? "s_tap_ticks" : "direct_s_tap_ticks"));
         // Extended manual holds outlive the W release timer; existing short holds stay unchanged.
         if (duration > 6) {
            this.manualRetreatTarget = this.comboTarget;
            this.manualRetreatUntil = context.player().ticksExisted + Math.min(20, duration);
         }
      }
      return handled;
   }

   private boolean updateWTapInputSelected(ClientContext context, MovementInput input) {
      if (this.choice("configuration") == 1 && this.choice("mode") == 0 && this.effectiveStyle() != 0) {
         if (!this.wTapReady(context) || input != context.player().movementInput || !this.weaponAllowed(context)) {
            this.traditional.cancelPulse();
            return false;
         }
         return this.traditionalInput(context, input);
      }
      this.manualTechnique = "WTap";
      return this.updateLegacyWTapInput(context, input);
   }

   private boolean updateLegacyWTapInput(ClientContext context, MovementInput input) {
      int mode = this.choice("mode");
      if (mode != 0 && !(mode == 2 && this.automaticSpacingEnabled())) {
         if (this.adaptiveTarget != null && this.spacing.started()) this.cancelAdaptive(context);
         if (mode != 0) {
            this.backPending = null;
            this.manualBackSamples = 0;
         }
         return false;
      }
      boolean tapping = this.state.phase == 2;
      boolean adaptive = this.adaptiveTarget != null && this.flag("adaptive_spacing");
      if (adaptive) {
         this.backPending = null;
         this.manualBackSamples = 0;
      } else if (!this.flag("s_tap_followup") && mode == 2) {
         this.backPending = null;
         this.manualBackSamples = 0;
      }
      boolean startAdaptive = adaptive && (tapping || mode == 2 && this.adaptiveArmed && this.state.phase == 0 && !this.state.haveState);
      boolean activeBack = this.backPending != null && (tapping || mode == 2);
      if ((!tapping && !startAdaptive && (!adaptive || !this.spacing.started()) && !activeBack) || !this.wTapReady(context)) {
         if (adaptive && this.spacing.started()) this.cancelAdaptive(context);
         if (mode == 2) {
            this.backPending = null;
            this.manualBackSamples = 0;
         }
         return false;
      }
      EntityPlayerSP player = context.player();
      if (input != player.movementInput) return false;
      if (adaptive) return this.updateAdaptiveInput(context, player, input, mode == 0 && tapping);
      GameSettings keys = context.minecraft().gameSettings;
      if (this.backPending != null && this.canBackTap(context, player, keys, this.backPending)) {
         if (sampleBackTap(this.backOwner, keys.keyBindForward, keys.keyBindBack, input)) {
            int limit = this.choice("configuration") == 0 ? 1 : Math.round(this.number("direct_s_tap_ticks"));
            if (++this.manualBackSamples >= limit) {
               this.backPending = null;
               this.manualBackSamples = 0;
            }
         }
         return true;
      }
      if (mode == 2) {
         this.backPending = null;
         this.manualBackSamples = 0;
         return false;
      }
      sampleWTap(this.forwardOwner, keys.keyBindForward, input);
      return true;
   }

   private boolean updateAdaptiveInput(ClientContext context, EntityPlayerSP player, MovementInput input, boolean tapping) {
      this.adaptiveArmed = false;
      Entity target = this.adaptiveTarget;
      if (!player.isEntityAlive() || !target.isEntityAlive() || target.worldObj != context.world()
            || context.world().getEntityByID(target.getEntityId()) != target || !RelationshipService.hostile(target)
            || RotationRandom.now() - this.comboAt > 0.9 || !this.weaponAllowed(context)) {
         this.cancelAdaptive(context);
         return false;
      }

      Vec3 position = serverPosition(target);
      if (usingManualItem(player)) {
         this.lastServerPosition = position;
         this.lastPositionTick = player.ticksExisted;
         this.targetSpeedX = this.targetSpeedZ = 0.0;
         this.spacing.pause();
         return false;
      }
      double dx = position.xCoord - player.posX;
      double dz = position.zCoord - player.posZ;
      double distance = Math.hypot(dx, dz);
      double yaw = player.rotationYaw * (Math.PI / 180.0);
      double forwardX = -MathHelper.sin((float)yaw);
      double forwardZ = MathHelper.cos((float)yaw);
      Vec3 previous = this.lastServerPosition;
      double deltaX = position.xCoord - previous.xCoord;
      double deltaZ = position.zCoord - previous.zCoord;
      if (distance < 0.001 || forwardX * dx + forwardZ * dz < distance * 0.5
            || deltaX * deltaX + deltaZ * deltaZ > 1.44 || !hasLineOfSight(context, player, target, position)) {
         this.cancelAdaptive(context);
         return false;
      }

      AxisAlignedBB box = target.getEntityBoundingBox();
      double eyeX = player.posX - (position.xCoord - target.posX);
      double eyeY = player.posY + player.getEyeHeight() - (position.yCoord - target.posY);
      double eyeZ = player.posZ - (position.zCoord - target.posZ);
      double gapX = distanceToAxis(eyeX, box.minX, box.maxX);
      double gapY = distanceToAxis(eyeY, box.minY, box.maxY);
      double gapZ = distanceToAxis(eyeZ, box.minZ, box.maxZ);
      double gap = Math.sqrt(gapX * gapX + gapY * gapY + gapZ * gapZ);
      AxisAlignedBB ownBox = player.getEntityBoundingBox();
      double enemyX = distanceToAxis(position.xCoord, ownBox.minX, ownBox.maxX);
      double enemyY = distanceToAxis(position.yCoord + target.getEyeHeight(), ownBox.minY, ownBox.maxY);
      double enemyZ = distanceToAxis(position.zCoord, ownBox.minZ, ownBox.maxZ);
      double enemyGap = Math.sqrt(enemyX * enemyX + enemyY * enemyY + enemyZ * enemyZ);
      int elapsed = Math.max(1, player.ticksExisted - this.lastPositionTick);
      if (deltaX != 0.0 || deltaZ != 0.0) {
         this.targetSpeedX = deltaX / elapsed;
         this.targetSpeedZ = deltaZ / elapsed;
         this.lastServerPosition = position;
         this.lastPositionTick = player.ticksExisted;
      } else if (elapsed > 2) {
         this.targetSpeedX *= 0.5;
         this.targetSpeedZ *= 0.5;
      }
      double outward = (this.targetSpeedX * dx + this.targetSpeedZ * dz) / distance;
      double approach = (player.motionX * dx + player.motionZ * dz) / distance;

      GameSettings keys = context.minecraft().gameSettings;
      boolean allowBack = this.adaptiveFollowup && this.flag("s_tap_followup") && this.backInputAllowed(keys) && player.onGround
         && !keys.keyBindSneak.isKeyDown() && keys.keyBindBack.getKeyCode() != 0
         && keys.keyBindForward.getKeyCode() != keys.keyBindBack.getKeyCode();
      AdaptiveSpacing.Step step = this.spacing.update(gap, enemyGap, outward, approach,
         this.number("spacing_distance"), tapping, allowBack,
         this.choice("configuration") == 0 ? 3 : Math.round(this.number("s_tap_ticks")));
      if (step == AdaptiveSpacing.Step.FORWARD) {
         // Keep observing this confirmed target if it stops retreating between hits.
         if (tapping) this.state.reset(this.action(context));
         return false;
      }
      if (step == AdaptiveSpacing.Step.BACK && safeRetreat(context, player, keys, forwardX, forwardZ)) {
         if (sampleBackTap(this.backOwner, keys.keyBindForward, keys.keyBindBack, input)) this.spacing.recordBackTap();
      } else {
         sampleWTap(this.forwardOwner, keys.keyBindForward, input);
      }
      return true;
   }

   public boolean isSpacingBraking(ClientContext context) {
      if (!this.isEnabled() || !context.ready()) return false;
      int mode = this.choice("mode");
      return mode == 0 && this.state.phase == 2
         || supportsSpacing(mode) && this.adaptiveTarget != null && this.spacing.braking();
   }

   private static double distanceToAxis(double point, double min, double max) {
      return Math.max(0.0, Math.max(min - point, point - max));
   }

   private static boolean hasLineOfSight(ClientContext context, EntityPlayerSP player, Entity target, Vec3 position) {
      Vec3 eye = new Vec3(player.posX, player.posY + player.getEyeHeight(), player.posZ);
      Vec3 targetEye = position.addVector(0.0, target.getEyeHeight(), 0.0);
      return context.world().rayTraceBlocks(eye, targetEye) == null;
   }

   private static boolean safeRetreat(ClientContext context, EntityPlayerSP player, GameSettings keys, double forwardX, double forwardZ) {
      int strafe = (keys.keyBindLeft.isKeyDown() ? 1 : 0) - (keys.keyBindRight.isKeyDown() ? 1 : 0);
      double step = strafe == 0 ? 0.32 : 0.32 / Math.sqrt(2.0);
      AxisAlignedBB body = player.getEntityBoundingBox().offset(
         (-forwardX + strafe * forwardZ) * step, 0.0, (-forwardZ - strafe * forwardX) * step);
      double x = (body.minX + body.maxX) * 0.5;
      double z = (body.minZ + body.maxZ) * 0.5;
      AxisAlignedBB support = new AxisAlignedBB(x - 0.13, body.minY - 0.15, z - 0.13, x + 0.13, body.minY, z + 0.13);
      return context.world().getCollisionBoxes(body).isEmpty() && !context.world().getCollisionBoxes(support).isEmpty();
   }

   public static void sampleWTap(Object owner, KeyBinding forward, MovementInput input) {
      try {
         KeyState.claim(owner, forward, false);
         input.updatePlayerMoveState();
         if (input.moveForward <= 0.0F) InputActivity.sprintReset(0);
      } finally {
         KeyState.release(owner);
      }
   }

   private boolean canBackTap(ClientContext context, EntityPlayerSP player, GameSettings keys, Entity target) {
      if (!this.flag("s_tap_followup") || !this.backInputAllowed(keys) || usingManualItem(player) || !player.onGround
            || !RelationshipService.hostile(target)
            || !target.isEntityAlive() || target.worldObj != context.world() || keys.keyBindSneak.isKeyDown()
            || keys.keyBindBack.getKeyCode() == 0 || keys.keyBindForward.getKeyCode() == keys.keyBindBack.getKeyCode()) return false;
      AxisAlignedBB playerBox = player.getEntityBoundingBox();
      AxisAlignedBB targetBox = target.getEntityBoundingBox();
      if (!backTapRange(playerBox, targetBox, true)) return false;
      double relativeX = target.posX - target.prevPosX - player.motionX;
      double relativeZ = target.posZ - target.prevPosZ - player.motionZ;
      if (!shouldBackTap(playerBox, targetBox, relativeX, relativeZ, blockedBehind(context, player, target))) return false;
      double dx = target.posX - player.posX, dz = target.posZ - player.posZ;
      double length = Math.hypot(dx, dz);
      net.minecraft.util.Vec3 look = player.getLookVec();
      if (length < 0.001 || (look.xCoord * dx + look.zCoord * dz) / length < 0.5) return false;
      // Do not turn a spacing correction into a step off a bridge or platform.
      AxisAlignedBB support = new AxisAlignedBB(playerBox.minX, playerBox.minY - 0.1, playerBox.minZ,
         playerBox.maxX, playerBox.minY, playerBox.maxZ).offset(-dx / length * 0.3, 0.0, -dz / length * 0.3);
      return !context.world().getCollisionBoxes(support).isEmpty();
   }

   public static boolean sampleBackTap(Object owner, KeyBinding forward, KeyBinding back, MovementInput input) {
      try {
         KeyState.claim(owner, forward, false);
         KeyState.claim(owner, back, true);
         input.updatePlayerMoveState();
         boolean consumed = input.moveForward < 0.0F;
         if (consumed) {
            InputActivity.sprintReset(0);
            InputActivity.backTap();
         }
         return consumed;
      } finally {
         KeyState.release(owner);
      }
   }

   public static boolean backTapRange(AxisAlignedBB player, AxisAlignedBB target, boolean blocked) {
      // Measure the empty space between hitboxes, not feet/centres displaced by knockback.
      double dx = Math.max(0.0, Math.max(target.minX - player.maxX, player.minX - target.maxX));
      double dz = Math.max(0.0, Math.max(target.minZ - player.maxZ, player.minZ - target.maxZ));
      double dy = Math.max(0.0, Math.max(target.minY - player.maxY, player.minY - target.maxY));
      double range = blocked ? 3.0 : 2.5;
      return dy <= 0.5 && dx * dx + dz * dz <= range * range;
   }

   public static boolean shouldBackTap(AxisAlignedBB player, AxisAlignedBB target,
         double relativeX, double relativeZ, boolean blocked) {
      if (!Double.isFinite(relativeX) || !Double.isFinite(relativeZ) || !backTapRange(player, target, blocked)) return false;
      double gap = horizontalGap(player, target);
      double predicted = horizontalGap(player, target.offset(relativeX * 2.0, 0.0, relativeZ * 2.0));
      // Brake only while closing in; a fleeing target needs forward movement, not another retreat.
      boolean closing = predicted + 0.05 < gap;
      return blocked ? gap < 2.1 && (closing || gap < 1.2 && predicted <= gap + 0.05)
         : gap < 1.8 && closing;
   }

   private static double horizontalGap(AxisAlignedBB a, AxisAlignedBB b) {
      double dx = Math.max(0.0, Math.max(b.minX - a.maxX, a.minX - b.maxX));
      double dz = Math.max(0.0, Math.max(b.minZ - a.maxZ, a.minZ - b.maxZ));
      return Math.hypot(dx, dz);
   }

   private static boolean blockedBehind(ClientContext context, EntityPlayerSP player, Entity target) {
      double dx = target.posX - player.posX;
      double dz = target.posZ - player.posZ;
      double length = Math.hypot(dx, dz);
      if (length < 0.001) return false;
      AxisAlignedBB box = target.getEntityBoundingBox();
      // Check solid block shapes in the knockback direction, above the floor and independent of other entities.
      AxisAlignedBB probe = new AxisAlignedBB(box.minX, box.minY + 0.08, box.minZ, box.maxX, box.maxY, box.maxZ)
         .offset(dx / length * 0.32, 0.0, dz / length * 0.32);
      return !context.world().getCollisionBoxes(probe).isEmpty();
   }

   @Override
   public strictfp void onEvent(ClientContext context, SemanticEvent event) {
      if (event.type == SemanticEvent.INPUT_RESET) {
         this.reset(context);
         return;
      }
      if (event.type == 17) {
         int mode = this.choice("mode");
         this.syncMode(context, mode);
         this.pollTechnique(context);
         boolean ready = context.inputReady() && context.minecraft().currentScreen == null;
         boolean weaponAllowed = !this.flag("require_weapon") || ready && this.weaponAllowed(context);
         double now = RotationRandom.now();
         ready = ready && weaponAllowed && context.player().isEntityAlive() && !RelationshipService.friendlyCrosshair(context);
         boolean wTap = mode == 0;
         if (this.pendingTarget != null && now - this.pendingAt > 0.2) this.pendingTarget = null;
         if (this.comboTarget != null && now - this.comboAt > 0.9) {
            this.comboTarget = this.spacingTarget = this.backPending = null;
            this.manualBackSamples = 0;
            if (this.adaptiveTarget != null) this.cancelAdaptive(context);
         }
         boolean attack = now - this.wTapAttackAt <= 0.1;
         this.wTapAttackAt = Double.NEGATIVE_INFINITY;
         if (wTap) ready = ready && this.wTapReady(context);
         if (!ready) {
            this.pendingTarget = this.comboTarget = this.spacingTarget = this.backPending = null;
            this.manualBackSamples = 0;
            this.clearAdaptive();
         } else {
            if (!this.flag("adaptive_spacing")) this.clearAdaptive();
            if (!this.flag("s_tap_followup")) {
               this.backPending = null;
               this.manualBackSamples = 0;
            }
         }
         this.state
            .update(
               ready,
               now,
               wTap ? attack : ready && context.player().ticksExisted == context.player().getLastAttackerTime(),
               ready ? context.player().hurtTime : 0,
               this.number("delay"),
               this.number("duration"),
               this.flag("randomize"),
               this.flag("wait_for_damage"),
               weaponAllowed,
               wTap,
               RotationRandom.SHARED,
               this.action(context)
            );
      }
   }

   private boolean weaponAllowed(ClientContext context) {
      EntityPlayerSP player = context.player();
      return !this.flag("require_weapon") || this.weapons.isAllowed(player.getHeldItem(), player.inventory.currentItem);
   }

   private void cancelAdaptive(ClientContext context) {
      this.clearAdaptive();
      this.spacingTarget = null;
      this.wTapAttackAt = Double.NEGATIVE_INFINITY;
      this.state.reset(this.action(context));
   }

   private void clearAdaptive() {
      this.adaptiveTarget = null;
      this.adaptiveArmed = false;
      this.lastServerPosition = null;
      this.targetSpeedX = this.targetSpeedZ = 0.0;
      this.spacing.reset();
   }

   private void syncConfiguration(ClientContext context) {
      if (this.lastConfiguration != -1 && this.choice("configuration") != this.lastConfiguration) {
         this.syncMode(context, this.choice("mode"));
      }
   }

   private void syncMode(ClientContext context, int mode) {
      int configuration = this.choice("configuration");
      if (mode != this.lastMode || configuration != this.lastConfiguration) {
         this.reset(context);
         this.lastMode = mode;
         this.lastConfiguration = configuration;
      }
   }

   private strictfp void reset(ClientContext context) {
      this.state.reset(this.action(context));
      this.wTapAttackAt = Double.NEGATIVE_INFINITY;
      this.pendingTarget = this.comboTarget = this.spacingTarget = this.backPending = null;
      this.manualBackSamples = 0;
      this.clearAdaptive();
      this.releaseKey();
      this.lastMode = this.lastConfiguration = -1;
      this.manualRetreatTarget = null;
      this.traditional.reset();
      this.traditionalTarget = null;
      this.manualOverride = this.previousStyle = -1;
   }

   private void releaseKey() {
      if (this.choice("mode") == 0) {
         this.backPending = null;
         this.manualBackSamples = 0;
      }
      KeyState.release(this.forwardOwner);
      KeyState.release(this.backOwner);
      if (this.heldKey != null) {
         KeyState.release(this);
         this.heldKey = null;
      }
   }

   @Override
   protected strictfp void onDisable(ClientContext context) {
      this.reset(context);
   }

   @Override
   public strictfp void onWorldUnload(ClientContext context) {
      this.reset(context);
   }

   @Override
   public strictfp String statusText() {
      if (this.choice("configuration") == 1 && this.choice("mode") == 0 && this.effectiveStyle() != 0) return this.manualTechnique;
      if (!this.findSetting("mode").isConfigured()) {
         return null;
      } else {
         int index = this.choice("mode");
         return StatusText.label(this.getName(), index);
      }
   }

   @Override
   public boolean settingVisible(String key) {
      int mode = this.choice("mode");
      boolean spacingMode = supportsSpacing(mode);
      if ("configuration".equals(key)) return true;
      if ("manual_style".equals(key) || "technique_key".equals(key))
         return this.choice("configuration") == 1 && mode == 0;
      if ("traditional_ticks".equals(key))
         return this.choice("configuration") == 1 && mode == 0;
      if ("s_tap_require_ws".equals(key)) return this.choice("configuration") == 1 && mode == 0;
      if ("s_tap_ticks".equals(key) || "direct_s_tap_ticks".equals(key)) {
         return this.choice("configuration") == 1 && spacingMode && this.flag("s_tap_followup")
            && ("s_tap_ticks".equals(key) == this.flag("adaptive_spacing"));
      }
      if ("spacing_distance".equals(key)) return spacingMode && this.flag("adaptive_spacing")
         || mode == 0 && this.choice("configuration") == 1 && this.choice("manual_style") != 0;
      return spacingMode || !("s_tap_followup".equals(key) || "adaptive_spacing".equals(key));
   }

   public static final class AdaptiveSpacing {
      private int samples;
      private int backSamples;
      private boolean braking;

      public enum Step { FORWARD, NEUTRAL, BACK }

      public void reset() {
         this.samples = 0;
         this.pause();
      }

      boolean started() {
         return this.samples != 0;
      }

      public void recordBackTap() {
         this.backSamples++;
      }

      public boolean braking() {
         return this.braking;
      }

      public void pause() {
         this.backSamples = 0;
         this.braking = false;
      }

      public Step update(double gap, double enemyGap, double outward, double approach,
            double desiredGap, boolean configuredTap, boolean allowBack) {
         return this.update(gap, enemyGap, outward, approach, desiredGap, configuredTap, allowBack, 3);
      }

      public Step update(double gap, double enemyGap, double outward, double approach,
            double desiredGap, boolean configuredTap, boolean allowBack, int maxBackSamples) {
         if (!Double.isFinite(gap) || !Double.isFinite(enemyGap) || !Double.isFinite(outward)
               || !Double.isFinite(approach) || !Double.isFinite(desiredGap)) {
            this.pause();
            return Step.FORWARD;
         }
         double desired = Math.max(2.4, Math.min(2.95, desiredGap));
         // One input tick plus approximately half a 21-23 ms round trip, with a scheduling margin.
         double closing = approach - outward;
         double projected = gap - closing * 1.5;
         double enemyProjected = enemyGap - closing * 1.5;
         boolean firstTap = this.samples++ == 0 && configuredTap;
         boolean chase = gap >= 3.05 && closing <= 0.0 || projected >= desired + 0.12 && outward > 0.03;
         if (chase) {
            this.pause();
            return Step.FORWARD;
         }
         boolean threatened = enemyProjected < 3.05;
         boolean tooClose = Math.min(gap, projected) < desired - (this.braking ? -0.08 : 0.05);
         this.braking = firstTap || configuredTap || threatened && tooClose;
         if (!this.braking) {
            this.backSamples = 0;
            return Step.FORWARD;
         }
         boolean retreat = !firstTap && threatened && Math.min(gap, projected) < desired - 0.20
            && outward < 0.12 && allowBack;
         if (retreat && this.backSamples < Math.max(1, Math.min(20, maxBackSamples))) {
            return Step.BACK;
         }
         // Reassess after the selected number of backwards inputs; automatic uses three.
         this.backSamples = 0;
         return Step.NEUTRAL;
      }
   }

   public static final class TraditionalSTap {
      private int hit = Integer.MIN_VALUE, hits, until, lastTick = Integer.MIN_VALUE;
      private boolean used, active;
      public void reset() { hit = lastTick = Integer.MIN_VALUE; hits = 0; used = active = false; }
      public void confirm(int tick) {
         if ((long)tick - hit < 3) return;
         hits = (long)tick - hit <= 18 ? Math.min(2, hits + 1) : 1;
         hit = tick;
         if (!active) used = false;
      }
      public boolean combo(int tick) { return hits >= 2 && ((long)tick - hit <= 12 || active && tick <= until); }
      public void cancelPulse() { if (active) used = true; active = false; }
      public boolean back(int tick, boolean safe, boolean close, int delay, int duration) {
         if (!safe || !combo(tick)) { cancelPulse(); return false; }
         if (active && tick >= until) active = false;
         if (tick == lastTick) return active;
         lastTick = tick;
         if (!used && close && tick - hit >= Math.max(0, delay) && tick - hit <= 8) {
            used = active = true;
            until = tick + Math.max(1, Math.min(20, duration));
         }
         return active;
      }
   }

   public interface Action {
      void apply(boolean var1);
   }

   public static final class State {
      public int phase;
      public int sampleCount;
      public float timer;
      public double lastSampleTime;
      public boolean haveState;
      private final RotationRandom.Smooth delayRandom = new RotationRandom.Smooth();
      private final RotationRandom.Smooth durationRandom = new RotationRandom.Smooth();
      private final RotationRandom.Smooth gateRandom = new RotationRandom.Smooth();

      public strictfp void reset(SprintResetModule.Action action) {
         if (this.phase == 2) {
            action.apply(false);
         }

         this.phase = 0;
         this.haveState = false;
         this.timer = 0.0F;
      }

      public strictfp void update(
         boolean ready,
         double now,
         boolean countersEqual,
         int damage,
         float delay,
         float duration,
         boolean randomize,
         boolean waitDamage,
         boolean weaponAllowed,
         boolean wTap,
         RotationRandom random,
         SprintResetModule.Action action
      ) {
         if (!ready) {
            this.reset(action);
         } else {
            if (wTap && this.haveState && now - this.lastSampleTime >= 0.75) this.reset(action);
            if (countersEqual && (wTap ? this.phase == 0 && !this.haveState : now - this.lastSampleTime >= 0.5)) {
               this.lastSampleTime = now;
               this.haveState = true;
            }

            this.sampleCount++;
            if (damage == 10) {
               this.sampleCount = 0;
            }

            if (this.timer > 0.0F) {
               this.timer += -1.0F;
               if (this.timer > 0.0F) {
                  if (this.phase == 2) {
                     action.apply(true);
                  }

                  return;
               }
            }

            if (this.phase == 2) {
               action.apply(false);
               this.phase = 0;
            } else if (this.phase == 1) {
               this.start(now, duration, randomize, random, action);
            } else {
               if (randomize) {
                  delay += this.delayRandom.sample(0.0F, 2.0F, 5.0, now, random);
               }

               if (this.haveState && (!waitDamage || this.sampleCount == 0) && weaponAllowed) {
                  this.timer = wTap ? Math.max(0, Math.round(delay)) : this.timer + delay;
                  this.phase = 1;
                  if (wTap && this.timer <= 0.0F) this.start(now, duration, randomize, random, action);
               }
            }
         }
      }

      private strictfp void start(double now, float duration, boolean randomize, RotationRandom random, Action action) {
         action.apply(true);
         this.phase = 2;
         this.haveState = false;
         float sampled = this.sampleDuration(now, duration, randomize, random);
         this.timer += Float.isFinite(sampled) ? Math.max(1, Math.round(sampled)) : 1;
      }

      private float sampleDuration(double now, float duration, boolean randomize, RotationRandom random) {
         if (randomize) {
            float sample = this.durationRandom.sample(0.0F, 1.0F, 30.0, now, random);
            duration = RotationMath.max(0.0F, duration - sample);
            if (this.gateRandom.gate(0.05F, 0.1F, 30.0, now, random)) duration += random.interval(1.0F, 2.0F);
         }
         return duration;
      }
   }

   private Vec3 serverPosition(Entity entity) {
      if (this.backtrack != null && this.backtrack.isEnabled()) {
         return this.backtrack.serverPosition(entity);
      }
      if (entity instanceof EntityOtherPlayerMP) {
         return new Vec3(
            entity.serverPosX * (1.0 / 32.0),
            entity.serverPosY * (1.0 / 32.0),
            entity.serverPosZ * (1.0 / 32.0)
         );
      }
      return new Vec3(entity.posX, entity.posY, entity.posZ);
   }
}
