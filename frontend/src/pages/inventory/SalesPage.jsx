import { StockDeductionPage } from './StockDeductionPage.jsx'

/** 점주와 소속 점원의 판매 입력, 점주의 판매 이력을 제공한다. */
export function SalesPage(props) {
    return <StockDeductionPage {...props} mode="sale" />
}
