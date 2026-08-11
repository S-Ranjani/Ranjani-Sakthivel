package com.company.invoiceagent.api;

import com.company.invoiceagent.config.SecurityConfig;
import com.company.invoiceagent.config.SecurityProperties;
import com.company.invoiceagent.model.AgentDecision;
import com.company.invoiceagent.persistence.ProcessState;
import com.company.invoiceagent.service.InvoiceOrchestrator;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * @WebMvcTest loads only the web layer (controller + our real SecurityConfig), with
 * InvoiceOrchestrator mocked out - this proves the HTTP contract and role gating,
 * not the business logic underneath (that's InvoiceOrchestratorTest's job).
 */
@WebMvcTest(InvoiceController.class)
@Import(SecurityConfig.class)
@EnableConfigurationProperties(SecurityProperties.class)
@TestPropertySource(properties = {
        "invoice.security.users[0].username=uploader",
        "invoice.security.users[0].password=uploader123",
        "invoice.security.users[0].role=UPLOADER",
        "invoice.security.users[1].username=approver",
        "invoice.security.users[1].password=approver123",
        "invoice.security.users[1].role=APPROVER"
})
class InvoiceControllerTest {
    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private InvoiceOrchestrator orchestrator;

    @Test
    void unauthenticatedRequestIsRejected() throws Exception {
        mockMvc.perform(get("/api/invoices/reviews/pending"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @WithMockUser(roles = "APPROVER")
    void approverCanListPendingReviews() throws Exception {
        when(orchestrator.pending()).thenReturn(List.of());

        mockMvc.perform(get("/api/invoices/reviews/pending"))
                .andExpect(status().isOk());
    }

    @Test
    @WithMockUser(roles = "UPLOADER")
    void uploaderCannotListPendingReviews() throws Exception {
        mockMvc.perform(get("/api/invoices/reviews/pending"))
                .andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(roles = "UPLOADER")
    void uploaderCanSubmitAnInvoiceForProcessing() throws Exception {
        UUID id = UUID.randomUUID();
        when(orchestrator.process(any())).thenReturn(new ProcessResult(dummyResponse(id), false));

        mockMvc.perform(post("/api/invoices/process/raw")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("Idempotency-Key", "inv-1")
                        .content("{}"))
                .andExpect(status().isAccepted());
    }

    @Test
    @WithMockUser(roles = "APPROVER")
    void approverCanAlsoSubmitAnInvoiceForProcessing() throws Exception {
        UUID id = UUID.randomUUID();
        when(orchestrator.process(any())).thenReturn(new ProcessResult(dummyResponse(id), false));

        mockMvc.perform(post("/api/invoices/process/raw")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("Idempotency-Key", "inv-2")
                        .content("{}"))
                .andExpect(status().isAccepted());
    }

    @Test
    @WithMockUser(roles = "UPLOADER")
    void fileEndpointReturnsStoredBytesWithCorrectContentType() throws Exception {
        when(orchestrator.file(any())).thenReturn(
                new InvoiceOrchestrator.StoredFile(new byte[] {1, 2, 3}, "image/png"));

        mockMvc.perform(get("/api/invoices/{id}/file", UUID.randomUUID()))
                .andExpect(status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers
                        .content().contentType(MediaType.IMAGE_PNG));
    }

    private InvoiceResponse dummyResponse(UUID id) {
        return new InvoiceResponse(
                id,                                          // id
                ProcessState.PROCESSING,                      // state
                AgentDecision.Outcome.PENDING_HUMAN_REVIEW,   // outcome
                null,                                          // invoiceNumber
                null,                                          // vendor
                null,                                          // amount
                null,                                          // invoiceDate
                null,                                          // category
                null,                                          // invoice
                null,                                          // parser
                null,                                          // extractionConfidence
                null,                                          // missingFields
                null,                                          // fieldConfidences
                null,                                          // categoryConfidence
                null,                                          // categoryAnomalous
                null,                                          // categoryBasis
                null,                                          // allowedCategories
                null,                                          // violations
                false,                                         // humanReview
                null,                                          // reviewedBy
                null,                                          // reviewReason
                null,                                          // summary
                null,                                          // processingFailure
                null,                                          // deliveryStatus
                0,                                             // deliveryAttempts
                null,                                          // deliveryError
                null,                                          // deliveryAttemptedAt
                null,                                          // createdAt
                null,                                          // updatedAt
                null,                                          // decidedAt
                null);                                         // deliveredAt
    }
}
