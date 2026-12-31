# Library Comparison

Updated on **31 December 2026** to published **Paniolo 3.0.1**
(`d3b71ee9e4289f97eb56238e4a5627f5a570f22f`). The comparison reference remains
**Mustangproject 2.27.0** (`41bbf47dcd72590bb01e8308ae3defaeb8134d64`).
Paniolo 3.0.1 is a patch: the public API, model, JSON format, packaged rules and feature
categories remain unchanged from 3.0.0. Reading and mapping corrections have migration
consequences noted below. Other candidates retain the **24 December 2026** review and versions
in the [catalogue](docs/library-comparison/catalogue.md); they were not reviewed again.

The [performance comparison](docs/performance-comparison.md) reports fresh measurements of
Paniolo 3.0.1 and Mustangproject 2.27.0 from the afternoon repeat on 31 December 2026: 72 JMH measurement JVMs and
36 of 36 load phases without execution errors. Paniolo has the lower time mean in
14 of 15 task/size cells and lower allocation in 15 of 15. The CI section uses independently
verified 3.0.1 release evidence. Earlier measurements retain their original dates in the
historical section. “Not documented” means insufficient evidence, rather than proof that
an integration cannot provide a function.

## What distinguishes Paniolo

Paniolo combines an immutable business model, direct UBL and CII readers/writers, packaged
validation rules, optional PDF processing, and an embeddable browser viewer. Its main
advantage over Mustangproject is the integration architecture and the explicit handling of
model changes and mapping losses. **Order-X, delivery notes, PDF rendering, arithmetic checks,
and a CLI are shared capabilities**, rather than exclusive Paniolo features.

- **One immutable model:** invoices, orders, quotations, and delivery notes use records and builders,
  accessed through the thread-safe `Paniolo` facade. Builders belong to one operation.
- **Direct UBL and CII output:** both invoice syntaxes are written from the same model.
  Mustang's UBL output uses its CII-to-UBL conversion path.
- **PDF is optional:** XML users do not need PDFBox, FOP, or veraPDF. The domain model in
  `paniolo-shared-model` has no third-party runtime dependencies; `paniolo` uses Saxon.
  The standalone viewer module also declares no third-party runtime dependency.
- **Explicit received amounts:** `importInvoice` keeps the original XML, stated line amounts
  and totals, the calculated model, and deviations. Original and normalized export are explicit
  choices. Plain `read(..., LENIENT)` can normalize amounts; it is not a preservation API.
  In 1.0.1, `LENIENT_KEEP_LINES` rejects a line instead of changing its price or quantity;
  `requireNoDeviations()` can reject any reported amount difference.
- **Browser integration:** `<paniolo-viewer>` reads XML or PDF bytes locally, displays business
  data and attachments, and can display Paniolo, KoSIT, and SVRL validation reports. The component
  displays data; it does not execute invoice validation in the browser.
- **Explicit migration decisions:** `paniolo-mustang` reports values it cannot carry over;
  the strict conversion refuses a mapping with losses. It does not replace Mustang's API.

