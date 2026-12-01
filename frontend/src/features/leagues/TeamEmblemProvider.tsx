import { useCallback, useEffect, type ReactNode } from 'react'
import { useQuery } from '../../shared/api/useQuery'
import { loadLeagueEntitlements, loadTeamEmblems } from './api'
import { TeamEmblemsContext } from './teamEmblems'

const ENTITLEMENT_REFRESH_MS = 30_000

export function TeamEmblemProvider({
  leagueId,
  children,
}: {
  leagueId?: number
  children: ReactNode
}) {
  const loadEntitlements = useCallback(
    (signal: AbortSignal) =>
      leagueId ? loadLeagueEntitlements(leagueId, signal) : Promise.resolve({ premium: false }),
    [leagueId],
  )
  const access = useQuery(`entitlements:${leagueId}`, loadEntitlements)
  const refreshAccess = access.refresh
  useEffect(() => {
    if (!leagueId) return
    const timer = window.setInterval(refreshAccess, ENTITLEMENT_REFRESH_MS)
    const onVisible = () => {
      if (!document.hidden) refreshAccess()
    }
    window.addEventListener('focus', refreshAccess)
    document.addEventListener('visibilitychange', onVisible)
    return () => {
      window.clearInterval(timer)
      window.removeEventListener('focus', refreshAccess)
      document.removeEventListener('visibilitychange', onVisible)
    }
  }, [leagueId, refreshAccess])
  const premium = (access.data ?? access.refreshingData)?.premium === true
  const load = useCallback(
    (signal: AbortSignal) =>
      leagueId && premium ? loadTeamEmblems(leagueId, signal) : Promise.resolve([]),
    [leagueId, premium],
  )
  const query = useQuery(`emblems:${leagueId}:${premium}`, load)
  const refreshEmblems = query.refresh
  const refresh = useCallback(() => {
    refreshAccess()
    refreshEmblems()
  }, [refreshAccess, refreshEmblems])
  return (
    <TeamEmblemsContext
      value={{
        premium,
        teams: premium ? (query.data ?? []) : [],
        loading:
          (access.status === 'loading' && !access.refreshingData) ||
          (premium && query.status === 'loading'),
        error: access.error ?? query.error,
        refresh,
      }}
    >
      {children}
    </TeamEmblemsContext>
  )
}
