package dev.purecart;

import android.app.Activity;
import android.content.*;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.provider.MediaStore;
import android.text.*;
import android.view.*;
import android.widget.*;
import androidx.core.content.FileProvider;
import androidx.core.view.*;
import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.text.TextRecognition;
import com.google.mlkit.vision.text.latin.TextRecognizerOptions;
import org.json.*;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.UUID;

public class MainActivity extends Activity {
    private LinearLayout column;
    private EditText avoid, label;
    private TextView result;
    private Button camera, check;
    private SharedPreferences prefs;
    private File photo;
    private static final int GREEN = 0xff126449, INK = 0xff18382f;

    private int dp(int n) { return Math.round(n * getResources().getDisplayMetrics().density); }

    private <T extends TextView> T add(T view, String text, int size, int gap) {
        view.setText(text);
        view.setTextSize(size);
        view.setTextColor(INK);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.topMargin = dp(gap);
        column.addView(view, params);
        return view;
    }

    private void style(TextView v, int fill, int ink) {
        GradientDrawable shape = new GradientDrawable();
        shape.setCornerRadius(dp(14));
        shape.setColor(fill);
        v.setBackground(shape);
        v.setTextColor(ink);
        v.setPadding(dp(16), dp(14), dp(16), dp(14));
    }

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        prefs = getSharedPreferences("cart", MODE_PRIVATE);
        if (!prefs.contains("profile"))
            prefs.edit().putString("profile", UUID.randomUUID().toString()).apply();
        photo = new File(getCacheDir(), "labels/scan.jpg");
        ScrollView screen = new ScrollView(this);
        screen.setBackgroundColor(0xfff4f7f3);
        ViewCompat.setOnApplyWindowInsetsListener(screen, (v, insets) -> {
            var bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.ime());
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return insets;
        });
        column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setPadding(dp(22), dp(20), dp(22), dp(32));
        screen.addView(column);
        setContentView(screen);
        add(new TextView(this), "PureCart", 34, 0).setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        add(new TextView(this), "Ingredients to avoid", 16, 24);
        avoid = add(new EditText(this), prefs.getString("avoid", ""), 16, 8);
        avoid.setHint("Milk, peanuts, gluten");
        avoid.setId(101);
        style(avoid, 0xffffffff, INK);
        camera = add(new Button(this), "Scan label", 16, 18);
        style(camera, 0xffd8eee2, GREEN);
        camera.setOnClickListener(v -> capture());
        add(new TextView(this), "Review ingredients", 16, 20);
        label = add(new EditText(this), "", 16, 8);
        label.setId(102);
        label.setHint("Correct the scan or paste ingredients here");
        label.setMinLines(4);
        label.setGravity(Gravity.TOP);
        style(label, 0xffffffff, INK);
        check = add(new Button(this), "Check ingredients", 16, 16);
        style(check, GREEN, 0xffffffff);
        check.setOnClickListener(v -> submit());
        result = add(new TextView(this), "", 18, 12);
        result.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        add(new TextView(this), "Checking sends text and restrictions to the server and AI provider. Always verify the package, especially for allergies.", 14, 10);
        TextWatcher reset = new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            public void onTextChanged(CharSequence s, int start, int before, int count) {}
            public void afterTextChanged(Editable s) { result.setText(""); }
        };
        label.addTextChangedListener(reset);
        avoid.addTextChangedListener(reset);
    }

    private void show(String message, boolean busy) {
        for (View v : new View[]{camera, check, label, avoid}) v.setEnabled(!busy);
        result.setText(message);
    }

    private Uri photoUri() {
        return FileProvider.getUriForFile(this, "dev.purecart.files", photo);
    }

    private void capture() {
        photo.getParentFile().mkdirs();
        photo.delete();
        try {
            startActivityForResult(new Intent(MediaStore.ACTION_IMAGE_CAPTURE)
                .putExtra(MediaStore.EXTRA_OUTPUT, photoUri())
                .addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION | Intent.FLAG_GRANT_READ_URI_PERMISSION), 1);
        } catch (RuntimeException e) {
            show("Camera unavailable. Paste the ingredients instead.", false);
        }
    }

    @Override protected void onActivityResult(int request, int code, Intent data) {
        super.onActivityResult(request, code, data);
        if (code != RESULT_OK) { photo.delete(); return; }
        label.setText("");
        show("Reading label…", true);
        var reader = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS);
        try {
            reader.process(InputImage.fromFilePath(this, photoUri())).addOnCompleteListener(task -> {
                reader.close();
                photo.delete();
                String text = task.isSuccessful() ? task.getResult().getText().trim() : "";
                label.setText(text);
                show(text.isEmpty() ? "Try a clearer photo or type the ingredients." : "", false);
            });
        } catch (Exception e) {
            reader.close();
            photo.delete();
            show("Unable to read photo. Try again.", false);
        }
    }

    private void submit() {
        String raw = avoid.getText().toString();
        JSONArray terms = new JSONArray();
        for (String term : raw.split(",")) if (!term.trim().isEmpty()) terms.put(term.trim());
        String text = label.getText().toString().trim();
        if (terms.length() == 0 || text.length() < 3) {
            show("Enter restrictions and ingredient text first.", false);
            return;
        }
        prefs.edit().putString("avoid", raw).apply();
        show("Checking…", true);
        new Thread(() -> {
            try {
                JSONObject body = new JSONObject().put("profile", prefs.getString("profile", ""))
                    .put("restrictions", terms).put("label", text);
                JSONObject response = post(body);
                JSONArray matches = response.getJSONArray("matches");
                StringBuilder names = new StringBuilder();
                for (int i = 0; i < matches.length(); i++) {
                    if (i > 0) names.append(", ");
                    names.append(matches.getString(i));
                }
                boolean complete = response.getBoolean("complete");
                String message = names.length() > 0 ? "Possible conflict with " + names
                    : complete ? "No conflicts detected." : "";
                String summary = (message + (complete ? "" : " Review incomplete. Check the label manually.")).trim();
                runOnUiThread(() -> show(summary, false));
            } catch (Exception e) {
                runOnUiThread(() -> show("Check failed. Review your input and server connection.", false));
            }
        }).start();
    }

    private JSONObject post(JSONObject body) throws Exception {
        HttpURLConnection conn = (HttpURLConnection) new URL("http://127.0.0.1:3000/scan").openConnection();
        try {
            conn.setConnectTimeout(5000);
            conn.setReadTimeout(25000);
            conn.setDoOutput(true);
            conn.setRequestProperty("Content-Type", "application/json");
            try (OutputStream out = conn.getOutputStream()) {
                out.write(body.toString().getBytes(StandardCharsets.UTF_8));
            }
            try (BufferedReader in = new BufferedReader(new InputStreamReader(conn.getInputStream(), StandardCharsets.UTF_8))) {
                return new JSONObject(in.readLine());
            }
        } finally { conn.disconnect(); }
    }
}
