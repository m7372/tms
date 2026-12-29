package com.mh.amiricinema;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.webkit.JavascriptInterface;
import android.webkit.WebView;
import org.json.*;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;

/** JS bridge (async native calls) + local stream proxy with HLS rewriting. */
public final class Engine {
    private final Activity activity;
    private final WebView web;
    private final ExecutorService pool = Executors.newFixedThreadPool(6);
    private ServerSocket server;
    private int port;

    public Engine(Activity a, WebView w) { activity = a; web = w; }

    public void startProxy() {
        try {
            server = new ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"));
            port = server.getLocalPort();
            pool.execute(() -> {
                try {
                    while (!server.isClosed()) {
                        Socket s = server.accept();
                        pool.execute(() -> handle(s));
                    }
                } catch (Exception ignored) {}
            });
        } catch (Exception ignored) {}
    }
    @JavascriptInterface
    public int getPort() { return port; }
    public String proxyUrl(String url, String referer) {
        return "http://127.0.0.1:" + port + "/p?u=" + Net.enc(url) + "&r=" + Net.enc(referer == null ? "" : referer);
    }
    public String imageUrl(String url) {
        String clean = Net.cleanUrl(url);
        return "http://127.0.0.1:" + port + "/i?u=" + Net.enc(clean) + "&r=" + Net.enc(Net.origin(clean));
    }
    private void proxyPosters(Object data) {
        if (data instanceof JSONArray) {
            JSONArray a = (JSONArray) data;
            for (int i = 0; i < a.length(); i++) proxyPosters(a.opt(i));
        } else if (data instanceof JSONObject) {
            JSONObject o = (JSONObject) data;
            String poster = o.optString("poster");
            if (poster.startsWith("http") && !poster.startsWith("http://127.0.0.1:")) {
                try { o.put("poster", imageUrl(poster)); } catch (Exception ignored) {}
            }
            java.util.Iterator<String> keys = o.keys();
            while (keys.hasNext()) {
                String k = keys.next();
                Object v = o.opt(k);
                if (v instanceof JSONObject || v instanceof JSONArray) proxyPosters(v);
            }
        }
    }

