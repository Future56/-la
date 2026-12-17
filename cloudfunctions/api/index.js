'use strict';
/**
 * 自持 v4.0 云端接口（单个云函数 api + HTTP 网关触发 + CloudBase PostgreSQL）
 *
 * 请求：POST JSON { action: 'auth.login', ...参数 }
 * 响应：{ ok: true, data: {...} } / { ok: false, code, error }
 *
 * 安全模型：
 * - 业务鉴权完全由本函数签发的 session token 控制（随机 48 位 hex，30 天过期）
 * - 数据库访问走 CloudBase PostgreSQL 的 RPC 桥接函数（zichi_exec），仅在服务端
 *   用环境变量 TCB_API_KEY（API Key）调用，不经过前端
 * - 密码使用 scrypt + 每用户随机盐哈希存储，不存明文、不写日志
 */
const crypto = require('crypto');
const https = require('https');

const API_BASE = process.env.ZICHI_API_BASE || 'https://zichi-d6g4hl1uo44213fbe.api.tcloudbasegateway.com';
const API_KEY = process.env.TCB_API_KEY || '';

const CODE_CHARS = 'ABCDEFGHJKLMNPQRSTUVWXYZ23456789';
const TOKEN_TTL = 30 * 24 * 3600 * 1000;
const LOCK_MS = 10 * 60 * 1000;
const MAX_FAIL = 5;
const USERNAME_RE = /^[A-Za-z0-9_\u4e00-\u9fa5]{2,16}$/;
const PASSWORD_RE = /^(?=.*[A-Za-z])(?=.*\d)[\x21-\x7E]{6,64}$/;

const CORS = {
  'Access-Control-Allow-Origin': '*',
  'Access-Control-Allow-Methods': 'POST, OPTIONS',
  'Access-Control-Allow-Headers': 'Content-Type',
  'Access-Control-Max-Age': '86400',
  'Content-Type': 'application/json; charset=utf-8'
};

const SCHEMA_SQL = [
  `CREATE TABLE IF NOT EXISTS users (
    uid TEXT PRIMARY KEY,
    username TEXT NOT NULL,
    username_lower TEXT NOT NULL UNIQUE,
    salt TEXT NOT NULL,
    pass_hash TEXT NOT NULL,
    nickname TEXT NOT NULL,
    avatar JSONB,
    invite_code TEXT NOT NULL UNIQUE,
    show_status BOOLEAN NOT NULL DEFAULT TRUE,
    show_streak BOOLEAN NOT NULL DEFAULT TRUE,
    show_history BOOLEAN NOT NULL DEFAULT TRUE,
    allow_add BOOLEAN NOT NULL DEFAULT TRUE,
    on_call BOOLEAN NOT NULL DEFAULT FALSE,
    streak INTEGER NOT NULL DEFAULT 0,
    last_checkin_date TEXT NOT NULL DEFAULT '',
    fail_count INTEGER NOT NULL DEFAULT 0,
    lock_until BIGINT NOT NULL DEFAULT 0,
    created_at BIGINT NOT NULL,
    last_seen_at BIGINT NOT NULL
  )`,
  `CREATE TABLE IF NOT EXISTS sessions (
    token TEXT PRIMARY KEY,
    uid TEXT NOT NULL,
    expires_at BIGINT NOT NULL,
    created_at BIGINT NOT NULL
  )`,
  `CREATE TABLE IF NOT EXISTS checkins (
    uid TEXT NOT NULL,
    date TEXT NOT NULL,
    r TEXT NOT NULL,
    trigger TEXT,
    updated_at BIGINT NOT NULL,
    PRIMARY KEY (uid, date)
  )`,
  `CREATE TABLE IF NOT EXISTS friend_requests (
    id TEXT PRIMARY KEY,
    from_uid TEXT NOT NULL,
    to_uid TEXT NOT NULL,
    status TEXT NOT NULL DEFAULT 'pending',
    created_at BIGINT NOT NULL,
    handled_at BIGINT
  )`,
  `CREATE TABLE IF NOT EXISTS friendships (
    uid TEXT NOT NULL,
    friend_uid TEXT NOT NULL,
    created_at BIGINT NOT NULL,
    PRIMARY KEY (uid, friend_uid)
  )`,
  `CREATE TABLE IF NOT EXISTS friend_cheers (
    id TEXT PRIMARY KEY,
    from_uid TEXT NOT NULL,
    to_uid TEXT NOT NULL,
    message TEXT NOT NULL,
    created_at BIGINT NOT NULL,
    read_at BIGINT
  )`,
  `ALTER TABLE users ADD COLUMN IF NOT EXISTS show_history BOOLEAN NOT NULL DEFAULT TRUE`,
  `CREATE INDEX IF NOT EXISTS idx_users_invite ON users(invite_code)`,
  `CREATE INDEX IF NOT EXISTS idx_sessions_uid ON sessions(uid)`,
  `CREATE INDEX IF NOT EXISTS idx_fr_to ON friend_requests(to_uid, status)`,
  `CREATE INDEX IF NOT EXISTS idx_fr_from ON friend_requests(from_uid, status)`,
  `CREATE INDEX IF NOT EXISTS idx_checkins_uid ON checkins(uid)`,
  `CREATE INDEX IF NOT EXISTS idx_cheers_to ON friend_cheers(to_uid, read_at)`,
  `CREATE INDEX IF NOT EXISTS idx_cheers_pair ON friend_cheers(from_uid, to_uid, created_at)`
];

