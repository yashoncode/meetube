package com.newtube.mobile.downloads;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import com.liskovsoft.mediaserviceinterfaces.data.MediaFormat;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

public class DownloadOptionsTest {
    private static final FakeMediaFormat AAC = FakeMediaFormat.audio("140", 129_000, 5_000_000);

    /** MEETUNE: a song's High takes Opus, except when Premium's AAC is far bigger or Opus is a poor one. */
    @Test
    public void aSongTakesTheBetterOfOpusAndAac() {
        FakeMediaFormat opus = FakeMediaFormat.opus("251", 140_000, 6_000_000);
        FakeMediaFormat premium = FakeMediaFormat.audio("141", 256_000, 10_000_000);
        FakeMediaFormat premiumOpus = FakeMediaFormat.opus("774", 250_000, 10_000_000);
        FakeMediaFormat poor = FakeMediaFormat.opus("249", 50_000, 2_000_000);
        FakeMediaFormat small = FakeMediaFormat.audio("139", 48_000, 2_000_000);

        assertSame(opus, DownloadOptions.song(Arrays.asList(AAC, opus, poor), false).audio);
        assertSame(premium, DownloadOptions.song(Arrays.asList(AAC, opus, premium), false).audio);
        assertSame(premiumOpus, DownloadOptions.song(Arrays.asList(AAC, premium, premiumOpus), false).audio);
        assertSame(AAC, DownloadOptions.song(Arrays.asList(AAC, poor), false).audio);
        assertSame(opus, DownloadOptions.song(Collections.singletonList(opus), false).audio);
        assertSame(small, DownloadOptions.song(Arrays.asList(AAC, small, opus), true).audio);
        assertNull(DownloadOptions.song(Collections.emptyList(), false));
    }

    @Test
    public void offersOneAvcRungPerHeightTallestFirstPlusAudio() {
        FakeMediaFormat opus = FakeMediaFormat.opus("251", 140_000, 6_000_000);
        List<MediaFormat> adaptive = Arrays.asList(
                FakeMediaFormat.video("134", 360, 400_000, 20_000_000),
                FakeMediaFormat.video("137", 1080, 2_500_000, 120_000_000),
                FakeMediaFormat.video("136", 720, 1_200_000, 60_000_000),
                FakeMediaFormat.vp9("248", 1080, 2_000_000, 100_000_000),
                FakeMediaFormat.vp9("313", 2160, 18_000_000, 900_000_000),
                FakeMediaFormat.vp9("271", 1440, 5_000_000, 300_000_000),
                opus,
                AAC);

        List<DownloadOption> options = DownloadOptions.build(adaptive, null);

        // Above 1080p only VP9 exists: those rungs come first, paired with Opus for WebM.
        assertEquals(6, options.size());
        assertEquals("2160p", options.get(0).qualityLabel);
        assertEquals("1440p", options.get(1).qualityLabel);
        assertTrue(options.get(0).isWebm());
        assertSame(opus, options.get(0).audio);
        assertEquals(906_000_000L, options.get(0).totalBytes);
        assertEquals("1080p", options.get(2).qualityLabel);
        assertFalse(options.get(2).isWebm());
        assertEquals("720p", options.get(3).qualityLabel);
        assertEquals("360p", options.get(4).qualityLabel);
        assertTrue(options.get(5).isAudioOnly());
        assertEquals(125_000_000L, options.get(2).totalBytes);
        assertEquals(5_000_000L, options.get(5).totalBytes);
        assertSame(AAC, options.get(2).audio);
        assertFalse(options.get(2).isProgressive());
    }

    /** MEETUBE(issue #855): a dub is offered after the original, and downloads as every rung's sound. */
    @Test
    public void aDubCanBePicked() {
        FakeMediaFormat dub = FakeMediaFormat.audio("140", 129_000, 5_100_000).lang("de (dubbed-auto)");
        FakeMediaFormat original = FakeMediaFormat.audio("140", 129_000, 5_000_000).lang("en (original)");
        FakeMediaFormat low = FakeMediaFormat.audio("139", 48_000, 2_000_000).lang("en (original)");
        List<MediaFormat> adaptive = Arrays.asList(
                FakeMediaFormat.video("136", 720, 1_200_000, 60_000_000), dub, original, low);

        assertEquals(Arrays.asList("en (original)", "de (dubbed-auto)"), DownloadOptions.audioLanguages(adaptive));
        for (DownloadOption option : DownloadOptions.build(adaptive, null)) assertSame(original, option.audio);
        List<DownloadOption> dubbed = DownloadOptions.build(DownloadOptions.inLanguage(adaptive, "de (dubbed-auto)"), null);
        assertEquals(2, dubbed.size());
        for (DownloadOption option : dubbed) assertSame(dub, option.audio);
        assertTrue(DownloadOptions.audioLanguages(Arrays.asList(AAC, original, low)).isEmpty());
        assertTrue(DownloadOptions.audioLanguages(null).isEmpty());
    }

