# Paniolo Validation

The package `io.github.nalukit.paniolo.validation` of [`paniolo`](../README.md) checks XML against
XSD and compiled Schematron business rules: XRechnung and EN 16931 invoices, the Factur-X profiles,
Order-X, and any rules you compile yourself. It is based on Saxon-HE.

> Most applications use the validation through the [`Paniolo`](../README.md) facade, which
> detects the document type and selects the profile (`paniolo.validate(xml)`). Use
> `InvoiceValidator` directly when you want to choose the profile yourself or validate without the
> facade. The website has a complete example with typical rule violations and their fixes:
> [validate an XRechnung in Java](https://www.nalukit.org/content/paniolo/validate-xrechnung.html).

## Validate against XRechnung

Add [paniolo-rules](../../paniolo-rules/README.md) for the official KoSIT
rules, or extract a KoSIT validator configuration bundle yourself, and select a matching profile:

```java
import io.github.nalukit.paniolo.rules.xrechnung.XrechnungRules;
import io.github.nalukit.paniolo.validation.InvoiceValidator;
import io.github.nalukit.paniolo.validation.ValidationProfile;

import java.nio.file.Files;
import java.nio.file.Path;

var profile = ValidationProfile.xrechnung(XrechnungRules.bundle(), // or Path.of("/path/to/kosit-bundle")
                                          ValidationProfile.Syntax.UBL_INVOICE);
var validator = new InvoiceValidator(profile);
var result = validator.validate(Files.readAllBytes(Path.of("invoice.xml")));

if (!result.isValid()) {
  result.messages()
        .forEach(message -> System.out.printf("%s %s %s: %s%n",
                                              message.severity(),
                                              message.ruleId(),
                                              message.location(),
                                              message.message()));
}
```

| Profile           | XML documents                                          |
|-------------------|--------------------------------------------------------|
| `UBL_INVOICE`     | UBL Invoice                                            |
| `UBL_CREDIT_NOTE` | UBL CreditNote                                         |
| `CII`             | CII CrossIndustryInvoice for invoices and credit notes |

Profile selection is explicit. `ValidationProfile.xrechnung` reads the corresponding
standard CIUS scenario and its severity overrides from the bundle's `scenarios.xml`.
`profile.withoutSeverityOverrides()` drops those overrides, so the rules of EN 16931 keep their
original severities while the rules of the CIUS still report their findings. The facade does this
for a document that does not state XRechnung.
The validation package never downloads rules at runtime. The `paniolo` module brings
`paniolo-rules` transitively; a bundle directory you provide can replace the packaged rules.

The facade matches the complete XRechnung specification identifier (BT-24) to a supported
version and scenario for the document type. An identifier that states XRechnung but matches
none produces `XR-SPECIFICATION-UNSUPPORTED` as an error, even if BR-DE-21 is only a warning.
The configured rules still run. `InvoiceValidator` directly applies the profile you selected;
it does not perform the facade's identifier selection. See
[XRechnung specification identifier](../../README.md#xrechnung-specification-identifier).

`InvoiceValidator` accepts a `String`, `byte[]`, or `InputStream`. The caller retains
ownership of input streams. Validator instances compile their rules once and can be
reused concurrently.

## Validate against Factur-X / ZUGFeRD profile rules

The official Factur-X schemas and Schematrons of FeRD are packaged in
[`paniolo-rules`](../../paniolo-rules/README.md) (ZUGFeRD 2.6.0 / Factur-X 1.10.0,
Apache License 2.0). Point `ValidationProfile.facturX` at the extracted rules, or at another
extracted FeRD / FNFE-MPE package:

```java
var profile = ValidationProfile.facturX(FacturXRules.bundle(),     // or Path.of("/path/to/factur-x-package")
                                        "BASIC");
var validator = new InvoiceValidator(profile);
```

Levels are `MINIMUM`, `BASIC-WL`, `BASIC`, `EN16931`, and `EXTENDED`. The files are found by name
anywhere below the directory, so the package layout does not matter: `FACTUR-X_<level>.xsd` or, as
in the FeRD package, `Factur-X_<version>_<level>.xsd` (level `BASICWL` for BASIC-WL) with its
imported schemas, the compiled Schematron
`FACTUR-X_<level>.xslt`, and its code list `FACTUR-X_<level>_codedb.xml` next to it. Each file must
exist exactly once. The code list is declared as a lookup document of the profile (see below).

### Rule release, rule ids and severities

The release is chosen explicitly with `Paniolo.builder().facturXVersion(...)`: `ZUGFERD_2_6`
(1.10.0) is the default, `ZUGFERD_2_5` the previous release 1.09.2. `facturXRules(path)` uses the
rules of an extracted package instead.
The release cannot be read from a document: ZUGFeRD 2.6 is backward compatible, and the
specification identifier (`urn:cen.eu:en16931:2017#…#urn:factur-x.eu:1p0:<profile>`) and the XMP
version `1.0` are the same in both. Choose the rules of the release the receiver checks against. The severity of a finding comes from the rule
file: the Schematron of Factur-X 1.10.0 (ZUGFeRD 2.6) states an id such as `FX-SCH-R-001535` and
the flag `warning` for each report, so these findings are warnings and the invoice stays valid
(`hasWarnings()`; an `AcceptancePolicy` with `rejectOnWarnings()` or `rejectOn("FX-SCH-R-001535")`
rejects them separately). The reports of release 1.09.2 state neither: their findings carry the
group id `SCHEMATRON-REPORT` (or `SCHEMATRON-ASSERT`) and the severity of a finding without flag,
an error. Paniolo does not turn these into warnings.

`severityOverrides` of a `ValidationProfile` are keyed by rule id, for the official ids of a newer
release as well as for the group ids of an older one:

```java
var profile    = ValidationProfile.facturX(Path.of("/path/to/factur-x-1.10.0"), "MINIMUM");
var overridden = new ValidationProfile(profile.name(), profile.resourceRoot(), profile.schema(),
                                       profile.schematronStylesheets(),
                                       Map.of("FX-SCH-R-001581", Severity.ERROR),
                                       profile.documents());
```

### Check BASIC and EN 16931 against EN 16931 as well

BASIC and EN 16931 are subsets of EN 16931, but the rules of the profile and those of EN 16931 do not
agree on every document. Factur-X 1.10.0 rates content that the profile does not use as a warning,
which EN 16931 may reject:

```xml
<ram:ChargeAmount currencyID="EUR">100.00</ram:ChargeAmount>   <!-- net price, BT-146 -->
```

| Check of this document                           | Finding                               | `isValid()` |
|--------------------------------------------------|---------------------------------------|-------------|
| Factur-X 1.10.0 (default)                        | `FX-SCH-R-001746`, warning            | true        |
| Factur-X 1.09.2 (`FacturXVersion.ZUGFERD_2_5`)   | `SCHEMATRON-REPORT`, error            | false       |
| Factur-X 1.10.0 with `en16931Check(true)`        | the warning and `CII-DT-031`, fatal   | false       |

If your receivers check against EN 16931, switch on the additional check, in the CLI with
`--en16931-check`:

```java
Paniolo paniolo = Paniolo.builder().en16931Check(true).build();   // off by default
ValidationResult result = paniolo.validate(pdf);
```

- It applies to CII of the profiles BASIC and EN 16931: in PDFs, as standalone BASIC XML, and with
  `validate(bytes, facturXProfile)`. Standalone XML that states plain EN 16931 is checked against
  EN 16931 anyway, so without this option the same XML can be valid in a PDF and invalid on its own.
- The findings of the profile come first and keep their severity. Those of EN 16931 follow in the stage
  `SCHEMATRON` with their own severity. A rule that the profile already reports is not repeated, unless
  EN 16931 rates it more severely (`ERROR` and `FATAL` count the same).
- The profile name of the result ends with `+ EN 16931`. A document that does not match the schema of
  the profile is not checked further.
- MINIMUM, BASIC WL, EXTENDED and EXTENDED-CTC-FR are not affected: the first two are no EN 16931
  invoices, the others go beyond EN 16931. The XRechnung rules are not applied.
- The rules are those of the KoSIT bundle, independent of the `FacturXVersion`. They need one more
  compiled validator and one more run per document.

An `AcceptancePolicy` with `rejectOnWarnings()` is no substitute: it rejects every warning, also of
content that EN 16931 allows, and does not find violations that the rules of the profile do not report.

### Factur-X 1.10.0 (ZUGFeRD 2.6)

FeRD released ZUGFeRD 2.6.0 / Factur-X 1.10.0 on 8 December 2026; it takes effect on 4 January 2027.
`paniolo-rules` packages it as the default; the previous release 1.09.2 stays packaged next to it.
`Paniolo.create()` uses 1.10.0.

#### Write and validate for ZUGFeRD 2.5

For a receiver that still checks against the rules of the previous release, select it for the
instance:

```java
Paniolo paniolo = Paniolo.builder().facturXVersion(FacturXVersion.ZUGFERD_2_5).build();
```

The version applies to the CII writer and to the rules, so an instance accepts what it writes. The
written document does not name the release. Only EXTENDED documents differ:

| EXTENDED content                                                              | `ZUGFERD_2_5`                                    | `ZUGFERD_2_6` (default) |
|-------------------------------------------------------------------------------|--------------------------------------------------|-------------------------|
| VAT category that only lines of subtype INFORMATION or GROUP carry            | VAT breakdown without amount, required by 1.09.2 | No VAT breakdown        |
| Prices including VAT, effective net price, old and new prices (BT-X-617 to BT-X-624) | `IllegalArgumentException`                | Written                 |

`Invoice.totals()` does not depend on the version and follows 1.10.0; the additional breakdown exists
in the written XML only. `facturXRules(FacturXRules.zugferd25())` alone checks against the old rules
but still writes for 2.6.

#### Differences between the releases

To use the official package itself, point `facturXRules` at the folder `Schema` of the extracted official package
(`ZUGFeRD_2.6.0_DE.zip`). The packaged archive holds the files of that folder unmodified, without
the Excel files (see [`paniolo-rules`](../../paniolo-rules/README.md)).

What a check of the official package (SHA-256 of the ZIP `9d0ef87845a3cf5b710bfb0cbb10406e7412d417e95c05bad3d15cbaf3b8fd9e`)
showed:

- All five profiles load; the files are found by name although the code list is in the package
  twice.
- The compiled Schematron files have the same rule ids and flags as those in the Mustang 2.27 JAR
  (`schema/ZF_260`, `xslt/ZF_260`): 932 reports and 2,128 asserts, each with an id and the flag
  `fatal` or `warning`. A directory with these two folders of the JAR works as well.
- The 130 example invoices of the package (XML and hybrid PDFs, all profiles and XRECHNUNG) are
  valid without any finding, with 1.10.0 and with the packaged 1.09.2. Paniolo reads them all.
- The schemas of all five profiles make the delivery group of the document,
  `ram:ApplicableHeaderTradeDelivery`, optional; 1.09.2 requires it. Paniolo writes it with both
  releases, see [Empty delivery group](#empty-delivery-group). The other changes of the schemas
  concern EXTENDED. There is one new element at the line,
  `EffectiveNetProductTradePrice` (BT-X-623 with the base quantity BT-X-624), which the model carries
  as `LineExtension.effectiveNetUnitPrice` and `effectiveNetPriceBaseQuantity`: the reader fills them,
  the EXTENDED writer states the element. Only the schema of 1.10.0 knows it, so such a document is
  valid with the default rules and rejected by those of 1.09.2 (`FacturXRules.zugferd25()`). The same
  holds for the prices including VAT (BT-X-619 to BT-X-622) in the tax group of the gross and net
  price and of a gross price allowance or charge: `LineExtension.grossUnitPriceInclVat`,
  `netUnitPriceInclVat` and `GrossPriceAdjustment.amountInclVat` carry them. A seller in Germany gets
  the warning `PANIOLO-PRICE-INCL-VAT-DE`, because FeRD and the BMF letter do not release them for
  domestic invoices; the calculation check relates them (`PANIOLO-CALC-PRICE-INCL-VAT`). EXTENDED also allows an old (`AAL`)
  and a new (`AAK`) gross and net price group next to the applied one; `LineExtension.priceVariants`
  carries them, the applied prices stay those of the line. The code lists
  add values (for example the ICD schemes 0241 to 0251 and the EAS code 9960); those of EXTENDED are
  renumbered.
- Faulty documents are rejected by both releases. 1.10.0 labels the flag `fatal` as `FATAL` where the
  rules of 1.09.2 without flag give `ERROR`; validity is the same.

**Rule ids change** with the default. A policy (`AcceptancePolicy.rejectOn`) or `severityOverrides` written with ids
of 1.09.2 may no longer match. Known changes (of the assert ids of the five profiles):

| 1.09.2                                             | 1.10.0                                                  |
|----------------------------------------------------|---------------------------------------------------------|
| `BR-AF-*`, `BR-AG-*` (BASIC WL to EXTENDED)        | `BR-IG-*`, `BR-IP-*`                                    |
| `BR-FXEXT-AF-*`, `BR-FXEXT-AG-*` (EXTENDED)        | `BR-FXEXT-IG-*`, `BR-FXEXT-IP-*`                        |
| `BR-FXEXT-S08b`                                    | `BR-FXEXT-S-08b`                                        |
| `CII-SR-464`, `CII-SR-471`                         | no longer in the rules                                  |
| `PEPPOL-EN16931-R008` (BASIC, EN 16931, EXTENDED)  | EN 16931 and EXTENDED only, still a warning             |
| none                                               | `BR-CO-25`, `FX-SCH-A-002401`, `BR-FXEXT-13`, `-14`, `-27`, `BR-FXEXT-CO-32` and others |
| reports without id (`SCHEMATRON-REPORT`)           | official ids `FX-SCH-R-…` with the flag `warning`       |

Check such a list against the new rules before changing the release.

Three rules of 1.10.0 reject content that 1.09.2 accepts, so a document can be valid with one
release only:

- BR-47 and BR-48 accept VAT breakdowns only. A tax of another type in the header, for example the
  insurance tax AAM read into `OtherTax`, is rejected by 1.10.0.
- BR-FXEXT-E-01 (like the other `BR-FXEXT-*-01` rules) no longer counts lines of subtype
  INFORMATION and GROUP. 1.09.2 requires a VAT breakdown for the category of such a line and
  1.10.0 rejects it when only these lines carry the category. The writer follows 1.10.0: lines that
  do not count give no breakdown. A document written so is valid with 1.10.0 and rejected by
  1.09.2 (BR-FXEXT-E-01). With `FacturXVersion.ZUGFERD_2_5` the writer follows 1.09.2 instead.

- BR-CO-03 tests the whole document instead of each VAT breakdown. A document with
  `DueDateTypeCode` in one breakdown and `TaxPointDate` in another is rejected by 1.10.0, although
  the rule of 1.09.2 accepts it.

Check such documents with `FacturXVersion.ZUGFERD_2_5`. The tests
`FacturXVersionTest`, `FacturXRuleVersionTest` and `FacturX110PackageTest` (all five profiles) cover this; the optional
environment variable `PANIOLO_FACTURX_RULES` runs the tests of `paniolo-facturx` against another
release. A check with KoSIT is not part of the tests.

#### Empty delivery group

An invoice without `delivery(...)`, for example for a service billed for a period, is written to CII with
an empty delivery group:

```xml
<ram:ApplicableHeaderTradeDelivery/>
```

The CII schema D16B, which EN 16931 and XRechnung use, and the profile schemas of Factur-X 1.09.2
require this element but none of its children. Only the profile schemas of Factur-X 1.10.0 allow
leaving it out. Rule `PEPPOL-EN16931-R008` (no empty elements) treats it differently:

| Check                                                      | Finding for the empty group     | Without the group |
|------------------------------------------------------------|---------------------------------|-------------------|
| Automatic check of EN 16931 and XRechnung (KoSIT rules)    | none, the rule exempts it       | invalid (XSD)     |
| Factur-X 1.10.0, EN 16931 and EXTENDED                     | `PEPPOL-EN16931-R008`, warning  | valid             |
| Factur-X 1.10.0, EN 16931 with `en16931Check(true)`        | `PEPPOL-EN16931-R008`, warning  | invalid (XSD)     |
| Factur-X 1.10.0, BASIC                                     | none                            | valid             |
| Factur-X 1.09.2, BASIC, EN 16931 and EXTENDED              | `PEPPOL-EN16931-R008`, warning  | invalid (XSD)     |

- The invoice is valid in all these checks. Paniolo keeps the warning as the official rules state it, and
  still reports other empty elements.
- Do not add a delivery date or a deliver-to party only to avoid the warning. If the delivery date is
  known, state it with `delivery(...)`; the group is then not empty.
- An `AcceptancePolicy` with `rejectOnWarnings()` rejects such an invoice.
- The prefix of the element does not matter. The rule in the KoSIT release `v2026-08-31` (XRechnung 3.0.2) exempts
  the element by its name with prefix, `name() = 'ram:ApplicableHeaderTradeDelivery'`, and so rejects the same invoice
  if it uses another prefix or a default namespace. When Paniolo loads the rule, it replaces this comparison by
  `self::ram:ApplicableHeaderTradeDelivery`, which compares the namespace. The packaged file is
  unchanged, and other validators with the same release, such as the KoSIT validator, may still reject such a
  document. Paniolo itself always writes the prefix `ram`.

As of 27 December 2026, no statement by FeRD on whether the warning is intended for this element is known; the
question is open in [Mustangproject issue 1408](https://github.com/ZUGFeRD/mustangproject/issues/1408).

The French profile EXTENDED-CTC-FR is checked in two steps, because its rules come from another
package: the Factur-X EXTENDED schema alone, then the EXTENDED-CTC-FR Schematron of FNFE-MPE and,
for invoices between French parties, the French rules BR-FR (flux 2). Run the second step only if
the first one is valid, as the `Paniolo` facade does:

```java
var schema = ValidationProfile.facturXSchema(FacturXRules.bundle(), "EXTENDED");
var rules  = ValidationProfile.extendedCtcFr(FacturXRules.france(), true);  // true: with BR-FR
```

`extendedCtcFr` finds `EXTENDED-CTC-FR-CII.xslt` and `BR-FR-Flux2-Schematron-CII.xslt` in the
folder `FNFE_RFE_INVOICE/CII/EXTENDED-CTC-FR` of a France_RFE release, or anywhere below the given
directory.

## Validate older XRechnung versions and ZUGFeRD 1.0

`paniolo-rules` also packages the last KoSIT release of XRechnung 1.2, 2.0, 2.1, 2.2,
and 2.3; `ValidationProfile.xrechnung` loads them like the current bundle (including the scenario
names `EN16931 CIUS XRechnung (...)` of XRechnung 1.2). The `Paniolo` facade selects the release
by BT-24.

```java
var older = ValidationProfile.xrechnung(XrechnungRules.legacyBundle("2.3"), ValidationProfile.Syntax.CII);
var zf1   = ValidationProfile.zugferd1(FacturXRules.zugferd1());       // ZUGFeRD1p0.xsd, ZUGFeRD_1p0.xslt
```

Rule `UBL-SR-43` of the releases for XRechnung 1.2 and 2.0 allows the project reference of a credit note
(BT-11, document type 50) only if the document element has no prefix: `name(/*) = 'CreditNote'`. When Paniolo
loads the rule, it uses `local-name(/*)` instead, as the rule itself does since XRechnung 2.1. This and the
exemption of the [empty delivery group](#empty-delivery-group) are the only official rules that Paniolo corrects.

The ZUGFeRD 1.0 Schematron reports elements ZUGFeRD 1.0 does not use as successful reports
without flag. `ValidationProfile.UNFLAGGED_REPORTS` in `severityOverrides` sets the severity of
such reports; `zugferd1` sets it to `INFO`, otherwise they are errors like every finding without
flag.

An assert or report that the rule file states without an `id` (the ZUGFeRD 1.0 asserts, the "not
used in the given context" reports of the Factur-X rules) is reported with the rule identifier
`ValidationMessage.RULE_SCHEMATRON_ASSERT` (`SCHEMATRON-ASSERT`) or `RULE_SCHEMATRON_REPORT`
(`SCHEMATRON-REPORT`), so that `ruleId` is never empty. The message and the location tell which
check it was. Use these identifiers as keys of `severityOverrides` to change their severity.

## Validate against Order-X rules

`ValidationProfile.orderX(FacturXRules.orderX(), level)` loads the official Order-X 1.0 schema and
Schematron (levels `BASIC`, `COMFORT`, `EXTENDED`) packaged in `paniolo-rules`, or from
another directory. The stylesheet `SCRDMCCBDACIOMessageStructure_100pD20B_<level>.xslt` is found by
name; the schema `SCRDMCCBDACIOMessageStructure_100pD20B.xsd` below a directory named like the
level, because every level uses the same file name. The stylesheet must write SVRL: the
`-compiled.xsl` files of the official release package report with `xsl:message` and cannot be
used; `scripts/package-orderx-rules.sh` compiles the official `.sch` files instead.

## Results and errors

Findings carry a stage: `XML`, `XSD`, and `SCHEMATRON` for invoice XML, `PDF_A` and `HYBRID`
for Factur-X / ZUGFeRD documents validated through the `Paniolo` facade, and `CALCULATION` for the
optional calculation check of the facade. `messages(stage)`
filters by stage, and `ValidationResult.combine(...)` joins the findings of several stages.

Validation runs in order: XML parsing, XSD validation, then Schematron execution. XSD
errors stop the process before Schematron runs.

`ValidationResult` contains the profile name, immutable findings, the duration, optional execution
statistics, and the digest and size of the validated file (`document()`, see
[XML report](#xml-report)). Each finding has:

- The original rule identifier, where available.
- Severity: `INFO`, `WARNING`, `ERROR`, or `FATAL`.
- A message and location, where supplied by the parser or rule artifacts. The location of a schema finding
  is the path of its element; the message starts with the code of the error (`cvc-…`).
- A stage: `XML`, `XSD`, or `SCHEMATRON`; results of the facade for PDFs also contain `PDF_A`
  and `HYBRID`, and with the calculation check `CALCULATION`.

#### Findings in logs and responses

A message may quote the document: the schema validator names the value that is wrong, e.g. a bank account,
and rules name amounts. Two methods leave everything out that may contain values:

```java
result.messages().forEach(finding -> log.warn(finding.toLogString()));
// ERROR XSD (cvc-datatype-valid.1.2.1) at /rsm:CrossIndustryInvoice/.../ram:LineTotalAmount
// FATAL BR-DE-15 at /Invoice[1]

String response = result.withoutTexts().toXml();   // same validity, rules, severities, and locations
```

- `ValidationMessage.toLogString()` is one line with severity, rule identifier, code of a schema error, and
  location, at most 500 characters of it.
- `ValidationResult.withoutTexts()` is a copy for responses and reports to callers that must not see the
  document. Its messages are empty, or the code of a schema error.
- Names that the document chooses freely are left out of the location: those of embedded files, of fonts in
  a PDF, and the identifiers of lines. The names of XML elements stay.
- `message()`, `toString()`, and `toXml()` of the original result keep the complete texts for those who may
  see the document. Do not write them to logs that others read.

Paniolo does not write errors of the rules to the error output. If a rule cannot be evaluated for a document,
the finding is `PANIOLO-RULES`, usually with the element for which it failed as location.

#### Finding identifiers of Paniolo

Most findings carry the identifier of the official rule. Paniolo adds identifiers of its own where no
official rule applies:

| Identifier                    | Severity | Meaning                                                                                      |
|-------------------------------|----------|----------------------------------------------------------------------------------------------|
| `XML-PARSE`                   | fatal    | The XML is not well-formed, is larger than `paniolo.xml.maxBytes`, or has more than 256 levels |
| `PANIOLO-UNKNOWN-DOCUMENT`    | fatal    | The root element is not supported (with `UnknownDocumentHandling.REPORT_INVALID`)             |
| `PANIOLO-NUMBER-LENGTH`       | fatal    | A number has more than 64 characters                                                          |
| `PANIOLO-VAT-BREAKDOWNS`      | fatal    | The document has more VAT breakdowns than configured                                          |
| `PANIOLO-LINE-DEPTH`          | fatal    | Sub-lines are nested more than 100 levels deep                                                |
| `PANIOLO-PDF-SIZE`            | fatal    | The PDF is larger than `paniolo.pdf.maxBytes` and was not checked                             |
| `PANIOLO-FINDINGS`            | fatal    | The check ended after 1,000 findings of the schema, or 10,000 of the rules (`paniolo.validation.maxFindings`); further findings are not listed |
| `PANIOLO-RULES`               | fatal    | The rules cannot be evaluated for the values of the document, e.g. an amount is stated twice  |
| `PANIOLO-PRICE-INCL-VAT-DE`   | warning  | A seller in Germany states a price including VAT (Factur-X 1.10.0)                            |
| `PANIOLO-CALC-*`              | warning, information | [Calculation check](../../README.md#optional-calculation-check)                   |
| `PDFA-*`                      | various  | [PDF/A check](../../paniolo-pdfa/README.md#behavior)                                          |
| `FX-*`                        | various  | [Container checks](../../paniolo-facturx/README.md#container-checks)                          |

The sizes are described in
[document sizes and system properties](../../README.md#document-sizes-and-system-properties).

The facade does not check documents of EN 16931:2026 (e.g. XRechnung 4.0), whose official rules
are not published yet: their result is invalid with the single `ERROR` finding
`EN16931-2026-NOT-SUPPORTED` of stage `SCHEMATRON`.

`isValid()` returns false if any finding has severity `ERROR` or `FATAL`.
`hasWarnings()` reports warnings separately, `count(severity)` the number of findings per severity.
`AcceptancePolicy.officialRules().rejectOn("PEPPOL-EN16931-R120")` adds an application acceptance
rule without changing the validation result; `rejectOnWarnings()` rejects all warnings. Call
`policy.evaluate(result)` for the separate `accepted()` decision and blocking findings. See
[acceptance policy](../../README.md#acceptance-policy).
`duration()` is the time the validation took; the `Paniolo` facade measures the whole call, including
detection and all stages. Malformed or invalid XML produces findings;
configuration, input I/O, compilation, or execution failures throw `ValidationException`.

### Rule statistics

`new InvoiceValidator(profile, true)` adds `ValidationStatistics` to every result: per Schematron
stylesheet a `SchematronStatistics` with the active patterns, fired rules (rule contexts that
matched a node), failed asserts, and successful reports. The facade adds a `PdfaStatistics` per
PDF/A check with `Paniolo.builder().ruleStatistics(true)`. Findings and validity do not change.
Counting fired rules keeps `svrl:fired-rule` in the compiled stylesheets, which the validator
otherwise removes, and costs up to about 10 % for large invoices; use it for audits. Without
statistics `statistics()` is null.

### XML report

`toXml()` writes the result as XML report for archiving or for systems that process findings:

```xml
<report xmlns="urn:io:github:nalukit:paniolo:validation-report:1"
        generator="Paniolo 1.0.0" created="2026-10-29T10:15:30.123Z" duration="PT0.042S">
  <profile>Factur-X EN16931 / Factur-X EN16931</profile>
  <document sha256="9f86d081884c7d659a2feaa0c55ad015a3bf4f1b2b0b822cd15d6c15b0f00a08" size="10940"/>
  <summary valid="false" fatals="1" errors="0" warnings="0" infos="1"/>
  <stage name="HYBRID" valid="true">
    <message severity="INFO" rule="FX-PRODUCER" location="/Info">Produced by ...</message>
  </stage>
  <stage name="SCHEMATRON" valid="false">
    <message severity="FATAL" rule="BR-CO-10" location="/rsm:CrossIndustryInvoice">...</message>
  </stage>
</report>
```

- `generator` names the Paniolo version, `created` the time the report was written, and `duration`
  the time the validation took; `duration` is missing for results without measured time, e.g. of
  `combine(...)`.
- `document` identifies the validated file by its SHA-256 digest and its size in bytes, so that the report can
  be matched with the document later. For a PDF, it is the PDF, and its element `xml` identifies the XML in it
  that was validated, in the same way:

  ```xml
  <document sha256="…" size="184320">
    <xml sha256="…" size="10940"/>
  </document>
  ```

  Another reader may find other XML in a PDF that was manipulated, so compare `xml` with the data you use.
  `xml` is missing if no invoice in the PDF could be validated. `document()` returns the same as
  `ValidatedDocument`. A `byte[]` is copied before the validation, unless it is beyond the size limit, so findings and
  digest belong to the same bytes even if the application reuses its array.

  `document` is missing if the file is not known: for XML passed as `String`, for a document beyond the size limit,
  for results of `combine(...)`, and in reports up to Paniolo 2.0.1. The digest shows which file was validated, not
  who wrote the report.
- `summary` counts the findings per severity; `valid` is `isValid()`.
- `statistics` follows the summary only for results with `statistics()`, i.e. validators created
  with `new InvoiceValidator(profile, true)` or a facade with `ruleStatistics(true)`: one
  `schematron` element per stylesheet (`activePatterns`, `firedRules`, `failedAsserts`,
  `successfulReports`) and one `pdfa` element per PDF/A check (`flavour`, `profile`, `compliant`,
  `checks`, `failedChecks`, and a `failedRule` with `count` per failed rule).
- Findings are grouped by `stage` in the order the stages reported them; stages without findings
  are left out. `rule` and `location` are missing where the finding has none, a blank text is
  written as `-`.
- Characters that XML 1.0 does not have, which a document in XML 1.1 may contain, are written as
  Unicode escapes.

The report is described by the XSD `validation-report-1.xsd` in the jar; load it with
`ValidationResult.class.getResource(ValidationResult.REPORT_SCHEMA)`.

Results reflect the selected technical checks. They do not guarantee recipient acceptance
and are not complete KoSIT VARL reports.

## Custom rules and resource access

A profile may also check only an XSD (no stylesheets) or only Schematron (`schema` null), e.g. to
combine a schema and rules that live in different directories.

Construct a `ValidationProfile` directly to use a local XSD, one or more compiled
Schematron XSLTs, and optional severity overrides:

```java
import io.github.nalukit.paniolo.validation.ValidationProfile;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

var root = Path.of("/absolute/path/to/rules");
var profile = new ValidationProfile("Custom invoice rules v1",
                                    root,
                                    root.resolve("invoice.xsd"),
                                    List.of(root.resolve("rules.xsl")),
                                    Map.of());
```

Raw `.sch` files must be compiled before use. Stylesheets must produce SVRL reports.
A rule bundle is part of your application: use the bundles of the official publishers or your own.
All imported files must be in the selected resource directory, also after resolving symbolic links.
Lookup documents that the stylesheets read with `document()`, such as the Factur-X code lists, are
listed in the profile's `documents` (sixth constructor argument); they are in the resource directory,
too, and are parsed once when the validator is created.

## License of Saxon-HE

Saxon-HE (Saxonica) is licensed under the Mozilla Public License 2.0, a file-level copyleft
license that allows its unmodified use from Apache-2.0 licensed code; its source is available
from the [Saxon-HE project](https://github.com/Saxonica/Saxon-HE). This summary is not legal advice.

## Build and tests

Run from the repository root using JDK 21 or newer and Maven 3.9:

```sh
mvn -pl paniolo -am verify
```

This runs, among the other tests of `paniolo`, the validator tests and the integration tests
against the official XRechnung rules from [`paniolo-rules`](../../paniolo-rules/README.md). The
Factur-X tests use a small synthetic package under `src/test/resources/facturx-package` with the
official file names. To test another extracted bundle instead, pass its absolute path:

```sh
mvn -pl paniolo -am verify -Dxrechnung.bundle="/absolute/path/to/extracted/bundle"
```

Integration tests cover both XML syntaxes, invoices, credit notes, multiple tax rates, tax
exemptions, transactions outside the scope of VAT, allowances, charges, all document level
business terms, payment cards, direct debit, and missing buyer references.

See the [project README](../../README.md) for the complete workflow and current limitations.
