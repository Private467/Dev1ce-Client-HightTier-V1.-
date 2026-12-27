package dev.dev1ce;

import dev.dev1ce.client.ClientContext;
import dev.dev1ce.client.event.SemanticEvent;
import dev.dev1ce.client.input.KeyState;
import dev.dev1ce.client.input.InputActivity;
import dev.dev1ce.client.rotation.RotationRandom;
import dev.dev1ce.module.combat.AutoClickerModule;
import dev.dev1ce.module.combat.HitSelectModule;
import dev.dev1ce.module.combat.SprintResetModule;
import dev.dev1ce.module.combat.SprintResetModule.AdaptiveSpacing;
import dev.dev1ce.module.combat.SprintResetModule.AdaptiveSpacing.Step;
import dev.dev1ce.module.combat.VelocityModule;
import dev.dev1ce.module.movement.SprintModule;
import net.minecraft.client.settings.KeyBinding;
import net.minecraft.client.settings.GameSettings;
import net.minecraft.util.Vec3;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.util.MovementInput;
import net.minecraft.util.MovementInputFromOptions;

final class CombatInputCheck {
   private static final class ClickInput implements AutoClickerModule.Input {
      boolean focused = true, held = true;
      boolean attackQueued;
      boolean friendly;
      int emitted, presses, restored;
      public boolean ready() { return focused; }
      public boolean attackQueued() { return attackQueued; }
      public boolean friendlyTarget() { return friendly; }
      public boolean hardware(int button) { return held; }
      public boolean menu() { return false; }
      public boolean inventoryPrimary() { return false; }
      public boolean shift() { return false; }
      public int slot() { return -1; }
      public boolean cursorStack() { return false; }
      public boolean slotStack() { return false; }
      public boolean weapon() { return true; }
      public boolean using() { return false; }
      public float yaw() { return 0; }
      public float pitch() { return 0; }
      public boolean target() { return true; }
      public double targetDistance() { return 2; }
      public void emit(int button, boolean down) { emitted++; if (down) presses++; }
      public void restore(int button, boolean down) { restored++; }
   }

   private static final class HitInput implements HitSelectModule.Input {
      int tick, damage;
      boolean focused = true;
      public boolean ready() { return focused; }
      public int hurt() { return damage; }
      public boolean sprint() { return true; }
      public boolean weapon() { return true; }
      public boolean hasHit() { return true; }
      public int hitKind() { return 2; }
      public boolean hitEntity() { return true; }
      public boolean ground() { return true; }
      public double vertical() { return 0; }
      public float fallDistance() { return 0; }
      public boolean feetAir() { return false; }
      public boolean using() { return false; }
      public void swing() { throw new AssertionError("Unexpected synthetic swing"); }
      public int targetId() { return 1; }
      public int targetHurt() { return 0; }
      public boolean target() { return true; }
      public int ticks() { return tick; }
      public int attackerTime() { return -1; }
   }

