import test, {before,after} from 'node:test';
import assert from 'node:assert/strict';
import {chromium} from 'playwright-core';

// Live localhost reads only. Guest save checks navigation without creating business data.
const base=process.env.JOBS_UI_TEST_URL||'http://localhost:5173';
let browser;
before(async()=>{browser=await chromium.launch({executablePath:process.env.CHROME_PATH||'C:/Program Files/Google/Chrome/Application/chrome.exe',headless:true});});
after(async()=>{await browser?.close();});
async function setup(t,width=1440,height=1000){
  const context=await browser.newContext({viewport:{width,height},reducedMotion:'reduce'});
  t.after(()=>context.close());
  const page=await context.newPage();
  const errors=[];
  page.on('pageerror',e=>errors.push(e.message));
  await page.goto(base+'/jobs');
  await page.locator('.jc-results-grid .jc-job-card:not(.jc-skeleton)').first().waitFor();
  return {page,errors};
}
async function settled(page){
  await page.locator('.jc-job-results').evaluate(()=>new Promise(resolve=>requestAnimationFrame(()=>requestAnimationFrame(resolve))));
  await page.locator('.jc-job-results[aria-busy=false]').waitFor();
}

test('desktop uses live jobs, sticky collapsible filters and independently clickable save/card',async t=>{
  const {page,errors}=await setup(t);
  const response=await page.request.get(base+'/api/v1/jobs?page=0&size=12&sort=publishedAt,desc');
  assert.equal(response.status(),200);
  const data=await response.json();
  assert.equal(await page.locator('.jc-results-grid .jc-job-card').count(),data.content.length);
  assert.ok((await page.locator('#jc-results-title').textContent()).length);
  assert.equal(await page.locator('.jc-filter-sidebar').evaluate(el=>getComputedStyle(el).position),'sticky');
  await page.locator('.jc-filter-group summary').first().click();
  assert.equal(await page.locator('.jc-filter-group').first().getAttribute('open'),null);
  await page.locator('.jc-filter-group summary').first().click();
  const cards=await page.locator('.jc-results-grid .jc-job-card').evaluateAll(elements=>elements.map(el=>({height:el.getBoundingClientRect().height,title:el.querySelector('h3').textContent})));
  assert.ok(cards.every(card=>card.height===cards[0].height));
  assert.ok(cards.some(card=>data.content.some(job=>job.title===card.title)));
  await page.getByRole('radio',{name:'Toàn thời gian',exact:true}).waitFor();
  await page.screenshot({path:'test-results/jobs-desktop.png',fullPage:true});
  await page.locator('.jc-results-grid .jc-save-job').first().click();
  await page.waitForURL('**/login');
  await page.goto(base+'/jobs');await settled(page);
  const href=await page.locator('.jc-results-grid .jc-job-card-hitarea').first().getAttribute('href');
  await page.locator('.jc-results-grid .jc-job-card-hitarea').first().click({position:{x:5,y:100}});
  await page.waitForURL('**'+href);
  assert.deepEqual(errors,[]);
});

test('search, per-skill chips, sort, pagination, reload and browser history stay in URL',async t=>{
  const {page,errors}=await setup(t);
  await page.getByLabel('Từ khóa tìm việc',{exact:true}).fill('Java');
  await page.getByLabel('Từ khóa tìm việc',{exact:true}).press('Enter');
  await page.waitForURL(/q=Java/);await settled(page);
  const searchUrl=page.url();
  await page.reload();await settled(page);
  assert.equal(await page.getByLabel('Từ khóa tìm việc',{exact:true}).inputValue(),'Java');
  await page.getByRole('button',{name:'Bỏ lọc Java',exact:true}).click();
  await settled(page);
  await page.goBack();await settled(page);
  assert.equal(page.url(),searchUrl);
  await page.goForward();await settled(page);
  assert.equal(await page.getByLabel('Từ khóa tìm việc',{exact:true}).inputValue(),'');
  const choices=page.locator('.jc-skill-options input');
  await choices.nth(0).check();await choices.nth(1).check();
  await page.getByRole('button',{name:'Áp dụng bộ lọc'}).click();await settled(page);
  const skills=new URL(page.url()).searchParams.getAll('skillIds');
  assert.equal(skills.length,2);
  await page.getByRole('button',{name:/^Bỏ lọc kỹ năng /}).first().click();await settled(page);
  assert.equal(new URL(page.url()).searchParams.getAll('skillIds').length,1);
  await page.getByRole('button',{name:'Xóa tất cả',exact:true}).click();await settled(page);
  await page.getByLabel('Sắp xếp việc làm').selectOption('salaryMax,desc');await settled(page);
  assert.equal(new URL(page.url()).searchParams.get('sort'),'salaryMax,desc');
  await page.getByRole('button',{name:'Trang 2',exact:true}).click();await settled(page);
  assert.equal(new URL(page.url()).searchParams.get('page'),'1');
  await page.getByRole('button',{name:'Dạng danh sách',exact:true}).click();
  await page.locator('.jc-results-grid.is-list').waitFor();
  await page.reload();await settled(page);
  assert.equal(await page.getByRole('button',{name:'Dạng danh sách',exact:true}).getAttribute('aria-pressed'),'true');
  assert.deepEqual(errors,[]);
});

