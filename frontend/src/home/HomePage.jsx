import { useEffect, useMemo, useRef, useState } from 'react';
import { Link, NavLink, useLocation, useNavigate } from 'react-router-dom';
import { api } from '../api';
import Icon from './Icon';
import SearchSelect from '../components/SearchSelect';
import './home.css';

const roleHome={CANDIDATE:'/candidate',EMPLOYER:'/employer',ADMIN:'/admin'};
export const cities=['Hà Nội','TP.HCM','Đà Nẵng','Nha Trang','Hải Phòng','Cần Thơ','Huế','Bình Dương','Đồng Nai','Quy Nhơn'];
const keywords=['Java','Marketing','Kế toán','Kinh doanh','Fresher','Intern'];
const queryLink=values=>{const params=new URLSearchParams(Object.entries(values).filter(([,value])=>value));return '/jobs'+(params.size?'?'+params:'')};
const rows=data=>Array.isArray(data)?data:data?.content||[];

export function useData(path){
  const [state,setState]=useState({data:null,loading:!!path,error:''});
  const [revision,setRevision]=useState(0);
  useEffect(()=>{if(!path)return;let active=true;setState({data:null,loading:true,error:''});api.get(path).then(data=>{if(active)setState({data,loading:false,error:''})}).catch(error=>{if(active)setState({data:null,loading:false,error:error.status===401?'Phiên đăng nhập đã hết hạn. Vui lòng đăng nhập lại.':'Chưa thể tải dữ liệu. Vui lòng thử lại sau.'})});return()=>{active=false}},[path,revision]);
  return {...state,retry:()=>setRevision(v=>v+1)};
}

