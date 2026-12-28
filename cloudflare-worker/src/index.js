import { DurableObject } from "cloudflare:workers";
import { WEB_HTML } from "./web_html.js";
import { WEB_CSS } from "./web_styles.js";
import { WEB_APP_JS } from "./web_app_js.js";
import { ADMIN_HTML } from "./admin_html.js";
import { ACTIVITY_WEB_JS } from "./activity_web.js";
import {
  generateVapidKeyPair,
  isValidPushEndpoint,
  isValidSubscriptionKeys,
  sendWebPushMessage
} from "./web_push.js";

function assetHashHex(str) {
  let h1 = 0x811c9dc5;
  let h2 = 0x01000193 ^ str.length;
  for (let i = 0; i < str.length; i++) {
    const c = str.charCodeAt(i);
    h1 ^= c;
    h1 = Math.imul(h1, 0x01000193);
    h2 ^= c + ((i & 255) << 1);
    h2 = Math.imul(h2, 0x85ebca6b);
  }
  return ((h1 >>> 0).toString(16).padStart(8, "0") + (h2 >>> 0).toString(16).padStart(8, "0")).slice(0, 12);
}

const WEB_CSS_HASH = assetHashHex(WEB_CSS);
const WEB_APP_HASH = assetHashHex(WEB_APP_JS);
const WEB_ACT_HASH = assetHashHex(ACTIVITY_WEB_JS);
const WEB_CSS_URL = `/assets/app.${WEB_CSS_HASH}.css`;
const WEB_APP_URL = `/assets/app.${WEB_APP_HASH}.js`;
const WEB_ACT_URL = `/assets/activity.${WEB_ACT_HASH}.js`;
const WEB_HTML_RENDERED = WEB_HTML
  .replace("__ZAGER_CSS_URL__", WEB_CSS_URL)
  .replace("__ZAGER_APP_URL__", WEB_APP_URL)
  .replace("__ZAGER_ACTIVITY_URL__", WEB_ACT_URL);

const IMMUTABLE_ASSETS = new Map([
  [WEB_CSS_URL, { body: WEB_CSS, contentType: "text/css; charset=utf-8", etag: `"${WEB_CSS_HASH}"` }],
  [WEB_APP_URL, { body: WEB_APP_JS, contentType: "application/javascript; charset=utf-8", etag: `"${WEB_APP_HASH}"` }],
  [WEB_ACT_URL, { body: ACTIVITY_WEB_JS, contentType: "application/javascript; charset=utf-8", etag: `"${WEB_ACT_HASH}"` }]
]);

const SW_JS = `
self.addEventListener('install', () => self.skipWaiting());
self.addEventListener('activate', (e) => e.waitUntil(self.clients.claim()));
self.addEventListener('fetch', () => {});
self.addEventListener('push', (event) => {
  let payload = {};
  try { payload = event.data ? event.data.json() : {}; } catch {
    payload = { title: 'Zager', body: event.data ? event.data.text() : 'Bạn có tin nhắn mới' };
  }
  const title = String(payload.title || 'Zager');
  const options = {
    body: String(payload.body || 'Bạn có thông báo mới'),
    icon: '/icon.svg',
    badge: '/icon.svg',
    tag: String(payload.tag || (payload.groupId ? 'zager_g_' + payload.groupId : (payload.friendId ? 'zager_d_' + payload.friendId : 'zager_msg'))),
    renotify: true,
    data: {
      friendId: payload.friendId || null,
      groupId: payload.groupId || null,
      url: payload.url || '/',
      kind: payload.kind || 'message'
    }
  };
  event.waitUntil((async () => {
    if (!payload.forceShow) {
      const winClients = await self.clients.matchAll({ type: 'window', includeUncontrolled: true });
      const hasFocused = winClients.some((c) => c.url && c.url.startsWith(self.location.origin) && c.focused === true);
      if (hasFocused) return;
    }
    await self.registration.showNotification(title, options);
  })());
});
self.addEventListener('notificationclick', (event) => {
  event.notification.close();
  const data = event.notification.data || {};
  const targetUrl = String(data.url || '/');
  event.waitUntil((async () => {
    const winClients = await self.clients.matchAll({ type: 'window', includeUncontrolled: true });
    for (const client of winClients) {
      try {
        if (client.url.startsWith(self.location.origin) && 'focus' in client) {
          await client.focus();
          client.postMessage({ type: 'OPEN_CHAT', friendId: data.friendId || null, groupId: data.groupId || null });
          return;
        }
      } catch {}
    }
    if (self.clients.openWindow) {
      await self.clients.openWindow(targetUrl);
    }
  })());
});
`.trim() + "\n";
import {
  getActivityPresetsPayload,
  resolveActivityRoomAccess,
  getActiveActivitiesForRoom,
  getActivityLeaderboard,
  handleActivityEvent,
  onActivitySocketClose,
  formatGameResultPreview
} from "./activity_engine.js";

const CORS_HEADERS = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Methods": "GET, HEAD, POST, OPTIONS",
  "Access-Control-Allow-Headers": "Content-Type, Authorization, X-File-Name, X-File-Mime, Range",
  "Access-Control-Expose-Headers": "Accept-Ranges, Content-Range, Content-Length, Content-Type"
};

function inferMediaMime(fileName, rawMime) {
  const clean = String(rawMime || "").trim().toLowerCase();
  const ext = String(fileName || "").toLowerCase().split(".").pop() || "";
  const isGeneric = !clean || clean === "application/octet-stream" || clean === "binary/octet-stream" || clean === "video/*" || clean === "audio/*" || clean === "image/*" || clean === "video/quicktime";
  if (!isGeneric) return String(rawMime).trim();
  const map = {
    mp4: "video/mp4", m4v: "video/mp4", mov: "video/mp4",
    webm: "video/webm", ogv: "video/ogg", mkv: "video/webm",
    m4a: "audio/mp4", aac: "audio/aac", mp3: "audio/mpeg",
    wav: "audio/wav", ogg: "audio/ogg", opus: "audio/ogg",
    jpg: "image/jpeg", jpeg: "image/jpeg", png: "image/png",
    webp: "image/webp", gif: "image/gif"
  };
  if (clean === "video/quicktime") return "video/mp4";
  return map[ext] || (clean && !clean.endsWith("/*") ? String(rawMime).trim() : "application/octet-stream");
}

function normalizeSoundUri(raw) {
  const s = String(raw || "").trim();
  if (!s || s === "default") return "default";
  // Repair URIs previously corrupted by .slice(0, 40)
  if (s.startsWith("content://settings/system/notification_s") && s.length < 44) return "default";
  if (s.startsWith("content://settings/system/ringtone") && s.length < 34) return "default";
  return s.slice(0, 240);
}

function jsonResponse(data, status = 200, extraHeaders = null) {
  return new Response(JSON.stringify(data), {
    status,
    headers: { "Content-Type": "application/json; charset=utf-8", ...CORS_HEADERS, ...(extraHeaders || {}) }
  });
}

function toHex(buffer) {
  return Array.from(new Uint8Array(buffer))
    .map((b) => b.toString(16).padStart(2, "0"))
    .join("");
}

function toBase64Url(bytes) {
  let bin = "";
  for (let i = 0; i < bytes.length; i++) bin += String.fromCharCode(bytes[i]);
  return btoa(bin).replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/, "");
}

function fromBase64Url(str) {
  const padded = str.replace(/-/g, "+").replace(/_/g, "/") + "===".slice((str.length + 3) % 4);
  const bin = atob(padded);
  const out = new Uint8Array(bin.length);
  for (let i = 0; i < bin.length; i++) out[i] = bin.charCodeAt(i);
  return out;
}

async function hashPasswordLegacy(password, salt) {
  const enc = new TextEncoder();
  const data = enc.encode(`${salt}:${password}`);
  const digest = await crypto.subtle.digest("SHA-256", data);
  return toHex(digest);
}

async function hashPassword(password, salt) {
  const enc = new TextEncoder();
  const baseKey = await crypto.subtle.importKey(
    "raw",
    enc.encode(password),
    "PBKDF2",
    false,
    ["deriveBits"]
  );
  const bits = await crypto.subtle.deriveBits(
    { name: "PBKDF2", salt: enc.encode(salt), iterations: 100000, hash: "SHA-256" },
    baseKey,
    256
  );
  return `pbkdf2$${toHex(bits)}`;
}

function timingSafeEqualStr(a, b) {
  if (typeof a !== "string" || typeof b !== "string" || a.length !== b.length) return false;
  let diff = 0;
  for (let i = 0; i < a.length; i++) diff |= a.charCodeAt(i) ^ b.charCodeAt(i);
  return diff === 0;
}

async function verifyPassword(password, salt, storedHash) {
  if (storedHash.startsWith("pbkdf2$")) {
    const candidate = await hashPassword(password, salt);
    return { ok: timingSafeEqualStr(candidate, storedHash), needsUpgrade: false };
  }
  const legacy = await hashPasswordLegacy(password, salt);
  return { ok: timingSafeEqualStr(legacy, storedHash), needsUpgrade: true };
}

async function sha256Hex(value) {
  const digest = await crypto.subtle.digest("SHA-256", new TextEncoder().encode(String(value || "")));
  return toHex(digest);
}

async function signPayloadToken(payloadObj, secret) {
  const enc = new TextEncoder();
  const payload = toBase64Url(enc.encode(JSON.stringify(payloadObj)));
  const key = await crypto.subtle.importKey(
    "raw",
    enc.encode(secret),
    { name: "HMAC", hash: "SHA-256" },
    false,
    ["sign"]
  );
  const sig = await crypto.subtle.sign("HMAC", key, enc.encode(payload));
  return `${payload}.${toBase64Url(new Uint8Array(sig))}`;
}

async function createToken(userId, secret) {
  const sessionId = crypto.randomUUID();
  const token = await signPayloadToken({ uid: userId, sid: sessionId, iat: Date.now() }, secret);
  return { token, sessionId };
}

async function verifyToken(token, secret) {
  if (!token || typeof token !== "string") return null;
  const parts = token.split(".");
  if (parts.length !== 2) return null;
  const [payload, sig] = parts;
  const enc = new TextEncoder();
  const key = await crypto.subtle.importKey(
    "raw",
    enc.encode(secret),
    { name: "HMAC", hash: "SHA-256" },
    false,
    ["verify"]
  );
  const ok = await crypto.subtle.verify("HMAC", key, fromBase64Url(sig), enc.encode(payload));
  if (!ok) return null;
  try {
    const decoded = new TextDecoder().decode(fromBase64Url(payload));
    return JSON.parse(decoded);
  } catch {
    return null;
  }
}

export default {
  async fetch(request, env) {
    if (request.method === "OPTIONS") {
      return new Response(null, { status: 204, headers: CORS_HEADERS });
    }
    const reqUrl = new URL(request.url);
    if (request.method === "GET" && (reqUrl.pathname === "/" || reqUrl.pathname === "/index.html")) {
      return new Response(WEB_HTML_RENDERED, {
        status: 200,
        headers: {
          "Content-Type": "text/html; charset=utf-8",
          "Cache-Control": "no-store"
        }
      });
    }
    const immutableAsset = (request.method === "GET" || request.method === "HEAD") ? IMMUTABLE_ASSETS.get(reqUrl.pathname) : null;
    if (immutableAsset) {
      const inm = request.headers.get("If-None-Match");
      const assetHeaders = {
        "Content-Type": immutableAsset.contentType,
        "Cache-Control": "public, max-age=31536000, immutable",
        "ETag": immutableAsset.etag,
        "Vary": "Accept-Encoding",
        ...CORS_HEADERS
      };
      const normTag = (t) => String(t || "").trim().replace(/^W\//i, "");
      if (inm && inm.split(",").map(normTag).includes(normTag(immutableAsset.etag))) {
        return new Response(null, { status: 304, headers: assetHeaders });
      }
      return new Response(request.method === "HEAD" ? null : immutableAsset.body, {
        status: 200,
        headers: assetHeaders
      });
    }
    if (request.method === "GET" && (reqUrl.pathname === "/admin" || reqUrl.pathname === "/admin/")) {
      return new Response(ADMIN_HTML, {
        status: 200,
        headers: {
          "Content-Type": "text/html; charset=utf-8",
          "Cache-Control": "no-store"
        }
      });
    }
    if (request.method === "GET" && reqUrl.pathname === "/manifest.json") {
      const manifest = {
        name: "Zager — Nhắn tin & Gọi Video",
        short_name: "Zager",
        start_url: "/",
        display: "standalone",
        background_color: "#0b0d10",
        theme_color: "#22d3ee",
        orientation: "portrait",
        icons: [
          { src: "/icon.svg", sizes: "any", type: "image/svg+xml", purpose: "any maskable" }
        ]
      };
      return new Response(JSON.stringify(manifest), {
        status: 200,
        headers: { "Content-Type": "application/manifest+json; charset=utf-8", "Cache-Control": "public, max-age=3600" }
      });
    }
    if (request.method === "GET" && reqUrl.pathname === "/icon.svg") {
      const svg = `<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 512 512"><defs><linearGradient id="g" x1="0" y1="0" x2="1" y2="1"><stop offset="0%" stop-color="#22d3ee"/><stop offset="100%" stop-color="#6366f1"/></linearGradient></defs><rect width="512" height="512" rx="120" fill="url(#g)"/><text x="50%" y="54%" dominant-baseline="middle" text-anchor="middle" font-family="system-ui,sans-serif" font-weight="900" font-size="300" fill="#071014">Z</text></svg>`;
      return new Response(svg, {
        status: 200,
        headers: { "Content-Type": "image/svg+xml", "Cache-Control": "public, max-age=86400" }
      });
    }
    if (request.method === "GET" && reqUrl.pathname === "/sw.js") {
      return new Response(SW_JS, {
        status: 200,
        headers: { "Content-Type": "application/javascript; charset=utf-8", "Cache-Control": "no-cache" }
      });
    }
    if (request.method === "GET" && reqUrl.pathname === "/activity_v13.js") {
      const inm = request.headers.get("If-None-Match");
      const etag = `"${WEB_ACT_HASH}"`;
      const headers = {
        "Content-Type": "application/javascript; charset=utf-8",
        "Cache-Control": "no-cache",
        "ETag": etag,
        ...CORS_HEADERS
      };
      const normTag = (t) => String(t || "").trim().replace(/^W\//i, "");
      if (inm && inm.split(",").map(normTag).includes(normTag(etag))) {
        return new Response(null, { status: 304, headers });
      }
      return new Response(ACTIVITY_WEB_JS, { status: 200, headers });
    }
    if (request.method === "GET" && reqUrl.pathname === "/api/activities/presets") {
      return new Response(JSON.stringify({ ok: true, ...getActivityPresetsPayload() }), {
        status: 200,
        headers: {
          "Content-Type": "application/json; charset=utf-8",
          "Cache-Control": "public, max-age=3600",
          ...CORS_HEADERS
        }
      });
    }
    if (request.method === "GET" && reqUrl.pathname === "/watch-embed") {
      const rawVid = String(reqUrl.searchParams.get("vid") || "").trim();
      const vid = /^[a-zA-Z0-9_-]{11}$/.test(rawVid) ? rawVid : "";
      const startSec = Math.max(0, Math.min(86400, Math.floor(Number(reqUrl.searchParams.get("start") || 0) || 0)));
      const play = reqUrl.searchParams.get("play") === "0" ? 0 : 1;
      const origin = reqUrl.origin;
      const html = `<!doctype html>
<html lang="vi">
<head>
<meta charset="utf-8" />
<meta name="viewport" content="width=device-width,initial-scale=1,maximum-scale=1,user-scalable=no" />
<meta name="referrer" content="strict-origin-when-cross-origin" />
<style>
  *{box-sizing:border-box}
  html,body,#player{margin:0;padding:0;width:100%;height:100%;background:#000;overflow:hidden;font-family:system-ui,-apple-system,sans-serif;color:#f1f5f9}
  #err{display:none;position:fixed;inset:0;background:rgba(11,15,25,.95);padding:16px;flex-direction:column;align-items:center;justify-content:center;text-align:center;gap:10px}
  #err a{display:inline-block;padding:8px 14px;border-radius:999px;background:#ef4444;color:#fff;text-decoration:none;font-weight:700;font-size:13px}
</style>
</head>
<body>
<div id="player"></div>
<div id="err"><div id="err-msg">Không phát được video này</div><a id="err-link" href="https://www.youtube.com/watch?v=${vid}" target="_blank" rel="noopener">Mở trên YouTube</a></div>
<script>
  var CUR_VID=${JSON.stringify(vid)};
  var CUR_START=${startSec};
  var CUR_PLAY=${play};
  var ORIGIN=${JSON.stringify(origin)};
  var player=null,ready=false,pending=null,timer=null,lastPosSec=0,lastTickWall=0,suppressEchoUntil=0,lastStateCode=-1;
  function notify(fn,a,b,c){
    try{
      if(window.ZagerWP&&typeof window.ZagerWP[fn]==='function'){
        if(c!==undefined)window.ZagerWP[fn](a,b,c);
        else if(b!==undefined)window.ZagerWP[fn](a,b);
        else if(a!==undefined)window.ZagerWP[fn](a);
        else window.ZagerWP[fn]();
      }
    }catch(e){}
    try{
      if(window.parent&&window.parent!==window){
        window.parent.postMessage({source:'ZagerWP',event:fn,a:a,b:b,c:c},'*');
      }
    }catch(e){}
  }
  function showErr(code){
    var m='Không phát được video (mã '+code+')';
    if(code===101||code===150)m='Chủ kênh chặn phát nhúng — hãy mở trên YouTube hoặc chọn video khác';
    else if(code===153)m='YouTube từ chối nhúng (lỗi 153) — mở trực tiếp trên YouTube';
    else if(code===100)m='Video không tồn tại hoặc đang ẩn';
    else if(code===2)m='ID video không hợp lệ';
    document.getElementById('err-msg').textContent=m;
    document.getElementById('err-link').href='https://www.youtube.com/watch?v='+encodeURIComponent(CUR_VID);
    document.getElementById('err').style.display='flex';
    notify('onError',Number(code||-1));
  }
  function hideErr(){document.getElementById('err').style.display='none';}
  function guardEcho(ms){suppressEchoUntil=Date.now()+(ms||2200);}
  function loadVid(id,sec,auto,rate){
    if(!id)return;
    CUR_VID=id;
    hideErr();
    guardEcho(3000);
    if(!ready||!player){pending={id:id,sec:sec||0,auto:auto?1:0,rate:rate||1};return;}
    try{
      lastPosSec=Math.max(0,sec||0);
      lastTickWall=Date.now();
      if(auto)player.loadVideoById({videoId:id,startSeconds:lastPosSec});
      else player.cueVideoById({videoId:id,startSeconds:lastPosSec});
      if(rate&&player.setPlaybackRate)player.setPlaybackRate(Number(rate));
    }catch(e){showErr(-2);}
  }
  function setPlay(p){
    if(!ready||!player)return;
    guardEcho(2200);
    try{if(p)player.playVideo();else player.pauseVideo();}catch(e){}
  }
  function seekMs(ms){
    if(!ready||!player)return;
    guardEcho(2200);
    try{
      var s=Math.max(0,(ms||0)/1000);
      lastPosSec=s;
      lastTickWall=Date.now();
      player.seekTo(s,true);
    }catch(e){}
  }
  function setRate(r){
    if(!ready||!player)return;
    guardEcho(1800);
    try{if(player.setPlaybackRate)player.setPlaybackRate(Number(r)||1);}catch(e){}
  }
  function setVol(v){
    if(!ready||!player)return;
    try{if(player.unMute)player.unMute();if(player.setVolume)player.setVolume(Math.round(Math.max(0,Math.min(1,v))*100));}catch(e){}
  }
  window.addEventListener('message',function(ev){
    var d=ev&&ev.data;
    if(!d||d.target!=='ZagerWP')return;
    if(d.cmd==='loadVid')loadVid(d.vid,d.sec,d.auto,d.rate);
    else if(d.cmd==='setPlay')setPlay(Boolean(d.play));
    else if(d.cmd==='seekMs')seekMs(Number(d.ms||0));
    else if(d.cmd==='setRate')setRate(Number(d.rate||1));
    else if(d.cmd==='setVol')setVol(Number(d.vol||1));
  });
  function onYouTubeIframeAPIReady(){
    if(!CUR_VID){showErr(2);return;}
    try{
      player=new YT.Player('player',{
        width:'100%',
        height:'100%',
        videoId:CUR_VID,
        host:'https://www.youtube.com',
        playerVars:{
          autoplay:CUR_PLAY,
          playsinline:1,
          controls:1,
          rel:0,
          modestbranding:1,
          fs:1,
          start:CUR_START,
          enablejsapi:1,
          origin:ORIGIN,
          widget_referrer:ORIGIN
        },
        events:{
          onReady:function(){
            ready=true;
            hideErr();
            lastPosSec=CUR_START;
            lastTickWall=Date.now();
            notify('onReady');
            if(pending){var x=pending;pending=null;loadVid(x.id,x.sec,x.auto,x.rate);}
            else if(CUR_PLAY===1){try{player.playVideo();}catch(e){}}
            if(timer)clearInterval(timer);
            timer=setInterval(function(){
              if(!ready||!player)return;
              try{
                var cur=Math.max(0,player.getCurrentTime()||0);
                var dur=Math.max(0,player.getDuration()||0);
                var now=Date.now();
                var rate=(player.getPlaybackRate&&player.getPlaybackRate())||1;
                var wallDelta=lastTickWall>0?(now-lastTickWall)/1000:0;
                var st=(player.getPlayerState&&player.getPlayerState());
                if(now>suppressEchoUntil&&lastTickWall>0&&wallDelta<3){
                  var expected=lastPosSec+(st===1?wallDelta*rate:0);
                  if(Math.abs(cur-expected)>2.4){
                    notify('onSeek',Math.round(cur*1000));
                  }
                }
                lastPosSec=cur;
                lastTickWall=now;
                notify('onTime',Math.round(cur*1000),Math.round(dur*1000));
              }catch(e){}
            },600);
          },
          onStateChange:function(ev){
            var s=Number(ev.data);
            var pos=0,dur=0;
            try{pos=Math.max(0,Math.round((player.getCurrentTime()||0)*1000));dur=Math.max(0,Math.round((player.getDuration()||0)*1000));}catch(e){}
            var isEcho=Date.now()<suppressEchoUntil;
            if(s!==lastStateCode){
              lastStateCode=s;
              if(s===1||s===2){
                notify('onState',isEcho?-s:s,pos,dur);
              }else{
                notify('onState',s,pos,dur);
              }
            }
            if(s===0)notify('onEnded');
          },
          onPlaybackRateChange:function(ev){
            if(Date.now()<suppressEchoUntil)return;
            try{
              var pos=Math.max(0,Math.round((player.getCurrentTime()||0)*1000));
              notify('onRate',Number(ev.data||1),pos);
            }catch(e){}
          },
          onError:function(ev){showErr(Number(ev&&ev.data||-1));}
        }
      });
    }catch(e){showErr(-99);}
  }
</script>
<script src="https://www.youtube.com/iframe_api" onerror="showErr(-3)"></script>
</body>
</html>`;
      return new Response(html, {
        status: 200,
        headers: {
          "Content-Type": "text/html; charset=utf-8",
          "Referrer-Policy": "strict-origin-when-cross-origin",
          "X-Content-Type-Options": "nosniff",
          "Cache-Control": "public, max-age=300"
        }
      });
    }
    if (request.method === "GET" && reqUrl.pathname === "/api/diag") {
      return jsonResponse({
        ok: true,
        hasHub: Boolean(env.ZAGER_HUB),
        hasSecret: Boolean(env.ZAGER_SECRET),
        hasAdminSecret: Boolean(env.ADMIN_SECRET),
        hasR2: Boolean(env.ZAGER_R2),
        timestamp: Date.now()
      });
    }
    if (request.method === "GET" && (reqUrl.pathname === "/api/music/search" || reqUrl.pathname === "/api/music/youtube")) {
      const authHeader = request.headers.get("Authorization") || "";
      const tok = authHeader.startsWith("Bearer ") ? authHeader.slice(7).trim() : (reqUrl.searchParams.get("token") || "");
      const td = env.ZAGER_SECRET ? await verifyToken(tok, env.ZAGER_SECRET) : null;
      if (!td?.uid) return jsonResponse({ error: "Phiên đăng nhập không hợp lệ" }, 401);
      if (reqUrl.pathname === "/api/music/search") {
        const q = String(reqUrl.searchParams.get("q") || "").trim().slice(0, 80);
        if (!q) return jsonResponse({ tracks: [] });
        let lastErr = "";
        try {
          for (const countryParam of ["&country=VN", ""]) {
            try {
              const apiUrl = `https://itunes.apple.com/search?term=${encodeURIComponent(q)}&entity=song&limit=12${countryParam}`;
              const resp = await fetch(apiUrl, { headers: { "User-Agent": "Mozilla/5.0 ZagerServer/11.0", "Accept": "application/json" } });
              if (!resp.ok) { lastErr = `iTunes HTTP ${resp.status}`; continue; }
              const data = await resp.json();
              const tracks = (Array.isArray(data.results) ? data.results : [])
                .filter((r) => r.previewUrl && r.trackName)
                .map((r) => ({
                  id: String(r.trackId || ""),
                  title: String(r.trackName || "").slice(0, 80),
                  artist: String(r.artistName || "").slice(0, 80),
                  artworkUrl: String(r.artworkUrl100 || r.artworkUrl60 || "").replace(/^http:/i, "https:"),
                  previewUrl: String(r.previewUrl || "").replace(/^http:/i, "https:")
                }));
              if (tracks.length) return jsonResponse({ tracks, source: "itunes" });
            } catch (e) { lastErr = String(e?.message || e || "iTunes error"); }
          }
          try {
            const dzResp = await fetch(`https://api.deezer.com/search?q=${encodeURIComponent(q)}&limit=12`, {
              headers: { "User-Agent": "Mozilla/5.0 ZagerServer/11.0", "Accept": "application/json" }
            });
            if (dzResp.ok) {
              const dzData = await dzResp.json();
              const tracks = (Array.isArray(dzData.data) ? dzData.data : [])
                .filter((r) => r.preview && r.title)
                .map((r) => ({
                  id: `dz_${r.id || ""}`,
                  title: String(r.title || "").slice(0, 80),
                  artist: String(r.artist?.name || "").slice(0, 80),
                  artworkUrl: String(r.album?.cover_medium || r.album?.cover_small || "").replace(/^http:/i, "https:"),
                  previewUrl: String(r.preview || "").replace(/^http:/i, "https:")
                }));
              if (tracks.length) return jsonResponse({ tracks, source: "deezer" });
            } else lastErr = lastErr || `Deezer HTTP ${dzResp.status}`;
          } catch (e) { lastErr = lastErr || String(e?.message || e || "Deezer error"); }
          return jsonResponse({ tracks: [], ...(lastErr ? { warning: lastErr } : {}) });
        } catch (e) {
          return jsonResponse({ tracks: [], error: `Không tìm được nhạc (${String(e?.message || lastErr || "network")})` }, 502);
        }
      }
      // /api/music/youtube
      const q = String(reqUrl.searchParams.get("q") || "").trim().slice(0, 100);
      if (!q) return jsonResponse({ tracks: [] });
      const parseDur = (txt) => {
        const parts = String(txt || "").split(":").map((n) => Number(n));
        if (parts.some((n) => !Number.isFinite(n))) return 0;
        if (parts.length === 3) return parts[0] * 3600 + parts[1] * 60 + parts[2];
        if (parts.length === 2) return parts[0] * 60 + parts[1];
        return 0;
      };
      const directMatch = q.match(/(?:youtube\.com\/(?:watch\?.*?v=|shorts\/|embed\/)|youtu\.be\/)([a-zA-Z0-9_-]{11})/i);
      if (directMatch) {
        const vid = directMatch[1];
        let title = "Video YouTube";
        let artist = "YouTube";
        try {
          const oe = await fetch(`https://www.youtube.com/oembed?url=https://www.youtube.com/watch?v=${vid}&format=json`);
          if (oe.ok) {
            const oj = await oe.json();
            if (oj.title) title = String(oj.title).slice(0, 100);
            if (oj.author_name) artist = String(oj.author_name).slice(0, 80);
          }
        } catch {}
        return jsonResponse({
          tracks: [{ id: vid, title, artist, artworkUrl: `https://i.ytimg.com/vi/${vid}/hqdefault.jpg`, sourceType: "youtube", youtubeId: vid, previewUrl: "", fileId: "", durationSec: 0 }],
          source: "youtube_url"
        });
      }
      let lastErr = "";
      try {
        const ytResp = await fetch(`https://www.youtube.com/results?search_query=${encodeURIComponent(q)}&hl=vi&gl=VN`, {
          headers: { "User-Agent": "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36", "Accept-Language": "vi-VN,vi;q=0.9,en;q=0.8" }
        });
        if (ytResp.ok) {
          const html = await ytResp.text();
          const m = html.match(/var ytInitialData\s*=\s*(\{[\s\S]*?\});\s*<\/script>/);
          if (m) {
            const json = JSON.parse(m[1]);
            const sections = json?.contents?.twoColumnSearchResultsRenderer?.primaryContents?.sectionListRenderer?.contents || [];
            const tracks = [];
            for (const sec of sections) {
              for (const item of (sec?.itemSectionRenderer?.contents || [])) {
                const v = item?.videoRenderer;
                if (!v || !v.videoId) continue;
                const title = (v.title?.runs?.map((r) => r.text).join("") || v.title?.simpleText || "").trim();
                const artist = (v.ownerText?.runs?.map((r) => r.text).join("") || v.shortBylineText?.runs?.map((r) => r.text).join("") || "YouTube").trim();
                const durationSec = parseDur(v.lengthText?.simpleText || v.lengthText?.runs?.[0]?.text || "");
                if (!title || durationSec <= 0) continue;
                tracks.push({ id: String(v.videoId), title: title.slice(0, 100), artist: artist.slice(0, 80), artworkUrl: `https://i.ytimg.com/vi/${v.videoId}/hqdefault.jpg`, sourceType: "youtube", youtubeId: String(v.videoId), previewUrl: "", fileId: "", durationSec });
                if (tracks.length >= 12) break;
              }
              if (tracks.length >= 12) break;
            }
            if (tracks.length) return jsonResponse({ tracks, source: "youtube" });
          } else lastErr = "Không đọc được kết quả YouTube";
        } else lastErr = `YouTube HTTP ${ytResp.status}`;
      } catch (e) { lastErr = String(e?.message || e); }
      for (const host of ["https://pipedapi.kavin.rocks", "https://api.piped.private.coffee"]) {
        try {
          const pr = await fetch(`${host}/search?q=${encodeURIComponent(q)}&filter=videos`, { headers: { "Accept": "application/json" } });
          if (!pr.ok) continue;
          const pj = await pr.json();
          const tracks = (Array.isArray(pj.items) ? pj.items : []).map((it) => {
            const idMatch = String(it.url || "").match(/v=([a-zA-Z0-9_-]{11})/);
            if (!idMatch) return null;
            const vid = idMatch[1];
            return { id: vid, title: String(it.title || "").slice(0, 100), artist: String(it.uploaderName || "YouTube").slice(0, 80), artworkUrl: `https://i.ytimg.com/vi/${vid}/hqdefault.jpg`, sourceType: "youtube", youtubeId: vid, previewUrl: "", fileId: "", durationSec: Math.max(0, Number(it.duration || 0)) };
          }).filter(Boolean).slice(0, 12);
          if (tracks.length) return jsonResponse({ tracks, source: "piped" });
        } catch {}
      }
      return jsonResponse({ tracks: [], warning: lastErr || "Không tìm thấy video YouTube phù hợp — thử dán trực tiếp link YouTube" });
    }
    if (request.method === "GET" && reqUrl.pathname === "/api/music/lyrics") {
      const authHeader = request.headers.get("Authorization") || "";
      const tok = authHeader.startsWith("Bearer ") ? authHeader.slice(7).trim() : (reqUrl.searchParams.get("token") || "");
      const td = env.ZAGER_SECRET ? await verifyToken(tok, env.ZAGER_SECRET) : null;
      if (!td?.uid) return jsonResponse({ error: "Phiên đăng nhập không hợp lệ" }, 401);
      const rawTitle = String(reqUrl.searchParams.get("title") || "").trim().slice(0, 120);
      const rawArtist = String(reqUrl.searchParams.get("artist") || "").trim().slice(0, 80);
      const dur = Math.max(0, Math.round(Number(reqUrl.searchParams.get("duration") || 0)));
      if (!rawTitle) return jsonResponse({ syncedLyrics: "", plainLyrics: "", trackName: "", artistName: "" });
      const cleanStr = (s) => String(s || "")
        .replace(/[\(\[](official\s*(music\s*)?video|official\s*audio|lyric(s)?(\s*video)?|mv|m\/v|hd|4k|audio|prod\.?[^\)\]]*|ft\.?[^\)\]]*|feat\.?[^\)\]]*)[\)\]]/gi, "")
        .replace(/\|.*$/g, "")
        .replace(/\s+-\s+(official|lyrics|mv).*$/gi, "")
        .replace(/\s+/g, " ")
        .trim();
      const title = cleanStr(rawTitle) || rawTitle;
      const artist = cleanStr(rawArtist).replace(/\s*(official|vevo|music|topic)\s*$/i, "").trim();
      const ua = { "User-Agent": "ZagerApp/12.0 (https://zager-server.24hpage.workers.dev)", "Accept": "application/json" };
      const pickBest = (data) => {
        if (!data) return null;
        return {
          syncedLyrics: String(data.syncedLyrics || ""),
          plainLyrics: String(data.plainLyrics || ""),
          trackName: String(data.trackName || title),
          artistName: String(data.artistName || artist)
        };
      };
      try {
        // 1. Exact get if artist available
        if (artist) {
          const gp = new URLSearchParams({ track_name: title, artist_name: artist });
          if (dur > 10) gp.set("duration", String(dur));
          const r1 = await fetch(`https://lrclib.net/api/get?${gp.toString()}`, { headers: ua });
          if (r1.ok) {
            const j1 = await r1.json();
            if (j1?.syncedLyrics || j1?.plainLyrics) return jsonResponse(pickBest(j1));
          }
        }
        // 2. Search fallback with title + artist, then title only
        const queries = [artist ? `${title} ${artist}` : title, title];
        for (const qStr of [...new Set(queries)]) {
          const r2 = await fetch(`https://lrclib.net/api/search?q=${encodeURIComponent(qStr)}`, { headers: ua });
          if (!r2.ok) continue;
          const arr = await r2.json();
          if (!Array.isArray(arr) || !arr.length) continue;
          const withSynced = arr.find((x) => x.syncedLyrics);
          const best = withSynced || arr.find((x) => x.plainLyrics);
          if (best) return jsonResponse(pickBest(best));
        }
      } catch {}
      return jsonResponse({ syncedLyrics: "", plainLyrics: "", trackName: title, artistName: artist });
    }
    // Route all requests to a single global SQLite-backed Durable Object
    try {
      const id = env.ZAGER_HUB.idFromName("global-hub");
      const stub = env.ZAGER_HUB.get(id);
      return await stub.fetch(request);
    } catch (err) {
      const msg = String(err?.message || err);
      const isQuota = /exceeded allowed rows|quota|free tier/i.test(msg);
      return jsonResponse({
        ok: false,
        error: isQuota
          ? "Server Cloudflare tạm đạt giới hạn đọc SQLite miễn phí hôm nay (tự mở lại lúc 07:00 sáng VN / 00:00 UTC, hoặc nâng cấp gói Workers Paid $5/tháng)."
          : "ZagerHub lỗi runtime",
        name: err?.name || "Error",
        message: msg,
        quotaExceeded: isQuota
      }, isQuota ? 503 : 500);
    }
  }
};

export class ZagerHub extends DurableObject {
  constructor(ctx, env) {
    super(ctx, env);
    this.ctx = ctx;
    this.env = env;
    this.rawSql = ctx.storage.sql;
    this.startedAt = Date.now();
    this.sqlStats = {
      totalRequests: 0,
      totalQueries: 0,
      totalRowsRead: 0,
      totalRowsWritten: 0,
      byRoute: new Map()
    };
    this._activeRoute = null;
    const self = this;
    const getRouteBucket = (route) => {
      let entry = self.sqlStats.byRoute.get(route);
      if (!entry) {
        if (self.sqlStats.byRoute.size > 200) self.sqlStats.byRoute.clear();
        entry = { route, requests: 0, queries: 0, rowsRead: 0, rowsWritten: 0 };
        self.sqlStats.byRoute.set(route, entry);
      }
      return entry;
    };
    this.sql = {
      exec(query, ...params) {
        const route = self._activeRoute || "internal";
        self.sqlStats.totalQueries += 1;
        const entry = getRouteBucket(route);
        entry.queries += 1;
        const cursor = self.rawSql.exec(query, ...params);
        let lastR = 0;
        let lastW = 0;
        const flush = () => {
          const curR = Number(cursor.rowsRead || 0);
          const curW = Number(cursor.rowsWritten || 0);
          const deltaR = curR > lastR ? curR - lastR : 0;
          const deltaW = curW > lastW ? curW - lastW : 0;
          if (deltaR || deltaW) {
            lastR = curR;
            lastW = curW;
            self.sqlStats.totalRowsRead += deltaR;
            self.sqlStats.totalRowsWritten += deltaW;
            entry.rowsRead += deltaR;
            entry.rowsWritten += deltaW;
          }
        };
        flush();
        return new Proxy(cursor, {
          get(target, prop) {
            if (prop === "toArray") {
              return () => {
                try { return target.toArray(); } finally { flush(); }
              };
            }
            if (prop === "one") {
              return () => {
                try { return target.one(); } finally { flush(); }
              };
            }
            if (prop === "raw") {
              return () => {
                const it = target.raw();
                return {
                  [Symbol.iterator]() { return this; },
                  next() {
                    try { return it.next(); } finally { flush(); }
                  }
                };
              };
            }
            if (prop === Symbol.iterator) {
              return () => {
                const it = target[Symbol.iterator]();
                return {
                  [Symbol.iterator]() { return this; },
                  next() {
                    try { return it.next(); } finally { flush(); }
                  }
                };
              };
            }
            const val = target[prop];
            return typeof val === "function" ? val.bind(target) : val;
          }
        });
      }
    };
    if (!env.ZAGER_SECRET) throw new Error("Thiếu Cloudflare Worker secret ZAGER_SECRET");
    this.secret = env.ZAGER_SECRET;
    this.adminSecret = env.ADMIN_SECRET || "";
    this.fcmServiceAccount = env.FCM_SERVICE_ACCOUNT_JSON || null;
    this.fcmAccessToken = null;
    this.fcmAccessTokenExpiresAt = 0;
    this.envVapid = (env.VAPID_PUBLIC_KEY && env.VAPID_PRIVATE_KEY)
      ? { publicKey: env.VAPID_PUBLIC_KEY, privateJwk: env.VAPID_PRIVATE_KEY, subject: env.VAPID_SUBJECT || "mailto:admin@zager.app" }
      : null;
    this.vapidConfigCache = null;
    this.webPushUserEmpty = new Set();
    this.fcmTokenCache = new Map();
    this.lastPushDiag = new Map();
    this.loginAttempts = new Map();
    this.rateBuckets = new Map();
    this.r2Migrating = new Set();
    this.fileAccessCache = new Map();
    this.fileMetaCache = new Map();
    this.userCache = new Map();
    this.sessionCache = new Map();
    this.friendIdsCache = new Map();
    this.blockedSetCache = new Map();
    this.serverConfigCache = null;
    this.usersCountCache = null;
    this.adminOverviewCache = null;
    this.nextScheduledAt = null;
    this.lastPresenceWrite = new Map();
    this.lastNotesCleanupAt = 0;
    this.schemaReady = false;
    try {
      this.initSchema();
    } catch (e) {
      console.error("initSchema skipped:", e?.message || e);
    }
  }

