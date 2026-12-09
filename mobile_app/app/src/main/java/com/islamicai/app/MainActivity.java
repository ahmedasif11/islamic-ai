package com.islamicai.app;

import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/** Main chat screen. */
public class MainActivity extends AppCompatActivity implements ChatAdapter.Listener {

    private final List<ChatMessage> messages = new ArrayList<>();
    private ChatAdapter adapter;
    private RecyclerView recycler;
    private EditText input;
    private ImageButton btnSend;
    private Prefs prefs;
    private boolean waiting = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        prefs = Prefs.get(this);

        // Pehli dafa app khuli? Pehle settings (onboarding) dikhao
        if (!prefs.isSetupDone()) {
            Intent i = new Intent(this, SettingsActivity.class);
            i.putExtra(SettingsActivity.EXTRA_FIRST_RUN, true);
            startActivity(i);
            finish();
            return;
        }

        setContentView(R.layout.activity_main);
        recycler = findViewById(R.id.recycler);
        input = findViewById(R.id.inputQuestion);
        btnSend = findViewById(R.id.btnSend);

        LinearLayoutManager lm = new LinearLayoutManager(this);
        lm.setStackFromEnd(true);
        recycler.setLayoutManager(lm);
        adapter = new ChatAdapter(messages, this);
        recycler.setAdapter(adapter);

