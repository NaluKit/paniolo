# Library Comparison

Reviewed on **11 December 2026** against published **Paniolo 1.6.0**
(`ad843bf231c931c0f603dc09682496de00c917c1`) and **Mustangproject 2.27.0**
(`41bbf47dcd72590bb01e8308ae3defaeb8134d64`). Both release records were fetched.
The other candidates' documentation was reviewed again; releases and source-only projects
are distinguished in the [expanded Java library catalogue](docs/library-comparison/catalogue.md).
It includes ESJ, invoice4j, Imixs, Gallop, schema/conversion libraries, validators, PDF SDKs,
transport components, cloud clients and legacy projects, with a feature matrix and sources.

This is a documentation and selected-source comparison, not a new joint performance,
load or conformance test of these releases. The [performance comparison](docs/performance-comparison.md)
retains its own dates and versions, including development-build observations; none are
relabelled as measurements of 1.6.0 versus 2.27.0. “Not documented” means insufficient
evidence, rather than proof that an integration cannot provide a function.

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

## Changes in Paniolo 1.6.0 and Mustangproject 2.27.0

| Area | Paniolo 1.6.0 | Mustangproject 2.27.0 |
| --- | --- | --- |
| Factur-X / ZUGFeRD | Adds selectable Factur-X 1.10.0 / ZUGFeRD 2.6.0 rules through `FacturXRules.zugferd26()`. The default remains 1.09.2 / 2.5.2. | Adds ZUGFeRD 2.6 support. |
| EXTENDED | Effective net unit price/base quantity (BT-X-623/624) in XML, PDF and viewer; accepts the documented partial parties without a postal address. | Do not infer field parity from the shared profile name. |
| Diagnostics and integration | Fallback IDs for id-less Schematron findings, stable automatic module names, proprietary payment account import from Mustang 2.27. | Adds an option to fail validation on warnings; fixes import/export and JSON-reference cases. |
| Visualization | Delivery-note reference and due-date layout changes; previous representative/footer features remain. | New CII HTML/PDF visualization; the release also fixes the reported visualization script-injection vulnerability. |
| Very large invoices | XSLT optimization documented with separately dated workstation measurements. | No fresh comparative measurements accompany this feature review. |

