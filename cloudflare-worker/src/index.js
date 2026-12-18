import { DurableObject } from "cloudflare:workers";
import { WEB_HTML } from "./web_html.js";
import { ADMIN_HTML } from "./admin_html.js";

const CORS_HEADERS = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Methods": "GET, POST, OPTIONS",
  "Access-Control-Allow-Headers": "Content-Type, Authorization, X-File-Name, X-File-Mime"
};

function jsonResponse(data, status = 200) {
  return new Response(JSON.stringify(data), {
    status,
    headers: { "Content-Type": "application/json; charset=utf-8", ...CORS_HEADERS }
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
      return new Response(WEB_HTML, {
        status: 200,
        headers: {
          "Content-Type": "text/html; charset=utf-8",
          "Cache-Control": "no-store"
        }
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
    // Route all requests to a single global SQLite-backed Durable Object
    const id = env.ZAGER_HUB.idFromName("global-hub");
    const stub = env.ZAGER_HUB.get(id);
    return stub.fetch(request);
  }
};

export class ZagerHub extends DurableObject {
  constructor(ctx, env) {
    super(ctx, env);
    this.sql = ctx.storage.sql;
    if (!env.ZAGER_SECRET) throw new Error("Thiếu Cloudflare Worker secret ZAGER_SECRET");
    this.secret = env.ZAGER_SECRET;
    this.adminSecret = env.ADMIN_SECRET || "";
    this.fcmServiceAccount = env.FCM_SERVICE_ACCOUNT_JSON || null;
    this.fcmAccessToken = null;
    this.fcmAccessTokenExpiresAt = 0;
    this.loginAttempts = new Map();
    this.initSchema();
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

  isBlocked(userId, blockedId) {
    return this.sql
      .exec("SELECT 1 FROM blocked_users WHERE user_id = ? AND blocked_id = ?", userId, blockedId)
      .toArray().length > 0;
  }

  canAccessFile(userId, fileId, ownerId) {
    if (ownerId === userId) return true;
    const isUserAvatar = this.sql.exec("SELECT 1 FROM users WHERE avatar_file_id = ? LIMIT 1", fileId).toArray().length > 0;
    if (isUserAvatar) return true;
    const isGroupAvatar = this.sql
      .exec(
        `SELECT 1 FROM groups g
         JOIN group_members m ON m.group_id = g.id
         WHERE g.avatar_file_id = ? AND m.user_id = ? LIMIT 1`,
        fileId,
        userId
      )
      .toArray().length > 0;
    if (isGroupAvatar) return true;
    const inDirect = this.sql
      .exec("SELECT 1 FROM messages WHERE file_id = ? AND (from_user_id = ? OR to_user_id = ?) LIMIT 1", fileId, userId, userId)
      .toArray().length > 0;
    if (inDirect) return true;
    return this.sql
      .exec(
        `SELECT 1 FROM group_messages gm
         JOIN group_members m ON m.group_id = gm.group_id
         WHERE gm.file_id = ? AND m.user_id = ? LIMIT 1`,
        fileId,
        userId
      )
      .toArray().length > 0;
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

  async sendPushToUser(userId, friendId, title, body) {
    if (!this.fcmServiceAccount) return;
    const preferences = this.sql.exec("SELECT muted,hide_preview FROM chat_preferences WHERE user_id = ? AND friend_id = ?", userId, friendId).toArray()[0];
    if (preferences?.muted) return;
    if (preferences?.hide_preview) body = "Bạn có tin nhắn mới";
    const account = JSON.parse(this.fcmServiceAccount);
    const tokens = this.sql.exec("SELECT token FROM push_tokens WHERE user_id = ?", userId).toArray();
    if (!tokens.length) return;
    const accessToken = await this.getFcmAccessToken();
    if (!accessToken) return;
    for (const row of tokens) {
      const response = await fetch(`https://fcm.googleapis.com/v1/projects/${account.project_id}/messages:send`, {
        method: "POST",
        headers: { Authorization: `Bearer ${accessToken}`, "Content-Type": "application/json" },
        body: JSON.stringify({ message: {
          token: row.token,
          android: { priority: "high", ttl: "86400s" },
          data: { friendId, title: String(title).slice(0, 100), body: String(body).slice(0, 1000) }
        } })
      });
      if (response.status === 404 || response.status === 410) {
        this.sql.exec("DELETE FROM push_tokens WHERE token = ?", row.token);
      }
    }
  }

  initSchema() {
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
        timestamp INTEGER NOT NULL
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
      "ALTER TABLE groups ADD COLUMN info_edit_user_ids TEXT"
    ]) {
      try { this.sql.exec(migration); } catch { /* already migrated */ }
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

  getUserById(userId) {
    const rows = this.sql
      .exec("SELECT id, username, display_name, bio, avatar_color, avatar_file_id, created_at, banned_at, ban_reason, last_seen_at FROM users WHERE id = ?", userId)
      .toArray();
    return rows[0] || null;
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

  getFriendIds(userId) {
    return this.sql
      .exec("SELECT friend_id FROM friends WHERE user_id = ?", userId)
      .toArray()
      .map((r) => r.friend_id);
  }

  areFriends(userId, otherId) {
    return Boolean(this.sql
      .exec("SELECT 1 FROM friends WHERE user_id = ? AND friend_id = ?", userId, otherId)
      .toArray().length);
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

  buildGroupDto(userId, g) {
    const members = this.sql.exec(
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
    const clearedAt = this.getChatClearedAt(userId, `group:${g.id}`);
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
      const prefix = lastRow.type === "SYSTEM" ? "" : (lastRow.from_user_id === userId ? "Bạn: " : `${lastRow.sender_name || "Thành viên"}: `);
      if (lastRow.type === "TEXT" || lastRow.type === "SYSTEM") lastPreview = prefix + lastRow.content;
      else if (lastRow.type === "IMAGE") lastPreview = prefix + "[Hình ảnh] " + (lastRow.file_name || "");
      else if (lastRow.type === "VIDEO") lastPreview = prefix + "[Video] " + (lastRow.file_name || "");
      else if (lastRow.type === "AUDIO") lastPreview = prefix + "[Tin thoại]";
      else if (lastRow.type === "FILE") lastPreview = prefix + "[Tệp] " + (lastRow.file_name || "");
    }
    const gp = this.sql.exec("SELECT * FROM group_preferences WHERE user_id = ? AND group_id = ?", userId, g.id).toArray()[0] || {};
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
      `INSERT INTO messages (id, from_user_id, to_user_id, type, content, file_id, file_name, file_size_bytes, mime_type, timestamp)
       VALUES (?, ?, ?, 'SYSTEM', ?, NULL, NULL, 0, NULL, ?)`,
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

  buildFriendDto(ownerId, friendRow) {
    const preferences = this.sql.exec("SELECT * FROM chat_preferences WHERE user_id = ? AND friend_id = ?", ownerId, friendRow.id).toArray()[0] || {};
    const sharedPeerNick = this.getSharedNickname(ownerId, friendRow.id, friendRow.id);
    const effectiveNickname = sharedPeerNick || preferences.nickname || null;
    const clearedAt = this.getChatClearedAt(ownerId, `dm:${friendRow.id}`);
    const unreadMessages = Number(this.sql.exec(
      "SELECT COUNT(*) AS count FROM messages WHERE from_user_id = ? AND to_user_id = ? AND timestamp > ? AND COALESCE((SELECT status FROM message_meta WHERE message_id = messages.id), 'SENT') != 'READ'",
      friendRow.id, ownerId, clearedAt
    ).one().count);
    const unread = unreadMessages + Number(preferences.unread || 0);
    const lastRows = this.sql
      .exec(
        `SELECT from_user_id, type, content, file_name, timestamp
         FROM messages
         WHERE ((from_user_id = ? AND to_user_id = ?) OR (from_user_id = ? AND to_user_id = ?)) AND timestamp > ?
         ORDER BY timestamp DESC LIMIT 1`,
        ownerId,
        friendRow.id,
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
      const prefix = last.type === "SYSTEM" ? "" : (last.from_user_id === ownerId ? "Bạn: " : "");
      if (last.type === "TEXT" || last.type === "SYSTEM") lastPreview = prefix + last.content;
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
      const session = this.sql.exec("SELECT * FROM sessions WHERE session_id = ? AND user_id = ?", tokenData.sid, tokenData.uid).toArray()[0];
      if (!session || session.revoked_at) return null;
      this.sql.exec("UPDATE sessions SET last_seen = ? WHERE session_id = ?", Date.now(), tokenData.sid);
    }
    const user = this.getUserById(tokenData.uid);
    if (!user || user.banned_at) return null;
    if (tokenData.sid) user.sessionId = tokenData.sid;
    return user;
  }

  getServerConfig() {
    const rows = this.sql.exec("SELECT key, value FROM server_config").toArray();
    const map = {};
    for (const r of rows) map[r.key] = r.value;
    let latestBroadcast = null;
    if (map.latest_broadcast_json) {
      try { latestBroadcast = JSON.parse(map.latest_broadcast_json); } catch { latestBroadcast = null; }
    }
    return {
      maintenanceEnabled: map.maintenance_enabled === "1",
      maintenanceMessage: map.maintenance_message || "Máy chủ đang bảo trì, vui lòng quay lại sau.",
      allowRegistration: map.allow_registration !== "0",
      minVersionCode: Number(map.min_version_code || 0) || 0,
      updateUrl: map.update_url || "",
      updateMessage: map.update_message || "",
      latestBroadcast
    };
  }

  setServerConfigValue(key, value) {
    this.sql.exec(
      "INSERT OR REPLACE INTO server_config (key, value, updated_at) VALUES (?, ?, ?)",
      key, String(value ?? ""), Date.now()
    );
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
    return {
      user: { id, username: normalized, displayName: cleanName, bio: finalBio, avatarColor: finalColor, avatarFileId: null, createdAt }
    };
  }

  async fetch(request) {
    const url = new URL(request.url);
    const pathname = url.pathname;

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
      this.sql.exec("UPDATE users SET last_seen_at = ? WHERE id = ?", now, user.id);

      for (const fid of this.getFriendIds(user.id)) {
        this.sendToUser(fid, { event: "presence", userId: user.id, isOnline: true, lastSeenAt: now });
      }

      return new Response(null, { status: 101, webSocket: client });
    }

    // 2. Health Check & Public App Config
    if (pathname === "/api/health" && request.method === "GET") {
      const countRow = this.sql.exec("SELECT COUNT(*) AS cnt FROM users").one();
      return jsonResponse({
        ok: true,
        service: "Zager Cloudflare Edge",
        usersCount: Number(countRow.cnt),
        onlineCount: this.ctx.getWebSockets().length,
        timestamp: Date.now()
      });
    }

    if (pathname === "/api/app-config" && request.method === "GET") {
      return jsonResponse({ ok: true, config: this.getServerConfig(), serverTime: Date.now() });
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

      if (pathname === "/api/admin/overview" && request.method === "GET") {
        const now = Date.now();
        const dayAgo = now - 24 * 3600 * 1000;
        const sockets = this.ctx.getWebSockets();
        const onlineUsers = new Set();
        for (const ws of sockets) {
          const att = ws.deserializeAttachment() || {};
          if (att.userId) onlineUsers.add(att.userId);
        }
        const usersCount = Number(this.sql.exec("SELECT COUNT(*) AS c FROM users").one().c);
        const bannedUsersCount = Number(this.sql.exec("SELECT COUNT(*) AS c FROM users WHERE banned_at IS NOT NULL").one().c);
        const groupsCount = Number(this.sql.exec("SELECT COUNT(*) AS c FROM groups").one().c);
        const dmMessagesCount = Number(this.sql.exec("SELECT COUNT(*) AS c FROM messages").one().c);
        const groupMessagesCount = Number(this.sql.exec("SELECT COUNT(*) AS c FROM group_messages").one().c);
        const dm24h = Number(this.sql.exec("SELECT COUNT(*) AS c FROM messages WHERE timestamp >= ?", dayAgo).one().c);
        const gm24h = Number(this.sql.exec("SELECT COUNT(*) AS c FROM group_messages WHERE timestamp >= ?", dayAgo).one().c);
        const fileStats = this.sql.exec("SELECT COUNT(*) AS c, COALESCE(SUM(size_bytes), 0) AS bytes FROM file_meta").one();
        const activeSessionsCount = Number(this.sql.exec("SELECT COUNT(*) AS c FROM sessions WHERE revoked_at IS NULL").one().c);

        // 12-hour message volume buckets + file type breakdown for Admin charts
        const hourlyMessages = [];
        for (let h = 11; h >= 0; h--) {
          const bStart = now - (h + 1) * 3600 * 1000;
          const bEnd = now - h * 3600 * 1000;
          const dmc = Number(this.sql.exec("SELECT COUNT(*) AS c FROM messages WHERE timestamp >= ? AND timestamp < ?", bStart, bEnd).one().c);
          const gmc = Number(this.sql.exec("SELECT COUNT(*) AS c FROM group_messages WHERE timestamp >= ? AND timestamp < ?", bStart, bEnd).one().c);
          hourlyMessages.push({ ts: bEnd, count: dmc + gmc });
        }
        const fileRows = this.sql.exec("SELECT mime_type, size_bytes FROM file_meta").toArray();
        const fileBreakdown = { imageBytes: 0, videoBytes: 0, audioBytes: 0, otherBytes: 0 };
        for (const fr of fileRows) {
          const mime = String(fr.mime_type || "").toLowerCase();
          const sz = Number(fr.size_bytes || 0);
          if (mime.startsWith("image/")) fileBreakdown.imageBytes += sz;
          else if (mime.startsWith("video/")) fileBreakdown.videoBytes += sz;
          else if (mime.startsWith("audio/")) fileBreakdown.audioBytes += sz;
          else fileBreakdown.otherBytes += sz;
        }

        return jsonResponse({
          metrics: {
            onlineSockets: sockets.length,
            onlineUsersCount: onlineUsers.size,
            usersCount,
            bannedUsersCount,
            groupsCount,
            dmMessagesCount,
            groupMessagesCount,
            messages24hCount: dm24h + gm24h,
            filesCount: Number(fileStats.c),
            totalFileBytes: Number(fileStats.bytes),
            activeSessionsCount,
            hourlyMessages,
            fileBreakdown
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
        const users = rows
          .map((u) => {
            const isOnline = this.isUserOnline(u.id);
            const activeSessionsCount = Number(this.sql.exec("SELECT COUNT(*) AS c FROM sessions WHERE user_id = ? AND revoked_at IS NULL", u.id).one().c);
            const filesBytes = Number(this.sql.exec("SELECT COALESCE(SUM(size_bytes), 0) AS s FROM file_meta WHERE owner_id = ?", u.id).one().s);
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
          for (const ws of this.ctx.getWebSockets(targetUserId)) {
            try { ws.close(4003, "Banned"); } catch {}
          }
          this.logAdminAudit("BAN_USER", "user", targetUserId, `@${target.username} (${reason || "không nêu lý do"})`, request);
          return jsonResponse({ ok: true });
        }
        if (action === "unban") {
          this.sql.exec("UPDATE users SET banned_at = NULL, ban_reason = NULL WHERE id = ?", targetUserId);
          this.logAdminAudit("UNBAN_USER", "user", targetUserId, `@${target.username}`, request);
          return jsonResponse({ ok: true });
        }
        if (action === "force-logout") {
          this.sql.exec("UPDATE sessions SET revoked_at = ? WHERE user_id = ? AND revoked_at IS NULL", now, targetUserId);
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
          if (body.revokeSessions !== false) {
            this.sql.exec("UPDATE sessions SET revoked_at = ? WHERE user_id = ? AND revoked_at IS NULL", now, targetUserId);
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
        const groups = rows.map((g) => {
          const owner = this.getUserById(g.owner_id);
          const members = this.sql.exec(
            `SELECT gm.user_id AS id, gm.role, u.username, u.display_name AS displayName
             FROM group_members gm JOIN users u ON u.id = gm.user_id WHERE gm.group_id = ?`,
            g.id
          ).toArray();
          const msgCount = Number(this.sql.exec("SELECT COUNT(*) AS c FROM group_messages WHERE group_id = ?", g.id).one().c);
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
        if (body.updateUrl !== undefined) {
          this.setServerConfigValue("update_url", String(body.updateUrl || "").trim().slice(0, 500));
        }
        if (body.updateMessage !== undefined) {
          this.setServerConfigValue("update_message", String(body.updateMessage || "").trim().slice(0, 300));
        }
        const config = this.getServerConfig();
        this.broadcastToAllSockets({ event: "server_config_updated", config });
        this.logAdminAudit("UPDATE_CONFIG", "config", null, `maint=${config.maintenanceEnabled}, reg=${config.allowRegistration}, minVer=${config.minVersionCode}`, request);
        return jsonResponse({ ok: true, config });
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
        if (body.sendPush && this.fcmServiceAccount) {
          try {
            const accessToken = await this.getFcmAccessToken();
            const account = JSON.parse(this.fcmServiceAccount);
            const tokens = this.sql.exec("SELECT token FROM push_tokens").toArray();
            if (accessToken) {
              for (const row of tokens) {
                await fetch(`https://fcm.googleapis.com/v1/projects/${account.project_id}/messages:send`, {
                  method: "POST",
                  headers: { Authorization: `Bearer ${accessToken}`, "Content-Type": "application/json" },
                  body: JSON.stringify({
                    message: {
                      token: row.token,
                      android: { priority: "high", ttl: "86400s" },
                      data: { friendId: "", title: broadcast.title, body: broadcast.message }
                    }
                  })
                }).catch(() => {});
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
      }
      const session = await createToken(user.id, this.secret);
      const now = Date.now();
      this.sql.exec("INSERT INTO sessions (session_id,user_id,device_name,created_at,last_seen) VALUES (?,?,?,?,?)", session.sessionId, user.id, String(body.deviceName || "Thiết bị Android").slice(0, 80), now, now);
      return jsonResponse({ token: session.token, user: this.selfUserDto(user) });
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
    if (pathname.startsWith("/api/files/") && request.method === "GET") {
      const user = await this.requireAuth(request, url);
      if (!user) return jsonResponse({ error: "Phiên đăng nhập không hợp lệ" }, 401);
      const fileId = pathname.slice("/api/files/".length);
      const metas = this.sql.exec("SELECT * FROM file_meta WHERE id = ?", fileId).toArray();
      if (!metas.length) return jsonResponse({ error: "Không tìm thấy tệp" }, 404);
      const meta = metas[0];
      if (!this.canAccessFile(user.id, fileId, meta.owner_id)) {
        return jsonResponse({ error: "Bạn không có quyền truy cập tệp này" }, 403);
      }

      const sql = this.sql;
      const totalSize = Number(meta.size_bytes);
      const rangeHeader = request.headers.get("Range");
      const baseHeaders = {
        "Content-Type": meta.mime_type || "application/octet-stream",
        "Content-Disposition": `inline; filename*=UTF-8''${encodeURIComponent(meta.file_name)}`,
        "Accept-Ranges": "bytes",
        "Cache-Control": "private, max-age=3600",
        ...CORS_HEADERS
      };

      if (rangeHeader && totalSize > 0) {
        const m = rangeHeader.match(/bytes=(\d*)-(\d*)/);
        if (m) {
          const start = m[1] ? Number(m[1]) : 0;
          const end = m[2] ? Math.min(totalSize - 1, Number(m[2])) : totalSize - 1;
          if (!Number.isFinite(start) || !Number.isFinite(end) || start > end || start >= totalSize) {
            return new Response(null, { status: 416, headers: { "Content-Range": `bytes */${totalSize}`, ...CORS_HEADERS } });
          }
          const chunkMeta = sql
            .exec("SELECT chunk_index, length(data) AS len FROM file_chunks WHERE file_id = ? ORDER BY chunk_index", fileId)
            .toArray();
          const slices = [];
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

      const totalChunks = Number(meta.total_chunks);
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
        this.sql.exec(`INSERT OR IGNORE INTO messages (id,from_user_id,to_user_id,type,content,file_id,file_name,file_size_bytes,mime_type,timestamp)
          VALUES (?,?,?,?,?,?,?,?,?,?)`, String(item.id).slice(0, 100), fromId, toId, String(item.type || "TEXT"), String(item.content || "").slice(0, 10000), item.fileId || null, item.fileName || null, Number(item.fileSizeBytes || 0), item.mimeType || null, Number(item.timestamp || Date.now()));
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
          this.sql.exec(`INSERT OR REPLACE INTO chat_preferences (user_id,friend_id,muted,pinned,unread,nickname,wallpaper,accent_color,notification_sound,hide_preview)
            VALUES (?,?,?,?,?,?,?,?,?,?)`, user.id, friendId, Number(pref.muted || 0), Number(pref.pinned || 0), Number(pref.unread || 0), pref.nickname || null, pref.wallpaper || null, pref.accent_color ?? null, pref.notification_sound || "default", Number(pref.hide_preview || 0));
        }
      }
      return jsonResponse({ ok: true, importedMessages: imported, importedGroupMessages });
    }

    if (pathname === "/api/push/register" && request.method === "POST") {
      const body = await request.json().catch(() => ({}));
      const token = String(body.token || "").trim();
      if (token.length < 20 || token.length > 4096) return jsonResponse({ error: "FCM token không hợp lệ" }, 400);
      this.sql.exec("DELETE FROM push_tokens WHERE token = ? AND user_id != ?", token, user.id);
      this.sql.exec("INSERT OR REPLACE INTO push_tokens (user_id, token, updated_at) VALUES (?, ?, ?)", user.id, token, Date.now());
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
      const list = ids
        .map((fid) => this.getUserById(fid))
        .filter(Boolean)
        .map((f) => this.buildFriendDto(user.id, f))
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
        notificationSound: current.notification_sound || "default", hidePreview: Boolean(current.hide_preview)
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
          sound: body.notificationSound == null ? current.notification_sound || "default" : String(body.notificationSound).slice(0, 40),
          hidePreview: body.hidePreview == null ? Number(current.hide_preview || 0) : (body.hidePreview ? 1 : 0)
        };
        this.sql.exec(`INSERT OR REPLACE INTO chat_preferences (user_id,friend_id,muted,pinned,unread,nickname,wallpaper,accent_color,notification_sound,hide_preview)
          VALUES (?,?,?,?,?,?,?,?,?,?)`, user.id, friendId, merged.muted, merged.pinned, merged.unread, merged.nickname, merged.wallpaper, merged.accentColor, merged.sound, merged.hidePreview);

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
          muted: Boolean(merged.muted), pinned: Boolean(merged.pinned), unread: Boolean(merged.unread)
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
      const now = Date.now();
      this.sql.exec(
        "INSERT OR IGNORE INTO friends (user_id, friend_id, created_at) VALUES (?, ?, ?)",
        user.id,
        target.id,
        now
      );
      this.sql.exec(
        "INSERT OR IGNORE INTO friends (user_id, friend_id, created_at) VALUES (?, ?, ?)",
        target.id,
        user.id,
        now
      );
      this.sendToUser(target.id, {
        event: "friend_added",
        friend: this.buildFriendDto(target.id, user)
      });
      return jsonResponse({ friend: this.buildFriendDto(user.id, target) });
    }

    if (pathname === "/api/groups" && request.method === "GET") {
      const rows = this.sql.exec(`SELECT g.*
        FROM groups g JOIN group_members m ON m.group_id = g.id WHERE m.user_id = ? ORDER BY g.created_at DESC`, user.id).toArray();
      const groups = rows
        .map((g) => this.buildGroupDto(user.id, g))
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
      this.sql.exec(
        `INSERT OR REPLACE INTO group_preferences (user_id,group_id,muted,pinned,wallpaper,accent_color,hide_preview)
         VALUES (?,?,?,?,?,?,?)`,
        user.id, groupId, muted, pinned, wallpaper, accentColor, hidePreview
      );
      return jsonResponse({ ok: true, muted: Boolean(muted), pinned: Boolean(pinned), wallpaper: wallpaper || "", accentColor });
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
        const rows = this.sql.exec(
          `SELECT * FROM (SELECT * FROM group_messages WHERE group_id = ? AND timestamp < ? AND timestamp > ? ORDER BY timestamp DESC LIMIT ?) ORDER BY timestamp ASC`,
          groupId, before, clearedAt, limit
        ).toArray();
        const messages = rows.map((m) => {
          const meta = this.sql.exec("SELECT * FROM group_message_meta WHERE message_id = ?", m.id).toArray()[0] || {};
          const reactions = this.sql.exec("SELECT user_id AS userId, emoji FROM group_message_reactions WHERE message_id = ?", m.id).toArray();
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
            isPinned: this.sql.exec("SELECT 1 FROM group_message_pins WHERE group_id = ? AND message_id = ?", groupId, m.id).toArray().length > 0,
            reactions
          };
        });
        return jsonResponse({ messages, hasMore: rows.length === limit, nextBefore: rows.length ? Number(rows[0].timestamp) : null });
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
        const recipients = this.sql.exec("SELECT user_id FROM group_members WHERE group_id = ?", groupId).toArray();
        for (const recipient of recipients) {
          if (recipient.user_id === user.id) continue;
          this.sendToUser(recipient.user_id, { event: "group_message", message, senderName: user.display_name });
          if (!this.isUserOnline(recipient.user_id)) {
            const preview = message.type === "TEXT" ? message.content : `[${message.type}] ${message.fileName || ""}`;
            await this.sendPushToUser(recipient.user_id, user.id, user.display_name, preview || "Tin nhắn nhóm mới").catch(() => {});
          }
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
          `SELECT id FROM messages WHERE from_user_id = ? AND to_user_id = ? AND timestamp > ?
           AND COALESCE((SELECT status FROM message_meta WHERE message_id = messages.id), 'SENT') != 'READ'`,
          friendId, user.id, clearedAt
        ).toArray();
        for (const ur of unreadRows) {
          this.sql.exec("INSERT OR IGNORE INTO message_meta (message_id,status) VALUES (?,'SENT')", ur.id);
          this.sql.exec("UPDATE message_meta SET status = 'READ' WHERE message_id = ?", ur.id);
          this.sendToUser(friendId, { event: "message_status", messageId: ur.id, status: "READ" });
        }
        this.sql.exec("UPDATE chat_preferences SET unread = 0 WHERE user_id = ? AND friend_id = ?", user.id, friendId);
      }
      const rows = this.sql
        .exec(
          `SELECT id, from_user_id, to_user_id, type, content, file_id, file_name, file_size_bytes, mime_type, timestamp
           FROM (SELECT * FROM messages
             WHERE ((from_user_id = ? AND to_user_id = ?) OR (from_user_id = ? AND to_user_id = ?)) AND timestamp < ? AND timestamp > ?
             ORDER BY timestamp DESC LIMIT ?) ORDER BY timestamp ASC`,
          user.id,
          friendId,
          friendId,
          user.id,
          before,
          clearedAt,
          limit
        )
        .toArray();
      const messages = rows.map((m) => {
        const meta = this.sql.exec("SELECT * FROM message_meta WHERE message_id = ?", m.id).toArray()[0] || {};
        const reactions = this.sql.exec("SELECT user_id AS userId, emoji FROM message_reactions WHERE message_id = ?", m.id).toArray();
        return {
        id: m.id,
        fromUserId: m.from_user_id,
        toUserId: m.to_user_id,
        type: m.type,
        content: m.content,
        fileId: m.file_id,
        fileName: m.file_name,
        fileSizeBytes: Number(m.file_size_bytes),
        mimeType: m.mime_type,
        timestamp: Number(m.timestamp),
        status: meta.status || "SENT",
        replyToMessageId: meta.reply_to_id || null,
        editedAt: meta.edited_at ? Number(meta.edited_at) : null,
        isDeleted: Boolean(meta.deleted_at),
        isPinned: this.sql.exec("SELECT 1 FROM message_pins WHERE message_id = ?", m.id).toArray().length > 0,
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
        `INSERT INTO messages (id, from_user_id, to_user_id, type, content, file_id, file_name, file_size_bytes, mime_type, timestamp)
         VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)`,
        msg.id,
        msg.fromUserId,
        msg.toUserId,
        msg.type,
        msg.content,
        msg.fileId,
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
        senderName: user.display_name
      });
      if (!this.isUserOnline(target.id)) {
        await this.sendPushToUser(target.id, user.id, user.display_name, msg.type === "TEXT" ? msg.content : "Bạn có tin nhắn mới").catch(() => {});
      }
      this.sendToUser(user.id, {
        event: "new_message",
        message: msg,
        senderName: user.display_name
      });

      return jsonResponse({ message: msg }, 201);
    }

    // Chunked File Upload into Durable Object SQLite (for offline delivery)
    if (pathname === "/api/files/init" && request.method === "POST") {
      const body = await request.json().catch(() => ({}));
      const fileId = crypto.randomUUID();
      const fileName = String(body.fileName || "tep_dinh_kem");
      const mimeType = String(body.mimeType || "application/octet-stream");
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
      const row = this.sql.exec("SELECT * FROM file_meta WHERE id = ? AND owner_id = ?", fileId, user.id).one();
      return jsonResponse({
        fileId: row.id,
        fileName: row.file_name,
        mimeType: row.mime_type,
        sizeBytes: Number(row.size_bytes)
      });
    }

    return jsonResponse({ error: "Not Found" }, 404);
  }

  async webSocketMessage(ws, rawMessage) {
    const attachment = ws.deserializeAttachment() || {};
    const senderId = attachment.userId;
    if (!senderId) return;

    let data;
    try {
      data = JSON.parse(typeof rawMessage === "string" ? rawMessage : new TextDecoder().decode(rawMessage));
    } catch {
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
        this.sendToUser(toUserId, { event: "typing", userId: senderId, isTyping: Boolean(data.isTyping) });
        break;
      case "call_invite":
        this.sendToUser(toUserId, {
          event: "call_invite",
          callId: data.callId,
          fromUserId: senderId,
          fromDisplayName: senderName,
          isVideo: Boolean(data.isVideo)
        });
        break;
      case "call_accept":
        this.sendToUser(toUserId, { event: "call_accept", callId: data.callId, fromUserId: senderId });
        break;
      case "call_reject":
        this.sendToUser(toUserId, { event: "call_reject", callId: data.callId, fromUserId: senderId });
        break;
      case "call_end":
        this.sendToUser(toUserId, { event: "call_end", callId: data.callId, fromUserId: senderId });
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
      this.sql.exec("UPDATE users SET last_seen_at = ? WHERE id = ?", now, userId);
      for (const fid of this.getFriendIds(userId)) {
        this.sendToUser(fid, { event: "presence", userId, isOnline: false, lastSeenAt: now });
      }
    }
  }

  async webSocketError(ws) {
    await this.webSocketClose(ws);
  }
}
