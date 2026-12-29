package com.newtube.mobile.player;

import android.content.Context;
import android.view.Display;

import androidx.annotation.Nullable;
import androidx.media3.common.C;
import androidx.media3.common.ColorInfo;
import androidx.media3.common.Format;
import androidx.media3.common.Tracks;
import androidx.media3.common.util.Util;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.analytics.AnalyticsListener;

import com.liskovsoft.smartyoutubetv2.common.exoplayer.selector.TrackSelectorUtil;
import com.liskovsoft.smartyoutubetv2.common.misc.NetPath;
import com.liskovsoft.smartyoutubetv2.common.prefs.PlayerTweaksData;

/**
 * MEETUBE(issue #727): whether the video on screen is HDR and, when it isn't, why. Shown in Stats for
 * nerds and written to the diagnostic log, once per video and again when the answer changes.
 */
public final class HdrReport implements AnalyticsListener {
    private String mDecoder = "none";
    @Nullable private String mLogged;

    @Override
    public void onVideoDecoderInitialized(EventTime eventTime, String decoderName,
            long initializedTimestampMs, long initializationDurationMs) {
        mDecoder = decoderName;
    }

    /** {@code output}: the view the frames go to; only a SurfaceView shows HDR. */
    public void log(Context context, ExoPlayer player, boolean surfaceView, String output) {
        String report = describe(context, player, surfaceView, output);
        String line = NetPath.context() + " " + report.replace('\n', ' ');
        if (!report.isEmpty() && !line.equals(mLogged)) { // a seek renders a "first frame" too
            mLogged = line;
            NetPath.log(line);
        }
    }

    /** One fact a line; empty without a video. */
    public String describe(Context context, ExoPlayer player, boolean surfaceView, String output) {
        Format format = player.getVideoFormat();
        if (format == null) {
            return "";
        }
        StringBuilder streams = new StringBuilder();
        boolean playable = false;
        for (Tracks.Group group : player.getCurrentTracks().getGroups()) {
            for (int i = 0; group.getType() == C.TRACK_TYPE_VIDEO && i < group.length; i++) {
                Format track = group.getTrackFormat(i);
                if (TrackSelectorUtil.isHdrFormat(track.id, track.codecs)) {
                    playable |= group.isTrackSupported(i);
                    streams.append(streams.length() > 0 ? "," : "").append(track.id).append(':')
                            .append(Util.getFormatSupportString(group.getTrackSupport(i)));
                }
            }
        }
        boolean enabled = PlayerTweaksData.instance(context).isHdrEnabled();
        boolean screen = Media3PlayerController.isHdrDisplay(context);
        return "hdr=" + verdict(TrackSelectorUtil.isHdrFormat(format.id, format.codecs),
                        ColorInfo.isTransferHdr(format.colorInfo), surfaceView, enabled, screen,
                        streams.length() > 0, playable)
                + "\nstream=" + format.id + "/" + format.codecs
                + " color=" + (format.colorInfo != null ? format.colorInfo.toLogString() : "none")
                + "\ndecoder=" + mDecoder + " output=" + output
                + "\nhdr-setting=" + (enabled ? "on" : "off") + " screen=" + screenTypes(context)
                + "\nhdr-streams=" + (streams.length() > 0 ? streams : "none")
                + "\nrenderer=" + VideoRenderer.get(context) + " colours=" + (VideoColors.isOn(context) ? "on" : "off");
    }

    /** "yes", or the first thing on the way that made it SDR. */
    static String verdict(boolean hdrStream, boolean hdrColor, boolean surfaceView, boolean enabled,
            boolean screen, boolean offered, boolean playable) {
        if (hdrStream) {
            return !hdrColor ? "no:stream-has-no-hdr-color" : !surfaceView ? "no:texture-output" : "yes";
        }
        return !screen ? "no:screen-reports-no-hdr" : !enabled ? "no:setting-off"
                : !offered ? "no:video-has-no-hdr-stream" : !playable ? "no:decoder-refuses-hdr" : "no:sdr-stream-picked";
    }

    /** What the screen says it can show, e.g. "HDR10,HLG/800nits". */
    private static String screenTypes(Context context) {
        Display display = Media3PlayerController.defaultDisplay(context);
        Display.HdrCapabilities hdr = display != null ? display.getHdrCapabilities() : null;
        if (hdr == null) {
            return "none";
        }
        StringBuilder types = new StringBuilder();
        for (int type : hdr.getSupportedHdrTypes()) {
            types.append(types.length() > 0 ? "," : "")
                    .append(type == Display.HdrCapabilities.HDR_TYPE_DOLBY_VISION ? "DolbyVision"
                            : type == Display.HdrCapabilities.HDR_TYPE_HDR10 ? "HDR10"
                            : type == Display.HdrCapabilities.HDR_TYPE_HLG ? "HLG"
                            : type == Display.HdrCapabilities.HDR_TYPE_HDR10_PLUS ? "HDR10+" : String.valueOf(type));
        }
        return (types.length() > 0 ? types : "none") + "/" + Math.round(hdr.getDesiredMaxLuminance()) + "nits";
    }
}
