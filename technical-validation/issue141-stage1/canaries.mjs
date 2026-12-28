// 모두 검증용 가짜 표식이다. 실제 개인정보·계정·인증정보·API 키를 읽거나 복사하지 않는다.
export const canaries = Object.freeze({
  source: 'UNAPPROVED_SOURCE_CANARY_141',
  translation: 'MOCK_TRANSLATION_CANARY_141',
  personal: '가상개인정보표식141',
  contact: '010-0000-0141',
  email: 'stage141@example.invalid',
  auth: 'Bearer DUMMY_ACCESS_CANARY_141',
  cookie: 'DUMMY_COOKIE_CANARY_141',
  requestId: 'DUMMY_REQUEST_CANARY_141',
  apiKey: 'AIzaDUMMY_KEY_CANARY_141_NOT_VALID',
  provider: 'PROVIDER_ERROR_CANARY_141',
})

/** 원문 일부·번역문·가짜 기밀 표식이 로그에 들어가면 값 자체를 출력하지 않고 개수만 반환한다. */
export function leakCount(text, dataset) {
  const snippets = [...Object.values(canaries), ...dataset.records.flatMap(record => Object.values(record.fields))]
  const variants = snippets.flatMap(value => [value, encodeURIComponent(value), Buffer.from(value).toString('base64'),
    value.replace(/[^\x00-\x7f]/g, char => '\\u' + char.charCodeAt(0).toString(16).padStart(4, '0'))])
  return variants.filter(value => value && text.toLowerCase().includes(value.toLowerCase())).length
}
