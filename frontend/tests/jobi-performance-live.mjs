/** Explicit opt-in, small real API benchmark. Never prints tokens, prompts or demo credentials. */
import { readFile, writeFile, mkdir } from 'node:fs/promises';
import { randomUUID } from 'node:crypto';
if (process.env.JOBI_PERFORMANCE_LIVE !== 'true') { console.log('SKIP: JOBI_PERFORMANCE_LIVE=true is required.');process.exit(0); }
const phase = ['before','after','advice','relevance'].includes(process.env.JOBI_PERFORMANCE_PHASE) ? process.env.JOBI_PERFORMANCE_PHASE : 'after';
const base = process.env.JOBI_BACKEND_TEST_URL || 'http://127.0.0.1:8080/api/v1';
const doc = await readFile(new URL('../../docs/DEMO_ACCOUNTS.md', import.meta.url), 'utf8');
const accounts = doc.split(/\r?\n/).filter(s => s.startsWith('|')).map(s => s.split('|').slice(1, -1).map(v => v.replace(/[`*]/g, '').trim())).filter(c => /candidate|ứng viên/i.test(c[0] || '') && c[1]?.includes('@'));
if (!accounts.length) throw new Error('Existing demo Candidate required; no account will be created.');
let tokens, conversation;const report = { phase, checkedAt: new Date().toISOString(), cases: [], cleanup: false };
async function request(path, method = 'GET', body) {
  const headers = { 'Content-Type': 'application/json', ...(tokens ? { Authorization: 'Bearer ' + tokens.accessToken } : {}) };
  const start = performance.now();const response = await fetch(base + path, { method, headers, body: body === undefined ? undefined : JSON.stringify(body), signal: AbortSignal.timeout(45000) });
  const value = response.status === 204 ? null : await response.json();
  return { response, value, ms: Math.round(performance.now() - start) };
}
try {
  const account=phase==='relevance'?accounts[0]:accounts.at(-1);
  const login = await request('/auth/login', 'POST', { email: account[1], password: account[2] });
  if (login.response.status !== 200) throw new Error('Demo login did not succeed.');tokens = login.value;
  const created = await request('/ai/conversations', 'POST');if (created.response.status !== 201) throw new Error('Conversation was not created.');conversation = created.value.id;
  const cases = phase === 'relevance' ? [['natural_fresher','Tìm việc Java Fresher'],['legacy_experience_filter','Tìm việc Java đang tuyển',{employmentType:'FRESHER',q:'Java'}]] : phase === 'advice' ? [['advice', 'Làm thế nào để viết CV rõ ràng?']] : [ ['greeting', 'Xin chào Jobi!'], ['search', 'Tìm việc Java đang tuyển'], ['comparison', 'So sánh mức lương và yêu cầu của các vị trí này.'] ];
  if (phase === 'after') cases.push(['search_cached', 'Tìm việc Java đang tuyển']);
  for (const [name, content, filters] of cases) {
    const result = await request(`/ai/conversations/${conversation}/messages`, 'POST', { clientRequestId: randomUUID(), content, useProfile: false, filters });
    const item = { name, status: result.response.status, elapsedMs: result.ms, serverTiming: result.response.headers.get('server-timing'), cards: result.value.assistantMessage?.jobs?.length || 0, warnings: result.value.warnings?.length || 0 };
    report.cases.push(item);console.log(JSON.stringify(item));
    if (result.response.status !== 200) { report.stoppedOnHttpError = result.response.status;process.exitCode=1;break; }
    if(phase==='relevance'&&(!item.cards||result.value.appliedFilters?.employmentType==='FRESHER'))throw new Error('Fresher still produced an empty result or an invalid employment filter.');
    for (const card of result.value.assistantMessage?.jobs || []) {
      const source = await request('/jobs/' + card.jobId);
      if (source.response.status !== 200 || source.value.title !== card.title || card.jobUrl !== '/jobs/' + source.value.id) throw new Error('A returned card did not match the real public source.');
      if(phase==='relevance'&&!/fresher|mới ra trường|mới tốt nghiệp/i.test([source.value.title,source.value.description].join(' ')))throw new Error('A returned card did not match the requested experience text.');
    }
  }
} catch (error) { report.failure = error.name;console.log('Benchmark stopped safely:',error.name);process.exitCode = 1; }
finally {
  if (conversation) try { report.cleanup = (await request('/ai/conversations/' + conversation, 'DELETE')).response.status === 204; } catch { report.cleanup = false; }
  if (tokens) try { await request('/auth/logout', 'POST', { refreshToken: tokens.refreshToken }); } catch { /* Only this test session was used. */ }
  report.passed=report.cleanup&&!report.failure&&!report.stoppedOnHttpError;
  await mkdir('test-results', { recursive: true });await writeFile(`test-results/jobi-performance-${phase}.json`, JSON.stringify(report, null, 2));
  console.log('Benchmark phase:',phase,'cleanup:',report.cleanup);
}
