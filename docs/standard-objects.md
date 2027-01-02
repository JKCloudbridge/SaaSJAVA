# Standard objects and fields

This file is generated from the definition files in `platform-app/src/main/resources/metadata/standard`. Do not edit it by hand: change the files and refresh it as described in [metadata-guide.md](metadata-guide.md). A test fails when the two differ.

Every object also has the system fields listed first. Organizations add their own fields to an object where *Own fields* says yes; their names always end in `__c`.

## System fields (every object)

| API name | Label | Type | Required | Unique | Details |
|----------|-------|------|----------|--------|---------|
| `id` | Record ID | TEXT |  | yes | up to 36 characters |
| `sequence` | Sequence | AUTO_NUMBER |  | yes | `` + number, 1 digits, from 1 |
| `description` | Description | LONG_TEXT |  |  | up to 32000 characters |
| `ownerId` | Owner | LOOKUP | yes |  | points to `User` |
| `createdAt` | Created at | DATETIME |  |  |  |
| `createdById` | Created by | LOOKUP |  |  | points to `User` |
| `updatedAt` | Last changed at | DATETIME |  |  |  |
| `updatedById` | Last changed by | LOOKUP |  |  | points to `User` |

## AccessPolicy

A named set of abilities and permissions on data that can be given to members and to groups, on top of their profile.

- Label: Access policy / Access policies
- Records managed by: security
- Own fields: yes

| API name | Label | Type | Required | Unique | Details |
|----------|-------|------|----------|--------|---------|
| `name` | Access policy name | TEXT | yes | yes | up to 80 characters |
| `isCustom` | Custom | BOOLEAN |  |  | default `true` |
| `licenceTypeId` | Required licence type | LOOKUP |  |  | points to `LicenceType` |

## AccessPolicyAssignment

One access policy held by one user.

- Label: Access policy assignment / Access policy assignments
- Records managed by: security
- Own fields: no

| API name | Label | Type | Required | Unique | Details |
|----------|-------|------|----------|--------|---------|
| `assigneeId` | User | MASTER_DETAIL | yes |  | points to `User` |
| `accessPolicyId` | Access policy | MASTER_DETAIL | yes |  | points to `AccessPolicy` |

## Account

A company or organization that the business sells to, buys from or works with.

- Label: Account / Accounts
- Records managed by: the organization (ordinary data)
- Own fields: yes

| API name | Label | Type | Required | Unique | Details |
|----------|-------|------|----------|--------|---------|
| `name` | Account name | TEXT | yes |  | up to 255 characters |
| `type` | Account type | PICKLIST |  |  | values: Customer, Prospect, Partner, Vendor, Other |
| `industry` | Industry | PICKLIST |  |  | values: Agriculture, Banking, Construction, Education, Energy, Finance, Government, Healthcare, Hospitality, Manufacturing, Media, Retail, Technology, Telecommunications, Transportation, Other |
| `parentAccountId` | Parent account | LOOKUP |  |  | points to `Account` |
| `website` | Website | URL |  |  | up to 2048 characters |
| `phone` | Phone | PHONE |  |  | up to 40 characters |
| `email` | E-mail | EMAIL |  |  | up to 254 characters |
| `annualRevenue` | Annual revenue | CURRENCY |  |  | 18 digits, 2 after the point |
| `employeeCount` | Employees | NUMBER |  |  |  |
| `isActive` | Active | BOOLEAN |  |  | default `true` |
| `billingStreet` | Billing street | TEXT |  |  | up to 255 characters |
| `billingCity` | Billing city | TEXT |  |  | up to 80 characters |
| `billingState` | Billing state or province | TEXT |  |  | up to 80 characters |
| `billingPostalCode` | Billing postal code | TEXT |  |  | up to 20 characters |
| `billingCountry` | Billing country | TEXT |  |  | up to 80 characters |
| `shippingStreet` | Shipping street | TEXT |  |  | up to 255 characters |
| `shippingCity` | Shipping city | TEXT |  |  | up to 80 characters |
| `shippingState` | Shipping state or province | TEXT |  |  | up to 80 characters |
| `shippingPostalCode` | Shipping postal code | TEXT |  |  | up to 20 characters |
| `shippingCountry` | Shipping country | TEXT |  |  | up to 80 characters |

