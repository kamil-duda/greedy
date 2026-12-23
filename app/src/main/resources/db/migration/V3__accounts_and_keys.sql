-- Accounts that can be signed in to, and keys for the addresses of files and results.

-- credentials_version goes up whenever a user's open sessions must end: a new password, or the account disabled.
-- deleting: the user is gone for everyone but the background job that removes their data, and then this row.
alter table users
    add column credentials_version int     not null default 0,
    add column deleting            boolean not null default false,
    add constraint users_username_format check (username ~ '^[a-z0-9._-]{1,64}$');

-- Ids are numbered for all users together, so an id in an address would tell how much others do
alter table datasets add column key uuid not null default gen_random_uuid();
alter table datasets add constraint datasets_key unique (key);
alter table runs add column key uuid not null default gen_random_uuid();
alter table runs add constraint runs_key unique (key);

create index runs_dataset on runs (dataset_id);
create index runs_owner_status on runs (owner_id, status);
