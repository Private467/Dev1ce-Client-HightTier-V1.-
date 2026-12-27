package dev.dev1ce.module.utility;

import dev.dev1ce.client.ClientContext;
import dev.dev1ce.client.target.RelationshipService;
import dev.dev1ce.module.CatalogModule;
import dev.dev1ce.module.ModuleCategory;
import net.minecraft.client.network.NetworkPlayerInfo;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemArmor;
import net.minecraft.item.ItemStack;
import net.minecraft.scoreboard.Team;

public final class TeamsModule extends CatalogModule {
   public static final String[] COLORS = {
      "Black", "Dark blue", "Dark green", "Dark aqua", "Dark red", "Dark purple", "Gold", "Light gray",
      "Dark gray", "Light blue", "Light green", "Light aqua", "Light red", "Light purple", "Yellow", "White"
   };

   public TeamsModule() {
      super("teams", "Teams", ModuleCategory.UTILITY);
   }

   /** Color at the username, excluding rank prefixes and suffixes. Zero means unknown. */
   public static char nameColor(String formatted, String username) {
      if (formatted == null || username == null || username.isEmpty()) return 0;
      StringBuilder plain = new StringBuilder(formatted.length());
      StringBuilder colors = new StringBuilder(formatted.length());
      char color = 0;
      for (int i = 0; i < formatted.length(); i++) {
         char c = formatted.charAt(i);
         if (c == '\u00a7' && i + 1 < formatted.length()) {
            char code = Character.toLowerCase(formatted.charAt(++i));
            if ("0123456789abcdef".indexOf(code) >= 0) color = code;
            else if (code == 'r') color = 0;
         } else {
            plain.append(c);
            colors.append(color);
         }
      }
      int at = plain.indexOf(username);
      while (at >= 0) {
         int end = at + username.length();
         if ((at == 0 || !nameCharacter(plain.charAt(at - 1)))
               && (end == plain.length() || !nameCharacter(plain.charAt(end)))) {
            char selected = colors.charAt(at);
            for (int i = at + 1; i < end; i++) if (colors.charAt(i) != selected) return 0;
            return selected;
         }
         at = plain.indexOf(username, at + 1);
      }
      return 0;
   }

   private static boolean nameCharacter(char c) {
      return c == '_' || c >= '0' && c <= '9' || c >= 'A' && c <= 'Z' || c >= 'a' && c <= 'z';
   }

   public static int dyedArmorColor(ItemStack[] armor) {
      int color = -1;
      if (armor == null) return color;
      for (ItemStack stack : armor) {
         if (stack == null || !(stack.getItem() instanceof ItemArmor)) continue;
         ItemArmor item = (ItemArmor)stack.getItem();
         // Plain leather's default brown and iron/diamond gear are not team evidence.
         if (item.getArmorMaterial() != ItemArmor.ArmorMaterial.LEATHER || !item.hasColor(stack)) continue;
         int dyed = item.getColor(stack) & 0xffffff;
         if (color >= 0 && color != dyed) return -2;
         color = dyed;
      }
      return color;
   }

   public static boolean automaticMatch(boolean sameTeam, int ownArmor, int otherArmor, char ownName, char otherName) {
      // Distinct explicit dyes also disambiguate servers with shared nametag/rank teams.
      if (ownArmor >= 0 && otherArmor >= 0) return ownArmor == otherArmor;
      if (sameTeam) return true;
      if (ownArmor == -2 || otherArmor == -2) return false;
      // Generic white/gray nametags are common even on opposing players.
      return ownName != 0 && ownName == otherName && "01234569abcde".indexOf(ownName) >= 0;
   }

   private static NetworkPlayerInfo info(ClientContext c, EntityPlayer player) {
      return c.minecraft().getNetHandler() == null ? null : c.minecraft().getNetHandler().getPlayerInfo(player.getUniqueID());
   }

   private static Team team(EntityPlayer player, NetworkPlayerInfo info) {
      return player.getTeam() != null ? player.getTeam() : info == null ? null : info.getPlayerTeam();
   }

   private static char color(EntityPlayer player, NetworkPlayerInfo info) {
      char result = nameColor(player.getDisplayName().getFormattedText(), player.getName());
      if ((result == 0 || result == 'f' || result == '7' || result == '8') && info != null && info.getDisplayName() != null) {
         char tab = nameColor(info.getDisplayName().getFormattedText(), player.getName());
         if (tab != 0) result = tab;
      }
      return result;
   }

   public boolean isTeammate(ClientContext c, Entity entity) {
      if (!this.isEnabled() || !c.ready() || !(entity instanceof EntityPlayer) || entity == c.player()
            || entity.worldObj != c.world()) return false;
      EntityPlayer other = (EntityPlayer)entity;
      if (other.isSpectator()) return false;
      int ownArmor = this.flag("match_armor") ? dyedArmorColor(c.player().inventory.armorInventory) : -1;
      int otherArmor = this.flag("match_armor") ? dyedArmorColor(other.inventory.armorInventory) : -1;
      if (ownArmor >= 0 && otherArmor >= 0 && ownArmor == otherArmor) return true;
      if (ownArmor >= 0 && otherArmor >= 0 && ownArmor != otherArmor && this.names("team_colors").isEmpty()) return false;
      NetworkPlayerInfo ownInfo = info(c, c.player()), otherInfo = info(c, other);
      Team ownTeam = team(c.player(), ownInfo), otherTeam = team(other, otherInfo);
      boolean sameTeam = ownTeam != null && otherTeam != null && ownTeam.isSameTeam(otherTeam);
      if (this.flag("match_scoreboard") && sameTeam && !(ownArmor >= 0 && otherArmor >= 0 && ownArmor != otherArmor)) return true;
      char otherColor = color(other, otherInfo);
      int index = "0123456789abcdef".indexOf(otherColor);
      if (index >= 0 && this.names("team_colors").contains(COLORS[index])) return true;
      return this.flag("match_self_color") && automaticMatch(false, ownArmor, otherArmor, color(c.player(), ownInfo), otherColor);
   }

   @Override
   protected void onDisable(ClientContext context) {
      RelationshipService.clear(1);
   }

   @Override
   public void onWorldUnload(ClientContext context) {
      RelationshipService.clear(1);
   }
}
