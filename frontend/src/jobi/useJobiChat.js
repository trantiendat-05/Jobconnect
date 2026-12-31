import { useCallback, useEffect, useRef, useState } from 'react';
import { jobiApi } from './jobiApi';
import { errorText, mergeMessages, readMetadata, writeMetadata, turnFailure, MAX_QUESTION_LENGTH, POLL_FIRST_MS, POLL_INTERVAL_MS, POLL_WINDOW_MS, POST_TIMEOUT_MS } from './jobiUtils';

export default function useJobiChat(userId, open, historyVisible = false) {
  const historyVisibleRef = useRef(historyVisible); historyVisibleRef.current = historyVisible;
  const [initial] = useState(() => readMetadata(userId));
  const [activeId, setActiveId] = useState(initial.activeId);
  const active = useRef(initial.activeId), pendingRef = useRef(initial.pending);
  const [pending, setPending] = useState(initial.pending), [phase, setPhase] = useState(initial.pending ? 'checking' : 'idle');
  const [conversations, setConversations] = useState([]), [messages, setMessages] = useState([]);
  const [loading, setLoading] = useState(false), [historyLoading, setHistoryLoading] = useState(false), [olderLoading, setOlderLoading] = useState(false);
  const [creating, setCreating] = useState(false), [deleting, setDeleting] = useState(false);
  const [error, setError] = useState(null), [historyError, setHistoryError] = useState(null);
  const [hasMoreHistory, setHasMoreHistory] = useState(false), [hasOlder, setHasOlder] = useState(false);
  const [retryAt, setRetryAt] = useState(0), [draft, setDraft] = useState('');
  const historyPage = useRef(0), messagePage = useRef(0), viewSequence = useRef(0), historySequence = useRef(0);
  const life = useRef(null), timer = useRef(null), pollSequence = useRef(0), pollStartedAt = useRef(0);
  const initialized = useRef(false), sendLock = useRef(false), createLock = useRef(false), postSettled = useRef(true);
  const pollRef = useRef(null);
  const alive = useCallback(scope => !!scope && !scope.signal.aborted && life.current === scope, []);
  useEffect(() => {
    const scope = new AbortController(); life.current = scope;
    return () => { scope.abort(); clearTimeout(timer.current); pollSequence.current++; initialized.current = false; };
  }, []);
  const call = useCallback(async (action, scope, timeout = 12000) => {
    if (!alive(scope)) throw new DOMException('Session changed', 'AbortError');
    const controller = new AbortController(), abort = () => controller.abort();
    scope.signal.addEventListener('abort', abort, { once: true });
    const limit = setTimeout(abort, timeout);
    try {
      const result = await action({ signal: controller.signal });
      if (!alive(scope)) throw new DOMException('Session changed', 'AbortError');
      return result;
    } finally { clearTimeout(limit); scope.signal.removeEventListener('abort', abort); }
  }, [alive]);
  const remember = useCallback(() => writeMetadata(userId, active.current, pendingRef.current), [userId]);
  const choose = useCallback(id => { active.current = id; setActiveId(id); remember(); }, [remember]);
  const stopPolling = useCallback(() => { clearTimeout(timer.current); pollSequence.current++; }, []);
  const clearPending = useCallback(() => {
    stopPolling(); pendingRef.current = null; setPending(null); setPhase('idle'); sendLock.current = false; remember();
  }, [remember, stopPolling]);
  const showError = useCallback(e => {
    setError({ status: e?.status, text: errorText(e) });
    if ([429, 503].includes(e?.status) && e.retryAfterSeconds) setRetryAt(Date.now() + e.retryAfterSeconds * 1000);
  }, []);
  const refreshHistory = useCallback(async (page = 0, append = false) => {
    const scope = life.current, sequence = ++historySequence.current;
    setHistoryLoading(true); setHistoryError(null);
    try {
      const result = await call(options => jobiApi.list(page, options), scope);
      if (sequence !== historySequence.current) return;
      setConversations(old => append ? mergeMessages(old, result.content) : result.content);
      historyPage.current = result.page; setHasMoreHistory(result.page + 1 < result.totalPages);
      return result.content;
    } catch (e) { if (alive(scope) && sequence === historySequence.current) setHistoryError(errorText(e)); }
    finally { if (alive(scope) && sequence === historySequence.current) setHistoryLoading(false); }
  }, [alive, call]);
  const select = useCallback(async id => {
    const scope = life.current, sequence = ++viewSequence.current;
    choose(id); setMessages([]); setHasOlder(false); setLoading(true); setError(null);
    try {
      let result = await call(options => jobiApi.messages(id, 0, options), scope);
      if (result.totalPages > 1) result = await call(options => jobiApi.messages(id, result.totalPages - 1, options), scope);
      if (sequence !== viewSequence.current) return;
      setMessages(result.content); messagePage.current = result.page; setHasOlder(result.page > 0);
    } catch (e) {
      if (alive(scope) && sequence === viewSequence.current) {
        showError(e);
        if (e.status === 404) { choose(null); if (pendingRef.current?.conversationId === id) clearPending(); }
      }
    } finally { if (alive(scope) && sequence === viewSequence.current) setLoading(false); }
  }, [alive, call, choose, clearPending, showError]);
  const applyTurn = useCallback((turn, descriptor) => {
    if (pendingRef.current?.clientRequestId !== descriptor.clientRequestId) return false;
    if (active.current === descriptor.conversationId) setMessages(old => mergeMessages(
      old.filter(message => !message.optimistic), [turn.userMessage, turn.assistantMessage],
    ));
    if (turn.status === 'COMPLETED' || turn.status === 'FAILED') {
      clearPending();
      if (turn.status === 'FAILED' && active.current === descriptor.conversationId) {
        const question = turn.userMessage?.content || descriptor.question;
        if (question) setDraft(current => current || question);
        setError({ text: turnFailure(turn), question });
      } else setError(null);
      // History is refreshed when opened; don't put another list/count request on every answer's path.
      if (historyVisibleRef.current) void refreshHistory();
      return true;
    }
    return false;
  }, [clearPending, refreshHistory]);
  const schedule = useCallback((descriptor, delay = POLL_FIRST_MS, freshWindow = false) => {
    clearTimeout(timer.current);
    if (freshWindow) pollStartedAt.current = Date.now();
    const sequence = pollSequence.current;
    timer.current = setTimeout(() => pollRef.current?.(descriptor, sequence), delay);
  }, []);
  pollRef.current = async (descriptor, sequence) => {
    const scope = life.current;
    if (!alive(scope) || sequence !== pollSequence.current || pendingRef.current?.clientRequestId !== descriptor.clientRequestId) return;
    try {
      const turn = await call(options => jobiApi.turn(descriptor.conversationId, descriptor.clientRequestId, options), scope, 9000);
      if (sequence !== pollSequence.current || !alive(scope)) return;
      if (applyTurn(turn, descriptor)) return;
      setPhase('checking');
    } catch (e) {
      if (!alive(scope) || sequence !== pollSequence.current) return;
      if (e.status === 401 || e.status === 403) { clearPending(); showError(e); return; }
      if (e.status === 404 && postSettled.current && Date.now() - descriptor.startedAt >= POST_TIMEOUT_MS) {
        if (active.current === descriptor.conversationId && descriptor.question) setDraft(current => current || descriptor.question);
        clearPending(); setError({ text: 'Chưa tìm thấy lượt xử lý này trên hệ thống. Jobi không tự gửi lại câu hỏi; bạn có thể kiểm tra lịch sử hoặc gửi một câu hỏi mới.' }); return;
      }
    }
    if (Date.now() - pollStartedAt.current >= POLL_WINDOW_MS) {
      setPhase('paused'); setError({ text: 'Chưa xác nhận được kết quả. Đã dừng kiểm tra tự động để tránh gọi liên tục. Hãy kiểm tra lại khi có kết nối; câu hỏi không được gửi lại.' }); return;
    }
    schedule(descriptor, POLL_INTERVAL_MS);
  };
  const initialize = useCallback(async () => {
    if (initialized.current) return;
    initialized.current = true; const scope = life.current;
    setLoading(true);
    const saved = pendingRef.current;
    const knownId = saved?.conversationId || active.current;
    if (knownId) await Promise.all([refreshHistory(), select(knownId)]);
    else {
      const list = await refreshHistory();
      if (!alive(scope)) return;
      if (list?.[0]?.id) await select(list[0].id); else setLoading(false);
    }
    if (alive(scope) && pendingRef.current) { setPhase('checking'); schedule(pendingRef.current, 0, true); }
  }, [alive, refreshHistory, schedule, select]);
  useEffect(() => { if (open) void initialize(); }, [open, initialize]);
  const create = useCallback(async () => {
    if (createLock.current || pendingRef.current) return null;
    const scope = life.current; createLock.current = true; setCreating(true); setError(null);
    try {
      const item = await call(options => jobiApi.create(options), scope);
      viewSequence.current++; choose(item.id); setMessages([]); setHasOlder(false); messagePage.current = 0; setDraft('');
      setConversations(old => [item, ...old.filter(c => c.id !== item.id)]); return item.id;
    } catch (e) { if (alive(scope)) showError(e); return null; }
    finally { if (alive(scope)) { createLock.current = false; setCreating(false); } }
  }, [alive, call, choose, showError]);
  const send = useCallback(async (content, useProfile) => {
    const text = content.trim();
    if (!text || text.length > MAX_QUESTION_LENGTH || sendLock.current || pendingRef.current || retryAt > Date.now()) return;
    sendLock.current = true; const scope = life.current; setError(null);
    let id = active.current;
    if (!id) id = await create();
    if (!id || !alive(scope)) { sendLock.current = false; return; }
    // Only in memory. writeMetadata persists opaque IDs and the timestamp.
    const descriptor = { conversationId: id, clientRequestId: crypto.randomUUID(), startedAt: Date.now(), question: text };
    pendingRef.current = descriptor; setPending(descriptor); postSettled.current = false; remember();
    setPhase('sending'); setDraft(''); pollSequence.current++; schedule(descriptor, POLL_FIRST_MS, true);
    if (active.current === id) setMessages(old => [...old, { id: `pending:${descriptor.clientRequestId}`, role: 'USER', content: text, optimistic: true, createdAt: new Date().toISOString() }]);
    try {
      const turn = await call(options => jobiApi.send(id, { clientRequestId: descriptor.clientRequestId, content: text, useProfile: !!useProfile }, options), scope, POST_TIMEOUT_MS);
      if (alive(scope) && pendingRef.current?.clientRequestId === descriptor.clientRequestId) applyTurn(turn, descriptor);
    } catch (e) {
      if (!alive(scope) || pendingRef.current?.clientRequestId !== descriptor.clientRequestId) return;
      if ([400, 401, 403, 404, 429].includes(e.status)) {
        clearPending(); setMessages(old => old.filter(message => !message.optimistic));
        if (active.current === id) setDraft(current => current || text);
        showError(e);
      } else {
        showError(e); setPhase('checking'); schedule(descriptor, 0);
      }
    } finally { if (alive(scope)) postSettled.current = true; }
  }, [alive, applyTurn, call, clearPending, create, remember, retryAt, schedule, showError]);
  const older = useCallback(async () => {
    if (olderLoading || messagePage.current <= 0 || !active.current) return;
    const scope = life.current, id = active.current, page = messagePage.current - 1;
    setOlderLoading(true);
    try {
      const result = await call(options => jobiApi.messages(id, page, options), scope);
      if (active.current !== id) return;
      setMessages(old => mergeMessages(result.content, old)); messagePage.current = result.page; setHasOlder(result.page > 0);
    } catch (e) { if (alive(scope)) showError(e); }
    finally { if (alive(scope)) setOlderLoading(false); }
  }, [alive, call, olderLoading, showError]);
  const remove = useCallback(async id => {
    const scope = life.current; setDeleting(true); setHistoryError(null);
    try {
      await call(options => id ? jobiApi.remove(id, options) : jobiApi.removeAll(options), scope);
      if (!id || active.current === id) { viewSequence.current++; choose(null); setMessages([]); setHasOlder(false); setError(null); setDraft(''); }
      if (!id || pendingRef.current?.conversationId === id) clearPending();
      await refreshHistory(); return true;
    } catch (e) { if (alive(scope)) setHistoryError(errorText(e)); return false; }
    finally { if (alive(scope)) setDeleting(false); }
  }, [alive, call, choose, clearPending, refreshHistory]);
  const checkStatus = useCallback(() => { if (pendingRef.current) { setError(null); setPhase('checking'); schedule(pendingRef.current, 0, true); } }, [schedule]);
  return { activeId, messages, conversations, pending, phase, loading, historyLoading, olderLoading, creating, deleting, error, historyError,
    hasMoreHistory, hasOlder, draft, setDraft, retryAt, send, create, select, remove, older, checkStatus,
    refreshHistory, moreHistory: () => refreshHistory(historyPage.current + 1, true),
    reload: () => active.current ? select(active.current) : refreshHistory(), dismissError: () => setError(null) };
}
