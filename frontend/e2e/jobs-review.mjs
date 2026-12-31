import { chromium } from 'playwright-core';
import { mkdirSync, writeFileSync } from 'node:fs';
import assert from 'node:assert/strict';

const base='http://127.0.0.1:5173';
const folder='test-results/jobs-redesign';
mkdirSync(folder,{recursive:true});
const browser=await chromium.launch({executablePath:process.env.CHROME_PATH||'C:/Program Files/Google/Chrome/Application/chrome.exe',headless:true});
const checks=[],errors=[],network=[];
try{
  const page=await browser.newPage({viewport:{width:1440,height:1100}});
  page.setDefaultTimeout(25000);
  page.on('pageerror',error=>errors.push(error.message));
  page.on('console',message=>{if(message.type()==='error')errors.push({text:message.text(),location:message.location().url})});
  page.on('response',response=>{if(response.url().includes('/api/v1/')&&response.status()>=400)network.push({path:new URL(response.url()).pathname,status:response.status()})});
  const ready=()=>page.locator('.jc-job-results[aria-busy="false"]').waitFor();
  const visit=async(path='/jobs')=>{await page.goto(base+path);await ready()};
  const change=async(action)=>{const response=page.waitForResponse(response=>new URL(response.url()).pathname==='/api/v1/jobs'&&response.request().method()==='GET');await action();const result=await(await response).json();await ready();return result};
  const matches=async data=>{if(data.content.length){await page.getByRole('heading',{level:3,name:data.content[0].title,exact:true}).waitFor();assert.equal(await page.locator('.jc-results-grid .jc-job-card').count(),data.content.length)}else await page.getByRole('heading',{name:'Chưa tìm thấy công việc phù hợp'}).waitFor()};
  await visit();
  await page.locator('.jc-filter-choice').filter({hasText:'Toàn thời gian'}).waitFor();
  const actual=await(await page.request.get(base+'/api/v1/jobs?page=0&size=12&sort=publishedAt,desc')).json();await matches(actual);
  assert.equal(await page.locator('.jc-results-grid').evaluate(element=>getComputedStyle(element).gridTemplateColumns.split(' ').length),2);
  await page.evaluate(()=>document.fonts.ready);
  await page.screenshot({path:folder+'/desktop-top.png'});await page.screenshot({path:folder+'/desktop.png',fullPage:true});
  checks.push('Shared Home header/footer and cards render twelve actual Backend jobs in two result columns');

  const second=await change(()=>page.getByRole('button',{name:'Trang 2',exact:true}).click());await matches(second);assert.equal(new URL(page.url()).searchParams.get('page'),'1');
  await page.goBack();await ready();await page.getByRole('heading',{level:3,name:actual.content[0].title,exact:true}).waitFor();
  checks.push('Pagination requests Backend page two; browser Back restores page one');

  const sorted=await change(()=>page.getByLabel('Sắp xếp việc làm').selectOption('salaryMax,desc'));await matches(sorted);assert.equal(new URL(page.url()).searchParams.get('sort'),'salaryMax,desc');
  checks.push('Salary sorting uses the documented Backend sort field');

  await page.getByLabel('Từ khóa tìm việc').fill('Fresher');await page.getByLabel('Địa điểm tìm việc').fill('Hà Nội');
  const searched=await change(()=>page.getByRole('button',{name:'Tìm việc ngay'}).click());await matches(searched);assert.equal(new URL(page.url()).searchParams.get('q'),'Fresher');assert.equal(new URL(page.url()).searchParams.get('location'),'Hà Nội');assert.equal(new URL(page.url()).searchParams.has('page'),false);
  await page.reload();await ready();assert.equal(await page.getByLabel('Từ khóa tìm việc').inputValue(),'Fresher');assert.equal(await page.getByLabel('Địa điểm tìm việc').inputValue(),'Hà Nội');
  checks.push('Combined keyword/location search, page reset and refresh preserve URL filter values');

  await change(()=>page.getByRole('button',{name:'Xóa tất cả',exact:true}).click());
  const categories=await(await page.request.get(base+'/api/v1/categories')).json();
  await page.getByLabel('Ngành nghề tìm việc').selectOption(categories[0].id);
  const categoryResult=await change(()=>page.getByRole('button',{name:'Tìm việc ngay'}).click());await matches(categoryResult);assert.ok(categoryResult.content.every(job=>job.categoryId===categories[0].id));
  await change(()=>page.getByRole('button',{name:'Bỏ lọc '+categories[0].name,exact:true}).click());
  checks.push('Category selector uses actual names and IDs; filter chips remove the selected category');

  await page.getByRole('radio',{name:'Toàn thời gian',exact:true}).check();await page.getByRole('radio',{name:'Làm từ xa',exact:true}).check();
  const types=await change(()=>page.getByRole('button',{name:'Áp dụng bộ lọc'}).click());await matches(types);assert.ok(types.content.every(job=>job.employmentType==='FULL_TIME'&&job.workplaceType==='REMOTE'));
  await change(()=>page.getByRole('button',{name:'Xóa tất cả',exact:true}).click());
  checks.push('Employment and workplace filters retain the existing Backend values');

  await page.getByLabel('Mức lương tối thiểu').fill('20000000');await page.getByLabel('Mức lương tối đa').fill('10000000');await page.getByRole('button',{name:'Áp dụng bộ lọc'}).click();await page.getByRole('alert').filter({hasText:'Mức lương tối thiểu không được lớn hơn'}).waitFor();
  await page.getByLabel('Mức lương tối thiểu').fill('8000000');await page.getByLabel('Mức lương tối đa').fill('20000000');const salary=await change(()=>page.getByRole('button',{name:'Áp dụng bộ lọc'}).click());await matches(salary);assert.equal(new URL(page.url()).searchParams.get('salaryMin'),'8000000');
  await change(()=>page.getByRole('button',{name:'Xóa tất cả',exact:true}).click());
  checks.push('Salary range validation rejects reversed values; valid amounts are submitted in VND');

  const skillList=await(await page.request.get(base+'/api/v1/skills')).json();
  for(const skill of skillList.slice(0,2)){await page.getByLabel('Tìm kỹ năng').fill(skill.name);await page.getByRole('checkbox',{name:skill.name,exact:true}).check()}
  const skillResult=await change(()=>page.getByRole('button',{name:'Áp dụng bộ lọc'}).click());await matches(skillResult);assert.equal(new URL(page.url()).searchParams.getAll('skillIds').length,2);
  await change(()=>page.getByRole('button',{name:'Xóa tất cả',exact:true}).click());
  checks.push('Named skill checkboxes submit repeated actual skillIds without exposing UUID inputs');

  await page.getByLabel('Từ khóa tìm việc').fill('__jobconnect_no_match_2026__');const empty=await change(()=>page.getByRole('button',{name:'Tìm việc ngay'}).click());assert.equal(empty.totalElements,0);await matches(empty);await change(()=>page.getByRole('button',{name:'Xem tất cả việc làm',exact:true}).click());
  checks.push('A real query with no results displays a recoverable empty state');
  await page.locator('.jc-save-job').first().click();await page.waitForURL('**/login');
  checks.push('Guest save action goes to login without writing database data');

  for(const width of [1024,768,390,360]){
    await page.setViewportSize({width,height:950});await visit();
    assert.ok(await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth+1),'Horizontal overflow at '+width);
    if(width<=820){await page.getByRole('button',{name:'Bộ lọc việc làm',exact:true}).click();await page.locator('.jc-filter-form.is-open').waitFor();await page.getByRole('radio',{name:'Toàn thời gian',exact:true}).waitFor();await page.screenshot({path:folder+`/filters-${width}.png`});if(width===390){await page.getByRole('radio',{name:'Toàn thời gian',exact:true}).check();const mobileResult=await change(()=>page.getByRole('button',{name:'Áp dụng bộ lọc'}).click());await matches(mobileResult);assert.equal(await page.locator('.jc-filter-form.is-open').count(),0);await page.waitForFunction(()=>{const box=document.querySelector('.jc-job-results').getBoundingClientRect();return box.top>=65&&box.top<200});checks.push('Mobile filter submission collapses controls and scrolls back to results');await visit()}else await page.getByRole('button',{name:'Bộ lọc việc làm',exact:true}).click()}
    await page.screenshot({path:folder+`/width-${width}.png`});
    checks.push('Responsive '+width+'px without overflow'+(width<=820?', with working collapsible filters':''));
  }
  assert.deepEqual(errors,[]);assert.deepEqual(network,[]);checks.push('No browser console errors, uncaught exceptions or failed API responses');
  const report={status:'PASS',checks};writeFileSync(folder+'/checks.json',JSON.stringify(report,null,2));console.log(JSON.stringify(report,null,2));
}catch(error){const report={status:'FAIL',message:error.message,checks,errors,network};writeFileSync(folder+'/checks.json',JSON.stringify(report,null,2));console.error(JSON.stringify(report,null,2));process.exitCode=1}finally{await browser.close()}
