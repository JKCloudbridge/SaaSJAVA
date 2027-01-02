package app.platform.data;

/**
 * Work a module does on its records by the clock, such as making the records that fall due (AP6, ADR-0338). It has no
 * timer of its own: the clean-up that already visits every organization calls it, inside the organization's own tenant
 * context and outside a transaction. It must be safe to run twice, on two instances at once, and after a long stop.
 */
public interface RecordUpkeep {

    /** Does what is due for the organization of the thread's tenant context. */
    void run();
}
