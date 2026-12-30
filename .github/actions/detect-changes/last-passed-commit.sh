#!/usr/bin/env bash
# Prints the commit of the latest run of a workflow that passed on a branch, or nothing when there is none or GitHub cannot be
# asked. Reads the runs through the GitHub CLI, which needs GH_TOKEN with the permission "actions: read".
#
# Usage: last-passed-commit.sh <repository> <workflow file name> <branch>
#
# Runs of pull requests do not count, because they test the merge with the base branch.
set -u

if [ -z "${1:-}" ] || [ -z "${2:-}" ] || [ -z "${3:-}" ]; then
  exit 0
fi
commit="$(
  gh api --method GET "repos/$1/actions/workflows/$2/runs" -f branch="$3" -f status=success -F per_page=50 \
    --jq '[.workflow_runs[] | select(.event == "push" or .event == "workflow_dispatch") | .head_sha][0] // empty' 2>/dev/null
)" || exit 0
if [[ "$commit" =~ ^[0-9a-f]{40}$ ]]; then
  echo "$commit"
fi
