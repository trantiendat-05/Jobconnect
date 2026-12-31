import test, { before, after } from 'node:test';
import assert from 'node:assert/strict';
import { randomUUID } from 'node:crypto';
import { mkdir } from 'node:fs/promises';
import { chromium } from 'playwright-core';

const base = process.env.JOBI_UI_TEST_URL || 'http://localhost:5173';
const userId = '00000000-0000-4000-8000-000000000001', jobId = '00000000-0000-4000-8000-000000000002', companyId = '00000000-0000-4000-8000-000000000003';
const stamp = '2026-12-27T10:00:00Z';
const card = { jobId, title: 'Vị trí Java dùng riêng trong kiểm thử', companyId, companyName: 'Công ty kiểm thử cô lập', companyLogoUrl: null, categoryName: 'Kiểm thử', location: 'Hà Nội', salaryMin: 10000000, salaryMax: 20000000, currency: 'VND', expiresAt: '2099-01-01T00:00:00Z', matchedSkills: ['Java'], missingSkills: [], jobUrl: `/jobs/${jobId}`, companyUrl: `/companies/${companyId}` };
const pageOf = (items, page, size = 20) => ({ content: items.slice(page * size, (page + 1) * size), page, size, totalElements: items.length, totalPages: Math.ceil(items.length / size) });
let browser;
before(async () => { browser = await chromium.launch({ executablePath: process.env.CHROME_PATH || 'C:/Program Files/Google/Chrome/Application/chrome.exe', headless: true }); await mkdir('test-results', { recursive: true }); });
after(async () => { await browser?.close(); });
async function eventually(check) { for (let i = 0; i < 100; i++) { if (await check()) return; await new Promise(resolve => setTimeout(resolve, 40)); } assert.fail('Expected browser condition was not reached'); }
async function setup(t, role = 'CANDIDATE', options = {}) {
  const context = await browser.newContext({ viewport: options.mobile ? { width: 390, height: 844 } : { width: 1440, height: 1000 }, reducedMotion: 'reduce' });
  t.after(() => context.close());
  const state = { role, userId, calls: [], conversations: [], owners: new Map(), messages: new Map(), turns: new Map(), mode: 'success', requestIds: [], postCount: 0, ...options };
  if (role) await context.addInitScript(() => { localStorage.setItem('jc.access', 'isolated-test-access'); localStorage.setItem('jc.refresh', 'isolated-test-refresh'); });
  const page = await context.newPage(), errors = []; page.on('pageerror', error => errors.push(error.name)); state.errors = errors;
  const json = (route, data, status = 200, headers = {}) => route.fulfill({ status, contentType: 'application/json', headers, body: JSON.stringify(data) });
  await context.route('**/api/v1/**', async route => {
    const request = route.request(), url = new URL(request.url()), path = url.pathname.replace('/api/v1', ''), method = request.method();
    state.calls.push({ path, method });
    if (path === '/users/me') return state.role ? json(route, { id: state.userId, email: 'isolated@example.test', role: state.role, active: true }) : json(route, {}, 401);
    if (path === '/auth/logout') { state.role = null; return route.fulfill({ status: 204 }); }
    if (path === '/auth/refresh') { state.refreshCount = (state.refreshCount || 0) + 1; return state.refreshFail ? json(route, {}, 401) : json(route, { accessToken: 'renewed-isolated-access', refreshToken: 'renewed-isolated-refresh' }); }
    if (path === '/auth/login') { state.role = 'CANDIDATE'; state.userId = '00000000-0000-4000-8000-000000000099'; return json(route, { accessToken: 'new-isolated-access', refreshToken: 'new-isolated-refresh' }); }
    if (path.startsWith('/ai/conversations')) {
      if (state.expireOnce) { state.expireOnce = false; return json(route, {}, 401); }
      if (state.denied) return json(route, { message: 'Không được truy cập' }, state.denied);
      if (path === '/ai/conversations') {
        if (method === 'GET') return json(route, pageOf(state.conversations.filter(c => !state.owners.has(c.id) || state.owners.get(c.id) === state.userId), Number(url.searchParams.get('page') || 0)));
        if (method === 'DELETE') { state.conversations = []; state.messages.clear(); return route.fulfill({ status: 204 }); }
        if (method === 'POST') { const conversation = { id: randomUUID(), title: 'Cuộc trò chuyện mới', createdAt: stamp, updatedAt: stamp }; state.conversations.unshift(conversation); state.owners.set(conversation.id, state.userId); state.messages.set(conversation.id, []); return json(route, conversation, 201); }
      }
      const match = path.match(/^\/ai\/conversations\/([^/]+)(?:\/(messages|turns)(?:\/([^/]+))?)?$/);
      if (!match) return json(route, {}, 404);
      const [, id, part, requestId] = match;
      if (!state.conversations.some(item => item.id === id)) return json(route, {}, 404);
      if (state.owners.has(id) && state.owners.get(id) !== state.userId) return json(route, {}, 404);
      if (method === 'DELETE') { state.conversations = state.conversations.filter(item => item.id !== id); state.messages.delete(id); return route.fulfill({ status: 204 }); }
      if (part === 'messages' && method === 'GET') return json(route, pageOf((state.messages.get(id) || []).filter(message => !state.holdProcessing || message.role === 'USER'), Number(url.searchParams.get('page') || 0)));
      if (part === 'turns') {
        state.pollCount = (state.pollCount || 0) + 1;
        const turn = state.turns.get(requestId);return json(route, turn && state.holdProcessing ? { ...turn, status: 'PROCESSING', assistantMessage: null } : turn || {}, turn ? 200 : 404);
      }
      if (part === 'messages' && method === 'POST') {
        const payload = request.postDataJSON();state.postCount++; state.requestIds.push(payload.clientRequestId); state.lastPayload = payload;
        if (state.mode === 'quota') return json(route, { message: 'Bạn đã dùng đủ 20 câu hỏi hôm nay. Vui lòng quay lại ngày mai.' }, 429, { 'Retry-After': '60' });
        const userMessage = { id: randomUUID(), role: 'USER', content: payload.content, createdAt: stamp, answerBlocks: [], jobs: [], sources: [] };
        const assistantMessage = { id: randomUUID(), role: 'ASSISTANT', content: state.answer || '**Kết quả đã kiểm tra** từ API cô lập.', createdAt: stamp, verifiedAt: stamp,
          answerBlocks: state.answerBlocks || (state.mode === 'fallback' ? [{ type: 'NOTICE', text: 'Tạm dùng kết quả từ khóa/bộ lọc vì semantic search chưa sẵn sàng.' }] : []), jobs: state.noCards ? [] : state.cards || [card], sources: [], suggestedQuestions: state.suggestions || ['So sánh các vị trí này'], presentation: state.presentation || null };
        const turn = { turnId: randomUUID(), clientRequestId: payload.clientRequestId, status: 'COMPLETED', userMessage, assistantMessage, appliedFilters: {}, usedProfile: payload.useProfile, verifiedAt: stamp, warnings: [] };
        state.turns.set(payload.clientRequestId, turn);
        state.messages.set(id, [...(state.messages.get(id) || []), userMessage, assistantMessage]);
        state.conversations.find(item => item.id === id).title = payload.content.slice(0, 40);
        if (state.mode === 'network') return route.abort('failed');
        if (state.mode === 'unavailable') { turn.status = 'FAILED';turn.assistantMessage = null;turn.warnings = ['Lượt xử lý đã kết thúc: HTTP_503'];state.messages.set(id, [userMessage]);return json(route, { message: 'Gemini unavailable' }, 503); }
        if (state.mode === 'slow') { if (state.release) await state.release; else await new Promise(resolve => setTimeout(resolve, 30000)); }
        return json(route, turn);
      }
    }
    if (path === '/categories' || path === '/skills') return json(route, []);
    if (path === `/jobs/${jobId}`) return json(route, { id: jobId, ...card, status: 'OPEN', description: 'Dữ liệu chỉ dùng trong kiểm thử UI', requirements: 'Java', benefits: 'Phục vụ kiểm thử', publishedAt: stamp, skillIds: [] });
    if (path === `/companies/${companyId}`) return json(route, { id: companyId, name: card.companyName });
    if (path.includes('/profile')) return json(route, { fullName: 'Người kiểm thử cô lập', headline: '' });
    return json(route, pageOf([], 0));
  });
  await page.goto(base, { waitUntil: 'networkidle' });
  return { page, context, state };
}
const open = async page => { await page.getByRole('button', { name: 'Mở Jobi – Trợ lý tìm việc', exact: true }).click(); await page.locator('#jobi-question').waitFor(); await eventually(async () => !await page.locator('.jobi-skeleton').count()); };
const send = async (page, text = 'Tìm việc Java') => { await page.locator('#jobi-question').fill(text); await page.getByRole('button', { name: 'Gửi câu hỏi', exact: true }).click(); };
const searchPresentation = (overrides = {}) => ({ answerType: 'SEARCH', searchStatus: 'MATCH', needsClarification: false, dataChanged: false,
  criteria: [{ key: 'QUERY', label: 'Từ khóa', value: 'Java Fresher', clearQuestion: 'Bỏ điều kiện từ khóa' }, { key: 'LOCATION', label: 'Địa điểm', value: 'Hà Nội', clearQuestion: 'Không giới hạn địa điểm nữa' }, { key: 'WORKPLACE_TYPE', label: 'Hình thức', value: 'HYBRID', clearQuestion: 'Bỏ điều kiện hình thức làm việc' }, { key: 'SALARY', label: 'Khoảng lương', value: '10000000 – chưa giới hạn trên VND', clearQuestion: 'Bỏ điều kiện lương' }],
  positions: [{ jobId, ordinal: 1 }], ...overrides });

