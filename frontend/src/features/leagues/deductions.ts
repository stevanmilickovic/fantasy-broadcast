import { request } from '../../shared/api/http'

export type PointDeduction = { id: string; amount: number; note: string }
export type DeductionRevision = PointDeduction & {
  revision: number
  entryId: number
  managerId: string
  teamName: string
  removed: boolean
  actorUserId: number | null
  createdAt: string
}
export type DeductionSettings = {
  season: string
  premium: boolean
  teams: Array<{ entryId: number; managerId: string; name: string }>
  history: DeductionRevision[]
}
export const loadDeductions = async (
  leagueId: number,
  signal: AbortSignal,
): Promise<DeductionSettings> =>
  (await request(`/api/customer/leagues/${leagueId}/deductions`, { signal })).json()

export async function saveDeduction(
  leagueId: number,
  value: {
    season: string
    id: string
    revision?: number
    entryId: number
    amount: number
    note: string
  },
  signal: AbortSignal,
) {
  await request(
    `/api/customer/leagues/${leagueId}/deductions${value.revision ? `/${value.id}` : ''}`,
    {
      method: value.revision ? 'PUT' : 'POST',
      signal,
      body: JSON.stringify(value),
    },
  )
}
export async function removeDeduction(
  leagueId: number,
  season: string,
  row: DeductionRevision,
  signal: AbortSignal,
) {
  await request(
    `/api/customer/leagues/${leagueId}/deductions/${row.id}?revision=${row.revision}&season=${encodeURIComponent(season)}`,
    {
      method: 'DELETE',
      signal,
    },
  )
}

export function latestDeductions(history: DeductionRevision[]) {
  const latest = new Map<string, DeductionRevision>()
  for (const row of history) {
    const previous = latest.get(row.id)
    if (!previous || previous.revision < row.revision) latest.set(row.id, row)
  }
  return [...latest.values()].filter((row) => !row.removed)
}
