# Paniolo Shared Model

`paniolo-shared-model` provides the immutable model shared by all Paniolo modules: invoices and
credit notes (EN 16931, XRechnung, Factur-X EXTENDED), orders (Order-X), quotations, and despatch advices, with
builders, code lists, and the calculation of all amounts. It requires Java 21 and has no runtime
dependencies.

## Dependency

For the published release, add the dependency below. After installing the current source from
the repository root with `mvn install`, use `HEAD-SNAPSHOT` instead; see
[installation and version scope](../README.md#installation).

```xml
<dependency>
  <groupId>io.github.nalukit</groupId>
  <artifactId>paniolo-shared-model</artifactId>
  <version>3.0.0</version>
</dependency>
```

The `paniolo` module includes this dependency transitively.

## Invoice model

The main types are:

| Type                                                                            | Purpose                                                                                                                                                                                           |
|---------------------------------------------------------------------------------|---------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| `Invoice`                                                                       | Immutable invoice with a builder and syntax-independent fields                                                                                                                                    |
| `InvoiceLine`, `LineAdjustment`, `ItemClassification`, `ItemAttribute`          | Line with price details, line allowances and charges, period, references, and item information (BG-25 to BG-32)                                                                                   |
| `Party`, `Address`, `Contact`, `ElectronicAddress`                              | Seller and buyer information                                                                                                                                                                      |
| `Payee`, `SellerTaxRepresentativeParty`                                         | Separate payee and seller tax representative                                                                                                                                                      |
| `InvoiceNote`, `References`, `PrecedingInvoiceReference`                        | Notes with subject codes and document references                                                                                                                                                  |
| `InvoicePeriod`, `DeliveryInformation`                                          | Invoicing period, delivery date, place, and address                                                                                                                                               |
| `TaxCategory`                                                                   | VAT category, rate, and optional exemption information                                                                                                                                            |
| `DocumentAdjustment`                                                            | Document allowance or charge with optional base amount, percentage, and reason code                                                                                                               |
| `PaymentInstruction`, `CreditTransfer`, `AccountIdType`, `PaymentCardInformation`, `DirectDebit` | Payment means; credit transfer accounts distinguish IBAN and proprietary account numbers |
| `CashDiscount`                                                                  | Cash discount (Skonto) in the XRechnung payment terms format (BT-20)                                                                                                                              |
| `ThirdPartyPayment`                                                             | Third party payment of the XRechnung extension (BG-DEX-09)                                                                                                                                        |
| `AdditionalSupportingDocument`, `Attachment`                                    | Referenced or embedded supporting documents                                                                                                                                                       |
| `ProcessControl`                                                                | Business process and specification identifiers                                                                                                                                                    |
| `InvoiceTotals`, `VatBreakdown`                                                 | Calculated monetary totals and VAT breakdowns; document-level `OtherTax` amounts count in total tax and amount due |
| `OtherTax` in `model.extended` | Insurance tax (`AAM`) apart from VAT; document-level taxes count in totals, line-level taxes describe the line only |
| `DocumentTotals` | Stated totals and VAT breakdown of an invoice without lines (Factur-X MINIMUM and BASIC WL) |
| `VatAmount` | Stated VAT category tax amount (BT-117) retained within the model's rounding tolerance |
| `Order`, `OrderLine`, `OrderTotals` in `model.order`                            | Order-X orders, order changes, and order responses                                                                                                                                                |
| `Quotation`, `QuotationLine` in `model.quotation`                               | Quotations with standard and optional lines; `toInvoice(...)` creates the invoice, no XML syntax                                                                                                  |
| `DespatchAdvice`, `DespatchLine`, `DespatchItemInstance` in `model.despatch`    | Despatch advices (delivery notes) after Peppol BIS Despatch Advice 3, written as UBL or CIDA                                                                                                      |
| `ExtendedInformation`, `LineExtension`, `PartyExtension`, and `model.extended`  | Header and line information of the Factur-X profile EXTENDED: further parties, delivery terms, references, payment terms, logistics service charges, advance payments, sub-lines, product details, several allowances and charges on the gross price (`GrossPriceAdjustment`), and of Factur-X 1.10.0 the effective net price, prices including VAT, and old and new prices (`PriceVariant`, `PriceType`) |

Model types are in `io.github.nalukit.paniolo.model` and its packages `common`, `extended`
(Factur-X EXTENDED), `order` (Order-X), `quotation` (quotations), and `despatch` (despatch advices).
See the [project README](../README.md#generating-an-invoice) for a complete construction example.

```java
import io.github.nalukit.paniolo.model.Invoice;

import java.math.BigDecimal;

// Given an Invoice built with Invoice.create():
BigDecimal payableAmount = invoice.totals()
                                  .payableAmount();
BigDecimal taxAmount = invoice.totals()
                              .taxAmount();
```

Amounts use `BigDecimal`. Line net amounts and tax amounts per VAT group are rounded to
two decimal places with `HALF_UP`. Totals include document allowances, charges, and
prepayments, and for the profile EXTENDED logistics service charges; EXTENDED subtotal and
information lines do not count. The VAT breakdown has one entry per category and rate; a French
multi-vendor invoice (EXTENDED-CTC-FR, `ProcessControl.isFrenchMultiVendor()`) has one per
sub-invoice, category, and rate (`TaxCategory.subInvoiceNumber()`). Lists are copied when an
invoice is built. Permitted stated line amounts and `Invoice.vatAmounts()` can preserve amounts
that differ from a recalculation within the documented rounding tolerances. EXTENDED financial
adjustments and XRechnung third party payments change the amount due only.

`InvoiceLine.Builder.netAmount(...)` keeps a stated BT-131 within the rounding tolerance of
its net price. The tolerance is half a unit of the last price decimal, using at least two decimal
places, multiplied by `abs(quantity) / priceBaseQuantity`, plus 0.005 for rounding the amount.
For quantity 20 and base quantity 1, a price of `2.77` permits a stated amount of `55.46`, while
`2.7700` does not. Preserve the price's `BigDecimal` scale when its precision matters. Line
allowances and charges enter the calculated amount before comparison; a larger difference is
rejected. Readers report accepted BT-131 differences separately from import warnings; see
[read modes](../paniolo/README.md#usage).

An invoice without lines, as in the Factur-X profiles MINIMUM and BASIC WL, sets
`statedTotals(DocumentTotals)` instead; `totals()` then returns these amounts and derives the
amount with VAT and the amount due. Seller and buyer always need a name. For invoices with
lines, an address with the country alone (`Address.ofCountry`) is sufficient for the model;
profile-specific requirements such as city and post code in XRechnung are checked by validation.
A street is optional. Orders and despatch advices require party addresses with at least one field
beyond the country, as does the item seller of an EXTENDED line. French multi-vendor invoices can
name item sellers partially. MINIMUM also permits a buyer without an address.

Regular lines need quantity, unit, net price, and VAT category. EXTENDED subtotal (`GROUP`) and
information lines may leave out the VAT category and the net price, and without net price also
quantity and unit. A payment card next to credit transfer accounts in one payment instruction is
accepted only in an EXTENDED-CTC-FR invoice. A credit transfer can also retain direct debit
information; XRechnung restrictions on this combination are checked during XML validation.
Repeated invoice line identifiers are accepted unless they would make the EXTENDED line
hierarchy ambiguous.

Defaults are EUR, document type `380`, and XRechnung 3 process identifiers. `InvoiceTypeCode`
holds the 62 document types permitted by EN 16931 with their UN/CEFACT names; `isCreditNote()`
marks the credit note types (e.g. `381`). The model performs structural checks; XML business-rule
validation is provided by the [validation of `paniolo`](../paniolo/docs/validation.md).

## Thread safety

`Invoice` and all model records are immutable and can be shared between threads; their
constructors copy lists and attachment content. Builders are mutable and belong to one
thread. Static factories (`create()`, `of(...)`) and `LocalizationFactory` hold no mutable
state; the locale is always passed as a parameter. See
[thread safety](../README.md#thread-safety-and-multi-user-use) for the whole library.

## Localized code lists

All nine enums in `io.github.nalukit.paniolo.model.common.value` obtain their display texts
through `LocalizationFactory` in `io.github.nalukit.paniolo.model.common.value.localization`.
English and German translations are included; `UnitCode` translates only the units common in
invoices into German and falls back to English for the rest.

```java
import io.github.nalukit.paniolo.model.common.value.Country;
import io.github.nalukit.paniolo.model.common.value.PaymentMeansCode;

import java.util.Locale;

String payment = PaymentMeansCode.CODE_58.getDescription(Locale.GERMAN); // SEPA-Überweisung
String country = Country.DE.getText(Locale.ENGLISH);                   // Germany
```

The enums support explicit locales for their display getters and `toString(Locale)`.
Methods without a locale preserve their original output: country texts are German and
other display texts are English. `Country.toString()` returns the country code.
Missing translations fall back to English independently of the JVM default locale.

To add a language, create `<EnumName>_<language>.properties` under
`src/main/resources/io/github/nalukit/paniolo/model/common/value/localization/`.
Use keys such as `CODE_58.description`, `DE.text`, or `CODE_95.name`.
The [localization documentation](../README.md#localized-enum-texts) describes the conventions.

## Build and tests

Run from the repository root using JDK 21 or newer and Maven 3.9:

```sh
mvn -pl paniolo-shared-model -am verify
```

Tests cover totals, rounding, model immutability, code lookup, localization, and fallback behavior.
The model covers the business terms of EN 16931 and most of the Factur-X profile EXTENDED; see
the [project scope](../README.md#scope) for limitations.
