package com.stockflow.stockflow.recommendation.service;

import com.stockflow.stockflow.recommendation.dto.*;
import com.stockflow.stockflow.recommendation.enums.*;
import java.math.BigDecimal;
import java.util.*;

/** 저장된 버전은 삭제·덮어쓰지 않는다. 문구 변경 시 새 버전을 추가한다. */
public final class RecommendationExplanationTemplates {
    private static final String V1="v1";
    public static final String VERSION=V1;
    private RecommendationExplanationTemplates() {}
    public static List<RecommendationExplanationPart> basic(long quantity) {
        var parts=new ArrayList<>(List.of(RecommendationExplanationPart.RESULT,RecommendationExplanationPart.SOURCE,
                RecommendationExplanationPart.DEMAND,RecommendationExplanationPart.AVAILABLE_STOCK,RecommendationExplanationPart.SAFETY_STOCK));
        if(quantity>0) parts.add(RecommendationExplanationPart.ORDER_RULE);
        return List.copyOf(parts);
    }
    public static String render(RecommendationResponse result,String language) {
        if(!V1.equals(result.explanationTemplateVersion()) || result.explanationParts()==null) throw new IllegalArgumentException("설명 버전 누락");
        var request=RecommendationAiRequest.from(result);
        var response=new RecommendationAiResponse(request.recommendedQuantity(),request.unit(),request.sourceType(),request.warnings(),result.explanationParts());
        if(!new RecommendationAiValidator().isValid(request,response) || (request.recommendedQuantity()>0 && !result.explanationParts().contains(RecommendationExplanationPart.ORDER_RULE))) throw new IllegalArgumentException("설명 구성 오류");
        int lang=switch(language) { case "ko"->0;case "en"->1;case "ja"->2;case "zh-CN"->3;default->throw new IllegalArgumentException("지원 언어 오류"); };
        String unit=switch(request.unit()) { case EA->List.of("개","EA","個","个").get(lang);case G->"g";case ML->"mL"; };
        var sentences=new ArrayList<String>();
        for(var part:result.explanationParts()) {
            String text=switch(part) {
                case SOURCE->request.sourceType()==RecommendationDataSource.STORE_HISTORY
                        ? choose(lang,"매장의 실제 소비 이력을 기준으로 계산했습니다.","Calculated from the store's actual consumption history.","店舗の実際の消費履歴に基づいて計算しました。","根据门店的实际消耗记录计算。")
                        : choose(lang,"비교 가능한 상권의 참고 소비량을 기준으로 계산했습니다.","Calculated from comparable area consumption reference data.","比較可能な商圏の参考消費量に基づいて計算しました。","根据可比较商圈的参考消耗量计算。");
                case RESULT->request.recommendedQuantity()==0
                        ? choose(lang,"현재 추가 발주가 필요하지 않습니다.","No additional order is currently needed.","現在、追加発注は必要ありません。","目前无需追加订货。")
                        : choose(lang,"권장 추가 발주량은 %s %s입니다.","The recommended additional order is %s %s.","推奨追加発注量は%s %sです。","建议追加订货量为%s %s。").formatted(request.recommendedQuantity(),unit);
                case DEMAND->choose(lang,"예정 입고일부터 %s일간 예상 소비량은 %s %s입니다.","Expected consumption over %s days from the planned receipt date is %s %s.","入荷予定日から%s日間の予想消費量は%s %sです。","从预计入库日起%s天的预计消耗量为%s %s。").formatted(request.coverageDays(),number(request.expectedCoverageConsumption()),unit);
                case AVAILABLE_STOCK->choose(lang,"입고일 시작 예상 가용재고는 %s %s입니다.","Expected available stock at the start of the receipt date is %s %s.","入荷日開始時の予想利用可能在庫は%s %sです。","入库日开始时的预计可用库存为%s %s。").formatted(number(request.expectedAvailableStock()),unit);
                case SAFETY_STOCK->choose(lang,"안전재고는 %s %s입니다.","Safety stock is %s %s.","安全在庫は%s %sです。","安全库存为%s %s。").formatted(number(request.safetyStock()),unit);
                case ORDER_RULE->request.recommendedQuantity()==0
                        ? choose(lang,"추가 필요량이 없어 최소 주문량을 적용하지 않았습니다.","No minimum order was applied because no additional quantity is needed.","追加必要量がないため、最低発注量は適用していません。","无需追加数量，因此未应用最小订货量。")
                        : choose(lang,"최소 주문량 %s %s와 발주 단위 %s %s를 적용했습니다.","A minimum order of %s %s and an order multiple of %s %s were applied.","最低発注量%s %sと発注単位%s %sを適用しました。","已应用最小订货量%s %s和订货倍数%s %s。").formatted(request.minimumOrderQuantity(),unit,request.orderMultiple(),unit);
            };
            sentences.add(text);
        }
        for(var warning:request.warnings()) sentences.add(switch(warning) {
            case AREA_ESTIMATE->choose(lang,"매장 소비 이력이 부족하여 실제 수요와 차이가 있을 수 있습니다.","Limited store consumption history may cause differences from actual demand.","店舗の消費履歴が不足しているため、実際の需要と異なる場合があります。","门店消耗记录不足，可能与实际需求存在差异。");
            case PRE_RECEIPT_SHORTAGE->choose(lang,"예정 입고일 전에 재고가 부족할 수 있으므로 입고 일정을 확인해 주세요.","Stock may run out before the planned receipt date. Check the receipt schedule.","入荷予定日前に在庫が不足する可能性があります。入荷日程を確認してください。","预计入库日前可能缺货，请确认入库安排。");
            case EXPIRY_RISK->choose(lang,"유통기한 내 예상 소비량을 초과하여 폐기 위험이 있습니다.","The quantity exceeds expected consumption within shelf life and risks waste.","賞味期限内の予想消費量を超えるため、廃棄のリスクがあります。","数量超过保质期内的预计消耗量，存在报废风险。");
        });
        return String.join(" ",sentences);
    }
    private static String choose(int language,String... values) { return values[language]; }
    private static String number(BigDecimal value) { return value.stripTrailingZeros().toPlainString(); }
}
