# Release 1.6.0 plan: freemium leagues and league competitions

Status: migration product decisions confirmed; development steps 2–5 and 7 (entitlements,
Free availability, independent registrations, Free registration/Premium upgrades and
Premium emblems and custom points deductions) implemented and locally verified.
Remaining 1.6.0 features are planned; the modular cup assembly menu is next.
Google AdSense is deferred to a later, unspecified version. Includes season reset,
penalties, modular cups, manual trophies and Free export scope.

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
| Standard broadcast appearance | |
| Regular FPL league data and league chat | |
| Existing image exports | |
| | Custom league penalties and point deductions |
| | Custom cups with knockout or group-to-knockout formats |
| | Named trophies with uploaded images, manually assigned with a year |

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

The inspection notes below describe the planning baseline. For completed changes
and verification, see steps 2–5 and 7 of the development plan.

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
- No custom cup, manual trophy assignment, administrative deduction or advertising
  integration was found in the inspected source paths. These are planning-time findings.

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

Confirmed legacy mapping: Standard becomes Premium; AI Broadcaster also gets
Premium while retaining its existing narration benefits. The owner confirms there
are currently no AI Broadcaster subscribers. Prices and provider billing identifiers
stay unchanged. Respect paid-through dates, scheduled cancellation, existing billing
grace periods and refund access rules; do not change provider subscription items.

The owner confirms the service is currently paid-only, with no Free customers or
unpaid custom emblems. No customization grandfathering or additional grace period
is needed. No leagues have been deliberately suspended, so no operator-suspension
exception is required for existing records in this migration. Verify stored state
against these confirmed facts before applying the availability migration. Preserve
operational suspension controls for future use.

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

On expiry, retain stored emblems, settings, competitions, penalties and trophy assignments.
Use standard appearance where customization is unavailable; restore retained features
on renewal. Existing emblem cleanup removes departed entries during upload: revise
this where it affects retained customization within a season. No cross-season
club identity or customization continuity is required.

Do not delete records because premium expired. Chat's existing 24-hour cleanup is a
separate retention policy requiring an explicit decision below.

### 4. Google AdSense support — deferred beyond 1.6.0

Status: deferred by the owner to a later, unspecified version. No advertising
integration, consent changes or AdSense release checks are required for 1.6.0.
The following requirements are retained for that future work.

Use Google AdSense for Free leagues. Add entitlement-aware placements outside
essential broadcast content and controls. Premium suppresses advertisements for
all members and viewers of that registration. Ads must not obstruct scores,
narration controls or primary workflows, or cause disruptive layout shifts.

Settle formats, exact placements, consent and privacy copy before integration.
Verify current AdSense requirements during implementation and record any account,
site approval or deployment prerequisites. Provider selection is settled.

### 5. Add points penalties in league settings

Status: implemented and locally verified in development step 7. The owner confirmed
championship-total deductions, editable/removable records with retained history, and
continued application after Premium expiry with Premium required for further changes.

Allow owners/authorized administrators to select a club/player in league settings
and create a positive points deduction with a required description. Use existing
league scoring and ranking rules; do not introduce a new scoring system. Apply
deductions locally to league championship totals without changing upstream FPL
records, gameweek fantasy scores or cup scores. Validate target membership, amount
and description on the server, within the local registration and current season.

Return original total, deduction and adjusted total. Visually distinguish the
affected points value and make it an accessible control that opens the deduction
amount and description, including multiple deductions when present. No separate
penalties tab is needed. Keep league views, broadcast standings and image exports
consistent. Record actor/time and retain amendment or removal history.

Clubs and competition data are scoped to each PL season and established anew for
the next season. Do not build stable cross-season club identities, mapping
workflows or automatic carry-over. Confirmed: deduct league points for head-to-head
scoring and accumulated fantasy points for total-points scoring, in Draft and Classic.
Allow edits and removal with retained actor/time and revision history.

### 6. Implement modular cups and a visual assembly menu

Owners/authorized administrators can create and name multiple cups in one league.
Cups may overlap in matchweeks and share participants, while their configurations,
draws and results remain independent. Optionally upload a cup emblem using existing
image validation. Support any participant count of at least two when enough
matchweeks remain; never restrict cup eligibility to powers of two.

The assembly menu must support:

- Selecting participants and a standard single-leg knockout setup for a power-of-two
  count (2, 4, 8, 16, and so on).
- For other counts, configuring a group stage followed by knockout rounds. Let the
  administrator choose the number of groups and qualifiers per group, validating
  that the total qualifiers is a power of two of at least two and each group has
  enough participants. Handle uneven group sizes explicitly. Offer valid defaults
  so counts such as 3, 5 or 7 can create a cup.
- Choosing a random draw or manually assigning clubs to groups and bracket slots.
  Validate complete placement, no duplicate clubs and valid qualifier destinations.
  Persist random draws so refreshes and retries never redraw them.
- Selecting the matchweeks for group and knockout stages. Default the schedule to
  finish on the final PL matchweek. Show the matchweeks occupied by each stage in a
  visual timeline, with controls to slide/move the schedule and adjust placements.
  Provide keyboard/touch-accessible alternatives to dragging. Validate stage order,
  dependencies and available matchweeks; overlap with another cup is allowed.
- Reviewing the name, participants, format, draw and schedule before creation.

Keep format, participant placement and schedule as explicit cup configuration,
using focused components within the existing stack. Do not introduce a generalized
competition framework. Freeze completed/started portions against edits that would
invalidate results; settle allowed pre-start and in-progress changes before coding.