export default function HomePage({session}){
  const navigate=useNavigate();
  const inventory=useData('/jobs?page=0&size=100&sort=publishedAt,desc');
  const categories=useData('/categories');
  const companies=useData('/companies?page=0&size=24&sort=name,asc');
  const savedJobs=useData(session.user?.role==='CANDIDATE'?'/candidates/me/saved-jobs':null);
  const savedIds=useMemo(()=>new Set(session.user?.role==='CANDIDATE'?rows(savedJobs.data).map(saved=>saved.jobId):[]),[session.user?.role,savedJobs.data]);
  const [city,setCity]=useState('');
  const cityJobs=useData(city?'/jobs?'+new URLSearchParams({page:'0',size:'9',sort:'publishedAt,desc',location:city}):null);
  const latest=city?cityJobs:inventory;
  const [toast,setToast]=useState('');
  const help=useRef(null);
  const complete=inventory.data&&rows(inventory.data).length===inventory.data.totalElements;
  const totals=useMemo(()=>{
    if(!complete)return null;
    const category={},company={};
    for(const job of rows(inventory.data)){category[job.categoryId]=(category[job.categoryId]||0)+1;company[job.companyId]=(company[job.companyId]||0)+1;}
    return {category,company};
  },[inventory.data,complete]);
  const companyMap=useMemo(()=>new Map(rows(companies.data).map(company=>[company.id,company])),[companies.data]);
  useEffect(()=>{if(!toast)return;const id=setTimeout(()=>setToast(''),4500);return()=>clearTimeout(id)},[toast]);
  const employerLink=session.user?.role==='EMPLOYER'?'/employer/jobs':'/register/employer';
  return <div className="jc-home" id="jc-top">
    <HomeHeader session={session} employerLink={employerLink}/>
    <main>
      <div className="jc-intro-strip"><div className="jc-container"><span><Icon name="sparkle" size={16}/> Công việc phù hợp. Sự nghiệp vững bước.</span><Link to="/jobs">Khám phá cơ hội hôm nay <Icon name="arrow" size={15}/></Link></div></div>
      <section className="jc-search-zone" id="jc-search-zone" aria-labelledby="jc-hero-title">
        <div className="jc-container">
          <div className="jc-hero-banner">
            <div className="jc-hero-copy"><p className="jc-kicker">KẾT NỐI NĂNG LỰC, MỞ LỐI TƯƠNG LAI</p><h1 id="jc-hero-title">Công việc mới,<br/><span>khởi đầu xứng tầm.</span></h1><p>Tìm nơi bạn được là chính mình<br className="jc-desktop-break"/> và phát huy những điều tốt nhất.</p><div className="jc-hero-note"><Icon name="check" size={15}/> Cơ hội cho mọi bước tiến trong sự nghiệp</div></div>
            <img className="jc-hero-photo" src="/images/office-professional.webp" alt="Nữ nhân viên châu Á làm việc với laptop trong văn phòng sáng tự nhiên" width="1400" height="933" fetchPriority="high"/>
            <div className="jc-photo-caption"><span className="jc-caption-icon"><Icon name="briefcase" size={21}/></span><div><b>Bước tiếp theo của bạn</b><span>bắt đầu từ một cơ hội phù hợp.</span></div></div>
          </div>
          <form className="jc-search-form" onSubmit={event=>{event.preventDefault();const data=new FormData(event.currentTarget);navigate(queryLink({q:String(data.get('q')||'').trim(),location:data.get('location'),categoryId:data.get('categoryId')}))}}>
            <label className="jc-search-keyword"><Icon name="search"/><span className="jc-sr-only">Từ khóa tìm việc</span><input name="q" maxLength={200} placeholder="Vị trí tuyển dụng, từ khóa công việc…"/></label>
            <SearchSelect name="location" label="Địa điểm tìm việc" icon="pin" placeholder="Tất cả địa điểm" options={cities.map(city=>({value:city,label:city}))}/>
            <SearchSelect name="categoryId" fallbackLabel="Ngành nghề đã chọn" label="Ngành nghề tìm việc" icon="briefcase" placeholder="Tất cả ngành nghề" options={rows(categories.data).map(category=>({value:category.id,label:category.name}))} disabled={categories.loading}/>
            <button className="jc-button jc-button-primary" type="submit"><Icon name="search" size={18}/> Tìm việc ngay</button>
          </form>
          <div className="jc-keywords"><span>Tìm kiếm phổ biến:</span>{keywords.map(q=><Link key={q} to={queryLink({q})}>{q}<Icon name="arrow" size={12}/></Link>)}</div>
        </div>
      </section>

      <section className="jc-container jc-section" id="jc-latest" aria-labelledby="jc-latest-title">
        <div className="jc-section-heading"><div><div className="jc-title-line"><span className="jc-heading-symbol"><Icon name="briefcase"/></span><h2 id="jc-latest-title">Việc làm mới nhất</h2><span className="jc-small-label">CƠ HỘI MỚI</span></div><p>Những vị trí đang mở tuyển, sẵn sàng cho bước tiến của bạn.</p></div><Link className="jc-view-link" to="/jobs">Tất cả việc làm <Icon name="arrow" size={17}/></Link></div>
        <div className="jc-job-toolbar"><div className="jc-city-tabs" role="group" aria-label="Lọc việc làm theo địa điểm">{['','Hà Nội','TP.HCM','Đà Nẵng','Nha Trang'].map(value=><button key={value} type="button" className={city===value?'is-active':''} aria-pressed={city===value} onClick={()=>setCity(value)}>{value||'Tất cả địa điểm'}</button>)}</div>{!latest.loading&&latest.data&&<span className="jc-result-count"><b>{latest.data.totalElements}</b> việc làm đang tuyển</span>}</div>
        {latest.error?<Feedback error={latest.error} retry={latest.retry}/>:latest.loading?<JobSkeleton/>:rows(latest.data).length?<div className="jc-jobs-grid">{rows(latest.data).slice(0,9).map(job=><HomeJob key={job.id} job={job} company={companyMap.get(job.companyId)} session={session} initiallySaved={savedIds.has(job.id)} notify={setToast}/>)}</div>:<Feedback title="Chưa có việc làm phù hợp" text="Bạn thử chọn địa điểm khác hoặc tìm kiếm thêm ngành nghề nhé."/>}
        <div className="jc-section-bottom"><Link className="jc-button jc-button-outline" to={queryLink({location:city})}>Xem thêm việc làm <Icon name="arrow" size={17}/></Link></div>
      </section>

      <section className="jc-careers-band" id="jc-careers" aria-labelledby="jc-careers-title"><div className="jc-container jc-section"><div className="jc-section-heading"><div><div className="jc-title-line"><span className="jc-heading-symbol"><Icon name="globe"/></span><h2 id="jc-careers-title">Khám phá theo ngành nghề</h2></div><p>Mỗi thế mạnh đều có một cơ hội dành riêng.</p></div><a className="jc-view-link" href="#jc-search-zone" onClick={event=>{event.preventDefault();document.querySelector('.jc-search-form input')?.focus();document.querySelector('.jc-search-zone')?.scrollIntoView({behavior:'smooth'})}}>Tìm ngành của bạn <Icon name="arrow" size={17}/></a></div>
        {categories.error?<Feedback error={categories.error} retry={categories.retry}/>:categories.loading?<div className="jc-categories-grid" aria-label="Đang tải ngành nghề">{Array.from({length:8},(_,i)=><div className="jc-category-card jc-skeleton" key={i}/>)}</div>:rows(categories.data).length?<div className="jc-categories-grid">{rows(categories.data).map(category=><Link className="jc-category-card" to={queryLink({categoryId:category.id})} key={category.id}><span className="jc-category-icon"><Icon name={categoryIcon(category.name)} size={25}/></span><div><h3>{category.name}</h3><p>{totals?`${totals.category[category.id]||0} việc làm đang tuyển`:'Khám phá cơ hội việc làm'}</p></div><Icon className="jc-category-arrow" name="chevron" size={17}/></Link>)}</div>:<Feedback title="Chưa có ngành nghề"/>}
      </div></section>

      <section className="jc-container jc-section" aria-labelledby="jc-companies-title"><div className="jc-section-heading"><div><div className="jc-title-line"><span className="jc-heading-symbol"><Icon name="building"/></span><h2 id="jc-companies-title">Nhà tuyển dụng đang tuyển</h2></div><p>Khám phá đội ngũ và môi trường làm việc tiếp theo của bạn.</p></div><Link className="jc-view-link" to="/companies">Khám phá công ty <Icon name="arrow" size={17}/></Link></div>
        <HiringCompanies companies={companies} inventory={inventory} totals={totals}/>
      </section>

      <section className="jc-container jc-promo-grid" aria-label="Đồng hành cùng ứng viên và nhà tuyển dụng">
        <article className="jc-promo jc-promo-candidate"><img src="/images/candidate-career.webp" alt="Ứng viên châu Á chuẩn bị công việc trên laptop" loading="lazy" width="900" height="601"/><div><p className="jc-kicker">DÀNH CHO ỨNG VIÊN</p><h2>Sẵn sàng cho<br/>cơ hội tiếp theo?</h2><p>Hoàn thiện hồ sơ. Chọn công việc phù hợp.<br/>Để năng lực của bạn được nhìn thấy.</p><Link className="jc-button jc-button-primary" to={session.user?.role==='CANDIDATE'?'/candidate/profile':session.user?'/jobs':'/register/candidate'}>{session.user?.role==='CANDIDATE'?'Hoàn thiện hồ sơ':'Khám phá cơ hội'}<Icon name="arrow" size={17}/></Link></div></article>
        <article className="jc-promo jc-promo-employer"><img src="/images/employer-team.webp" alt="Nhóm nhân viên châu Á cùng thảo luận trong văn phòng" loading="lazy" width="1000" height="667"/><div><p className="jc-kicker">DÀNH CHO NHÀ TUYỂN DỤNG</p><h2>Đúng nhân tài.<br/>Cùng tiến xa.</h2><p>Giới thiệu doanh nghiệp và kết nối<br/>với những ứng viên phù hợp.</p><Link className="jc-button jc-button-white" to={employerLink}>Đăng tin tuyển dụng <Icon name="arrow" size={17}/></Link></div></article>
      </section>

      <section className="jc-container jc-quick-links"><div><Icon name="pin" size={21}/><h2>Tìm việc gần bạn</h2></div><div>{cities.slice(0,8).map(location=><Link key={location} to={queryLink({location})}>{location}<Icon name="chevron" size={13}/></Link>)}</div></section>
    </main>
    <HomeFooter session={session} employerLink={employerLink} openHelp={()=>help.current?.showModal()}/>
    <HomeHelp dialogRef={help}/>
    {toast&&<div className="jc-toast" role="status"><Icon name="check" size={18}/><span>{toast}</span><button type="button" onClick={()=>setToast('')} aria-label="Đóng thông báo"><Icon name="close" size={16}/></button></div>}
  </div>
}

