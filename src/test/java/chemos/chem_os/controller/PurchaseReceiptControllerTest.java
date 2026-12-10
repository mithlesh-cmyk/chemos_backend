package chemos.chem_os.controller;

import chemos.chem_os.exception.GlobalExceptionHandler;
import chemos.chem_os.services.PurchasePaymentService;
import chemos.chem_os.services.PurchaseReceiptService;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.server.ResponseStatusException;

import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class PurchaseReceiptControllerTest {
    @Test
    void invalidRequestListsFieldsAndDuplicateReturnsConflictMessage() throws Exception {
        PurchaseReceiptService service = mock(PurchaseReceiptService.class);
        PurchasePaymentService payments = mock(PurchasePaymentService.class);
        var mvc = MockMvcBuilders.standaloneSetup(new PurchaseReceiptController(service, payments))
                .setControllerAdvice(new GlobalExceptionHandler()).build();

        mvc.perform(post("/api/v1/purchase/po/receipts")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"quantity":0,"receiptNo":"","amountInr":-1}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message", containsString("quantity")))
                .andExpect(jsonPath("$.message", containsString("receiptNo")))
                .andExpect(jsonPath("$.message", containsString("amountInr")));
        verifyNoInteractions(service);

        mvc.perform(post("/api/v1/purchase/po/payments")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"amountInr":0,"allocations":[{"receiptId":"","amountInr":-1}]}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message", containsString("paymentDate")))
                .andExpect(jsonPath("$.message", containsString("amountInr must be greater than zero")))
                .andExpect(jsonPath("$.message", containsString("allocation receiptId")))
                .andExpect(jsonPath("$.message", containsString("allocation amountInr")));
        mvc.perform(post("/api/v1/purchase/po/payments")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"paymentDate":"2026-12-15","amountInr":5,"allocations":[]}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message", containsString("allocations are required")));
        verifyNoInteractions(payments);

        when(service.create(eq("po"), any())).thenThrow(new ResponseStatusException(
                HttpStatus.CONFLICT, "Receipt number already exists for this purchase: BL-1"));
        mvc.perform(post("/api/v1/purchase/po/receipts")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"quantity":1,"receiptNo":"BL-1","payDueDate":"2026-12-20",
                                 "paymentDate":"2026-12-15","amountInr":20}
                                """))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message", containsString("Receipt number already exists")));
    }
}
