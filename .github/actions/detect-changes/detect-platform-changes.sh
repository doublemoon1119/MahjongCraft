#!/usr/bin/env bash
# Decides whether a change can affect one scope: the core modules or the modules of one platform. Prints "true" to verify the
# scope or "false" to skip it.
#
# Usage: detect-platform-changes.sh <scope> <base> <head>
#   scope  "core", or the name of a platform's folder under platform/, such as minecraft.
#   base   The commit to compare from; the comparison starts at the merge base of base and head.
#   head   The commit to compare to.
#
# A file belongs to platform <name> when it is in one of these folders; no list of platforms is kept:
# - platform/<name>/
# - mahjong-rules/<rule>/platform/<name>/
# - example/platform/<name>/
# Modified or added Markdown belongs to nothing, because no module uses it. The exceptions are any src/ folder,
# docs/tutorial/ and platform/minecraft/data-packs.md, which a test reads.
# Every other file is shared. The core never depends on a platform, and verifyModuleDependencies keeps platforms from depending on each other, so:
# - A shared file affects every scope.
# - A platform's file affects that platform only.
# No file that belongs to anything, a missing argument, a base that is not a commit, or any git failure prints "true".
# A path git has to quote does not match any folder above, so it counts as shared.
set -u

scope="${1:-}"
base="${2:-}"
head="${3:-}"

if [ -z "$scope" ] || [ -z "$base" ] || [ -z "$head" ]; then
  echo true
  exit 0
fi
# Without rename detection a moved file is listed at its old and its new place.
if ! changes="$(git diff --name-status --no-renames "${base}...${head}" 2>/dev/null)"; then
  echo true
  exit 0
fi

platform_folder='^(mahjong-rules/[^/]+/|example/)?platform/([^/]+)/.'
other_platform=false
while IFS=$'\t' read -r status path; do
  [ -n "$path" ] || continue
  case "$path" in
    src/* | */src/* | docs/tutorial/* | platform/minecraft/data-packs.md) ;;
    *.md) [ "$status" = D ] || continue ;;
  esac
  if [[ "$path" =~ $platform_folder ]] && [ "${BASH_REMATCH[2]}" != "$scope" ]; then
    other_platform=true
  else
    echo true
    exit 0
  fi
done <<< "$changes"

if [ "$other_platform" = true ]; then
  echo false
else
  echo true
fi
