package app.platform.sharedkernel.solution;

import java.util.List;

/**
 * The dashboards the shipped solutions bring (R4, ADR-0318), given to the module that owns reports and dashboards
 * through the shared kernel, so neither depends on the other (the same inversion as {@link ObjectRoleDeclarations}
 * and {@link NumberSeriesDeclarations}). A shipped dashboard is computed for each request from these files and is
 * written to no table of the organization (as a shipped application is, ADR-0175); whether an organization has it is
 * asked when asked, from the plan feature of the solution, and never stored.
 */
public interface ShippedDashboardDeclarations {

    /**
     * Every dashboard file of every solution. Fixed while the application runs; says nothing about any organization.
     * Used to check the files once, when the application starts.
     */
    List<ShippedDashboardFile> declared();

    /**
     * The dashboards of an application that the organization of the current tenant context has: the file is declared
     * and the plan feature of its solution is on. Empty for an unknown application, for one the organization lacks and
     * for the platform address, all alike, so a caller cannot tell them apart.
     */
    List<ShippedDashboardFile> available(String application);
}
