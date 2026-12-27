package dev.dev1ce.inject.transform;

import dev.dev1ce.inject.Mappings;
import dev.dev1ce.shaded.asm.Opcodes;
import dev.dev1ce.shaded.asm.tree.AbstractInsnNode;
import dev.dev1ce.shaded.asm.tree.ClassNode;
import dev.dev1ce.shaded.asm.tree.FieldInsnNode;
import dev.dev1ce.shaded.asm.tree.InsnList;
import dev.dev1ce.shaded.asm.tree.InsnNode;
import dev.dev1ce.shaded.asm.tree.JumpInsnNode;
import dev.dev1ce.shaded.asm.tree.LabelNode;
import dev.dev1ce.shaded.asm.tree.LdcInsnNode;
import dev.dev1ce.shaded.asm.tree.MethodInsnNode;
import dev.dev1ce.shaded.asm.tree.MethodNode;
import dev.dev1ce.shaded.asm.tree.TryCatchBlockNode;
import dev.dev1ce.shaded.asm.tree.VarInsnNode;
import java.util.ArrayList;
import java.util.List;

public final class Dev1cePatches implements Opcodes {
   static final String GAME_HOOKS = "dev/dev1ce/client/hook/GameHooks";
   static final String RENDER_HOOKS = "dev/dev1ce/client/render/hook/RenderHooks";
   static final String EVENTS = "dev/dev1ce/client/event/ClientEventBridge";
   static final String EVENT = "dev/dev1ce/client/event/SemanticEvent";
   static final String MINECRAFT = "net/minecraft/client/Minecraft";
   static final String ENTITY = "net/minecraft/entity/Entity";
   static final String LIVING = "net/minecraft/entity/EntityLivingBase";
   static final String PLAYER = "net/minecraft/client/entity/EntityPlayerSP";
   static final String CONTROLLER = "net/minecraft/client/multiplayer/PlayerControllerMP";
   static final String NETWORK = "net/minecraft/network/NetworkManager";
   static final String WORLD = "net/minecraft/world/World";
   static final String RENDER_INFO = "net/minecraft/client/renderer/ActiveRenderInfo";
   static final String RENDER_MANAGER = "net/minecraft/client/renderer/entity/RenderManager";
   static final String LIVING_RENDERER = "net/minecraft/client/renderer/entity/RendererLivingEntity";
   static final String RENDER = "net/minecraft/client/renderer/entity/Render";
   static final String ENTITY_RENDERER = "net/minecraft/client/renderer/EntityRenderer";
   static final String CHUNK_PROVIDER = "net/minecraft/client/multiplayer/ChunkProviderClient";
   static final String GL_STATE = "net/minecraft/client/renderer/GlStateManager";
   static final String GUI_SCREEN = "net/minecraft/client/gui/GuiScreen";
   static final String FPS_BOOST = "dev/dev1ce/module/render/FpsBoostModule";
   static final String SKIN_CHANGER = "dev/dev1ce/module/render/SkinChangerModule";

   private Dev1cePatches() {
   }

   static String cls(String named) {
      return Mappings.mapClass(named);
   }

   static String desc(String named) {
      return Mappings.mapDescriptor(named);
   }

   static boolean isCall(AbstractInsnNode insn, String owner, String name, String desc) {
      if (!(insn instanceof MethodInsnNode)) {
         return false;
      } else {
         MethodInsnNode call = (MethodInsnNode)insn;
         return call.owner.equals(cls(owner)) && call.desc.equals(desc(desc)) && call.name.equals(Mappings.mapMethod(owner, name, desc));
      }
   }

   static boolean isExternalCall(AbstractInsnNode insn, String owner, String name, String desc) {
      if (!(insn instanceof MethodInsnNode)) {
         return false;
      } else {
         MethodInsnNode call = (MethodInsnNode)insn;
         return call.owner.equals(owner) && call.name.equals(name) && call.desc.equals(desc);
      }
   }

   static MethodInsnNode hook(String owner, String name, String namedDesc) {
      return new MethodInsnNode(184, owner, name, desc(namedDesc), false);
   }

   static AbstractInsnNode nextReal(AbstractInsnNode insn) {
      for (AbstractInsnNode node = insn.getNext(); node != null; node = node.getNext()) {
         if (node.getOpcode() >= 0) {
            return node;
         }
      }

      return null;
   }

   static int redirectInputLoop(MethodNode method, String extOwner, String extName, String extDesc, String hookOwner, String hookName) {
      int count = 0;

      for (AbstractInsnNode insn : method.instructions.toArray()) {
         if (isExternalCall(insn, extOwner, extName, extDesc)) {
            AbstractInsnNode cond = nextReal(insn);
            if (cond != null && cond.getOpcode() == 153) {
               int pollAt = method.instructions.indexOf(insn);
               if (method.instructions.indexOf(((JumpInsnNode)cond).label) > pollAt) {
                  AbstractInsnNode body = nextReal(cond);
                  if (body == null || body.getOpcode() != 167 || method.instructions.indexOf(((JumpInsnNode)body).label) > pollAt) {
                     method.instructions.set(insn, hook(hookOwner, hookName, extDesc));
                     count++;
                  }
               }
            }
         }
      }

      return count;
   }

