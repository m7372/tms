package com.mh.amiricinema;

import android.app.Activity;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.view.*;
import android.webkit.*;
import android.widget.TextView;
import java.util.*;

public class MainActivity extends Activity {
    private WebView web;
    private View customView;
    private WebChromeClient.CustomViewCallback customCallback;
    private FrameLayoutHolder holder;
    private WebView embedWeb;
    private android.widget.FrameLayout embedRoot;
    private String embedMainHost;

    private static class FrameLayoutHolder extends android.widget.FrameLayout {
        FrameLayoutHolder(android.content.Context c) { super(c); }
    }

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        getWindow().setStatusBarColor(Color.BLACK);
        getWindow().setNavigationBarColor(Color.BLACK);
        holder = new FrameLayoutHolder(this);
        holder.setBackgroundColor(Color.BLACK);
        web = new WebView(this);
        web.setBackgroundColor(Color.BLACK);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setMediaPlaybackRequiresUserGesture(false);
        s.setLoadWithOverviewMode(true);
        s.setUseWideViewPort(true);
        s.setMixedContentMode(WebSettings.MIXED_CONTENT_ALWAYS_ALLOW);
        s.setUserAgentString(Net.UA);
        s.setCacheMode(WebSettings.LOAD_DEFAULT);
        web.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest req) {
                String u = req.getUrl().toString();
                return !(u.startsWith("file:///android_asset/") || u.startsWith("http://127.0.0.1"));
            }
        });
        web.setWebChromeClient(chromeClient());
        Engine engine = new Engine(this, web);
        engine.startProxy();
        web.addJavascriptInterface(engine, "Android");
        holder.addView(web, new android.widget.FrameLayout.LayoutParams(-1, -1));
        setContentView(holder);
        web.loadUrl("file:///android_asset/index.html");
    }

    private WebChromeClient chromeClient() {
        return new WebChromeClient() {
            @Override public void onShowCustomView(View view, CustomViewCallback cb) {
                if (customView != null) { cb.onCustomViewHidden(); return; }
                customView = view; customCallback = cb;
                holder.addView(view, new android.widget.FrameLayout.LayoutParams(-1, -1));
                web.setVisibility(View.GONE);
                getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
                hideSystemUi();
            }
            @Override public void onHideCustomView() {
                exitCustomView();
            }
        };
    }

    public void openEmbed(String url, String referer) {
        if (url == null || !(url.startsWith("http://") || url.startsWith("https://"))) return;
        closeEmbed();
        try {
            web.evaluateJavascript("(function(){var v=document.getElementById('video');if(v){try{v.pause();}catch(e){}}})()", null);
        } catch (Exception ignored) {}
        embedWeb = new WebView(this);
        embedWeb.setBackgroundColor(Color.BLACK);
        WebSettings es = embedWeb.getSettings();
        es.setJavaScriptEnabled(true);
        es.setDomStorageEnabled(true);
        es.setMediaPlaybackRequiresUserGesture(false);
        es.setLoadWithOverviewMode(true);
        es.setUseWideViewPort(true);
        es.setMixedContentMode(WebSettings.MIXED_CONTENT_ALWAYS_ALLOW);
        es.setUserAgentString(Net.UA);
        es.setCacheMode(WebSettings.LOAD_DEFAULT);
        es.setJavaScriptCanOpenWindowsAutomatically(false);
        es.setSupportMultipleWindows(false);
        embedMainHost = Uri.parse(url).getHost();
        embedWeb.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest req) {
                String u = req.getUrl().toString();
                if (AdBlock.blocked(u)) return true;
                if (req.isForMainFrame()) {
                    String host = req.getUrl().getHost();
                    if (host != null && embedMainHost != null && !host.equalsIgnoreCase(embedMainHost)
                        && !host.endsWith("." + embedMainHost) && !embedMainHost.endsWith("." + host)) return true;
                }
                return !(u.startsWith("http://") || u.startsWith("https://") || u.startsWith("about:blank") || u.startsWith("data:"));
            }
            @Override public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest req) {
                if (AdBlock.blocked(req.getUrl().toString())) return AdBlock.empty();
                return super.shouldInterceptRequest(v, req);
            }
            @Override public void onPageCommitVisible(WebView v, String u) {
                v.evaluateJavascript(AdBlock.JS, null);
            }
            @Override public void onPageFinished(WebView v, String u) {
                v.evaluateJavascript(AdBlock.JS, null);
            }
        });
        embedWeb.setWebChromeClient(chromeClient());
        embedRoot = new android.widget.FrameLayout(this);
        embedRoot.setBackgroundColor(Color.BLACK);
        embedRoot.addView(embedWeb, new android.widget.FrameLayout.LayoutParams(-1, -1));
        TextView close = new TextView(this);
        close.setText("✕");
        close.setTextColor(Color.WHITE);
        close.setTextSize(22);
        close.setGravity(Gravity.CENTER);
        close.setBackgroundColor(0xB0000000);
        int sz = dp(44);
        android.widget.FrameLayout.LayoutParams lp = new android.widget.FrameLayout.LayoutParams(sz, sz, Gravity.TOP | Gravity.START);
        lp.setMargins(dp(8), dp(8), 0, 0);
        close.setOnClickListener(v -> closeEmbed());
        embedRoot.addView(close, lp);
        holder.addView(embedRoot, new android.widget.FrameLayout.LayoutParams(-1, -1));
        Map<String, String> headers = new HashMap<>();
        if (referer != null && !referer.isEmpty()) headers.put("Referer", referer);
        headers.put("User-Agent", Net.UA);
        embedWeb.loadUrl(url, headers);
    }

    public void closeEmbed() {
        if (embedRoot == null) return;
        if (customView != null) exitCustomView();
        try { holder.removeView(embedRoot); } catch (Exception ignored) {}
        try { embedWeb.stopLoading(); embedWeb.destroy(); } catch (Exception ignored) {}
        embedRoot = null;
        embedWeb = null;
        embedMainHost = null;
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private void hideSystemUi() {
        getWindow().getDecorView().setSystemUiVisibility(
            View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
            | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
            | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_LAYOUT_STABLE);
    }

    private void exitCustomView() {
        if (customView == null) return;
        holder.removeView(customView);
        customView = null;
        web.setVisibility(View.VISIBLE);
        if (customCallback != null) customCallback.onCustomViewHidden();
        customCallback = null;
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
    }

    @Override public void onBackPressed() {
        if (customView != null) {
            exitCustomView();
            return;
        }
        if (embedRoot != null) {
            closeEmbed();
            return;
        }
        web.evaluateJavascript("window.__back?window.__back():false", v -> {
            if (!"true".equals(v)) finish();
        });
    }

    @Override protected void onPause() {
        super.onPause();
        if (embedWeb != null) embedWeb.onPause();
        if (web != null) web.onPause();
    }
    @Override protected void onResume() {
        super.onResume();
        if (embedWeb != null) embedWeb.onResume();
        if (web != null) web.onResume();
    }
    @Override protected void onDestroy() {
        closeEmbed();
        if (web != null) web.destroy();
        super.onDestroy();
    }
}
