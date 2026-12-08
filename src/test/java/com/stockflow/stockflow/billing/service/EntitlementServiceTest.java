//package com.stockflow.stockflow.billing.service;
//
//import static org.assertj.core.api.Assertions.assertThat;
//import static org.mockito.ArgumentMatchers.any;
//import static org.mockito.Mockito.mock;
//import static org.mockito.Mockito.never;
//import static org.mockito.Mockito.verify;
//import static org.mockito.Mockito.when;
//
//import com.stockflow.stockflow.account.entity.Owner;
//import com.stockflow.stockflow.billing.dto.CurrentEntitlementResponse;
//import com.stockflow.stockflow.billing.entity.Entitlement;
//import com.stockflow.stockflow.billing.entity.Payment;
//import com.stockflow.stockflow.billing.enums.EntitlementState;
//import com.stockflow.stockflow.billing.repository.EntitlementRepository;
//import java.time.Clock;
//import java.time.Instant;
//import java.time.LocalDateTime;
//import java.time.ZoneOffset;
//import java.util.List;
//import java.util.Optional;
//import org.junit.jupiter.api.BeforeEach;
//import org.junit.jupiter.api.Test;
//
//class EntitlementServiceTest {
//
//    private static final Instant NOW = Instant.parse("2026-12-07T12:00:00Z");
//
//    private final EntitlementRepository repository = mock(EntitlementRepository.class);
//    private final EntitlementService service = new EntitlementService(
//            repository,
//            Clock.fixed(NOW, ZoneOffset.UTC)
//    );
//
//    @BeforeEach
//    void setUp() {
//        when(repository.existsActiveUnrefundedByOwnerId(
//                1L, LocalDateTime.ofInstant(NOW, ZoneOffset.UTC)))
//                .thenReturn(false);
//        when(repository.existsByOwnerId(1L)).thenReturn(false);
//    }
//
//    @Test
//    void 이용권_기록이_없으면_미구매_상태다() {
//        assertThat(service.state(1L)).isEqualTo(EntitlementState.NOT_PURCHASED);
//    }
//
//    @Test
//    void 유효한_이용권이_있으면_활성_상태다() {
//        when(repository.findActiveEntitlements(1L, LocalDateTime.ofInstant(NOW, ZoneOffset.UTC)))
//                .thenReturn(List.of(mock(Entitlement.class)));
//
//        assertThat(service.state(1L)).isEqualTo(EntitlementState.ACTIVE);
//    }
//
//    @Test
//    void 이용권_이력이_있지만_현재_유효한_이용권이_없으면_만료_상태다() {
//        when(repository.existsByOwner_Id(1L)).thenReturn(true);
//
//        assertThat(service.state(1L)).isEqualTo(EntitlementState.INACTIVE);
//    }
//
//    @Test
//    void 현재_응답은_상태와_최종_만료_시각을_함께_반환한다() {
//        LocalDateTime expiresAt = LocalDateTime.of(2027, 1, 6, 12, 0);
//        when(repository.findLatestUnexpiredExpiresAt(1L, LocalDateTime.ofInstant(NOW, ZoneOffset.UTC)))
//                .thenReturn(expiresAt);
//
//        CurrentEntitlementResponse response = service.current(1L);
//
//        assertThat(response.state()).isEqualTo(EntitlementState.NOT_PURCHASED);
//        assertThat(response.finalExpiresAt()).isEqualTo(expiresAt.atOffset(ZoneOffset.UTC));
//    }
//
//    @Test
//    void 이미_이용권이_부여된_결제에는_다시_생성하지_않는다() {
//        Payment payment = mock(Payment.class);
//        Entitlement existing = mock(Entitlement.class);
//        when(payment.getId()).thenReturn(25L);
//        when(repository.findByPaymentId(25L)).thenReturn(Optional.of(existing));
//
//        assertThat(service.grantOnce(payment, LocalDateTime.ofInstant(NOW, ZoneOffset.UTC)))
//                .isSameAs(existing);
//        verify(repository, never()).save(any(Entitlement.class));
//        verify(repository, never()).findLatestUnexpiredExpiresAt(any(), any());
//    }
//
//    @Test
//    void 아직_시작하지_않은_연장_이용권의_최종_만료부터_새_기간을_부여한다() {
//        Payment payment = mock(Payment.class);
//        Owner owner = mock(Owner.class);
//        LocalDateTime acquiredAt = LocalDateTime.ofInstant(NOW, ZoneOffset.UTC);
//        LocalDateTime latestExpiresAt = acquiredAt.plusDays(4);
//        when(payment.getId()).thenReturn(26L);
//        when(payment.getOwner()).thenReturn(owner);
//        when(owner.getId()).thenReturn(1L);
//        when(repository.findByPaymentId(26L)).thenReturn(Optional.empty());
//        when(repository.findLatestUnexpiredExpiresAt(1L, acquiredAt)).thenReturn(latestExpiresAt);
//        when(repository.save(any(Entitlement.class))).thenAnswer(invocation -> invocation.getArgument(0));
//
//        Entitlement saved = service.grantOnce(payment, acquiredAt);
//
//        assertThat(saved.getOwner()).isSameAs(owner);
//        assertThat(saved.getPayment()).isSameAs(payment);
//        assertThat(saved.getAcquiredAt()).isEqualTo(acquiredAt);
//        assertThat(saved.getStartsAt()).isEqualTo(latestExpiresAt);
//        assertThat(saved.getExpiresAt()).isEqualTo(latestExpiresAt.plusDays(30));
//    }
//}