/* ---------------- 基础工具 ---------------- */
function ok(data) { return { ok: true, data: data || {} }; }
function fail(code, error) { return { ok: false, code: code, error: error }; }
function now() { return Date.now(); }
function randHex(n) { return crypto.randomBytes(n).toString('hex'); }
function todayCN() { return new Date(Date.now() + 8 * 3600 * 1000).toISOString().slice(0, 10); }

function hashPw(pw, salt) {
  return crypto.scryptSync(String(pw), salt, 64).toString('hex');
}

function safeEqual(a, b) {
  const ba = Buffer.from(String(a), 'utf8');
  const bb = Buffer.from(String(b), 'utf8');
  if (ba.length !== bb.length) return false;
  try { return crypto.timingSafeEqual(ba, bb); } catch (e) { return false; }
}

function normalizeAvatar(av) {
  if (!av || typeof av !== 'object') return null;
  if (av.type === 'preset' && ['tired', 'normal', 'energy', 'fallen'].indexOf(av.key) >= 0) {
    return { type: 'preset', key: av.key };
  }
  if (av.type === 'image' && typeof av.data === 'string'
      && /^data:image\/(jpeg|jpg|png|webp);base64,/.test(av.data)
      && av.data.length <= 300000) {
    return { type: 'image', data: av.data };
  }
  return null;
}

function rowToUser(row) {
  if (!row) return null;
  return {
    uid: row.uid,
    username: row.username,
    nickname: row.nickname,
    avatar: row.avatar || null,
    inviteCode: row.invite_code,
    privacy: { showStatus: row.show_status !== false, showStreak: row.show_streak !== false, showHistory: row.show_history !== false },
    allowAdd: row.allow_add !== false,
    streak: row.streak || 0,
    lastCheckinDate: row.last_checkin_date || '',
    salt: row.salt,
    passHash: row.pass_hash,
    failCount: row.fail_count || 0,
    lockUntil: Number(row.lock_until) || 0,
    createdAt: Number(row.created_at) || 0
  };
}

function publicProfile(u) {
  return {
    uid: u.uid,
    username: u.username,
    nickname: u.nickname || u.username,
    avatar: u.avatar || null,
    inviteCode: u.inviteCode,
    privacy: { showStatus: u.privacy.showStatus !== false, showStreak: u.privacy.showStreak !== false, showHistory: u.privacy.showHistory !== false },
    streak: u.streak || 0,
    createdAt: u.createdAt || 0
  };
}

function rpcExec(sql, params) {
  return new Promise(function (resolve, reject) {
    const payload = JSON.stringify({ q: sql, p: params || [] });
    const u = new URL(API_BASE + '/v1/rdb/rest/rpc/zichi_exec');
    const req = https.request({
      hostname: u.hostname,
      port: 443,
      path: u.pathname,
      method: 'POST',
      headers: {
        'Authorization': 'Bearer ' + API_KEY,
        'Content-Type': 'application/json',
        'Content-Length': Buffer.byteLength(payload)
      },
      timeout: 8000
    }, function (res) {
      const chunks = [];
      res.on('data', function (c) { chunks.push(c); });
      res.on('end', function () {
        const text = Buffer.concat(chunks).toString('utf8');
        let data;
        try { data = text ? JSON.parse(text) : []; } catch (e) { return reject(new Error('RPC 返回解析失败')); }
        if (res.statusCode >= 200 && res.statusCode < 300 && Array.isArray(data)) {
          return resolve({ rows: data, rowCount: data.length });
        }
        const msg = (data && (data.message || data.code)) || ('HTTP ' + res.statusCode);
        reject(new Error('DB: ' + String(msg).slice(0, 100)));
      });
    });
    req.on('timeout', function () { req.destroy(new Error('DB 请求超时')); });
    req.on('error', function (e) { reject(e); });
    req.write(payload);
    req.end();
  });
}

