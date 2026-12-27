package dev.dev1ce;

import dev.dev1ce.client.ClientContext;
import dev.dev1ce.client.event.SemanticEvent;
import dev.dev1ce.client.gui.settings.ModuleSettingsLayout;
import dev.dev1ce.client.packet.PacketPipeline;
import dev.dev1ce.client.render.DrawPlan;
import dev.dev1ce.config.InitialSettings;
import dev.dev1ce.module.Module;
import dev.dev1ce.module.ModuleManager;
import dev.dev1ce.module.combat.BacktrackModule;
import dev.dev1ce.module.utility.BlinkModule;
import dev.dev1ce.setting.ChoiceSetting;
import dev.dev1ce.setting.ColorSetting;
import dev.dev1ce.setting.NumberSetting;
import io.netty.channel.embedded.EmbeddedChannel;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.concurrent.atomic.AtomicLong;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.EntityOtherPlayerMP;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.client.multiplayer.WorldClient;
import net.minecraft.entity.Entity;
import net.minecraft.network.Packet;
import net.minecraft.network.play.server.S00PacketKeepAlive;
import net.minecraft.network.play.server.S08PacketPlayerPosLook;
import net.minecraft.network.play.server.S14PacketEntity;
import net.minecraft.network.play.server.S18PacketEntityTeleport;
import net.minecraft.network.play.server.S19PacketEntityStatus;
import net.minecraft.network.play.server.S3EPacketTeams;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.util.Vec3;

final class BacktrackCheck {
   private BacktrackCheck() {
   }

   static void run(ModuleManager catalogManager) throws Exception {
      Module catalogBacktrack = catalogManager.find("backtrack");
      assert catalogBacktrack != null : "Backtrack module missing from CoreModules";
      assert !catalogBacktrack.isEnabled() : "Backtrack must start disabled";
      assert catalogBacktrack.findSetting("mode").format().equals("Normal");
      assert ((NumberSetting)catalogBacktrack.findSetting("delay")).intValue() == 50;
      assert ((NumberSetting)catalogBacktrack.findSetting("combo_threshold")).intValue() == 2;
      assert Boolean.TRUE.equals(catalogBacktrack.findSetting("stop_on_local_damage").get());
      assert Math.abs(((NumberSetting)catalogBacktrack.findSetting("lerp_divisor")).get().floatValue() - 0.01F) < 1e-4F;
      assert Boolean.TRUE.equals(catalogBacktrack.findSetting("render_server_record").get());
      assert catalogBacktrack.statusText().equals("Normal");

      assert ModuleSettingsLayout.controls(catalogBacktrack).stream()
         .anyMatch(c -> c.setting == catalogBacktrack.findSetting("combo_threshold"));
      assert ModuleSettingsLayout.controls(catalogBacktrack).stream()
         .anyMatch(c -> c.setting == catalogBacktrack.findSetting("box_background"));

      catalogBacktrack.findSetting("render_server_record").parseAndSet("false");
      assert ModuleSettingsLayout.controls(catalogBacktrack).stream()
         .noneMatch(c -> c.setting == catalogBacktrack.findSetting("box_background"));
      catalogBacktrack.findSetting("render_server_record").restoreSaved();

      catalogBacktrack.findSetting("mode").parseAndSet("Experimental A");
      assert catalogBacktrack.statusText().equals("Experimental A");
      assert ModuleSettingsLayout.controls(catalogBacktrack).stream()
         .noneMatch(c -> c.setting == catalogBacktrack.findSetting("combo_threshold"));
      assert ModuleSettingsLayout.controls(catalogBacktrack).stream()
         .noneMatch(c -> c.setting == catalogBacktrack.findSetting("stop_on_local_damage"));
      assert ModuleSettingsLayout.controls(catalogBacktrack).stream()
         .anyMatch(c -> c.setting == catalogBacktrack.findSetting("delay"));
      catalogBacktrack.findSetting("mode").restoreSaved();

      testPacketBehavior();
   }