  checkLoginRateLimit(key) {
    const now = Date.now();
    const windowMs = 15 * 60 * 1000;
    const maxAttempts = 10;
    const entry = this.loginAttempts.get(key);
    if (!entry || now > entry.resetAt) return { allowed: true };
    if (entry.count >= maxAttempts) {
      const retrySeconds = Math.ceil((entry.resetAt - now) / 1000);
      return { allowed: false, retrySeconds };
    }
    return { allowed: true };
  }

  recordLoginFailure(key) {
    const now = Date.now();
    const windowMs = 15 * 60 * 1000;
    const entry = this.loginAttempts.get(key);
    if (!entry || now > entry.resetAt) {
      this.loginAttempts.set(key, { count: 1, resetAt: now + windowMs });
    } else {
      entry.count += 1;
    }
    if (this.loginAttempts.size > 2000) {
      for (const [k, v] of this.loginAttempts) {
        if (now > v.resetAt) this.loginAttempts.delete(k);
      }
    }
  }

  clearLoginFailures(key) {
    this.loginAttempts.delete(key);
  }

  checkGlobalRateLimit(key, maxRequests, windowMs = 60_000) {
    const now = Date.now();
    let b = this.rateBuckets.get(key);
    if (!b || now >= b.winStart + windowMs * 2) {
      b = { winStart: now, curr: 0, prev: 0 };
      this.rateBuckets.set(key, b);
    } else if (now >= b.winStart + windowMs) {
      b.prev = b.curr;
      b.curr = 0;
      b.winStart = now - ((now - b.winStart) % windowMs);
    }
    const elapsed = Math.max(0, Math.min(windowMs, now - b.winStart));
    const weight = 1 - elapsed / windowMs;
    const estimate = b.curr + b.prev * weight;
    if (estimate >= maxRequests) {
      const retrySeconds = Math.max(1, Math.ceil((b.winStart + windowMs - now) / 1000));
      return { allowed: false, retrySeconds };
    }
    b.curr += 1;
    if (this.rateBuckets.size > 4000) {
      const cutoff = now - windowMs * 2;
      for (const [k, v] of this.rateBuckets) {
        if (v.winStart < cutoff) this.rateBuckets.delete(k);
      }
    }
    return { allowed: true };
  }

  resolveRateLimitRule(method, pathname) {
    if (pathname === "/ws") return { bucket: "ws", max: 40, windowMs: 60_000 };
    if (pathname === "/api/login" || pathname === "/api/register" || pathname === "/api/admin/login" || pathname.startsWith("/api/auth/qr/")) {
      return { bucket: "auth", max: 25, windowMs: 60_000 };
    }
    if (pathname === "/api/files/chunk") return { bucket: "file_chunk", max: 180, windowMs: 60_000 };
    if (pathname === "/api/files/init" || pathname === "/api/files/complete") return { bucket: "file_meta", max: 40, windowMs: 60_000 };
    if (method === "POST" && (
      pathname === "/api/messages" ||
      /^\/api\/groups\/[^/]+\/messages$/.test(pathname) ||
      pathname === "/api/notes" ||
      pathname === "/api/profile/posts"
    )) {
      return { bucket: "write_heavy", max: 60, windowMs: 60_000 };
    }
    if (pathname.startsWith("/api/music/") || pathname === "/api/link-preview") {
      return { bucket: "ext_fetch", max: 45, windowMs: 60_000 };
    }
    if (pathname === "/api/push/web/subscribe" || pathname === "/api/push/web/unsubscribe" || pathname === "/api/push/register" || pathname === "/api/push/unregister") {
      return { bucket: "push_reg", max: 30, windowMs: 60_000 };
    }
    if (pathname === "/api/push/test") {
      return { bucket: "push_test", max: 10, windowMs: 60_000 };
    }
    if (pathname.startsWith("/api/")) return { bucket: "api_default", max: 240, windowMs: 60_000 };
    return null;
  }

  invalidateBlockedCache(userId) {
    if (!userId) this.blockedSetCache.clear();
    else this.blockedSetCache.delete(userId);
  }

  invalidateFriendCache(u1, u2) {
    if (!u1 && !u2) { this.friendIdsCache.clear(); return; }
    if (u1) this.friendIdsCache.delete(u1);
    if (u2) this.friendIdsCache.delete(u2);
  }

  isBlocked(userId, blockedId) {
    if (!userId || !blockedId) return false;
    const now = Date.now();
    let entry = this.blockedSetCache.get(userId);
    if (!entry || entry.exp <= now) {
      const rows = this.sql
        .exec("SELECT blocked_id FROM blocked_users WHERE user_id = ?", userId)
        .toArray();
      if (this.blockedSetCache.size > 1000) this.blockedSetCache.clear();
      entry = { set: new Set(rows.map((r) => r.blocked_id)), exp: now + 60_000 };
      this.blockedSetCache.set(userId, entry);
    }
    return entry.set.has(blockedId);
  }

  sanitizeListenTrack(raw) {
    if (!raw || typeof raw !== "object") return null;
    const sourceType = ["youtube", "file", "itunes"].includes(raw.sourceType) ? raw.sourceType : (raw.youtubeId ? "youtube" : (raw.fileId ? "file" : "itunes"));
    const youtubeId = String(raw.youtubeId || "").replace(/[^a-zA-Z0-9_-]/g, "").slice(0, 20);
    const fileId = String(raw.fileId || "").trim().slice(0, 80);
    const rawPrev = String(raw.previewUrl || "").trim().slice(0, 500);
    const previewUrl = /^https:\/\//i.test(rawPrev) || rawPrev.startsWith("/api/files/") ? rawPrev : "";
    const rawArt = String(raw.artworkUrl || "").trim().slice(0, 500);
    const artworkUrl = /^https:\/\//i.test(rawArt) ? rawArt : (youtubeId ? `https://i.ytimg.com/vi/${youtubeId}/hqdefault.jpg` : "");
    const title = String(raw.title || "").trim().slice(0, 100);
    if (!title && !youtubeId && !fileId && !previewUrl) return null;
    return {
      id: String(raw.id || youtubeId || fileId || crypto.randomUUID()).slice(0, 80),
      title: title || "Bài hát",
      artist: String(raw.artist || "").trim().slice(0, 80),
      artworkUrl,
      sourceType,
      youtubeId,
      fileId,
      previewUrl,
      durationSec: Math.max(0, Math.min(36000, Math.round(Number(raw.durationSec || 0)))),
      votes: Array.isArray(raw.votes) ? [...new Set(raw.votes.map((v) => String(v)).filter(Boolean))].slice(0, 100) : [],
      addedBy: String(raw.addedBy || "").trim().slice(0, 60)
    };
  }

  ensureMusicRoomsLoaded() {
    if (this.musicRoomsLoaded) return;
    if (!this.musicRooms) this.musicRooms = new Map();
    try {
      this.sql.exec("SELECT 1 FROM music_rooms LIMIT 1");
    } catch {
      try {
        this.sql.exec(`
          CREATE TABLE IF NOT EXISTS music_rooms (
            room_key TEXT PRIMARY KEY,
            group_id TEXT,
            room_json TEXT NOT NULL,
            updated_at INTEGER NOT NULL
          );
        `);
      } catch {}
    }
    try {
      const now = Date.now();
      const rows = this.sql.exec("SELECT room_key, room_json, updated_at FROM music_rooms").toArray();
      const expired = [];
      for (const row of rows) {
        if (now - Number(row.updated_at || 0) > 6 * 3600 * 1000) {
          expired.push(row.room_key);
          continue;
        }
        try {
          const parsed = JSON.parse(row.room_json);
          if (parsed && parsed.roomKey && parsed.currentTrack) this.musicRooms.set(parsed.roomKey, parsed);
        } catch {
          expired.push(row.room_key);
        }
      }
      for (const k of expired) {
        try { this.sql.exec("DELETE FROM music_rooms WHERE room_key = ?", k); } catch {}
      }
    } catch {}
    this.musicRoomsLoaded = true;
  }

  persistMusicRoom(room) {
    if (!room || !room.roomKey) return;
    try {
      this.sql.exec(
        "INSERT INTO music_rooms (room_key, group_id, room_json, updated_at) VALUES (?, ?, ?, ?) ON CONFLICT(room_key) DO UPDATE SET group_id=excluded.group_id, room_json=excluded.room_json, updated_at=excluded.updated_at",
        room.roomKey,
        room.groupId || null,
        JSON.stringify(room),
        Number(room.updatedAt || Date.now())
      );
    } catch {}
  }

  deleteMusicRoom(roomKey) {
    if (!this.musicRooms) this.musicRooms = new Map();
    this.musicRooms.delete(roomKey);
    if (this.musicRoomListeners) this.musicRoomListeners.delete(roomKey);
    try { this.sql.exec("DELETE FROM music_rooms WHERE room_key = ?", roomKey); } catch {}
  }

  getRoomListenersList(roomKey) {
    if (!this.musicRoomListeners) this.musicRoomListeners = new Map();
    const map = this.musicRoomListeners.get(roomKey);
    if (!map) return [];
    return [...map.values()];
  }

  setRoomListener(roomKey, userObj, joined) {
    if (!this.musicRoomListeners) this.musicRoomListeners = new Map();
    if (!this.musicRoomListeners.has(roomKey)) this.musicRoomListeners.set(roomKey, new Map());
    const map = this.musicRoomListeners.get(roomKey);
    if (joined && userObj?.id) {
      map.set(userObj.id, {
        userId: userObj.id,
        displayName: userObj.display_name || "Thành viên",
        avatarFileId: userObj.avatar_file_id || null
      });
    } else if (userObj?.id) {
      map.delete(userObj.id);
    }
  }

  getProjectedMusicRoom(roomKey) {
    this.ensureMusicRoomsLoaded();
    const room = this.musicRooms.get(roomKey);
    if (!room) return null;
    const now = Date.now();
    // Auto-expire idle paused/abandoned rooms after 6h
    if (now - room.updatedAt > 6 * 3600 * 1000) {
      this.deleteMusicRoom(roomKey);
      return null;
    }
    const elapsed = room.isPlaying ? Math.max(0, now - room.updatedAt) : 0;
    const maxMs = room.currentTrack?.durationSec > 0 ? room.currentTrack.durationSec * 1000 : 36000000;
    return {
      roomKey: room.roomKey,
      groupId: room.groupId || null,
      hostUserId: room.hostUserId,
      hostName: room.hostName,
      hostOnly: Boolean(room.hostOnly),
      loopMode: ["off", "one", "all"].includes(room.loopMode) ? room.loopMode : "off",
      shuffle: Boolean(room.shuffle),
      currentTrack: room.currentTrack,
      queue: Array.isArray(room.queue) ? room.queue : [],
      listeners: this.getRoomListenersList(roomKey),
      isPlaying: Boolean(room.isPlaying),
      positionMs: Math.min(maxMs, Math.max(0, Math.round((room.positionMs || 0) + elapsed))),
      updatedAt: now
    };
  }

  getActiveRoomsForUser(userId) {
    this.ensureMusicRoomsLoaded();
    const myGroupIds = new Set(
      this.sql.exec("SELECT group_id FROM group_members WHERE user_id = ?", userId).toArray().map((r) => String(r.group_id))
    );
    const out = [];
    for (const [key, room] of this.musicRooms.entries()) {
      let allowed = false;
      if (room.groupId) allowed = myGroupIds.has(String(room.groupId));
      else if (key.startsWith("dm:")) {
        const parts = key.slice(3).split(":");
        allowed = parts.includes(String(userId));
      }
      if (!allowed) continue;
      const proj = this.getProjectedMusicRoom(key);
      if (proj) out.push(proj);
    }
    out.sort((a, b) => Number(b.updatedAt || 0) - Number(a.updatedAt || 0));
    return out;
  }

  handleListenTogether(senderId, data) {
    this.ensureMusicRoomsLoaded();
    if (!this.reactCooldown) this.reactCooldown = new Map();
    const groupId = String(data.groupId || "").trim();
    const toUserId = String(data.toUserId || "").trim();
    let roomKey = "";
    let targets = [];
    if (groupId) {
      const members = this.sql.exec("SELECT user_id FROM group_members WHERE group_id = ?", groupId).toArray().map((r) => r.user_id);
      if (!members.includes(senderId)) return;
      roomKey = `g:${groupId}`;
      targets = members;
    } else if (toUserId) {
      if (!this.areFriends(senderId, toUserId)) return;
      if (this.isBlocked(toUserId, senderId) || this.isBlocked(senderId, toUserId)) return;
      roomKey = `dm:${[senderId, toUserId].sort().join(":")}`;
      targets = [senderId, toUserId];
    } else {
      return;
    }

    const sender = this.getUserById(senderId);
    const senderName = sender ? sender.display_name : "Thành viên";
    const action = String(data.action || "play");
    const now = Date.now();
    let room = this.musicRooms.get(roomKey);

    const broadcast = (payload, includeSender = true) => {
      for (const uid of targets) {
        if (!includeSender && uid === senderId) continue;
        this.sendToUser(uid, payload);
      }
    };

    if (action === "react") {
      const prevTs = this.reactCooldown.get(senderId) || 0;
      if (now - prevTs < 150) return;
      this.reactCooldown.set(senderId, now);
      const emoji = String(data.emoji || "❤️").slice(0, 8);
      broadcast({ event: "listen_together", roomKey, groupId: groupId || null, fromUserId: senderId, fromDisplayName: senderName, action: "react", emoji, sentAt: now }, false);
      return;
    }

    if (action === "close") {
      if (room && room.hostOnly && room.hostUserId !== senderId) return;
      this.deleteMusicRoom(roomKey);
      broadcast({ event: "listen_together", roomKey, groupId: groupId || null, fromUserId: senderId, fromDisplayName: senderName, action: "close", room: null, sentAt: now }, true);
      return;
    }

    const sortQueueByVotes = (r) => {
      if (!r || !Array.isArray(r.queue)) return;
      r.queue = r.queue
        .map((item, idx) => ({ item, idx }))
        .sort((a, b) => ((b.item.votes?.length || 0) - (a.item.votes?.length || 0)) || (a.idx - b.idx))
        .map((x) => x.item);
    };

    let shouldPersist = true;
    const track = this.sanitizeListenTrack(data.track || data);
    if (track && !track.addedBy) track.addedBy = senderName;
    if (action === "join_presence") {
      if (!room) return;
      this.setRoomListener(roomKey, sender || { id: senderId, display_name: senderName }, true);
      shouldPersist = false;
    } else if (action === "leave_presence") {
      if (!room) return;
      this.setRoomListener(roomKey, { id: senderId }, false);
      shouldPersist = false;
    } else if (action === "play") {
      if (!track) return;
      if (room && room.hostOnly && room.hostUserId !== senderId) return;
      if (!room) {
        room = { roomKey, groupId: groupId || null, hostUserId: senderId, hostName: senderName, hostOnly: false, loopMode: "off", shuffle: false, currentTrack: track, queue: [], isPlaying: true, positionMs: Math.max(0, Number(data.positionMs || 0)), updatedAt: now };
        this.musicRooms.set(roomKey, room);
      } else {
        room.currentTrack = track;
        room.isPlaying = true;
        room.positionMs = Math.max(0, Number(data.positionMs || 0));
        room.updatedAt = now;
      }
      this.setRoomListener(roomKey, sender || { id: senderId, display_name: senderName }, true);
    } else if (action === "queue_add") {
      if (!track) return;
      if (!room) {
        room = { roomKey, groupId: groupId || null, hostUserId: senderId, hostName: senderName, hostOnly: false, loopMode: "off", shuffle: false, currentTrack: track, queue: [], isPlaying: true, positionMs: 0, updatedAt: now };
        this.musicRooms.set(roomKey, room);
        this.setRoomListener(roomKey, sender || { id: senderId, display_name: senderName }, true);
      } else {
        if (room.queue.length < 40) {
          track.votes = [];
          room.queue.push(track);
        }
        room.updatedAt = now;
      }
    } else if (action === "load_playlist") {
      const list = Array.isArray(data.tracks)
        ? data.tracks.map((t) => this.sanitizeListenTrack(t)).filter(Boolean).slice(0, 30)
        : [];
      if (!list.length) return;
      for (const item of list) { item.votes = []; item.addedBy = senderName; }
      if (!room) {
        const first = list.shift();
        room = { roomKey, groupId: groupId || null, hostUserId: senderId, hostName: senderName, hostOnly: false, loopMode: "off", shuffle: false, currentTrack: first, queue: list, isPlaying: true, positionMs: 0, updatedAt: now };
        this.musicRooms.set(roomKey, room);
        this.setRoomListener(roomKey, sender || { id: senderId, display_name: senderName }, true);
      } else {
        if (room.hostOnly && room.hostUserId !== senderId) return;
        const replace = Boolean(data.replace);
        if (replace) {
          const first = list.shift();
          room.currentTrack = first;
          room.queue = list;
          room.isPlaying = true;
          room.positionMs = 0;
        } else {
          room.queue = [...room.queue, ...list].slice(0, 40);
        }
        room.updatedAt = now;
      }
    } else if (action === "queue_remove") {
      if (!room) return;
      if (room.hostOnly && room.hostUserId !== senderId) return;
      const tid = String(data.trackId || "");
      room.queue = room.queue.filter((t) => t.id !== tid);
    } else if (action === "vote_track") {
      if (!room) return;
      const tid = String(data.trackId || "");
      const target = room.queue.find((t) => t.id === tid);
      if (!target) return;
      const votes = Array.isArray(target.votes) ? [...target.votes] : [];
      const idx = votes.indexOf(senderId);
      if (idx >= 0) votes.splice(idx, 1);
      else votes.push(senderId);
      target.votes = votes;
      sortQueueByVotes(room);
      room.updatedAt = now;
    } else if (action === "move_track") {
      if (!room) return;
      if (room.hostOnly && room.hostUserId !== senderId) return;
      const tid = String(data.trackId || "");
      const dir = String(data.dir || "up");
      const idx = room.queue.findIndex((t) => t.id === tid);
      if (idx < 0) return;
      const swapIdx = dir === "down" ? idx + 1 : idx - 1;
      if (swapIdx < 0 || swapIdx >= room.queue.length) return;
      const tmp = room.queue[idx];
      room.queue[idx] = room.queue[swapIdx];
      room.queue[swapIdx] = tmp;
      room.updatedAt = now;
    } else if (action === "set_loop") {
      if (!room) return;
      if (room.hostOnly && room.hostUserId !== senderId) return;
      const mode = String(data.loopMode || "");
      if (["off", "one", "all"].includes(mode)) room.loopMode = mode;
      else room.loopMode = room.loopMode === "off" ? "all" : (room.loopMode === "all" ? "one" : "off");
      room.updatedAt = now;
    } else if (action === "toggle_shuffle") {
      if (!room) return;
      if (room.hostOnly && room.hostUserId !== senderId) return;
      room.shuffle = !room.shuffle;
      room.updatedAt = now;
    } else if (action === "skip") {
      if (!room) return;
      if (room.hostOnly && room.hostUserId !== senderId) return;
      const forceNext = Boolean(data.forceNext);
      if (!forceNext && room.loopMode === "one") {
        room.isPlaying = true;
        room.positionMs = 0;
        room.updatedAt = now;
      } else if (room.queue.length > 0) {
        const finished = room.currentTrack;
        let nextIdx = 0;
        if (room.shuffle && room.queue.length > 1) {
          nextIdx = Math.floor(Math.random() * room.queue.length);
        }
        const [nextTrack] = room.queue.splice(nextIdx, 1);
        if (room.loopMode === "all" && finished) {
          room.queue.push(Object.assign({}, finished, { votes: [] }));
        }
        room.currentTrack = nextTrack;
        room.isPlaying = true;
        room.positionMs = 0;
        room.updatedAt = now;
      } else if (room.loopMode === "all" && room.currentTrack) {
        room.isPlaying = true;
        room.positionMs = 0;
        room.updatedAt = now;
      } else {
        this.deleteMusicRoom(roomKey);
        broadcast({ event: "listen_together", roomKey, groupId: groupId || null, fromUserId: senderId, fromDisplayName: senderName, action: "close", room: null, sentAt: now }, true);
        return;
      }
    } else if (action === "pause") {
      if (!room) return;
      if (room.hostOnly && room.hostUserId !== senderId) return;
      room.isPlaying = false;
      room.positionMs = data.positionMs != null ? Math.max(0, Number(data.positionMs)) : (this.getProjectedMusicRoom(roomKey)?.positionMs || 0);
      room.updatedAt = now;
    } else if (action === "resume") {
      if (!room) return;
      if (room.hostOnly && room.hostUserId !== senderId) return;
      room.isPlaying = true;
      room.positionMs = data.positionMs != null ? Math.max(0, Number(data.positionMs)) : (room.positionMs || 0);
      room.updatedAt = now;
    } else if (action === "seek") {
      if (!room) return;
      if (room.hostOnly && room.hostUserId !== senderId) return;
      room.positionMs = Math.max(0, Number(data.positionMs || 0));
      room.updatedAt = now;
    } else if (action === "toggle_host_only") {
      if (!room || room.hostUserId !== senderId) return;
      room.hostOnly = !room.hostOnly;
    } else if (action === "resync") {
      if (!room) return;
      if (data.positionMs != null && room.hostUserId === senderId) {
        room.positionMs = Math.max(0, Number(data.positionMs || 0));
        room.updatedAt = now;
      } else {
        shouldPersist = false;
      }
    } else {
      return;
    }

    if (shouldPersist && room) this.persistMusicRoom(room);

    const projected = this.getProjectedMusicRoom(roomKey);
    const ct = projected?.currentTrack;
    broadcast({
      event: "listen_together",
      roomKey,
      groupId: groupId || null,
      fromUserId: senderId,
      fromDisplayName: senderName,
      action,
      room: projected,
      title: ct?.title || "",
      artist: ct?.artist || "",
      previewUrl: ct?.previewUrl || "",
      artworkUrl: ct?.artworkUrl || "",
      sourceType: ct?.sourceType || "itunes",
      youtubeId: ct?.youtubeId || "",
      fileId: ct?.fileId || "",
      durationSec: ct?.durationSec || 0,
      positionMs: projected?.positionMs || 0,
      sentAt: now
    }, true);
  }

  cleanupOrphanFiles(fileIds) {
    const unique = [...new Set((fileIds || []).filter((id) => typeof id === "string" && id.trim()))];
    for (const fid of unique) {
      try {
        const used =
          this.sql.exec("SELECT 1 FROM profile_posts WHERE file_id = ? LIMIT 1", fid).toArray().length > 0 ||
          this.sql.exec("SELECT 1 FROM profile_posts WHERE thumb_file_id = ? LIMIT 1", fid).toArray().length > 0 ||
          this.sql.exec("SELECT 1 FROM messages WHERE file_id = ? LIMIT 1", fid).toArray().length > 0 ||
          this.sql.exec("SELECT 1 FROM messages WHERE thumb_file_id = ? LIMIT 1", fid).toArray().length > 0 ||
          this.sql.exec("SELECT 1 FROM group_messages WHERE file_id = ? LIMIT 1", fid).toArray().length > 0 ||
          this.sql.exec("SELECT 1 FROM group_messages WHERE thumb_file_id = ? LIMIT 1", fid).toArray().length > 0 ||
          this.sql.exec("SELECT 1 FROM users WHERE avatar_file_id = ? LIMIT 1", fid).toArray().length > 0 ||
          this.sql.exec("SELECT 1 FROM user_profiles WHERE cover_file_id = ? LIMIT 1", fid).toArray().length > 0 ||
          this.sql.exec("SELECT 1 FROM groups WHERE avatar_file_id = ? LIMIT 1", fid).toArray().length > 0 ||
          this.sql.exec("SELECT 1 FROM user_stickers WHERE file_id = ? LIMIT 1", fid).toArray().length > 0;
        if (!used) {
          this.sql.exec("DELETE FROM file_chunks WHERE file_id = ?", fid);
          this.sql.exec("DELETE FROM file_meta WHERE id = ?", fid);
          this.fileMetaCache?.delete(fid);
          if (this.env?.ZAGER_R2) this.ctx.waitUntil(this.env.ZAGER_R2.delete(`files/${fid}`).catch(() => {}));
        }
      } catch { /* non-fatal */ }
    }
  }

  canAccessFile(userId, fileId, ownerId) {
    if (ownerId === userId) return true;
    const cacheKey = `${userId}:${fileId}`;
    const now = Date.now();
    const cached = this.fileAccessCache.get(cacheKey);
    if (cached && cached.exp > now) return cached.allowed;
    let allowed = false;
    if (this.sql.exec("SELECT 1 FROM users WHERE avatar_file_id = ? LIMIT 1", fileId).toArray().length > 0) allowed = true;
    else if (this.sql.exec("SELECT 1 FROM user_profiles WHERE cover_file_id = ? LIMIT 1", fileId).toArray().length > 0) allowed = true;
    else if (this.sql.exec("SELECT 1 FROM profile_posts WHERE file_id = ? LIMIT 1", fileId).toArray().length > 0) allowed = true;
    else if (this.sql.exec("SELECT 1 FROM profile_posts WHERE thumb_file_id = ? LIMIT 1", fileId).toArray().length > 0) allowed = true;
    else if (this.sql.exec("SELECT 1 FROM user_stickers WHERE file_id = ? LIMIT 1", fileId).toArray().length > 0) allowed = true;
    else if (
      this.sql.exec(
        `SELECT 1 FROM groups g
         JOIN group_members m ON m.group_id = g.id
         WHERE g.avatar_file_id = ? AND m.user_id = ? LIMIT 1`,
        fileId, userId
      ).toArray().length > 0
    ) allowed = true;
    else if (
      this.sql.exec(
        "SELECT 1 FROM messages WHERE file_id = ? AND (from_user_id = ? OR to_user_id = ?) LIMIT 1",
        fileId, userId, userId
      ).toArray().length > 0 ||
      this.sql.exec(
        "SELECT 1 FROM messages WHERE thumb_file_id = ? AND (from_user_id = ? OR to_user_id = ?) LIMIT 1",
        fileId, userId, userId
      ).toArray().length > 0
    ) allowed = true;
    else if (
      this.sql.exec(
        `SELECT 1 FROM group_messages gm
         JOIN group_members m ON m.group_id = gm.group_id
         WHERE gm.file_id = ? AND m.user_id = ? LIMIT 1`,
        fileId, userId
      ).toArray().length > 0 ||
      this.sql.exec(
        `SELECT 1 FROM group_messages gm
         JOIN group_members m ON m.group_id = gm.group_id
         WHERE gm.thumb_file_id = ? AND m.user_id = ? LIMIT 1`,
        fileId, userId
      ).toArray().length > 0
    ) allowed = true;
    if (this.fileAccessCache.size > 2000) this.fileAccessCache.clear();
    this.fileAccessCache.set(cacheKey, { allowed, exp: now + (allowed ? 300_000 : 30_000) });
    return allowed;
  }

  async getFcmAccessToken() {
    if (this.fcmAccessToken && Date.now() < this.fcmAccessTokenExpiresAt - 60_000) return this.fcmAccessToken;
    if (!this.fcmServiceAccount) return null;
    const serviceAccount = JSON.parse(this.fcmServiceAccount);
    const enc = new TextEncoder();
    const now = Math.floor(Date.now() / 1000);
    const b64 = (value) => toBase64Url(enc.encode(value));
    const unsigned = `${b64(JSON.stringify({ alg: "RS256", typ: "JWT" }))}.${b64(JSON.stringify({
      iss: serviceAccount.client_email,
      scope: "https://www.googleapis.com/auth/firebase.messaging",
      aud: serviceAccount.token_uri || "https://oauth2.googleapis.com/token",
      iat: now,
      exp: now + 3600
    }))}`;
    const pem = serviceAccount.private_key.replace(/-----BEGIN PRIVATE KEY-----|-----END PRIVATE KEY-----|\s/g, "");
    const binary = Uint8Array.from(atob(pem), (c) => c.charCodeAt(0));
    const key = await crypto.subtle.importKey("pkcs8", binary, { name: "RSASSA-PKCS1-v1_5", hash: "SHA-256" }, false, ["sign"]);
    const signature = await crypto.subtle.sign("RSASSA-PKCS1-v1_5", key, enc.encode(unsigned));
    const assertion = `${unsigned}.${toBase64Url(new Uint8Array(signature))}`;
    const response = await fetch(serviceAccount.token_uri || "https://oauth2.googleapis.com/token", {
      method: "POST",
      headers: { "Content-Type": "application/x-www-form-urlencoded" },
      body: new URLSearchParams({ grant_type: "urn:ietf:params:oauth:grant-type:jwt-bearer", assertion })
    });
    if (!response.ok) throw new Error(`FCM OAuth failed: HTTP ${response.status}`);
    const result = await response.json();
    this.fcmAccessToken = result.access_token;
    this.fcmAccessTokenExpiresAt = Date.now() + Number(result.expires_in || 3600) * 1000;
    return this.fcmAccessToken;
  }

  async getVapidConfig() {
    if (this.vapidConfigCache) return this.vapidConfigCache;
    if (this.envVapid) {
      this.vapidConfigCache = this.envVapid;
      return this.vapidConfigCache;
    }
    try {
      const existing = this.sql.exec("SELECT public_key, private_jwk, subject FROM vapid_keys WHERE id = 1").toArray()[0];
      if (existing?.public_key && existing?.private_jwk) {
        this.vapidConfigCache = {
          publicKey: existing.public_key,
          privateJwk: existing.private_jwk,
          subject: existing.subject || "mailto:admin@zager.app"
        };
        return this.vapidConfigCache;
      }
      const pair = await generateVapidKeyPair();
      const subject = "mailto:admin@zager.app";
      this.sql.exec(
        "INSERT OR REPLACE INTO vapid_keys (id, public_key, private_jwk, subject, updated_at) VALUES (1, ?, ?, ?, ?)",
        pair.publicKey, pair.privateJwk, subject, Date.now()
      );
      this.vapidConfigCache = { publicKey: pair.publicKey, privateJwk: pair.privateJwk, subject };
      return this.vapidConfigCache;
    } catch (e) {
      console.error("getVapidConfig failed:", e?.message || e);
      return null;
    }
  }

  parseFcmServiceAccount() {
    if (!this.fcmServiceAccount) {
      return { ok: false, error: "Chưa cấu hình FCM_SERVICE_ACCOUNT_JSON" };
    }
    try {
      const account = JSON.parse(this.fcmServiceAccount);
      if (!account || typeof account !== "object" || !account.project_id || !account.client_email || !account.private_key) {
        return { ok: false, error: "FCM_SERVICE_ACCOUNT_JSON thiếu trường project_id/client_email/private_key" };
      }
      return { ok: true, account };
    } catch {
      return { ok: false, error: "FCM_SERVICE_ACCOUNT_JSON không phải JSON Service Account hợp lệ từ Firebase" };
    }
  }

  getUserFcmTokens(userId) {
    if (!userId) return [];
    const cached = this.fcmTokenCache.get(userId);
    if (cached) return cached;
    let tokens = [];
    try {
      tokens = this.sql.exec("SELECT token FROM push_tokens WHERE user_id = ?", userId).toArray().map((r) => r.token);
    } catch {
      return [];
    }
    if (this.fcmTokenCache.size > 2000) this.fcmTokenCache.clear();
    this.fcmTokenCache.set(userId, tokens);
    return tokens;
  }

  invalidateFcmTokens(userId) {
    if (!userId) this.fcmTokenCache.clear();
    else this.fcmTokenCache.delete(userId);
  }

  recordPushDiag(userId, diag) {
    if (!userId) return;
    if (this.lastPushDiag.size > 1000) this.lastPushDiag.clear();
    this.lastPushDiag.set(userId, { at: Date.now(), ...diag });
  }

  async sendWebPushToUser(userId, payloadObj, ttlSeconds = 86400) {
    if (!userId || this.webPushUserEmpty.has(userId)) {
      return { okCount: 0, failCount: 0, subCount: 0, lastError: null };
    }
    let subs;
    try {
      subs = this.sql.exec(
        "SELECT endpoint, p256dh, auth FROM web_push_subscriptions WHERE user_id = ?",
        userId
      ).toArray();
    } catch (e) {
      return { okCount: 0, failCount: 1, subCount: 0, lastError: String(e?.message || e) };
    }
    if (!subs.length) {
      if (this.webPushUserEmpty.size > 4000) this.webPushUserEmpty.clear();
      this.webPushUserEmpty.add(userId);
      return { okCount: 0, failCount: 0, subCount: 0, lastError: null };
    }
    const vapid = await this.getVapidConfig();
    if (!vapid) {
      return { okCount: 0, failCount: subs.length, subCount: subs.length, lastError: "VAPID config unavailable" };
    }
    let okCount = 0;
    let failCount = 0;
    let lastError = null;
    for (const sub of subs) {
      try {
        const res = await sendWebPushMessage(sub, payloadObj, vapid, ttlSeconds);
        if (res?.gone) {
          this.sql.exec("DELETE FROM web_push_subscriptions WHERE endpoint = ?", sub.endpoint);
          failCount += 1;
          lastError = `HTTP ${res.status || 410} (gone)`;
        } else if (res?.ok === false || (typeof res?.status === "number" && res.status >= 400)) {
          failCount += 1;
          lastError = res?.error || `HTTP ${res.status}`;
        } else {
          okCount += 1;
        }
      } catch (e) {
        failCount += 1;
        lastError = String(e?.message || e);
      }
    }
    return { okCount, failCount, subCount: subs.length, lastError };
  }

  async sendPushToUser(userId, friendId, title, body, avatarFileId = null, extraData = null) {
    const kind = String(extraData?.kind || "message");
    const isCallOrCancel = kind === "call_invite" || kind === "call_end";
    const isTest = kind === "test";
    const groupId = extraData?.groupId ? String(extraData.groupId) : null;
    const diag = {
      fcmOk: 0,
      fcmFail: 0,
      fcmError: null,
      fcmTokens: 0,
      webOk: 0,
      webFail: 0,
      webError: null,
      webSubs: 0,
      skipped: null
    };

    if (!isCallOrCancel && !isTest && groupId) {
      const gPref = this.sql.exec("SELECT muted,hide_preview,locked FROM group_preferences WHERE user_id = ? AND group_id = ?", userId, groupId).toArray()[0];
      if (gPref?.muted) {
        diag.skipped = "muted";
        return diag;
      }
      if (gPref?.locked) {
        body = "🔒 Tin nhắn nhóm đã khóa";
      } else if (gPref?.hide_preview && (!extraData || kind === "message")) {
        body = "Bạn có tin nhắn nhóm mới";
      }
    } else if (!isCallOrCancel && !isTest && friendId) {
      const preferences = this.sql.exec("SELECT muted,hide_preview,locked FROM chat_preferences WHERE user_id = ? AND friend_id = ?", userId, friendId).toArray()[0];
      if (preferences?.muted) {
        diag.skipped = "muted";
        return diag;
      }
      if (preferences?.locked) {
        body = "🔒 Tin nhắn đã khóa";
      } else if (preferences?.hide_preview && (!extraData || kind === "message")) {
        body = "Bạn có tin nhắn mới";
      }
    }
    const ttlSeconds = isCallOrCancel ? 60 : 86400;

    // 1. Web Push (VAPID) — runs even if FCM is not configured
    if (kind !== "call_end") {
      const pushUrl = groupId
        ? `/?group=${encodeURIComponent(groupId)}`
        : (friendId ? `/?chat=${encodeURIComponent(friendId)}` : "/");
      const webPayload = {
        title: String(title || "Zager").slice(0, 100),
        body: String(body || "Bạn có tin nhắn mới").slice(0, 320),
        friendId: friendId ? String(friendId) : null,
        groupId,
        kind,
        forceShow: Boolean(extraData?.forceShow),
        tag: extraData?.messageId ? `zager_${extraData.messageId}` : (groupId ? `zager_g_${groupId}` : `zager_d_${friendId || (isTest ? "test" : "sys")}`),
        url: pushUrl
      };
      const wRes = await this.sendWebPushToUser(userId, webPayload, ttlSeconds).catch((e) => ({
        okCount: 0, failCount: 1, subCount: 0, lastError: String(e?.message || e)
      }));
      diag.webOk = wRes.okCount || 0;
      diag.webFail = wRes.failCount || 0;
      diag.webSubs = wRes.subCount || 0;
      diag.webError = wRes.lastError || null;
    }

    // 2. Android FCM Push
    const fcmCheck = this.parseFcmServiceAccount();
    if (!fcmCheck.ok) {
      diag.fcmError = fcmCheck.error;
      this.recordPushDiag(userId, diag);
      return diag;
    }
    const tokens = this.getUserFcmTokens(userId);
    diag.fcmTokens = tokens.length;
    if (!tokens.length) {
      this.recordPushDiag(userId, diag);
      return diag;
    }
    let resolvedAvatarId = avatarFileId || null;
    if (!resolvedAvatarId && friendId) {
      const senderRow = this.sql.exec("SELECT avatar_file_id FROM users WHERE id = ?", friendId).toArray()[0];
      resolvedAvatarId = senderRow?.avatar_file_id || null;
    }
    const account = fcmCheck.account;
    let accessToken;
    try {
      accessToken = await this.getFcmAccessToken();
    } catch (e) {
      const errMsg = String(e?.message || e);
      console.error("FCM auth error:", errMsg);
      diag.fcmFail = tokens.length;
      diag.fcmError = errMsg.slice(0, 200);
      this.recordPushDiag(userId, diag);
      return diag;
    }
    if (!accessToken) {
      diag.fcmFail = tokens.length;
      diag.fcmError = "Không lấy được FCM access token";
      this.recordPushDiag(userId, diag);
      return diag;
    }
    const dataPayload = {
      recipientId: String(userId || ""),
      senderId: String(extraData?.senderId || friendId || ""),
      friendId: String(friendId || ""),
      title: String(title || "Zager").slice(0, 100),
      body: String(body || "Bạn có thông báo mới").slice(0, 1000),
      avatarFileId: resolvedAvatarId ? String(resolvedAvatarId) : "",
      kind
    };
    if (extraData && typeof extraData === "object") {
      for (const [k, v] of Object.entries(extraData)) {
        if (v !== undefined && v !== null && k !== "kind") dataPayload[k] = String(v);
      }
    }
    const notifTag = isTest
      ? "zager_test"
      : (groupId
        ? `zager_grp_${groupId}`
        : (kind === "activity"
          ? `zager_act_${friendId || "sys"}`
          : `zager_dm_${friendId || "general"}`));
    const ttl = `${ttlSeconds}s`;
    let deletedAny = false;
    for (const rowToken of tokens) {
      const msgBody = isCallOrCancel
        ? {
          token: rowToken,
          android: { priority: "high", ttl },
          data: dataPayload
        }
        : {
          token: rowToken,
          notification: {
            title: dataPayload.title || "Zager",
            body: dataPayload.body || "Bạn có thông báo mới"
          },
          android: {
            priority: "high",
            ttl,
            notification: {
              channel_id: (kind === "activity" || isTest) ? "zager_activity_v1" : "zager_messages_v2",
              tag: notifTag,
              sound: "default",
              default_vibrate_timings: true,
              icon: "ic_zager_notification"
            }
          },
          data: dataPayload
        };
      try {
        const response = await fetch(`https://fcm.googleapis.com/v1/projects/${account.project_id}/messages:send`, {
          method: "POST",
          headers: { Authorization: `Bearer ${accessToken}`, "Content-Type": "application/json" },
          body: JSON.stringify({ message: msgBody })
        });
        if (response.ok) {
          diag.fcmOk += 1;
        } else {
          const rawErr = await response.text().catch(() => "");
          let errCode = "";
          let errMsg = rawErr.slice(0, 180);
          try {
            const parsed = JSON.parse(rawErr);
            errMsg = parsed?.error?.message || errMsg;
            const details = parsed?.error?.details || [];
            const fcmDetail = details.find((d) => d?.errorCode);
            errCode = fcmDetail?.errorCode || parsed?.error?.status || "";
          } catch {}
          const errDetail = `HTTP ${response.status}${errCode ? ` ${errCode}` : ""}: ${errMsg}`.slice(0, 220);
          console.error("FCM push error:", errDetail);
          diag.fcmFail += 1;
          diag.fcmError = errDetail;
          const shouldDelete =
            response.status === 404 ||
            response.status === 410 ||
            (response.status === 400 && (errCode === "UNREGISTERED" || errCode === "INVALID_ARGUMENT" || /registration token/i.test(errMsg))) ||
            (response.status === 403 && errCode === "SENDER_ID_MISMATCH");
          if (shouldDelete) {
            this.sql.exec("DELETE FROM push_tokens WHERE token = ?", rowToken);
            deletedAny = true;
          }
        }
      } catch (e) {
        const errMsg = String(e?.message || e).slice(0, 200);
        console.error("FCM fetch error:", errMsg);
        diag.fcmFail += 1;
        diag.fcmError = errMsg;
      }
    }
    if (deletedAny) this.invalidateFcmTokens(userId);
    this.recordPushDiag(userId, diag);
    return diag;
  }

