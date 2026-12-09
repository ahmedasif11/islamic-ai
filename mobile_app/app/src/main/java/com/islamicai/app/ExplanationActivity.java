package com.islamicai.app;

import android.graphics.Typeface;
import android.os.Bundle;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.Locale;

/**
 * EXPLAINABLE AI screen: AI ne jawab KYUN diya.
 * Confidence, faithfulness, har jumle ka source, sources ki ranking, aur pipeline ke steps.
 */
public class ExplanationActivity extends AppCompatActivity {

    public static final String EXTRA_RESPONSE = "response";
    private LinearLayout container;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_list);
        if (getSupportActionBar() != null) getSupportActionBar().setDisplayHomeAsUpEnabled(true);
        container = findViewById(R.id.container);
        findViewById(R.id.progress).setVisibility(View.GONE);

        JSONObject r;
        try {
            r = new JSONObject(getIntent().getStringExtra(EXTRA_RESPONSE));
        } catch (JSONException | NullPointerException e) {
            finish();
            return;
        }
        JSONObject ex = r.optJSONObject("explanation");
        if (ex == null) ex = new JSONObject();
        JSONArray sources = r.optJSONArray("sources");
        if (sources == null) sources = new JSONArray();

        // 1. Sawal
        header("❓ Sawal");
        text(r.optString("question"), false);
        String sq = ex.optString("search_query");
        if (!sq.isEmpty() && !sq.equals(r.optString("question"))) {
            small("Search ke liye istemal hua (pichli baat ke saath): " + sq);
        }

        // 2. Confidence
        JSONObject conf = ex.optJSONObject("confidence");
        if (conf != null) {
            header("🎯 Confidence score");
            String label = conf.optString("label");
            TextView big = text(conf.optInt("score") + " / 100  •  " + label, true);
            big.setTextSize(22);
            big.setTextColor(SourceViews.colorForLabel(this, label));
            bar(conf.optInt("score"), SourceViews.colorForLabel(this, label));
            small("Ye score kaise bana:");
            JSONArray reasons = conf.optJSONArray("reasons");
            for (int i = 0; reasons != null && i < reasons.length(); i++) text("• " + reasons.optString(i), false);
        }

        // 3. Warnings
        JSONArray warnings = ex.optJSONArray("warnings");
        if (warnings != null && warnings.length() > 0) {
            header("⚠️ Tanbeeh (warnings)");
            for (int i = 0; i < warnings.length(); i++) {
                TextView w = text(warnings.optString(i), false);
                w.setBackgroundResource(R.drawable.rounded_box);
                w.setPadding(dp(10), dp(8), dp(10), dp(8));
            }
        }

        // 4. Faithfulness + sentence attribution
        JSONObject faith = ex.optJSONObject("faithfulness");
        JSONArray attr = ex.optJSONArray("sentence_attribution");
        header("🧩 Jawab ka har jumla kahan se aaya?");
        if (faith != null) {
            small(String.format(Locale.US, "Faithfulness: %d / %d jumle sources se match karte hain (%.0f%%). "
                            + "Har jumle ko har source se compare kiya gaya (embedding similarity).",
                    faith.optInt("supported"), faith.optInt("total"), faith.optDouble("score") * 100));
        }
        for (int i = 0; attr != null && i < attr.length(); i++) {
            JSONObject a = attr.optJSONObject(i);
            if (a == null) continue;
            boolean ok = a.optBoolean("supported");
            TextView t = text(a.optString("sentence"), false);
            t.setTextDirection(View.TEXT_DIRECTION_FIRST_STRONG);
            t.setBackgroundColor(ContextCompat.getColor(this, ok ? R.color.supported_bg : R.color.unsupported_bg));
            t.setPadding(dp(10), dp(8), dp(10), dp(4));
            int best = a.optInt("best_source");
            TextView meta = small((ok ? "✅ Supported" : "❌ Kisi source se wazeh match nahi")
                    + String.format(Locale.US, " — sab se qareeb source [%d], score %.3f", best, a.optDouble("score"))
                    + " — " + refOf(sources, best));
            meta.setBackgroundColor(ContextCompat.getColor(this, ok ? R.color.supported_bg : R.color.unsupported_bg));
            meta.setPadding(dp(10), 0, dp(10), dp(8));
        }

        // 5. Sources ranking
        header("📚 Dhoonde gaye sources (ranking)");
        small("Sawal ko embedding (numbers) mein badal kar database mein sab se milte-julte texts dhoonde gaye. "
                + "'✓ AI ne use kiya' = jawab mein is ka hawala [n] diya gaya.");
        for (int i = 0; i < sources.length(); i++) {
            JSONObject s = sources.optJSONObject(i);
            if (s == null) continue;
            View card = SourceViews.create(this, container, s, false);
            card.setOnClickListener(v -> MainActivity.showSourceDialog(this, s, null));
            container.addView(card);
        }

        // 6. Pipeline steps
        JSONArray pipeline = ex.optJSONArray("pipeline");
        if (pipeline != null) {
            header("⚙️ Pipeline (AI ne kya kya kiya)");
            for (int i = 0; i < pipeline.length(); i++) {
                JSONObject p = pipeline.optJSONObject(i);
                if (p == null) continue;
                text((i + 1) + ". " + p.optString("step") + "  (" + p.optInt("ms") + " ms)", true);
                small(p.optString("detail"));
            }
        }

        // 7. Personalization
        JSONObject pers = r.optJSONObject("personalization");
        if (pers != null) {
            header("👤 Personalization");
            small("Zubaan: " + pers.optString("language") + "  •  Level: " + pers.optString("level")
                    + "  •  Pichli baatein yaad: " + pers.optInt("history_used")
                    + "\nSources: " + pers.optJSONArray("sources"));
        }

        // 8. Method
        JSONObject method = ex.optJSONObject("method");
        if (method != null) {
            header("🔬 Tareeqa (method)");
            small("Retrieval: " + method.optString("retrieval"));
            small("Generation: " + method.optString("generation"));
            small("Attribution: " + method.optString("attribution"));
        }
    }

    private String refOf(JSONArray sources, int num) {
        for (int i = 0; i < sources.length(); i++) {
            JSONObject s = sources.optJSONObject(i);
            if (s != null && s.optInt("num") == num) return s.optString("ref");
        }
        return "";
    }

    // ---------- chhote helpers ----------
    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density);
    }

    private void header(String s) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(17);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setTextColor(ContextCompat.getColor(this, R.color.green_primary));
        t.setPadding(0, dp(20), 0, dp(6));
        container.addView(t);
    }

    private TextView text(String s, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(15);
        t.setTextColor(ContextCompat.getColor(this, R.color.text_main));
        t.setTextAlignment(View.TEXT_ALIGNMENT_TEXT_START);
        t.setTextIsSelectable(true);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setPadding(0, dp(2), 0, dp(2));
        container.addView(t);
        return t;
    }

    private TextView small(String s) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(13);
        t.setTextColor(ContextCompat.getColor(this, R.color.text_muted));
        t.setPadding(0, dp(2), 0, dp(4));
        container.addView(t);
        return t;
    }

    private void bar(int value, int color) {
        ProgressBar pb = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        pb.setMax(100);
        pb.setProgress(value);
        pb.setProgressTintList(android.content.res.ColorStateList.valueOf(color));
        container.addView(pb, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(10)));
    }

    @Override
    public boolean onSupportNavigateUp() {
        finish();
        return true;
    }
}
