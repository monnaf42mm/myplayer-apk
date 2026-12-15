package com.monnaf.myplayer;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.SharedPreferences;
import android.graphics.Typeface;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.graphics.Color;
import android.media.AudioManager;
import android.net.Uri;
import android.os.Bundle;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.OptIn;
import androidx.media3.common.C;
import androidx.media3.common.MediaItem;
import androidx.media3.common.MimeTypes;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.media3.common.text.Cue;
import androidx.media3.exoplayer.DefaultRenderersFactory;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.ui.CaptionStyleCompat;
import androidx.media3.ui.AspectRatioFrameLayout;
import androidx.media3.ui.SubtitleView;
import androidx.media3.ui.PlayerView;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Collections;

public class PlayerActivity extends Activity {
    private ExoPlayer player;
    private PlayerView playerView;
    private TextView gestureMsg;
    private AudioManager audio;
    private float brightness = 0.7f;
    private boolean landscape = true;
    private float downX, downY;
    private float startBright;
    private int startVol;
    private String videoPath;
    private String subPath;
    private boolean retriedNoSub = false;
    private TextView errorMsg;
    private LinearLayout bar;
    private final android.os.Handler handler = new android.os.Handler(android.os.Looper.getMainLooper());
    private boolean longPressing = false;
    private boolean moved = false;
    private long downTime = 0;
    private Runnable longPressTask;

