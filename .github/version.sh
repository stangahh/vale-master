#!/usr/bin/env bash
# The version follows from Conventional Commit titles since the commit the Plugin Hub builds.
#   .github/version.sh ["fix: PR title"]          set version= for this branch
#   .github/version.sh --check ["fix: PR title"]  fail if version= or the title is wrong
#   .github/version.sh --notes                    release notes since the Hub's commit
set -euo pipefail
cd "$(git rev-parse --show-toplevel)"

mode=set
case "${1:-}" in --check | --notes) mode="${1#--}"; shift ;; esac
title="${1:-}"
base="${BASE:-origin/main}"

url=https://raw.githubusercontent.com/runelite/plugin-hub/master/plugins/vale-master
pin="${HUB_PIN:-$(curl -fsS "$url" | sed -n 's/^commit=//p')}"

if [ "$mode" = notes ]; then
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

version() { sed -n 's/^version=//p'; }
released="$(git show "$pin:runelite-plugin.properties" | version)"
expected="$(git show "$base:runelite-plugin.properties" | version)"

# Only changes to what players download move the version.
if ! git diff --quiet "$pin" -- src/main icon.png || [ -n "$(git ls-files -o --exclude-standard src/main)" ]; then
    subjects="$(git log --format=%s "$pin..$base")"$'\n'"$title"
    IFS=. read -r major minor patch <<<"$released"
    if grep -qE '^[a-z]+(\([^)]*\))?!: ' <<<"$subjects" && [ "$major" != 0 ]; then
        next="$((major + 1)).0.0"
    elif grep -qE '^(feat(\([^)]*\))?!?|[a-z]+(\([^)]*\))?!): ' <<<"$subjects"; then
        next="$major.$((minor + 1)).0"
    else
        next="$major.$minor.$((patch + 1))"
    fi
    # a version already on main but not on the Hub is kept unless this change is bigger
    expected="$(printf '%s\n%s\n' "$expected" "$next" | sort -V | tail -1)"
fi

current="$(version <runelite-plugin.properties)"
if [ "$mode" = set ]; then
    sed -i "s/^version=.*/version=$expected/" runelite-plugin.properties
    echo "version=$expected (the Hub has $released)"
elif [ "$current" != "$expected" ]; then
    echo "version=$current should be $expected (the Hub has $released): run .github/version.sh \"<PR title>\"" >&2
    exit 1
else
    echo "version=$current is right (the Hub has $released)"
fi
