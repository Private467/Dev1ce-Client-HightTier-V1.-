package dev.dev1ce.client.gui;

import dev.dev1ce.client.event.SemanticEvent;
import dev.dev1ce.client.gui.profile.ProfileServices;
import dev.dev1ce.client.gui.settings.HatModuleSettings;
import dev.dev1ce.client.input.KeyState;
import dev.dev1ce.client.input.MinecraftInputAdapter;
import dev.dev1ce.client.input.NativeKeyMap;
import dev.dev1ce.client.render.RenderEventPayload;
import dev.dev1ce.client.render.hook.GlStateScope;
import dev.dev1ce.client.render.hook.StreamOverlay;
import dev.dev1ce.inject.Platform;
import dev.dev1ce.module.Module;
import dev.dev1ce.module.ModuleManager;
import dev.dev1ce.module.catalog.ModuleCatalog;
import dev.dev1ce.module.render.GuiModule;
import dev.dev1ce.module.render.SkinChangerModule;
import dev.dev1ce.setting.BooleanSetting;
import dev.dev1ce.setting.ChoiceSetting;
import dev.dev1ce.setting.ColorSetting;
import dev.dev1ce.setting.NumberSetting;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import javax.imageio.ImageIO;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.IntConsumer;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.OpenGlHelper;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.texture.ITextureObject;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.util.ResourceLocation;
import org.lwjgl.input.Mouse;
import org.lwjgl.opengl.ContextCapabilities;
import org.lwjgl.opengl.Display;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GLContext;

import static dev.dev1ce.inject.NativeBridge.*;

public final class ClickGuiScreen extends GuiScreen {
   private static final int CATEGORY = 0, END_CATEGORY = 1, MODULE = 2, END_MODULE = 3;
   private static final int COLUMN = 4, END_COLUMN = 5, NEXT_COLUMN = 6, PUSH_ID = 7, POP_ID = 8;
   private static final String[] GROUPS = {"Combat", "Utility", "Legit", "Render"};
   private static final int PROFILES_TAB = 4;

   private final ModuleManager manager;
   private final GuiModule module;
   private final Module esp;
   private final ProfileServices.Host profiles;
   private final HatModuleSettings settings;
   private final Map<Integer, List<Module>> pages = new HashMap<>();
   private List<ProfileServices.Record> profileRows = Collections.emptyList();
   private boolean refreshProfiles = true;
   private Object bindingOwner;
   private IntConsumer binding;
   private boolean openPrompt;
   private String prompt;
   private Runnable confirmation;
   private boolean unloadRequested;
   private final float[] appearance = new float[3];
   private boolean appearanceDirty;
   private DynamicTexture menuBrand;
   private boolean brandAttempted;

   public ClickGuiScreen(ModuleManager manager, GuiModule module) {
      this.manager = manager;
      this.module = module;
      this.esp = manager.find("player_esp");
      this.profiles = manager.input().profiles();
      this.settings = new HatModuleSettings(manager, this::showMessage);
      for (int page=0; page<GROUPS.length; page++) {
         List<Module> entries = new ArrayList<>();
         for (String name : ModuleCatalog.menuModules(page)) {
            Module entry = manager.find(name);
            if (entry == null) throw new IllegalStateException("Missing menu module " + name);
            entries.add(entry);
         }
         this.pages.put(page, entries);
      }
   }

   @Override
   public boolean doesGuiPauseGame() {
      return false;
   }

   @Override
   public void initGui() {
      this.allowUserInput = ((BooleanSetting)this.module.findSetting("allow_input")).isEnabled();
   }

   @Override
   public void drawScreen(int mouseX, int mouseY, float partialTicks) {
      initGui();
      int width = this.mc.displayWidth;
      int height = this.mc.displayHeight;
      if (width <= 0 || height <= 0 || !Display.isVisible()) {
         return;
      }
      try (StreamOverlay.Scope output = StreamOverlay.route(this.mc)) {
         if (output == null) return;
         this.drawMenu(width, height);
      }
      if (this.unloadRequested) {
         this.unloadRequested = false;
         this.manager.shutdown();
      }
   }

