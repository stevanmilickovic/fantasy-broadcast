import { X } from 'lucide-react'
import { useId } from 'react'
import { useDialogMotion } from '../../shared/ui/useDialogMotion'
import type { PointDeduction } from './deductions'

export function DeductionPoints({
  total,
  originalTotal,
  deductions = [],
  teamName,
}: {
  total: number
  originalTotal?: number | null
  deductions?: PointDeduction[]
  teamName: string
}) {
  const headingId = useId()
  const { dialog, show, close, closing, onClose } = useDialogMotion()
  return (
    <span className="championship-points">
      {!deductions.length && <strong>{total}</strong>}
      {!!deductions.length && (
        <>
          <button
            type="button"
            className="deduction-score"
            aria-label={`${total} points; deductions for ${teamName}`}
            aria-haspopup="dialog"
            onClick={show}
          >
            <strong>{total}</strong>
          </button>
          <dialog
            ref={dialog}
            className="deduction-dialog dialog-motion"
            data-closing={closing}
            aria-labelledby={headingId}
            onClose={onClose}
            onClick={(event) => {
              if (event.target === dialog.current) close()
            }}
            onCancel={(event) => {
              event.preventDefault()
              close()
            }}
          >
            <header>
              <h2 id={headingId}>Points deductions</h2>
              <button type="button" aria-label="Close deductions" onClick={() => close()}>
                <X size={20} />
              </button>
            </header>
            <p>{teamName}</p>
            <dl>
              <div>
                <dt>Original championship points</dt>
                <dd>
                  {originalTotal ?? total + deductions.reduce((sum, row) => sum + row.amount, 0)}
                </dd>
              </div>
              <div>
                <dt>Adjusted championship points</dt>
                <dd>{total}</dd>
              </div>
            </dl>
            <ul>
              {deductions.map((row) => (
                <li key={row.id}>
                  <strong>−{row.amount} points</strong>
                  <p>{row.note}</p>
                </li>
              ))}
            </ul>
          </dialog>
        </>
      )}
    </span>
  )
}
