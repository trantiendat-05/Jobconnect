import { useEffect, useRef, useState } from 'react';
import { useSearchParams } from 'react-router-dom';
import { api } from '../api';
import { useDashboard } from '../dashboard/DashboardContext';

export const roleLabels={CANDIDATE:'Ứng viên',EMPLOYER:'Nhà tuyển dụng',ADMIN:'Quản trị viên'};
export const applicationLabels={PENDING:'Chờ xem xét',REVIEWING:'Đang xem xét',ACCEPTED:'Được chấp nhận',REJECTED:'Bị từ chối',WITHDRAWN:'Đã rút đơn'};
export const dateLabel=value=>value?new Date(value).toLocaleDateString('vi-VN'):'Chưa cập nhật';
export const shortId=id=>id?String(id).slice(0,8).toUpperCase():'—';
export function errorMessage(error){
  if(error?.status===401)return 'Phiên đăng nhập đã hết hạn. Vui lòng đăng nhập lại.';
  if(error?.status===403)return 'Tài khoản không có quyền thực hiện thao tác này.';
  if(error?.status===404)return 'Không tìm thấy thông tin yêu cầu.';
  if(error?.status===409)return error.message||'Dữ liệu đã thay đổi. Vui lòng tải lại và thử lại.';
  return error?.message||'Chưa thể tải dữ liệu. Vui lòng thử lại.';
}

export function useAdminResource(path){
  const [revision,setRevision]=useState(0),[state,setState]=useState({path,loading:!!path,data:null,error:null});
  useEffect(()=>{let active=true;setState({path,loading:!!path,data:null,error:null});if(path)api.get(path).then(data=>{if(active)setState({path,loading:false,data,error:null})}).catch(error=>{if(active)setState({path,loading:false,data:null,error})});return()=>{active=false}},[path,revision]);
  return {...(state.path===path?state:{loading:!!path,data:null,error:null}),retry:()=>setRevision(value=>value+1)};
}

export function useAdminList(kind){
  const [params,setParams]=useSearchParams();
  const raw=Number(params.get('page')||0),page=Number.isSafeInteger(raw)&&raw>=0?raw:0;
  const size=[10,20,50].includes(Number(params.get('size')))?Number(params.get('size')):20;
  const source=useAdminResource(`/admin/${kind}?page=${page}&size=${size}`);
  const set=(key,value)=>setParams(current=>{const next=new URLSearchParams(current);if(value)next.set(key,value);else next.delete(key);if(key==='size')next.delete('page');return next});
  return {source,items:source.data?.content||[],page,size,query:params.get('q')||'',filter:params.get('filter')||'',set};
}

export function useAdminIndex(kind){
  const [state,setState]=useState({loading:true,data:[],error:null});
  useEffect(()=>{let active=true;(async()=>{const first=await api.get(`/admin/${kind}?page=0&size=100`),items=[...first.content];for(let page=1;page<first.totalPages&&active;page++)items.push(...(await api.get(`/admin/${kind}?page=${page}&size=100`)).content);if(active)setState({loading:false,data:items,error:null})})().catch(error=>{if(active)setState({loading:false,data:[],error})});return()=>{active=false}},[kind]);
  return state;
}

export function useAdminAction(){
  const {notify}=useDashboard();
  const pending=useRef(false);
  const [state,setState]=useState({busy:false,error:'',success:''});
  const run=async(fn,success,after)=>{
    if(pending.current)return false;
    pending.current=true;setState({busy:true,error:'',success:''});
    try{const result=await fn();setState({busy:false,error:'',success});notify(success);await after?.(result);return true}catch(error){const errorText=errorMessage(error);setState({busy:false,error:errorText,success:''});notify(errorText,'error');return false}finally{pending.current=false}
  };
  return {...state,run,clear:()=>setState(current=>({...current,error:'',success:''}))};
}
