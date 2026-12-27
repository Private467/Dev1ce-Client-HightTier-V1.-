package dev.dev1ce.module;

import dev.dev1ce.client.inventory.ItemPolicyService;
import dev.dev1ce.module.catalog.ModuleCatalog;
import dev.dev1ce.setting.BooleanSetting;
import dev.dev1ce.setting.ChoiceSetting;
import dev.dev1ce.setting.ColorSetting;
import dev.dev1ce.setting.NumberSetting;
import dev.dev1ce.setting.RangeSetting;
import dev.dev1ce.setting.Setting;
import dev.dev1ce.setting.StringListSetting;
import java.util.List;

public abstract class CatalogModule extends Module {
   protected CatalogModule(String id, String name, ModuleCategory category) {
      super(id, name, ModuleCatalog.description(name), category);

      for (Setting<?> setting : ModuleCatalog.settings(name)) {
         this.add(setting);
      }
   }

   protected final boolean flag(String key) {
      return ((BooleanSetting)this.findSetting(key)).isEnabled();
   }

   protected final float number(String key) {
      return ((NumberSetting)this.findSetting(key)).floatValue();
   }

   protected final int choice(String key) {
      return ((ChoiceSetting)this.findSetting(key)).index();
   }

   protected final RangeSetting.Value range(String key) {
      return ((RangeSetting)this.findSetting(key)).get();
   }

   protected final List<String> names(String key) {
      return ((StringListSetting)this.findSetting(key)).get();
   }

   protected final ColorSetting.Value color(String key) {
      return ((ColorSetting)this.findSetting(key)).get();
   }

   protected final void itemPolicy(String key) {
      ((StringListSetting)this.findSetting(key)).normalizeWith(ItemPolicyService::canonicalize);
   }
}
