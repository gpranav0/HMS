package hms;

import java.util.Arrays;
import java.util.List;
import java.util.Set;

enum Role { SUPER_ADMIN, HOSPITAL_ADMIN, RECEPTION, DOCTOR, PHARMACY, BILLING }

enum Module {
    HOSPITALS("Hospitals", "hospitals", "", "name|Name,address|Address,phone|Phone"),
    ACCOUNTS("Staff accounts", "accounts", "", "email|Email|email,full_name|Full name,password|Initial password|password,role|Role|HOSPITAL_ADMIN/RECEPTION/DOCTOR/PHARMACY/BILLING"),
    PATIENTS("Patients", "patients", "RECEPTION DOCTOR BILLING", "name|Name,birth_date|Birth date|date,phone|Phone"),
    DOCTORS("Doctors", "doctors", "RECEPTION DOCTOR", "name|Name,specialty|Specialty,phone|Phone"),
    APPOINTMENTS("Appointments", "appointments", "RECEPTION DOCTOR", "patient_id|Patient|patients,doctor_id|Doctor|doctors,starts_at|Starts at (hospital local time)|datetime-local"),
    QUEUE("Waiting queue", "waiting_queue", "RECEPTION DOCTOR", "patient_id|Patient|patients,priority|Priority|NORMAL/EMERGENCY"),
    MEDICINES("Pharmacy", "medicines", "PHARMACY", "name|Name,stock|Stock|number,unit_price|Unit price|money"),
    BILLS("Billing", "bills", "BILLING", "patient_id|Patient|patients,description|Description,amount|Amount|money"),
    AUDIT("Audit log", "audit_log", "", "");

    record Field(String key, String label, String type) {
        public boolean choice() { return type.contains("/"); }
        public List<String> choices() { return List.of(type.split("/")); }
        public boolean reference() { return type.equals("patients") || type.equals("doctors"); }
        public String htmlType() { return type.equals("money") ? "number" : type; }
    }

    public final String label;
    final String table;
    final Set<String> readers;
    public final List<Field> fields;

    Module(String label, String table, String readers, String fields) {
        this.label = label;
        this.table = table;
        this.readers = Set.of(readers.split(" "));
        this.fields = fields.isEmpty() ? List.of() : Arrays.stream(fields.split(",")).map(field -> {
            String[] parts = field.split("\\|");
            return new Field(parts[0], parts[1], parts.length == 3 ? parts[2] : "text");
        }).toList();
    }

    boolean readable(Role role) {
        return role == Role.SUPER_ADMIN || role == Role.HOSPITAL_ADMIN || readers.contains(role.name());
    }

    boolean writable(Role role) {
        if (this == AUDIT) return false;
        if (this == HOSPITALS) return role == Role.SUPER_ADMIN;
        if (this == ACCOUNTS) return role == Role.SUPER_ADMIN || role == Role.HOSPITAL_ADMIN;
        return role == Role.SUPER_ADMIN || role == Role.HOSPITAL_ADMIN || switch (this) {
            case PATIENTS, APPOINTMENTS, QUEUE -> role == Role.RECEPTION;
            case MEDICINES -> role == Role.PHARMACY;
            case BILLS -> role == Role.BILLING;
            default -> false;
        };
    }
}
