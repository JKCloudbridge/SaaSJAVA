/**
 * The Audit plan application's own module (ADR-0330, ADR-0331): the few things only an audit, its processes, its NCRs
 * and its monthly checks do, as write rules of the record store. Generic modules do not know these objects; what any
 * object could use is declared in the object's file instead. It is not the {@code audit} module, which is the audit
 * trail, and its classes are named {@code Plan...} and after the records so that the two are never confused.
 *
 * <p>What it does:
 * <ul>
 *   <li>copies the plant, the department and the people a record takes from the record it belongs to, when it is
 *   saved and when the other record changes;</li>
 *   <li>gives a new process row and a new NCR the people and the day they start with;</li>
 *   <li>decides who may add a process row (someone who may change the audit) and who may create an NCR (an auditor of
 *   the audit);</li>
 *   <li>checks the people of an audit (who must be named, nobody twice in one role, nobody auditing their own
 *   process) and keeps the people of the processes able to read the audit;</li>
 *   <li>schedules and cancels an audit, tells its people and adds the lines of those mails (ADR-0334).</li>
 * </ul>
 *
 * <p>Nothing here writes a record except through the record store's own write pipeline, decides who may see a record,
 * or reads another module's tables. Titles, statements, names and the values of fields never reach a log, an audit
 * record, an event or an error message.
 *
 * <p>This module has no public API: it is a leaf. Allowed outgoing dependencies are declared below and verified by the
 * architecture tests.
 */
@ApplicationModule(
        displayName = "Audit plan",
        allowedDependencies = {
            "sharedkernel",
            "tenant",
            "security",
            "metadata",
            "data"
        })
package app.platform.auditplan;

import org.springframework.modulith.ApplicationModule;