  initSchema() {
    let ver = 0;
    try {
      const sv = this.sql.exec("SELECT value FROM server_config WHERE key = 'schema_version'").toArray()[0]?.value;
      ver = Number(sv || 0) || 0;
      if (ver >= 17) {
        this.schemaReady = true;
        return;
      }
    } catch (e) {
      if (!/no such table/i.test(String(e?.message || e))) throw e;
    }
    if (ver < 11) {
    this.sql.exec(`
      CREATE TABLE IF NOT EXISTS users (
        id TEXT PRIMARY KEY,
        username TEXT UNIQUE NOT NULL,
        display_name TEXT NOT NULL,
        password_hash TEXT NOT NULL,
        salt TEXT NOT NULL,
        bio TEXT NOT NULL,
        avatar_color INTEGER NOT NULL,
        avatar_file_id TEXT,
        created_at INTEGER NOT NULL
      );
      CREATE TABLE IF NOT EXISTS friends (
        user_id TEXT NOT NULL,
        friend_id TEXT NOT NULL,
        created_at INTEGER NOT NULL,
        PRIMARY KEY (user_id, friend_id)
      );
      CREATE TABLE IF NOT EXISTS messages (
        id TEXT PRIMARY KEY,
        from_user_id TEXT NOT NULL,
        to_user_id TEXT NOT NULL,
        type TEXT NOT NULL,
        content TEXT NOT NULL,
        file_id TEXT,
        file_name TEXT,
        file_size_bytes INTEGER NOT NULL DEFAULT 0,
        mime_type TEXT,
        timestamp INTEGER NOT NULL,
        is_read INTEGER NOT NULL DEFAULT 0
      );
      CREATE TABLE IF NOT EXISTS message_meta (
        message_id TEXT PRIMARY KEY,
        status TEXT NOT NULL DEFAULT 'SENT',
        reply_to_id TEXT,
        edited_at INTEGER,
        deleted_at INTEGER,
        starred INTEGER NOT NULL DEFAULT 0
      );
      CREATE TABLE IF NOT EXISTS message_reactions (
        message_id TEXT NOT NULL,
        user_id TEXT NOT NULL,
        emoji TEXT NOT NULL,
        PRIMARY KEY (message_id, user_id)
      );
      CREATE TABLE IF NOT EXISTS message_pins (
        owner_id TEXT NOT NULL,
        friend_id TEXT NOT NULL,
        message_id TEXT NOT NULL,
        created_at INTEGER NOT NULL,
        PRIMARY KEY (owner_id, friend_id, message_id)
      );
      CREATE TABLE IF NOT EXISTS starred_messages (
        owner_id TEXT NOT NULL,
        message_id TEXT NOT NULL,
        created_at INTEGER NOT NULL,
        PRIMARY KEY (owner_id, message_id)
      );
      CREATE TABLE IF NOT EXISTS blocked_users (
        user_id TEXT NOT NULL,
        blocked_id TEXT NOT NULL,
        created_at INTEGER NOT NULL,
        PRIMARY KEY (user_id, blocked_id)
      );
      CREATE TABLE IF NOT EXISTS chat_preferences (
        user_id TEXT NOT NULL,
        friend_id TEXT NOT NULL,
        muted INTEGER NOT NULL DEFAULT 0,
        pinned INTEGER NOT NULL DEFAULT 0,
        unread INTEGER NOT NULL DEFAULT 0,
        nickname TEXT,
        wallpaper TEXT,
        accent_color INTEGER,
        notification_sound TEXT,
        hide_preview INTEGER NOT NULL DEFAULT 0,
        PRIMARY KEY (user_id, friend_id)
      );
      CREATE TABLE IF NOT EXISTS chat_nicknames (
        pair_key TEXT NOT NULL,
        target_user_id TEXT NOT NULL,
        nickname TEXT,
        updated_by TEXT,
        updated_at INTEGER NOT NULL,
        PRIMARY KEY (pair_key, target_user_id)
      );
      CREATE TABLE IF NOT EXISTS chat_clears (
        user_id TEXT NOT NULL,
        chat_key TEXT NOT NULL,
        cleared_at INTEGER NOT NULL,
        PRIMARY KEY (user_id, chat_key)
      );
      CREATE TABLE IF NOT EXISTS user_privacy (
        user_id TEXT PRIMARY KEY,
        searchable INTEGER NOT NULL DEFAULT 1,
        allow_friend_add INTEGER NOT NULL DEFAULT 1
      );
      CREATE TABLE IF NOT EXISTS groups (
        id TEXT PRIMARY KEY,
        owner_id TEXT NOT NULL,
        name TEXT NOT NULL,
        avatar_file_id TEXT,
        allow_member_info_edit INTEGER NOT NULL DEFAULT 1,
        info_edit_user_ids TEXT,
        created_at INTEGER NOT NULL
      );
      CREATE TABLE IF NOT EXISTS group_members (
        group_id TEXT NOT NULL,
        user_id TEXT NOT NULL,
        role TEXT NOT NULL DEFAULT 'MEMBER',
        joined_at INTEGER NOT NULL,
        PRIMARY KEY (group_id, user_id)
      );
      CREATE TABLE IF NOT EXISTS group_preferences (
        user_id TEXT NOT NULL,
        group_id TEXT NOT NULL,
        muted INTEGER NOT NULL DEFAULT 0,
        pinned INTEGER NOT NULL DEFAULT 0,
        wallpaper TEXT,
        accent_color INTEGER,
        hide_preview INTEGER NOT NULL DEFAULT 0,
        PRIMARY KEY (user_id, group_id)
      );
      CREATE TABLE IF NOT EXISTS group_messages (
        id TEXT PRIMARY KEY,
        group_id TEXT NOT NULL,
        from_user_id TEXT NOT NULL,
        type TEXT NOT NULL,
        content TEXT NOT NULL,
        file_id TEXT,
        file_name TEXT,
        file_size_bytes INTEGER NOT NULL DEFAULT 0,
        mime_type TEXT,
        timestamp INTEGER NOT NULL,
        reply_to_id TEXT
      );
      CREATE TABLE IF NOT EXISTS group_message_meta (
        message_id TEXT PRIMARY KEY,
        reply_to_id TEXT,
        edited_at INTEGER,
        deleted_at INTEGER
      );
      CREATE TABLE IF NOT EXISTS group_message_reactions (
        message_id TEXT NOT NULL,
        user_id TEXT NOT NULL,
        emoji TEXT NOT NULL,
        PRIMARY KEY (message_id, user_id)
      );
      CREATE TABLE IF NOT EXISTS group_message_pins (
        group_id TEXT NOT NULL,
        message_id TEXT NOT NULL,
        created_at INTEGER NOT NULL,
        PRIMARY KEY (group_id, message_id)
      );
      CREATE INDEX IF NOT EXISTS idx_group_messages ON group_messages(group_id, timestamp);
      CREATE TABLE IF NOT EXISTS qr_login_sessions (
        code TEXT PRIMARY KEY,
        status TEXT NOT NULL DEFAULT 'pending',
        token TEXT,
        user_id TEXT,
        expires_at INTEGER NOT NULL,
        created_at INTEGER NOT NULL
      );
      CREATE TABLE IF NOT EXISTS user_notes (
        user_id TEXT PRIMARY KEY,
        text TEXT NOT NULL,
        updated_at INTEGER NOT NULL,
        expires_at INTEGER NOT NULL
      );
      CREATE TABLE IF NOT EXISTS user_stickers (
        id TEXT PRIMARY KEY,
        user_id TEXT NOT NULL,
        file_id TEXT NOT NULL,
        label TEXT,
        created_at INTEGER NOT NULL
      );
      CREATE TABLE IF NOT EXISTS group_polls (
        id TEXT PRIMARY KEY,
        group_id TEXT NOT NULL,
        creator_id TEXT NOT NULL,
        question TEXT NOT NULL,
        options_json TEXT NOT NULL,
        multi_select INTEGER NOT NULL DEFAULT 0,
        created_at INTEGER NOT NULL
      );
      CREATE TABLE IF NOT EXISTS group_poll_votes (
        poll_id TEXT NOT NULL,
        user_id TEXT NOT NULL,
        option_index INTEGER NOT NULL,
        created_at INTEGER NOT NULL,
        PRIMARY KEY (poll_id, user_id, option_index)
      );
      CREATE TABLE IF NOT EXISTS group_read_receipts (
        group_id TEXT NOT NULL,
        user_id TEXT NOT NULL,
        last_read_at INTEGER NOT NULL,
        PRIMARY KEY (group_id, user_id)
      );
      CREATE TABLE IF NOT EXISTS chat_folders (
        id TEXT PRIMARY KEY,
        user_id TEXT NOT NULL,
        name TEXT NOT NULL,
        targets_json TEXT NOT NULL,
        created_at INTEGER NOT NULL
      );
      CREATE TABLE IF NOT EXISTS scheduled_messages (
        id TEXT PRIMARY KEY,
        user_id TEXT NOT NULL,
        target_kind TEXT NOT NULL,
        target_id TEXT NOT NULL,
        content TEXT NOT NULL,
        send_at INTEGER NOT NULL,
        status TEXT NOT NULL DEFAULT 'PENDING',
        created_at INTEGER NOT NULL
      );
      CREATE TABLE IF NOT EXISTS user_profiles (
        user_id TEXT PRIMARY KEY,
        bio TEXT NOT NULL DEFAULT '',
        cover_file_id TEXT,
        updated_at INTEGER NOT NULL
      );
      CREATE TABLE IF NOT EXISTS profile_posts (
        id TEXT PRIMARY KEY,
        user_id TEXT NOT NULL,
        media_type TEXT NOT NULL,
        file_id TEXT NOT NULL,
        caption TEXT NOT NULL DEFAULT '',
        created_at INTEGER NOT NULL
      );
      CREATE TABLE IF NOT EXISTS profile_post_likes (
        post_id TEXT NOT NULL,
        user_id TEXT NOT NULL,
        created_at INTEGER NOT NULL,
        PRIMARY KEY (post_id, user_id)
      );
      CREATE TABLE IF NOT EXISTS profile_post_comments (
        id TEXT PRIMARY KEY,
        post_id TEXT NOT NULL,
        user_id TEXT NOT NULL,
        content TEXT NOT NULL,
        created_at INTEGER NOT NULL
      );
      CREATE TABLE IF NOT EXISTS call_history (
        id TEXT PRIMARY KEY,
        owner_id TEXT NOT NULL,
        peer_id TEXT NOT NULL,
        is_video INTEGER NOT NULL DEFAULT 0,
        direction TEXT NOT NULL,
        outcome TEXT NOT NULL,
        duration_seconds INTEGER NOT NULL DEFAULT 0,
        started_at INTEGER NOT NULL,
        ended_at INTEGER NOT NULL
      );
      CREATE TABLE IF NOT EXISTS sessions (
        session_id TEXT PRIMARY KEY,
        user_id TEXT NOT NULL,
        device_name TEXT NOT NULL,
        created_at INTEGER NOT NULL,
        last_seen INTEGER NOT NULL,
        revoked_at INTEGER
      );
      CREATE INDEX IF NOT EXISTS idx_msg_pair ON messages(from_user_id, to_user_id, timestamp);
      CREATE TABLE IF NOT EXISTS file_meta (
        id TEXT PRIMARY KEY,
        owner_id TEXT NOT NULL,
        file_name TEXT NOT NULL,
        mime_type TEXT NOT NULL,
        size_bytes INTEGER NOT NULL DEFAULT 0,
        total_chunks INTEGER NOT NULL DEFAULT 0,
        created_at INTEGER NOT NULL
      );
      CREATE TABLE IF NOT EXISTS file_chunks (
        file_id TEXT NOT NULL,
        chunk_index INTEGER NOT NULL,
        data BLOB NOT NULL,
        PRIMARY KEY (file_id, chunk_index)
      );
      CREATE TABLE IF NOT EXISTS push_tokens (
        user_id TEXT NOT NULL,
        token TEXT PRIMARY KEY,
        updated_at INTEGER NOT NULL
      );
      CREATE TABLE IF NOT EXISTS server_config (
        key TEXT PRIMARY KEY,
        value TEXT NOT NULL,
        updated_at INTEGER NOT NULL
      );
      CREATE TABLE IF NOT EXISTS admin_audit_logs (
        id TEXT PRIMARY KEY,
        action TEXT NOT NULL,
        target_type TEXT,
        target_id TEXT,
        detail TEXT,
        ip TEXT,
        created_at INTEGER NOT NULL
      );
      CREATE TABLE IF NOT EXISTS friend_requests (
        id TEXT PRIMARY KEY,
        from_user_id TEXT NOT NULL,
        to_user_id TEXT NOT NULL,
        status TEXT NOT NULL DEFAULT 'PENDING',
        created_at INTEGER NOT NULL,
        updated_at INTEGER NOT NULL
      );
      CREATE TABLE IF NOT EXISTS notifications (
        id TEXT PRIMARY KEY,
        user_id TEXT NOT NULL,
        actor_id TEXT NOT NULL,
        type TEXT NOT NULL,
        target_id TEXT,
        body TEXT NOT NULL DEFAULT '',
        is_read INTEGER NOT NULL DEFAULT 0,
        created_at INTEGER NOT NULL
      );
      CREATE TABLE IF NOT EXISTS note_reactions (
        note_user_id TEXT NOT NULL,
        reactor_id TEXT NOT NULL,
        emoji TEXT NOT NULL,
        created_at INTEGER NOT NULL,
        PRIMARY KEY (note_user_id, reactor_id)
      );
    `);
    for (const migration of [
      "ALTER TABLE chat_preferences ADD COLUMN accent_color INTEGER",
      "ALTER TABLE chat_preferences ADD COLUMN notification_sound TEXT",
      "ALTER TABLE chat_preferences ADD COLUMN hide_preview INTEGER NOT NULL DEFAULT 0",
      "ALTER TABLE users ADD COLUMN avatar_file_id TEXT",
      "ALTER TABLE users ADD COLUMN banned_at INTEGER",
      "ALTER TABLE users ADD COLUMN ban_reason TEXT",
      "ALTER TABLE users ADD COLUMN last_seen_at INTEGER",
      "ALTER TABLE groups ADD COLUMN avatar_file_id TEXT",
      "ALTER TABLE groups ADD COLUMN allow_member_info_edit INTEGER NOT NULL DEFAULT 1",
      "ALTER TABLE groups ADD COLUMN info_edit_user_ids TEXT",
      "ALTER TABLE file_meta ADD COLUMN storage_backend TEXT NOT NULL DEFAULT 'sqlite'",
      "ALTER TABLE user_notes ADD COLUMN music_title TEXT NOT NULL DEFAULT ''",
      "ALTER TABLE user_notes ADD COLUMN music_artist TEXT NOT NULL DEFAULT ''",
      "ALTER TABLE user_notes ADD COLUMN music_preview_url TEXT NOT NULL DEFAULT ''",
      "ALTER TABLE user_notes ADD COLUMN music_artwork_url TEXT NOT NULL DEFAULT ''",
      "ALTER TABLE profile_posts ADD COLUMN thumb_file_id TEXT",
      "ALTER TABLE messages ADD COLUMN thumb_file_id TEXT",
      "ALTER TABLE group_messages ADD COLUMN thumb_file_id TEXT",
      "DROP TABLE IF EXISTS saved_messages",
      "UPDATE chat_preferences SET notification_sound = 'default' WHERE notification_sound LIKE 'content://settings/system/notification_s%' AND length(notification_sound) < 44"
    ]) {
      try { this.sql.exec(migration); } catch { /* already migrated */ }
    }
    for (const idxSql of [
      "CREATE INDEX IF NOT EXISTS idx_users_avatar ON users(avatar_file_id)",
      "CREATE INDEX IF NOT EXISTS idx_profiles_cover ON user_profiles(cover_file_id)",
      "CREATE INDEX IF NOT EXISTS idx_posts_file ON profile_posts(file_id)",
      "CREATE INDEX IF NOT EXISTS idx_posts_thumb ON profile_posts(thumb_file_id)",
      "CREATE INDEX IF NOT EXISTS idx_posts_user_time ON profile_posts(user_id, created_at DESC)",
      "CREATE INDEX IF NOT EXISTS idx_posts_time ON profile_posts(created_at DESC)",
      "CREATE INDEX IF NOT EXISTS idx_post_likes_post ON profile_post_likes(post_id)",
      "CREATE INDEX IF NOT EXISTS idx_post_comments_post ON profile_post_comments(post_id, created_at)",
      "CREATE INDEX IF NOT EXISTS idx_stickers_file ON user_stickers(file_id)",
      "CREATE INDEX IF NOT EXISTS idx_groups_avatar ON groups(avatar_file_id)",
      "CREATE INDEX IF NOT EXISTS idx_msg_file ON messages(file_id)",
      "CREATE INDEX IF NOT EXISTS idx_msg_thumb ON messages(thumb_file_id)",
      "CREATE INDEX IF NOT EXISTS idx_gmsg_file ON group_messages(file_id)",
      "CREATE INDEX IF NOT EXISTS idx_gmsg_thumb ON group_messages(thumb_file_id)",
      "CREATE INDEX IF NOT EXISTS idx_sessions_user ON sessions(user_id)",
      "CREATE INDEX IF NOT EXISTS idx_fr_to_status ON friend_requests(to_user_id, status, created_at DESC)",
      "CREATE INDEX IF NOT EXISTS idx_fr_from_status ON friend_requests(from_user_id, status, created_at DESC)",
      "CREATE INDEX IF NOT EXISTS idx_fr_pair ON friend_requests(from_user_id, to_user_id)",
      "CREATE INDEX IF NOT EXISTS idx_notif_user_time ON notifications(user_id, created_at DESC)",
      "CREATE INDEX IF NOT EXISTS idx_notif_user_unread ON notifications(user_id, is_read)",
      "CREATE INDEX IF NOT EXISTS idx_note_react_owner ON note_reactions(note_user_id, created_at DESC)"
    ]) {
      try { this.sql.exec(idxSql); } catch { /* ignore */ }
    }
    }
    if (ver < 12) {
      try {
        this.sql.exec("ALTER TABLE messages ADD COLUMN is_read INTEGER NOT NULL DEFAULT 0");
      } catch (e) {
        if (!/duplicate column/i.test(String(e?.message || e))) throw e;
      }
      this.sql.exec(
        `UPDATE messages
         SET is_read = 1
         WHERE is_read = 0 AND (
           type = 'SYSTEM'
           OR EXISTS (SELECT 1 FROM message_meta mm WHERE mm.message_id = messages.id AND mm.status = 'READ')
         )`
      );
      for (const idxSql of [
        "CREATE INDEX IF NOT EXISTS idx_msg_unread ON messages(to_user_id, from_user_id, timestamp) WHERE is_read = 0",
        "CREATE INDEX IF NOT EXISTS idx_msg_ts ON messages(timestamp)",
        "CREATE INDEX IF NOT EXISTS idx_gmsg_ts ON group_messages(timestamp)",
        "CREATE INDEX IF NOT EXISTS idx_msg_pins_msg ON message_pins(message_id)",
        "CREATE INDEX IF NOT EXISTS idx_group_members_user ON group_members(user_id)",
        "CREATE INDEX IF NOT EXISTS idx_push_tokens_user ON push_tokens(user_id)",
        "CREATE INDEX IF NOT EXISTS idx_file_meta_owner ON file_meta(owner_id, created_at DESC)",
        "CREATE INDEX IF NOT EXISTS idx_file_meta_created ON file_meta(created_at)",
        "CREATE INDEX IF NOT EXISTS idx_scheduled_pending ON scheduled_messages(status, send_at)",
        "CREATE INDEX IF NOT EXISTS idx_user_notes_expires ON user_notes(expires_at)",
        "CREATE INDEX IF NOT EXISTS idx_call_history_owner ON call_history(owner_id, started_at DESC)",
        "CREATE INDEX IF NOT EXISTS idx_chat_folders_user ON chat_folders(user_id)",
        "CREATE INDEX IF NOT EXISTS idx_stickers_user ON user_stickers(user_id, created_at DESC)",
        "CREATE INDEX IF NOT EXISTS idx_group_polls_group ON group_polls(group_id, created_at DESC)",
        "CREATE INDEX IF NOT EXISTS idx_sessions_active ON sessions(revoked_at) WHERE revoked_at IS NULL"
      ]) {
        try {
          this.sql.exec(idxSql);
        } catch (e) {
          if (/exceeded allowed rows|quota|free tier/i.test(String(e?.message || e))) throw e;
        }
      }
    }
    if (ver < 13) {
      this.sql.exec(`
        CREATE TABLE IF NOT EXISTS game_results (
          id TEXT PRIMARY KEY,
          room_key TEXT NOT NULL,
          group_id TEXT,
          activity TEXT NOT NULL,
          winner_id TEXT,
          winner_name TEXT,
          summary TEXT NOT NULL,
          scores_json TEXT NOT NULL,
          created_at INTEGER NOT NULL
        );
        CREATE INDEX IF NOT EXISTS idx_game_results_room ON game_results(room_key, created_at DESC);
        CREATE TABLE IF NOT EXISTS watch_rooms (
          room_key TEXT PRIMARY KEY,
          group_id TEXT,
          room_json TEXT NOT NULL,
          updated_at INTEGER NOT NULL
        );
      `);
    }
    if (ver < 14) {
      let oldStoryFileIds = [];
      try {
        const rows = this.sql.exec("SELECT file_id, thumb_file_id FROM stories").toArray();
        oldStoryFileIds = rows.flatMap((s) => [s.file_id, s.thumb_file_id]).filter(Boolean);
      } catch { /* table already absent on fresh DB */ }
      try {
        this.sql.exec(`
          DROP TABLE IF EXISTS story_reactions;
          DROP TABLE IF EXISTS story_views;
          DROP TABLE IF EXISTS stories;
        `);
      } catch { /* ignore */ }
      try {
        this.sql.exec("DELETE FROM notifications WHERE type IN ('NEW_STORY', 'STORY_REACTION') OR type LIKE 'STORY_%'");
      } catch { /* ignore */ }
      if (oldStoryFileIds.length) {
        this.cleanupOrphanFiles(oldStoryFileIds);
      }
    }
    if (ver < 15) {
      this.sql.exec(`
        CREATE TABLE IF NOT EXISTS web_push_subscriptions (
          endpoint TEXT PRIMARY KEY,
          user_id TEXT NOT NULL,
          p256dh TEXT NOT NULL,
          auth TEXT NOT NULL,
          user_agent TEXT,
          updated_at INTEGER NOT NULL
        );
        CREATE INDEX IF NOT EXISTS idx_web_push_user ON web_push_subscriptions(user_id);
        CREATE TABLE IF NOT EXISTS vapid_keys (
          id INTEGER PRIMARY KEY,
          public_key TEXT NOT NULL,
          private_jwk TEXT NOT NULL,
          subject TEXT NOT NULL,
          updated_at INTEGER NOT NULL
        );
      `);
    }
    if (ver < 16) {
      for (const alterSql of [
        "ALTER TABLE chat_preferences ADD COLUMN locked INTEGER NOT NULL DEFAULT 0",
        "ALTER TABLE group_preferences ADD COLUMN locked INTEGER NOT NULL DEFAULT 0"
      ]) {
        try {
          this.sql.exec(alterSql);
        } catch (e) {
          if (!/duplicate column|already exists/i.test(String(e?.message || e))) throw e;
        }
      }
    }
    if (ver < 17) {
      try {
        this.sql.exec("ALTER TABLE push_tokens ADD COLUMN device_id TEXT");
      } catch (e) {
        if (!/duplicate column|already exists/i.test(String(e?.message || e))) throw e;
      }
      try {
        this.sql.exec("CREATE INDEX IF NOT EXISTS idx_push_tokens_device ON push_tokens(device_id)");
      } catch {}
    }
    this.sql.exec("INSERT OR REPLACE INTO server_config (key, value, updated_at) VALUES ('schema_version', '17', ?)", Date.now());
    this.serverConfigCache = null;
    this.schemaReady = true;
  }

  async uploadFileChunksToR2(fileId, totalChunks, sizeBytes, mimeType) {
    const r2 = this.env?.ZAGER_R2;
    if (!r2 || !fileId || sizeBytes <= 0 || totalChunks <= 0) return false;
    if (this.r2Migrating.has(fileId)) return false;
    this.r2Migrating.add(fileId);
    const key = `files/${fileId}`;
    const httpMetadata = { contentType: mimeType || "application/octet-stream" };
    try {
      const SINGLE_PUT_MAX = 8 * 1024 * 1024;
      if (sizeBytes <= SINGLE_PUT_MAX) {
        const merged = new Uint8Array(sizeBytes);
        let offset = 0;
        for (let idx = 0; idx < totalChunks; idx++) {
          const row = this.sql.exec("SELECT data FROM file_chunks WHERE file_id = ? AND chunk_index = ?", fileId, idx).toArray();
          if (!row.length || !row[0].data) return false;
          const part = new Uint8Array(row[0].data);
          if (offset + part.byteLength > sizeBytes) return false;
          merged.set(part, offset);
          offset += part.byteLength;
        }
        if (offset !== sizeBytes) return false;
        await r2.put(key, merged, { httpMetadata });
      } else {
        const MIN_PART = 5 * 1024 * 1024;
        const mpu = await r2.createMultipartUpload(key, { httpMetadata });
        const parts = [];
        let partNum = 1;
        let bufs = [];
        let bufLen = 0;
        const flushPart = async () => {
          if (bufLen === 0) return;
          const combined = new Uint8Array(bufLen);
          let off = 0;
          for (const b of bufs) {
            combined.set(b, off);
            off += b.byteLength;
          }
          const uploaded = await mpu.uploadPart(partNum++, combined);
          parts.push(uploaded);
          bufs = [];
          bufLen = 0;
        };
        try {
          let totalRead = 0;
          for (let idx = 0; idx < totalChunks; idx++) {
            const row = this.sql.exec("SELECT data FROM file_chunks WHERE file_id = ? AND chunk_index = ?", fileId, idx).toArray();
            if (!row.length || !row[0].data) throw new Error("Missing chunk " + idx);
            const chunk = new Uint8Array(row[0].data);
            bufs.push(chunk);
            bufLen += chunk.byteLength;
            totalRead += chunk.byteLength;
            if (bufLen >= MIN_PART && idx < totalChunks - 1) {
              await flushPart();
            }
          }
          if (totalRead !== sizeBytes) throw new Error("Size mismatch");
          await flushPart();
          await mpu.complete(parts);
        } catch (err) {
          await mpu.abort().catch(() => {});
          throw err;
        }
      }
      this.sql.exec("UPDATE file_meta SET storage_backend = 'r2' WHERE id = ?", fileId);
      this.sql.exec("DELETE FROM file_chunks WHERE file_id = ?", fileId);
      return true;
    } catch {
      return false;
    } finally {
      this.r2Migrating.delete(fileId);
    }
  }

  isUserOnline(userId) {
    return this.ctx.getWebSockets(userId).length > 0;
  }

  sendToUser(userId, payloadObj) {
    const sockets = this.ctx.getWebSockets(userId);
    if (!sockets.length) return;
    const raw = JSON.stringify(payloadObj);
    for (const ws of sockets) {
      try {
        ws.send(raw);
      } catch {
        // Ignore stale closed sockets
      }
    }
  }

  pairKey(u1, u2) {
    return u1 < u2 ? `${u1}:${u2}` : `${u2}:${u1}`;
  }

  getSharedNickname(u1, u2, targetUserId) {
    const row = this.sql
      .exec("SELECT nickname FROM chat_nicknames WHERE pair_key = ? AND target_user_id = ?", this.pairKey(u1, u2), targetUserId)
      .toArray()[0];
    return row?.nickname || null;
  }

  setSharedNickname(u1, u2, targetUserId, nickname, actorId) {
    const pk = this.pairKey(u1, u2);
    const clean = nickname ? String(nickname).trim().slice(0, 40) : "";
    if (!clean) {
      this.sql.exec("DELETE FROM chat_nicknames WHERE pair_key = ? AND target_user_id = ?", pk, targetUserId);
      return "";
    }
    this.sql.exec(
      `INSERT OR REPLACE INTO chat_nicknames (pair_key, target_user_id, nickname, updated_by, updated_at)
       VALUES (?, ?, ?, ?, ?)`,
      pk, targetUserId, clean, actorId, Date.now()
    );
    return clean;
  }

  getChatClearedAt(userId, chatKey) {
    const row = this.sql
      .exec("SELECT cleared_at FROM chat_clears WHERE user_id = ? AND chat_key = ?", userId, chatKey)
      .toArray()[0];
    return row ? Number(row.cleared_at) : 0;
  }

  invalidateUserCache(userId) {
    if (!userId) this.userCache.clear();
    else this.userCache.delete(userId);
  }

  invalidateSessionCache(sessionId, userId) {
    if (sessionId) this.sessionCache.delete(sessionId);
    if (userId) {
      for (const [sid, entry] of this.sessionCache.entries()) {
        if (entry.userId === userId) this.sessionCache.delete(sid);
      }
    }
  }

  getUserById(userId) {
    if (!userId) return null;
    const now = Date.now();
    const cached = this.userCache.get(userId);
    if (cached && cached.exp > now) return cached.user;
    const rows = this.sql
      .exec("SELECT id, username, display_name, bio, avatar_color, avatar_file_id, created_at, banned_at, ban_reason, last_seen_at FROM users WHERE id = ?", userId)
      .toArray();
    const user = rows[0] || null;
    if (this.userCache.size > 1000) this.userCache.clear();
    this.userCache.set(userId, { user, exp: now + 30_000 });
    return user;
  }

  publicUser(row) {
    return {
      id: row.id,
      username: row.username,
      displayName: row.display_name,
      bio: row.bio,
      avatarColor: Number(row.avatar_color),
      avatarFileId: row.avatar_file_id || null,
      createdAt: Number(row.created_at),
      lastSeenAt: row.last_seen_at ? Number(row.last_seen_at) : null
    };
  }

  selfUserDto(row) {
    return {
      ...this.publicUser(row),
      isAdmin: String(row.username || "").toLowerCase() === "huuson"
    };
  }

  _getFriendIdsEntry(userId) {
    if (!userId) return { ids: [], set: new Set(), exp: 0 };
    const now = Date.now();
    let entry = this.friendIdsCache.get(userId);
    if (!entry || entry.exp <= now) {
      const ids = this.sql
        .exec("SELECT friend_id FROM friends WHERE user_id = ?", userId)
        .toArray()
        .map((r) => r.friend_id);
      if (this.friendIdsCache.size > 1000) this.friendIdsCache.clear();
      entry = { ids, set: new Set(ids), exp: now + 60_000 };
      this.friendIdsCache.set(userId, entry);
    }
    return entry;
  }

  getFriendIds(userId) {
    return [...this._getFriendIdsEntry(userId).ids];
  }

  areFriends(userId, otherId) {
    if (!userId || !otherId) return false;
    return this._getFriendIdsEntry(userId).set.has(otherId);
  }

  createNotification(userId, actor, type, targetId = null, body = "") {
    if (!userId || !actor || userId === actor.id) return null;
    const id = crypto.randomUUID();
    const now = Date.now();
    this.sql.exec(
      "INSERT INTO notifications (id, user_id, actor_id, type, target_id, body, is_read, created_at) VALUES (?, ?, ?, ?, ?, ?, 0, ?)",
      id, userId, actor.id, type, targetId || null, String(body || "").slice(0, 300), now
    );
    const dto = {
      id,
      type,
      targetId: targetId || null,
      body: String(body || "").slice(0, 300),
      isRead: false,
      createdAt: now,
      actorId: actor.id,
      actorUsername: actor.username || "",
      actorName: actor.display_name || actor.username || "Người dùng",
      actorAvatarColor: Number(actor.avatar_color || 0xFF22D3EE),
      actorAvatarFileId: actor.avatar_file_id || null,
      requestStatus: type === "FRIEND_REQUEST" ? "PENDING" : null
    };
    this.sendToUser(userId, { event: "notification_new", notification: dto });
    return dto;
  }

  broadcastToGroup(groupId, payloadObj) {
    const members = this.sql.exec("SELECT user_id FROM group_members WHERE group_id = ?", groupId).toArray();
    for (const m of members) {
      this.sendToUser(m.user_id, payloadObj);
    }
  }

  broadcastUserUpdate(userRow) {
    const dto = this.publicUser(userRow);
    const targets = new Set([userRow.id, ...this.getFriendIds(userRow.id)]);
    const coMembers = this.sql.exec(
      `SELECT DISTINCT m2.user_id AS uid
       FROM group_members m1
       JOIN group_members m2 ON m1.group_id = m2.group_id
       WHERE m1.user_id = ?`,
      userRow.id
    ).toArray();
    for (const row of coMembers) targets.add(row.uid);
    for (const uid of targets) {
      this.sendToUser(uid, { event: "user_updated", user: dto });
    }
  }

  parseAllowedEditIds(groupRow) {
    try {
      const parsed = JSON.parse(groupRow.info_edit_user_ids || "[]");
      return Array.isArray(parsed) ? parsed.map(String) : [];
    } catch {
      return [];
    }
  }

  canEditGroupInfo(groupRow, userId) {
    if (!groupRow) return false;
    if (groupRow.owner_id === userId) return true;
    const membership = this.sql
      .exec("SELECT role FROM group_members WHERE group_id = ? AND user_id = ?", groupRow.id, userId)
      .toArray()[0];
    if (!membership) return false;
    if (membership.role === "ADMIN" || membership.role === "OWNER") return true;
    if (groupRow.allow_member_info_edit == null || Boolean(groupRow.allow_member_info_edit)) return true;
    return this.parseAllowedEditIds(groupRow).includes(userId);
  }

  buildGroupDto(userId, g, preloaded = null) {
    const members = preloaded?.membersByGroup
      ? (preloaded.membersByGroup.get(g.id) || [])
      : this.sql.exec(
          `SELECT m.user_id AS id, m.role, u.username, u.display_name AS displayName, u.avatar_file_id AS avatarFileId
           FROM group_members m JOIN users u ON u.id = m.user_id WHERE m.group_id = ? ORDER BY m.joined_at`,
          g.id
        ).toArray().map((m) => ({
          id: m.id,
          username: m.username,
          displayName: m.displayName,
          role: m.role,
          avatarFileId: m.avatarFileId || null
        }));
    const clearedAt = preloaded?.clearedByGroup
      ? Number(preloaded.clearedByGroup.get(g.id) || 0)
      : this.getChatClearedAt(userId, `group:${g.id}`);
    const lastRow = this.sql.exec(
      `SELECT gm.from_user_id, gm.type, gm.content, gm.file_name, gm.timestamp, u.display_name AS sender_name
       FROM group_messages gm LEFT JOIN users u ON u.id = gm.from_user_id
       WHERE gm.group_id = ? AND gm.timestamp > ?
       ORDER BY gm.timestamp DESC LIMIT 1`,
      g.id, clearedAt
    ).toArray()[0];
    let lastPreview = `${members.length} thành viên`;
    let lastTime = Number(g.created_at);
    let lastType = "TEXT";
    if (lastRow) {
      lastTime = Number(lastRow.timestamp);
      lastType = lastRow.type;
      const prefix = (lastRow.type === "SYSTEM" || lastRow.type === "GAME_RESULT") ? "" : (lastRow.from_user_id === userId ? "Bạn: " : `${lastRow.sender_name || "Thành viên"}: `);
      if (lastRow.type === "TEXT" || lastRow.type === "SYSTEM") lastPreview = prefix + lastRow.content;
      else if (lastRow.type === "GAME_RESULT") lastPreview = formatGameResultPreview(lastRow.content);
      else if (lastRow.type === "IMAGE") lastPreview = prefix + "[Hình ảnh] " + (lastRow.file_name || "");
      else if (lastRow.type === "VIDEO") lastPreview = prefix + "[Video] " + (lastRow.file_name || "");
      else if (lastRow.type === "AUDIO") lastPreview = prefix + "[Tin thoại]";
      else if (lastRow.type === "FILE") lastPreview = prefix + "[Tệp] " + (lastRow.file_name || "");
    }
    const gp = preloaded?.prefsByGroup
      ? (preloaded.prefsByGroup.get(g.id) || {})
      : (this.sql.exec("SELECT * FROM group_preferences WHERE user_id = ? AND group_id = ?", userId, g.id).toArray()[0] || {});
    return {
      id: g.id,
      name: g.name,
      ownerId: g.owner_id,
      avatarFileId: g.avatar_file_id || null,
      allowMemberInfoEdit: g.allow_member_info_edit == null ? true : Boolean(g.allow_member_info_edit),
      infoEditUserIds: this.parseAllowedEditIds(g),
      createdAt: Number(g.created_at),
      members,
      lastMessage: lastPreview,
      lastMessageTime: lastTime,
      lastMessageType: lastType,
      pinned: Boolean(gp.pinned),
      muted: Boolean(gp.muted),
      wallpaper: gp.wallpaper || "",
      accentColor: gp.accent_color == null ? null : Number(gp.accent_color)
    };
  }

