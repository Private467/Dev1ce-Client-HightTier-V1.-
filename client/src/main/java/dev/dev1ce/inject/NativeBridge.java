package dev.dev1ce.inject;

public final class NativeBridge {
   private NativeBridge() {
   }

   public static native byte[] getClassBytes(Class<?> var0);

   public static native int retransformClass(Class<?> var0, byte[] var1);

   public static native void log(String var0);

   public static native long streamOverlayPrepare(int width, int height);
   public static native boolean streamOverlayPresent();
   public static native void streamOverlayHide();
   public static native long streamOverlayClose();

   public static native void hatFrame(Object screen, int width, int height, int x, int y, int skin, int flags, int color, int brand, float scale, float lineWidth, boolean focused);
   public static native void hatInput(int kind, int key, boolean down, int x, int y, int character, float wheel);
   public static native void hatClose();
   public static native boolean hatTyping();
   public static native void hatTogglePreview();
   public static native boolean hatContainer(int kind, String title);
   public static native boolean hatVisible();
   public static native void hatText(String text);
   public static native boolean hatModule(String title, String binding, boolean enabled, boolean toggleable);
   public static native boolean hatButton(String label);
   public static native boolean hatBind(String label, boolean listening);
   public static native boolean hatCheck(String label, boolean value);
   public static native float hatSlider(String label, float value, float min, float max, boolean integer);
   public static native float hatTickSlider(String label, float value, float min, float max, float step);
   public static native int hatCombo(String label, String[] options, int selected);
   public static native boolean hatColor(String label, float[] rgb);
   public static native String hatEdit(String label, String value);
   public static native String hatFilter(String label, String value);
   public static native int hatConfirm(String message, boolean open, boolean confirmAction);
   public static native int hatAppearance(boolean apply, float[] rgb, int dpi);
}
