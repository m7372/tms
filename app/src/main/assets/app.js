"use strict";
const SOURCES = [
  {id:"all", name:"شامل — كل المصادر"},
  {id:"vidsrc", name:"Vidsrc"},
  {id:"aloy", name:"ألوي TV"},
  {id:"egybest", name:"EgyBest"},
  {id:"egydead", name:"EgyDead"}
];
const SOURCE_NAME = {vidsrc:"Vidsrc", aloy:"ألوي TV", egybest:"EgyBest", egydead:"EgyDead"};
const KIND_NAME = {movie:"فيلم", series:"مسلسل", episode:"حلقة"};
const state = {
  view:"home", source:"all", kind:"all", page:1, query:"",
  items:[], detail:null, season:1, episodes:[], servers:[],
  playItem:null, playServers:[], serverIdx:-1, variants:[], audios:[],
  currentQuality:"", fitIdx:0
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

function toast(msg) {
  const t = $("toast"); t.textContent = msg; t.classList.remove("hidden");
  setTimeout(() => t.classList.add("hidden"), 3200);
}
function esc(s) {
  return String(s == null ? "" : s).replace(/[&<>"']/g, c => ({"&":"&amp;","<":"&lt;",">":"&gt;",'"':"&quot;","'":"&#39;"}[c]));
}
function loading(msg) { content.innerHTML = '<div class="loading">' + esc(msg || "جارٍ التحميل…") + "</div>"; }

// ---------- data ----------
async function fetchList(source, kind, page, fresh) {
  const key = "list:" + source + ":" + kind + ":" + page;
  if (!fresh) { const c = cacheGet(key); if (c) return c; }
  const data = await native("list", {source, kind, page});
  cacheSet(key, data);
  return data;
}
async function fetchAll(kind, page, fresh) {
  const ids = ["vidsrc", "aloy", "egybest", "egydead"];
  const results = await Promise.allSettled(ids.map(id => fetchList(id, kind, page, fresh)));
  const lists = results.map(r => r.status === "fulfilled" ? r.value : []);
  const out = []; const seen = new Set();
  let added = true;
  for (let i = 0; added; i++) {
    added = false;
    for (const list of lists) {
      if (i < list.length) {
        added = true;
        const it = list[i];
        const k = it.source + ":" + it.id + ":" + (it.slug || "");
        if (!seen.has(k)) { seen.add(k); out.push(it); }
      }
    }
  }
  const errors = results.map((r, i) => r.status === "rejected" ? SOURCE_NAME[ids[i]] + ": " + r.reason.message : null).filter(Boolean);
  return {items: out, errors};
}

// ---------- rendering ----------
function cardHtml(it) {
  const img = it.poster
    ? '<img loading="lazy" src="' + esc(it.poster) + '" alt="" onerror="this.outerHTML=\'<div class=noimg>🎬</div>\'">'
    : '<div class="noimg">🎬</div>';
  const meta = ['<span class="badge">' + esc(SOURCE_NAME[it.source] || it.source) + "</span>",
    '<span class="badge">' + esc(KIND_NAME[it.kind] || it.kind) + "</span>"];
  if (it.year) meta.push("<span>" + esc(it.year) + "</span>");
  if (it.rating) meta.push("<span>★ " + esc(it.rating) + "</span>");
  if (it.quality) meta.push("<span>" + esc(it.quality) + "</span>");
  if (it.count) meta.push("<span>" + esc(it.count) + " حلقة</span>");
  return '<button class="card" data-idx="' + state.items.indexOf(it) + '">' + img +
    '<span class="t">' + esc(it.title) + '</span><span class="m">' + meta.join("") + "</span></button>";
}
function bindCards(root) {
  root.querySelectorAll(".card").forEach(el => {
    el.addEventListener("click", () => {
      const it = state.items[Number(el.dataset.idx)];
      if (it) openDetail(it);
    });
  });
}
function renderGrid(items, append) {
  if (!append) state.items = items; else state.items = state.items.concat(items);
  let grid = content.querySelector(".grid");
  if (!grid || !append) {
    content.innerHTML = '<div class="grid"></div>';
    grid = content.querySelector(".grid");
  }
  const from = append ? state.items.length - items.length : 0;
  grid.insertAdjacentHTML("beforeend", items.map((it, i) => {
    const copy = Object.assign({}, it);
    // cardHtml uses indexOf; temporarily place at right index
    return cardHtmlAt(copy, from + i);
  }).join(""));
  bindCards(grid);
  if (!state.items.length) content.innerHTML = '<div class="empty">لا نتائج</div>';
}
function cardHtmlAt(it, idx) {
  const img = it.poster
    ? '<img loading="lazy" src="' + esc(it.poster) + '" alt="" onerror="this.outerHTML=\'<div class=noimg>🎬</div>\'">'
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

// ---------- views ----------
async function showHome(fresh) {
  state.view = "home"; state.page = 1; syncNav();
  $("controls").classList.remove("hidden"); $("moreBtn").classList.add("hidden");
  loading("جارٍ جلب أحدث الأعمال من المصادر…");
  const ids = ["vidsrc", "aloy", "egybest", "egydead"];
  const results = await Promise.allSettled(ids.map(id => fetchList(id, "all", 1, fresh)));
  state.items = [];
  let html = "";
  results.forEach((r, i) => {
    html += '<div class="row-title">' + esc(SOURCE_NAME[ids[i]]) + "</div>";
    if (r.status === "fulfilled" && r.value.length) {
      const start = state.items.length;
      state.items = state.items.concat(r.value.slice(0, 24));
      html += '<div class="row">' + r.value.slice(0, 24).map((it, j) => cardHtmlAt(it, start + j)).join("") + "</div>";
    } else {
      html += '<div class="error">' + esc(r.status === "rejected" ? r.reason.message : "لا أعمال حاليًا") + "</div>";
    }
  });
  content.innerHTML = html;
  bindCards(content);
}
async function showKind(kind, fresh) {
  state.view = kind; state.kind = kind; state.page = 1; state.query = "";
  $("searchInput").value = ""; $("typeFilter").value = kind;
  syncNav();
  $("controls").classList.remove("hidden");
  await loadPage(false, fresh);
}
async function loadPage(append, fresh) {
  if (!append) loading();
  try {
    let items, errors = [];
    if (state.query) {
      if (state.source === "all") {
        const ids = ["vidsrc", "aloy", "egybest", "egydead"];
        const results = await Promise.allSettled(ids.map(id => native("search", {source: id, q: state.query})));
        items = [];
        results.forEach((r, i) => {
          if (r.status === "fulfilled") items = items.concat(r.value);
          else errors.push(SOURCE_NAME[ids[i]] + ": " + r.reason.message);
        });
      } else {
        items = await native("search", {source: state.source, q: state.query});
      }
      $("moreBtn").classList.add("hidden");
    } else if (state.source === "all") {
      const r = await fetchAll(state.kind, state.page, fresh);
      items = r.items; errors = r.errors;
      $("moreBtn").classList.toggle("hidden", items.length === 0);
    } else {
      items = await fetchList(state.source, state.kind, state.page, fresh);
      $("moreBtn").classList.toggle("hidden", items.length === 0);
    }
    const tf = $("typeFilter").value;
    if (tf !== "all" && state.view === "home") items = items.filter(i => i.kind === tf);
    renderGrid(items, append);
    if (errors.length) toast(errors.join(" • "));
  } catch (e) {
    content.innerHTML = '<div class="error">' + esc(e.message) + "</div>";
    $("moreBtn").classList.add("hidden");
  }
}
async function showLinks() {
  state.view = "links"; syncNav();
  $("controls").classList.add("hidden"); $("moreBtn").classList.add("hidden");
  loading("جارٍ تحميل دليل الروابط…");
  try {
    const res = await fetch("links.json");
    const data = await res.json();
    const cats = Object.keys(data.categories || {});
    let html = '<div class="row-title">دليل روابط TBCPL — ' + data.total + " موقعًا (يُفتح خارجيًا)</div>";
    html += '<div class="btnrow" id="linkCats">' +
      cats.map((c, i) => '<button class="chip' + (i === 0 ? " active" : "") + '" data-cat="' + esc(c) + '">' + esc(c) + " (" + data.categories[c] + ")</button>").join("") + "</div>";
    html += '<div id="linkGrid" style="margin-top:14px"></div>';
    content.innerHTML = html;
    const draw = cat => {
      const sites = data.sites.filter(s => s.category === cat);
      $("linkGrid").innerHTML = '<div class="grid">' + sites.map(s =>
        '<button class="card linkcard" data-url="' + esc(s.url) + '"><span class="name">' + esc(s.name) +
        ((s.tags || []).includes("trusted") ? " ✓" : "") + '</span><span class="domain">' + esc(s.domain) +
        '</span><span class="m">' + esc((s.tags || []).join(" • ")) + "</span></button>").join("") + "</div>";
      $("linkGrid").querySelectorAll(".linkcard").forEach(el =>
        el.addEventListener("click", () => native("openExternal", {url: el.dataset.url}).catch(e => toast(e.message))));
    };
    draw(cats[0]);
    $("linkCats").querySelectorAll(".chip").forEach(ch => ch.addEventListener("click", () => {
      $("linkCats").querySelectorAll(".chip").forEach(x => x.classList.remove("active"));
      ch.classList.add("active"); draw(ch.dataset.cat);
    }));
  } catch (e) {
    content.innerHTML = '<div class="error">' + esc(e.message) + "</div>";
  }
}
async function showUpdates() {
  state.view = "updates"; syncNav();
  $("controls").classList.add("hidden"); $("moreBtn").classList.add("hidden");
  content.innerHTML = '<div class="update-box"><h2>الأميري سينما</h2>' +
    "<div>النسخة الحالية: <b>1.0.0</b> (1)</div><div id='updStatus'>جارٍ التحقق من التحديثات…</div>" +
    '<div class="btnrow" style="margin-top:12px"><button id="updCheck">تحقق الآن</button>' +
    '<button id="updRepo">صفحة المستودع</button></div></div>';
  $("updRepo").addEventListener("click", () => native("openExternal", {url: "https://github.com/m7372/tms"}));
  const check = async () => {
    $("updStatus").textContent = "جارٍ التحقق…";
    try {
      const u = await native("checkUpdate", {});
      if ((u.versionCode || 0) > 1) {
        $("updStatus").innerHTML = "يتوفر تحديث: <b>" + esc(u.version) + "</b><br>" + esc(u.notes || "") +
          '<br><button id="updDl" style="margin-top:8px">تنزيل التحديث</button>';
        $("updDl").addEventListener("click", () => native("openExternal", {url: u.apkUrl}));
      } else {
        $("updStatus").textContent = "أنت على أحدث نسخة (" + (u.version || "1.0.0") + ").";
      }
    } catch (e) {
      $("updStatus").textContent = "تعذر التحقق: " + e.message;
    }
  };
  $("updCheck").addEventListener("click", check);
  check();
}

// ---------- detail ----------
async function openDetail(item, season) {
  state.season = season || 1;
  const d = $("detail");
  d.classList.remove("hidden");
  d.innerHTML = '<button class="backbtn" id="detailBack">‹ رجوع</button><div class="loading">جارٍ جلب التفاصيل والسيرفرات…</div>';
  $("detailBack").addEventListener("click", closeDetail);
  try {
    const detail = await native("detail", {item, season: state.season});
    state.detail = detail;
    state.episodes = detail.episodes || [];
    state.servers = detail.servers || [];
    renderDetail(item, detail);
  } catch (e) {
    d.innerHTML = '<button class="backbtn" id="detailBack">‹ رجوع</button><div class="error">' + esc(e.message) + "</div>";
    $("detailBack").addEventListener("click", closeDetail);
  }
}
function closeDetail() { $("detail").classList.add("hidden"); }
function renderDetail(item, detail) {
  const it = detail.item || item;
  const seasons = detail.seasons || 0;
  let html = '<button class="backbtn" id="detailBack">‹ رجوع</button>';
  html += '<div class="head">' +
    (it.poster ? '<img class="poster" src="' + esc(it.poster) + '" alt="">' : '<div class="poster noimg" style="display:flex;align-items:center;justify-content:center;font-size:44px">🎬</div>') +
    "<div><h2>" + esc(it.title) + "</h2>" +
    '<div class="m" style="color:var(--muted)">' + esc(SOURCE_NAME[it.source] || it.source) + " • " +
    esc(KIND_NAME[it.kind] || it.kind) + (it.year ? " • " + esc(it.year) : "") +
    (it.rating ? " • ★ " + esc(it.rating) : "") + "</div>" +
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
    html += '<span style="color:var(--muted)">اختر حلقة لعرض سيرفراتها</span>';
  } else {
    html += '<span style="color:var(--muted)">لا سيرفرات متاحة لهذا العمل حاليًا</span>';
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
  if (sv) sv.querySelectorAll("[data-server]").forEach(b =>
    b.addEventListener("click", () => playFromServers(it, state.servers, Number(b.dataset.server))));
}
async function openEpisode(ep) {
  // vidsrc episodes carry season/episode numbers; others are posts with own servers
  if (ep.source === "vidsrc") {
    const d = $("detail");
    d.innerHTML = '<button class="backbtn" id="detailBack">‹ رجوع</button><div class="loading">جارٍ جلب سيرفرات الحلقة…</div>';
    $("detailBack").addEventListener("click", () => openDetail(state.detail.item, state.season));
    try {
      const servers = await native("servers", {item: ep, season: ep.season || state.season, episode: ep.episode || 1});
      state.servers = servers;
      let html = '<button class="backbtn" id="detailBack">‹ رجوع للحلقات</button><h2>' + esc(ep.title) + "</h2>";
      html += '<div class="section-title">سيرفرات المشاهدة (' + servers.length + ')</div><div class="btnrow" id="serverRow">' +
        servers.map((s, i) => '<button class="server-btn" data-server="' + i + '">' + esc(s.name) + "</button>").join("") + "</div>";
      d.innerHTML = html;
      $("detailBack").addEventListener("click", () => openDetail(state.detail.item, state.season));
      $("serverRow").querySelectorAll("[data-server]").forEach(b =>
        b.addEventListener("click", () => playFromServers(ep, servers, Number(b.dataset.server))));
    } catch (e) { toast(e.message); }
  } else {
    openDetail(ep, 1);
  }
}

// ---------- player ----------
const video = $("video");
async function playFromServers(item, servers, startIdx) {
  state.playItem = item; state.playServers = servers;
  $("player").classList.remove("hidden");
  $("playerTitle").textContent = item.title;
  $("epsBtn").classList.toggle("hidden", !state.episodes.length);
  await tryServer(startIdx, 0);
}
async function tryServer(idx, tried) {
  const servers = state.playServers;
  if (idx >= servers.length) {
    playerMsg("تعذر التشغيل من كل السيرفرات المجربة. جرّب سيرفرًا آخر من زر السيرفرات.");
    return;
  }
  state.serverIdx = idx;
  const s = servers[idx];
  playerMsg("جارٍ استخراج البث من " + s.name + "…");
  try {
    const ex = await native("extract", {url: s.url, referer: s.referer || ""});
    const streams = ex.streams || [];
    if (!streams.length) throw new Error(ex.error || "لا بث مباشر");
    // prefer HLS, then file, then DASH
    streams.sort((a, b) => ({hls:0, file:1, dash:2}[a.type] - {hls:0, file:1, dash:2}[b.type]));
    playStream(streams[0], s.name);
  } catch (e) {
    if (tried < 5 && idx + 1 < servers.length) {
      playerMsg("فشل " + s.name + " (" + e.message + ") — تجربة السيرفر التالي…");
      await tryServer(idx + 1, tried + 1);
    } else {
      playerMsg("فشل " + s.name + ": " + e.message + " — اختر سيرفرًا آخر من زر السيرفرات.");
    }
  }
}
function playStream(stream, serverName) {
  state.variants = (stream.variants || []).slice();
  state.audios = stream.audios || [];
  $("audioBtn").classList.toggle("hidden", !state.audios.length);
  let src = stream.proxy, label = "";
  if (state.variants.length) {
    // start at the lowest quality to save data
    src = state.variants[0].proxy;
    label = state.variants[0].label;
  } else if (stream.type === "hls") label = "HLS";
  else if (stream.type === "dash") label = "DASH";
  else label = "مباشر";
  state.currentQuality = label;
  updateQualityLabel(serverName);
  video.src = src;
  video.play().catch(() => {});
  playerMsg("");
}
function updateQualityLabel(serverName) {
  $("playerQuality").textContent = state.currentQuality || "";
  if (serverName) $("playerTitle").textContent = state.playItem.title + " — " + serverName;
}
function playerMsg(m) { $("playerMsg").textContent = m || ""; }
function closePlayer() {
  video.pause(); video.removeAttribute("src"); video.load();
  $("player").classList.add("hidden");
  $("playerMenu").classList.add("hidden");
}
function showMenu(title, entries) {
  const menu = $("playerMenu");
  menu.innerHTML = "<b>" + esc(title) + "</b>" + entries.map((e, i) =>
    '<button data-i="' + i + '"' + (e.active ? ' class="active"' : "") + ">" + esc(e.label) + "</button>").join("");
  menu.classList.remove("hidden");
  menu.querySelectorAll("button").forEach(b => b.addEventListener("click", () => {
    menu.classList.add("hidden");
    entries[Number(b.dataset.i)].fn();
  }));
}
$("playerBack").addEventListener("click", closePlayer);
$("playPause").addEventListener("click", () => video.paused ? video.play() : video.pause());
video.addEventListener("play", () => $("playPause").textContent = "⏸");
video.addEventListener("pause", () => $("playPause").textContent = "▶");
$("seekBack").addEventListener("click", () => video.currentTime = Math.max(0, video.currentTime - 10));
$("seekFwd").addEventListener("click", () => video.currentTime = Math.min(video.duration || 0, video.currentTime + 10));
$("muteBtn").addEventListener("click", () => {
  video.muted = !video.muted;
  $("muteBtn").textContent = video.muted ? "🔇" : "🔊";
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
      video.src = v.proxy;
      video.addEventListener("loadedmetadata", function once() {
        video.removeEventListener("loadedmetadata", once);
        try { video.currentTime = t; } catch (e) {}
        if (!wasPaused) video.play().catch(() => {});
      });
    }
  })));
});
$("audioBtn").addEventListener("click", () => {
  showMenu("المسارات الصوتية", state.audios.map(a => ({
    label: (a.name || a.lang || "صوت"), active: false,
    fn: () => toast("المسار الصوتي يُختار تلقائيًا داخل البث في هذا المشغل")
  })));
});
$("serversBtn").addEventListener("click", () => {
  showMenu("السيرفرات", state.playServers.map((s, i) => ({
    label: s.name, active: i === state.serverIdx, fn: () => tryServer(i, 99)
  })));
});
$("epsBtn").addEventListener("click", () => {
  showMenu("الحلقات", state.episodes.map(ep => ({
    label: ep.title, active: false,
    fn: () => { closePlayer(); openEpisode(ep); }
  })));
});
$("fsBtn").addEventListener("click", () => {
  if (document.fullscreenElement) document.exitFullscreen();
  else if (video.requestFullscreen) video.requestFullscreen();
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
  // actual playing resolution beside the title when known
  if (video.videoHeight && !state.variants.length) {
    const q = video.videoHeight + "p";
    if (state.currentQuality !== q) { state.currentQuality = q; updateQualityLabel(); }
  }
});
$("seek").addEventListener("input", () => {
  if (video.duration) video.currentTime = $("seek").value / 1000 * video.duration;
});
video.addEventListener("error", () => {
  if (!$("player").classList.contains("hidden"))
    playerMsg("خطأ في تشغيل هذا البث — جرّب جودة أخرى أو سيرفرًا آخر.");
});

