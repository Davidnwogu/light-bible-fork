#!/usr/bin/env bash
# Creates (idempotently) a git worktree of light-sdk pinned to a tag and wires this repo's tool/ into it.
# Copy to <repo>/tool/scripts/ and set TAG and WORKTREE (or pass them as env vars).
set -euo pipefail

TAG="${LIGHT_SDK_TAG:-v0.4.7}"
LIGHT_SDK_DIR="${LIGHT_SDK_DIR:-$HOME/workspace/light-sdk}"
# One worktree per tool and tag: each worktree's :tool points at a single tool folder.
WORKTREE="${WORKTREE:-$HOME/workspace/light-sdk-$TAG-biblefork}"
REPO_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"

if [ ! -d "$WORKTREE" ]; then
  git -C "$LIGHT_SDK_DIR" fetch --tags
  git -C "$LIGHT_SDK_DIR" worktree add --detach "$WORKTREE" "$TAG"
fi

if [ "$(git -C "$WORKTREE" describe --tags --exact-match)" != "$TAG" ]; then
  echo "error: $WORKTREE is not at $TAG" >&2
  exit 1
fi

LINE="project(\":tool\").projectDir = file(\"$REPO_ROOT/tool\")"
if ! grep -qxF "$LINE" "$WORKTREE/settings.gradle.kts"; then
  if grep -q 'project(":tool").projectDir' "$WORKTREE/settings.gradle.kts"; then
    echo "error: $WORKTREE already points :tool at another folder; use a separate WORKTREE" >&2
    exit 1
  fi
  printf '\n%s\n' "$LINE" >> "$WORKTREE/settings.gradle.kts"
fi

# The shared text editor, built from its own repo as a module. Whatever is checked out there is used.
EDITOR_DIR="${LIGHT_TEXT_EDITOR_DIR:-$HOME/workspace/light-text-editor}"
if [ ! -f "$EDITOR_DIR/editor/build.gradle.kts" ]; then
  echo "error: the shared text editor isn't in $EDITOR_DIR; clone light-text-editor there or set LIGHT_TEXT_EDITOR_DIR" >&2
  exit 1
fi
EDITOR_DIR="$(cd "$EDITOR_DIR" && pwd)"
LINE="include(\":light-text-editor\"); project(\":light-text-editor\").projectDir = file(\"$EDITOR_DIR/editor\")"
if ! grep -qxF "$LINE" "$WORKTREE/settings.gradle.kts"; then
  # one line per worktree, so pointing at another folder replaces it
  SETTINGS="$(grep -vF '":light-text-editor"' "$WORKTREE/settings.gradle.kts")"
  printf '%s\n\n%s\n' "$SETTINGS" "$LINE" > "$WORKTREE/settings.gradle.kts"
fi
CHANGES=""
[ -z "$(git -C "$EDITOR_DIR" status --porcelain -- editor)" ] || CHANGES=", with uncommitted changes"
echo "light-text-editor: $(git -C "$EDITOR_DIR" log -1 --format='%h %s')$CHANGES" >&2
