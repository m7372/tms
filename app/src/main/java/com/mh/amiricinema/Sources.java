package com.mh.amiricinema;

import org.json.*;
import java.util.*;
import java.util.regex.*;

/**
 * Unified source layer. Item shape:
 * {source,id,title,poster,kind:movie|series|episode,year,rating,desc,slug,link,seriesTerm,seasons}
 * Detail shape: {item, episodes:[item...], seasons:int, servers:[{name,url,referer}]}
 */
public final class Sources {

    public static JSONArray categories(String source, String kind) throws Exception {
        switch (source) {
            case "vidsrc": return vidsrcCategories(kind);
            case "aloy": return aloyCategories(kind);
            case "egybest": return egybestCategories(kind);
            case "egydead": return egydeadCategories(kind);
            case "faselhd": return faselCategories(kind);
            case "topcineema": return topCategories(kind);
            case "akwam": return akwamCategories(kind);
            case "shahid4": return shahidCategories(kind);
            case "dfkz": return dfkzCategories(kind);
            default: return new JSONArray();
        }
    }

    public static JSONArray list(String source, String kind, int page) throws Exception {
        return list(source, kind, page, "");
    }
    public static JSONArray list(String source, String kind, int page, String cat) throws Exception {
        switch (source) {
            case "vidsrc": return vidsrcList(kind, cat);
            case "aloy": return aloyList(kind, page, cat);
            case "egybest": return egybestList(kind, page, cat);
            case "egydead": return egydeadList(kind, page, cat);
            case "faselhd": return faselList(kind, page, cat);
            case "topcineema": return topList(kind, page, cat);
            case "akwam": return akwamList(kind, page, cat);
            case "shahid4": return shahidList(kind, page, cat);
            case "dfkz": return dfkzList(kind, page, cat);
            default: throw new Exception("مصدر غير معروف: " + source);
        }
    }

    public static JSONArray search(String source, String q) throws Exception {
        switch (source) {
            case "vidsrc": return vidsrcSearch(q);
            case "aloy": return aloySearch(q);
            case "egybest": return egybestSearch(q);
            case "egydead": return egydeadSearch(q);
            case "faselhd": return faselSearch(q);
            case "topcineema": return topSearch(q);
            case "akwam": return akwamSearch(q);
            case "shahid4": return shahidSearch(q);
            case "dfkz": return dfkzSearch(q);
            default: throw new Exception("مصدر غير معروف: " + source);
        }
    }

    public static JSONObject detail(JSONObject item, int season) throws Exception {
        switch (item.optString("source")) {
            case "vidsrc": return vidsrcDetail(item, season);
            case "aloy": return aloyDetail(item);
            case "egybest": return egybestDetail(item);
            case "egydead": return egydeadDetail(item);
            case "faselhd": return faselDetail(item);
            case "topcineema": return topDetail(item);
            case "akwam": return akwamDetail(item);
            case "shahid4": return shahidDetail(item);
            case "dfkz": return dfkzDetail(item, season);
            default: throw new Exception("مصدر غير معروف");
        }
    }

    public static JSONArray servers(JSONObject item, int season, int episode) throws Exception {
        switch (item.optString("source")) {
            case "vidsrc": return vidsrcServers(item, season, episode);
            case "aloy": return aloyServers(item.optString("slug"));
            case "egybest": return egybestServers(item.optString("id"));
            case "egydead": return egydeadDetail(item).optJSONArray("servers");
            case "faselhd": return faselServers(item.optString("link"));
            case "topcineema": return topServers(item);
            case "akwam": return akwamServers(item.optString("link"));
            case "shahid4": return ayServers(SHAHID, item.optString("slug"));
            case "dfkz": return dfkzServers(item, season, episode);
            default: return new JSONArray();
        }
    }

    private static JSONObject item(String source, String id, String title, String poster, String kind) throws Exception {
        JSONObject o = new JSONObject();
        o.put("source", source); o.put("id", id); o.put("title", Net.stripTags(title));
        o.put("poster", poster == null ? "" : poster); o.put("kind", kind);
        return o;
    }
    private static JSONObject server(String name, String url, String referer) throws Exception {
        JSONObject o = new JSONObject();
        o.put("name", name); o.put("url", url); o.put("referer", referer);
        o.put("host", Net.host(url));
        return o;
    }

    // ---------------- Vidsrc (moviepire.co API, TMDB ids, 36 embed servers) ----------------
    private static final String VS_API = "https://moviepire.co";
    private static final String VS_REF = "https://vidsrc.win/ar/";

    private static JSONObject vsGet(String path) throws Exception {
        Net.Resp r = Net.fetch(VS_API + path, VS_REF, null);
        JSONObject d = new JSONObject(r.body);
        if (!d.optBoolean("success")) throw new Exception("vidsrc API رفض الطلب");
        return d;
    }
    private static JSONObject vsItem(JSONObject it) throws Exception {
        String type = it.optString("type", "movie");
        JSONObject o = item("vidsrc", it.optString("id"), it.optString("title"),
                it.optString("poster"), "series".equals(type) || "tv".equals(type) ? "series" : "movie");
        String date = it.optString("date");
        if (date.length() >= 4) o.put("year", date.substring(0, 4));
        if (it.has("rating")) o.put("rating", it.optString("rating"));
        if (it.has("description")) o.put("desc", it.optString("description"));
        return o;
    }
    private static JSONArray vidsrcCategories(String kind) throws Exception {
        JSONArray out = new JSONArray();
        if ("movie".equals(kind)) {
            out.put(new JSONObject().put("id", "trending").put("name", "الأكثر رواجًا"));
            out.put(new JSONObject().put("id", "popular").put("name", "الأكثر شعبية"));
            out.put(new JSONObject().put("id", "top").put("name", "الأعلى تقييمًا"));
            out.put(new JSONObject().put("id", "upcoming").put("name", "القادم قريبًا"));
        } else if ("series".equals(kind)) {
            out.put(new JSONObject().put("id", "trending").put("name", "الأكثر رواجًا"));
            out.put(new JSONObject().put("id", "popular").put("name", "الأكثر شعبية"));
            out.put(new JSONObject().put("id", "top").put("name", "الأعلى تقييمًا"));
            out.put(new JSONObject().put("id", "air").put("name", "يُعرض الآن"));
        }
        return out;
    }
    private static boolean vsCatMatches(String title, String cat, String kind) {
        String t = title == null ? "" : title.toLowerCase();
        boolean movie = t.contains("movie") || t.contains("movies");
        boolean series = t.contains("series") || t.contains("tv");
        if ("movie".equals(kind)) {
            if (!movie) return false;
            if ("trending".equals(cat)) return t.contains("trending");
            if ("popular".equals(cat)) return t.contains("popular");
            if ("top".equals(cat)) return t.contains("top rated");
            if ("upcoming".equals(cat)) return t.contains("upcoming");
        } else if ("series".equals(kind)) {
            if (!series) return false;
            if ("trending".equals(cat)) return t.contains("trending");
            if ("popular".equals(cat)) return t.contains("popular");
            if ("top".equals(cat)) return t.contains("top rated");
            if ("air".equals(cat)) return t.contains("on the air") || t.contains("on air");
        }
        return false;
    }
    private static JSONArray vidsrcList(String kind, String cat) throws Exception {
        String path = "series".equals(kind) ? "/series" : "movie".equals(kind) ? "/movie" : "/browse";
        JSONObject data = vsGet(path).optJSONObject("data");
        JSONArray out = new JSONArray(); Set<String> seen = new HashSet<>();
        JSONArray cols = data == null ? null : data.optJSONArray("collections");
        if (cols != null) for (int i = 0; i < cols.length(); i++) {
            JSONObject col = cols.getJSONObject(i);
            if (!"all".equals(kind) && cat != null && !cat.isEmpty()
                    && !vsCatMatches(col.optString("title"), cat, kind)) continue;
            JSONArray items = col.optJSONArray("items");
            if (items == null) continue;
            for (int j = 0; j < items.length(); j++) {
                JSONObject o = vsItem(items.getJSONObject(j));
                if (!"all".equals(kind) && !kind.equals(o.optString("kind"))) continue;
                if (seen.add(o.optString("kind") + o.optString("id"))) out.put(o);
            }
        }
        return out;
    }
    private static JSONArray vidsrcSearch(String q) throws Exception {
        JSONArray data = vsGet("/search?q=" + Net.enc(q)).optJSONArray("data");
        JSONArray out = new JSONArray();
        if (data != null) for (int i = 0; i < data.length(); i++) out.put(vsItem(data.getJSONObject(i)));
        return out;
    }
    private static JSONObject vidsrcDetail(JSONObject item, int season) throws Exception {
        boolean series = "series".equals(item.optString("kind"));
        JSONObject data = vsGet((series ? "/series/" : "/movie/") + item.optString("id")).optJSONObject("data");
        JSONObject out = new JSONObject(); JSONObject it = new JSONObject(item.toString());
        if (data != null) {
            it.put("desc", data.optString("description", it.optString("desc")));
            it.put("rating", data.optString("rating", it.optString("rating")));
            String date = data.optString("date");
            if (date.length() >= 4) it.put("year", date.substring(0, 4));
            Object genres = data.opt("genres");
            if (genres != null) it.put("genres", String.valueOf(genres));
        }
        out.put("item", it);
        int seasons = data == null ? (series ? 1 : 0) : Math.max(1, data.optInt("seasons", 1));
        out.put("seasons", series ? seasons : 0);
        JSONArray eps = new JSONArray();
        if (series) {
            JSONArray ed = vsGet("/episodes/" + item.optString("id") + "?s=" + Math.max(1, season)).optJSONArray("data");
            if (ed != null) for (int i = 0; i < ed.length(); i++) {
                JSONObject e = ed.getJSONObject(i);
                JSONObject eo = item("vidsrc", item.optString("id"),
                        "الحلقة " + e.optInt("number", i + 1) + (e.optString("title").isEmpty() ? "" : " — " + e.optString("title")),
                        e.optString("poster", it.optString("poster")), "episode");
                eo.put("season", Math.max(1, season)); eo.put("episode", e.optInt("number", i + 1));
                eo.put("desc", e.optString("description"));
                eps.put(eo);
            }
        }
        out.put("episodes", eps);
        out.put("servers", series ? new JSONArray() : vidsrcServers(it, 1, 1));
        return out;
    }
    private static final String[][] VS_PROVIDERS = {
        {"Cadmus","https://vidsrc.party/embed"},{"Apollo","https://braflix.dev/embed"},
        {"Braflix","https://api.cineby.homes/embed"},{"Bandit","https://embedbandit.com/embed"},
        {"Vidads","https://vidstuck.cc/embed"},{"Vault","https://vidvault.tech"},
        {"Bolt","https://vidbolt.xyz"},{"Azute","https://vidrock.to"},
        {"Vid","https://embed.wplay.me/embed"},{"Mist","https://play.xpass.top/e"},
        {"Peach","https://peachify.net/embed"},{"Nest","https://vidnest.fun"},
        {"Pass","https://vidcore.io"},{"Mistify","https://vaplayer.ru/embed"},
        {"Simplify","https://zxcstream.cc/player"},{"Cine","https://cinesrc.st/embed"},
        {"Vidmux","https://vidlux.site/embed"},{"Diablo","https://vsembed.ru/embed"},
        {"Italian","https://vixsrc.to"},{"Vidind","https://www.vidy.st"},
        {"Main","https://player.vidzee.wtf/embed"},{"Vidlink","https://vidlink.pro"},
        {"Nero","https://vidfast.pro"},{"Flixify","https://vidflix.club"},
        {"Astra","https://vidsrc.su/embed"},{"Vidplay","https://vidprime.top"},
        {"Hindi","https://www.viduki.net/1"},{"Vidsrc","https://vidsrc.sh/embed"},
        {"2embed","https://www.2embed.stream/embed"},{"PrimeWire","https://primesrc.me/embed"},
        {"French","https://frembed.blog/embed"},{"French No Ads","https://zenix.icu/embed"},
        {"Club","https://framextv.fun/embed"},{"Sage","https://player.way2movies.xyz/embed"},
        {"Aura","https://cinemaos.me/player"},{"Portuguese","https://superflixapi.boats"}
    };
    private static JSONArray vidsrcServers(JSONObject item, int season, int episode) throws Exception {
        boolean series = !"movie".equals(item.optString("kind"));
        String id = item.optString("id");
        JSONArray out = new JSONArray();
        for (String[] p : VS_PROVIDERS) {
            String name = p[0], base = p[1], url;
            if (!series) {
                if (name.equals("Simplify")) url = base + "/movie/" + id + "?autoplay=true";
                else if (name.equals("Hindi")) url = base + "/movie/?id=" + id;
                else if (name.equals("PrimeWire")) url = base + "/movie?tmdb=" + id;
                else if (name.equals("Italian")) url = base + "/movie/" + id + "?autoplay=true&lang=it";
                else if (name.equals("Portuguese")) url = base + "/filme/" + id;
                else if (name.equals("Club")) url = base + "/" + id;
                else url = base + "/movie/" + id;
            } else {
                if (name.equals("Simplify")) url = base + "/tv/" + id + "/" + season + "/" + episode + "?autoplay=true";
                else if (name.equals("Hindi")) url = base + "/tv/?id=" + id + "&s=" + season + "&e=" + episode;
                else if (name.equals("PrimeWire")) url = base + "/tv?tmdb=" + id + "&season=" + season + "&episode=" + episode;
                else if (name.equals("French")) url = base + "/serie/" + id + "?sa=" + season + "&epi=" + episode;
                else if (name.equals("Club")) url = base + "/" + id + "/" + season + "/" + episode;
                else if (name.equals("Italian")) url = base + "/tv/" + id + "/" + season + "/" + episode + "?autoplay=true&lang=it";
                else if (name.equals("Portuguese")) url = base + "/serie/" + id + "/" + season + "/" + episode;
                else if (name.equals("Vidlink")) url = base + "/tv/" + id + "/" + season + "/" + episode + "?autoplay=true&title=true&poster=true";
                else url = base + "/tv/" + id + "/" + season + "/" + episode;
                if (name.equals("Braflix")) url += (url.contains("?") ? "&" : "?") + "autonext=1&ds_lang=en";
            }
            out.put(server(name, url, VS_REF));
        }
        return out;
    }

