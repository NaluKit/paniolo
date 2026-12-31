# Paniolo Visualizer

`paniolo-visualizer` shows electronic invoices, orders, and despatch advices in the browser. Its
core is `<paniolo-viewer>`, a web component without dependencies that takes the document **as bytes**,
reads it in the browser, and renders it. It runs in any web application (plain HTML, Angular, React,
Vue, GWT/J2CL, server-rendered pages) and needs no server, no network access, and no build step.
Try it with your own invoice in the [live demo](https://www.nalukit.org/content/paniolo/demo.html); the file stays in
your browser.

```html
<script type="module"
        src="/paniolo-visualizer/paniolo-visualizer.js"></script>

<paniolo-viewer lang="de"></paniolo-viewer>

<script type="module">
    const response = await fetch('/api/invoices/4711');                  // XML or PDF
    document.querySelector('paniolo-viewer').load(await response.arrayBuffer());
</script>
```

The Maven artifact contains the component as `META-INF/resources/paniolo-visualizer/paniolo-visualizer.js`,
so servlet containers, Spring Boot, and Quarkus serve it as `/paniolo-visualizer/paniolo-visualizer.js`
without configuration. The Java class `PanioloVisualizer` writes standalone HTML pages with the
component and the document, e.g. for archives or e-mails; the CLI does the same with
[`paniolo visualize`](../paniolo-cli/README.md).

```xml
<dependency>
  <groupId>io.github.nalukit</groupId>
  <artifactId>paniolo-visualizer</artifactId>
  <version>3.0.1</version>
</dependency>
```

## What it shows

| Document                                              | Formats read in the browser                                      |
|-------------------------------------------------------|------------------------------------------------------------------|
| Invoice and credit note (XRechnung, EN 16931, Peppol) | UBL 2.1 Invoice and CreditNote incl. sub invoice lines, CII D16B |
| Factur-X / ZUGFeRD 2, all profiles, EXTENDED-CTC-FR   | CII, also embedded in PDF/A-3                                    |
| ZUGFeRD 1.0                                           | XML, also embedded in PDF                                        |
| Order, order change, order response                   | Order-X 1.0, also embedded in PDF                                |
| Despatch advice (delivery note)                       | UBL 2.1 DespatchAdvice (Peppol, 1Lieferschein), CIDA             |
| Validation report                                     | Paniolo report (`ValidationResult.toXml()`), KoSIT report, SVRL  |

The view has these tabs:

- **Overview**: seller, buyer, document data, payment (IBAN, BIC, remittance information, terms),
  totals with the VAT per rate, notes.
- **Lines**: all lines with quantity, unit, price, VAT, and amount; nested sub-lines (CII EXTENDED,
  XRechnung extension); details per line such as item identifiers, attributes, line allowances and
  charges, periods, batches and serial numbers, and in EXTENDED the product, delivery, and
  reference details, the effective net price (BT-X-623, BT-X-624, Factur-X 1.10.0), prices including VAT
  (BT-X-619, BT-X-621) and the old and new price groups (AAL, AAK), and every
  invoiced object identifier (BT-128), e.g. the sub-invoice (AFL) next to the object (AVV).
- **Details**: VAT breakdown, document allowances and charges, references (order, contract, project,
  preceding invoices, ...), delivery, further parties, and the process identifiers. EXTENDED
  logistics service charges count in the charges (BT-108), financial adjustments in the amount due.
- **Attachments**: files embedded in the XML and in the PDF, with download and preview (PDF and
  images), and the original PDF.
- **Validation** (with a report): verdict, findings per stage with rule ID and location; findings
  that belong to a line are marked there and link to it. The verdict and the links need a report that
  belongs to the document, see [validation reports](#validation-reports).
- **XML**: the formatted source, to copy or download.

EXTENDED codes that qualify another value are shown with their label and code: the document
language (LanguageID), the subject and content code of document and line notes (a note may state
its content code instead of its text), the account type of accounting references (code list 52),
the line status code next to the kind of line, and the code of the date the VAT of a line becomes due. The VAT point basis of the document (BT-8) is shown by its meaning, in the viewer and in the PDF. The PDF of `paniolo-facturx` leaves these codes
out, as it is laid out for the recipient in the chosen language; only a note stated by its content
code alone shows that code there.

Code lists are shown with their names (document types, payment means, VAT categories, units, note
subjects, identifier schemes; countries and currencies with `Intl.DisplayNames`). Amounts are
formatted exactly as written in the document, with the locale of the viewer: no digit is rounded
away, also not with more than 20 decimals or a very large integer part (such values are composed from the
decimal string with the grouping and separators of the locale). Dates that do not exist (30 February,
hour 25) and years before 1000 are shown as written in the document instead of being shifted; CII date
formats 102, 203, and 204 (with seconds) are read. Labels exist in German, English, and French.

`print()` and the print button print all tabs except the XML, without the host page. The layout
adapts to the width of the component (container queries): in narrow containers the lines are shown
as cards.

## API

### Attributes

| Attribute        | Meaning                                                                                            |
|------------------|----------------------------------------------------------------------------------------------------|
| `lang`           | `de`, `en`, `fr`, or a locale such as `de-AT`; default: the closest `lang` or the browser language |
| `theme`          | `auto` (default, follows `prefers-color-scheme`), `light`, `dark`                                  |
| `src`            | URL to fetch the document from (same-origin credentials)                                           |
| `report-src`     | URL to fetch a validation report from                                                              |
| `report-trusted` | the page vouches for the source of `report-src`, see [validation reports](#validation-reports)     |
| `tabs`           | comma-separated subset of `overview,lines,details,attachments,validation,xml`                      |
| `dropzone`       | shows a drop area and a file picker; dropped reports are recognized                                |

### Methods and properties

```js
const viewer = document.querySelector('paniolo-viewer');

await viewer.load(bytes);                        // Uint8Array, ArrayBuffer, Blob, Response, XML text, or Base64
await viewer.load(bytes, {report: reportBytes});
await viewer.load(bytes, {report: reportBytes, trusted: true});   // the page vouches for the source of the report
await viewer.loadReport(reportBytes);            // add a report later; {trusted: true} as second argument
viewer.model;                                    // the view model of the document (see below)
viewer.report;                                   // the parsed report
viewer.reportStatus;                             // { binding, trusted, verdict }, see below
viewer.tab = 'lines';                            // select a tab
viewer.print();
viewer.clear();
```

`load` returns the model and is rejected if the document or the report cannot be read; the component shows
the error in any case. If only the report fails, the document is kept: `loadReport` with a correct report,
or with `null`, shows it. A new document, `clear()`, or a new report ends the downloads of `src` and
`report-src` that it replaces; a `Response` passed to `load` or `loadReport` belongs to the caller and is
read to its end or to the [limit](#limits), but no longer shown. The module also exports the parser for use without the component:

```js
import {parse, parseReport} from '/paniolo-visualizer/paniolo-visualizer.js';

const model = await parse(bytes);   // { kind, syntax, profile, number, seller, buyer, lines, totals, attachments, xml, ... }
```

### Validation reports

A report shows the document as valid or invalid only if both conditions are met:

- **It belongs to the document.** `ValidationResult.toXml()` states the SHA-256 digest and the size of the
  validated file, and the viewer compares them with the document it shows. For a PDF, the report also states the
  digest of the XML that was validated in it; it must be the XML that the viewer shows.
- **The page vouches for its source**, with `trusted: true` in `load` or `loadReport`, or with the attribute
  `report-trusted` for `report-src`. Anyone can write a report with a matching digest, so set it only for reports
  that your own server has created. Files that a user drops or chooses are never trusted.

| `reportStatus.binding` | The report                                                                 | Shown                                                                               |
|------------------------|----------------------------------------------------------------------------|-------------------------------------------------------------------------------------|
| `document`             | belongs to the shown file, and in a PDF to the shown XML                   | trusted: valid or invalid; otherwise "loaded separately", with the result it states |
| `xml`                  | belongs only to the XML in the shown PDF                                   | the same, but as "XML valid" or "XML invalid"                                       |
| `pdf`                  | belongs to the shown PDF, but does not state which XML in it was validated | trusted and invalid: "PDF invalid"; otherwise "shown data not confirmed"            |
| `otherXml`             | belongs to the shown PDF, but other XML in it was validated                | a warning, without the result                                                       |
| `unknown`              | states no digest: older Paniolo reports, KoSIT reports, and SVRL           | "cannot be assigned", with the result it states                                     |
| `mismatch`             | belongs to another file                                                    | a warning, without the result                                                       |
| `null`                 | there is no report or no document                                          | nothing                                                                             |

`reportStatus.verdict` is `valid`, `invalid`, or `null` without a verdict. Findings are linked with the lines of the
document only for `document` and `xml`.

The XML is compared because the viewer and the server read a PDF in different ways: in a PDF that was manipulated on
purpose, they may find different invoices. If the XML differs, let the server extract it, validate that, and
show the XML with its report instead of the PDF.

When `report-src` changes or is removed, its report and verdict end at once. A verdict returns only after the next
report has been loaded and matched; a download that fails does not bring the previous one back. A report that the
page passes with `load` or `loadReport` does not depend on the attributes.

The viewer copies the bytes it is given, so the page may reuse its buffer after the call. It also hands out copies:
`viewer.model`, `viewer.report`, the results of `load` and `loadReport`, and `detail.model` of `paniolo-load` belong to
the page. Changing them changes neither what is shown, previewed, printed, or downloaded nor `reportStatus`; only
loading does. The page gets one copy per loaded document and report, however often it asks, with the bytes of the PDF
and the attachments. It is made when the page first asks for it, so a page that only uses `src` needs no memory
for it.

A report with a `FATAL` or `ERROR` finding, with such findings in its summary, or with a failed stage is never
valid; if it states that it is, the viewer points out the contradiction (`report.contradictory`).

A document that is passed as text matches a report only if its UTF-8 bytes are those of the validated file;
otherwise the binding is `unknown`. Pass the bytes of the file.

### Events

All events bubble and cross the shadow boundary.

| Event           | `detail`                                                                                                                                                                                                                        |
|-----------------|---------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| `paniolo-load`  | `{ model, title }`, e.g. title `Invoice R-2026-001` in English                                                                                                                                                                  |
| `paniolo-error` | `{ error, code, message }`; codes: `empty`, `input`, `xml`, `unknownRoot`, `isReport`, `notReport`, `lineHierarchy`, `invalidBoolean`, `pdf`, `pdfEncrypted`, `pdfNoXml`, `multipleInvoices`, `pdfTooLarge`, `tooLarge`, `fetch`; `unknown` for any other error |
| `paniolo-tab`   | `{ tab }`                                                                                                                                                                                                                       |

### Styling

The component uses a shadow root. Colors, font, and radius come from CSS custom properties that the
host page can set:

```css
paniolo-viewer {
    --paniolo-accent: #0a5; /* links, active tab */
    --paniolo-font-family: Inter, sans-serif;
    --paniolo-font-size: 15px;
    --paniolo-radius: 4px;
    --paniolo-background: #fff;
    --paniolo-surface: #f6f6f6;
    --paniolo-border: #ddd;
    --paniolo-text: #222;
    --paniolo-heading: #111;
    --paniolo-muted: #666;
}

paniolo-viewer::part(header) {
    border-top-color: #0a5;
}
```

Parts: `root`, `header`, `actions`, `tabs`, `totals`, `lines`, `xml`, `dropzone`.

## Standalone HTML from Java

```java
PanioloVisualizer visualizer = PanioloVisualizer.create();          // thread-safe, create once

String html = visualizer.toHtml(pdfOrXml);                          // German
String withReport = visualizer.toHtml(pdfOrXml,
                                      paniolo.validate(pdfOrXml)
                                             .toXml()
                                             .getBytes(StandardCharsets.UTF_8),
                                      true,                         // the report is from this application
                                      Locale.ENGLISH);              // with the validation result
String js = visualizer.script();                                    // serve the component yourself
```

Without the argument `true`, the page shows the findings, but no verdict on the document, see
[validation reports](#validation-reports). `pdfOrXml` must be the bytes that were validated.

The page contains the script and the Base64 encoded document and opens offline. `toHtml` rejects a
document of more than 100 MiB or a report of more than 64 MiB with an `IllegalArgumentException`; the system
properties `paniolo.visualizer.maxDocumentBytes` and `paniolo.visualizer.maxReportBytes` change these limits,
also those of the page.

## Privacy and embedding

- The document is read in the browser; nothing is sent anywhere. The component loads no fonts,
  scripts, or styles from the network.
- All values of the document are shown as text.
- Attachments are offered as downloads; PDFs and raster images also have a preview. External
  attachment links are shown as links for `http` and `https`.
- No inline `style` attributes; the styles are an adopted style sheet, so a Content Security Policy
  without `'unsafe-inline'` for styles works in current browsers.

## Browser tests

The Java tests check the HTML and the script as text. `ViewerBrowserTest` runs the real parser and
`<paniolo-viewer>` in a browser (Playwright for Java, a local HTTP server, no network): UBL, CII, and
Factur-X PDF load; sub-lines, attachments, and the validation report appear; the language switches
between German, English, and French; values of an invoice are shown as written; empty, malformed,
unknown, broken PDF, and too large input end in the error view, after which the viewer loads the next
document; an answer without end is read up to the limit, and outdated downloads are aborted.
It needs a browser and therefore runs with a profile, and in the CI job `visualizer-browser`:

```sh
mvn verify -P browser-tests -pl paniolo-visualizer
mvn verify -P browser-tests -pl paniolo-visualizer -Dpaniolo.browser.channel=chrome   # the installed Chrome
```

## Limits

- Encrypted PDFs are not read. PDF streams with filters other than `FlateDecode` are skipped.
- A PDF with several different invoices is not shown; it ends with the error code `multipleInvoices`, as the
  Java API rejects it. Files with the name of an invoice (`factur-x.xml`, `xrechnung.xml`,
  `zugferd-invoice.xml`, `ZUGFeRD-invoice.xml`) are compared by content, whichever of several names of a
  file it is: copies are one invoice, and a file with another root element, such as an attachment, does not
  count. The viewer finds the objects of a PDF by scanning it, not with its cross-reference table, so for a
  PDF that was manipulated on purpose it may still find another invoice than other software. Validate
  documents of unknown origin on the server.
- A document may have up to 100 MiB and a validation report up to 64 MiB, whatever way they get into the
  viewer or the parser: `load`, `loadReport`, `parse`, `parseReport`, `src`, `report-src`, dropped or chosen
  files, and standalone HTML. The size is checked before the input is read or converted; a response is read
  up to the limit, whatever length it announces. Text counts in UTF-8, Base64 with the bytes it stands for.
  Files that are dropped or chosen together may have the sum of both limits, and each of them the limit of a
  document, because only the content tells which one is the report. Of a file larger than a report may be,
  the viewer first reads the start, up to the root element; if it is a report, the rest is not read.
  Anything larger ends with the error code `tooLarge`. The exported object `inputLimits` (`documentBytes`,
  `reportBytes`, in bytes) changes the limits before a document is loaded:

  ```js
  import {inputLimits} from '/paniolo-visualizer/paniolo-visualizer.js';

  inputLimits.documentBytes = 20 * 1024 * 1024;
  ```
- A PDF may have up to 64 MiB of decoded content per stream and 256 MiB per document. A larger or a
  badly damaged PDF is not read in part; it ends with the error code `pdfTooLarge`. The exported
  object `pdfLimits` of the module (`streamBytes`, `documentBytes`, in bytes) changes the sizes before
  a document is loaded:

  ```js
  import {pdfLimits} from '/paniolo-visualizer/paniolo-visualizer.js';

  pdfLimits.documentBytes = 512 * 1024 * 1024;
  ```
- Lines may have up to 100 levels of parents (`lineHierarchy` otherwise). Numbers of more than 64
  characters are shown as they are in the document, without the format of the language.
- The component shows the data; it does not validate. Validate with the `Paniolo` facade (or
  `paniolo validate -f xml`) and pass the report.
- A verdict is as reliable as the page that shows it: a standalone HTML file from others may state anything.
- No PDF rendering of the visualization (Mustang uses Apache FOP for that); print to PDF with the
  browser, or render an archivable PDF/A on the server with
  [`paniolo-facturx`](../paniolo-facturx/docs/pdf-layout.md).
- Requires a current browser: ES modules, custom elements, `DecompressionStream` (PDF), container
  queries; Chrome/Edge 105+, Firefox 113+, Safari 16.4+.

## Compared with the Mustang visualizer

The [Mustang project](https://www.mustangproject.org) renders invoices with the XSLT of the KoSIT
XRechnung visualization (XSLT 2.0, Saxon on the server) to HTML and, with Apache FOP, to PDF; and it
renders its validation log. XSLT 2.0 does not run in browsers, so Paniolo reads the documents in
JavaScript instead:

| Feature                           | Mustang                    | Paniolo Visualizer                               |
|-----------------------------------|----------------------------|--------------------------------------------------|
| Runs in                           | Java (server)              | browser; Java/CLI write standalone HTML          |
| Input                             | file name or stream        | bytes, Blob, Response, URL                       |
| CII, UBL Invoice, UBL CreditNote  | yes                        | yes                                              |
| ZUGFeRD 1.0, Order-X              | yes                        | yes                                              |
| Despatch advices (UBL, CIDA)      | no                         | yes                                              |
| Factur-X PDF                      | extract the XML first      | read directly, incl. attachments and PDF preview |
| Languages                         | de, en, fr                 | de, en, fr                                       |
| Validation result                 | separate log visualization | tab in the same view, findings linked to lines   |
| PDF output                        | yes (FOP)                  | browser print; PDF/A-3 with `paniolo-facturx`    |
| Dark mode, responsive, embeddable | no                         | yes                                              |

## Demo

`demo/index.html` loads the samples from `src/test/resources/samples`. Serve the repository root
with any static server and open the page:

```sh
python3 -m http.server 8765
# http://localhost:8765/paniolo-visualizer/demo/index.html
```
