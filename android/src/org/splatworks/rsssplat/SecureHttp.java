package org.splatworks.rsssplat;

import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.InetAddress;
import java.net.URL;

/** Shared HTTPS, redirect, address and response-size limits for feeds and images. */
final class SecureHttp {
    interface ConnectionObserver { void set(HttpURLConnection connection); }
    static boolean publicAddress(InetAddress ip) {
        byte[] a = ip.getAddress();
        if (ip.isAnyLocalAddress() || ip.isLoopbackAddress() || ip.isLinkLocalAddress()
                || ip.isSiteLocalAddress() || ip.isMulticastAddress()) return false;
        if (a.length == 4) {
            int first = a[0] & 255, second = a[1] & 255;
            return first != 0 && first < 224 && !(first == 100 && (second & 192) == 64);
        }
        return a.length == 16 && ((a[0] & 255) & 254) != 252;
    }
    interface Progress { void update(long bytes, long total); }
    static void download(String input, java.io.File target, int limit, String accept, ConnectionObserver observer, Progress progress) throws Exception {
        transfer(input, limit, accept, observer, (in, total) -> {
            try (java.io.FileOutputStream out = new java.io.FileOutputStream(target)) {
                byte[] buffer = new byte[32768]; int count; long size = 0;
                while ((count = in.read(buffer)) != -1) {
                    if (Thread.currentThread().isInterrupted()) throw new IOException("Cancelled");
                    size += count; if (size > limit) throw new IOException("Response exceeds size limit");
                    out.write(buffer, 0, count); progress.update(size, total);
                }
                out.getFD().sync();
            }
            return null;
        });
    }
    interface Response<T> { T read(InputStream in, long total) throws Exception; }
    static byte[] fetch(String input, int limit, String accept, ConnectionObserver observer) throws Exception {
        return transfer(input, limit, accept, observer, (in, total) -> MainActivity.read(in, limit));
    }
    private static <T> T transfer(String input, int limit, String accept, ConnectionObserver observer, Response<T> response) throws Exception {
        URL url = MainActivity.validUrl(input);
        for (int redirects = 0; redirects < 6; redirects++) {
            if (Thread.currentThread().isInterrupted()) throw new IOException("Cancelled");
            for (InetAddress ip : InetAddress.getAllByName(url.getHost())) {
                if (!publicAddress(ip)) throw new IOException("Private network addresses are not supported.");
            }
            HttpURLConnection connection = (HttpURLConnection) url.openConnection();
            observer.set(connection);
            connection.setConnectTimeout(10000);
            connection.setReadTimeout(15000);
            connection.setInstanceFollowRedirects(false);
            connection.setRequestProperty("User-Agent", "RSSSplat/0.3 Android");
            connection.setRequestProperty("Accept", accept);
            try {
                int code = connection.getResponseCode();
                if (code >= 300 && code < 400) {
                    String location = connection.getHeaderField("Location");
                    if (location == null) throw new IOException("Invalid redirect");
                    url = MainActivity.validUrl(new URL(url, location).toString());
                    continue;
                }
                if (code != 200) throw new IOException("HTTP " + code);
                if (connection.getContentLengthLong() > limit) throw new IOException("Response exceeds size limit");
                try (InputStream in = connection.getInputStream()) { return response.read(in, connection.getContentLengthLong()); }
            } finally { connection.disconnect(); observer.set(null); }
        }
        throw new IOException("Too many redirects");
    }
}
