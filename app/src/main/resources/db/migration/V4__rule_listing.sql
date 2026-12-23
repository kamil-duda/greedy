-- Rules are listed a page at a time, by coverage or by length, and a page begins after the last rule of the one before.
-- The id tells rules apart that are equal in that; Spark does not write it, so its write stays as it is.
alter table rules add column id bigint generated always as identity;

create index rules_by_coverage on rules (owner_id, run_id, support, id);
create index rules_by_length on rules (owner_id, run_id, length, id);
