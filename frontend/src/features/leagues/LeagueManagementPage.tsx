import { ArrowLeft } from 'lucide-react'
import { TeamEmblemProvider } from './TeamEmblemProvider'
import { LeagueEmblemSettings } from './LeagueEmblemSettings'
import type { Navigate } from '../../app/useBrowserNavigation'
import { LeagueSubscriptionSettings } from '../billing/LeagueSubscriptionSettings'
import { LeagueMembershipSettings } from './LeagueMembershipSettings'
import { LeagueDeductionSettings } from './LeagueDeductionSettings'
import type { RegisteredLeague } from './types'

export function LeagueManagementPage({
  league,
  navigate,
  onChanged,
  search,
}: {
  league: RegisteredLeague
  search: string
  navigate: Navigate
  onChanged: () => void
}) {
  const sections = [
    { id: 'membership', label: 'Membership' },
    { id: 'emblems', label: 'Team emblems' },
    { id: 'deductions', label: 'Points deductions' },
    { id: 'subscription', label: 'Subscription' },
  ]
  const requested = new URLSearchParams(search).get('section')
  const section = sections.find((item) => item.id === requested)?.id ?? 'membership'
  const upgrade = () =>
    navigate(
      `/leagues/checkout?fplLeagueId=${league.fplLeagueId}&leagueType=${league.leagueType}&plan=STANDARD`,
    )
  return (
    <section className="league-management-page">
      <a
        className="checkout-back"
        href={`/league?leagueId=${league.id}`}
        onClick={(event) => {
          if (
            event.button !== 0 ||
            event.metaKey ||
            event.ctrlKey ||
            event.shiftKey ||
            event.altKey
          )
            return
          event.preventDefault()
          navigate(`/league?leagueId=${league.id}`)
        }}
      >
        <ArrowLeft size={17} /> Back to league
      </a>
      <header className="league-management-heading">
        <h1>{league.displayName}</h1>
        <p>League management · Registration #{league.id}</p>
      </header>
      <nav className="league-management-tabs" aria-label="League settings">
        {sections.map((item) => (
          <a
            key={item.id}
            href={`/league/manage?leagueId=${league.id}&section=${item.id}`}
            aria-current={section === item.id ? 'page' : undefined}
            onClick={(event) => {
              if (
                event.button !== 0 ||
                event.metaKey ||
                event.ctrlKey ||
                event.shiftKey ||
                event.altKey
              )
                return
              event.preventDefault()
              navigate(`/league/manage?leagueId=${league.id}&section=${item.id}`)
            }}
          >
            {item.label}
            {(item.id === 'emblems' || item.id === 'deductions') && (
              <span className="league-premium-label">Premium</span>
            )}
          </a>
        ))}
      </nav>
      <div className="league-management-content" key={section}>
        {section === 'membership' && (
          <LeagueMembershipSettings league={league} onChanged={onChanged} />
        )}
        {section === 'emblems' && (
          <>
            <h2>
              Team emblems <span className="league-premium-label">Premium</span>
            </h2>
            <TeamEmblemProvider leagueId={league.id}>
              <LeagueEmblemSettings leagueId={league.id} onUpgrade={upgrade} />
            </TeamEmblemProvider>
          </>
        )}
        {section === 'deductions' && (
          <LeagueDeductionSettings leagueId={league.id} onUpgrade={upgrade} />
        )}
        {section === 'subscription' && (
          <LeagueSubscriptionSettings league={league} navigate={navigate} onChanged={onChanged} />
        )}
      </div>
    </section>
  )
}
