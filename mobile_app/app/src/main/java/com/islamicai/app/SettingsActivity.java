package com.islamicai.app;

import android.content.Intent;
import android.os.Bundle;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.RadioGroup;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import org.json.JSONException;
import org.json.JSONObject;

import java.util.HashSet;
import java.util.Set;

/** Onboarding (pehli dafa) + Settings: naam, zubaan, level, sources, server address. */
public class SettingsActivity extends AppCompatActivity {

    public static final String EXTRA_FIRST_RUN = "first_run";

    private EditText inputName, inputServer;
    private RadioGroup groupLanguage, groupLevel;
    private CheckBox srcQuran, srcHadith, srcTafsir, srcFiqh;
    private TextView testResult;
    private boolean firstRun;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_settings);
        firstRun = getIntent().getBooleanExtra(EXTRA_FIRST_RUN, false);
        if (getSupportActionBar() != null) {
            getSupportActionBar().setTitle(firstRun ? "Khush aamdeed" : "Settings");
            getSupportActionBar().setDisplayHomeAsUpEnabled(!firstRun);
        }

        inputName = findViewById(R.id.inputName);
        inputServer = findViewById(R.id.inputServer);
        groupLanguage = findViewById(R.id.groupLanguage);
        groupLevel = findViewById(R.id.groupLevel);
        srcQuran = findViewById(R.id.srcQuran);
        srcHadith = findViewById(R.id.srcHadith);
        srcTafsir = findViewById(R.id.srcTafsir);
        srcFiqh = findViewById(R.id.srcFiqh);
        testResult = findViewById(R.id.testResult);

        // purani settings dikhao
        Prefs p = Prefs.get(this);
        inputName.setText(p.getName());
        inputServer.setText(p.getServerUrl());
        groupLanguage.check("English".equals(p.getLanguage()) ? R.id.langEnglish : R.id.langUrdu);
        String level = p.getLevel();
        groupLevel.check("advanced".equals(level) ? R.id.levelAdvanced
                : "intermediate".equals(level) ? R.id.levelIntermediate : R.id.levelBeginner);
        Set<String> src = p.getSources();
        srcQuran.setChecked(src.contains("quran"));
        srcHadith.setChecked(src.contains("hadith"));
        srcTafsir.setChecked(src.contains("tafsir"));
        srcFiqh.setChecked(src.contains("fiqh"));

        findViewById(R.id.btnTest).setOnClickListener(v -> testConnection());
        findViewById(R.id.btnSave).setOnClickListener(v -> save());
    }

    private void testConnection() {
        testResult.setText("Check ho raha hai…");
        new ApiClient(inputServer.getText().toString()).get("/health", new ApiClient.Callback() {
            @Override
            public void onSuccess(JSONObject j) {
                StringBuilder sb = new StringBuilder("✅ Server mil gaya!\n");
                sb.append("Database mein chunks: ").append(j.optInt("documents")).append("\n");
                sb.append(j.optBoolean("ollama") ? "✅ Ollama chal raha hai\n" : "❌ Ollama band hai (Ollama app kholein)\n");
                sb.append(j.optBoolean("model_installed") ? "✅ Model: " : "❌ Model nahi mila: ")
                        .append(j.optString("model"));
                testResult.setText(sb.toString());
            }

            @Override
            public void onError(String message) {
                testResult.setText("❌ " + message);
            }
        });
    }

    private void save() {
        Set<String> sources = new HashSet<>();
        if (srcQuran.isChecked()) sources.add("quran");
        if (srcHadith.isChecked()) sources.add("hadith");
        if (srcTafsir.isChecked()) sources.add("tafsir");
        if (srcFiqh.isChecked()) sources.add("fiqh");
        if (sources.isEmpty()) {
            Toast.makeText(this, "Kam az kam ek source chunein", Toast.LENGTH_SHORT).show();
            return;
        }
        String language = groupLanguage.getCheckedRadioButtonId() == R.id.langEnglish ? "English" : "Urdu";
        int lv = groupLevel.getCheckedRadioButtonId();
        String level = lv == R.id.levelAdvanced ? "advanced" : lv == R.id.levelIntermediate ? "intermediate" : "beginner";

        Prefs p = Prefs.get(this);
        p.save(inputName.getText().toString().trim(), language, level, inputServer.getText().toString(), sources);

        // backend ko bhi batao (agar server band ho to koi baat nahi, chat ke waqt dobara bhej denge)
        try {
            new ApiClient(this).post("/users", p.toUserJson(), new ApiClient.Callback() {
                @Override public void onSuccess(JSONObject json) { }
                @Override public void onError(String message) { }
            });
        } catch (JSONException ignored) { }

        Toast.makeText(this, "Save ho gaya", Toast.LENGTH_SHORT).show();
        if (firstRun) startActivity(new Intent(this, MainActivity.class));
        finish();
    }

    @Override
    public boolean onSupportNavigateUp() {
        finish();
        return true;
    }
}
