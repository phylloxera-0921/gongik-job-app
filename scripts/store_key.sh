#!/bin/bash
# 스토어용 서명을 준비한다. 처음이면 새로 만들어 암호를 건 파일(store.keystore.enc)로 저장하고,
# 이미 있으면 그 파일의 암호를 푼다. 비밀번호는 GitHub Secrets의 STORE_PASSWORD이고 화면에 나오지 않는다
set -euo pipefail

if [ -z "${STORE_PASSWORD:-}" ]; then
  echo "::error::GitHub Secrets에 STORE_PASSWORD가 없어요. 먼저 넣어 주세요."
  exit 1
fi
if [ "${#STORE_PASSWORD}" -lt 20 ]; then
  echo "::error::STORE_PASSWORD가 너무 짧아요. 20글자 이상으로 바꿔 주세요."
  exit 1
fi

lock=(openssl enc -aes-256-cbc -pbkdf2 -iter 1000000 -salt -pass env:STORE_PASSWORD)
if [ -f store.keystore.enc ]; then
  "${lock[@]}" -d -in store.keystore.enc -out store.keystore 2> /dev/null \
    && keytool -list -keystore store.keystore -storepass:env STORE_PASSWORD -alias store > /dev/null 2>&1 \
    || { rm -f store.keystore; echo "::error::서명 파일을 열지 못했어요. STORE_PASSWORD가 처음과 다른 것 같아요."; exit 1; }
  echo "전에 만든 스토어용 서명을 써요."
else
  keytool -genkeypair -keystore store.keystore -storetype PKCS12 -storepass:env STORE_PASSWORD \
    -alias store -keyalg RSA -keysize 4096 -validity 10000 -dname "CN=gongikjob" > /dev/null 2>&1
  "${lock[@]}" -in store.keystore -out store.keystore.enc
  echo "스토어용 서명을 새로 만들었어요."
fi