    // ---------------- AloyTV (WP REST + /watch/<slug>/servers/) ----------------
    private static final String ALOY = "https://aloytv.video";
    private static JSONArray wpPosts(String base, String query) throws Exception {
        Net.Resp r = Net.fetchRetry(base + "/wp-json/wp/v2/posts?" + query, base + "/", null, "[", 4);
        String b = r.body == null ? "[]" : r.body.trim();
        int s = b.indexOf('['), e = b.lastIndexOf(']');
        if (s < 0 || e < s) throw new Exception("رد غير صالح من " + Net.host(base) + " (" + r.status + ")");
        return new JSONArray(b.substring(s, e + 1));
    }
    private static String wpPoster(JSONObject p) {
        try {
            JSONObject emb = p.optJSONObject("_embedded");
            if (emb == null) return "";
            JSONArray fm = emb.optJSONArray("wp:featuredmedia");
            if (fm == null || fm.length() == 0) return "";
            JSONObject m = fm.getJSONObject(0);
            JSONObject sizes = m.optJSONObject("media_details") == null ? null
                    : m.optJSONObject("media_details").optJSONObject("sizes");
            if (sizes != null) {
                for (String k : new String[]{"medium", "medium_large", "thumbnail", "full"}) {
                    JSONObject sz = sizes.optJSONObject(k);
                    if (sz != null && !sz.optString("source_url").isEmpty()) return sz.optString("source_url");
                }
            }
            return m.optString("source_url");
        } catch (Exception e) { return ""; }
    }
    private static final String WP_FIELDS = "_fields=id,slug,title,link,categories,series,featured_media,_links,_embedded&_embed=wp:featuredmedia";
    private static JSONObject aloyPostItem(JSONObject p) throws Exception {
        String slug = p.optString("slug");
        String kind = slug.startsWith("film-") ? "movie" : "episode";
        JSONObject o = item("aloy", String.valueOf(p.optInt("id")),
                p.optJSONObject("title") == null ? slug : p.optJSONObject("title").optString("rendered"),
                wpPoster(p), kind);
        o.put("slug", slug); o.put("link", p.optString("link"));
        JSONArray ser = p.optJSONArray("series");
        if (ser != null && ser.length() > 0) o.put("seriesTerm", ser.optInt(0));
        Matcher m = Pattern.compile("-e(\\d+)$").matcher(slug);
        if (m.find()) o.put("episode", Integer.parseInt(m.group(1)));
        return o;
    }
    private static String joinCats(int[] cats) {
        StringBuilder sb = new StringBuilder();
        for (int c : cats) { if (sb.length() > 0) sb.append(","); sb.append(c); }
        return sb.toString();
    }
    private static JSONArray aloyCategories(String kind) throws Exception {
        Net.Resp r = Net.fetch(ALOY + "/wp-json/wp/v2/categories?per_page=100&orderby=count&order=desc&_fields=id,name,count", ALOY + "/", null);
        JSONArray terms = new JSONArray(r.body);
        JSONArray out = new JSONArray();
        for (int i = 0; i < terms.length(); i++) {
            JSONObject t = terms.getJSONObject(i);
            String name = t.optString("name");
            if ("movie".equals(kind)) {
                if (!name.contains("افلام") && !name.contains("أفلام")) continue;
            } else if ("series".equals(kind) || "episode".equals(kind)) {
                if (!name.contains("مسلسلات") && !name.contains("مسلسل") && !name.contains("برامج") && !name.contains("رمضان")) continue;
            } else continue;
            JSONObject c = new JSONObject(); c.put("id", String.valueOf(t.optInt("id"))); c.put("name", name);
            out.put(c);
        }
        return out;
    }
    private static JSONArray aloyList(String kind, int page, String cat) throws Exception {
        JSONArray out = new JSONArray();
        if ("series".equals(kind)) {
            if (cat != null && !cat.isEmpty()) {
                JSONArray posts = wpPosts(ALOY, "categories=" + Net.enc(cat) + "&per_page=100&page=1&orderby=date&order=desc&" + WP_FIELDS);
                LinkedHashSet<Integer> tids = new LinkedHashSet<>();
                for (int i = 0; i < posts.length(); i++) {
                    JSONArray ser = posts.getJSONObject(i).optJSONArray("series");
                    if (ser != null && ser.length() > 0 && ser.optInt(0) > 0) tids.add(ser.optInt(0));
                }
                if (!tids.isEmpty()) {
                    StringBuilder ids = new StringBuilder();
                    for (Integer id : tids) { if (ids.length() > 0) ids.append(","); ids.append(id); }
                    Net.Resp tr = Net.fetch(ALOY + "/wp-json/wp/v2/series?include=" + ids + "&per_page=100&hide_empty=true", ALOY + "/", null);
                    JSONArray terms = new JSONArray(tr.body);
                    for (int i = 0; i < terms.length(); i++) {
                        JSONObject t = terms.getJSONObject(i);
                        JSONObject o = item("aloy", "term-" + t.optInt("id"), t.optString("name"), "", "series");
                        o.put("seriesTerm", t.optInt("id")); o.put("link", t.optString("link"));
                        o.put("count", t.optInt("count"));
                        out.put(o);
                    }
                }
                return out;
            }
            Net.Resp r = Net.fetch(ALOY + "/wp-json/wp/v2/series?per_page=40&page=" + page + "&orderby=id&order=desc&hide_empty=true", ALOY + "/", null);
            JSONArray terms = new JSONArray(r.body);
            for (int i = 0; i < terms.length(); i++) {
                JSONObject t = terms.getJSONObject(i);
                JSONObject o = item("aloy", "term-" + t.optInt("id"), t.optString("name"), "", "series");
                o.put("seriesTerm", t.optInt("id")); o.put("link", t.optString("link"));
                o.put("count", t.optInt("count"));
                out.put(o);
            }
            return out;
        }
        String q = "per_page=60&page=" + page + "&" + WP_FIELDS;
        if (cat != null && !cat.isEmpty()) q = "categories=" + Net.enc(cat) + "&" + q;
        JSONArray posts = wpPosts(ALOY, q);
        for (int i = 0; i < posts.length(); i++) {
            JSONObject o = aloyPostItem(posts.getJSONObject(i));
            if ("movie".equals(kind) && !"movie".equals(o.optString("kind"))) continue;
            out.put(o);
        }
        // movies are sparse in latest posts: pull more pages until we have some
        int p = page;
        while ("movie".equals(kind) && out.length() < 12 && p < page + 4) {
            p++;
            String q2 = "per_page=60&page=" + p + "&" + WP_FIELDS;
            if (cat != null && !cat.isEmpty()) q2 = "categories=" + Net.enc(cat) + "&" + q2;
            JSONArray more = wpPosts(ALOY, q2);
            if (more.length() == 0) break;
            for (int i = 0; i < more.length(); i++) {
                JSONObject o = aloyPostItem(more.getJSONObject(i));
                if ("movie".equals(o.optString("kind"))) out.put(o);
            }
        }
        return out;
    }
    private static JSONArray aloySearch(String q) throws Exception {
        JSONArray posts = wpPosts(ALOY, "search=" + Net.enc(q) + "&per_page=40&" + WP_FIELDS);
        JSONArray out = new JSONArray();
        for (int i = 0; i < posts.length(); i++) out.put(aloyPostItem(posts.getJSONObject(i)));
        return out;
    }
    private static JSONArray aloyEpisodes(int term) throws Exception {
        JSONArray out = new JSONArray();
        for (int page = 1; page <= 5; page++) {
            JSONArray posts = wpPosts(ALOY, "series=" + term + "&per_page=100&page=" + page + "&orderby=date&order=asc&" + WP_FIELDS);
            if (posts.length() == 0) break;
            for (int i = 0; i < posts.length(); i++) out.put(aloyPostItem(posts.getJSONObject(i)));
            if (posts.length() < 100) break;
        }
        // sort by episode number when present
        List<JSONObject> l = new ArrayList<>();
        for (int i = 0; i < out.length(); i++) l.add(out.getJSONObject(i));
        l.sort(Comparator.comparingInt(o -> o.optInt("episode", 9999)));
        JSONArray sorted = new JSONArray();
        for (JSONObject o : l) sorted.put(o);
        return sorted;
    }
    private static JSONObject aloyDetail(JSONObject item) throws Exception {
        JSONObject out = new JSONObject();
        out.put("item", item); out.put("seasons", 0);
        JSONArray eps = new JSONArray(); JSONArray servers = new JSONArray();
        if ("series".equals(item.optString("kind")) && item.optInt("seriesTerm") > 0) {
            eps = aloyEpisodes(item.optInt("seriesTerm"));
        } else {
            if (!item.optString("slug").isEmpty()) servers = aloyServers(item.optString("slug"));
            if (item.optInt("seriesTerm") > 0) eps = aloyEpisodes(item.optInt("seriesTerm"));
        }
        out.put("episodes", eps); out.put("servers", servers);
        return out;
    }
    private static JSONArray aloyServers(String slug) throws Exception {
        if (slug == null || slug.isEmpty()) return new JSONArray();
        Net.Resp r = Net.fetchRetry(ALOY + "/watch/" + slug + "/servers/", ALOY + "/", null, "ay-server-button", 3);
        String doc = r.body == null ? "" : r.body;
        if (!doc.contains("ay-server-button")) {
            Net.Resp go = Net.fetch(ALOY + "/go/" + slug + "/watch/", ALOY + "/", null);
            Matcher gm = Pattern.compile("data-go-continue\\s+href=[\"']([^\"']+)").matcher(go.body == null ? "" : go.body);
            if (gm.find()) {
                r = Net.fetch(Net.abs(ALOY, gm.group(1)), ALOY + "/", null);
                doc = r.body == null ? "" : r.body;
            }
        }
        JSONArray out = new JSONArray();
        Matcher m = Pattern.compile("<button\\b[^>]*class=\"[^\"]*ay-server-button[^\"]*\"([^>]*)>(.*?)</button>",
                Pattern.CASE_INSENSITIVE | Pattern.DOTALL).matcher(doc);
        while (m.find()) {
            String attrs = m.group(1), inner = m.group(2);
            String url = firstGroup(attrs, "data-server-url=[\"']([^\"']*)[\"']");
            String emb = firstGroup(attrs, "data-server-embed=[\"']([^\"']*)[\"']");
            String iframe = "";
            if (!emb.isEmpty()) {
                try {
                    String dec = new String(android.util.Base64.decode(emb, android.util.Base64.DEFAULT), "UTF-8");
                    iframe = firstGroup(dec, "<iframe\\b[^>]*\\bsrc=[\"']([^\"']+)[\"']");
                } catch (Exception ignored) {}
            }
            String u = Net.abs(ALOY, url.isEmpty() ? iframe : url);
            if (u.isEmpty() || !u.startsWith("http")) continue;
            String label = Net.stripTags(firstGroup(inner, "<span>(.*?)</span>"));
            out.put(server(label.isEmpty() ? Net.host(u) : label, u, ALOY + "/"));
        }
        return out;
    }

