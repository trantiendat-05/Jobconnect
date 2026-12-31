import { useEffect, useRef, useState } from 'react';
import { Link } from 'react-router-dom';
import Markdown from 'react-markdown';
import remarkGfm from 'remark-gfm';
import Icon from '../home/Icon';
import { answerText, jobLabel, jobPath, logoUrl, markdownPath, salaryText } from './jobiUtils';
import { presentationOf } from './jobiPresentation';
import JobiSearchSummary from './JobiSearchSummary';

const fields = { title: 'Vị trí', requirements: 'Yêu cầu', benefits: 'Quyền lợi', description: 'Mô tả công việc', location: 'Địa điểm', salary: 'Mức lương', employmentType: 'Loại hình', workplaceType: 'Hình thức làm việc', name: 'Tên công ty', industry: 'Ngành nghề', size: 'Quy mô', address: 'Địa chỉ', website: 'Website' };
const elements = ['p', 'strong', 'em', 'del', 'ul', 'ol', 'li', 'blockquote', 'pre', 'code', 'br', 'hr', 'a', 'h1', 'h2', 'h3', 'h4', 'table', 'thead', 'tbody', 'tr', 'th', 'td'];
const components = {
  a: ({ href, children }) => markdownPath(href) ? <Link to={markdownPath(href)}>{children}</Link> : <span>{children}</span>,
  h1: ({ children }) => <h4>{children}</h4>, h2: ({ children }) => <h4>{children}</h4>, h3: ({ children }) => <h4>{children}</h4>,
  table: ({ children }) => <div className="jobi-markdown-table" tabIndex={0} role="region" aria-label="Bảng thông tin"><table>{children}</table></div>,
};
export function SafeMarkdown({ children }) {
  return <div className="jobi-markdown"><Markdown skipHtml allowedElements={elements} remarkPlugins={[remarkGfm]} urlTransform={markdownPath} components={components}>{String(children || '')}</Markdown></div>;
}
function Notice({ text }) {
  if (text === 'Tạm dùng kết quả từ khóa/bộ lọc vì semantic search chưa sẵn sàng.') return null;
  return <div className="jobi-notice"><Icon name="alert" size={16}/><span>{text}</span></div>;
}

function CopyAnswer({ message, bubble }) {
  const [state, setState] = useState('idle');
  useEffect(() => {
    if (state === 'idle') return;
    const timer = setTimeout(() => setState('idle'), 3000);
    return () => clearTimeout(timer);
  }, [state]);
  const copy = async () => {
    const content = [...bubble.current.querySelectorAll('.jobi-markdown, .jobi-result-note, .jobi-facts section')]
      .map(el => el.innerText.trim()).filter(Boolean).join('\n\n');
    try {
      await navigator.clipboard.writeText(answerText(message, content, window.location.origin));
      setState('copied');
    } catch { setState('failed'); }
  };
  return <div className="jobi-copy">
    <button type="button" onClick={copy} aria-label="Sao chép câu trả lời">
      {state === 'copied' ? <Icon name="check" size={16}/> :
        <svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.8" aria-hidden="true">
          <rect x="8" y="8" width="13" height="13" rx="2"/><path d="M15 5V4a1 1 0 0 0-1-1H4a1 1 0 0 0-1 1v10a1 1 0 0 0 1 1h1"/>
        </svg>}
      <span role="status">{state === 'copied' ? 'Đã sao chép' : 'Sao chép'}</span>
    </button>
    {state === 'failed' && <span role="alert">Không thể sao chép. Hãy chọn văn bản để sao chép thủ công.</span>}
  </div>;
}

