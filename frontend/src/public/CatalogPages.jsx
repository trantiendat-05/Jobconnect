import { useEffect, useMemo, useRef, useState } from 'react';
import { Link, useParams, useSearchParams } from 'react-router-dom';
import PublicSiteLayout from './PublicSiteLayout';
import { categoryIcon, cities, CompanyAvatar, HomeJob, useData } from '../home/HomePage';
import Icon from '../home/Icon';
import { publicWebsite, rows, useCompanyCatalog, usePublicJobCounts } from './catalogData';

const normalize=value=>String(value||'').toLocaleLowerCase('vi').normalize('NFD').replace(/[\u0300-\u036f]/g,'').replace(/đ/g,'d');
const companyFields=['q','location','industry'];
const readCompanyFilters=params=>Object.fromEntries(companyFields.map(key=>[key,params.get(key)||'']));
const openingText=count=>typeof count==='number'?`${count} việc làm đang tuyển`:'Khám phá cơ hội việc làm';

function Intro({section,title,description,children,photo=false}){
  return <section className={'jc-catalog-intro'+(photo?' jc-catalog-intro-photo':'')}><div className="jc-container">
    <nav className="jc-catalog-breadcrumb" aria-label="Đường dẫn"><Link to="/">Trang chủ</Link><Icon name="chevron" size={13}/><span aria-current="page">{section}</span></nav>
    <div className="jc-catalog-intro-content"><div><p className="jc-kicker">{section==='Công ty'?'KHÁM PHÁ NHÀ TUYỂN DỤNG':'TÌM ĐÚNG HƯỚNG, BƯỚC VỮNG VÀNG'}</p><h1>{title}</h1><p>{description}</p></div>{photo&&<img src="/images/employer-team.webp" alt="Các đồng nghiệp cùng trao đổi công việc trong văn phòng" width="1000" height="667"/>}</div>
    {children}
  </div></section>;
}

function Feedback({title,description,error=false,retry,children}){
  return <div className="jc-catalog-feedback" role={error?'alert':'status'}><span><Icon name={error?'globe':'search'} size={30}/></span><h2>{title}</h2>{description&&<p>{description}</p>}{retry&&<button type="button" className="jc-button jc-button-primary" onClick={retry}>Thử lại</button>}{children}</div>;
}

function CatalogSkeleton({kind='company'}){
  return <div className={'jc-directory-grid jc-directory-'+kind} aria-label="Đang tải danh sách" role="status">{Array.from({length:6},(_,index)=><div className="jc-directory-card jc-catalog-skeleton jc-skeleton" key={index}><span/><span/><span/></div>)}</div>;
}

function Pagination({page,pages,onPage,label}){
  if(pages<=1)return null;
  const numbers=Array.from({length:pages},(_,index)=>index).filter(index=>index===0||index===pages-1||Math.abs(index-page)<=1);
  return <nav className="jc-catalog-pagination" aria-label={label}><button type="button" disabled={page===0} onClick={()=>onPage(page-1)} aria-label="Trang trước"><Icon name="chevron" className="jc-catalog-back" size={17}/></button>{numbers.map((number,index)=><span key={number}>{index>0&&number-numbers[index-1]>1&&<span className="jc-catalog-gap">…</span>}<button type="button" aria-label={'Trang '+(number+1)} aria-current={number===page?'page':undefined} onClick={()=>onPage(number)}>{number+1}</button></span>)}<button type="button" disabled={page===pages-1} onClick={()=>onPage(page+1)} aria-label="Trang sau"><Icon name="chevron" size={17}/></button></nav>;
}