test('mobile drawer, salary validation, focus, Escape and 320px layout',async t=>{
  const {page,errors}=await setup(t,390,844);
  const toggle=page.getByRole('button',{name:/^Bộ lọc/});
  await toggle.click();
  const dialog=page.getByRole('dialog',{name:'Bộ lọc',exact:true});
  await dialog.waitFor();
  assert.equal(await dialog.evaluate(el=>el.matches(':modal')),true);
  await page.getByLabel('Mức lương tối thiểu').fill('20000000');
  await page.getByLabel('Mức lương tối đa').fill('10000000');
  await page.getByRole('button',{name:'Áp dụng bộ lọc'}).click();
  await page.getByRole('alert').filter({hasText:'tối thiểu'}).waitFor();
  await page.screenshot({path:'test-results/jobs-mobile-filter.png'});
  await page.getByLabel('Mức lương tối đa').fill('30000000');
  await page.getByRole('button',{name:'Áp dụng bộ lọc'}).click();await settled(page);
  assert.equal(await dialog.isVisible(),false);
  assert.equal(new URL(page.url()).searchParams.get('salaryMin'),'20000000');
  await toggle.click();await page.keyboard.press('Escape');
  assert.equal(await toggle.evaluate(el=>el===document.activeElement),true);
  assert.equal(await page.evaluate(()=>document.body.style.overflow),'');
  await page.setViewportSize({width:320,height:700});
  assert.equal(await page.evaluate(()=>document.documentElement.scrollWidth>innerWidth),false);
  await page.screenshot({path:'test-results/jobs-mobile.png',fullPage:true});
  assert.deepEqual(errors,[]);
});

test('empty, delayed loading and network failure recover without fabricated jobs',async t=>{
  const {page,errors}=await setup(t);
  await page.getByLabel('Từ khóa tìm việc',{exact:true}).fill('JOBSCONNECT-SEARCH-NONEXISTENT-5f2a2717');
  await page.getByRole('button',{name:'Tìm việc',exact:true}).click();await settled(page);
  await page.getByRole('heading',{name:'Chưa tìm thấy công việc phù hợp'}).waitFor();
  await page.getByRole('button',{name:'Xem tất cả việc làm',exact:true}).click();await settled(page);
  const pattern='**/api/v1/jobs?**';
  await page.route(pattern,async route=>{
    if(new URL(route.request().url()).searchParams.get('size')==='12')return route.fulfill({status:503,contentType:'application/json',body:'{}'});
    return route.continue();
  });
  await page.getByLabel('Sắp xếp việc làm').selectOption('title,asc');await settled(page);
  await page.getByRole('heading',{name:'Chưa thể tải việc làm'}).waitFor();
  await page.unroute(pattern);
  await page.route(pattern,async route=>{await new Promise(resolve=>setTimeout(resolve,600));await route.continue().catch(()=>{});});
  await page.getByRole('button',{name:'Thử lại',exact:true}).click();
  await page.getByRole('status',{name:'Đang tải việc làm'}).waitFor();
  await settled(page);
  assert.ok(await page.locator('.jc-results-grid .jc-job-card').count()>0);
  assert.deepEqual(errors,[]);
});
