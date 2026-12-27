package dev.dev1ce.client.event;

import dev.dev1ce.client.hook.GameHooks;
import dev.dev1ce.client.input.MinecraftInputAdapter;
import dev.dev1ce.client.packet.PacketPipeline;
import dev.dev1ce.client.render.hook.StreamOverlay;
import dev.dev1ce.inject.ReflectionHelper;
import dev.dev1ce.module.Module;
import dev.dev1ce.module.ModuleManager;
import io.netty.channel.Channel;
import java.io.IOException;
import java.lang.reflect.Field;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.network.NetHandlerPlayClient;
import net.minecraft.network.NetworkManager;
import net.minecraft.util.IChatComponent;
import org.apache.logging.log4j.LogManager;
import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;

public final class ClientEventBridge {
   private static ClientEventBridge instance;
   private final ModuleManager modules;
   private boolean keyPending;
   private boolean mousePending;
   private Channel attachedChannel;
   private static Field channelField;

   public ClientEventBridge(ModuleManager modules) {
      this.modules = modules;
   }

   public static void install(ClientEventBridge bridge) {
      synchronized (ClientEventBridge.class) {
         ClientEventBridge previous = instance;
         instance = bridge;
         if (previous != null && previous != bridge) {
            Channel channel = previous.attachedChannel;
            previous.attachedChannel = null;
            previous.keyPending = false;
            previous.mousePending = false;
            if (channel != null && channel.pipeline().get("dev1ce_packets") != null) {
               channel.pipeline().remove("dev1ce_packets");
            }
         }
      }
   }

   public static void clientTick(boolean start) {
      ClientEventBridge bridge = instance;
      if (bridge != null) {
         if (start) {
            bridge.attachPipeline();
         }

         bridge.modules.clientTick(start);
      }
   }

   public static void renderTick(boolean start) {
      ClientEventBridge bridge = instance;
      if (bridge != null) {
         if (start) StreamOverlay.beginFrame();
         bridge.modules.renderTick(start);
         if (!start) {
            GameHooks.afterFrameRender();
         }
      }
   }

   public static boolean keyboardNext() {
      ClientEventBridge bridge = instance;
      if (bridge != null && bridge.keyPending) {
         bridge.keyPending = false;
         bridge.onKeyInput();
      }

      boolean next = Keyboard.next();
      if (next) dev.dev1ce.client.hook.GameHooks.strafeKey(Keyboard.getEventKey(), Keyboard.getEventKeyState(), Keyboard.isRepeatEvent());
      if (bridge != null) {
         bridge.keyPending = next;
      }

      return next;
   }

   public static boolean mouseNext() {
      ClientEventBridge bridge = instance;
      if (bridge != null && bridge.mousePending) {
         bridge.mousePending = false;
         MinecraftInputAdapter.mouse(bridge.modules);
      }

      boolean next = Mouse.next();


      if (bridge != null) {
         bridge.mousePending = next;
      }

      return next;
   }

   private void onKeyInput() {
      MinecraftInputAdapter.keyboard(this.modules);
   }

   public static void handleKeyboardInput(GuiScreen screen) throws IOException {
      ClientEventBridge bridge = instance;
      if (bridge == null || (MinecraftInputAdapter.keyboard(bridge.modules) & 0xFF) == 0) {
         screen.handleKeyboardInput();
      }
   }

   public static void handleMouseInput(GuiScreen screen) throws IOException {
      ClientEventBridge bridge = instance;
      if (bridge == null || (MinecraftInputAdapter.mouse(bridge.modules) & 0xFF) == 0) {
         screen.handleMouseInput();
      }
   }

   public static void loadWorld(Minecraft minecraft) {
      ClientEventBridge bridge = instance;
      if (bridge != null && minecraft.theWorld != null) {
         bridge.modules.worldUnload();
      }
   }

   public static void disconnect(final IChatComponent reason) {
      final ClientEventBridge bridge = instance;
      if (bridge != null) {
         bridge.attachedChannel = null;
         Minecraft.getMinecraft().addScheduledTask(new Runnable() {
            @Override
            public void run() {
               try {
                  java.util.StringJoiner active = new java.util.StringJoiner(", ").setEmptyValue("(none)");
                  for (Module module : bridge.modules.all()) {
                     if (module.isEnabled()) active.add(module.getName());
                  }
                  String message = reason == null ? "(unavailable)" : reason.getUnformattedText().replace('\r', ' ').replace('\n', ' ');
                  LogManager.getLogger("dev1ce").info("Disconnected: {} | active modules: {}", message, active.toString());
               } finally {
                  bridge.modules.worldUnload();
               }
            }
         });
      }
   }

   private void attachPipeline() {
      NetHandlerPlayClient handler = Minecraft.getMinecraft().getNetHandler();
      final NetworkManager connection = handler == null ? null : handler.getNetworkManager();
      final Channel channel = connection == null ? null : channel(connection);
      if (channel != null && channel != this.attachedChannel && channel.isOpen()) {
         this.attachedChannel = channel;
         channel.eventLoop().execute(new Runnable() {
            @Override
            public void run() {
               synchronized (ClientEventBridge.class) {
                  try {
                     // Keep the existing Java 8 synthetic accessor schema for live replacement.
                     Field active = ClientEventBridge.class.getDeclaredField("instance");
                     active.setAccessible(true);
                     if (active.get(null) == ClientEventBridge.this && channel.isOpen()
                        && channel.pipeline().get("dev1ce_packets") == null
                        && channel.pipeline().get("packet_handler") != null) {
                        channel.pipeline().addBefore("packet_handler", "dev1ce_packets", new PacketPipeline(ClientEventBridge.this.modules, connection));
                     }
                  } catch (ReflectiveOperationException failure) {
                     throw new IllegalStateException("Could not check the active Dev1ce session", failure);
                  }
               }
            }
         });
      }
   }

   private static Channel channel(NetworkManager manager) {
      if (channelField == null) {
         channelField = ReflectionHelper.findField(NetworkManager.class, "channel", "field_150746_k");
      }

      try {
         return (Channel)channelField.get(manager);
      } catch (IllegalAccessException var2) {
         throw new IllegalStateException(var2);
      }
   }
}
