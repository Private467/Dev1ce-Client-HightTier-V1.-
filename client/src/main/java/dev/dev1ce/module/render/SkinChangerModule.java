package dev.dev1ce.module.render;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.dev1ce.client.ClientContext;
import dev.dev1ce.inject.Platform;
import dev.dev1ce.module.CatalogModule;
import dev.dev1ce.module.ModuleCategory;
import dev.dev1ce.setting.ChoiceSetting;
import dev.dev1ce.setting.BooleanSetting;
import dev.dev1ce.setting.TextSetting;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.Base64;
import java.util.Iterator;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.MemoryCacheImageInputStream;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.AbstractClientPlayer;
import net.minecraft.client.renderer.ImageBufferDownload;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.texture.TextureUtil;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.entity.player.EnumPlayerModelParts;
import net.minecraft.util.ResourceLocation;

public final class SkinChangerModule extends CatalogModule {
   private static final int STEVE = 0, ALEX = 1, PLAYER = 2, PNG = 3;
   private static final int NORMAL_MODEL = 1, SLIM_MODEL = 2;
   private static final int MAX_PNG_BYTES = 512 * 1024;
   private static final ResourceLocation CUSTOM_SKIN = new ResourceLocation("dev1ce", "skin_override");
   private static final ResourceLocation LOCAL_CAPE = new ResourceLocation("dev1ce", "local_cape");
   private static final ResourceLocation ALEX_SKIN = new ResourceLocation("textures/entity/alex.png");
   private static SkinChangerModule active;

   private final ChoiceSetting source = (ChoiceSetting)this.findSetting("source");
   private final TextSetting playerName = (TextSetting)this.findSetting("player_name");
   private final TextSetting pngPath = (TextSetting)this.findSetting("png_path");
   private final ChoiceSetting model = (ChoiceSetting)this.findSetting("model");
   private final ChoiceSetting bodyModel = (ChoiceSetting)this.findSetting("body_model");
   private final BooleanSetting showCape = (BooleanSetting)this.findSetting("local_cape");
   private final ThreadPoolExecutor loader = new ThreadPoolExecutor(0, 1, 5, TimeUnit.SECONDS,
      new ArrayBlockingQueue<>(1), task -> {
         Thread thread = new Thread(task, "Dev1ce Skin Loader");
         thread.setDaemon(true);
         return thread;
      });

   private Minecraft game;
   private ResourceLocation skin;
   private DynamicTexture texture;
   private DynamicTexture capeTexture;
   private boolean capeLoadFailed;
   private String skinType = "default";
   private String status = "Waiting for a world.";
   private int requestedSource = -1;
   private String requestedValue = "";
   private boolean requestedSlim;
   private FutureTask<LoadedSkin> pending;
   private String cachedName = "";
   private LoadedSkin cachedSkin;
   // Accessed only by the single loader worker.
   private long retryAfter;

   public SkinChangerModule() {
      super("skinchanger", "Skin Changer", ModuleCategory.RENDER);
   }

   public String status() { return this.status; }

   public boolean hasCustomSource() { return this.source.index() >= PLAYER; }

   @Override
   public boolean settingVisible(String key) {
      return !"model".equals(key) || this.bodyModel.index() == 0;
   }

   @Override
   public boolean afterSettingControl(String key, ClientContext context) {
      if (this.source.index() == PNG && "png_path".equals(key)) {
         this.requestedSource = -1;
      }
      return super.afterSettingControl(key, context);
   }

   public void reload() {
      this.requestedSource = -1;
      this.cachedSkin = null;
   }

   public static ResourceLocation skinOverride(AbstractClientPlayer player) {
      SkinChangerModule module = active;
      return module != null && module.game != null && player == module.game.thePlayer ? module.skin : null;
   }

   public static String modelOverride(AbstractClientPlayer player) {
      SkinChangerModule module = active;
      if (module == null || module.game == null || module.skin == null || player != module.game.thePlayer) return null;
      switch (module.bodyModel.index()) {
         case NORMAL_MODEL: return "default";
         case SLIM_MODEL: return "slim";
         default: return module.skinType;
      }
   }

