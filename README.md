# shanghai_apk

[세계여행 마작(shanghai)](https://github.com/chobocho/shanghai) 웹 게임의 단일 파일 빌드
(`build.sh` → `release/index.html`)를 WebView 로 감싼 안드로이드 앱입니다.
구조는 [onecard_apk](https://github.com/chobocho/onecard_apk) 를 따릅니다.

| 항목 | 값 |
|------|----|
| 앱 버전 | 자동 (`0.1.0_G11.1` 형식, 아래 "버전" 절) |
| 내장 게임 | `app/src/main/assets/shanghai.html` (빌드할 때 최신으로 맞춤, 아래 "게임 싱크" 절) |
| 패키지명 | `com.chobocho.shanghai` |
| `compileSdk` / `targetSdk` | 37.2 / 37 (Android 17) |
| `minSdk` | 26 (Android 8.0) |
| 빌드 도구 | Gradle 9.9.3, AGP 9.5.3 (Kotlin 내장) |
| 권한 | `VIBRATE` 하나. 게임이 어디에도 접속하지 않으므로 `INTERNET` 은 넣지 않는다 |

## 빌드

JDK 17 이상과 Android SDK(플랫폼 37.2, 빌드 도구 37.0.0)가 필요합니다.
게임을 함께 빌드하므로 Node.js 와 Git(윈도우는 Git for Windows)도 필요합니다.
SDK 경로는 `ANDROID_HOME` 환경 변수나 `local.properties` 의 `sdk.dir` 로 지정합니다.

```bash
./gradlew assembleDebug     # 시험용 APK: app/build/outputs/apk/debug/ (패키지명 끝에 .debug 가 붙어 나란히 설치된다)
./gradlew assembleRelease   # APK: app/build/outputs/apk/release/shanghai-<버전명>-release.apk
./gradlew bundleRelease     # AAB(플레이 업로드용): app/build/outputs/bundle/release/shanghai-<버전명>-release.aab
```

## 게임 싱크

빌드할 때마다 게임을 최신으로 맞춥니다(`syncGame` → `sync_html.sh`):
GitHub 의 `shanghai`(main)를 `.shanghai/` 에 받기 → `build.sh` → `release/index.html` 을 `app/src/main/assets/shanghai.html` 로 복사.
이 저장소만 받으면 어느 PC 에서나 됩니다. 옆에 shanghai 폴더가 없어도 되고, 있어도 건드리지 않습니다. **푸시한 것만 들어갑니다.**

| 옵션 | 뜻 |
|------|----|
| `-PnoSync` | 싱크하지 않고 지금 들어 있는 `shanghai.html` 로 빌드 (인터넷이 없을 때) |
| `-PshanghaiRef=<브랜치>` | main 이 아닌 브랜치나 태그 |
| `-PshanghaiDir=<경로>` | 받지 않고 이 PC 의 폴더를 있는 그대로 빌드 (푸시하기 전에 시험할 때) |

- 빌드할 때 `[game] shanghai 0.1.15 (커밋) -> ...` 처럼 들어간 게임의 버전과 커밋이 출력됩니다
- 싱크나 게임 빌드가 실패하거나, 앱을 닫는 통로(`ShanghaiApp`, 0.1.15 부터)가 없는 게임이면 APK 빌드도 멈춥니다
- 게임은 이 저장소에서 고치지 않습니다. 릴리스 빌드 뒤에는 바뀐 `shanghai.html` 도 `versioninfo.properties` 와 함께 커밋합니다
- APK 없이 게임만 맞추려면 `./sync_html.sh`

## 버전

버전은 `app/build.gradle.kts` 가 자동으로 매기고, 상태는 `app/versioninfo.properties` 에 저장합니다(커밋 대상).

```
0.1.0_G11.3
│     ││└ 이번 달 릴리스 횟수 (0-9, A-Z)
│     │└─ 월 (1-9, A=10월, B=11월, C=12월)
│     └── 연도 (A=2021 … G=2027)
└──────── VERSION_HEADER (versioninfo.properties 에서 손으로 올림, Z 를 넘으면 끝자리가 자동으로 +1)
끝의 .3 은 마지막 릴리스 이후 빌드 횟수
```

| 실행한 것 | 바뀌는 값 |
|-----------|-----------|
| `assembleRelease`, `bundleRelease` | `versionCode` +1, 이번 달 릴리스 횟수 +1, 빌드 횟수는 0 으로 되돌림 |
| 그 밖의 빌드 (`assembleDebug`, `installDebug`, `build` 등) | 빌드 횟수 +1 |
| IDE 동기화, `clean`, `help` 등 | 없음 (파일을 건드리지 않음) |

태스크 이름은 줄이지 않고 써야 인식됩니다 (`bR` 같은 축약은 릴리스로 세지 않음).

## 릴리스 서명

저장소 루트에 `keystore.properties` 가 있으면 그 키로, 없으면 **디버그 키로** 서명합니다.
디버그 키로 서명한 것은 직접 설치는 되지만 구글 플레이에는 올릴 수 없고, 빌드 장비가 바뀌면 덮어쓰기 업데이트가 되지 않습니다.

업로드 키는 한 번만 만듭니다 (JDK 의 `keytool`).

```bash
keytool -genkeypair -v -keystore upload-keystore.jks -alias upload \
        -keyalg RSA -keysize 2048 -validity 10000
```

그다음 저장소 루트에 `keystore.properties` 를 만듭니다.

```properties
storeFile=upload-keystore.jks
storePassword=<키스토어 암호>
keyAlias=upload
keyPassword=<키 암호>
```

**이 저장소는 공개되어 있습니다.** 키와 암호, `local.properties`, 작업 기록(`history.html`)은 `.gitignore` 에 있어 커밋되지 않습니다.
키스토어 파일과 암호는 따로 안전한 곳에 백업해 두어야 합니다.

## 구조

```
app/src/main/
├── AndroidManifest.xml                      # 권한, 회전/폴드 전환 시 Activity 유지
├── assets/shanghai.html                     # 게임 본체 (JS·이미지·소리 인라인 단일 파일)
├── kotlin/com/chobocho/shanghai/MainActivity.kt  # 전체 화면 WebView, 뒤로 가기와 종료
└── res/                                     # 아이콘(적응형), 문자열, 테마
```

- 에셋은 `WebViewAssetLoader` 로 `https://appassets.androidplatform.net/assets/shanghai.html` 출처에서 제공합니다.
  `file://` 과 달리 안정적인 출처를 가지므로 localStorage(설정·별·기록·고른 캐릭터)가 그대로 동작합니다. 실제 네트워크는 쓰지 않습니다.
- 뒤로 가기는 `window.shanghaiBack()` 에 맡깁니다: 열린 창 닫기, 판이면 멈추기 → 닫을 것이 없으면 "게임을 종료할까요?" → 질문 중이면 종료.
- 질문에서 종료를 고르면 게임이 `ShanghaiApp.postMessage("exit")` 를 보내고 앱이 `finish()` 합니다.
  `ShanghaiApp` 은 우리 에셋 출처에만 주입합니다. 통로의 약속은 shanghai 의 `src/bridge.ts` 에 적혀 있습니다.
- 하던 판은 저장하지 않습니다(게임의 규칙). 다른 앱에 다녀오면 멈춰 있습니다.

## 아이콘

앱 아이콘은 게임의 로고에서 여권 두 권과 마작패 세 개를 떼어 만듭니다. 로고가 바뀌면 다시 굽습니다 (`pip install pillow`).

```bash
./sync_html.sh && python tools/make_app_icon.py     # res/mipmap-xxxhdpi/ 와 store/play_icon_512.png
```

## 개인정보처리방침

https://chobocho.tistory.com/2461617 (원본은 [store/privacy_policy.md](store/privacy_policy.md))
