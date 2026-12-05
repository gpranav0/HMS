package hms;

import java.security.Principal;
import java.util.*;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
class WebUi {
    private final Workspace workspace;

    WebUi(Workspace workspace) {
        this.workspace = workspace;
    }

    @GetMapping("/login")
    String login() {
        return "login";
    }


    @GetMapping("/password")
    String password(Principal principal, Model model) {
        layout(principal, null, model);
        return "password";
    }

    @PostMapping("/password")
    String password(Principal principal, @RequestParam String current, @RequestParam String replacement,
                    RedirectAttributes redirect) {
        try {
            workspace.changePassword(principal.getName(), current, replacement);
            redirect.addFlashAttribute("notice", "Password updated.");
        } catch (IllegalArgumentException invalid) {
            redirect.addFlashAttribute("error", invalid.getMessage());
        }
        return "redirect:/password";
    }
    @GetMapping("/")
    String dashboard(Principal principal, @RequestParam(required = false) Long hospital, Model model) {
        var scope = layout(principal, hospital, model);
        model.addAttribute("totals", workspace.counts(scope));
        return "dashboard";
    }

    @GetMapping("/manage/{module}")
    String records(Principal principal, @PathVariable Module module, @RequestParam(required = false) Long hospital,
                   @RequestParam(defaultValue = "0") int page, Model model) {
        var scope = layout(principal, hospital, model);
        var rows = workspace.list(scope, module, page);
        var visible = rows.stream().limit(25).map(row -> {
            boolean canEdit = workspace.canEdit(scope, module) && (hospital != null
                || scope.hospitalId() != null || module == Module.HOSPITALS);
            var actions = scope.hospitalId() != null || module == Module.ACCOUNTS
                ? workspace.actions(scope, module, row) : List.of();
            return new RecordView(row, canEdit, actions);
        }).toList();
        model.addAttribute("module", module);
        model.addAttribute("accountRoles", workspace.accountRoles(scope));
        model.addAttribute("rows", visible);
        model.addAttribute("page", Math.max(0, page));
        model.addAttribute("hasNext", rows.size() > 25);
        model.addAttribute("canCreate", workspace.canCreate(scope, module));
        return "records";
    }

    @PostMapping("/manage/{module}/save")
    String save(Principal principal, @PathVariable Module module, @RequestParam(required = false) Long hospital,
                @RequestParam(required = false) Long id, @RequestParam Map<String, String> values,
                RedirectAttributes redirect) {
        return mutation(module, hospital, redirect,
            () -> workspace.save(workspace.scope(principal.getName(), hospital), module, id, values));
    }

    @PostMapping("/manage/{module}/{id}/{action}")
    String action(Principal principal, @PathVariable Module module, @PathVariable long id, @PathVariable String action,
                  @RequestParam(required = false) Long hospital, RedirectAttributes redirect) {
        return mutation(module, hospital, redirect,
            () -> workspace.act(workspace.scope(principal.getName(), hospital), module, id, action));
    }

    private String mutation(Module module, Long hospital, RedirectAttributes redirect, Runnable change) {
        try {
            change.run();
            redirect.addFlashAttribute("notice", "Changes saved.");
        } catch (IllegalArgumentException invalid) {
            redirect.addFlashAttribute("error", invalid.getMessage());
        } catch (DataIntegrityViolationException conflict) {
            redirect.addFlashAttribute("error", "The record conflicts with existing data or violates a field requirement. Check IDs, slots and amounts.");
        }
        if (hospital != null) redirect.addAttribute("hospital", hospital);
        return "redirect:/manage/" + module.name();
    }

    private Workspace.Scope layout(Principal principal, Long hospital, Model model) {
        var scope = workspace.scope(principal.getName(), hospital);
        model.addAttribute("email", scope.actor().email());
        model.addAttribute("role", scope.actor().role().name().replace('_', ' '));
        model.addAttribute("global", scope.actor().role() == Role.SUPER_ADMIN);
        model.addAttribute("hospital", scope.hospitalId());
        model.addAttribute("hospitals", workspace.hospitals(scope));
        model.addAttribute("modules", workspace.modules(scope));
        return scope;
    }

    @ExceptionHandler(IllegalArgumentException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    String invalid(IllegalArgumentException exception, Model model) {
        model.addAttribute("message", exception.getMessage());
        return "bad-request";
    }

    record RecordView(Map<String, Object> values, boolean editable, List<?> actions) {}
}