export function CompaniesPage({session}){
  const catalog=useCompanyCatalog();
  const [params,setParams]=useSearchParams();
  const query=params.toString();
  const [form,setForm]=useState(()=>readCompanyFilters(params));
  const resultsRef=useRef(null);
  useEffect(()=>setForm(readCompanyFilters(new URLSearchParams(query))),[query]);
  const industries=useMemo(()=>[...new Set(catalog.data.map(company=>company.industry).filter(Boolean))].sort((a,b)=>a.localeCompare(b,'vi')),[catalog.data]);
  const applied=useMemo(()=>readCompanyFilters(new URLSearchParams(query)),[query]);
  const order=params.get('sort')==='name,desc'?'name,desc':'name,asc';
  const matches=useMemo(()=>catalog.data.filter(company=>
    normalize(company.name+' '+(company.description||'')).includes(normalize(applied.q))&&
    normalize(company.address).includes(normalize(applied.location))&&
    (!applied.industry||company.industry===applied.industry)
  ).sort((a,b)=>(order==='name,desc'?-1:1)*a.name.localeCompare(b.name,'vi')||a.id.localeCompare(b.id)),[catalog.data,applied,order]);
  const pageCount=Math.ceil(matches.length/12);
  const page=Math.min(Math.max(0,Math.floor(Number(params.get('page'))||0)),Math.max(0,pageCount-1));
  const visible=useMemo(()=>matches.slice(page*12,(page+1)*12),[matches,page]);
  const openings=usePublicJobCounts(visible,'company');
  const change=(name,value)=>setForm(current=>({...current,[name]:value}));
  const search=event=>{event.preventDefault();const next=new URLSearchParams();companyFields.forEach(key=>{if(form[key].trim())next.set(key,form[key].trim())});if(order==='name,desc')next.set('sort',order);setParams(next);requestAnimationFrame(()=>resultsRef.current?.scrollIntoView({behavior:'smooth',block:'start'}))};
  const clear=()=>setParams({});
  const changePage=number=>{const next=new URLSearchParams(params);next.set('page',String(number));setParams(next);resultsRef.current?.scrollIntoView({behavior:'smooth',block:'start'})};
  return <PublicSiteLayout session={session} className="jc-companies-page"><main>
    <Intro section="Công ty" title="Tìm một nơi làm việc xứng tầm" description="Khám phá doanh nghiệp, hiểu môi trường làm việc và tìm cơ hội tiếp theo." photo>
      <form className="jc-catalog-search" onSubmit={search}>
        <label><Icon name="building" size={21}/><span className="jc-sr-only">Tìm công ty</span><input maxLength={200} placeholder="Tên công ty hoặc từ khóa…" value={form.q} onChange={event=>change('q',event.target.value)}/></label>
        <label><Icon name="pin" size={20}/><span className="jc-sr-only">Địa điểm công ty</span><input list="jc-company-cities" maxLength={200} placeholder="Tất cả địa điểm" value={form.location} onChange={event=>change('location',event.target.value)}/><datalist id="jc-company-cities">{cities.map(city=><option key={city} value={city}/>)}</datalist></label>
        <label><Icon name="briefcase" size={20}/><span className="jc-sr-only">Lĩnh vực công ty</span><select value={form.industry} onChange={event=>change('industry',event.target.value)} disabled={catalog.loading}><option value="">Tất cả lĩnh vực</option>{form.industry&&!industries.includes(form.industry)&&<option value={form.industry}>{form.industry}</option>}{industries.map(industry=><option key={industry}>{industry}</option>)}</select></label>
        <button type="submit" className="jc-button jc-button-primary"><Icon name="search" size={17}/>Tìm công ty</button>
      </form>
    </Intro>
    <section className="jc-container jc-catalog-section" ref={resultsRef} aria-labelledby="jc-company-list-title" aria-busy={catalog.loading}>
      <div className="jc-directory-heading"><div><h2 id="jc-company-list-title">Khám phá các nhà tuyển dụng</h2><p role="status">{catalog.loading?'Đang tải danh sách công ty…':catalog.error?'Kết nối chưa sẵn sàng. Vui lòng thử lại.':<><strong>{matches.length}</strong> công ty{companyFields.some(key=>applied[key])?' phù hợp với tìm kiếm của bạn':' trên JobConnect'}</>}</p></div><label className="jc-catalog-sort"><span>Sắp xếp theo</span><select aria-label="Sắp xếp công ty" value={order} onChange={event=>{const next=new URLSearchParams(params);next.set('sort',event.target.value);next.delete('page');setParams(next)}}><option value="name,asc">Tên công ty A–Z</option><option value="name,desc">Tên công ty Z–A</option></select></label></div>
      {companyFields.some(key=>applied[key])&&<div className="jc-catalog-applied">{companyFields.filter(key=>applied[key]).map(key=><button type="button" key={key} onClick={()=>{const next=new URLSearchParams(params);next.delete(key);next.delete('page');setParams(next)}} aria-label={'Bỏ lọc '+applied[key]}>{applied[key]}<Icon name="close" size={13}/></button>)}<button type="button" className="jc-catalog-clear" onClick={clear}>Xóa tất cả</button></div>}
      {catalog.loading?<CatalogSkeleton/>:catalog.error?<Feedback error title="Chưa thể tải công ty" description={catalog.error} retry={catalog.retry}/>:visible.length?<><div className="jc-directory-grid jc-directory-company">{visible.map(company=><Link className="jc-directory-card jc-directory-company-card" to={`/companies/${company.id}`} key={company.id} data-company-id={company.id}>
        <div className="jc-directory-company-top"><CompanyAvatar company={company} size="large"/>{company.industry&&<span className="jc-industry-pill">{company.industry}</span>}</div><h3>{company.name}</h3><p className="jc-company-excerpt">{company.description||'Khám phá thông tin và các cơ hội làm việc tại doanh nghiệp.'}</p><div className="jc-company-card-facts"><span><Icon name="pin" size={15}/>{company.address||'Chưa cập nhật địa chỉ'}</span>{company.size&&<span><Icon name="users" size={15}/>{company.size}</span>}</div><div className="jc-directory-card-bottom"><span><Icon name="briefcase" size={15}/>{openings.loading?'Đang tải vị trí tuyển dụng…':openingText(openings.counts[company.id])}</span><Icon name="arrow" size={18}/></div>
      </Link>)}</div><p className="jc-catalog-summary">Hiển thị {page*12+1}–{Math.min((page+1)*12,matches.length)} trong {matches.length} công ty</p><Pagination page={page} pages={pageCount} onPage={changePage} label="Phân trang công ty"/></>:<Feedback title="Chưa tìm thấy công ty phù hợp" description="Thử đổi từ khóa, mở rộng địa điểm hoặc chọn một lĩnh vực khác."><button type="button" className="jc-button jc-button-primary" onClick={clear}>Xem tất cả công ty<Icon name="arrow" size={17}/></button></Feedback>}
    </section>
    <CatalogCallout session={session} employer/>
  </main></PublicSiteLayout>;
}

