# أين الزبونة؟ — مكتب إسلام عكاشة

تطبيق أندرويد بيقولك الزبونة في أنهي كونتينر، من غير ما تفتح الكونتينر أو تدوّر فيه.
اللوجو والاسم بتاع مكتب **إسلام عكاشة لينجيري**.

## الريبو فيه نسختين

| المجلد | إيه ده |
| --- | --- |
| `app-web/` | النسخة الحالية الشغالة (WebView + HTML/CSS/JS). آخر إصدار 2.6. |
| `app-native/` | إعادة الكتابة النيتف: Kotlin + Jetpack Compose + Material 3. |

## إزاي تبني

### النسخة الحالية
```bash
cd app-web
VERSION_CODE=18 VERSION_NAME=2.7 ./build.sh
```
محتاجة JDK 17 وAndroid SDK (build-tools 34.0.0 + platform android-34)، ومحتاجة مفتاح التوقيع (مش في الريبو):
- `keys/locator-release.jks`
- `keys/keystore-password.txt`

المسار الافتراضي `/downloads/keys/…`، وتقدر تغيّره بـ`KEYSTORE_PATH` و`KEYSTORE_PASS_FILE`.

### النسخة النيتف
```bash
cd app-native
JAVA_HOME=<jdk17> <gradle-8.7>/bin/gradle :app:assembleRelease
```
محتاجة JDK 17 + Android SDK 34 + Gradle 8.7. مسار التوقيع متسجّل في `app/build.gradle.kts`.

> اسم الحزمة التقني متسجّل في `app/build.gradle.kts` ولازم يفضل زي ما هو: هو اللي بيخلي التحديث يتسطّب فوق النسخة الموجودة من غير أيقونة تانية. مش اسم ظاهر للمستخدم.

## اللي مش في الريبو
- مفتاح التوقيع وكلمة سره.
- `local.properties` (مسار الـSDK على كل جهاز).
- أي توكنات أو مفاتيح Firebase خاصة.

## البيانات
- التخزين محلي بالكامل (Room في النسخة النيتف، localStorage في نسخة الويب).
- المزامنة اختيارية بكود متجر على Firestore (مشروع `where-customer`)، والقراءة والكتابة للمستخدم المسجّل بس.
- نسخة احتياطية على مساحة التليفون في `Download/Razmera/`.
