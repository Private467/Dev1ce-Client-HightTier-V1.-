package dev.dev1ce;

import dev.dev1ce.client.target.RelationshipService;
import dev.dev1ce.module.utility.TeamsModule;
import net.minecraft.item.ItemArmor;
import net.minecraft.item.ItemStack;

final class TeamsCheck {
   static void run() {
      assert TeamsModule.nameColor("\u00a76[MVP] \u00a79Alice\u00a7f 20", "Alice") == '9';
      assert TeamsModule.nameColor("\u00a76[MVP] \u00a7rAlice", "Alice") == 0;
      assert TeamsModule.nameColor("\u00a7C\u00a7lAlice", "Alice") == 'c';
      assert TeamsModule.nameColor("\u00a7aAliceOther", "Alice") == 0;
      assert TeamsModule.nameColor("Alice", "Alice") == 0;
      assert TeamsModule.nameColor(null, "Alice") == 0;
      assert TeamsModule.automaticMatch(false, 0xff0000, 0xff0000, '9', 'a');
      assert !TeamsModule.automaticMatch(true, 0xff0000, 0x0000ff, 'c', 'c') : "Different armor teams were merged";
      assert TeamsModule.automaticMatch(true, -1, -1, (char)0, (char)0) : "Scoreboard ally with upgraded gear was lost";
      assert TeamsModule.automaticMatch(false, -1, -1, '9', '9');
      assert !TeamsModule.automaticMatch(false, -1, -1, 'f', 'f') : "Default white names were treated as allies";
      assert !TeamsModule.automaticMatch(false, -1, -1, (char)0, (char)0);
      assert !TeamsModule.automaticMatch(false, -2, -1, 'a', 'a') : "Conflicting armor was treated as evidence";

      ItemArmor leather = new ItemArmor(ItemArmor.ArmorMaterial.LEATHER, 0, 0);
      ItemStack helmet = new ItemStack(leather);
      assert TeamsModule.dyedArmorColor(new ItemStack[]{helmet, null}) == -1 : "Undyed leather matched a team";
      leather.setColor(helmet, 0xff0000);
      ItemStack second = new ItemStack(leather);
      leather.setColor(second, 0xff0000);
      ItemStack iron = new ItemStack(new ItemArmor(ItemArmor.ArmorMaterial.IRON, 0, 2));
      assert TeamsModule.dyedArmorColor(new ItemStack[]{helmet, second, iron, null}) == 0xff0000;
      leather.setColor(second, 0x0000ff);
      assert TeamsModule.dyedArmorColor(new ItemStack[]{helmet, second}) == -2;
      leather.removeColor(helmet);
      assert TeamsModule.dyedArmorColor(new ItemStack[]{helmet, iron}) == -1;

      boolean[] ally = {true};
      try {
         RelationshipService.set(null, 2, true);
         RelationshipService.setTeamResolver(entity -> ally[0]);
         assert RelationshipService.flags(null) == 3;
         ally[0] = false;
         assert RelationshipService.flags(null) == 2 : "Changed teams retained a cached ally flag";
         ally[0] = true;
         RelationshipService.clear();
         assert RelationshipService.flags(null) == 1 : "World reset lost the active team resolver";
         RelationshipService.set(null, 2, true);
         RelationshipService.setTeamResolver(null);
         assert RelationshipService.flags(null) == 2 : "Removing Teams erased Anti Bot flags";
      } finally {
         RelationshipService.setTeamResolver(null);
         RelationshipService.clear();
      }
   }
}
