package dev.dev1ce;

import dev.dev1ce.module.world.FastPlaceModule;
import dev.dev1ce.client.placement.PlacementAssist;
import dev.dev1ce.client.placement.PlacementGeometry;
import net.minecraft.util.BlockPos;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.Vec3;

final class FastPlaceCheck {
   static void run() {
      checkPlacementAlignment();
      FastPlaceModule.State state = new FastPlaceModule.State();
      for (float cps : new float[]{1, 3, 7, 10, 17.5F, 20, 45, 50}) {
         state.clear();
         startHold(state, cps, 0);
         int generated = countPresses(state, cps, 200);
         assert generated == cps * 10 : "Rate mismatch: " + cps + " / " + generated;
      }
      assert countPresses(state, 2, 200) == 20 : "Reducing CPS during a hold retained the old speed";
      state.clear();
      startHold(state, 50, 3);
      assert countPresses(state, 50, 3) == 0 : "Activation delay was skipped";
      state.beginTick();
      state.sampleTick(50, 0);
      state.discardScheduledPresses();
      assert !state.allowScheduledPress() && state.blocksUse(true) : "Invalid aim bypassed the rate limit";
      state.clear();
      assert !state.blocksUse(true) : "Input reset blocked a vanilla click";
   }

   private static void startHold(FastPlaceModule.State state, float cps, float delay) {
      state.beginTick();
      state.sampleTick(cps, delay);
      assert !state.hasScheduledPress() : "First press was duplicated";
      state.allowManualPress();
      assert !state.blocksUse(true) : "Physical click was blocked";
      assert state.blocksUse(true) : "Vanilla repeat reused a manual click permission";
   }

   private static int countPresses(FastPlaceModule.State state, float cps, int ticks) {
      int total = 0;
      for (int i = 0; i < ticks; i++) {
         state.beginTick();
         state.sampleTick(cps, 0);
         while (state.allowScheduledPress()) {
            assert !state.blocksUse(true) : "Scheduled click did not reach vanilla";
            assert state.blocksUse(true) : "Vanilla repeat bypassed the scheduler";
            total++;
            assert total <= 3 * (i + 1) : "Multiple polls multiplied the tick allowance";
            state.sampleTick(cps, 0);
         }
      }
      return total;
   }

   private static void checkPlacementAlignment() {
      BlockPos support = new BlockPos(0, 63, 0);
      Vec3 down = new Vec3(0, -1, 0);
      Vec3 edge = PlacementGeometry.alignFace(new Vec3(1.08, 66.8, .5), down, support, EnumFacing.UP, 4.5);
      assert edge != null && edge.yCoord == 64 && edge.xCoord < 1 : "Tower edge was not aligned to the top face";
      assert PlacementGeometry.alignFace(new Vec3(1.30, 66.8, .5), down, support, EnumFacing.UP, 4.5) == null
         : "An intentional move to the next column was redirected";
      assert PlacementGeometry.alignFace(new Vec3(.5, 69, .5), down, support, EnumFacing.UP, 4.5) == null
         : "Out-of-reach face was accepted";
      assert PlacementGeometry.alignFace(new Vec3(.5, 63, .5), new Vec3(0, 1, 0), support, EnumFacing.UP, 4.5) == null
         : "Top face was accepted from below";
      Vec3 east = PlacementGeometry.alignFace(new Vec3(3, 64.07, .5), new Vec3(-1, 0, 0), support, EnumFacing.EAST, 4.5);
      assert east != null && east.xCoord == 1 && east.yCoord < 64 : "Row edge was not aligned to the side face";
      assert PlacementAssist.rowDirection(support, support.east()) == EnumFacing.EAST;
      assert PlacementAssist.rowDirection(support, support.up()) == null;
      assert PlacementAssist.rowDirection(support, support.east().south()) == null;
   }
}