async function q(text, params) {
  return rpcExec(text, params || []);
}

/* ---------------- 会话 ---------------- */
async function createSession(uid) {
  const token = randHex(24); // 48 hex chars
  const t = now();
  await q('INSERT INTO sessions (token, uid, expires_at, created_at) VALUES ($1,$2,$3,$4)', [token, uid, t + TOKEN_TTL, t]);
  return token;
}

async function authUser(token) {
  if (!token || typeof token !== 'string' || token.length < 32 || token.length > 128) return null;
  const r = await q(
    `SELECT u.*, s.expires_at AS s_expires_at FROM sessions s JOIN users u ON u.uid = s.uid WHERE s.token = $1`,
    [token]
  );
  if (!r.rows.length) return null;
  const row = r.rows[0];
  if (!row.s_expires_at || Number(row.s_expires_at) < now()) {
    await q('DELETE FROM sessions WHERE token = $1', [token]).catch(function () {});
    return null;
  }
  return rowToUser(row);
}

/* ---------------- 初始化 ---------------- */
async function handleInit() {
  const done = [];
  for (const sql of SCHEMA_SQL) {
    await q(sql);
    done.push(sql.split('\n')[0].slice(0, 48));
  }
  return ok({ initialized: true, statements: done.length });
}

/* ---------------- 注册 / 登录 ---------------- */
async function genInviteCode() {
  for (let i = 0; i < 12; i++) {
    let code = '';
    for (let j = 0; j < 6; j++) code += CODE_CHARS[crypto.randomInt(CODE_CHARS.length)];
    const r = await q('SELECT 1 FROM users WHERE invite_code = $1', [code]);
    if (!r.rows.length) return code;
  }
  return 'Z' + randHex(3).toUpperCase().slice(0, 5);
}

async function handleRegister(p) {
  const username = String(p.username || '').trim();
  const lower = username.toLowerCase();
  const password = String(p.password || '');
  const nickname = String(p.nickname || '').trim().slice(0, 12) || username;

  if (!USERNAME_RE.test(username)) return fail('INVALID_USERNAME', '账号需为 2–16 位字母、数字、下划线或中文');
  if (!PASSWORD_RE.test(password)) return fail('INVALID_PASSWORD', '密码需至少 6 位，同时包含字母和数字，可含常见符号（不能有空格）');

  const pre = await q('SELECT 1 FROM users WHERE username_lower = $1', [lower]);
  if (pre.rows.length) return fail('USERNAME_TAKEN', '这个账号名已被注册，换一个或直接登录');

  const uid = 'u_' + randHex(8);
  const salt = randHex(16);
  const passHash = hashPw(password, salt);
  const avatar = normalizeAvatar(p.avatar);
  const t = now();

  for (let attempt = 0; attempt < 4; attempt++) {
    const inviteCode = await genInviteCode();
    try {
      await q(
        `INSERT INTO users (uid, username, username_lower, salt, pass_hash, nickname, avatar, invite_code,
           show_status, show_streak, allow_add, on_call, streak, last_checkin_date, fail_count, lock_until, created_at, last_seen_at)
         VALUES ($1,$2,$3,$4,$5,$6,$7,$8, TRUE, TRUE, TRUE, FALSE, 0, '', 0, 0, $9, $9)`,
        [uid, username, lower, salt, passHash, nickname, avatar ? JSON.stringify(avatar) : null, inviteCode, t]
      );
      const token = await createSession(uid);
      const row = (await q('SELECT * FROM users WHERE uid = $1', [uid])).rows[0];
      return ok({ token: token, profile: publicProfile(rowToUser(row)) });
    } catch (e) {
      if (e && e.code === '23505') {
        const conflict = String(e.constraint || '');
        if (conflict.indexOf('username_lower') >= 0) {
          return fail('USERNAME_TAKEN', '这个账号名已被注册，换一个或直接登录');
        }
        // 好友码碰撞，重试
        continue;
      }
      console.error('register error:', e && e.message);
      return fail('SERVER', '注册失败，请稍后重试');
    }
  }
  return fail('SERVER', '注册失败，请稍后重试');
}

