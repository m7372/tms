"use strict";
const APP_VERSION = "1.4.0";
const APP_VERSION_CODE = 6;
const REPO_URL = "https://github.com/m7372/tms";
const SOURCES = [
  {id:"vidsrc", name:"Vidsrc"},
  {id:"aloy", name:"ألوي TV"},
  {id:"egybest", name:"EgyBest"},
  {id:"egydead", name:"EgyDead"},
  {id:"faselhd", name:"فاصل HD"},
  {id:"topcineema", name:"توب سينما"},
  {id:"akwam", name:"أكوام"},
  {id:"shahid4", name:"شاهد فور يو"},
  {id:"dfkz", name:"عربي بروس"}
];
const SOURCE_NAME = {};
SOURCES.forEach(s => SOURCE_NAME[s.id] = s.name);
const KIND_NAME = {movie:"فيلم", series:"مسلسل", episode:"حلقة"};
const THEMES = ["dark", "light", "calm"];
const THEME_NAME = {dark:"أسود داكن", light:"أبيض ناصع", calm:"هادئ رمادي كحلي"};
const THEME_ICON = {dark:"◐", light:"☀", calm:"☁"};

function readStore(key) { try { return localStorage.getItem(key); } catch (e) { return null; } }
function writeStore(key, val) { try { localStorage.setItem(key, val); } catch (e) {} }

const savedSource = readStore("tms-source");
const state = {
  view:"home",
  source: SOURCES.some(s => s.id === savedSource) ? savedSource : "aloy",
  kind:"all", page:1, query:"", cat:"", cats:[],
  items:[], detail:null, season:1, episodes:[], servers:[],
  playItem:null, playServers:[], serverIdx:-1, serverTries:0, currentServerName:"",
  variants:[], audios:[], currentQuality:"", fitIdx:0
};
const $ = id => document.getElementById(id);
const content = $("content");