  insertDirectSystemMessage(fromUserId, toUserId, content) {
    const msg = {
      id: crypto.randomUUID(),
      fromUserId,
      toUserId,
      type: "SYSTEM",
      content: String(content || "").slice(0, 500),
      fileId: null,
      fileName: null,
      fileSizeBytes: 0,
      mimeType: null,
      timestamp: Date.now(),
      status: "DELIVERED",
      replyToMessageId: null,
      editedAt: null,
      isDeleted: false,
      isPinned: false,
      reactions: []
    };
    this.sql.exec(
      `INSERT INTO messages (id, from_user_id, to_user_id, type, content, file_id, file_name, file_size_bytes, mime_type, timestamp, is_read)
       VALUES (?, ?, ?, 'SYSTEM', ?, NULL, NULL, 0, NULL, ?, 1)`,
      msg.id, fromUserId, toUserId, msg.content, msg.timestamp
    );
    this.sql.exec("INSERT INTO message_meta (message_id, status) VALUES (?, 'READ')", msg.id);
    this.sendToUser(fromUserId, { event: "new_message", message: msg, senderName: "Hệ thống" });
    this.sendToUser(toUserId, { event: "new_message", message: msg, senderName: "Hệ thống" });
    return msg;
  }

  insertGroupSystemMessage(groupId, actorId, content) {
    const message = {
      id: crypto.randomUUID(),
      groupId,
      fromUserId: actorId,
      type: "SYSTEM",
      content: String(content || "").slice(0, 500),
      fileId: null,
      fileName: null,
      fileSizeBytes: 0,
      mimeType: null,
      timestamp: Date.now(),
      replyToMessageId: null,
      editedAt: null,
      isDeleted: false,
      isPinned: false,
      reactions: []
    };
    this.sql.exec(
      `INSERT INTO group_messages (id,group_id,from_user_id,type,content,file_id,file_name,file_size_bytes,mime_type,timestamp,reply_to_id)
       VALUES (?,?,?,'SYSTEM',?,NULL,NULL,0,NULL,?,NULL)`,
      message.id, groupId, actorId, message.content, message.timestamp
    );
    this.broadcastToGroup(groupId, { event: "group_message", message, senderName: "Hệ thống" });
    return message;
  }

  buildFriendDto(ownerId, friendRow, preloaded = null) {
    const preferences = preloaded?.prefsByFriend
      ? (preloaded.prefsByFriend.get(friendRow.id) || {})
      : (this.sql.exec("SELECT * FROM chat_preferences WHERE user_id = ? AND friend_id = ?", ownerId, friendRow.id).toArray()[0] || {});
    const sharedPeerNick = preloaded?.nickByPairTarget
      ? (preloaded.nickByPairTarget.get(`${this.pairKey(ownerId, friendRow.id)}:${friendRow.id}`) || null)
      : this.getSharedNickname(ownerId, friendRow.id, friendRow.id);
    const effectiveNickname = sharedPeerNick || preferences.nickname || null;
    const clearedAt = preloaded?.clearedByFriend
      ? Number(preloaded.clearedByFriend.get(friendRow.id) || 0)
      : this.getChatClearedAt(ownerId, `dm:${friendRow.id}`);
    const unreadMessages = preloaded?.unreadByFriend && clearedAt === 0
      ? Number(preloaded.unreadByFriend.get(friendRow.id) || 0)
      : Number(this.sql.exec(
          "SELECT COUNT(*) AS count FROM messages WHERE to_user_id = ? AND from_user_id = ? AND is_read = 0 AND timestamp > ?",
          ownerId, friendRow.id, clearedAt
        ).one().count);
    const unread = unreadMessages + Number(preferences.unread || 0);
    const lastRows = this.sql
      .exec(
        `SELECT from_user_id, type, content, file_name, timestamp FROM (
           SELECT from_user_id, type, content, file_name, timestamp
           FROM messages
           WHERE from_user_id = ? AND to_user_id = ? AND timestamp > ?
           ORDER BY timestamp DESC LIMIT 1
         )
         UNION ALL
         SELECT from_user_id, type, content, file_name, timestamp FROM (
           SELECT from_user_id, type, content, file_name, timestamp
           FROM messages
           WHERE from_user_id = ? AND to_user_id = ? AND timestamp > ?
           ORDER BY timestamp DESC LIMIT 1
         )
         ORDER BY timestamp DESC LIMIT 1`,
        ownerId,
        friendRow.id,
        clearedAt,
        friendRow.id,
        ownerId,
        clearedAt
      )
      .toArray();

    let lastPreview = "Bắt đầu cuộc trò chuyện trên Zager";
    let lastTime = Number(friendRow.created_at);
    let lastType = "TEXT";
    if (lastRows.length > 0) {
      const last = lastRows[0];
      lastTime = Number(last.timestamp);
      lastType = last.type;
      const prefix = (last.type === "SYSTEM" || last.type === "GAME_RESULT") ? "" : (last.from_user_id === ownerId ? "Bạn: " : "");
      if (last.type === "TEXT" || last.type === "SYSTEM") lastPreview = prefix + last.content;
      else if (last.type === "GAME_RESULT") lastPreview = formatGameResultPreview(last.content);
      else if (last.type === "IMAGE") lastPreview = prefix + "[Hình ảnh] " + (last.file_name || "");
      else if (last.type === "VIDEO") lastPreview = prefix + "[Video] " + (last.file_name || "");
      else if (last.type === "AUDIO") lastPreview = prefix + "[Tin thoại]";
      else if (last.type === "FILE") lastPreview = prefix + "[Tệp] " + (last.file_name || "");
      else if (last.type === "CALL") lastPreview = last.content;
    }

    return {
      id: friendRow.id,
      username: friendRow.username,
      displayName: effectiveNickname || friendRow.display_name,
      bio: friendRow.bio,
      avatarColor: Number(friendRow.avatar_color),
      avatarFileId: friendRow.avatar_file_id || null,
      isOnline: this.isUserOnline(friendRow.id),
      lastSeenAt: friendRow.last_seen_at ? Number(friendRow.last_seen_at) : null,
      lastMessage: lastPreview,
      lastMessageTime: lastTime,
      lastMessageType: lastType,
      unreadCount: unread,
      muted: Boolean(preferences.muted),
      pinned: Boolean(preferences.pinned),
      nickname: effectiveNickname,
      wallpaper: preferences.wallpaper || null,
      accentColor: preferences.accent_color == null ? null : Number(preferences.accent_color),
      notificationSound: preferences.notification_sound || null,
      hidePreview: Boolean(preferences.hide_preview)
    };
  }

  async requireAuth(request, url) {
    const authHeader = request.headers.get("Authorization") || "";
    const token = authHeader.startsWith("Bearer ")
      ? authHeader.slice(7).trim()
      : url.searchParams.get("token") || "";
    const tokenData = await verifyToken(token, this.secret);
    if (!tokenData?.uid) return null;
    if (tokenData.sid) {
      const now = Date.now();
      const cached = this.sessionCache.get(tokenData.sid);
      if (cached && cached.exp > now && cached.userId === tokenData.uid) {
        if (now - Number(cached.lastSeen || 0) > 30 * 60 * 1000) {
          cached.lastSeen = now;
          try { this.sql.exec("UPDATE sessions SET last_seen = ? WHERE session_id = ?", now, tokenData.sid); } catch {}
        }
      } else {
        const session = this.sql.exec("SELECT user_id, last_seen, revoked_at FROM sessions WHERE session_id = ? AND user_id = ?", tokenData.sid, tokenData.uid).toArray()[0];
        if (!session || session.revoked_at) {
          this.sessionCache.delete(tokenData.sid);
          return null;
        }
        let lastSeen = Number(session.last_seen || 0);
        if (now - lastSeen > 30 * 60 * 1000) {
          lastSeen = now;
          try { this.sql.exec("UPDATE sessions SET last_seen = ? WHERE session_id = ?", now, tokenData.sid); } catch {}
        }
        if (this.sessionCache.size > 2000) this.sessionCache.clear();
        this.sessionCache.set(tokenData.sid, { userId: tokenData.uid, lastSeen, exp: now + 30_000 });
      }
    }
    const user = this.getUserById(tokenData.uid);
    if (!user || user.banned_at) return null;
    if (tokenData.sid) user.sessionId = tokenData.sid;
    return user;
  }

  getServerConfig() {
    const now = Date.now();
    if (this.serverConfigCache && this.serverConfigCache.exp > now) return this.serverConfigCache.data;
    const rows = this.sql.exec("SELECT key, value FROM server_config").toArray();
    const map = {};
    for (const r of rows) map[r.key] = r.value;
    let latestBroadcast = null;
    if (map.latest_broadcast_json) {
      try { latestBroadcast = JSON.parse(map.latest_broadcast_json); } catch { latestBroadcast = null; }
    }
    const data = {
      maintenanceEnabled: map.maintenance_enabled === "1",
      maintenanceMessage: map.maintenance_message || "Máy chủ đang bảo trì, vui lòng quay lại sau.",
      allowRegistration: map.allow_registration !== "0",
      minVersionCode: Number(map.min_version_code || 0) || 0,
      latestVersionCode: Number(map.latest_version_code || 0) || 0,
      latestVersionName: map.latest_version_name || "",
      forceUpdate: map.force_update === "1",
      updateUrl: map.update_url || "",
      updateSha256: map.update_sha256 || "",
      updateMessage: map.update_message || "",
      latestBroadcast
    };
    this.serverConfigCache = { data, exp: now + 60_000 };
    return data;
  }

  setServerConfigValue(key, value) {
    this.sql.exec(
      "INSERT OR REPLACE INTO server_config (key, value, updated_at) VALUES (?, ?, ?)",
      key, String(value ?? ""), Date.now()
    );
    this.serverConfigCache = null;
  }

  logAdminAudit(action, targetType, targetId, detail, request) {
    const ip = request?.headers?.get("CF-Connecting-IP") || "";
    this.sql.exec(
      `INSERT INTO admin_audit_logs (id, action, target_type, target_id, detail, ip, created_at)
       VALUES (?, ?, ?, ?, ?, ?, ?)`,
      crypto.randomUUID(), String(action), targetType || null, targetId || null,
      detail ? String(detail).slice(0, 500) : null, ip, Date.now()
    );
  }

  broadcastToAllSockets(payloadObj) {
    const raw = JSON.stringify(payloadObj);
    const sockets = this.ctx.getWebSockets();
    let count = 0;
    for (const ws of sockets) {
      try { ws.send(raw); count++; } catch { /* ignore stale socket */ }
    }
    return count;
  }

  async requireAdmin(request, url) {
    if (!this.adminSecret) return false;
    const authHeader = request.headers.get("Authorization") || "";
    const token = authHeader.startsWith("Bearer ")
      ? authHeader.slice(7).trim()
      : url.searchParams.get("token") || "";
    const tokenData = await verifyToken(token, this.secret);
    if (!tokenData || tokenData.role !== "admin") return false;
    const iat = Number(tokenData.iat || 0);
    if (!iat || Date.now() - iat > 12 * 3600 * 1000) return false;
    const expectedHash = await sha256Hex(this.adminSecret);
    return timingSafeEqualStr(String(tokenData.keyHash || ""), expectedHash);
  }

  async createAccountRecord({ username, displayName, password, bio, avatarColor }) {
    const normalized = String(username || "").trim().toLowerCase().replace(/^@/, "");
    const cleanName = String(displayName || "").trim();
    const cleanPass = String(password || "");
    if (normalized.length < 3 || !/^[a-z0-9._-]+$/.test(normalized)) {
      return { error: "Tên đăng nhập tối thiểu 3 ký tự (chữ không dấu, số, . _ -)", status: 400 };
    }
    if (!cleanName) return { error: "Vui lòng nhập tên hiển thị", status: 400 };
    if (cleanPass.length < 4) return { error: "Mật khẩu tối thiểu 4 ký tự", status: 400 };
    const exists = this.sql.exec("SELECT id FROM users WHERE username = ?", normalized).toArray();
    if (exists.length > 0) {
      return { error: `Tên đăng nhập @${normalized} đã tồn tại`, status: 409 };
    }
    const id = crypto.randomUUID();
    const salt = toHex(crypto.getRandomValues(new Uint8Array(16)));
    const passwordHash = await hashPassword(cleanPass, salt);
    const finalBio = String(bio || "").trim() || "Đang sử dụng Zager";
    const finalColor = Number(avatarColor) || 0xFF22D3EE;
    const createdAt = Date.now();
    this.sql.exec(
      `INSERT INTO users (id, username, display_name, password_hash, salt, bio, avatar_color, created_at)
       VALUES (?, ?, ?, ?, ?, ?, ?, ?)`,
      id, normalized, cleanName, passwordHash, salt, finalBio, finalColor, createdAt
    );
    this.usersCountCache = null;
    this.adminOverviewCache = null;
    this.invalidateUserCache(id);
    return {
      user: { id, username: normalized, displayName: cleanName, bio: finalBio, avatarColor: finalColor, avatarFileId: null, createdAt }
    };
  }

  normalizeRouteKey(pathname) {
    if (!pathname) return "/";
    return pathname
      .replace(/^\/api\/files\/(?!init$|chunk$|complete$|status$).+$/, "/api/files/:id")
      .replace(/^\/api\/messages\/(?!search$|forward$)([^/]+)\/(read|edit|delete|react|unreact|pin|unpin)$/, "/api/messages/:id/$2")
      .replace(/^\/api\/messages\/(?!search$|forward$)[^/]+$/, "/api/messages/:id")
      .replace(/^\/api\/groups\/[^/]+\/messages\/[^/]+\/(edit|delete|react|unreact|pin|unpin)$/, "/api/groups/:id/messages/:mid/$1")
      .replace(/^\/api\/groups\/[^/]+\/messages$/, "/api/groups/:id/messages")
      .replace(/^\/api\/groups\/[^/]+\/([^/]+)$/, "/api/groups/:id/$1")
      .replace(/^\/api\/groups\/[^/]+$/, "/api/groups/:id")
      .replace(/^\/api\/admin\/users\/[^/]+\/([^/]+)$/, "/api/admin/users/:id/$1")
      .replace(/^\/api\/admin\/groups\/[^/]+\/([^/]+)$/, "/api/admin/groups/:id/$1")
      .replace(/^\/api\/stories\/[^/]+\/([^/]+)$/, "/api/stories/:id/$1")
      .replace(/^\/api\/stories\/[^/]+$/, "/api/stories/:id")
      .replace(/^\/api\/profile\/(?!me$)[^/]+$/, "/api/profile/:id")
      .replace(/^\/api\/scheduled\/[^/]+\/cancel$/, "/api/scheduled/:id/cancel")
      .replace(/^\/api\/devices\/[^/]+\/revoke$/, "/api/devices/:id/revoke")
      .replace(/[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}/gi, ":uuid");
  }

  async fetch(request) {
    const url = new URL(request.url);
    const routeKey = `${request.method} ${this.normalizeRouteKey(url.pathname)}`;
    const prevRoute = this._activeRoute;
    this._activeRoute = routeKey;
    this.sqlStats.totalRequests += 1;
    let routeEntry = this.sqlStats.byRoute.get(routeKey);
    if (!routeEntry) {
      if (this.sqlStats.byRoute.size > 200) this.sqlStats.byRoute.clear();
      routeEntry = { route: routeKey, requests: 0, queries: 0, rowsRead: 0, rowsWritten: 0 };
      this.sqlStats.byRoute.set(routeKey, routeEntry);
    }
    routeEntry.requests += 1;
    try {
      return await this._handleFetch(request, url);
    } finally {
      this._activeRoute = prevRoute;
    }
  }

