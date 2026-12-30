package com.babaramin.sub;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ContentUris;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.media.AudioManager;
import android.media.MediaMetadataRetriever;
import android.media.MediaPlayer;
import android.media.PlaybackParams;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.text.InputType;
import android.text.TextUtils;
import android.util.LruCache;
import android.util.Size;
import android.util.TypedValue;
import android.view.GestureDetector;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.view.WindowManager;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;
import android.widget.VideoView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.GZIPInputStream;

/**
 * BabaRamin Player v3.1 — MX Player Edition
 * - Clean White/Light Folder Browser Home (auto-scans all video folders on phone!)
 * - Authentic MX Player circular translucent floating action buttons + clean bottom bar
 * - Prominent "ذخیره MP4" export pill
 * - Adjustable Subtitle Height (default lifted cleanly above timeline!) + live ↕ control
 * - Playback speed (0.75x / 1X / 1.25x / 1.5x), Swipe Brightness/Volume, Double-tap ±5s, Lock, Rotate
 * - 100% Offline TinyASR + TinyTranslate (25 downloadable languages) + Online Stream URL
 */
public class MoviePlayerActivity extends Activity {
    public static final String DEFAULT_WORKER_URL = "";
    private static final int REQ_VIDEO = 101;
    private static final int REQ_SRT = 102;
    private static final int REQ_PERM_VIDEO = 201;

    private static final int C_MX_BLUE = Color.parseColor("#2196F3");
    private static final int C_MX_GREEN = Color.parseColor("#10B981");
    private static final int C_CORAL = Color.parseColor("#EF4444");
    private static final int C_LIGHT_BG = Color.parseColor("#FFFFFF");
    private static final int C_LIGHT_SURFACE = Color.parseColor("#F4F6F9");
    private static final int C_LIGHT_BORDER = Color.parseColor("#E2E8F0");
    private static final int C_LIGHT_TEXT = Color.parseColor("#0F172A");
    private static final int C_LIGHT_MUTED = Color.parseColor("#64748B");

    static class SubItem {
        final double start;
        final double end;
        final String orig;
        volatile String trans = "";

        SubItem(double s, double e, String o) {
            this.start = s;
            this.end = e;
            this.orig = o;
        }
    }

    static class VideoEntry {
        final long id;
        final Uri uri;
        final String title;
        final String folder;
        final long durationMs;
        final long sizeBytes;
        final long dateModifiedSec;

        VideoEntry(long id, Uri uri, String title, String folder, long durationMs, long sizeBytes, long dateModifiedSec) {
            this.id = id;
            this.uri = uri;
            this.title = title;
            this.folder = folder;
            this.durationMs = durationMs;
            this.sizeBytes = sizeBytes;
            this.dateModifiedSec = dateModifiedSec;
        }
    }

    private final LruCache<Long, Bitmap> thumbCache = new LruCache<>(60);
    private final ExecutorService thumbPool = Executors.newFixedThreadPool(3);

    private final List<SubItem> subItems = Collections.synchronizedList(new ArrayList<>());
    private final Handler handler = new Handler(Looper.getMainLooper());
    private AudioManager audioManager;

    private Typeface uiBold;
    private Typeface uiReg;

    // Root container switching between White Folder Browser & Full-Screen MX Player
    private FrameLayout rootContainer;
    private FrameLayout folderHomeScreen;
    private LinearLayout folderListContainer;
    private TextView folderHeaderTitle, folderBackBtn, folderSectionLabel;
    private String openedFolderName = null;
    private String lastPlayedFolderName = null;
    private final Map<String, List<VideoEntry>> foldersMap = new LinkedHashMap<>();

    // Full-Screen MX Player Views
    private FrameLayout playerStage;
    private VideoView videoView;
    private MediaPlayer activeMediaPlayer;
    private LinearLayout subWrap, hudOverlay, topBar, mxCircleRow, bottomBar;
    private LinearLayout countdownOverlay, progressPill;
    private TextView videoTitleTv, subTransTv, subOrigTv, timeCurTv, timeTotTv, playBtn;
    private TextView countdownNumTv, countdownSubTv, countdownSkipBtn;
    private TextView progStageTv, progPctTv, progCancelBtn;
    private TextView langCircleBtn, speedCircleBtn, ccCircleBtn, unlockFloatBtn, gestureHudTv;
    private FrameLayout progTrack;
    private View progFill;
    private SeekBar seekBar;
    private int currentProgPct = 0;

    // Player State
    private Uri videoUri;
    private String currentVideoTitle = "BabaRamin Player";
    private Uri srtUri;
    private volatile String srcLang = "en";
    private volatile String targetLang = "fa";
    private volatile boolean informalTone = true;
    private volatile boolean showDual = false;
    private volatile boolean translatingExtra = false;
    private float subFontSp = 20f;
    private int subBottomDp = 96; // Raised cleanly above bottom bar!
    private float playbackSpeed = 1.0f;
    private boolean hudVisible = true;
    private boolean screenLocked = false;
    private boolean isLandscape = false;
    private boolean fillCrop = false;

    private int videoW = 16;
    private int videoH = 9;

    // Swipe gestures
    private float touchStartX, touchStartY;
    private int swipeMode = 0;
    private float startBrightness = 0.5f;
    private int startVolume = 5;
    private int maxVolume = 15;

    // 5-4-3-2-1 Countdown
    private volatile boolean waitingForFirstChunk = false;
    private volatile boolean firstChunkReady = false;
    private int countdownRemaining = 0;

    private long nativeHandle = 0;
    private long translateHandle = 0;
    private String loadedModelFile = "";
    private String loadedTranslatePair = "";
    private volatile boolean processing = false;
    private volatile boolean exportingMp4 = false;
    private AtomicBoolean cancelFlag = new AtomicBoolean(false);
    private int videoDurationMs = 0;
    private int savedPosMs = 0;
    private boolean userSeeking = false;

    private final Runnable autoHideHud = () -> {
        if (videoUri != null && videoView != null && videoView.isPlaying() && !userSeeking && !screenLocked) {
            setHudVisible(false);
        }
    };

    private final Runnable hideGestureHud = () -> {
        if (gestureHudTv != null) {
            gestureHudTv.animate().alpha(0f).setDuration(220)
                    .withEndAction(() -> gestureHudTv.setVisibility(View.GONE)).start();
        }
    };

    private final Runnable hideUnlockBtn = () -> {
        if (unlockFloatBtn != null && screenLocked) unlockFloatBtn.setVisibility(View.GONE);
    };

