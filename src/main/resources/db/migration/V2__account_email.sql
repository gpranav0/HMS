alter table accounts rename column username to email;
alter table accounts alter column email type varchar(254);
alter table audit_log alter column actor type varchar(254);

alter table accounts drop constraint accounts_username_key;

update accounts
set email = case
    when role = 'SUPER_ADMIN' and email = 'superadmin' then 'superadmin@hms.local'
    when email ~ '^[a-z0-9.!#$%&''*+/=?^_`{|}~-]+@[a-z0-9-]+(\.[a-z0-9-]+)+$'
        and email not like '%@hms.local' then email
    else 'account-' || id || '@hms.local'
end;

alter table accounts add constraint accounts_email_key unique (email);

alter table accounts add constraint accounts_normalized_email
    check (email = lower(email) and position('@' in email) > 1);