## Audit

One audit, with what is audited, by whom, when and where.

- Label: Audit / Audits
- Records managed by: the organization (ordinary data)
- Own fields: yes

| API name | Label | Type | Required | Unique | Details |
|----------|-------|------|----------|--------|---------|
| `auditNumber` | IA No. | AUTO_NUMBER |  | yes | `IA-` + number, 4 digits, from 1 |
| `title` | Title | TEXT | yes |  | up to 200 characters |
| `kind` | Kind | PICKLIST | yes |  | the organization owns the list; starting values: Internal, Process, Product, Customer, Supplier, Other |
| `standard` | Standard | PICKLIST |  |  | the organization owns the list; starting values: Quality, EnvironmentSafety |
| `plant` | Plant | PICKLIST | yes |  | values: PLANT1, PLANT2, HEAD |
| `auditor1Id` | Auditor 1 (lead auditor) | LOOKUP |  |  | points to `User` |
| `auditee1Id` | Auditee 1 | LOOKUP |  |  | points to `User` |
| `auditor2Id` | Auditor 2 | LOOKUP |  |  | points to `User` |
| `auditor3Id` | Auditor 3 | LOOKUP |  |  | points to `User` |
| `auditor4Id` | Auditor 4 | LOOKUP |  |  | points to `User` |
| `auditee2Id` | Auditee 2 | LOOKUP |  |  | points to `User` |
| `auditee3Id` | Auditee 3 | LOOKUP |  |  | points to `User` |
| `auditee4Id` | Auditee 4 | LOOKUP |  |  | points to `User` |
| `observer1Id` | Observer 1 | LOOKUP |  |  | points to `User` |
| `observer2Id` | Observer 2 | LOOKUP |  |  | points to `User` |
| `startDate` | Start date | DATE |  |  |  |
| `endDate` | End date | DATE |  |  |  |
| `circulationDate` | Circulation date | DATE |  |  |  |
| `openingVenue` | Opening meeting venue | TEXT |  |  | up to 200 characters |
| `openingDate` | Opening meeting date | DATE |  |  |  |
| `openingTime` | Opening meeting time | TIME |  |  |  |
| `closingVenue` | Closing meeting venue | TEXT |  |  | up to 200 characters |
| `closingDate` | Closing meeting date | DATE |  |  |  |
| `closingTime` | Closing meeting time | TIME |  |  |  |
| `approvedById` | Approved by | LOOKUP |  |  | points to `User` |
| `planTemplateId` | Audit plan form | LOOKUP |  |  | points to `InspectionTemplate` |
| `summaryTemplateId` | Summary report form | LOOKUP |  |  | points to `InspectionTemplate` |
| `planFillId` | Audit plan | LOOKUP |  |  | points to `InspectionFill`; written by the platform only |
| `summaryFillId` | Summary report | LOOKUP |  |  | points to `InspectionFill`; written by the platform only |
| `status` | Status | PICKLIST |  |  | values: Draft, Scheduled, InProgress, Reported, FollowUp, Closed, Cancelled; written by the platform only |
| `cancelReason` | Reason for cancelling | TEXT |  |  | up to 255 characters; written by the platform only |
| `reopenReason` | Reason for reopening | TEXT |  |  | up to 255 characters; written by the platform only |
| `period` | Month | TEXT |  |  | up to 7 characters; written by the platform only |
| `application` | Application | PICKLIST |  |  | values: audit-management; written by the platform only |

## AuditProcess

One process of an audit.

- Label: Audit process / Audit processes
- Records managed by: the organization (ordinary data)
- Own fields: yes

