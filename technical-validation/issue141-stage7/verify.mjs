import assert from 'node:assert/strict'
import {readFileSync,writeFileSync,mkdirSync} from 'node:fs'
import {createRequire} from 'node:module'
import {fileURLToPath} from 'node:url'
import path from 'node:path'
import os from 'node:os'
import {createServer} from '../issue141-stage2/node_modules/vite/dist/node/index.js'
const require=createRequire(import.meta.url)
const {chromium}=require(path.join(os.homedir(),'.cache/codex-runtimes/codex-primary-runtime/dependencies/node/node_modules/playwright'))
const root=fileURLToPath(new URL('.',import.meta.url));process.chdir(root);mkdirSync('evidence',{recursive:true})
const cases=[],errors=[],violations=[],screens=[]
const history=JSON.parse(readFileSync('../issue141-stage2/evidence/wire-fixtures.json','utf8')).oldHistory
const vite=await createServer({configFile:path.join(root,'vite.config.mjs'),configLoader:'runner'});await vite.listen()
const browser=await chromium.launch({headless:true,channel:'msedge'}),origin='http://127.0.0.1:18147'
const followup=process.argv.includes('--followup')
async function check(name,action){if(followup&&!name.includes('게시판 원문 검색')&&!name.includes('완료 캐시 직접'))return;try{await action();cases.push({name,passed:true})}catch(e){cases.push({name,passed:false,failureType:e.name})}}
async function status(page,value){await page.waitForFunction(v=>document.querySelector('[data-testid="status"]').textContent===v,value)}
try{
 for(const [device,viewport] of [['desktop',{width:1280,height:960}],['mobile',{width:390,height:844}]]){
  const context=await browser.newContext({viewport});const pending=[];let requests=0
  await context.route('**/*',async route=>{
   const url=new URL(route.request().url())
   if(url.origin!==origin||url.pathname.startsWith('/api/')){violations.push('BLOCKED');return route.abort()}
   if(url.pathname==='/mock/translate'){
    requests++;const data=route.request().postDataJSON()
    if(data.mode==='pending'){pending.push({route,data});return}
    return route.fulfill({status:data.mode==='fail'?503:200,contentType:'application/json',body:JSON.stringify({scope:data.scope})})
   }
   return route.continue()
  })
  const page=await context.newPage();page.setDefaultTimeout(5000);page.on('pageerror',()=>errors.push('PAGE_ERROR'))
  await page.goto(origin);await status(page,'PENDING')
  async function release(){while(pending.length){const entry=pending.shift();await entry.route.fulfill({status:200,contentType:'application/json',body:JSON.stringify({scope:entry.data.scope})}).catch(()=>{})}}
  await check(`${device}: 4언어 긴 문구·원문 전환·가로 넘침 없음`,async()=>{
   await page.getByTestId('success').click();await status(page,'COMPLETE')
   for(const lang of ['ko','en','ja','zh-CN']){
    await page.getByTestId('language').selectOption(lang);await page.waitForFunction(l=>document.documentElement.lang===l,lang);await status(page,'COMPLETE')
    assert.ok((await page.getByTestId('post-text').first().innerText()).length>150)
    assert.equal(await page.evaluate(()=>document.documentElement.scrollWidth<=window.innerWidth+1),true)
    await page.getByTestId('toggle').click();assert.match(await page.getByTestId('post-text').first().innerText(),/^합성 게시글 원문/);await page.getByTestId('toggle').click()
    const file=`evidence/${device}-${lang}.png`;await page.screenshot({path:file,fullPage:true});screens.push(file)
   }
  })
  await check(`${device}: 대기·실패·언어 전환에도 입력·필터·페이지 유지`,async()=>{
   await page.getByTestId('draft').fill('합성 입력 메모');await page.getByTestId('filter').fill('가상원두');await page.getByTestId('next').click()
   await page.getByTestId('pending').click();await status(page,'PENDING');assert.match(await page.getByTestId('post-text').first().innerText(),/원문 3/)
   await page.getByTestId('language').selectOption('en');await page.waitForFunction(()=>document.documentElement.lang==='en')
   await page.getByTestId('fail').click();await status(page,'FAILED');await release()
   assert.equal(await page.getByTestId('draft').inputValue(),'합성 입력 메모');assert.equal(await page.getByTestId('filter').inputValue(),'가상원두');assert.equal(await page.getByTestId('page').innerText(),'2')
   assert.match(await page.getByTestId('post-text').first().innerText(),/원문 3/)
  })
  for(const field of ['language','account','store'])await check(`${device}: ${field} 전환 후 지연 응답 및 완료 캐시 비노출`,async()=>{
   await page.getByTestId('success').click();await status(page,'COMPLETE');const old=await page.getByTestId('scope').innerText()
   await page.getByTestId('pending').click();await status(page,'PENDING')
   const value=await page.getByTestId(field).inputValue();const next=field==='language'?(value==='ja'?'ko':'ja'):field==='account'?(value==='A'?'B':'A'):(value==='10'?'20':'10')
   await page.getByTestId(field).selectOption(next);await status(page,'PENDING');assert.equal(await page.getByTestId('scope').innerText(),'')
   await page.getByTestId('fail').click();await status(page,'FAILED');await release();assert.equal(await page.getByTestId('scope').innerText(),'')
   await page.getByTestId('success').click();await status(page,'COMPLETE');assert.notEqual(await page.getByTestId('scope').innerText(),old)
  })
  await check(`${device}: 게시판 원문 검색·페이지 처리와 검색 안내`,async()=>{
   await page.getByTestId('filter').fill('')
   await page.getByTestId('filter').fill('가상원두');assert.equal(await page.getByTestId('page').innerText(),'1');assert.equal(await page.locator('[data-testid="posts"] article').count(),2)
   await page.getByTestId('next').click();assert.match(await page.locator('[data-testid="posts"] h2').first().innerText(),/3/)
   await page.getByTestId('filter').fill('가상원두 1');assert.equal(await page.locator('[data-testid="posts"] article').count(),1)
   await page.getByTestId('filter').fill('deliberately');assert.equal(await page.locator('[data-testid="posts"] article').count(),0)
   assert.match(await page.getByTestId('search-guide').innerText(),/Search original text/)
  })
  if(followup)for(const field of ['language','account','store'])await check(`${device}: 완료 캐시 직접 ${field} 전환 시 비노출`,async()=>{
   await page.getByTestId('success').click();await status(page,'COMPLETE');const old=await page.getByTestId('scope').innerText()
   await page.evaluate(()=>{window.scopeHistory=[];window.scopeObserver=new MutationObserver(()=>window.scopeHistory.push(document.querySelector('[data-testid="scope"]').textContent));window.scopeObserver.observe(document.querySelector('[data-testid="scope"]'),{childList:true,characterData:true,subtree:true})})
   const value=await page.getByTestId(field).inputValue();const next=field==='language'?(value==='ja'?'ko':'ja'):field==='account'?(value==='A'?'B':'A'):(value==='10'?'20':'10')
   await page.getByTestId(field).selectOption(next)
   await page.waitForFunction(previous=>document.querySelector('[data-testid="scope"]').textContent!==previous&&document.querySelector('[data-testid="status"]').textContent==='COMPLETE',old)
   const seen=await page.evaluate(()=>{window.scopeObserver.disconnect();return window.scopeHistory});assert.ok(!seen.includes(old))
  })
  await check(`${device}: 품목 원문 검색·정렬·중복·저장과 번역명 보조 표시`,async()=>{
   const items=page.getByTestId('items');assert.equal(await items.locator('strong').first().innerText(),'가상원두 A');assert.equal(await items.locator('small').first().innerText(),'ZZZ 보조 이름')
   await page.getByTestId('item-query').fill('AAA');assert.equal(await items.locator('li').count(),0)
   await page.getByTestId('item-query').fill('가상원두 B');assert.equal(await items.locator('li').count(),1)
   await page.getByTestId('item-draft').fill('가상원두 B');await page.getByTestId('item-save').click();assert.equal(await page.getByTestId('duplicate').innerText(),'DUPLICATE')
   await page.getByTestId('item-draft').fill('원문 신규품목 C');await page.getByTestId('item-save').click();assert.equal(await page.getByTestId('saved').innerText(),'원문 신규품목 C')
  })
  await check(`${device}: 기존 추천 이력 전체 불변`,async()=>{
   for(const lang of ['ko','en','ja','zh-CN']){await page.getByTestId('language').selectOption(lang);await page.waitForFunction(l=>document.documentElement.lang===l,lang);assert.deepEqual(JSON.parse(await page.getByTestId('snapshot').textContent()),history)}
  })
  await release();await context.close()
 }
 await check('대표 화면 브라우저 오류 및 업무·외부 API 요청 없음',()=>{assert.deepEqual(errors,[]);assert.deepEqual(violations,[])})
}finally{await browser.close();await vite.close()}
writeFileSync(followup?'evidence/followup-results.json':'evidence/results.json',JSON.stringify({stage:7,cases,passed:cases.filter(x=>x.passed).length,failed:cases.filter(x=>!x.passed).length,screenshots:screens,browserErrors:errors.length,externalOrBusinessRequests:violations.length,geminiCalls:0,actualAccountApiImplemented:false},null,2))
console.log(JSON.stringify({passed:cases.filter(x=>x.passed).length,failed:cases.filter(x=>!x.passed).length}))
process.exitCode=cases.every(x=>x.passed)?0:1