    // ---------------- EgyBest (HTML) ----------------
    private static final String EB = "https://egybest5.boats";
    private static JSONArray ebCards(String html, String kind) throws Exception {
        JSONArray out = new JSONArray(); Set<String> seen = new HashSet<>();
        Matcher m = Pattern.compile("<a href=\"[^\"]*watch\\.php\\?vid=([a-z0-9]+)\" title=\"([^\"]+)\"").matcher(html);
        while (m.find()) {
            String vid = m.group(1);
            if (!seen.add(vid)) continue;
            String after = html.substring(m.end(), Math.min(html.length(), m.end() + 1200));
            String poster = firstGroup(after, "<img src=\"([^\"]+)\"");
            if (poster.isEmpty()) poster = EB + "/uploads/thumbs/" + vid + ".jpg";
            JSONObject o = item("egybest", vid, m.group(2), Net.abs(EB, poster), kind);
            o.put("link", EB + "/watch.php?vid=" + vid);
            String q = Net.stripTags(firstGroup(after, "class=\"hot\"[^>]*>([^<]*)</span>"));
            if (!q.isEmpty()) o.put("quality", q);
            out.put(o);
        }
        return out;
    }
    private static final String[][] EB_SERIES_CATS = {
        {"arabic-series","مسلسلات عربية"},{"turkish-series","مسلسلات تركية"},
        {"hindi-series","مسلسلات هندية"},{"english-series","مسلسلات أجنبية"},
        {"asian-series","مسلسلات اسيوية"},{"modablaj","مسلسلات مدبلجة"},
        {"anime-series","مسلسلات انمي وكرتون"},{"ramadan-2019","مسلسلات رمضان"},
        {"lebanese-series","مسلسلات لبنانية"},{"tunisian-series","مسلسلات تونسية"},
        {"iraqi-series","مسلسلات عراقية"},{"syrian-series","مسلسلات سورية"},
        {"egyptian-series","مسلسلات مصرية"},{"khaliji-series","مسلسلات خليجية"},
        {"netflix-series","مسلسلات نتفلكس"},{"latin-series","مسلسلات لاتينية"},
        {"documentary-series","مسلسلات وثائقية"},{"chinese-series","مسلسلات صينية"},
        {"tv-shows","برامج تلفزيونية"}
    };
    private static JSONArray egybestCategories(String kind) throws Exception {
        JSONArray out = new JSONArray();
        if ("series".equals(kind) || "episode".equals(kind)) {
            for (String[] c : EB_SERIES_CATS) out.put(new JSONObject().put("id", c[0]).put("name", c[1]));
        }
        return out;
    }
    private static JSONArray egybestList(String kind, int page, String cat) throws Exception {
        if (("series".equals(kind) || "episode".equals(kind)) && cat != null && !cat.isEmpty()) {
            String path = "/category.php?cat=" + Net.enc(cat) + (page > 1 ? "&page=" + page : "");
            Net.Resp r = Net.fetch(EB + path, EB + "/home", null);
            if (r.status >= 400) throw new Exception("EgyBest رد " + r.status);
            return ebCards(r.body == null ? "" : r.body, "episode");
        }
        String path = "series".equals(kind) ? "/all-series.php" : "episode".equals(kind) ? "/episodes.php" : "/movies.php";
        if (page > 1) path += "?page=" + page;
        Net.Resp r = Net.fetch(EB + path, EB + "/home", null);
        if (r.status >= 400) throw new Exception("EgyBest رد " + r.status);
        return ebCards(r.body == null ? "" : r.body, "series".equals(kind) ? "episode" : kind);
    }
    private static JSONArray egybestSearch(String q) throws Exception {
        Net.Resp r = Net.fetch(EB + "/search.php?keywords=" + Net.enc(q), EB + "/home", null);
        if (r.status == 403) throw new Exception("بحث EgyBest محجوب حاليًا (Cloudflare 403) — جرّب مصدرًا آخر");
        if (r.status >= 400) throw new Exception("EgyBest رد " + r.status);
        return ebCards(r.body == null ? "" : r.body, "movie");
    }
    private static JSONArray egybestServers(String vid) throws Exception {
        Net.Resp r = Net.fetch(EB + "/embed.php?vid=" + vid, EB + "/", null);
        JSONArray out = new JSONArray();
        Matcher m = Pattern.compile("<iframe[^>]+src=[\"']([^\"']+)").matcher(r.body == null ? "" : r.body);
        while (m.find()) {
            String u = Net.abs(EB, m.group(1));
            out.put(server(Net.host(u), u, EB + "/"));
        }
        return out;
    }
    private static final Set<String> EB_KNOWN_CATS = new HashSet<>(Arrays.asList(
        "arabic-series","turkish-series","hindi-series","tv-shows","english-series","asian-series",
        "modablaj","anime-series","ramadan-2019","lebanese-series","tunisian-series","iraqi-series",
        "syrian-series","egyptian-series","khaliji-series","netflix-series","latin-series",
        "documentary-series","chinese-series","coming-soon","tv-channels","aflam-ayjy-bsit-awn-layin",
        "egybest-series-and-programs","download-complete-series-with-one-link"));
    private static JSONObject egybestDetail(JSONObject item) throws Exception {
        String vid = item.optString("id");
        Net.Resp r = Net.fetch(EB + "/watch.php?vid=" + vid, EB + "/home", null);
        String h = r.body == null ? "" : r.body;
        JSONObject it = new JSONObject(item.toString());
        String desc = firstGroup(h, "property=\"og:description\" content=\"([^\"]*)\"");
        if (!desc.isEmpty()) it.put("desc", Net.stripTags(desc));
        String poster = firstGroup(h, "property=\"og:image\" content=\"([^\"]*)\"");
        if (!poster.isEmpty()) it.put("poster", Net.abs(EB, poster));
        JSONArray eps = new JSONArray();
        // series category slug (not a known top category) -> episode list
        Matcher cm = Pattern.compile("category\\.php\\?cat=([^\"&]+)\"[^>]*>([^<]{2,60})</a>").matcher(h);
        String seriesSlug = "";
        while (cm.find()) {
            String slug = cm.group(1);
            if (!EB_KNOWN_CATS.contains(slug)) { seriesSlug = slug; break; }
        }
        if (!seriesSlug.isEmpty()) {
            try {
                Net.Resp cr = Net.fetch(EB + "/category.php?cat=" + Net.enc(seriesSlug), EB + "/home", null);
                JSONArray cards = ebCards(cr.body == null ? "" : cr.body, "episode");
                for (int i = 0; i < cards.length(); i++) eps.put(cards.getJSONObject(i));
            } catch (Exception ignored) {}
        }
        if (eps.length() == 0) {
            JSONArray rel = ebCards(h, "episode");
            for (int i = 0; i < rel.length() && eps.length() < 24; i++) {
                if (!rel.getJSONObject(i).optString("id").equals(vid)) eps.put(rel.getJSONObject(i));
            }
        }
        JSONObject out = new JSONObject();
        out.put("item", it); out.put("seasons", 0);
        out.put("episodes", eps);
        out.put("servers", egybestServers(vid));
        return out;
    }

