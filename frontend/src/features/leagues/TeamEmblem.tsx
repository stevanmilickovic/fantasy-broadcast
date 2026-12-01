import { useState } from 'react'
import { useTeamEmblems } from './teamEmblems'
import './team-emblems.css'

export function TeamEmblem({
  entryId,
  managerId,
  revealRole,
}: {
  entryId?: number
  managerId?: string
  revealRole?: 'home-emblem' | 'away-emblem'
}) {
  const { teams } = useTeamEmblems()
  const url = teams.find((team) =>
    entryId !== undefined ? team.entryId === entryId : team.managerId === managerId,
  )?.url
  return url ? <EmblemImage key={url} url={url} revealRole={revealRole} /> : null
}

function EmblemImage({
  url,
  revealRole,
}: {
  url: string
  revealRole?: 'home-emblem' | 'away-emblem'
}) {
  const [failed, setFailed] = useState(false)
  if (failed) return null
  return (
    <img
      className="team-emblem"
      data-reveal-role={revealRole}
      src={url}
      alt=""
      width={32}
      height={32}
      decoding="async"
      onError={() => setFailed(true)}
    />
  )
}
