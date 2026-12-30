package com.babaramin.sub;

import android.content.Context;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.Arrays;
import java.util.List;
import java.util.zip.GZIPInputStream;

/**
 * Modular on-demand TinyTranslate language pack catalog (Apache-2.0).
 * Core (~24 MB) + en_in + fa_out are pre-bundled in APK for instant offline EN->FA.
 * Any of 25 global languages can be downloaded on demand (~10 MB each) and used 100% offline forever.
 */
public class TranslateCatalog {
    private static final String RAW_BASE = "https://raw.githubusercontent.com/dkaraush/tinytranslate/main/models/";

    public static class Lang {
        public final String code;
        public final String flag;
        public final String nativeName;
        public final String englishName;
        public final boolean rtl;

        public Lang(String code, String flag, String nativeName, String englishName, boolean rtl) {
            this.code = code;
            this.flag = flag;
            this.nativeName = nativeName;
            this.englishName = englishName;
            this.rtl = rtl;
        }

        public String displayLabel() {
            return flag + "  " + nativeName + " (" + englishName + ")";
        }
    }

    public static final List<Lang> ALL = Arrays.asList(
            new Lang("fa", "🇮🇷", "فارسی", "Persian", true),
            new Lang("en", "🇬🇧", "English", "English", false),
            new Lang("ar", "🇸🇦", "العربية", "Arabic", true),
            new Lang("tr", "🇹🇷", "Türkçe", "Turkish", false),
            new Lang("es", "🇪🇸", "Español", "Spanish", false),
            new Lang("fr", "🇫🇷", "Français", "French", false),
            new Lang("de", "🇩🇪", "Deutsch", "German", false),
            new Lang("ru", "🇷🇺", "Русский", "Russian", false),
            new Lang("it", "🇮🇹", "Italiano", "Italian", false),
            new Lang("pt", "🇧🇷", "Português", "Portuguese", false),
            new Lang("zh", "🇨🇳", "中文", "Chinese", false),
            new Lang("ja", "🇯🇵", "日本語", "Japanese", false),
            new Lang("ko", "🇰🇷", "한국어", "Korean", false),
            new Lang("hi", "🇮🇳", "हिन्दी", "Hindi", false),
            new Lang("ur", "🇵🇰", "اردو", "Urdu", true),
            new Lang("az", "🇦🇿", "Azərbaycanca", "Azerbaijani", false),
            new Lang("ku", "☀️", "کوردی", "Kurdish", true),
            new Lang("id", "🇮🇩", "Bahasa Indonesia", "Indonesian", false),
            new Lang("uk", "🇺🇦", "Українська", "Ukrainian", false),
            new Lang("pl", "🇵🇱", "Polski", "Polish", false),
            new Lang("nl", "🇳🇱", "Nederlands", "Dutch", false),
            new Lang("sv", "🇸🇪", "Svenska", "Swedish", false),
            new Lang("vi", "🇻🇳", "Tiếng Việt", "Vietnamese", false),
            new Lang("th", "🇹🇭", "ไทย", "Thai", false),
            new Lang("he", "🇮🇱", "עברית", "Hebrew", true)
    );

    public static Lang find(String code) {
        if (code == null) return ALL.get(0);
        for (Lang l : ALL) {
            if (l.code.equalsIgnoreCase(code.trim())) return l;
        }
        return ALL.get(0);
    }

    public static boolean isRtl(String code) {
        return find(code).rtl;
    }

    public static boolean isBundledSource(String code) {
        return "en".equalsIgnoreCase(code);
    }

    public static boolean isBundledTarget(String code) {
        return "fa".equalsIgnoreCase(code);
    }

    private static File dir(Context ctx) {
        File d = new File(ctx.getFilesDir(), "tt_packs");
        if (!d.exists()) d.mkdirs();
        return d;
    }

    public static File unpackedFile(Context ctx, String name) {
        return new File(dir(ctx), name);
    }

