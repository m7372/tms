package com.mh.amiricinema;

import android.webkit.WebResourceResponse;
import java.io.ByteArrayInputStream;
import java.util.*;

/** Blocks common ad/tracker requests and scrubs ad overlays/popups inside embedded WebView players. */
public final class AdBlock {
    private static final String[] HOSTS = {
        "doubleclick.net", "googlesyndication.com", "googleadservices.com", "googleads.",
        "googletagservices.com", "googletagmanager.com", "amazon-adsystem.com",
        "adsterra.com", "highperformanceformat.com", "profitableratecpm.com",
        "popads.net", "popcash.net", "propellerads.com", "exoclick.com", "juicyads.com",
        "trafficjunky.com", "hilltopads.net", "adcash.com", "clickadu.com", "onclickads.net",
        "bidgear.com", "galaksion.com", "mgid.com", "taboola.com", "outbrain.com",
        "revcontent.com", "adskeeper.com", "pushnami.com", "notifystat.com",
        "adnxs.com", "criteo.com", "pubmatic.com", "rubiconproject.com", "openx.net",
        "smartadserver.com", "adform.net", "ad-maven.com", "admaven.com", "vidoomy.com",
        "spotxchange.com", "springserve.com", "tremorhub.com", "teads.tv", "adroll.com",
        "yieldmo.com", "33across.com", "sharethrough.com", "loopme.me", "an.yandex.ru",
        "ads.yandex.com", "pagead2.googlesyndication.com", "adservice.google.com"
    };
    private static final String[] PATH_TOKENS = {
        "ads", "ad", "advert", "adserver", "adservice", "popup", "popunder", "prebid",
        "vast", "banner", "interstitial", "sponsor"
    };
    private static final String[] JS_SELECTORS = {
        ".adsbygoogle", "ins.adsbygoogle", "[id^=\"google_ads\"]", "[id*=\"google_ads\"]",
        "[class*=\"adsbygoogle\"]", ".ad-overlay", ".ads-overlay", ".ad-container",
        ".ads-container", ".ad-wrapper", ".ads-wrapper", ".popunder", ".popup-ad",
        ".ad-popup", ".interstitial", "iframe[src*=\"ads\"]", "iframe[id*=\"ad-\"]",
        "iframe[class*=\"ad-\"]"
    };

    public static boolean blocked(String url) {
        if (url == null) return false;
        String low = url.toLowerCase(Locale.ROOT);
        try {
            java.net.URI u = java.net.URI.create(low);
            String host = u.getHost();
            if (host == null) return false;
            for (String d : HOSTS) {
                if (host.equals(d) || host.endsWith("." + d) || host.contains(d)) return true;
            }
            if (host.matches("(^|\\.)(ads?|adserver|adservice|advert(?:is\\w*)?|popads|popcash|propellerads|adsterra|exoclick|juicyads|trafficjunky|hilltopads|adcash|clickadu|onclickads|bidgear|galaksion)(\\.|$)")) return true;
            String path = u.getPath();
            if (path != null) {
                for (String seg : path.split("/")) {
                    if (seg.isEmpty()) continue;
                    String name = seg.contains(".") ? seg.substring(0, seg.lastIndexOf('.')) : seg;
                    for (String tok : PATH_TOKENS) {
                        if (name.equals(tok) || name.startsWith(tok + "-") || name.startsWith(tok + "_") || name.startsWith(tok + ".")) return true;
                    }
                }
            }
        } catch (Exception ignored) {}
        return false;
    }

    public static WebResourceResponse empty() {
        return new WebResourceResponse("text/plain", "utf-8", 204, "No Content",
            new HashMap<String, String>(), new ByteArrayInputStream(new byte[0]));
    }

    public static final String JS;
    static {
        StringBuilder sb = new StringBuilder();
        sb.append("(function(){");
        sb.append("try{Object.defineProperty(window,'open',{value:function(){return null;},writable:false,configurable:false});}catch(e){try{window.open=function(){return null;};}catch(e2){}}");
        sb.append("try{window.alert=function(){};window.confirm=function(){return false;};window.prompt=function(){return null;};}catch(e){}");
        sb.append("var sel=").append(jsString(String.join(",", JS_SELECTORS))).append(";");
        sb.append("function clean(){try{Array.prototype.forEach.call(document.querySelectorAll(sel),function(e){e.style.setProperty('display','none','important');e.style.setProperty('pointer-events','none','important');});}catch(e){}");
        sb.append("try{Array.prototype.forEach.call(document.querySelectorAll('a[target=\"_blank\"]'),function(a){a.removeAttribute('target');});}catch(e){}}");
        sb.append("var css=document.createElement('style');css.textContent='.adsbygoogle,.ad-overlay,.ads-overlay,.ad-container,.ads-container,.ad-wrapper,.ads-wrapper,.popunder,.popup-ad,.ad-popup,.interstitial{display:none!important;pointer-events:none!important;}';");
        sb.append("(document.head||document.documentElement).appendChild(css);");
        sb.append("document.addEventListener('click',function(e){var a=e.target&&e.target.closest?e.target.closest('a'):null;if(!a)return;var h=a.getAttribute('href')||'';if(/^https?:/i.test(h)&&a.target==='_blank'){e.preventDefault();e.stopPropagation();}},true);");
        sb.append("setInterval(clean,800);clean();");
        sb.append("})();");
        JS = sb.toString();
    }

    private static String jsString(String s) {
        return "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n") + "\"";
    }
}
