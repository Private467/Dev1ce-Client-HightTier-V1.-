package dev.dev1ce.module.utility;

import dev.dev1ce.client.ClientContext;
import dev.dev1ce.client.event.SemanticEvent;
import dev.dev1ce.client.input.KeyState;
import dev.dev1ce.module.CatalogModule;
import dev.dev1ce.module.ModuleCategory;
import net.minecraft.client.settings.GameSettings;
import net.minecraft.util.MovementInput;

public final class StrafeHelperModule extends CatalogModule {
   private final State state = new State();
   private int leftCode, rightCode;

   public StrafeHelperModule() { super("strafehelper", "Strafe Helper", ModuleCategory.UTILITY); }

   private boolean ready(ClientContext c) {
      if (!c.inputReady() || c.minecraft().currentScreen != null || !c.player().isEntityAlive()) return false;
      GameSettings keys = c.minecraft().gameSettings;
      int left = keys.keyBindLeft.getKeyCode(), right = keys.keyBindRight.getKeyCode();
      if (left != leftCode || right != rightCode) { clear(); leftCode = left; rightCode = right; }
      return left > 0 && right > 0 && left != right;
   }

   public void key(ClientContext c, int code, boolean down, boolean repeat) {
      if (!ready(c)) { clear(); return; }
      if (!repeat && (code == leftCode || code == rightCode)) state.event(code == leftCode, down);
   }

   public void apply(ClientContext c, MovementInput input) {
      KeyState.release(this);
      if (!ready(c)) { clear(); return; }
      if (input != c.player().movementInput) return;
      GameSettings keys = c.minecraft().gameSettings;
      boolean left = KeyState.physical(keys.keyBindLeft), right = KeyState.physical(keys.keyBindRight);
      state.reconcile(left, right);
      if (!left || !right || state.direction() == 0) return;
      int side = state.direction();
      KeyState.claim(this, keys.keyBindLeft, side > 0);
      KeyState.claim(this, keys.keyBindRight, side < 0);
      input.moveStrafe = side * (input.sneak ? 0.3F : 1.0F);
   }

   @Override public void onClientTickStart(ClientContext c) {
      KeyState.release(this);
      if (!ready(c)) clear();
   }
   private void clear() { KeyState.release(this); state.clear(); }
   @Override protected void onEnable(ClientContext c) { clear(); }
   @Override protected void onDisable(ClientContext c) { clear(); }
   @Override public void onWorldUnload(ClientContext c) { clear(); }
   @Override public boolean listens(int type) { return type == SemanticEvent.INPUT_RESET; }
   @Override public void onEvent(ClientContext c, SemanticEvent event) { clear(); }

   public static final class State {
      private boolean left, right;
      private int last;
      public void event(boolean isLeft, boolean down) {
         boolean previous = isLeft ? left : right;
         if (down && !previous) last = isLeft ? 1 : -1;
         if (isLeft) left = down; else right = down;
         if (!left && !right) last = 0;
      }
      public void reconcile(boolean left, boolean right) {
         // Polling cannot recover the ordering of two unseen presses. Leave that case neutral.
         this.left = left; this.right = right;
         if (!left || !right) last = left ? 1 : right ? -1 : 0;
      }
      public int direction() { return left && right ? last : left ? 1 : right ? -1 : 0; }
      public void clear() { left = right = false; last = 0; }
   }
}
