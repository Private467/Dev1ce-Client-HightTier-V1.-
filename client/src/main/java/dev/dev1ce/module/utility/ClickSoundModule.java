package dev.dev1ce.module.utility;

import dev.dev1ce.client.ClientContext;
import dev.dev1ce.inject.Platform;
import dev.dev1ce.module.CatalogModule;
import dev.dev1ce.module.ModuleCategory;
import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.logging.Level;
import java.util.logging.Logger;
import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.Clip;
import javax.sound.sampled.LineUnavailableException;
import javax.sound.sampled.UnsupportedAudioFileException;

public final class ClickSoundModule extends CatalogModule {
   private Playback playback;

   public ClickSoundModule() {
      super("click_sound", "Click Sound", ModuleCategory.UTILITY);
   }

   public void playClick() {
      this.playClick(false);
   }

   public void playClick(boolean butterfly) {
      if (!this.isEnabled()) return;
      this.startPlayback();
      this.playback.enqueueClick(butterfly && this.choice("sound") == 1 ? 1 : 0);
   }

   public void playFastPlace() {
      if (!this.isEnabled() || !this.flag("fast_place")) return;
      this.startPlayback();
      this.playback.enqueueClick(2);
   }

   @Override
   protected void onEnable(ClientContext context) {
      this.startPlayback();
   }

   @Override
   public void onClientTickStart(ClientContext context) {
      if (context.ready()) this.startPlayback();
   }

   @Override
   protected void onDisable(ClientContext context) {
      this.stopPlayback();
   }

   @Override
   public void onWorldUnload(ClientContext context) {
      this.stopPlayback();
   }

   private void startPlayback() {
      if (this.playback == null) {
         this.playback = new Playback();
         this.playback.start();
      }
   }

   private void stopPlayback() {
      if (this.playback != null) {
         this.playback.interrupt();
         this.playback = null;
      }
   }

   private static final class Playback extends Thread {
      private static final String RESOURCE = "/assets/dev1ce/click.wav";
      private static final String BUTTERFLY_RESOURCE = "/assets/dev1ce/butterfly.wav";
      private static final String FAST_PLACE_RESOURCE = "/assets/dev1ce/fastplace.wav";
      private static final int VOICES = 8;
      private static final long MAX_LATENCY = TimeUnit.MILLISECONDS.toNanos(50);
      private final ArrayBlockingQueue<Long> clicks = new ArrayBlockingQueue<>(4);
      private volatile boolean ready;

      Playback() {
         super("Dev1ce Click Sound");
         this.setDaemon(true);
      }

      void enqueueClick(int kind) {
         if (this.ready) this.clicks.offer((System.nanoTime() & ~3L) | (kind & 3L));
      }

      @Override
      public void run() {
         List<Clip> defaultVoices = new ArrayList<>(VOICES);
         List<Clip> butterflyVoices = new ArrayList<>(VOICES);
         List<Clip> fastPlaceVoices = new ArrayList<>(VOICES);
         try {
            this.load(defaultVoices, RESOURCE, false);
            this.load(butterflyVoices, BUTTERFLY_RESOURCE, true);
            this.load(fastPlaceVoices, FAST_PLACE_RESOURCE, true);
            if (this.isInterrupted()) return;
            this.ready = true;
            List<List<Clip>> pools = java.util.Arrays.asList(defaultVoices, butterflyVoices, fastPlaceVoices);
            int[] next = new int[3];
            while (!this.isInterrupted()) {
               long token = this.clicks.take();
               int kind = (int)(token & 3L);
               long timestamp = token & ~3L;
               // Avoid replaying an old click after the audio worker stalls.
               if (System.nanoTime() - timestamp > MAX_LATENCY || this.isInterrupted()) continue;
               int poolIndex = kind < pools.size() && !pools.get(kind).isEmpty() ? kind : 0;
               List<Clip> pool = pools.get(poolIndex);
               Clip voice = pool.get(next[poolIndex]);
               next[poolIndex] = (next[poolIndex] + 1) % pool.size();
               voice.stop();
               voice.setFramePosition(0);
               voice.start();
            }
         } catch (InterruptedException stopped) {
            this.interrupt();
         } catch (IOException | UnsupportedAudioFileException | LineUnavailableException | RuntimeException failure) {
            Logger.getLogger("dev1ce").log(Level.WARNING, "Click Sound could not play the bundled sample", failure);
         } finally {
            this.ready = false;
            for (Clip voice : defaultVoices) voice.close();
            for (Clip voice : butterflyVoices) voice.close();
            for (Clip voice : fastPlaceVoices) voice.close();
         }
      }

      private void load(List<Clip> voices, String path, boolean sliced) throws IOException, UnsupportedAudioFileException, LineUnavailableException {
         try (InputStream resource = Platform.openResource(path)) {
            if (resource == null) throw new IOException("Missing click WAV: " + path);
            try (AudioInputStream audio = AudioSystem.getAudioInputStream(new BufferedInputStream(resource))) {
               AudioFormat format = audio.getFormat();
               long frames = audio.getFrameLength();
               int frameSize = format.getFrameSize();
               if (frameSize <= 0 || frames <= 0 || frames > 1024 * 1024 / frameSize) {
                  throw new IOException("Invalid click WAV size");
               }
               byte[] samples = new byte[(int)frames * frameSize];
               new DataInputStream(audio).readFully(samples);
               int sliceBytes = sliced ? ((int)frames / VOICES) * frameSize : samples.length;
               for (int i = 0; i < VOICES && !this.isInterrupted(); i++) {
                  Clip clip = null;
                  try {
                     clip = AudioSystem.getClip();
                     clip.open(format, samples, sliced ? i * sliceBytes : 0, sliceBytes);
                     voices.add(clip);
                  } catch (LineUnavailableException | IllegalArgumentException unavailable) {
                     if (clip != null) clip.close();
                     if (voices.isEmpty()) throw unavailable;
                     break;
                  }
               }
            }
         }
      }
   }
}
