// Static cross-checks between Android app, backend and admin dashboard (no dependencies, no network).
//   node tools/check-all.js
const fs = require('fs');
const path = require('path');
const { execFileSync } = require('child_process');

const ROOT = path.join(__dirname, '..');
const read = (p) => fs.readFileSync(path.join(ROOT, p), 'utf8');
const walk = (dir, ext, out = []) => {
  for (const f of fs.readdirSync(path.join(ROOT, dir), { withFileTypes: true })) {
    const rel = path.join(dir, f.name);
    if (f.isDirectory()) { if (f.name !== 'node_modules' && f.name !== 'build') walk(rel, ext, out); }
    else if (f.name.endsWith(ext)) out.push(rel);
  }
  return out;
};

const report = [];
let failures = 0;
function section(title, problems, note = '') {
  const bad = problems.length;
  failures += bad;
  report.push(`${bad ? 'FAIL' : 'PASS'}  ${title}${note ? '  (' + note + ')' : ''}`);
  problems.slice(0, 40).forEach((p) => report.push('        - ' + p));
  if (problems.length > 40) report.push(`        … ${problems.length - 40} more`);
}

// ---------- 1. JavaScript syntax ----------
{
  const files = [...walk('backend/src', '.js'), ...walk('backend/scripts', '.js'), ...walk('backend/public', '.js'), 'tools/check-all.js'];
  const bad = [];
  for (const f of files) { try { execFileSync('node', ['--check', path.join(ROOT, f)], { stdio: 'pipe' }); } catch (e) { bad.push(f + ': ' + String(e.stderr).split('\n')[0]); } }
  section('JavaScript syntax (backend, scripts, admin dashboard)', bad, `${files.length} files`);
}

