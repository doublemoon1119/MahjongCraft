#!/usr/bin/env bash
# Tests detect-changes.sh, detect-ci-changes.sh and detect-platform-changes.sh against a throwaway git repository, and
# last-passed-commit.sh against a stand-in for the GitHub CLI. Exits with a non-zero code when a case fails.
set -eu

script="$(cd "$(dirname "$0")" && pwd)/detect-changes.sh"
ci_script="$(dirname "$script")/detect-ci-changes.sh"
platform_script="$(dirname "$script")/detect-platform-changes.sh"
passed_script="$(dirname "$script")/last-passed-commit.sh"
repository="$(mktemp -d)"
trap 'rm -rf "$repository"' EXIT
cd "$repository"
git init --quiet
git config user.email "test@example.invalid"
git config user.name "Test"
git config commit.gpgsign false
git config core.autocrlf false

mkdir -p docs module/src/main/resources
echo "readme" > README.md
echo "guide" > docs/guide.md
echo "code" > module/Main.kt
echo "packaged" > module/src/main/resources/notes.md
git add --all
git commit --quiet --message "base"
base="$(git rev-parse HEAD)"

failures=0

# Commits the working tree on top of base, runs the script and compares the answer.
check() {
  local name="$1" expected="$2"
  git add --all
  git commit --quiet --allow-empty --message "$name"
  local actual
  actual="$("$script" "$base" "$(git rev-parse HEAD)")"
  if [ "$actual" = "$expected" ]; then
    echo "ok   $name"
  else
    echo "FAIL $name: expected $expected, got $actual"
    failures=$((failures + 1))
  fi
  git reset --quiet --hard "$base"
}

echo "changed" >> README.md
check "a modified Markdown file skips" false

echo "new" > docs/new.md
echo "changed" >> docs/guide.md
check "modified and added Markdown files skip" false

echo "changed" >> README.md
echo "changed" >> module/Main.kt
check "Markdown with code runs" true

echo "changed" >> module/src/main/resources/notes.md
check "Markdown under src runs" true

mkdir -p docs/tutorial
echo "code" > docs/tutorial/page.md
check "a tutorial page runs" true

mkdir -p platform/minecraft
echo "ids" > platform/minecraft/data-packs.md
check "the data pack guide runs" true

git rm --quiet docs/guide.md
check "a deleted Markdown file runs" true

git mv docs/guide.md docs/renamed.md
check "a renamed Markdown file runs" true

check "no changed file runs" true

actual="$("$script" "0000000000000000000000000000000000000000" "$base")"
[ "$actual" = true ] && echo "ok   an all-zero base runs" || { echo "FAIL an all-zero base: got $actual"; failures=$((failures + 1)); }

actual="$("$script" "1234567890123456789012345678901234567890" "$base")"
[ "$actual" = true ] && echo "ok   a missing base runs" || { echo "FAIL a missing base: got $actual"; failures=$((failures + 1)); }

actual="$("$script" "" "$base")"
[ "$actual" = true ] && echo "ok   an empty base runs" || { echo "FAIL an empty base: got $actual"; failures=$((failures + 1)); }

# A pull request compares from the merge base, so changes made on the base branch afterwards do not count.
git checkout --quiet -b feature
echo "changed" >> docs/guide.md
git commit --quiet --all --message "feature docs"
feature="$(git rev-parse HEAD)"
git checkout --quiet -
echo "changed" >> module/Main.kt
git commit --quiet --all --message "main code"
main="$(git rev-parse HEAD)"
actual="$("$script" "$main" "$feature" three-dot)"
[ "$actual" = false ] && echo "ok   a pull request with only Markdown skips" || { echo "FAIL a pull request with only Markdown: got $actual"; failures=$((failures + 1)); }

# Compares the answer of detect-ci-changes.sh for two commits.
check_ci() {
  local name="$1" expected="$2" actual
  actual="$("$ci_script" "$3" "$4")"
  if [ "$actual" = "$expected" ]; then
    echo "ok   $name"
  else
    echo "FAIL $name: expected $expected, got $actual"
    failures=$((failures + 1))
  fi
}

mkdir -p .github/scripts module/.github
echo "script" > .github/scripts/script.kts
git add --all
git commit --quiet --message "main script"
main="$(git rev-parse HEAD)"
check_ci "a change under .github runs the script tests" true "$base" "$main"
check_ci "changes under .github on the base branch afterwards do not count" false "$main" "$feature"
check_ci "the same commit skips the script tests" false "$main" "$main"

echo "changed" >> module/Main.kt
echo "other" > module/.github/file
git add --all
git commit --quiet --message "code"
check_ci "code alone skips the script tests" false "$main" "$(git rev-parse HEAD)"

git mv .github/scripts/script.kts module/script.kts
git commit --quiet --message "moved script"
check_ci "a file moved out of .github runs the script tests" true "$main" "$(git rev-parse HEAD)"
check_ci "a missing base runs the script tests" true "origin/missing" "$main"
check_ci "an empty base runs the script tests" true "" "$main"

# Changes the given files on top of main, and compares the answers of detect-platform-changes.sh for the core, the platform
# minecraft and another platform.
check_platforms() {
  local name="$1" expected="$2" actual="" scope path
  shift 2
  git checkout --quiet --detach "$main"
  for path in "$@"; do
    mkdir -p "$(dirname "$path")"
    echo "changed" >> "$path"
  done
  git add --all
  git commit --quiet --allow-empty --message "$name"
  for scope in core minecraft other; do
    actual="$actual$("$platform_script" "$scope" "$main" "$(git rev-parse HEAD)") "
  done
  if [ "$actual" = "$expected " ]; then
    echo "ok   $name"
  else
    echo "FAIL $name: expected $expected for core, minecraft and other, got $actual"
    failures=$((failures + 1))
  fi
}

