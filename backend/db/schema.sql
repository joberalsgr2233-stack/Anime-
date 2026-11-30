CREATE EXTENSION IF NOT EXISTS pg_trgm;

CREATE TABLE IF NOT EXISTS users (
  id SERIAL PRIMARY KEY,
  email TEXT UNIQUE NOT NULL,
  username TEXT UNIQUE NOT NULL,
  password_hash TEXT NOT NULL,
  role TEXT NOT NULL DEFAULT 'user' CHECK (role IN ('user','admin')),
  banned BOOLEAN NOT NULL DEFAULT FALSE,
  avatar_url TEXT,
  created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE IF NOT EXISTS device_tokens (
  id SERIAL PRIMARY KEY,
  user_id INT REFERENCES users(id) ON DELETE CASCADE,
  token TEXT UNIQUE NOT NULL,
  created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE IF NOT EXISTS genres (
  id SERIAL PRIMARY KEY,
  slug TEXT UNIQUE NOT NULL,
  name_ar TEXT NOT NULL,
  name_en TEXT NOT NULL
);

CREATE TABLE IF NOT EXISTS anime (
  id SERIAL PRIMARY KEY,
  title_ar TEXT,
  title_en TEXT,
  title_jp TEXT,
  synopsis_ar TEXT,
  synopsis_en TEXT,
  poster_url TEXT,
  banner_url TEXT,
  year INT,
  season TEXT CHECK (season IN ('winter','spring','summer','fall')),
  status TEXT NOT NULL DEFAULT 'ongoing' CHECK (status IN ('ongoing','completed','upcoming')),
  total_episodes INT,
  rating NUMERIC(3,1) NOT NULL DEFAULT 0,
  rating_count INT NOT NULL DEFAULT 0,
  views BIGINT NOT NULL DEFAULT 0,
  featured BOOLEAN NOT NULL DEFAULT FALSE,
  airing_weekday INT CHECK (airing_weekday BETWEEN 0 AND 6),
  airing_time TEXT,
  external_ref TEXT,
  created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS anime_title_ar_trgm ON anime USING gin (title_ar gin_trgm_ops);
CREATE INDEX IF NOT EXISTS anime_title_en_trgm ON anime USING gin (title_en gin_trgm_ops);
CREATE INDEX IF NOT EXISTS anime_title_jp_trgm ON anime USING gin (title_jp gin_trgm_ops);

CREATE TABLE IF NOT EXISTS anime_genres (
  anime_id INT REFERENCES anime(id) ON DELETE CASCADE,
  genre_id INT REFERENCES genres(id) ON DELETE CASCADE,
  PRIMARY KEY (anime_id, genre_id)
);

CREATE TABLE IF NOT EXISTS characters (
  id SERIAL PRIMARY KEY,
  anime_id INT REFERENCES anime(id) ON DELETE CASCADE,
  name TEXT NOT NULL,
  role TEXT,
  image_url TEXT
);

CREATE TABLE IF NOT EXISTS seasons (
  id SERIAL PRIMARY KEY,
  anime_id INT REFERENCES anime(id) ON DELETE CASCADE,
  number INT NOT NULL,
  title TEXT,
  UNIQUE (anime_id, number)
);

CREATE TABLE IF NOT EXISTS episodes (
  id SERIAL PRIMARY KEY,
  anime_id INT NOT NULL REFERENCES anime(id) ON DELETE CASCADE,
  season_number INT NOT NULL DEFAULT 1,
  number INT NOT NULL,
  title TEXT,
  thumbnail_url TEXT,
  duration_sec INT,
  published_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  UNIQUE (anime_id, season_number, number)
);
CREATE INDEX IF NOT EXISTS episodes_pub ON episodes (published_at DESC);

-- Licensed video sources only; license_note documents the right to stream/download.
CREATE TABLE IF NOT EXISTS video_sources (
  id SERIAL PRIMARY KEY,
  episode_id INT NOT NULL REFERENCES episodes(id) ON DELETE CASCADE,
  quality TEXT NOT NULL,
  url TEXT NOT NULL,
  kind TEXT NOT NULL DEFAULT 'hls' CHECK (kind IN ('hls','dash','mp4')),
  priority INT NOT NULL DEFAULT 0,
  downloadable BOOLEAN NOT NULL DEFAULT FALSE,
  license_note TEXT NOT NULL,
  active BOOLEAN NOT NULL DEFAULT TRUE
);

CREATE TABLE IF NOT EXISTS subtitles (
  id SERIAL PRIMARY KEY,
  episode_id INT NOT NULL REFERENCES episodes(id) ON DELETE CASCADE,
  lang TEXT NOT NULL,
  label TEXT,
  url TEXT NOT NULL
);

CREATE TABLE IF NOT EXISTS favorites (
  user_id INT REFERENCES users(id) ON DELETE CASCADE,
  anime_id INT REFERENCES anime(id) ON DELETE CASCADE,
  created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  PRIMARY KEY (user_id, anime_id)
);

CREATE TABLE IF NOT EXISTS watchlist (
  user_id INT REFERENCES users(id) ON DELETE CASCADE,
  anime_id INT REFERENCES anime(id) ON DELETE CASCADE,
  created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  PRIMARY KEY (user_id, anime_id)
);

CREATE TABLE IF NOT EXISTS watch_progress (
  user_id INT REFERENCES users(id) ON DELETE CASCADE,
  episode_id INT REFERENCES episodes(id) ON DELETE CASCADE,
  position_sec INT NOT NULL DEFAULT 0,
  duration_sec INT NOT NULL DEFAULT 0,
  completed BOOLEAN NOT NULL DEFAULT FALSE,
  updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  PRIMARY KEY (user_id, episode_id)
);

CREATE TABLE IF NOT EXISTS ratings (
  user_id INT REFERENCES users(id) ON DELETE CASCADE,
  anime_id INT REFERENCES anime(id) ON DELETE CASCADE,
  score INT NOT NULL CHECK (score BETWEEN 1 AND 10),
  PRIMARY KEY (user_id, anime_id)
);

CREATE TABLE IF NOT EXISTS comments (
  id SERIAL PRIMARY KEY,
  user_id INT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  anime_id INT REFERENCES anime(id) ON DELETE CASCADE,
  episode_id INT REFERENCES episodes(id) ON DELETE CASCADE,
  body TEXT NOT NULL,
  hidden BOOLEAN NOT NULL DEFAULT FALSE,
  created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE IF NOT EXISTS reports (
  id SERIAL PRIMARY KEY,
  user_id INT REFERENCES users(id) ON DELETE SET NULL,
  comment_id INT REFERENCES comments(id) ON DELETE CASCADE,
  episode_id INT REFERENCES episodes(id) ON DELETE CASCADE,
  reason TEXT NOT NULL,
  resolved BOOLEAN NOT NULL DEFAULT FALSE,
  created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE IF NOT EXISTS friends (
  user_id INT REFERENCES users(id) ON DELETE CASCADE,
  friend_id INT REFERENCES users(id) ON DELETE CASCADE,
  status TEXT NOT NULL DEFAULT 'pending' CHECK (status IN ('pending','accepted')),
  created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  PRIMARY KEY (user_id, friend_id),
  CHECK (user_id <> friend_id)
);

CREATE TABLE IF NOT EXISTS news (
  id SERIAL PRIMARY KEY,
  title TEXT NOT NULL,
  body TEXT,
  image_url TEXT,
  source_url TEXT,
  published_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE IF NOT EXISTS notifications (
  id SERIAL PRIMARY KEY,
  title TEXT NOT NULL,
  body TEXT NOT NULL,
  anime_id INT REFERENCES anime(id) ON DELETE SET NULL,
  created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE IF NOT EXISTS app_settings (
  key TEXT PRIMARY KEY,
  value JSONB NOT NULL
);
INSERT INTO app_settings (key, value) VALUES
  ('ads', '{"enabled": false, "banner_unit_id": "", "interstitial_every_n_episodes": 0}')
ON CONFLICT DO NOTHING;

INSERT INTO genres (slug, name_ar, name_en) VALUES
  ('action','أكشن','Action'),('adventure','مغامرات','Adventure'),
  ('romance','رومانسي','Romance'),('comedy','كوميدي','Comedy'),
  ('fantasy','خيال','Fantasy'),('horror','رعب','Horror'),
  ('drama','دراما','Drama'),('sci-fi','خيال علمي','Sci-Fi'),
  ('slice-of-life','شريحة من الحياة','Slice of Life'),('sports','رياضي','Sports'),
  ('mystery','غموض','Mystery'),('supernatural','خارق للطبيعة','Supernatural')
ON CONFLICT DO NOTHING;

-- Phase 5: performance indexes and targeted notifications
ALTER TABLE notifications ADD COLUMN IF NOT EXISTS user_id INT REFERENCES users(id) ON DELETE CASCADE;
CREATE INDEX IF NOT EXISTS notifications_user_idx ON notifications (user_id, id DESC);
CREATE INDEX IF NOT EXISTS video_sources_episode_idx ON video_sources (episode_id) WHERE active;
CREATE INDEX IF NOT EXISTS watch_progress_user_idx ON watch_progress (user_id, updated_at DESC);
CREATE INDEX IF NOT EXISTS comments_anime_idx ON comments (anime_id, created_at DESC) WHERE NOT hidden;
CREATE INDEX IF NOT EXISTS anime_views_idx ON anime (views DESC);
CREATE INDEX IF NOT EXISTS anime_rating_idx ON anime (rating DESC);
CREATE INDEX IF NOT EXISTS anime_status_idx ON anime (status);
CREATE INDEX IF NOT EXISTS anime_season_idx ON anime (season, year);
CREATE INDEX IF NOT EXISTS anime_featured_idx ON anime (created_at DESC) WHERE featured;
CREATE INDEX IF NOT EXISTS episodes_anime_idx ON episodes (anime_id, season_number, number);
CREATE INDEX IF NOT EXISTS friends_friend_idx ON friends (friend_id);
CREATE INDEX IF NOT EXISTS favorites_anime_idx ON favorites (anime_id);
CREATE INDEX IF NOT EXISTS watchlist_anime_idx ON watchlist (anime_id);

-- Phase 6: allow idempotent metadata imports
CREATE UNIQUE INDEX IF NOT EXISTS anime_external_ref_idx ON anime (external_ref) WHERE external_ref IS NOT NULL;
