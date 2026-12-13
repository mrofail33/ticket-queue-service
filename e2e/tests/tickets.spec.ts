import AxeBuilder from '@axe-core/playwright';
import { test, expect } from '../fixtures/db';
import { TicketQueuePage } from '../pages/TicketQueuePage';
import { TicketFormPage } from '../pages/TicketFormPage';
import { TicketDetailPage } from '../pages/TicketDetailPage';

// Lower-impact axe findings are tracked by eye; asserting zero of every level fails on trivia.
const blocking = (v: { impact?: string | null }) => ['serious', 'critical'].includes(v.impact ?? '');

test.beforeEach(async ({ db }) => {
  await db.reset();
});

test('creates a ticket and shows it in the queue', async ({ page }) => {
  const form = new TicketFormPage(page);
  const queue = new TicketQueuePage(page);

  await form.goto();
  await form.fill({ subject: 'Printer offline on 3rd floor', body: 'Reported by facilities.', priority: 'P2' });

  // Wait for the POST and its redirect before leaving the page.
  await Promise.all([page.waitForURL(/\/app\/tickets\/\d+$/), form.submit()]);
  await expect(new TicketDetailPage(page).subject).toHaveText('Printer offline on 3rd floor');

  await queue.goto();
  await queue.expectCount(1);
  await expect(queue.row('Printer offline on 3rd floor')).toContainText('P2');
});

test('a past SLA shows the breach flag and appears in the breach view', async ({ page, db }) => {
  await db.seed({ subject: 'Badge reader dead', priority: 'P1', dueInMinutes: -5 });
  await db.seed({ subject: 'Monitor flickering', priority: 'P4', dueInMinutes: 240 });

  const queue = new TicketQueuePage(page);
  await queue.goto();

  await queue.expectBreached('Badge reader dead');
  await expect(queue.flag('Monitor flickering')).toHaveCount(0);

  await queue.gotoBreaches();
  await queue.expectCount(1);
  await expect(queue.row('Badge reader dead')).toBeVisible();
});

test('an in-progress ticket can also breach', async ({ page, db }) => {
  await db.seed({ subject: 'Escalated outage', priority: 'P1', status: 'IN_PROGRESS', dueInMinutes: -5 });

  const queue = new TicketQueuePage(page);
  await queue.goto();
  await queue.expectBreached('Escalated outage');

  await queue.gotoBreaches();
  await expect(queue.row('Escalated outage')).toBeVisible();
});

test('status only moves forward, one step at a time', async ({ page, db }) => {
  const id = await db.seed({ subject: 'VPN drops every hour', dueInMinutes: 240 });
  const detail = new TicketDetailPage(page);
  await detail.goto(id);

  await detail.expectStatus('OPEN');
  await expect(detail.nextStatusButton).toHaveText(/start/i);

  await detail.advance();
  await detail.expectStatus('IN_PROGRESS');

  // The change is stored, not just shown.
  await page.reload();
  await detail.expectStatus('IN_PROGRESS');
  await expect(detail.nextStatusButton).toHaveText(/resolve/i);

  await detail.advance();
  await detail.expectStatus('RESOLVED');
  await expect(detail.nextStatusButton).toHaveCount(0);
});

test('an empty queue shows the empty state', async ({ page }) => {
  const queue = new TicketQueuePage(page);
  await queue.goto();
  await expect(queue.emptyState).toBeVisible();
  await expect(queue.rows).toHaveCount(0);
});

test('the create form and a ticket page have no serious accessibility violations', async ({ page, db }) => {
  await page.goto('/app/tickets/new');
  let results = await new AxeBuilder({ page }).analyze();
  expect(results.violations.filter(blocking)).toEqual([]);

  const id = await db.seed({ subject: 'Accessibility fixture', dueInMinutes: 240 });
  await page.goto(`/app/tickets/${id}`);
  results = await new AxeBuilder({ page }).analyze();
  expect(results.violations.filter(blocking)).toEqual([]);
});