    // ---------------- EgyDead (WP REST + POST View=1 serversList) ----------------
    private static final String ED = "https://tv12.egydead.live";
    private static JSONObject edPostItem(JSONObject p) throws Exception {
        String link = p.optString("link");
        String kind = link.contains("/episode/") ? "episode" : "movie";
        JSONObject o = item("egydead", String.valueOf(p.optInt("id")),
                p.optJSONObject("title") == null ? p.optString("slug") : p.optJSONObject("title").optString("rendered"),
                wpPoster(p), kind);
        o.put("slug", p.optString("slug")); o.put("link", link);
        return o;
    }
    private static JSONArray egydeadCategories(String kind) throws Exception {
        JSONArray out = new JSONArray();
        if ("movie".equals(kind) || "all".equals(kind)) {
            try {
                Net.Resp r = Net.fetch(ED + "/wp-json/wp/v2/egydead_genres?per_page=100&orderby=count&order=desc&_fields=id,name,count", ED + "/", null);
                JSONArray terms = new JSONArray(r.body);
                for (int i = 0; i < terms.length(); i++) {
                    JSONObject t = terms.getJSONObject(i);
                    if (t.optInt("count") <= 0) continue;
                    JSONObject c = new JSONObject(); c.put("id", String.valueOf(t.optInt("id"))); c.put("name", t.optString("name"));
                    out.put(c);
                }
            } catch (Exception ignored) {}
        }
        if ("series".equals(kind) || "episode".equals(kind) || "all".equals(kind)) {
            String html = "";
            try {
                Net.Resp r = Net.fetch(ED + "/series/", ED + "/", null);
                html = r.body == null ? "" : r.body;
                Matcher m = Pattern.compile("href=\"https://tv12\\.egydead\\.live/series-category/([^/\"']+)/?\"[^>]*>([^<]{2,80})</a>", Pattern.CASE_INSENSITIVE).matcher(html);
                Set<String> seen = new HashSet<>();
                while (m.find()) {
                    String slug = m.group(1), name = Net.stripTags(m.group(2));
                    if (name.isEmpty() || name.startsWith("افلام") || name.startsWith("أفلام") || !seen.add(slug)) continue;
                    JSONObject c = new JSONObject(); c.put("id", slug); c.put("name", name);
                    out.put(c);
                }
            } catch (Exception ignored) {}
        }
        return out;
    }
    private static JSONArray edHtmlCards(String html) throws Exception {
        JSONArray out = new JSONArray(); Set<String> seen = new HashSet<>();
        Matcher m = Pattern.compile("<a\\s+href=\"(https://tv12\\.egydead\\.live/(?:episode|movie)/[^\"]+)\"[^>]*title=\"([^\"]*)\"[^>]*>", Pattern.CASE_INSENSITIVE).matcher(html);
        while (m.find()) {
            String link = m.group(1), title = Net.stripTags(m.group(2));
            if (!seen.add(link)) continue;
            String block = html.substring(m.start(), Math.min(html.length(), m.end() + 1400));
            String poster = firstGroup(block, "<img[^>]+src=\"([^\"]+)\"");
            if (poster.isEmpty()) poster = firstGroup(block, "<img[^>]+data-src=\"([^\"]+)\"");
            String slug = link.replaceAll("/+$", "");
            slug = slug.substring(slug.lastIndexOf('/') + 1);
            String kind = link.contains("/episode/") ? "episode" : "movie";
            JSONObject o = item("egydead", slug, title.isEmpty() ? slug : title, Net.abs(ED, poster), kind);
            o.put("link", link); o.put("slug", slug);
            String cat = Net.stripTags(firstGroup(block, "class=\"cat_name\">([^<]+)<"));
            if (!cat.isEmpty()) o.put("quality", cat);
            out.put(o);
        }
        return out;
    }
    private static JSONArray egydeadList(String kind, int page, String cat) throws Exception {
        if ("series".equals(kind) || "episode".equals(kind)) {
            String url = ED + "/series/";
            if (cat != null && !cat.isEmpty()) url = ED + "/series-category/" + Net.enc(cat) + "/";
            if (page > 1) url += "?page=" + page;
            Net.Resp r = Net.fetch(url, ED + "/", null);
            return edHtmlCards(r.body == null ? "" : r.body);
        }
        String q = "per_page=40&page=" + page + "&orderby=date&order=desc&" + WP_FIELDS;
        if (cat != null && !cat.isEmpty()) q = "egydead_genres=" + Net.enc(cat) + "&" + q;
        JSONArray posts = wpPosts(ED, q);
        JSONArray out = new JSONArray();
        for (int i = 0; i < posts.length(); i++) {
            JSONObject o = edPostItem(posts.getJSONObject(i));
            if ("movie".equals(kind) && !"movie".equals(o.optString("kind"))) continue;
            if ("series".equals(kind) && !"episode".equals(o.optString("kind"))) continue;
            out.put(o);
        }
        return out;
    }
    private static JSONArray egydeadSearch(String q) throws Exception {
        JSONArray posts = wpPosts(ED, "search=" + Net.enc(q) + "&per_page=40&" + WP_FIELDS);
        JSONArray out = new JSONArray();
        for (int i = 0; i < posts.length(); i++) out.put(edPostItem(posts.getJSONObject(i)));
        return out;
    }
    private static JSONObject egydeadDetail(JSONObject item) throws Exception {
        String link = item.optString("link");
        if (link.isEmpty()) link = ED + "/" + item.optString("slug") + "/";
        Net.Resp r = Net.fetchRetry(link, ED + "/", "View=1", "serversList", 7);
        String h = r.body == null ? "" : r.body;
        JSONArray servers = new JSONArray();
        Matcher m = Pattern.compile("<li data-link=\"([^\"]+)\"><span><p>([^<]+)</p>").matcher(h);
        while (m.find()) servers.put(server(m.group(2).trim(), Net.abs(ED, m.group(1)), ED + "/"));
        JSONArray eps = new JSONArray(); Set<String> seen = new HashSet<>();
        Matcher em = Pattern.compile("href=\"([^\"]+/episode/([^\"]+?))/?\\?view=watch\"").matcher(h);
        while (em.find()) {
            String slug = em.group(2);
            if (!seen.add(slug)) continue;
            JSONObject eo = item("egydead", slug, slug.replace('-', ' '), item.optString("poster"), "episode");
            eo.put("slug", slug); eo.put("link", Net.abs(ED, em.group(1)) + "/");
            eps.put(eo);
        }
        JSONObject out = new JSONObject();
        out.put("item", item); out.put("seasons", 0);
        out.put("episodes", eps); out.put("servers", servers);
        return out;
    }

