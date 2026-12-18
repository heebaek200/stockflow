package com.stockflow.stockflow.account.controller;

import com.stockflow.stockflow._core.error.ApiResponse;
import com.stockflow.stockflow._core.pagination.PaginationRequest;
import com.stockflow.stockflow._core.validation.RequestParameter;
import com.stockflow.stockflow.account.dto.StaffRequests.*;
import com.stockflow.stockflow.account.security.AccountPrincipal;
import com.stockflow.stockflow.account.service.StaffService;
import jakarta.validation.Valid;
import org.springframework.http.*;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

/** 소유 점원의 계정·배정·독립 권한 관리 API를 제공한다. */
@RestController
@RequestMapping(path = "/api/staff", produces = MediaType.APPLICATION_JSON_VALUE)
public class StaffApiController {
    private final StaffService staff;
    public StaffApiController(StaffService staff) { this.staff = staff; }

    /** 소유 점원 목록에 현재 배정·권한 상태와 공통 페이지 계약을 적용한다. */
    @GetMapping
    public ResponseEntity<ApiResponse<StaffPage>> list(@AuthenticationPrincipal AccountPrincipal principal,
            @RequestParam(defaultValue = PaginationRequest.DEFAULT_PAGE) String page, @RequestParam(defaultValue = PaginationRequest.DEFAULT_SIZE) String size,
            @RequestParam(required = false) Long storeId) {
        PaginationRequest pagination = new PaginationRequest(page, size);
        // 점포 검색 조건은 선택 사항이므로 입력된 경우에만 검사한다.
        if (storeId != null) {
            RequestParameter.requirePositiveId("storeId", storeId, "양의 식별자를 입력해 주세요.");
        }
        return ResponseEntity.ok(ApiResponse.success(200, staff.list(principal, storeId, pagination)));
    }

    /** 활성 배정의 대시보드 조회·실입고 정정 권한을 독립적으로 변경한다. */
    @PutMapping("/{staffId}/permissions")
    public ResponseEntity<ApiResponse<Created>> permissions(@AuthenticationPrincipal AccountPrincipal principal,
            @PathVariable long staffId, @Valid @RequestBody Permissions request) {
        return ResponseEntity.ok(ApiResponse.success(200, staff.changePermissions(principal, positive(staffId), request)));
    }

    /** 계정은 유지하고 점포 배정만 회수한다. */
    @DeleteMapping("/{staffId}/assignment")
    public ResponseEntity<Void> revoke(@AuthenticationPrincipal AccountPrincipal principal, @PathVariable long staffId) {
        staff.revokeAssignment(principal, positive(staffId));
        return ResponseEntity.noContent().build();
    }

    /** 회수된 배정을 원래 점포에 복원한다. */
    @PutMapping("/{staffId}/assignment")
    public ResponseEntity<ApiResponse<Created>> restore(@AuthenticationPrincipal AccountPrincipal principal,
            @PathVariable long staffId, @Valid @RequestBody Permissions request) {
        return ResponseEntity.ok(ApiResponse.success(200, staff.restoreAssignment(principal, positive(staffId), request)));
    }

    /** 소유 점포에 점원을 생성하고 최초 배정을 반환한다. */
    @PostMapping
    public ResponseEntity<ApiResponse<Created>> create(@AuthenticationPrincipal AccountPrincipal principal,
            @Valid @RequestBody Create request) {
        return ResponseEntity.status(201).body(ApiResponse.success(201, staff.create(principal, request)));
    }

    /** 점원을 논리 삭제한다. */
    @DeleteMapping("/{staffId}")
    public ResponseEntity<Void> delete(@AuthenticationPrincipal AccountPrincipal principal, @PathVariable long staffId) {
        staff.delete(principal, positive(staffId));
        return ResponseEntity.noContent().build();
    }

    /** 소유 점주의 비밀번호 재설정 후 기존 로그인을 무효화한다. */
    @PutMapping("/{staffId}/password")
    public ResponseEntity<Void> reset(@AuthenticationPrincipal AccountPrincipal principal, @PathVariable long staffId,
            @Valid @RequestBody ResetPassword request) {
        staff.resetPassword(principal, positive(staffId), request.newPassword());
        return ResponseEntity.noContent().build();
    }

    /** 점원 본인의 비밀번호 변경 후 재로그인을 요구한다. */
    @PutMapping("/me/password")
    public ResponseEntity<Void> change(@AuthenticationPrincipal AccountPrincipal principal,
            @Valid @RequestBody ChangePassword request) {
        staff.changePassword(principal, request.currentPassword(), request.newPassword());
        return ResponseEntity.noContent().build();
    }

    /** 점원 ID를 검사하고 서비스에 전달할 값을 반환한다. */
    private static long positive(long id) {
        RequestParameter.requirePositiveId("staffId", id, "양의 식별자를 입력해 주세요.");
        return id;
    }
}
