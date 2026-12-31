/** Opt-in browser acceptance against the actual local Backend. No model/DB credentials are read here. */
import { readFile, mkdir, writeFile } from 'node:fs/promises';
import assert from 'node:assert/strict';
import { chromium } from 'playwright-core';

if (process.env.JOBI_FRONTEND_LIVE_TEST !== 'true') {
  console.log('SKIP: set JOBI_FRONTEND_LIVE_TEST=true to authorize the live browser acceptance test.');
  process.exit(0);
}
const base = process.env.JOBI_UI_TEST_URL || 'http://localhost:5173';
const text = await readFile(new URL('../../docs/DEMO_ACCOUNTS.md', import.meta.url), 'utf8');
const clean = value => value.replace(/[`*]/g, '').trim();
const accounts = text.split(/\r?\n/).filter(line => line.startsWith('|')).map(line => line.split('|').slice(1, -1).map(clean)).filter(cells => /candidate|ứng viên/i.test(cells[0] || '') && cells[1]?.includes('@'));
assert.ok(accounts.length, 'No existing Candidate demo account found; no account will be created.');
const selected = Number.parseInt(process.env.JOBI_LIVE_CANDIDATE_INDEX,10);
const account = Number.isInteger(selected)&&selected>=0&&selected<accounts.length?accounts[selected]:accounts.at(-1), created = new Set();
await mkdir('test-results', { recursive: true });
const browser = await chromium.launch({ executablePath: process.env.CHROME_PATH || 'C:/Program Files/Google/Chrome/Application/chrome.exe', headless: true });
const context = await browser.newContext({ viewport: { width: 1440, height: 1000 }, reducedMotion: 'reduce' });
const page = await context.newPage(), errors = [], report = { mocked: false, apiPosts: 0, cardsVerified: 0, cleanup: false };
page.setDefaultTimeout(20000);
page.on('pageerror', error => errors.push(error.name));
page.on('response', async response => {
  if (new URL(response.url()).pathname === '/api/v1/ai/conversations' && response.request().method() === 'POST' && response.status() === 201) {
    try { created.add((await response.json()).id); } catch { /* Cleanup also tracks the current metadata below. */ }
  }
});
const waitForTurn = async action => {
  const response = page.waitForResponse(response => /\/api\/v1\/ai\/conversations\/[^/]+\/messages$/.test(new URL(response.url()).pathname) && response.request().method() === 'POST', { timeout: 45000 });
  const started = Date.now();await action();const result = await response;report.apiPosts++;
  if (result.status() !== 200) throw new Error(`Live turn returned HTTP ${result.status()}; no automatic retry was performed.`);
  const turn = await result.json();assert.equal(turn.status, 'COMPLETED');
  return { turn, elapsedMs: Date.now() - started };
};
let failure;
try {
  console.log('LIVE: opening actual sign-in form.');
  await page.goto(base + '/login', { waitUntil: 'networkidle' });
  await page.getByLabel('Email', { exact: true }).fill(account[1]);await page.getByLabel('Mật khẩu', { exact: true }).fill(account[2]);
  const login = page.waitForResponse(response => new URL(response.url()).pathname === '/api/v1/auth/login' && response.request().method() === 'POST');await page.locator('.jr-submit').click();assert.equal((await login).status(), 200);
  await page.waitForURL('**/candidate', { timeout: 20000 });console.log('LIVE: Candidate signed in.');await page.goto(base, { waitUntil: 'networkidle' });
  await page.getByRole('button', { name: 'Mở Jobi – Trợ lý tìm việc', exact: true }).click();
  await page.getByRole('button', { name: 'Tạo hội thoại mới', exact: true }).waitFor({ state: 'visible' });
  await page.waitForFunction(() => !document.querySelector('.jobi-skeleton'));
  const create = page.waitForResponse(response => new URL(response.url()).pathname === '/api/v1/ai/conversations' && response.request().method() === 'POST');await page.getByRole('button', { name: 'Tạo hội thoại mới', exact: true }).click();created.add((await (await create).json()).id);
  console.log('LIVE: sending one actual recruitment question.');
  const first = await waitForTurn(async () => { await page.locator('#jobi-question').fill('Tìm việc Java đang tuyển');await page.getByRole('button', { name: 'Gửi câu hỏi', exact: true }).click(); });
  report.firstTurnMs = first.elapsedMs;report.firstTurnCards = first.turn.assistantMessage.jobs.length;report.fallbackNotices = first.turn.warnings.length;
  assert.ok(report.firstTurnCards > 0, 'Live query completed without Job Cards; no result is fabricated.');
  for (const job of first.turn.assistantMessage.jobs) {
    const actual = await page.request.get(base + '/api/v1/jobs/' + job.jobId);assert.equal(actual.status(), 200);const source = await actual.json();assert.equal(source.title, job.title);assert.equal(job.jobUrl, '/jobs/' + source.id);report.cardsVerified++;
  }
  await page.locator('[data-testid="jobi-job-card"]').first().waitFor();await page.screenshot({ path: 'test-results/jobi-live-desktop.png' });
  console.log('LIVE: verifying one follow-up question.');
  const followUp = await waitForTurn(async () => { await page.getByRole('button', { name: 'So sánh các vị trí này', exact: true }).last().click(); });
  report.followUpMs = followUp.elapsedMs;report.followUpCards = followUp.turn.assistantMessage.jobs.length;assert.ok(report.followUpCards > 0);
  const path = first.turn.assistantMessage.jobs[0].jobUrl;await page.locator('.jobi-job-bottom a').first().click();await page.waitForURL('**' + path);report.jobNavigation = true;
  await page.reload({ waitUntil: 'networkidle' });await page.getByRole('button', { name: 'Mở Jobi – Trợ lý tìm việc', exact: true }).click();await page.locator('[data-testid="jobi-job-card"]').first().waitFor();report.historyRestored = true;
  await page.setViewportSize({ width: 390, height: 844 });await page.screenshot({ path: 'test-results/jobi-live-mobile.png' });report.mobileNoHorizontalOverflow = await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth);
  await page.setViewportSize({ width: 1440, height: 1000 });
  await page.getByRole('button', { name: 'Lịch sử trò chuyện', exact: true }).click();await page.locator('.jobi-conversation.is-selected .jobi-icon-button').click();await page.getByRole('button', { name: 'Xóa lịch sử', exact: true }).click();
  await page.waitForFunction(() => !document.querySelector('.jobi-confirm'));report.uiDelete = true;
  assert.deepEqual(errors, []);report.browserErrors = errors.length;report.passed = true;
} catch (error) { report.passed = false;failure = error;report.failure = error.name; }
finally {
  console.log('LIVE: cleaning only conversations created by this test.');
  let cleaned = true;
  for (const id of created) {
    const result = await page.evaluate(async conversationId => {
      try { const { api } = await import('/src/api.js');await api.delete('/ai/conversations/' + conversationId,{signal:AbortSignal.timeout(12000)});return true; }
      catch (error) { return error.status === 404; }
    }, id).catch(() => false);cleaned &&= result;
  }
  report.cleanup = cleaned;
  await page.evaluate(async () => { const { api, clearTokens } = await import('/src/api.js');const refreshToken = localStorage.getItem('jc.refresh');try { if (refreshToken) await api.post('/auth/logout', { refreshToken },{signal:AbortSignal.timeout(12000)}); } catch {} clearTokens();window.dispatchEvent(new Event('jc:logout')); }).catch(() => {});
  await writeFile('test-results/jobi-live-result.json', JSON.stringify(report, null, 2));console.log(JSON.stringify(report));
  await context.close();await browser.close();
}
if (failure || !report.cleanup) { console.error(failure?.message || 'Live test cleanup could not be confirmed.');process.exitCode = 1; }