Sources: [Paniolo changelog](https://github.com/NaluKit/paniolo/blob/1.6.0/CHANGELOG.md),
[1.6.0 API](https://github.com/NaluKit/paniolo/blob/1.6.0/docs/api/1.6.0.md),
[Mustang release notes](https://github.com/ZUGFeRD/mustangproject/releases/tag/core-2.27.0).
The new ZUGFeRD rules have an effective date of 4 January 2027; their availability is separate
from applicability. Supporting ZUGFeRD 2.6 does not establish EN 16931:2026 support.

## Paniolo and Mustangproject in detail

| Area | Paniolo 1.6.0 | Mustangproject 2.27.0 | Practical difference |
| --- | --- | --- | --- |
| Integration model | Immutable records, builders, one facade | Mutable invoice classes and `IExportableTransaction` interfaces | Paniolo centralizes model checks; Mustang can expose existing application objects through interfaces. [P1, M1] |
| Java baseline | Java 21 required | Library POM targets Java 11; dependency/runtime compatibility must also be checked | Paniolo requires an upgrade or a separate Java 21 service for older applications. Mustang's recommended build JDK is not its declared bytecode target. [P2, M2] |
| Invoice XML | Read/write UBL 2.1 Invoice/CreditNote and CII D16B | CII import/export, UBL import, CII-to-UBL conversion | Direct writers in Paniolo versus a conversion stage for Mustang UBL output. Neither approach proves lossless conversion of all source extensions. [P1, M1, M3] |
| Factur-X / ZUGFeRD 2 | MINIMUM, BASIC WL, BASIC, EN 16931, EXTENDED, XRECHNUNG | Corresponding profile support; ZUGFeRD 2.6 added in 2.27.0 | Select and test the actual profile and fields; a profile name alone does not establish field parity. [P1, M4] |
| French EXTENDED-CTC-FR | Writing, reading, EXTENDED schema, CTC-FR and BR-FR rules, including documented multi-vendor content; buyer description writable since 1.4.0 | CTC-FR profile exposed in CLI | Shared profile name; full French field/rule parity has not been established here. [P1, P8, M4] |
| ZUGFeRD 1.0 | Read, validate, migrate to version 2; no new version-1 export | Version-1 provider, validation and upgrade paths | A concrete Mustang capability outside Paniolo's export scope. [P1, M4, M5] |
| Order-X | Separate order model; orders, changes, responses; BASIC and COMFORT; EXTENDED limited to COMFORT content | `OXPullProvider`, PDF embedding, Order-X validation paths | Both support Order-X. Paniolo does not claim complete EXTENDED content. [P1, M4, M5, M6] |
| Delivery notes | UBL 2.1 DespatchAdvice, Peppol mode, 1Lieferschein identifiers, CIDA XML/PDF | CIDA and UBL DespatchAdvice providers | Both have delivery-note support. Mustang's UBL provider declares UBL 2.2 and 1Lieferschein; this is not proof of Peppol BIS conformance. [P1, M7] |
| XML validation | Packaged EN 16931, KoSIT XRechnung, FeRD/FNFE rules; structured findings | XSD/Schematron, profile selection and XML reports | Bundled rules are not exclusive. Compare rule releases, scenarios, severity and enabled stages. [P1, M5] |
| Arithmetic checks | Model calculates totals; optional validation calculation check | Calculators and validator arithmetic check, which can be disabled | Both calculate and check amounts. Import normalization and validation acceptance remain separate questions. [P1, M5] |
| PDF embedding/extraction | `paniolo-facturx` with PDFBox | Exporters/importers in `library` | Paniolo keeps PDF dependencies outside its XML module; Mustang also separates library, validator and CLI artifacts. [P2, M2] |
| PDF/A conformance | Optional `paniolo-pdfa` with veraPDF | PDF validation via validator module | Neither embedding XML nor rendering a PDF by itself demonstrates complete PDF/A and invoice conformance. [P1, M8] |
| Visual PDF | Model-based PDFBox layout for invoices, orders, quotations, delivery notes; PDF/A-3b by default, PDF/A-1b or PDF 1.7/2.0 preview; structured seller representatives in the footer since 1.5.0 | New CII visualization to HTML/PDF via XSLT/FOP in 2.27.0 | Different layout pipelines; Paniolo supports logo/fonts/colors/footer, not arbitrary layout templates. The additional PDF profiles and quotations were added in 1.0.0. [P1, P8, M9] |
| PDF resource limits | 1.0.1: at most 1,000 attachments, 100 MiB per attachment and 256 MiB combined; bounded filter decoding and predictor rows; viewer inflation budgets | No equivalent limit configuration established by the reviewed sources | Paniolo documents explicit rejection limits, not a general guarantee against all PDF memory exhaustion; PDFBox object-stream expansion remains outside these attachment limits. [P7] |
| Browser view | Client-side web component, XML/PDF input, attachments, validation view, de/en/fr; BT-8 meanings and corrected CII credit note display in 1.4.0 | HTML visualization; validation-log visualization | Paniolo provides an embeddable interactive component; both provide human-readable views. [P3, M9] |
| Received documents | STRICT, LENIENT and LENIENT_KEEP_LINES; original XML and stated amounts through `importInvoice`; deviation guard | Invoice import with configurable recalculation behavior | Test supplier documents and retain originals. The historical import comparison is not evidence for the current revision. [P4, M1] |
| Quotations | PDF, optional lines, conversion to invoice, JSON and CLI; **since 1.0.0**, no quotation XML | Equivalent workflow not established in reviewed sources | A documented Paniolo workflow, not a claim that Mustang cannot represent any quotation data. [P5] |
| JSON and command line | Optional JSON module, including seller representatives since 1.5.0; CLI for conversion, validation, PDF and visualization | Jackson integration and CLI actions | These capabilities exist in both ecosystems; commands and models differ. [P1, P8, M2, M4] |
| Migration | Adapter compiled against 2.26.0, also checked with 2.27.0; proprietary accounts mapped, unknown getters/lost values reported | Existing application interfaces and objects remain usable | Migration is incremental but requires profile decisions and acceptance of any reported losses. [P6] |

The historical extraction recheck found **all 24 Order-X documents extractable with both
libraries, with byte-identical XML**. There is no Paniolo extraction disadvantage from those
24 files. This is separate from semantic Order-X field coverage and is not a new run of the
current releases; see the [dated corpus and extraction results](docs/performance-comparison.md#snapshot-corpus-and-very-large-invoices).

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

The 1.6.0 [public corpus documentation](https://github.com/NaluKit/paniolo/blob/1.6.0/test-paniolo-invoice-corpus/README.md)
records 386 files: 280 accepted and 106 rejected, with four valid files that the model cannot
read (VAT category B and three legacy COMFORT invoices lacking a line VAT block). EXTENDED
line attachments are a documented fidelity exception. Regression success includes these known
boundaries; it is not proof of complete import fidelity. phlox provides template-driven output
and PDF/UA that Paniolo's built-in layout does not offer; Imixs adds KSeF, while phive offers a
broader national-rule catalogue.

## Other libraries and tools

These projects solve different parts of the problem. The rows describe documented scope,
not a ranking or an assertion of complete standards coverage.

| Project | Documented scope | Difference from Paniolo | Evidence |
| --- | --- | --- | --- |
| **Kaltblut** | Java 17+; detection, XML/attachment extraction, hybrid carrier checks, optional veraPDF integration, CLI; Apache-2.0 | A receiving/container specialist. XML business validation is delegated to phive rules; invoice creation and layouts are outside its stated purpose. | [README](https://github.com/phax/kaltblut#readme) |
| **Imixs e-invoice** | Java 11 target; dependency-free XML processing; CII and Polish KSeF FA(3) read/write, UBL read-only; template-based model; MIT | KSeF is an additional format absent from Paniolo's documented scope. PDF embedding and a bundled official validation engine are not provided by the documented workflow. | [README](https://github.com/imixs/e-invoice#readme), [POM](https://github.com/imixs/e-invoice/blob/main/pom.xml) |
| **invoice4j** | Java 23+; invoice model, calculation, CII/UBL, XSD and KoSIT validation, Factur-X PDF read/write examples; Apache-2.0 | Direct invoice-library alternative, not XML-only. Paniolo additionally documents orders, delivery notes and a browser viewer. PEPPOL is marked planned in invoice4j's standards/roadmap sections despite the broader introduction. | [README](https://github.com/jcodeforge/invoice4j#readme) |
| **ESJ 1.0.2** | Java 17 target; semantic BT/BG JSON, CII/UBL readers/writers, derived totals, official and native validation, HTML/PDF/A-3b and hybrid import/export; Apache-2.0 | A close invoice-workflow alternative. Its own validation states and rule layers must be compared explicitly; no field-for-field or runtime parity is established. | [tagged README](https://github.com/bsnsoft/esj/blob/v1.0.2/README.md) |
| **Gallop** | CII writer for supplied amounts; MIT; public source, README version 3.0.0 | Explicitly performs neither calculations nor validation. Useful when amounts already come from another system. | [README](https://github.com/codebarista-de/gallop) |
| **phlox 0.7.0** | Java 17+; UBL/CII visualization, templates, five languages, HTML/text/PDF, PDF/A-2/3 and PDF/UA-1, CII hybrid output; Apache-2.0 | More flexible templates and accessible PDF output than Paniolo's built-in layout; no invoice business-rule validation or general invoice XML writer. | [tagged README](https://github.com/phax/phlox/blob/phlox-parent-pom-0.7.0/README.md) |
| **Konik** | ZUGFeRD model, schema/semantic/profile validation, PDF embedding/extraction through carriage modules; AGPL v3 or later; explicitly EOL | Relevant to legacy integrations. Do not infer current XRechnung or Factur-X 2 coverage from its older ZUGFeRD feature list. | [README](https://github.com/konik-io/konik#readme) |
| **Swiss QR Bill for Java** | Swiss payment slips as PDF/SVG/PNG, QR decoding, bill-data validation, adding slips to PDFs; MIT | Complement for Swiss payments, rather than an EN 16931 invoice processor. The former generic “QR Invoice Library” label is resolved here to this named project. | [README](https://github.com/manuelbl/SwissQRBill#readme) |
| **ph-ubl / ph-cii** | Schema-oriented Java read/write libraries for UBL and UN/CEFACT CII | Broader XML building blocks for applications that want schema models. Paniolo adds a business model, calculations, profile workflows and PDF integration; it is not a general implementation of every UBL document type. | [ph-ubl](https://github.com/phax/ph-ubl), [ph-cii](https://github.com/phax/ph-cii) |
| **phive + phive-rules** | Validation engine plus separately maintained, versioned national and Peppol rule sets; current README changelogs include phive 13.0.2 and phive-rules 5.1.2 (published 7 and 9 December 2026) | Suitable when validation across many jurisdictions is the main requirement; not an invoice authoring/PDF-layout library. Structured validation reports are not exclusive to Paniolo. The new rule catalogue includes future-effective Peppol rules; availability is not the same as current applicability. | [engine](https://github.com/phax/phive), [rules](https://github.com/phax/phive-rules) |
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
| Java 21, immutable business objects, direct UBL/CII output, optional PDF | Paniolo 1.6.0; use the versioned API reference for the released behavior. |
| New ZUGFeRD 1.0 output | Mustang has a version-1 provider; Paniolo deliberately offers migration instead. |
| Hybrid-PDF intake and carrier validation | Kaltblut, potentially combined with phive for XML business rules. |
| Dependency-free XML processing or Polish KSeF | Imixs; UBL output needs a different component. |
| Invoice-focused model/calculation/PDF alternative on Java 23+ | Evaluate invoice4j against the required profiles; do not count planned PEPPOL support as delivered. |
| Broad UBL document families or multi-country validation | ph-ubl/ph-cii plus phive/phive-rules, with application integration work. |
| Dedicated XRechnung scenario validation | KoSIT Validator plus the matching configuration release. |
| Swiss payment slips | Swiss QR Bill alongside the invoice processor. |

## Release engineering and CI/CD

Paniolo has a substantially broader documented automation and evidence chain. Mustang also
has CI: its tagged workflow runs Maven verify on Java 11 for pushes and pull requests.
The distinction is the visible release gates and retained evidence, not the mere existence of CI.

| Aspect | Paniolo | Mustangproject |
| --- | --- | --- |
| Verification | Java 21/25, public invoice corpus, separate browser job | Java 11 Maven verify in the reviewed workflow |
| Release gates | Consistency/script checks, dry run and dependency scan with database-age checks | Equivalent combined gates not established by the reviewed workflow |
| Distribution | Maven deployment/signing and GitHub release/evidence collection in workflows | Maven artifacts and a released CLI JAR; no matching deployment workflow in tag 2.27.0 |
| Permanent release evidence | Per-module SBOMs, SHA-256, Dependency-Check, test-evidence files and build provenance | The 2.27.0 GitHub release exposes one CLI JAR, without an equivalent evidence bundle there |
| Rebuild checks | Documented reproducible build and Central byte comparisons; Javadoc exception disclosed | Equivalent automated byte comparisons not established |

For **1.6.0**, GitHub assets were created by a **manually dispatched recovery workflow**,
not a demonstrated fully unattended end-to-end release. Its successful run includes Central
JAR comparisons, test-evidence collection, attestation and release creation. The release notes
disclose that one non-reproducible Javadoc JAR was taken from Central. This remains stronger
visible release traceability; it does not prove that the entire release required no intervention.
No new local full-reactor/browser run or independent download/rebuild of every release asset
was performed for this documentation change, and no old test counts are relabelled as 1.6.0.

Sources: [tagged Paniolo workflow](https://github.com/NaluKit/paniolo/blob/1.6.0/.github/workflows/build.yaml),
[successful recovery run](https://github.com/NaluKit/paniolo/actions/runs/48811780197),
[1.6.0 release assets](https://github.com/NaluKit/paniolo/releases/tag/1.6.0),
[Mustang workflow](https://github.com/ZUGFeRD/mustangproject/blob/core-2.27.0/.github/workflows/maven.yml),
[2.27.0 assets and fixes](https://github.com/ZUGFeRD/mustangproject/releases/tag/core-2.27.0).
These observations concern public workflows and evidence; they do not establish the absence
of other internal release processes or a general correctness, security or performance winner.

## Sources and review method

Paniolo 1.6.0 and Mustang 2.27.0 release metadata, selected tagged sources, build configuration
and documented changes were checked on 11 December. External projects were rediscovered and
their documentation reviewed; release-pinned and default-branch evidence are distinguished in
the [catalogue](docs/library-comparison/catalogue.md) and its
[source register](docs/library-comparison/sources-2026-12-11.json). A README or POM can lag a
published release: Mustang's tagged README still shows 2.25.0 while its tag/POM/release identify
2.27.0; the EN16931 updater has a 0.9.0 release despite a stale “not released yet” README.
Java compiler targets are not runtime certifications. Feature documentation alone proves no
complete field parity, lossless conversion, current rule applicability or benchmark result.

| ID | Source |
| --- | --- |
| P1 | [Paniolo scope and format limits](README.md#scope) |
| P2 | [Parent modules](pom.xml), [model POM](paniolo-shared-model/pom.xml), [XML POM](paniolo/pom.xml), [PDF POM](paniolo-facturx/pom.xml), [viewer POM](paniolo-visualizer/pom.xml) |
| P3 | [Paniolo viewer](paniolo-visualizer/README.md) |
| P4 | [Paniolo facade: importInvoice, read and export](paniolo/src/main/java/io/github/nalukit/paniolo/Paniolo.java) |
| P5 | [Release history and feature versions](CHANGELOG.md), [1.6.0 API](https://github.com/NaluKit/paniolo/blob/1.6.0/docs/api/1.6.0.md) |
| P6 | [Mustang adapter](paniolo-mustang/README.md), [migration guide](docs/migration-mustang.md) |
| P7 | [Attachment and decoding limits](paniolo-facturx/README.md#attachments), [viewer limits](paniolo-visualizer/README.md#limits), [1.0.1 changelog](CHANGELOG.md) |
| P8 | [Tagged 1.6.0 changelog](https://github.com/NaluKit/paniolo/blob/1.6.0/CHANGELOG.md) |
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
A new comparison would need identical document bytes, fixed rule releases and profiles,
matched arithmetic/PDF-A options, and separate checks of acceptance, preserved values and timing.
