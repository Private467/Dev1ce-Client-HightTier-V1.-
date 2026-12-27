package dev.dev1ce.client.hook;

import dev.dev1ce.client.MinecraftFields;
import dev.dev1ce.client.event.SemanticEvent;
import dev.dev1ce.client.inventory.InvWalkControllerInputAdapter;
import dev.dev1ce.client.input.KeyState;
import dev.dev1ce.client.packet.NetworkSendAdapter;
import dev.dev1ce.client.packet.PacketPipeline;
import dev.dev1ce.client.placement.PlacementSelection;
import dev.dev1ce.client.render.hook.RenderHooks;
import dev.dev1ce.client.render.hook.StreamOverlay;
import dev.dev1ce.client.rotation.RotationService;
import dev.dev1ce.client.target.TargetCombatStatus;
import dev.dev1ce.client.target.RelationshipService;
import dev.dev1ce.module.utility.TeamsModule;
import dev.dev1ce.module.utility.StrafeHelperModule;
import dev.dev1ce.module.Module;
import dev.dev1ce.module.ModuleManager;
import dev.dev1ce.module.combat.SprintResetModule;
import dev.dev1ce.module.combat.HitSelectModule;
import dev.dev1ce.module.combat.VelocityModule;
import dev.dev1ce.module.combat.AutoBlockModule;
import dev.dev1ce.module.combat.AutoClickerModule;
import dev.dev1ce.module.combat.BacktrackModule;
import dev.dev1ce.module.render.NoHurtCamModule;
import dev.dev1ce.module.render.HitParticlesModule;
import dev.dev1ce.module.render.ComboCounterModule;
import dev.dev1ce.module.world.FastPlaceModule;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.client.network.NetHandlerPlayClient;
import net.minecraft.client.settings.KeyBinding;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.network.NetworkManager;
import net.minecraft.network.Packet;
import net.minecraft.network.play.server.S19PacketEntityStatus;
import net.minecraft.util.MovementInput;
import net.minecraft.util.MovingObjectPosition;
import net.minecraft.world.World;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;

public final class GameHooks {
   private static ModuleManager modules;
   private static SprintResetModule sprintReset;
   private static VelocityModule velocity;
   private static HitSelectModule hitSelect;
   private static FastPlaceModule fastPlace;
   private static AutoBlockModule autoBlock;
   private static AutoClickerModule autoClicker;
   private static BacktrackModule backtrack;
   private static HitParticlesModule hitParticles;
   private static ComboCounterModule comboCounter;
   private static StrafeHelperModule strafeHelper;
   private static double previousDisplaySeconds;
   private static final TargetCombatStatus combat = new TargetCombatStatus();
   private static boolean uiDrawn;
   private static boolean baseSwing;

   private GameHooks() {
   }

   public static void install(ModuleManager manager) {
      modules = manager;
      Module module = manager == null ? null : manager.find("sprintreset");
      sprintReset = module instanceof SprintResetModule ? (SprintResetModule)module : null;
      module = manager == null ? null : manager.find("velocity");
      velocity = module instanceof VelocityModule ? (VelocityModule)module : null;
      module = manager == null ? null : manager.find("hitselect");
      hitSelect = module instanceof HitSelectModule ? (HitSelectModule)module : null;
      module = manager == null ? null : manager.find("fastplace");
      fastPlace = module instanceof FastPlaceModule ? (FastPlaceModule)module : null;
      module = manager == null ? null : manager.find("backtrack");
      backtrack = module instanceof BacktrackModule ? (BacktrackModule)module : null;
      module = manager == null ? null : manager.find("autoblock");
      autoBlock = module instanceof AutoBlockModule ? (AutoBlockModule)module : null;
      module = manager == null ? null : manager.find("autoclicker");
      autoClicker = module instanceof AutoClickerModule ? (AutoClickerModule)module : null;
      module = manager == null ? null : manager.find("hitparticles");
      hitParticles = module instanceof HitParticlesModule ? (HitParticlesModule)module : null;
      module = manager == null ? null : manager.find("combocounter");
      comboCounter = module instanceof ComboCounterModule ? (ComboCounterModule)module : null;
      module = manager == null ? null : manager.find("strafehelper");
      strafeHelper = module instanceof StrafeHelperModule ? (StrafeHelperModule)module : null;
      Module teamModule = manager == null ? null : manager.find("teams");
      TeamsModule teams = teamModule instanceof TeamsModule ? (TeamsModule)teamModule : null;
      RelationshipService.setTeamResolver(teams == null ? null : entity -> teams.isTeammate(manager.context(), entity));
      RenderHooks.install(manager);
   }

