import { StockDeductionPage } from './StockDeductionPage.jsx'

/** 점주와 소속 점원의 소비·폐기·분실 출고 입력을 제공한다. */
export function IssuesPage(props) {
    return <StockDeductionPage {...props} mode="issue" />
}
