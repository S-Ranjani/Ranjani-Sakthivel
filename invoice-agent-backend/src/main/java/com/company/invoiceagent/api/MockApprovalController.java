package com.company.invoiceagent.api;

import org.springframework.context.annotation.Profile;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * Local development stand-in for the external approval API. Accepts and echoes back
 * any decision payload so {@code ApprovalApiClientTool} has a real endpoint to call
 * without a downstream system present. Active only under the {@code dev} profile.
 */
@RestController
@Profile("dev")
@RequestMapping("/mock/approval")
public class MockApprovalController {

    /**
     * Accepts a decision payload and echoes it back with an acceptance flag.
     *
     * @param decision the decision payload; only {@code processId} is read
     * @param idempotencyKey idempotency key supplied by the caller, echoed back unchanged
     */
    @PostMapping
    public ResponseEntity<Map<String, Object>> accept(
            @RequestBody Map<String, Object> decision,
            @RequestHeader("Idempotency-Key") String idempotencyKey) {
        return ResponseEntity.accepted().body(Map.of(
                "accepted", true,
                "processId", String.valueOf(decision.get("processId")),
                "idempotencyKey", idempotencyKey));
    }
}
