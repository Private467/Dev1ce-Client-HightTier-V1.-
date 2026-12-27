package dev.dev1ce.client.render.hook;

import dev.dev1ce.client.ClientContext;
import dev.dev1ce.client.event.SemanticEvent;
import dev.dev1ce.client.render.RenderAccess;
import dev.dev1ce.client.render.RenderEventPayload;
import dev.dev1ce.module.Module;
import dev.dev1ce.module.ModuleManager;
import dev.dev1ce.module.render.GuiModule;
import dev.dev1ce.module.render.PlayerEspModule;
import dev.dev1ce.setting.BooleanSetting;
import net.minecraft.block.Block;
import net.minecraft.block.state.IBlockState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.util.BlockPos;
import net.minecraft.world.World;
import org.lwjgl.opengl.GL11;

public final strictfp class RenderHooks {
   private static ModuleManager modules;
   private static PlayerEspModule playerEsp;
   private static EntityLivingBase chamsEntity;
   private static MinecraftUiSurface uiSurface;
   private static UiFrameDriver uiFrames;
   private static double noticeUntil = Double.NEGATIVE_INFINITY;

   public static void injectionSucceeded() {
      noticeUntil = RenderAccess.now() + 5.0;
   }

   public static boolean injectionNoticeVisible() {
      return noticeUntil != Double.NEGATIVE_INFINITY && RenderAccess.now() < noticeUntil;
   }

   public static float injectionRemaining() { return (float)Math.max(0, Math.min(1, (noticeUntil - RenderAccess.now()) / 5.0)); }

   private RenderHooks() {
   }

   public static strictfp void install(ModuleManager manager) {
      if (manager != null && modules != manager) {
         if (uiSurface != null) {
            clear();
         }
      }
      modules = manager;
      Module gui = manager == null ? null : manager.find("gui");
      StreamOverlay.install(gui == null ? null : (BooleanSetting)gui.findSetting("streamproof"));
      Module esp = manager == null ? null : manager.find("player_esp");
      playerEsp = esp instanceof PlayerEspModule ? (PlayerEspModule)esp : null;
      chamsEntity = null;
      uiFrames = new UiFrameDriver(-1.0, 0, false, true);
   }

   public static strictfp void beginLivingRender(EntityLivingBase entity) {
      if (chamsEntity == null && modules != null) {
         PlayerEspModule esp = playerEsp;
         if (esp != null && esp.shouldRenderChams(modules.context(), entity)) {
            chamsEntity = entity;
            GL11.glEnable(32823);
            GL11.glPolygonOffset(1.0F, -1100000.0F);
         }
      }
   }

   public static strictfp void endLivingRender(EntityLivingBase entity) {
      if (chamsEntity != null && chamsEntity == entity) {
         chamsEntity = null;
         GL11.glPolygonOffset(1.0F, 1100000.0F);
         GL11.glDisable(32823);
      }
   }

   public static strictfp void beforeDisplay() {
      if (modules != null) {
         Minecraft game = modules.context().minecraft();
         if (!overlaysAllowed(game)) {
            uiFrames.hide();
            return;
         }
         if (injectionNoticeVisible() || hasListeners(10)) {
            try (StreamOverlay.Scope output = StreamOverlay.route(game)) {
               if (output == null) {
                  uiFrames.hide();
                  return;
               }
               if (uiSurface == null) {
                  uiSurface = new MinecraftUiSurface(modules);
               }

               Module gui = modules.find("gui");
               double scale = gui != null && gui.findSetting("scale").isConfigured() ? (double)((GuiModule)gui).scale() : 1.0;
               uiFrames.frame(uiSurface, game.displayWidth, game.displayHeight, scale, RenderAccess.now());
            }
         } else {
            uiFrames.hide();
         }
      }
   }

   public static boolean overlaysAllowed(Minecraft game) {
      return game != null && game.currentScreen == null;
   }

   public static strictfp boolean hasListeners(int type) {
      if (modules == null) {
         return false;
      } else {
         for (Module module : modules.all()) {
            if (module.isEnabled() && module.listens(type)) {
               return true;
            }
         }

         return false;
      }
   }

   public static strictfp double canvasScale() {
      return uiSurface == null ? 1.0 : uiSurface.canvasScale();
   }

   public static strictfp void renderWorldOverlays(float partial) {
      if (modules != null && overlaysAllowed(modules.context().minecraft())
            && modules.context().ready() && (hasListeners(6) || hasListeners(7))) {
         ClientContext context = modules.context();
         Minecraft game = context.minecraft();
         Entity view = game.getRenderViewEntity();
         if (view != null) {
            try (StreamOverlay.Scope output = StreamOverlay.route(game)) {
               if (output != null) drawWorldOverlays(game, view, partial, output.isPrivate());
            }
         }
      }
   }

   private static void drawWorldOverlays(Minecraft game, Entity view, float partial, boolean privateOutput) {
            SemanticEvent world = worldEvent(6, view, partial, game.displayWidth, game.displayHeight);
            GlStateScope state = GlStateScope.open();
            int previousMatrix = GL11.glGetInteger(2976);
            GL11.glMatrixMode(5889);
            GL11.glPushMatrix();
            GL11.glMatrixMode(5888);
            GL11.glPushMatrix();

            try {
               GlStateManager.disableDepth();
               GlStateManager.disableTexture2D();
               GlStateManager.disableLighting();
               GlStateManager.disableFog();
               GlStateManager.disableAlpha();
               GlStateManager.disableCull();
               GlStateManager.depthMask(false);
               GlStateManager.enableBlend();
               if (privateOutput) GlStateManager.tryBlendFuncSeparate(770, 771, 1, 771);
               else GlStateManager.blendFunc(770, 771);
               GL11.glEnable(2848);
               if (hasListeners(6)) {
                  modules.dispatch(world);
               }

               if (hasListeners(7)) {
                  RenderAccess.captureWorldProjection();
                  GL11.glMatrixMode(5889);
                  GL11.glLoadIdentity();
                  GL11.glOrtho(0.0, (double)game.displayWidth, (double)game.displayHeight, 0.0, -3000.0, 3000.0);
                  GL11.glMatrixMode(5888);
                  GL11.glLoadIdentity();
                  modules.dispatch(worldEvent(7, view, partial, game.displayWidth, game.displayHeight));
               }
            } finally {
               GL11.glMatrixMode(5888);
               GL11.glPopMatrix();
               GL11.glMatrixMode(5889);
               GL11.glPopMatrix();
               GL11.glMatrixMode(previousMatrix);
               state.close();
            }
   }

   public static strictfp SemanticEvent worldEvent(int type, Entity view, float partial, int width, int height) {
      SemanticEvent event = new SemanticEvent(type);
      double fraction = (double)partial;
      event.cameraX = fraction * (view.posX - view.prevPosX) + view.prevPosX;
      event.cameraY = fraction * (view.posY - view.prevPosY) + view.prevPosY;
      event.cameraZ = (view.posZ - view.prevPosZ) * fraction + view.prevPosZ;
      event.timerRenderPartialTicks = partial;
      event.renderWidth = (float)width;
      event.renderHeight = (float)height;
      return event;
   }

   public static strictfp void beforeSetBlock(World world, BlockPos position, IBlockState state) {
      blockEvent(world, 2, position.getX(), position.getY(), position.getZ(), Block.getIdFromBlock(state.getBlock()));
   }

   public static strictfp void afterUnloadChunk(int x, int z) {
      blockEvent(localWorld(), 0, x, 0, z, 0);
   }

   public static strictfp void afterInvalidate(World world, int firstX, int firstZ) {
      blockEvent(world, 1, firstX >> 4, 0, firstZ >> 4, 0);
   }

   private static strictfp World localWorld() {
      return modules == null ? null : modules.context().world();
   }

   private static strictfp void blockEvent(World world, int kind, int x, int y, int z, int identifier) {
      if (modules != null && world != null && world == localWorld() && modules.context().minecraft().isCallingFromMinecraftThread()) {
         SemanticEvent event = new SemanticEvent(20);
         RenderEventPayload payload = RenderEventPayload.attach(event);
         payload.regionKind = kind;
         payload.world = world;
         payload.x = x;
         payload.y = y;
         payload.z = z;
         payload.blockId = identifier;

         try {
            modules.dispatch(event);
         } finally {
            RenderEventPayload.detach(event);
         }
      }
   }

   public static strictfp void clear() {
      try {
         try {
            try {
               if (uiSurface != null) uiSurface.close();
            } finally {
               RenderAccess.releaseCanvasResources();
            }
         } finally {
            StreamOverlay.close();
         }
      } finally {
         noticeUntil = Double.NEGATIVE_INFINITY;
         playerEsp = null;
         chamsEntity = null;
         uiSurface = null;
         uiFrames = new UiFrameDriver(-1.0, 0, false, true);
         RenderAccess.clearProjection();
      }
   }
}
