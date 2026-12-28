package com.mh.amiricinema;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.zip.GZIPInputStream;

public final class Net {
    public static final String UA = "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0 Mobile Safari/537.36";

    public static final class Resp {
        public int status; public String body; public String finalUrl;
        public Map<String, List<String>> headers;
        Resp(int s, String b, String u, Map<String, List<String>> h) { status = s; body = b; finalUrl = u; headers = h; }
    }

    public static Resp fetch(String url, String referer, String postData) throws Exception {
        HttpURLConnection c = open(url, referer, postData);
        int st = c.getResponseCode();
        InputStream in = st >= 400 ? c.getErrorStream() : c.getInputStream();
        String body = readAll(in, c.getContentEncoding());
        return new Resp(st, body, c.getURL().toString(), c.getHeaderFields());
    }

    /** Retry flaky hosts; accept a partial body once it contains the marker. */
    public static Resp fetchRetry(String url, String referer, String postData, String marker, int tries) throws Exception {
        Resp last = null; Exception err = null;
        for (int i = 0; i < tries; i++) {
            try {
                Resp r = fetch(url, referer, postData);
                last = r;
                if (marker == null || (r.body != null && r.body.contains(marker))) return r;
            } catch (Exception e) {
                err = e;
                String partial = partialOf(e);
                if (partial != null) {
                    last = new Resp(206, partial, url, null);
                    if (marker != null && partial.contains(marker)) return last;
                }
            }
            try { Thread.sleep(600); } catch (InterruptedException ignored) {}
        }
        if (last != null && last.body != null && !last.body.isEmpty()) return last;
        if (err != null) throw err;
        return last;
    }

    private static String partialOf(Exception e) {
        // HttpURLConnection truncated bodies surface as IOException mid-read; body lost.
        return null;
    }

    public static HttpURLConnection open(String url, String referer, String postData) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(20000); c.setReadTimeout(30000);
        c.setInstanceFollowRedirects(true);
        c.setRequestProperty("User-Agent", UA);
        c.setRequestProperty("Accept-Language", "ar,en;q=0.8");
        c.setRequestProperty("Accept-Encoding", "gzip");
        if (referer != null && !referer.isEmpty()) {
            c.setRequestProperty("Referer", referer);
            try {
                URL r = new URL(referer);
                c.setRequestProperty("Origin", r.getProtocol() + "://" + r.getHost());
            } catch (Exception ignored) {}
        }
        if (postData != null) {
            c.setRequestMethod("POST"); c.setDoOutput(true);
            c.setRequestProperty("Content-Type", "application/x-www-form-urlencoded");
            byte[] b = postData.getBytes(StandardCharsets.UTF_8);
            c.setRequestProperty("Content-Length", String.valueOf(b.length));
            try (OutputStream os = c.getOutputStream()) { os.write(b); }
        }
        return c;
    }

    public static String readAll(InputStream in, String enc) throws IOException {
        if (in == null) return "";
        InputStream s = in;
        if (enc != null && enc.toLowerCase().contains("gzip")) s = new GZIPInputStream(in);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[16384]; int n;
        try {
            while ((n = s.read(buf)) > 0) out.write(buf, 0, n);
        } catch (IOException e) {
            if (out.size() == 0) throw e; // else keep partial body (flaky chunked hosts)
        } finally { try { s.close(); } catch (Exception ignored) {} }
        return new String(out.toByteArray(), StandardCharsets.UTF_8);
    }

    public static String enc(String s) {
        try { return URLEncoder.encode(s == null ? "" : s, "UTF-8"); } catch (Exception e) { return ""; }
    }
    public static String unescape(String s) {
        if (s == null) return "";
        return s.replace("&amp;", "&").replace("&quot;", "\"").replace("&#39;", "'")
                .replace("&apos;", "'").replace("&lt;", "<").replace("&gt;", ">")
                .replace("\\/", "/").trim();
    }
    public static String stripTags(String s) {
        if (s == null) return "";
        return unescape(s.replaceAll("<[^>]+>", " ")).replaceAll("\\s+", " ").trim();
    }
    public static String host(String url) {
        try { return new URL(url).getHost(); } catch (Exception e) { return ""; }
    }
    public static String abs(String base, String u) {
        if (u == null) return "";
        u = unescape(u);
        if (u.startsWith("//")) return "https:" + u;
        try { return new URL(new URL(base), u).toString(); } catch (Exception e) { return u; }
    }
}
