package mb.oauth2authorizationserver.service.approval.example;

import lombok.extern.slf4j.Slf4j;
import mb.oauth2authorizationserver.model.approval.ApprovedProposal;
import mb.oauth2authorizationserver.model.approval.DeniedProposal;
import mb.oauth2authorizationserver.service.approval.ApprovalFlow;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * Example flow: an agent proposes a payment, a second person approves it, only then the payment is made.
 * Enable with {@code approval.example.enabled=true}. Start it with
 * {@code POST /api/v1/flows/reimbursement} and body {@code {"employee":"alice","amount":120}}.
 */
@Slf4j
@Component
@ConditionalOnProperty(name = "approval.example.enabled", havingValue = "true")
public class ReimbursementFlow implements ApprovalFlow<ReimbursementFlow.Claim, ReimbursementFlow.Payment, String> {

    @Override
    public String type() {
        return "reimbursement";
    }

    @Override
    public Class<Claim> inputType() {
        return Claim.class;
    }

    @Override
    public Class<Payment> proposalType() {
        return Payment.class;
    }

    /**
     * A real flow would call a model here. The example proposes the claimed amount as is.
     */
    @Override
    public Payment propose(Claim claim) {
        return new Payment(claim.employee(), claim.amount());
    }

    @Override
    public String execute(ApprovedProposal<Payment> approved) {
        Payment payment = approved.proposal();
        log.info("Paying {} to {} (approved by {})", payment.amount(), payment.employee(), approved.approvedBy());
        return "paid:" + payment.amount();
    }

    @Override
    public void onDenied(DeniedProposal<Payment> denied) {
        log.info("Payment for {} was denied by {}", denied.proposal().employee(), denied.deniedBy());
    }

    public record Claim(String employee, long amount) {
    }

    public record Payment(String employee, long amount) {
    }
}
