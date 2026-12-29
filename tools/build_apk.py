#!/usr/bin/env python3
"""Build AmiriCinema.apk without Gradle or aapt2 (pure-Python manifest/resources + javac + d8 + apksigner).

Requirements: JDK 17 and an Android SDK with platform android.jar and build-tools jars
(d8.jar, apksigner.jar). Signing key lives OUTSIDE the repo: ~/workspace/tools/tms.jks
(password in ~/workspace/tools/tms.pass or env TMS_KEY_PASS). Never commit either.
Usage: python3 tools/build_apk.py [--sdk PATH] [--out PATH] [--skip-compile] [--no-sign]
"""
import argparse, base64, os, shutil, struct, subprocess, sys, zipfile

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
JAVA_SRC = os.path.join(ROOT, "app", "src", "main", "java")
ASSETS_DIR = os.path.join(ROOT, "app", "src", "main", "assets")
ICON_FULL = os.path.join(ROOT, "app", "src", "main", "res", "mipmap-xxxhdpi", "ic_launcher.png")
KEYSTORE = os.environ.get("TMS_KEYSTORE", os.path.expanduser("~/workspace/tools/tms.jks"))
KS_ALIAS = "tms"
APP_PACKAGE = "com.mh.amiricinema"
APP_LABEL = "الأميري سينما"
APP_VERSION = "1.4.2"
APP_VERSION_CODE = 8
APK_NAME = "AmiriCinema"

ANDROID_NS = "http://schemas.android.com/apk/res/android"
NO_INDEX = 0xFFFFFFFF
STYLE_BLACK_NO_TITLE_BAR_FULLSCREEN = 16973834

ATTR_IDS = {
    "theme": 16842752,
    "label": 16842753,
    "icon": 16842754,
    "name": 16842755,
    "exported": 16842768,
    "screenOrientation": 16842782,
    "configChanges": 16842783,
    "versionCode": 16843291,
    "versionName": 16843292,
    "minSdkVersion": 16843276,
    "targetSdkVersion": 16843376,
    "allowBackup": 16843392,
    "hardwareAccelerated": 16843475,
    "required": 16843406,
    "usesCleartextTraffic": 16844012,
    "authorities": 16842776,
    "grantUriPermissions": 16842779,
}

TYPE_REFERENCE = 0x01
TYPE_STRING = 0x03
TYPE_INT_DEC = 0x10
TYPE_INT_HEX = 0x11
TYPE_INT_BOOLEAN = 0x12


def u8(v):
    return struct.pack("<B", v & 0xFF)


def u16(v):
    return struct.pack("<H", v & 0xFFFF)


def u32(v):
    return struct.pack("<I", v & 0xFFFFFFFF)


class AxmlBuilder:
    def __init__(self):
        self.attr_order = list(ATTR_IDS.keys())
        self.strings = list(self.attr_order)
        self.index = {s: i for i, s in enumerate(self.strings)}
        self.chunks = []

    def s(self, text):
        if text is None:
            return NO_INDEX
        if text not in self.index:
            self.index[text] = len(self.strings)
            self.strings.append(text)
        return self.index[text]

    def _node(self, ctype, body, line=1):
        size = 16 + len(body)
        return u16(ctype) + u16(16) + u32(size) + u32(line) + u32(NO_INDEX) + body

    def start_ns(self, prefix, uri):
        self.chunks.append(self._node(0x0100, u32(self.s(prefix)) + u32(self.s(uri))))

    def end_ns(self, prefix, uri):
        self.chunks.append(self._node(0x0101, u32(self.s(prefix)) + u32(self.s(uri))))

    def start(self, name, attrs=()):
        body = u32(NO_INDEX) + u32(self.s(name))
        attr_bytes = b""
        for ns, aname, kind, value in attrs:
            ns_idx = self.s(ANDROID_NS) if ns == "android" else NO_INDEX
            name_idx = self.s(aname)
            if kind == "str":
                v_idx = self.s(value)
                raw, dtype, data = v_idx, TYPE_STRING, v_idx
            elif kind == "int":
                raw, dtype, data = NO_INDEX, TYPE_INT_DEC, int(value)
            elif kind == "hex":
                raw, dtype, data = NO_INDEX, TYPE_INT_HEX, int(value)
            elif kind == "bool":
                raw, dtype, data = NO_INDEX, TYPE_INT_BOOLEAN, (0xFFFFFFFF if value else 0)
            elif kind == "ref":
                raw, dtype, data = NO_INDEX, TYPE_REFERENCE, int(value)
            else:
                raise ValueError("bad kind " + kind)
            attr_bytes += u32(ns_idx) + u32(name_idx) + u32(raw) + u16(8) + u16((dtype << 8) | 0) + u32(data)
        body += u16(20) + u16(20) + u16(len(attrs)) + u16(0) + u16(0) + u16(0) + attr_bytes
        self.chunks.append(self._node(0x0102, body))

    def end(self, name):
        self.chunks.append(self._node(0x0103, u32(NO_INDEX) + u32(self.s(name))))

    def string_pool(self):
        data = bytearray()
        offsets = []
        for st in self.strings:
            offsets.append(len(data))
            data += u16(len(st)) + st.encode("utf-16-le") + u16(0)
            while len(data) % 4:
                data += b"\x00"
        header_size = 28
        strings_start = header_size + 4 * len(self.strings)
        size = strings_start + len(data)
        chunk = (u16(0x0001) + u16(header_size) + u32(size)
                 + u32(len(self.strings)) + u32(0) + u32(0)
                 + u32(strings_start) + u32(0))
        chunk += b"".join(u32(o) for o in offsets)
        chunk += bytes(data)
        return chunk

    def resource_map(self):
        ids = [ATTR_IDS[n] for n in self.attr_order]
        return u16(0x0180) + u16(8) + u32(8 + 4 * len(ids)) + b"".join(u32(i) for i in ids)

    def build(self):
        pool = self.string_pool()
        rmap = self.resource_map()
        body = b"".join(self.chunks)
        total = 8 + len(pool) + len(rmap) + len(body)
        return u16(0x0003) + u16(8) + u32(total) + pool + rmap + body


