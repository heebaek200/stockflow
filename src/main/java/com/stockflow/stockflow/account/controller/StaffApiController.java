package com.stockflow.stockflow.account.controller;

import com.stockflow.stockflow._core.error.*;
import com.stockflow.stockflow.account.dto.StaffRequests.*;
import com.stockflow.stockflow.account.security.AccountPrincipal;
import com.stockflow.stockflow.account.service.StaffService;
import jakarta.validation.Valid;
import org.springframework.http.*;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

/** #27 범위의 점원 생성·삭제와 비밀번호 관리 API를 제공한다. */
@RestController
@RequestMapping(path = "/api/staff", produces = MediaType.APPLICATION_JSON_VALUE)
public class StaffApiController {
    private final StaffService staff;
    public StaffApiController(StaffService staff) { this.staff = staff; }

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

    private static long positive(long id) {
        if (id <= 0) throw new InvalidFieldException("staffId", FieldErrorCode.OUT_OF_RANGE, "양의 식별자를 입력해 주세요.");
        return id;
    }
}
