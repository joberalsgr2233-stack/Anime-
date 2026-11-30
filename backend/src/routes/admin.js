const router = require('express').Router();
const db = require('../db');
const { requireAdmin } = require('../auth');
const cache = require('../cache');
const importer = require('../importer');
router.use(requireAdmin);
router.use((req, res, next) => {
  if (req.method !== 'GET') res.on('finish', () => cache.clear());
  next();
});

const ANIME_COLS = ['title_ar','title_en','title_jp','synopsis_ar','synopsis_en','poster_url','banner_url','year','season','status','total_episodes','featured','airing_weekday','airing_time','external_ref'];
const EP_COLS = ['anime_id','season_number','number','title','thumbnail_url','duration_sec','published_at'];
const SRC_COLS = ['episode_id','quality','url','kind','priority','downloadable','license_note','active'];

function pick(body, cols) { const o = {}; for (const c of cols) if (body[c] !== undefined) o[c] = body[c]; return o; }
async function insert(table, data) {
  const k = Object.keys(data);
  const { rows } = await db.query(`INSERT INTO ${table} (${k.join(',')}) VALUES (${k.map((_, i) => '$' + (i + 1)).join(',')}) RETURNING *`, Object.values(data));
  return rows[0];
}
async function update(table, id, data) {
  const k = Object.keys(data);
  if (!k.length) return null;
  const { rows } = await db.query(`UPDATE ${table} SET ${k.map((c, i) => `${c}=$${i + 1}`).join(',')} WHERE id=$${k.length + 1} RETURNING *`, [...Object.values(data), id]);
  return rows[0];
}

// Anime
router.get('/anime', async (_req, res) => res.json((await db.query('SELECT * FROM anime ORDER BY id DESC LIMIT 500')).rows));
router.post('/anime', async (req, res) => {
  const a = await insert('anime', pick(req.body, ANIME_COLS));
  if (Array.isArray(req.body.genres))
    for (const slug of req.body.genres)
      await db.query('INSERT INTO anime_genres SELECT $1, id FROM genres WHERE slug=$2 ON CONFLICT DO NOTHING', [a.id, slug]);
  res.status(201).json(a);
});
router.put('/anime/:id', async (req, res) => {
  const id = +req.params.id;
  const a = await update('anime', id, pick(req.body, ANIME_COLS));
  if (Array.isArray(req.body.genres)) {
    await db.query('DELETE FROM anime_genres WHERE anime_id=$1', [id]);
    for (const slug of req.body.genres)
      await db.query('INSERT INTO anime_genres SELECT $1, id FROM genres WHERE slug=$2 ON CONFLICT DO NOTHING', [id, slug]);
  }
  res.json(a);
});
router.delete('/anime/:id', async (req, res) => { await db.query('DELETE FROM anime WHERE id=$1', [+req.params.id]); res.json({ ok: true }); });

// Episodes + licensed sources
router.post('/episodes', async (req, res) => {
  const ep = await insert('episodes', pick(req.body, EP_COLS));
  const a = (await db.query('SELECT title_ar, title_en FROM anime WHERE id=$1', [ep.anime_id])).rows[0];
  const name = (a && (a.title_ar || a.title_en)) || '';
  // targeted: only users who favorited or saved this anime
  await db.query(
    `INSERT INTO notifications (title, body, anime_id, user_id)
     SELECT 'حلقة جديدة · New episode', $2, $1, t.uid FROM (
       SELECT user_id AS uid FROM favorites WHERE anime_id=$1
       UNION SELECT user_id FROM watchlist WHERE anime_id=$1) t`,
    [ep.anime_id, `${name} · EP ${ep.number}`]);
  res.status(201).json(ep);
});
router.put('/episodes/:id', async (req, res) => res.json(await update('episodes', +req.params.id, pick(req.body, EP_COLS))));
router.delete('/episodes/:id', async (req, res) => { await db.query('DELETE FROM episodes WHERE id=$1', [+req.params.id]); res.json({ ok: true }); });
router.get('/episodes/:id/sources', async (req, res) => res.json((await db.query('SELECT * FROM video_sources WHERE episode_id=$1 ORDER BY priority DESC', [+req.params.id])).rows));
router.post('/sources', async (req, res) => {
  if (!req.body.license_note) return res.status(400).json({ error: 'license_note_required' });
  res.status(201).json(await insert('video_sources', pick(req.body, SRC_COLS)));
});
router.put('/sources/:id', async (req, res) => res.json(await update('video_sources', +req.params.id, pick(req.body, SRC_COLS))));
router.delete('/sources/:id', async (req, res) => { await db.query('DELETE FROM video_sources WHERE id=$1', [+req.params.id]); res.json({ ok: true }); });
router.post('/subtitles', async (req, res) => res.status(201).json(await insert('subtitles', pick(req.body, ['episode_id','lang','label','url']))));

