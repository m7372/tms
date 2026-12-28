package com.mh.amiricinema;

import org.json.*;
import java.util.*;
import java.util.regex.*;

/** Extract direct streams (m3u8/mpd/mp4/...) from an embed page. */
public final class Extractor {
    private static final Pattern STREAM = Pattern.compile(
        "https?://[^\\s\"'<>\\\\]+?\\.(?:m3u8|mpd|mp4|webm|mkv|mov|m4v)(?:\\?[^\\s\"'<>\\\\]*)?", Pattern.CASE_INSENSITIVE);
    private static final Pattern IFRAME = Pattern.compile("<iframe[^>]+src=[\"']([^\"']+)", Pattern.CASE_INSENSITIVE);
    private static final Pattern PACKED = Pattern.compile(
        "eval\\(function\\(p,a,c,k,e,[dr]\\)\\{.*?\\}\\('(.*?)',(\\d+),(\\d+),'(.*?)'\\.split\\('\\|'\\)", Pattern.DOTALL);

    public static JSONObject extract(String url, String referer) throws Exception {
        JSONArray streams = new JSONArray();
        Set<String> seen = new HashSet<>();
        Deque<String[]> queue = new ArrayDeque<>(); // url, referer, depth
        queue.add(new String[]{url, referer == null ? "" : referer, "0"});
        Set<String> visited = new HashSet<>();
        String lastError = "";
        while (!queue.isEmpty() && visited.size() < 6) {
            String[] cur = queue.poll();
            if (!visited.add(cur[0])) continue;
            int depth = Integer.parseInt(cur[2]);
            Net.Resp r;
            try { r = Net.fetchRetry(cur[0], cur[1], null, null, 2); }
            catch (Exception e) { lastError = String.valueOf(e.getMessage()); continue; }
            String body = r.body == null ? "" : r.body;
            // direct stream URL handed to us
            if (STREAM.matcher(cur[0]).matches()) addStream(streams, seen, cur[0], cur[1]);
            scan(body, streams, seen, r.finalUrl);
            String unpacked = unpack(body);
            if (unpacked != null) scan(unpacked, streams, seen, r.finalUrl);
            // base64 blobs that decode to markup/urls (some hosters)
            Matcher bm = Pattern.compile("[A-Za-z0-9+/=]{80,}").matcher(body);
            int tried = 0;
            while (bm.find() && tried < 8) {
                tried++;
                try {
                    String dec = new String(android.util.Base64.decode(bm.group(), android.util.Base64.DEFAULT), "UTF-8");
                    if (dec.contains("http")) scan(dec, streams, seen, r.finalUrl);
                } catch (Exception ignored) {}
            }
            if (streams.length() == 0 && depth < 2) {
                Matcher im = IFRAME.matcher(body);
                while (im.find()) {
                    String src = Net.abs(r.finalUrl, im.group(1));
                    if (!src.contains("google") && !src.contains("facebook"))
                        queue.add(new String[]{src, r.finalUrl, String.valueOf(depth + 1)});
                }
                if (unpacked != null) {
                    Matcher im2 = IFRAME.matcher(unpacked);
                    while (im2.find()) queue.add(new String[]{Net.abs(r.finalUrl, im2.group(1)), r.finalUrl, String.valueOf(depth + 1)});
                }
            }
            if (streams.length() > 0) break;
        }
        JSONObject out = new JSONObject();
        out.put("streams", streams);
        out.put("embed", url);
        if (streams.length() == 0) out.put("error", lastError.isEmpty() ? "لم يُعثر على بث مباشر في هذا السيرفر" : lastError);
        return out;
    }

    private static void scan(String body, JSONArray streams, Set<String> seen, String referer) {
        if (body == null) return;
        String norm = body.replace("\\/", "/").replace("\\u0026", "&");
        Matcher m = STREAM.matcher(norm);
        while (m.find()) addStream(streams, seen, Net.unescape(m.group()), referer);
    }

