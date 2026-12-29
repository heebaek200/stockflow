---
title: StockFlow — 소상공인 재고 관리 SaaS
---

# StockFlow — 소상공인 재고 관리 SaaS

StockFlow는 매장별 재고와 소비 기록을 바탕으로 입고일에 필요한 추가 발주량을 제안합니다. [48초 시연 영상](assets/scenarios/stockflow-demo.mp4) · [시연 사이트](https://stockflow-demo.duckdns.org/) · [GitHub 저장소](https://github.com/heebaek200/stockflow)

**개인 포트폴리오**　[heebaek200](contributions/heebaek200.md#member-heebaek200) · [JinwooLeeDev](contributions/JinwooLeeDev.md#member-jinwooleedev) · [a67286268-oss](contributions/a67286268-oss.md#member-a67286268-oss) · [life-random](contributions/life-random.md#member-life-random) · [yunah111111](contributions/yunah111111.md#member-yunah111111)

| 문서 | 확인할 내용 |
|---|---|
| [프로젝트 관리 온보딩](https://github.com/heebaek200/stockflow/wiki/프로젝트-관리-온보딩) · [작업 순서](https://github.com/heebaek200/stockflow/wiki/작업-순서) | 설계 합의, 담당 이슈 확인, 개발·검증과 PR 리뷰 절차 |
| [요구사항](requirements.md) | MVP 범위와 시연 기준 |
| [업무 규칙](business-rules.md) | 기능 번호·권한·업무 상태 |
| [데이터베이스 설계서 및 ERD](database-design.md) | 테이블별 컬럼과 제약 |
| [화면 설계서](screen-design.md) · [HTML 와이어프레임](screen-design.md#화면과-와이어프레임) | 화면 경로와 주요 상태 |
| [REST API 계약서](api-design.md) | 요청·응답·오류 계약 |
| [코드 컨벤션](convention.md) | 개발 규칙과 공통 기반 범위 |
| [클래스 다이어그램](class-diagram.md) | 주요 의존 관계 |
| [기술과 아키텍처 해설](tech-stack.md) | React부터 Redis·MySQL까지의 요청 흐름, 재고·결제·추천 처리, Docker와 두 서버의 로드 밸런싱·무중단 배포 |
| [팀원별 사례 목차](troubleshooting/README.md#case-index) | 포트폴리오 5편에 담긴 트러블슈팅 46건과 기술적 의사 결정 32건, [게시판 성능 측정 원자료](contributions/JinwooLeeDev.md#점주-전체-게시판-트러블슈팅) |
| [설계 결정 기록](decision-log.md) | 설계 판단과 검증 기준 |
| [백엔드 통합 테스트](qa/backend-integration-tests.md) | 가입·인증과 MySQL 스키마 검증 명령 |
| [검증 자료 (`docs/qa/`)](qa/README.md) | 확정된 설계를 기준으로 실행하는 수동 테스트 절차, 도메인별 체크리스트, 결과와 증빙 |

배포 절차와 운영 기준은 [최초 AWS 배포 (#83)](deployment/issue-83-aws-demo-first-deploy.md), [수동 CI/CD 배포 (#84)](deployment/issue-84-aws-demo-cicd.md), [운영 매뉴얼](deployment/aws-demo-operations.md)에 둔다. 배포 기록에서 `docs/qa/`에 보관한 증빙을 참조한다. 저장소의 `deploy/`는 배포 작업에서만 참조하는 설정 예제와 실행 보조 파일 경로다.