def build_manifest():
    a = AxmlBuilder()
    a.start_ns("android", ANDROID_NS)
    a.start("manifest", [
        (None, "package", "str", APP_PACKAGE),
        ("android", "versionCode", "int", APP_VERSION_CODE),
        ("android", "versionName", "str", APP_VERSION),
    ])
    a.start("uses-sdk", [
        ("android", "minSdkVersion", "int", 23),
        ("android", "targetSdkVersion", "int", 34),
    ])
    a.end("uses-sdk")
    for perm in ("android.permission.INTERNET", "android.permission.ACCESS_NETWORK_STATE", "android.permission.REQUEST_INSTALL_PACKAGES"):
        a.start("uses-permission", [("android", "name", "str", perm)])
        a.end("uses-permission")
    for feature in ("android.software.leanback", "android.hardware.touchscreen"):
        a.start("uses-feature", [
            ("android", "name", "str", feature),
            ("android", "required", "bool", False),
        ])
        a.end("uses-feature")
    a.start("application", [
        ("android", "label", "str", APP_LABEL),
        ("android", "icon", "ref", 0x7F010000),
        ("android", "theme", "ref", STYLE_BLACK_NO_TITLE_BAR_FULLSCREEN),
        ("android", "usesCleartextTraffic", "bool", True),
        ("android", "allowBackup", "bool", True),
        ("android", "hardwareAccelerated", "bool", True),
    ])
    a.start("activity", [
        ("android", "name", "str", ".MainActivity"),
        ("android", "exported", "bool", True),
        ("android", "screenOrientation", "int", -1),
        ("android", "configChanges", "hex", 0x0DA0),
    ])
    for category in ("android.intent.category.LAUNCHER", "android.intent.category.LEANBACK_LAUNCHER"):
        a.start("intent-filter")
        a.start("action", [("android", "name", "str", "android.intent.action.MAIN")])
        a.end("action")
        a.start("category", [("android", "name", "str", category)])
        a.end("category")
        a.end("intent-filter")
    a.end("activity")
    a.start("provider", [
        ("android", "name", "str", ".UpdateProvider"),
        ("android", "authorities", "str", "com.mh.amiricinema.update"),
        ("android", "exported", "bool", False),
        ("android", "grantUriPermissions", "bool", True),
    ])
    a.end("provider")
    a.end("application")
    a.end("manifest")
    a.end_ns("android", ANDROID_NS)
    return a.build()


def _strpool(strings):
    data = bytearray()
    offsets = []
    for st in strings:
        offsets.append(len(data))
        data += u16(len(st)) + st.encode("utf-16-le") + u16(0)
        while len(data) % 4:
            data += b"\x00"
    header_size = 28
    strings_start = header_size + 4 * len(strings)
    size = strings_start + len(data)
    chunk = (u16(0x0001) + u16(header_size) + u32(size)
             + u32(len(strings)) + u32(0) + u32(0)
             + u32(strings_start) + u32(0))
    chunk += b"".join(u32(o) for o in offsets)
    chunk += bytes(data)
    return chunk