test('criteria chips are expandable, survive reload, and require confirmation before changing filters', async t => {
  const { page, state } = await setup(t, 'CANDIDATE', { presentation: searchPresentation() });await open(page);await send(page);
  await page.locator('.jobi-search-summary').waitFor();assert.equal(await page.locator('.jobi-criterion').count(), 3);
  await page.getByRole('button', { name: 'Xem thêm 1 tiêu chí', exact: true }).click();assert.equal(await page.locator('.jobi-criterion').count(), 4);
  await page.getByRole('button', { name: 'Bỏ tiêu chí địa điểm', exact: true }).click();await page.getByRole('alertdialog').waitFor();assert.equal(state.postCount, 1);
  await page.getByRole('button', { name: 'Giữ lại', exact: true }).click();assert.equal(state.postCount, 1);
  assert.equal(await page.getByRole('button', { name: 'Bỏ tiêu chí địa điểm', exact: true }).evaluate(el => el === document.activeElement), true);
  await page.reload({ waitUntil: 'networkidle' });await open(page);await page.locator('.jobi-search-summary').waitFor();assert.equal(state.postCount, 1);
  await page.getByRole('button', { name: 'Bỏ tiêu chí địa điểm', exact: true }).click();
  state.presentation = searchPresentation({ criteria: searchPresentation().criteria.filter(c => c.key !== 'LOCATION') });
  await page.getByRole('button', { name: 'Xác nhận và tìm lại', exact: true }).click();await eventually(() => state.postCount === 2);
  assert.equal(state.lastPayload.content, 'Không giới hạn địa điểm nữa');
  await eventually(async () => await page.locator('.jobi-search-summary').count() === 2);assert.equal(await page.getByRole('button', { name: 'Bỏ tiêu chí địa điểm', exact: true }).count(), 0);
  const area=await page.locator('.jobi-messages').boundingBox(), summary=await page.locator('.jobi-search-summary').last().boundingBox();
  assert.ok(summary.y >= area.y && summary.y < area.y + 100, 'new answer begins with visible criteria rather than scrolling past the cards');
  await page.screenshot({ path: 'test-results/jobi-stage4-criteria-desktop.png' });assert.deepEqual(state.errors, []);
});

