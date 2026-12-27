package dev.dev1ce.module.render;

import dev.dev1ce.client.ClientContext;
import dev.dev1ce.module.CatalogModule;
import dev.dev1ce.module.ModuleCategory;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.entity.Entity;
import net.minecraft.tileentity.TileEntity;

public final class FpsBoostModule extends CatalogModule {
   private static volatile FpsBoostModule active;
   private ClientContext context;

   public FpsBoostModule() {
      super("fpsboost", "FPS Boost", ModuleCategory.RENDER);
   }

   @Override
   protected void onEnable(ClientContext c) { this.context = c; active = this; }

   @Override
   protected void onDisable(ClientContext c) {
      if (active == this) active = null;
      this.context = null;
   }

   private static boolean enabled(FpsBoostModule m) {
      return m != null && m.isEnabled() && m.context != null && m.context.ready();
   }

   public static boolean skipParticles() {
      FpsBoostModule m = active;
      return enabled(m) && m.flag("disable_particles");
   }

   public static boolean skipWeather() {
      FpsBoostModule m = active;
      return enabled(m) && m.flag("disable_weather");
   }

   public static boolean skipBreakAnimation() {
      FpsBoostModule m = active;
      return enabled(m) && m.flag("disable_break_animation");
   }

   public static boolean skipEntity(Entity entity, double x, double y, double z) {
      FpsBoostModule m = active;
      if (!enabled(m) || !m.flag("reduce_entities") || entity == null || entity == m.context.minecraft().getRenderViewEntity()) return false;
      double distance = m.number("entity_distance");
      return entity.getDistanceSq(x, y, z) > distance * distance;
   }

   public static boolean skipBlockEntity(TileEntity tile) {
      FpsBoostModule m = active;
      if (!enabled(m) || !m.flag("limit_block_entities") || tile == null) return false;
      Entity view = m.context.minecraft().getRenderViewEntity();
      if (view == null) return false;
      double distance = m.number("block_entity_distance");
      return tile.getDistanceSq(view.posX, view.posY, view.posZ) > distance * distance;
   }

   public static void finishFog() {
      FpsBoostModule m = active;
      if (enabled(m) && m.flag("disable_fog")) GlStateManager.disableFog();
   }
}
