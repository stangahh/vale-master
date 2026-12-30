#!/usr/bin/env bash
# Every merge to main gets its own version, set from the version on main and the PR's Conventional Commit
# title. What the Plugin Hub has plays no part, so releases can be skipped.
#   .github/version.sh ["fix: PR title"]          set version= for this branch
#   .github/version.sh --check ["fix: PR title"]  fail if version= or the title is wrong
#   .github/version.sh --notes                    release notes since the Hub's commit
set -euo pipefail
cd "$(git rev-parse --show-toplevel)"

mode=set
case "${1:-}" in --check | --notes) mode="${1#--}"; shift ;; esac
title="${1:-}"
base="${BASE:-origin/main}"

if [ "$mode" = notes ]; then
    url=https://raw.githubusercontent.com/runelite/plugin-hub/master/plugins/vale-master
    pin="${HUB_PIN:-$(curl -fsS "$url" | sed -n 's/^commit=//p')}"
    git log --reverse --format=%s "$pin..HEAD" |
        { grep -E '^(feat|fix|perf)(\([^)]*\))?!?: ' || true; } |
        sed -E 's/^[a-z]+(\([^)]*\))?!?: //; s/ \(#[0-9]+\)$//; s/^./\U&/; s/^/- /'
    exit 0
fi

types='feat|fix|perf|refactor|docs|test|build|ci|chore|style|revert'
if [ -n "$title" ] && ! grep -qE "^($types)(\([a-z0-9-]+\))?!?: .+" <<<"$title"; then
    echo "title must look like 'fix: what changed for the player' (types: ${types//|/, })" >&2
    exit 1
fi

expected="$(git show "$base:runelite-plugin.properties" | sed -n 's/^version=//p')"

# With nothing to merge, as on main itself, the version stays.
if ! git diff --quiet "$base" -- || [ -n "$(git ls-files -o --exclude-standard)" ]; then
    subjects="$(git log --format=%s "$base..HEAD")"$'\n'"$title"
    IFS=. read -r major minor patch <<<"$expected"
    if grep -qE '^[a-z]+(\([^)]*\))?!: ' <<<"$subjects" && [ "$major" != 0 ]; then
        expected="$((major + 1)).0.0"
    elif grep -qE '^(feat(\([^)]*\))?!?|[a-z]+(\([^)]*\))?!): ' <<<"$subjects"; then
        expected="$major.$((minor + 1)).0"
    else
        expected="$major.$minor.$((patch + 1))"
    fi
fi

current="$(sed -n 's/^version=//p' runelite-plugin.properties)"
if [ "$mode" = set ]; then
    sed -i "s/^version=.*/version=$expected/" runelite-plugin.properties
    echo "version=$expected"
elif [ "$current" != "$expected" ]; then
    echo "version=$current should be $expected: run .github/version.sh \"<PR title>\"" >&2
    exit 1
else
    echo "version=$current is right"
fi
