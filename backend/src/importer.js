// Metadata importer built on the public Jikan API (MyAnimeList data).
// It builds real franchises: one anime row, its seasons (TV/ONA sequels chained via Prequel/Sequel
// relations), every episode (number + title + air date) and the main characters.
// It imports METADATA ONLY. Video sources must be added separately and must be licensed.
const db = require('./db');
const cache = require('./cache');

const SEASON_TYPES = new Set(['TV', 'ONA']);
const STATUS = { 'Currently Airing': 'ongoing', 'Finished Airing': 'completed', 'Not yet aired': 'upcoming' };
const GENRE_AR = {
  Action: 'أكشن', Adventure: 'مغامرات', Comedy: 'كوميدي', Drama: 'دراما', Fantasy: 'خيال', Horror: 'رعب',
  Mystery: 'غموض', Romance: 'رومانسي', 'Sci-Fi': 'خيال علمي', 'Slice of Life': 'شريحة من الحياة', Sports: 'رياضي',
  Supernatural: 'خارق للطبيعة', Suspense: 'تشويق', Mecha: 'ميكا', Music: 'موسيقى', School: 'مدرسي',
  Psychological: 'نفسي', Military: 'عسكري', Historical: 'تاريخي', 'Martial Arts': 'فنون قتالية',
  Isekai: 'عالم آخر', Gourmet: 'طبخ', 'Super Power': 'قوى خارقة', Magic: 'سحر', 'Award Winning': 'حاصل على جوائز',
  'Avant Garde': 'تجريبي', Space: 'فضاء', Vampire: 'مصاصو دماء', Samurai: 'ساموراي', Parody: 'ساخر',
};

const state = { running: false, startedAt: null, finishedAt: null, done: 0, total: 0, imported: 0, episodes: 0, error: null, log: [] };
const status = () => ({ ...state });
function log(msg) {
  state.log.push(`${new Date().toISOString().slice(11, 19)}  ${msg}`);
  if (state.log.length > 250) state.log.shift();
  console.log(msg);
}

// ---------- Jikan client: <= ~1 request/second, retries on 429/5xx ----------
const sleep = (ms) => new Promise((r) => setTimeout(r, ms));
let lastCall = 0;
async function jikan(path) {
  for (let attempt = 0; attempt < 4; attempt++) {
    const wait = 1100 - (Date.now() - lastCall);
    if (wait > 0) await sleep(wait);
    lastCall = Date.now();
    const res = await fetch('https://api.jikan.moe/v4' + path, { headers: { Accept: 'application/json' } });
    if (res.status === 404) return null;
    if (res.status === 429 || res.status >= 500) { await sleep(4000 * (attempt + 1)); continue; }
    if (!res.ok) throw new Error(`Jikan HTTP ${res.status} for ${path}`);
    return res.json();
  }
  throw new Error(`Jikan unavailable for ${path}`);
}

const entryCache = new Map();
const relCache = new Map();
async function getEntry(id) {
  if (!entryCache.has(id)) entryCache.set(id, (await jikan(`/anime/${id}`))?.data || null);
  return entryCache.get(id);
}
async function getRelations(id) {
  if (!relCache.has(id)) relCache.set(id, (await jikan(`/anime/${id}/relations`))?.data || []);
  return relCache.get(id);
}
const related = (rels, kind) =>
  rels.filter((r) => r.relation === kind).flatMap((r) => r.entry || []).filter((e) => e.type === 'anime').map((e) => e.mal_id);

async function findRoot(entry) {
  let cur = entry;
  for (let depth = 0; depth < 8; depth++) {
    let next = null;
    for (const pid of related(await getRelations(cur.mal_id), 'Prequel')) {
      const e = await getEntry(pid);
      if (e && SEASON_TYPES.has(e.type)) { next = e; break; }
    }
    if (!next) break;
    cur = next;
  }
  return cur;
}

