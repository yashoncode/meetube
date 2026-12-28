package com.newtube.mobile.ui.playback;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.liskovsoft.mediaserviceinterfaces.data.ChatItem;

import org.junit.Test;

/** #800: leaving the chat and coming back must not repeat what is already there. */
public class LiveChatSameTest {
    @Test
    public void noticeWithANewIdIsTheSameNotice() {
        assertTrue(LiveChatAdapter.isSame(item("a", "Welcome", ChatItem.TYPE_NOTICE), item("b", "Welcome", ChatItem.TYPE_NOTICE)));
        assertFalse(LiveChatAdapter.isSame(item("a", "Welcome", ChatItem.TYPE_NOTICE), item("b", "Slow mode", ChatItem.TYPE_NOTICE)));
    }

    @Test
    public void messagesGoByTheirId() {
        assertTrue(LiveChatAdapter.isSame(item("a", "hi", ChatItem.TYPE_TEXT), item("a", "hi", ChatItem.TYPE_TEXT)));
        assertFalse(LiveChatAdapter.isSame(item("a", "hi", ChatItem.TYPE_TEXT), item("b", "hi", ChatItem.TYPE_TEXT)));
        assertFalse(LiveChatAdapter.isSame(item(null, "hi", ChatItem.TYPE_TEXT), item(null, "hi", ChatItem.TYPE_TEXT)));
    }

    private static ChatItem item(String id, String message, int type) {
        return new ChatItem() {
            @Override public String getId() { return id; }
            @Override public String getMessage() { return message; }
            @Override public String getAuthorName() { return null; }
            @Override public String getAuthorPhoto() { return null; }
            @Override public int getType() { return type; }
        };
    }
}
