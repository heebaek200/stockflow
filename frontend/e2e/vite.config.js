import config from '../vite.config.js'

/** 기존 개발 서버를 건드리지 않고 실제 API 조립 검증 서버를 별도 포트에 연다. */
export default async function testConfig(environment) {
  const base = await config(environment)
  return { ...base, server: { ...base.server, port: 5199, proxy: { '/api': 'http://127.0.0.1:8099' } } }
}
