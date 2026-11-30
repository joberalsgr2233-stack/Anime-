const jwt = require('jsonwebtoken');
const db = require('./db');
const SECRET = process.env.JWT_SECRET;
if (!SECRET) { console.error('JWT_SECRET is required'); process.exit(1); }

const sign = (u) => jwt.sign({ id: u.id, role: u.role }, SECRET, { expiresIn: '30d' });

async function load(req) {
  const h = req.headers.authorization || '';
  if (!h.startsWith('Bearer ')) return null;
  try {
    const p = jwt.verify(h.slice(7), SECRET);
    const { rows } = await db.query('SELECT id, role, banned FROM users WHERE id=$1', [p.id]);
    if (!rows[0] || rows[0].banned) return null;
    return rows[0];
  } catch { return null; }
}

const optionalAuth = async (req, _res, next) => { req.user = await load(req); next(); };
const requireAuth = async (req, res, next) => {
  req.user = await load(req);
  if (!req.user) return res.status(401).json({ error: 'unauthorized' });
  next();
};
const requireAdmin = async (req, res, next) => {
  req.user = await load(req);
  if (!req.user) return res.status(401).json({ error: 'unauthorized' });
  if (req.user.role !== 'admin') return res.status(403).json({ error: 'forbidden' });
  next();
};
module.exports = { sign, optionalAuth, requireAuth, requireAdmin };
