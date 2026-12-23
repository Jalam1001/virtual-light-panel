import { defineConfig, devices } from '@playwright/test';

const BASE = process.env.VLP_BASE_URL || 'http://127.0.0.1:8080/';

export default defineConfig({
  testDir: 'tests/e2e',
  timeout: 90_000,
  retries: 0,
  workers: 1,
  reporter: [['list'], ['json', { outputFile: 'test-results/e2e.json' }]],
  use: { baseURL: BASE, trace: 'off', actionTimeout: 15_000 },
  projects: [
    { name: 'tablet-landscape', use: { ...devices['Desktop Chrome'], viewport: { width: 1280, height: 800 }, hasTouch: true, isMobile: false } },
    { name: 'tablet-portrait', use: { ...devices['Desktop Chrome'], viewport: { width: 800, height: 1280 }, hasTouch: true } },
    { name: 'phone', use: { ...devices['Pixel 7'] } },
    { name: 'desktop', use: { ...devices['Desktop Chrome'], viewport: { width: 1600, height: 1000 } } },
  ],
  webServer: process.env.VLP_BASE_URL ? undefined : {
    command: 'python3 -m http.server 8080 --bind 127.0.0.1 --directory web',
    url: BASE,
    reuseExistingServer: true,
  },
});