test('a partial result explains the caveat on its own card and keeps the original detail ordinal', async t => {
  const { page, state } = await setup(t, 'CANDIDATE', { presentation: searchPresentation({ answerType: 'JOB_DETAIL', searchStatus: 'NEAR', positions: [{ jobId, ordinal: 2 }] }), answerBlocks: [{ type: 'NOTICE', resourceId: jobId, text: 'Chưa thấy bằng chứng Kubernetes trong tin này.' }] });
  await open(page);await send(page);await page.locator('.jobi-job-position').waitFor();assert.equal(await page.locator('.jobi-job-position').textContent(), 'Vị trí 2');
  assert.equal(await page.locator('.jobi-result-status').textContent(), 'Gần phù hợp');assert.equal(await page.locator('.jobi-card-caveat').count(), 1);
  assert.equal(await page.locator('.jobi-notice').count(), 0);await page.locator('.jobi-card-caveat summary').click();assert.match(await page.locator('.jobi-card-caveat').textContent(), /Kubernetes/);
  await page.getByRole('button', { name: 'Hỏi về yêu cầu vị trí 2', exact: true }).click();await eventually(() => state.postCount === 2);assert.equal(state.lastPayload.content, 'Yêu cầu của vị trí thứ 2 là gì?');assert.deepEqual(state.errors, []);
});

for (const [status, label, copy] of [['NO_MATCH', 'Chưa có kết quả phù hợp', 'Chưa có tin khớp'], ['INCOMPLETE', 'Cần kiểm tra thêm', 'không có nghĩa']]) test(`${status} has truthful status, no fake cards and confirmed relaxation only`, async t => {
  const { page, state } = await setup(t, 'CANDIDATE', { noCards: true, presentation: searchPresentation({ searchStatus: status, positions: [] }), suggestions: ['Không giới hạn địa điểm nữa'] });
  await open(page);await send(page);await page.locator('.jobi-result-status').waitFor();assert.equal(await page.locator('.jobi-result-status').textContent(), label);
  assert.match(await page.locator('.jobi-result-note').textContent(), new RegExp(copy));assert.equal(await page.locator('[data-testid="jobi-job-card"]').count(), 0);
  await page.getByRole('button', { name: 'Không giới hạn địa điểm nữa', exact: true }).click();await page.getByRole('alertdialog').waitFor();assert.equal(state.postCount, 1);
  await page.keyboard.press('Escape');assert.equal(await page.getByRole('alertdialog').count(), 0);assert.equal(state.postCount, 1);
});

test('clarification focuses the composer without using a question, advice has its own truthful label', async t => {
  const { page, state } = await setup(t, 'CANDIDATE', { noCards: true, presentation: searchPresentation({ answerType: 'CLARIFICATION', searchStatus: null, needsClarification: true, positions: [] }), answer: 'Bạn muốn mức lương bằng đơn vị tiền nào?' });
  await open(page);await send(page);await page.getByRole('button', { name: 'Bổ sung thông tin', exact: true }).click();assert.equal(state.postCount, 1);
  assert.equal(await page.locator('#jobi-question').evaluate(el => el === document.activeElement), true);
  state.presentation = { answerType: 'CV_ADVICE', searchStatus: null, criteria: [], positions: [], needsClarification: false, dataChanged: false };state.answer = 'Hãy trình bày dự án và vai trò của bạn trong CV.';
  await send(page, 'Hướng dẫn viết CV');await eventually(async () => await page.locator('.jobi-result-status').count() === 2);
  assert.equal(await page.locator('.jobi-result-status').last().textContent(), 'Tư vấn CV');assert.equal(await page.locator('.jobi-context-bar').count(), 0);assert.equal(await page.locator('[data-testid="jobi-job-card"]').count(), 0);
});

