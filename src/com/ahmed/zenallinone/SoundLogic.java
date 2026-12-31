package com.ahmed.zenallinone;

/**
 * Orbit's sound family, synthesized in code (no samples, no audio files).
 * Pure Java: no Android types, so it can be checked on the JVM.
 *
 * Notes of D major pentatonic. The action sounds share one voice: a sine
 * with a faint octave and twelfth, a short raised-cosine attack and an
 * exponential decay. The launch sound is softer: pure sines, swelling in
 * and fading slowly. Gates decide when a sound may play.
 */
public final class SoundLogic {
    private SoundLogic() {}

    public static final int RATE = 44100;

    public static final int LAUNCH = 0;
    public static final int TAB = 1;
    public static final int DONE = 2;
    public static final int SAVE = 3;
    public static final int COUNT = 4;

    private static final double E5 = 659.25, FS5 = 739.99, A5 = 880.00,
            D6 = 1174.66;

    /** Notes as {startMs, lengthMs, frequencyHz, peak 0..1}. */
    private static double[][] score(int sound) {
        switch (sound) {
            case LAUNCH: // calm rising fourth, E then A, overlapping
                return new double[][]{
                        {0, 560, E5, 0.11}, {240, 560, A5, 0.09}};
            case TAB:    // one tiny tick of the same voice
                return new double[][]{{0, 55, A5, 0.10}};
            case DONE:   // bright step up
                return new double[][]{{0, 130, A5, 0.20}, {70, 220, D6, 0.20}};
            case SAVE:   // gentler, lower step up
                return new double[][]{{0, 110, FS5, 0.15}, {60, 170, A5, 0.15}};
            default:
                throw new IllegalArgumentException("sound " + sound);
        }
    }

    /** Mono 16-bit PCM for one sound. */
    public static short[] render(int sound) {
        double[][] notes = score(sound);
        double endMs = 0;
        for (double[] n : notes) endMs = Math.max(endMs, n[0] + n[1]);
        double[] mix = new double[(int) (endMs * RATE / 1000)];
        boolean pad = sound == LAUNCH;
        int attackMs = pad ? 90 : 6, releaseMs = pad ? 260 : 12;
        double decay = pad ? 1.8 : 4.5;
        for (double[] n : notes) {
            int start = (int) (n[0] * RATE / 1000);
            int len = Math.min((int) (n[1] * RATE / 1000), mix.length - start);
            int attack = Math.min(RATE * attackMs / 1000, len / 4);
            int release = Math.min(RATE * releaseMs / 1000, pad ? len / 2 : len / 3);
            for (int i = 0; i < len; i++) {
                double t = i / (double) RATE;
                double env = Math.exp(-decay * i / len);
                if (i < attack) env *= 0.5 - 0.5 * Math.cos(Math.PI * i / attack);
                int left = len - 1 - i; // fade to exact zero: no click
                if (left < release) {
                    env *= 0.5 - 0.5 * Math.cos(Math.PI * left / release);
                }
                double w = 2 * Math.PI * n[2] * t;
                double tone = pad ? Math.sin(w) : (Math.sin(w)
                        + 0.18 * Math.sin(2 * w) + 0.06 * Math.sin(3 * w)) / 1.24;
                mix[start + i] += n[3] * env * tone;
            }
        }
        short[] out = new short[mix.length];
        for (int i = 0; i < mix.length; i++) {
            double v = Math.max(-1, Math.min(1, mix[i]));
            out[i] = (short) Math.round(v * Short.MAX_VALUE);
        }
        return out;
    }

    /** The PCM wrapped in a 44-byte WAV header, which SoundPool can load. */
    public static byte[] wav(short[] pcm) {
        int data = pcm.length * 2;
        java.nio.ByteBuffer b = java.nio.ByteBuffer.allocate(44 + data)
                .order(java.nio.ByteOrder.LITTLE_ENDIAN);
        b.put(new byte[]{'R', 'I', 'F', 'F'}).putInt(36 + data);
        b.put(new byte[]{'W', 'A', 'V', 'E', 'f', 'm', 't', ' '});
        b.putInt(16).putShort((short) 1).putShort((short) 1);
        b.putInt(RATE).putInt(RATE * 2).putShort((short) 2).putShort((short) 16);
        b.put(new byte[]{'d', 'a', 't', 'a'}).putInt(data);
        for (short s : pcm) b.putShort(s);
        return b.array();
    }

    /**
     * May this sound play now? Silent/vibrate, any Do Not Disturb mode and
     * calls mute everything. The launch chime also yields to audio that is
     * already playing, so it never lands on top of music or a podcast.
     */
    public static boolean allowed(int sound, boolean enabled,
                                  boolean ringerNormal, boolean dndOff,
                                  boolean inCall, boolean otherAudio) {
        if (!enabled || !ringerNormal || !dndOff || inCall) return false;
        return sound != LAUNCH || !otherAudio;
    }
}
