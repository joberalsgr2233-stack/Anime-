// End-to-end API test: exercises every endpoint the Android app and the admin dashboard use.
//   BASE_URL=http://localhost:3000 ADMIN_EMAIL=... ADMIN_PASSWORD=... npm run smoke
// It creates clearly-named test records ("SMOKE-...") and deletes them at the end.
require('dotenv').config();
const BASE = (process.env.BASE_URL || 'http://localhost:3000').replace(/\/$/, '');
const ADMIN_EMAIL = process.env.ADMIN_EMAIL, ADMIN_PASSWORD = process.env.ADMIN_PASSWORD;
const tag = 'SMOKE-' + Date.now().toString(36);

const results = [];
async function http(method, path, { token, body } = {}) {
  const res = await fetch(BASE + path, {
    method,
    headers: { 'Content-Type': 'application/json', ...(token ? { Authorization: 'Bearer ' + token } : {}) },
    body: body !== undefined ? JSON.stringify(body) : undefined,
  });
  let data = null;
  try { data = await res.json(); } catch { /* no body */ }
  return { status: res.status, data };
}
const api = (m, p, o) => http(m, '/api' + p, o);
async function check(name, fn) {
  try { await fn(); results.push([name, true]); }
  catch (e) { results.push([name, false, e.message]); }
}
const ok = (c, msg) => { if (!c) throw new Error(msg || 'assertion failed'); };
const is = (res, status) => ok(res.status === status, `expected HTTP ${status}, got ${res.status} ${JSON.stringify(res.data)?.slice(0, 160)}`);