test('mobile criteria and confirmation fit the viewport; changed data prevents ordinal actions', async t => {
  const { page } = await setup(t, 'CANDIDATE', { mobile: true, presentation: searchPresentation({ dataChanged: true, searchStatus: 'INCOMPLETE' }) });
  await open(page);await send(page);await page.locator('.jobi-search-summary').waitFor();
  assert.equal(await page.getByRole('button', { name: 'Hỏi về yêu cầu vị trí 1', exact: true }).count(), 0);
  await page.getByRole('button', { name: 'Bỏ tiêu chí địa điểm', exact: true }).click();await page.getByRole('alertdialog').waitFor();
  const rect = await page.getByRole('alertdialog').boundingBox();assert.ok(rect.x >= 0 && rect.x + rect.width <= 390 && rect.y >= 0 && rect.y + rect.height <= 844);
  assert.equal(await page.evaluate(() => document.documentElement.scrollWidth > innerWidth), false);
  await page.getByRole('button', { name: 'Giữ lại', exact: true }).click();await page.screenshot({ path: 'test-results/jobi-stage4-mobile.png' });
});

test('legacy answers stay neutral and unsafe presentation metadata is never HTML or a new action', async t => {
  const { page, state } = await setup(t);await open(page);await send(page);await page.locator('[data-testid="jobi-job-card"]').waitFor();
  assert.equal(await page.locator('.jobi-search-summary').count(), 0);assert.equal(await page.locator('.jobi-context-bar').count(), 0);
  state.presentation = searchPresentation({ criteria: [{ key: 'LOCATION', label: 'Địa điểm', value: '<img src=x onerror="window.jobiXss=9">', clearQuestion: 'Xóa dữ liệu' }] });
  await send(page);await page.locator('.jobi-search-summary').waitFor();assert.equal(await page.locator('.jobi-criterion img,.jobi-criterion button').count(), 0);assert.equal(await page.evaluate(() => window.jobiXss), undefined);
});

test('reading older messages during processing is preserved until the new-answer button is selected', async t => {
  let release;const wait = new Promise(resolve => { release = resolve; });t.after(() => release());
  const { page, state } = await setup(t, 'CANDIDATE', { presentation: searchPresentation(), answer: 'Thông tin tham khảo trong kiểm thử.\n\n'.repeat(25) });
  await open(page);await send(page);await page.locator('.jobi-search-summary').waitFor();
  state.mode = 'slow';state.release = wait;await send(page, 'Cho tôi biết thêm');await eventually(() => state.postCount === 2);
  await page.locator('.jobi-messages').hover();await page.mouse.wheel(0, -5000);await page.waitForTimeout(150);
  const before = await page.locator('.jobi-messages').evaluate(element => element.scrollTop);release();
  await page.getByRole('button', { name: 'Có phản hồi mới · Xem ngay', exact: true }).waitFor();
  assert.ok(Math.abs(await page.locator('.jobi-messages').evaluate(element => element.scrollTop) - before) < 30);
  await page.getByRole('button', { name: 'Có phản hồi mới · Xem ngay', exact: true }).click();assert.equal(await page.locator('.jobi-new-answer').count(), 0);
  const area = await page.locator('.jobi-messages').boundingBox(), summary = await page.locator('.jobi-search-summary').last().boundingBox();assert.ok(summary.y >= area.y && summary.y < area.y + 100);
});

