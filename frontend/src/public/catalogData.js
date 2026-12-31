import { useEffect, useState } from 'react';
import { api } from '../api';
import { useData } from '../home/HomePage';

export const rows=data=>Array.isArray(data)?data:data?.content||[];

// The public company endpoint has pagination but no search parameters.
// Finish reading the catalog before filtering it, so results are never partial.
export function useCompanyCatalog(){
  const [state,setState]=useState({loading:true,data:[],error:''});
  const [revision,setRevision]=useState(0);
  useEffect(()=>{
    let active=true;
    setState({loading:true,data:[],error:''});
    (async()=>{
      const first=await api.get('/companies?page=0&size=100&sort=name,asc');
      const companies=[...first.content];
      for(let page=1;page<first.totalPages;page++){
        if(!active)return;
        const next=await api.get(`/companies?page=${page}&size=100&sort=name,asc`);
        companies.push(...next.content);
      }
      if(active)setState({loading:false,data:[...new Map(companies.map(company=>[company.id,company])).values()],error:''});
    })().catch(()=>{if(active)setState({loading:false,data:[],error:'Chưa tải được danh sách công ty. Vui lòng thử lại.'})});
    return()=>{active=false};
  },[revision]);
  return {...state,retry:()=>setRevision(value=>value+1)};
}

export function usePublicJobCounts(items,kind){
  const inventory=useData('/jobs?page=0&size=100&sort=publishedAt,desc');
  const ids=items.map(item=>item.id).join(',');
  const [state,setState]=useState({loading:true,counts:{}});
  useEffect(()=>{
    let active=true;
    const keys=ids?ids.split(','):[];
    setState({loading:true,counts:{}});
    if(inventory.loading)return()=>{active=false};
    if(inventory.data&&rows(inventory.data).length===inventory.data.totalElements){
      const counts=Object.fromEntries(keys.map(id=>[id,0]));
      for(const job of rows(inventory.data)){
        const id=kind==='company'?job.companyId:job.categoryId;
        if(Object.hasOwn(counts,id))counts[id]++;
      }
      setState({loading:false,counts});
    }else{
      Promise.allSettled(keys.map(async id=>{
        const path=kind==='company'?`/companies/${id}/jobs?page=0&size=1`:`/jobs?categoryId=${id}&page=0&size=1`;
        const data=await api.get(path);
        return [id,data.totalElements];
      })).then(results=>{if(active)setState({loading:false,counts:Object.fromEntries(results.filter(result=>result.status==='fulfilled').map(result=>result.value))})});
    }
    return()=>{active=false};
  },[ids,kind,inventory.loading,inventory.data]);
  return state;
}

export function publicWebsite(value){
  try{const url=new URL(value);return ['http:','https:'].includes(url.protocol)?url.href:null}catch{return null}
}
