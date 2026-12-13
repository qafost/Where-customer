# أين الزبونة؟

تطبيق أندرويد لمكتب **إسلام عكاشة لينجيري**: بيقولك الزبونة في أنهي كونتينر، من غير ما تفتح الكونتينر أو تدوّر فيه.

## إيه اللي في الريبو

| المجلد | إيه ده |
| --- | --- |
| `app-web/` | النسخة الشغالة الحالية (WebView + HTML/CSS/JS). آخر إصدار 2.6. |
| `app-native/` | إعادة الكتابة النيتف: Kotlin + Jetpack Compose + Material 3 + Room + WorkManager. |

## إزاي تبني

### النسخة الحالية
```bash
cd app-web
VERSION_CODE=18 VERSION_NAME=2.7 ./build.sh
```
محتاجة JDK 17 + Android SDK 34، ومفتاح التوقيع (مش في الريبو):
`keys/locator-release.jks` و`keys/keystore-password.txt` — المسار الافتراضي `/downloads/keys/`، وتقدر تغيّره بـ`KEYSTORE_PATH` و`KEYSTORE_PASS_FILE`.

### النسخة النيتف
```bash
cd app-native
JAVA_HOME=<jdk17> <gradle-8.7>/bin/gradle :app:assembleRelease
```
محتاجة JDK 17 + Android SDK 34 + Gradle 8.7، ومفتاح التوقيع (مساره في `app/build.gradle.kts`).

> اسم الحزمة التقني لازم يفضل زي ما هو: هو اللي بيخلي التحديث يتسطّب فوق النسخة الموجودة من غير أيقونة تانية. مش اسم ظاهر للمستخدم.

## اللي مش في الريبو (لازم تجهزه بنفسك)

| الملف | إيه ده |
| --- | --- |
| `keys/locator-release.jks` + `keys/keystore-password.txt` | مفتاح التوقيع وكلمة سره |
| `keys/firebase.properties` | `apiKey=` و`project=` بتوع Firebase (النسخة النيتف) |
| `keys/firebase-api-key.txt` | مفتاح Firebase لنسخة الويب (`build.sh` بيقراه) |
| `keys/live-test.properties` | كود المتجر للاختبار المباشر (`code=`, `names=`, `containers=`, `sample=`) |

`app-native/local.properties` (مسار الـSDK) و`google-services*.json` كمان مش في الريبو.

> كود المتجر مش في الكود ولا في الاختبارات: هو مفتاح قراءة بيانات زبونات حقيقية، بيتكتب في التطبيق نفسه أو في `keys/live-test.properties` على جهازك بس. الاختبار المباشر بيتخطى نفسه لو الملف مش موجود.

## البيانات
- التخزين محلي بالكامل: Room في النسخة النيتف، localStorage في نسخة الويب.
- المزامنة اختيارية بكود متجر على Firestore (مشروع `where-customer`).
- نسخة احتياطية على مساحة التليفون في `Download/Razmera/`.