def build_arsc():
    logo_path = "res/mipmap-xxxhdpi/ic_launcher.png"
    value_pool = _strpool([logo_path])
    type_pool = _strpool(["mipmap"])
    key_pool = _strpool(["ic_launcher"])
    type_spec = (u16(0x0202) + u16(16) + u32(20) + u8(1) + u8(0) + u16(0) + u32(1) + u32(0))
    cfg = u32(48) + b"\x00" * 44
    total_type_size = 8 + 4 + 4 + 4 + 48 + 4 + 8 + 8
    type_chunk = (u16(0x0201) + u16(68) + u32(total_type_size)
                  + u8(1) + u8(0) + u16(0) + u32(1) + u32(72) + cfg
                  + u32(0)
                  + u16(8) + u16(0) + u32(0)
                  + u16(8) + u8(0) + u8(0x03) + u32(0))
    name = APP_PACKAGE.encode("utf-16-le")
    name = name + b"\x00" * (256 - len(name))
    key_off = 288 + len(type_pool)
    pkg_body = (u32(0x7f) + name + u32(288) + u32(1) + u32(key_off) + u32(1) + u32(0)
                + type_pool + key_pool + type_spec + type_chunk)
    pkg = u16(0x0200) + u16(288) + u32(8 + len(pkg_body)) + pkg_body
    return u16(0x0002) + u16(12) + u32(12 + len(value_pool) + len(pkg)) + u32(1) + value_pool + pkg


def run(cmd, cwd=None, env=None):
    print("+", " ".join("pass:***" if c.startswith("pass:") else c for c in cmd))
    p = subprocess.run(cmd, cwd=cwd, env=env, stdout=subprocess.PIPE, stderr=subprocess.STDOUT, text=True)
    if p.stdout.strip():
        print(p.stdout.strip())
    if p.returncode != 0:
        raise SystemExit("command failed (%d): %s" % (p.returncode, " ".join(cmd)))


def find_sdk(explicit):
    candidates = [explicit, os.environ.get("ANDROID_HOME"), os.environ.get("ANDROID_SDK_ROOT")]
    for c in candidates:
        if c and os.path.isdir(c):
            return c
    return "/tmp/opencode/sdk"


