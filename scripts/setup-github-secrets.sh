#!/usr/bin/env bash
#
# 一键把签名密钥写进 GitHub 仓库的 Actions Secrets，并（可选）打出第一个发布 tag。
#
#   ./scripts/setup-github-secrets.sh            # 只配 Secrets
#   ./scripts/setup-github-secrets.sh --release  # 配完 Secrets 并打 tag 触发发版
#
# 前提：已执行过 `gh auth login`（gh 是 GitHub 官方 CLI）。
#
set -euo pipefail

REPO="${AUTOPASS_REPO:-$(git config --get remote.origin.url | sed -E 's#.*github.com[:/]+##; s#\.git$##')}"
BACKUP_DIR="${AUTOPASS_KEYSTORE_DIR:-$HOME/Documents/autopass-signing-backup}"
DO_RELEASE=0
[[ "${1:-}" == "--release" ]] && DO_RELEASE=1

say()  { printf '\033[1;34m==>\033[0m %s\n' "$*"; }
warn() { printf '\033[1;33m警告\033[0m %s\n' "$*" >&2; }
die()  { printf '\033[1;31m错误\033[0m %s\n' "$*" >&2; exit 1; }

# ---------------------------------------------------------------- 前置检查
command -v gh >/dev/null 2>&1 || die "没找到 gh。安装：brew install gh"

if ! gh auth status >/dev/null 2>&1; then
  cat >&2 <<'EOF'

  gh 还没登录。先执行下面这条命令，按提示在浏览器里授权一次（只需一次）：

      gh auth login

  选 GitHub.com → SSH → 用浏览器确认。完成后重跑本脚本。

EOF
  exit 1
fi

[[ -n "$REPO" ]] || die "认不出仓库名。可以用 AUTOPASS_REPO=owner/name 指定。"
say "仓库：$REPO"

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

# ------------------------------------------------------------- 写入 Secrets
say "写入 4 个 Actions Secret"

gh secret set KEYSTORE_BASE64 --repo "$REPO" < <(base64 -i "$JKS" | tr -d '\n')
gh secret set KEYSTORE_PASSWORD --repo "$REPO" --body "$STORE_PASSWORD"
gh secret set KEY_ALIAS         --repo "$REPO" --body "$KEY_ALIAS"
gh secret set KEY_PASSWORD      --repo "$REPO" --body "$KEY_PASSWORD"

say "已写入："
gh secret list --repo "$REPO" | sed 's/^/    /'

# --------------------------------------------------------------- 打 tag 发版
if [[ $DO_RELEASE -eq 1 ]]; then
  TAG="${AUTOPASS_TAG:-$(git describe --tags --abbrev=0 2>/dev/null || echo v0.2.0)}"
  say "推送发布 tag：$TAG"
  git tag -f "$TAG"
  git push origin "$TAG"
  say "发版流水线已触发：https://github.com/$REPO/actions"
  say "等 CI 跑完后，App 内点「检查更新」就能看到新版本。"
else
  cat <<EOF

  Secrets 配好了。下一步（想发第一个版本时）：

      git tag -f v0.2.0 && git push origin v0.2.0

  或直接跑：./scripts/setup-github-secrets.sh --release

EOF
fi
