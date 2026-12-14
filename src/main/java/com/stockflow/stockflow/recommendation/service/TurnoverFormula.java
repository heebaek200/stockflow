package com.stockflow.stockflow.recommendation.service;

import com.stockflow.stockflow._core.error.FieldErrorCode;
import com.stockflow.stockflow._core.error.InvalidFieldException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Map;
import java.util.Set;

/** 허용된 산술식만 재귀 하강으로 파싱하며 코드나 스크립트를 실행하지 않는다. */
public final class TurnoverFormula {
    private static final Set<String> VARIABLES = Set.of("NET_SALES", "CONSUMPTION_ISSUES", "AVERAGE_CLOSING_STOCK");

    private TurnoverFormula() {}

    /** 유한 소수의 비로 값을 보존해 순환 소수도 중간 반올림 없이 계산한다. */
    public record Value(BigDecimal numerator, BigDecimal denominator) {
        public Value {
            if (denominator.signum() == 0) throw new ArithmeticException("분모가 0입니다.");
        }
        public static Value of(long number) { return new Value(BigDecimal.valueOf(number), BigDecimal.ONE); }
        public Value add(Value other) {
            return new Value(numerator.multiply(other.denominator).add(other.numerator.multiply(denominator)),
                    denominator.multiply(other.denominator));
        }
        public Value negate() { return new Value(numerator.negate(), denominator); }
        public Value multiply(Value other) {
            return new Value(numerator.multiply(other.numerator), denominator.multiply(other.denominator));
        }
        public Value divide(Value other) {
            return new Value(numerator.multiply(other.denominator), denominator.multiply(other.numerator));
        }
        public boolean isZero() { return numerator.signum() == 0; }
        public BigDecimal display() {
            BigDecimal result = numerator.divide(denominator, 4, RoundingMode.HALF_UP).stripTrailingZeros();
            return result.scale() < 0 ? result.setScale(0) : result;
        }
    }

    /** 저장 시에는 문법만 검사한다. 상수의 0 나눗셈도 조회 시 산출 불가로 처리한다. */
    public static void validate(String formula) { parse(formula); }

    public static Value evaluate(String formula, Map<String, Value> variables) {
        return parse(formula).evaluate(variables);
    }

    private interface Expression { Value evaluate(Map<String, Value> variables); }

    private static Expression parse(String formula) {
        if (formula == null || formula.isBlank() || formula.length() > 500) throw invalid();
        Parser parser = new Parser(formula);
        Expression expression = parser.sum();
        parser.spaces();
        if (parser.position != formula.length()) throw invalid();
        return expression;
    }

    private static InvalidFieldException invalid() {
        return new InvalidFieldException("customFormula", FieldErrorCode.INVALID_VALUE,
                "허용된 변수와 숫자, 사칙연산, 괄호로 1~500자의 올바른 수식을 입력해 주세요.");
    }

    private static final class Parser {
        private final String input;
        private int position;
        private Parser(String input) { this.input = input; }

        private Expression sum() {
            Expression left = product();
            while (true) {
                if (take('+')) { Expression a = left, b = product(); left = values -> a.evaluate(values).add(b.evaluate(values)); }
                else if (take('-')) { Expression a = left, b = product(); left = values -> a.evaluate(values).add(b.evaluate(values).negate()); }
                else return left;
            }
        }
        private Expression product() {
            Expression left = unary();
            while (true) {
                if (take('*')) { Expression a = left, b = unary(); left = values -> a.evaluate(values).multiply(b.evaluate(values)); }
                else if (take('/')) { Expression a = left, b = unary(); left = values -> a.evaluate(values).divide(b.evaluate(values)); }
                else return left;
            }
        }
        private Expression unary() {
            if (take('+')) return unary();
            if (take('-')) { Expression value = unary(); return values -> value.evaluate(values).negate(); }
            if (take('(')) {
                Expression value = sum();
                if (!take(')')) throw invalid();
                return value;
            }
            spaces();
            int start = position;
            if (digit()) {
                while (digit()) position++;
                if (position < input.length() && input.charAt(position) == '.') {
                    position++;
                    if (!digit()) throw invalid();
                    while (digit()) position++;
                }
                Value value = new Value(new BigDecimal(input.substring(start, position)), BigDecimal.ONE);
                return values -> value;
            }
            while (position < input.length() && ((input.charAt(position) >= 'A' && input.charAt(position) <= 'Z')
                    || input.charAt(position) == '_')) position++;
            String name = input.substring(start, position);
            if (!VARIABLES.contains(name)) throw invalid();
            return values -> values.get(name);
        }
        private boolean digit() {
            return position < input.length() && input.charAt(position) >= '0' && input.charAt(position) <= '9';
        }
        private boolean take(char token) {
            spaces();
            if (position >= input.length() || input.charAt(position) != token) return false;
            position++;
            return true;
        }
        private void spaces() {
            while (position < input.length() && Character.isWhitespace(input.charAt(position))) position++;
        }
    }
}