    // ---------------- shared WP helpers ----------------
    private static JSONObject wpItem(String source, JSONObject p, String kind) throws Exception {
        JSONObject o = item(source, String.valueOf(p.optInt("id")),
                p.optJSONObject("title") == null ? p.optString("slug") : p.optJSONObject("title").optString("rendered"),
                wpPoster(p), kind);
        o.put("slug", p.optString("slug")); o.put("link", p.optString("link"));
        JSONArray ser = p.optJSONArray("series");
        if (ser != null && ser.length() > 0) o.put("seriesTerm", ser.optInt(0));
        Matcher em = Pattern.compile("الحلقة\\s*(\\d+)").matcher(o.optString("title"));
        if (em.find()) o.put("episode", Integer.parseInt(em.group(1)));
        return o;
    }
    private static boolean hasCat(JSONObject p, int[] cats) {
        JSONArray c = p.optJSONArray("categories");
        if (c == null) return false;
        for (int i = 0; i < c.length(); i++) for (int x : cats) if (c.optInt(i) == x) return true;
        return false;
    }
    private static JSONArray ayServers(String base, String slug) throws Exception {
        if (slug == null || slug.isEmpty()) return new JSONArray();
        Net.Resp r = Net.fetchRetry(base + "/watch/" + slug + "/servers/", base + "/", null, "ay-server-button", 3);
        String doc = r.body == null ? "" : r.body;
        JSONArray out = new JSONArray(); Set<String> seen = new HashSet<>();
        Matcher m = Pattern.compile("<button\\b[^>]*class=\"[^\"]*ay-server-button[^\"]*\"([^>]*)>(.*?)</button>",
                Pattern.CASE_INSENSITIVE | Pattern.DOTALL).matcher(doc);
        while (m.find()) {
            String attrs = m.group(1), inner = m.group(2);
            String url = firstGroup(attrs, "data-server-url=[\"']([^\"']*)[\"']");
            String emb = firstGroup(attrs, "data-server-embed=[\"']([^\"']*)[\"']");
            String iframe = "";
            if (!emb.isEmpty()) {
                try {
                    String dec = new String(android.util.Base64.decode(emb, android.util.Base64.DEFAULT), "UTF-8");
                    iframe = firstGroup(dec, "<iframe\\b[^>]*\\bsrc=[\"']([^\"']+)[\"']");
                } catch (Exception ignored) {}
            }
            String u = Net.abs(base, iframe.isEmpty() ? url : iframe);
            if (u.isEmpty() || !u.startsWith("http") || !seen.add(u)) continue;
            String label = Net.stripTags(inner).replace("▶", "").trim();
            out.put(server(label.isEmpty() ? Net.host(u) : label, u, base + "/"));
        }
        return out;
    }
    private static JSONArray sortByEpisode(JSONArray in) throws Exception {
        List<JSONObject> l = new ArrayList<>();
        for (int i = 0; i < in.length(); i++) l.add(in.getJSONObject(i));
        l.sort(Comparator.comparingInt(o -> o.optInt("episode", 9999)));
        JSONArray out = new JSONArray();
        for (JSONObject o : l) out.put(o);
        return out;
    }
    private static String urlDecode(String s) {
        try { return java.net.URLDecoder.decode(s, "UTF-8"); } catch (Exception e) { return s; }
    }

    // ---------------- FaselHD (WP REST + /watch data-watch) ----------------
    private static final String FASEL = "https://faselhd.movizlands.com";
    private static final int[] FASEL_MOVIE_CATS = {242,251,243,359,408,300,526,299,256,34581};
    private static final int[] FASEL_SERIES_CATS = {26499,8554,9111,27854,28141,29489,8548,26500,27338,26511,29469,27339,29542,26907};
    private static String faselKind(JSONObject p) {
        if (hasCat(p, FASEL_SERIES_CATS)) return "episode";
        if (hasCat(p, FASEL_MOVIE_CATS)) return "movie";
        String t = p.optJSONObject("title") == null ? "" : p.optJSONObject("title").optString("rendered");
        return t.contains("فيلم") ? "movie" : "episode";
    }
    private static JSONArray faselCategories(String kind) throws Exception {
        String ids = ("movie".equals(kind)) ? joinCats(FASEL_MOVIE_CATS) : ("series".equals(kind) || "episode".equals(kind)) ? joinCats(FASEL_SERIES_CATS) : "";
        JSONArray out = new JSONArray();
        if (ids.isEmpty()) return out;
        Net.Resp r = Net.fetch(FASEL + "/wp-json/wp/v2/categories?include=" + ids + "&per_page=100&orderby=count&order=desc&_fields=id,name,count", FASEL + "/", null);
        JSONArray terms = new JSONArray(r.body);
        for (int i = 0; i < terms.length(); i++) {
            JSONObject t = terms.getJSONObject(i);
            if (t.optInt("count") <= 0) continue;
            JSONObject c = new JSONObject(); c.put("id", String.valueOf(t.optInt("id"))); c.put("name", t.optString("name"));
            out.put(c);
        }
        List<JSONObject> list = new ArrayList<>();
        for (int i = 0; i < out.length(); i++) list.add(out.getJSONObject(i));
        list.sort(Comparator.comparing(o -> o.optString("name")));
        JSONArray sorted = new JSONArray();
        for (JSONObject o : list) sorted.put(o);
        return sorted;
    }
    private static JSONArray faselList(String kind, int page, String cat) throws Exception {
        String q = "per_page=24&page=" + page + "&" + WP_FIELDS;
        if (cat != null && !cat.isEmpty()) q += "&categories=" + Net.enc(cat);
        else if ("movie".equals(kind)) q += "&categories=" + joinCats(FASEL_MOVIE_CATS);
        else if ("series".equals(kind) || "episode".equals(kind)) q += "&categories=" + joinCats(FASEL_SERIES_CATS);
        JSONArray posts = wpPosts(FASEL, q);
        JSONArray out = new JSONArray();
        for (int i = 0; i < posts.length(); i++) out.put(wpItem("faselhd", posts.getJSONObject(i), faselKind(posts.getJSONObject(i))));
        return out;
    }
    private static JSONArray faselSearch(String q) throws Exception {
        JSONArray posts = wpPosts(FASEL, "search=" + Net.enc(q) + "&per_page=40&" + WP_FIELDS);
        JSONArray out = new JSONArray();
        for (int i = 0; i < posts.length(); i++) out.put(wpItem("faselhd", posts.getJSONObject(i), faselKind(posts.getJSONObject(i))));
        return out;
    }
    private static JSONArray faselServers(String link) throws Exception {
        String watch = link.replaceAll("/+$", "") + "/watch";
        Net.Resp r = Net.fetchRetry(watch, FASEL + "/", null, "data-watch", 3);
        JSONArray out = new JSONArray(); Set<String> seen = new HashSet<>();
        Matcher m = Pattern.compile("<li[^>]+data-watch=\"([^\"]+)\"[^>]*>(.*?)</li>",
                Pattern.CASE_INSENSITIVE | Pattern.DOTALL).matcher(r.body == null ? "" : r.body);
        while (m.find()) {
            String u = Net.abs(FASEL, m.group(1));
            if (!u.startsWith("http") || !seen.add(u)) continue;
            String name = Net.stripTags(m.group(2).replaceAll("(?is)<noscript>.*?</noscript>", ""));
            out.put(server(name.isEmpty() ? Net.host(u) : name, u, FASEL + "/"));
        }
        return out;
    }
    private static JSONObject faselDetail(JSONObject item) throws Exception {
        JSONObject out = new JSONObject();
        out.put("item", item); out.put("seasons", 0);
        out.put("servers", faselServers(item.optString("link")));
        JSONArray eps = new JSONArray();
        if ("episode".equals(item.optString("kind"))) {
            try {
                Net.Resp r = Net.fetch(item.optString("link"), FASEL + "/", null);
                List<String> seriesLinks = new ArrayList<>();
                Matcher sm = Pattern.compile("href=\"([^\"]*/series/[^\"]+)\"").matcher(r.body == null ? "" : r.body);
                while (sm.find() && seriesLinks.size() < 6) {
                    String u = Net.abs(FASEL, sm.group(1));
                    if (!seriesLinks.contains(u)) seriesLinks.add(u);
                }
                String chosen = seriesLinks.isEmpty() ? "" : seriesLinks.get(0);
                for (String u : seriesLinks) if (urlDecode(u).contains("الموسم")) { chosen = u; break; }
                if (!chosen.isEmpty()) {
                    Net.Resp sr = Net.fetch(chosen, FASEL + "/", null);
                    Set<String> seen = new HashSet<>();
                    Matcher em = Pattern.compile("href=\"(https://faselhd\\.movizlands\\.com/[^\"]+)\"").matcher(sr.body == null ? "" : sr.body);
                    while (em.find()) {
                        String u = Net.unescape(em.group(1));
                        String dec = urlDecode(u);
                        if (!dec.contains("الحلقة") || dec.contains("/series/") || !seen.add(u)) continue;
                        String slug = dec.replaceAll("/+$", "");
                        slug = slug.substring(slug.lastIndexOf('/') + 1);
                        JSONObject eo = item("faselhd", slug, slug.replace('-', ' '), item.optString("poster"), "episode");
                        eo.put("slug", slug); eo.put("link", u);
                        Matcher nm = Pattern.compile("الحلقة-(\\d+)").matcher(slug);
                        if (nm.find()) eo.put("episode", Integer.parseInt(nm.group(1)));
                        eps.put(eo);
                    }
                    eps = sortByEpisode(eps);
                }
            } catch (Exception ignored) {}
        }
        out.put("episodes", eps);
        return out;
    }

