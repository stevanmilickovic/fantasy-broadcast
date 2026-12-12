import { useCallback, useState } from 'react'
import { useMutation } from '../../shared/api/useMutation'
import { useQuery } from '../../shared/api/useQuery'
import {
  latestDeductions,
  loadDeductions,
  removeDeduction,
  saveDeduction,
  type DeductionRevision,
} from './deductions'

export function LeagueDeductionSettings({
  leagueId,
  onUpgrade,
}: {
  leagueId: number
  onUpgrade: () => void
}) {
  const load = useCallback((signal: AbortSignal) => loadDeductions(leagueId, signal), [leagueId])
  const query = useQuery(`deductions:${leagueId}`, load)
  const mutation = useMutation()
  const [editing, setEditing] = useState<DeductionRevision>()
  const [creationId, setCreationId] = useState(() => crypto.randomUUID())
  const [entryId, setEntryId] = useState('')
  const [amount, setAmount] = useState('')
  const [note, setNote] = useState('')
  const [removing, setRemoving] = useState<DeductionRevision>()
  const clear = () => {
    setEditing(undefined)
    setEntryId('')
    setAmount('')
    setNote('')
    setCreationId(crypto.randomUUID())
  }
  const save = async () => {
    if (!query.data) return
    const season = query.data.season
    if (
      await mutation.run((signal) =>
        saveDeduction(
          leagueId,
          {
            season,
            id: editing?.id ?? creationId,
            revision: editing?.revision,
            entryId: Number(entryId),
            amount: Number(amount),
            note: note.trim(),
          },
          signal,
        ),
      )
    ) {
      clear()
      query.refresh()
    }
  }
  const remove = async () => {
    const season = query.data?.season
    if (!season) return
    if (
      removing &&
      (await mutation.run((signal) => removeDeduction(leagueId, season, removing, signal)))
    ) {
      if (editing?.id === removing.id) clear()
      setRemoving(undefined)
      query.refresh()
    }
  }
  const data = query.data
  const active = latestDeductions(data?.history ?? [])
  return (
    <section className="league-deduction-settings" aria-label="Points deductions">
      <h2>
        Points deductions <span className="league-premium-label">Premium</span>
      </h2>
      <p>
        Deduct championship points from a club and explain why. Gameweek scores and match results
        stay unchanged.
      </p>
      {query.status === 'loading' && <p role="status">Loading deductions…</p>}
      {query.error && (
        <p role="alert">
          {query.error} <button onClick={query.refresh}>Retry</button>
        </p>
      )}
      {data && (
        <>
          <p>Season {data.season}</p>
          {!data.premium && (
            <div className="league-premium-notice">
              <p>
                Upgrade to Premium to manage points deductions. Existing deductions remain
                effective.
              </p>
              <button onClick={onUpgrade}>Upgrade to Premium</button>
            </div>
          )}
          {data.premium && (
            <form
              className="league-deduction-form"
              onSubmit={(event) => {
                event.preventDefault()
                void save()
              }}
            >
              <h3>{editing ? 'Edit deduction' : 'Add deduction'}</h3>
              <label>
                Club
                <select
                  required
                  value={entryId}
                  disabled={mutation.busy || Boolean(editing)}
                  onChange={(event) => setEntryId(event.target.value)}
                >
                  <option value="">Choose a club</option>
                  {data.teams.map((team) => (
                    <option key={team.entryId} value={team.entryId}>
                      {team.name}
                    </option>
                  ))}
                  {editing && !data.teams.some((team) => team.entryId === editing.entryId) && (
                    <option value={editing.entryId}>{editing.teamName} (departed)</option>
                  )}
                </select>
              </label>
              <label>
                Points to deduct
                <input
                  type="number"
                  min="1"
                  max="100000"
                  step="1"
                  required
                  value={amount}
                  disabled={mutation.busy}
                  onChange={(event) => setAmount(event.target.value)}
                />
              </label>
              <label className="league-deduction-note">
                Reason
                <textarea
                  required
                  maxLength={1000}
                  value={note}
                  disabled={mutation.busy}
                  onChange={(event) => setNote(event.target.value)}
                />
              </label>
              <div className="subscription-actions">
                <button
                  disabled={
                    mutation.busy ||
                    !note.trim() ||
                    (Boolean(editing) &&
                      !data.teams.some((team) => team.entryId === editing?.entryId))
                  }
                >
                  {mutation.busy ? 'Saving…' : editing ? 'Save deduction' : 'Add deduction'}
                </button>
                {editing && (
                  <button
                    type="button"
                    className="secondary-action"
                    disabled={mutation.busy}
                    onClick={() => {
                      clear()
                      mutation.reset()
                    }}
                  >
                    Cancel edit
                  </button>
                )}
              </div>
            </form>
          )}
          {mutation.error && (
            <p role="alert">
              {mutation.error}{' '}
              <button disabled={mutation.busy} onClick={query.refresh}>
                Refresh deductions
              </button>
            </p>
          )}
          {mutation.status === 'success' && <p role="status">Deduction saved.</p>}
          <h3>Applied deductions</h3>
          {!active.length && <p>No points deductions this season.</p>}
          <ul className="league-deduction-list">
            {active.map((row) => (
              <li key={row.id}>
                <div>
                  <strong>
                    {row.teamName} · −{row.amount} points
                  </strong>
                  <p>{row.note}</p>
                </div>
                {data.premium && (
                  <div className="subscription-actions">
                    <button
                      aria-label={`Edit deduction for ${row.teamName}`}
                      disabled={mutation.busy}
                      onClick={() => {
                        setEditing(row)
                        setEntryId(String(row.entryId))
                        setAmount(String(row.amount))
                        setNote(row.note)
                        mutation.reset()
                      }}
                    >
                      Edit
                    </button>
                    <button
                      className="secondary-action"
                      disabled={mutation.busy}
                      aria-label={`Remove deduction for ${row.teamName}`}
                      onClick={() => setRemoving(row)}
                    >
                      Remove
                    </button>
                  </div>
                )}
              </li>
            ))}
          </ul>
          {removing && (
            <section className="billing-confirmation" aria-label="Confirm deduction removal">
              <h3>
                Remove {removing.amount}-point deduction for {removing.teamName}?
              </h3>
              <p>
                The points will be restored. The original deduction and its history will be kept.
              </p>
              <div className="subscription-actions">
                <button disabled={mutation.busy || !data.premium} onClick={() => void remove()}>
                  Confirm removal
                </button>
                <button
                  disabled={mutation.busy}
                  className="secondary-action"
                  onClick={() => setRemoving(undefined)}
                >
                  Keep deduction
                </button>
              </div>
            </section>
          )}
          {!!data.history.length && (
            <details className="league-deduction-history">
              <summary>Change history</summary>
              <ol>
                {data.history.map((row) => (
                  <li key={`${row.id}:${row.revision}`}>
                    <strong>
                      {row.teamName} ·{' '}
                      {row.removed ? 'Removed' : row.revision === 1 ? 'Added' : 'Edited'} ·{' '}
                      {row.amount} points
                    </strong>
                    <p>{row.note}</p>
                    <small>
                      <time dateTime={row.createdAt}>
                        {new Date(row.createdAt).toLocaleString()}
                      </time>{' '}
                      · {row.actorUserId ? `Manager #${row.actorUserId}` : 'Deleted account'} ·
                      Revision {row.revision}
                    </small>
                  </li>
                ))}
              </ol>
            </details>
          )}
        </>
      )}
    </section>
  )
}
