package com.babaramin.sub;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Lightweight zero-dependency cinema subtitle translator.
 * Supports:
 * 1) Direct Gemini API (gemini-3.5-flash-lite + thinkingConfig: { thinkingLevel: "MINIMAL" })
 * 2) Secure Cloudflare Worker proxy (POST <workerUrl>/translate with device_id)
 */
public class GeminiTranslator {
    private static final Pattern LINE_RE = Pattern.compile("^\\s*(\\d+)\\s*\\|\\s*(.+?)\\s*$");

    public static String langDisplayPrompt(String code) {
        switch (code) {
            case "fa": return "natural conversational Persian (Farsi, informal cinema subtitles)";
            case "ar": return "natural conversational Arabic cinema subtitles";
            case "tr": return "natural conversational Turkish cinema subtitles";
            case "es": return "natural conversational Spanish cinema subtitles";
            case "ru": return "natural conversational Russian cinema subtitles";
            case "fr": return "natural conversational French cinema subtitles";
            case "de": return "natural conversational German cinema subtitles";
            case "en": return "natural English cinema subtitles";
            default: return "natural conversational " + code + " cinema subtitles";
        }
    }

    public static class WorkerQuota {
        public int remainingLines = -1;
        public int remainingMinutes = -1;
        public String mode = "trial";
    }