def get_password():
    password = os.environ.get("TMS_KEY_PASS")
    if password:
        return password
    pass_file = os.path.expanduser("~/workspace/tools/tms.pass")
    if os.path.exists(pass_file):
        return open(pass_file).read().strip()
    return ""


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--sdk", default=os.environ.get("ANDROID_HOME", os.path.expanduser("~/workspace/tools/android-sdk")))
    ap.add_argument("--out", default=os.path.join(ROOT, "out", APK_NAME + ".apk"))
    ap.add_argument("--skip-compile", action="store_true")
    ap.add_argument("--no-sign", action="store_true")
    args = ap.parse_args()

    sdk = find_sdk(args.sdk)
    android_jar = None
    for cand in (os.path.join(sdk, "platforms", "android-35", "android.jar"),
                 os.path.join(sdk, "platform", "android-34", "android.jar")):
        if os.path.exists(cand):
            android_jar = cand
            break
    if not android_jar:
        plats_dir = os.path.join(sdk, "platforms")
        if os.path.isdir(plats_dir):
            plats = sorted(os.listdir(plats_dir), reverse=True)
            for p in plats:
                cand = os.path.join(plats_dir, p, "android.jar")
                if os.path.exists(cand):
                    android_jar = cand
                    break
    if not android_jar:
        sys.exit("android.jar not found under " + sdk)

    d8_jar = apksigner_jar = None
    for base in (os.path.join(sdk, "build-tools"), os.path.join(sdk, "bt")):
        if not os.path.isdir(base):
            continue
        for ver in sorted(os.listdir(base), reverse=True):
            lib = os.path.join(base, ver, "lib")
            if d8_jar is None and os.path.exists(os.path.join(lib, "d8.jar")):
                d8_jar = os.path.join(lib, "d8.jar")
            if apksigner_jar is None and os.path.exists(os.path.join(lib, "apksigner.jar")):
                apksigner_jar = os.path.join(lib, "apksigner.jar")
    if not d8_jar or not apksigner_jar:
        sys.exit("d8.jar/apksigner.jar not found under " + sdk)

    # icon from tools/icon.b64 (text, so it can live in the repo)
    icon_src = os.path.join(ROOT, "tools", "icon.b64")
    if os.path.exists(icon_src):
        os.makedirs(os.path.dirname(ICON_FULL), exist_ok=True)
        with open(ICON_FULL, "wb") as f:
            f.write(base64.b64decode(open(icon_src).read()))
    if not os.path.exists(ICON_FULL):
        sys.exit("icon missing: " + ICON_FULL)

    build = os.path.join(ROOT, "out", "build")
    classes = os.path.join(build, "classes")
    dex_dir = os.path.join(build, "dex")
    if not args.skip_compile:
        if os.path.isdir(build):
            shutil.rmtree(build)
        os.makedirs(classes)
        os.makedirs(dex_dir)
        sources = []
        for dp, _, files in os.walk(JAVA_SRC):
            sources += [os.path.join(dp, f) for f in files if f.endswith(".java")]
        run(["javac", "-source", "8", "-target", "8", "-encoding", "UTF-8", "-Xlint:-options",
             "-classpath", android_jar, "-d", classes] + sources)
        class_files = []
        for dp, _, files in os.walk(classes):
            class_files += [os.path.join(dp, f) for f in files if f.endswith(".class")]
        run(["java", "-Xmx2g", "-cp", d8_jar, "com.android.tools.r8.D8",
             "--release", "--min-api", "23", "--lib", android_jar, "--output", dex_dir] + class_files)

    dex_path = os.path.join(dex_dir, "classes.dex")
    if not os.path.exists(dex_path):
        sys.exit("classes.dex not found: " + dex_path)

    manifest_path = os.path.join(build, "AndroidManifest.xml")
    with open(manifest_path, "wb") as f:
        f.write(build_manifest())

    unsigned = os.path.join(build, "unsigned.apk")
    if os.path.exists(unsigned):
        os.remove(unsigned)

    def add_entry(z, name, data, stored=False, align=1):
        zi = zipfile.ZipInfo(name, date_time=(2026, 1, 1, 0, 0, 0))
        zi.compress_type = zipfile.ZIP_STORED if stored else zipfile.ZIP_DEFLATED
        zi.external_attr = 0o644 << 16
        if stored and align > 1:
            off = z.fp.tell()
            name_len = len(name.encode("utf-8"))
            pad = (align - ((off + 30 + name_len) % align)) % align
            if pad in (1, 2, 3):
                pad += align
            if pad:
                zi.extra = u16(0x0000) + u16(pad - 4) + b"\x00" * (pad - 4)
        z.writestr(zi, data)

    with zipfile.ZipFile(unsigned, "w", zipfile.ZIP_DEFLATED) as z:
        add_entry(z, "AndroidManifest.xml", open(manifest_path, "rb").read())
        add_entry(z, "classes.dex", open(dex_path, "rb").read())
        add_entry(z, "resources.arsc", build_arsc(), stored=True, align=4)
        add_entry(z, "res/mipmap-xxxhdpi/ic_launcher.png", open(ICON_FULL, "rb").read(), stored=True, align=4)
        for dp, _, files in os.walk(ASSETS_DIR):
            for f in sorted(files):
                full = os.path.join(dp, f)
                rel = os.path.relpath(full, ASSETS_DIR).replace(os.sep, "/")
                add_entry(z, "assets/" + rel, open(full, "rb").read())

    if args.no_sign:
        shutil.copy2(unsigned, args.out)
        print("unsigned APK:", args.out)
        return

    password = get_password()
    if not os.path.exists(KEYSTORE) or not password:
        sys.exit("signing key missing: expected " + KEYSTORE + " (+ password file/env). Generate it outside the repo.")

    os.makedirs(os.path.dirname(os.path.abspath(args.out)), exist_ok=True)
    run(["java", "-jar", apksigner_jar, "sign",
         "--ks", KEYSTORE, "--ks-key-alias", KS_ALIAS,
         "--ks-pass", "pass:" + password, "--key-pass", "pass:" + password,
         "--min-sdk-version", "23",
         "--v1-signing-enabled", "true", "--v2-signing-enabled", "true", "--v3-signing-enabled", "true",
         "--out", args.out, unsigned])
    run(["java", "-jar", apksigner_jar, "verify", "--print-certs", args.out])
    root_apk = os.path.join(ROOT, APK_NAME + ".apk")
    if os.path.abspath(args.out) != os.path.abspath(root_apk):
        shutil.copy2(args.out, root_apk)
    print("OK", args.out, os.path.getsize(args.out), "bytes")


if __name__ == "__main__":
    main()
