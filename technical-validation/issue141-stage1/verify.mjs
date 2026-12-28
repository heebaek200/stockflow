import { spawnSync } from 'node:child_process'
import { readFileSync, writeFileSync } from 'node:fs'
import { canaries, leakCount } from './canaries.mjs'

const dataset = JSON.parse(readFileSync(new URL('./fixtures/dataset.json', import.meta.url)))
// 부모 프로세스도 실제 공급자 설정을 읽지 않으며 자식에게 PATH 등 최소 실행 환경만 전달한다.
const result = spawnSync(process.execPath, ['worker.mjs'], {
  cwd: new URL('.', import.meta.url), encoding: 'utf8', timeout: 30000,
  env: { PATH: process.env.PATH, NODE_ENV: 'test', HOME: '/tmp', TMPDIR: '/tmp' },
  maxBuffer: 1024 * 1024,
})
const stdout = result.stdout ?? '', stderr = result.stderr ?? ''
const leaks = leakCount(stdout + stderr, dataset)
// 실패 출력도 기밀을 증빙에 복제하지 않는다. 누출이 있으면 검증 실패와 개수만 보존한다.
writeFileSync('/evidence/process-stdout.txt', leaks ? '로그 비노출 검증 실패: 원문은 보존하지 않음\n' : stdout)
writeFileSync('/evidence/process-stderr.txt', leaks ? '로그 비노출 검증 실패: 원문은 보존하지 않음\n' : stderr)
writeFileSync('/evidence/log-scan.json', JSON.stringify({ stdoutStderrLeakCount: leaks,
  canaryCategories: Object.keys(canaries), rawSensitiveOutputPreserved: false,
  childExitCode: result.status, timedOut: result.error?.code === 'ETIMEDOUT' }, null, 2) + '\n')
console.log(JSON.stringify({ stage: 1, result: result.status === 0 && leaks === 0 ? 'PASS' : 'FAIL',
  stdoutStderrLeakCount: leaks }))
process.exitCode = result.status === 0 && leaks === 0 ? 0 : 1
