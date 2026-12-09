package com.islamicai.app;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.core.content.ContextCompat;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.Locale;

/** Ek source (ayat / hadith / tafsir) ka card banana — chat, explanation aur bookmarks sab jagah yahi use hota hai. */
public final class SourceViews {

    private SourceViews() { }

    /**
     * @param full  true = poora text (detail screen), false = mukhtasar (chat ke andar)
     */
    public static View create(Context ctx, ViewGroup parent, JSONObject s, boolean full) {
        View v = LayoutInflater.from(ctx).inflate(R.layout.item_source, parent, false);
        String language = Prefs.get(ctx).getLanguage();

        TextView type = v.findViewById(R.id.typeBadge);
        TextView ref = v.findViewById(R.id.refText);
        TextView cited = v.findViewById(R.id.citedBadge);
        TextView chapter = v.findViewById(R.id.chapterText);
        TextView arabic = v.findViewById(R.id.arabicText);
        TextView translation = v.findViewById(R.id.translationText);
        TextView second = v.findViewById(R.id.secondTranslationText);
        TextView relLabel = v.findViewById(R.id.relevanceLabel);
        ProgressBar relBar = v.findViewById(R.id.relevanceBar);
        TextView matched = v.findViewById(R.id.matchedTerms);

        int num = s.optInt("num", 0);
        String typeLabel = s.optString("type_label", s.optString("type", ""));
        type.setText((num > 0 ? "[" + num + "] " : "") + typeLabel.toUpperCase(Locale.ROOT));
        ref.setText(s.optString("ref"));
        cited.setVisibility(s.optBoolean("cited", false) ? View.VISIBLE : View.GONE);

        String chap = s.optString("chapter");
        String grade = s.optString("grade");
        String meta = chap + (grade.isEmpty() ? "" : (chap.isEmpty() ? "" : " • ") + grade);
        setOrHide(chapter, meta);

        // Arabic asal text DATABASE se aata hai, AI se nahi
        setOrHide(arabic, s.optString("arabic"));

        String urdu = s.optString("urdu");
        String english = s.optString("english");
        String main = "English".equals(language) ? firstNonEmpty(english, urdu) : firstNonEmpty(urdu, english);
        String other = main.equals(urdu) ? english : urdu;
        setOrHide(translation, main);
        if (full) {
            setOrHide(second, other);
        } else {
            arabic.setMaxLines(2);
            translation.setMaxLines(4);
            arabic.setEllipsize(android.text.TextUtils.TruncateAt.END);
            translation.setEllipsize(android.text.TextUtils.TruncateAt.END);
        }

        // ----- Explainability: relevance -----
        if (s.has("similarity")) {
            double sim = s.optDouble("similarity", 0);
            double rel = s.optDouble("relevance", 0);
            String label = s.optString("relevance_label", "");
            relLabel.setText(String.format(Locale.US, "Relevance: %s  (%.0f%%, similarity %.3f)", label, rel * 100, sim));
            relBar.setProgress((int) Math.round(rel * 100));
            relBar.setProgressTintList(android.content.res.ColorStateList.valueOf(colorForLabel(ctx, label)));
        } else {
            relLabel.setVisibility(View.GONE);
            relBar.setVisibility(View.GONE);
        }

        JSONArray terms = s.optJSONArray("matched_terms");
        if (terms != null && terms.length() > 0) {
            StringBuilder sb = new StringBuilder("Sawal ke milte alfaaz: ");
            for (int i = 0; i < terms.length(); i++) {
                if (i > 0) sb.append(", ");
                sb.append(terms.optString(i));
            }
            matched.setText(sb.toString());
        } else {
            matched.setVisibility(View.GONE);
        }
        return v;
    }

    public static int colorForLabel(Context ctx, String label) {
        if ("High".equalsIgnoreCase(label)) return ContextCompat.getColor(ctx, R.color.conf_high);
        if ("Medium".equalsIgnoreCase(label)) return ContextCompat.getColor(ctx, R.color.conf_medium);
        return ContextCompat.getColor(ctx, R.color.conf_low);
    }

    private static void setOrHide(TextView tv, String text) {
        if (text == null || text.trim().isEmpty()) {
            tv.setVisibility(View.GONE);
        } else {
            tv.setVisibility(View.VISIBLE);
            tv.setText(text);
        }
    }

    private static String firstNonEmpty(String a, String b) {
        return (a != null && !a.isEmpty()) ? a : (b == null ? "" : b);
    }
}
