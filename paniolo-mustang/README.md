# paniolo-mustang

Optional adapter for migrations from [Mustangproject](https://www.mustangproject.org):
`MustangInvoiceAdapter` maps a Mustang invoice (`org.mustangproject.Invoice`, or any other
implementation of `IExportableTransaction`) to the Paniolo `Invoice`. An existing Mustang
integration keeps building its Mustang objects and lets Paniolo write, validate, and embed the
invoice. The Paniolo core does not depend on Mustang; only this module does.

To compare both libraries, see the [feature matrix](https://www.nalukit.org/content/paniolo/library-comparison.html)
and the [measured performance](https://www.nalukit.org/content/paniolo/comparison.html) on the website.

## Dependency

```xml
<dependency>
  <groupId>io.github.nalukit</groupId>
  <artifactId>paniolo-mustang</artifactId>
  <version>3.0.1</version>
</dependency>
<dependency>
  <groupId>io.github.nalukit</groupId>
  <artifactId>paniolo</artifactId>            <!-- to write and validate the mapped invoice -->
  <version>3.0.1</version>
</dependency>
```

The Mustang library is a `provided` dependency: the application brings its own
`org.mustangproject:library`. The adapter is compiled and tested against **Mustang 2.27.0**, the
default test baseline. Newer Mustang versions are handled explicitly: see
[newer Mustang versions](#newer-mustang-versions) and the [test matrix](#test-matrix).

## Usage

```java
MustangInvoiceAdapter adapter = MustangInvoiceAdapter.builder()
                                                     .processControl(ProcessControl.xrechnung())   // default
                                                     .zone(ZoneId.of("Europe/Berlin"))              // default: JVM
                                                     .build();
MustangMapping mapping = adapter.map(mustangInvoice);
mapping.losses().forEach(loss -> log.warn("not carried over: {}", loss.getter()));   // the loss has the value

Paniolo paniolo = Paniolo.create();
byte[] xml = paniolo.toBytes(mapping.invoice(), InvoiceSyntax.UBL);
ValidationResult result = paniolo.validate(xml);

Invoice invoice = adapter.toInvoice(mustangInvoice);   // throws if any value would be lost
```

- **Target profile.** `processControl(...)` sets BT-24 of the mapped invoices, e.g.
  `ProcessControl.en16931()` or `ProcessControl.facturXExtended()`; the business process (BT-23)
  is Mustang's `getBusinessProcessId()`, otherwise the target profile's. Content of the Factur-X
  profile EXTENDED (fax numbers, invoicer, invoicee, ultimate ship-to party, ship-to party of a line, delivery note
  references, line hierarchy, several price allowances and charges with reasons, product
  characteristics and instances, sequence numbers of allowances, the conversion rate with its
  date, a second identifier of other parties than the seller) is carried over only for EXTENDED.
  The seller keeps an identifier next to its global identifier in every profile (BT-29 is
  repeatable).
- **Several identifiers.** Mustang versions after 2.27.0 keep every identifier of an imported party in
  `TradeParty.getIdentifiers`; `getID` and `getGlobalID` return only the last one without and with scheme. The
  adapter maps the list in its order:

  | Party                              | Identifiers mapped                                        |
  |------------------------------------|-----------------------------------------------------------|
  | seller; item seller (EXTENDED)     | all                                                       |
  | other parties in EXTENDED          | all with scheme, one without (that of `getID`)            |
  | buyer outside EXTENDED             | one: that of `getGlobalID`, otherwise that of `getID`     |
  | payee, ship-to party               | one in every profile, as for the buyer                    |
  | tax representative                 | none                                                      |

  Every other identifier is reported as loss. The setters of `getID` and `getGlobalID` do not change the list: if one
  of them states an identifier that is not in the list, the adapter uses the getters, as Mustang's export does, and
  reports the other entries of the list. An entry with the scheme `SEPA` is the creditor identifier (BT-90) and no
  identifier of the seller; it is reported unless `getCreditorReferenceID` states it. Without the list, or if it is
  empty, the adapter uses the two getters. Mustang 2.27.0 drops the other identifiers during its import, which the
  adapter cannot see; read the document with Paniolo instead, if this matters.
- **Dates.** Mustang works with `java.util.Date`; `zone(...)` is the time zone those dates refer
  to (Mustang itself uses the JVM default).
- **No silent losses.** Every value without counterpart in the target profile is a
  `MappingLoss` in `MustangMapping.losses()`: its getter, the reason, the `subject` it belongs to
  (e.g. `the contact Erika Muster of the buyer Kunde GmbH`, `the price allowance 2 of line 2`),
  and the original `value` (dates as `LocalDate` in the configured zone). Each value is reported
  on its own, so a migration can store the originals with their context.
  `toInvoice` refuses such invoices and lists the losses in the exception. Values that EN 16931
  cannot express separately are kept where possible: several price allowances are summed up into
  the price discount (BT-147), a price charge becomes part of the net price, logistics service
  charges become document charges. Each such change that loses information is reported.
- **Amounts as Mustang calculates them.** Percentage allowances and charges, price allowances, and
  net prices are calculated with Mustang's `LineCalculator` and `TransactionCalculator`, so Paniolo
  writes the same amounts as Mustang. Line net amounts and totals are calculated by the Paniolo
  model; a stated `getLineTotalAmount()` must agree.
- **Products without VAT rate as in Mustang's export.** Category Z, which Mustang gives a product
  without rate, gets the rate 0. In any other category, a GROUP or INFORMATION line has no VAT of its
  own, which only the target profile EXTENDED allows; an exemption reason of such a line is reported.
  Any other line without rate is rejected with an `IllegalArgumentException`.
- **Payment terms as in Mustang's export.** The first entry of `getExtendedPaymentTerms` is
  `getPaymentTerms`: its description and due date become BT-20 and BT-9 and win over
  `getPaymentTermDescription` and `getDueDate`, whose differing values are reported. The first
  entry is compared by its values (description, due date, cash discount), so implementations that
  return new objects on every call lose nothing. Every further entry becomes an EXTENDED
  `PaymentTerm` with description, due date, and cash discount (base date, days, the grand total
  as base amount, percentage); outside EXTENDED each further entry is reported as loss. The cash
  discount of the first entry counts from the issue date: a period from another base date is
  recounted to the same end and its base date reported. A further entry keeps its period without base
  date, too, which Mustang does not write. For every entry, weeks are converted to days; a period in
  another unit, e.g. a month, is reported and not converted. The `#SKONTO#` lines of the description become cash discounts and
  are paired one to one with the equal entries of `getCashDiscounts`, which Mustang's import fills
  from the same lines, so each cash discount is written once; a line that names a cash discount but
  is not readable as one stays in the text and is reported.
- **Several payment terms.** If the first term states no due date and the further ones without cash discount
  state exactly one, that term gives BT-20 and BT-9, and the first one becomes an additional payment term; so
  the due date does not depend on the order. Several different due dates are kept, none is chosen, and a
  differing `getDueDate` is reported.
- **End of a cash discount.** Mustang's CII import states the date until which a cash discount applies as due
  date of its payment term, without saying that it is a cash discount term. The adapter recognizes the date by
  `getDueDate` of the entries of `getCashDiscounts` and does not take it as BT-9; without another due date,
  `Invoice.dueDate` is null. A net term with the same date still gives BT-9, and so does a date that
  `IExportableTransaction.getDueDate` states, too. For the first term this applies only if the invoice looks
  imported: an `org.mustangproject.Invoice` whose terms have no discount terms, and whose
  `getPaymentTermDescription` is the first description of the terms. If the invoice has a due date, an additional
  payment term keeps the end of the cash discount. Otherwise only the period of the cash discount states it,
  because a reader would take the date of such a term as BT-9; an end that the period from the issue date does not
  reach is then reported as loss.
- **Base date of a cash discount.** For an invoice with a cash discount term, Mustang's CII import sets
  `getDueDate` to the base date of the cash discount
  ([issue 1410](https://github.com/ZUGFeRD/mustangproject/issues/1410)). The adapter does not report this
  value if the invoice is an `org.mustangproject.Invoice`, no payment term has discount terms, and the value is
  the last base date in `getCashDiscounts`; any other differing value is reported. A base date other than the
  issue date, and an amount of a cash discount other than the percentage of its base amount, are reported.
- **Cash discounts that Mustang's import drops.** Mustang's CII import (2.27.0) keeps the period of a cash
  discount only with the unit `DAY`. For another or no unit it counts the days up to the due date of the
  payment term; if the term has none, it drops the cash discount and keeps only the description. The adapter
  does not see such a cash discount and cannot report it. Read the document with Paniolo instead, if this
  matters.
- **Accounts next to a direct debit.** Mustang's import keeps the accounts of an invoice with a direct
  debit at the recipient (`TradeParty.getBankDetails`, not part of the export interfaces): the
  debited account (BT-91) as well as accounts of the payee (BG-17), without stating which is which.
  The adapter takes the debited account from the direct debit and reports every other account, with
  its name and BIC, as loss; it does not guess a BG-17 account. An account with the IBAN of the debited
  account is taken as its copy, as Mustang's CII import creates it, and is not reported. If the source
  stated the same IBAN as account of the payee as well, this second role is missing in the result
  without a loss, because Mustang does not state it.

  An application that knows the role states it: with `recipientAccountsAsPayee(true)`, every account at
  the recipient becomes an account of the payee (BG-17) next to the direct debit (BG-19), also one with
  the same IBAN.

  | Source of the Mustang invoice | Accounts at the recipient         | `recipientAccountsAsPayee` |
  |-------------------------------|-----------------------------------|----------------------------|
  | CII read by Mustang           | the debited account (BT-91) again | `false` (default)          |
  | UBL read by Mustang           | accounts of the payee (BG-17)     | `true`                     |
  | built by the application      | as the application put them there | by their role              |
  | unknown                       | either                            | `false` (default)          |

  Use two adapters if an application reads both syntaxes; with `true`, the account of the buyer in a CII
  invoice would become an account of the payee. XRechnung does not allow BG-17 next to a direct debit
  (`BR-DE-25-b`): the accounts are mapped anyway, and the validation reports it.

  An invoice has one payment means code (BT-81) and text (BT-82), those of the direct debit. If an account at
  the recipient has a different code or text, e.g. `42` next to `59`, the account is mapped as described, and
  the code or text is reported as loss, so `toInvoice` refuses the invoice. The values that Mustang gives
  every new `BankDetails` (`58`, `SEPA credit transfer`) are not reported, because Mustang 2.27.0 leaves them
  after reading UBL, whatever the invoice states. An invoice that really states exactly these values cannot
  be distinguished from that.

  Accounts at the seller (`getTradeSettlement`) have a known role: they are accounts of the payee. If one of
  them has the payment means code of the direct debit, e.g. `59`, or none, they become BG-17 next to the direct
  debit, whatever the option says and also with the IBAN of the debited account. A different code or text is
  reported as loss; the text that Mustang gives every new `BankDetails` is not. If all of them state another
  code, the invoice has two payment means: the credit transfer is mapped and the direct debit is reported as
  loss. This includes the code `58` of a new `BankDetails`, which Mustang exports for an account at the seller;
  set the code of the direct debit if the account belongs to it.

  The debited account is taken from Mustang as it is. If an invoice names both accounts with different
  numbers, Mustang 2.27.0 can state the account of the payee as the debited account, which the adapter
  cannot detect, whatever the option says: read such an invoice with Paniolo instead. The same applies to a
  direct debit that names only the account of the payee: Mustang 2.27.0 states it as the debited account.
- **Delivery.** An invoice with neither a delivery date nor a ship-to party is mapped without delivery
  information (BG-13). A ship-to party without address, as Mustang's UBL import creates it if the invoice
  states only the delivery date, the name, or the location identifier, is mapped with the values it has. An
  address without country (BT-80) is not mapped; its values are reported as loss.
- **Delivery of a line.** Mustang versions after 2.27.0 state the ship-to party of a line in
  `IZUGFeRDExportableItem.getLineShipTo`. For EXTENDED and EXTENDED-CTC-FR it becomes `LineExtension.shipTo`, otherwise
  it is reported as loss. A name or an identifier is enough; nothing is taken from the ship-to party of the invoice or
  of another line. The values of an address without country, and of a party with neither name nor identifier, are
  reported as loss. The same applies to the invoicer, the invoicee, and the ultimate ship-to party of the invoice,
  and to the item seller of a line.
- **References to other documents.** Of the purchase order, sales order, contract, despatch advice, receiving advice,
  and tender or lot (BT-12 to BT-17) the model keeps the ID, of the invoiced object (BT-18) the ID and its scheme. Every
  other value of the document is reported as loss in every profile: date, line ID, type code, name, reference type code,
  URI, and attachment. The type codes 50 (BT-17) and 130 (BT-18), which Mustang always sets, follow from the business term
  and are not reported. A blank ID counts as absent. An ID of the deprecated `getDespatchAdviceReferencedDocumentID`
  is used if the document states none; another one is reported.
- **Receiving advice reference.** Mustang versions after 2.27.0 state it in
  `IExportableTransaction.getReceivingAdviceReferencedDocument`. Its ID becomes `References.receivingAdviceReference`
  (BT-15), separate from the despatch advice reference (BT-16) and from the references of the lines. The model keeps the
  ID only: the date, also in EXTENDED, and every other value of the document are reported as loss. A document without
  values, or with a blank ID, gives no reference. MINIMUM, BASIC WL, and BASIC have no BT-15; the writer refuses an
  invoice that states it.
- **Seller, buyer, and tax representative need a country.** EN 16931 requires it (BT-40, BT-55, BT-69). An invoice without
  it is rejected with an `IllegalArgumentException` that names the party.
- **Field reference.** `MustangInvoiceAdapter.FIELDS` lists every getter of Mustang's export
  interfaces with its EN 16931 business term, Paniolo field, and status: `MAPPED`, `EXTENDED`
  (EXTENDED only), `DECISION` (changed representation), or `LOST`.

## Newer Mustang versions

Mustang adds getters to its export interfaces from time to time. The adapter is built for 2.27.0
and handles newer versions explicitly:

- Getters that it maps and that Mustang 2.26.0 does not have are read by reflection: `getAccountingReference` (BT-19
  buyer accounting reference), `getTaxPointDate` (BT-7 VAT point date; reported as loss if BT-8 is
  set as well), and `IZUGFeRDExportableProduct.getIndustryAssignedID` (EXTENDED industry item
  identifier), and `IZUGFeRDTradeSettlementPayment.getProprietaryID` (proprietary account number). With 2.26.0 these getters do not exist and nothing changes.
- `TradeParty.getIdentifiers`, which 2.27.0 does not have, is read by reflection, too. It belongs to the class and not to
  an export interface, so the check for unknown getters below does not cover it.
- `IZUGFeRDExportableItem.getLineShipTo` (ship-to party of a line, EXTENDED), which 2.27.0 does not have, is read by
  reflection as well.
- `IExportableTransaction.getReceivingAdviceReferencedDocument` (BT-15 receiving advice reference), which 2.27.0 does not
  have, is read by reflection as well.
- A getter that is read by reflection and fails, or returns another type than expected, is reported as `MappingLoss`
  with its exception or value. Only a getter that does not exist, or that returns no value, counts as absent.
- A credit transfer account is either an IBAN or a proprietary account number. A source with only
  a proprietary number becomes `CreditTransfer.proprietary(...)` (CII `ram:ProprietaryID`). If the
  source has both, the IBAN is used and the proprietary number is reported as `MappingLoss` with
  its original value.
- Every other getter of the export interfaces at runtime that the adapter does not know is checked
  as well: if it carries a value, the mapping reports it as `MappingLoss` ("the adapter, built for
  Mustang 2.27.0, does not know this getter ...") and `toInvoice` refuses the invoice. A newer
  Mustang version can therefore not lose a value silently.

## Not mapped

- EN 16931 terms without Mustang counterpart are not invented.
- The percentage of a price allowance or charge is reported as loss also in EXTENDED, whose gross
  price adjustments carry the amount only; a single allowance without reason is the plain price
  discount (BT-147), as when reading.
- Settlements other than credit transfers and direct debits are reported as loss; EN 16931 has
  one payment means per invoice, so a second one, also a second direct debit, is reported as well.
  Accounts of the payee [next to a direct debit](#usage) are no second one if they have its code.
  Several credit transfers keep their accounts; code and text are those of the first one, and a different
  code or text of a further one is reported. The text that Mustang gives every new `BankDetails`
  (`SEPA credit transfer`) is not reported for a further one. An account with neither an IBAN nor a
  proprietary account number is not mapped; its name and BIC are reported as loss.
- Mustang's XML fragments (`getSettlementXML`, `getPaymentXML`, `getAsCII`) are not used.

## Tests

`MustangInvoiceAdapterTest` builds invoices with the real Mustang classes and
- validates the mapped invoice as XRechnung UBL and CII and, for the EXTENDED target, as Factur-X
  EXTENDED;
- compares line net amounts, net prices, and totals with Mustang's own XRechnung export
  (`ZUGFeRD2PullProvider`) read by Paniolo;
- checks that lost values are reported and refused by `toInvoice`, that EXTENDED content is kept
  for the EXTENDED target, and that `FIELDS` documents every getter of the export interfaces.

`MissingVatRateTest` checks lines without VAT rate against Mustang's own EXTENDED export,
`PaymentTermsTest` checks the payment terms against Mustang's own EXTENDED export,
`DirectDebitTest` checks direct debits, also those read by Mustang's own CII and UBL import, and the
accounts next to them in both roles, `MissingDeliveryTest` checks invoices without delivery date,
ship-to party, or address of it, also read by Mustang's own UBL import,
`LineShipToTest` checks the ship-to party of the lines with an item that has the getter of newer Mustang versions, and
with Mustang's own CII import if the Mustang version has it (skipped with 2.27.0),
`HeaderReferencesTest` checks the references of the invoice to other documents, also those read by Mustang's own CII and
UBL import,
`ReceivingAdviceTest` checks the receiving advice reference with an invoice that has the getter of newer Mustang versions,
and with Mustang's own CII and UBL import if the Mustang version has it (skipped with 2.27.0),
`PartyIdentifiersTest` checks several identifiers of each party with a class that has the list of newer Mustang
versions, and with Mustang's own CII and UBL import if the Mustang version has it (skipped with 2.27.0),
`NewerMustangVersionTest` reproduces newer Mustang versions with sub-interfaces (mapped newer
getters, an unknown getter with value is reported), and `MustangLatestTest` checks the newer data
on the real classes of a newer Mustang version against Mustang's own export (skipped with 2.26.0).

### Test matrix

The tests run against Mustang 2.27.0 by default. To check another Mustang version, for example
before an application upgrades Mustang, run them against it:

```sh
mvn install -DskipTests                                    # the Paniolo modules
scripts/mustang-matrix.sh 2.28.0                           # 2.27.0 and a version from Maven Central
scripts/mustang-matrix.sh --mustang-checkout ../mustangproject   # 2.27.0 and a local checkout
mvn test -pl paniolo-mustang -Dmustang.version=2.26.0      # one version only
```

With 2.26.0, six tests fail as expected, none of them because of the adapter: the two getter-list tests
of `NewerMustangVersionTest`, because 2.26.0 lacks four getters, and four cases of
`MissingVatRateTest.mapsStructuralLinesAsMustangExportsThem`, because Mustang 2.26.0's own export, with
which they compare, ends with a `NullPointerException` for a line without VAT rate.

`--mustang-checkout` builds the library of the checkout in a temporary copy and installs it into
the local Maven repository under its version (e.g. `HEAD-SNAPSHOT`); the checkout is not changed.
With a newer version, `NewerMustangVersionTest.knowsTheGettersOfTheMustangVersionAtRuntime` fails
if a getter known from 2.27.0 is gone or a new getter is neither mapped
(`MustangGetters.NEWER_GETTERS`) nor reviewed (`REVIEWED_UNMAPPED`). Such a getter would not lose
data silently, because the adapter reports set values of unknown getters, but it needs a decision.

Checked so far: 2.26.0, 2.27.0 and the Mustang `HEAD-SNAPSHOT` of 30 October 2026 (commit `ec9945ca`).
