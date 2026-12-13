import { type Page } from '@playwright/test';
import type { Priority } from '../fixtures/db';

export type TicketInput = { subject: string; body: string; priority: Priority };

export class TicketFormPage {
  constructor(private readonly page: Page) {}

  async goto() {
    await this.page.goto('/app/tickets/new');
  }

  async fill({ subject, body, priority }: TicketInput) {
    await this.page.getByTestId('field-subject').fill(subject);
    await this.page.getByTestId('field-body').fill(body);
    // No due date: the service derives the SLA from the priority.
    await this.page.getByTestId('field-priority').selectOption(priority);
  }

  async submit() {
    await this.page.getByTestId('submit-ticket').click();
  }
}
