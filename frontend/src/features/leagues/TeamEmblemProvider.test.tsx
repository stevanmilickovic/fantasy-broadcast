import { act, fireEvent, render } from '@testing-library/react'
import { afterEach, expect, it, vi } from 'vitest'
import { loadLeagueEntitlements, loadTeamEmblems } from './api'
import { TeamEmblemProvider } from './TeamEmblemProvider'
import { TeamEmblem } from './TeamEmblem'

vi.mock('./api', () => ({ loadLeagueEntitlements: vi.fn(), loadTeamEmblems: vi.fn() }))
afterEach(() => {
  vi.useRealTimers()
  vi.clearAllMocks()
})
const team = { entryId: 1, managerId: '1', name: 'Club', url: '/crest.png' }

it('clears failed and loaded emblems on downgrade, skips Free loads and restores on renewal', async () => {
  vi.useFakeTimers()
  vi.mocked(loadLeagueEntitlements).mockResolvedValue({ premium: true })
  vi.mocked(loadTeamEmblems).mockResolvedValue([team])
  const { container, unmount } = render(
    <TeamEmblemProvider leagueId={1}>
      <TeamEmblem entryId={1} />
    </TeamEmblemProvider>,
  )
  await act(async () => {})
  expect(container.querySelector('img')?.getAttribute('src')).toBe('/crest.png')
  const image = container.querySelector('img')
  if (!image) throw new Error('Expected emblem')
  fireEvent.error(image)
  expect(container.querySelector('img')).toBeNull()
  vi.mocked(loadLeagueEntitlements).mockResolvedValue({ premium: false })
  await act(async () => {
    await vi.advanceTimersByTimeAsync(30_000)
  })
  expect(container.querySelector('img')).toBeNull()
  expect(loadTeamEmblems).toHaveBeenCalledTimes(1)
  await act(async () => {
    await vi.advanceTimersByTimeAsync(30_000)
  })
  expect(loadTeamEmblems).toHaveBeenCalledTimes(1)
  vi.mocked(loadLeagueEntitlements).mockResolvedValue({ premium: true })
  await act(async () => {
    await vi.advanceTimersByTimeAsync(30_000)
  })
  expect(container.querySelector('img')?.getAttribute('src')).toBe('/crest.png')
  expect(loadTeamEmblems).toHaveBeenCalledTimes(2)
  unmount()
  const checks = vi.mocked(loadLeagueEntitlements).mock.calls.length
  await act(async () => {
    await vi.advanceTimersByTimeAsync(60_000)
  })
  expect(loadLeagueEntitlements).toHaveBeenCalledTimes(checks)
})

it('ignores an old registration response after switching to a Free registration', async () => {
  vi.mocked(loadLeagueEntitlements).mockImplementation(async (id) => ({ premium: id === 1 }))
  let finish: (value: (typeof team)[]) => void = () => {
    throw new Error('Request not started')
  }
  vi.mocked(loadTeamEmblems).mockImplementation(
    () =>
      new Promise((resolve) => {
        finish = resolve
      }),
  )
  const { container, rerender } = render(
    <TeamEmblemProvider leagueId={1}>
      <TeamEmblem entryId={1} />
    </TeamEmblemProvider>,
  )
  await act(async () => {})
  const signal = vi.mocked(loadTeamEmblems).mock.calls[0][1]
  rerender(
    <TeamEmblemProvider leagueId={2}>
      <TeamEmblem entryId={1} />
    </TeamEmblemProvider>,
  )
  await act(async () => {
    finish([team])
  })
  expect(signal?.aborted).toBe(true)
  expect(container.querySelector('img')).toBeNull()
})

it('fails closed on an entitlement error and restores after a successful recheck', async () => {
  vi.useFakeTimers()
  vi.mocked(loadLeagueEntitlements).mockResolvedValue({ premium: true })
  vi.mocked(loadTeamEmblems).mockResolvedValue([team])
  const { container } = render(
    <TeamEmblemProvider leagueId={1}>
      <TeamEmblem entryId={1} />
    </TeamEmblemProvider>,
  )
  await act(async () => {})
  expect(container.querySelector('img')).not.toBeNull()
  vi.mocked(loadLeagueEntitlements).mockRejectedValue(new Error('Unavailable'))
  await act(async () => {
    await vi.advanceTimersByTimeAsync(30_000)
  })
  expect(container.querySelector('img')).toBeNull()
  vi.mocked(loadLeagueEntitlements).mockResolvedValue({ premium: true })
  await act(async () => {
    await vi.advanceTimersByTimeAsync(30_000)
  })
  expect(container.querySelector('img')).not.toBeNull()
})
