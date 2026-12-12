import { expect, test, type Locator } from '@playwright/test'
import { mockApp, leagues } from './fixtures'
import { mockBroadcast } from './broadcastFixtures'
import { welcomeLeagueDiscovery } from '../../src/features/public/welcomeDemoData'
import type { DeductionRevision } from '../../src/features/leagues/deductions'

async function expectScoreAlignedWithColumn(button: Locator) {
  await expect(button).toBeVisible()
  await expect
    .poll(async () =>
      button.evaluate((element) => {
        const cell = element.closest('td')
        const text = element.querySelector('strong')
        if (!cell || !text) return Infinity
        const padding = parseFloat(getComputedStyle(cell).paddingRight)
        if (!Number.isFinite(padding)) return Infinity
        const right = cell.getBoundingClientRect().right - padding
        return Math.abs(text.getBoundingClientRect().right - right)
      }),
    )
    .toBeLessThanOrEqual(1.5)
}

test('manager adds, edits and removes a deduction with notes and history in league settings', async ({
  page,
}) => {
  await mockApp(page)
  const club = welcomeLeagueDiscovery.details.league_entries[0]
  const history: DeductionRevision[] = []
  await page.route('**/api/customer/leagues/1/deductions**', async (route) => {
    if (route.request().method() === 'GET')
      return route.fulfill({
        json: {
          season: '2026-2027',
          premium: true,
          teams: [{ entryId: club.entry_id, managerId: String(club.id), name: club.entry_name }],
          history,
        },
      })
    const method = route.request().method()
    if (method === 'DELETE') {
      history.unshift({ ...history[0], revision: history[0].revision + 1, removed: true })
    } else {
      const body = route.request().postDataJSON()
      history.unshift({
        ...body,
        id: method === 'PUT' ? history[0].id : body.id,
        revision: method === 'PUT' ? body.revision + 1 : 1,
        teamName: club.entry_name,
        managerId: String(club.id),
        removed: false,
        actorUserId: 1,
        createdAt: '2026-12-01T12:00:00Z',
      })
    }
    await route.fulfill({ status: 204 })
  })
  await page.goto('/league/manage?leagueId=1')
  await expect(page.getByRole('heading', { level: 1 })).toHaveText(leagues[0].displayName)
  await page.getByRole('link', { name: 'Points deductions Premium' }).click()
  await expect(page).toHaveURL('/league/manage?leagueId=1&section=deductions')
  await page
    .getByRole('combobox', { name: 'Club', exact: true })
    .selectOption(String(club.entry_id))
  await page.getByLabel('Points to deduct').fill('3')
  await page.getByRole('textbox', { name: 'Reason', exact: true }).fill('Late lineup submission')
  await page.getByRole('button', { name: 'Add deduction', exact: true }).click()
  const list = page.locator('.league-deduction-list')
  await expect(list).toContainText('−3 points')
  await expect(list).toContainText('Late lineup submission')
  await list.getByRole('button', { name: `Edit deduction for ${club.entry_name}` }).click()
  await page.getByLabel('Points to deduct').fill('6')
  await page
    .getByRole('textbox', { name: 'Reason', exact: true })
    .fill('Repeated late lineup submission')
  await page.getByRole('button', { name: 'Save deduction', exact: true }).click()
  await expect(list).toContainText('−6 points')
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth + 1)).toBe(
    true,
  )
  await page.screenshot({ path: test.info().outputPath('deduction-settings.png'), fullPage: true })
  await list.getByRole('button', { name: `Remove deduction for ${club.entry_name}` }).click()
  await page.getByRole('button', { name: 'Confirm removal', exact: true }).click()
  await expect(page.getByText('No points deductions this season.')).toBeVisible()
  await page.getByText('Change history', { exact: true }).click()
  await expect(page.locator('.league-deduction-history')).toContainText('Revision 3')
  await expect(page.locator('.league-deduction-history')).toContainText('Late lineup submission')
  await page.getByRole('link', { name: 'Membership', exact: true }).click()
  await page.goBack()
  await expect(
    page.getByRole('heading', { name: 'Points deductions Premium', exact: true }),
  ).toBeVisible()
})