   private static void testPacketBehavior() throws Exception {
      Minecraft mc = allocate(Minecraft.class);
      TestWorld world = allocate(TestWorld.class);
      EntityPlayerSP local = allocate(EntityPlayerSP.class);
      EntityOtherPlayerMP enemy = allocate(EntityOtherPlayerMP.class);

      local.setEntityId(1);
      local.worldObj = world;
      setAlive(local, 20.0F);
      enemy.setEntityId(42);
      enemy.worldObj = world;
      setAlive(enemy, 20.0F);
      enemy.posX = 10.0D;
      enemy.posY = 64.0D;
      enemy.posZ = 20.0D;
      enemy.serverPosX = 320;
      enemy.serverPosY = 2048;
      enemy.serverPosZ = 640;
      setBoundingBox(enemy, new AxisAlignedBB(9.7D, 64.0D, 19.7D, 10.3D, 65.8D, 20.3D));
      world.tracked = enemy;

      mc.thePlayer = local;
      mc.theWorld = world;

      AtomicLong clockMs = new AtomicLong(1000L);
      ClientContext context = new ClientContext(mc);
      ModuleManager manager = new ModuleManager(context);
      BlinkModule blink = new BlinkModule(manager);
      BacktrackModule backtrack = new BacktrackModule(blink, clockMs::get);
      manager.register(blink);
      manager.register(backtrack);
      InitialSettings.applyMissing(manager);

      manager.setEnabled(backtrack, true, false);
      manager.applyPendingChanges();
      assert backtrack.isEnabled();

      EmbeddedChannel channel = new EmbeddedChannel(new PacketPipeline(clockMs::get, (packet, outbound, age, seq) -> {
         if (outbound || !(packet instanceof Packet)) {
            return 0;
         }
         SemanticEvent event = new SemanticEvent(2);
         event.packet = (Packet<?>)packet;
         event.packetAgeMillis = age;
         event.packetSequence = seq;
         manager.dispatch(event);
         return event.dispatchMode;
      }));

      // Hit 1 < Combo Threshold (2): must not bind or delay packets.
      backtrack.onPlayerAttack(context, enemy);
      S14PacketEntity.S15PacketEntityRelMove moveBeforeBind = new S14PacketEntity.S15PacketEntityRelMove(42, (byte)32, (byte)0, (byte)0, true);
      channel.writeInbound(moveBeforeBind);
      assert channel.readInbound() == moveBeforeBind : "Hit 1 held packets despite Combo Threshold = 2";

      // Hit 2 reaches Combo Threshold (2): binds and starts Normal burst window (50ms).
      clockMs.set(1100L);
      backtrack.onPlayerAttack(context, enemy);
      S14PacketEntity.S15PacketEntityRelMove move1 = new S14PacketEntity.S15PacketEntityRelMove(42, (byte)32, (byte)0, (byte)0, true); // +1.0 X -> 11.0
      channel.writeInbound(move1);
      assert channel.readInbound() == null : "Hit 2 failed to hold S14 in Normal mode";

      Vec3 srv = backtrack.serverPosition(enemy);
      assert Math.abs(srv.xCoord - 11.0D) < 1e-6D : "S14 delta was not applied to serverPosition: " + srv.xCoord;

      // S3EPacketTeams must bypass the queue immediately even while packets are held.
      S3EPacketTeams teamPkt = new S3EPacketTeams();
      channel.writeInbound(teamPkt);
      assert channel.readInbound() == teamPkt : "S3EPacketTeams did not bypass held queue";

      // Target damage S19(opCode=2) must also pass immediately without dropping held packets.
      S19PacketEntityStatus targetHurt = allocate(S19PacketEntityStatus.class);
      setField(S19PacketEntityStatus.class, targetHurt, "entityId", "field_149164_a", 42);
      setField(S19PacketEntityStatus.class, targetHurt, "logicOpcode", "field_149163_b", (byte)2);
      channel.writeInbound(targetHurt);
      assert channel.readInbound() == targetHurt : "Target hurt S19 was held instead of passing immediately";

      // Trigger poll() at +20ms: S14 delta must NOT be re-applied on poll!
      clockMs.set(1120L);
      channel.pipeline().get(PacketPipeline.class).run();
      assert channel.readInbound() == null;
      assert Math.abs(backtrack.serverPosition(enemy).xCoord - 11.0D) < 1e-6D : "Poll double-applied S14 delta";

      // Stop On Local Damage: local player S19(opCode=2) flushes held queue immediately and sets 50ms cooldown.
      S19PacketEntityStatus localHurt = allocate(S19PacketEntityStatus.class);
      setField(S19PacketEntityStatus.class, localHurt, "entityId", "field_149164_a", 1);
      setField(S19PacketEntityStatus.class, localHurt, "logicOpcode", "field_149163_b", (byte)2);
      channel.writeInbound(localHurt);
      assert channel.readInbound() == move1 : "Stop On Local Damage did not release move1";
      assert channel.readInbound() == localHurt : "Stop On Local Damage did not deliver localHurt after move1";

      // Rebind cooldown: within 50ms of release must not rebind yet.
      clockMs.set(1150L);
      backtrack.onPlayerAttack(context, enemy);
      S00PacketKeepAlive keepWithinCd = new S00PacketKeepAlive(1);
      channel.writeInbound(keepWithinCd);
      assert channel.readInbound() == keepWithinCd : "Rebound within 50ms post-release cooldown";

      // Past 50ms cooldown: rebinds and honors Delay expiry.
      clockMs.set(1200L);
      backtrack.onPlayerAttack(context, enemy);
      S00PacketKeepAlive heldNormal = new S00PacketKeepAlive(2);
      channel.writeInbound(heldNormal);
      assert channel.readInbound() == null;
      clockMs.set(1251L);
      manager.dispatch(new SemanticEvent(0));
      channel.pipeline().get(PacketPipeline.class).run();
      assert channel.readInbound() == heldNormal : "Normal window did not release after Delay elapsed";

      // Switch to Experimental A: binds on 1st hit with sliding window delay (100ms).
      backtrack.findSetting("mode").parseAndSet("Experimental A");
      backtrack.findSetting("delay").parseAndSet("100");
      backtrack.findSetting("lerp_divisor").parseAndSet("0.5");

      clockMs.set(3000L); // Past 1500ms stale threshold so previous hit count resets cleanly.
      manager.dispatch(new SemanticEvent(0));
      backtrack.onPlayerAttack(context, enemy);

      S18PacketEntityTeleport s18 = new S18PacketEntityTeleport(42, 640, 2048, 960, (byte)0, (byte)0, false); // x=20,y=64,z=30
      channel.writeInbound(s18);
      assert channel.readInbound() == null : "Experimental A did not hold S18";
      Vec3 expSrv = backtrack.serverPosition(enemy);
      assert Math.abs(expSrv.xCoord - 20.0D) < 1e-6D && Math.abs(expSrv.zCoord - 30.0D) < 1e-6D;

      clockMs.set(3060L);
      S00PacketKeepAlive secondExp = new S00PacketKeepAlive(3);
      channel.writeInbound(secondExp);
      channel.pipeline().get(PacketPipeline.class).run();
      assert channel.readInbound() == null : "Experimental A released before 100ms";

      clockMs.set(3105L); // s18 age = 105ms (>= 100ms), secondExp age = 45ms (< 100ms)
      channel.pipeline().get(PacketPipeline.class).run();
      assert channel.readInbound() == s18 : "Experimental A failed to release expired head packet";
      assert channel.readInbound() == null : "Experimental A prematurely released younger second packet";

      // Render Server Record geometry must produce finite operations with background + outline colors.
      SemanticEvent renderEvent = new SemanticEvent(6);
      renderEvent.cameraX = 10.0D;
      renderEvent.cameraY = 64.0D;
      renderEvent.cameraZ = 20.0D;
      DrawPlan boxPlan = backtrack.buildServerBoxPlan(renderEvent, 15.0D, 64.0D, 25.0D, 0.3D, 1.8D, 0.8F);
      assert boxPlan.operations().size() >= 6;
      for (DrawPlan.Op op : boxPlan.operations()) {
         for (float v : op.values) {
            assert Float.isFinite(v) : "Invalid Backtrack box geometry";
         }
      }

      // S08 setback must flush remaining queued packets safely.
      S08PacketPlayerPosLook setback = new S08PacketPlayerPosLook();
      channel.writeInbound(setback);
      assert channel.readInbound() == secondExp : "S08 setback did not flush remaining queue";
      assert channel.readInbound() == setback : "S08 setback did not pass through after flush";

      // Blink active inbound must prevent Backtrack from overriding Blink's hold.
      backtrack.onPlayerAttack(context, enemy);
      S00PacketKeepAlive heldAgain = new S00PacketKeepAlive(4);
      channel.writeInbound(heldAgain);
      assert channel.readInbound() == null;
      blink.findSetting("direction").parseAndSet("In");
      manager.setEnabled(blink, true, false);
      manager.applyPendingChanges();
      assert blink.delaysInbound();
      S00PacketKeepAlive underBlink = new S00PacketKeepAlive(5);
      channel.writeInbound(underBlink);
      assert channel.readInbound() == null : "Blink hold was overridden";
      manager.setEnabled(blink, false, false);
      manager.applyPendingChanges();

      manager.setEnabled(backtrack, false, false);
      manager.applyPendingChanges();
      channel.pipeline().get(PacketPipeline.class).run();
      assert channel.readInbound() == heldAgain;
      assert channel.readInbound() == underBlink;
      channel.close();

      // Blink labels, tick-based max_duration, and PacketPipeline poll discard continuation.
      assert blink.findSetting("disable_on_block_interact").getLabel().equals("Block interact")
         : "Swapped label on disable_on_block_interact";
      assert blink.findSetting("disable_on_block_dig").getLabel().equals("Block dig")
         : "Swapped label on disable_on_block_dig";

      blink.findSetting("max_duration").parseAndSet("3");
      mc.inGameHasFocus = true;
      mc.objectMouseOver = new net.minecraft.util.MovingObjectPosition(
         new Vec3(0.5, 64.0, 0.5), net.minecraft.util.EnumFacing.UP, new net.minecraft.util.BlockPos(0, 63, 0));
      manager.setEnabled(blink, true, false);
      manager.applyPendingChanges();
      for (int frame = 0; frame < 50; frame++) {
         manager.dispatch(new SemanticEvent(0));
         manager.applyPendingChanges();
      }
      assert blink.isEnabled() : "Render frames expired Blink tick timer early";
      for (int tick = 0; tick < 2; tick++) {
         blink.onClientTickStart(context);
         manager.applyPendingChanges();
         assert blink.isEnabled() : "Blink disabled before max_duration ticks elapsed";
      }
      blink.onClientTickStart(context);
      manager.applyPendingChanges();
      assert !blink.isEnabled() : "Blink did not disable after max_duration ticks elapsed";

      // SemanticEvent(14): active=true is left-click dig, active=false is right-click interact.
      blink.findSetting("max_duration").parseAndSet("100");
      blink.findSetting("disable_on_block_dig").parseAndSet("true");
      blink.findSetting("disable_on_block_interact").parseAndSet("false");
      manager.setEnabled(blink, true, false);
      manager.applyPendingChanges();
      SemanticEvent interact = new SemanticEvent(14);
      interact.active = false;
      manager.dispatch(interact);
      manager.applyPendingChanges();
      assert blink.isEnabled() : "Right-click interact triggered disable_on_block_dig";
      SemanticEvent dig = new SemanticEvent(14);
      dig.active = true;
      manager.dispatch(dig);
      manager.applyPendingChanges();
      assert !blink.isEnabled() : "Left-click dig did not trigger disable_on_block_dig";

      blink.findSetting("disable_on_block_dig").parseAndSet("false");
      blink.findSetting("disable_on_block_interact").parseAndSet("true");
      manager.setEnabled(blink, true, false);
      manager.applyPendingChanges();
      manager.dispatch(dig);
      manager.applyPendingChanges();
      assert blink.isEnabled() : "Left-click dig triggered disable_on_block_interact";
      manager.dispatch(interact);
      manager.applyPendingChanges();
      assert !blink.isEnabled() : "Right-click interact did not trigger disable_on_block_interact";
      blink.findSetting("disable_on_block_interact").restoreSaved();

      blink.findSetting("max_duration").parseAndSet("0");
      manager.setEnabled(blink, true, false);
      manager.applyPendingChanges();
      for (int tick = 0; tick < 5; tick++) {
         blink.onClientTickStart(context);
         manager.applyPendingChanges();
         assert blink.isEnabled() : "Zero max_duration underflowed or expired";
      }
      manager.setEnabled(blink, false, false);
      manager.applyPendingChanges();
      blink.findSetting("max_duration").restoreSaved();

      S00PacketKeepAlive discardedPkt = new S00PacketKeepAlive(10);
      S00PacketKeepAlive passedPkt = new S00PacketKeepAlive(11);
      final int[] phase = {0};
      EmbeddedChannel pollDiscardChannel = new EmbeddedChannel(new PacketPipeline(clockMs::get, (packet, outbound, age, seq) -> {
         if (phase[0] == 0) {
            return 1;
         }
         return packet == discardedPkt ? 2 : 0;
      }));
      pollDiscardChannel.writeInbound(discardedPkt);
      pollDiscardChannel.writeInbound(passedPkt);
      assert pollDiscardChannel.readInbound() == null;
      phase[0] = 1;
      pollDiscardChannel.pipeline().get(PacketPipeline.class).run();
      assert pollDiscardChannel.readInbound() == passedPkt
         : "PacketPipeline poll stopped instead of continuing after discard";
      assert pollDiscardChannel.readInbound() == null;
      pollDiscardChannel.close();

      assert dev.dev1ce.module.render.SkinChangerModule.skinOverride(null) == null;
      assert dev.dev1ce.module.render.SkinChangerModule.modelOverride(null) == null;
   }

