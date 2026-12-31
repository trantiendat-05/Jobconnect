import { chromium } from 'playwright-core';
import { existsSync, mkdirSync, writeFileSync } from 'node:fs';
import assert from 'node:assert/strict';

// Read-only UI review: invalid forms must never send account creation requests.
const base='http://127.0.0.1:5173';
const folder='test-results/registration';
mkdirSync(folder,{recursive:true});
mkdirSync('test-results/auth-mascot',{recursive:true});
const executablePath=process.env.CHROME_PATH||['C:/Program Files/Google/Chrome/Application/chrome.exe','C:/Program Files (x86)/Microsoft/Edge/Application/msedge.exe'].find(existsSync);
assert.ok(executablePath,'Chrome or Edge is required');
const browser=await chromium.launch({executablePath,headless:true});
const checks=[],errors=[],writes=[];
try{
  const page=await browser.newPage({viewport:{width:1440,height:1000}});
  page.on('pageerror',error=>errors.push(error.message));
  // Safety guard: this review cannot create business data even if validation regresses.
  await page.route('**/api/v1/**',async route=>{
    if(!['GET','HEAD','OPTIONS'].includes(route.request().method())){writes.push(route.request().method()+' '+new URL(route.request().url()).pathname);await route.abort();return}
    await route.continue();
  });
  const visit=async path=>{await page.goto(base+path);await page.waitForLoadState('networkidle')};
  const headerLinks=()=>page.locator('.jc-site-header').evaluate(header=>[...header.querySelectorAll('a')].map(link=>({text:link.textContent.trim(),href:link.getAttribute('href')})));
  await visit('/');
  const homeHeader=await headerLinks();
  for(const [name,path] of [['login','/login'],['candidate','/register/candidate'],['employer','/register/employer']]){
    await visit(path);
    assert.deepEqual(await headerLinks(),homeHeader,'Header must match Home at '+path);
    const image=page.locator('.ja-mascot img');
    await image.waitFor();await page.waitForFunction(()=>{const image=document.querySelector('.ja-mascot img');return image?.complete&&image.naturalWidth>0});
    assert.equal((await page.locator('.ja-mascot').innerText()).trim(),'','Mascot column must have no visible copy');
    assert.doesNotMatch(await page.locator('body').innerText(),/72 byte|UTF-8/,'Password implementation hint must not appear');
    await page.emulateMedia({reducedMotion:'no-preference'});assert.equal(await image.evaluate(element=>getComputedStyle(element).animationName),'ja-mascot-float');
    await page.emulateMedia({reducedMotion:'reduce'});assert.equal(await image.evaluate(element=>getComputedStyle(element).animationName),'none');
    for(const width of [1440,768,390,360]){
      await page.setViewportSize({width,height:1000});
      assert.ok(await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth+1),'Auth overflow '+name+' '+width);
      const mascot=await page.locator('.ja-mascot').boundingBox(),card=await page.locator('.jr-card').boundingBox();
      assert.ok(mascot.x>=0&&mascot.x+mascot.width<=width&&card.x>=0&&card.x+card.width<=width,'Mascot and form must fit '+name+' '+width);
      if(width>750)assert.ok(mascot.x+mascot.width<=card.x,'Mascot must stay left of the form');else assert.ok(mascot.y+mascot.height<=card.y,'Mascot must sit above the form on mobile');
      await page.screenshot({path:`test-results/auth-mascot/${name}-${width}.png`,fullPage:true});
    }
    checks.push(name+' text-free mascot column, loaded image, responsive layout and reduced-motion support');
    await page.setViewportSize({width:1440,height:1000});await page.emulateMedia({reducedMotion:'no-preference'});
  }
  await visit('/login');
  assert.equal(await page.locator('.jr-login-card .auth-switch').count(),1);
  assert.equal(await page.locator('.jr-login-card .auth-switch').innerText(),'Bạn chưa có tài khoản? Đăng ký ngay');
  assert.equal(await page.locator('.jr-login-card').getByText('Dành cho Ứng viên, Nhà tuyển dụng và Quản trị viên.',{exact:true}).count(),0);
  await page.locator('.jr-login-card').getByRole('link',{name:'JobConnect — Về trang chủ',exact:true}).waitFor();
  await page.locator('.auth-switch').getByRole('link',{name:'Đăng ký ngay',exact:true}).click();
  await page.waitForURL('**/register/candidate');
  await page.getByRole('heading',{name:'Đăng ký ứng viên',exact:true}).waitFor();
  assert.equal(await page.locator('form a[href="/register/employer"]').count(),0);
  await page.locator('.jc-employer-link').click();await page.waitForURL('**/register/employer');
  await page.getByRole('heading',{name:'Đăng ký nhà tuyển dụng',exact:true}).waitFor();
  assert.equal(await page.locator('.jc-auth-links .jc-register').getAttribute('href'),'/register/candidate');
  assert.deepEqual(await headerLinks(),homeHeader);
  checks.push('Separate candidate/business registration retains the same Home header after navigation');
  for(const role of ['candidate','employer']){
    await visit('/register/'+role);
    await page.getByLabel(role==='employer'?'Họ và tên người liên hệ':'Họ và tên',{exact:true}).fill('Người kiểm tra');
    await page.getByLabel(role==='employer'?'Email làm việc':'Email',{exact:true}).fill('validation@example.test');
    const password=page.getByLabel('Mật khẩu',{exact:true});
    await password.fill('Validation-only-password');
    await page.getByRole('button',{name:'Hiện mật khẩu',exact:true}).click();assert.equal(await password.getAttribute('type'),'text');
    await page.getByRole('button',{name:'Ẩn mật khẩu',exact:true}).click();assert.equal(await password.getAttribute('type'),'password');
    await page.getByLabel('Xác nhận mật khẩu',{exact:true}).fill('Different-password');
    await page.locator('button[type=submit]').click();await page.getByRole('alert').filter({hasText:'Mật khẩu xác nhận chưa trùng khớp.'}).waitFor();
    assert.equal(writes.length,0);
    checks.push(role+' password visibility and confirmation validation');
    await visit('/register/'+role);
    for(const width of [1440,768,390,360]){
      await page.setViewportSize({width,height:1000});
      assert.ok(await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth+1),'Horizontal overflow '+role+' '+width);
      const header=await page.locator('.jc-site-header').boundingBox();assert.ok(header.width<=width);
      if(width<=900){
        const toggle=page.getByRole('button',{name:'Mở menu',exact:true});const box=await toggle.boundingBox();assert.ok(box&&box.x>=0&&box.x+box.width<=width,'Mobile menu must be within the viewport');
        await toggle.click();const entry=page.locator('.jc-mobile-employer');await entry.waitFor({state:'visible'});assert.equal(await entry.getAttribute('href'),'/register/employer');assert.equal((await entry.innerText()).trim(),'Dành cho doanh nghiệp');
        await page.getByRole('button',{name:'Đóng menu',exact:true}).click();
      }
      await page.screenshot({path:`${folder}/${role}-${width}.png`,fullPage:true});
    }
    checks.push(role+' desktop/tablet/mobile layouts and usable mobile menu');
    await page.setViewportSize({width:1440,height:1000});
  }
  assert.deepEqual(writes,[]);assert.deepEqual(errors,[]);
  checks.push('No business-data writes or browser runtime errors');
  console.log(JSON.stringify({status:'PASS',checks},null,2));
}finally{writeFileSync(folder+'/review.json',JSON.stringify({checks,errors,writes},null,2));await browser.close()}