Sources: [scope and API](README.md#scope), [module POMs](pom.xml),
[import API](paniolo/src/main/java/io/github/nalukit/paniolo/Paniolo.java),
[viewer](paniolo-visualizer/README.md), [adapter](paniolo-mustang/README.md).

## Patch update: Paniolo 3.0.1

- **Reading and due dates:** CII and ZUGFeRD 1.0 payment terms keep the correct invoice due
  date; a cash-discount deadline is not BT-9, and periods in weeks are converted to days.
- **Migration:** STRICT reading and `migrateZugferd1` reject structured discount/penalty periods
  in units other than days or weeks, including months. Several different legacy due dates
  outside EXTENDED are also rejected. Such documents can be valid; LENIENT reading reports
  `READ-CASH-DISCOUNT` / `READ-DUE-DATE`. See the migration notes before accepting these losses.
- **Validation and mapping:** two XRechnung rule applications are independent of namespace
  prefixes. The Mustang adapter carries over more available values and reports further losses
  instead of dropping them; the supported reference remains Mustang 2.27.0.

Sources: [3.0.1 release](https://github.com/NaluKit/paniolo/releases/tag/3.0.1),
[migration notes](https://github.com/NaluKit/paniolo/blob/3.0.1/CHANGELOG.md#migration-to-301),
[3.0.1 API and compatibility](https://github.com/NaluKit/paniolo/blob/3.0.1/docs/api/3.0.1.md).

## Capabilities retained from Paniolo 3.0.0

The invoice formats, profiles and document families in the matrix are unchanged. These
documented changes affect integration and which inputs are accepted:

- **PDF templates:** embedding and ZUGFeRD 1 migration reject active content, such as JavaScript
  or automatic actions, and invalid PDF/A declarations. Optional `strictPdfTemplates(true)`
  checks actual PDF/A conformance before and after embedding and needs `paniolo-pdfa`.
- **Limits:** PDF and JSON inputs default to 100 MiB, JSON to 5,000,000 tokens and Schematron
  to 10,000 findings. XML to embed is also limited to 20 MiB. The viewer accepts documents up
  to 100 MiB and reports up to 64 MiB. Documented properties configure the applicable limits.
- **Validation reports:** `ValidationResult.document()` records the validated bytes' SHA-256
  digest and size; for PDFs, also the XML's digest and size. Old constructors remain; record patterns
  need the new component, and report-schema consumers need the updated `validation-report-1.xsd`.
- **Viewer verdicts:** a report must match the shown document/XML and its source must be
  explicitly trusted (`trusted: true` / `report-trusted`). Older Paniolo, KoSIT and SVRL reports
  can still be displayed, but supply no bound verdict. The viewer still performs no validation.
- **JSON and logs:** duplicate properties and numeric enum values are rejected. The model's
  JSON format is unchanged. Value-free findings and errors support logging without invoice text.
- **Mustang adapter:** additional payment texts/codes are reported as `MappingLoss`; strict
  conversion refuses them. `recipientAccountsAsPayee(true)` makes that account-role decision explicit.

Sources: [3.0.0 release](https://github.com/NaluKit/paniolo/releases/tag/3.0.0),
[migration notes](https://github.com/NaluKit/paniolo/blob/3.0.0/CHANGELOG.md#migration-to-300),
[3.0.0 API](https://github.com/NaluKit/paniolo/blob/3.0.0/docs/api/3.0.0.md),
[viewer reports](https://github.com/NaluKit/paniolo/blob/3.0.0/paniolo-visualizer/README.md#validation-reports).

## Earlier patch: Paniolo 2.0.1

- **PDF extraction and reading:** an embedded invoice is decoded once instead of twice when
  the PDF contains one invoice file. PDFs with several different invoices remain rejected.
- **CII and UBL reading:** CII line price groups are looked up once, and decimal checks avoid
  regular expressions. The documented accepted input and resulting invoice data are unchanged.
- **Mustang adapter corrections:** invoices without a delivery date or ship-to party can be
  mapped without delivery information. Additional direct debits and recipient bank accounts
  other than the debited account are reported as `MappingLoss`; strict conversion rejects
  these losses instead of silently accepting them. Partial ship-to values are also reported.

The public API, model, JSON format, rule packages and defaults are unchanged from 2.0.0.
No additional feature advantage or measured speed factor is inferred from this patch.
Sources: [2.0.1 release](https://github.com/NaluKit/paniolo/releases/tag/2.0.1),
[2.0.1 changelog](https://github.com/NaluKit/paniolo/blob/2.0.1/CHANGELOG.md),
[2.0.1 API and compatibility notes](https://github.com/NaluKit/paniolo/blob/2.0.1/docs/api/2.0.1.md).

## Capabilities retained in Paniolo 3.0.1

These capabilities were introduced in 2.0.0 and remain available in the current release.

| Area | Paniolo 3.0.1 | Scope and comparison |
| --- | --- | --- |
| Factur-X release | Factur-X 1.10.0 / ZUGFeRD 2.6.0 is the default. `facturXVersion(FacturXVersion.ZUGFERD_2_5)` selects 1.09.2 / 2.5.2 for both the writer and validation. | `facturXRules(Path)` replaces rules only. XRechnung and UBL are unaffected by this version selector. Mustang 2.27.0 also supports ZUGFeRD 2.6. |
| EXTENDED prices | Reads and writes prices including VAT and old/new gross and net price groups (`PriceVariant`, `PriceType.OLD` / `NEW`); PDF and viewer show them in line details. | New price content is rejected when writing for 2.5. Prices including VAT from a German seller produce `PANIOLO-PRICE-INCL-VAT-DE`; the warning does not invalidate the document. No complete external-library field parity is established. |
| Additional EN 16931 check | `en16931Check(true)` / `--en16931-check` adds EN 16931 findings for Factur-X BASIC and EN 16931, including PDFs. | Off by default. Some 1.10 profile warnings are EN 16931 errors; MINIMUM, BASIC WL and EXTENDED are outside this additional check. |
| Received documents | Rejects PDFs with several different invoices, decimal exponents and numbers longer than 64 characters. Reports more exceptional inputs as structured findings. | Original preservation is still separate from model import. Lenient negative gross-price adjustments may be omitted with `READ-GROSS-PRICE-ADJUSTMENT`; inspect read warnings. |
| Document sizes | Standalone XML defaults to 20 MiB; XML depth is limited to 256, rendered text to 2,000,000 characters, and schema findings to 1,000. | Configurable and fixed limits are documented separately. The [3.0.1 performance study](docs/performance-comparison.md) distinguishes default-limit refusals from full large-invoice processing with an explicit 256 MiB XML limit. |
| Mustang adapter | Built/tested against 2.27.0; preserves cash-discount bases, pairs duplicated text/list discounts and handles the documented missing-VAT-rate products. | Ambiguous or unrepresentable values still produce `MappingLoss`; this is not a drop-in replacement. |
| Release evidence | SBOM inventory includes bundled fonts, rule archives and embedded components with versions, hashes and license metadata. | Published evidence and successful CI support traceability, not complete correctness or a runtime ranking. |

Sources: [3.0.0 changelog](https://github.com/NaluKit/paniolo/blob/3.0.0/CHANGELOG.md),
[3.0.0 API](https://github.com/NaluKit/paniolo/blob/3.0.0/docs/api/3.0.0.md),
[validation guide](https://github.com/NaluKit/paniolo/blob/3.0.0/paniolo/docs/validation.md),
[Mustang 2.27.0](https://github.com/ZUGFeRD/mustangproject/releases/tag/core-2.27.0).
The packaged ZUGFeRD 2.6 rules state an effective date of **4 January 2027**; availability
and default selection are separate from applicability. ZUGFeRD 2.6 does not establish
EN 16931:2026 support.

## Historical migration: 1.6.0 to 2.0.0

This covers the earlier major upgrade. Adopting 3.0.1 also requires the retained
[3.0.0 migration steps](#capabilities-retained-from-paniolo-300) and the
[3.0.1 patch notes](#patch-update-paniolo-301) above.

- `LineExtension` has three new record components. Direct constructor calls and record patterns
  need adapting; an already compiled call to the old constructor fails at runtime. Use its builder.
  `GrossPriceAdjustment` keeps its old constructor, but its record patterns also change.
- The new Factur-X default changes rule identifiers, severities and some totals for GROUP and
  INFORMATION lines. Review policies and expected validation results, or select `ZUGFERD_2_5`.
  Header taxes other than VAT (`OtherTax`) are rejected by the 1.10 rules.
- 2.0.0 reads stored JSON of 1.6.0. 1.6.0 rejects new JSON containing a `LineExtension` with
  `priceVariants`; update applications sharing that JSON together.
- Handle the stricter PDF/decimal input rules and document limits. CLI text escapes control
  characters; use JSON for machine-readable findings.

See the [complete migration notes](https://github.com/NaluKit/paniolo/blob/2.0.0/CHANGELOG.md#migration-to-200).

## Paniolo and Mustangproject in detail

| Area | Paniolo 3.0.1 | Mustangproject 2.27.0 | Practical difference |
| --- | --- | --- | --- |
| Integration model | Immutable records, builders, one facade | Mutable invoice classes and `IExportableTransaction` interfaces | Paniolo centralizes model checks; Mustang can expose existing application objects through interfaces. [P1, M1] |
| Java baseline | Java 21 required | Library POM targets Java 11; dependency/runtime compatibility must also be checked | Paniolo requires an upgrade or a separate Java 21 service for older applications. Mustang's recommended build JDK is not its declared bytecode target. [P2, M2] |
| Invoice XML | Read/write UBL 2.1 Invoice/CreditNote and CII D16B | CII import/export, UBL import, CII-to-UBL conversion | Direct writers in Paniolo versus a conversion stage for Mustang UBL output. Neither approach proves lossless conversion of all source extensions. [P1, M1, M3] |
| Factur-X / ZUGFeRD 2 | Six profiles; 1.10.0 / 2.6 default, 1.09.2 / 2.5 selectable for writer and rules | Corresponding profile support; ZUGFeRD 2.6 added in 2.27.0 | Select the actual release, profile and fields; a profile name alone does not establish field parity. [P1, P8, M4] |
| French EXTENDED-CTC-FR | Writing, reading, EXTENDED schema, CTC-FR and BR-FR rules, including documented multi-vendor content; buyer description writable since 1.4.0 | CTC-FR profile exposed in CLI | Shared profile name; full French field/rule parity has not been established here. [P1, P8, M4] |
| ZUGFeRD 1.0 | Read, validate, migrate to version 2; no new version-1 export | Version-1 provider, validation and upgrade paths | A concrete Mustang capability outside Paniolo's export scope. [P1, M4, M5] |
| Order-X | Separate order model; orders, changes, responses; BASIC and COMFORT; EXTENDED limited to COMFORT content | `OXPullProvider`, PDF embedding, Order-X validation paths | Both support Order-X. Paniolo does not claim complete EXTENDED content. [P1, M4, M5, M6] |
| Delivery notes | UBL 2.1 DespatchAdvice, Peppol mode, 1Lieferschein identifiers, CIDA XML/PDF | CIDA and UBL DespatchAdvice providers | Both have delivery-note support. Mustang's UBL provider declares UBL 2.2 and 1Lieferschein; this is not proof of Peppol BIS conformance. [P1, M7] |
| XML validation | Packaged EN 16931, KoSIT and FeRD/FNFE rules; optional extra EN 16931 check for BASIC/EN 16931 | XSD/Schematron, profile selection and XML reports | Compare rule releases, scenarios, severities and enabled stages; the extra EN check is off by default. [P1, P8, M5] |
| Arithmetic checks | Model calculates totals; optional validation calculation check | Calculators and validator arithmetic check, which can be disabled | Both calculate and check amounts. Import normalization and validation acceptance remain separate questions. [P1, M5] |
| PDF embedding/extraction | `paniolo-facturx` with PDFBox | Exporters/importers in `library` | Paniolo keeps PDF dependencies outside its XML module; Mustang also separates library, validator and CLI artifacts. [P2, M2] |
| PDF/A conformance | Optional `paniolo-pdfa` with veraPDF | PDF validation via validator module | Neither embedding XML nor rendering a PDF by itself demonstrates complete PDF/A and invoice conformance. [P1, M8] |
| Visual PDF | Model-based PDFBox layout for invoices, orders, quotations, delivery notes; PDF/A-3b by default, PDF/A-1b or PDF 1.7/2.0 preview; structured seller representatives in the footer since 1.5.0 | New CII visualization to HTML/PDF via XSLT/FOP in 2.27.0 | Different layout pipelines; Paniolo supports logo/fonts/colors/footer, not arbitrary layout templates. The additional PDF profiles and quotations were added in 1.0.0. [P1, P8, M9] |
| Document and PDF sizes | 20 MiB XML, 100 MiB PDF/JSON by default; viewer documents 100 MiB/reports 64 MiB; 2,000,000 rendered text characters; up to 1,000 attachments, 100 MiB each/256 MiB combined, including embedding | Equivalent combined settings not established by the reviewed sources | Check the documented configurable and fixed limits against real inputs; no general memory-safety superiority is inferred. [P7, P8] |
| Browser view | XML/PDF web component, attachments, validation reports, de/en/fr; verdict needs a matching report and explicit source trust; EXTENDED price details | HTML visualization; validation-log visualization | Paniolo provides an embeddable interactive component; both provide human-readable views. [P3, M9] |
| Received documents | STRICT, LENIENT, LENIENT_KEEP_LINES; original XML/stated amounts via `importInvoice`; strict PDF and decimal input limits | Invoice import with configurable recalculation behavior | Check warnings and preserved values separately from validation acceptance. [P4, P8, M1] |
| Quotations | PDF, optional lines, conversion to invoice, JSON and CLI; **since 1.0.0**, no quotation XML | Equivalent workflow not established in reviewed sources | A documented Paniolo workflow, not a claim that Mustang cannot represent any quotation data. [P5] |
| JSON and command line | Optional JSON module with size/token limits and strict duplicate/enum checks; CLI for conversion, validation, PDF and visualization | Jackson integration and CLI actions | These capabilities exist in both ecosystems; commands and models differ. [P1, P8, M2, M4] |
| Migration | Adapter built against 2.27.0; corrected discount/missing-rate/delivery mappings; explicit recipient-account role and stricter payment-code/text loss reporting | Existing application interfaces and objects remain usable | Profile decisions and loss handling remain necessary; older 2.26.0 use has documented test-matrix limits. [P6, P8] |

The extraction recheck found **all 24 Order-X documents extractable with both
libraries, with byte-identical XML**. There is no Paniolo extraction disadvantage from those
24 files. The 31 December release study repeats this control with Paniolo 3.0.1 and Mustang
2.27.0; it is separate from semantic Order-X field coverage. See the
[dated corpus and extraction results](docs/performance-comparison.md#fixed-xml-corpus-fresh-pdf-extraction-and-large-invoices).

### Where Mustang remains a better fit

An existing Mustang integration can retain its export interfaces and operational behavior without
a model migration. Version-1 ZUGFeRD generation is a concrete additional export path. Its library
also declares an older Java target, although the chosen artifacts and dependencies still determine
the usable runtime. Paniolo's immutable model and Java 21 requirement are deliberate constraints.
There is no new evidence here for a general speed, memory, compatibility, or conformance winner.

### Paniolo boundaries that matter in a decision

- No Peppol access point, portal submission, or mail delivery.
- Official Peppol Despatch Advice rules must be supplied separately. Packaged XSD checks alone
  do not establish Peppol conformity.
- Order-X EXTENDED carries COMFORT content; full EXTENDED expressiveness is not claimed.
- XRechnung extension sub-lines and third-party payments are limited to UBL Invoice.
- The built-in PDF layout has documented customization limits; arbitrary PDF-to-PDF/A conversion
  is outside scope.
- A Mustang mapping can lose information or require a business decision. `losses()` must be
  evaluated; the adapter is not a drop-in replacement.
- Quotations and the additional PDF profiles belong to 1.0.0; the new import/deviation guards
  and decoding limits belong to 1.0.1. The old `1.0.0-rc02` baseline does not include them.
- The 1.4.0 buyer-description fix applies to the two EXTENDED profiles only; it does not remove
  other profile-specific writer restrictions or establish lossless handling of every valid invoice.
- The representative names and label added in 1.5.0 are PDF/JSON data, not invoice XML fields.
  An XML roundtrip does not preserve that structured list.
- The model does not implement every EN 16931 code or extension; for example VAT category B
  is rejected, not mapped to another category. EN 16931:2026 / XRechnung 4.0 are outside the
  currently supported rule baseline. See the [documented limits](README.md#scope).

The 3.0.1 [public corpus documentation](https://github.com/NaluKit/paniolo/blob/3.0.1/test-paniolo-invoice-corpus/README.md)
records 386 files: **291 accepted and 95 rejected** under the selected/default rules, with
four valid files that the model cannot read (VAT category B and three legacy COMFORT invoices
lacking a line VAT block). The changed split reflects the new rule baseline, not a measured
drop in defects. Per-file fidelity exceptions include empty attachments and cross-syntax
export restrictions. Regression success includes these boundaries, rather than proving full
import fidelity. phlox provides templates and PDF/UA outside Paniolo's built-in layout;
Imixs adds KSeF, while phive offers a broader national-rule catalogue.

## Other libraries and tools

These projects solve different parts of the problem. The rows describe documented scope,
not a ranking or an assertion of complete standards coverage.

| Project | Documented scope | Difference from Paniolo | Evidence |
| --- | --- | --- | --- |
| **Kaltblut** | Java 17+; detection, XML/attachment extraction, hybrid carrier checks, optional veraPDF integration, CLI; Apache-2.0 | A receiving/container specialist. XML business validation is delegated to phive rules; invoice creation and layouts are outside its stated purpose. | [README](https://github.com/phax/kaltblut#readme) |
| **Imixs e-invoice** | Java 11 target; dependency-free XML processing; CII and Polish KSeF FA(3) read/write, UBL read-only; template-based model; MIT | KSeF is an additional format absent from Paniolo's documented scope. PDF embedding and a bundled official validation engine are not provided by the documented workflow. | [README](https://github.com/imixs/e-invoice#readme), [POM](https://github.com/imixs/e-invoice/blob/main/pom.xml) |
| **invoice4j** | Java 23+; invoice model, calculation, CII/UBL, XSD and KoSIT validation, Factur-X PDF read/write examples; Apache-2.0 | Direct invoice-library alternative, not XML-only. Paniolo additionally documents orders, delivery notes and a browser viewer. PEPPOL is marked planned in invoice4j's standards/roadmap sections despite the broader introduction. | [README](https://github.com/jcodeforge/invoice4j#readme) |
| **ESJ 1.3.0** | Java-17 target; semantic BT/BG JSON, CII/UBL, derived totals, official/native validation, HTML/PDF/A-3b and hybrid import/export; Apache-2.0 | Adds profile-specific Factur-X 1.10 rules and Peppol pack recipes. GROUP/INFORMATION lines are omitted with diagnostics, and EN 16931:2026 remains a partial preview without XML bindings. These differ from Paniolo's model choices; no full field/runtime parity is established. | [tagged README](https://github.com/bsnsoft/esj/blob/v1.3.0/README.md), [release](https://github.com/bsnsoft/esj/releases/tag/v1.3.0) |
| **Gallop** | CII writer for supplied amounts; MIT; public source, README version 3.0.0 | Explicitly performs neither calculations nor validation. Useful when amounts already come from another system. | [README](https://github.com/codebarista-de/gallop) |
| **phlox 0.7.0** | Java 17+; UBL/CII visualization, templates, five languages, HTML/text/PDF, PDF/A-2/3 and PDF/UA-1, CII hybrid output; Apache-2.0 | More flexible templates and accessible PDF output than Paniolo's built-in layout; no invoice business-rule validation or general invoice XML writer. | [tagged README](https://github.com/phax/phlox/blob/phlox-parent-pom-0.7.0/README.md) |
| **Konik** | ZUGFeRD model, schema/semantic/profile validation, PDF embedding/extraction through carriage modules; AGPL v3 or later; explicitly EOL | Relevant to legacy integrations. Do not infer current XRechnung or Factur-X 2 coverage from its older ZUGFeRD feature list. | [README](https://github.com/konik-io/konik#readme) |
| **Swiss QR Bill for Java 4.0.0** | Java 17+; Swiss payment slips as PDF/SVG/PNG, QR decoding, bill-data validation, adding slips to PDFs; MIT | Complement for Swiss payments, rather than an EN 16931 invoice processor. The former generic “QR Invoice Library” label is resolved here to this named project. | [README](https://github.com/manuelbl/SwissQRBill#readme) |
| **ph-ubl / ph-cii** | Schema-oriented Java read/write libraries for UBL and UN/CEFACT CII | Broader XML building blocks for applications that want schema models. Paniolo adds a business model, calculations, profile workflows and PDF integration; it is not a general implementation of every UBL document type. | [ph-ubl](https://github.com/phax/ph-ubl), [ph-cii](https://github.com/phax/ph-cii) |
| **phive + phive-rules** | Validation engine plus separately maintained, versioned national and Peppol rule sets; current README changelogs include phive 13.0.2 and phive-rules 5.1.4 (published 7 and 17 December 2026) | Suitable when validation across many jurisdictions is the main requirement; not an invoice authoring/PDF-layout library. Structured validation reports are not exclusive to Paniolo. The new rule catalogue includes future-effective Peppol rules; availability is not the same as current applicability. | [engine](https://github.com/phax/phive), [rules](https://github.com/phax/phive-rules) |
| **KoSIT Validator** | Scenario-based XSD/Schematron engine, XML reports, embedded API, CLI and daemon; Apache-2.0 | Useful as an independent validation integration. The engine needs a separate XRechnung scenario package; Paniolo packages rules and adds creation, import and PDF workflows. | [engine](https://github.com/itplr-kosit/validator), [XRechnung configuration](https://github.com/itplr-kosit/validator-configuration-xrechnung) |

The [full catalogue](docs/library-comparison/catalogue.md) additionally covers country formats,
both EN16931 syntax converters, the edition updater/purifier, hybrid/Peppol conversion pipelines,
VEFA, Java PDF SDKs, AS4/KSeF transport and remote SDKs. These are complementary components,
not all complete invoice libraries. Konik is EOL; the original Oxalis is frozen in favor of
Oxalis-NG. Source-only or inaccessible projects are marked separately.

## Choosing by requirement

| Requirement | Candidates and trade-off |
| --- | --- |
| Existing Mustang application with no migration budget | Keep Mustang; use Paniolo's adapter only after checking profile mappings and losses. |
| Java 21, immutable business objects, direct UBL/CII output, optional PDF | Paniolo 3.0.1; use the versioned API reference for the released behavior. |
| New ZUGFeRD 1.0 output | Mustang has a version-1 provider; Paniolo deliberately offers migration instead. |
| Hybrid-PDF intake and carrier validation | Kaltblut, potentially combined with phive for XML business rules. |
| Dependency-free XML processing or Polish KSeF | Imixs; UBL output needs a different component. |
| Invoice-focused model/calculation/PDF alternative on Java 23+ | Evaluate invoice4j against the required profiles; do not count planned PEPPOL support as delivered. |
| Broad UBL document families or multi-country validation | ph-ubl/ph-cii plus phive/phive-rules, with application integration work. |
| Dedicated XRechnung scenario validation | KoSIT Validator plus the matching configuration release. |
| Swiss payment slips | Swiss QR Bill alongside the invoice processor. |

## Release engineering and CI/CD

This section uses **Paniolo 3.0.1 release evidence**, independently hashed and recounted
on 31 December 2026 as part of the release performance study.

| Aspect | Paniolo 3.0.1 | Mustangproject 2.27.0 |
| --- | --- | --- |
| Verification | Java 21/25, public invoice corpus, separate viewer/browser job | Java 11 Maven verify in the reviewed workflow |
| Release gates | Verification, script checks, dry run, dependency scan and browser checks precede deployment | Equivalent combined gate chain not established by the reviewed tagged workflow |
| Distribution | Maven deployment/signing and GitHub release/evidence collection | Published Maven artifacts and CLI JAR |
| Release evidence | Module SBOMs including bundled-resource inventory, SHA-256, Dependency-Check, test evidence and provenance | No equivalent evidence bundle exposed by the 2.27.0 GitHub release |

The [3.0.1 release run](https://github.com/NaluKit/paniolo/actions/runs/52954072397)
completed successfully on a push at tag commit `d3b71ee9e4289f97eb56238e4a5627f5a570f22f`.
Java 21/25 verification, browser tests, script checks, dry run, dependency scan and deployment
passed. The PR-only release-check and scheduled check-versions jobs were skipped in that run.

The published test manifest/archive agree with their external checksums; all **827**
listed file hashes were verified. Counting individual Surefire/Failsafe cases, including nested
suites, gives **2,250 cases per Java version**, no errors/failures and **5 skips**.
The skips comprise the conditional SBOM license test and four adapter import checks for APIs
that are absent from Mustang 2.27.0; they do not prove successful integration of those newer
APIs with 2.27.0. The viewer/browser job has **80 cases**, no errors/failures/skips.
These are published release results, not a fresh local reactor or viewer test run. Job counts
are not added as unique tests, and not every release asset was independently rebuilt here.

Sources: [Paniolo 3.0.1 workflow](https://github.com/NaluKit/paniolo/blob/3.0.1/.github/workflows/build.yaml),
[release assets](https://github.com/NaluKit/paniolo/releases/tag/3.0.1),
[3.0.1 performance and CI register](docs/library-comparison/sources-2026-12-31-repeat-performance-ci.json),
[Mustang tagged workflow](https://github.com/ZUGFeRD/mustangproject/blob/core-2.27.0/.github/workflows/maven.yml).
Evidence of automation does not establish a general correctness, security or performance winner.

## Sources and review method

The [31 December afternoon performance repeat and CI supplement](docs/library-comparison/sources-2026-12-31-repeat-performance-ci.json)
records the fresh 3.0.1 measurements and independently verified release test evidence.
Other external-library reviews retain their stated dates.

The [31 December performance and CI supplement](docs/library-comparison/sources-2026-12-31-performance-ci.json)
records the fresh 3.0.1 measurements and independently verified release test evidence.
Other external-library reviews retain their stated dates.

For the earlier feature-only review on 31 December, the 3.0.1 release record, README, changelog, versioned
API and corpus documentation were checked. The [patch source register](docs/library-comparison/sources-2026-12-31.json)
records that earlier feature-review scope. The 31 December performance and CI supplement
above supersedes its retained measurement/CI baselines.

For the 26 December update, the Paniolo 3.0.0 release record and nine tagged documents
(README, changelog, API, viewer, PDF, JSON, adapter, validation and corpus documentation)
were checked. The [new source register](docs/library-comparison/sources-2026-12-26.json)
records that earlier feature-review scope. The [performance and CI supplement](docs/library-comparison/sources-2026-12-26-performance-ci.json)
records the subsequent fresh 3.0.0 measurements and independently verified 3.0.0 test evidence.
Other external-library reviews retain their stated dates.

Paniolo 2.0.0 and Mustang 2.27.0 release metadata, selected tagged sources, build configuration
and documented changes were checked on 24 December. Documentation and release metadata for
the 41 catalogue repositories were fetched again; newer selected versions and the distinction
between tagged/default-branch sources are recorded in the [catalogue](docs/library-comparison/catalogue.md)
and [source register](docs/library-comparison/sources-2026-12-24.json). Manufacturer pages were
checked where accessible; DevExpress retains its explicitly dated earlier evidence.
A README or POM can lag a release. Java compiler targets are not runtime certifications.
Feature documentation alone proves no complete field parity, lossless conversion, current
rule applicability or benchmark result.

| ID | Source |
| --- | --- |
| P1 | [Paniolo scope and format limits](README.md#scope) |
| P2 | [Parent modules](pom.xml), [model POM](paniolo-shared-model/pom.xml), [XML POM](paniolo/pom.xml), [PDF POM](paniolo-facturx/pom.xml), [viewer POM](paniolo-visualizer/pom.xml) |
| P3 | [Paniolo viewer](paniolo-visualizer/README.md) |
| P4 | [Paniolo facade: importInvoice, read and export](paniolo/src/main/java/io/github/nalukit/paniolo/Paniolo.java) |
| P5 | [Release history and feature versions](CHANGELOG.md), [3.0.1 API](https://github.com/NaluKit/paniolo/blob/3.0.1/docs/api/3.0.1.md) |
| P6 | [Mustang adapter](paniolo-mustang/README.md), [migration guide](docs/migration-mustang.md) |
| P7 | [Attachment and decoding limits](paniolo-facturx/README.md#attachments), [viewer limits](paniolo-visualizer/README.md#limits), [1.0.1 changelog](CHANGELOG.md) |
| P8 | [Tagged 3.0.1 changelog](https://github.com/NaluKit/paniolo/blob/3.0.1/CHANGELOG.md) |
| M1 | [Published library sources 2.27.0](https://repo.maven.apache.org/maven2/org/mustangproject/library/2.27.0/library-2.27.0-sources.jar) |
| M2 | [Tagged parent POM](https://github.com/ZUGFeRD/mustangproject/blob/core-2.27.0/pom.xml), [library POM](https://github.com/ZUGFeRD/mustangproject/blob/core-2.27.0/library/pom.xml) |
| M3 | [CII-to-UBL path](https://github.com/ZUGFeRD/mustangproject/blob/core-2.27.0/library/src/main/java/org/mustangproject/CII/CIIToUBL.java) |
| M4 | [CLI formats, profiles and actions](https://github.com/ZUGFeRD/mustangproject/blob/core-2.27.0/Mustang-CLI/src/main/java/org/mustangproject/commandline/Main.java) |
| M5 | [Published validator sources 2.27.0](https://repo.maven.apache.org/maven2/org/mustangproject/validator/2.27.0/validator-2.27.0-sources.jar) |
| M6 | [Order-X provider](https://github.com/ZUGFeRD/mustangproject/blob/core-2.27.0/library/src/main/java/org/mustangproject/ZUGFeRD/OXPullProvider.java) |
| M7 | [UBL delivery-note provider](https://github.com/ZUGFeRD/mustangproject/blob/core-2.27.0/library/src/main/java/org/mustangproject/ZUGFeRD/UBLDAPullProvider.java) |
| M8 | [Mustang PDF validator](https://github.com/ZUGFeRD/mustangproject/blob/core-2.27.0/validator/src/main/java/org/mustangproject/validator/PDFValidator.java) |
| M9 | [Mustang visualizer](https://github.com/ZUGFeRD/mustangproject/blob/core-2.27.0/library/src/main/java/org/mustangproject/ZUGFeRD/ZUGFeRDVisualizer.java) |
| M10 | [Mustang 2.27.0 release](https://github.com/ZUGFeRD/mustangproject/releases/tag/core-2.27.0) |

A previous comparison tested 168 invoices on **31 October 2026** against an older Paniolo
revision and Mustang 2.26.0. Its import and validation differences, and performance measurements,
are historical findings with different configurations. They are not reused as current figures.
The 31 December 2026 [performance study](docs/performance-comparison.md) uses fixed document
bytes and explicit rule/options/resource settings. Broader field-fidelity comparisons still
require separate checks of preserved values; timing alone does not establish fidelity.
