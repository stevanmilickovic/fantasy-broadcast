import { fireEvent, render, screen, waitFor } from '@testing-library/react'
import { beforeEach, expect, it, vi } from 'vitest'
import { createPaddleCheckout, previewLeaguePayment, loadPlanAvailability } from './api'
import { registerLeague } from '../leagues/api'
import { LeagueCheckoutPage } from './LeagueCheckoutPage'
import { openPaddleCheckout } from './paddleCheckout'

vi.mock('./api', () => ({
  previewLeaguePayment: vi.fn(),
  createPaddleCheckout: vi.fn(),
  loadPlanAvailability: vi.fn(),
}))
vi.mock('../leagues/api', () => ({ registerLeague: vi.fn() }))
vi.mock('./paddleCheckout', () => ({ openPaddleCheckout: vi.fn() }))
beforeEach(() => {
  vi.clearAllMocks()
  vi.mocked(registerLeague).mockResolvedValue({
    id: 9,
    fplLeagueId: 42,
    leagueType: 'DRAFT',
    scoringType: 'H2H',
    displayName: 'Test league',
    serviceEnabled: true,
    aiNarrationEnabled: false,
    voiceNarrationEnabled: false,
    ownerUserId: 1,
  })
  vi.mocked(openPaddleCheckout).mockResolvedValue({ status: 'closed' })
})

it('requires consent and submits the explicit selected plan', async () => {
  vi.mocked(loadPlanAvailability).mockResolvedValue({ aiBroadcasterEnabled: true })
  vi.mocked(previewLeaguePayment).mockResolvedValue({
    displayName: 'Test league',
    managerCount: 8,
    registrationEligible: true,
    checkoutReady: true,
    validationMessage: null,
  })
  vi.mocked(createPaddleCheckout).mockResolvedValue({
    clientSideToken: 'test',
    priceId: 'price',
    userId: 1,
    fplLeagueId: 42,
    leagueType: 'DRAFT',
    plan: 'AI_BROADCASTER',
    paymentSignature: 'signature',
  })
  render(
    <LeagueCheckoutPage
      leagueId="42"
      leagueType="DRAFT"
      selectedPlan="AI_BROADCASTER"
      onNavigate={vi.fn()}
    />,
  )
  await screen.findByText('Test league')
  const payment = screen.getByRole('button', { name: 'Continue to payment' }) as HTMLButtonElement
  await waitFor(() => expect(payment.disabled).toBe(false))
  fireEvent.click(payment)
  const consent = screen.getByRole('checkbox')
  await waitFor(() => expect(document.activeElement).toBe(consent))
  expect(consent.getAttribute('aria-invalid')).toBe('true')
  expect(createPaddleCheckout).not.toHaveBeenCalled()
  expect(openPaddleCheckout).not.toHaveBeenCalled()
  fireEvent.click(screen.getByRole('checkbox'))
  expect(consent.getAttribute('aria-invalid')).toBe('false')
  expect(createPaddleCheckout).not.toHaveBeenCalled()
  fireEvent.click(payment)
  await waitFor(() =>
    expect(createPaddleCheckout).toHaveBeenCalledWith(
      '42',
      'DRAFT',
      'AI_BROADCASTER',
      { acceptedPolicies: true, termsVersion: '2026-10-29' },
      expect.any(AbortSignal),
    ),
  )
  expect(openPaddleCheckout).toHaveBeenCalledOnce()
})

it.each([false, true])(
  'does not create checkout when league eligibility is %s and billing is unavailable',
  async (registrationEligible) => {
    vi.mocked(loadPlanAvailability).mockResolvedValue({ aiBroadcasterEnabled: true })
    vi.mocked(previewLeaguePayment).mockResolvedValue({
      displayName: 'Unavailable league',
      managerCount: 8,
      registrationEligible,
      checkoutReady: false,
      validationMessage: registrationEligible ? null : 'Check league details.',
    })
    render(
      <LeagueCheckoutPage
        leagueId="42"
        leagueType="DRAFT"
        selectedPlan="STANDARD"
        onNavigate={vi.fn()}
      />,
    )
    await screen.findByText(registrationEligible ? 'Unavailable league' : 'Check league details.')
    expect((screen.getByRole('checkbox') as HTMLInputElement).checked).toBe(false)
    const payment = screen.queryByRole('button', {
      name: 'Continue to payment',
    }) as HTMLButtonElement | null
    if (registrationEligible) expect(payment?.disabled).toBe(true)
    else expect(payment?.disabled).toBe(false)
    expect(createPaddleCheckout).not.toHaveBeenCalled()
    expect(openPaddleCheckout).not.toHaveBeenCalled()
  },
)

