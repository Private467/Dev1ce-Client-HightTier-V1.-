package dev.dev1ce.module.render;

import dev.dev1ce.client.ClientContext;
import dev.dev1ce.client.event.SemanticEvent;
import dev.dev1ce.client.hook.GameHooks;
import dev.dev1ce.client.render.DrawPlan;
import dev.dev1ce.client.render.RenderAccess;
import dev.dev1ce.client.render.RenderConstants;
import dev.dev1ce.client.render.RenderMath;
import dev.dev1ce.client.target.RelationshipService;
import dev.dev1ce.module.CatalogModule;
import dev.dev1ce.module.ModuleCategory;
import dev.dev1ce.module.catalog.StatusText;
import dev.dev1ce.setting.ColorSetting;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.util.AxisAlignedBB;

public final strictfp class PlayerEspModule extends CatalogModule {
   private final List<PlayerEspModule.Row> rows = new ArrayList<>();

   public PlayerEspModule() {
      super("player_esp", "Player ESP", ModuleCategory.RENDER);
   }

   @Override
   public strictfp boolean listens(int type) {
      if (type == 18) {
         return true;
      } else if (this.rows.isEmpty()) {
         return false;
      } else {
         int mode = this.choice("mode");
         return type == 6 && mode == 1 || type == 7 && mode == 0;
      }
   }

   public strictfp List<PlayerEspModule.Row> rows() {
      return Collections.unmodifiableList(this.rows);
   }

   public strictfp boolean shouldRenderChams(ClientContext c, EntityLivingBase entity) {
      if (!this.isEnabled() || !(entity instanceof EntityPlayer) || !this.flag("chams") || c == null || !c.ready()) {
         return false;
      }

      EntityPlayer self = c.player();
      EntityPlayer player = (EntityPlayer)entity;
      if (player == self || !player.isEntityAlive()) {
         return false;
      }

      double dx = player.posX - self.posX;
      double dy = player.posY - self.posY;
      double dz = player.posZ - self.posZ;
      float radius = this.number("range");
      if (dz * dz + (dx * dx + dy * dy) > (double)(radius * radius)) {
         return false;
      }

      int mask = (this.flag("hide_friendlies") ? 5 : 0) | (this.flag("hide_bots") ? 2 : 0);
      return mask == 0 || (RelationshipService.flags(player) & mask) == 0;
   }

   @Override
   public strictfp void onEvent(ClientContext c, SemanticEvent e) {
      if (e.type == 18) {
         this.update(c);
      } else if (e.type == 6 && this.choice("mode") == 1 && c.ready()) {
         DrawPlan plan = this.worldPlan(c, e);
         if (!plan.operations().isEmpty()) {
            RenderAccess.submit(e, plan);
         }
      } else if (e.type == 7 && this.choice("mode") == 0) {
         RenderAccess.Frame frame = RenderAccess.frame(c, e);
         if (frame != null) {
            DrawPlan plan = this.screenPlan(frame, e.timerRenderPartialTicks);
            if (!plan.operations().isEmpty()) {
               RenderAccess.submit(e, plan);
            }
         }
      }
   }

   private strictfp void update(ClientContext c) {
      this.rows.clear();
      if (!c.ready()) {
         return;
      }

      EntityPlayer self = c.player();
      double selfX = self.posX;
      double selfY = self.posY;
      double selfZ = self.posZ;
      int mask = (this.flag("hide_friendlies") ? 5 : 0) | (this.flag("hide_bots") ? 2 : 0);
      float radius = this.number("range");
      double maxDistSq = (double)(radius * radius);
      boolean overrideTarget = this.flag("override_target_color");
      EntityPlayer currentTarget = overrideTarget ? GameHooks.target() : null;
      int colorMode = this.choice("color_mode");
      ColorSetting.Value targetColor = overrideTarget ? this.color("color_target") : null;
      ColorSetting.Value friendlyColor = colorMode != 0 ? this.color("color_friendlies") : null;
      ColorSetting.Value enemyColor = colorMode != 0 ? this.color("color_enemies") : null;

      for (EntityPlayer player : c.world().playerEntities) {
         if (player == null || player == self || !player.isEntityAlive()) {
            continue;
         }

         double dx = player.posX - selfX;
         double dy = player.posY - selfY;
         double dz = player.posZ - selfZ;
         double distance = dz * dz + (dx * dx + dy * dy);
         if (distance > maxDistSq) {
            continue;
         }

         int flags = RelationshipService.flags(player);
         if ((flags & mask) != 0) {
            continue;
         }

         boolean target = overrideTarget && player == currentTarget;
         ColorSetting.Value color = target
            ? targetColor
            : (colorMode == 0 ? RenderAccess.nameColor(player) : ((flags & 5) != 0 ? friendlyColor : enemyColor));
         float extra = RenderMath.max(0.0F, player.getAbsorptionAmount());
         float total = player.getMaxHealth() + extra;
         float health = total > 0.0F ? RenderMath.clamp(0.0F, 1.0F, player.getHealth() / total) : 0.0F;
         float absorb = total > 0.0F ? RenderMath.clamp(0.0F, 1.0F - health, extra / total) : 0.0F;
         double[] pos = RenderAccess.position(player);
         AxisAlignedBB bounds = player.getEntityBoundingBox().offset(-pos[0], -pos[1], -pos[2]);
         this.rows.add(new PlayerEspModule.Row(RenderAccess.previous(player), pos, bounds, color, (float)distance,
            player.hurtTime, health, absorb, target));
         if (this.rows.size() == 100) {
            break;
         }
      }

      if (this.rows.size() > 1) {
         Collections.sort(this.rows, (a, b) -> RenderMath.compareDistance(a.distance, b.distance));
      }
   }

   private strictfp ColorSetting.Value hurt(PlayerEspModule.Row row, float partial, boolean hurtEffect, boolean world) {
      if (row.hurt > 0 && hurtEffect) {
         float t = RenderMath.min(RenderConstants.f(world ? 1378800 : 1378824), (float)row.hurt - partial) * RenderConstants.f(world ? 1378804 : 1378828);
         return RenderMath.blend(row.color, new ColorSetting.Value(RenderConstants.f(world ? 1378792 : 1378832), 0.0F, 0.0F), t);
      } else {
         return row.color;
      }
   }

   public strictfp DrawPlan screenPlan(RenderAccess.Frame frame, float partial) {
      DrawPlan plan = new DrawPlan();
      if (this.rows.isEmpty()) {
         return plan;
      }

      float lineWidth = this.number("line_width");
      boolean showBox = this.flag("show_2d_box");
      boolean filled = this.flag("filled");
      boolean showHealth = this.flag("show_health_bar");
      boolean hurtEffect = this.flag("hurt_effect");
      float boxZScale = RenderConstants.f(1378832);
      float fillAlpha = RenderConstants.f(1378836);
      double td = (double)partial;
      double camX = frame.camera[0];
      double camY = frame.camera[1];
      double camZ = frame.camera[2];
      boolean styled = false;

      for (PlayerEspModule.Row row : this.rows) {
         boolean drawBox = showBox || row.target;
         if (!drawBox && !showHealth) {
            continue;
         }

         double rx = row.previous[0] + td * (row.position[0] - row.previous[0]) - camX;
         double ry = row.previous[1] + td * (row.position[1] - row.previous[1]) - camY;
         double rz = row.previous[2] + td * (row.position[2] - row.previous[2]) - camZ;
         float minx = Float.POSITIVE_INFINITY, miny = Float.POSITIVE_INFINITY;
         float maxx = Float.NEGATIVE_INFINITY, maxy = Float.NEGATIVE_INFINITY;
         AxisAlignedBB bounds = row.bounds;
         double minX = rx + bounds.minX;
         double maxX = rx + bounds.maxX;
         double minY = ry + bounds.minY;
         double maxY = ry + bounds.maxY;
         double minZ = rz + bounds.minZ;
         double maxZ = rz + bounds.maxZ;

         for (int i = 0; i < 8; i++) {
            RenderMath.Projection p = frame.project(
               (i & 1) == 0 ? minX : maxX,
               (i & 2) == 0 ? minY : maxY,
               (i & 4) == 0 ? minZ : maxZ);
            if (p == null) continue;
            minx = Math.min(minx, p.x);
            miny = Math.min(miny, p.y);
            maxx = Math.max(maxx, p.x);
            maxy = Math.max(maxy, p.y);
         }

         if (RenderMath.visibleBounds(minx, miny, maxx, maxy, frame.width, frame.height)) {
            if (!styled) {
               plan.lineWidth(lineWidth);
               styled = true;
            }

            ColorSetting.Value color = this.hurt(row, partial, hurtEffect, false);
            if (drawBox) {
               plan.push().translate(minx, miny, 0.0F).scale(maxx - minx, maxy - miny, boxZScale);
               if (filled) {
                  plan.color(color, fillAlpha).graphics(169120);
               }

               plan.color(color, 1.0F).graphics(169168).pop();
            }

            if (showHealth) {
               float x = Math.max(lineWidth, minx - lineWidth - 2.0F);
               healthBar(plan, row, x, miny, maxy);
            }
         }
      }

      return plan;
   }

   public static strictfp void healthBar(DrawPlan p, PlayerEspModule.Row row, float x, float top, float bottom) {
      float health = RenderMath.lerp(bottom, top, row.health);
      float absorb = RenderMath.lerp(bottom, top, row.health + row.absorption);
      p.color(0.0F, 0.0F, 0.0F, 1.0F).line(x, absorb, x, top);
      p.color(1.0F - row.health, row.health, 0.0F, 1.0F).line(x, bottom, x, health);
      if (row.absorption > 0.0F) p.color(1.0F, 0.74F, 0.0F, 1.0F).line(x, health, x, absorb);
   }

   private strictfp DrawPlan worldPlan(ClientContext c, SemanticEvent e) {
      DrawPlan p = new DrawPlan();
      if (this.rows.isEmpty()) {
         return p;
      }

      float lineWidth = this.number("line_width");
      boolean showBox = this.flag("show_2d_box");
      boolean filled = this.flag("filled");
      boolean showHealth = this.flag("show_health_bar");
      boolean hurtEffect = this.flag("hurt_effect");
      float fillAlpha = RenderConstants.f(1378808);
      float partial = e.timerRenderPartialTicks;
      double td = (double)partial;
      double camX = e.cameraX;
      double camY = e.cameraY;
      double camZ = e.cameraZ;
      float yaw = showHealth ? -c.minecraft().getRenderViewEntity().rotationYaw : 0.0F;
      boolean styled = false;

      for (PlayerEspModule.Row row : this.rows) {
         boolean drawBox = showBox || row.target;
         if (!drawBox && !showHealth) {
            continue;
         }
         if (!styled) {
            p.lineWidth(lineWidth);
            styled = true;
         }

         double rx = row.previous[0] + td * (row.position[0] - row.previous[0]) - camX;
         double ry = row.previous[1] + td * (row.position[1] - row.previous[1]) - camY;
         double rz = row.previous[2] + td * (row.position[2] - row.previous[2]) - camZ;
         AxisAlignedBB bounds = row.bounds;
         float halfX = (float)((bounds.maxX - bounds.minX) * 0.5);
         float halfY = (float)((bounds.maxY - bounds.minY) * 0.5);
         float halfZ = (float)((bounds.maxZ - bounds.minZ) * 0.5);
         p.push().translate((float)(rx + bounds.minX + halfX), (float)(ry + bounds.minY),
            (float)(rz + bounds.minZ + halfZ));
         if (drawBox) {
            p.push().translate(0.0F, halfY, 0.0F).scale(halfX, halfY, halfZ);
            ColorSetting.Value color = this.hurt(row, partial, hurtEffect, true);
            if (filled) {
               p.color(color, fillAlpha).graphics(168960);
            }

            p.color(color, 1.0F).graphics(169008).pop();
         }

         if (showHealth) {
            p.rotate(yaw, 0.0F, 1.0F, 0.0F);
            healthBar(p, row, Math.max(halfX, halfZ) + 0.08F, halfY * 2.0F, 0.0F);
         }

         p.pop();
      }

      return p;
   }

   @Override
   public strictfp void onWorldUnload(ClientContext c) {
      this.rows.clear();
   }

   @Override
   protected void onDisable(ClientContext c) {
      this.rows.clear();
   }

   @Override
   public strictfp String statusText() {
      if (!this.findSetting("mode").isConfigured()) {
         return null;
      } else {
         int index = this.choice("mode");
         return StatusText.label(this.getName(), index);
      }
   }

   public static final strictfp class Row {
      public final double[] previous;
      public final double[] position;
      public final AxisAlignedBB bounds;
      public final ColorSetting.Value color;
      public final float distance;
      public final float health;
      public final float absorption;
      public final int hurt;
      public final boolean target;

      public Row(
         double[] previous, double[] position, AxisAlignedBB bounds, ColorSetting.Value color,
         float distance, int hurt, float health, float absorption, boolean target
      ) {
         this.previous = previous;
         this.position = position;
         this.bounds = bounds;
         this.color = color;
         this.distance = distance;
         this.hurt = hurt;
         this.health = health;
         this.absorption = absorption;
         this.target = target;
      }
   }
}
