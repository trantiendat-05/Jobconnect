import { useEffect, useRef, useState } from 'react';
import { Link, useNavigate, useParams } from 'react-router-dom';
import { api } from '../api';
import PublicSiteLayout from '../public/PublicSiteLayout';
import { publicWebsite, rows } from '../public/catalogData';
import { CompanyAvatar, HomeJob, salaryLabel } from '../home/HomePage';
import Icon from '../home/Icon';
import './job-detail.css';

const employmentNames={FULL_TIME:'Toàn thời gian',PART_TIME:'Bán thời gian',CONTRACT:'Hợp đồng'};
const workplaceNames={ONSITE:'Tại văn phòng',HYBRID:'Kết hợp',REMOTE:'Làm từ xa'};
const dateLabel=value=>value?new Date(value).toLocaleDateString('vi-VN'):'Chưa cập nhật';
const available=job=>job?.status==='OPEN'&&new Date(job.expiresAt).getTime()>Date.now();
const failureMessage=error=>({400:'Thông tin chưa hợp lệ. Vui lòng kiểm tra lại.',401:'Phiên đăng nhập đã hết hạn. Vui lòng đăng nhập lại.',403:'Bạn không có quyền thực hiện thao tác này.',404:'Tin tuyển dụng hoặc CV hiện không khả dụng.',409:'Chưa thể gửi đơn. Bạn có thể đã ứng tuyển hoặc công việc đã ngừng nhận đơn.'})[error.status]||'Chưa thể hoàn tất yêu cầu. Vui lòng thử lại.';

function useResource(path){
  const [state,setState]=useState({path,loading:!!path,data:null,error:null});
  const [revision,setRevision]=useState(0);
  useEffect(()=>{
    let active=true;
    setState({path,loading:!!path,data:null,error:null});
    if(path)api.get(path).then(data=>{if(active)setState({path,loading:false,data,error:null})}).catch(error=>{if(active)setState({path,loading:false,data:null,error})});
    return()=>{active=false};
  },[path,revision]);
  return {...(state.path===path?state:{loading:!!path,data:null,error:null}),retry:()=>setRevision(value=>value+1)};
}