| API name | Label | Type | Required | Unique | Details |
|----------|-------|------|----------|--------|---------|
| `auditId` | Audit | MASTER_DETAIL | yes |  | points to `Audit` |
| `serialNumber` | Sr. No. | TEXT |  |  | up to 10 characters |
| `process` | Process | TEXT | yes |  | up to 200 characters |
| `department` | Department | PICKLIST |  |  | values: PRD, QLT, MNT, STR, HR, FIN, PLANTHEAD |
| `scope` | Scope | LONG_TEXT |  |  | up to 4000 characters |
| `processDate` | Date | DATE |  |  |  |
| `processTime` | Time | TIME |  |  |  |
| `sortOrder` | Order | NUMBER |  |  |  |
| `auditorId` | Auditor | LOOKUP |  |  | points to `User` |
| `auditeeId` | Auditee | LOOKUP |  |  | points to `User` |
| `checkTemplateId` | Check sheet form | LOOKUP |  |  | points to `InspectionTemplate` |
| `checkFillId` | Check sheet | LOOKUP |  |  | points to `InspectionFill`; written by the platform only |
| `status` | Status | PICKLIST |  |  | values: Planned, Scheduled, InProgress, Done, Cancelled; written by the platform only |
| `plant` | Plant | PICKLIST |  |  | values: PLANT1, PLANT2, HEAD; written by the platform only |
| `application` | Application | PICKLIST |  |  | values: audit-management; written by the platform only |

## AuditProcessEntry

The processes an organization audits.

- Label: Process list / Process list
- Records managed by: the organization (ordinary data)
- Own fields: yes

| API name | Label | Type | Required | Unique | Details |
|----------|-------|------|----------|--------|---------|
| `standard` | Standard | PICKLIST | yes |  | values: Quality, EnvironmentSafety |
| `process` | Process | TEXT | yes |  | up to 200 characters |
| `department` | Department | PICKLIST |  |  | values: PRD, QLT, MNT, STR, HR, FIN, PLANTHEAD |
| `scope` | Scope | LONG_TEXT |  |  | up to 4000 characters |
| `checkTemplateId` | Check sheet form | LOOKUP |  |  | points to `InspectionTemplate` |
| `plant` | Plant | PICKLIST |  |  | values: PLANT1, PLANT2, HEAD |
| `sortOrder` | Order | NUMBER |  |  |  |
| `active` | Active | BOOLEAN |  |  | default `true` |

## Case

A question, request or problem raised by an account or a contact, followed until it is closed.

- Label: Case / Cases
- Records managed by: the organization (ordinary data)
- Own fields: yes

| API name | Label | Type | Required | Unique | Details |
|----------|-------|------|----------|--------|---------|
| `caseNumber` | Case number | AUTO_NUMBER |  | yes | `CASE-` + number, 6 digits, from 1 |
| `subject` | Subject | TEXT | yes |  | up to 255 characters |
| `status` | Status | PICKLIST | yes |  | values: New, InProgress, Escalated, Resolved, Closed; default `New` |
| `priority` | Priority | PICKLIST |  |  | values: Low, Medium, High, Critical; default `Medium` |
| `origin` | Origin | PICKLIST |  |  | values: Phone, Email, Web, Chat |
| `accountId` | Account | LOOKUP |  |  | points to `Account` |
| `contactId` | Contact | LOOKUP |  |  | points to `Contact` |
| `closedAt` | Closed at | DATETIME |  |  |  |
| `resolution` | Resolution | LONG_TEXT |  |  | up to 32000 characters |

## Contact

A person the business deals with, usually at an account.

- Label: Contact / Contacts
- Records managed by: the organization (ordinary data)
- Own fields: yes

