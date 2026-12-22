-- Rules are read by run, one decision attribute after the other (RuleRepository); PostgreSQL sorts each attribute's
-- rules by the rest of the order. The texts stay out of the index: an entry holds at most 2,704 bytes, and a rule with
-- longer values could not be stored.
create index rules_order on rules (owner_id, run_id, decision_attr);
drop index rules_owner_run;