   static boolean isReturn(AbstractInsnNode insn) {
      return insn.getOpcode() >= 172 && insn.getOpcode() <= 177;
   }

   private static int redirectQueuedUse(MethodNode method) {
      int count = 0;
      String keyBinding = "net/minecraft/client/settings/KeyBinding";
      for (AbstractInsnNode insn : method.instructions.toArray()) {
         if (!isCall(insn, keyBinding, "isPressed", "()Z")) continue;
         AbstractInsnNode test = nextReal(insn);
         if (test == null || test.getOpcode() != IFEQ) continue;
         AbstractInsnNode receiver = nextReal(test);
         if (!(receiver instanceof VarInsnNode) || receiver.getOpcode() != ALOAD || ((VarInsnNode)receiver).var != 0) continue;
         if (!isCall(nextReal(receiver), MINECRAFT, "rightClickMouse", "()V")) continue;
         method.instructions.set(insn, hook(GAME_HOOKS, "nextUsePress", "(L" + keyBinding + ";)Z"));
         count++;
      }
      return count;
   }

   static InsnList list(AbstractInsnNode... nodes) {
      InsnList list = new InsnList();

      for (AbstractInsnNode node : nodes) {
         list.add(node);
      }

      return list;
   }

   static InsnList returnIfTrue() {
      LabelNode proceed = new LabelNode();
      return list(new JumpInsnNode(153, proceed), new InsnNode(177), proceed);
   }

   static int beforeReturns(MethodNode method, Dev1cePatches.InsnFactory factory) {
      int count = 0;

      for (AbstractInsnNode insn : method.instructions.toArray()) {
         if (isReturn(insn)) {
            method.instructions.insertBefore(insn, factory.create());
            count++;
         }
      }

      return count;
   }

   static int scope(MethodNode method, InsnList entry, Dev1cePatches.InsnFactory exit) {
      LabelNode start = new LabelNode();
      LabelNode end = new LabelNode();
      LabelNode handler = new LabelNode();
      int returns = beforeReturns(method, exit);
      InsnList head = new InsnList();
      if (entry != null) {
         head.add(entry);
      }

      head.add(start);
      method.instructions.insert(head);
      method.instructions.add(end);
      method.instructions.add(handler);
      method.instructions.add(exit.create());
      method.instructions.add(new InsnNode(191));
      method.tryCatchBlocks.add(new TryCatchBlockNode(start, end, handler, null));
      return returns;
   }

