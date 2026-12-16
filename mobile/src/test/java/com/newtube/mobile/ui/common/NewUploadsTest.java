package com.newtube.mobile.ui.common;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

import java.util.HashMap;
import java.util.Map;

/** Issue #582: only uploads after the last visit that were not watched count. */
public class NewUploadsTest {
    @Test
    public void countsUnwatchedUploadsSinceTheLastVisit() {
        Map<String, Long> uploads = new HashMap<>();
        uploads.put("old", 100L);
        uploads.put("atVisit", 200L);
        uploads.put("new", 201L);
        uploads.put("newWatched", 300L);

        assertEquals(1, NewUploads.count(uploads, 200, "newWatched"::equals));
        assertEquals(0, NewUploads.count(uploads, 300, id -> false));
        assertEquals(4, NewUploads.count(uploads, 0, id -> false));
    }
}
