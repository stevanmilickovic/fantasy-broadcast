export type FplLeagueEntry = {
  id: number
  entry_id: number
  entry_name: string
  player_first_name: string
  player_last_name: string
  short_name: string
}

export type FplLeagueMatch = {
  id: number
  event: number
  league_entry_1?: number
  league_entry_2?: number
  firstLeagueEntryId?: number
  secondLeagueEntryId?: number
  league_entry_1_points?: number
  league_entry_2_points?: number
  firstPoints?: number
  secondPoints?: number
  finished: boolean
  liveStatus?: string
}

export type FplStanding = {
  originalTotal?: number | null
  deductions?: import('../../features/leagues/deductions').PointDeduction[]
  league_entry?: number
  leagueEntryId?: number
  rank: number
  last_rank?: number | null
  lastRank?: number | null
  total?: number
  headToHeadPoints?: number
  points_for?: number
  pointsFor?: number
}

export type FplLeagueDetailsRaw = {
  league?: {
    id: number
    name: string
    draft_status: string
    draft_dt: string
    max_entries: number
    min_entries: number
    scoring: string
    start_event: number
    stop_event: number
  }
  league_entries: FplLeagueEntry[]
  matches: FplLeagueMatch[]
  standings: FplStanding[]
}

export type FplElementStatusRaw = {
  element_status: Array<{
    element: number
    // Draft ownership uses entry_id; standings use the separate league-entry id.
    owner: number | null
    status: string
    in_accepted_trade: boolean
  }>
}

export type PlayerAvailability = {
  status: string
  chanceOfPlayingThisRound: number | null
  chanceOfPlayingNextRound: number | null
  news: string
}

export type FplPlayer = {
  id: number
  webName: string
  fullName: string
  premierLeagueClub: string
  position: string
  availability?: PlayerAvailability | null
  season?: {
    totalPoints: number
    goalsScored: number
    assists: number
    cleanSheets: number
  } | null
}

export type FplEntryPick = {
  element: number
  position: number
  multiplier: number
  starter: boolean
  benched: boolean
}

export type FplEntryEvent = {
  picks: FplEntryPick[]
  automaticSubstitutions?: Array<{ elementIn: number; elementOut: number }>
}

export type FplLivePlayer = {
  id: number
  stats: {
    minutes: number
    goalsScored: number
    assists: number
    cleanSheets: number
    goalsConceded: number
    ownGoals: number
    penaltiesSaved: number
    penaltiesMissed: number
    yellowCards: number
    redCards: number
    saves: number
    bonus: number
    bps: number
    totalPoints: number
  }
}

export type FplDraftEventLive = {
  fixtures: Array<{
    id: number
    event: number
    homeTeamId: number
    awayTeamId: number
    homeScore: number | null
    awayScore: number | null
    started: boolean
    finished: boolean
    minutes: number
    kickoffTime: string
  }>
}

export type LeagueDiscoveryState = {
  championshipStandings?: import('../../features/broadcast/types').LiveStandingView[]
  gameweek?: number
  details: FplLeagueDetailsRaw
  elementStatus: FplElementStatusRaw
  players: FplPlayer[]
  entryEvents?: Record<string, FplEntryEvent>
  livePlayers?: FplLivePlayer[]
  draftEventLive?: FplDraftEventLive
}

export type DiscoveryTab = 'teams' | 'compositions' | 'matchups' | 'standings'

export type FplLeagueType = 'DRAFT' | 'CLASSIC'
export type FplLeagueScoring = 'H2H' | 'TOTAL_POINTS'
export type ClassicLeagueDiscovery = {
  championshipStandings?: import('../../features/broadcast/types').LiveStandingView[]
  leagueName: string
  scoringType: 'H2H' | 'TOTAL_POINTS'
  gameweek: number
  entries: Array<{
    entryId: number
    entryName: string
    playerName: string
    rank: number
    lastRank?: number | null
    total: number
    pointsFor: number
  }>
  players: FplPlayer[]
  entryEvents: Record<
    string,
    {
      picks: Array<{ element: number; position: number; multiplier: number }>
      automaticSubstitutions?: Array<{ elementIn: number; elementOut: number }>
    }
  >
  livePlayers: FplLivePlayer[]
  matches: Array<{
    event?: number
    finished?: boolean
    firstEntryId: number
    secondEntryId: number
    firstPoints: number
    secondPoints: number
  }>
}

export type DraftLeagueDiscovery = {
  championshipStandings?: import('../../features/broadcast/types').LiveStandingView[]
  gameweek: number
  details: FplLeagueDetailsRaw
  elementStatus: FplElementStatusRaw
  players: FplPlayer[]
  entryEvents?: Record<string, FplEntryEvent>
  livePlayers?: FplLivePlayer[]
}

export type FplClubShirt = { name: string; shortName?: string; code: number }
