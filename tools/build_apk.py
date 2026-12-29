#!/usr/bin/env python3
"""Build AmiriCinema.apk without Gradle: aapt2 + javac + d8 + zipalign + apksigner.

Requirements: JDK 17 and an Android SDK with platforms/android-35/android.jar
and build-tools (aapt2, d8, zipalign, apksigner).
Signing key lives OUTSIDE the repo: ~/workspace/tools/tms.jks
(password in ~/workspace/tools/tms.pass or env TMS_KEY_PASS). Never commit either.
Usage: python3 tools/build_apk.py [--sdk PATH] [--out PATH]
"""
import argparse, base64, os, shutil, subprocess, sys, zipfile

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))

def run(cmd, **kw):
    print("+", " ".join("pass:***" if c.startswith("pass:") else c for c in cmd))
    subprocess.run(cmd, check=True, **kw)

def find_jdk():
    for cand in [os.environ.get("JAVA_HOME"), os.path.expanduser("~/workspace/tools/jdk17")]:
        if cand and os.path.exists(os.path.join(cand, "bin", "javac")):
            return cand
    javac = shutil.which("javac")
    return os.path.dirname(os.path.dirname(javac)) if javac else None

def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--sdk", default=os.environ.get("ANDROID_HOME", os.path.expanduser("~/workspace/tools/android-sdk")))
    ap.add_argument("--out", default=os.path.join(ROOT, "out", "AmiriCinema.apk"))
    args = ap.parse_args()
    sdk = args.sdk
    jdk = find_jdk()
    if not jdk:
        sys.exit("JDK not found (set JAVA_HOME)")
    javac = os.path.join(jdk, "bin", "javac")
    android_jar = os.path.join(sdk, "platforms", "android-35", "android.jar")
    if not os.path.exists(android_jar):
        # fall back to any installed platform
        plats = sorted(os.listdir(os.path.join(sdk, "platforms")), reverse=True)
        android_jar = os.path.join(sdk, "platforms", plats[0], "android.jar")
    bt_dir = os.path.join(sdk, "build-tools")
    bt = os.path.join(bt_dir, sorted(os.listdir(bt_dir), reverse=True)[0])
    aapt2, d8 = os.path.join(bt, "aapt2"), os.path.join(bt, "d8")
    zipalign, apksigner = os.path.join(bt, "zipalign"), os.path.join(bt, "apksigner")

    build = os.path.join(ROOT, "out", "build")
    if os.path.isdir(build):
        shutil.rmtree(build)
    os.makedirs(build)

    # icon from tools/icon.b64 (text, so it can live in the repo)
    icon_png = base64.b64decode(open(os.path.join(ROOT, "tools", "icon.b64")).read())
    mipmap = os.path.join(ROOT, "app", "src", "main", "res", "mipmap-xxxhdpi")
    os.makedirs(mipmap, exist_ok=True)
    with open(os.path.join(mipmap, "ic_launcher.png"), "wb") as f:
        f.write(icon_png)

    # compile resources + link manifest
    res_zip = os.path.join(build, "res.zip")
    run([aapt2, "compile", "--dir", os.path.join(ROOT, "app", "src", "main", "res"), "-o", res_zip])
    unsigned = os.path.join(build, "unsigned.apk")
    run([aapt2, "link", "-o", unsigned, "-I", android_jar,
         "--manifest", os.path.join(ROOT, "app", "src", "main", "AndroidManifest.xml"),
         "--min-sdk-version", "23", "--target-sdk-version", "34",
         "--version-code", "3", "--version-name", "1.1.0", res_zip])

    # compile java
    src_root = os.path.join(ROOT, "app", "src", "main", "java")
    sources = []
    for dp, _, files in os.walk(src_root):
        sources += [os.path.join(dp, f) for f in files if f.endswith(".java")]
    classes = os.path.join(build, "classes")
    os.makedirs(classes)
    run([javac, "-source", "8", "-target", "8", "-encoding", "UTF-8",
         "-classpath", android_jar, "-d", classes] + sources)
    class_files = []
    for dp, _, files in os.walk(classes):
        class_files += [os.path.join(dp, f) for f in files if f.endswith(".class")]
    dex_dir = os.path.join(build, "dex")
    os.makedirs(dex_dir)
    java_env = {**os.environ, "JAVA_HOME": jdk,
                "PATH": os.path.join(jdk, "bin") + os.pathsep + os.environ.get("PATH", "")}
    run([d8, "--min-api", "23", "--lib", android_jar, "--output", dex_dir] + class_files,
        env=java_env)

    # pack dex + assets into the apk
    assets_root = os.path.join(ROOT, "app", "src", "main", "assets")
    with zipfile.ZipFile(unsigned, "a", zipfile.ZIP_DEFLATED) as z:
        z.write(os.path.join(dex_dir, "classes.dex"), "classes.dex")
        for dp, _, files in os.walk(assets_root):
            for f in files:
                full = os.path.join(dp, f)
                arc = "assets/" + os.path.relpath(full, assets_root)
                z.write(full, arc)

    aligned = os.path.join(build, "aligned.apk")
    run([zipalign, "-f", "4", unsigned, aligned])

    keystore = os.environ.get("TMS_KEYSTORE", os.path.expanduser("~/workspace/tools/tms.jks"))
    password = os.environ.get("TMS_KEY_PASS")
    if not password:
        pass_file = os.path.expanduser("~/workspace/tools/tms.pass")
        if os.path.exists(pass_file):
            password = open(pass_file).read().strip()
    if not os.path.exists(keystore) or not password:
        sys.exit("signing key missing: expected " + keystore + " (+ password file/env). Generate it outside the repo.")
    os.makedirs(os.path.dirname(args.out), exist_ok=True)
    run([apksigner, "sign", "--ks", keystore, "--ks-key-alias", "tms",
         "--ks-pass", "pass:" + password, "--key-pass", "pass:" + password,
         "--out", args.out, aligned],
        env=java_env)
    run([apksigner, "verify", "--print-certs", args.out],
        env=java_env)
    print("OK", args.out, os.path.getsize(args.out), "bytes")

if __name__ == "__main__":
    main()
