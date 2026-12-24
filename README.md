# 공기업 채용 앱 (안드로이드, 시험용)

- 화면은 `app/src/main/assets/index.html`이에요. 웹(`gongik-job`)의 화면을 복사한 것이라, 웹을 고쳐도 앱은 바뀌지 않아요.
- 공고 파일은 웹사이트(https://phylloxera-0921.github.io/gongik-job/)에서 받아요. 앱은 공고를 직접 모으지 않아서 인증키가 필요 없어요.
- 앱 파일(APK)은 GitHub Actions의 "시험용 앱 만들기"가 만들고, Releases에 올려요.
- `app/test.keystore`는 시험용 서명이라 비밀이 아니에요. 스토어용 서명은 저장소에 넣지 않아요.