    @Test
    public void preferredCodecSwapsRungsWhereItExists() {
        FakeMediaFormat opus = FakeMediaFormat.opus("251", 140_000, 6_000_000);
        FakeMediaFormat av1 = new FakeMediaFormat("399", "video/mp4; codecs=\"av01.0.08M.08\"", 1080, 1_900_000, 90_000_000);
        FakeMediaFormat av1Hdr = new FakeMediaFormat("699", "video/mp4; codecs=\"av01.0.08M.10.0.110.09\"", 720, 1_000_000, 50_000_000);
        FakeMediaFormat vp9 = FakeMediaFormat.vp9("248", 1080, 2_000_000, 100_000_000);
        List<MediaFormat> adaptive = Arrays.asList(
                FakeMediaFormat.video("137", 1080, 2_500_000, 120_000_000),
                FakeMediaFormat.video("136", 720, 1_200_000, 60_000_000),
                av1, av1Hdr, vp9, opus, AAC);

        List<DownloadOption> av1Options = DownloadOptions.build(adaptive, null, com.newtube.mobile.player.VideoCodec.AV1);
        assertSame(av1, av1Options.get(0).video);
        assertEquals("AV1", av1Options.get(0).codecName());
        assertSame(AAC, av1Options.get(0).audio);
        assertEquals("136", av1Options.get(1).video.getITag()); // HDR AV1 skipped: H.264 stays

        List<DownloadOption> vp9Options = DownloadOptions.build(adaptive, null, com.newtube.mobile.player.VideoCodec.VP9);
        assertSame(vp9, vp9Options.get(0).video);
        assertSame(opus, vp9Options.get(0).audio);
        assertTrue(vp9Options.get(0).isWebm());
        assertFalse(vp9Options.get(1).isWebm());
    }

    @Test
    public void hdrVp9IsNotOffered() {
        List<MediaFormat> adaptive = Arrays.asList(
                FakeMediaFormat.video("137", 1080, 2_500_000, 120_000_000),
                new FakeMediaFormat("337", "video/webm; codecs=\"vp09.02.51.10.01.09.16.09.00\"", 2160, 30_000_000, 1),
                FakeMediaFormat.opus("251", 140_000, 6_000_000),
                AAC);

        assertEquals("1080p", DownloadOptions.build(adaptive, null).get(0).qualityLabel);
    }

    @Test
    public void webmPartIsRecognizedByItsMagic() throws IOException {
        File webm = mTmp.newFile("v.webm");
        try (FileOutputStream out = new FileOutputStream(webm)) {
            out.write(new byte[]{0x1A, 0x45, (byte) 0xDF, (byte) 0xA3, 0});
        }
        File mp4 = mTmp.newFile("v.mp4");
        try (FileOutputStream out = new FileOutputStream(mp4)) {
            out.write(new byte[]{0, 0, 0, 0x18, 'f', 't', 'y', 'p'});
        }

        assertTrue(DownloadOptions.isWebmFile(webm));
        assertFalse(DownloadOptions.isWebmFile(mp4));
        assertFalse(DownloadOptions.isWebmFile(null));
    }

    @Test
    public void sameHeightKeepsTheHigherBitrateVariant() {
        FakeMediaFormat p60 = FakeMediaFormat.video("299", 1080, 4_000_000, 200_000_000).label("1080p60");
        List<MediaFormat> adaptive = Arrays.asList(
                FakeMediaFormat.video("137", 1080, 2_500_000, 120_000_000), p60, AAC);

        List<DownloadOption> options = DownloadOptions.build(adaptive, null);

        assertSame(p60, options.get(0).video);
        assertEquals("1080p60", options.get(0).qualityLabel);
    }

