import { test as base } from '@playwright/test';
import { Client } from 'pg';

export { expect } from '@playwright/test';

export type Priority = 'P1' | 'P2' | 'P3' | 'P4';
export type Status = 'OPEN' | 'IN_PROGRESS' | 'RESOLVED';

export type SeedTicket = {
  subject: string;
  body?: string;
  priority?: Priority;
  status?: Status;
  /** Minutes from now until the SLA is due; negative means already past due. */
  dueInMinutes: number;
};

export type Db = {
  reset(): Promise<void>;
  /** Inserts a ticket directly and returns its id (pg returns bigint as a string). */
  seed(ticket: SeedTicket): Promise<string>;
};

export const test = base.extend<{ db: Db }>({
  db: async ({}, use) => {
    // node-postgres wants the postgres:// form; the app reads the JDBC form from DATABASE_URL.
    const client = new Client({
      connectionString: process.env.PG_URL ?? 'postgres://postgres:postgres@localhost:5432/tickets_e2e',
    });
    await client.connect();

    const db: Db = {
      async reset() {
        await client.query('TRUNCATE ticket RESTART IDENTITY');
      },
      async seed(t) {
        const { rows } = await client.query<{ id: string }>(
          `INSERT INTO ticket (subject, body, priority, status, created_at, sla_due_at)
           VALUES ($1, $2, $3, $4, now(), now() + make_interval(mins => $5))
           RETURNING id`,
          [t.subject, t.body ?? 'Seeded by the e2e suite.', t.priority ?? 'P3', t.status ?? 'OPEN', t.dueInMinutes],
        );
        return rows[0].id;
      },
    };

    await use(db);
    await client.end();
  },
});
