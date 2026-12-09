package com.islamicai.app;

import org.json.JSONObject;

/** Chat ka ek message: user ka sawal, AI ka jawab, loading, ya notice (disclaimer/error). */
public class ChatMessage {
    public static final int USER = 0;
    public static final int BOT = 1;
    public static final int LOADING = 2;
    public static final int NOTICE = 3;

    public final int kind;
    public final String text;
    public final JSONObject response;   // sirf BOT ke liye: backend ka poora jawab

    public boolean sourcesExpanded = false;
    public int feedback = -1;            // -1 = koi nahi, 1 = 👍, 0 = 👎

    private ChatMessage(int kind, String text, JSONObject response) {
        this.kind = kind;
        this.text = text;
        this.response = response;
    }

    public static ChatMessage user(String text) { return new ChatMessage(USER, text, null); }
    public static ChatMessage bot(JSONObject response) { return new ChatMessage(BOT, response.optString("answer"), response); }
    public static ChatMessage loading() { return new ChatMessage(LOADING, "", null); }
    public static ChatMessage notice(String text) { return new ChatMessage(NOTICE, text, null); }
}
