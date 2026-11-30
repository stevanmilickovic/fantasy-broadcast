# Release 1.6.0 plan: freemium leagues and league competitions

Status: planned; application implementation has not started.

Development sequence: [development plan](release-1.6.0-development-plan.md).

The current application and changelog are at 1.5.4. Target 1.6.0 for this
feature release. This document does not bump application versions or claim the
features are released. It supersedes subscription-required product assumptions
in earlier plans for the scope below; the completed `next-version-plan.md`
remains a historical implementation record.

## Confirmed product requirements

Fantasy Broadcast becomes freemium. Subscriptions remain league-wide: one
subscription unlocks premium functionality for every member and viewer of that
Fantasy Broadcast league registration.

| Free | Premium |
| --- | --- |
| Live match broadcasts, including live broadcast points | Everything in Free |
| Live league-view standings and matchups, plus regular FPL fixtures and results | |
| Team and squad information | Custom team emblems |
| Standard broadcast appearance | Advertisement-free experience |
| Regular FPL league data and league chat | |
| Advertisements | AI-generated images with configurable usage limits |
| | Custom league penalties and point deductions |
| | Custom single-leg knockout cups |
| | Persistent club trophy cabinets |

Premium is the customer-facing replacement name for Standard. Its price stays
**€6.99 per league per month**, the existing Standard price. Preserve existing
provider price IDs, billing currency/tax/localization behavior and subscription
records; do not create a new price merely to rename the plan.

Show **Free on the left and Premium to its right**, both selectable, on pricing
and registration plan selection. On narrow screens, put Free first. Free costs
€0 and completes registration without Paddle checkout. Preserve selected plan
intent through sign-in and verification. Clearly label the final action for
free registration versus paid checkout. Existing AI Broadcaster subscriptions
and benefits remain compatible; future commentator packaging is undecided.

### Register an FPL league that someone else already registered

Another person's registration must not block a user from registering the same
FPL league themselves. After verifying the source league, show a warning such as:

> This FPL league is already registered on Fantasy Broadcast. You can still
> create your own registration, with its own settings and subscription.

Allow the user to continue with Free or Premium. This creates an independently
owned Fantasy Broadcast league; it does not transfer the existing owner's league,
follow it automatically, expose its private information or share its subscription.
Keep following an existing registration available as a separate existing workflow.
The warning must not reveal private owner/account details.

Each registration has separate membership, privacy, customizations, competitions,
penalties, trophies, entitlements and billing. A premium subscription covers only
its own registration, not every registration of the same upstream FPL league.
Prevent accidental duplicate registration by the same owner, including concurrent
requests and payment retries; direct them to their existing registration instead.

## Architecture inspected and reusable components

- Backend: Spring Boot, JDBC/MySQL, Liquibase and existing controller/service
  boundaries. Frontend: React/TypeScript/Vite, feature-local APIs, query/mutation
  helpers, dialogs and responsive league/broadcast components.
- `LeagueRegistrationService` currently restricts ordinary registration to paid
  checkout. Source league lookup assumes one registration per FPL league/type.
- Migration `005-league-source-identity.yaml` enforces unique
  `(fpl_league_id, league_type)`. This must change for independently owned registrations.
- `SubscriptionService.requireBroadcastAccess` checks paid availability.
  `SubscriptionSyncService.applyAccess` writes `service_enabled`, narration flags
  and running broadcast entitlements. Payment expiry currently affects broadcasts.
- `BillingRepository`, Paddle checkout, subscription synchronization, webhook
  processing, refunds and billing operations already provide reusable payment
  lifecycle handling. Existing plans are `STANDARD` and `AI_BROADCASTER`.
- `LeagueLiveController`, `LeagueLiveUpdates`, `LeagueLiveProjection`,
  `useLiveLeague` and `LeagueStandingsOverview` implement league live calculations
  and streaming. Current access checks are membership-based, not premium-based.
- `LiveScoring`, `FplGameweekData` and standings baselines provide deterministic
  scores and final/provisional states. Reuse these rather than calculating with AI.
- `TeamEmblemService` and its processor provide image validation and storage.
  `LeagueChatService` provides validated, rate-limited chat with 24-hour retention.
- `LeagueMembershipService` provides owner authorization; preserve existing site
  administrator access. Do not infer administrator authority from FPL names.
- No custom cup, trophy cabinet, administrative deduction, advertising integration
  or AI image generation implementation was found in the inspected source paths.

## Implementation sequence

Each step includes its relevant backend/frontend changes, migrations, tests and
documentation. Keep the existing stack and dependencies unless a concrete need
requires otherwise. Apply Ponytail full and area-specific repository guidance.

### 1. Separate entitlements from league availability

Add one focused `LeagueEntitlementService` that derives named capabilities from
existing subscription records. Return effective capabilities with league data so
the frontend does not duplicate billing rules. Enforce capabilities on the backend
as well as the frontend, including streams and direct image/API access.

