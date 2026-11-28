package org.splatworks.rsssplat;

import java.io.*;
import java.net.HttpURLConnection;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;

/** Private, bounded on-demand downloads. An epoch prevents cleared/closed jobs restoring files. */
final class AssetCache {
    interface Progress { void update(long bytes, long total); }
    final File directory;
    private final long budget;
    private final Set<HttpURLConnection> connections = new HashSet<>();
    private long epoch;
    private boolean closed;
    AssetCache(File directory, long budget) { this.directory = directory; this.budget = budget; directory.mkdirs(); }
    static String key(String text) throws Exception {
        byte[] hash = MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8));
        StringBuilder out = new StringBuilder(); for (byte value : hash) out.append(String.format(Locale.ROOT, "%02x", value & 255));
        return out.toString();
    }
    synchronized long generation() { return epoch; }
    synchronized boolean current(long value) { return !closed && value == epoch; }
    File obtain(String source, int limit, boolean network, Progress progress) throws Exception {
        final long version = generation();
        File target = new File(directory, key(source) + ".cache");
        synchronized (this) {
            if (!current(version)) throw new IOException("Cancelled");
            if (target.isFile() && target.length() <= limit) { target.setLastModified(System.currentTimeMillis()); return target; }
        }
        File temp = File.createTempFile("download-", ".tmp", directory);
        final HttpURLConnection[] owned = {null};
        try {
            if (source.startsWith("data:image/")) {
                int comma = source.indexOf(',');
                if (comma < 0 || comma > 80 || !source.substring(0, comma).endsWith(";base64") || source.length() > 1024 * 1024) throw new IOException("Invalid inline image");
                String type = source.substring(5, source.indexOf(';'));
                if (!Arrays.asList("image/png", "image/jpeg", "image/gif", "image/webp").contains(type)) throw new IOException("Unsupported inline image");
                byte[] bytes = android.util.Base64.decode(source.substring(comma + 1), android.util.Base64.DEFAULT);
                if (bytes.length > limit) throw new IOException("Image exceeds size limit");
                try (FileOutputStream out = new FileOutputStream(temp)) { out.write(bytes); out.getFD().sync(); }
            } else {
                if (!network) throw new IOException("Image is not cached");
                SecureHttp.download(source, temp, limit, "image/*, audio/*, video/*, application/octet-stream", connection -> {
                    synchronized (AssetCache.this) {
                        if (owned[0] != null) connections.remove(owned[0]);
                        owned[0] = connection;
                        if (connection != null) {
                            if (!current(version)) throw new java.util.concurrent.CancellationException();
                            connections.add(connection);
                        }
                    }
                }, (bytes, total) -> {
                    if (!current(version)) throw new java.util.concurrent.CancellationException();
                    progress.update(bytes, total);
                });
            }
            synchronized (this) {
                if (!current(version)) throw new IOException("Cancelled");
                if (target.exists()) { if (!temp.delete()) throw new IOException("Cannot remove temporary download"); }
                else if (!temp.renameTo(target)) throw new IOException("Cannot save downloaded content");
                trim(target);
                return target;
            }
        } finally { temp.delete(); synchronized (this) { if (owned[0] != null) connections.remove(owned[0]); } }
    }
    synchronized void cancel() {
        epoch++;
        for (HttpURLConnection connection : connections) connection.disconnect();
        connections.clear();
    }
    synchronized void clear() throws IOException {
        cancel(); File[] files = directory.listFiles();
        if (files != null) for (File file : files) if (file.isFile() && !file.delete()) throw new IOException("Could not clear cached content");
    }
    synchronized void close() { closed = true; cancel(); }
    synchronized void trim(File keep) {
        File[] files = directory.listFiles((dir, name) -> name.endsWith(".cache"));
        if (files == null) return;
        Arrays.sort(files, Comparator.comparingLong(File::lastModified));
        long total = 0; for (File file : files) total += file.length();
        for (File file : files) if (total > budget && !file.equals(keep)) { long size = file.length(); if (file.delete()) total -= size; }
    }
}