function JobNavigation({onNavigate}){
  const [open,setOpen]=useState(false);
  const root=useRef(null),toggle=useRef(null);
  const location=useLocation();
  useEffect(()=>setOpen(false),[location.pathname,location.search]);
  useEffect(()=>{
    if(!open)return;
    const dismiss=event=>{if(!root.current?.contains(event.target))setOpen(false)};
    document.addEventListener('pointerdown',dismiss);
    return()=>document.removeEventListener('pointerdown',dismiss);
  },[open]);
  const focusLink=last=>requestAnimationFrame(()=>{
    const links=root.current?.querySelectorAll('.jc-jobs-nav-links a');
    (last?links?.[links.length-1]:links?.[0])?.focus();
  });
  return <div ref={root} className="jc-jobs-nav"
    onBlur={event=>{if(!event.currentTarget.contains(event.relatedTarget))setOpen(false)}}
    onKeyDown={event=>{if(event.key==='Escape'&&open){event.preventDefault();event.stopPropagation();setOpen(false);toggle.current?.focus()}}}>
    <button ref={toggle} type="button" className={'jc-jobs-nav-toggle'+(location.pathname.startsWith('/jobs')?' is-active':'')}
      aria-expanded={open} aria-controls="jc-jobs-nav-links" onClick={()=>setOpen(value=>!value)}
      onKeyDown={event=>{if(event.key==='ArrowDown'||event.key==='ArrowUp'){event.preventDefault();setOpen(true);focusLink(event.key==='ArrowUp')}}}>
      Việc làm <Icon name="down" size={13}/>
    </button>
    {open&&<div className="jc-jobs-nav-links" id="jc-jobs-nav-links">
      <Link to="/jobs" onClick={()=>{setOpen(false);onNavigate()}}><Icon name="briefcase" size={18}/>Tất cả việc làm</Link>
      <Link to="/jobs?sort=publishedAt,desc" onClick={()=>{setOpen(false);onNavigate()}}><Icon name="clock" size={18}/>Việc làm mới nhất</Link>
    </div>}
  </div>;
}