   static void run() throws Exception {
      AutoClickerModule.Settings settings = new AutoClickerModule.Settings();
      settings.cps = 22;
      ClickInput click = new ClickInput();
      AutoClickerModule.State clicking = new AutoClickerModule.State();
      RotationRandom random = new RotationRandom(1, 2, 3, 4);
      for (int frame = 0; frame < 600; frame++) {
         int before = click.emitted;
         clicking.advance(click, settings, 1, 1.0 / 60, random, frame / 60.0);
         assert click.emitted - before <= 1 : "Multiple transitions in one frame";
      }
      assert click.presses >= 215 && click.presses <= 222 : "22 CPS schedule regressed: " + click.presses;
      for (int frame = 0; frame < 10; frame++) {
         int before = click.emitted;
         clicking.advance(click, settings, 1, 5, random, 15 + frame * 5);
         assert click.emitted - before <= 1 : "Frame stall produced catch-up clicks";
      }
      click.held = false;
      int before = click.presses;
      clicking.advance(click, settings, 1, .001, random, 70);
      assert !clicking.modifier && clicking.remaining == 0 && click.presses == before : "Release retained a click";
      click.held = true;
      clicking.modifier = true;
      click.focused = false;
      clicking.advance(click, settings, 1, 0, random, 71);
      assert !clicking.modifier && click.presses == before && click.restored > 0 : "Focus loss queued an attack";
      click.focused = true;
      clicking.modifier = true;
      clicking.hitKind = 1;
      settings.blockBreak = true;
      clicking.advance(click, settings, 1, 1, random, 72);
      assert click.presses == before && !clicking.modifier : "Block breaking restored a synthetic attack";
      settings.cps = Float.NaN;
      clicking.advance(click, settings, 1, 1, random, 72);
      assert click.presses == before : "Invalid CPS produced input";
      settings.cps = 22;
      click.attackQueued = true;
      for (int frame = 0; frame < 4; frame++) {
         clicking.advance(click, settings, 1, .1, random, 73 + frame * .1);
      }
      assert click.presses == before : "Auto Clicker stacked a queued attack";
      click.attackQueued = false;
      clicking.advance(click, settings, 1, .1, random, 74);
      clicking.advance(click, settings, 1, .1, random, 74.1);
      assert click.presses == before + 1 : "Auto Clicker did not resume after attack was consumed";

      {
         ClickInput teammate = new ClickInput();
         teammate.friendly = true;
         AutoClickerModule.State blocked = new AutoClickerModule.State();
         for (int frame = 0; frame < 120; frame++) blocked.advance(teammate, settings, 1, 1.0 / 60, random, frame / 60.0);
         assert teammate.presses == 0 : "Auto Clicker attacked an ally";
         teammate.friendly = false;
         for (int frame = 0; frame < 10; frame++) blocked.advance(teammate, settings, 1, 1.0 / 60, random, 2 + frame / 60.0);
         assert teammate.presses > 0 : "Enemy remained blocked after leaving an ally";
      }

      HitInput hit = new HitInput();
      HitSelectModule.State selecting = new HitSelectModule.State();
      for (int tick = 0; tick < 20; tick++) {
         hit.tick = tick;
         for (int frame = 0; frame < 50; frame++) selecting.tick(hit);
         selecting.history(hit, false);
      }
      assert selecting.unhurt == 20 : "Hit Select timing depends on render FPS";
      hit.damage = 10;
      selecting.tick(hit);
      assert selecting.unhurt == 0 : "Damage during the same tick was ignored";
      hit.focused = false;
      selecting.cancel = selecting.ready = true;
      assert !selecting.filter(hit, false, 0, false, false, 0, 0, 0, 0, false, false, false, 0, true, random);
      assert !selecting.cancel : "Stale decision survived focus loss";

      HitSelectModule.CounterWindow counter = new HitSelectModule.CounterWindow();
      assert counter.waitForCounter(1, 50, true, 0, 2, 4) : "Opening attack was not delayed";
      counter.damaged(51);
      assert counter.waitForCounter(1, 52, false, .20, 2, 4) : "Attack passed too early after damage";
      assert !counter.waitForCounter(1, 53, false, .05, 2, 4) : "Apex counter was blocked";
      assert !counter.waitForCounter(1, 55, true, 0, 2, 4) : "Follow-up attack was blocked";
      counter.clear();
      assert counter.waitForCounter(2, 60, true, 0, 2, 4);
      assert !counter.waitForCounter(2, 64, true, 0, 2, 4) : "Opening never released without damage";
      counter.clear();
      assert counter.waitForCounter(3, 70, true, 0, 1, 3);
      counter.damaged(70);
      assert !counter.waitForCounter(3, 71, false, .2, 1, 3, true) : "Counter missed the last in-reach opportunity";
      assert !counter.waitForCounter(3, 72, false, .1, 1, 3) : "Counter re-blocked a released exchange";

      KeyBinding key = new KeyBinding("test.dev1ce.shared", 0, "test");
      Object sprint = new Object(), reset = new Object();
      KeyState.claim(sprint, key, true);
      KeyState.claim(reset, key, false);
      assert !key.isKeyDown();
      KeyState.release(reset);
      assert key.isKeyDown() : "Reset release erased Sprint's input";
      KeyState.claim(reset, key, false);
      KeyState.release(sprint);
      assert !key.isKeyDown() : "Sprint release erased reset's input";
      KeyState.release(reset);
      assert !key.isKeyDown() : "Synthetic key stuck after last owner released";
      KeyState.claim(sprint, key, true);
      KeyState.clearOverrides();
      assert !key.isKeyDown() : "World cleanup retained synthetic key";

      SprintModule module = new SprintModule();
      module.findSetting("vanilla_movement").parseAndSet("true");
      assert module.visibleSettings().contains(module.findSetting("vanilla_movement"));
      try (java.io.Reader reader = new java.io.InputStreamReader(
            CombatInputCheck.class.getResourceAsStream("/assets/dev1ce/WidgetMetadata.json"), "UTF-8")) {
         com.google.gson.JsonObject widgets = new com.google.gson.JsonParser().parse(reader).getAsJsonObject().getAsJsonObject("Sprint");
         for (dev.dev1ce.setting.Setting<?> setting : module.visibleSettings()) {
            assert widgets.has(setting.getKey()) : "Missing Sprint widget: " + setting.getKey();
         }
      }
      SemanticEvent movement = new SemanticEvent(21);
      movement.factor = .1F;
      movement.forward = -1;
      module.onEvent(new ClientContext(null), movement);
      assert movement.factor == .1F : "Vanilla Sprint changed acceleration";

      AutoClickerModule.TriggerTiming trigger = new AutoClickerModule.TriggerTiming();
      for (int tick = 0; tick < 5; tick++) assert !trigger.tick(1, 3, () -> 2);
      assert trigger.tick(1, 3, () -> 2) : "Reaction delay did not complete";
      for (int tick = 0; tick < 4; tick++) assert !trigger.tick(-1, 3, () -> 2);
      assert trigger.tick(1, 3, () -> 2) : "Briefly losing sight reset reaction";
      for (int tick = 0; tick < 5; tick++) assert !trigger.tick(-1, 3, () -> 2);
      assert !trigger.tick(1, 3, () -> 0) : "Expired target skipped new reaction";
      for (int tick = 1; tick <= 12; tick++) {
         assert trigger.tick(2, 0, () -> 0);
         assert trigger.smartAllows(false, true) == (tick == 12);
         assert trigger.smartAllows(false, true) == (tick == 12) : "Crit timeout advanced twice in one tick";
      }
      assert trigger.smartAllows(true, true);
      assert trigger.smartAllows(false, false);
      SprintResetModule.State tapping = new SprintResetModule.State();
      boolean[] active = {false};
      SprintResetModule.Action action = value -> active[0] = value;
      tapping.update(true, 10.0, false, 0, 0, 1, false, false, true, true, random, action);
      assert !active[0] : "WTap activated without an attack";
      tapping.update(true, 10.1, true, 0, 0, 1, false, false, true, true, random, action);
      assert active[0] : "WTap ignored a recent attack";
      tapping.update(true, 10.15, false, 0, 0, 1, false, false, true, true, random, action);
      assert !active[0] : "WTap retained the input after its hold tick";
      tapping.update(true, 11.0, true, 0, 2, 1, false, false, true, true, random, action);
      assert !active[0] : "WTap ignored the configured delay";
      tapping.update(false, 11.05, false, 0, 2, 1, false, false, true, true, random, action);
      tapping.update(true, 11.1, false, 0, 2, 1, false, false, true, true, random, action);
      assert !active[0] && tapping.phase == 0 : "Released forward retained a delayed WTap";
      tapping.update(true, 12, true, 0, 0, 1.1F, false, false, true, true, random, action);
      assert active[0];
      tapping.update(true, 12.05, false, 0, 0, 1.1F, false, false, true, true, random, action);
      assert !active[0] : "Fractional UI duration doubled the W-tap";
      tapping.update(true, 13, true, 0, 1.4F, 2, false, false, true, true, random, action);
      assert !active[0];
      tapping.update(true, 13.05, false, 0, 1.4F, 2, false, false, true, true, random, action);
      assert active[0] : "Fractional delay skipped the selected tick";
      tapping.update(true, 13.10, false, 0, 1.4F, 2, false, false, true, true, random, action);
      assert active[0] : "Delay shortened the hold window";
      tapping.update(true, 13.15, false, 0, 1.4F, 2, false, false, true, true, random, action);
      assert !active[0] : "Hold window ran past two ticks";

      VelocityModule.PendingJump jump = new VelocityModule.PendingJump();
      long packetAt = 1_000_000_000L;
      assert jump.canArm(packetAt) && !jump.holdForUpdate(1);
      jump.arm(packetAt);
      assert !jump.canArm(packetAt + 49_999_999L);
      assert jump.canArm(packetAt + 50_000_000L);
      assert jump.holdForUpdate(1) : "The first movement update missed the jump input";
      assert !jump.holdForUpdate(1) : "Tick 1 must release on the second movement update";
      assert !jump.holdForUpdate(1) : "The same velocity armed a second jump";
      jump.arm(packetAt + 50_000_000L);
      assert jump.holdForUpdate(2) && jump.holdForUpdate(2) && !jump.holdForUpdate(2);
      assert VelocityModule.meetsHorizontalThreshold(-3000, 4000, 5000);
      assert !VelocityModule.meetsHorizontalThreshold(-2999, 4000, 5000);
      assert VelocityModule.meetsHorizontalThreshold(0, 0, 0) : "Zero must disable the horizontal threshold";
      assert VelocityModule.canSprintJump(false, false, false, 1.0F, false, false, 20, false, true)
         : "Velocity must allow sprint-jump recovery on the tick after AutoBlock released";
      assert !VelocityModule.canSprintJump(false, true, false, 1.0F, false, false, 20, false, true);
      assert !VelocityModule.canSprintJump(false, false, false, 1.0F, false, false, 20, false, false);
      assert dev.dev1ce.client.target.TargetCombatStatus.angleMetric(10, -80) == 6500.0F;

      AxisAlignedBB localBox = new AxisAlignedBB(-.3, 0, -.3, .3, 1.8, .3);
      AxisAlignedBB airborneTarget = localBox.offset(0, .4, 2.8);
      assert SprintResetModule.backTapRange(localBox, airborneTarget, false) : "Normal follow-up rejected by centre distance";
      AxisAlignedBB wallTarget = localBox.offset(0, 0, 3.4);
      assert !SprintResetModule.backTapRange(localBox, wallTarget, false);
      assert SprintResetModule.backTapRange(localBox, wallTarget, true) : "Wall spacing rejected";
      assert !SprintResetModule.backTapRange(localBox, localBox.offset(0, 0, 4), true);
      assert !SprintResetModule.backTapRange(localBox, localBox.offset(0, 3, 1), true);
      AxisAlignedBB closeTarget = localBox.offset(0, 0, 2.1);
      assert SprintResetModule.shouldBackTap(localBox, closeTarget, 0, -.15, false) : "Closing spacing was not corrected";
      assert !SprintResetModule.shouldBackTap(localBox, closeTarget, 0, .15, false) : "S-tap retreated from a fleeing target";
      assert !SprintResetModule.shouldBackTap(localBox, airborneTarget, 0, -.15, false) : "S-tap wasted a comfortable gap";
      assert SprintResetModule.shouldBackTap(localBox, localBox.offset(0, 0, 1.6), 0, 0, true) : "Corner spacing ignored";
      assert !SprintResetModule.shouldBackTap(localBox, wallTarget, 0, -.15, true) : "Wall caused an unnecessary distant retreat";
      assert dev.dev1ce.module.combat.AutoBlockModule.computeDurationMs(0.0, false, 10, 50) == 10;
      assert dev.dev1ce.module.combat.AutoBlockModule.computeDurationMs(1.5, false, 10, 50) == 30;
      assert dev.dev1ce.module.combat.AutoBlockModule.computeDurationMs(3.0, false, 10, 50) == 50;
      assert dev.dev1ce.module.combat.AutoBlockModule.computeDurationMs(4.2, false, 10, 50) == 50;
      assert dev.dev1ce.module.combat.AutoBlockModule.computeDurationMs(0.5, true, 10, 50) == 50;
      assert dev.dev1ce.module.combat.AutoBlockModule.computeDurationMs(Double.NaN, false, 10, 50) == 10;
      assert !dev.dev1ce.module.combat.AutoBlockModule.shouldBlockOnSelfDamage(1, true, false, true)
         : "AutoBlock self-damage armed while Jump Reset was pending";
      assert !dev.dev1ce.module.combat.AutoBlockModule.shouldBlockOnSelfDamage(1, false, false, false)
         : "AutoBlock self-damage armed without attack held";
      assert !dev.dev1ce.module.combat.AutoBlockModule.shouldBlockOnSelfDamage(1, true, true, false)
         : "AutoBlock self-damage armed while jumping";
      assert dev.dev1ce.module.combat.AutoBlockModule.shouldBlockOnSelfDamage(1, true, false, false);
      assert !dev.dev1ce.module.combat.AutoBlockModule.shouldRelease(20_000_000L, 10_000_000L, 10L, 100, 100, false)
         : "AutoBlock released during the same game tick (0-tick packet risk)";
      assert dev.dev1ce.module.combat.AutoBlockModule.shouldRelease(50_000_000L, 52_000_000L, 50L, 101, 100, true)
         : "50ms AutoBlock spilled into a second tick";
      assert !dev.dev1ce.module.combat.AutoBlockModule.shouldRelease(50_000_000L, 100_000_000L, 100L, 101, 100, true);
      assert dev.dev1ce.module.combat.AutoBlockModule.canStartBlock(101, Integer.MIN_VALUE);
      assert !dev.dev1ce.module.combat.AutoBlockModule.canStartBlock(101, 101)
         : "AutoBlock re-blocked on unblock tick";
      assert !dev.dev1ce.module.combat.AutoBlockModule.canStartBlock(102, 101)
         : "AutoBlock re-blocked before 2-tick unblock cooldown";
      assert dev.dev1ce.module.combat.AutoBlockModule.canStartBlock(103, 101);
      assert !dev.dev1ce.module.combat.AutoBlockModule.canAttackThisTick(true, 101, -1)
         : "AutoBlock allowed attack while still blocking";
      assert !dev.dev1ce.module.combat.AutoBlockModule.canAttackThisTick(false, 101, 101)
         : "AutoBlock allowed attack on the same tick C07 unblock fired";
      assert dev.dev1ce.module.combat.AutoBlockModule.canAttackThisTick(false, 102, 101);
      assert dev.dev1ce.module.combat.AutoBlockModule.useInputReady(false, false);
      assert !dev.dev1ce.module.combat.AutoBlockModule.useInputReady(true, false)
         : "AutoBlock armed without right click held";
      assert dev.dev1ce.module.combat.AutoBlockModule.useInputReady(true, true);
      SprintResetModule.TraditionalSTap traditional = new SprintResetModule.TraditionalSTap();
      traditional.confirm(0);
      assert !traditional.combo(0) : "One hit was treated as a maintained combo";
      traditional.confirm(10);
      assert traditional.combo(10);
      assert !traditional.back(10, true, false, 0, 2);
      assert traditional.back(11, true, true, 0, 2) : "A later spacing opportunity was lost";
      assert traditional.back(11, true, true, 0, 2) : "Duplicate sampling changed the pulse";
      assert traditional.back(12, true, true, 0, 2);
      assert !traditional.back(13, true, true, 0, 2);
      assert !traditional.back(14, true, true, 0, 2) : "One hit retriggered S";
      traditional.confirm(20);
      assert traditional.back(20, true, true, 0, 6);
      assert !traditional.back(21, false, true, 0, 6) : "Unsafe movement retained S";
      assert !traditional.back(22, true, true, 0, 6) : "Cancelled S resumed on the old hit";
      traditional.reset();
      assert !traditional.combo(23);
      traditional.confirm(30);
      traditional.confirm(40);
      assert traditional.back(40, true, true, 0, 20);
      for (int tick = 41; tick < 60; tick++) {
         if (tick == 44) traditional.confirm(tick);
         assert traditional.back(tick, true, false, 0, 20) : "Long manual retreat ended early";
      }
      assert !traditional.back(60, true, true, 0, 20) : "Manual retreat exceeded its deadline";
      assert !traditional.back(61, true, true, 0, 20) : "A hit during retreat restarted S";
      traditional.reset();
      assert SprintResetModule.selectTraditional(1, false, false, false, false);
      assert SprintResetModule.selectTraditional(2, true, true, true, false);
      assert !SprintResetModule.selectTraditional(2, false, true, true, true) : "S-tap selected while facing away from the target";
      assert !SprintResetModule.selectTraditional(2, true, true, false, false) : "Distant target selected S";
      assert !SprintResetModule.selectTraditional(2, true, false, true, true);
      assert !SprintResetModule.selectTraditional(0, true, true, true, true);
      checkAdaptiveSpacing();

      // Exercise Minecraft's actual key-to-movement reader, including W/S cancellation.
      GameSettings keys = new GameSettings();
      keys.keyBindForward = new KeyBinding("test.dev1ce.forward", 0, "test");
      keys.keyBindBack = new KeyBinding("test.dev1ce.back", 0, "test");
      MovementInput vanilla = new MovementInputFromOptions(keys);
      Object forwardOwner = new Object(), backOwner = new Object();
      KeyState.claim(forwardOwner, keys.keyBindForward, true);
      InputActivity.clear();
      SprintResetModule.sampleWTap(backOwner, keys.keyBindForward, vanilla);
      assert vanilla.moveForward == 0 && keys.keyBindForward.isKeyDown() : "W-tap leaked outside the movement read";
      assert InputActivity.sprintResetPulse(0, System.nanoTime()) : "Consumed W-tap was not recorded";
      assert SprintResetModule.sampleBackTap(backOwner, keys.keyBindForward, keys.keyBindBack, vanilla);
      assert vanilla.moveForward == -1 : "S-tap never reached vanilla movement";
      assert InputActivity.backTapPulse(System.nanoTime()) : "Consumed S-tap missing from keystrokes";
      assert keys.keyBindForward.isKeyDown() && !keys.keyBindBack.isKeyDown() : "S-tap did not restore key owners";
      vanilla.updatePlayerMoveState();
      assert vanilla.moveForward == 1 : "W did not resume after S-tap";
      InputActivity.clear();
      assert !SprintResetModule.sampleBackTap(backOwner, keys.keyBindForward, keys.keyBindBack, new MovementInput());
      assert !InputActivity.backTapPulse(System.nanoTime()) : "Keystrokes displayed an unconsumed S-tap";
      try {
         SprintResetModule.sampleBackTap(backOwner, keys.keyBindForward, keys.keyBindBack, new MovementInput() {
            @Override public void updatePlayerMoveState() { throw new IllegalStateException("test input failure"); }
         });
         throw new AssertionError("Input failure was swallowed");
      } catch (IllegalStateException expected) {
         assert keys.keyBindForward.isKeyDown() && !keys.keyBindBack.isKeyDown() : "Input failure left S held";
      }
      Object chordOwner = new Object(), heldBack = new Object();
      KeyState.claim(heldBack, keys.keyBindBack, true);
      SprintResetModule.sampleChord(chordOwner, keys.keyBindBack, vanilla, () -> false);
      assert vanilla.moveForward == 1 : "W+S cancelled forward recovery";
      SprintResetModule.sampleChord(chordOwner, keys.keyBindBack, vanilla, () -> {
         SprintResetModule.sampleWTap(backOwner, keys.keyBindForward, vanilla);
         return true;
      });
      assert vanilla.moveForward == 0 : "Physical S leaked into the W release";
      SprintResetModule.sampleChord(chordOwner, keys.keyBindBack, vanilla,
         () -> SprintResetModule.sampleBackTap(backOwner, keys.keyBindForward, keys.keyBindBack, vanilla));
      assert vanilla.moveForward == -1 : "Chord suppressed the selected S-tap";
      assert keys.keyBindForward.isKeyDown() && keys.keyBindBack.isKeyDown() : "Chord leaked a key override";
      try {
         SprintResetModule.sampleChord(chordOwner, keys.keyBindBack, vanilla, () -> {
            throw new IllegalStateException("chord failure");
         });
         throw new AssertionError("Chord failure was swallowed");
      } catch (IllegalStateException expected) {
         assert keys.keyBindBack.isKeyDown() : "Chord exception failed to restore S";
      }
      KeyState.release(heldBack);
      vanilla.updatePlayerMoveState();
      assert vanilla.moveForward == 1 : "Releasing S failed to leave W available";
      KeyState.release(forwardOwner);
      KeyState.claim(heldBack, keys.keyBindBack, true);
      vanilla.updatePlayerMoveState();
      assert vanilla.moveForward == -1 : "Releasing W failed to restore manual S";
      Object physicalSprint = new Object(), sprintOwner = new Object();
      keys.keyBindSprint = new KeyBinding("test.dev1ce.sprint", 0, "test");
      KeyState.claim(physicalSprint, keys.keyBindSprint, true);
      KeyState.claim(sprintOwner, keys.keyBindSprint, false);
      SprintResetModule.sampleWTap(new Object(), keys.keyBindForward, vanilla);
      assert !keys.keyBindSprint.isKeyDown() : "Separate W-tap sample owner released sprint claim";
      KeyState.release(sprintOwner);
      assert keys.keyBindSprint.isKeyDown();
      KeyState.release(physicalSprint);
      KeyState.clearOverrides();
   }

