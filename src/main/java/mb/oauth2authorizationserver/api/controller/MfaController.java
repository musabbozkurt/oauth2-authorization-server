package mb.oauth2authorizationserver.api.controller;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.RequiredArgsConstructor;
import mb.oauth2authorizationserver.model.enums.FactorType;
import mb.oauth2authorizationserver.service.mfa.MfaService;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * REST side of the MFA flow, for applications that bring their own screens. Start, send and verify are open
 * (they are the login); validating a ticket needs the scope {@code mfa.validate}.
 */
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/mfa")
public class MfaController {

    private final MfaService mfaService;

    @PostMapping("/start")
    public MfaService.Challenge start(@RequestBody @Valid StartRequest request) {
        return mfaService.start(request.clientId(), request.username(), request.password());
    }

    @PostMapping("/send")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void send(@RequestBody @Valid SendRequest request) {
        mfaService.send(request.challengeId(), request.factor());
    }

    @PostMapping("/verify")
    public MfaService.Progress verify(@RequestBody @Valid VerifyRequest request) {
        return mfaService.verify(request.challengeId(), request.factor(), request.code());
    }

    @PostMapping("/ticket/validate")
    public TicketResponse validateTicket(@RequestBody @Valid TicketRequest request) {
        return new TicketResponse(mfaService.validateTicket(request.clientId(), request.ticket()));
    }

    public record StartRequest(@NotBlank String clientId, @NotBlank String username, @NotBlank String password) {
    }

    public record SendRequest(@NotBlank String challengeId, @NotNull FactorType factor) {
    }

    public record VerifyRequest(@NotBlank String challengeId, @NotNull FactorType factor, @NotBlank String code) {
    }

    public record TicketRequest(@NotBlank String clientId, @NotBlank String ticket) {
    }

    public record TicketResponse(String username) {
    }
}
