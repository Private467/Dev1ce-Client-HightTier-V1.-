package dev.dev1ce.module.render;

import dev.dev1ce.client.ClientContext;
import dev.dev1ce.client.render.hook.GlStateScope;
import dev.dev1ce.client.render.hook.RenderHooks;
import dev.dev1ce.client.render.hook.StreamOverlay;
import dev.dev1ce.module.CatalogModule;
import dev.dev1ce.module.ModuleCategory;
import dev.dev1ce.setting.ColorSetting;
import net.minecraft.block.Block;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.RenderGlobal;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.util.BlockPos;
import net.minecraft.util.MovingObjectPosition;
import org.lwjgl.opengl.GL11;

public final class BlockOverlayModule extends CatalogModule {
   private static volatile BlockOverlayModule active;

   public BlockOverlayModule() { super("blockoverlay", "Block Overlay", ModuleCategory.RENDER); }

   @Override
   protected void onEnable(ClientContext c) { active = this; }

   @Override
   protected void onDisable(ClientContext c) { if (active == this) active = null; }

   public static boolean render(EntityPlayer player, MovingObjectPosition hit, int pass, float partial) {
      BlockOverlayModule m = active;
      if (m == null || !m.isEnabled() || player == null || player.worldObj == null || pass != 0
            || hit == null || hit.typeOfHit != MovingObjectPosition.MovingObjectType.BLOCK
            || !RenderHooks.overlaysAllowed(Minecraft.getMinecraft())) return false;
      BlockPos pos = hit.getBlockPos();
      Block block = player.worldObj.getBlockState(pos).getBlock();
      if (Block.getIdFromBlock(block) == 0 || !player.worldObj.getWorldBorder().contains(pos)) return false;
      block.setBlockBoundsBasedOnState(player.worldObj, pos);
      AxisAlignedBB box = block.getSelectedBoundingBox(player.worldObj, pos);
      if (box == null) return false;
      box = box.expand(0.002, 0.002, 0.002).offset(
         -(player.lastTickPosX + (player.posX - player.lastTickPosX) * partial),
         -(player.lastTickPosY + (player.posY - player.lastTickPosY) * partial),
         -(player.lastTickPosZ + (player.posZ - player.lastTickPosZ) * partial));
      ColorSetting.Value color = m.color("color");
      try (StreamOverlay.Scope output = StreamOverlay.route(Minecraft.getMinecraft())) {
         if (output == null) return false;
         draw(box, m, color, output.isPrivate());
      }
      return true;
   }

   private static void draw(AxisAlignedBB box, BlockOverlayModule m, ColorSetting.Value color, boolean privateOutput) {
      try (GlStateScope ignored = GlStateScope.open()) {
         GlStateManager.enableBlend();
         if (privateOutput) {
            GlStateManager.disableDepth();
            GlStateManager.tryBlendFuncSeparate(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA, GL11.GL_ONE, GL11.GL_ONE_MINUS_SRC_ALPHA);
         } else {
            GlStateManager.blendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
         }
         GlStateManager.disableTexture2D();
         GlStateManager.disableLighting();
         GlStateManager.depthMask(false);
         if (m.flag("filled")) {
            GlStateManager.disableCull();
            GlStateManager.color(color.red, color.green, color.blue, m.number("opacity"));
            fill(box);
         }
         GlStateManager.color(color.red, color.green, color.blue, 1);
         GL11.glLineWidth(m.number("line_width"));
         RenderGlobal.drawSelectionBoundingBox(box);
      }
   }

   private static void fill(AxisAlignedBB b) {
      GL11.glBegin(GL11.GL_QUADS);
      quad(b.minX,b.minY,b.minZ, b.maxX,b.minY,b.minZ, b.maxX,b.maxY,b.minZ, b.minX,b.maxY,b.minZ);
      quad(b.minX,b.minY,b.maxZ, b.minX,b.maxY,b.maxZ, b.maxX,b.maxY,b.maxZ, b.maxX,b.minY,b.maxZ);
      quad(b.minX,b.minY,b.minZ, b.minX,b.maxY,b.minZ, b.minX,b.maxY,b.maxZ, b.minX,b.minY,b.maxZ);
      quad(b.maxX,b.minY,b.minZ, b.maxX,b.minY,b.maxZ, b.maxX,b.maxY,b.maxZ, b.maxX,b.maxY,b.minZ);
      quad(b.minX,b.minY,b.minZ, b.minX,b.minY,b.maxZ, b.maxX,b.minY,b.maxZ, b.maxX,b.minY,b.minZ);
      quad(b.minX,b.maxY,b.minZ, b.maxX,b.maxY,b.minZ, b.maxX,b.maxY,b.maxZ, b.minX,b.maxY,b.maxZ);
      GL11.glEnd();
   }

   private static void quad(double ax,double ay,double az,double bx,double by,double bz,
                            double cx,double cy,double cz,double dx,double dy,double dz) {
      GL11.glVertex3d(ax,ay,az); GL11.glVertex3d(bx,by,bz); GL11.glVertex3d(cx,cy,cz); GL11.glVertex3d(dx,dy,dz);
   }
}
