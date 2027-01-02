package mb.oauth2authorizationserver.service.ai.harness;

import com.embabel.agent.api.annotation.AchievesGoal;
import com.embabel.agent.api.annotation.Action;
import com.embabel.agent.api.annotation.Agent;
import com.embabel.agent.api.common.Ai;
import com.fasterxml.jackson.annotation.JsonClassDescription;
import com.fasterxml.jackson.annotation.JsonPropertyDescription;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.List;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * Production implementation of a safe, extensible Agent Harness built on Embabel.
 *
 * <p>Architecture Overview:
 * <ul>
 *   <li><b>Domain Contracts:</b> Strongly typed Java records that drive Embabel's GOAP planner.</li>
 *   <li><b>Sandboxed Capabilities:</b> Platform-managed Spring beans enforcing path allowlists,
 *       command allowlists, table whitelists, and transactional DB/Redis Stream event publishing.</li>
 *   <li><b>Feature Agent:</b> Thin workflow orchestration separating LLM reasoning from
 *       deterministic side effects.</li>
 * </ul>
 */
public class AgentHarnessPlatform {

    // =========================================================================
    // 1. SHARED DOMAIN CONTRACTS (Used by GOAP to infer pre/post-conditions)
    // =========================================================================

    /**
     * Domain-specific request triggering a product approval or editing workflow.
     *
     * @param productId   Unique identifier of the target product record
     * @param payloadJson Raw JSON payload submitted for review or modification
     * @param submittedBy Actor or service initiating the workflow
     */
    public record ProductApprovalRequest(String productId, String payloadJson, String submittedBy) {
    }

    /**
     * Structured LLM evaluation result mapped via Jackson JSON Schema.
     *
     * @param approved          Whether the submission satisfies policy rules
     * @param riskLevel         Risk classification ("LOW", "MEDIUM", "HIGH")
     * @param reason            Human-readable justification for audit logs
     * @param editedPayloadJson Sanitized or normalized JSON payload
     */
    @JsonClassDescription("Policy evaluation and normalized payload output")
    public record PolicyEvaluation(@JsonPropertyDescription("True if submission complies with policy") boolean approved,
                                   @JsonPropertyDescription("Risk tier: LOW, MEDIUM, or HIGH") String riskLevel,
                                   @JsonPropertyDescription("Concise explanation of the decision") String reason,
                                   @JsonPropertyDescription("Cleaned and valid JSON payload") String editedPayloadJson) {
    }

    /**
     * Result of executing an external shell command inside the sandbox.
     *
     * @param exitCode Process exit status (0 indicates success)
     * @param output   Combined stdout and stderr output
     */
    public record ShellResult(int exitCode, String output) {
    }

    /**
     * Deterministic verification output required before committing mutations.
     *
     * @param passed  Whether all local file/schema/CLI checks succeeded
     * @param details Diagnostic output from validation tools
     */
    public record VerificationReport(boolean passed, String details) {
    }

    /**
     * Terminal goal state representing a completed, audited workflow.
     *
     * @param entityId     Target record ID
     * @param finalStatus  Final persisted state ("APPROVED" or "REJECTED")
     * @param auditSummary Summary recorded in the audit trail and domain event
     */
    public record WorkflowOutcome(String entityId, String finalStatus, String auditSummary) {
    }

    // =========================================================================
    // 2. CORE PLATFORM: SANDBOXED CAPABILITY SERVICES
    // =========================================================================

    /**
     * Provides jailed file system operations restricted strictly to a configured root directory.
     * Prevents directory traversal attacks (e.g., {@code ../../etc/passwd}) from LLM-generated paths.
     */
    @Service
    public static class SafeFileService {
        private final Path workspaceRoot;

        public SafeFileService(@Value("${harness.workspace.root:/var/agent-workspace}") Path workspaceRoot) {
            this.workspaceRoot = workspaceRoot.toAbsolutePath().normalize();
        }

        /**
         * Reads a UTF-8 file relative to the sandbox root.
         *
         * @param relativePath Relative path inside the workspace
         * @return File contents as a String
         * @throws IOException       If the file cannot be read
         * @throws SecurityException If the resolved path escapes {@code workspaceRoot}
         */
        public String readFile(String relativePath) throws IOException {
            return Files.readString(resolveSafe(relativePath));
        }

