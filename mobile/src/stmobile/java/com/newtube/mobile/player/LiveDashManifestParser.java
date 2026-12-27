package com.newtube.mobile.player;

import android.net.Uri;

import androidx.media3.common.C;
import androidx.media3.exoplayer.dash.DashSegmentIndex;
import androidx.media3.exoplayer.dash.manifest.AdaptationSet;
import androidx.media3.exoplayer.dash.manifest.DashManifest;
import androidx.media3.exoplayer.dash.manifest.DashManifestParser;
import androidx.media3.exoplayer.dash.manifest.Period;
import androidx.media3.exoplayer.dash.manifest.RangedUri;
import androidx.media3.exoplayer.dash.manifest.Representation;
import androidx.media3.exoplayer.dash.manifest.Representation.MultiSegmentRepresentation;
import androidx.media3.exoplayer.dash.manifest.SegmentBase.SegmentList;
import androidx.media3.exoplayer.dash.manifest.SegmentBase.SegmentTimelineElement;

import com.liskovsoft.sharedutils.helpers.Helpers;
import com.liskovsoft.sharedutils.mylogger.Log;

import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * media3 port of the legacy TV engine's {@code LiveDashManifestParser} (exoplayer2 2.10.6) - THE
 * app-level fix that makes YouTube live DVR work. Yandex-disk-provenance summary of the problem it
 * solves: YouTube live MPDs use SegmentList + SegmentTimeline where the timeline {@code t} values
 * are absolute media time since stream start while {@code startNumber}/{@code
 * presentationTimeOffset} shift per refresh as the DVR window slides. Stock parsing makes the
 * adaptation sets' segment indexes disagree about period time, so {@code
 * DashMediaSource.processManifest}'s window math (max over sets of start, min over sets of end)
 * produces a huge NEGATIVE window duration - timebar dead, live-edge math garbage.
 *
 * <p>The legacy recipe, ported 1:1 (the SPEC is the legacy behavior, not media3 idioms):</p>
 * <ol>
 *   <li><b>First parse</b> (stream older than its DVR depth, i.e. first segment num &gt; 0):
 *       retain the manifest; zero-base it - {@code Period.startMs = 0} and every representation's
 *       SegmentList gets {@code presentationTimeOffset = 0}, {@code startNumber = 0} (reflection
 *       via {@link Helpers}, the fields are final). {@code Representation.presentationTimeOffsetUs}
 *       (the ctor snapshot used for the chunk sample offset) is deliberately NOT touched - the
 *       legacy parser has that line commented out and shipped that way for years.</li>
 *   <li><b>Refreshes</b>: parse the fresh manifest, append only the NEW tail segments (with
 *       their own durations, placed after the last known {@link SegmentTimelineElement}) to
 *       the retained manifest's segment lists, and return the retained manifest - the window grows
 *       monotonically and never REMOVEs from the front.</li>
 *   <li><b>Young streams</b> (first segment num == 0, &lt; DVR depth old): use the fresh manifest
 *       with its original segment indexes. Once the stream outgrows its DVR
 *       depth the append path picks up from the last young manifest.</li>
 * </ol>
 *
 * <p><b>media3-only addition (staleness neutralizer)</b>: unlike 2.10.6, media3's
 * {@code DashMediaSource.onManifestLoadCompleted} treats a dynamic manifest whose
 * {@code publishTimeMs} is &le; an emsg-signalled expiry ({@code expiredManifestPublishTimeUs},
 * fed by {@code PlayerEmsgHandler} from {@code urn:mpeg:dash:event:2012} in-band events) as STALE:
 * it discards the load and, after retries, fails with {@code DashManifestStaleException}. Since
 * this parser returns the SAME retained object on every refresh, its publish time would freeze at
 * the first parse - so each refresh also copies a newer {@code publishTimeMs} onto the
 * retained manifest (reflection, final field). The same-object return is safe for the other 1.10.1
 * dynamic-manifest checks: the removed-period scan compares the manifest against itself (0
 * removed), and {@code DefaultDashChunkSource.RepresentationHolder.copyWithNewRepresentation}
 * computes a 0 segment-num shift when old and new index are the same object.</p>
 *
 * <p>The legacy {@code recreateMissingSegments()}/{@code MultiSegmentRepresentationWrapper}
 * pre-window segment reconstruction is NOT ported: in the legacy source its only call site is
 * commented out ({@code //recreateMissingSegments(newManifest);}) - it is dead code there, so
 * skipping it is behavior-faithful.</p>
 *
 * <p>Don't share/make static: one instance per media source - the retained manifest is per-stream
 * state (same rule as the legacy wiring comment).</p>
 */
@SuppressWarnings("unchecked")
public class LiveDashManifestParser extends DashManifestParser {
    private static final String TAG = LiveDashManifestParser.class.getSimpleName();

    private static final Pattern SEGMENT_NUM = Pattern.compile("(?:^|/)sq/(\\d+)");
    /** How far before its listed ones YouTube was seen to still serve a stream's segments. */
    private static final int MAX_SKIPPED_SEGMENTS = 30;

    private DashManifest mOldManifest;
    private long mOldSegmentNum;

    @Override
    public DashManifest parse(Uri uri, InputStream inputStream) throws IOException {
        DashManifest manifest = super.parse(uri, inputStream);

        // A static recording or another manifest shape ends the retained DVR window.
        if (!isAppendable(manifest)) {
            mOldManifest = null;
            return manifest;
        }

        appendManifest(manifest);

        return mOldManifest;
    }

    /** Dynamic + first period + every adaptation set led by a MultiSegment/SegmentList representation. */
    private static boolean isAppendable(DashManifest manifest) {
        if (manifest == null || !manifest.dynamic || manifest.getPeriodCount() == 0) {
            return false;
        }

        Period period = manifest.getPeriod(0);
        if (period.adaptationSets.isEmpty()) {
            return false;
        }

        for (int i = 0; i < period.adaptationSets.size(); i++) {
            List<Representation> representations = period.adaptationSets.get(i).representations;
            if (representations.isEmpty()
                    || !(representations.get(0) instanceof MultiSegmentRepresentation)
                    || !(Helpers.getField(representations.get(0), "segmentBase") instanceof SegmentList)) {
                return false;
            }
        }

        return true;
    }

    private void appendManifest(DashManifest newManifest) {
        // A cached refresh may end before the last segment we already have. Rewinding the
        // counter from 102 to 101 would append both 102 and 103 when 103 arrives next.
        long newSegmentNum = getLastSegmentNum(newManifest);
        if (mOldManifest != null) {
            // A cached window from before a restart can even have higher sequence numbers.
            if (newManifest.availabilityStartTimeMs != C.TIME_UNSET
                    && newManifest.availabilityStartTimeMs < mOldManifest.availabilityStartTimeMs) {
                return;
            }
            if (newManifest.availabilityStartTimeMs > mOldManifest.availabilityStartTimeMs
                    || !Objects.equals(newManifest.getPeriod(0).id, mOldManifest.getPeriod(0).id)) {
                if (newManifest.publishTimeMs != C.TIME_UNSET
                        && newManifest.publishTimeMs < mOldManifest.publishTimeMs) {
                    return;
                }
                mOldManifest = null; // A new presentation or period has its own sequence numbers.
            } else if (newSegmentNum < mOldSegmentNum || (newSegmentNum == mOldSegmentNum
                    && newManifest.publishTimeMs < mOldManifest.publishTimeMs)) {
                return;
            }
        }

        // Optimize ram usage on short streams (< DVR depth): stock manifest already starts at
        // segment 0, nothing to fix. Keep tracking the last segment num - needed later, when the
        // stream outgrows its DVR depth and no longer starts from segment 0.
        if (getFirstSegmentNum(newManifest) == 0) {
            // A longer list may arrive without a publish time. Preserve the last known time
            // for Media3's expiry check, just as the append path does for a sliding window.
            if (mOldManifest != null && newManifest.publishTimeMs < mOldManifest.publishTimeMs) {
                Helpers.setField(newManifest, "publishTimeMs", mOldManifest.publishTimeMs);
            }
            mOldManifest = newManifest;
            mOldSegmentNum = newSegmentNum;
            return;
        }

        if (mOldManifest == null) {
            // First parse of an already-old stream: retain + zero-base.
            Period newPeriod = newManifest.getPeriod(0);
            Helpers.setField(newPeriod, "startMs", 0L);
            mOldSegmentNum = newSegmentNum;

            for (int i = 0; i < newPeriod.adaptationSets.size(); i++) {
                List<Representation> representations = newPeriod.adaptationSets.get(i).representations;
                for (int j = 0; j < representations.size(); j++) {
                    SegmentList newSegmentList =
                            (SegmentList) Helpers.getField(representations.get(j), "segmentBase");
                    // NOTE: Representation.presentationTimeOffsetUs (ctor snapshot) intentionally
                    // stays untouched - legacy parity.
                    Helpers.setField(newSegmentList, "presentationTimeOffset", 0L);
                    Helpers.setField(newSegmentList, "startNumber", 0L);
                }
            }

            mOldManifest = newManifest;

            return;
        }

        Period oldPeriod = mOldManifest.getPeriod(0);
        Period newPeriod = newManifest.getPeriod(0);

        for (int i = 0; i < oldPeriod.adaptationSets.size(); i++) {
            for (int j = 0; j < oldPeriod.adaptationSets.get(i).representations.size(); j++) {
                appendRepresentation(
                        oldPeriod.adaptationSets.get(i).representations.get(j),
                        newPeriod.adaptationSets.get(i).representations.get(j),
                        newSegmentNum - mOldSegmentNum
                );
            }
        }

        mOldSegmentNum = newSegmentNum;

        // media3 staleness neutralizer (see class javadoc): keep the retained manifest's publish
        // time fresh so PlayerEmsgHandler-signalled expiries can never mark every future refresh
        // stale (DashManifestStaleException loop). 2.10.6 had no such check.
        if (newManifest.publishTimeMs > mOldManifest.publishTimeMs) {
            Helpers.setField(mOldManifest, "publishTimeMs", newManifest.publishTimeMs);
        }
    }

    private static void appendRepresentation(
            Representation oldRepresentation, Representation newRepresentation, long segmentNumShift) {
        if (segmentNumShift <= 0) {
            return;
        }

        SegmentList oldSegmentList = (SegmentList) Helpers.getField(oldRepresentation, "segmentBase");
        SegmentList newSegmentList = (SegmentList) Helpers.getField(newRepresentation, "segmentBase");

        List<RangedUri> oldMediaSegments = (List<RangedUri>) Helpers.getField(oldSegmentList, "mediaSegments");
        List<RangedUri> newMediaSegments = (List<RangedUri>) Helpers.getField(newSegmentList, "mediaSegments");

        // MEETUBE(issue #795): a stream without DVR lists only its last 3 segments, so a refresh that
        // came a few seconds late used to end playback here. The skipped segments are still served
        // under their own numbers.
        int listed = (int) Math.min(segmentNumShift, newMediaSegments.size());
        for (long missing = segmentNumShift - listed; missing > 0; missing--) {
            oldMediaSegments.add(segmentBefore(newMediaSegments.get(0), missing));
        }
        oldMediaSegments.addAll(
                newMediaSegments.subList(newMediaSegments.size() - listed, newMediaSegments.size()));

        List<SegmentTimelineElement> oldSegmentTimeline =
                (List<SegmentTimelineElement>) Helpers.getField(oldSegmentList, "segmentTimeline");
        List<SegmentTimelineElement> newSegmentTimeline =
                (List<SegmentTimelineElement>) Helpers.getField(newSegmentList, "segmentTimeline");

        // Representations may share one timeline: only the first of them extends it.
        if (oldMediaSegments.size() != oldSegmentTimeline.size()) {
            SegmentTimelineElement last = oldSegmentTimeline.get(oldSegmentTimeline.size() - 1);
            long duration = (Long) Helpers.getField(last, "duration");
            long startTime = (Long) Helpers.getField(last, "startTime");

            // MEETUBE(issue #795): real segments are uneven (5000, 5133, 1033 ms). Repeating the last
            // known duration moved every later segment away from its real time, so take the listed one.
            for (long i = newSegmentTimeline.size() - segmentNumShift; i < newSegmentTimeline.size(); i++) {
                startTime += duration;
                duration = (Long) Helpers.getField(newSegmentTimeline.get((int) Math.max(i, 0)), "duration");
                oldSegmentTimeline.add(new SegmentTimelineElement(startTime, duration));
            }
        }
    }

    /** The segment {@code count} places before {@code segment}, by the number in its "sq/123" url. */
    private static RangedUri segmentBefore(RangedUri segment, long count) {
        String url = (String) Helpers.getField(segment, "referenceUri");
        Matcher number = SEGMENT_NUM.matcher(url);
        if (count > MAX_SKIPPED_SEGMENTS || !number.find()) {
            // Too long away, or another url shape: the manifest load error surfaces into the app-level reload.
            Log.e(TAG, "segmentBefore: refresh gap wider than the manifest window; forcing reload");
            throw new IllegalStateException("Live DVR refresh gap exceeds the manifest window");
        }
        return new RangedUri(url.substring(0, number.start(1))
                + (Long.parseLong(number.group(1)) - count) + url.substring(number.end(1)),
                segment.start, segment.length);
    }

    private static long getFirstSegmentNum(DashManifest manifest) {
        return getIndex(manifest).getFirstSegmentNum();
    }

    private static long getLastSegmentNum(DashManifest manifest) {
        DashSegmentIndex index = getIndex(manifest);
        return index.getFirstSegmentNum() + index.getSegmentCount(C.TIME_UNSET) - 1;
    }

    private static DashSegmentIndex getIndex(DashManifest manifest) {
        return manifest.getPeriod(0).adaptationSets.get(0).representations.get(0).getIndex();
    }
}
