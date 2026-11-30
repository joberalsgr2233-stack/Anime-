const router = require('express').Router();
const db = require('../db');
const { optionalAuth } = require('../auth');

// --- view counter buffer: one batched UPDATE every 10s instead of a row-lock per play request
const viewBuffer = new Map();
function bumpViews(id) { viewBuffer.set(id, (viewBuffer.get(id) || 0) + 1); }
setInterval(async () => {
  if (!viewBuffer.size) return;
  const ids = [...viewBuffer.keys()];
  const counts = ids.map((i) => viewBuffer.get(i));
  viewBuffer.clear();
  try {
    await db.query('UPDATE anime a SET views = a.views + v.c FROM unnest($1::int[], $2::int[]) AS v(id, c) WHERE a.id = v.id', [ids, counts]);
  } catch (e) { console.error('views flush failed', e.message); }
}, 10000).unref();

// --- tiny in-memory response cache for public, rarely-changing lists
const cache = require('../cache');
const memo = cache.memo;
const cached = (ttl) => (req, res, next) => {
  const k = req.path; // query strings are ignored so the cache cannot be flooded with unique keys
  const hit = memo.get(k);
  if (hit && Date.now() - hit.at < ttl) return res.json(hit.body);
  const send = res.json.bind(res);
  res.json = (b) => { if (res.statusCode === 200) memo.set(k, { at: Date.now(), body: b }); return send(b); };
  next();
};

const CARD = `a.id, a.title_ar, a.title_en, a.title_jp, a.poster_url, a.banner_url, a.year,
  a.status, a.total_episodes, a.rating, a.views`;
const WITH_GENRES = `COALESCE((SELECT json_agg(json_build_object('slug',g.slug,'name_ar',g.name_ar,'name_en',g.name_en))
  FROM anime_genres ag JOIN genres g ON g.id=ag.genre_id WHERE ag.anime_id=a.id), '[]') AS genres`;

router.get('/genres', cached(60000), async (_req, res) => {
  res.json((await db.query('SELECT * FROM genres ORDER BY name_en')).rows);
});

let homeData = null, homeAt = 0, homePending = null;
async function homeBase() {
  if (homeData && Date.now() - homeAt < 30000) return homeData;
  if (homePending) return homePending;
  homePending = (async () => {
    const q = (sql, p) => db.query(sql, p).then((r) => r.rows);
    const month = new Date().getMonth();
    const season = ['winter','winter','spring','spring','spring','summer','summer','summer','fall','fall','fall','winter'][month];
    const [featured, latest, trending, seasonal, topRated, ongoing, completed] = await Promise.all([
      q(`SELECT ${CARD} FROM anime a WHERE a.featured ORDER BY a.created_at DESC LIMIT 8`),
      q(`SELECT e.id AS episode_id, e.number, e.season_number, e.thumbnail_url, e.published_at,
           ${CARD} FROM episodes e JOIN anime a ON a.id=e.anime_id
         WHERE EXISTS (SELECT 1 FROM video_sources v WHERE v.episode_id=e.id AND v.active)
         ORDER BY e.published_at DESC LIMIT 20`),
      q(`SELECT ${CARD} FROM anime a ORDER BY a.views DESC LIMIT 20`),
      q(`SELECT ${CARD} FROM anime a WHERE a.season=$1 AND a.year=$2 ORDER BY a.rating DESC LIMIT 20`, [season, new Date().getFullYear()]),
      q(`SELECT ${CARD} FROM anime a WHERE a.rating_count>0 ORDER BY a.rating DESC LIMIT 20`),
      q(`SELECT ${CARD} FROM anime a WHERE a.status='ongoing' ORDER BY a.created_at DESC LIMIT 20`),
      q(`SELECT ${CARD} FROM anime a WHERE a.status='completed' ORDER BY a.rating DESC LIMIT 20`),
    ]);
    homeData = { featured, latest_episodes: latest, trending, seasonal, top_rated: topRated, ongoing, completed };
    homeAt = Date.now();
    return homeData;
  })().finally(() => { homePending = null; });
  return homePending;
}

cache.onClear(() => { homeData = null; homeAt = 0; });

router.get('/home', optionalAuth, async (req, res) => {
  const out = { ...(await homeBase()) };
  if (req.user) out.recommended = await recommend(req.user.id, 20);
  res.json(out);
});

// Recommendations: genres weighted from favorites, ratings>=7 and watch history; excludes already-known titles.
async function recommend(userId, limit) {
  const { rows } = await db.query(
    `WITH liked AS (
       SELECT anime_id, 3 AS w FROM favorites WHERE user_id=$1
       UNION ALL SELECT anime_id, 2 FROM ratings WHERE user_id=$1 AND score>=7
       UNION ALL SELECT e.anime_id, 1 FROM watch_progress p JOIN episodes e ON e.id=p.episode_id WHERE p.user_id=$1
     ), gw AS (
       SELECT ag.genre_id, SUM(l.w) AS w FROM liked l JOIN anime_genres ag ON ag.anime_id=l.anime_id GROUP BY ag.genre_id
     )
     SELECT ${CARD}, SUM(gw.w) AS score
     FROM anime a JOIN anime_genres ag ON ag.anime_id=a.id JOIN gw ON gw.genre_id=ag.genre_id
     WHERE a.id NOT IN (SELECT anime_id FROM liked)
     GROUP BY a.id ORDER BY score DESC, a.rating DESC LIMIT $2`, [userId, limit]);
  return rows;
}
router.recommend = recommend;