Keep membership/privacy, owner permissions, operational suspension and paid feature
access separate. Retain `service_enabled` as an operational control, not a payment
flag. Change subscription synchronization, expiry maintenance, refunds and active
broadcast updates so loss of premium does not stop free broadcasts. Preserve
narration's existing independent entitlement behavior pending a packaging decision.

Recommended legacy mapping: active Standard becomes Premium; AI Broadcaster also
gets Premium while retaining its existing narration benefits. Respect paid-through
dates, scheduled cancellation, existing grace periods and refund access rules.
Do not silently change recurring prices or provider subscription items.

Inspect existing disabled leagues before migration: distinguish payment-disabled
records from deliberate operator suspensions. Do not bulk-enable every disabled
league. Document and verify the migration policy before applying it.

### 2. Support independent registrations and enable Free

Replace source-only registration uniqueness with owner-scoped uniqueness, normally
`(owner_user_id, fpl_league_id, league_type)`, after checking legacy/null owners.
Preserve existing local league IDs and all foreign-key relationships.

Separate lookups for a user's own registration from source-level existence checks.
The latter drives the nonblocking already-registered warning. Audit every caller
that assumes a unique source league, especially checkout source keys, billing
operation scopes, purchase ownership checks, checkout recovery, webhook fulfillment,
discovery and broadcast lookup. Include owner/local-registration identity where
necessary so two purchasers of the same FPL league cannot collide or share billing.
Verify provider metadata against the authenticated purchaser and intended local
registration; never trust a client-supplied league ID without ownership validation.

Allow authenticated eligible users to register Free directly, retaining league
verification, manager limits, registration controls and private-by-default behavior.
Selecting Premium creates or upgrades that user's local registration; payment failure
must leave a usable Free league. Concurrent registration and webhook retries must
converge on one registration for that owner. Following and discovery must identify
individual local registrations even when source IDs and names match.

Share upstream FPL fetches where existing caches permit, but isolate local state:
customizations, access, broadcasts and deductions must never leak between registrations.

### 3. Gate existing premium features

Gate custom emblem operations/rendering. Stop premium polling when unavailable and
clear stale premium state on downgrade. Keep league-view live standings and matchups,
their HTTP endpoints and SSE feed, chat reads/writes, regular FPL views and live
broadcast points available to Free. Preserve membership/privacy checks and existing
chat validation and rate limits. Subscription expiry must not interrupt these free
features or their active streams.

On expiry, retain stored emblems, settings, competitions, penalties and achievements.
Use standard appearance where customization is unavailable; restore retained features
on renewal. Existing emblem cleanup removes departed entries during upload: revise
this before promising season-persistent customization.

Do not delete records because premium expired. Chat's existing 24-hour cleanup is a
separate retention policy requiring an explicit decision below.

### 4. Add advertisement support

Add entitlement-aware placement slots outside essential broadcast content and
controls. Premium suppresses advertisements for all its members and viewers.
Ads must not obstruct live scores, narration controls or primary workflows, and
must not cause disruptive layout shifts. Provider, formats, exact placement,
consent and related privacy copy remain decisions; do not introduce a provider
or tracking integration before those are settled.

### 5. Establish club/season identity and implement penalties

Before storing competition history, add a stable internal club identity with
season-specific FPL entry mappings scoped to the local league registration.
Current source league IDs and entry IDs do not establish reliable cross-season
continuity. Never merge clubs based on names alone. Require administrator-confirmed
mapping where continuity cannot be verified. Support historical clubs without an
active current-season FPL entry.

Store season-scoped penalties with immutable revisions: club, positive deduction
amount, reason, decision date and/or gameweek, actor, timestamp and amendment or
revocation reference. Validate club membership, season and input bounds on the server.
Keep previous decisions visible in the history.

Apply effective deductions locally to championship totals and recompute ranking
with the existing competition tie rules. Return original total, deduction and
adjusted total, with an accessible deduction indicator. Apply consistently to league
views, broadcast championship standings and share images. Preserve FPL baselines,
gameweek fantasy scores and cup scores. Decide total-points league semantics below.

### 6. Implement custom single-leg knockout cups

Owners/authorized administrators can name a cup, choose its starting gameweek,
select participating clubs and optionally upload an emblem using existing image
validation conventions. Store the cup, participants and fixture bracket.

Validate at least two distinct eligible clubs and enough remaining gameweeks for
`ceil(log2(participant count))` rounds. Generate and persist one randomized bracket
with first-round byes to the next power of two. Later rounds use consecutive
gameweeks. Do not redraw on refresh or retry; freeze participant/draw configuration
once play starts.

Use participating teams' FPL gameweek points, with explicit Draft/Classic scoring
rules. Show live/provisional fixtures, results and bracket, but advance winners
only when the upstream gameweek is finalized and checked. Missing/incomplete scores
remain pending, not zero. Finalization must be transactional and safe to retry.
Persist the winner and an automatic achievement source reference.

Proposed deterministic tie-breaker, to accept before implementation: draw and store
a randomized priority order when creating the bracket; higher priority wins any
equal final score. Publish this rule before competition starts. This avoids extra
statistics and works for Draft and Classic. It is a proposal, not yet an accepted rule.

