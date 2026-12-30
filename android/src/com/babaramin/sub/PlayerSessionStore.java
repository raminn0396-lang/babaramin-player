package com.babaramin.sub;

import android.content.Context;
import android.content.res.AssetFileDescriptor;
import android.net.Uri;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * Persists the active movie URI, playback position, generated/translated subtitles,
 * and non-secret player preferences so switching apps never loses the movie.
 * NOTE: Gemini API key is NEVER saved here (RAM only).
 */
public class PlayerSessionStore {
    private static final String FILE_NAME = "player_session_v1.json";

    public static class Data {
        public Uri videoUri;
        public int lastPosMs = 0;
        public String srcLang = "en";
        public String targetLang = "fa";
        public String geminiModel = "gemini-3.5-flash-lite";
        public String workerUrl = MoviePlayerActivity.DEFAULT_WORKER_URL;
        public String translateMode = "offline"; // "offline" (TinyTranslate default!), "server", or "byok"
        public boolean informalTone = true;
        public boolean showDual = false;
        public float subFontSp = 19f;
        public int subBottomDp = 96;
        public List<MoviePlayerActivity.SubItem> items = new ArrayList<>();
    }

    public static void save(Context ctx, Uri videoUri, int lastPosMs,
                            String srcLang, String targetLang, String geminiModel,
                            String workerUrl, String translateMode, boolean showDual, float subFontSp,
                            int subBottomDp, List<MoviePlayerActivity.SubItem> items) {
        try {
            JSONObject root = new JSONObject();
            root.put("videoUri", videoUri != null ? videoUri.toString() : "");
            root.put("lastPosMs", Math.max(0, lastPosMs));
            root.put("srcLang", srcLang != null ? srcLang : "en");
            root.put("targetLang", targetLang != null ? targetLang : "fa");
            root.put("geminiModel", geminiModel != null ? geminiModel : "gemini-3.5-flash-lite");
            root.put("workerUrl", workerUrl != null ? workerUrl : MoviePlayerActivity.DEFAULT_WORKER_URL);
            root.put("playerVer", 2);
            root.put("translateMode", translateMode != null ? translateMode : "offline");
            root.put("showDual", showDual);
            root.put("subFontSp", subFontSp);
            root.put("subBottomDp", subBottomDp);

            JSONArray arr = new JSONArray();
            if (items != null) {
                for (MoviePlayerActivity.SubItem it : items) {
                    JSONObject o = new JSONObject();
                    o.put("s", it.start);
                    o.put("e", it.end);
                    o.put("o", it.orig);
                    o.put("t", it.trans != null ? it.trans : "");
                    arr.put(o);
                }
            }
            root.put("items", arr);

            File tmp = new File(ctx.getFilesDir(), FILE_NAME + ".tmp");
            File dst = new File(ctx.getFilesDir(), FILE_NAME);
            try (FileOutputStream fos = new FileOutputStream(tmp)) {
                fos.write(root.toString().getBytes(StandardCharsets.UTF_8));
            }
            if (dst.exists()) dst.delete();
            tmp.renameTo(dst);
        } catch (Exception ignored) {
        }
    }

    public static Data load(Context ctx) {
        Data d = new Data();
        File f = new File(ctx.getFilesDir(), FILE_NAME);
        if (!f.exists() || f.length() < 4) return d;
        try {
            StringBuilder sb = new StringBuilder();
            try (BufferedReader br = new BufferedReader(
                    new InputStreamReader(new FileInputStream(f), StandardCharsets.UTF_8))) {
                String line;
                while ((line = br.readLine()) != null) sb.append(line);
            }
            JSONObject root = new JSONObject(sb.toString());
            d.srcLang = root.optString("srcLang", "en");
            d.targetLang = root.optString("targetLang", "fa");
            d.geminiModel = root.optString("geminiModel", "gemini-3.5-flash-lite");
            d.workerUrl = root.optString("workerUrl", MoviePlayerActivity.DEFAULT_WORKER_URL);
            if (d.workerUrl == null || d.workerUrl.trim().isEmpty()) {
                d.workerUrl = MoviePlayerActivity.DEFAULT_WORKER_URL;
            }
            int pVer = root.optInt("playerVer", 1);
            d.translateMode = pVer >= 2 ? root.optString("translateMode", "offline") : "offline";
            if (d.translateMode == null || d.translateMode.trim().isEmpty()) d.translateMode = "offline";
            d.informalTone = root.optBoolean("informalTone", true);
            d.showDual = root.optBoolean("showDual", false);
            d.subFontSp = (float) root.optDouble("subFontSp", 19.0);
            d.subBottomDp = root.optInt("subBottomDp", 96);
            d.lastPosMs = Math.max(0, root.optInt("lastPosMs", 0));

            String uriStr = root.optString("videoUri", "");
            if (!uriStr.isEmpty()) {
                Uri u = Uri.parse(uriStr);
                if (isUriReadable(ctx, u)) {
                    d.videoUri = u;
                    JSONArray arr = root.optJSONArray("items");
                    if (arr != null) {
                        for (int i = 0; i < arr.length(); i++) {
                            JSONObject o = arr.getJSONObject(i);
                            MoviePlayerActivity.SubItem it = new MoviePlayerActivity.SubItem(
                                    o.optDouble("s", 0.0),
                                    o.optDouble("e", 0.0),
                                    o.optString("o", ""));
                            it.trans = o.optString("t", "");
                            d.items.add(it);
                        }
                    }
                }
            }
        } catch (Exception ignored) {
        }
        return d;
    }

    private static boolean isUriReadable(Context ctx, Uri uri) {
        if (uri == null) return false;
        String scheme = uri.getScheme();
        if ("http".equalsIgnoreCase(scheme) || "https".equalsIgnoreCase(scheme)) return true;
        try (AssetFileDescriptor afd = ctx.getContentResolver().openAssetFileDescriptor(uri, "r")) {
            return afd != null;
        } catch (Exception e) {
            return false;
        }
    }
}
