package com.arzh.vexor.overlay;


public final class OverlayStats {

    public static final int WINDOW = 60;

    private final int[] samples = new int[WINDOW];
    private int count;
    private int head;
    private int current;

    public void sample(int fps) {
        current = Math.max(fps, 0);
        if (fps <= 0) {
            // Loading screens report 0 FPS. That is not a real frame rate,
            // so keep it out of avg/min instead of pinning min at 0.
            return;
        }
        samples[head] = fps;
        head = (head + 1) % WINDOW;
        if (count < WINDOW) {
            count++;
        }
    }

    public int current() {
        return current;
    }

    public int average() {
        if (count == 0) {
            return 0;
        }
        long sum = 0;
        for (int i = 0; i < count; i++) {
            sum += samples[i];
        }
        return (int) Math.round((double) sum / count);
    }

    public int minimum() {
        if (count == 0) {
            return 0;
        }
        int min = Integer.MAX_VALUE;
        for (int i = 0; i < count; i++) {
            min = Math.min(min, samples[i]);
        }
        return min;
    }

    public int sampleCount() {
        return count;
    }

    public void reset() {
        count = 0;
        head = 0;
        current = 0;
    }
}