Group stages, two legs and complex formats are excluded.

### 7. Add persistent trophy cabinets

Store trophy name, season, achievement/competition type, icon/image, optional
description and club identity. Support championships, cup wins and custom trophies.
Allow authorized administrators to add historical achievements manually and retain
their attribution. Reuse upload validation for trophy images.

Automatically award finalized local league championships from adjusted standings
and finalized custom cup victories. Use unique competition/season award references
to prevent duplicate trophies on retries. Define correction handling before awards
are implemented. Keep achievements across seasons through verified club mappings;
do not discard history when upstream entries disappear or premium expires.

### 8. Complete product presentation and release checks

Rename Standard to Premium consistently in pricing, registration, league management,
subscription summaries, promotion and policy/product copy. Retain internal `STANDARD`
codes and legacy links where that is the smallest compatible implementation.
Introduce Free as the leftmost selectable option in the existing plan-selection
components during step 2; finish copy and presentation here. Update references to
subscription-required broadcasts and clarify independent league registrations.

AI images are a new premium feature, separate from narration and deterministic
browser share-image exports. Implement configurable per-league limits, durable usage
records, atomic allowance reservation, retry deduplication and failure reconciliation
before enabling provider calls. Select the provider and allowance/reset rules first.
Do not turn existing share-image exports into AI generation or restrict them merely
because both produce images. No separate AI commentator redesign in this release
without a further decision.

## Decisions required before dependent implementation

1. Accept the proposed legacy subscriber mapping and determine any grandfathering
   period for existing nonpaying customizations. Premium price is already decided:
   unchanged at €6.99/month.
2. Confirm expiry semantics for existing penalties and running cups. Recommended:
   keep applied deductions effective and finish already-started cups without new
   administrative creation/editing, preserving fair results and all records.
   Specify whether historical cabinets/brackets remain readable on Free.
3. Retain or change chat's current 24-hour retention; expiry itself must not trigger
   deletion. Longer retention requires a deliberate product/storage change.
4. Define deductions in total-points leagues versus H2H championship points, their
   effective timing and whether historical finalized tables can be amended.
5. Accept a deterministic cup tie-breaker; define Classic transfer-hit treatment,
   postponed/blank gameweeks and handling of late FPL score corrections after advancement.
6. Define league season completion, tied championship winners and award correction
   rules. Establish a trustworthy season/club mapping workflow.
7. Choose ad provider, formats and placements; choose AI image provider, quota amount,
   reset period and failure accounting. Premium pricing does not decide these limits.

Resolve each item before its dependent feature, without blocking independent work.
Do not infer new commentator pricing or additional competition formats.

## Verification and acceptance

- Verify fresh and upgraded MySQL migrations preserve local league IDs, owners,
  subscriptions, membership and customization. Reconcile disabled legacy leagues.
- Verify two users can register the same Draft or Classic source league independently
  after the warning, using either Free or Premium, with isolated billing and data.
  Same-owner concurrent registrations and checkout retries must not duplicate leagues.
- Verify Free is selectable first/left, needs no payment and preserves intent through
  authentication. Verify Premium remains €6.99/month and existing subscriptions renew
  without price/item changes. Test existing purchase recovery and delayed webhooks.
- Verify unpaid and expired leagues retain ordinary data, standard broadcasts and
  live broadcast points, live league-view standings and matchups (HTTP and SSE), and
  chat reads/writes. Test cancellation, grace, refunds and narration compatibility;
  expiry must not interrupt free streams or chat.
- Verify premium backend denial for custom emblem operations and image
  URLs, including cross-registration attempts. Preserve membership/privacy checks on
  free live views and chat. Verify renewal restores retained premium data.
- Verify penalties alter only local championship totals, preserve revisions and revoke
  correctly; verify no cross-registration or cross-season effects.
- Verify cups with 2, 3, 5 and power-of-two participant counts, byes, equal scores,
  missing data, provisional/final transitions and duplicate finalization jobs.
- Verify automatic awards occur once and club history survives season changes; verify
  ambiguous identity cannot silently attach another club's achievements.
- Verify concurrent AI requests cannot exceed quota or double-charge retries; verify
  advertisements disappear for all Premium viewers and leave controls usable on Free.
- Run focused backend regression tests, frontend `npm run check`, and fresh-build
  browser workflows across phone portrait/landscape, tablet, desktop and TV layouts.
  Use configured Paddle sandbox and provider checks for affected integrations.
- Update release documentation and coordinate version changes to 1.6.0 only when the
  release is ready. Record any provider/device checks that could not be performed.

## Scope and inspection limits

This plan follows source inspection of registration, subscriptions, live projections,
emblems, chat, schema migrations and frontend workflows. Production records, live
Paddle settings and upstream cross-season identity guarantees were not verified.
No runtime tests or external account changes were performed for this planning work.
No new framework, generalized entitlement database engine, complex cup format or
unrequested feature is planned.
