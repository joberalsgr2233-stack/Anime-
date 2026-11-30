const router = require('express').Router();
const bcrypt = require('bcryptjs');
const db = require('../db');
const { sign, requireAuth } = require('../auth');

router.post('/register', async (req, res) => {
  const { email, username, password } = req.body || {};
  if (!email || !username || !password || password.length < 8)
    return res.status(400).json({ error: 'invalid_input' });
  try {
    const hash = await bcrypt.hash(password, 12);
    const { rows } = await db.query(
      `INSERT INTO users (email, username, password_hash) VALUES ($1,$2,$3)
       RETURNING id, email, username, role`,
      [email.toLowerCase().trim(), username.trim(), hash]
    );
    res.status(201).json({ token: sign(rows[0]), user: rows[0] });
  } catch (e) {
    if (e.code === '23505') return res.status(409).json({ error: 'already_exists' });
    throw e;
  }
});

router.post('/login', async (req, res) => {
  const { email, password } = req.body || {};
  const { rows } = await db.query('SELECT * FROM users WHERE email=$1', [String(email || '').toLowerCase()]);
  const u = rows[0];
  if (!u || u.banned || !(await bcrypt.compare(String(password || ''), u.password_hash)))
    return res.status(401).json({ error: 'invalid_credentials' });
  res.json({ token: sign(u), user: { id: u.id, email: u.email, username: u.username, role: u.role } });
});

router.get('/me', requireAuth, async (req, res) => {
  const { rows } = await db.query('SELECT id, email, username, role, avatar_url FROM users WHERE id=$1', [req.user.id]);
  res.json(rows[0]);
});

router.post('/device-token', requireAuth, async (req, res) => {
  const { token } = req.body || {};
  if (!token) return res.status(400).json({ error: 'invalid_input' });
  await db.query(
    `INSERT INTO device_tokens (user_id, token) VALUES ($1,$2)
     ON CONFLICT (token) DO UPDATE SET user_id=$1`, [req.user.id, token]);
  res.json({ ok: true });
});

module.exports = router;
