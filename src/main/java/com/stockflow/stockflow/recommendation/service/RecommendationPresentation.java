package com.stockflow.stockflow.recommendation.service;

import com.stockflow.stockflow.account.security.AccountPrincipal;
import com.stockflow.stockflow.account.service.*;
import com.stockflow.stockflow.recommendation.dto.*;
import org.springframework.stereotype.Service;
import lombok.RequiredArgsConstructor;

/** 언어 선택과 저장 정보의 표시만 수행한다. 계산·AI 호출·이력 갱신을 하지 않는다. */
@Service @RequiredArgsConstructor
public class RecommendationPresentation {
    private final AccountService accounts;
    public String language(AccountPrincipal principal,String requested) {
        return requested==null ? accounts.current(principal).preferredLanguage() : PreferredLanguages.require(requested,"language");
    }
    public RecommendationResponse localize(RecommendationResponse result,String language) {
        try { return result.withLocalized(RecommendationExplanationTemplates.render(result,language),language,false); }
        catch(RuntimeException unavailable) {
            String original=result.aiExplanation()==null || result.aiExplanation().isBlank() ? result.explanation() : result.aiExplanation();
            return result.withLocalized(original,null,true);
        }
    }
    public RecommendationHistoryResponse.Entry localize(RecommendationHistoryResponse.Entry entry,String language) {
        return new RecommendationHistoryResponse.Entry(localize(entry.result(),language),entry.itemName(),entry.itemDeletedAt());
    }
}
