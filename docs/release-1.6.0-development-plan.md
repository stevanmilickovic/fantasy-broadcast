# Release 1.6.0 development plan

Status: step 1 product decisions confirmed; steps 2–5 and 7 implemented and locally verified.
Step 6 (AdSense) is deferred beyond 1.6.0 to a later, unspecified version.
Steps 8–12 remain planned; the modular cup assembly menu (step 8) is next.
Version 1.6.0 has not been released.

Based on the [release requirements](release-1.6.0-plan.md). Outstanding product
choices below remain decisions to resolve before their dependent implementation.

Throughout development, **Free retains live broadcasts, live league standings and
matchups, chat, and existing image exports**. Existing privacy, membership checks, operational suspensions,
and chat rate limits remain effective.

## 1. Confirm migration rules and outstanding decisions

Product decisions confirmed by the owner:

- Standard becomes Premium; prices and provider billing identifiers stay unchanged.
- AI Broadcaster includes Premium and retains its narration benefits. There are
  currently no AI Broadcaster subscribers.
- The service is currently paid-only, with no Free customers or unpaid custom
  emblems. No customization grandfathering or additional grace period is needed.
- No leagues have been deliberately suspended. Existing disabled records do not
  need an operator-suspension exception for this migration.

These decisions resolve step 1's product input. During implementation, verify the
stored state against these facts and migrate payment-based availability to Free
access without changing subscription lifecycle rules. Preserve operational suspension
controls for future use. Other decisions remain attached to their dependent steps.

## 2. Separate subscription benefits from league availability

Completed:

- Added `LeagueEntitlementService`, deriving Premium and narration capabilities from
  existing subscription records and returning them with customer league data.
  League lists load capabilities in one batch rather than querying per league.
- Subscription synchronization, maintenance expiry and refunds now update narration
  without changing operational availability or stopping Free broadcasts/streams.
  Broadcast access still requires membership and an operationally enabled league.
- Preserved paid-through, cancellation, grace, refund and retained narration rules,
  provider identifiers, prices and billing ownership checks.
- Added migration `020-free-league-availability.yaml` to enable legacy payment-disabled
  leagues once, based on the owner's confirmation that none were suspended. Later
  operational suspensions remain effective.
- Removed payment-based disabling during purchase fulfillment. Checkout confirmation
  now waits for subscription-derived Premium access rather than `service_enabled`.

Verification: 187 backend tests; frontend `npm run check` including 110 tests and a
production build; 60 browser checks across all six configured viewport sizes for
checkout, live leagues, chat and image exports. Regression coverage includes active
broadcast/league stream continuity when narration expires. The complete Liquibase
chain passed fresh-install and upgrade checks on isolated MySQL 8.4, including
preserving a later suspension on rerun.

No production migration or live Paddle operation was performed. Registration changes,
Premium emblem enforcement and the customer-facing rename remain in later steps.

## 3. Support independently owned registrations of the same FPL league

Completed:

- Replaced source-only uniqueness with owner-scoped registration uniqueness, preserving
  existing local IDs, owners and relationships. A generated owner key normalizes null
  owners to keep legacy ownerless and mock registrations unique without assigning them
  to a customer. Added a nonunique source index.
- Registration and purchase fulfillment now resolve the purchaser's own registration.
  Owner-row locking and the database constraint make same-owner concurrent requests
  converge on one registration; another owner's registration never blocks creation.
- Scoped active-subscription checks, checkout reservations and billing operation scopes
  by owner plus source/type. Migrated existing reservations and operation scopes without
  modifying signed checkout metadata, provider IDs or pending-operation status.
- Updated checkout recovery and payment fulfillment to use the owner-scoped identity.
  Verified purchase metadata cannot attach to another registration's subscription.
- Confirmed discovery, following, billing, privacy and broadcasts use local registration
  IDs. Discovery and My leagues now display registration numbers to distinguish matching
  source IDs/names without revealing private owner details.

Verification: 201 backend tests; frontend `npm run check` including 110 tests and a
production build; 42 browser checks for discovery, registration selection and checkout
across the six configured viewport sizes. Isolated MySQL 8.4 checks covered fresh and
upgraded schemas, retained league/subscription/membership IDs, null-owner/mock uniqueness,
same-owner and different-owner concurrency, Draft/Classic separation, and recovery of a
legacy uncertain checkout with its original signed metadata.

No production migration or live Paddle operation was performed. Free registration,
plan selection and the nonblocking already-registered warning remain in step 4.

## 4. Enable Free registration and Premium upgrades

