// Zager v13.0 — Authoritative RAM-first Activity Engine for Cloudflare Durable Objects
// Keeps active gameplay/canvas/wheel/trivia 100% in RAM (~0 SQLite rows_read)
// Only Watch Party persists 1 JSON row (like music_rooms) and finished games write 1 row to game_results.

import {
  TRIVIA_BANK,
  TRIVIA_CATEGORIES,
  WHEEL_PRESETS
} from "./activity_banks.js";

export const ACTIVITY_TYPES = ["draw", "watch", "caro", "wheel", "trivia"];

const ACTIVITY_LABELS = {
  draw: "Vẽ chung",
  watch: "Xem chung YouTube",
  caro: "Cờ Caro",
  wheel: "Vòng quay quyết định",
  trivia: "Đố vui Trivia"
};

const MAX_STROKES = 200;
const MAX_POINTS_PER_STROKE = 200;
const CARO_SIZE = 15;
const TRIVIA_QUESTION_MS = 15_000;
const WHEEL_DURATION_MS = 4_200;
const WATCH_RATES = [0.75, 1, 1.25, 1.5, 2];

function fmtMmSs(ms) {
  const sec = Math.max(0, Math.floor((Number(ms) || 0) / 1000));
  const m = Math.floor(sec / 60);
  const s = sec % 60;
  return `${String(m).padStart(2, "0")}:${String(s).padStart(2, "0")}`;
}

export function getActivityPresetsPayload() {
  return {
    triviaCategories: TRIVIA_CATEGORIES,
    triviaCount: TRIVIA_BANK.length,
    wheelPresets: WHEEL_PRESETS
  };
}

export function extractYoutubeId(raw) {
  const s = String(raw || "").trim();
  if (/^[a-zA-Z0-9_-]{11}$/.test(s)) return s;
  const m = s.match(/(?:youtube\.com\/(?:watch\?.*?v=|shorts\/|embed\/|live\/)|youtu\.be\/)([a-zA-Z0-9_-]{11})/i);
  return m ? m[1] : "";
}

