import { expect, test } from '@playwright/test'
import { leagues, mockApp, viewer } from './fixtures'

test('Free comes first, warns without blocking and registers without Paddle', async ({ page }) => {
  const { errors } = await mockApp(page)
  await page.route('**/entitlements', (route) => route.fulfill({ json: { premium: false } }))
  const free = {
    ...leagues[0],
    id: 99,
    fplLeagueId: 42,
    entitlements: { premium: false, aiNarration: false, voiceNarration: false },
  }
  let created = false
  let payments = 0
  let registrations = 0
  await page.route('**/api/customer/leagues', (route) => {
    if (route.request().method() === 'POST') {
      created = true
      registrations++
      expect(route.request().postDataJSON()).toEqual({ fplLeagueId: 42, leagueType: 'DRAFT' })
      return route.fulfill({ json: free })
    }
    return route.fulfill({ json: created ? [free] : [] })
  })
  await page.route('**/api/customer/league-payment/preview?**', (route) =>
    route.fulfill({
      json: {
        displayName: free.displayName,
        managerCount: 4,
        registrationEligible: true,
        checkoutReady: false,
        alreadyRegistered: true,
      },
    }),
  )
  await page.route('**/api/customer/league-payment/checkout', (route) => {
    payments++
    return route.abort()
  })
  await page.goto('/pricing')
  const plans = page.locator('.public-plans article')
  await expect(plans.nth(0)).toContainText('Free')
  await expect(plans.nth(1)).toContainText('Premium')
  await plans.nth(0).getByRole('button', { name: 'Get started' }).click()
  await expect(page).toHaveURL('/leagues/new?plan=FREE')
  await page.getByRole('textbox', { name: 'FPL league ID' }).fill('42')
  await expect(page.getByText(/You can still create your own registration/)).toBeVisible()
  await expect(page.getByRole('radio', { name: 'Free', exact: true })).toBeChecked()
  await page.getByRole('checkbox').check()
  await page.getByRole('button', { name: 'Register for Free' }).click()
  await expect(page).toHaveURL('/league?leagueId=99')
  await expect(page.getByRole('heading', { name: free.displayName })).toBeVisible()
  expect(registrations).toBe(1)
  expect(payments).toBe(0)
  expect(errors).toEqual([])
})

test('Premium failure leaves the existing Free league available without duplicate registration', async ({
  page,
}) => {
  await mockApp(page)
  await page.route('**/entitlements', (route) => route.fulfill({ json: { premium: false } }))
  const free = {
    ...leagues[0],
    fplLeagueId: 42,
    entitlements: { premium: false, aiNarration: false, voiceNarration: false },
  }
  let registrations = 0
  await page.route('**/api/customer/leagues', (route) => {
    if (route.request().method() === 'POST') {
      registrations++
      return route.fulfill({ json: free })
    }
    return route.fulfill({ json: [free] })
  })
  await page.route('**/api/customer/league-payment/checkout', (route) =>
    route.fulfill({
      status: 503,
      json: { detail: 'Payment unavailable. Your Free league is ready.' },
    }),
  )
  await page.goto('/league/manage?leagueId=1')
  await page.getByRole('link', { name: 'Subscription', exact: true }).click()
  await page.getByRole('button', { name: 'Upgrade to Premium' }).click()
  await expect(page.getByRole('radio', { name: 'Premium', exact: true })).toBeChecked()
  await page.getByRole('checkbox').check()
  await page.getByRole('button', { name: 'Continue to payment' }).click()
  await expect(page.getByRole('alert')).toContainText('Your Free league is ready')
  await page.getByRole('button', { name: 'Open league', exact: true }).click()
  await expect(page).toHaveURL('/league?leagueId=1')
  expect(registrations).toBe(1)
})

for (const plan of ['FREE', 'STANDARD']) {
  test(`${plan} selection survives guest sign-in`, async ({ page }) => {
    await mockApp(page, null)
    await page.goto(`/leagues/new?plan=${plan}`)
    await expect(page).toHaveURL(`/register?next=register&plan=${plan}`)
    await page.reload()
    await page.getByRole('button', { name: 'Sign in', exact: true }).click()
    await page.getByLabel('Email').fill(viewer.email)
    await page.getByLabel('Password', { exact: true }).fill('test-password-123')
    await page
      .locator('.account-card')
      .getByRole('button', { name: 'Sign in', exact: true })
      .click()
    await expect(page).toHaveURL(`/leagues/new?plan=${plan}`)
    await expect(
      page.getByRole('radio', { name: plan === 'FREE' ? 'Free' : 'Premium', exact: true }),
    ).toBeChecked()
  })
}