| API name | Label | Type | Required | Unique | Details |
|----------|-------|------|----------|--------|---------|
| `firstName` | First name | TEXT |  |  | up to 80 characters |
| `lastName` | Last name | TEXT | yes |  | up to 80 characters |
| `accountId` | Account | LOOKUP |  |  | points to `Account` |
| `reportsToId` | Reports to | LOOKUP |  |  | points to `Contact` |
| `title` | Job title | TEXT |  |  | up to 128 characters |
| `department` | Department | TEXT |  |  | up to 80 characters |
| `email` | E-mail | EMAIL |  |  | up to 254 characters |
| `phone` | Phone | PHONE |  |  | up to 40 characters |
| `mobilePhone` | Mobile phone | PHONE |  |  | up to 40 characters |
| `birthDate` | Birth date | DATE |  |  |  |
| `isActive` | Active | BOOLEAN |  |  | default `true` |
| `mailingStreet` | Mailing street | TEXT |  |  | up to 255 characters |
| `mailingCity` | Mailing city | TEXT |  |  | up to 80 characters |
| `mailingState` | Mailing state or province | TEXT |  |  | up to 80 characters |
| `mailingPostalCode` | Mailing postal code | TEXT |  |  | up to 20 characters |
| `mailingCountry` | Mailing country | TEXT |  |  | up to 80 characters |

## DepartmentGroup

Says which group of people belongs to a department of a location, for publishing templates to them.

- Label: Department group / Department groups
- Records managed by: the organization (ordinary data)
- Own fields: no

| API name | Label | Type | Required | Unique | Details |
|----------|-------|------|----------|--------|---------|
| `name` | Name | TEXT | yes |  | up to 120 characters |
| `location` | Location | PICKLIST | yes |  | the organization owns the list; starting values: PLANT1, PLANT2, HEAD; values are short codes |
| `department` | Department | PICKLIST | yes |  | the organization owns the list; starting values: PRD, QLT, MNT, STR, HR, FIN, PLANTHEAD; depends on `location`; values are short codes |
| `groupId` | Group | LOOKUP | yes |  | points to `Group` |

## EnvironmentChangeRequest

The record that sends a change request of the Environment Management application through its approval. Its records are kept for good.

- Label: Change request / Change requests
- Records managed by: the organization (ordinary data)
- Own fields: no

| API name | Label | Type | Required | Unique | Details |
|----------|-------|------|----------|--------|---------|
| `name` | Change request name | TEXT |  |  | up to 160 characters; written by the platform only |
| `templateId` | Template | TEXT |  |  | up to 36 characters; written by the platform only |
| `status` | Status | TEXT |  |  | up to 20 characters; written by the platform only |
| `application` | Application | TEXT |  |  | up to 60 characters; written by the platform only |

## EnvironmentFill

A fill-in of a template of the Environment Management application. Its records are kept for good.

- Label: Fill-in / Fill-ins
- Records managed by: the organization (ordinary data)
- Own fields: no

| API name | Label | Type | Required | Unique | Details |
|----------|-------|------|----------|--------|---------|
| `name` | Fill-in name | TEXT |  |  | up to 160 characters; written by the platform only |
| `templateId` | Template | TEXT |  |  | up to 36 characters; written by the platform only |
| `status` | Status | TEXT |  |  | up to 20 characters; written by the platform only |
| `application` | Application | TEXT |  |  | up to 60 characters; written by the platform only |
| `plant` | Plant | TEXT |  |  | up to 10 characters; written by the platform only |
| `period` | Month | TEXT |  |  | up to 7 characters; written by the platform only |
| `score` | Score | DECIMAL |  |  | 5 digits, 2 after the point; written by the platform only |
| `result` | Result | TEXT |  |  | up to 20 characters; written by the platform only |
| `parentFill` | Action plan for | TEXT |  | yes | up to 36 characters; written by the platform only |
| `scoredOn` | Scored on | TEXT |  |  | up to 10 characters; written by the platform only |
| `planSentOn` | Action plan sent on | TEXT |  |  | up to 10 characters; written by the platform only |

## EnvironmentTemplate

A template of the Environment Management application. Its records are kept for good.

