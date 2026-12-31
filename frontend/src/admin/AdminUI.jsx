import { useEffect, useId, useRef, useState } from 'react';
import Icon from '../home/Icon';
import { CandidateEmpty, CandidateError, CandidateLoading } from '../candidate/CandidateViews';
import { applicationLabels, errorMessage } from './adminData';
import { DashboardPageHeader } from '../dashboard/DashboardUI';

export function AdminHeader({title,description,children}){return <DashboardPageHeader title={title} description={description} className="ad-page-heading">{children}</DashboardPageHeader>}
export function AdminNotice({action}){return action.error?<div className="ad-notice is-error" role="alert"><Icon name="close" size={18}/>{action.error}</div>:null}
export function AdminState({source,empty=false,children}){if(source.loading)return <CandidateLoading/>;if(source.error)return <CandidateError message={errorMessage(source.error)} retry={source.retry}/>;if(empty)return <CandidateEmpty title="Chưa có dữ liệu phù hợp" text="Thử đổi bộ lọc, chuyển trang hoặc tải lại danh sách."/>;return children}
export function AdminBadge({tone='neutral',children}){return <span className={'ad-badge ad-badge-'+tone}>{children}</span>}
export function AccountBadge({active}){return <AdminBadge tone={active?'green':'red'}>{active?'Đang hoạt động':'Đã khóa'}</AdminBadge>}
export function ApplicationBadge({status}){return <AdminBadge tone={{PENDING:'amber',REVIEWING:'blue',ACCEPTED:'green',REJECTED:'red',WITHDRAWN:'neutral'}[status]}>{applicationLabels[status]||status}</AdminBadge>}
export function AdminJobBadge({job}){const expired=job.status==='OPEN'&&new Date(job.expiresAt)<=new Date();return <AdminBadge tone={expired?'amber':{OPEN:'green',CLOSED:'neutral',HIDDEN:'red'}[job.status]}>{expired?'Hết hạn':{OPEN:'Đang tuyển',CLOSED:'Đã đóng',HIDDEN:'Bị ẩn'}[job.status]||job.status}</AdminBadge>}
export function AdminField({label,children,multiline=false,...props}){const id=useId();return <label className="ad-field" htmlFor={id}><span>{label}</span>{children||(multiline?<textarea id={id} aria-label={label} {...props}/>:<input id={id} aria-label={label} {...props}/>)}</label>}

export function AdminModal({title,children,onClose,busy=false,footer}){
  const ref=useRef(null),titleId=useId();
  useEffect(()=>{const dialog=ref.current;dialog.showModal();return()=>dialog.close()},[]);
  return <dialog ref={ref} className="ad-modal" aria-labelledby={titleId} onCancel={event=>{event.preventDefault();if(!busy)onClose()}} onClick={event=>{if(event.target===event.currentTarget&&!busy)onClose()}}><div className="ad-modal-heading"><h2 id={titleId}>{title}</h2><button type="button" disabled={busy} onClick={onClose} aria-label="Đóng hộp thoại"><Icon name="close" size={21}/></button></div><div className="ad-modal-body">{children}</div>{footer&&<div className="ad-modal-footer">{footer}</div>}</dialog>;
}
export function AdminConfirm({title,children,label='Xác nhận',danger=false,onConfirm,onClose}){
  const [busy,setBusy]=useState(false),[error,setError]=useState('');
  return <AdminModal title={title} busy={busy} onClose={onClose} footer={<><button className="ad-button" disabled={busy} onClick={onClose}>Hủy</button><button className={'ad-button '+(danger?'is-danger':'is-primary')} disabled={busy} onClick={async()=>{setBusy(true);setError('');try{if(await onConfirm())onClose();else setError('Thao tác chưa hoàn tất. Vui lòng thử lại hoặc đóng hộp thoại để xem lỗi.')}catch(e){setError(errorMessage(e))}finally{setBusy(false)}}}>{busy?'Đang xử lý…':label}</button></>}><p>{children}</p>{error&&<p className="ad-modal-error" role="alert">{error}</p>}</AdminModal>;
}
export function AdminDetails({fields}){return <dl className="ad-details">{fields.map(([label,value])=><div key={label}><dt>{label}</dt><dd>{value??'Chưa cập nhật'}</dd></div>)}</dl>}
export function AdminListTools({list,placeholder,filters=[],filterLabel='Trạng thái'}){
  return <><div className="ad-toolbar"><label className="ad-search"><Icon name="search" size={18}/><input aria-label="Tìm trong trang hiện tại" placeholder={placeholder} value={list.query} onChange={event=>list.set('q',event.target.value)}/></label>{filters.length>0&&<label className="ad-select"><span>{filterLabel}</span><select aria-label={filterLabel} value={list.filter} onChange={event=>list.set('filter',event.target.value)}><option value="">Tất cả</option>{filters.map(([value,label])=><option key={value} value={value}>{label}</option>)}</select></label>}<button className="ad-button" onClick={list.source.retry}><Icon name="clock" size={16}/>Tải lại</button></div><p className="ad-filter-note">Tìm kiếm và bộ lọc áp dụng cho các bản ghi trên trang hiện tại.</p></>;
}
export function AdminPagination({list}){
  const total=list.source.data?.totalElements??0,pages=list.source.data?.totalPages||0;
  return <div className="ad-pagination"><label>Hiển thị<select aria-label="Số bản ghi mỗi trang" value={list.size} onChange={event=>list.set('size',event.target.value)}>{[10,20,50].map(size=><option key={size} value={size}>{size}</option>)}</select><span>/ {total} bản ghi</span></label><div><button className="ad-button" aria-label="Trang trước" disabled={list.page===0||list.source.loading} onClick={()=>list.set('page',String(list.page-1))}><Icon name="chevron" className="ad-icon-back" size={15}/></button><span>Trang {list.page+1} / {Math.max(1,pages)}</span><button className="ad-button" aria-label="Trang sau" disabled={list.page+1>=pages||list.source.loading} onClick={()=>list.set('page',String(list.page+1))}><Icon name="chevron" size={15}/></button></div></div>;
}
export function AdminTable({headers,children}){return <><p className="ad-table-scroll-note"><Icon name="arrow" size={14}/>Vuốt ngang để xem đầy đủ bảng</p><div className="ad-table-wrap" role="region" aria-label="Bảng dữ liệu có thể cuộn ngang" tabIndex={0}><table className="ad-table"><thead><tr>{headers.map(header=><th scope="col" key={header}>{header}</th>)}</tr></thead><tbody>{children}</tbody></table></div></>}