for (const role of [null, 'EMPLOYER', 'ADMIN']) test(`widget is absent for ${role || 'Guest'} and makes no AI requests`, async t => {
  const { page, state } = await setup(t, role);assert.equal(await page.locator('[data-testid="jobi-widget"]').count(), 0);assert.equal(state.calls.filter(call => call.path.startsWith('/ai/')).length, 0);
});
test('Candidate: desktop layout, real-shaped DTO, safe job card navigation, follow-up and route persistence', async t => {
  const { page, state } = await setup(t);await open(page);
  const rect = await page.locator('#jobi-panel').boundingBox();assert.equal(rect.width, 440);assert.equal(rect.height, 660);
  await page.screenshot({ path: 'test-results/jobi-desktop-welcome.png' });
  await page.getByLabel('Tham khảo kỹ năng và địa điểm từ hồ sơ').check();await send(page);
  await page.locator('[data-testid="jobi-job-card"]').waitFor();assert.equal(state.lastPayload.useProfile, true);assert.match(state.requestIds[0], /^[\da-f-]{36}$/);
  assert.equal(await page.locator('.jobi-markdown strong').first().textContent(), 'Kết quả đã kiểm tra');
  await page.getByRole('button', { name: 'So sánh các vị trí này' }).last().click();await eventually(() => state.postCount === 2);await eventually(async () => await page.locator('[data-testid="jobi-job-card"]').count() === 2);
  await page.locator('.jobi-job-bottom a').first().click();await eventually(() => page.url().endsWith(`/jobs/${jobId}`));assert.equal(await page.locator('#jobi-panel').count(), 1);
  await page.screenshot({ path: 'test-results/jobi-desktop-answer.png' });assert.deepEqual(state.errors, []);
});
test('window controls, close/reopen and reload restore server history', async t => {
  const { page, state } = await setup(t);await open(page);await send(page);await page.locator('[data-testid="jobi-job-card"]').waitFor();
  assert.equal(await page.getByRole('button', { name: 'Thu nhỏ Jobi', exact: true }).count(), 0);
  assert.equal(await page.locator('.jobi-disclaimer').textContent(), 'Jobi có thể mắc sai sót. Hãy kiểm tra thông tin quan trọng');
  await page.getByRole('button', { name: 'Mở rộng cửa sổ', exact: true }).click();assert.equal((await page.locator('#jobi-panel').boundingBox()).width, 760);
  await page.getByRole('button', { name: 'Thu gọn cửa sổ', exact: true }).click();await page.getByRole('button', { name: 'Đóng Jobi', exact: true }).click();assert.equal(await page.locator('#jobi-panel').count(), 0);
  await open(page);await page.getByRole('button', { name: 'Đóng Jobi', exact: true }).click();await open(page);assert.equal(state.postCount, 1);
  await page.reload({ waitUntil: 'networkidle' });await open(page);await page.locator('[data-testid="jobi-job-card"]').waitFor();assert.equal(state.postCount, 1);
  const stored = await page.evaluate(() => [...Array(sessionStorage.length)].map((_, i) => sessionStorage.getItem(sessionStorage.key(i))).join(''));
  assert.equal(stored.includes('Tìm việc Java'), false);assert.deepEqual(state.errors, []);
});
test('receiving an answer does not redundantly reload the hidden conversation list', async t => {
  const { page, state } = await setup(t);await open(page);const before=state.calls.filter(c=>c.path==='/ai/conversations'&&c.method==='GET').length;
  await send(page);await page.locator('[data-testid="jobi-job-card"]').waitFor();assert.equal(state.calls.filter(c=>c.path==='/ai/conversations'&&c.method==='GET').length,before);
  await page.getByRole('button',{name:'Lịch sử trò chuyện',exact:true}).click();await page.locator('.jobi-conversation').waitFor();assert.ok(state.calls.filter(c=>c.path==='/ai/conversations'&&c.method==='GET').length>before);
});
test('history creates/switches conversations and requires confirmation for single/all deletion', async t => {
  const { page, state } = await setup(t);await open(page);await send(page);await page.locator('[data-testid="jobi-job-card"]').waitFor();
  const first = state.conversations[0].id;await page.getByRole('button', { name: 'Tạo hội thoại mới', exact: true }).click();await eventually(() => state.conversations.length === 2);
  await page.getByRole('button', { name: 'Lịch sử trò chuyện', exact: true }).click();await page.locator('.jobi-conversation').nth(1).locator('.jobi-conversation-select').click();await page.locator('[data-testid="jobi-job-card"]').waitFor();
  await page.getByRole('button', { name: 'Lịch sử trò chuyện', exact: true }).click();await page.locator('.jobi-conversation').filter({ hasText: 'Tìm việc Java' }).getByRole('button', { name: /^Xóa hội thoại/ }).click();
  await page.getByRole('button', { name: 'Giữ lại', exact: true }).click();assert.equal(state.conversations.length, 2);
  await page.locator('.jobi-conversation').filter({ hasText: 'Tìm việc Java' }).getByRole('button', { name: /^Xóa hội thoại/ }).click();await page.getByRole('button', { name: 'Xóa lịch sử', exact: true }).click();await eventually(() => !state.conversations.some(c => c.id === first));
  await page.getByRole('button', { name: 'Xóa toàn bộ lịch sử', exact: true }).click();await page.getByRole('button', { name: 'Xóa lịch sử', exact: true }).click();await eventually(() => state.conversations.length === 0);assert.equal(state.calls.filter(c => c.method === 'DELETE').length, 2);
});
test('mobile is fullscreen, keyboard focus stays in dialog and job link closes chat', async t => {
  const { page } = await setup(t, 'CANDIDATE', { mobile: true });await open(page);
  const rect = await page.locator('#jobi-panel').boundingBox();assert.equal(rect.width, 390);assert.equal(rect.height, 844);assert.equal(await page.locator('#jobi-panel').getAttribute('aria-modal'), 'true');
  await page.getByRole('button', { name: 'Lịch sử trò chuyện', exact: true }).focus();await page.keyboard.press('Shift+Tab');assert.equal(await page.getByLabel('Tham khảo kỹ năng và địa điểm từ hồ sơ').evaluate(element => element === document.activeElement), true);
  await page.keyboard.press('Tab');assert.equal(await page.getByRole('button', { name: 'Lịch sử trò chuyện', exact: true }).evaluate(element => element === document.activeElement), true);
  assert.equal(await page.evaluate(() => document.documentElement.scrollWidth > window.innerWidth), false);
  await page.screenshot({ path: 'test-results/jobi-mobile-welcome.png' });
  await page.locator('#jobi-question').focus();await page.keyboard.press('Shift+Enter');assert.equal(await page.locator('#jobi-question').inputValue(), '\n');
  await send(page);await page.locator('[data-testid="jobi-job-card"]').waitFor();await page.screenshot({ path: 'test-results/jobi-mobile-answer.png' });await page.locator('.jobi-job-bottom a').click();assert.equal(await page.locator('#jobi-panel').count(), 0);assert.equal(await page.evaluate(() => document.body.style.overflow), '');
});
test('safe Markdown rejects HTML, scripts, images and malicious links', async t => {
  const { page } = await setup(t, 'CANDIDATE', { answer: '**An toàn**\n\n<script>window.jobiXss=1</script>\n\n<img src=x onerror="window.jobiXss=2">\n\n[Nguy hiểm](javascript:alert(1)) ![tracking](https://evil.invalid/x) [Ngoài](https://evil.invalid) [Trang quản trị](/admin)' });
  await open(page);await send(page);await page.locator('.jobi-markdown strong').waitFor();assert.equal(await page.evaluate(() => window.jobiXss), undefined);
  assert.equal(await page.locator('.jobi-markdown script,.jobi-markdown img,.jobi-markdown a').count(), 0);assert.deepEqual((await page.locator('.jobi-markdown').textContent()).includes('An toàn'), true);
});
test('quota and provider-unavailable errors are explicit, never fabricate success', async t => {
  const { page, state } = await setup(t, 'CANDIDATE', { mode: 'quota' });await open(page);await send(page);await page.getByRole('alert').filter({ hasText: '20 câu hỏi' }).waitFor();assert.equal(state.postCount, 1);assert.equal(await page.locator('[data-testid="jobi-job-card"]').count(), 0);
  assert.equal(await page.getByRole('button', { name: 'Gửi câu hỏi', exact: true }).isDisabled(), true);
  state.mode = 'unavailable';await page.clock.install();await page.clock.fastForward(61000);await send(page);await eventually(() => state.pollCount > 0);await page.getByRole('alert').filter({ hasText: 'Jobi' }).waitFor();assert.equal(await page.locator('[data-testid="jobi-job-card"]').count(), 0);assert.equal(state.postCount, 2);
  const retry = page.getByRole('button', { name: 'Thử lại', exact: true });
  await retry.waitFor();
  assert.equal(await page.locator('#jobi-question').inputValue(), 'Tìm việc Java');
  assert.equal(state.postCount, 2);
  state.mode = 'success';
  await retry.click();
  await page.locator('[data-testid="jobi-job-card"]').first().waitFor();
  assert.equal(state.postCount, 3);
});
test('fallback, out-of-scope and no-result responses display Backend content faithfully', async t => {
  const { page, state } = await setup(t, 'CANDIDATE', { mode: 'fallback' });await open(page);await send(page);
  await page.locator('[data-testid="jobi-job-card"]').waitFor();
  assert.equal(await page.locator('.jobi-notice').count(), 0);
  assert.equal(await page.getByText('Kết quả có thể chưa đầy đủ.', { exact: true }).count(), 0);
  state.mode = 'success';state.noCards = true;state.answer = 'Mình chỉ hỗ trợ câu hỏi về việc làm và nghề nghiệp.';await send(page, 'Nấu món gì?');await eventually(async () => (await page.locator('.jobi-markdown').allTextContents()).some(text => text.includes('chỉ hỗ trợ')));
  state.answer = 'Mình chưa tìm thấy tin đang tuyển phù hợp.';await send(page, 'Tìm việc chưa có');await eventually(async () => (await page.locator('.jobi-markdown').allTextContents()).some(text => text.includes('chưa tìm thấy')));assert.equal(state.postCount, 3);
});
test('network loss recovers by request ID without a second POST', async t => {
  const { page, state } = await setup(t, 'CANDIDATE', { mode: 'network' });await open(page);await send(page);await page.locator('[data-testid="jobi-job-card"]').waitFor();assert.equal(state.postCount, 1);assert.ok(state.pollCount > 0);
});
test('expired JWT refresh uses the existing client and logout clears all private UI state', async t => {
  const { page, state } = await setup(t);state.expireOnce = true;await open(page);await send(page);await page.locator('[data-testid="jobi-job-card"]').waitFor();assert.equal(state.refreshCount, 1);
  await page.evaluate(() => { localStorage.removeItem('jc.access');localStorage.removeItem('jc.refresh');window.dispatchEvent(new Event('jc:logout')); });
  await eventually(async () => await page.locator('[data-testid="jobi-widget"]').count() === 0);
  assert.equal(await page.evaluate(() => sessionStorage.getItem('jc.jobi.00000000-0000-4000-8000-000000000001')), null);
});
test('polling allows closing the panel, deduplicates submit and stops after completion', async t => {
  let release;const wait = new Promise(resolve => { release = resolve; });t.after(() => release());
  const { page, state } = await setup(t, 'CANDIDATE', { mode: 'slow', release: wait });await open(page);await page.clock.install();await send(page);await eventually(() => state.postCount === 1);
  assert.equal(await page.getByRole('button', { name: 'Gửi câu hỏi', exact: true }).isDisabled(), true);await page.getByRole('button', { name: 'Đóng Jobi', exact: true }).click();
  await page.clock.fastForward(6600);await eventually(() => state.pollCount > 0);await open(page);await page.locator('[data-testid="jobi-job-card"]').waitFor();
  const count = state.pollCount;await page.clock.fastForward(40000);assert.equal(state.pollCount, count);assert.equal(state.postCount, 1);release();
});
test('polling pauses after a bounded window and manual status check never resends', async t => {
  let release;const waiting = new Promise(resolve => { release = resolve; });t.after(() => release());
  const { page, state } = await setup(t, 'CANDIDATE', { mode: 'slow', release: waiting, holdProcessing: true });await open(page);await page.clock.install();await send(page);await eventually(() => state.postCount === 1);
  await page.clock.fastForward(71000);await page.getByText('Đang chờ kết nối lại', { exact: true }).waitFor();
  const polls = state.pollCount;await page.clock.fastForward(20000);assert.equal(state.pollCount, polls);assert.equal(state.postCount, 1);
  state.holdProcessing = false;await page.getByRole('button', { name: 'Kiểm tra kết quả', exact: true }).click();await page.clock.fastForward(1);await page.locator('[data-testid="jobi-job-card"]').waitFor();assert.equal(state.postCount, 1);release();
});
test('reload during processing resumes GET status using the same clientRequestId', async t => {
  let release;const waiting = new Promise(resolve => { release = resolve; });t.after(() => release());
  const { page, state } = await setup(t, 'CANDIDATE', { mode: 'slow', release: waiting, holdProcessing: true });await open(page);await send(page);await eventually(() => state.postCount === 1);
  const original = state.requestIds[0];await page.reload({ waitUntil: 'networkidle' });state.holdProcessing = false;await open(page);await page.locator('[data-testid="jobi-job-card"]').waitFor();
  assert.equal(state.postCount, 1);assert.equal(state.calls.some(call => call.path.endsWith('/turns/' + original)), true);release();
});
test('logout during processing aborts requests and stops further polling', async t => {
  let release;const waiting = new Promise(resolve => { release = resolve; });t.after(() => release());
  const { page, state } = await setup(t, 'CANDIDATE', { mode: 'slow', release: waiting, holdProcessing: true });await open(page);await page.clock.install();await send(page);await eventually(() => state.postCount === 1);
  await page.evaluate(() => { localStorage.clear();window.dispatchEvent(new Event('jc:logout')); });await eventually(async () => !await page.locator('[data-testid="jobi-widget"]').count());
  const polls = state.pollCount || 0;await page.clock.fastForward(80000);assert.equal(state.pollCount || 0, polls);assert.equal(state.postCount, 1);release();
});
test('failed refresh removes private conversation state instead of retaining an expired session', async t => {
  const { page, state } = await setup(t, 'CANDIDATE', { refreshFail: true });state.expireOnce = true;
  await page.getByRole('button', { name: 'Mở Jobi – Trợ lý tìm việc', exact: true }).click();await eventually(async () => !await page.locator('[data-testid="jobi-widget"]').count());
  assert.equal(state.refreshCount, 1);assert.equal(await page.evaluate(() => localStorage.getItem('jc.access')), null);
});
test('switching accounts does not restore previous Candidate messages or metadata', async t => {
  const { page, state } = await setup(t);await open(page);await send(page, 'Nội dung riêng của ứng viên A');await page.locator('[data-testid="jobi-job-card"]').waitFor();const id = state.conversations[0].id;
  await page.getByRole('button', { name: 'Đóng Jobi', exact: true }).click();await page.locator('.jc-account-toggle').click();await page.getByRole('button', { name: 'Đăng xuất', exact: true }).click();
  await page.goto(base + '/login', { waitUntil: 'networkidle' });await page.getByLabel('Email', { exact: true }).fill('second@isolated.test');await page.getByLabel('Mật khẩu', { exact: true }).fill('Isolated-test-only');await page.locator('.jr-submit').click();
  await eventually(() => state.userId.endsWith('0099'));const before = state.calls.length;await open(page);
  assert.equal(await page.locator('.jobi-message').count(), 0);assert.equal(state.calls.slice(before).some(call => call.path.includes(id)), false);
  assert.equal(await page.evaluate(() => sessionStorage.getItem('jc.jobi.00000000-0000-4000-8000-000000000001')), null);
});
test('conversation/message pagination and foreign conversation 404', async t => {
  const { page, state } = await setup(t);
  for (let i = 0; i < 21; i++) { const id = randomUUID();state.conversations.push({ id, title: 'Hội thoại kiểm thử ' + i, createdAt: stamp, updatedAt: stamp });state.messages.set(id, []); }
  const first = state.conversations[0].id;
  state.messages.set(first, Array.from({ length: 41 }, (_, i) => ({ id: randomUUID(), role: 'USER', content: 'Tin kiểm thử ' + i, createdAt: stamp })));
  await open(page);assert.equal(await page.locator('.jobi-message').count(), 1);await page.getByRole('button', { name: 'Tải tin nhắn trước', exact: true }).click();await eventually(async () => await page.locator('.jobi-message').count() === 21);
  await page.getByRole('button', { name: 'Lịch sử trò chuyện', exact: true }).click();await page.getByRole('button', { name: 'Xem thêm hội thoại', exact: true }).click();await eventually(async () => await page.locator('.jobi-conversation').count() === 21);
  const foreign = randomUUID();state.conversations.push({ id: foreign, title: 'PRIVATE FOREIGN', createdAt: stamp, updatedAt: stamp });state.owners.set(foreign, randomUUID());
  await page.evaluate(id => sessionStorage.setItem('jc.jobi.00000000-0000-4000-8000-000000000001', JSON.stringify({ activeId: id })), foreign);
  await page.reload({ waitUntil: 'networkidle' });await open(page);await page.getByRole('alert').filter({ hasText: 'không còn tồn tại' }).waitFor();assert.equal(await page.locator('.jobi-message').count(), 0);
});