   public static List<Dev1cePatches.ClassEdits> create(boolean forge) {
      List<Dev1cePatches.ClassEdits> patches = new ArrayList<>();
      patches.add(
         new Dev1cePatches.ClassEdits("net/minecraft/client/multiplayer/ChunkProviderClient")
            .edit(
               "unloadChunk",
               "(II)V",
               "afterUnloadChunk before return",
               -1,
               method -> beforeReturns(
                     method,
                     () -> list(new VarInsnNode(21, 1), new VarInsnNode(21, 2), hook("dev/dev1ce/client/render/hook/RenderHooks", "afterUnloadChunk", "(II)V"))
                  )
            )
      );
      String blockPos = "net/minecraft/util/BlockPos";
      String blockState = "net/minecraft/block/state/IBlockState";
      patches.add(
         new Dev1cePatches.ClassEdits("net/minecraft/world/World")
            .edit(
               "setBlockState",
               "(L" + blockPos + ";L" + blockState + ";I)Z",
               "beforeSetBlock at head",
               1,
               method -> {
                  method.instructions
                     .insert(
                        list(
                           new VarInsnNode(25, 0),
                           new VarInsnNode(25, 1),
                           new VarInsnNode(25, 2),
                           hook("dev/dev1ce/client/render/hook/RenderHooks", "beforeSetBlock", "(Lnet/minecraft/world/World;L" + blockPos + ";L" + blockState + ";)V")
                        )
                     );
                  return 1;
               }
            )
            .edit(
               "markBlockRangeForRenderUpdate",
               "(IIIIII)V",
               "afterInvalidate before return",
               -1,
               method -> beforeReturns(
                     method,
                     () -> list(
                           new VarInsnNode(25, 0),
                           new VarInsnNode(21, 1),
                           new VarInsnNode(21, 3),
                           hook("dev/dev1ce/client/render/hook/RenderHooks", "afterInvalidate", "(Lnet/minecraft/world/World;II)V")
                        )
                  )
            )
            .edit(
               "updateEntities",
               "()V",
               "beforeEntities/afterEntities/abortEntities",
               -1,
               method -> {
                  LabelNode start = new LabelNode();
                  LabelNode end = new LabelNode();
                  LabelNode failure = new LabelNode();
                  int returns = beforeReturns(
                     method, () -> list(new VarInsnNode(25, 0), hook("dev/dev1ce/client/hook/GameHooks", "afterEntities", "(Lnet/minecraft/world/World;)V"))
                  );
                  method.instructions
                     .insert(list(new VarInsnNode(25, 0), hook("dev/dev1ce/client/hook/GameHooks", "beforeEntities", "(Lnet/minecraft/world/World;)V"), start));
                  method.instructions.add(end);
                  method.instructions.add(failure);
                  method.instructions
                     .add(
                        list(
                           new VarInsnNode(25, 0),
                           hook("dev/dev1ce/client/hook/GameHooks", "abortEntities", "(Lnet/minecraft/world/World;)V"),
                           new InsnNode(191)
                        )
                     );
                  method.tryCatchBlocks.add(new TryCatchBlockNode(start, end, failure, null));
                  return returns;
               }
            )
      );
      patches.add(
         new Dev1cePatches.ClassEdits("net/minecraft/client/renderer/EntityRenderer")
            .edit("renderRainSnow", "(F)V", "FPS Boost weather rendering", 1, method -> {
               InsnList entry = list(hook(FPS_BOOST, "skipWeather", "()Z"));
               entry.add(returnIfTrue());
               method.instructions.insert(entry);
               return 1;
            })
            .edit("setupFog", "(IF)V", "FPS Boost fog rendering", -1,
               method -> beforeReturns(method, () -> list(hook(FPS_BOOST, "finishFog", "()V"))))
            .edit("renderWorldPass", "(IFJ)V", "World overlays before the optional hand pass", 1, method -> {
               int count = 0;

               for (AbstractInsnNode insn : method.instructions.toArray()) {
                  if (insn instanceof LdcInsnNode && "hand".equals(((LdcInsnNode)insn).cst)) {
                     method.instructions.insertBefore(insn, list(new VarInsnNode(FLOAD, 2),
                        hook(RENDER_HOOKS, "renderWorldOverlays", "(F)V")));
                     count++;
                  }
               }

               return count;
            })
            .edit("updateCameraAndRender", "(FJ)V", "preRender before Display.isActive, endRender scope", 1, method -> {
               int count = 0;

               for (AbstractInsnNode insn : method.instructions.toArray()) {
                  if (isExternalCall(insn, "org/lwjgl/opengl/Display", "isActive", "()Z")) {
                     method.instructions.insertBefore(insn, hook("dev/dev1ce/client/hook/GameHooks", "preRender", "()V"));
                     count++;
                  }
               }

               if (count == 0) {
                  return 0;
               } else {
                  scope(method, null, () -> list(hook("dev/dev1ce/client/hook/GameHooks", "endRender", "()V")));
                  return count;
               }
            })
            .edit(
               "orientCamera",
               "(F)V",
               "beginCamera/endCamera scope",
               -1,
               method -> scope(
                     method,
                     list(hook("dev/dev1ce/client/hook/GameHooks", "beginCamera", "()V")),
                     () -> list(hook("dev/dev1ce/client/hook/GameHooks", "endCamera", "()V"))
                  )
            )
            .edit("getMouseOver", "(F)V", "beginRay at head", 1, method -> {
               method.instructions.insert(list(new VarInsnNode(FLOAD, 1), hook(GAME_HOOKS, "beginRay", "(F)V")));
               return 1;
            })
      );
      patches.add(
         new Dev1cePatches.ClassEdits("net/minecraft/client/renderer/ActiveRenderInfo")
            .edit(
               "updateRenderInfo",
               "(Lnet/minecraft/entity/player/EntityPlayer;Z)V",
               "beginRenderInfo/endRenderInfo scope",
               -1,
               method -> scope(
                     method,
                     list(hook("dev/dev1ce/client/hook/GameHooks", "beginRenderInfo", "()V")),
                     () -> list(hook("dev/dev1ce/client/hook/GameHooks", "endRenderInfo", "()V"))
                  )
            )
      );
      Dev1cePatches.ClassEdits renderManager = new Dev1cePatches.ClassEdits("net/minecraft/client/renderer/entity/RenderManager");
      renderManager.edit("shouldRender", "(Lnet/minecraft/entity/Entity;Lnet/minecraft/client/renderer/culling/ICamera;DDD)Z",
         "FPS Boost entity distance", 1, method -> {
            LabelNode proceed = new LabelNode();
            method.instructions.insert(list(new VarInsnNode(ALOAD, 1), new VarInsnNode(DLOAD, 3),
               new VarInsnNode(DLOAD, 5), new VarInsnNode(DLOAD, 7),
               hook(FPS_BOOST, "skipEntity", "(Lnet/minecraft/entity/Entity;DDD)Z"),
               new JumpInsnNode(IFEQ, proceed), new InsnNode(ICONST_0), new InsnNode(IRETURN), proceed));
            return 1;
         });
      renderManager.everyMethodExpected = 6;
      renderManager.everyMethodLabel = "playerViewX/playerViewY writes (2 pitch, 4 yaw)";
      renderManager.everyMethod.add(method -> {
         int count = 0;
         String owner = cls("net/minecraft/client/renderer/entity/RenderManager");
         String pitch = Mappings.mapField("net/minecraft/client/renderer/entity/RenderManager", "playerViewX");
         String yaw = Mappings.mapField("net/minecraft/client/renderer/entity/RenderManager", "playerViewY");

         for (AbstractInsnNode insn : method.instructions.toArray()) {
            if (insn instanceof FieldInsnNode && insn.getOpcode() == 181) {
               FieldInsnNode field = (FieldInsnNode)insn;
               if (field.owner.equals(owner) && field.desc.equals("F")) {
                  String adapter = field.name.equals(pitch) ? "renderViewPitch" : (field.name.equals(yaw) ? "renderViewYaw" : null);
                  if (adapter != null) {
                     method.instructions.insertBefore(insn, hook("dev/dev1ce/client/hook/GameHooks", adapter, "(F)F"));
                     count++;
                  }
               }
            }
         }

         return count;
      });
      patches.add(renderManager);
      Dev1cePatches.ClassEdits particles = new Dev1cePatches.ClassEdits("net/minecraft/client/particle/EffectRenderer");
      for (String name : new String[]{"renderParticles", "renderLitParticles"}) {
         particles.edit(name, "(Lnet/minecraft/entity/Entity;F)V", "FPS Boost particles", 1, method -> {
            InsnList entry = list(hook(FPS_BOOST, "skipParticles", "()Z"));
            entry.add(returnIfTrue());
            method.instructions.insert(entry);
            return 1;
         });
      }
      patches.add(particles);
      patches.add(new Dev1cePatches.ClassEdits("net/minecraft/client/renderer/RenderGlobal")
         .edit("drawBlockDamageTexture", "(Lnet/minecraft/client/renderer/Tessellator;Lnet/minecraft/client/renderer/WorldRenderer;Lnet/minecraft/entity/Entity;F)V",
            "FPS Boost block break animation", 1, method -> {
               InsnList entry = list(hook(FPS_BOOST, "skipBreakAnimation", "()Z"));
               entry.add(returnIfTrue());
               method.instructions.insert(entry);
               return 1;
            })
         .edit("drawSelectionBox", "(Lnet/minecraft/entity/player/EntityPlayer;Lnet/minecraft/util/MovingObjectPosition;IF)V",
            "Block Overlay selected bounds", 1, method -> {
               InsnList entry = list(new VarInsnNode(ALOAD, 1), new VarInsnNode(ALOAD, 2),
                  new VarInsnNode(ILOAD, 3), new VarInsnNode(FLOAD, 4),
                  hook("dev/dev1ce/module/render/BlockOverlayModule", "render",
                     "(Lnet/minecraft/entity/player/EntityPlayer;Lnet/minecraft/util/MovingObjectPosition;IF)Z"));
               entry.add(returnIfTrue());
               method.instructions.insert(entry);
               return 1;
            }));
      patches.add(new Dev1cePatches.ClassEdits("net/minecraft/client/renderer/tileentity/TileEntityRendererDispatcher")
         .edit("renderTileEntity", "(Lnet/minecraft/tileentity/TileEntity;FI)V", "FPS Boost block entity distance", 1, method -> {
            InsnList entry = list(new VarInsnNode(ALOAD, 1), hook(FPS_BOOST, "skipBlockEntity", "(Lnet/minecraft/tileentity/TileEntity;)Z"));
            entry.add(returnIfTrue());
            method.instructions.insert(entry);
            return 1;
         }));
      String worldClient = "net/minecraft/client/multiplayer/WorldClient";
      Dev1cePatches.ClassEdits minecraft = new Dev1cePatches.ClassEdits("net/minecraft/client/Minecraft")
         .edit("updateDisplay", "()V", "beforeDisplay before Display.update", 1, method -> {
            int count = 0;

            for (AbstractInsnNode insn : method.instructions.toArray()) {
               if (isExternalCall(insn, "org/lwjgl/opengl/Display", "update", "()V")) {
                  method.instructions.insertBefore(insn, hook("dev/dev1ce/client/hook/GameHooks", "beforeDisplay", "()V"));
                  count++;
               }
            }

            return count;
         })
         .edit("shutdownMinecraftApplet", "()V", "shutdown at head", 1, method -> {
            method.instructions.insert(hook("dev/dev1ce/client/hook/GameHooks", "shutdown", "()V"));
            return 1;
         })
         .edit("rightClickMouse", "()V", "Right-click hooks and placement target", -1, Dev1cePatches::rightClick)
         .edit("clickMouse", "()V", "beforeInteraction(false)/afterInteraction(false)", -1, method -> interaction(method, false))
         .edit("runTick", "()V", "Release Auto Block before vanilla drains attacks", 1, Dev1cePatches::redirectAttackItemUse)
         .edit("runTick", "()V", "ClientTickEvent START/END", -1, method -> {
            int returns = beforeReturns(method, () -> list(new InsnNode(3), hook("dev/dev1ce/client/event/ClientEventBridge", "clientTick", "(Z)V")));
            method.instructions.insert(list(new InsnNode(4), hook("dev/dev1ce/client/event/ClientEventBridge", "clientTick", "(Z)V")));
            return returns;
         })
         .edit("runGameLoop", "()V", "RenderTickEvent START/END around updateCameraAndRender", 1, method -> {
            int count = 0;

            for (AbstractInsnNode insn : method.instructions.toArray()) {
               if (isCall(insn, "net/minecraft/client/renderer/EntityRenderer", "updateCameraAndRender", "(FJ)V")) {
                  method.instructions.insertBefore(insn, list(new InsnNode(4), hook("dev/dev1ce/client/event/ClientEventBridge", "renderTick", "(Z)V")));
                  method.instructions.insert(insn, list(new InsnNode(3), hook("dev/dev1ce/client/event/ClientEventBridge", "renderTick", "(Z)V")));
                  count++;
               }
            }

            return count;
         })
         .edit(
            "loadWorld",
            "(L" + worldClient + ";Ljava/lang/String;)V",
            "WorldEvent.Unload at head",
            1,
            method -> {
               method.instructions
                  .insert(list(new VarInsnNode(25, 0), hook("dev/dev1ce/client/event/ClientEventBridge", "loadWorld", "(Lnet/minecraft/client/Minecraft;)V")));
               return 1;
            }
         );
      minecraft.everyMethodExpected = 3;
      minecraft.everyMethodLabel = "Keyboard, mouse and queued-use input loops";
      minecraft.everyMethod
         .add(method -> redirectInputLoop(method, "org/lwjgl/input/Keyboard", "next", "()Z", "dev/dev1ce/client/event/ClientEventBridge", "keyboardNext"));
      minecraft.everyMethod
         .add(method -> redirectInputLoop(method, "org/lwjgl/input/Mouse", "next", "()Z", "dev/dev1ce/client/event/ClientEventBridge", "mouseNext"));
      minecraft.everyMethod.add(Dev1cePatches::redirectQueuedUse);
      patches.add(minecraft);
      patches.add(
         new Dev1cePatches.ClassEdits("net/minecraft/client/multiplayer/PlayerControllerMP")
            .edit("attackEntity", "(Lnet/minecraft/entity/player/EntityPlayer;Lnet/minecraft/entity/Entity;)V",
               "Combat modules before local player attack", 1, method -> {
                  int count = 0;
                  for (AbstractInsnNode insn : method.instructions.toArray()) {
                     if (isCall(insn, "net/minecraft/entity/player/EntityPlayer", "attackTargetEntityWithCurrentItem", "(Lnet/minecraft/entity/Entity;)V")) {
                        method.instructions.insertBefore(insn, list(new InsnNode(DUP2), hook(GAME_HOOKS, "beforePlayerAttack",
                           "(Lnet/minecraft/entity/player/EntityPlayer;Lnet/minecraft/entity/Entity;)V")));
                        count++;
                     }
                  }
                  return count;
               })
            .edit(
               "updateController",
               "()V",
               "updateController before return",
               -1,
               method -> beforeReturns(method, () -> list(hook("dev/dev1ce/client/hook/GameHooks", "updateController", "()V")))
            )
      );
      String packet = "net/minecraft/network/Packet";
      patches.add(
         new Dev1cePatches.ClassEdits("net/minecraft/network/NetworkManager")
            .edit(
               "sendPacket",
               "(L" + packet + ";)V",
               "beforeSend at head (cancellable)",
               1,
               method -> {
                  InsnList entry = list(
                     new VarInsnNode(25, 0),
                     new VarInsnNode(25, 1),
                     hook("dev/dev1ce/client/hook/GameHooks", "beforeSend", "(Lnet/minecraft/network/NetworkManager;L" + packet + ";)Z")
                  );
                  entry.add(returnIfTrue());
                  method.instructions.insert(entry);
                  return 1;
               }
            )
      );
      patches.add(
         new Dev1cePatches.ClassEdits("net/minecraft/entity/Entity")
            .edit(
               "setAngles",
               "(FF)V",
               "mouseAngles at head (cancellable)",
               1,
               method -> {
                  InsnList entry = list(
                     new VarInsnNode(25, 0),
                     new VarInsnNode(23, 1),
                     new VarInsnNode(23, 2),
                     hook("dev/dev1ce/client/hook/GameHooks", "mouseAngles", "(Lnet/minecraft/entity/Entity;FF)Z")
                  );
                  entry.add(returnIfTrue());
                  method.instructions.insert(entry);
                  return 1;
               }
            )
            .edit(
               "moveFlying",
               "(FFF)V",
               "beforeMoveFlying/afterMoveFlying",
               -1,
               method -> {
                  int local = method.maxLocals++;
                  InsnList entry = list(
                     new VarInsnNode(25, 0),
                     new VarInsnNode(23, 1),
                     new VarInsnNode(23, 2),
                     new VarInsnNode(23, 3),
                     hook("dev/dev1ce/client/hook/GameHooks", "beforeMoveFlying", "(Lnet/minecraft/entity/Entity;FFF)Ldev/dev1ce/client/event/SemanticEvent;"),
                     new VarInsnNode(58, local)
                  );
                  String[] fields = new String[]{"sideways", "forward", "factor"};

                  for (int i = 1; i <= 3; i++) {
                     entry.add(new VarInsnNode(25, local));
                     entry.add(new FieldInsnNode(180, "dev/dev1ce/client/event/SemanticEvent", fields[i - 1], "F"));
                     entry.add(new VarInsnNode(56, i));
                  }

                  int returns = beforeReturns(
                     method,
                     () -> list(
                           new VarInsnNode(25, 0),
                           new VarInsnNode(25, local),
                           hook("dev/dev1ce/client/hook/GameHooks", "afterMoveFlying", "(Lnet/minecraft/entity/Entity;Ldev/dev1ce/client/event/SemanticEvent;)V")
                        )
                  );
                  method.instructions.insert(entry);
                  return returns;
               }
            )
      );
      patches.add(
         new Dev1cePatches.ClassEdits("net/minecraft/client/entity/EntityPlayerSP")
            .edit("onLivingUpdate", "()V", "Jump Reset after vanilla movement input", 1, method -> {
               int count = 0;
               for (AbstractInsnNode insn : method.instructions.toArray()) {
                  if (isCall(insn, "net/minecraft/util/MovementInput", "updatePlayerMoveState", "()V")) {
                     method.instructions.set(insn, hook(GAME_HOOKS, "updateJumpInput", "(Lnet/minecraft/util/MovementInput;)V"));
                     count++;
                  }
               }
               return count;
            })
            .edit("swingItem", "()V", "return after super.swingItem() for GameHooks#baseSwing", 1, method -> {
               String name = Mappings.mapMethod("net/minecraft/client/entity/EntityPlayerSP", "swingItem", "()V");
               int count = 0;

               for (AbstractInsnNode insn : method.instructions.toArray()) {
                  if (insn.getOpcode() == 183 && ((MethodInsnNode)insn).name.equals(name) && ((MethodInsnNode)insn).desc.equals("()V")) {
                     InsnList after = list(hook("dev/dev1ce/client/hook/GameHooks", "baseSwingOnly", "()Z"));
                     after.add(returnIfTrue());
                     method.instructions.insert(insn, after);
                     count++;
                  }
               }

               return count;
            })
      );
      patches.add(
         new Dev1cePatches.ClassEdits("net/minecraft/client/gui/GuiScreen")
            .edit(
               "handleInput",
               "()V",
               "handleKeyboardInput -> ClientEventBridge#handleKeyboardInput",
               1,
               method -> redirectSelfCall(method, "handleKeyboardInput")
            )
            .edit("handleInput", "()V", "handleMouseInput -> ClientEventBridge#handleMouseInput", 1, method -> redirectSelfCall(method, "handleMouseInput"))
      );
      patches.add(
         new Dev1cePatches.ClassEdits("net/minecraft/client/entity/AbstractClientPlayer")
            .edit("getLocationSkin", "()Lnet/minecraft/util/ResourceLocation;", "Skin Changer texture", 1,
               method -> overrideSkin(method, "skinOverride", "Lnet/minecraft/util/ResourceLocation;"))
            .edit("getSkinType", "()Ljava/lang/String;", "Skin Changer model", 1,
               method -> overrideSkin(method, "modelOverride", "Ljava/lang/String;"))
            .edit("hasSkin", "()Z", "Skin Changer availability", 1, method -> {
               LabelNode vanilla = new LabelNode();
               method.instructions.insert(list(new VarInsnNode(ALOAD, 0),
                  hook(SKIN_CHANGER, "hasOverride", "(Lnet/minecraft/client/entity/AbstractClientPlayer;)Z"),
                  new JumpInsnNode(IFEQ, vanilla), new InsnNode(ICONST_1), new InsnNode(IRETURN), vanilla));
               return 1;
            })
      );
      patches.add(
         new Dev1cePatches.ClassEdits("net/minecraft/client/renderer/entity/layers/LayerCape")
            .edit("doRenderLayer", "(Lnet/minecraft/client/entity/AbstractClientPlayer;FFFFFFF)V", "Local cape texture and eligibility", 4, method -> {
               String player = "net/minecraft/client/entity/AbstractClientPlayer";
               String playerArg = "L" + player + ";";
               String part = "Lnet/minecraft/entity/player/EnumPlayerModelParts;";
               String texture = "Lnet/minecraft/util/ResourceLocation;";
               int count = 0;
               for (AbstractInsnNode insn : method.instructions.toArray()) {
                  if (isCall(insn, player, "getLocationCape", "()" + texture)) {
                     method.instructions.set(insn, hook(SKIN_CHANGER, "capeLayerTexture", "(" + playerArg + ")" + texture));
                  } else if (isCall(insn, player, "isWearing", "(" + part + ")Z")) {
                     method.instructions.set(insn, hook(SKIN_CHANGER, "capeLayerWearing", "(" + playerArg + part + ")Z"));
                  } else if (isCall(insn, player, "hasPlayerInfo", "()Z")) {
                     method.instructions.set(insn, hook(SKIN_CHANGER, "capeLayerHasInfo", "(" + playerArg + ")Z"));
                  } else {
                     continue;
                  }
                  count++;
               }
               return count;
            })
      );
      patches.add(
         new Dev1cePatches.ClassEdits("net/minecraft/client/network/NetHandlerPlayClient")
            .edit("onDisconnect", "(Lnet/minecraft/util/IChatComponent;)V", "disconnect at head", 1, method -> {
               method.instructions.insert(list(new VarInsnNode(ALOAD, 1), hook("dev/dev1ce/client/event/ClientEventBridge",
                  "disconnect", "(Lnet/minecraft/util/IChatComponent;)V")));
               return 1;
            })
            .edit("handleEntityVelocity", "(Lnet/minecraft/network/play/server/S12PacketEntityVelocity;)V",
               "Jump Reset after entity knockback", -1, Dev1cePatches::afterKnockback)
            .edit("handleEntityStatus", "(Lnet/minecraft/network/play/server/S19PacketEntityStatus;)V",
               "Combat damage confirmation", -1, method -> beforeReturns(method,
                  () -> list(new VarInsnNode(ALOAD, 0), new VarInsnNode(ALOAD, 1),
                     hook(GAME_HOOKS, "afterEntityStatus", "(Lnet/minecraft/client/network/NetHandlerPlayClient;Lnet/minecraft/network/play/server/S19PacketEntityStatus;)V"))))
            .edit("handlePlayerPosLook", "(Lnet/minecraft/network/play/server/S08PacketPlayerPosLook;)V",
               "Clear pending input after server position correction", -1,
               method -> beforeReturns(method, () -> list(new VarInsnNode(ALOAD, 0),
                  hook(GAME_HOOKS, "afterPositionCorrection", "(Lnet/minecraft/client/network/NetHandlerPlayClient;)V"))))
      );
      Dev1cePatches.ClassEdits font = new Dev1cePatches.ClassEdits("net/minecraft/client/gui/FontRenderer");
      String[][] textMethods = {
         {"renderString", "(Ljava/lang/String;FFIZ)I"},
         {"getStringWidth", "(Ljava/lang/String;)I"},
         {"trimStringToWidth", "(Ljava/lang/String;IZ)Ljava/lang/String;"},
         {"sizeStringToWidth", "(Ljava/lang/String;I)I"}
      };
      for (String[] entry : textMethods) {
         font.edit(entry[0], entry[1], "Mask local name for streamer mode", 1, method -> {
            method.instructions.insert(list(new VarInsnNode(ALOAD, 1),
               hook("dev/dev1ce/module/render/StreamerModeModule", "filterText", "(Ljava/lang/String;)Ljava/lang/String;"),
               new VarInsnNode(ASTORE, 1)));
            return 1;
         });
      }
      patches.add(font);
      patches.add(
         new Dev1cePatches.ClassEdits(LIVING_RENDERER)
            .edit(
               "doRender",
               "(L" + LIVING + ";DDDFF)V",
               "Player chams depth offset scope",
               -1,
               method -> scope(
                     method,
                     list(new VarInsnNode(ALOAD, 1), hook(RENDER_HOOKS, "beginLivingRender", "(L" + LIVING + ";)V")),
                     () -> list(new VarInsnNode(ALOAD, 1), hook(RENDER_HOOKS, "endLivingRender", "(L" + LIVING + ";)V"))
                  )
            )
      );
      return patches;
   }