(async () => {
  if (!ADMIN_EMAIL || !ADMIN_PASSWORD) { console.error('Set ADMIN_EMAIL and ADMIN_PASSWORD'); process.exit(2); }
  let admin, u1, u2, u1info, u2info, animeId, ep1, ep2, ep3, srcHls, newsId, commentId;
  const pw = 'Passw0rd!' + tag;

  await check('server health', async () => { const r = await http('GET', '/health'); is(r, 200); });
  await check('admin dashboard page is served at /admin', async () => { const r = await fetch(BASE + '/admin/'); ok(r.status === 200 && (await r.text()).includes('admin.js')); });

  // ---- accounts
  await check('register user 1', async () => { const r = await api('POST', '/auth/register', { body: { email: `${tag}-1@example.test`, username: `${tag}-a`, password: pw } }); is(r, 201); u1 = r.data.token; u1info = r.data.user; });
  await check('register user 2', async () => { const r = await api('POST', '/auth/register', { body: { email: `${tag}-2@example.test`, username: `${tag}-b`, password: pw } }); is(r, 201); u2 = r.data.token; u2info = r.data.user; });
  await check('duplicate email rejected (409)', async () => is(await api('POST', '/auth/register', { body: { email: `${tag}-1@example.test`, username: `${tag}-z`, password: pw } }), 409));
  await check('short password rejected (400)', async () => is(await api('POST', '/auth/register', { body: { email: `${tag}-x@example.test`, username: `${tag}-x`, password: '123' } }), 400));
  await check('login + /auth/me', async () => { const r = await api('POST', '/auth/login', { body: { email: `${tag}-1@example.test`, password: pw } }); is(r, 200); const me = await api('GET', '/auth/me', { token: r.data.token }); is(me, 200); ok(me.data.username === `${tag}-a`); });
  await check('wrong password rejected (401)', async () => is(await api('POST', '/auth/login', { body: { email: `${tag}-1@example.test`, password: 'nope-nope' } }), 401));
  await check('admin login', async () => { const r = await api('POST', '/auth/login', { body: { email: ADMIN_EMAIL, password: ADMIN_PASSWORD } }); is(r, 200); ok(r.data.user.role === 'admin', 'not an admin account'); admin = r.data.token; });
  await check('user token cannot call admin API (403)', async () => is(await api('GET', '/admin/stats', { token: u1 }), 403));
  await check('no token is rejected on /me (401)', async () => is(await api('GET', '/me/favorites'), 401));

  // ---- admin builds a title end-to-end
  const weekday = new Date().getDay();
  await check('admin: create anime with genres', async () => { const r = await api('POST', '/admin/anime', { token: admin, body: { title_en: tag, title_ar: 'اختبار ' + tag, synopsis_en: 'smoke test', status: 'ongoing', year: 2026, season: 'fall', total_episodes: 3, featured: true, airing_weekday: weekday, airing_time: '18:00', genres: ['action', 'comedy'] } }); is(r, 201); animeId = r.data.id; });
  await check('admin: create episodes 1-2', async () => { const a = await api('POST', '/admin/episodes', { token: admin, body: { anime_id: animeId, number: 1, title: 'Ep 1', duration_sec: 1400 } }); is(a, 201); ep1 = a.data.id; const b = await api('POST', '/admin/episodes', { token: admin, body: { anime_id: animeId, number: 2, title: 'Ep 2' } }); is(b, 201); ep2 = b.data.id; });
  await check('admin: source without license_note rejected (400)', async () => is(await api('POST', '/admin/sources', { token: admin, body: { episode_id: ep1, quality: '720p', url: 'https://example.test/a.m3u8', kind: 'hls' } }), 400));
  await check('admin: add HLS + MP4 sources and Arabic subtitle', async () => {
    const h = await api('POST', '/admin/sources', { token: admin, body: { episode_id: ep1, quality: '1080p', url: 'https://example.test/e1/master.m3u8', kind: 'hls', priority: 10, license_note: 'smoke test' } }); is(h, 201); srcHls = h.data.id;
    is(await api('POST', '/admin/sources', { token: admin, body: { episode_id: ep1, quality: '480p', url: 'https://example.test/e1-480.mp4', kind: 'mp4', downloadable: true, license_note: 'smoke test' } }), 201);
    is(await api('POST', '/admin/subtitles', { token: admin, body: { episode_id: ep1, lang: 'ar', label: 'العربية', url: 'https://example.test/e1.ar.vtt' } }), 201);
  });
  await check('admin: bulk sources by URL template covers remaining episodes', async () => { const r = await api('POST', '/admin/sources/bulk', { token: admin, body: { anime_id: animeId, url_template: 'https://example.test/{season}/{episode2}/master.m3u8', quality: '720p', kind: 'hls', license_note: 'smoke test' } }); is(r, 200); ok(r.data.episodes === 2 && r.data.added === 2, JSON.stringify(r.data)); });
  await check('admin: bulk subtitles by URL template', async () => { const r = await api('POST', '/admin/subtitles/bulk', { token: admin, body: { anime_id: animeId, url_template: 'https://example.test/subs/{episode}.vtt', lang: 'en', label: 'English' } }); is(r, 200); ok(r.data.added === 2, JSON.stringify(r.data)); });
  await check('admin: lists episodes and sources of a title', async () => { const e = await api('GET', `/admin/anime/${animeId}/episodes`, { token: admin }); is(e, 200); ok(e.data.length === 2); const s = await api('GET', `/admin/episodes/${ep1}/sources`, { token: admin }); ok(s.data.length === 3); });
  await check('admin: import status endpoint responds', async () => { const r = await api('GET', '/admin/import/status', { token: admin }); is(r, 200); ok('running' in r.data); });
  await check('admin: import rejects invalid endpoint (400)', async () => is(await api('POST', '/admin/import', { token: admin, body: { endpoint: '../etc/passwd' } }), 400));

  // ---- public catalog as the app sees it
  await check('GET /home has all sections and the new title appears (cache cleared by admin write)', async () => { const r = await api('GET', '/home'); is(r, 200); for (const k of ['featured', 'latest_episodes', 'trending', 'seasonal', 'top_rated', 'ongoing', 'completed']) ok(Array.isArray(r.data[k]), 'missing ' + k); ok(r.data.featured.some((a) => a.id === animeId), 'featured missing'); ok(r.data.latest_episodes.some((e) => e.id === animeId), 'latest episodes missing'); });
  await check('search by English, Arabic title and filters', async () => { const a = await api('GET', `/anime?q=${tag}`); ok(a.data.items.some((x) => x.id === animeId)); const b = await api('GET', `/anime?q=${encodeURIComponent('اختبار ' + tag)}`); ok(b.data.items.some((x) => x.id === animeId), 'arabic search'); const c = await api('GET', `/anime?genre=action&status=ongoing&year=2026&q=${tag}`); ok(c.data.items.some((x) => x.id === animeId), 'filters'); const d = await api('GET', `/anime?min_rating=9&q=${tag}`); ok(d.data.items.length === 0, 'min_rating should exclude unrated'); });
  await check('anime detail has genres and episodes', async () => { const r = await api('GET', `/anime/${animeId}`); is(r, 200); ok(r.data.genres.length === 2 && r.data.episodes.length === 2); ok(typeof r.data.rating === 'number', 'rating must be a number'); });
  await check('genres + calendar (today) + news + ads settings', async () => { is(await api('GET', '/genres'), 200); const c = await api('GET', '/calendar'); ok(c.data.find((d) => d.weekday === weekday).items.some((a) => a.id === animeId), 'calendar'); is(await api('GET', '/news'), 200); is(await api('GET', '/settings/ads'), 200); });
  await check('play: sources ordered, subtitles, next episode, no resume yet', async () => { const r = await api('GET', `/episodes/${ep1}/play`, { token: u1 }); is(r, 200); ok(r.data.sources.length === 3 && r.data.sources[0].quality === '1080p', 'order'); ok(r.data.subtitles.length === 2); ok(r.data.next_episode_id === ep2, 'next_episode_id'); ok(r.data.resume_sec === 0); });
  await check('play for last episode has no next', async () => { const r = await api('GET', `/episodes/${ep2}/play`); ok(r.data.next_episode_id === null); });

  // ---- user features
  await check('progress sync -> resume position -> history -> continue', async () => {
    is(await api('PUT', '/me/progress', { token: u1, body: [{ episode_id: ep1, position_sec: 300, duration_sec: 1400, updated_at: new Date().toISOString() }] }), 200);
    const p = await api('GET', `/episodes/${ep1}/play`, { token: u1 }); ok(p.data.resume_sec === 300, 'resume_sec=' + p.data.resume_sec);
    const h = await api('GET', '/me/history', { token: u1 }); ok(h.data.some((x) => x.episode_id === ep1 && x.position_sec === 300), 'history');
    const c = await api('GET', '/me/continue', { token: u1 }); ok(c.data.some((x) => x.episode_id === ep1), 'continue');
  });
  await check('older progress does not overwrite newer (multi-device merge)', async () => { await api('PUT', '/me/progress', { token: u1, body: [{ episode_id: ep1, position_sec: 10, duration_sec: 1400, updated_at: '2020-01-01T00:00:00Z' }] }); const p = await api('GET', `/episodes/${ep1}/play`, { token: u1 }); ok(p.data.resume_sec === 300, 'overwritten: ' + p.data.resume_sec); });
  await check('finishing an episode marks it completed (no resume)', async () => { await api('PUT', '/me/progress', { token: u1, body: [{ episode_id: ep2, position_sec: 1390, duration_sec: 1400 }] }); const p = await api('GET', `/episodes/${ep2}/play`, { token: u1 }); ok(p.data.resume_sec === 0); const s = await api('GET', '/me/stats', { token: u1 }); ok(s.data.episodes_completed >= 1 && typeof s.data.hours_watched === 'number', JSON.stringify(s.data)); });
  await check('favorites add/list/detail flag/remove', async () => { is(await api('PUT', `/me/favorites/${animeId}`, { token: u1 }), 200); const l = await api('GET', '/me/favorites', { token: u1 }); ok(l.data.some((a) => a.id === animeId)); const d = await api('GET', `/anime/${animeId}`, { token: u1 }); ok(d.data.user.favorite === true); is(await api('DELETE', `/me/favorites/${animeId}`, { token: u1 }), 200); const l2 = await api('GET', '/me/favorites', { token: u1 }); ok(!l2.data.some((a) => a.id === animeId)); is(await api('PUT', `/me/favorites/${animeId}`, { token: u1 }), 200); });
  await check('watch later add/list', async () => { is(await api('PUT', `/me/watchlist/${animeId}`, { token: u1 }), 200); const l = await api('GET', '/me/watchlist', { token: u1 }); ok(l.data.some((a) => a.id === animeId)); });
  await check('rating updates the average', async () => { is(await api('PUT', `/me/rating/${animeId}`, { token: u1, body: { score: 9 } }), 200); is(await api('PUT', `/me/rating/${animeId}`, { token: u1, body: { score: 11 } }), 400); const d = await api('GET', `/anime/${animeId}`); ok(d.data.rating === 9 && d.data.rating_count === 1, `${d.data.rating}/${d.data.rating_count}`); });
  await check('recommendations endpoint', async () => { const r = await api('GET', '/me/recommendations', { token: u1 }); is(r, 200); ok(Array.isArray(r.data)); });
  await check('comment, list, report', async () => { const c = await api('POST', '/me/comments', { token: u1, body: { anime_id: animeId, body: 'smoke comment' } }); is(c, 201); commentId = c.data.id; const l = await api('GET', `/anime/${animeId}/comments`); ok(l.data.some((x) => x.id === commentId && x.username === `${tag}-a`)); is(await api('POST', '/me/reports', { token: u2, body: { comment_id: commentId, reason: 'smoke' } }), 201); });
  await check('friends: request -> accept -> activity shows friend progress', async () => { is(await api('POST', `/me/friends/${tag}-b`, { token: u1 }), 201); is(await api('POST', '/me/friends/nobody-' + tag, { token: u1 }), 404); const f2 = await api('GET', '/me/friends', { token: u2 }); ok(f2.data.some((f) => f.username === `${tag}-a` && f.status === 'pending' && f.incoming === true), 'incoming request'); is(await api('POST', `/me/friends/${tag}-a/accept`, { token: u2 }), 200); const act = await api('GET', '/me/friends/activity', { token: u2 }); ok(act.data.some((a) => a.username === `${tag}-a` && a.anime_id === animeId), 'activity'); });
  await check('new episode notifies fans (favorites/watch later) with since_id', async () => { const before = await api('GET', '/me/notifications?since_id=0', { token: u1 }); const maxId = Math.max(0, ...before.data.map((n) => n.id)); const e3 = await api('POST', '/admin/episodes', { token: admin, body: { anime_id: animeId, number: 3, title: 'Ep 3' } }); is(e3, 201); ep3 = e3.data.id; const after = await api('GET', `/me/notifications?since_id=${maxId}`, { token: u1 }); ok(after.data.length === 1 && after.data[0].anime_id === animeId && after.data[0].body.includes('EP 3'), JSON.stringify(after.data)); const other = await api('GET', `/me/notifications?since_id=${maxId}`, { token: u2 }); ok(!other.data.some((n) => n.body.includes('EP 3')), 'non-fan got it'); });
  await check('broadcast notification reaches users', async () => { is(await api('POST', '/admin/notifications', { token: admin, body: { title: tag, body: 'broadcast', anime_id: animeId } }), 201); const r = await api('GET', '/me/notifications?since_id=0', { token: u2 }); ok(r.data.some((n) => n.title === tag)); });

  // ---- admin moderation and management
  await check('admin: stats + users list', async () => { const s = await api('GET', '/admin/stats', { token: admin }); is(s, 200); ok(s.data.users >= 3 && Array.isArray(s.data.top_anime)); const u = await api('GET', '/admin/users', { token: admin }); ok(u.data.some((x) => x.id === u2info.id)); });
  await check('admin: reports list, hide comment hides it from the app, resolve', async () => { const r = await api('GET', '/admin/reports', { token: admin }); ok(r.data.some((x) => x.comment_id === commentId)); is(await api('PUT', `/admin/comments/${commentId}/hide`, { token: admin, body: { hidden: true } }), 200); const l = await api('GET', `/anime/${animeId}/comments`); ok(!l.data.some((x) => x.id === commentId), 'still visible'); const rid = r.data.find((x) => x.comment_id === commentId).id; is(await api('PUT', `/admin/reports/${rid}/resolve`, { token: admin, body: {} }), 200); });
  await check('admin: ban blocks login, unban restores', async () => { is(await api('PUT', `/admin/users/${u2info.id}/ban`, { token: admin, body: { banned: true } }), 200); is(await api('POST', '/auth/login', { body: { email: `${tag}-2@example.test`, password: pw } }), 401); is(await api('GET', '/me/favorites', { token: u2 }), 401); is(await api('PUT', `/admin/users/${u2info.id}/ban`, { token: admin, body: { banned: false } }), 200); is(await api('POST', '/auth/login', { body: { email: `${tag}-2@example.test`, password: pw } }), 200); });
  await check('admin: news create -> app list -> delete', async () => { const n = await api('POST', '/admin/news', { token: admin, body: { title: tag, body: 'news body', source_url: 'https://example.test' } }); is(n, 201); newsId = n.data.id; const l = await api('GET', '/news'); ok(l.data.some((x) => x.id === newsId), 'news not visible'); is(await api('DELETE', `/admin/news/${newsId}`, { token: admin }), 200); });
  await check('admin: genre create/delete + ads settings round-trip', async () => { const g = await api('POST', '/admin/genres', { token: admin, body: { slug: tag.toLowerCase(), name_ar: 'اختبار', name_en: tag } }); is(g, 201); is(await api('DELETE', `/admin/genres/${g.data.id}`, { token: admin }), 200); is(await api('PUT', '/admin/settings/ads', { token: admin, body: { enabled: true, banner_unit_id: 'x', interstitial_every_n_episodes: 3 } }), 200); const a = await api('GET', '/settings/ads'); ok(a.data.enabled === true && a.data.interstitial_every_n_episodes === 3); await api('PUT', '/admin/settings/ads', { token: admin, body: { enabled: false, banner_unit_id: '', interstitial_every_n_episodes: 0 } }); });
  await check('admin: update anime and deactivate source (app stops offering it)', async () => { const u = await api('PUT', `/admin/anime/${animeId}`, { token: admin, body: { status: 'completed' } }); is(u, 200); await api('PUT', `/admin/sources/${srcHls}`, { token: admin, body: { active: false } }); const p = await api('GET', `/episodes/${ep1}/play`); ok(!p.data.sources.some((s) => s.id === srcHls), 'inactive source still served'); });

  // ---- cleanup
  await check('cleanup: delete test title (cascades) and test users', async () => { is(await api('DELETE', `/admin/anime/${animeId}`, { token: admin }), 200); is(await api('GET', `/anime/${animeId}`), 404); is(await api('DELETE', `/admin/users/${u1info.id}`, { token: admin }), 200); is(await api('DELETE', `/admin/users/${u2info.id}`, { token: admin }), 200); });

  const failed = results.filter((r) => !r[1]);
  console.log('\n' + results.map(([n, p, e]) => `${p ? 'PASS' : 'FAIL'}  ${n}${p ? '' : '\n        → ' + e}`).join('\n'));
  console.log(`\n${results.length - failed.length}/${results.length} checks passed`);
  process.exit(failed.length ? 1 : 0);
})();
