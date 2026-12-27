package dev.dev1ce.module.render;

import dev.dev1ce.client.ClientContext;
import dev.dev1ce.client.event.SemanticEvent;
import dev.dev1ce.client.render.DrawPlan;
import dev.dev1ce.client.render.RenderAccess;
import dev.dev1ce.client.render.RenderMath;
import dev.dev1ce.client.render.font.CanvasFonts;
import dev.dev1ce.client.target.RelationshipService;
import dev.dev1ce.module.CatalogModule;
import dev.dev1ce.module.ModuleCategory;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayer;

public final class ComboCounterModule extends CatalogModule {
   private static final double CONFIRM_WINDOW = 0.45;
   private static final int[] COLOR_HITS = {1, 3, 6, 10, 15};
   private static final int[] COLORS = {0xFFFFFF, 0xFFE285, 0xFFAA54, 0xFF6583, 0xD88CFF};

   private Entity pendingTarget;
   private Entity comboTarget;
   private double attackAt;
   private double firstHitAt;
   private double lastHitAt;
   private int hits;
   private String hitText;

   public ComboCounterModule() {
      super("combocounter", "Combo Counter", ModuleCategory.RENDER);
   }

   public void onAttack(ClientContext context, Entity target) {
      if (!(target instanceof EntityPlayer) || target == context.player() || !target.isEntityAlive()
            || !context.ready() || target.worldObj != context.world() || !RelationshipService.hostile(target)) return;
      this.pendingTarget = target;
      this.attackAt = RenderAccess.now();
   }

   public void onDamage(ClientContext context, Entity target) {
      if (target == context.player()) {
         this.clear();
         return;
      }
      if (target != this.pendingTarget) return;

      double now = RenderAccess.now();
      this.pendingTarget = null;
      if (now - this.attackAt > CONFIRM_WINDOW) return;
      if (target != this.comboTarget || now - this.lastHitAt >= this.timeout()) {
         this.comboTarget = target;
         this.firstHitAt = now;
         this.hits = 0;
      }
      this.lastHitAt = now;
      this.hits++;
      this.hitText = this.hits == 1 ? "1 HIT" : this.hits + " HIT COMBO";
   }

   @Override
   public void onClientTick(ClientContext context) {
      if (!context.ready() || !context.player().isEntityAlive()) {
         this.clear();
         return;
      }

      double now = RenderAccess.now();
      if (this.pendingTarget != null && now - this.attackAt > CONFIRM_WINDOW) this.pendingTarget = null;
      if (this.hits != 0 && now - this.lastHitAt >= this.timeout()) {
         this.comboTarget = null;
         this.hits = 0;
      }
   }

   @Override
   public boolean listens(int type) {
      return type == SemanticEvent.INPUT_RESET || type == 7 && this.hits > 0;
   }

   @Override
   public void onEvent(ClientContext context, SemanticEvent event) {
      if (event.type == SemanticEvent.INPUT_RESET) {
         this.clear();
      } else if (this.hits > 0 && context.ready() && context.player().isEntityAlive()
            && context.minecraft().currentScreen == null && !context.minecraft().gameSettings.hideGUI
            && this.comboTarget != null && this.comboTarget.worldObj == context.world()
            && context.world().getEntityByID(this.comboTarget.getEntityId()) == this.comboTarget) {
         this.draw(context, event, RenderAccess.now());
      }
   }

   private double timeout() {
      return this.number("combo_timeout") / 1000.0;
   }

   private void draw(ClientContext context, SemanticEvent event, double now) {
      double remaining = this.timeout() - (now - this.lastHitAt);
      if (remaining <= 0) return;

      RenderAccess.Frame frame = RenderAccess.frame(context, event);
      if (frame == null) return;

      Entity target = this.comboTarget;
      double partial = event.timerRenderPartialTicks;
      double x = target.prevPosX + (target.posX - target.prevPosX) * partial;
      double y = target.prevPosY + (target.posY - target.prevPosY) * partial;
      double z = target.prevPosZ + (target.posZ - target.prevPosZ) * partial;
      RenderMath.Projection anchor = frame.project(
         x - event.cameraX, y + target.height + .5 + this.number("height_offset") - event.cameraY,
         z - event.cameraZ);
      if (anchor == null || anchor.x < 0 || anchor.x > frame.width || anchor.y < 0 || anchor.y > frame.height) return;

      float fadeIn = (float)Math.min(1, (now - this.firstHitAt) / .10);
      float fadeOut = (float)Math.min(1, remaining / .22);
      float opacity = RenderMath.smooth(Math.max(0, Math.min(fadeIn, fadeOut)));
      if (opacity <= 0) return;

      float hitProgress = RenderMath.smooth((float)Math.min(1, (now - this.lastHitAt) / .14));
      float screenScale = RenderMath.clamp(.75F, 2.0F, frame.height / 900);
      float size = (36 + Math.min(8, this.hits - 1)) * screenScale * this.number("size") / 100;
      float rise = hitProgress * 5 * screenScale;
      int color = Math.round(opacity * 255) << 24
         | mixColor(colorAt(Math.max(1, this.hits - 1)), colorAt(this.hits), hitProgress);

      DrawPlan plan = new DrawPlan().canvas();
      plan.canvasText(this.hitText, anchor.x, anchor.y - rise, color, size, 18, CanvasFonts.COMBO_STYLE);
      RenderAccess.submit(event, plan);
   }

   private static int colorAt(int hits) {
      for (int i = 1; i < COLOR_HITS.length; i++) {
         if (hits <= COLOR_HITS[i]) {
            float progress = (float)(hits - COLOR_HITS[i - 1]) / (COLOR_HITS[i] - COLOR_HITS[i - 1]);
            return mixColor(COLORS[i - 1], COLORS[i], progress);
         }
      }
      return COLORS[COLORS.length - 1];
   }

   private static int mixColor(int from, int to, float progress) {
      int result = 0;
      for (int shift = 0; shift <= 16; shift += 8) {
         int first = from >> shift & 255;
         int second = to >> shift & 255;
         result |= Math.round(RenderMath.lerp(first, second, progress)) << shift;
      }
      return result;
   }

   @Override
   protected void onDisable(ClientContext context) {
      this.clear();
   }

   @Override
   public void onWorldUnload(ClientContext context) {
      this.clear();
   }

   private void clear() {
      this.pendingTarget = null;
      this.comboTarget = null;
      this.hits = 0;
   }
}
