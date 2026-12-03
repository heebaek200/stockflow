# 신규 카페 매장의 상권 참고 수요 데이터 기술검증

검증일 **2026-12-03** · 대상 **부산광역시 부산진구 전포1동 카페**

## 1. 결론과 검증 범위

조사한 국내 공개 자료에서 **지역·매출 수준·매장 규모와 품목·기준 단위별 사용량을 함께 갖춘 카페 데이터**는 확보하지 못했다. 소상공인365의 전포1동 카페 리포트는 상권 배경에 사용하고, 신규 매장에 연결할
품목별 참고량은 재현 가능한 가상 데이터로 검증했다. 이번 검증은 독립 샘플의 가공과 매칭까지이며, 실제 발주 수량이나 예측 정확도는 검증 범위 밖이다.

StockFlow는 같은 매장·품목의 실입고가 10회 이상이고 관측 일자가 7일 이상이면 매장 이력을 사용한다. 그 조건을 충족하기 전에는 지역·매출 구간·규모가 같은 비교 데이터에서 품목과 기준 단위가 일치하는
일평균 소모량을 찾는다. 두 근거가 모두 부족하면 수량 없이 산출 불가 사유를
안내한다. [업무 규칙](../business-rules.md#카페-발주량-산정) · [DB 설계](../database-design.md)

## 2. 국내 데이터 후보 비교

| 후보 및 기관                                          | 수집 가능 여부와 방법                                                            | 갱신 및 지역·기간 단위                                                                  | 이용·재배포 조건                          | 제공 필드와 채택 판단                                                                                                                                                                                                                                                                   |
|-------------------------------------------------------|----------------------------------------------------------------------------------|-----------------------------------------------------------------------------------------|-------------------------------------------|-----------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| 소상공인365 상권분석 · 소상공인시장진흥공단           | 웹에서 영역·업종 선택 후 PDF 저장. 전포1동 카페 리포트 열람 및 PDF 내보내기 확인 | 포털 메타데이터는 수시로 표시. 리포트는 행정동·선택 영역을 비교하며 매출 추이는 월별    | 포털에 `이용허락범위 제한 없음` 표시      | 업소 수, 추정 매출액·매출건수, 유동인구, 배달 매출. 개별 매장 규모에 연결되는 품목별 소모 수량이 없어 **상권 배경으로 채택**. [제공 안내](https://www.data.go.kr/data/15143517/fileData.do) · [전포1동 카페 리포트](https://bigdata.sbiz.or.kr/gis/report/viewer.sg?reportId=122251689) |
| 상가·상권정보 · 소상공인시장진흥공단                  | 공개 CSV 다운로드 또는 인증키를 발급받아 REST API 조회. 제공 명세 확인           | 파일은 분기, API 갱신 표기는 실시간. 전국 점포별 기준 시점 자료                         | 포털에 `이용허락범위 제한 없음` 표시      | 주소, 좌표, 상가업소번호, 업종코드. 카페 분포 확인에 쓸 수 있고 매출·매장 규모·품목 소비량은 공개 필드에 없음. **입지 보조 자료**. [CSV](https://www.data.go.kr/data/15083033/fileData.do) · [API](https://www.data.go.kr/data/15012005/openapi.do)                                     |
| 주요상권 단위 메뉴 판매동향 · 한국농수산식품유통공사  | 공공데이터포털에서 KADX 연계 CSV의 공개 설명 확인. 원본 파일 확보 여부는 미확인  | 2023-07~2024-12, 시도·시군구·상권·업종별 월 집계. 이후 갱신 주기는 미확인               | 무료 표시. 가공·재배포 허용 범위는 미확인 | 메뉴별 매출액·판매건수·단가. 전포1동 카페 포함 여부는 미확인이고, 공개 설명에 매장 규모·원재료 소모량이 없음. **수량 근거 채택 보류**. [제공 안내](https://www.data.go.kr/data/98228/linkedData.do)                                                                                     |
| 중식·일식·양식 식자재 보고서 · 한국농수산식품유통공사 | 공공데이터포털에서 KADX 연계 CSV의 공개 설명 확인. 원본 파일 확보 여부는 미확인  | POS 가맹점·판매연월 단위로 월별 작성·배포. 지역 식별 필드는 공개 명세에서 확인되지 않음 | 무료 표시. 가공·재배포 허용 범위는 미확인 | 재료명·추정 사용량·단위(`g`, `mL` 등)가 있으나 대상은 중식·일식·양식·기타 외국식이다. 카페와 규모별 비교 조건을 확인할 수 없어 **수량 근거 채택 보류**. [제공 안내](https://www.data.go.kr/data/81297/linkedData.do)                                                                    |

전포1동 리포트 4쪽의 2026년 9월 업소 수는 전포1동 155개, 보고서의 선택 영역 39개다. 시연 상권은 이 중 **행정동 전포1동**으로 설정한다. 리포트의 업소 수·매출액·유동인구는 배경 출처로 연결한다.
음료 판매잔수, 메뉴 비율, 투입량과 로스율은 아래 시연 가정에서
정한다. [전포1동 카페 리포트](https://bigdata.sbiz.or.kr/gis/report/viewer.sg?reportId=122251689)

## 3. 부산 전포1동 가상 데이터 생성 규칙

참조 기간은 **2026-11-01~2026-11-30**이며, 양 끝 날짜를 포함한 30일 동안 매일 같은 판매량을 가정한다. 지역 키 `SIM_BUSAN_JEONPO1`과 매출·규모 코드는 이 검증에서 사용하는
시연 키다. 아래 매출과 면적은 관측값이 아닌 비교 조건이며, 일매출은 가상 음료 1잔당 4,800원을 적용한 값이다.

| 매출 구간 `sales_band` | 규모 구간 `size_band` | 시연 매장 조건                                          | 가상 일매출 | 일 판매잔수 | 포장 비중 |
|------------------------|-----------------------|---------------------------------------------------------|------------:|------------:|----------:|
| `TIER_LOW`             | `SMALL_TAKEOUT`       | 일매출 50만 원 미만 · 10평 미만                         |   384,000원 |          80 |       90% |
| `TIER_MID`             | `MEDIUM_STANDARD`     | 일매출 50만 원 이상~120만 원 미만 · 10평 이상~25평 미만 |   864,000원 |         180 |       65% |
| `TIER_HIGH`            | `LARGE_BAKERY`        | 일매출 120만 원 이상 · 25평 이상                        | 1,680,000원 |         350 |       45% |

메뉴 비율은 아메리카노 45%, 라테 30%, 바닐라 라테 10%, 논커피 15%다. 품목별 사용량은 다음 규칙으로 계산한다.

| 품목 키            | 기준 단위 저장 코드 |                       적용 판매 비율 | 잔당 사용량 | 로스율 |
|--------------------|---------------------|-------------------------------------:|------------:|-------:|
| `BEAN_ESPRESSO`    | `G`                 | 아메리카노·라테·바닐라 라테 합계 85% |          20 |     8% |
| `MILK_WHITE`       | `ML`                |            라테·바닐라 라테 합계 40% |         200 |     5% |
| `SYRUP_VANILLA`    | `ML`                |                      바닐라 라테 10% |          25 |     3% |
| `CUP_TAKEOUT_14OZ` | `EA`                |                     규모별 포장 비중 |           1 |     2% |

1. 일 판매잔수에 품목 적용 비율, 잔당 사용량, `(1 + 로스율)`을 차례로 곱한다. 매일 같은 값을 전제로 하므로 기간 총량을 30일로 나눈 값과 일별 계산값이 같다.
2. 시연용 일평균은 소수점 첫째 자리로 반올림하고, DB 입력값은 `DECIMAL(19,4)`에 맞춰 소수점 넷째 자리까지 표기한다. 평균값은 소수일 수 있고 재고 변동은 정수 기준 단위로 기록한다.
3. 결과를 `area_usage_reference`의 입력 필드로 변환한다. 집계 기간은 `period_start`와 `period_end`로 나누고, 출처 키를
   `SYNTHETIC_JEONPO1_RECIPE_V1`, 가상 여부를 `true`로 기록한다. 이 출처 키는 이 문서의 생성 규칙을 가리킨다.
4. 로스율은 음료 제조와 포장 과정의 정상적인 추가 소모에만 적용한다. 별도로 기록하는 폐기·분실 출고는 추천 수요 집계에서 제외한다. 가상 참고량에는 로스율이 이미 적용돼 있으므로 추천 계산 시 같은
   로스를 다시 가산하지 않는다. 가상 레시피는 샘플 생성에만 사용한다. [재고와 판매 규칙](../business-rules.md#재고와-판매-규칙)

## 4. 가공 샘플과 재현 방법

중형·중간 매출 구간 4행과 소형·낮은 매출 구간의 원두 1행을 앞에서부터 발췌했다. 아래 [재현 코드](#재현-코드)는 세 조건과 네 품목을 조합한 12행을 표준 출력으로 생성한다.

```csv
area_code,sales_band,size_band,item_key,base_unit,period_start,period_end,average_daily_usage,source_key,is_synthetic
SIM_BUSAN_JEONPO1,TIER_MID,MEDIUM_STANDARD,BEAN_ESPRESSO,G,2026-11-01,2026-11-30,3304.8000,SYNTHETIC_JEONPO1_RECIPE_V1,true
SIM_BUSAN_JEONPO1,TIER_MID,MEDIUM_STANDARD,MILK_WHITE,ML,2026-11-01,2026-11-30,15120.0000,SYNTHETIC_JEONPO1_RECIPE_V1,true
SIM_BUSAN_JEONPO1,TIER_MID,MEDIUM_STANDARD,SYRUP_VANILLA,ML,2026-11-01,2026-11-30,463.5000,SYNTHETIC_JEONPO1_RECIPE_V1,true
SIM_BUSAN_JEONPO1,TIER_MID,MEDIUM_STANDARD,CUP_TAKEOUT_14OZ,EA,2026-11-01,2026-11-30,119.3000,SYNTHETIC_JEONPO1_RECIPE_V1,true
SIM_BUSAN_JEONPO1,TIER_LOW,SMALL_TAKEOUT,BEAN_ESPRESSO,G,2026-11-01,2026-11-30,1468.8000,SYNTHETIC_JEONPO1_RECIPE_V1,true
```

### 재현 코드

아래 코드 블록을 복사해 `node`로 연 REPL에 붙여 넣으면 CSV가 출력된다. 외부 패키지나 서비스 연결은 필요 없다. 검증 결과 다섯 건은 표준 오류로 출력한다.

```javascript
{
    const area = "SIM_BUSAN_JEONPO1";
    const start = "2026-11-01";
    const end = "2026-11-30";
    const source = "SYNTHETIC_JEONPO1_RECIPE_V1";
    const profiles = [
        {sales: "TIER_MID", size: "MEDIUM_STANDARD", cups: 180, takeout: 0.65},
        {sales: "TIER_LOW", size: "SMALL_TAKEOUT", cups: 80, takeout: 0.90},
        {sales: "TIER_HIGH", size: "LARGE_BAKERY", cups: 350, takeout: 0.45},
    ];
    const items = [
        {key: "BEAN_ESPRESSO", unit: "G", share: 0.85, amount: 20, loss: 0.08},
        {key: "MILK_WHITE", unit: "ML", share: 0.40, amount: 200, loss: 0.05},
        {key: "SYRUP_VANILLA", unit: "ML", share: 0.10, amount: 25, loss: 0.03},
        {key: "CUP_TAKEOUT_14OZ", unit: "EA", amount: 1, loss: 0.02},
    ];
    const rows = profiles.flatMap(({sales, size, cups, takeout}) =>
        items.map(({key, unit, share = takeout, amount, loss}) => {
            const dailyUsage = cups * share * amount * (1 + loss);
            return [area, sales, size, key, unit, start, end,
                (Math.round(dailyUsage * 10) / 10).toFixed(4), source, true];
        }),
    );
    const lookup = (criteria) => rows.find(
        (row) => criteria.every((value, index) => row[index] === value),
    )?.[7] ?? null;
    const tests = [
        ["matching", [area, "TIER_MID", "MEDIUM_STANDARD", "BEAN_ESPRESSO", "G"], "3304.8000"],
        ["unit_mismatch", [area, "TIER_MID", "MEDIUM_STANDARD", "MILK_WHITE", "EA"], null],
        ["missing_item", [area, "TIER_MID", "MEDIUM_STANDARD", "MATCHA_POWDER", "G"], null],
        ["size_mismatch", [area, "TIER_MID", "SMALL_TAKEOUT", "BEAN_ESPRESSO", "G"], null],
        ["area_mismatch", ["SIM_BUSAN_HAEUNDAE", "TIER_MID", "MEDIUM_STANDARD", "BEAN_ESPRESSO", "G"], null],
    ];
    for (const [name, criteria, expected] of tests) {
        const actual = lookup(criteria);
        if (actual !== expected) throw new Error(`${name}: expected ${expected}, got ${actual}`);
        console.error(`PASS ${name}: ${actual}`);
    }

    const header = "area_code,sales_band,size_band,item_key,base_unit,period_start,period_end,average_daily_usage,source_key,is_synthetic";
    console.log([header, ...rows.map((row) => row.join(","))].join("\n"));
}
```

## 5. 신규 매장 참고량 매칭 결과

아래 요청은 자체 소비 이력이 부족한 신규 매장을 가정한다. 매장에 등록한 품목에 대응하는 상권 비교 품목 키(`item_key`)가 이미 결정돼 있다고 전제했다. 후보 행의 집계 기간은 샘플의 고정 기간이며,
`area_code`, `sales_band`, `size_band`, `item_key`,
`base_unit` 다섯 값이 일치할 때 참고량을 연결했다. 기준 단위가 다르면 이 검증에서는 자동 환산을 적용하지 않았다.

| 사례             | 신규 매장 입력                                                   | 관찰 결과                                                                     |
|------------------|------------------------------------------------------------------|-------------------------------------------------------------------------------|
| 일치             | 전포1동 / `TIER_MID` / `MEDIUM_STANDARD` / `BEAN_ESPRESSO` / `G` | **연결 성공 · 3,304.8g/일**                                                   |
| 기준 단위 불일치 | 동일 지역·매출·규모 / `MILK_WHITE` / `EA`                        | **산출 불가 · `null`**. 비교 행의 저장 코드는 `ML`                            |
| 품목 누락        | 동일 지역·매출·규모 / `MATCHA_POWDER` / `G`                      | **산출 불가 · `null`**. 해당 품목의 비교 행 없음                              |
| 규모 불일치      | 전포1동 / `TIER_MID` / `SMALL_TAKEOUT` / `BEAN_ESPRESSO` / `G`   | **산출 불가 · `null`**. 다른 매출 구간에 소형 점포 행이 있어도 이 조합은 없음 |
| 지역 불일치      | 해운대 / `TIER_MID` / `MEDIUM_STANDARD` / `BEAN_ESPRESSO` / `G`  | **산출 불가 · `null`**. 동일 상권의 비교 행 없음                              |

서비스에 적용하려면 매장 품목(`item`)과 `area_usage_reference.item_key`를 연결하는 설계가 필요하다. 예를 들어 매장마다 이름이 다른 ‘에스프레소 원두’, ‘커피 원두’, ‘아라비카 블렌드’를
용도에 따라 `BEAN_ESPRESSO`에 연결할 수 있어야 한다. 연결 정보의 저장 방식과 키가 정해지지 않은 품목의 처리는 후속 DB·API 설계에서 검토한다.

실데이터를 도입하려면 동일 조건으로 집계할 수 있는 카페별 실제 소모 기록 또는 판매 수량과 매장별 레시피 및 관측 기간이 필요하다. 접근·재배포 조건까지 확인한 뒤, 실측 또는 추정의 근거를 별도 출처로 기록하고
실제 자료에서 다시 산정한다. 가상 데이터는 이력이 부족할 때의 조회·실패 동작을 재현하는 시연 근거다.
