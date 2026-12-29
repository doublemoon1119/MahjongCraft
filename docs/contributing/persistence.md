# Persistence

## Persistence Evolution

Every persisted format is versioned on its own. A single schema version must not be stretched to cover
unrelated formats: the authoritative Room/Game state, each platform storage surface, the configuration files,
and any future format each evolve separately.

Classify a format before changing it, and follow that class's compatibility strategy:

- **Authoritative and not rebuildable**: carries an explicit schema version and evolves through consecutive
  migrations, one per version step. Data from an unknown newer version, or a gap in the migration chain, is
  rejected loudly: the world still loads, the features that depend on the data are disabled for that session,
  every write to the empty state is refused, the original file is left untouched, and administrators are told
  which file failed, the likely cause and how to recover. Never treat state you cannot understand as
  empty state.
- **Owned by the player and must survive**: keep field names stable and keep reading the previous shape until
  a migration exists. Add a version field at the first change that alters the meaning of an existing field
  rather than in advance.
- **Rebuildable from authoritative state**: unreadable data is skipped and logged, never fatal. State that
  self heals must say in its code how it heals, so the choice to discard can be reviewed.
- **Transient presentation**: no long term migrations. Unknown or stale content is discarded safely and must
  never prevent the platform from starting up.

Before the first release, every format keeps its initial version: a structural change neither raises it nor
adds a migration. Development data that no longer matches the current format is still handled by its class's
strategy above, whether that is rejecting it, skipping it or rebuilding it. The versioning and migration rules
take effect from the first release onward.

Rules that apply to all of them:

- **Stored JSON never uses the network format.** Formats owned by the persistence format module encode and
  decode with its `persistenceJson`; platform-owned stored JSON, such as entity data, keeps its own fixed
  settings beside its codec. Network messages use `NetworkJson`, the only JSON format in the dependency
  container, and its settings must not shape stored data. Changing the settings of a stored format changes the
  data it writes.
- **Enums are persisted by name.** An ordinal silently changes meaning when the enum is reordered, which turns
  stored data into wrong data instead of missing data. Add a legacy reader only when compatibility with a
  released format is required.
- **Raise a version only for a real incompatibility**: a renamed, split, retyped, or re-meaning field. Adding
  a field that older defaults already cover is not a reason to raise it. Configuration files stay version free
  while field names and defaults keep them compatible.
- **Migrations stay consecutive.** Each migration converts exactly one version to the next; do not collapse
  several steps into one function, and do not skip versions.
- **Document the recovery path** where the format is loaded: what is rejected, what is skipped, and what
  restores the skipped data.

Upgrade chains share one shape, `ConsecutiveMigrations` in the persistence format module. It checks the whole
chain from the stored version before running any step, so a newer version or a missing step fails before data
is changed, and the error names the format. Stored JSON objects use `migrateJson`; Minecraft NBT uses the mod's
`migrateNbt`.

The SQLite history database uses the same shape at three levels, each with its own version:

- **The database** records its version in a version row. Opening an older file runs the SQL steps, the
  version update and a check of the resulting tables in one transaction, so a failure leaves the file as it
  was. A newer file, a missing step or an invalid version row is refused before anything is written.
- **Each pending event row** records its payload version. Rows are upgraded when read, so archiving and
  comparisons always see the current event. A row this build cannot read stays in the database and holds
  back only its own match.
- **Each archived replay row** records its storage version, which decides how the stored bytes are
  unpacked. A replay with an unknown version is reported as unreadable and kept unchanged.

Extensions version their own stored payloads. A persistence definition, such as a rule configuration or a tile
component, takes a `PersistenceDtoVersioning` with its current version and one JSON step per older version. The
registry writes the current version beside the payload, upgrades older payloads before decoding them, and
rejects newer ones with the type key in the error. Version 1 is not written, so a type that never changed
stores no version at all.

Platform storage details belong with the platform code that owns them, not here. Each platform decides how a
class is stored; this policy only fixes which class a format belongs to and how it may evolve.

## Format Contracts

Every module that owns a stored or network format commits a description of it, so a change to the format shows
up in review instead of in players' worlds or between mismatched clients and servers.

- **Structure files** (`<module>/format/*.format`) list each format's fields, their types and the constant
  keys and identifiers it uses. Their tests (`*FormatSnapshotTest`) render the current code and compare it with
  the committed file.
- **Golden samples** (`<module>/format/samples/`) are encoded examples of real data, such as an authoritative
  save, a history database or a network message. Their tests (`*FormatSampleTest`) check that today's code
  still reads each sample to the same value and writes the same bytes.
- **Updating**: when a change to a format is intended, run the module's `updateFormatContracts` task, for
  example `./gradlew :mahjong-format:mahjong-format-persistence:updateFormatContracts`, and commit the changed
  files with the change. Ordinary test runs never rewrite them. Files shared by several Minecraft targets are
  written only by the 1.21.1 target.