check_platforms "one platform's files affect it alone" "false true false" \
  platform/minecraft/mod/src/main/Mod.kt mahjong-rules/riichi/platform/minecraft/common/build.gradle.kts example/platform/minecraft/v1/a.txt
check_platforms "another platform's files affect it alone" "false false true" platform/other/src/Main.kt
check_platforms "files of two platforms affect both" "false true true" platform/minecraft/a.kt platform/other/a.kt
check_platforms "a shared file affects every scope" "true true true" platform/minecraft/a.kt mahjong-logic/a.kt
check_platforms "a package named platform is shared" "true true true" mahjong-flow/common/src/main/room/platform/minecraft/Room.kt
check_platforms "a rule's package named platform is shared" "true true true" mahjong-rules/riichi/rule/src/platform/minecraft/Rule.kt
check_platforms "the settings of a platform's builds are shared" "true true true" gradle/platform/minecraft/v1/versions.toml
check_platforms "a file directly under platform is shared" "true true true" platform/settings.txt
check_platforms "a platform whose name only starts the same is another one" "false false false" platform/minecraft-extra/a.kt
check_platforms "Markdown beside a platform's files belongs to nothing" "false true false" platform/minecraft/a.kt docs/new.md platform/README.md
check_platforms "Markdown under src belongs to its module" "true true true" platform/minecraft/a.kt module/src/main/resources/notes.md
check_platforms "a tutorial page is shared" "true true true" platform/minecraft/a.kt docs/tutorial/page.md
check_platforms "the data pack guide belongs to its platform" "false true false" platform/minecraft/data-packs.md
check_platforms "Markdown alone affects every scope" "true true true" docs/new.md
check_platforms "no changed file affects every scope" "true true true"

# Compares the answer of detect-platform-changes.sh for the core.
check_core() {
  local name="$1" expected="$2" actual
  actual="$("$platform_script" core "$3" "$4")"
  if [ "$actual" = "$expected" ]; then
    echo "ok   $name"
  else
    echo "FAIL $name: expected $expected, got $actual"
    failures=$((failures + 1))
  fi
}

git checkout --quiet --detach "$main"
mkdir -p platform/minecraft
git mv module/Main.kt platform/minecraft/Main.kt
git commit --quiet --message "moved into a platform"
check_core "a shared file moved into a platform affects the core" true "$main" "$(git rev-parse HEAD)"

git checkout --quiet --detach "$main"
mkdir -p platform/minecraft
echo "code" > platform/minecraft/a.kt
git rm --quiet README.md
git add --all
git commit --quiet --message "deleted Markdown"
check_core "a deleted shared Markdown file affects the core" true "$main" "$(git rev-parse HEAD)"

git checkout --quiet --detach "$main"
echo "changed" >> module/Main.kt
git commit --quiet --all --message "shared first"
mkdir -p platform/minecraft
echo "code" > platform/minecraft/a.kt
git add --all
git commit --quiet --message "platform afterwards"
check_core "an earlier commit of the branch still counts" true "$main" "$(git rev-parse HEAD)"

git checkout --quiet --detach "$main"
mkdir -p platform/minecraft
echo "code" > platform/minecraft/a.kt
git add --all
git commit --quiet --message "platform branch"
branch="$(git rev-parse HEAD)"
git checkout --quiet --detach "$main"
echo "changed" >> module/Main.kt
git commit --quiet --all --message "main moved on"
check_core "shared changes on the base branch afterwards do not count" false "$(git rev-parse HEAD)" "$branch"
check_core "a missing base affects the core" true "origin/missing" "$branch"
check_core "an empty base affects the core" true "" "$branch"

# Runs last-passed-commit.sh with a GitHub CLI that prints the given answer and exits with the given code.
check_passed() {
  local name="$1" expected="$2" actual
  mkdir -p "$repository/bin"
  printf '#!/usr/bin/env bash\nprintf "%%s\\n" "%s"\nexit %s\n' "$3" "$4" > "$repository/bin/gh"
  chmod +x "$repository/bin/gh"
  actual="$(PATH="$repository/bin:$PATH" bash "$passed_script" owner/name ci.yml "${5-branch}")"
  if [ "$actual" = "$expected" ]; then
    echo "ok   $name"
  else
    echo "FAIL $name: expected '$expected', got '$actual'"
    failures=$((failures + 1))
  fi
}

check_passed "the commit that passed is printed" "$main" "$main" 0
check_passed "no run that passed prints nothing" "" "" 0
check_passed "a failed request prints nothing" "" "$main" 1
check_passed "an answer that is not a commit prints nothing" "" "Not Found" 0
check_passed "a missing branch prints nothing" "" "$main" 0 ""

# The changes of a run that did not pass count until a later run passes.
git checkout --quiet --detach "$main"
echo "changed" >> module/Main.kt
git commit --quiet --all --message "code whose run failed"
unverified="$(git rev-parse HEAD)"
echo "changed" >> README.md
git commit --quiet --all --message "Markdown afterwards"
actual="$("$script" "$main" "$(git rev-parse HEAD)") $("$script" "$unverified" "$(git rev-parse HEAD)")"
[ "$actual" = "true false" ] && echo "ok   Markdown after code runs until the code passed" || { echo "FAIL Markdown after code: got $actual"; failures=$((failures + 1)); }

if [ "$failures" -gt 0 ]; then
  echo "$failures case(s) failed"
  exit 1
fi
echo "All cases passed"
