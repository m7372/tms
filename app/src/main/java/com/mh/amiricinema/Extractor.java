package com.mh.amiricinema;

import org.json.*;
import java.net.URL;
import java.util.*;
import java.util.regex.*;

/** Extract direct streams (m3u8/mpd/mp4/...) from an embed page. */
public final class Extractor {
    private static final Pattern STREAM = Pattern.compile(
        "(?:(?:https?:)?//[^/\\s\"'<>]+/)[^?\\s\"'<>]*?\\.(?:m3u8|mpd|mp4|webm|mkv|mov|m4v)(?:\\?[^\\s\"'<>]*)?", Pattern.CASE_INSENSITIVE);
    private static final Pattern IFRAME = Pattern.compile("<iframe[^>]+(?:data-)?src=[\"']([^\"']+)", Pattern.CASE_INSENSITIVE);
    private static final Pattern PROP = Pattern.compile(
        "(?:file|src|source|url|link|playlist|hls|dash|manifest|video_?url|stream)\\s*[:=]\\s*[\"']([^\"']{4,})[\"']", Pattern.CASE_INSENSITIVE);
    private static final Pattern AT_B64 = Pattern.compile("atob\\(\\s*[\"']([^\"']+)[\"']\\s*\\)", Pattern.CASE_INSENSITIVE);

    private static boolean isVixSrc(String host) {
        host = host == null ? "" : host.toLowerCase(Locale.ROOT);
        return host.endsWith("vixsrc.to") || host.endsWith("vixsrc.xyz") || host.endsWith("vixsrc.cc");
    }

    /** VixSrc exposes a tokenized /playlist endpoint after resolving its embed page. */
    private static JSONObject extractVixSrc(String url, String referer) throws Exception {
        URL u = new URL(url);
        String host = u.getHost();
        String path = u.getPath();
        Matcher mm = Pattern.compile("/movie/(\\d+)").matcher(path);
        Matcher tm = Pattern.compile("/tv/(\\d+)/(\\d+)/(\\d+)").matcher(path);
        String api;
        if (mm.find()) api = "https://" + host + "/api/movie/" + mm.group(1);
        else if (tm.find()) api = "https://" + host + "/api/tv/" + tm.group(1) + "/" + tm.group(2) + "/" + tm.group(3);
        else throw new Exception("رابط VixSrc غير معروف");
        String home = "https://" + host + "/";
        Net.Resp ar = Net.fetch(api, home, null);
        JSONObject aj = new JSONObject(ar.body);
        String src = aj.optString("src");
        if (src.isEmpty()) throw new Exception("VixSrc لم يعرض رابط المشاهدة");
        String embed = src.startsWith("http") ? src : (src.startsWith("//") ? "https:" + src : home + (src.startsWith("/") ? src.substring(1) : src));
        Net.Resp er = Net.fetch(embed, home, null);
        String body = er.body == null ? "" : er.body;
        Matcher pm = Pattern.compile("url\\s*:\\s*['\"]([^'\"]+)['\"]").matcher(body);
        Matcher tok = Pattern.compile("['\"]token['\"]\\s*:\\s*['\"]([^'\"]+)['\"]").matcher(body);
        Matcher exp = Pattern.compile("['\"]expires['\"]\\s*:\\s*['\"]([^'\"]+)['\"]").matcher(body);
        String playlist = pm.find() ? pm.group(1) : "";
        String token = tok.find() ? tok.group(1) : "";
        String expires = exp.find() ? exp.group(1) : "";
        if (playlist.isEmpty()) throw new Exception("لم يُعثر على قائمة VixSrc");
        if (!token.isEmpty()) {
            playlist += (playlist.contains("?") ? "&" : "?") + "token=" + Net.enc(token);
            if (!expires.isEmpty()) playlist += "&expires=" + Net.enc(expires);
        }
        JSONArray streams = new JSONArray();
        Set<String> seen = new HashSet<>();
        addStream(streams, seen, playlist, embed);
        if (streams.length() == 0) throw new Exception("لم يُعثر على بث VixSrc");
        JSONObject out = new JSONObject();
        out.put("streams", streams);
        out.put("embed", url);
        return out;
    }

