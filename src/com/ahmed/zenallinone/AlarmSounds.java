package com.ahmed.zenallinone;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioTrack;
import android.media.MediaPlayer;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;

import java.util.HashMap;
import java.util.Map;

/**
 * Orbit v3 alarm sound library: six built-in sounds synthesized at runtime
 * (no audio assets, no dependencies) plus support for a user-picked custom
 * sound via a persisted content:// URI.
 *
 * A sound selection is a single String everywhere (countdown JSON "sound",
 * Store "default_alarm_sound", alarm intent extras):
 *   - a built-in id ("orbit_chime", "sunrise", ...)  -> synthesized loop
 *   - a "content://..." (or file://) URI string     -> MediaPlayer loop
 *   - null / empty / unknown                        -> falls back to the
 *                                                      default built-in
 *
 * The note data, frequency math, selection resolution and PCM rendering are
 * pure (no Android calls) so they are JVM-testable; only playback touches
 * AudioTrack / MediaPlayer. Playback uses USAGE_ALARM so it follows the
 * alarm volume stream, like a real alarm clock.
 */
public final class AlarmSounds {
    private AlarmSounds() {}

    public static final String DEFAULT_ID = "orbit_chime";
    public static final String CUSTOM_LABEL = "Custom sound";

    private static final String[] IDS = {
            "orbit_chime", "sunrise", "pulse", "zen_bell", "digital", "marimba",
    };
    // Display names kept stable from v3 (ids are what persist).
    private static final String[] NAMES = {
            "Orbit Chime", "Sunrise", "Pulse", "Zen Bell", "Digital", "Marimba",
    };

    private static final String[] NAMES_AR = {
            "رنين Orbit", "شروق الشمس", "نبض", "جرس زِن", "رقمي", "ماريمبا",
    };
    private static final String CUSTOM_LABEL_AR = "صوت مخصّص";

    // Waveform / envelope flavours for the synthesizer.
    private static final int WAVE_CHIME = 0;    // sine + soft harmonics, long decay
    private static final int WAVE_TRIANGLE = 1; // mellow, gentle decay
    private static final int WAVE_PULSE = 2;    // soft square beep, gated
    private static final int WAVE_BELL = 3;     // inharmonic partials, very long decay
    private static final int WAVE_SQUARE = 4;   // bright digital beep, gated
    private static final int WAVE_MARIMBA = 5;  // woody knock, fast decay

    /**
     * One built-in sound: a sequential note pattern.
     * notes[i] = {midiNote (0 = rest), durationMs}. The loop is the pattern
     * plus pauseMs of silence before it repeats.
     */
    static final class Pattern {
        final int wave;
        final int[][] notes;
        final int pauseMs;
        final double gain;

        Pattern(int wave, int[][] notes, int pauseMs, double gain) {
            this.wave = wave;
            this.notes = notes;
            this.pauseMs = pauseMs;
            this.gain = gain;
        }

        int lengthMs() {
            int total = pauseMs;
            for (int[] n : notes) total += n[1];
            return total;
        }
    }

