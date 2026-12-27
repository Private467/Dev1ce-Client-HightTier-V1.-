package dev.dev1ce.client.render.hook;

import dev.dev1ce.inject.NativeBridge;
import dev.dev1ce.inject.Platform;
import dev.dev1ce.setting.BooleanSetting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.OpenGlHelper;
import net.minecraft.client.renderer.texture.TextureUtil;
import org.lwjgl.opengl.ContextCapabilities;
import org.lwjgl.opengl.Display;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GLContext;

/** Routes Dev1ce drawings to a transparent FBO, never to the captured game buffer. */
public final class StreamOverlay {
   private static final int FRAMEBUFFER_BINDING = 0x8CA6;
   private static final int READ_FRAMEBUFFER_BINDING = 0x8CAA;
   private static final int DRAW_FRAMEBUFFER = 0x8CA9;
   private static final int READ_FRAMEBUFFER = 0x8CA8;
   private static final int PIXEL_PACK_BUFFER = 0x88EB;
   private static final int PIXEL_PACK_BUFFER_BINDING = 0x88ED;
   private static final Scope GAME_BUFFER = new Scope(null, null);
   private static BooleanSetting setting;
   private static boolean inFrame, protectedFrame, attempted, ready, drawn, nativeTouched, reported;
   private static int framebuffer = -1, texture = -1, width, height;
   private static long glContext;

   private StreamOverlay() {}

   static void install(BooleanSetting enabled) {
      close();
      setting = enabled;
   }

   public static boolean active() {
      return protectedFrame || setting != null && setting.isEnabled();
   }

   public static void beginFrame() {
      protectedFrame = setting != null && setting.isEnabled();
      inFrame = true;
      attempted = ready = drawn = false;
      if (!protectedFrame && nativeTouched) close();
   }

   public static Scope route(Minecraft game) {
      if (!active()) return GAME_BUFFER;
      if (!inFrame || !protectedFrame) return null;
      if (!attempted) {
         attempted = true;
         ready = prepare(game);
      }
      if (!ready) return null;

      Binding binding = new Binding();
      GlStateScope state = GlStateScope.open();
      Scope scope = new Scope(state, binding);
      try {
         binding.bind(framebuffer);
         GL11.glViewport(0, 0, width, height);
         GlStateManager.colorMask(true, true, true, true);
         if (!drawn) {
            boolean scissor = GL11.glIsEnabled(GL11.GL_SCISSOR_TEST);
            GL11.glDisable(GL11.GL_SCISSOR_TEST);
            GL11.glClearColor(0, 0, 0, 0);
            GL11.glClear(GL11.GL_COLOR_BUFFER_BIT);
            if (scissor) GL11.glEnable(GL11.GL_SCISSOR_TEST);
            drawn = true;
         }
         return scope;
      } catch (RuntimeException failure) {
         ready = false;
         scope.close();
         report(failure);
         return null;
      }
   }