- Label: Template / Templates
- Records managed by: the organization (ordinary data)
- Own fields: no

| API name | Label | Type | Required | Unique | Details |
|----------|-------|------|----------|--------|---------|
| `name` | Document name | TEXT | yes |  | up to 120 characters |
| `level` | Level | PICKLIST |  |  | the organization owns the list; starting values: L1, L2; values are short codes |
| `documentType` | Document type | PICKLIST |  |  | the organization owns the list; starting values: DOCA, DOCB, DOCC, DOCD; depends on `level`; values are short codes |
| `retired` | Obsolete | BOOLEAN |  |  | written by the platform only |
| `category` | Identification | PICKLIST |  |  | the organization owns the list; starting values: IMS, QSP, CORPQSP, ESSP, CP, WI, PFC, FMEA, SOP, BP, F, FEHS, CSF, PPT, L, LEHS, R, REHS, EHSAIR, EHSHIR, EHSAID, EHSHID, EHSAHID, PLEHS, EHSEMP, EHSOCP; values are short codes |
| `partA` | Part A | TEXT |  |  | up to 10 characters |
| `partB` | Part B | TEXT |  |  | up to 10 characters |
| `serial` | Serial number | TEXT |  |  | up to 12 characters |
| `number` | Document number | TEXT |  | yes | up to 40 characters; written by the platform only |
| `revision` | Revision number | TEXT |  |  | up to 10 characters; written by the platform only |
| `lastRevisedAt` | Last revised on | TEXT |  |  | up to 40 characters; written by the platform only |
| `application` | Application | TEXT |  |  | up to 60 characters; written by the platform only |

## Group

A set of people that access policies and shares can name.

- Label: Group / Groups
- Records managed by: security
- Own fields: no

| API name | Label | Type | Required | Unique | Details |
|----------|-------|------|----------|--------|---------|
| `name` | Group name | TEXT | yes | yes | up to 80 characters |

## InspectionChangeRequest

The record that sends a change request of the Quality Management System application through its approval. Its records are kept for good.

- Label: Change request / Change requests
- Records managed by: the organization (ordinary data)
- Own fields: no

| API name | Label | Type | Required | Unique | Details |
|----------|-------|------|----------|--------|---------|
| `name` | Change request name | TEXT |  |  | up to 160 characters; written by the platform only |
| `templateId` | Template | TEXT |  |  | up to 36 characters; written by the platform only |
| `status` | Status | TEXT |  |  | up to 20 characters; written by the platform only |
| `application` | Application | TEXT |  |  | up to 60 characters; written by the platform only |

## InspectionFill

A fill-in of a template of the Quality Management System application. Its records are kept for good.

- Label: Fill-in / Fill-ins
- Records managed by: the organization (ordinary data)
- Own fields: no

| API name | Label | Type | Required | Unique | Details |
|----------|-------|------|----------|--------|---------|
| `name` | Fill-in name | TEXT |  |  | up to 160 characters; written by the platform only |
| `templateId` | Template | TEXT |  |  | up to 36 characters; written by the platform only |
| `status` | Status | TEXT |  |  | up to 20 characters; written by the platform only |
| `application` | Application | TEXT |  |  | up to 60 characters; written by the platform only |
| `plant` | Plant | TEXT |  |  | up to 10 characters; written by the platform only |
| `period` | Month | TEXT |  |  | up to 7 characters; written by the platform only |
| `score` | Score | DECIMAL |  |  | 5 digits, 2 after the point; written by the platform only |
| `result` | Result | TEXT |  |  | up to 20 characters; written by the platform only |
| `parentFill` | Action plan for | TEXT |  | yes | up to 36 characters; written by the platform only |
| `scoredOn` | Scored on | TEXT |  |  | up to 10 characters; written by the platform only |
| `planSentOn` | Action plan sent on | TEXT |  |  | up to 10 characters; written by the platform only |

## InspectionTemplate

A template of the Quality Management System application. Its records are kept for good.

