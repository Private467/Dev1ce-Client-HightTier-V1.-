package dev.dev1ce.client.placement;

import dev.dev1ce.client.ClientContext;
import dev.dev1ce.client.action.ActionAccess;
import dev.dev1ce.client.action.ModuleActionService;
import dev.dev1ce.client.inventory.InventoryActions;
import java.util.function.IntUnaryOperator;
import net.minecraft.entity.player.InventoryPlayer;
import net.minecraft.item.ItemStack;

public final class PlacementSelection {
   private static int preferred;
   private static boolean startAfterCurrent;
   private static Object selectionOwner;
   private static PlacementSelection.Inventory inventoryOwner;
   private static Object restorationOwner;
   private static int originalSlot;
   private static boolean originalWasBlock;
   private static int inactivity;
   private static int capturedType;
   private static int capturedCount;
   private static int lastSlot;
   private static int repetitions;

   private PlacementSelection() {
   }

   public static synchronized void remember(int type, boolean afterCurrent) {
      preferred = type;
      startAfterCurrent = afterCurrent;
   }

   public static PlacementSelection.Inventory inventory(final InventoryPlayer player) {
      return new PlacementSelection.Inventory() {
         @Override
         public int current() {
            return player.currentItem;
         }

         @Override
         public void current(int slot) {
            player.currentItem = slot;
         }

         private ItemStack at(int slot) {
            return player.getStackInSlot(slot);
         }

         @Override
         public boolean stack(int slot) {
            return this.at(slot) != null;
         }

         @Override
         public boolean item(int slot) {
            return this.at(slot) != null && this.at(slot).getItem() != null;
         }

         @Override
         public int type(int slot) {
            return InventoryActions.type(this.at(slot));
         }

         @Override
         public boolean block(int slot) {
            return ActionAccess.isBlock(this.at(slot));
         }

         @Override
         public int count(int slot) {
            return this.at(slot).stackSize;
         }
      };
   }

   public static synchronized void frameReset() {
      if (selectionOwner != null) {
         ModuleActionService.release(selectionOwner);
      }

      selectionOwner = null;
      inactivity++;
      preferred = 0;
      startAfterCurrent = false;
   }

   public static synchronized void capture(PlacementSelection.Inventory i) {
      if (capturedType == 0) {
         int slot = i.current();
         if (i.stack(slot) && i.block(slot)) {
            capturedType = i.type(slot);
            capturedCount = i.count(slot);
            if (Integer.compareUnsigned(inactivity, 20) > 0 || lastSlot != slot) {
               repetitions = capturedCount;
            }

            inactivity = 0;
            lastSlot = slot;
         }
      }
   }

   public static void capture(ClientContext c) {
      if (c.ready()) {
         capture(inventory(c.player().inventory));
      }
   }

   public static synchronized void consume(PlacementSelection.Inventory i) {
      if (capturedType != 0) {
         int slot = i.current();
         boolean depleted = !i.stack(slot) || !i.item(slot) || i.type(slot) == 0;
         if (!depleted && i.count(slot) < capturedCount) {
            depleted = --repetitions == 0;
         }

         if (depleted) {
            preferred = capturedType;
            startAfterCurrent = true;
         }

         capturedType = 0;
      }
   }

   public static void consume(ClientContext c) {
      if (c.ready()) {
         consume(inventory(c.player().inventory));
      }
   }

   public static synchronized int preferred() {
      return preferred;
   }

   public static synchronized boolean afterCurrent() {
      return startAfterCurrent;
   }

   public static int bridgeRank(int id) {
      switch (id) {
         case 1:
         case 2:
         case 3:
         case 4:
         case 35:
         case 45:
         case 98:
         case 159:
         case 172:
            return 2;
         case 5:
         case 17:
         case 20:
         case 24:
         case 48:
         case 49:
         case 87:
         case 112:
         case 121:
         case 155:
         case 162:
         case 168:
         case 179:
            return 1;
         case 22:
         case 41:
         case 42:
         case 57:
         case 80:
         case 82:
         case 86:
         case 89:
         case 91:
         case 103:
         case 133:
         case 152:
         case 170:
         case 173:
         case 174:
            return 0;
         default:
            return -1;
      }
   }

