package com.newtube.mobile.player;

import androidx.media3.exoplayer.video.MediaCodecVideoRenderer;

/**
 * MEETUBE(speed mode): the stock video renderer, except that a fast video still moves. Stock drops
 * every frame more than 30 ms late and shows one each 100 ms. At 5x a 30 fps video needs 150 frames
 * a second: the decoder runs flat out, a little behind for good, so nearly all of them were decoded
 * and thrown away (7 a second shown, 1440p VP9 on a Snapdragon 7 Gen 3). From 2x a late frame is
 * shown as soon as the last one had its turn on screen. Half a second behind, stock still jumps to
 * the next key frame.
 */
final class FastVideoRenderer extends MediaCodecVideoRenderer {
    private static final float FAST = 2f;
    private static final long LATE_US = -30_000; // stock's own line between on time and late
    private static final long FRAME_US = 16_000; // 60 a second at most

    FastVideoRenderer(Builder builder) {
        super(builder);
    }

    @Override
    protected boolean shouldForceRenderOutputBuffer(long earlyUs, long elapsedSinceLastRenderUs) {
        return showLate(getPlaybackSpeed(), earlyUs, elapsedSinceLastRenderUs)
                || super.shouldForceRenderOutputBuffer(earlyUs, elapsedSinceLastRenderUs);
    }

    static boolean showLate(float speed, long earlyUs, long sinceLastUs) {
        return speed >= FAST && earlyUs < LATE_US && sinceLastUs >= FRAME_US;
    }
}
