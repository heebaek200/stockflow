package com.stockflow.stockflow._core.pagination;

import com.stockflow.stockflow._core.error.BusinessException;
import com.stockflow.stockflow._core.error.ErrorCode;
import com.stockflow.stockflow._core.error.FieldErrorCode;
import com.stockflow.stockflow._core.error.InvalidFieldException;
import org.springframework.data.domain.PageRequest;

import java.math.BigInteger;

/** 목록 조회에 적용할 페이지 번호와 크기를 검증하고 보관한다. */
public final class PaginationRequest {
    public static final String DEFAULT_PAGE = "0";
    public static final String DEFAULT_SIZE = "20";

    private static final int MAX_SIZE = 100;
    private static final int MAX_PAGE = Integer.MAX_VALUE / MAX_SIZE;

    private final int page;
    private final int size;

    public PaginationRequest(String page, String size) {
        if (!page.matches("[+-]?[0-9]+") || !size.matches("[+-]?[0-9]+")) {
            throw new BusinessException(ErrorCode.INVALID_REQUEST);
        }

        BigInteger pageNumber = new BigInteger(page);
        BigInteger sizeNumber = new BigInteger(size);

        if (pageNumber.compareTo(BigInteger.ZERO) < 0
                || pageNumber.compareTo(BigInteger.valueOf(MAX_PAGE)) > 0) {
            throw new InvalidFieldException(
                    "page", FieldErrorCode.OUT_OF_RANGE, "입력값을 확인해 주세요.");
        }

        if (sizeNumber.compareTo(BigInteger.ONE) < 0
                || sizeNumber.compareTo(BigInteger.valueOf(MAX_SIZE)) > 0) {
            throw new InvalidFieldException(
                    "size", FieldErrorCode.OUT_OF_RANGE, "입력값을 확인해 주세요.");
        }

        this.page = pageNumber.intValue();
        this.size = sizeNumber.intValue();
    }

    public int page() {
        return page;
    }

    public int size() {
        return size;
    }

    public PageRequest toPageRequest() {
        return PageRequest.of(page, size);
    }

    public long offset() {
        return (long) page * size;
    }
}
