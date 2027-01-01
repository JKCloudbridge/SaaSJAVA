# Read access that follows the parent (ADR-0330)

Measures the list of NCRs of a person named on 50 of 200,000 audits with 2,000,000 NCRs, without and with the branch
that reads through the audit, and prints both query plans. It makes and replaces the database `scratch_ap1`; run it
only against a local PostgreSQL 18.

```sh
psql -h localhost -U <superuser> -d postgres -f measure-read-through-parent.sql
```

The list "after" must not take more than twice as long as "before".

The statements are written out in the script in the shape `JsonbQuerySql` gives them: when that shape changes, change
the script with it.
