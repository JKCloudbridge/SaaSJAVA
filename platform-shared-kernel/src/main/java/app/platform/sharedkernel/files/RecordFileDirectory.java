package app.platform.sharedkernel.files;

import java.util.Collection;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Which files a record holds (SH5, ADR-0254). The data module implements it; a module that names files of a record in
 * its own documents (the cells of a fill-in) asks it, so that a cell can name only a file of its own header and never a
 * file of another record or one that is gone. A yes or no for each identifier; the one thing about a file that is
 * handed over is its name, for the history of an approval (AP4), and only to a caller who asked for a record the
 * person can read.
 */
public interface RecordFileDirectory {

    /**
     * The identifiers, among those asked about, of files that are on the record now (uploaded and not removed).
     *
     * @param recordId the record
     * @param fileIds the identifiers to ask about
     * @return those that are active files of the record
     */
    Set<UUID> existing(UUID recordId, Collection<UUID> fileIds);

    /**
     * The names of those of the identifiers that are active files of the record. The caller must have decided that the
     * person asking may read the record.
     */
    default Map<UUID, String> names(UUID recordId, Collection<UUID> fileIds) {
        return Map.of();
    }
}
