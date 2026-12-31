import { chromium } from 'playwright-core';
import { mkdirSync, writeFileSync } from 'node:fs';
import assert from 'node:assert/strict';

const base='http://127.0.0.1:5173';
const folder='test-results/job-detail-redesign';mkdirSync(folder,{recursive:true});
const browser=await chromium.launch({executablePath:process.env.CHROME_PATH||'C:/Program Files/Google/Chrome/Application/chrome.exe',headless:true});
const checks=[],errors=[],network=[],writes=[];
const missingId='00000000-0000-0000-0000-000000000000';
try{
  const context=await browser.newContext({viewport:{width:1440,height:1100}});
  await context.route('**/api/v1/**',async route=>{if(route.request().method()!=='GET'){writes.push(route.request().method()+' '+new URL(route.request().url()).pathname);await route.abort()}else await route.continue()});
  const page=await context.newPage();page.setDefaultTimeout(25000);
  page.on('pageerror',error=>errors.push(error.message));page.on('console',message=>{if(message.type()==='error'&&!message.location().url.includes(missingId))errors.push({text:message.text(),url:message.location().url})});
  page.on('response',response=>{if(response.url().startsWith(base)&&response.status()>=400&&!response.url().includes(missingId))network.push({path:new URL(response.url()).pathname,status:response.status()})});
  const go=async path=>{await page.goto(base+path);await page.locator('.jc-site-header').waitFor()};
  const waitDetail=async id=>{await page.waitForURL('**/jobs/'+id);await page.locator('#jd-title').waitFor();assert.equal(await page.locator('.jc-site-header').count(),1)};
  const hitCard=async(selector,region)=>{
    const card=page.locator(selector).first();await card.waitFor();await card.scrollIntoViewIfNeeded();const href=await card.locator('.jc-job-card-title-link').getAttribute('href');const id=href.split('/').pop();
    const target=region==='padding'?card:card.locator(region);const box=await target.boundingBox();assert.ok(box);
    await page.mouse.click(box.x+(region==='padding'?7:box.width/2),box.y+(region==='padding'?7:box.height/2));await waitDetail(id);return id;
  };
  const report=text=>{checks.push(text);console.log('PASS: '+text)};

  for(const [name,region] of [['padding','padding'],['logo','.jc-company-avatar'],['company name','.jc-job-company'],['salary','.jc-job-salary'],['location','.jc-job-card-meta>span:first-child'],['workplace','.jc-job-workplace'],['employment','.jc-job-card-foot>span'],['deadline','.jc-job-card-foot time']]){await go('/');await hitCard('.jc-job-card:not(.jc-skeleton)',region);report('Home card '+name+' opens the correct job detail')}
  await go('/jobs');await page.locator('.jc-results-grid .jc-job-card:not(.jc-skeleton)').first().waitFor();const jobId=await hitCard('.jc-results-grid .jc-job-card','.jc-job-salary');
  const job=await(await page.request.get(base+'/api/v1/jobs/'+jobId)).json();
  assert.equal(await page.locator('#jd-title').innerText(),job.title);assert.equal(await page.locator('.jd-company-name').innerText(),job.companyName);assert.equal(await page.locator('#jd-description .jd-prose').innerText(),job.description);
  if(job.requirements)assert.equal(await page.locator('#jd-requirements .jd-prose').innerText(),job.requirements);
  if(job.benefits)assert.equal(await page.locator('#jd-benefits .jd-prose').innerText(),job.benefits);
  await page.locator('.jd-side-company a').waitFor();await page.evaluate(()=>document.fonts.ready);await page.screenshot({path:folder+'/desktop-top.png'});await page.screenshot({path:folder+'/desktop.png',fullPage:true});
  report('Jobs results card opens a detail page with actual title, company, description, requirements and benefits');
  assert.equal(await page.locator('.jd-summary .jd-deadline strong').innerText(),new Date(job.expiresAt).toLocaleDateString('vi-VN'));
  if(job.requirements){await page.locator('.jd-section-nav a[href="#jd-requirements"]').click();const box=await page.locator('#jd-requirements h2').boundingBox();assert.ok(box.y>=79)}
  report('Actual application deadline and in-page section navigation display correctly');

  await go('/jobs');const card=page.locator('.jc-results-grid .jc-job-card:not(.jc-skeleton)').first();await card.waitFor();const keyboardId=(await card.locator('.jc-job-card-title-link').getAttribute('href')).split('/').pop();await card.locator('.jc-job-card-title-link').focus();await page.keyboard.press('Enter');await waitDetail(keyboardId);report('Keyboard Enter on the card title keeps native link navigation');
  await go('/jobs');const overlay=page.locator('.jc-results-grid .jc-job-card-hitarea').first();await overlay.waitFor();const newTab=context.waitForEvent('page');await overlay.click({modifiers:['Control']});const opened=await newTab;await opened.waitForLoadState('domcontentloaded');assert.match(opened.url(),/\/jobs\/[0-9a-f-]+$/);await opened.close();report('Ctrl-click on a card opens its native detail link in a new tab');

  await go('/');await page.locator('.jc-save-job').first().waitFor();await page.locator('.jc-save-job').first().click();await page.waitForURL('**/login');report('Heart button retains its own action and redirects Guest to login');
  await go('/jobs/'+jobId);await page.locator('#jd-title').waitFor();await page.locator('.jd-action-buttons .jd-save').click();await page.waitForURL('**/login');
  await go('/jobs/'+jobId);await page.locator('#jd-title').waitFor();await page.locator('.jd-action-buttons .jd-apply').click();await page.waitForURL('**/login');report('Detail save and application buttons require Guest login without writing database data');

  await go('/companies/'+job.companyId);await page.locator('.jc-company-jobs-grid .jc-job-card:not(.jc-skeleton)').first().waitFor();await hitCard('.jc-company-jobs-grid .jc-job-card','.jc-job-card-foot');report('Company page job cards also navigate from their entire footer area');
  await go('/jobs/'+jobId);await page.locator('#jd-title').waitFor();await page.locator('.jd-company-name').click();await page.waitForURL('**/companies/'+job.companyId);await page.locator('.jc-company-profile-name h1').waitFor();report('Company navigation is available explicitly on the job detail page');

  await go('/jobs/'+jobId);await page.locator('.jd-related-grid .jc-job-card').first().waitFor();const nextId=await hitCard('.jd-related-grid .jc-job-card','padding');assert.notEqual(nextId,jobId);await page.waitForFunction(()=>scrollY<10);report('Related cards load another real job and return the viewport to the detail heading');

  await go('/jobs/'+missingId);await page.getByRole('heading',{level:1,name:'Tin tuyển dụng hiện không khả dụng',exact:true}).waitFor();assert.equal(await page.locator('.jd-apply').count(),0);await page.getByRole('link',{name:'Khám phá việc làm',exact:true}).click();await page.waitForURL('**/jobs');report('Actual Backend 404 displays a recoverable unavailable page without an apply button');

  for(const width of [1024,768,390,360]){await page.setViewportSize({width,height:950});await go('/jobs/'+jobId);await page.locator('#jd-title').waitFor();await page.locator('.jd-side-company a').waitFor();assert.ok(await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth+1),'Overflow '+width);await page.screenshot({path:folder+`/width-${width}.png`});if(width<=600){const bar=await page.locator('.jd-mobile-actions').boundingBox();assert.ok(bar&&bar.y+bar.height<=951);await page.getByRole('button',{name:'Ứng tuyển trên thanh công cụ',exact:true}).click();await page.waitForURL('**/login')}report(`Detail responsive at ${width}px`+(width<=600?' with working fixed application bar':''))}
  assert.deepEqual(writes,[]);assert.deepEqual(errors,[]);assert.deepEqual(network,[]);report('No database write requests, unexpected browser errors or failed resources');
  const result={status:'PASS',checks};writeFileSync(folder+'/checks.json',JSON.stringify(result,null,2));console.log(JSON.stringify(result,null,2));
}catch(error){const result={status:'FAIL',message:error.message,checks,errors,network,writes};writeFileSync(folder+'/checks.json',JSON.stringify(result,null,2));console.error(JSON.stringify(result,null,2));process.exitCode=1}finally{await browser.close()}