- Label: Template / Templates
- Records managed by: the organization (ordinary data)
- Own fields: no

| API name | Label | Type | Required | Unique | Details |
|----------|-------|------|----------|--------|---------|
| `name` | Document name | TEXT | yes |  | up to 120 characters |
| `level` | Level | PICKLIST |  |  | the organization owns the list; starting values: L1, L2; values are short codes |
| `documentType` | Document type | PICKLIST |  |  | the organization owns the list; starting values: DOCA, DOCB, DOCC, DOCD; depends on `level`; values are short codes |
| `retired` | Obsolete | BOOLEAN |  |  | written by the platform only |
| `category` | Identification | PICKLIST |  |  | the organization owns the list; starting values: IMS, QSP, CORPQSP, ESSP, CP, WI, PFC, FMEA, SOP, BP, F, FEHS, CSF, PPT, L, LEHS, R, REHS, EHSAIR, EHSHIR, EHSAID, EHSHID, EHSAHID, PLEHS, EHSEMP, EHSOCP; values are short codes |
| `partA` | Part A | TEXT |  |  | up to 10 characters |
| `partB` | Part B | TEXT |  |  | up to 10 characters |
| `serial` | Serial number | TEXT |  |  | up to 12 characters |
| `number` | Document number | TEXT |  | yes | up to 40 characters; written by the platform only |
| `revision` | Revision number | TEXT |  |  | up to 10 characters; written by the platform only |
| `lastRevisedAt` | Last revised on | TEXT |  |  | up to 40 characters; written by the platform only |
| `application` | Application | TEXT |  |  | up to 60 characters; written by the platform only |

## LicenceType

A kind of licence the platform sells, for example the licence of an administrator or of a user.

- Label: Licence type / Licence types
- Records managed by: licensing
- Own fields: no

| API name | Label | Type | Required | Unique | Details |
|----------|-------|------|----------|--------|---------|
| `key` | Key | TEXT | yes | yes | up to 40 characters |
| `name` | Licence type name | TEXT | yes |  | up to 80 characters |
| `kind` | Kind | PICKLIST | yes |  | values: Seat, AddOn |

## MonthlyCheck

A monthly check of a closed non-conformity.

- Label: Monthly check / Monthly checks
- Records managed by: the organization (ordinary data)
- Own fields: yes

| API name | Label | Type | Required | Unique | Details |
|----------|-------|------|----------|--------|---------|
| `nonConformityId` | NCR | MASTER_DETAIL | yes |  | points to `NonConformity` |
| `month` | Month | TEXT |  |  | up to 7 characters; written by the platform only |
| `dueDate` | Due date | DATE |  |  | written by the platform only |
| `result` | Result | PICKLIST |  |  | values: Holds, DoesNotHold |
| `remarks` | Remarks | LONG_TEXT |  |  | up to 4000 characters |
| `auditeeId` | Auditee | LOOKUP |  |  | points to `User`; written by the platform only |
| `planCreatorId` | Plan creator | LOOKUP |  |  | points to `User`; written by the platform only |
| `status` | Status | PICKLIST |  |  | values: Due, Submitted, SentBack, Accepted; written by the platform only |
| `submittedOn` | Submitted on | DATE |  |  | written by the platform only |
| `period` | Month of the check | TEXT |  |  | up to 7 characters; written by the platform only |
| `kind` | Kind of audit | PICKLIST |  |  | values: Internal, Process, Product, Customer, Supplier, Other; written by the platform only |
| `standard` | Standard | PICKLIST |  |  | values: Quality, EnvironmentSafety; written by the platform only |
| `plant` | Plant | PICKLIST |  |  | values: PLANT1, PLANT2, HEAD; written by the platform only |
| `application` | Application | PICKLIST |  |  | values: audit-management; written by the platform only |

## NonConformity

A requirement that was not met, its answer and its verification.

- Label: NCR / NCRs
- Records managed by: the organization (ordinary data)
- Own fields: yes