   public static boolean autoBlockOwnsUse() {
      return autoBlock != null && autoBlock.isEnabled() && autoBlock.ownsBlock(modules.context());
   }

   public static boolean velocityPending() {
      return velocity != null && velocity.isEnabled() && velocity.hasPendingJump();
   }

   public static boolean autoBlockBlocksAttack() {
      return autoBlock != null && autoBlock.isEnabled() && autoBlock.blocksAutoClicker(modules.context());
   }

   public static boolean requestAutoBlockRelease(EntityPlayerSP player) {
      return autoBlock != null && autoBlock.isEnabled() && local(player)
         && autoBlock.requestReleaseForAttack(modules.context());
   }

   public static boolean checkItemUseBeforeAttack(EntityPlayerSP player) {
      if (autoBlock != null && autoBlock.isEnabled() && local(player)
            && autoBlock.blocksAttackThisTick(modules.context())) {
         return true;
      }
      return player.isUsingItem();
   }

   public static void beforePlayerAttack(EntityPlayer player, Entity target) {
      boolean reset = sprintReset != null && sprintReset.isEnabled();
      boolean track = backtrack != null && backtrack.isEnabled();
      boolean particles = hitParticles != null && hitParticles.isEnabled();
      boolean combo = comboCounter != null && comboCounter.isEnabled();
      boolean block = autoBlock != null && autoBlock.isEnabled();
      if ((!reset && !track && !particles && !combo && !block) || !local(player)) return;
      if (block) autoBlock.onAttack(modules.context(), target);
      if (reset) sprintReset.onPlayerAttack(modules.context(), target);
      if (track) backtrack.onPlayerAttack(modules.context(), target);
      if (particles) hitParticles.onPlayerAttack(modules.context(), target);
      if (combo) comboCounter.onAttack(modules.context(), target);
   }

   public static void afterKnockback(NetHandlerPlayClient handler, Packet<?> packet) {
      if (velocity != null && velocity.isEnabled() && modules.context().minecraft().getNetHandler() == handler) {
         velocity.afterKnockback(modules.context(), packet);
         if (velocityPending() && autoBlock != null && autoBlock.isEnabled()) {
            autoBlock.yieldToVelocity(modules.context());
         }
      }
   }

   public static void afterEntityStatus(NetHandlerPlayClient handler, S19PacketEntityStatus packet) {
      if (modules == null || packet.getOpCode() != 2 || modules.context().minecraft().getNetHandler() != handler
            || !modules.context().ready()) return;
      boolean resetEnabled = sprintReset != null && sprintReset.isEnabled();
      boolean counterEnabled = hitSelect != null && hitSelect.isEnabled();
      boolean comboEnabled = comboCounter != null && comboCounter.isEnabled();
      boolean block = autoBlock != null && autoBlock.isEnabled();
      if (!resetEnabled && !counterEnabled && !comboEnabled && !block) return;
      Entity entity = packet.getEntity(modules.context().world());
      if (entity == null) return;
      if (block) autoBlock.onDamage(modules.context(), entity);
      if (resetEnabled) sprintReset.onDamage(modules.context(), entity);
      if (comboEnabled) comboCounter.onDamage(modules.context(), entity);
      if (entity == modules.context().player() && counterEnabled) {
         hitSelect.onDamage(modules.context());
      }
   }

   public static void updateJumpInput(MovementInput input) {
      if (sprintReset == null || !sprintReset.isEnabled() || !sprintReset.updateWTapInput(modules.context(), input)) {
         input.updatePlayerMoveState();
      }
      if (velocity != null && velocity.isEnabled()) {
         if (velocity.hasPendingJump() && autoBlock != null && autoBlock.isEnabled()) {
            autoBlock.yieldToVelocity(modules.context());
         }
         velocity.applyJump(modules.context(), input);
      }
      if (strafeHelper != null && strafeHelper.isEnabled()) strafeHelper.apply(modules.context(), input);
      if (autoClicker != null && autoClicker.isEnabled() && modules.context().ready()
            && input == modules.context().player().movementInput) {
         autoClicker.applyTriggerSprintDrop(modules.context());
      }
   }

   public static void strafeKey(int code, boolean down, boolean repeat) {
      if (strafeHelper != null && strafeHelper.isEnabled()) strafeHelper.key(modules.context(), code, down, repeat);
   }

   public static void afterPositionCorrection(NetHandlerPlayClient handler) {
      if (modules != null && modules.context().minecraft().getNetHandler() == handler) {
         modules.dispatch(new SemanticEvent(SemanticEvent.INPUT_RESET));
      }
   }

