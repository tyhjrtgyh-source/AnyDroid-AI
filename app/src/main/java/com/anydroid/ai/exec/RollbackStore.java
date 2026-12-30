package com.anydroid.ai.exec;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import org.json.JSONObject;

public class RollbackStore {
    private static final int MAX_SNAPSHOTS = 30;
    private final File dir;

    public static final class Snapshot {
        public final String id;
        public final String targetPath;
        public final long createdAt;

        public Snapshot(String id, String targetPath, long createdAt) {
            this.id = id;
            this.targetPath = targetPath;
            this.createdAt = createdAt;
        }
    }

    public RollbackStore(File backupDir) {
        this.dir = backupDir;
        if (!dir.exists()) {
            dir.mkdirs();
        }
    }

    public synchronized Snapshot saveSnapshot(String targetPath, String originalContent) throws Exception {
        long now = System.currentTimeMillis();
        String stamp = new SimpleDateFormat("yyyyMMdd_HHmmss_SSS", Locale.US).format(new Date(now));
        String safeName = sanitizeName(targetPath);
        String id = stamp + "_" + safeName;

        JSONObject meta = new JSONObject();
        meta.put("id", id);
        meta.put("targetPath", targetPath != null ? targetPath : "");
        meta.put("createdAt", now);
        meta.put("content", originalContent != null ? originalContent : "");

        File out = new File(dir, id + ".json");
        try (FileOutputStream fos = new FileOutputStream(out)) {
            fos.write(meta.toString().getBytes(StandardCharsets.UTF_8));
        }
        pruneOld();
        return new Snapshot(id, targetPath, now);
    }

    public synchronized List<Snapshot> listSnapshots() {
        List<Snapshot> list = new ArrayList<>();
        File[] files = dir.listFiles();
        if (files == null) return list;
        Arrays.sort(files, new Comparator<File>() {
            @Override
            public int compare(File a, File b) {
                return Long.compare(b.lastModified(), a.lastModified());
            }
        });
        for (File f : files) {
            if (!f.getName().endsWith(".json")) continue;
            try {
                JSONObject obj = new JSONObject(readFileText(f));
                list.add(new Snapshot(
                        obj.optString("id", f.getName().replace(".json", "")),
                        obj.optString("targetPath", ""),
                        obj.optLong("createdAt", f.lastModified())));
            } catch (Throwable ignored) {
            }
        }
        return list;
    }

    public synchronized Snapshot findSnapshot(String id) {
        File f = new File(dir, id + ".json");
        if (!f.exists()) return null;
        try {
            JSONObject obj = new JSONObject(readFileText(f));
            return new Snapshot(obj.optString("id", id), obj.optString("targetPath", ""), obj.optLong("createdAt", 0L));
        } catch (Throwable t) {
            return null;
        }
    }

    public synchronized String readSnapshotContent(String id) {
        File f = new File(dir, id + ".json");
        if (!f.exists()) return null;
        try {
            JSONObject obj = new JSONObject(readFileText(f));
            return obj.optString("content", "");
        } catch (Throwable t) {
            return null;
        }
    }

    private void pruneOld() {
        File[] files = dir.listFiles();
        if (files == null || files.length <= MAX_SNAPSHOTS) return;
        Arrays.sort(files, new Comparator<File>() {
            @Override
            public int compare(File a, File b) {
                return Long.compare(b.lastModified(), a.lastModified());
            }
        });
        for (int i = MAX_SNAPSHOTS; i < files.length; i++) {
            files[i].delete();
        }
    }

    private static String sanitizeName(String path) {
        if (path == null || path.isEmpty()) return "file";
        int idx = path.lastIndexOf('/');
        String base = idx >= 0 && idx + 1 < path.length() ? path.substring(idx + 1) : path;
        return base.replaceAll("[^A-Za-z0-9._-]", "_");
    }

    private static String readFileText(File f) throws Exception {
        byte[] buf = new byte[(int) Math.min(f.length(), 1024 * 1024)];
        try (FileInputStream fis = new FileInputStream(f)) {
            int n = fis.read(buf);
            return n > 0 ? new String(buf, 0, n, StandardCharsets.UTF_8) : "";
        }
    }
}
