# 클래스 다이어그램

## 인증과 매장 권한

```mermaid
classDiagram
    AuthApiController --> AuthenticationService
    AuthenticationService --> OwnerRepository
    AuthenticationService --> StaffRepository
    AuthenticationService --> JwtTokenService
    JwtTokenService --> RedisLoginState : stores and rotates
    RequestAuthorization --> JwtTokenService : verifies
    RequestAuthorization --> StaffAssignment : checks
    RequestAuthorization --> Entitlement : checks
    Owner "1" -- "0..1" OwnerSocialIdentity
    Owner "1" -- "0..*" Store
    Owner "1" -- "0..*" Staff
    Staff "1" -- "1" StaffAssignment
    Store "1" -- "0..*" StaffAssignment
    RestExceptionHandler ..> ApiResponse : writes errors
    RequestAuthorization ..> ApiResponse : writes security errors
```

[인증 API 계약](api-design.md#인증과-요청-보호)

## 점주 전체 게시판

```mermaid
classDiagram
    OwnerBoardApiController --> OwnerBoardService
    OwnerBoardService --> OwnerPostRepository
    OwnerBoardService --> OwnerPostCommentRepository
    Owner "1" -- "0..*" OwnerPost
    Owner "1" -- "0..*" OwnerPostComment
    OwnerPost "1" -- "0..*" OwnerPostComment
```

[게시판 API 계약](api-design.md#owner-board)

## 점포별 인수인계 게시판

```mermaid
classDiagram
    HandoverBoardApiController --> HandoverBoardService
    HandoverBoardService --> StoreAuthorization
    HandoverBoardService --> HandoverPostRepository
    HandoverBoardService --> HandoverPostCommentRepository
    Store "1" -- "0..*" HandoverPost
    HandoverPost "1" -- "0..*" HandoverPostComment
    Owner "0..1" -- "0..*" HandoverPost
    Staff "0..1" -- "0..*" HandoverPost
    Owner "0..1" -- "0..*" HandoverPostComment
    Staff "0..1" -- "0..*" HandoverPostComment
```

[인수인계 API 계약](api-design.md#handover-board)

## 재고와 추천

```mermaid
classDiagram
    InventoryApiController --> InventoryService
    InventoryService --> StockBalanceRepository
    InventoryService --> StockMovementRepository
    InventoryService --> StocktakeRepository
    RecommendationApiController --> RecommendationService
    RecommendationService --> StockBalanceRepository
    RecommendationService --> StockMovementRepository
    RecommendationService --> StoreUsageDayRepository : reads closed days
    RecommendationService --> RecommendationSnapshotRepository
    RecommendationService --> RecommendationExplanationService : explains calculated result
    Item "1" -- "1" StockBalance
    StockBalance "1" -- "0..*" StockMovement
    StockBalance "1" -- "0..*" Stocktake
    StockReceipt "1" -- "1..*" StockReceiptLine
    PurchaseOrder "1" -- "1..*" PurchaseOrderLine
    Item "1" -- "0..*" RecommendationSnapshot
    Store "1" -- "0..*" StoreUsageDay
```

[재고와 추천 업무 규칙](business-rules.md)

## 결제와 환불

```mermaid
classDiagram
    PaymentApiController --> PaymentService
    PaymentService --> PortOneClient
    PaymentService --> PaymentRepository
    PaymentService --> RefundRepository
    PaymentService --> EntitlementRepository

    class PortOneClient {
        +getPayment(paymentId)
        +cancelPayment(paymentId, reason, idempotencyKey)
    }

    Owner "1" -- "0..*" Payment
    Payment "1" -- "0..1" Entitlement
    Payment "1" -- "0..*" Refund
```

[결제·환불 API 계약](api-design.md#테스트-결제와-환불)