   private static int overrideSkin(MethodNode method, String name, String type) {
      LabelNode vanilla = new LabelNode();
      method.instructions.insert(list(new VarInsnNode(ALOAD, 0),
         hook(SKIN_CHANGER, name, "(Lnet/minecraft/client/entity/AbstractClientPlayer;)" + type),
         new InsnNode(DUP), new JumpInsnNode(IFNULL, vanilla), new InsnNode(ARETURN), vanilla, new InsnNode(POP)));
      return 1;
   }

   private static int afterKnockback(MethodNode method) {
      return beforeReturns(method, () -> list(new VarInsnNode(ALOAD, 0), new VarInsnNode(ALOAD, 1),
         hook(GAME_HOOKS, "afterKnockback", "(Lnet/minecraft/client/network/NetHandlerPlayClient;Lnet/minecraft/network/Packet;)V")));
   }

   private static int redirectAttackItemUse(MethodNode method) {
      int count = 0;
      String player = "net/minecraft/client/entity/EntityPlayerSP";
      for (AbstractInsnNode instruction : method.instructions.toArray()) {
         if (!isCall(instruction, player, "isUsingItem", "()Z")) continue;
         AbstractInsnNode branch = nextReal(instruction);
         if (branch == null || branch.getOpcode() != IFEQ) continue;
         AbstractInsnNode receiver = nextReal(branch);
         if (!(receiver instanceof VarInsnNode) || receiver.getOpcode() != ALOAD || ((VarInsnNode)receiver).var != 0) continue;
         AbstractInsnNode settings = nextReal(receiver);
         AbstractInsnNode use = settings == null ? null : nextReal(settings);
         AbstractInsnNode held = use == null ? null : nextReal(use);
         if (!(use instanceof FieldInsnNode)
               || !isCall(held, "net/minecraft/client/settings/KeyBinding", "isKeyDown", "()Z")) continue;
         FieldInsnNode binding = (FieldInsnNode)use;
         if (!binding.owner.equals(cls("net/minecraft/client/settings/GameSettings"))
               || !binding.name.equals(Mappings.mapField("net/minecraft/client/settings/GameSettings", "keyBindUseItem"))) continue;
         method.instructions.set(instruction, hook(GAME_HOOKS, "checkItemUseBeforeAttack", "(L" + player + ";)Z"));
         ++count;
      }
      return count;
   }