   private static void checkAdaptiveSpacing() {
      AdaptiveSpacing spacing = new AdaptiveSpacing();
      assert spacing.update(2.8, 2.8, 0, .19, 2.8, true, true) == Step.NEUTRAL;
      for (int tick = 0; tick < 8; tick++) {
         Step step = spacing.update(2.50, 2.50, 0, .03, 2.8, false, true);
         assert step != Step.FORWARD : "Stationary opponent caused blind pursuit after three ticks";
         if (step == Step.BACK) spacing.recordBackTap();
         if (tick % 4 == 3) assert step == Step.NEUTRAL : "Retreat was not interrupted for reassessment";
      }
      assert spacing.update(3.0, 3.0, .25, .02, 2.8, false, true) == Step.FORWARD : "Opening gap did not resume pursuit";
      assert spacing.update(2.72, 2.72, -.10, .20, 2.8, false, true) == Step.BACK : "Closing target was forgotten after pursuit resumed";
      // NoStop mode passes configuredTap = false so comfortable spacing keeps forward movement while close follow-ups still S-tap.
      spacing.reset();
      assert spacing.update(2.85, 2.85, 0, .05, 2.8, false, true) == Step.FORWARD : "NoStop adaptive spacing braked at comfortable distance";
      assert !spacing.braking();
      assert spacing.update(2.70, 2.70, -.05, .05, 2.8, false, false) == Step.NEUTRAL : "NoStop adaptive spacing missed close brake";
      assert spacing.update(2.45, 2.45, -.05, .10, 2.8, false, true) == Step.BACK : "NoStop follow-up did not S-tap when too close";
      spacing.reset();
      assert spacing.update(2.5, 2.5, 0, .12, 2.8, true, false) == Step.NEUTRAL;
      assert spacing.update(2.4, 2.4, -.12, .07, 2.8, false, false) == Step.NEUTRAL : "Disabled S-tap pressed backwards";
      assert spacing.update(2.84, 2.84, 0, 0, 2.8, false, false) == Step.NEUTRAL : "Gap hysteresis released too early";
      assert spacing.update(2.90, 2.90, 0, 0, 2.8, false, false) == Step.FORWARD;
      assert spacing.update(2.81, 2.81, 0, 0, 2.8, false, false) == Step.FORWARD : "Quantized gap caused input oscillation";
      spacing.reset();
      assert spacing.update(2.3, 3.5, .05, 0, 2.8, false, true) == Step.FORWARD : "Opponent eye height was ignored";
      assert spacing.update(Double.NaN, 2.5, 0, 0, 2.8, false, true) == Step.FORWARD;
      assert !spacing.braking();
      for (int limit : new int[]{1, 2, 6}) {
         spacing.reset();
         assert spacing.update(2.5, 2.5, 0, 0, 2.8, true, true, limit) == Step.NEUTRAL;
         for (int tick = 0; tick < limit; tick++) {
            assert spacing.update(2.5, 2.5, 0, 0, 2.8, false, true, limit) == Step.BACK;
            spacing.recordBackTap();
         }
         assert spacing.update(2.5, 2.5, 0, 0, 2.8, false, true, limit) == Step.NEUTRAL
            : "Manual S-tap exceeded its selected hold";
      }
   }

}