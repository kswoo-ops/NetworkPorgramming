package middle;

import javax.sound.sampled.*;
import javax.swing.AbstractButton;
import java.awt.event.ActionListener;
import java.net.URL;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Client-side audio. All audio I/O stays off the Swing event thread. */
public final class GameAudio {
    private static final String ROOT = "/middle/soundEffect/";
    private static final ExecutorService AUDIO = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "game-audio");
        t.setDaemon(true);
        return t;
    });
    private static final Map<String, Clip> effects = new HashMap<>();
    private static final Set<String> reported = new HashSet<>();
    private static Clip bgm;
    private static volatile boolean bgmMuted;

    private GameAudio() {}

    public static void onClick(AbstractButton button, ActionListener action) {
        button.addActionListener(e -> { click(); action.actionPerformed(e); });
    }

    public static void click() { play("click.wav"); }
    public static void submit() { play("submit.wav"); }
    public static boolean isBgmMuted() { return bgmMuted; }
    public static void setBgmMuted(boolean muted) {
        bgmMuted = muted;
        AUDIO.execute(() -> {
            if (bgm == null || !bgm.isOpen()) return;
            if (bgmMuted) bgm.stop();
            else if (!bgm.isRunning()) bgm.loop(Clip.LOOP_CONTINUOUSLY);
        });
    }
    public static void changeStage() { play("changeStage.wav"); }

    private static void play(String name) {
        AUDIO.execute(() -> {
            Clip clip = effects.get(name);
            if (clip == null || !clip.isOpen()) {
                clip = open(name);
                if (clip == null) return;
                effects.put(name, clip);
            }
            clip.stop();
            clip.setFramePosition(0);
            clip.start();
        });
    }

    public static void startBgm() {
        AUDIO.execute(() -> {
            if (bgm != null && bgm.isOpen()) return;
            bgm = open("BGM.wav");
            if (bgm != null) {
                if (bgm.isControlSupported(FloatControl.Type.MASTER_GAIN)) {
                    FloatControl gain = (FloatControl) bgm.getControl(FloatControl.Type.MASTER_GAIN);
                    gain.setValue(Math.max(gain.getMinimum(), Math.min(gain.getMaximum(), -10f)));
                }
                if (!bgmMuted) bgm.loop(Clip.LOOP_CONTINUOUSLY);
            }
        });
    }

    public static void stopBgm() {
        AUDIO.execute(() -> {
            if (bgm != null) {
                bgm.stop();
                bgm.close();
                bgm = null;
            }
        });
    }

    private static Clip open(String name) {
        Clip clip = null;
        try {
            URL url = GameAudio.class.getResource(ROOT + name);
            if (url == null) throw new java.io.FileNotFoundException(ROOT + name);
            try (AudioInputStream stream = AudioSystem.getAudioInputStream(url)) {
                clip = AudioSystem.getClip();
                clip.open(stream);
            }
            return clip;
        } catch (Exception ex) {
            if (clip != null) clip.close();
            if (reported.add(name)) System.err.println("[Audio] " + name + ": " + ex);
            return null;
        }
    }
}
