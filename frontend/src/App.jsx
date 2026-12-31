import { useCallback, useEffect, useState } from 'react';
import { Link, Route, Routes, useNavigate, useSearchParams } from 'react-router-dom';
import { api, ApiError, clearTokens, saveTokens } from './api';
import HomePage from './home/HomePage';
import JobsPage from './jobs/JobsPage';
import JobDetailPage from './jobs/JobDetailPage';
import PublicSiteLayout from './public/PublicSiteLayout';
import { CompaniesPage, CompanyDetailPage, CategoriesPage } from './public/CatalogPages';
import EmployerPortal from './employer/EmployerPortal';
import AdminPortal from './admin/AdminPortal';
import { EmployerPageHeader } from './employer/EmployerUI';
import CandidatePortal, { CandidatePageHeader } from './candidate/CandidatePortal';
import { CandidateApplications, CandidateNotifications, CandidateResumes, CandidateSavedJobs, CandidateSettings, CandidateSkills } from './candidate/CandidateViews';
import CandidateRegistration from './auth/CandidateRegistration';
import EmployerRegistration from './auth/EmployerRegistration';
import AuthMascot from './auth/AuthMascot';
import { RegistrationField } from './auth/RegistrationUI';
import { useDashboard } from './dashboard/DashboardContext';
import { DashboardSkeleton } from './dashboard/DashboardUI';
import JobiAssistant from './jobi/JobiAssistant';

const homes = { CANDIDATE: '/candidate', EMPLOYER: '/employer', ADMIN: '/admin' };

function useSession() {
  const [user,setUser]=useState(null), [loading,setLoading]=useState(!!localStorage.getItem('jc.access'));
  const reload=useCallback(async()=>{if(!localStorage.getItem('jc.access')){setUser(null);setLoading(false);return;}try{setUser(await api.get('/users/me'));}catch{setUser(null);}finally{setLoading(false);}},[]);
  useEffect(()=>{reload();const clear=()=>{setUser(null);setLoading(false)};window.addEventListener('jc:logout',clear);return()=>window.removeEventListener('jc:logout',clear)},[reload]);
  const logout=async()=>{const token=localStorage.getItem('jc.refresh');const revoke=token?api.post('/auth/logout',{refreshToken:token},{keepalive:true}).catch(()=>{}):Promise.resolve();clearTokens();setUser(null);window.dispatchEvent(new Event('jc:logout'));await revoke;};
  return {user,loading,reload,logout};
}

export default function App(){const session=useSession();return <><Routes>
  <Route path="/" element={<HomePage session={session}/>}/><Route path="/jobs" element={<JobsPage session={session}/>}/><Route path="/jobs/:id" element={<JobDetailPage session={session}/>}/>
  <Route path="/companies" element={<CompaniesPage session={session}/>}/><Route path="/companies/:id" element={<CompanyDetailPage session={session}/>}/><Route path="/categories" element={<CategoriesPage session={session}/>}/>
  <Route path="/verify-email" element={<Public session={session}><VerifyEmail/></Public>}/><Route path="/login" element={<PublicSiteLayout session={session} className="jr-shell jr-login"><AuthPage session={session}/></PublicSiteLayout>}/>
  <Route path="/register/candidate" element={<CandidateRegistration session={session}/>}/><Route path="/register/employer" element={<EmployerRegistration session={session}/>}/>
  <Route path="/candidate/*" element={<CandidatePortal session={session} renderPage={(path,title,onProfileUpdated)=><PortalPage key={'CANDIDATE/'+path} role="CANDIDATE" page={path} title={title} user={session.user} onProfileUpdated={onProfileUpdated} onAccountUpdated={session.reload}/>}/>}/><Route path="/employer/*" element={<EmployerPortal session={session} renderProfile={onProfileUpdated=><PortalPage role="EMPLOYER" page="profile" title="Hồ sơ cá nhân" user={session.user} onProfileUpdated={onProfileUpdated}/>}/>}/><Route path="/admin/*" element={<AdminPortal session={session}/>}/>
  <Route path="*" element={<main className="shell"><Empty title="Không tìm thấy trang"/><Link to="/">Về trang chủ</Link></main>}/>
</Routes><JobiAssistant session={session}/></>}

function Public({session,children}){return <PublicSiteLayout session={session} legacy>{children}</PublicSiteLayout>}