    // MIDI note numbers: C4=60, A4=69, C5=72, E5=76, G5=79, B5=83, C6=84, E6=88.
    private static final Map<String, Pattern> PATTERNS = new HashMap<>();
    static {
        // Orbit Chime: bright ascending arpeggio that resolves up high,
        // with a soft echo of the top note so the loop breathes.
        PATTERNS.put("orbit_chime", new Pattern(WAVE_CHIME, new int[][]{
                {76, 340}, {79, 340}, {83, 340}, {88, 760}, {0, 220},
                {83, 300}, {88, 620}, {0, 180}, {88, 520},
        }, 750, 0.72));
        // Sunrise Glow: slow, warm climb — the gentle wake-up.
        PATTERNS.put("sunrise", new Pattern(WAVE_TRIANGLE, new int[][]{
                {69, 520}, {72, 520}, {76, 520}, {79, 640}, {84, 1100},
                {0, 300}, {79, 460}, {84, 1200},
        }, 950, 0.80));
        // Soft Pulse: insistent same-note beeps, rounded so they nag
        // without the harsh edge of a raw square wave.
        PATTERNS.put("pulse", new Pattern(WAVE_PULSE, new int[][]{
                {81, 220}, {0, 160}, {81, 220}, {0, 160},
                {81, 220}, {0, 160}, {81, 420}, {0, 300},
                {81, 220}, {0, 160}, {81, 220}, {0, 160},
                {81, 220}, {0, 160}, {86, 520},
        }, 850, 0.58));
        // Zen Bell: one deep struck bell, then a soft answering fifth.
        PATTERNS.put("zen_bell", new Pattern(WAVE_BELL, new int[][]{
                {64, 1800}, {71, 1800}, {76, 2100},
        }, 1200, 0.82));
        // Digital Beeps: classic rapid electronic beep arpeggio, softened.
        PATTERNS.put("digital", new Pattern(WAVE_SQUARE, new int[][]{
                {88, 150}, {0, 70}, {88, 150}, {0, 70},
                {93, 150}, {0, 70}, {88, 150}, {0, 70},
                {93, 320}, {0, 260},
                {88, 150}, {0, 70}, {93, 150}, {0, 70}, {96, 420},
        }, 800, 0.42));
        // Marimba: bouncy pentatonic melody, woody short notes.
        PATTERNS.put("marimba", new Pattern(WAVE_MARIMBA, new int[][]{
                {72, 300}, {76, 300}, {79, 300}, {81, 300},
                {79, 300}, {76, 300}, {74, 300}, {72, 560},
                {0, 200}, {76, 300}, {79, 300}, {81, 300}, {84, 700},
        }, 750, 0.88));
    }

    // ---- Pure selection logic (JVM-testable) ----

    public static String[] ids() { return IDS.clone(); }

    public static String[] names() { return NAMES.clone(); }

    public static String[] names(boolean ar) { return (ar ? NAMES_AR : NAMES).clone(); }

    public static boolean isBuiltin(String sound) {
        return sound != null && PATTERNS.containsKey(sound);
    }

    /** True for a user-picked sound URI (content:// from the picker, file://). */
    public static boolean isCustomUri(String sound) {
        return sound != null
                && (sound.startsWith("content://") || sound.startsWith("file://"));
    }

    /**
     * Resolve any stored selection to something playable: built-in ids and
     * custom URIs pass through unchanged; null/empty/unknown values fall
     * back to the default built-in so an alarm always has a sound.
     */
    public static String resolve(String sound) {
        if (isBuiltin(sound) || isCustomUri(sound)) return sound;
        return DEFAULT_ID;
    }

    /**
     * Effective sound for an item: its own selection if set, else the
     * user's default, else the built-in default. Always playable.
     */
    public static String effective(String itemSound, String defaultSound) {
        if (isBuiltin(itemSound) || isCustomUri(itemSound)) return itemSound;
        return resolve(defaultSound);
    }

    /** Display name for a selection ("Orbit Chime", "Custom sound", ...). */
    public static String nameFor(String sound) {
        for (int i = 0; i < IDS.length; i++) {
            if (IDS[i].equals(sound)) return NAMES[i];
        }
        if (isCustomUri(sound)) return CUSTOM_LABEL;
        return NAMES[0];
    }

    /** {@link #nameFor(String)} in the chosen language. */
    public static String nameFor(String sound, boolean ar) {
        if (!ar) return nameFor(sound);
        for (int i = 0; i < IDS.length; i++) {
            if (IDS[i].equals(sound)) return NAMES_AR[i];
        }
        return isCustomUri(sound) ? CUSTOM_LABEL_AR : NAMES_AR[0];
    }

    // ---- Pure synthesis (JVM-testable) ----

    /** Equal-temperament frequency for a MIDI note. A4 (69) = 440 Hz. */
    public static double midiToFrequency(int midi) {
        return 440.0 * Math.pow(2.0, (midi - 69) / 12.0);
    }

    static Pattern patternFor(String id) {
        Pattern p = PATTERNS.get(id);
        return p != null ? p : PATTERNS.get(DEFAULT_ID);
    }

    /** Total loop length (pattern + trailing pause) for a built-in, ms. */
    public static int loopLengthMs(String id) {
        return patternFor(id).lengthMs();
    }

    public static final int SAMPLE_RATE = 44100;

    /** Peak ceiling for every rendered loop (headroom, never clipping). */
    static final double PEAK_CEILING = 0.88;