    @Test
    public void prefersTheOriginalAudioTrackOverDubsAndDrc() {
        FakeMediaFormat dubbed = FakeMediaFormat.audio("140", 129_000, 5_000_000).track("es-ES.10");
        FakeMediaFormat original = FakeMediaFormat.audio("140", 129_000, 5_000_000).track("en.4");
        FakeMediaFormat drc = FakeMediaFormat.audio("140", 200_000, 5_000_000).track("en.4").drc();

        assertSame(original, DownloadOptions.pickAudio(Arrays.asList(dubbed, drc, original)));
        assertSame(dubbed, DownloadOptions.pickAudio(Collections.singletonList(dubbed)));
        assertNull(DownloadOptions.pickAudio(Collections.singletonList(FakeMediaFormat.opus("251", 1, 1))));
    }

    /** Issue #29: every variant is itag 140; the URL xtags (acont=) name the original. */
    @Test
    public void picksTheXtagsOriginalAmongSameItagDubs() {
        FakeMediaFormat autoDub = FakeMediaFormat.audio("140", 130_000, 5_000_000).track("de-DE.10").lang("de (dubbed-auto)");
        FakeMediaFormat dub = FakeMediaFormat.audio("140", 131_000, 5_000_000).track("es-US.3").lang("es‐us (dubbed)");
        FakeMediaFormat original = FakeMediaFormat.audio("140", 129_000, 5_000_000).track("en.4").lang("en (original)");
        FakeMediaFormat originalDrc = FakeMediaFormat.audio("140", 129_000, 5_000_000).track("en.4").lang("en (original)").drc();
        List<MediaFormat> formats = Arrays.asList(autoDub, dub, originalDrc, original);

        assertSame(original, DownloadOptions.pickAudio(formats));
        assertSame(original, DownloadOptions.pickAudio(formats, "140", null));
        assertSame(original, DownloadOptions.build(formats, null).get(0).audio);
        assertEquals("en (original)|en.4", DownloadOptions.audioTrackKey(original));
    }

    /** A dub's id may carry .4 too: an explicit acont tag outranks the id heuristic. */
    @Test
    public void xtagsVariantOutranksTheTrackIdHeuristic() {
        FakeMediaFormat dubWithFour = FakeMediaFormat.audio("140", 140_000, 5_000_000).track("fr.4").lang("fr (dubbed-auto)");
        FakeMediaFormat original = FakeMediaFormat.audio("140", 129_000, 5_000_000).track("en.3").lang("en (original)");

        assertSame(original, DownloadOptions.pickAudio(Arrays.asList(dubWithFour, original)));
    }

    /** The re-resolve after a refused link keeps the item's language, not the first itag hit. */
    @Test
    public void reResolveKeepsTheChosenTrackAndFallsBackToTheOriginal() {
        FakeMediaFormat dub = FakeMediaFormat.audio("140", 131_000, 5_000_000).track("es-US.3").lang("es‐us (dubbed)");
        FakeMediaFormat original = FakeMediaFormat.audio("140", 129_000, 5_000_000).track("en.4").lang("en (original)");
        FakeMediaFormat opus = FakeMediaFormat.opus("251", 160_000, 5_000_000).track("en.4").lang("en (original)");
        List<MediaFormat> formats = Arrays.asList(dub, opus, original);

        assertSame(dub, DownloadOptions.pickAudio(formats, "140", DownloadOptions.audioTrackKey(dub)));
        assertSame(original, DownloadOptions.pickAudio(formats, "140", DownloadOptions.audioTrackKey(original)));
        // Another client renumbered the track id: the language tag still matches.
        assertSame(dub, DownloadOptions.pickAudio(formats, "140", "es‐us (dubbed)|es-US.9"));
        // The wanted track is gone (or the item predates the field): the original, never a dub.
        assertSame(original, DownloadOptions.pickAudio(formats, "140", "pt (dubbed)|pt.3"));
        assertSame(original, DownloadOptions.pickAudio(formats, "140", null));
        assertNull(DownloadOptions.pickAudio(formats, "139", null));
    }

    @Test
    public void singleUntaggedAudioStillResolves() {
        assertEquals(DownloadOptions.UNTAGGED_TRACK, DownloadOptions.audioTrackKey(AAC));
        assertSame(AAC, DownloadOptions.pickAudio(Collections.singletonList(AAC), "140", null));
        assertSame(AAC, DownloadOptions.pickAudio(Collections.singletonList(AAC), "140", DownloadOptions.UNTAGGED_TRACK));
    }