   private static boolean prepare(Minecraft game) {
      if (!OpenGlHelper.framebufferSupported || !Display.isCreated() || !Display.isVisible()
            || !Display.isActive() || Display.isFullscreen()) return false;
      nativeTouched = true;
      long context = NativeBridge.streamOverlayPrepare(game.displayWidth, game.displayHeight);
      if (context == 0L) return false;
      if (glContext != context) {
         // IDs from a destroyed GL context cannot be deleted in its replacement.
         framebuffer = texture = -1;
         glContext = context;
      }
      if (framebuffer != -1 && width == game.displayWidth && height == game.displayHeight) return true;

      width = game.displayWidth;
      height = game.displayHeight;
      boolean complete = false;
      try (GlStateScope ignored = GlStateScope.open(); Binding binding = new Binding()) {
         deleteBuffer();
         framebuffer = OpenGlHelper.glGenFramebuffers();
         texture = TextureUtil.glGenTextures();
         if (framebuffer <= 0 || texture <= 0) return false;
         GlStateManager.bindTexture(texture);
         GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_NEAREST);
         GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_NEAREST);
         GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGBA8, width, height, 0,
            GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, (java.nio.ByteBuffer)null);
         binding.bind(framebuffer);
         OpenGlHelper.glFramebufferTexture2D(OpenGlHelper.GL_FRAMEBUFFER,
            OpenGlHelper.GL_COLOR_ATTACHMENT0, GL11.GL_TEXTURE_2D, texture, 0);
         complete = OpenGlHelper.glCheckFramebufferStatus(OpenGlHelper.GL_FRAMEBUFFER)
            == OpenGlHelper.GL_FRAMEBUFFER_COMPLETE;
         return complete;
      } catch (RuntimeException failure) {
         report(failure);
         return false;
      } finally {
         if (!complete) deleteBuffer();
      }
   }

   public static boolean endFrame(boolean show) {
      boolean required = inFrame ? protectedFrame : active();
      try {
         if (!nativeTouched) return !required;
         if (!show || !inFrame || !ready || !drawn || !Display.isActive()) {
            NativeBridge.streamOverlayHide();
            return !required;
         }
         try (Binding binding = new Binding()) {
            binding.bind(framebuffer);
            ContextCapabilities capabilities = GLContext.getCapabilities();
            boolean packBuffers = capabilities.OpenGL21 || capabilities.GL_ARB_pixel_buffer_object;
            int previousPack = packBuffers ? GL11.glGetInteger(PIXEL_PACK_BUFFER_BINDING) : 0;
            if (previousPack != 0) GL15.glBindBuffer(PIXEL_PACK_BUFFER, 0);
            try {
               return NativeBridge.streamOverlayPresent();
            } finally {
               if (previousPack != 0) GL15.glBindBuffer(PIXEL_PACK_BUFFER, previousPack);
            }
         }
      } catch (RuntimeException failure) {
         NativeBridge.streamOverlayHide();
         report(failure);
         return false;
      } finally {
         inFrame = protectedFrame = false;
      }
   }

   static void close() {
      if (nativeTouched) {
         long current = NativeBridge.streamOverlayClose();
         if (current != 0L && current == glContext) deleteBuffer();
      }
      framebuffer = texture = -1;
      glContext = 0;
      nativeTouched = ready = drawn = attempted = reported = false;
   }

   private static void deleteBuffer() {
      if (framebuffer > 0) OpenGlHelper.glDeleteFramebuffers(framebuffer);
      if (texture > 0) TextureUtil.deleteTexture(texture);
      framebuffer = texture = -1;
   }

   private static void report(RuntimeException failure) {
      if (!reported) {
         reported = true;
         Platform.log("Streamproof: private framebuffer unavailable", failure);
      }
   }

   private static final class Binding implements AutoCloseable {
      private final int draw = GL11.glGetInteger(FRAMEBUFFER_BINDING);
      private final int read;

      Binding() {
         ContextCapabilities capabilities = GLContext.getCapabilities();
         read = capabilities.OpenGL30 || capabilities.GL_ARB_framebuffer_object
            ? GL11.glGetInteger(READ_FRAMEBUFFER_BINDING) : draw;
      }

      void bind(int target) {
         OpenGlHelper.glBindFramebuffer(OpenGlHelper.GL_FRAMEBUFFER, target);
      }

      @Override
      public void close() {
         if (draw == read) {
            bind(draw);
         } else {
            OpenGlHelper.glBindFramebuffer(DRAW_FRAMEBUFFER, draw);
            OpenGlHelper.glBindFramebuffer(READ_FRAMEBUFFER, read);
         }
      }
   }

   public static final class Scope implements AutoCloseable {
      private final GlStateScope state;
      private final Binding binding;

      private Scope(GlStateScope state, Binding binding) {
         this.state = state;
         this.binding = binding;
      }

      public boolean isPrivate() {
         return binding != null;
      }

      @Override
      public void close() {
         if (binding != null) {
            try {
               binding.close();
            } finally {
               state.close();
            }
         }
      }
   }
}
