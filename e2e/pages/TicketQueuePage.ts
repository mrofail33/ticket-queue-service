import { type Page, type Locator, expect } from '@playwright/test';

/** The ticket list (/app/tickets) and the breach list (/app/breaches) share one layout. */
export class TicketQueuePage {
  constructor(private readonly page: Page) {}

  async goto() {
    await this.page.goto('/app/tickets');
  }

  async gotoBreaches() {
    await this.page.goto('/app/breaches');
  }

  get rows(): Locator {
    return this.page.getByTestId('ticket-row');
  }

  row(subject: string): Locator {
    return this.rows.filter({ hasText: subject });
  }

  flag(subject: string): Locator {
    return this.row(subject).getByTestId('overdue-flag');
  }

  get emptyState(): Locator {
    return this.page.getByTestId('empty-state');
  }

  async expectCount(n: number) {
    await expect(this.rows).toHaveCount(n);
  }

  async open(subject: string) {
    await this.row(subject).getByTestId('ticket-link').click();
  }

  /** The breach flag is written by the scheduled SLA check, so reload until it lands. */
  async expectBreached(subject: string) {
    await expect(async () => {
      await this.page.reload();
      await expect(this.flag(subject)).toBeVisible({ timeout: 500 });
    }).toPass({ timeout: 5_000 });
  }
}
