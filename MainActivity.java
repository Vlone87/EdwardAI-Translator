package com.edward.translator;

import android.app.Activity;
import android.os.Bundle;
import android.content.*;
import android.view.View;
import android.widget.*;
import org.json.*;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.*;

public class MainActivity extends Activity {
    private EditText input;
    private TextView result, status;
    private Button translate;
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private static final String PREFS = "edward_settings";
    private static final String KEY = "openai_key";
    private static final String MODEL = "gpt-4o-mini";

    @Override public void onCreate(Bundle saved) {
        super.onCreate(saved);
        setContentView(R.layout.activity_main);
        input = findViewById(R.id.inputText);
        result = findViewById(R.id.resultText);
        status = findViewById(R.id.statusText);
        translate = findViewById(R.id.translateButton);

        translate.setOnClickListener(v -> doTranslate());
        findViewById(R.id.copyButton).setOnClickListener(v -> {
            String text = result.getText().toString();
            if (text.isEmpty()) return;
            android.content.ClipboardManager cm = (android.content.ClipboardManager)getSystemService(CLIPBOARD_SERVICE);
            cm.setPrimaryClip(ClipData.newPlainText("translation", text));
            Toast.makeText(this, "کپی شد", Toast.LENGTH_SHORT).show();
        });
        findViewById(R.id.settingsButton).setOnClickListener(v -> showKeyDialog());
        if (getKey().isEmpty()) status.setText("ابتدا کلید API را از تنظیمات وارد کن.");
    }

    private String getKey() {
        return getSharedPreferences(PREFS, MODE_PRIVATE).getString(KEY, "");
    }

    private void showKeyDialog() {
        EditText field = new EditText(this);
        field.setSingleLine(true);
        field.setHint("کلید API را وارد کن");
        field.setInputType( android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
        field.setText(getKey());
        new android.app.AlertDialog.Builder(this)
            .setTitle("کلید دسترسی هوش مصنوعی")
            .setMessage("کلید API خودت را وارد کن. آن را در چت یا برای دیگران ارسال نکن.")
            .setView(field)
            .setPositiveButton("ذخیره", (d,w) -> {
                getSharedPreferences(PREFS, MODE_PRIVATE).edit().putString(KEY, field.getText().toString().trim()).apply();
                status.setText("کلید ذخیره شد.");
            })
            .setNegativeButton("انصراف", null).show();
    }

    private void doTranslate() {
        String prompt = input.getText().toString().trim();
        if (prompt.isEmpty()) { input.setError("متن را وارد کن"); return; }
        String apiKey = getKey();
        if (apiKey.isEmpty()) { showKeyDialog(); return; }

        translate.setEnabled(false);
        status.setText("در حال ترجمه...");
        result.setText("");
        executor.execute(() -> {
            try {
                JSONObject body = new JSONObject();
                body.put("model", MODEL);
                body.put("temperature", 0.3);
                JSONArray messages = new JSONArray();
                messages.put(new JSONObject().put("role", "system").put("content",
                    "You are Edward, a careful English-Persian translator. Detect the input language and translate to the other language. Explain slang, idioms, context, tone, and ambiguous meanings briefly in Persian. If the phrase is context-dependent, say so and give the most likely meaning. Do not invent context. Format with sections: ترجمه، منظور و کاربرد. Keep the answer concise."));
                messages.put(new JSONObject().put("role", "user").put("content", prompt));
                body.put("messages", messages);

                URL url = new URL("https://api.openai.com/v1/chat/completions");
                HttpURLConnection conn = (HttpURLConnection) url.openConnection();
                conn.setRequestMethod("POST");
                conn.setConnectTimeout(20000);
                conn.setReadTimeout(30000);
                conn.setDoOutput(true);
                conn.setRequestProperty("Authorization", "Bearer " + apiKey);
                conn.setRequestProperty("Content-Type", "application/json; charset=utf-8");
                try (OutputStream os = conn.getOutputStream()) {
                    os.write(body.toString().getBytes(StandardCharsets.UTF_8));
                }
                int code = conn.getResponseCode();
                InputStream stream = code >= 200 && code < 300 ? conn.getInputStream() : conn.getErrorStream();
                String response;
                try (BufferedReader br = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8))) {
                    StringBuilder sb = new StringBuilder(); String line;
                    while ((line = br.readLine()) != null) sb.append(line);
                    response = sb.toString();
                }
                if (code < 200 || code >= 300) {
                    JSONObject err = new JSONObject(response);
                    String message = err.optJSONObject("error") != null ? err.getJSONObject("error").optString("message", "خطای سرویس") : "خطای ارتباط با سرویس";
                    throw new Exception(message);
                }
                JSONObject json = new JSONObject(response);
                String answer = json.getJSONArray("choices").getJSONObject(0).getJSONObject("message").getString("content");
                runOnUiThread(() -> { result.setText(answer); status.setText("ترجمه انجام شد."); translate.setEnabled(true); });
                conn.disconnect();
            } catch (Exception e) {
                String msg = e.getMessage() == null ? "خطای نامشخص" : e.getMessage();
                runOnUiThread(() -> { status.setText("ترجمه انجام نشد: " + msg); translate.setEnabled(true); });
            }
        });
    }

    @Override protected void onDestroy() {
        super.onDestroy();
        executor.shutdownNow();
    }
}