Reuse existing FPL gameweek scoring. Show live/provisional group standings,
fixtures and knockout brackets. Missing/incomplete scores stay pending, not zero.
Advance qualifiers and winners only after verified upstream finalization, with
transactional, retry-safe processing. Persist cup results; trophies are assigned
manually rather than automatically awarded.

Before implementation, settle group fixture structure and ranking/tie resolution,
knockout tie resolution, qualifier seeding, Classic transfer-hit treatment,
blank/postponed matchweeks and late corrections. Do not silently choose new scoring
rules or the previously proposed randomized-priority tie-breaker. Two-legged ties
are outside the current scope.

### 7. Add manual trophies and team-view display

Allow owners/authorized administrators to create different named trophies, upload
an image for each using existing image validation, and manually assign them to
clubs/players. Require a year on each assignment. Show the assigned trophy name,
image and year when a user opens that club's team view.

Scope definitions and assignments to the local league registration and season.
Validate permissions and target membership, retain attribution, and settle editing,
removal and repeated assignment behavior before implementation. Selecting a year
is assignment metadata, not a cross-season identity or migration mechanism.

Do not create persistent cross-season trophy cabinets, automatic championship/cup
awards, or club identity matching. Every new PL season starts with newly established
clubs; there is no automatic carry-over of assignments. Subscription expiry must
not delete current-season records; historical visibility on Free remains a decision.

### 8. Complete product presentation and release checks

Rename Standard to Premium consistently in pricing, registration, league management,
subscription summaries, promotion and policy/product copy. Retain internal `STANDARD`
codes and legacy links where that is the smallest compatible implementation.
Introduce Free as the leftmost selectable option in the existing plan-selection
components during step 2; finish copy and presentation here. Update references to
subscription-required broadcasts and clarify independent league registrations.

Existing image exports remain available on Free, including exports of league
standings with locally adjusted totals. AI image generation is outside this release;
no provider, generation quota or usage-accounting implementation is required.
Preserve existing AI Broadcaster narration behavior and billing compatibility.

## Decisions required before dependent implementation

1. Migration product decisions are resolved: Standard becomes Premium, AI
   Broadcaster includes Premium (no current subscribers), and prices remain unchanged
   at €6.99/month for Premium. There are no Free customers, unpaid custom emblems or
   deliberately suspended leagues. No customization grace period is needed. Verify
   stored state during implementation; no further owner input is required for step 1.
2. Deduction expiry behavior is confirmed and implemented: keep applied deductions
   effective; require Premium for creation, edits and removal. Confirm running-cup
   and trophy visibility behavior separately. Recommended: finish started cups while
   restricting new Premium administration. Preserve current-season records.
3. Retain or change chat's current 24-hour retention. Expiry must not trigger deletion.
4. Deduction rules are confirmed and implemented: championship league points for
   head-to-head and accumulated fantasy points for total-points scoring, in Draft and
   Classic. Allow edits/removal with retained history. No new scoring system is added.
5. Define group fixtures, ranking/ties, knockout ties, qualifier seeding, Classic
   transfer hits, blank/postponed matchweeks, late corrections and allowed cup edits.
   Group count, qualifiers and matchweek scheduling are administrator choices within
   validated constraints, not fixed global product settings.
6. Confirm trophy editing/removal and repeated assignments, plus season rollover
   handling of old records. No cross-season club mapping, persistent cabinet or
   automatic trophy awards are required; assignment year must be selectable.
7. Deferred beyond 1.6.0: choose AdSense formats/placements and settle consent/privacy
   requirements and deployment prerequisites when advertising work resumes. The
   provider remains Google AdSense.

Resolve each item before its dependent feature, without blocking independent work.
Do not infer AI image generation, new commentator pricing or cross-season continuity.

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
- Verify settings-based penalties alter only the intended existing championship
  points, retain descriptions/history and show accessible details from the affected
  points value, consistently across views, broadcasts and exports. Verify isolation.
- Verify cups with 2, 3, 5, 7 and power-of-two participant counts, uneven groups,
  configurable group/qualifier counts, manual and random placement, persisted draws,
  multiple overlapping cups, and invalid configuration rejection.
- Verify the schedule defaults to the final matchweek, visual movement and accessible
  controls, stage ordering, insufficient remaining matchweeks, and independent cups.
  Test missing/tied/provisional scores and repeated finalization.
- Verify manual trophy creation, image validation, year selection, assignment and
  team-view display, permissions and registration isolation. Confirm season reset
  does not require identity matching or automatic trophy carry-over.
- Verify existing image exports remain Free. AdSense verification is deferred with
  the advertising integration beyond 1.6.0.
- Run focused backend regression tests, frontend `npm run check`, and fresh-build
  browser workflows across phone portrait/landscape, tablet, desktop and TV layouts.
  Use configured Paddle sandbox and provider checks for affected integrations.
- Update release documentation and coordinate version changes to 1.6.0 only when the
  release is ready. Record any provider/device checks that could not be performed.

## Scope and inspection limits

This plan follows source inspection of registration, subscriptions, live projections,
emblems, chat, schema migrations and frontend workflows. Production records, live
Paddle settings and AdSense account/site readiness were not verified.
The original planning inspection did not run runtime tests or change external
accounts. Implementation verification is recorded in the development plan;
production records and live Paddle settings remain unverified.
No new framework, generalized entitlement database engine, cross-season identity
system, persistent trophy cabinet or AI image generation is planned. The requested
group-to-knockout cup builder is included.