export function CompanyDetailPage({session}){
  const {id}=useParams();
  const [params,setParams]=useSearchParams();
  const page=Math.max(0,Math.floor(Number(params.get('page'))||0));
  const company=useData('/companies/'+id);
  const jobs=useData(`/companies/${id}/jobs?page=${page}&size=6&sort=publishedAt,desc`);
  const saved=useData(session.user?.role==='CANDIDATE'?'/candidates/me/saved-jobs':null);
  const savedIds=useMemo(()=>new Set(session.user?.role==='CANDIDATE'?rows(saved.data).map(item=>item.jobId):[]),[saved.data,session.user?.role]);
  const jobsRef=useRef(null);
  const [toast,setToast]=useState('');
  useEffect(()=>{if(!toast)return;const timer=setTimeout(()=>setToast(''),4500);return()=>clearTimeout(timer)},[toast]);
  const item=company.data;
  const website=publicWebsite(item?.website);
  return <PublicSiteLayout session={session} className="jc-company-detail-page"><main>
    <div className="jc-container jc-company-breadcrumb"><nav className="jc-catalog-breadcrumb" aria-label="Đường dẫn"><Link to="/">Trang chủ</Link><Icon name="chevron" size={13}/><Link to="/companies">Công ty</Link><Icon name="chevron" size={13}/><span aria-current="page">Thông tin công ty</span></nav></div>
    {company.loading?<div className="jc-container jc-catalog-section"><div className="jc-company-profile-loading jc-skeleton" role="status" aria-label="Đang tải thông tin công ty"/></div>:company.error?<div className="jc-container jc-catalog-section"><Feedback error title="Chưa thể xem thông tin công ty" description={company.error} retry={company.retry}><Link className="jc-button jc-button-outline" to="/companies">Khám phá công ty khác</Link></Feedback></div>:item&&<>
      <div className="jc-container"><section className="jc-company-profile-header" aria-labelledby="jc-company-name"><div className="jc-company-cover"><span><Icon name="building" size={18}/>KHÁM PHÁ NHÀ TUYỂN DỤNG</span></div><div className="jc-company-profile-content"><CompanyAvatar company={item} size="large"/><div className="jc-company-profile-name">{item.industry&&<p>{item.industry}</p>}<h1 id="jc-company-name">{item.name}</h1>{item.address&&<span><Icon name="pin" size={16}/>{item.address}</span>}</div><a href="#jc-company-openings" className="jc-button jc-button-primary">Xem việc làm<Icon name="arrow" size={17}/></a></div></section></div>
      <div className="jc-container jc-company-detail-layout"><div className="jc-company-main"><section className="jc-company-description"><h2>Giới thiệu công ty</h2><p>{item.description||'Doanh nghiệp chưa cập nhật nội dung giới thiệu.'}</p></section><section className="jc-company-open-jobs" id="jc-company-openings" ref={jobsRef} aria-labelledby="jc-company-jobs-title" aria-busy={jobs.loading}><div className="jc-directory-heading"><div><h2 id="jc-company-jobs-title">Cơ hội đang tuyển</h2><p role="status">{jobs.loading?'Đang tải việc làm…':jobs.error?'Chưa tải được cơ hội tuyển dụng.':<><strong>{jobs.data?.totalElements||0}</strong> vị trí đang mở tại công ty</>}</p></div><Icon name="briefcase" size={25}/></div>
        {jobs.loading?<div className="jc-company-jobs-grid">{Array.from({length:4},(_,index)=><div className="jc-job-card jc-skeleton" key={index} style={{minHeight:193}}/>)}</div>:jobs.error?<Feedback error title="Chưa tải được việc làm" description={jobs.error} retry={jobs.retry}/>:rows(jobs.data).length?<><div className="jc-company-jobs-grid">{jobs.data.content.map(job=><HomeJob key={job.id} job={job} company={item} session={session} initiallySaved={savedIds.has(job.id)} notify={setToast}/>)}</div><Pagination page={jobs.data.page} pages={jobs.data.totalPages} label="Phân trang việc làm công ty" onPage={next=>{setParams({page:String(next)});jobsRef.current?.scrollIntoView({behavior:'smooth',block:'start'})}}/></>:<Feedback title="Chưa có vị trí đang tuyển" description="Bạn có thể tiếp tục khám phá các cơ hội khác trên JobConnect."><Link to="/jobs" className="jc-button jc-button-outline">Khám phá việc làm<Icon name="arrow" size={17}/></Link></Feedback>}
      </section></div><aside className="jc-company-information"><h2>Thông tin công ty</h2><dl><div><dt><Icon name="building" size={17}/>Lĩnh vực</dt><dd>{item.industry||'Chưa cập nhật'}</dd></div><div><dt><Icon name="users" size={17}/>Quy mô</dt><dd>{item.size||'Chưa cập nhật'}</dd></div><div><dt><Icon name="pin" size={17}/>Địa chỉ</dt><dd>{item.address||'Chưa cập nhật'}</dd></div>{website&&<div><dt><Icon name="globe" size={17}/>Website</dt><dd><a href={website} target="_blank" rel="noopener noreferrer">{new URL(website).hostname}<Icon name="arrow" size={14}/></a></dd></div>}</dl><Link className="jc-company-back-link" to="/companies">Khám phá công ty khác<Icon name="arrow" size={16}/></Link></aside></div>
    </>}
  </main>{toast&&<div className="jc-toast" role="status"><Icon name="check" size={18}/><span>{toast}</span><button type="button" onClick={()=>setToast('')} aria-label="Đóng thông báo"><Icon name="close" size={16}/></button></div>}</PublicSiteLayout>;
}