function CompanyLogo({ job }) {
  const [failed, setFailed] = useState(false), src = logoUrl(job.companyLogoUrl);
  return <span className="jobi-company-logo">{src && !failed ? <img src={src} alt="" loading="lazy" referrerPolicy="no-referrer" onError={() => setFailed(true)}/> : <Icon name="building" size={21}/>}</span>;
}
export function JobiJobCard({ job, onNavigate, ordinal, notices = [], onSuggest, contextual, disabled }) {
  const path = jobPath(job);
  if (!path) return null;
  return <article className="jobi-job-card" data-testid="jobi-job-card">
    <div className="jobi-job-top"><CompanyLogo job={job}/><div><h4 className="jobi-job-title">{job.title}</h4><p>{job.companyName}</p></div>{ordinal && <span className="jobi-job-position">Vị trí {ordinal}</span>}</div>
    <div className="jobi-job-meta"><span><Icon name="money" size={16}/><strong>{salaryText(job)}</strong></span>{(job.location || job.employmentType || job.workplaceType) && <span><Icon name="pin" size={16}/>{[job.location, jobLabel(job.employmentType), jobLabel(job.workplaceType)].filter(Boolean).join(' · ')}</span>}</div>
    {job.matchedSkills?.length > 0 && <p className="jobi-skill-match">Kỹ năng trùng hồ sơ: {job.matchedSkills.join(', ')}</p>}
    {!!notices.length && <details className="jobi-card-caveat"><summary><Icon name="alert" size={14}/>Lưu ý về độ phù hợp</summary>{notices.map((notice, index) => <p key={index}>{notice}</p>)}</details>}
    {ordinal && contextual && <button type="button" className="jobi-card-question" disabled={disabled} onClick={() => onSuggest(`Yêu cầu của vị trí thứ ${ordinal} là gì?`)}>Hỏi về yêu cầu vị trí {ordinal}<Icon name="chat" size={14}/></button>}
    <div className="jobi-job-bottom">{job.expiresAt && <span>Hạn: {new Date(job.expiresAt).toLocaleDateString('vi-VN')}</span>}<Link to={path} aria-label={'Xem chi tiết ' + job.title} onClick={onNavigate}>Xem chi tiết <Icon name="arrow" size={14}/></Link></div>
  </article>;
}
export default function JobiMessage({ message, onSuggest, disabled, onNavigate, active = false, onClarify }) {
  const bubble = useRef(null);
  const candidate = message.role === 'USER';
  const presentation = presentationOf(message);
  const noticeBlocks = (message.answerBlocks || []).filter(block => block.type === 'NOTICE' && block.text);
  const notices = [...new Set(noticeBlocks.filter(block => !block.resourceId || !message.jobs?.some(job => job.jobId === block.resourceId)).map(block => block.text))];
  const facts = (message.answerBlocks || []).filter(block => ['JOB_FIELD', 'COMPANY_FIELD'].includes(block.type));
  const groups = new Map();
  for (const block of facts) { const key = block.resourceId || 'company'; if (!groups.has(key)) groups.set(key, []); groups.get(key).push(block); }
  return <article tabIndex={-1} data-message-id={message.id} className={`jobi-message ${candidate ? 'is-user' : 'is-assistant'}`} aria-label={candidate ? 'Tin nhắn của bạn' : 'Câu trả lời của Jobi'}>
    <div className="jobi-message-main">
      {!candidate && <span className="jobi-message-author"><img className="jobi-message-avatar" src="/images/jobconnect-mascot.png" alt=""/>Jobi</span>}
      <div ref={bubble} className="jobi-bubble">{candidate ? <p className="jobi-user-content">{message.content}</p> : <>
        <JobiSearchSummary presentation={presentation} active={active} disabled={disabled} onSuggest={onSuggest} onClarify={onClarify}/>
        <SafeMarkdown>{message.content}</SafeMarkdown>
        {notices.map(notice => <Notice key={notice} text={notice}/>)}
        {message.jobs?.length > 0 && <div className="jobi-cards">{message.jobs.map(job => <JobiJobCard key={job.jobId} job={job} onNavigate={onNavigate} ordinal={presentation?.positions.get(job.jobId)} contextual={active && !presentation?.dataChanged} onSuggest={onSuggest} disabled={disabled} notices={[...new Set(noticeBlocks.filter(block => block.resourceId === job.jobId).map(block => block.text))]}/>)}</div>}
        {groups.size > 0 && <details className="jobi-facts" open={['COMPANY_QA', 'JOB_DETAIL'].includes(presentation?.answerType) || undefined}><summary>Thông tin từ nguồn đã kiểm tra</summary>{[...groups].map(([id, blocks]) => <section key={id}>
          {message.jobs?.find(job => job.jobId === id)?.title && <h4>{message.jobs.find(job => job.jobId === id).title}</h4>}
          <dl>{blocks.map((block, index) => <div key={index}><dt>{fields[block.field] || block.label || 'Thông tin'}</dt><dd>{['employmentType', 'workplaceType'].includes(block.field) ? jobLabel(block.text) : block.text || 'Chưa cung cấp'}</dd></div>)}</dl>
        </section>)}</details>}
        {(message.answerBlocks || []).filter(block => block.type === 'SKILL_SUMMARY' && block.text).map((block, index) => <div className="jobi-skill-summary" key={index}><strong>{block.label || 'Kỹ năng tham khảo'}</strong><SafeMarkdown>{block.text}</SafeMarkdown></div>)}
      </>}</div>
      {message.optimistic && <span className="jobi-message-status">Đang gửi…</span>}
      {!candidate && <div className="jobi-answer-actions"><CopyAnswer message={message} bubble={bubble}/>
      {message.jobs?.length > 0 && message.verifiedAt && <span className="jobi-message-status"><Icon name="check" size={12}/> Đối chiếu dữ liệu lúc {new Date(message.verifiedAt).toLocaleTimeString('vi-VN', { hour: '2-digit', minute: '2-digit' })}</span>}
      </div>}
      {!candidate && active && message.suggestedQuestions?.length > 0 && <div className="jobi-followups" aria-label="Câu hỏi gợi ý">{message.suggestedQuestions.slice(0, 3).map((question, index) => <button type="button" key={index} onClick={() => onSuggest(question)} disabled={disabled}>{question}<Icon name="arrow" size={13}/></button>)}</div>}
    </div>
  </article>;
}
