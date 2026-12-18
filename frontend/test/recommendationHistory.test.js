import assert from 'node:assert/strict'
import test from 'node:test'
import React, { act } from 'react'
import { JSDOM } from 'jsdom'
import { createServer } from 'vite'
const dom = new JSDOM('<div id="root"></div>', { url: 'https://localhost/stores/21/recommendations/history' })
for (const name of ['window','document','location','history','localStorage','sessionStorage']) Object.defineProperty(globalThis, name, { configurable:true, value: name === 'window' ? dom.window : dom.window[name] })
Object.defineProperty(globalThis,'navigator',{configurable:true,value:{userAgent:dom.window.navigator.userAgent,locks:{request:(_key,cb)=>cb()}}})
globalThis.BroadcastChannel=class { addEventListener(){} postMessage(){} }
globalThis.IS_REACT_ACT_ENVIRONMENT=true
const { createRoot }=await import('react-dom/client')
const vite=await createServer({cacheDir:'../build/issue57-test-cache',server:{middlewareMode:true,ws:false,hmr:false},appType:'custom'})
const [{RecommendationHistoryPage},{signIn},{OrderTrendPanel}]=await Promise.all([vite.ssrLoadModule('/src/pages/recommendations/RecommendationHistoryPage.jsx'),vite.ssrLoadModule('/src/auth/session.js'),vite.ssrLoadModule('/src/pages/recommendations/OrderTrendPanel.jsx')])
test.after(async()=>{await vite.close();dom.window.close()})
const target=document.getElementById('root')
const ok=data=>Response.json({data})
const row={id: '9007199254740993', itemId:1,calculatedAt:'2026-12-17T03:00:00Z',expectedReceiptOn:'2026-12-20',targetMonth:'2027-01',recommendedQuantity:0,unit:'G',sourceType:'STORE_HISTORY',dayTypeDemands:[],warnings:['EXPIRY_RISK'],explanation:'저장 당시 설명',aiExplanation:'저장된 AI 설명',calculation:null}
async function mount(t, route, path='/stores/21/recommendations/history', trend=false) {
 history.replaceState(null,'',path)
 const account={accountId:1,role:'OWNER',ownerContext:{entitlementState:'ACTIVE'}}
 const calls=[]
 t.mock.method(globalThis,'fetch',async(url,options={})=>{
  if(url.endsWith('/login')) return ok({accessToken:`test.${Buffer.from(JSON.stringify({sid:crypto.randomUUID()})).toString('base64url')}.test`,expiresIn:900})
  if(url==='/api/auth/me')return ok(account)
  calls.push(url)
  if(url.includes('/items?'))return ok({items:[{id:1,name:'현재 이름',baseUnit:'ML'}],totalElements:1})
  return route(url,options)
 })
 await signIn('owner',{})
 const root=createRoot(target)
 const render=storeId=>root.render(React.createElement(trend?OrderTrendPanel:RecommendationHistoryPage,{storeId,account,...(trend?{items:[{id:1,name:'품목'}],recommendation:{...row,recommendedQuantity:null,explanation:'추천 산출 불가 이유'}}:{})}))
 await act(async()=>render('21'))
 t.after(async()=>{await act(async()=>root.unmount())})
 return {calls,store:async id=>act(async()=>render(id))}
}
async function fill(label,value){const input=[...target.querySelectorAll('label')].find(n=>n.textContent.startsWith(label)).control;await act(async()=>{const proto=input.tagName==='SELECT'?dom.window.HTMLSelectElement.prototype:dom.window.HTMLInputElement.prototype;Object.getOwnPropertyDescriptor(proto,'value').set.call(input,value);input.dispatchEvent(new dom.window.Event(input.tagName==='SELECT'?'change':'input',{bubbles:true}))})}
const click=async label=>act(async()=>[...target.querySelectorAll('button')].find(n=>n.textContent===label).click())
test('필터 변경은 첫 페이지, 페이지 전환과 상세 링크는 조회 조건 유지',async t=>{
 const state=await mount(t,()=>ok({items:[row],size:20,totalElements:45}),'/stores/21/recommendations/history?itemId=1&fromDate=2026-01-01&page=1')
 assert.match(target.textContent,/2 페이지/)
 await click('다음');assert.match(location.search,/page=2/)
 const detail=target.querySelector('a[href*="history/9007"]').getAttribute('href')
 assert.match(detail,/itemId=1/);assert.match(detail,/page=2/)
 await fill('기간 종료일','2026-12-17');assert.match(location.search,/page=0/)
 assert.match(state.calls.at(-1),/toDate=2026-12-17/)
 assert.match(target.textContent,/0 G/)
})
test('상세는 저장 단위·경고·설명을 재사용하고 목록 복귀 조건 유지',async t=>{
 await mount(t,()=>ok(row),'/stores/21/recommendations/history/9007199254740993?itemId=1&page=2')
 for(const text of ['0 G','저장 당시 설명','저장된 AI 설명','과잉·폐기 위험'])assert.ok(target.textContent.includes(text),text)
 assert.match(target.querySelector('a').href,/page=2/)
})
test('새 조건의 지연 응답과 실패에서 이전 목록을 숨기고 빈 상태를 표시',async t=>{
 let finish,mode='ok'
 await mount(t,()=>mode==='delay'?new Promise(resolve=>{finish=resolve}):mode==='fail'?Response.json({code:'INTERNAL_ERROR',message:'조회 실패'},{status:500}):ok({items:mode==='empty'?[]:[row],size:20,totalElements:1}))
 mode='delay';await fill('품목','1');assert.equal(target.querySelector('tbody'),null)
 mode='fail';await fill('기간 시작일','2026-01-01');assert.match(target.textContent,/조회 실패/)
 await act(async()=>finish(ok({items:[row],size:20,totalElements:1})));assert.equal(target.querySelector('tbody'),null)
 mode='empty';await click('다시 조회');assert.match(target.textContent,/조건에 맞는 추천 이력이 없습니다/)
})
test('점포 전환 후 이전 상세 응답 폐기 및 다른 점포 접근 실패 안내',async t=>{
 let finish
 const state=await mount(t,url=>url.includes('/21/')?new Promise(resolve=>{finish=resolve}):Response.json({code:'RESOURCE_NOT_FOUND',message:'없음'},{status:404}),'/stores/21/recommendations/history/1')
 await state.store('22');await act(async()=>finish(ok(row)))
 assert.equal(target.querySelector('[aria-label="발주 추천 결과"]'),null)
 assert.ok(!target.textContent.includes('저장 당시 설명'))
 assert.ok(target.textContent.includes('찾을 수 없')||target.textContent.includes('존재하지 않'))
})
test('추세 단위 오류는 서버 사유와 기간 변경 안내, 추천 산출 불가는 별도 표시',async t=>{
 await mount(t,()=>Response.json({code:'VALIDATION_FAILED',message:'입력값 확인',errors:[{field:'itemId',message:'발주 당시 단위가 혼합되었습니다.'}]},{status:400}),'/stores/21/recommendations',true)
 assert.match(target.textContent,/발주 당시 단위가 혼합/)
 assert.match(target.textContent,/조회 기간을 변경/)
 assert.match(target.textContent,/—/);assert.match(target.textContent,/추천 산출 불가 이유/)
 assert.equal(target.querySelector('canvas'),null)
})