function AuthPage({session}){
  const [form,setForm]=useState({email:'',password:''}),[error,setError]=useState(''),[busy,setBusy]=useState(false);
  const nav=useNavigate();
  const submit=async e=>{
    e.preventDefault();setBusy(true);setError('');
    try{
      saveTokens(await api.post('/auth/login',{email:form.email,password:form.password}));
      await session.reload();const me=await api.get('/users/me');nav(homes[me.role]||'/');
    }catch(err){setError(msg(err))}finally{setBusy(false)}
  };
  return <main className="jc-container jr-auth-layout"><AuthMascot/>
    <form className="jr-card jr-login-card" onSubmit={submit} aria-labelledby="login-title" aria-busy={busy}><Link to="/" className="jc-brand jr-login-brand" aria-label="JobConnect — Về trang chủ"><span className="jc-brand-mark" aria-hidden="true">J<span/></span><span>Job<span>Connect</span></span></Link><h1 id="login-title">Đăng nhập</h1>
      <RegistrationField label="Email" type="email" required maxLength={320} autoComplete="username" value={form.email} onChange={e=>setForm({...form,email:e.target.value})}/><RegistrationField label="Mật khẩu" type="password" required autoComplete="current-password" value={form.password} onChange={e=>setForm({...form,password:e.target.value})}/>
      {error&&<div className="jr-error" role="alert">{error}</div>}<button disabled={busy} className="jc-button jc-button-primary jr-submit">{busy?'Đang xử lý…':'Đăng nhập'}</button>
      <div className="auth-switch">Bạn chưa có tài khoản? <Link to="/register/candidate">Đăng ký ngay</Link></div>
    </form>
  </main>;
}


const endpoint=(role,page)=>({
  CANDIDATE:{profile:'/candidates/me/profile',skills:'/candidates/me/skills',resumes:'/candidates/me/resumes',saved:'/candidates/me/saved-jobs',applications:'/candidates/me/applications',notifications:'/notifications',settings:'/users/me'},
  EMPLOYER:{profile:'/employers/me/profile',company:'/employers/me/company',jobs:'/employers/me/jobs?page=0&size=30',applications:'/employers/me/jobs?page=0&size=30',notifications:'/notifications'},
}[role]?.[page]);
function PortalPage({role,page,title,user,onProfileUpdated,onAccountUpdated}){const {notify}=useDashboard();const [pageIndex,setPageIndex]=useState(0);const [data,setData]=useState(null),[busy,setBusy]=useState(true),[error,setError]=useState('');const load=useCallback(async()=>{setBusy(true);setError('');try{let path=endpoint(role,page);if(path && ['jobs','users','companies','categories','skills','notifications','resumes','saved','applications'].includes(page) && !(role==='CANDIDATE'&&page==='skills')){path=path.replace(/([?&])page=\d+/,'$1page='+pageIndex);if(!path.includes('page='))path+=(path.includes('?')?'&':'?')+'page='+pageIndex+'&size=20';}setData(path?await api.get(path):null)}catch(e){setData(null);if(!(role==='EMPLOYER'&&page==='company'&&e.status===404))setError(msg(e))}finally{setBusy(false)}},[role,page,pageIndex]);useEffect(()=>{load()},[load]);const run=async (fn,{reload=true}={})=>{setError('');try{const result=await fn();notify(result?.pending?'Đã xóa bản ghi; file đang chờ dọn dẹp tự động.':'Đã cập nhật thành công.');if(reload)await load()}catch(e){setError(msg(e));notify(msg(e),'error')}};
  return <section>{role==='CANDIDATE'?<CandidatePageHeader page={page} title={title}/>:role==='EMPLOYER'?<EmployerPageHeader page={page} title={title}/>:<Heading eyebrow="JOBCONNECT" title={title}/>}{error&&<ErrorBox error={error} retry={load}/ >}{busy?<Loading/>:<>
    {role==='CANDIDATE'&&page==='profile'&&<ProfileForm data={data} onSave={payload=>run(async()=>{const result=await api.patch('/candidates/me/profile',payload);onProfileUpdated?.();return result})}/>}
    {role==='EMPLOYER'&&page==='profile'&&<ProfileForm data={data} employer onSave={payload=>run(async()=>{const result=await api.patch('/employers/me/profile',payload);onProfileUpdated?.();return result})}/>}
    {role==='CANDIDATE'&&page==='skills'&&<CandidateSkills data={data} run={run}/>}
    {role==='CANDIDATE'&&page==='resumes'&&<CandidateResumes data={data} run={run}/>}
    {role==='CANDIDATE'&&page==='applications'&&<CandidateApplications data={data} run={run}/>}
    {role==='CANDIDATE'&&page==='saved'&&<CandidateSavedJobs data={data} run={run}/>}
    {role==='CANDIDATE'&&page==='notifications'&&<CandidateNotifications data={data} run={run}/>}
    {page==='settings'&&<CandidateSettings data={data} run={run} onAccountUpdated={onAccountUpdated}/>}
  {data?.totalPages>1&&<Pager page={data.page} pages={data.totalPages} go={setPageIndex}/>}</>}</section>}

