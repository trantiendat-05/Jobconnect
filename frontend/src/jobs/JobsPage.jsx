import { useEffect, useMemo, useRef, useState } from 'react';
import { Link, useSearchParams } from 'react-router-dom';
import { api } from '../api';
import { HomeFooter, HomeHeader, HomeHelp, HomeJob, useData } from '../home/HomePage';
import Icon from '../home/Icon';
import SearchSelect from '../components/SearchSelect';
import './jobs.css';

const fields=['q','location','categoryId','employmentType','workplaceType','salaryMin','salaryMax'];
const typeNames={FULL_TIME:'Toàn thời gian',PART_TIME:'Bán thời gian',CONTRACT:'Hợp đồng',ONSITE:'Tại văn phòng',HYBRID:'Kết hợp',REMOTE:'Làm từ xa'};
const sorts=[['publishedAt,desc','Mới nhất'],['salaryMax,desc','Mức lương cao nhất'],['expiresAt,asc','Sắp hết hạn'],['title,asc','Tên công việc A–Z']];
const rows=data=>Array.isArray(data)?data:data?.content||[];
const fromParams=params=>({...Object.fromEntries(fields.map(key=>[key,params.get(key)||''])),skillIds:[...new Set(params.getAll('skillIds').flatMap(value=>value.split(',')).filter(Boolean))]});

function FilterGroup({title,children}){
  return <details className="jc-filter-group" open><summary>{title}<Icon name="down" size={16}/></summary><fieldset><legend className="jc-sr-only">{title}</legend>{children}</fieldset></details>;
}
function ViewIcon({list}){
  return <svg width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.7" aria-hidden="true">{list?<path d="M8 6h13M8 12h13M8 18h13M3 6h1m-1 6h1m-1 6h1"/>:<><rect x="3" y="3" width="7" height="7" rx="1"/><rect x="14" y="3" width="7" height="7" rx="1"/><rect x="3" y="14" width="7" height="7" rx="1"/><rect x="14" y="14" width="7" height="7" rx="1"/></>}</svg>;
}

