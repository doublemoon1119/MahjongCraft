# Correctness Principles

These principles apply to every change. They describe failures that recur when code is written only against
the bundled rules or the bundled client. The [review checklist](review-checklist.md) turns them into
questions to ask during review.

Documentation is only one line of defence. When a principle can be checked automatically, add a test or a
build check for it.

## Client input

- The server validates every value a client sends: identity, membership, permissions, the current turn or
  decision window, ranges, enumerated choices, lengths and request rates. Limits enforced by a screen are not
  validation, because a modified client can send anything the protocol accepts.
- Commands typed by a player are client input too.
- Every client-to-server channel has a test that sends an invalid request and checks that it is rejected
  without changing any state. Do not register a channel that no client uses.

## Visibility

- Before sending data, decide who receives it and whether each recipient may know it. Decide visibility in
  one place, where per-viewer data is built, instead of leaving fields out of individual messages.
- Hidden information includes concealed tiles and their order, upcoming wall tiles, private rule state, and
  choices that are not resolved yet. Broadcast a choice only after it takes effect; a choice that is
  superseded or rejected is never broadcast.
- Visibility covers every path: snapshots and events, world objects synced to nearby clients together with
  their positions and stable identities, spectators, reconnection, AI decision contexts, event listeners
  and history.
- Test visibility by building two situations whose hidden information differs while everything public is the
  same, then checking that an observer receives the same information in both across a sequence of actions.
  Values that are expected to differ, such as timestamps, may be ignored. Random IDs may be normalized, but
  only in a way that keeps their relationships: whether two messages refer to the same tile, when an ID
  changes, and which position it is linked to, because a stable ID can itself reveal hidden information. This
  is a regression guard, not proof that nothing leaks.
- Seat order, walls, tile IDs and dice come only from the round's `RoundRandomness`, which the server derives
  from the match seed with HMAC-SHA256. Never use system randomness or `Uuid.random()` for them. The seed
  stays in the authoritative game and the server save; it never enters table state, snapshots, network
  data, events, history or log output, and no screen or command shows it.

## Progress and failure

- A match never waits forever. Every state that waits for input has a way forward: a player decision, a
  timeout, an automatic fallback, or an explicit end.
- Automatic fallbacks are chosen from the actions that are legal at that moment and respect every rule
  constraint, such as a required discard.
- Never invent a result to keep a match going. When a rule offers an outcome it cannot settle, or the match
  cannot continue safely, end it with an explicit aborted result and a diagnostic. Do not treat the outcome
  as a pass, a draw or a zero score, and do not retry forever.
- Ending a match after a failure never ends the authoritative state twice, even when an earlier write
  already succeeded. Cleanup of players, timers, AI work and the table is safe to run again. Events and
  history follow their own delivery contracts; this principle does not promise delivery guarantees beyond
  them, for example across crashes, restarts or third-party side effects.

## Contracts

- A `suspend` function is safe to call from any thread. The layer that does the blocking work switches to a
  suitable dispatcher itself instead of asking its callers to. The dispatcher comes from outside, so that a platform
  or a test can choose it. Small internal helpers do not switch; the operation that uses them covers them. A function
  that only works on one thread, such as the Minecraft server thread, and cannot suspend says so in its KDoc.

- A contract states what its consumers rely on. When KDoc says a member is optional, may return null, or has a
  safe default, a test exercises that case through the real consumer and shows that the flow still works. When
  a consumer needs more than the KDoc promises, change the contract or the consumer; do not leave
  them disagreeing.
- Document purity, call counts, ordering and threading whenever a consumer depends on them.
- When a change makes something possible that other code relied on never happening, such as a value that now
  changes in the middle of a round or a second item where there was always exactly one, find and update every
  consumer that relied on it. Where code relies on such an assumption, state it in the KDoc or check it, so the
  next change that breaks it fails visibly.
- A cached copy of derived state names who updates it and when. Consumers must not depend on two updates
  happening to run in a particular order; either make the order part of the contract or compute from the
  current state.
- Offering an option and accepting it use the same capability check, so a player is never offered something
  the rules cannot accept. Acceptance still validates against the authoritative state at submission, because
  an offered option can expire through a timeout, another player's action or a change in the game. An expired
  choice is rejected safely and never leaves a flow waiting.

## Identifiers

- Use namespaced IDs whole. Do not build translation keys, asset paths, cache keys or `when` branches from the
  path alone, because two namespaces may use the same path.
