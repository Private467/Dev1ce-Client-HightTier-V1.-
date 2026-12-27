package dev.dev1ce.inject;

import com.google.common.util.concurrent.ListenableFuture;
import dev.dev1ce.Dev1ceMod;
import dev.dev1ce.client.event.ClientEventBridge;
import dev.dev1ce.client.hook.GameHooks;
import dev.dev1ce.client.render.hook.RenderHooks;
import dev.dev1ce.inject.transform.Dev1cePatches;
import dev.dev1ce.inject.transform.TransformerEngine;
import java.io.InputStream;
import java.lang.reflect.Field;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import net.minecraft.client.Minecraft;

public final class Bootstrap {
   private static final String INJECTED_PROPERTY = "dev1ce.injected";

   private Bootstrap() {
   }

   public static void start(String namespace, String payloadPath) throws Throwable {
      synchronized (Bootstrap.class) {
         Field managerField = GameHooks.class.getDeclaredField("modules");
         managerField.setAccessible(true);
         Object previousManager = managerField.get(null);
         if (previousManager != null) {
            System.setProperty("dev1ce.patches.installed", "true");
            Field shutdownField = previousManager.getClass().getDeclaredField("shutdown");
            shutdownField.setAccessible(true);
            if (!((AtomicBoolean)shutdownField.get(previousManager)).get()) {
               Platform.log("Dev1ce is already running in this process; ignoring second injection");
               return;
            }
            ClientEventBridge.install(null);
            GameHooks.install(null);
            Platform.log("Previous Dev1ce session was unloaded; starting a new session");
         }
         System.clearProperty("dev1ce.injected");

         try {
            System.setProperty("dev1ce.injected", "true");
            Platform.initialize(Platform.Namespace.of(namespace), payloadPath, true);

            try (InputStream mappings = Platform.openResource("/dev/dev1ce/inject/mappings.txt")) {
               if (mappings == null && Platform.getNamespace() != Platform.Namespace.NAMED) {
                  throw new IllegalStateException("Payload for " + namespace + " is missing " + "/dev/dev1ce/inject/mappings.txt");
               }

               Mappings.load(mappings);
            }

            Platform.log("Runtime: " + Platform.describe() + ", " + Mappings.size() + " mappings, payload " + payloadPath);
            Minecraft mc = Minecraft.getMinecraft();
            if (mc == null) {
               throw new IllegalStateException("Minecraft has not been created yet");
            }
            ListenableFuture<Object> task = mc.addScheduledTask(new Runnable() {
               @Override
               public void run() {
                  Bootstrap.initializeOnClientThread();
               }
            });
            task.get(2L, TimeUnit.MINUTES);
         } catch (Throwable failure) {
            System.clearProperty("dev1ce.injected");
            throw failure;
         }
      }
   }

   private static void initializeOnClientThread() {
      Dev1ceMod mod = new Dev1ceMod();

      try {
         mod.preInitialize();
         mod.initialize();
         if (System.getProperty("dev1ce.patches.installed") == null) {
            TransformerEngine transformer = new TransformerEngine();
            transformer.applyAll(Dev1cePatches.create(Platform.isForge()));
            if (transformer.getFailed() != 0) {
               throw new IllegalStateException("Failed to install " + transformer.getFailed() + " Dev1ce class patches");
            }
            System.setProperty("dev1ce.patches.installed", "true");
         } else {
            Platform.log("Reusing the installed Dev1ce game hooks");
         }
         Platform.log("dev1ce 0.5.0-settings initialized with " + mod.modules().all().size() + " modules");
         RenderHooks.injectionSucceeded();
      } catch (Throwable var2) {
         try {
            if (mod.modules() != null) {
               mod.modules().shutdown();
            }
         } catch (Throwable cleanupFailure) {
            var2.addSuppressed(cleanupFailure);
         } finally {
            System.clearProperty("dev1ce.injected");
         }
         Platform.log("Dev1ce initialization failed", var2);
         throw var2 instanceof RuntimeException ? (RuntimeException)var2 : new RuntimeException(var2);
      }
   }
}
