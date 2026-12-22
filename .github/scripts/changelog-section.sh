#!/usr/bin/env bash
# Prints the body of one version's section from a Keep a Changelog file:
# everything after the "## [<version>]" heading up to the next "## [" heading,
# with leading and trailing blank lines removed.
#
# Usage: changelog-section.sh <version> [changelog-file]
#   version         e.g. 1.4.0 (without the leading "v")
#   changelog-file  defaults to CHANGELOG.md
#
# Exits with status 1 if the section is missing or empty, so a release is
# never published without notes.
set -euo pipefail

version="${1:?usage: changelog-section.sh <version> [changelog-file]}"
file="${2:-CHANGELOG.md}"

# index() matches the heading literally, so the dots in the version are not
# regex wildcards ("1.4.0" must not match "1x4y0").
section="$(awk -v heading="## [${version}]" '
    index($0, heading) == 1 { found = 1; next }
    found && /^## \[/       { exit }
    found                   { print }
' "$file" | sed -e '/./,$!d' | sed -e ':a' -e '/^\n*$/{$d;N;ba' -e '}')"

if [ -z "${section//[[:space:]]/}" ]; then
    echo "No release notes for version ${version} in ${file}: the '## [${version}]' section is missing or empty." >&2
    exit 1
fi

printf '%s\n' "$section"