   @SuppressWarnings("unchecked")
   private static <T> T allocate(Class<T> type) throws Exception {
      Class<?> unsafeClass = Class.forName("sun.misc.Unsafe");
      Field f = unsafeClass.getDeclaredField("theUnsafe");
      f.setAccessible(true);
      Object unsafe = f.get(null);
      Method alloc = unsafeClass.getMethod("allocateInstance", Class.class);
      return (T)alloc.invoke(unsafe, type);
   }

   private static void setField(Class<?> owner, Object target, String mcp, String srg, Object value) throws Exception {
      for (String name : new String[]{mcp, srg}) {
         try {
            Field f = owner.getDeclaredField(name);
            f.setAccessible(true);
            f.set(target, value);
            return;
         } catch (NoSuchFieldException ignored) {
         }
      }
      throw new AssertionError("Missing field " + mcp + " on " + owner.getName());
   }

   private static void setAlive(Entity entity, float health) throws Exception {
      entity.isDead = false;
      Field dataWatcher = Entity.class.getDeclaredField("dataWatcher");
      // Just set dead=false & override health in EntityLivingBase? Better: EntityLivingBase.isEntityAlive checks !isDead && getHealth() > 0.
      if (entity instanceof net.minecraft.entity.EntityLivingBase) {
         net.minecraft.entity.DataWatcher watcher = new net.minecraft.entity.DataWatcher(entity);
         watcher.addObject(6, health);
         dataWatcher.setAccessible(true);
         dataWatcher.set(entity, watcher);
      }
   }

   private static void setBoundingBox(Entity entity, AxisAlignedBB box) throws Exception {
      entity.setEntityBoundingBox(box);
   }

   private static final class TestWorld extends WorldClient {
      Entity tracked;

      private TestWorld() {
         super(null, null, 0, null, null);
      }

      @Override
      public Entity getEntityByID(int id) {
         return this.tracked != null && this.tracked.getEntityId() == id ? this.tracked : null;
      }
   }
}
