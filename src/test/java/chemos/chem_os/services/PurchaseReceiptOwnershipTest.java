package chemos.chem_os.services;

import chemos.chem_os.mapper.PurchaseMapper;
import chemos.chem_os.model.Purchase;
import chemos.chem_os.repository.*;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

class PurchaseReceiptOwnershipTest {
    @Test
    void lockedPurchaseStillEnforcesRowScopedOwnership() {
        PurchaseRepository purchases = mock(PurchaseRepository.class);
        CurrentUserService users = mock(CurrentUserService.class);
        PurchaseService service = new PurchaseService(purchases, mock(PhysicalStockRepository.class),
                mock(PurchaseMapper.class), mock(ShipMasterService.class), mock(AuditLogService.class),
                mock(PortTransitDaysRepository.class), mock(StatusRepository.class), users, mock(InventoryService.class));
        when(purchases.lockById("po")).thenReturn(Optional.of("po"));
        when(purchases.findById("po")).thenReturn(Optional.of(Purchase.builder().id("po").createdBy("owner").build()));
        when(users.isRowScoped()).thenReturn(true);
        when(users.getUsername()).thenReturn("other");

        assertThatThrownBy(() -> service.getLockedPurchaseById("po"))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        ex -> assertThat(ex.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN));
    }
}
