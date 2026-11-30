# Animoon — دليل التشغيل والتحديث

```
animoon/
  backend/   Node.js + Express + PostgreSQL  (API + لوحة الإدارة في /admin)
  android/   Kotlin + Jetpack Compose        (التطبيق)
  .github/workflows/build-apk.yml            (بناء الـ APK تلقائياً)
```

## 1) تشغيل الـ Backend
```bash
cd backend
cp .env.example .env        # غيّر JWT_SECRET (نص عشوائي طويل) وADMIN_EMAIL وADMIN_PASSWORD
docker compose up --build   # يشغّل PostgreSQL + الـ API ويُنشئ الجداول وحساب المدير
```
- فحص: `http://SERVER:3000/health`
- لوحة الإدارة: `http://SERVER:3000/admin` (ادخل بحساب ADMIN_EMAIL)
- للإنتاج ضع الخادم خلف HTTPS (Nginx/Caddy). تطبيق release يتطلب https.

## 1.5) التحقق قبل الاعتماد
- ارفع المشروع إلى GitHub: يعمل تلقائياً **Verify** (PostgreSQL حقيقي + اختبار شامل للـ API) ويمكنك تشغيل **Build APK** يدوياً.
- محلياً بعد تشغيل الخادم: `cd backend && ADMIN_EMAIL=... ADMIN_PASSWORD=... npm run smoke`
- فحص الربط بين التطبيق والخادم واللوحة دون تشغيل شيء: `node tools/check-all.js`
- قائمة اختبار الجوال: `TEST_PLAN.md` — التقرير الكامل: `REPORT.md`

## 2) إضافة المحتوى
1. **استيراد تلقائي**: من اللوحة تبويب «استيراد البيانات» (أو `docker compose exec api npm run import -- seasons/now 3`). يبني لكل أنمي: المواسم، كل الحلقات (رقم/عنوان/تاريخ)، الشخصيات، التصنيفات. بيانات وصفية فقط بدون فيديو. يمكن تكراره بأمان.
   أو أضف يدوياً: **الأنميات ← إضافة**.
2. **الحلقات والمصادر**: لربط كل الحلقات دفعة واحدة استخدم «ربط مصادر دفعة واحدة» بقالب رابط (مثل `https://cdn.example.com/show/{season}/{episode2}/master.m3u8`)، أو أضف لكل حلقة **مصدر فيديو مرخّص** (HLS/DASH/MP4) مع توثيق الترخيص في حقل `license_note` (إلزامي)، وملفات الترجمة إن وُجدت.
3. أنمي يظهر في "أحدث الحلقات" فقط إذا كانت لحلقته مصدر فعّال.
4. عند إضافة حلقة يصل إشعار تلقائي لمن حفظ الأنمي في المفضلة أو المشاهدة لاحقاً.

## 3) بناء الـ APK (بدون Android Studio)
1. ارفع مجلد المشروع إلى مستودع GitHub خاص.
2. Settings ← Secrets and variables ← Actions ← **Variables** ← أضف `API_BASE_URL` = `https://your-domain/api/` (يجب أن ينتهي بـ `/api/`).
3. (لنسخة release موقّعة) أنشئ مفتاحاً مرة واحدة:
   `keytool -genkeypair -v -keystore release.jks -alias animoon -keyalg RSA -keysize 2048 -validity 10000`
   ثم أضف **Secrets**: `KEYSTORE_BASE64` (ناتج `base64 -w0 release.jks`) و`KEYSTORE_PASSWORD` و`KEY_ALIAS` و`KEY_PASSWORD`. احتفظ بالملف والكلمات في مكان آمن: ضياعها يمنع تحديث التطبيق لاحقاً.
   بدون هذه الأسرار يُبنى APK debug قابل للتثبيت للتجربة.
4. Actions ← **Build APK** ← Run workflow ← حمّل الملف من Artifacts (`animoon-apk`).

## 4) التحديث
- **الخادم:** `git pull && docker compose up -d --build` (الجداول تُحدَّث تلقائياً).
- **التطبيق:** ارفع `versionCode` في `android/app/build.gradle.kts`، ثم شغّل Build APK ووزّع الملف الجديد (نفس مفتاح التوقيع).
- **تغيير عنوان الخادم:** عدّل المتغير `API_BASE_URL` وأعد البناء.

## 5) الأداء والسعة
- الإعدادات: `PG_POOL_MAX` (حجم اتصالات القاعدة لكل نسخة)، `RATE_LIMIT` (طلبات/دقيقة لكل IP؛ شبكات الجوال تشارك IP واحداً بين مستخدمين كثر فارفعه عند الحاجة).
- الرئيسية والتصنيفات والتقويم والأخبار تُخزَّن مؤقتاً في الذاكرة (30-60 ثانية) وتُفرَّغ فور أي تعديل من اللوحة؛ عدّاد المشاهدات يُكتب دفعة كل 10 ثوانٍ.
- الفيديو لا يمر عبر خادمك: يُبثّ من روابط المصادر المرخّصة/الـ CDN الخاص بك.
- قبل الإطلاق اختبر الحمل (مثلاً k6 على `/api/home` و`/api/anime` و`/api/episodes/:id/play`) على نفس الخادم الذي ستستخدمه.
