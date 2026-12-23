package com.newtube.mobile.ui.browse;

import com.liskovsoft.mediaserviceinterfaces.data.CommunityPost;
import com.liskovsoft.smartyoutubetv2.common.app.models.data.Video;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Issue #662: community posts between the videos of Subscriptions. */
final class FeedPosts {
    private static final int SPREAD = 4;

    private FeedPosts() {
    }

    static List<Video> cards(List<CommunityPost> posts) {
        List<Video> cards = new ArrayList<>(posts.size());
        for (CommunityPost post : posts) {
            Video card = new Video();
            card.communityPost = post;
            cards.add(card);
        }
        return cards;
    }

    /**
     * Each post goes before the first video older than it, never two in a row; a post older than
     * every video loaded waits for the next page. {@code dates} is when the videos came out, by id:
     * with none of them known, and none on their way, a post follows every few videos.
     */
    static List<Video> mix(List<Video> videos, List<Video> posts, Map<String, Long> dates, boolean datesLoading) {
        if (posts.isEmpty() || dates.isEmpty() && datesLoading) {
            return videos;
        }
        List<Video> mixed = new ArrayList<>(videos.size() + posts.size());
        int next = 0;
        for (int i = 0; i < videos.size(); i++) {
            Video video = videos.get(i);
            if (next < posts.size()) {
                Long date = video != null && video.shortsShelf == null ? dates.get(video.videoId) : null;
                if (dates.isEmpty() ? i % SPREAD == SPREAD - 1
                        : date != null && posts.get(next).communityPost.publishedMs >= date) {
                    mixed.add(posts.get(next++));
                }
            }
            mixed.add(video);
        }
        return mixed;
    }
}