    private final Runnable ticker = new Runnable() {
        @Override
        public void run() {
            if (videoView != null && videoUri != null && playerStage.getVisibility() == View.VISIBLE) {
                int posMs = videoView.getCurrentPosition();
                if (posMs > 0) savedPosMs = posMs;
                double t = posMs / 1000.0;
                if (videoDurationMs > 0) {
                    if (!userSeeking) seekBar.setProgress(posMs);
                    timeCurTv.setText(fmtClock(posMs / 1000));
                    timeTotTv.setText(fmtClock(videoDurationMs / 1000));
                }
                SubItem active = null;
                synchronized (subItems) {
                    for (int i = 0; i < subItems.size(); i++) {
                        SubItem it = subItems.get(i);
                        if (t >= it.start - 0.03 && t <= it.end + 0.35) {
                            active = it;
                            break;
                        }
                    }
                }
                if (active != null && !waitingForFirstChunk) {
                    boolean rtl = TranslateCatalog.isRtl(targetLang) || ModelCatalog.isRtlLang(targetLang);
                    subTransTv.setTextDirection(rtl ? View.TEXT_DIRECTION_RTL : View.TEXT_DIRECTION_LTR);
                    subTransTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, subFontSp);
                    String mainTxt = (active.trans != null && !active.trans.isEmpty()) ? active.trans : active.orig;
                    subTransTv.setText(mainTxt);
                    subTransTv.setVisibility(View.VISIBLE);
                    if (showDual && active.trans != null && !active.trans.isEmpty() && !active.trans.equals(active.orig)) {
                        subOrigTv.setText(active.orig);
                        subOrigTv.setVisibility(View.VISIBLE);
                    } else {
                        subOrigTv.setVisibility(View.GONE);
                    }
                } else {
                    subTransTv.setVisibility(View.GONE);
                    subOrigTv.setVisibility(View.GONE);
                }
                playBtn.setText(videoView.isPlaying() ? "❚❚" : "▶");
            }
            handler.postDelayed(this, 80);
        }
    };

    private final Runnable countdownTick = new Runnable() {
        @Override
        public void run() {
            if (!waitingForFirstChunk) return;
            if (countdownRemaining > 1) {
                countdownRemaining--;
                countdownNumTv.setText(String.valueOf(countdownRemaining));
                countdownNumTv.setScaleX(1.2f);
                countdownNumTv.setScaleY(1.2f);
                countdownNumTv.animate().scaleX(1f).scaleY(1f).setDuration(250).start();
                countdownSubTv.setText(firstChunkReady
                        ? "زیرنویس آماده شد • شروع پخش..."
                        : "در حال آماده‌سازی زیرنویس ابتدای فیلم...");
                handler.postDelayed(this, 1000);
            } else {
                countdownRemaining = 0;
                if (firstChunkReady || !processing) {
                    finishCountdownAndStart();
                } else {
                    countdownNumTv.setText("···");
                    countdownSubTv.setText("تکمیل ترجمه لحظات اول...");
                    handler.postDelayed(this, 350);
                }
            }
        }
    };

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        audioManager = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
        if (audioManager != null) maxVolume = Math.max(1, audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC));

        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);

        try {
            uiBold = Typeface.createFromAsset(getAssets(), "fonts/Estedad-Bold.ttf");
            uiReg = Typeface.createFromAsset(getAssets(), "fonts/Estedad-Medium.ttf");
        } catch (Exception e) {
            uiBold = Typeface.DEFAULT_BOLD;
            uiReg = Typeface.DEFAULT;
        }

        PlayerSessionStore.Data restored = PlayerSessionStore.load(this);
        srcLang = restored.srcLang;
        targetLang = restored.targetLang;
        informalTone = restored.informalTone;
        showDual = restored.showDual;
        subFontSp = restored.subFontSp;
        subBottomDp = Math.max(40, Math.min(260, restored.subBottomDp));

        buildUi();

        if (restored.videoUri != null) {
            videoUri = restored.videoUri;
            savedPosMs = restored.lastPosMs;
            subItems.clear();
            subItems.addAll(restored.items);
            showPlayerScreen();
            attachVideo(videoUri, savedPosMs, false);
        } else {
            showFolderBrowserScreen();
        }

        refreshBadges();
        handler.post(ticker);
    }

    @Override
    public void onBackPressed() {
        if (playerStage.getVisibility() == View.VISIBLE) {
            if (videoView != null && videoView.isPlaying()) videoView.pause();
            if (isLandscape) {
                isLandscape = false;
                setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT);
            }
            showFolderBrowserScreen();
        } else if (openedFolderName != null) {
            openedFolderName = null;
            renderFoldersOrVideos();
        } else {
            super.onBackPressed();
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (videoView != null && videoUri != null) {
            int p = videoView.getCurrentPosition();
            if (p > 0) savedPosMs = p;
            if (videoView.isPlaying()) videoView.pause();
        }
        persistSessionAsync();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (videoView != null && videoUri != null && playerStage.getVisibility() == View.VISIBLE && !waitingForFirstChunk) {
            final int target = Math.max(120, savedPosMs);
            handler.postDelayed(() -> {
                if (videoView != null && videoUri != null && !videoView.isPlaying() && !waitingForFirstChunk) {
                    try { videoView.seekTo(target); } catch (Exception ignored) {}
                }
            }, 150);
        }
    }

    private void persistSessionAsync() {
        final Uri u = videoUri;
        final int pos = savedPosMs;
        final List<SubItem> copy;
        synchronized (subItems) { copy = new ArrayList<>(subItems); }
        new Thread(() -> PlayerSessionStore.save(
                this, u, pos, srcLang, targetLang, "offline", "", "offline", showDual, subFontSp, subBottomDp, copy)).start();
    }

    private void buildUi() {
        rootContainer = new FrameLayout(this);
        rootContainer.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);

        buildWhiteFolderBrowser();
        buildMxPlayerScreen();

        rootContainer.addView(folderHomeScreen, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        rootContainer.addView(playerStage, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        setContentView(rootContainer);
    }

    // =========================================================================
    // 1. CLEAN WHITE / LIGHT MX-STYLE 3-COLUMN VIDEO FOLDER BROWSER
    // =========================================================================
    private void buildWhiteFolderBrowser() {
        folderHomeScreen = new FrameLayout(this);
        folderHomeScreen.setBackgroundColor(Color.WHITE);

        LinearLayout contentCol = new LinearLayout(this);
        contentCol.setOrientation(LinearLayout.VERTICAL);
        contentCol.setBackgroundColor(Color.WHITE);

        // Clean White Top Header (MX Player style: "ویدیوها" + crisp action icons)
        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setBackgroundColor(Color.WHITE);
        top.setPadding(dp(18), dp(14), dp(14), dp(10));

        folderBackBtn = mkText("→", 21, Color.parseColor("#1E2433"), uiBold);
        folderBackBtn.setPadding(dp(4), dp(4), dp(10), dp(4));
        folderBackBtn.setVisibility(View.GONE);
        folderBackBtn.setOnClickListener(v -> {
            openedFolderName = null;
            renderFoldersOrVideos();
        });
        top.addView(folderBackBtn);

        folderHeaderTitle = mkText("ویدیوها", 20, Color.parseColor("#1E2433"), uiBold);
        folderHeaderTitle.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        top.addView(folderHeaderTitle);

        TextView btnRefreshTop = mkText("↻", 20, Color.parseColor("#334155"), uiBold);
        btnRefreshTop.setGravity(Gravity.CENTER);
        btnRefreshTop.setLayoutParams(new LinearLayout.LayoutParams(dp(40), dp(40)));
        addPressAnim(btnRefreshTop);
        btnRefreshTop.setOnClickListener(v -> {
            ensureVideoPermissionAndScan();
            Toast.makeText(this, "بروزرسانی پوشه‌ها...", Toast.LENGTH_SHORT).show();
        });
        top.addView(btnRefreshTop);

        TextView btnLangTop = mkText("🌐", 18, Color.parseColor("#334155"), uiBold);
        btnLangTop.setGravity(Gravity.CENTER);
        btnLangTop.setLayoutParams(new LinearLayout.LayoutParams(dp(40), dp(40)));
        addPressAnim(btnLangTop);
        btnLangTop.setOnClickListener(v -> showGlobalLanguageDialog());
        top.addView(btnLangTop);
        contentCol.addView(top);

        // MX Player-style Horizontal Rounded Pill Chips Row (Manual Pick, Stream, Languages, Refresh)
        HorizontalScrollView chipScroll = new HorizontalScrollView(this);
        chipScroll.setHorizontalScrollBarEnabled(false);
        chipScroll.setPadding(dp(14), dp(4), dp(14), dp(10));
        chipScroll.setClipToPadding(false);

        LinearLayout chipRow = new LinearLayout(this);
        chipRow.setOrientation(LinearLayout.HORIZONTAL);
        chipRow.setGravity(Gravity.CENTER_VERTICAL);

        chipRow.addView(mkMxHomeChip("📂  انتخاب دستی", true, v -> pickVideo()));
        chipRow.addView(mkMxHomeChip("🌐  لینک آنلاین", false, v -> showStreamUrlDialog()));
        chipRow.addView(mkMxHomeChip("🌍  زبان ترجمه", false, v -> showGlobalLanguageDialog()));
        chipRow.addView(mkMxHomeChip("🔄  بروزرسانی", false, v -> ensureVideoPermissionAndScan()));

        chipScroll.addView(chipRow);
        contentCol.addView(chipScroll);

        // Blue "Folders / پوشه‌ها" Section Label
        folderSectionLabel = mkText("پوشه‌ها", 13.5f, C_MX_BLUE, uiBold);
        folderSectionLabel.setPadding(dp(18), dp(6), dp(18), dp(8));
        contentCol.addView(folderSectionLabel);

        ScrollView sv = new ScrollView(this);
        sv.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        folderListContainer = new LinearLayout(this);
        folderListContainer.setOrientation(LinearLayout.VERTICAL);
        folderListContainer.setPadding(dp(12), dp(4), dp(12), dp(96));
        sv.addView(folderListContainer);
        contentCol.addView(sv);

        folderHomeScreen.addView(contentCol, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // Iconic MX Player Floating Blue Circular Play Button (bottom-right)
        TextView fabPlay = mkText("▶", 22, Color.WHITE, uiBold);
        fabPlay.setGravity(Gravity.CENTER);
        fabPlay.setPadding(dp(3), 0, 0, 0);
        GradientDrawable fabBg = new GradientDrawable();
        fabBg.setShape(GradientDrawable.OVAL);
        fabBg.setColor(C_MX_BLUE);
        fabPlay.setBackground(fabBg);
        fabPlay.setElevation(dp(8));
        addPressAnim(fabPlay);
        FrameLayout.LayoutParams fabLp = new FrameLayout.LayoutParams(dp(58), dp(58), Gravity.BOTTOM | Gravity.RIGHT);
        fabLp.setMargins(dp(20), dp(20), dp(20), dp(22));
        fabPlay.setLayoutParams(fabLp);
        fabPlay.setOnClickListener(v -> {
            if (videoUri != null) {
                showPlayerScreen();
            } else {
                pickVideo();
            }
        });
        folderHomeScreen.addView(fabPlay);
    }

    private TextView mkMxHomeChip(String label, boolean highlight, View.OnClickListener onClick) {
        TextView chip = mkText(label, 12.5f, highlight ? C_MX_BLUE : Color.parseColor("#374151"), uiBold);
        chip.setGravity(Gravity.CENTER);
        chip.setPadding(dp(15), dp(9), dp(15), dp(9));
        chip.setBackground(roundRect(
                highlight ? Color.parseColor("#EFF6FF") : Color.parseColor("#F1F3F6"),
                highlight ? Color.parseColor("#BFDBFE") : 0,
                highlight ? 1 : 0,
                22));
        addPressAnim(chip);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMarginEnd(dp(8));
        chip.setLayoutParams(lp);
        chip.setOnClickListener(onClick);
        return chip;
    }

    /** Custom crisp vector folder icon identical to MX Player's clean light-gray folder. */
    private static class MxFolderIconView extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();
        private final RectF tabRect = new RectF();
        private final RectF bodyRect = new RectF();

        MxFolderIconView(Context ctx) {
            super(ctx);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(Color.parseColor("#E1E5EB"));
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float w = getWidth();
            float h = getHeight();
            if (w <= 0 || h <= 0) return;
            float r = w * 0.10f;
            float tabH = h * 0.22f;
            float tabW = w * 0.44f;

            // Folder top-left tab
            tabRect.set(0, 0, tabW, tabH + r);
            canvas.drawRoundRect(tabRect, r * 0.85f, r * 0.85f, paint);

            // Slanted join from tab to body
            path.reset();
            path.moveTo(tabW - r * 0.5f, 0);
            path.lineTo(tabW + w * 0.10f, tabH);
            path.lineTo(tabW - r, tabH);
            path.close();
            canvas.drawPath(path, paint);

            // Main folder body
            bodyRect.set(0, tabH * 0.72f, w, h);
            canvas.drawRoundRect(bodyRect, r, r, paint);
        }
    }

    private void showFolderBrowserScreen() {
        folderHomeScreen.setVisibility(View.VISIBLE);
        playerStage.setVisibility(View.GONE);
        getWindow().setStatusBarColor(C_LIGHT_BG);
        getWindow().setNavigationBarColor(C_LIGHT_BG);
        if (Build.VERSION.SDK_INT >= 23) {
            getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR);
        }
        ensureVideoPermissionAndScan();
    }

    private void showPlayerScreen() {
        folderHomeScreen.setVisibility(View.GONE);
        playerStage.setVisibility(View.VISIBLE);
        getWindow().setStatusBarColor(Color.BLACK);
        getWindow().setNavigationBarColor(Color.BLACK);
        if (Build.VERSION.SDK_INT >= 23) {
            getWindow().getDecorView().setSystemUiVisibility(0);
        }
        setHudVisible(true);
    }

    private String requiredVideoPerm() {
        return Build.VERSION.SDK_INT >= 33
                ? Manifest.permission.READ_MEDIA_VIDEO
                : Manifest.permission.READ_EXTERNAL_STORAGE;
    }

    private void ensureVideoPermissionAndScan() {
        String perm = requiredVideoPerm();
        if (checkSelfPermission(perm) == PackageManager.PERMISSION_GRANTED) {
            scanDeviceVideoFoldersAsync();
        } else {
            requestPermissions(new String[]{perm}, REQ_PERM_VIDEO);
            renderPermissionPrompt();
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQ_PERM_VIDEO) {
            if (grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                scanDeviceVideoFoldersAsync();
            } else {
                renderPermissionPrompt();
            }
        }
    }

    private void renderPermissionPrompt() {
        folderListContainer.removeAllViews();
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setGravity(Gravity.CENTER);
        card.setBackground(roundRect(C_LIGHT_SURFACE, C_LIGHT_BORDER, 1, 16));
        card.setPadding(dp(20), dp(28), dp(20), dp(28));

        card.addView(mkText("📁 نمایش خودکار فولدرهای ویدیو", 15, C_LIGHT_TEXT, uiBold));
        TextView sub = mkText("برای دیدن لیست فولدرهای فیلم گوشی (مثل MX Player)، دسترسی ویدیوها را تایید کنید یا از دکمه «انتخاب دستی» بالا استفاده کنید.", 12, C_LIGHT_MUTED, uiReg);
        sub.setGravity(Gravity.CENTER);
        sub.setPadding(0, dp(8), 0, dp(16));
        card.addView(sub);

        TextView allowBtn = mkText("تایید دسترسی و نمایش فولدرها", 13, Color.WHITE, uiBold);
        allowBtn.setGravity(Gravity.CENTER);
        allowBtn.setPadding(dp(20), dp(12), dp(20), dp(12));
        allowBtn.setBackground(roundRect(C_MX_BLUE, 0, 0, 12));
        allowBtn.setOnClickListener(v -> requestPermissions(new String[]{requiredVideoPerm()}, REQ_PERM_VIDEO));
        card.addView(allowBtn);
        folderListContainer.addView(card);
    }

    private void scanDeviceVideoFoldersAsync() {
        new Thread(() -> {
            Map<String, List<VideoEntry>> scanned = new LinkedHashMap<>();
            String[] proj = {
                    MediaStore.Video.Media._ID,
                    MediaStore.Video.Media.DISPLAY_NAME,
                    MediaStore.Video.Media.BUCKET_DISPLAY_NAME,
                    MediaStore.Video.Media.DURATION,
                    MediaStore.Video.Media.SIZE,
                    MediaStore.Video.Media.DATE_MODIFIED
            };
            try (Cursor c = getContentResolver().query(
                    MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                    proj, null, null,
                    MediaStore.Video.Media.DATE_MODIFIED + " DESC")) {
                if (c != null) {
                    int iId = c.getColumnIndexOrThrow(MediaStore.Video.Media._ID);
                    int iName = c.getColumnIndexOrThrow(MediaStore.Video.Media.DISPLAY_NAME);
                    int iBucket = c.getColumnIndexOrThrow(MediaStore.Video.Media.BUCKET_DISPLAY_NAME);
                    int iDur = c.getColumnIndexOrThrow(MediaStore.Video.Media.DURATION);
                    int iSize = c.getColumnIndexOrThrow(MediaStore.Video.Media.SIZE);
                    int iMod = c.getColumnIndexOrThrow(MediaStore.Video.Media.DATE_MODIFIED);
                    while (c.moveToNext()) {
                        long id = c.getLong(iId);
                        String name = c.getString(iName);
                        String bucket = c.getString(iBucket);
                        if (bucket == null || bucket.trim().isEmpty()) bucket = "ویدیوها";
                        long dur = c.getLong(iDur);
                        long sz = c.getLong(iSize);
                        long mod = c.getLong(iMod);
                        Uri uri = ContentUris.withAppendedId(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, id);
                        List<VideoEntry> list = scanned.get(bucket);
                        if (list == null) {
                            list = new ArrayList<>();
                            scanned.put(bucket, list);
                        }
                        list.add(new VideoEntry(id, uri, name != null ? name : "Video", bucket, dur, sz, mod));
                    }
                }
            } catch (Exception ignored) {
            }
            runOnUiThread(() -> {
                foldersMap.clear();
                foldersMap.putAll(scanned);
                renderFoldersOrVideos();
            });
        }).start();
    }

    private void renderFoldersOrVideos() {
        folderListContainer.removeAllViews();

        if (openedFolderName == null) {
            folderBackBtn.setVisibility(View.GONE);
            folderHeaderTitle.setText("ویدیوها");
            folderSectionLabel.setText("پوشه‌ها");
            folderSectionLabel.setVisibility(View.VISIBLE);

            if (foldersMap.isEmpty()) {
                TextView emp = mkText("ویدیویی پیدا نشد — از دکمه «انتخاب دستی» بالا استفاده کنید.", 13, C_LIGHT_MUTED, uiReg);
                emp.setGravity(Gravity.CENTER);
                emp.setPadding(dp(16), dp(36), dp(16), dp(16));
                folderListContainer.addView(emp);
                return;
            }

            // 3-Column MX Player Folder Grid with Gray Vector Folder + Red Count Badge
            List<Map.Entry<String, List<VideoEntry>>> entries = new ArrayList<>(foldersMap.entrySet());
            for (int i = 0; i < entries.size(); i += 3) {
                LinearLayout gridRow = new LinearLayout(this);
                gridRow.setOrientation(LinearLayout.HORIZONTAL);
                gridRow.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
                LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                rowLp.bottomMargin = dp(20);
                gridRow.setLayoutParams(rowLp);

                for (int col = 0; col < 3; col++) {
                    int idx = i + col;
                    if (idx < entries.size()) {
                        final String folder = entries.get(idx).getKey();
                        final int count = entries.get(idx).getValue().size();
                        gridRow.addView(buildMxFolderTile(folder, count));
                    } else {
                        View spacer = new View(this);
                        spacer.setLayoutParams(new LinearLayout.LayoutParams(0, 1, 1f));
                        gridRow.addView(spacer);
                    }
                }
                folderListContainer.addView(gridRow);
            }
        } else {
            folderBackBtn.setVisibility(View.VISIBLE);
            folderHeaderTitle.setText(openedFolderName);
            List<VideoEntry> vids = foldersMap.get(openedFolderName);
            folderSectionLabel.setText(vids != null ? ("ویدیوها  (" + vids.size() + ")") : "ویدیوها");
            folderSectionLabel.setVisibility(View.VISIBLE);

            if (vids == null || vids.isEmpty()) return;

            // 2-Column MX Player Video Thumbnail Grid (16:9 real video preview + duration + NEW badge)
            long nowSec = System.currentTimeMillis() / 1000L;
            for (int i = 0; i < vids.size(); i += 2) {
                LinearLayout gridRow = new LinearLayout(this);
                gridRow.setOrientation(LinearLayout.HORIZONTAL);
                gridRow.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
                LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                rowLp.bottomMargin = dp(16);
                gridRow.setLayoutParams(rowLp);

                for (int col = 0; col < 2; col++) {
                    int idx = i + col;
                    if (idx < vids.size()) {
                        LinearLayout card = buildMxVideoCard(vids.get(idx), nowSec);
                        LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                        if (col == 0) cLp.rightMargin = dp(7);
                        else cLp.leftMargin = dp(7);
                        card.setLayoutParams(cLp);
                        gridRow.addView(card);
                    } else {
                        View spacer = new View(this);
                        LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(0, 1, 1f);
                        sLp.leftMargin = dp(7);
                        spacer.setLayoutParams(sLp);
                        gridRow.addView(spacer);
                    }
                }
                folderListContainer.addView(gridRow);
            }
        }
    }

    private LinearLayout buildMxVideoCard(final VideoEntry v, long nowSec) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        addPressAnim(card);

        // 16:9 Rounded Thumbnail Frame
        final int radiusPx = dp(8);
        FrameLayout thumbBox = new FrameLayout(this);
        int screenW = getResources().getDisplayMetrics().widthPixels;
        int cardW = Math.max(dp(120), (screenW - dp(38)) / 2);
        int thumbH = Math.round(cardW * 9f / 16f);
        thumbBox.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, thumbH));
        thumbBox.setBackgroundColor(Color.parseColor("#E5E7EB"));
        thumbBox.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), radiusPx);
            }
        });
        thumbBox.setClipToOutline(true);

        ImageView iv = new ImageView(this);
        iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
        iv.setLayoutParams(new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        iv.setTag(v.id);
        thumbBox.addView(iv);
        loadVideoThumbAsync(v, iv);

        boolean isCurrent = videoUri != null && videoUri.equals(v.uri);
        boolean isNew = !isCurrent && (nowSec - v.dateModifiedSec) < 7L * 86400L;

        // Pink/Red "NEW" Badge at top-left (exact MX Player look)
        if (isNew) {
            TextView newBadge = mkText("NEW", 9.5f, Color.WHITE, uiBold);
            newBadge.setPadding(dp(6), dp(2), dp(6), dp(2));
            newBadge.setBackground(roundRect(Color.parseColor("#EC3B63"), 0, 0, 4));
            FrameLayout.LayoutParams nLp = new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                    Gravity.TOP | Gravity.LEFT);
            nLp.setMargins(dp(6), dp(6), 0, 0);
            newBadge.setLayoutParams(nLp);
            thumbBox.addView(newBadge);
        }

        // Dark Duration Pill at bottom-right (e.g., 01:05)
        TextView durTv = mkText(fmtClock((int) (v.durationMs / 1000)), 10.5f, Color.WHITE, uiBold);
        durTv.setPadding(dp(6), dp(2), dp(6), dp(2));
        durTv.setBackground(roundRect(Color.parseColor("#B8000000"), 0, 0, 4));
        FrameLayout.LayoutParams dLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM | Gravity.RIGHT);
        dLp.setMargins(0, 0, dp(6), dp(6));
        durTv.setLayoutParams(dLp);
        thumbBox.addView(durTv);

        card.addView(thumbBox);

        // Clean Title below thumbnail (strip file extension like MX Player, blue if active)
        String cleanName = v.title;
        int dot = cleanName.lastIndexOf('.');
        if (dot > 0 && cleanName.length() - dot <= 5) cleanName = cleanName.substring(0, dot);

        TextView titleTv = mkText(cleanName, 12.5f, isCurrent ? C_MX_BLUE : Color.parseColor("#1E2433"), uiBold);
        titleTv.setMaxLines(2);
        titleTv.setEllipsize(TextUtils.TruncateAt.END);
        titleTv.setPadding(dp(2), dp(6), dp(2), 0);
        card.addView(titleTv);

        card.setOnClickListener(view -> {
            lastPlayedFolderName = openedFolderName;
            openLocalVideo(v.uri, v.title);
        });
        return card;
    }

    private void loadVideoThumbAsync(final VideoEntry v, final ImageView target) {
        Bitmap cached = thumbCache.get(v.id);
        if (cached != null) {
            target.setImageBitmap(cached);
            return;
        }
        thumbPool.execute(() -> {
            Bitmap bmp = null;
            try {
                if (Build.VERSION.SDK_INT >= 29) {
                    bmp = getContentResolver().loadThumbnail(v.uri, new Size(360, 210), null);
                } else {
                    bmp = MediaStore.Video.Thumbnails.getThumbnail(
                            getContentResolver(), v.id, MediaStore.Video.Thumbnails.MINI_KIND, null);
                }
            } catch (Exception ignored) {
            }
            if (bmp == null) {
                MediaMetadataRetriever mmr = new MediaMetadataRetriever();
                try {
                    mmr.setDataSource(this, v.uri);
                    bmp = mmr.getFrameAtTime(1_000_000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC);
                } catch (Exception ignored) {
                } finally {
                    try { mmr.release(); } catch (Exception ignored) {}
                }
            }
            if (bmp != null) {
                thumbCache.put(v.id, bmp);
                final Bitmap ready = bmp;
                runOnUiThread(() -> {
                    Object tag = target.getTag();
                    if (tag instanceof Long && ((Long) tag) == v.id) {
                        target.setImageBitmap(ready);
                    }
                });
            }
        });
    }

    private LinearLayout buildMxFolderTile(final String folder, final int count) {
        LinearLayout cell = new LinearLayout(this);
        cell.setOrientation(LinearLayout.VERTICAL);
        cell.setGravity(Gravity.CENTER_HORIZONTAL);
        cell.setPadding(dp(4), dp(4), dp(4), dp(4));
        cell.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        addPressAnim(cell);

        // Folder Vector Icon + Pink/Red Count Badge at top-right corner
        FrameLayout iconWrap = new FrameLayout(this);
        iconWrap.setLayoutParams(new LinearLayout.LayoutParams(dp(84), dp(66)));

        MxFolderIconView folderView = new MxFolderIconView(this);
        FrameLayout.LayoutParams fvLp = new FrameLayout.LayoutParams(dp(70), dp(54), Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        fvLp.bottomMargin = dp(2);
        folderView.setLayoutParams(fvLp);
        iconWrap.addView(folderView);

        TextView badge = mkText(String.valueOf(count), 11, Color.WHITE, uiBold);
        badge.setGravity(Gravity.CENTER);
        badge.setMinWidth(dp(22));
        badge.setPadding(dp(6), dp(1), dp(6), dp(1));
        GradientDrawable badgeBg = new GradientDrawable();
        badgeBg.setCornerRadius(dp(12));
        badgeBg.setColor(Color.parseColor("#EC3B63"));
        badge.setBackground(badgeBg);
        FrameLayout.LayoutParams bLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(22), Gravity.TOP | Gravity.RIGHT);
        bLp.topMargin = dp(2);
        bLp.rightMargin = dp(1);
        badge.setLayoutParams(bLp);
        iconWrap.addView(badge);

        cell.addView(iconWrap);

        boolean isActive = folder.equals(lastPlayedFolderName);
        TextView nameTv = mkText(folder, 13.5f, isActive ? C_MX_BLUE : Color.parseColor("#1E2433"), uiBold);
        nameTv.setGravity(Gravity.CENTER);
        nameTv.setSingleLine(true);
        nameTv.setEllipsize(TextUtils.TruncateAt.END);
        nameTv.setPadding(dp(2), dp(6), dp(2), dp(1));
        cell.addView(nameTv);

        TextView subTv = mkText(count + " ویدیو", 11, Color.parseColor("#8A94A6"), uiReg);
        subTv.setGravity(Gravity.CENTER);
        cell.addView(subTv);

        cell.setOnClickListener(v -> {
            openedFolderName = folder;
            renderFoldersOrVideos();
        });
        return cell;
    }

    // =========================================================================
    // 2. AUTHENTIC MX PLAYER FULL-SCREEN SCREEN (WITH CIRCULAR GLASS BUTTONS)
    // =========================================================================
    private void buildMxPlayerScreen() {
        playerStage = new FrameLayout(this);
        playerStage.setBackgroundColor(Color.BLACK);

        // Video Canvas
        videoView = new VideoView(this);
        playerStage.addView(videoView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER));

        playerStage.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or2, ob) -> {
            if ((r - l) != (or2 - ol) || (b - t) != (ob - ot)) fitVideoToStage();
        });

        // Adjustable-Height Subtitle Layer
        subWrap = new LinearLayout(this);
        subWrap.setOrientation(LinearLayout.VERTICAL);
        subWrap.setGravity(Gravity.CENTER_HORIZONTAL);
        applySubtitlePadding();
        FrameLayout.LayoutParams swLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM);
        subWrap.setLayoutParams(swLp);

        subTransTv = mkText("", subFontSp, Color.WHITE, uiBold);
        subTransTv.setGravity(Gravity.CENTER);
        subTransTv.setShadowLayer(dp(6), 0, dp(2), Color.BLACK);
        subTransTv.setPadding(dp(16), dp(6), dp(16), dp(6));
        subTransTv.setBackground(roundRect(Color.argb(180, 0, 0, 0), 0, 0, 10));
        subTransTv.setVisibility(View.GONE);
        subWrap.addView(subTransTv);

        subOrigTv = mkText("", 12.5f, Color.parseColor("#E5C07B"), uiReg);
        subOrigTv.setGravity(Gravity.CENTER);
        subOrigTv.setShadowLayer(dp(4), 0, dp(1), Color.BLACK);
        subOrigTv.setPadding(dp(12), dp(3), dp(12), dp(3));
        subOrigTv.setBackground(roundRect(Color.argb(135, 0, 0, 0), 0, 0, 8));
        LinearLayout.LayoutParams oLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        oLp.topMargin = dp(4);
        subOrigTv.setLayoutParams(oLp);
        subOrigTv.setVisibility(View.GONE);
        subWrap.addView(subOrigTv);
        playerStage.addView(subWrap);

        // === MX PLAYER HUD OVERLAY ===
        hudOverlay = new LinearLayout(this);
        hudOverlay.setOrientation(LinearLayout.VERTICAL);
        hudOverlay.setLayoutParams(new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // Row 1: Clean MX Top Bar (Back to Folders + Title + PROMINENT MP4 EXPORT PILL + Menu)
        topBar = new LinearLayout(this);
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        topBar.setGravity(Gravity.CENTER_VERTICAL);
        topBar.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        topBar.setPadding(dp(10), dp(10), dp(10), dp(10));
        topBar.setBackgroundColor(Color.argb(200, 0, 0, 0));

        TextView backBtn = mkText("←", 21, Color.WHITE, uiBold);
        backBtn.setPadding(dp(8), dp(4), dp(12), dp(4));
        backBtn.setOnClickListener(v -> onBackPressed());
        topBar.addView(backBtn);

        videoTitleTv = mkText(currentVideoTitle, 14, Color.WHITE, uiBold);
        videoTitleTv.setSingleLine(true);
        videoTitleTv.setEllipsize(TextUtils.TruncateAt.END);
        videoTitleTv.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        topBar.addView(videoTitleTv);

        // SUPER CLEAR PROMINENT MP4 EXPORT PILL!
        TextView btnExportPill = mkText("⬇ ذخیره MP4", 11.5f, Color.WHITE, uiBold);
        btnExportPill.setPadding(dp(12), dp(6), dp(12), dp(6));
        btnExportPill.setBackground(roundRect(C_MX_GREEN, 0, 0, 18));
        addPressAnim(btnExportPill);
        LinearLayout.LayoutParams epLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        epLp.setMarginStart(dp(8));
        btnExportPill.setLayoutParams(epLp);
        btnExportPill.setOnClickListener(v -> { resetHudTimer(); showExportMp4Dialog(); });
        topBar.addView(btnExportPill);

        TextView menuBtn = mkText("⋮", 20, Color.WHITE, uiBold);
        menuBtn.setPadding(dp(12), dp(4), dp(6), dp(4));
        menuBtn.setOnClickListener(v -> { resetHudTimer(); showSettingsDialog(); });
        topBar.addView(menuBtn);
        hudOverlay.addView(topBar);

        // Row 2: MX PLAYER SIGNATURE CIRCULAR TRANSLUCENT BUTTONS (EXACTLY LIKE YOUR SCREENSHOT!)
        mxCircleRow = new LinearLayout(this);
        mxCircleRow.setOrientation(LinearLayout.HORIZONTAL);
        mxCircleRow.setGravity(Gravity.CENTER);
        mxCircleRow.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        mxCircleRow.setPadding(dp(10), dp(10), dp(10), dp(8));

        langCircleBtn = makeMxCircleBtn("🇬🇧🇮🇷", 11f);
        langCircleBtn.setOnClickListener(v -> { resetHudTimer(); showGlobalLanguageDialog(); });
        mxCircleRow.addView(langCircleBtn);

        speedCircleBtn = makeMxCircleBtn("1X", 12f);
        speedCircleBtn.setOnClickListener(v -> { resetHudTimer(); cyclePlaybackSpeed(); });
        mxCircleRow.addView(speedCircleBtn);

        ccCircleBtn = makeMxCircleBtn("CC", 12f);
        ccCircleBtn.setOnClickListener(v -> { resetHudTimer(); showCcMenuDialog(); });
        mxCircleRow.addView(ccCircleBtn);

        TextView heightCircleBtn = makeMxCircleBtn("↕", 16f);
        heightCircleBtn.setOnClickListener(v -> { resetHudTimer(); showSubtitleHeightDialog(); });
        mxCircleRow.addView(heightCircleBtn);

        TextView rotCircleBtn = makeMxCircleBtn("↻", 17f);
        rotCircleBtn.setOnClickListener(v -> {
            resetHudTimer();
            isLandscape = !isLandscape;
            setRequestedOrientation(isLandscape
                    ? ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                    : ActivityInfo.SCREEN_ORIENTATION_PORTRAIT);
        });
        mxCircleRow.addView(rotCircleBtn);

        TextView folderCircleBtn = makeMxCircleBtn("📁", 15f);
        folderCircleBtn.setOnClickListener(v -> onBackPressed());
        mxCircleRow.addView(folderCircleBtn);

        hudOverlay.addView(mxCircleRow);

        // Center Spacer (keeps video clean & open!)
        View centerSpacer = new View(this);
        centerSpacer.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        hudOverlay.addView(centerSpacer);

        // Bottom Bar (EXACT MX PLAYER LAYOUT: Blue SeekBar + Black Control Bar!)
        bottomBar = new LinearLayout(this);
        bottomBar.setOrientation(LinearLayout.VERTICAL);

        // Timeline Row over soft gradient
        LinearLayout timeRow = new LinearLayout(this);
        timeRow.setOrientation(LinearLayout.HORIZONTAL);
        timeRow.setGravity(Gravity.CENTER_VERTICAL);
        timeRow.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        timeRow.setPadding(dp(14), dp(14), dp(14), dp(6));
        timeRow.setBackground(new GradientDrawable(
                GradientDrawable.Orientation.BOTTOM_TOP,
                new int[]{Color.argb(215, 0, 0, 0), Color.argb(0, 0, 0, 0)}));

        timeCurTv = mkText("00:00", 12, Color.WHITE, uiBold);
        timeRow.addView(timeCurTv);

        seekBar = new SeekBar(this);
        seekBar.setProgressTintList(ColorStateList.valueOf(C_MX_BLUE));
        seekBar.setThumbTintList(ColorStateList.valueOf(C_MX_BLUE));
        seekBar.setProgressBackgroundTintList(ColorStateList.valueOf(Color.argb(120, 255, 255, 255)));
        LinearLayout.LayoutParams skLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        skLp.setMargins(dp(8), 0, dp(8), 0);
        seekBar.setLayoutParams(skLp);
        seekBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int p, boolean fromUser) {
                if (fromUser && videoUri != null) {
                    videoView.seekTo(p);
                    savedPosMs = p;
                }
            }
            @Override public void onStartTrackingTouch(SeekBar s) { userSeeking = true; handler.removeCallbacks(autoHideHud); }
            @Override public void onStopTrackingTouch(SeekBar s) { userSeeking = false; resetHudTimer(); }
        });
        timeRow.addView(seekBar);

        timeTotTv = mkText("00:00", 12, Color.WHITE, uiReg);
        timeRow.addView(timeTotTv);
        bottomBar.addView(timeRow);

        // Classic MX Black Icon Transport Row: 🔒 | ⏮ | ❚❚ | ⏭ | ⛶
        LinearLayout iconBar = new LinearLayout(this);
        iconBar.setOrientation(LinearLayout.HORIZONTAL);
        iconBar.setGravity(Gravity.CENTER_VERTICAL);
        iconBar.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        iconBar.setBackgroundColor(Color.argb(235, 0, 0, 0));
        iconBar.setPadding(dp(12), dp(8), dp(12), dp(14));

        TextView btnLock = makeBottomIcon("🔒", 18f);
        btnLock.setOnClickListener(v -> toggleScreenLock(true));
        iconBar.addView(btnLock);

        TextView btnPrev = makeBottomIcon("⏮", 20f);
        btnPrev.setOnClickListener(v -> { resetHudTimer(); seekDelta(-5000); showGestureHud("↺  -5 ثانیه"); });
        iconBar.addView(btnPrev);

        playBtn = makeBottomIcon("❚❚", 26f);
        playBtn.setOnClickListener(v -> {
            resetHudTimer();
            if (videoUri == null) return;
            if (videoView.isPlaying()) videoView.pause();
            else videoView.start();
        });
        iconBar.addView(playBtn);

        TextView btnNext = makeBottomIcon("⏭", 20f);
        btnNext.setOnClickListener(v -> { resetHudTimer(); seekDelta(5000); showGestureHud("↻  +5 ثانیه"); });
        iconBar.addView(btnNext);

        TextView btnFit = makeBottomIcon("⛶", 20f);
        btnFit.setOnClickListener(v -> {
            resetHudTimer();
            fillCrop = !fillCrop;
            fitVideoToStage();
            showGestureHud(fillCrop ? "حالت تمام‌صفحه (برش)" : "نسبت تصویر واقعی");
        });
        iconBar.addView(btnFit);
        bottomBar.addView(iconBar);

        hudOverlay.addView(bottomBar);
        playerStage.addView(hudOverlay);

        // Floating Slim Progress Pill
        progressPill = new LinearLayout(this);
        progressPill.setOrientation(LinearLayout.VERTICAL);
        progressPill.setBackground(roundRect(Color.argb(220, 14, 16, 22), Color.argb(75, 255, 255, 255), 1, 14));
        progressPill.setPadding(dp(14), dp(8), dp(14), dp(9));
        FrameLayout.LayoutParams ppLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP);
        ppLp.setMargins(dp(16), dp(112), dp(16), 0);
        progressPill.setLayoutParams(ppLp);

        LinearLayout pTop = new LinearLayout(this);
        pTop.setOrientation(LinearLayout.HORIZONTAL);
        pTop.setGravity(Gravity.CENTER_VERTICAL);

        progStageTv = mkText("", 11, Color.WHITE, uiReg);
        progStageTv.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        pTop.addView(progStageTv);

        progPctTv = mkText("0%", 11.5f, C_MX_BLUE, uiBold);
        progPctTv.setPadding(dp(8), 0, dp(8), 0);
        pTop.addView(progPctTv);

        progCancelBtn = mkText("توقف", 10.5f, C_CORAL, uiBold);
        progCancelBtn.setPadding(dp(8), dp(3), dp(8), dp(3));
        progCancelBtn.setBackground(roundRect(Color.TRANSPARENT, C_CORAL, 1, 8));
        progCancelBtn.setOnClickListener(v -> {
            cancelFlag.set(true);
            stopCountdownOverlay();
        });
        pTop.addView(progCancelBtn);
        progressPill.addView(pTop);

        progTrack = new FrameLayout(this);
        progTrack.setBackground(roundRect(Color.argb(70, 255, 255, 255), 0, 0, 3));
        LinearLayout.LayoutParams ptLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(3));
        ptLp.topMargin = dp(6);
        progTrack.setLayoutParams(ptLp);

        progFill = new View(this);
        progFill.setBackground(roundRect(C_MX_BLUE, 0, 0, 3));
        progFill.setLayoutParams(new FrameLayout.LayoutParams(dp(8), ViewGroup.LayoutParams.MATCH_PARENT));
        progTrack.addView(progFill);
        progTrack.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or2, ob) -> updateProgBar());
        progressPill.addView(progTrack);
        progressPill.setVisibility(View.GONE);
        playerStage.addView(progressPill);

        // Floating Gesture HUD
        gestureHudTv = mkText("", 15, Color.WHITE, uiBold);
        gestureHudTv.setGravity(Gravity.CENTER);
        gestureHudTv.setPadding(dp(22), dp(12), dp(22), dp(12));
        gestureHudTv.setBackground(roundRect(Color.argb(205, 10, 12, 18), Color.argb(80, 255, 255, 255), 1, 26));
        gestureHudTv.setLayoutParams(new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER));
        gestureHudTv.setVisibility(View.GONE);
        playerStage.addView(gestureHudTv);

        // Floating Unlock Button
        unlockFloatBtn = mkText("🔓 باز کردن قفل", 12, Color.WHITE, uiBold);
        unlockFloatBtn.setPadding(dp(16), dp(10), dp(16), dp(10));
        unlockFloatBtn.setBackground(roundRect(Color.argb(200, 16, 18, 24), C_MX_BLUE, 1, 22));
        FrameLayout.LayoutParams ulLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.START);
        ulLp.setMargins(dp(18), dp(24), dp(18), 0);
        unlockFloatBtn.setLayoutParams(ulLp);
        unlockFloatBtn.setVisibility(View.GONE);
        unlockFloatBtn.setOnClickListener(v -> toggleScreenLock(false));
        playerStage.addView(unlockFloatBtn);

        // 5-4-3-2-1 Countdown Overlay
        countdownOverlay = new LinearLayout(this);
        countdownOverlay.setOrientation(LinearLayout.VERTICAL);
        countdownOverlay.setGravity(Gravity.CENTER);
        countdownOverlay.setBackgroundColor(Color.argb(215, 4, 6, 10));
        countdownOverlay.setPadding(dp(24), dp(24), dp(24), dp(24));

        countdownNumTv = mkText("5", 48, Color.WHITE, uiBold);
        countdownNumTv.setGravity(Gravity.CENTER);
        countdownNumTv.setBackground(circleBg(Color.argb(140, 18, 22, 32), C_MX_BLUE, 2));
        LinearLayout.LayoutParams cnLp = new LinearLayout.LayoutParams(dp(112), dp(112));
        cnLp.bottomMargin = dp(16);
        countdownNumTv.setLayoutParams(cnLp);
        countdownOverlay.addView(countdownNumTv);

        countdownSubTv = mkText("در حال آماده‌سازی زیرنویس ابتدای فیلم...", 13, Color.parseColor("#E4E4E7"), uiBold);
        countdownSubTv.setGravity(Gravity.CENTER);
        countdownOverlay.addView(countdownSubTv);

        countdownSkipBtn = mkText("پخش فوری", 11.5f, C_MX_BLUE, uiBold);
        countdownSkipBtn.setPadding(dp(18), dp(8), dp(18), dp(8));
        countdownSkipBtn.setBackground(roundRect(Color.argb(120, 20, 24, 34), C_MX_BLUE, 1, 22));
        addPressAnim(countdownSkipBtn);
        LinearLayout.LayoutParams skpLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        skpLp.topMargin = dp(18);
        countdownSkipBtn.setLayoutParams(skpLp);
        countdownSkipBtn.setOnClickListener(v -> finishCountdownAndStart());
        countdownOverlay.addView(countdownSkipBtn);
        countdownOverlay.setVisibility(View.GONE);
        playerStage.addView(countdownOverlay, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // MX Touch Gestures
        final GestureDetector mxGesture = new GestureDetector(this, new GestureDetector.SimpleOnGestureListener() {
            @Override public boolean onDown(MotionEvent e) { return true; }

            @Override
            public boolean onSingleTapConfirmed(MotionEvent e) {
                if (waitingForFirstChunk || videoUri == null) return true;
                if (screenLocked) {
                    unlockFloatBtn.setVisibility(View.VISIBLE);
                    handler.removeCallbacks(hideUnlockBtn);
                    handler.postDelayed(hideUnlockBtn, 2500);
                    return true;
                }
                setHudVisible(!hudVisible);
                return true;
            }

            @Override
            public boolean onDoubleTap(MotionEvent e) {
                if (waitingForFirstChunk || videoUri == null || screenLocked || videoDurationMs <= 0) return true;
                boolean isRight = e.getX() >= (playerStage.getWidth() / 2f);
                if (isRight) { seekDelta(5000); showGestureHud("↻  +5 ثانیه"); }
                else { seekDelta(-5000); showGestureHud("↺  -5 ثانیه"); }
                return true;
            }
        });

        playerStage.setOnTouchListener((v, event) -> {
            if (videoUri == null || waitingForFirstChunk) return false;
            mxGesture.onTouchEvent(event);
            if (screenLocked) return true;

            int action = event.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN) {
                touchStartX = event.getX();
                touchStartY = event.getY();
                swipeMode = 0;
                WindowManager.LayoutParams wlp = getWindow().getAttributes();
                startBrightness = wlp.screenBrightness >= 0 ? wlp.screenBrightness : 0.5f;
                if (audioManager != null) startVolume = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC);
            } else if (action == MotionEvent.ACTION_MOVE) {
                float dx = event.getX() - touchStartX;
                float dy = touchStartY - event.getY();
                if (swipeMode == 0 && Math.abs(dy) > dp(24) && Math.abs(dy) > Math.abs(dx) * 1.4f) {
                    swipeMode = (touchStartX < playerStage.getWidth() / 2f) ? 1 : 2;
                }
                if (swipeMode == 1) {
                    float delta = dy / (playerStage.getHeight() * 0.55f);
                    float nextB = Math.max(0.05f, Math.min(1f, startBrightness + delta));
                    WindowManager.LayoutParams wlp = getWindow().getAttributes();
                    wlp.screenBrightness = nextB;
                    getWindow().setAttributes(wlp);
                    showGestureHud("☀  نور  " + Math.round(nextB * 100) + "%");
                } else if (swipeMode == 2 && audioManager != null) {
                    float delta = dy / (playerStage.getHeight() * 0.55f);
                    int nextV = Math.max(0, Math.min(maxVolume, startVolume + Math.round(delta * maxVolume)));
                    audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, nextV, 0);
                    showGestureHud("🔊  صدا  " + Math.round((nextV * 100f) / maxVolume) + "%");
                }
            } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                swipeMode = 0;
            }
            return true;
        });
    }

    private void applySubtitlePadding() {
        if (subWrap != null) {
            subWrap.setPadding(dp(20), 0, dp(20), dp(subBottomDp));
        }
    }

    private void showSubtitleHeightDialog() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        box.setPadding(dp(20), dp(16), dp(20), dp(16));
        box.setBackgroundColor(C_LIGHT_BG);

        final TextView valTv = mkText("ارتفاع زیرنویس از پایین: " + subBottomDp + "dp", 13, C_LIGHT_TEXT, uiBold);
        valTv.setPadding(0, 0, 0, dp(10));
        box.addView(valTv);

        SeekBar sb = new SeekBar(this);
        sb.setMax(220); // 40..260dp
        sb.setProgress(Math.max(0, Math.min(220, subBottomDp - 40)));
        sb.setProgressTintList(ColorStateList.valueOf(C_MX_BLUE));
        sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar seekBar, int p, boolean fromUser) {
                subBottomDp = 40 + p;
                valTv.setText("ارتفاع زیرنویس از پایین: " + subBottomDp + "dp");
                applySubtitlePadding();
            }
            @Override public void onStartTrackingTouch(SeekBar seekBar) {}
            @Override public void onStopTrackingTouch(SeekBar seekBar) { persistSessionAsync(); }
        });
        box.addView(sb);

        new AlertDialog.Builder(this)
                .setTitle("↕ تنظیم ارتفاع زیرنویس")
                .setView(box)
                .setPositiveButton("تایید", null)
                .show();
    }

    private void cyclePlaybackSpeed() {
        float[] speeds = {1.0f, 1.25f, 1.5f, 2.0f, 0.75f};
        int idx = 0;
        for (int i = 0; i < speeds.length; i++) {
            if (Math.abs(speeds[i] - playbackSpeed) < 0.05f) { idx = (i + 1) % speeds.length; break; }
        }
        playbackSpeed = speeds[idx];
        String lbl = (playbackSpeed == 1.0f) ? "1X" : (playbackSpeed + "X");
        speedCircleBtn.setText(lbl);
        if (activeMediaPlayer != null) {
            try {
                PlaybackParams pp = activeMediaPlayer.getPlaybackParams();
                pp.setSpeed(playbackSpeed);
                activeMediaPlayer.setPlaybackParams(pp);
            } catch (Exception ignored) {}
        }
        showGestureHud("سرعت پخش: " + lbl);
    }

    private void setHudVisible(boolean visible) {
        hudVisible = visible;
        handler.removeCallbacks(autoHideHud);
        if (visible) {
            hudOverlay.setVisibility(View.VISIBLE);
            hudOverlay.animate().alpha(1f).setDuration(180).start();
            resetHudTimer();
        } else {
            hudOverlay.animate().alpha(0f).setDuration(220)
                    .withEndAction(() -> { if (!hudVisible) hudOverlay.setVisibility(View.GONE); }).start();
        }
    }

    private void resetHudTimer() {
        handler.removeCallbacks(autoHideHud);
        if (videoUri != null && hudVisible && !screenLocked) handler.postDelayed(autoHideHud, 3500);
    }

    private void toggleScreenLock(boolean lock) {
        screenLocked = lock;
        if (lock) {
            setHudVisible(false);
            unlockFloatBtn.setVisibility(View.VISIBLE);
            handler.removeCallbacks(hideUnlockBtn);
            handler.postDelayed(hideUnlockBtn, 2000);
            showGestureHud("🔒 صفحه قفل شد");
        } else {
            unlockFloatBtn.setVisibility(View.GONE);
            setHudVisible(true);
            showGestureHud("🔓 قفل باز شد");
        }
    }

    private void showGestureHud(String text) {
        if (gestureHudTv == null) return;
        gestureHudTv.setText(text);
        gestureHudTv.setAlpha(1f);
        gestureHudTv.setVisibility(View.VISIBLE);
        handler.removeCallbacks(hideGestureHud);
        handler.postDelayed(hideGestureHud, 900);
    }

    private void startSyncCountdown() {
        waitingForFirstChunk = true;
        firstChunkReady = false;
        countdownRemaining = 5;
        countdownNumTv.setText("5");
        countdownSubTv.setText("در حال آماده‌سازی زیرنویس ابتدای فیلم...");
        countdownOverlay.setVisibility(View.VISIBLE);
        handler.removeCallbacks(countdownTick);
        handler.postDelayed(countdownTick, 1000);
    }

    private void stopCountdownOverlay() {
        waitingForFirstChunk = false;
        handler.removeCallbacks(countdownTick);
        if (countdownOverlay != null) countdownOverlay.setVisibility(View.GONE);
    }

    private void finishCountdownAndStart() {
        if (!waitingForFirstChunk) return;
        waitingForFirstChunk = false;
        handler.removeCallbacks(countdownTick);
        countdownOverlay.setVisibility(View.GONE);
        if (videoView != null && videoUri != null) {
            try {
                videoView.seekTo(0);
                videoView.start();
                resetHudTimer();
            } catch (Exception ignored) {}
        }
    }

    private void probeVideoDimensionsAsync(Uri uri) {
        new Thread(() -> {
            MediaMetadataRetriever mmr = new MediaMetadataRetriever();
            try {
                String scheme = uri != null ? uri.getScheme() : null;
                if ("http".equalsIgnoreCase(scheme) || "https".equalsIgnoreCase(scheme)) {
                    Map<String, String> hdrs = new HashMap<>();
                    hdrs.put("User-Agent", "Mozilla/5.0 (Android; Mobile) BabaRaminPlayer/3.1");
                    mmr.setDataSource(uri.toString(), hdrs);
                } else {
                    mmr.setDataSource(this, uri);
                }
                String wStr = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH);
                String hStr = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT);
                String rStr = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION);
                int w = wStr != null ? Integer.parseInt(wStr) : 0;
                int h = hStr != null ? Integer.parseInt(hStr) : 0;
                int rot = rStr != null ? Integer.parseInt(rStr) : 0;
                if (w > 0 && h > 0) {
                    if (rot == 90 || rot == 270) { int tmp = w; w = h; h = tmp; }
                    final int fw = w, fh = h;
                    runOnUiThread(() -> { videoW = fw; videoH = fh; fitVideoToStage(); });
                }
            } catch (Exception ignored) {
            } finally {
                try { mmr.release(); } catch (Exception ignored) {}
            }
        }).start();
    }

    private void fitVideoToStage() {
        if (playerStage == null || videoView == null || videoW <= 0 || videoH <= 0) return;
        int sw = playerStage.getWidth();
        int sh = playerStage.getHeight();
        if (sw <= 0 || sh <= 0) return;

        float videoAr = (float) videoW / (float) videoH;
        float stageAr = (float) sw / (float) sh;
        int fitW, fitH;
        if (fillCrop) {
            if (videoAr > stageAr) { fitH = sh; fitW = Math.round(sh * videoAr); }
            else { fitW = sw; fitH = Math.round(sw / videoAr); }
        } else {
            if (videoAr > stageAr) { fitW = sw; fitH = Math.round(sw / videoAr); }
            else { fitH = sh; fitW = Math.round(sh * videoAr); }
        }
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) videoView.getLayoutParams();
        if (lp.width != fitW || lp.height != fitH) {
            lp.width = fitW;
            lp.height = fitH;
            lp.gravity = Gravity.CENTER;
            videoView.setLayoutParams(lp);
            videoView.requestLayout();
        }
    }

    private void refreshBadges() {
        if (langCircleBtn != null) {
            TranslateCatalog.Lang sl = TranslateCatalog.find(srcLang);
            TranslateCatalog.Lang tl = TranslateCatalog.find(targetLang);
            langCircleBtn.setText(sl.flag + tl.flag);
        }
        if (videoTitleTv != null) videoTitleTv.setText(currentVideoTitle);
    }

    private void seekDelta(int deltaMs) {
        if (videoUri == null || videoDurationMs <= 0) return;
        int next = Math.max(0, Math.min(videoDurationMs, videoView.getCurrentPosition() + deltaMs));
        videoView.seekTo(next);
        savedPosMs = next;
    }

    private void setProgressCard(int pct, String stageText) {
        currentProgPct = Math.max(0, Math.min(100, pct));
        progressPill.setVisibility(View.VISIBLE);
        progStageTv.setText(stageText);
        progPctTv.setText(currentProgPct + "%");
        updateProgBar();
    }

    private void updateProgBar() {
        if (progTrack == null || progFill == null) return;
        int w = progTrack.getWidth();
        if (w <= 0) return;
        int fw = currentProgPct <= 0 ? 0 : Math.max(dp(10), Math.round(w * (currentProgPct / 100f)));
        ViewGroup.LayoutParams lp = progFill.getLayoutParams();
        if (lp.width != fw) { lp.width = fw; progFill.setLayoutParams(lp); }
    }

    private void openLocalVideo(Uri uri, String title) {
        if (processing) cancelFlag.set(true);
        videoUri = uri;
        currentVideoTitle = title != null ? title : "BabaRamin Player";
        srtUri = null;
        savedPosMs = 0;
        subItems.clear();
        refreshBadges();
        showPlayerScreen();
        attachVideo(uri, 100, false);
        startSyncCountdown();
        persistSessionAsync();
        handler.postDelayed(this::startProcessing, 180);
    }

    private void showCcMenuDialog() {
        new AlertDialog.Builder(this)
                .setTitle("تنظیمات زیرنویس (CC)")
                .setItems(new String[]{
                        showDual ? "نمایش فقط زبان ترجمه (خاموش کردن دوزبانه)" : "نمایش دوزبانه (ترجمه + متن اصلی)",
                        "تنظیم ارتفاع زیرنویس (↕)",
                        "لیست کامل زیرنویس‌ها (" + subItems.size() + ")",
                        "باز کردن فایل SRT از گوشی",
                        "ذخیره و اشتراک فایل SRT ترجمه‌شده"
                }, (d, which) -> {
                    if (which == 0) {
                        showDual = !showDual;
                        persistSessionAsync();
                        showGestureHud(showDual ? "زیرنویس دوزبانه روشن" : "فقط زیرنویس ترجمه");
                    } else if (which == 1) {
                        showSubtitleHeightDialog();
                    } else if (which == 2) {
                        showSubtitlesListDialog();
                    } else if (which == 3) {
                        pickSrt();
                    } else if (which == 4) {
                        shareSrt();
                    }
                })
                .setNegativeButton("بستن", null)
                .show();
    }

    private void showStreamUrlDialog() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        box.setPadding(dp(20), dp(18), dp(20), dp(18));
        box.setBackgroundColor(C_LIGHT_BG);

        TextView h = mkText("پخش آنلاین با ترجمه زیرنویس", 16, C_LIGHT_TEXT, uiBold);
        h.setPadding(0, 0, 0, dp(6));
        box.addView(h);

        TextView desc = mkText("لینک مستقیم فیلم (MP4 / MKV) را وارد کنید تا آنلاین پخش و هم‌زمان ترجمه شود.", 12, C_LIGHT_MUTED, uiReg);
        desc.setPadding(0, 0, 0, dp(12));
        box.addView(desc);

        EditText urlIn = new EditText(this);
        urlIn.setHint("https://example.com/movie.mp4");
        urlIn.setTextDirection(View.TEXT_DIRECTION_LTR);
        urlIn.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        urlIn.setTextColor(C_LIGHT_TEXT);
        urlIn.setHintTextColor(C_LIGHT_MUTED);
        urlIn.setPadding(dp(12), dp(11), dp(12), dp(11));
        urlIn.setBackground(roundRect(C_LIGHT_SURFACE, C_LIGHT_BORDER, 1, 12));
        LinearLayout.LayoutParams uiLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        uiLp.bottomMargin = dp(12);
        urlIn.setLayoutParams(uiLp);
        box.addView(urlIn);

        try {
            android.content.ClipboardManager cm = (android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
            if (cm != null && cm.hasPrimaryClip() && cm.getPrimaryClip().getItemCount() > 0) {
                CharSequence clip = cm.getPrimaryClip().getItemAt(0).coerceToText(this);
                if (clip != null) {
                    String s = clip.toString().trim();
                    if (s.startsWith("http://") || s.startsWith("https://")) urlIn.setText(s);
                }
            }
        } catch (Exception ignored) {}

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setView(box)
                .setNegativeButton("انصراف", null)
                .create();

        TextView btnPlayUrl = mkText("پخش آنلاین و شروع ترجمه", 13, Color.WHITE, uiBold);
        btnPlayUrl.setGravity(Gravity.CENTER);
        btnPlayUrl.setBackground(roundRect(C_MX_BLUE, 0, 0, 12));
        btnPlayUrl.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(46)));
        btnPlayUrl.setOnClickListener(v -> {
            String raw = urlIn.getText().toString().trim();
            if (!raw.startsWith("http://") && !raw.startsWith("https://")) {
                Toast.makeText(this, "لطفاً لینک معتبر با http:// یا https:// وارد کنید", Toast.LENGTH_SHORT).show();
                return;
            }
            dialog.dismiss();
            openLocalVideo(Uri.parse(raw), "Online Stream");
        });
        box.addView(btnPlayUrl);
        dialog.show();
    }

    private void pickVideo() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("video/*");
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        startActivityForResult(i, REQ_VIDEO);
    }

    private void pickSrt() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("*/*");
        startActivityForResult(i, REQ_SRT);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (resultCode != RESULT_OK || data == null) return;
        Uri uri = data.getData();
        if (uri == null) return;

        if (requestCode == REQ_VIDEO) {
            try {
                final int flags = data.getFlags() & Intent.FLAG_GRANT_READ_URI_PERMISSION;
                getContentResolver().takePersistableUriPermission(
                        uri, flags != 0 ? flags : Intent.FLAG_GRANT_READ_URI_PERMISSION);
            } catch (Exception ignored) {}
            String seg = uri.getLastPathSegment();
            openLocalVideo(uri, seg != null ? seg : "Video");
        } else if (requestCode == REQ_SRT) {
            srtUri = uri;
            Toast.makeText(this, "فایل زیرنویس بارگذاری شد ✓", Toast.LENGTH_SHORT).show();
            if (videoUri != null) {
                if (processing) cancelFlag.set(true);
                handler.postDelayed(this::startProcessing, 180);
            }
        }
    }

    private void attachVideo(Uri uri, int seekMs, boolean autoStart) {
        probeVideoDimensionsAsync(uri);
        videoView.setVideoURI(uri);
        videoView.setOnPreparedListener(mp -> {
            activeMediaPlayer = mp;
            videoDurationMs = mp.getDuration();
            seekBar.setMax(Math.max(1, videoDurationMs));
            int mw = mp.getVideoWidth();
            int mh = mp.getVideoHeight();
            if (mw > 0 && mh > 0 && (videoW == 16 && videoH == 9)) {
                videoW = mw;
                videoH = mh;
            }
            fitVideoToStage();
            int target = Math.min(Math.max(100, seekMs), Math.max(100, videoDurationMs - 100));
            videoView.seekTo(target);
            if (autoStart && !waitingForFirstChunk) {
                videoView.start();
                resetHudTimer();
            }
        });
    }

    private synchronized long ensureOfflineTranslator(String src, String tgt) throws Exception {
        String pair = src + "->" + tgt;
        if (translateHandle != 0 && pair.equals(loadedTranslatePair)) return translateHandle;
        if (translateHandle != 0) {
            TinyTranslateNative.nativeFree(translateHandle);
            translateHandle = 0;
            loadedTranslatePair = "";
        }
        File core = TranslateCatalog.ensureBundledOrDownloaded(this, "tt_core.ttpack.gz", "core.ttpack");
        File srcLangFile = TranslateCatalog.ensureBundledOrDownloaded(
                this, "en".equals(src) ? "tt_en.ttpack.gz" : ("fa".equals(src) ? "tt_fa.ttpack.gz" : null), src + ".ttpack");
        File srcInFile = TranslateCatalog.ensureBundledOrDownloaded(
                this, "en".equals(src) ? "tt_en_in.ttpack.gz" : null, src + "_in.ttpack");
        File tgtLangFile = TranslateCatalog.ensureBundledOrDownloaded(
                this, "fa".equals(tgt) ? "tt_fa.ttpack.gz" : ("en".equals(tgt) ? "tt_en.ttpack.gz" : null), tgt + ".ttpack");
        File tgtOutFile = TranslateCatalog.ensureBundledOrDownloaded(
                this, "fa".equals(tgt) ? "tt_fa_out.ttpack.gz" : null, tgt + "_out.ttpack");

        translateHandle = TinyTranslateNative.nativeLoad(
                core.getAbsolutePath(),
                srcLangFile.getAbsolutePath(),
                srcInFile.getAbsolutePath(),
                tgtLangFile.getAbsolutePath(),
                tgtOutFile.getAbsolutePath());
        if (translateHandle == 0) {
            throw new RuntimeException("بارگذاری موتور ترجمه ناموفق بود (" + pair + ")");
        }
        loadedTranslatePair = pair;
        return translateHandle;
    }

    private void startProcessing() {
        if (videoUri == null) return;
        processing = true;
        cancelFlag = new AtomicBoolean(false);
        subItems.clear();

        final Uri vUri = videoUri;
        final Uri sUri = srtUri;
        final String curSrc = srcLang;

        runOnUiThread(() -> setProgressCard(4, "آماده‌سازی..."));

        new Thread(() -> {
            try {
                if (sUri != null) {
                    runOnUiThread(() -> setProgressCard(12, "خواندن فایل SRT..."));
                    String srtTxt = readUriText(sUri);
                    List<SubItem> parsed = parseSrt(srtTxt);
                    subItems.addAll(parsed);
                    String errMsg = translateOffline(parsed, curSrc, targetLang);
                    firstChunkReady = true;
                    runOnUiThread(() -> {
                        processing = false;
                        persistSessionAsync();
                        if (waitingForFirstChunk && countdownRemaining <= 0) finishCountdownAndStart();
                        setProgressCard(100, errMsg == null ? ("آماده (" + parsed.size() + " جمله)") : errMsg);
                        handler.postDelayed(() -> {
                            if (!processing && !translatingExtra && !exportingMp4) progressPill.setVisibility(View.GONE);
                        }, 2000);
                    });
                    return;
                }

                runOnUiThread(() -> setProgressCard(6, "بارگذاری مدل آفلاین..."));
                ModelCatalog.LangPack lp = ModelCatalog.findByCode(curSrc);
                File vadOut = ensureAsset("silero_vad.onnx.gz", "silero_vad.onnx");
                String baseName = lp.fileName.replace(".gz", "");
                File modelOut = lp.bundled
                        ? ensureAsset(lp.fileName, baseName)
                        : ensureDecompressedFile(ModelCatalog.getModelFile(this, lp), new File(getFilesDir(), baseName));

                if (cancelFlag.get()) throw new InterruptedException("Cancelled");

                if (nativeHandle == 0 || !lp.fileName.equals(loadedModelFile)) {
                    if (nativeHandle != 0) TinyAsrNative.nativeFree(nativeHandle);
                    nativeHandle = TinyAsrNative.nativeLoad(modelOut.getAbsolutePath(), vadOut.getAbsolutePath());
                    if (nativeHandle == 0) throw new RuntimeException("بارگذاری مدل گفتار ناموفق بود");
                    loadedModelFile = lp.fileName;
                }

                final String[] lastErr = {null};
                AudioExtractor.stream16kMonoChunks(
                        this, vUri, 40.0, cancelFlag,
                        new AudioExtractor.ChunkListener() {
                            @Override
                            public void onExtractProgress(int percent, double currentSec, double totalSec) {
                                int p = 8 + Math.round(percent * 0.42f);
                                runOnUiThread(() -> setProgressCard(p, String.format(Locale.US,
                                        "استخراج صدا  %s / %s", fmtClock((int) currentSec), fmtClock((int) totalSec))));
                            }

                            @Override
                            public void onChunkReady(float[] pcm16k, double chunkStartSec, double chunkEndSec, double totalDurSec) throws Exception {
                                if (cancelFlag.get()) throw new InterruptedException("Cancelled");
                                if (pcm16k.length == 0) return;

                                double frac = totalDurSec > 0.1 ? Math.min(1.0, chunkEndSec / totalDurSec) : 0.9;
                                int trPct = Math.min(98, 50 + (int) Math.round(frac * 48.0));
                                runOnUiThread(() -> setProgressCard(trPct, String.format(Locale.US,
                                        "تشخیص گفتار  %s–%s", fmtClock((int) chunkStartSec), fmtClock((int) chunkEndSec))));

                                String json = TinyAsrNative.nativeTranscribe(nativeHandle, lp.langCode, pcm16k);
                                List<SubItem> chunkItems = groupWordsIntoSentences(json, chunkStartSec);

                                if (!chunkItems.isEmpty()) {
                                    runOnUiThread(() -> setProgressCard(trPct, String.format(Locale.US,
                                            "ترجمه آفلاین  %s–%s", fmtClock((int) chunkStartSec), fmtClock((int) chunkEndSec))));
                                    String err = translateOffline(chunkItems, curSrc, targetLang);
                                    if (err != null) lastErr[0] = err;

                                    subItems.addAll(chunkItems);
                                    firstChunkReady = true;
                                    runOnUiThread(() -> {
                                        if (waitingForFirstChunk && countdownRemaining <= 0) finishCountdownAndStart();
                                    });
                                    persistSessionAsync();
                                } else {
                                    firstChunkReady = true;
                                }
                            }
                        }
                );

                firstChunkReady = true;
                runOnUiThread(() -> {
                    processing = false;
                    persistSessionAsync();
                    if (waitingForFirstChunk && countdownRemaining <= 0) finishCountdownAndStart();
                    setProgressCard(100, lastErr[0] == null ? ("آماده (" + subItems.size() + " جمله)") : lastErr[0]);
                    handler.postDelayed(() -> {
                        if (!processing && !translatingExtra && !exportingMp4) progressPill.setVisibility(View.GONE);
                    }, 2000);
                });
            } catch (InterruptedException cancelled) {
                runOnUiThread(() -> {
                    processing = false;
                    stopCountdownOverlay();
                    progressPill.setVisibility(View.GONE);
                });
            } catch (Exception e) {
                runOnUiThread(() -> {
                    processing = false;
                    stopCountdownOverlay();
                    progressPill.setVisibility(View.GONE);
                    Toast.makeText(this, "خطا: " + e.getMessage(), Toast.LENGTH_LONG).show();
                });
            }
        }).start();
    }

    private String translateOffline(List<SubItem> items, String src, String tgt) {
        if (items.isEmpty()) return null;
        try {
            if (src.equalsIgnoreCase(tgt)) {
                for (SubItem it : items) it.trans = it.orig;
                return null;
            }
            long h = ensureOfflineTranslator(src, tgt);
            int ctrl = informalTone ? TinyTranslateNative.CTRL_INFORMAL : TinyTranslateNative.CTRL_AUTO;
            for (int i = 0; i < items.size(); i++) {
                if (cancelFlag.get()) break;
                SubItem it = items.get(i);
                if (it.orig == null || it.orig.trim().isEmpty()) continue;
                String tr = TinyTranslateNative.nativeTranslate(h, it.orig.trim(), 2, ctrl);
                it.trans = (tr != null && !tr.trim().isEmpty()) ? tr.trim() : it.orig;
            }
            return null;
        } catch (Throwable e) {
            final String msg = "خطای ترجمه آفلاین: " + e.getMessage();
            runOnUiThread(() -> Toast.makeText(this, msg, Toast.LENGTH_LONG).show());
            return msg;
        }
    }

    private void triggerImmediateTranslation() {
        if (subItems.isEmpty() || translatingExtra) return;
        translatingExtra = true;
        final String sLang = srcLang;
        final String tLang = targetLang;
        setProgressCard(15, "ترجمه مجدد آفلاین...");
        new Thread(() -> {
            List<SubItem> copy;
            synchronized (subItems) { copy = new ArrayList<>(subItems); }
            String err = translateOffline(copy, sLang, tLang);
            runOnUiThread(() -> {
                translatingExtra = false;
                persistSessionAsync();
                setProgressCard(100, err == null ? "ترجمه کامل شد ✓" : err);
                handler.postDelayed(() -> {
                    if (!processing && !translatingExtra && !exportingMp4) progressPill.setVisibility(View.GONE);
                }, 1800);
            });
        }).start();
    }

    private void showExportMp4Dialog() {
        if (videoUri == null || subItems.isEmpty()) {
            Toast.makeText(this, "اول ویدیو را انتخاب کنید تا زیرنویس آماده شود", Toast.LENGTH_SHORT).show();
            return;
        }
        if (exportingMp4 || processing) {
            Toast.makeText(this, "لطفاً تا پایان عملیات فعلی صبر کنید", Toast.LENGTH_SHORT).show();
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle("⬇ ذخیره ویدیو با زیرنویس چسبیده (MP4)")
                .setItems(new String[]{"کیفیت 720p (سریع و سبک)", "کیفیت 1080p (فول اچ‌دی)"}, (d, which) -> {
                    StyleConfig.QualityMode qm = (which == 1)
                            ? StyleConfig.QualityMode.FHD_1080
                            : StyleConfig.QualityMode.HD_720;
                    startExportMp4(qm);
                })
                .setNegativeButton("انصراف", null)
                .show();
    }

    private void startExportMp4(StyleConfig.QualityMode quality) {
        if (videoView != null && videoView.isPlaying()) videoView.pause();
        exportingMp4 = true;
        setProgressCard(2, "آماده‌سازی خروجی MP4...");

        final Uri vUri = videoUri;
        final double durSec = videoDurationMs > 0 ? (videoDurationMs / 1000.0) : 60.0;
        final List<SubtitleLine> exportLines = new ArrayList<>();
        synchronized (subItems) {
            for (SubItem it : subItems) {
                String txt = (it.trans != null && !it.trans.isEmpty()) ? it.trans : it.orig;
                if (txt == null || txt.trim().isEmpty()) continue;
                SubtitleLine sl = new SubtitleLine(txt.trim(), it.start, it.end + 0.25);
                sl.rebuildEstimatedWords();
                exportLines.add(sl);
            }
        }

        final StyleConfig cfg = new StyleConfig();
        cfg.preset = StyleConfig.CaptionPreset.CINEMA_BAR;
        cfg.quality = quality;
        cfg.syncWordReveal = false;
        cfg.watermark = false;
        cfg.textSizeSp = Math.max(16f, Math.min(30f, subFontSp));
        // Map user's subBottomDp (40..260dp) cleanly into normalized verticalPos (0.88 .. 0.55)
        float norm = 0.88f - ((subBottomDp - 40f) / 220f) * 0.33f;
        cfg.verticalPos = Math.max(0.45f, Math.min(0.88f, norm));

        new Thread(() -> {
            try {
                long t0 = System.currentTimeMillis();
                String saved = VideoExporter.exportMp4WithSubtitles(
                        this, vUri, exportLines, cfg, uiBold, durSec,
                        (pct, label) -> runOnUiThread(() -> setProgressCard(pct, "ذخیره MP4 • " + label))
                );
                double sec = (System.currentTimeMillis() - t0) / 1000.0;
                runOnUiThread(() -> {
                    exportingMp4 = false;
                    setProgressCard(100, String.format(Locale.US, "در گالری ذخیره شد ✅ (%.1f ثانیه)", sec));
                    Toast.makeText(this, "ویدیو با زیرنویس در گالری ذخیره شد ✅\n" + saved, Toast.LENGTH_LONG).show();
                    handler.postDelayed(() -> {
                        if (!processing && !exportingMp4) progressPill.setVisibility(View.GONE);
                    }, 3000);
                });
            } catch (Exception ex) {
                runOnUiThread(() -> {
                    exportingMp4 = false;
                    progressPill.setVisibility(View.GONE);
                    Toast.makeText(this, "خطای خروجی MP4: " + ex.getMessage(), Toast.LENGTH_LONG).show();
                });
            }
        }).start();
    }

    private void showGlobalLanguageDialog() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        box.setPadding(dp(18), dp(16), dp(18), dp(16));
        box.setBackgroundColor(C_LIGHT_BG);

        TextView head = mkText("انتخاب و دانلود زبان‌های آفلاین", 16, C_LIGHT_TEXT, uiBold);
        head.setPadding(0, 0, 0, dp(12));
        box.addView(head);

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setView(box)
                .setNegativeButton("بستن", null)
                .create();

        TranslateCatalog.Lang curS = TranslateCatalog.find(srcLang);
        TranslateCatalog.Lang curT = TranslateCatalog.find(targetLang);

        TextView btnSrc = mkText("🎙 زبان فیلم (مبدأ):  " + curS.displayLabel(), 12.5f, C_LIGHT_TEXT, uiBold);
        btnSrc.setGravity(Gravity.CENTER);
        btnSrc.setBackground(roundRect(C_LIGHT_SURFACE, C_LIGHT_BORDER, 1, 12));
        LinearLayout.LayoutParams b1 = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(48));
        b1.bottomMargin = dp(10);
        btnSrc.setLayoutParams(b1);
        btnSrc.setOnClickListener(v -> { dialog.dismiss(); showLanguagePackPicker(false); });
        box.addView(btnSrc);

        TextView btnTgt = mkText("🌍 زبان ترجمه زیرنویس:  " + curT.displayLabel(), 12.5f, Color.WHITE, uiBold);
        btnTgt.setGravity(Gravity.CENTER);
        btnTgt.setBackground(roundRect(C_MX_BLUE, 0, 0, 12));
        btnTgt.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(48)));
        btnTgt.setOnClickListener(v -> { dialog.dismiss(); showLanguagePackPicker(true); });
        box.addView(btnTgt);

        dialog.show();
    }

    private void showLanguagePackPicker(boolean isTarget) {
        ScrollView sv = new ScrollView(this);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        box.setPadding(dp(14), dp(12), dp(14), dp(12));
        box.setBackgroundColor(C_LIGHT_BG);
        sv.addView(box);

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle(isTarget ? "🌍 زبان ترجمه زیرنویس (~10 MB)" : "🎙 زبان فیلم مبدأ (~10 MB)")
                .setView(sv)
                .setNegativeButton("بستن", null)
                .create();

        String currentCode = isTarget ? targetLang : srcLang;

        for (final TranslateCatalog.Lang lang : TranslateCatalog.ALL) {
            final boolean ready = isTarget
                    ? TranslateCatalog.isTargetReady(this, lang.code)
                    : TranslateCatalog.isSourceReady(this, lang.code);
            final boolean active = lang.code.equalsIgnoreCase(currentCode);

            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(12), dp(10), dp(12), dp(10));
            row.setBackground(roundRect(active ? Color.parseColor("#EFF6FF") : C_LIGHT_SURFACE,
                    active ? C_MX_BLUE : C_LIGHT_BORDER, active ? 2 : 1, 12));
            LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            rLp.bottomMargin = dp(6);
            row.setLayoutParams(rLp);

            TextView lbl = mkText(lang.displayLabel(), 12.5f, C_LIGHT_TEXT, uiBold);
            lbl.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            row.addView(lbl);

            final TextView actBtn = mkText(
                    active ? "فعال ✓" : (ready ? "آفلاین ✓" : "⬇ دانلود ~10MB"),
                    10.5f,
                    active ? Color.WHITE : (ready ? C_MX_GREEN : C_LIGHT_TEXT),
                    uiBold);
            actBtn.setPadding(dp(10), dp(5), dp(10), dp(5));
            actBtn.setBackground(roundRect(active ? C_MX_BLUE : C_LIGHT_BG,
                    active ? 0 : C_LIGHT_BORDER, active ? 0 : 1, 10));
            row.addView(actBtn);

            View.OnClickListener onPick = v -> {
                boolean isNowReady = isTarget
                        ? TranslateCatalog.isTargetReady(this, lang.code)
                        : TranslateCatalog.isSourceReady(this, lang.code);
                if (isNowReady) {
                    applyPickedLanguage(lang.code, isTarget);
                    dialog.dismiss();
                } else {
                    actBtn.setEnabled(false);
                    actBtn.setText("0%");
                    TranslateCatalog.downloadPack(this, lang.code, isTarget, new TranslateCatalog.DownloadListener() {
                        @Override public void onProgress(int percent) { runOnUiThread(() -> actBtn.setText(percent + "%")); }
                        @Override public void onComplete() {
                            runOnUiThread(() -> {
                                applyPickedLanguage(lang.code, isTarget);
                                Toast.makeText(MoviePlayerActivity.this, lang.displayLabel() + " دانلود و فعال شد ✅", Toast.LENGTH_LONG).show();
                                dialog.dismiss();
                            });
                        }
                        @Override public void onError(String message) {
                            runOnUiThread(() -> {
                                actBtn.setEnabled(true);
                                actBtn.setText("تلاش مجدد");
                                Toast.makeText(MoviePlayerActivity.this, "خطای دانلود: " + message, Toast.LENGTH_LONG).show();
                            });
                        }
                    });
                }
            };
            row.setOnClickListener(onPick);
            actBtn.setOnClickListener(onPick);
            box.addView(row);
        }
        dialog.show();
    }

    private void applyPickedLanguage(String code, boolean isTarget) {
        if (isTarget) {
            targetLang = code;
            synchronized (subItems) { for (SubItem it : subItems) it.trans = ""; }
            refreshBadges();
            persistSessionAsync();
            triggerImmediateTranslation();
        } else {
            srcLang = code;
            refreshBadges();
            persistSessionAsync();
            ModelCatalog.LangPack asrPack = ModelCatalog.findByCode(code);
            if (!ModelCatalog.isAvailableOffline(this, asrPack)) {
                Toast.makeText(this, "در حال دانلود مدل گفتار " + asrPack.nativeName + "...", Toast.LENGTH_LONG).show();
                ModelCatalog.downloadModel(this, asrPack, new ModelCatalog.DownloadListener() {
                    @Override public void onProgress(int p, long d, long t) {}
                    @Override public void onComplete(File f) {
                        runOnUiThread(() -> Toast.makeText(MoviePlayerActivity.this, "مدل گفتار " + asrPack.nativeName + " آماده شد ✅", Toast.LENGTH_SHORT).show());
                    }
                    @Override public void onError(String m) {
                        runOnUiThread(() -> Toast.makeText(MoviePlayerActivity.this, "خطا در دانلود مدل گفتار: " + m, Toast.LENGTH_LONG).show());
                    }
                });
            }
        }
    }

    private void showSettingsDialog() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        box.setPadding(dp(20), dp(16), dp(20), dp(16));
        box.setBackgroundColor(C_LIGHT_BG);

        final TextView fLbl = mkText("اندازه فونت زیرنویس: " + (int) subFontSp, 12.5f, C_LIGHT_TEXT, uiBold);
        box.addView(fLbl);
        SeekBar fontSeek = new SeekBar(this);
        fontSeek.setMax(16);
        fontSeek.setProgress(Math.max(0, Math.min(16, (int) (subFontSp - 14))));
        fontSeek.setProgressTintList(ColorStateList.valueOf(C_MX_BLUE));
        fontSeek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar sb, int p, boolean u) { fLbl.setText("اندازه فونت زیرنویس: " + (14 + p)); }
            @Override public void onStartTrackingTouch(SeekBar sb) {}
            @Override public void onStopTrackingTouch(SeekBar sb) {}
        });
        box.addView(fontSeek);

        final TextView hLbl = mkText("\nارتفاع زیرنویس از پایین: " + subBottomDp + "dp", 12.5f, C_LIGHT_TEXT, uiBold);
        box.addView(hLbl);
        SeekBar heightSeek = new SeekBar(this);
        heightSeek.setMax(220);
        heightSeek.setProgress(Math.max(0, Math.min(220, subBottomDp - 40)));
        heightSeek.setProgressTintList(ColorStateList.valueOf(C_MX_BLUE));
        heightSeek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar sb, int p, boolean u) {
                subBottomDp = 40 + p;
                hLbl.setText("\nارتفاع زیرنویس از پایین: " + subBottomDp + "dp");
                applySubtitlePadding();
            }
            @Override public void onStartTrackingTouch(SeekBar sb) {}
            @Override public void onStopTrackingTouch(SeekBar sb) {}
        });
        box.addView(heightSeek);

        CheckBox informalCb = new CheckBox(this);
        informalCb.setText("لحن محاوره‌ای سینمایی (پیشنهادی)");
        informalCb.setTextColor(C_LIGHT_TEXT);
        informalCb.setChecked(informalTone);
        box.addView(informalCb);

        CheckBox dualCb = new CheckBox(this);
        dualCb.setText("نمایش دوزبانه (ترجمه + متن اصلی زیرش)");
        dualCb.setTextColor(C_LIGHT_TEXT);
        dualCb.setChecked(showDual);
        box.addView(dualCb);

        new AlertDialog.Builder(this)
                .setTitle("تنظیمات پلیر")
                .setView(box)
                .setPositiveButton("ذخیره", (d, w) -> {
                    boolean toneChanged = (informalTone != informalCb.isChecked());
                    informalTone = informalCb.isChecked();
                    showDual = dualCb.isChecked();
                    subFontSp = 14f + fontSeek.getProgress();
                    subBottomDp = 40 + heightSeek.getProgress();
                    applySubtitlePadding();
                    refreshBadges();
                    persistSessionAsync();
                    Toast.makeText(this, "ذخیره شد ✓", Toast.LENGTH_SHORT).show();
                    if (toneChanged && !subItems.isEmpty()) {
                        synchronized (subItems) { for (SubItem it : subItems) it.trans = ""; }
                        triggerImmediateTranslation();
                    }
                })
                .setNegativeButton("انصراف", null)
                .show();
    }

    private void showSubtitlesListDialog() {
        ScrollView sv = new ScrollView(this);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        box.setPadding(dp(14), dp(12), dp(14), dp(12));
        box.setBackgroundColor(C_LIGHT_BG);
        sv.addView(box);

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("زیرنویس‌ها (" + subItems.size() + ")")
                .setView(sv)
                .setNegativeButton("بستن", null)
                .create();

        synchronized (subItems) {
            if (subItems.isEmpty()) {
                TextView emp = mkText("هنوز زیرنویسی ساخته نشده است.", 13, C_LIGHT_MUTED, uiReg);
                emp.setPadding(dp(10), dp(20), dp(10), dp(20));
                box.addView(emp);
            } else {
                for (SubItem it : subItems) {
                    LinearLayout row = new LinearLayout(this);
                    row.setOrientation(LinearLayout.VERTICAL);
                    row.setPadding(dp(12), dp(9), dp(12), dp(9));
                    row.setBackground(roundRect(C_LIGHT_SURFACE, C_LIGHT_BORDER, 1, 12));
                    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    lp.bottomMargin = dp(6);
                    row.setLayoutParams(lp);

                    row.addView(mkText(fmtClock((int) it.start) + " – " + fmtClock((int) it.end), 10.5f, C_MX_BLUE, uiBold));
                    String main = (it.trans != null && !it.trans.isEmpty()) ? it.trans : it.orig;
                    row.addView(mkText(main, 13, C_LIGHT_TEXT, uiBold));
                    if (it.trans != null && !it.trans.isEmpty() && !it.trans.equals(it.orig)) {
                        row.addView(mkText(it.orig, 11, C_LIGHT_MUTED, uiReg));
                    }
                    row.setOnClickListener(v -> {
                        if (videoUri != null) {
                            int ms = (int) Math.max(0, it.start * 1000.0);
                            videoView.seekTo(ms);
                            savedPosMs = ms;
                        }
                        dialog.dismiss();
                    });
                    box.addView(row);
                }
            }
        }
        dialog.show();
    }

    private List<SubItem> groupWordsIntoSentences(String json, double offsetSec) throws Exception {
        JSONArray arr = new JSONArray(json);
        List<SubItem> lines = new ArrayList<>();
        StringBuilder curText = new StringBuilder();
        double curStart = 0, curEnd = 0;
        int curWords = 0;
        for (int i = 0; i < arr.length(); i++) {
            JSONObject o = arr.getJSONObject(i);
            String w = o.getString("text").trim();
            if (w.isEmpty()) continue;
            double s = o.getDouble("start") + offsetSec;
            double e = o.getDouble("end") + offsetSec;
            if (curWords > 0) {
                double gap = s - curEnd;
                String prev = curText.toString();
                boolean punct = prev.endsWith(".") || prev.endsWith("?") || prev.endsWith("!") || prev.endsWith("؟");
                if (gap >= 0.72 || (punct && curWords >= 2) || curWords >= 10 || (e - curStart) > 4.8) {
                    lines.add(new SubItem(curStart, curEnd, curText.toString().trim()));
                    curText.setLength(0);
                    curWords = 0;
                }
            }
            if (curWords == 0) curStart = s;
            if (curWords > 0) curText.append(' ');
            curText.append(w);
            curEnd = e;
            curWords++;
        }
        if (curWords > 0) lines.add(new SubItem(curStart, curEnd, curText.toString().trim()));
        return lines;
    }

    private List<SubItem> parseSrt(String srt) {
        List<SubItem> out = new ArrayList<>();
        Pattern ts = Pattern.compile("(\\d+):(\\d+):(\\d+)[,.](\\d+)\\s*-->\\s*(\\d+):(\\d+):(\\d+)[,.](\\d+)");
        for (String block : srt.split("\\r?\\n\\r?\\n+")) {
            String[] rows = block.trim().split("\\r?\\n");
            if (rows.length < 2) continue;
            Matcher m = null;
            int ti = 0;
            for (int i = 0; i < Math.min(2, rows.length); i++) {
                Matcher mm = ts.matcher(rows[i]);
                if (mm.find()) { m = mm; ti = i; break; }
            }
            if (m == null) continue;
            double s = Integer.parseInt(m.group(1)) * 3600 + Integer.parseInt(m.group(2)) * 60
                    + Integer.parseInt(m.group(3)) + Integer.parseInt(m.group(4)) / 1000.0;
            double e = Integer.parseInt(m.group(5)) * 3600 + Integer.parseInt(m.group(6)) * 60
                    + Integer.parseInt(m.group(7)) + Integer.parseInt(m.group(8)) / 1000.0;
            StringBuilder txt = new StringBuilder();
            for (int i = ti + 1; i < rows.length; i++) {
                if (txt.length() > 0) txt.append(' ');
                txt.append(rows[i].trim());
            }
            if (txt.length() > 0) out.add(new SubItem(s, e, txt.toString()));
        }
        return out;
    }

    private void shareSrt() {
        if (subItems.isEmpty()) {
            Toast.makeText(this, "زیرنویسی برای ذخیره وجود ندارد", Toast.LENGTH_SHORT).show();
            return;
        }
        StringBuilder sb = new StringBuilder();
        synchronized (subItems) {
            for (int i = 0; i < subItems.size(); i++) {
                SubItem it = subItems.get(i);
                String t = (it.trans != null && !it.trans.isEmpty()) ? it.trans : it.orig;
                sb.append(i + 1).append('\n')
                        .append(fmtSrtTs(it.start)).append(" --> ").append(fmtSrtTs(it.end)).append('\n')
                        .append(t).append("\n\n");
            }
        }
        Intent i = new Intent(Intent.ACTION_SEND);
        i.setType("text/plain");
        i.putExtra(Intent.EXTRA_TEXT, sb.toString());
        startActivity(Intent.createChooser(i, "ذخیره و اشتراک SRT"));
    }

    private String readUriText(Uri u) throws Exception {
        StringBuilder sb = new StringBuilder();
        try (InputStream is = getContentResolver().openInputStream(u);
             BufferedReader br = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8))) {
            String line;
            while ((line = br.readLine()) != null) sb.append(line).append('\n');
        }
        return sb.toString();
    }

    private File ensureAsset(String assetName, String outName) throws Exception {
        File out = new File(getFilesDir(), outName);
        if (out.exists() && out.length() > 1000) return out;
        File tmp = new File(getFilesDir(), outName + ".tmp");
        try (InputStream is = getAssets().open(assetName);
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

    private File ensureDecompressedFile(File gzFile, File out) throws Exception {
        if (out.exists() && out.length() > 1000) return out;
        File tmp = new File(out.getParentFile(), out.getName() + ".tmp");
        try (InputStream is = new FileInputStream(gzFile);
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

    private static String fmtClock(int sec) {
        int h = sec / 3600;
        int m = (sec % 3600) / 60;
        int s = sec % 60;
        if (h > 0) return String.format(Locale.US, "%d:%02d:%02d", h, m, s);
        return String.format(Locale.US, "%02d:%02d", m, s);
    }

    private static String fmtSrtTs(double sec) {
        long ms = Math.round(Math.max(0, sec) * 1000);
        long h = ms / 3600000; ms %= 3600000;
        long m = ms / 60000; ms %= 60000;
        long s = ms / 1000; ms %= 1000;
        return String.format(Locale.US, "%02d:%02d:%02d,%03d", h, m, s, ms);
    }

    // === MX PLAYER CIRCULAR GLASS & ICON HELPERS ===

    private TextView mkText(String txt, float sp, int color, Typeface tf) {
        TextView tv = new TextView(this);
        tv.setText(txt);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        tv.setTextColor(color);
        tv.setTypeface(tf);
        tv.setIncludeFontPadding(false);
        return tv;
    }

    private TextView makeMxCircleBtn(String txt, float sp) {
        TextView tv = mkText(txt, sp, Color.WHITE, uiBold);
        tv.setGravity(Gravity.CENTER);
        tv.setBackground(circleBg(Color.argb(145, 22, 24, 28), Color.argb(45, 255, 255, 255), 1));
        addPressAnim(tv);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(44), dp(44));
        lp.setMargins(dp(5), 0, dp(5), 0);
        tv.setLayoutParams(lp);
        return tv;
    }

    private TextView makeBottomIcon(String txt, float sp) {
        TextView tv = mkText(txt, sp, Color.WHITE, uiBold);
        tv.setGravity(Gravity.CENTER);
        tv.setPadding(dp(4), dp(6), dp(4), dp(6));
        addPressAnim(tv);
        tv.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        return tv;
    }

    private GradientDrawable circleBg(int fill, int stroke, int strokeDp) {
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.OVAL);
        d.setColor(fill);
        if (strokeDp > 0 && stroke != 0) d.setStroke(dp(strokeDp), stroke);
        return d;
    }

    private GradientDrawable roundRect(int fill, int stroke, int strokeDp, int radDp) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(fill);
        d.setCornerRadius(dp(radDp));
        if (strokeDp > 0 && stroke != 0) d.setStroke(dp(strokeDp), stroke);
        return d;
    }

    private void addPressAnim(View v) {
        v.setOnTouchListener((view, event) -> {
            if (event.getAction() == MotionEvent.ACTION_DOWN) {
                view.animate().scaleX(0.94f).scaleY(0.94f).alpha(0.8f).setDuration(70).start();
            } else if (event.getAction() == MotionEvent.ACTION_UP || event.getAction() == MotionEvent.ACTION_CANCEL) {
                view.animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(100).start();
            }
            return false;
        });
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        cancelFlag.set(true);
        stopCountdownOverlay();
        handler.removeCallbacks(ticker);
        handler.removeCallbacks(autoHideHud);
        handler.removeCallbacks(hideGestureHud);
        handler.removeCallbacks(hideUnlockBtn);
        if (nativeHandle != 0) {
            TinyAsrNative.nativeFree(nativeHandle);
            nativeHandle = 0;
        }
        if (translateHandle != 0) {
            TinyTranslateNative.nativeFree(translateHandle);
            translateHandle = 0;
        }
    }
}
