package com.mixxdeck.app;
import android.app.job.*;
import android.content.*;
import org.json.JSONObject;
import java.io.*;
import java.net.*;
public class UpdateCheckService extends JobService {
    @Override public boolean onStartJob(JobParameters params) {
        new Thread(() -> {
            try {
                SharedPreferences prefs = getSharedPreferences("mixxdeck", MODE_PRIVATE);
                String url = prefs.getString("updateManifestUrl", "");
                if (url == null || url.trim().isEmpty())
                    url = "https://raw.githubusercontent.com/jusdef/MixxDeck/main/update-manifest.json";
                HttpURLConnection c = (HttpURLConnection) new URL(url.trim()).openConnection();
                c.setConnectTimeout(8000); c.setReadTimeout(8000);
                StringBuilder sb = new StringBuilder();
                try (BufferedReader r = new BufferedReader(new InputStreamReader(c.getInputStream(), "UTF-8"))) {
                    String line; while ((line = r.readLine()) != null) sb.append(line);
                }
                JSONObject j = new JSONObject(sb.toString());
                int vc = j.optInt("versionCode", 0);
                int own = getPackageManager().getPackageInfo(getPackageName(), 0).versionCode;
                if (vc > own && prefs.getInt("notifiedVersionCode", 0) != vc) {
                    prefs.edit().putInt("notifiedVersionCode", vc)
                        .putInt("updateVersionCode", vc)
                        .putString("updateVersionName", j.optString("versionName", ""))
                        .putString("updateApkUrl", j.optString("apkUrl", ""))
                        .putString("updateNotes", j.optString("notes", "")).apply();
                    UpdateNotifier.notifyUpdate(this, j.optString("versionName", ""), j.optString("notes", ""));
                }
            } catch (Exception ignored) {}
            jobFinished(params, false);
        }).start();
        return true;
    }
    @Override public boolean onStopJob(JobParameters params) { return true; }
}
