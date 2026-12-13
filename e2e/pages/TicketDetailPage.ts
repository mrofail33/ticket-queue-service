import { type Page, type Locator, expect } from '@playwright/test';
import type { Status } from '../fixtures/db';

export class TicketDetailPage {
  constructor(private readonly page: Page) {}

  async goto(id: string) {
    await this.page.goto(`/app/tickets/${id}`);
  }

  get subject(): Locator {
    return this.page.getByTestId('ticket-subject');
  }

  get status(): Locator {
    return this.page.getByTestId('ticket-status');
  }

  /** One forward-only control; its label names the next step. */
  get nextStatusButton(): Locator {
    return this.page.getByTestId('status-next');
  }

  async advance() {
    await this.nextStatusButton.click();
  }

  async expectStatus(status: Status) {
    await expect(this.status).toHaveText(status);
  }
}
