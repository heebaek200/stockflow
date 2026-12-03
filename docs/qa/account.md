# 수동 테스트 — 계정·인증

ACC-001 · ACC-002 · STR-002 · [공통 가이드](README.md)

- 설계 계약 · [가입·인증 API](../api-design.md#가입인증) · [매장별 권한](../business-rules.md#매장별-권한)
- 선행 이슈 · [#21](https://github.com/heebaek200/stockflow/issues/21), [#25](https://github.com/heebaek200/stockflow/issues/25), [#26](https://github.com/heebaek200/stockflow/issues/26), [#27](https://github.com/heebaek200/stockflow/issues/27), [#29](https://github.com/heebaek200/stockflow/issues/29), [#30](https://github.com/heebaek200/stockflow/issues/30), [#31](https://github.com/heebaek200/stockflow/issues/31)
- 준비 · 점주·점원, 타 점포, 소셜 테스트 계정, 동일 출처 두 탭, 공유 Redis 서버 2대
- 실행 기록 · 담당자 / 리뷰어 / 일시 / 환경 / 대상 커밋

## 검증 항목

| ID · 사례 | 실행 | 기대 결과 | 상태 · 실제 결과 · 증빙 |
|---|---|---|---|
| ACCOUNT-01 · 직접 가입·로그인 | 이메일 확인 후 가입하고 로그인·로그아웃한다. 확인 없이 가입도 시도한다. | 확인된 가입만 완료되고 로그아웃 후 기존 인증은 거절된다. | TODO |
| ACCOUNT-02 · 소셜 계정 | Google과 네이버에서 같은 이메일로 가입·로그인하고 취소를 확인한다. | 가입 방식마다 자기 계정으로 연결되고 취소 후 로그인으로 돌아온다. | TODO |
| ACCOUNT-03 · 점원 계정·권한 | 점원을 생성하고 비밀번호를 변경·재설정한 뒤 배정과 개별 권한을 회수·복원한다. | 기존 토큰과 회수 권한은 계약대로 거절되며 재부여한 권한만 복원된다. | TODO |
| ACCOUNT-04 · 다중 탭 | 두 탭에서 동시 갱신을 유도한 뒤 한 탭에서 다른 계정으로 전환한다. | 동일 세션 갱신은 한 번이고 이전 요청을 새 계정으로 재시도하거나 지연 응답을 표시하지 않는다. | TODO |
| ACCOUNT-05 · 세션 수명·공유 | 두 서버에서 같은 세션을 확인하고 권한 회수, Redis 장애, 3시간 미활동을 재현한다. | 양쪽에서 다음 요청에 회수가 반영되고 Redis 장애 시 인증을 허용하지 않으며 미활동 만료 후 토큰이 거절된다. | TODO |