    public static boolean isSourceReady(Context ctx, String code) {
        if (isBundledSource(code)) return true;
        File a = unpackedFile(ctx, code + ".ttpack");
        File b = unpackedFile(ctx, code + "_in.ttpack");
        return a.exists() && a.length() > 10000 && b.exists() && b.length() > 10000;
    }

    public static boolean isTargetReady(Context ctx, String code) {
        if (isBundledTarget(code)) return true;
        File a = unpackedFile(ctx, code + ".ttpack");
        File b = unpackedFile(ctx, code + "_out.ttpack");
        return a.exists() && a.length() > 10000 && b.exists() && b.length() > 10000;
    }

    public interface DownloadListener {
        void onProgress(int percent);
        void onComplete();
        void onError(String message);
    }

    public static void downloadPack(Context ctx, String code, boolean isTarget, DownloadListener listener) {
        new Thread(() -> {
            try {
                String suffix = isTarget ? "_out" : "_in";
                String[] files = new String[]{code + ".ttpack", code + suffix + ".ttpack"};
                for (int idx = 0; idx < files.length; idx++) {
                    String name = files[idx];
                    File out = unpackedFile(ctx, name);
                    if (out.exists() && out.length() > 10000) continue;

                    File gzTmp = new File(dir(ctx), name + ".gz.tmp");
                    String urlStr = RAW_BASE + name + ".gz";
                    HttpURLConnection conn = (HttpURLConnection) new URL(urlStr).openConnection();
                    conn.setInstanceFollowRedirects(true);
                    conn.setConnectTimeout(15000);
                    conn.setReadTimeout(30000);
                    int http = conn.getResponseCode();
                    if (http < 200 || http >= 300) {
                        throw new RuntimeException("HTTP " + http + " for " + name);
                    }
                    long total = conn.getContentLengthLong();
                    long readTotal = 0;
                    try (InputStream is = conn.getInputStream();
                         FileOutputStream fos = new FileOutputStream(gzTmp)) {
                        byte[] buf = new byte[32768];
                        int n;
                        while ((n = is.read(buf)) > 0) {
                            fos.write(buf, 0, n);
                            readTotal += n;
                            if (total > 0 && listener != null) {
                                int partPct = (int) ((readTotal * 100L) / total);
                                int overall = (idx * 50) + (partPct / 2);
                                listener.onProgress(Math.min(98, overall));
                            }
                        }
                    } finally {
                        conn.disconnect();
                    }

                    // Decompress .ttpack.gz -> .ttpack
                    File tmpOut = new File(dir(ctx), name + ".tmp");
                    try (InputStream fis = new FileInputStream(gzTmp);
                         GZIPInputStream gis = new GZIPInputStream(fis);
                         FileOutputStream fos = new FileOutputStream(tmpOut)) {
                        byte[] buf = new byte[65536];
                        int n;
                        while ((n = gis.read(buf)) > 0) fos.write(buf, 0, n);
                    }
                    gzTmp.delete();
                    if (out.exists()) out.delete();
                    tmpOut.renameTo(out);
                }
                if (listener != null) {
                    listener.onProgress(100);
                    listener.onComplete();
                }
            } catch (Exception e) {
                if (listener != null) listener.onError(e.getMessage() != null ? e.getMessage() : "Download failed");
            }
        }).start();
    }

    public static File ensureBundledOrDownloaded(Context ctx, String assetName, String unpackedName) throws Exception {
        File out = unpackedFile(ctx, unpackedName);
        if (out.exists() && out.length() > 10000) return out;
        if (assetName != null) {
            File tmp = new File(dir(ctx), unpackedName + ".tmp");
            try (InputStream is = ctx.getAssets().open(assetName);
                 GZIPInputStream gis = new GZIPInputStream(is);
                 FileOutputStream fos = new FileOutputStream(tmp)) {
                byte[] buf = new byte[65536];
                int n;
                while ((n = gis.read(buf)) > 0) fos.write(buf, 0, n);
            }
            if (out.exists()) out.delete();
            tmp.renameTo(out);
            return out;
        }
        throw new IllegalStateException("Language pack not downloaded: " + unpackedName);
    }
}
