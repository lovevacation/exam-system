#!/bin/sh
set -eu
cd "$(dirname "$0")/.."
raw="$(mktemp)"
trap 'rm -f "$raw"' EXIT
"${EXAM_MAVEN:-./mvnw}" -Popenapi -Dtest=OpenApiExportTest -Dsurefire.failIfNoSpecifiedTests=false "-Dexam.openapi.output=$raw" test
python3 scripts/format-openapi.py "$raw" "${1:-doc/api/openapi.json}"
