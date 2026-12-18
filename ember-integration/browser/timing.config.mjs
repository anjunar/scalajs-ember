import { defineConfig } from '@playwright/test'

// The timing run of WL5.6 (docs/WORD-LEVEL-PLAN.md, 5.7.9), apart from the suite: one engine after
// the other, one worker, so that nothing else runs while a keystroke is timed. Run it alone, under
// the machine's load-run lock and on the performance cores (see timing/README.md):
//
//   EMBER_FIREFOX_CHANNEL=moz-firefox npx playwright test -c timing.config.mjs
const firefoxChannel = process.env.EMBER_FIREFOX_CHANNEL
const harness = `http://127.0.0.1:${process.env.EMBER_HARNESS_PORT ?? 4188}`

export default defineConfig({
  testDir: './timing',
  globalSetup: './timing/awake.setup.mjs',
  fullyParallel: false,
  workers: 1,
  timeout: 600_000,
  outputDir: '../../target/ember-timing-results',
  use: { baseURL: harness, viewport: { width: 1280, height: 900 } },
  projects: [
    { name: 'chromium', use: { browserName: 'chromium' } },
    {
      name: 'firefox',
      use: {
        browserName: 'firefox',
        ...(firefoxChannel ? { channel: firefoxChannel } : {}),
      },
    },
    { name: 'webkit', use: { browserName: 'webkit' } },
  ],
  webServer: {
    command: 'node server.mjs',
    url: harness,
    reuseExistingServer: false,
  },
})
