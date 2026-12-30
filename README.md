[![StockFlow 최종 발표 자료 보기 · 공동 설계부터 발주 추천 시연과 무중단 배포까지](docs/assets/final-presentation.svg)](https://heebaek200.github.io/stockflow/presentation/heebaek200/)

# 📦 StockFlow — 소상공인 재고 관리 SaaS

**이번 주에 쓸 원두를 매장마다 얼마나 주문해야 할까요?** StockFlow는 입고일에 남을 재고와 예상 소모량을 계산해 발주량을 제안합니다. 새 매장에는 상권 자료를 참고한 이유를 보여 주고, 근거가 부족하면 추천을 보류합니다.

**5인 팀**　|　[10개 영역 수동 테스트 · 피드백 27건 검토](#qa)　|　[AWS 서버 2대 무중단 배포 검증](#deployment)<br>
Java 21 · Spring Boot · React · MySQL · Redis · Spring AI · AWS

[**👥 팀원별 포트폴리오**](#people) · [**▶ 48초 종합 영상 받기**](docs/assets/scenarios/stockflow-demo.mp4?raw=true) · [시연 사이트](https://stockflow-demo.duckdns.org/) · [장면별 설명](#scenarios) · [기술 사례 82건](docs/troubleshooting/README.md#case-index) · [아키텍처](#architecture)

<a id="walkthroughs"></a>

<details>
<summary><strong>🎬 실제 시연 영상 ① · 매장 운영</strong> · 3분 58초</summary>

점주가 발주한 쿠키 24개 중 12개만 먼저 도착합니다. 점원이 받은 수량을 등록하고 마감 후 다음 근무자에게 인계하기까지, 하단 자막으로 **담당자와 재고 변화**를 확인할 수 있습니다.

[**▶ 매장 운영 시연 받기 · 한글 자막 · 1080p MP4**](docs/assets/scenarios/stockflow-walkthrough.mp4?raw=true)

[![점포 선택과 판매 순위 확인부터 두 매장의 원두 발주 추천, 쿠키 발주와 실입고, 마감 실사와 인수인계까지 이어지는 실제 조작 화면](docs/assets/scenarios/stockflow-walkthrough.gif)](docs/assets/scenarios/stockflow-walkthrough.mp4?raw=true)

| 시작 | 시연 장면 |
|---|---|
| 00:00 | 3D 점포 선택과 대시보드 |
| 00:18 | 신규 매장과 기존 매장의 원두 발주 추천 |
| 00:55 | 점주가 쿠키 24개 발주 |
| 01:25 | 점원이 먼저 도착한 12개 실입고 |
| 01:45 | 모바일 판매·폐기·마감 실사 |
| 02:38 | 점주의 재고 부족 알림과 변동 이력 확인 |
| 03:02 | 마감 점원의 인수인계 글과 다음 근무자의 댓글 |

</details>

<details>
<summary><strong>🎬 실제 시연 영상 ② · 업무별 기능</strong> · 1분 36초</summary>

판매량 조회부터 발주서 작성, 입고 정정 권한 확인과 폐기 수량 검증까지 여섯 가지 업무를 시연합니다. **추가 발주 0개**와 **산출 불가**가 각각 어떤 상황에서 나오는지도 하단 자막으로 설명합니다.

[**▶ 업무별 기능 시연 받기 · 한글 자막 · 1080p MP4**](docs/assets/scenarios/stockflow-workflow-details.mp4?raw=true)

[![순판매량 조회, 발주 추천 결과와 초안 초기화, 다품목 발주 검색, 실입고 정정 권한, 폐기 수량 경고를 확인하는 실제 조작 화면](docs/assets/scenarios/stockflow-workflow-details.gif)](docs/assets/scenarios/stockflow-workflow-details.mp4?raw=true)

| 시작 | 시연 장면 |
|---|---|
| 00:00 | 버터 쿠키 순판매량과 전년 동월 실적 확인 |
| 00:12 | 추가 발주 0개와 산출 불가의 차이 |
| 00:28 | 추천량을 발주서로 옮긴 뒤 수량 수정과 초안 초기화 |
| 00:47 | 여러 품목을 함께 발주한 이력에서 우유만 조회 |
| 01:02 | 두 점원의 실입고 정정 권한 확인 |
| 01:18 | 재고 초과 시 저장 차단과 대량 폐기 경고 |

</details>

[![가상 매장 두 곳의 원두 발주 근거 비교와 컵 0개·말차 산출 불가의 차이. 선택하면 장면별 계산 근거로 이동합니다.](docs/assets/scenarios/order-guide.gif)](#order-demo)

<a id="people"></a>

### 👥 팀원별 포트폴리오

<p align="center">
  <a href="docs/contributions/heebaek200.md#member-heebaek200"><img src="docs/assets/contributions/heebaek200.svg" width="416" alt="heebaek200 포트폴리오 보기 · 팀 리딩 · 무중단 배포"></a>
  <a href="docs/contributions/JinwooLeeDev.md#member-jinwooleedev"><img src="docs/assets/contributions/JinwooLeeDev.svg" width="416" alt="JinwooLeeDev 포트폴리오 보기 · 인증 · 게시판 성능 최적화"></a>
  <a href="docs/contributions/a67286268-oss.md#member-a67286268-oss"><img src="docs/assets/contributions/a67286268-oss.svg" width="416" alt="a67286268-oss 포트폴리오 보기 · 재고 정합성 · 발주 추천"></a>
  <a href="docs/contributions/life-random.md#member-life-random"><img src="docs/assets/contributions/life-random.svg" width="416" alt="life-random 포트폴리오 보기 · 동시성 · 점포 접근성"></a>
  <a href="docs/contributions/yunah111111.md#member-yunah111111"><img src="docs/assets/contributions/yunah111111.svg" width="416" alt="yunah111111 포트폴리오 보기 · 결제 · 환불 · 비동기 처리"></a>
  <a href="#team"><img src="docs/assets/contributions/team.svg" width="416" alt="팀 구성과 역할, 팀원별 대표 성과와 구현 PR 보기"></a>
</p>

## 🧭 목차

<table>
<tr>
<td width="50%" valign="top">
<strong>☕ 서비스와 팀</strong><br><br>
01　<a href="#overview">프로젝트 개요</a><br>
02　<a href="#roles">사용자 역할과 권한</a><br>
03　<a href="#scenarios">주요 기능과 사용자 시나리오</a><br>
04　<a href="#team"><strong>팀 구성 및 개인별 기여</strong></a>
</td>
<td width="50%" valign="top">
<strong>🛠️ 기술과 아키텍처</strong><br><br>
05　<a href="#stack">주요 기술 스택</a><br>
06　<a href="#features">프로젝트 특화 기술</a><br>
07　<a href="#troubleshooting">트러블슈팅과 기술적 의사 결정</a><br>
08　<a href="#architecture">시스템 아키텍처와 기술 해설</a>
</td>
</tr>
<tr>
<td valign="top">
<strong>📐 설계와 프로젝트 관리</strong><br><br>
09　<a href="#structure">프로젝트 구조</a> · <a href="#erd">ERD</a> · <a href="#api">URL 및 API</a><br>
10　<a href="#design">명세 주도 개발과 설계 문서</a> · <a href="docs/index.md">전체 목록</a><br>
11　<a href="#projects">위키 온보딩과 GitHub Projects</a><br>
12　<a href="#reports">일일 리포트</a>
</td>
<td valign="top">
<strong>🧪 검증과 배포</strong><br><br>
13　<a href="#reviews">코드 리뷰와 협업</a><br>
14　<a href="#qa">수동 테스트와 피드백</a><br>
15　<a href="#deployment">CI/CD 및 배포</a><br>
16　<a href="#로컬-실행-방법">로컬 실행 방법</a> · <a href="docs/qa/README.md#개인-포트폴리오-시연">시연 데이터 준비</a>
</td>
</tr>
</table>

<a id="overview"></a>

## ☕ 프로젝트 개요

<img src="frontend/public/favicon.svg" alt="StockFlow 로고" width="72" height="72">

**월요일에 받을 원두를 오늘 몇 봉지 주문해야 할까요?** StockFlow에서는 점원이 매장에서 실제로 받은 물건과 판매·사용한 수량을 기록합니다. 점주는 이 기록으로 매장별 재고가 얼마나 빨리 소진되는지 확인합니다.

금요일 오후, 카페 두 곳을 운영하는 점주에게 거래처에서 연락이 왔습니다. 월요일 아침에 받을 원두를 오늘 주문해야 합니다. 주말에 손님이 몰리는 본점은 배송 전에 원두가 떨어질 수도 있습니다. 이제 막 문을 연 매장은 지난달 판매 기록조차 없어 본점과 같은 양을 주문했다가는 다음 주문일까지 뜯지 못한 봉투가 남을 수 있습니다. 창고에 남은 봉투 수만으로는 어느 매장에 몇 봉지를 더 사야 할지 판단하기 어렵습니다.

StockFlow는 이 질문을 둘로 나눕니다. **다음 달에 얼마나 쓸지**는 요일·공휴일·시즌에 따른 수요로 살펴봅니다. **이번에 얼마나 주문할지**는 물건이 도착할 날에 남아 있을 재고와 그날부터 며칠 치를 확보할지로 계산합니다. 우유는 사흘 치, 원두는 일주일 치를 준비할 수 있습니다. 배송 전에 소진될 위험과 새로 주문한 물량을 유통기한 안에 다 쓰기 어려울 위험도 따로 표시합니다.

점주는 추천 옆에서 관측일 수, 예상 소모량, 안전재고와 발주 단위를 확인합니다. 새 매장에 비교할 자료가 있으면 출처를 밝히고, 충분한 근거가 없으면 산출할 수 없는 이유를 보여 줍니다. 매장의 사정을 가장 잘 아는 점주가 계산 근거를 검토하고, 지역 행사나 임시 휴무처럼 기록에 없는 사정까지 고려해 거래처에 직접 주문합니다.

**작은 매장도 자기 기록을 바탕으로 매입을 결정할 수 있게 하는 것**이 이 프로젝트의 사회적 목표입니다. 과잉 매입으로 묶이는 운영 자금과 버리는 식재료를 줄이고, 단골이 찾는 상품이 떨어져 판매 기회를 놓치는 일을 줄이고자 합니다. 교대 근무자는 달라진 재고와 남은 일을 다음 근무자에게 전달하고, 점주들은 서로의 운영 경험을 나눌 수 있습니다.

[프로젝트 배경과 시연 범위](docs/requirements.md) · [부산 전포1동을 배경으로 만든 가상 상권 데이터](docs/technical-validation/demo-area-demand-data.md)

<a id="roles"></a>

## 🔐 사용자 역할과 권한

| 역할 | 담당 범위 | 할 수 있는 일 |
|---|---|---|
| **점주** | 본인이 소유한 여러 점포 | 점포 전환, 점원 배정·권한 관리, 품목·거래처·발주 관리, 재고 기록과 정정, 판매 분석·추천, 알림 설정, 이용권 결제·환불 |
| **점원** | 점주가 배정한 한 점포 | 실입고·판매·출고·실사 입력, 인수인계 글과 댓글 작성. **대시보드 조회**와 **실입고 정정**은 각각 따로 부여받습니다. |

- **점주 게시판**은 점포를 등록하기 전에도 이용할 수 있습니다. **인수인계 게시판**은 점포별로 분리하며, 소유 점주는 해당 점포의 글·댓글을 삭제할 수 있습니다. 수정은 작성자만 할 수 있습니다.
- 첫 결제 전에는 점주가 점포와 초기 재고를 설정할 수 있습니다. 이용권 만료 후에도 점주는 기존 기록 조회와 게시판 이용이 가능합니다. 점원은 배정이 회수되거나 이용권이 만료되면 매장에 접근할 수 없습니다.

- 점주는 [내 계정](https://github.com/heebaek200/stockflow/pull/284)에서 닉네임을 변경할 수 있습니다. 이메일로 가입했다면 비밀번호도 바꿀 수 있습니다. 이용권 만료 후에도 [알림 설정이 기본값이고 등록 외 이력이 없는 본인 점포](docs/business-rules.md#store-deletion)는 영구 삭제할 수 있습니다.
- 공급업체는 점주가 관리하는 거래처입니다. 별도의 로그인 계정은 없습니다.

[매장별 권한표](docs/business-rules.md#매장별-권한) · [게시판 권한](docs/business-rules.md#board-actions) · [이용권 적용 기준](docs/business-rules.md#이용권-결제와-환불)

<a id="scenarios"></a>

## 🎬 주요 기능과 사용자 시나리오

[**🎬 실제 시연 영상 2편**](#walkthroughs) · [**▶ 48초 종합 영상 받기 · 1080p**](docs/assets/scenarios/stockflow-demo.mp4?raw=true) · [**🎞️ 업무별 추가 시연 6편**](#more-demos) · 로그인 없이 볼 수 있습니다.

아래 다섯 편의 시연을 한 영상으로 엮었습니다. 점주는 **판매 순위**와 **점포별 발주 추천량**을 확인합니다. 점원은 주문한 수량 중 실제로 도착한 만큼만 입고로 기록하고, 마감 재고와 미도착 수량을 다음 근무자에게 전합니다.

영상은 [시연용 가상 데이터](docs/qa/README.md#개인-포트폴리오-시연)를 넣은 로컬 환경에서 촬영했습니다. [AWS 시연 사이트](https://stockflow-demo.duckdns.org/)는 로그인 후 이용할 수 있습니다. 발주 초안 작성과 추천 불가 사유 안내는 [AWS 배포 버전 `7942e66`](https://github.com/heebaek200/stockflow/actions/runs/51555188008)과 다른 버전에서 검증했습니다.

### 🏪 이번 달에 가장 많이 팔린 품목은?

점주가 3D 화면에서 **전포 로스터리**를 열고 전년 동월 매출과 이번 달 판매 순위를 확인합니다. 영상에서 순판매량 1위는 **버터 쿠키 654개**로, 2위 드립백보다 190개 더 팔렸습니다.

[![3D 화면에서 전포 로스터리를 열고 버터 쿠키의 순판매량 654개와 현재고 119개를 확인하는 과정](docs/assets/scenarios/store-dashboard.gif)](docs/assets/scenarios/store-dashboard.mp4?raw=true)

> **영상 촬영 이후 [점포 선택 화면](https://github.com/heebaek200/stockflow/pull/299)을 개편했습니다.** 한 화면에 최대 여섯 매장을 보여 줍니다. 건물을 눌러 확대하면 좌우 버튼이나 가로 스와이프로 다른 매장을 살펴볼 수 있습니다. 3D 화면 아래 [점포 정보창](docs/contributions/life-random.md#case-store-focus-panel)에서 동네를 확인한 뒤 **점포 열기**를 누릅니다. 첫 설정을 마친 뒤에는 재고가 부족한 품목이 있을 때만 그 수를 표시합니다.

품목별 재고 회전율 표에서 버터 쿠키를 선택하면 **현재고 119개**와 입고·판매·실사 조정 이력을 함께 볼 수 있습니다. [▶ 점포 대시보드 영상 받기 · 15초 · 1080p](docs/assets/scenarios/store-dashboard.mp4?raw=true)

<a id="order-demo"></a>

### 🫘 같은 원두를 두 매장에 얼마나 주문할까?

노을 카페의 두 점포에서 입고일을 같게 정하고 **에스프레소 원두 7일 치**를 계산했습니다. 권장 추가 발주량은 신규 매장인 **테라스점 41,700g**, 기존 매장인 **본점 7,800g**입니다.

[![노을 테라스점과 노을 본점에서 같은 원두를 선택하고 상권 참고량과 매장 소비 이력으로 계산한 발주 추천 결과를 나란히 비교하는 과정](docs/assets/scenarios/recommendation-compare.gif)](docs/assets/scenarios/recommendation-compare.mp4?raw=true)

[▶ 두 매장의 발주 추천 비교 영상 받기 · 20초 · 1080p](docs/assets/scenarios/recommendation-compare.mp4?raw=true)

두 매장은 **예상 소모량을 구하는 근거**가 다릅니다. 테라스점은 아직 원두 소비 기록이 없어 같은 품목과 단위로 집계한 가상 상권 자료를 참고합니다. 본점은 매장에서 직접 기록한 소비량을 사용합니다.

| 점포 | 소비 관측 · 실입고 | 7일 예상 소모량 + 안전재고 − 입고일 예상 가용재고 | 100g 단위 올림 |
|---|---|---:|---:|
| 노을 테라스점 | 0일 · 0회 | 44,982 + 2,570.4 − 5,949 = 41,603.4g | **41,700g** |
| 노을 본점 | 28일 · 18회 | 8,854.7857 + 505.9878 − 1,651 = 7,709.7735g | **7,800g** |

시연용 가상 데이터로 추천 자료 선택과 수량 계산을 검증했습니다. 실제 매장의 수요 예측 정확도와 폐기량 감소 효과는 측정하지 않았습니다.

<details>
<summary><strong>🔎 추천 이력과 추가 주문 0개·산출 불가의 차이</strong></summary>

점주는 **추천 이력**에서 계산 당시의 조건을 다시 볼 수 있습니다. [이전 수동 테스트](docs/qa/recommendation.md)에서는 본점의 관측일이 21일, 실입고가 18회였고 추천량은 5,600g이었습니다.

| 테이크아웃 컵 · 추가 주문 불필요 | 말차 파우더 · 판단 자료 부족 |
|:---:|:---:|
| ![테이크아웃 컵은 14일 기준 추가 발주량이 0개](docs/assets/scenarios/recommendation-zero.png) | ![말차 파우더는 추천량 대신 산출 불가 표시](docs/assets/scenarios/recommendation-unavailable.png) |
| 현재 재고로 14일 치를 충당할 수 있습니다. | 매장 이력이 부족하고 비교할 상권 자료도 없습니다. |

**같은 ‘산출 불가’라도 부족한 기록은 다릅니다.** [안내를 개선한 뒤](https://github.com/heebaek200/stockflow/pull/293)에는 점주가 다음에 확인할 항목을 알 수 있도록 기준과 실제 값을 함께 보여 줍니다.

| 실입고가 한 번 부족한 경우 | 소비 관측이 하루 부족한 경우 |
|---|---|
| ![실입고 9회, 참조 기간 8일 중 소비 관측 7일](docs/assets/scenarios/recommendation-receipt-count.png) | ![실입고 10회, 참조 기간 7일 중 소비 관측 6일](docs/assets/scenarios/recommendation-observed-days.png) |
| 실입고 **9회** / 기준 10회 · 관측일 충족 | 실입고 충족 · 관측 **6일** / 기준 7일 |

두 캡처는 비교할 상권 자료가 없는 [추천 테스트의 두 조건](https://github.com/heebaek200/stockflow/blob/f5b8c1f6cffda1b684b4591b05cc09f2d99209c7/src/test/java/com/stockflow/stockflow/recommendation/service/RecommendationForecastSelectorTest.java#L105-L117)으로 서버 코드를 실행해 나온 설명을 [로컬 발주 추천 화면](https://github.com/heebaek200/stockflow/blob/f5b8c1f6cffda1b684b4591b05cc09f2d99209c7/frontend/src/pages/recommendations/RecommendationResult.jsx)에 표시한 결과입니다.

</details>

**매장을 오래 운영했는데도 추천이 안 된다면?** 참조 기간이 6일이면 매일 소비량을 기록해도 관측일은 최대 6일입니다. [설정 화면](https://github.com/heebaek200/stockflow/pull/303)에서 1~6일을 입력하면 저장 전에 이유를 알려 줍니다. 비교할 상권 자료가 있다면 이 기간에도 추천을 받을 수 있어 [경고가 떠도 저장할 수 있습니다](docs/contributions/yunah111111.md#case-observation-window).

### 🛒 추천량을 발주 화면으로 옮기면 바로 주문될까?

점주가 방금 받은 추천량이 0보다 크면 **발주 등록으로 이동**을 눌러 같은 점포의 새 발주서에 품목과 수량을 한 번만 채울 수 있습니다. 거래처와 실제 발주일은 점주가 선택합니다. 발주서를 저장해도 거래처에 주문이 자동 전송되거나 재고가 늘어나지 않습니다.

[발주 초안 저장 테스트](https://github.com/heebaek200/stockflow/pull/300)에서는 원두 5,600g을 옮겼다가 취소했을 때 발주가 **0건**, 5,000g으로 수정해 저장했을 때 **1건**이었습니다. 두 경우 모두 추천 이력과 현재고는 그대로였습니다. [추천과 발주 사이에서 다시 확인하는 조건](docs/contributions/a67286268-oss.md#case-recommendation-order-draft)

### 📦 주문한 24개 가운데 12개만 도착했다면?

노을 본점에는 버터 쿠키 **8개**가 남아 있습니다. 점주가 거래처에 24개를 발주해도 현재고는 그대로입니다. 점원이 먼저 도착한 **12개**를 실입고로 저장하면 현재고가 **20개**로 늘어납니다.

[![노을 본점 점주가 버터 쿠키 24개를 발주한 뒤 현재고 8개를 확인하고, 점원이 12개를 실입고로 저장해 현재고가 20개로 늘어나는 과정](docs/assets/scenarios/cookie-order-receipt.gif)](docs/assets/scenarios/cookie-order-receipt.mp4?raw=true)

[▶ 점주 발주와 점원 실입고 영상 받기 · 39초 · 1080p](docs/assets/scenarios/cookie-order-receipt.mp4?raw=true)

StockFlow는 발주와 실입고를 따로 기록합니다. 점원은 [인수인계 게시판](#shift)에 아직 12개가 도착하지 않았다고 적어 다음 근무자에게 알립니다.

여러 품목을 함께 발주했다면 [발주 이력에서 검색한 품목만 표시](https://github.com/heebaek200/stockflow/pull/282)해 수량을 확인할 수 있습니다. 상세 화면에는 같은 발주서에 담긴 다른 품목도 남습니다.

### 📱 장부에는 16개, 직접 세어 보니 15개라면?

노을 본점 점원이 버터 쿠키 **3개를 9,600원에 판매**합니다. 모바일에서 판매 내역을 저장하면 재고가 20개에서 17개로 줄어듭니다. 깨진 1개를 **폐기·분실**로 출고하면 장부에는 16개가 남습니다.

[![점원이 모바일에서 버터 쿠키 3개를 판매하고 깨진 1개를 폐기한 뒤, 마감 실사에서 장부 16개와 실물 15개의 차이를 확인해 재고를 1개 차감하는 과정](docs/assets/scenarios/cookie-mobile-shift.gif)](docs/assets/scenarios/cookie-mobile-shift.mp4?raw=true)

[▶ 점원 판매·폐기·마감 실사 영상 받기 · 51초 · 1080p](docs/assets/scenarios/cookie-mobile-shift.mp4?raw=true) · [주문부터 마감과 인수인계까지 32초 요약 보기](docs/assets/scenarios/cookie-shift.gif)

마감 실사에서 직접 센 **15개**를 입력하면 StockFlow가 장부와의 차이 **−1개**를 계산합니다. 점원이 저장하면 현재고가 15개로 바뀌고 조정 이력이 남습니다. 실사 도중 다른 사람이 판매를 입력하면 최신 변동을 확인한 뒤 다시 셉니다.

폐기한 수량은 발주 추천 수요에서 제외합니다. 음료를 만들 때 쓴 원두와 우유는 **소비 출고**로 따로 입력합니다.

**판매 수량에 0을 하나 더 입력했다면?** 최근 판매량의 중앙값이 2.5개인 품목을 별도로 시험했습니다. 12개를 입력하면 일반 확인창이, 13개부터는 [이상 수량 경고](docs/contributions/a67286268-oss.md#case-quantity-warning)가 나타났습니다. 수량을 확인해도 현재고를 초과하면 저장할 수 없습니다.

[발주와 실입고](docs/business-rules.md#발주와-실입고) · [재고·판매 검증](docs/qa/inventory.md) · [거래처·발주 검증](docs/qa/purchase.md)

<a id="shift"></a>

### 🔔 남은 재고와 미도착 수량을 어떻게 공유할까?

점주가 **재고 부족 알림**을 눌러 노을 본점의 품목 목록에서 버터 쿠키를 검색합니다. 현재고는 **15개**로 부족 기준인 24개보다 9개 적습니다. **재고 변동 이력**에서 판매·폐기·실사로 각각 몇 개가 줄었는지 확인합니다.

[![점주가 노을 본점의 버터 쿠키 부족 알림과 재고 변동 이력을 확인하고, 마감 점원과 다음 근무자가 미도착한 12개의 처리 방법을 글과 댓글로 공유하는 과정](docs/assets/scenarios/cookie-alert-handover.gif)](docs/assets/scenarios/cookie-alert-handover.mp4?raw=true)

[▶ 재고 부족 알림·변동 이력·인수인계 영상 받기 · 1분 6초 · 1080p](docs/assets/scenarios/cookie-alert-handover.mp4?raw=true)

패널만 열어 보면 미열람 상태가 유지됩니다. 다른 점포의 재고 알림을 누르면 [접근 권한을 확인하고 읽음 처리를 마친 뒤 점포를 전환](docs/contributions/yunah111111.md#case-notification-read-switch)합니다.

마감 점원은 **인수인계 게시판**에 주문한 24개 중 절반만 받았다고 적고, **남은 12개**가 도착하면 따로 실입고로 등록해 달라고 요청합니다. 다음 근무자는 마감 재고 15개를 확인했고 내일 오전에 미도착분을 거래처에 문의하겠다고 댓글을 남깁니다.

<a id="more-demos"></a>

### 🎞️ 업무별 추가 시연

질문을 펼쳐 장면을 보고, 영상을 눌러 **1080p MP4**를 받으세요.

<details>
<summary><strong>📊 쿠키가 작년보다 더 팔렸을까?</strong> · 18초</summary>

전포 로스터리의 월별 매출 차트를 **버터 쿠키 순판매량**으로 바꿉니다. 11월 막대에 마우스를 올리면 순판매량 731개와 전년 동월 733개가 함께 표시됩니다. 상세 표에서는 다른 달의 수량도 확인할 수 있습니다.

[![월별 매출 차트를 버터 쿠키 순판매량으로 바꾸고 11월 판매량과 전년 동월 판매량을 상세 표에서 확인하는 과정](docs/assets/scenarios/monthly-sales-detail.gif)](docs/assets/scenarios/monthly-sales-detail.mp4?raw=true)

</details>

<details>
<summary><strong>🧋 발주 0개와 산출 불가의 차이는?</strong> · 22초</summary>

노을 본점의 테이크아웃 컵은 **959개**가 남아 14일 예상 소모량과 안전재고를 충당합니다. 테라스점의 말차 파우더는 소비 기록이 부족하고 참고할 상권 자료도 없어 권장량을 제시하지 않습니다.

[![테이크아웃 컵은 추가 발주 0개, 말차 파우더는 산출 불가로 표시되는 이유를 두 점포의 추천 결과에서 확인하는 과정](docs/assets/scenarios/recommendation-zero-vs-unavailable.gif)](docs/assets/scenarios/recommendation-zero-vs-unavailable.mp4?raw=true)

</details>

<details>
<summary><strong>📝 발주 초안을 초기화하면?</strong> · 25초</summary>

노을 본점 점주가 원두 추천량 **7,800g**을 발주서에 옮기고 거래처와 발주일을 선택합니다. 수량을 7,500g으로 고친 뒤 저장 전에 **초기화**하면 발주 이력은 30건 그대로입니다.

[![추천받은 원두 7,800g을 새 발주서에서 7,500g으로 바꾼 뒤 초기화해 발주 건수가 유지되는 과정](docs/assets/scenarios/recommendation-order-draft.gif)](docs/assets/scenarios/recommendation-order-draft.mp4?raw=true)

</details>

<details>
<summary><strong>🔎 우유 발주량만 보려면?</strong> · 20초</summary>

발주 이력에서 흰 우유를 조회하고 **검색한 품목만 표시**를 켭니다. 목록 첫 줄에는 우유 4,022mL만 보이지만, 상세 화면을 열면 함께 주문한 원두 872g과 시럽 125mL도 확인할 수 있습니다.

[![흰 우유를 포함한 발주 10건에서 우유만 표시한 뒤 첫 발주서의 상세 화면에서 세 품목을 확인하는 과정](docs/assets/scenarios/order-item-filter.gif)](docs/assets/scenarios/order-item-filter.mp4?raw=true)

</details>

<details>
<summary><strong>🔐 누가 입고 수량을 고칠 수 있을까?</strong> · 19초</summary>

노을 본점 점원 두 명이 버터 쿠키 **12개**를 받은 기록을 엽니다. 두 사람 모두 입고 수량을 볼 수 있지만 **실입고 정정 권한**이 있는 점원에게만 수량과 사유를 입력하는 메뉴가 보입니다.

[![대시보드 담당과 입고 정정 담당이 같은 입고 기록을 열고 정정 권한이 있는 점원이 수량과 사유 입력란을 펼치는 과정](docs/assets/scenarios/receipt-permissions.gif)](docs/assets/scenarios/receipt-permissions.mp4?raw=true)

</details>

<details>
<summary><strong>⚠️ 폐기 수량을 잘못 입력하면?</strong> · 24초</summary>

버터 쿠키가 15개 남았을 때 점원이 **16개**를 입력하면 저장 버튼이 비활성화됩니다. **8개**를 입력하면 재고가 53.3% 줄어든다는 경고가 뜹니다. 점원은 수량을 1개로 고쳐 예상 재고 14개를 확인합니다.

[![쿠키 15개 중 16개 폐기는 저장이 차단되고 8개 폐기는 경고가 뜨며 1개로 고치면 예상 재고가 14개로 바뀌는 과정](docs/assets/scenarios/disposal-warning.gif)](docs/assets/scenarios/disposal-warning.mp4?raw=true)

</details>

### 🗂️ 개점부터 교대까지

| 상황 | 화면에서 이어지는 작업 | 확인할 결과 |
|---|---|---|
| 첫 매장 개점 | 점주 가입 → 점포 등록 → 첫 설정 체크리스트 | 품목과 단위, 초기 재고, 발주 설정, 알림 기준을 준비하고 미완료 단계부터 재개 |
| 두 매장의 실적 비교 | 3D 또는 카드로 점포 선택 → 대시보드 → 품목별 회전율 | 선택한 점포의 월별 매출·판매량과 재고 소진 속도 확인 |
| 재고 부족 대응 | 점주가 품목별 기준 설정 → 점원이 출고 → 점주가 헤더 알림·메일 확인 | 기준을 벗어난 품목과 당시 수량 확인. 같은 상태가 이어지면 다음 날 설정 시각에 재알림 |
| 근무 교대 | 점원이 인수인계에 미도착 수량 작성 → 다음 근무자가 댓글로 거래처 확인 일정 공유 | 대시보드 권한 없이도 열람 가능. [배정 회수 후에는 글과 댓글을 가리고 접근 거절 안내](https://github.com/heebaek200/stockflow/pull/291) |
| 다른 점주에게 질문 | 계정 메뉴 → 점주 게시판 → 제목·작성자 검색 → 댓글 | 점포를 선택하지 않아도 다른 점주와 운영 경험 공유 |
| 이용권 연장·환불 | 점주가 카카오페이·토스페이 테스트 채널로 결제 → 결제 내역 확인 → 환불 | 승인 건당 30일 부여. 획득 후 24시간 이내인 최신 미환불 이용권을 전액 환불하면 기간 원복. [목록에는 환불 완료, 상세에는 승인·환불 내역을 각각 표시](https://github.com/heebaek200/stockflow/pull/283) |
| 결제창을 닫은 뒤 승인 확인 오류 | 기존 결제 자동 조회 → 대기 상태면 **같은 결제 결과 다시 확인** | 새 결제창을 열지 않고 처음 결제한 건을 확인합니다. [승인이 끝난 뒤 목록 갱신에 실패해도 결과가 남습니다.](docs/contributions/yunah111111.md#case-approval-refresh) |

<details>
<summary><strong>🌓 대시보드와 모바일 판매 화면 개편 전후 비교</strong></summary>

[화면 개편 PR #209](https://github.com/heebaek200/stockflow/pull/209)에서 같은 업무를 개편 전, 라이트 모드, 다크 모드 순으로 비교한 검증 화면입니다.

**점주 · 월별 매출과 판매 순위, 재고 회전율을 한 화면에서 확인합니다.**

![점포 대시보드 개편 전과 개편 후 라이트·다크 모드의 매출, 판매 순위, 회전율 비교](docs/qa/evidence/frontend/issue-140/dashboard-1440.png)

**점원 · 판매 수량을 입력하며 판매 후 예상 재고를 미리 확인합니다.**

![모바일 판매 화면에서 2개 판매 전 42개와 판매 후 40개를 비교](docs/qa/evidence/frontend/issue-140/sales-390.png)

[발주 입력과 이력 화면](docs/qa/evidence/frontend/issue-140/orders-1440.png) · [전체 화면 설계와 와이어프레임](docs/screen-design.md#화면과-와이어프레임)

</details>

<a id="team"></a>

## 👥 팀 구성 및 개인별 기여

첫 사흘 동안 다섯 명이 같은 화면을 보며 매장 업무와 완료 기준을 정했습니다. 이후 [공통 기반 구현과 기술 검증](#design)을 병행하고, 수동 테스트에서는 서로의 기능을 교차 검증했습니다.

| 팀원별 포트폴리오 | 담당 영역과 구현 PR | 대표 기술 성과 |
|---|---|---|
| [**heebaek200**](https://github.com/heebaek200)<br>[🎯 대표 성과](docs/contributions/heebaek200.md#highlights)<br>[🧩 담당 영역](docs/contributions/heebaek200.md#implementation)<br>[🔗 검증 근거](docs/contributions/heebaek200.md#evidence) | 팀장 · 명세 주도 개발, 온보딩과 일정 관리, 공통 기반, AWS 배포, 공통 UI<br>[공통 기반](https://github.com/heebaek200/stockflow/pull/20) · [순차 배포](https://github.com/heebaek200/stockflow/pull/180) · [세션 격리](https://github.com/heebaek200/stockflow/pull/280) · [점포 관리](https://github.com/heebaek200/stockflow/pull/289) · [시연 환경](https://github.com/heebaek200/stockflow/pull/310) | **① [병렬 개발과 완료 기준](docs/contributions/heebaek200.md#case-dependency-management)**<br>이슈 68건에 선행 관계 279개를 연결했습니다. 점원 인증은 먼저 병합하고 이용권 만료 시 등록이 거절되는지 확인한 뒤 이슈를 닫았습니다. [결제 복구 검증과 화면 개선](docs/contributions/heebaek200.md#case-billing-qa-handoff)은 담당자와 완료 조건을 나눴습니다.<br><br>**② [로드 밸런싱과 무중단 배포](docs/contributions/heebaek200.md#case-alb-rollout)**<br>AWS 시연 환경에서 내부 ALB로 요청을 분산했습니다. 백엔드 순차 교체 전후 **683/683건**, [상태 검사 실패를 유도한 복구 시험](docs/contributions/heebaek200.md#case-alb-recovery)에서 **844/844건**의 HTTPS 요청이 재로그인 없이 성공했습니다. |
| [**JinwooLeeDev**](https://github.com/JinwooLeeDev)<br>[🎯 대표 성과](docs/contributions/JinwooLeeDev.md#highlights)<br>[🧩 담당 영역](docs/contributions/JinwooLeeDev.md#implementation)<br>[🔗 검증 근거](docs/contributions/JinwooLeeDev.md#evidence) | 소셜 인증과 점원 권한, 거래처·발주, 통계·회전율, 추천 설정·결과 화면, 게시판<br>[점원 권한](https://github.com/heebaek200/stockflow/pull/117) · [발주](https://github.com/heebaek200/stockflow/pull/149) · [게시판](https://github.com/heebaek200/stockflow/pull/183) · [번역 실험](https://github.com/heebaek200/stockflow/issues/141#issuecomment-8135039391) · [다국어 기능 브랜치](https://github.com/heebaek200/stockflow/pull/302) | **① [게시판 조회 성능](docs/contributions/JinwooLeeDev.md#case-board-query-plan)**<br>게시글 30만 건을 단일 클라이언트로 조회했습니다. 전체 목록 첫 페이지 응답 중앙값은 조회 분리로 **964.33 → 365.80ms**, 복합 인덱스 3개 적용 후 **46.05ms**로 줄었습니다.<br><br>**② [번역과 발주 추천의 호출량 관리](docs/contributions/JinwooLeeDev.md#case-translation-budget)**<br>[합성 데이터로 세 언어 21개 시나리오](docs/contributions/JinwooLeeDev.md#case-translation-validation)를 검증했습니다. 다국어 PR에서는 Redis로 두 서버의 사용량을 합산했습니다. 모의 번역 서버로 시험했을 때 번역을 재사용하면 추가 호출은 **0회**였습니다. |
| [**a67286268-oss**](https://github.com/a67286268-oss)<br>[🎯 대표 성과](docs/contributions/a67286268-oss.md#highlights)<br>[🧩 담당 영역](docs/contributions/a67286268-oss.md#implementation)<br>[🔗 검증 근거](docs/contributions/a67286268-oss.md#evidence) | DB 제약, 품목과 재고 변동, 실입고 화면, 알림 API, 추천 산정·설명과 발주 연계, 결제 장애 검증<br>[추천 계산](https://github.com/heebaek200/stockflow/pull/181) · [중복 방지](https://github.com/heebaek200/stockflow/pull/277) · [수량 경고](https://github.com/heebaek200/stockflow/pull/281) · [발주 초안](https://github.com/heebaek200/stockflow/pull/300) · [결제 복구 검증](https://github.com/heebaek200/stockflow/pull/301) | **① [입고·판매·출고 중복 방지](docs/contributions/a67286268-oss.md#case-receipt-retry)**<br>응답이 끊긴 실입고를 재확인해도 입고는 **1건**만 남았습니다. [판매·출고로 확장](https://github.com/heebaek200/stockflow/pull/277)해 같은 요청 키로 10개 차감을 동시에 제출해도 100개 중 **90개**가 남았습니다.<br><br>**② [발주 추천 근거와 산출 불가 안내](docs/contributions/a67286268-oss.md#case-receipt-cancellation)**<br>상권 자료가 없을 때 **입고 9회·관측 7일**과 **입고 10회·관측 6일**을 대조했습니다. 각각 부족한 조건을 실제 값과 함께 안내하고 산출 불가 건은 추천 이력에 남기지 않았습니다. |
| [**life-random**](https://github.com/life-random)<br>[🎯 대표 성과](docs/contributions/life-random.md#highlights)<br>[🧩 담당 영역](docs/contributions/life-random.md#implementation)<br>[🔗 검증 근거](docs/contributions/life-random.md#evidence) | 점포 관리·첫 설정, Three.js 점포 선택·점원 업무, 알림 발송과 화면, 공통 인가, 점주 계정<br>[3D 점포](https://github.com/heebaek200/stockflow/pull/158) · [알림 메일](https://github.com/heebaek200/stockflow/pull/169) · [점포 권한](https://github.com/heebaek200/stockflow/pull/214) · [점주 계정](https://github.com/heebaek200/stockflow/pull/284) · [점포 정보창](https://github.com/heebaek200/stockflow/pull/299) | **① [공통 권한 검사의 DB 연결 관리](docs/contributions/life-random.md#case-authorization-pool)**<br>권한 검사를 마친 뒤 업무 트랜잭션을 시작하도록 순서를 바꿨습니다. DB 연결 5개로 현재고를 동시에 20회 조회했을 때 실패가 **18건 → 0건**으로 줄었습니다.<br><br>**② [3D 점포 선택과 정보창 분리](docs/contributions/life-random.md#case-store-focus-panel)**<br>정보창이 점포를 가려 터치할 수 없던 문제를 해결했습니다. 확대 중에는 스와이프와 좌우 버튼으로 이동하며, **일곱 가지 화면 크기**에서 선택한 점포와 실제 진입한 점포가 일치했습니다. |
| [**yunah111111**](https://github.com/yunah111111)<br>[🎯 대표 성과](docs/contributions/yunah111111.md#highlights)<br>[🧩 담당 영역](docs/contributions/yunah111111.md#implementation)<br>[🔗 검증 근거](docs/contributions/yunah111111.md#evidence) | 결제·이용권·환불, 판매·출고·정정·실사 화면, 공통 API·비동기 요청, 알림 이동, 추천 설정 안내<br>[이용권](https://github.com/heebaek200/stockflow/pull/116) · [실사](https://github.com/heebaek200/stockflow/pull/185) · [비동기 조회](https://github.com/heebaek200/stockflow/pull/220) · [자동 읽음](https://github.com/heebaek200/stockflow/pull/285) · [추천 설정](https://github.com/heebaek200/stockflow/pull/303) · [승인 재확인](https://github.com/heebaek200/stockflow/pull/306) | **① [중복 환불 방지](docs/contributions/yunah111111.md#case-refund-confirmation)와 [결제 결과 보존](docs/contributions/yunah111111.md#case-approval-refresh)**<br>환불 응답이 끊기면 기존 요청 번호로 결과를 확인합니다. 결제 상태가 확정된 뒤에는 목록과 이용권 조회를 실패시킨 **여섯 조건**에서도 결과가 남았습니다.<br><br>**② [결제 이력 일괄 조회](docs/contributions/yunah111111.md#case-payment-history)**<br>개발 환경에서 결제 이력 20·50·100건 모두 **SQL 5회**로 조회했습니다. 100건 조회 시 SQL은 532회에서 5회로, 응답 시간은 **534.72 → 192.25ms**로 줄었습니다. |

<a id="stack"></a>

## 🛠️ 주요 기술 스택

| 구분 | 기술 | StockFlow에서 맡은 일 |
|---|---|---|
| 화면 | React 19, Vite 8, Tailwind CSS 4, JavaScript | 브라우저에서 화면을 구성하고 점주와 점원의 업무 동선 분리 |
| 시각화 | Chart.js 4, Three.js 0.187.0 | 월별 실적·발주량 차트, 점포 선택과 점원 업무의 3D 장면 |
| 서버 | Java 21, Spring Boot 4.1.1, Spring MVC, Spring Data JPA, Gradle | REST API, 입력 검증, 재고·발주·결제 트랜잭션 |
| 인증과 권한 | Spring Security, OAuth 2.0 Client, JWT, Redis 7.4 | Google·네이버 로그인, 로그인 상태 공유, 점포별 접근 검사 |
| 데이터 | MySQL 8.4, Hibernate, 버전별 제약 SQL | 현재고와 변동 이력 저장, 데이터 제약 적용과 스키마 검증 |
| 외부 연동 | Spring AI 2.0.3, Gemini, PortOne V2, Spring Mail | 추천 설명, 카카오페이·토스페이 테스트 결제와 환불, 이메일 발송 |
| 테스트 | JUnit, Spring Boot Test, Node.js Test Runner, jsdom, Playwright, Mailpit | API와 DB 통합 검증, 화면 회귀 테스트, 로컬 메일 확인 |
| 빌드와 배포 | GitHub Actions, Docker Compose, Nginx, AWS EC2·ECR·RDS·ALB·SSM | PR 빌드와 테스트, 시연 서버 순차 배포와 복구 |

[서버 의존성](build.gradle) · [프런트엔드 의존성](frontend/package.json) · [Three.js 로딩](frontend/src/components/three/ThreeStorePicker.jsx)

<a id="features"></a>

## 🧩 프로젝트 특화 기술

<table>
<tr>
<td width="50%" valign="top">
<strong>🧾 실입고·판매·출고의 재시도 구분</strong><br><br>
응답이 끊기면 처음 보낸 요청 번호로 저장 결과를 확인합니다. 같은 품목과 수량이라도 별개의 거래라면 새 번호를 씁니다. 판매와 출고는 요청 번호를 따로 관리합니다.<br><br>
<a href="src/main/java/com/stockflow/stockflow/inventory/service/StockAttemptService.java">공통 처리</a> · <a href="docs/contributions/a67286268-oss.md#case-receipt-retry">동시 요청 검증</a>
</td>
<td width="50%" valign="top">
<strong>⚖️ 실사하는 동안에도 판매가 이어질 때</strong><br><br>
실사 시작 시 읽은 재고 버전을 저장 시점에 비교합니다. 버전이 달라지면 그동안의 변동을 보여 주고, 최신 재고를 기준으로 다시 확인하게 합니다.<br><br>
<a href="src/main/java/com/stockflow/stockflow/inventory/service/StockChangeService.java">재고 변경 처리</a> · <a href="frontend/test/inventoryStocktakeScreen.test.js">실사 화면 테스트</a>
</td>
</tr>
<tr>
<td valign="top">
<strong>📊 매장 이력과 상권 자료로 발주량 산정</strong><br><br>
매장 이력이 부족하면 같은 품목과 단위의 상권 자료를 찾습니다. 매장 평균을 계산할 때는 소모 기록이 없는 마감일을 0으로 세고, 기록도 마감도 없는 날은 제외합니다.<br><br>
<a href="docs/business-rules.md#카페-발주량-산정">수요 계산 기준</a>
</td>
<td valign="top">
<strong>💡 Gemini가 응답하지 않아도 발주량을 보여 주는 방법</strong><br><br>
서버가 <a href="src/main/java/com/stockflow/stockflow/recommendation/service/RecommendationFacade.java">수량과 계산 근거를 먼저 저장</a>합니다. Gemini가 다른 수량을 보내면 설명을 버립니다. <a href="docs/deployment/issue-115-demo-ai-explanation.md">시연 서버에서 시간 초과를 유도했을 때</a>도 권장량 <strong>18,300g</strong>을 그대로 반환했습니다.<br><br>
<a href="docs/contributions/a67286268-oss.md#case-ai-circuit-breaker">서킷 브레이커</a> · <a href="docs/contributions/a67286268-oss.md#case-ai-json-validation">JSON 검증</a> · <a href="docs/contributions/a67286268-oss.md#case-ai-store-isolation">점포별 호출 제한</a> · <a href="docs/contributions/a67286268-oss.md#case-ai-late-success">늦은 성공 응답</a>
</td>
</tr>
<tr>
<td valign="top">
<strong>🔑 두 서버가 공유하는 로그인과 권한 회수</strong><br><br>
두 서버가 Redis 세션의 계정 UUID와 인증 버전을 DB와 대조합니다. 같은 숫자 ID를 새 계정이 받아도 이전 로그인을 이어받지 않습니다. 점포 배정과 권한은 업무 요청마다 확인합니다.<br><br>
<a href="docs/deployment/issue-85-aws-two-app-servers.md">두 서버 검증</a> · <a href="docs/contributions/heebaek200.md#case-account-identity">동일 ID 재사용 시험</a>
</td>
<td valign="top">
<strong>💳 결제 확인과 이용권 중복 지급 방지</strong><br><br>
결제사에서 승인한 뒤 내부 저장이 실패해도 같은 결제 ID로 다시 확인할 수 있습니다. 동시에 두 요청이 들어온 시험에서 이용권은 한 건만 생겼고 두 응답의 만료 시각이 같았습니다.<br><br>
<a href="docs/deployment/issue-114-demo-pg-testing.md">테스트 결제 기록</a> · <a href="src/test/java/com/stockflow/stockflow/billing/service/PaymentTransactionsConcurrencyIntegrationTest.java">동시 승인 테스트</a> · <a href="docs/contributions/a67286268-oss.md#case-payment-rollback">저장 실패 복구</a>
</td>
</tr>
<tr>
<td valign="top">
<strong>🏪 3D와 카드로 점포 선택</strong><br><br>
3D 모델과 카드가 선택한 점포 ID를 공유합니다. 점포를 여는 동안에는 다른 점포로 선택이 바뀌지 않도록 입력을 잠그고, 3D를 표시할 수 없어도 카드로 진입할 수 있습니다.<br><br>
<a href="frontend/e2e/storeSelection.mjs">점포 전환 테스트</a> · <a href="docs/technical-validation/threejs-store-selection.md">3D 검증</a> · <a href="docs/contributions/life-random.md#case-store-focus-panel">모델 가림과 초점 검증</a>
</td>
<td valign="top">
<strong>☁️ AWS 순차 배포와 자동 복구</strong><br><br>
한 서버가 요청을 처리하는 동안 다른 서버를 교체합니다. 첫 서버가 상태 검사에 실패하면 이전 이미지로 되돌리고 다음 서버의 배포를 중단합니다.<br><br>
<a href="deploy/demo/rollout.py">배포 제어 코드</a> · <a href="docs/deployment/issue-86-alb-rolling-deployment.md#alb-recovery">복구 기준</a>
</td>
</tr>
</table>

<a id="troubleshooting"></a>

## 🧰 트러블슈팅과 기술적 의사 결정

팀원마다 직접 해결한 문제와 기술적 의사 결정을 한 건씩 소개합니다. 카드의 링크는 각자 포트폴리오에서 재현 조건과 검증 결과, 관련 이슈와 PR을 정리한 문단으로 이어집니다.

<table>
<tr>
<th colspan="2" align="left">👤 <a href="docs/contributions/heebaek200.md#member-heebaek200">heebaek200</a>　·　설계와 팀 운영　·　<a href="docs/contributions/heebaek200.md#toc-heebaek200">사례 19건 보기 →</a></th>
</tr>
<tr>
<td width="50%" valign="top">
<sub>🛠️ 트러블슈팅</sub><br>
<strong>점포 목록을 고치다 점원 명세가 바뀌었습니다</strong><br><br>
목록마다 반복되던 페이지 규칙을 한곳에 모았습니다. 이미 개발 중인 기능은 담당 이슈에 남겨 병합 뒤 서버와 화면에 순서대로 적용했습니다.<br><br>
<a href="docs/contributions/heebaek200.md#case-pagination-contract"><strong>명세 충돌과 이관 과정 보기 →</strong></a>
</td>
<td width="50%" valign="top">
<sub>🧭 기술적 의사 결정</sub><br>
<strong>이용권이 준비되기 전에 점원 인증을 끝낼 수 있을까?</strong><br><br>
선행 이슈를 연결하고 인증 구현과 연동 검증을 나눴습니다. 첫 PR을 병합한 뒤에도 실제 이용권으로 등록 거절과 데이터 보존을 확인할 때까지 이슈를 열어 뒀습니다.<br><br>
<a href="docs/contributions/heebaek200.md#case-dependency-management"><strong>병렬 개발과 이슈 종료 기준 보기 →</strong></a>
</td>
</tr>
<tr>
<th colspan="2" align="left">👤 <a href="docs/contributions/JinwooLeeDev.md#member-jinwooleedev">JinwooLeeDev</a>　·　게시판 성능과 점원 인증　·　<a href="docs/contributions/JinwooLeeDev.md#toc-jinwooleedev">사례 14건 보기 →</a></th>
</tr>
<tr>
<td valign="top">
<sub>🛠️ 트러블슈팅</sub><br>
<strong>인덱스를 추가했는데 게시판이 더 느려진 이유</strong><br><br>
게시글 30만 건을 단일 클라이언트로 조회했습니다. 쿼리를 분리하니 전체 첫 페이지 중앙값은 964.33ms에서 365.80ms로 줄었지만 제목 검색은 느려졌습니다. 실행 계획을 보고 복합 인덱스 3개를 적용하자 전체 첫 페이지가 <strong>46.05ms</strong>로 줄었습니다.<br><br>
<a href="docs/contributions/JinwooLeeDev.md#case-board-query-plan"><strong>실행 계획과 전후 측정표 보기 →</strong></a>
</td>
<td valign="top">
<sub>🧭 기술적 의사 결정</sub><br>
<strong>다른 서버에 남은 점원 로그인은 언제 끊을까?</strong><br><br>
비밀번호 변경은 인증 버전으로 모든 기기에 반영했습니다. 점포 배정이나 업무 권한이 바뀌면 다음 요청에서 해당 업무를 허용할지 다시 판단합니다.<br><br>
<a href="docs/contributions/JinwooLeeDev.md#case-staff-token-version"><strong>인증과 업무 권한을 나눈 기준 보기 →</strong></a>
</td>
</tr>
<tr>
<th colspan="2" align="left">👤 <a href="docs/contributions/a67286268-oss.md#member-a67286268-oss">a67286268-oss</a>　·　재고 정합성과 발주 추천 AI　·　<a href="docs/contributions/a67286268-oss.md#toc-a67286268-oss">사례 19건 보기 →</a></th>
</tr>
<tr>
<td valign="top">
<sub>🛠️ 트러블슈팅</sub><br>
<strong>응답이 끊긴 입고일까, 같은 수량의 새 배송일까?</strong><br><br>
배송마다 요청 번호를 부여했습니다. 동료가 서버의 저장 직후 응답을 끊고 브라우저에서 같은 요청을 다시 보냈습니다. 두 요청 뒤에도 <strong>입고는 1건, 재고는 3개</strong>였습니다.<br><br>
<a href="docs/contributions/a67286268-oss.md#case-receipt-retry"><strong>요청 재전송과 DB 대조 결과 보기 →</strong></a>
</td>
<td valign="top">
<sub>🧭 기술적 의사 결정</sub><br>
<strong>12개는 확인, 13개는 경고, 언제 저장을 막을까?</strong><br><br>
판매량이 평소보다 많으면 점원이 수량을 다시 확인할 수 있습니다. 확인창을 띄운 사이 다른 사람이 먼저 70개를 팔았다면 서버가 남은 30개를 기준으로 저장을 거절합니다.<br><br>
<a href="docs/contributions/a67286268-oss.md#case-quantity-warning"><strong>경고와 저장 거절의 경계 보기 →</strong></a>
</td>
</tr>
<tr>
<th colspan="2" align="left">👤 <a href="docs/contributions/life-random.md#member-life-random">life-random</a>　·　공통 인가와 점포 진입　·　<a href="docs/contributions/life-random.md#toc-life-random">사례 15건 보기 →</a></th>
</tr>
<tr>
<td valign="top">
<sub>🛠️ 트러블슈팅</sub><br>
<strong>순차 조회는 통과했지만 동시 조회 20건 중 18건이 실패했습니다</strong><br><br>
업무 처리가 DB 연결 5개를 점유한 채 권한 검사용 연결을 기다렸습니다. 인가를 마친 뒤 업무 트랜잭션을 시작하자 같은 부하에서 <strong>실패가 0건</strong>이 됐습니다.<br><br>
<a href="docs/contributions/life-random.md#case-authorization-pool"><strong>연결 대기 원인과 재현 조건 보기 →</strong></a>
</td>
<td valign="top">
<sub>🧭 기술적 의사 결정</sub><br>
<strong>3D 장면이 뜨기 전 누른 첫 방향키는 어디로 갈까?</strong><br><br>
3D가 준비되기 전에 고른 점포를 카드에 먼저 표시합니다. 점주가 그사이 다른 링크로 이동했다면 선택 표시만 유지하고 키보드 초점은 옮기지 않습니다.<br><br>
<a href="docs/contributions/life-random.md#case-store-selection"><strong>로딩 중에도 선택을 이어 가는 방법 보기 →</strong></a>
</td>
</tr>
<tr>
<th colspan="2" align="left">👤 <a href="docs/contributions/yunah111111.md#member-yunah111111">yunah111111</a>　·　결제 재확인과 환불　·　<a href="docs/contributions/yunah111111.md#toc-yunah111111">사례 15건 보기 →</a></th>
</tr>
<tr>
<td valign="top">
<sub>🛠️ 트러블슈팅</sub><br>
<strong>승인이 끝났는데 결제 내역이 사라진다면?</strong><br><br>
승인을 확인한 뒤 목록 조회가 실패하면 이미 받은 결과까지 사라졌습니다. 오류 처리를 나눠 목록과 이용권을 모두 읽지 못해도 승인 상태를 유지했습니다.<br><br>
<a href="docs/contributions/yunah111111.md#case-approval-refresh"><strong>확정 상태를 지킨 여섯 가지 검증 보기 →</strong></a>
</td>
<td valign="top">
<sub>🧭 기술적 의사 결정</sub><br>
<strong>환불 응답이 끊기면 이용권은 언제 되돌릴까?</strong><br><br>
결과가 불분명할 때는 기존 요청 번호로 처리 상태를 확인합니다. 다른 탭의 재확인이 새 환불로 이어지지 않도록 하고, 성공이 확정되면 이용 기간을 되돌립니다.<br><br>
<a href="docs/contributions/yunah111111.md#case-refund-confirmation"><strong>환불 확정과 이용권 복구 조건 보기 →</strong></a>
</td>
</tr>
</table>

### 📚 전체 사례 82건

[팀원별 전체 목차](docs/troubleshooting/README.md#case-index)에서 트러블슈팅 50건과 기술적 의사 결정 32건을 살펴볼 수 있습니다.

[![팀원별 트러블슈팅과 기술적 의사 결정 82건 전체 목차 열기](docs/assets/troubleshooting.svg)](docs/troubleshooting/README.md#case-index)

[📚 설계 결정 기록](docs/decision-log.md)

<a id="architecture"></a>

## 🏗️ 시스템 아키텍처

시연 환경에서 브라우저는 같은 HTTPS 주소로 화면과 API를 요청합니다. 서버 A의 Nginx가 React 정적 파일을 제공하고, 내부 로드 밸런서가 API 요청을 두 백엔드에 분산합니다.

```mermaid
flowchart LR
    Browser["브라우저 · React"] -->|HTTPS| Web["Nginx · 서버 A"]
    Web -->|"/api/"| LB["내부 ALB"]
    LB --> A["Spring Boot · 서버 A"]
    LB --> B["Spring Boot · 서버 B"]
    A --> DB["RDS MySQL · 업무 기록"]
    B --> DB
    A --> Session["Redis · 서버 A의 공유 세션"]
    B --> Session
```

두 백엔드는 로그인 상태와 매장 데이터를 공유합니다. [순차 배포 검증](docs/deployment/issue-86-alb-rolling-deployment.md#02-2-배포-중-유지할-서비스와-장애-범위)은 백엔드를 한 대씩 교체하는 범위입니다. Nginx와 Redis가 함께 있는 서버 A 전체가 중단되면 외부 접속과 로그인 유지가 보장되지 않습니다.

[![기술과 아키텍처 해설 열기 · 브라우저 요청부터 Redis, 복수 서버와 무중단 배포까지](docs/assets/architecture.svg)](docs/tech-stack.md)

<a id="structure"></a>

## 📁 프로젝트 구조

### 🌳 주요 폴더 트리

```text
stockflow/
├── frontend/
│   ├── public/                         파비콘과 글꼴
│   ├── src/
│   │   ├── app/ · auth/ · api/         화면 경로, 로그인 상태, API 요청
│   │   ├── pages/ · components/        업무 화면과 공통 UI
│   │   └── async/ · hooks/ · utils/    비동기 처리와 공통 함수
│   ├── mocks/                          개발용 모의 응답
│   └── test/ · e2e/                    단위·화면 테스트와 브라우저 검증
├── src/main/
│   ├── java/com/stockflow/stockflow/
│   │   ├── _core/                      설정, 공통 응답과 오류 처리
│   │   ├── account/ · store/           계정, 인증, 점포와 권한
│   │   ├── inventory/ · ordering/      재고, 거래처와 발주
│   │   ├── recommendation/             대시보드, 회전율과 발주 추천
│   │   └── billing/ · notification/ · board/
│   └── resources/db/                   스키마, 제약 SQL, 시연 데이터
├── src/test/                           백엔드 테스트
├── scripts/                            시연 데이터 검증과 게시판 성능 측정
├── deploy/demo/                        AWS 시연 배포 설정과 실행 파일
├── .github/workflows/                  CI, 시연 배포, 일일 리포트
└── docs/                               설계, 기술 검증, QA와 운영 문서
```

<a id="erd"></a>

### 🗃️ 요약 ERD

점포의 품목을 중심으로 **주문한 수량**, **실제로 받은 수량**, **현재 남은 수량**을 구분합니다.

```mermaid
erDiagram
    owner ||--o{ store : owns
    store ||--o{ staff_assignment : has
    staff ||--|| staff_assignment : belongs_via
    store ||--o{ item : owns
    item ||--|| stock_balance : tracked_in
    stock_balance ||--o{ stock_movement : has
    stock_balance ||--o{ stocktake : counts
    item ||--o{ recommendation_snapshot : records
    item ||--o{ purchase_order_line : ordered_as
    purchase_order ||--|{ purchase_order_line : contains
    item ||--o{ stock_receipt_line : received_as
    stock_receipt ||--|{ stock_receipt_line : contains
```

[전체 33개 테이블과 제약](docs/database-design.md) · [결제·이용권·알림·게시판을 포함한 ERD](docs/database-design.md#핵심-erd)

<a id="api"></a>

### 🧭 주요 URL 및 API 매핑

화면의 `:storeId`와 API의 `{storeId}`에는 선택한 점포 번호가 들어갑니다. 예를 들어 `/stores/3/receipts`에서 저장하면 `POST /api/stores/3/receipts`를 호출합니다.

| 업무 | 화면 URL | 대표 API |
|---|---|---|
| 점주 가입 | `/signup` | `POST /api/auth/owners/signup` |
| 점주·점원 로그인 | `/login` | `POST /api/auth/owners/login` · `POST /api/auth/staff/login` |
| 점주 내 계정 | `/account` · `/account/password` | `PUT /api/auth/owners/me/display-name` · `PUT /api/auth/owners/me/password` |
| 점포 선택·등록·삭제 | `/stores` · `/stores/new` | `GET /api/stores` · `POST /api/stores` · `DELETE /api/stores/{storeId}` |
| 첫 설정 | `/stores/:storeId/onboarding` | `GET /api/stores/{storeId}/onboarding` |
| 점원 권한 | `/staff` | `PUT /api/staff/{staffId}/permissions` |
| 대시보드 | `/stores/:storeId/dashboard` | `GET /api/stores/{storeId}/dashboard` |
| 품목·재고 | `/stores/:storeId/items` | `GET /api/stores/{storeId}/items` |
| 실입고 | `/stores/:storeId/receipts` | `POST /api/stores/{storeId}/receipts` |
| 실입고·판매 수량 확인 | 실입고·판매 저장 전 | `POST /api/stores/{storeId}/receipts/quantity-check` · `POST /api/stores/{storeId}/sales/quantity-check` |
| 판매 | `/stores/:storeId/sales` | `POST /api/stores/{storeId}/sales` |
| 출고 | `/stores/:storeId/issues` | `POST /api/stores/{storeId}/issues` |
| 실사 | `/stores/:storeId/stocktakes` | `POST /api/stores/{storeId}/stocktakes` |
| 거래처 | `/suppliers` | `GET /api/suppliers` |
| 발주 | `/stores/:storeId/orders` | `POST /api/stores/{storeId}/orders` |
| 발주 추천 | `/stores/:storeId/recommendations` | `POST /api/stores/{storeId}/recommendations` |
| 추천 이력 | `/stores/:storeId/recommendations/history` | `GET /api/stores/{storeId}/recommendations` |
| 알림 설정 | `/stores/:storeId/settings` | `PUT /api/stores/{storeId}/settings/stock-alerts` |
| 알림 개별 읽음 | 헤더 알림 | `PATCH /api/notifications/{notificationId}/read` |
| 점주 게시판 | `/owner-posts` | `GET /api/owner-posts` |
| 인수인계 | `/stores/:storeId/handover-posts` | `GET /api/stores/{storeId}/handover-posts` |
| 이용권 결제·환불 | `/billing` | `POST /api/payments` · `POST /api/payments/{paymentId}/refunds` |

[화면별 접근 조건](docs/screen-design.md#화면과-와이어프레임) · [전체 API와 오류 코드](docs/api-design.md) · [프런트엔드 경로](frontend/src/app/routes.js)

<a id="design"></a>

## 📐 명세 주도 개발과 설계 문서

**10개를 주문하고 6개만 받았다면 재고는 얼마나 늘어야 할까요?** 발주를 등록할 때 10개를 더하고 입고를 기록할 때 6개를 또 더하면, 매장에 도착한 물건은 6개인데 장부에는 16개가 늘어납니다. 팀은 [실제로 받은 6개만 재고에 더하고 나머지 4개는 도착할 때 별도로 기록](docs/decision-log.md#2026-12-01-실입고-기록과-재고-정정)하기로 했습니다.

화면과 API를 나눠 맡은 다섯 명이 같은 업무를 다르게 해석하지 않도록 **명세 주도 개발**(Spec-Driven Development, SDD)을 도입했습니다. 코드를 작성하기 전에 **어떤 상황에서 무엇이 바뀌고 무엇은 그대로 남아야 하는지** 구체적인 예시로 합의했습니다. AI에 구현을 요청할 때도 이 조건을 제시하고, 생성된 코드와 테스트가 조건을 충족하는지 담당자가 직접 확인했습니다.

### 🧭 첫 사흘의 공동 설계에서 기능별 개발까지

11월 30일부터 12월 2일까지 [팀 전원이 한 화면을 보며](https://github.com/heebaek200/stockflow/issues/1) 점주와 점원의 업무를 순서대로 짚었습니다. 발주와 실입고처럼 서로 연결된 업무는 어느 단계에서 재고를 바꿀지 정하고, [설계 결정 기록](docs/decision-log.md)에 그 이유와 검증 기준을 함께 남겼습니다.

| 단계 | 팀이 함께 정한 일과 나눠 맡은 일 |
|---|---|
| **일괄 설계 프로토콜** | 한 가지 업무를 놓고 요구사항부터 화면, API, DB 제약까지 함께 검토했습니다. [초기 설계](https://github.com/heebaek200/stockflow/pull/15)에서 API 83개와 테이블 27개, 와이어프레임 21개를 정리하고 [결제·인증·DB 규칙](https://github.com/heebaek200/stockflow/pull/18)을 보완했습니다. |
| **기술 검증 분담** | [12월 2일에 검증 과제 6건을 나눴습니다.](https://github.com/heebaek200/stockflow/discussions/8#discussioncomment-20077779) JinwooLeeDev는 [인증](https://github.com/heebaek200/stockflow/pull/16)과 [추천 수식](https://github.com/heebaek200/stockflow/pull/40), a67286268-oss는 [AI 설명](https://github.com/heebaek200/stockflow/pull/17)과 [상권 데이터](https://github.com/heebaek200/stockflow/pull/28), yunah111111은 [결제·환불](https://github.com/heebaek200/stockflow/pull/53), life-random은 [3D 점포 선택](https://github.com/heebaek200/stockflow/pull/152)을 검증했습니다. |
| **고속 구현 프로토콜** | 검증이 진행되는 동안 팀장은 합의된 명세에서 여러 기능이 함께 쓸 부분을 추려 구현했습니다. 12월 3일에 [이메일 인증부터 가입·로그인·로그아웃까지 확인](https://github.com/heebaek200/stockflow/issues/19#issuecomment-7361681675)하고 [데이터 접근 계층, 공통 오류 응답, React 입력 폼과 CI](https://github.com/heebaek200/stockflow/pull/20)를 병합했습니다. |
| **기능별 구현과 리뷰** | [팀의 SDD 작업 절차](https://github.com/heebaek200/stockflow/wiki/AI-작업-절차와-프로젝트-공통-규칙#명세-주도-개발sdd-작업-절차)에 따라 구현 전에 이슈에서 작업 범위와 인수 조건을 확정했습니다. 담당자는 PR에 조건별 검증 결과와 확인하지 못한 항목을 남기고, 리뷰어는 같은 조건으로 코드와 테스트를 대조했습니다. |

[설계 이슈 #1](https://github.com/heebaek200/stockflow/issues/1)에서 정한 이메일 인증 시점과 로그인 상태 저장 방식은 [명세 보완 #18](https://github.com/heebaek200/stockflow/pull/18)을 거쳐 [공통 구현 #20](https://github.com/heebaek200/stockflow/pull/20)으로 이어졌습니다. 12월 3일에 가입과 로그인을 연결하고 Redis에 로그인 상태를 저장했습니다.

### ⚖️ 점주가 재고를 세는 동안 점원이 원두를 사용했다면?

**INV-004 재고 실사**에는 [실사 도중 재고가 바뀌면 최신 수량과 변동 내역을 보여 주고 재확인을 받는다](docs/business-rules.md#재고와-판매-규칙)는 규칙이 있습니다. 팀장은 이를 서버와 화면의 인수 조건으로 나누고 두 이슈에 같은 기능 번호를 붙였습니다.

**장부와 실물의 차이 3g 중 실사로 차감한 양은 1g입니다.** 점주가 97g을 세는 사이 점원이 2g을 사용해 장부가 100g에서 98g으로 바뀌었습니다. 서버가 첫 저장을 거절했고, 점주가 출고 내역을 확인한 뒤 다시 저장하자 1g만 조정됐습니다.

<details>
<summary><strong>📐 설계 기록 164줄과 재고 실사 구현·교차 검증 보기</strong></summary>

<table>
<tr>
<td rowspan="5" width="36%" valign="middle">
<a href="docs/assets/collaboration/sdd-masked.png"><img src="docs/assets/collaboration/sdd-masked.png" width="100%" alt="설계 기록 164줄 중 재고 실사의 테이블 29행, 화면 55행, 저장 API 94행을 강조한 공개용 캡처"></a><br>
<sub>PR #18 당시 공개 명세와 병합 기록을 재구성한 화면입니다. 커밋 식별자는 가렸습니다.</sub><br>
<a href="docs/assets/collaboration/sdd-masked.png"><strong>🔎 설계 기록 164줄 확대하기</strong></a>
</td>
<td width="64%" valign="middle">
<strong>📐 한 기능을 세 곳에서 확인하기</strong><br><br>
초기 명세의 <strong>테이블 27개 · 화면 21개 · API 83개</strong> 중 재고 실사에 해당하는 세 줄을 초록색으로 표시했습니다. 장부에 100g이 남아 있고 점주가 직접 센 수량은 97g인 상황입니다.
</td>
</tr>
<tr>
<td valign="middle">
<strong>🗄️ 29행 · 무엇을 기록할까?</strong><br><br>
<a href="docs/database-design.md#stocktake--실사">실사 테이블</a>에 점주가 직접 센 수량과 실사 시작 시점의 재고 버전을 기록합니다. 점원이 사용한 양과 실사로 조정한 양은 <a href="docs/database-design.md#핵심-erd">재고 변동 이력</a>에서 구분합니다.
</td>
</tr>
<tr>
<td valign="middle">
<strong>🖥️ 55행 · 점주에게 무엇을 보여 줄까?</strong><br><br>
<a href="docs/screen-design.md#입력과-목록">화면 설계</a>와 <a href="https://heebaek200.github.io/stockflow/design/wireframes/stocktakes.html">실사 와이어프레임</a>을 바탕으로 yunah111111이 <a href="https://github.com/heebaek200/stockflow/issues/47">화면 #47</a>을 구현했습니다. 수량이 바뀌어도 입력한 97g은 유지하고 최신 재고와 변동 내역을 보여 줍니다. <a href="https://github.com/heebaek200/stockflow/pull/185">점주가 다시 확인한 뒤에만 저장합니다.</a>
</td>
</tr>
<tr>
<td valign="middle">
<strong>🔌 94행 · 서버는 언제 저장을 멈출까?</strong><br><br>
a67286268-oss가 <a href="https://github.com/heebaek200/stockflow/issues/46">서버 #46</a>에서 <a href="docs/api-design.md#post-api-stores-storeid-stocktakes">실사 저장 API</a>를 구현했습니다. 실사 시작 후 점원이 2g을 출고하면 재고 버전이 달라집니다. 서버는 <a href="https://github.com/heebaek200/stockflow/pull/142"><code>409 STOCKTAKE_STALE</code>을 반환하고 실사 기록을 추가하지 않습니다.</a>
</td>
</tr>
<tr>
<td valign="middle">
<strong>🧪 점주와 점원 계정으로 함께 검증한 결과</strong><br><br>
heebaek200이 <a href="docs/requirements.md#mvp-기능과-완료-기준">완료 기준</a>에 따라 <a href="docs/qa/inventory.md#검증-항목">수동 테스트 05a·05b</a>를 진행하고 <a href="https://github.com/heebaek200/stockflow/pull/237">화면과 DB 이력</a>을 대조했습니다. 첫 저장에서 현재고 98g과 출고 내역이 표시됐습니다. 점주가 97g을 재확인하자 실사 조정은 한 번만 기록됐습니다.<br><br>
<strong>장부와 실물의 차이 3g = 점원 출고 2g + 실사 조정 1g</strong>
</td>
</tr>
</table>

</details>

### 🔁 구현 중 공통 명세가 바뀌었을 때

[점포 목록 코드 리뷰](https://github.com/heebaek200/stockflow/pull/102#issuecomment-7473567563)에서 명세상 유효한 페이지 번호를 입력해도 실제 조회 위치가 JPA의 처리 한도를 넘을 수 있음을 발견했습니다. 같은 규칙을 API마다 따로 적어 두다 보니 점포 목록의 수정 사항이 점원 목록 문서에 반영되는 혼선도 생겼습니다.

팀은 [페이지 번호와 크기의 허용 범위](docs/api-design.md#공통-페이지-조회)를 한곳에 정의하고 [당시 목록 API 11개가 이 규칙을 참조](https://github.com/heebaek200/stockflow/pull/108)하도록 바꿨습니다. 새 기능에는 즉시 적용하고, 개발 중인 기능은 [별도 이슈로 추적](https://github.com/heebaek200/stockflow/issues/107)해 병합 후 함께 반영했습니다. 이후 [목록 API 15개에 같은 입력 검증을 적용](https://github.com/heebaek200/stockflow/pull/206)하고 [화면의 페이지 이동 처리도 통합](https://github.com/heebaek200/stockflow/pull/221)했습니다.

[게시판 수동 테스트](docs/qa/board.md#board-09-작성자별-초기-건수)에서는 검색 결과 21건 중 2페이지에 남은 글 한 건을 삭제했습니다. 검색 조건을 유지한 채 20건이 있는 1페이지로 돌아왔고, 새로고침 후에도 같은 결과를 확인했습니다.

### ⚖️ 평소보다 많이 팔았을 때 무엇을 경고할까?

[재고 담당자](https://github.com/heebaek200/stockflow/issues/274#issuecomment-8014718953)는 판매량 중앙값이 2.5개일 때의 반올림 시점과 점원에게 공개할 정보의 범위를 질문했습니다. 팀은 [중간 계산에는 원값을 쓰고, 점원에게는 경고 여부만 전달](https://github.com/heebaek200/stockflow/issues/274#issuecomment-8015074853)하기로 했습니다.

이 결정은 [수량 비교 규칙](docs/business-rules.md#이상-수량-감지-및-저장-전-확인)과 [12개·13개 경계 시험](https://github.com/heebaek200/stockflow/pull/281)으로 이어졌습니다. 폐기·분실은 판매 이력 대신 현재고를 기준으로 삼았습니다. 마지막 한 개를 버리면 확인 후 저장할 수 있지만 이미 0개라면 추가 차감을 막습니다.

[전체 설계 문서](docs/index.md) · [클래스 다이어그램](docs/class-diagram.md#재고와-추천) · [코드 컨벤션](docs/convention.md#통합-검증-기준) · [기술 검증 자료](docs/technical-validation/)

<a id="projects"></a>

## 📋 위키 온보딩과 GitHub Projects

### 🧭 첫 이슈부터 데모 환경 검증까지 함께 쓴 위키

서로 다른 팀에서 개발해 온 다섯 명이 모이면서 **화면과 API 담당자가 구현 전에 합의할 내용**과 **리뷰어가 작업 완료를 판단할 기준**을 맞출 필요가 있었습니다. 팀장은 첫날 함께 살펴보고 각자 작업할 때도 다시 찾아볼 수 있도록 [협업 위키](https://github.com/heebaek200/stockflow/wiki)를 준비했습니다.

11월 30일에는 [첫 작업 예시](https://github.com/heebaek200/stockflow/wiki/작업-순서)를 따라 담당 이슈를 `In Progress`로 옮기고 브랜치를 만들어 테스트 결과와 함께 PR을 올리는 순서를 익혔습니다. 화면과 API를 나눠 맡으면 요청 경로와 입출력 예시를 이슈에 먼저 기록하기로 했습니다. [AI와 함께 개발할 때](https://github.com/heebaek200/stockflow/wiki/AI-작업-절차와-프로젝트-공통-규칙)도 담당자가 직접 실행한 결과를 PR에 남겨 리뷰어가 이슈의 예시와 대조할 수 있게 했습니다.

개발 환경이 바뀔 때마다 **어디까지 확인하면 준비가 끝나는지**도 위키에 반영했습니다.

- **로컬 개발** — 12월 3일 공통 기반이 완성되자 [기존 H2 실행 안내를 개정](https://github.com/heebaek200/stockflow/wiki/최초-개발-절차/_history)했습니다. [새 개발 절차](https://github.com/heebaek200/stockflow/wiki/최초-개발-절차)에는 Docker Compose로 MySQL·Redis·Mailpit을 띄운 뒤 화면과 서버 간 API 통신과 테스트 결과까지 확인하는 과정을 담았습니다.
- **데모 DB 접속** — 팀장이 [검증용 계정으로 직접 접속](docs/deployment/issue-130-demo-db-access-setup.md#06-자체-접속-테스트-및-기존-환경-영향-검증)한 뒤 [MySQL Workbench 설정부터 테이블 목록 확인까지](https://github.com/heebaek200/stockflow/wiki/데모-DB-접속-방법) 화면별로 정리해 [팀원들에게 안내](https://github.com/heebaek200/stockflow/discussions/223#discussioncomment-20589917)했습니다.

이제 테스트 담당자가 화면에 표시된 수치의 근거를 직접 확인할 수 있었습니다. [판매 통계 테스트](https://github.com/heebaek200/stockflow/pull/222)에서 레몬 파운드 판매량을 19개에서 10개로 정정한 뒤 취소했습니다. 담당자가 [DB의 재고 변동 이력](docs/qa/analytics.md#데모-db-대조--판매-26663)을 조회해 보니 정정 때 9개, 취소 때 나머지 10개가 재고로 돌아왔습니다. 최종 재고는 DB와 대시보드 모두 **118개**로 일치했습니다.

### 🗂️ GitHub Projects로 구현과 검증 일정 맞추기

[초기 계획](https://github.com/heebaek200/stockflow/issues/72)에서 2~3주 차 개발 범위를 **8개 도메인의 구현 이슈 43건**으로 나누고, 4주 차 **수동 테스트 이슈 9건**을 미리 등록했습니다. 화면과 API를 나눠 개발하고 다른 팀원이 검증하려면 **누가 무엇을 맡았고, 어떤 작업이 끝나야 다음 사람이 시작할 수 있는지** 알아야 했습니다. 담당자와 일정을 한눈에 보고 각 이슈에서 구현 PR과 리뷰 결과까지 확인할 수 있도록 [GitHub Projects](https://github.com/users/heebaek200/projects/13)를 도입했습니다.

[공통 기반 구축](https://github.com/heebaek200/stockflow/milestone/1), [담당 영역 개발](https://github.com/heebaek200/stockflow/milestone/2), [통합 테스트와 피드백](https://github.com/heebaek200/stockflow/milestone/3)의 세 단계로 일정을 나눴습니다. MVP 후속 과제인 [결제 상태 재확인](https://github.com/heebaek200/stockflow/issues/304)까지 포함해 Projects에서 관리한 **이슈 139건** 중 137건에 마일스톤을 지정했습니다. 선행 작업이 필요한 이슈 68건에는 `Blocked by`로 의존 관계 279개를 표시했습니다.

통합 테스트 때는 작업 보드에서 처리 상태를, 도메인별 보드에서 관련 기능을, 일정표에서 다음 담당자의 착수 시점을 확인했습니다.

<table>
<tr>
<td width="50%" valign="top">
<strong>📌 작업 보드</strong><br><br>
<a href="docs/assets/collaboration/project-board.png"><img src="docs/assets/collaboration/project-board.png" width="100%" alt="마일스톤별로 이슈를 묶고 미정, 예정, 진행 중, 완료, 계획 제외로 구분한 작업 보드"></a><br><br>
검토 중인 제안과 착수한 작업을 구분했습니다. 구현 PR의 리뷰와 병합을 마치면 <code>Done</code>으로 옮겼습니다.<br><br>
<a href="https://github.com/users/heebaek200/projects/13/views/2">작업 보드 열기 ↗</a>
</td>
<td width="50%" valign="top">
<strong>🧩 도메인별 보드</strong><br><br>
<a href="docs/assets/collaboration/project-domains.png"><img src="docs/assets/collaboration/project-domains.png" width="100%" alt="품목·재고, 거래처·발주, 발주 추천 등 도메인별로 서버와 화면 구현, 테스트 이슈를 모은 보드"></a><br><br>
한 열에 API·화면·테스트 이슈를 모았습니다. 실사 테스트 전에는 품목·재고 열에서 서버와 화면의 병합 여부를 확인했습니다.<br><br>
<a href="https://github.com/users/heebaek200/projects/13/views/5">구현 현황 열기 ↗</a>
</td>
</tr>
<tr>
<td valign="middle">
<a href="docs/assets/collaboration/project-roadmap.png"><img src="docs/assets/collaboration/project-roadmap.png" width="100%" alt="12월 발주 추천 구현과 공통 리팩터링, 통합 테스트 일정을 담당자와 함께 표시한 GitHub Projects 일정표"></a>
</td>
<td valign="middle">
<strong>🗓️ 일정과 담당자</strong><br><br>
<code>Blocked by</code>로 연결한 선행 작업의 완료 예정일과 내 작업의 시작일을 비교했습니다.<br><br>
담당자별 목록에서 <code>Done</code>과 <code>Not Planned</code>를 제외해 남은 일의 우선순위를 확인했습니다.<br><br>
<a href="https://github.com/users/heebaek200/projects/13/views/4">일정표 열기 ↗</a> · <a href="https://github.com/users/heebaek200/projects/13/views/3">담당자별 목록 열기 ↗</a>
</td>
</tr>
<tr>
<td colspan="2" valign="top">
<strong>📈 이슈 139건의 상태별 추이</strong><br><br>
<a href="docs/assets/collaboration/project-issue-trend.png"><img src="docs/assets/collaboration/project-issue-trend.png" width="100%" alt="GitHub Projects에서 열린 이슈, 완료, 계획 제외, 중복 이슈 수의 변화를 보여 주는 누적 영역 차트"></a><br><br>
🟢 <strong>열린 이슈 4건 → 2건</strong>　🟣 <strong>완료 128건 → 130건</strong><br>
⚪ <a href="https://github.com/heebaek200/stockflow/issues?q=is%3Aissue+is%3Aclosed+reason%3A%22not+planned%22">계획 제외 6건</a>　⚪ <a href="https://github.com/heebaek200/stockflow/issues/111">중복 이슈 1건</a><br><br>
차트 끝에 열린 네 건 중 <a href="https://github.com/heebaek200/stockflow/issues/304">결제 내역 복구</a>와 <a href="https://github.com/heebaek200/stockflow/issues/200">시연 데이터 재적재</a>를 마쳤습니다. <a href="https://github.com/heebaek200/stockflow/issues/90">사례 교차 리뷰</a>와 <a href="https://github.com/heebaek200/stockflow/issues/141">다국어 지원</a>은 별도 이슈로 추적합니다.
</td>
</tr>
</table>

### 🔄 작업 순서와 담당자를 조율한 사례

**점원 인증 구현과 이용권 연동 검증 분리** — 점주가 점원을 등록하려면 유효한 이용권이 필요합니다. 팀장은 [점원 계정 이슈 #27](https://github.com/heebaek200/stockflow/issues/27)의 `Blocked by`에 [이용권 이슈 #67](https://github.com/heebaek200/stockflow/issues/67)을 연결했습니다. 12월 7일 인증 담당자는 [테스트 코드에서만 이용권 판정을 대신 처리](https://github.com/heebaek200/stockflow/pull/110)해 [점원 인증을 먼저 구현](https://github.com/heebaek200/stockflow/discussions/112#discussioncomment-20199559)했습니다. 다음 날 [이용권 기능이 병합](https://github.com/heebaek200/stockflow/pull/116)되자 [실제 이용권으로 연동을 검증](https://github.com/heebaek200/stockflow/pull/122)해 만료되거나 환불된 이용권으로는 점원을 등록할 수 없음을 확인했습니다.

**필수 작업과 선택 개선 분리** — 점주가 [자기 계정을 관리](https://github.com/heebaek200/stockflow/issues/225)하는 작업에 탈퇴까지 포함하면 과거 거래의 소유권과 재가입 정책도 정해야 했습니다. [탈퇴 제안](https://github.com/heebaek200/stockflow/issues/286)은 따로 검토하고, 비밀번호 변경 후 이전 세션이 차단되는지 검증해 [계정 관리 PR](https://github.com/heebaek200/stockflow/pull/284#pullrequestreview-6493453925)을 먼저 마쳤습니다.

**발주 추천 화면 인계** — 발주 추세와 추천 이력 화면은 후속 리팩터링 4건의 선행 작업이었습니다. 팀장이 작업을 이어받을 때 [이슈 #57](https://github.com/heebaek200/stockflow/issues/57#issuecomment-7826236129)에 두 담당자를 함께 등록하고, 기존 인수 조건과 검증 범위를 댓글로 확인했습니다. 12월 18일에 [화면 구현 PR](https://github.com/heebaek200/stockflow/pull/211)을 병합했고, 21일에는 추천 이력을 포함한 여러 화면에 [공통 목록 조회와 페이지 이동 기능](https://github.com/heebaek200/stockflow/pull/221)을 적용했습니다.

**보류한 재고 검증 추적** — 12월 22일 [품목·재고 테스트 #76](https://github.com/heebaek200/stockflow/issues/76)을 마친 뒤, 보류한 두 시나리오를 [후속 이슈 #242](https://github.com/heebaek200/stockflow/issues/242)로 분리해 다른 팀원에게 배정했습니다. 덕분에 완료된 이슈를 일일이 열지 않고도 담당자별 목록에서 남은 검증을 찾을 수 있었습니다. [다음 날 검증 결과](https://github.com/heebaek200/stockflow/pull/270), 마지막 재고 1개에 판매 요청이 동시에 두 건 들어와도 한 건만 저장됐고, 입고 응답이 끊긴 뒤 재확인해도 재고는 한 번만 늘었습니다.

**검증에서 발견한 화면 문제를 다음 작업으로 연결** — [결제 복구 시험 #296](https://github.com/heebaek200/stockflow/issues/296)을 [화면 개선 #304](https://github.com/heebaek200/stockflow/issues/304)의 선행 작업으로 지정했습니다. 첫 담당자가 남긴 결제 ID와 화면 증빙으로 다음 담당자가 “서버에는 결제가 있는데 점주는 찾을 수 없는” 상황을 확인했습니다. [재확인 경로를 추가한 뒤](https://github.com/heebaek200/stockflow/pull/306)에는 승인 결과가 후속 조회 실패에도 남는지까지 점검했습니다.

[GitHub Projects 도입과 운영 규칙](https://github.com/heebaek200/stockflow/wiki/GitHub-Projects-도입) · [프로젝트 관리 온보딩](https://github.com/heebaek200/stockflow/wiki/프로젝트-관리-온보딩)

<a id="reports"></a>

## 💬 일일 리포트

점원 권한을 검증하려면 이용권 기능이 어디까지 구현됐는지도 알아야 했습니다. 이렇게 서로의 작업이 맞물릴 때 **다음 날 누구와 무엇을 확인해야 하는지** 미리 파악할 수 있도록 하루를 마치며 일일 리포트를 작성했습니다.

- **진행 상황 공유** — 각자 마친 일과 다음 작업을 한곳에 모아 팀 전체의 진척도와 다른 팀원이 이어받을 일을 확인했습니다.
- **문제 조기 발견** — 작업이 막히거나 일정이 늦어질 때 어떤 도움이 필요한지 알리고 작업 순서를 함께 조율했습니다.
- **업무 회고** — 각자 그날 내린 판단과 검증 결과를 돌아보고, 다음 날 무엇부터 할지 정리했습니다.
- **개발 과정 기록** — 이슈와 PR 링크를 첨부하고 기능을 완성하기까지 겪은 시행착오와 새로 배운 점을 기록했습니다.

<table>
<tr>
<td width="50%" valign="middle">
<a href="docs/assets/collaboration/daily-reports.png"><img src="docs/assets/collaboration/daily-reports.png" width="100%" alt="작업일별 일일 리포트와 참여 팀원을 보여 주는 GitHub Discussions 목록"></a>
</td>
<td width="50%" valign="middle">
<strong>💬 점원 인증 구현부터 이용권 연동 검증까지</strong><br><br>
<a href=".github/workflows/daily-report.yml">GitHub Actions</a>로 작업일마다 글을 열고 팀원들이 <strong>오늘 한 일 → 다음 작업 → 오늘의 한 마디</strong> 순서로 댓글을 남겼습니다. 점원 인증 담당자는 첫날 이용권 연동에 필요한 조건을 정리하고, 다음 날 실제 이용권으로 검증한 결과를 공유했습니다.<br><br>
<a href="https://github.com/heebaek200/stockflow/discussions/112#discussioncomment-20199559">12월 7일 점원 인증 구현</a><br>
<a href="https://github.com/heebaek200/stockflow/discussions/126#discussioncomment-20227529">12월 8일 이용권 연동 검증</a>
</td>
</tr>
</table>

[12월 29일, 21번째 일일 리포트](https://github.com/heebaek200/stockflow/discussions/313)에는 다섯 명이 시연 데이터 검증과 기술 문서 정리, 포트폴리오 작성, 최종 발표 준비 과정을 남겼습니다.

> 각자의 ‘오늘 한 일’을 한 달간 모아 놓고 보니 그게 StockFlow군요.
>
> — [heebaek200의 ‘오늘의 한 마디’](https://github.com/heebaek200/stockflow/discussions/313#discussioncomment-20864987)

<details>
<summary><strong>🗓️ 일일 리포트 21편과 댓글 93개, 관련 작업을 주차별로 보기</strong></summary>

### 🗓️ 1주 차 · 도메인 설계와 기술 검증

- [2026-11-30 (월)](https://github.com/heebaek200/stockflow/discussions/2) · 프로젝트 주제 선정과 쟁점 논의, GitHub 저장소 개설
- [2026-12-01 (화)](https://github.com/heebaek200/stockflow/discussions/6) · 사용자 시나리오와 업무 규칙 정의, 데이터베이스 설계서와 ERD 초안 작성
- [2026-12-02 (수)](https://github.com/heebaek200/stockflow/discussions/8) · 화면·REST API 설계, Redis와 JWT를 이용한 인증·인가 시나리오 검증
- [2026-12-03 (목)](https://github.com/heebaek200/stockflow/discussions/92) · 프런트엔드와 백엔드 공통 기반 구현, 브라우저 탭 간 로그인 상태 동기화
- [2026-12-04 (금)](https://github.com/heebaek200/stockflow/discussions/101) · Google·네이버 소셜 로그인과 회원가입 구현, PortOne 결제 정책 검토

### 🗓️ 2주 차 · 업무 기능 구현과 AWS 시연 환경 구축

- [2026-12-07 (월)](https://github.com/heebaek200/stockflow/discussions/112) · AWS 시연 환경 구축, 점원 계정과 전체 로그인 무효화 기능 구현
- [2026-12-08 (화)](https://github.com/heebaek200/stockflow/discussions/126) · CI/CD 검증과 배포 절차 문서화, 이용권에 따른 점원 권한 회귀 테스트
- [2026-12-09 (수)](https://github.com/heebaek200/stockflow/discussions/144) · 점원 계정·배정 화면 검증, 결제 환불과 이용권 접근 안내 화면 구현
- [2026-12-10 (목)](https://github.com/heebaek200/stockflow/discussions/154) · 거래처·발주 동시 요청에서 교착 상태를 재현해 잠금 순서 개선, 조회 SQL 실행 횟수를 **45회에서 4회로** 축소
- [2026-12-11 (금)](https://github.com/heebaek200/stockflow/discussions/162) · 매출 대시보드 리뷰 반영, 재고 회전율 계산 구현과 쿼리 변경 전후의 결과 비교

### 🗓️ 3주 차 · 서비스 통합과 무중단 배포 검증

- [2026-12-14 (월)](https://github.com/heebaek200/stockflow/discussions/171) · 시연 환경의 백엔드 서버를 두 대로 확장, 거래처·발주 화면의 API 연동 검증
- [2026-12-15 (화)](https://github.com/heebaek200/stockflow/discussions/188) · 게시판 조회 성능 측정과 개선, 로드 밸런서를 이용한 무중단 순차 배포 검증
- [2026-12-16 (수)](https://github.com/heebaek200/stockflow/discussions/198) · 시연 데이터와 테스트 계정 준비, 인수인계 게시판 구현과 수동 검증
- [2026-12-17 (목)](https://github.com/heebaek200/stockflow/discussions/208) · 발주 추천 결과 화면 리뷰 반영과 병합, 시연 서버에서 AI 설명 기능 연동 검증
- [2026-12-18 (금)](https://github.com/heebaek200/stockflow/discussions/217) · 월별 발주 추세와 추천 이력 화면 구현, 공통 화면 디자인과 페이지 처리 방식 통일

### 🗓️ 4주 차 · 수동 테스트와 피드백

- [2026-12-21 (월)](https://github.com/heebaek200/stockflow/discussions/223) · 계정·점포·거래처·통계·게시판 수동 테스트 진행, 팀원에게 시연 DB 접속 방법 안내
- [2026-12-22 (화)](https://github.com/heebaek200/stockflow/discussions/253) · 재고·알림·결제·실행 환경 수동 테스트, 피드백을 바탕으로 후속 이슈 등록
- [2026-12-23 (수)](https://github.com/heebaek200/stockflow/discussions/276) · [재고 동시 저장·응답 유실 검증](https://github.com/heebaek200/stockflow/discussions/276#discussioncomment-20653831), [알림 메일과 게시판 관리](https://github.com/heebaek200/stockflow/discussions/276#discussioncomment-20653893), [발주 추천 검증](https://github.com/heebaek200/stockflow/discussions/276#discussioncomment-20654038), [통계·재고 개선](https://github.com/heebaek200/stockflow/discussions/276#discussioncomment-20654060)
- [2026-12-24 (목)](https://github.com/heebaek200/stockflow/discussions/287) · [점주 계정과 테마](https://github.com/heebaek200/stockflow/discussions/287#discussioncomment-20687624), [문서 중간 병합과 인증·점포 작업](https://github.com/heebaek200/stockflow/discussions/287#discussioncomment-20687770), [이용권·환불·알림 개선](https://github.com/heebaek200/stockflow/discussions/287#discussioncomment-20687837)

### 🗓️ 5주 차 · 추천 설정과 결제 복구, 점포 선택과 최종 발표 준비

- [2026-12-28 (월)](https://github.com/heebaek200/stockflow/discussions/290) · [3D 점포 선택](https://github.com/heebaek200/stockflow/discussions/290#discussioncomment-20824563) · [다국어 구현과 리뷰 과제](https://github.com/heebaek200/stockflow/discussions/290#discussioncomment-20824689) · [점포 관리·코드 리뷰와 시연 구성](https://github.com/heebaek200/stockflow/discussions/290#discussioncomment-20824730) · [발주 연계와 결제 복구 검증](https://github.com/heebaek200/stockflow/discussions/290#discussioncomment-20825009) · [추천 설정과 결제 화면 개선](https://github.com/heebaek200/stockflow/discussions/290#discussioncomment-20825520)
  - 관련 PR · [산출 불가 안내](https://github.com/heebaek200/stockflow/pull/293) · [추천량으로 발주 초안 작성](https://github.com/heebaek200/stockflow/pull/300) · [저장 실패 재현](https://github.com/heebaek200/stockflow/pull/301) · [참조 기간 안내](https://github.com/heebaek200/stockflow/pull/303)
- [2026-12-29 (화)](https://github.com/heebaek200/stockflow/discussions/313) · [프로젝트와 포트폴리오 재검토](https://github.com/heebaek200/stockflow/discussions/313#discussioncomment-20864482) · [포트폴리오와 발표 자료 작성](https://github.com/heebaek200/stockflow/discussions/313#discussioncomment-20864506) · [발표 준비](https://github.com/heebaek200/stockflow/discussions/313#discussioncomment-20864654) · [시연 DB 재적재와 기술 문서 정리](https://github.com/heebaek200/stockflow/discussions/313#discussioncomment-20864987) · [포트폴리오 작성과 입사 지원 계획](https://github.com/heebaek200/stockflow/discussions/313#discussioncomment-20865166)
  - 관련 이슈 · [시연 DB 초기화와 최종 데이터 재적재](https://github.com/heebaek200/stockflow/issues/200) · [트러블슈팅 사례 정리와 교차 리뷰](https://github.com/heebaek200/stockflow/issues/90)

</details>

[일일 리포트 전체 보기](https://github.com/heebaek200/stockflow/discussions/categories/일일-리포트) · [게시글 템플릿](.github/templates/daily-report.md) · [예약·수동 게시 방법](.github/daily-report-operations.md)

<a id="reviews"></a>

## 🔎 코드 리뷰와 협업

입고를 저장하는 순간 연결이 끊기면 점원은 같은 물건을 다시 등록할 수 있습니다. 이런 상황에서 작성자가 놓친 예외나 기존 기능에 미치는 영향을 병합 전에 찾기 위해 **다른 팀원이 점주와 점원의 작업 순서를 따라가며 화면과 API, 저장 결과를 대조**했습니다.

**다섯 명 모두 PR을 작성하고 동료의 코드를 리뷰했습니다.** [요구사항 설계](https://github.com/heebaek200/stockflow/pull/3)부터 [시연 데이터 재적재](https://github.com/heebaek200/stockflow/pull/310)까지 [`main`에 병합한 PR](https://github.com/heebaek200/stockflow/pulls?q=is%3Apr+is%3Amerged+base%3Amain) 145건 중 **131건**은 작성자 외 팀원 한 명 이상이 승인한 뒤 병합했습니다.

### 🔁 같은 PR에서 수정과 재검증

[점포 등록 PR](https://github.com/heebaek200/stockflow/pull/289)의 화면 테스트 604건이 통과한 뒤, 리뷰어가 응답 두 가지를 더 시험했습니다. 서버가 저장했을 수도 있는 `408`과 점포 ID가 없는 `201`이었습니다.

| 단계 | 팀원이 확인한 내용 |
|---|---|
| [life-random의 재현](https://github.com/heebaek200/stockflow/pull/289#issuecomment-8134432704) | 408에서 점포 목록 확인 안내가 사라졌고, ID가 없는 201은 등록 성공으로 표시됐습니다. |
| [heebaek200의 수정](https://github.com/heebaek200/stockflow/pull/289#issuecomment-8135037269) | 결과가 불확실하면 입력값과 목록 링크를 유지하고 앱의 자동 재전송을 막았습니다. 회귀 테스트 16건을 추가했습니다. |
| [같은 리뷰어의 재검증](https://github.com/heebaek200/stockflow/pull/289#issuecomment-8135224898) | 두 조건을 다시 확인하고 화면 테스트 620건과 서버 테스트 24건의 통과를 확인했습니다. 예상 밖의 202 응답 처리는 후속 검토로 남겼습니다. |

1. **작성자**는 이슈의 인수 조건을 기준으로 변경한 동작과 직접 확인한 결과, 검증하지 못한 항목을 PR에 적었습니다.
2. **리뷰어**는 설계 문서와 구현을 대조하고, 문제가 생기는 입력과 조작 순서, 기대한 결과와 실제 동작의 차이를 댓글로 남겼습니다.
3. **수정 후** 작성자는 [같은 브랜치에서 다시 테스트](https://github.com/heebaek200/stockflow/wiki/작업-순서#5-함께-리뷰하고-수정)하고 기존 PR에 수정 커밋을 추가했습니다. 리뷰어는 처음 문제를 발견한 조건에서 다시 확인하고 결과를 남겼습니다.

### 🤝 작성자와 리뷰어가 역할을 바꾼 두 사례

**📦 원두 2g을 두 번 받은 경우와 한 번 받고 저장만 재시도한 경우를 어떻게 구분할까?**

[실입고 화면 PR #161](https://github.com/heebaek200/stockflow/pull/161)에서 a67286268-oss가 구현한 저장 흐름을 heebaek200이 검토했습니다.

| 단계 | 확인한 내용 |
|---|---|
| [리뷰 의견](https://github.com/heebaek200/stockflow/pull/161#issuecomment-7615329735) | 입고 시각·품목·수량만 비교하면 별도 배송을 놓치거나, 처리가 늦어진 입고를 두 번 저장할 수 있었습니다. |
| [수정과 회귀 테스트](https://github.com/heebaek200/stockflow/commit/287b68df2393c95c7ff996c1cf04fa9c29235c6f) | 새 입고마다 요청 번호를 발급하고, 응답이 끊겨 결과를 재확인할 때는 처음 번호를 다시 사용했습니다. |
| [재검증](https://github.com/heebaek200/stockflow/pull/161#issuecomment-7685295869) · [승인](https://github.com/heebaek200/stockflow/pull/161#pullrequestreview-6324573466) | **두 번 배송받으면 4g, 한 번 받고 재시도하면 2g**만 재고에 더해집니다. 서버가 저장을 거절해도 입력값이 유지되는지 확인했습니다. |

이후 heebaek200이 [응답 유실 재현을 별도 검증으로 분리](https://github.com/heebaek200/stockflow/issues/242)했습니다. life-random은 [실제 브라우저와 프록시](https://github.com/heebaek200/stockflow/pull/270)로 서버가 저장을 마친 직후 응답만 끊었습니다. 같은 번호로 재확인한 뒤에도 입고와 재고 변동은 각각 1건이었습니다. a67286268-oss는 이 방식을 [판매·출고에도 적용](https://github.com/heebaek200/stockflow/pull/277)했습니다.

**📈 삭제한 품목의 과거 발주량은 어디서 찾을까?**

[발주 추세 화면 PR #211](https://github.com/heebaek200/stockflow/pull/211)에서는 a67286268-oss가 heebaek200의 구현을 검토했습니다. 서버는 삭제한 품목의 발주량도 조회할 수 있었지만, [화면은 신규 추천용 활성 품목 목록만 사용](https://github.com/heebaek200/stockflow/pull/211#issuecomment-7827367702)하고 있었습니다.

작성자는 [신규 추천과 과거 추세의 검색 기준을 분리](https://github.com/heebaek200/stockflow/commit/26847692ac70e2fd64054da7241c3e682f95a455)하고 [화면 설계와 API 계약도 함께 갱신](https://github.com/heebaek200/stockflow/pull/211#issuecomment-7827760165)했습니다. 리뷰어는 [추천 이력이 없는 삭제 품목으로 재검증](https://github.com/heebaek200/stockflow/pull/211#issuecomment-7827851787)했습니다. **유효한 발주 기록이 있으면 과거 발주량을 조회할 수 있고, 신규 추천은 활성 품목에만 허용됩니다.**

### 🧪 공통 기능을 다른 팀원이 직접 검증한 사례

| 검증 대상 | 리뷰어가 확인한 동작 |
|---|---|
| [공통 화면 개편 PR #209](https://github.com/heebaek200/stockflow/pull/209) | [life-random](https://github.com/heebaek200/stockflow/pull/209#issuecomment-7827113287)은 Chrome 모의 응답 환경에서 320px부터 1440px까지 다섯 가지 화면 너비로 키보드 이동을 점검하고, 환불을 취소하면 요청이 전송되지 않는지 확인했습니다. [yunah111111](https://github.com/heebaek200/stockflow/pull/209#pullrequestreview-6403421793)은 테마 전환 후 입력값·검색 조건 유지와 환불 중복 요청 방지를 검토했습니다. |
| [서버 순차 배포 PR #180](https://github.com/heebaek200/stockflow/pull/180) | [JinwooLeeDev](https://github.com/heebaek200/stockflow/pull/180#pullrequestreview-6344870853)는 서버 B가 정상 복귀한 뒤에만 A를 교체하는지, 배포 실패 시 어떤 순서로 복구하는지 검토했습니다. 해당 커밋에서 모의 배포 테스트 17건을 별도로 실행해 모두 통과한 것을 확인했습니다. |
| [추천 설정 안내 PR #303](https://github.com/heebaek200/stockflow/pull/303) | yunah111111이 화면 경고와 저장을 검증했습니다. [heebaek200은 실입고 10회와 직전 7일 소비 기록](https://github.com/heebaek200/stockflow/pull/303#pullrequestreview-6527202993)을 넣고 서버 판정을 확인했습니다. 참조 기간 6일에는 상권 자료 유무에 따라 산출 불가와 상권 참고량으로 나뉘었고, 7일에는 매장 이력을 사용했습니다. |

<a id="qa"></a>

## 🧪 수동 테스트와 피드백

**재고 부족 메일을 받은 점주는 무엇이 얼마나 부족한지 바로 알 수 있을까요?** [메일 수신 테스트](docs/qa/notification.md#시나리오별-실행-기록)는 통과했습니다. 명세에 적힌 점주와 점포 정보가 모두 표시됐기 때문입니다. 막상 메일을 열어 보니 품목명과 수량이 빠져 있어 무엇을 발주할지 판단하려면 다시 서비스에 접속해야 했습니다.

자동 테스트로 미리 정한 조건을 반복해서 확인하고, 수동 테스트에서는 **점주와 점원이 다음 업무를 이어 가는 데 무엇이 더 필요한지** 살폈습니다. [메일 개선 제안](https://github.com/heebaek200/stockflow/issues/245)을 반영해 **품목명·현재고·부족 또는 과잉 기준·단위**를 메일에 담았습니다. 발송 대기 중 재고가 바뀌어도 [알림이 발생한 시점의 수량이 표시되는지 검증](https://github.com/heebaek200/stockflow/pull/254)했습니다.

### 🗂️ 팀원들이 역할을 바꿔 진행한 수동 테스트

[초기 테스트 계획](https://github.com/heebaek200/stockflow/issues/72)에 [게시판 검증](https://github.com/heebaek200/stockflow/issues/179)을 더해 **10개 영역**을 점검했습니다. 테스트에서 나온 개선 제안과 정책 검토, 추가 검증 요청을 [QA 피드백 이슈 27건](https://github.com/heebaek200/stockflow/issues?q=is%3Aissue+in%3Atitle+%22QA피드백%22+created%3A2026-12-21..2026-12-23)으로 정리했습니다.

기능 개선과 명세 보완, 추가 검증으로 **24건을 마쳤습니다.** 나머지 **3건은 기존 사용자의 불편과 변경 비용을 따져 보류**했습니다. [아이콘 선택](https://github.com/heebaek200/stockflow/issues/231#issuecomment-7929894409)은 화면과 저장 구조를 바꿔 얻을 효과가 작았고, [과거 추천 이력](https://github.com/heebaek200/stockflow/issues/236#issuecomment-7929965437)은 기존 검색으로도 찾을 수 있었습니다. [점원 ID 문자 제한](https://github.com/heebaek200/stockflow/issues/248#issuecomment-7938119243)은 기존 한글 ID와의 호환성을 바꿀 만큼 구체적인 문제가 확인되지 않았습니다.

1. **환경과 역할 배정** — 팀원마다 [신규 매장과 기존 매장, 전용 점주·점원 계정](docs/qa/README.md#환경과-증빙)을 배정해 각자 독립적으로 테스트했습니다. 가능한 한 다른 팀원이 구현한 기능을 검증했습니다.
2. **업무 재현과 결과 대조** — 점주가 권한을 바꾼 뒤 점원 화면에서 같은 업무를 다시 시도하거나, 판매를 취소한 뒤 대시보드를 열었습니다. 화면에 보이는 값과 API 응답, DB의 변동 이력을 대조했습니다.
3. **피드백과 재검증** — 기대 결과와 실제 동작, 사용 중 느낀 불편을 구분해 기록했습니다. [최초 테스트 결과와 보류 사유](docs/qa/README.md)는 그대로 보존하고, 수정한 뒤 같은 상황을 다시 확인한 결과를 해당 PR에 남겼습니다.

### 🔍 직접 써 보고 바꾼 화면과 업무 규칙

| 테스트 중 발견한 문제 | 피드백을 반영한 변경 | 다시 확인한 결과 |
|---|---|---|
| [점포 선택](docs/qa/store.md#발견-사항) · `Tab`으로 3D 영역에 먼저 포커스를 옮겨야 방향키가 동작했습니다. | 다른 조작 요소에 포커스가 없으면 [첫 방향키 입력으로 점포를 선택](https://github.com/heebaek200/stockflow/issues/228)하게 했습니다. | [3D 로딩을 늦춰도](https://github.com/heebaek200/stockflow/pull/251) `→` 한 번에 두 번째 점포 카드가 선택됐습니다. 로딩이 끝난 뒤 `Enter`를 누르자 같은 점포가 열렸습니다. |
| [매출 대시보드](docs/qa/analytics.md#analytics-01-판매-정정취소-후-월별-집계) · 판매 취소 후 순판매량은 −1개로 정확했지만, 음수 막대가 모두 빨간색이라 연도를 구분하기 어려웠습니다. | [음수 막대에도 연도별 색상을 유지](https://github.com/heebaek200/stockflow/issues/232)하고, 0선 아래는 정정·취소에 따른 순감소임을 안내했습니다. | [모의 API로 두 해의 9월 데이터를 불러와](https://github.com/heebaek200/stockflow/pull/272) 다섯 가지 화면 너비에서 음수 매출·순판매량을 상세 표와 대조했습니다. |
| [인수인계 게시판](docs/qa/board.md#board-08-점원-계정-삭제) · 점원 계정을 삭제하면 작성한 글은 남지만 [잘못된 내용을 아무도 삭제할 수 없었습니다](https://github.com/heebaek200/stockflow/issues/256). | [점주가 자기 점포의 글·댓글을 개별 삭제](https://github.com/heebaek200/stockflow/pull/260)할 수 있도록 바꿨습니다. 수정은 작성자만 할 수 있습니다. | 점주가 타인의 글을 수정하거나 다른 점포의 글을 삭제할 수 없었습니다. [동시 삭제 검증](https://github.com/heebaek200/stockflow/pull/264)에서도 최초 삭제자와 시각이 보존됐습니다. |
| [점포를 바꾸는 알림](https://github.com/heebaek200/stockflow/issues/244#issuecomment-8023383533) · 다른 매장 알림을 누르면 이동 뒤에도 미열람으로 남았습니다. | [알림 읽음 요청을 마친 뒤 점포를 전환](https://github.com/heebaek200/stockflow/pull/285#issuecomment-8025030537)하도록 순서를 바꿨습니다. | 다른 탭에서 점포를 바꾸거나 패널을 닫아도 [이전 응답이 현재 화면을 덮지 않는지 확인](https://github.com/heebaek200/stockflow/pull/285#pullrequestreview-6492890133)했습니다. |

### 💳 결제는 승인됐는데 화면에는 0건이라면?

[시연 환경의 결제 QA](docs/qa/billing.md)에서 실행하지 못했던 승인 직후 저장 실패를 별도 환경에서 재현했습니다. 결제사 응답 대역은 승인으로 답했지만 DB 저장이 취소되자 [첫 결제 화면에는 내역이 한 건도 없었습니다](docs/qa/evidence/billing/billing-05-toss-pay-storage-list-failed.png). 세 팀원이 같은 주문을 서로 다른 지점에서 확인했습니다.

| 담당 | 확인한 문제와 개선 결과 |
|---|---|
| [a67286268-oss · 데이터 검증](docs/contributions/a67286268-oss.md#case-payment-rollback) | 같은 주문으로 복구했을 때 결제와 이용권이 한 건씩 남는지 확인했습니다. 결제사 응답 유실을 포함해 두 결제 수단으로 [격리 시험 8건](docs/qa/billing-recovery.md)을 통과했습니다. |
| [yunah111111 · 화면 개선](docs/contributions/yunah111111.md#case-approval-refresh) | 목록과 상세를 자동으로 읽어 대기 중인 결제를 찾습니다. 점주가 버튼을 눌러야 같은 건을 다시 확인하며 새 결제창은 열지 않습니다. |
| [heebaek200 · 교차 검증](docs/contributions/heebaek200.md#case-billing-qa-handoff) | 승인 또는 실패가 확정된 뒤 목록과 이용권 조회를 각각 또는 함께 실패시켰습니다. [여섯 경우 모두](https://github.com/heebaek200/stockflow/pull/306#pullrequestreview-6538387439) 확정 결과가 유지됐습니다. |

### 🧾 입력 오류를 고칠 때와 문의해야 할 때

[오류 안내 개선 요청](https://github.com/heebaek200/stockflow/issues/238)을 반영해 점포명이 비어 있거나 너무 길면 수정 방법을 먼저 안내했습니다. 서버가 추적 ID를 보낸 경우에만 **문의용 상세**를 펼쳐 확인할 수 있습니다. [실사 충돌을 재현한 자동 회귀 테스트](https://github.com/heebaek200/stockflow/pull/275)에서는 수량을 고쳐도 기존 ID가 유지되고, 충돌이 다시 발생하면 새 ID가 표시되는지 확인했습니다.

### ⏱️ Redis 장애 시 오류 응답 시간 단축

[격리 환경에서 Redis를 정지](docs/qa/infrastructure.md#발견-사항)하자 로그인한 사용자의 계정 조회 요청이 45초 만에 시간 초과됐습니다. 클라이언트의 대기 시간을 90초로 늘려 다시 측정하니 서버가 약 60초 뒤에야 오류를 반환했습니다.

[클라이언트가 연결을 끊기 전에 오류를 전달](https://github.com/heebaek200/stockflow/issues/249)하도록 Redis 연결 제한을 3초, 명령 제한을 5초로 설정했습니다. [같은 계정 조회를 다시 실행](https://github.com/heebaek200/stockflow/pull/250)하자 장애 중 인증 요청을 거절하기까지 걸린 시간이 **약 60초에서 5.031초로** 줄었습니다. Redis를 재시작한 뒤에는 재로그인 없이 같은 계정을 조회할 수 있었습니다.

[수동 테스트 체크리스트](docs/qa/README.md#체크리스트-파일) · [QA 피드백과 처리 상태](https://github.com/heebaek200/stockflow/issues?q=is%3Aissue%20in%3Atitle%20%22QA피드백%22)

<a id="deployment"></a>

## 🚀 CI/CD 및 배포

다섯 명이 나눠 만든 기능이 함께 동작하는지 확인하려면 코드를 합칠 때마다 같은 환경에서 테스트해야 했습니다. 팀이 함께 쓰는 AWS 시연 환경에서는 백엔드를 교체하는 동안에도 점주가 로그인 상태를 유지하고 대시보드를 조회할 수 있어야 했습니다.

[GitHub Actions로 빌드와 테스트를 자동화](.github/workflows/foundation-ci.yml)하고, **배포 시점과 대상 커밋은 담당자가 선택**하도록 했습니다. 두 서버를 순서대로 교체하는 동안 구버전과 새 버전이 같은 DB를 사용하므로, 담당자가 먼저 두 버전의 호환성을 확인합니다.

### 🧪 PR 검사를 통과한 코드를 병합 후 다시 검사한 이유

`Foundation CI`는 PR을 열거나 갱신할 때와 `main`에 변경이 반영될 때 실행됩니다. 백엔드는 MySQL·Redis를 사용해 통합 테스트를 실행하고 별도 MySQL 컨테이너에서 스키마를 검사합니다. [시연용 초기 데이터](scripts/demo-data/verify.ps1)도 격리 환경에서 검증합니다. 동시에 프런트엔드 테스트와 배포용 빌드를 실행합니다.

12월 15일, [재고 실사 화면의 PR 검사](https://github.com/heebaek200/stockflow/actions/runs/49499172706)는 통과했지만 [병합 직후 백엔드 검사](https://github.com/heebaek200/stockflow/actions/runs/49501268790/job/152392060649)에서 **523건 중 6건이 실패**했습니다. 테스트가 데이터를 지우는 순간 [매분 실행되는 작업이 재고 부족 알림을 다시 생성](https://github.com/heebaek200/stockflow/issues/189)해 해당 품목을 삭제할 수 없었습니다.

팀은 [CI에서만 예약 작업의 자동 실행을 끄고 회귀 테스트 2건을 추가](https://github.com/heebaek200/stockflow/pull/190)했습니다. 테스트에서 알림 기능을 직접 호출해 같은 날 두 번 실행해도 알림이 한 건만 생기고, 다음 날에는 다시 생성되는지 확인했습니다. 수정 후 [`main`의 CI가 통과](https://github.com/heebaek200/stockflow/actions/runs/49689832775)했습니다.

### ☁️ 검증한 커밋을 두 서버에 배포하는 순서

| 단계 | [시연 배포 워크플로](.github/workflows/demo-deploy.yml)의 실행 조건과 동작 |
|---|---|
| **1. 버전 선택** | 담당자가 [DB 변경 사항](docs/deployment/db-schema-operations.md)을 확인하고 커밋 식별자(SHA)를 입력합니다. 해당 커밋이 `main`에서 CI를 통과한 기록이 있어야 다음 단계로 넘어갑니다. |
| **2. 배포 준비** | 두 서버에서 실행 중인 백엔드 이미지가 같은지 확인해 복구할 버전을 정합니다. 선택한 커밋에서 백엔드와 화면을 빌드해 Docker 이미지를 Amazon ECR에 저장하고 이미지별 식별자를 기록합니다. |
| **3. B → A 순차 교체** | [배포 스크립트](deploy/demo/rollout.py)가 내부 로드 밸런서(ALB)에서 B를 제외해 새 요청을 A로 보냅니다. 기존 요청이 끝날 시간을 둔 뒤 AWS Systems Manager로 B의 백엔드를 교체합니다. B가 상태 검사를 통과해 복귀한 뒤에만 A에 같은 이미지를 적용합니다. |
| **4. 외부 접속 확인** | 공개 HTTPS 주소에서 로그인 화면과 JS·CSS가 `200`, 로그인하지 않은 사용자의 계정 조회가 `401`을 반환하는지 확인합니다. |

[서버 교체 명령의 실행 결과가 불분명하면](docs/deployment/issue-86-alb-rolling-deployment.md#alb-recovery) 추가 교체를 멈춥니다. 담당자가 GitHub Actions와 Systems Manager의 실행 기록을 실제 서버 상태와 대조한 뒤 재개합니다.

**인수인계 게시판을 시연 환경에 배포할 때**는 [인수인계 테이블 2개와 제약 조건 3개를 먼저 적용](docs/deployment/issue-88-demo-seed.md#demo-record)한 뒤 [CI를 통과한 커밋](https://github.com/heebaek200/stockflow/actions/runs/49727194490)을 [두 서버에 배포](https://github.com/heebaek200/stockflow/actions/runs/49734309501)했습니다. 양쪽에 같은 상권 매핑 73건이 적용된 것을 확인하고 시연 데이터를 적재했습니다. 현재고 125건은 모두 마지막 재고 변동의 수량·버전과 일치했습니다.

### 🛑 교체 전에 멈춘 배포와 데이터를 다시 넣는 작업

[시연 데이터 정비 커밋](https://github.com/heebaek200/stockflow/commit/4c1a2c83c2a54349304c34f914de81621812a34a)을 배포할 때 [CI 성공 기록 확인](https://github.com/heebaek200/stockflow/actions/runs/52427681107/job/162179127722)과 [AWS 사전 명령](https://github.com/heebaek200/stockflow/actions/runs/52428069010/job/162180537267)에서 각각 한 번씩 멈췄습니다. 두 실행 모두 서버를 교체하기 전이었습니다. [사전 검사를 통과한 실행](https://github.com/heebaek200/stockflow/actions/runs/52428990040/job/162184445387)에서 B와 A를 차례로 교체하고 공개 HTTPS 접속을 확인했습니다. [단계별 실행 기록](docs/contributions/heebaek200.md#case-deployment-preflight)

[수동 테스트 데이터를 비우는 작업](https://github.com/heebaek200/stockflow/issues/200)에는 별도의 중단 시간을 뒀습니다. 작업 중 새 기록이 섞이지 않도록 Nginx와 두 백엔드를 멈추고, [Redis 인증 상태와 MySQL 업무 데이터를 정리](docs/deployment/aws-demo-operations.md#시연-db-초기화)한 뒤 시연 데이터를 다시 넣었습니다. 서비스를 재개한 뒤 기존 계정으로 새로 로그인해 화면을 확인했습니다.

### 🔄 배포가 실패해도 점주는 대시보드를 계속 볼 수 있을까?

AWS 시연 환경에서 정상 배포와 장애 복구를 각각 시험했습니다. 시험마다 점주 계정으로 한 번 로그인한 뒤 [로그인 화면과 인증이 필요한 대시보드 API를 반복 조회](deploy/demo/monitor_rollout.py)했습니다. 실패한 요청은 재시도하지 않았고, 로그인·계정 조회·세션 갱신도 집계에 포함했습니다.

| 검증 상황 | 서버에서 일어난 일 | HTTPS 요청 성공 |
|---|---|---:|
| [정상 순차 배포](docs/deployment/issue-86-alb-rolling-deployment.md#14-정상-순차-배포) | [B가 정상 복귀한 뒤 A를 교체](https://github.com/heebaek200/stockflow/actions/runs/49478070671)했습니다. 배포 전부터 종료 후까지 로그인 화면과 대시보드를 각각 340회 조회했습니다. | **683 / 683** |
| [B의 상태 검사 실패 유도](docs/deployment/issue-86-alb-rolling-deployment.md#15-b의-alb-상태-검사-실패와-복구) | B를 이전 이미지로 복구하고 A 교체를 건너뛰었습니다. [배포 실행은 실패로 기록](https://github.com/heebaek200/stockflow/actions/runs/49481321279)됐고 A가 요청을 계속 처리했습니다. 화면과 대시보드를 각각 420회 조회했습니다. | **844 / 844** |

[두 시험 모두](https://github.com/heebaek200/stockflow/pull/184) 재로그인 없이 대시보드를 조회했고 연결 실패·시간 초과·서버 오류는 **각각 0건**이었습니다. [공개 Nginx와 공유 Redis가 있는 서버 A 전체가 중단되면](docs/deployment/issue-86-alb-rolling-deployment.md#02-2-배포-중-유지할-서비스와-장애-범위) 접속과 로그인 유지를 보장할 수 없습니다.

**기존 세션을 유지할 수 없는 변경**도 있습니다. [계정 UUID를 도입한 V014](docs/deployment/db-schema-operations.md) 이관 절차는 인증 요청을 멈추고 기존 계정에 UUID를 채운 뒤 인증 서버를 모두 교체하도록 정했습니다. UUID가 없는 세션은 다시 로그인해야 합니다. 점주 인증 버전 열이 없는 DB는 [V015](https://github.com/heebaek200/stockflow/pull/284)도 기동 전에 적용합니다.

[AWS 배포 기록](https://github.com/heebaek200/stockflow/actions/runs/51555188008/job/159337695046)에서는 `7942e66` 배포와 HTTPS 응답을 확인했습니다. [발주 초안과 추천 안내 개선](https://github.com/heebaek200/stockflow/compare/7942e66b1def4b7395fa15058bacceac40ad4081...f5b8c1f6cffda1b684b4591b05cc09f2d99209c7)은 별도 버전에서 검증했습니다.

[자동 빌드와 테스트](https://github.com/heebaek200/stockflow/actions/workflows/foundation-ci.yml) · [배포 실행 이력](https://github.com/heebaek200/stockflow/actions/workflows/demo-deploy.yml) · [AWS 시연 환경 운영 매뉴얼](docs/deployment/aws-demo-operations.md) · [CI/CD 흐름도와 기술 해설](docs/tech-stack.md#pipeline)

<a id="로컬-실행-방법"></a>

## 🔌 로컬 실행 방법

<details>
<summary><strong>💻 개발 환경 준비부터 회원가입, 소셜 로그인·결제·Gemini·JWT 설정까지 펼치기</strong></summary>

<table>
<tr><th align="left">목차</th></tr>
<tr><td>

1. [공통 준비](#1-공통-준비) · [Workbench로 DB 접속하기 (선택)](#선택--mysql-workbench로-docker-db-접속)
2. [백엔드 실행](#2-백엔드-실행) (택 1) · [PowerShell](#powershell) / [Bash](#bash) / [IntelliJ IDEA](#intellij-idea)
3. [프런트엔드 실행](#3-프런트엔드-실행) (택 1) · [터미널](#터미널) / [IntelliJ IDEA](#intellij-idea에서-npm-실행)
4. [접속과 회원가입 확인](#4-접속과-회원가입-확인)

**선택 환경 설정** · [Google·네이버 소셜 인증](#google네이버-소셜-인증-환경-설정) / [PG 결제](#pg-결제-연동-환경-설정) / [Gemini API](#gemini-api-연동-환경-설정) / [JWT 유효 시간](#로컬-액세스-jwt-유효-시간)

</td></tr>
</table>

아래 순서대로 진행합니다. 백엔드와 프런트엔드는 각각 실행 방법 하나를 골라 실행한 상태로 둡니다.

```mermaid
flowchart TD
    setup["1. 공통 준비 · .env 작성 및 Docker Compose 실행"]
    backend{"2. 백엔드 실행 방법 택 1"}
    ps["PowerShell"]
    bash["Bash"]
    idea["IntelliJ IDEA"]
    frontend{"3. 프런트엔드 실행 방법 택 1"}
    terminal["터미널 · npm"]
    npm["IntelliJ IDEA · npm"]
    signup["4. 브라우저에서 접속 · Mailpit으로 가입 확인"]

    setup --> backend
    backend --> ps --> frontend
    backend --> bash --> frontend
    backend --> idea --> frontend
    frontend --> terminal --> signup
    frontend --> npm --> signup
```

<a id="1-공통-준비"></a>

### 🧰 1. 공통 준비

| 준비물 | 용도 |
|---|---|
| JDK 21 | Spring Boot 백엔드와 Gradle Wrapper 실행 |
| Node.js 24.22.1 및 npm | React·Vite 프런트엔드 실행 |
| Docker Desktop 또는 Docker Engine과 Compose | MySQL 8.4, Redis, Mailpit 실행 |
| IntelliJ IDEA (선택) | IDE에서 실행할 경우 저장소 루트를 Gradle 프로젝트로 열고 Project SDK와 Gradle JVM을 JDK 21로 설정 |

1. 저장소 루트에서 [`.env.example`](.env.example)을 `.env`로 복사합니다.

   | 환경 | 복사 명령 |
   |---|---|
   | PowerShell | `Copy-Item .env.example .env` |
   | Bash | `cp .env.example .env` |

2. 다음 명령이 출력한 세 줄을 `.env`의 해당 줄에 붙여 넣습니다. 기본 프로파일은 `local`이며, 백엔드를 시작할 때마다 스키마를 새로 생성하므로 이 프로젝트의 로컬 전용 DB를 사용합니다.

   ```sh
   node -e "const { randomBytes } = require('node:crypto'); console.log('DB_PASSWORD=' + randomBytes(24).toString('hex')); for (const key of ['JWT_SIGNING_KEY_BASE64', 'EMAIL_VERIFICATION_KEY_BASE64']) console.log(key + '=' + randomBytes(32).toString('base64'))"
   ```

3. 기존 MySQL이 `3306`번 포트를 사용 중이면 `.env`의 `DB_HOST_PORT`와 `DB_URL`의 포트를 모두 `33306`으로 맞춥니다. 소셜 로그인, 결제, 발주 추천 AI 설명을 시험하려면 [선택 환경 설정](#선택-환경-설정)을 이때 적용합니다.
4. Docker를 실행하고 저장소 루트에서 아래 명령으로 MySQL·Redis·Mailpit을 시작합니다. 명령이 성공하면 백엔드 실행으로 넘어갑니다.

   ```sh
   docker compose up -d --wait
   ```

<a id="선택--mysql-workbench로-docker-db-접속"></a>

#### 🗄️ 선택 · MySQL Workbench로 Docker DB 접속

1. Compose를 실행한 PC에서 MySQL Workbench를 열고 **MySQL Connections** 옆의 **+ 버튼**을 누릅니다. [Workbench 화면 안내](https://dev.mysql.com/doc/workbench/en/wb-getting-started-tutorial-create-connection.html)
2. 아래 값으로 연결을 설정합니다.

   | Workbench 항목 | 입력값 |
   |---|---|
   | Connection Name | `StockFlow Local` (목록에 표시할 이름) |
   | Connection Method | `Standard (TCP/IP)` |
   | Hostname | `127.0.0.1` |
   | Port | `.env`의 `DB_HOST_PORT` 값. 기본은 `3306`, 위에서 변경했다면 `33306` |
   | Username | `.env`의 `DB_USERNAME` 값. 기본은 `stockflow` |
   | Default Schema | `stockflow` |

3. **Test Connection**을 누르고 비밀번호 창에 로컬 `.env`의 `DB_PASSWORD` 값을 입력합니다. 성공하면 **OK**로 연결을 저장하고 홈에서 **StockFlow Local**을 엽니다.
4. SQL 편집기에서 `SELECT DATABASE();`를 실행해 결과가 `stockflow`인지 확인합니다. 처음에는 테이블이 비어 있을 수 있습니다. 다음 단계에서 백엔드를 기동한 뒤 **Schemas**를 새로 고치고 **stockflow → Tables**를 펼칩니다.

연결에 실패하면 저장소 루트에서 `docker compose ps mysql`로 MySQL이 `healthy`인지 확인합니다. `docker compose port mysql 3306`이 출력한 호스트 주소와 포트가 Workbench 설정과 일치해야 합니다.

<a id="2-백엔드-실행"></a>

### ⚙️ 2. 백엔드 실행

PowerShell, Bash, IntelliJ IDEA 중 **한 가지**를 선택합니다. 실행 로그에서 백엔드가 `8080`번 포트로 기동했는지 확인합니다.

<a id="powershell"></a>

#### 🪟 PowerShell

저장소 루트에서 `.env`를 불러오고 Gradle Wrapper를 실행합니다.

```powershell
Get-Content .env | ForEach-Object {
    if ($_ -match '^([A-Z_][A-Z0-9_]*)=(.*)$') {
        [Environment]::SetEnvironmentVariable($Matches[1], $Matches[2], 'Process')
    }
}
.\gradlew.bat bootRun
```

<a id="bash"></a>

#### 🐚 Bash

저장소 루트에서 `.env`를 불러오고 Gradle Wrapper를 실행합니다.

```bash
set -a
. ./.env
set +a
./gradlew bootRun
```

<a id="intellij-idea"></a>

#### 💻 IntelliJ IDEA

1. **Run → Edit Configurations… → + → Application**을 선택합니다.
2. **Main class**에 `com.stockflow.stockflow.StockflowApplication`을 지정하고, 클래스패스에는 백엔드의 main 소스가 포함된 모듈을 선택합니다. **JRE**는 JDK 21, **Working directory**는 저장소 루트로 설정합니다.
3. **Environment variables**에서 저장소 루트의 `.env`를 선택합니다. 항목이 숨겨져 있으면 **Modify options → Environment variables**를 선택합니다.
4. **Apply → OK**를 누른 뒤 상단의 **Run**(▶)을 클릭합니다. [IntelliJ 환경변수 설정](https://www.jetbrains.com/help/idea/program-arguments-and-environment-variables.html)

<a id="3-프런트엔드-실행"></a>

### 🖥️ 3. 프런트엔드 실행

백엔드를 실행한 상태에서 **터미널과 IntelliJ IDEA 중 한 가지**를 선택합니다.

<a id="터미널"></a>

#### ⌨️ 터미널

별도 터미널을 열고 저장소 루트에서 실행합니다.

```sh
npm ci --prefix frontend
npm run dev --prefix frontend
```

<a id="intellij-idea에서-npm-실행"></a>

#### 💻 IntelliJ IDEA에서 npm 실행

1. IntelliJ의 **Terminal**에서 `npm ci --prefix frontend`를 실행합니다. 처음 실행할 때와 의존성이 바뀌었을 때 필요합니다.
2. 프로젝트 창에서 [`frontend/package.json`](frontend/package.json)을 열고 `scripts`의 `dev` 왼쪽에 있는 **Run**(▶)을 클릭합니다.
3. 실행 아이콘이 보이지 않으면 **Run → Edit Configurations… → + → NPM**에서 `frontend/package.json`을 선택합니다. **Command**는 `run-script`, **Scripts**는 `dev`, **Node.js runtime**은 Node.js 24.22.1로 설정합니다. NPM 실행 설정을 지원하지 않는 IDE에서는 터미널 방법을 사용합니다. [IntelliJ npm 실행 설정](https://www.jetbrains.com/help/idea/run-debug-configuration-npm.html)

백엔드 없이 화면만 개발하려면 `npm ci --prefix frontend`를 실행한 뒤 `npm run dev:mock --prefix frontend`를 사용합니다. [프런트엔드 개발 견본](frontend/README.md)

<a id="4-접속과-회원가입-확인"></a>

### 📬 4. 접속과 회원가입 확인

브라우저에서 [https://localhost:5173](https://localhost:5173)을 엽니다. 로컬 개발 인증서 안내가 뜨면 주소가 `localhost:5173`인지 확인하고 계속합니다. 프런트엔드는 `/api` 요청을 로컬 백엔드의 `8080`번 포트로 전달합니다.

1. [점주 가입 화면](https://localhost:5173/signup)에서 `owner@example.test` 같은 테스트 이메일을 입력하고 **확인 코드 받기**를 누릅니다.
2. [Mailpit 받은편지함](http://localhost:8025)에서 **StockFlow 이메일 확인** 메일의 6자리 코드를 복사합니다.
3. 가입 화면에서 코드를 확인하고 점주 이름과 비밀번호를 입력해 가입합니다.
4. [로그인 화면](https://localhost:5173/login)의 **점주** 탭에서 등록한 계정으로 로그인합니다.

메일이 보이지 않으면 `docker compose ps mailbox`로 Mailpit 실행 여부를 확인하고 백엔드에 `.env`가 적용됐는지 확인합니다. 로컬 SMTP 기본 주소는 `127.0.0.1:1025`입니다.

<a id="선택-환경-설정"></a>

## 🔧 선택 환경 설정

기본 실행과 이메일 가입은 아래의 외부 서비스 설정 없이 확인할 수 있습니다. 시험할 기능에 필요한 값만 백엔드 시작 전에 `.env`에 넣습니다.

<a id="google네이버-소셜-인증-환경-설정"></a>

### 🔑 Google·네이버 소셜 인증 환경 설정

`.env`의 `GOOGLE_CLIENT_ID`, `GOOGLE_CLIENT_SECRET`, `NAVER_CLIENT_ID`, `NAVER_CLIENT_SECRET`에 각 개발자 콘솔에서 발급한 값을 입력합니다.
백엔드가 실행 중이면 `.env`를 다시 불러와 재기동합니다. 비밀값은 Git과 로그에 남기지 않습니다.

두 제공자 콘솔에는 `APP_ORIGIN`과 정확히 일치하는 주소를 기준으로 다음 콜백 URL을 등록합니다.

- Google: `${APP_ORIGIN}/api/auth/social/google/callback`
- 네이버: `${APP_ORIGIN}/api/auth/social/naver/callback`

기본 로컬 주소라면 `https://localhost:5173/api/auth/social/google/callback`과
`https://localhost:5173/api/auth/social/naver/callback`입니다. Google 앱이 테스트 모드이면 테스트 사용자도 등록합니다.
네이버는 애플리케이션의 서비스 URL·콜백 URL과 제공 정보의 이메일·이름 설정을 확인합니다.
`/login`의 점주 탭 또는 `/signup`에서 Google·네이버 로그인 버튼을 선택하여 소셜 인증을 시작합니다. 백엔드의 모의 제공자 자동 테스트는 실제 Client Secret 없이 실행할 수 있습니다.

<a id="pg-결제-연동-환경-설정"></a>

### 💳 PG 결제 연동 환경 설정

1. PortOne 관리자 콘솔의 **결제 연동 → 연동 정보 → 채널 관리**에서 카카오페이와 토스페이 채널을 각각 **테스트** 환경으로 추가합니다. 토스페이는 **간편결제 → 일반/정기결제**(V1·V2) 모듈에서 일반 결제를 사용합니다. [PortOne 채널 관리](https://developers.portone.io/opi/ko/console/guide/channel-manage?v=v2) · [토스페이 V2 가이드](https://developers.portone.io/opi/ko/integration/pg/v2/tosspay-v2?v=v2)
2. 같은 상점의 **식별코드 · API Keys → V2 API**와 채널 상세 화면에서 값을 확인하고, 저장소 루트의 `.env`에 입력합니다.

   | 환경변수 | 입력값 |
   |---|---|
   | `PORTONE_STORE_ID` | PortOne V2 상점 식별자(Store ID) |
   | `PORTONE_KAKAO_CHANNEL_KEY` | 카카오페이 테스트 채널 키 |
   | `PORTONE_TOSS_CHANNEL_KEY` | 토스페이 테스트 채널 키 |
   | `PORTONE_API_SECRET` | 같은 상점의 PortOne V2 API Secret |

3. 백엔드를 시작하고 점주 계정으로 로그인한 뒤 [이용권 결제 화면](https://localhost:5173/billing)에서 결제사를 선택합니다. 실제 결제 전송 전에 PortOne 콘솔에서 해당 채널이 **테스트**인지 확인하고 결제사가 안내하는 테스트 수단을 사용합니다.

`PORTONE_API_SECRET`은 백엔드에만 설정합니다. Git, 프런트엔드 설정, 로그 및 캡처에 남기지 않습니다. `local`은 시작 시 PortOne 스키마를 적용합니다.

<a id="gemini-api-연동-환경-설정"></a>

### 💡 Gemini API 연동 환경 설정

기본값은 `AI_ENABLED=false`입니다. API 키 없이도 발주 추천 수량과 기본 계산 근거를 확인할 수 있습니다. AI 설명까지 확인하려면 아래 설정을 적용합니다.

1. [Google AI Studio](https://aistudio.google.com/apikey)에서 개인 개발용 Gemini API 키를 발급합니다. 키는 로컬 `.env`에만 입력하고 Git, 프런트엔드 설정, 로그, 캡처에 남기지 않습니다.
2. 저장소 루트의 `.env`에서 아래 네 항목을 설정합니다. 기존 `.env`에 없는 항목은 추가합니다.

   | 환경변수 | 설정값 |
   |---|---|
   | `AI_ENABLED` | `true` |
   | `GEMINI_API_KEY` | 발급한 개인 개발용 키 |
   | `GEMINI_MODEL` | `gemini-3.5-flash-lite` |
   | `AI_TIMEOUT` | `10s` |

3. [백엔드 실행](#2-백엔드-실행) 절차에 따라 `.env`를 다시 불러와 시작합니다. **`local` 프로파일은 백엔드를 시작할 때마다 DB 스키마를 새로 생성합니다.**
4. 유효한 이용권이 있는 점주 계정으로 [발주 추천 API](docs/api-design.md#post-apistoresstoreidrecommendations)를 호출합니다. HTTP 201 응답의 `data.aiExplanation`에 설명이 표시되면 연동에 성공한 것입니다. Gemini 호출이 실패하면 이 값은 `null`이고 추천 수량과 기본 계산 근거는 유지됩니다.

<a id="로컬-액세스-jwt-유효-시간"></a>

### ⏱️ 로컬 액세스 JWT 유효 시간

`local` 프로파일만 활성화한 백엔드는 액세스 JWT를 기본 12시간(`43200`초)으로 발급합니다.
Postman에서 만료와 갱신을 빠르게 확인하려면 `.env`에 다음 값을 설정합니다.

```dotenv
JWT_ACCESS_TOKEN_TTL=10s
```

`10s`, `15m`, `12h`처럼 양의 정수 초로 환산되는 값을 사용합니다. 백엔드를 재기동하고 새로 로그인하거나
갱신 쿠키로 토큰을 갱신하면 새 JWT부터 변경한 유효 시간이 적용됩니다. 이미 발급된 JWT의 만료 시각은 유지됩니다.
공용 개발·CI·시연·운영과 프로파일 미지정 환경은 15분으로 발급합니다.

Redis 로그인 세션은 액세스 JWT와 별도로 3시간 미활동 시 만료됩니다. Redis 세션이 만료되거나 로그아웃하면
JWT의 남은 유효 시간과 관계없이 보호 API는 요청을 거부합니다.

</details>
