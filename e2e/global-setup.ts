import newman from 'newman';
import path from 'node:path';
import type { FullConfig } from '@playwright/test';

/**
 * Runs the Newman API checks once the app is up (Playwright starts webServer first) and
 * before any browser test. An API contract break stops the run here, not in a page test.
 */
export default async function globalSetup(config: FullConfig) {
  const baseUrl = config.projects[0].use.baseURL ?? 'http://127.0.0.1:8080';

  const summary = await new Promise<newman.NewmanRunSummary>((resolve, reject) => {
    newman.run(
      {
        collection: path.join(__dirname, 'api.postman_collection.json'),
        envVar: [{ key: 'baseUrl', value: baseUrl }],
        reporters: 'cli',
      },
      (err, result) => (err ? reject(err) : resolve(result)),
    );
  });

  const failures = summary.run.failures.length;
  if (failures > 0) {
    throw new Error(`Newman API checks failed (${failures}); skipping the browser suite.`);
  }
}
