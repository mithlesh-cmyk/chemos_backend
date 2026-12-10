package chemos.chem_os.controller;

import chemos.chem_os.services.PurchasePaymentService;
import chemos.chem_os.services.PurchaseReceiptService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.core.context.SecurityContextHolder;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

class PurchaseReceiptAuthorizationTest {
    @Configuration
    @EnableMethodSecurity
    static class MethodSecurity {}

    private AnnotationConfigApplicationContext context;
    private PurchaseReceiptService service;
    private PurchasePaymentService payments;

    @BeforeEach
    void setUp() {
        service = mock(PurchaseReceiptService.class);
        payments = mock(PurchasePaymentService.class);
        context = new AnnotationConfigApplicationContext();
        context.register(MethodSecurity.class, PurchaseReceiptController.class);
        context.registerBean(PurchaseReceiptService.class, () -> service);
        context.registerBean(PurchasePaymentService.class, () -> payments);
        context.refresh();
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
        context.close();
    }

    @Test
    void viewCannotMutateAndEditCannotView() {
        PurchaseReceiptController controller = context.getBean(PurchaseReceiptController.class);
        authenticate("PURCHASE_VIEW");
        controller.list("po");
        assertThatThrownBy(() -> controller.create("po", null)).isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> controller.update("r", null)).isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> controller.delete("r")).isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> controller.createPayment("po", null)).isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> controller.updatePayment("p", null)).isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> controller.deletePayment("p")).isInstanceOf(AccessDeniedException.class);
        authenticate("PURCHASE_EDIT");
        assertThatThrownBy(() -> controller.list("po")).isInstanceOf(AccessDeniedException.class);
        controller.create("po", null);
        controller.update("r", null);
        controller.delete("r");
        controller.createPayment("po", null);
        controller.updatePayment("p", null);
        controller.deletePayment("p");
        verify(service).list("po");
        verify(service).create("po", null);
        verify(service).update("r", null);
        verify(service).delete("r");
        verify(payments).create("po", null);
        verify(payments).update("p", null);
        verify(payments).delete("p");
    }

    private void authenticate(String authority) {
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                "user", null, AuthorityUtils.createAuthorityList(authority)));
    }
}
