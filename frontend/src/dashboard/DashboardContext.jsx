import { createContext, useCallback, useContext, useEffect, useRef, useState } from 'react';
import Icon from '../home/Icon';

const DashboardContext=createContext(null);
export function useDashboard(){const value=useContext(DashboardContext);if(!value)throw new Error('DashboardProvider is required');return value}

function Toast({item,onDismiss}){
  useEffect(()=>{const timer=setTimeout(()=>onDismiss(item.id),6000);return()=>clearTimeout(timer)},[item.id,onDismiss]);
  return <div className={'ds-toast ds-toast-'+item.type} role={item.type==='error'?'alert':'status'}><span><Icon name={item.type==='error'?'close':'check'} size={19}/></span><p>{item.message}</p><button type="button" onClick={()=>onDismiss(item.id)} aria-label="Đóng thông báo"><Icon name="close" size={16}/></button></div>;
}

export function DashboardProvider({children}){
  const [toasts,setToasts]=useState([]),[request,setRequest]=useState(null),serial=useRef(0),pending=useRef(null),dialog=useRef(null);
  const notify=useCallback((message,type='success')=>setToasts(current=>[...current.slice(-2),{id:++serial.current,message,type}]),[]);
  const dismiss=useCallback(id=>setToasts(current=>current.filter(item=>item.id!==id)),[]);
  const confirm=useCallback(options=>new Promise(resolve=>{pending.current?.(false);pending.current=resolve;setRequest(options)}),[]);
  const settle=useCallback(result=>{pending.current?.(result);pending.current=null;setRequest(null)},[]);
  useEffect(()=>{if(request&&!dialog.current?.open)dialog.current?.showModal()},[request]);
  useEffect(()=>()=>pending.current?.(false),[]);
  return <DashboardContext.Provider value={{notify,confirm}}>{children}<div className="ds-toasts" aria-label="Thông báo thao tác">{toasts.map(item=><Toast key={item.id} item={item} onDismiss={dismiss}/>)}</div>{request&&<dialog ref={dialog} className="ds-confirm" aria-labelledby="ds-confirm-title" aria-describedby="ds-confirm-message" onCancel={event=>{event.preventDefault();settle(false)}} onClick={event=>{if(event.target===event.currentTarget)settle(false)}}><div className={'ds-confirm-icon'+(request.danger?' is-danger':'')}><Icon name={request.danger?'alert':'check'} size={23}/></div><h2 id="ds-confirm-title">{request.title||'Xác nhận thao tác'}</h2><p id="ds-confirm-message">{request.message}</p><div><button type="button" className="button secondary" autoFocus onClick={()=>settle(false)}>Hủy</button><button type="button" className={'button '+(request.danger?'danger':'primary')} onClick={()=>settle(true)}>{request.label||'Xác nhận'}</button></div></dialog>}</DashboardContext.Provider>;
}
