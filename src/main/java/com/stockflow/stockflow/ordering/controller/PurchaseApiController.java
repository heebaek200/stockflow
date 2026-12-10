package com.stockflow.stockflow.ordering.controller;

import com.stockflow.stockflow._core.error.*;
import com.stockflow.stockflow.account.security.AccountPrincipal;
import com.stockflow.stockflow.ordering.service.PurchaseService;
import com.stockflow.stockflow.ordering.service.PurchaseValidation;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;

import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import tools.jackson.databind.JsonNode;

/**
 * 점주 거래처와 점포별 발주 API다.
 */
@RestController
@RequestMapping("/api")
public class PurchaseApiController {
    private final PurchaseService service;

    public PurchaseApiController(PurchaseService service) {
        this.service = service;
    }

    private static void positive(String field, long value) {
        if (value <= 0) PurchaseValidation.fail(field, FieldErrorCode.OUT_OF_RANGE);
    }

    private static void pagination(long page, long size) {
        if (page < 0 || page > 21_474_836) PurchaseValidation.fail("page", FieldErrorCode.OUT_OF_RANGE);
        if (size < 1 || size > 100) PurchaseValidation.fail("size", FieldErrorCode.OUT_OF_RANGE);
    }

    private static String field(JsonNode body, String name, int max, boolean nullable) {
        if (!body.isObject()) throw new BusinessException(ErrorCode.INVALID_REQUEST);
        var node = body.get(name);
        if (node == null || (node.isNull() && !nullable)) {
            PurchaseValidation.fail(name, FieldErrorCode.REQUIRED);
        }
        if (node.isNull()) return null;
        if (!node.isString()) throw new BusinessException(ErrorCode.INVALID_REQUEST);
        String value = node.asString().trim();
        if (value.isEmpty() || value.length() > max) PurchaseValidation.fail(name, FieldErrorCode.OUT_OF_RANGE);
        return value;
    }

    private static Long integer(JsonNode node, String name) {
        if (node == null || node.isNull()) {
            PurchaseValidation.fail(name, FieldErrorCode.REQUIRED);
        }
        if (!node.isIntegralNumber()) throw new BusinessException(ErrorCode.INVALID_REQUEST);
        if (!node.canConvertToLong()) PurchaseValidation.fail(name, FieldErrorCode.OUT_OF_RANGE);
        return node.longValue();
    }

    private static PurchaseService.OrderInput orderInput(JsonNode body) {
        if (!body.isObject()) throw new BusinessException(ErrorCode.INVALID_REQUEST);
        Long supplierId = integer(body.get("supplierId"), "supplierId");
        JsonNode date = body.get("orderedOn");
        if (date == null || date.isNull()) PurchaseValidation.fail("orderedOn", FieldErrorCode.REQUIRED);
        if (!date.isString() || !date.asString().matches("[0-9]{4}-[0-9]{2}-[0-9]{2}"))
            throw new BusinessException(ErrorCode.INVALID_REQUEST);
        LocalDate orderedOn;
        try {
            orderedOn = LocalDate.parse(date.asString());
        } catch (DateTimeParseException exception) {
            throw new BusinessException(ErrorCode.INVALID_REQUEST);
        }
        JsonNode list = body.get("items");
        if (list == null || list.isNull()) PurchaseValidation.fail("items", FieldErrorCode.REQUIRED);
        if (!list.isArray()) throw new BusinessException(ErrorCode.INVALID_REQUEST);
        var items = new ArrayList<PurchaseService.LineInput>();
        for (int i = 0; i < list.size(); i++) {
            JsonNode item = list.get(i);
            if (!item.isObject()) throw new BusinessException(ErrorCode.INVALID_REQUEST);
            items.add(new PurchaseService.LineInput(integer(item.get("itemId"), "items[" + i + "].itemId"),
                    integer(item.get("quantity"), "items[" + i + "].quantity")));
        }
        return new PurchaseService.OrderInput(supplierId, orderedOn, items);
    }