   private static int interaction(MethodNode method, boolean use) {
      int returns = beforeReturns(method, () -> list(new InsnNode(use ? 4 : 3), hook("dev/dev1ce/client/hook/GameHooks", "afterInteraction", "(Z)V")));
      InsnList start = list(new InsnNode(use ? 4 : 3), hook("dev/dev1ce/client/hook/GameHooks", "beforeInteraction", "(Z)Z"));
      start.add(returnIfTrue());
      method.instructions.insert(start);
      return returns;
   }

   private static int rightClick(MethodNode method) {
      String hitType = "Lnet/minecraft/util/MovingObjectPosition;";
      String field = Mappings.mapField(MINECRAFT, "objectMouseOver");
      String owner = cls(MINECRAFT);
      String descriptor = desc(hitType);
      int hitLocal = method.maxLocals++;
      int reads = 0;
      for (AbstractInsnNode instruction : method.instructions.toArray()) {
         if (instruction.getOpcode() == GETFIELD) {
            FieldInsnNode access = (FieldInsnNode)instruction;
            if (owner.equals(access.owner) && field.equals(access.name) && descriptor.equals(access.desc)) {
               method.instructions.insertBefore(access, list(new InsnNode(POP), new VarInsnNode(ALOAD, hitLocal)));
               method.instructions.remove(access);
               reads++;
            }
         }
      }
      if (reads != 0) {
         // Scope the corrected target to this click, including Forge's interaction event.
         method.instructions.insert(list(new VarInsnNode(ALOAD, 0), new FieldInsnNode(GETFIELD, owner, field, descriptor),
            hook(GAME_HOOKS, "placementTarget", "(" + hitType + ")" + hitType), new VarInsnNode(ASTORE, hitLocal)));
      }
      return interaction(method, true);
   }