async function handleLogin(p) {
  const username = String(p.username || '').trim();
  const lower = username.toLowerCase();
  const password = String(p.password || '');
  if (!username || !password) return fail('INVALID', '请输入账号和密码');

  const r = await q('SELECT * FROM users WHERE username_lower = $1', [lower]);
  if (!r.rows.length) return fail('NO_ACCOUNT', '没有找到这个账号，可以先注册');
  const u = rowToUser(r.rows[0]);
  const t = now();

  if (u.lockUntil && u.lockUntil > t) {
    const mins = Math.ceil((u.lockUntil - t) / 60000);
    return fail('LOCKED', '尝试次数过多，请 ' + mins + ' 分钟后再试');
  }

  const hash = hashPw(password, u.salt || '');
  if (!safeEqual(hash, u.passHash)) {
    const fails = (u.failCount || 0) + 1;
    if (fails >= MAX_FAIL) {
      await q('UPDATE users SET fail_count = 0, lock_until = $1 WHERE uid = $2', [t + LOCK_MS, u.uid]);
      return fail('BAD_PASSWORD', '密码错误次数过多，已锁定 10 分钟');
    }
    await q('UPDATE users SET fail_count = $1 WHERE uid = $2', [fails, u.uid]);
    return fail('BAD_PASSWORD', '密码不对，再试一次');
  }

  await q('UPDATE users SET fail_count = 0, lock_until = 0, last_seen_at = $1 WHERE uid = $2', [t, u.uid]);
  const token = await createSession(u.uid);
  return ok({ token: token, profile: publicProfile(u) });
}

async function handleLogout(p) {
  const token = String(p.token || '');
  if (token && token.length >= 32) await q('DELETE FROM sessions WHERE token = $1', [token]).catch(function () {});
  return ok({});
}

/* ---------------- 资料 ---------------- */
async function handleUserUpdate(u, p) {
  const patch = p && p.patch && typeof p.patch === 'object' ? p.patch : {};
  const sets = [];
  const vals = [];
  function add(col, val) { vals.push(val); sets.push(col + ' = $' + vals.length); }

  if (typeof patch.nickname === 'string') {
    const n = patch.nickname.trim().slice(0, 12);
    if (!n) return fail('INVALID', '昵称不能为空');
    add('nickname', n);
  }
  if (Object.prototype.hasOwnProperty.call(patch, 'avatar')) {
    const av = normalizeAvatar(patch.avatar);
    if (patch.avatar && !av) return fail('INVALID_AVATAR', '头像格式不支持或图片过大');
    add('avatar', av ? JSON.stringify(av) : null);
  }
  if (patch.privacy && typeof patch.privacy === 'object') {
    add('show_status', patch.privacy.showStatus !== false);
    add('show_streak', patch.privacy.showStreak !== false);
    add('show_history', patch.privacy.showHistory !== false);
  }
  add('last_seen_at', now());
  if (sets.length <= 1) return fail('EMPTY', '没有可更新的内容');

  vals.push(u.uid);
  await q('UPDATE users SET ' + sets.join(', ') + ' WHERE uid = $' + vals.length, vals);
  const row = (await q('SELECT * FROM users WHERE uid = $1', [u.uid])).rows[0];
  return ok({ profile: publicProfile(rowToUser(row)) });
}

/* ---------------- 打卡同步 ---------------- */
function computeStreak(map) {
  const t = todayCN();
  let streak = 0;
  const dt = new Date(t + 'T00:00:00Z');
  if (!map[t]) dt.setUTCDate(dt.getUTCDate() - 1);
  for (let i = 0; i < 3700; i++) {
    const k = dt.toISOString().slice(0, 10);
    const rec = map[k];
    if (rec && rec.r === 'good') {
      streak++;
      dt.setUTCDate(dt.getUTCDate() - 1);
    } else break;
  }
  return streak;
}