- **From the first release (0.4.0) on**, an incompatible change to a released authoritative format needs all
  of the following, as described under [Persistence Evolution](#persistence-evolution):
  - a version step and its migration;
  - the samples of the old version kept and frozen, so the migration is tested against real old data;
  - a CHANGELOG entry.

Compatible changes, such as a new field that older data's defaults already cover, and version-free player
configuration keep following the policy above; they need no version step and update the committed files.

### Saves from Released Versions

A sample that is rewritten with today's code only proves that today's code reads its own data. Add a test that
loads a save written by a released version in the same change that does either of the following:

- **Changes what a released authoritative save contains**, even when older saves still load. A field the older
  version never wrote falls back to its default, and the code that runs next has to cope with that.
- **Changes the game flow that continues from a loaded save**, even when the format stays the same.

Such a test works as follows:

- The save is written by the code of the released version, at the point the change affects, and committed under
  `<module>/format/samples/v<version>/`. It is never rewritten, also not by `updateFormatContracts`.
- The test loads the save with today's code and runs the behavior the change affects.
- For a match save, the test plays the match to its end and checks that it is not aborted and that no tile is
  lost or duplicated, as `ReleasedSaveSimulationTest` does.
- The test stays for as long as worlds from that version can be upgraded.

CI runs `verifyReleasedSaves`, which looks for the sample saves and replays of every Minecraft mod release that can
still be upgraded in the repository. When a current sample changes, it fails until the old one is kept, and prints the command that restores
it from the release tag. It cannot see a change of the game flow alone, so the second case above still needs review.

## Minecraft Version Upgrades

Players open worlds made with an older Minecraft version in a newer one, and MahjongCraft's data in them
must survive. This is a Minecraft upgrade, not a change of MahjongCraft's own formats, so it applies before
the first release too.

- **A newer version reads the worlds of every older supported version**, in the shape Minecraft's own
  upgrade leaves them. Only upgrading is supported, never downgrading.
- **Share a format across versions wherever Minecraft allows**, and split it only where Minecraft forces a
  difference. For example, from 1.20.5 on items keep their data in data components instead of NBT.
- **When the format differs, split it at the Minecraft version that changed it** and leave the older
  versions untouched:
  - The decision of when to convert old data, such as falling back to the old tag when an item's own
    component is empty, moving the value into the component and removing the tag, needs no Minecraft
    classes. It lives in code shared by every version, written and tested once.
  - The code that reads and writes the Minecraft format lives in the folder shared by every version of that
    format. The item component format starts at 1.20.5; within the supported range only 1.20.1 still uses
    item NBT. A shared folder for component versions is created when a second one is added, and the 1.21.1
    component code moves into it; until then it stays in the 1.21.1 module.
  - Conversion has to know where Minecraft's upgrade moves the data. When items became components in
    1.20.5, NBT that vanilla does not know moved unchanged into `minecraft:custom_data`. Every older version
    passes through that step, so the converter does not depend on which version a world comes from.
- **Every version before 1.20.5 stores an item field under the same name at the top level of the item
  NBT**, today `tile` for a tile's face and `denomination` for a scoring stick. A newly supported older
  version that stores them differently needs its own reader of the old shape.
- **Registry IDs of items, blocks, entities and data components stay the same across versions.** When one
  has to be renamed, register a mapping from the old name.
- **Each pair of adjacent supported versions has a world upgrade test**, plus one from the oldest to the
  newest supported version, since players may skip versions; not every combination. A target lists the
  targets it upgrades from under `upgrade-from` in its `targets.toml`, and adding a Minecraft version adds
  its upgrade tests. See the [world upgrade test](minecraft-build.md#world-upgrade-test).
- **Downgrading is not supported, but it must not crash or damage the world.** Authoritative state follows
  the rule for data from a newer version above: it is rejected, the dependent features are disabled, nothing
  is written back and administrators are told. Items opened in an older version lose their faces, the same
  as what happens to vanilla items. Documentation and release notes say that only upgrading is supported and
  to back up a world before downgrading.

## Values in Stored Data

Stored data is treated as data MahjongCraft wrote itself. Data that was edited by hand or damaged must
fail cleanly, but it does not have to stay playable, and loading does not have to catch every impossible
combination of values.

Only what can be checked from the stored data itself is rejected: a value outside its valid range, or
values that contradict each other. An edit that leaves the data consistent, such as moving a match to a
later round together with every value that depends on it, cannot be told apart from real play and is
loaded as that state. Detecting such edits would need integrity protection, such as a signature, which
stored data does not have.

Failing cleanly means:

- **On load**: the format's class strategy above applies, for example rejecting authoritative state with
  a diagnostic that names the file, the cause and the recovery.
- **At runtime**: a single request fails without changing state, or the match is aborted through the
  existing error flow. The server does not hang, loop or stay busy, and other matches keep running.
- **Before it is used**: a value must be rejected before it can be used as a valid result. A wrong value
  must not be paid into a score, change a match progression decision or reuse randomness, because aborting
  afterwards cannot undo that.

Place each check where it fits:

- A limit on a single value belongs in the type or constructor that holds it, for example the combo count
  and round limits of a table state or the riichi pot limit. A stored value outside the limit then fails
  to load.
- A relation between several stored values belongs where the state is restored. Prefer deriving one value
  from another over storing both.
- Arithmetic on scores and payments is checked where the rule computes it, since a limit on each input
  cannot cover every rule.
- Counters that only matter once they pass a threshold may stop at their limit. Scores, revisions and
  random sequence numbers keep their exact meaning and fail when they are exhausted.
