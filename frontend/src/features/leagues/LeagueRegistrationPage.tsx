import type { Navigate } from '../../app/useBrowserNavigation'
import { useQuery } from '../../shared/api/useQuery'
import { loadLeagueRegistrationAccess } from './api'
import { LeagueCheckoutPage } from '../billing/LeagueCheckoutPage'
import { readRegistrationPlan } from '../billing/billingPlans'

export function LeagueRegistrationPage({
  navigate,
  search,
  onRegistered,
}: {
  navigate: Navigate
  search: string
  onRegistered?: () => void
}) {
  const access = useQuery('registration-access', loadLeagueRegistrationAccess)
  const parameters = new URLSearchParams(search)
  if (access.data?.canRegisterLeague) {
    return (
      <LeagueCheckoutPage
        key={search}
        leagueId={parameters.get('fplLeagueId') ?? ''}
        leagueType={parameters.get('leagueType') === 'CLASSIC' ? 'CLASSIC' : 'DRAFT'}
        selectedPlan={readRegistrationPlan(parameters.get('plan'))}
        onNavigate={navigate}
        onRegistered={onRegistered}
      />
    )
  }
  return (
    <section className="league-checkout-page registration-access">
      {access.status === 'loading' ? (
        <p role="status">Checking league registration…</p>
      ) : access.error ? (
        <p role="alert">
          {access.error} <button onClick={access.refresh}>Retry</button>
        </p>
      ) : (
        <div className="registration-closed">
          <h1>League registration is closed</h1>
          <p>You can still find and follow registered leagues.</p>
        </div>
      )}
      <a
        className="league-workflow-link"
        href="/leagues/find"
        onClick={(event) => {
          if (
            event.button === 0 &&
            !event.ctrlKey &&
            !event.metaKey &&
            !event.shiftKey &&
            !event.altKey
          ) {
            event.preventDefault()
            navigate('/leagues/find')
          }
        }}
      >
        Find leagues
      </a>
    </section>
  )
}
