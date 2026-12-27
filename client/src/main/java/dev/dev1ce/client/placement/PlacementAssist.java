package dev.dev1ce.client.placement;

import dev.dev1ce.client.ClientContext;
import dev.dev1ce.client.input.KeyState;
import net.minecraft.block.Block;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.client.multiplayer.WorldClient;
import net.minecraft.item.ItemBlock;
import net.minecraft.item.ItemStack;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.util.BlockPos;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.MovingObjectPosition;
import net.minecraft.util.MovingObjectPosition.MovingObjectType;
import net.minecraft.util.Vec3;

public final class PlacementAssist {
   private static final int SEQUENCE_TICKS = 10;
   private BlockPos lastPlaced;
   private EnumFacing rowDirection;
   private int lastPlacedTick;
   private BlockPos attempted;
   private Block expectedBlock;

   public MovingObjectPosition preview(ClientContext context, MovingObjectPosition original) {
      ItemStack stack = heldFullBlock(context);
      return stack == null ? original : this.align(context, original, stack);
   }

   public MovingObjectPosition begin(ClientContext context, MovingObjectPosition original) {
      this.attempted = null;
      this.expectedBlock = null;
      ItemStack stack = heldFullBlock(context);
      if (stack == null) {
         this.clear();
         return original;
      }
      MovingObjectPosition hit = this.align(context, original, stack);
      if (isBlock(hit)) {
         WorldClient world = context.world();
         BlockPos support = hit.getBlockPos();
         BlockPos destination = support.offset(hit.sideHit);
         if (!world.getBlockState(support).getBlock().isReplaceable(world, support) && world.isAirBlock(destination)) {
            this.attempted = destination;
            this.expectedBlock = ((ItemBlock)stack.getItem()).getBlock();
         }
      }
      return hit;
   }

   public void finish(ClientContext context) {
      if (this.attempted != null && context.ready()
            && context.world().getBlockState(this.attempted).getBlock() == this.expectedBlock) {
         int tick = context.player().ticksExisted;
         this.rowDirection = this.recent(tick) ? rowDirection(this.lastPlaced, this.attempted) : null;
         this.lastPlaced = this.attempted;
         this.lastPlacedTick = tick;
      }
      this.attempted = null;
      this.expectedBlock = null;
   }

   public void clear() {
      this.lastPlaced = this.attempted = null;
      this.rowDirection = null;
      this.expectedBlock = null;
   }

   private MovingObjectPosition align(ClientContext context, MovingObjectPosition original, ItemStack stack) {
      if (original != null && original.typeOfHit == MovingObjectType.ENTITY) return original;
      EntityPlayerSP player = context.player();
      WorldClient world = context.world();
      boolean recent = this.recent(player.ticksExisted);
      Vec3 look = player.getLook(1.0F);
      boolean jumping = KeyState.physical(context.minecraft().gameSettings.keyBindJump) || !player.onGround && player.motionY > 0;
      BlockPos support;
      EnumFacing face;
      if (look.yCoord < -0.93 && jumping) {
         double feet = player.getEntityBoundingBox().minY;
         support = new BlockPos(player.posX, feet - 1.0, player.posZ).down();
         if (recent && this.lastPlaced.getY() == support.getY()
               && nearColumn(this.lastPlaced, player.posX, player.posZ)) {
            support = this.lastPlaced;
         }
         face = EnumFacing.UP;
      } else if (recent && this.rowDirection != null) {
         support = this.lastPlaced;
         face = this.rowDirection;
      } else {
         return original;
      }

      BlockPos destination = support.offset(face);
      if (isBlock(original) && destination.equals(original.getBlockPos().offset(original.sideHit))) return original;
      double reach = context.minecraft().playerController.getBlockReachDistance();
      Vec3 eye = player.getPositionEyes(1.0F);
      Vec3 point = PlacementGeometry.alignFace(eye, look, support, face, reach);
      // A missed edge can hit the floor farther away. Do not snap past a nearer block.
      if (point == null || isBlock(original) && (original.hitVec == null
            || eye.distanceTo(point) > eye.distanceTo(original.hitVec) + 0.16)) return original;

      if (!world.getWorldBorder().contains(support) || !world.getWorldBorder().contains(destination)
            || destination.getY() < 0 || destination.getY() >= world.getHeight()
            || !world.getBlockState(support).getBlock().isFullCube() || !world.isAirBlock(destination)) return original;
      AxisAlignedBB volume = new AxisAlignedBB(destination, destination.add(1, 1, 1));
      if (volume.intersectsWith(player.getEntityBoundingBox())
            || !((ItemBlock)stack.getItem()).canPlaceBlockOnSide(world, support, face, player, stack)) return original;

      Vec3 delta = point.subtract(eye);
      double length = delta.lengthVector();
      double scale = Math.min(reach, length + 0.01) / length;
      MovingObjectPosition visible = world.rayTraceBlocks(eye,
         eye.addVector(delta.xCoord * scale, delta.yCoord * scale, delta.zCoord * scale), false, true, false);
      return isBlock(visible) && support.equals(visible.getBlockPos()) && visible.sideHit == face ? visible : original;
   }

   private boolean recent(int tick) {
      return this.lastPlaced != null && tick >= this.lastPlacedTick && tick - this.lastPlacedTick <= SEQUENCE_TICKS;
   }

   public static EnumFacing rowDirection(BlockPos previous, BlockPos next) {
      for (EnumFacing face : EnumFacing.Plane.HORIZONTAL) {
         if (previous.offset(face).equals(next)) return face;
      }
      return null;
   }

   private static boolean nearColumn(BlockPos position, double x, double z) {
      return Math.abs(x - position.getX() - 0.5) <= 0.62 && Math.abs(z - position.getZ() - 0.5) <= 0.62;
   }

   private static boolean isBlock(MovingObjectPosition hit) {
      return hit != null && hit.typeOfHit == MovingObjectType.BLOCK && hit.sideHit != null && hit.getBlockPos() != null;
   }

   private static ItemStack heldFullBlock(ClientContext context) {
      if (!context.inputReady() || context.minecraft().currentScreen != null || context.minecraft().playerController == null
            || context.minecraft().getRenderViewEntity() != context.player()
            || !KeyState.physical(context.minecraft().gameSettings.keyBindUseItem)
            || context.player().isSpectator() || context.player().isRiding()) return null;
      ItemStack stack = context.player().getHeldItem();
      return stack != null && stack.stackSize > 0 && stack.getItem() instanceof ItemBlock
         && ((ItemBlock)stack.getItem()).getBlock().isFullCube() ? stack : null;
   }
}