    @GetMapping("/suppliers")
    public ApiResponse<?> suppliers(@AuthenticationPrincipal AccountPrincipal user,
                                    @RequestParam(defaultValue = "0") long page, @RequestParam(defaultValue = "20") long size) {
        pagination(page, size);
        return ApiResponse.success(200, service.suppliers(user, (int) page, (int) size));
    }

    @PostMapping("/suppliers")
    public ResponseEntity<?> createSupplier(@AuthenticationPrincipal AccountPrincipal user, @RequestBody JsonNode body) {
        return ResponseEntity.status(201).body(ApiResponse.success(201, service.createSupplier(user, field(body, "name", 150, false), field(body, "contact", 255, true))));
    }

    @GetMapping("/suppliers/{supplierId}")
    public ApiResponse<?> supplier(@AuthenticationPrincipal AccountPrincipal user, @PathVariable long supplierId) {
        positive("supplierId", supplierId);
        return ApiResponse.success(200, service.supplier(user, supplierId));
    }

    @PutMapping("/suppliers/{supplierId}")
    public ApiResponse<?> updateSupplier(@AuthenticationPrincipal AccountPrincipal user, @PathVariable long supplierId, @RequestBody JsonNode body) {
        positive("supplierId", supplierId);
        return ApiResponse.success(200, service.updateSupplier(user, supplierId, field(body, "name", 150, false), field(body, "contact", 255, true)));
    }

    @DeleteMapping("/suppliers/{supplierId}")
    public ResponseEntity<Void> deleteSupplier(@AuthenticationPrincipal AccountPrincipal user, @PathVariable long supplierId) {
        positive("supplierId", supplierId);
        service.deleteSupplier(user, supplierId);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/stores/{storeId}/orders")
    public ApiResponse<?> orders(@AuthenticationPrincipal AccountPrincipal user, @PathVariable long storeId,
                                 @RequestParam(defaultValue = "0") long page, @RequestParam(defaultValue = "20") long size,
                                 @RequestParam(required = false) LocalDate fromDate, @RequestParam(required = false) LocalDate toDate,
                                 @RequestParam(required = false) Long itemId) {
        positive("storeId", storeId);
        pagination(page, size);
        return ApiResponse.success(200, service.orders(user, storeId, fromDate, toDate, itemId, (int) page, (int) size));
    }

    @GetMapping("/stores/{storeId}/orders/{orderId}")
    public ApiResponse<?> order(@AuthenticationPrincipal AccountPrincipal user, @PathVariable long storeId, @PathVariable long orderId) {
        positive("storeId", storeId);
        positive("orderId", orderId);
        return ApiResponse.success(200, service.order(user, storeId, orderId));
    }

    @PostMapping("/stores/{storeId}/orders")
    public ResponseEntity<?> createOrder(@AuthenticationPrincipal AccountPrincipal user, @PathVariable long storeId, @RequestBody JsonNode body) {
        positive("storeId", storeId);
        return ResponseEntity.status(201).body(ApiResponse.success(201, service.saveOrder(user, storeId, null, orderInput(body))));
    }

    @PutMapping("/stores/{storeId}/orders/{orderId}")
    public ApiResponse<?> updateOrder(@AuthenticationPrincipal AccountPrincipal user, @PathVariable long storeId, @PathVariable long orderId, @RequestBody JsonNode body) {
        positive("storeId", storeId);
        positive("orderId", orderId);
        return ApiResponse.success(200, service.saveOrder(user, storeId, orderId, orderInput(body)));
    }

    @DeleteMapping("/stores/{storeId}/orders/{orderId}")
    public ResponseEntity<Void> deleteOrder(@AuthenticationPrincipal AccountPrincipal user, @PathVariable long storeId, @PathVariable long orderId) {
        positive("storeId", storeId);
        positive("orderId", orderId);
        service.deleteOrder(user, storeId, orderId);
        return ResponseEntity.noContent().build();
    }
}