    @JavascriptInterface
    public void call(final String id, final String json) {
        pool.execute(() -> {
            JSONObject res = new JSONObject();
            try {
                JSONObject req = new JSONObject(json);
                String method = req.optString("method");
                JSONObject args = req.optJSONObject("args");
                if (args == null) args = new JSONObject();
                Object data;
                switch (method) {
                    case "list":
                        data = Sources.list(args.optString("source"), args.optString("kind", "all"), Math.max(1, args.optInt("page", 1)), args.optString("cat", ""));
                        break;
                    case "categories":
                        data = Sources.categories(args.optString("source"), args.optString("kind", "all"));
                        break;
                    case "search":
                        data = Sources.search(args.optString("source"), args.optString("q"));
                        break;
                    case "detail":
                        data = Sources.detail(args.getJSONObject("item"), Math.max(1, args.optInt("season", 1)));
                        break;
                    case "servers":
                        data = Sources.servers(args.getJSONObject("item"), Math.max(1, args.optInt("season", 1)), Math.max(1, args.optInt("episode", 1)));
                        break;
                    case "embed": {
                        final String embedUrl = args.optString("url");
                        final String embedRef = args.optString("referer");
                        activity.runOnUiThread(() -> {
                            if (activity instanceof MainActivity) ((MainActivity) activity).openEmbed(embedUrl, embedRef);
                        });
                        data = new JSONObject().put("ok", true);
                        break;
                    }
                    case "extract": {
                        JSONObject ex = Extractor.extract(args.optString("url"), args.optString("referer"));
                        JSONArray streams = ex.optJSONArray("streams");
                        if (streams != null) for (int i = 0; i < streams.length(); i++) {
                            JSONObject s = streams.getJSONObject(i);
                            s.put("proxy", proxyUrl(s.optString("url"), s.optString("referer")));
                            if ("hls".equals(s.optString("type"))) {
                                try {
                                    JSONObject v = Extractor.variants(s.optString("url"), s.optString("referer"));
                                    JSONArray vars = v.optJSONArray("variants");
                                    if (vars != null) for (int j = 0; j < vars.length(); j++) {
                                        JSONObject vv = vars.getJSONObject(j);
                                        vv.put("proxy", proxyUrl(vv.optString("url"), s.optString("referer")));
                                    }
                                    s.put("variants", vars);
                                    s.put("audios", v.optJSONArray("audios"));
                                } catch (Exception ignored) {}
                            }
                        }
                        data = ex;
                        break;
                    }
                    case "checkUpdate": {
                        Net.Resp r = Net.fetch("https://raw.githubusercontent.com/m7372/tms/main/updates.json?t=" + System.currentTimeMillis(), "", null);
                        data = new JSONObject(r.body);
                        break;
                    }
                    case "openExternal": {
                        String url = args.optString("url");
                        activity.runOnUiThread(() -> {
                            try { activity.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url))); }
                            catch (Exception ignored) {}
                        });
                        data = new JSONObject().put("ok", true);
                        break;
                    }
                    case "downloadUpdate": {
                        final java.io.File apk = Updater.download(activity, args.optString("url"), args.optString("version"));
                        final CountDownLatch latch = new CountDownLatch(1);
                        final boolean[] started = {false};
                        activity.runOnUiThread(() -> {
                            try { started[0] = Updater.install(activity, apk); }
                            finally { latch.countDown(); }
                        });
                        latch.await(5, TimeUnit.SECONDS);
                        data = new JSONObject().put("ok", true).put("installStarted", started[0]).put("file", apk.getName());
                        break;
                    }
                    default: throw new Exception("method غير معروف: " + method);
                }
                proxyPosters(data);
                res.put("ok", true); res.put("data", data);
            } catch (Exception e) {
                try { res.put("ok", false); res.put("error", e.getMessage() == null ? String.valueOf(e) : e.getMessage()); }
                catch (Exception ignored) {}
            }
            final String payload = JSONObject.quote(res.toString());
            activity.runOnUiThread(() -> web.evaluateJavascript("window.__cb&&window.__cb(" + JSONObject.quote(id) + "," + payload + ")", null));
        });
    }

    // ---------- local proxy ----------
    private void handle(Socket s) {
        try {
            s.setSoTimeout(30000);
            BufferedReader br = new BufferedReader(new InputStreamReader(s.getInputStream(), StandardCharsets.UTF_8));
            String line = br.readLine();
            if (line == null) { s.close(); return; }
            String[] parts = line.split(" ");
            String range = null; String h;
            while ((h = br.readLine()) != null && !h.isEmpty()) {
                if (h.toLowerCase().startsWith("range:")) range = h.substring(6).trim();
            }
            if (parts.length < 2) { s.close(); return; }
            Map<String, String> q = parseQuery(parts[1]);
            String url = q.get("u"); String referer = q.getOrDefault("r", "");
            if (url == null) { writeHead(s, 400, "text/plain", -1, null); s.close(); return; }
            HttpURLConnection c = Net.open(url, referer, null);
            c.setRequestProperty("Accept-Encoding", "identity");
            if (range != null) c.setRequestProperty("Range", range);
            int st = c.getResponseCode();
            String type = c.getContentType() == null ? "" : c.getContentType();
            boolean playlist = url.toLowerCase().contains(".m3u8") || type.contains("mpegurl") || type.contains("m3u8");
            OutputStream out = s.getOutputStream();
            if (playlist && st < 400) {
                String body = Net.readAll(c.getInputStream(), null);
                String rewritten = rewritePlaylist(body, c.getURL().toString(), referer);
                byte[] b = rewritten.getBytes(StandardCharsets.UTF_8);
                writeHead(s, 200, "application/vnd.apple.mpegurl", b.length, null);
                out.write(b);
            } else {
                InputStream in = st >= 400 ? c.getErrorStream() : c.getInputStream();
                long len = c.getContentLengthLong();
                writeHead(s, st, type.isEmpty() ? "application/octet-stream" : type, len, c.getHeaderField("Content-Range"));
                if (in != null) {
                    byte[] buf = new byte[32768]; int n;
                    try { while ((n = in.read(buf)) > 0) out.write(buf, 0, n); } catch (IOException ignored) {}
                    try { in.close(); } catch (Exception ignored) {}
                }
            }
            out.flush(); s.close();
        } catch (Exception e) {
            try { s.close(); } catch (Exception ignored) {}
        }
    }

    private String rewritePlaylist(String body, String base, String referer) {
        StringBuilder sb = new StringBuilder();
        for (String raw : body.split("\\r?\\n")) {
            String line = raw.trim();
            if (line.startsWith("#")) {
                // rewrite URI="..." attributes (keys, audio renditions, maps)
                java.util.regex.Matcher m = java.util.regex.Pattern.compile("URI=\"([^\"]+)\"").matcher(line);
                StringBuffer buf = new StringBuffer();
                while (m.find()) {
                    String abs = Net.abs(base, m.group(1));
                    m.appendReplacement(buf, java.util.regex.Matcher.quoteReplacement("URI=\"" + proxyUrl(abs, referer) + "\""));
                }
                m.appendTail(buf);
                sb.append(buf).append("\n");
            } else if (!line.isEmpty()) {
                sb.append(proxyUrl(Net.abs(base, line), referer)).append("\n");
            }
        }
        return sb.toString();
    }

    private void writeHead(Socket s, int st, String type, long len, String contentRange) throws IOException {
        StringBuilder sb = new StringBuilder();
        sb.append("HTTP/1.1 ").append(st).append(st == 206 ? " Partial Content" : " OK").append("\r\n");
        sb.append("Content-Type: ").append(type).append("\r\n");
        sb.append("Access-Control-Allow-Origin: *\r\n");
        sb.append("Accept-Ranges: bytes\r\n");
        if (contentRange != null) sb.append("Content-Range: ").append(contentRange).append("\r\n");
        if (len >= 0) sb.append("Content-Length: ").append(len).append("\r\n");
        sb.append("Connection: close\r\n\r\n");
        s.getOutputStream().write(sb.toString().getBytes(StandardCharsets.UTF_8));
    }

    private Map<String, String> parseQuery(String path) {
        Map<String, String> map = new HashMap<>();
        int i = path.indexOf('?');
        if (i < 0) return map;
        for (String pair : path.substring(i + 1).split("&")) {
            int eq = pair.indexOf('=');
            if (eq > 0) {
                try { map.put(pair.substring(0, eq), URLDecoder.decode(pair.substring(eq + 1), "UTF-8")); }
                catch (Exception ignored) {}
            }
        }
        return map;
    }
}