   private static boolean local(Entity entity) {
      return modules != null && entity == Minecraft.getMinecraft().thePlayer;
   }

   public static boolean mouseAngles(Entity entity, float yaw, float pitch) {
      return local(entity) && RotationService.mouseAngles(entity, modules.context(), yaw, pitch);
   }

   public static void beginMovement() {
      if (modules != null) {
         RotationService.beginMovement(modules.context());
      }
   }

   public static void endMovement() {
      if (modules != null) {
         RotationService.endMovement(modules.context());
      }
   }

   public static void updateMovement(MovementInput input) {
      beginMovement();

      try {
         input.updatePlayerMoveState();
      } finally {
         endMovement();
      }
   }

   public static void beginCamera() {
      if (modules != null) {
         RotationService.beginCamera(modules.context());
      }
   }

   public static void endCamera() {
      RotationService.endCamera();
   }

   public static void endRender() {
      RotationService.endRender();
   }

   public static void beginRenderInfo() {
      if (modules != null) {
         RotationService.beginRenderInfo(modules.context());
      }
   }

   public static void endRenderInfo() {
      RotationService.endRenderInfo();
   }

   public static float renderViewPitch(float vanilla) {
      return RotationService.renderViewPitch(vanilla);
   }

   public static float renderViewYaw(float vanilla) {
      return RotationService.renderViewYaw(vanilla);
   }

   public static void beginTick() {
      if (modules != null) {
         combat.select(modules.context(), modules);
      } else {
         combat.reset();
      }
   }

   public static EntityPlayer target() {
      return combat.target();
   }

   public static double targetDistanceSquared() {
      return combat.distanceSquared();
   }

   public static void beforeEntities(World world) {
      if (modules != null && world == modules.context().world()) {
         modules.dispatch(new SemanticEvent(16));
         beginMovement();
         modules.dispatch(new SemanticEvent(17));
      }
   }

   public static void afterEntities(World world) {
      if (modules != null && world == modules.context().world()) {
         modules.dispatch(new SemanticEvent(18));
         if (!modules.context().ready()) {
            endMovement();
         } else {
            SemanticEvent event = new SemanticEvent(13);
            event.active = false;
            event.yaw = RotationService.storedRotationValid() ? RotationService.cameraYaw() : modules.context().player().rotationYaw;
            event.pitch = RotationService.storedRotationValid() ? RotationService.cameraPitch() : modules.context().player().rotationPitch;
            modules.dispatch(event);
            RotationService.finishFrame(modules.context(), event);
            RotationService.applyPending(modules.context(), true);
         }
      }
   }

   public static void abortEntities(World world) {
      if (modules != null && world == modules.context().world()) {
         endMovement();
      }
   }

   public static SemanticEvent beforeMoveFlying(Entity player, float sideways, float forward, float friction) {
      SemanticEvent event = new SemanticEvent(21);
      event.sideways = sideways;
      event.forward = forward;
      event.factor = friction;
      if (!local(player)) {
         return event;
      } else {
         event.jump = MinecraftFields.jumpTicks((EntityPlayerSP)player) > 0 && modules.context().minecraft().gameSettings.keyBindJump.isKeyDown();
         modules.dispatch(event);
         return event;
      }
   }

   public static void afterMoveFlying(Entity player, SemanticEvent before) {
      if (local(player)) {
         SemanticEvent event = new SemanticEvent(22);
         event.sideways = before.sideways;
         event.forward = before.forward;
         event.factor = before.factor;
         event.jump = before.jump;
         modules.dispatch(event);
      }
   }

   public static void beginRay(float partialTicks) {
      if (modules != null && modules.context().ready()) {
         RotationService.beginFrame(modules.context(), 0.0, partialTicks);
         beginTick();
         modules.dispatch(new SemanticEvent(0));
         if (modules.context().minecraft().inGameHasFocus) {
            PlacementSelection.frameReset();
         }
      }
   }

   public static void afterFrameRender() {
      if (modules != null) {
         uiDrawn = true;
         RenderHooks.beforeDisplay();
      }
   }

   public static strictfp void beforeDisplay() {
      if (modules != null) {
         if (!uiDrawn) {
            RenderHooks.beforeDisplay();
         }

         uiDrawn = false;
         Minecraft game = modules.context().minecraft();
         StreamOverlay.endFrame(RenderHooks.overlaysAllowed(game));
         modules.applyPendingChanges();
         beforeDisplay((double)System.nanoTime() / 1.0E9);
      }
   }

