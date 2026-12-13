# Razmera Locator — نسخة استرجاع كاملة

التطبيق «أين الزبونة؟» لأسماء الزباين في الكونتينرات، لمحمد خالد (Eslam Okasha Lingerie).
آخر نسخة منشورة: 2.0 (versionCode 11) — https://files.catbox.moe/hccmvw.apk
sha256: c09dc13ba0c6540b62b59622bec1ab6d8c7c327a0eb09b6660343f6b074bcf58

## اللي جوه
- `assets/` — التطبيق كله (index.html, app.js, style.css, sync.js, brand-logo.png, brand-mono.png, fonts/)
- `java/com/razmera/locator/MainActivity.java` — WebView + جسر الصوت (RECORD_AUDIO + RecognizerIntent ar-EG)
- `AndroidManifest.xml`, `res/` — الصلاحيات، الثيم، أيقونات adaptive
- `build.sh` — سكربت بناء كامل (javac → d8 → aapt2 → zipalign → apksigner)
- `keys/locator-release.jks` + `keys/keystore-password.txt` — **مفتاح التوقيع. من غيره أي نسخة جديدة مش هتتركب فوق القديمة.**
- `test/` — 6 ملفات اختبار Puppeteer (test, delete, import, voice, features, sync) + `rules.js` لفحص قواعد Firestore على السيرفر الحقيقي
- `tools/make_icons.py` — توليد أيقونات المشغل من `assets/brand-mono.png`
- `docs/backup-format.md`, `BUILD.md` — صيغة النسخة الاحتياطية وسجل كل نسخة
- ملفات JSON جاهزة للاستيراد + صورة اللوجو الأصلية + google-services.json

## البناء
محتاج JDK 17 وAndroid SDK build-tools 34 وplatform 34.

```bash
export JAVA_HOME_17=/path/to/jdk-17
export ANDROID_SDK=/path/to/android-sdk
cd razmera-locator
VERSION_CODE=12 VERSION_NAME=2.1 ./build.sh
```
الناتج: `Razmera-Locator-2.1.apk` في نفس المجلد.

**ثوابت ممنوع تتغير:**
- applicationId: `com.razmera.locator`
- keystore: `keys/locator-release.jks` (alias `locator`) — SHA-256 للشهادة `81b8c522f9711ee58f03e7eadd53ee19b9a843e6035f8e7adc8d25cb7e092308`
- versionCode لازم يزيد كل نسخة (آخر واحد 11)

## الاختبارات
```bash
cd test && npm install
node test.js && node delete.js && node import.js && node voice.js && node features.js && node sync.js
node shots.js     # سكرين شوت لكل شاشة في /downloads/apk-shots
node rules.js     # فحص قواعد Firestore على السيرفر الحقيقي
```

## المزامنة
- مشروع Firebase: `where-customer` (apiKey وproject id في `assets/sync.js`)
- مستند لكل كود متجر: `stores/{CODE}` فيه `payload` (JSON)، `rev`، `updatedAt`، `device`
- الطريق: REST مباشرة من الـWebView (Identity Toolkit للدخول المجهول + Firestore REST)، بدون SDK
- التطبيق بيعمل GET على المستند بالكود بس — مفيش list ولا query ولا listener
- القواعد المطلوب تلزيقها في Firestore:
```
rules_version = '2';
service cloud.firestore {
  match /databases/{database}/documents {
    match /stores/{code} {
      allow get: if request.auth != null;
      allow create, update: if request.auth != null;
      allow list, delete: if false;
    }
  }
}
```

## اللي لسه مفتوح
- القواعد الأضيق لسه ما اتلزقتش (آخر فحص: list/runQuery/delete بيرجعوا 200). بعد اللزق شغّل `node test/rules.js` ولازم يطلع ALL PASS.
- التطبيق ما اتركبش على تليفون حقيقي من عندنا؛ الشاشات متأكدة في Chrome بمقاس 390×844.
