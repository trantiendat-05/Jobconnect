import { chromium } from '../../../frontend/node_modules/playwright-core/index.mjs';
import { existsSync, mkdirSync, writeFileSync } from 'node:fs';
import assert from 'node:assert/strict';
const website=process.env.JOBCONNECT_DEMO_WEBSITE||'http://127.0.0.1:5173';
assert.ok(['http://127.0.0.1:5173','http://localhost:5173'].includes(website),'Verification is restricted to localhost');
const executable=process.env.JOBCONNECT_BROWSER||['C:/Program Files/Google/Chrome/Application/chrome.exe','C:/Program Files (x86)/Microsoft/Edge/Application/msedge.exe'].find(existsSync);
const password='JobConnect-Demo-2026!';
const browser=await chromium.launch({executablePath:executable,headless:true});
const checks=[];
const passed=name=>{checks.push({name,status:'PASS'});console.log('DEMO CHECK PASS: '+name)};
try{
 const guest=await browser.newPage();await guest.goto(website+'/jobs');await guest.getByRole('heading',{name:/Tìm công việc phù hợp/}).waitFor();await guest.locator('.job-card').first().waitFor();const jobs=await (await fetch(website+'/api/v1/jobs?size=100')).json();assert.ok(jobs.totalElements>=70);assert.ok(jobs.content.some(j=>j.companyName?.includes('Mây Lụa')));passed('Public real API and website show seeded jobs');
 await guest.goto(website+'/companies');await guest.getByRole('heading',{name:'Công ty Công nghệ Mây Lụa',exact:true}).waitFor();passed('Public company list includes seeded companies');
 for(const [role,email] of [['ADMIN','admin@demo.jobconnect.test'],['EMPLOYER','employer01@demo.jobconnect.test'],['CANDIDATE','candidate01@demo.jobconnect.test']]){
  const context=await browser.newContext();const page=await context.newPage();page.setDefaultTimeout(20000);page.setDefaultNavigationTimeout(30000);let token;
  try{
   await page.goto(website+'/login');await page.getByLabel('Email',{exact:true}).fill(email);await page.getByLabel('Mật khẩu',{exact:true}).fill(password);await page.getByRole('button',{name:'Đăng nhập',exact:true}).click();await page.waitForURL(website+'/'+role.toLowerCase());
   token=await page.evaluate(()=>({accessToken:localStorage.getItem('jc.access'),refreshToken:localStorage.getItem('jc.refresh')}));
   const me=await fetch(website+'/api/v1/users/me',{headers:{Authorization:'Bearer '+token.accessToken}});assert.equal(me.status,200);assert.equal((await me.json()).role,role);passed(role+' demo account browser login');
   const routes=role==='ADMIN'?['/admin/users','/admin/companies','/admin/jobs','/admin/applications','/admin/notifications']:role==='EMPLOYER'?['/employer/company','/employer/jobs','/employer/applications','/employer/notifications']:['/candidate/profile','/candidate/skills','/candidate/resumes','/candidate/applications','/candidate/saved','/candidate/notifications'];
   for(const route of routes){console.log('DEMO ROUTE: '+route);await page.goto(website+route,{waitUntil:'domcontentloaded'});await page.locator('.portal-main').waitFor();await page.locator('.portal-main .loading').waitFor({state:'hidden'});assert.ok(!page.url().endsWith('/login'));assert.equal(await page.getByText('Không thể hoàn tất yêu cầu',{exact:true}).count(),0,'Seeded route failed: '+route)}
   if(role==='ADMIN'){const r=await fetch(website+'/api/v1/admin/applications?size=100',{headers:{Authorization:'Bearer '+token.accessToken}});assert.equal(r.status,200);assert.ok((await r.json()).totalElements>=60)}
   if(role==='CANDIDATE'){const r=await fetch(website+'/api/v1/candidates/me/resumes',{headers:{Authorization:'Bearer '+token.accessToken}});const resumes=await r.json();assert.equal(r.status,200);assert.ok(resumes.length>=1);const cv=await fetch(website+'/api/v1/candidates/me/resumes/'+resumes[0].id+'/download',{headers:{Authorization:'Bearer '+token.accessToken}});assert.equal(cv.status,200);assert.equal(Buffer.from(await cv.arrayBuffer()).subarray(0,5).toString(),'%PDF-');passed('Candidate representative CV downloads through authenticated Backend API')}
   passed(role+' seeded dashboard routes');
  }finally{if(token?.refreshToken){const logout=await fetch(website+'/api/v1/auth/logout',{method:'POST',headers:{'Content-Type':'application/json',Authorization:'Bearer '+token.accessToken},body:JSON.stringify({refreshToken:token.refreshToken})});assert.equal(logout.status,204)}await context.close()}
 }
 mkdirSync('.demo-seed',{recursive:true});await guest.goto(website+'/jobs');await guest.screenshot({path:'.demo-seed/website-jobs.png',fullPage:true});
}catch(error){checks.push({name:'Demo verification',status:'FAIL',message:error.message});console.error('DEMO CHECK FAILED: '+error.message.split('\n')[0]);process.exitCode=1}
finally{mkdirSync('.demo-seed',{recursive:true});writeFileSync('.demo-seed/api-checks.json',JSON.stringify(checks,null,2));await browser.close()}
