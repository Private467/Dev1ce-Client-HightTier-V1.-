package dev.dev1ce.client.target;

import java.util.ArrayList;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.function.Predicate;
import dev.dev1ce.client.ClientContext;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.util.MovingObjectPosition;

public final class RelationshipService {
   private static final Map<Entity, Integer> FLAGS = new WeakHashMap<>();
   private static Predicate<Entity> teamResolver;

   private RelationshipService() {
   }

   public static int flags(Entity entity) {
      Integer value = FLAGS.get(entity);
      int flags = value == null ? 0 : value;
      // Re-evaluate equipment/scoreboard at use time, including between render frames.
      return teamResolver == null ? flags : (flags & ~1) | (teamResolver.test(entity) ? 1 : 0);
   }

   public static void setTeamResolver(Predicate<Entity> resolver) {
      teamResolver = resolver;
      clear(1);
   }

   public static boolean friendlyCrosshair(ClientContext c) {
      if (!c.ready()) return false;
      MovingObjectPosition hit = c.minecraft().objectMouseOver;
      return hit != null && hit.typeOfHit == MovingObjectPosition.MovingObjectType.ENTITY
         && hit.entityHit instanceof EntityPlayer && (flags(hit.entityHit) & 1) != 0;
   }

   public static void set(Entity entity, int mask, boolean value) {
      Integer stored = FLAGS.get(entity);
      int previous = stored == null ? 0 : stored;
      int next = value ? previous | mask : previous & ~mask;
      if (next == 0) {
         FLAGS.remove(entity);
      } else {
         FLAGS.put(entity, next);
      }
   }

   public static void clear(int mask) {
      for (Entity entity : new ArrayList<>(FLAGS.keySet())) {
         set(entity, mask, false);
      }
   }

   public static void clear() {
      FLAGS.clear();
   }

   public static boolean hostile(Entity entity) {
      return (flags(entity) & 7) == 0;
   }
}