    /**
     * Render one full loop of a built-in sound as mono PCM16. Pure math —
     * no Android calls — so tests can verify length, audibility and that
     * nothing clips. Notes ring past their slot into rests and the trailing
     * pause (natural decay tails); the mix then passes a gentle tanh soft
     * saturation (rounds stacked-harmonic peaks instead of hard-clipping)
     * and is normalized so the peak sits at {@link #PEAK_CEILING} — every
     * sound is comparably loud, none clips, and a short fade at both ends
     * keeps the loop seam click-free.
     */
    public static short[] renderPcm(String id) {
        Pattern p = patternFor(id);
        int totalSamples = (int) ((long) p.lengthMs() * SAMPLE_RATE / 1000L);
        double[] mix = new double[Math.max(1, totalSamples)];
        int cursor = 0;
        for (int[] note : p.notes) {
            int noteSamples = (int) ((long) note[1] * SAMPLE_RATE / 1000L);
            if (note[0] > 0) {
                renderNote(mix, cursor, noteSamples, midiToFrequency(note[0]),
                        p.wave, p.gain);
            }
            cursor += noteSamples;
        }
        // Soft saturation, then normalize peak to the ceiling.
        double peak = 0;
        for (int i = 0; i < mix.length; i++) {
            mix[i] = Math.tanh(mix[i]);
            peak = Math.max(peak, Math.abs(mix[i]));
        }
        double scale = peak > 0 ? PEAK_CEILING / peak : 1.0;
        // Loop-seam fades: 4 ms in, 25 ms out (tails are already quiet).
        int fadeIn = Math.min(mix.length, SAMPLE_RATE * 4 / 1000);
        int fadeOut = Math.min(mix.length, SAMPLE_RATE * 25 / 1000);
        short[] out = new short[mix.length];
        for (int i = 0; i < mix.length; i++) {
            double v = mix[i] * scale;
            if (i < fadeIn) v *= (i + 1) / (double) fadeIn;
            int fromEnd = mix.length - i;
            if (fromEnd < fadeOut) v *= fromEnd / (double) fadeOut;
            if (v > 1.0) v = 1.0;
            if (v < -1.0) v = -1.0;
            out[i] = (short) Math.round(v * Short.MAX_VALUE);
        }
        return out;
    }

    /**
     * Add one enveloped note into the mix, ringing past its slot.
     * Envelope: a raised-cosine (Hann) attack whose length depends on the
     * flavour — a few ms for beeps so they stay crisp, 15-30 ms for
     * chime/bell/sunrise so they bloom instead of clicking — then an
     * exponential decay. Non-gated notes render up to {@code tailMs} past
     * their slot (bounded by the buffer) so tails overlap following rests
     * and notes like a real instrument; gated waves (pulse/digital) get a
     * raised-cosine release inside the slot so beeps end cleanly.
     */
    private static void renderNote(double[] mix, int start, int samples,
                                   double freq, int wave, double gain) {
        double decayTau;      // seconds to fall to ~37%
        boolean gated;
        int attackMs;
        int tailMs;
        switch (wave) {
            case WAVE_BELL:     decayTau = 1.05; gated = false; attackMs = 8;  tailMs = 1600; break;
            case WAVE_CHIME:    decayTau = 0.50; gated = false; attackMs = 12; tailMs = 1100; break;
            case WAVE_TRIANGLE: decayTau = 0.65; gated = false; attackMs = 28; tailMs = 1200; break;
            case WAVE_MARIMBA:  decayTau = 0.15; gated = false; attackMs = 4;  tailMs = 500;  break;
            case WAVE_PULSE:    decayTau = 10.0; gated = true;  attackMs = 10; tailMs = 0;    break;
            case WAVE_SQUARE:   decayTau = 10.0; gated = true;  attackMs = 6;  tailMs = 0;    break;
            default:            decayTau = 0.50; gated = false; attackMs = 10; tailMs = 800;  break;
        }
        int attack = Math.max(1, SAMPLE_RATE * attackMs / 1000);
        int release = Math.max(1, SAMPLE_RATE * 22 / 1000);        // 22 ms
        int renderSamples = samples + SAMPLE_RATE * tailMs / 1000;
        for (int i = 0; i < renderSamples; i++) {
            int idx = start + i;
            if (idx >= mix.length) break;
            double t = i / (double) SAMPLE_RATE;
            double env = gated ? 1.0 : Math.exp(-t / decayTau);
            if (i < attack) {
                double x = i / (double) attack;
                env *= 0.5 - 0.5 * Math.cos(Math.PI * x); // raised cosine
            }
            if (gated && samples - i < release) {
                double x = Math.max(0, samples - i) / (double) release;
                env *= 0.5 - 0.5 * Math.cos(Math.PI * x);
            }
            if (env < 0.0005 && i >= samples) break; // tail inaudible: stop
            mix[idx] += gain * env * waveform(wave, freq, t);
        }
    }

