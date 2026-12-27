package dev.dev1ce;

import dev.dev1ce.module.utility.StrafeHelperModule.State;

final class StrafeHelperCheck {
   static void run() {
      State state = new State();
      state.event(true, true); assert state.direction() == 1;
      state.event(false, true); assert state.direction() == -1;
      state.event(true, true); assert state.direction() == -1 : "Repeat stole priority";
      state.event(false, false); assert state.direction() == 1;
      state.event(false, true); state.event(true, false); state.event(true, true);
      assert state.direction() == 1 : "Same-tick transitions lost order";
      state.event(true, false); assert state.direction() == -1;
      state.event(false, false); assert state.direction() == 0;
      state.clear(); state.reconcile(true, true); assert state.direction() == 0;
      state.reconcile(false, true); assert state.direction() == -1;
      state.clear(); assert state.direction() == 0;
   }
}
