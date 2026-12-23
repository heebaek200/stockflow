# 재고 브라우저 QA

[#242](https://github.com/heebaek200/stockflow/issues/242)의 07c 실입고 응답 유실과 03a-1 판매 저장 연속 클릭을 실제 서버와 브라우저로 재검증합니다.

Docker, PowerShell 7.4 이상, JDK 21, Node.js 24.22.1 및 npm, Edge·Chrome·Chromium 중 하나가 필요합니다. 의존성이나 컨테이너 이미지가 캐시에 없으면 최초 실행 시 내려받습니다.

저장소 루트에서 실행합니다.

```powershell
pwsh -NoProfile -File scripts/inventory-qa/verify.ps1
```

브라우저 자동 탐색이 실패하면 실행 파일 경로를 지정합니다.

```powershell
pwsh -NoProfile -File scripts/inventory-qa/verify.ps1 -BrowserPath 'C:\Program Files (x86)\Microsoft\Edge\Application\msedge.exe'
```

스크립트가 백엔드와 프런트엔드를 빌드하고 새 MySQL·Redis·Mailpit 컨테이너, 임시 HTTPS 프록시와 헤드리스 브라우저를 시작합니다. 서비스는 루프백 임시 포트에 연결되며, 검증에는 격리된 DB와 새 테스트 점주를 사용합니다. 스크립트는 종료 시 시작한 프로세스와 컨테이너를 정리합니다.

- `PASS 07c`는 첫 실입고 응답 본문 유실 후 화면에서 기존 입고를 다시 확인했으며, DB의 입고·상세·재고 변동이 각각 1건이고 재고가 3개임을 뜻합니다.
- `PASS 03a-1`은 판매 저장과 확인 단계에서 연속 클릭하고 응답을 대기하는 동안에도 판매 요청과 DB 변동이 각각 1건이며 재고가 5개에서 3개가 됐음을 뜻합니다.

실패 시 오류를 출력하고 종료 코드가 0이 아닌 값으로 반환됩니다. [최초 QA 기록](../../docs/qa/stockflow-242-qa.md)에서 기대 결과와 DB 대조 항목을 확인할 수 있습니다.
