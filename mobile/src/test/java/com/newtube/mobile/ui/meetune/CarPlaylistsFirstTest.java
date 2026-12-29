package com.newtube.mobile.ui.meetune;

import static org.junit.Assert.assertEquals;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public class CarPlaylistsFirstTest {
    private static CarMusic.Row page(String browseId) {
        MusicApi.Item item = new MusicApi.Item();
        item.title = browseId;
        item.browseId = browseId;
        return new CarMusic.Row(item, null);
    }

    private static List<String> ids(List<CarMusic.Row> rows) {
        List<String> ids = new ArrayList<>();
        for (CarMusic.Row row : rows) ids.add(row.browseId);
        return ids;
    }

    @Test
    public void onlyTheUsersPlaylistsAreTakenEachOnce() {
        List<CarMusic.Row> library = new ArrayList<>();
        for (String id : new String[] {"meetune:local:1", "VLPL1", "MPREalbum", "VLLM", "VLPL1", "UCartist", "VLSE", "VLRDPN", "VLPL2"}) {
            library.add(page(id));
        }
        library.add(new CarMusic.Row("song", "Song", null, null));
        assertEquals(Arrays.asList("meetune:local:1", "VLPL1", "VLPL2"), ids(CarMusic.takePlaylists(library)));
        assertEquals(Arrays.asList("MPREalbum", "VLLM", "UCartist", "VLSE", "VLRDPN", null), ids(library));
    }
}
