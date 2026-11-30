# Release 1.6.0 development plan

Status: agreed development sequence; application implementation has not started.

Based on the [release requirements](release-1.6.0-plan.md). Outstanding product
choices below remain decisions to resolve before their dependent implementation.

Throughout development, **Free retains live broadcasts, live league standings and
matchups, and chat**. Existing privacy, membership checks, operational suspensions,
and chat rate limits remain effective.

## 1. Confirm migration rules and outstanding decisions

Confirm how existing Standard and AI Broadcaster subscriptions map to Premium,
whether existing customizations get a grace period, and how to distinguish
payment-disabled leagues from deliberately suspended ones. Keep other unresolved
decisions attached to their dependent steps.

## 2. Separate subscription benefits from league availability

Introduce a focused entitlement service using existing subscription records.
Update subscription synchronization, cancellation, expiry, refunds, and running
broadcasts so losing Premium never interrupts Free functionality. Preserve
narration's existing entitlement rules, billing identifiers, and prices.

Verify payment lifecycle changes while broadcasts, live league views, and chat
are active.

## 3. Support independently owned registrations of the same FPL league

Replace source-only uniqueness with owner-scoped uniqueness, preserving existing
local league IDs and relationships. Update registration lookups, checkout recovery,
webhook processing, discovery, and broadcast lookup to identify the correct local
registration.

Verify that two owners can register the same source league without sharing billing
or private data, while concurrent requests from one owner cannot create duplicates.

## 4. Enable Free registration and Premium upgrades

Add registration without checkout, retaining league verification, manager limits,
and private-by-default behavior. Show Free first and Premium second, preserve plan
selection through authentication, and display the nonblocking already-registered
warning.

Premium checkout failure must leave a usable Free registration. Test retries,
delayed webhooks, upgrades, and following existing registrations.

## 5. Apply Premium restrictions to custom emblems

Enforce access for emblem operations, rendering, and direct image requests.
Expired leagues use standard appearance while retaining their stored customization
for renewal.

Verify downgrade and renewal behavior without interrupting live standings,
matchups, broadcasts, or chat. Address existing departed-entry cleanup before
promising persistent customization.

## 6. Add advertisements

After choosing the provider, formats, placements, and consent requirements,
integrate ads outside essential content and controls. Premium removes ads for all
members and viewers.

Check responsive layouts, layout stability, and continued access to scores and
controls.

## 7. Establish stable club and season identities

Add registration-scoped club identities with season-specific FPL entry mappings.
Support historical clubs without current entries and administrator-confirmed
mappings when continuity cannot be verified.

Verify season changes and ambiguous mappings; never merge clubs by name alone.
This forms the foundation for penalties, cups, and trophies.

## 8. Implement league penalties and deductions

First settle H2H versus total-points rules, effective timing, historical amendments,
and expiry behavior. Then add authorized administration with immutable revisions
and a visible decision history.

Apply adjusted championship totals consistently across league views, broadcasts,
and share images. Verify that gameweek fantasy scores, cup scores, and upstream
FPL data remain unaffected.

## 9. Implement single-leg knockout cups

First settle tie-breaking, Classic transfer hits, postponed/blank gameweeks, late
corrections, and subscription expiry during a cup.

Build creation, participant selection, optional emblems, persisted randomized
brackets, byes, and live/provisional results. Advance winners only after verified
finalization, with retry-safe processing.

Test small and uneven participant counts, tied scores, missing data, and repeated
finalization.

## 10. Implement persistent trophy cabinets

First settle season completion, tied champions, award corrections, and historical
visibility on Free.

Add attributed manual achievements and automatic awards for finalized adjusted
championships and cup wins. Prevent duplicate awards and preserve history across
seasons, departed entries, and subscription expiry.

## 11. Implement AI image generation with usage limits

After choosing a provider and allowance rules, add Premium-only generation with
durable usage records, atomic quota reservation, retry deduplication, and failure
reconciliation.

Verify concurrent requests and provider failures. Keep existing share-image exports
and narration behavior intact. This step can proceed independently of competition
development once entitlements and registration identity are ready.

## 12. Complete presentation and release verification

Finish the customer-facing Standard-to-Premium rename while preserving compatible
internal codes and existing prices. Reconcile pricing, registration, management,
and policy copy.

Run migration checks, backend regressions, frontend checks, responsive browser
workflows, and configured Paddle/provider tests. Verify privacy boundaries and
subscription transitions across active sessions. Update release documentation and
bump versions only when 1.6.0 is ready.

Unresolved product decisions block only their dependent work. The release
requirements remain the detailed source for scope and acceptance checks.