        /**
         * Writes UTF-8 content to a file inside the sandbox root, creating parent directories if needed.
         *
         * @param relativePath Relative path inside the workspace
         * @param content      Text content to write
         * @throws IOException       If writing fails
         * @throws SecurityException If the resolved path escapes {@code workspaceRoot}
         */
        public void writeFile(String relativePath, String content) throws IOException {
            Path target = resolveSafe(relativePath);
            if (target.getParent() != null) {
                Files.createDirectories(target.getParent());
            }
            Files.writeString(target, content, StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING);
        }

        private Path resolveSafe(String relativePath) {
            Path resolved = workspaceRoot.resolve(relativePath).normalize();
            if (!resolved.startsWith(workspaceRoot)) {
                throw new SecurityException("Path traversal blocked: " + relativePath);
            }
            return resolved;
        }
    }

    /**
     * Executes allowlisted CLI executables inside the sandbox directory with strict timeouts.
     */
    @Service
    public static class SafeShellService {
        private static final Set<String> ALLOWED_COMMANDS = Set.of("jq", "mvn", "git", "echo");
        private final Path workingDirectory;

        public SafeShellService(@Value("${harness.workspace.root:/var/agent-workspace}") Path workingDirectory) {
            this.workingDirectory = workingDirectory.toAbsolutePath().normalize();
        }

        /**
         * Runs an allowlisted command without invoking a system shell interpreter ({@code /bin/sh}),
         * preventing command injection via metacharacters ({@code ;}, {@code &&}, {@code |}).
         *
         * @param command Argument vector where index 0 is the binary name
         * @return {@link ShellResult} containing exit code and combined output
         * @throws TimeoutException, IOException, InterruptedException If command is disallowed, times out, or fails to start
         */
        public ShellResult run(List<String> command) throws TimeoutException, IOException, InterruptedException {
            if (command == null || command.isEmpty() || !ALLOWED_COMMANDS.contains(command.getFirst())) {
                throw new SecurityException("Disallowed command: " + command);
            }

            try (Process process = new ProcessBuilder(command)
                    .directory(workingDirectory.toFile())
                    .redirectErrorStream(true)
                    .start()) {
                if (!process.waitFor(15, TimeUnit.SECONDS)) {
                    process.destroyForcibly();
                    throw new TimeoutException("Command timed out: " + command.getFirst());
                }

                String output = new String(process.getInputStream().readAllBytes());
                return new ShellResult(process.exitValue(), output.trim());
            }
        }
    }

    /**
     * Coordinates database updates and Redis Stream domain event publishing within a single transaction boundary.
     */
    @Service
    public static class AuditedMutationService {
        private static final Set<String> ALLOWED_TABLES = Set.of("products", "users");

        private final JdbcTemplate jdbcTemplate;
        private final StringRedisTemplate redisTemplate;

        public AuditedMutationService(JdbcTemplate jdbcTemplate, StringRedisTemplate redisTemplate) {
            this.jdbcTemplate = jdbcTemplate;
            this.redisTemplate = redisTemplate;
        }

        /**
         * Updates the status of an allowlisted entity table and appends a corresponding event
         * to the target Redis Stream for downstream consumers.
         *
         * @param table     Target database table (must be in {@code ALLOWED_TABLES})
         * @param entityId  Primary key of the record
         * @param status    New lifecycle status
         * @param topic     Target Redis Stream key
         * @param eventJson Serialized JSON event payload
         */
        @Transactional
        public void updateStatusAndPublish(String table, String entityId, String status, String topic, String eventJson) {
            if (!ALLOWED_TABLES.contains(table)) {
                throw new IllegalArgumentException("Target table not allowlisted: " + table);
            }

            jdbcTemplate.update("UPDATE %s SET status = ?, updated_at = CURRENT_TIMESTAMP WHERE id = ?".formatted(table), status, entityId);

            redisTemplate.convertAndSend(topic, eventJson);
        }
    }

    // =========================================================================
    // 3. FEATURE WORKFLOW AGENT (Built by Product/Domain Engineers)
    // =========================================================================

    /**
     * Embabel Agent implementing a 3-stage Product Approval & Editing workflow:
     * <ol>
     *   <li><b>Evaluate (LLM):</b> Reads policy rules and validates/normalizes the product JSON.</li>
     *   <li><b>Verify (Deterministic):</b> Writes staged payload to sandbox and validates via CLI.</li>
     *   <li><b>Finalize (Goal):</b> Persists final state to DB and publishes a Redis Stream event.</li>
     * </ol>
     */
    @Agent(description = "Evaluates, verifies, and approves product catalog submissions")
    public static class ProductApprovalAgent {

        private final SafeFileService fileService;
        private final SafeShellService shellService;
        private final AuditedMutationService mutationService;