    // ---------------- TopCineema (WP REST + Ajaxat Server.php) ----------------
    private static final String TOP = "https://topcineema.info";
    private static final int[] TOP_MOVIE_CATS = {3, 4, 5};
    private static final int[] TOP_SERIES_CATS = {7, 8, 9};
    private static JSONObject topItem(JSONObject p) throws Exception {
        JSONObject o = wpItem("topcineema", p, hasCat(p, TOP_MOVIE_CATS) ? "movie" : "episode");
        if (!p.optString("_poster").isEmpty()) o.put("poster", p.optString("_poster"));
        return o;
    }
    private static JSONArray topPosts(String query) throws Exception {
        // light fields (no _embed: this host cuts heavy chunked replies), posters in one media batch
        JSONArray posts = wpPosts(TOP, query + "&_fields=id,slug,title,link,categories,featured_media");
        StringBuilder ids = new StringBuilder();
        for (int i = 0; i < posts.length(); i++) {
            int fm = posts.getJSONObject(i).optInt("featured_media");
            if (fm > 0) { if (ids.length() > 0) ids.append(","); ids.append(fm); }
        }
        if (ids.length() > 0) {
            try {
                Net.Resp r = Net.fetchRetry(TOP + "/wp-json/wp/v2/media?include=" + ids
                        + "&per_page=100&_fields=id,source_url", TOP + "/", null, "[", 3);
                String b = r.body == null ? "[]" : r.body.trim();
                JSONArray media = new JSONArray(b.substring(b.indexOf('['), b.lastIndexOf(']') + 1));
                Map<Integer, String> map = new HashMap<>();
                for (int i = 0; i < media.length(); i++)
                    map.put(media.getJSONObject(i).optInt("id"), media.getJSONObject(i).optString("source_url"));
                for (int i = 0; i < posts.length(); i++) {
                    JSONObject p = posts.getJSONObject(i);
                    String poster = map.get(p.optInt("featured_media"));
                    if (poster != null) p.put("_poster", poster);
                }
            } catch (Exception ignored) {}
        }
        JSONArray out = new JSONArray();
        for (int i = 0; i < posts.length(); i++) out.put(topItem(posts.getJSONObject(i)));
        return out;
    }
    private static final String[][] TOP_CATS = {
        {"3","افلام اجنبي"},{"4","افلام اسيوي"},{"5","افلام انمي"},
        {"7","مسلسلات اجنبي"},{"9","مسلسلات اسيوية"},{"8","مسلسلات انمي"}
    };
    private static JSONArray topCategories(String kind) throws Exception {
        JSONArray out = new JSONArray();
        for (String[] c : TOP_CATS) {
            boolean movie = Integer.parseInt(c[0]) <= 5;
            if ("movie".equals(kind) && !movie) continue;
            if (("series".equals(kind) || "episode".equals(kind)) && movie) continue;
            out.put(new JSONObject().put("id", c[0]).put("name", c[1]));
        }
        return out;
    }
    private static JSONArray topList(String kind, int page, String cat) throws Exception {
        String q = "per_page=24&page=" + page;
        if (cat != null && !cat.isEmpty()) q += "&categories=" + Net.enc(cat);
        else if ("movie".equals(kind)) q += "&categories=" + joinCats(TOP_MOVIE_CATS);
        else if ("series".equals(kind) || "episode".equals(kind)) q += "&categories=" + joinCats(TOP_SERIES_CATS);
        return topPosts(q);
    }
    private static JSONArray topSearch(String q) throws Exception {
        return topPosts("search=" + Net.enc(q) + "&per_page=24");
    }
    private static JSONArray topServers(JSONObject item) throws Exception {
        String watch = item.optString("link").replaceAll("/+$", "") + "/watch/";
        Net.Resp r = Net.fetchRetry(watch, TOP + "/", null, "data-server=", 6);
        List<String[]> rows = new ArrayList<>();
        Matcher m = Pattern.compile("data-id=\"(\\d+)\" data-server=\"(\\d+)\" class=\"server--item[^\"]*\">.*?<span>([^<]+)</span>",
                Pattern.CASE_INSENSITIVE | Pattern.DOTALL).matcher(r.body == null ? "" : r.body);
        while (m.find()) rows.add(new String[]{m.group(1), m.group(2), m.group(3)});
        if (rows.isEmpty() && !item.optString("id").isEmpty())
            for (int i = 0; i < 12; i++) rows.add(new String[]{item.optString("id"), String.valueOf(i), ""});
        JSONArray out = new JSONArray(); Set<String> seen = new HashSet<>();
        for (String[] row : rows) {
            try {
                Net.Resp ar = Net.fetch(TOP + "/wp-content/themes/movies2023/Ajaxat/Single/Server.php",
                        watch, "id=" + row[0] + "&i=" + row[1]);
                String embed = firstGroup(ar.body == null ? "" : ar.body, "<iframe[^>]+src=\"([^\"]+)\"");
                embed = Net.abs(TOP, embed);
                if (embed.startsWith("http") && seen.add(embed))
                    out.put(server(row[2].trim().isEmpty() ? Net.host(embed) : row[2].trim(), embed, TOP + "/"));
            } catch (Exception ignored) {}
        }
        return out;
    }
    private static JSONObject topDetail(JSONObject item) throws Exception {
        JSONObject out = new JSONObject();
        out.put("item", item); out.put("seasons", 0);
        out.put("servers", topServers(item));
        JSONArray eps = new JSONArray();
        if ("episode".equals(item.optString("kind"))) {
            try {
                List<String> words = new ArrayList<>();
                Matcher wm = Pattern.compile("[A-Za-z]{2,}").matcher(item.optString("title"));
                while (wm.find()) {
                    String w = wm.group().toLowerCase();
                    if (!w.equals("the") && !w.equals("series") && !w.equals("season")) words.add(w);
                }
                if (!words.isEmpty()) {
                    JSONArray found = topSearch(String.join(" ", words));
                    for (int i = 0; i < found.length(); i++) {
                        JSONObject e = found.getJSONObject(i);
                        String t = e.optString("title").toLowerCase();
                        boolean ok = t.contains("الحلقة");
                        for (String w : words) if (!t.contains(w)) { ok = false; break; }
                        if (ok) eps.put(e);
                    }
                    eps = sortByEpisode(eps);
                }
            } catch (Exception ignored) {}
        }
        out.put("episodes", eps);
        return out;
    }