async function handleCheckinSync(u, p) {
  const incoming = Array.isArray(p.records) ? p.records : [];
  if (incoming.length > 800) return fail('TOO_MANY', '记录数量超出上限');

  const res = await q('SELECT date, r, trigger, updated_at FROM checkins WHERE uid = $1', [u.uid]);
  const map = {};
  res.rows.forEach(function (d) {
    if (d.date && (d.r === 'good' || d.r === 'bad')) {
      map[d.date] = { r: d.r, trigger: d.trigger || null, updatedAt: Number(d.updated_at) || 0 };
    }
  });

  const t = now();
  for (const rec of incoming) {
    if (!rec || typeof rec !== 'object') continue;
    const date = String(rec.date || '');
    const r = rec.r === 'good' || rec.r === 'bad' ? rec.r : null;
    if (!/^\d{4}-\d{2}-\d{2}$/.test(date) || !r) continue;
    const updatedAt = Number(rec.updatedAt) || t;
    const trigger = typeof rec.trigger === 'string' ? rec.trigger.slice(0, 20) : null;
    const cur = map[date];
    if (!cur || updatedAt > (cur.updatedAt || 0)) {
      map[date] = { r: r, trigger: trigger, updatedAt: updatedAt };
      await q(
        `INSERT INTO checkins (uid, date, r, trigger, updated_at) VALUES ($1,$2,$3,$4,$5)
         ON CONFLICT (uid, date) DO UPDATE SET r = EXCLUDED.r, trigger = EXCLUDED.trigger, updated_at = EXCLUDED.updated_at
         WHERE EXCLUDED.updated_at > checkins.updated_at`,
        [u.uid, date, r, trigger, updatedAt]
      );
    }
  }

  const streak = computeStreak(map);
  const lastCheckinDate = Object.keys(map).sort().pop() || '';
  await q('UPDATE users SET streak = $1, last_checkin_date = $2, last_seen_at = $3 WHERE uid = $4',
    [streak, lastCheckinDate, t, u.uid]);

  return ok({ records: map, streak: streak, profile: publicProfile(Object.assign({}, u, { streak: streak })) });
}

async function handleCheckinClear(u) {
  await q('DELETE FROM checkins WHERE uid = $1', [u.uid]);
  await q('UPDATE users SET streak = 0, last_checkin_date = $1 WHERE uid = $2', ['', u.uid]);
  return ok({ records: {}, streak: 0 });
}

/* ---------------- 好友 ---------------- */
function recentDates(n) {
  const out = [];
  const dt = new Date(todayCN() + 'T00:00:00Z');
  for (let i = n - 1; i >= 0; i--) {
    const d = new Date(dt.getTime());
    d.setUTCDate(d.getUTCDate() - i);
    out.push(d.toISOString().slice(0, 10));
  }
  return out;
}

function buildFriendCard(fu, ck, dayMap, weekDates, cheeredToday) {
  const showStatus = fu.privacy.showStatus !== false;
  const showStreak = fu.privacy.showStreak !== false;
  const showHistory = fu.privacy.showHistory !== false;
  const streak = fu.streak || 0;
  const rec = ck && (ck.r === 'good' || ck.r === 'bad') ? ck : null;
  let tone = 'neutral', text = '今日还没打卡', mascot = 'normal';

  if (!showStatus) {
    tone = 'muted'; text = '对方未公开今日状态'; mascot = 'normal';
  } else if (rec && rec.r === 'good') {
    tone = 'good'; text = '今日已守住'; mascot = 'energy';
  } else if (rec && rec.r === 'bad') {
    tone = 'bad'; text = '今天状态不好，多给他一点空间'; mascot = 'fallen';
  } else {
    mascot = streak < 3 ? 'tired' : (streak <= 20 ? 'normal' : 'energy');
  }

  let line = text;
  if (showStreak && showStatus) line = '已连续 ' + streak + ' 天 · ' + text;
  else if (showStreak) line = '已连续 ' + streak + ' 天';

  let history = null;
  if (showHistory) {
    const today = todayCN();
    history = weekDates.map(function (d) {
      if (d === today && !showStatus) return { date: d, r: null, hidden: true };
      const r = dayMap && dayMap[d];
      return { date: d, r: (r === 'good' || r === 'bad') ? r : null };
    });
  }

  return {
    uid: fu.uid,
    name: fu.nickname || fu.username,
    avatar: fu.avatar || null,
    tone: tone,
    text: line,
    mascot: mascot,
    streak: showStreak ? streak : null,
    history: history,
    showHistory: showHistory,
    cheeredToday: Number(cheeredToday) || 0
  };
}

