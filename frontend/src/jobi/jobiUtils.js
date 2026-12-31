export const UUID = /^[\da-f]{8}-[\da-f]{4}-[\da-f]{4}-[\da-f]{4}-[\da-f]{12}$/i;
export const MAX_QUESTION_LENGTH = 2000;
export const POLL_FIRST_MS = 6500;
export const POLL_INTERVAL_MS = 5000;
export const POLL_WINDOW_MS = 70000;
export const POST_TIMEOUT_MS = 35000;

export function jobPath(job) {
  if (!UUID.test(job?.jobId || '')) return null;
  const expected = `/jobs/${job.jobId}`;
  return !job.jobUrl || job.jobUrl === expected ? expected : null;
}
export function markdownPath(value) {
  return typeof value === 'string' && /^\/(jobs|companies)\/[\da-f]{8}-[\da-f]{4}-[\da-f]{4}-[\da-f]{4}-[\da-f]{12}$/i.test(value) ? value : undefined;
}
export function logoUrl(value) {
  if (typeof value !== 'string' || !/^https?:\/\//i.test(value)) return undefined;
  try { const url = new URL(value); return !url.username && !url.password ? url.href : undefined; } catch { return undefined; }
}
export function salaryText(job) {
  const min = job.salaryMin, max = job.salaryMax;
  if (min == null && max == null) return 'Lương chưa công bố';
  const money = number => new Intl.NumberFormat('vi-VN', { maximumFractionDigits: 2 }).format(Number(number));
  const currency = job.currency || 'chưa nêu tiền tệ';
  if (min != null && max != null) return `${money(min)} – ${money(max)} ${currency}`;
  return min != null ? `Từ ${money(min)} ${currency}` : `Đến ${money(max)} ${currency}`;
}
// Display translations already used by the public Jobs pages; unknown values are preserved.
export function jobLabel(value) {
  return ({ FULL_TIME: 'Toàn thời gian', PART_TIME: 'Bán thời gian', CONTRACT: 'Hợp đồng', ONSITE: 'Tại văn phòng', HYBRID: 'Kết hợp', REMOTE: 'Làm từ xa' })[value] || value;
}
export function mergeMessages(previous, incoming) {
  const values = new Map(previous.map(message => [message.id, message]));
  for (const message of incoming.filter(Boolean)) values.set(message.id, message);
  return [...values.values()];
}
export function errorText(error) {
  const code = error?.status;
  if (code === 401) return 'Phiên đăng nhập đã hết hạn. Vui lòng đăng nhập lại để tiếp tục.';
  if (code === 403) return 'Jobi chỉ dành cho tài khoản ứng viên đang hoạt động.';
  if (code === 404) return 'Cuộc trò chuyện hoặc lượt xử lý không còn tồn tại.';
  if (code === 409) return 'Câu hỏi đang được xử lý hoặc hội thoại đã thay đổi. Hãy kiểm tra kết quả trước khi gửi tiếp.';
  if (code === 429) return error.message || 'Jobi đã đạt hạn mức sử dụng. Vui lòng quay lại sau.';
  if (code === 502) return 'Jobi chưa tạo được câu trả lời đủ tin cậy. Không có thông tin chưa xác minh được hiển thị.';
  if (code === 503) return 'Dịch vụ Jobi đang tạm thời không sẵn sàng. Câu hỏi sẽ không được tự động gửi lại.';
  if (code === 504 || error?.name === 'AbortError') return 'Jobi phản hồi chậm. Đang kiểm tra lượt xử lý, không gửi lại câu hỏi.';
  if (code === 400) return error.message || 'Vui lòng kiểm tra lại nội dung câu hỏi.';
  if (code >= 500) return 'Jobi đang gặp sự cố. Hãy kiểm tra kết quả hoặc thử lại sau.';
  return 'Không thể kết nối với Jobi. Kiểm tra kết nối mạng và thử tải lại.';
}
export function turnFailure(turn) {
  const detail = (turn.warnings || []).join(' ');
  if (/429/.test(detail)) return 'Lượt xử lý đã dừng do hạn mức sử dụng. Vui lòng quay lại sau.';
  if (/TIMEOUT|504/.test(detail)) return 'Lượt xử lý đã hết thời gian. Jobi không tự gửi lại câu hỏi của bạn.';
  if (/503/.test(detail)) return 'Dịch vụ Jobi tạm thời không sẵn sàng. Lượt này chưa có câu trả lời.';
  if (/502/.test(detail)) return 'Jobi chưa tạo được câu trả lời đủ tin cậy cho lượt này.';
  return 'Lượt xử lý đã kết thúc nhưng chưa có câu trả lời. Bạn có thể gửi câu hỏi mới khi sẵn sàng.';
}
export function metadataKey(userId) { return `jc.jobi.${userId}`; }
export function readMetadata(userId) {
  try {
    const data = JSON.parse(sessionStorage.getItem(metadataKey(userId)) || '{}');
    const activeId = UUID.test(data.activeId || '') ? data.activeId : null;
    const p = data.pending;
    const pending = p && UUID.test(p.conversationId || '') && UUID.test(p.clientRequestId || '') && Number.isFinite(p.startedAt)
      ? { conversationId: p.conversationId, clientRequestId: p.clientRequestId, startedAt: p.startedAt } : null;
    return { activeId, pending };
  } catch { return { activeId: null, pending: null }; }
}
export function writeMetadata(userId, activeId, pending) {
  // Only opaque IDs/timestamp. Never persist questions, messages, profile context or provider keys.
  try { sessionStorage.setItem(metadataKey(userId), JSON.stringify({ activeId, pending: pending ? {
    conversationId: pending.conversationId, clientRequestId: pending.clientRequestId, startedAt: pending.startedAt,
  } : null })); } catch { /* The server history still works when sessionStorage is disabled. */ }
}
export function clearMetadata(userId) { try { sessionStorage.removeItem(metadataKey(userId)); } catch { /* Storage is optional. */ } }

export function groupHistory(items, now = new Date()) {
  const day = date => Date.UTC(date.getFullYear(), date.getMonth(), date.getDate());
  const groups = new Map();
  for (const item of items) {
    const date = new Date(item.updatedAt);
    const days = (day(now) - day(date)) / 86400000;
    const title = days <= 0 ? 'Hôm nay' : days === 1 ? 'Hôm qua' : days <= 7 ? '7 ngày qua' : 'Cũ hơn';
    if (!groups.has(title)) groups.set(title, []);
    groups.get(title).push(item);
  }
  return [...groups];
}

export function answerText(message, markdownText, origin) {
  const lines = [markdownText];
  for (const block of message.answerBlocks || []) {
    if (block.type === 'NOTICE' && block.text) lines.push('Lưu ý: ' + block.text);
  }
  for (const job of message.jobs || []) {
    const path = jobPath(job);
    if (!path) continue;
    lines.push([job.title, job.companyName, salaryText(job), job.location, origin + path].filter(Boolean).join('\n'));
  }
  return [...new Set(lines.filter(Boolean))].join('\n\n');
}
