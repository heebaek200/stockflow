# 수동 테스트 — 알림

NTF-001 · NTF-002 · [공통 가이드](README.md)

- 설계 계약 · [알림 업무 규칙](../business-rules.md#알림)
- 선행 이슈 · [#62](https://github.com/heebaek200/stockflow/issues/62), [#63](https://github.com/heebaek200/stockflow/issues/63), [#64](https://github.com/heebaek200/stockflow/issues/64), [#65](https://github.com/heebaek200/stockflow/issues/65), [#66](https://github.com/heebaek200/stockflow/issues/66)
- 준비 · 테스트 SMTP와 메일함, 제어 가능한 한국 시간 기준 데이터, 서버 2대
- 실행 기록 · 담당자 / 리뷰어 / 일시 / 환경 / 대상 커밋

## 검증 항목

| ID · 사례 | 실행 | 기대 결과 | 상태 · 실제 결과 · 증빙 |
|---|---|---|---|
| NOTIFICATION-01 · 재고 기준·읽음 | 부족·과잉을 만들고 채널 설정, 미열람 수, 개별·전체 읽음과 화면 이동을 확인한다. | 활성 채널만 발송하고 읽음 상태와 카운트가 일치한다. | TODO |
| NOTIFICATION-02 · 중복·재알림 | 같은 날 반복 진입과 다음 날 상태 지속을 만들고 스케줄러를 동시에 실행한다. | 같은 점포·품목에 일일 중복이 없고 다음 날 알림은 규칙대로 발생한다. | TODO |
| NOTIFICATION-03 · 만료 일정 | 만료 7·3·1일 전과 이용권 연장·환불을 재현한다. | 해당 날짜에 한 번 발송하고 변경된 미래 일정만 재계산한다. | TODO |
| NOTIFICATION-04 · 메일 장애 | 테스트 SMTP 장애 중 헤더와 이메일 발송 상태를 확인한다. | 헤더 알림과 이메일 실패 결과를 각각 계약대로 확인할 수 있다. | TODO |
| NOTIFICATION-05 · 알림의 점포·품목 이름 | 품목 상세 응답 하나를 지연시키고 같은 목록을 다시 연 뒤 해당 응답에 오류를 반환한다. | 먼저 확인한 이름이 표시되고, 지연된 품목만 `확인 중`에서 `확인 불가`로 바뀐다. 같은 목록을 다시 열 때 성공했거나 진행 중인 조회는 반복하지 않는다. | TODO |
