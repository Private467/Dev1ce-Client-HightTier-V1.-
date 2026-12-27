package dev.dev1ce.client.input;

import dev.dev1ce.client.command.GuiMenuCommand;
import dev.dev1ce.client.event.SemanticEvent;
import dev.dev1ce.client.gui.ClickGuiScreen;
import dev.dev1ce.client.gui.profile.ProfileServices;
import dev.dev1ce.client.render.RenderEventPayload;
import dev.dev1ce.config.ConfigStore;
import dev.dev1ce.config.ModuleConfiguration;
import dev.dev1ce.module.Module;
import dev.dev1ce.module.ModuleManager;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Objects;
import java.util.logging.Level;
import java.util.logging.Logger;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiChat;

public final class InputRouter implements InputQuery.Host {
   private final ModuleManager modules;
   private final BindingInput keys = new BindingInput();
   private final InputQuery query = new InputQuery(this.keys);
   private ConfigStore configuration;
   private ProfileServices.Host profiles;

   public InputRouter(ModuleManager modules) {
      this.modules = modules;
   }

   public void profiles(ConfigStore configuration, ProfileServices.Host profiles) {
      this.configuration = Objects.requireNonNull(configuration);
      this.profiles = Objects.requireNonNull(profiles);
   }

   public ProfileServices.Host profiles() {
      if (this.profiles == null) {
         throw new IllegalStateException("Profile file service has not been installed");
      } else {
         return this.profiles;
      }
   }

   public int input(InputQuery.Request request) {
      try {
         return this.query.query(request, this);
      } catch (IllegalArgumentException var3) {
         this.report(var3);
         return 0;
      }
   }

   @Override
   public boolean environmentAvailable() {
      return this.modules.context().minecraft() != null;
   }

   @Override
   public int dispatch(InputQuery.Request request, boolean unchanged) {
      Minecraft mc = this.modules.context().minecraft();
      if (mc == null) {
         return 0;
      }
      if (mc.currentScreen instanceof ClickGuiScreen) {
         int ch = 0;
         if (request.utf8 != null && request.utf8.length > 0) {
            String decoded = new String(request.utf8, StandardCharsets.UTF_8);
            if (!decoded.isEmpty()) {
               ch = decoded.charAt(0);
            }
         }
         boolean consumed = ((ClickGuiScreen)mc.currentScreen).input(
            request.type, request.key, request.requested == 1, !unchanged, request.x, request.y, ch, request.wheel
         );
         return consumed ? 1 : 0;
      }
      if (mc.currentScreen instanceof GuiChat && request.type == 2 && !unchanged) {
         if (GuiMenuCommand.handle(mc.currentScreen, request.key, request.requested == 1, this.modules)) {
            return 1;
         }
      }
      if (mc.inGameHasFocus && request.type == 2 && !unchanged && request.requested == 1 && request.key == NativeKeyMap.MENU_F8) {
         Module gui = this.modules.find("GUI");
         if (gui != null && (gui.getBinding() == 0 || gui.getBinding() == NativeKeyMap.MENU_F8)) {
            this.modules.requestEnabled(gui, !gui.isEnabled());
            return 1;
         }
      }
      return 0;
   }

   @Override
   public boolean ready() {
      return this.modules.context().minecraft().inGameHasFocus;
   }

   @Override
   public boolean guiEnabled() {
      Minecraft mc = this.modules.context().minecraft();
      return mc != null && mc.currentScreen instanceof ClickGuiScreen;
   }

   @Override
   public boolean moduleBindings(int key, byte requested) {
      boolean accepted = this.keys.dispatch(this.modules, key, requested == 1);
      if (accepted) {
         this.modules.persist();
      }

      return accepted;
   }

   @Override
   public void profileBindings(int key, byte requested) {
      if (requested == 1) {
         if (this.configuration == null) {
            throw new IllegalStateException("Configuration service has not been installed");
         } else {
            for (ModuleConfiguration.ProfileBinding binding : this.configuration.profileBindings()) {
               if (binding.binding == key) {
                  try {
                     this.profiles().load(binding.name);
                     SemanticEvent event = new SemanticEvent(11);
                     RenderEventPayload payload = RenderEventPayload.attach(event);
                     payload.action = 0;
                     payload.profileName = binding.name;

                     try {
                        this.modules.dispatch(event);
                     } finally {
                        RenderEventPayload.detach(event);
                     }
                  } catch (IOException var11) {
                     this.report(var11);
                  }
               }
            }
         }
      }
   }

   public void clear() {
      this.keys.clear();
   }

   private void report(Exception failure) {
      SemanticEvent event = new SemanticEvent(12);
      RenderEventPayload payload = RenderEventPayload.attach(event);
      payload.errorCode = failure instanceof ProfileServices.Failure ? ((ProfileServices.Failure)failure).code : 1;
      payload.message = failure.getMessage();

      try {
         this.modules.dispatch(event);
      } finally {
         RenderEventPayload.detach(event);
      }

      Logger.getLogger("dev1ce").log(Level.WARNING, "Input action could not be applied", (Throwable)failure);
   }
}
