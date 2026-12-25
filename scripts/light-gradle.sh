#!/usr/bin/env bash
set -euo pipefail

root="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
sdk="$root/.light-sdk"
# Official Light SDK 0.4.7. Update deliberately, then rerun lint and tests.
revision=f42dc89cbe4bfcf8661b3bea8538708b7b311f74

if [[ ! -f "$root/gradle.properties" ]]; then
  echo 'Missing root gradle.properties: Light Dashboard requires it for build preflight.' >&2
  exit 1
fi

if [[ ! -d "$sdk/.git" ]]; then
  git init --quiet "$sdk"
  git -C "$sdk" remote add origin https://github.com/lightphone/light-sdk.git
fi
if [[ "$(git -C "$sdk" rev-parse HEAD 2>/dev/null || true)" != "$revision" ]]; then
  git -C "$sdk" fetch --quiet --depth 1 origin "$revision"
  if [[ -L "$sdk/tool" ]]; then
    rm "$sdk/tool"
    git -C "$sdk" restore --worktree tool
  fi
  git -C "$sdk" restore --worktree settings.gradle.kts 2>/dev/null || true # drop the editor line added below
  git -C "$sdk" checkout --quiet --detach FETCH_HEAD
fi
# Build our tool against unmodified upstream SDK/plugin/lint modules, just as
# Light's builder overlays tool/ onto its pinned SDK. Never copy the SDK into git.
if [[ ! -L "$sdk/tool" ]]; then
  rm -rf "$sdk/tool"
  ln -s ../tool "$sdk/tool"
fi
# The shared text editor is a module from its own private repo, so this only builds where that exists.
editor="${LIGHT_TEXT_EDITOR_DIR:-$HOME/workspace/light-text-editor}"
if [[ ! -f "$editor/editor/build.gradle.kts" ]]; then
  echo "Missing the shared text editor in $editor: clone light-text-editor there or set LIGHT_TEXT_EDITOR_DIR." >&2
  exit 1
fi
editor="$(cd "$editor" && pwd)"
git -C "$sdk" restore --worktree settings.gradle.kts
printf '\ninclude(":light-text-editor"); project(":light-text-editor").projectDir = file("%s/editor")\n' "$editor" >> "$sdk/settings.gradle.kts"
exec "$sdk/gradlew" -p "$sdk" -DlightSdk.toolOnly=true --no-daemon --max-workers=2 "$@"
