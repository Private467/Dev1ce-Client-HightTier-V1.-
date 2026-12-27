package dev.dev1ce.module.render;

import dev.dev1ce.client.ClientContext;
import dev.dev1ce.client.event.SemanticEvent;
import dev.dev1ce.client.render.hook.GlStateScope;
import dev.dev1ce.client.target.RelationshipService;
import dev.dev1ce.module.CatalogModule;
import dev.dev1ce.module.ModuleCategory;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Random;
import net.minecraft.client.particle.EntityCrit2FX;
import net.minecraft.client.particle.EntityFX;
import net.minecraft.client.multiplayer.WorldClient;
import net.minecraft.client.renderer.ActiveRenderInfo;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.OpenGlHelper;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.WorldRenderer;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.util.EnumParticleTypes;
import net.minecraft.util.ResourceLocation;
import org.lwjgl.opengl.GL11;

public final class HitParticlesModule extends CatalogModule {
   private static final ResourceLocation TEXTURE = new ResourceLocation("textures/particle/particles.png");
   private static final int[] NO_ARGUMENTS = new int[0];
   private static final int LIMIT = 256;
   private final EntityCrit2FX.MagicFactory factory = new EntityCrit2FX.MagicFactory();
   private final List<EntityFX> particles = new ArrayList<>();
   private final Random random = new Random();
   private WorldClient world;
   private Entity lastTarget;
   private int lastBurstTick;

   public HitParticlesModule() {
      super("hitparticles", "Hit Particles", ModuleCategory.RENDER);
   }

   public void onPlayerAttack(ClientContext c, Entity target) {
      if (!c.inputReady() || c.minecraft().currentScreen != null || !(target instanceof EntityLivingBase)
            || !target.isEntityAlive() || target.worldObj != c.world() || !RelationshipService.hostile(target)) return;
      if (this.world != c.world()) this.clear();
      this.world = c.world();
      int tick = c.player().ticksExisted;
      if (target == this.lastTarget && tick - this.lastBurstTick < 2) return;
      this.lastTarget = target;
      this.lastBurstTick = tick;
      int count = Math.min(Math.round(this.number("amount")), LIMIT - this.particles.size());
      for (int i = 0; i < count; i++) {
         double x = this.random.nextDouble() * 2.0 - 1.0;
         double y = this.random.nextDouble() * 2.0 - 1.0;
         double z = this.random.nextDouble() * 2.0 - 1.0;
         EntityFX particle = this.factory.getEntityFX(EnumParticleTypes.CRIT_MAGIC.getParticleID(), this.world,
            target.posX + x * target.width * 0.5,
            target.getEntityBoundingBox().minY + target.height * (0.5 + y * 0.25),
            target.posZ + z * target.width * 0.5, x * 0.25, y * 0.25 + 0.1, z * 0.25, NO_ARGUMENTS);
         if (particle != null) this.particles.add(particle);
      }
   }

   @Override
   public void onClientTick(ClientContext c) {
      if (!c.ready() || this.world != c.world()) {
         this.clear();
         return;
      }
      for (Iterator<EntityFX> iterator = this.particles.iterator(); iterator.hasNext();) {
         EntityFX particle = iterator.next();
         particle.onUpdate();
         if (particle.isDead) iterator.remove();
      }
   }

   @Override
   public boolean listens(int type) {
      return type == 6 || type == SemanticEvent.INPUT_RESET;
   }

   @Override
   public void onEvent(ClientContext c, SemanticEvent event) {
      if (event.type == SemanticEvent.INPUT_RESET) {
         this.clear();
         return;
      }
      if (this.particles.isEmpty() || !c.ready() || this.world != c.world()) return;
      Entity view = c.minecraft().getRenderViewEntity();
      if (view == null) return;
      double oldX = EntityFX.interpPosX, oldY = EntityFX.interpPosY, oldZ = EntityFX.interpPosZ;
      try (GlStateScope ignored = GlStateScope.open()) {
         EntityFX.interpPosX = event.cameraX;
         EntityFX.interpPosY = event.cameraY;
         EntityFX.interpPosZ = event.cameraZ;
         GlStateManager.setActiveTexture(OpenGlHelper.defaultTexUnit);
         GlStateManager.enableTexture2D();
         GlStateManager.enableDepth();
         GlStateManager.depthMask(false);
         GlStateManager.enableAlpha();
         GlStateManager.alphaFunc(516, 0.003921569F);
         GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
         c.minecraft().getTextureManager().bindTexture(TEXTURE);
         int matrixMode = GL11.glGetInteger(GL11.GL_MATRIX_MODE);
         GlStateManager.setActiveTexture(OpenGlHelper.lightmapTexUnit);
         GlStateManager.matrixMode(GL11.GL_TEXTURE);
         GlStateManager.pushMatrix();
         try {
            c.minecraft().entityRenderer.enableLightmap();
            Tessellator tessellator = Tessellator.getInstance();
            WorldRenderer buffer = tessellator.getWorldRenderer();
            buffer.begin(GL11.GL_QUADS, DefaultVertexFormats.PARTICLE_POSITION_TEX_COLOR_LMAP);
            for (EntityFX particle : this.particles) {
               particle.renderParticle(buffer, view, event.timerRenderPartialTicks, ActiveRenderInfo.getRotationX(),
                  ActiveRenderInfo.getRotationXZ(), ActiveRenderInfo.getRotationZ(), ActiveRenderInfo.getRotationYZ(), ActiveRenderInfo.getRotationXY());
            }
            tessellator.draw();
         } finally {
            GlStateManager.setActiveTexture(OpenGlHelper.lightmapTexUnit);
            GlStateManager.matrixMode(GL11.GL_TEXTURE);
            GlStateManager.popMatrix();
            GlStateManager.matrixMode(matrixMode);
         }
      } finally {
         EntityFX.interpPosX = oldX;
         EntityFX.interpPosY = oldY;
         EntityFX.interpPosZ = oldZ;
      }
   }

   private void clear() {
      this.particles.clear();
      this.lastTarget = null;
      this.world = null;
   }

   @Override
   protected void onDisable(ClientContext c) { this.clear(); }

   @Override
   public void onWorldUnload(ClientContext c) { this.clear(); }
}