async function handleFriendList(u) {
  const fr = await q(
    `SELECT u.* FROM friendships f JOIN users u ON u.uid = f.friend_uid WHERE f.uid = $1 ORDER BY f.created_at ASC`,
    [u.uid]
  );
  const friendRows = fr.rows.map(rowToUser);
  const fids = friendRows.map(function (x) { return x.uid; });
  const weekDates = recentDates(7);
  const startDate = weekDates[0], today = weekDates[weekDates.length - 1];
  const ckMap = {}, dayMaps = {}, cheerMap = {};
  if (fids.length) {
    const ph = fids.map(function (_, i) { return '$' + (i + 1); }).join(',');
    const cr = await q('SELECT uid, date, r FROM checkins WHERE uid IN (' + ph + ') AND date >= $' + (fids.length + 1) + ' AND date <= $' + (fids.length + 2), fids.concat([startDate, today]));
    cr.rows.forEach(function (c) {
      if (c.r !== 'good' && c.r !== 'bad') return;
      if (!dayMaps[c.uid]) dayMaps[c.uid] = {};
      dayMaps[c.uid][c.date] = c.r;
      if (c.date === today) ckMap[c.uid] = c;
    });
    const cheerStart = Date.parse(today + 'T00:00:00+08:00');
    const chest = await q(
      'SELECT to_uid, COUNT(*) AS c FROM friend_cheers WHERE from_uid = $1 AND created_at >= $2 GROUP BY to_uid',
      [u.uid, cheerStart]
    );
    chest.rows.forEach(function (r) { cheerMap[r.to_uid] = Number(r.c) || 0; });
  }
  const friends = friendRows.map(function (fu) { return buildFriendCard(fu, ckMap[fu.uid], dayMaps[fu.uid], weekDates, cheerMap[fu.uid]); });

  const inRes = await q(
    `SELECT r.id, r.from_uid, r.created_at, u.nickname, u.username, u.invite_code, u.avatar
     FROM friend_requests r JOIN users u ON u.uid = r.from_uid
     WHERE r.to_uid = $1 AND r.status = 'pending' ORDER BY r.created_at DESC LIMIT 50`,
    [u.uid]
  );
  const incoming = inRes.rows.map(function (r) {
    return {
      id: r.id,
      fromUid: r.from_uid,
      name: r.nickname || r.username,
      inviteCode: r.invite_code,
      avatar: r.avatar || null,
      createdAt: Number(r.created_at) || 0
    };
  });

  const outRes = await q(
    `SELECT r.id, r.to_uid, r.created_at, u.nickname, u.username, u.invite_code
     FROM friend_requests r JOIN users u ON u.uid = r.to_uid
     WHERE r.from_uid = $1 AND r.status = 'pending' ORDER BY r.created_at DESC LIMIT 50`,
    [u.uid]
  );
  const outgoing = outRes.rows.map(function (r) {
    return { id: r.id, toUid: r.to_uid, name: r.nickname || r.username, inviteCode: r.invite_code, createdAt: Number(r.created_at) || 0 };
  });

  return ok({ friends: friends, incoming: incoming, outgoing: outgoing });
}

async function handleFriendSend(u, p) {
  const code = String(p.inviteCode || '').trim().toUpperCase();
  if (!/^[A-Z0-9]{6}$/.test(code)) return fail('INVALID_CODE', '好友码是 6 位字母数字');
  if (code === String(u.inviteCode || '').toUpperCase()) return fail('SELF', '这是你自己的好友码');

  const r = await q('SELECT * FROM users WHERE invite_code = $1', [code]);
  if (!r.rows.length) return fail('NOT_FOUND', '没找到这个好友码，核对一下再试');
  const target = rowToUser(r.rows[0]);
  if (target.uid === u.uid) return fail('SELF', '这是你自己的好友码');
  if (target.allowAdd === false) return fail('CLOSED', '对方暂时不接收好友申请');

  const already = await q('SELECT 1 FROM friendships WHERE uid = $1 AND friend_uid = $2', [u.uid, target.uid]);
  if (already.rows.length) return fail('ALREADY', '你们已经是好友了');

  const mine = await q(`SELECT 1 FROM friend_requests WHERE from_uid = $1 AND to_uid = $2 AND status = 'pending' LIMIT 1`, [u.uid, target.uid]);
  if (mine.rows.length) return fail('PENDING', '已经发过申请了，等对方同意即可');

  const theirs = await q(`SELECT 1 FROM friend_requests WHERE from_uid = $1 AND to_uid = $2 AND status = 'pending' LIMIT 1`, [target.uid, u.uid]);
  if (theirs.rows.length) return fail('INCOMING', '对方已经向你发出了申请，去「新的申请」里同意即可');

  const id = 'req_' + now().toString(36) + '_' + randHex(4);
  await q(`INSERT INTO friend_requests (id, from_uid, to_uid, status, created_at) VALUES ($1,$2,$3,'pending',$4)`,
    [id, u.uid, target.uid, now()]);
  return ok({ requestId: id, to: { uid: target.uid, name: target.nickname || target.username, inviteCode: target.inviteCode } });
}

