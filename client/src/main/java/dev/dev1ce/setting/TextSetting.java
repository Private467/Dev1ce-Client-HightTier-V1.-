package dev.dev1ce.setting;

public final class TextSetting extends Setting<String> {
   public TextSetting(String key, String label) {
      super(key, label, "");
   }

   @Override
   protected String parse(String text) {
      return text.trim();
   }

   @Override
   public String format() {
      return this.get();
   }
}