    public static WorkerQuota fetchWorkerQuota(String workerUrl, String deviceId) throws Exception {
        String base = workerUrl.trim();
        while (base.endsWith("/")) base = base.substring(0, base.length() - 1);
        String endpoint = base + "/status?device_id=" + java.net.URLEncoder.encode(deviceId, "UTF-8");
        HttpURLConnection conn = (HttpURLConnection) new URL(endpoint).openConnection();
        conn.setRequestMethod("GET");
        conn.setConnectTimeout(10000);
        conn.setReadTimeout(10000);
        int code = conn.getResponseCode();
        InputStream is = (code >= 200 && code < 300) ? conn.getInputStream() : conn.getErrorStream();
        StringBuilder sb = new StringBuilder();
        if (is != null) {
            try (BufferedReader br = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8))) {
                String line;
                while ((line = br.readLine()) != null) sb.append(line);
            }
        }
        conn.disconnect();
        if (code < 200 || code >= 300) throw new RuntimeException("Status HTTP " + code);
        JSONObject resp = new JSONObject(sb.toString());
        WorkerQuota q = new WorkerQuota();
        q.remainingLines = resp.optInt("remaining_lines", -1);
        q.remainingMinutes = resp.optInt("remaining_minutes_est", -1);
        q.mode = resp.optString("mode", "trial");
        return q;
    }

    public static class RedeemResult {
        public boolean ok = false;
        public String message = "";
        public int addedMinutes = 0;
        public int remainingMinutes = -1;
        public int remainingLines = -1;
    }

    public static RedeemResult redeemCode(String workerUrl, String deviceId, String codeStr) throws Exception {
        String base = workerUrl.trim();
        while (base.endsWith("/")) base = base.substring(0, base.length() - 1);
        String endpoint = base + "/redeem";

        JSONObject body = new JSONObject();
        body.put("device_id", deviceId);
        body.put("code", codeStr.trim());

        HttpURLConnection conn = (HttpURLConnection) new URL(endpoint).openConnection();
        conn.setRequestMethod("POST");
        conn.setConnectTimeout(15000);
        conn.setReadTimeout(15000);
        conn.setDoOutput(true);
        conn.setRequestProperty("Content-Type", "application/json; charset=UTF-8");

        try (OutputStream os = conn.getOutputStream()) {
            os.write(body.toString().getBytes(StandardCharsets.UTF_8));
        }

        int http = conn.getResponseCode();
        InputStream is = (http >= 200 && http < 300) ? conn.getInputStream() : conn.getErrorStream();
        StringBuilder sb = new StringBuilder();
        if (is != null) {
            try (BufferedReader br = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8))) {
                String line;
                while ((line = br.readLine()) != null) sb.append(line);
            }
        }
        conn.disconnect();

        JSONObject resp = new JSONObject(sb.toString());
        RedeemResult r = new RedeemResult();
        r.ok = (http >= 200 && http < 300) && resp.optBoolean("ok", false);
        if (r.ok) {
            r.addedMinutes = resp.optInt("added_minutes_est", 0);
            r.remainingMinutes = resp.optInt("remaining_minutes_est", -1);
            r.remainingLines = resp.optInt("remaining_lines", -1);
            r.message = resp.optString("label", "بسته شارژ") + " فعال شد (+حدود " + r.addedMinutes + " دقیقه) ✓";
        } else {
            r.message = resp.optString("error", "خطا در اعمال کد شارژ (" + http + ")");
        }
        return r;
    }

    public static List<String> translateViaWorker(List<String> origLines, String targetLang,
                                                  String workerUrl, String deviceId) throws Exception {
        List<String> fallback = new ArrayList<>(origLines);
        if (origLines.isEmpty() || workerUrl == null || workerUrl.trim().isEmpty()) {
            return fallback;
        }
        String base = workerUrl.trim();
        while (base.endsWith("/")) base = base.substring(0, base.length() - 1);
        String endpoint = base.endsWith("/translate") ? base : (base + "/translate");

        JSONArray arr = new JSONArray();
        for (String ln : origLines) arr.put(ln);
        JSONObject body = new JSONObject();
        body.put("lines", arr);
        body.put("target_lang", targetLang);
        body.put("device_id", deviceId);

        HttpURLConnection conn = (HttpURLConnection) new URL(endpoint).openConnection();
        conn.setRequestMethod("POST");
        conn.setConnectTimeout(15000);
        conn.setReadTimeout(45000);
        conn.setDoOutput(true);
        conn.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
        conn.setRequestProperty("X-Device-Id", deviceId);

        byte[] payload = body.toString().getBytes(StandardCharsets.UTF_8);
        try (OutputStream os = conn.getOutputStream()) {
            os.write(payload);
        }

        int code = conn.getResponseCode();
        InputStream is = (code >= 200 && code < 300) ? conn.getInputStream() : conn.getErrorStream();
        StringBuilder sb = new StringBuilder();
        if (is != null) {
            try (BufferedReader br = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8))) {
                String line;
                while ((line = br.readLine()) != null) sb.append(line).append('\n');
            }
        }
        conn.disconnect();

        if (code == 402) {
            throw new RuntimeException("سهمیه تست رایگان تمام شده است (402)");
        }
        if (code < 200 || code >= 300) {
            throw new RuntimeException("Worker HTTP " + code + ": " + sb.toString().substring(0, Math.min(180, sb.length())));
        }

        JSONObject resp = new JSONObject(sb.toString());
        JSONArray trArr = resp.getJSONArray("translated");
        List<String> out = new ArrayList<>(origLines.size());
        for (int i = 0; i < origLines.size(); i++) {
            String t = i < trArr.length() ? trArr.optString(i, origLines.get(i)) : origLines.get(i);
            out.add(t != null && !t.isEmpty() ? t : origLines.get(i));
        }
        return out;
    }

    public static List<String> translateLines(List<String> origLines, String targetLang,
                                              String apiKey, String model) throws Exception {
        List<String> fallback = new ArrayList<>(origLines);
        if (origLines.isEmpty() || apiKey == null || apiKey.trim().isEmpty()) {
            return fallback;
        }
        StringBuilder numbered = new StringBuilder();
        for (int i = 0; i < origLines.size(); i++) {
            numbered.append(i + 1).append("| ").append(origLines.get(i)).append('\n');
        }
        String prompt = "Translate these movie subtitle lines into " + langDisplayPrompt(targetLang) + ".\n"
                + "Rules:\n"
                + "- Preserve EXACT line numbering (1| ..., 2| ...).\n"
                + "- Keep each line concise, natural, and idiomatic for movie viewers (use context across lines).\n"
                + "- Do NOT add explanations, notes, or extra lines.\n\n"
                + numbered;

        JSONObject thinking = new JSONObject();
        thinking.put("thinkingLevel", "MINIMAL");
        JSONObject genCfg = new JSONObject();
        genCfg.put("thinkingConfig", thinking);

        JSONObject part = new JSONObject();
        part.put("text", prompt);
        JSONObject content = new JSONObject();
        content.put("parts", new JSONArray().put(part));

        JSONObject body = new JSONObject();
        body.put("contents", new JSONArray().put(content));
        body.put("generationConfig", genCfg);

        String urlStr = "https://generativelanguage.googleapis.com/v1beta/models/"
                + model + ":generateContent?key=" + apiKey.trim();
        HttpURLConnection conn = (HttpURLConnection) new URL(urlStr).openConnection();
        conn.setRequestMethod("POST");
        conn.setConnectTimeout(15000);
        conn.setReadTimeout(45000);
        conn.setDoOutput(true);
        conn.setRequestProperty("Content-Type", "application/json; charset=UTF-8");

        byte[] payload = body.toString().getBytes(StandardCharsets.UTF_8);
        try (OutputStream os = conn.getOutputStream()) {
            os.write(payload);
        }

        int code = conn.getResponseCode();
        InputStream is = (code >= 200 && code < 300) ? conn.getInputStream() : conn.getErrorStream();
        StringBuilder sb = new StringBuilder();
        if (is != null) {
            try (BufferedReader br = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8))) {
                String line;
                while ((line = br.readLine()) != null) sb.append(line).append('\n');
            }
        }
        conn.disconnect();

        if (code < 200 || code >= 300) {
            throw new RuntimeException("Gemini HTTP " + code + ": " + sb.toString().substring(0, Math.min(200, sb.length())));
        }

        JSONObject resp = new JSONObject(sb.toString());
        String text = resp.getJSONArray("candidates")
                .getJSONObject(0)
                .getJSONObject("content")
                .getJSONArray("parts")
                .getJSONObject(0)
                .getString("text");

        Map<Integer, String> mapped = new HashMap<>();
        for (String row : text.split("\\r?\\n")) {
            Matcher m = LINE_RE.matcher(row);
            if (m.matches()) {
                mapped.put(Integer.parseInt(m.group(1)), m.group(2).trim());
            }
        }
        List<String> out = new ArrayList<>(origLines.size());
        for (int i = 0; i < origLines.size(); i++) {
            String tr = mapped.get(i + 1);
            out.add(tr != null && !tr.isEmpty() ? tr : origLines.get(i));
        }
        return out;
    }
}
