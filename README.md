# Daily English

휴대폰과 태블릿에서 날짜별 영어 교재를 풀고 자연 대화와 느린 쉐도잉을 들을 수 있는 Android 앱입니다. Android 8.0 이상을 지원합니다.

## 설치 및 연결

1. [GitHub Releases](https://github.com/chn0911/daily-english-app/releases/latest)에서 APK를 휴대폰이나 태블릿으로 내려받아 설치합니다.
2. [GitHub Fine-grained personal access token 설정](https://github.com/settings/personal-access-tokens/new)에서 저장소를 `chn0911/daily-english`로 한정하고 `Contents` 권한을 `Read-only`로 설정한 토큰을 발급합니다.
3. 앱 첫 화면의 **GitHub 연결**에서 토큰을 입력합니다. 기기마다 한 번 연결하면 됩니다. 만료되면 설정에서 새 토큰으로 바꿉니다.

## 학습하기

- **오늘의 학습**은 한국 시간의 학습지를 엽니다. 오늘 자료가 올라오기 전에는 가장 최근 날짜를 보여줍니다. **날짜별 자료**에서 지난 세트도 고를 수 있습니다.
- 학습지를 연 채 **자연 대화**와 **느린 쉐도잉**을 재생합니다. 휴대폰에서는 상단의 **자료**에서 영어 대본, 오프라인 저장, 학습 완료를 선택합니다. 넓은 화면에는 이 기능이 옆에 표시됩니다.
- 기본 펜 모드에서는 S펜으로 쓰고 손가락으로 이동하거나 두 손가락으로 확대합니다. 손가락 필기, 획 지우개, 실행 취소도 사용할 수 있습니다.
- **오프라인 저장**은 해당 세트의 교재, 음원, 대본을 기기에 보관합니다. 필기, 마지막 페이지, 완료 표시는 이 기기에 자동으로 저장됩니다.

앱을 열면 GitHub 자료를 확인하고, Android가 네트워크 작업을 허용하는 동안 백그라운드에서도 주기적으로 확인합니다. 화면 상단의 새로고침 버튼을 누르면 바로 확인합니다. 비공개 학습 자료와 토큰은 앱 배포 파일에 포함되지 않습니다.

## 빌드

JDK 17 및 Android SDK 35가 필요합니다.

```sh
./gradlew assembleDebug lintDebug
```

개발용 APK는 `app/build/outputs/apk/debug/app-debug.apk`에 생성됩니다. 배포본을 업데이트하려면 동일한 배포 서명 키로 릴리스 APK에 서명합니다.
