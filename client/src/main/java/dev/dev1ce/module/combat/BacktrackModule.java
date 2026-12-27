package dev.dev1ce.module.combat;

import dev.dev1ce.client.ClientContext;
import dev.dev1ce.client.event.SemanticEvent;
import dev.dev1ce.client.packet.PacketPipeline;
import dev.dev1ce.client.render.DrawPlan;
import dev.dev1ce.client.render.RenderAccess;
import dev.dev1ce.client.target.RelationshipService;
import dev.dev1ce.inject.ReflectionHelper;
import dev.dev1ce.module.CatalogModule;
import dev.dev1ce.module.ModuleCategory;
import dev.dev1ce.module.catalog.StatusText;
import dev.dev1ce.module.utility.BlinkModule;
import dev.dev1ce.setting.ColorSetting;
import java.lang.reflect.Field;
import net.minecraft.client.entity.EntityOtherPlayerMP;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.network.Packet;
import net.minecraft.network.play.server.S01PacketJoinGame;
import net.minecraft.network.play.server.S06PacketUpdateHealth;
import net.minecraft.network.play.server.S07PacketRespawn;
import net.minecraft.network.play.server.S08PacketPlayerPosLook;
import net.minecraft.network.play.server.S14PacketEntity;
import net.minecraft.network.play.server.S18PacketEntityTeleport;
import net.minecraft.network.play.server.S19PacketEntityStatus;
import net.minecraft.network.play.server.S3EPacketTeams;
import net.minecraft.network.play.server.S40PacketDisconnect;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.util.Vec3;
import net.minecraft.world.World;

/**
 * Delays inbound combat packets cleanly to extend attack windows using Raid0's
 * Normal (combo-gated burst) and Experimental A (sliding delay window) modes,
 * while tracking and interpolating the target's real server position.
 */
