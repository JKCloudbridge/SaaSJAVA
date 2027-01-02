# 0335. An approval step opens named fields, and adding files, to its approver (AP4, slices A and B)

- Status: accepted (built with the recommended answers to the three open questions; the owner can still change them)
- Extends: [0145](0145-the-approval-model-processes-versions-instances-and-states.md),
  [0148](0148-record-locking-while-an-approval-is-pending.md), [0193](0193-attachments-the-report-and-the-archive-of-a-fill-in.md)

## Context

A record is fully locked while an approval waits (ADR-0148), so an approver could only approve or reject. Some approvers
have to write something into the record first (a verification, an outcome) and sometimes add a file.

## Decision

1. A step of a process has a list of **open fields**, each with "required to approve", and a switch **"may add files"**.
   Both are empty and off for every process that exists, so nothing changes until an administrator sets them. They are
   part of the step, so they travel with the process version and a running request keeps the ones it started with.
2. **Who:** a person who holds an open task on the active step of the pending request (the delegate holds their own
   task), who is active and licensed. When the step or the task ends, the right ends.
3. **It is an exception to the lock, never to a right.** The person still needs to read the record, to have the object
   permission to change records of it, and to have the field writable by their access policies. Record-level *edit*
   access (sharing, policies) is **not** asked for the open fields or the added file: the task of the step is enough,
   as for the reviewer cells of a fill-in (question 1, answered with the recommendation).
4. **One question in the one place.** `RecordLockGuard` asks it (`admitsApprover`, `admitsFileAdd`). Only the change
   made from a screen (`Records.updateFromScreen`: the record endpoint and the approval decision) and the file upload
   ask. Bulk change, import, the public API, connected applications and workflows keep calling what they called and
   get no exception. A source-scanning test holds this. A script of a custom page gets none either, although it may
   change records as its viewer: filling in during an approval is the person's own act, like submitting.
5. **All or nothing.** A change that names one field that is not open is refused whole and names the field. A person
   with the override permission keeps the override path.
6. **Fields that can be opened:** fields of the object a person may write, except the master-detail link, and except
   every field the process itself reads (its entry criteria, including what a formula in them reads, and the user field
   an approver rule names). Otherwise an approver could change who approves next. Refused at publication.
7. **Save and decide.** Approve and Reject may carry the changes of the record; the save and the decision are one
   transaction. Required open fields are asked for on Approve only.
8. **Files:** adding only. Removing stays with the override permission, also for the approver's own file (question 2:
   no). An upload that finishes after the step ended is thrown away. For fill-ins the same switch answers the fill-in's
   file rule (question 3: yes, it is small).
9. **History and audit.** The request's history says who filled in which fields and who added a file, and when; the
   file name is shown only to people who may read the record. The audit log has identifiers and counts. Migration V122
   adds `field_names` and `file_id` to `approval_history` (expand only).

## Consequences

- A release of the application that does not know the setting ignores the new keys in the stored steps, so it locks
  **more**, never less. Rolling back a metadata release restores the earlier step definition for new requests; requests
  already running keep the version they started with.
- The generic record page is where an approver fills in fields. A page of a module that draws its own header (the
  fill-in page) offers the file, not the fields.
- The fields a module reads through its own approval hooks or publication reviewers are not known to the metadata and
  are not excluded; those objects' fields of that kind are written only by the platform today.