   private static strictfp void beforeDisplay(double now) {
      if (previousDisplaySeconds == 0.0) {
         previousDisplaySeconds = now;
      }

      if (!modules.context().ready()) {
         previousDisplaySeconds = now;
      } else {
         RotationService.beforeDisplay(modules.context());
         double elapsed = now - previousDisplaySeconds;
         if (!(0.002 > elapsed)) {
            SemanticEvent frame = new SemanticEvent(1);
            frame.elapsedSeconds = elapsed;
            frame.timerRenderPartialTicks = MinecraftFields.timer(modules.context().minecraft()).renderPartialTicks;
            modules.dispatch(frame);
            RotationService.applyPending(modules.context(), false);
            previousDisplaySeconds = now;
            RotationService.afterDisplay(modules.context());
         }
      }
   }

   public static boolean beforeInteraction(boolean use) {
      if (modules == null) {
         return false;
      } else {
         if (use) {
            if (autoBlock != null && autoBlock.isEnabled() && autoBlock.blocksUse(modules.context())) return true;
            if (fastPlace != null && fastPlace.isEnabled() && fastPlace.blocksUse(modules.context())) return true;
         } else {
            if (RelationshipService.friendlyCrosshair(modules.context())) return true;
            combat.prepare(modules.context());
         }

         SemanticEvent event = combat.event(14, use);
         modules.dispatch(event);
         if (use) {
            PlacementSelection.capture(modules.context());
         }

         if (!event.cancelled) {
            dev.dev1ce.client.input.InputActivity.click(use);
         }

         return event.cancelled;
      }
   }

   public static boolean nextUsePress(KeyBinding key) {
      boolean queued = key.isPressed();
      if (autoBlock != null && autoBlock.isEnabled() && autoBlock.suppressUsePress(modules.context(), key)) {
         return false;
      }
      return fastPlace != null && fastPlace.isEnabled() ? fastPlace.nextUsePress(modules.context(), queued) : queued;
   }

   public static MovingObjectPosition placementTarget(MovingObjectPosition original) {
      return fastPlace != null && fastPlace.isEnabled() ? fastPlace.beginPlacement(modules.context(), original) : original;
   }

   public static void afterInteraction(boolean use) {
      if (modules != null) {
         if (use && fastPlace != null && fastPlace.isEnabled()) {
            fastPlace.finishPlacement(modules.context());
         }
         modules.dispatch(combat.event(15, use));
         if (use) {
            PlacementSelection.consume(modules.context());
         }
      }
   }

   public static void baseSwing(EntityPlayerSP player) {
      baseSwing = true;

      try {
         player.swingItem();
      } finally {
         baseSwing = false;
      }
   }

   public static boolean baseSwingOnly() {
      return baseSwing;
   }

   public static void clear() {
      KeyState.clearOverrides();
      combat.clear();
      previousDisplaySeconds = 0.0;
      try {
         RenderHooks.clear();
      } finally {
         try {
            PlacementSelection.reset();
         } finally {
            try {
               RotationService.reset(null);
            } finally {
               PacketPipeline.releaseAll(false);
            }
         }
      }
   }

   public static void shutdown() {
      Minecraft mc = Minecraft.getMinecraft();
      if (mc != null && !mc.isCallingFromMinecraftThread()) {
         try {
            mc.addScheduledTask(GameHooks::shutdownDirect).get(3L, TimeUnit.SECONDS);
            return;
         } catch (ExecutionException failure) {
            Throwable cause = failure.getCause();
            throw cause instanceof RuntimeException ? (RuntimeException)cause : new RuntimeException(cause);
         } catch (Throwable ignored) {
         }
      }
      shutdownDirect();
   }

   private static void shutdownDirect() {
      try {
         if (modules != null) {
            modules.shutdown();
         }
      } finally {
         PacketPipeline.releaseAll(true);
      }
   }

   public static boolean beforeSend(NetworkManager receiver, Packet<?> packet) {
      if (!NetworkSendAdapter.consumeDirect(receiver, packet) && modules != null) {
         SemanticEvent event = new SemanticEvent(23);
         event.receiver = receiver;
         event.packet = packet;
         modules.dispatch(event);
         return event.cancelled;
      } else {
         return false;
      }
   }

   public static void updateController() {
      if (modules != null) {
         SemanticEvent event = new SemanticEvent(25);
         modules.dispatch(event);
         if (event.cancelled) {
            InvWalkControllerInputAdapter.drain();
         }
      }
   }

   public static void preRender() {
      if (modules != null) {
         RotationService.prepareMouse(modules.context());
         Module module = modules.find("No Hurt Cam");
         if (module != null && module.isEnabled()) {
            ((NoHurtCamModule)module).applyPreRender(modules.context());
         }
      }
   }
}
