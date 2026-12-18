package com.stockflow.stockflow.recommendation.dto;

import com.stockflow.stockflow._core.error.FieldErrorCode;
import com.stockflow.stockflow._core.error.InvalidFieldException;
import com.stockflow.stockflow._core.validation.JsonInput;
import com.stockflow.stockflow.recommendation.enums.TurnoverTemplate;
import com.stockflow.stockflow.recommendation.service.TurnoverFormula;
import tools.jackson.databind.JsonNode;

/** JSON 타입과 수식 문법을 구분해서 검증한 설정 요청이다. */
public record TurnoverSettingsRequest(TurnoverTemplate templateCode, String customFormula) {
    public static TurnoverSettingsRequest parse(JsonNode body) {
        JsonInput.object(body);
        // 숫자는 요청 형식 오류지만 미등록 문자열은 템플릿 필드 오류로 반환한다.
        String template = JsonInput.requiredText(
                body.get("templateCode"), "templateCode", "필수 필드를 입력해 주세요.");
        TurnoverTemplate code;
        try {
            code = TurnoverTemplate.valueOf(template);
        } catch (IllegalArgumentException error) {
            throw new InvalidFieldException("templateCode", FieldErrorCode.INVALID_VALUE, "허용된 수식 템플릿을 선택해 주세요.");
        }
        // 필드 누락은 거절하고 사용자 수식의 문법 검사는 기존 모듈에 맡긴다.
        String text = JsonInput.requiredText(
                body.get("customFormula"), "customFormula", true, "필수 필드를 입력해 주세요.");
        if (code == TurnoverTemplate.CUSTOM) TurnoverFormula.validate(text);
        else if (text != null && (text.isEmpty() || text.length() > 500)) {
            throw new InvalidFieldException("customFormula", FieldErrorCode.OUT_OF_RANGE, "수식은 1~500자로 입력해 주세요.");
        }
        return new TurnoverSettingsRequest(code, code == TurnoverTemplate.CUSTOM ? text : null);
    }
}