  async _handleFetch(request, url) {
    if (!this.schemaReady) this.initSchema();
    const pathname = url.pathname;

    // 0. Global in-memory rate limit (0 SQLite reads)
    const rlRule = this.resolveRateLimitRule(request.method, pathname);
    if (rlRule) {
      const clientIp = request.headers.get("CF-Connecting-IP") || "unknown";
      const rl = this.checkGlobalRateLimit(`${rlRule.bucket}:${clientIp}`, rlRule.max, rlRule.windowMs);
      if (!rl.allowed) {
        return jsonResponse(
          { error: `Bạn thao tác quá nhanh, vui lòng thử lại sau ${rl.retrySeconds} giây.` },
          429,
          { "Retry-After": String(rl.retrySeconds) }
        );
      }
    }

    // 1. WebSocket Upgrade
    if (pathname === "/ws") {
      if (request.headers.get("Upgrade") !== "websocket") {
        return new Response("Expected WebSocket", { status: 426 });
      }
      const user = await this.requireAuth(request, url);
      if (!user) return new Response("Unauthorized", { status: 401 });

      const pair = new WebSocketPair();
      const [client, server] = Object.values(pair);
      this.ctx.acceptWebSocket(server, [user.id]);
      server.serializeAttachment({ userId: user.id });

      const now = Date.now();
      if (now - (this.lastPresenceWrite.get(user.id) || 0) > 5 * 60 * 1000) {
        this.lastPresenceWrite.set(user.id, now);
        try {
          this.sql.exec("UPDATE users SET last_seen_at = ? WHERE id = ?", now, user.id);
          this.invalidateUserCache(user.id);
        } catch {}
      }

      for (const fid of this.getFriendIds(user.id)) {
        this.sendToUser(fid, { event: "presence", userId: user.id, isOnline: true, lastSeenAt: now });
      }

      return new Response(null, { status: 101, webSocket: client });
    }

    // 2. Health Check & Public App Config
    if (pathname === "/api/health" && request.method === "GET") {
      const now = Date.now();
      let usersCount;
      if (this.usersCountCache && this.usersCountCache.exp > now) {
        usersCount = this.usersCountCache.count;
      } else {
        const countRow = this.sql.exec("SELECT COUNT(*) AS cnt FROM users").one();
        usersCount = Number(countRow.cnt);
        this.usersCountCache = { count: usersCount, exp: now + 60_000 };
      }
      return jsonResponse({
        ok: true,
        service: "Zager Cloudflare Edge",
        usersCount,
        onlineCount: this.ctx.getWebSockets().length,
        timestamp: now
      });
    }

    if (pathname === "/api/app-config" && request.method === "GET") {
      return jsonResponse({ ok: true, config: this.getServerConfig(), serverTime: Date.now() });
    }

    if (pathname === "/api/push/web/public-key" && request.method === "GET") {
      const vapid = await this.getVapidConfig();
      if (!vapid) return jsonResponse({ error: "Không tạo được khóa VAPID" }, 500);
      return jsonResponse({ ok: true, publicKey: vapid.publicKey });
    }

    // 2b. Admin Login & Protected Admin Endpoints
    if (pathname === "/api/admin/login" && request.method === "POST") {
      if (!this.adminSecret) {
        return jsonResponse({
          error: "Chưa cấu hình ADMIN_SECRET trên Cloudflare Worker. Hãy chạy: npx wrangler secret put ADMIN_SECRET",
          notConfigured: true
        }, 503);
      }
      const clientIp = request.headers.get("CF-Connecting-IP") || "unknown";
      const rateKey = `admin:${clientIp}`;
      const rate = this.checkLoginRateLimit(rateKey);
      if (!rate.allowed) {
        return jsonResponse({ error: `Quá nhiều lần thử sai. Thử lại sau ${rate.retrySeconds} giây.` }, 429);
      }
      const body = await request.json().catch(() => ({}));
      const submittedHash = await sha256Hex(String(body.secret || ""));
      const expectedHash = await sha256Hex(this.adminSecret);
      if (!timingSafeEqualStr(submittedHash, expectedHash)) {
        this.recordLoginFailure(rateKey);
        return jsonResponse({ error: "Mã ADMIN_SECRET không chính xác" }, 401);
      }
      this.clearLoginFailures(rateKey);
      const token = await signPayloadToken({ role: "admin", keyHash: expectedHash, iat: Date.now() }, this.secret);
      this.logAdminAudit("ADMIN_LOGIN", "admin", null, "Đăng nhập bảng quản trị", request);
      return jsonResponse({ token, expiresInMs: 12 * 3600 * 1000 });
    }

    if (pathname.startsWith("/api/admin/")) {
      const adminOk = await this.requireAdmin(request, url);
      if (!adminOk) return jsonResponse({ error: "Không có quyền quản trị hoặc phiên hết hạn" }, 401);

      if (pathname === "/api/admin/sql-stats" && request.method === "GET") {
        const topRoutes = [...this.sqlStats.byRoute.values()]
          .sort((a, b) => b.rowsRead - a.rowsRead || b.queries - a.queries)
          .slice(0, 25);
        return jsonResponse({
          startedAt: this.startedAt,
          uptimeMs: Date.now() - this.startedAt,
          totalRequests: this.sqlStats.totalRequests,
          totalQueries: this.sqlStats.totalQueries,
          totalRowsRead: this.sqlStats.totalRowsRead,
          totalRowsWritten: this.sqlStats.totalRowsWritten,
          topRoutes
        });
      }

      if (pathname === "/api/admin/sql-stats/reset" && request.method === "POST") {
        this.startedAt = Date.now();
        this.sqlStats = {
          totalRequests: 0,
          totalQueries: 0,
          totalRowsRead: 0,
          totalRowsWritten: 0,
          byRoute: new Map()
        };
        return jsonResponse({ ok: true, startedAt: this.startedAt });
      }

      if (pathname === "/api/admin/overview" && request.method === "GET") {
        const now = Date.now();
        const sockets = this.ctx.getWebSockets();
        const onlineUsers = new Set();
        for (const ws of sockets) {
          const att = ws.deserializeAttachment() || {};
          if (att.userId) onlineUsers.add(att.userId);
        }
        let baseMetrics = this.adminOverviewCache && this.adminOverviewCache.exp > now
          ? this.adminOverviewCache.metrics
          : null;
        if (!baseMetrics) {
          const dayAgo = now - 24 * 3600 * 1000;
          const userStats = this.sql.exec(
            "SELECT COUNT(*) AS c, COALESCE(SUM(CASE WHEN banned_at IS NOT NULL THEN 1 ELSE 0 END), 0) AS banned FROM users"
          ).one();
          const groupsCount = Number(this.sql.exec("SELECT COUNT(*) AS c FROM groups").one().c);
          const dmMessagesCount = Number(this.sql.exec("SELECT COUNT(*) AS c FROM messages").one().c);
          const groupMessagesCount = Number(this.sql.exec("SELECT COUNT(*) AS c FROM group_messages").one().c);
          const dmTsRows = this.sql.exec("SELECT timestamp FROM messages WHERE timestamp >= ?", dayAgo).toArray();
          const gmTsRows = this.sql.exec("SELECT timestamp FROM group_messages WHERE timestamp >= ?", dayAgo).toArray();
          const fileStats = this.sql.exec(
            `SELECT COUNT(*) AS c,
                    COALESCE(SUM(size_bytes), 0) AS bytes,
                    COALESCE(SUM(CASE WHEN LOWER(mime_type) LIKE 'image/%' THEN size_bytes ELSE 0 END), 0) AS image_bytes,
                    COALESCE(SUM(CASE WHEN LOWER(mime_type) LIKE 'video/%' THEN size_bytes ELSE 0 END), 0) AS video_bytes,
                    COALESCE(SUM(CASE WHEN LOWER(mime_type) LIKE 'audio/%' THEN size_bytes ELSE 0 END), 0) AS audio_bytes
             FROM file_meta`
          ).one();
          const activeSessionsCount = Number(this.sql.exec("SELECT COUNT(*) AS c FROM sessions WHERE revoked_at IS NULL").one().c);

          // 12-hour message volume buckets computed in JS from 2 indexed range scans
          const twelveHoursAgo = now - 12 * 3600 * 1000;
          const hourlyCounts = new Array(12).fill(0);
          for (const r of dmTsRows) {
            const ts = Number(r.timestamp);
            if (ts >= twelveHoursAgo && ts < now) {
              hourlyCounts[Math.min(11, Math.max(0, Math.floor((ts - twelveHoursAgo) / 3600000)))]++;
            }
          }
          for (const r of gmTsRows) {
            const ts = Number(r.timestamp);
            if (ts >= twelveHoursAgo && ts < now) {
              hourlyCounts[Math.min(11, Math.max(0, Math.floor((ts - twelveHoursAgo) / 3600000)))]++;
            }
          }
          const hourlyMessages = [];
          for (let i = 0; i < 12; i++) {
            hourlyMessages.push({ ts: twelveHoursAgo + (i + 1) * 3600 * 1000, count: hourlyCounts[i] });
          }
          const totalFileBytes = Number(fileStats.bytes || 0);
          const imageBytes = Number(fileStats.image_bytes || 0);
          const videoBytes = Number(fileStats.video_bytes || 0);
          const audioBytes = Number(fileStats.audio_bytes || 0);
          const fileBreakdown = {
            imageBytes,
            videoBytes,
            audioBytes,
            otherBytes: Math.max(0, totalFileBytes - imageBytes - videoBytes - audioBytes)
          };
          baseMetrics = {
            usersCount: Number(userStats.c || 0),
            bannedUsersCount: Number(userStats.banned || 0),
            groupsCount,
            dmMessagesCount,
            groupMessagesCount,
            messages24hCount: dmTsRows.length + gmTsRows.length,
            filesCount: Number(fileStats.c || 0),
            totalFileBytes,
            activeSessionsCount,
            hourlyMessages,
            fileBreakdown
          };
          this.adminOverviewCache = { metrics: baseMetrics, exp: now + 30_000 };
        }

        return jsonResponse({
          metrics: {
            onlineSockets: sockets.length,
            onlineUsersCount: onlineUsers.size,
            ...baseMetrics
          },
          config: this.getServerConfig()
        });
      }

      if (pathname === "/api/admin/users" && request.method === "GET") {
        const q = String(url.searchParams.get("q") || "").trim().toLowerCase().replace(/^@/, "");
        const filter = String(url.searchParams.get("filter") || "all");
        const rows = this.sql.exec(
          `SELECT id, username, display_name, bio, avatar_color, avatar_file_id, created_at, banned_at, ban_reason
           FROM users ORDER BY created_at DESC LIMIT 500`
        ).toArray();
        const sessionCounts = new Map();
        for (const sr of this.sql.exec("SELECT user_id, COUNT(*) AS c FROM sessions WHERE revoked_at IS NULL GROUP BY user_id").toArray()) {
          sessionCounts.set(sr.user_id, Number(sr.c || 0));
        }
        const fileBytesByUser = new Map();
        for (const fr of this.sql.exec("SELECT owner_id, COALESCE(SUM(size_bytes), 0) AS s FROM file_meta GROUP BY owner_id").toArray()) {
          fileBytesByUser.set(fr.owner_id, Number(fr.s || 0));
        }
        const users = rows
          .map((u) => {
            const isOnline = this.isUserOnline(u.id);
            const activeSessionsCount = sessionCounts.get(u.id) || 0;
            const filesBytes = fileBytesByUser.get(u.id) || 0;
            return {
              id: u.id,
              username: u.username,
              displayName: u.display_name,
              bio: u.bio,
              avatarColor: Number(u.avatar_color),
              avatarFileId: u.avatar_file_id || null,
              createdAt: Number(u.created_at),
              bannedAt: u.banned_at ? Number(u.banned_at) : null,
              banReason: u.ban_reason || "",
              isOnline,
              activeSessionsCount,
              filesBytes
            };
          })
          .filter((u) => {
            if (filter === "online" && !u.isOnline) return false;
            if (filter === "banned" && !u.bannedAt) return false;
            if (!q) return true;
            return u.username.toLowerCase().includes(q) || u.displayName.toLowerCase().includes(q);
          });
        return jsonResponse({ users });
      }

      if (pathname === "/api/admin/users/create" && request.method === "POST") {
        const body = await request.json().catch(() => ({}));
        const created = await this.createAccountRecord(body);
        if (created.error) return jsonResponse({ error: created.error }, created.status || 400);
        this.logAdminAudit("CREATE_USER", "user", created.user.id, `@${created.user.username}`, request);
        return jsonResponse({ user: created.user }, 201);
      }

      const adminUserAction = pathname.match(/^\/api\/admin\/users\/([^/]+)\/(ban|unban|force-logout|reset-password)$/);
      if (adminUserAction && request.method === "POST") {
        const [, targetUserId, action] = adminUserAction;
        const target = this.getUserById(targetUserId);
        if (!target) return jsonResponse({ error: "Không tìm thấy người dùng" }, 404);
        const body = await request.json().catch(() => ({}));
        const now = Date.now();
        if (action === "ban") {
          const reason = String(body.reason || "").trim().slice(0, 200);
          this.sql.exec("UPDATE users SET banned_at = ?, ban_reason = ? WHERE id = ?", now, reason, targetUserId);
          this.sql.exec("UPDATE sessions SET revoked_at = ? WHERE user_id = ? AND revoked_at IS NULL", now, targetUserId);
          this.sql.exec("DELETE FROM push_tokens WHERE user_id = ?", targetUserId);
          this.sql.exec("DELETE FROM web_push_subscriptions WHERE user_id = ?", targetUserId);
          this.invalidateFcmTokens(targetUserId);
          this.webPushUserEmpty.add(targetUserId);
          this.invalidateUserCache(targetUserId);
          this.invalidateSessionCache(null, targetUserId);
          this.adminOverviewCache = null;
          for (const ws of this.ctx.getWebSockets(targetUserId)) {
            try { ws.close(4003, "Banned"); } catch {}
          }
          this.logAdminAudit("BAN_USER", "user", targetUserId, `@${target.username} (${reason || "không nêu lý do"})`, request);
          return jsonResponse({ ok: true });
        }
        if (action === "unban") {
          this.sql.exec("UPDATE users SET banned_at = NULL, ban_reason = NULL WHERE id = ?", targetUserId);
          this.invalidateUserCache(targetUserId);
          this.adminOverviewCache = null;
          this.logAdminAudit("UNBAN_USER", "user", targetUserId, `@${target.username}`, request);
          return jsonResponse({ ok: true });
        }
        if (action === "force-logout") {
          this.sql.exec("UPDATE sessions SET revoked_at = ? WHERE user_id = ? AND revoked_at IS NULL", now, targetUserId);
          this.sql.exec("DELETE FROM push_tokens WHERE user_id = ?", targetUserId);
          this.sql.exec("DELETE FROM web_push_subscriptions WHERE user_id = ?", targetUserId);
          this.invalidateFcmTokens(targetUserId);
          this.webPushUserEmpty.add(targetUserId);
          this.invalidateSessionCache(null, targetUserId);
          for (const ws of this.ctx.getWebSockets(targetUserId)) {
            try { ws.close(4001, "Session revoked"); } catch {}
          }
          this.logAdminAudit("FORCE_LOGOUT", "user", targetUserId, `@${target.username}`, request);
          return jsonResponse({ ok: true });
        }
        if (action === "reset-password") {
          const newPass = String(body.newPassword || "");
          if (newPass.length < 4) return jsonResponse({ error: "Mật khẩu mới tối thiểu 4 ký tự" }, 400);
          const salt = toHex(crypto.getRandomValues(new Uint8Array(16)));
          const passwordHash = await hashPassword(newPass, salt);
          this.sql.exec("UPDATE users SET password_hash = ?, salt = ? WHERE id = ?", passwordHash, salt, targetUserId);
          this.invalidateUserCache(targetUserId);
          if (body.revokeSessions !== false) {
            this.sql.exec("UPDATE sessions SET revoked_at = ? WHERE user_id = ? AND revoked_at IS NULL", now, targetUserId);
            this.invalidateSessionCache(null, targetUserId);
            for (const ws of this.ctx.getWebSockets(targetUserId)) {
              try { ws.close(4001, "Password reset"); } catch {}
            }
          }
          this.logAdminAudit("RESET_PASSWORD", "user", targetUserId, `@${target.username}`, request);
          return jsonResponse({ ok: true });
        }
      }

      if (pathname === "/api/admin/groups" && request.method === "GET") {
        const q = String(url.searchParams.get("q") || "").trim().toLowerCase();
        const rows = this.sql.exec("SELECT * FROM groups ORDER BY created_at DESC LIMIT 300").toArray();
        const membersByGroup = new Map();
        const msgCountByGroup = new Map();
        if (rows.length > 0) {
          const gIds = rows.map((g) => g.id);
          for (let i = 0; i < gIds.length; i += 400) {
            const chunk = gIds.slice(i, i + 400);
            const ph = chunk.map(() => "?").join(",");
            for (const mr of this.sql.exec(
              `SELECT gm.group_id, gm.user_id AS id, gm.role, u.username, u.display_name AS displayName
               FROM group_members gm JOIN users u ON u.id = gm.user_id WHERE gm.group_id IN (${ph})`,
              ...chunk
            ).toArray()) {
              let list = membersByGroup.get(mr.group_id);
              if (!list) { list = []; membersByGroup.set(mr.group_id, list); }
              list.push({ id: mr.id, role: mr.role, username: mr.username, displayName: mr.displayName });
            }
          }
          for (const mc of this.sql.exec("SELECT group_id, COUNT(*) AS c FROM group_messages GROUP BY group_id").toArray()) {
            msgCountByGroup.set(mc.group_id, Number(mc.c || 0));
          }
        }
        const groups = rows.map((g) => {
          const owner = this.getUserById(g.owner_id);
          const members = membersByGroup.get(g.id) || [];
          const msgCount = msgCountByGroup.get(g.id) || 0;
          return {
            id: g.id,
            name: g.name,
            ownerId: g.owner_id,
            ownerUsername: owner?.username || "",
            ownerDisplayName: owner?.display_name || "",
            memberCount: members.length,
            messageCount: msgCount,
            members,
            createdAt: Number(g.created_at)
          };
        }).filter((g) => !q || g.name.toLowerCase().includes(q) || g.ownerUsername.toLowerCase().includes(q) || g.ownerDisplayName.toLowerCase().includes(q));
        return jsonResponse({ groups });
      }

      const adminGroupAction = pathname.match(/^\/api\/admin\/groups\/([^/]+)\/(transfer-owner|disband)$/);
      if (adminGroupAction && request.method === "POST") {
        const [, groupId, action] = adminGroupAction;
        const group = this.sql.exec("SELECT * FROM groups WHERE id = ?", groupId).toArray()[0];
        if (!group) return jsonResponse({ error: "Không tìm thấy nhóm" }, 404);
        const body = await request.json().catch(() => ({}));
        if (action === "transfer-owner") {
          const newOwnerId = String(body.newOwnerId || "");
          const mem = this.sql.exec("SELECT role FROM group_members WHERE group_id = ? AND user_id = ?", groupId, newOwnerId).toArray()[0];
          if (!mem) return jsonResponse({ error: "Thành viên không thuộc nhóm này" }, 400);
          this.sql.exec("UPDATE groups SET owner_id = ? WHERE id = ?", newOwnerId, groupId);
          this.sql.exec("UPDATE group_members SET role = 'ADMIN' WHERE group_id = ? AND user_id = ?", groupId, newOwnerId);
          const newOwner = this.getUserById(newOwnerId);
          this.insertGroupSystemMessage(groupId, newOwnerId, `Quản trị hệ thống đã chuyển quyền trưởng nhóm cho ${newOwner?.display_name || "thành viên"}`);
          this.broadcastToGroup(groupId, { event: "group_updated", groupId });
          this.logAdminAudit("TRANSFER_GROUP_OWNER", "group", groupId, `${group.name} -> @${newOwner?.username || newOwnerId}`, request);
          return jsonResponse({ ok: true });
        }
        if (action === "disband") {
          this.broadcastToGroup(groupId, { event: "group_updated", groupId, disbanded: true });
          this.sql.exec("DELETE FROM group_message_pins WHERE group_id = ?", groupId);
          this.sql.exec("DELETE FROM group_message_reactions WHERE message_id IN (SELECT id FROM group_messages WHERE group_id = ?)", groupId);
          this.sql.exec("DELETE FROM group_message_meta WHERE message_id IN (SELECT id FROM group_messages WHERE group_id = ?)", groupId);
          this.sql.exec("DELETE FROM group_messages WHERE group_id = ?", groupId);
          this.sql.exec("DELETE FROM group_preferences WHERE group_id = ?", groupId);
          this.sql.exec("DELETE FROM group_members WHERE group_id = ?", groupId);
          this.sql.exec("DELETE FROM groups WHERE id = ?", groupId);
          this.logAdminAudit("DISBAND_GROUP", "group", groupId, group.name, request);
          return jsonResponse({ ok: true });
        }
      }

      if (pathname === "/api/admin/files" && request.method === "GET") {
        const q = String(url.searchParams.get("q") || "").trim().toLowerCase();
        const sort = String(url.searchParams.get("sort") || "size");
        const minMb = Number(url.searchParams.get("minMb") || 0) || 0;
        const minBytes = minMb * 1024 * 1024;
        const orderClause = sort === "oldest" ? "fm.created_at ASC" : sort === "newest" ? "fm.created_at DESC" : "fm.size_bytes DESC";
        const rows = this.sql.exec(
          `SELECT fm.id, fm.owner_id, fm.file_name, fm.mime_type, fm.size_bytes, fm.total_chunks, fm.created_at,
                  u.username AS owner_username, u.display_name AS owner_display_name
           FROM file_meta fm LEFT JOIN users u ON u.id = fm.owner_id
           ORDER BY ${orderClause} LIMIT 300`
        ).toArray();
        const files = rows.map((f) => ({
          id: f.id,
          fileName: f.file_name,
          mimeType: f.mime_type,
          sizeBytes: Number(f.size_bytes),
          totalChunks: Number(f.total_chunks),
          createdAt: Number(f.created_at),
          ownerId: f.owner_id,
          ownerUsername: f.owner_username || "",
          ownerDisplayName: f.owner_display_name || ""
        })).filter((f) => {
          if (minBytes > 0 && f.sizeBytes < minBytes) return false;
          if (!q) return true;
          return f.fileName.toLowerCase().includes(q) || f.ownerUsername.toLowerCase().includes(q) || f.ownerDisplayName.toLowerCase().includes(q);
        });
        return jsonResponse({ files });
      }

      if (pathname === "/api/admin/files/delete" && request.method === "POST") {
        const body = await request.json().catch(() => ({}));
        let targetIds = Array.isArray(body.fileIds) ? body.fileIds.map(String).filter(Boolean) : [];
        if (body.olderThanDays != null) {
          const days = Math.max(1, Number(body.olderThanDays) || 30);
          const cutoff = Date.now() - days * 86400 * 1000;
          targetIds = this.sql.exec("SELECT id FROM file_meta WHERE created_at < ?", cutoff).toArray().map((r) => r.id);
        }
        let deletedCount = 0;
        let freedBytes = 0;
        for (const fid of targetIds) {
          const meta = this.sql.exec("SELECT size_bytes FROM file_meta WHERE id = ?", fid).toArray()[0];
          if (!meta) continue;
          freedBytes += Number(meta.size_bytes || 0);
          this.sql.exec("DELETE FROM file_chunks WHERE file_id = ?", fid);
          this.sql.exec("DELETE FROM file_meta WHERE id = ?", fid);
          this.sql.exec("UPDATE users SET avatar_file_id = NULL WHERE avatar_file_id = ?", fid);
          this.sql.exec("UPDATE groups SET avatar_file_id = NULL WHERE avatar_file_id = ?", fid);
          this.sql.exec("UPDATE messages SET file_id = NULL WHERE file_id = ?", fid);
          this.sql.exec("UPDATE group_messages SET file_id = NULL WHERE file_id = ?", fid);
          deletedCount++;
        }
        if (deletedCount > 0) {
          this.invalidateUserCache(null);
          this.adminOverviewCache = null;
        }
        this.logAdminAudit("DELETE_FILES", "file", null, `Xóa ${deletedCount} tệp (${freedBytes} bytes)`, request);
        return jsonResponse({ ok: true, deletedCount, freedBytes });
      }

      if (pathname === "/api/admin/config" && request.method === "POST") {
        const body = await request.json().catch(() => ({}));
        if (body.maintenanceEnabled !== undefined) {
          this.setServerConfigValue("maintenance_enabled", body.maintenanceEnabled ? "1" : "0");
        }
        if (body.maintenanceMessage !== undefined) {
          this.setServerConfigValue("maintenance_message", String(body.maintenanceMessage || "").trim().slice(0, 300));
        }
        if (body.allowRegistration !== undefined) {
          this.setServerConfigValue("allow_registration", body.allowRegistration ? "1" : "0");
        }
        if (body.minVersionCode !== undefined) {
          this.setServerConfigValue("min_version_code", Math.max(0, Math.floor(Number(body.minVersionCode) || 0)));
        }
        if (body.latestVersionCode !== undefined) {
          this.setServerConfigValue("latest_version_code", Math.max(0, Math.floor(Number(body.latestVersionCode) || 0)));
        }
        if (body.latestVersionName !== undefined) {
          this.setServerConfigValue("latest_version_name", String(body.latestVersionName || "").trim().slice(0, 40));
        }
        if (body.forceUpdate !== undefined) {
          this.setServerConfigValue("force_update", body.forceUpdate ? "1" : "0");
        }
        if (body.updateUrl !== undefined) {
          this.setServerConfigValue("update_url", String(body.updateUrl || "").trim().slice(0, 500));
        }
        if (body.updateSha256 !== undefined) {
          const rawSha = String(body.updateSha256 || "").trim().toLowerCase();
          this.setServerConfigValue("update_sha256", /^[0-9a-f]{64}$/.test(rawSha) ? rawSha : "");
        }
        if (body.updateMessage !== undefined) {
          this.setServerConfigValue("update_message", String(body.updateMessage || "").trim().slice(0, 300));
        }
        const config = this.getServerConfig();
        this.broadcastToAllSockets({ event: "server_config_updated", config });
        this.logAdminAudit("UPDATE_CONFIG", "config", null, `maint=${config.maintenanceEnabled}, reg=${config.allowRegistration}, minVer=${config.minVersionCode}, latestVer=${config.latestVersionCode}, forceUpdate=${config.forceUpdate}`, request);
        return jsonResponse({ ok: true, config });
      }

      if (pathname === "/api/admin/broadcast" && request.method === "DELETE") {
        this.sql.exec("DELETE FROM server_config WHERE key = 'latest_broadcast_json'");
        this.serverConfigCache = null;
        const deliveredSockets = this.broadcastToAllSockets({ event: "system_broadcast_cleared" });
        this.logAdminAudit("CLEAR_BROADCAST", "system", null, "Cleared active system broadcast", request);
        return jsonResponse({ ok: true, deliveredSockets });
      }

      if (pathname === "/api/admin/broadcast" && request.method === "POST") {
        const body = await request.json().catch(() => ({}));
        const message = String(body.message || "").trim().slice(0, 1000);
        if (!message) return jsonResponse({ error: "Nội dung thông báo không được trống" }, 400);
        const broadcast = {
          id: crypto.randomUUID(),
          title: String(body.title || "Thông báo từ Zager Server").trim().slice(0, 120),
          level: ["info", "warn", "critical"].includes(body.level) ? body.level : "info",
          message,
          createdAt: Date.now()
        };
        this.setServerConfigValue("latest_broadcast_json", JSON.stringify(broadcast));
        const deliveredSockets = this.broadcastToAllSockets({ event: "system_broadcast", broadcast });
        if (body.sendPush) {
          try {
            const vapid = await this.getVapidConfig();
            if (vapid) {
              const subs = this.sql.exec("SELECT endpoint, p256dh, auth FROM web_push_subscriptions").toArray();
              const bPayload = { title: broadcast.title, body: broadcast.message, kind: "activity", tag: `zager_bc_${broadcast.id}`, url: "/" };
              for (const sub of subs) {
                const res = await sendWebPushMessage(sub, bPayload, vapid, 86400).catch(() => null);
                if (res?.gone) this.sql.exec("DELETE FROM web_push_subscriptions WHERE endpoint = ?", sub.endpoint);
              }
            }
          } catch { /* ignore web push broadcast error */ }
        }
        if (body.sendPush && this.fcmServiceAccount) {
          try {
            const accessToken = await this.getFcmAccessToken();
            const account = JSON.parse(this.fcmServiceAccount);
            const tokens = this.sql.exec("SELECT token FROM push_tokens").toArray();
            if (accessToken) {
              for (const row of tokens) {
                const res = await fetch(`https://fcm.googleapis.com/v1/projects/${account.project_id}/messages:send`, {
                  method: "POST",
                  headers: { Authorization: `Bearer ${accessToken}`, "Content-Type": "application/json" },
                  body: JSON.stringify({
                    message: {
                      token: row.token,
                      notification: { title: broadcast.title, body: broadcast.message },
                      android: {
                        priority: "high",
                        ttl: "86400s",
                        notification: {
                          channel_id: "zager_activity_v1",
                          tag: `zager_bc_${broadcast.id}`,
                          sound: "default",
                          default_vibrate_timings: true,
                          icon: "ic_zager_notification"
                        }
                      },
                      data: { kind: "activity", friendId: "", title: broadcast.title, body: broadcast.message }
                    }
                  })
                }).catch(() => null);
                if (res && (res.status === 404 || res.status === 410)) {
                  this.sql.exec("DELETE FROM push_tokens WHERE token = ?", row.token);
                  this.fcmTokenCache.clear();
                }
              }
            }
          } catch { /* ignore push error */ }
        }
        this.logAdminAudit("BROADCAST", "system", broadcast.id, `[${broadcast.level}] ${broadcast.title}`, request);
        return jsonResponse({ ok: true, broadcast, deliveredSockets });
      }

      if (pathname === "/api/admin/audit-logs" && request.method === "GET") {
        const rows = this.sql.exec("SELECT * FROM admin_audit_logs ORDER BY created_at DESC LIMIT 150").toArray();
        return jsonResponse({
          logs: rows.map((l) => ({
            id: l.id, action: l.action, targetType: l.target_type, targetId: l.target_id,
            detail: l.detail, ip: l.ip, createdAt: Number(l.created_at)
          }))
        });
      }

      return jsonResponse({ error: "Not Found" }, 404);
    }

    // 3. Register
    if (pathname === "/api/register" && request.method === "POST") {
      const cfg = this.getServerConfig();
      if (cfg.maintenanceEnabled) {
        return jsonResponse({ error: cfg.maintenanceMessage, maintenance: true }, 503);
      }
      if (!cfg.allowRegistration) {
        return jsonResponse({ error: "Máy chủ tạm ngừng đăng ký tài khoản mới" }, 403);
      }
      const body = await request.json().catch(() => ({}));
      const created = await this.createAccountRecord(body);
      if (created.error) {
        return jsonResponse({ error: created.error }, created.status || 400);
      }
      const acc = created.user;
      const session = await createToken(acc.id, this.secret);
      this.sql.exec("INSERT INTO sessions (session_id,user_id,device_name,created_at,last_seen) VALUES (?,?,?,?,?)", session.sessionId, acc.id, String(body.deviceName || "Thiết bị Android").slice(0, 80), acc.createdAt, acc.createdAt);
      return jsonResponse({ token: session.token, user: acc }, 201);
    }

    // 4. Login
    if (pathname === "/api/login" && request.method === "POST") {
      const body = await request.json().catch(() => ({}));
      const normalized = String(body.username || "").trim().toLowerCase().replace(/^@/, "");
      const clientIp = request.headers.get("CF-Connecting-IP") || "unknown";
      const rateKey = `${clientIp}:${normalized}`;
      const rate = this.checkLoginRateLimit(rateKey);
      if (!rate.allowed) {
        return jsonResponse({ error: `Quá nhiều lần đăng nhập sai. Thử lại sau ${rate.retrySeconds} giây.` }, 429);
      }
      const rows = this.sql
        .exec("SELECT * FROM users WHERE username = ?", normalized)
        .toArray();
      if (!rows.length) {
        this.recordLoginFailure(rateKey);
        return jsonResponse({ error: "Sai tên đăng nhập hoặc mật khẩu" }, 401);
      }
      const user = rows[0];
      const passwordCheck = await verifyPassword(String(body.password || ""), user.salt, user.password_hash);
      if (!passwordCheck.ok) {
        this.recordLoginFailure(rateKey);
        return jsonResponse({ error: "Sai tên đăng nhập hoặc mật khẩu" }, 401);
      }
      if (user.banned_at) {
        return jsonResponse({ error: `Tài khoản đã bị khóa${user.ban_reason ? `: ${user.ban_reason}` : ""}` }, 403);
      }
      this.clearLoginFailures(rateKey);
      if (passwordCheck.needsUpgrade) {
        const upgradedHash = await hashPassword(String(body.password || ""), user.salt);
        this.sql.exec("UPDATE users SET password_hash = ? WHERE id = ?", upgradedHash, user.id);
        this.invalidateUserCache(user.id);
      }
      const session = await createToken(user.id, this.secret);
      const now = Date.now();
      this.sql.exec("INSERT INTO sessions (session_id,user_id,device_name,created_at,last_seen) VALUES (?,?,?,?,?)", session.sessionId, user.id, String(body.deviceName || "Thiết bị Android").slice(0, 80), now, now);
      return jsonResponse({ token: session.token, user: this.selfUserDto(user) });
    }

    // 4b. QR Web Login (create + poll)
    if (pathname === "/api/auth/qr/create" && request.method === "POST") {
      const now = Date.now();
      this.sql.exec("DELETE FROM qr_login_sessions WHERE expires_at < ?", now - 60000);
      const code = crypto.randomUUID().replace(/-/g, "").slice(0, 20).toUpperCase();
      const expiresAt = now + 120 * 1000;
      this.sql.exec("INSERT INTO qr_login_sessions (code,status,token,user_id,expires_at,created_at) VALUES (?,?,?,?,?,?)", code, "pending", null, null, expiresAt, now);
      return jsonResponse({ code, qrPayload: `ZAGER_QR:${code}`, expiresAt });
    }

    if (pathname === "/api/auth/qr/status" && request.method === "GET") {
      const code = String(url.searchParams.get("code") || "").trim().toUpperCase();
      if (!code) return jsonResponse({ status: "expired" });
      const row = this.sql.exec("SELECT * FROM qr_login_sessions WHERE code = ?", code).toArray()[0];
      if (!row || Number(row.expires_at) < Date.now()) {
        return jsonResponse({ status: "expired" });
      }
      if (row.status === "approved" && row.token && row.user_id) {
        const u = this.getUserById(row.user_id);
        this.sql.exec("DELETE FROM qr_login_sessions WHERE code = ?", code);
        if (!u) return jsonResponse({ status: "expired" });
        return jsonResponse({ status: "approved", token: row.token, user: this.selfUserDto(u) });
      }
      return jsonResponse({ status: "pending", expiresAt: Number(row.expires_at) });
    }

    if (pathname === "/api/files/status" && request.method === "GET") {
      const user = await this.requireAuth(request, url);
      if (!user) return jsonResponse({ error: "Phiên đăng nhập không hợp lệ" }, 401);
      const fileId = String(url.searchParams.get("fileId") || "");
      const file = this.sql.exec("SELECT size_bytes FROM file_meta WHERE id = ? AND owner_id = ?", fileId, user.id).toArray()[0];
      if (!file) return jsonResponse({ error: "Không tìm thấy lượt tải lên" }, 404);
      const chunks = this.sql.exec("SELECT chunk_index FROM file_chunks WHERE file_id = ? ORDER BY chunk_index", fileId).toArray().map((row) => Number(row.chunk_index));
      return jsonResponse({ fileId, sizeBytes: Number(file.size_bytes), uploadedChunks: chunks });
    }

    // 5. Authenticated File Download (lazy-streamed from SQLite chunks, supports Bearer or ?token= and Range)
    if (pathname.startsWith("/api/files/") && (request.method === "GET" || request.method === "HEAD")) {
      const user = await this.requireAuth(request, url);
      if (!user) return jsonResponse({ error: "Phiên đăng nhập không hợp lệ" }, 401);
      const fileId = pathname.slice("/api/files/".length);
      const nowMeta = Date.now();
      const cachedMeta = this.fileMetaCache.get(fileId);
      let meta = cachedMeta && cachedMeta.exp > nowMeta ? cachedMeta.meta : null;
      if (!meta) {
        const metas = this.sql.exec("SELECT * FROM file_meta WHERE id = ?", fileId).toArray();
        if (!metas.length) return jsonResponse({ error: "Không tìm thấy tệp" }, 404);
        meta = metas[0];
        if (this.fileMetaCache.size > 1000) this.fileMetaCache.clear();
        this.fileMetaCache.set(fileId, { meta, exp: nowMeta + 300_000 });
      }
      if (!this.canAccessFile(user.id, fileId, meta.owner_id)) {
        return jsonResponse({ error: "Bạn không có quyền truy cập tệp này" }, 403);
      }

      const sql = this.sql;
      const totalSize = Number(meta.size_bytes);
      const rangeHeader = request.headers.get("Range");
      const baseHeaders = {
        "Content-Type": inferMediaMime(meta.file_name, meta.mime_type),
        "Content-Disposition": `inline; filename*=UTF-8''${encodeURIComponent(meta.file_name)}`,
        "Accept-Ranges": "bytes",
        "Cache-Control": "private, max-age=3600",
        ...CORS_HEADERS
      };
      if (request.method === "HEAD") {
        return new Response(null, { status: 200, headers: { ...baseHeaders, "Content-Length": String(totalSize) } });
      }

      const totalChunks = Number(meta.total_chunks);
      if (meta.storage_backend === "r2" && this.env?.ZAGER_R2) {
        const r2Key = `files/${fileId}`;
        if (rangeHeader && totalSize > 0) {
          const m = rangeHeader.match(/bytes=(\d*)-(\d*)/);
          if (m) {
            const start = m[1] ? Number(m[1]) : 0;
            const end = m[2] ? Math.min(totalSize - 1, Number(m[2])) : totalSize - 1;
            if (!Number.isFinite(start) || !Number.isFinite(end) || start > end || start >= totalSize) {
              return new Response(null, { status: 416, headers: { "Content-Range": `bytes */${totalSize}`, ...CORS_HEADERS } });
            }
            const length = end - start + 1;
            const obj = await this.env.ZAGER_R2.get(r2Key, { range: { offset: start, length } });
            if (obj && obj.body) {
              return new Response(obj.body, {
                status: 206,
                headers: {
                  ...baseHeaders,
                  "Content-Range": `bytes ${start}-${end}/${totalSize}`,
                  "Content-Length": String(length)
                }
              });
            }
          }
        }
        const obj = await this.env.ZAGER_R2.get(r2Key);
        if (obj && obj.body) {
          return new Response(obj.body, {
            status: 200,
            headers: {
              ...baseHeaders,
              "Content-Length": String(totalSize || obj.size)
            }
          });
        }
      } else if (this.env?.ZAGER_R2 && totalSize > 0 && totalSize <= 25 * 1024 * 1024 && totalChunks > 0) {
        this.ctx.waitUntil(this.uploadFileChunksToR2(fileId, totalChunks, totalSize, meta.mime_type));
      }

      if (rangeHeader && totalSize > 0) {
        const m = rangeHeader.match(/bytes=(\d*)-(\d*)/);
        if (m) {
          const start = m[1] ? Number(m[1]) : 0;
          const end = m[2] ? Math.min(totalSize - 1, Number(m[2])) : totalSize - 1;
          if (!Number.isFinite(start) || !Number.isFinite(end) || start > end || start >= totalSize) {
            return new Response(null, { status: 416, headers: { "Content-Range": `bytes */${totalSize}`, ...CORS_HEADERS } });
          }
          const CHUNK_SIZE = 512 * 1024;
          const slices = [];
          if (totalChunks > 0 && Math.ceil(totalSize / CHUNK_SIZE) === totalChunks) {
            // O(1) fast path: fixed 512KB chunks (avoids reading every BLOB row in SQLite)
            const firstIdx = Math.floor(start / CHUNK_SIZE);
            const lastIdx = Math.min(totalChunks - 1, Math.floor(end / CHUNK_SIZE));
            for (let idx = firstIdx; idx <= lastIdx; idx++) {
              const cStart = idx * CHUNK_SIZE;
              const cLen = idx === totalChunks - 1 ? totalSize - cStart : CHUNK_SIZE;
              slices.push({
                idx,
                from: Math.max(0, start - cStart),
                to: Math.min(cLen - 1, end - cStart)
              });
            }
          } else {
            const chunkMeta = sql
              .exec("SELECT chunk_index, length(data) AS len FROM file_chunks WHERE file_id = ? ORDER BY chunk_index", fileId)
              .toArray();
            let offset = 0;
            for (const cm of chunkMeta) {
              const len = Number(cm.len);
              const cStart = offset;
              const cEnd = offset + len - 1;
              offset += len;
              if (cEnd < start) continue;
              if (cStart > end) break;
              slices.push({ idx: Number(cm.chunk_index), from: Math.max(0, start - cStart), to: Math.min(len - 1, end - cStart) });
            }
          }
          let pos = 0;
          const rangeStream = new ReadableStream({
            pull(controller) {
              while (pos < slices.length) {
                const s = slices[pos++];
                const row = sql.exec("SELECT data FROM file_chunks WHERE file_id = ? AND chunk_index = ?", fileId, s.idx).toArray();
                if (row.length > 0 && row[0].data) {
                  const full = new Uint8Array(row[0].data);
                  controller.enqueue(full.subarray(s.from, s.to + 1));
                  return;
                }
              }
              controller.close();
            }
          });
          return new Response(rangeStream, {
            status: 206,
            headers: {
              ...baseHeaders,
              "Content-Range": `bytes ${start}-${end}/${totalSize}`,
              "Content-Length": String(end - start + 1)
            }
          });
        }
      }

      let nextChunk = 0;
      const stream = new ReadableStream({
        pull(controller) {
          while (nextChunk < totalChunks) {
            const idx = nextChunk++;
            const row = sql
              .exec("SELECT data FROM file_chunks WHERE file_id = ? AND chunk_index = ?", fileId, idx)
              .toArray();
            if (row.length > 0 && row[0].data) {
              controller.enqueue(new Uint8Array(row[0].data));
              return;
            }
          }
          controller.close();
        }
      });

      return new Response(stream, {
        status: 200,
        headers: {
          ...baseHeaders,
          "Content-Length": String(totalSize)
        }
      });
    }

    // Authenticated routes below
    const user = await this.requireAuth(request, url);
    if (!user) return jsonResponse({ error: "Phiên đăng nhập không hợp lệ" }, 401);

    const srvCfg = this.getServerConfig();
    if (
      srvCfg.maintenanceEnabled &&
      request.method === "POST" &&
      (pathname.startsWith("/api/messages") ||
        pathname.startsWith("/api/groups") ||
        pathname.startsWith("/api/files/init") ||
        pathname.startsWith("/api/files/chunk") ||
        pathname.startsWith("/api/files/complete") ||
        pathname === "/api/friends/add")
    ) {
      return jsonResponse({ error: srvCfg.maintenanceMessage, maintenance: true }, 503);
    }

    if (pathname === "/api/me" && request.method === "GET") {
      return jsonResponse({ user: this.selfUserDto(user) });
    }

    if (pathname === "/api/me" && request.method === "POST") {
      const body = await request.json().catch(() => ({}));
      const nextName = body.displayName == null ? user.display_name : String(body.displayName).trim().slice(0, 60) || user.display_name;
      const nextBio = body.bio == null ? user.bio : String(body.bio).trim().slice(0, 160);
      let nextAvatar = user.avatar_file_id || null;
      if (body.avatarFileId !== undefined) {
        if (!body.avatarFileId) nextAvatar = null;
        else {
          const fid = String(body.avatarFileId);
          const exists = this.sql.exec("SELECT id FROM file_meta WHERE id = ? AND owner_id = ?", fid, user.id).toArray().length > 0;
          if (!exists) return jsonResponse({ error: "Không tìm thấy tệp ảnh đại diện" }, 404);
          nextAvatar = fid;
        }
      }
      this.sql.exec("UPDATE users SET display_name = ?, bio = ?, avatar_file_id = ? WHERE id = ?", nextName, nextBio, nextAvatar, user.id);
      this.invalidateUserCache(user.id);
      const updated = this.getUserById(user.id);
      this.broadcastUserUpdate(updated);
      return jsonResponse({ user: this.selfUserDto(updated) });
    }

    if (pathname === "/api/chats/clear" && request.method === "POST") {
      const body = await request.json().catch(() => ({}));
      const kind = body.kind === "group" ? "group" : "dm";
      const targetId = String(body.targetId || "");
      if (!targetId) return jsonResponse({ error: "Thiếu cuộc trò chuyện" }, 400);
      const now = Date.now();
      this.sql.exec(
        "INSERT OR REPLACE INTO chat_clears (user_id, chat_key, cleared_at) VALUES (?, ?, ?)",
        user.id, `${kind}:${targetId}`, now
      );
      return jsonResponse({ ok: true, clearedAt: now });
    }

    if (pathname === "/api/devices" && request.method === "GET") {
      const rows = this.sql.exec("SELECT session_id,device_name,created_at,last_seen,revoked_at FROM sessions WHERE user_id = ? ORDER BY last_seen DESC", user.id).toArray();
      return jsonResponse({ devices: rows.filter((d) => !d.revoked_at).map((d) => ({ id: d.session_id, deviceName: d.device_name, createdAt: Number(d.created_at), lastSeen: Number(d.last_seen), current: d.session_id === user.sessionId })) });
    }

    const revokeDeviceRoute = pathname.match(/^\/api\/devices\/([^/]+)\/revoke$/);
    if (revokeDeviceRoute && request.method === "POST") {
      const deviceId = revokeDeviceRoute[1];
      const result = this.sql.exec("UPDATE sessions SET revoked_at = ? WHERE session_id = ? AND user_id = ? AND revoked_at IS NULL", Date.now(), deviceId, user.id);
      this.invalidateSessionCache(deviceId, null);
      return jsonResponse({ ok: true, revokedCurrentDevice: deviceId === user.sessionId });
    }

    if (pathname === "/api/backup" && request.method === "GET") {
      const messages = this.sql.exec(`SELECT * FROM messages WHERE from_user_id = ? OR to_user_id = ? ORDER BY timestamp`, user.id, user.id).toArray().map((m) => ({
        id: m.id, fromUserId: m.from_user_id, toUserId: m.to_user_id, type: m.type, content: m.content,
        fileId: m.file_id, fileName: m.file_name, fileSizeBytes: Number(m.file_size_bytes), mimeType: m.mime_type, timestamp: Number(m.timestamp),
        meta: this.sql.exec("SELECT status,reply_to_id,edited_at,deleted_at FROM message_meta WHERE message_id = ?", m.id).toArray()[0] || null
      }));
      const groupMessages = this.sql.exec(`SELECT gm.* FROM group_messages gm JOIN group_members m ON m.group_id = gm.group_id
        WHERE m.user_id = ? ORDER BY gm.timestamp`, user.id).toArray().map((m) => ({
        id: m.id, groupId: m.group_id, fromUserId: m.from_user_id, type: m.type, content: m.content,
        fileId: m.file_id, fileName: m.file_name, fileSizeBytes: Number(m.file_size_bytes), mimeType: m.mime_type,
        timestamp: Number(m.timestamp), replyToMessageId: m.reply_to_id
      }));
      const chatPreferences = this.sql.exec("SELECT * FROM chat_preferences WHERE user_id = ?", user.id).toArray();
      return jsonResponse({ schemaVersion: 1, createdAt: Date.now(), messages, groupMessages, chatPreferences });
    }

    if (pathname === "/api/backup" && request.method === "POST") {
      const body = await request.json().catch(() => null);
      if (!body || body.schemaVersion !== 1 || !Array.isArray(body.messages)) return jsonResponse({ error: "Tệp sao lưu không hợp lệ" }, 400);
      let imported = 0;
      for (const item of body.messages.slice(0, 25000)) {
        const fromId = String(item.fromUserId || "");
        const toId = String(item.toUserId || "");
        if (!item.id || !((fromId === user.id && this.areFriends(user.id, toId)) || (toId === user.id && this.areFriends(user.id, fromId)))) continue;
        const isReadVal = (item.meta?.status === "READ" || item.type === "SYSTEM") ? 1 : 0;
        this.sql.exec(`INSERT OR IGNORE INTO messages (id,from_user_id,to_user_id,type,content,file_id,file_name,file_size_bytes,mime_type,timestamp,is_read)
          VALUES (?,?,?,?,?,?,?,?,?,?,?)`, String(item.id).slice(0, 100), fromId, toId, String(item.type || "TEXT"), String(item.content || "").slice(0, 10000), item.fileId || null, item.fileName || null, Number(item.fileSizeBytes || 0), item.mimeType || null, Number(item.timestamp || Date.now()), isReadVal);
        if (item.meta) {
          this.sql.exec("INSERT OR IGNORE INTO message_meta (message_id,status,reply_to_id,edited_at,deleted_at) VALUES (?,?,?,?,?)", String(item.id), String(item.meta.status || "SENT"), item.meta.reply_to_id || null, item.meta.edited_at || null, item.meta.deleted_at || null);
        }
        imported++;
      }
      let importedGroupMessages = 0;
      if (Array.isArray(body.groupMessages)) {
        for (const item of body.groupMessages.slice(0, 25000)) {
          const groupId = String(item.groupId || "");
          if (!this.sql.exec("SELECT 1 FROM group_members WHERE group_id = ? AND user_id = ?", groupId, user.id).toArray().length) continue;
          const fromId = String(item.fromUserId || "");
          if (!this.sql.exec("SELECT 1 FROM group_members WHERE group_id = ? AND user_id = ?", groupId, fromId).toArray().length) continue;
          this.sql.exec(`INSERT OR IGNORE INTO group_messages (id,group_id,from_user_id,type,content,file_id,file_name,file_size_bytes,mime_type,timestamp,reply_to_id)
            VALUES (?,?,?,?,?,?,?,?,?,?,?)`, String(item.id || crypto.randomUUID()).slice(0, 100), groupId, fromId, String(item.type || "TEXT"), String(item.content || "").slice(0, 10000), item.fileId || null, item.fileName || null, Number(item.fileSizeBytes || 0), item.mimeType || null, Number(item.timestamp || Date.now()), item.replyToMessageId || null);
          importedGroupMessages++;
        }
      }
      if (Array.isArray(body.chatPreferences)) {
        for (const pref of body.chatPreferences.slice(0, 500)) {
          const friendId = String(pref.friend_id || "");
          if (!this.areFriends(user.id, friendId)) continue;
          const existingPref = this.sql.exec("SELECT locked FROM chat_preferences WHERE user_id = ? AND friend_id = ?", user.id, friendId).toArray()[0];
          const lockedVal = pref.locked == null ? Number(existingPref?.locked || 0) : (pref.locked ? 1 : 0);
          this.sql.exec(`INSERT OR REPLACE INTO chat_preferences (user_id,friend_id,muted,pinned,unread,nickname,wallpaper,accent_color,notification_sound,hide_preview,locked)
            VALUES (?,?,?,?,?,?,?,?,?,?,?)`, user.id, friendId, Number(pref.muted || 0), Number(pref.pinned || 0), Number(pref.unread || 0), pref.nickname || null, pref.wallpaper || null, pref.accent_color ?? null, pref.notification_sound || "default", Number(pref.hide_preview || 0), lockedVal);
        }
      }
      return jsonResponse({ ok: true, importedMessages: imported, importedGroupMessages });
    }

    if (pathname === "/api/push/register" && request.method === "POST") {
      const body = await request.json().catch(() => ({}));
      const token = String(body.token || "").trim();
      const deviceId = String(body.deviceId || "").trim().slice(0, 128);
      if (token.length < 20 || token.length > 4096) return jsonResponse({ error: "FCM token không hợp lệ" }, 400);
      const prevOwners = deviceId
        ? this.sql.exec(
          "SELECT DISTINCT user_id FROM push_tokens WHERE (token = ? AND user_id != ?) OR (device_id = ? AND token != ?)",
          token, user.id, deviceId, token
        ).toArray()
        : this.sql.exec("SELECT user_id FROM push_tokens WHERE token = ? AND user_id != ?", token, user.id).toArray();
      this.sql.exec("DELETE FROM push_tokens WHERE token = ? AND user_id != ?", token, user.id);
      if (deviceId) {
        this.sql.exec("DELETE FROM push_tokens WHERE device_id = ? AND token != ?", deviceId, token);
      }
      this.sql.exec(
        "INSERT OR REPLACE INTO push_tokens (user_id, token, updated_at, device_id) VALUES (?, ?, ?, ?)",
        user.id, token, Date.now(), deviceId || null
      );
      this.sql.exec(
        "DELETE FROM push_tokens WHERE user_id = ? AND token NOT IN (SELECT token FROM push_tokens WHERE user_id = ? ORDER BY updated_at DESC LIMIT 5)",
        user.id, user.id
      );
      this.invalidateFcmTokens(user.id);
      for (const po of prevOwners) this.invalidateFcmTokens(po.user_id);
      return jsonResponse({ ok: true });
    }

    if (pathname === "/api/push/unregister" && request.method === "POST") {
      const body = await request.json().catch(() => ({}));
      const token = String(body.token || "").trim();
      const deviceId = String(body.deviceId || "").trim().slice(0, 128);
      if (token) {
        this.sql.exec("DELETE FROM push_tokens WHERE token = ? AND user_id = ?", token, user.id);
      }
      if (deviceId) {
        this.sql.exec("DELETE FROM push_tokens WHERE device_id = ? AND user_id = ?", deviceId, user.id);
      }
      if (token || deviceId) this.invalidateFcmTokens(user.id);
      return jsonResponse({ ok: true });
    }

    if (pathname === "/api/push/status" && request.method === "GET") {
      const fcmCheck = this.parseFcmServiceAccount();
      const androidTokensCount = this.getUserFcmTokens(user.id).length;
      let webSubsCount = 0;
      try {
        webSubsCount = Number(this.sql.exec("SELECT COUNT(*) AS c FROM web_push_subscriptions WHERE user_id = ?", user.id).toArray()[0]?.c || 0);
        if (webSubsCount === 0) this.webPushUserEmpty.add(user.id);
        else this.webPushUserEmpty.delete(user.id);
      } catch {}
      return jsonResponse({
        ok: true,
        fcmConfigured: fcmCheck.ok,
        fcmConfigError: fcmCheck.ok ? null : fcmCheck.error,
        androidTokensCount,
        webSubsCount,
        lastDiag: this.lastPushDiag.get(user.id) || null
      });
    }

    if (pathname === "/api/push/test" && request.method === "POST") {
      const body = await request.json().catch(() => ({}));
      const delaySec = Math.max(0, Math.min(15, Math.floor(Number(body.delaySec || 0) || 0)));
      const title = "Zager • Kiểm tra thông báo";
      const msgBody = delaySec > 0
        ? `Thông báo thử sau ${delaySec}s đã đến thành công!`
        : "Kết nối thông báo đẩy hoạt động bình thường!";
      const extraData = { kind: "test", forceShow: true, testId: crypto.randomUUID() };
      if (delaySec === 0) {
        const diag = await this.sendPushToUser(user.id, null, title, msgBody, null, extraData);
        return jsonResponse({ ok: true, delayed: false, delaySec: 0, diag });
      }
      this.ctx.waitUntil(
        new Promise((resolve) => setTimeout(resolve, delaySec * 1000))
          .then(() => this.sendPushToUser(user.id, null, title, msgBody, null, extraData))
          .catch(() => {})
      );
      return jsonResponse({ ok: true, delayed: true, delaySec });
    }

    if (pathname === "/api/push/web/subscribe" && request.method === "POST") {
      const body = await request.json().catch(() => ({}));
      const endpoint = String(body.endpoint || "").trim();
      const p256dh = String(body.keys?.p256dh || "").trim();
      const auth = String(body.keys?.auth || "").trim();
      const ua = String(body.userAgent || "").slice(0, 200);
      if (!isValidPushEndpoint(endpoint)) {
        return jsonResponse({ error: "Endpoint Web Push không hợp lệ" }, 400);
      }
      if (!isValidSubscriptionKeys(p256dh, auth)) {
        return jsonResponse({ error: "Khóa mã hóa Web Push không hợp lệ" }, 400);
      }
      this.sql.exec(
        "INSERT OR REPLACE INTO web_push_subscriptions (endpoint, user_id, p256dh, auth, user_agent, updated_at) VALUES (?, ?, ?, ?, ?, ?)",
        endpoint, user.id, p256dh, auth, ua, Date.now()
      );
      this.webPushUserEmpty.delete(user.id);
      return jsonResponse({ ok: true });
    }

    if (pathname === "/api/push/web/unsubscribe" && request.method === "POST") {
      const body = await request.json().catch(() => ({}));
      const endpoint = String(body.endpoint || "").trim();
      if (endpoint) {
        this.sql.exec("DELETE FROM web_push_subscriptions WHERE endpoint = ? AND user_id = ?", endpoint, user.id);
      }
      return jsonResponse({ ok: true });
    }

    if (pathname === "/api/files" && request.method === "GET") {
      const rows = this.sql.exec("SELECT id,file_name,mime_type,size_bytes,created_at,total_chunks FROM file_meta WHERE owner_id = ? ORDER BY created_at DESC", user.id).toArray();
      return jsonResponse({ files: rows.map((f) => ({ id: f.id, fileName: f.file_name, mimeType: f.mime_type, sizeBytes: Number(f.size_bytes), createdAt: Number(f.created_at), totalChunks: Number(f.total_chunks) })) });
    }

    if (pathname === "/api/files/delete" && request.method === "POST") {
      const body = await request.json().catch(() => ({}));
      const fileId = String(body.fileId || "");
      const owned = this.sql.exec("SELECT id FROM file_meta WHERE id = ? AND owner_id = ?", fileId, user.id).toArray().length > 0;
      if (!owned) return jsonResponse({ error: "Không tìm thấy tệp của bạn" }, 404);
      this.sql.exec("DELETE FROM file_chunks WHERE file_id = ?", fileId);
      this.sql.exec("DELETE FROM file_meta WHERE id = ? AND owner_id = ?", fileId, user.id);
      return jsonResponse({ ok: true });
    }

    if (pathname === "/api/users/search" && request.method === "GET") {
      const q = String(url.searchParams.get("q") || "").trim().toLowerCase().replace(/^@/, "");
      if (!q) return jsonResponse({ users: [] });
      const myFriends = new Set(this.getFriendIds(user.id));
      const all = this.sql
        .exec("SELECT id, username, display_name, bio, avatar_color, avatar_file_id, created_at FROM users WHERE id != ?", user.id)
        .toArray();
      const matches = all
        .filter((u) => {
          const privacy = this.sql.exec("SELECT searchable FROM user_privacy WHERE user_id = ?", u.id).toArray()[0];
          return (!privacy || Boolean(privacy.searchable)) && (String(u.username || "").toLowerCase().includes(q) || String(u.display_name || "").toLowerCase().includes(q));
        })
        .slice(0, 30)
        .map((u) => ({
          ...this.publicUser(u),
          isOnline: this.isUserOnline(u.id),
          isFriend: myFriends.has(u.id)
        }));
      return jsonResponse({ users: matches });
    }

    if (pathname === "/api/friends" && request.method === "GET") {
      const ids = this.getFriendIds(user.id);
      const prefsByFriend = new Map();
      const clearedByFriend = new Map();
      const nickByPairTarget = new Map();
      const unreadByFriend = new Map();
      if (ids.length > 0) {
        for (const p of this.sql.exec("SELECT * FROM chat_preferences WHERE user_id = ?", user.id).toArray()) {
          prefsByFriend.set(p.friend_id, p);
        }
        for (const c of this.sql.exec("SELECT chat_key, cleared_at FROM chat_clears WHERE user_id = ? AND chat_key LIKE 'dm:%'", user.id).toArray()) {
          clearedByFriend.set(String(c.chat_key).slice(3), Number(c.cleared_at || 0));
        }
        const pairKeys = ids.map((fid) => this.pairKey(user.id, fid));
        for (let i = 0; i < pairKeys.length; i += 400) {
          const chunk = pairKeys.slice(i, i + 400);
          const ph = chunk.map(() => "?").join(",");
          for (const nk of this.sql.exec(`SELECT pair_key, target_user_id, nickname FROM chat_nicknames WHERE pair_key IN (${ph})`, ...chunk).toArray()) {
            if (nk.nickname) nickByPairTarget.set(`${nk.pair_key}:${nk.target_user_id}`, nk.nickname);
          }
        }
        for (const ur of this.sql.exec(
          "SELECT from_user_id, COUNT(*) AS c FROM messages WHERE to_user_id = ? AND is_read = 0 GROUP BY from_user_id",
          user.id
        ).toArray()) {
          unreadByFriend.set(ur.from_user_id, Number(ur.c || 0));
        }
      }
      const preloaded = { prefsByFriend, clearedByFriend, nickByPairTarget, unreadByFriend };
      const list = ids
        .map((fid) => this.getUserById(fid))
        .filter(Boolean)
        .map((f) => this.buildFriendDto(user.id, f, preloaded))
        .sort((a, b) => Number(b.pinned) - Number(a.pinned) || b.lastMessageTime - a.lastMessageTime);
      return jsonResponse({ friends: list });
    }

    if (pathname === "/api/privacy" && request.method === "GET") {
      const row = this.sql.exec("SELECT * FROM user_privacy WHERE user_id = ?", user.id).toArray()[0] || {};
      return jsonResponse({ searchable: row.searchable == null ? true : Boolean(row.searchable), allowFriendAdd: row.allow_friend_add == null ? true : Boolean(row.allow_friend_add) });
    }

    if (pathname === "/api/calls" && request.method === "GET") {
      const rows = this.sql.exec(`SELECT c.*, u.username, u.display_name AS peer_name FROM call_history c
        JOIN users u ON u.id = c.peer_id WHERE c.owner_id = ? ORDER BY c.ended_at DESC LIMIT 200`, user.id).toArray();
      return jsonResponse({ calls: rows.map((c) => ({
        id: c.id, peerId: c.peer_id, peerUsername: c.username, peerName: c.peer_name,
        isVideo: Boolean(c.is_video), direction: c.direction, outcome: c.outcome,
        durationSeconds: Number(c.duration_seconds), startedAt: Number(c.started_at), endedAt: Number(c.ended_at)
      })) });
    }

    if (pathname === "/api/calls" && request.method === "POST") {
      const body = await request.json().catch(() => ({}));
      const peerId = String(body.peerId || "");
      const callId = String(body.callId || "");
      if (!callId) return jsonResponse({ error: "Thiếu mã cuộc gọi" }, 400);
      if (!this.areFriends(user.id, peerId)) return jsonResponse({ error: "Cuộc gọi không hợp lệ" }, 400);
      const isVideo = body.isVideo ? 1 : 0;
      const direction = body.direction === "INCOMING" ? "INCOMING" : "OUTGOING";
      const outcome = ["COMPLETED", "MISSED", "REJECTED", "CANCELLED"].includes(body.outcome) ? body.outcome : "COMPLETED";
      const duration = Math.max(0, Math.min(86400, Number(body.durationSeconds) || 0));
      const endedAt = Date.now();
      const startedAt = Math.min(endedAt, Math.max(0, Number(body.startedAt) || endedAt - duration * 1000));
      const reciprocal = direction === "INCOMING" ? "OUTGOING" : "INCOMING";
      for (const [ownerId, contactId, callDirection] of [[user.id, peerId, direction], [peerId, user.id, reciprocal]]) {
        this.sql.exec(`INSERT OR IGNORE INTO call_history (id,owner_id,peer_id,is_video,direction,outcome,duration_seconds,started_at,ended_at)
          VALUES (?,?,?,?,?,?,?,?,?)`, `${ownerId}:${String(body.callId || "")}`, ownerId, contactId, isVideo, callDirection, outcome, duration, startedAt, endedAt);
      }
      return jsonResponse({ ok: true }, 201);
    }

    if (pathname === "/api/privacy" && request.method === "POST") {
      const body = await request.json().catch(() => ({}));
      const current = this.sql.exec("SELECT * FROM user_privacy WHERE user_id = ?", user.id).toArray()[0] || { searchable: 1, allow_friend_add: 1 };
      const searchable = body.searchable == null ? Number(current.searchable) : (body.searchable ? 1 : 0);
      const allowAdd = body.allowFriendAdd == null ? Number(current.allow_friend_add) : (body.allowFriendAdd ? 1 : 0);
      this.sql.exec("INSERT OR REPLACE INTO user_privacy (user_id,searchable,allow_friend_add) VALUES (?,?,?)", user.id, searchable, allowAdd);
      return jsonResponse({ ok: true, searchable: Boolean(searchable), allowFriendAdd: Boolean(allowAdd) });
    }

    if (pathname === "/api/users/blocked" && request.method === "GET") {
      const rows = this.sql.exec("SELECT u.id,u.username,u.display_name AS displayName FROM blocked_users b JOIN users u ON u.id = b.blocked_id WHERE b.user_id = ? ORDER BY b.created_at DESC", user.id).toArray();
      return jsonResponse({ users: rows });
    }

    const blockRoute = pathname.match(/^\/api\/users\/block\/([^/]+)$/);
    if (blockRoute && request.method === "POST") {
      const blockedId = blockRoute[1];
      const body = await request.json().catch(() => ({}));
      if (blockedId === user.id || !this.getUserById(blockedId)) return jsonResponse({ error: "Tài khoản không hợp lệ" }, 400);
      if (body.blocked === false) this.sql.exec("DELETE FROM blocked_users WHERE user_id = ? AND blocked_id = ?", user.id, blockedId);
      else this.sql.exec("INSERT OR IGNORE INTO blocked_users (user_id,blocked_id,created_at) VALUES (?,?,?)", user.id, blockedId, Date.now());
      this.invalidateBlockedCache(user.id);
      return jsonResponse({ ok: true, blocked: body.blocked !== false });
    }

    const chatPrefsRoute = pathname.match(/^\/api\/chat-preferences\/([^/]+)$/);
    if (chatPrefsRoute) {
      const friendId = chatPrefsRoute[1];
      if (!this.areFriends(user.id, friendId)) return jsonResponse({ error: "Chỉ áp dụng cho bạn bè" }, 403);
      const current = this.sql.exec("SELECT * FROM chat_preferences WHERE user_id = ? AND friend_id = ?", user.id, friendId).toArray()[0] || {};
      const sharedPeerNick = this.getSharedNickname(user.id, friendId, friendId) || current.nickname || "";
      const sharedMyNick = this.getSharedNickname(user.id, friendId, user.id) || "";
      if (request.method === "GET") return jsonResponse({
        muted: Boolean(current.muted), pinned: Boolean(current.pinned), unread: Boolean(current.unread),
        nickname: sharedPeerNick, myNickname: sharedMyNick,
        wallpaper: current.wallpaper || "", accentColor: current.accent_color == null ? null : Number(current.accent_color),
        notificationSound: normalizeSoundUri(current.notification_sound), hidePreview: Boolean(current.hide_preview),
        locked: Boolean(current.locked)
      });
      if (request.method === "POST") {
        const body = await request.json().catch(() => ({}));
        const nextPeerNick = body.nickname === undefined ? sharedPeerNick : String(body.nickname || "").trim().slice(0, 40);
        const nextMyNick = body.myNickname === undefined ? sharedMyNick : String(body.myNickname || "").trim().slice(0, 40);
        const merged = {
          muted: body.muted == null ? Number(current.muted || 0) : (body.muted ? 1 : 0),
          pinned: body.pinned == null ? Number(current.pinned || 0) : (body.pinned ? 1 : 0),
          unread: body.unread == null ? Number(current.unread || 0) : (body.unread ? 1 : 0),
          nickname: nextPeerNick || null,
          wallpaper: body.wallpaper == null ? current.wallpaper || null : String(body.wallpaper).slice(0, 500),
          accentColor: body.accentColor == null ? current.accent_color ?? null : Number(body.accentColor),
          sound: body.notificationSound == null ? normalizeSoundUri(current.notification_sound) : normalizeSoundUri(body.notificationSound),
          hidePreview: body.hidePreview == null ? Number(current.hide_preview || 0) : (body.hidePreview ? 1 : 0),
          locked: body.locked == null ? Number(current.locked || 0) : (body.locked ? 1 : 0)
        };
        this.sql.exec(`INSERT OR REPLACE INTO chat_preferences (user_id,friend_id,muted,pinned,unread,nickname,wallpaper,accent_color,notification_sound,hide_preview,locked)
          VALUES (?,?,?,?,?,?,?,?,?,?,?)`, user.id, friendId, merged.muted, merged.pinned, merged.unread, merged.nickname, merged.wallpaper, merged.accentColor, merged.sound, merged.hidePreview, merged.locked);

        const peerUser = this.getUserById(friendId);
        if (body.nickname !== undefined && nextPeerNick !== sharedPeerNick) {
          this.setSharedNickname(user.id, friendId, friendId, nextPeerNick, user.id);
          this.sendToUser(friendId, { event: "chat_nickname_updated", friendId: user.id, targetUserId: friendId, nickname: nextPeerNick });
          this.sendToUser(user.id, { event: "chat_nickname_updated", friendId, targetUserId: friendId, nickname: nextPeerNick });
          if (peerUser) {
            const notice = nextPeerNick
              ? `${user.display_name} đã đặt biệt danh cho ${peerUser.display_name} là "${nextPeerNick}"`
              : `${user.display_name} đã xóa biệt danh của ${peerUser.display_name}`;
            this.insertDirectSystemMessage(user.id, friendId, notice);
          }
        }
        if (body.myNickname !== undefined && nextMyNick !== sharedMyNick) {
          this.setSharedNickname(user.id, friendId, user.id, nextMyNick, user.id);
          this.sendToUser(friendId, { event: "chat_nickname_updated", friendId: user.id, targetUserId: user.id, nickname: nextMyNick });
          this.sendToUser(user.id, { event: "chat_nickname_updated", friendId, targetUserId: user.id, nickname: nextMyNick });
          const notice = nextMyNick
            ? `${user.display_name} đã đổi biệt danh của mình thành "${nextMyNick}"`
            : `${user.display_name} đã xóa biệt danh của mình`;
          this.insertDirectSystemMessage(user.id, friendId, notice);
        }

        return jsonResponse({
          ok: true, ...merged, nickname: nextPeerNick, myNickname: nextMyNick,
          notificationSound: merged.sound, hidePreview: Boolean(merged.hidePreview),
          muted: Boolean(merged.muted), pinned: Boolean(merged.pinned), unread: Boolean(merged.unread),
          locked: Boolean(merged.locked)
        });
      }
    }

    if (pathname === "/api/friends/add" && request.method === "POST") {
      const body = await request.json().catch(() => ({}));
      const targetUsername = String(body.username || "").trim().toLowerCase().replace(/^@/, "");
      const rows = this.sql
        .exec("SELECT id, username, display_name, bio, avatar_color, avatar_file_id, created_at FROM users WHERE username = ?", targetUsername)
        .toArray();
      if (!rows.length) {
        return jsonResponse({ error: `Không tìm thấy người dùng @${targetUsername}` }, 404);
      }
      const target = rows[0];
      if (target.id === user.id) {
        return jsonResponse({ error: "Không thể tự kết bạn với chính mình" }, 400);
      }
      const privacy = this.sql.exec("SELECT allow_friend_add FROM user_privacy WHERE user_id = ?", target.id).toArray()[0];
      if (privacy && !privacy.allow_friend_add) return jsonResponse({ error: "Người dùng đã tắt quyền nhận lời mời kết bạn" }, 403);
      if (this.sql.exec("SELECT 1 FROM blocked_users WHERE user_id = ? AND blocked_id = ?", target.id, user.id).toArray().length) return jsonResponse({ error: "Người dùng đã chặn bạn" }, 403);
      if (this.areFriends(user.id, target.id)) {
        return jsonResponse({ ok: true, status: "FRIENDS", friend: this.buildFriendDto(user.id, target), message: "Hai bạn đã là bạn bè" });
      }
      const now = Date.now();
      // If the other person already sent a pending request to me -> auto-accept both directions
      const reverseReq = this.sql
        .exec("SELECT id FROM friend_requests WHERE from_user_id = ? AND to_user_id = ? AND status = 'PENDING' LIMIT 1", target.id, user.id)
        .toArray()[0];
      if (reverseReq) {
        this.sql.exec("UPDATE friend_requests SET status = 'ACCEPTED', updated_at = ? WHERE id = ?", now, reverseReq.id);
        this.sql.exec("INSERT OR IGNORE INTO friends (user_id, friend_id, created_at) VALUES (?, ?, ?)", user.id, target.id, now);
        this.sql.exec("INSERT OR IGNORE INTO friends (user_id, friend_id, created_at) VALUES (?, ?, ?)", target.id, user.id, now);
        this.invalidateFriendCache(user.id, target.id);
        this.sql.exec("UPDATE notifications SET is_read = 1 WHERE user_id = ? AND type = 'FRIEND_REQUEST' AND target_id = ?", user.id, reverseReq.id);
        this.sendToUser(target.id, { event: "friend_added", friend: this.buildFriendDto(target.id, user) });
        this.createNotification(target.id, user, "FRIEND_ACCEPTED", user.id, "đã đồng ý lời mời kết bạn của bạn");
        await this.sendPushToUser(target.id, user.id, user.display_name, "🤝 Đã đồng ý lời mời kết bạn của bạn", user.avatar_file_id || null, { kind: "activity", notifType: "FRIEND_ACCEPTED" }).catch(() => {});
        return jsonResponse({ ok: true, status: "FRIENDS", friend: this.buildFriendDto(user.id, target), message: "Hai bạn đã trở thành bạn bè!" });
      }
      const existingReq = this.sql
        .exec("SELECT id FROM friend_requests WHERE from_user_id = ? AND to_user_id = ? AND status = 'PENDING' LIMIT 1", user.id, target.id)
        .toArray()[0];
      if (existingReq) {
        return jsonResponse({ ok: true, status: "PENDING", requestId: existingReq.id, message: "Bạn đã gửi lời mời trước đó, đang chờ đồng ý" });
      }
      const reqId = crypto.randomUUID();
      this.sql.exec(
        "INSERT INTO friend_requests (id, from_user_id, to_user_id, status, created_at, updated_at) VALUES (?, ?, ?, 'PENDING', ?, ?)",
        reqId, user.id, target.id, now, now
      );
      this.sendToUser(target.id, {
        event: "friend_request_received",
        request: {
          id: reqId,
          fromUserId: user.id,
          fromUsername: user.username,
          fromName: user.display_name,
          fromAvatarColor: Number(user.avatar_color),
          fromAvatarFileId: user.avatar_file_id || null,
          toUserId: target.id,
          status: "PENDING",
          createdAt: now
        }
      });
      this.createNotification(target.id, user, "FRIEND_REQUEST", reqId, "đã gửi cho bạn lời mời kết bạn");
      await this.sendPushToUser(target.id, user.id, user.display_name, "👋 Đã gửi cho bạn lời mời kết bạn", user.avatar_file_id || null, { kind: "activity", notifType: "FRIEND_REQUEST" }).catch(() => {});
      return jsonResponse({ ok: true, status: "PENDING", requestId: reqId, message: "Đã gửi lời mời kết bạn, đang chờ đồng ý" });
    }

    if (pathname === "/api/friends/requests" && request.method === "GET") {
      const incomingRows = this.sql.exec(
        `SELECT fr.id, fr.from_user_id, fr.to_user_id, fr.status, fr.created_at,
                u.username, u.display_name, u.avatar_color, u.avatar_file_id
         FROM friend_requests fr
         JOIN users u ON u.id = fr.from_user_id
         WHERE fr.to_user_id = ? AND fr.status = 'PENDING'
         ORDER BY fr.created_at DESC LIMIT 100`,
        user.id
      ).toArray();
      const outgoingRows = this.sql.exec(
        `SELECT fr.id, fr.from_user_id, fr.to_user_id, fr.status, fr.created_at,
                u.username, u.display_name, u.avatar_color, u.avatar_file_id
         FROM friend_requests fr
         JOIN users u ON u.id = fr.to_user_id
         WHERE fr.from_user_id = ? AND fr.status = 'PENDING'
         ORDER BY fr.created_at DESC LIMIT 100`,
        user.id
      ).toArray();
      const mapRow = (r, incoming) => ({
        id: r.id,
        userId: incoming ? r.from_user_id : r.to_user_id,
        username: r.username,
        displayName: r.display_name,
        avatarColor: Number(r.avatar_color),
        avatarFileId: r.avatar_file_id || null,
        direction: incoming ? "INCOMING" : "OUTGOING",
        status: r.status,
        createdAt: Number(r.created_at)
      });
      return jsonResponse({
        incoming: incomingRows.map((r) => mapRow(r, true)),
        outgoing: outgoingRows.map((r) => mapRow(r, false))
      });
    }

    const frRespondMatch = pathname.match(/^\/api\/friends\/requests\/([^/]+)\/respond$/);
    if (frRespondMatch && request.method === "POST") {
      const reqId = frRespondMatch[1];
      const body = await request.json().catch(() => ({}));
      const action = String(body.action || "").toLowerCase();
      if (action !== "accept" && action !== "decline") {
        return jsonResponse({ error: "Hành động không hợp lệ" }, 400);
      }
      const fr = this.sql.exec("SELECT * FROM friend_requests WHERE id = ? AND to_user_id = ?", reqId, user.id).toArray()[0];
      if (!fr) return jsonResponse({ error: "Không tìm thấy lời mời kết bạn" }, 404);
      if (fr.status !== "PENDING") {
        return jsonResponse({ ok: true, status: fr.status });
      }
      const now = Date.now();
      const nextStatus = action === "accept" ? "ACCEPTED" : "DECLINED";
      this.sql.exec("UPDATE friend_requests SET status = ?, updated_at = ? WHERE id = ?", nextStatus, now, reqId);
      this.sql.exec("UPDATE notifications SET is_read = 1 WHERE user_id = ? AND type = 'FRIEND_REQUEST' AND target_id = ?", user.id, reqId);
      if (action === "accept") {
        this.sql.exec("INSERT OR IGNORE INTO friends (user_id, friend_id, created_at) VALUES (?, ?, ?)", user.id, fr.from_user_id, now);
        this.sql.exec("INSERT OR IGNORE INTO friends (user_id, friend_id, created_at) VALUES (?, ?, ?)", fr.from_user_id, user.id, now);
        this.invalidateFriendCache(user.id, fr.from_user_id);
        const sender = this.sql.exec("SELECT id, username, display_name, bio, avatar_color, avatar_file_id, created_at FROM users WHERE id = ?", fr.from_user_id).toArray()[0];
        if (sender) {
          this.sendToUser(sender.id, { event: "friend_added", friend: this.buildFriendDto(sender.id, user) });
          this.createNotification(sender.id, user, "FRIEND_ACCEPTED", user.id, "đã đồng ý lời mời kết bạn của bạn");
          await this.sendPushToUser(sender.id, user.id, user.display_name, "🤝 Đã đồng ý lời mời kết bạn của bạn", user.avatar_file_id || null, { kind: "activity", notifType: "FRIEND_ACCEPTED" }).catch(() => {});
          return jsonResponse({ ok: true, status: "ACCEPTED", friend: this.buildFriendDto(user.id, sender) });
        }
      }
      return jsonResponse({ ok: true, status: nextStatus });
    }

    const frCancelMatch = pathname.match(/^\/api\/friends\/requests\/([^/]+)\/cancel$/);
    if (frCancelMatch && request.method === "POST") {
      const reqId = frCancelMatch[1];
      const fr = this.sql.exec("SELECT * FROM friend_requests WHERE id = ? AND from_user_id = ?", reqId, user.id).toArray()[0];
      if (!fr) return jsonResponse({ error: "Không tìm thấy lời mời" }, 404);
      this.sql.exec("DELETE FROM friend_requests WHERE id = ?", reqId);
      this.sql.exec("DELETE FROM notifications WHERE user_id = ? AND type = 'FRIEND_REQUEST' AND target_id = ?", fr.to_user_id, reqId);
      return jsonResponse({ ok: true });
    }

    if (pathname === "/api/friends/unfriend" && request.method === "POST") {
      const body = await request.json().catch(() => ({}));
      const friendId = String(body.friendId || "").trim();
      if (!friendId) return jsonResponse({ error: "Thiếu friendId" }, 400);
      this.sql.exec("DELETE FROM friends WHERE (user_id = ? AND friend_id = ?) OR (user_id = ? AND friend_id = ?)", user.id, friendId, friendId, user.id);
      this.invalidateFriendCache(user.id, friendId);
      this.sql.exec(
        "UPDATE friend_requests SET status = 'DECLINED', updated_at = ? WHERE status = 'PENDING' AND ((from_user_id = ? AND to_user_id = ?) OR (from_user_id = ? AND to_user_id = ?))",
        Date.now(), user.id, friendId, friendId, user.id
      );
      this.sendToUser(friendId, { event: "friend_removed", friendId: user.id });
      this.sendToUser(user.id, { event: "friend_removed", friendId });
      return jsonResponse({ ok: true, friendId });
    }

    if (pathname === "/api/notifications" && request.method === "GET") {
      const limit = Math.min(100, Math.max(10, Number(url.searchParams.get("limit") || 60)));
      const rows = this.sql.exec(
        `SELECT n.id, n.type, n.target_id, n.body, n.is_read, n.created_at,
                n.actor_id, u.username, u.display_name, u.avatar_color, u.avatar_file_id,
                fr.status AS request_status
         FROM notifications n
         LEFT JOIN users u ON u.id = n.actor_id
         LEFT JOIN friend_requests fr ON n.type = 'FRIEND_REQUEST' AND fr.id = n.target_id
         WHERE n.user_id = ?
         ORDER BY n.created_at DESC
         LIMIT ?`,
        user.id, limit
      ).toArray();
      const unreadRow = this.sql.exec(
        "SELECT COUNT(*) AS c FROM notifications WHERE user_id = ? AND is_read = 0",
        user.id
      ).toArray()[0];
      return jsonResponse({
        unreadCount: Number(unreadRow?.c || 0),
        notifications: rows.map((r) => ({
          id: r.id,
          type: r.type,
          targetId: r.target_id || null,
          body: r.body || "",
          isRead: Boolean(r.is_read),
          createdAt: Number(r.created_at),
          actorId: r.actor_id,
          actorUsername: r.username || "",
          actorName: r.display_name || r.username || "Người dùng",
          actorAvatarColor: Number(r.avatar_color || 0xFF22D3EE),
          actorAvatarFileId: r.avatar_file_id || null,
          requestStatus: r.request_status || null
        }))
      });
    }

    if (pathname === "/api/notifications/read" && request.method === "POST") {
      const body = await request.json().catch(() => ({}));
      const ids = Array.isArray(body.ids) ? body.ids.map(String).filter(Boolean) : [];
      if (ids.length === 0) {
        this.sql.exec("UPDATE notifications SET is_read = 1 WHERE user_id = ? AND is_read = 0", user.id);
      } else {
        for (const id of ids.slice(0, 100)) {
          this.sql.exec("UPDATE notifications SET is_read = 1 WHERE id = ? AND user_id = ?", id, user.id);
        }
      }
      return jsonResponse({ ok: true });
    }

    const notifDeleteMatch = pathname.match(/^\/api\/notifications\/([^/]+)\/delete$/);
    if (notifDeleteMatch && request.method === "POST") {
      this.sql.exec("DELETE FROM notifications WHERE id = ? AND user_id = ?", notifDeleteMatch[1], user.id);
      return jsonResponse({ ok: true });
    }

    if (pathname === "/api/groups" && request.method === "GET") {
      const rows = this.sql.exec(`SELECT g.*
        FROM groups g JOIN group_members m ON m.group_id = g.id WHERE m.user_id = ? ORDER BY g.created_at DESC`, user.id).toArray();
      const membersByGroup = new Map();
      const clearedByGroup = new Map();
      const prefsByGroup = new Map();
      if (rows.length > 0) {
        const gIds = rows.map((g) => g.id);
        for (let i = 0; i < gIds.length; i += 400) {
          const chunk = gIds.slice(i, i + 400);
          const ph = chunk.map(() => "?").join(",");
          for (const m of this.sql.exec(
            `SELECT m.group_id, m.user_id AS id, m.role, u.username, u.display_name AS displayName, u.avatar_file_id AS avatarFileId
             FROM group_members m JOIN users u ON u.id = m.user_id WHERE m.group_id IN (${ph}) ORDER BY m.joined_at`,
            ...chunk
          ).toArray()) {
            let list = membersByGroup.get(m.group_id);
            if (!list) { list = []; membersByGroup.set(m.group_id, list); }
            list.push({ id: m.id, username: m.username, displayName: m.displayName, role: m.role, avatarFileId: m.avatarFileId || null });
          }
        }
        for (const c of this.sql.exec("SELECT chat_key, cleared_at FROM chat_clears WHERE user_id = ? AND chat_key LIKE 'group:%'", user.id).toArray()) {
          clearedByGroup.set(String(c.chat_key).slice(6), Number(c.cleared_at || 0));
        }
        for (const gp of this.sql.exec("SELECT * FROM group_preferences WHERE user_id = ?", user.id).toArray()) {
          prefsByGroup.set(gp.group_id, gp);
        }
      }
      const preloaded = { membersByGroup, clearedByGroup, prefsByGroup };
      const groups = rows
        .map((g) => this.buildGroupDto(user.id, g, preloaded))
        .sort((a, b) => Number(b.pinned) - Number(a.pinned) || b.lastMessageTime - a.lastMessageTime);
      return jsonResponse({ groups });
    }

    if (pathname === "/api/groups" && request.method === "POST") {
      const body = await request.json().catch(() => ({}));
      const name = String(body.name || "").trim().slice(0, 60);
      if (!name) return jsonResponse({ error: "Nhập tên nhóm" }, 400);
      const requested = Array.isArray(body.memberIds) ? [...new Set(body.memberIds.map(String))] : [];
      const memberIds = requested.filter((id) => id !== user.id && this.areFriends(user.id, id)).slice(0, 99);
      const groupId = crypto.randomUUID();
      const createdAt = Date.now();
      this.sql.exec("INSERT INTO groups (id,owner_id,name,allow_member_info_edit,info_edit_user_ids,created_at) VALUES (?,?,?,1,'[]',?)", groupId, user.id, name, createdAt);
      this.sql.exec("INSERT INTO group_members (group_id,user_id,role,joined_at) VALUES (?,?, 'ADMIN', ?)", groupId, user.id, createdAt);
      for (const memberId of memberIds) {
        this.sql.exec("INSERT INTO group_members (group_id,user_id,role,joined_at) VALUES (?,?, 'MEMBER', ?)", groupId, memberId, createdAt);
        this.sendToUser(memberId, { event: "group_added", groupId, name });
      }
      const groupRow = this.sql.exec("SELECT * FROM groups WHERE id = ?", groupId).toArray()[0];
      return jsonResponse({ group: this.buildGroupDto(user.id, groupRow) }, 201);
    }

    const groupSettingsRoute = pathname.match(/^\/api\/groups\/([^/]+)\/settings$/);
    if (groupSettingsRoute && request.method === "POST") {
      const groupId = groupSettingsRoute[1];
      const body = await request.json().catch(() => ({}));
      const group = this.sql.exec("SELECT * FROM groups WHERE id = ?", groupId).toArray()[0];
      const membership = this.sql.exec("SELECT role FROM group_members WHERE group_id = ? AND user_id = ?", groupId, user.id).toArray()[0];
      if (!group || !membership) return jsonResponse({ error: "Không tìm thấy nhóm" }, 404);
      const isAdmin = group.owner_id === user.id || ["ADMIN", "OWNER"].includes(membership.role);

      if ((body.allowMemberInfoEdit !== undefined || body.infoEditUserIds !== undefined) && !isAdmin) {
        return jsonResponse({ error: "Chỉ quản trị viên được thay đổi phân quyền nhóm" }, 403);
      }
      if ((body.name !== undefined || body.avatarFileId !== undefined) && !this.canEditGroupInfo(group, user.id)) {
        return jsonResponse({ error: "Bạn chưa được cấp quyền đổi tên hoặc ảnh nhóm" }, 403);
      }

      const nextName = body.name === undefined ? group.name : (String(body.name || "").trim().slice(0, 60) || group.name);
      let nextAvatar = group.avatar_file_id || null;
      if (body.avatarFileId !== undefined) {
        if (!body.avatarFileId) nextAvatar = null;
        else {
          const fid = String(body.avatarFileId);
          const exists = this.sql.exec("SELECT id FROM file_meta WHERE id = ?", fid).toArray().length > 0;
          if (!exists) return jsonResponse({ error: "Không tìm thấy tệp ảnh nhóm" }, 404);
          nextAvatar = fid;
        }
      }
      const nextAllowAll = body.allowMemberInfoEdit === undefined
        ? (group.allow_member_info_edit == null ? 1 : Number(group.allow_member_info_edit))
        : (body.allowMemberInfoEdit ? 1 : 0);
      const nextAllowedIds = body.infoEditUserIds === undefined
        ? (group.info_edit_user_ids || "[]")
        : JSON.stringify(Array.isArray(body.infoEditUserIds) ? [...new Set(body.infoEditUserIds.map(String))].slice(0, 200) : []);

      this.sql.exec(
        "UPDATE groups SET name = ?, avatar_file_id = ?, allow_member_info_edit = ?, info_edit_user_ids = ? WHERE id = ?",
        nextName, nextAvatar, nextAllowAll, nextAllowedIds, groupId
      );

      if (body.name !== undefined && nextName !== group.name) {
        this.insertGroupSystemMessage(groupId, user.id, `${user.display_name} đã đổi tên nhóm thành "${nextName}"`);
      }
      if (body.avatarFileId !== undefined && nextAvatar !== (group.avatar_file_id || null)) {
        this.insertGroupSystemMessage(groupId, user.id, nextAvatar ? `${user.display_name} đã cập nhật ảnh đại diện nhóm` : `${user.display_name} đã xóa ảnh đại diện nhóm`);
      }
      this.broadcastToGroup(groupId, { event: "group_updated", groupId });
      const updatedGroup = this.sql.exec("SELECT * FROM groups WHERE id = ?", groupId).toArray()[0];
      return jsonResponse({ group: this.buildGroupDto(user.id, updatedGroup) });
    }

    const groupPrefsRoute = pathname.match(/^\/api\/groups\/([^/]+)\/preferences$/);
    if (groupPrefsRoute && request.method === "POST") {
      const groupId = groupPrefsRoute[1];
      const member = this.sql.exec("SELECT 1 FROM group_members WHERE group_id = ? AND user_id = ?", groupId, user.id).toArray().length > 0;
      if (!member) return jsonResponse({ error: "Bạn không thuộc nhóm này" }, 403);
      const body = await request.json().catch(() => ({}));
      const cur = this.sql.exec("SELECT * FROM group_preferences WHERE user_id = ? AND group_id = ?", user.id, groupId).toArray()[0] || {};
      const muted = body.muted == null ? Number(cur.muted || 0) : (body.muted ? 1 : 0);
      const pinned = body.pinned == null ? Number(cur.pinned || 0) : (body.pinned ? 1 : 0);
      const wallpaper = body.wallpaper == null ? (cur.wallpaper || null) : String(body.wallpaper).slice(0, 500);
      const accentColor = body.accentColor === undefined ? (cur.accent_color ?? null) : (body.accentColor == null ? null : Number(body.accentColor));
      const hidePreview = body.hidePreview == null ? Number(cur.hide_preview || 0) : (body.hidePreview ? 1 : 0);
      const locked = body.locked == null ? Number(cur.locked || 0) : (body.locked ? 1 : 0);
      this.sql.exec(
        `INSERT OR REPLACE INTO group_preferences (user_id,group_id,muted,pinned,wallpaper,accent_color,hide_preview,locked)
         VALUES (?,?,?,?,?,?,?,?)`,
        user.id, groupId, muted, pinned, wallpaper, accentColor, hidePreview, locked
      );
      return jsonResponse({ ok: true, muted: Boolean(muted), pinned: Boolean(pinned), wallpaper: wallpaper || "", accentColor, locked: Boolean(locked) });
    }

    const groupLeaveRoute = pathname.match(/^\/api\/groups\/([^/]+)\/leave$/);
    if (groupLeaveRoute && request.method === "POST") {
      const groupId = groupLeaveRoute[1];
      const group = this.sql.exec("SELECT * FROM groups WHERE id = ?", groupId).toArray()[0];
      const membership = this.sql.exec("SELECT role FROM group_members WHERE group_id = ? AND user_id = ?", groupId, user.id).toArray()[0];
      if (!group || !membership) return jsonResponse({ error: "Bạn không thuộc nhóm này" }, 404);
      this.sql.exec("DELETE FROM group_members WHERE group_id = ? AND user_id = ?", groupId, user.id);
      this.sql.exec("DELETE FROM group_preferences WHERE group_id = ? AND user_id = ?", groupId, user.id);
      const remaining = this.sql
        .exec("SELECT user_id, role FROM group_members WHERE group_id = ? ORDER BY CASE WHEN role = 'ADMIN' THEN 0 ELSE 1 END, joined_at ASC", groupId)
        .toArray();
      if (remaining.length === 0) {
        this.sql.exec("DELETE FROM group_messages WHERE group_id = ?", groupId);
        this.sql.exec("DELETE FROM group_message_pins WHERE group_id = ?", groupId);
        this.sql.exec("DELETE FROM groups WHERE id = ?", groupId);
      } else {
        if (group.owner_id === user.id) {
          const nextOwner = remaining[0].user_id;
          this.sql.exec("UPDATE groups SET owner_id = ? WHERE id = ?", nextOwner, groupId);
          this.sql.exec("UPDATE group_members SET role = 'ADMIN' WHERE group_id = ? AND user_id = ?", groupId, nextOwner);
        }
        this.insertGroupSystemMessage(groupId, user.id, `${user.display_name} đã rời nhóm`);
        this.broadcastToGroup(groupId, { event: "group_updated", groupId });
      }
      this.sendToUser(user.id, { event: "group_removed", groupId });
      return jsonResponse({ ok: true });
    }

    const groupMembersRoute = pathname.match(/^\/api\/groups\/([^/]+)\/members$/);
    if (groupMembersRoute && request.method === "POST") {
      const groupId = groupMembersRoute[1];
      const body = await request.json().catch(() => ({}));
      const group = this.sql.exec("SELECT * FROM groups WHERE id = ?", groupId).toArray()[0];
      const membership = this.sql.exec("SELECT role FROM group_members WHERE group_id = ? AND user_id = ?", groupId, user.id).toArray()[0];
      if (!group || !membership || !["ADMIN", "OWNER"].includes(membership.role)) return jsonResponse({ error: "Chỉ quản trị viên nhóm mới được quản lý thành viên" }, 403);
      const memberId = String(body.userId || "");
      if (!memberId || (body.action === "add" && !this.areFriends(user.id, memberId))) return jsonResponse({ error: "Thành viên phải là bạn bè của quản trị viên" }, 400);
      if (body.action === "add") {
        this.sql.exec("INSERT OR IGNORE INTO group_members (group_id,user_id,role,joined_at) VALUES (?,?, 'MEMBER', ?)", groupId, memberId, Date.now());
        this.sendToUser(memberId, { event: "group_added", groupId, name: group.name });
        const addedUser = this.getUserById(memberId);
        if (addedUser) this.insertGroupSystemMessage(groupId, user.id, `${user.display_name} đã thêm ${addedUser.display_name} vào nhóm`);
        this.broadcastToGroup(groupId, { event: "group_updated", groupId });
      } else if (body.action === "remove") {
        if (memberId === group.owner_id) return jsonResponse({ error: "Không thể xóa chủ nhóm" }, 400);
        this.sql.exec("DELETE FROM group_members WHERE group_id = ? AND user_id = ?", groupId, memberId);
        this.sendToUser(memberId, { event: "group_removed", groupId });
        this.broadcastToGroup(groupId, { event: "group_updated", groupId });
      } else if (body.action === "promote" || body.action === "demote") {
        if (user.id !== group.owner_id) return jsonResponse({ error: "Chỉ chủ nhóm được đổi quyền quản trị" }, 403);
        if (memberId === group.owner_id) return jsonResponse({ error: "Chủ nhóm luôn là quản trị viên" }, 400);
        this.sql.exec("UPDATE group_members SET role = ? WHERE group_id = ? AND user_id = ?", body.action === "promote" ? "ADMIN" : "MEMBER", groupId, memberId);
        this.broadcastToGroup(groupId, { event: "group_updated", groupId });
      } else return jsonResponse({ error: "Thao tác không hợp lệ" }, 400);
      return jsonResponse({ ok: true });
    }

    const groupMsgActionRoute = pathname.match(/^\/api\/groups\/([^/]+)\/messages\/([^/]+)\/(edit|delete|react|unreact|pin|unpin)$/);
    if (groupMsgActionRoute && request.method === "POST") {
      const [, groupId, messageId, action] = groupMsgActionRoute;
      const isMember = this.sql.exec("SELECT 1 FROM group_members WHERE group_id = ? AND user_id = ?", groupId, user.id).toArray().length > 0;
      if (!isMember) return jsonResponse({ error: "Bạn không thuộc nhóm này" }, 403);
      const msg = this.sql.exec("SELECT * FROM group_messages WHERE id = ? AND group_id = ?", messageId, groupId).toArray()[0];
      if (!msg) return jsonResponse({ error: "Không tìm thấy tin nhắn nhóm" }, 404);
      const body = await request.json().catch(() => ({}));
      if (action === "edit" || action === "delete") {
        if (msg.from_user_id !== user.id || Date.now() - Number(msg.timestamp) > 15 * 60 * 1000) {
          return jsonResponse({ error: "Chỉ sửa/thu hồi tin của bạn trong 15 phút" }, 403);
        }
        const nextContent = action === "edit" ? String(body.content || "").slice(0, 10000) : "[Tin nhắn đã thu hồi]";
        this.sql.exec("UPDATE group_messages SET content = ? WHERE id = ?", nextContent, messageId);
        this.sql.exec("INSERT OR IGNORE INTO group_message_meta (message_id,reply_to_id) VALUES (?,?)", messageId, msg.reply_to_id || null);
        if (action === "edit") this.sql.exec("UPDATE group_message_meta SET edited_at = ? WHERE message_id = ?", Date.now(), messageId);
        else this.sql.exec("UPDATE group_message_meta SET deleted_at = ? WHERE message_id = ?", Date.now(), messageId);
        this.broadcastToGroup(groupId, {
          event: "group_message_mutation",
          groupId,
          messageId,
          action,
          content: nextContent
        });
      } else if (action === "react") {
        const emoji = String(body.emoji || "").slice(0, 16);
        if (!emoji) return jsonResponse({ error: "Thiếu biểu cảm" }, 400);
        this.sql.exec("INSERT OR REPLACE INTO group_message_reactions (message_id,user_id,emoji) VALUES (?,?,?)", messageId, user.id, emoji);
        this.broadcastToGroup(groupId, { event: "group_message_reaction", groupId, messageId, userId: user.id, emoji });
      } else if (action === "unreact") {
        this.sql.exec("DELETE FROM group_message_reactions WHERE message_id = ? AND user_id = ?", messageId, user.id);
        this.broadcastToGroup(groupId, { event: "group_message_reaction", groupId, messageId, userId: user.id, emoji: "" });
      } else if (action === "pin") {
        this.sql.exec("INSERT OR IGNORE INTO group_message_pins (group_id,message_id,created_at) VALUES (?,?,?)", groupId, messageId, Date.now());
        this.broadcastToGroup(groupId, { event: "group_message_pinned", groupId, messageId });
      } else if (action === "unpin") {
        this.sql.exec("DELETE FROM group_message_pins WHERE group_id = ? AND message_id = ?", groupId, messageId);
        this.broadcastToGroup(groupId, { event: "group_message_unpinned", groupId, messageId });
      }
      return jsonResponse({ ok: true });
    }

    const groupMessagesRoute = pathname.match(/^\/api\/groups\/([^/]+)\/messages$/);
    if (groupMessagesRoute) {
      const groupId = groupMessagesRoute[1];
      const member = this.sql.exec("SELECT 1 FROM group_members WHERE group_id = ? AND user_id = ?", groupId, user.id).toArray().length > 0;
      if (!member) return jsonResponse({ error: "Bạn không thuộc nhóm này" }, 403);
      if (request.method === "GET") {
        const limit = Math.max(1, Math.min(100, Number(url.searchParams.get("limit")) || 50));
        const before = Number(url.searchParams.get("before")) || Number.MAX_SAFE_INTEGER;
        const clearedAt = this.getChatClearedAt(user.id, `group:${groupId}`);
        if (!url.searchParams.get("before")) {
          const latestMsgTs = Number(this.sql.exec("SELECT MAX(timestamp) AS ts FROM group_messages WHERE group_id = ?", groupId).toArray()[0]?.ts || 0);
          const prevRead = Number(this.sql.exec("SELECT last_read_at FROM group_read_receipts WHERE group_id = ? AND user_id = ?", groupId, user.id).toArray()[0]?.last_read_at || 0);
          if (latestMsgTs > prevRead) {
            const nowRead = Math.max(Date.now(), latestMsgTs);
            this.sql.exec("INSERT INTO group_read_receipts (group_id,user_id,last_read_at) VALUES (?,?,?) ON CONFLICT(group_id,user_id) DO UPDATE SET last_read_at = excluded.last_read_at", groupId, user.id, nowRead);
            this.broadcastToGroup(groupId, { event: "group_read_updated", groupId, userId: user.id, lastReadAt: nowRead });
          }
        }
        const rows = this.sql.exec(
          `SELECT * FROM (SELECT * FROM group_messages WHERE group_id = ? AND timestamp < ? AND timestamp > ? ORDER BY timestamp DESC LIMIT ?) ORDER BY timestamp ASC`,
          groupId, before, clearedAt, limit
        ).toArray();
        const gmIds = rows.map((m) => m.id);
        const gmMetaMap = new Map();
        const gmReactionsMap = new Map();
        const gmPinSet = new Set();
        if (gmIds.length > 0) {
          const ph = gmIds.map(() => "?").join(",");
          for (const mr of this.sql.exec(`SELECT * FROM group_message_meta WHERE message_id IN (${ph})`, ...gmIds).toArray()) {
            gmMetaMap.set(mr.message_id, mr);
          }
          for (const rr of this.sql.exec(`SELECT message_id, user_id AS userId, emoji FROM group_message_reactions WHERE message_id IN (${ph})`, ...gmIds).toArray()) {
            let list = gmReactionsMap.get(rr.message_id);
            if (!list) { list = []; gmReactionsMap.set(rr.message_id, list); }
            list.push({ userId: rr.userId, emoji: rr.emoji });
          }
          for (const pr of this.sql.exec(`SELECT message_id FROM group_message_pins WHERE group_id = ? AND message_id IN (${ph})`, groupId, ...gmIds).toArray()) {
            gmPinSet.add(pr.message_id);
          }
        }
        const messages = rows.map((m) => {
          const meta = gmMetaMap.get(m.id) || {};
          const reactions = gmReactionsMap.get(m.id) || [];
          const sender = this.getUserById(m.from_user_id);
          return {
            id: m.id, groupId: m.group_id, fromUserId: m.from_user_id,
            senderName: m.type === "SYSTEM" ? "Hệ thống" : (sender?.display_name || "Thành viên"),
            senderAvatarFileId: sender?.avatar_file_id || null,
            type: m.type, content: m.content,
            fileId: m.file_id, fileName: m.file_name, fileSizeBytes: Number(m.file_size_bytes), mimeType: m.mime_type,
            timestamp: Number(m.timestamp), replyToMessageId: m.reply_to_id,
            editedAt: meta.edited_at ? Number(meta.edited_at) : null,
            isDeleted: Boolean(meta.deleted_at),
            isPinned: gmPinSet.has(m.id),
            reactions
          };
        });
        const readReceipts = this.getGroupReadReceipts(groupId);
        return jsonResponse({ messages, readReceipts, hasMore: rows.length === limit, nextBefore: rows.length ? Number(rows[0].timestamp) : null });
      }
      if (request.method === "POST") {
        const body = await request.json().catch(() => ({}));
        const message = {
          id: crypto.randomUUID(), groupId, fromUserId: user.id,
          senderName: user.display_name,
          senderAvatarFileId: user.avatar_file_id || null,
          type: String(body.type || "TEXT"), content: String(body.content || "").slice(0, 10000),
          fileId: body.fileId || null, fileName: body.fileName || null,
          fileSizeBytes: Number(body.fileSizeBytes || 0), mimeType: body.mimeType || null,
          timestamp: Date.now(), replyToMessageId: body.replyToMessageId || null,
          editedAt: null, isDeleted: false, isPinned: false, reactions: []
        };
        this.sql.exec(`INSERT INTO group_messages (id,group_id,from_user_id,type,content,file_id,file_name,file_size_bytes,mime_type,timestamp,reply_to_id)
          VALUES (?,?,?,?,?,?,?,?,?,?,?)`, message.id, groupId, user.id, message.type, message.content, message.fileId,
          message.fileName, message.fileSizeBytes, message.mimeType, message.timestamp, message.replyToMessageId);
        const groupRow = this.sql.exec("SELECT name FROM groups WHERE id = ?", groupId).toArray()[0];
        const pushTitle = groupRow?.name ? `${user.display_name} • ${groupRow.name}` : `${user.display_name} (Nhóm)`;
        const recipients = this.sql.exec("SELECT user_id FROM group_members WHERE group_id = ?", groupId).toArray();
        for (const recipient of recipients) {
          if (recipient.user_id === user.id) continue;
          this.sendToUser(recipient.user_id, { event: "group_message", message, senderName: user.display_name });
          const preview = message.type === "TEXT" ? message.content : `[${message.type}] ${message.fileName || ""}`;
          await this.sendPushToUser(
            recipient.user_id,
            null,
            pushTitle,
            preview || "Tin nhắn nhóm mới",
            user.avatar_file_id || null,
            { kind: "message", groupId, senderId: user.id, messageId: `g_${message.id}` }
          ).catch(() => {});
        }
        return jsonResponse({ message }, 201);
      }
    }

    if (pathname === "/api/messages/search" && request.method === "GET") {
      const q = String(url.searchParams.get("q") || "").trim().slice(0, 100);
      if (q.length < 2) return jsonResponse({ messages: [] });
      const rows = this.sql.exec(
        `SELECT * FROM messages WHERE (from_user_id = ? OR to_user_id = ?) AND type = 'TEXT' AND content LIKE ? ORDER BY timestamp DESC LIMIT 100`,
        user.id, user.id, `%${q}%`
      ).toArray();
      return jsonResponse({ messages: rows.map((m) => ({ id: m.id, fromUserId: m.from_user_id, toUserId: m.to_user_id, type: m.type, content: m.content, timestamp: Number(m.timestamp) })) });
    }

    const messageAction = pathname.match(/^\/api\/messages\/([^/]+)\/(read|edit|delete|react|unreact|pin|unpin)$/);
    if (messageAction && request.method === "POST") {
      const [, messageId, action] = messageAction;
      const msg = this.sql.exec("SELECT * FROM messages WHERE id = ?", messageId).toArray()[0];
      if (!msg || (msg.from_user_id !== user.id && msg.to_user_id !== user.id)) return jsonResponse({ error: "Không tìm thấy tin nhắn" }, 404);
      const body = await request.json().catch(() => ({}));
      const peerId = msg.from_user_id === user.id ? msg.to_user_id : msg.from_user_id;
      if (action === "read") {
        if (msg.to_user_id !== user.id) return jsonResponse({ error: "Không có quyền" }, 403);
        this.sql.exec("INSERT OR IGNORE INTO message_meta (message_id,status) VALUES (?,'SENT')", messageId);
        this.sql.exec("UPDATE message_meta SET status = 'READ' WHERE message_id = ?", messageId);
        this.sql.exec("UPDATE messages SET is_read = 1 WHERE id = ? AND is_read = 0", messageId);
        this.sendToUser(msg.from_user_id, { event: "message_status", messageId, status: "READ" });
      } else if (action === "edit" || action === "delete") {
        if (msg.from_user_id !== user.id || Date.now() - Number(msg.timestamp) > 15 * 60 * 1000) return jsonResponse({ error: "Chỉ sửa/thu hồi tin của bạn trong 15 phút" }, 403);
        if (action === "edit") this.sql.exec("UPDATE messages SET content = ? WHERE id = ?", String(body.content || "").slice(0, 10000), messageId);
        else this.sql.exec("UPDATE messages SET content = '[Tin nhắn đã thu hồi]' WHERE id = ?", messageId);
        this.sql.exec("INSERT OR IGNORE INTO message_meta (message_id,status) VALUES (?,'SENT')", messageId);
        if (action === "edit") this.sql.exec("UPDATE message_meta SET edited_at = ? WHERE message_id = ?", Date.now(), messageId);
        else this.sql.exec("UPDATE message_meta SET deleted_at = ? WHERE message_id = ?", Date.now(), messageId);
        this.sendToUser(msg.to_user_id, { event: action === "edit" ? "message_edited" : "message_deleted", messageId, content: action === "edit" ? String(body.content || "") : "[Tin nhắn đã thu hồi]" });
      } else if (action === "react") {
        const emoji = String(body.emoji || "").slice(0, 16);
        if (!emoji) return jsonResponse({ error: "Thiếu biểu cảm" }, 400);
        this.sql.exec("INSERT OR REPLACE INTO message_reactions (message_id,user_id,emoji) VALUES (?,?,?)", messageId, user.id, emoji);
        this.sendToUser(peerId, { event: "message_reaction", messageId, userId: user.id, emoji });
      } else if (action === "unreact") {
        this.sql.exec("DELETE FROM message_reactions WHERE message_id = ? AND user_id = ?", messageId, user.id);
        this.sendToUser(peerId, { event: "message_reaction", messageId, userId: user.id, emoji: "" });
      } else if (action === "pin") {
        this.sql.exec("INSERT OR IGNORE INTO message_pins (owner_id,friend_id,message_id,created_at) VALUES (?,?,?,?)", user.id, peerId, messageId, Date.now());
        this.sendToUser(peerId, { event: "message_pinned", messageId });
      } else if (action === "unpin") {
        this.sql.exec("DELETE FROM message_pins WHERE message_id = ?", messageId);
        this.sendToUser(peerId, { event: "message_unpinned", messageId });
      }
      return jsonResponse({ ok: true });
    }

    if (pathname.startsWith("/api/messages/") && request.method === "GET") {
      const friendId = pathname.slice("/api/messages/".length);
      if (!this.areFriends(user.id, friendId)) {
        return jsonResponse({ error: "Chỉ có thể xem tin nhắn với bạn bè" }, 403);
      }
      const limit = Math.max(1, Math.min(100, Number(url.searchParams.get("limit")) || 50));
      const before = Number(url.searchParams.get("before")) || Number.MAX_SAFE_INTEGER;
      const clearedAt = this.getChatClearedAt(user.id, `dm:${friendId}`);
      if (!url.searchParams.get("before")) {
        const unreadRows = this.sql.exec(
          `SELECT id FROM messages
           WHERE to_user_id = ? AND from_user_id = ? AND is_read = 0 AND timestamp > ?`,
          user.id, friendId, clearedAt
        ).toArray();
        if (unreadRows.length > 0) {
          this.sql.exec(
            "UPDATE messages SET is_read = 1 WHERE to_user_id = ? AND from_user_id = ? AND is_read = 0 AND timestamp > ?",
            user.id, friendId, clearedAt
          );
          for (const ur of unreadRows) {
            this.sql.exec("INSERT INTO message_meta (message_id,status) VALUES (?,'READ') ON CONFLICT(message_id) DO UPDATE SET status='READ'", ur.id);
            this.sendToUser(friendId, { event: "message_status", messageId: ur.id, status: "READ" });
          }
        }
        this.sql.exec("UPDATE chat_preferences SET unread = 0 WHERE user_id = ? AND friend_id = ? AND unread != 0", user.id, friendId);
      }
      const rows = this.sql
        .exec(
          `SELECT id, from_user_id, to_user_id, type, content, file_id, thumb_file_id, file_name, file_size_bytes, mime_type, timestamp
           FROM (
             SELECT * FROM (
               SELECT * FROM messages
               WHERE from_user_id = ? AND to_user_id = ? AND timestamp < ? AND timestamp > ?
               ORDER BY timestamp DESC LIMIT ?
             )
             UNION ALL
             SELECT * FROM (
               SELECT * FROM messages
               WHERE from_user_id = ? AND to_user_id = ? AND timestamp < ? AND timestamp > ?
               ORDER BY timestamp DESC LIMIT ?
             )
             ORDER BY timestamp DESC LIMIT ?
           ) ORDER BY timestamp ASC`,
          user.id, friendId, before, clearedAt, limit,
          friendId, user.id, before, clearedAt, limit,
          limit
        )
        .toArray();
      const dmIds = rows.map((m) => m.id);
      const dmMetaMap = new Map();
      const dmReactionsMap = new Map();
      const dmPinSet = new Set();
      if (dmIds.length > 0) {
        const ph = dmIds.map(() => "?").join(",");
        for (const mr of this.sql.exec(`SELECT * FROM message_meta WHERE message_id IN (${ph})`, ...dmIds).toArray()) {
          dmMetaMap.set(mr.message_id, mr);
        }
        for (const rr of this.sql.exec(`SELECT message_id, user_id AS userId, emoji FROM message_reactions WHERE message_id IN (${ph})`, ...dmIds).toArray()) {
          let list = dmReactionsMap.get(rr.message_id);
          if (!list) { list = []; dmReactionsMap.set(rr.message_id, list); }
          list.push({ userId: rr.userId, emoji: rr.emoji });
        }
        for (const pr of this.sql.exec(`SELECT message_id FROM message_pins WHERE message_id IN (${ph})`, ...dmIds).toArray()) {
          dmPinSet.add(pr.message_id);
        }
      }
      const messages = rows.map((m) => {
        const meta = dmMetaMap.get(m.id) || {};
        const reactions = dmReactionsMap.get(m.id) || [];
        return {
        id: m.id,
        fromUserId: m.from_user_id,
        toUserId: m.to_user_id,
        type: m.type,
        content: m.content,
        fileId: m.file_id,
        thumbFileId: m.thumb_file_id || null,
        fileName: m.file_name,
        fileSizeBytes: Number(m.file_size_bytes),
        mimeType: m.mime_type,
        timestamp: Number(m.timestamp),
        status: meta.status || "SENT",
        replyToMessageId: meta.reply_to_id || null,
        editedAt: meta.edited_at ? Number(meta.edited_at) : null,
        isDeleted: Boolean(meta.deleted_at),
        isPinned: dmPinSet.has(m.id),
        reactions
      }; });
      const nextBefore = rows.length ? Number(rows[0].timestamp) : null;
      return jsonResponse({ messages, nextBefore, hasMore: rows.length === limit });
    }

    if (pathname === "/api/messages" && request.method === "POST") {
      const body = await request.json().catch(() => ({}));
      const target = this.getUserById(String(body.toUserId || ""));
      if (!target) return jsonResponse({ error: "Không tìm thấy người nhận" }, 404);
      if (!this.areFriends(user.id, target.id)) {
        return jsonResponse({ error: "Chỉ có thể nhắn tin với bạn bè" }, 403);
      }
      if (this.sql.exec("SELECT 1 FROM blocked_users WHERE user_id = ? AND blocked_id = ?", target.id, user.id).toArray().length) {
        return jsonResponse({ error: "Người nhận đã chặn bạn" }, 403);
      }

      const msg = {
        id: crypto.randomUUID(),
        fromUserId: user.id,
        toUserId: target.id,
        type: body.type || "TEXT",
        content: String(body.content || "").slice(0, 10000),
        fileId: body.fileId || null,
        thumbFileId: body.thumbFileId || null,
        fileName: body.fileName || null,
        fileSizeBytes: Number(body.fileSizeBytes || 0),
        mimeType: body.mimeType || null,
        timestamp: Date.now(),
        status: "SENT",
        replyToMessageId: body.replyToMessageId || null,
        editedAt: null,
        isDeleted: false
      };

      this.sql.exec(
        `INSERT INTO messages (id, from_user_id, to_user_id, type, content, file_id, thumb_file_id, file_name, file_size_bytes, mime_type, timestamp)
         VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)`,
        msg.id,
        msg.fromUserId,
        msg.toUserId,
        msg.type,
        msg.content,
        msg.fileId,
        msg.thumbFileId,
        msg.fileName,
        msg.fileSizeBytes,
        msg.mimeType,
        msg.timestamp
      );
      this.sql.exec("INSERT INTO message_meta (message_id, status, reply_to_id) VALUES (?, 'SENT', ?)", msg.id, msg.replyToMessageId);
      if (this.isUserOnline(target.id)) {
        this.sql.exec("UPDATE message_meta SET status = 'DELIVERED' WHERE message_id = ?", msg.id);
        msg.status = "DELIVERED";
      }

      this.sendToUser(target.id, {
        event: "new_message",
        message: msg,
        senderName: user.display_name,
        senderAvatarFileId: user.avatar_file_id || null
      });
      await this.sendPushToUser(
        target.id,
        user.id,
        user.display_name,
        msg.type === "TEXT" ? msg.content : "Bạn có tin nhắn mới",
        user.avatar_file_id || null,
        { kind: "message", messageId: msg.id }
      ).catch(() => {});
      this.sendToUser(user.id, {
        event: "new_message",
        message: msg,
        senderName: user.display_name,
        senderAvatarFileId: user.avatar_file_id || null
      });

      return jsonResponse({ message: msg }, 201);
    }

    // Chunked File Upload into Durable Object SQLite (for offline delivery)
    if (pathname === "/api/files/init" && request.method === "POST") {
      const body = await request.json().catch(() => ({}));
      const fileId = crypto.randomUUID();
      const fileName = String(body.fileName || "tep_dinh_kem");
      const mimeType = inferMediaMime(fileName, body.mimeType);
      const sizeBytes = Number(body.sizeBytes || 0);
      this.sql.exec(
        `INSERT INTO file_meta (id, owner_id, file_name, mime_type, size_bytes, total_chunks, created_at)
         VALUES (?, ?, ?, ?, ?, 0, ?)`,
        fileId,
        user.id,
        fileName,
        mimeType,
        sizeBytes,
        Date.now()
      );
      return jsonResponse({ fileId }, 201);
    }

    if (pathname === "/api/files/chunk" && request.method === "POST") {
      const fileId = url.searchParams.get("fileId");
      const idx = Number(url.searchParams.get("index"));
      if (!fileId || !Number.isSafeInteger(idx) || idx < 0) {
        return jsonResponse({ error: "Thiếu fileId hoặc index" }, 400);
      }
      const upload = this.sql.exec("SELECT id FROM file_meta WHERE id = ? AND owner_id = ?", fileId, user.id).toArray();
      if (!upload.length) return jsonResponse({ error: "Không tìm thấy lượt tải lên" }, 404);
      const bytes = new Uint8Array(await request.arrayBuffer());
      this.sql.exec(
        "INSERT OR REPLACE INTO file_chunks (file_id, chunk_index, data) VALUES (?, ?, ?)",
        fileId,
        idx,
        bytes
      );
      return jsonResponse({ ok: true, index: idx, bytes: bytes.length });
    }

    if (pathname === "/api/files/complete" && request.method === "POST") {
      const body = await request.json().catch(() => ({}));
      const fileId = String(body.fileId || "");
      const totalChunks = Number(body.totalChunks || 0);
      const sizeBytes = Number(body.sizeBytes || 0);
      if (!fileId || !Number.isSafeInteger(totalChunks) || totalChunks < 0 || !Number.isSafeInteger(sizeBytes) || sizeBytes < 0) {
        return jsonResponse({ error: "Thông tin hoàn tất tệp không hợp lệ" }, 400);
      }
      const uploadRows = this.sql
        .exec("SELECT id FROM file_meta WHERE id = ? AND owner_id = ?", fileId, user.id)
        .toArray();
      if (!uploadRows.length) return jsonResponse({ error: "Không tìm thấy lượt tải lên" }, 404);
      const chunkStats = this.sql
        .exec("SELECT COUNT(*) AS count, MIN(chunk_index) AS first, MAX(chunk_index) AS last FROM file_chunks WHERE file_id = ?", fileId)
        .one();
      const chunkCount = Number(chunkStats.count);
      const chunksAreContiguous = totalChunks === 0
        ? chunkCount === 0
        : chunkCount === totalChunks && Number(chunkStats.first) === 0 && Number(chunkStats.last) === totalChunks - 1;
      if (!chunksAreContiguous) return jsonResponse({ error: "Tệp tải lên chưa đủ dữ liệu" }, 400);
      const uploadedSize = Number(this.sql
        .exec("SELECT COALESCE(SUM(length(data)), 0) AS size FROM file_chunks WHERE file_id = ?", fileId)
        .one().size);
      if (uploadedSize !== sizeBytes) return jsonResponse({ error: "Kích thước tệp tải lên không khớp" }, 400);
      this.sql.exec(
        "UPDATE file_meta SET total_chunks = ?, size_bytes = ? WHERE id = ?",
        totalChunks,
        sizeBytes,
        fileId
      );
      this.fileMetaCache.delete(fileId);
      const row = this.sql.exec("SELECT * FROM file_meta WHERE id = ? AND owner_id = ?", fileId, user.id).one();
      if (this.env?.ZAGER_R2 && sizeBytes > 0 && totalChunks > 0) {
        await this.uploadFileChunksToR2(fileId, totalChunks, sizeBytes, row.mime_type);
      }
      return jsonResponse({
        fileId: row.id,
        fileName: row.file_name,
        mimeType: row.mime_type,
        sizeBytes: Number(row.size_bytes)
      });
    }

    // --- v6.0.0 Authenticated Routes ---
    if (this.nextScheduledAt === null || Date.now() >= this.nextScheduledAt) {
      this.ctx.waitUntil(this.dispatchDueScheduledMessages().catch(() => {}));
    }

    // Link Preview (OG metadata, SSRF-safe, cached)
    if (pathname === "/api/link-preview" && request.method === "GET") {
      const targetRaw = String(url.searchParams.get("url") || "").trim();
      let parsed;
      try { parsed = new URL(targetRaw); } catch { return jsonResponse({ error: "URL không hợp lệ" }, 400); }
      if (!["http:", "https:"].includes(parsed.protocol)) {
        return jsonResponse({ error: "Chỉ hỗ trợ http/https" }, 400);
      }
      const host = parsed.hostname.toLowerCase();
      if (
        host === "localhost" || host === "0.0.0.0" || host === "::1" || host.endsWith(".local") ||
        /^127\./.test(host) || /^10\./.test(host) || /^192\.168\./.test(host) ||
        /^169\.254\./.test(host) || /^172\.(1[6-9]|2\d|3[01])\./.test(host)
      ) {
        return jsonResponse({ error: "Không hỗ trợ địa chỉ nội bộ" }, 400);
      }
      if (!this.linkPreviewCache) this.linkPreviewCache = new Map();
      const cached = this.linkPreviewCache.get(parsed.href);
      if (cached && Date.now() - cached.at < 3600_000) {
        return jsonResponse({ preview: cached.data });
      }
      try {
        const ctrl = new AbortController();
        const timer = setTimeout(() => ctrl.abort(), 3500);
        const resp = await fetch(parsed.href, {
          redirect: "follow",
          signal: ctrl.signal,
          headers: { "User-Agent": "ZagerBot/1.0 (+https://zager-server.24hpage.workers.dev)", "Accept": "text/html" }
        });
        clearTimeout(timer);
        if (!resp.ok) return jsonResponse({ preview: null });
        const ct = (resp.headers.get("Content-Type") || "").toLowerCase();
        if (!ct.includes("text/html")) return jsonResponse({ preview: null });
        const reader = resp.body?.getReader();
        let htmlChunk = "";
        if (reader) {
          const dec = new TextDecoder();
          let total = 0;
          while (total < 131072) {
            const { value, done } = await reader.read();
            if (done) break;
            htmlChunk += dec.decode(value, { stream: true });
            total += value.byteLength;
            if (/<\/head>/i.test(htmlChunk)) break;
          }
          try { await reader.cancel(); } catch {}
        }
        const pickMeta = (attr) => {
          const m = htmlChunk.match(new RegExp(`<meta[^>]+(?:property|name)=["']${attr}["'][^>]+content=["']([^"']+)["']`, "i"))
            || htmlChunk.match(new RegExp(`<meta[^>]+content=["']([^"']+)["'][^>]+(?:property|name)=["']${attr}["']`, "i"));
          return m ? m[1].trim() : "";
        };
        const titleTag = (htmlChunk.match(/<title[^>]*>([^<]+)<\/title>/i) || [])[1] || "";
        const unesc = (s) => s.replace(/&amp;/g, "&").replace(/&lt;/g, "<").replace(/&gt;/g, ">").replace(/&quot;/g, '"').replace(/&#39;/g, "'").trim();
        const title = unesc(pickMeta("og:title") || pickMeta("twitter:title") || titleTag).slice(0, 140);
        const description = unesc(pickMeta("og:description") || pickMeta("description") || pickMeta("twitter:description")).slice(0, 220);
        let image = unesc(pickMeta("og:image") || pickMeta("twitter:image"));
        if (image) {
          try { image = new URL(image, parsed.href).href; } catch { image = ""; }
          if (!/^https?:\/\//i.test(image)) image = "";
        }
        const data = title || description || image ? { url: parsed.href, domain: parsed.hostname.replace(/^www\./, ""), title: title || parsed.hostname, description, image } : null;
        if (this.linkPreviewCache.size >= 200) {
          const firstKey = this.linkPreviewCache.keys().next().value;
          if (firstKey) this.linkPreviewCache.delete(firstKey);
        }
        this.linkPreviewCache.set(parsed.href, { at: Date.now(), data });
        return jsonResponse({ preview: data });
      } catch {
        return jsonResponse({ preview: null });
      }
    }

    // QR Login Approve (from Mobile App)
    if (pathname === "/api/auth/qr/approve" && request.method === "POST") {
      const body = await request.json().catch(() => ({}));
      const rawCode = String(body.code || "").trim().replace(/^ZAGER_QR:/i, "").toUpperCase();
      if (!rawCode) return jsonResponse({ error: "Thiếu mã QR" }, 400);
      const row = this.sql.exec("SELECT * FROM qr_login_sessions WHERE code = ?", rawCode).toArray()[0];
      if (!row || Number(row.expires_at) < Date.now() || row.status !== "pending") {
        return jsonResponse({ error: "Mã QR đã hết hạn hoặc không hợp lệ" }, 400);
      }
      const session = await createToken(user.id, this.secret);
      const now = Date.now();
      this.sql.exec("INSERT INTO sessions (session_id,user_id,device_name,created_at,last_seen) VALUES (?,?,?,?,?)", session.sessionId, user.id, "Zager Web (QR)", now, now);
      this.sql.exec("UPDATE qr_login_sessions SET status = 'approved', token = ?, user_id = ? WHERE code = ?", session.token, user.id, rawCode);
      return jsonResponse({ ok: true });
    }

    // Zager Notes (24h status notes)
    if (pathname === "/api/notes" && request.method === "GET") {
      const now = Date.now();
      if (now - this.lastNotesCleanupAt > 10 * 60 * 1000) {
        this.lastNotesCleanupAt = now;
        const hasExpired = this.sql.exec("SELECT 1 FROM user_notes WHERE expires_at <= ? LIMIT 1", now).toArray().length > 0;
        if (hasExpired) {
          this.sql.exec("DELETE FROM note_reactions WHERE note_user_id IN (SELECT user_id FROM user_notes WHERE expires_at <= ?)", now);
          this.sql.exec("DELETE FROM user_notes WHERE expires_at <= ?", now);
        }
      }
      const friendIds = this.getFriendIds(user.id);
      const ids = [user.id, ...friendIds];
      const noteByUser = new Map();
      const reactionsByNote = new Map();
      for (let i = 0; i < ids.length; i += 400) {
        const chunk = ids.slice(i, i + 400);
        const ph = chunk.map(() => "?").join(",");
        for (const n of this.sql.exec(`SELECT * FROM user_notes WHERE user_id IN (${ph}) AND expires_at > ?`, ...chunk, now).toArray()) {
          noteByUser.set(n.user_id, n);
        }
      }
      const activeNoteOwners = [...noteByUser.keys()];
      for (let i = 0; i < activeNoteOwners.length; i += 400) {
        const chunk = activeNoteOwners.slice(i, i + 400);
        const ph = chunk.map(() => "?").join(",");
        for (const r of this.sql.exec(`SELECT note_user_id, reactor_id, emoji, created_at FROM note_reactions WHERE note_user_id IN (${ph}) ORDER BY created_at DESC`, ...chunk).toArray()) {
          let list = reactionsByNote.get(r.note_user_id);
          if (!list) { list = []; reactionsByNote.set(r.note_user_id, list); }
          list.push(r);
        }
      }
      const notes = [];
      for (const uid of ids) {
        const n = noteByUser.get(uid);
        if (!n) continue;
        const u = this.getUserById(uid);
        if (!u) continue;
        const rRows = reactionsByNote.get(uid) || [];
        const myReaction = rRows.find((r) => r.reactor_id === user.id)?.emoji || null;
        const reactions = uid === user.id
          ? rRows.map((r) => {
              const ru = this.getUserById(r.reactor_id);
              return {
                userId: r.reactor_id,
                displayName: ru?.display_name || "Người dùng",
                avatarColor: Number(ru?.avatar_color || 0xFF22D3EE),
                avatarFileId: ru?.avatar_file_id || null,
                emoji: r.emoji,
                createdAt: Number(r.created_at)
              };
            })
          : [];
        notes.push({
          userId: uid,
          username: u.username,
          displayName: u.display_name,
          avatarColor: Number(u.avatar_color),
          avatarFileId: u.avatar_file_id || null,
          text: n.text,
          musicTitle: n.music_title || "",
          musicArtist: n.music_artist || "",
          musicPreviewUrl: n.music_preview_url || "",
          musicArtworkUrl: n.music_artwork_url || "",
          updatedAt: Number(n.updated_at),
          expiresAt: Number(n.expires_at),
          myReaction,
          reactions
        });
      }
      return jsonResponse({ notes });
    }

    if (pathname === "/api/notes" && request.method === "POST") {
      const body = await request.json().catch(() => ({}));
      const clean = String(body.text || "").trim().slice(0, 60);
      const musicTitle = String(body.musicTitle || "").trim().slice(0, 60);
      const musicArtist = String(body.musicArtist || "").trim().slice(0, 60);
      const musicPreviewUrl = String(body.musicPreviewUrl || "").trim().slice(0, 400);
      const musicArtworkUrl = String(body.musicArtworkUrl || "").trim().slice(0, 400);
      const safePreview = /^https:\/\//i.test(musicPreviewUrl) ? musicPreviewUrl : "";
      const safeArtwork = /^https:\/\//i.test(musicArtworkUrl) ? musicArtworkUrl : "";
      const now = Date.now();
      this.sql.exec("DELETE FROM note_reactions WHERE note_user_id = ?", user.id);
      if (!clean && !musicTitle) {
        this.sql.exec("DELETE FROM user_notes WHERE user_id = ?", user.id);
      } else {
        this.sql.exec(
          "INSERT OR REPLACE INTO user_notes (user_id,text,music_title,music_artist,music_preview_url,music_artwork_url,updated_at,expires_at) VALUES (?,?,?,?,?,?,?,?)",
          user.id, clean, musicTitle, musicArtist, safePreview, safeArtwork, now, now + 24 * 3600 * 1000
        );
      }
      for (const fid of this.getFriendIds(user.id)) {
        this.sendToUser(fid, { event: "note_updated", userId: user.id });
      }
      return jsonResponse({ ok: true, text: clean, musicTitle, musicArtist, musicPreviewUrl: safePreview, musicArtworkUrl: safeArtwork });
    }

    const noteReactMatch = pathname.match(/^\/api\/notes\/([^/]+)\/react$/);
    if (noteReactMatch && request.method === "POST") {
      const ownerId = noteReactMatch[1];
      const body = await request.json().catch(() => ({}));
      const emoji = String(body.emoji || "").trim().slice(0, 8);
      if (!emoji) return jsonResponse({ error: "Thiếu biểu tượng cảm xúc" }, 400);
      const noteRow = this.sql.exec("SELECT user_id, text, music_title FROM user_notes WHERE user_id = ? AND expires_at > ?", ownerId, Date.now()).toArray()[0];
      if (!noteRow) return jsonResponse({ error: "Ghi chú không tồn tại hoặc đã hết hạn" }, 404);
      const existing = this.sql.exec("SELECT emoji FROM note_reactions WHERE note_user_id = ? AND reactor_id = ?", ownerId, user.id).toArray()[0];
      let myReaction = null;
      if (existing && existing.emoji === emoji) {
        this.sql.exec("DELETE FROM note_reactions WHERE note_user_id = ? AND reactor_id = ?", ownerId, user.id);
      } else {
        this.sql.exec(
          "INSERT OR REPLACE INTO note_reactions (note_user_id, reactor_id, emoji, created_at) VALUES (?, ?, ?, ?)",
          ownerId, user.id, emoji, Date.now()
        );
        myReaction = emoji;
        if (ownerId !== user.id) {
          const noteSummary = (noteRow.text || noteRow.music_title || "ghi chú").slice(0, 40);
          const msg = `đã thả ${emoji} vào ghi chú "${noteSummary}" của bạn`;
          this.createNotification(ownerId, user, "NOTE_REACTION", ownerId, msg);
          await this.sendPushToUser(ownerId, user.id, user.display_name, msg, user.avatar_file_id || null, { kind: "activity", notifType: "NOTE_REACTION" }).catch(() => {});
        }
      }
      this.sendToUser(ownerId, { event: "note_updated", userId: ownerId });
      const rRows = this.sql.exec("SELECT reactor_id, emoji, created_at FROM note_reactions WHERE note_user_id = ? ORDER BY created_at DESC", ownerId).toArray();
      const reactions = ownerId === user.id
        ? rRows.map((r) => {
            const ru = this.getUserById(r.reactor_id);
            return {
              userId: r.reactor_id,
              displayName: ru?.display_name || "Người dùng",
              avatarColor: Number(ru?.avatar_color || 0xFF22D3EE),
              avatarFileId: ru?.avatar_file_id || null,
              emoji: r.emoji,
              createdAt: Number(r.created_at)
            };
          })
        : [];
      return jsonResponse({ ok: true, myReaction, reactions });
    }

    // Active Listen Together Room Snapshot (late joiners)
    if (pathname === "/api/listen/room" && request.method === "GET") {
      const groupId = String(url.searchParams.get("groupId") || "").trim();
      const friendId = String(url.searchParams.get("friendId") || "").trim();
      let roomKey = "";
      if (groupId) {
        const isMem = this.sql.exec("SELECT 1 FROM group_members WHERE group_id = ? AND user_id = ? LIMIT 1", groupId, user.id).toArray().length > 0;
        if (!isMem) return jsonResponse({ error: "Không thuộc nhóm này" }, 403);
        roomKey = `g:${groupId}`;
      } else if (friendId) {
        roomKey = `dm:${[user.id, friendId].sort().join(":")}`;
      } else {
        return jsonResponse({ room: null });
      }
      return jsonResponse({ room: this.getProjectedMusicRoom(roomKey) });
    }

    if (pathname === "/api/listen/rooms" && request.method === "GET") {
      return jsonResponse({ rooms: this.getActiveRoomsForUser(user.id) });
    }

    // Listen Together 3.0: Personal saved playlists (1 SQLite row per playlist)
    if (pathname.startsWith("/api/listen/playlists")) {
      if (!this.playlistsTableReady) {
        try { this.sql.exec("SELECT 1 FROM user_playlists LIMIT 1"); } catch {
          this.sql.exec(`CREATE TABLE IF NOT EXISTS user_playlists (
            id TEXT PRIMARY KEY,
            user_id TEXT NOT NULL,
            name TEXT NOT NULL,
            tracks_json TEXT NOT NULL,
            created_at INTEGER NOT NULL,
            updated_at INTEGER NOT NULL
          );`);
        }
        this.playlistsTableReady = true;
      }
      const serializePl = (r) => {
        let tracks = [];
        try { tracks = JSON.parse(r.tracks_json || "[]"); } catch {}
        return { id: r.id, name: r.name, tracks: Array.isArray(tracks) ? tracks : [], updatedAt: Number(r.updated_at || r.created_at || 0) };
      };
      if (pathname === "/api/listen/playlists" && request.method === "GET") {
        const rows = this.sql.exec("SELECT * FROM user_playlists WHERE user_id = ? ORDER BY updated_at DESC LIMIT 30", user.id).toArray();
        return jsonResponse({ playlists: rows.map(serializePl) });
      }
      if (pathname === "/api/listen/playlists" && request.method === "POST") {
        const body = await request.json().catch(() => ({}));
        const name = String(body.name || "").trim().slice(0, 60);
        if (!name) return jsonResponse({ error: "Tên playlist không được để trống" }, 400);
        const tracks = Array.isArray(body.tracks)
          ? body.tracks.map((t) => this.sanitizeListenTrack(t)).filter(Boolean).slice(0, 50)
          : [];
        const id = crypto.randomUUID();
        const now = Date.now();
        this.sql.exec(
          "INSERT INTO user_playlists (id, user_id, name, tracks_json, created_at, updated_at) VALUES (?, ?, ?, ?, ?, ?)",
          id, user.id, name, JSON.stringify(tracks), now, now
        );
        return jsonResponse({ playlist: { id, name, tracks, updatedAt: now } });
      }
      const plMatch = pathname.match(/^\/api\/listen\/playlists\/([^/]+)\/(update|delete|add-track)$/);
      if (plMatch && request.method === "POST") {
        const plId = plMatch[1];
        const act = plMatch[2];
        const row = this.sql.exec("SELECT * FROM user_playlists WHERE id = ? AND user_id = ?", plId, user.id).toArray()[0];
        if (!row) return jsonResponse({ error: "Không tìm thấy playlist" }, 404);
        if (act === "delete") {
          this.sql.exec("DELETE FROM user_playlists WHERE id = ? AND user_id = ?", plId, user.id);
          return jsonResponse({ ok: true });
        }
        const body = await request.json().catch(() => ({}));
        const now = Date.now();
        if (act === "add-track") {
          const track = this.sanitizeListenTrack(body.track || body);
          if (!track) return jsonResponse({ error: "Bài hát không hợp lệ" }, 400);
          let tracks = [];
          try { tracks = JSON.parse(row.tracks_json || "[]"); } catch {}
          if (!Array.isArray(tracks)) tracks = [];
          tracks.push(track);
          tracks = tracks.slice(0, 50);
          this.sql.exec("UPDATE user_playlists SET tracks_json = ?, updated_at = ? WHERE id = ?", JSON.stringify(tracks), now, plId);
          return jsonResponse({ playlist: { id: plId, name: row.name, tracks, updatedAt: now } });
        }
        // update
        const nextName = body.name != null ? String(body.name).trim().slice(0, 60) || row.name : row.name;
        const nextTracks = Array.isArray(body.tracks)
          ? body.tracks.map((t) => this.sanitizeListenTrack(t)).filter(Boolean).slice(0, 50)
          : (() => { try { return JSON.parse(row.tracks_json || "[]"); } catch { return []; } })();
        this.sql.exec("UPDATE user_playlists SET name = ?, tracks_json = ?, updated_at = ? WHERE id = ?", nextName, JSON.stringify(nextTracks), now, plId);
        return jsonResponse({ playlist: { id: plId, name: nextName, tracks: nextTracks, updatedAt: now } });
      }
      return jsonResponse({ error: "Not found" }, 404);
    }

    // Personal Stickers
    if (pathname === "/api/stickers" && request.method === "GET") {
      const rows = this.sql.exec("SELECT * FROM user_stickers WHERE user_id = ? ORDER BY created_at DESC", user.id).toArray();
      return jsonResponse({
        stickers: rows.map((r) => ({ id: r.id, fileId: r.file_id, label: r.label || "", createdAt: Number(r.created_at) }))
      });
    }

    if (pathname === "/api/stickers" && request.method === "POST") {
      const body = await request.json().catch(() => ({}));
      const fileId = String(body.fileId || "").trim();
      if (!fileId) return jsonResponse({ error: "Thiếu fileId" }, 400);
      const id = crypto.randomUUID();
      const now = Date.now();
      const label = String(body.label || "Sticker").trim().slice(0, 30);
      this.sql.exec("INSERT INTO user_stickers (id,user_id,file_id,label,created_at) VALUES (?,?,?,?,?)", id, user.id, fileId, label, now);
      return jsonResponse({ sticker: { id, fileId, label, createdAt: now } });
    }

    if (pathname === "/api/stickers/delete" && request.method === "POST") {
      const body = await request.json().catch(() => ({}));
      this.sql.exec("DELETE FROM user_stickers WHERE id = ? AND user_id = ?", String(body.id || ""), user.id);
      return jsonResponse({ ok: true });
    }

    // Chat Folders
    if (pathname === "/api/folders" && request.method === "GET") {
      const rows = this.sql.exec("SELECT * FROM chat_folders WHERE user_id = ? ORDER BY created_at ASC", user.id).toArray();
      return jsonResponse({
        folders: rows.map((r) => {
          let targets = [];
          try { targets = JSON.parse(r.targets_json || "[]"); } catch {}
          return { id: r.id, name: r.name, targets: Array.isArray(targets) ? targets : [], createdAt: Number(r.created_at) };
        })
      });
    }

    if (pathname === "/api/folders" && request.method === "POST") {
      const body = await request.json().catch(() => ({}));
      const name = String(body.name || "").trim().slice(0, 28);
      if (!name) return jsonResponse({ error: "Vui lòng nhập tên thư mục" }, 400);
      const targets = Array.isArray(body.targets) ? body.targets.map(String) : [];
      const id = body.id ? String(body.id) : crypto.randomUUID();
      const now = Date.now();
      this.sql.exec("INSERT OR REPLACE INTO chat_folders (id,user_id,name,targets_json,created_at) VALUES (?,?,?,?,?)", id, user.id, name, JSON.stringify(targets), now);
      return jsonResponse({ folder: { id, name, targets, createdAt: now } });
    }

    const folderDeleteMatch = pathname.match(/^\/api\/folders\/([^/]+)\/delete$/);
    if (folderDeleteMatch && request.method === "POST") {
      this.sql.exec("DELETE FROM chat_folders WHERE id = ? AND user_id = ?", folderDeleteMatch[1], user.id);
      return jsonResponse({ ok: true });
    }

    // Scheduled Messages
    if (pathname === "/api/scheduled" && request.method === "GET") {
      const rows = this.sql.exec("SELECT * FROM scheduled_messages WHERE user_id = ? AND status = 'PENDING' ORDER BY send_at ASC", user.id).toArray();
      return jsonResponse({
        scheduled: rows.map((r) => ({
          id: r.id,
          targetKind: r.target_kind,
          targetId: r.target_id,
          content: r.content,
          sendAt: Number(r.send_at),
          status: r.status,
          createdAt: Number(r.created_at)
        }))
      });
    }

    if (pathname === "/api/scheduled" && request.method === "POST") {
      const body = await request.json().catch(() => ({}));
      const targetKind = body.targetKind === "group" ? "group" : "dm";
      const targetId = String(body.targetId || "").trim();
      const content = String(body.content || "").trim().slice(0, 10000);
      const sendAt = Number(body.sendAt || 0);
      if (!targetId || !content || sendAt <= Date.now()) {
        return jsonResponse({ error: "Thông tin hẹn giờ không hợp lệ" }, 400);
      }
      const id = crypto.randomUUID();
      const now = Date.now();
      this.sql.exec(
        "INSERT INTO scheduled_messages (id,user_id,target_kind,target_id,content,send_at,status,created_at) VALUES (?,?,?,?,?,?,?,?)",
        id, user.id, targetKind, targetId, content, sendAt, "PENDING", now
      );
      this.nextScheduledAt = Math.min(this.nextScheduledAt ?? Infinity, sendAt);
      await this.scheduleNextAlarm();
      return jsonResponse({ scheduled: { id, targetKind, targetId, content, sendAt, status: "PENDING", createdAt: now } });
    }

    const schedCancelMatch = pathname.match(/^\/api\/scheduled\/([^/]+)\/cancel$/);
    if (schedCancelMatch && request.method === "POST") {
      this.sql.exec("UPDATE scheduled_messages SET status = 'CANCELLED' WHERE id = ? AND user_id = ?", schedCancelMatch[1], user.id);
      this.nextScheduledAt = null;
      return jsonResponse({ ok: true });
    }

    // Forward Message to multiple DMs/Groups
    if (pathname === "/api/messages/forward" && request.method === "POST") {
      const body = await request.json().catch(() => ({}));
      const targets = Array.isArray(body.targets) ? body.targets : [];
      if (!targets.length) return jsonResponse({ error: "Chọn ít nhất 1 người nhận" }, 400);
      const type = String(body.type || "TEXT");
      const rawContent = String(body.content || "").slice(0, 9900);
      const content = type === "TEXT" && !rawContent.startsWith("↪ Đã chuyển tiếp") ? `↪ Đã chuyển tiếp\n${rawContent}` : rawContent;
      const fileId = body.fileId || null;
      const fileName = body.fileName || null;
      const fileSizeBytes = Number(body.fileSizeBytes || 0);
      const mimeType = body.mimeType || null;
      let forwardedCount = 0;
      for (const t of targets.slice(0, 20)) {
        const kind = t?.kind === "group" ? "group" : "dm";
        const tid = String(t?.id || "");
        if (!tid) continue;
        const now = Date.now();
        if (kind === "dm") {
          if (!this.areFriends(user.id, tid) || this.isBlocked(tid, user.id)) continue;
          const msg = {
            id: crypto.randomUUID(), fromUserId: user.id, toUserId: tid, type, content,
            fileId, fileName, fileSizeBytes, mimeType, timestamp: now, status: "SENT",
            replyToMessageId: null, editedAt: null, isDeleted: false, reactions: [], isPinned: false
          };
          this.sql.exec(
            "INSERT INTO messages (id,from_user_id,to_user_id,type,content,file_id,file_name,file_size_bytes,mime_type,timestamp) VALUES (?,?,?,?,?,?,?,?,?,?)",
            msg.id, msg.fromUserId, msg.toUserId, msg.type, msg.content, msg.fileId, msg.fileName, msg.fileSizeBytes, msg.mimeType, msg.timestamp
          );
          this.sql.exec("INSERT OR IGNORE INTO message_meta (message_id,status) VALUES (?,'SENT')", msg.id);
          this.sendToUser(tid, { event: "new_message", message: msg, senderName: user.display_name, senderAvatarFileId: user.avatar_file_id || null });
          this.sendToUser(user.id, { event: "new_message", message: msg, senderName: user.display_name, senderAvatarFileId: user.avatar_file_id || null });
          await this.sendPushToUser(
            tid,
            user.id,
            user.display_name,
            msg.type === "TEXT" ? msg.content : "Bạn có tin nhắn chuyển tiếp mới",
            user.avatar_file_id || null,
            { kind: "message", messageId: msg.id }
          ).catch(() => {});
          forwardedCount++;
        } else {
          const isMem = this.sql.exec("SELECT 1 FROM group_members WHERE group_id = ? AND user_id = ?", tid, user.id).toArray().length > 0;
          if (!isMem) continue;
          const gmsg = {
            id: crypto.randomUUID(), groupId: tid, fromUserId: user.id, senderName: user.display_name,
            senderAvatarFileId: user.avatar_file_id || null, type, content,
            fileId, fileName, fileSizeBytes, mimeType, timestamp: now, replyToMessageId: null,
            editedAt: null, isDeleted: false, isPinned: false, reactions: []
          };
          this.sql.exec(
            "INSERT INTO group_messages (id,group_id,from_user_id,type,content,file_id,file_name,file_size_bytes,mime_type,timestamp,reply_to_id) VALUES (?,?,?,?,?,?,?,?,?,?,?)",
            gmsg.id, tid, user.id, type, content, fileId, fileName, fileSizeBytes, mimeType, now, null
          );
          this.broadcastToGroup(tid, { event: "group_message", message: gmsg, senderName: user.display_name });
          const gRow = this.sql.exec("SELECT name FROM groups WHERE id = ?", tid).toArray()[0];
          const gTitle = gRow?.name ? `${user.display_name} • ${gRow.name}` : `${user.display_name} (Nhóm)`;
          const gPreview = type === "TEXT" ? content : `[${type}] ${fileName || ""}`;
          const gMembers = this.sql.exec("SELECT user_id FROM group_members WHERE group_id = ?", tid).toArray();
          for (const gm of gMembers) {
            if (gm.user_id === user.id) continue;
            await this.sendPushToUser(
              gm.user_id,
              null,
              gTitle,
              gPreview || "Tin nhắn nhóm mới",
              user.avatar_file_id || null,
              { kind: "message", groupId: tid, senderId: user.id, messageId: `g_${gmsg.id}` }
            ).catch(() => {});
          }
          forwardedCount++;
        }
      }
      return jsonResponse({ ok: true, forwardedCount });
    }

    // Group Polls & Group Read Receipts
    const groupReadMatch = pathname.match(/^\/api\/groups\/([^/]+)\/read$/);
    if (groupReadMatch && request.method === "POST") {
      const groupId = groupReadMatch[1];
      const isMem = this.sql.exec("SELECT 1 FROM group_members WHERE group_id = ? AND user_id = ?", groupId, user.id).toArray().length > 0;
      if (!isMem) return jsonResponse({ error: "Bạn không thuộc nhóm này" }, 403);
      const nowRead = Date.now();
      this.sql.exec("INSERT OR REPLACE INTO group_read_receipts (group_id,user_id,last_read_at) VALUES (?,?,?)", groupId, user.id, nowRead);
      this.broadcastToGroup(groupId, { event: "group_read_updated", groupId, userId: user.id, lastReadAt: nowRead });
      return jsonResponse({ ok: true, readReceipts: this.getGroupReadReceipts(groupId) });
    }

    const groupPollVoteMatch = pathname.match(/^\/api\/groups\/([^/]+)\/polls\/([^/]+)\/vote$/);
    if (groupPollVoteMatch && request.method === "POST") {
      const [, groupId, pollId] = groupPollVoteMatch;
      const isMem = this.sql.exec("SELECT 1 FROM group_members WHERE group_id = ? AND user_id = ?", groupId, user.id).toArray().length > 0;
      if (!isMem) return jsonResponse({ error: "Bạn không thuộc nhóm này" }, 403);
      const poll = this.sql.exec("SELECT * FROM group_polls WHERE id = ? AND group_id = ?", pollId, groupId).toArray()[0];
      if (!poll) return jsonResponse({ error: "Không tìm thấy bình chọn" }, 404);
      const body = await request.json().catch(() => ({}));
      const optIdx = Number(body.optionIndex);
      const opts = JSON.parse(poll.options_json || "[]");
      if (!Number.isInteger(optIdx) || optIdx < 0 || optIdx >= opts.length) {
        return jsonResponse({ error: "Lựa chọn không hợp lệ" }, 400);
      }
      const exists = this.sql.exec("SELECT 1 FROM group_poll_votes WHERE poll_id = ? AND user_id = ? AND option_index = ?", pollId, user.id, optIdx).toArray().length > 0;
      if (exists) {
        this.sql.exec("DELETE FROM group_poll_votes WHERE poll_id = ? AND user_id = ? AND option_index = ?", pollId, user.id, optIdx);
      } else {
        if (!Number(poll.multi_select)) {
          this.sql.exec("DELETE FROM group_poll_votes WHERE poll_id = ? AND user_id = ?", pollId, user.id);
        }
        this.sql.exec("INSERT OR REPLACE INTO group_poll_votes (poll_id,user_id,option_index,created_at) VALUES (?,?,?,?)", pollId, user.id, optIdx, Date.now());
      }
      const polls = this.getGroupPollsDto(groupId);
      this.broadcastToGroup(groupId, { event: "group_poll_updated", groupId });
      return jsonResponse({ ok: true, polls });
    }

    const groupPollsMatch = pathname.match(/^\/api\/groups\/([^/]+)\/polls$/);
    if (groupPollsMatch) {
      const groupId = groupPollsMatch[1];
      const isMem = this.sql.exec("SELECT 1 FROM group_members WHERE group_id = ? AND user_id = ?", groupId, user.id).toArray().length > 0;
      if (!isMem) return jsonResponse({ error: "Bạn không thuộc nhóm này" }, 403);
      if (request.method === "GET") {
        return jsonResponse({ polls: this.getGroupPollsDto(groupId) });
      }
      if (request.method === "POST") {
        const body = await request.json().catch(() => ({}));
        const question = String(body.question || "").trim().slice(0, 200);
        const options = (Array.isArray(body.options) ? body.options : []).map((o) => String(o || "").trim().slice(0, 100)).filter(Boolean);
        if (!question || options.length < 2) return jsonResponse({ error: "Cần câu hỏi và ít nhất 2 lựa chọn" }, 400);
        const pollId = crypto.randomUUID();
        const now = Date.now();
        this.sql.exec(
          "INSERT INTO group_polls (id,group_id,creator_id,question,options_json,multi_select,created_at) VALUES (?,?,?,?,?,?,?)",
          pollId, groupId, user.id, question, JSON.stringify(options), body.multiSelect ? 1 : 0, now
        );
        const sysMsg = {
          id: crypto.randomUUID(), groupId, fromUserId: user.id, senderName: "Hệ thống",
          senderAvatarFileId: null, type: "SYSTEM", content: `📊 ${user.display_name} đã tạo bình chọn: ${question}`,
          fileId: null, fileName: null, fileSizeBytes: 0, mimeType: null, timestamp: now,
          replyToMessageId: null, editedAt: null, isDeleted: false, isPinned: false, reactions: []
        };
        this.sql.exec(
          "INSERT INTO group_messages (id,group_id,from_user_id,type,content,file_id,file_name,file_size_bytes,mime_type,timestamp,reply_to_id) VALUES (?,?,?,?,?,?,?,?,?,?,?)",
          sysMsg.id, groupId, user.id, "SYSTEM", sysMsg.content, null, null, 0, null, now, null
        );
        this.broadcastToGroup(groupId, { event: "group_message", message: sysMsg, senderName: "Hệ thống" });
        this.broadcastToGroup(groupId, { event: "group_poll_updated", groupId });
        return jsonResponse({ ok: true, polls: this.getGroupPollsDto(groupId) });
      }
    }

    // Profile Wall (v8.0.0)
    if (pathname === "/api/profile/me" && request.method === "POST") {
      const body = await request.json().catch(() => ({}));
      const existing = this.sql.exec("SELECT bio, cover_file_id FROM user_profiles WHERE user_id = ?", user.id).toArray()[0];
      const nextBio = typeof body.bio === "string" ? body.bio.trim().slice(0, 300) : (existing?.bio || "");
      const nextCover = body.clearCover
        ? null
        : (typeof body.coverFileId === "string" && body.coverFileId.trim() ? body.coverFileId.trim() : (existing?.cover_file_id || null));
      this.sql.exec(
        "INSERT OR REPLACE INTO user_profiles (user_id, bio, cover_file_id, updated_at) VALUES (?, ?, ?, ?)",
        user.id, nextBio, nextCover, Date.now()
      );
      return jsonResponse({ ok: true, profile: this.getUserProfileDto(user.id, user.id) });
    }

    if (pathname === "/api/profile/posts" && request.method === "POST") {
      const body = await request.json().catch(() => ({}));
      const mediaType = String(body.mediaType || "IMAGE").toUpperCase() === "VIDEO" ? "VIDEO" : "IMAGE";
      const fileId = String(body.fileId || "").trim();
      const thumbFileId = String(body.thumbFileId || "").trim() || null;
      const caption = String(body.caption || "").trim().slice(0, 500);
      if (!fileId) return jsonResponse({ error: "Thiếu tệp ảnh/video" }, 400);
      const postId = crypto.randomUUID();
      this.sql.exec(
        "INSERT INTO profile_posts (id, user_id, media_type, file_id, thumb_file_id, caption, created_at) VALUES (?, ?, ?, ?, ?, ?, ?)",
        postId, user.id, mediaType, fileId, thumbFileId, caption, Date.now()
      );
      for (const fid of this.getFriendIds(user.id)) {
        this.sendToUser(fid, { event: "feed_updated", userId: user.id });
        this.createNotification(
          fid,
          user,
          "NEW_POST",
          postId,
          caption ? `vừa đăng bài: ${caption.slice(0, 60)}` : (mediaType === "VIDEO" ? "vừa đăng một video mới" : "vừa đăng một ảnh mới")
        );
      }
      return jsonResponse({ ok: true, profile: this.getUserProfileDto(user.id, user.id) });
    }

    const postDeleteMatch = pathname.match(/^\/api\/profile\/posts\/([^/]+)\/delete$/);
    if (postDeleteMatch && request.method === "POST") {
      const postId = postDeleteMatch[1];
      const row = this.sql.exec("SELECT user_id, file_id, thumb_file_id FROM profile_posts WHERE id = ?", postId).toArray()[0];
      if (!row) return jsonResponse({ error: "Không tìm thấy bài đăng" }, 404);
      if (row.user_id !== user.id) return jsonResponse({ error: "Không có quyền xóa bài đăng này" }, 403);
      this.sql.exec("DELETE FROM profile_post_likes WHERE post_id = ?", postId);
      this.sql.exec("DELETE FROM profile_post_comments WHERE post_id = ?", postId);
      this.sql.exec("DELETE FROM profile_posts WHERE id = ?", postId);
      this.cleanupOrphanFiles([row.file_id, row.thumb_file_id]);
      return jsonResponse({ ok: true });
    }

    const postCommentDeleteMatch = pathname.match(/^\/api\/profile\/posts\/([^/]+)\/comments\/([^/]+)(?:\/delete)?$/);
    if (postCommentDeleteMatch && (request.method === "POST" || request.method === "DELETE")) {
      const postId = postCommentDeleteMatch[1];
      const commentId = postCommentDeleteMatch[2];
      const cmt = this.sql.exec("SELECT id, user_id FROM profile_post_comments WHERE id = ? AND post_id = ?", commentId, postId).toArray()[0];
      if (!cmt) return jsonResponse({ error: "Không tìm thấy bình luận" }, 404);
      const postRow = this.sql.exec("SELECT user_id FROM profile_posts WHERE id = ?", postId).toArray()[0];
      if (cmt.user_id !== user.id && postRow?.user_id !== user.id) {
        return jsonResponse({ error: "Không có quyền xóa bình luận này" }, 403);
      }
      this.sql.exec("DELETE FROM profile_post_comments WHERE id = ?", commentId);
      return jsonResponse({ ok: true, commentId });
    }

    const postLikeMatch = pathname.match(/^\/api\/profile\/posts\/([^/]+)\/like$/);
    if (postLikeMatch && request.method === "POST") {
      const postId = postLikeMatch[1];
      const postRow = this.sql.exec("SELECT user_id FROM profile_posts WHERE id = ?", postId).toArray()[0];
      const exists = this.sql.exec("SELECT 1 FROM profile_post_likes WHERE post_id = ? AND user_id = ?", postId, user.id).toArray().length > 0;
      if (exists) {
        this.sql.exec("DELETE FROM profile_post_likes WHERE post_id = ? AND user_id = ?", postId, user.id);
      } else {
        this.sql.exec("INSERT OR REPLACE INTO profile_post_likes (post_id, user_id, created_at) VALUES (?, ?, ?)", postId, user.id, Date.now());
        if (postRow && postRow.user_id !== user.id) {
          this.sendToUser(postRow.user_id, {
            event: "post_activity",
            kind: "like",
            postId,
            fromUserId: user.id,
            fromName: user.display_name,
            fromAvatarFileId: user.avatar_file_id || null,
            preview: "đã thả tim bài đăng của bạn"
          });
          this.createNotification(postRow.user_id, user, "POST_LIKE", postId, "đã thả tim bài đăng của bạn");
          await this.sendPushToUser(postRow.user_id, user.id, user.display_name, "❤️ Đã thả tim bài đăng của bạn", user.avatar_file_id || null, { kind: "activity", notifType: "POST_LIKE" }).catch(() => {});
        }
      }
      const cnt = Number(this.sql.exec("SELECT COUNT(*) AS c FROM profile_post_likes WHERE post_id = ?", postId).toArray()[0]?.c || 0);
      return jsonResponse({ ok: true, likeCount: cnt, likedByMe: !exists });
    }

    const postCommentMatch = pathname.match(/^\/api\/profile\/posts\/([^/]+)\/comments$/);
    if (postCommentMatch && request.method === "POST") {
      const postId = postCommentMatch[1];
      const postRow = this.sql.exec("SELECT user_id FROM profile_posts WHERE id = ?", postId).toArray()[0];
      const body = await request.json().catch(() => ({}));
      const content = String(body.content || "").trim().slice(0, 400);
      if (!content) return jsonResponse({ error: "Nội dung bình luận trống" }, 400);
      const cid = crypto.randomUUID();
      const now = Date.now();
      this.sql.exec(
        "INSERT INTO profile_post_comments (id, post_id, user_id, content, created_at) VALUES (?, ?, ?, ?, ?)",
        cid, postId, user.id, content, now
      );
      if (postRow && postRow.user_id !== user.id) {
        const msg = `đã bình luận: ${content.slice(0, 80)}`;
        this.sendToUser(postRow.user_id, {
          event: "post_activity",
          kind: "comment",
          postId,
          fromUserId: user.id,
          fromName: user.display_name,
          fromAvatarFileId: user.avatar_file_id || null,
          preview: msg
        });
        this.createNotification(postRow.user_id, user, "POST_COMMENT", postId, msg);
        await this.sendPushToUser(postRow.user_id, user.id, user.display_name, `💬 ${msg}`, user.avatar_file_id || null, { kind: "activity", notifType: "POST_COMMENT" }).catch(() => {});
      }
      return jsonResponse({
        ok: true,
        comment: {
          id: cid,
          userId: user.id,
          displayName: user.display_name,
          avatarColor: Number(user.avatar_color),
          avatarFileId: user.avatar_file_id || null,
          content,
          createdAt: now
        }
      });
    }

    // Stories 24h removed in v14.2 (0 SQLite reads for legacy clients)
    if (pathname === "/api/stories" && request.method === "GET") {
      return jsonResponse({ ok: true, stories: [] });
    }
    if (pathname === "/api/stories" || pathname.startsWith("/api/stories/")) {
      return jsonResponse({ error: "Tính năng Story đã ngừng hoạt động" }, 410);
    }

    // Friends Feed (v9.0.0)
    if (pathname === "/api/feed" && request.method === "GET") {
      const allowed = new Set([user.id, ...this.getFriendIds(user.id)]);
      const postRows = this.sql.exec(
        "SELECT id, user_id, media_type, file_id, thumb_file_id, caption, created_at FROM profile_posts ORDER BY created_at DESC LIMIT 80"
      ).toArray().filter((p) => allowed.has(p.user_id)).slice(0, 50);
      const likesByPost = new Map();
      const commentsByPost = new Map();
      if (postRows.length > 0) {
        const pIds = postRows.map((p) => p.id);
        const ph = pIds.map(() => "?").join(",");
        for (const lk of this.sql.exec(`SELECT post_id, user_id FROM profile_post_likes WHERE post_id IN (${ph})`, ...pIds).toArray()) {
          let list = likesByPost.get(lk.post_id);
          if (!list) { list = []; likesByPost.set(lk.post_id, list); }
          list.push(lk);
        }
        for (const cm of this.sql.exec(`SELECT id, post_id, user_id, content, created_at FROM profile_post_comments WHERE post_id IN (${ph}) ORDER BY created_at ASC`, ...pIds).toArray()) {
          let list = commentsByPost.get(cm.post_id);
          if (!list) { list = []; commentsByPost.set(cm.post_id, list); }
          if (list.length < 50) list.push(cm);
        }
      }
      const posts = postRows.map((p) => {
        const author = this.getUserById(p.user_id);
        const likes = likesByPost.get(p.id) || [];
        const commentRows = commentsByPost.get(p.id) || [];
        const comments = commentRows.map((c) => {
          const cu = this.getUserById(c.user_id);
          return {
            id: c.id,
            userId: c.user_id,
            displayName: cu?.display_name || "Người dùng",
            avatarColor: Number(cu?.avatar_color || 0xFF22D3EE),
            avatarFileId: cu?.avatar_file_id || null,
            content: c.content,
            createdAt: Number(c.created_at)
          };
        });
        return {
          id: p.id,
          userId: p.user_id,
          authorName: author?.display_name || "Người dùng",
          authorUsername: author?.username || "",
          authorAvatarColor: Number(author?.avatar_color || 0xFF22D3EE),
          authorAvatarFileId: author?.avatar_file_id || null,
          mediaType: p.media_type,
          fileId: p.file_id,
          thumbFileId: p.thumb_file_id || null,
          caption: p.caption || "",
          createdAt: Number(p.created_at),
          likeCount: likes.length,
          likedByMe: likes.some((l) => l.user_id === user.id),
          comments
        };
      });
      return jsonResponse({ posts });
    }

    if (pathname === "/api/activities/state" && request.method === "GET") {
      const groupId = String(url.searchParams.get("groupId") || "").trim();
      const friendId = String(url.searchParams.get("friendId") || "").trim();
      const roomKeyParam = String(url.searchParams.get("roomKey") || "").trim();
      const access = resolveActivityRoomAccess(this, user.id, groupId, friendId, roomKeyParam);
      if (!access) return jsonResponse({ error: "Không có quyền truy cập phòng hoạt động" }, 403);
      return jsonResponse({
        ok: true,
        roomKey: access.roomKey,
        activities: getActiveActivitiesForRoom(this, access.roomKey, user.id)
      });
    }

    if (pathname === "/api/activities/leaderboard" && request.method === "GET") {
      const groupId = String(url.searchParams.get("groupId") || "").trim();
      const friendId = String(url.searchParams.get("friendId") || "").trim();
      const roomKeyParam = String(url.searchParams.get("roomKey") || "").trim();
      const access = resolveActivityRoomAccess(this, user.id, groupId, friendId, roomKeyParam);
      if (!access) return jsonResponse({ error: "Không có quyền xem bảng xếp hạng" }, 403);
      return jsonResponse({ ok: true, ...getActivityLeaderboard(this, access.roomKey) });
    }

    const profileGetMatch = pathname.match(/^\/api\/profile\/([^/]+)$/);
    if (profileGetMatch && request.method === "GET") {
      const targetId = profileGetMatch[1] === "me" ? user.id : profileGetMatch[1];
      const dto = this.getUserProfileDto(targetId, user.id);
      if (!dto) return jsonResponse({ error: "Không tìm thấy người dùng" }, 404);
      return jsonResponse({ profile: dto });
    }

    return jsonResponse({ error: "Not Found" }, 404);
  }

  getUserProfileDto(targetUserId, viewerUserId) {
    const u = this.getUserById(targetUserId);
    if (!u) return null;
    const prof = this.sql.exec("SELECT bio, cover_file_id FROM user_profiles WHERE user_id = ?", targetUserId).toArray()[0];
    const friendCount = Number(this.sql.exec("SELECT COUNT(*) AS c FROM friends WHERE user_id = ?", targetUserId).toArray()[0]?.c || 0);
    const isFriend = targetUserId === viewerUserId
      ? true
      : this.areFriends(viewerUserId, targetUserId);
    const postRows = this.sql.exec(
      "SELECT id, user_id, media_type, file_id, thumb_file_id, caption, created_at FROM profile_posts WHERE user_id = ? ORDER BY created_at DESC LIMIT 60",
      targetUserId
    ).toArray();
    const likesByPost = new Map();
    const commentsByPost = new Map();
    if (postRows.length > 0) {
      const pIds = postRows.map((p) => p.id);
      const ph = pIds.map(() => "?").join(",");
      for (const lk of this.sql.exec(`SELECT post_id, user_id FROM profile_post_likes WHERE post_id IN (${ph})`, ...pIds).toArray()) {
        let list = likesByPost.get(lk.post_id);
        if (!list) { list = []; likesByPost.set(lk.post_id, list); }
        list.push(lk);
      }
      for (const cm of this.sql.exec(`SELECT id, post_id, user_id, content, created_at FROM profile_post_comments WHERE post_id IN (${ph}) ORDER BY created_at ASC`, ...pIds).toArray()) {
        let list = commentsByPost.get(cm.post_id);
        if (!list) { list = []; commentsByPost.set(cm.post_id, list); }
        if (list.length < 50) list.push(cm);
      }
    }
    const posts = postRows.map((p) => {
      const likes = likesByPost.get(p.id) || [];
      const commentRows = commentsByPost.get(p.id) || [];
      const comments = commentRows.map((c) => {
        const cu = this.getUserById(c.user_id);
        return {
          id: c.id,
          userId: c.user_id,
          displayName: cu?.display_name || "Người dùng",
          avatarColor: Number(cu?.avatar_color || 0xFF22D3EE),
          avatarFileId: cu?.avatar_file_id || null,
          content: c.content,
          createdAt: Number(c.created_at)
        };
      });
      return {
        id: p.id,
        userId: p.user_id,
        mediaType: p.media_type,
        fileId: p.file_id,
        thumbFileId: p.thumb_file_id || null,
        caption: p.caption || "",
        createdAt: Number(p.created_at),
        likeCount: likes.length,
        likedByMe: likes.some((l) => l.user_id === viewerUserId),
        comments
      };
    });
    return {
      user: {
        id: u.id,
        username: u.username,
        displayName: u.display_name,
        avatarColor: Number(u.avatar_color),
        avatarFileId: u.avatar_file_id || null,
        isOnline: this.isUserOnline(u.id),
        lastSeenAt: Number(u.last_seen_at || 0)
      },
      bio: prof?.bio || "",
      coverFileId: prof?.cover_file_id || null,
      friendCount,
      postCount: posts.length,
      isFriend,
      posts
    };
  }

  getGroupReadReceipts(groupId) {
    const rows = this.sql.exec("SELECT user_id, last_read_at FROM group_read_receipts WHERE group_id = ?", groupId).toArray();
    return rows.map((r) => {
      const u = this.getUserById(r.user_id);
      return {
        userId: r.user_id,
        displayName: u?.display_name || "Thành viên",
        avatarFileId: u?.avatar_file_id || null,
        lastReadAt: Number(r.last_read_at)
      };
    });
  }

  getGroupPollsDto(groupId) {
    const polls = this.sql.exec("SELECT * FROM group_polls WHERE group_id = ? ORDER BY created_at DESC LIMIT 20", groupId).toArray();
    return polls.map((p) => {
      let options = [];
      try { options = JSON.parse(p.options_json || "[]"); } catch {}
      const votes = this.sql.exec("SELECT user_id, option_index FROM group_poll_votes WHERE poll_id = ?", p.id).toArray();
      const creator = this.getUserById(p.creator_id);
      return {
        id: p.id,
        groupId: p.group_id,
        creatorId: p.creator_id,
        creatorName: creator?.display_name || "Thành viên",
        question: p.question,
        multiSelect: Boolean(p.multi_select),
        createdAt: Number(p.created_at),
        options: options.map((text, idx) => ({
          index: idx,
          text,
          voterIds: votes.filter((v) => Number(v.option_index) === idx).map((v) => v.user_id)
        }))
      };
    });
  }

  async scheduleNextAlarm() {
    const next = this.sql.exec("SELECT MIN(send_at) AS next_at FROM scheduled_messages WHERE status = 'PENDING'").toArray()[0];
    if (next && next.next_at) {
      this.nextScheduledAt = Number(next.next_at);
      try { await this.ctx.storage.setAlarm(Math.max(Date.now() + 1000, this.nextScheduledAt)); } catch {}
    } else {
      this.nextScheduledAt = Infinity;
    }
  }

  async dispatchDueScheduledMessages() {
    const now = Date.now();
    if (this.nextScheduledAt === null) {
      const next = this.sql.exec("SELECT MIN(send_at) AS next_at FROM scheduled_messages WHERE status = 'PENDING'").toArray()[0];
      this.nextScheduledAt = next && next.next_at ? Number(next.next_at) : Infinity;
    }
    if (now < this.nextScheduledAt) return;
    const due = this.sql.exec("SELECT * FROM scheduled_messages WHERE status = 'PENDING' AND send_at <= ? ORDER BY send_at ASC LIMIT 20", now).toArray();
    this.nextScheduledAt = null;
    if (!due.length) {
      const next = this.sql.exec("SELECT MIN(send_at) AS next_at FROM scheduled_messages WHERE status = 'PENDING'").toArray()[0];
      this.nextScheduledAt = next && next.next_at ? Number(next.next_at) : Infinity;
      return;
    }
    for (const s of due) {
      this.sql.exec("UPDATE scheduled_messages SET status = 'SENT' WHERE id = ?", s.id);
      const sender = this.getUserById(s.user_id);
      if (!sender) continue;
      if (s.target_kind === "dm") {
        if (!this.areFriends(s.user_id, s.target_id)) continue;
        const msg = {
          id: crypto.randomUUID(), fromUserId: s.user_id, toUserId: s.target_id, type: "TEXT",
          content: s.content, fileId: null, fileName: null, fileSizeBytes: 0, mimeType: null,
          timestamp: now, status: "SENT", replyToMessageId: null, editedAt: null, isDeleted: false, reactions: [], isPinned: false
        };
        this.sql.exec(
          "INSERT INTO messages (id,from_user_id,to_user_id,type,content,file_id,file_name,file_size_bytes,mime_type,timestamp) VALUES (?,?,?,?,?,?,?,?,?,?)",
          msg.id, msg.fromUserId, msg.toUserId, msg.type, msg.content, null, null, 0, null, now
        );
        this.sql.exec("INSERT OR IGNORE INTO message_meta (message_id,status) VALUES (?,'SENT')", msg.id);
        this.sendToUser(s.target_id, { event: "new_message", message: msg, senderName: sender.display_name, senderAvatarFileId: sender.avatar_file_id || null });
        this.sendToUser(s.user_id, { event: "new_message", message: msg, senderName: sender.display_name, senderAvatarFileId: sender.avatar_file_id || null });
        await this.sendPushToUser(
          s.target_id,
          s.user_id,
          sender.display_name,
          s.content,
          sender.avatar_file_id || null,
          { kind: "message", messageId: msg.id }
        ).catch(() => {});
      } else {
        const gmsg = {
          id: crypto.randomUUID(), groupId: s.target_id, fromUserId: s.user_id, senderName: sender.display_name,
          senderAvatarFileId: sender.avatar_file_id || null, type: "TEXT", content: s.content,
          fileId: null, fileName: null, fileSizeBytes: 0, mimeType: null, timestamp: now,
          replyToMessageId: null, editedAt: null, isDeleted: false, isPinned: false, reactions: []
        };
        this.sql.exec(
          "INSERT INTO group_messages (id,group_id,from_user_id,type,content,file_id,file_name,file_size_bytes,mime_type,timestamp,reply_to_id) VALUES (?,?,?,?,?,?,?,?,?,?,?)",
          gmsg.id, s.target_id, s.user_id, "TEXT", s.content, null, null, 0, null, now, null
        );
        this.broadcastToGroup(s.target_id, { event: "group_message", message: gmsg, senderName: sender.display_name });
        const gRow = this.sql.exec("SELECT name FROM groups WHERE id = ?", s.target_id).toArray()[0];
        const gTitle = gRow?.name ? `${sender.display_name} • ${gRow.name}` : `${sender.display_name} (Nhóm)`;
        const gMembers = this.sql.exec("SELECT user_id FROM group_members WHERE group_id = ?", s.target_id).toArray();
        for (const gm of gMembers) {
          if (gm.user_id === s.user_id) continue;
          await this.sendPushToUser(
            gm.user_id,
            null,
            gTitle,
            s.content || "Tin nhắn nhóm mới",
            sender.avatar_file_id || null,
            { kind: "message", groupId: s.target_id, senderId: s.user_id, messageId: `g_${gmsg.id}` }
          ).catch(() => {});
        }
      }
    }
    const nextAfter = this.sql.exec("SELECT MIN(send_at) AS next_at FROM scheduled_messages WHERE status = 'PENDING'").toArray()[0];
    this.nextScheduledAt = nextAfter && nextAfter.next_at ? Number(nextAfter.next_at) : Infinity;
  }

  async alarm() {
    if (!this.schemaReady) this.initSchema();
    await this.dispatchDueScheduledMessages();
    await this.scheduleNextAlarm();
  }

  async webSocketMessage(ws, rawMessage) {
    if (!this.schemaReady) this.initSchema();
    const attachment = ws.deserializeAttachment() || {};
    const senderId = attachment.userId;
    if (!senderId) return;

    let data;
    try {
      data = JSON.parse(typeof rawMessage === "string" ? rawMessage : new TextDecoder().decode(rawMessage));
    } catch {
      return;
    }

    if (data.type === "listen_together") {
      this.handleListenTogether(senderId, data);
      return;
    }

    if (data.type === "activity") {
      handleActivityEvent(this, senderId, data);
      return;
    }

    const toUserId = data.toUserId;
    if (!toUserId) return;
    if (!this.areFriends(senderId, toUserId)) return;
    if (this.isBlocked(toUserId, senderId) || this.isBlocked(senderId, toUserId)) return;

    const sender = this.getUserById(senderId);
    const senderName = sender ? sender.display_name : "Bạn bè";

    switch (data.type) {
      case "typing":
        this.sendToUser(toUserId, { event: "typing", userId: senderId, isTyping: Boolean(data.isTyping), mode: data.mode === "recording" ? "recording" : "typing" });
        break;
      case "call_invite":
        this.sendToUser(toUserId, {
          event: "call_invite",
          callId: data.callId,
          fromUserId: senderId,
          fromDisplayName: senderName,
          isVideo: Boolean(data.isVideo)
        });
        this.sendPushToUser(
          toUserId,
          senderId,
          senderName,
          data.isVideo ? "Cuộc gọi video đến trên Zager" : "Cuộc gọi thoại đến trên Zager",
          sender?.avatar_file_id || null,
          {
            kind: "call_invite",
            callId: data.callId,
            callerId: senderId,
            callerName: senderName,
            isVideo: data.isVideo ? "1" : "0"
          }
        ).catch(() => {});
        break;
      case "call_accept":
        this.sendToUser(toUserId, { event: "call_accept", callId: data.callId, fromUserId: senderId });
        break;
      case "call_reject":
        this.sendToUser(toUserId, { event: "call_reject", callId: data.callId, fromUserId: senderId });
        this.sendPushToUser(toUserId, senderId, senderName, "", null, { kind: "call_end", callId: data.callId }).catch(() => {});
        break;
      case "call_end":
        this.sendToUser(toUserId, { event: "call_end", callId: data.callId, fromUserId: senderId });
        this.sendPushToUser(toUserId, senderId, senderName, "", null, { kind: "call_end", callId: data.callId }).catch(() => {});
        break;
      case "webrtc_signal":
        this.sendToUser(toUserId, {
          event: "webrtc_signal",
          callId: data.callId,
          fromUserId: senderId,
          signal: data.signal
        });
        break;
      case "p2p_file_offer":
        this.sendToUser(toUserId, {
          event: "p2p_file_offer",
          transferId: data.transferId,
          fromUserId: senderId,
          fromDisplayName: senderName,
          fileName: data.fileName,
          fileSizeBytes: Number(data.fileSizeBytes || 0),
          mimeType: data.mimeType || "application/octet-stream"
        });
        break;
      case "p2p_file_accept":
        this.sendToUser(toUserId, {
          event: "p2p_file_accept",
          transferId: data.transferId,
          fromUserId: senderId
        });
        break;
      case "p2p_file_reject":
        this.sendToUser(toUserId, {
          event: "p2p_file_reject",
          transferId: data.transferId,
          fromUserId: senderId
        });
        break;
      case "p2p_file_signal":
        this.sendToUser(toUserId, {
          event: "p2p_file_signal",
          transferId: data.transferId,
          fromUserId: senderId,
          signal: data.signal
        });
        break;
    }
  }

  async webSocketClose(ws) {
    const attachment = ws.deserializeAttachment() || {};
    const userId = attachment.userId;
    if (!userId) return;
    // After this socket closes, check if user still has any active sockets
    const remaining = this.ctx.getWebSockets(userId).filter((s) => s !== ws);
    if (remaining.length === 0) {
      const now = Date.now();
      if (now - (this.lastPresenceWrite.get(userId) || 0) > 5 * 60 * 1000) {
        this.lastPresenceWrite.set(userId, now);
        try {
          this.sql.exec("UPDATE users SET last_seen_at = ? WHERE id = ?", now, userId);
          this.invalidateUserCache(userId);
        } catch {}
      }
      for (const fid of this.getFriendIds(userId)) {
        this.sendToUser(fid, { event: "presence", userId, isOnline: false, lastSeenAt: now });
      }
      onActivitySocketClose(this, userId);
      if (this.musicRoomListeners) {
        for (const [roomKey, map] of this.musicRoomListeners.entries()) {
          if (map.delete(userId)) {
            const proj = this.getProjectedMusicRoom(roomKey);
            if (!proj) continue;
            const targets = proj.groupId
              ? this.sql.exec("SELECT user_id FROM group_members WHERE group_id = ?", proj.groupId).toArray().map((r) => r.user_id)
              : (roomKey.startsWith("dm:") ? roomKey.slice(3).split(":") : []);
            for (const uid of targets) {
              this.sendToUser(uid, { event: "listen_together", roomKey, groupId: proj.groupId || null, fromUserId: userId, fromDisplayName: "", action: "leave_presence", room: proj, sentAt: now });
            }
          }
        }
      }
    }
  }

  async webSocketError(ws) {
    await this.webSocketClose(ws);
  }
}
