package app.platform.sharedkernel.solution;

import java.util.List;

/**
 * Which objects the shipped applications of an organization work with (AP4, ADR-0336). The module that loads the
 * shipped solutions implements it from their files; a setup screen that groups definitions by application asks it, so
 * neither depends on the other.
 */
public interface ShippedObjectApplications {

    /** The applications the organization of the current tenant context has, in the order they stand in the grid. */
    List<ObjectApplication> available();

    /**
     * One application.
     *
     * @param key its permanent name, the value a record's {@code application} field holds where it has one
     * @param label what people read
     * @param objects the objects it works with: its own, the ones that play a part in it and the ones its entries open
     * @param narrowed whether it shows only the records whose {@code application} field names it
     */
    record ObjectApplication(String key, String label, List<String> objects, boolean narrowed) {

        /** Copies the list. */
        public ObjectApplication {
            objects = List.copyOf(objects);
        }

        /** Prints the key only. */
        @Override
        public String toString() {
            return "ObjectApplication[" + key + "]";
        }
    }
}
