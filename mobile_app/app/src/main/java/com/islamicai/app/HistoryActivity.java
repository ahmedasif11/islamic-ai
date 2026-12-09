package com.islamicai.app;

import android.content.Intent;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import org.json.JSONArray;
import org.json.JSONObject;

/** Purane sawal-jawab. Tap karne par us jawab ki poori explanation khulti hai. */
public class HistoryActivity extends AppCompatActivity {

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
        load();
    }

    private void load() {
        progress.setVisibility(View.VISIBLE);
        new ApiClient(this).get("/history/" + Prefs.get(this).getUserId(), new ApiClient.Callback() {
            @Override
            public void onSuccess(JSONObject json) {
                progress.setVisibility(View.GONE);
                container.removeAllViews();
                JSONArray items = json.optJSONArray("items");
                if (items == null || items.length() == 0) {
                    emptyText.setText("Abhi koi history nahi.");
                    emptyText.setVisibility(View.VISIBLE);
                    return;
                }
                emptyText.setVisibility(View.GONE);
                LayoutInflater inf = LayoutInflater.from(HistoryActivity.this);
                for (int i = 0; i < items.length(); i++) {
                    JSONObject h = items.optJSONObject(i);
                    if (h == null) continue;
                    View card = inf.inflate(R.layout.item_history, container, false);
                    ((TextView) card.findViewById(R.id.questionText)).setText(h.optString("question"));
                    ((TextView) card.findViewById(R.id.answerText)).setText(h.optString("answer"));
                    String fb = h.isNull("helpful") ? "" : (h.optInt("helpful") == 1 ? "  •  👍" : "  •  👎");
                    ((TextView) card.findViewById(R.id.metaText)).setText(
                            h.optString("created_at") + "  •  Confidence " + h.optInt("confidence") + "/100" + fb);
                    JSONObject resp = h.optJSONObject("response");
                    card.setOnClickListener(v -> {
                        if (resp == null) return;
                        Intent in = new Intent(HistoryActivity.this, ExplanationActivity.class);
                        in.putExtra(ExplanationActivity.EXTRA_RESPONSE, resp.toString());
                        startActivity(in);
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

    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        getMenuInflater().inflate(R.menu.history_menu, menu);
        return true;
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        if (item.getItemId() == R.id.menu_clear) {
            new MaterialAlertDialogBuilder(this)
                    .setTitle("Saari history mita dein?")
                    .setNegativeButton("Nahi", null)
                    .setPositiveButton("Haan", (d, w) ->
                            new ApiClient(this).delete("/history/" + Prefs.get(this).getUserId(), new ApiClient.Callback() {
                                @Override public void onSuccess(JSONObject json) { load(); }
                                @Override public void onError(String message) {
                                    Toast.makeText(HistoryActivity.this, message, Toast.LENGTH_LONG).show();
                                }
                            }))
                    .show();
            return true;
        }
        return super.onOptionsItemSelected(item);
    }

    @Override
    public boolean onSupportNavigateUp() {
        finish();
        return true;
    }
}
