package dev.dev1ce;

import dev.dev1ce.client.placement.PlacementSelection;
import dev.dev1ce.module.world.BridgeAssistModule;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.util.MovingObjectPosition;
import net.minecraft.util.Vec3;

final class BridgeAssistCheck implements BridgeAssistModule.Input {
   private boolean focused = true;
   private boolean onGround = true;
   private boolean key;
   private boolean manual;
   private double y = 0.5;
   private double verticalVelocity;
   private double z = 0.27;

   static void run() {
      BridgeAssistCheck player = new BridgeAssistCheck();
      BridgeAssistModule.Settings settings = new BridgeAssistModule.Settings();
      settings.edge = 0.02F;
      settings.unsneak = 2;
      BridgeAssistModule.State state = new BridgeAssistModule.State();

      // Facing +Z and walking backward off a slab whose near edge is at Z=0.
      state.update(player, settings, null, 0);
      assert !player.key && !state.owned : "Sneaked or held key claim before reaching the edge";
      player.z = 0.05;
      state.update(player, settings, null, 1);
      assert player.key : "Failed to sneak before stepping off the slab";
      player.z = 0.5;
      for (int tick = 0; tick < 2; tick++) {
         state.update(player, settings, null, tick + 2);
         assert player.key : "Released before the configured delay";
      }
      state.update(player, settings, null, 4);
      assert !player.key && !state.owned : "Failed to release on stable support";
      player.z = 0.05;
      state.update(player, settings, null, 5);
      player.focused = false;
      state.update(player, settings, null, 6);
      assert !player.key && !state.owned : "Kept synthetic sneak after losing focus";
      player.focused = true;
      player.manual = player.key = true;
      state.update(player, settings, null, 7);
      assert player.key && !state.owned : "Overrode a manually held sneak key";

      // Sneak on jump must not false-trigger over solid ground, and must still catch an air edge.
      player.manual = player.key = false;
      settings.jump = true;
      player.onGround = false;
      player.y = 0.92;
      player.verticalVelocity = 0.33;
      player.z = 0.6;
      state.update(player, settings, null, 8);
      assert !player.key : "False-sneaked mid-jump over solid ground";
      player.z = -0.35;
      state.update(player, settings, null, 9);
      assert player.key : "Failed to sneak when jumping off a block edge";

      // Bridge block selection must accept cobblestone / clay and handle depletion without reverting to empty slots.
      assert PlacementSelection.bridgeRank(4) >= 0 : "Cobblestone rejected by bridgeRank";
      assert PlacementSelection.bridgeRank(172) >= 0 : "Hardened clay rejected by bridgeRank";
      assert PlacementSelection.bridgeRank(98) >= 0 : "Stone bricks rejected by bridgeRank";
      assert PlacementSelection.bridgeRank(267) == -1 : "Sword accepted as a bridge block";
      checkPlacementSelection();
   }

   private static void checkPlacementSelection() {
      TestInventory inv = new TestInventory();
      inv.set(0, 35, 1, true);
      inv.set(1, 4, 64, true);
      PlacementSelection.reset();
      PlacementSelection.capture(inv);
      inv.set(0, 0, 0, false); // Last block in slot 0 consumed.
      PlacementSelection.consume(inv);
      Object token = new Object();
      assert PlacementSelection.select(inv, token, false, false, false) && inv.current() == 1
         : "On depletion failed to switch to cobblestone";
      PlacementSelection.release(token);
      assert inv.current() == 1 : "On depletion snapped back to depleted empty slot";

      inv.set(0, 267, 1, false); // Sword in slot 0, cobblestone in slot 1.
      inv.current(0);
      assert PlacementSelection.select(inv, token, true, false, true) && inv.current() == 1
         : "Always mode failed to switch to block";
      PlacementSelection.release(token);
      assert inv.current() == 0 : "Always mode failed to restore sword";
      PlacementSelection.reset();
   }

   public boolean ready() { return focused; }
   public boolean sneak() { return key; }
   public void sneak(boolean value) { key = value; }
   public void restore() { key = manual; }
   public boolean physicalSneak() { return manual; }
   public boolean ground() { return onGround; }
   public boolean block() { return true; }
   public float pitch() { return 80; }
   public float yaw() { return 0; }
   public float forward() { return -1; }
   public double vertical() { return verticalVelocity; }
   public AxisAlignedBB box() { return new AxisAlignedBB(0.2, y, z - 0.3, 0.8, y + 1.8, z + 0.3); }
   public double[] velocity() { return new double[3]; }
   public boolean backward() { return true; }
   public boolean forwardKey() { return false; }
   public boolean left() { return false; }
   public boolean right() { return false; }
   public float speed() { return 0.1F; }
   public boolean unsupported(AxisAlignedBB probe) {
      return !new AxisAlignedBB(0, 0, 0, 1, 0.5, 1).intersectsWith(probe);
   }
   public MovingObjectPosition hit() { return null; }
   public Vec3 position() { return new Vec3(0.5, y, z); }

   private static final class TestInventory implements PlacementSelection.Inventory {
      private int slot;
      private final int[] ids = new int[9];
      private final int[] counts = new int[9];
      private final boolean[] blocks = new boolean[9];

      void set(int index, int id, int count, boolean block) {
         this.ids[index] = id;
         this.counts[index] = count;
         this.blocks[index] = block;
      }

      @Override public int current() { return this.slot; }
      @Override public void current(int next) { this.slot = next; }
      @Override public boolean stack(int index) { return this.counts[index] > 0; }
      @Override public boolean item(int index) { return this.ids[index] != 0; }
      @Override public int type(int index) { return this.ids[index]; }
      @Override public boolean block(int index) { return this.blocks[index]; }
      @Override public int count(int index) { return this.counts[index]; }
   }
}
