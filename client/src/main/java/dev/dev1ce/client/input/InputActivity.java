package dev.dev1ce.client.input;

/** Main game thread telemetry. Counts actions accepted by the existing click hook. */
public final class InputActivity {
   private static final long[][] clicks = new long[2][128];
   private static final int[] cursor = new int[2];
   private static final long[] last = new long[2];
   private static final long[] sprintResets = new long[3];
   private static long jumpReset;
   private static long backTap;
   private static final long RESET_PULSE = 120_000_000L;
   private InputActivity() { }

   public static void click(boolean use) {
      int button = use ? 1 : 0;
      long now = System.nanoTime();
      last[button] = now;
      clicks[button][cursor[button]] = now;
      cursor[button] = (cursor[button] + 1) % clicks[button].length;
   }

   public static boolean pulse(int button, long now) { return last[button] != 0 && now - last[button] < 25000000L; }

   public static void sprintReset(int mode) { sprintResets[mode] = System.nanoTime(); }

   public static boolean sprintResetPulse(int mode, long now) { return recent(sprintResets[mode], now); }

   public static void jumpReset() { jumpReset = System.nanoTime(); }

   public static boolean jumpResetPulse(long now) { return recent(jumpReset, now); }

   public static void backTap() { backTap = System.nanoTime(); }

   public static boolean backTapPulse(long now) { return recent(backTap, now); }

   private static boolean recent(long stamp, long now) { return stamp != 0 && now - stamp < RESET_PULSE; }

   public static int cps(int button, long now) {
      int count = 0;
      for (long stamp : clicks[button]) if (stamp != 0 && now - stamp < 1000000000L) count++;
      return count;
   }

   public static void clear() {
      for (long[] row : clicks) java.util.Arrays.fill(row, 0);
      java.util.Arrays.fill(cursor, 0);
      java.util.Arrays.fill(last, 0);
      java.util.Arrays.fill(sprintResets, 0);
      jumpReset = 0;
      backTap = 0;
   }
}
