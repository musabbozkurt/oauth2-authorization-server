package mb.oauth2authorizationserver.api.controller;

import lombok.RequiredArgsConstructor;
import mb.oauth2authorizationserver.exception.BaseException;
import mb.oauth2authorizationserver.model.enums.FactorType;
import mb.oauth2authorizationserver.service.mfa.MfaService;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;

import java.util.Arrays;
import java.util.List;

/**
 * Browser side of the MFA flow: one page ({@code mfa/mfa.html}) that shows the step the user is on.
 * login (client, user, password) -> code (pick a factor, send, enter the code, repeat for MFA) -> done (ticket).
 */
@Controller
@RequiredArgsConstructor
@RequestMapping("/mfa")
public class MfaPageController {

    private static final String PAGE = "mfa/mfa";

    private final MfaService mfaService;

    private static List<FactorType> parse(String csv) {
        return Arrays.stream(csv.split(",")).filter(name -> !name.isBlank()).map(FactorType::valueOf).toList();
    }

    @GetMapping
    public String login(@RequestParam(name = "client_id", required = false) String clientId, Model model) {
        model.addAttribute("step", "login");
        model.addAttribute("clientId", clientId);
        return PAGE;
    }

    @PostMapping("/start")
    public String start(@RequestParam String clientId, @RequestParam String username, @RequestParam String password, Model model) {
        try {
            MfaService.Challenge challenge = mfaService.start(clientId, username, password);
            return codeStep(model, challenge.challengeId(), challenge.factors(), null);
        } catch (BaseException e) {
            model.addAttribute("step", "login");
            model.addAttribute("clientId", clientId);
            model.addAttribute("username", username);
            model.addAttribute("error", e.getErrorCode().getCode());
            return PAGE;
        }
    }

    @PostMapping("/send")
    public String send(@RequestParam String challengeId, @RequestParam String factors, @RequestParam FactorType factor, Model model) {
        String error = null;
        try {
            mfaService.send(challengeId, factor);
            model.addAttribute("sent", factor);
        } catch (BaseException e) {
            error = e.getErrorCode().getCode();
        }
        return codeStep(model, challengeId, parse(factors), error);
    }

    @PostMapping("/verify")
    public String verify(@RequestParam String challengeId, @RequestParam String factors, @RequestParam FactorType factor,
                         @RequestParam String code, Model model) {
        try {
            MfaService.Progress progress = mfaService.verify(challengeId, factor, code);
            if (progress.done()) {
                model.addAttribute("step", "done");
                model.addAttribute("ticket", progress.ticket());
                return PAGE;
            }
            return codeStep(model, challengeId, progress.factors(), null);
        } catch (BaseException e) {
            return codeStep(model, challengeId, parse(factors), e.getErrorCode().getCode());
        }
    }

    private String codeStep(Model model, String challengeId, List<FactorType> factors, String error) {
        model.addAttribute("step", "code");
        model.addAttribute("challengeId", challengeId);
        model.addAttribute("factors", factors);
        model.addAttribute("factorsCsv", String.join(",", factors.stream().map(FactorType::name).toList()));
        model.addAttribute("error", error);
        return PAGE;
    }
}
