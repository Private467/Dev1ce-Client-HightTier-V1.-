package dev.dev1ce.module.render;

import dev.dev1ce.client.ClientContext;
import dev.dev1ce.client.event.SemanticEvent;
import dev.dev1ce.client.input.InputActivity;
import dev.dev1ce.client.render.DrawPlan;
import dev.dev1ce.client.render.RenderAccess;
import dev.dev1ce.client.render.RenderEventPayload;
import dev.dev1ce.module.CatalogModule;
import dev.dev1ce.module.ModuleCategory;
import dev.dev1ce.setting.ColorSetting;
import net.minecraft.client.settings.GameSettings;

public final class KeystrokesModule extends CatalogModule {
   private final float[] fades = new float[7];
   public KeystrokesModule() {
      super("keystrokes", "Keystrokes", ModuleCategory.RENDER);
   }

   @Override
   public boolean listens(int type) { return type == 9 || type == 10; }

   @Override
   public void onEvent(ClientContext c, SemanticEvent e) {
      if (!c.ready() || c.minecraft().gameSettings.hideGUI) return;
      if (e.type == 9) {
         RenderEventPayload.get(e).redrawFlags |= 3;
         return;
      }
      float scale = this.number("scale"), width = 128 * scale, height = 162 * scale;
      float availableX = Math.max(0, e.renderWidth - width - 8), availableY = Math.max(0, e.renderHeight - height - 8);
      float x = 4 + availableX * this.number("x") / 100, y = 4 + availableY * this.number("y") / 100;
      GameSettings keys = c.minecraft().gameSettings;
      boolean focused = c.minecraft().currentScreen == null && c.minecraft().inGameHasFocus;
      long now = System.nanoTime();
      boolean movingBack = focused && c.player().movementInput.moveForward < 0.0F;
      boolean wTapReleased = InputActivity.sprintResetPulse(0, now) && c.player().movementInput.moveForward <= 0.0F;
      boolean[] down = {focused && !movingBack && !wTapReleased && keys.keyBindForward.isKeyDown(), focused && keys.keyBindLeft.isKeyDown(),
         focused && (movingBack || keys.keyBindBack.isKeyDown() || InputActivity.backTapPulse(now)), focused && keys.keyBindRight.isKeyDown(),
         focused && (keys.keyBindJump.isKeyDown() || c.player().movementInput.jump),
         focused && (keys.keyBindAttack.isKeyDown() || InputActivity.pulse(0,now)),
         focused && (keys.keyBindUseItem.isKeyDown() || InputActivity.pulse(1,now))};
      float blend = (float)(1.0 - Math.exp(-18.0 * Math.max(0.0, Math.min(0.1, e.elapsedSeconds))));
      for (int i=0;i<down.length;i++) this.fades[i] += ((down[i] ? 1 : 0)-this.fades[i])*blend;
      DrawPlan p = new DrawPlan().canvas().push().translate(x, y, 0).scale(scale, scale, 1);
      arrow(p, 0, 44, 0, 0, -1);
      arrow(p, 1, 0, 44, -1, 0);
      arrow(p, 2, 44, 44, 0, 1);
      arrow(p, 3, 88, 44, 1, 0);
      mouse(c, p, 5, "LMB", 0, InputActivity.cps(0, now));
      mouse(c, p, 6, "RMB", 66, InputActivity.cps(1, now));
      surface(p, 4, 0, 132, 128, 30);
      p.color(0, 0, 0, 0.55F).rect(45, 147, 42, 2, 0);
      float spaceShade = this.foreground(4);
      p.color(spaceShade, spaceShade, spaceShade, 1).rect(43, 146, 42, 2, 0);
      if (focused) {
         if (InputActivity.sprintResetPulse(0, now) || InputActivity.sprintResetPulse(2, now)) {
            resetMark(p, 44, 0, 40, 40);
         }
         if (InputActivity.backTapPulse(now) || InputActivity.sprintResetPulse(1, now)) {
            resetMark(p, 44, 44, 40, 40);
         }
         if (InputActivity.jumpResetPulse(now)) resetMark(p, 0, 132, 128, 30);
      }
      RenderAccess.submit(e, p.pop());
   }

   private void resetMark(DrawPlan p, float x, float y, float width, float height) {
      ColorSetting.Value accent = this.color("accent");
      p.color(accent.red, accent.green, accent.blue, 0.85F).rect(x + 6, y + height - 3, width - 12, 1, 0);
   }

   private void surface(DrawPlan p, int index, float x, float y, float width, float height) {
      float pressed = this.fades[index];
      float shade = 0.10F + pressed * 0.82F;
      float alpha = this.number("opacity") * (0.68F + pressed * 0.32F);
      p.color(shade, shade, shade, alpha).rect(x, y, width, height, 0);
   }

   private float foreground(int index) {
      return 1.0F - this.fades[index] * 0.9F;
   }

   private void arrow(DrawPlan p, int index, float x, float y, int dx, int dy) {
      surface(p, index, x, y, 40, 40);
      p.color(0, 0, 0, 0.55F);
      arrowShape(p, x + 21.5F, y + 21.5F, dx, dy);
      float shade = this.foreground(index);
      p.color(shade, shade, shade, 1);
      arrowShape(p, x + 20, y + 20, dx, dy);
   }

   private static void arrowShape(DrawPlan p, float x, float y, int dx, int dy) {
      // The shaft and each step of the arrowhead share the same pixel grid.
      arrowStrip(p, x, y, dx, dy, -7, 8, 2);
      for (int step = 0; step < 4; step++) {
         arrowStrip(p, x, y, dx, dy, 1 + step * 1.5F, 1.5F, 5 - step * 1.25F);
      }
   }

   private static void arrowStrip(DrawPlan p, float x, float y, int dx, int dy,
                                  float start, float length, float halfWidth) {
      float centerX = x + dx * (start + length / 2);
      float centerY = y + dy * (start + length / 2);
      float halfX = dx == 0 ? halfWidth : length / 2;
      float halfY = dy == 0 ? halfWidth : length / 2;
      p.rect(centerX - halfX, centerY - halfY, 2 * halfX, 2 * halfY, 0);
   }

   private void mouse(ClientContext c, DrawPlan p, int index, String label, float x, int cps) {
      surface(p, index, x, 88, 62, 40);
      boolean showCps = this.flag("show_cps");
      int shade = Math.min(254, Math.round(this.foreground(index) * 255));
      int color = 0xFF000000 | shade * 0x010101;
      pixelText(c, p, label, x + 31, showCps ? 101 : 108, 20, color);
      if (showCps) pixelText(c, p, cps + " CPS", x + 31, 118, 12, color);
   }

   private static void pixelText(ClientContext c, DrawPlan p, String label, float x, float y, float size, int color) {
      float factor = size / RenderAccess.textHeight(c);
      float width = RenderAccess.width(c, label) * factor;
      p.text(label, x - width / 2, y - size / 2, color, true, size);
   }

   @Override
   protected void onDisable(ClientContext c) { reset(); }

   @Override
   public void onWorldUnload(ClientContext c) { reset(); }

   private void reset() {
      java.util.Arrays.fill(this.fades,0);
      InputActivity.clear();
   }
}
