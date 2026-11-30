(() => {
  const $ = (s, r = document) => r.querySelector(s);
  const esc = (v) => String(v ?? '').replace(/[&<>"']/g, (c) => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c]));
  const main = $('#main');
  let token = localStorage.getItem('adm_token');

  const compact = (o) => Object.fromEntries(Object.entries(o).filter(([, v]) => v !== null));
  const name = (a) => a.title_ar || a.title_en || a.title_jp || `#${a.id}`;
  const table = (heads, rows) =>
    `<table><thead><tr>${heads.map((h) => `<th>${h}</th>`).join('')}</tr></thead><tbody>${
      rows.length ? rows.map((r) => `<tr>${r.map((c) => `<td>${c}</td>`).join('')}</tr>`).join('') : `<tr><td colspan="${heads.length}" class="muted">لا توجد بيانات</td></tr>`
    }</tbody></table>`;
  const btn = (label, attrs, cls = '') => `<button class="sm ${cls}" ${attrs}>${label}</button>`;

  async function api(path, method = 'GET', body) {
    const res = await fetch('/api' + path, {
      method,
      headers: { 'Content-Type': 'application/json', ...(token ? { Authorization: 'Bearer ' + token } : {}) },
      body: body !== undefined ? JSON.stringify(body) : undefined,
    });
    if (res.status === 401 || res.status === 403) { logout(); throw new Error('انتهت الجلسة'); }
    if (!res.ok) { const e = await res.json().catch(() => ({})); throw new Error(e.error || `خطأ ${res.status}`); }
    return res.json();
  }

  function setAuthUI() { $('#login').hidden = !!token; $('#app').hidden = !token; }
  function logout() { token = null; localStorage.removeItem('adm_token'); setAuthUI(); }

  $('#login-form').addEventListener('submit', async (e) => {
    e.preventDefault();
    const f = new FormData(e.target);
    $('#login-err').textContent = '';
    const r = await fetch('/api/auth/login', {
      method: 'POST', headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ email: f.get('email'), password: f.get('password') }),
    });
    const d = await r.json().catch(() => ({}));
    if (!r.ok) { $('#login-err').textContent = 'بيانات الدخول غير صحيحة'; return; }
    if (d.user.role !== 'admin') { $('#login-err').textContent = 'هذا الحساب ليس مديراً'; return; }
    token = d.token; localStorage.setItem('adm_token', token); setAuthUI(); show('dashboard');
  });
  $('#logout').addEventListener('click', logout);
  $('#nav').addEventListener('click', (e) => { const b = e.target.closest('[data-view]'); if (b) show(b.dataset.view); });

  // ---------- generic form dialog ----------
  function openForm(title, fields, initial, onSubmit) {
    const dlg = document.createElement('dialog');
    dlg.innerHTML = `<form method="dialog"><h3>${esc(title)}</h3>` + fields.map((f) => {
      const v = initial ? initial[f.name] : undefined;
      let input;
      if (f.type === 'textarea') input = `<textarea name="${f.name}" rows="3">${esc(v)}</textarea>`;
      else if (f.type === 'checkbox') input = `<input type="checkbox" name="${f.name}" ${v ? 'checked' : ''}>`;
      else if (f.type === 'select') input = `<select name="${f.name}">${f.options.map((o) => `<option value="${esc(o)}" ${String(v ?? '') === o ? 'selected' : ''}>${esc(o || '—')}</option>`).join('')}</select>`;
      else input = `<input name="${f.name}" type="${f.type || 'text'}" value="${esc(v)}" ${f.required ? 'required' : ''}>`;
      return `<label>${esc(f.label)}${input}</label>`;
    }).join('') + `<div class="err" data-err></div><div class="row"><button type="submit">حفظ</button><button type="button" class="ghost" data-close>إلغاء</button></div></form>`;
    document.body.appendChild(dlg);
    dlg.showModal();
    dlg.addEventListener('close', () => dlg.remove());
    dlg.querySelector('[data-close]').onclick = () => dlg.close();
    dlg.querySelector('form').addEventListener('submit', async (e) => {
      e.preventDefault();
      const out = {};
      for (const f of fields) {
        const el = dlg.querySelector(`[name="${f.name}"]`);
        if (f.type === 'checkbox') out[f.name] = el.checked;
        else if (f.type === 'number') out[f.name] = el.value === '' ? null : Number(el.value);
        else out[f.name] = el.value.trim() === '' ? null : el.value.trim();
      }
      try { await onSubmit(out); dlg.close(); } catch (err) { dlg.querySelector('[data-err]').textContent = err.message; }
    });
    return dlg;
  }

  // ---------- views ----------
  const views = {};
  let current = 'dashboard';
  async function show(view, arg) {
    current = view;
    document.querySelectorAll('#nav [data-view]').forEach((b) => b.classList.toggle('active', b.dataset.view === view));
    main.onclick = null;
    main.innerHTML = '<p class="muted">جارٍ التحميل…</p>';
    try { await views[view](arg); } catch (e) { main.innerHTML = `<p class="err">${esc(e.message)}</p>`; }
  }

  views.dashboard = async () => {
    const s = await api('/admin/stats');
    const cards = [['المستخدمون', s.users], ['الأنميات', s.anime], ['الحلقات', s.episodes], ['المشاهدات', s.total_views], ['بلاغات مفتوحة', s.open_reports]];
    main.innerHTML = `<h2>لوحة المعلومات</h2><div class="cards">${cards.map(([l, v]) => `<div class="card"><b>${esc(v)}</b><span class="muted">${l}</span></div>`).join('')}</div>
      <h3>الأكثر مشاهدة</h3>` + table(['#', 'الأنمي', 'المشاهدات'], s.top_anime.map((a) => [a.id, esc(name(a)), a.views]));
  };

  const ANIME_FIELDS = [
    { name: 'title_ar', label: 'العنوان بالعربية' }, { name: 'title_en', label: 'العنوان بالإنجليزية' }, { name: 'title_jp', label: 'العنوان بالياباني' },
    { name: 'synopsis_ar', label: 'القصة بالعربية', type: 'textarea' }, { name: 'synopsis_en', label: 'القصة بالإنجليزية', type: 'textarea' },
    { name: 'poster_url', label: 'رابط البوستر' }, { name: 'banner_url', label: 'رابط البانر' },
    { name: 'year', label: 'السنة', type: 'number' }, { name: 'season', label: 'الموسم', type: 'select', options: ['', 'winter', 'spring', 'summer', 'fall'] },
    { name: 'status', label: 'الحالة', type: 'select', options: ['ongoing', 'completed', 'upcoming'] },
    { name: 'total_episodes', label: 'عدد الحلقات', type: 'number' }, { name: 'featured', label: 'مميز (يظهر في البانر)', type: 'checkbox' },
    { name: 'airing_weekday', label: 'يوم العرض (0=الأحد … 6=السبت)', type: 'number' }, { name: 'airing_time', label: 'وقت العرض (مثال 18:30)' },
    { name: 'genres', label: 'التصنيفات (slugs مفصولة بفاصلة، مثل action,comedy؛ فارغ = بدون تغيير)' },
  ];
  const prepAnime = (v) => { if (v.genres) v.genres = v.genres.split(',').map((s) => s.trim()).filter(Boolean); else delete v.genres; return v; };

  views.anime = async () => {
    const list = await api('/admin/anime');
    main.innerHTML = `<div class="bar"><h2>الأنميات (${list.length})</h2>${btn('+ إضافة أنمي', 'data-a="add"')}</div>` +
      table(['#', 'العنوان', 'الحالة', 'مميز', 'إجراءات'], list.map((a) => [a.id, esc(name(a)), esc(a.status), a.featured ? '★' : '',
        `<div class="row">${btn('تعديل', `data-a="edit" data-id="${a.id}"`)}${btn('الحلقات', `data-a="eps" data-id="${a.id}"`, 'ghost')}${btn('حذف', `data-a="del" data-id="${a.id}"`, 'danger')}</div>`]));
    main.onclick = async (e) => {
      const b = e.target.closest('[data-a]'); if (!b) return;
      const id = +b.dataset.id, a = list.find((x) => x.id === id);
      if (b.dataset.a === 'add') openForm('أنمي جديد', ANIME_FIELDS, { status: 'ongoing' }, async (v) => { await api('/admin/anime', 'POST', compact(prepAnime(v))); show('anime'); });
      if (b.dataset.a === 'edit') openForm('تعديل: ' + name(a), ANIME_FIELDS, a, async (v) => { await api('/admin/anime/' + id, 'PUT', prepAnime(v)); show('anime'); });
      if (b.dataset.a === 'eps') show('episodes', id);
      if (b.dataset.a === 'del' && confirm('حذف هذا الأنمي وكل حلقاته؟')) { await api('/admin/anime/' + id, 'DELETE'); show('anime'); }
    };
  };

  const EP_FIELDS = [
    { name: 'number', label: 'رقم الحلقة', type: 'number', required: true }, { name: 'season_number', label: 'رقم الموسم (افتراضي 1)', type: 'number' },
    { name: 'title', label: 'عنوان الحلقة' }, { name: 'thumbnail_url', label: 'رابط الصورة المصغرة' }, { name: 'duration_sec', label: 'المدة بالثواني', type: 'number' },
  ];
  const SRC_FIELDS = [
    { name: 'quality', label: 'الجودة (مثل 720p)', required: true }, { name: 'url', label: 'رابط الفيديو المرخّص', required: true },
    { name: 'kind', label: 'النوع', type: 'select', options: ['hls', 'dash', 'mp4'] }, { name: 'priority', label: 'الأولوية (الأعلى أولاً)', type: 'number' },
    { name: 'downloadable', label: 'يسمح بالتنزيل (mp4 فقط)', type: 'checkbox' },
    { name: 'license_note', label: 'توثيق الترخيص (إلزامي: مصدر الحق في البث)', type: 'textarea', required: true },
  ];
  const TPL_HINT = 'قالب الرابط — العناصر المتاحة: {episode} {episode2} (رقمان) {season} {anime_id} {episode_id}';
  const BULK_SRC_FIELDS = [
    { name: 'url_template', label: TPL_HINT + ' — مثال: https://cdn.example.com/show/{season}/{episode2}/master.m3u8', required: true },
    { name: 'quality', label: 'الجودة (مثل 720p)', required: true },
    { name: 'kind', label: 'النوع', type: 'select', options: ['hls', 'dash', 'mp4'] }, { name: 'priority', label: 'الأولوية', type: 'number' },
    { name: 'season_number', label: 'موسم محدد فقط (اتركه فارغاً لكل المواسم)', type: 'number' },
    { name: 'downloadable', label: 'يسمح بالتنزيل (mp4 فقط)', type: 'checkbox' },
    { name: 'license_note', label: 'توثيق الترخيص (إلزامي)', type: 'textarea', required: true },
  ];
  const BULK_SUB_FIELDS = [
    { name: 'url_template', label: TPL_HINT + ' — مثال: https://cdn.example.com/subs/{season}/{episode2}.ar.vtt', required: true },
    { name: 'lang', label: 'رمز اللغة', required: true }, { name: 'label', label: 'الاسم الظاهر' },
    { name: 'season_number', label: 'موسم محدد فقط (اختياري)', type: 'number' },
  ];
  const SUB_FIELDS = [
    { name: 'lang', label: 'رمز اللغة (ar / en)', required: true }, { name: 'label', label: 'الاسم الظاهر' }, { name: 'url', label: 'رابط ملف الترجمة (vtt/srt/ass)', required: true },
  ];

  views.episodes = async (animeId) => {
    if (!animeId) {
      const list = await api('/admin/anime');
      main.innerHTML = '<h2>الحلقات والمصادر</h2><p class="muted">اختر أنمي:</p>' + list.map((a) => `<button class="chip" data-id="${a.id}">${esc(name(a))}</button>`).join('');
      main.onclick = (e) => { const b = e.target.closest('[data-id]'); if (b) show('episodes', +b.dataset.id); };
      return;
    }
    const eps = await api(`/admin/anime/${animeId}/episodes`);
    main.innerHTML = `<div class="bar"><h2>حلقات الأنمي #${animeId}</h2><div class="row">${btn('← كل الأنميات', 'data-a="back"', 'ghost')}${btn('+ حلقة', 'data-a="add"')}${btn('ربط مصادر دفعة واحدة', 'data-a="bulksrc"')}${btn('ترجمات دفعة واحدة', 'data-a="bulksub"', 'ghost')}</div></div>
      <p class="muted">إضافة حلقة ترسل إشعاراً تلقائياً لمن حفظ الأنمي في المفضلة أو المشاهدة لاحقاً.</p>` +
      table(['الموسم', 'الحلقة', 'العنوان', 'إجراءات'], eps.map((x) => [x.season_number, x.number, esc(x.title), `<div class="row">${btn('المصادر والترجمات', `data-a="src" data-id="${x.id}"`)}${btn('حذف', `data-a="del" data-id="${x.id}"`, 'danger')}</div>`]));
    main.onclick = async (e) => {
      const b = e.target.closest('[data-a]'); if (!b) return;
      if (b.dataset.a === 'back') show('episodes');
      if (b.dataset.a === 'add') openForm('حلقة جديدة', EP_FIELDS, {}, async (v) => { await api('/admin/episodes', 'POST', compact({ ...v, anime_id: animeId })); show('episodes', animeId); });
      if (b.dataset.a === 'bulksrc') openForm('ربط مصادر مرخّصة لكل الحلقات', BULK_SRC_FIELDS, { kind: 'hls' }, async (v) => {
        const r = await api('/admin/sources/bulk', 'POST', compact({ ...v, anime_id: animeId }));
        alert(`تمت إضافة ${r.added} مصدراً من أصل ${r.episodes} حلقة`); show('episodes', animeId);
      });
      if (b.dataset.a === 'bulksub') openForm('ربط ملفات الترجمة لكل الحلقات', BULK_SUB_FIELDS, { lang: 'ar', label: 'العربية' }, async (v) => {
        const r = await api('/admin/subtitles/bulk', 'POST', compact({ ...v, anime_id: animeId }));
        alert(`تمت إضافة ${r.added} ترجمة من أصل ${r.episodes} حلقة`); show('episodes', animeId);
      });
      if (b.dataset.a === 'src') sourcesDialog(+b.dataset.id);
      if (b.dataset.a === 'del' && confirm('حذف الحلقة؟')) { await api('/admin/episodes/' + b.dataset.id, 'DELETE'); show('episodes', animeId); }
    };
  };

  async function sourcesDialog(epId) {
    const dlg = document.createElement('dialog');
    document.body.appendChild(dlg);
    dlg.addEventListener('close', () => dlg.remove());
    const render = async () => {
      const [src, subs] = await Promise.all([api(`/admin/episodes/${epId}/sources`), api(`/admin/episodes/${epId}/subtitles`)]);
      dlg.innerHTML = `<h3>مصادر الحلقة #${epId}</h3>
        <div class="row">${btn('+ مصدر فيديو', 'data-a="addsrc"')}${btn('+ ترجمة', 'data-a="addsub"')}${btn('إغلاق', 'data-a="close"', 'ghost')}</div>
        <h4>الفيديو</h4>` + table(['الجودة', 'النوع', 'تنزيل', 'الرابط', ''], src.map((s) => [esc(s.quality), esc(s.kind), s.downloadable ? '✓' : '', `<small>${esc(s.url)}</small>`, btn('حذف', `data-a="delsrc" data-id="${s.id}"`, 'danger')])) +
        '<h4>الترجمات</h4>' + table(['اللغة', 'الاسم', 'الرابط', ''], subs.map((s) => [esc(s.lang), esc(s.label), `<small>${esc(s.url)}</small>`, btn('حذف', `data-a="delsub" data-id="${s.id}"`, 'danger')]));
    };
    dlg.onclick = async (e) => {
      const b = e.target.closest('[data-a]'); if (!b) return;
      try {
        if (b.dataset.a === 'close') return dlg.close();
        if (b.dataset.a === 'addsrc') return openForm('مصدر فيديو مرخّص', SRC_FIELDS, { kind: 'hls' }, async (v) => { await api('/admin/sources', 'POST', compact({ ...v, episode_id: epId })); await render(); });
        if (b.dataset.a === 'addsub') return openForm('ترجمة', SUB_FIELDS, {}, async (v) => { await api('/admin/subtitles', 'POST', compact({ ...v, episode_id: epId })); await render(); });
        if (b.dataset.a === 'delsrc') await api('/admin/sources/' + b.dataset.id, 'DELETE');
        if (b.dataset.a === 'delsub') await api('/admin/subtitles/' + b.dataset.id, 'DELETE');
        await render();
      } catch (err) { alert(err.message); }
    };
    await render();
    dlg.showModal();
  }

  views.import = async () => {
    main.innerHTML = `<h2>استيراد الأنميات تلقائياً</h2>
      <p class="muted">يستورد من Jikan (بيانات MyAnimeList): العنوان والقصة والبوستر والتصنيفات، ويبني المواسم والحلقات (رقم + عنوان + تاريخ العرض) والشخصيات الرئيسية. لا يستورد أي فيديو؛ أضف المصادر المرخّصة بعد ذلك من «الحلقات والمصادر». السرعة نحو أنمي كل بضع ثوانٍ بسبب حدود Jikan، والاستيراد يعمل في الخلفية.</p>
      <form id="imp" style="max-width:520px">
        <label>المصدر<select name="endpoint"><option value="seasons/now">أنمي الموسم الحالي</option><option value="seasons/upcoming">القادم قريباً</option><option value="top/anime">الأعلى تقييماً (MyAnimeList)</option><option value="anime">بحث بالاسم (استخدم الحقل التالي)</option></select></label>
        <label>اسم للبحث (عند اختيار «بحث بالاسم»)<input name="q"></label>
        <label>عدد الصفحات (25 أنمي تقريباً لكل صفحة)<input name="pages" type="number" min="1" max="20" value="2"></label>
        <label>استيراد الحلقات<input type="checkbox" name="episodes" checked></label>
        <label>استيراد الشخصيات<input type="checkbox" name="characters" checked></label>
        <div class="err" id="imp-err"></div><button type="submit">ابدأ الاستيراد</button>
      </form>
      <h3>الحالة</h3><div id="imp-status" class="muted">—</div><pre id="imp-log" style="background:var(--panel);padding:12px;border-radius:12px;max-height:340px;overflow:auto;white-space:pre-wrap"></pre>`;
    const render = (s) => {
      $('#imp-status').textContent = `${s.running ? 'يعمل…' : 'متوقف'} — عناصر: ${s.done}/${s.total} — أنميات مستوردة: ${s.imported} — حلقات: ${s.episodes}${s.error ? ' — خطأ: ' + s.error : ''}`;
      $('#imp-log').textContent = (s.log || []).join('\n');
    };
    const poll = async () => {
      if (current !== 'import') return;
      try { const s = await api('/admin/import/status'); render(s); if (s.running) setTimeout(poll, 2000); } catch (e) { /* ignore */ }
    };
    $('#imp').addEventListener('submit', async (e) => {
      e.preventDefault();
      const f = e.target; $('#imp-err').textContent = '';
      try {
        await api('/admin/import', 'POST', { endpoint: f.endpoint.value, q: f.q.value.trim(), pages: Number(f.pages.value) || 1, episodes: f.episodes.checked, characters: f.characters.checked });
        poll();
      } catch (err) { $('#imp-err').textContent = err.message === 'import_already_running' ? 'استيراد آخر يعمل حالياً' : err.message; }
    });
    poll();
  };

  views.users = async () => {
    const list = await api('/admin/users');
    main.innerHTML = `<h2>المستخدمون (${list.length})</h2>` + table(['#', 'الاسم', 'البريد', 'الدور', 'تاريخ التسجيل', ''], list.map((u) => [u.id, esc(u.username), esc(u.email), esc(u.role), esc(String(u.created_at).slice(0, 10)),
      u.role === 'admin' ? '' : `<div class="row">${btn(u.banned ? 'إلغاء الحظر' : 'حظر', `data-a="ban" data-id="${u.id}" data-banned="${u.banned}"`, u.banned ? 'ghost' : 'danger')}${btn('حذف الحساب', `data-a="del" data-id="${u.id}"`, 'danger')}</div>`]));
    main.onclick = async (e) => {
      const b = e.target.closest('[data-a]'); if (!b) return;
      if (b.dataset.a === 'ban') await api(`/admin/users/${b.dataset.id}/ban`, 'PUT', { banned: b.dataset.banned !== 'true' });
      if (b.dataset.a === 'del') { if (!confirm('حذف الحساب وكل بياناته نهائياً؟')) return; await api('/admin/users/' + b.dataset.id, 'DELETE'); }
      show('users');
    };
  };

  views.comments = async () => {
    const [reports, comments] = await Promise.all([api('/admin/reports'), api('/admin/comments')]);
    main.innerHTML = `<h2>البلاغات المفتوحة (${reports.length})</h2>` +
      table(['التعليق', 'السبب', ''], reports.map((r) => [esc(r.comment_body || `حلقة #${r.episode_id}`), esc(r.reason),
        `<div class="row">${r.comment_id ? btn('إخفاء التعليق', `data-a="hide" data-id="${r.comment_id}" data-rid="${r.id}"`, 'danger') : ''}${btn('تم', `data-a="resolve" data-rid="${r.id}"`, 'ghost')}</div>`])) +
      `<h2>آخر التعليقات</h2>` + table(['المستخدم', 'التعليق', 'الحالة', ''], comments.map((c) => [esc(c.username), esc(c.body), c.hidden ? 'مخفي' : 'ظاهر',
        btn(c.hidden ? 'إظهار' : 'إخفاء', `data-a="toggle" data-id="${c.id}" data-hidden="${c.hidden}"`, c.hidden ? 'ghost' : 'danger')]));
    main.onclick = async (e) => {
      const b = e.target.closest('[data-a]'); if (!b) return;
      if (b.dataset.a === 'hide') { await api(`/admin/comments/${b.dataset.id}/hide`, 'PUT', { hidden: true }); await api(`/admin/reports/${b.dataset.rid}/resolve`, 'PUT', {}); }
      if (b.dataset.a === 'resolve') await api(`/admin/reports/${b.dataset.rid}/resolve`, 'PUT', {});
      if (b.dataset.a === 'toggle') await api(`/admin/comments/${b.dataset.id}/hide`, 'PUT', { hidden: b.dataset.hidden !== 'true' });
      show('comments');
    };
  };

  views.news = async () => {
    const list = await api('/news');
    main.innerHTML = `<div class="bar"><h2>الأخبار</h2>${btn('+ خبر', 'data-a="add"')}</div>` +
      table(['العنوان', 'التاريخ', ''], list.map((n) => [esc(n.title), esc(String(n.published_at).slice(0, 10)), btn('حذف', `data-a="del" data-id="${n.id}"`, 'danger')]));
    main.onclick = async (e) => {
      const b = e.target.closest('[data-a]'); if (!b) return;
      if (b.dataset.a === 'add') openForm('خبر جديد', [{ name: 'title', label: 'العنوان', required: true }, { name: 'body', label: 'النص', type: 'textarea' }, { name: 'image_url', label: 'رابط الصورة' }, { name: 'source_url', label: 'رابط المصدر' }], {}, async (v) => { await api('/admin/news', 'POST', compact(v)); show('news'); });
      if (b.dataset.a === 'del') { await api('/admin/news/' + b.dataset.id, 'DELETE'); show('news'); }
    };
  };

  views.notifications = async () => {
    main.innerHTML = `<h2>إرسال إشعار للجميع</h2><p class="muted">يظهر داخل التطبيق ويصل كتنبيه لمن فعّل الإشعارات.</p>
      <form id="nf" style="max-width:480px"><label>العنوان<input name="title" required></label><label>النص<textarea name="body" rows="3" required></textarea></label>
      <label>رقم الأنمي (اختياري، يفتح صفحته عند الضغط)<input name="anime_id" type="number"></label><div class="err" id="nf-msg"></div><button type="submit">إرسال</button></form>`;
    $('#nf').addEventListener('submit', async (e) => {
      e.preventDefault();
      const f = new FormData(e.target), body = { title: f.get('title'), body: f.get('body') };
      if (f.get('anime_id')) body.anime_id = Number(f.get('anime_id'));
      try { await api('/admin/notifications', 'POST', body); $('#nf-msg').textContent = 'تم الإرسال ✓'; e.target.reset(); } catch (err) { $('#nf-msg').textContent = err.message; }
    });
  };

  views.genres = async () => {
    const list = await api('/genres');
    main.innerHTML = `<div class="bar"><h2>التصنيفات</h2>${btn('+ تصنيف', 'data-a="add"')}</div>` +
      table(['slug', 'العربية', 'English', ''], list.map((g) => [esc(g.slug), esc(g.name_ar), esc(g.name_en), btn('حذف', `data-a="del" data-id="${g.id}"`, 'danger')]));
    main.onclick = async (e) => {
      const b = e.target.closest('[data-a]'); if (!b) return;
      if (b.dataset.a === 'add') openForm('تصنيف جديد', [{ name: 'slug', label: 'slug (إنجليزي صغير، مثل mecha)', required: true }, { name: 'name_ar', label: 'الاسم بالعربية', required: true }, { name: 'name_en', label: 'الاسم بالإنجليزية', required: true }], {}, async (v) => { await api('/admin/genres', 'POST', v); show('genres'); });
      if (b.dataset.a === 'del' && confirm('حذف التصنيف؟')) { await api('/admin/genres/' + b.dataset.id, 'DELETE'); show('genres'); }
    };
  };

  views.ads = async () => {
    const ads = await api('/settings/ads');
    main.innerHTML = `<h2>إعدادات الإعلانات</h2><p class="muted">تُحفظ هنا وتُقرأ من التطبيق عبر /api/settings/ads. عرض الإعلانات داخل التطبيق يحتاج ربط شبكة إعلانات (مثل AdMob) لاحقاً.</p>
      <form id="af" style="max-width:480px"><label>تفعيل الإعلانات<input type="checkbox" name="enabled" ${ads.enabled ? 'checked' : ''}></label>
      <label>Banner unit id<input name="banner_unit_id" value="${esc(ads.banner_unit_id)}"></label>
      <label>إعلان بيني كل N حلقة (0 = معطّل)<input name="interstitial_every_n_episodes" type="number" min="0" value="${esc(ads.interstitial_every_n_episodes ?? 0)}"></label>
      <div class="err" id="af-msg"></div><button type="submit">حفظ</button></form>`;
    $('#af').addEventListener('submit', async (e) => {
      e.preventDefault();
      const f = e.target;
      await api('/admin/settings/ads', 'PUT', { enabled: f.enabled.checked, banner_unit_id: f.banner_unit_id.value.trim(), interstitial_every_n_episodes: Number(f.interstitial_every_n_episodes.value) || 0 });
      $('#af-msg').textContent = 'تم الحفظ ✓';
    });
  };

  setAuthUI();
  if (token) show('dashboard');
})();
