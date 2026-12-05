package hms;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class Workspace {
    record Account(String email, String hash, Role role, Long hospitalId, boolean enabled) {}
    record Scope(Account actor, Long hospitalId) {}
    record Action(String id, String label) {}

    private final JdbcTemplate db;
    private final PasswordEncoder passwords;

    Workspace(JdbcTemplate db, PasswordEncoder passwords) {
        this.db = db;
        this.passwords = passwords;
    }

    Account account(String email) {
        return db.query("""
            select email,password_hash,role,hospital_id,enabled from accounts where email = ?
            """, (r, i) -> new Account(r.getString(1), r.getString(2), Role.valueOf(r.getString(3)),
            r.getObject(4, Long.class), r.getBoolean(5)), email).stream().findFirst()
            .orElseThrow(() -> new UsernameNotFoundException("Account unavailable"));
    }

    Scope scope(String email, Long selectedHospital) {
        Account actor = account(email);
        require(actor.enabled());
        if (actor.role() != Role.SUPER_ADMIN) {
            require(selectedHospital == null || selectedHospital.equals(actor.hospitalId()));
            return new Scope(actor, actor.hospitalId());
        }
        if (selectedHospital != null && db.queryForList("select id from hospitals where id=?", selectedHospital).isEmpty()) {
            throw new IllegalArgumentException("Hospital does not exist.");
        }
        return new Scope(actor, selectedHospital);
    }

    List<Module> modules(Scope scope) {
        return Arrays.stream(Module.values()).filter(m -> m.readable(scope.actor().role())).toList();
    }

    List<Map<String, Object>> hospitals(Scope scope) {
        return scope.actor().role() == Role.SUPER_ADMIN
            ? db.queryForList("select id,name from hospitals order by name")
            : db.queryForList("select id,name from hospitals where id=?", scope.hospitalId());
    }

    List<Map<String, Object>> list(Scope scope, Module module, int page) {
        require(module.readable(scope.actor().role()));
        String cols = switch (module) {
            case HOSPITALS -> "id,name,address,phone";
            case ACCOUNTS -> "id,hospital_id,email,full_name,role,enabled";
            case AUDIT -> "id,hospital_id,actor,module,record_id,action,occurred_at";
            default -> "*";
        };
        String order = switch (module) {
            case QUEUE -> "case when status='WAITING' then 0 else 1 end, case when priority='EMERGENCY' then 0 else 1 end, id";
            case APPOINTMENTS -> "starts_at desc,id desc";
            default -> "id desc";
        };
        String sql = "select " + cols + " from " + module.table;
        String paging = " order by " + order + " limit 26 offset ?";
        long offset = Math.max(page, 0) * 25L;
        if (scope.actor().role() != Role.SUPER_ADMIN || (scope.hospitalId() != null && module != Module.HOSPITALS)) {
            String column = module == Module.HOSPITALS ? "id" : "hospital_id";
            return db.queryForList(sql + " where " + column + "=?" + paging, scope.hospitalId(), offset);
        }
        return db.queryForList(sql + paging, offset);
    }

    Map<Module, Long> counts(Scope scope) {
        Map<Module, Long> totals = new LinkedHashMap<>();
        for (Module module : modules(scope)) {
            String sql = "select count(*) from " + module.table;
            Long hospital = scope.hospitalId();
            if (hospital != null && (module != Module.HOSPITALS || scope.actor().role() != Role.SUPER_ADMIN)) {
                String column = module == Module.HOSPITALS ? "id" : "hospital_id";
                totals.put(module, db.queryForObject(sql + " where " + column + "=?", Long.class, hospital));
            } else {
                totals.put(module, db.queryForObject(sql, Long.class));
            }
        }
        return totals;
    }

    List<String> accountRoles(Scope scope) {
        return switch (scope.actor().role()) {
            case SUPER_ADMIN -> List.of("HOSPITAL_ADMIN");
            case HOSPITAL_ADMIN -> List.of("RECEPTION", "DOCTOR", "PHARMACY", "BILLING");
            default -> List.of();
        };
    }

    boolean canCreate(Scope scope, Module module) {
        return module.writable(scope.actor().role()) && (module == Module.HOSPITALS || scope.hospitalId() != null);
    }

    boolean canEdit(Scope scope, Module module) {
        return module.writable(scope.actor().role()) && switch (module) {
            case HOSPITALS, PATIENTS, DOCTORS, MEDICINES -> true;
            default -> false;
        };
    }

    @Transactional
    long save(Scope scope, Module module, Long id, Map<String, String> input) {
        require(id == null ? canCreate(scope, module) : canEdit(scope, module));
        if (id != null && module != Module.HOSPITALS) require(scope.hospitalId() != null);
        Map<String, Object> values = new LinkedHashMap<>();
        for (var field : module.fields) {
            String raw = input.getOrDefault(field.key(), "");
            String value = field.type().equals("password") ? raw : raw.strip();
            if (value.isEmpty() && !field.key().equals("birth_date")) {
                throw new IllegalArgumentException(field.label() + " is required.");
            }
            values.put(field.key(), parse(field, value));
        }
        if (module == Module.ACCOUNTS) {
            Role requested = Role.valueOf((String) values.get("role"));
            require(accountRoles(scope).contains(requested.name()));
            String email = HmsSecurity.normalize((String) values.get("email"));
            HmsSecurity.validateEmail(email);
            values.put("email", email);
            String password = (String) values.remove("password");
            HmsSecurity.validatePassword(password);
            values.put("password_hash", passwords.encode(password));
        }
        List<Object> args = new ArrayList<>(values.values());
        long recordId;
        if (id == null) {
            if (module != Module.HOSPITALS) {
                values.put("hospital_id", scope.hospitalId());
                args.add(scope.hospitalId());
            }
            String placeholders = String.join(",", Collections.nCopies(args.size(), "?"));
            recordId = Objects.requireNonNull(db.queryForObject("insert into " + module.table + " ("
                + String.join(",", values.keySet()) + ") values (" + placeholders + ") returning id",
                Long.class, args.toArray()));
        } else {
            String assignments = String.join(",", values.keySet().stream().map(key -> key + "=?").toList());
            args.add(id);
            String filter = " where id=?";
            if (module != Module.HOSPITALS) {
                filter += " and hospital_id=?";
                args.add(scope.hospitalId());
            }
            if (db.update("update " + module.table + " set " + assignments + filter, args.toArray()) != 1) {
                throw new IllegalArgumentException("Record is no longer available.");
            }
            recordId = id;
        }
        audit(scope, module, recordId, id == null ? "CREATE" : "EDIT");
        return recordId;
    }

    List<Action> actions(Scope scope, Module module, Map<String, Object> row) {
        Role role = scope.actor().role();
        if (module == Module.ACCOUNTS && (accountRoles(scope).contains(row.get("role"))
            || (role == Role.SUPER_ADMIN && !row.get("role").equals("SUPER_ADMIN")))) {
            return Boolean.TRUE.equals(row.get("enabled"))
                ? List.of(new Action("disable", "Disable")) : List.of(new Action("enable", "Enable"));
        }
        String status = Objects.toString(row.get("status"), "");
        return switch (module) {
            case APPOINTMENTS -> status.equals("SCHEDULED")
                ? appointmentActions(role) : List.of();
            case QUEUE -> status.equals("WAITING") && (module.writable(role) || role == Role.DOCTOR)
                ? (role == Role.DOCTOR ? List.of(new Action("serve", "Serve"))
                    : List.of(new Action("serve", "Serve"), new Action("cancel", "Cancel"))) : List.of();
            case BILLS -> status.equals("UNPAID") && module.writable(role)
                ? List.of(new Action("pay", "Mark paid"), new Action("void", "Void")) : List.of();
            default -> List.of();
        };
    }

    private List<Action> appointmentActions(Role role) {
        if (role == Role.DOCTOR) return List.of(new Action("complete", "Complete"));
        if (role == Role.RECEPTION) return List.of(new Action("cancel", "Cancel"));
        if (Module.APPOINTMENTS.writable(role)) {
            return List.of(new Action("complete", "Complete"), new Action("cancel", "Cancel"));
        }
        return List.of();
    }

    @Transactional
    void act(Scope scope, Module module, long id, String action) {
        require(module.readable(scope.actor().role()));
        boolean globalAccount = module == Module.ACCOUNTS && scope.actor().role() == Role.SUPER_ADMIN
            && scope.hospitalId() == null;
        require(globalAccount || scope.hospitalId() != null);
        require(Set.of(Module.ACCOUNTS, Module.APPOINTMENTS, Module.QUEUE, Module.BILLS).contains(module));
        List<Object> args = new ArrayList<>();
        args.add(id);
        String where = " where id=?";
        if (!globalAccount) {
            where += " and hospital_id=?";
            args.add(scope.hospitalId());
        }
        var rows = db.queryForList("select * from " + module.table + where + " for update", args.toArray());
        if (rows.isEmpty()) throw new IllegalArgumentException("Record is no longer available.");
        require(actions(scope, module, rows.getFirst()).stream().anyMatch(a -> a.id().equals(action)));
        String assignment = switch (action) {
            case "disable", "enable" -> "enabled=?";
            default -> "status=?";
        };
        Object value = switch (action) {
            case "disable" -> false;
            case "enable" -> true;
            case "cancel" -> "CANCELLED";
            case "complete" -> "COMPLETED";
            case "serve" -> "SERVED";
            case "pay" -> "PAID";
            case "void" -> "VOID";
            default -> throw new IllegalArgumentException("Unknown action.");
        };
        args.addFirst(value);
        db.update("update " + module.table + " set " + assignment + where, args.toArray());
        Scope actualScope = new Scope(scope.actor(), ((Number) rows.getFirst().get("hospital_id")).longValue());
        audit(actualScope, module, id, action.toUpperCase(Locale.ROOT));
    }


    @Transactional
    void changePassword(String email, String current, String replacement) {
        Account actor = account(email);
        require(actor.enabled());
        if (!passwords.matches(current, actor.hash())) {
            throw new IllegalArgumentException("Current password is incorrect.");
        }
        HmsSecurity.validatePassword(replacement);
        var ids = db.queryForList("""
            update accounts set password_hash=? where email=? and password_hash=? and enabled returning id
            """, Long.class, passwords.encode(replacement), email, actor.hash());
        if (ids.isEmpty()) throw new IllegalArgumentException("The account changed. Sign in and try again.");
        audit(new Scope(actor, actor.hospitalId()), Module.ACCOUNTS, ids.getFirst(), "CHANGE_PASSWORD");
    }
    private void audit(Scope scope, Module module, long id, String action) {
        db.update("insert into audit_log (hospital_id,actor,module,record_id,action) values (?,?,?,?,?)",
            module == Module.HOSPITALS ? Long.valueOf(id) : scope.hospitalId(),
            scope.actor().email(), module.name(), id, action);
    }

    private static Object parse(Module.Field field, String value) {
        if (field.choice() && !field.choices().contains(value)) {
            throw new IllegalArgumentException("Invalid " + field.label() + ".");
        }
        try {
            return switch (field.type()) {
                case "patients", "doctors" -> Long.valueOf(value);
                case "number" -> Integer.valueOf(value);
                case "money" -> new BigDecimal(value).setScale(2);
                case "date" -> value.isEmpty() ? null : LocalDate.parse(value);
                case "datetime-local" -> LocalDateTime.parse(value);
                default -> {
                    int limit = switch (field.key()) {
                        case "phone" -> 40;
                        case "email" -> 254;
                        case "address", "description" -> 200;
                        default -> 160;
                    };
                    if (value.length() > limit) throw new IllegalArgumentException(field.label() + " is too long.");
                    yield value;
                }
            };
        } catch (NumberFormatException | ArithmeticException | java.time.DateTimeException invalid) {
            throw new IllegalArgumentException("Invalid " + field.label() + ".");
        }
    }

    private static void require(boolean allowed) {
        if (!allowed) throw new AccessDeniedException("This action is unavailable for your account or hospital.");
    }
}
