# 0336. Approval processes are listed by application, with a warning about overlap (AP4, slice C)

- Status: accepted and built (2027-01-02)
- Extends: [0145](0145-the-approval-model-processes-versions-instances-and-states.md),
  [0259](0259-documents-are-made-in-document-management-and-routed-to-applications-by-their-number.md)

## Context

Every application brings approval processes and the setup page showed them in one list, where a wrong one is easily
opened. Two processes that fit one record are only found out when somebody submits it.

## Decision

1. **The application of a process is worked out, never typed or stored.** An object of one application: that one. A
   shared object: the one its entry criteria name with `application = '...'`. `ISBLANK(application)` means a record that
   was routed nowhere, which the first application that is not narrowed by number shows. Otherwise "Several
   applications". An object of no application: "Other".
2. The applications are the organization's own (their navigation entries name objects) and the shipped ones it has
   (`ShippedObjectApplications`, shared kernel, implemented from the solution files). The generic modules name none.
3. **One read endpoint** gives the sections in the order of the tiles, the warnings, and what a new process of a
   section can start with. The setup page adds the sections below the object chooser; the lists by object stay.
4. **Overlap** compares the simple parts of the criteria: a field equal or not equal to a text, empty or not, and no
   criteria. A pair those parts exclude gets no warning. A pair of only such parts that they do not exclude "can both
   fit". Anything else "cannot tell". Nothing ever says that there is no overlap.
5. **How a process is chosen at submit does not change.** The warning blocks nothing.

## Consequences

- The sentence of the warning says that a submission would be refused *unless a process is chosen*: the record page
  lets the person choose when several fit, so "would be refused" alone would not be true.
- A process on the template or change request object without criteria on `application` serves every application and
  stands under "Several applications".
- A new application needs nothing: its file already says which objects it works with.
