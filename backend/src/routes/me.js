const router = require('express').Router();
const db = require('../db');
const { requireAuth } = require('../auth');
const catalog = require('./catalog');

router.use(requireAuth);
const CARD = `a.id, a.title_ar, a.title_en, a.title_jp, a.poster_url, a.year, a.status, a.total_episodes, a.rating`;

for (const t of ['favorites', 'watchlist']) {
  router.get(`/${t}`, async (req, res) => {
    res.json((await db.query(
      `SELECT ${CARD} FROM ${t} x JOIN anime a ON a.id=x.anime_id WHERE x.user_id=$1 ORDER BY x.created_at DESC`, [req.user.id])).rows);
  });
  router.put(`/${t}/:animeId`, async (req, res) => {
    await db.query(`INSERT INTO ${t} (user_id, anime_id) VALUES ($1,$2) ON CONFLICT DO NOTHING`, [req.user.id, +req.params.animeId]);
    res.json({ ok: true });
  });
  router.delete(`/${t}/:animeId`, async (req, res) => {
    await db.query(`DELETE FROM ${t} WHERE user_id=$1 AND anime_id=$2`, [req.user.id, +req.params.animeId]);
    res.json({ ok: true });
  });
}

// Sync progress: client sends batches so offline progress merges (latest updated_at wins).
router.put('/progress', async (req, res) => {
  const items = Array.isArray(req.body) ? req.body : [req.body];
  for (const it of items) {
    const { episode_id, position_sec, duration_sec, updated_at } = it || {};
    if (!episode_id) continue;
    const completed = duration_sec > 0 && position_sec / duration_sec > 0.92;
    await db.query(
      `INSERT INTO watch_progress (user_id, episode_id, position_sec, duration_sec, completed, updated_at)
       VALUES ($1,$2,$3,$4,$5,COALESCE($6::timestamptz, now()))
       ON CONFLICT (user_id, episode_id) DO UPDATE SET position_sec=EXCLUDED.position_sec,
         duration_sec=EXCLUDED.duration_sec, completed=EXCLUDED.completed, updated_at=EXCLUDED.updated_at
       WHERE watch_progress.updated_at <= EXCLUDED.updated_at`,
      [req.user.id, episode_id, position_sec | 0, duration_sec | 0, completed, updated_at || null]);
  }
  res.json({ ok: true });
});

router.get('/history', async (req, res) => {
  res.json((await db.query(
    `SELECT p.episode_id, p.position_sec, p.duration_sec, p.completed, p.updated_at,
            e.number, e.season_number, e.thumbnail_url, ${CARD}
     FROM watch_progress p JOIN episodes e ON e.id=p.episode_id JOIN anime a ON a.id=e.anime_id
     WHERE p.user_id=$1 ORDER BY p.updated_at DESC LIMIT 100`, [req.user.id])).rows);
});

router.get('/continue', async (req, res) => {
  res.json((await db.query(
    `SELECT DISTINCT ON (e.anime_id) p.episode_id, p.position_sec, p.duration_sec, e.number, e.thumbnail_url, ${CARD}
     FROM watch_progress p JOIN episodes e ON e.id=p.episode_id JOIN anime a ON a.id=e.anime_id
     WHERE p.user_id=$1 AND NOT p.completed ORDER BY e.anime_id, p.updated_at DESC`, [req.user.id])).rows);
});

router.put('/rating/:animeId', async (req, res) => {
  const score = +req.body?.score;
  if (!(score >= 1 && score <= 10)) return res.status(400).json({ error: 'invalid_score' });
  const id = +req.params.animeId;
  await db.query(
    `INSERT INTO ratings (user_id, anime_id, score) VALUES ($1,$2,$3)
     ON CONFLICT (user_id, anime_id) DO UPDATE SET score=$3`, [req.user.id, id, score]);
  await db.query(
    `UPDATE anime SET rating=(SELECT ROUND(AVG(score)::numeric,1) FROM ratings WHERE anime_id=$1),
       rating_count=(SELECT COUNT(*) FROM ratings WHERE anime_id=$1) WHERE id=$1`, [id]);
  res.json({ ok: true });
});