| API name | Label | Type | Required | Unique | Details |
|----------|-------|------|----------|--------|---------|
| `ncrNumber` | NCR No. | AUTO_NUMBER |  | yes | `NCR-` + number, 4 digits, from 1 |
| `auditId` | Audit | MASTER_DETAIL | yes |  | points to `Audit` |
| `auditProcessId` | Process | LOOKUP |  |  | points to `AuditProcess` |
| `department` | Department | PICKLIST |  |  | values: PRD, QLT, MNT, STR, HR, FIN, PLANTHEAD; written by the platform only |
| `plant` | Plant | PICKLIST |  |  | values: PLANT1, PLANT2, HEAD; written by the platform only |
| `application` | Application | PICKLIST |  |  | values: audit-management; written by the platform only |
| `auditorId` | Auditor | LOOKUP |  |  | points to `User` |
| `auditeeId` | Auditee | LOOKUP |  |  | points to `User` |
| `ncrDate` | Date | DATE |  |  |  |
| `statement` | Statement of non-conformity | LONG_TEXT |  |  | up to 4000 characters |
| `objectiveEvidence` | Objective evidence | LONG_TEXT |  |  | up to 4000 characters |
| `standard` | Standard | PICKLIST |  |  | values: Quality, EnvironmentSafety |
| `clause` | Clause | TEXT |  |  | up to 100 characters |
| `targetDate` | Target date | DATE |  |  |  |
| `rootCause` | Root cause | LONG_TEXT |  |  | up to 4000 characters |
| `disposition` | Disposition | LONG_TEXT |  |  | up to 4000 characters |
| `correctiveAction` | Corrective action | LONG_TEXT |  |  | up to 4000 characters |
| `verification` | Verification | LONG_TEXT |  |  | up to 4000 characters |
| `effective` | Effective | PICKLIST |  |  | values: Effective, NotEffective |
| `reasonForOpen` | Reason for keeping it open | LONG_TEXT |  |  | up to 4000 characters |
| `closedOn` | Closed on | DATE |  |  | written by the platform only |
| `sentOn` | Sent on | DATE |  |  | written by the platform only |
| `previousNcrId` | Earlier NCR | LOOKUP |  |  | points to `NonConformity`; written by the platform only |
| `kind` | Kind of audit | PICKLIST |  |  | values: Internal, Process, Product, Customer, Supplier, Other; written by the platform only |
| `period` | Month | TEXT |  |  | up to 7 characters; written by the platform only |
| `checkMonths` | Months of the monthly check | DECIMAL |  |  | 2 digits, 0 after the point; written by the platform only |
| `changes` | Changes after sending | LONG_TEXT |  |  | up to 4000 characters; written by the platform only |
| `status` | Status | PICKLIST |  |  | values: Draft, Sent, Answered, SentBack, Closed; written by the platform only |

## Opportunity

A possible sale to an account, followed from first interest until it is won or lost.

- Label: Opportunity / Opportunities
- Records managed by: the organization (ordinary data)
- Own fields: yes

| API name | Label | Type | Required | Unique | Details |
|----------|-------|------|----------|--------|---------|
| `name` | Opportunity name | TEXT | yes |  | up to 255 characters |
| `accountId` | Account | LOOKUP |  |  | points to `Account` |
| `primaryContactId` | Primary contact | LOOKUP |  |  | points to `Contact` |
| `stage` | Stage | PICKLIST | yes |  | values: Prospecting, Qualification, Proposal, Negotiation, ClosedWon, ClosedLost; default `Prospecting` |
| `amount` | Amount | CURRENCY |  |  | 18 digits, 2 after the point |
| `probability` | Probability | PERCENT |  |  | 5 digits, 2 after the point |
| `closeDate` | Close date | DATE | yes |  |  |
| `leadSource` | Lead source | PICKLIST |  |  | values: Web, Referral, Partner, Event, Other |
| `nextStep` | Next step | TEXT |  |  | up to 255 characters |