    /** An item saved before the track was recorded may hold a dub's bytes: never resume it. */
    @Test
    public void oldItemWithAPartFileRestartsTheAudioPart() {
        String original = "en (original)|en.4";
        assertTrue(DownloadOptions.mustRestartAudioPart(null, original, 3_000_000, 5_000_000));
        // Sol's repro: a 6 MB dub prefix against a 5 MB original would skip the fetch entirely.
        assertTrue(DownloadOptions.mustRestartAudioPart(null, original, 6_000_000, 5_000_000));
        // Nothing kept, nothing to reset.
        assertFalse(DownloadOptions.mustRestartAudioPart(null, original, 0, 5_000_000));
    }

    @Test
    public void sameVariantKeepsTheResume() {
        String original = "en (original)|en.4";
        assertFalse(DownloadOptions.mustRestartAudioPart(original, original, 3_000_000, 5_000_000));
        assertFalse(DownloadOptions.mustRestartAudioPart(original, original, 5_000_000, 5_000_000));
        assertFalse(DownloadOptions.mustRestartAudioPart(DownloadOptions.UNTAGGED_TRACK,
                DownloadOptions.UNTAGGED_TRACK, 3_000_000, -1));
        // Same track, but the part outgrew the stream: it cannot be a prefix of it.
        assertTrue(DownloadOptions.mustRestartAudioPart(original, original, 6_000_000, 5_000_000));
    }

    @Test
    public void changedVariantRestartsTheAudioPart() {
        assertTrue(DownloadOptions.mustRestartAudioPart("pt (dubbed)|pt.3", "en (original)|en.4", 3_000_000, 5_000_000));
        assertTrue(DownloadOptions.mustRestartAudioPart("en (original)|en.4", "en (original)|en.9", 3_000_000, 5_000_000));
    }

    @Rule
    public TemporaryFolder mTmp = new TemporaryFolder();

    private File audioPart(int bytes) throws IOException {
        File part = new File(mTmp.getRoot(), "item.audio");
        try (FileOutputStream out = new FileOutputStream(part)) {
            out.write(new byte[bytes]);
        }
        return part;
    }

    /** The identity beside the part, not the async registry, decides the resume. */
    @Test
    public void sidecarMatchingTheResolvedTrackResumes() throws IOException {
        String original = "en (original)|en.4";
        File part = audioPart(300);
        DownloadOptions.writeAudioPartTrack(part, original);
        assertEquals(original, DownloadOptions.readAudioPartTrack(part));
        assertFalse(DownloadOptions.mustRestartAudioPart(part, original, 500));
    }

    /** Stored A fell back to B, B's bytes landed, the registry still says A: the sidecar says B. */
    @Test
    public void sidecarNamingAnotherTrackResets() throws IOException {
        File part = audioPart(300);
        DownloadOptions.writeAudioPartTrack(part, "en (original)|en.4");
        assertTrue(DownloadOptions.mustRestartAudioPart(part, "pt (dubbed)|pt.3", 500));
    }

    /** A 1.15.0 part has no sidecar: unknown bytes, never resumed. */
    @Test
    public void missingSidecarResets() throws IOException {
        File part = audioPart(300);
        assertNull(DownloadOptions.readAudioPartTrack(part));
        assertTrue(DownloadOptions.mustRestartAudioPart(part, "en (original)|en.4", 500));
        // No part at all: nothing to reset.
        assertFalse(DownloadOptions.mustRestartAudioPart(new File(mTmp.getRoot(), "none.audio"),
                "en (original)|en.4", 500));
    }

    @Test
    public void sidecarMatchingButPartLongerThanTheStreamResets() throws IOException {
        String original = "en (original)|en.4";
        File part = audioPart(600);
        DownloadOptions.writeAudioPartTrack(part, original);
        assertTrue(DownloadOptions.mustRestartAudioPart(part, original, 500));
    }

    @Test
    public void writingNullClearsTheSidecar() throws IOException {
        File part = audioPart(300);
        DownloadOptions.writeAudioPartTrack(part, "en (original)|en.4");
        DownloadOptions.writeAudioPartTrack(part, null);
        assertFalse(DownloadOptions.audioIdFile(part).exists());
    }

