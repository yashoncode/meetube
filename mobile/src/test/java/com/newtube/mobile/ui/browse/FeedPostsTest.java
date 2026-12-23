package com.newtube.mobile.ui.browse;

import static org.junit.Assert.assertEquals;

import com.liskovsoft.mediaserviceinterfaces.data.CommunityPost;
import com.liskovsoft.smartyoutubetv2.common.app.models.data.Video;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Issue #662: where community posts land between the videos. */
public class FeedPostsTest {
    private final List<Video> mVideos = Arrays.asList(video("v9"), video("undated"), video("v5"), video("v4"), video("v3"));

    @Test
    public void aPostGoesBeforeTheFirstOlderVideo() {
        Map<String, Long> dates = new HashMap<>();
        for (long day : new long[] {9, 5, 4, 3}) {
            dates.put("v" + day, day);
        }
        List<Video> posts = FeedPosts.cards(Arrays.asList(post("p7", 7), post("p6", 6), post("p1", 1)));
        // p6 shares p7's place, so it takes the next one; p1 is older than all that is loaded.
        assertEquals("[v9, undated, p7, v5, p6, v4, v3]", ids(FeedPosts.mix(mVideos, posts, dates, false)));
    }

    @Test
    public void withoutDatesPostsAreSpreadOnceNoneAreComing() {
        List<Video> posts = FeedPosts.cards(Collections.singletonList(post("p", 1)));
        assertEquals(mVideos, FeedPosts.mix(mVideos, posts, new HashMap<>(), true));
        assertEquals("[v9, undated, v5, p, v4, v3]", ids(FeedPosts.mix(mVideos, posts, new HashMap<>(), false)));
    }

    private static Video video(String id) {
        Video video = new Video();
        video.videoId = id;
        return video;
    }

    private static CommunityPost post(String id, long publishedMs) {
        CommunityPost post = new CommunityPost(id, null, null, null, null, Collections.emptyList(), null, null, null,
                null, false, null, null);
        post.publishedMs = publishedMs;
        return post;
    }

    private static String ids(List<Video> cards) {
        List<String> ids = new ArrayList<>();
        for (Video card : cards) {
            ids.add(card.communityPost != null ? card.communityPost.id : card.videoId);
        }
        return ids.toString();
    }
}