router.get('/anime/:id/episodes', async (req, res) => res.json((await db.query(
  'SELECT * FROM episodes WHERE anime_id=$1 ORDER BY season_number, number', [+req.params.id])).rows));
router.get('/episodes/:id/subtitles', async (req, res) => res.json((await db.query('SELECT * FROM subtitles WHERE episode_id=$1', [+req.params.id])).rows));
router.delete('/subtitles/:id', async (req, res) => { await db.query('DELETE FROM subtitles WHERE id=$1', [+req.params.id]); res.json({ ok: true }); });

// ---- Bulk linking of LICENSED sources: one URL template for every episode of a title
// placeholders: {episode} {episode2} (zero-padded) {season} {anime_id} {episode_id}
const fill = (tpl, ep) => tpl
  .replace(/\{episode2\}/g, String(ep.number).padStart(2, '0'))
  .replace(/\{episode\}/g, ep.number)
  .replace(/\{season\}/g, ep.season_number)
  .replace(/\{anime_id\}/g, ep.anime_id)
  .replace(/\{episode_id\}/g, ep.id);
async function episodesFor(animeId, season) {
  return (await db.query(
    'SELECT id, anime_id, season_number, number FROM episodes WHERE anime_id=$1 AND ($2::int IS NULL OR season_number=$2) ORDER BY season_number, number',
    [animeId, season ?? null])).rows;
}
router.post('/sources/bulk', async (req, res) => {
  const { anime_id, url_template, quality, kind = 'hls', priority = 0, downloadable = false, license_note, season_number } = req.body || {};
  if (!anime_id || !url_template || !quality) return res.status(400).json({ error: 'missing_fields' });
  if (!license_note) return res.status(400).json({ error: 'license_note_required' });
  if (!/^https?:\/\//i.test(url_template)) return res.status(400).json({ error: 'url_must_be_http' });
  if (!['hls', 'dash', 'mp4'].includes(kind)) return res.status(400).json({ error: 'invalid_kind' });
  const eps = await episodesFor(anime_id, season_number);
  const r = await db.query(
    `INSERT INTO video_sources (episode_id, quality, url, kind, priority, downloadable, license_note)
     SELECT x.id, $3, x.url, $4, $5, $6, $7 FROM unnest($1::int[], $2::text[]) AS x(id, url)
     WHERE NOT EXISTS (SELECT 1 FROM video_sources v WHERE v.episode_id = x.id AND v.quality = $3)`,
    [eps.map((e) => e.id), eps.map((e) => fill(url_template, e)), quality, kind, priority, !!downloadable, license_note]);
  res.json({ episodes: eps.length, added: r.rowCount });
});
router.post('/subtitles/bulk', async (req, res) => {
  const { anime_id, url_template, lang, label, season_number } = req.body || {};
  if (!anime_id || !url_template || !lang) return res.status(400).json({ error: 'missing_fields' });
  if (!/^https?:\/\//i.test(url_template)) return res.status(400).json({ error: 'url_must_be_http' });
  const eps = await episodesFor(anime_id, season_number);
  const r = await db.query(
    `INSERT INTO subtitles (episode_id, lang, label, url)
     SELECT x.id, $3, $4, x.url FROM unnest($1::int[], $2::text[]) AS x(id, url)
     WHERE NOT EXISTS (SELECT 1 FROM subtitles s WHERE s.episode_id = x.id AND s.lang = $3)`,
    [eps.map((e) => e.id), eps.map((e) => fill(url_template, e)), lang, label || lang]);
  res.json({ episodes: eps.length, added: r.rowCount });
});

// ---- Metadata import job (Jikan): seasons + episodes + characters
router.post('/import', (req, res) => {
  try { res.json(importer.start(req.body || {})); }
  catch (e) { res.status(e.message === 'import_already_running' ? 409 : 400).json({ error: e.message }); }
});
router.get('/import/status', (_req, res) => res.json(importer.status()));

// Genres
router.post('/genres', async (req, res) => res.status(201).json(await insert('genres', pick(req.body, ['slug','name_ar','name_en']))));
router.delete('/genres/:id', async (req, res) => { await db.query('DELETE FROM genres WHERE id=$1', [+req.params.id]); res.json({ ok: true }); });

// Users
router.get('/users', async (_req, res) => res.json((await db.query('SELECT id,email,username,role,banned,created_at FROM users ORDER BY id DESC LIMIT 500')).rows));
router.delete('/users/:id', async (req, res) => {
  const r = await db.query("DELETE FROM users WHERE id=$1 AND role<>'admin'", [+req.params.id]);
  res.json({ deleted: r.rowCount });
});
router.put('/users/:id/ban', async (req, res) => {
  await db.query('UPDATE users SET banned=$2 WHERE id=$1 AND role<>\'admin\'', [+req.params.id, !!req.body.banned]);
  res.json({ ok: true });
});

// Moderation
router.get('/comments', async (_req, res) => res.json((await db.query(
  `SELECT c.*, u.username FROM comments c JOIN users u ON u.id=c.user_id ORDER BY c.created_at DESC LIMIT 200`)).rows));
router.put('/comments/:id/hide', async (req, res) => { await db.query('UPDATE comments SET hidden=$2 WHERE id=$1', [+req.params.id, !!req.body.hidden]); res.json({ ok: true }); });
router.get('/reports', async (_req, res) => res.json((await db.query(
  `SELECT r.*, c.body AS comment_body FROM reports r LEFT JOIN comments c ON c.id=r.comment_id WHERE NOT r.resolved ORDER BY r.created_at DESC`)).rows));
router.put('/reports/:id/resolve', async (req, res) => { await db.query('UPDATE reports SET resolved=TRUE WHERE id=$1', [+req.params.id]); res.json({ ok: true }); });

// News + notifications
router.post('/news', async (req, res) => res.status(201).json(await insert('news', pick(req.body, ['title','body','image_url','source_url']))));
router.delete('/news/:id', async (req, res) => { await db.query('DELETE FROM news WHERE id=$1', [+req.params.id]); res.json({ ok: true }); });
router.post('/notifications', async (req, res) => {
  const n = await insert('notifications', pick(req.body, ['title','body','anime_id']));
  const tokens = (await db.query('SELECT token FROM device_tokens')).rows.map((r) => r.token);
  // Push delivery via FCM is wired in phase 5; the notification is already visible in-app via /me/notifications.
  res.status(201).json({ notification: n, device_count: tokens.length });
});

// Ads + stats
router.put('/settings/ads', async (req, res) => {
  await db.query("INSERT INTO app_settings (key,value) VALUES ('ads',$1) ON CONFLICT (key) DO UPDATE SET value=$1", [JSON.stringify(req.body)]);
  res.json({ ok: true });
});
router.get('/stats', async (_req, res) => {
  const one = async (sql) => (await db.query(sql)).rows[0];
  res.json({
    users: (await one('SELECT COUNT(*)::int c FROM users')).c,
    anime: (await one('SELECT COUNT(*)::int c FROM anime')).c,
    episodes: (await one('SELECT COUNT(*)::int c FROM episodes')).c,
    total_views: (await one('SELECT COALESCE(SUM(views),0)::bigint c FROM anime')).c,
    open_reports: (await one('SELECT COUNT(*)::int c FROM reports WHERE NOT resolved')).c,
    top_anime: (await db.query('SELECT id, title_en, title_ar, views FROM anime ORDER BY views DESC LIMIT 10')).rows,
  });
});

module.exports = router;