function ProfileForm({data,employer,onSave}){const [f,setF]=useState({});useEffect(()=>setF(data||{}),[data]);const fields=employer?['fullName','phone','jobTitle']:['fullName','phone','headline','location','bio'];return <form className="panel form-grid" onSubmit={e=>{e.preventDefault();onSave(Object.fromEntries(fields.map(k=>[k,f[k]??data?.[k]??''])));}}>{fields.map(k=><Field key={k} label={human(k)} value={f[k]??data?.[k]??''} onChange={v=>setF({...f,[k]:v})} multiline={k==='bio'}/>)}<button className="button primary">Lưu thay đổi</button></form>}

function Field({label,value,onChange,type='text',required=false,multiline=false,name}){return <label className="field"><span>{label}</span>{multiline?<textarea name={name} {...(onChange?{value:value??''}:{})} required={required||['Họ và tên','Tên công ty'].includes(label)} onChange={e=>onChange?.(e.target.value)}/>:<input name={name} type={type} {...(onChange?{value:value??''}:{})} required={required||['Họ và tên','Tên công ty'].includes(label)} onChange={e=>onChange?.(e.target.value)}/>}</label>}
function Heading({eyebrow,title,subtitle}){return <div className="heading"><div>{eyebrow&&<p className="eyebrow">{eyebrow}</p>}<h1>{title}</h1>{subtitle&&<p className="muted">{subtitle}</p>}</div></div>}
function Empty({title,text}){return <div className="empty"><span>○</span><h3>{title}</h3>{text&&<p>{text}</p>}</div>}
function Loading(){return <DashboardSkeleton/>}
function ErrorBox({error,retry}){return <div className="error-box"><b>Không thể hoàn tất yêu cầu</b><p>{error}</p>{retry&&<button className="button secondary" onClick={retry}>Thử lại</button>}</div>}
function Pager({page,pages,go}){return <div className="pager"><button className="button secondary" disabled={!page} onClick={()=>go(page-1)}>← Trước</button><span>{page+1} / {pages}</span><button className="button secondary" disabled={page+1>=pages} onClick={()=>go(page+1)}>Sau →</button></div>}
function human(k){return ({fullName:'Họ và tên',phone:'Số điện thoại',headline:'Tiêu đề hồ sơ',bio:'Giới thiệu',location:'Địa điểm',jobTitle:'Chức vụ',name:'Tên công ty',description:'Mô tả',website:'Website',industry:'Ngành nghề',size:'Quy mô',address:'Địa chỉ',logoUrl:'Logo URL',title:'Tiêu đề',categoryId:'Category ID',employmentType:'Loại hình',workplaceType:'Hình thức làm việc',salaryMin:'Lương tối thiểu',salaryMax:'Lương tối đa',currency:'Tiền tệ',expiresAt:'Hạn ứng tuyển'})[k]||k}
function msg(e){if(e instanceof ApiError){if(e.status===401)return 'Phiên đăng nhập không hợp lệ hoặc đã hết hạn. Hãy đăng nhập lại.';if(e.status===403)return 'Tài khoản không có quyền thực hiện thao tác này.';if(e.status===404)return 'Không tìm thấy tài nguyên yêu cầu.';if(e.status===409)return e.message||'Dữ liệu đang xung đột với trạng thái hiện tại.';if(e.status===503)return 'Dịch vụ chưa sẵn sàng. Hãy kiểm tra cấu hình Storage hoặc email phía Backend.';return e.message||`Lỗi máy chủ (${e.status}).`}return e.message||'Đã xảy ra lỗi.'}

function VerifyEmail(){const [params]=useSearchParams(),[message,setMessage]=useState(''),[error,setError]=useState('');return <main className="shell"><Heading title="Xác minh email"/>{error&&<ErrorBox error={error}/ >}{message?<div className="success-box">{message}</div>:<button className="button primary" onClick={async()=>{try{await api.post('/auth/email-verification/confirm',{token:params.get('token')});setMessage('Email đã được xác minh.')}catch(e){setError(msg(e))}}}>Xác nhận email</button>}</main>}

