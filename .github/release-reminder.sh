#!/usr/bin/env bash
# Fails when the Plugin Hub has disabled the plugin, or when the version in runelite-plugin.properties has been
# ahead of the Hub's for over 3 days.
set -euo pipefail
url="${HUB_URL:-https://raw.githubusercontent.com/runelite/plugin-hub/master/plugins/vale-master}"
hub="$(mktemp)"
status="$(curl -sS -o "$hub" -w '%{http_code}' "$url")"
if [ "$status" = 404 ]; then
    echo "not on the Plugin Hub yet"
    exit 0
fi
# 000 is a file:// URL, for testing
[ "$status" = 200 ] || [ "$status" = 000 ] || { echo "could not read the Hub file: HTTP $status"; exit 1; }

if grep -q '^disabled=' "$hub"; then
    echo "::error::the Plugin Hub has disabled this plugin: $(grep '^disabled=' "$hub")"
    exit 1
fi

version() { sed -n 's/^version=//p'; }
released="$(git show "$(sed -n 's/^commit=//p' "$hub"):runelite-plugin.properties" | version)"
current="$(version < runelite-plugin.properties)"
if [ "$released" = "$current" ]; then
    echo "the Hub is up to date at $current"
    exit 0
fi

days=$((($(date +%s) - $(git log -1 --format=%ct -G'^version=' -- runelite-plugin.properties)) / 86400))
echo "the Hub has $released, main has had $current for $days days"
if [ "$days" -ge 3 ]; then
    echo "::error::$current is not on the Plugin Hub: release it, or check on its open PR"
    exit 1
fi
