package com.newtube.mobile.player;

/** Compare only supported variants of the same voice. Respect the user's data cap first. */
final class AudioRank {
    private AudioRank() {}

    static boolean prefer(int channels, int rate, int priorChannels, int priorRate, int cap, boolean headphones) {
        if ((rate <= cap) != (priorRate <= cap)) return rate <= cap;
        if (headphones && (channels == 2) != (priorChannels == 2)) return channels == 2;
        if (rate > cap) return rate < priorRate;
        return rate > priorRate;
    }
}