// ---------- 2. Backend route table ----------
const mounts = { 'backend/src/routes/auth.js': '/api/auth', 'backend/src/routes/catalog.js': '/api', 'backend/src/routes/me.js': '/api/me', 'backend/src/routes/admin.js': '/api/admin' };
const norm = (p) => ('/' + p.replace(/^\/+|\/+$/g, '')).replace(/\{[^}]*\}|:[A-Za-z_]+/g, ':p').replace(/\?.*$/, '');
const routes = new Set();
for (const [file, prefix] of Object.entries(mounts)) {
  const src = read(file);
  for (const m of src.matchAll(/router\.(get|post|put|delete)\(\s*'([^']+)'/g)) routes.add(`${m[1].toUpperCase()} ${norm(prefix + m[2])}`);
  for (const m of src.matchAll(/router\.(get|post|put|delete)\(\s*`([^`]+)`/g)) {
    for (const t of ['favorites', 'watchlist']) routes.add(`${m[1].toUpperCase()} ${norm(prefix + m[2].replace('${t}', t))}`);
  }
}
const publicFixed = ['GET /health'];
publicFixed.forEach((r) => routes.add(r));

// ---------- 3. Android API <-> backend ----------
{
  const api = read('android/app/src/main/java/com/animoon/app/data/Api.kt');
  const missing = [];
  let n = 0;
  for (const m of api.matchAll(/@(GET|POST|PUT|DELETE)\("([^"]+)"\)/g)) {
    n++;
    const key = `${m[1]} ${norm('/api/' + m[2])}`;
    if (!routes.has(key)) missing.push(`app calls ${m[1]} /api/${m[2]} but the backend has no such route`);
  }
  section('Android API calls exist on the backend', missing, `${n} endpoints`);
}

// ---------- 4. Admin dashboard <-> backend ----------
{
  const js = read('backend/public/admin/admin.js');
  const missing = [];
  let n = 0;
  let i = 0;
  while ((i = js.indexOf('api(', i)) !== -1) {
    const prev = js[i - 1];
    if (/[\w.]/.test(prev)) { i += 4; continue; } // skip e.g. "async function api("
    let depth = 1, j = i + 4, inStr = null;
    for (; j < js.length && depth > 0; j++) {
      const c = js[j];
      if (inStr) { if (c === '\\') j++; else if (c === inStr) inStr = null; }
      else if (c === "'" || c === '"' || c === '`') inStr = c;
      else if (c === '(') depth++;
      else if (c === ')') depth--;
    }
    const args = js.slice(i + 4, j - 1);
    i = j;
    // split top-level args
    const parts = []; let d = 0, s = null, cur = '';
    for (let k = 0; k < args.length; k++) {
      const c = args[k];
      if (s) { cur += c; if (c === '\\') { cur += args[++k]; } else if (c === s) s = null; continue; }
      if (c === "'" || c === '"' || c === '`') { s = c; cur += c; continue; }
      if ('([{'.includes(c)) d++;
      if (')]}'.includes(c)) d--;
      if (c === ',' && d === 0) { parts.push(cur.trim()); cur = ''; } else cur += c;
    }
    parts.push(cur.trim());
    const first = parts[0];
    if (!first || !/^['`]\//.test(first)) continue;
    const method = parts[1] && /^'(GET|POST|PUT|DELETE)'$/.test(parts[1]) ? parts[1].slice(1, -1) : 'GET';
    const p = first.split('+').map((t) => t.trim()).map((t) => (/^['`]/.test(t) ? t.slice(1, -1).replace(/\$\{[^}]*\}/g, ':p') : ':p')).join('');
    n++;
    if (!routes.has(`${method} ${norm('/api' + p)}`)) missing.push(`dashboard calls ${method} /api${p} but the backend has no such route`);
  }
  section('Admin dashboard API calls exist on the backend', missing, `${n} calls`);
}

// ---------- 5. Admin forms <-> backend column whitelists ----------
{
  const js = read('backend/public/admin/admin.js');
  const adm = read('backend/src/routes/admin.js');
  const fields = (name) => { const m = js.match(new RegExp(`const ${name} = \\[([\\s\\S]*?)\\n  \\];`)); return m ? [...m[1].matchAll(/name: '([a-z_]+)'/g)].map((x) => x[1]) : null; };
  const cols = (name) => { const m = adm.match(new RegExp(`const ${name} = \\[([^\\]]*)\\]`)); return m ? [...m[1].matchAll(/'([a-z_]+)'/g)].map((x) => x[1]) : null; };
  const problems = [];
  const pairs = [['ANIME_FIELDS', 'ANIME_COLS', ['genres']], ['EP_FIELDS', 'EP_COLS', []], ['SRC_FIELDS', 'SRC_COLS', []]];
  for (const [f, c, extra] of pairs) {
    const ff = fields(f), cc = cols(c);
    if (!ff || !cc) { problems.push(`could not parse ${f}/${c}`); continue; }
    ff.filter((x) => !cc.includes(x) && !extra.includes(x)).forEach((x) => problems.push(`${f}.${x} is not accepted by ${c} (value would be silently dropped)`));
  }
  const sub = fields('SUB_FIELDS');
  const subCols = (adm.match(/insert\('subtitles', pick\(req\.body, \[([^\]]*)\]/) || [])[1];
  if (!sub || !subCols) problems.push('could not parse subtitle fields'); else sub.filter((x) => !subCols.includes(`'${x}'`)).forEach((x) => problems.push(`SUB_FIELDS.${x} dropped by backend`));
  section('Admin form fields match what the backend saves', problems);
}

// ---------- 6. Android models <-> backend/DB field names ----------
{
  const models = read('android/app/src/main/java/com/animoon/app/data/Models.kt');
  const backend = [...walk('backend/src', '.js'), 'backend/db/schema.sql'].map(read).join('\n');
  const snake = (s) => s.replace(/[A-Z]/g, (c) => '_' + c.toLowerCase());
  const problems = [];
  let count = 0;
  for (const m of models.matchAll(/data class (\w+)\(([\s\S]*?)\n\)/g)) {
    const [, cls, body] = m;
    const single = m[2];
    const props = [...single.matchAll(/(@SerialName\("(\w+)"\)\s*)?(?:override\s+)?val (\w+):/g)];
    for (const p of props) {
      const key = p[2] || snake(p[3]);
      count++;
      if (!new RegExp(`\\b${key}\\b`).test(backend)) problems.push(`${cls}.${p[3]} expects JSON key "${key}" which never appears in the backend`);
    }
  }
  section('Every Android model field exists as a backend column/alias', problems, `${count} fields`);
}

// ---------- 7. Strings: used vs defined, EN/AR parity ----------
{
  const kt = walk('android/app/src/main/java', '.kt').map(read).join('\n');
  const xml = (f) => new Set([...read(f).matchAll(/<string name="(\w+)"/g)].map((m) => m[1]));
  const en = xml('android/app/src/main/res/values/strings.xml'), ar = xml('android/app/src/main/res/values-ar/strings.xml');
  const used = new Set([...kt.matchAll(/R\.string\.(\w+)/g)].map((m) => m[1]));
  const manifest = read('android/app/src/main/AndroidManifest.xml');
  for (const m of manifest.matchAll(/@string\/(\w+)/g)) used.add(m[1]);
  const problems = [];
  used.forEach((k) => { if (!en.has(k)) problems.push(`R.string.${k} used but missing in English strings`); if (!ar.has(k)) problems.push(`R.string.${k} used but missing in Arabic strings`); });
  en.forEach((k) => { if (!ar.has(k)) problems.push(`"${k}" has no Arabic translation`); });
  ar.forEach((k) => { if (!en.has(k)) problems.push(`"${k}" exists only in Arabic`); });
  section('Android strings: all used strings defined, English/Arabic in sync', problems, `${used.size} used`);
}

// ---------- 8. Android resources referenced from the manifest / code ----------
{
  const manifest = read('android/app/src/main/AndroidManifest.xml');
  const kt = walk('android/app/src/main/java', '.kt').map(read).join('\n');
  const problems = [];
  const resFiles = walk('android/app/src/main/res', '').map((f) => path.basename(f).replace(/\.\w+$/, ''));
  for (const m of [...manifest.matchAll(/@(drawable|xml|style|mipmap)\/([\w.]+)/g), ...kt.matchAll(/R\.(drawable|xml)\.(\w+)/g)]) {
    const [, type, name] = m;
    if (type === 'style') { if (!read('android/app/src/main/res/values/themes.xml').includes(`name="${name.replace(/\./g, '.')}"`)) problems.push(`style ${name} not defined`); continue; }
    if (!resFiles.includes(name)) problems.push(`@${type}/${name} referenced but no such resource file`);
  }
  const cls = [...manifest.matchAll(/android:name="\.(\w+)"/g)].map((m) => m[1]);
  cls.forEach((c) => { if (!new RegExp(`class ${c}\\b`).test(kt)) problems.push(`manifest declares .${c} but no such class`); });
  section('Android manifest and resource references resolve', problems);
}

// ---------- 9. Kotlin: balanced brackets (lexer aware of strings, templates, comments) ----------
{
  const problems = [];
  const files = walk('android/app/src/main/java', '.kt');
  for (const f of files) {
    const src = read(f);
    const stack = []; // entries: ')' ']' '}' or 'T' for string-template brace
    let i = 0, line = 1, err = null;
    const pairs = { '(': ')', '[': ']', '{': '}' };
    const fail = (m) => { err = `${f}:${line}: ${m}`; };
    function str() { // after opening quote; supports "..." with templates
      i++;
      while (i < src.length) {
        const c = src[i];
        if (c === '\n') line++;
        if (c === '\\') { i += 2; continue; }
        if (c === '"') { i++; return; }
        if (c === '$' && src[i + 1] === '{') { i += 2; code('}'); continue; }
        i++;
      }
      fail('unterminated string');
    }
    function code(end) {
      let depth = 0;
      while (i < src.length && !err) {
        const c = src[i], n = src[i + 1];
        if (c === '\n') line++;
        if (c === '/' && n === '/') { while (i < src.length && src[i] !== '\n') i++; continue; }
        if (c === '/' && n === '*') { i += 2; while (i < src.length && !(src[i] === '*' && src[i + 1] === '/')) { if (src[i] === '\n') line++; i++; } i += 2; continue; }
        if (c === '"') { if (src.startsWith('"""', i)) { i += 3; while (i < src.length && !src.startsWith('"""', i)) { if (src[i] === '\n') line++; i++; } i += 3; } else str(); continue; }
        if (c === "'") { i++; if (src[i] === '\\') i++; i += 2; continue; }
        if (end && c === '}' && depth === 0) { i++; return; }
        if (pairs[c]) { stack.push(pairs[c]); if (c === '{') depth++; }
        else if (c === ')' || c === ']' || c === '}') {
          if (stack.pop() !== c) { fail(`unexpected '${c}'`); return; }
          if (c === '}') depth--;
        }
        i++;
      }
    }
    code(null);
    if (!err && stack.length) err = `${f}: ${stack.length} unclosed bracket(s)`;
    if (err) problems.push(err);
  }
  section('Kotlin brackets/strings balanced', problems, `${files.length} files`);
}

// ---------- 10. Kotlin: project imports resolve to a declaration ----------
{
  const files = walk('android/app/src/main/java', '.kt');
  const all = files.map(read).join('\n');
  const problems = [];
  for (const f of files) {
    for (const m of read(f).matchAll(/^import com\.animoon\.app\.([\w.]+)\.(\w+)$/gm)) {
      const [, pkg, name] = m;
      if (!new RegExp(`\\b(class|object|interface|fun|val|var|typealias)\\s+(\\w+\\.)?${name}\\b`).test(all)) problems.push(`${f}: import ...${pkg}.${name} has no declaration`);
    }
    for (const m of read(f).matchAll(/^import com\.animoon\.app\.(\w+)$/gm)) { if (!/^(R|BuildConfig)$/.test(m[1]) && !new RegExp(`\\b(class|object|fun)\\s+${m[1]}\\b`).test(all)) problems.push(`${f}: import ${m[1]} unresolved`); }
  }
  section('Kotlin project imports resolve', problems);
}

// ---------- 11. Backend SQL tables exist in schema ----------
{
  const schema = read('backend/db/schema.sql');
  const tables = new Set([...schema.matchAll(/CREATE TABLE IF NOT EXISTS (\w+)/g)].map((m) => m[1]));
  const ignore = new Set(['unnest', 'lateral', 'select', 'generate_series', 'jsonb_array_elements', 'json_agg']);
  const problems = [];
  for (const f of [...walk('backend/src', '.js'), ...walk('backend/scripts', '.js')]) {
    const raw = read(f);
    const src = raw.replace(/\/\*[\s\S]*?\*\//g, ' ').replace(/(^|[^:])\/\/.*$/gm, '$1'); // drop comments
    const ctes = new Set([...src.matchAll(/(?:\bWITH|,)\s+(\w+)\s+AS\s*\(/gi)].map((m) => m[1]));
    for (const m of src.matchAll(/\b(?:FROM|JOIN|INTO|UPDATE)\s+(\w+)/g)) {
      const t = m[1];
      if (/^[A-Z]/.test(t) || ignore.has(t.toLowerCase()) || tables.has(t) || ctes.has(t)) continue;
      const ctx = src.slice(Math.max(0, m.index - 3), m.index + 30);
      if (/^\s*(?:FROM|JOIN|INTO|UPDATE)\s+[a-z]$/.test(ctx)) continue;
      if (!/^(a|e|v|x|t|u|c|s|p|f|g|ag|r)$/.test(t) && !tables.has(t)) problems.push(`${f}: SQL references table "${t}" that is not in schema.sql`);
    }
    for (const m of src.matchAll(/(?:insert|update|remove)\('(\w+)'/g)) if (!tables.has(m[1])) problems.push(`${f}: helper uses unknown table ${m[1]}`);
  }
  section('Backend SQL only touches tables defined in schema.sql', problems, `${tables.size} tables`);
}

// ---------- 12. Gradle / build config sanity ----------
{
  const problems = [];
  const gradle = read('android/app/build.gradle.kts');
  if (!/versionCode = \d+/.test(gradle)) problems.push('versionCode missing');
  if (!read('android/gradle.properties').includes('API_BASE_URL=')) problems.push('API_BASE_URL missing in gradle.properties');
  if (!/media3-exoplayer:/.test(gradle) || !/coil-compose/.test(gradle) || !/retrofit/.test(gradle)) problems.push('a core dependency is missing');
  const wfDir = '.github/workflows';
  const wf = fs.existsSync(path.join(ROOT, wfDir)) ? fs.readdirSync(path.join(ROOT, wfDir)).map((f) => read(path.join(wfDir, f))).join('\n') : '';
  if (!wf.includes('assembleDebug') || !wf.includes('assembleRelease')) problems.push('workflow builds neither debug nor release');
  section('Build configuration (Gradle, workflow) is complete', problems);
}

console.log('\n' + report.join('\n'));
console.log(`\n${failures ? failures + ' problem(s) found' : 'All static checks passed'}`);
process.exit(failures ? 1 : 0);
