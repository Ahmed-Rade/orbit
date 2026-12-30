package com.ahmed.zenallinone;

import android.app.NotificationManager;
import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioManager;
import android.media.SoundPool;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.View;

import java.io.File;
import java.io.FileOutputStream;

/**
 * Orbit's app sounds. {@link #init} renders and loads them on a background
 * thread, so launch is never held up. Playback is on the media volume, takes
 * no audio focus, and is skipped on silent, vibrate, Do Not Disturb and
 * calls. Alarm, timer and reminder sounds are separate and unaffected.
 */
final class SoundFx {
    private SoundFx() {}

    static final String KEY = "sounds_on"; // Store boolean, default on

    /** A launch chime this late would feel like a glitch: drop it. */
    private static final long LAUNCH_WINDOW_MS = 1500;

    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    // All state below is touched on the main thread only.
    private static Context app;
    private static Store store;
    private static SoundPool pool;
    private static final int[] ids = new int[SoundLogic.COUNT];
    private static final boolean[] ready = new boolean[SoundLogic.COUNT];
    private static boolean launchSeen;
    private static long launchAskedAt;

    static void init(Context c) {
        if (pool != null) return;
        app = c.getApplicationContext();
        store = new Store(app);
        try {
            pool = new SoundPool.Builder()
                    .setMaxStreams(2)
                    .setAudioAttributes(new AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_GAME) // media volume
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .build())
                    .build();
        } catch (Exception e) {
            return; // no sound is better than no app
        }
        pool.setOnLoadCompleteListener((p, sampleId, status) -> MAIN.post(() -> {
            if (status != 0) return;
            for (int i = 0; i < ids.length; i++) {
                if (ids[i] != sampleId) continue;
                ready[i] = true;
                if (i == SoundLogic.LAUNCH && launchAskedAt > 0) {
                    if (SystemClock.uptimeMillis() - launchAskedAt
                            <= LAUNCH_WINDOW_MS) {
                        play(SoundLogic.LAUNCH);
                    }
                    launchAskedAt = 0;
                }
            }
        }));
        final SoundPool loading = pool;
        final File dir = app.getCacheDir();
        Thread t = new Thread(() -> {
            // LAUNCH is index 0, so the chime is ready first.
            for (int i = 0; i < SoundLogic.COUNT; i++) {
                try {
                    final int sound = i;
                    final File f = new File(dir, "orbit_fx_" + i + ".wav");
                    try (FileOutputStream out = new FileOutputStream(f)) {
                        out.write(SoundLogic.wav(SoundLogic.render(i)));
                    }
                    // Posted, so the id is stored before its load callback runs.
                    MAIN.post(() -> ids[sound] = loading.load(f.getPath(), 1));
                } catch (Exception ignored) {
                    // That one sound stays silent.
                }
            }
        }, "orbit-sounds");
        t.setPriority(Thread.NORM_PRIORITY - 1);
        t.start();
    }

    /** The launch chime: at most once per process, so only on a cold start. */
    static void launch(boolean freshStart) {
        if (launchSeen) return;
        launchSeen = true;
        if (!freshStart) return; // restored after the system reclaimed the app
        if (ready[SoundLogic.LAUNCH]) play(SoundLogic.LAUNCH);
        else launchAskedAt = SystemClock.uptimeMillis();
    }

    static void play(int sound) {
        if (pool == null || !ready[sound]) return;
        try {
            AudioManager am = (AudioManager)
                    app.getSystemService(Context.AUDIO_SERVICE);
            NotificationManager nm = (NotificationManager)
                    app.getSystemService(Context.NOTIFICATION_SERVICE);
            if (am == null) return;
            int filter = nm == null ? NotificationManager.INTERRUPTION_FILTER_ALL
                    : nm.getCurrentInterruptionFilter();
            if (!SoundLogic.allowed(sound, enabled(),
                    am.getRingerMode() == AudioManager.RINGER_MODE_NORMAL,
                    filter == NotificationManager.INTERRUPTION_FILTER_ALL
                            || filter == NotificationManager.INTERRUPTION_FILTER_UNKNOWN,
                    am.getMode() != AudioManager.MODE_NORMAL,
                    am.isMusicActive())) {
                return;
            }
            pool.play(ids[sound], 1f, 1f, 1, 0, 1f);
        } catch (Exception ignored) {}
    }

    static boolean enabled() {
        return store == null || store.getBool(KEY, true);
    }

    /** A control with its own Orbit sound skips the system touch click. */
    static void quiet(View v) {
        v.setSoundEffectsEnabled(!enabled());
    }
}
