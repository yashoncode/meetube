package com.newtube.mobile.player;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import android.app.Application;
import android.content.Context;

import androidx.media3.common.C;
import androidx.media3.common.Format;
import androidx.media3.common.MimeTypes;
import androidx.media3.common.TrackGroup;
import androidx.media3.common.TrackSelectionOverride;
import androidx.media3.common.Tracks;
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector;

import com.google.common.collect.ImmutableList;
import com.liskovsoft.smartyoutubetv2.common.exoplayer.selector.FormatItem;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.ConscryptMode;

/** Always show captions in my language: which track shows, and when it is one to translate. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, manifest = Config.NONE, application = Application.class)
@ConscryptMode(ConscryptMode.Mode.OFF)
public class Media3TrackAdapterCaptionTest {
    private DefaultTrackSelector selector;
    private Media3TrackAdapter adapter;
    private Context context;

    @Before
    public void setUp() {
        context = RuntimeEnvironment.getApplication();
        selector = new DefaultTrackSelector(context);
        adapter = new Media3TrackAdapter(selector);
        Media3TrackAdapter.setCaptionLanguage(context, "ar");
        Media3TrackAdapter.setCaptionAlways(context, true);
        Media3TrackAdapter.holdCaptions(false);
        adapter.selectFormat(FormatItem.SUBTITLE_NONE); // captions were last left off
    }

    @After
    public void tearDown() {
        Media3TrackAdapter.setCaptionLanguage(context, "");
        Media3TrackAdapter.setCaptionAlways(context, false);
    }

    @Test
    public void theVideosOwnArabicShowsAsItIs() {
        open(track(".en", "en", "English"), track(".ar", "ar", "Arabic"));
        assertEquals("Arabic", shown());
        assertEquals("", Media3TrackAdapter.translateCaptionsTo());
    }

    @Test
    public void withoutArabicTheVideosOwnTrackIsTranslatedNotYouTubesTranslation() {
        open(track("a.en", "ar", "Arabic*"), track("a.en", "en", "English (auto-generated)*"));
        assertEquals("English (auto-generated)*", shown());
        assertEquals("ar", Media3TrackAdapter.translateCaptionsTo());
    }

    @Test
    public void offByHandOrWithTheSwitchOffNothingShows() {
        Media3TrackAdapter.holdCaptions(true);
        open(track(".ar", "ar", "Arabic"));
        assertNull(shown());
        Media3TrackAdapter.holdCaptions(false);
        Media3TrackAdapter.setCaptionAlways(context, false);
        open(track(".en", "en", "English"));
        assertNull(shown());
        assertEquals("", Media3TrackAdapter.translateCaptionsTo());
    }

    /** Issue #801: the CC button's second language shows as it is, over the setting's language. */
    @Test
    public void theSecondCcLanguageShowsOverTheSettings() {
        open(track(".en", "en", "English"), track(".ar", "ar", "Arabic"));
        FormatItem english = adapter.captionFormatIn("en");
        Media3TrackAdapter.noteManualCaption(english);
        adapter.selectFormat(english);
        assertEquals("English", shown());
        assertEquals("", Media3TrackAdapter.translateCaptionsTo());
        assertNull("no such captions", adapter.captionFormatIn("fr"));
    }

    private static Format track(String id, String language, String name) {
        return new Format.Builder().setId(id).setLanguage(language).setLabel(name)
                .setSampleMimeType(MimeTypes.TEXT_VTT).build();
    }

    private void open(Format... formats) {
        ImmutableList.Builder<Tracks.Group> groups = ImmutableList.builder();
        for (Format format : formats) {
            groups.add(new Tracks.Group(new TrackGroup(format.label, format), false,
                    new int[] {C.FORMAT_HANDLED}, new boolean[1]));
        }
        adapter.onTracksChanged(new Tracks(groups.build()));
    }

    private String shown() {
        if (selector.getParameters().disabledTrackTypes.contains(C.TRACK_TYPE_TEXT)) return null;
        for (TrackSelectionOverride override : selector.getParameters().overrides.values()) {
            return override.mediaTrackGroup.getFormat(0).label;
        }
        return null;
    }
}