   private static int redirectSelfCall(MethodNode method, String name) {
      int count = 0;

      for (AbstractInsnNode insn : method.instructions.toArray()) {
         if (isCall(insn, "net/minecraft/client/gui/GuiScreen", name, "()V")) {
            method.instructions.set(insn, hook("dev/dev1ce/client/event/ClientEventBridge", name, "(Lnet/minecraft/client/gui/GuiScreen;)V"));
            count++;
         }
      }

      return count;
   }

   public static final class ClassEdits {
      public final String target;
      public final List<Dev1cePatches.MethodEdit> edits = new ArrayList<>();
      final List<Dev1cePatches.Edit> everyMethod = new ArrayList<>();
      int everyMethodExpected;
      String everyMethodLabel;

      ClassEdits(String target) {
         this.target = target;
      }

      public String getRuntimeTarget() {
         return Mappings.mapClass(this.target);
      }

      Dev1cePatches.ClassEdits edit(String name, String desc, String label, int expected, Dev1cePatches.Edit edit) {
         this.edits.add(new Dev1cePatches.MethodEdit(name, desc, label, expected, edit));
         return this;
      }

      public MethodNode find(ClassNode node, Dev1cePatches.MethodEdit edit) {
         String name = Mappings.mapMethod(this.target, edit.name, edit.desc);
         String desc = Mappings.mapDescriptor(edit.desc);

         for (MethodNode method : node.methods) {
            if (method.name.equals(name) && method.desc.equals(desc)) {
               return method;
            }
         }

         return null;
      }

      public int applyEveryMethod(ClassNode node) {
         int points = 0;

         for (Dev1cePatches.Edit edit : this.everyMethod) {
            for (MethodNode method : node.methods) {
               points += edit.apply(method);
            }
         }

         return points;
      }

      public int getEveryMethodExpected() {
         return this.everyMethodExpected;
      }

      public String getEveryMethodLabel() {
         return this.everyMethodLabel;
      }

      public boolean hasEveryMethodEdits() {
         return !this.everyMethod.isEmpty();
      }
   }

   public interface Edit {
      int apply(MethodNode var1);
   }

   interface InsnFactory {
      InsnList create();
   }

   public static final class MethodEdit {
      public final String name;
      public final String desc;
      public final String label;
      public final int expected;
      final Dev1cePatches.Edit edit;

      MethodEdit(String name, String desc, String label, int expected, Dev1cePatches.Edit edit) {
         this.name = name;
         this.desc = desc;
         this.label = label;
         this.expected = expected;
         this.edit = edit;
      }

      public int apply(MethodNode method) {
         return this.edit.apply(method);
      }

      public String describe() {
         return this.name + this.desc + " " + this.label;
      }
   }
}
