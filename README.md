# 공기업 채용 앱 (안드로이드)

- 화면은 `docs/index.html`이에요. 연습용 주소 https://phylloxera-0921.github.io/gongik-job-app/ 에서 먼저 확인하고, 앱에도 같은 파일이 들어가요.
- 웹(`gongik-job`)의 화면을 복사해서 시작했어요. 여기를 고쳐도 웹은 바뀌지 않아요.
- 공고 파일은 웹사이트(https://phylloxera-0921.github.io/gongik-job/)에서 받아요. 앱은 공고를 직접 모으지 않아서 인증키가 필요 없어요.
- 앱 파일(APK)은 GitHub Actions의 "시험용 앱 만들기"가 만들고, Releases에 올려요.
- `app/test.keystore`는 시험용 서명이라 비밀이 아니에요. 스토어용 서명은 암호를 건 파일(`store.keystore.enc`)로만 저장하고, 비밀번호는 GitHub Secrets의 `STORE_PASSWORD`에 있어요.
- 스토어에 올릴 글, 그림, 순서는 `store/README.md`에, 혼자 고치는 방법은 `이어서-고치기.md`에 있어요.

## 광고

첫 버전은 광고와 결제 없이 내기로 했어요. 그래서 광고는 **시험용 앱에만** 있고, 스토어용 앱(release)에는 광고 도구가 아예 안 들어가요.

- 공고 화면 맨 위에 배너(320x50)가 나와요. 설정에서는 안 나와요. 자리는 처음부터 비워 둬서 광고가 늦게 와도 공고가 밀리지 않아요.
- 구글 안내(support.google.com/admob/answer/6275335): 배너와 버튼 사이를 띄우고, 배너 자리를 미리 비워 두기.
- 전에 있던 전체 화면 광고는 커밋 `7b3b7bd`에 있어요.
- `app/src/debug`의 `Ads.java`가 광고, `app/src/release`의 `Ads.java`는 빈 파일이에요.

### 스토어용 앱에 넣을 때 할 일

- AdMob 계정을 만들고 진짜 광고 번호로 바꾸기. 시험할 때는 꼭 시험용 번호 쓰기.
- 확인할 것: 사업자등록과 세금, 통신판매업 신고, 건강보험, 스토어의 주소 공개, 구글 수수료, GitHub Pages 사용 조건.
- 개인정보처리방침 고치기, 스토어의 "광고 있음"과 데이터 보안 항목 적기.
- "광고 제거 2000원"과 "구매 복원"은 아직 없어요. 전에 만든 화면은 커밋 `bc3bebc`의 `docs/index.html`에 있어요. 결제 시험에는 Play Console 계정이 필요해요.

## 새 공고 알림

- 서버 없이 앱이 3시간쯤마다 공고 파일을 받아서, 전에 본 공고 번호와 비교해요 (`Alerts.java`, `AlertJob.java`). 휴대폰의 절전 때문에 늦어질 수 있어요.
- 어떤 공고를 알릴지는 `NewJobs.java`가 골라요. 화면의 목록과 규칙이 같아야 하니, `docs/index.html`의 규칙을 바꾸면 같이 바꿔야 해요.
