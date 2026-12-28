#!/usr/bin/env bash
# Decides whether a change needs the self-tests of the CI scripts. Prints "true" to run them or "false" to skip them.
#
# Usage: detect-ci-changes.sh <base> <head>
#
# It prints "false" only when nothing under .github/ differs between the merge base of the two commits and <head>. Any git
# failure, such as a base that is missing, prints "true".
set -u

if [ -n "${1:-}" ] && [ -n "${2:-}" ] && git diff --quiet "$1...$2" -- ':/.github' 2>/dev/null; then
  echo false
else
  echo true
fi
