package dev.dev1ce.module.combat;

import dev.dev1ce.client.ClientContext;
import dev.dev1ce.client.MinecraftFields;
import dev.dev1ce.client.action.ActionAccess;
import dev.dev1ce.client.action.ActionConstants;
import dev.dev1ce.client.event.SemanticEvent;
import dev.dev1ce.client.hook.GameHooks;
import dev.dev1ce.client.input.KeyState;
import dev.dev1ce.client.rotation.RotationService;
import dev.dev1ce.client.rotation.RotationMath;
import dev.dev1ce.client.rotation.RotationRandom;
import dev.dev1ce.client.target.RelationshipService;
import dev.dev1ce.module.CatalogModule;
import dev.dev1ce.module.ModuleCategory;
import dev.dev1ce.module.catalog.StatusText;
import dev.dev1ce.module.utility.ClickSoundModule;
import java.util.concurrent.ThreadLocalRandom;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.client.gui.inventory.GuiContainer;
import net.minecraft.client.settings.KeyBinding;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.monster.IMob;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.inventory.Slot;
import net.minecraft.item.Item;
import net.minecraft.item.ItemAxe;
import net.minecraft.item.ItemHoe;
import net.minecraft.item.ItemStack;
import net.minecraft.item.ItemSword;
import net.minecraft.potion.Potion;
import net.minecraft.util.MovingObjectPosition;

