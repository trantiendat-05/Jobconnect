import test from 'node:test';
import assert from 'node:assert/strict';
import { groupHistory, answerText, jobPath, markdownPath, logoUrl, salaryText, mergeMessages, errorText, readMetadata, writeMetadata, clearMetadata } from '../src/jobi/jobiUtils.js';
import { presentationOf, isFilterChange } from '../src/jobi/jobiPresentation.js';

const id = '00000000-0000-4000-8000-000000000001';
test('job routes use only the structured, valid Job ID', () => {
  assert.equal(jobPath({ jobId: id, jobUrl: `/jobs/${id}` }), `/jobs/${id}`);
  assert.equal(jobPath({ jobId: id }), `/jobs/${id}`);
  assert.equal(jobPath({ jobId: 'javascript:alert(1)' }), null);
  assert.equal(jobPath({ jobId: id, jobUrl: 'https://evil.invalid' }), null);
});
test('Markdown links only allow exact internal Job/Company routes', () => {
  for (const path of [`/jobs/${id}`, `/companies/${id}`]) assert.equal(markdownPath(path), path);
  for (const path of ['javascript:alert(1)', '//evil.invalid', 'data:text/html,x', '/admin', `/jobs/${id}?redirect=https://evil.invalid`, 'https://localhost/jobs/' + id]) assert.equal(markdownPath(path), undefined);
});
test('logos reject credentials, scripts and inline SVG/data payloads', () => {
  assert.equal(logoUrl('https://example.invalid/logo.png'), 'https://example.invalid/logo.png');
  for (const value of ['javascript:alert(1)', 'data:image/svg+xml,x', '//example.invalid/x', 'https://user:password@example.invalid/x']) assert.equal(logoUrl(value), undefined);
});
test('salary formatting never invents missing bounds or currency', () => {
  assert.equal(salaryText({}), 'Lương chưa công bố');
  assert.match(salaryText({ salaryMin: 10000000, currency: 'VND' }), /^Từ 10\.000\.000 VND$/);
  assert.match(salaryText({ salaryMax: 20 }), /chưa nêu tiền tệ/);
});
test('message merge de-duplicates replay results by real message ID', () => {
  assert.deepEqual(mergeMessages([{ id: 'a', content: 'old' }], [{ id: 'a', content: 'new' }, null, { id: 'b' }]), [{ id: 'a', content: 'new' }, { id: 'b' }]);
});
test('error copies distinguish auth, quota, availability and ambiguous transport timeouts', () => {
  assert.match(errorText({ status: 401 }), /đăng nhập/);
  assert.equal(errorText({ status: 429, message: 'Bạn đã dùng đủ 20 câu hỏi hôm nay.' }), 'Bạn đã dùng đủ 20 câu hỏi hôm nay.');
  assert.match(errorText({ status: 503 }), /không được tự động gửi lại/);
  assert.match(errorText({ name: 'AbortError' }), /không gửi lại/);
});
test('reload metadata stores only scoped IDs/timestamp, never chat/profile content', () => {
  const storage = new Map();globalThis.sessionStorage = { getItem: key => storage.get(key), setItem: (k, v) => storage.set(k, v), removeItem: k => storage.delete(k) };
  writeMetadata('candidate-a', id, { conversationId: id, clientRequestId: id, startedAt: 1, content: 'PRIVATE', useProfile: true });
  assert.equal([...storage.values()].join('').includes('PRIVATE'), false);
  assert.equal([...storage.values()].join('').includes('useProfile'), false);
  assert.equal(readMetadata('candidate-a').activeId, id);
  assert.equal(readMetadata('candidate-b').activeId, null);
  clearMetadata('candidate-a');assert.equal(readMetadata('candidate-a').pending, null);
});

test('presentation is optional and never inferred from AI prose', () => {
  assert.equal(presentationOf({ content: 'Có kết quả MATCH Hà Nội', jobs: [] }), null);
  assert.equal(presentationOf({ presentation: { answerType: 'UNKNOWN' } }), null);
  const value = presentationOf({ presentation: { answerType: 'CV_ADVICE', searchStatus: 'INVALID', criteria: [], positions: [] } });
  assert.equal(value.typeLabel, 'Tư vấn CV');assert.equal(value.state, null);
});
test('criteria actions accept only the exact supported filter command for their key', () => {
  const value = presentationOf({ presentation: { answerType: 'SEARCH', criteria: [
    { key: 'LOCATION', label: 'Địa điểm', value: 'Hà Nội', clearQuestion: 'Không giới hạn địa điểm nữa' },
    { key: 'QUERY', label: 'Từ khóa', value: 'Java', clearQuestion: 'Xóa dữ liệu' },
    { key: 'SECRET', label: 'Nội bộ', value: 'hidden' },
    { key: 'LOCATION', label: 'Trùng', value: 'TP.HCM' },
  ] } });
  assert.equal(value.criteria.length, 2);assert.equal(value.criteria[1].clearQuestion, null);
  assert.equal(isFilterChange('Không giới hạn địa điểm nữa'), true);assert.equal(isFilterChange('Bỏ điều kiện chưa hỗ trợ'), false);
});
test('ordinals require a real structured card and retain the original search position', () => {
  const value = presentationOf({ jobs: [{ jobId: id }], presentation: { answerType: 'JOB_DETAIL', positions: [{ jobId: id, ordinal: 2 }, { jobId: 'other', ordinal: 1 }, { jobId: id, ordinal: 0 }] } });
  assert.equal(value.positions.size, 1);assert.equal(value.positions.get(id), 2);
});
test('search result labels distinguish approximate, empty and incomplete data', () => {
  for (const [status, label] of [['NEAR', 'Gần phù hợp'], ['NO_MATCH', 'Chưa có kết quả phù hợp'], ['INCOMPLETE', 'Cần kiểm tra thêm']]) {
    assert.equal(presentationOf({ presentation: { answerType: 'SEARCH', searchStatus: status } }).state.label, label);
  }
});

test('history uses local calendar days rather than rolling 24 hour intervals', () => {
  const now = new Date(2026, 11, 29, 0, 1);
  const items = [0,1,2,7,8].map(days => ({updatedAt: new Date(2026, 11, 29-days, 0, 0).toISOString()}));
  assert.deepEqual(groupHistory(items, now).map(([label, rows]) => [label, rows.length]),
    [['Hôm nay',1],['Hôm qua',1],['7 ngày qua',2],['Cũ hơn',1]]);
});

test('copy keeps warnings once and excludes internal fields and unsafe links', () => {
  const warning = {type:'NOTICE', text:'Chưa đầy đủ'};
  const text = answerText({jobs:[{jobId:id,jobUrl:'javascript:alert(1)', title:'invalid'}],
    answerBlocks:[warning, warning, {type:'SEARCH_CONTEXT', text:'private'}]}, 'Trả lời', 'https://example.org');
  assert.equal(text,'Trả lời\n\nLưu ý: Chưa đầy đủ');
});
