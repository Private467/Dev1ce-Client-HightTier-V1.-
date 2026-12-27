package dev.dev1ce;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import dev.dev1ce.client.ClientContext;
import dev.dev1ce.config.ConfigurationJson;
import dev.dev1ce.config.ModuleConfiguration;
import dev.dev1ce.config.json.JsonRuntime;
import dev.dev1ce.inject.Mappings;
import dev.dev1ce.inject.transform.Dev1cePatches;
import dev.dev1ce.module.CoreModules;
import dev.dev1ce.module.Module;
import dev.dev1ce.module.ModuleManager;
import dev.dev1ce.shaded.asm.ClassReader;
import dev.dev1ce.shaded.asm.Opcodes;
import dev.dev1ce.shaded.asm.tree.AbstractInsnNode;
import dev.dev1ce.shaded.asm.tree.ClassNode;
import dev.dev1ce.shaded.asm.tree.FieldNode;
import dev.dev1ce.shaded.asm.tree.FieldInsnNode;
import dev.dev1ce.shaded.asm.tree.InsnNode;
import dev.dev1ce.shaded.asm.tree.LdcInsnNode;
import dev.dev1ce.shaded.asm.tree.MethodInsnNode;
import dev.dev1ce.shaded.asm.tree.MethodNode;
import java.io.IOException;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class ProjectSmokeTest {
   private static final Pattern CLIENT_CLASS = Pattern.compile("dev/dev1ce/[A-Za-z0-9_$/]+");

   public static void main(String[] args) throws Exception {
      assert "<******> hello".equals(dev.dev1ce.module.render.StreamerModeModule.maskName("<MyName> hello", "MyName"));
      assert "**\u00a7b****".equals(dev.dev1ce.module.render.StreamerModeModule.maskName("My\u00a7bName", "myname"));
      assert "hello".equals(dev.dev1ce.module.render.StreamerModeModule.maskName("hello", "MyName"));
      assert dev.dev1ce.module.render.StreamerModeModule.maskName(null, "MyName") == null;
      BridgeAssistCheck.run();
      StrafeHelperCheck.run();
      ModuleManager manager = new ModuleManager(new ClientContext(null));
      CoreModules.register(manager);
      assert manager.all().size() == 37 : "Only the 37 menu modules should be registered";
      FastPlaceCheck.run();
      CombatInputCheck.run();
      TeamsCheck.run();
      dev.dev1ce.config.InitialSettings.applyMissing(manager);
      BacktrackCheck.run(manager);
      Module restoredReset = manager.find("sprintreset");
      dev.dev1ce.setting.ChoiceSetting resetMode = (dev.dev1ce.setting.ChoiceSetting)restoredReset.findSetting("mode");
      assert resetMode.format().equals("WTap") : "Restored WTap must be the default";
      assert resetMode.getOptions().equals(java.util.Arrays.asList("WTap", "Sneak", "NoStop"));
      assert restoredReset.visibleSettings().contains(restoredReset.findSetting("duration"));
      dev.dev1ce.setting.Setting<?> chordSetting = restoredReset.findSetting("s_tap_require_ws");
      assert Boolean.FALSE.equals(chordSetting.get()) : "W+S chord changed the default behavior";
      assert !restoredReset.settingVisible("s_tap_require_ws");
      restoredReset.findSetting("configuration").parseAndSet("Manual");
      assert restoredReset.settingVisible("s_tap_require_ws");
      restoredReset.findSetting("s_tap_followup").parseAndSet("true");
      assert restoredReset.settingVisible("direct_s_tap_ticks");
      resetMode.parseAndSet("NoStop");
      assert !restoredReset.settingVisible("s_tap_require_ws");
      assert restoredReset.settingVisible("adaptive_spacing");
      assert restoredReset.settingVisible("s_tap_followup");
      assert restoredReset.settingVisible("direct_s_tap_ticks");
      restoredReset.findSetting("adaptive_spacing").parseAndSet("true");
      assert restoredReset.settingVisible("spacing_distance");
      assert restoredReset.settingVisible("s_tap_ticks");
      assert !restoredReset.settingVisible("direct_s_tap_ticks");
      restoredReset.findSetting("adaptive_spacing").parseAndSet("false");
      restoredReset.findSetting("s_tap_followup").parseAndSet("false");
      resetMode.parseAndSet("WTap");
      restoredReset.findSetting("configuration").parseAndSet("Automatic");
      assert !restoredReset.settingVisible("s_tap_require_ws");
      for (String label : new String[]{"WTap", "Sneak", "NoStop"}) {
         resetMode.parseAndSet(label);
         assert restoredReset.statusText().equals(label);
         assert !dev.dev1ce.client.gui.settings.ModuleSettingsLayout.controls(restoredReset).isEmpty();
      }
      resetMode.parseAndSet("2");
      assert resetMode.format().equals("NoStop") : "Numeric legacy profiles changed meaning";
      resetMode.restoreSaved();
      dev.dev1ce.config.SettingCodec.decode(resetMode, new com.google.gson.JsonPrimitive("Adaptive"));
      assert resetMode.format().equals("WTap") : "Removed Adaptive profile did not fall back to WTap";
      Module jumpReset = manager.find("velocity");
      assert jumpReset.findSetting("jump_tick").format().equals("1.0");
      assert jumpReset.findSetting("min_horizontal_kb").format().equals("0.0");
      assert jumpReset.visibleSettings().contains(jumpReset.findSetting("jump_tick"));
      assert jumpReset.visibleSettings().contains(jumpReset.findSetting("min_horizontal_kb"));
      Module hud = manager.find("gui");
      dev.dev1ce.client.gui.GuiAppearance.configureMissing(hud);
      assert hud.getDisplayName().equals("GUI");
      assert hud.findSetting("scale") != null;
      assert hud.findSetting("streamproof") != null;
      assert hud.findSetting("accent_color") != null;
      assert hud.findSetting("allow_input") != null;
      assert hud.findSetting("wide") != null;
      assert hud.findSetting("ui_size") != null;
      assert hud.visibleSettings().size() == 6;
      assert dev.dev1ce.client.gui.ClickGuiScreen.class != null;
      assert dev.dev1ce.inject.NativeBridge.class.getDeclaredMethod(
         "hatFrame", Object.class, int.class, int.class, int.class, int.class, int.class, int.class, int.class, int.class, float.class, float.class, boolean.class
      ) != null;
      assert manager.find("modoverlays") == null;
      assert manager.find("hitselect").findSetting("mode").format().equals("Burst");
      Module autoBlock = manager.find("autoblock");
      assert autoBlock.visibleSettings().size() == 5;
      assert autoBlock.findSetting("mode").format().equals("Active");
      assert Boolean.FALSE.equals(autoBlock.findSetting("require_right_click").get());
      assert ((Number)autoBlock.findSetting("block_min").get()).intValue() == 10;
      assert ((Number)autoBlock.findSetting("block_max").get()).intValue() == 50;
      assert ((Number)autoBlock.findSetting("chance").get()).intValue() == 100;
      ((dev.dev1ce.setting.NumberSetting)autoBlock.findSetting("block_min")).loadNumber(75);
      autoBlock.afterSettingControl("block_min", manager.context());
      assert ((Number)autoBlock.findSetting("block_max").get()).intValue() == 75;
      autoBlock.findSetting("block_min").restoreSaved();
      autoBlock.findSetting("block_max").restoreSaved();
      Module comboCounter = manager.find("combocounter");
      assert comboCounter.getCategory() == dev.dev1ce.module.ModuleCategory.RENDER;
      assert dev.dev1ce.client.gui.settings.ModuleSettingsLayout.controls(comboCounter).size() == 3;
      assert ((Number)comboCounter.findSetting("combo_timeout").get()).intValue() == 1300;
      assert comboCounter.findSetting("accent_color") == null;
      checkComboFont();
      assert manager.find("autostrafe") == null;
      assert manager.find("strafehelper").getCategory() == dev.dev1ce.module.ModuleCategory.UTILITY;
      assert manager.find("fastplace").getDisplayName().equals("Fast Place");
      Module clickSound = manager.find("click_sound");
      assert clickSound.findSetting("sound").format().equals("Default");
      assert ((dev.dev1ce.setting.ChoiceSetting)clickSound.findSetting("sound")).getOptions()
         .equals(java.util.Arrays.asList("Default", "Butterfly"));
      assert Boolean.FALSE.equals(clickSound.findSetting("fast_place").get());
      assert dev.dev1ce.client.gui.settings.ModuleSettingsLayout.controls(clickSound).stream()
         .anyMatch(control -> control.setting == clickSound.findSetting("fast_place"));
      for (String resource : new String[]{"/assets/dev1ce/butterfly.wav", "/assets/dev1ce/fastplace.wav"}) {
         try (java.io.InputStream wav = dev.dev1ce.inject.Platform.openResource(resource)) {
            assert wav != null;
            try (javax.sound.sampled.AudioInputStream ais = javax.sound.sampled.AudioSystem.getAudioInputStream(new java.io.BufferedInputStream(wav))) {
               assert ais.getFrameLength() > 0 && ais.getFormat().getFrameSize() == 4;
            }
         }
      }
      Module hitParticles = manager.find("hitparticles");
      assert hitParticles.getCategory() == dev.dev1ce.module.ModuleCategory.RENDER;
      assert ((Number)hitParticles.findSetting("amount").get()).intValue() == 12;
      assert dev.dev1ce.client.gui.settings.ModuleSettingsLayout.controls(hitParticles).stream()
         .anyMatch(control -> control.setting == hitParticles.findSetting("amount"));
      checkCleanStateAndProfiles(manager);
      checkEspGeometry();
      Module skinChanger = manager.find("skinchanger");
      assert Boolean.TRUE.equals(skinChanger.findSetting("local_cape").get());
      assert skinChanger.visibleSettings().contains(skinChanger.findSetting("local_cape"));
      dev.dev1ce.setting.ChoiceSetting skinSource = (dev.dev1ce.setting.ChoiceSetting)skinChanger.findSetting("source");
      dev.dev1ce.setting.ChoiceSetting bodyModel = (dev.dev1ce.setting.ChoiceSetting)skinChanger.findSetting("body_model");
      assert bodyModel.format().equals("Auto");
      for (int source = 0; source < skinSource.getOptions().size(); source++) {
         skinSource.set(source);
         assert dev.dev1ce.client.gui.settings.ModuleSettingsLayout.controls(skinChanger).stream()
            .anyMatch(control -> control.setting == bodyModel) : "Missing body model selector for " + skinSource.format();
      }
      skinSource.set(0);
      Module hitSelect = manager.find("hitselect");
      assert hitSelect.findSetting("mode").format().equals("Burst");
      hitSelect.findSetting("mode").parseAndSet("Counter");
      assert hitSelect.visibleSettings().contains(hitSelect.findSetting("counter_delay"));
      assert ((Number)hitSelect.findSetting("counter_delay").get()).intValue() == 1;
      assert ((Number)hitSelect.findSetting("counter_wait").get()).intValue() == 4;
      hitSelect.findSetting("mode").restoreSaved();
      Module sprintReset = manager.find("sprintreset");
      assert Boolean.FALSE.equals(sprintReset.findSetting("s_tap_followup").get());
      assert Boolean.FALSE.equals(sprintReset.findSetting("adaptive_spacing").get());
      assert dev.dev1ce.client.gui.settings.ModuleSettingsLayout.controls(sprintReset).stream()
         .anyMatch(control -> control.setting == sprintReset.findSetting("adaptive_spacing"));
      dev.dev1ce.setting.ChoiceSetting sprintMode = (dev.dev1ce.setting.ChoiceSetting)sprintReset.findSetting("mode");
      sprintMode.set(1);
      assert !sprintReset.visibleSettings().contains(sprintReset.findSetting("adaptive_spacing"));
      assert !sprintReset.visibleSettings().contains(sprintReset.findSetting("s_tap_followup"));
      sprintMode.set(2);
      assert sprintReset.visibleSettings().contains(sprintReset.findSetting("adaptive_spacing"));
      assert sprintReset.visibleSettings().contains(sprintReset.findSetting("s_tap_followup"));
      sprintMode.set(0);
      Module esp = manager.find("player_esp");
      assert Boolean.FALSE.equals(esp.findSetting("hide_bots").get()) : "ESP silently hides Anti Bot candidates";
      assert Boolean.FALSE.equals(esp.findSetting("chams").get());
      assert dev.dev1ce.client.gui.settings.ModuleSettingsLayout.controls(esp).stream()
         .anyMatch(control -> control.setting == esp.findSetting("hide_bots")) : "Missing ESP filter control";
      assert dev.dev1ce.client.gui.settings.ModuleSettingsLayout.controls(esp).stream()
         .anyMatch(control -> control.setting == esp.findSetting("chams")) : "Missing ESP chams control";
      assert ((Number)sprintReset.findSetting("duration").get()).intValue() == 2;
      dev.dev1ce.setting.NumberSetting cps = (dev.dev1ce.setting.NumberSetting)manager.find("autoclicker").findSetting("target_cps");
      assert cps.getMinimum() == 8 && cps.getMaximum() == 22 && cps.intValue() == 12;
      cps.loadNumber(45);
      assert cps.intValue() == 22 : "A saved legacy value exceeded the original maximum";
      Module autoClicker = manager.find("autoclicker");
      Module teams = manager.find("teams");
      for (String key : new String[]{"match_armor", "match_scoreboard", "match_self_color"}) {
         assert Boolean.TRUE.equals(teams.findSetting(key).get());
         assert dev.dev1ce.client.gui.settings.ModuleSettingsLayout.controls(teams).stream()
            .anyMatch(control -> control.setting == teams.findSetting(key)) : "Missing automatic Teams control: " + key;
      }
      for (Module module : manager.all()) {
         assert dev.dev1ce.module.catalog.ModuleCatalog.appearsInMenu(module.getName());
         assert module.getClass().getPackage().getName().startsWith("dev.dev1ce.module.");
      }
      checkProfileActivation(manager);

      JsonObject configuration = new JsonObject();
      configuration.addProperty("profile", "caf\u00e9 \u4e16\u754c");
      configuration.addProperty("__bind", 4294967295L);
      JsonArray settings = new JsonArray();
      settings.add(configuration.get("profile"));
      settings.add(configuration.get("__bind"));
      configuration.add("settings", settings);
      assert ConfigurationJson.parse(ConfigurationJson.print(configuration)).equals(configuration);
      try {
         ConfigurationJson.parse(JsonRuntime.cString("{invalid"));
         throw new AssertionError("Malformed configuration was accepted");
      } catch (IOException expected) {
         assert expected.getMessage() != null;
      }

      ClassNode transformer = new ClassNode();
      new ClassReader("dev.dev1ce.inject.transform.Dev1cePatches").accept(transformer, 0);
      for (FieldNode field : transformer.fields) {
         checkClassReferences(field.value);
      }
      for (MethodNode method : transformer.methods) {
         for (AbstractInsnNode instruction : method.instructions) {
            if (instruction instanceof LdcInsnNode) {
               checkClassReferences(((LdcInsnNode)instruction).cst);
            }
         }
      }

      Mappings.load(null);
      boolean disconnectPatched = false;
      boolean overlayPatched = false;
      boolean autoBlockPatched = false;
      boolean chamsPatched = false;
      for (Dev1cePatches.ClassEdits patch : Dev1cePatches.create(false)) {
         for (Dev1cePatches.MethodEdit edit : patch.edits) {
            assert !edit.name.equals("sendChatMessage") : "In-game configuration command is still registered";
            if (edit.name.equals("doRender") && patch.target.endsWith("RendererLivingEntity")) {
               ClassNode living = new ClassNode();
               new ClassReader("net.minecraft.client.renderer.entity.RendererLivingEntity").accept(living, 0);
               MethodNode method = patch.find(living, edit);
               assert method != null && edit.apply(method) > 0 : "Missing living renderer chams hook";
               chamsPatched = true;
            } else if (edit.name.equals("runTick") && edit.expected == 1) {
               ClassNode minecraft = new ClassNode();
               new ClassReader("net.minecraft.client.Minecraft").accept(minecraft, 0);
               MethodNode method = patch.find(minecraft, edit);
               assert method != null && edit.apply(method) == 1 : "Missing Auto Block attack-input hook";
               autoBlockPatched = true;
            } else if (edit.name.equals("renderWorldPass")) {
               ClassNode renderer = new ClassNode();
               new ClassReader("net.minecraft.client.renderer.EntityRenderer").accept(renderer, 0);
               MethodNode method = patch.find(renderer, edit);
               assert method != null && edit.apply(method) == 1 : "Missing overlay hook on actual Minecraft renderer";
               int overlay = -1, optionalHand = -1, index = 0, clears = 0;
               for (AbstractInsnNode instruction : method.instructions) {
                  if (instruction instanceof MethodInsnNode) {
                     MethodInsnNode call = (MethodInsnNode)instruction;
                     if (call.name.equals("renderWorldOverlays")) overlay = index;
                     if (call.name.equals("renderFirstPersonHand")) optionalHand = index;
                     if (call.owner.equals("net/minecraft/client/renderer/GlStateManager") && call.name.equals("clear")) clears++;
                  } else if (instruction instanceof FieldInsnNode && optionalHand < 0
                        && ((FieldInsnNode)instruction).name.equals("renderHand")) optionalHand = index;
                  index++;
               }
               assert overlay >= 0 && optionalHand > overlay : "ESP still depends on drawing the hand";
               assert clears == 2 : "Overlay hook changed Minecraft depth clearing";
               overlayPatched = true;
            } else if (edit.name.equals("onDisconnect")) {
               MethodNode method = new MethodNode(Opcodes.ACC_PUBLIC, edit.name, edit.desc, null, null);
               method.instructions.add(new InsnNode(Opcodes.RETURN));
               assert edit.apply(method) == edit.expected;
               assert method.instructions.getFirst().getOpcode() == Opcodes.ALOAD;
               assert ((dev.dev1ce.shaded.asm.tree.VarInsnNode)method.instructions.getFirst()).var == 1;
               MethodInsnNode call = (MethodInsnNode)method.instructions.getFirst().getNext();
               assert call.name.equals("disconnect") && call.desc.equals(edit.desc);
               assert dev.dev1ce.client.event.ClientEventBridge.class
                  .getMethod("disconnect", net.minecraft.util.IChatComponent.class).getReturnType() == void.class;
               disconnectPatched = true;
            }
         }
      }
      assert disconnectPatched : "Disconnect reason patch was not exercised";
      assert overlayPatched : "World overlay patch was not exercised";
      assert autoBlockPatched : "Auto Block attack-input patch was not exercised";
      assert chamsPatched : "Player chams patch was not exercised";
      System.out.println("Passed: 37 internal menu modules, Backtrack checks, Strafe Helper input checks, ESP hook, combat input schedules, profile activation and configuration.");
   }

   private static void checkCleanStateAndProfiles(ModuleManager manager) throws Exception {
      for (Module m : manager.all()) {
         assert !m.isEnabled() : "Module " + m.getId() + " should start disabled on clean startup";
      }
      java.nio.file.Path folder = java.nio.file.Files.createTempDirectory("dev1ce-preset-test");
      java.nio.file.Path config = folder.resolve("config.json");
      java.nio.file.Path checkpoint = folder.resolve("config.json.active");
      Module reset = manager.find("sprintreset");
      try {
         dev.dev1ce.config.ConfigStore store = new dev.dev1ce.config.ConfigStore(config);
         dev.dev1ce.client.gui.profile.ProfileServices.Host profiles =
            new dev.dev1ce.client.gui.profile.ProfileServices.FilesHost(manager, folder.resolve("profiles"), store);
         assert profiles.records().isEmpty() : "Fresh install must have zero saved or built-in profiles";
         reset.findSetting("duration").parseAndSet("4");
         profiles.save("user-clean-check", false);
         assert profiles.records().stream().filter(row -> row.name.equals("user-clean-check")).count() == 1;
         reset.findSetting("duration").parseAndSet("3");
         store.save(manager);
         store.load(manager);
         assert ((Number)reset.findSetting("duration").get()).intValue() == 3 : "Config load replaced a subsequent user edit";
         profiles.load("user-clean-check");
         assert "user-clean-check".equals(profiles.current()) && !profiles.pending();
         assert ((Number)reset.findSetting("duration").get()).intValue() == 4;
         reset.findSetting("duration").restoreSaved();
         profiles.delete("user-clean-check");
         assert profiles.records().isEmpty();
         java.nio.file.Files.write(config, ConfigurationJson.print(new JsonObject()));
         java.nio.file.Files.write(checkpoint, ConfigurationJson.print(ModuleConfiguration.serialize(manager,
            ModuleConfiguration.Scope.PROFILE, java.util.Collections.emptyList())));
         store.load(manager);
      } finally {
         java.nio.file.Files.deleteIfExists(checkpoint);
         java.nio.file.Files.deleteIfExists(config);
         java.nio.file.Files.deleteIfExists(folder.resolve("profiles"));
         java.nio.file.Files.deleteIfExists(folder);
      }
   }

   private static void checkComboFont() {
      int style = dev.dev1ce.client.render.font.CanvasFonts.COMBO_STYLE;
      float[] identity = {1, 0, 0, 1, 0, 0};
      for (char glyph : "0123456789HITCOMB".toCharArray()) {
         dev.dev1ce.client.render.font.CanvasFonts.Text text = dev.dev1ce.client.render.font.CanvasFonts.text(
            Character.toString(glyph), 0, 0, 36, 18, identity, style);
         assert !text.batches.isEmpty() : "Missing Combo Counter glyph " + glyph;
         boolean visible = false;
         for (dev.dev1ce.client.render.font.CanvasFonts.Batch batch : text.batches) {
            int minX = batch.width, minY = batch.height, maxX = 0, maxY = 0;
            for (float[] vertex : batch.vertices) {
               int x = Math.round(vertex[2] * batch.width);
               int y = Math.round(vertex[3] * batch.height);
               minX = Math.min(minX, x);
               minY = Math.min(minY, y);
               maxX = Math.max(maxX, x);
               maxY = Math.max(maxY, y);
            }
            for (int y = minY; y < maxY && !visible; y++) {
               for (int x = minX; x < maxX && !visible; x++) {
                  visible = batch.pixels[y * batch.width + x] != 0;
               }
            }
         }
         assert visible : "Blank Combo Counter glyph " + glyph;
      }
   }

   private static void checkProfileActivation(ModuleManager manager) {
      JsonObject hidden = new JsonObject();
      hidden.addProperty("__on", true);
      hidden.addProperty("__bind", 45);
      hidden.addProperty("__hold", true);
      hidden.addProperty("distance", 3.06);
      JsonObject visible = new JsonObject();
      visible.addProperty("__on", true);
      visible.addProperty("__bind", 46);
      JsonObject profile = new JsonObject();
      profile.add("Reach", hidden);
      profile.add("Auto Clicker", visible);
      profile.add("Auto Duel", visible);
      JsonObject oldFastPlace = new JsonObject();
      oldFastPlace.addProperty("__on", true);
      oldFastPlace.addProperty("max_cps", 3);
      profile.add("Fast Place", oldFastPlace);
      ModuleConfiguration.apply(manager, profile, ModuleConfiguration.Scope.PROFILE);
      manager.applyPendingChanges();
      Module reach = manager.find("reach");
      Module clicker = manager.find("autoclicker");
      assert reach == null : "Removed module available to profiles or commands";
      assert clicker.isEnabled() && clicker.getBinding() == 46 : "Visible module failed to load from a profile";
      assert manager.find("autoduel") == null : "Removed controller available to old profiles";
      Module rightClicker = manager.find("Right Clicker");
      assert rightClicker == manager.find("fastplace") && rightClicker.isEnabled();
      assert ((Number)rightClicker.findSetting("max_cps").get()).floatValue() == 3 : "Legacy Fast Place CPS was lost";
   }

   @SuppressWarnings("unchecked")
   private static void checkEspGeometry() throws Exception {
      assert dev.dev1ce.client.render.RenderMath.visibleBounds(-5, 25, 110, 75, 100, 100)
         : "Box crossing the screen was rejected";
      assert !dev.dev1ce.client.render.RenderMath.visibleBounds(110, 25, 120, 75, 100, 100);
      dev.dev1ce.client.render.world.BlockMesh.Region region = new dev.dev1ce.client.render.world.BlockMesh.Region(0, 0);
      dev.dev1ce.setting.ColorSetting.Value color = new dev.dev1ce.setting.ColorSetting.Value(1, 1, 1);
      for (int i = 0; i < 8193; i++) {
         region.blocks.add(new dev.dev1ce.client.render.world.BlockMesh.Position(i & 15, i >> 8, i >> 4 & 15, 1, color));
      }
      dev.dev1ce.client.render.world.BlockMesh.rebuild(region);
      assert region.indices[8192 * 24] >= 65536 : "Dense block mesh wrapped its vertex indices";
      ModuleManager fixture = new ModuleManager(new ClientContext(null));
      dev.dev1ce.module.render.PlayerEspModule esp = new dev.dev1ce.module.render.PlayerEspModule();
      // Use the real settings/geometry path without requiring an OpenGL window.
      CoreModules.register(fixture);
      dev.dev1ce.config.InitialSettings.applyMissing(fixture);
      esp = (dev.dev1ce.module.render.PlayerEspModule)fixture.find("player_esp");
      java.lang.reflect.Field rowField = esp.getClass().getDeclaredField("rows");
      rowField.setAccessible(true);
      java.util.List<dev.dev1ce.module.render.PlayerEspModule.Row> rows =
         (java.util.List<dev.dev1ce.module.render.PlayerEspModule.Row>)rowField.get(esp);
      double[] position = {0, -.9, -5};
      rows.add(new dev.dev1ce.module.render.PlayerEspModule.Row(position, position,
         new net.minecraft.util.AxisAlignedBB(-.3, 0, -.3, .3, 1.8, .3), color, 25, 0, 1, 0, false));
      float[] identity = {1,0,0,0, 0,1,0,0, 0,0,1,0, 0,0,0,1};
      float[] perspective = {1,0,0,0, 0,1,0,0, 0,0,-1.002002F,-1, 0,0,-.2002002F,0};
      dev.dev1ce.client.render.DrawPlan plan = esp.screenPlan(dev.dev1ce.client.render.RenderAccess.fixtureFrame(
         1920, 1080, identity, perspective, new double[]{0,0,0}), .5F);
      assert plan.operations().stream().anyMatch(op -> op.kind.equals("vertices2") && op.values.length == 9)
         : "Visible player did not produce a 2D box";
      for (dev.dev1ce.client.render.DrawPlan.Op op : plan.operations()) {
         for (float value : op.values) assert Float.isFinite(value) : "Invalid ESP geometry";
      }
      dev.dev1ce.client.render.DrawPlan box = new dev.dev1ce.client.render.DrawPlan().graphics(169008);
      assert box.operations().get(0).values.length == 73 : "3D box lost edges";
   }

   private static void checkClassReferences(Object value) {
      if (value instanceof String) {
         Matcher matcher = CLIENT_CLASS.matcher((String)value);
         while (matcher.find()) {
            String path = "/" + matcher.group() + ".class";
            assert ProjectSmokeTest.class.getResource(path) != null : "Missing injected class " + path;
         }
      }
   }
}