async function buildChain(root) {
  const chain = [root];
  const seen = new Set([root.mal_id]);
  let cur = root;
  for (let depth = 0; depth < 12; depth++) {
    let next = null;
    for (const sid of related(await getRelations(cur.mal_id), 'Sequel')) {
      if (seen.has(sid)) continue;
      const e = await getEntry(sid);
      if (e && SEASON_TYPES.has(e.type)) { next = e; break; }
    }
    if (!next) break;
    seen.add(next.mal_id);
    chain.push(next);
    cur = next;
  }
  return chain;
}

async function fetchEpisodes(entry, maxPages) {
  const out = [];
  for (let page = 1; page <= maxPages; page++) {
    const r = await jikan(`/anime/${entry.mal_id}/episodes?page=${page}`);
    if (!r) break;
    for (const e of r.data || []) {
      out.push({ number: e.mal_id, title: e.title || e.title_romanji || e.title_japanese || null, aired: e.aired || null });
    }
    if (!r.pagination?.has_next_page) break;
  }
  return out;
}

async function ensureGenres(names) {
  const slugs = [];
  for (const name of names) {
    const slug = name.toLowerCase().replace(/[^a-z0-9]+/g, '-').replace(/^-|-$/g, '');
    if (!slug) continue;
    await db.query('INSERT INTO genres (slug, name_ar, name_en) VALUES ($1,$2,$3) ON CONFLICT (slug) DO NOTHING', [slug, GENRE_AR[name] || name, name]);
    slugs.push(slug);
  }
  return slugs;
}

async function upsertAnime(root, last, totalEpisodes) {
  const poster = root.images?.jpg?.large_image_url || root.images?.jpg?.image_url || null;
  const { rows } = await db.query(
    `INSERT INTO anime (title_en, title_jp, synopsis_en, poster_url, banner_url, year, season, status, total_episodes, external_ref)
     VALUES ($1,$2,$3,$4,$4,$5,$6,$7,$8,$9)
     ON CONFLICT (external_ref) WHERE external_ref IS NOT NULL DO UPDATE SET
       title_en=EXCLUDED.title_en, title_jp=EXCLUDED.title_jp, synopsis_en=EXCLUDED.synopsis_en,
       poster_url=EXCLUDED.poster_url, status=EXCLUDED.status, total_episodes=EXCLUDED.total_episodes
     RETURNING id`,
    [root.title_english || root.title, root.title_japanese || null, root.synopsis || null, poster,
     root.year || root.aired?.prop?.from?.year || null,
     ['winter', 'spring', 'summer', 'fall'].includes(root.season) ? root.season : null,
     STATUS[last.status] || 'ongoing', totalEpisodes || null, `mal:${root.mal_id}`]);
  return rows[0].id;
}

async function saveEpisodes(animeId, seasonNumber, eps) {
  for (let i = 0; i < eps.length; i += 200) {
    const part = eps.slice(i, i + 200);
    await db.query(
      `INSERT INTO episodes (anime_id, season_number, number, title, published_at)
       SELECT $1, $2, x.n, x.t, COALESCE(x.p, now())
       FROM unnest($3::int[], $4::text[], $5::timestamptz[]) AS x(n, t, p)
       ON CONFLICT (anime_id, season_number, number) DO UPDATE SET title = COALESCE(EXCLUDED.title, episodes.title)`,
      [animeId, seasonNumber, part.map((e) => e.number), part.map((e) => e.title), part.map((e) => e.aired)]);
  }
}

async function saveCharacters(animeId, malId) {
  const r = await jikan(`/anime/${malId}/characters`);
  const list = (r?.data || [])
    .sort((a, b) => (a.role === 'Main' ? 0 : 1) - (b.role === 'Main' ? 0 : 1))
    .slice(0, 12);
  if (!list.length) return;
  await db.query('DELETE FROM characters WHERE anime_id=$1', [animeId]);
  for (const c of list) {
    await db.query('INSERT INTO characters (anime_id, name, role, image_url) VALUES ($1,$2,$3,$4)',
      [animeId, c.character?.name, c.role, c.character?.images?.jpg?.image_url || null]);
  }
}

