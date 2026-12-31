const clears = Object.freeze({ QUERY: 'Bỏ điều kiện từ khóa', CATEGORY: 'Bỏ điều kiện ngành nghề', COMPANY: 'Bỏ điều kiện công ty', LOCATION: 'Không giới hạn địa điểm nữa', EMPLOYMENT_TYPE: 'Bỏ điều kiện loại hình', WORKPLACE_TYPE: 'Bỏ điều kiện hình thức làm việc', SALARY: 'Bỏ điều kiện lương', SKILLS: 'Bỏ điều kiện kỹ năng', EXPERIENCE: 'Bỏ điều kiện kinh nghiệm' });
const types = Object.freeze({ SEARCH: 'Tìm việc', JOB_DETAIL: 'Chi tiết vị trí', COMPANY_QA: 'Thông tin công ty', CLARIFICATION: 'Cần bạn làm rõ', CV_ADVICE: 'Tư vấn CV', CAREER_ADVICE: 'Định hướng nghề nghiệp', INTERVIEW_PREPARATION: 'Chuẩn bị phỏng vấn', SALARY_ADVICE: 'Tư vấn thương lượng lương', PLATFORM_HELP: 'Hướng dẫn JobConnect', GENERAL_CHAT: 'Trò chuyện cùng Jobi', OUT_OF_SCOPE: 'Ngoài phạm vi hỗ trợ' });
const statuses = Object.freeze({ MATCH: { label: 'Có kết quả', tone: 'success', icon: 'check' }, NEAR: { label: 'Gần phù hợp', tone: 'warning', icon: 'alert' }, NO_MATCH: { label: 'Chưa có kết quả phù hợp', tone: 'neutral', icon: 'search' }, INCOMPLETE: { label: 'Cần kiểm tra thêm', tone: 'warning', icon: 'alert' } });
const clean = (value, size = 220) => typeof value === 'string' ? value.replace(/[\u0000-\u001f]/g, ' ').slice(0, size).trim() : '';
export const isFilterChange = question => Object.values(clears).includes(question);
export function presentationOf(message) {
  const value = message?.presentation;
  if (!value || !Object.hasOwn(types, value.answerType)) return null;
  const seen = new Set();
  const criteria = (Array.isArray(value.criteria) ? value.criteria : []).slice(0, 12).flatMap(item => {
    if (!item || !(Object.hasOwn(clears, item.key) || item.key === 'REFERENCE') || seen.has(item.key)) return [];
    const label = clean(item.label, 60), text = clean(item.value, 500); if (!label || !text) return [];
    seen.add(item.key);return [{ key: item.key, label, value: text, clearQuestion: item.clearQuestion === clears[item.key] ? clears[item.key] : null }];
  });
  const positions = new Map();
  for (const position of (Array.isArray(value.positions) ? value.positions : []).slice(0, 20)) {
    if (Number.isInteger(position?.ordinal) && position.ordinal >= 1 && position.ordinal <= 20 && message.jobs?.some(job => job.jobId === position.jobId)) positions.set(position.jobId, position.ordinal);
  }
  const state = Object.hasOwn(statuses, value.searchStatus) ? statuses[value.searchStatus] : null;
  return { answerType: value.answerType, typeLabel: types[value.answerType], status: value.searchStatus, state, criteria, positions, needsClarification: value.needsClarification === true, dataChanged: value.dataChanged === true };
}