// ---------- native bridge ----------
let cbSeq = 0; const callbacks = {};
window.__cb = (id, payload) => {
  const cb = callbacks[id]; delete callbacks[id];
  if (!cb) return;
  try {
    const res = JSON.parse(payload);
    if (res.ok) cb.resolve(res.data); else cb.reject(new Error(res.error || "خطأ"));
  } catch (e) { cb.reject(e); }
};
function native(method, args) {
  return new Promise((resolve, reject) => {
    if (!window.Android) { reject(new Error("الجسر الأصلي غير متاح")); return; }
    const id = "c" + (++cbSeq);
    callbacks[id] = {resolve, reject};
    Android.call(id, JSON.stringify({method, args: args || {}}));
    setTimeout(() => { if (callbacks[id]) { delete callbacks[id]; reject(new Error("انتهت مهلة الطلب")); } }, 90000);
  });
}
function currentPort() {
  try { return window.Android && Android.getPort ? Number(Android.getPort()) : 0; } catch (e) { return 0; }
}
function posterSrc(url) {
  if (!url) return "";
  if (!/^http:\/\/127\.0\.0\.1:\d+\//.test(url)) return url;
  const p = currentPort();
  return p ? url.replace(/^http:\/\/127\.0\.0\.1:\d+/, "http://127.0.0.1:" + p) : url;
}

// ---------- cache (5 days) ----------
const CACHE_MS = 5 * 24 * 3600 * 1000;
function cacheGet(key) {
  try {
    const raw = localStorage.getItem("tms:" + key);
    if (!raw) return null;
    const o = JSON.parse(raw);
    if (Date.now() - o.t > CACHE_MS) return null;
    return o.v;
  } catch (e) { return null; }
}
function cacheSet(key, v) {
  try { localStorage.setItem("tms:" + key, JSON.stringify({t: Date.now(), v})); } catch (e) {}
}
function clearCache() {
  try {
    Object.keys(localStorage).filter(k => k.startsWith("tms:")).forEach(k => localStorage.removeItem(k));
  } catch (e) {}
}

let toastTimer = 0;
function toast(msg) {
  const t = $("toast");
  t.textContent = msg;
  t.classList.remove("hidden");
  clearTimeout(toastTimer);
  toastTimer = setTimeout(() => t.classList.add("hidden"), 3200);
}
function esc(s) {
  return String(s == null ? "" : s).replace(/[&<>"']/g, c => ({"&":"&amp;","<":"&lt;",">":"&gt;",'"':"&quot;","'":"&#39;"}[c]));
}
function loading(msg) {
  content.innerHTML = '<div class="loading"><span class="spinner"></span><span>' +
    esc(msg || "جارٍ التحميل…") + "</span></div>";
}
function focusEl(el) {
  if (!el) return;
  requestAnimationFrame(() => {
    if (!el.isConnected || !el.getClientRects().length) return;
    try { el.focus({preventScroll: true}); } catch (e) { el.focus(); }
  });
}

// ---------- data ----------
async function fetchList(source, kind, page, fresh, cat) {
  cat = cat || "";
  const key = "list:" + source + ":" + kind + ":" + cat + ":" + page;
  if (!fresh) { const c = cacheGet(key); if (c) return c; }
  const data = await native("list", {source, kind, page, cat});
  cacheSet(key, data);
  return data;
}

// ---------- rendering ----------
function cardHtml(it, idx) {
  const img = it.poster
    ? '<img loading="lazy" src="' + esc(posterSrc(it.poster)) + '" alt="">'
    : '<div class="noimg">🎬</div>';
  const meta = ['<span class="badge">' + esc(SOURCE_NAME[it.source] || it.source) + "</span>",
    '<span class="badge">' + esc(KIND_NAME[it.kind] || it.kind) + "</span>"];
  if (it.year) meta.push("<span>" + esc(it.year) + "</span>");
  if (it.rating) meta.push("<span>★ " + esc(it.rating) + "</span>");
  if (it.quality) meta.push("<span>" + esc(it.quality) + "</span>");
  if (it.count) meta.push("<span>" + esc(it.count) + " حلقة</span>");
  return '<button class="card" data-idx="' + idx + '">' + img +
    '<span class="t">' + esc(it.title) + '</span><span class="m">' + meta.join("") + "</span></button>";
}
function renderGrid(items, append) {
  if (!append) state.items = items.slice();
  else state.items = state.items.concat(items);
  const from = append ? state.items.length - items.length : 0;
  let grid = content.querySelector(".grid");
  if (!grid || !append) {
    content.innerHTML = '<div class="grid"></div>';
    grid = content.querySelector(".grid");
  }
  if (items.length) {
    grid.insertAdjacentHTML("beforeend", items.map((it, i) => cardHtml(it, from + i)).join(""));
  }
  if (!state.items.length) content.innerHTML = '<div class="empty">لا نتائج مطابقة</div>';
}
content.addEventListener("click", e => {
  const card = e.target.closest(".card");
  if (!card || !content.contains(card)) return;
  const it = state.items[Number(card.dataset.idx)];
  if (it) openDetail(it);
});
content.addEventListener("error", e => {
  const img = e.target;
  if (!img || img.tagName !== "IMG") return;
  const fb = document.createElement("div");
  fb.className = "noimg";
  fb.textContent = "🎬";
  img.replaceWith(fb);
}, true);

// ---------- views ----------
function effectiveCatKind() {
  if (state.kind === "movie" || state.kind === "series" || state.kind === "episode") return state.kind;
  if (state.view === "movie" || state.view === "series") return state.view;
  return "";
}
let catSeq = 0;
async function loadCategories() {
  const kind = effectiveCatKind();
  const row = $("catRow");
  if (!kind) { state.cats = []; state.cat = ""; row.classList.add("hidden"); row.innerHTML = ""; return; }
  const seq = ++catSeq;
  try {
    const cats = await native("categories", {source: state.source, kind});
    if (seq !== catSeq) return;
    state.cats = cats || [];
    if (!state.cats.some(c => c.id === state.cat)) state.cat = "";
    renderCats();
  } catch (e) {
    if (seq !== catSeq) return;
    state.cats = [];
    row.classList.add("hidden");
  }
}
function renderCats() {
  const row = $("catRow");
  const cats = state.cats || [];
  if (!cats.length) { row.classList.add("hidden"); row.innerHTML = ""; return; }
  row.classList.remove("hidden");
  row.innerHTML = '<button class="chip' + (state.cat ? "" : " active") + '" data-cat="">الكل</button>' +
    cats.map(c => '<button class="chip' + (c.id === state.cat ? " active" : "") + '" data-cat="' + esc(c.id) + '">' + esc(c.name) + "</button>").join("");
}
$("catRow").addEventListener("click", e => {
  const b = e.target.closest("[data-cat]");
  if (!b) return;
  state.cat = b.dataset.cat || "";
  state.page = 1; state.query = ""; $("searchInput").value = "";
  renderCats();
  loadPage(false, false);
});
async function showHome(fresh) {
  state.view = "home"; state.kind = "all"; state.page = 1; state.query = ""; state.cat = "";
  $("searchInput").value = ""; $("typeFilter").value = "all";
  syncNav();
  $("controls").classList.remove("hidden");
  await loadCategories();
  await loadPage(false, fresh);
}
async function showKind(kind, fresh) {
  state.view = kind; state.kind = kind; state.page = 1; state.query = ""; state.cat = "";
  $("searchInput").value = ""; $("typeFilter").value = kind;
  syncNav();
  $("controls").classList.remove("hidden");
  loadCategories();
  await loadPage(false, fresh);
}
let loadSeq = 0;
async function loadPage(append, fresh) {
  const seq = ++loadSeq;
  const more = $("moreBtn");
  more.disabled = true;
  if (!append) loading();
  try {
    let items;
    if (state.query) {
      items = await native("search", {source: state.source, q: state.query});
    } else {
      items = await fetchList(state.source, state.kind, state.page, fresh, state.cat);
    }
    if (seq !== loadSeq) return;
    const tf = $("typeFilter").value;
    if (!state.query && tf !== "all" && state.view === "home") {
      items = items.filter(i => i.kind === tf);
    }
    renderGrid(items, append);
    more.disabled = false;
    more.classList.toggle("hidden", !!state.query || items.length === 0);
  } catch (e) {
    if (seq !== loadSeq) return;
    more.disabled = false;
    if (append) {
      toast("تعذر جلب المزيد: " + e.message);
      more.classList.remove("hidden");
      return;
    }
    content.innerHTML = '<div class="error"><span>' + esc(e.message) +
      '</span><button id="retryBtn">إعادة المحاولة</button></div>';
    $("retryBtn").addEventListener("click", () => loadPage(false, true));
    more.classList.add("hidden");
  }
}
async function showUpdates() {
  state.view = "updates"; syncNav();
  $("controls").classList.add("hidden"); $("moreBtn").classList.add("hidden");
  $("catRow").classList.add("hidden");
  content.innerHTML =
    '<div class="update-box">' +
      '<div class="upd-head"><span class="play-mark" aria-hidden="true"></span>' +
        '<div><h2>الأميري سينما</h2><div class="ver-row">' +
        '<span class="badge">النسخة ' + esc(APP_VERSION) + '</span>' +
        '<span class="badge">كود ' + esc(APP_VERSION_CODE) + '</span></div></div></div>' +
      '<div id="updStatus">جارٍ التحقق من التحديثات…</div>' +
      '<div class="btnrow"><button id="updCheck">تحقق الآن</button>' +
      '<button id="updRepo">صفحة المستودع</button></div>' +
    '</div>';
  $("updRepo").addEventListener("click", () => {
    native("openExternal", {url: REPO_URL}).catch(e => toast(e.message));
  });
  const check = async () => {
    const st = $("updStatus");
    if (!st) return;
    st.textContent = "جارٍ التحقق من التحديثات…";
    try {
      const u = await native("checkUpdate", {});
      if (!st.isConnected) return;
      if ((u.versionCode || 0) > APP_VERSION_CODE) {
        st.innerHTML = "يتوفر تحديث: <b>" + esc(u.version) + "</b><br>" + esc(u.notes || "") +
          '<br><button id="updDl" style="margin-top:8px">تحديث الآن</button>';
        $("updDl").addEventListener("click", async () => {
          const btn = $("updDl"), st2 = $("updStatus");
          if (!btn) return;
          btn.disabled = true;
          if (st2) st2.textContent = "جارٍ تنزيل التحديث والتحقق من توقيعه…";
          try {
            const bust = (u.version || "update") + "-" + Date.now();
            const dlUrl = u.apkUrl + (u.apkUrl.includes("?") ? "&" : "?") + "v=" + encodeURIComponent(bust);
            const r = await native("downloadUpdate", {url: dlUrl, version: u.version || ""});
            if (!st2) return;
            if (r && r.installStarted) {
              st2.innerHTML = "تم تنزيل التحديث. <b>أكمل التثبيت من نافذة النظام.</b>";
              btn.textContent = "إعادة فتح المثبّت";
            } else {
              st2.innerHTML = "فعّل <b>السماح بتثبيت التطبيقات</b> من الإعدادات ثم ارجع واضغط الزر.";
              btn.textContent = "تثبيت التحديث";
            }
            btn.disabled = false;
          } catch (e) {
            if (st2) st2.textContent = "تعذر التحديث: " + e.message;
            btn.disabled = false;
          }
        });
      } else {
        st.textContent = "أنت على أحدث نسخة (" + (u.version || APP_VERSION) + ").";
      }
    } catch (e) {
      if (st.isConnected) st.textContent = "تعذر التحقق: " + e.message;
    }
  };
  $("updCheck").addEventListener("click", check);
  focusEl($("updCheck"));
  check();
}

// ---------- detail ----------
let detailSeq = 0;
async function openDetail(item, season) {
  const seq = ++detailSeq;
  state.season = season || 1;
  const d = $("detail");
  d.classList.remove("hidden");
  d.innerHTML = '<button class="backbtn" id="detailBack">‹ رجوع</button>' +
    '<div class="loading"><span class="spinner"></span><span>جارٍ جلب التفاصيل والسيرفرات…</span></div>';
  $("detailBack").addEventListener("click", closeDetail);
  focusEl($("detailBack"));
  try {
    const detail = await native("detail", {item, season: state.season});
    if (seq !== detailSeq) return;
    state.detail = detail;
    state.episodes = detail.episodes || [];
    state.servers = detail.servers || [];
    renderDetail(item, detail);
  } catch (e) {
    if (seq !== detailSeq) return;
    d.innerHTML = '<button class="backbtn" id="detailBack">‹ رجوع</button><div class="error">' + esc(e.message) + "</div>";
    $("detailBack").addEventListener("click", closeDetail);
    focusEl($("detailBack"));
  }
}
function closeDetail() {
  detailSeq++;
  $("detail").classList.add("hidden");
}
function renderDetail(item, detail) {
  const it = detail.item || item;
  const seasons = detail.seasons || 0;
  let html = '<button class="backbtn" id="detailBack">‹ رجوع</button>';
  html += '<div class="head">' +
    (it.poster ? '<img class="poster" src="' + esc(posterSrc(it.poster)) + '" alt="">' : '<div class="poster poster-fallback">🎬</div>') +
    '<div class="info"><h2>' + esc(it.title) + '</h2>' +
    '<div class="detail-meta"><span>' + esc(SOURCE_NAME[it.source] || it.source) + "</span><span>•</span><span>" +
    esc(KIND_NAME[it.kind] || it.kind) + "</span>" +
    (it.year ? "<span>•</span><span>" + esc(it.year) + "</span>" : "") +
    (it.rating ? "<span>•</span><span>★ " + esc(it.rating) + "</span>" : "") +
    "</div>" +
    (it.desc ? '<p class="desc">' + esc(it.desc) + "</p>" : "") + "</div></div>";
  if (seasons > 1 || (seasons === 1 && state.episodes.length)) {
    html += '<div class="section-title">المواسم</div><div class="btnrow" id="seasonRow">' +
      Array.from({length: seasons}, (_, i) =>
        '<button class="chip' + (state.season === i + 1 ? " active" : "") + '" data-season="' + (i + 1) + '">الموسم ' + (i + 1) + "</button>").join("") + "</div>";
  }
  if (state.episodes.length) {
    html += '<div class="section-title">الحلقات (' + state.episodes.length + ')</div><div class="epgrid" id="epGrid">' +
      state.episodes.map((e, i) => '<button data-ep="' + i + '">' + esc(e.title) + "</button>").join("") + "</div>";
  }
  html += '<div class="section-title">سيرفرات المشاهدة</div><div class="btnrow" id="serverRow">';
  if (state.servers.length) {
    html += state.servers.map((s, i) => '<button class="server-btn" data-server="' + i + '">' + esc(s.name) + "</button>").join("");
  } else if (state.episodes.length) {
    html += '<span class="muted-note">اختر حلقة لعرض سيرفراتها</span>';
  } else {
    html += '<span class="muted-note">لا سيرفرات متاحة لهذا العمل حاليًا</span>';
  }
  html += "</div>";
  $("detail").innerHTML = html;
  $("detailBack").addEventListener("click", closeDetail);
  const sr = $("seasonRow");
  if (sr) sr.querySelectorAll("[data-season]").forEach(b =>
    b.addEventListener("click", () => openDetail(item, Number(b.dataset.season))));
  const eg = $("epGrid");
  if (eg) eg.querySelectorAll("[data-ep]").forEach(b =>
    b.addEventListener("click", () => openEpisode(state.episodes[Number(b.dataset.ep)])));
  const sv = $("serverRow");
  let primary = sv ? sv.querySelector(".server-btn") : null;
  if (!primary && eg && eg.querySelector("button")) primary = eg.querySelector("button");
  if (!primary) primary = $("detailBack");
  if (sv) sv.querySelectorAll("[data-server]").forEach(b =>
    b.addEventListener("click", () => playFromServers(it, state.servers, Number(b.dataset.server))));
  focusEl(primary);
}
async function openEpisode(ep) {
  if (ep.source === "vidsrc") {
    const seq = ++detailSeq;
    const d = $("detail");
    d.classList.remove("hidden");
    d.innerHTML = '<button class="backbtn" id="detailBack">‹ رجوع للحلقات</button>' +
      '<div class="loading"><span class="spinner"></span><span>جارٍ جلب سيرفرات الحلقة…</span></div>';
    $("detailBack").addEventListener("click", () => openDetail(state.detail.item, state.season));
    focusEl($("detailBack"));
    try {
      const servers = await native("servers", {item: ep, season: ep.season || state.season, episode: ep.episode || 1});
      if (seq !== detailSeq) return;
      state.servers = servers;
      let html = '<button class="backbtn" id="detailBack">‹ رجوع للحلقات</button><h2>' + esc(ep.title) + "</h2>";
      html += '<div class="section-title">سيرفرات المشاهدة (' + servers.length + ')</div><div class="btnrow" id="serverRow">' +
        servers.map((s, i) => '<button class="server-btn" data-server="' + i + '">' + esc(s.name) + "</button>").join("") + "</div>";
      d.innerHTML = html;
      $("detailBack").addEventListener("click", () => openDetail(state.detail.item, state.season));
      $("serverRow").querySelectorAll("[data-server]").forEach(b =>
        b.addEventListener("click", () => playFromServers(ep, servers, Number(b.dataset.server))));
      focusEl($("serverRow").querySelector(".server-btn") || $("detailBack"));
    } catch (e) { if (seq === detailSeq) toast(e.message); }
  } else {
    openDetail(ep, 1);
  }
}

// ---------- player ----------
const video = $("video");
async function playFromServers(item, servers, startIdx) {
  state.playItem = item; state.playServers = servers;
  state.serverTries = 0; state.currentServerName = "";
  $("playerMenu").classList.add("hidden");
  $("player").classList.remove("hidden");
  $("playerTitle").textContent = item.title;
  $("playerQuality").textContent = "";
  $("epsBtn").classList.toggle("hidden", !state.episodes.length);
  focusEl($("playPause"));
  await tryServer(startIdx, 0);
}
function isEmbedOnlyServer(s) {
  if (!s) return false;
  if (state.playItem && (state.playItem.source === "vidsrc" || state.playItem.source === "dfkz")) return true;
  try {
    const host = new URL(s.url).hostname.toLowerCase();
    return /(^|\.)(abyssplayer\.com|vidtube\.one|vinovo\.to|playmogo\.com|uqload\.vc|hexload\.com)$/.test(host);
  } catch (e) { return false; }
}
async function openEmbeddedPlayer(s) {
  playerMsg("جارٍ فتح المشغل المدمج…");
  try {
    await native("embed", {url: s.url, referer: s.referer || ""});
    playerMsg("المشغل المدمج مفتوح — استخدم زر الرجوع للعودة.");
    return true;
  } catch (e) {
    toast("تعذر فتح المشغل المدمج: " + e.message);
    return false;
  }
}
async function tryServer(idx, tried) {
  const servers = state.playServers;
  if (idx >= servers.length) {
    playerMsg("تعذر التشغيل من كل السيرفرات المجربة. جرّب سيرفرًا آخر من زر السيرفرات.");
    return;
  }
  state.serverIdx = idx; state.serverTries = tried;
  const s = servers[idx];
  state.currentServerName = s.name;
  if (isEmbedOnlyServer(s)) {
    updateQualityLabel();
    const ok = await openEmbeddedPlayer(s);
    if (!ok) playerMsg("فشل فتح " + s.name + " — اختر سيرفرًا آخر من زر السيرفرات.");
    return;
  }
  playerMsg("جارٍ استخراج البث من " + s.name + "…");
  try {
    const ex = await native("extract", {url: s.url, referer: s.referer || ""});
    const streams = ex.streams || [];
    if (!streams.length) throw new Error(ex.error || "لا بث مباشر");
    const order = {hls:0, file:1, dash:2};
    streams.sort((a, b) => order[a.type] - order[b.type]);
    playStream(streams[0], s.name);
  } catch (e) {
    playerMsg("فشل استخراج البث (" + e.message + ") — فتح المشغل المدمج…");
    const ok = await openEmbeddedPlayer(s);
    if (!ok && tried < 5 && idx + 1 < servers.length) {
      playerMsg("فشل " + s.name + " (" + e.message + ") — تجربة السيرفر التالي…");
      await tryServer(idx + 1, tried + 1);
    } else if (!ok) {
      playerMsg("فشل " + s.name + ": " + e.message + " — اختر سيرفرًا آخر من زر السيرفرات.");
    }
  }
}
function playStream(stream) {
  state.variants = (stream.variants || []).slice();
  state.audios = stream.audios || [];
  $("audioBtn").classList.toggle("hidden", !state.audios.length);
  let src = stream.proxy, label = "";
  if (state.variants.length) {
    src = state.variants[0].proxy;
    label = state.variants[0].label;
  } else if (stream.type === "hls") label = "HLS";
  else if (stream.type === "dash") label = "DASH";
  else label = "مباشر";
  state.currentQuality = label;
  updateQualityLabel();
  video.className = FITS[state.fitIdx][1];
  video.src = src;
  video.play().catch(() => {});
  playerMsg("");
}
function updateQualityLabel() {
  $("playerQuality").textContent = state.currentQuality || "";
  const base = state.playItem ? state.playItem.title : "";
  $("playerTitle").textContent = state.currentServerName
    ? base + " — " + state.currentServerName : base;
}
function playerMsg(m) { $("playerMsg").textContent = m || ""; }
function closePlayer() {
  $("player").classList.add("hidden");
  $("playerMenu").classList.add("hidden");
  playerMsg("");
  video.pause();
  video.removeAttribute("src");
  try { video.load(); } catch (e) {}
}
let menuOpener = null;
function hideMenu(restore) {
  const menu = $("playerMenu");
  if (menu.classList.contains("hidden")) return;
  menu.classList.add("hidden");
  if (restore && menuOpener && menuOpener.isConnected && menuOpener.getClientRects().length) {
    try { menuOpener.focus({preventScroll: true}); } catch (e) {}
  }
  menuOpener = null;
}
function showMenu(title, entries) {
  const menu = $("playerMenu");
  menuOpener = document.activeElement;
  menu.innerHTML = '<div class="menu-head"><b>' + esc(title) + '</b>' +
    '<button class="menu-close" data-close aria-label="إغلاق">✕</button></div>' +
    entries.map((e, i) =>
      '<button data-i="' + i + '"' + (e.active ? ' class="active"' : "") + ">" + esc(e.label) + "</button>").join("");
  menu.scrollTop = 0;
  menu.classList.remove("hidden");
  menu.querySelector("[data-close]").addEventListener("click", () => hideMenu(true));
  menu.querySelectorAll("button[data-i]").forEach(b => b.addEventListener("click", () => {
    const entry = entries[Number(b.dataset.i)];
    hideMenu(false);
    entry.fn();
  }));
  requestAnimationFrame(() => {
    const first = menu.querySelector("button[data-i]") || menu.querySelector("button");
    if (first && !menu.classList.contains("hidden")) try { first.focus({preventScroll: true}); } catch (e) {}
  });
}
$("playerBack").addEventListener("click", closePlayer);
$("playPause").addEventListener("click", () => { if (video.paused) video.play().catch(() => {}); else video.pause(); });
video.addEventListener("play", () => $("playPause").textContent = "⏸");
video.addEventListener("pause", () => $("playPause").textContent = "▶");
$("seekBack").addEventListener("click", () => video.currentTime = Math.max(0, video.currentTime - 10));
$("seekFwd").addEventListener("click", () => video.currentTime = Math.min(video.duration || 0, video.currentTime + 10));
$("muteBtn").addEventListener("click", () => {
  video.muted = !video.muted;
  $("muteBtn").textContent = video.muted ? "🔇" : "🔊";
  $("muteBtn").title = video.muted ? "إلغاء الكتم" : "كتم الصوت";
});
const SPEEDS = [1, 1.25, 1.5, 2, 0.75, 0.5];
let speedIdx = 0;
$("speedBtn").addEventListener("click", () => {
  speedIdx = (speedIdx + 1) % SPEEDS.length;
  video.playbackRate = SPEEDS[speedIdx];
  $("speedBtn").textContent = SPEEDS[speedIdx] + "x";
});
const FITS = [["احتواء", ""], ["تمدد", "fit-fill"], ["قصّ", "fit-cover"]];
$("fitBtn").addEventListener("click", () => {
  state.fitIdx = (state.fitIdx + 1) % FITS.length;
  video.className = FITS[state.fitIdx][1];
  toast("أبعاد العرض: " + FITS[state.fitIdx][0]);
});
$("qualityBtn").addEventListener("click", () => {
  if (!state.variants.length) { toast("هذا البث بجودة واحدة: " + state.currentQuality); return; }
  showMenu("الجودة (الحالية: " + state.currentQuality + ")", state.variants.map(v => ({
    label: v.label, active: v.label === state.currentQuality,
    fn: () => {
      const t = video.currentTime, wasPaused = video.paused;
      state.currentQuality = v.label;
      updateQualityLabel();
      video.addEventListener("loadedmetadata", function once() {
        video.removeEventListener("loadedmetadata", once);
        try { video.currentTime = t; } catch (e) {}
        if (!wasPaused) video.play().catch(() => {});
      });
      video.src = v.proxy;
    }
  })));
});
$("audioBtn").addEventListener("click", () => {
  showMenu("المسارات الصوتية", state.audios.length ? state.audios.map(a => ({
    label: (a.name || a.lang || "صوت"), active: false,
    fn: () => toast("المسار الصوتي يُختار تلقائيًا داخل البث في هذا المشغل")
  })) : [{label:"لا مسارات إضافية", fn: () => {}}]);
});
$("serversBtn").addEventListener("click", () => {
  showMenu("السيرفرات", state.playServers.map((s, i) => ({
    label: s.name, active: i === state.serverIdx, fn: () => tryServer(i, 0)
  })));
});
$("epsBtn").addEventListener("click", () => {
  showMenu("الحلقات", state.episodes.map(ep => ({
    label: ep.title, active: false,
    fn: () => { closePlayer(); openEpisode(ep); }
  })));
});
$("fsBtn").addEventListener("click", () => {
  if (document.fullscreenElement) { document.exitFullscreen(); return; }
  if (video.webkitDisplayingFullscreen && video.webkitExitFullscreen) { video.webkitExitFullscreen(); return; }
  if (typeof video.webkitEnterFullscreen === "function") {
    try { video.webkitEnterFullscreen(); return; } catch (e) {}
  }
  if (video.requestFullscreen) video.requestFullscreen().catch(() => {});
});
function fmt(t) {
  if (!isFinite(t)) return "0:00";
  t = Math.floor(t);
  const h = Math.floor(t / 3600), m = Math.floor(t % 3600 / 60), s = t % 60;
  return (h ? h + ":" : "") + m + ":" + String(s).padStart(2, "0");
}
video.addEventListener("timeupdate", () => {
  if (video.duration) $("seek").value = Math.round(video.currentTime / video.duration * 1000);
  $("timeLabel").textContent = fmt(video.currentTime) + " / " + fmt(video.duration);
  if (video.videoHeight && !state.variants.length) {
    const q = video.videoHeight + "p";
    if (state.currentQuality !== q) { state.currentQuality = q; updateQualityLabel(); }
  }
});
$("seek").addEventListener("input", () => {
  if (video.duration) video.currentTime = $("seek").value / 1000 * video.duration;
});
video.addEventListener("error", () => {
  if (!video.getAttribute("src")) return;
  if ($("player").classList.contains("hidden")) return;
  if (state.serverIdx + 1 < state.playServers.length && state.serverTries < 5) {
    playerMsg("خطأ في تشغيل هذا البث — تجربة سيرفر آخر…");
    tryServer(state.serverIdx + 1, state.serverTries + 1);
  } else {
    playerMsg("خطأ في تشغيل هذا البث — جرّب جودة أخرى أو سيرفرًا آخر.");
  }
});

// ---------- chrome ----------
function syncNav() {
  document.querySelectorAll(".navbtn").forEach(b =>
    b.classList.toggle("active", b.dataset.view === state.view));
}
document.querySelectorAll(".navbtn").forEach(b => b.addEventListener("click", () => {
  hideMenu(false);
  const v = b.dataset.view;
  if (v === "home") showHome(false);
  else if (v === "movie" || v === "series") showKind(v, false);
  else if (v === "updates") showUpdates();
}));
function renderSourceSelect() {
  const sel = $("sourceSelect");
  sel.innerHTML = SOURCES.map(s =>
    '<option value="' + s.id + '"' + (state.source === s.id ? " selected" : "") + ">" + esc(s.name) + "</option>").join("");
  sel.value = state.source;
}
$("sourceSelect").addEventListener("change", () => {
  state.source = $("sourceSelect").value;
  writeStore("tms-source", state.source);
  state.page = 1; state.cat = "";
  if (state.view === "updates") { state.view = "home"; $("controls").classList.remove("hidden"); }
  syncNav();
  loadCategories();
  loadPage(false, false);
});
$("searchBtn").addEventListener("click", doSearch);
$("searchInput").addEventListener("keydown", e => { if (e.key === "Enter") { e.preventDefault(); doSearch(); } });
$("searchInput").addEventListener("search", () => { if ($("searchInput").value.trim() !== state.query) doSearch(); });
function doSearch() {
  state.query = $("searchInput").value.trim();
  state.page = 1;
  if (state.view === "updates") { state.view = "home"; $("controls").classList.remove("hidden"); }
  syncNav();
  loadPage(false, false);
}
$("typeFilter").addEventListener("change", () => {
  const v = $("typeFilter").value;
  state.kind = v; state.page = 1; state.query = ""; state.cat = ""; $("searchInput").value = "";
  state.view = (v === "movie" || v === "series") ? v : "home";
  if (state.view === "home") $("controls").classList.remove("hidden");
  syncNav();
  loadCategories();
  loadPage(false, false);
});
$("moreBtn").addEventListener("click", () => { state.page++; loadPage(true, false); });
$("refreshBtn").addEventListener("click", async () => {
  const btn = $("refreshBtn");
  btn.classList.add("spin");
  setTimeout(() => btn.classList.remove("spin"), 720);
  clearCache();
  toast("تم مسح الذاكرة — جلب المضاف حديثًا");
  if (state.view === "updates") { showUpdates(); return; }
  if (state.view === "home" && !state.query) showHome(true);
  else { state.page = 1; loadPage(false, true); }
});
function applyTheme(next) {
  document.documentElement.dataset.theme = next;
  $("themeBtn").textContent = THEME_ICON[next] || "◐";
  $("themeBtn").title = "الوضع: " + (THEME_NAME[next] || next);
  $("themeBtn").setAttribute("aria-label", "تبديل الثيم (الحالي: " + (THEME_NAME[next] || next) + ")");
}
$("themeBtn").addEventListener("click", () => {
  const cur = document.documentElement.dataset.theme || "dark";
  const next = THEMES[(THEMES.indexOf(cur) + 1) % THEMES.length];
  applyTheme(next);
  writeStore("tms-theme", next);
  toast(THEME_NAME[next]);
});
$("displayBtn").addEventListener("click", () => {
  const tv = document.body.classList.toggle("tv");
  $("displayBtn").textContent = tv ? "📺" : "📱";
  $("displayBtn").title = "طريقة العرض: " + (tv ? "شاشة" : "جوال");
  writeStore("tms-tv", tv ? "1" : "0");
  toast(tv ? "عرض شاشة" : "عرض جوال");
});
try {
  const th = readStore("tms-theme");
  applyTheme(THEMES.includes(th) ? th : "dark");
  if (readStore("tms-tv") === "1") {
    document.body.classList.add("tv");
    $("displayBtn").textContent = "📺";
    $("displayBtn").title = "طريقة العرض: شاشة";
  }
} catch (e) {}

// D-pad / remote: arrow keys move focus spatially among visible focusables in the active layer
function isNavVisible(el) {
  if (el.disabled) return false;
  const r = el.getBoundingClientRect();
  return r.width > 0 && r.height > 0 && getComputedStyle(el).visibility !== "hidden";
}
function navScope() {
  if (!$("player").classList.contains("hidden")) return $("player");
  if (!$("detail").classList.contains("hidden")) return $("detail");
  return document.body;
}
document.addEventListener("keydown", e => {
  if (e.key === "Escape") {
    if (window.__back && window.__back()) e.preventDefault();
    return;
  }
  if (!["ArrowUp", "ArrowDown", "ArrowLeft", "ArrowRight"].includes(e.key)) return;
  const ae = document.activeElement;
  if (ae && /^(INPUT|SELECT|TEXTAREA)$/.test(ae.tagName)) return;
  const els = Array.from(navScope().querySelectorAll("button, input, select, a[href]"))
    .filter(isNavVisible);
  const cur = document.activeElement;
  if (!els.includes(cur)) { if (els[0]) { e.preventDefault(); els[0].focus(); } return; }
  const r = cur.getBoundingClientRect();
  const cx = r.left + r.width / 2, cy = r.top + r.height / 2;
  let best = null, bestScore = Infinity;
  for (const el of els) {
    if (el === cur) continue;
    const b = el.getBoundingClientRect();
    const bx = b.left + b.width / 2, by = b.top + b.height / 2;
    const dx = bx - cx, dy = by - cy;
    let ok = false, primary = 0, secondary = 0;
    if (e.key === "ArrowDown") { ok = dy > 8; primary = dy; secondary = Math.abs(dx); }
    if (e.key === "ArrowUp") { ok = dy < -8; primary = -dy; secondary = Math.abs(dx); }
    if (e.key === "ArrowLeft") { ok = dx < -8; primary = -dx; secondary = Math.abs(dy); }
    if (e.key === "ArrowRight") { ok = dx > 8; primary = dx; secondary = Math.abs(dy); }
    if (!ok) continue;
    const score = primary + secondary * 2.2;
    if (score < bestScore) { bestScore = score; best = el; }
  }
  if (best) { e.preventDefault(); best.focus(); best.scrollIntoView({block: "nearest", inline: "nearest"}); }
});

window.__back = () => {
  if (!$("playerMenu").classList.contains("hidden")) { hideMenu(true); return true; }
  if (!$("player").classList.contains("hidden")) { closePlayer(); return true; }
  if (!$("detail").classList.contains("hidden")) { closeDetail(); return true; }
  return false;
};

renderSourceSelect();
showHome(false);
