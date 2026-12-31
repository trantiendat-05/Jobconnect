import { useState } from 'react';
import Icon from '../home/Icon';
import { jobLabel } from './jobiUtils';

export default function JobiSearchSummary({ presentation, active, disabled, onSuggest, onClarify }) {
  const [expanded, setExpanded] = useState(false);
  if (!presentation) return null;
  const { state, criteria, needsClarification, dataChanged, typeLabel, status } = presentation;
  const shown = expanded ? criteria : criteria.slice(0, 3);
  const label = needsClarification ? 'Cần bạn làm rõ' : state?.label || typeLabel;
  const toggle = expanded ? 'Thu gọn tiêu chí' : `Xem thêm ${criteria.length - 3} tiêu chí`;
  const showLabel = status !== 'MATCH' && presentation.answerType !== 'GENERAL_CHAT';
  if (!showLabel && !criteria.length && !dataChanged) return null;
  return <section className="jobi-search-summary" aria-label="Tiêu chí và trạng thái phản hồi">
    {showLabel && <span className={`jobi-result-status is-${needsClarification ? 'warning' : state?.tone || 'neutral'}`}>
      <Icon name={needsClarification ? 'chat' : state?.icon || 'book'} size={15}/>{label}
    </span>}
    {criteria.length > 0 && <div className="jobi-criteria" aria-label={active ? 'Tiêu chí đang dùng' : 'Tiêu chí lần tìm trước'}>
      {shown.map(item => {
        const value = ['EMPLOYMENT_TYPE', 'WORKPLACE_TYPE'].includes(item.key) ? jobLabel(item.value) : item.value;
        const removable = active && item.clearQuestion;
        const content = <><span><strong>{item.label}: </strong>{value}</span>{removable && <Icon name="close" size={14}/>}</>;
        return removable
          ? <button className="jobi-criterion" type="button" key={item.key} aria-label={`Bỏ tiêu chí ${item.label.toLocaleLowerCase('vi-VN')}`}
              title={item.label + ': ' + value} disabled={disabled} onClick={() => onSuggest(item.clearQuestion)}>{content}</button>
          : <span className="jobi-criterion" key={item.key}>{content}</span>;
      })}
      {criteria.length > 3 && <button type="button" className="jobi-criteria-toggle" aria-label={toggle} title={toggle}
        aria-expanded={expanded} onClick={() => setExpanded(value => !value)}>{expanded ? 'Thu gọn' : '+' + (criteria.length - 3)}</button>}
    </div>}
    {dataChanged ? <p className="jobi-result-note">Dữ liệu đã thay đổi. Hãy tìm lại trước khi hỏi theo số thứ tự vị trí.</p> : status === 'NEAR' ? <p className="jobi-result-note">Một số mong muốn chưa được xác nhận đầy đủ. Xem lưu ý tại từng vị trí và đối chiếu tin gốc.</p> : status === 'INCOMPLETE' ? <p className="jobi-result-note">Kết quả chưa đầy đủ; điều này không có nghĩa là hệ thống không có việc làm phù hợp.</p> : status === 'NO_MATCH' ? <p className="jobi-result-note">Chưa có tin khớp trong lần tìm này. Bạn có thể bổ sung thông tin hoặc chủ động nới tiêu chí.</p> : null}
    {needsClarification && active && <button type="button" className="jobi-clarify-button" disabled={disabled} onClick={onClarify}><Icon name="pen" size={14}/>Bổ sung thông tin</button>}
  </section>;
}