## Profile

The base of a member's access, meaning the licence they hold and the abilities and permissions that come with it.

- Label: Profile / Profiles
- Records managed by: security
- Own fields: yes

| API name | Label | Type | Required | Unique | Details |
|----------|-------|------|----------|--------|---------|
| `name` | Profile name | TEXT | yes | yes | up to 80 characters |
| `licenceTypeId` | Licence type | LOOKUP | yes |  | points to `LicenceType` |
| `isSystem` | System profile | BOOLEAN |  |  |  |
| `isDefault` | Default profile | BOOLEAN |  |  |  |

## RecordType

A variant of an object with its own available fields and picklist values.

- Label: Record type / Record types
- Records managed by: metadata
- Own fields: no

| API name | Label | Type | Required | Unique | Details |
|----------|-------|------|----------|--------|---------|
| `label` | Record type name | TEXT | yes |  | up to 80 characters |
| `apiName` | API name | TEXT | yes |  | up to 60 characters |
| `objectApiName` | Object | TEXT | yes |  | up to 60 characters |
| `active` | Active | BOOLEAN |  |  |  |
| `isDefault` | Default | BOOLEAN |  |  |  |
| `layoutRef` | Page layout | TEXT |  |  | up to 120 characters |

## Role

A place in the role hierarchy. It decides which records a member can see, never what they may do.

- Label: Role / Roles
- Records managed by: security
- Own fields: yes

| API name | Label | Type | Required | Unique | Details |
|----------|-------|------|----------|--------|---------|
| `name` | Role name | TEXT | yes | yes | up to 80 characters |
| `parentRoleId` | Parent role | LOOKUP |  |  | points to `Role` |

## Task

Something somebody has to do, with the person it is assigned to and what it is about.

- Label: Task / Tasks
- Records managed by: the organization (ordinary data)
- Own fields: yes

| API name | Label | Type | Required | Unique | Details |
|----------|-------|------|----------|--------|---------|
| `subject` | Subject | TEXT | yes |  | up to 255 characters |
| `status` | Status | PICKLIST | yes |  | values: NotStarted, InProgress, Waiting, Completed, Cancelled; default `NotStarted` |
| `priority` | Priority | PICKLIST |  |  | values: Low, Medium, High; default `Medium` |
| `dueDate` | Due date | DATE |  |  |  |
| `assignedToId` | Assigned to | LOOKUP |  |  | points to `User` |
| `assignedById` | Assigned by | LOOKUP |  |  | points to `User`; written by the platform only |
| `relatedToId` | Related to | LOOKUP |  |  | points to `Account`, `Opportunity`, `Case`, `InspectionTemplate`, `InspectionFill`, `EnvironmentTemplate`, `EnvironmentFill` |
| `contactId` | Contact | LOOKUP |  |  | points to `Contact` |
| `taskDescription` | Description | LONG_TEXT |  |  | up to 32000 characters |
| `completedOn` | Completed on | DATE |  |  | written by the platform only |

## User

A person who is a member of the organization and can sign in to it.

- Label: User / Users
- Records managed by: identity
- Own fields: yes

| API name | Label | Type | Required | Unique | Details |
|----------|-------|------|----------|--------|---------|
| `firstName` | First name | TEXT |  |  | up to 80 characters |
| `lastName` | Last name | TEXT | yes |  | up to 80 characters |
| `username` | Username | TEXT | yes | yes | up to 80 characters |
| `email` | E-mail | EMAIL | yes | yes | up to 254 characters |
| `profileId` | Profile | LOOKUP | yes |  | points to `Profile` |
| `roleId` | Role | LOOKUP |  |  | points to `Role` |
| `managerId` | Manager | LOOKUP |  |  | points to `User` |
| `title` | Job title | TEXT |  |  | up to 128 characters |
| `phone` | Phone | PHONE |  |  | up to 40 characters |
| `isActive` | Active | BOOLEAN |  |  | default `true` |
