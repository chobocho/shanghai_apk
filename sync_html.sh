#!/usr/bin/env bash
# sync_html.sh — GitHub 의 shanghai 를 받아 build.sh 로 빌드하고, release/index.html 을 에셋으로 복사한다.
# APK 를 빌드하면 Gradle 이 저절로 부른다(app/build.gradle.kts 의 syncGame). 혼자 돌려도 된다.
#
#   ./sync_html.sh                        GitHub 의 main 을 받는다. 사본은 .shanghai/ 에 둔다(커밋하지 않는다)
#   SHANGHAI_REF=<브랜치> ./sync_html.sh     다른 브랜치나 태그를 받는다
#   SHANGHAI_DIR=<폴더> ./sync_html.sh       받지 않고 이 PC 의 폴더를 있는 그대로 빌드한다 (푸시하기 전에 시험할 때)
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
URL="${SHANGHAI_URL:-https://github.com/chobocho/shanghai.git}"
REF="${SHANGHAI_REF:-main}"
DST="$SCRIPT_DIR/app/src/main/assets/shanghai.html"

if [ -n "${SHANGHAI_DIR:-}" ]; then
  DIR="$(cd "$SHANGHAI_DIR" && pwd)"
else
  DIR="$SCRIPT_DIR/.shanghai"
  # .git 이 없으면 git 이 위의 저장소(shanghai_apk)를 잡으므로 꼭 먼저 확인한다
  [ -e "$DIR/.git" ] || git init -q "$DIR"
  git -C "$DIR" fetch -q --depth 1 "$URL" "$REF"
  git -C "$DIR" checkout -q -f --detach FETCH_HEAD
  # build.sh 는 node_modules 가 아예 없을 때만 설치한다. 게임이 빌드 도구의 버전을 올렸으면 여기서 다시 맞춘다.
  if ! cmp -s "$DIR/package-lock.json" "$DIR/node_modules/.synced-lock"; then
    (cd "$DIR" && npm ci --no-audit --no-fund)
    cp "$DIR/package-lock.json" "$DIR/node_modules/.synced-lock"
  fi
fi

SRC="$DIR/release/index.html"
# 빌드가 실패했는데 옛 파일을 복사하는 일을 막으려고, 새로 만들어졌는지 시각으로 확인한다.
STAMP="$(mktemp)"; trap 'rm -f "$STAMP"' EXIT
(cd "$DIR" && bash build.sh)
[ -s "$SRC" ] && [ ! "$SRC" -ot "$STAMP" ] || { echo "[오류] $SRC 가 새로 만들어지지 않았습니다." >&2; exit 1; }
# 앱의 종료를 맡는 통로가 있는 게임인가 (shanghai 0.1.15 부터)
grep -q 'ShanghaiApp' "$SRC" || { echo "[오류] $SRC 에 앱의 통로(ShanghaiApp)가 없습니다." >&2; exit 1; }

mkdir -p "$(dirname "$DST")"
cp "$SRC" "$DST"
VERSION="$(sed -n "s/^export const VERSION = '\(.*\)';.*/\1/p" "$DIR/src/version.ts" | tr -d '\r')"
echo "[game] shanghai $VERSION ($(git -C "$DIR" rev-parse --short HEAD 2>/dev/null || echo '?')) -> app/src/main/assets/shanghai.html"
