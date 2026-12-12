-- After every migrate, also when nothing was pending: the runtime roles may log in, with the passwords of this start
-- (placeholders appPassword and sparkPassword, checked by DatabasePasswords before Flyway runs).
alter role greedy_app login password '${appPassword}';
alter role greedy_spark login password '${sparkPassword}';