    // ---------------- Akwam (HTML cards + direct MP4 qualities) ----------------
    private static final String AKWAM = "https://akwam.ss";
    private static JSONArray akwamCards(String html) throws Exception {
        JSONArray out = new JSONArray(); Set<String> seen = new HashSet<>();
        String[] blocks = html.split("entry-box entry-box-1");
        for (int i = 1; i < blocks.length; i++) {
            String b = blocks[i];
            Matcher m = Pattern.compile("href=\"(https://akwam\\.ss/(movie|series|episode|shows)/(\\d+)/[^\"]+)\"").matcher(b);
            if (!m.find() || !seen.add(m.group(1))) continue;
            String type = m.group(2);
            String kind = "movie".equals(type) ? "movie" : "episode".equals(type) ? "episode" : "series";
            String title = Net.stripTags(firstGroup(b, "entry-title[^>]*>.*?<a[^>]*>(.*?)</a>"));
            String poster = firstGroup(b, "data-src=\"([^\"]+)\"");
            JSONObject o = item("akwam", m.group(3), title, Net.abs(AKWAM, poster), kind);
            o.put("link", Net.unescape(m.group(1)));
            String rating = firstGroup(b, "label rating\">.*?</i>([\\d.]+)");
            if (!rating.isEmpty()) o.put("rating", rating);
            String quality = Net.stripTags(firstGroup(b, "label quality\">([^<]+)<"));
            if (!quality.isEmpty()) o.put("quality", quality);
            out.put(o);
        }
        return out;
    }
    private static JSONArray akwamOptions(String html, String selectName) throws Exception {
        JSONArray out = new JSONArray();
        Matcher sm = Pattern.compile("<select[^>]*name=\"" + selectName + "\"[^>]*>(.*?)</select>", Pattern.CASE_INSENSITIVE | Pattern.DOTALL).matcher(html);
        if (!sm.find()) return out;
        Matcher om = Pattern.compile("<option[^>]*value=\"(\\d+)\"[^>]*>([^<]+)</option>", Pattern.CASE_INSENSITIVE).matcher(sm.group(1));
        while (om.find()) {
            String id = om.group(1), name = Net.stripTags(om.group(2));
            if ("0".equals(id) || name.isEmpty()) continue;
            out.put(new JSONObject().put("id", id).put("name", name));
        }
        return out;
    }
    private static JSONArray akwamCategories(String kind) throws Exception {
        if (!"movie".equals(kind) && !"series".equals(kind) && !"episode".equals(kind)) return new JSONArray();
        String path = "movie".equals(kind) ? "/movies" : "/series";
        Net.Resp r = Net.fetch(AKWAM + path, AKWAM + "/", null);
        String html = r.body == null ? "" : r.body;
        JSONArray opts = "movie".equals(kind) ? akwamOptions(html, "category") : akwamOptions(html, "language");
        if (opts.length() == 0 && "series".equals(kind)) opts = akwamOptions(html, "category");
        String prefix = "movie".equals(kind) ? "c:" : "l:";
        JSONArray out = new JSONArray();
        for (int i = 0; i < opts.length(); i++) {
            JSONObject o = opts.getJSONObject(i);
            o.put("id", prefix + o.optString("id"));
            out.put(o);
        }
        return out;
    }
    private static JSONArray akwamList(String kind, int page, String cat) throws Exception {
        String path = "movie".equals(kind) ? "/movies" : "series".equals(kind) ? "/series" : "/recent";
        List<String> q = new ArrayList<>();
        if (cat != null && !cat.isEmpty()) {
            if (cat.startsWith("c:")) q.add("category=" + Net.enc(cat.substring(2)));
            else if (cat.startsWith("l:")) q.add("language=" + Net.enc(cat.substring(2)));
        }
        if (page > 1) q.add("page=" + page);
        String url = AKWAM + path + (q.isEmpty() ? "" : "?" + String.join("&", q));
        Net.Resp r = Net.fetch(url, AKWAM + "/", null);
        if (r.status >= 400) throw new Exception("أكوام رد " + r.status);
        return akwamCards(r.body == null ? "" : r.body);
    }
    private static JSONArray akwamSearch(String q) throws Exception {
        Net.Resp r = Net.fetch(AKWAM + "/search?q=" + Net.enc(q), AKWAM + "/", null);
        if (r.status >= 400) throw new Exception("أكوام رد " + r.status);
        return akwamCards(r.body == null ? "" : r.body);
    }
    private static JSONArray akwamServers(String link) throws Exception {
        Net.Resp r = Net.fetch(link, AKWAM + "/", null);
        String h = r.body == null ? "" : r.body;
        Map<String, String> labels = new HashMap<>();
        Matcher lm = Pattern.compile("href=\"https://akwam\\.ss/download/(\\d+)/[^\"]+\"[^>]*>(.*?)</a>",
                Pattern.CASE_INSENSITIVE | Pattern.DOTALL).matcher(h);
        while (lm.find()) labels.put(lm.group(1), Net.stripTags(lm.group(2)));
        List<String> watchUrls = new ArrayList<>(); Set<String> seen = new HashSet<>();
        Matcher wm = Pattern.compile("href=\"(https://akwam\\.ss/watch/(\\d+)/(\\d+)/[^\"]+)\"").matcher(h);
        while (wm.find()) if (seen.add(wm.group(2))) watchUrls.add(Net.unescape(wm.group(1)));
        // resolve each watch page to direct MP4 sources, lowest quality first
        List<JSONObject> found = new ArrayList<>(); Set<String> seenQ = new HashSet<>();
        for (String wu : watchUrls) {
            try {
                Net.Resp wr = Net.fetch(wu, AKWAM + "/", null);
                Matcher sm = Pattern.compile("<source[^>]+>", Pattern.CASE_INSENSITIVE).matcher(wr.body == null ? "" : wr.body);
                while (sm.find()) {
                    String tag = sm.group();
                    String src = Net.unescape(firstGroup(tag, "src=\"([^\"]+)\""));
                    String size = firstGroup(tag, "size=\"([^\"]+)\"");
                    if (!src.startsWith("http") || !seenQ.add(size + src.split("\\?")[0])) continue;
                    int q = 0; try { q = Integer.parseInt(size.replaceAll("\\D", "")); } catch (Exception ignored) {}
                    JSONObject s = server("أكوام" + (q > 0 ? " " + q + "p" : ""), src, AKWAM + "/");
                    s.put("q", q);
                    found.add(s);
                }
            } catch (Exception ignored) {}
        }
        if (found.isEmpty()) {
            JSONArray out = new JSONArray();
            for (String wu : watchUrls) out.put(server("أكوام — مشاهدة", wu, AKWAM + "/"));
            return out;
        }
        found.sort(Comparator.comparingInt(s -> s.optInt("q", 9999)));
        JSONArray out = new JSONArray();
        for (JSONObject s : found) { s.remove("q"); out.put(s); }
        return out;
    }
    private static JSONObject akwamDetail(JSONObject item) throws Exception {
        JSONObject out = new JSONObject();
        out.put("item", item); out.put("seasons", 0);
        JSONArray eps = new JSONArray(); JSONArray servers = new JSONArray();
        if ("series".equals(item.optString("kind"))) {
            Net.Resp r = Net.fetch(item.optString("link"), AKWAM + "/", null);
            Set<String> seen = new HashSet<>();
            Matcher m = Pattern.compile("href=\"(https://akwam\\.ss/episode/(\\d+)/[^\"]+)\"[^>]*>(.*?)</a>",
                    Pattern.CASE_INSENSITIVE | Pattern.DOTALL).matcher(r.body == null ? "" : r.body);
            while (m.find()) {
                String u = Net.unescape(m.group(1));
                if (!seen.add(u)) continue;
                String title = Net.stripTags(m.group(3));
                JSONObject eo = item("akwam", m.group(2), title.isEmpty() ? "حلقة" : title,
                        item.optString("poster"), "episode");
                eo.put("link", u);
                Matcher nm = Pattern.compile("حلقة\\s*(\\d+)").matcher(title);
                if (nm.find()) eo.put("episode", Integer.parseInt(nm.group(1)));
                eps.put(eo);
            }
            eps = sortByEpisode(eps);
        } else {
            servers = akwamServers(item.optString("link"));
        }
        out.put("episodes", eps); out.put("servers", servers);
        return out;
    }

    // ---------------- Shahid4u (WP REST + ay servers, Referer required) ----------------
    private static final String SHAHID = "https://shahid4.cam";
    private static final int[] SHAHID_MOVIE_CATS = {362, 641, 1120, 32, 10259};
    private static final int[] SHAHID_SERIES_CATS = {73, 125, 174, 40, 109, 827, 1998};
    private static final String[][] SHAHID_CATS = {
        {"362","افلام اجنبي"},{"641","افلام اسيوية"},{"1120","افلام انمي"},{"32","افلام عربي"},{"10259","افلام هندي"},
        {"73","مسلسلات اجنبي"},{"125","مسلسلات اسيوية"},{"174","مسلسلات انمي"},{"40","مسلسلات تركية"},
        {"109","مسلسلات عربي"},{"827","مسلسلات مدبلجة"},{"1998","مسلسلات هندية"}
    };
    private static JSONArray shahidCategories(String kind) throws Exception {
        JSONArray out = new JSONArray();
        for (String[] c : SHAHID_CATS) {
            boolean movie = Integer.parseInt(c[0]) <= 10259 && (Integer.parseInt(c[0]) == 362 || Integer.parseInt(c[0]) == 641
                    || Integer.parseInt(c[0]) == 1120 || Integer.parseInt(c[0]) == 32 || Integer.parseInt(c[0]) == 10259);
            if ("movie".equals(kind) && !movie) continue;
            if (("series".equals(kind) || "episode".equals(kind)) && movie) continue;
            out.put(new JSONObject().put("id", c[0]).put("name", c[1]));
        }
        return out;
    }
    private static JSONObject shahidItem(JSONObject p) throws Exception {
        String slug = p.optString("slug");
        String kind = slug.startsWith("film-") ? "movie" : "episode";
        return wpItem("shahid4", p, kind);
    }
    private static JSONArray shahidList(String kind, int page, String cat) throws Exception {
        String q = "per_page=24&page=" + page + "&" + WP_FIELDS;
        if (cat != null && !cat.isEmpty()) q += "&categories=" + Net.enc(cat);
        else if ("movie".equals(kind)) q += "&categories=" + joinCats(SHAHID_MOVIE_CATS);
        else if ("series".equals(kind) || "episode".equals(kind)) q += "&categories=" + joinCats(SHAHID_SERIES_CATS);
        JSONArray posts = wpPosts(SHAHID, q);
        JSONArray out = new JSONArray();
        for (int i = 0; i < posts.length(); i++) out.put(shahidItem(posts.getJSONObject(i)));
        return out;
    }
    private static JSONArray shahidSearch(String q) throws Exception {
        JSONArray posts = wpPosts(SHAHID, "search=" + Net.enc(q) + "&per_page=40&" + WP_FIELDS);
        JSONArray out = new JSONArray();
        for (int i = 0; i < posts.length(); i++) out.put(shahidItem(posts.getJSONObject(i)));
        return out;
    }
    private static JSONObject shahidDetail(JSONObject item) throws Exception {
        JSONObject out = new JSONObject();
        out.put("item", item); out.put("seasons", 0);
        out.put("servers", ayServers(SHAHID, item.optString("slug")));
        JSONArray eps = new JSONArray();
        if (item.optInt("seriesTerm") > 0) {
            try {
                for (int page = 1; page <= 3; page++) {
                    JSONArray posts = wpPosts(SHAHID, "series=" + item.optInt("seriesTerm")
                            + "&per_page=100&page=" + page + "&orderby=date&order=asc&" + WP_FIELDS);
                    if (posts.length() == 0) break;
                    for (int i = 0; i < posts.length(); i++) eps.put(shahidItem(posts.getJSONObject(i)));
                    if (posts.length() < 100) break;
                }
                eps = sortByEpisode(eps);
            } catch (Exception ignored) {}
        }
        out.put("episodes", eps);
        return out;
    }

    // ---------------- DFKZ / ArabyPros API (arabypros.dfkz.site) ----------------
    private static final String DFKZ_KEY = "f1c451d07ffcd973d67ce69e2353a8c685b27e1a449b9da7";
    private static final String DFKZ = "https://arabypros.dfkz.site/" + DFKZ_KEY + "/api";
    private static final String DFKZ_REF = "https://arabypros.dfkz.site/";

