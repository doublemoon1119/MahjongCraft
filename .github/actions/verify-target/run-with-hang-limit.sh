#!/usr/bin/env bash
# Runs a build command and fails once it has run longer than a time limit.
#
# Usage: run-with-hang-limit.sh <limit in minutes> <command> [arguments...]
#
# The script checks every second whether the command has finished. A command seen finished before the limit
# returns its own exit status. A command not yet seen finished at the limit counts as stuck, and the script exits
# with status 1 whatever the command returns. For a command still running at that point the script also:
# - writes thread dumps to build/reports/hang/thread-dumps.txt, as a best effort within a fixed time: a JVM may
#   exit before attach, refuse attach or not answer in time, so the file can be incomplete or empty;
# - asks the command to stop, then kills it together with every Gradle daemon and worker after a grace period.
#   The Gradle daemon is not a child of the command, so the daemon and its workers are found by name; a hosted
#   runner runs this job only, so no other build's processes match;
# - prints the thread dumps, again within a fixed time.
# A diagnostic or cleanup step that does not finish in its time is killed with its process group and left behind
# without waiting for it. A process stuck in the kernel may outlive its signal; the job's own time limit, set in
# the workflow, ends the job in that case.
set -uo pipefail

dumps=build/reports/hang/thread-dumps.txt

if [[ "${1:-}" == "--dump-threads" ]]; then
  jcmd="${JAVA_HOME}/bin/jcmd"
  mkdir -p "$(dirname "${dumps}")"
  : > "${dumps}"
  pids=$("${jcmd}" -l 2> /dev/null | awk '$2 != "jdk.jcmd/sun.tools.jcmd.JCmd" { print $1 }')
  for pid in ${pids}; do
    echo "===== JVM ${pid}" >> "${dumps}"
    "${jcmd}" "${pid}" Thread.print >> "${dumps}" 2>&1
  done
  exit 0
fi

# Runs a command in its own process group in the background for at most the given number of seconds, then kills
# the group without waiting for it.
run_bounded() {
  local seconds=$1
  shift
  setsid "$@" &
  local pid=$!
  local end=$((SECONDS + seconds))
  while kill -0 "${pid}" 2> /dev/null && ((SECONDS < end)); do
    sleep 1
  done
  kill -KILL -- "-${pid}" 2> /dev/null
}

limit_minutes=$1
shift

"$@" &
build=$!
deadline=$((SECONDS + limit_minutes * 60))

while kill -0 "${build}" 2> /dev/null && ((SECONDS < deadline)); do
  sleep 1
done
observed=${SECONDS}

if kill -0 "${build}" 2> /dev/null; then
  echo "::error::The build was still running after ${limit_minutes} minutes and is stopped as stuck."
  run_bounded 180 bash "$0" --dump-threads

  kill -TERM "${build}" 2> /dev/null
  stop_deadline=$((SECONDS + 120))
  while kill -0 "${build}" 2> /dev/null && ((SECONDS < stop_deadline)); do
    sleep 1
  done
  kill -KILL "${build}" 2> /dev/null
  run_bounded 30 pkill -KILL -f 'GradleDaemon|GradleWorkerMain'

  run_bounded 60 cat "${dumps}"
  echo "::error::Best-effort thread dumps of the stuck build are in ${dumps}."
  exit 1
fi

wait "${build}"
status=$?
if ((observed >= deadline)); then
  echo "::error::The build was not seen finished within the ${limit_minutes}-minute limit and counts as stuck."
  exit 1
fi
exit "${status}"
