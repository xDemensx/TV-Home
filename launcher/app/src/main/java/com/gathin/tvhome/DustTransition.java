package com.gathin.tvhome;

import java.util.Random;

/** Fixed-size geometry for a brief wallpaper transition, with no per-frame allocation. */
final class DustTransition {
    static final int PARTICLES = 192, WAVE_ROWS = 48;
    static final long DURATION_MS = 1400, FRAME_MS = 50;
    private static final float SWEEP = .72f;
    final float[] x = new float[PARTICLES], y = new float[PARTICLES];
    final float[] dx = new float[PARTICLES], dy = new float[PARTICLES];
    final float[] size = new float[PARTICLES], birth = new float[PARTICLES];
    final float[] life = new float[PARTICLES], wave = new float[WAVE_ROWS + 1];
    private final Random random = new Random();

    void prepare(long seed) {
        random.setSeed(seed);
        for (int i = 0; i < wave.length; i++) wave[i] = (random.nextFloat() - .5f) * .025f;
        for (int i = 0; i < PARTICLES; i++) {
            x[i] = (i % 8 + .15f + .7f * random.nextFloat()) / 8f;
            y[i] = (i / 8 + .15f + .7f * random.nextFloat()) / 24f;
            dx[i] = -(.025f + .075f * random.nextFloat());
            dy[i] = -(.02f + .07f * random.nextFloat());
            size[i] = .0025f + .004f * random.nextFloat();
            birth[i] = (x[i] - offset(y[i]) + .07f) / 1.14f * SWEEP;
            life[i] = Math.min(.23f + .06f * random.nextFloat(), 1f - birth[i]);
        }
    }

    static float progress(long elapsed) { return Math.max(0f, Math.min(1f, elapsed / (float) DURATION_MS)); }

    private float offset(float y) {
        float position = Math.max(0f, Math.min(1f, y)) * WAVE_ROWS;
        int row = Math.min(WAVE_ROWS - 1, (int) position);
        return wave[row] + (wave[row + 1] - wave[row]) * (position - row);
    }

    float edge(float y, float progress) {
        return -.07f + 1.14f * Math.max(0f, Math.min(1f, progress / SWEEP)) + offset(y);
    }

    float age(int particle, float progress) { return (progress - birth[particle]) / life[particle]; }
}
