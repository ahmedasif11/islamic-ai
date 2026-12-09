package com.islamicai.app;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.button.MaterialButton;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.List;

/** Chat ki list dikhane wala adapter. */
public class ChatAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {

    public interface Listener {
        void onShowExplanation(JSONObject response);
        void onSourceClick(JSONObject source);
        void onFeedback(ChatMessage message, boolean helpful);
    }

    private final List<ChatMessage> items;
    private final Listener listener;

    public ChatAdapter(List<ChatMessage> items, Listener listener) {
        this.items = items;
        this.listener = listener;
    }

    @Override
    public int getItemViewType(int position) { return items.get(position).kind; }

    @Override
    public int getItemCount() { return items.size(); }

    @NonNull
    @Override
    public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        LayoutInflater inf = LayoutInflater.from(parent.getContext());
        switch (viewType) {
            case ChatMessage.USER:
                return new SimpleHolder(inf.inflate(R.layout.item_user_message, parent, false));
            case ChatMessage.BOT:
                return new BotHolder(inf.inflate(R.layout.item_bot_message, parent, false));
            case ChatMessage.LOADING:
                return new SimpleHolder(inf.inflate(R.layout.item_loading, parent, false));
            default:
                return new SimpleHolder(inf.inflate(R.layout.item_notice, parent, false));
        }
    }

    @Override
    public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
        ChatMessage m = items.get(position);
        if (holder instanceof BotHolder) {
            ((BotHolder) holder).bind(m);
        } else if (m.kind != ChatMessage.LOADING) {
            ((SimpleHolder) holder).text.setText(m.text);
        }
    }

    static class SimpleHolder extends RecyclerView.ViewHolder {
        final TextView text;
        SimpleHolder(View v) {
            super(v);
            text = v.findViewById(R.id.text);
        }
    }

    class BotHolder extends RecyclerView.ViewHolder {
        final TextView confidenceChip, answerText, warningText, summaryText, btnUp, btnDown;
        final MaterialButton btnSources, btnExplain;
        final LinearLayout sourcesContainer;

        BotHolder(View v) {
            super(v);
            confidenceChip = v.findViewById(R.id.confidenceChip);
            answerText = v.findViewById(R.id.answerText);
            warningText = v.findViewById(R.id.warningText);
            summaryText = v.findViewById(R.id.summaryText);
            btnUp = v.findViewById(R.id.btnUp);
            btnDown = v.findViewById(R.id.btnDown);
            btnSources = v.findViewById(R.id.btnSources);
            btnExplain = v.findViewById(R.id.btnExplain);
            sourcesContainer = v.findViewById(R.id.sourcesContainer);
        }

        void bind(ChatMessage m) {
            JSONObject r = m.response;
            JSONObject ex = r.optJSONObject("explanation");
            JSONArray sources = r.optJSONArray("sources");
            int nSources = sources == null ? 0 : sources.length();

            answerText.setText(m.text);

            // ----- XAI: confidence chip -----
            if (ex != null && ex.optJSONObject("confidence") != null) {
                JSONObject c = ex.optJSONObject("confidence");
                String label = c.optString("label");
                confidenceChip.setText("Confidence: " + label + " (" + c.optInt("score") + "/100)");
                confidenceChip.getBackground().mutate().setTint(SourceViews.colorForLabel(itemView.getContext(), label));
                confidenceChip.setVisibility(View.VISIBLE);
                summaryText.setText(ex.optString("summary"));
                JSONArray warnings = ex.optJSONArray("warnings");
                if (warnings != null && warnings.length() > 0) {
                    warningText.setText("⚠️ " + warnings.optString(0));
                    warningText.setVisibility(View.VISIBLE);
                } else {
                    warningText.setVisibility(View.GONE);
                }
            } else {
                confidenceChip.setVisibility(View.GONE);
                warningText.setVisibility(View.GONE);
            }

            // ----- Sources (expand / collapse) -----
            btnSources.setText("📖 Sources (" + nSources + ") " + (m.sourcesExpanded ? "▲" : "▼"));
            btnSources.setOnClickListener(v -> {
                m.sourcesExpanded = !m.sourcesExpanded;
                int pos = getBindingAdapterPosition();
                if (pos != RecyclerView.NO_POSITION) notifyItemChanged(pos);
            });
            sourcesContainer.removeAllViews();
            if (m.sourcesExpanded && sources != null) {
                sourcesContainer.setVisibility(View.VISIBLE);
                for (int i = 0; i < sources.length(); i++) {
                    JSONObject s = sources.optJSONObject(i);
                    if (s == null) continue;
                    View card = SourceViews.create(itemView.getContext(), sourcesContainer, s, false);
                    card.setOnClickListener(v -> listener.onSourceClick(s));
                    sourcesContainer.addView(card);
                }
            } else {
                sourcesContainer.setVisibility(View.GONE);
            }

            btnExplain.setOnClickListener(v -> listener.onShowExplanation(r));

            // ----- Feedback -----
            btnUp.setAlpha(m.feedback == 0 ? 0.3f : 1f);
            btnDown.setAlpha(m.feedback == 1 ? 0.3f : 1f);
            btnUp.setOnClickListener(v -> listener.onFeedback(m, true));
            btnDown.setOnClickListener(v -> listener.onFeedback(m, false));
        }
    }
}