    private static void addStream(JSONArray streams, Set<String> seen, String url, String referer) {
        url = url.replaceAll("[\"',;]+$", "");
        if (url.contains("googlevideo") && url.contains("thumbnail")) return;
        String key = url.split("\\?")[0];
        if (!seen.add(key)) return;
        try {
            JSONObject s = new JSONObject();
            s.put("url", url);
            s.put("referer", referer == null ? "" : referer);
            String low = url.toLowerCase();
            s.put("type", low.contains(".m3u8") ? "hls" : low.contains(".mpd") ? "dash" : "file");
            s.put("host", Net.host(url));
            streams.put(s);
        } catch (Exception ignored) {}
    }

    /** Dean Edwards packer unpack (p,a,c,k,e,d). */
    static String unpack(String body) {
        try {
            Matcher m = PACKED.matcher(body);
            if (!m.find()) return null;
            String p = m.group(1).replace("\\'", "'");
            int a = Integer.parseInt(m.group(2));
            int c = Integer.parseInt(m.group(3));
            String[] k = m.group(4).split("\\|", -1);
            for (int i = c - 1; i >= 0; i--) {
                if (i < k.length && !k[i].isEmpty()) {
                    String token = toBase(i, a);
                    p = p.replaceAll("\\b" + Pattern.quote(token) + "\\b", Matcher.quoteReplacement(k[i]));
                }
            }
            return p;
        } catch (Exception e) { return null; }
    }

    private static String toBase(int n, int base) {
        String digits = "0123456789abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ";
        if (n == 0) return "0";
        StringBuilder sb = new StringBuilder();
        while (n > 0) { sb.insert(0, digits.charAt(n % base)); n /= base; }
        return sb.toString();
    }

    /** Parse an HLS master playlist into quality variants (ascending) + audio renditions. */
    public static JSONObject variants(String masterUrl, String referer) throws Exception {
        Net.Resp r = Net.fetch(masterUrl, referer, null);
        String body = r.body == null ? "" : r.body;
        JSONArray vars = new JSONArray(); JSONArray audios = new JSONArray();
        String[] lines = body.split("\\r?\\n");
        for (int i = 0; i < lines.length; i++) {
            String line = lines[i].trim();
            if (line.startsWith("#EXT-X-MEDIA:") && line.contains("TYPE=AUDIO")) {
                JSONObject a = new JSONObject();
                a.put("name", attr(line, "NAME")); a.put("lang", attr(line, "LANGUAGE"));
                String uri = attr(line, "URI");
                if (!uri.isEmpty()) a.put("url", Net.abs(masterUrl, uri));
                audios.put(a);
            } else if (line.startsWith("#EXT-X-STREAM-INF:")) {
                String res = attr(line, "RESOLUTION");
                int h = 0, bw = 0;
                if (res.contains("x")) { try { h = Integer.parseInt(res.split("x")[1]); } catch (Exception ignored) {} }
                try { bw = Integer.parseInt(attr(line, "BANDWIDTH")); } catch (Exception ignored) {}
                String uri = "";
                for (int j = i + 1; j < lines.length; j++) {
                    String l = lines[j].trim();
                    if (!l.isEmpty() && !l.startsWith("#")) { uri = l; break; }
                }
                if (!uri.isEmpty()) {
                    JSONObject v = new JSONObject();
                    v.put("height", h); v.put("bandwidth", bw);
                    v.put("label", h > 0 ? h + "p" : (bw > 0 ? Math.round(bw / 1000f) + "kbps" : "تلقائي"));
                    v.put("url", Net.abs(masterUrl, uri));
                    vars.put(v);
                }
            }
        }
        // sort ascending by height then bandwidth (lowest first)
        List<JSONObject> list = new ArrayList<>();
        for (int i = 0; i < vars.length(); i++) list.add(vars.getJSONObject(i));
        list.sort((x, y) -> {
            int d = x.optInt("height") - y.optInt("height");
            return d != 0 ? d : x.optInt("bandwidth") - y.optInt("bandwidth");
        });
        JSONArray sorted = new JSONArray();
        for (JSONObject v : list) sorted.put(v);
        JSONObject out = new JSONObject();
        out.put("variants", sorted); out.put("audios", audios);
        out.put("isMaster", sorted.length() > 0);
        return out;
    }

    private static String attr(String line, String name) {
        Matcher m = Pattern.compile(name + "=(?:\"([^\"]*)\"|([^,]+))").matcher(line);
        if (!m.find()) return "";
        return m.group(1) != null ? m.group(1) : m.group(2).trim();
    }
}
