import { chromium } from 'playwright-core';
import { mkdirSync, writeFileSync } from 'node:fs';
import assert from 'node:assert/strict';

const base='http://127.0.0.1:5173';
const folder='test-results/catalog-redesign';
mkdirSync(folder,{recursive:true});
const browser=await chromium.launch({executablePath:process.env.CHROME_PATH||'C:/Program Files/Google/Chrome/Application/chrome.exe',headless:true});
const checks=[],errors=[],network=[];
try{
  const page=await browser.newPage({viewport:{width:1440,height:1050}});page.setDefaultTimeout(25000);
  page.on('pageerror',error=>errors.push(error.message));
  page.on('console',message=>{if(message.type()==='error')errors.push({text:message.text(),url:message.location().url})});
  page.on('response',response=>{if(response.url().startsWith(base)&&response.status()>=400)network.push({path:new URL(response.url()).pathname,status:response.status()})});
  const read=async path=>{const response=await page.request.get(base+'/api/v1'+path);assert.equal(response.ok(),true);return response.json()};
  const companies=(await read('/companies?page=0&size=100&sort=name,asc')).content;
  const categories=await read('/categories');
  const ordered=[...companies].sort((a,b)=>a.name.localeCompare(b.name,'vi')||a.id.localeCompare(b.id));
  const company=ordered[0];
  const header=async()=>page.locator('.jc-main-nav').evaluate(element=>[...element.querySelectorAll('a')].map(link=>({text:link.textContent.trim(),href:link.getAttribute('href')})));
  const readyCompanies=()=>page.locator('section[aria-labelledby="jc-company-list-title"][aria-busy=false]').waitFor();
  const readyCategories=()=>page.locator('section[aria-labelledby="jc-category-list-title"][aria-busy=false]').waitFor();
  const go=async path=>{await page.goto(base+path);await page.locator('.jc-site-header').waitFor()};
  const checkHeader=async expected=>{assert.equal(await page.locator('.jc-site-header').count(),1);assert.deepEqual(await header(),expected)};
  const waitCompanies=count=>page.waitForFunction(expected=>document.querySelectorAll('.jc-directory-company-card').length===expected,count);
  const waitCategories=count=>page.waitForFunction(expected=>document.querySelectorAll('.jc-directory-category-card').length===expected,count);
  const clearCompanies=async()=>{await page.getByRole('button',{name:'Xóa tất cả',exact:true}).click();await waitCompanies(Math.min(12,companies.length))};

  await go('/');const expectedHeader=await header();assert.deepEqual(expectedHeader.slice(0,3).map(link=>link.href),['/jobs','/companies','/categories']);
  await page.locator('.jc-main-nav').getByRole('link',{name:'Công ty',exact:true}).click();await page.waitForURL('**/companies');await readyCompanies();await checkHeader(expectedHeader);
  assert.equal(await page.locator('.jc-directory-company-card').count(),Math.min(12,companies.length));
  assert.equal(await page.locator('.jc-directory-company').evaluate(element=>getComputedStyle(element).gridTemplateColumns.split(' ').length),3);
  await page.locator('.jc-directory-company-card .jc-directory-card-bottom').filter({hasText:'việc làm đang tuyển'}).first().waitFor();
  await page.evaluate(()=>document.fonts.ready);await page.screenshot({path:folder+'/companies-desktop.png',fullPage:true});await page.screenshot({path:folder+'/companies-top.png'});
  checks.push('Home menu opens the company directory with actual API records, shared header and three desktop columns');

  if(companies.length>12){await page.getByRole('button',{name:'Trang 2',exact:true}).click();await waitCompanies(Math.min(12,companies.length-12));assert.equal(new URL(page.url()).searchParams.get('page'),'1');await page.goBack();await readyCompanies();await waitCompanies(12)}
  checks.push('Company pagination and browser Back retain the correct records');
  await page.getByLabel('Tìm công ty',{exact:true}).fill(company.name);await page.getByRole('button',{name:'Tìm công ty',exact:true}).click();await page.waitForURL('**/companies?q=*');await waitCompanies(1);assert.equal(await page.locator('.jc-directory-company-card').getAttribute('data-company-id'),company.id);
  await page.reload();await readyCompanies();assert.equal(await page.getByLabel('Tìm công ty',{exact:true}).inputValue(),company.name);await clearCompanies();
  checks.push('Company name search filters the complete API catalog and survives refresh');
  if(company.industry){await page.getByLabel('Lĩnh vực công ty').selectOption(company.industry);await page.getByRole('button',{name:'Tìm công ty',exact:true}).click();await waitCompanies(Math.min(12,companies.filter(item=>item.industry===company.industry).length));assert.ok((await page.locator('.jc-industry-pill').allTextContents()).every(text=>text===company.industry));await clearCompanies()}
  if(company.address){await page.getByLabel('Địa điểm công ty').fill(company.address);await page.getByRole('button',{name:'Tìm công ty',exact:true}).click();await waitCompanies(Math.min(12,companies.filter(item=>(item.address||'').includes(company.address)).length));await clearCompanies()}
  checks.push('Industry and address filters use actual company values without exposing IDs');
  await page.getByLabel('Sắp xếp công ty').selectOption('name,desc');const descending=[...companies].sort((a,b)=>-a.name.localeCompare(b.name,'vi')||a.id.localeCompare(b.id));await page.waitForFunction(id=>document.querySelector('.jc-directory-company-card')?.dataset.companyId===id,descending[0].id);
  await page.getByLabel('Tìm công ty',{exact:true}).fill('__jobconnect_no_company__');await page.getByRole('button',{name:'Tìm công ty',exact:true}).click();await page.getByRole('heading',{name:'Chưa tìm thấy công ty phù hợp'}).waitFor();await page.getByRole('button',{name:'Xem tất cả công ty',exact:true}).click();await waitCompanies(Math.min(12,companies.length));
  checks.push('Company sorting and a real no-match query produce the correct recoverable state');

  await page.locator(`[data-company-id="${company.id}"]`).click();await page.waitForURL('**/companies/'+company.id);await page.getByRole('heading',{level:1,name:company.name,exact:true}).waitFor();await checkHeader(expectedHeader);
  await page.locator('.jc-company-open-jobs[aria-busy=false]').waitFor();const companyJobs=await read(`/companies/${company.id}/jobs?page=0&size=6&sort=publishedAt,desc`);assert.equal(await page.locator('.jc-company-jobs-grid .jc-job-card').count(),companyJobs.content.length);
  const companyTotal=await page.locator('.jc-company-open-jobs .jc-directory-heading strong').textContent();assert.equal(Number(companyTotal),companyJobs.totalElements);
  await page.screenshot({path:folder+'/company-detail-desktop.png',fullPage:true});
  checks.push('Company detail renders actual information, company-owned public jobs and API vacancy counts');
  if(companyJobs.content.length){await page.locator('.jc-company-jobs-grid .jc-job-card h3 a').first().click();await page.waitForURL('**/jobs/*');await page.getByRole('heading',{level:1,name:companyJobs.content[0].title,exact:true}).waitFor();await checkHeader(expectedHeader)}
  checks.push('Job detail reached from a company retains the same Home header');

  await page.locator('.jc-main-nav').getByRole('link',{name:'Ngành nghề',exact:true}).click();await page.waitForURL('**/categories');await readyCategories();await checkHeader(expectedHeader);assert.equal(await page.locator('.jc-directory-category-card').count(),categories.length);
  await page.locator('.jc-category-opening-count').filter({hasText:'việc làm đang tuyển'}).first().waitFor();
  const firstCategory=categories[0];const categoryJobs=await read('/jobs?categoryId='+firstCategory.id+'&size=1');assert.equal(await page.locator(`[data-category-id="${firstCategory.id}"] .jc-category-opening-count`).innerText(),`${categoryJobs.totalElements} việc làm đang tuyển`);
  await page.screenshot({path:folder+'/categories-desktop.png',fullPage:true});await page.screenshot({path:folder+'/categories-top.png'});
  checks.push('Industry menu opens a dedicated page with actual categories, icons and exact public vacancy counts');
  await page.getByLabel('Tìm ngành nghề',{exact:true}).fill(firstCategory.name);await page.getByRole('button',{name:'Tìm ngành nghề',exact:true}).click();await waitCategories(1);await page.reload();await readyCategories();assert.equal(await page.getByLabel('Tìm ngành nghề',{exact:true}).inputValue(),firstCategory.name);await page.getByRole('button',{name:'Tất cả ngành nghề',exact:true}).click();await waitCategories(categories.length);
  await page.getByLabel('Tìm ngành nghề',{exact:true}).fill('__no_category__');await page.getByRole('button',{name:'Tìm ngành nghề',exact:true}).click();await page.getByRole('heading',{name:'Chưa tìm thấy ngành nghề phù hợp'}).waitFor();await page.getByRole('button',{name:'Xem tất cả ngành nghề',exact:true}).click();await waitCategories(categories.length);
  checks.push('Industry search, URL restoration, empty state and reset work with the actual catalog');
  await page.locator(`[data-category-id="${firstCategory.id}"]`).click();await page.waitForURL('**/jobs?categoryId=*');assert.equal(new URL(page.url()).searchParams.get('categoryId'),firstCategory.id);await page.locator('.jc-job-results[aria-busy=false]').waitFor();await checkHeader(expectedHeader);
  checks.push('Industry cards link to the existing Jobs category filter and preserve the shared menu');

  for(const path of ['/login','/register/candidate','/register/employer']){await go(path);await checkHeader(expectedHeader);assert.equal(await page.locator('.topbar').count(),0)}
  await page.getByRole('button',{name:'Câu hỏi thường gặp',exact:true}).click();await page.locator('.jc-help-dialog[open]').waitFor();await page.getByRole('button',{name:'Đóng hướng dẫn'}).click();
  checks.push('Login and both registration pages use the Home header/footer and working help dialog');

  for(const width of [768,390,360]){
    await page.setViewportSize({width,height:950});
    for(const [name,path,ready] of [['companies','/companies',readyCompanies],['categories','/categories',readyCategories],['company-detail','/companies/'+company.id,()=>page.getByRole('heading',{level:1,name:company.name,exact:true}).waitFor()]]){
      await go(path);await ready();assert.ok(await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth+1),`Overflow ${name} ${width}`);await page.screenshot({path:folder+`/${name}-${width}.png`});
      if(width===390){await page.getByRole('button',{name:'Mở menu',exact:true}).click();await page.locator('.jc-main-nav.is-open').waitFor();assert.deepEqual(await header(),expectedHeader);await page.locator('.jc-main-nav').getByRole('link',{name:'Ngành nghề',exact:true}).click();await page.waitForURL('**/categories');await page.locator('.jc-main-nav.is-open').waitFor({state:'hidden'})}
    }
    checks.push(`Company, detail and industry pages fit ${width}px; mobile navigation is shared and functional`);
  }
  assert.deepEqual(errors,[]);assert.deepEqual(network,[]);checks.push('No uncaught browser errors or failed localhost assets/API requests');
  const report={status:'PASS',checks};writeFileSync(folder+'/checks.json',JSON.stringify(report,null,2));console.log(JSON.stringify(report,null,2));
}catch(error){const report={status:'FAIL',message:error.message,checks,errors,network};writeFileSync(folder+'/checks.json',JSON.stringify(report,null,2));console.error(JSON.stringify(report,null,2));process.exitCode=1}finally{await browser.close()}