   private void drawMenu(int width, int height) {
      ColorSetting.Value accent = this.module.accent();
      this.appearance[0] = accent.red;
      this.appearance[1] = accent.green;
      this.appearance[2] = accent.blue;
      NumberSetting menuSize = (NumberSetting)this.module.findSetting("ui_size");
      int previousMenuSize = (int)menuSize.doubleValue();
      hatAppearance(true, this.appearance, previousMenuSize);

      try (GlStateScope ignored = GlStateScope.open()) {
         ContextCapabilities caps = GLContext.getCapabilities();
         int program = caps.OpenGL20 ? GL11.glGetInteger(GL20.GL_CURRENT_PROGRAM) : 0;
         int array = caps.OpenGL15 ? GL11.glGetInteger(GL15.GL_ARRAY_BUFFER_BINDING) : 0;
         int index = caps.OpenGL15 ? GL11.glGetInteger(GL15.GL_ELEMENT_ARRAY_BUFFER_BINDING) : 0;
         try {
            if (program != 0) {
               GL20.glUseProgram(0);
            }
            if (caps.OpenGL15) {
               GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, 0);
               GL15.glBindBuffer(GL15.GL_ELEMENT_ARRAY_BUFFER, 0);
            }
            GlStateManager.setActiveTexture(OpenGlHelper.lightmapTexUnit);
            GlStateManager.disableTexture2D();
            GlStateManager.setActiveTexture(OpenGlHelper.defaultTexUnit);
            if (caps.OpenGL13) {
               GL13.glClientActiveTexture(GL13.GL_TEXTURE0);
            }
            ResourceLocation steve = DefaultPlayerSkin.getDefaultSkinLegacy();
            this.mc.getTextureManager().bindTexture(steve);
            ITextureObject skin = this.mc.getTextureManager().getTexture(steve);
            int texture = skin == null ? 0 : skin.getGlTextureId();
            int flags = (espFlag("show_2d_box") ? 1 : 0) | (espFlag("filled") ? 2 : 0) | (espFlag("show_health_bar") ? 4 : 0);
            if (((ChoiceSetting)this.esp.findSetting("mode")).index() == 1) {
               flags |= 8;
            }
            int color = ((ChoiceSetting)this.esp.findSetting("color_mode")).index() == 0 ? 0xFFFFFFFF
               : ((ColorSetting)this.esp.findSetting("color_enemies")).get().argb();
            float scale = this.module.scale() * (this.module.wide() ? 1.1F : 1.0F);
            hatFrame(this, width, height, Mouse.getX(), height - Mouse.getY() - 1, texture, flags, color,
               this.menuBrandTexture(), scale, ((NumberSetting)this.esp.findSetting("line_width")).floatValue(), Display.isActive());
         } finally {
            if (caps.OpenGL15) {
               GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, array);
               GL15.glBindBuffer(GL15.GL_ELEMENT_ARRAY_BUFFER, index);
            }
            if (program != 0) {
               GL20.glUseProgram(program);
            }
         }
      }
      int nextSize = hatAppearance(false, this.appearance, (int)menuSize.doubleValue());
      if (nextSize != previousMenuSize) {
         menuSize.set((double)nextSize);
         this.appearanceDirty = true;
      }
      if (accent.red != this.appearance[0] || accent.green != this.appearance[1] || accent.blue != this.appearance[2]) {
         ((ColorSetting)this.module.findSetting("accent_color")).set(new ColorSetting.Value(this.appearance[0],this.appearance[1],this.appearance[2]));
         this.appearanceDirty = true;
      }
      if (this.appearanceDirty && !Mouse.isButtonDown(0)) {
         this.appearanceDirty = false;
         this.manager.configurationSession().controlChanged();
         this.manager.persist();
      }
   }

   private int menuBrandTexture() {
      return 0;
   }

   private boolean espFlag(String key) {
      return ((BooleanSetting)this.esp.findSetting(key)).isEnabled();
   }

   // JNI callback while the new ImGui content panel is active.
   public void drawHatPage(int tab, int subtab) {
      if (tab == PROFILES_TAB) {
         drawProfiles();
      } else {
         this.refreshProfiles = true;
         List<Module> entries = this.pages.getOrDefault(tab, Collections.emptyList());
         int split = (entries.size() + 1) / 2;
         drawColumn(GROUPS[tab], entries.subList(0, split), tab, subtab, false);
         hatContainer(NEXT_COLUMN, null);
         drawColumn(GROUPS[tab], entries.subList(split, entries.size()), tab, subtab, true);
      }
      if (this.prompt != null) {
         int result = hatConfirm(this.prompt, this.openPrompt, this.confirmation != null);
         this.openPrompt = false;
         if (result != 0) {
            Runnable run = this.confirmation;
            this.prompt = null;
            this.confirmation = null;
            if (result == 1 && run != null) {
               run.run();
            }
         }
      }
   }

   private void drawColumn(String title, List<Module> entries, int tab, int subtab, boolean right) {
      hatContainer(COLUMN, null);
      try {
         boolean visible = hatContainer(CATEGORY, title);
         try {
            if (!visible) {
               return;
            }
            if (!right && tab == 3) {
               simpleSection("ESP PREVIEW", () -> {
                  if (hatButton("Show / hide preview")) {
                     hatTogglePreview();
                  }
               });
            }
            for (Module entry : entries) {
               drawModule(entry);
            }
            if (right && tab == 3) {
               simpleSection("SESSION", () -> {
                  if (hatButton("Unload")) {
                     showPrompt("Unload the client?", () -> this.unloadRequested = true);
                  }
               });
            }
         } finally {
            hatContainer(END_CATEGORY, null);
         }
      } finally {
         hatContainer(END_COLUMN, null);
      }
   }

   private void drawModule(Module entry) {
      int flags = entry.descriptorFlags();
      String bindingLabel = (flags & 1) == 0 ? KeyState.displayName(entry.getBinding()) : null;
      boolean toggle = hatModule(entry.getDisplayName(), bindingLabel, entry.isEnabled(), (flags & 2) == 0);
      try {
         if (toggle) {
            try {
               this.manager.toggle(entry);
            } catch (IllegalArgumentException failure) {
               showMessage(failure.getMessage());
            }
         }
         if (!hatVisible()) {
            return;
         }
         {
            if ((flags & 1) == 0) {
               binding(entry, entry.getBinding(), key -> {
                  this.manager.setBinding(entry, key);
                  if (key == 0 && (flags & 8) == 0) {
                     entry.setHoldBinding(false);
                  }
                  this.manager.persist();
               });
               if ((flags & 8) == 0 && entry.getBinding() != 0) {
                  boolean hold = hatCheck("Hold", entry.isHoldBinding());
                  if (hold != entry.isHoldBinding()) {
                     entry.setHoldBinding(hold);
                     this.manager.persist();
                  }
               }
            }
            this.settings.draw(entry);
            if (entry instanceof SkinChangerModule && entry.isEnabled()) {
               SkinChangerModule skin = (SkinChangerModule)entry;
               hatText(skin.status());
               if (skin.hasCustomSource() && hatButton("Reload skin")) skin.reload();
            }
         }
      } finally {
         hatContainer(END_MODULE, null);
      }
   }

   private static void simpleSection(String title, Runnable contents) {
      hatContainer(MODULE, title);
      try {
         if (hatVisible()) {
            contents.run();
         }
      } finally {
         hatContainer(END_MODULE, null);
      }
   }

   private void drawProfiles() {
      if (this.refreshProfiles) {
         try {
            this.profileRows = this.profiles.records();
         } catch (IOException error) {
            this.profileRows = this.profiles.snapshot();
            profileError(error);
         }
         this.refreshProfiles = false;
      }
      profileColumn("Configuration", () -> {
         String active = this.profiles.current();
         hatText(active == null ? "Default profile" : active + (this.profiles.pending() ? " *" : ""));
         String name = hatEdit("New profile name", "");
         if (name != null && !name.trim().isEmpty()) {
            profileAction(1, name.trim(), false);
         }
         if (hatButton("Reset to defaults")) {
            showPrompt("Load the default settings?", () -> profileAction(0, null, false));
         }
         if (hatButton("Open profile folder")) {
            profileAction(2, null, false);
         }
         if (hatButton("Refresh")) {
            this.refreshProfiles = true;
         }
      });
      hatContainer(NEXT_COLUMN, null);
      profileColumn("Profiles", () -> {
         if (this.profileRows.isEmpty()) {
            hatText("No saved profiles");
         }
         for (ProfileServices.Record record : this.profileRows) {
            simpleSection(record.name, () -> {
               boolean builtIn = ProfileServices.isBuiltIn(record.name);
               hatText(builtIn ? "Built-in preset" : record.date);
               binding(record.name, record.binding, key -> {
                  this.profiles.bind(record.name, key);
                  record.binding = key;
               });
               if (hatButton("Load")) {
                  showPrompt("Load " + record.name + "?", () -> profileAction(0, record.name, false));
               }
               if (!builtIn && hatButton("Overwrite")) {
                  showPrompt("Overwrite " + record.name + "?", () -> profileAction(1, record.name, true));
               }
               if (!builtIn && hatButton("Delete")) {
                  showPrompt("Delete " + record.name + "?", () -> profileAction(3, record.name, false));
               }
            });
         }
      });
   }

   private void profileColumn(String title, Runnable contents) {
      hatContainer(COLUMN, null);
      try {
         boolean visible = hatContainer(CATEGORY, title);
         try {
            if (visible) {
               if (title.equals("Profiles")) {
                  contents.run();
               } else {
                  simpleSection("FILES", contents);
               }
            }
         } finally {
            hatContainer(END_CATEGORY, null);
         }
      } finally {
         hatContainer(END_COLUMN, null);
      }
   }

   private void profileAction(int action, String name, boolean overwrite) {
      try {
         switch (action) {
            case 0: this.profiles.load(name); break;
            case 1: this.profiles.save(name, overwrite); break;
            case 2: this.profiles.explore(); break;
            case 3: this.profiles.delete(name); break;
            default: throw new IllegalArgumentException("Invalid profile action");
         }
         SemanticEvent event = new SemanticEvent(11);
         RenderEventPayload payload = RenderEventPayload.attach(event);
         payload.action = action;
         payload.profileName = name;
         try {
            this.manager.dispatch(event);
         } finally {
            RenderEventPayload.detach(event);
         }
         this.refreshProfiles = true;
      } catch (IOException error) {
         profileError(error);
      }
   }

   private void profileError(IOException error) {
      SemanticEvent event = new SemanticEvent(12);
      RenderEventPayload payload = RenderEventPayload.attach(event);
      payload.errorCode = error instanceof ProfileServices.Failure ? ((ProfileServices.Failure)error).code : 1;
      payload.message = error.getMessage();
      try {
         this.manager.dispatch(event);
      } finally {
         RenderEventPayload.detach(event);
      }
      showMessage(error.getMessage());
   }

   private void binding(Object owner, int key, IntConsumer apply) {
      if (hatBind(KeyState.displayName(key), owner.equals(this.bindingOwner))) {
         this.bindingOwner = owner;
         this.binding = apply;
      }
   }

   private void showMessage(String message) {
      showPrompt(message, null);
   }

   private void showPrompt(String text, Runnable accept) {
      this.prompt = text == null ? "Operation failed" : text;
      this.openPrompt = true;
      this.confirmation = accept;
   }

   public boolean input(int kind, int key, boolean pressed, boolean changed, int x, int y, int character, float wheel) {
      if (kind == 2 && pressed && changed) {
         if (key == NativeKeyMap.MENU_F8) {
            this.manager.requestEnabled(this.module, false);
            return true;
         }
         if (this.binding != null && key != 0) {
            IntConsumer apply = this.binding;
            this.binding = null;
            this.bindingOwner = null;
            apply.accept(NativeKeyMap.capturedId(key));
            return true;
         }
         if ((key == this.module.getBinding() || key == 87) && !hatTyping()) {
            this.manager.requestEnabled(this.module, false);
            return true;
         }
      }
      hatInput(kind, key, pressed, x, y, character, wheel);
      return kind != 2 || !this.allowUserInput || key <= 5 || hatTyping();
   }

   @Override
   public void onGuiClosed() {
      this.binding = null;
      this.bindingOwner = null;
      if (this.menuBrand != null) {
         this.menuBrand.deleteGlTexture();
         this.menuBrand = null;
      }
      this.brandAttempted = false;
      hatClose();
      if (this.module.isEnabled()) {
         this.manager.requestEnabled(this.module, false);
      }
   }

   @Override
   public void handleMouseInput() throws IOException {
      MinecraftInputAdapter.mouse(this.manager);
      super.handleMouseInput();
   }

   @Override
   public void handleKeyboardInput() throws IOException {
      if ((MinecraftInputAdapter.keyboard(this.manager) & 0xFF) == 0) {
         super.handleKeyboardInput();
      } else {
         this.mc.dispatchKeypresses();
      }
   }
}