export function HomeHeader({session,employerLink}){

  const [mobile,setMobile]=useState(false),[account,setAccount]=useState(false);
  const area=useRef(null);
  useEffect(()=>{const close=event=>{if(event.type==='keydown'){if(event.key==='Escape'){setAccount(false);setMobile(false)}}else if(area.current&&!area.current.contains(event.target))setAccount(false)};document.addEventListener('pointerdown',close);document.addEventListener('keydown',close);return()=>{document.removeEventListener('pointerdown',close);document.removeEventListener('keydown',close)}},[]);
  return <header className="jc-site-header"><div className="jc-container jc-header-inner"><Link to="/" className="jc-brand" aria-label="JobConnect — Trang chủ"><span className="jc-brand-mark">J<span/></span><span>job<span>connect</span><small>KẾT NỐI CƠ HỘI NGHỀ NGHIỆP</small></span></Link><nav className={'jc-main-nav'+(mobile?' is-open':'')} aria-label="Điều hướng chính" id="jc-main-nav"><JobNavigation onNavigate={()=>setMobile(false)}/><NavLink to="/companies" onClick={()=>setMobile(false)}>Công ty</NavLink><NavLink to="/categories" onClick={()=>setMobile(false)}>Ngành nghề</NavLink><Link className="jc-mobile-employer" to={employerLink} onClick={()=>setMobile(false)}>Dành cho doanh nghiệp <Icon name="arrow" size={16}/></Link></nav><div className="jc-header-actions">{session.loading?<span className="jc-session-loading" aria-label="Đang tải tài khoản"/>:session.user?<div className="jc-account" ref={area}><button type="button" className="jc-account-toggle" aria-expanded={account} aria-controls="jc-account-menu" onClick={()=>setAccount(v=>!v)}><span className="jc-account-avatar"><Icon name="user" size={17}/></span><span className="jc-account-text">Tài khoản của tôi</span><Icon name="down" size={14}/></button>{account&&<div className="jc-account-menu" id="jc-account-menu"><p>{session.user.email}</p><Link to={roleHome[session.user.role]||'/'}><Icon name="briefcase" size={17}/> Khu vực của tôi</Link>{session.user.role==='CANDIDATE'&&<><Link to="/candidate/saved"><Icon name="heart" size={17}/> Việc làm đã lưu</Link><Link to="/candidate/resumes"><Icon name="file" size={17}/> CV của tôi</Link></>}<button type="button" className="logout-button" onClick={async()=>{setAccount(false);await session.logout()}}><Icon name="logout" size={17}/> Đăng xuất</button></div>}</div>:<div className="jc-auth-links"><Link to="/login">Đăng nhập</Link><Link className="jc-register" to="/register/candidate">Đăng ký</Link></div>}<span className="jc-header-divider"/><Link className="jc-employer-link" to={employerLink}><Icon name="building" size={19}/><span>DÀNH CHO DOANH NGHIỆP<b>Nhà tuyển dụng</b></span><Icon name="chevron" size={15}/></Link><button className="jc-mobile-toggle" type="button" onClick={()=>setMobile(v=>!v)} aria-expanded={mobile} aria-controls="jc-main-nav" aria-label={mobile?'Đóng menu':'Mở menu'}><Icon name={mobile?'close':'menu'}/></button></div></div></header>
}