export default function JobDetailPage({session}){
  const {id}=useParams();
  const navigate=useNavigate();
  const resource=useResource('/jobs/'+id);
  const job=resource.data;
  const company=useResource(job?'/companies/'+job.companyId:null);
  const skills=useResource(job?.skillIds?.length?'/skills':null);
  const related=useResource(job?'/jobs?'+new URLSearchParams({categoryId:job.categoryId,page:'0',size:'4',sort:'publishedAt,desc'}):null);
  const [account,setAccount]=useState({loading:false,application:null,saved:false,savedIds:[],historyError:false,savedError:false});
  const [accountRevision,setAccountRevision]=useState(0);
  const [saving,setSaving]=useState(false);
  const [toast,setToast]=useState('');
  const [dialogOpen,setDialogOpen]=useState(false);
  const [cv,setCv]=useState({loading:false,items:[],error:''});
  const [resumeId,setResumeId]=useState('');
  const [letter,setLetter]=useState('');
  const [applying,setApplying]=useState(false);
  const [applyError,setApplyError]=useState('');
  const [applyStatus,setApplyStatus]=useState(null);
  const [now,setNow]=useState(Date.now());
  const dialog=useRef(null);
  const submission=useRef(false);
  const candidate=session.user?.role==='CANDIDATE';
  const isOpen=job?.status==='OPEN'&&new Date(job.expiresAt).getTime()>now;
  const companyWebsite=publicWebsite(company.data?.website);

  useEffect(()=>{
    let active=true;
    setAccount({loading:candidate,application:null,saved:false,savedIds:[],historyError:false,savedError:false});
    setDialogOpen(false);setCv({loading:false,items:[],error:''});setResumeId('');setLetter('');setApplyError('');setApplyStatus(null);
    if(candidate)Promise.allSettled([api.get('/candidates/me/applications'),api.get('/candidates/me/saved-jobs')]).then(([applications,saved])=>{
      if(active)setAccount({loading:false,application:applications.status==='fulfilled'?rows(applications.value).find(item=>item.jobId===id)||null:null,saved:saved.status==='fulfilled'&&rows(saved.value).some(item=>item.jobId===id),savedIds:saved.status==='fulfilled'?rows(saved.value).map(item=>item.jobId):[],historyError:applications.status==='rejected',savedError:saved.status==='rejected'});
    });
    return()=>{active=false};
  },[id,candidate,session.user?.id,accountRevision]);
  useEffect(()=>{setNow(Date.now());const timer=setInterval(()=>setNow(Date.now()),30000);return()=>clearInterval(timer)},[id]);
  useEffect(()=>{if(!toast)return;const timer=setTimeout(()=>setToast(''),4500);return()=>clearTimeout(timer)},[toast]);
  useEffect(()=>{
    if(dialogOpen&&!dialog.current?.open)dialog.current?.showModal();
    if(!dialogOpen&&dialog.current?.open)dialog.current.close();
  },[dialogOpen]);
  useEffect(()=>{
    if(!dialogOpen||!candidate)return;
    let active=true;
    setCv({loading:true,items:[],error:''});setResumeId('');
    api.get('/candidates/me/resumes').then(data=>{if(active){const items=rows(data);setCv({loading:false,items,error:''});setResumeId(items.find(item=>item.defaultResume)?.id||'')}}).catch(error=>{if(active)setCv({loading:false,items:[],error:failureMessage(error)})});
    return()=>{active=false};
  },[dialogOpen,candidate,session.user?.id]);

  const save=async()=>{
    if(!session.user){navigate('/login');return}
    if(!candidate){setToast('Chức năng lưu việc làm dành cho tài khoản ứng viên.');return}
    if(saving||account.loading)return;
    setSaving(true);
    try{
      if(account.saved)await api.delete('/candidates/me/saved-jobs/'+id);else await api.put('/candidates/me/saved-jobs/'+id,{});
      setAccount(current=>({...current,saved:!current.saved}));setToast(account.saved?'Đã bỏ lưu việc làm.':'Đã lưu việc làm vào danh sách của bạn.');
    }catch(error){setToast(failureMessage(error))}finally{setSaving(false)}
  };
  const openApplication=()=>{
    if(!available(job)){setNow(Date.now());setToast('Công việc đã ngừng nhận đơn ứng tuyển.');return}
    if(!session.user){navigate('/login');return}
    if(!candidate||account.loading||account.application||account.historyError)return;
    setApplyError('');setApplyStatus(null);setDialogOpen(true);
  };
  const submit=async event=>{
    event.preventDefault();
    if(submission.current)return;
    if(!candidate){setApplyError('Bạn cần đăng nhập bằng tài khoản ứng viên.');return}
    if(!available(job)){setApplyError('Công việc đã ngừng nhận đơn ứng tuyển.');setNow(Date.now());return}
    if(!cv.items.some(item=>item.id===resumeId)){setApplyError('Hãy chọn một CV của bạn để ứng tuyển.');return}
    submission.current=true;setApplying(true);setApplyError('');setApplyStatus(null);
    try{
      const application=await api.post(`/jobs/${id}/applications`,{resumeId,coverLetter:letter.trim()||null});
      setAccount(current=>({...current,application}));setDialogOpen(false);setToast('Đã gửi đơn ứng tuyển thành công.');
    }catch(error){setApplyError(failureMessage(error));setApplyStatus(error.status)}finally{submission.current=false;setApplying(false)}
  };
  const closeApplication=()=>{if(!submission.current)setDialogOpen(false)};
  const saveButton=(mobile=false)=><button type="button" className={'jc-button jc-button-outline jd-save'+(account.saved?' is-saved':'')} aria-label={mobile?'Lưu việc làm trên thanh công cụ':undefined} aria-pressed={account.saved} onClick={save} disabled={session.loading||saving||(candidate&&(account.loading||account.savedError))}><Icon name="heart" size={19}/>{saving?'Đang lưu…':account.saved?'Đã lưu':'Lưu tin'}</button>;
  const applyButton=(mobile=false)=><button type="button" className="jc-button jc-button-primary jd-apply" onClick={openApplication} disabled={session.loading||!isOpen||(!!session.user&&!candidate)||(candidate&&(account.loading||account.historyError||!!account.application))} aria-label={mobile?'Ứng tuyển trên thanh công cụ':undefined}><Icon name={account.application?'check':'file'} size={19}/>{account.application?'Đã ứng tuyển':!isOpen?'Đã ngừng nhận đơn':account.loading?'Đang kiểm tra…':'Ứng tuyển ngay'}</button>;
  const selectedSkills=rows(skills.data).filter(skill=>job?.skillIds?.includes(skill.id));
  const relatedJobs=rows(related.data).filter(item=>item.id!==id).slice(0,3);

  return <PublicSiteLayout session={session} className={'jd-page'+(job?' jd-has-job':'')}><main>
    <div className="jc-container jd-breadcrumb"><nav className="jc-catalog-breadcrumb" aria-label="Đường dẫn"><Link to="/">Trang chủ</Link><Icon name="chevron" size={13}/><Link to="/jobs">Việc làm</Link>{job?.categoryName&&<><Icon name="chevron" size={13}/><Link to={'/jobs?'+new URLSearchParams({categoryId:job.categoryId})}>{job.categoryName}</Link></>}<Icon name="chevron" size={13}/><span aria-current="page">Chi tiết tuyển dụng</span></nav></div>
    {resource.loading?<div className="jc-container jd-loading" role="status" aria-label="Đang tải chi tiết việc làm"><div className="jd-loading-summary jc-skeleton"/><div className="jd-loading-content jc-skeleton"/></div>:resource.error?<div className="jc-container jd-unavailable"><Icon name="briefcase" size={38}/><h1>{[400,404].includes(resource.error.status)?'Tin tuyển dụng hiện không khả dụng':'Chưa tải được chi tiết việc làm'}</h1><p>{[400,404].includes(resource.error.status)?'Tin có thể đã đóng, hết hạn, bị ẩn hoặc đường dẫn chưa chính xác. Khám phá các cơ hội đang tuyển khác nhé.':'Vui lòng kiểm tra kết nối và thử lại.'}</p><div><Link className="jc-button jc-button-primary" to="/jobs">Khám phá việc làm<Icon name="arrow" size={17}/></Link>{![400,404].includes(resource.error.status)&&<button type="button" className="jc-button jc-button-outline" onClick={resource.retry}>Thử lại</button>}</div></div>:job&&<>
      <div className="jc-container"><section className="jd-summary" aria-labelledby="jd-title"><div className="jd-summary-top"><CompanyAvatar company={company.data} name={job.companyName} size="large"/><div><div className="jd-eyebrow"><span className={isOpen?'jd-status':'jd-status jd-status-closed'}><span/>{isOpen?'Đang tuyển dụng':'Đã ngừng nhận đơn'}</span>{job.categoryName&&<Link to={'/jobs?'+new URLSearchParams({categoryId:job.categoryId})}>{job.categoryName}</Link>}</div><h1 id="jd-title">{job.title}</h1><Link to={`/companies/${job.companyId}`} className="jd-company-name">{job.companyName}<Icon name="chevron" size={14}/></Link></div></div>
        <div className="jd-primary-facts"><Fact icon="money" label="Mức lương" value={salaryLabel(job)}/><Fact icon="pin" label="Địa điểm làm việc" value={job.location||'Chưa cập nhật'}/><Fact icon="briefcase" label="Loại công việc" value={employmentNames[job.employmentType]||job.employmentType}/></div>
        <div className="jd-action-row"><div className="jd-deadline"><Icon name="clock" size={16}/><span>Hạn ứng tuyển: <strong>{dateLabel(job.expiresAt)}</strong></span></div><div className="jd-action-buttons">{saveButton()}{applyButton()}</div></div>
        {!session.user&&!session.loading&&<p className="jd-account-note">Đăng nhập tài khoản ứng viên để gửi CV và theo dõi kết quả ứng tuyển.</p>}
        {session.user&&!candidate&&<p className="jd-account-note">Ứng tuyển dành cho tài khoản ứng viên. Bạn đang đăng nhập bằng tài khoản {session.user.role==='EMPLOYER'?'Nhà tuyển dụng':'Quản trị viên'}.</p>}
        {candidate&&(account.historyError||account.savedError)&&<div className="jd-inline-notice" role="alert"><span>Chưa tải được {account.historyError?'lịch sử ứng tuyển':'việc làm đã lưu'} của bạn.</span><button type="button" onClick={()=>setAccountRevision(value=>value+1)}>Thử lại</button></div>}
        {candidate&&account.application&&<div className="jd-application-success" role="status"><Icon name="check" size={20}/><div><strong>Bạn đã gửi đơn cho vị trí này</strong><p>Theo dõi trạng thái và kết quả trong mục ứng tuyển của bạn.</p></div><Link to={`/candidate/applications/${account.application.id}`}>Xem đơn ứng tuyển<Icon name="arrow" size={15}/></Link></div>}
      </section></div>

      <div className="jc-container jd-layout"><article className="jd-content"><nav className="jd-section-nav" aria-label="Nội dung tin tuyển dụng"><a href="#jd-description">Mô tả công việc</a>{job.requirements&&<a href="#jd-requirements">Yêu cầu</a>}{job.benefits&&<a href="#jd-benefits">Quyền lợi</a>}</nav><div className="jd-content-body"><TextSection id="jd-description" icon="file" title="Mô tả công việc" text={job.description}/>{job.requirements&&<TextSection id="jd-requirements" icon="check" title="Yêu cầu ứng viên" text={job.requirements}/>} {job.benefits&&<TextSection id="jd-benefits" icon="sparkle" title="Quyền lợi" text={job.benefits}/>}
        {!!job.skillIds?.length&&<section className="jd-text-section" aria-labelledby="jd-skills-title"><h2 id="jd-skills-title"><Icon name="code" size={22}/>Kỹ năng chuyên môn</h2>{skills.loading?<p className="jd-detail-muted">Đang tải kỹ năng…</p>:skills.error?<div className="jd-inline-notice"><span>Chưa tải được kỹ năng của vị trí.</span><button type="button" onClick={skills.retry}>Thử lại</button></div>:selectedSkills.length?<div className="jd-skill-tags">{selectedSkills.map(skill=><Link key={skill.id} to={'/jobs?'+new URLSearchParams({skillIds:skill.id})}>{skill.name}<Icon name="arrow" size={13}/></Link>)}</div>:<p className="jd-detail-muted">Thông tin kỹ năng hiện chưa khả dụng.</p>}</section>}
        <section className="jd-text-section jd-workplace"><h2><Icon name="pin" size={22}/>Địa điểm & hình thức làm việc</h2><p>{job.location||'Doanh nghiệp chưa cập nhật địa điểm.'}</p><span><Icon name="building" size={16}/>{workplaceNames[job.workplaceType]||job.workplaceType}</span></section>
        <div className="jd-content-cta"><div><h2>Cơ hội tiếp theo bắt đầu từ bạn</h2><p>Chọn CV phù hợp để giới thiệu năng lực của mình.</p></div>{applyButton()}</div>
      </div></article>

      <aside className="jd-sidebar"><section className="jd-company-panel"><h2>Nhà tuyển dụng</h2><div className="jd-side-company"><CompanyAvatar company={company.data} name={job.companyName} size="large"/><Link to={`/companies/${job.companyId}`}>{job.companyName}</Link></div>{company.loading?<p className="jd-detail-muted">Đang tải thông tin công ty…</p>:company.error?<div className="jd-inline-notice"><span>Chưa tải được thông tin công ty.</span><button type="button" onClick={company.retry}>Thử lại</button></div>:company.data&&<dl><Detail label="Lĩnh vực" icon="building" value={company.data.industry}/><Detail label="Quy mô" icon="users" value={company.data.size}/><Detail label="Địa chỉ công ty" icon="pin" value={company.data.address}/>{companyWebsite&&<div><dt><Icon name="globe" size={16}/>Website</dt><dd><a href={companyWebsite} target="_blank" rel="noopener noreferrer">{new URL(companyWebsite).hostname}<Icon name="arrow" size={13}/></a></dd></div>}</dl>}<Link className="jd-company-link" to={`/companies/${job.companyId}`}>Xem trang công ty<Icon name="arrow" size={16}/></Link></section>
        <section className="jd-general-panel"><h2>Thông tin chung</h2><dl><Detail label="Ngày đăng" icon="clock" value={dateLabel(job.publishedAt)}/><Detail label="Ngành nghề" icon="briefcase" value={job.categoryName}/><Detail label="Loại công việc" icon="file" value={employmentNames[job.employmentType]||job.employmentType}/><Detail label="Hình thức làm việc" icon="building" value={workplaceNames[job.workplaceType]||job.workplaceType}/></dl></section>
      </aside></div>

      {!related.loading&&!related.error&&relatedJobs.length>0&&<section className="jc-container jd-related" aria-labelledby="jd-related-title"><div><div><h2 id="jd-related-title">Cơ hội cùng ngành nghề</h2><p>Tiếp tục khám phá những vị trí phù hợp với bạn.</p></div><Link to={'/jobs?'+new URLSearchParams({categoryId:job.categoryId})}>Xem tất cả<Icon name="arrow" size={16}/></Link></div><div className="jd-related-grid">{relatedJobs.map(item=><HomeJob key={item.id} job={item} session={session} initiallySaved={account.savedIds.includes(item.id)} notify={setToast}/>)}</div></section>}
      {!dialogOpen&&<div className="jd-mobile-actions"><div className="jd-mobile-salary">{salaryLabel(job)}</div><div>{saveButton(true)}{applyButton(true)}</div></div>}
    </>}
    </main>

    <dialog ref={dialog} className="jd-apply-dialog" aria-labelledby="jd-apply-title" onCancel={event=>{if(submission.current)event.preventDefault();else setDialogOpen(false)}} onClose={()=>setDialogOpen(false)}><button type="button" className="jd-dialog-close" onClick={closeApplication} disabled={applying} aria-label="Đóng ứng tuyển"><Icon name="close" size={21}/></button><p className="jc-kicker">BƯỚC TIẾP THEO CỦA BẠN</p><h2 id="jd-apply-title">Ứng tuyển công việc</h2><p className="jd-dialog-job">{job?.title}</p><p className="jd-dialog-company">{job?.companyName}</p>
      {cv.loading?<div className="jd-dialog-feedback" role="status">Đang tải danh sách CV của bạn…</div>:cv.error?<div className="jd-dialog-feedback" role="alert"><p>{cv.error}</p><Link to="/candidate/resumes" onClick={closeApplication}>Kiểm tra CV của bạn<Icon name="arrow" size={15}/></Link></div>:!cv.items.length?<div className="jd-dialog-feedback"><Icon name="file" size={30}/><h3>Bạn chưa có CV</h3><p>Tải CV của bạn lên trước khi ứng tuyển vị trí này.</p><Link className="jc-button jc-button-primary" to="/candidate/resumes" onClick={closeApplication}>Tải CV lên<Icon name="arrow" size={16}/></Link></div>:<form onSubmit={submit}><label className="jd-form-label"><span>CV ứng tuyển <b>*</b></span><select required value={resumeId} disabled={applying} onChange={event=>{setResumeId(event.target.value);setApplyError('')}}><option value="">Chọn CV của bạn</option>{cv.items.map(item=><option key={item.id} value={item.id}>{item.title}{item.defaultResume?' · Mặc định':''}</option>)}</select></label>{resumeId&&<p className="jd-selected-file"><Icon name="file" size={15}/>{cv.items.find(item=>item.id===resumeId)?.originalFilename}</p>}<label className="jd-form-label"><span>Thư giới thiệu <small>Không bắt buộc</small></span><textarea rows={5} maxLength={20000} placeholder="Chia sẻ ngắn gọn lý do bạn phù hợp với vị trí này…" value={letter} disabled={applying} onChange={event=>setLetter(event.target.value)}/></label><p className="jd-letter-count">{letter.length.toLocaleString('vi-VN')} / 20.000 ký tự</p>{applyError&&<div className="jd-submit-error" role="alert"><p>{applyError}</p>{applyStatus===401&&<Link to="/login" onClick={closeApplication}>Đăng nhập lại</Link>}{applyStatus===409&&<Link to="/candidate/applications" onClick={closeApplication}>Kiểm tra đơn ứng tuyển của bạn</Link>}</div>}<p className="jd-privacy-note"><Icon name="check" size={15}/>CV được gửi cho nhà tuyển dụng của vị trí bạn đang ứng tuyển.</p><div className="jd-dialog-actions"><button type="button" className="jc-button jc-button-outline" disabled={applying} onClick={closeApplication}>Hủy</button><button type="submit" className="jc-button jc-button-primary" disabled={applying||!resumeId||!isOpen}>{applying?'Đang gửi đơn…':'Gửi đơn ứng tuyển'}<Icon name="arrow" size={17}/></button></div></form>}
    </dialog>
    {toast&&<div className="jc-toast" role="status"><Icon name="check" size={18}/><span>{toast}</span><button type="button" onClick={()=>setToast('')} aria-label="Đóng thông báo"><Icon name="close" size={16}/></button></div>}
  </PublicSiteLayout>;
}

function Fact({icon,label,value}){return <div className="jd-fact"><span><Icon name={icon} size={22}/></span><div><p>{label}</p><strong>{value}</strong></div></div>}
function TextSection({id,icon,title,text}){return <section className="jd-text-section" id={id} aria-labelledby={id+'-title'}><h2 id={id+'-title'}><Icon name={icon} size={22}/>{title}</h2><p className="jd-prose">{text}</p></section>}
function Detail({label,icon,value}){if(!value)return null;return <div><dt><Icon name={icon} size={16}/>{label}</dt><dd>{value}</dd></div>}
