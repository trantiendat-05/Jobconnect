import { createContext, useContext, useEffect, useRef, useState } from 'react';
import { api } from '../api';
import { useDashboard } from '../dashboard/DashboardContext';

export const EmployerContext=createContext(null);
export const useEmployer=()=>useContext(EmployerContext);
export const rows=data=>Array.isArray(data)?data:data?.content||[];
export const dateLabel=value=>value?new Date(value).toLocaleDateString('vi-VN'):'Chưa cập nhật';
export const isOpen=job=>job.status==='OPEN'&&new Date(job.expiresAt).getTime()>Date.now();
export const transitions=status=>status==='PENDING'?['REVIEWING','ACCEPTED','REJECTED']:status==='REVIEWING'?['ACCEPTED','REJECTED']:[];
export const applicationLabels={PENDING:'Chờ xem xét',REVIEWING:'Đang xem xét',ACCEPTED:'Được chấp nhận',REJECTED:'Bị từ chối',WITHDRAWN:'Đã rút đơn'};
export const employmentLabels={FULL_TIME:'Toàn thời gian',PART_TIME:'Bán thời gian',CONTRACT:'Hợp đồng'};
export const workplaceLabels={ONSITE:'Tại văn phòng',HYBRID:'Kết hợp',REMOTE:'Làm từ xa'};

export function message(error){
  if(error.status===401)return 'Phiên đăng nhập đã hết hạn. Vui lòng đăng nhập lại.';
  if(error.status===403)return 'Tài khoản của bạn không có quyền thực hiện thao tác này.';
  if(error.status===404)return 'Không tìm thấy thông tin hoặc bạn không có quyền truy cập.';
  if(error.status===409)return error.message||'Dữ liệu đã thay đổi. Vui lòng kiểm tra trạng thái hiện tại.';
  if(error.status===503)return 'Dịch vụ đang tạm gián đoạn. Vui lòng thử lại sau.';
  return error.message||'Chưa thể hoàn tất yêu cầu. Vui lòng thử lại.';
}

export function useRemote(path,{missingAllowed=false,refreshKey}={}){
  const [state,setState]=useState({path,loading:!!path,data:null,error:null});
  const [revision,setRevision]=useState(0);
  useEffect(()=>{let active=true;setState({path,loading:!!path,data:null,error:null});if(path)api.get(path).then(data=>{if(active)setState({path,loading:false,data,error:null})}).catch(error=>{if(active)setState({path,loading:false,data:null,error:missingAllowed&&error.status===404?null:error})});return()=>{active=false}},[path,missingAllowed,refreshKey,revision]);
  return {...(state.path===path?state:{loading:!!path,data:null,error:null}),retry:()=>setRevision(value=>value+1)};
}

export async function collectPages(path){
  const join=path.includes('?')?'&':'?';
  const first=await api.get(path+join+'page=0&size=100');
  const result=[...rows(first)];
  for(let page=1;page<(first.totalPages||0);page++)result.push(...rows(await api.get(path+join+`page=${page}&size=100`)));
  return [...new Map(result.map(item=>[item.id,item])).values()];
}

export function useOwnedJobs(refreshKey,company){
  const [state,setState]=useState({loading:true,data:[],error:null}),[revision,setRevision]=useState(0);
  useEffect(()=>{
    let active=true;setState({loading:true,data:[],error:null});
    if(company.loading)return()=>{active=false};
    if(company.error){setState({loading:false,data:[],error:company.error});return()=>{active=false}}
    if(!company.data){setState({loading:false,data:[],error:null});return()=>{active=false}}
    collectPages('/employers/me/jobs?sort=publishedAt,desc').then(data=>{if(active)setState({loading:false,data,error:null})}).catch(error=>{if(active)setState({loading:false,data:[],error})});
    return()=>{active=false};
  },[refreshKey,revision,company.loading,company.error,company.data?.id]);
  return {...state,retry:()=>setRevision(value=>value+1)};
}

export function useOwnedApplications(jobs){
  const ids=jobs.data.map(job=>job.id).join(',');
  const [state,setState]=useState({loading:true,data:[],error:null}),[revision,setRevision]=useState(0);
  useEffect(()=>{
    let active=true;
    setState({loading:true,data:[],error:null});
    if(jobs.loading)return()=>{active=false};
    if(jobs.error){setState({loading:false,data:[],error:jobs.error});return()=>{active=false}}
    const queue=ids?ids.split(','):[],records=[];
    const worker=async()=>{while(queue.length&&active){const id=queue.shift();records.push(...await collectPages(`/employers/me/jobs/${id}/applications`))}};
    Promise.all(Array.from({length:Math.min(4,queue.length)},worker)).then(()=>{if(active)setState({loading:false,data:[...new Map(records.map(item=>[item.id,item])).values()].sort((a,b)=>new Date(b.appliedAt)-new Date(a.appliedAt)),error:null})}).catch(error=>{if(active)setState({loading:false,data:[],error})});
    return()=>{active=false};
  },[ids,jobs.loading,jobs.error,revision]);
  return {...state,retry:()=>setRevision(value=>value+1)};
}

export function useAction(){
  const {notify}=useDashboard();
  const [state,setState]=useState({busy:false,error:'',success:''});
  const pending=useRef(false);
  const run=async(fn,{success='Đã cập nhật thành công.',after}={})=>{
    if(pending.current)return;
    pending.current=true;setState({busy:true,error:'',success:''});
    try{const result=await fn();setState({busy:false,error:'',success});notify(success);after?.(result);return result}catch(error){const errorText=message(error);setState({busy:false,error:errorText,success:''});notify(errorText,'error');return null}finally{pending.current=false}
  };
  return {...state,run,clear:()=>setState(current=>({...current,error:'',success:''}))};
}

export async function downloadApplicationCv(applicationId){
  const blob=await api.file(`/employers/me/applications/${applicationId}/resume`);
  const extension=({'application/pdf':'pdf','application/msword':'doc','application/vnd.openxmlformats-officedocument.wordprocessingml.document':'docx'})[blob.type]||'bin';
  const url=URL.createObjectURL(blob),link=document.createElement('a');link.href=url;link.download='cv-ung-vien.'+extension;link.click();setTimeout(()=>URL.revokeObjectURL(url),1000);
}