   public static boolean hasOverride(AbstractClientPlayer player) {
      return skinOverride(player) != null;
   }

   private static boolean hasLocalCape(AbstractClientPlayer player) {
      SkinChangerModule module = active;
      return module != null && module.game != null && player == module.game.thePlayer && module.capeTexture != null;
   }

   public static ResourceLocation capeLayerTexture(AbstractClientPlayer player) {
      return hasLocalCape(player) ? LOCAL_CAPE : player.getLocationCape();
   }

   public static boolean capeLayerWearing(AbstractClientPlayer player, EnumPlayerModelParts part) {
      return part == EnumPlayerModelParts.CAPE && hasLocalCape(player) || player.isWearing(part);
   }

   public static boolean capeLayerHasInfo(AbstractClientPlayer player) {
      return hasLocalCape(player) || player.hasPlayerInfo();
   }

   @Override
   protected void onEnable(ClientContext context) {
      this.game = context.minecraft();
      active = this;
   }

   @Override
   protected void onDisable(ClientContext context) {
      if (active == this) active = null;
      this.reset();
      this.game = null;
   }

   @Override
   public void onWorldUnload(ClientContext context) {
      this.reset();
   }

   @Override
   public void onClientTickStart(ClientContext context) {
      if (!context.ready()) return;
      this.updateCape();
      int selected = this.source.index();
      String value = selected == PLAYER ? this.playerName.get() : selected == PNG ? this.pngPath.get() : "";
      boolean slim = selected == PNG && this.model.index() == 1;
      if (selected != this.requestedSource || !value.equals(this.requestedValue) || slim != this.requestedSlim) {
         this.requestedSource = selected;
         this.requestedValue = value;
         this.requestedSlim = slim;
         this.request(selected, value, slim);
      }
      if (this.pending == null || !this.pending.isDone()) return;
      FutureTask<LoadedSkin> completed = this.pending;
      this.pending = null;
      try {
         LoadedSkin loaded = completed.get();
         this.apply(loaded);
         if (selected == PLAYER) {
            this.cachedName = value;
            this.cachedSkin = loaded;
         }
      } catch (ExecutionException failure) {
         Throwable cause = failure.getCause();
         this.status = cause instanceof IOException ? cause.getMessage() : "Could not load this skin.";
      } catch (InterruptedException interrupted) {
         Thread.currentThread().interrupt();
         this.status = "Skin load interrupted.";
      }
   }

   private void updateCape() {
      if (!this.showCape.isEnabled()) {
         this.releaseCape();
         this.capeLoadFailed = false;
      } else if (this.capeTexture == null && !this.capeLoadFailed) {
         BufferedImage image;
         try (InputStream stream = Platform.resource("/assets/dev1ce/default_cape.png")) {
            if (stream == null) throw new IOException("Missing bundled cape");
            image = ImageIO.read(stream);
            int width = image == null ? 0 : image.getWidth();
            if (width < 64 || width > 2048 || width % 2 != 0 || image.getHeight() != width / 2) {
               throw new IOException("Invalid bundled cape");
            }
         } catch (IOException error) {
            this.capeLoadFailed = true;
            this.status = "Could not load the bundled cape.";
            return;
         }
         DynamicTexture cape = new DynamicTexture(image);
         if (this.game.getTextureManager().loadTexture(LOCAL_CAPE, cape)) {
            cape.setBlurMipmap(true, false);
            this.capeTexture = cape;
         } else {
            cape.deleteGlTexture();
            this.capeLoadFailed = true;
         }
      }
   }

   private void releaseCape() {
      if (this.capeTexture != null) {
         this.game.getTextureManager().loadTexture(LOCAL_CAPE, TextureUtil.missingTexture);
         this.capeTexture.deleteGlTexture();
         this.capeTexture = null;
      }
   }

