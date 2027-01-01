-- Shares a rule keeps (AP1, ADR-0330): the platform takes back only the shares it made itself, so each says how it was
-- made. A share made or changed by hand is false. Expand only: every existing share was made by hand or by an act that
-- never takes it back, and an earlier release neither reads nor writes the column.
alter table record_share add column made_by_rule boolean not null default false;
