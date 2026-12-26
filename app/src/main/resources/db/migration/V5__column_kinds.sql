-- What the values of a file's columns are, found while its rows are read in, for the RSES files made from it: per column
-- how many digits after the point its numbers have, or -1 for text; and a character set that has every letter of the
-- file. Null for files read in before.
alter table datasets
    add column column_digits int[],
    add column charset text check (charset in ('ISO-8859-1', 'ISO-8859-2', 'UTF-8'));
