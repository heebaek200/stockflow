package com.stockflow.stockflow.inventory.service;

import static com.stockflow.stockflow.account.service.StoreAuthorization.Permission.STORE_WRITE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import com.stockflow.stockflow._core.error.BusinessException;
import com.stockflow.stockflow._core.error.ErrorCode;
import com.stockflow.stockflow._core.error.FieldErrorCode;
import com.stockflow.stockflow._core.error.InvalidFieldException;
import com.stockflow.stockflow.account.security.AccountPrincipal;
import com.stockflow.stockflow.account.security.AccountRole;
import com.stockflow.stockflow.account.service.StoreAuthorization;
import com.stockflow.stockflow.inventory.dto.QuantityCheckResponse;
import com.stockflow.stockflow.inventory.dto.StockDeductionRequest.QuantityCheck;
import com.stockflow.stockflow.inventory.dto.StockReceiptRequest.Line;
import com.stockflow.stockflow.inventory.entity.Item;
import com.stockflow.stockflow.inventory.enums.InventoryUnit;
import com.stockflow.stockflow.inventory.repository.ItemRepository;
import com.stockflow.stockflow.inventory.repository.StockMovementRepository;
import com.stockflow.stockflow.inventory.repository.StockMovementRepository.QuantitySample;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class QuantityCheckServiceTest {

    private final StoreAuthorization authorization = mock(StoreAuthorization.class);
    private final ItemRepository items = mock(ItemRepository.class);
    private final StockMovementRepository movements = mock(StockMovementRepository.class);
    private final QuantityCheckService service = new QuantityCheckService(authorization, items, movements);
    private final AccountPrincipal staff = new AccountPrincipal(1L, AccountRole.STAFF, "staff");
    private final AccountPrincipal owner = new AccountPrincipal(2L, AccountRole.OWNER, "owner");

    @Test
    void receiptBatchesItemsAndReturnsOnlyWarningsInInputOrderForStaff() {
        List<Long> ids = List.of(3L, 2L, 1L);
        when(items.findActiveItemIds(7L, ids)).thenReturn(ids);
        List<QuantitySample> history = new ArrayList<>(samples(1, 100));
        history.addAll(samples(3, 2));
        when(movements.findRecentQuantitySamples(7L, ids, "RECEIPT")).thenReturn(history);

        QuantityCheckResponse.Receipt result = service.checkReceipt(staff, 7L,
                List.of(new Line(0, 3, 6), new Line(1, 2, 1000), new Line(2, 1, 400)));

        assertThat(result.warnings()).extracting(QuantityCheckResponse.Warning::itemId)
                .containsExactly(3L, 1L);
        assertThat(result.warnings().getFirst().medianQuantity()).isEqualByComparingTo("2");
        assertThat(result.warnings().getLast().multiple()).isEqualByComparingTo("4");
        verify(authorization).require(staff, 7L, STORE_WRITE);
        verify(items).findActiveItemIds(7L, ids);
        verify(movements).findRecentQuantitySamples(7L, ids, "RECEIPT");
        verifyNoMoreInteractions(items, movements);
    }

    @ParameterizedTest
    @ValueSource(longs = {1L, 2L})
    void duplicateOrUnavailableReceiptItemReportsOriginalIndex(long secondId) {
        when(items.findActiveItemIds(7L, List.of(1L, secondId))).thenReturn(List.of(1L));
        assertThatThrownBy(() -> service.checkReceipt(owner, 7L,
                List.of(new Line(0, 1, 5), new Line(1, secondId, 6))))
                .isInstanceOfSatisfying(InvalidFieldException.class, exception -> {
                    assertThat(exception.error().field()).isEqualTo("items[1].itemId");
                    assertThat(exception.error().code()).isEqualTo(FieldErrorCode.INVALID_VALUE);
                });
        verifyNoInteractions(movements);
    }

    @Test
    void onlyOwnerReceivesSalesComparisonValues() {
        activeItem(InventoryUnit.EA);
        List<QuantitySample> history = samples(1, 2);
        when(movements.findRecentQuantitySamples(7L, List.of(1L), "SALE")).thenReturn(history);
        QuantityCheck request = new QuantityCheck(1, 20);

        QuantityCheckResponse.Sale result = service.checkSale(owner, 7L, request);
        assertThat(result.warning()).isTrue();
        assertThat(result.medianQuantity()).isEqualByComparingTo("2");
        assertThat(result.multiple()).isEqualByComparingTo("10");
        assertThat(service.checkSale(staff, 7L, request))
                .isEqualTo(new QuantityCheckResponse.Sale(true, null, null));
        verify(authorization).require(owner, 7L, STORE_WRITE);
        verify(authorization).require(staff, 7L, STORE_WRITE);
    }

    @ParameterizedTest
    @CsvSource({"G,100", "ML,100", "EA,9"})
    void excludedSalesSkipHistory(InventoryUnit unit, long quantity) {
        activeItem(unit);
        assertThat(service.checkSale(owner, 7L, new QuantityCheck(1, quantity)).warning()).isFalse();
        verifyNoInteractions(movements);
    }

    @Test
    void unavailableSaleItemIsRejectedEvenBelowThreshold() {
        assertThatThrownBy(() -> service.checkSale(owner, 7L, new QuantityCheck(1, 1)))
                .isInstanceOfSatisfying(BusinessException.class,
                        exception -> assertThat(exception.code()).isEqualTo(ErrorCode.RESOURCE_NOT_FOUND));
        verifyNoInteractions(movements);
    }

    @Test
    void deniedStoreAccessStopsBothChecksBeforeItemLookup() {
        when(authorization.require(staff, 7L, STORE_WRITE))
                .thenThrow(new BusinessException(ErrorCode.ACCESS_DENIED));
        assertThatThrownBy(() -> service.checkReceipt(staff, 7L, List.of(new Line(0, 1, 10))))
                .isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> service.checkSale(staff, 7L, new QuantityCheck(1, 10)))
                .isInstanceOf(BusinessException.class);
        verifyNoInteractions(items, movements);
    }

    private void activeItem(InventoryUnit unit) {
        Item item = mock(Item.class);
        when(item.getBaseUnit()).thenReturn(unit);
        when(items.findByStore_IdAndIdAndDeletedAtIsNull(7L, 1L)).thenReturn(Optional.of(item));
    }

    private List<QuantitySample> samples(long itemId, long quantity) {
        QuantitySample sample = mock(QuantitySample.class);
        when(sample.getItemId()).thenReturn(itemId);
        when(sample.getQuantity()).thenReturn(BigDecimal.valueOf(quantity));
        return Collections.nCopies(5, sample);
    }
}