    public static JSONObject extract(String url, String referer) throws Exception {
        try {
            URL in = new URL(url);
            if (isVixSrc(in.getHost())) return extractVixSrc(url, referer);
        } catch (Exception vixErr) {
            if (vixErr.getMessage() != null && vixErr.getMessage().contains("VixSrc")) throw vixErr;
        }
        JSONArray streams = new JSONArray();
        Set<String> seen = new HashSet<>();
        Deque<String[]> queue = new ArrayDeque<>(); // url, referer, depth
        queue.add(new String[]{url, referer == null ? "" : referer, "0"});
        Set<String> visited = new HashSet<>();
        String lastError = "";
        while (!queue.isEmpty() && visited.size() < 12) {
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
            // atob(...) and larger base64 blobs that decode to markup/urls (some hosters)
            Matcher ab = AT_B64.matcher(body);
            int atried = 0;
            while (ab.find() && atried < 12) {
                atried++;
                String dec = tryB64(ab.group(1));
                if (dec != null && (dec.contains("http") || dec.contains("m3u8") || dec.contains("file"))) scan(dec, streams, seen, r.finalUrl);
            }
            Matcher bm = Pattern.compile("[A-Za-z0-9+/=_-]{60,}").matcher(body);
            int tried = 0;
            while (bm.find() && tried < 12) {
                tried++;
                String dec = tryB64(bm.group());
                if (dec != null && (dec.contains("http") || dec.contains("m3u8") || dec.contains("file"))) scan(dec, streams, seen, r.finalUrl);
            }
            if (streams.length() == 0 && depth < 3) {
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

    private static String tryB64(String raw) {
        if (raw == null || raw.length() < 4) return null;
        String v = raw.replace("\n", "").replace("\r", "").trim();
        int[] flags = {android.util.Base64.DEFAULT, android.util.Base64.URL_SAFE | android.util.Base64.NO_PADDING};
        for (int f : flags) {
            try {
                String dec = new String(android.util.Base64.decode(v, f), "UTF-8");
                if (dec != null && !dec.isEmpty()) return dec;
            } catch (Exception ignored) {}
        }
        return null;
    }

    private static boolean looksLikeStream(String v) {
        String low = v.toLowerCase(Locale.ROOT);
        String path = low;
        int sch = low.indexOf("://");
        if (sch >= 0) {
            int slash = low.indexOf('/', sch + 3);
            path = slash < 0 ? "" : low.substring(slash);
        } else if (low.startsWith("//")) {
            int slash = low.indexOf('/', 2);
            path = slash < 0 ? "" : low.substring(slash);
        }
        if (path.isEmpty()) return false;
        String p = path.split("[?#]", 2)[0];
        if (p.matches(".*\\.(?:js|css|png|jpe?g|gif|svg|ico|webp|woff2?|ttf|html?)$")) return false;
        return p.matches(".*\\.(?:m3u8|mpd|mp4|webm|mkv|mov|m4v)$")
            || p.contains("/playlist/") || p.contains("/hls/") || p.contains("/manifest");
    }

    private static void scan(String body, JSONArray streams, Set<String> seen, String referer) {
        if (body == null) return;
        String norm = body.replace("\\/", "/").replace("\\u0026", "&").replace("\\u003D", "=")
            .replace("\\u003d", "=").replace("&amp;", "&").replace("&#038;", "&").replace("&quot;", "\"");
        Matcher m = STREAM.matcher(norm);
        while (m.find()) {
            String raw = Net.unescape(m.group());
            if (raw.startsWith("//")) raw = "https:" + raw;
            addStream(streams, seen, raw, referer);
        }
        Matcher pm = PROP.matcher(norm);
        int n = 0;
        while (pm.find() && n < 30) {
            n++;
            String raw = Net.unescape(pm.group(1));
            if (raw.startsWith("\\/")) raw = raw.replace("\\/", "/");
            if (!looksLikeStream(raw)) continue;
            String abs;
            if (raw.startsWith("http://") || raw.startsWith("https://")) abs = raw;
            else if (raw.startsWith("//")) abs = "https:" + raw;
            else { try { abs = Net.abs(referer, raw); } catch (Exception e) { abs = raw; } }
            addStream(streams, seen, abs, referer);
        }
    }

    private static void addStream(JSONArray streams, Set<String> seen, String url, String referer) {
        if (url == null) return;
        url = url.replaceAll("[\"',;]+$", "");
        if (url.contains("googlevideo") && url.contains("thumbnail")) return;
        if (AdBlock.blocked(url)) return;
        String key = url.split("\\?")[0];
        if (!seen.add(key)) return;
        try {
            JSONObject s = new JSONObject();
            s.put("url", url);
            s.put("referer", referer == null ? "" : referer);
            String low = url.toLowerCase(Locale.ROOT);
            s.put("type", (low.contains(".m3u8") || low.contains("m3u8") || low.contains("/playlist/")) ? "hls"
                : low.contains(".mpd") ? "dash" : "file");
            s.put("host", Net.host(url));
            streams.put(s);
        } catch (Exception ignored) {}
    }

    /** Dean Edwards packer unpack (p,a,c,k,e,d) without recursive regex over large scripts. */
    static String unpack(String body) {
        try {
            if (body == null) return null;
            int pos = 0;
            while ((pos = body.indexOf("eval(function(p,a,c,k,e,", pos)) >= 0) {
                int brace = body.indexOf("}('", pos);
                if (brace < 0) return null;
                int[] next = new int[1];
                String p = readJsString(body, brace + 2, next);
                if (p == null) { pos = brace + 3; continue; }
                int i = skipSpaces(body, next[0]);
                if (i >= body.length() || body.charAt(i) != ',') { pos = brace + 3; continue; }
                i = skipSpaces(body, i + 1);
                int aEnd = i; while (aEnd < body.length() && Character.isDigit(body.charAt(aEnd))) aEnd++;
                if (aEnd == i) { pos = brace + 3; continue; }
                int a = Integer.parseInt(body.substring(i, aEnd));
                i = skipSpaces(body, aEnd);
                if (i >= body.length() || body.charAt(i) != ',') { pos = brace + 3; continue; }
                i = skipSpaces(body, i + 1);
                int cEnd = i; while (cEnd < body.length() && Character.isDigit(body.charAt(cEnd))) cEnd++;
                if (cEnd == i) { pos = brace + 3; continue; }
                int c = Integer.parseInt(body.substring(i, cEnd));
                i = skipSpaces(body, cEnd);
                if (i >= body.length() || body.charAt(i) != ',') { pos = brace + 3; continue; }
                i = skipSpaces(body, i + 1);
                String dict = readJsString(body, i, next);
                if (dict == null) { pos = brace + 3; continue; }
                String[] k = dict.split("\\|", -1);
                for (int x = Math.min(c, k.length) - 1; x >= 0; x--) {
                    if (!k[x].isEmpty()) {
                        String token = toBase(x, a);
                        p = p.replaceAll("\\b" + Pattern.quote(token) + "\\b", Matcher.quoteReplacement(k[x]));
                    }
                }
                return p;
            }
            return null;
        } catch (Throwable e) { return null; }
    }

    private static int skipSpaces(String s, int i) {
        while (i < s.length() && Character.isWhitespace(s.charAt(i))) i++;
        return i;
    }

    private static String readJsString(String s, int quotePos, int[] next) {
        if (quotePos >= s.length()) return null;
        char q = s.charAt(quotePos);
        if (q != '\'' && q != '"') return null;
        StringBuilder out = new StringBuilder();
        for (int i = quotePos + 1; i < s.length(); i++) {
            char ch = s.charAt(i);
            if (ch == '\\' && i + 1 < s.length()) {
                char n = s.charAt(++i);
                if (n == 'n') out.append('\n');
                else if (n == 'r') out.append('\r');
                else if (n == 't') out.append('\t');
                else if (n == 'x' && i + 2 < s.length()) {
                    try { out.append((char)Integer.parseInt(s.substring(i + 1, i + 3), 16)); i += 2; }
                    catch (Exception e) { out.append('x'); }
                } else if (n == 'u' && i + 4 < s.length()) {
                    try { out.append((char)Integer.parseInt(s.substring(i + 1, i + 5), 16)); i += 4; }
                    catch (Exception e) { out.append('u'); }
                } else out.append(n);
            } else if (ch == q) {
                next[0] = i + 1;
                return out.toString();
            } else out.append(ch);
        }
        return null;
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
