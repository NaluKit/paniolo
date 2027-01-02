# Paniolo XML

The package `io.github.nalukit.paniolo.xml` of [`paniolo`](../README.md) contains the shared XML
writer and reader interfaces and XML utilities used by the [UBL](ubl.md) and [CII](cii.md)
adapters. Applications using the `Paniolo` facade do not need them directly; the website shows how to
[convert UBL to CII with the facade](https://www.nalukit.org/content/paniolo/convert-ubl-cii.html).

## Writer interface

`io.github.nalukit.paniolo.xml.InvoiceXmlWriter` defines:

| Method             | Result                     |
|--------------------|----------------------------|
| `toXml(Invoice)`   | XML as a `String`          |
| `toBytes(Invoice)` | XML encoded as UTF-8 bytes |

This allows application code to use either syntax through the same interface:

```java
import io.github.nalukit.paniolo.model.Invoice;
import io.github.nalukit.paniolo.xml.InvoiceXmlWriter;

// Given an Invoice invoice and an InvoiceXmlWriter writer:
String xml = writer.toXml(invoice);
byte[] utf8 = writer.toBytes(invoice);
```

These interfaces do not select a syntax or validate an invoice. Choose a concrete writer
and run the [validation](validation.md) separately.

## Reader interface

`io.github.nalukit.paniolo.xml.InvoiceXmlReader` defines:

| Method                                | Result                                       |
|---------------------------------------|----------------------------------------------|
| `read(Document)`                      | `Invoice` from a parsed DOM document         |
| `read(Document, ReadMode)`            | `ReadResult` with invoice and `ReadWarning`s |
| `fromXml(String[, ReadMode])`         | from XML characters                          |
| `fromBytes(byte[][, ReadMode])`       | from encoded XML                             |
| `fromStream(InputStream[, ReadMode])` | from a stream, which stays open              |

Malformed XML and content the model cannot represent raise `IllegalArgumentException`;
I/O failures raise `UncheckedIOException`. Readers recalculate totals. In `ReadMode.STRICT`, the
default, they reject documents whose stated VAT total or amount due differ, or whose line net
amount exceeds the tolerance of quantity x net price / price base quantity plus line charges
minus allowances. The price tolerance uses half a unit of its last decimal (at least two decimal
places), scaled by the absolute quantity / base quantity, plus half a cent for the amount.
`ReadMode.LENIENT` recalculates the net price of such lines,
keeps the calculated totals, drops allowance reason codes outside UNTDID 5189 that come with a
reason text and percentages without base amount, keeps only the first of differing payment means
blocks and of differing payment references (UBL `PaymentID`, BT-83), turns ZUGFeRD 1.0 text-only lines into notes, and reports each deviation as a
`ReadWarning`: `READ-LINE-NET-PRICE`, `READ-TAX-TOTAL`, `READ-PAYABLE-AMOUNT`, `READ-REASON-CODE`,
`READ-PERCENTAGE`, `READ-PAYMENT-MEANS`, and `READ-TEXT-LINE`. The CII reader keeps insurance tax
(`TypeCode=AAM`) separately from VAT in `ExtendedInformation.otherTaxes` and
`LineExtension.otherTaxes`; document-level taxes count in the totals. The CII writer preserves
them in Factur-X EXTENDED; UBL and other output profiles are rejected. The UBL reader recognises
the tax scheme `VAT` (`cac:TaxScheme/cbc:ID` of a party or a tax category) regardless of case, as
the EN 16931 UBL model rules do. Other unsupported tax types
(CII `TypeCode`, UBL `TaxScheme/ID`) are never read as VAT: strict reading rejects them,
lenient reading reports them as `READ-OTHER-TAX` and leaves them out. In EXTENDED, an exemption
reason of a line, allowance, or charge that differs from its VAT breakdown, and a further breakdown
of the same category and rate with another reason, are rejected by strict reading and reported as
`READ-TAX-EXEMPTION` by lenient reading, which keeps the text of the first breakdown.

`ReadMode.LENIENT_KEEP_LINES` accepts the same deviations as `LENIENT` except that it rejects
any line whose net price or quantity would have to change. All modes can retain a stated BT-131
within the price-rounding tolerance and still list its difference from the calculation in
`ReadResult.deviations()`.

A line of the profile EXTENDED whose allowance or charge on the gross price states an amount below
zero is rejected by strict reading. Lenient reading drops the gross price adjustments of the line,
keeps its gross and net price, and reports `READ-GROSS-PRICE-ADJUSTMENT`.

In all modes, amounts and quantities must have the form of `xs:decimal`, without exponent.

All modes report values the model does not keep or interpret, without changing an amount:
`READ-CASH-DISCOUNT` (a payment terms line that looks like a cash discount, kept as text, or a base date or amount
of a ZUGFeRD 1.0 cash discount that is not kept; a period in months, also in Factur-X EXTENDED, is reported by
lenient reading only and rejected by strict reading),
`READ-DUE-DATE` (the end of a ZUGFeRD 1.0 cash discount that differs from the due date; different due dates
are reported by lenient reading only),
`READ-IDENTIFIER` (a further identifier of a business term with one identifier),
`READ-SPECIFICATION-VERSION` (a document of EN 16931:2026, read with the business terms of
EN 16931:2017), and `READ-TAX-CATEGORY` (a VAT category that a ZUGFeRD 1.0 document does not state and the
reader derives). All codes are listed in
[Reading an invoice](../../README.md#reading-an-invoice). The writers reject invoices whose specification identifier states EN 16931:2026.

`ReadResult.stated()` retains the stated amounts and `deviations()` lists differences from the
model, including totals not compared by strict reading. `isExact()` checks only whether there
are read warnings; it does not guarantee field-level or byte-level fidelity.
`requireNoDeviations()` rejects any listed amount difference, including a retained BT-131 and
totals that strict reading does not compare. Implementations
provide `read(Document, ReadMode)`; the other read methods delegate to it.

`importXml(byte[], ReadMode)` returns an `ImportResult` with
both the read result and the original XML. `ImportResult.export(ExportVariant.ORIGINAL, null)`
returns those original bytes; `NORMALIZED` takes an `InvoiceXmlWriter` and writes the model again.
It is refused after `READ-OTHER-TAX`, as it would drop that unsupported tax and change the amount
due; `NORMALIZED_DROPPING_OTHER_TAXES` accepts the loss explicitly. It does not bypass the
writer's restrictions on supported `AAM` taxes in other profiles or syntaxes.
The facade exposes this through `importInvoice` and `export`; see
[importing received invoices](../../README.md#importing-received-invoices-with-their-original-amounts).

Implementations of both interfaces are stateless and can be shared between threads.
Each call creates its own DOM document, parser, and transformer.

## XML utilities

The package `io.github.nalukit.paniolo.xml.util` holds internal helpers for the syntax adapters:
`XmlBuilder` writes and `XmlElement` navigates namespace-aware DOM trees, and
`InvoiceConsistency` completes tax categories from the VAT breakdown, and `ReadContext` collects
the warnings of one read and holds the shared line and total checks. Applications should not depend on them.
`XmlDocuments` creates and parses namespace-aware DOM documents. Documents with a DTD are not
accepted, as no invoice syntax uses one, and the size of a document follows
[`paniolo.xml.maxBytes`](../../README.md#document-sizes-and-system-properties). The `InputStream`
and `Reader` overloads leave the caller-owned input open.

`XmlBuilder` is an internal writing utility shared by the syntax adapters. It manages
namespaces, escapes text, and serializes XML as UTF-8. Applications generally do not need
to use it directly.

Tests run with the tests of [`paniolo`](../README.md#build-and-tests).
