#!/usr/bin/env bash
set -euo pipefail

REPOSITORY="mfxvvhdfvf-cloud/market-ai"
BRANCH="market-ai-release"
SOURCE_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"

for command in gh git cp grep tar; do
  command -v "$command" >/dev/null 2>&1 || {
    echo "Missing required command: $command" >&2
    exit 1
  }
done

if ! gh auth status >/dev/null 2>&1; then
  echo "Opening GitHub browser sign-in..."
  gh auth login --hostname github.com --web --git-protocol https
fi
ACCOUNT="$(gh api user --jq .login)"
if [[ "$ACCOUNT" != "mfxvvhdfvf-cloud" ]]; then
  echo "Authenticated as '$ACCOUNT'; expected 'mfxvvhdfvf-cloud'. No files were uploaded." >&2
  exit 1
fi

gh repo view "$REPOSITORY" >/dev/null
DEFAULT_BRANCH="$(gh repo view "$REPOSITORY" --json defaultBranchRef --jq '.defaultBranchRef.name')"
WORK_DIR="$(mktemp -d "${TMPDIR:-/tmp}/market-ai-publish.XXXXXX")"
trap 'rm -rf "$WORK_DIR"' EXIT

gh repo clone "$REPOSITORY" "$WORK_DIR/repo" -- -q
cd "$WORK_DIR/repo"
if git ls-remote --exit-code --heads origin "$BRANCH" >/dev/null 2>&1; then
  git fetch origin "$BRANCH:refs/remotes/origin/$BRANCH"
  git switch -C "$BRANCH" "origin/$BRANCH"
else
  git switch -c "$BRANCH" "origin/$DEFAULT_BRANCH"
fi

# Archive overlay excludes Git metadata so the destination clone's history/remotes stay intact.
tar -C "$SOURCE_DIR" --exclude='./.git' --exclude='./.git/*' -cf - . | tar -C "$WORK_DIR/repo" -xf -

git add -A
# The publisher overlays project files; it must never remove existing repository files.
if git diff --cached --name-status | grep -qE '^D[[:space:]]'; then
  echo "Refusing to publish: staged deletions were detected. No push was performed." >&2
  exit 1
fi
# Reject common secret and local-artifact paths even if a repository ignore rule changes.
if git diff --cached --name-only | grep -Ei '(^|/)(\.env($|\.)|.*\.(jks|keystore|db|sqlite3?)$|__pycache__|node_modules|\.next)(/|$)|\.pyc$|tsconfig\.tsbuildinfo$' | grep -qvE '(^|/)(\.env\.example|\.env\.local\.example)$'; then
  echo "Refusing to publish: a secret or generated artifact is staged. Review the worktree; no push was performed." >&2
  exit 1
fi
git diff --cached --check
if git diff --cached --quiet; then
  echo "No source changes to commit; branch is already current."
else
  git config user.name "$ACCOUNT"
  USER_ID="$(gh api user --jq .id)"
  git config user.email "${USER_ID}+${ACCOUNT}@users.noreply.github.com"
  git commit -m "Complete MARKET AI source and deployment workflows"
  git push -u origin "$BRANCH"
fi

echo "Published source to https://github.com/$REPOSITORY/tree/$BRANCH"
echo "GitHub Actions: https://github.com/$REPOSITORY/actions"
