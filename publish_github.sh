#!/usr/bin/env bash
# 一键发布到 GitHub Releases（需要 PAT：classic token 勾选 repo 权限）
# 用法： GH_TOKEN=ghp_xxx ./publish_github.sh [仓库名] [版本号]
set -e
ROOT=$(cd "$(dirname "$0")" && pwd)
REPO="${1:-Cici}"
VER="${2:-1.0.0}"
APK="$ROOT/dist/Cici-v$VER.apk"
TOKEN="${GH_TOKEN:-}"

if [ -z "$TOKEN" ]; then echo "缺少 GH_TOKEN"; exit 1; fi
if [ ! -f "$APK" ]; then echo "缺少产物：$APK"; exit 1; fi

API="https://api.github.com"
AUTH="Authorization: token $TOKEN"

LOGIN=$(curl -sS -H "$AUTH" "$API/user" | python3 -c 'import sys,json;print(json.load(sys.stdin)["login"])')
echo "账号：$LOGIN   仓库：$REPO"

# 1) 仓库不存在则创建
code=$(curl -sS -o /dev/null -w "%{http_code}" -H "$AUTH" "$API/repos/$LOGIN/$REPO")
if [ "$code" = "404" ]; then
  echo "[1/4] 创建仓库"
  curl -sS -X POST "$API/user/repos" -H "$AUTH" -H "Accept: application/vnd.github+json" \
    -d "{\"name\":\"$REPO\",\"description\":\"Cici — Dola 风格 AI 聊天 Android App（登录页 + 聊天页 + AI 问答）\",\"private\":false,\"has_issues\":true}" >/dev/null
else
  echo "[1/4] 仓库已存在，跳过创建"
fi

# 2) 推送源码
echo "[2/4] 推送源码"
cd "$ROOT"
if [ ! -d .git ]; then
  git init -q
  git checkout -q -b main
fi
cat > .gitignore <<'EOF'
build/
shots/
EOF
git add -A
git -c user.email="cici@local" -c user.name="Cici" commit -q -m "feat: Cici v$VER — 登录拦截页 + 聊天页 + AI 问答" || true
git remote remove origin 2>/dev/null || true
git remote add origin "https://x-access-token:$TOKEN@github.com/$LOGIN/$REPO.git"
git push -q -f origin main

# 3) 创建 Release
echo "[3/4] 创建 Release v$VER"
REL=$(curl -sS -X POST "$API/repos/$LOGIN/$REPO/releases" -H "$AUTH" -H "Accept: application/vnd.github+json" \
  -d "{\"tag_name\":\"v$VER\",\"name\":\"Cici v$VER\",\"body\":\"Cici Android 客户端 v$VER\\n\\n- 启动即登录拦截页（手机号/邮箱验证码、Apple 登录、扫码登录）\\n- 聊天页复刻 + AI 问答\\n- 已签名 APK，可直接安装\",\"draft\":false,\"prerelease\":false}")
RID=$(echo "$REL" | python3 -c 'import sys,json;print(json.load(sys.stdin).get("id",""))')
HTML=$(echo "$REL" | python3 -c 'import sys,json;print(json.load(sys.stdin).get("html_url",""))')

# tag 已存在时复用
if [ -z "$RID" ]; then
  RID=$(curl -sS -H "$AUTH" "$API/repos/$LOGIN/$REPO/releases/tags/v$VER" | python3 -c 'import sys,json;print(json.load(sys.stdin).get("id",""))')
  HTML=$(curl -sS -H "$AUTH" "$API/repos/$LOGIN/$REPO/releases/tags/v$VER" | python3 -c 'import sys,json;print(json.load(sys.stdin).get("html_url",""))')
fi
echo "release id=$RID"

# 4) 上传签名 APK
echo "[4/4] 上传 APK"
curl -sS -X POST "https://uploads.github.com/repos/$LOGIN/$REPO/releases/$RID/assets?name=Cici-v$VER.apk" \
  -H "$AUTH" -H "Content-Type: application/vnd.android.package-archive" \
  --data-binary @"$APK" >/dev/null

echo "完成：$HTML"
echo "直链：https://github.com/$LOGIN/$REPO/releases/download/v$VER/Cici-v$VER.apk"
