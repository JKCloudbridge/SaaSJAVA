package app.platformapi;

/**
 * What can be done with a record.
 *
 * @param read see it
 * @param change change it
 * @param delete move it to the recycle bin and restore it
 * @param removeForGood remove it for good from the recycle bin
 * @param manage give it to another owner and share it
 */
public record AccessRightsView(boolean read, boolean change, boolean delete, boolean removeForGood, boolean manage) {
}
