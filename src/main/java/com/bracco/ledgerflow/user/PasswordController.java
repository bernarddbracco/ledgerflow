package com.bracco.ledgerflow.user;

import com.bracco.ledgerflow.user.dto.ChangePasswordRequest;
import com.bracco.ledgerflow.user.dto.ForgotPasswordRequest;
import com.bracco.ledgerflow.user.dto.ResetPasswordRequest;
import jakarta.validation.Valid;
import java.util.Map;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/auth/password")
public class PasswordController {
    private final PasswordManagementService service;

    public PasswordController(PasswordManagementService service) { this.service = service; }

    @PostMapping("/forgot")
    public ResponseEntity<Map<String, String>> forgot(@Valid @RequestBody ForgotPasswordRequest request) {
        service.requestReset(request.email());
        return ResponseEntity.ok(Map.of("message",
                "If a verified account exists for this email, a password reset link has been sent."));
    }

    @PostMapping("/reset")
    public ResponseEntity<Map<String, String>> reset(@Valid @RequestBody ResetPasswordRequest request) {
        service.resetPassword(request.token(), request.newPassword());
        return ResponseEntity.ok(Map.of("message", "Password successfully reset. You can now sign in."));
    }

    @PostMapping("/change")
    public ResponseEntity<Map<String, String>> change(
            @AuthenticationPrincipal Object principal,
            @Valid @RequestBody ChangePasswordRequest request) {
        if (!(principal instanceof LedgerFlowUserDetails userDetails)) {
            throw new InvalidCredentialsException("This account does not have a local password");
        }
        service.changePassword(userDetails.getUserId(), request.currentPassword(), request.newPassword());
        return ResponseEntity.ok(Map.of("message", "Password successfully changed."));
    }
}
