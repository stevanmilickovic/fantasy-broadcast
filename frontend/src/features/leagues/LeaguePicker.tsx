import { ArrowRight, Plus } from 'lucide-react'
import { useState } from 'react'
import type { AuthUser } from '../auth/types'
import { scoringLabel } from './leagueData'
import { OwnerBadge } from './OwnerBadge'
import type { RegisteredLeague } from './types'
export function LeaguePicker({
  leagues,
  user,
  onNavigate,
}: {
  leagues: RegisteredLeague[]
  user: AuthUser
  onNavigate: (path: string) => void
}) {
  const [search, setSearch] = useState('')
  const filtered = leagues.filter((league) =>
    league.displayName.toLowerCase().includes(search.toLowerCase()),
  )
  return (
    <section className="league-picker">
      <header>
        <div>
          <span className="kicker">Welcome back, {user.displayName}</span>
          <h1>My leagues</h1>
          <p>
            {leagues.length} saved {leagues.length === 1 ? 'league' : 'leagues'} · Standings, teams
            and matchups.
          </p>
        </div>
        <div className="league-picker-actions">
          <button className="add-league-card" onClick={() => onNavigate('/leagues/find')}>
            Find leagues
          </button>
          <button className="add-league-card" onClick={() => onNavigate('/leagues/new')}>
            <Plus size={18} /> Register a league
          </button>
        </div>
      </header>
      {leagues.length > 6 && (
        <label className="league-filter">
          Search leagues
          <input type="search" value={search} onChange={(event) => setSearch(event.target.value)} />
        </label>
      )}
      <div className="league-cards">
        {filtered.map((league) => (
          <a
            className="league-card"
            key={league.id}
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
              onNavigate(`/league?leagueId=${league.id}`)
            }}
          >
            <span>
              {league.leagueType === 'DRAFT' ? 'Draft' : 'Classic'} ·{' '}
              {scoringLabel(league.scoringType)}
              {league.ownerUserId === user.id && <OwnerBadge />}
            </span>
            <strong>{league.displayName}</strong>
            <small>
              Registration #{league.id} · FPL league #{league.fplLeagueId}
            </small>
            <span className="league-card-open">
              Open league <ArrowRight size={19} />
            </span>
          </a>
        ))}
      </div>
      {!filtered.length && (
        <p className="league-empty">
          {leagues.length
            ? 'No leagues match your search.'
            : 'Find a league to follow, or register a league you manage.'}
        </p>
      )}
    </section>
  )
}
