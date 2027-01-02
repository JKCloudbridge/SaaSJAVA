package app.platformapi;

import jakarta.validation.constraints.NotNull;
import java.util.List;

/**
 * The approval processes of the organization by application, as the setup page lists them (AP4, ADR-0336). The
 * application of a process is worked out, never typed. The labels are text, so the records never print them.
 *
 * @param sections one for each application that has a process, in the order of the tiles, then the processes that
 *        serve several applications and those of none
 */
public record ApprovalOverviewView(@NotNull List<ApprovalSectionView> sections) {

    /** Copies the list. */
    public ApprovalOverviewView {
        sections = List.copyOf(sections);
    }

    /**
     * The processes of one application.
     *
     * @param key the application; {@code several} for processes that serve several, {@code other} for those of none
     * @param label what people read
     * @param starts what a new process of the application can start with; empty for {@code several} and {@code other}
     * @param processes the processes
     */
    public record ApprovalSectionView(@NotNull String key, @NotNull String label,
            @NotNull List<ApprovalStartView> starts, @NotNull List<ApprovalListedView> processes) {

        /** Copies the lists. */
        public ApprovalSectionView {
            starts = List.copyOf(starts);
            processes = List.copyOf(processes);
        }
    }

    /**
     * An object a new process of an application can be made on.
     *
     * @param objectApiName the object
     * @param label its label
     * @param criteria the entry criteria the new process starts with, for an object several applications share, or null
     */
    public record ApprovalStartView(@NotNull String objectApiName, @NotNull String label, String criteria) {
    }

    /**
     * One process in a section.
     *
     * @param objectApiName its object
     * @param objectLabel the object's label
     * @param apiName the process
     * @param label its label
     * @param active whether new requests may start under it
     * @param criteria its entry criteria, or null for any record
     * @param overlaps the other active processes of the object that can, or may, fit the same record; empty does not
     *        promise that there is none
     */
    public record ApprovalListedView(@NotNull String objectApiName, @NotNull String objectLabel,
            @NotNull String apiName, @NotNull String label, @NotNull Boolean active, String criteria,
            @NotNull List<ApprovalOverlapView> overlaps) {

        /** Copies the list. */
        public ApprovalListedView {
            overlaps = List.copyOf(overlaps);
        }
    }

    /**
     * Another process that fits the same record.
     *
     * @param label its label
     * @param certain true when both can fit the same record; false when it cannot be told
     */
    public record ApprovalOverlapView(@NotNull String label, @NotNull Boolean certain) {
    }
}