test('Free managers see Premium upgrade actions and retained deductions without editing controls', async ({
  page,
}) => {
  await mockApp(page)
  await page.route('**/api/customer/leagues/1/entitlements', (route) =>
    route.fulfill({ json: { premium: false } }),
  )
  await page.route('**/api/customer/leagues/1/deductions', (route) =>
    route.fulfill({
      json: {
        season: '2026-2027',
        premium: false,
        teams: [],
        history: [
          {
            id: 'retained',
            revision: 1,
            entryId: 42,
            managerId: '1',
            teamName: 'Retained club',
            amount: 3,
            note: 'Rule violation',
            removed: false,
            actorUserId: 1,
            createdAt: '2026-12-01T12:00:00Z',
          },
        ],
      },
    }),
  )
  await page.goto('/league/manage?leagueId=1&section=deductions')
  await expect(
    page.getByText('Existing deductions remain effective.', { exact: false }),
  ).toBeVisible()
  await expect(page.locator('.league-deduction-list')).toContainText('Rule violation')
  await expect(page.getByRole('button', { name: 'Add deduction', exact: true })).toHaveCount(0)
  await page.getByRole('button', { name: 'Upgrade to Premium', exact: true }).click()
  await expect(page).toHaveURL(/\/leagues\/checkout\?.*plan=STANDARD/)
  await page.goto('/league/manage?leagueId=1&section=emblems')
  await expect(page.getByRole('button', { name: 'Upgrade to Premium', exact: true })).toBeVisible()
})

test('standings show adjusted points and keyboard-accessible deduction notes on Free', async ({
  page,
}) => {
  await mockApp(page)
  const club = welcomeLeagueDiscovery.details.league_entries[0]
  const discovery = {
    ...welcomeLeagueDiscovery,
    gameweek: 24,
    championshipStandings: [
      {
        teamId: String(club.id),
        managerName: 'Manager',
        teamName: club.entry_name,
        position: 1,
        total: 9,
        originalTotal: 15,
        gameweekPoints: 40,
        pointsFor: 500,
        deductions: [
          { id: 'one', amount: 3, note: 'Late lineup' },
          { id: 'two', amount: 3, note: 'Repeated breach' },
        ],
      },
    ],
  }
  await page.route('**/api/customer/leagues/1/draft-overview', (route) =>
    route.fulfill({ json: discovery }),
  )
  await page.route('**/api/customer/leagues/1/entitlements', (route) =>
    route.fulfill({ json: { premium: false } }),
  )
  await page.goto('/league?leagueId=1')
  const info = page.getByRole('button', { name: `9 points; deductions for ${club.entry_name}` })
  await expect(info).toHaveText('9')
  await expect(info.locator('svg')).toHaveCount(0)
  await expectScoreAlignedWithColumn(info)
  await info.focus()
  await page.keyboard.press('Enter')
  const dialog = page.getByRole('dialog', { name: 'Points deductions', exact: true })
  await expect(dialog).toContainText('Late lineup')
  await expect(dialog).toContainText('Repeated breach')
  await dialog.getByText('Late lineup', { exact: true }).click()
  await expect(dialog).toBeVisible()
  await expect(dialog).toContainText('15')
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth + 1)).toBe(
    true,
  )
  await page.screenshot({ path: test.info().outputPath('deduction-details.png') })
  await page.keyboard.press('Escape')
  await expect(dialog).not.toBeVisible()
  await expect(info).toBeFocused()
  await info.click()
  await expect(dialog).toBeVisible()
  await page.mouse.click(2, 2)
  await expect(dialog).not.toBeVisible()
  await expect(info).toBeFocused()
})

test('broadcast standings retain championship deductions and expose their notes', async ({
  page,
}) => {
  const { state, errors } = await mockBroadcast(page, true, (snapshot) => {
    const first = snapshot.standings[0]
    first.originalTotal = first.total
    first.total -= 6
    first.deductions = [{ id: 'broadcast-deduction', amount: 6, note: 'League rule violation' }]
  })
  await page.goto('/broadcast?leagueId=1')
  await page.getByRole('button', { name: 'Standings', exact: true }).click()
  const first = state.standings[0]
  const info = page.getByRole('button', {
    name: `${first.total} points; deductions for ${first.teamName}`,
  })
  await expectScoreAlignedWithColumn(info)
  await info.click()
  const dialog = page.getByRole('dialog', { name: 'Points deductions', exact: true })
  await expect(dialog).toContainText('League rule violation')
  await expect(dialog).toContainText(String(first.total))
  await expect(dialog).toContainText(String(first.originalTotal))
  await page.getByRole('button', { name: 'Close deductions', exact: true }).click()
  await expect(dialog).not.toBeVisible()
  expect(errors).toEqual([])
})