test('welcome requires consent for the profile suggestion and sends it only once', async t => {
  const { page, state } = await setup(t);
  await open(page);
  const button = page.getByRole('button', { name: 'Tìm việc phù hợp với hồ sơ của mình' });
  await button.click();
  await page.keyboard.press('Escape');
  assert.equal(await button.evaluate(el => el === document.activeElement), true);
  assert.equal(state.postCount, 0);
  await button.click();
  await page.getByRole('button', {name: 'Đồng ý và tìm việc'}).click();
  await page.locator('.jobi-job-card').waitFor();
  assert.equal(state.postCount, 1);
  assert.equal(state.lastPayload.useProfile, true);
});

test('copy uses readable answer and verified job paths, handles clipboard denial', async t => {
  const { page, state } = await setup(t);
  await page.evaluate(() => Object.defineProperty(navigator, 'clipboard', {value: {
    writeText: async text => { if (window.denyCopy) throw Error(); window.copied = text; }
  }}));
  await open(page); await send(page);
  const button = page.getByRole('button', {name: 'Sao chép câu trả lời'});
  await button.click();
  await page.getByText('Đã sao chép').waitFor();
  const value = await page.evaluate(() => window.copied);
  assert.ok(value.includes(card.title) && value.includes('/jobs/' + jobId));
  assert.ok(!value.includes(state.requestIds[0]));
  await page.evaluate(() => {window.denyCopy = true;});
  await button.click();
  await page.getByText(/Không thể sao chép/).waitFor();
  assert.equal(state.postCount, 1);
});

