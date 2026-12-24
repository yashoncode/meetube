package com.liskovsoft.smartyoutubetv2.common.app.presenters.dialogs;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import com.liskovsoft.smartyoutubetv2.common.app.models.data.Video;

import org.junit.Test;

public class MixFirstVideoTest {
    private static final String SEED = "dQw4w9WgXcQ";
    private static final String IMAGE = "https://i.ytimg.com/vi/gm-Y9idMMQ4/hqdefault.jpg";

    @Test
    public void mixIdEndsWithItsFirstVideo() {
        assertEquals(SEED, first("RD" + SEED, null, IMAGE));
        assertEquals(SEED, first("RDMM" + SEED, null, IMAGE));
        assertEquals(SEED, first("RDAMVM" + SEED, null, IMAGE));
        assertEquals(SEED, first("RDGMEMYH9CUrFO7CfLJpaD7UR85wVM" + SEED, null, IMAGE));
    }

    @Test
    public void cardWithOnlyTheBrowseIdWorksToo() {
        assertEquals(SEED, first(null, "VLRD" + SEED, null));
    }

    @Test
    public void mixWithoutAVideoInItsIdTakesThePictures() {
        assertEquals("gm-Y9idMMQ4", first("RDMM", null, IMAGE));
        assertEquals("gm-Y9idMMQ4", first("RDEMYlEwl42O5SA3lmazwKLLqg", null, IMAGE.replace("/vi/", "/vi_webp/")));
        // "VM" and 11 characters at the end by chance
        assertEquals("gm-Y9idMMQ4", first("RDEMN0b_oSABQVMR34ADsmrK2w", null, IMAGE));
        assertNull(first("RDEMYlEwl42O5SA3lmazwKLLqg", null, null));
        assertNull(first("RDMM", null, "https://yt3.ggpht.com/abc=s176"));
    }

    @Test
    public void playlistsAndChannelsKeepTheirPages() {
        assertNull(first("PLrAXtmErZgOeiKm4sgNOknGvNjby9efdf", null, IMAGE));
        assertNull(first(null, "VLPLrAXtmErZgOeiKm4sgNOknGvNjby9efdf", IMAGE));
        assertNull(first("RDCLAK5uy_kmPRjHDECIcuVwnKsx2Ng7fyNgFKWNJFs", null, IMAGE));
        assertNull(first("RDTMAK5uy_kset8DisdE7LSD4TNjEVvrKRTmG7a56sY", null, IMAGE));
        assertNull(first(null, "UCuAXFkgsw1L7xaCfnd5JJOw", IMAGE));
        assertNull(first(null, null, IMAGE));
    }

    private static String first(String playlistId, String channelId, String image) {
        Video card = new Video();
        card.playlistId = playlistId;
        card.channelId = channelId;
        card.cardImageUrl = image;
        return VideoActionPresenter.firstMixVideoId(card);
    }
}
