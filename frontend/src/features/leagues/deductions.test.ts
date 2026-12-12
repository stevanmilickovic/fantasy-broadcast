import { expect, test } from 'vitest'
import { latestDeductions, type DeductionRevision } from './deductions'
import { withLiveLeague } from './liveLeagueData'
import { welcomeLeagueDiscovery } from '../public/welcomeDemoData'
import { createLeagueImage } from './images/imageData'

const row: DeductionRevision = {
  id: 'first',
  revision: 1,
  entryId: 1,
  managerId: '1',
  teamName: 'Club',
  amount: 3,
  note: 'Late lineup',
  removed: false,
  actorUserId: 1,
  createdAt: '2026-10-01T12:00:00Z',
}
test('the latest revision wins regardless of response order and removal hides a deduction', () => {
  expect(latestDeductions([{ ...row, revision: 2, amount: 6 }, row])).toEqual([
    { ...row, revision: 2, amount: 6 },
  ])
  expect(latestDeductions([row, { ...row, revision: 2, removed: true }])).toEqual([])
})
test('official and live championship totals and notes reach standings and Free image exports unchanged', () => {
  const discovery = structuredClone(welcomeLeagueDiscovery)
  discovery.gameweek = 24
  const first = discovery.details.league_entries[0]
  const standings = [
    {
      teamId: String(first.id),
      managerName: 'Manager',
      teamName: first.entry_name,
      position: 2,
      total: 9,
      originalTotal: 12,
      gameweekPoints: 40,
      pointsFor: 500,
      deductions: [{ id: 'first', amount: 3, note: 'Late lineup' }],
    },
  ]
  discovery.championshipStandings = standings
  const official = withLiveLeague(discovery, undefined, false)
  expect(official.details.standings[0]).toMatchObject({
    total: 9,
    originalTotal: 12,
    deductions: standings[0].deductions,
  })
  const live = withLiveLeague(
    discovery,
    {
      source: 'DRAFT',
      gameweek: discovery.gameweek,
      pointsFetchedAt: '',
      fixturesFetchedAt: '',
      baselineGameweek: 0,
      status: 'LIVE',
      managerScores: {},
      matchups: [],
      scoresUnavailableReason: null,
      standingsUnavailableReason: null,
      standings: [{ ...standings[0], total: 10, originalTotal: 13 }],
    },
    true,
  )
  expect(live.details.standings[0]).toMatchObject({
    total: 10,
    originalTotal: 13,
    deductions: standings[0].deductions,
  })
  for (const displayed of [official, live]) {
    const image = createLeagueImage({
      request: { kind: 'standings' },
      discovery: displayed,
      league: 'League',
      scoring: 'H2H',
      emblems: [],
      liveSelected: false,
    })
    expect(image.clubs[0].points).toEqual(displayed.details.standings[0].total)
    expect(image.clubs[0].fantasyPoints).toBe(500)
  }
})