// ---------- chrome ----------
function syncNav() {
  document.querySelectorAll(".navbtn").forEach(b =>
    b.classList.toggle("active", b.dataset.view === state.view));
}
document.querySelectorAll(".navbtn").forEach(b => b.addEventListener("click", () => {
  const v = b.dataset.view;
  if (v === "home") showHome(false);
  else if (v === "movie" || v === "series") showKind(v, false);
  else if (v === "links") showLinks();
  else if (v === "updates") showUpdates();
}));
function renderChips() {
  $("sourceChips").innerHTML = SOURCES.map(s =>
    '<button class="chip' + (state.source === s.id ? " active" : "") + '" data-source="' + s.id + '">' + esc(s.name) + "</button>").join("");
  $("sourceChips").querySelectorAll(".chip").forEach(ch => ch.addEventListener("click", () => {
    state.source = ch.dataset.source; state.page = 1;
    renderChips();
    if (state.view === "home" && !state.query) { state.kind = "all"; loadPage(false, false); }
    else loadPage(false, false);
  }));
}
$("searchBtn").addEventListener("click", doSearch);
$("searchInput").addEventListener("keydown", e => { if (e.key === "Enter") doSearch(); });
function doSearch() {
  state.query = $("searchInput").value.trim();
  state.page = 1;
  if (state.view === "links" || state.view === "updates") state.view = "home";
  syncNav();
  loadPage(false, false);
}
$("typeFilter").addEventListener("change", () => {
  const v = $("typeFilter").value;
  state.kind = v; state.page = 1; state.query = ""; $("searchInput").value = "";
  if (v === "movie" || v === "series") state.view = v;
  syncNav();
  loadPage(false, false);
});
$("moreBtn").addEventListener("click", () => { state.page++; loadPage(true, false); });
$("refreshBtn").addEventListener("click", async () => {
  clearCache();
  toast("تم مسح الذاكرة — جلب المضاف حديثًا");
  if (state.view === "home" && !state.query) showHome(true);
  else { state.page = 1; loadPage(false, true); }
});
const THEMES = ["dark", "light", "calm"];
$("themeBtn").addEventListener("click", () => {
  const cur = document.documentElement.dataset.theme || "dark";
  const next = THEMES[(THEMES.indexOf(cur) + 1) % THEMES.length];
  document.documentElement.dataset.theme = next;
  try { localStorage.setItem("tms-theme", next); } catch (e) {}
  toast(next === "dark" ? "أسود داكن" : next === "light" ? "أبيض ناصع" : "هادئ رمادي كحلي");
});
$("displayBtn").addEventListener("click", () => {
  const tv = document.body.classList.toggle("tv");
  $("displayBtn").textContent = tv ? "📺" : "📱";
  try { localStorage.setItem("tms-tv", tv ? "1" : "0"); } catch (e) {}
  toast(tv ? "عرض شاشة" : "عرض جوال");
});
try {
  const th = localStorage.getItem("tms-theme");
  if (th) document.documentElement.dataset.theme = th;
  if (localStorage.getItem("tms-tv") === "1") { document.body.classList.add("tv"); $("displayBtn").textContent = "📺"; }
} catch (e) {}

// D-pad / remote: arrow keys move focus spatially among visible focusables
document.addEventListener("keydown", e => {
  if (!["ArrowUp", "ArrowDown", "ArrowLeft", "ArrowRight"].includes(e.key)) return;
  const els = Array.from(document.querySelectorAll("button, input, select, .card"))
    .filter(el => el.offsetParent !== null);
  const cur = document.activeElement;
  if (!els.includes(cur)) { if (els[0]) els[0].focus(); return; }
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
  if (!$("playerMenu").classList.contains("hidden")) { $("playerMenu").classList.add("hidden"); return true; }
  if (!$("player").classList.contains("hidden")) { closePlayer(); return true; }
  if (!$("detail").classList.contains("hidden")) { closeDetail(); return true; }
  return false;
};

renderChips();
showHome(false);