export function CompanyAvatar({company,name,size='normal'}){
  const [failed,setFailed]=useState(false);
  const title=name||company?.name||'';
  const words=title.replace(/^công ty\s+(tnhh\s+|cổ phần\s+)?/i,'').split(/\s+/).filter(Boolean);
  const initials=words.slice(0,2).map(word=>word[0]).join('').toUpperCase();
  const tone=Array.from(title).reduce((sum,c)=>sum+c.charCodeAt(0),0)%6;
  return <span className={`jc-company-avatar jc-avatar-${size} jc-avatar-tone-${tone}`} aria-label={`Đại diện ${title}`}>{company?.logoUrl&&!failed?<img src={company.logoUrl} alt={`Logo ${title}`} loading="lazy" onError={()=>setFailed(true)}/>:<span>{initials||<Icon name="building"/>}</span>}</span>
}

export function HomeJob({job,company,session,initiallySaved,notify,showPublished=false}){
  const navigate=useNavigate();
  const [saved,setSaved]=useState(initiallySaved),[busy,setBusy]=useState(false);
  useEffect(()=>setSaved(initiallySaved),[initiallySaved,session.user?.id]);
  const expiry=new Date(job.expiresAt);
  const days=Math.max(0,Math.ceil((expiry.getTime()-Date.now())/86400000));
  const salary=salaryLabel(job);
  const save=async()=>{if(!session.user){notify('Đăng nhập tài khoản ứng viên để lưu công việc bạn quan tâm.');navigate('/login');return}if(session.user.role!=='CANDIDATE'){notify('Chức năng lưu việc làm dành cho tài khoản ứng viên.');return}setBusy(true);try{if(saved){await api.delete(`/candidates/me/saved-jobs/${job.id}`);setSaved(false);notify('Đã bỏ lưu việc làm.')}else{await api.put(`/candidates/me/saved-jobs/${job.id}`,{});setSaved(true);notify('Đã lưu việc làm vào danh sách của bạn.')}}catch(error){notify(error.status===401?'Phiên đăng nhập đã hết hạn. Vui lòng đăng nhập lại.':'Chưa lưu được việc làm. Vui lòng thử lại.')}finally{setBusy(false)}};
  return <article className="jc-job-card"><Link className="jc-job-card-hitarea" to={`/jobs/${job.id}`} tabIndex={-1} aria-hidden="true"/><div className="jc-job-card-top"><CompanyAvatar company={company} name={job.companyName}/><div className="jc-job-card-names"><h3><Link className="jc-job-card-title-link" to={`/jobs/${job.id}`} title={job.title}>{job.title}</Link></h3><span className="jc-job-company" title={job.companyName}>{job.companyName}</span></div><button type="button" className={'jc-save-job'+(saved?' is-saved':'')} onClick={save} disabled={busy||session.loading} aria-label={(saved?'Bỏ lưu':'Lưu')+' việc làm '+job.title} aria-pressed={saved}><Icon name="heart" size={19}/></button></div><div className="jc-job-salary"><Icon name="money" size={17}/>{salary}</div><div className="jc-job-card-meta"><span><Icon name="pin" size={14}/>{job.location||'Xem địa điểm trong tin'}</span><span className="jc-job-workplace">{({REMOTE:'Làm từ xa',HYBRID:'Kết hợp',ONSITE:'Tại văn phòng'})[job.workplaceType]||job.workplaceType}</span></div><div className="jc-job-card-foot"><span>{({FULL_TIME:'Toàn thời gian',PART_TIME:'Bán thời gian',CONTRACT:'Hợp đồng'})[job.employmentType]||job.employmentType}{showPublished&&job.publishedAt&&<time className="jc-job-published" dateTime={job.publishedAt}>Đăng {new Date(job.publishedAt).toLocaleDateString('vi-VN')}</time>}</span><time dateTime={job.expiresAt} title={'Hạn ứng tuyển: '+expiry.toLocaleDateString('vi-VN')}><Icon name="clock" size={13}/>{days===0?'Hết hạn hôm nay':`Còn ${days} ngày`}</time></div></article>
}

