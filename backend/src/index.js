require('dotenv').config();
const express = require('express');
const helmet = require('helmet');
const cors = require('cors');
const rateLimit = require('express-rate-limit');

const app = express();
app.set('trust proxy', 1);
app.use(helmet({
  contentSecurityPolicy: {
    directives: {
      ...helmet.contentSecurityPolicy.getDefaultDirectives(),
      'img-src': ["'self'", 'data:', 'https:', 'http:'], // admin previews posters hosted elsewhere
      'upgrade-insecure-requests': null,                 // allow plain-http dev/LAN setups
    },
  },
}));
app.use(require('compression')());
app.use(cors());
app.use(express.json({ limit: '200kb' }));
app.use('/api/auth', rateLimit({ windowMs: 15 * 60 * 1000, limit: 50 }));
app.use('/api/me/comments', rateLimit({ windowMs: 60 * 1000, limit: 10, skip: (req) => req.method !== 'POST' }));
app.use('/api', rateLimit({ windowMs: 60 * 1000, limit: parseInt(process.env.RATE_LIMIT, 10) || 600 }));

// Make async route errors reach the error handler (Express 4).
const wrap = (router) => {
  router.stack.forEach((l) => { if (l.route) l.route.stack.forEach((s) => {
    const fn = s.handle; if (fn.length <= 3) s.handle = (req, res, next) => Promise.resolve(fn(req, res, next)).catch(next); }); });
  return router;
};

app.use('/admin', express.static(require('path').join(__dirname, '..', 'public', 'admin')));
app.get('/health', (_req, res) => res.json({ ok: true }));
app.use('/api/auth', wrap(require('./routes/auth')));
app.use('/api', wrap(require('./routes/catalog')));
app.use('/api/me', wrap(require('./routes/me')));
app.use('/api/admin', wrap(require('./routes/admin')));

app.use((_req, res) => res.status(404).json({ error: 'not_found' }));
app.use((err, _req, res, _next) => {
  console.error(err);
  res.status(500).json({ error: 'server_error' });
});

const port = process.env.PORT || 3000;
app.listen(port, () => console.log(`Animoon API on :${port}`));
