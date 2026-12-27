#!/usr/bin/env bash
set -euo pipefail
tag=${1:?Usage: release-notes.sh vX.Y.Z CHANGELOG.md}
file=${2:?Usage: release-notes.sh vX.Y.Z CHANGELOG.md}
awk -v tag="$tag" '
    /^# / { active = ($0 == "# " tag); if (active) found++; }
    active {
        print
        if ($0 !~ /^#/ && $0 !~ /^[[:space:]]*$/) {
            line = tolower($0)
            gsub(/^[[:space:]*_`>-]+|[[:space:]*_`<>.-]+$/, "", line)
            if (line !~ /^(todo|tbd|placeholder|待补充|待填写|暂无|\.\.\.)$/ && line != "") body = 1
        }
    }
    END { if (found != 1 || !body) { print "Missing or empty release notes for " tag > "/dev/stderr"; exit 1 } }
' "$file"
