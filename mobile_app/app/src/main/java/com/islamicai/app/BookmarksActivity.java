package com.islamicai.app;

import android.os.Bundle;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import org.json.JSONArray;
import org.json.JSONObject;

/** Save ki hui ayaat / ahadith. Lamba dabane (long press) se delete. */
public class BookmarksActivity extends AppCompatActivity {

    private LinearLayout container;
    private View progress;
    private TextView emptyText;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_list);
        if (getSupportActionBar() != null) getSupportActionBar().setDisplayHomeAsUpEnabled(true);
        container = findViewById(R.id.container);
        progress = findViewById(R.id.progress);
        emptyText = findViewById(R.id.emptyText);
    }

    @Override
    protected void onResume() {
        super.onResume();
        load();
    }

    private void load() {
        progress.setVisibility(View.VISIBLE);
        new ApiClient(this).get("/bookmarks/" + Prefs.get(this).getUserId(), new ApiClient.Callback() {
            @Override
            public void onSuccess(JSONObject json) {
                progress.setVisibility(View.GONE);
                container.removeAllViews();
                JSONArray items = json.optJSONArray("items");
                if (items == null || items.length() == 0) {
                    emptyText.setText("Abhi koi bookmark nahi.\nKisi source par tap karke ⭐ Bookmark dabayein.");
                    emptyText.setVisibility(View.VISIBLE);
                    return;
                }
                emptyText.setVisibility(View.GONE);
                TextView hint = new TextView(BookmarksActivity.this);
                hint.setText("Delete karne ke liye card ko dabaye rakhein.");
                container.addView(hint);
                for (int i = 0; i < items.length(); i++) {
                    JSONObject s = items.optJSONObject(i);
                    if (s == null) continue;
                    View card = SourceViews.create(BookmarksActivity.this, container, s, true);
                    card.setOnLongClickListener(v -> {
                        confirmDelete(s);
                        return true;
                    });
                    container.addView(card);
                }
            }

            @Override
            public void onError(String message) {
                progress.setVisibility(View.GONE);
                emptyText.setText(message);
                emptyText.setVisibility(View.VISIBLE);
            }
        });
    }

    private void confirmDelete(JSONObject s) {
        new MaterialAlertDialogBuilder(this)
                .setTitle("Bookmark hatayein?")
                .setMessage(s.optString("ref"))
                .setNegativeButton("Nahi", null)
                .setPositiveButton("Haan", (d, w) ->
                        new ApiClient(this).delete("/bookmarks/" + Prefs.get(this).getUserId() + "/" + s.optString("id"),
                                new ApiClient.Callback() {
                                    @Override public void onSuccess(JSONObject json) { load(); }
                                    @Override public void onError(String message) {
                                        Toast.makeText(BookmarksActivity.this, message, Toast.LENGTH_LONG).show();
                                    }
                                }))
                .show();
    }

    @Override
    public boolean onSupportNavigateUp() {
        finish();
        return true;
    }
}