export function CategoriesPage({session}){
  const categories=useData('/categories');
  const [params,setParams]=useSearchParams();
  const search=params.get('q')||'';
  const [keyword,setKeyword]=useState(search);
  useEffect(()=>setKeyword(search),[search]);
  const catalog=rows(categories.data);
  const openings=usePublicJobCounts(catalog,'category');
  const matches=catalog.filter(category=>normalize(category.name+' '+(category.description||'')).includes(normalize(search)));
  return <PublicSiteLayout session={session} className="jc-categories-page"><main>
    <Intro section="Ngành nghề" title="Khám phá ngành nghề của bạn" description="Mỗi thế mạnh đều có một cơ hội. Bắt đầu từ lĩnh vực bạn muốn theo đuổi.">
      <form className="jc-category-search" onSubmit={event=>{event.preventDefault();setParams(keyword.trim()?{q:keyword.trim()}:{})}}><label><Icon name="search" size={21}/><span className="jc-sr-only">Tìm ngành nghề</span><input maxLength={200} placeholder="Tìm ngành nghề: công nghệ, kinh doanh, kế toán…" value={keyword} onChange={event=>setKeyword(event.target.value)}/></label><button className="jc-button jc-button-primary" type="submit">Tìm ngành nghề<Icon name="arrow" size={17}/></button></form>
    </Intro>
    <section className="jc-container jc-catalog-section" aria-labelledby="jc-category-list-title" aria-busy={categories.loading}>
      <div className="jc-directory-heading"><div><h2 id="jc-category-list-title">{search?'Ngành nghề phù hợp với bạn':'Bạn muốn phát triển trong lĩnh vực nào?'}</h2><p role="status">{categories.loading?'Đang tải ngành nghề…':categories.error?'Vui lòng kiểm tra lại kết nối.':<><strong>{matches.length}</strong> ngành nghề{search?` phù hợp với “${search}”`:' để khám phá cơ hội việc làm'}</>}</p></div>{search&&<button type="button" className="jc-catalog-reset" onClick={()=>setParams({})}>Tất cả ngành nghề<Icon name="close" size={15}/></button>}</div>
      {categories.loading?<CatalogSkeleton kind="category"/>:categories.error?<Feedback error title="Chưa tải được ngành nghề" description={categories.error} retry={categories.retry}/>:matches.length?<div className="jc-directory-grid jc-directory-category">{matches.map(category=><Link className="jc-directory-card jc-directory-category-card" to={'/jobs?'+new URLSearchParams({categoryId:category.id})} key={category.id} data-category-id={category.id}><div className="jc-category-card-icon"><Icon name={categoryIcon(category.name)} size={29}/></div><h3>{category.name}</h3><p>{category.description||'Khám phá công việc phù hợp với chuyên môn và định hướng của bạn.'}</p><div className="jc-category-opening-count">{openings.loading?'Đang tải cơ hội tuyển dụng…':openingText(openings.counts[category.id])}</div><div className="jc-directory-card-bottom"><span>Khám phá việc làm</span><Icon name="arrow" size={18}/></div></Link>)}</div>:<Feedback title="Chưa tìm thấy ngành nghề phù hợp" description="Thử một từ khóa khác hoặc xem lại tất cả lĩnh vực trên JobConnect."><button type="button" className="jc-button jc-button-primary" onClick={()=>setParams({})}>Xem tất cả ngành nghề<Icon name="arrow" size={17}/></button></Feedback>}
    </section><CatalogCallout session={session}/>
  </main></PublicSiteLayout>;
}

