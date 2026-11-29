#!/usr/bin/env bash
#
# 一键完成发版前的所有准备工作：
#   1. 登录 GitHub（gh auth login，只在第一次需要浏览器点一下）
#   2. 把签名密钥写进仓库的 Actions Secret
#   3. 打 tag 并推送，触发发版流水线
#   4. 盯着流水线跑完，把结果打印出来
#
#   ./scripts/setup-github-secrets.sh              # 只配 Secret
#   ./scripts/setup-github-secrets.sh --release    # 全套（配 Secret + 发版 + 等结果）
#
set -euo pipefail

REPO="${AUTOPASS_REPO:-$(git config --get remote.origin.url | sed -E 's#.*github.com[:/]+##; s#\.git$##')}"
BACKUP_DIR="${AUTOPASS_KEYSTORE_DIR:-$HOME/Documents/autopass-signing-backup}"
DO_RELEASE=0
[[ "${1:-}" == "--release" ]] && DO_RELEASE=1

say()  { printf '\033[1;34m==>\033[0m %s\n' "$*"; }
ok()   { printf '\033[1;32m  ✓\033[0m %s\n' "$*"; }
warn() { printf '\033[1;33m警告\033[0m %s\n' "$*" >&2; }
die()  { printf '\033[1;31m错误\033[0m %s\n' "$*" >&2; exit 1; }

# ---------------------------------------------------------------- 1. 登录
command -v gh >/dev/null 2>&1 || die "没找到 gh。安装：brew install gh"

if ! gh auth status >/dev/null 2>&1; then
  say "gh 还没登录，现在启动一次登录（浏览器里点一下授权即可，只需一次）"
  gh auth login --hostname github.com --git-protocol ssh --web \
    || gh auth login \
    || die "登录失败"
fi
gh auth status >/dev/null 2>&1 || die "gh 登录没成功"
ok "gh 已登录：$(gh api user --jq .login 2>/dev/null || echo '?')"

[[ -n "$REPO" ]] || die "认不出仓库名。可以用 AUTOPASS_REPO=owner/name 指定。"
say "仓库：$REPO"

# ------------------------------------------------------------ 2. 密钥与 Secret
PROPS="$BACKUP_DIR/keystore.properties"
JKS="$BACKUP_DIR/autopass.jks"
[[ -f "$PROPS" ]] || die "找不到 $PROPS（密钥备份目录不对，可用 AUTOPASS_KEYSTORE_DIR 指定）"
[[ -f "$JKS"  ]] || die "找不到 $JKS"

prop() { grep -E "^$1=" "$PROPS" | head -1 | cut -d= -f2-; }
STORE_PASSWORD="$(prop storePassword)"
KEY_ALIAS="$(prop keyAlias)"
KEY_PASSWORD="$(prop keyPassword)"
[[ -n "$STORE_PASSWORD" && -n "$KEY_ALIAS" && -n "$KEY_PASSWORD" ]] \
  || die "$PROPS 里缺少 storePassword / keyAlias / keyPassword"

say "写入 4 个 Actions Secret"
gh secret set KEYSTORE_BASE64 --repo "$REPO" < <(base64 -i "$JKS" | tr -d '\n')
gh secret set KEYSTORE_PASSWORD --repo "$REPO" --body "$STORE_PASSWORD"
gh secret set KEY_ALIAS         --repo "$REPO" --body "$KEY_ALIAS"
gh secret set KEY_PASSWORD      --repo "$REPO" --body "$KEY_PASSWORD"
ok "Secret 写入完成"
gh secret list --repo "$REPO" | sed 's/^/    /'

# ---------------------------------------------------------------- 3. 发版
if [[ $DO_RELEASE -ne 1 ]]; then
  cat <<EOF

  Secret 配好了。想发第一个版本时：

      ./scripts/setup-github-secrets.sh --release

EOF
  exit 0
fi

TAG="${AUTOPASS_TAG:-v$(sed -n 's/.*versionName = "\([^"]*\)".*/\1/p' app/build.gradle.kts | head -1)}"
TAG="${TAG:-v0.3.0}"
[[ "$TAG" == v* ]] || TAG="v$TAG"

say "推送发布 tag：$TAG"
git tag -f "$TAG"
git push origin "$TAG"
ok "tag 已推送，发版流水线已触发"

# ------------------------------------------------------------ 4. 等结果
say "等流水线跑完…"
RUN=""
for _ in $(seq 1 40); do
  sleep 5
  RUN=$(gh run list --repo "$REPO" --workflow release.yml --limit 1 \
        --json databaseId,status,conclusion,url \
        --jq '.[0] | "\(.databaseId) \(.status) \(.conclusion) \(.url)"' 2>/dev/null || true)
  [[ -n "$RUN" ]] && break
done
[[ -n "$RUN" ]] || { warn "没查到流水线记录，去 Actions 页面看"; exit 1; }

RID=$(echo "$RUN" | cut -d' ' -f1)
while :; do
  sleep 8
  LINE=$(gh run view "$RID" --repo "$REPO" --json status,conclusion \
         --jq '"\(.status) \(.conclusion)"' 2>/dev/null || echo "unknown unknown")
  STATUS=$(echo "$LINE" | cut -d' ' -f1)
  CONCLUSION=$(echo "$LINE" | cut -d' ' -f2)
  printf '\r  状态：%-12s %-10s' "$STATUS" "$CONCLUSION"
  case "$STATUS" in
    completed) echo; break ;;
    *) ;;
  esac
done

if [[ "$CONCLUSION" == "success" ]]; then
  ok "发版成功"
  gh release view "$TAG" --repo "$REPO" \
    --json url,assets --jq '"    release: \(.url)", (.assets[] | "    附件: \(.name)  \(.size) 字节")"' 2>/dev/null || true
  say "现在可以在 App 里点「检查更新」验证闭环"
else
  warn "发版失败，看日志：gh run view $RID --repo $REPO --log-failed"
  exit 1
fi
