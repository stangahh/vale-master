#!/usr/bin/env bash
# Opens an issue when the daily run fails, naming the failed jobs and any changed game IDs. While that issue
# stays open, later failures add nothing.
set -euo pipefail
title="Daily check failed"
open="$(gh issue list -R "$GITHUB_REPOSITORY" --state open --search "\"$title\" in:title" --json number --jq length)"
if [ "$open" != 0 ]; then
    echo "an issue is already open"
    exit 0
fi

body="$GITHUB_SERVER_URL/$GITHUB_REPOSITORY/actions/runs/$GITHUB_RUN_ID"$'\n'
while IFS=$'\t' read -r id name; do
    body+=$'\n'"Failed: $name"
    changes="$(gh api "repos/$GITHUB_REPOSITORY/actions/jobs/$id/logs" |
        grep -E 'gameval: |::error::|error: ' | sed -E 's/^[^ ]*Z //; s/^ +//' | head -40 || true)"
    [ -z "$changes" ] || body+=$'\n```\n'"$changes"$'\n```'
done < <(gh api "repos/$GITHUB_REPOSITORY/actions/runs/$GITHUB_RUN_ID/jobs" \
    --jq '.jobs[] | select(.conclusion == "failure") | [.id, .name] | @tsv')

gh issue create -R "$GITHUB_REPOSITORY" --title "$title" --body "$body"
