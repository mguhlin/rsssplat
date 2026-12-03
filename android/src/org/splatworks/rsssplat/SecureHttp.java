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
        transfer(input, limit, accept, observer, (in, total, connection) -> {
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
    interface Response<T> { T read(InputStream in, long total, HttpURLConnection connection) throws Exception; }
    static byte[] fetch(String input, int limit, String accept, ConnectionObserver observer) throws Exception {
        return transfer(input, limit, accept, observer, (in, total, connection) -> MainActivity.read(in, limit));
    }
    static final class FeedResponse {
        byte[] body; String etag,modified; boolean notModified;
        FeedResponse(byte[] body,String etag,String modified,boolean unchanged){this.body=body;this.etag=etag;this.modified=modified;notModified=unchanged;}
    }
    static FeedResponse fetchFeed(String input,String etag,String modified,ConnectionObserver observer)throws Exception {
        return fetchFeed(input,etag,modified,observer,null);
    }
    static FeedResponse fetchFeed(String input,String etag,String modified,ConnectionObserver observer,android.net.Network network)throws Exception {
        return transfer(input,4*1024*1024,"application/rss+xml, application/atom+xml, application/feed+json, application/xml",observer,etag,modified,network,(in,total,c)->
            new FeedResponse(in==null?null:MainActivity.read(in,4*1024*1024),
                c.getHeaderField("ETag")==null?(in==null?etag:""):c.getHeaderField("ETag"),
                c.getHeaderField("Last-Modified")==null?(in==null?modified:""):c.getHeaderField("Last-Modified"),in==null));
    }
    private static <T> T transfer(String input, int limit, String accept, ConnectionObserver observer, Response<T> response) throws Exception {
        return transfer(input,limit,accept,observer,null,null,null,response);
    }
    private static <T> T transfer(String input, int limit, String accept, ConnectionObserver observer,String etag,String modified,android.net.Network network, Response<T> response) throws Exception {
        URL url = MainActivity.validUrl(input);
        for (int redirects = 0; redirects < 6; redirects++) {
            if (Thread.currentThread().isInterrupted()) throw new IOException("Cancelled");
            for (InetAddress ip : (network==null?InetAddress.getAllByName(url.getHost()):network.getAllByName(url.getHost()))) {
                if (!publicAddress(ip)) throw new IOException("Private network addresses are not supported.");
            }
            HttpURLConnection connection = (HttpURLConnection) (network==null?url.openConnection():network.openConnection(url));
            observer.set(connection);
            connection.setConnectTimeout(10000);
            connection.setReadTimeout(15000);
            connection.setInstanceFollowRedirects(false);
            connection.setRequestProperty("User-Agent", "RSSSplat/0.3.8 Android");
            connection.setRequestProperty("Accept", accept);
            if(etag!=null&&!etag.isEmpty())connection.setRequestProperty("If-None-Match",etag);
            if(modified!=null&&!modified.isEmpty())connection.setRequestProperty("If-Modified-Since",modified);
            try {
                int code = connection.getResponseCode();
                if(code==304&&etag!=null)return response.read(null,0,connection);
                if (code >= 300 && code < 400) {
                    String location = connection.getHeaderField("Location");
                    if (location == null) throw new IOException("Invalid redirect");
                    url = MainActivity.validUrl(new URL(url, location).toString());
                    continue;
                }
                if (code != 200) throw new IOException("HTTP " + code);
                if (connection.getContentLengthLong() > limit) throw new IOException("Response exceeds size limit");
                try (InputStream in = connection.getInputStream()) { return response.read(in, connection.getContentLengthLong(),connection); }
            } finally { connection.disconnect(); observer.set(null); }
        }
        throw new IOException("Too many redirects");
    }
}
