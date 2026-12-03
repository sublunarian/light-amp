#!/usr/bin/env bash
#
# Refuse a release while a temporary log line is left in the code.
#
#   scripts/release-check.sh
#
# Lines tagged AmpTmp are instrumentation for one device test (see
# tool/docs/LOGGING.md) and never ship. Run it before tagging.
#
# Exit status: 0 when there are none, 1 when there are, 2 on misuse.

set -Eeuo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"

case "${1:-}" in
    -h|--help) sed -n '2,10p' "$0" | sed 's/^# \{0,1\}//'; exit 0 ;;
esac
[[ $# -eq 0 ]] || { echo "usage: $0" >&2; exit 2; }

if LEFT=$(grep -rn --include='*.kt' '"AmpTmp' "$ROOT/tool/src/main" | grep -Ev ':[0-9]+:[[:space:]]*(\*|//)'); then
    echo "!! temporary log lines are still in the code:" >&2
    echo "$LEFT" >&2
    exit 1
fi
echo "== code: no temporary log lines"
