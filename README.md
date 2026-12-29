# Daily English

휴대폰과 태블릿에서 Day 1부터 실생활 영어를 순서대로 공부하는 Android 앱입니다. Android 8.0 이상을 지원합니다.

## 설치 및 연결

1. [GitHub Releases](https://github.com/chn0911/daily-english-app/releases/latest)에서 APK를 내려받아 설치합니다.
2. [GitHub Fine-grained personal access token 설정](https://github.com/settings/personal-access-tokens/new)에서 저장소를 `chn0911/daily-english`로 한정하고 `Contents` 권한을 `Read-only`로 설정한 토큰을 발급합니다.
3. 앱의 **GitHub 연결**에서 토큰을 입력합니다. 연결은 기기마다 한 번 필요합니다. 토큰이 만료되면 설정에서 교체합니다.

## 학습하기

- **이어서 학습**에서 완료 표시를 하지 않은 첫 Day를 시작하거나 이어서 풉니다. **전체 Day**는 공개된 교재를 Day 번호순으로 보여줍니다.
- 교재의 듣기·대화, 쉐도잉, 표현, 문법·발음, 실전 문제, 말하기, 정답·해설을 앱 화면에서 단계별로 읽습니다. 학습 단계 이름을 누르면 원하는 단계로 이동합니다.
- 실전 문제와 말하기 단계에서 답안을 입력하거나 S펜 필기 칸을 펼칩니다. 넓은 화면에서는 음원 재생과 자료 기능이 학습 내용 옆에 표시됩니다.
- 세트의 **오프라인 저장**으로 교재, 음원, 대본을 기기에 보관합니다. 답안, 학습 메모, 완료 표시와 학습 단계는 기기에 저장됩니다. 이전 버전에서 작성한 PDF 필기는 **이전 교재 필기**에서 열 수 있습니다.

앱을 열면 새 Day를 확인합니다. 백그라운드에서도 Android가 네트워크 작업을 허용할 때 주기적으로 확인합니다. 상단 새로고침을 누르면 확인 상태가 표시됩니다. 앱은 저장소의 PDF 본문을 기기에서 읽어 학습 화면을 만들며, 비공개 교재와 토큰은 배포 파일에 포함되지 않습니다.

## 빌드

JDK 17 및 Android SDK 35가 필요합니다.

```sh
./gradlew assembleDebug lintDebug
```

개발용 APK는 `app/build/outputs/apk/debug/app-debug.apk`에 생성됩니다. 배포본을 업데이트하려면 동일한 배포 서명 키로 릴리스 APK에 서명합니다.
