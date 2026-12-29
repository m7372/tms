package com.mh.amiricinema;

import android.app.Activity;
import android.content.ClipData;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;
import android.widget.Toast;
import java.io.*;
import java.net.*;
import java.util.*;

/** Downloads an update from the project's GitHub repo, verifies its signature, and opens the installer. */
public final class Updater {
    private static boolean allowedHost(String host) {
        host = host.toLowerCase(Locale.ROOT);
        return host.equals("raw.githubusercontent.com") || host.equals("github.com")
            || host.endsWith(".githubusercontent.com");
    }

    private static Set<String> signatureSet(Signature[] arr) {
        Set<String> out = new HashSet<>();
        if (arr != null) for (Signature s : arr) out.add(s.toCharsString());
        return out;
    }

    private static boolean sameSignature(Activity a, File apk) {
        try {
            PackageManager pm = a.getPackageManager();
            PackageInfo archive = pm.getPackageArchiveInfo(apk.getAbsolutePath(), PackageManager.GET_SIGNATURES);
            PackageInfo self = pm.getPackageInfo(a.getPackageName(), PackageManager.GET_SIGNATURES);
            if (archive == null || self == null) return false;
            Set<String> sa = signatureSet(archive.signatures);
            Set<String> sb = signatureSet(self.signatures);
            return !sa.isEmpty() && sa.equals(sb);
        } catch (Exception e) { return false; }
    }

    public static File download(Activity a, String url, String version) throws Exception {
        if (url == null || url.trim().isEmpty()) throw new Exception("رابط التحديث مفقود");
        URL u = new URL(url);
        if (!"https".equalsIgnoreCase(u.getProtocol()) || !allowedHost(u.getHost()))
            throw new Exception("رابط التحديث غير مسموح");
        String ver = version == null ? "" : version.replaceAll("[^0-9A-Za-z._-]", "");
        if (ver.isEmpty()) ver = "update";
        File dir = new File(a.getFilesDir(), "updates");
        if (!dir.exists() && !dir.mkdirs()) throw new Exception("تعذر إنشاء مجلد التحديثات");
        File out = new File(dir, "AmiriCinema-" + ver + ".apk");
        if (out.exists() && sameSignature(a, out)) return out;
        File part = new File(dir, out.getName() + ".part");
        if (part.exists()) part.delete();
        HttpURLConnection c = (HttpURLConnection) u.openConnection();
        c.setConnectTimeout(30000);
        c.setReadTimeout(60000);
        c.setInstanceFollowRedirects(true);
        c.setRequestProperty("User-Agent", Net.UA);
        c.setRequestProperty("Accept", "application/vnd.android.package-archive,*/*");
        int st = c.getResponseCode();
        if (st != 200) throw new Exception("فشل تنزيل التحديث: HTTP " + st);
        long total = 0;
        try (InputStream in = c.getInputStream(); FileOutputStream fo = new FileOutputStream(part)) {
            byte[] buf = new byte[65536];
            int n;
            while ((n = in.read(buf)) > 0) { fo.write(buf, 0, n); total += n; }
        } finally { c.disconnect(); }
        if (total < 10000) { part.delete(); throw new Exception("ملف التحديث غير صالح"); }
        if (!sameSignature(a, part)) { part.delete(); throw new Exception("توقيع التحديث غير مطابق للتطبيق"); }
        if (out.exists()) out.delete();
        if (!part.renameTo(out)) {
            try (InputStream in = new FileInputStream(part); OutputStream os = new FileOutputStream(out)) {
                byte[] buf = new byte[65536]; int n;
                while ((n = in.read(buf)) > 0) os.write(buf, 0, n);
            }
            part.delete();
        }
        for (File f : dir.listFiles()) {
            if (f != null && !f.equals(out)) f.delete();
        }
        return out;
    }

    public static boolean install(Activity a, File apk) {
        if (apk == null || !apk.exists()) {
            Toast.makeText(a, "ملف التحديث غير موجود", Toast.LENGTH_LONG).show();
            return false;
        }
        if (Build.VERSION.SDK_INT >= 26 && !a.getPackageManager().canRequestPackageInstalls()) {
            try {
                Intent si = new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:" + a.getPackageName()));
                si.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                a.startActivity(si);
                Toast.makeText(a, "فعّل السماح بتثبيت التطبيقات ثم ارجع واضغط تثبيت التحديث", Toast.LENGTH_LONG).show();
            } catch (Exception e) {
                Toast.makeText(a, "افتح الإعدادات واسمح بتثبيت التطبيقات لهذا التطبيق", Toast.LENGTH_LONG).show();
            }
            return false;
        }
        Uri uri = UpdateProvider.uriFor(apk);
        Intent i = new Intent(Intent.ACTION_VIEW);
        i.setDataAndType(uri, "application/vnd.android.package-archive");
        i.setClipData(ClipData.newRawUri("apk", uri));
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try {
            a.startActivity(i);
            return true;
        } catch (Exception e) {
            Toast.makeText(a, "تعذر فتح مثبّت الحزم: " + e.getMessage(), Toast.LENGTH_LONG).show();
            return false;
        }
    }
}