function sanitizeStrokes(rawList) {
  if (!Array.isArray(rawList)) return [];
  const out = [];
  for (const st of rawList.slice(0, 24)) {
    if (!st || typeof st !== "object" || !Array.isArray(st.pts)) continue;
    const pts = [];
    for (const p of st.pts.slice(0, MAX_POINTS_PER_STROKE)) {
      let x, y;
      if (Array.isArray(p) && p.length >= 2) {
        x = Number(p[0]); y = Number(p[1]);
      } else if (p && typeof p === "object") {
        x = Number(p.x); y = Number(p.y);
      } else continue;
      if (!Number.isFinite(x) || !Number.isFinite(y)) continue;
      pts.push([
        Math.round(Math.max(0, Math.min(1, x)) * 1000) / 1000,
        Math.round(Math.max(0, Math.min(1, y)) * 1000) / 1000
      ]);
    }
    if (pts.length === 0) continue;
    const color = String(st.color || "#22d3ee").replace(/[^#a-zA-Z0-9(),. ]/g, "").slice(0, 20) || "#22d3ee";
    const width = Math.max(1, Math.min(32, Number(st.width || 4)));
    out.push({
      id: String(st.id || crypto.randomUUID().slice(0, 8)).slice(0, 20),
      color,
      width,
      eraser: Boolean(st.eraser),
      pts
    });
  }
  return out;
}

function checkCaroWinner(board, row, col, mark) {
  const dirs = [[0, 1], [1, 0], [1, 1], [1, -1]];
  for (const [dr, dc] of dirs) {
    const line = [[row, col]];
    for (const sign of [-1, 1]) {
      let r = row + dr * sign;
      let c = col + dc * sign;
      while (r >= 0 && r < CARO_SIZE && c >= 0 && c < CARO_SIZE && board[r * CARO_SIZE + c] === mark) {
        if (sign === -1) line.unshift([r, c]);
        else line.push([r, c]);
        r += dr * sign;
        c += dc * sign;
      }
    }
    if (line.length >= 5) return line.slice(0, 5);
  }
  return null;
}

function pickRandom(arr) {
  return arr[Math.floor(Math.random() * arr.length)];
}

function shuffleArr(arr) {
  const a = [...arr];
  for (let i = a.length - 1; i > 0; i--) {
    const j = Math.floor(Math.random() * (i + 1));
    [a[i], a[j]] = [a[j], a[i]];
  }
  return a;
}

function safeDisplayName(hub, userId) {
  const u = hub.getUserById(userId);
  return u?.display_name || "Thành viên";
}

function safeUserLite(hub, userId) {
  const u = hub.getUserById(userId);
  return {
    userId,
    displayName: u?.display_name || "Thành viên",
    avatarFileId: u?.avatar_file_id || null,
    avatarColor: Number(u?.avatar_color || 0xFF22D3EE)
  };
}

export function resolveActivityRoomAccess(hub, senderId, groupId, toUserId, roomKeyInput = "") {
  let gId = String(groupId || "").trim();
  let peerId = String(toUserId || "").trim();
  if (!gId && !peerId && roomKeyInput) {
    if (roomKeyInput.startsWith("g:")) gId = roomKeyInput.slice(2);
    else if (roomKeyInput.startsWith("dm:")) {
      const parts = roomKeyInput.slice(3).split(":");
      if (parts.length === 2 && parts.includes(senderId)) {
        peerId = parts[0] === senderId ? parts[1] : parts[0];
      }
    }
  }
  if (gId) {
    const members = hub.sql
      .exec("SELECT user_id FROM group_members WHERE group_id = ?", gId)
      .toArray()
      .map((r) => r.user_id);
    if (!members.includes(senderId)) return null;
    return { roomKey: `g:${gId}`, groupId: gId, peerId: null, targets: members };
  }
  if (peerId && peerId !== senderId) {
    if (!hub.areFriends(senderId, peerId)) return null;
    if (hub.isBlocked(peerId, senderId) || hub.isBlocked(senderId, peerId)) return null;
    const sorted = [senderId, peerId].sort();
    return { roomKey: `dm:${sorted[0]}:${sorted[1]}`, groupId: null, peerId, targets: [senderId, peerId] };
  }
  return null;
}

export function ensureWatchRoomsLoaded(hub) {
  if (hub.watchRoomsLoaded) return;
  if (!hub.watchRooms) hub.watchRooms = new Map();
  try {
    const now = Date.now();
    const rows = hub.sql.exec("SELECT room_key, room_json, updated_at FROM watch_rooms").toArray();
    const expired = [];
    for (const row of rows) {
      if (now - Number(row.updated_at || 0) > 6 * 3600 * 1000) {
        expired.push(row.room_key);
        continue;
      }
      try {
        const parsed = JSON.parse(row.room_json);
        if (parsed && parsed.roomKey && parsed.currentVideo) hub.watchRooms.set(parsed.roomKey, parsed);
      } catch {
        expired.push(row.room_key);
      }
    }
    for (const k of expired) {
      try { hub.sql.exec("DELETE FROM watch_rooms WHERE room_key = ?", k); } catch {}
    }
  } catch {}
  hub.watchRoomsLoaded = true;
}

function persistWatchRoom(hub, room) {
  if (!room || !room.roomKey) return;
  try {
    hub.sql.exec(
      `INSERT INTO watch_rooms (room_key, group_id, room_json, updated_at)
       VALUES (?, ?, ?, ?)
       ON CONFLICT(room_key) DO UPDATE SET group_id=excluded.group_id, room_json=excluded.room_json, updated_at=excluded.updated_at`,
      room.roomKey, room.groupId || null, JSON.stringify(room), Number(room.updatedAt || Date.now())
    );
  } catch {}
}

function deleteWatchRoom(hub, roomKey) {
  if (hub.watchRooms) hub.watchRooms.delete(roomKey);
  if (hub.watchRoomViewers) hub.watchRoomViewers.delete(roomKey);
  try { hub.sql.exec("DELETE FROM watch_rooms WHERE room_key = ?", roomKey); } catch {}
}

export function projectWatchRoom(hub, roomKey) {
  ensureWatchRoomsLoaded(hub);
  const room = hub.watchRooms.get(roomKey);
  if (!room) return null;
  const now = Date.now();
  if (now - Number(room.updatedAt || 0) > 6 * 3600 * 1000) {
    deleteWatchRoom(hub, roomKey);
    return null;
  }
  const rate = WATCH_RATES.includes(Number(room.playbackRate)) ? Number(room.playbackRate) : 1;
  const elapsed = room.isPlaying ? Math.max(0, now - Number(room.updatedAt || now)) * rate : 0;
  const maxMs = room.currentVideo?.durationSec > 0 ? room.currentVideo.durationSec * 1000 : 36_000_000;
  const viewersMap = hub.watchRoomViewers?.get(roomKey);
  return {
    activity: "watch",
    roomKey: room.roomKey,
    groupId: room.groupId || null,
    hostUserId: room.hostUserId,
    hostName: room.hostName,
    hostOnly: Boolean(room.hostOnly),
    playbackRate: rate,
    loopMode: ["off", "one", "all"].includes(room.loopMode) ? room.loopMode : "off",
    lastActorName: room.lastActorName || "",
    lastActionLabel: room.lastActionLabel || "",
    syncSeq: Number(room.syncSeq || 0),
    currentVideo: room.currentVideo,
    queue: Array.isArray(room.queue) ? room.queue : [],
    viewers: viewersMap ? [...viewersMap.values()] : [],
    isPlaying: Boolean(room.isPlaying),
    positionMs: Math.min(maxMs, Math.max(0, Math.round((room.positionMs || 0) + elapsed))),
    updatedAt: now
  };
}

function sanitizeWatchVideo(raw, addedBy) {
  if (!raw || typeof raw !== "object") return null;
  const youtubeId = extractYoutubeId(raw.youtubeId || raw.url || raw.id || "");
  if (!youtubeId) return null;
  return {
    id: youtubeId,
    youtubeId,
    title: String(raw.title || "Video YouTube").trim().slice(0, 100) || "Video YouTube",
    artist: String(raw.artist || raw.channel || "YouTube").trim().slice(0, 80) || "YouTube",
    artworkUrl: `https://i.ytimg.com/vi/${youtubeId}/hqdefault.jpg`,
    durationSec: Math.max(0, Math.min(36000, Math.round(Number(raw.durationSec || 0)))),
    addedBy: String(addedBy || raw.addedBy || "").slice(0, 50)
  };
}

function recordGameResult(hub, access, activity, winnerId, winnerName, summary, scoresArr, actorId, rematch = null) {
  const id = crypto.randomUUID();
  const now = Date.now();
  const title = ACTIVITY_LABELS[activity] || activity;
  const cleanScores = Array.isArray(scoresArr)
    ? scoresArr.slice(0, 20).map((s) => ({
        userId: String(s.userId || ""),
        name: String(s.name || "Thành viên").slice(0, 40),
        score: Number(s.score || 0),
        won: Boolean(s.won || (winnerId && s.userId === winnerId))
      }))
    : [];
  try {
    hub.sql.exec(
      `INSERT INTO game_results (id, room_key, group_id, activity, winner_id, winner_name, summary, scores_json, created_at)
       VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)`,
      id, access.roomKey, access.groupId || null, activity, winnerId || null, winnerName || null,
      String(summary || "").slice(0, 240), JSON.stringify(cleanScores), now
    );
  } catch {}

  const payload = JSON.stringify({
    activity,
    title,
    summary: String(summary || "").slice(0, 240),
    winnerId: winnerId || null,
    winnerName: winnerName || null,
    scores: cleanScores,
    rematch: rematch || { activity }
  });
  const msgActor = actorId || access.targets[0] || "";
  if (access.groupId) {
    const gmsg = {
      id: crypto.randomUUID(),
      groupId: access.groupId,
      fromUserId: msgActor,
      type: "GAME_RESULT",
      content: payload,
      fileId: null,
      fileName: null,
      fileSizeBytes: 0,
      mimeType: null,
      timestamp: now,
      replyToMessageId: null,
      editedAt: null,
      isDeleted: false,
      isPinned: false,
      reactions: []
    };
    hub.sql.exec(
      `INSERT INTO group_messages (id,group_id,from_user_id,type,content,file_id,file_name,file_size_bytes,mime_type,timestamp,reply_to_id)
       VALUES (?,?,?,'GAME_RESULT',?,NULL,NULL,0,NULL,?,NULL)`,
      gmsg.id, access.groupId, msgActor, payload, now
    );
    hub.broadcastToGroup(access.groupId, { event: "group_message", message: gmsg, senderName: title });
  } else if (access.peerId) {
    const toId = msgActor === access.targets[0] ? access.targets[1] : access.targets[0];
    const msg = {
      id: crypto.randomUUID(),
      fromUserId: msgActor,
      toUserId: toId,
      type: "GAME_RESULT",
      content: payload,
      fileId: null,
      fileName: null,
      fileSizeBytes: 0,
      mimeType: null,
      timestamp: now,
      status: "DELIVERED",
      replyToMessageId: null,
      editedAt: null,
      isDeleted: false,
      isPinned: false,
      reactions: []
    };
    hub.sql.exec(
      `INSERT INTO messages (id,from_user_id,to_user_id,type,content,file_id,file_name,file_size_bytes,mime_type,timestamp,is_read)
       VALUES (?,?,?,'GAME_RESULT',?,NULL,NULL,0,NULL,?,1)`,
      msg.id, msgActor, toId, payload, now
    );
    hub.sql.exec("INSERT INTO message_meta (message_id, status) VALUES (?, 'READ')", msg.id);
    for (const uid of access.targets) {
      hub.sendToUser(uid, { event: "new_message", message: msg, senderName: title });
    }
  }
}

export function formatGameResultPreview(rawContent) {
  try {
    const o = JSON.parse(String(rawContent || "{}"));
    if (o.summary) return `🎮 ${o.summary}`;
    if (o.title) return `🎮 Kết quả ${o.title}`;
  } catch {}
  return "🎮 Kết quả trò chơi";
}

function projectRoomForUser(hub, room, userId) {
  if (!room) return null;
  if (room.activity === "trivia") {
    const q = room.questions?.[room.currentIndex] || null;
    const showAns = room.status === "reveal" || room.status === "finished";
    return {
      activity: "trivia",
      roomKey: room.roomKey,
      groupId: room.groupId || null,
      hostUserId: room.hostUserId,
      category: room.category,
      status: room.status,
      players: room.players,
      scores: room.scores,
      currentIndex: room.currentIndex,
      totalQuestions: room.questions?.length || 0,
      questionDeadline: room.questionDeadline || 0,
      answers: showAns
        ? room.currentAnswers
        : Object.fromEntries(
            Object.entries(room.currentAnswers || {}).map(([k, v]) => [k, k === userId ? v : -1])
          ),
      answeredCount: Object.keys(room.currentAnswers || {}).length,
      question: q ? {
        cat: q.cat,
        q: q.q,
        options: q.options,
        answer: showAns ? q.answer : -1
      } : null,
      winnerId: room.winnerId || null,
      winnerName: room.winnerName || null,
      updatedAt: room.updatedAt
    };
  }
  return room;
}

function broadcastRoom(hub, access, room, action, fromUserId, extra = {}) {
  const fromDisplayName = safeDisplayName(hub, fromUserId);
  const sentAt = Date.now();
  for (const uid of access.targets) {
    const state = room ? projectRoomForUser(hub, room, uid) : null;
    hub.sendToUser(uid, {
      event: "activity",
      roomKey: access.roomKey,
      groupId: access.groupId || null,
      activity: extra.activity || room?.activity || "",
      action,
      fromUserId,
      fromDisplayName,
      state,
      sentAt,
      ...extra
    });
  }
}

export function getActiveActivitiesForRoom(hub, roomKey, userId) {
  if (!hub.activityRooms) hub.activityRooms = new Map();
  const out = {};
  const wp = projectWatchRoom(hub, roomKey);
  if (wp) out.watch = wp;
  const now = Date.now();
  for (const [key, room] of hub.activityRooms.entries()) {
    if (!key.startsWith(roomKey + ":")) continue;
    // Expire idle RAM rooms after 2 hours
    if (now - Number(room.updatedAt || 0) > 2 * 3600 * 1000) {
      hub.activityRooms.delete(key);
      continue;
    }
    out[room.activity] = projectRoomForUser(hub, room, userId);
  }
  return out;
}

export function getActivityLeaderboard(hub, roomKey) {
  const rows = hub.sql.exec(
    `SELECT id, activity, winner_id, winner_name, summary, scores_json, created_at
     FROM game_results WHERE room_key = ? ORDER BY created_at DESC LIMIT 60`,
    roomKey
  ).toArray();

  const stats = new Map();
  const recent = [];
  const streakTrack = new Map();
  const ensure = (uid, name) => {
    let s = stats.get(uid);
    if (!s) {
      const u = hub.getUserById(uid);
      s = {
        userId: uid,
        displayName: u?.display_name || name || "Thành viên",
        avatarFileId: u?.avatar_file_id || null,
        avatarColor: Number(u?.avatar_color || 0xFF22D3EE),
        wins: 0,
        games: 0,
        points: 0,
        currentStreak: 0,
        byActivity: {}
      };
      stats.set(uid, s);
    }
    return s;
  };

  for (const row of rows) {
    let scores = [];
    try { scores = JSON.parse(row.scores_json || "[]"); } catch {}
    recent.push({
      id: row.id,
      activity: row.activity,
      title: ACTIVITY_LABELS[row.activity] || row.activity,
      winnerId: row.winner_id || null,
      winnerName: row.winner_name || null,
      summary: row.summary,
      scores,
      createdAt: Number(row.created_at)
    });
    for (const sc of scores) {
      if (!sc.userId) continue;
      const st = ensure(sc.userId, sc.name);
      st.games += 1;
      st.points += Number(sc.score || 0);
      const won = Boolean(sc.won || (row.winner_id && sc.userId === row.winner_id));
      if (won) st.wins += 1;
      st.byActivity[row.activity] = (st.byActivity[row.activity] || 0) + (won ? 1 : 0);
      // rows are newest-first, so streak counts consecutive wins from top until first non-win
      if (!streakTrack.has(sc.userId)) {
        if (won) st.currentStreak += 1;
        else streakTrack.set(sc.userId, true);
      }
    }
  }

  const players = [...stats.values()].sort((a, b) => b.wins - a.wins || b.points - a.points || b.games - a.games);
  return { roomKey, totalGames: rows.length, players, recent: recent.slice(0, 15) };
}

export function handleActivityEvent(hub, senderId, data) {
  if (!hub.activityRooms) hub.activityRooms = new Map();
  if (!hub.activityReactCooldown) hub.activityReactCooldown = new Map();
  ensureWatchRoomsLoaded(hub);

  const activity = String(data.activity || "").trim();
  if (!ACTIVITY_TYPES.includes(activity)) return;
  const action = String(data.action || "").trim();
  const access = resolveActivityRoomAccess(hub, senderId, data.groupId, data.toUserId, data.roomKey);
  if (!access) return;

  const senderLite = safeUserLite(hub, senderId);
  const now = Date.now();
  const slotKey = `${access.roomKey}:${activity}`;

  // Global close
  if (action === "close") {
    if (activity === "watch") {
      const wr = hub.watchRooms.get(access.roomKey);
      if (wr && wr.hostOnly && wr.hostUserId !== senderId) return;
      deleteWatchRoom(hub, access.roomKey);
    } else {
      hub.activityRooms.delete(slotKey);
    }
    broadcastRoom(hub, access, null, "close", senderId, { activity });
    return;
  }

  // ==================== 1. WHITEBOARD (Vẽ chung realtime) ====================
  if (activity === "draw") {
    let room = hub.activityRooms.get(slotKey);
    if (action === "start" || (!room && action === "strokes")) {
      if (!room) {
        room = { activity: "draw", roomKey: access.roomKey, groupId: access.groupId, hostUserId: senderId, strokes: [], bg: "#0f172a", updatedAt: now };
        hub.activityRooms.set(slotKey, room);
      }
      if (action === "start") {
        broadcastRoom(hub, access, room, "state", senderId);
        return;
      }
    }
    if (!room) return;
    if (action === "strokes") {
      const incoming = sanitizeStrokes(data.strokes);
      if (!incoming.length) return;
      for (const st of incoming) {
        room.strokes.push({ ...st, by: senderId });
      }
      if (room.strokes.length > MAX_STROKES) {
        room.strokes.splice(0, room.strokes.length - MAX_STROKES);
      }
      room.updatedAt = now;
      // Only broadcast incremental batch to peers (sender already drew locally!)
      const fromDisplayName = senderLite.displayName;
      for (const uid of access.targets) {
        if (uid === senderId) continue;
        hub.sendToUser(uid, {
          event: "activity", roomKey: access.roomKey, groupId: access.groupId || null,
          activity: "draw", action: "strokes", fromUserId: senderId, fromDisplayName,
          strokes: incoming, sentAt: now
        });
      }
      return;
    }
    if (action === "undo") {
      for (let i = room.strokes.length - 1; i >= 0; i--) {
        if (room.strokes[i].by === senderId || !room.strokes[i].by) {
          room.strokes.splice(i, 1);
          break;
        }
      }
      room.updatedAt = now;
      broadcastRoom(hub, access, room, "state", senderId);
      return;
    }
    if (action === "clear") {
      room.strokes = [];
      room.updatedAt = now;
      broadcastRoom(hub, access, room, "state", senderId);
      return;
    }
    if (action === "snapshot_request" || action === "join") {
      hub.sendToUser(senderId, {
        event: "activity", roomKey: access.roomKey, groupId: access.groupId || null,
        activity: "draw", action: "state", fromUserId: senderId, fromDisplayName: senderLite.displayName,
        state: room, sentAt: now
      });
    }
    return;
  }

  // ==================== 2. WATCH PARTY (Xem chung YouTube) ====================
  if (activity === "watch") {
    if (!hub.watchRoomViewers) hub.watchRoomViewers = new Map();
    let room = hub.watchRooms.get(access.roomKey);
    if (action === "react") {
      const prev = hub.activityReactCooldown.get(senderId) || 0;
      if (now - prev < 150) return;
      hub.activityReactCooldown.set(senderId, now);
      const emoji = String(data.emoji || "❤️").slice(0, 8);
      for (const uid of access.targets) {
        if (uid === senderId) continue;
        hub.sendToUser(uid, {
          event: "activity", roomKey: access.roomKey, groupId: access.groupId || null,
          activity: "watch", action: "react", fromUserId: senderId, fromDisplayName: senderLite.displayName,
          emoji, sentAt: now
        });
      }
      return;
    }
    const setViewer = (joined) => {
      if (!hub.watchRoomViewers.has(access.roomKey)) hub.watchRoomViewers.set(access.roomKey, new Map());
      const m = hub.watchRoomViewers.get(access.roomKey);
      if (joined) m.set(senderId, senderLite);
      else m.delete(senderId);
    };
    let shouldPersist = true;
    const bumpSync = (label = "") => {
      room.syncSeq = Number(room.syncSeq || 0) + 1;
      if (label) {
        room.lastActorName = senderLite.displayName;
        room.lastActionLabel = label;
      }
    };
    const ensureCanCtl = () => room && (!room.hostOnly || room.hostUserId === senderId);

    if (action === "join_presence") {
      if (!room) return;
      setViewer(true);
      shouldPersist = false;
    } else if (action === "leave_presence") {
      if (!room) return;
      setViewer(false);
      shouldPersist = false;
    } else if (action === "load") {
      const video = sanitizeWatchVideo(data.video || data, senderLite.displayName);
      if (!video) return;
      if (room && !ensureCanCtl()) return;
      if (!room) {
        room = {
          roomKey: access.roomKey, groupId: access.groupId, hostUserId: senderId, hostName: senderLite.displayName,
          hostOnly: false, playbackRate: 1, loopMode: "off", syncSeq: 1,
          lastActorName: senderLite.displayName, lastActionLabel: `${senderLite.displayName} mở "${video.title.slice(0, 32)}"`,
          currentVideo: video, queue: [], isPlaying: true, positionMs: Math.max(0, Number(data.positionMs || 0)), updatedAt: now
        };
        hub.watchRooms.set(access.roomKey, room);
      } else {
        room.currentVideo = video;
        room.isPlaying = true;
        room.positionMs = Math.max(0, Number(data.positionMs || 0));
        room.updatedAt = now;
        bumpSync(`${senderLite.displayName} đổi video`);
      }
      setViewer(true);
    } else if (action === "queue_add") {
      const video = sanitizeWatchVideo(data.video || data, senderLite.displayName);
      if (!video) return;
      if (!room) {
        room = {
          roomKey: access.roomKey, groupId: access.groupId, hostUserId: senderId, hostName: senderLite.displayName,
          hostOnly: false, playbackRate: 1, loopMode: "off", syncSeq: 1,
          lastActorName: senderLite.displayName, lastActionLabel: `${senderLite.displayName} mở "${video.title.slice(0, 32)}"`,
          currentVideo: video, queue: [], isPlaying: true, positionMs: 0, updatedAt: now
        };
        hub.watchRooms.set(access.roomKey, room);
        setViewer(true);
      } else {
        if (room.queue.length < 25) room.queue.push(video);
        room.updatedAt = now;
        bumpSync(`${senderLite.displayName} thêm vào hàng đợi`);
      }
    } else if (action === "queue_remove") {
      if (!ensureCanCtl()) return;
      const vid = String(data.youtubeId || data.id || "");
      room.queue = room.queue.filter((v) => v.youtubeId !== vid);
      room.updatedAt = now;
      bumpSync();
    } else if (action === "queue_play_now") {
      if (!ensureCanCtl()) return;
      const vid = String(data.youtubeId || data.id || "");
      const idx = room.queue.findIndex((v) => v.youtubeId === vid);
      if (idx < 0) return;
      const [picked] = room.queue.splice(idx, 1);
      if (room.loopMode === "all" && room.currentVideo) room.queue.push(room.currentVideo);
      room.currentVideo = picked;
      room.isPlaying = true;
      room.positionMs = 0;
      room.updatedAt = now;
      bumpSync(`${senderLite.displayName} chuyển video`);
    } else if (action === "queue_clear") {
      if (!ensureCanCtl()) return;
      room.queue = [];
      room.updatedAt = now;
      bumpSync(`${senderLite.displayName} xóa hàng đợi`);
    } else if (action === "next") {
      if (!ensureCanCtl()) return;
      if (room.loopMode === "one" && data.forceNext !== true && room.currentVideo) {
        room.isPlaying = true;
        room.positionMs = 0;
        room.updatedAt = now;
        bumpSync("Phát lại video");
      } else if (room.queue.length > 0) {
        const finished = room.currentVideo;
        room.currentVideo = room.queue.shift();
        if (room.loopMode === "all" && finished) room.queue.push(finished);
        room.isPlaying = true;
        room.positionMs = 0;
        room.updatedAt = now;
        bumpSync(`${senderLite.displayName} chuyển video tiếp`);
      } else if (room.loopMode === "all" && room.currentVideo) {
        room.isPlaying = true;
        room.positionMs = 0;
        room.updatedAt = now;
        bumpSync("Phát lại từ đầu");
      } else {
        deleteWatchRoom(hub, access.roomKey);
        broadcastRoom(hub, access, null, "close", senderId, { activity: "watch" });
        return;
      }
    } else if (action === "pause") {
      if (!ensureCanCtl()) return;
      const proj = projectWatchRoom(hub, access.roomKey);
      room.isPlaying = false;
      room.positionMs = data.positionMs != null ? Math.max(0, Number(data.positionMs)) : (proj?.positionMs || 0);
      room.updatedAt = now;
      bumpSync(`${senderLite.displayName} tạm dừng ở ${fmtMmSs(room.positionMs)}`);
    } else if (action === "play" || action === "resume") {
      if (!ensureCanCtl()) return;
      const proj = projectWatchRoom(hub, access.roomKey);
      room.isPlaying = true;
      room.positionMs = data.positionMs != null ? Math.max(0, Number(data.positionMs)) : (proj?.positionMs || 0);
      room.updatedAt = now;
      bumpSync(`${senderLite.displayName} tiếp tục phát`);
    } else if (action === "seek") {
      if (!ensureCanCtl()) return;
      room.positionMs = Math.max(0, Number(data.positionMs || 0));
      room.updatedAt = now;
      bumpSync(`${senderLite.displayName} tua tới ${fmtMmSs(room.positionMs)}`);
    } else if (action === "set_rate") {
      if (!ensureCanCtl()) return;
      const proj = projectWatchRoom(hub, access.roomKey);
      const nextRate = Number(data.playbackRate || 1);
      if (!WATCH_RATES.includes(nextRate)) return;
      room.positionMs = data.positionMs != null ? Math.max(0, Number(data.positionMs)) : (proj?.positionMs || 0);
      room.playbackRate = nextRate;
      room.updatedAt = now;
      bumpSync(`${senderLite.displayName} đặt tốc độ ${nextRate}x`);
    } else if (action === "set_loop") {
      if (!ensureCanCtl()) return;
      const m = String(data.loopMode || "");
      room.loopMode = ["off", "one", "all"].includes(m)
        ? m
        : (room.loopMode === "off" ? "one" : (room.loopMode === "one" ? "all" : "off"));
      room.updatedAt = now;
      bumpSync();
    } else if (action === "toggle_host_only") {
      if (!room || room.hostUserId !== senderId) return;
      room.hostOnly = !room.hostOnly;
      room.updatedAt = now;
      bumpSync(room.hostOnly ? "Chỉ Host điều khiển" : "Mọi người cùng điều khiển");
    } else if (action === "heartbeat") {
      // Lightweight RAM-only host time anchor (0 SQLite writes)
      if (!room || senderId !== room.hostUserId) return;
      if (data.positionMs != null) room.positionMs = Math.max(0, Number(data.positionMs));
      if (typeof data.isPlaying === "boolean") room.isPlaying = data.isPlaying;
      if (data.durationSec > 0 && room.currentVideo) room.currentVideo.durationSec = Math.round(Number(data.durationSec));
      room.updatedAt = now;
      shouldPersist = false;
    } else if (action === "resync") {
      if (!room) return;
      if (data.positionMs != null && ensureCanCtl()) {
        room.positionMs = Math.max(0, Number(data.positionMs || 0));
        if (typeof data.isPlaying === "boolean") room.isPlaying = data.isPlaying;
        room.updatedAt = now;
        bumpSync(`${senderLite.displayName} đồng bộ tại ${fmtMmSs(room.positionMs)}`);
      } else {
        shouldPersist = false;
      }
    } else return;

    if (shouldPersist && room) persistWatchRoom(hub, room);
    const proj = projectWatchRoom(hub, access.roomKey);
    if (action === "heartbeat") {
      // Send silent drift-check anchor only to non-host viewers (no toast/UI jitter)
      for (const uid of access.targets) {
        if (uid === senderId) continue;
        hub.sendToUser(uid, {
          event: "activity", roomKey: access.roomKey, groupId: access.groupId || null,
          activity: "watch", action: "sync_tick", fromUserId: senderId, fromDisplayName: senderLite.displayName,
          state: proj, sentAt: now
        });
      }
    } else {
      broadcastRoom(hub, access, proj, "state", senderId, { activity: "watch" });
    }
    return;
  }

  // ==================== 3. CARO 15×15 ====================
  if (activity === "caro") {
    let room = hub.activityRooms.get(slotKey);
    if (action === "start") {
      const swap = Boolean(room && room.playerX && room.playerO && data.rematch);
      const prevX = room?.playerX;
      const prevO = room?.playerO;
      const playerX = swap ? prevO : senderId;
      const playerO = swap ? prevX : (access.peerId ? (access.targets.find((id) => id !== senderId) || null) : null);
      room = {
        activity: "caro",
        roomKey: access.roomKey,
        groupId: access.groupId,
        size: CARO_SIZE,
        board: new Array(CARO_SIZE * CARO_SIZE).fill(0),
        playerX,
        playerO,
        playerXName: safeDisplayName(hub, playerX),
        playerOName: playerO ? safeDisplayName(hub, playerO) : "",
        turn: "X",
        status: playerO ? "playing" : "waiting",
        lastMove: null,
        winLine: [],
        winnerId: null,
        winnerName: null,
        movesCount: 0,
        updatedAt: now
      };
      hub.activityRooms.set(slotKey, room);
      broadcastRoom(hub, access, room, "state", senderId);
      return;
    }
    if (!room) return;
    if (action === "join") {
      if (!room.playerO && senderId !== room.playerX) {
        room.playerO = senderId;
        room.playerOName = senderLite.displayName;
        room.status = "playing";
        room.updatedAt = now;
        broadcastRoom(hub, access, room, "state", senderId);
      }
      return;
    }
    if (action === "resign") {
      if (room.status !== "playing") return;
      if (senderId !== room.playerX && senderId !== room.playerO) return;
      const winnerId = senderId === room.playerX ? room.playerO : room.playerX;
      const winnerName = safeDisplayName(hub, winnerId);
      room.status = "finished";
      room.winnerId = winnerId;
      room.winnerName = winnerName;
      room.updatedAt = now;
      broadcastRoom(hub, access, room, "state", senderId);
      recordGameResult(
        hub, access, "caro", winnerId, winnerName,
        `${winnerName} thắng Caro (${senderLite.displayName} xin thua)`,
        [
          { userId: room.playerX, name: room.playerXName, score: winnerId === room.playerX ? 1 : 0, won: winnerId === room.playerX },
          { userId: room.playerO, name: room.playerOName, score: winnerId === room.playerO ? 1 : 0, won: winnerId === room.playerO }
        ],
        winnerId,
        { activity: "caro" }
      );
      return;
    }
    if (action === "move") {
      if (room.status !== "playing") return;
      const row = Number(data.row);
      const col = Number(data.col);
      if (!Number.isInteger(row) || !Number.isInteger(col) || row < 0 || row >= CARO_SIZE || col < 0 || col >= CARO_SIZE) return;
      const isX = senderId === room.playerX;
      const isO = senderId === room.playerO;
      if ((room.turn === "X" && !isX) || (room.turn === "O" && !isO)) return;
      const idx = row * CARO_SIZE + col;
      if (room.board[idx] !== 0) return;
      const mark = room.turn === "X" ? 1 : 2;
      room.board[idx] = mark;
      room.lastMove = [row, col];
      room.movesCount += 1;
      room.updatedAt = now;
      const winLine = checkCaroWinner(room.board, row, col, mark);
      if (winLine) {
        room.status = "finished";
        room.winLine = winLine;
        room.winnerId = senderId;
        room.winnerName = senderLite.displayName;
        broadcastRoom(hub, access, room, "state", senderId);
        recordGameResult(
          hub, access, "caro", senderId, senderLite.displayName,
          `${senderLite.displayName} thắng Cờ Caro sau ${room.movesCount} nước!`,
          [
            { userId: room.playerX, name: room.playerXName, score: senderId === room.playerX ? 1 : 0, won: senderId === room.playerX },
            { userId: room.playerO, name: room.playerOName, score: senderId === room.playerO ? 1 : 0, won: senderId === room.playerO }
          ],
          senderId,
          { activity: "caro" }
        );
      } else if (room.movesCount >= CARO_SIZE * CARO_SIZE) {
        room.status = "finished";
        room.winnerId = null;
        room.winnerName = "Hòa";
        broadcastRoom(hub, access, room, "state", senderId);
        recordGameResult(
          hub, access, "caro", null, null,
          `Ván Cờ Caro giữa ${room.playerXName} & ${room.playerOName} hòa!`,
          [
            { userId: room.playerX, name: room.playerXName, score: 0, won: false },
            { userId: room.playerO, name: room.playerOName, score: 0, won: false }
          ],
          senderId,
          { activity: "caro" }
        );
      } else {
        room.turn = room.turn === "X" ? "O" : "X";
        broadcastRoom(hub, access, room, "state", senderId);
      }
    }
    return;
  }

  // ==================== 4. WHEEL (Vòng quay quyết định) ====================
  if (activity === "wheel") {
    let room = hub.activityRooms.get(slotKey);
    const sanitizeOptions = (opts) => (Array.isArray(opts) ? opts : [])
      .map((s) => String(s || "").trim().slice(0, 48))
      .filter(Boolean)
      .slice(0, 16);

    if (action === "start") {
      const preset = WHEEL_PRESETS.find((p) => p.id === data.presetId) || WHEEL_PRESETS[0];
      const options = sanitizeOptions(data.options).length >= 2 ? sanitizeOptions(data.options) : [...preset.options];
      room = {
        activity: "wheel",
        roomKey: access.roomKey,
        groupId: access.groupId,
        title: String(data.title || preset.label).slice(0, 60),
        options,
        spinId: 0,
        winnerIndex: -1,
        winnerLabel: "",
        extraTurns: 5,
        startedAt: 0,
        durationMs: WHEEL_DURATION_MS,
        history: [],
        updatedAt: now
      };
      hub.activityRooms.set(slotKey, room);
      broadcastRoom(hub, access, room, "state", senderId);
      return;
    }
    if (!room) return;
    if (action === "update_options") {
      const options = sanitizeOptions(data.options);
      if (options.length < 2) return;
      room.options = options;
      if (data.title) room.title = String(data.title).slice(0, 60);
      room.winnerIndex = -1;
      room.winnerLabel = "";
      room.updatedAt = now;
      broadcastRoom(hub, access, room, "state", senderId);
      return;
    }
    if (action === "spin") {
      if (!room.options.length) return;
      const idx = Math.floor(Math.random() * room.options.length);
      room.spinId += 1;
      room.winnerIndex = idx;
      room.winnerLabel = room.options[idx];
      room.extraTurns = 5 + Math.floor(Math.random() * 3);
      room.startedAt = now;
      room.durationMs = WHEEL_DURATION_MS;
      room.history.unshift({ label: room.winnerLabel, by: senderLite.displayName, ts: now });
      if (room.history.length > 10) room.history.pop();
      room.updatedAt = now;
      broadcastRoom(hub, access, room, "state", senderId);
      if (data.postResult !== false) {
        recordGameResult(
          hub, access, "wheel", null, room.winnerLabel,
          `Vòng quay "${room.title}" chọn: ${room.winnerLabel}`,
          [], senderId, { activity: "wheel", options: room.options, title: room.title }
        );
      }
    }
    return;
  }

  // ==================== 7. TRIVIA (Đố vui 210 câu tiếng Việt) ====================
  if (activity === "trivia") {
    let room = hub.activityRooms.get(slotKey);
    const finishTrivia = (r, actorId) => {
      r.status = "finished";
      r.updatedAt = Date.now();
      const sorted = r.players.map((p) => ({
        userId: p.userId,
        name: p.displayName,
        score: Number(r.scores[p.userId] || 0),
        won: false
      })).sort((a, b) => b.score - a.score);
      const top = sorted[0];
      const isTie = sorted.length > 1 && sorted[0].score === sorted[1].score;
      const winnerId = (!isTie && top && top.score > 0) ? top.userId : null;
      const winnerName = winnerId ? top.name : "Hòa";
      if (winnerId && top) top.won = true;
      r.winnerId = winnerId;
      r.winnerName = winnerName;
      broadcastRoom(hub, access, r, "state", actorId);
      recordGameResult(
        hub, access, "trivia", winnerId, winnerName,
        winnerId ? `${winnerName} vô địch Đố vui Trivia (${top.score} điểm)!` : "Trận Đố vui Trivia kết thúc hòa!",
        sorted, winnerId || actorId, { activity: "trivia", category: r.category, totalQuestions: r.questions.length }
      );
    };

    if (action === "start") {
      const category = TRIVIA_CATEGORIES.includes(data.category) ? data.category : "Tất cả";
      const pool = category === "Tất cả" ? TRIVIA_BANK : TRIVIA_BANK.filter((q) => q.cat === category);
      const count = [5, 10, 15].includes(Number(data.totalQuestions)) ? Number(data.totalQuestions) : 5;
      const questions = shuffleArr(pool).slice(0, Math.min(count, pool.length));
      const players = access.peerId
        ? [safeUserLite(hub, senderId), safeUserLite(hub, access.peerId)]
        : [senderLite];
      const scores = {};
      for (const p of players) scores[p.userId] = 0;
      room = {
        activity: "trivia",
        roomKey: access.roomKey,
        groupId: access.groupId,
        hostUserId: senderId,
        category,
        status: "question",
        players,
        scores,
        questions,
        currentIndex: 0,
        currentAnswers: {},
        questionDeadline: now + TRIVIA_QUESTION_MS,
        winnerId: null,
        winnerName: null,
        updatedAt: now
      };
      hub.activityRooms.set(slotKey, room);
      broadcastRoom(hub, access, room, "state", senderId);
      return;
    }
    if (!room) return;
    if (action === "join") {
      if (!room.players.some((p) => p.userId === senderId) && room.status !== "finished") {
        room.players.push(senderLite);
        room.scores[senderId] = room.scores[senderId] || 0;
        room.updatedAt = now;
        broadcastRoom(hub, access, room, "state", senderId);
      }
      return;
    }
    if (action === "answer" && room.status === "question") {
      const idx = Number(data.optionIndex);
      if (!Number.isInteger(idx) || idx < 0 || idx > 3) return;
      if (room.currentAnswers[senderId] !== undefined) return;
      if (!room.players.some((p) => p.userId === senderId)) {
        room.players.push(senderLite);
        room.scores[senderId] = room.scores[senderId] || 0;
      }
      room.currentAnswers[senderId] = idx;
      const q = room.questions[room.currentIndex];
      if (q && idx === q.answer) {
        const remainFrac = Math.max(0, Math.min(1, (room.questionDeadline - now) / TRIVIA_QUESTION_MS));
        const pts = Math.round(100 + remainFrac * 150);
        room.scores[senderId] = Number(room.scores[senderId] || 0) + pts;
      }
      if (Object.keys(room.currentAnswers).length >= room.players.length) {
        room.status = "reveal";
      }
      room.updatedAt = now;
      broadcastRoom(hub, access, room, "state", senderId);
      return;
    }
    if (action === "timeout" && room.status === "question") {
      if (now < room.questionDeadline - 500) return;
      room.status = "reveal";
      room.updatedAt = now;
      broadcastRoom(hub, access, room, "state", senderId);
      return;
    }
    if (action === "next" && room.status === "reveal") {
      if (room.currentIndex + 1 >= room.questions.length) {
        finishTrivia(room, senderId);
      } else {
        room.currentIndex += 1;
        room.currentAnswers = {};
        room.status = "question";
        room.questionDeadline = now + TRIVIA_QUESTION_MS;
        room.updatedAt = now;
        broadcastRoom(hub, access, room, "state", senderId);
      }
    }
  }
}

export function onActivitySocketClose(hub, userId) {
  if (!hub.watchRoomViewers) return;
  const now = Date.now();
  for (const [roomKey, map] of hub.watchRoomViewers.entries()) {
    if (map.delete(userId)) {
      const proj = projectWatchRoom(hub, roomKey);
      if (!proj) continue;
      const targets = proj.groupId
        ? hub.sql.exec("SELECT user_id FROM group_members WHERE group_id = ?", proj.groupId).toArray().map((r) => r.user_id)
        : (roomKey.startsWith("dm:") ? roomKey.slice(3).split(":") : []);
      for (const uid of targets) {
        hub.sendToUser(uid, {
          event: "activity", roomKey, groupId: proj.groupId || null,
          activity: "watch", action: "state", fromUserId: userId, fromDisplayName: "",
          state: proj, sentAt: now
        });
      }
    }
  }
}
