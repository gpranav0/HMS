package hms;

import java.io.Console;
import java.util.*;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

@Component
class HmsConsole {
    private final Workspace workspace;
    private final PasswordEncoder passwords;

    HmsConsole(Workspace workspace, PasswordEncoder passwords) {
        this.workspace = workspace;
        this.passwords = passwords;
    }

    void run() {
        Console terminal = System.console();
        if (terminal == null) throw new IllegalStateException("An interactive terminal is required.");
        terminal.printf("%nHMS console%n");
        String email = terminal.readLine("Email: ");
        char[] secret = terminal.readPassword("Password: ");
        if (email == null || secret == null) return;
        email = HmsSecurity.normalize(email);
        try {
            var account = workspace.account(email);
            if (!account.enabled() || !passwords.matches(new String(secret), account.hash())) {
                terminal.printf("Invalid credentials.%n");
                return;
            }
        } catch (UsernameNotFoundException unavailable) {
            terminal.printf("Invalid credentials.%n");
            return;
        } finally {
            Arrays.fill(secret, '\0');
        }

        Long hospital = null;
        while (true) {
            try {
                var scope = workspace.scope(email, hospital);
                var modules = workspace.modules(scope);
                terminal.printf("%n%s · %s · %s%n", email, scope.actor().role(),
                    scope.hospitalId() == null ? "All hospitals" : "Hospital #" + scope.hospitalId());
                for (int i = 0; i < modules.size(); i++) terminal.printf("%d. %s%n", i + 1, modules.get(i).label);
                if (scope.actor().role() == Role.SUPER_ADMIN) terminal.printf("H. Select hospital%n");
                String choice = terminal.readLine("Module (0 to exit): ");
                if (choice == null || choice.equals("0")) return;
                if (choice.equalsIgnoreCase("h") && scope.actor().role() == Role.SUPER_ADMIN) {
                    workspace.hospitals(scope).forEach(row -> terminal.printf("%s · %s%n", row.get("id"), row.get("name")));
                    String selected = terminal.readLine("Hospital ID (blank for all): ");
                    if (selected == null) return;
                    hospital = workspace.scope(email, selected.isBlank() ? null : Long.valueOf(selected)).hospitalId();
                } else {
                    int index = Integer.parseInt(choice) - 1;
                    if (index < 0 || index >= modules.size()) throw new IllegalArgumentException("Choose a listed module.");
                    module(terminal, email, hospital, modules.get(index));
                }
            } catch (AccessDeniedException denied) {
                terminal.printf("%s%n", denied.getMessage());
                return;
            } catch (IllegalArgumentException invalid) {
                terminal.printf("%s%n", invalid.getMessage());
            } catch (DataIntegrityViolationException conflict) {
                terminal.printf("Record conflicts with existing data or violates a field requirement.%n");
            }
        }
    }

    private void module(Console terminal, String email, Long hospital, Module module) {
        int page = 0;
        while (true) {
            var scope = workspace.scope(email, hospital);
            var rows = workspace.list(scope, module, page);
            terminal.printf("%n%s · Page %d%n", module.label, page + 1);
            rows.stream().limit(25).forEach(row -> {
                terminal.printf("%s%n", row);
                if (scope.hospitalId() != null || module == Module.ACCOUNTS) {
                    workspace.actions(scope, module, row).forEach(a -> terminal.printf("  %s %s%n", a.id(), row.get("id")));
                }
            });
            if (rows.isEmpty()) terminal.printf("No records.%n");
            boolean create = workspace.canCreate(scope, module);
            boolean edit = workspace.canEdit(scope, module) && (scope.hospitalId() != null || module == Module.HOSPITALS);
            if (create) terminal.printf("new · ");
            if (edit) terminal.printf("edit ID · ");
            if (page > 0) terminal.printf("prev · ");
            if (rows.size() > 25) terminal.printf("next · ");
            String command = terminal.readLine("back: ");
            if (command == null || command.equals("back")) return;
            if (command.equals("prev") && page > 0) {
                page--;
            } else if (command.equals("next") && rows.size() > 25) {
                page++;
            } else if ((create && command.equals("new")) || (edit && command.startsWith("edit "))) {
                Long id = command.equals("new") ? null : Long.valueOf(command.substring(5).strip());
                Map<String, String> values = new LinkedHashMap<>();
                for (var field : module.fields) {
                    String label = field.label() + (field.choice() ? " (" + (field.key().equals("role")
                        ? String.join("/", workspace.accountRoles(scope)) : field.type()) + ")" : "")
                        + (field.reference() ? " ID" : "");
                    if (field.type().equals("password")) {
                        char[] password = terminal.readPassword("%s: ", label);
                        if (password == null) return;
                        values.put(field.key(), new String(password));
                        Arrays.fill(password, '\0');
                    } else {
                        String value = terminal.readLine("%s: ", label);
                        if (value == null) return;
                        values.put(field.key(), value);
                    }
                }
                terminal.printf("Saved record #%d.%n", workspace.save(scope, module, id, values));
            } else {
                String[] parts = command.strip().split("\\s+", 2);
                if (parts.length != 2) throw new IllegalArgumentException("Choose a displayed command.");
                workspace.act(scope, module, Long.parseLong(parts[1]), parts[0]);
                terminal.printf("Changes saved.%n");
            }
        }
    }
}