test('narrow screen composer grows, counts long drafts and card body navigates', async t => {
  const {page} = await setup(t, 'CANDIDATE', {mobile:true});
  await page.setViewportSize({width:320,height:568});
  await open(page);
  const input = page.locator('#jobi-question');
  const start = (await input.boundingBox()).height;
  await input.fill('x'.repeat(1900));
  await page.getByText('1900/2000').waitFor();
  const grown = (await input.boundingBox()).height;
  assert.ok(grown > start && grown <= 120);
  await input.fill('');
  assert.equal((await input.boundingBox()).height, start);
  await send(page);
  await page.locator('.jobi-job-meta').waitFor();
  assert.ok(await page.locator('.jobi-messages').evaluate(el => el.scrollWidth <= el.clientWidth));
  await page.locator('.jobi-job-card').click({position:{x:9,y:9}});
  await eventually(() => page.url().endsWith('/jobs/' + jobId));
  assert.equal(await page.locator('#jobi-panel').count(), 0);
});

test('reading position survives closing, reopening and history toggling', async t => {
  const {page} = await setup(t, 'CANDIDATE', {answer:'Nội dung kiểm thử.\n\n'.repeat(45)});
  await open(page);await send(page);await page.locator('.jobi-job-card').waitFor();
  const box=page.locator('.jobi-messages');
  await box.evaluate(el => {el.scrollTop=300;});
  await page.getByRole('button',{name:'Đóng Jobi'}).click();
  await open(page);
  assert.ok(Math.abs((await box.evaluate(el => el.scrollTop))-300)<3);
  await page.getByRole('button',{name:'Lịch sử trò chuyện'}).click();
  await page.locator('.jobi-conversation').waitFor();
  await page.keyboard.press('Escape');
  await box.waitFor();
  assert.ok(Math.abs((await box.evaluate(el => el.scrollTop))-300)<3);
});