    /**
     * One sample of a waveform flavour at time t for fundamental freq.
     * Layered harmonics (plus a quiet sub-octave / detuned chorus layer on
     * the melodic flavours) keep the synth from sounding like a test tone;
     * higher partials decay faster than the fundamental, like real strings
     * and bells settling after the strike.
     */
    private static double waveform(int wave, double freq, double t) {
        double ph = 2.0 * Math.PI * freq * t;
        switch (wave) {
            case WAVE_CHIME:
                // Fundamental + octave/fifth shimmer + faint sub-octave body.
                return Math.sin(ph)
                        + 0.30 * Math.sin(2 * ph) * Math.exp(-t / 0.28)
                        + 0.12 * Math.sin(3 * ph) * Math.exp(-t / 0.16)
                        + 0.18 * Math.sin(ph / 2.0);
            case WAVE_TRIANGLE:
                // Odd harmonics with 1/n^2 falloff ≈ triangle, plus a
                // barely-detuned second voice for warmth (slow chorus).
                double detuned = 2.0 * Math.PI * freq * 1.003 * t;
                return 0.82 * (Math.sin(ph) - Math.sin(3 * ph) / 9.0
                                + Math.sin(5 * ph) / 25.0)
                        + 0.30 * Math.sin(detuned)
                        + 0.14 * Math.sin(ph / 2.0);
            case WAVE_PULSE:
                // Soft square: fundamental + weak 3rd, slightly rounded,
                // with a touch of sub-octave so phone speakers carry it.
                return Math.sin(ph) + 0.30 * Math.sin(3 * ph)
                        + 0.16 * Math.sin(ph / 2.0);
            case WAVE_BELL:
                // Inharmonic partials are what makes it read as a bell;
                // the clang partials fade first, leaving the hum tone.
                return Math.sin(ph)
                        + 0.50 * Math.sin(2.76 * ph) * Math.exp(-t / 0.55)
                        + 0.26 * Math.sin(5.40 * ph) * Math.exp(-t / 0.30)
                        + 0.10 * Math.sin(8.93 * ph) * Math.exp(-t / 0.15)
                        + 0.22 * Math.sin(ph / 2.0);
            case WAVE_SQUARE:
                // Bright but band-limited: odd harmonics, fast falloff.
                return Math.sin(ph) + Math.sin(3 * ph) / 3.4
                        + Math.sin(5 * ph) / 6.0
                        + 0.10 * Math.sin(ph / 2.0);
            case WAVE_MARIMBA:
                // Woody knock: fundamental + fast-decaying 4th partial
                // (the bar's overtone) + a short strike transient.
                return Math.sin(ph)
                        + 0.42 * Math.sin(4 * ph) * Math.exp(-t / 0.035)
                        + 0.16 * Math.sin(9.2 * ph) * Math.exp(-t / 0.012);
            default:
                return Math.sin(ph);
        }
    }

    // ---- Playback (Android) ----

    private static final Object LOCK = new Object();
    private static Player current;
    private static int previewToken = 0;
    private static Handler mainHandler; // lazy: keep class load JVM-safe for tests

    private static Handler mainHandler() {
        if (mainHandler == null) mainHandler = new Handler(Looper.getMainLooper());
        return mainHandler;
    }

    /** A single playing sound (built-in AudioTrack or custom MediaPlayer). */
    public static final class Player {
        private AudioTrack track;
        private MediaPlayer media;
        private boolean stopped;

        private Player() {}

        public synchronized void stop() {
            if (stopped) return;
            stopped = true;
            if (track != null) {
                try { track.pause(); } catch (Exception ignored) {}
                try { track.flush(); } catch (Exception ignored) {}
                try { track.release(); } catch (Exception ignored) {}
                track = null;
            }
            if (media != null) {
                try { media.stop(); } catch (Exception ignored) {}
                try { media.release(); } catch (Exception ignored) {}
                media = null;
            }
        }