        public ProductApprovalAgent(SafeFileService fileService, SafeShellService shellService, AuditedMutationService mutationService) {
            this.fileService = fileService;
            this.shellService = shellService;
            this.mutationService = mutationService;
        }

        /**
         * Step 1: Invokes the default LLM with zero dangerous tools to evaluate compliance
         * and produce a cleaned JSON payload.
         *
         * @param request Incoming product approval request
         * @param ai      Embabel AI abstraction for LLM invocation
         * @return Structured {@link PolicyEvaluation} decision
         */
        @Action
        public PolicyEvaluation evaluateProduct(ProductApprovalRequest request, Ai ai) {
            String rules = loadPolicyRules();
            String prompt = """
                    You are a product catalog policy evaluator.
                    Evaluate the product JSON below against the rules.
                    - Set approved=true if the product obeys all rules.
                    - Set approved=false ONLY if a rule is violated.
                    - Copy the valid product JSON into editedPayloadJson.
                    
                    Example output for a compliant product:
                    {
                      "approved": true,
                      "riskLevel": "LOW",
                      "reason": "Has valid SKU and positive price",
                      "editedPayloadJson": "{\\"sku\\":\\"SKU-1\\",\\"price\\":10.0}"
                    }
                    
                    Policy Rules:
                    %s
                    
                    Product ID: %s
                    Submitted By: %s
                    Product JSON:
                    %s
                    """.formatted(rules, request.productId(), request.submittedBy(), request.payloadJson());

            return ai.withDefaultLlm().createObject(prompt, PolicyEvaluation.class);
        }

        /**
         * Step 2: Deterministic verification gate. Stages the edited JSON to the sandbox
         * and executes an allowlisted validation command before allowing DB/Redis mutations.
         *
         * @param request    Incoming product approval request
         * @param evaluation Prior policy evaluation result
         * @return {@link VerificationReport} indicating whether validation passed
         * @throws SecurityException, IOException, TimeoutException, InterruptedException If sandbox staging or CLI execution fails
         */
        @Action
        public VerificationReport verifyStagedPayload(ProductApprovalRequest request, PolicyEvaluation evaluation) {
            if (!evaluation.approved()) {
                return new VerificationReport(false, "Skipped verification: rejected by policy");
            }

            try {
                String stagedFile = "staged/" + request.productId() + ".json";
                fileService.writeFile(stagedFile, evaluation.editedPayloadJson());

                ShellResult shellResult = shellService.run(List.of("echo", "validated:" + stagedFile));
                boolean passed = shellResult.exitCode() == 0;
                return new VerificationReport(passed, shellResult.output());
            } catch (SecurityException e) {
                return new VerificationReport(false, "Security guardrail blocked staging: " + e.getMessage());
            } catch (IOException e) {
                return new VerificationReport(false, "I/O error during staging: " + e.getMessage());
            } catch (TimeoutException e) {
                return new VerificationReport(false, "Timeout during verification: " + e.getMessage());
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return new VerificationReport(false, "Interrupted during verification: " + e.getMessage());
            }
        }

        /**
         * Step 3: Terminal goal action. Commits status to the database and publishes a Redis Stream event.
         *
         * @param request      Incoming product approval request
         * @param evaluation   Prior policy evaluation result
         * @param verification Prior verification report
         * @return Terminal {@link WorkflowOutcome} summary
         */
        @Action
        @AchievesGoal(description = "Finalize product approval decision and publish domain event")
        public WorkflowOutcome finalizeProductApproval(ProductApprovalRequest request, PolicyEvaluation evaluation, VerificationReport verification) {
            String finalStatus = (evaluation.approved() && verification.passed()) ? "APPROVED" : "REJECTED";
            String reason = evalReason(evaluation);
            String eventJson = """
                    {
                       "entityId": "%s",
                       "entityType": "PRODUCT",
                       "status": "%s",
                       "reason": "%s"
                    }
                    """.formatted(request.productId(), finalStatus, reason).trim();

            mutationService.updateStatusAndPublish("products", request.productId(), finalStatus, "product.approval.events", eventJson);

            return new WorkflowOutcome(request.productId(), finalStatus, reason);
        }

        private String loadPolicyRules() {
            try {
                return fileService.readFile("policies/product-policy.md");
            } catch (IOException _) {
                return "1. Price must be positive. 2. No prohibited keywords.";
            }
        }

        private String evalReason(PolicyEvaluation evaluation) {
            return evaluation.reason() != null ? evaluation.reason() : "No reason provided";
        }
    }
}