    private static JSONObject dfkzGet(String path) throws Exception {
        Net.Resp r = Net.fetch(DFKZ + path, DFKZ_REF, null);
        JSONObject d = new JSONObject(r.body);
        if (!d.optBoolean("ok")) throw new Exception("DFKZ API رفض الطلب");
        return d;
    }
    private static JSONObject dfkzItem(JSONObject p) throws Exception {
        String type = p.optString("type");
        String kind = "movie".equals(type) ? "movie" : "series";
        JSONObject o = item("dfkz", String.valueOf(p.optInt("id")), p.optString("title"), p.optString("poster"), kind);
        if (p.optInt("year") > 0) o.put("year", String.valueOf(p.optInt("year")));
        JSONObject rating = p.optJSONObject("rating");
        if (rating != null && !rating.isNull("tmdb")) o.put("rating", rating.opt("tmdb"));
        if (!p.optString("description").isEmpty()) o.put("desc", p.optString("description"));
        JSONArray genres = p.optJSONArray("genres");
        if (genres != null && genres.length() > 0) {
            List<String> gs = new ArrayList<>();
            for (int i = 0; i < genres.length(); i++) gs.add(genres.optString(i));
            o.put("genres", String.join(" - ", gs));
        }
        return o;
    }
    private static String dfkzGenreLabel(String name) {
        if ("حركة".equals(name)) return "أكشن";
        if ("رومنسية".equals(name)) return "رومانسي";
        return name;
    }
    private static JSONArray dfkzCategories(String kind) throws Exception {
        JSONArray out = new JSONArray();
        if ("movie".equals(kind)) {
            try {
                JSONObject filters = dfkzGet("/filters").optJSONObject("data");
                JSONArray genres = filters == null ? null : filters.optJSONArray("genres");
                if (genres != null) for (int i = 0; i < genres.length(); i++) {
                    JSONObject g = genres.getJSONObject(i);
                    String slug = g.optString("slug");
                    if (slug.isEmpty()) continue;
                    out.put(new JSONObject().put("id", "g:" + slug).put("name", dfkzGenreLabel(g.optString("name", slug))));
                }
            } catch (Exception ignored) {}
        } else if ("series".equals(kind) || "episode".equals(kind)) {
            String[][] cats = {
                {"k:arabic", "عربية"}, {"k:foreign", "أجنبية"}, {"c:IN", "هندية"},
                {"k:turkish", "تركية"}, {"k:asian", "آسيوية"}, {"k:gulf", "خليجية"},
                {"k:anime", "أنمي"}, {"k:ramadan", "رمضان"}, {"k:program", "برامج"}
            };
            for (String[] c : cats) out.put(new JSONObject().put("id", c[0]).put("name", c[1]));
        }
        return out;
    }
    private static JSONArray dfkzList(String kind, int page, String cat) throws Exception {
        String path = "movie".equals(kind) ? "/movies" : ("series".equals(kind) || "episode".equals(kind)) ? "/series" : "/latest";
        List<String> q = new ArrayList<>();
        q.add("page=" + page);
        if (cat != null && !cat.isEmpty()) {
            if (cat.startsWith("g:")) q.add("genre=" + Net.enc(cat.substring(2)));
            else if (cat.startsWith("k:")) q.add("kind=" + Net.enc(cat.substring(2)));
            else if (cat.startsWith("c:")) q.add("country=" + Net.enc(cat.substring(2)));
        }
        JSONObject d = dfkzGet(path + "?" + String.join("&", q));
        JSONArray arr = d.optJSONArray("data");
        JSONArray out = new JSONArray();
        if (arr != null) for (int i = 0; i < arr.length(); i++) {
            JSONObject o = dfkzItem(arr.getJSONObject(i));
            if ("series".equals(kind) && !"series".equals(o.optString("kind"))) continue;
            if ("movie".equals(kind) && !"movie".equals(o.optString("kind"))) continue;
            out.put(o);
        }
        return out;
    }
    private static JSONArray dfkzSearch(String q) throws Exception {
        JSONObject d = dfkzGet("/search?q=" + Net.enc(q) + "&page=1");
        JSONArray arr = d.optJSONArray("data");
        JSONArray out = new JSONArray();
        if (arr != null) for (int i = 0; i < arr.length(); i++) out.put(dfkzItem(arr.getJSONObject(i)));
        return out;
    }
    private static JSONArray dfkzServers(JSONArray arr) throws Exception {
        JSONArray out = new JSONArray(); Set<String> seen = new HashSet<>();
        if (arr == null) return out;
        for (int i = 0; i < arr.length(); i++) {
            JSONObject s = arr.getJSONObject(i);
            String u = Net.abs(DFKZ_REF, s.optString("url"));
            if (!u.startsWith("http") || !seen.add(u)) continue;
            String name = s.optString("name");
            if (name.isEmpty()) name = s.optString("provider");
            if (name.isEmpty()) name = Net.host(u);
            String q = s.optString("quality");
            if (!q.isEmpty()) name += " · " + q;
            out.put(server(name, u, DFKZ_REF));
        }
        return out;
    }
    private static JSONObject dfkzEnrich(JSONObject item, JSONObject data) throws Exception {
        JSONObject it = new JSONObject(item.toString());
        if (data == null) return it;
        if (!data.optString("title").isEmpty()) it.put("title", data.optString("title"));
        if (!data.optString("poster").isEmpty()) it.put("poster", data.optString("poster"));
        if (data.optInt("year") > 0) it.put("year", String.valueOf(data.optInt("year")));
        JSONObject rating = data.optJSONObject("rating");
        if (rating != null && !rating.isNull("tmdb")) it.put("rating", rating.opt("tmdb"));
        if (!data.optString("description").isEmpty()) it.put("desc", data.optString("description"));
        JSONArray genres = data.optJSONArray("genres");
        if (genres != null && genres.length() > 0) {
            List<String> gs = new ArrayList<>();
            for (int i = 0; i < genres.length(); i++) gs.add(genres.optString(i));
            it.put("genres", String.join(" - ", gs));
        }
        return it;
    }
    private static JSONObject dfkzDetail(JSONObject item, int season) throws Exception {
        JSONObject out = new JSONObject();
        String kind = item.optString("kind");
        String id = item.optString("id");
        if ("episode".equals(kind)) {
            JSONObject d = dfkzGet("/episodes/" + id).optJSONObject("data");
            if (d == null) throw new Exception("الحلقة غير متاحة");
            JSONObject it = new JSONObject(item.toString());
            if (!d.optString("title").isEmpty()) it.put("title", d.optString("title"));
            if (!d.optString("thumb").isEmpty()) it.put("poster", d.optString("thumb"));
            out.put("item", it); out.put("seasons", 0); out.put("episodes", new JSONArray());
            out.put("servers", dfkzServers(d.optJSONArray("servers")));
            return out;
        }
        String path = "movie".equals(kind) ? "/movies/" : "/series/";
        JSONObject d = dfkzGet(path + id).optJSONObject("data");
        if (d == null) throw new Exception("العمل غير متاح");
        JSONObject it = dfkzEnrich(item, d);
        out.put("item", it);
        if ("movie".equals(kind)) {
            out.put("seasons", 0); out.put("episodes", new JSONArray());
            out.put("servers", dfkzServers(d.optJSONArray("servers")));
            return out;
        }
        JSONArray seasons = d.optJSONArray("seasons");
        JSONArray eps = new JSONArray();
        if (seasons != null && seasons.length() > 0) {
            int idx = -1;
            for (int i = 0; i < seasons.length(); i++) {
                if (seasons.getJSONObject(i).optInt("number", i + 1) == season) { idx = i; break; }
            }
            if (idx < 0) idx = Math.min(Math.max(season - 1, 0), seasons.length() - 1);
            JSONObject sn = seasons.getJSONObject(idx);
            int sNum = sn.optInt("number", idx + 1);
            JSONArray list = sn.optJSONArray("episodes");
            if (list != null) for (int i = 0; i < list.length(); i++) {
                JSONObject e = list.getJSONObject(i);
                String title = e.optString("title");
                if (title.isEmpty()) title = e.optString("label");
                String poster = e.optString("thumb");
                if (poster.isEmpty()) poster = it.optString("poster");
                JSONObject eo = item("dfkz", String.valueOf(e.optInt("id")), title, poster, "episode");
                eo.put("episode", e.optInt("number", i + 1)); eo.put("season", sNum);
                eo.put("desc", e.optString("label"));
                eps.put(eo);
            }
            out.put("seasons", seasons.length());
        } else out.put("seasons", 0);
        out.put("episodes", eps);
        out.put("servers", new JSONArray());
        return out;
    }
    private static JSONArray dfkzServers(JSONObject item, int season, int episode) throws Exception {
        String kind = item.optString("kind");
        if ("episode".equals(kind) || "movie".equals(kind)) {
            return dfkzDetail(item, 1).optJSONArray("servers");
        }
        JSONObject d = dfkzGet("/series/" + item.optString("id")).optJSONObject("data");
        JSONArray seasons = d == null ? null : d.optJSONArray("seasons");
        if (seasons != null) for (int i = 0; i < seasons.length(); i++) {
            JSONObject sn = seasons.getJSONObject(i);
            if (sn.optInt("number", i + 1) != season) continue;
            JSONArray eps = sn.optJSONArray("episodes");
            if (eps == null) break;
            for (int j = 0; j < eps.length(); j++) {
                JSONObject e = eps.getJSONObject(j);
                if (e.optInt("number", j + 1) == episode) {
                    JSONObject ed = dfkzGet("/episodes/" + e.optInt("id")).optJSONObject("data");
                    return dfkzServers(ed == null ? null : ed.optJSONArray("servers"));
                }
            }
        }
        return new JSONArray();
    }

    private static String firstGroup(String s, String regex) {
        if (s == null) return "";
        Matcher m = Pattern.compile(regex, Pattern.CASE_INSENSITIVE | Pattern.DOTALL).matcher(s);
        return m.find() ? Net.unescape(m.group(1)) : "";
    }
}