        public synchronized boolean isStopped() { return stopped; }
    }

    private static AudioAttributes alarmAttrs() {
        return new AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ALARM)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build();
    }

    /**
     * Start looping a sound (built-in id or custom URI) on the alarm
     * stream, replacing anything currently playing. A custom URI that
     * fails to load (revoked permission, deleted file) falls back to the
     * default built-in so the alarm is never silent.
     */
    public static Player startLoop(Context c, String soundIdOrUri) {
        return start(c, soundIdOrUri, true);
    }

    /** Stop whatever is looping/previewing. Safe to call when idle. */
    public static void stop() {
        synchronized (LOCK) {
            previewToken++;
            if (current != null) {
                current.stop();
                current = null;
            }
        }
    }

    public static boolean isPlaying() {
        synchronized (LOCK) {
            return current != null && !current.isStopped();
        }
    }

    /**
     * Short preview for the sound picker: plays the sound once (built-in
     * loop body, capped) or a few seconds of a custom file, then stops by
     * itself. Replaces any current preview/loop.
     */
    public static void preview(Context c, String soundIdOrUri) {
        final Player p = start(c, soundIdOrUri, false);
        final int token;
        synchronized (LOCK) { token = ++previewToken; }
        int capMs = isBuiltin(resolve(soundIdOrUri))
                ? Math.min(loopLengthMs(resolve(soundIdOrUri)), 4500)
                : 4500;
        mainHandler().postDelayed(() -> {
            synchronized (LOCK) {
                if (token == previewToken && current == p) {
                    p.stop();
                    current = null;
                }
            }
        }, capMs);
    }

    public static void stopPreview() { stop(); }

    private static Player start(Context c, String soundIdOrUri, boolean loop) {
        String sound = resolve(soundIdOrUri);
        Player p = new Player();
        synchronized (LOCK) {
            previewToken++;
            if (current != null) current.stop();
            current = p;
        }
        if (isCustomUri(sound)) {
            if (!startCustom(c, p, sound, loop)) {
                // Never let a broken custom file silence an alarm.
                startBuiltin(p, DEFAULT_ID, loop);
            }
        } else {
            startBuiltin(p, sound, loop);
        }
        return p;
    }

    private static void startBuiltin(Player p, String id, boolean loop) {
        try {
            short[] pcm = renderPcm(id);
            AudioTrack track = new AudioTrack.Builder()
                    .setAudioAttributes(alarmAttrs())
                    .setAudioFormat(new AudioFormat.Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(SAMPLE_RATE)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                            .build())
                    .setBufferSizeInBytes(Math.max(pcm.length * 2, 4096))
                    .setTransferMode(AudioTrack.MODE_STATIC)
                    .build();
            track.write(pcm, 0, pcm.length);
            if (loop) track.setLoopPoints(0, pcm.length, -1);
            synchronized (p) {
                if (p.stopped) {
                    track.release();
                    return;
                }
                p.track = track;
            }
            track.play();
        } catch (Exception ignored) {
            // Audio unavailable (rare); vibration + UI still carry the alarm.
        }
    }

    /** Returns false if the custom sound could not be started at all. */
    private static boolean startCustom(Context c, Player p, String uri, boolean loop) {
        try {
            MediaPlayer mp = new MediaPlayer();
            mp.setAudioAttributes(alarmAttrs());
            mp.setDataSource(c.getApplicationContext(), Uri.parse(uri));
            mp.setLooping(loop);
            mp.setOnErrorListener((player, what, extra) -> {
                // Mid-playback failure: fall back to the built-in loop.
                synchronized (LOCK) {
                    if (current == p && !p.isStopped()) {
                        try { player.release(); } catch (Exception ignored) {}
                        synchronized (p) { p.media = null; }
                        startBuiltin(p, DEFAULT_ID, loop);
                    }
                }
                return true;
            });
            mp.setOnPreparedListener(player -> {
                synchronized (p) {
                    if (p.stopped) {
                        try { player.release(); } catch (Exception ignored) {}
                        return;
                    }
                }
                try { player.start(); } catch (Exception ignored) {}
            });
            synchronized (p) { p.media = mp; }
            mp.prepareAsync();
            return true;
        } catch (Exception e) {
            synchronized (p) { p.media = null; }
            return false;
        }
    }
}