Completed:

- Enabled authenticated Free registration through the existing registration endpoint,
  preserving registration controls, FPL verification, manager limits, private-by-default
  creation and owner-scoped duplicate prevention.
- Added Free as the first/default registration option and the first pricing card,
  followed by Premium at the unchanged €6.99/month. Retained the `STANDARD` billing code,
  provider prices and AI Broadcaster compatibility. Free uses no Paddle checkout.
- Preserved Free/Premium/AI plan intent through the existing authentication and email
  verification workflow and validated registration-intent storage.
- Added a nonblocking already-registered warning after verification. Its backend flag
  reveals no other registration IDs, owner details or account information. Following
  remains a separate workflow.
- Premium attempts create or reuse the owner's Free registration before contacting
  Paddle. Registration commits separately so unavailable, failed, uncertain or closed
  checkout leaves the league usable. The UI offers a link to open that league.
- Added Upgrade to Premium to Free league management and explicit paid-plan selection
  for resubscription. Existing registrations are reused, including on delayed webhook
  fulfillment and concurrent Free/paid requests.

Verification: 211 backend tests; frontend `npm run check` including 115 tests and a
production build; browser workflows across all six configured viewport sizes covering
Free creation without payment, warnings, pricing/order, upgrades, consent, authentication,
checkout retries/completion, management and subscription transitions. Isolated MySQL 8.4
checks used the actual Spring transaction proxy to verify committed Free fallback,
uncertain checkout, delayed/repeated Premium fulfillment and concurrent Free/paid creation.

No production changes or live Paddle operations were performed. Premium emblem enforcement
remains in step 5; remaining product/policy copy is completed in step 12.

## 5. Apply Premium restrictions to custom emblems

Completed:

- Enforced subscription-derived Premium access for emblem lists, upload/replacement,
  removal and direct versioned PNG requests. Existing member privacy and owner/site
  administrator authorization remain effective; admin authority does not grant a
  subscription benefit to a Free registration.
- Changed protected image responses to `Cache-Control: no-store`; conditional requests
  still reauthorize before returning an image or 304 response.
- Added a member-authorized, uncached entitlement endpoint. Open emblem providers check
  every 30 seconds and on focus/visibility return. Free leagues do not load emblem data;
  failed entitlement checks hide custom appearance until a successful recheck.
- Downgrades clear displayed emblems, abort pending premium UI requests, and remove
  embedded emblems from an open image-export preview. Free exports remain available.
  Initial Premium emblem loading participates in the opening reveal; active broadcasts
  do not restart on entitlement changes. Free skips emblem loading.
- Renewal reloads retained images, including recovery from a previous image-load failure.
  Stored images are not removed on expiry or refund. Uploading a new team's emblem no
  longer deletes departed teams' stored emblems within the registration.

Verification: 215 backend tests, including actual subscription-record cancellation,
renewal and refund checks; frontend `npm run check` including 118 tests and a production
build; browser checks across all six viewport sizes for upload/replace/remove, league
and broadcast appearance, downgrade/renewal, Free exports, live standings and chat.

Backend authorization applies on every request; open-page appearance follows the
30-second refresh or a focus/visibility check. No production changes or live Paddle
operations were performed. Cross-season identity or automatic carry-over is not added.

## 6. Google AdSense advertisements — deferred beyond 1.6.0

Status: deferred by the owner to a later, unspecified version. Skip this step for
1.6.0 and proceed to step 7. The requirements below are retained for future work.

Use Google AdSense. After settling formats, placements, consent/privacy requirements
and account/site prerequisites, integrate ads outside essential content and controls.
Premium removes ads for all members and viewers.

Check responsive layouts, layout stability, and continued access to scores and
controls.

## 7. Add points penalties through league settings

Completed:

- Added Premium owner/site-administrator deduction management in league settings,
  with a required club, positive whole-point amount and reason. Free registrations
  show an Upgrade to Premium action for deductions and custom emblems.
- Organized management into URL-linked Membership, Team emblems, Points deductions
  and Subscription sections, with the league name and registration number above them.
- Deductions affect championship totals: league points for head-to-head scoring,
  accumulated fantasy points for total-points scoring, in both Draft and Classic.
  Gameweek scores, matchup results and upstream FPL data remain unchanged. Ranking
  retains head-to-head fantasy-point and Classic transfer-count tie-breaks.
- Backend-adjusted totals and deduction details reach official/live league views,
  broadcast standings and existing Free image exports. The underlined, keyboard-accessible
  championship points value opens all deductions and reasons,
  with original and adjusted totals.
