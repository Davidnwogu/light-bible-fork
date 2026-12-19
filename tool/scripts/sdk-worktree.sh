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
