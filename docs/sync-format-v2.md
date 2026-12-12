# RSSSplat shared-file sync v2

Desktop v0.3.15-preview, Android v0.3.15-preview and Android Plus 1.0.2 use `rsssplat-sync/v2`. The Go desktop core (Linux, Windows and macOS) and native Android implementation share this policy.

## What happens to conflicting reading choices?

If you explicitly mark a story unread on your phone while a laptop reads it offline, **unread wins when those concurrent changes merge**. This preserves your reminder. Once the laptop receives the unread state, reading that story again supersedes it. Reopening an already-read story does not create another read edit. Explicit Mark unread records your intent even when the local story is already unread; folder and bulk unread actions do the same for their saved articles.

The policy tracks what each device has seen, rather than using wall-clock order. A later time on a laptop does not make its offline read outrank the phone's unread. Concurrent means neither edit has observed the other; it need not mean they happened at the same physical instant. A read made without receiving the reminder cannot clear that unseen reminder.

## Upgrade all devices first

Pause shared-file sync on your devices, update every desktop and Android installation, then reconnect them to the same file. For Plus, use 1.0.1 or newer. Older apps reject v2 and cannot participate until updated. Do not downgrade an upgraded installation and continue syncing.

On the first successful merge of a v1 file, the new app saves its exact original bytes locally before replacing it with v2. If the backup fails, the shared file is not upgraded. Desktop stores a content-addressed `sync-v1-<sha256>.json` in its data folder's `backups/` directory; macOS uses `~/Library/Application Support/RSSSplat/backups/`. Android keeps a private recovery copy under its app files in `sync-backups/`; this is not an exported backup and uninstalling or clearing app storage can remove it. Keep your own copy of the shared file before upgrading. Provider version history may offer additional recovery.

A v1 record imports as one already-resolved baseline with its existing causal context. The upgrade cannot recover unread choices previously discarded by the old policy. Recovery copies are historical inputs, not files to automatically reconnect to an active v2 group.

## Read register

Each record retains its existing `kind`, `key`, `value`, `clock`, `stamp` and `actor`. Read records add a nonempty `read_versions` array. Each element contains `actor`, `counter`, and boolean `value` (`true` is read). The `(actor, counter)` pair identifies an edit. Its counter equals that actor's entry in the record's vector `clock`. There is at most one active edit per actor, bounded by the existing 32-device limit. Actors keep monotonic counters and must not fork one identity into independently edited copies.

A local read/unread edit copies all observed context, advances its own device counter and replaces the active array with its one new edit. The clock retains knowledge of superseded edits. Default unread articles do not create edits until an explicit unread action or an actual state change. Opening a locally unread story records a read; reopening a locally read story does not.

To merge matching read records:

1. Join each actor's clock counter by maximum.
2. Retain an edit if both inputs contain it, or if its counter is greater than the other input's clock for that actor. Otherwise the other side has observed and superseded it.
3. Reject contradictory values for the same edit or an inconsistent empty frontier.
4. Resolve to read only when every retained active edit is read. Any active unread resolves to unread.

Keep the full context and active frontier after resolving. Collapsing the frontier to a single chosen boolean loses information needed for three-device merges. With valid histories, this join is commutative, associative and idempotent. A causally later read removes the unread it observed, and replaying the old unread cannot restore it. An additional unseen unread can still preserve a reminder.

`stamp` does not choose the read flag. Existing deterministic timestamp/actor/value ranking remains for non-read fields (stars, positions, subscription metadata and the last session), and for read metadata other than its resolved boolean. Read metadata ranking excludes that boolean so resolving a conflict cannot change its ranking in a later merge. Entries use the existing stable feed/GUID identity.

## Bounds, delivery and privacy

Both implementations validate format, identities, counters, frontier consistency and existing limits: 16 MiB, 100,000 records, 32 actors per record and bounded JSON nesting/text. v2 requires read frontiers; v1 must not supply them. Unknown formats are refused. New writes always use v2.

This changes conflict resolution after edits reach the merge. It does not make cloud file delivery atomic or discover separate provider conflict copies. Concurrent provider overwrites, delayed delivery, quota failures and revoked access can still require retry and checking provider history. Keep local reading data and provider copies until a successful sync. Real Google Drive/Dropbox providers, physical phones and every supported OS remain separate qualification scopes.

The file includes pseudonymous device identifiers, causal counters and active read choices alongside the existing shared reading metadata. No account, server, analytics, permission or payment system is added. Shared JSON and recovery copies contain private reading information; protect them with your device and provider access controls.

## Verification

Go tests exercise skewed clocks, observed reads, stale replays, every merge order and grouping for a three-device case, malformed v2 records and v1 conversion. A four-device randomized reference model compares bounded frontiers against full edit histories. SQLite integration checks explicit unread on an already-unread story, subsequent reading and no-op reopening. Android instrumentation also verifies bulk unread from a Read-only view: article IDs changed by the action remain in the sync journal after they stop matching the filter. The regression reproduces the missing edit in Android v0.3.14 and passes with v0.3.15. Android instrumentation runs Go-produced interoperability fixtures through the Java merger and actual native article storage, including original-byte recovery checks. Native Android output is also decoded and joined by Go.
