import assert from 'node:assert/strict';
import { mkdirSync } from 'node:fs';

export async function reviewDashboardLayout(page,role,base,visit,report){
  mkdirSync('test-results/saas-dashboard',{recursive:true});
  await page.setViewportSize({width:1440,height:1000});
  await page.evaluate(()=>localStorage.removeItem('jc.dashboard.sidebar'));
  await visit(page,'/'+role);
  assert.equal(await page.locator('.jc-site-header,.jc-site-footer').count(),0,'Public chrome must not be rendered in dashboards');
  const sidebar=page.locator('.ds-sidebar'),topbar=page.locator('.ds-topbar');
  let box=await sidebar.boundingBox();assert.equal(box.x,0);assert.equal(box.y,0);assert.equal(box.width,256);assert.equal(box.height,1000);assert.equal((await topbar.boundingBox()).height,64);
  assert.equal(await page.locator('.ds-content').evaluate(node=>getComputedStyle(node).padding),'24px');
  assert.equal(await page.locator('.ds-navigation .ds-nav-link').count(),role==='employer'?6:8);
  assert.equal(await page.locator('.ds-navigation .ds-nav-link.active').count(),1);
  await page.screenshot({path:`test-results/saas-dashboard/${role}-desktop.png`,fullPage:true});
  await page.getByRole('button',{name:'Thu gọn thanh bên',exact:true}).click();await page.waitForFunction(()=>Math.round(document.querySelector('.ds-sidebar').getBoundingClientRect().width)===72);
  await page.locator('.ds-nav-link').first().focus();await page.getByRole('tooltip').filter({hasText:'Tổng quan'}).waitFor();
  await page.screenshot({path:`test-results/saas-dashboard/${role}-collapsed.png`});
  await page.reload();await page.waitForLoadState('networkidle');assert.equal((await sidebar.boundingBox()).width,72);
  await page.getByRole('button',{name:'Mở rộng thanh bên',exact:true}).click();await page.waitForFunction(()=>Math.round(document.querySelector('.ds-sidebar').getBoundingClientRect().width)===256);
  await page.getByRole('button',{name:'Mở menu tài khoản',exact:false}).focus();await page.keyboard.press('ArrowDown');await page.locator('.ds-account-menu[role=menu]').waitFor();await page.keyboard.press('End');assert.equal(await page.evaluate(()=>document.activeElement.textContent.trim()),'Đăng xuất');await page.keyboard.press('Escape');await page.locator('.ds-account-menu').waitFor({state:'hidden'});
  await page.evaluate(()=>window.scrollTo(0,document.body.scrollHeight));assert.equal((await topbar.boundingBox()).y,0);assert.equal((await sidebar.boundingBox()).y,0);await page.evaluate(()=>window.scrollTo(0,0));
  await page.setViewportSize({width:1024,height:900});await page.evaluate(()=>localStorage.removeItem('jc.dashboard.sidebar'));await page.reload();await page.waitForLoadState('networkidle');assert.equal((await sidebar.boundingBox()).width,72,'Tablet defaults to compact navigation');
  for(const width of [390,320]){
    await page.setViewportSize({width,height:950});await page.getByRole('button',{name:'Mở menu điều hướng',exact:true}).waitFor();
    assert.equal(await sidebar.getAttribute('aria-hidden'),'true');await page.waitForFunction(()=>Math.round(document.querySelector('.ds-content').getBoundingClientRect().x)===0);
    await page.getByRole('button',{name:'Mở menu điều hướng',exact:true}).click();await page.waitForFunction(()=>document.body.style.overflow==='hidden'&&Math.round(document.querySelector('.ds-sidebar').getBoundingClientRect().x)===0);assert.equal(await sidebar.getAttribute('aria-modal'),'true');
    const first=sidebar.locator('a[href]').first();await first.focus();await page.keyboard.press('Shift+Tab');assert.equal(await page.evaluate(()=>document.querySelector('.ds-sidebar').contains(document.activeElement)),true);
    await page.screenshot({path:`test-results/saas-dashboard/${role}-drawer-${width}.png`});
    await page.keyboard.press('Escape');await page.waitForFunction(()=>document.querySelector('.ds-sidebar').getAttribute('aria-hidden')==='true');
    await page.getByRole('button',{name:'Mở menu điều hướng',exact:true}).click();await page.locator('.ds-overlay').click({position:{x:width-3,y:120}});await page.waitForFunction(()=>document.querySelector('.ds-sidebar').getAttribute('aria-hidden')==='true');
    await page.getByRole('button',{name:'Mở menu điều hướng',exact:true}).click();await page.locator(`.ds-navigation a[href="/${role}/notifications"]`).click();await page.waitForURL(base+'/'+role+'/notifications');await page.waitForFunction(()=>document.querySelector('.ds-sidebar').getAttribute('aria-hidden')==='true');assert.ok(await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth+1));
    await visit(page,'/'+role);await page.screenshot({path:`test-results/saas-dashboard/${role}-mobile-${width}.png`,fullPage:true});
  }
  await page.setViewportSize({width:1440,height:1000});await page.evaluate(()=>localStorage.removeItem('jc.dashboard.sidebar'));await visit(page,'/'+role);
  report(role+' shared SaaS shell: 256/72px, persistence, keyboard menu, fixed topbar, tablet and mobile drawer');
}