   private void request(int source, String value, boolean slim) {
      this.cancelLoad();
      if (source == STEVE || source == ALEX) {
         this.releaseTexture();
         this.skin = source == ALEX ? ALEX_SKIN : DefaultPlayerSkin.getDefaultSkinLegacy();
         this.skinType = source == ALEX ? "slim" : "default";
         this.status = source == ALEX ? "Alex applied." : "Steve applied.";
         return;
      }
      if (source == PLAYER && !value.matches("[A-Za-z0-9_]{1,16}")) {
         this.status = "Enter a valid Minecraft player name.";
         return;
      }
      if (source == PNG && value.isEmpty()) {
         this.status = "Enter a path to a 64x64 or 64x32 PNG.";
         return;
      }
      if (source == PLAYER && this.cachedSkin != null && this.cachedName.equalsIgnoreCase(value)) {
         this.apply(this.cachedSkin);
         return;
      }
      File directory = this.game.mcDataDir;
      this.status = "Loading skin...";
      this.pending = new FutureTask<>(() -> source == PLAYER ? this.downloadSkin(value) : readLocal(directory, value, slim));
      this.loader.execute(this.pending);
   }

   private void apply(LoadedSkin loaded) {
      if (this.texture == null) {
         DynamicTexture candidate = new DynamicTexture(loaded.image);
         if (!this.game.getTextureManager().loadTexture(CUSTOM_SKIN, candidate)) {
            candidate.deleteGlTexture();
            this.status = "Could not register the skin texture.";
            return;
         }
         this.texture = candidate;
      } else {
         loaded.image.getRGB(0, 0, 64, 64, this.texture.getTextureData(), 0, 64);
         this.texture.updateDynamicTexture();
      }
      this.skin = CUSTOM_SKIN;
      this.skinType = loaded.slim ? "slim" : "default";
      this.status = "Applied: " + loaded.label;
   }

   private void releaseTexture() {
      if (this.texture != null) {
         // 1.8.9 deleteTexture does not remove the map entry. Drop the reference as well.
         this.game.getTextureManager().loadTexture(CUSTOM_SKIN, TextureUtil.missingTexture);
         this.texture.deleteGlTexture();
         this.texture = null;
      }
   }

   private void cancelLoad() {
      if (this.pending != null) {
         this.pending.cancel(true);
         this.loader.remove(this.pending);
         this.pending = null;
      }
   }

   private void reset() {
      this.cancelLoad();
      this.skin = null;
      this.releaseTexture();
      this.releaseCape();
      this.requestedSource = -1;
      this.status = "Waiting for a world.";
   }

   private LoadedSkin downloadSkin(String name) throws IOException {
      if (this.retryAfter != 0 && System.nanoTime() - this.retryAfter < 0) {
         throw new IOException("Minecraft skin lookup is rate limited. Try later or use a PNG.");
      }
      JsonObject account = json(this.fetch("https://api.mojang.com/users/profiles/minecraft/" + name, 16 * 1024));
      String id = account.get("id").getAsString();
      if (!id.matches("[0-9a-fA-F]{32}")) throw new IOException("Invalid Minecraft profile response.");
      JsonObject profile = json(this.fetch("https://sessionserver.mojang.com/session/minecraft/profile/" + id, 64 * 1024));
      for (JsonElement item : profile.getAsJsonArray("properties")) {
         JsonObject property = item.getAsJsonObject();
         if (!"textures".equals(property.get("name").getAsString())) continue;
         JsonObject textures = json(Base64.getDecoder().decode(property.get("value").getAsString())).getAsJsonObject("textures");
         if (textures == null || !textures.has("SKIN")) break;
         JsonObject skin = textures.getAsJsonObject("SKIN");
         String url = skin.get("url").getAsString();
         if (!url.matches("https?://textures\\.minecraft\\.net/texture/[0-9a-fA-F]{32,64}")) {
            throw new IOException("The profile returned an unsupported texture URL.");
         }
         JsonObject metadata = skin.getAsJsonObject("metadata");
         boolean slim = metadata != null && metadata.has("model") && "slim".equals(metadata.get("model").getAsString());
         return new LoadedSkin(decodePng(this.fetch(url.replaceFirst("^http:", "https:"), MAX_PNG_BYTES)), slim, name);
      }
      throw new IOException("This player has no custom skin.");
   }

