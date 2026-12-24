"""docs/index.html의 개인정보처리방침으로 웹 페이지(docs/privacy.html)를 만든다. 스토어에 이 주소를 적는다.

내용은 index.html에서만 고치고, 고친 뒤에 python3 scripts/make_privacy.py 를 돌린다.
"""
import re
from pathlib import Path

docs = Path(__file__).resolve().parent.parent / "docs"
page = (docs / "index.html").read_text(encoding="utf-8")
body = re.search(r'id="page-privacy".*?<div class="group document">\n(.*?)\n      </div>\n    </div>', page, re.S).group(1)
# 광고 설명은 시험용 앱에만 있는 것이라 뺀다
body = re.sub(r' *<div id="privacy-ads" hidden>.*?</div>\n', "", body, flags=re.S)
body = re.sub(r'<span id="privacy-no-ads">(.*?)</span>', r"\1", body)
body = body.replace("이 화면에", "이 페이지와 앱에").replace("<h3>", "<h2>").replace("</h3>", "</h2>")
body = re.sub(r"^ {8}", "  ", body, flags=re.M)
(docs / "privacy.html").write_text(f"""<!DOCTYPE html>
<html lang="ko">
<head>
  <meta charset="utf-8">
  <meta name="viewport" content="width=device-width, initial-scale=1">
  <title>공기업 채용 - 개인정보처리방침</title>
  <style>
    :root {{ color-scheme: light dark; }}
    body {{ max-width: 640px; margin: 0 auto; padding: 24px 20px 48px; font: 16px/1.7 system-ui, sans-serif; word-break: keep-all; }}
    h1 {{ font-size: 22px; }}
    h2 {{ margin: 24px 0 4px; font-size: 17px; }}
    p, ul {{ margin: 4px 0; }}
    ul {{ padding-left: 20px; }}
  </style>
</head>
<body>
  <h1>공기업 채용 앱 개인정보처리방침</h1>
{body}
</body>
</html>
""", encoding="utf-8")