   public static int blockInRank(int id) {
      switch (id) {
         case 1:
         case 2:
         case 3:
         case 20:
         case 24:
         case 45:
         case 87:
         case 159:
            return 2;
         case 4:
         case 5:
         case 17:
         case 121:
         case 162:
            return 3;
         case 35:
            return 1;
         case 49:
            return 4;
         default:
            return -1;
      }
   }

   public static int choose(int[] ids, int current, int preferredId, boolean afterCurrent, IntUnaryOperator rank) {
      int first = current + (afterCurrent ? 1 : 0);
      int chosen = -1;
      int best = -1;

      for (int n = 0; n < 9; n++) {
         int slot = (first + n) % 9;
         int id = ids[slot];
         if (id != 0) {
            if (preferredId != 0 && id == preferredId) {
               return slot;
            }

            int score = rank.applyAsInt(id);
            if (score > best) {
               best = score;
               chosen = slot;
            }
         }
      }

      return chosen;
   }

   public static synchronized boolean select(ClientContext c, Object token, boolean force, boolean blockIn) {
      return select(c, token, force, blockIn, true);
   }

   public static synchronized boolean select(ClientContext c, Object token, boolean force, boolean blockIn, boolean restoreOnRelease) {
      return c.ready() ? select(inventory(c.player().inventory), token, force, blockIn, restoreOnRelease) : false;
   }

   public static synchronized boolean select(PlacementSelection.Inventory inventory, Object token, boolean force, boolean blockIn) {
      return select(inventory, token, force, blockIn, true);
   }

   public static synchronized boolean select(
      PlacementSelection.Inventory inventory, Object token, boolean force, boolean blockIn, boolean restoreOnRelease
   ) {
      boolean replacingDepleted = preferred != 0 && selectionOwner == token;
      if ((selectionOwner == null || replacingDepleted) && (force || preferred != 0)) {
         int[] ids = new int[9];

         for (int i = 0; i < 9; i++) {
            ids[i] = inventory.type(i);
         }

         int chosen = choose(ids, inventory.current(), preferred, startAfterCurrent, blockIn ? PlacementSelection::blockInRank : PlacementSelection::bridgeRank);
         if (chosen != -1 && ModuleActionService.claim(token)) {
            if (restoreOnRelease) {
               if (restorationOwner != token) {
                  int current = inventory.current();
                  originalSlot = current;
                  originalWasBlock = inventory.block(current);
                  inventoryOwner = inventory;
                  restorationOwner = token;
               }
            } else if (restorationOwner == token) {
               restorationOwner = null;
               inventoryOwner = null;
               originalWasBlock = false;
            }

            if (preferred != 0) {
               preferred = 0;
               startAfterCurrent = false;
            }

            selectionOwner = token;
            inventory.current(chosen);
            return true;
         } else {
            return false;
         }
      } else {
         return false;
      }
   }

   public static synchronized void release(Object token) {
      if (restorationOwner == token) {
         if (!originalWasBlock || inventoryOwner.stack(originalSlot)) {
            inventoryOwner.current(originalSlot);
         }
         restorationOwner = null;
         inventoryOwner = null;
         originalWasBlock = false;
      }

      if (selectionOwner == token) {
         selectionOwner = null;
      }

      ModuleActionService.release(token);
   }

   public static synchronized void reset() {
      if (inventoryOwner != null && (!originalWasBlock || inventoryOwner.stack(originalSlot))) {
         inventoryOwner.current(originalSlot);
      }

      if (selectionOwner != null) {
         ModuleActionService.release(selectionOwner);
      }

      restorationOwner = null;
      selectionOwner = null;
      inventoryOwner = null;
      originalWasBlock = false;
      preferred = 0;
      startAfterCurrent = false;
      repetitions = 0;
      lastSlot = 0;
      capturedCount = 0;
      capturedType = 0;
      inactivity = 0;
   }

   public interface Inventory {
      int current();

      void current(int var1);

      boolean stack(int var1);

      boolean item(int var1);

      int type(int var1);

      boolean block(int var1);

      int count(int var1);
   }
}