async function processItem(item, opts, claimed) {
  if (claimed.has(item.mal_id)) return;
  const isMovie = item.type === 'Movie';
  if (!isMovie && !SEASON_TYPES.has(item.type)) { log(`skip ${item.title} (type ${item.type})`); return; }

  const root = isMovie ? item : await findRoot(item);
  if (claimed.has(root.mal_id)) { claimed.add(item.mal_id); return; }
  const chain = isMovie ? [item] : await buildChain(root);
  chain.forEach((e) => claimed.add(e.mal_id));
  claimed.add(item.mal_id);

  const last = chain[chain.length - 1];
  const known = chain.map((e) => e.episodes);
  const total = isMovie ? 1 : known.every((n) => Number.isInteger(n)) ? known.reduce((a, b) => a + b, 0) : null;
  const animeId = await upsertAnime(root, last, total);

  const slugs = await ensureGenres([...(root.genres || []), ...(root.themes || [])].map((g) => g.name));
  if (slugs.length) await db.query('INSERT INTO anime_genres SELECT $1, id FROM genres WHERE slug = ANY($2) ON CONFLICT DO NOTHING', [animeId, slugs]);

  let epCount = 0;
  for (let i = 0; i < chain.length; i++) {
    const season = i + 1;
    await db.query(
      `INSERT INTO seasons (anime_id, number, title) VALUES ($1,$2,$3)
       ON CONFLICT (anime_id, number) DO UPDATE SET title = EXCLUDED.title`,
      [animeId, season, chain[i].title_english || chain[i].title]);
    if (isMovie) {
      await saveEpisodes(animeId, 1, [{ number: 1, title: root.title_english || root.title, aired: root.aired?.from || null }]);
      epCount += 1;
    } else if (opts.episodes) {
      const eps = await fetchEpisodes(chain[i], opts.maxEpisodePages);
      await saveEpisodes(animeId, season, eps);
      epCount += eps.length;
    }
  }
  if (opts.characters) await saveCharacters(animeId, root.mal_id);

  state.imported += 1;
  state.episodes += epCount;
  log(`✓ ${root.title_english || root.title}: ${chain.length} season(s), ${epCount} episode(s)`);
}

async function importList(opts) {
  const claimed = new Set();
  const search = opts.q ? `&q=${encodeURIComponent(opts.q)}&order_by=popularity` : '';
  for (let page = 1; page <= opts.pages; page++) {
    const r = await jikan(`/${opts.endpoint}?page=${page}&sfw=true${search}`);
    const items = r?.data || [];
    state.total += items.length;
    log(`page ${page}: ${items.length} items`);
    for (const item of items) {
      try { await processItem(item, opts, claimed); }
      catch (e) { log(`✗ ${item.title}: ${e.message}`); }
      state.done += 1;
    }
    if (!r?.pagination?.has_next_page) break;
  }
}

const ENDPOINT_RE = /^(seasons\/now|seasons\/upcoming|seasons\/\d{4}\/(winter|spring|summer|fall)|top\/anime|anime)$/;

function start(input = {}) {
  if (state.running) throw new Error('import_already_running');
  const opts = {
    endpoint: String(input.endpoint || 'seasons/now'),
    q: input.q ? String(input.q).slice(0, 100) : '',
    pages: Math.min(Math.max(parseInt(input.pages, 10) || 1, 1), 20),
    episodes: input.episodes !== false,
    characters: input.characters !== false,
    maxEpisodePages: Math.min(Math.max(parseInt(input.maxEpisodePages, 10) || 10, 1), 40),
  };
  if (!ENDPOINT_RE.test(opts.endpoint)) throw new Error('invalid_endpoint');
  Object.assign(state, { running: true, startedAt: Date.now(), finishedAt: null, done: 0, total: 0, imported: 0, episodes: 0, error: null, log: [] });
  log(`start: ${opts.endpoint}${opts.q ? ` q="${opts.q}"` : ''}, pages=${opts.pages}, episodes=${opts.episodes}`);
  (async () => {
    try { await importList(opts); log(`done: ${state.imported} titles, ${state.episodes} episodes`); }
    catch (e) { state.error = e.message; log('ERROR: ' + e.message); }
    finally { state.running = false; state.finishedAt = Date.now(); cache.clear(); }
  })();
  return status();
}

module.exports = { start, status };