router.post('/comments', async (req, res) => {
  const { anime_id, episode_id, body } = req.body || {};
  if (!body || body.length > 1000 || !(anime_id || episode_id)) return res.status(400).json({ error: 'invalid_input' });
  const { rows } = await db.query(
    `INSERT INTO comments (user_id, anime_id, episode_id, body) VALUES ($1,$2,$3,$4) RETURNING id, body, created_at`,
    [req.user.id, anime_id || null, episode_id || null, body.trim()]);
  res.status(201).json(rows[0]);
});

router.post('/reports', async (req, res) => {
  const { comment_id, episode_id, reason } = req.body || {};
  if (!reason || !(comment_id || episode_id)) return res.status(400).json({ error: 'invalid_input' });
  await db.query('INSERT INTO reports (user_id, comment_id, episode_id, reason) VALUES ($1,$2,$3,$4)',
    [req.user.id, comment_id || null, episode_id || null, reason]);
  res.status(201).json({ ok: true });
});

router.get('/stats', async (req, res) => {
  const { rows } = await db.query(
    `SELECT COUNT(*) FILTER (WHERE completed) AS episodes_completed,
            COALESCE(SUM(position_sec),0)/3600.0 AS hours_watched,
            COUNT(DISTINCT e.anime_id) AS anime_started
     FROM watch_progress p JOIN episodes e ON e.id=p.episode_id WHERE p.user_id=$1`, [req.user.id]);
  const fav = await db.query('SELECT COUNT(*) FROM favorites WHERE user_id=$1', [req.user.id]);
  res.json({ ...rows[0], hours_watched: +(+rows[0].hours_watched).toFixed(1), favorites: +fav.rows[0].count });
});

router.get('/recommendations', async (req, res) => res.json(await catalog.recommend(req.user.id, 30)));

router.get('/notifications', async (req, res) => {
  const since = parseInt(req.query.since_id, 10) || 0;
  res.json((await db.query(
    `SELECT id, title, body, anime_id, created_at FROM notifications
     WHERE (user_id IS NULL OR user_id=$1) AND id > $2 ORDER BY id DESC LIMIT 50`, [req.user.id, since])).rows);
});

// Friends
router.post('/friends/:username', async (req, res) => {
  const f = await db.query('SELECT id FROM users WHERE username=$1', [req.params.username]);
  if (!f.rows[0] || f.rows[0].id === req.user.id) return res.status(404).json({ error: 'not_found' });
  await db.query('INSERT INTO friends (user_id, friend_id) VALUES ($1,$2) ON CONFLICT DO NOTHING', [req.user.id, f.rows[0].id]);
  res.status(201).json({ ok: true });
});
router.post('/friends/:username/accept', async (req, res) => {
  const f = await db.query('SELECT id FROM users WHERE username=$1', [req.params.username]);
  if (!f.rows[0]) return res.status(404).json({ error: 'not_found' });
  await db.query("UPDATE friends SET status='accepted' WHERE user_id=$1 AND friend_id=$2", [f.rows[0].id, req.user.id]);
  res.json({ ok: true });
});
router.get('/friends/activity', async (req, res) => {
  res.json((await db.query(
    `SELECT u.username, a.id AS anime_id, a.title_ar, a.title_en, a.poster_url, e.number, p.updated_at
     FROM friends f JOIN users u ON u.id = CASE WHEN f.user_id=$1 THEN f.friend_id ELSE f.user_id END
     JOIN watch_progress p ON p.user_id=u.id JOIN episodes e ON e.id=p.episode_id JOIN anime a ON a.id=e.anime_id
     WHERE f.status='accepted' AND (f.user_id=$1 OR f.friend_id=$1)
     ORDER BY p.updated_at DESC LIMIT 50`, [req.user.id])).rows);
});

router.get('/friends', async (req, res) => {
  res.json((await db.query(
    `SELECT u.username, f.status, (f.friend_id = $1) AS incoming
     FROM friends f JOIN users u ON u.id = CASE WHEN f.user_id=$1 THEN f.friend_id ELSE f.user_id END
     WHERE f.user_id=$1 OR f.friend_id=$1 ORDER BY f.created_at DESC`, [req.user.id])).rows);
});

module.exports = router;
