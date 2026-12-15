package com.monnaf.myplayer;

import android.app.Activity;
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
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.ui.PlayerView;

import java.io.File;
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
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.END);
        bar.setPadding(16, 16, 16, 16);
        bar.addView(makeBtn("🔄", v -> toggleRotate()));
        bar.addView(makeBtn("☀️−", v -> setBrightness(brightness - 0.1f)));
        bar.addView(makeBtn("☀️+", v -> setBrightness(brightness + 0.1f)));
        bar.addView(makeBtn("🔉", v -> stepVolume(-1)));
        bar.addView(makeBtn("🔊", v -> stepVolume(1)));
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

        setContentView(root);
        setBrightness(brightness);
        setupGestures();

        String path = getIntent().getStringExtra("path");
        String subPath = getIntent().getStringExtra("subPath");
        long startPos = getIntent().getLongExtra("startPos", 0);

        MediaItem.Builder builder = new MediaItem.Builder()
                .setUri(Uri.fromFile(new File(path)));

        if (subPath != null && !subPath.isEmpty()) {
            File subFile = new File(subPath);
            if (subFile.exists()) {
                String mime = subPath.toLowerCase().endsWith(".vtt")
                        ? MimeTypes.TEXT_VTT : MimeTypes.APPLICATION_SUBRIP;
                MediaItem.SubtitleConfiguration sub =
                        new MediaItem.SubtitleConfiguration.Builder(Uri.fromFile(subFile))
                                .setMimeType(mime)
                                .setLanguage("bn")
                                .setSelectionFlags(C.SELECTION_FLAG_DEFAULT)
                                .build();
                builder.setSubtitleConfigurations(Collections.singletonList(sub));
            }
        }

        player = new ExoPlayer.Builder(this).build();
        playerView.setPlayer(player);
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
                    startBright = brightness;
                    startVol = audio.getStreamVolume(AudioManager.STREAM_MUSIC);
                    return false;
                case MotionEvent.ACTION_MOVE:
                    float dx = e.getX() - downX;
                    float dy = downY - e.getY();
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
                default:
                    return false;
            }
        });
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
