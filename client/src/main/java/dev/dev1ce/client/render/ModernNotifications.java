package dev.dev1ce.client.render;

import dev.dev1ce.client.render.font.CanvasFonts;
import dev.dev1ce.setting.ColorSetting;

/** Compact translucent notifications with a separate module-state caption. */
public final class ModernNotifications {
   public static final float MARGIN = 20;
   public static final float TOP = 62;
   public static final float ROW_SPACING = 56;
   public static final float INJECTION_HEIGHT = 52;
   private static final ColorSetting.Value SUCCESS = new ColorSetting.Value(.12F, 1F, .22F);
   private static final ColorSetting.Value ENABLED = new ColorSetting.Value(.47F, .78F, .42F);
   private static final ColorSetting.Value DISABLED = new ColorSetting.Value(.84F, .48F, .48F);
   private static final ColorSetting.Value WARNING = new ColorSetting.Value(.91F, .72F, .48F);
   public static final float HEIGHT = 48;
   private static final float FONT_SIZE = 13;

   private ModernNotifications() { }

   public static void draw(DrawPlan plan, String text, boolean warning, float edge, float y, boolean right, float opacity, ColorSetting.Value accent, float remaining) {
      if (opacity <= 0) return;
      try (CanvasFonts.GuiFaceScope ignored = CanvasFonts.guiFace()) {
         float alphaAmount = Math.min(1, opacity);
         int alpha = Math.round(255 * alphaAmount) << 24;
         String enabledPrefix = RenderConstants.text(1384300) + " ";
         String disabledPrefix = RenderConstants.text(1384308) + " ";
         String title = text;
         String caption = "";
         boolean isEnabled = false;
         boolean isDisabled = false;
         if (!warning && text.startsWith(enabledPrefix)) {
            title = text.substring(enabledPrefix.length());
            caption = "Enabled";
            isEnabled = true;
         } else if (!warning && text.startsWith(disabledPrefix)) {
            title = text.substring(disabledPrefix.length());
            caption = "Disabled";
            isDisabled = true;
         }

         float width = Math.max(176, 52 + CanvasFonts.width(title, 1, FONT_SIZE));
         float x = right ? edge - width : edge;
         plan.color(.045F, .05F, .045F, .56F * alphaAmount).rect(x, y, width, HEIGHT, 9);

         float cx = x + 19;
         float cy = caption.isEmpty() ? y + 18.5F : y + 20;
         ColorSetting.Value badge = warning ? WARNING : isEnabled ? ENABLED : isDisabled ? DISABLED : accent;
         plan.color(badge, alphaAmount * .22F).rect(cx - 8, cy - 8, 16, 16, 8);
         plan.color(badge, alphaAmount).rect(cx - 6, cy - 6, 12, 12, 6);
         if (isEnabled) {
            plan.color(.035F, .18F, .055F, alphaAmount).lineWidth(1.8F)
               .line(cx - 3.0F, cy, cx - 0.8F, cy + 2.2F)
               .line(cx - 0.8F, cy + 2.2F, cx + 3.2F, cy - 2.4F)
               .lineWidth(1);
         } else if (isDisabled) {
            plan.color(.22F, .06F, .06F, alphaAmount).lineWidth(1.6F)
               .line(cx - 2.3F, cy - 2.3F, cx + 2.3F, cy + 2.3F)
               .line(cx + 2.3F, cy - 2.3F, cx - 2.3F, cy + 2.3F)
               .lineWidth(1);
         } else {
            plan.canvasText(warning ? "!" : "i", cx, cy, alpha | 0x1E1E20, 9, 18, 1);
         }

         int titleColor = alpha | (warning ? 0xE8B77A : 0xF3F5F3);
         if (caption.isEmpty()) {
            plan.canvasText(title, x + 35, y + 18.5F, titleColor, FONT_SIZE, 17, 1);
         } else {
            plan.canvasText(title, x + 35, y + 14.5F, titleColor, FONT_SIZE, 17, 1);
            plan.canvasText(caption, x + 35, y + 27.5F, alpha | (isEnabled ? 0x78C86A : 0xD77B7B), 10.5F, 17);
         }

         float progress = Math.max(0, Math.min(1, remaining));
         float barLength = (width - 48) * progress;
         if (barLength > 0) {
            float end = x + width - 13;
            float barY = y + HEIGHT - 9;
            plan.color(badge, alphaAmount * .22F).rect(end - barLength, barY - 1, barLength, 5, 2.5F);
            plan.color(badge, alphaAmount * .92F).rect(end - barLength, barY, barLength, 3, 1.5F);
         }
      }
   }
   public static void drawInjection(DrawPlan plan, float screenWidth, float screenHeight, float remaining) {
      float smooth = RenderMath.smooth(Math.min(1, Math.min((1 - remaining) * 24, remaining * 12)));
      if (smooth <= 0) return;
      float opacity = .85F * smooth;

      try (CanvasFonts.GuiFaceScope ignored = CanvasFonts.guiFace()) {
         String text = "Injected successfully";
         float width = 55 + CanvasFonts.width(text, 1, 18);
         float x = screenWidth - MARGIN - width + (1 - smooth) * 12;
         float y = screenHeight - MARGIN - INJECTION_HEIGHT;
         plan.color(.045F, .05F, .045F, .56F * opacity).rect(x, y, width, INJECTION_HEIGHT, 9);

         float cx = x + 20;
         float cy = y + 21;
         plan.color(SUCCESS, opacity * .22F).rect(cx - 9, cy - 9, 18, 18, 9);
         plan.color(SUCCESS, opacity).rect(cx - 7, cy - 7, 14, 14, 7);
         plan.color(.035F, .18F, .055F, opacity).lineWidth(2)
            .line(cx - 3.5F, cy, cx - 1, cy + 2.5F).line(cx - 1, cy + 2.5F, cx + 4, cy - 3).lineWidth(1);

         int alpha = Math.round(opacity * 255) << 24;
         plan.canvasText(text, x + 35, cy, alpha | 0xF3F5F3, 18, 17, 1);
         float progress = (width - 76) * remaining;
         if (progress > 0) {
            float end = x + width - 13;
            plan.color(SUCCESS, .22F * opacity).rect(end - progress, y + 39, progress, 7, 3.5F);
            plan.color(SUCCESS, opacity).rect(end - progress, y + 40, progress, 5, 2.5F);
         }
      }
   }
}