    @OptIn(markerClass = UnstableApi.class)
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);
        audio = (AudioManager) getSystemService(Context.AUDIO_SERVICE);

        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Color.BLACK);

        playerView = new PlayerView(this);
        playerView.setKeepScreenOn(true);
        playerView.setShowNextButton(false);
        playerView.setShowPreviousButton(false);
        playerView.setControllerShowTimeoutMs(3500);
        root.addView(playerView, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT));

        // Top control buttons: rotate, brightness, volume
        bar = new LinearLayout(this);
        bar.setVisibility(View.GONE);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.END);
        bar.setPadding(16, 16, 16, 16);
        bar.addView(makeBtn("🔄", v -> toggleRotate()));
        bar.addView(makeBtn("☀️−", v -> setBrightness(brightness - 0.1f)));
        bar.addView(makeBtn("☀️+", v -> setBrightness(brightness + 0.1f)));
        bar.addView(makeBtn("🔉", v -> stepVolume(-1)));
        bar.addView(makeBtn("🔊", v -> stepVolume(1)));
        bar.addView(makeBtn("CC ⚙", v -> subtitleDialog()));
        bar.addView(makeBtn("⏩", v -> cycleSpeed()));
        bar.addView(makeBtn("▭", v -> cycleAspect()));
        bar.addView(makeBtn("🔁", v -> toggleLoop()));
        FrameLayout.LayoutParams barLp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT);
        barLp.gravity = Gravity.TOP;
        root.addView(bar, barLp);

        gestureMsg = new TextView(this);
        gestureMsg.setTextColor(Color.WHITE);
        gestureMsg.setTextSize(17);
        gestureMsg.setBackgroundColor(0xAA000000);
        gestureMsg.setPadding(36, 18, 36, 18);
        gestureMsg.setVisibility(View.GONE);
        FrameLayout.LayoutParams msgLp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT);
        msgLp.gravity = Gravity.CENTER_HORIZONTAL | Gravity.TOP;
        msgLp.topMargin = 140;
        root.addView(gestureMsg, msgLp);

        errorMsg = new TextView(this);
        errorMsg.setTextColor(Color.WHITE);
        errorMsg.setTextSize(16);
        errorMsg.setGravity(Gravity.CENTER);
        errorMsg.setBackgroundColor(0xCC7F1D1D);
        errorMsg.setPadding(40, 28, 40, 28);
        errorMsg.setVisibility(View.GONE);
        FrameLayout.LayoutParams errLp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT);
        errLp.gravity = Gravity.CENTER;
        root.addView(errorMsg, errLp);

        setContentView(root);
        setBrightness(brightness);
        setupGestures();

        videoPath = getIntent().getStringExtra("path");
        subPath = getIntent().getStringExtra("subPath");
        String path = videoPath;
        long startPos = getIntent().getLongExtra("startPos", 0);

        MediaItem.Builder builder = new MediaItem.Builder()
                .setUri(toUri(path));

        if (subPath != null && !subPath.isEmpty()) {
            subPath = prepareSubtitle(subPath);
            File subFile = new File(subPath);
            if (subPath.startsWith("content://") || subFile.exists()) {
                String lower = subPath.toLowerCase();
                String mime = lower.endsWith(".vtt") ? MimeTypes.TEXT_VTT
                        : (lower.endsWith(".ass") || lower.endsWith(".ssa"))
                        ? MimeTypes.TEXT_SSA : MimeTypes.APPLICATION_SUBRIP;
                MediaItem.SubtitleConfiguration sub =
                        new MediaItem.SubtitleConfiguration.Builder(toUri(subPath))
                                .setMimeType(mime)
                                .setLanguage("bn")
                                .setSelectionFlags(C.SELECTION_FLAG_DEFAULT)
                                .build();
                builder.setSubtitleConfigurations(Collections.singletonList(sub));
            }
        }

        DefaultRenderersFactory renderers = new DefaultRenderersFactory(this)
                .setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_PREFER);
        player = new ExoPlayer.Builder(this, renderers).build();
        player.addListener(new Player.Listener() {
            @Override
            public void onPlayerError(PlaybackException error) {
                if (!retriedNoSub && subPath != null && !subPath.isEmpty()) {
                    retriedNoSub = true;
                    showMsg("সাবটাইটেল ছাড়া আবার চেষ্টা হচ্ছে…");
                    MediaItem plain = MediaItem.fromUri(toUri(videoPath));
                    player.setMediaItem(plain);
                    player.prepare();
                    player.setPlayWhenReady(true);
                    return;
                }
                errorMsg.setText("❌ ভিডিও চলছে না\n" + error.getErrorCodeName()
                        + "\nফাইলটা মুছে File Manager থেকে আবার যোগ করে দেখো।"
                        + "\nতাতেও না চললে এই ফাইলের কোডেক ফোনে সাপোর্ট করে না।");
                errorMsg.setVisibility(View.VISIBLE);
            }
        });
        applySubtitleStyle();
        player.setTrackSelectionParameters(player.getTrackSelectionParameters()
                .buildUpon()
                .setPreferredTextLanguage("bn")
                .setSelectUndeterminedTextLanguage(true)
                .build());
        playerView.setPlayer(player);
        if (subPath == null || subPath.isEmpty()) {
            showMsg("⚠ এই ভিডিওতে সাবটাইটেল যোগ করা নেই — CC বাটনে যোগ করো");
        }
        player.setMediaItem(builder.build());
        player.prepare();
        if (startPos > 0) player.seekTo(startPos);
        player.setPlayWhenReady(true);
    }

    private Button makeBtn(String text, View.OnClickListener listener) {
        Button b = new Button(this);
        b.setText(text);
        b.setTextColor(Color.WHITE);
        b.setTextSize(15);
        b.setBackgroundColor(0x66000000);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMargins(6, 0, 6, 0);
        b.setLayoutParams(lp);
        b.setOnClickListener(listener);
        return b;
    }

    private void toggleRotate() {
        landscape = !landscape;
        setRequestedOrientation(landscape
                ? ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                : ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT);
        showMsg(landscape ? "🔄 Landscape" : "🔄 Portrait");
    }

    private void setBrightness(float value) {
        brightness = Math.max(0.02f, Math.min(1f, value));
        WindowManager.LayoutParams lp = getWindow().getAttributes();
        lp.screenBrightness = brightness;
        getWindow().setAttributes(lp);
        showMsg("☀️ Brightness " + Math.round(brightness * 100) + "%");
    }

    private void stepVolume(int dir) {
        audio.adjustStreamVolume(AudioManager.STREAM_MUSIC,
                dir > 0 ? AudioManager.ADJUST_RAISE : AudioManager.ADJUST_LOWER, 0);
        int cur = audio.getStreamVolume(AudioManager.STREAM_MUSIC);
        int max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
        showMsg("🔊 Volume " + Math.round(cur * 100f / Math.max(1, max)) + "%");
    }

    private void showMsg(String text) {
        gestureMsg.setText(text);
        gestureMsg.setVisibility(View.VISIBLE);
        gestureMsg.removeCallbacks(hideMsg);
        gestureMsg.postDelayed(hideMsg, 900);
    }

    private final Runnable hideMsg = () -> gestureMsg.setVisibility(View.GONE);

    private void setupGestures() {
        playerView.setOnTouchListener((v, e) -> {
            switch (e.getAction()) {
                case MotionEvent.ACTION_DOWN:
                    downX = e.getX();
                    downY = e.getY();
                    moved = false;
                    longPressing = false;
                    downTime = System.currentTimeMillis();
                    startBright = brightness;
                    startVol = audio.getStreamVolume(AudioManager.STREAM_MUSIC);
                    longPressTask = () -> {
                        if (!moved && player != null) {
                            longPressing = true;
                            player.setPlaybackSpeed(2f);
                            showMsg("⏩ 2x স্পিড (ধরে রাখো)");
                        }
                    };
                    handler.postDelayed(longPressTask, 450);
                    return false;
                case MotionEvent.ACTION_MOVE:
                    float dx = e.getX() - downX;
                    float dy = downY - e.getY();
                    if (Math.abs(dy) > 40 || Math.abs(dx) > 40) {
                        moved = true;
                        if (longPressTask != null) handler.removeCallbacks(longPressTask);
                    }
                    if (Math.abs(dy) > Math.abs(dx) && Math.abs(dy) > 40) {
                        if (downX < v.getWidth() / 2f) {
                            setBrightness(startBright + dy / 700f);
                        } else {
                            int max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
                            int vol = Math.round(startVol + dy / 320f * max);
                            vol = Math.max(0, Math.min(max, vol));
                            audio.setStreamVolume(AudioManager.STREAM_MUSIC, vol, 0);
                            showMsg("🔊 Volume " + Math.round(vol * 100f / Math.max(1, max)) + "%");
                        }
                        return true;
                    }
                    return false;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    if (longPressTask != null) handler.removeCallbacks(longPressTask);
                    if (longPressing) {
                        longPressing = false;
                        if (player != null) player.setPlaybackSpeed(speeds[speedIdx]);
                        showMsg("⏩ স্পিড " + speeds[speedIdx] + "x");
                        return true;
                    }
                    if (!moved && System.currentTimeMillis() - downTime < 300) {
                        bar.setVisibility(bar.getVisibility() == View.VISIBLE
                                ? View.GONE : View.VISIBLE);
                    }
                    return false;
                default:
                    return false;
            }
        });
    }

    private Uri toUri(String path) {
        return path.startsWith("content://") ? Uri.parse(path)
                : Uri.fromFile(new File(path));
    }

    private String prepareSubtitle(String path) {
        try {
            byte[] buf = new byte[4_000_000];
            int total = 0;
            try (java.io.InputStream in = path.startsWith("content://")
                    ? getContentResolver().openInputStream(Uri.parse(path))
                    : new FileInputStream(new File(path))) {
                int n;
                while (total < buf.length && (n = in.read(buf, total, buf.length - total)) > 0) {
                    total += n;
                }
                if (total <= 0) return path;
            }
            byte[] exact = new byte[total];
            System.arraycopy(buf, 0, exact, 0, total);
            buf = exact;
            String text = new String(buf, StandardCharsets.UTF_8);
            String trimmed = text.trim();
            boolean isVtt = trimmed.startsWith("WEBVTT");
            boolean looksSrt = text.contains(" --> ") && text.contains(",");
            if (path.startsWith("content://") && isVtt) {
                File out = new File(getCacheDir(), "subtitle.vtt");
                try (FileOutputStream fos = new FileOutputStream(out)) {
                    fos.write(buf);
                }
                return out.getAbsolutePath();
            }
            if (!isVtt && looksSrt) {
                String converted = "WEBVTT\n\n" + text.replaceAll(
                        "(\\d{2}:\\d{2}:\\d{2}),(\\d{3})", "$1.$2");
                File out = new File(getCacheDir(), "subtitle-converted.vtt");
                try (FileOutputStream fos = new FileOutputStream(out)) {
                    fos.write(converted.getBytes(StandardCharsets.UTF_8));
                }
                return out.getAbsolutePath();
            }
        } catch (Exception ignored) {
        }
        return path;
    }

    private final float[] speeds = {0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f};
    private int speedIdx = 2;

    private void cycleSpeed() {
        speedIdx = (speedIdx + 1) % speeds.length;
        player.setPlaybackSpeed(speeds[speedIdx]);
        showMsg("⏩ স্পিড " + speeds[speedIdx] + "x");
    }

    private int aspectIdx = 0;

    private void cycleAspect() {
        aspectIdx = (aspectIdx + 1) % 3;
        int[] modes = {AspectRatioFrameLayout.RESIZE_MODE_FIT,
                AspectRatioFrameLayout.RESIZE_MODE_FILL,
                AspectRatioFrameLayout.RESIZE_MODE_ZOOM};
        String[] names = {"Fit (পুরো ভিডিও)", "Fill (পর্দা ভরে)", "Zoom (কেটে বড়)"};
        playerView.setResizeMode(modes[aspectIdx]);
        showMsg("▭ " + names[aspectIdx]);
    }

    private void toggleLoop() {
        boolean loop = player.getRepeatMode() != Player.REPEAT_MODE_ONE;
        player.setRepeatMode(loop ? Player.REPEAT_MODE_ONE : Player.REPEAT_MODE_OFF);
        showMsg(loop ? "🔁 Loop চালু" : "🔁 Loop বন্ধ");
    }

    private void applySubtitleStyle() {
        SubtitleView sv = playerView.getSubtitleView();
        if (sv == null) return;
        SharedPreferences prefs = getSharedPreferences("player", MODE_PRIVATE);
        float size = prefs.getFloat("subSize", 0.055f);
        int color = prefs.getInt("subColor", Color.WHITE);
        int bg = prefs.getInt("subBg", 0x99000000);
        boolean on = prefs.getBoolean("subOn", true);
        sv.setVisibility(on ? View.VISIBLE : View.GONE);
        sv.setFractionalTextSize(size);
        sv.setStyle(new CaptionStyleCompat(color, bg, Color.TRANSPARENT,
                CaptionStyleCompat.EDGE_TYPE_OUTLINE, Color.BLACK, Typeface.DEFAULT_BOLD));
    }

    private void subtitleDialog() {
        SharedPreferences prefs = getSharedPreferences("player", MODE_PRIVATE);
        String[] options = {
                "সাবটাইটেল On/Off",
                "আকার: ছোট", "আকার: মাঝারি", "আকার: বড়", "আকার: খুব বড়",
                "রং: সাদা", "রং: হলুদ", "রং: আকাশি", "রং: সবুজ",
                "ব্যাকগ্রাউন্ড: হালকা", "ব্যাকগ্রাউন্ড: গাঢ়", "ব্যাকগ্রাউন্ড: নেই"
        };
        new AlertDialog.Builder(this)
                .setTitle("CC Subtitle Customize")
                .setItems(options, (dialog, which) -> {
                    SharedPreferences.Editor ed = prefs.edit();
                    switch (which) {
                        case 0: ed.putBoolean("subOn", !prefs.getBoolean("subOn", true)); break;
                        case 1: ed.putFloat("subSize", 0.04f); break;
                        case 2: ed.putFloat("subSize", 0.055f); break;
                        case 3: ed.putFloat("subSize", 0.07f); break;
                        case 4: ed.putFloat("subSize", 0.09f); break;
                        case 5: ed.putInt("subColor", Color.WHITE); break;
                        case 6: ed.putInt("subColor", Color.YELLOW); break;
                        case 7: ed.putInt("subColor", Color.CYAN); break;
                        case 8: ed.putInt("subColor", Color.GREEN); break;
                        case 9: ed.putInt("subBg", 0x55000000); break;
                        case 10: ed.putInt("subBg", 0xCC000000); break;
                        case 11: ed.putInt("subBg", Color.TRANSPARENT); break;
                    }
                    ed.apply();
                    applySubtitleStyle();
                    showMsg("CC সেটিং সেভ হয়েছে ✓");
                })
                .setNegativeButton("বন্ধ", null)
                .show();
    }

    private void saveResult() {
        if (player == null) return;
        Intent data = new Intent();
        data.putExtra("position", player.getCurrentPosition());
        long dur = player.getDuration();
        data.putExtra("duration", dur == C.TIME_UNSET ? 0 : dur);
        setResult(RESULT_OK, data);
    }

    @Override
    protected void onPause() {
        super.onPause();
        saveResult();
        if (player != null) player.setPlayWhenReady(false);
    }

    @Override
    protected void onDestroy() {
        saveResult();
        if (player != null) {
            player.release();
            player = null;
        }
        super.onDestroy();
    }
}
