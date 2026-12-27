package dev.dev1ce;

import dev.dev1ce.client.event.ClientEventBridge;
import dev.dev1ce.client.gui.GuiAppearance;
import dev.dev1ce.client.gui.profile.ProfileServices;
import dev.dev1ce.client.hook.GameHooks;
import dev.dev1ce.config.ConfigStore;
import dev.dev1ce.config.InitialSettings;
import dev.dev1ce.inject.ReloadState;
import dev.dev1ce.module.CoreModules;
import dev.dev1ce.module.ModuleManager;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import net.minecraft.client.Minecraft;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

public final class Dev1ceMod {
   public static final String MOD_ID = "dev1ce";
   public static final String NAME = "dev1ce";
   public static final String VERSION = "0.5.0-settings";
   private ModuleManager modules;
   private ConfigStore config;
   private final Logger logger = LogManager.getLogger("dev1ce");

   public void preInitialize() {
      this.modules = new ModuleManager();
      CoreModules.register(this.modules);
      InitialSettings.applyMissing(this.modules);
      GuiAppearance.configureMissing(this.modules.find("GUI"));
      GameHooks.install(this.modules);
      Path base = dev1ceDirectory();
      Path configPath = base.resolve("dev1ce.json");

      try {
         Files.createDirectories(base);
      } catch (IOException var5) {
         this.logger.error("Could not create the configuration directory", var5);
      }

      this.config = new ConfigStore(configPath);
      this.modules.input().profiles(this.config, new ProfileServices.FilesHost(this.modules, base.resolve("profiles"), this.config));
      this.modules.setPersistence(new Runnable() {
         @Override
         public void run() {
            Dev1ceMod.this.saveConfiguration();
         }
      });

      try {
         this.config.load(this.modules);
      } catch (IOException var4) {
         this.logger.error("Could not load Dev1ce configuration", var4);
      }
   }

   public void initialize() {
      ClientEventBridge.install(new ClientEventBridge(this.modules));
      this.modules.persist();
      Thread hook = new Thread(new Runnable() {
         @Override
         public void run() {
            Dev1ceMod.this.modules.persistOnExit();
         }
      }, "dev1ce-config-save");
      ReloadState.replaceHook(hook);
   }

   public ModuleManager modules() {
      return this.modules;
   }

   public static Path dev1ceDirectory() {
      String home = System.getProperty("user.home");
      return home != null && !home.isEmpty() ? Paths.get(home).resolve(".dev1ce") : Minecraft.getMinecraft().mcDataDir.toPath().resolve("config");
   }

   private void saveConfiguration() {
      try {
         this.config.save(this.modules);
      } catch (IOException var2) {
         this.logger.error("Could not save Dev1ce configuration", var2);
      }
   }
}
