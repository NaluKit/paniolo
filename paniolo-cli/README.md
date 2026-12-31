# Paniolo CLI

`paniolo-cli` exposes the document operations of the [`Paniolo`](../paniolo/README.md) facade on the command
line for validating, reading, writing, and converting invoices, orders, quotations, and despatch advices
in shell scripts, CI pipelines, or cron jobs without writing Java. It includes the optional PDF, JSON, and visualization modules
([`paniolo-facturx`](../paniolo-facturx/README.md), [`paniolo-pdfa`](../paniolo-pdfa/README.md),
[`paniolo-json`](../paniolo-json/README.md),
[`paniolo-visualizer`](../paniolo-visualizer/README.md)) and is based on [picocli](https://picocli.info)
(Apache License 2.0). It requires Java 21.

The Paniolo code is licensed under Apache 2.0. The executable JAR also contains dependencies
under their own licenses, including Saxon-HE and Rhino under MPL 2.0, and veraPDF under its
MPL 2.0 option. `META-INF/THIRD-PARTY.txt` in the JAR lists their versions and source downloads;
`META-INF/licenses/MPL-2.0.txt` contains the full MPL text. Original dependency license texts
and notices are preserved when the executable JAR is assembled. Review the resolved dependency
versions and source links in `THIRD-PARTY.txt` when upgrading dependencies.

## Installation

The build creates an executable jar with all dependencies:

```sh
mvn install -pl paniolo-cli -am -DskipTests
java -jar paniolo-cli/target/paniolo-cli-HEAD-SNAPSHOT-all.jar --help
```

For daily use, put a small wrapper on the `PATH`, e.g. `~/bin/paniolo`:

```sh
#!/bin/sh
exec java -jar /opt/paniolo/paniolo-cli-3.0.1-all.jar "$@"
```

The default source build uses `HEAD-SNAPSHOT`; replace the wrapper's file name with the version
you built or downloaded. To build a different version, add `-Drevision=<version>` to Maven.
The examples below describe the current source; the released API is documented in the
[versioned reference](../docs/api/3.0.1.md).

The build attaches this jar with the classifier `all`; the plain artifact `paniolo-cli` contains
only the CLI classes. The release `3.0.1` is available as a download from GitHub Packages (see
below); see also the [installation status](../README.md#installation).

Unlike the library modules, `paniolo-cli` is **not published to Maven Central**. The CI workflow
publishes both jars to the GitHub Packages Maven registry of the repository
(`https://maven.pkg.github.com/<owner>/<repository>`, artifact `io.github.nalukit:paniolo-cli`), on
every push to `dev` as `HEAD-SNAPSHOT` and on every release with the release version. Download the
`-all.jar` from the package page of the repository on GitHub; resolving it with Maven requires a
GitHub token with the `read:packages` scope in a `<server>` entry with the id of that repository.

## Commands

| Command                                                                                                                                                         | Facade method                                                                              |
|-----------------------------------------------------------------------------------------------------------------------------------------------------------------|--------------------------------------------------------------------------------------------|
| `validate FILE\|DIR... [--syntax TYPE \| --profile PROFILE] [-r] [--include GLOB] [--exclude GLOB] [--summary] [--expect valid\|invalid] [--expectations FILE]` | `validate(bytes)`, `validate(bytes, type)`, `validate(bytes, facturXProfile)`              |
| `inventory FILE\|DIR... [-r] [--include GLOB] [--exclude GLOB] [--validate] [--summary-only] [-f text\|json]`                                                    | `detect`, `extractXml(pdf)`, `attachments(pdf)`, `producer(pdf)`; with `--validate` the validation methods |
| `detect FILE`                                                                                                                                                   | `detect(bytes)`, `Paniolo.isPdf(bytes)`                                                    |
| `read FILE [--lenient] [--keep-line-values] [--fail-on-deviation]`                                                                                              | `read(bytes, ReadMode)`, written as JSON                                                   |
| `to-xml FILE --syntax UBL\|CII`                                                                                                                                 | `toBytes(invoice, syntax)`                                                                 |
| `to-facturx FILE --pdf PDF --profile PROFILE [--attach FILE]...`                                                                                                | `toFacturX(invoice, pdfA, profile, attachments)`                                           |
| `to-facturx FILE --profile PROFILE [layout options]`                                                                                                            | `toFacturX(invoice, profile, layout, attachments)`: renders the page                       |
| `embed-xml XML --pdf PDF --profile PROFILE [--attach FILE]... [--report FILE]`                                                                                  | `embedXml(pdfA, xml, profile, attachments)`: XML byte for byte, findings on stderr without their texts, exit 1 if invalid; `--report FILE` writes the complete report |
| `to-pdf FILE [--lang de\|en\|fr] [--logo FILE [--logo-position LEFT\|RIGHT]] [--no-sender-address] [--font FILE [--bold-font FILE]] [--accent RGB] [--footer TEXT] [--watermark TEXT] [--pdf-profile PREVIEW\|PREVIEW_2_0\|PDF_A_1B\|PDF_A_3B]` | `toPdf(invoice, layout)` of [`paniolo-facturx`](../paniolo-facturx/docs/pdf-layout.md)        |
| `extract-xml PDF`                                                                                                                                               | `extractXml(pdf)`                                                                          |
| `attachments PDF [--extract DIR [--overwrite]]`                                                                                                                               | `attachments(pdf)`                                                                         |
| `producer PDF`                                                                                                                                                  | `producer(pdf)`                                                                            |
| `migrate-zugferd1 FILE [--profile PROFILE]`                                                                                                                     | `migrateZugferd1(document[, profile])`                                                     |
| `visualize FILE [--lang de\|en\|fr] [--validate \| --report FILE]`                                                                                              | `PanioloVisualizer.toHtml(...)` of [`paniolo-visualizer`](../paniolo-visualizer/README.md) |
| `order read FILE [--ignore-unsupported]`                                                                                                                        | `readOrder(bytes, ignoreUnsupported)`, written as JSON                                     |
| `order validate FILE\|DIR... [options of validate]`                                                                                                             | `validateOrder(bytes)`                                                                     |
| `order to-xml FILE`                                                                                                                                             | `toOrderXBytes(order)`                                                                     |
| `order to-pdf FILE --pdf PDF [--attach FILE]...`                                                                                                                | `toOrderXPdf(order, pdfA, attachments)`                                                    |
| `order to-pdf FILE [layout options] [--attach FILE]...`                                                                                                         | `toOrderXPdf(order, layout, attachments)`: renders the pages                               |
| `quotation to-pdf FILE [layout options]`                                                                                                                        | `toPdf(quotation, layout)`: renders the quotation                                          |
| `quotation to-invoice FILE --number NO [--date DATE] [--accept ID]...`                                                                                          | `quotation.toInvoice(number, date, accepted)`, written as JSON                             |
| `despatch-advice read FILE [--ignore-unsupported]`                                                                                                              | `readDespatchAdvice(bytes, ignoreUnsupported)`, written as JSON                            |
| `despatch-advice validate FILE\|DIR... [options of validate]`                                                                                                   | `validateDespatchAdvice(bytes)`                                                            |
| `despatch-advice to-xml FILE [--syntax UBL\|CIDA]`                                                                                                              | `toDespatchAdviceBytes(advice)`, `toCiiDespatchAdviceBytes(advice)`                        |
| `despatch-advice to-pdf FILE --pdf PDF [--attach FILE]...`                                                                                                      | `toDespatchAdvicePdf(advice, pdfA, attachments)`                                           |
| `despatch-advice to-pdf FILE [layout options] [--attach FILE]...`                                                                                               | `toDespatchAdvicePdf(advice, layout, attachments)`: renders the delivery note              |

`paniolo --help` lists the commands. `paniolo inventory --help`, `paniolo order --help`, `paniolo quotation --help`, and
`paniolo despatch-advice --help` show help for those command groups. Commands such as `validate`
print their usage and options when invoked without required arguments (exit code `2`); they do
not currently have a standalone `--help` option. Enum values such as profiles and syntaxes are
case-insensitive (`--profile en16931`).

- **Input**: the commands that write a document (`to-xml`, `to-facturx`, `order to-xml`, ...) accept the
  [Paniolo JSON](../paniolo-json/README.md) of the model or any document the facade can read; the input
  is read strictly, so a document with deviating amounts, or with a cash discount period in months, is rejected
  instead of being written with other values. To convert such a document on purpose, run `read --lenient FILE -o invoice.json` (warnings and
  deviations go to standard error; `--keep-line-values` rejects a changed price or quantity,
  `--fail-on-deviation` any listed amount difference, including a retained BT-131 within price-rounding
  tolerance) and `to-xml` on the JSON. `to-xml` converts between UBL and CII through the model. `read`
  followed by `to-xml` writes the loaded model again; unsupported input fields and original XML
  formatting are not preserved. For `to-facturx`, the invoice's specification identifier (BT-24) must
  match `--profile`; choosing a profile does not rewrite the identifier. The Java facade's
  `importInvoice` / `export` methods are not exposed as CLI commands.
- **Output**: results go to standard output unless `-o FILE` (`--output FILE`) is given. `-` as input file reads
  standard input, so commands can be piped.
- **Validation profile**: automatic invoice validation uses the facade's rules. Standalone
  EN 16931 and Peppol invoices are checked with additional XRechnung rules, whose findings are
  information unless BT-24 states XRechnung; Peppol rules keep their severity when BT-24 states
  Peppol. See [validating XML](../README.md#validating-xml). `--syntax` explicitly selects
  EN 16931 and XRechnung with their unchanged severities; `--profile EN16931` selects the
  Factur-X EN 16931 rules for CII XML.
- **Layout options**: `--lang`, `--logo`, `--logo-position`, `--no-sender-address`, `--font`,
  `--bold-font`, `--accent`, `--footer`, `--watermark`, and `--pdf-profile` configure the rendered pages like
  `PdfLayout` ([PDF layout](../paniolo-facturx/docs/pdf-layout.md)). Without `--font`, the pages
  use IBM Plex Sans Regular and Bold; `--font` alone emboldens the given font for bold text.
  A watermarked preview may use a placeholder invoice number such as `DRAFT`; the model still
  requires a non-blank number. Assign the final number before creating the final invoice.
- **Factur-X version**: `--facturx-version ZUGFERD_2_5` writes and validates CII for ZUGFeRD 2.5.2 /
  Factur-X 1.09.2, for receivers that still check against the older rules
  (`Paniolo.Builder.facturXVersion`); the default is `ZUGFERD_2_6`. `--facturx-rules` replaces the
  rules only. See
  [what differs](../paniolo/docs/validation.md#write-and-validate-for-zugferd-25).
- **Rules**: `--rules`, `--facturx-rules`, `--extended-ctc-fr-rules`, `--order-x-rules`, and
  `--despatch-advice-rules` configure the facade like the methods of `Paniolo.builder()`.
- **Report in the browser**: `visualize --validate` shows the document as valid or invalid. With `--report FILE`,
  the page shows the findings, but no verdict on the document, because the source of the file is not known; a
  report of another document is marked as such. See
  [validation reports](../paniolo-visualizer/README.md#validation-reports).
- **Calculation check**: `--calculation-check` adds the optional recalculation of the amounts
  (`Paniolo.Builder.calculationCheck(true)`) to `validate` and `visualize --validate`; its
  `PANIOLO-CALC-` findings are warnings or information and do not change validity. They can change
  the exit code when `--fail-on-warnings` or `--reject-rule` rejects them.
- **EN 16931 check**: `--en16931-check` checks CII of the Factur-X profiles BASIC and EN 16931, also in
  PDFs, against the rules of EN 16931 as well (`Paniolo.Builder.en16931Check(true)`); their errors make
  the invoice invalid (exit code `1`). See
  [EN 16931 check](../paniolo/docs/validation.md#check-basic-and-en-16931-against-en-16931-as-well).
- **PDFs from others**: `--strict-pdf-templates` checks that the PDF given with `--pdf`, or a ZUGFeRD 1.0
  PDF to migrate, really conforms to PDF/A, and the PDF written as well
  (`Paniolo.Builder.strictPdfTemplates(true)`). If not, nothing is written and the exit code is `3`.
  Without it, only the declaration in the metadata is read. PDFs with active content, such as
  JavaScript, are always rejected; see [PDFs from others](../paniolo-facturx/README.md#pdfs-from-others).
- **Unknown documents**: `--unknown-documents THROW|REPORT_INVALID` selects what `validate` does with
  a document whose type it cannot detect (`Paniolo.Builder.unknownDocuments`). `THROW` (default)
  lists it as `error` with exit code `3`; `REPORT_INVALID`, the Mustang compatible mode, as
  `invalid` with the `FATAL` finding `XML-PARSE` or `PANIOLO-UNKNOWN-DOCUMENT` and exit code `1`, so
  `--expect invalid` covers it in negative corpora.
- **Rule statistics**: `--rule-statistics` adds the execution statistics
  (`Paniolo.Builder.ruleStatistics(true)`) to the reports of `validate`: per Schematron stylesheet
  the active patterns, fired rules, failed asserts, and successful reports, per PDF/A check the
  checks and the failures per rule. Text shows them as `statistics ...` lines below the file,
  JSON as object `statistics`, XML as element `statistics`. Slower; meant for audits.
- **Size of files**: XML may have at most 20 MiB, like in the library; the system property
  `paniolo.xml.maxBytes` changes it. Every other file, such as a PDF, JSON, a logo, an attachment, or the
  list of `--expectations`, may have at most 512 MiB (`paniolo.cli.maxFileBytes`). `--attach` takes up to
  1,000 files of up to 100 MiB each and 256 MiB together; with more files none is read, and reading ends
  as soon as they are too large. No PDF or report is written then. A PDF that is read, validated, or used
  as visual document may in addition have at most 100 MiB, like in the library (`paniolo.pdf.maxBytes`),
  and JSON at most 100 MiB and 5,000,000 tokens (`paniolo.json.maxBytes`, `paniolo.json.maxTokens`); for
  a PDF or JSON of more than 512 MiB, raise both. `visualize` takes documents of up to 100 MiB and
  reports of up to 64 MiB (`paniolo.visualizer.maxDocumentBytes`, `paniolo.visualizer.maxReportBytes`).
  They are set in bytes, e.g. `java -Dpaniolo.xml.maxBytes=52428800 -jar ...` for 50 MiB of XML.
  `validate` reports larger XML as `invalid` with the finding `XML-PARSE` and a PDF of more than 100 MiB
  with `PANIOLO-PDF-SIZE`; a larger list of `--expectations` is wrong usage with exit code `2`, and any
  other larger file a processing error with exit code `3`.
- **Text output**: control characters in values of a document are shown as Unicode escapes; written
  documents and the content of JSON stay the same.
- **Logging**: only errors are logged; `--verbose` logs details and prints stack traces.

## Exit codes

| Code | Meaning                                                                                   |
|------|-------------------------------------------------------------------------------------------|
| `0`  | Success; all documents valid                                                              |
| `1`  | At least one document invalid, or rejected by `--reject-rule` / `--fail-on-warnings`      |
| `2`  | Wrong usage, e.g. unknown option or missing argument                                      |
| `3`  | Processing error, e.g. file not found, unsupported document, or content the model rejects |

When `validate` processes several files, the exit code covers all of them: `3` if at least one
file could not be processed, otherwise `1` if at least one is invalid, otherwise `0`. With
expected results (see below), `1` means that at least one file does not meet its expectation.
`inventory` returns `3` if a file cannot be read and `0` otherwise, also for invalid or unknown
documents.

## Validation reports

`validate`, `order validate`, and `despatch-advice validate` accept several files and print one
result per file. `--format` selects the output:

- `text` (default): a summary line per file and the findings from `--severity` up (default
  `WARNING`).
- `json`: one JSON object per file and line (JSON Lines) with `file`, `profile`, `valid`, the
  counts per severity, `durationMillis`, and `messages`; easy to process with `jq`.
- `xml`: the [Paniolo validation report](../paniolo/docs/validation.md) of `ValidationResult.toXml()`;
  one file only.
- `pdf`: the same report rendered as PDF/A-3b with `toReportPdf` (needs `paniolo-facturx`, part
  of the CLI); one file only, `--lang de|en|fr` (default `de`). Write it with `-o report.pdf`.

`--quiet` prints nothing, so only the exit code counts.

`--reject-rule RULE` (repeatable) does not accept a valid document with a finding of that rule,
e.g. `PEPPOL-EN16931-R120`, which XRechnung rates as a warning; `--fail-on-warnings` rejects on every
warning. The document stays valid: text shows `valid, rejected by policy: RULE`, JSON adds
`"accepted": false` and `"blocking"`, `--summary` counts it as `rejected by policy`, and the exit
code is `1`. See [acceptance policy](../README.md#acceptance-policy).

### Directories and summaries

The validation commands accept directories as well as files. A directory contributes its `*.xml`
and `*.pdf` files in sorted order; `--recursive` (`-r`) includes sub-directories.
`--include GLOB` replaces the default file patterns and `--exclude GLOB` skips files or whole
sub-directories; both are repeatable and match the path relative to the directory argument
(`archive/**`), a pattern without `/` also the file name at any depth (`*.xml`). Files given
explicitly are always validated.

Every file gets its own result. With `--unknown-documents REPORT_INVALID`, documents of unknown
type are `invalid` instead of `error`; unreadable files stay errors. A processing exception is
listed as `error` (in JSON: an object with `file`, `valid: false` and `error`), also reported on
standard error, and the run continues with the next file. Malformed XML after a recognized root
can already produce an invalid validation result; `--syntax` likewise reports XML parse failures
as findings rather than processing errors.
`--summary` appends the totals: in text `Summary: N files, V valid, I invalid, E not processed`,
in JSON a last object with `"summary": true`, `files`, `valid`, `invalid`, and `errors`. The
totals are counted from the same per-file results. `--format xml` still accepts one document only.

```sh
paniolo validate inbox -r --exclude 'archive/**' --summary
paniolo validate inbox -r -f json --summary | jq -s 'last'
```

### Expected results

For regression tests of document corpora, `--expect valid` or `--expect invalid` states the
expected result of every file (Mustang `validateExpectValid` / `validateExpectInvalid`). `valid`
expects the document to be accepted, `invalid` expects it to be invalid or rejected by the policy
of `--reject-rule` / `--fail-on-warnings`. Text adds `as expected` or `NOT AS EXPECTED: expected
...` to the line of the file, JSON the fields `expected` and `asExpected`, and `--summary` the
counts `as expected` / `not as expected` (JSON: `asExpected`, `notAsExpected`). The exit code is
`1` if a file does not meet its expectation, even if it is valid, and `0` if all do, even if they
are invalid. Files that cannot be processed meet no expectation; they are errors with exit code
`3`.

`--expectations FILE` states the expected result per file, one line `valid PATH` or
`invalid PATH` each, with paths relative to `FILE`; `#` starts a comment. It takes precedence over
`--expect`, which then applies to the files not listed. A listed file that is not among the
validated files is reported as missing (exit code `3`), so a corpus cannot shrink unnoticed.

```sh
paniolo validate corpus/positive -r --expect valid --summary
paniolo validate corpus/negative -r --expect invalid --summary
paniolo validate corpus -r --expectations corpus/expected.txt --summary
```

```text
# corpus/expected.txt
valid    positive/xrechnung-ubl.xml
invalid  negative/missing-buyer-reference.xml
```

## Inventory

`inventory` lists a document stock without reading the documents into the model (Mustang
`metrics`), e.g. to plan a migration or to find unexpected documents in an inbound channel. It
accepts files and directories like `validate` (`-r`, `--include`, `--exclude`) and reports per file:

- the format: `CII`, `UBL_INVOICE`, `UBL_CREDIT_NOTE`, `ZUGFERD_1`, `ORDER_X`, `CIDA`,
  `UBL_DESPATCH_ADVICE`, for PDFs `PDF/` and the format of the embedded XML, `PDF` for a PDF
  without document XML, `UNKNOWN` with the root element, or `MALFORMED` with the parser message;
- the profile (`EN16931`, `EXTENDED`, `XRECHNUNG 3.0`, `PEPPOL BIS 3`, `COMFORT`, ...) and the
  specification identifier (BT-24 / `CustomizationID`) it is derived from;
- the document type code, e.g. `380`;
- for PDFs the producing software as recognized by `producer`;
- with `--validate` the validity (CIDA and unknown documents are not validated).

The summary counts the files per format, profile, and producer, and with `--validate` the valid,
invalid, and not validated documents. `-f json` writes one object per file and a last object with
`"summary": true`; `--summary-only` prints the summary alone.

```sh
paniolo inventory archive -r --summary-only
paniolo inventory inbox -r --validate -f json | jq -s 'last'
```

```text
inbox/r-1.xml: CII, XRECHNUNG 3.0 (urn:cen.eu:en16931:2017#compliant#urn:xeinkauf.de:kosit:xrechnung_3.0), type 380
inbox/r-2.pdf: PDF/CII, EN16931 (urn:cen.eu:en16931:2017), type 380, producer Mustang (producer "PDFBox")
Summary: 2 files, 0 not readable
  Formats: CII 1, PDF/CII 1
  Profiles: EN16931 1, XRECHNUNG 3.0 1
  Producers: Mustang 1
```

## Examples

```sh
# Validate all received invoices, including sub-directories, with a summary
paniolo validate inbox --recursive --summary

# List the rule IDs of all errors as JSON
paniolo validate -f json invoice.xml | jq -r '.messages[] | select(.severity == "FATAL" or .severity == "ERROR") | .rule'

# Archive the XML validation report next to the invoice
paniolo validate -f xml -o invoice.report.xml invoice.xml

# Convert UBL to CII
paniolo to-xml invoice-ubl.xml --syntax CII -o invoice-cii.xml

# Edit an invoice as JSON and write it as XRechnung UBL
paniolo read invoice.xml -o invoice.json
paniolo to-xml invoice.json --syntax UBL -o invoice.xml

# Create a hybrid XRechnung PDF from the XRechnung JSON above and check it, incl. PDF/A
paniolo to-facturx invoice.json --pdf layout.pdf --profile XRECHNUNG --attach timesheet.pdf -o factur-x.pdf
paniolo validate factur-x.pdf

# Embed XML of another system unchanged; findings on stderr, exit code 1 if invalid.
# The PDF is written in this case, too: pass it on only after exit code 0
paniolo embed-xml received.xml --pdf layout.pdf --profile EN16931 -o factur-x.pdf && cp factur-x.pdf outbox/

# stderr has severity, rule, and location of the findings, e.g. for a log. The texts may quote the invoice,
# such as amounts or a bank account: they are only in the XML report, for those who may see the invoice
# The report needs a file of its own: a path or link to the PDF or to a file that is read is refused
# The PDF is written first, to its file or to standard output, and the report after that. Exit code 3 means that at
# least one of them is missing: an earlier report is only replaced once the PDF is written.
# A new report can be read only by its owner; a file that is replaced keeps its permissions. On Windows, the
# files get the permissions of the directory, and a redirected standard stream is not recognized as the report
paniolo embed-xml received.xml --pdf layout.pdf --profile EN16931 --report findings.xml -o factur-x.pdf

# The same with a visual PDF from somebody else: it must really conform to PDF/A
paniolo embed-xml received.xml --pdf upload.pdf --profile EN16931 --strict-pdf-templates -o factur-x.pdf

# Factur-X without a PDF of your own: Paniolo renders the page
paniolo to-facturx invoice.json --profile XRECHNUNG --logo logo.png --footer "Amtsgericht Berlin HRB 12345 B" -o factur-x.pdf

# Preview for checking before sending: only the page, no XML, with watermark
paniolo to-pdf invoice.json --watermark PREVIEW --pdf-profile PREVIEW -o preview.pdf

# Unpack a received Factur-X PDF
paniolo extract-xml received.pdf -o received.xml

# Read the PDF from standard input and write the embedded XML unchanged to standard output
paniolo extract-xml - < received.pdf > received.xml
paniolo attachments received.pdf --extract attachments/

# Readable copy for the archive or an e-mail: one HTML file, opens offline, with the validation result
paniolo visualize received.pdf --validate --lang en -o received.html

# Pipe: extract, convert, and validate without temporary files
paniolo extract-xml received.pdf | paniolo to-xml - --syntax UBL | paniolo validate -
```
