package com.stockflow.stockflow.recommendation.dto;

import com.stockflow.stockflow._core.error.BusinessException;
import com.stockflow.stockflow._core.error.ErrorCode;
import com.stockflow.stockflow._core.error.FieldErrorCode;
import com.stockflow.stockflow._core.error.InvalidFieldException;
import com.stockflow.stockflow.recommendation.enums.TurnoverTemplate;
import com.stockflow.stockflow.recommendation.service.TurnoverFormula;
import tools.jackson.databind.JsonNode;

/** JSON 타입과 수식 문법을 구분해서 검증한 설정 요청이다. */
public record TurnoverSettingsRequest(TurnoverTemplate templateCode, String customFormula) {
    public static TurnoverSettingsRequest parse(JsonNode body) {
        if (body == null || !body.isObject()) throw new BusinessException(ErrorCode.INVALID_REQUEST);
        JsonNode template = body.get("templateCode");
        if (template == null || template.isNull()) throw required("templateCode");
        if (!template.isString()) throw new BusinessException(ErrorCode.INVALID_REQUEST);
        TurnoverTemplate code;
        try {
            code = TurnoverTemplate.valueOf(template.stringValue());
        } catch (IllegalArgumentException error) {
            throw new InvalidFieldException("templateCode", FieldErrorCode.INVALID_VALUE, "허용된 수식 템플릿을 선택해 주세요.");
        }
        JsonNode formula = body.get("customFormula");
        if (formula == null) throw required("customFormula");
        if (!formula.isNull() && !formula.isString()) throw new BusinessException(ErrorCode.INVALID_REQUEST);
        String text = formula.isNull() ? null : formula.stringValue();
        if (code == TurnoverTemplate.CUSTOM) TurnoverFormula.validate(text);
        else if (text != null && (text.isEmpty() || text.length() > 500)) {
            throw new InvalidFieldException("customFormula", FieldErrorCode.OUT_OF_RANGE, "수식은 1~500자로 입력해 주세요.");
        }
        return new TurnoverSettingsRequest(code, code == TurnoverTemplate.CUSTOM ? text : null);
    }
    private static InvalidFieldException required(String field) {
        return new InvalidFieldException(field, FieldErrorCode.REQUIRED, "필수 필드를 입력해 주세요.");
    }
}
