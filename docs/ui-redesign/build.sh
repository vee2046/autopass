#!/usr/bin/env bash
# AutoPass UI 重设计 v2 · 构建脚本
#   1) 把 tokens.css 注入 screens.html / index.html 的【第一个】<style> 块（保证 token 不漂移）
#   2) 用 Playwright 把 17 个屏幕渲染成 780×1688 的 PNG
#
# 依赖：node + playwright
#   npm i -D playwright && npx playwright install chromium
# 用法：
#   bash docs/ui-redesign/build.sh              # 同步 token + 重出 PNG
#   bash docs/ui-redesign/build.sh --tokens-only # 只同步 token，不开浏览器
set -euo pipefail

DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"

TOKENS_ONLY=0
for a in "$@"; do
  case "$a" in
    --tokens-only) TOKENS_ONLY=1 ;;
    *) echo "未知参数：$a" >&2; exit 2 ;;
  esac
done

echo "==> 同步 tokens.css"
python3 - "$DIR" <<'PY'
import sys, pathlib, re

d = pathlib.Path(sys.argv[1])
tok = (d / 'tokens.css').read_text(encoding='utf-8').strip() + '\n'

# 首个 <style> 块承载 token 与共享基础样式；第二个及之后的 <style> 块是各页面私有样式，勿动。
STYLE_RE = re.compile(r'(<style[^>]*>)(.*?)(</style>)', re.DOTALL)

for name in ('screens.html', 'index.html'):
    f = d / name
    if not f.exists():
        continue
    s = f.read_text(encoding='utf-8')

    m = STYLE_RE.search(s)
    if not m:
        raise SystemExit(f'{name}: 找不到 <style> 块')

    head, old, tail = m.group(1), m.group(2), m.group(3)
    if old.strip() == tok.strip():
        print(f'  {name}: 已是最新，跳过')
        continue

    s = s[:m.start()] + head + '\n' + tok + tail + s[m.end():]
    f.write_text(s, encoding='utf-8')
    print(f'  synced {name}')
PY

if [ "$TOKENS_ONLY" = "1" ]; then
  echo "==> 仅同步 token，跳过渲染（--tokens-only）"
  exit 0
fi

echo "==> 渲染 PNG"
node "$DIR/render.mjs"

echo "==> 完成：$DIR/screens/"