export default function JobsPage({session}){
  const [params,setParams]=useSearchParams();
  const query=params.toString();
  const requestQuery=new URLSearchParams(params);requestQuery.delete('view');
  const apiQuery=requestQuery.toString();
  const view=params.get('view')==='list'?'list':'grid';
  const [draft,setDraft]=useState(()=>fromParams(params));
  const [validation,setValidation]=useState('');
  const [filtersOpen,setFiltersOpen]=useState(false);
  const [mobile,setMobile]=useState(()=>window.matchMedia('(max-width: 820px)').matches);
  const filterDialog=useRef(null),filterToggle=useRef(null);
  const [skillSearch,setSkillSearch]=useState('');
  const [toast,setToast]=useState('');
  const [result,setResult]=useState({loading:true,data:null,error:''});
  const [revision,setRevision]=useState(0);
  const categories=useData('/categories');
  const skills=useData('/skills');
  const inventory=useData('/jobs?page=0&size=100&sort=publishedAt,desc');
  const companies=useData('/companies?page=0&size=100');
  const saved=useData(session.user?.role==='CANDIDATE'?'/candidates/me/saved-jobs':null);
  const help=useRef(null);
  const resultsRef=useRef(null);
  const employerLink=session.user?.role==='EMPLOYER'?'/employer/jobs':'/register/employer';
  const companyMap=useMemo(()=>new Map(rows(companies.data).map(company=>[company.id,company])),[companies.data]);
  const savedIds=useMemo(()=>new Set(session.user?.role==='CANDIDATE'?rows(saved.data).map(item=>item.jobId):[]),[saved.data,session.user?.role]);
  const applied=useMemo(()=>fromParams(new URLSearchParams(query)),[query]);
  const employmentOptions=useMemo(()=>[...new Set([...rows(inventory.data).map(job=>job.employmentType),applied.employmentType].filter(Boolean))].sort(),[inventory.data,applied.employmentType]);
  const workplaceOptions=useMemo(()=>[...new Set([...rows(inventory.data).map(job=>job.workplaceType),applied.workplaceType].filter(Boolean))].sort(),[inventory.data,applied.workplaceType]);
  useEffect(()=>{setDraft(fromParams(new URLSearchParams(apiQuery)));setValidation('')},[apiQuery]);
  useEffect(()=>{
    const media=window.matchMedia('(max-width: 820px)');
    const changed=()=>{setMobile(media.matches);if(!media.matches)setFiltersOpen(false)};
    media.addEventListener('change',changed);
    return()=>media.removeEventListener('change',changed);
  },[]);
  useEffect(()=>{
    const dialog=filterDialog.current;
    if(!mobile||!filtersOpen||!dialog)return;
    const overflow=document.body.style.overflow;
    document.body.style.overflow='hidden';
    dialog.showModal();
    return()=>{dialog.close();document.body.style.overflow=overflow;filterToggle.current?.focus({preventScroll:true})};
  },[mobile,filtersOpen]);
  useEffect(()=>{
    let active=true;
    const request=new URLSearchParams(apiQuery);
    request.set('page',request.get('page')||'0');request.set('size','12');
    if(!request.has('sort'))request.set('sort','publishedAt,desc');
    setResult({loading:true,data:null,error:''});
    const controller=new AbortController();
    api.get('/jobs?'+request,{signal:controller.signal}).then(data=>{if(active)setResult({loading:false,data,error:''})}).catch(error=>{if(active)setResult({loading:false,data:null,error:error.status===400?'Điều kiện tìm kiếm chưa hợp lệ. Vui lòng kiểm tra hoặc xóa bộ lọc.':'Chưa tải được danh sách việc làm. Vui lòng thử lại.'})});
    return()=>{active=false;controller.abort()};
  },[apiQuery,revision]);
  useEffect(()=>{if(!toast)return;const timer=setTimeout(()=>setToast(''),4500);return()=>clearTimeout(timer)},[toast]);

  const update=(key,value)=>setDraft(current=>({...current,[key]:value}));
  const submit=event=>{
    event.preventDefault();
    const minimum=draft.salaryMin===''?null:Number(draft.salaryMin),maximum=draft.salaryMax===''?null:Number(draft.salaryMax);
    if((minimum!==null&&(!Number.isFinite(minimum)||minimum<0))||(maximum!==null&&(!Number.isFinite(maximum)||maximum<0))){setValidation('Mức lương phải là số không âm.');setFiltersOpen(true);return}
    if(minimum!==null&&maximum!==null&&minimum>maximum){setValidation('Mức lương tối thiểu không được lớn hơn mức lương tối đa.');setFiltersOpen(true);return}
    const next=new URLSearchParams();
    fields.forEach(key=>{const value=draft[key].trim();if(value)next.set(key,value)});
    draft.skillIds.forEach(id=>next.append('skillIds',id));
    if(params.has('sort'))next.set('sort',params.get('sort'));
    if(params.has('view'))next.set('view',view);
    setParams(next);setValidation('');setFiltersOpen(false);
    requestAnimationFrame(scrollResults);
  };
  const remove=key=>{const next=new URLSearchParams(params);next.delete(key);next.delete('page');setParams(next)};
  const removeSkill=id=>{const next=new URLSearchParams(params);const ids=applied.skillIds.filter(value=>value!==id);next.delete('skillIds');ids.forEach(value=>next.append('skillIds',value));next.delete('page');setParams(next)};
  const clear=()=>{const next=new URLSearchParams();if(view==='list')next.set('view','list');setParams(next);setDraft(fromParams(new URLSearchParams()));setValidation('');setSkillSearch('')};
  const pageTo=page=>{const next=new URLSearchParams(params);next.set('page',String(page));setParams(next);scrollResults()};
  const activeFilters=fields.filter(key=>applied[key]);
  const selectedSkills=applied.skillIds.length;
  const count=activeFilters.filter(key=>!['salaryMin','salaryMax'].includes(key)).length+selectedSkills+(applied.salaryMin||applied.salaryMax?1:0);
  const locations=[...new Set(rows(inventory.data).map(job=>job.location).filter(Boolean))];
  const suggestions=rows(categories.data).slice(0,5);
  const scrollResults=()=>resultsRef.current?.scrollIntoView({behavior:window.matchMedia('(prefers-reduced-motion: reduce)').matches?'instant':'smooth',block:'start'});
  const labelFor=key=>key==='categoryId'?(rows(categories.data).find(category=>category.id===applied[key])?.name||'Ngành nghề đã chọn'):key==='salaryMin'?`Lương từ ${Number(applied[key]).toLocaleString('vi-VN')} đ`:key==='salaryMax'?`Lương đến ${Number(applied[key]).toLocaleString('vi-VN')} đ`:typeNames[applied[key]]||applied[key];
  const visibleSkills=rows(skills.data).filter(skill=>skill.name.toLocaleLowerCase('vi').includes(skillSearch.toLocaleLowerCase('vi')));
  const total=result.data?.totalElements;
  const currentPage=result.data?.page||0;
  const pageCount=result.data?.totalPages||0;
  const pageNumbers=Array.from({length:pageCount},(_,index)=>index).filter(index=>index===0||index===pageCount-1||Math.abs(index-currentPage)<=1);

  const filterForm=(
    <form className="jc-filter-form" id="jc-filter-form" onSubmit={submit}>
      <div className="jc-filter-heading"><div><h2 id="jc-filter-title"><Icon name="settings" size={18}/>Bộ lọc</h2><p>{count?count+' tiêu chí đang áp dụng':'Tinh chỉnh cơ hội của bạn'}</p></div>
        {mobile?<button className="jc-filter-close" type="button" onClick={()=>setFiltersOpen(false)} aria-label="Đóng bộ lọc"><Icon name="close" size={20}/></button>:<button type="button" onClick={clear} disabled={!count}>Xóa lọc</button>}
      </div>
      <div className="jc-filter-groups">
        <FilterGroup title="Loại công việc">
          {inventory.loading&&<p className="jc-filter-hint" role="status">Đang tải loại công việc…</p>}
          <label className="jc-filter-choice"><input type="radio" name="employment" checked={!draft.employmentType} onChange={()=>update('employmentType','')}/>Tất cả loại công việc</label>
          {employmentOptions.map(type=><label className="jc-filter-choice" key={type}><input type="radio" name="employment" checked={draft.employmentType===type} onChange={()=>update('employmentType',type)}/>{typeNames[type]||type}</label>)}
          {inventory.error&&<p className="jc-filter-hint">Chưa tải được các loại công việc. <button type="button" onClick={inventory.retry}>Thử lại</button></p>}
        </FilterGroup>
        <FilterGroup title="Hình thức làm việc">
          {inventory.loading&&<p className="jc-filter-hint" role="status">Đang tải hình thức làm việc…</p>}
          <label className="jc-filter-choice"><input type="radio" name="workplace" checked={!draft.workplaceType} onChange={()=>update('workplaceType','')}/>Tất cả hình thức</label>
          {workplaceOptions.map(type=><label className="jc-filter-choice" key={type}><input type="radio" name="workplace" checked={draft.workplaceType===type} onChange={()=>update('workplaceType',type)}/>{typeNames[type]||type}</label>)}
        </FilterGroup>
        <FilterGroup title="Mức lương">
          <p className="jc-filter-hint">Nhập mức lương bằng VND.</p>
          <div className="jc-salary-inputs">{[['salaryMin','Từ','Mức lương tối thiểu'],['salaryMax','Đến','Mức lương tối đa']].map(([key,label,aria])=><label key={key}><span>{label}</span><input aria-label={aria} type="number" min="0" max="999999999999.99" step="0.01" inputMode="decimal" placeholder="Không giới hạn" value={draft[key]} onChange={event=>update(key,event.target.value)}/></label>)}</div>
        </FilterGroup>
        <FilterGroup title="Kỹ năng chuyên môn">
          <div className="jc-skill-search"><Icon name="search" size={16}/><input aria-label="Tìm kỹ năng" placeholder="Tên kỹ năng…" value={skillSearch} onChange={event=>setSkillSearch(event.target.value)}/></div>
          <div className="jc-skill-options">{skills.loading?<p className="jc-filter-hint">Đang tải kỹ năng…</p>:skills.error?<p className="jc-filter-hint" role="alert">Chưa tải được kỹ năng. <button type="button" onClick={skills.retry}>Thử lại</button></p>:visibleSkills.length?visibleSkills.map(skill=><label className="jc-filter-choice" key={skill.id}><input type="checkbox" checked={draft.skillIds.includes(skill.id)} onChange={event=>update('skillIds',event.target.checked?[...draft.skillIds,skill.id]:draft.skillIds.filter(id=>id!==skill.id))}/>{skill.name}</label>):<p className="jc-filter-hint">Không tìm thấy kỹ năng phù hợp.</p>}</div>
        </FilterGroup>
      </div>
      <div className="jc-filter-actions">
        {validation&&<p className="jc-filter-validation" role="alert">{validation}</p>}
        <button type="submit" className="jc-button jc-button-primary jc-filter-apply">Áp dụng bộ lọc<Icon name="arrow" size={17}/></button>
        {mobile&&<button type="button" className="jc-reset-link" onClick={clear} disabled={!count}>Xóa bộ lọc đã áp dụng</button>}
      </div>
    </form>
  );

  return <div className="jc-home jc-jobs-page" id="jc-top">
    <HomeHeader session={session} employerLink={employerLink}/>
    <main>
      <section className="jc-jobs-search" aria-labelledby="jc-jobs-title">
        <div className="jc-container">
          <nav className="jc-breadcrumb" aria-label="Đường dẫn"><Link to="/">Trang chủ</Link><Icon name="chevron" size={13}/><span aria-current="page">Tìm việc làm</span></nav>
          <div className="jc-jobs-intro"><div><h1 id="jc-jobs-title">Tìm công việc phù hợp với bạn</h1><p>Khám phá cơ hội tiếp theo cùng JobConnect.</p></div></div>
          <form className="jc-search-form jc-list-search" onSubmit={submit}>
            <label><Icon name="search" size={21}/><span className="jc-sr-only">Từ khóa tìm việc</span><input name="q" list="jc-job-titles" maxLength={200} placeholder="Vị trí tuyển dụng, từ khóa công việc…" value={draft.q} onChange={event=>update('q',event.target.value)}/><datalist id="jc-job-titles">{[...new Set(rows(inventory.data).map(job=>job.title))].slice(0,30).map(title=><option key={title} value={title}/>)}</datalist></label>
            <SearchSelect name="location" label="Địa điểm tìm việc" icon="pin" placeholder="Tất cả địa điểm" options={locations.map(city=>({value:city,label:city}))} value={draft.location} onChange={value=>update('location',value)} loading={inventory.loading} allowCustom/>
            <SearchSelect name="categoryId" fallbackLabel="Ngành nghề đã chọn" label="Ngành nghề tìm việc" icon="briefcase" placeholder="Tất cả ngành nghề" options={rows(categories.data).map(category=>({value:category.id,label:category.name}))} value={draft.categoryId} onChange={value=>update('categoryId',value)} disabled={categories.loading}/>
            <button type="submit" className="jc-button jc-button-primary"><Icon name="search" size={18}/>Tìm việc</button>
          </form>
          {categories.error&&<p className="jc-taxonomy-error" role="alert">Chưa tải được ngành nghề. <button type="button" onClick={categories.retry}>Thử lại</button></p>}
          {suggestions.length>0&&<div className="jc-jobs-suggestions"><span>Khám phá</span>{suggestions.map(category=><Link key={category.id} to={'/jobs?'+new URLSearchParams({categoryId:category.id})}>{category.name}<Icon name="arrow" size={13}/></Link>)}</div>}
        </div>
      </section>

      <div className="jc-container jc-job-layout">
        <aside className="jc-filter-sidebar" aria-label="Bộ lọc việc làm">
          <button ref={filterToggle} type="button" className="jc-filter-mobile-toggle" onClick={()=>setFiltersOpen(true)} aria-expanded={filtersOpen} aria-haspopup="dialog"><Icon name="settings" size={18}/>Bộ lọc{count>0&&<span>{count}</span>}<Icon name="chevron" size={18}/></button>
          {mobile?<dialog ref={filterDialog} className="jc-filter-drawer" aria-labelledby="jc-filter-title" onCancel={()=>setFiltersOpen(false)}
            onClick={event=>{if(event.target===event.currentTarget){const rect=event.currentTarget.getBoundingClientRect();if(event.clientX<rect.left||event.clientX>rect.right||event.clientY<rect.top||event.clientY>rect.bottom)setFiltersOpen(false)}}}>
            {filterForm}
          </dialog>:filterForm}
        </aside>

        <section className="jc-job-results" ref={resultsRef} aria-labelledby="jc-results-title" aria-busy={result.loading}>
          <div className="jc-results-heading"><div><h2 id="jc-results-title">{applied.q?`Việc làm “${applied.q}”`:'Khám phá việc làm phù hợp'}</h2><p role="status">{result.loading?'Đang tìm cơ hội dành cho bạn…':result.error?'Vui lòng kiểm tra lại kết nối hoặc bộ lọc.':<><strong>{total?.toLocaleString('vi-VN')||0}</strong> việc làm đang tuyển{applied.location?` tại ${applied.location}`:''}</>}</p></div><div className="jc-results-controls"><label className="jc-sort-control"><span>Sắp xếp theo</span><select aria-label="Sắp xếp việc làm" value={params.get('sort')||'publishedAt,desc'} onChange={event=>{const next=new URLSearchParams(params);next.set('sort',event.target.value);next.delete('page');setParams(next)}}>{!sorts.some(([value])=>value===(params.get('sort')||'publishedAt,desc'))&&<option value={params.get('sort')}>Tùy chọn hiện tại</option>}{sorts.map(([value,label])=><option key={value} value={value}>{label}</option>)}</select></label><div className="jc-view-switch" role="group" aria-label="Cách hiển thị">{['grid','list'].map(mode=><button key={mode} type="button" aria-label={mode==='grid'?'Dạng lưới':'Dạng danh sách'} aria-pressed={view===mode} onClick={()=>{const next=new URLSearchParams(params);next.set('view',mode);setParams(next)}}><ViewIcon list={mode==='list'}/></button>)}</div></div></div>
          {count>0&&<div className="jc-active-filters" aria-label="Bộ lọc đang áp dụng">{activeFilters.map(key=><button type="button" key={key} onClick={()=>remove(key)} aria-label={'Bỏ lọc '+labelFor(key)}>{labelFor(key)}<Icon name="close" size={13}/></button>)}{applied.skillIds.map(id=><button type="button" key={id} onClick={()=>removeSkill(id)} aria-label={'Bỏ lọc kỹ năng '+(rows(skills.data).find(skill=>skill.id===id)?.name||'đã chọn')}>{rows(skills.data).find(skill=>skill.id===id)?.name||'Kỹ năng đã chọn'}<Icon name="close" size={13}/></button>)}<button type="button" className="jc-clear-all" onClick={clear}>Xóa tất cả</button></div>}
          {result.loading?<div className={'jc-jobs-grid jc-results-grid'+(view==='list'?' is-list':'')} role="status" aria-label="Đang tải việc làm">{Array.from({length:6},(_,index)=><div className="jc-job-card jc-skeleton" key={index}><span/><span/><span/></div>)}</div>:result.error?<div className="jc-results-empty" role="alert"><Icon name="globe" size={32}/><h3>Chưa thể tải việc làm</h3><p>{result.error}</p><button type="button" className="jc-button jc-button-primary" onClick={()=>setRevision(value=>value+1)}>Thử lại</button><button type="button" className="jc-reset-link" onClick={clear}>Xóa bộ lọc</button></div>:result.data?.content?.length?<><div className={'jc-jobs-grid jc-results-grid'+(view==='list'?' is-list':'')}>{result.data.content.map(job=><HomeJob key={job.id} job={job} company={companyMap.get(job.companyId)} session={session} showPublished initiallySaved={savedIds.has(job.id)} notify={setToast}/>)}</div><div className="jc-pagination-summary">Hiển thị {currentPage*result.data.size+1}–{Math.min((currentPage+1)*result.data.size,total)} trong {total} việc làm</div></>:<div className="jc-results-empty"><span className="jc-empty-icon"><Icon name="search" size={32}/></span><h3>Chưa tìm thấy công việc phù hợp</h3><p>Thử từ khóa ngắn hơn, mở rộng địa điểm hoặc bớt điều kiện lọc.</p><button type="button" className="jc-button jc-button-primary" onClick={clear}>Xem tất cả việc làm<Icon name="arrow" size={17}/></button></div>}
          {!result.loading&&!result.error&&pageCount>1&&<nav className="jc-jobs-pagination" aria-label="Phân trang việc làm"><button type="button" disabled={currentPage===0} onClick={()=>pageTo(currentPage-1)} aria-label="Trang trước"><Icon name="chevron" size={17} className="jc-chevron-back"/></button>{pageNumbers.map((page,index)=><span key={page}>{index>0&&page-pageNumbers[index-1]>1&&<span className="jc-page-gap">…</span>}<button type="button" aria-label={'Trang '+(page+1)} aria-current={page===currentPage?'page':undefined} onClick={()=>pageTo(page)}>{page+1}</button></span>)}<button type="button" disabled={currentPage>=pageCount-1} onClick={()=>pageTo(currentPage+1)} aria-label="Trang sau"><Icon name="chevron" size={17}/></button></nav>}
          <div className="jc-results-note"><Icon name="check" size={16}/><p>Chỉ hiển thị các vị trí đang tuyển và còn hạn ứng tuyển.</p></div>
        </section>
      </div>
    </main>
    <HomeFooter session={session} employerLink={employerLink} openHelp={()=>help.current?.showModal()}/>
    <HomeHelp dialogRef={help}/>
    {toast&&<div className="jc-toast" role="status"><Icon name="check" size={18}/><span>{toast}</span><button type="button" onClick={()=>setToast('')} aria-label="Đóng thông báo"><Icon name="close" size={16}/></button></div>}
  </div>;
}