function CompanyMarquee({companies,counts}){
  const track=useRef(null),animation=useRef(null);
  const moving=companies.length>=6;
  useEffect(()=>{
    if(!moving||!track.current)return;
    const motion=track.current.animate(
      [{transform:'translateX(0)'},{transform:'translateX(-50%)'}],
      {duration:companies.length*5000,iterations:Infinity,easing:'linear'}
    );
    animation.current=motion;
    return()=>{motion.cancel();animation.current=null};
  },[moving,companies.length]);
  const card=(company,copy)=><Link className="jc-company-card" key={company.id} to={`/companies/${company.id}`} tabIndex={copy?-1:undefined}>
    <CompanyAvatar company={company} size="large"/><h3>{company.name}</h3><p>{company.industry||'Khám phá doanh nghiệp'}</p>
    <span className="jc-company-openings"><span>{counts[company.id]} việc làm đang tuyển</span><Icon name="arrow" size={16}/></span>
  </Link>;
  if(!moving)return <div className="jc-companies-grid">{companies.map(company=>card(company,false))}</div>;
  return <div className="jc-company-marquee" aria-label="Nhà tuyển dụng đang tuyển">
    <div className="jc-company-marquee-window" onFocusCapture={event=>{
      const target=event.target;
      if(!target.matches(':focus-visible'))return;
      if(animation.current){animation.current.pause();animation.current.currentTime=0}
      requestAnimationFrame(()=>target.isConnected&&target.scrollIntoView({block:'nearest',inline:'nearest'}));
    }} onBlurCapture={event=>{
      if(!event.currentTarget.contains(event.relatedTarget)){
        event.currentTarget.scrollLeft=0;
        animation.current?.play();
      }
    }}>
      <div ref={track} className="jc-company-marquee-track">
        {[false,true].map(copy=><div className="jc-company-marquee-group" key={String(copy)} aria-hidden={copy?'true':undefined}>
          {companies.map(company=>card(company,copy))}
        </div>)}
      </div>
    </div>
  </div>;
}

