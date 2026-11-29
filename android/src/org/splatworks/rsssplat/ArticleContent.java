package org.splatworks.rsssplat;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.drawable.ColorDrawable;
import android.text.*;
import android.text.style.*;
import java.io.*;
import java.net.*;
import java.util.*;
import java.util.regex.*;

/** Parses feed markup into native text, image and media blocks; never executes HTML. */
final class ArticleContent {
    static final int MAX_HTML = 256 * 1024, MAX_IMAGES = 12, MAX_MEDIA = 12;
    private static final Pattern TAG = Pattern.compile("(?is)<(img|audio|video|source|a|iframe|embed)\\b([^>]{0,8192})>");
    private static final Pattern ATTR = Pattern.compile("([\\w:-]+)\\s*=\\s*(?:\"([^\"]*)\"|'([^']*)'|([^\\s>]+))");
    static class Block {
        final CharSequence text; final String source, alt;
        Block(CharSequence text, String source, String alt) { this.text = text; this.source = source; this.alt = alt; }
    }
    static class Media {
        final String url, title; final boolean video, external;
        Media(String url, String title, boolean video) { this(url,title,video,false); }
        Media(String url,String title,boolean video,boolean external) { this.url=url;this.title=title;this.video=video;this.external=external; }
    }
    static Map<String, String> attributes(String tag) {
        Map<String, String> result = new HashMap<>(); Matcher matcher = ATTR.matcher(tag);
        while (matcher.find()) {
            String value = matcher.group(2); if (value == null) value = matcher.group(3); if (value == null) value = matcher.group(4);
            result.put(matcher.group(1).toLowerCase(Locale.ROOT), Html.fromHtml(value, Html.FROM_HTML_MODE_LEGACY).toString());
        }
        return result;
    }
    static String clean(String html) {
        if (html.length() > MAX_HTML) html = html.substring(0, MAX_HTML);
        // Keep iframe URLs as inert markup for native watch buttons; never execute the document.
        return html.replaceAll("(?is)<(script|style|object)\\b[^>]*>.*?</\\1\\s*>", "");
    }
    static String plain(String html) {
        return Html.fromHtml(clean(html).replaceAll("(?is)<iframe\\b[^>]*>.*?</iframe\\s*>",""), Html.FROM_HTML_MODE_LEGACY).toString().replace("\ufffc", "").trim();
    }
    static String assetURL(String source, String base, boolean inline) {
        try {
            source = source.trim();
            if (inline && source.startsWith("data:image/") && source.length() <= 1024 * 1024) return source;
            URL url = new URL(new URL(base), source);
            if (url.getProtocol().equals("http") && (url.getPort() == -1 || url.getPort() == 80)) url = new URL("https", url.getHost(), url.getFile());
            return MainActivity.validUrl(url.toString()).toString();
        } catch (Exception ignored) { return ""; }
    }
    static String shareURL(String source) {
        try {
            URL url = new URL(source);
            if (source.length() > 4096 || !(url.getProtocol().equals("http") || url.getProtocol().equals("https")) || url.getHost().isEmpty() || url.getUserInfo() != null) return "";
            return url.toString();
        } catch (Exception ignored) { return ""; }
    }
    static boolean supportedMedia(String url, String type) {
        String path; try { path = new URL(url).getPath().toLowerCase(Locale.ROOT); } catch (Exception e) { return false; }
        return path.matches(".*\\.(mp4|m4v|webm|ogv|m4a|ogg|oga|opus|wav|aac|mp3)$") || Arrays.asList("video/mp4", "video/webm", "video/ogg", "audio/webm", "audio/aac", "audio/wav", "audio/x-wav", "audio/opus", "audio/mp4", "audio/x-m4a", "audio/mpeg", "audio/mp3", "audio/ogg", "application/ogg").contains(type.toLowerCase(Locale.ROOT).split(";",2)[0].trim());
    }
    static boolean isVideo(String url,String type) { return type.startsWith("video/") || newPath(url).matches(".*\\.(mp4|m4v|webm|ogv)$"); }
    static String watchURL(String url) {
        try { java.net.URI u=new java.net.URI(url);String host=u.getHost(),path=u.getPath();
            if(host==null)return url;
            if((host.equals("www.youtube.com")||host.equals("youtube.com")||host.equals("www.youtube-nocookie.com")||host.equals("youtube-nocookie.com"))&&path.matches("/embed/[A-Za-z0-9_-]{11}"))return "https://www.youtube.com/watch?v="+path.substring(7);
            if(host.equals("player.vimeo.com")&&path.matches("/video/[0-9]+"))return "https://vimeo.com/"+path.substring(7);
        }catch(Exception ignored){}return url;
    }
    static List<Media> media(String html, String base) {
        List<Media> result = new ArrayList<>(); Set<String> seen = new HashSet<>(); Matcher matcher = TAG.matcher(clean(html));
        while (matcher.find() && result.size() < MAX_MEDIA) {
            String tag = matcher.group(1).toLowerCase(Locale.ROOT); if (tag.equals("img")) continue;
            Map<String, String> attrs = attributes(matcher.group(2)); String source = attrs.getOrDefault(tag.equals("a") ? "href" : "src", "");
            String url = source.trim().isEmpty()?"":assetURL(source, base, false), type = attrs.getOrDefault("data-media-type", attrs.getOrDefault("type", ""));
            if ((tag.equals("iframe") || tag.equals("embed")) && !url.isEmpty() && !supportedMedia(url,type)) {
                url=watchURL(url);if(seen.add(url))result.add(new Media(url,attrs.getOrDefault("title","Video"),true,true));continue;
            }
            if (!url.isEmpty() && (supportedMedia(url, type) || tag.equals("audio") || tag.equals("video")) && seen.add(url)) {
                boolean video = tag.equals("video") || isVideo(url,type);
                result.add(new Media(url, attrs.getOrDefault("title", newPath(url).replaceAll(".*/", "")), video));
            }
        }
        return result;
    }
    private static String newPath(String url) { try { return new URL(url).getPath().toLowerCase(Locale.ROOT); } catch (Exception e) { return ""; } }
    static List<Block> blocks(String html, String body, String base) {
        List<Block> result = new ArrayList<>();
        if (html.isEmpty()) { result.add(new Block(body.replace("\ufffc", ""), "", "")); return result; }
        Map<String, String> alts = new HashMap<>(); Matcher matcher = TAG.matcher(clean(html)); StringBuffer normalized = new StringBuffer(); int images = 0;
        while (matcher.find()) {
            if (!matcher.group(1).equalsIgnoreCase("img")) continue;
            Map<String, String> attrs = attributes(matcher.group(2)); String source = attrs.getOrDefault("data-src", attrs.getOrDefault("src", ""));
            if (source.isEmpty() && attrs.containsKey("srcset")) source = attrs.get("srcset").split(",")[0].trim().split("\\s+")[0];
            String url = assetURL(source, base, true), alt = attrs.getOrDefault("alt", "");
            String replacement = "";
            if (!url.isEmpty() && images++ < MAX_IMAGES) { alts.put(url, alt); replacement = "<img src=\"" + escape(url) + "\">"; }
            else if (!alt.isEmpty()) replacement = escape(alt);
            matcher.appendReplacement(normalized, Matcher.quoteReplacement(replacement));
        }
        matcher.appendTail(normalized);
        Spanned parsed = Html.fromHtml(normalized.toString(), Html.FROM_HTML_MODE_LEGACY, source -> { ColorDrawable drawable = new ColorDrawable(0); drawable.setBounds(0, 0, 1, 1); return drawable; }, null);
        ImageSpan[] spans = parsed.getSpans(0, parsed.length(), ImageSpan.class);
        Arrays.sort(spans, Comparator.comparingInt(parsed::getSpanStart)); int start = 0;
        for (ImageSpan span : spans) {
            int at = parsed.getSpanStart(span), end = parsed.getSpanEnd(span);
            if (at > start) result.add(new Block(parsed.subSequence(start, at), "", ""));
            result.add(new Block("", span.getSource(), alts.getOrDefault(span.getSource(), ""))); start = end;
        }
        if (start < parsed.length()) result.add(new Block(parsed.subSequence(start, parsed.length()), "", ""));
        return result;
    }
    static String escape(String text) { return text.replace("&", "&amp;").replace("\"", "&quot;").replace("<", "&lt;").replace(">", "&gt;"); }
    static Bitmap bitmap(File file) throws IOException {
        BitmapFactory.Options options = new BitmapFactory.Options(); options.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(file.toString(), options);
        if (options.outWidth <= 0 || options.outHeight <= 0 || options.outWidth > 32000 || options.outHeight > 32000 || (long) options.outWidth * options.outHeight > 64000000) throw new IOException("Unsupported image size or format");
        options.inSampleSize = 1;
        while (options.outWidth / options.inSampleSize > 1200 || options.outHeight / options.inSampleSize > 1200 || (long) (options.outWidth / options.inSampleSize) * (options.outHeight / options.inSampleSize) > 1000000) options.inSampleSize *= 2;
        options.inJustDecodeBounds = false;
        try { Bitmap bitmap = BitmapFactory.decodeFile(file.toString(), options); if (bitmap == null) throw new IOException("Image could not be decoded"); return bitmap; }
        catch (OutOfMemoryError error) { throw new IOException("Not enough memory for this image"); }
    }
}