- Registries validate namespaces and reject duplicates at registration.
- Keep registration IDs separate from translation keys. Presentation definitions explicitly map the complete
  ID to a translation key; do not infer third-party wording by stripping a namespace or replacing its separator.

## Extension points

- Design and review an extension point against the variety of real rules, not only the bundled ones: player
  counts, dealer rotation, claim priority, bonus tiles, tile exchanges, dice openings and scoring. That no
  bundled rule needs a capability yet is not a reason to leave it out.
- A third-party extension can do through public API whatever bundled content does, without copying
  internal code.
- When an extension point cannot express a known practice, record the gap and its consequences instead of
  documenting around it.

## Testability

- Keep decisions out of code that holds platform-native objects. Compute decisions from plain data such as
  IDs, positions and snapshots; the platform layer only reads native objects, calls the decision and applies
  its result. Test the decision with fakes instead of mocking platform classes.
- Every fix ships with a regression test for the behaviour it fixes.
- No test passes or fails depending on thread scheduling or machine speed:
  - An order the test relies on ("A happens before B") comes from a signal that the code under test or
    its fake produces, such as a latch, a deferred, a hook or a recorded event. Never from `delay`,
    `Thread.sleep` or a wait of some milliseconds.
  - A wall-clock limit never decides the result. Waits that must succeed have no deadline; a stuck test
    is reported by the hang limit around CI verification, with thread dumps. Where a contract bounds
    logical attempts, such as retries or rounds, the test asserts that bound instead.
  - To test an expiry, run the caller until it has registered its deadline, keep the competing
    completion blocked, advance through the deadline, run the work due at that instant, observe the
    result, and only then release the competitor. To test success, keep virtual time frozen until the
    caller has consumed the completion. Put competing events at different virtual times unless the
    test is about how ties are resolved.
  - A fake that blocks stays blocked until the test releases it, never after a time limit. Release it
    in `finally`, also when setup fails, wait for the released work to finish, and let worker
    exceptions reach the test. Shut down executors and threads only after their work has finished.
    Cancel or interrupt work only when that is the behaviour under test, and only after synchronizing
    with the code under test.
  - Prove that a thread waits on a lock or queue from the code under test, for example a queued-thread
    check or a waiter hook that neither blocks nor re-enters while the lock is held, not from
    `Thread.State`.
  - Check "X did not happen" only after every producer of X has finished or signalled that it can no
    longer produce X: joined, drained, or stepped on a test scheduler.
  - In-game autotests follow the same rules. Their waits (`waitUntil`, `awaitOutcome`) have no
    deadline; they end on the condition or when the world, connection or server they depend on goes
    away, and an open wait is listed in the run's pending-wait record. Time that must pass is counted
    in game ticks, so tick acceleration speeds it up. `waitUntil` gives up only after both the integrated
    server and the client have run its tick limit, because either side can lag behind the other. The `AutotestTimedWait` detekt rule rejects
    `delay`, `sleep` and `withTimeout` in autotest packages. An exception suppresses the rule on a
    declaration that owns only that wait and states why it decides no result: the wait loop's poll pause,
    and the pending-wait record's publication interval and its bounded wait when stopping.
  - Use `runTest` virtual time only when no real thread competes with a deadline in the case under test.
    When real threads can still post work, drive a separate `TestCoroutineScheduler` with
    `runCurrentUntil`, keeping virtual time frozen until the caller has observed the expected condition;
    the driving thread never blocks on work that needs the scheduler. `runTest`'s own wall-clock
    watchdog is disabled centrally; do not set `runTest(timeout = …)`.
- Production code reads time through an injected source whenever the value can reach a test result:
  `MonotonicClock` or tick clocks for game time, `Clock` for epoch timestamps, `TimeSource` for deadlines
  in blocking code, and the injected dispatcher for suspending delays and timeouts. The `DirectSystemTime`
  detekt rule rejects direct reads of system time (`System.nanoTime`, `Clock.System`,
  `TimeSource.Monotonic`, `LocalDateTime.now`, Minecraft's `Util.getMillis` and similar) in production
  code:
  - a parameter default may name a system clock, because callers and tests can pass another one;
  - only clock implementations read system time themselves, and they suppress the rule on that declaration;
  - debug tooling that measures real time for reports and stress runs reads it through
    `DebugRealTimeClock`.
