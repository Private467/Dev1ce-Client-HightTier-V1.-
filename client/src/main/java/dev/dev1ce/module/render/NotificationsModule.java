package dev.dev1ce.module.render;

import dev.dev1ce.client.ClientContext;
import dev.dev1ce.client.event.SemanticEvent;
import dev.dev1ce.client.gui.RenderModuleAccess;
import dev.dev1ce.client.render.DrawPlan;
import dev.dev1ce.client.render.ModernNotifications;
import dev.dev1ce.client.render.NotificationQueue;
import dev.dev1ce.client.render.RenderAccess;
import dev.dev1ce.client.render.RenderConstants;
import dev.dev1ce.client.render.RenderEventPayload;
import dev.dev1ce.client.render.hook.RenderHooks;
import dev.dev1ce.module.CatalogModule;
import dev.dev1ce.module.Module;
import dev.dev1ce.module.ModuleCategory;
import dev.dev1ce.setting.ColorSetting;

public final strictfp class NotificationsModule extends CatalogModule {
   private final NotificationQueue queue = new NotificationQueue();

   public NotificationsModule() {
      super("notifications", "Notifications", ModuleCategory.RENDER);
   }

   @Override
   public strictfp boolean listens(int t) {
      return t == 5 || t == 9 || t == 10 || t == 11 || t == 12 || t == 19;
   }

   public strictfp NotificationQueue queue() {
      return this.queue;
   }

   private strictfp boolean category(Module module) {
      switch (RenderModuleAccess.category(module)) {
         case 0:
            return this.flag("show_combat");
         case 1:
            return this.flag("show_move");
         case 2:
            return this.flag("show_visual");
         case 3:
            return this.flag("show_block");
         case 4:
            return this.flag("show_utility");
         default:
            return true;
      }
   }

   public strictfp void stateChanged(Module module, boolean enabled) {
      if (module == this) {
         if (!enabled) {
            this.queue.clearMessages();
         }
      } else if ((RenderModuleAccess.observedFlags(module) & 16) == 0
         && ((RenderModuleAccess.observedFlags(module) & 2) == 0 || !this.flag("hide_bind_only"))
         && (!module.isHoldBinding() || !this.flag("hide_hold_notifs"))
         && this.category(module)) {
         this.queue.state(module.getDisplayName(), enabled);
      }
   }

   public strictfp int advance(ClientContext c, float elapsed, int flags) {
      return this.queue.advance(elapsed, flags, this.flag("hide_ingame"));
   }

   public strictfp void configAction(int kind, String label) {
      if (kind != 2) {
         String action = RenderConstants.pointerText(1384336 + 8 * kind);
         this.queue.append(0, action + " " + (label == null ? RenderConstants.text(1384368) : label));
      }
   }

   public strictfp void message(int code, String message) {
      this.queue.append(2, message == null ? RenderConstants.text(1384424).replace("%d", Integer.toString(code)) : message);
   }

   public strictfp void friendChanged(boolean added) {
      this.queue.append(1, added ? "Friend added" : "Friend removed");
   }

   @Override
   public strictfp void onEvent(ClientContext c, SemanticEvent e) {
      RenderEventPayload payload = RenderEventPayload.get(e);
      if (e.type == 11 && payload != null) {
         this.configAction(payload.action, payload.profileName);
      } else if (e.type == 12 && payload != null) {
         this.message(payload.errorCode, payload.message);
      } else if (e.type == 19 && payload != null) {
         this.friendChanged(payload.friendAdded);
      } else if (e.type == 5 && e.module != null) {
         this.stateChanged(e.module, e.enabled);
      } else if (e.type == 9 && payload != null) {
         payload.redrawFlags = this.advance(c, (float)e.elapsedSeconds, payload.redrawFlags);
      } else if (e.type == 10) {
         if (!this.flag("hide_ingame")) {
            RenderAccess.submit(e, this.plan(e.renderWidth, e.renderHeight));
         }
      }
   }

   public strictfp DrawPlan plan(float width, float height) {
      DrawPlan p = new DrawPlan().canvas();
      int position = this.choice("notification_position");
      boolean right = (position & 1) != 0;
      boolean bottom = position >= 2;
      float y = bottom ? height - ModernNotifications.MARGIN - ModernNotifications.HEIGHT : ModernNotifications.TOP;
      if (bottom && right && RenderHooks.injectionNoticeVisible()) {
         y -= ModernNotifications.INJECTION_HEIGHT + 8;
      }
      ColorSetting.Value accent = this.accent();
      for (NotificationQueue.Message message : this.queue.messages()) {
         if (y < 0 || y + ModernNotifications.HEIGHT > height) break;
         float opacity = Math.max(0, NotificationQueue.opacity(message.age));
         float slide = (1 - opacity) * 16;
         float edge = right ? width - ModernNotifications.MARGIN + slide : ModernNotifications.MARGIN - slide;
         ModernNotifications.draw(p, message.text, message.kind == 2, edge, y, right,
            opacity, accent, 1 - message.age / 5.0F);
         y += (bottom ? -1 : 1) * ModernNotifications.ROW_SPACING * opacity;
      }
      return p;
   }

   public ColorSetting.Value accent() {
      return this.color("notification_color");
   }

   @Override
   protected strictfp void onDisable(ClientContext c) {
      this.queue.clearMessages();
   }

   @Override
   public strictfp void onWorldUnload(ClientContext c) {
      this.queue.clearAll();
   }
}
