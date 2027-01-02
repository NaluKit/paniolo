# Changelog

All notable changes to Paniolo are documented in this file. The format is based on
[Keep a Changelog](https://keepachangelog.com/en/1.1.0/). Each release also has its own API
reference in `docs/api/<version>.md`.

## [Unreleased]

### Fixed

- Reading UBL keeps the payment reference (BT-83) whichever payment means block states it. The reader took the
  `PaymentID` of the first `PaymentMeans` only: if a valid invoice or credit note with several accounts stated it in
  another block, `PaymentInstruction.remittanceInformation` was null and the written CII had no `ram:PaymentReference`,
  without a warning. Equal references are kept once, and blank ones count as absent. Different references, which
  `UBL-SR-44` does not allow, were not noticed; strict reading now rejects them, and lenient reading keeps the first one
  and reports the others as `READ-PAYMENT-MEANS`. The report of a block that is not merged now names its reference, too.

- `paniolo-mustang`: the date of the despatch advice reference (BT-16) was dropped without a `MappingLoss`, so `toInvoice`
  accepted the invoice. The same applied to the date of the sales order (BT-14), the tender or lot (BT-17), and the
  invoiced object (BT-18), and to every other value than the ID of these documents, the purchase order (BT-13), and the
  contract (BT-12), e.g. a line ID, name, or attachment. They are now reported as loss. The type codes 50 and 130, which
  Mustang always sets for BT-17 and BT-18, are not. An ID of `getDespatchAdviceReferencedDocumentID` is now used if the
  document of the despatch advice has none, and reported if the document states another one. See
  [References to other documents](paniolo-mustang/README.md#usage).

### Changed

- `paniolo-mustang`: the receiving advice reference (BT-15) is carried over if the Mustang version states it. A version
  after 2.27.0 is expected to add `IExportableTransaction.getReceivingAdviceReferencedDocument`
  ([Mustang pull request 1424](https://github.com/ZUGFeRD/mustangproject/pull/1424)); before, the adapter reported the
  reference as loss, so `toInvoice` refused the invoice. Its date and every other value than the ID are still reported as
  loss. With Mustang 2.27.0 nothing changes. See [Receiving advice reference](paniolo-mustang/README.md#usage).

- The monthly workflow that deletes old workflow runs now deletes all completed runs older than 30 days. Before, it kept
  the 6 newest of these old runs for each workflow, so the runs of rarely started workflows stayed for months. Release
  assets are not affected.

### Documentation

- Repeat the full Paniolo 3.0.1 / Mustangproject 2.27.0 study on the afternoon of 31 December 2026,
  including allocation, parallel load, the fixed corpus, large invoices and explicit resource policies;
  preserve the first run and compare variation between identical release versions.

### Migration to the next release

The API does not change. Check this point before the update:

- **UBL documents with different payment references.** Strict reading, the default of `read`, rejects a document whose
  payment means blocks of the same payment means state different `PaymentID` values with an `IllegalArgumentException`.
  Such a document violates `UBL-SR-44` and is invalid. To accept it, read it with `ReadMode.LENIENT` and check the
  warning `READ-PAYMENT-MEANS`, which names the reference that is not kept.
- **`paniolo-mustang`** reports the date and the other values of referenced documents as `MappingLoss` that it dropped
  without a message before, e.g. the date of the despatch advice, which Mustang reads from a CII invoice of the profile
  EXTENDED. `toInvoice` refuses such invoices; use `map` and check `losses()` to accept them.

## [3.0.1] - 2026-12-31

Patch release that corrects how due dates, cash discounts, and late payment penalties of CII and ZUGFeRD 1.0
invoices are read, and that maps more Mustang invoices completely. Two official rules no longer reject valid
XRechnung documents because of a namespace prefix. The API does not change, but some documents whose values were
read or mapped incompletely before are now rejected; see [Migration to 3.0.1](CHANGELOG.md#migration-to-301) and the
[API reference for 3.0.1](docs/api/3.0.1.md).

### Migration to 3.0.1

The API does not change. Some documents whose values were read or mapped incompletely before are now rejected.
Check these points before the update:

- **Cash discounts and late payment penalties with a period in months.** Strict reading, the default of `read`,
  and `migrateZugferd1` reject a structured period in another unit than days or weeks with an
  `IllegalArgumentException`. This concerns Factur-X EXTENDED and ZUGFeRD 1.0, also valid documents; validation and
  the `#SKONTO#` lines of XRechnung do not change.
  - To accept such documents, read them with `ReadMode.LENIENT` and check the warning `READ-CASH-DISCOUNT`. A cash
    discount or penalty of EXTENDED is kept without its period; for ZUGFeRD 1.0 outside EXTENDED only the text of
    the cash discount is kept. Take the period from the original document.
  - `migrateZugferd1` has no lenient mode. Read the document leniently and write the invoice as CII, on the command
    line with `read --lenient FILE -o invoice.json` and `to-xml invoice.json --syntax CII`.
  - Invoices that you have read with an earlier version and stored, e.g. as JSON, can state a wrong period: one day
    instead of one month, or two days instead of two weeks. Read them again from the original document.
- **ZUGFeRD 1.0 with several different due dates.** Strict reading and `migrateZugferd1` reject such a document
  outside EXTENDED. Migrate it with `FacturXProfile.EXTENDED`, which keeps all dates, or read it with
  `ReadMode.LENIENT`, which keeps the first one and reports the others as `READ-DUE-DATE`.
- **`paniolo-mustang`** reports values as `MappingLoss` that it dropped without a message before, e.g. a base date of
  a cash discount other than the issue date, or a credit transfer account without number. `toInvoice` refuses
  such invoices; use `map` and check `losses()` to accept them. `Invoice.dueDate` is null if the Mustang
  invoice states only the end of a cash discount.

### Fixed

- The automatic validation no longer rejects a valid CII XRechnung without delivery data only because it uses another
  prefix than `ram`, or a default namespace, for the same namespace. The KoSIT rule `PEPPOL-EN16931-R008` of
  XRechnung 3.0.2 exempts the empty `ram:ApplicableHeaderTradeDelivery` by its name with prefix; Paniolo now compares
  the namespace instead. For an EN 16931 invoice, where the rule only informs, this finding disappears as well. Other
  empty elements and the warning of the Factur-X rules are reported as before, and the packaged rules are unchanged. See
  [Empty delivery group](paniolo/docs/validation.md#empty-delivery-group).
- The automatic validation no longer rejects a UBL credit note of XRechnung 2.0 only because its document element has a
  prefix and it states a project reference (BT-11, document type 50). For XRechnung 1.2 the same finding was a warning.
  The rule `UBL-SR-43` of these old releases compared the name with its prefix; Paniolo now uses the expression that the
  rule has since XRechnung 2.1. The packaged rules are unchanged.
- `paniolo-mustang`: an account of the seller next to a direct debit with the same payment means code, e.g. `59`, no
  longer replaces the direct debit. The adapter reported the direct debit as loss, so `toInvoice` refused the invoice;
  now it maps the account to BG-17 next to the direct debit (BG-19) with mandate, creditor identifier, and debited
  account. A different payment means code or text of such an account is reported as loss. If all accounts of the seller
  state another code, e.g. `58`, the direct debit is still reported as loss. See
  [Accounts next to a direct debit](paniolo-mustang/README.md#usage).
- `paniolo-mustang`: the name and BIC of a credit transfer account with neither an IBAN nor a proprietary account
  number were dropped without a `MappingLoss` if the invoice had another account, so `toInvoice` accepted the
  invoice. They are now reported as loss.
- The due date of a CII invoice (BT-9) no longer depends on the order of its payment terms. If the first plain term has
  only text and the further plain terms state exactly one due date, `Invoice.dueDate` and `Invoice.paymentTerms` are now
  those of the term with the date, and the text is kept in `ExtendedInformation.paymentTerms`; before, `dueDate` was
  null and the date was found there only. Several different due dates are kept as before and none is chosen, and the base
  date of a cash discount is never the due date. `<paniolo-viewer>` shows the same. See
  [Profile EXTENDED](paniolo-facturx/README.md#profile-extended).
- The due date of a ZUGFeRD 1.0 invoice (BT-9) no longer depends on the order of its payment terms. The reader took the
  last date, also the one until which a cash discount applies, and dropped the others without a warning. Now the terms
  without cash discount give the due date. Several different due dates are kept as additional payment terms in EXTENDED;
  outside EXTENDED strict reading and `migrateZugferd1` reject such a document, and lenient reading keeps the first date
  and reports the others as `READ-DUE-DATE`. See [ZUGFeRD 1.0](paniolo-facturx/README.md#zugferd-10).
- Reading a ZUGFeRD 1.0 invoice outside EXTENDED reports a base date of a cash discount other than the issue date, and an
  amount other than the percentage of its base amount, as `READ-CASH-DISCOUNT`. Both were dropped without a warning,
  although a `CashDiscount` counts its period from the issue date and has no amount.
- Reading a CII invoice of the profile EXTENDED or a ZUGFeRD 1.0 invoice no longer ignores the unit of the period of a
  cash discount or late payment penalty: a month was read, and written again, as one day and two weeks as two days. Weeks
  are now converted to days. A document with another unit is rejected by strict reading, the default of `read`, and by
  `migrateZugferd1`, although it can be valid; lenient reading reports it as `READ-CASH-DISCOUNT`. See
  [Profile EXTENDED](paniolo-facturx/README.md#profile-extended).
- `paniolo-mustang`: an invoice with several payment terms that Mustang imported from CII is no longer refused only
  because of their order. The adapter takes the only due date of the terms as BT-9, and it no longer reports `getDueDate`
  if Mustang's import has set it to the base date of a cash discount
  ([Mustang issue 1410](https://github.com/ZUGFeRD/mustangproject/issues/1410)). Different due dates are still reported
  as loss, and so is a differing `getDueDate` of other implementations of `IExportableTransaction`. See
  [Several payment terms](paniolo-mustang/README.md#usage).
- `paniolo-mustang`: the date until which a cash discount applies is no longer taken as due date of the invoice (BT-9).
  Mustang's CII import states it as due date of the payment term. If the cash discount came first, the adapter took its
  end instead of the net due date and `toInvoice` refused the invoice; if there was no net due date, the end of the cash
  discount became `Invoice.dueDate` without a `MappingLoss`. Now the net due date is taken in every order, also if it is
  the same day, and `Invoice.dueDate` is null without one. In that case an additional payment term no longer states the
  end of a cash discount either, as the written CII would be read with it as due date; an end that differs from the
  period of the cash discount is reported as loss. See [End of a cash discount](paniolo-mustang/README.md#usage).
- `paniolo-mustang`: a base date other than the issue date and a stated amount other than the percentage of the base
  amount were dropped without a `MappingLoss` for an entry of `getCashDiscounts`. They are now reported as loss, so
  `toInvoice` refuses such an invoice.
- `paniolo-mustang`: the period of a cash discount of a further payment term was dropped without a `MappingLoss` if it
  had no base date. It is now kept in `PaymentTermsAdjustment.periodDays`; a unit that is not converted is reported, so
  `toInvoice` refuses such an invoice. Periods in weeks are now converted to days instead of being reported as loss.
- `paniolo-mustang`: every identifier of a party is carried over if the Mustang version states them. Versions after
  2.27.0 keep them in `TradeParty.getIdentifiers`, while `getID` and `getGlobalID` return only the last one without and
  with scheme ([Mustang pull request 1418](https://github.com/ZUGFeRD/mustangproject/pull/1418)). The list is not part of
  the export interfaces, so the adapter would have dropped the others without a `MappingLoss`. An identifier that the
  target cannot carry, or a list that contradicts the two getters, is reported as loss. Nothing changes with Mustang
  2.27.0, whose import does not keep the others. See [Several identifiers](paniolo-mustang/README.md#usage).
- `paniolo-mustang`: a getter that the adapter reads by reflection and that fails is reported as loss, so `toInvoice`
  refuses the invoice. This concerns `getAccountingReference`, `getTaxPointDate`, `getIndustryAssignedID`,
  `getProprietaryID`, and `TradeParty.getIdentifiers`. An `IllegalStateException` was treated as if the invoice had no
  such value, and any other exception ended `map`.
- `paniolo-mustang`: the ship-to party of a line, which Mustang versions after 2.27.0 state in
  `IZUGFeRDExportableItem.getLineShipTo`
  ([Mustang pull request 1385](https://github.com/ZUGFeRD/mustangproject/pull/1385)), is mapped to
  `LineExtension.shipTo` for the profiles EXTENDED and EXTENDED-CTC-FR. It was reported as loss, so `toInvoice` refused
  such an invoice; for other profiles it still is. A party with only a name or an identifier is kept as it is. Nothing
  changes with Mustang 2.27.0. See [Delivery](paniolo-mustang/README.md#usage).
- `paniolo-mustang`: an invoicer, invoicee, ultimate ship-to party, or item seller of a line without address no longer
  ends `map` with a `NullPointerException` for the profile EXTENDED, which requires none. The party is kept with its name
  and identifiers; the values of an address without country, and of a party with neither name nor identifier, are
  reported as loss.
- `paniolo-mustang`: a seller, buyer, or tax representative without country, which EN 16931 requires, is rejected with an
  `IllegalArgumentException` that names the party and the business term instead of a `NullPointerException`.
- `paniolo-mustang`: the scheme of the location identifier of the ship-to party (BT-71-1) is mapped. It was reported as
  loss, so `toInvoice` refused such an invoice.
- `<paniolo-viewer>` shows codes and file names in parentheses without a space before the closing one, `(58)`
  instead of `(58 )`. This concerns the payment means, the VAT category of a line, the document type, the name of
  the XML file in a PDF, and the reason codes of allowances and charges.
- The project and source code links in the POMs of the modules no longer lead to missing pages: Maven appended the
  artifact ID to the inherited address. The project link now opens the [Paniolo website](https://www.nalukit.org/content/paniolo/index.html).

### Documentation

- The JavaDoc of `read`, `migrateZugferd1`, `ReadMode`, and `PaymentTermsAdjustment` and the guides for XML and CII
  describe the units of cash discount periods and the due date. `InvoiceValidator` and the README of `paniolo-rules`
  name the two official rules that Paniolo corrects, and `MustangInvoiceAdapter` the getters of newer Mustang versions.
- The heap recommendations in the README use the peak memory of the 3.0.0 performance study.
- `paniolo-mustang`: describe that Mustang's CII import drops a cash discount whose period is not in days, which the
  adapter cannot report. See [Usage](paniolo-mustang/README.md#usage).
- Link the guides, the live demo and the comparisons on the website from the README, the module READMEs and the
  documentation of validation, XML and PDF layout.
- Correct the differences between Factur-X 1.09.2 and 1.10.0: `PEPPOL-EN16931-R008` (no empty elements) is
  gone from BASIC only and stays a warning in EN 16931 and EXTENDED, and the profile schemas of 1.10.0 no
  longer require `ram:ApplicableHeaderTradeDelivery`.
- Describe how the rules treat the empty delivery group of an invoice without delivery data: the Factur-X
  rules report a warning, the KoSIT rules exempt the element, and the invoice is valid in both. The behavior
  does not change; tests cover both Factur-X releases. See
  [Empty delivery group](paniolo/docs/validation.md#empty-delivery-group).
- Align the library comparison with the verified 3.0.0 performance and CI evidence, and separate
  historical performance studies from the current release results.
- Record the fresh Paniolo 3.0.0 / Mustangproject 2.27.0 performance study of 26 December 2026,
  including allocation, parallel load, the fixed corpus, large invoices and explicit resource policies.
- The README states a new versioning policy: small API changes, such as new components of a record, are part of a
  minor release from now on, and a major release is reserved for large changes that are collected. Minor releases
  usually appear every four to eight weeks. `check-release.sh` warns if a minor release has no migration notes. See
  [Versioning and release cadence](README.md#versioning-and-release-cadence).

## [3.0.0] - 2026-12-26

Protects applications that process documents from others: it limits the size of PDFs, JSON, and findings, rejects
PDFs with active content when XML is embedded into them, and keeps values of documents out of logs and error
messages. Validation results state the digest of the validated file, and the visualizer shows a verdict only for
a report that belongs to the document. It is a major release because the record `ValidationResult` has a new
component and documents are handled more strictly; see
[Migration to 3.0.0](CHANGELOG.md#migration-to-300) and the [API reference for 3.0.0](docs/api/3.0.0.md).

### Migration to 3.0.0

The artifacts, packages and class names are the same as in 2.0.1, and the JSON format of the model does not
change. Check these points before the update:

- **Record patterns of `ValidationResult`.** The record has the new component `document` at the end, so code
  that uses it in a record pattern no longer compiles. The constructors of 2.0.1 stay.
- **XML validation reports** have the new optional element `document`. Systems that check the reports against
  `validation-report-1.xsd` need the schema of this release, otherwise they reject them. The namespace is the
  same, and the new schema also accepts older reports.
- **Verdict in the visualizer.** "Valid" and "Invalid" only appear if the report belongs to the document and the
  page confirms its source. If you show reports that your own server has created:
  - Create the report with 3.0.0 and from the same bytes that the viewer shows. Stored reports of earlier
    versions, KoSIT reports, and SVRL do not state the file they belong to and give no verdict; validate these
    documents again.
  - Confirm the source where you pass the report. Do not do this for reports that others can provide:

    ```js
    await viewer.load(bytes, {report: reportBytes, trusted: true});
    ```

    With `report-src`, set the attribute `report-trusted`; in Java, call
    `toHtml(document, report, true, locale)`. On the command line, use `visualize --validate` instead of
    `visualize --report FILE`.
  - `model` and `report` of the viewer are copies now. To change what is shown, load another document.

  See [validation reports](paniolo-visualizer/README.md#validation-reports).
- **PDFs with active content** (e.g. JavaScript, actions that start by themselves, XFA forms) are rejected with an
  `IllegalArgumentException` when XML is embedded into them or a ZUGFeRD 1.0 PDF is migrated. Remove the
  content from your PDF templates; the message names it and its location. A PDF that states an invalid PDF/A
  conformance level is rejected, too. Reading and validating such PDFs does not change. See
  [PDFs from others](paniolo-facturx/README.md#pdfs-from-others).
- **New limits.** They are far above usual invoices; the
  [system properties](README.md#document-sizes-and-system-properties) raise those that can be changed:

  | Limit                                              | Value                                          | System property                           |
  |----------------------------------------------------|------------------------------------------------|-------------------------------------------|
  | PDF to read, to validate, or as visual document    | 100 MiB                                        | `paniolo.pdf.maxBytes`                    |
  | XML to embed into a PDF, also written by Paniolo   | 20 MiB                                         | `paniolo.xml.maxBytes`                    |
  | Files to embed into a PDF at once                  | 1,000 files, 100 MiB each, 256 MiB together    | –                                         |
  | JSON                                               | 100 MiB                                        | `paniolo.json.maxBytes`                   |
  | Tokens of JSON                                     | 5,000,000                                      | `paniolo.json.maxTokens`                  |
  | Findings of the Schematron rules                   | 10,000                                         | `paniolo.validation.maxFindings`          |
  | Document in the visualizer                         | 100 MiB                                        | `paniolo.visualizer.maxDocumentBytes` ¹   |
  | Validation report in the visualizer                | 64 MiB                                         | `paniolo.visualizer.maxReportBytes` ¹     |

  ¹ For `toHtml` and the command line; in a page of your own, set `inputLimits` of the module.

  An own Jackson mapper has the limits for JSON only if its factory is configured with `PanioloJson.configure`
  as well, see [size limits](paniolo-json/README.md#size-limits).
- **Findings that name a limit.** A PDF beyond a limit of the PDF/A check has the finding `PDFA-LIMIT` instead of
  `PDFA-PARSE`; new are `PANIOLO-PDF-SIZE` and, for the Schematron rules, `PANIOLO-FINDINGS`. All are `FATAL`.
  Review evaluations that name `PDFA-PARSE`. The findings of the XML schema now state a location, which was empty
  before.
- **JSON that has a property twice in an object** is rejected; before, the last value was used. This also applies to
  an own mapper with `PanioloJson.configure`. JSON written by Paniolo is not affected. Numbers of more than 64
  characters without exponent, and numbers with a huge exponent, are rejected as well.
- **Numbers instead of names in JSON**, such as `"country": 1`, are rejected; before, Paniolo read another country
  without a message. JSON written by Paniolo is not affected. If you have imported such JSON from other
  software, check the countries of the stored invoices. With `PanioloJson.configure`, this applies to all enums
  that your own mapper reads.
- **Error messages quote less of the document.** The messages of `PanioloJson.read` only name unknown properties
  and codes and invalid dates, those of `embedXml` and the Factur-X methods the rule or the location. Jackson's
  exception is no longer the cause of the `IllegalArgumentException`. Do not evaluate message texts or the cause.
- **`MustangInvoiceAdapter.toInvoice` refuses more invoices.** Payment means codes and texts that would be lost are
  now reported as `MappingLoss`: texts that differ between several credit transfers, and codes or texts of
  accounts next to a direct debit. Use `map` if you want to accept such losses. If the accounts that Mustang keeps
  at the recipient are those of the payee, state it with `recipientAccountsAsPayee(true)`.
- **`paniolo embed-xml` prints the findings without their texts.** Scripts that need the texts get them with
  `--report FILE`, as XML report.
- **`paniolo-pdfa` brings `paniolo-facturx` with it** as a runtime dependency. Do not exclude it: without it, the
  PDF/A check does not run. An own implementation of `FacturXSupport` is used before the PDF/A check only if
  it enforces the limits and returns `true` from `limitsPdfa()`.

### Added

- `Paniolo.MAX_PDF_BYTES`, `Paniolo.maxPdfBytes()`, and `Paniolo.MAX_FINDINGS` with the system properties
  `paniolo.pdf.maxBytes` and `paniolo.validation.maxFindings`, see below.
- `Paniolo.Builder.strictPdfTemplates(boolean)` and the CLI option `--strict-pdf-templates` for PDFs from
  others: a PDF into which XML is embedded must really conform to PDF/A, and so must the result; otherwise
  embedding fails. Needs `paniolo-pdfa`. By default, only the PDF/A declaration in the metadata is read, as
  before.
- `paniolo-json`: `JsonLimits`, `PanioloJson.create(JsonLimits)`, and
  `PanioloJson.configure(JsonFactoryBuilder, JsonLimits)` for own mappers, with the system properties
  `paniolo.json.maxBytes` and `paniolo.json.maxTokens`, see below.
- `paniolo-shared-model`: `ModelException`, an `IllegalArgumentException` that the checks of the model now
  throw. Its message is the same as before; `messageWithoutValues()` returns it without the values of the
  document, for logs.
- `ValidationMessage.toLogString()`, `ValidationMessage.withoutText()`, and `ValidationResult.withoutTexts()`:
  findings for logs and responses, with severity, rule, and location, but without the messages, which may
  quote the document. See [findings in logs](paniolo/docs/validation.md#findings-in-logs-and-responses).
- `FacturXSupport.checkBeforePdfa(byte[], AtomicLong)` and `FacturXSupport.MAX_PDFA_CONTENTS` for the limits
  that a PDF shares with the documents embedded in it.
- `ValidationResult.document()` with the new record `ValidatedDocument`: SHA-256 digest and size of the validated
  file, and for a PDF also of the XML in it that was validated. The XML report states them in the new optional
  element `document`.
- `paniolo-visualizer`: `trusted` as option of `load` and `loadReport`, the attribute `report-trusted`,
  `reportStatus`, and `PanioloVisualizer.toHtml(document, report, trusted, locale)`, see below.
- `paniolo-mustang`: `MustangInvoiceAdapter.Builder.recipientAccountsAsPayee(boolean)` states that the bank
  accounts that Mustang keeps at the recipient next to a direct debit are accounts of the payee, as after
  reading UBL. They are then mapped to BG-17 next to the direct debit, also if the debited account has the
  same IBAN. By default, the role is unknown: an account with the IBAN of the debited account is still taken as
  its copy, every other one is reported as `MappingLoss`. See the
  [README](paniolo-mustang/README.md#usage).
- `paniolo-mustang`: a payment means code or text of these accounts that differs from the direct debit, e.g. `42`
  next to `59`, is reported as `MappingLoss`, because an invoice has only one (BT-81, BT-82).
- `paniolo-visualizer`: the exported object `inputLimits` of the module, the error code `tooLarge`, and the
  system properties `paniolo.visualizer.maxDocumentBytes` and `paniolo.visualizer.maxReportBytes`, see below.

### Changed

- Documentation: repeat the complete performance study with Paniolo 2.0.1 and
  Mustangproject 2.27.0 (25 December 2026), measuring both official releases anew: 72 JMH
  measurement JVMs, 36 load JVMs, both corpus heaps and both large invoices. The fixed XML
  corpus and load bytes remain independent of current PDF extraction. Retain the 2.0.0
  Factur-X defaults and 20 MiB XML limit; comparable large runs explicitly use 256 MiB
  XML while keeping the 12 GiB heap and 300-s process limit. The 58.29 MiB invoice is
  valid in 20.316 s with that setting. Dated CSVs and earlier studies remain available.

- **A PDF may have up to 100 MiB** when it is read, validated, or used as visual document, from a byte
  array or a stream. A larger one is rejected with an `IllegalArgumentException` before it is parsed;
  the validation reports the new `FATAL` finding `PANIOLO-PDF-SIZE`, and `probe` returns an empty result.
  Set `paniolo.pdf.maxBytes` for larger PDFs. The limit also applies on the command line, in addition to
  `paniolo.cli.maxFileBytes`.
- **PDFs with active content are rejected** when XML is embedded into them (`toFacturX`, `embedXml`,
  `toOrderXPdf`, `toDespatchAdvicePdf`) and when a ZUGFeRD 1.0 PDF is migrated: JavaScript, actions that
  start by themselves, every action other than going to a place or a web address, XFA forms, and
  annotations with sound, video, or 3D. So far they were taken over into the result. The
  `IllegalArgumentException` names the content and its location. Reading and validating such PDFs does not
  change. See [PDFs from others](paniolo-facturx/README.md#pdfs-from-others).
- **JSON may have up to 100 MiB and 5,000,000 tokens** when it is read with `PanioloJson`, also on the command
  line. A larger document is rejected with an `IllegalArgumentException` while it is read. The limits belong to
  the instance; other users of Jackson in the application are not affected. An own mapper has them only if its
  factory is configured, too. See [size limits](paniolo-json/README.md#size-limits).
- **The visualizer reads documents of up to 100 MiB and validation reports of up to 64 MiB**, whatever way they
  are passed; a larger one ends with the error code `tooLarge`, and `PanioloVisualizer.toHtml` throws an
  `IllegalArgumentException`. A response is read up to the limit only, also without a stated length. See
  [limits](paniolo-visualizer/README.md#limits).
- Visualizer: a new document or report aborts the downloads of `src` and `report-src` that it replaces. If only
  the report of `load(document, {report})` cannot be read, the document is kept and shown with the next correct
  report; the call is still rejected.
- **The validation ends after 10,000 findings of the Schematron rules** (`paniolo.validation.maxFindings`),
  counted for all stylesheets of a rule set together, or when their texts have more than 1,000 characters
  for each finding allowed. The result is then invalid with the `FATAL` finding `PANIOLO-FINDINGS`, even
  if the findings listed are warnings, because the rules were not evaluated completely. Up to the limit,
  findings and their order do not change.
- `paniolo-json`: `PanioloJson.read` no longer quotes the JSON in its messages, so that names, bank
  accounts, or amounts of a document do not get into logs. The property path, line, and column stay;
  unknown property names, unknown codes, and invalid dates are still named, codes and dates with up to 40
  characters. Jackson's exception is no longer the cause of the `IllegalArgumentException`. The CLI option
  `--verbose` no longer shows the beginning of the JSON either.
  Violations of the model are named without values either, e.g.
  `Line ...: netUnitPrice must not be negative (BR-27)`, now with the property path, line, and column, and
  without the exception of the model as cause. Code that builds the model without JSON still gets the values.
- **The visualizer shows a verdict only for a report that belongs to the document and whose source the page
  confirms.** So far every report made the document appear as valid or invalid, also that of another invoice.
  Now the report must state the digest of the document, and the page must confirm its source with `trusted: true`,
  `report-trusted`, or the new argument of `toHtml`. Without it, "Valid" and "Invalid" no longer appear: the report is
  shown as loaded separately. Older reports, KoSIT reports, and SVRL state no such digest and give no verdict; a report
  of another file gives a warning. The report of a PDF must also state the digest of the XML that is shown, because
  other XML in the PDF may have been validated. A report with errors is never shown as valid, whatever its summary states. On
  the command line, `visualize --validate` shows a verdict, `visualize --report FILE` does not. See
  [validation reports](paniolo-visualizer/README.md#validation-reports).
- **`ValidationResult` has the additional component `document`.** The constructors remain; record patterns need
  the new component. Systems that check the XML report against `validation-report-1.xsd` need the current schema.
- **`paniolo-json` rejects a property that an object has twice**, also in an own mapper with
  `PanioloJson.configure`. So far the last value was used, while other software may use the first one. JSON
  that Paniolo wrote is not affected.
- **A PDF beyond a limit of the PDF/A check has the new `FATAL` finding `PDFA-LIMIT`** instead of
  `PDFA-PARSE`, which remains for PDFs that cannot be parsed. The conformance of such a PDF is unknown.
- `paniolo-pdfa` depends on `paniolo-facturx`, which checks the extent of a PDF before veraPDF reads it. A
  direct call of `PdfaSupport` without it returns the `FATAL` finding `PDFA-NOT-CHECKED`, and
  `paniolo.pdf.maxBytes` applies to direct calls as well.
- **Another implementation of `FacturXSupport` is used before the PDF/A check only if it enforces the limits** and
  returns `true` from the new method `limitsPdfa()`. So far the first one on the classpath was used, also if it
  checked nothing.
- **`paniolo embed-xml` prints the findings without their texts**, which may quote the invoice: severity, rule, and
  location, e.g. `FATAL BR-CO-10 at /rsm:CrossIndustryInvoice`. The new option `--report FILE` writes the complete
  XML report. It needs a file of its own: a path or link to the PDF or to a file that is read is refused, and
  both files are replaced only after both have been written completely, the PDF first. A new report can be read
  only by its owner, and a file that is replaced keeps its permissions.
- **The errors of `embedXml` and of the Factur-X methods no longer quote the document**, because they often end in a
  log: a wrong specification identifier (BT-24) is reported with the expected one and its position, another
  root element without its name, and a violation of PDF/A with `strictPdfTemplates` with rule and location.
- **A PDF that states an invalid PDF/A conformance level is rejected** when XML is embedded into it: only A, B, and U
  are allowed, U from PDF/A-2 on. So far any text got into the metadata of the result, which could be malformed. A
  PDF without a level is still taken as B.
- **XML larger than `paniolo.xml.maxBytes` is no longer embedded into a PDF**, neither by `Paniolo` nor by a direct
  call of `FacturXSupport`: it is rejected before the PDF is parsed, as by the command line. This includes XML that
  `toFacturX`, `toOrderXPdf`, `toDespatchAdvicePdf`, and `migrateZugferd1` write, for example with large supporting
  documents. So far the result was a PDF that Paniolo could not read.
- **At most 1,000 files with up to 100 MiB each and 256 MiB together can be embedded into a PDF at once**, the limits
  that already apply when they are read. More are rejected before the PDF is parsed or rendered, and `--attach` of
  the command line reads no further than that. The new class `PdfAttachmentLimits` has the values, and
  `PdfAttachment.size()` returns the size of a file without copying it.
- **The PDF/A check covers PDFs with attachments of more than 128 MiB together.** So far they had the `FATAL` finding
  `PDFA-LIMIT`, because each file counted for every entry that leads to it, although the check does not read it again
  for each of them. All contents of a PDF together may still expand to 512 MiB.
- **`paniolo-visualizer` hands out copies of the model and the report**, by the properties `model` and `report`, the
  results of `load` and `loadReport`, and the event `paniolo-load`. A page that changed them to change what is shown
  has to load another document instead.
- The findings of the XML schema state the path of the element as location, which was empty so far.
  `PANIOLO-RULES` states it if the location is known.
- Errors and messages of the Schematron rules are no longer printed to the error output by Saxon, because
  they may quote the document. The findings do not change.
- Numbers of more than 64 characters without exponent are rejected when JSON is read and when a model is
  written as XML, as they already were when XML is read. `1E+3` in JSON is still accepted.

- Build: `download-maven-plugin` 2.2.0 instead of 1.13.0, now with the group ID
  `io.github.download-maven-plugin`, and `maven-source-plugin` 3.5.0 instead of 3.4.0.
- Documentation: the examples of `embedXml` and `embed-xml` pass the PDF on only if the result is valid. An
  invalid result still contains the PDF, for examining the findings.

### Fixed

- `paniolo-mustang`: with several credit transfers, only the payment means text (BT-82) of the first one was mapped,
  and a different text of a further one was dropped. It is now reported as `MappingLoss`, as a different code
  already was.
- `paniolo-visualizer`: when `report-src` was removed or changed, the verdict of the previous report stayed until the
  next one was loaded, or for good. It now ends at once.
- The result of `validate`, `validateOrder`, `validateDespatchAdvice`, and `InvoiceValidator.validate` belongs to one
  copy of a `byte[]`, so an application that changes the array meanwhile no longer gets findings of mixed contents.
  The viewer copies its input as well.
- `paniolo-mustang`: an invoice that Mustang read from UBL with a delivery date, but without deliver-to address, was
  refused with a `NullPointerException` ("country"), because Mustang creates an empty ship-to party for it. It is
  now mapped with the delivery date, and a ship-to party with only a name or a location identifier with these
  values. The values of a deliver-to address without country are reported as `MappingLoss`.
- `Paniolo.read(InputStream)`, `read(InputStream, ReadMode)`, and `validate(InputStream)` read a PDF
  without a limit, so a stream without end used up the memory. They now stop one byte beyond
  `Paniolo.maxPdfBytes()`.
- A small PDF with many embedded PDF documents, whose contents expand to a lot each, kept `validate` and the
  PDF/A check busy for a long time: 20 seconds for 84 KB. The embedded documents now share the limits of the
  PDF.
- A document that violates a rule in very many places could use up the memory, because all findings were
  collected.
- `paniolo-json`: a number instead of a name, e.g. `"country": 1` or `"country": "1"`, was read as the position in
  the enum, so an invoice got another country (here Egypt) without a message. It is now rejected with
  `Unknown Country: 1`. The same applies to `AccountIdType`, `LineSubtype`, `PriceType`, and `OrderXProfile`, and to
  all enums that an own mapper with `PanioloJson.configure` reads. JSON that Paniolo wrote is not affected.
- A short number with a huge exponent, e.g. `8E+200000000` in JSON or in a model built in Java, kept
  reading, calculating, or writing an invoice busy for minutes or used up the memory. It is now rejected
  with an `IllegalArgumentException` at once.
- `paniolo-visualizer`: a PDF with several different invoices is no longer shown with one of them. The
  viewer reports the new error code `multipleInvoices`, as the Java API rejects such a PDF, also if a file
  has several names and only one of them is that of an invoice. Identical copies and other attachments are
  not affected.
- `paniolo-visualizer`: in a PDF that was saved incrementally, the viewer could show the invoice of an
  earlier revision. It now uses the last definition of an object.

## [2.0.1] - 2026-12-25

Patch release, mainly for performance: it removes extra work that 2.0.0 had added to reading invoices
from PDF, CII and UBL. It also corrects the mapping of Mustang invoices without delivery information
and with a direct debit. See the [API reference for 2.0.1](docs/api/2.0.1.md).

### Changed

- `Paniolo.extractXml(byte[])` and reading a PDF decode the embedded invoice once instead of twice if the
  PDF has only one invoice file. Since 2.0.0 it was also decoded to look for different invoices. PDFs
  with several different invoices are rejected as before.
- Reading CII looks up the price groups of a line once, and reading CII and UBL checks decimals without a
  regular expression. What is accepted and the result do not change.
- Documentation: repeat the complete performance study with Paniolo 2.0.0 and
  Mustangproject 2.27.0 (24 December 2026), measuring both official releases anew: 72 JMH
  measurement JVMs, 36 load JVMs, both corpus heaps and both large invoices. The fixed XML
  corpus and load bytes remain independent of current PDF extraction. Document the new
  Factur-X default and 20 MiB XML limit; comparable large runs explicitly use 256 MiB
  XML while keeping the 12 GiB heap and 300-s process limit. The 58.29 MiB invoice is
  valid in 20.324 s with that setting. Dated CSVs and earlier studies remain available.

### Fixed

- `paniolo-mustang`: a Mustang invoice with neither a delivery date nor a ship-to party, e.g. for
  services billed for a period, was refused with "Delivery information must not be empty". It is now
  mapped without delivery information (BG-13). Values of a ship-to party that has neither name nor
  street (`getShipToOrganisationID`, `getShipToZIP`, `getShipToLocation`, `getShipToCountry`) are
  reported as `MappingLoss`.
- `paniolo-mustang`: values next to a direct debit were dropped without a `MappingLoss`, so
  `toInvoice` accepted the invoice. Reported are now every further direct debit, and the bank accounts
  that Mustang's import keeps at the recipient (`TradeParty.getBankDetails`), except for the debited
  account itself. They are not mapped to accounts of the payee (BG-17), because Mustang does not state
  whose accounts they are.

## [2.0.0] - 2026-12-24

Makes Factur-X 1.10.0 (ZUGFeRD 2.6) the default, with ZUGFeRD 2.5 selectable, supports its prices
including VAT and its old and new prices, checks the profiles BASIC and EN 16931 against EN 16931 on
request, and reads documents more strictly, with documented limits. It is a major release because the
record `LineExtension` has new components and defaults change; see
[Migration to 2.0.0](CHANGELOG.md#migration-to-200) and the [API reference for 2.0.0](docs/api/2.0.0.md).

### Migration to 2.0.0

The artifacts, packages and class names are the same as in 1.6.0. Check these points before the update:

- **Constructor of `LineExtension`.** The record has three new components at the end
  (`grossUnitPriceInclVat`, `netUnitPriceInclVat`, `priceVariants`), so code that calls its
  constructor or uses it in a record pattern no longer compiles, and code compiled against 1.6.0 that
  calls the constructor fails at runtime. Use the builder of `LineExtension`, which does not change
  with new components, or add `null, null, List.of()`. `GrossPriceAdjustment` has the new component
  `amountInclVat`; its constructor of 1.6.0 stays, only record patterns have to be changed.
- **Factur-X 1.10.0 (ZUGFeRD 2.6) is the default** for validating Factur-X / ZUGFeRD and for writing
  the profile EXTENDED. XRechnung and UBL are not affected. If your receivers still check against
  ZUGFeRD 2.5, select it; this sets the writer and the rules:

  ```java
  Paniolo paniolo = Paniolo.builder().facturXVersion(FacturXVersion.ZUGFERD_2_5).build();
  ```

  With the new default:
  - Rule ids and severities of findings differ. Review every `AcceptancePolicy`, severity override and
    evaluation that names rule ids of 1.09.2, `SCHEMATRON-REPORT` or `SCHEMATRON-ASSERT`.
  - Documents can be rated differently. Some that were invalid because of a report without id are
    valid with a warning now. To keep rejecting BASIC and EN 16931 invoices that violate EN 16931,
    switch on [`en16931Check(true)`](paniolo/docs/validation.md#check-basic-and-en-16931-against-en-16931-as-well).
    A header tax other than VAT (`OtherTax`) is rejected by 1.10.0.
  - `InvoiceTotals.calculate` returns no VAT breakdown any more for a category that only EXTENDED
    lines of subtype INFORMATION or GROUP have.
  - The constants `VERSION`, `ZUGFERD`, `RELEASE` and `SHA256` of `FacturXRules` name 1.10.0; those of
    1.09.2 end with `_25`.
- **PDFs with several different invoices are not read any more.** `read`, `importInvoice` and
  `extractXml` end with an `IllegalArgumentException`; before, Paniolo took the invoice that the XMP
  metadata names. `validate` reports `FX-MULTIPLE-INVOICES` as before. Handle the exception and ask the
  sender for a PDF with one invoice, or pass the XML that applies to `read` on its own.
- **Amounts and quantities with an exponent (`1E3`) or more than 64 characters** are rejected when a
  document is read. An exponent was never valid in an invoice; `validate` reports a longer number as
  `PANIOLO-NUMBER-LENGTH`.
- **New limits.** They are far above usual invoices; the
  [system properties](README.md#document-sizes-and-system-properties) raise those that can be changed:

  | Limit                                     | Value                   | System property                                                              |
  |-------------------------------------------|-------------------------|------------------------------------------------------------------------------|
  | XML outside a PDF (before: none)          | 20 MiB                  | `paniolo.xml.maxBytes`                                                       |
  | Nesting of XML elements                   | 256 levels              | –                                                                            |
  | VAT breakdowns of a document to validate  | 200                     | `paniolo.validation.maxVatBreakdowns`, `paniolo.validation.maxVatComparisons` |
  | Nesting of EXTENDED sub-lines to validate | 100 levels              | –                                                                            |
  | Texts of a rendered PDF                   | 2,000,000 characters    | `paniolo.pdf.maxTextLength`                                                  |
  | Findings of the XML schema                | 1,000                   | –                                                                            |
  | Files the CLI reads, other than XML       | 512 MiB                 | `paniolo.cli.maxFileBytes`                                                   |

- **Stored JSON.** 2.0.0 reads the JSON of 1.6.0. The other way round, 1.6.0 rejects JSON of 2.0.0 that
  has a `LineExtension`, because it does not know `priceVariants`. Update all applications that read
  the same JSON before one of them writes with 2.0.0, and keep a backup if you may have to go back.
- **Text output of the CLI** shows control characters as Unicode escapes. Scripts that evaluate findings
  should use the JSON output.

### Added

- **EN 16931 rules for the Factur-X profiles BASIC and EN 16931.**
  `Paniolo.builder().en16931Check(true)` and the CLI option `--en16931-check` check CII of these
  profiles against the rules of EN 16931 in addition to those of the profile: in PDFs, as standalone
  BASIC XML, and with `validate(bytes, facturXProfile)`. Factur-X 1.10.0 rates some violations of
  EN 16931 as warnings, for example `currencyID` at a price (`FX-SCH-R-001746`), which EN 16931
  rejects (`CII-DT-031`). The findings of the profile stay as they are, those of EN 16931 are added
  with their own severity, and a rule of both is reported once. MINIMUM, BASIC WL and EXTENDED are not
  affected. Off by default; results do not change without it.
- **The Factur-X / ZUGFeRD release to write and validate for.**
  `Paniolo.builder().facturXVersion(FacturXVersion.ZUGFERD_2_5)` and the CLI option
  `--facturx-version ZUGFERD_2_5` select ZUGFeRD 2.5.2 / Factur-X 1.09.2 for receivers that still
  check against the older rules; the default is `ZUGFERD_2_6`. Unlike `facturXRules(Path)`, which
  replaces the rules only, the version also applies to the CII writer, so that an instance accepts what
  it writes. Only EXTENDED documents differ: for ZUGFeRD 2.5 the VAT category of a line of subtype
  INFORMATION or GROUP gets the VAT breakdown without amount that BR-FXEXT-E-01 of 1.09.2 and its
  siblings require (as up to 1.6.0), and the prices that 1.10.0 introduced (BT-X-619 to BT-X-624, old
  and new price groups) are rejected with an `IllegalArgumentException` instead of being written into a
  document that the schema of 1.09.2 does not accept.
- **Bundled resources and embedded components in the SBOMs.** The SBOMs listed Maven dependencies
  only. The release build now completes them (`scripts/release/sbom-inventory.py`, catalog
  `scripts/release/sbom-inventory.json`) with what the JARs bundle besides: the four JAXB components
  inside `jaxb-core` and `jaxb-impl` of the CLI (`jaxb-runtime`, `jaxb-core`, `txw2`,
  `istack-commons-runtime`) as components nested in the dependency that contains them, and the
  IBM Plex Sans fonts and the eleven rule archives as file components of the artifact (`paniolo-facturx`,
  `paniolo-rules`, `paniolo-cli`) with SHA-256, version, origin, copyright, license file and the license
  of each part of a mixed archive. `paniolo:bundled` marks what was found in the JAR; a library that
  only appears as a Maven dependency is not claimed as bundled. The build fails if a font or archive
  is not in the catalog, a SHA-256 differs, a catalog entry is missing from the JAR or an embedded
  component is not recorded, so a new or changed resource must be entered in the catalog. The release asset workflow builds with `mvn verify` (it
  stopped at `package`, which does not reach the inventory step), and `collect-release-files.sh` refuses
  the SBOMs of the CLI, the rules and Factur-X without it.
- **Prices including VAT of Factur-X 1.10.0 (EXTENDED).** `LineExtension.grossUnitPriceInclVat()`
  (BT-X-621), `netUnitPriceInclVat()` (BT-X-619) and `GrossPriceAdjustment.amountInclVat()` (BT-X-620
  for an allowance, BT-X-622 for a charge) keep the amounts including VAT of the price groups. The
  reader fills them, the writer states them with the tax type `VAT`, and the schema of 1.09.2 does not
  know them, so such a document is invalid under `FacturXRules.zugferd25()`. The existing constructor of
  `GrossPriceAdjustment` stays. Negative unit prices need no change: they were and are read and written.
  The calculation check reports a net price including VAT that is not the gross price including VAT
  minus the allowances plus the charges as `PANIOLO-CALC-PRICE-INCL-VAT`. A document of a seller in
  Germany (BT-40 `DE`) that states a price including VAT gets the warning `PANIOLO-PRICE-INCL-VAT-DE`,
  also without the calculation check: FeRD and the BMF letter do not release the prices including VAT
  for domestic invoices, so the use is at the risk of the seller. The document stays valid. The PDF
  layout and the viewer show the amounts in the detail text of the line.
- **Old and new price groups of Factur-X 1.10.0 (EXTENDED).** A line may state up to three gross and
  three net price groups: the applied price without price type code and an old (`AAL`) and a new
  (`AAK`) price. The applied prices stay the prices of the line (`InvoiceLine.grossPrice()` and
  `netUnitPrice()`; the reader no longer takes the first group but the one without type code). The
  further groups are kept in `LineExtension.priceVariants()` as `PriceVariant` with `PriceType`
  (`OLD`, `NEW`), amount, base quantity, amount including VAT and, for a gross price, its allowances
  and charges. Reader and writer state them; the schema of 1.09.2 allows one group only, so such a
  document is invalid under `FacturXRules.zugferd25()`. The PDF layout and the viewer show them in the detail text of the line, in German, English and French.

### Fixed

- `Paniolo.validate(...)` checks the size of a document earlier.
- `Paniolo.validate(byte[])` reports a PDF whose invoice file states no `AFRelationship` as
  `FX-AF-RELATIONSHIP`, and one whose invoice file cannot be read as `FX-NOT-READABLE`, instead of
  ending with an exception.
- `Paniolo.validate(...)` reports a document for whose values the rules cannot be evaluated, for example
  because an amount is stated twice, as `PANIOLO-RULES` instead of ending with an exception.
- `ValidationResult.toXml()`, `validate -f xml`, and `visualize --validate` write the report also for
  documents in XML 1.1 whose findings contain characters that XML 1.0 does not have. They are written as
  Unicode escapes.
- A UBL credit note whose payment terms end with a due date that is no day of the calendar can be read.
  The text stays in the payment terms, and the due date is empty.
- The PDF labelled the credit note type codes 81, 83, 296, 308, 420, 458 and 532 as an invoice: in
  French with the title "Facture" and "N° de facture", in German with "Rechnungsnummer" and
  "Rechnungsdatum", in English with "Invoice no.". They now get the credit note labels (French title:
  "Avoir"). The same applied to the debit note type codes 80, 84 and 527, which now get the debit note
  labels (French title: "Note de débit"). Only the display changes; code 81 is still written as a UBL
  `Invoice` (issue #77).
- The English descriptions of the type codes 532 ("Forwarder's credit note") and 553 ("Forwarder's
  invoice discrepancy report") contained the control characters U+0080 and U+0099 after the
  apostrophe. `InvoiceTypeCode.getDescription()` and `toString()` returned them, the title in the
  metadata of the English PDF contained them and the title on the page showed spaces instead. They are
  removed, and a test checks all localized descriptions for control characters (issue #79).
- The SBOMs (`*-cyclonedx.json`) of the CLI and of the PDF/A module named `BSD-4-Clause` for
  `net.java.dev.stax-utils:stax-utils:20070216`. The POM of the library only says "BSD", which the SBOM
  plugin resolved to the wrong identifier. The classes and the shipped text
  (`META-INF/licenses/stax-utils-BSD-3-Clause.txt`) carry the BSD-3-Clause terms, so the release build
  now sets `BSD-3-Clause` for this component and fails if the correction does not apply.
  `LicenseNoticesIT` checks the SBOM when it was built.
- Lenient reading (`ReadMode.LENIENT`, `LENIENT_KEEP_LINES`) of a line whose EXTENDED gross price
  adjustment states an amount below zero, as the FNFE example `Avoir_FR_type380_EN16931.pdf` does
  with -0.45: the read failed with "gross price adjustment amount must not be negative". The model
  keeps these amounts per unit and not negative, and the sign does not say whether an allowance or
  a charge was meant, so lenient reading now drops the gross price adjustments of the line, keeps
  the stated gross and net price, and reports it with the new warning
  `ReadWarning.GROSS_PRICE_ADJUSTMENT` (`READ-GROSS-PRICE-ADJUSTMENT`). Strict reading still rejects
  the line, and the message names the line and the amount.
- **`paniolo-mustang` keeps the base amount of cash discounts.** Mustangproject 2.27.0 does not write
  the base amount (`BASISBETRAG`) into the XRechnung text of a cash discount, so the adapter dropped a
  partial base without a `MappingLoss` and a strict mapping accepted it as lossless. The base amount
  is now read from the cash discount object itself, also from a non-public subclass. A base amount
  that cannot be assigned to exactly one discount, contradicts the text, has more than two decimals
  or cannot be read is reported as `MappingLoss`.
- **`paniolo-mustang` writes a cash discount of the payment terms text and the list once.** Mustang's
  import of an XRechnung keeps the `#SKONTO#` lines in the payment terms description and adds them
  to `getCashDiscounts()` as well. The adapter took over both, so the written invoice stated each cash
  discount twice, `map()` reported no loss and a strict mapping accepted it; every further migration
  round doubled the cash discounts (1, 2, 4). The `#SKONTO#` lines of the description now become
  `Invoice.cashDiscounts` and are paired one to one with the equal entries of the list (same days,
  percentage and base amount, or no base amount where the line has one, as Mustang's import does not
  read it). Equal entries stated more often in the list or in the text stay as often as stated, other
  days, percentages or base amounts stay separate. A line that names a cash discount but is not
  readable as one (not on its own line, not of the BR-DE-18 form) stays in the text and is reported
  as `MappingLoss` with the line, as is a list entry whose text (`getAsXRechnung`) states no cash
  discount.
- **`paniolo-mustang` maps products without VAT rate.** `map()` and `toInvoice()` ended with
  `NullPointerException: tax rate` for a Mustang product without VAT rate, for example one created
  with `new Product(name, description, unit)`. The adapter now follows Mustang's export: category Z,
  which Mustang gives such a product, gets the rate 0 in every profile, and a GROUP or INFORMATION
  line of the target profile EXTENDED with another category has no VAT of its own. An exemption reason
  of such a line is reported as `MappingLoss`. Any other line without rate is rejected with an
  `IllegalArgumentException` that names the line and the category.

### Changed

- **Reading documents follows the specifications more strictly.** Amounts and quantities must have the
  form of `xs:decimal`, and a PDF must contain exactly one unambiguous invoice. This also applies to
  older PDFs that contain the invoice in two formats, as ZUGFeRD 1.0 and as Factur-X (for example some
  written by Mustangproject 1.5 and 1.6): reading them ends with an `IllegalArgumentException`. The
  class documentation of `Paniolo` describes the supported documents.
- **The maximum size of an XML document is configurable.** The default is 20 MiB; the system property
  `paniolo.xml.maxBytes` (`Paniolo.MAX_XML_BYTES`) changes it, and `Paniolo.maxXmlBytes()` returns the
  value in effect. Set a higher value to process larger invoices.
- **The length of the texts in a visual document is configurable.** `toPdf` and the methods based on it
  render documents whose texts have at most 2,000,000 characters together, about 300 pages, and reject
  longer ones with an `IllegalArgumentException` instead of shortening them. The system property
  `paniolo.pdf.maxTextLength` (`Paniolo.MAX_PDF_TEXT_LENGTH`) changes the limit, and
  `Paniolo.maxPdfTextLength()` returns the value in effect. The details of the sender must fit into the
  page footer. Reading and validating are not affected.
- **Documents of an unusual size are reported in more cases.** The class documentation of `Paniolo`
  lists the supported sizes, all far above those of usual invoices. The number of VAT breakdowns can be
  configured with the system properties `paniolo.validation.maxVatBreakdowns` and
  `paniolo.validation.maxVatComparisons` (`Paniolo.MAX_VAT_BREAKDOWNS`, `Paniolo.MAX_VAT_COMPARISONS`).
- **The number of findings is limited.** The check against the XML schema ends after 1,000 findings,
  and `toReportPdf` shows at most 1,000 findings, chosen by severity. The result and the report say so.
- The validation has the new finding ids `PANIOLO-NUMBER-LENGTH`, `PANIOLO-VAT-BREAKDOWNS`,
  `PANIOLO-LINE-DEPTH`, `PANIOLO-FINDINGS`, `PANIOLO-RULES`, `PDFA-MEMORY`, and `FX-NOT-READABLE`; the class
  documentation of `Paniolo` and the README of `paniolo-facturx` describe them.
- The PDF/A check covers the fonts and the structure of a PDF, and PDFs embedded in PDF/A-1 and PDF/A-2
  documents, before the rules run. Documents of an unusual extent are reported as `PDFA-PARSE`.
- The viewer (`paniolo-visualizer`) reads damaged PDFs faster and names more documents of an unusual
  extent: a hierarchy of more than 100 levels of lines ends with `lineHierarchy`. Numbers of more than
  64 characters are shown as they are in the document.
- Invoices of the profile EXTENDED with many sub-lines are validated faster; the findings stay the same.
- ZUGFeRD 1.0 invoices are validated much faster, in particular those with many lines; the findings stay
  the same.
- **The CLI reads files up to a configurable size.** Files and standard input are read up to the limit
  only: XML up to `paniolo.xml.maxBytes` (20 MiB), every other file up to the new system property
  `paniolo.cli.maxFileBytes` (512 MiB), including the list of `--expectations`. `visualize` and `embed-xml` report larger XML with exit code `3`
  and write no file. `inventory` reads XML with the same reader settings as the library.
- The CLI shows control characters in its text output as Unicode escapes. Other characters, documents, and
  the content of JSON stay the same.
- The PDF layout wraps very long words faster; the lines stay the same.
- The SPI `FacturXSupport` has the new default methods `extractForValidation` and `checkBeforePdfa`;
  existing implementations need no change.
- **`paniolo-mustang` is built and tested against Mustangproject 2.27.0** (before: 2.26.0). The
  getters that 2.27.0 added and the adapter already mapped by reflection (`getAccountingReference`,
  `getTaxPointDate`, `getIndustryAssignedID`, `getProprietaryID`) are now part of the known release
  getters; the mapping itself is unchanged. The tests of these getters run against the real
  classes of 2.27.0. Mustang 2.26.0 still works (the four getters are read by reflection and are simply absent); with
  it, only the two getter-list tests of the test matrix fail, because they expect the 2.27.0 getters.

- **Factur-X 1.10.0 (ZUGFeRD 2.6) is the default.** `Paniolo.create()`, `FacturXRules.bundle()` and
  the `paniolo-rules` constants `VERSION`, `ZUGFERD`, `RELEASE` and `SHA256` now name ZUGFeRD 2.6.0 /
  Factur-X 1.10.0 (released 2026-12-08, effective 2027-01-04; new constant `EFFECTIVE`). The previous
  release 2.5.2 / 1.09.2 stays packaged and is selected with
  `Paniolo.builder().facturXVersion(FacturXVersion.ZUGFERD_2_5)`, its rules alone with the new
  `FacturXRules.zugferd25()` (constants `VERSION_25`, `ZUGFERD_25`,
  `RELEASE_25`, `SHA256_25`). `FacturXRules.zugferd26()` and the constants `*_26` stay and equal the
  default. The release is always chosen explicitly: the documents of both releases state the same
  specification identifier and XMP version, and 2.6 is backward compatible, so a document does not
  show which release it follows. The Factur-X XML of the writer is checked against 1.10.0 by default.
  Rule ids and severities of findings change with the default (for example `BR-AF-*`/`BR-AG-*` to
  `BR-IG-*`/`BR-IP-*`, findings without id of 1.09.2 get official ids `FX-SCH-R-…` with the severity
  warning); a policy or severity override written with ids of 1.09.2 has to be reviewed, or the
  instance built with `FacturXRules.zugferd25()`. See the
  [validation guide](paniolo/docs/validation.md#factur-x-1100-zugferd-26).
  Two documents that Paniolo writes or reads are valid only with the rules of 2.5.2: BR-47 and
  BR-48 of 1.10.0 accept VAT breakdowns only, so a header tax of another type (for example
  insurance tax AAM, `OtherTax`) is rejected. Check such documents with
  `FacturXRules.zugferd25()`.
  The corrected BR-FXEXT-E-01 of 1.10.0 and its siblings reject a VAT breakdown that only an
  EXTENDED line of subtype INFORMATION or GROUP justifies, which 1.09.2 required. The writer and
  the calculated totals (`InvoiceTotals.calculate`) follow 1.10.0: such a line gives no VAT
  breakdown without amount any more. The written document is valid with 1.10.0 and rejected by
  1.09.2 (BR-FXEXT-E-01), unless the instance is built for `FacturXVersion.ZUGFERD_2_5`.
  BR-CO-03 of 1.10.0 also tests the whole document instead of each VAT breakdown: a document with
  `DueDateTypeCode` in one breakdown and `TaxPointDate` in another is rejected, as is the Mustang
  example `EXTENDED_comprehensive.xml`.
  The invoice corpus baseline is now that of 1.10.0: 12 documents that 1.09.2 rejected because of
  Schematron reports without id are valid (the reports are warnings with official ids `FX-SCH-R-…`
  in 1.10.0), and one is rejected.
- Documentation: repeat the complete performance study with the official Paniolo 1.6.0 and
  Mustangproject 2.27.0 releases (11 December 2026). Both libraries are measured anew on the
  unchanged inputs: 72 JMH measurement JVMs, 36 load JVMs, both corpus heaps and both large
  invoices. Dated CSVs, release/SNAPSHOT history and the native API correctness controls accompany
  the results. The 58.29 MiB invoice is valid in 20.324 s with Paniolo.
- Documentation: the README has the new section "Document sizes and system properties", and the
  validation guide lists the finding identifiers of Paniolo. The READMEs, the guides and the JavaDoc
  describe the Factur-X / ZUGFeRD version, the prices of Factur-X 1.10.0, the PDFs that can be read,
  and how compiled rules are kept, and are shorter in several places.
- The workflow that deletes old workflow runs now also runs once a month (on the 1st) instead of only when
  started by hand. It deletes the completed runs older than 30 days and keeps the 6 newest of them for
  each workflow. Release assets are not affected.

## [1.6.0] - 2026-12-11

Adds Factur-X 1.10.0 (ZUGFeRD 2.6) as a selectable rule release with the effective net price of
EXTENDED lines, validates very large invoices much faster, gives Schematron findings without id a
rule ID and reads EXTENDED parties without postal address. See the
[API reference for 1.6.0](docs/api/1.6.0.md).

### Added

- `LineExtension.effectiveNetUnitPrice` and `effectiveNetPriceBaseQuantity`: the effective net
  price of an EXTENDED line (BT-X-623, BT-X-624) of Factur-X 1.10.0 (ZUGFeRD 2.6). The reader fills
  them, the writer states `EffectiveNetProductTradePrice`, and the PDF and the visualizer show it;
  only the rules of 1.10.0 (`FacturXRules.zugferd26()`) accept the element, the default rules of
  1.09.2 reject it.
- `ValidationMessage.RULE_SCHEMATRON_ASSERT` and `RULE_SCHEMATRON_REPORT`: the rule identifiers
  of a Schematron finding that the rule file states without an id.
- Invoice corpus: 218 further unchanged files from the public ZUGFeRD corpus (ZUGFeRD 1.0 and 2
  PDFs and XML from several vendors, the XRechnung samples in FX, CII and UBL, and their upstream
  `fail` examples) with reviewed expectations in the manifest, the PDF/A expectations, and the
  fidelity exceptions. The corpus now has 386 files: 280 pass, 106 are rejected, and 4 valid files
  cannot be read into the model. The fidelity check leaves out ZUGFeRD 1.0, which is no
  EN 16931 invoice. It found that attachments of invoice lines (EXTENDED) are not carried into the
  model; this is recorded as a known exception. The corpus is test material and no part of the
  library.
- `paniolo-mustang` maps the proprietary account number of a credit transfer
  (`IZUGFeRDTradeSettlementPayment.getProprietaryID`, Mustang 2.27 and later, read by reflection) to
  `CreditTransfer.proprietary(...)`. An invoice whose account has only a proprietary number was
  refused before (BR-61, no account); CII export and reading back keep the value. If the source
  states an IBAN as well, the IBAN is used and the proprietary number is reported as `MappingLoss`
  with its original value. The adapter is still built for Mustang 2.26.0 and is now also checked
  with 2.27.0.

### Changed

- **Factur-X 1.10.0 (ZUGFeRD 2.6) selectable.** `paniolo-rules` packages the official rules of
  ZUGFeRD 2.6.0 / Factur-X 1.10.0 (released 2026-12-08, effective 2027-01-04) as a second release:
  `Paniolo.builder().facturXRules(FacturXRules.zugferd26())`. The default does not change:
  `Paniolo.create()` and `FacturXRules.bundle()` keep using 1.09.2, with their rule ids and severities.
  Several rule ids differ in 1.10.0 (for example `BR-AF-*`/`BR-AG-*` to `BR-IG-*`/`BR-IP-*`,
  `BR-FXEXT-S08b` to `BR-FXEXT-S-08b`), the reports state official ids `FX-SCH-R-…` with the flag
  `warning`, and the flag `fatal` is reported as `FATAL`; a policy or severity override with old ids
  has to be reviewed before the release is changed. The tests check all five profiles with the
  examples of the official package, faulty documents, overrides by id, and the fallback group id of
  1.09.2. See the [validation guide](paniolo/docs/validation.md#factur-x-1100-zugferd-26).
- **Fixed names as automatic modules.** The library JARs (`paniolo`, `paniolo-shared-model`,
  `paniolo-rules`, `paniolo-facturx`, `paniolo-pdfa`, `paniolo-json`, `paniolo-visualizer`,
  `paniolo-mustang`) now state `Automatic-Module-Name` in the manifest. The names are those that
  the released JARs got from their file names (`paniolo`, `paniolo.shared.model`, `paniolo.rules`,
  `paniolo.facturx`, `paniolo.pdfa`, `paniolo.json`, `paniolo.visualizer`, `paniolo.mustang`), so
  no `requires` clause changes; snapshot JARs and renamed JARs get the same names.
- **Validation of very large invoices is much faster.** The official Schematron stylesheets repeat
  document-wide paths such as `//rsm:SupplyChainTradeTransaction/ram:ApplicableHeaderTradeSettlement/…`
  in the rule of every invoice line, and in CII the header follows all lines, so the time grew with
  the square of the number of lines. Paniolo now evaluates these paths once per document before it
  compiles the stylesheets, and does the same for the period rules PEPPOL-EN16931-R110 and R111
  (the invoice period looked up from every line period, and the period predicates of the
  patterns). A test or select expression that loops over a path from the document root and does
  not depend on the context node (the rule BR-FXEXT-08 of Factur-X EXTENDED) is evaluated once as
  well. Rules, messages, severities, locations and their order are unchanged. For the
  58.29 MiB invoice with 63,404 lines, the round trip (validate, read, write CII, validate) takes
  18 s instead of 296 s, and validating a CII with an invoice period and 63,404 line periods takes
  8.5 to 9.2 s instead of 323 s; a Factur-X EXTENDED invoice with 63,404 lines takes 37 s instead
  of 237 s. The figures are workstation measurements; see the
  [performance comparison](docs/performance-comparison.md#xslt-optimization-on-10-december-2026).
- The invoice PDF shows the despatch advice reference (BT-16) in the document data next to the
  purchase order, as "Lieferschein", "Delivery note" or "Bon de livraison", and no longer in the
  references. The customer number and the purchase order number were already shown there.
- The invoice PDF shows the due date once, in the document data next to the invoice number and
  date, and no longer repeats it in the payment section.
- Documentation: an invoice without `delivery(...)` still gets one empty
  `ram:ApplicableHeaderTradeDelivery` in CII, because the schema requires the element. For services
  billed for a period, the invoicing period replaces the delivery date, and no date is derived from
  it. A validator that forbids empty elements (PEPPOL-EN16931-R008) reports this element; the
  behavior is now fixed by a test (#58).
- Documentation: repeat the performance study with `HEAD-SNAPSHOT` at commit `dda4c4a`
  (10 December 2026), retaining Mustangproject 2.26.0 results from 9 December. The same input
  bytes, native drivers and limits cover 36 fresh Paniolo JMH JVMs, 20 load JVMs, the corpus
  and both very large invoices. The 58.29 MiB round trip completes in 19.834 s.
  Dated SNAPSHOT CSVs and the comparison with 1.5.0 accompany the results; the release study,
  timeout recheck, phase diagnosis and three optimization runs remain separate.

### Fixed

- A valid Factur-X EXTENDED invoice was refused on reading if a party of a line (deliver-to,
  ultimate deliver-to, manufacturer) or of the document (sales agent, buyer agent, buyer's tax
  representative, product end user, ship-from, ultimate deliver-to, invoicer, invoicee, payer) had a
  name and identifier but no postal address, which the schema allows. The model no longer requires
  an address for these parties; the rules of the profile are checked by validation. The header
  deliver-to party and the identifiers of the lines stay separate.
- A Schematron assert or report without an id in the rule file (the "not used in the given context"
  reports of the Factur-X rules and the asserts of the ZUGFeRD 1.0 rules) produced a
  `ValidationMessage` with an empty `ruleId`, which could neither be filtered nor given a severity in
  `severityOverrides`. It now has `SCHEMATRON-REPORT` or `SCHEMATRON-ASSERT`. Severity and validity
  are unchanged.

## [1.5.0] - 2026-12-09

Adds the representatives of the seller, e.g. the managing directors, to `Party` and shows them in
the PDF footer. See the [API reference for 1.5.0](docs/api/1.5.0.md).

### Added

- `Party` takes the representatives of the seller, e.g. the managing directors of a GmbH, as a list
  (`representatives`, builder `addRepresentative(...)`) with an optional label
  (`representativesLabel`, e.g. "Vorstand"). The PDF footer shows them as "Geschäftsführer: …",
  "Managing director(s): …" or "Gérant(s): …" by language, and only if the list has names. The
  XML does not carry them. The constructors without the new components stay as they are.

### Changed

- Documentation: repeat the performance comparison with Mustangproject 2.26.0 using Paniolo 1.4.0
  on the same inputs. Update the measurements, corpus results and comparison with Paniolo 1.3.0.
- Documentation: the PDF layout guide states that the delivery date (BT-72) is shown only if it is
  set, so an invoice without it, e.g. for intangible products or usage fees, shows no delivery date.

## [1.4.0] - 2026-12-06

Shows the VAT point basis (BT-8) in the PDF and the viewer, writes the buyer description
(BT-X-334) of the Factur-X EXTENDED profiles and titles credit notes correctly in the PDF and the
viewer. The API is unchanged. See the [API reference for 1.4.0](docs/api/1.4.0.md).

### Added

- The PDF and the viewer show the VAT point basis (BT-8) by its meaning: invoice date, delivery date
  or payment date, labelled "Steuerzeitpunkt", "Tax point basis" and "Exigibilité de la TVA". The
  CII codes of UNTDID 2475 (5, 29, 72) and the UBL codes of UNTDID 2005 (3, 35, 432) give the same
  text. The viewer now also reads the tax point date (BT-7) of a CII document.

### Changed

- Documentation: the README, the CII and UBL guides, the viewer README and the Javadoc of `Party`
  describe the buyer description (BT-X-334, EXTENDED profiles only), code 81 (written as Invoice),
  and the display of the VAT point basis (BT-8) and of the credit note titles in the PDF.
- The workflow that updates the OWASP database image now runs once a week (Sunday) instead of every
  night and enables auto-merge on its pull request, so the new digest reaches dev once the build,
  including the owasp scan, is green. Auto-merge is only enabled when dev has a required status
  check; otherwise the pull request stays open for a manual merge. A red build also leaves it
  open, and a new workflow then opens an issue (or comments on the open one) so the failure does
  not go unnoticed.
- The README now states the versioning policy (Semantic Versioning, patch, minor and major
  releases, no fixed release calendar) in the section "Releases and security".
- The [performance comparison](docs/performance-comparison.md) with Mustangproject 2.26.0 is repeated
  with Paniolo 1.3.0 on the same inputs; its raw data and the comparison with the previous release
  (now 1.2.0) are replaced. Eight separate instances with a 512 MiB heap are no longer a limit.

### Fixed

- CI: the step "Extract Maven project version" of the deploy job prints the Maven error when it fails
  (before, the error was swallowed by the command substitution and only "exit code 1" showed up) and
  retries downloads from Maven Central.
- The CII writer rejected the buyer description (BT-X-334, `ram:BuyerTradeParty/ram:Description`,
  `Party.additionalLegalInformation()` of the buyer) in every profile, so a valid Factur-X EXTENDED
  invoice that the reader had accepted could not be written again (Mustang issue #1331). It is now
  written in the profiles EXTENDED and EXTENDED-CTC-FR. Outside them it is still rejected, as is the
  national tax number of the buyer (BR-FXEXT-03) in every profile.
- The PDF titled the credit note type codes 262, 396, 502 and 503 as an invoice ("Invoice",
  "Rechnung", "Facture") with an invoice number label. They now get a credit note title and number
  label in German, English and French (French: "Avoir"). Only the display changes.
- The viewer showed a CII document with the type code 502 or 503 as an invoice, although the UBL
  counterpart and the core model treat them as credit notes. It now recognises both as credit notes
  in every language.

## [1.3.0] - 2026-11-29

Shares the compiled validators of the packaged rules between all `Paniolo` instances of a class
loader, adds `Paniolo.validatorCacheCapacity()` and `Paniolo.validatorCompilationLimit()` and
compiles rule sets faster. See the [API reference for 1.3.0](docs/api/1.3.0.md).

### Fixed

- Several separately built `Paniolo` instances with the same configuration each compiled and held
  their own copy of the rules. With eight instances and a 512 MiB heap, the JVM kept reclaiming the
  softly held copies and the instances spent nearly all their time compiling the same rules again:
  about 80 instead of more than 3,500 validations per second, with a 95th percentile of about
  780 ms. The validators of the packaged rules are now shared by all instances of a class loader,
  compiled once and held strongly up to a capacity; the same load reaches about 3,850 validations
  per second, as fast as one shared instance.

### Added

- `Paniolo.validatorCacheCapacity()` and the system property `paniolo.validatorCache.capacity`:
  the number of compiled validators of the packaged rules all instances hold together; by default
  one per 64 MiB of maximum heap, at least 4 and at most 32. Validators beyond the capacity are
  dropped least recently used first, referenced softly and taken back while the heap has room.
- `Paniolo.validatorCompilationLimit()` and the system property
  `paniolo.validatorCache.compilationLimit`: the number of different validators compiled at the same
  time, by default 1, so the temporary heap of several compilations does not add up. Requests for
  the same validator wait for one compilation; validation itself is not limited.
- Tests for the shared cache (`SharedCacheTest`, `SharedValidatorsTest`): one compilation per
  validator for eight cold instances, failed compilations, the compilation limit, nested requests,
  eviction, separation of severity modes, rule statistics and configured rules, XRechnung revisions
  validated in parallel, equally named rule directories with different rules, 1,000 discarded
  instances, and that the cache does not keep instances, results or reports reachable.

### Changed

- Validators of rules configured with the builder (`rules(Path)`, `facturXRules(Path)`,
  `extendedCtcFrRules(Path)`, `orderXRules(Path)`, `despatchAdviceRules(Path)`) are still compiled
  per instance and held softly; only the packaged rules are shared.
- Compiling a rule set is faster: the unused `svrl:fired-rule` elements are now removed from a
  Schematron stylesheet in one pass instead of one by one from a live node list, which walked the
  stylesheet again after every removal. For the Factur-X EXTENDED rules (about 1,000 elements) this
  step takes about 2 ms instead of 170 ms, and the whole compilation about 810 ms instead of 940 ms;
  Factur-X EN 16931 about 500 ms instead of 540 ms. The compiled rules are unchanged
  (`StreamlineTest` compares the prepared stylesheets of every packaged rule set with the earlier
  result).

## [1.2.0] - 2026-11-29

Keeps the original severities of the EN 16931 rules for documents that do not state XRechnung,
adds `ValidationProfile.withoutSeverityOverrides()` and attests the SBOMs of a release. See the
[API reference for 1.2.0](docs/api/1.2.0.md).

### Fixed

- A document that states only EN 16931 (BT-24 `urn:cen.eu:en16931:2017`) was checked with the
  severity overrides of the XRechnung scenario, so EN 16931 rules changed their severity: `CII-SR-465`
  was an error instead of a warning and rejected valid invoices, and `BR-CL-21` was weakened and let
  invalid invoices pass. `validate(byte[])`, `validate(String)`, `validate(InputStream)` and
  `validate(byte[], ValidationProfile.Syntax)` now keep the original severities of the EN 16931 rules for
  a document that does not state XRechnung. The XRechnung rules still report their findings as
  information; documents that state XRechnung keep the official scenarios and overrides. The CLI
  command `validate` is affected the same way.

### Added

- `ValidationProfile.withoutSeverityOverrides()` returns a profile with the original severities of
  its rules, without the severity overrides of a scenario (for example the `customLevel` entries of
  XRechnung). The facade uses it for documents that do not state XRechnung; use it with
  `InvoiceValidator` to run the rules of a CIUS on a document that does not state it.
- Regression tests (`PlainEn16931SeverityTest`) with four control invoices for `CII-SR-465` and
  `BR-CL-21` in CII and UBL.

### Changed

- The SBOMs (`*-cyclonedx.json`) of a release now carry a build provenance attestation like the
  JARs, and the release dry-run checks that every module and the parent produce a valid CycloneDX
  SBOM before anything is deployed.

## [1.1.0] - 2026-11-27

Reads the structured due date of UBL documents, holds compiled validators softly so
that small heaps are sufficient, and adds a performance comparison and a heap sizing guide. See the
[API reference for 1.1.0](docs/api/1.1.0.md).

### Added

- Measured [performance comparison](docs/performance-comparison.md) of Paniolo 1.1.0 (with the figures of
  1.0.1 for reference) and Mustangproject 2.26.0 with raw data, linked from the README and the feature comparison; it is also part of the
  web-site.
- README section [memory and heap sizing](README.md#memory-and-heap-sizing): what the compiled rules
  cost, and a recommended configuration.

### Fixed

- Compiled validators are held softly. Each validation profile (for example ZUGFeRD 1, the XRechnung
  scenarios or a Factur-X level) is compiled on first use and occupies 15 to 140 MiB; before, an
  instance kept all of them, which needed a larger heap for many different profiles. When the heap
  runs short, the JVM now reclaims validators that are not in use, and they are compiled again on
  their next use, which takes 0.4 to 4 seconds. Results do not change. Reuse one `Paniolo` instance
  and size the heap for the profiles you use.
- The UBL reader ignored the structured due date `PaymentTerms/PaymentDueDate` of invoices and
  credit notes: a valid document (the official rule `UBL-CR-463` only warns) was imported with
  `dueDate() == null` and without any message. The date is now read in all read modes. Stated twice
  with different dates (the header `DueDate`, the `PaymentDueDate`, or the date in the payment terms
  text that the writer uses for credit notes), strict reading rejects the document and lenient
  reading keeps the first of them in this order and reports the other one with the new warning code
  `READ-DUE-DATE`. The writer and the validation rules are unchanged.

## [1.0.1] - 2026-11-26

Patch release: stricter and more transparent reading of stated amounts, documented sizes for PDF
attachments, and corrections in the UBL, CII and ZUGFeRD 1.0 readers. See the
[API reference for 1.0.1](docs/api/1.0.1.md).

### Fixed

- The UBL reader recognised the tax scheme `VAT` of a `PartyTaxScheme` only in capitals. With `vat`
  or `Vat` (valid in EN 16931, whose UBL model rules compare in upper case) the VAT identifier of a
  seller was read as its tax number, a real tax number in a further entry was dropped, and the VAT
  identifier of a buyer was lost, all without a message; a CII export then lacked the VAT
  identifier (`BR-CO-26`). The scheme is now compared ignoring case, also for the tax category
  check. The values of the identifiers are unchanged.
- A stated line amount (BT-131) was accepted if it differed from quantity x net price by no more
  than half a cent per unit of quantity, whatever the decimals of the price. A price stated with
  four or five decimals is not rounded to cents, so a document could carry a line amount that no
  rounding of the price explains (for example 20 x 2.7700 stated as 55.46, or a difference of more
  than 4,000 for a quantity of 800,000 at a price of 0.01146) without any message. The tolerance now
  is half a unit of the last stated decimal of the price (at least half a cent) per unit of
  quantity, plus half a cent for the amount. A price in cents explains as much as before; a more
  precise price explains less, and the strict mode rejects the line, while the lenient mode
  recalculates the net price and reports `READ-LINE-NET-PRICE` as for every other deviating line.
- A stated line amount that the rounding of the price explains, but that differs from quantity x
  net price, is now listed in `ReadResult.deviations()` as BT-131 with the line, the stated amount
  and the calculated amount. Before, such a line was accepted without a trace. The amount and the
  price of the line stay as stated; `isExact()` is unchanged (no warning).
- The CII and ZUGFeRD 1.0 readers dropped the scheme of a payee identifier (BT-60-1) and of the
  deliver-to location identifier (BT-71-1) written as `ram:ID schemeID="…"`. The scheme is now
  kept. The scheme `SEPA`, which the model reserves for the creditor identifier, is still not
  kept on a payee, but is now reported as `READ-IDENTIFIER`.
- The ZUGFeRD 1.0 reader read the deliver-to location identifier (BT-71) only from `ram:ID`. It now
  also reads `ram:GlobalID` with its scheme and reports a second identifier as `READ-IDENTIFIER`,
  as the CII reader does.
- The ZUGFeRD 1.0 reader lost the further identifiers of a party (for example a global identifier
  next to `ram:ID`) when it took the party over into a profile other than EXTENDED.
- The warning for a dropped VAT identifier or tax number now also covers the EXTENDED line parties
  (manufacturer, item seller, ship-to, ultimate ship-to).
- The message for an unsupported VAT category, and the JavaDoc of `TaxCategory`, claimed that
  EN 16931 knows only the categories S, Z, E, AE, K, G, O, L and M. The EN 16931 code list also
  contains B (Italian split payment). The message now says that Paniolo does not implement the
  category; the reader still rejects it and does not map it to another category.
- The CII reader dropped the scheme of a party identifier written as `ram:ID schemeID="…"` (seller
  or buyer, BT-29-1 / BT-46-1, also further identifiers), which the CII schema and the XRechnung
  extension (BR-DEX-05) allow. The scheme is now kept in the model; the normal export writes the
  qualified identifier as `ram:GlobalID` with its scheme.
- The CII and ZUGFeRD 1.0 readers kept only the last of several different VAT identifiers or tax
  numbers of a party without a message, because the model has one of each. The identifier not kept
  is now reported as `READ-IDENTIFIER` in both read modes, with the party path and the scheme. The
  kept value is unchanged; the same value stated twice and empty repetitions are not reported.
- The CLI reported success when standard output could not be written, for example after a closed
  pipe, because a print stream keeps a failed write instead of throwing it. A failed write or flush
  of standard output now ends with exit code 3 and a message on standard error, also where the
  command would have returned 0 or 1.

### Added

- The GitHub release of a version now carries its test evidence:
  `paniolo-<version>-test-evidence.tar.gz` and `.json` with the test reports of the release run
  (Java 21 and 25 with the invoice corpus, and the browser tests), the tool versions, the check
  configuration, the commit and the workflow run, and every skipped test case with its reason.
  Test reports are now uploaded for successful runs too, not only for failed ones, and the archive
  carries a build provenance attestation. `check-release.sh` checks that the workflow does this.
- `PrecedingInvoiceReferenceTest` documents why CII outside the Factur-X profiles EXTENDED and
  EXTENDED-CTC-FR writes one preceding invoice reference (BG-3) only: the UN/CEFACT D16B schema of
  the XRechnung, Peppol, and EN 16931 CII validation and the schema of the profile BASIC allow one
  `ram:InvoiceReferencedDocument`; the schema of the Factur-X profile EN16931 accepts several, but
  its specification identifier is the same as that of plain EN 16931. The error message now names
  the way out (UBL, or one of these profiles); the rule is described at `Invoice`.
- Regression tests (`VatRoundingTest`) for a stated VAT amount that is one cent off the VAT
  calculated once per category on a single line, in both directions (710.79 x 19 % stated as 135.04,
  3986.34 x 19 % stated as 757.41, both from public corpus documents): the amount is kept in every
  read mode without warning or deviation, the original and the normalized export state it, the
  validation of every profile accepts it; two cents are rejected in strict reading. The behaviour
  was already so; the tests and the README now state it.
- ZUGFeRD 1.0 BASIC: a total of allowances (BT-107) without any allowance element, for example in
  a correction invoice, made the model state other totals than the document (a tax basis of -7.90
  instead of -7.67), and only the VAT total was reported. Paniolo does not invent an allowance for
  it, because amount, sign and reason would be guesses. The new warning `READ-ALLOWANCE-CHARGE-TOTAL`
  now names the stated and the listed total of allowances (BT-107) or charges (BT-108), in both
  read modes. `ReadResult.requireNoDeviations()` and the CLI option `read --fail-on-deviation`
  refuse a result whose invoice states other amounts than the document; `read` now also prints the
  deviations (`deviation BT-107: document states -0.23, invoice has 0.00`) next to the warnings.
- Documented: the CLI commands that write a document read their input strictly; converting a
  document with deviating amounts takes `read --lenient` and `to-xml` on the JSON, see the README
  section "Writing after a lenient read".
- `ReadMode.LENIENT_KEEP_LINES` and the CLI option `read --keep-line-values`: read like
  `LENIENT`, but reject a line whose net price (BT-146) or quantity (BT-129) would have to change to
  fit its stated net amount, instead of recalculating the price (`READ-LINE-NET-PRICE`) or negating
  the quantity (`READ-LINE-QUANTITY`). All other deviations stay accepted and reported as in
  `LENIENT`. The change of a price or quantity in `LENIENT` is unchanged and, as before, reported
  as warning and as deviation (BT-146, BT-129) of the result, never inside the written XML.
- Document regressions for the line amount at the half cent (quantity 1, net price 1, price base
  quantity 200.0000001, amount 0.00): `LineRoundingDocumentTest` (invoice in UBL and CII),
  `OrderLineRoundingTest` (Order-X), and a test in `QuotationJsonTest` (quotation, its invoice, and
  the JSON round trip) check the line amount and the document totals in the model, in the written
  XML, and after reading back, against fixed values.
- `CliProcessIT` starts the packaged `paniolo-cli-*-all.jar` with `java -jar` as a real process
  after `package`: version, exit codes 0, 1, 2, and 3, byte-exact `extract-xml` output with
  separate standard error, PDF/A conformance through the merged ServiceLoader entries, the limit
  of attachments, and a failed write to standard output. The child process has only the JAR on its
  class path and a time budget of 60 seconds.

### Changed

- The net amount of an invoice, order, or quotation line is rounded to cents once. It was divided
  to ten decimals first and rounded again, which could move an amount by one cent near a half cent,
  for example quantity 1, net price 1, and price base quantity 200.0000001 (now 0.00, was 0.01).
  Amounts and totals of such edge cases can change by one cent. The check of a stated line amount
  against quantity x price is unchanged. New: `ModelChecks.lineNetAmount` and
  `LineAdjustment.netEffect`.
- The visualizer reads PDFs with up to 64 MiB of decoded content per stream and 256 MiB per document.
  A larger PDF ends with the new error code `pdfTooLarge` (message in German, English and French) and
  is not read in part. The exported object `pdfLimits` of the module changes the sizes before a
  document is loaded.
- `Paniolo.attachments(byte[])` and the CLI command `attachments` read up to 1,000 attachments of one
  PDF and 256 MiB of content together, in addition to the existing size of 100 MiB per file. PDFs
  with more or larger attachments, which were read before, are now rejected with an
  `IllegalArgumentException` (exit code 3 in the CLI).
- Embedded files are read with the filters Flate, LZW, ASCII85, ASCIIHex, and RunLength and their
  usual parameters; a file with another filter or other parameters is rejected. A filter that is
  listed twice is applied once, as PDFBox does. XMP metadata over 20 MiB counts as missing.

## [1.0.0] - 2026-11-18

First stable release. See the [API reference for 1.0.0](docs/api/1.0.0.md).

### Added

- Regression tests for a shared facade under concurrent XML and PDF processing:
  `ConcurrentProcessingTest` checks cold validation setup, separation of findings and attachments,
  recovery after failed requests, and repeated read/write round trips in a child JVM with a
  128 MiB heap. `ConcurrentFacturXTest` checks parallel PDF creation and import in the profiles
  EN 16931 and EXTENDED. These are bounded regression checks, not a guarantee for arbitrary
  document sizes or sustained workloads.

- `Quotation` (German "Angebot") in the new package `model.quotation` of `paniolo-shared-model`:
  the offer of a seller to a buyer with validity date, subject, delivery and payment terms text,
  allowances and charges, and `QuotationLine`s that are standard or optional. A quotation is no
  e-invoice document and has no XML syntax. `totals()` calculates as for the invoice; optional
  lines count only if accepted. `toInvoice(number, issueDate)` creates the invoice of the standard
  offer, `toInvoice(number, issueDate, acceptedOptionalLineIds)` adds the accepted optional lines,
  and `toInvoiceBuilder(...)` returns the invoice builder to complete payment instruction, due
  date, or the EXTENDED `reference()` of the quotation before building.

- `Paniolo.toPdf(Quotation)` and `toPdf(Quotation, PdfLayout)` render a quotation as visual PDF/A-3b
  document without embedded XML (`paniolo-facturx`, German, English, and French): heading
  "Angebot", quotation number and date, validity, the lines of the standard offer with totals that
  end with the total amount with VAT, the optional lines apart from the totals, and delivery and
  payment terms. It shows no payment instruction and no amount due. The SPI `PdfLayoutSupport`
  has the new default method `render(Quotation, PdfLayout)`.

- `PanioloJson` stores and loads a `Quotation` like the other documents: `json.toJson(quotation)`
  and `json.read(text, Quotation.class)`. The JSON has the record components of `Quotation` and
  `QuotationLine` (with the flag `optional`); loading applies the checks of the model.

- The CLI has the command group `paniolo quotation`: `to-pdf FILE` renders a quotation as PDF
  (with the layout options of `to-pdf`), and `to-invoice FILE --number NO [--date DATE]
  [--accept ID]...` writes the invoice of the standard offer plus the accepted optional lines as
  JSON, which `to-xml`, `to-facturx`, and `to-pdf` take on.

- The insurance tax `AAM` of the Factur-X profile EXTENDED is kept next to VAT. The new record
  `OtherTax` holds tax type, category, rate, basis amount and tax amount apart from the VAT
  category, rate and breakdown. `ExtendedInformation.otherTaxes()` holds the document level taxes,
  which count in BT-110, BT-112 and the amount due (1,017.57 EUR net and 26.14 EUR insurance tax
  give 1,043.71 EUR); `LineExtension.otherTaxes()` describes a line and is never counted again.
  `OtherTax.insuranceTax(category, rate, basis)` calculates the amount, rounded half up to cents.
  The CII reader reads `AAM` at the lines and the document in strict and lenient mode, and the CII
  writer writes it, never as VAT. Writing it in another profile than EXTENDED or as UBL fails with
  a message instead of losing it. The calculation check recalculates the totals of such invoices.
  Other tax types stay reported as `READ-OTHER-TAX` (rejected in strict mode). The official rules of
  EXTENDED treat every header tax block like a VAT breakdown of its category (BR-E-09,
  BR-FXEXT-S-01), so a category must be chosen that they accept.

- `PaymentTermsAdjustment.withComputedAmount()` and `withComputedAmount(contextBaseAmount)` calculate
  a missing cash discount or penalty amount from base amount and percentage, rounded half up to
  cents (1,190.00 EUR at 3 % gives 35.70 EUR). An amount that is set stays unchanged. The base
  amount of the adjustment takes precedence; the base amount of the calling context is used only
  if the adjustment has none. Without any base amount an `IllegalStateException` reports the
  missing basis; nothing is guessed. `PaymentTerm.withComputedDiscount(contextBaseAmount)` does the
  same for the discount of a term. The calculation changes neither the due date nor the amount due.
  The amount is written as `ActualDiscountAmount` and survives the XML and JSON round trip.

- `PdfLayout.withProfile(PdfProfile)` selects the kind of PDF that `toPdf` renders:
  - `PDF_A_3B` (the default, as before): PDF/A-3b, based on PDF 1.7. PDF/A-3 does not allow PDF 2.0.
  - `PDF_A_1B`: PDF/A-1b, PDF 1.4, as visual part for `toFacturX(invoice, pdfA, profile)`, which makes
    PDF/A-3 of it. PDF/A-1 has no transparency: the watermark is drawn as opaque light text below the
    content, and PNG logos with transparency are placed on white.
  - `PREVIEW`: plain PDF 1.7 without PDF/A, e.g. with a watermark.
  - `PREVIEW_2_0`: the same as PDF 2.0 (header and catalog version).

  The methods that embed XML reject the preview profiles. The CLI selects the profile with
  `--pdf-profile` (`--profile` is the Factur-X profile of `to-facturx`). README and API
  documentation describe the profiles.

- `CreditTransfer` keeps the kind of the payment account identifier (BT-84): the new component
  `idType` (`AccountIdType.IBAN` or `PROPRIETARY`) tells an IBAN from another account number.
  `CreditTransfer.proprietary(id, name, bic)` and `CreditTransfer.Builder.proprietaryId(String)`
  state a proprietary account number, e.g. `EXAMPLE-ACCOUNT`; the builder rejects an `iban` and a
  `proprietaryId` together. The CII writer writes it as `ram:ProprietaryID` and an IBAN as
  `ram:IBANID`, never both; the CII and ZUGFeRD 1.0 readers keep the kind, so import and normalized
  export no longer turn a `ProprietaryID` into an `IBANID`. An account with both elements is
  rejected in strict mode; lenient reading keeps the IBAN and reports the other identifier as
  `READ-IDENTIFIER`. UBL has `cbc:ID` for both and carries no kind; accounts read from UBL are
  IBAN accounts. The constructor `new CreditTransfer(iban, accountName, bic)` and `Builder.iban`
  still create IBAN accounts. JSON stores `idType` only for a proprietary account; JSON without it
  is read as IBAN, so stored documents are unchanged. The PDF layout labels a proprietary account
  "Account no." (Kontonummer, N° de compte) and does not group it like an IBAN. With payment means
  `58` the official rules warn that BT-84 should be an IBAN (BR-DE-19). Reported as Mustang issue
  1348.

- `PdfLayout.withFoldMarks(boolean)` shows or hides the fold and hole marks of DIN 5008 form B:
  small gray lines at the left edge of page 1, 105 mm and 210 mm from the top (fold) and at
  148.5 mm (hole). Folded at the marks, the address lies in the window of a DL envelope. They are
  shown by default; hide them for letter paper with preprinted marks. Documents without address
  window, such as validation reports, have none.

- `PdfLayout.withAccentColor(String)` takes the accent color as a web color, e.g. `"#01244F"`
  (six hexadecimal digits, `#` optional). Anything else, such as a short form or a color name,
  fails with an `IllegalArgumentException`. `withAccentColor(int)` is unchanged.

### Changed

- Documentation now distinguishes supported insurance tax (`AAM`) from unsupported tax types,
  describes payment account kinds and their UBL limitation, and covers quotations, selectable PDF
  profiles, cash discount calculation, and read warnings in strict mode. The CLI guide includes
  PDF input from standard input and unchanged XML output to standard output.
- Release verification documentation no longer guarantees byte-identical rebuilds. Fixed archive
  timestamps alone do not fix toolchain, manifest, generated JavaDoc, or SBOM differences; an
  independent rc02 rebuild found equal class bytes but different archive bytes. Signatures,
  provenance, downloaded-asset checksums, and rebuild comparison are separate checks.

- The first page of a credit note (type codes 381 and 261) names its facts "Gutschriftsnummer" and
  "Gutschriftsdatum" (English "Credit note no.", French "N° d'avoir") instead of the invoice
  wording. A debit note (383) does the same with "Belastungsnummer" and
  "Belastungsdatum" (English "Debit note no.", French "N° de note de débit"). Other
  document types keep their labels.

- The records `ExtendedInformation` and `LineExtension` have the new last component `otherTaxes`;
  the builders and JSON without it are unchanged.

- The record `CreditTransfer` has the new last component `idType`; the canonical constructor takes
  it as last argument, the constructor with three arguments is unchanged.

- The record `PdfLayout` has the new components `profile` and `foldMarks`; the canonical constructor
  takes them as last arguments. `of`, `defaults`, and the `with` methods are unchanged.

- The rendered PDFs use IBM Plex Sans Regular and Bold (SIL Open Font License 1.1), packaged with
  `paniolo-facturx`, instead of Liberation Sans of PDFBox. Bold text uses the real bold face instead
  of emboldening the regular font. Digits are slightly wider, so line and page breaks of existing
  documents can differ. Own fonts of `PdfLayout.withFonts` are unchanged.

- `PdfLayout.withFonts` fonts whose embedding permissions (`fsType`) forbid embedding or subsetting
  are rejected with a message naming the restriction instead of "no readable TrueType font" or an
  error while saving the PDF. The PDF layout documentation explains the license of own fonts.

- The heading on the first page of the PDFs of invoices, orders and delivery notes shows only the
  document type (e.g. "Rechnung") instead of type and number. The number was shown twice, because
  the fact block next to the heading already contains it. The continuation header of the following
  pages and the PDF title metadata keep the number. The validation report is unchanged; its heading
  contains the file name.

- veraPDF 1.30.4 instead of 1.30.3. The update fixes a local file disclosure through custom XSLT
  policies (GHSA-73f4-hgcx-xc59), PDF/UA rule handling and a parser race condition, and restores
  the original Adobe XMP Toolkit license in `verapdf-xmp-core`. The dependencies are otherwise
  unchanged.

- The executable CLI JAR carries the complete third-party notices of StAX-Utils (BSD-3-Clause,
  Christian Niles / Unit12, Sun Microsystems, John Kristian) and of veraPDF XMP Library Core
  (BSD-3-Clause, Adobe Systems and veraPDF Consortium) in `META-INF/licenses/`, and
  `META-INF/THIRD-PARTY.txt` links the Saxon-HE sources of the bundled version instead of the
  Saxon 12 source archive. The integration test `LicenseNoticesIT` checks these notices in the
  packaged JAR.

- The model applies the payment rule of EN 16931 only: a credit transfer (30/58) requires an
  account (BR-61). A card next to the credit transfer account (official Factur-X example
  `factur-x-en16931.xml`), a payment card code without card information, and a direct debit (59)
  that names the payee account are kept; `Invoice` no longer restricts a card next to the account
  to EXTENDED-CTC-FR. The XRechnung rules BR-DE-23 to BR-DE-25 are reported by validation.

- The item seller of a line (EXTENDED) and the subtype of a sub-line (BR-FXEXT-06) are no longer
  checked by the model: the official French examples name item sellers by legal registration only
  without the multi-vendor identifier, and the sub-invoice lines of the XRechnung extension in CII
  state no subtype. Validation reports the rules of the profile.

- Lenient reading keeps rate zero for a VAT category without rate other than zero (Z, E, AE, K,
  G) that states another rate or none, e.g. an exempt VAT breakdown with 19 % and VAT amount zero,
  and reports the new warning `READ-TAX-RATE`; strict reading rejects it with the location. An
  invoicing period with an invalid date or an end before its start is dropped with the new warning
  `READ-PERIOD` in lenient reading.

- A payment means block without code (BT-81), which ZUGFeRD 1.0 allows, is read as `1`
  (instrument not defined) with the warning `READ-PAYMENT-MEANS`; UBL and CII require the code,
  so strict reading rejects it there. ZUGFeRD 1.0 direct debits are migrated with mandate
  reference, creditor identifier (scheme agency of the payment means identifier), and debited
  account instead of being rejected.

- The message that rejects EXTENDED information outside EXTENDED names the content, e.g.
  `seller contact (name and department), line 1 (gross price allowance or charge details)`, and the
  profile of the invoice. Extracting the invoice of a PDF that carries an Order-X document or a
  despatch advice instead names that file.

### Fixed

- The visual invoice shows document-level taxes of another type than VAT (the insurance tax `AAM`
  of the EXTENDED profile) as own row in the totals, with rate and basis amount if stated, so the
  rows add up to the total with taxes; before, only the VAT rows were shown.

- `Country` has every ISO 3166-1 alpha-2 code and the code XI of the EN 16931 code list; reading
  the French overseas departments (e.g. RE in the official Facture_DOM examples) failed with
  "Unknown country".

- UBL dates in the lexical form of `xs:date` with time zone, e.g. `2016-04-04+01:00`, are read.

- The UBL reader takes the seller tax registration identifier (BT-32) from a `PartyTaxScheme` of
  every scheme other than VAT, e.g. `TAX` of PEPPOL BIS, not only from `FC`.

- Readers report a required value the document lacks, e.g. an allowance without amount or a
  sub-invoice line without VAT category, as `IllegalArgumentException` that names it instead of a
  `NullPointerException`.

- Writing the Factur-X profile MINIMUM rejects a postal address of the buyer (BG-8), also one with
  the country only, and the buyer VAT identifier (BT-48), which the MINIMUM schematron of
  Factur-X 1.09 marks as not used. Before, such an invoice was written and failed its own
  validation.

## [1.0.0-rc02] - 2026-11-15

Second release candidate. See the [API reference for 1.0.0-rc02](docs/api/1.0.0-rc02.md).

### Added

- `ImportFidelityTest` validates every normalized export of the corpus against the rules of its target
  syntax; a self-check proves that it finds a repeated tax point date and a second VAT total.

- `PdfAttachment.normalizeMimeType` turns the MIME type of a file of another producer into one the
  record accepts.
- The fidelity test of the corpus reads addresses, accounts, VAT, line names, and the SHA-256 of
  every attachment independently with XPath and lists each expected difference with its type and
  message in `fidelity-exceptions.tsv`.

- Corpus tests of the fidelity of the import: `ImportFidelityTest` checks for every readable corpus
  document that the original export is the received XML byte for byte, that independently read
  values (number, party names, number of lines, payable amount, attachments) equal the model, and
  that the normalized export in both syntaxes keeps parties, lines, VAT, payment data, notes,
  attachments, and amounts; expected differences are listed with their reason. `PdfaCorpusTest`
  checks the corpus PDFs with veraPDF in an additional Maven execution and compares the errors with
  reviewed expectations. `ManifestSummaryTest` keeps the README numbers of the corpus in line with the
  manifest.
- Browser test of the visualizer: `ViewerBrowserTest` (Playwright, profile `browser-tests`, CI job
  `visualizer-browser`) runs the parser and the web component with UBL, CII, and PDF documents,
  sub-lines, attachments, validation report, language switch, and error display.

- Release evidence for audits: every module is published with its SBOM in CycloneDX format
  (`<module>-<version>-cyclonedx.json`); the build is reproducible (fixed archive timestamp, set
  to the commit time of the release); the release JARs carry a GitHub build provenance
  attestation; the GitHub release lists the JARs, SBOMs, `SHA256SUMS`, the OWASP
  Dependency-Check report of the release build, and the changes of the version.
  `scripts/release/collect-release-files.sh` collects these files, also to rebuild and compare a
  release. `SECURITY.md` describes how releases are built and how to verify them. The CI builds
  include the public invoice corpus.
- PDF/A check: control over the JavaScript rules veraPDF compiles and caches per thread (Mustang
  issue 1158, veraPDF issue 1616). `Paniolo.builder().pdfaScriptCache(PdfaScriptCache)` selects
  `REUSE` (default, unchanged behavior: kept for later checks on the same thread) or
  `CLEAR_AFTER_CHECK` (released on the validating thread after every PDF/A check, in a `finally`
  also when the check fails). `Paniolo.releasePdfaScriptCache()` releases the caches of the calling
  thread on demand, e.g. at the end of a batch. Both act on the validating thread only, need no
  lock and never change findings. The SPI `PdfaSupport` gains `check(pdf, statistics, cache)` and
  `releaseThreadCaches()` with defaults. The load test `PdfaScriptCacheLoad` in
  `paniolo-benchmark` measures time, Metaspace and classes of the strategies; see
  `paniolo-pdfa/README.md`.
- `ValidationProfile.xrechnung(bundle, syntax, XrechnungScenario)` loads the standard, extension or
  CVD scenario of a KoSIT bundle; `ValidationProfile.xrechnungSpecifications(bundle)` returns the
  specification identifiers its XRechnung scenarios accept, as `XrechnungSpecification` with
  scenario and document type.
- `Paniolo.isEInvoice(byte[])` and `Paniolo.probe(byte[])`: cheap check whether XML or a PDF is an
  EN 16931 electronic invoice (UBL Invoice, UBL CreditNote, CII, or a Factur-X / ZUGFeRD 2.x PDF
  with such XML embedded). Only the start of the XML is read, the root element and for CII the
  specification identifier (BT-24); for a PDF only the embedded files and the start of the invoice
  XML, without XMP metadata, page content or PDF/A checks. The profiles MINIMUM and BASIC WL, which
  are no electronic invoices in Germany, and unsuitable content, including ZUGFeRD 1.0, yield
  `false` / an empty result instead of an exception. A PDF needs `paniolo-facturx`.

### Changed

- `paniolo-json` and `paniolo-cli` use Jackson 3 (`tools.jackson.core:jackson-databind` 3.1, managed
  with `tools.jackson:jackson-bom`) instead of Jackson 2.
  `PanioloJson.configure` takes and returns the Jackson 3 `tools.jackson.databind.json.JsonMapper.Builder`,
  and `PanioloJsonModule` is a Jackson 3 module; code using them changes its imports from
  `com.fasterxml.jackson.databind` / `com.fasterxml.jackson.core` to `tools.jackson.databind` /
  `tools.jackson.core`. The JSON format is unchanged: JSON stored with 1.0.0-rc01 loads and is
  written again byte for byte. `PanioloJson.read` still throws `IllegalArgumentException` with
  property path or line and column. The Jackson 3 defaults that would change the format are set
  explicitly; see `docs/jackson.md` and the migration notes in `paniolo-json/README.md`.
- `paniolo-pdfa` excludes veraPDF's `jackson-databind` 2.x, which veraPDF uses only for its own
  report output; Paniolo and the executable CLI JAR carry Jackson 3 only. Applications that use the
  veraPDF processor themselves add Jackson 2 on their own.
- Fewer modules, so fewer artifacts per release (nine instead of fifteen). Packages and class names
  are unchanged; only the Maven coordinates change:
  - `paniolo-xml`, `paniolo-xml-ubl`, `paniolo-xml-cii`, and `paniolo-validation` are part of
    `paniolo`. Applications that depended on one of them depend on `paniolo` instead.
  - `paniolo-xrechnung-rules` and `paniolo-facturx-rules` are merged into `paniolo-rules`, which
    `paniolo` brings along. `META-INF/NOTICE` of `paniolo-rules` lists all packaged releases.
  - `paniolo-pdf-layout` is part of `paniolo-facturx`: rendering the pages (`toPdf`,
    `toReportPdf`, `toFacturX(invoice, profile)`, `toOrderXPdf(order)`,
    `toDespatchAdvicePdf(advice)`) needs no further dependency. Without `paniolo-facturx` these
    methods name `paniolo-facturx` as the missing dependency.
- Validation report PDF (`toReportPdf`, `paniolo validate -f pdf`) laid out as conformance report:
  a verdict at the top in the color of the result (conform, conform with warnings, not conform –
  rejection recommended), the number of findings per severity, the validation stages with their
  findings and result, Schematron and PDF/A statistics when the validation collected them, and
  every finding as a block with severity, rule, message and location. Findings are now grouped by
  stage like the XML report. A report without findings shows the conform verdict.
- BR-27 and BR-28 (item net and gross price not negative) are checked by `Invoice` instead of
  `InvoiceLine`, as they depend on the profile: an `InvoiceLine` with a negative price can be
  built, and `Invoice.build()` rejects it outside the Factur-X profiles EXTENDED and
  EXTENDED-CTC-FR, with the rule in the message.

### Fixed

- `inventory` reads the specification identifier and the type code from their place in the document
  (direct children of a UBL root in the basic components namespace; the context and document element
  of CII, ZUGFeRD 1.0, Order-X, and CIDA), so extensions and nested documents with equal names no
  longer replace them or change the profile count.
- The specification identifier and the profile are read with the encoding of the document (byte
  order mark, UTF-16, XML declaration), like its content: an XRechnung without buyer reference is no
  longer reported as valid in UTF-16, and Order-X BASIC validates in UTF-16.
- `inventory` recognizes Order-X (`PDF/ORDER_X`) and despatch advice (`PDF/CIDA`) PDFs and validates
  Order-X PDFs; it counts a known format only for the full namespace and root name, so equal local
  names in a foreign namespace are `UNKNOWN`.
- `visualize --validate` chooses the validator by the root element of the XML or the main document of
  the PDF instead of by words in the first bytes, so comments no longer redirect it and UTF-16 and
  PDF documents reach the right validator. New: `Paniolo.extractOrderXml` and
  `Paniolo.extractDespatchAdviceXml`.
- The optional calculation check judges every line on its own: a line whose net price was
  recalculated no longer hides the price finding (`PANIOLO-CALC-NET-PRICE`) of another line with the
  same identifier, and the official counterpart is matched by the position of the line.
- The PDF layout breaks a long word without spaces by doubling and halving the length instead of
  measuring nearly the whole rest for every cut; a text of 12000 characters takes well under a
  second, and the whole text stays in order.
- A report of `load(input, {report})` that a newer report choice has replaced is not read any more
  and can neither fail the document nor show an error; a network or HTTP failure of `report-src` is
  an error of the report and ends with a correct report like any other report error.
- `attachments --extract` also keeps names apart that a file system folds in more than one
  character (`ß` and `ss`, `ς` and `σ`, ligatures); the comparison is the same on every system.
- A file selection of the viewer (drop or file picker) counts from the selection, not from the end of
  reading: an older, slower file no longer replaces a newer file, a document chosen by the API, or
  `clear()`.
- A correct report, or removing the report, ends the error view of a failed report and shows the
  document again; an error of the document itself stays.
- The viewer orders document requests by the choice of the document, not by the arrival of the
  answer: a slower answer or failure of an older `src`, or one that arrives after `clear()`, is
  ignored.
- A validation report belongs to the document and the request it was started for; a document change,
  `clear()`, removing the report, or a newer report request make a late answer or error ineffective.
- The viewer loads `report-src` together with `src` when it is connected (also from complete markup),
  in any order of arrival.
- The XML download of the viewer is saved as UTF-8 and declares UTF-8, so a document read as
  ISO-8859-1 or UTF-16 can be read again without damaged names. The saved text is the document as
  shown, not the original bytes.
- `attachments --extract` compares file names with their Unicode decomposition and without case, so
  `é.txt` and `é.txt` (one file on macOS) get distinct names, also with `--overwrite`.
- The visualizer refuses damaged UTF-8 and UTF-16 byte sequences with an `xml` error instead of
  replacing them by U+FFFD; a genuine U+FFFD stays valid.
- The visualizer resolves an indirect `/Length` of a PDF stream, wherever the integer object stands,
  before it looks for `endstream`; the word inside XML text or a binary attachment no longer cuts the
  content, and a stream without any end is reported with its object number.
- The visualizer reads indicators (test, copy, charge) as `xs:boolean` (`true`, `false`, `1`, `0`), so
  a numeric test or copy mark is no longer lost; another text is refused with `invalidBoolean`.
- The visualizer finds the encryption of a PDF in its active trailer or cross-reference stream; the
  text `/Encrypt` in a comment or an embedded document no longer rejects a PDF.
- The visualizer refuses a CII line hierarchy that would lose a line (own parent, missing or ambiguous
  parent, cycle) with the line named, instead of silently hiding lines.
- Findings of UBL sub-lines mark and link to the sub-line itself (identity such as `1/2/1`), also with
  repeated business line ids, not the top-level line.
- The visualizer reads XML text that is already decoded without applying its encoding declaration
  again, finds UTF-16 without a BOM by its first bytes, and refuses an unsupported declared encoding
  instead of falling back to UTF-8; reports and XML inside PDFs follow the same rules.
- The visualizer decodes PDF text strings without a Unicode mark as PDFDocEncoding, so file names with
  the euro sign, bullet, or typographic quotes stay unchanged.
- The release notes point only relative repository links at the release tag; links with a scheme
  (`https:`, `mailto:`), protocol-relative links, and anchors stay unchanged
  (`scripts/release/test-release-notes.sh`).

- PDFs whose list of embedded files cannot be read are reported with a message: `attachments` throws
  an `IllegalArgumentException`, `probe` answers empty, and `validate` reports the damaged container.
- The visualizer shows dates that do not exist (30 February, hour 25) and years before 1000 as written
  in the document instead of shifting them, reads the CII date-time format 204 with seconds, and keeps
  every digit of amounts, prices, and quantities with more than 20 decimals or a very large integer part.
- The calculation check lowers a finding to information only when the official finding names the same
  line, allowance, or charge; before, any finding of the same rule did.

- Boolean indicators of UBL, CII, Order-X, and ZUGFeRD 1.0 (charge indicator, test and copy
  indicator) are read as `xs:boolean`: `true`, `false`, `1`, `0`; `1` no longer turns a charge into an
  allowance. Any other text is rejected with the position of the element, also in lenient mode.
- `Paniolo.probe` and `isEInvoice` ask the invoice file that the XMP metadata names first and then the
  other candidates; with several invoice files an empty answer no longer contradicts extraction.

- The normalized CII export writes the tax point date (BT-7) and its code (BT-8) once, in the first
  VAT breakdown, so invoices with several VAT rates pass `CII-SR-461`.
- With the same currency for invoice and VAT accounting (BT-6 equals BT-5) the normalized export of
  both syntaxes omits the redundant BT-6 and keeps the one VAT total; before, UBL violated `BR-CO-15`
  and CII `BR-53`. Amounts do not change, the original export is untouched.
- The container check of a Factur-X PDF reports `FX-MULTIPLE-INVOICES` when two different file
  specifications with the name of the invoice XML carry different content; the same specification
  from `/AF` and the name tree still counts once.

- Foreign PDF attachments with a MIME type that has parameters (`text/plain;charset=UTF-8`) are
  listed with the type without parameters; an invalid type no longer stops the whole list.
- Order-X dates with a time (UNTDID 2379 formats 203 and 204) are checked completely; an invalid
  hour, minute, or second is rejected with the position of the field.

- The normalized CII and UBL exports write card, debited account, and payer BIC only once and no empty
  payer account block (UBL: no empty payer account in the mandate), so several credit transfer accounts of a payment with a mandate are read
  again completely.
- CII with the same currency for the invoice and the VAT accounting currency (BT-6 equal to
  BT-5) is written with one VAT total and read into a complete state (BT-111 equals BT-110); the
  export of such an invoice could not be read before.
- `paniolo attachments --extract` no longer overwrites: attachments with the same file name get a
  numeric suffix (`proof.txt`, `proof-2.txt`), existing files stop the command before anything is
  written, and symbolic links are never followed. `--overwrite` replaces existing regular files;
  the fifth column of the listing names the file written.
- The deploy job of the CI waits for the browser test of the visualizer.

- Reading valid documents of other senders that the model rejected: an address with the country only
  (the invoice requires an address, not more than its country; city and post code stay with the
  XRechnung validation); an empty optional delivery block of a CII document; a line with sub-lines of
  the XRechnung extension without quantity, and a sub-line with a quantity without unit (the unit
  stays required for the lines of an invoice, now with the line and the field in the message);
  repeated line identifiers (lines are kept by position; only the EXTENDED line hierarchy needs
  unique ones); a direct debit with only some of its three values (XRechnung still requires all
  of them); a direct debit next to a credit transfer (excluded by BR-DE-23 only).
- Lenient reading derives the gross price (BT-148) of a UBL line that states a price discount
  (BT-147) without it, as net price plus discount, and reports `READ-GROSS-PRICE`; strict reading
  rejects the line naming both terms. A stated line amount with the opposite sign of quantity x net
  price outside the profiles that allow a negative net price is read with the negated quantity and
  reported as `READ-LINE-QUANTITY`; an amount the negated quantity does not explain is rejected as
  before. The unsupported VAT category `B` of the Italian split payment is rejected with a message
  that names the supported categories.

- ZUGFeRD 1.0 documents whose VAT blocks state less than the model needs are read or rejected with
  a message that names the location, instead of failing with `NullPointerException: tax category
  code` and `NullPointerException: tax` (Mustang issue #938). ZUGFeRD 1.0 does not require the VAT
  category code of a block, nor a VAT block at a line, allowance, charge, or logistics service
  charge. What the document leaves no doubt about is taken and reported as `READ-TAX-CATEGORY` in
  both modes: a rate above zero is the standard rate (S), and an element without VAT block belongs
  to the only VAT breakdown of the document. A rate of zero, no rate, or several breakdowns to
  choose from are rejected with the location; no category is guessed. Charges on the gross price
  stay a separate restriction of the migration: their message now names the line and the element.
- XML white space inside the Base64 text of an embedded attachment is accepted anywhere, also
  between the padding characters as in `MQ= =` (Mustang issue #792): the MIME decoder rejected that
  document, valid in the official XRechnung validation, with `Input byte array has wrong 4-byte
  ending unit`. `XmlElement.base64()` removes exactly the white space of `xs:base64Binary` (space,
  tab, carriage return, line feed) and decodes the rest strictly, for the readers of CII, UBL,
  Order-X, and the despatch advices. Other characters, wrong or misplaced padding, missing padding,
  and cut off data are rejected with `Invalid Base64 in <location of the element>`; before, the MIME
  decoder skipped other characters without a message and accepted a missing padding.
- A subtotal (GROUP) or information line of Factur-X EXTENDED may state a VAT block with the code
  of the date its VAT becomes due only, without type and category (Mustang issue #1216, Factur-X
  1.07.3). Both read modes failed with `NullPointerException: tax category code`. The reader gives
  such a line no VAT category and keeps the code as `LineExtension.taxDueDateTypeCode()`; the
  writer states it again at the same line, and it never becomes the tax point of the document.
  A detail line without VAT category is still rejected, now with `Line 2: VAT category code
  (BT-151) is missing`. The visualizer shows the code at the line; the PDF leaves it out.
- Addresses without street are read and written (Mustang issue #222). EN 16931 requires the
  country of an address only, XRechnung also city and post code of seller and buyer, but the model
  required street, city, and post code together and rejected such valid documents in both read
  modes with `street must not be blank`. `Address` now requires the country only; a value that is
  set must not be blank, and `isCountryOnly()` is true only without any other value. Seller and
  buyer still need an address beyond the country outside the profile MINIMUM. What a profile
  requires beyond that is reported by validation, e.g. BR-DE-3.
- A stated VAT category tax amount (BT-117) rounded per line instead of once per category is kept
  (Mustang issues #1262, #641): strict reading rejected such valid documents for a difference of
  0.01, lenient reading recalculated and a normalized export changed the amount due. The readers
  keep a stated amount that differs by no more than 0.01 per line, allowance, and charge of the
  category (BR-FXEXT-S-09) as `Invoice.vatAmounts()`; senders state one with
  `Invoice.Builder.vatAmount(TaxCategory, BigDecimal)`. A larger difference, which BR-CO-17 accepts
  up to 1.00 in EN 16931, is still rejected by strict and reported by lenient reading. Gross price
  invoices are not supported: the BMF letter of 15 October 2026 refers them to a format outside the
  EN 16931 core model.
- Factur-X EXTENDED notes stated by their content code only (BR-FXEXT-01, BR-FXEXT-02) are read
  and written; both read modes rejected them with `note must not be blank`. `InvoiceNote` takes a
  text, a content code, or both; `Invoice.build()` requires the text outside EXTENDED and
  EXTENDED-CTC-FR. A line note subject code needs the note text or its content code.
- The visualizer shows the remaining EXTENDED metadata with label and code in German, English, and
  French: document language, subject and content code of document and line notes, the account type
  of accounting references, and the line status code, which it no longer hides behind the kind of
  line. The PDF leaves these codes out as before and shows a note stated by its content code only
  as `Note code …`.
- Factur-X EXTENDED and EXTENDED-CTC-FR invoices with negative item prices are read and written
  (Mustang issues #1285, #1262, #641). Their rules have no BR-27 and BR-28, so such documents are
  valid; Paniolo rejected them in both read modes with `netUnitPrice must not be negative`. Lenient
  reading may also recalculate a negative net price there. All other profiles keep both rules.

- Factur-X / ZUGFeRD PDFs: ZUGFeRD 2.0 metadata (XMP namespace
  `urn:zugferd:pdfa:CrossIndustryDocument:invoice:2p0#`, `zugferd-invoice.xml`) are recognized.
  Before, the file name `zugferd-invoice.xml` was compared without case with the ZUGFeRD 1.0 name
  `ZUGFeRD-invoice.xml`, and the ZUGFeRD 1.0 properties were reported missing (`FX-DOCUMENT-TYPE`,
  `FX-DOCUMENT-FILE-NAME`, `FX-CONFORMANCE-LEVEL`, `FX-EXTENSION-SCHEMA`), e.g. for the Mustang
  test file `attributeBasedXMP_zugferd_2p0_EN16931_Einfach.pdf`. Container check and extraction
  now share one mapping of the generations Factur-X, ZUGFeRD 2.0, and ZUGFeRD 1.0 to namespace,
  file name, version, levels, and XML root; the generation follows from the namespace of the XMP
  properties, never from the file name or the prefix, and unknown namespaces are not accepted.
  ZUGFeRD 2.0 states `Version` `2p0`; `1.0`, which some ZUGFeRD 2.0 tools wrote, gives the warning
  `FX-VERSION`, other values an error. New errors: `FX-XMP-GENERATIONS` for properties of several
  generations in one XMP packet, `FX-XML-ROOT` for an embedded XML of another generation (e.g.
  ZUGFeRD 1.0 `CrossIndustryDocument` with Factur-X metadata). ZUGFeRD 1.0 metadata now also get
  the checks `FX-FILE-NAME` (exactly `ZUGFeRD-invoice.xml`) and `FX-VERSION` (`1.0`, otherwise a
  warning). The profile XRECHNUNG still requires `xrechnung.xml`. See
  `paniolo-facturx/README.md#xmp-metadata-generations`.

- Validation: a document whose specification identifier (BT-24) states XRechnung, but that no
  supported XRechnung version and scenario accepts for its document type, is invalid with the new
  error `XR-SPECIFICATION-UNSUPPORTED` (location BT-24; the message names the identifier, the
  reason and the supported identifiers). Before, such a document was validated against the current
  XRechnung rules and stayed valid with the warning `BR-DE-21`, e.g. for
  `...#urn:xoev-de:kosit:standard:xrechnung_3.0`, `...#urn:xeinkauf.de:kosit:xrechnung_9.9` or
  `...xrechnung_3.0#garbage` (Mustang issue 1343). The identifier is now compared exactly, as by
  the KoSIT validator, with a central table of the identifiers of every packaged release (3.0 and
  1.2 to 2.3), which a test keeps equal to their `scenarios.xml`. The document is still checked
  against the current rules, so their findings stay visible. This also applies to
  `validate(xml, ValidationProfile.Syntax)`. Plain EN 16931, Peppol BIS Billing, Factur-X and
  EN 16931:2026 (`EN16931-2026-NOT-SUPPORTED`) are unchanged. Changed expectations:
  - Unknown versions (e.g. XRechnung 1.1), other spellings, surrounding whitespace and appended
    parts of a supported identifier are now invalid instead of valid with `BR-DE-21`.
  - The extension of an older version for a document type without extension scenario
    (XRechnung 2.0 / 2.1 CII, XRechnung 1.2, UBL CreditNote) is invalid instead of being checked
    as the standard scenario: the KoSIT release of that version has no such scenario.
  - The XRechnung CVD identifier (`...xrechnung_3.0#compliant#urn:xeinkauf.de:kosit:xrechnung:cvd_0.9`)
    is validated with the KoSIT CVD scenario and its severity overrides instead of the standard one.
  - With `Builder.rules(bundle)` the accepted identifiers are read from the `scenarios.xml` of the
    bundle (`ValidationProfile.xrechnungSpecifications(bundle)`) and take precedence over those of
    the packaged older releases. To accept another identifier the bundle names it; no change of
    Paniolo is needed.
- Validation: a standalone invoice whose specification identifier (BT-24) states plain EN 16931,
  Peppol BIS Billing or an unknown identifier, not XRechnung, reports the findings of the
  XRechnung rules (`BR-DE`, `BR-DEX`, `BR-TMP`, and `PEPPOL-EN16931` except for Peppol) as
  information, with the information `XR-NOT-STATED`. XRechnung is a CIUS of EN 16931 and does not
  apply to such a document. A ZUGFeRD EN 16931 invoice without buyer reference was valid as PDF
  but invalid as extracted XML (FATAL `BR-DE-15`); Mustang reports it as information as well.
  Documents that state XRechnung are validated as before. To keep rejecting, use
  `AcceptancePolicy.officialRules().rejectOn("BR-DE-15")`. The optional calculation check keeps its
  warning when the matching official rule (e.g. `PEPPOL-EN16931-R120`) is only information. 59
  official EN 16931 examples of the public corpus are now valid in the automatic validation.
- Reading: empty optional elements count as absent instead of rejecting a valid invoice, in both
  read modes and without a `ReadWarning`. A seller written as `<ram:SellerTradeParty><ram:ID/>...`
  failed with `party identifier must not be blank`. This applies to party identifiers
  (`ram:ID`, `ram:GlobalID`, `cac:PartyIdentification/cbc:ID`), electronic addresses
  (`ram:URIID`, `cbc:EndpointID`), legal registration identifiers, the deliver-to location, and
  item and object identifiers in the CII, UBL and ZUGFeRD 1.0 readers. Validation of XRechnung
  and Peppol documents still reports empty elements (`PEPPOL-EN16931-R008`).
- Model: payment means other than `30`, `58`, `42`, `48`, `54`, `55` and `59` may carry credit
  transfer accounts (BG-17), payment card information (BG-18) and a direct debit mandate (BG-19).
  Invoices with `ZZZ` (mutually defined) and e.g. an account failed to read with
  `Payment means ZZZ does not take accounts, cards or mandates`; the same applied to `49` (direct
  debit) with a mandate. EN 16931 forbids these groups for no code, and XRechnung restricts only
  the named codes (BR-DE-23 to BR-DE-25), which the validation still reports.
- Model: payment means `42` (payment to bank account) may name credit transfer accounts (BG-17).
  ZUGFeRD 1.0 invoices with `42` and a `PayeePartyCreditorFinancialAccount` failed with
  `Payment means 42 does not take accounts, cards or mandates`. EN 16931 requires accounts for
  `30`/`58` only (BR-61) and forbids them for no code; the code is kept as stated, not changed to
  `58`, also when migrating ZUGFeRD 1.0.

## [1.0.0-rc01] - 2026-11-01

First release candidate, published to Maven Central under the group ID `io.github.nalukit`. See
the [API reference for 1.0.0-rc01](docs/api/1.0.0-rc01.md).

[Unreleased]: https://github.com/NaluKit/paniolo/compare/3.0.1...HEAD
[3.0.1]: https://github.com/NaluKit/paniolo/releases/tag/3.0.1
[3.0.0]: https://github.com/NaluKit/paniolo/releases/tag/3.0.0
[2.0.1]: https://github.com/NaluKit/paniolo/releases/tag/2.0.1
[2.0.0]: https://github.com/NaluKit/paniolo/releases/tag/2.0.0
[1.6.0]: https://github.com/NaluKit/paniolo/releases/tag/1.6.0
[1.5.0]: https://github.com/NaluKit/paniolo/releases/tag/1.5.0
[1.4.0]: https://github.com/NaluKit/paniolo/releases/tag/1.4.0
[1.3.0]: https://github.com/NaluKit/paniolo/releases/tag/1.3.0
[1.2.0]: https://github.com/NaluKit/paniolo/releases/tag/1.2.0
[1.1.0]: https://github.com/NaluKit/paniolo/releases/tag/1.1.0
[1.0.1]: https://github.com/NaluKit/paniolo/releases/tag/1.0.1
[1.0.0]: https://github.com/NaluKit/paniolo/releases/tag/1.0.0
[1.0.0-rc02]: https://github.com/NaluKit/paniolo/releases/tag/1.0.0-rc02
[1.0.0-rc01]: https://github.com/NaluKit/paniolo/releases/tag/1.0.0-rc01
