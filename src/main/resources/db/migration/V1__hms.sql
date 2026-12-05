create table hospitals (
    id bigint generated always as identity primary key,
    name varchar(160) not null unique,
    address varchar(200) not null,
    phone varchar(40) not null
);
create table accounts (
    id bigint generated always as identity primary key,
    hospital_id bigint references hospitals,
    username varchar(80) not null unique,
    full_name varchar(160) not null,
    password_hash varchar(255) not null,
    role varchar(30) not null check (role in ('SUPER_ADMIN','HOSPITAL_ADMIN','RECEPTION','DOCTOR','PHARMACY','BILLING')),
    enabled boolean not null default true,
    check ((role = 'SUPER_ADMIN') = (hospital_id is null))
);
create table patients (
    id bigint generated always as identity primary key,
    hospital_id bigint not null references hospitals,
    name varchar(160) not null,
    birth_date date,
    phone varchar(40) not null,
    unique (hospital_id, id)
);
create table doctors (
    id bigint generated always as identity primary key,
    hospital_id bigint not null references hospitals,
    name varchar(160) not null,
    specialty varchar(160) not null,
    phone varchar(40) not null,
    unique (hospital_id, id)
);
create table appointments (
    id bigint generated always as identity primary key,
    hospital_id bigint not null references hospitals,
    patient_id bigint not null,
    doctor_id bigint not null,
    starts_at timestamp not null,
    status varchar(20) not null default 'SCHEDULED' check (status in ('SCHEDULED','COMPLETED','CANCELLED')),
    foreign key (hospital_id, patient_id) references patients (hospital_id,id),
    foreign key (hospital_id, doctor_id) references doctors (hospital_id,id)
);
create unique index appointment_doctor_slot on appointments (hospital_id, doctor_id, starts_at) where status <> 'CANCELLED';
create unique index appointment_patient_slot on appointments (hospital_id, patient_id, starts_at) where status <> 'CANCELLED';
create table waiting_queue (
    id bigint generated always as identity primary key,
    hospital_id bigint not null references hospitals,
    patient_id bigint not null,
    priority varchar(12) not null check (priority in ('NORMAL','EMERGENCY')),
    status varchar(12) not null default 'WAITING' check (status in ('WAITING','SERVED','CANCELLED')),
    foreign key (hospital_id, patient_id) references patients (hospital_id,id)
);
create unique index queue_active_patient on waiting_queue (hospital_id, patient_id) where status = 'WAITING';
create table medicines (
    id bigint generated always as identity primary key,
    hospital_id bigint not null references hospitals,
    name varchar(160) not null,
    stock integer not null check (stock >= 0),
    unit_price numeric(12,2) not null check (unit_price >= 0),
    unique (hospital_id, name)
);
create table bills (
    id bigint generated always as identity primary key,
    hospital_id bigint not null references hospitals,
    patient_id bigint not null,
    description varchar(200) not null,
    amount numeric(12,2) not null check (amount > 0),
    status varchar(12) not null default 'UNPAID' check (status in ('UNPAID','PAID','VOID')),
    foreign key (hospital_id, patient_id) references patients (hospital_id,id)
);
create table audit_log (
    id bigint generated always as identity primary key,
    hospital_id bigint references hospitals,
    actor varchar(80) not null,
    module varchar(30) not null,
    record_id bigint not null,
    action varchar(30) not null,
    occurred_at timestamptz not null default current_timestamp
);
create index accounts_hospital on accounts (hospital_id,id);
create index appointments_hospital on appointments (hospital_id,id);
create index waiting_queue_hospital on waiting_queue (hospital_id,id);
create index bills_hospital on bills (hospital_id,id);
create index audit_log_hospital on audit_log (hospital_id,id);