async function handleFriendRespond(u, p, accept) {
  const id = String(p.requestId || '');
  if (!id) return fail('INVALID', '缺少申请编号');
  const r = await q('SELECT * FROM friend_requests WHERE id = $1', [id]);
  if (!r.rows.length) return fail('NOT_FOUND', '这条申请不存在或已处理');
  const req = r.rows[0];
  if (req.to_uid !== u.uid || req.status !== 'pending') return fail('NOT_FOUND', '这条申请不存在或已处理');

  const t = now();
  const status = accept ? 'accepted' : 'rejected';
  await q('UPDATE friend_requests SET status = $1, handled_at = $2 WHERE id = $3', [status, t, id]);

  if (accept) {
    await q(
      `INSERT INTO friendships (uid, friend_uid, created_at) VALUES ($1,$2,$3), ($2,$1,$3) ON CONFLICT DO NOTHING`,
      [u.uid, req.from_uid, t]
    );
    // 若对方此前也向我发过申请，一并关闭，避免残留
    await q(
      `UPDATE friend_requests SET status = 'rejected', handled_at = $1
       WHERE from_uid = $2 AND to_uid = $3 AND status = 'pending'`,
      [t, u.uid, req.from_uid]
    ).catch(function () {});
  }
  return ok({ status: status });
}

async function handleFriendRemove(u, p) {
  const friendUid = String(p.friendUid || '');
  if (!friendUid) return fail('INVALID', '缺少好友标识');
  await q('DELETE FROM friendships WHERE (uid = $1 AND friend_uid = $2) OR (uid = $2 AND friend_uid = $1)', [u.uid, friendUid]);
  return ok({});
}

/* ---------------- 好友鼓励与消息 ---------------- */
const CHEER_LIMIT = 2;

async function handleFriendCheer(u, p) {
  const friendUid = String(p.friendUid || '');
  if (!friendUid) return fail('INVALID', '缺少好友标识');
  if (friendUid === u.uid) return fail('INVALID', '不能给自己打气');
  const fr = await q(
    'SELECT u.* FROM friendships f JOIN users u ON u.uid = f.friend_uid WHERE f.uid = $1 AND f.friend_uid = $2',
    [u.uid, friendUid]
  );
  if (!fr.rows.length) return fail('NOT_FRIEND', '对方已不在你的好友列表中');
  const fu = rowToUser(fr.rows[0]);
  const today = todayCN();
  const cheerStart = Date.parse(today + 'T00:00:00+08:00');
  const cntRes = await q(
    'SELECT COUNT(*) AS c FROM friend_cheers WHERE from_uid = $1 AND to_uid = $2 AND created_at >= $3',
    [u.uid, friendUid, cheerStart]
  );
  const count = Number((cntRes.rows[0] && cntRes.rows[0].c) || 0);
  if (count >= CHEER_LIMIT) return fail('CHEER_LIMIT', '今天已经给他打过气了，明天再来');

  let message = '给你打个气，继续守住';
  if (fu.privacy.showStatus !== false) {
    const cr = await q('SELECT r FROM checkins WHERE uid = $1 AND date = $2', [friendUid, today]);
    const rec = cr.rows[0];
    if (rec && rec.r === 'good') message = '稳稳的，继续保持';
    else if (rec && rec.r === 'bad') message = '别自责，明天重新开始';
    else message = '今天还等你';
  }

  const id = 'cheer_' + now().toString(36) + '_' + randHex(4);
  const t = now();
  await q(
    'INSERT INTO friend_cheers (id, from_uid, to_uid, message, created_at, read_at) VALUES ($1,$2,$3,$4,$5,NULL)',
    [id, u.uid, friendUid, message, t]
  );
  return ok({ cheer: { id: id, fromUid: u.uid, toUid: friendUid, message: message, createdAt: t }, cheerLimit: CHEER_LIMIT, cheeredToday: count + 1 });
}