   private byte[] fetch(String url, int limit) throws IOException {
      if (Thread.currentThread().isInterrupted()) throw new IOException("Skin load cancelled.");
      HttpURLConnection connection = (HttpURLConnection)new URL(url).openConnection();
      connection.setInstanceFollowRedirects(false);
      connection.setConnectTimeout(4000);
      connection.setReadTimeout(4000);
      try {
         int code = connection.getResponseCode();
         if (code == 429) {
            this.retryAfter = System.nanoTime() + TimeUnit.SECONDS.toNanos(60);
            throw new IOException("Minecraft skin lookup is rate limited. Try later or use a PNG.");
         }
         if (code == 204 || code == 404) throw new IOException("Minecraft profile or texture not found.");
         if (code != 200) throw new IOException("Minecraft skin lookup failed (HTTP " + code + ").");
         try (InputStream input = connection.getInputStream()) {
            return readLimited(input, limit);
         }
      } finally {
         connection.disconnect();
      }
   }

   private static JsonObject json(byte[] data) {
      return new JsonParser().parse(new String(data, StandardCharsets.UTF_8)).getAsJsonObject();
   }

   private static LoadedSkin readLocal(File directory, String value, boolean slim) throws IOException {
      String location = value.trim();
      // Explorer's Copy as path includes surrounding double quotes.
      if (location.length() >= 2 && location.startsWith("\"") && location.endsWith("\"")) {
         location = location.substring(1, location.length() - 1);
      }
      if (location.isEmpty()) throw new IOException("Enter a path to a 64x64 or 64x32 PNG.");

      Path path;
      try {
         path = directory.toPath().resolve(location).normalize();
      } catch (InvalidPathException invalid) {
         throw new IOException("Invalid PNG path. Paste the full file path.");
      }
      if (!Files.isRegularFile(path)) {
         throw new IOException("PNG file not found. Check the full file path.");
      }
      byte[] data;
      try (InputStream input = Files.newInputStream(path)) {
         data = readLimited(input, MAX_PNG_BYTES);
      } catch (java.nio.file.AccessDeniedException denied) {
         throw new IOException("Minecraft cannot read this PNG file.");
      }
      return new LoadedSkin(decodePng(data), slim, path.getFileName().toString());
   }

   private static byte[] readLimited(InputStream input, int limit) throws IOException {
      ByteArrayOutputStream data = new ByteArrayOutputStream();
      byte[] buffer = new byte[4096];
      long start = System.nanoTime();
      int count;
      while ((count = input.read(buffer)) != -1) {
         if (Thread.currentThread().isInterrupted() || System.nanoTime() - start > TimeUnit.SECONDS.toNanos(10)) {
            throw new IOException("Skin load interrupted or timed out.");
         }
         if (data.size() + count > limit) throw new IOException("Skin file or profile response is too large.");
         data.write(buffer, 0, count);
      }
      return data.toByteArray();
   }

   private static BufferedImage decodePng(byte[] data) throws IOException {
      try (MemoryCacheImageInputStream input = new MemoryCacheImageInputStream(new ByteArrayInputStream(data))) {
         Iterator<ImageReader> readers = ImageIO.getImageReaders(input);
         if (!readers.hasNext()) throw new IOException("Invalid PNG skin.");
         ImageReader reader = readers.next();
         try {
            if (!"PNG".equalsIgnoreCase(reader.getFormatName())) throw new IOException("Skin must be a PNG.");
            reader.setInput(input, true, true);
            int height = reader.getHeight(0);
            if (reader.getWidth(0) != 64 || (height != 64 && height != 32)) {
               throw new IOException("Skin must be 64x64 or 64x32 pixels.");
            }
            BufferedImage image = new ImageBufferDownload().parseUserSkin(reader.read(0));
            if (image == null) throw new IOException("Invalid PNG skin.");
            return image;
         } finally {
            reader.dispose();
         }
      }
   }

   private static final class LoadedSkin {
      final BufferedImage image;
      final boolean slim;
      final String label;

      LoadedSkin(BufferedImage image, boolean slim, String label) {
         this.image = image;
         this.slim = slim;
         this.label = label;
      }
   }
}