function HiringCompanies({companies,inventory,totals}){
  const [extra,setExtra]=useState({loading:false,counts:{},error:false});
  const [revision,setRevision]=useState(0);
  useEffect(()=>{if(totals||!companies.data||inventory.loading)return;let active=true;setExtra({loading:true,counts:{},error:false});Promise.allSettled(rows(companies.data).slice(0,8).map(async company=>{const result=await api.get(`/companies/${company.id}/jobs?page=0&size=1`);return [company.id,result.totalElements]})).then(results=>{const successful=results.filter(result=>result.status==='fulfilled');if(active)setExtra({loading:false,counts:Object.fromEntries(successful.map(result=>result.value)),error:results.length>0&&!successful.length})});return()=>{active=false}},[totals,companies.data,inventory.loading,revision]);
  const counts=totals?.company||extra.counts;
  const hiring=rows(companies.data).filter(company=>counts[company.id]>0);
  if(companies.error)return <Feedback error={companies.error} retry={companies.retry}/>;
  if(companies.loading||inventory.loading||extra.loading)return <div className="jc-companies-grid" aria-label="Đang tải nhà tuyển dụng">{Array.from({length:6},(_,i)=><div className="jc-company-card jc-skeleton" key={i}/>)}</div>;
  if(!totals&&extra.error)return <Feedback error="Chưa thể tải thông tin tuyển dụng của công ty." retry={()=>setRevision(value=>value+1)}/>;
  if(!hiring.length)return <Feedback title="Chưa có công ty đang tuyển dụng" text="Bạn có thể xem thêm các doanh nghiệp trên JobConnect."/>;
  return <CompanyMarquee companies={hiring} counts={counts}/>;
}

export function HomeFooter({session,employerLink,openHelp}){return <footer className="jc-site-footer"><div className="jc-container"><div className="jc-footer-main"><div className="jc-footer-about"><Link to="/" className="jc-brand"><span className="jc-brand-mark">J<span/></span><span>job<span>connect</span></span></Link><p>Kết nối năng lực với cơ hội nghề nghiệp.<br/>Đồng hành cùng ứng viên và doanh nghiệp<br/>trên mỗi bước phát triển.</p><span className="jc-footer-motto"><Icon name="briefcase" size={16}/> Công việc phù hợp. Tương lai rộng mở.</span></div><div><h3>Dành cho ứng viên</h3><Link to="/jobs">Tìm việc làm</Link><Link to="/companies">Khám phá công ty</Link><Link to={session.user?.role==='CANDIDATE'?'/candidate/profile':'/register/candidate'}>Hồ sơ ứng viên</Link><Link to={session.user?.role==='CANDIDATE'?'/candidate/saved':'/login'}>Việc làm đã lưu</Link></div><div><h3>Dành cho nhà tuyển dụng</h3><Link to={employerLink}>Đăng tin tuyển dụng</Link><Link to={session.user?.role==='EMPLOYER'?'/employer/company':'/register/employer'}>Giới thiệu doanh nghiệp</Link><Link to={session.user?.role==='EMPLOYER'?'/employer/applications':'/login'}>Quản lý ứng viên</Link><Link to="/register/employer">Đăng ký nhà tuyển dụng</Link></div><div><h3>Hỗ trợ</h3><button type="button" onClick={openHelp}>Hướng dẫn tìm việc</button><button type="button" onClick={openHelp}>Hướng dẫn đăng tuyển</button><button type="button" onClick={openHelp}>Câu hỏi thường gặp</button><Link to={session.user?roleHome[session.user.role]:'/login'}>Quản lý tài khoản</Link></div></div><div className="jc-footer-bottom"><p>© {new Date().getFullYear()} JobConnect. Kết nối cơ hội nghề nghiệp.</p><a href="#jc-top">Về đầu trang ↑</a></div></div></footer>}

