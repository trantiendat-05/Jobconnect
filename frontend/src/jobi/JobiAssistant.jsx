import { lazy, Suspense, useLayoutEffect, useEffect, useRef, useState } from 'react';
import Icon from '../home/Icon';
import useJobiChat from './useJobiChat';
import { clearMetadata, groupHistory, MAX_QUESTION_LENGTH } from './jobiUtils';
import { isFilterChange } from './jobiPresentation';
import './jobi.css';

const JobiMessage = lazy(() => import('./JobiMessage'));

const suggestions = [
  { icon: 'user', text: 'Tìm việc phù hợp với hồ sơ của mình', profile: true },
  { icon: 'search', text: 'Tìm việc Java tại Hà Nội' },
  { icon: 'file', text: 'Hướng dẫn viết CV cho Fresher' },
  { icon: 'chat', text: 'Cách chuẩn bị phỏng vấn' },
];
function Action({ label, icon, onClick, disabled, pressed }) {
  return <button className="jobi-icon-button" type="button" aria-label={label} title={label} onClick={onClick} disabled={disabled} aria-pressed={pressed}><Icon name={icon} size={18}/></button>;
}
function LoadingMessages() { return <div className="jobi-skeleton" role="status" aria-label="Đang tải hội thoại"><span/><span/><span/></div>; }
function Confirmation({ all, profile, question, busy, onCancel, onConfirm }) {
  const cancel = useRef(null);
  useEffect(() => { cancel.current?.focus(); }, []);
  return <div className="jobi-confirm-overlay"><section className="jobi-confirm" role="alertdialog" aria-modal="true" aria-labelledby="jobi-confirm-title" aria-describedby="jobi-confirm-description">
    <span className={question ? "jobi-confirm-symbol is-search" : "jobi-confirm-symbol"}><Icon name={question ? 'search' : 'trash'} size={23}/></span><h3 id="jobi-confirm-title">{profile ? 'Tham khảo hồ sơ của bạn?' : question ? 'Thay đổi tiêu chí tìm việc?' : all ? 'Xóa toàn bộ lịch sử?' : 'Xóa cuộc trò chuyện?'}</h3>
    <p id="jobi-confirm-description">{profile ? 'Jobi sẽ gửi kỹ năng và địa điểm trong hồ sơ cùng câu hỏi này đến Gemini. File CV không được gửi. Thao tác sử dụng một lượt hỏi.' : question ? `Jobi sẽ gửi câu hỏi “${question}” và tìm lại theo điều kiện mới. Thao tác này dùng một lượt hỏi như tin nhắn thông thường.` : 'Nội dung sẽ bị xóa và không thể khôi phục. Thao tác này không đặt lại hạn mức sử dụng trong ngày.'}</p>
    <div><button ref={cancel} className="jobi-button is-secondary" type="button" onClick={onCancel} disabled={busy}>{profile ? 'Hủy' : 'Giữ lại'}</button><button className={`jobi-button ${question ? '' : 'is-danger'}`} type="button" onClick={onConfirm} disabled={busy}>{profile ? 'Đồng ý và tìm việc' : question ? 'Xác nhận và tìm lại' : busy ? 'Đang xóa…' : 'Xóa lịch sử'}</button></div>
  </section></div>;
}
export default function JobiAssistant({ session }) {
  const identity = session.user?.role === 'CANDIDATE' && !session.loading ? session.user.id : null;
  const previous = useRef(identity);
  useEffect(() => {
    if (previous.current && previous.current !== identity) clearMetadata(previous.current);
    previous.current = identity;
  }, [identity]);
  useEffect(() => {
    const clear = () => { if (identity) clearMetadata(identity); };
    window.addEventListener('jc:logout', clear);return () => window.removeEventListener('jc:logout', clear);
  }, [identity]);
  return identity ? <JobiWidget key={identity} userId={identity}/> : null;
}
function JobiWidget({ userId }) {
  const [mode, setMode] = useState('closed'), [expanded, setExpanded] = useState(false), [view, setView] = useState('chat');
  const [confirm, setConfirm] = useState(null), [useProfile, setUseProfile] = useState(false);
  const [mobile, setMobile] = useState(() => window.matchMedia('(max-width: 600px)').matches);
  const [now, setNow] = useState(Date.now()), [unread, setUnread] = useState(false), [newAnswer, setNewAnswer] = useState(false);
  const open = mode === 'open', chat = useJobiChat(userId, open, open && view === 'history');
  const launcher = useRef(null), panel = useRef(null), input = useRef(null), scroller = useRef(null), previousLast = useRef(null), previousPhase = useRef(chat.phase);
  const nearBottom = useRef(true), awaitingAnswer = useRef(false), confirmationTrigger = useRef(null);
  const savedScroll = useRef(null);
  const rememberScroll = () => {
    const box = scroller.current;
    if (box && !chat.loading) savedScroll.current = { id: chat.activeId, top: box.scrollTop, last: chat.messages.at(-1)?.id };
  };
  const toggleExpanded = () => {
    const box = scroller.current;
    if (box) {
      const top = box.getBoundingClientRect().top;
      const anchor = [...box.querySelectorAll('.jobi-markdown > *, .jobi-job-card, .jobi-message-author, .jobi-user-content')]
        .find(el => el.getBoundingClientRect().bottom > top);
      if (anchor) {
        const offset = anchor.getBoundingClientRect().top - top;
        const observer = new ResizeObserver(() => {
          if (anchor.isConnected) box.scrollTop += anchor.getBoundingClientRect().top - box.getBoundingClientRect().top - offset;
        });
        observer.observe(box);
        setTimeout(() => observer.disconnect(), 250);
      }
    }
    setExpanded(value => !value);
  };
  const restoreFocus = () => requestAnimationFrame(() => launcher.current?.focus());
  const close = () => { rememberScroll(); setConfirm(null); setMode('closed'); restoreFocus(); };
  const show = () => { setMode('open'); setUnread(false); };
  const busy = !!chat.pending || chat.creating, cooldown = Math.max(0, Math.ceil((chat.retryAt - now) / 1000));
  const sendDisabled = busy || chat.loading || chat.deleting || cooldown > 0 || !!confirm;
  useEffect(() => {
    const query = window.matchMedia('(max-width: 600px)'), changed = () => setMobile(query.matches);
    query.addEventListener('change', changed); return () => query.removeEventListener('change', changed);
  }, []);
  useEffect(() => {
    if (chat.retryAt <= Date.now()) return;
    setNow(Date.now());
    const interval = setInterval(() => {
      setNow(Date.now());
      if (Date.now() >= chat.retryAt) clearInterval(interval);
    }, 1000);
    return () => clearInterval(interval);
  }, [chat.retryAt]);
  useEffect(() => {
    if (previousPhase.current !== 'idle' && chat.phase === 'idle' && !open) setUnread(true);
    previousPhase.current = chat.phase;
  }, [chat.phase, open]);
  useEffect(() => {
    if (!open) return;
    const frame = requestAnimationFrame(() => { if (view === 'history') panel.current?.querySelector('.jobi-view-heading h3')?.focus();
      else if (mobile) panel.current?.focus(); else input.current?.focus({ preventScroll: true }); });
    return () => cancelAnimationFrame(frame);
  }, [open, mobile, view]);
  useEffect(() => {
    if (!open || !mobile) return;
    const old = document.body.style.overflow; document.body.style.overflow = 'hidden';
    const viewport = window.visualViewport;
    const resize = () => { panel.current?.style.setProperty('--jobi-viewport-height', `${viewport?.height || window.innerHeight}px`); panel.current?.style.setProperty('--jobi-viewport-top', `${viewport?.offsetTop || 0}px`); };
    resize(); viewport?.addEventListener('resize', resize); viewport?.addEventListener('scroll', resize);
    return () => { document.body.style.overflow = old; viewport?.removeEventListener('resize', resize); viewport?.removeEventListener('scroll', resize); };
  }, [mobile, open]);
  const last = chat.messages.at(-1)?.id;
  const latestAssistant = chat.messages.findLast(message => message.role === 'ASSISTANT');
  const scrollToAnswer = () => {
    const container = scroller.current;
    const target = [...(container?.querySelectorAll('[data-message-id]') || [])].find(element => element.dataset.messageId === latestAssistant?.id);
    if (container && target) { awaitingAnswer.current = false;container.scrollTo({ top: container.scrollTop + target.getBoundingClientRect().top - container.getBoundingClientRect().top - 12, behavior: window.matchMedia('(prefers-reduced-motion: reduce)').matches ? 'instant' : 'smooth' }); }
    setNewAnswer(false);return !!target;
  };
  const olderAnchor = useRef(null);
  const rememberOlder = () => {
    const element = scroller.current?.querySelector('[data-message-id]');
    olderAnchor.current = element ? {element, top: element.getBoundingClientRect().top} : null;
    void chat.older();
  };
  useLayoutEffect(() => {
    const saved = olderAnchor.current;
    const target = saved?.element;
    if (!chat.olderLoading && target) {
      if (target.isConnected && target !== scroller.current.querySelector('[data-message-id]')) {
        const box = scroller.current;
        box.scrollTop += target.getBoundingClientRect().top - saved.top;
        target.focus({ preventScroll: true });
      }
      olderAnchor.current = null;
    }
  }, [chat.olderLoading]);
  useLayoutEffect(() => {
    if (!open || view !== 'chat' || chat.loading) return;
    const saved = savedScroll.current;
    savedScroll.current = null;
    if (saved?.id === chat.activeId && saved.last === last) {
      scroller.current.scrollTop = saved.top;
      return;
    }
    if (saved && saved.id !== chat.activeId) nearBottom.current = true;
    const changed = last !== previousLast.current;
    previousLast.current = last;
    if (!changed) return;
    if (chat.messages.at(-1)?.role === 'ASSISTANT') {
      if (!nearBottom.current && !awaitingAnswer.current) { setNewAnswer(true);return; }
      const observer = new MutationObserver(() => { if (scrollToAnswer()) observer.disconnect(); });
      if (!scrollToAnswer() && scroller.current) observer.observe(scroller.current, { childList: true, subtree: true });
      return () => observer.disconnect();
    }
    nearBottom.current = true;setNewAnswer(false);
    const frame = requestAnimationFrame(() => scroller.current?.scrollTo({ top: scroller.current.scrollHeight, behavior: 'instant' }));
    return () => cancelAnimationFrame(frame);
  }, [last, open, view, chat.loading, chat.activeId]);
  useLayoutEffect(() => {
    const textarea = input.current;
    if (!textarea) return;
    const fit = () => {
      textarea.style.height = 'auto';
      textarea.style.height = textarea.scrollHeight + 'px';
    };
    fit();
    let width = textarea.clientWidth;
    const observer = new ResizeObserver(() => {
      if (width !== textarea.clientWidth) { width = textarea.clientWidth; fit(); }
    });
    observer.observe(textarea);
    return () => observer.disconnect();
  }, [chat.draft, open, view]);
  const keyboard = event => {
    if (event.key === 'Escape') { event.stopPropagation(); if (confirm) { if (!chat.deleting) cancelConfirmation(); } else if (view === 'history') setView('chat'); else close(); }
    if (event.key === 'Tab' && (mobile || confirm)) {
      const root = confirm ? panel.current?.querySelector('.jobi-confirm') : panel.current;
      const focusable = [...(root?.querySelectorAll('button:not(:disabled),a[href],summary,input:not(:disabled),textarea:not(:disabled),[tabindex="0"]') || [])].filter(element => element.getClientRects().length);
      const first = focusable[0], final = focusable.at(-1);
      if (!first) { event.preventDefault(); return; }
      if (event.shiftKey && (document.activeElement === root || document.activeElement === first || !root?.contains(document.activeElement))) { event.preventDefault(); final?.focus(); }
      else if (!event.shiftKey && (document.activeElement === final || !root?.contains(document.activeElement))) { event.preventDefault(); first?.focus(); }
    }
  };
  const sendQuestion = (text, profile = useProfile) => { awaitingAnswer.current = true;nearBottom.current = true;void chat.send(text, profile); };
  const suggest = (text, profile = false) => {
    if (sendDisabled) return;
    if ((profile && !useProfile) || isFilterChange(text)) { confirmationTrigger.current = document.activeElement;setConfirm({ question: text, profile });return; }
    setView('chat');sendQuestion(text);
  };
  const cancelConfirmation = () => { setConfirm(null);requestAnimationFrame(() => { if (confirmationTrigger.current?.isConnected) confirmationTrigger.current.focus();else input.current?.focus(); }); };
  const confirmAction = () => {
    if (confirm.question) { const question = confirm.question;setConfirm(null);setView('chat');sendQuestion(question, confirm.profile || useProfile); input.current?.focus(); }
    else void deleteConfirmed();
  };
  const create = async () => { if (await chat.create()) { setNewAnswer(false); setView('chat'); setConfirm(null); requestAnimationFrame(() => input.current?.focus()); } };
  const deleteConfirmed = async () => {
    const removed = await chat.remove(confirm.all ? null : confirm.id);
    if (!removed) { cancelConfirmation(); return; }
    if (confirm.all || confirm.id === chat.activeId) setNewAnswer(false);
    setConfirm(null); requestAnimationFrame(() => panel.current?.querySelector('[aria-label="Đóng Jobi"]')?.focus());
  };
  const onNavigate = () => { if (mobile) close(); };
  return <div className="jobi-root" data-testid="jobi-widget">
    {!open && <button ref={launcher} className={`jobi-launcher ${chat.pending ? 'is-thinking' : ''}`} type="button" onClick={show} aria-label="Mở Jobi – Trợ lý tìm việc" aria-expanded="false" aria-controls="jobi-panel">
      <span className="jobi-launcher-image"><img src="/images/jobconnect-mascot.png" alt=""/></span><span className="jobi-launcher-copy"><strong>Jobi <span>AI</span></strong><small>{chat.pending ? 'Đang tìm câu trả lời…' : 'Trợ lý tìm việc của bạn'}</small></span>{unread && <i className="jobi-unread" aria-label="Có phản hồi mới"/>}
    </button>}
    {open && <section ref={panel} id="jobi-panel" tabIndex={-1} className={`jobi-panel ${expanded ? 'is-expanded' : ''}`} role="dialog" aria-modal={mobile ? 'true' : undefined} aria-labelledby="jobi-title" onKeyDown={keyboard}>
      <header className="jobi-header"><div className="jobi-header-brand"><span className="jobi-header-avatar"><img src="/images/jobconnect-mascot.png" alt=""/></span><div><h2 id="jobi-title">Jobi <span>AI</span></h2></div></div>
        <div className="jobi-header-actions"><Action label={view === 'history' ? 'Quay lại trò chuyện' : 'Lịch sử trò chuyện'} icon={view === 'history' ? 'chat' : 'clock'} onClick={() => { rememberScroll(); setView(view === 'history' ? 'chat' : 'history'); if (view !== 'history') void chat.refreshHistory(); }}/><Action label="Tạo hội thoại mới" icon="plus" onClick={create} disabled={busy || chat.loading}/><span className="jobi-desktop-action"><Action label={expanded ? 'Thu gọn cửa sổ' : 'Mở rộng cửa sổ'} icon={expanded ? 'shrink' : 'expand'} onClick={toggleExpanded}/></span><Action label="Đóng Jobi" icon="close" onClick={close}/></div>
      </header>
      {view === 'history' ? <div className="jobi-history">
        <div className="jobi-view-heading"><div><h3 tabIndex={-1}>Lịch sử trò chuyện</h3><p>Chỉ bạn có thể xem. Lưu trong 30 ngày.</p></div></div>
        {chat.historyError && <div className="jobi-error" role="alert"><span>{chat.historyError}</span><button type="button" onClick={() => chat.refreshHistory()}>Tải lại</button></div>}
        <div className="jobi-history-list">{chat.historyLoading && !chat.conversations.length ? <LoadingMessages/> : chat.conversations.length ? groupHistory(chat.conversations).map(([label, rows]) => <section key={label}><h4>{label}</h4>{rows.map(conversation => <div className={`jobi-conversation ${conversation.id === chat.activeId ? 'is-selected' : ''}`} key={conversation.id}>
          <button className="jobi-conversation-select" aria-current={conversation.id === chat.activeId ? 'true' : undefined} type="button" onClick={() => { if (conversation.id !== chat.activeId) { setNewAnswer(false); awaitingAnswer.current = false; void chat.select(conversation.id); } setView('chat'); }}><Icon name="chat" size={19}/><span><strong>{conversation.title}</strong><small>{new Date(conversation.updatedAt).toLocaleString('vi-VN', { day: '2-digit', month: '2-digit', hour: '2-digit', minute: '2-digit' })}</small></span></button><Action label={`Xóa hội thoại ${conversation.title}`} icon="trash" onClick={event => { confirmationTrigger.current = event.currentTarget; setConfirm({ id: conversation.id, all: false }); }} disabled={chat.deleting || busy}/>
        </div>)}</section>) : !chat.historyError && <div className="jobi-empty"><Icon name="chat" size={32}/><h4>Chưa có cuộc trò chuyện</h4><p>Bắt đầu một câu hỏi, Jobi sẽ lưu lịch sử giúp bạn.</p><button type="button" className="jobi-button" onClick={create} disabled={busy}>Bắt đầu trò chuyện</button></div>}</div>
        {chat.hasMoreHistory && <button className="jobi-load-more" type="button" onClick={chat.moreHistory} disabled={chat.historyLoading}>{chat.historyLoading ? 'Đang tải…' : 'Xem thêm hội thoại'}</button>}
        {chat.conversations.length > 0 && <footer className="jobi-history-footer"><button type="button" onClick={event => { confirmationTrigger.current = event.currentTarget; setConfirm({ all: true }); }} disabled={chat.deleting || busy}><Icon name="trash" size={16}/>Xóa toàn bộ lịch sử</button></footer>}
      </div> : <>
        <div className="jobi-messages" ref={scroller} tabIndex={0} onKeyDown={event => { if (['PageUp', 'Home', 'ArrowUp'].includes(event.key)) awaitingAnswer.current = false; }} onWheel={() => { awaitingAnswer.current = false; }} onTouchMove={() => { awaitingAnswer.current = false; }} onScroll={event => {
          const element = event.currentTarget;
          nearBottom.current = element.scrollHeight - element.scrollTop - element.clientHeight < 90;
          if (nearBottom.current && newAnswer) setNewAnswer(false);
        }} role="log" aria-label="Nội dung trò chuyện với Jobi" aria-live="polite" aria-relevant="additions">
          {chat.loading ? <LoadingMessages/> : chat.messages.length ? <>
            {chat.hasOlder && <button className="jobi-load-more" type="button" onClick={rememberOlder} disabled={chat.olderLoading}>{chat.olderLoading ? 'Đang tải…' : 'Tải tin nhắn trước'}</button>}
            <Suspense fallback={<LoadingMessages/>}>{chat.messages.map(message => <JobiMessage key={message.id} message={message} onSuggest={suggest} disabled={sendDisabled} onNavigate={onNavigate} active={message.id === latestAssistant?.id} onClarify={() => input.current?.focus()}/>)}</Suspense>
          </> : <div className="jobi-welcome"><div className="jobi-welcome-art"><img src="/images/jobconnect-mascot.png" alt="Jobi, trợ lý tìm việc của JobConnect"/></div><h3>Xin chào, mình là <span>Jobi!</span></h3><p>Hôm nay bạn muốn tìm việc gì?</p><div className="jobi-suggestions">{suggestions.map(item => <button type="button" key={item.text} disabled={sendDisabled} onClick={() => suggest(item.text, item.profile)}><Icon name={item.icon} size={18}/><span>{item.text}</span><Icon name="arrow" size={14}/></button>)}</div></div>}
          {chat.pending && <div className="jobi-thinking" role="status"><img src="/images/jobconnect-mascot.png" alt=""/><div><strong>{chat.phase === 'paused' ? 'Đang chờ kết nối lại' : chat.phase === 'checking' ? 'Đang kiểm tra kết quả…' : 'Jobi đang suy nghĩ…'}</strong>{chat.pending.conversationId !== chat.activeId && <span>Câu hỏi ở cuộc trò chuyện khác.</span>}{chat.phase !== 'paused' && <i className="jobi-typing" aria-hidden="true"><b/><b/><b/></i>}</div></div>}
        </div>
        {newAnswer && <button type="button" className="jobi-new-answer" onClick={scrollToAnswer}><Icon name="down" size={14}/>Có phản hồi mới · Xem ngay</button>}
        <div className="jobi-feedback" aria-live="polite">{chat.error && <div className={`jobi-error ${chat.error.status === 429 ? 'is-quota' : ''}`} role="alert"><Icon name="alert" size={17}/><div><span>{chat.error.text}</span><div className="jobi-error-actions">{chat.error.question && chat.draft === chat.error.question && !chat.pending && <button type="button" disabled={sendDisabled} onClick={() => sendQuestion(chat.draft)}>Thử lại</button>}{chat.pending ? <button type="button" onClick={chat.checkStatus} disabled={chat.phase !== 'paused' && chat.phase !== 'idle'}>Kiểm tra kết quả</button> : chat.error.status === 404 ? <button type="button" onClick={() => chat.refreshHistory().then(() => setView('history'))}>Mở lịch sử</button> : !chat.error.status && !chat.messages.length ? <button type="button" onClick={chat.reload}>Tải lại</button> : null}<button type="button" onClick={chat.dismissError}>Đã hiểu</button></div></div></div>}</div>
        <form className="jobi-composer" onSubmit={event => { event.preventDefault(); if (!sendDisabled) sendQuestion(chat.draft); }}>
          {useProfile && <p id="jobi-profile-details" className="jobi-profile-disclosure">Chỉ kỹ năng và địa điểm được gửi cùng câu hỏi đến Gemini. Jobi không đọc file CV. Không nhập thông tin nhạy cảm.</p>}
          <div className="jobi-input-wrap">
            <label className="jobi-sr-only" htmlFor="jobi-question">Câu hỏi cho Jobi</label>
            <textarea ref={input} id="jobi-question" placeholder="Hỏi Jobi về việc làm, CV, kỹ năng…" rows={1}
              maxLength={MAX_QUESTION_LENGTH} value={chat.draft} onChange={event => chat.setDraft(event.target.value)}
              onKeyDown={event => {
                if (event.key === 'Enter' && !event.shiftKey && !event.nativeEvent.isComposing) {
                  event.preventDefault();
                  if (!sendDisabled && chat.draft.trim()) sendQuestion(chat.draft);
                }
              }} aria-describedby="jobi-input-help"/>
            <div className="jobi-input-actions">
              <label className="jobi-profile-option">
                <input type="checkbox" aria-label="Tham khảo kỹ năng và địa điểm từ hồ sơ" checked={useProfile}
                  aria-describedby={useProfile ? 'jobi-profile-details' : undefined}
                  onChange={event => setUseProfile(event.target.checked)} disabled={busy}/>
                Tham khảo hồ sơ
              </label>
              <span id="jobi-input-help" className="jobi-sr-only">Enter để gửi, Shift và Enter để xuống dòng</span>
              {chat.draft.length >= MAX_QUESTION_LENGTH - 200 && <small>{chat.draft.length}/{MAX_QUESTION_LENGTH}</small>}
              <button className="jobi-send" type="submit" aria-label="Gửi câu hỏi" disabled={sendDisabled || !chat.draft.trim()}><Icon name="send" size={19}/></button>
            </div>
          </div>
          {cooldown > 0 && <p className="jobi-cooldown">Có thể thử lại sau {cooldown} giây</p>}
          <p className="jobi-disclaimer">Jobi có thể mắc sai sót. Hãy kiểm tra thông tin quan trọng</p>
        </form>
      </>}
      {confirm && <Confirmation profile={confirm.profile} all={confirm.all} question={confirm.question} busy={chat.deleting || busy} onCancel={cancelConfirmation} onConfirm={confirmAction}/>}
    </section>}
  </div>;
}
