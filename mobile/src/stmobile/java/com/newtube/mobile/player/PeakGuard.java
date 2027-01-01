package com.newtube.mobile.player;

/** Instant attack, 25 ms hold and 100 ms recovery. One gain per frame across all channels. */
final class PeakGuard {
    private double gain = 1;
    private int hold;
    private int holdFrames;
    private double recovery;

    void configure(int rate) {
        holdFrames = rate / 40;
        recovery = -Math.expm1(-10.0 / rate);
        reset();
    }

    void reset() {
        gain = 1;
        hold = 0;
    }

    double gain(double peak) {
        if (hold > 0) hold--;
        else gain += (1 - gain) * recovery;
        if (peak * gain > 0.98) {
            gain = 0.98 / peak;
            hold = holdFrames;
        }
        return gain;
    }
}
