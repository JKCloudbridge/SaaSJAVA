package app.platform.sharedkernel.solution;

import java.util.List;

/**
 * The objects of the shipped applications that declare no parts (TM1, ADR-0329): no templates, fill-ins or change
 * requests, only objects of their own. The module that loads the shipped solutions implements it from their files; the
 * module that owns reports and dashboards asks it, so neither depends on the other.
 */
public interface ApplicationObjects {

    /**
     * The objects of such an application that the organization of the current tenant context has. Empty for an unknown
     * application, for one the organization lacks, for one that declares parts and for one with no object, all alike.
     */
    List<String> available(String application);
}
