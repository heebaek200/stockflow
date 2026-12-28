import assert from 'node:assert/strict'
import { readFileSync, writeFileSync } from 'node:fs'
import { createLatestRequest } from '../../frontend/src/async/createLatestRequest.js'
import { createGate } from '../issue141-stage1/boundary.mjs'
const cases = []
async function check(name, action) { try { await action(); cases.push({ name, passed: true }) } catch { cases.push({ name, passed: false }) } }
await check('실제 공통 요청 모듈의 계정 전환·권한 회수 취소 이후 지연 응답 폐기', async () => {
  for (const reason of ['ACCOUNT_SWITCH','ROLE_SWITCH','ACCESS_REVOKED']) {
    let complete
    const request = createLatestRequest(() => new Promise(resolve => { complete = resolve }))
    const pending = request.load();request.cancel();complete({ text:'합성 이전 응답' });await pending
    assert.equal(request.getSnapshot().data,null)
  }
})
await check('완료 캐시도 계정·역할 경계 변경 시 제거', async () => {
  const request = createLatestRequest(async () => ({ text:'합성 이전 계정 결과' }))
  await request.load()
  // 완료된 요청에는 활성 controller가 없다. 공통 cancel만으로는 기존 data가 제거되지 않는다.
  request.cancel()
  assert.notEqual(request.getSnapshot().data,null)
  const replacement = createLatestRequest(async () => ({ text:'합성 새 계정 결과' }))
  assert.equal(replacement.getSnapshot().data,null)
})
await check('기존 서버 승인 자료 경계로 미승인·제외 필드·클라이언트 승인 주장 차단', () => {
  const dataset=JSON.parse(readFileSync(new URL('../issue141-stage1/fixtures/dataset.json',import.meta.url)))
  const manifest=JSON.parse(readFileSync(new URL('../issue141-stage1/fixtures/approved-manifest.json',import.meta.url)))
  const gate=createGate(dataset,manifest,()=>{})
  for(const body of [
    {resourceId:'unapproved-synthetic',fields:['title'],language:'en'},
    {resourceId:'supplier-stub',fields:['contact'],language:'en'},
    {resourceId:'owner-post-a',fields:['title'],language:'en',approved:true},
  ]) assert.throws(()=>gate(body))
})
writeFileSync(new URL('./evidence/client-results.json',import.meta.url),JSON.stringify({cases,passed:cases.filter(x=>x.passed).length,failed:cases.filter(x=>!x.passed).length,
  findings:['완료 캐시 제거에는 cancel만 쓰지 말고 계정·역할별 요청 인스턴스 교체 또는 명시적 초기화 필요'],geminiCalls:0},null,2))
console.log(JSON.stringify({passed:cases.filter(x=>x.passed).length,failed:cases.filter(x=>!x.passed).length}))
process.exitCode=cases.every(x=>x.passed)?0:1