router.get('/anime', async (req, res) => {
  const { q, genre, year, status, min_rating, sort = 'new', page = 1 } = req.query;
  const limit = 24, offset = (Math.max(1, +page) - 1) * limit;
  const where = [], p = [];
  if (q) { p.push(`%${q}%`); where.push(`(a.title_ar ILIKE $${p.length} OR a.title_en ILIKE $${p.length} OR a.title_jp ILIKE $${p.length})`); }
  if (genre) { p.push(genre); where.push(`EXISTS (SELECT 1 FROM anime_genres ag JOIN genres g ON g.id=ag.genre_id WHERE ag.anime_id=a.id AND g.slug=$${p.length})`); }
  if (year) { p.push(+year); where.push(`a.year=$${p.length}`); }
  if (status) { p.push(status); where.push(`a.status=$${p.length}`); }
  if (min_rating) { p.push(+min_rating); where.push(`a.rating>=$${p.length}`); }
  const order = { new: 'a.created_at DESC', rating: 'a.rating DESC', views: 'a.views DESC', year: 'a.year DESC NULLS LAST' }[sort] || 'a.created_at DESC';
  p.push(limit, offset);
  const { rows } = await db.query(
    `SELECT ${CARD} FROM anime a ${where.length ? 'WHERE ' + where.join(' AND ') : ''}
     ORDER BY ${order} LIMIT $${p.length - 1} OFFSET $${p.length}`, p);
  res.json({ page: +page, items: rows });
});

router.get('/anime/:id', optionalAuth, async (req, res) => {
  const id = +req.params.id;
  const { rows } = await db.query(`SELECT a.*, ${WITH_GENRES} FROM anime a WHERE a.id=$1`, [id]);
  if (!rows[0]) return res.status(404).json({ error: 'not_found' });
  const [chars, eps, seasons] = await Promise.all([
    db.query('SELECT name, role, image_url FROM characters WHERE anime_id=$1', [id]),
    db.query(`SELECT id, season_number, number, title, thumbnail_url, duration_sec, published_at
              FROM episodes WHERE anime_id=$1 ORDER BY season_number, number`, [id]),
    db.query('SELECT number, title FROM seasons WHERE anime_id=$1 ORDER BY number', [id]),
  ]);
  const out = { ...rows[0], characters: chars.rows, episodes: eps.rows, seasons: seasons.rows };
  if (req.user) {
    const [f, w, r] = await Promise.all([
      db.query('SELECT 1 FROM favorites WHERE user_id=$1 AND anime_id=$2', [req.user.id, id]),
      db.query('SELECT 1 FROM watchlist WHERE user_id=$1 AND anime_id=$2', [req.user.id, id]),
      db.query('SELECT score FROM ratings WHERE user_id=$1 AND anime_id=$2', [req.user.id, id]),
    ]);
    out.user = { favorite: !!f.rowCount, watchlist: !!w.rowCount, score: r.rows[0]?.score ?? null };
  }
  res.json(out);
});

router.get('/episodes/:id/play', optionalAuth, async (req, res) => {
  const id = +req.params.id;
  const ep = await db.query(
    `SELECT e.*, a.title_ar, a.title_en FROM episodes e JOIN anime a ON a.id=e.anime_id WHERE e.id=$1`, [id]);
  if (!ep.rows[0]) return res.status(404).json({ error: 'not_found' });
  const [sources, subs, next] = await Promise.all([
    db.query(`SELECT id, quality, url, kind, downloadable FROM video_sources
              WHERE episode_id=$1 AND active ORDER BY priority DESC, id`, [id]),
    db.query('SELECT lang, label, url FROM subtitles WHERE episode_id=$1', [id]),
    db.query(`SELECT id FROM episodes WHERE anime_id=$1 AND (season_number, number) >
              ($2, $3) ORDER BY season_number, number LIMIT 1`, [ep.rows[0].anime_id, ep.rows[0].season_number, ep.rows[0].number]),
  ]);
  let resume = 0;
  if (req.user) {
    const r = await db.query('SELECT position_sec, completed FROM watch_progress WHERE user_id=$1 AND episode_id=$2', [req.user.id, id]);
    if (r.rows[0] && !r.rows[0].completed) resume = r.rows[0].position_sec;
  }
  bumpViews(ep.rows[0].anime_id);
  res.json({ episode: ep.rows[0], sources: sources.rows, subtitles: subs.rows, next_episode_id: next.rows[0]?.id ?? null, resume_sec: resume });
});

router.get('/calendar', cached(60000), async (_req, res) => {
  const { rows } = await db.query(
    `SELECT ${CARD}, a.airing_weekday, a.airing_time FROM anime a
     WHERE a.status='ongoing' AND a.airing_weekday IS NOT NULL ORDER BY a.airing_weekday, a.airing_time`);
  const days = Array.from({ length: 7 }, (_, d) => ({ weekday: d, items: rows.filter((r) => r.airing_weekday === d) }));
  res.json(days);
});

router.get('/news', cached(30000), async (_req, res) => {
  res.json((await db.query('SELECT * FROM news ORDER BY published_at DESC LIMIT 50')).rows);
});

router.get('/anime/:id/comments', async (req, res) => {
  const { rows } = await db.query(
    `SELECT c.id, c.body, c.created_at, u.username FROM comments c JOIN users u ON u.id=c.user_id
     WHERE c.anime_id=$1 AND NOT c.hidden ORDER BY c.created_at DESC LIMIT 100`, [+req.params.id]);
  res.json(rows);
});

router.get('/settings/ads', cached(30000), async (_req, res) => {
  res.json((await db.query("SELECT value FROM app_settings WHERE key='ads'")).rows[0]?.value || { enabled: false });
});

module.exports = router;