it('offers Standard only when AI is disabled', async () => {
  vi.mocked(loadPlanAvailability).mockResolvedValue({ aiBroadcasterEnabled: false })
  vi.mocked(previewLeaguePayment).mockResolvedValue({
    displayName: 'Standard league',
    managerCount: 8,
    registrationEligible: true,
    checkoutReady: true,
    validationMessage: null,
  })
  vi.mocked(createPaddleCheckout).mockClear()
  render(
    <LeagueCheckoutPage
      leagueId="42"
      leagueType="DRAFT"
      selectedPlan="STANDARD"
      onNavigate={vi.fn()}
    />,
  )
  await screen.findByText('Standard league')
  expect((screen.getByRole('radio', { name: /AI Broadcaster/ }) as HTMLInputElement).disabled).toBe(
    true,
  )
  fireEvent.click(screen.getByRole('checkbox'))
  fireEvent.click(screen.getByRole('button', { name: 'Continue to payment' }))
  await waitFor(() =>
    expect(createPaddleCheckout).toHaveBeenCalledWith(
      '42',
      'DRAFT',
      'STANDARD',
      { acceptedPolicies: true, termsVersion: '2026-10-29' },
      expect.any(AbortSignal),
    ),
  )
})

it('registers Free despite unavailable billing and an existing source registration', async () => {
  vi.mocked(loadPlanAvailability).mockRejectedValue(new Error('Unavailable'))
  vi.mocked(previewLeaguePayment).mockResolvedValue({
    displayName: 'Free league',
    managerCount: 8,
    registrationEligible: true,
    validationMessage: null,
    checkoutReady: false,
    alreadyRegistered: true,
  })
  const navigate = vi.fn()
  const registered = vi.fn()
  render(
    <LeagueCheckoutPage
      leagueId="42"
      leagueType="DRAFT"
      selectedPlan="FREE"
      onNavigate={navigate}
      onRegistered={registered}
    />,
  )
  await screen.findByText('Free league')
  expect(screen.getByText(/You can still create your own registration/)).toBeTruthy()
  fireEvent.click(screen.getByRole('checkbox'))
  fireEvent.click(screen.getByRole('button', { name: 'Register for Free' }))
  await waitFor(() => expect(navigate).toHaveBeenCalledWith('/league?leagueId=9', true))
  expect(registered).toHaveBeenCalledOnce()
  expect(registerLeague).toHaveBeenCalledWith('42', 'DRAFT', expect.any(AbortSignal))
  expect(createPaddleCheckout).not.toHaveBeenCalled()
  expect(openPaddleCheckout).not.toHaveBeenCalled()
})

it('keeps the Free registration accessible when Premium payment fails', async () => {
  vi.mocked(loadPlanAvailability).mockResolvedValue({ aiBroadcasterEnabled: true })
  vi.mocked(previewLeaguePayment).mockResolvedValue({
    displayName: 'Upgrade league',
    managerCount: 8,
    registrationEligible: true,
    validationMessage: null,
    checkoutReady: true,
  })
  vi.mocked(createPaddleCheckout).mockRejectedValue(new Error('Payment failed'))
  const navigate = vi.fn()
  render(
    <LeagueCheckoutPage
      leagueId="42"
      leagueType="DRAFT"
      selectedPlan="STANDARD"
      onNavigate={navigate}
    />,
  )
  await screen.findByText('Upgrade league')
  fireEvent.click(screen.getByRole('checkbox'))
  fireEvent.click(screen.getByRole('button', { name: 'Continue to payment' }))
  await screen.findByText('Payment failed')
  expect(registerLeague).toHaveBeenCalledOnce()
  expect(navigate).not.toHaveBeenCalled()
  fireEvent.click(screen.getByRole('button', { name: 'Open league' }))
  expect(navigate).toHaveBeenCalledWith('/league?leagueId=9')
})