        btnSend.setOnClickListener(v -> sendQuestion());
        startNewChat();
        syncProfile();
    }

    private void startNewChat() {
        messages.clear();
        String name = prefs.getName();
        messages.add(ChatMessage.notice("Assalam o Alaikum" + (name.isEmpty() ? "" : " " + name) + "! 🌙\n"
                + "Quran, Hadith ya Tafsir ke baare mein sawal poochhein.\n\n" + getString(R.string.disclaimer)));
        adapter.notifyDataSetChanged();
    }

    /** User ki settings backend ko bhejna (personalization). Error ho to khamoshi se chhor do. */
    private void syncProfile() {
        try {
            new ApiClient(this).post("/users", prefs.toUserJson(), new ApiClient.Callback() {
                @Override public void onSuccess(JSONObject json) { }
                @Override public void onError(String message) { }
            });
        } catch (JSONException ignored) { }
    }

    private void sendQuestion() {
        String q = input.getText().toString().trim();
        if (q.isEmpty() || waiting) return;
        input.setText("");
        addMessage(ChatMessage.user(q));
        final ChatMessage loading = ChatMessage.loading();
        addMessage(loading);
        setWaiting(true);

        JSONObject body = new JSONObject();
        try {
            body.put("user_id", prefs.getUserId());
            body.put("question", q);
            body.put("language", prefs.getLanguage());
            body.put("level", prefs.getLevel());
        } catch (JSONException ignored) { }

        new ApiClient(this).post("/ask", body, new ApiClient.Callback() {
            @Override
            public void onSuccess(JSONObject json) {
                removeMessage(loading);
                addMessage(ChatMessage.bot(json));
                setWaiting(false);
            }

            @Override
            public void onError(String message) {
                removeMessage(loading);
                addMessage(ChatMessage.notice("❌ " + message));
                setWaiting(false);
            }
        });
    }

    private void setWaiting(boolean w) {
        waiting = w;
        btnSend.setEnabled(!w);
        btnSend.setAlpha(w ? 0.4f : 1f);
    }

    private void addMessage(ChatMessage m) {
        messages.add(m);
        adapter.notifyItemInserted(messages.size() - 1);
        recycler.scrollToPosition(messages.size() - 1);
    }

    private void removeMessage(ChatMessage m) {
        int i = messages.indexOf(m);
        if (i >= 0) {
            messages.remove(i);
            adapter.notifyItemRemoved(i);
        }
    }

    // ---------------- ChatAdapter.Listener ----------------

    @Override
    public void onShowExplanation(JSONObject response) {
        Intent i = new Intent(this, ExplanationActivity.class);
        i.putExtra(ExplanationActivity.EXTRA_RESPONSE, response.toString());
        startActivity(i);
    }

    @Override
    public void onSourceClick(JSONObject source) {
        showSourceDialog(this, source, null);
    }

    @Override
    public void onFeedback(ChatMessage m, boolean helpful) {
        int chatId = m.response.optInt("chat_id", -1);
        if (chatId < 0) return;
        m.feedback = helpful ? 1 : 0;
        int pos = messages.indexOf(m);
        if (pos >= 0) adapter.notifyItemChanged(pos);
        JSONObject body = new JSONObject();
        try {
            body.put("chat_id", chatId);
            body.put("helpful", helpful);
        } catch (JSONException ignored) { }
        new ApiClient(this).post("/feedback", body, new ApiClient.Callback() {
            @Override public void onSuccess(JSONObject json) {
                Toast.makeText(MainActivity.this, "Shukriya! Feedback save ho gaya", Toast.LENGTH_SHORT).show();
            }
            @Override public void onError(String message) {
                Toast.makeText(MainActivity.this, message, Toast.LENGTH_LONG).show();
            }
        });
    }

    /** Source ki poori tafseel + bookmark button. Doosri screens bhi isay use karti hain. */
    public static void showSourceDialog(AppCompatActivity act, JSONObject source, String extraNote) {
        ScrollView scroll = new ScrollView(act);
        LinearLayout box = new LinearLayout(act);
        box.setOrientation(LinearLayout.VERTICAL);
        int pad = (int) (16 * act.getResources().getDisplayMetrics().density);
        box.setPadding(pad, pad / 2, pad, 0);
        if (extraNote != null && !extraNote.isEmpty()) {
            TextView note = new TextView(act);
            note.setText(extraNote);
            note.setTextSize(13);
            box.addView(note);
        }
        box.addView(SourceViews.create(act, box, source, true));
        scroll.addView(box);

        MaterialAlertDialogBuilder b = new MaterialAlertDialogBuilder(act)
                .setTitle(source.optString("ref"))
                .setView(scroll)
                .setNegativeButton("Band karein", null)
                .setPositiveButton("⭐ Bookmark", (d, w) -> {
                    JSONObject body = new JSONObject();
                    try {
                        body.put("user_id", Prefs.get(act).getUserId());
                        body.put("source", source);
                    } catch (JSONException ignored) { }
                    new ApiClient(act).post("/bookmarks", body, new ApiClient.Callback() {
                        @Override public void onSuccess(JSONObject json) {
                            Toast.makeText(act, "Bookmark save ho gaya", Toast.LENGTH_SHORT).show();
                        }
                        @Override public void onError(String message) {
                            Toast.makeText(act, message, Toast.LENGTH_LONG).show();
                        }
                    });
                });
        String url = source.optString("url");
        if (!url.isEmpty()) {
            b.setNeutralButton("Online dekhein", (d, w) ->
                    act.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url))));
        }
        b.show();
    }

    private void showDailyHadith() {
        Toast.makeText(this, "Aapke liye hadith dhoond raha hoon…", Toast.LENGTH_SHORT).show();
        new ApiClient(this).get("/daily/" + prefs.getUserId(), new ApiClient.Callback() {
            @Override public void onSuccess(JSONObject json) {
                JSONObject src = json.optJSONObject("source");
                if (src == null) return;
                String note = "💡 Kyun ye hadith? " + json.optString("reason") + "\n" + json.optString("explanation");
                showSourceDialog(MainActivity.this, src, note);
            }
            @Override public void onError(String message) {
                Toast.makeText(MainActivity.this, message, Toast.LENGTH_LONG).show();
            }
        });
    }

    // ---------------- Menu ----------------

    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        getMenuInflater().inflate(R.menu.main_menu, menu);
        return true;
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        int id = item.getItemId();
        if (id == R.id.menu_daily) {
            showDailyHadith();
        } else if (id == R.id.menu_bookmarks) {
            startActivity(new Intent(this, BookmarksActivity.class));
        } else if (id == R.id.menu_history) {
            startActivity(new Intent(this, HistoryActivity.class));
        } else if (id == R.id.menu_new_chat) {
            startNewChat();
        } else if (id == R.id.menu_settings) {
            startActivity(new Intent(this, SettingsActivity.class));
        } else {
            return super.onOptionsItemSelected(item);
        }
        return true;
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (adapter != null) adapter.notifyDataSetChanged(); // settings badli hon to dobara dikhao
    }
}
