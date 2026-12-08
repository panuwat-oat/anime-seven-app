#!/usr/bin/env bash
# Release both apps with the next version number if either repo has unreleased code.
# Run by .github/workflows/auto-publish.yml. DRY_RUN=1 prints the version and notes, then stops.
# Release notes: the commit's "Notes:" trailer (write it in Thai) or, without one, its feat/fix subject.
set -euo pipefail
A=panuwat-oat/anime-seven-app
D=panuwat-oat/anime-seven-desktop
W=$(mktemp -d)

unreleased() { # repo, pathspecs to leave out -> "trailer<TAB>subject" per commit since the latest release
  local repo=$1 dir=$W/${1#*/} last; shift
  git clone -q "https://github.com/$repo.git" "$dir"
  last=$(gh api "repos/$repo/releases/latest" --jq .tag_name)
  git -C "$dir" log --reverse --no-merges --invert-grep --grep='^chore: release' \
    --format='%(trailers:key=Notes,valueonly,separator=%x20)%x09%s' "$last..origin/master" -- . "$@"
}
# Keep these lists equal to paths-ignore in each repo's auto-publish.yml. The apps download the catalogs themselves.
unreleased $A ':!catalog' ':!docs' ':!tools' ':!.github' ':!*.md' ':!app/src/test' ':!app/src/main/assets/*.json' > "$W/log"
unreleased $D ':!docs' ':!tools' ':!.github' ':!*.md' ':!src-tauri/resources/*.json' >> "$W/log"
[ -s "$W/log" ] || { echo "nothing to release"; exit 0; }

NOTES=$(awk -F'\t' '{ n = $1; if (n == "" && $2 ~ /^(feat|fix|perf)/) { n = $2; sub(/^[a-z]+(\([^)]*\))?!?: */, "", n) }
  if (n != "" && !seen[n]++) print "- " n }' "$W/log")
NOTES=${NOTES:-- ปรับปรุงภายใน}
LAST=$(for r in $A $D; do gh release list -R $r -L 30 --json tagName --jq '.[].tagName'; done | sort -V | tail -1)
VER=$(awk -F. -v OFS=. '{ $3++; print }' <<< "${LAST#v}")
printf 'v%s\n%s\n' "$VER" "$NOTES"
[ -z "${DRY_RUN:-}" ] || exit 0

start() { # repo -> run id
  local since id; since=$(date -u +%Y-%m-%dT%H:%M:%SZ)
  gh workflow run publish.yml -R "$1" --ref master -f version="$VER" -f notes="$NOTES" >&2
  for _ in $(seq 20); do
    sleep 5
    id=$(gh run list -R "$1" -w publish.yml -e workflow_dispatch -L 5 --json databaseId,createdAt \
      --jq "[.[] | select(.createdAt >= \"$since\")][0].databaseId // empty")
    [ -z "$id" ] || { echo "$id"; return; }
  done
  echo "run did not appear in $1" >&2; return 1
}
passed() { # repo, run id. (gh run watch does not work with a fine-grained token.)
  echo "https://github.com/$1/actions/runs/$2"
  while :; do
    case $(gh api "repos/$1/actions/runs/$2" --jq '"\(.status) \(.conclusion)"' || true) in
      "completed success") return 0 ;;
      completed*) echo "FAILED: $1"; return 1 ;;
    esac
    sleep 30
  done
}

# Each side publishes itself as soon as it is built. Wait here only so the next run sees the new releases.
ok=1
RA=$(start $A) || ok=0
RD=$(start $D) || ok=0
[ -z "$RA" ] || passed $A "$RA" || ok=0
[ -z "$RD" ] || passed $D "$RD" || ok=0
[ $ok = 1 ]
