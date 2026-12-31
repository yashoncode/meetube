package com.newtube.mobile.voice;

import androidx.annotation.NonNull;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** The words heard so far, from the engine's events: the final ones, then those it may still change. */
public final class Heard {
    private final StringBuilder mFinal = new StringBuilder();
    private String mOpen = "";
    private boolean mEnded;

    /** Takes a batch of events in; true when the words changed. */
    public boolean take(@NonNull String events) throws JSONException {
        String before = text();
        JSONArray list = new JSONArray(events);
        for (int i = 0; i < list.length(); i++) {
            JSONObject event = list.getJSONObject(i);
            switch (event.optString("type")) {
                case "commit":
                    add(mFinal, event.optJSONArray("words"));
                    mOpen = "";
                    break;
                case "partial":
                    StringBuilder open = new StringBuilder();
                    add(open, event.optJSONArray("open"));
                    add(open, event.optJSONArray("tail"));
                    mOpen = open.toString();
                    break;
                case "eou":
                    mEnded |= event.optDouble("p") > 0.5;
                    break;
                default:
                    break;
            }
        }
        return !before.equals(text());
    }

    /** The speaker finished the sentence. */
    public boolean ended() {
        return mEnded && !query().isEmpty();
    }

    @NonNull
    public String text() {
        return (mFinal + mOpen).trim();
    }

    /** As one would type it in the search box: without the sentence's end mark. */
    @NonNull
    public String query() {
        return text().replaceAll("[\\s.,;:!?…。、！？؟।۔።]+$", "");
    }

    private static void add(StringBuilder to, JSONArray words) throws JSONException {
        for (int i = 0; words != null && i < words.length(); i++) {
            JSONObject word = words.getJSONObject(i);
            if (!word.optBoolean("join")) to.append(' '); // Chinese, Japanese and the like have no spaces
            to.append(word.optString("text"));
        }
    }
}