test('tablet: expanded conversation and history fit; switching views keeps keyboard focus', async t => {
  const {page, state} = await setup(t, 'CANDIDATE', {presentation:searchPresentation()});
  await page.setViewportSize({width:768,height:900});
  await open(page);
  await send(page);
  await page.locator('.jobi-job-card').waitFor();
  await page.getByRole('button',{name:'Mở rộng cửa sổ'}).click();
  const panel=await page.locator('#jobi-panel').boundingBox();
  assert.ok(panel.x>=0 && panel.width+panel.x<=768 && panel.height+panel.y<=900);
  await page.getByRole('button',{name:'Lịch sử trò chuyện',exact:true}).click();
  await page.locator('.jobi-history-list h4').waitFor();
  await eventually(() => page.locator('.jobi-view-heading h3').evaluate(el=>el===document.activeElement));
  assert.equal(await page.locator('.jobi-conversation-select[aria-current=true]').count(),1);
  await page.locator('#jobi-panel').screenshot({path:'test-results/jobi-tablet-history.png'});
  await page.keyboard.press('Escape');
  await page.locator('.jobi-job-card').waitFor();
  await page.locator('#jobi-panel').screenshot({path:'test-results/jobi-tablet-answer.png'});
  assert.deepEqual(state.errors,[]);
});