async function handleFriendNotifications(u) {
  const inRes = await q(
    `SELECT r.id, r.from_uid, r.created_at, u.nickname, u.username, u.invite_code, u.avatar
     FROM friend_requests r JOIN users u ON u.uid = r.from_uid
     WHERE r.to_uid = $1 AND r.status = 'pending' ORDER BY r.created_at DESC LIMIT 30`,
    [u.uid]
  );
  const requests = inRes.rows.map(function (r) {
    return {
      id: r.id,
      type: 'request',
      fromUid: r.from_uid,
      name: r.nickname || r.username,
      inviteCode: r.invite_code,
      avatar: r.avatar || null,
      createdAt: Number(r.created_at) || 0,
      unread: true
    };
  });

  const unreadRes = await q(
    `SELECT COUNT(*) AS c FROM friend_cheers c
     WHERE c.to_uid = $1 AND c.read_at IS NULL
       AND EXISTS (SELECT 1 FROM friendships f WHERE f.uid = c.to_uid AND f.friend_uid = c.from_uid)`,
    [u.uid]
  );
  const unreadCheers = Number((unreadRes.rows[0] && unreadRes.rows[0].c) || 0);

  const cheerRes = await q(
    `SELECT c.id, c.from_uid, c.message, c.created_at, c.read_at, u.nickname, u.username, u.avatar
     FROM friend_cheers c JOIN users u ON u.uid = c.from_uid
     WHERE c.to_uid = $1
       AND EXISTS (SELECT 1 FROM friendships f WHERE f.uid = c.to_uid AND f.friend_uid = c.from_uid)
     ORDER BY c.created_at DESC LIMIT 30`,
    [u.uid]
  );
  const cheers = cheerRes.rows.map(function (c) {
    return {
      id: c.id,
      type: 'cheer',
      fromUid: c.from_uid,
      name: c.nickname || c.username,
      avatar: c.avatar || null,
      message: c.message,
      createdAt: Number(c.created_at) || 0,
      unread: c.read_at === null || c.read_at === undefined
    };
  });

  const items = requests.concat(cheers).sort(function (a, b) { return b.createdAt - a.createdAt; }).slice(0, 40);
  return ok({
    unread: requests.length + unreadCheers,
    pendingRequests: requests.length,
    unreadCheers: unreadCheers,
    items: items
  });
}

async function handleFriendMarkRead(u) {
  await q('UPDATE friend_cheers SET read_at = $1 WHERE to_uid = $2 AND read_at IS NULL', [now(), u.uid]);
  return ok({});
}

/* ---------------- 路由 ---------------- */
async function dispatch(body) {
  const action = String(body.action || '');
  const token = body.token || '';

  if (action === 'init') return handleInit();
  if (action === 'auth.register') return handleRegister(body);
  if (action === 'auth.login') return handleLogin(body);
  if (action === 'auth.logout') return handleLogout(body);

  const PROTECTED = ['auth.me', 'user.update', 'checkin.sync', 'checkin.clear', 'friend.list', 'friend.send',
    'friend.accept', 'friend.reject', 'friend.remove', 'friend.cheer', 'friend.notifications', 'friend.markRead'];
  if (PROTECTED.indexOf(action) < 0) return fail('UNKNOWN_ACTION', '未知操作');

  const u = await authUser(token);
  if (!u) return fail('UNAUTHORIZED', '登录已过期，请重新登录');

  if (action === 'auth.me') return ok({ profile: publicProfile(u) });
  if (action === 'user.update') return handleUserUpdate(u, body);
  if (action === 'checkin.sync') return handleCheckinSync(u, body);
  if (action === 'checkin.clear') return handleCheckinClear(u);
  if (action === 'friend.list') return handleFriendList(u);
  if (action === 'friend.send') return handleFriendSend(u, body);
  if (action === 'friend.accept') return handleFriendRespond(u, body, true);
  if (action === 'friend.reject') return handleFriendRespond(u, body, false);
  if (action === 'friend.remove') return handleFriendRemove(u, body);
  if (action === 'friend.cheer') return handleFriendCheer(u, body);
  if (action === 'friend.notifications') return handleFriendNotifications(u);
  if (action === 'friend.markRead') return handleFriendMarkRead(u);
  return fail('UNKNOWN_ACTION', '未知操作');
}

exports.main = async function (event) {
  if (event && (event.httpMethod === 'OPTIONS' ||
      (event.requestContext && event.requestContext.http && event.requestContext.http.method === 'OPTIONS'))) {
    return { statusCode: 204, headers: CORS, body: '' };
  }

  let body = {};
  try {
    if (event && typeof event === 'object' && event.body !== undefined) {
      let raw = event.body;
      if (event.isBase64Encoded) raw = Buffer.from(String(raw), 'base64').toString('utf8');
      body = typeof raw === 'string' ? JSON.parse(raw || '{}') : (raw || {});
    } else if (event && typeof event === 'object') {
      body = event;
    }
  } catch (e) {
    return { statusCode: 200, headers: CORS, body: JSON.stringify(fail('BAD_JSON', '请求格式错误')) };
  }

  let result;
  try {
    result = await dispatch(body);
  } catch (e) {
    console.error('dispatch error:', body && body.action, e && e.message, e && e.stack);
    result = fail('SERVER', '服务开小差了，请稍后重试：' + (e && e.message ? String(e.message).slice(0, 120) : ''));
  }
  return { statusCode: 200, headers: CORS, body: JSON.stringify(result) };
};