function CatalogCallout({session,employer=false}){
  const link=employer?(session.user?.role==='EMPLOYER'?'/employer/company':session.user?.role==='ADMIN'?'/admin/companies':'/register/employer'):'/jobs';
  return <section className="jc-container jc-catalog-callout"><div><div><p className="jc-kicker">{employer?'DÀNH CHO NHÀ TUYỂN DỤNG':'CƠ HỘI CHO BƯỚC TIẾN TIẾP THEO'}</p><h2>{employer?'Giới thiệu doanh nghiệp. Kết nối nhân tài.':'Chọn đúng công việc. Bắt đầu hành trình mới.'}</h2><p>{employer?'Xây dựng trang công ty và đưa cơ hội nghề nghiệp đến ứng viên phù hợp.':'Khám phá những vị trí đang tuyển và tìm nơi năng lực của bạn được phát huy.'}</p><Link to={link} className="jc-button jc-button-primary">{employer?'Dành cho doanh nghiệp':'Tìm việc làm ngay'}<Icon name="arrow" size={17}/></Link></div><img src={employer?'/images/employer-team.webp':'/images/candidate-career.webp'} alt={employer?'Nhóm đồng nghiệp làm việc cùng nhau':'Ứng viên chuẩn bị công việc với laptop'} loading="lazy" width="900" height="601"/></div></section>;
}