    @Test
    public void videoPartRestartsOnlyWhenLongerThanTheStream() {
        assertFalse(DownloadOptions.mustRestartPart(0, 100));
        assertFalse(DownloadOptions.mustRestartPart(50, 100));
        assertFalse(DownloadOptions.mustRestartPart(50, -1));
        assertTrue(DownloadOptions.mustRestartPart(150, 100));
    }

    @Test
    public void fallsBackToProgressiveStreamsWhenNoSeparateAvcTrack() {
        List<MediaFormat> adaptive = Arrays.asList(FakeMediaFormat.vp9("248", 1080, 2_000_000, 1), AAC);
        List<MediaFormat> progressive = Arrays.asList(
                FakeMediaFormat.video("18", 360, 500_000, 30_000_000),
                FakeMediaFormat.video("22", 720, 1_500_000, 90_000_000));

        List<DownloadOption> options = DownloadOptions.build(adaptive, progressive);

        assertEquals(3, options.size());
        assertTrue(options.get(0).isProgressive());
        assertEquals(720, options.get(0).height);
        assertEquals(90_000_000L, options.get(0).totalBytes);
        assertTrue(options.get(2).isAudioOnly());
    }

    @Test
    public void aSavedDubIsNotTheOriginal() {
        FakeMediaFormat dub = FakeMediaFormat.audio("140", 129_000, 5_100_000).lang("de (dubbed)");
        FakeMediaFormat original = FakeMediaFormat.audio("140", 129_000, 5_000_000).lang("en (original)");

        assertFalse(DownloadOptions.isSameSound("de (dubbed)|de.3", original, true));
        assertTrue(DownloadOptions.isSameSound("de (dubbed)|de.3", dub, false));
        assertTrue(DownloadOptions.isSameSound("en (original)|en.4", original, true));
        assertTrue(DownloadOptions.isSameSound("|", AAC, true)); // a video with one sound
        assertFalse(DownloadOptions.isSameSound("|", dub, false));
        assertTrue(DownloadOptions.isDub("de (dubbed)|de.3") && DownloadOptions.isDub("|es-ES.10"));
        assertFalse(DownloadOptions.isDub("en (original)|en.4") || DownloadOptions.isDub("|") || DownloadOptions.isDub(null));
    }

    @Test
    public void unknownLengthMakesTheTotalUnknown() {
        List<MediaFormat> adaptive = Arrays.asList(
                FakeMediaFormat.video("137", 1080, 2_500_000, -1), AAC);

        assertEquals(-1, DownloadOptions.build(adaptive, null).get(0).totalBytes);
    }

    @Test
    public void nothingUsableGivesNoOptions() {
        assertTrue(DownloadOptions.build(null, null).isEmpty());
        assertTrue(DownloadOptions.build(Collections.singletonList(FakeMediaFormat.vp9("248", 1080, 1, 1)), null).isEmpty());
    }

    @Test
    public void formatsBytesLikeTheFileManager() {
        assertEquals("", DownloadOptions.formatBytes(-1));
        assertEquals("512 B", DownloadOptions.formatBytes(512));
        assertEquals("4.2 MB", DownloadOptions.formatBytes(4_200_000));
        assertEquals("245 MB", DownloadOptions.formatBytes(245_000_000));
        assertEquals("1.3 GB", DownloadOptions.formatBytes(1_300_000_000));
    }

    @Test
    public void formatsDurationLikeTheCardBadge() {
        assertEquals("0:07", DownloadOptions.formatDuration(7_400));
        assertEquals("12:34", DownloadOptions.formatDuration(754_000));
        assertEquals("1:02:03", DownloadOptions.formatDuration(3_723_000));
    }

    @Test
    public void fileNamesAreSafeAndBounded() {
        assertEquals("Why not A talk about C C++ (part 1).mp4",
                DownloadOptions.fileNameFor("Why not? A talk about C/C++ (part 1)", "abc", "mp4"));
        assertEquals("abc.m4a", DownloadOptions.fileNameFor("   ", "abc", "m4a"));
        assertEquals("abc.mp4", DownloadOptions.fileNameFor(null, "abc", "mp4"));
        String longTitle = new String(new char[300]).replace('\0', 'x');
        assertEquals(120 + ".mp4".length(), DownloadOptions.fileNameFor(longTitle, "abc", "mp4").length());
        assertFalse(DownloadOptions.fileNameFor("a\tb\nc:d|e", "abc", "mp4").matches(".*[\\t\\n:|].*"));
    }
}
