import React,{useEffect,useMemo,useState,useSyncExternalStore} from 'react'
import {createRoot} from 'react-dom/client'
import i18next from 'i18next'
import {initReactI18next,useTranslation} from 'react-i18next'
import resources from '../../issue141-stage2/resources.json'
import {supported} from '../../issue141-stage2/src/language.mjs'
import {createLatestRequest} from '../../../frontend/src/async/createLatestRequest.js'
import {TextField} from '../../../frontend/src/components/forms/TextField.jsx'
import {Button} from '../../../frontend/src/components/ui/Button.jsx'
import history from '../../issue141-stage2/evidence/wire-fixtures.json'
import '../../../frontend/src/style.css'
import './screen.css'
await i18next.use(initReactI18next).init({resources,lng:'ko',supportedLngs:supported,fallbackLng:'ko',interpolation:{escapeValue:false},react:{useSuspense:false}})
const originals=Array.from({length:6},(_,i)=>({id:i+1,title:`가상원두 ${i+1}`,body:`합성 게시글 원문 ${i+1}`}))
const names={ko:'한국어',en:'English',ja:'日本語','zh-CN':'简体中文'}
const longText={ko:'원문과 구분되는 긴 합성 번역 문구입니다. ',en:'This is a deliberately long synthetic translated sentence. ',ja:'原文と区別するための長い合成翻訳文です。 ','zh-CN':'这是用于验证长文本显示的合成翻译内容。 '}
function App(){
 const {t,i18n}=useTranslation();const [account,setAccount]=useState('A'),[store,setStore]=useState('10'),[draft,setDraft]=useState(''),[filter,setFilter]=useState(''),[page,setPage]=useState(1),[mode,setMode]=useState('pending'),[revision,setRevision]=useState(0),[original,setOriginal]=useState(false),[itemQuery,setItemQuery]=useState(''),[itemDraft,setItemDraft]=useState(''),[saved,setSaved]=useState(''),[duplicate,setDuplicate]=useState(false)
 const scope=`${i18n.language}:${account}:${store}`
 // 완료 데이터도 경계 전환 렌더부터 사라지도록 요청 인스턴스를 교체한다.
 const request=useMemo(()=>createLatestRequest(async()=>{
   const response=await fetch('/mock/translate',{method:'POST',headers:{'content-type':'application/json'},body:JSON.stringify({scope,mode})})
   if(!response.ok)throw Error('MOCK_FAILURE');return response.json()
 }),[scope,mode,revision])
 const state=useSyncExternalStore(request.subscribe,request.getSnapshot,request.getSnapshot)
 useEffect(()=>{void request.load();return request.cancel},[request])
 useEffect(()=>{document.documentElement.lang=i18n.language},[i18n.language])
 const rows=originals.filter(row=>row.title.includes(filter));const visible=rows.slice((page-1)*2,page*2)
 const snapshot=JSON.stringify(history.oldHistory)
 const items=[{id:1,name:'가상원두 B',translated:'AAA 보조 이름'},{id:2,name:'가상원두 A',translated:'ZZZ 보조 이름'}].filter(item=>item.name.includes(itemQuery)).sort((a,b)=>a.name.localeCompare(b.name,'ko'))
 function save(){const raw=itemDraft;if(['가상원두 A','가상원두 B'].includes(raw)){setDuplicate(true);return}setDuplicate(false);setSaved(raw)}
 return <main className="app-content stage7 space-y-4" data-testid="screen">
 <h1 className="text-xl font-bold">{t('title')}</h1><p>합성 자료·모의 API만 사용하는 대표 화면입니다.</p>
 <div className="controls"><label>언어<select data-testid="language" className="field" value={i18n.language} onChange={e=>void i18n.changeLanguage(e.target.value)}>{supported.map(l=><option key={l} value={l}>{names[l]}</option>)}</select></label>
 <label>계정<select data-testid="account" className="field" value={account} onChange={e=>setAccount(e.target.value)}><option>A</option><option>B</option></select></label>
 <label>점포<select data-testid="store" className="field" value={store} onChange={e=>setStore(e.target.value)}><option>10</option><option>20</option></select></label></div>
 <TextField data-testid="draft" label={t('draft')} value={draft} onChange={e=>setDraft(e.target.value)}/>
 <TextField data-testid="filter" label={t('filter')} value={filter} onChange={e=>{setFilter(e.target.value);setPage(1)}}/>
 <p data-testid="search-guide">원문 기준 검색 · Search original text · 原文で検索 · 按原文搜索</p>
 <div className="controls"><Button data-testid="next" onClick={()=>setPage(p=>p+1)}>{t('next')}</Button><span data-testid="page">{page}</span>
 {['pending','success','fail'].map(value=><Button key={value} data-testid={value} onClick={()=>{setMode(value);setRevision(r=>r+1)}}>{value}</Button>)}
 <Button data-testid="toggle" onClick={()=>setOriginal(value=>!value)}>원문 / 번역문</Button></div>
 <p data-testid="status">{state.pending?'PENDING':state.error?'FAILED':state.data?'COMPLETE':'IDLE'}</p>
 <p data-testid="scope">{state.data?.scope??''}</p>
 <section data-testid="posts">{visible.map(row=><article key={row.id}><h2>{row.title}</h2><p data-testid="post-text">{!original&&state.data?longText[i18n.language].repeat(12):row.body}</p></article>)}</section>
 <section><h2>품목 원문·보조 표시</h2><TextField data-testid="item-query" label="품목 원문 검색" value={itemQuery} onChange={e=>setItemQuery(e.target.value)}/>
 <ul data-testid="items">{items.map(item=><li key={item.id}><strong>{item.name}</strong><small>{state.data?item.translated:''}</small></li>)}</ul>
 <TextField data-testid="item-draft" label="저장할 품목 원문" value={itemDraft} onChange={e=>setItemDraft(e.target.value)}/><Button data-testid="item-save" onClick={save}>{t('save')}</Button><p data-testid="saved">{saved}</p><p data-testid="duplicate">{duplicate?'DUPLICATE':''}</p></section>
 <section data-testid="history"><h2>기존 추천 이력 원문</h2><p>{history.oldHistory.originalExplanation}</p><p>{history.oldHistory.originalAiExplanation}</p><pre>{JSON.stringify(history.oldHistory.calculation)}</pre><p>{history.oldHistory.warnings.join(' / ')}</p><output data-testid="snapshot" hidden>{snapshot}</output></section>
 </main>
}
createRoot(document.getElementById('root')).render(<App/> )