- Added migration `022-league-point-deductions.yaml`. Revision records retain additions,
  edits and removals with actor/time. Manager writes are transactional, serialized by
  local registration, retry-safe for creation/removal and guarded against stale edits.
- Scoped records to local registration and the FPL season derived from its first
  gameweek deadline. Server-side target validation and an explicit season on writes
  reject stale-season forms. Old-season records remain stored but do not carry over.
- Confirmed expiry behavior: applied deductions remain effective after Premium ends;
  Premium is required for creation, edits and removal. Departed clubs' records remain
  stored, and deductions can be removed without requiring the club to rejoin.

Verification: 235 backend tests; frontend `npm run check` including 120 tests and a
production build. The 24 deduction browser checks cover all six viewport sizes,
including management, history, Free upgrade prompts, keyboard/focus behavior and
broadcast details. Related registration, privacy, billing and emblem browser checks
also passed (five existing operator-only viewport cases were intentionally skipped).
Isolated MySQL 8.4 checks covered the complete fresh migration chain and rerun,
upgrade preservation of existing league ownership/settings/membership, concurrent
creation retries, stale-edit rejection, adjusted totals, rollback and removal history.

No production changes or live Paddle operations were performed. Cup/trophy lifecycle
and the remaining season-rollover work stay in their dependent steps.

## 8. Build the modular cup assembly menu

Support named, independently configured cups for any participant count of at least
two, with multiple cups per league and overlapping matchweeks allowed.

Offer standard single-leg knockout for powers of two. For other counts, allow a
group stage with administrator-selected group count and qualifiers per group,
producing a power-of-two knockout field. Provide valid defaults for uneven counts.
Allow random draws or manual placement in groups/brackets, with validated placements
and persisted draws.

Before implementing results, settle group fixture/ranking rules, tie resolution,
qualifier seeding, Classic transfer-hit treatment, blank/postponed matchweeks, late
corrections and allowed edits. Reuse existing scoring; do not invent new rules.

## 9. Add visual cup scheduling and reliable results

Let administrators choose the matchweeks occupied by cup stages. Default to finishing
on the final PL matchweek. Show a visual timeline with controls to slide/move the
schedule and adjust stage placements, including keyboard/touch-accessible controls.
Validate available matchweeks and stage dependencies; another cup's overlap is valid.
Include format, participants, draw and schedule in the creation review.

Show live/provisional group standings, fixtures and knockout brackets. Treat missing
scores as pending and advance qualifiers/winners only after verified finalization.
Keep processing transactional and safe to retry. Protect started/completed portions
from changes that invalidate results.

Test 2, 3, 5, 7 and power-of-two participant counts, uneven groups, configurable
qualifiers, manual/random draws, multiple overlapping cups, schedule movement,
insufficient matchweeks, tied/missing scores and repeated finalization.

## 10. Add manual trophies to team views

Allow administrators to create named trophies, upload images, and manually assign
them to clubs/players with a required year. Display the trophy name, image and year
when someone opens the club's team view. Reuse existing image validation and owner/
administrator authorization.

Settle editing/removal and repeated assignment behavior. Keep records scoped to the
registration and season; selecting a year does not establish cross-season identity.
No persistent cabinets, automatic awards or automatic carry-over into new PL seasons.
Verify assignment permissions, image handling, year selection and team-view display.

## 11. Verify Free image exports and season rollover

Keep existing image exports available to Free, including league standings with
penalties. No AI image generation, provider selection, quotas or usage accounting
is included. Existing AI Broadcaster narration remains compatible.

Verify clubs are established anew each PL season without identity matching or
carrying over penalties, cups or trophy assignments. Define old-record handling
before rollover implementation; subscription expiry alone must not delete records.
Deduction expiry behavior is complete in step 7. Resolve Premium expiry behavior
for running cups and trophy visibility
before implementing those lifecycle paths.

## 12. Complete presentation and release verification

Finish the customer-facing Standard-to-Premium rename while preserving compatible
internal codes and existing prices. Reconcile pricing, registration, management,
and policy copy.

Run migration checks, backend regressions, frontend checks, responsive browser
workflows, and configured Paddle checks. AdSense integration and checks are deferred
beyond this release. Include accessible penalty
details, cup assembly/scheduling, manual trophies and Free exports. Verify privacy boundaries and
subscription transitions across active sessions. Update release documentation and
bump versions only when 1.6.0 is ready.

Unresolved product decisions block only their dependent work. The release
requirements remain the detailed source for scope and acceptance checks.
