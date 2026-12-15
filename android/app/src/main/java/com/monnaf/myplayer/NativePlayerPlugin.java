package com.monnaf.myplayer;

import android.app.Activity;
import android.content.Intent;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.provider.OpenableColumns;
import android.util.Base64;

import androidx.activity.result.ActivityResult;

import com.getcapacitor.JSArray;
import com.getcapacitor.JSObject;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.ActivityCallback;
import com.getcapacitor.annotation.CapacitorPlugin;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

@CapacitorPlugin(name = "NativePlayer")
public class NativePlayerPlugin extends Plugin {

    @PluginMethod
    public void pickVideos(PluginCall call) {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("*/*");
        intent.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{"video/*"});
        intent.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
        startActivityForResult(call, intent, "pickVideosResult");
    }

    @ActivityCallback
    private void pickVideosResult(PluginCall call, ActivityResult result) {
        if (call == null) return;
        if (result.getResultCode() != Activity.RESULT_OK || result.getData() == null) {
            call.resolve(new JSObject().put("items", new JSArray()));
            return;
        }
        List<Uri> uris = new ArrayList<>();
        Intent data = result.getData();
        if (data.getClipData() != null) {
            for (int i = 0; i < data.getClipData().getItemCount(); i++) {
                uris.add(data.getClipData().getItemAt(i).getUri());
            }
        } else if (data.getData() != null) {
            uris.add(data.getData());
        }
        new Thread(() -> {
            try {
                JSArray items = new JSArray();
                File dir = new File(getContext().getFilesDir(), "videos");
                if (!dir.exists()) dir.mkdirs();
                for (Uri uri : uris) {
                    String name = queryName(uri);
                    File out = new File(dir, System.currentTimeMillis() + "_" + name);
                    long size = copyUri(uri, out);
                    JSObject item = new JSObject();
                    item.put("name", name);
                    item.put("path", out.getAbsolutePath());
                    item.put("size", size);
                    addThumbAndDuration(item, Uri.fromFile(out));
                    items.put(item);
                }
                JSObject ret = new JSObject();
                ret.put("items", items);
                call.resolve(ret);
            } catch (Exception e) {
                call.reject("ভিডিও যোগ করা যায়নি: " + e.getMessage());
            }
        }).start();
    }

    @PluginMethod
    public void pickSubtitle(PluginCall call) {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("*/*");
        startActivityForResult(call, intent, "pickSubtitleResult");
    }

    @ActivityCallback
    private void pickSubtitleResult(PluginCall call, ActivityResult result) {
        if (call == null) return;
        if (result.getResultCode() != Activity.RESULT_OK || result.getData() == null
                || result.getData().getData() == null) {
            call.resolve(new JSObject());
            return;
        }
        Uri uri = result.getData().getData();
        new Thread(() -> {
            try {
                File dir = new File(getContext().getFilesDir(), "subs");
                if (!dir.exists()) dir.mkdirs();
                String name = queryName(uri);
                File out = new File(dir, System.currentTimeMillis() + "_" + name);
                copyUri(uri, out);
                JSObject ret = new JSObject();
                ret.put("name", name);
                ret.put("path", out.getAbsolutePath());
                call.resolve(ret);
            } catch (Exception e) {
                call.reject("সাবটাইটেল যোগ করা যায়নি: " + e.getMessage());
            }
        }).start();
    }

    @PluginMethod
    public void play(PluginCall call) {
        String path = call.getString("path");
        if (path == null || (!path.startsWith("content://") && !new File(path).exists())) {
            call.reject("ভিডিও ফাইল পাওয়া যায়নি");
            return;
        }
        Intent intent = new Intent(getContext(), PlayerActivity.class);
        intent.putExtra("path", path);
        intent.putExtra("subPath", call.getString("subPath", ""));
        intent.putExtra("title", call.getString("title", ""));
        intent.putExtra("startPos", (long) (call.getDouble("startPos", 0.0) * 1000));
        startActivityForResult(call, intent, "playResult");
    }

    @ActivityCallback
    private void playResult(PluginCall call, ActivityResult result) {
        if (call == null) return;
        JSObject ret = new JSObject();
        if (result.getData() != null) {
            ret.put("position", result.getData().getLongExtra("position", 0) / 1000.0);
            ret.put("duration", result.getData().getLongExtra("duration", 0) / 1000.0);
        }
        call.resolve(ret);
    }

    @PluginMethod
    public void deleteFile(PluginCall call) {
        String path = call.getString("path");
        if (path != null && !path.startsWith("content://")) {
            File f = new File(path);
            if (f.exists()) f.delete();
        }
        call.resolve();
    }

    private String queryName(Uri uri) {
        String name = "video.mp4";
        try (Cursor c = getContext().getContentResolver()
                .query(uri, null, null, null, null)) {
            if (c != null && c.moveToFirst()) {
                int idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                if (idx >= 0 && c.getString(idx) != null) name = c.getString(idx);
            }
        } catch (Exception ignored) {}
        return name.replaceAll("[\\\\/:*?\"<>|]", "_");
    }

    private long copyUri(Uri uri, File out) throws Exception {
        long total = 0;
        try (InputStream in = getContext().getContentResolver().openInputStream(uri);
             FileOutputStream fos = new FileOutputStream(out)) {
            byte[] buf = new byte[1024 * 256];
            int n;
            while ((n = in.read(buf)) > 0) {
                fos.write(buf, 0, n);
                total += n;
            }
        }
        return total;
    }

    private void persist(Uri uri) {
        try {
            getContext().getContentResolver().takePersistableUriPermission(uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION);
        } catch (Exception ignored) {}
    }

    private long querySize(Uri uri) {
        try (Cursor c = getContext().getContentResolver()
                .query(uri, null, null, null, null)) {
            if (c != null && c.moveToFirst()) {
                int idx = c.getColumnIndex(OpenableColumns.SIZE);
                if (idx >= 0) return c.getLong(idx);
            }
        } catch (Exception ignored) {}
        return 0;
    }

    private void addThumbAndDuration(JSObject item, Uri uri) {
        MediaMetadataRetriever r = new MediaMetadataRetriever();
        try {
            r.setDataSource(getContext(), uri);
            String dur = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION);
            if (dur != null) item.put("dur", Long.parseLong(dur) / 1000.0);
            Bitmap bmp = r.getFrameAtTime(2000000, MediaMetadataRetriever.OPTION_CLOSEST_SYNC);
            if (bmp != null) {
                Bitmap small = Bitmap.createScaledBitmap(bmp, 192, 112, true);
                ByteArrayOutputStream baos = new ByteArrayOutputStream();
                small.compress(Bitmap.CompressFormat.JPEG, 65, baos);
                item.put("thumb", "data:image/jpeg;base64,"
                        + Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP));
            }
        } catch (Exception ignored) {
        } finally {
            try { r.release(); } catch (Exception ignored) {}
        }
    }
}
