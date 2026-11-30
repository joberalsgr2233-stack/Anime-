// CLI wrapper:  npm run import -- seasons/now 3          (endpoint, pages)
//               npm run import -- top/anime 5
//               npm run import -- anime 2 "naruto"        (search)
// The same importer runs from the admin dashboard (Import tab).
require('dotenv').config();
const importer = require('../src/importer');
const db = require('../src/db');

const [endpoint = 'seasons/now', pages = '2', q = ''] = process.argv.slice(2);
importer.start({ endpoint, pages, q });
const timer = setInterval(async () => {
  if (importer.status().running) return;
  clearInterval(timer);
  await db.pool.end();
  process.exit(importer.status().error ? 1 : 0);
}, 1000);
