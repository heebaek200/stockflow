# 수동 테스트 — 점포·운영

STR-001 · STR-002 · STR-004 · [BRD-002](../business-rules.md#handover-board) · [공통 가이드](README.md)

- 설계 계약 · [로그인과 첫 화면](../screen-design.md#로그인과-첫-화면) · [점포 등록과 첫 설정](../api-design.md#점포-등록과-첫-설정)
- 선행 이슈 · [#30](https://github.com/heebaek200/stockflow/issues/30), [#32](https://github.com/heebaek200/stockflow/issues/32), [#33](https://github.com/heebaek200/stockflow/issues/33), [#34](https://github.com/heebaek200/stockflow/issues/34), [#35](https://github.com/heebaek200/stockflow/issues/35), [#36](https://github.com/heebaek200/stockflow/issues/36), [#37](https://github.com/heebaek200/stockflow/issues/37), [#38](https://github.com/heebaek200/stockflow/issues/38), [#50](https://github.com/heebaek200/stockflow/issues/50), [#51](https://github.com/heebaek200/stockflow/issues/51), [#62](https://github.com/heebaek200/stockflow/issues/62), [#63](https://github.com/heebaek200/stockflow/issues/63)
- 준비 · 두 점포를 가진 점주, 다른 점주와 점원 계정, 모바일·키보드·WebGL 비활성화 환경
- 실행 기록 · 담당자 / 리뷰어 / 일시 / 환경 / 대상 커밋

## 검증 항목

| ID · 사례 | 실행 | 기대 결과 | 상태 · 실제 결과 · 증빙 |
|---|---|---|---|
| STORE-01 · 등록·수정 | 점포를 등록하고 기본 정보를 수정한 뒤 다시 조회한다. | 저장값이 유지되고 소유 점포만 선택할 수 있다. | TODO |
| STORE-02 · 전환·권한 | 이전 조회가 지연된 상태에서 점포를 전환하고 타 점주 점포 ID로 접근한다. | 전환 후 선택 점포 데이터만 표시되고 타 점포 요청은 거절된다. | TODO |
| STORE-03 · 첫 설정 | 첫 결제 전 초기 재고 0을 포함해 설정을 진행하고 재로그인한다. | 계약상 허용된 단계의 완료 상태가 복원된다. | TODO |
| STORE-04 · 점주·점원 동선 | 3D와 일반 UI, WebGL 비활성화, 모바일·키보드로 점포 또는 업무를 선택한다. | 동일 목적지로 이동하고 점원에게 허용 업무만 표시된다. | TODO |
| STORE-05 · 인수인계 점포명 | 대시보드 권한이 있는 점원과 없는 점원이 목록·상세·작성·본인 글 수정 주소에 직접 진입하고 새로고침한다. | 배정 점포명이 [현재 계정](../api-design.md#get-api-auth-me) 응답과 일치하고 점주 전용 점포 상세 API를 호출하지 않는다. | TODO |
| STORE-06 · 인수인계 접근 차단 | 점원 화면에서 타 점포 주소, 이용권 비활성, 배정 회수, 계정 삭제를 각각 검증한다. | 점포명과 글이 남지 않는다. 현재 계정 조회 시 이용권 비활성은 점포명 null, 배정 회수는 403, 계정 삭제는 401이다. | TODO |