public final strictfp class AutoClickerModule extends CatalogModule {
   private final AutoClickerModule.State state = new AutoClickerModule.State();
   private static final int TRIGGERBOT = 2;
   private static final int CRITS_SMART = 1, CRITS_ONLY = 2;
   private final TriggerTiming trigger = new TriggerTiming();
   private EntityLivingBase sprintDropTarget;
   private boolean attackedThisTick;
   private int previousPattern = -1;
   private final WeaponsModule weapons;
   private final ClickSoundModule clickSound;

   public AutoClickerModule(WeaponsModule weapons, ClickSoundModule clickSound) {
      super("autoclicker", "Auto Clicker", ModuleCategory.COMBAT);
      this.weapons = weapons;
      this.clickSound = clickSound;
   }

   private strictfp AutoClickerModule.Settings settings() {
      AutoClickerModule.Settings s = new AutoClickerModule.Settings();
      s.pattern = this.choice("pattern");
      s.cps = this.number("target_cps");
      s.randomize = this.flag("randomize_cps");
      s.exhaust = this.flag("exhaust");
      s.blockBreak = this.flag("allow_block_break");
      s.inventory = this.flag("allow_inventory");
      s.inventoryRandomize = this.flag("inventory_randomize");
      s.weapon = this.flag("require_weapon");
      s.notUsing = this.flag("require_not_using_item");
      return s;
   }

   private strictfp AutoClickerModule.Input input(final ClientContext c) {
      return new AutoClickerModule.Input() {
         @Override
         public strictfp boolean ready() {
            if (!c.inputReady() || c.minecraft().currentScreen != null) return false;
            int code = c.minecraft().gameSettings.keyBindAttack.getKeyCode();
            return code == -100 || code == -99;
         }

         @Override
         public boolean attackQueued() {
            return ActionAccess.presses(c.minecraft().gameSettings.keyBindAttack) > 0;
         }

@Override
         public boolean friendlyTarget() {
            return RelationshipService.friendlyCrosshair(c);
         }

         @Override
         public strictfp boolean hardware(int button) {
            return ActionAccess.mouse().physical(button);
         }

         @Override
         public strictfp boolean menu() {
            return c.minecraft().currentScreen != null;
         }

         @Override
         public strictfp boolean inventoryPrimary() {
            return this.hardware(1) && (!AutoClickerModule.this.state.modifier || AutoClickerModule.this.state.secondary);
         }

         @Override
         public strictfp boolean shift() {
            return ActionAccess.mouse().shift();
         }

         private strictfp Slot hovered() {
            return c.minecraft().currentScreen instanceof GuiContainer ? ActionAccess.hovered((GuiContainer)c.minecraft().currentScreen) : null;
         }

         @Override
         public strictfp int slot() {
            Slot slot = this.hovered();
            return slot == null ? -1 : slot.slotNumber;
         }

         @Override
         public strictfp boolean cursorStack() {
            return c.player() == null || c.player().inventory.getItemStack() != null;
         }

         @Override
         public strictfp boolean slotStack() {
            Slot slot = this.hovered();
            return slot != null && slot.getHasStack();
         }

         @Override
         public strictfp boolean weapon() {
            return AutoClickerModule.this.weapons.isWeapon(c.player());
         }

         @Override
         public strictfp boolean using() {
            // Respect AutoBlock's active block window and release tick so attacks never share a tick with C07.
            return c.player().isUsingItem() || GameHooks.autoBlockBlocksAttack();
         }

         @Override
         public strictfp float yaw() {
            return c.player().rotationYaw;
         }

         @Override
         public strictfp float pitch() {
            return c.player().rotationPitch;
         }

         @Override
         public strictfp boolean target() {
            return GameHooks.target() != null;
         }

         @Override
         public strictfp double targetDistance() {
            return GameHooks.targetDistanceSquared();
         }

         @Override
         public strictfp void emit(int button, boolean down) {
            ActionAccess.mouse().emit(c, button, down);
            if (down) AutoClickerModule.this.clickSound.playClick(AutoClickerModule.this.choice("pattern") == 1);
         }

         @Override
         public void restore(int button, boolean down) {
            // Restore held state without queuing another attack through KeyBinding.onTick.
            KeyBinding.setKeyBindState(button == 1 ? -100 : -99, down);
         }
      };
   }

   @Override
   public strictfp boolean listens(int type) {
      return type == 14 || type == 0 || type == 1 || type == 17 || type == 26 || type == SemanticEvent.INPUT_RESET;
   }

   @Override
   public strictfp void onEvent(ClientContext c, SemanticEvent e) {
      int pattern = this.choice("pattern");
      if (e.type == 14) {
         if (pattern == TRIGGERBOT && e.active && !e.cancelled && c.ready()) {
            this.attackedThisTick = true;
         }
         return;
      }
      Input input = this.input(c);
      if (pattern != this.previousPattern) {
         this.state.clear(input);
         this.clearTrigger();
         this.previousPattern = pattern;
      }
      if (e.type == 26 || e.type == SemanticEvent.INPUT_RESET) {
         this.state.clear(input);
         this.clearTrigger();
      } else if (pattern != TRIGGERBOT) {
         if (e.type == 0) {
            boolean secondary = c.minecraft().gameSettings.keyBindAttack.getKeyCode() == -99;
            if (secondary != this.state.secondary) {
               this.state.clear(input);
               this.state.secondary = secondary;
            }
            if (c.inputReady()) {
               this.state.previousYaw = c.player().rotationYaw;
               this.state.previousPitch = c.player().rotationPitch;
            }
         } else if (e.type == 17) {
            if (c.inputReady()) {
               this.state.hitKind = ActionAccess.hitKind(c.minecraft().objectMouseOver);
            }
         } else {
            this.state.advance(input, this.settings(), MinecraftFields.timer(c.minecraft()).timerSpeed,
               e.elapsedSeconds, RotationRandom.SHARED, RotationRandom.now());
         }
      }
   }

   @Override
   public void onClientTickStart(ClientContext c) {
      this.attackedThisTick = false;
   }

   @Override
   public void onClientTick(ClientContext c) {
      if (this.choice("pattern") != TRIGGERBOT) return;
      this.sprintDropTarget = null;
      if (!canTrigger(c)) {
         this.clearTrigger();
         return;
      }

      EntityLivingBase target = this.crosshairTarget(c);
      int reaction = Math.round(this.number("trigger_reaction"));
      if (!this.trigger.tick(target == null ? -1 : target.getEntityId(), reaction)) return;

      EntityPlayerSP player = c.player();
      if (this.attackedThisTick || !this.triggerInputAllowed(c)) {
         this.trigger.resetCritWait();
         return;
      }

      int critMode = this.choice("trigger_crits");
      boolean stance = critStance(player);
      boolean wouldCrit = stance && player.fallDistance > 0.0F;
      if (critMode == CRITS_ONLY && !wouldCrit) {
         if (player.isSprinting() && player.fallDistance > 0.0F && airborne(player)) {
            this.sprintDropTarget = target;
         }
         return;
      }
      if (critMode == CRITS_SMART && !this.trigger.smartAllows(wouldCrit,
            stance || KeyState.physical(c.minecraft().gameSettings.keyBindJump))) return;

      // Share the regular attack filters and click telemetry, then use the current
      // raycast target directly so a queued attack cannot hit a later target.
      if (GameHooks.beforeInteraction(false)) return;
      try {
         c.minecraft().playerController.attackEntity(player, target);
         player.swingItem();
         this.clickSound.playClick();
         this.trigger.resetCritWait();
      } finally {
         GameHooks.afterInteraction(false);
      }
   }

   public void applyTriggerSprintDrop(ClientContext c) {
      EntityLivingBase target = this.sprintDropTarget;
      this.sprintDropTarget = null;
      if (target != null && this.choice("pattern") == TRIGGERBOT && this.choice("trigger_crits") == CRITS_ONLY
            && canTrigger(c) && airborne(c.player()) && c.player().fallDistance > 0.0F
            && this.triggerInputAllowed(c) && this.crosshairTarget(c) == target) {
         c.player().setSprinting(false);
      }
   }

   private static boolean canTrigger(ClientContext c) {
      return c.inputReady() && c.minecraft().currentScreen == null && c.minecraft().playerController != null
         && c.player().isEntityAlive() && !c.player().isSpectator();
   }

   private boolean triggerInputAllowed(ClientContext c) {
      net.minecraft.client.settings.GameSettings keys = c.minecraft().gameSettings;
      return (!this.flag("trigger_hold_attack") || KeyState.physical(keys.keyBindAttack))
         && (!this.flag("trigger_weapons_only") || meleeWeapon(c.player().getHeldItem()))
         && !c.player().isUsingItem()
         && !GameHooks.requestAutoBlockRelease(c.player())
         && !keys.keyBindUseItem.isKeyDown()
         && ActionAccess.presses(keys.keyBindUseItem) == 0 && ActionAccess.presses(keys.keyBindAttack) == 0
         && !RotationService.hasPendingStep();
   }

   private EntityLivingBase crosshairTarget(ClientContext c) {
      MovingObjectPosition hit = c.minecraft().objectMouseOver;
      if (hit == null || hit.typeOfHit != MovingObjectPosition.MovingObjectType.ENTITY || hit.hitVec == null) return null;
      Entity target = hit.entityHit;
      if (!(target instanceof EntityLivingBase) || target == c.player() || target.worldObj != c.world()
            || !target.isEntityAlive()
            || c.world().getEntityByID(target.getEntityId()) != target || !RelationshipService.hostile(target)
            || target.isInvisible() && !this.flag("trigger_invisible")) return null;
      if (target instanceof EntityPlayer) {
         EntityPlayer other = (EntityPlayer)target;
         if (!this.flag("trigger_players") || other.capabilities.isCreativeMode || other.isSpectator()
               || !c.player().canAttackPlayer(other)) return null;
      } else if (!(target instanceof IMob) || !this.flag("trigger_hostiles")) {
         return null;
      }
      if (c.world().rayTraceBlocks(c.player().getPositionEyes(1.0F), hit.hitVec, false) != null) return null;
      return (EntityLivingBase)target;
   }

   private static boolean meleeWeapon(ItemStack stack) {
      Item item = stack == null ? null : stack.getItem();
      return item instanceof ItemSword || item instanceof ItemAxe || item instanceof ItemHoe;
   }

   private static boolean airborne(EntityPlayerSP player) {
      return !player.onGround && !player.isOnLadder() && !player.isInWater()
         && !player.isRiding() && !player.capabilities.isFlying;
   }

   private static boolean critStance(EntityPlayerSP player) {
      return airborne(player) && !player.isSprinting() && !player.isPotionActive(Potion.blindness);
   }

   private void clearTrigger() {
      this.trigger.clear();
      this.sprintDropTarget = null;
      this.attackedThisTick = false;
   }

   @Override
   protected strictfp void onDisable(ClientContext c) {
      this.state.clear(this.input(c));
      this.clearTrigger();
   }

   @Override
   public strictfp void onWorldUnload(ClientContext c) {
      this.state.clear(this.input(c));
      this.clearTrigger();
   }

   @Override
   public boolean settingVisible(String key) {
      boolean triggerMode = this.choice("pattern") == TRIGGERBOT;
      if (key.startsWith("trigger_")) return triggerMode;
      return !triggerMode || "pattern".equals(key);
   }

   @Override
   public strictfp String statusText() {
      if (this.choice("pattern") == TRIGGERBOT) return "Triggerbot";
      return this.findSetting("pattern").isConfigured()
         ? StatusText.label(this.getName(), this.choice("pattern")) : null;
   }

   public static final class TriggerTiming {
      private static final int TRACK_GRACE_TICKS = 4;
      private static final int SMART_MAX_WAIT_TICKS = 12;
      private int ticks;
      private int trackedId = -1;
      private int seenTick;
      private int reactionDoneTick;
      private int critWait;
      private int critWaitTick = -1;

      public boolean tick(int targetId, int reaction) {
         return this.tick(targetId, reaction, () -> ThreadLocalRandom.current().nextInt(3));
      }

      public boolean tick(int targetId, int reaction, java.util.function.IntSupplier spread) {
         ++this.ticks;
         if (targetId == -1) {
            if (this.ticks - this.seenTick > TRACK_GRACE_TICKS) {
               this.trackedId = -1;
               this.resetCritWait();
            }
            return false;
         }
         if (targetId != this.trackedId) {
            this.trackedId = targetId;
            this.reactionDoneTick = this.ticks + reaction + spread.getAsInt();
            this.resetCritWait();
         }
         this.seenTick = this.ticks;
         return this.ticks - this.reactionDoneTick >= 0;
      }

      public boolean smartAllows(boolean wouldCrit, boolean preparingCrit) {
         if (wouldCrit || !preparingCrit) return true;
         if (this.critWaitTick != this.ticks) {
            this.critWaitTick = this.ticks;
            ++this.critWait;
         }
         return this.critWait >= SMART_MAX_WAIT_TICKS;
      }

      private void resetCritWait() {
         this.critWait = 0;
         this.critWaitTick = -1;
      }

      private void clear() {
         this.ticks = 0;
         this.trackedId = -1;
         this.seenTick = this.reactionDoneTick = 0;
         this.resetCritWait();
      }
   }

   public interface Input {
      boolean ready();

      boolean attackQueued();


      boolean friendlyTarget();

      boolean hardware(int var1);

      boolean menu();

      boolean inventoryPrimary();

      boolean shift();

      int slot();

      boolean cursorStack();

      boolean slotStack();

      boolean weapon();

      boolean using();

      float yaw();

      float pitch();

      boolean target();

      double targetDistance();

      void emit(int var1, boolean var2);

      void restore(int button, boolean down);
   }

   public static final class Settings {
      public int pattern;
      public float cps;
      public boolean randomize;
      public boolean exhaust;
      public boolean blockBreak;
      public boolean inventory;
      public boolean inventoryRandomize;
      public boolean weapon;
      public boolean notUsing;
   }

   public static final class State {
      public double remaining;
      public double previousInterval;
      public int adjustmentCount;
      public int hitKind;
      public int previousSlot = -1;
      public boolean secondary;
      public boolean modifier;
      public boolean inventoryWasPressed;
      public boolean quick;
      public boolean lastAdjusted;
      public float previousYaw;
      public float previousPitch;
      private final RotationRandom.Smooth inventoryGate = new RotationRandom.Smooth();
      private final RotationRandom.Smooth inventoryDelay = new RotationRandom.Smooth();
      private final RotationRandom.Smooth amplitude = new RotationRandom.Smooth();
      private final RotationRandom.Smooth slow = new RotationRandom.Smooth();
      private final RotationRandom.Smooth medium = new RotationRandom.Smooth();
      private final RotationRandom.Smooth fast = new RotationRandom.Smooth();
      private final RotationRandom.Smooth quickGate = new RotationRandom.Smooth();
      private final RotationRandom.Smooth exhaustGate = new RotationRandom.Smooth();
      private final RotationRandom.Smooth exhaustCount = new RotationRandom.Smooth();
      private final RotationRandom.Gaussian wave = new RotationRandom.Gaussian();
      private final RotationRandom.Gaussian exhaustWave = new RotationRandom.Gaussian();

      private static strictfp float f(int a) {
         return ActionConstants.f(a);
      }

      private static strictfp double d(int a) {
         return ActionConstants.d(a);
      }

      private static strictfp float sample(RotationRandom.Smooth s, int lower, int period, RotationRandom r, double now) {
         return s.sample(f(lower), f(lower + 4), d(period), now, r);
      }

      private strictfp void cleanup(double idle) {
         this.remaining = idle;
         this.previousSlot = -1;
      }

      public strictfp void restore(AutoClickerModule.Input i) {
         if (this.modifier) {
            i.restore(this.secondary ? 0 : 1, i.ready() && i.hardware(this.secondary ? 0 : 1));
         }

         this.modifier = false;
      }

      public strictfp void clear(AutoClickerModule.Input i) {
         this.restore(i);
         this.cleanup(0.0);
         this.previousInterval = 0.0;
         this.adjustmentCount = this.hitKind = 0;
         this.inventoryWasPressed = this.quick = this.lastAdjusted = false;
      }

      public strictfp float adjust(float interval, float bias, boolean exhaust, RotationRandom r, double now) {
         this.lastAdjusted = false;
         int count = this.adjustmentCount;
         if (count < 1) {
            if (!exhaust || !this.exhaustGate.gate((float)(d(1377240) + (double)bias), (float)((double)bias + d(1377248)), d(1377256), now, r)) {
               return interval;
            }

            float threshold = r.interval(0.0F, f(1377264));
            float first = sample(this.exhaustCount, 1377268, 1377280, r, now);
            count = 3;
            if (!(first > threshold)) {
               count = (sample(this.exhaustCount, 1377288, 1377280, r, now) > threshold ? 1 : 0) + 1;
            }
         }

         this.adjustmentCount = count - 1;
         this.lastAdjusted = true;
         double scaled = (double)this.exhaustWave.sample(r) * d(1377296);
         double offset = scaled + d(1377240);
         return (float)((double)interval + offset);
      }

      private strictfp void menu(AutoClickerModule.Input i, AutoClickerModule.Settings s, int physical, int synthetic, RotationRandom r, double now) {
         if (synthetic == 1) {
            i.restore(this.secondary ? 0 : 1, false);
            this.modifier = false;
         }

         if (!i.menu()) {
            this.cleanup(d(1377072));
         } else {
            boolean primary = i.inventoryPrimary();
            if (primary && this.inventoryWasPressed) {
               if (s.inventory && i.shift() && i.slot() != -1 && !i.cursorStack() && i.slot() != this.previousSlot) {
                  this.previousSlot = i.slot();
                  if (!i.slotStack() && this.inventoryGate.gate(f(1377080), f(1377084), d(1377088), now, r)) {
                     this.idleMenu(s);
                  } else {
                     i.emit(1, true);
                     if (s.inventoryRandomize) {
                        boolean longer = this.inventoryDelay.gate(f(1377104), f(1377108), d(1377088), now, r);
                        int range = longer ? 1377120 : 1377112;
                        this.remaining = (double)r.interval(f(range), f(range + 4)) + this.remaining;
                     } else {
                        this.remaining = d(1377096) + this.remaining;
                     }
                  }
               } else {
                  this.idleMenu(s);
               }
            } else {
               this.inventoryWasPressed = primary;
               this.idleMenu(s);
            }
         }
      }

      private strictfp void idleMenu(AutoClickerModule.Settings s) {
         this.remaining = d(s.inventoryRandomize ? 1377128 : 1377096) + this.remaining;
      }

      public strictfp void advance(AutoClickerModule.Input i, AutoClickerModule.Settings s, float timerSpeed, double elapsed, RotationRandom r, double now) {
         if (!Float.isFinite(s.cps) || s.cps <= 0 || !Double.isFinite(elapsed) || elapsed < 0
               || !Float.isFinite(timerSpeed) || timerSpeed <= 0
               || !i.ready() && !i.menu()) {
            this.clear(i);
            return;
         }
         if (i.ready() && !i.hardware(this.secondary ? 0 : 1)) {
            this.clear(i);
            return;
         }
         this.remaining = Math.max(d(1377064), this.remaining - timerSpeed * elapsed);
         if (i.ready() && i.friendlyTarget()) {
            this.restore(i);
            this.cleanup(0.0);
            return;
         }
         if (0.0 >= this.remaining) {
            boolean hardware = i.hardware(this.secondary ? 0 : 1);
            int physical = (hardware ^ this.modifier ? 1 : 0) | (this.modifier ? 2 : 0);
            int synthetic = this.modifier ? 1 : 0;

            if (i.ready()) {
               if (((physical | synthetic) & 1) == 0) {
                  this.cleanup(d(1377072));
                  return;
               }

               boolean reject = this.hitKind == 1 && s.blockBreak || s.weapon && !i.weapon() || s.notUsing && (i.using() || (physical & synthetic & 1) != 0);
               if (reject) {
                  if (synthetic != 1) {
                     this.cleanup(0.0);
                     return;
                  }

                  this.restore(i);
                  this.cleanup(0.0);
                  return;
               }

               if (!s.notUsing && (physical & synthetic & 1) != 0) {
                  i.emit(this.secondary ? 0 : 1, false);
                  this.modifier = false;
                  this.cleanup(0.0);
                  return;
               }

               if ((physical & 1) != 0) {
                  i.emit(this.secondary ? 0 : 1, false);
                  this.remaining = this.previousInterval + this.remaining;
               } else {
                  int button = this.secondary ? 0 : 1;
                  if (i.attackQueued()) i.restore(button, true);
                  else i.emit(button, true);
                  float rate = s.cps;
                  if (s.randomize) {
                     float amp = sample(this.amplitude, 1377136, 1377144, r, now);
                     float low = f(1377152);
                     float high = f(1377156);
                     float a = this.slow.sample(low, high, d(1377160), now, r);
                     float b = this.medium.sample(low, high, d(1377144), now, r);
                     float c = sample(this.fast, 1377168, 1377176, r, now);
                     rate *= a + f(1377184) + b + c;
                     rate *= this.wave.sample(r) * amp + f(1377184);
                  }

                  float interval;
                  if (s.pattern == 1 && this.quick) {
                     interval = Float.intBitsToFloat(1013276738);
                     this.quick = false;
                  } else {
                     interval = s.pattern == 1 ? (float)(d(1377216) / (double)rate + d(1377224)) : f(1377188) / rate;
                     float turn = RotationMath.magnitude(i.yaw() - this.previousYaw, i.pitch() - this.previousPitch);
                     float bias = turn / f(1377192) + 0.0F;
                     if (!i.target() || i.targetDistance() > d(1377200)) {
                        bias = (float)((double)bias + d(1377208));
                     }

                     interval = this.adjust(interval, bias, s.exhaust, r, now);
                     if (s.pattern == 1 && !this.lastAdjusted) {
                        boolean gate = this.quickGate.gate(f(1377232), f(1377236), d(1377144), now, r);
                        this.quick = r.chance(gate ? 1.0F : 0.0F);
                     }
                  }

                  if (!Float.isFinite(interval) || interval <= 0) interval = 0.5F / s.cps;
                  this.remaining += (double)interval;
                  this.previousInterval = (double)interval;
               }

               physical ^= 1;
               synthetic ^= 1;
               this.modifier = synthetic != 0;
               // Keep fractional timing between frames, but never replay overdue clicks.
               this.remaining = Math.max(0.0, this.remaining);
               return;
            }

            this.menu(i, s, physical, synthetic, r, now);
         }
      }
   }
}