public final strictfp class BacktrackModule extends CatalogModule {
   private static final int MODE_NORMAL = 0;
   private static final int MODE_EXPERIMENTAL_A = 1;
   private static final long TARGET_STALE_MS = 1500L;
   private static final long REBIND_COOLDOWN_MS = 50L;
   private static final int MAX_HELD_PACKETS = 1024;
   private static final double FIXED_POINT_SCALE = 1.0D / 32.0D;
   private static final float FADE_IN_FACTOR = 0.25F;
   private static final float FADE_OUT_FACTOR = 0.18F;
   private static final float BOX_FILL_ALPHA = 0.22F;
   private static final float BOX_OUTLINE_ALPHA = 0.4902F;

   private static volatile Field s14EntityIdField;
   private static volatile Field s19EntityIdField;

   public interface Clock {
      long millis();
   }

   private final Object lock = new Object();
   private final Clock clock;
   private final BlinkModule blink;

   private Entity trackedTarget;
   private int trackedEntityId = Integer.MIN_VALUE;
   private boolean targetBound;
   private int lastMode = -1;
   private int comboTargetId = Integer.MIN_VALUE;
   private int hitCount;
   private long lastAttackMs;
   private long windowBindMs;
   private long lastReleaseMs;
   private int lastTrackedSequence = -1;
   private int heldPacketsCount;
   private double serverX;
   private double serverY;
   private double serverZ;
   private double lerpX;
   private double lerpY;
   private double lerpZ;
   private double targetHalfWidth = 0.3D;
   private double targetHeight = 1.8D;
   private float fadeAlpha;
   private boolean hasRenderPos;

   public BacktrackModule() {
      this(null, System::currentTimeMillis);
   }

   public BacktrackModule(BlinkModule blink) {
      this(blink, System::currentTimeMillis);
   }

   public BacktrackModule(BlinkModule blink, Clock clock) {
      super("backtrack", "Backtrack", ModuleCategory.COMBAT);
      this.blink = blink;
      this.clock = clock == null ? System::currentTimeMillis : clock;
   }

   @Override
   public strictfp boolean listens(int type) {
      return type == 0 || type == 2 || type == 6;
   }

   @Override
   protected strictfp void onEnable(ClientContext c) {
      synchronized (this.lock) {
         this.lastMode = -1;
         this.lastTrackedSequence = -1;
         this.resetComboLocked();
         this.releaseWindowLocked(0L, false);
         this.fadeAlpha = 0.0F;
         this.hasRenderPos = false;
      }
   }

   @Override
   protected strictfp void onDisable(ClientContext c) {
      synchronized (this.lock) {
         this.lastTrackedSequence = -1;
         this.resetComboLocked();
         this.releaseWindowLocked(this.clock.millis(), false);
         this.fadeAlpha = 0.0F;
         this.hasRenderPos = false;
      }
      PacketPipeline.pollAll();
   }

   @Override
   public strictfp void onWorldUnload(ClientContext c) {
      synchronized (this.lock) {
         this.lastTrackedSequence = -1;
         this.resetComboLocked();
         this.releaseWindowLocked(this.clock.millis(), false);
         this.fadeAlpha = 0.0F;
         this.hasRenderPos = false;
      }
      PacketPipeline.pollAll();
   }

   /**
    * Records a local player melee attack and binds the target when mode rules pass.
    */
   public strictfp void onPlayerAttack(ClientContext context, Entity target) {
      if (!this.isEnabled() || !isContextReady(context)) {
         return;
      }
      EntityPlayerSP local = context.player();
      World world = context.world();
      if (!(target instanceof EntityPlayer) || target == local || !target.isEntityAlive()
            || target.worldObj != world || !RelationshipService.hostile(target)) {
         return;
      }

      synchronized (this.lock) {
         long now = this.clock.millis();
         int entityId = target.getEntityId();
         if (entityId == this.comboTargetId) {
            this.hitCount++;
         } else {
            this.comboTargetId = entityId;
            this.hitCount = 1;
         }
         this.lastAttackMs = now;

         int mode = this.choice("mode");
         if (mode == MODE_NORMAL) {
            int threshold = Math.max(1, (int)Math.round(this.number("combo_threshold")));
            if (this.hitCount < threshold) {
               return;
            }
         }

         if (now - this.lastReleaseMs < REBIND_COOLDOWN_MS) {
            return;
         }

         if (!this.targetBound || this.trackedEntityId != entityId) {
            this.trackedTarget = target;
            this.trackedEntityId = entityId;
            this.targetBound = true;
            this.windowBindMs = now;
            this.heldPacketsCount = 0;

            Vec3 initial = rawServerPosition(target);
            this.serverX = initial.xCoord;
            this.serverY = initial.yCoord;
            this.serverZ = initial.zCoord;
            this.lerpX = initial.xCoord;
            this.lerpY = initial.yCoord;
            this.lerpZ = initial.zCoord;
            this.hasRenderPos = true;

            AxisAlignedBB bb = target.getEntityBoundingBox();
            if (bb != null) {
               double hw = Math.max(0.1D, (bb.maxX - bb.minX) * 0.5D);
               double h = Math.max(0.2D, bb.maxY - bb.minY);
               this.targetHalfWidth = hw;
               this.targetHeight = h;
            } else {
               this.targetHalfWidth = 0.3D;
               this.targetHeight = 1.8D;
            }
         }
      }
   }

   /**
    * Returns the true tracked server position when holding packets for {@code entity},
    * falling back safely to Minecraft's latest entity fixed-point/interpolated position.
    */
   public strictfp Vec3 serverPosition(Entity entity) {
      if (entity == null) {
         return new Vec3(0.0D, 0.0D, 0.0D);
      }
      synchronized (this.lock) {
         if (this.targetBound && entity.getEntityId() == this.trackedEntityId) {
            return new Vec3(this.serverX, this.serverY, this.serverZ);
         }
      }
      return rawServerPosition(entity);
   }

   @Override
   public strictfp void onEvent(ClientContext c, SemanticEvent e) {
      if (e.type == 2) {
         this.handleInboundPacket(c, e);
      } else if (e.type == 0) {
         this.handleTick(c);
      } else if (e.type == 6) {
         this.handleRender3D(e);
      }
   }

   private strictfp void handleTick(ClientContext c) {
      if (!isContextReady(c)) {
         boolean hadBound;
         synchronized (this.lock) {
            hadBound = this.targetBound;
            this.resetComboLocked();
            this.releaseWindowLocked(this.clock.millis(), false);
         }
         if (hadBound) {
            PacketPipeline.pollAll();
         }
         return;
      }

      boolean releaseNow = false;
      synchronized (this.lock) {
         long now = this.clock.millis();
         int mode = this.choice("mode");
         if (this.lastMode != -1 && this.lastMode != mode) {
            if (this.targetBound) {
               releaseNow = true;
            }
            this.releaseWindowLocked(now, false);
         }
         this.lastMode = mode;

         if (this.comboTargetId != Integer.MIN_VALUE && now - this.lastAttackMs > TARGET_STALE_MS) {
            this.resetComboLocked();
            if (this.targetBound) {
               releaseNow = true;
               this.releaseWindowLocked(now, true);
            }
         }

         if (this.targetBound) {
            World world = c.world();
            Entity target = this.trackedTarget;
            boolean valid = target != null && !target.isDead && target.isEntityAlive()
               && target.worldObj == world && world.getEntityByID(this.trackedEntityId) == target;
            if (!valid) {
               releaseNow = true;
               this.resetComboLocked();
               this.releaseWindowLocked(now, true);
            } else if (mode == MODE_NORMAL && now - this.windowBindMs > clampDelay(this.number("delay"))) {
               releaseNow = true;
               this.releaseWindowLocked(now, true);
            }
         }
      }

      if (releaseNow) {
         PacketPipeline.pollAll();
      }
   }

   private strictfp void handleInboundPacket(ClientContext c, SemanticEvent e) {
      Packet<?> packet = e.packet;
      if (packet == null) {
         return;
      }

      long now = this.clock.millis();
      if (!this.isEnabled() || !isContextReady(c)) {
         synchronized (this.lock) {
            this.resetComboLocked();
            this.releaseWindowLocked(now, false);
         }
         e.dispatchMode = 0;
         return;
      }

      // Never fight Blink when Blink owns inbound packet buffering (preserve e.dispatchMode!).
      if (this.blink != null && this.blink.delaysInbound()) {
         return;
      }

      // Raid0 explicitly excludes S3EPacketTeams from buffering to preserve scoreboard state.
      if (packet instanceof S3EPacketTeams) {
         e.dispatchMode = 3;
         return;
      }

      synchronized (this.lock) {
         int mode = this.choice("mode");
         if (this.lastMode != -1 && this.lastMode != mode) {
            this.releaseWindowLocked(now, true);
            this.lastMode = mode;
            e.dispatchMode = 0;
            return;
         }
         this.lastMode = mode;

         // Safety resets on world switch, setback teleport, disconnect, or local death.
         if (isResetPacket(packet)) {
            this.resetComboLocked();
            this.releaseWindowLocked(now, false);
            e.dispatchMode = 0;
            return;
         }

         // Raid0 Normal mode: Stop On Local Damage flushes immediately on S19(opCode == 2) for local player.
         if (mode == MODE_NORMAL && this.flag("stop_on_local_damage") && packet instanceof S19PacketEntityStatus) {
            S19PacketEntityStatus status = (S19PacketEntityStatus)packet;
            if (status.getOpCode() == 2) {
               EntityPlayerSP local = c.player();
               if (local != null && readS19EntityId(status, c.world()) == local.getEntityId()) {
                  this.resetComboLocked();
                  this.releaseWindowLocked(now, true);
                  e.dispatchMode = 0;
                  return;
               }
            }
         }

         if (!this.targetBound) {
            e.dispatchMode = 0;
            return;
         }

         Entity target = this.trackedTarget;
         if (target == null || target.isDead || !target.isEntityAlive() || target.worldObj != c.world()
               || now - this.lastAttackMs > TARGET_STALE_MS) {
            this.resetComboLocked();
            this.releaseWindowLocked(now, true);
            e.dispatchMode = 0;
            return;
         }

         // Target damage confirmation passes straight through without dropping the held queue.
         if (packet instanceof S19PacketEntityStatus) {
            S19PacketEntityStatus status = (S19PacketEntityStatus)packet;
            if (status.getOpCode() == 2 && readS19EntityId(status, c.world()) == this.trackedEntityId) {
               e.dispatchMode = 3;
               return;
            }
         }

         // Update server position strictly once on first packet arrival (never on 4ms poll re-checks).
         if (e.packetAgeMillis == 0L && e.packetSequence > this.lastTrackedSequence) {
            this.lastTrackedSequence = e.packetSequence;
            float lerpFactor = clampLerp(this.number("lerp_divisor"));
            if (packet instanceof S18PacketEntityTeleport) {
               S18PacketEntityTeleport s18 = (S18PacketEntityTeleport)packet;
               if (s18.getEntityId() == this.trackedEntityId) {
                  this.serverX = s18.getX() * FIXED_POINT_SCALE;
                  this.serverY = s18.getY() * FIXED_POINT_SCALE;
                  this.serverZ = s18.getZ() * FIXED_POINT_SCALE;
                  this.stepLerpLocked(lerpFactor);
               }
            } else if (packet instanceof S14PacketEntity) {
               S14PacketEntity s14 = (S14PacketEntity)packet;
               if (readS14EntityId(s14, c.world()) == this.trackedEntityId) {
                  this.serverX += s14.func_149062_c() * FIXED_POINT_SCALE;
                  this.serverY += s14.func_149061_d() * FIXED_POINT_SCALE;
                  this.serverZ += s14.func_149064_e() * FIXED_POINT_SCALE;
                  this.stepLerpLocked(lerpFactor);
               }
            }
         }

         long delayMs = clampDelay(this.number("delay"));
         if (mode == MODE_NORMAL) {
            int threshold = Math.max(1, (int)Math.round(this.number("combo_threshold")));
            if (this.hitCount < threshold || now - this.windowBindMs > delayMs
                  || e.packetAgeMillis >= delayMs || (e.packetAgeMillis == 0L && this.heldPacketsCount >= MAX_HELD_PACKETS)) {
               this.releaseWindowLocked(now, true);
               e.dispatchMode = 0;
            } else {
               if (e.packetAgeMillis == 0L) {
                  this.heldPacketsCount++;
               }
               e.dispatchMode = 1;
            }
         } else {
            // Experimental A: rolling sliding-window delay where aged packets drain from head.
            if (e.packetAgeMillis >= delayMs) {
               if (this.heldPacketsCount > 0) {
                  this.heldPacketsCount--;
               }
               e.dispatchMode = 0;
            } else if (e.packetAgeMillis == 0L && this.heldPacketsCount >= MAX_HELD_PACKETS) {
               this.releaseWindowLocked(now, true);
               e.dispatchMode = 0;
            } else {
               if (e.packetAgeMillis == 0L) {
                  this.heldPacketsCount++;
               }
               e.dispatchMode = 1;
            }
         }
      }
   }

   private strictfp void handleRender3D(SemanticEvent e) {
      double lx;
      double ly;
      double lz;
      double hw;
      double h;
      float alpha;
      synchronized (this.lock) {
         float targetAlpha = this.targetBound ? 1.0F : 0.0F;
         float fadeStep = this.targetBound ? FADE_IN_FACTOR : FADE_OUT_FACTOR;
         this.fadeAlpha += (targetAlpha - this.fadeAlpha) * fadeStep;
         if (!this.flag("render_server_record")) {
            this.fadeAlpha = 0.0F;
            return;
         }
         if (this.targetBound && this.hasRenderPos) {
            this.stepLerpLocked(clampLerp(this.number("lerp_divisor")));
         }
         if (!this.hasRenderPos || this.fadeAlpha <= 0.005F) {
            if (!this.targetBound && this.fadeAlpha <= 0.005F) {
               this.fadeAlpha = 0.0F;
            }
            return;
         }
         lx = this.lerpX;
         ly = this.lerpY;
         lz = this.lerpZ;
         hw = this.targetHalfWidth;
         h = this.targetHeight;
         alpha = Math.min(1.0F, Math.max(0.0F, this.fadeAlpha));
      }

      DrawPlan plan = this.buildServerBoxPlan(e, lx, ly, lz, hw, h, alpha);
      RenderAccess.submit(e, plan);
   }

   public strictfp DrawPlan buildServerBoxPlan(SemanticEvent e, double x, double y, double z, double halfWidth, double height, float alpha) {
      float halfW = (float)halfWidth;
      float halfH = (float)(height * 0.5D);
      ColorSetting.Value background = this.color("box_background");
      ColorSetting.Value outlines = this.color("box_outlines");
      return new DrawPlan()
         .lineWidth(1.5F)
         .push()
         .translate((float)(x - e.cameraX), (float)(y - e.cameraY + halfH), (float)(z - e.cameraZ))
         .scale(halfW, halfH, halfW)
         .color(background, BOX_FILL_ALPHA * alpha)
         .graphics(168960)
         .color(outlines, BOX_OUTLINE_ALPHA * alpha)
         .graphics(169008)
         .pop();
   }

   private void stepLerpLocked(float factor) {
      this.lerpX += (this.serverX - this.lerpX) * factor;
      this.lerpY += (this.serverY - this.lerpY) * factor;
      this.lerpZ += (this.serverZ - this.lerpZ) * factor;
   }

   private void releaseWindowLocked(long now, boolean setCooldown) {
      this.targetBound = false;
      this.trackedTarget = null;
      this.trackedEntityId = Integer.MIN_VALUE;
      this.heldPacketsCount = 0;
      if (setCooldown) {
         this.lastReleaseMs = now;
      }
   }

   private void resetComboLocked() {
      this.comboTargetId = Integer.MIN_VALUE;
      this.hitCount = 0;
      this.lastAttackMs = 0L;
   }

   private static boolean isContextReady(ClientContext c) {
      return c != null && c.minecraft() != null && c.ready();
   }

   private static boolean isResetPacket(Packet<?> packet) {
      if (packet instanceof S01PacketJoinGame
            || packet instanceof S07PacketRespawn
            || packet instanceof S08PacketPlayerPosLook
            || packet instanceof S40PacketDisconnect) {
         return true;
      }
      return packet instanceof S06PacketUpdateHealth && ((S06PacketUpdateHealth)packet).getHealth() <= 0.0F;
   }

   private static Vec3 rawServerPosition(Entity entity) {
      if (entity instanceof EntityOtherPlayerMP
            && (entity.serverPosX != 0 || entity.serverPosY != 0 || entity.serverPosZ != 0)) {
         return new Vec3(
            entity.serverPosX * FIXED_POINT_SCALE,
            entity.serverPosY * FIXED_POINT_SCALE,
            entity.serverPosZ * FIXED_POINT_SCALE
         );
      }
      return new Vec3(entity.posX, entity.posY, entity.posZ);
   }

   private static long clampDelay(float ms) {
      return Math.max(10L, Math.min(1500L, Math.round(ms)));
   }

   private static float clampLerp(float factor) {
      return Math.max(0.01F, Math.min(1.0F, factor));
   }

   private static int readS14EntityId(S14PacketEntity packet, World world) {
      Field f = s14EntityIdField;
      if (f == null) {
         f = ReflectionHelper.findField(S14PacketEntity.class, "entityId", "field_149074_a");
         s14EntityIdField = f;
      }
      try {
         return f.getInt(packet);
      } catch (IllegalAccessException ex) {
         Entity resolved = world == null ? null : packet.getEntity(world);
         return resolved == null ? Integer.MIN_VALUE : resolved.getEntityId();
      }
   }

   private static int readS19EntityId(S19PacketEntityStatus packet, World world) {
      Field f = s19EntityIdField;
      if (f == null) {
         f = ReflectionHelper.findField(S19PacketEntityStatus.class, "entityId", "field_149164_a");
         s19EntityIdField = f;
      }
      try {
         return f.getInt(packet);
      } catch (IllegalAccessException ex) {
         Entity resolved = world == null ? null : packet.getEntity(world);
         return resolved == null ? Integer.MIN_VALUE : resolved.getEntityId();
      }
   }

   @Override
   public strictfp String statusText() {
      if (!this.findSetting("mode").isConfigured()) {
         return null;
      }
      return StatusText.label(this.getName(), this.choice("mode"));
   }
}
