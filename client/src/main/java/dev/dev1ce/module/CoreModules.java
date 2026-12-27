package dev.dev1ce.module;

import dev.dev1ce.module.catalog.ModuleCatalog;
import dev.dev1ce.module.combat.AimAssistModule;
import dev.dev1ce.module.combat.AutoBlockModule;
import dev.dev1ce.module.combat.AutoClickerModule;
import dev.dev1ce.module.combat.AutoWeaponModule;
import dev.dev1ce.module.combat.BacktrackModule;
import dev.dev1ce.module.combat.HitSelectModule;
import dev.dev1ce.module.combat.SprintResetModule;
import dev.dev1ce.module.combat.VelocityModule;
import dev.dev1ce.module.combat.WeaponsModule;
import dev.dev1ce.module.movement.InstantStopModule;
import dev.dev1ce.module.movement.NoJumpDelayModule;
import dev.dev1ce.module.movement.SprintModule;
import dev.dev1ce.module.render.AntiDebuffModule;
import dev.dev1ce.module.render.BlockEspModule;
import dev.dev1ce.module.render.ComboCounterModule;
import dev.dev1ce.module.render.FreeLookModule;
import dev.dev1ce.module.render.GuiModule;
import dev.dev1ce.module.render.IndicatorsModule;
import dev.dev1ce.module.render.NoHurtCamModule;
import dev.dev1ce.module.render.NotificationsModule;
import dev.dev1ce.module.render.PlayerEspModule;
import dev.dev1ce.module.utility.AntiBotModule;
import dev.dev1ce.module.utility.BlinkModule;
import dev.dev1ce.module.utility.ClickSoundModule;
import dev.dev1ce.module.utility.NoHitDelayModule;
import dev.dev1ce.module.utility.TeamsModule;
import dev.dev1ce.module.world.AutoToolModule;
import dev.dev1ce.module.world.BridgeAssistModule;
import dev.dev1ce.module.world.FastPlaceModule;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class CoreModules {
   private CoreModules() {
   }

   public static void register(ModuleManager manager) {
      WeaponsModule weapons = new WeaponsModule();
      ClickSoundModule clickSound = new ClickSoundModule();
      BlinkModule blink = new BlinkModule(manager);
      List<Module> implemented = new ArrayList<>();
      implemented.add(weapons);
      implemented.add(new AntiDebuffModule());
      implemented.add(new NoJumpDelayModule());
      implemented.add(new NoHitDelayModule());
      implemented.add(new AutoToolModule());
      implemented.add(new dev.dev1ce.module.utility.StrafeHelperModule());
      implemented.add(new AutoWeaponModule(weapons));
      implemented.add(new NoHurtCamModule());
      implemented.add(new SprintModule());
      implemented.add(new AntiBotModule());
      implemented.add(new TeamsModule());
      FreeLookModule freeLook = new FreeLookModule();
      AimAssistModule aimAssist = new AimAssistModule(weapons);
      aimAssist.attachFreeLook(freeLook);
      implemented.add(aimAssist);
      implemented.add(freeLook);
      implemented.add(new InstantStopModule());
      BacktrackModule backtrack = new BacktrackModule(blink);
      implemented.add(backtrack);
      implemented.add(new SprintResetModule(weapons, backtrack));
      implemented.add(new VelocityModule(weapons));
      implemented.add(blink);
      implemented.add(new AutoClickerModule(weapons, clickSound));
      implemented.add(clickSound);
      implemented.add(new AutoBlockModule());
      implemented.add(new BridgeAssistModule());
      implemented.add(new FastPlaceModule(clickSound));
      implemented.add(new HitSelectModule(weapons));
      implemented.add(new PlayerEspModule());
      implemented.add(new dev.dev1ce.module.render.HitParticlesModule());
      implemented.add(new IndicatorsModule());
      implemented.add(new ComboCounterModule());
      implemented.add(new dev.dev1ce.module.render.StreamerModeModule());
      implemented.add(new BlockEspModule());
      implemented.add(new NotificationsModule());
      implemented.add(new GuiModule(manager));
      implemented.add(new dev.dev1ce.module.render.FullbrightModule());
      implemented.add(new dev.dev1ce.module.render.BlockOverlayModule());
      implemented.add(new dev.dev1ce.module.render.KeystrokesModule());
      implemented.add(new dev.dev1ce.module.render.FpsBoostModule());
      implemented.add(new dev.dev1ce.module.render.SkinChangerModule());
      Map<String, Module> byName = new LinkedHashMap<>();

      for (Module module : implemented) {
         if (byName.put(module.getName(), module) != null) {
            throw new IllegalStateException("Duplicate implementation " + module.getName());
         }
      }

      for (String name : ModuleCatalog.moduleNames()) {
         if (ModuleCatalog.appearsInMenu(name)) {
            Module modulex = byName.remove(name);
            if (modulex == null) {
               throw new IllegalStateException("Missing implementation " + name);
            }

            manager.register(modulex);
         }
      }

      if (!byName.isEmpty()) {
         throw new IllegalStateException("Unmatched implementations " + byName.keySet());
      }
   }
}