function Feedback({title,text,error,retry}){return <div className={'jc-feedback'+(error?' jc-feedback-error':'')} role={error?'alert':undefined}><Icon name={error?'globe':'search'} size={25}/><b>{error||title}</b>{text&&<p>{text}</p>}{retry&&<button type="button" className="jc-button jc-button-outline" onClick={retry}>Thử lại</button>}</div>}
function JobSkeleton(){return <div className="jc-jobs-grid" aria-label="Đang tải việc làm">{Array.from({length:9},(_,i)=><div className="jc-job-card jc-skeleton" key={i}><span/><span/><span/></div>)}</div>}
export function salaryLabel(job){const format=value=>Number(value).toLocaleString('vi-VN',{maximumFractionDigits:1});if(job.salaryMin==null&&job.salaryMax==null)return 'Lương thỏa thuận';if(job.currency==='VND'){if(job.salaryMin!=null&&job.salaryMax!=null)return `${format(job.salaryMin/1000000)} – ${format(job.salaryMax/1000000)} triệu`;if(job.salaryMin!=null)return `Từ ${format(job.salaryMin/1000000)} triệu`;return `Đến ${format(job.salaryMax/1000000)} triệu`;}return `${job.salaryMin!=null?format(job.salaryMin):'Đến'}${job.salaryMin!=null&&job.salaryMax!=null?' – ':''}${job.salaryMax!=null?format(job.salaryMax):'+'} ${job.currency||''}`.trim()}
export function categoryIcon(name){const matches=[['công nghệ','code'],['marketing','megaphone'],['kế toán','calculator'],['nhân sự','users'],['kinh doanh','chart'],['logistics','truck'],['thiết kế','pen'],['chăm sóc','headset'],['tài chính','money'],['du lịch','globe'],['giáo dục','book'],['sản xuất','settings']];return matches.find(([key])=>name.toLocaleLowerCase('vi').includes(key))?.[1]||'briefcase'}

export function HomeHelp({dialogRef}){return <dialog className="jc-help-dialog" ref={dialogRef} aria-labelledby="jc-help-title"><button type="button" className="jc-dialog-close" onClick={()=>dialogRef.current?.close()} aria-label="Đóng hướng dẫn"><Icon name="close"/></button><h2 id="jc-help-title">JobConnect có thể giúp gì cho bạn?</h2><details open><summary>Làm thế nào để ứng tuyển?</summary><p>Đăng ký tài khoản ứng viên, tải CV của bạn lên, mở một tin còn tuyển và chọn CV để gửi đơn. Bạn có thể theo dõi kết quả tại mục Ứng tuyển.</p></details><details><summary>Tôi có thể tải CV định dạng nào?</summary><p>JobConnect hỗ trợ PDF, DOC và DOCX, tối đa 10 MB. CV chỉ được cung cấp cho nhà tuyển dụng khi bạn ứng tuyển vào công việc của họ.</p></details><details><summary>Doanh nghiệp đăng tuyển như thế nào?</summary><p>Đăng ký nhà tuyển dụng, tạo thông tin công ty của bạn rồi mở mục Tin tuyển dụng để đăng tin. Tin hợp lệ được công khai ngay sau khi đăng thành công.</p></details><details><summary>Vì sao tôi chưa lưu được việc làm?</summary><p>Bạn cần đăng nhập bằng tài khoản ứng viên để quản lý việc làm đã lưu.</p></details><Link className="jc-button jc-button-primary" to="/login" onClick={()=>dialogRef.current?.close()}>Đăng nhập tài khoản</Link></dialog>}
