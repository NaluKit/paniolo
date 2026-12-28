/*
 * Copyright © 2026 Frank Hossfeld
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 *
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.nalukit.paniolo.xml.cii;

import io.github.nalukit.paniolo.model.Invoice;
import io.github.nalukit.paniolo.model.common.AdditionalSupportingDocument;
import io.github.nalukit.paniolo.model.common.Address;
import io.github.nalukit.paniolo.model.common.Attachment;
import io.github.nalukit.paniolo.model.common.CashDiscount;
import io.github.nalukit.paniolo.model.common.Contact;
import io.github.nalukit.paniolo.model.common.DeliveryInformation;
import io.github.nalukit.paniolo.model.common.DirectDebit;
import io.github.nalukit.paniolo.model.common.DocumentAdjustment;
import io.github.nalukit.paniolo.model.common.DocumentTotals;
import io.github.nalukit.paniolo.model.common.ElectronicAddress;
import io.github.nalukit.paniolo.model.common.InvoiceLine;
import io.github.nalukit.paniolo.model.common.InvoiceNote;
import io.github.nalukit.paniolo.model.common.ItemClassification;
import io.github.nalukit.paniolo.model.common.LineAdjustment;
import io.github.nalukit.paniolo.model.common.Party;
import io.github.nalukit.paniolo.model.common.PartyIdentifier;
import io.github.nalukit.paniolo.model.common.Payee;
import io.github.nalukit.paniolo.model.common.PaymentCardInformation;
import io.github.nalukit.paniolo.model.common.PaymentInstruction;
import io.github.nalukit.paniolo.model.common.PrecedingInvoiceReference;
import io.github.nalukit.paniolo.model.common.ProcessControl;
import io.github.nalukit.paniolo.model.common.References;
import io.github.nalukit.paniolo.model.common.SellerTaxRepresentativeParty;
import io.github.nalukit.paniolo.model.common.TaxCategory;
import io.github.nalukit.paniolo.model.common.value.Country;
import io.github.nalukit.paniolo.model.common.value.CurrencyCode;
import io.github.nalukit.paniolo.model.common.value.DateTimeQualifier;
import io.github.nalukit.paniolo.model.common.value.DutyTaxFeeCategory;
import io.github.nalukit.paniolo.model.common.value.InvoiceTypeCode;
import io.github.nalukit.paniolo.model.common.value.UnitCode;
import io.github.nalukit.paniolo.model.extended.AccountingAccount;
import io.github.nalukit.paniolo.model.extended.AdjustmentExtension;
import io.github.nalukit.paniolo.model.extended.AdvancePayment;
import io.github.nalukit.paniolo.model.extended.DocumentReference;
import io.github.nalukit.paniolo.model.extended.ExtendedContact;
import io.github.nalukit.paniolo.model.extended.ExtendedInformation;
import io.github.nalukit.paniolo.model.extended.FinancialAdjustment;
import io.github.nalukit.paniolo.model.extended.GrossPriceAdjustment;
import io.github.nalukit.paniolo.model.extended.IncludedProduct;
import io.github.nalukit.paniolo.model.extended.LineExtension;
import io.github.nalukit.paniolo.model.extended.PriceType;
import io.github.nalukit.paniolo.model.extended.PriceVariant;
import io.github.nalukit.paniolo.model.extended.LineSubtype;
import io.github.nalukit.paniolo.model.extended.LogisticsServiceCharge;
import io.github.nalukit.paniolo.model.extended.ObjectIdentifier;
import io.github.nalukit.paniolo.model.extended.OtherTax;
import io.github.nalukit.paniolo.model.extended.PartyExtension;
import io.github.nalukit.paniolo.model.extended.PaymentTerm;
import io.github.nalukit.paniolo.model.extended.PaymentTermsAdjustment;
import io.github.nalukit.paniolo.model.extended.ProductCharacteristic;
import io.github.nalukit.paniolo.model.extended.ProductInstance;
import io.github.nalukit.paniolo.model.extended.TaxExchangeRate;
import io.github.nalukit.paniolo.model.extended.TypedDocumentReference;
import io.github.nalukit.paniolo.xml.InvoiceXmlReader;
import io.github.nalukit.paniolo.xml.ReadMode;
import io.github.nalukit.paniolo.xml.ReadWarning;
import io.github.nalukit.paniolo.xml.ReadResult;
import io.github.nalukit.paniolo.xml.StatedAmounts;
import io.github.nalukit.paniolo.xml.util.InvoiceConsistency;
import io.github.nalukit.paniolo.xml.util.ReadContext;
import io.github.nalukit.paniolo.xml.util.StatedVatAmounts;
import io.github.nalukit.paniolo.xml.util.XmlElement;
import org.w3c.dom.Document;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Reads UN/CEFACT CII invoices into the syntax-independent invoice model, including the supported
 * Factur-X profiles and EXTENDED fields. ZUGFeRD 1.0 has a different structure and is handled by
 * {@link ZugferdV1InvoiceReader}.
 *
 * <p>The inherited convenience methods use strict reading by default. Explicit lenient reading
 * returns the accepted amount deviations with the model; it does not preserve the original XML.
 * Reading performs model and amount checks, not XSD or Schematron validation. Stateless and
 * thread-safe; input DOM documents must not be modified concurrently.
 *
 * @see io.github.nalukit.paniolo.xml.InvoiceXmlReader
 * @see io.github.nalukit.paniolo.xml.ReadMode
 */
public final class CiiInvoiceReader
    implements InvoiceXmlReader {
  private static final String              RSM        = "urn:un:unece:uncefact:data:standard:CrossIndustryInvoice:100";
  private static final Map<String, String> NAMESPACES = Map.of("rsm",
                                                               RSM,
                                                               "ram",
                                                               "urn:un:unece:uncefact:data:standard:ReusableAggregateBusinessInformationEntity:100",
                                                               "qdt",
                                                               "urn:un:unece:uncefact:data:standard:QualifiedDataType:100",
                                                               "udt",
                                                               "urn:un:unece:uncefact:data:standard:UnqualifiedDataType:100");

  /**
   * Creates a reader; it has no state.
   */
  public CiiInvoiceReader() {
  }

  /**
   * BT-7 and BT-8 are repeated on every VAT breakdown; the first occurrence is used.
   */
  private static void taxPoint(Invoice.Builder builder,
                               List<XmlElement> taxes) {
    for (var tax : taxes) {
      var    date = tax.basicDate("ram:TaxPointDate/udt:DateString");
      String code = tax.text("ram:DueDateTypeCode");
      if (date != null || code != null) {
        builder.taxPointDate(date)
               .taxPointDateCode(taxPointDateCode(code));
        return;
      }
    }
  }

  /**
   * CII expresses BT-8 with UNTDID 2475 instead of UNTDID 2005.
   */
  private static DateTimeQualifier taxPointDateCode(String code) {
    if (code == null) {
      return null;
    }
    return switch (code) {
      case "5" -> DateTimeQualifier.CODE_3;
      case "29" -> DateTimeQualifier.CODE_35;
      case "72" -> DateTimeQualifier.CODE_432;
      default -> throw new IllegalArgumentException("Unsupported VAT due date type code: " + code);
    };
  }

  private static PaymentInstruction paymentInstruction(List<XmlElement> means,
                                                       XmlElement settlement,
                                                       String mandate,
                                                       ReadContext context) {
    var first = means.get(0);
    var builder = PaymentInstruction.create()
                                    .meansCode(context.paymentMeansCode(first.text("ram:TypeCode"),
                                                                        false,
                                                                        first))
                                    .meansText(first.text("ram:Information"))
                                    .remittanceInformation(settlement.text("ram:PaymentReference"));
    for (int index = 0; index < means.size(); index++) {
      var mean    = means.get(index);
      var account = mean.find("ram:PayeePartyCreditorFinancialAccount");
      // Further blocks add credit transfer accounts (BG-17) of the same payment means only.
      if (index > 0 && (!java.util.Objects.equals(mean.text("ram:TypeCode"),
                                                  first.text("ram:TypeCode")) || mean.text("ram:Information") != null && !mean.text("ram:Information")
                                                                                                                               .equals(first.text("ram:Information")) || mean.find("ram:ApplicableTradeSettlementFinancialCard") != null ||
                        mean.find("ram:PayerPartyDebtorFinancialAccount") != null)) {
        context.otherPaymentMeans("Payment means " + (index + 1) + " (code " + mean.text("ram:TypeCode") + ", text " + mean.text("ram:Information") + ", account " + (account == null ?
                                                                                                                                                       null :
                                                                                                                                                       Objects.requireNonNullElse(account.text("ram:IBANID"),
                                                                                                                                                                                  account.text("ram:ProprietaryID"))) + ", BIC " +
                                  mean.text("ram:PayeeSpecifiedCreditorFinancialInstitution/ram:BICID") + ", card " + mean.text("ram:ApplicableTradeSettlementFinancialCard/ram:ID") + ", debited account " +
                                  mean.text("ram:PayerPartyDebtorFinancialAccount/ram:IBANID") + ") differs from payment means 1 (code " + first.text("ram:TypeCode") + ")");
        continue;
      }
      if (account != null) {
        builder.addCreditTransfer(context.creditTransfer(account,
                                                         mean.text("ram:PayeeSpecifiedCreditorFinancialInstitution/ram:BICID")));
      }
    }
    var card = first.find("ram:ApplicableTradeSettlementFinancialCard");
    if (card != null) {
      builder.paymentCard(new PaymentCardInformation(card.text("ram:ID"),
                                                     card.text("ram:CardholderName")));
    }
    String debited = first.text("ram:PayerPartyDebtorFinancialAccount/ram:IBANID");
    if (mandate != null || debited != null) {
      builder.directDebit(new DirectDebit(mandate,
                                          settlement.text("ram:CreditorReferenceID"),
                                          debited));
    }
    return builder.build();
  }

  /**
   * The invoiced object references (type code 130, BT-128) of a line in document order.
   */
  private static List<XmlElement> objectReferences(XmlElement lineSettlement) {
    return lineSettlement.children("ram:AdditionalReferencedDocument")
                         .stream()
                         .filter(referenced -> "130".equals(referenced.text("ram:TypeCode")))
                         .toList();
  }

  /**
   * The accounting accounts after the first one, which carries the buyer accounting reference
   * (BT-19 / BT-133); the profile EXTENDED repeats them.
   */
  private static List<AccountingAccount> furtherAccounts(XmlElement settlement) {
    var accounts = settlement.children("ram:ReceivableSpecifiedTradeAccountingAccount");
    return accounts.stream()
                   .skip(1)
                   .filter(account -> account.text("ram:ID") != null)
                   .map(account -> new AccountingAccount(account.text("ram:ID"),
                                                         account.text("ram:TypeCode")))
                   .toList();
  }

  private static DeliveryInformation delivery(XmlElement delivery,
                                              ReadContext context) {
    var shipTo = delivery.find("ram:ShipToTradeParty");
    var date   = delivery.basicDate("ram:ActualDeliverySupplyChainEvent/ram:OccurrenceDateTime/udt:DateTimeString");
    if (shipTo == null && date == null) {
      return null;
    }
    var address = shipTo == null ?
                  null :
                  shipTo.find("ram:PostalTradeAddress");
    // BT-71 is one location identifier: ram:ID, or ram:GlobalID with its scheme (BT-71-1).
    var    local    = shipTo == null ?
                      null :
                      shipTo.findWithText("ram:ID");
    var    global   = shipTo == null ?
                      null :
                      shipTo.findWithText("ram:GlobalID");
    var    location = local != null ?
                      local :
                      global;
    if (local != null && global != null) {
      context.lost(ReadWarning.IDENTIFIER,
                   "Deliver-to location (BT-71) has the identifier " + local.text() + "; the global identifier " + global.text() + " (scheme " + global.attribute("schemeID") + ") is not kept");
    }
    var name = shipTo == null ?
               null :
               shipTo.text("ram:Name");
    var deliverTo = address == null ?
                    null :
                    address(address);
    // An empty optional block, e.g. a ship-to party with empty ID and name, states no delivery.
    if (name == null && location == null && date == null && deliverTo == null) {
      return null;
    }
    return new DeliveryInformation(name,
                                   location == null ?
                                   null :
                                   location.text(),
                                   date,
                                   deliverTo,
                                   location == null ?
                                   null :
                                   location.attribute("schemeID"));
  }

  static Party party(XmlElement party) {
    return party(party,
                 false,
                 null);
  }

  /**
   * Reads a party and reports a value the model does not keep to the given read.
   *
   * @param party   the party element, or null
   * @param context the state of the read that receives the warnings
   * @return the party, or null
   */
  static Party party(XmlElement party,
                     ReadContext context) {
    return party(party,
                 false,
                 context);
  }

  /**
   * Reads a party. For Order-X ({@code orderX}) a global identifier next to {@code ram:ID} is kept in
   * the party extension.
   */
  static Party party(XmlElement party,
                     boolean orderX) {
    return party(party,
                 orderX,
                 null);
  }

  /**
   * Reads a party. The model keeps one VAT identifier and one tax number per party; a further
   * different value is reported to {@code context}, if given, and the last stated value is kept.
   */
  static Party party(XmlElement party,
                     boolean orderX,
                     ReadContext context) {
    if (party == null) {
      return null;
    }
    String vatId = null;
    String taxId = null;
    for (var registration : party.children("ram:SpecifiedTaxRegistration")) {
      var id = registration.find("ram:ID");
      if (id != null && "VA".equals(id.attribute("schemeID"))) {
        reportReplaced(context,
                       party,
                       id,
                       vatId,
                       "VAT identifier");
        vatId = id.text() == null ? vatId : id.text();
      } else if (id != null && "FC".equals(id.attribute("schemeID"))) {
        reportReplaced(context,
                       party,
                       id,
                       taxId,
                       "tax number");
        taxId = id.text() == null ? taxId : id.text();
      }
    }
    var uri     = party.findWithText("ram:URIUniversalCommunication/ram:URIID");
    var contact = party.find("ram:DefinedTradeContact");
    // A contact with department, type, or fax is an EXTENDED contact.
    ExtendedContact extendedContact = null;
    if (contact != null && (contact.find("ram:DepartmentName") != null || contact.find("ram:TypeCode") != null || contact.find("ram:FaxUniversalCommunication") != null)) {
      extendedContact = new ExtendedContact(contact.text("ram:PersonName"),
                                            contact.text("ram:DepartmentName"),
                                            contact.text("ram:TypeCode"),
                                            contact.text("ram:TelephoneUniversalCommunication/ram:CompleteNumber"),
                                            contact.text("ram:FaxUniversalCommunication/ram:CompleteNumber"),
                                            contact.text("ram:EmailURIUniversalCommunication/ram:URIID"));
      contact         = null;
    }
    // Empty identifier elements count as absent.
    var localId  = party.findWithText("ram:ID");
    var globalId = party.findWithText("ram:GlobalID");
    var legalId  = party.findWithText("ram:SpecifiedLegalOrganization/ram:ID");
    var builder = Party.create()
                       .name(party.text("ram:Name"))
                       .additionalLegalInformation(party.text("ram:Description"))
                       .tradingName(party.text("ram:SpecifiedLegalOrganization/ram:TradingBusinessName"))
                       .address(address(party.find("ram:PostalTradeAddress")))
                       .vatId(vatId)
                       .taxId(taxId)
                       .electronicAddress(uri == null ?
                                          null :
                                          new ElectronicAddress(uri.text(),
                                                                uri.attribute("schemeID")))
                       .contact(contact == null ?
                                null :
                                new Contact(contact.text("ram:PersonName"),
                                            contact.text("ram:TelephoneUniversalCommunication/ram:CompleteNumber"),
                                            contact.text("ram:EmailURIUniversalCommunication/ram:URIID")))
                       .extended(new PartyExtension(party.text("ram:RoleCode"),
                                                    address(party.find("ram:SpecifiedLegalOrganization/ram:PostalTradeAddress")),
                                                    extendedContact,
                                                    // A global identifier next to ram:ID.
                                                    !orderX || localId == null || globalId == null ?
                                                    null :
                                                    globalId.text(),
                                                    !orderX || localId == null || globalId == null ?
                                                    null :
                                                    globalId.attribute("schemeID")))
                       .legalRegistrationId(legalId == null ?
                                            null :
                                            legalId.text(),
                                            legalId == null ?
                                            null :
                                            legalId.attribute("schemeID"));
    // EN 16931 writes an identifier with scheme as ram:GlobalID; the XRechnung extension (BR-DEX-05)
    // and the CII schema also allow a scheme on ram:ID, which must not get lost.
    if (localId != null) {
      builder.identifier(localId.text(),
                         localId.attribute("schemeID"));
    } else if (globalId != null) {
      builder.identifier(globalId.text(),
                         globalId.attribute("schemeID"));
    }
    if (!orderX) {
      // Further identifiers, e.g. a second seller identifier (BT-29 is repeatable) or a global
      // identifier next to the local one; Order-X keeps the latter in its EXTENDED information.
      var further = new ArrayList<PartyIdentifier>();
      for (var id : party.children("ram:ID")) {
        if (id.text() != null) {
          further.add(new PartyIdentifier(id.text(),
                                          id.attribute("schemeID")));
        }
      }
      for (var id : party.children("ram:GlobalID")) {
        if (id.text() != null) {
          further.add(new PartyIdentifier(id.text(),
                                          id.attribute("schemeID")));
        }
      }
      further.subList(0,
                      Math.min(1,
                               further.size()))
             .clear();
      further.forEach(builder::addAdditionalIdentifier);
    }
    return builder.build();
  }

  private static void reportReplaced(ReadContext context,
                                     XmlElement party,
                                     XmlElement id,
                                     String earlier,
                                     String what) {
    // The same value stated twice loses nothing; empty values count as absent.
    if (context == null || earlier == null || id.text() == null || earlier.equals(id.text())) {
      return;
    }
    context.lost(ReadWarning.IDENTIFIER,
                 "Party at " + party.location() + " states several " + what + "s (schemeID " + id.attribute("schemeID") + "); the model keeps one, " + earlier + " is not kept, " + id.text() + " is kept");
  }

  static Address address(XmlElement address) {
    if (address == null) {
      return null;
    }
    return new Address(address.text("ram:LineOne"),
                       address.text("ram:LineTwo"),
                       address.text("ram:LineThree"),
                       address.text("ram:CityName"),
                       address.text("ram:PostcodeCode"),
                       address.text("ram:CountrySubDivisionName"),
                       XmlElement.code(address.text("ram:CountryID"),
                                       Country::of,
                                       "country"));
  }

  /**
   * Returns the VAT blocks of a list of tax blocks and reports every block of another tax type
   * without reading it. A block without
   * tax type code counts as VAT, as older documents leave it out.
   *
   * @param taxes    the tax blocks in document order
   * @param lineId   the line the blocks belong to, or null for the document level
   * @param location the location for messages, e.g. {@code line 2} or {@code header}
   * @param context  the state of the read
   * @return the VAT blocks in document order
   */
  static List<XmlElement> vatTaxes(List<XmlElement> taxes,
                                   String lineId,
                                   String location,
                                   ReadContext context) {
    return vatTaxes(taxes,
                    lineId,
                    location,
                    context,
                    null);
  }

  /**
   * Like {@link #vatTaxes(List, String, String, ReadContext)}, but a tax of a type the model keeps
   * next to VAT (see {@link OtherTax#SUPPORTED}) with a category and an amount is added to
   * {@code otherTaxes} instead of being reported. It is never read as VAT.
   *
   * @param taxes      the tax blocks in document order
   * @param lineId     the line the blocks belong to, or null for the document level
   * @param location   the location for messages, e.g. {@code line 2} or {@code header}
   * @param context    the state of the read
   * @param otherTaxes receives the taxes of the supported other types, or null to report them
   * @return the VAT blocks in document order
   */
  static List<XmlElement> vatTaxes(List<XmlElement> taxes,
                                   String lineId,
                                   String location,
                                   ReadContext context,
                                   List<OtherTax> otherTaxes) {
    var vat = new ArrayList<XmlElement>();
    for (int index = 0; index < taxes.size(); index++) {
      var    tax  = taxes.get(index);
      String type = tax.text("ram:TypeCode");
      if (type == null || "VAT".equals(type.strip())) {
        vat.add(tax);
        continue;
      }
      String     category = tax.text("ram:CategoryCode");
      BigDecimal rate = Objects.requireNonNullElse(tax.decimal("ram:RateApplicablePercent"),
                                                   tax.decimal("ram:ApplicablePercent"));
      BigDecimal basis  = tax.decimal("ram:BasisAmount");
      BigDecimal amount = tax.decimal("ram:CalculatedAmount");
      if (otherTaxes != null && OtherTax.SUPPORTED.contains(type.strip()) && category != null && !category.isBlank() && amount != null) {
        otherTaxes.add(new OtherTax(type.strip(),
                                    category.strip(),
                                    rate,
                                    basis,
                                    amount));
      } else {
        context.otherTax(type.strip(),
                         lineId,
                         location + " tax " + (index + 1),
                         category,
                         rate,
                         basis,
                         amount);
      }
    }
    return vat;
  }

  private static TaxCategory tax(XmlElement tax,
                                 ReadContext context,
                                 String lineId) {
    if (tax == null) {
      return null;
    }
    var code = XmlElement.code(tax.text("ram:CategoryCode"),
                               DutyTaxFeeCategory::of,
                               "VAT category");
    return context.taxCategory(code,
                               tax.decimal("ram:RateApplicablePercent"),
                               tax.text("ram:ExemptionReason"),
                               tax.text("ram:ExemptionReasonCode"),
                               lineId,
                               tax);
  }

  /**
   * Reads the totals and the VAT breakdown of a document without lines.
   */
  private static DocumentTotals statedTotals(List<XmlElement> taxes,
                                             XmlElement summation,
                                             BigDecimal statedTax,
                                             ReadContext context) {
    var totals = DocumentTotals.create()
                               .lineTotal(summation.decimal("ram:LineTotalAmount"))
                               .taxBasisTotal(summation.decimal("ram:TaxBasisTotalAmount"))
                               .taxTotal(statedTax == null ?
                                         BigDecimal.ZERO :
                                         statedTax);
    for (var tax : taxes) {
      totals.addVatBreakdown(tax(tax,
                                 context,
                                 null),
                             tax.decimal("ram:BasisAmount"),
                             tax.decimal("ram:CalculatedAmount"));
    }
    return totals.build();
  }

  /**
   * Reads the header information of the profile EXTENDED except the payment terms.
   */
  private static void extended(ExtendedInformation.Builder extended,
                               XmlElement context,
                               XmlElement header,
                               XmlElement agreement,
                               XmlElement delivery,
                               XmlElement settlement,
                               Map<String, TaxCategory> categories,
                               ReadContext exemptions,
                               ReadContext readContext) {
    extended.testIndicator(context.booleanOrNull("ram:TestIndicator/udt:Indicator"))
            .documentName(header.text("ram:Name"))
            .copyIndicator(header.booleanOrNull("ram:CopyIndicator/udt:Indicator"))
            .languageId(header.text("ram:LanguageID"))
            .effectiveDate(header.basicDate("ram:EffectiveSpecifiedPeriod/ram:CompleteDateTime/udt:DateTimeString"))
            .deliveryTermsLocationName(agreement.text("ram:ApplicableTradeDeliveryTerms/ram:RelevantTradeLocation/ram:Name"))
            .deliveryTermsLocationCountry(XmlElement.code(agreement.text("ram:ApplicableTradeDeliveryTerms/ram:RelevantTradeLocation/ram:CountryID"),
                                                          Country::of,
                                                          "country"))
            .invoiceIssuerReference(settlement.text("ram:InvoiceIssuerReference"))
            .billingPeriodDescription(settlement.text("ram:BillingSpecifiedPeriod/ram:Description"))
            .buyerAccountingTypeCode(settlement.text("ram:ReceivableSpecifiedTradeAccountingAccount/ram:TypeCode"))
            .payerAccountName(settlement.text("ram:SpecifiedTradeSettlementPaymentMeans/ram:PayerPartyDebtorFinancialAccount/ram:AccountName"))
            .payerBic(settlement.text("ram:SpecifiedTradeSettlementPaymentMeans/ram:PayerSpecifiedDebtorFinancialInstitution/ram:BICID"));
    furtherAccounts(settlement).forEach(extended::addAdditionalAccountingAccount);
    var exchange = settlement.find("ram:TaxApplicableTradeCurrencyExchange");
    if (exchange != null) {
      extended.taxExchangeRate(new TaxExchangeRate(exchange.decimal("ram:ConversionRate"),
                                                   exchange.basicDate("ram:ConversionRateDateTime/udt:DateTimeString")));
    }
    for (var adjustment : settlement.children("ram:SpecifiedFinancialAdjustment")) {
      extended.addFinancialAdjustment(new FinancialAdjustment(adjustment.text("ram:Reason"),
                                                              adjustment.decimal("ram:ActualAmount")));
    }
    if (delivery != null) {
      extended.transportModeCode(delivery.text("ram:RelatedSupplyChainConsignment/ram:SpecifiedLogisticsTransportMovement/ram:ModeCode"));
    }
    extended.salesAgent(party(agreement.find("ram:SalesAgentTradeParty"),
                  readContext))
            .buyerTaxRepresentative(party(agreement.find("ram:BuyerTaxRepresentativeTradeParty"),
                  readContext))
            .productEndUser(party(agreement.find("ram:ProductEndUserTradeParty"),
                  readContext))
            .buyerAgent(party(agreement.find("ram:BuyerAgentTradeParty"),
                  readContext))
            .deliveryTermsCode(agreement.text("ram:ApplicableTradeDeliveryTerms/ram:DeliveryTypeCode"))
            .quotationReference(documentReference(agreement.find("ram:QuotationReferencedDocument")))
            .invoicer(party(settlement.find("ram:InvoicerTradeParty"),
                  readContext))
            .invoicee(party(settlement.find("ram:InvoiceeTradeParty"),
                  readContext))
            .payer(party(settlement.find("ram:PayerTradeParty"),
                  readContext));
    for (var order : agreement.children("ram:UltimateCustomerOrderReferencedDocument")) {
      extended.addUltimateCustomerOrderReference(documentReference(order));
    }
    if (delivery != null) {
      extended.ultimateShipTo(party(delivery.find("ram:UltimateShipToTradeParty"),
                  readContext))
              .shipFrom(party(delivery.find("ram:ShipFromTradeParty"),
                  readContext))
              .deliveryNoteReference(documentReference(delivery.find("ram:DeliveryNoteReferencedDocument")));
    }
    var services = settlement.children("ram:SpecifiedLogisticsServiceCharge");
    for (int index = 0; index < services.size(); index++) {
      var service = services.get(index);
      extended.addLogisticsServiceCharge(new LogisticsServiceCharge(service.text("ram:Description"),
                                                                    service.decimal("ram:AppliedAmount"),
                                                                    InvoiceConsistency.complete(tax(service.find("ram:AppliedTradeTax"),
                                                                                                    readContext,
                                                                                                    null),
                                                                                                categories,
                                                                                                null,
                                                                                                "Logistics service charge " + (index + 1),
                                                                                                exemptions)));
    }
    for (var advance : settlement.children("ram:SpecifiedAdvancePayment")) {
      var tax = advance.find("ram:IncludedTradeTax");
      extended.addAdvancePayment(new AdvancePayment(advance.decimal("ram:PaidAmount"),
                                                    advance.basicDate("ram:FormattedReceivedDateTime/qdt:DateTimeString"),
                                                    tax(tax,
                                                        readContext,
                                                        null),
                                                    tax == null ?
                                                    null :
                                                    tax.decimal("ram:CalculatedAmount"),
                                                    advance.text("ram:InvoiceSpecifiedReferencedDocument/ram:IssuerAssignedID")));
    }
  }

  private static DocumentReference documentReference(XmlElement document) {
    if (document == null) {
      return null;
    }
    return new DocumentReference(document.text("ram:IssuerAssignedID"),
                                 document.text("ram:LineID"),
                                 document.basicDate("ram:FormattedIssueDateTime/qdt:DateTimeString"));
  }

  /**
   * Returns true if the payment term has a partial amount, a penalty, a discount, or its own payee,
   * which only the EXTENDED payment terms hold.
   */
  private static boolean structured(XmlElement term) {
    return term.find("ram:PartialPaymentAmount") != null || term.find("ram:ApplicableTradePaymentPenaltyTerms") != null || term.find("ram:ApplicableTradePaymentDiscountTerms") != null || term.find("ram:PayeeTradeParty") != null;
  }

  private static LocalDate dueDate(XmlElement term) {
    return term.basicDate("ram:DueDateDateTime/udt:DateTimeString");
  }

  /**
   * The plain payment term of the invoice (BT-20, BT-9): the first one. If it states no due date and
   * the further ones state exactly one, the first term with this date; several different due dates
   * give no reason to choose one of them.
   *
   * @param plainTerms the payment terms that are not {@link #structured(XmlElement)}
   * @return the term, or null if there is none
   */
  private static XmlElement invoiceTerms(List<XmlElement> plainTerms) {
    if (plainTerms.isEmpty()) {
      return null;
    }
    var first = plainTerms.getFirst();
    if (dueDate(first) != null) {
      return first;
    }
    var dated = plainTerms.stream()
                          .filter(term -> dueDate(term) != null)
                          .toList();
    return dated.stream()
                .map(CiiInvoiceReader::dueDate)
                .distinct()
                .count() == 1 ?
           dated.getFirst() :
           first;
  }

  private static PaymentTermsAdjustment paymentTermsAdjustment(XmlElement terms,
                                                               String amountName,
                                                               ReadContext readContext) {
    if (terms == null) {
      return null;
    }
    return new PaymentTermsAdjustment(terms.basicDate("ram:BasisDateTime/udt:DateTimeString"),
                                      readContext.periodDays(terms,
                                                             "the period"),
                                      terms.decimal("ram:BasisAmount"),
                                      terms.decimal("ram:CalculationPercent"),
                                      terms.decimal(amountName));
  }

  /**
   * Reads a trade line item (BG-25) with its price, allowances, charges and item details.
   */
  private static InvoiceLine invoiceLine(XmlElement item,
                                         Map<String, TaxCategory> categories,
                                         ReadContext exemptions,
                                         ReadContext context) {
    var quantity    = item.find("ram:SpecifiedLineTradeDelivery/ram:BilledQuantity");
    var agreement   = item.find("ram:SpecifiedLineTradeAgreement");
    var netPrices   = PriceGroups.of(agreement,
                                     "ram:NetPriceProductTradePrice");
    var grossPrices = PriceGroups.of(agreement,
                                     "ram:GrossPriceProductTradePrice");
    var price       = netPrices.applied();
    var gross       = grossPrices.applied();
    var settlement  = item.find("ram:SpecifiedLineTradeSettlement");
    var product     = item.find("ram:SpecifiedTradeProduct");
    String lineId = item.text("ram:AssociatedDocumentLineDocument/ram:LineID");
    var lineOtherTaxes = new ArrayList<OtherTax>();
    var lineTaxes = settlement == null ?
                    List.<XmlElement>of() :
                    vatTaxes(settlement.children("ram:ApplicableTradeTax"),
                             lineId,
                             "line " + lineId,
                             context,
                             lineOtherTaxes);
    // A subtotal (GROUP) or information line may state a VAT block without category, with the code
    // of the date its VAT becomes due only (Factur-X 1.07.3); it then has no VAT category.
    var lineTax = lineTaxes.stream()
                           .filter(tax -> tax.text("ram:CategoryCode") != null)
                           .findFirst()
                           .orElse(null);
    String subtype = item.text("ram:AssociatedDocumentLineDocument/ram:LineStatusReasonCode");
    if (lineTax == null && !"GROUP".equals(subtype) && !"INFORMATION".equals(subtype)) {
      throw new IllegalArgumentException("Line " + lineId + ": VAT category code (BT-151) is missing");
    }
    BigDecimal baseQuantity = price == null ?
                              null :
                              price.decimal("ram:BasisQuantity");
    var builder = InvoiceLine.create()
                             .id(lineId)
                             .note(item.text("ram:AssociatedDocumentLineDocument/ram:IncludedNote/ram:Content"))
                             .quantity(quantity == null ?
                                       null :
                                       quantity.decimal())
                             .unitCode(quantity == null ?
                                       null :
                                       XmlElement.code(quantity.attribute("unitCode"),
                                                       UnitCode::of,
                                                       "unit code"))
                             .netUnitPrice(price == null ?
                                           null :
                                           price.decimal("ram:ChargeAmount"))
                             .priceBaseQuantity(baseQuantity == null ?
                                                BigDecimal.ONE :
                                                baseQuantity)
                             .tax(InvoiceConsistency.complete(tax(lineTax,
                                                                  context,
                                                                  lineId),
                                                              categories,
                                                              lineId,
                                                              "Line " + lineId,
                                                              exemptions))
                             .orderLineReference(item.text("ram:SpecifiedLineTradeAgreement/ram:BuyerOrderReferencedDocument/ram:LineID"));
    if (product != null) {
      builder.name(product.text("ram:Name"))
             .description(product.text("ram:Description"))
             .sellerItemId(product.text("ram:SellerAssignedID"))
             .buyerItemId(product.text("ram:BuyerAssignedID"))
             .originCountry(XmlElement.code(product.text("ram:OriginTradeCountry/ram:ID"),
                                            Country::of,
                                            "country"));
      var standard = product.findWithText("ram:GlobalID");
      if (standard != null) {
        builder.standardItemId(standard.text(),
                               standard.attribute("schemeID"));
      }
      for (var attribute : product.children("ram:ApplicableProductCharacteristic")) {
        // Characteristics with type code or measure belong to the profile EXTENDED.
        if (attribute.find("ram:TypeCode") == null && attribute.find("ram:ValueMeasure") == null) {
          builder.addAttribute(attribute.text("ram:Description"),
                               attribute.text("ram:Value"));
        }
      }
      for (var classification : product.children("ram:DesignatedProductClassification")) {
        var code = classification.find("ram:ClassCode");
        if (code != null) {
          builder.addClassification(new ItemClassification(code.text(),
                                                           code.attribute("listID"),
                                                           code.attribute("listVersionID"),
                                                           classification.text("ram:ClassName")));
        }
      }
    }
    if (gross != null) {
      // EN 16931 knows one discount (BT-147); EXTENDED may state several allowances and charges,
      // which together make up that discount.
      BigDecimal discount = null;
      for (var adjustment : grossPriceAdjustments(gross,
                                                  context,
                                                  lineId)) {
        discount = (discount == null ?
                    BigDecimal.ZERO :
                    discount).add(adjustment.discount());
      }
      builder.grossPrice(gross.decimal("ram:ChargeAmount"))
             .priceDiscount(discount);
    }
    if (settlement != null) {
      var period = settlement.find("ram:BillingSpecifiedPeriod");
      if (period != null) {
        builder.period(context.period(period,
                                      false,
                                      lineId));
      }
      for (var adjustment : settlement.children("ram:SpecifiedTradeAllowanceCharge")) {
        boolean charge = adjustment.booleanValue("ram:ChargeIndicator/udt:Indicator");
        builder.addAdjustment(new LineAdjustment(charge,
                                                 adjustment.decimal("ram:ActualAmount"),
                                                 adjustment.decimal("ram:BasisAmount"),
                                                 context.percentage(charge,
                                                                    adjustment.decimal("ram:CalculationPercent"),
                                                                    adjustment.decimal("ram:BasisAmount"),
                                                                    item.text("ram:AssociatedDocumentLineDocument/ram:LineID")),
                                                 adjustment.text("ram:Reason"),
                                                 context.reasonCode(charge,
                                                                    adjustment.text("ram:ReasonCode"),
                                                                    adjustment.text("ram:Reason"),
                                                                    item.text("ram:AssociatedDocumentLineDocument/ram:LineID"))));
      }
      // The first invoiced object is BT-128; further ones are EXTENDED line information.
      var objects = objectReferences(settlement);
      if (!objects.isEmpty()) {
        builder.objectId(objects.getFirst()
                                .text("ram:IssuerAssignedID"),
                         objects.getFirst()
                                .text("ram:ReferenceTypeCode"));
      }
      builder.buyerAccountingReference(settlement.text("ram:ReceivableSpecifiedTradeAccountingAccount/ram:ID"));
    }
    builder.extended(lineExtension(item,
                                   netPrices,
                                   grossPrices,
                                   lineOtherTaxes,
                                   context));
    return context.netAmount(builder.build(),
                             item.decimal("ram:SpecifiedLineTradeSettlement/ram:SpecifiedTradeSettlementLineMonetarySummation/ram:LineTotalAmount"));
  }

  /**
   * Reads the allowances and charges on the gross price in the order stated. An amount below zero
   * has no place in the model: strict reading rejects the line; lenient reading drops all gross price
   * adjustments of the line and keeps the stated gross and net price, and reports it with the
   * context, which is null for the second read of the same element.
   */
  private static List<GrossPriceAdjustment> grossPriceAdjustments(XmlElement gross,
                                                                  ReadContext context,
                                                                  String lineId) {
    var adjustments = new ArrayList<GrossPriceAdjustment>();
    for (var adjustment : gross.children("ram:AppliedTradeAllowanceCharge")) {
      BigDecimal amount = adjustment.decimal("ram:ActualAmount");
      if (amount != null && amount.signum() < 0 && (context == null || context.negativeGrossPriceAdjustment(lineId,
                                                                                                            amount))) {
        return List.of();
      }
      adjustments.add(new GrossPriceAdjustment(adjustment.booleanValue("ram:ChargeIndicator/udt:Indicator"),
                                               adjustment.decimal("ram:ActualAmount"),
                                               adjustment.text("ram:ReasonCode"),
                                               adjustment.text("ram:Reason"),
                                               adjustment.decimal("ram:CategoryTradeTax/ram:GrandTotalAmount")));
    }
    return adjustments;
  }

  /**
   * The gross or the net price groups of a line. Factur-X 1.10.0 allows up to three, the applied
   * price without price type code and an old and a new price with the codes AAL and AAK.
   *
   * @param applied the first group without price type code, or null
   * @param others  all other groups, none for most lines
   */
  private record PriceGroups(XmlElement applied,
                             List<XmlElement> others) {
    static PriceGroups of(XmlElement agreement,
                          String name) {
      var others = agreement == null ?
                   new ArrayList<XmlElement>() :
                   new ArrayList<>(agreement.children(name));
      for (int i = 0; i < others.size(); i++) {
        if (others.get(i)
                  .text("ram:TypeCode") == null) {
          return new PriceGroups(others.remove(i),
                                 others);
        }
      }
      return new PriceGroups(null,
                             others);
    }
  }

  /**
   * Reads the old and new price groups, those with the price type code AAL or AAK.
   */
  private static List<PriceVariant> priceVariants(PriceGroups groups,
                                                  boolean gross) {
    if (groups.others()
              .isEmpty()) {
      return List.of();
    }
    var variants = new ArrayList<PriceVariant>();
    for (var group : groups.others()) {
      PriceType type = PriceType.ofCode(group.text("ram:TypeCode"));
      BigDecimal amount = group.decimal("ram:ChargeAmount");
      if (type != null && amount != null) {
        variants.add(new PriceVariant(gross,
                                      type,
                                      amount,
                                      group.decimal("ram:BasisQuantity"),
                                      group.decimal("ram:IncludedTradeTax/ram:GrandTotalAmount"),
                                      gross ?
                                      grossPriceAdjustments(group,
                                                            null,
                                                            null) :
                                      List.of()));
      }
    }
    return variants;
  }

  /**
   * Reads the line information of the profile EXTENDED.
   */
  private static LineExtension lineExtension(XmlElement item,
                                             PriceGroups netPrices,
                                             PriceGroups grossPrices,
                                             List<OtherTax> otherTaxes,
                                             ReadContext context) {
    var document = item.find("ram:AssociatedDocumentLineDocument");
    var product  = item.find("ram:SpecifiedTradeProduct");
    var agree    = item.find("ram:SpecifiedLineTradeAgreement");
    var delivery = item.find("ram:SpecifiedLineTradeDelivery");
    var settle   = item.find("ram:SpecifiedLineTradeSettlement");
    var extended = LineExtension.create();
    otherTaxes.forEach(extended::addOtherTax);
    if (document != null) {
      String subtype = document.text("ram:LineStatusReasonCode");
      extended.parentLineId(document.text("ram:ParentLineID"))
              .statusCode(document.text("ram:LineStatusCode"))
              .noteContentCode(document.text("ram:IncludedNote/ram:ContentCode"))
              .noteSubjectCode(document.text("ram:IncludedNote/ram:SubjectCode"))
              .subtype(subtype == null ?
                       null :
                       XmlElement.code(subtype,
                                       LineSubtype::of,
                                       "line subtype"));
    }
    if (product != null) {
      extended.productId(product.text("ram:ID"))
              .industryItemId(product.text("ram:IndustryAssignedID"))
              .modelId(product.text("ram:ModelID"))
              .modelName(product.text("ram:ModelName"))
              .brandName(product.text("ram:BrandName"))
              .manufacturer(party(product.find("ram:ManufacturerTradeParty"),
                    context));
      for (var batch : product.children("ram:BatchID")) {
        extended.addBatchId(batch.text());
      }
      for (var characteristic : product.children("ram:ApplicableProductCharacteristic")) {
        var measure = characteristic.find("ram:ValueMeasure");
        if (characteristic.find("ram:TypeCode") != null || measure != null) {
          extended.addCharacteristic(new ProductCharacteristic(characteristic.text("ram:TypeCode"),
                                                               characteristic.text("ram:Description"),
                                                               characteristic.text("ram:Value"),
                                                               measure == null ?
                                                               null :
                                                               measure.decimal(),
                                                               measure == null ?
                                                               null :
                                                               XmlElement.code(measure.attribute("unitCode"),
                                                                               UnitCode::of,
                                                                               "unit code")));
        }
      }
      for (var instance : product.children("ram:IndividualTradeProductInstance")) {
        extended.addInstance(new ProductInstance(instance.text("ram:BatchID"),
                                                 instance.text("ram:SupplierAssignedSerialID")));
      }
      for (var included : product.children("ram:IncludedReferencedProduct")) {
        var quantity = included.find("ram:UnitQuantity");
        extended.addIncludedProduct(new IncludedProduct(included.text("ram:Name"),
                                                        included.text("ram:ID"),
                                                        included.text("ram:SellerAssignedID"),
                                                        included.text("ram:BuyerAssignedID"),
                                                        included.text("ram:IndustryAssignedID"),
                                                        included.text("ram:Description"),
                                                        quantity == null ?
                                                        null :
                                                        quantity.decimal(),
                                                        quantity == null ?
                                                        null :
                                                        XmlElement.code(quantity.attribute("unitCode"),
                                                                        UnitCode::of,
                                                                        "unit code")));
      }
    }
    if (agree != null) {
      extended.deliveryTermsCode(agree.text("ram:ApplicableTradeDeliveryTerms/ram:DeliveryTypeCode"))
              .sellerOrderReference(documentReference(agree.find("ram:SellerOrderReferencedDocument")))
              .quotationReference(documentReference(agree.find("ram:QuotationReferencedDocument")))
              .contractReference(documentReference(agree.find("ram:ContractReferencedDocument")))
              .itemSeller(party(agree.find("ram:ItemSellerTradeParty"),
                    context));
      var gross = grossPrices.applied();
      if (gross != null) {
        // Already reported with the line.
        var adjustments = grossPriceAdjustments(gross,
                                                null,
                                                null);
        // A single allowance without reason is the EN 16931 discount (BT-147) and needs no parts.
        if (adjustments.size() > 1 || adjustments.stream()
                                                 .anyMatch(adjustment -> adjustment.charge() || adjustment.reasonCode() != null || adjustment.reason() != null || adjustment.amountInclVat() != null)) {
          adjustments.forEach(extended::addPriceAdjustment);
        }
      }
      for (var order : agree.children("ram:UltimateCustomerOrderReferencedDocument")) {
        extended.addUltimateCustomerOrderReference(documentReference(order));
      }
      var appliedNet = netPrices.applied();
      extended.grossUnitPriceInclVat(gross == null ?
                                     null :
                                     gross.decimal("ram:IncludedTradeTax/ram:GrandTotalAmount"))
              .netUnitPriceInclVat(appliedNet == null ?
                                   null :
                                   appliedNet.decimal("ram:IncludedTradeTax/ram:GrandTotalAmount"));
      priceVariants(grossPrices,
                    true).forEach(extended::addPriceVariant);
      priceVariants(netPrices,
                    false).forEach(extended::addPriceVariant);
      var effective = agree.find("ram:EffectiveNetProductTradePrice");
      if (effective != null) {
        extended.effectiveNetUnitPrice(effective.decimal("ram:ChargeAmount"))
                .effectiveNetPriceBaseQuantity(effective.decimal("ram:BasisQuantity"));
      }
      for (var reference : agree.children("ram:AdditionalReferencedDocument")) {
        extended.addAdditionalReference(new TypedDocumentReference(reference.text("ram:IssuerAssignedID"),
                                                                   reference.text("ram:TypeCode"),
                                                                   reference.text("ram:ReferenceTypeCode")));
      }
    }
    if (delivery != null) {
      extended.chargeFreeQuantity(delivery.decimal("ram:ChargeFreeQuantity"))
              .packageQuantity(delivery.decimal("ram:PackageQuantity"))
              .perPackageUnitQuantity(delivery.decimal("ram:PerPackageUnitQuantity"))
              .shipTo(party(delivery.find("ram:ShipToTradeParty"),
                    context))
              .ultimateShipTo(party(delivery.find("ram:UltimateShipToTradeParty"),
                    context))
              .actualDeliveryDate(delivery.basicDate("ram:ActualDeliverySupplyChainEvent/ram:OccurrenceDateTime/udt:DateTimeString"))
              .despatchAdviceReference(documentReference(delivery.find("ram:DespatchAdviceReferencedDocument")))
              .receivingAdviceReference(documentReference(delivery.find("ram:ReceivingAdviceReferencedDocument")))
              .deliveryNoteReference(documentReference(delivery.find("ram:DeliveryNoteReferencedDocument")));
    }
    if (settle != null) {
      furtherAccounts(settle).forEach(extended::addAdditionalAccountingAccount);
      extended.precedingInvoiceReference(documentReference(settle.find("ram:InvoiceReferencedDocument")))
              .accountingTypeCode(settle.text("ram:ReceivableSpecifiedTradeAccountingAccount/ram:TypeCode"))
              // The code of the VAT block of the line; blocks of other tax types are not read.
              .taxDueDateTypeCode(settle.children("ram:ApplicableTradeTax")
                                        .stream()
                                        .filter(tax -> tax.text("ram:TypeCode") == null || "VAT".equals(tax.text("ram:TypeCode")
                                                                                                           .strip()))
                                        .map(tax -> tax.text("ram:DueDateTypeCode"))
                                        .filter(Objects::nonNull)
                                        .findFirst()
                                        .orElse(null))
              .taxTotal(settle.decimal("ram:SpecifiedTradeSettlementLineMonetarySummation/ram:TaxTotalAmount"))
              .grossTotal(settle.decimal("ram:SpecifiedTradeSettlementLineMonetarySummation/ram:GrandTotalAmount"));
      objectReferences(settle).stream()
                              .skip(1)
                              .forEach(object -> extended.addFurtherObjectIdentifier(new ObjectIdentifier(object.text("ram:IssuerAssignedID"),
                                                                                                          object.text("ram:ReferenceTypeCode"))));
    }
    return extended.build();
  }

  private static Payee payee(XmlElement payee,
                             ReadContext context) {
    if (payee == null) {
      return null;
    }
    var legalId = payee.findWithText("ram:SpecifiedLegalOrganization/ram:ID");
    var builder = Payee.create()
                       .name(payee.text("ram:Name"))
                       .legalRegistrationId(legalId == null ?
                                            null :
                                            legalId.text(),
                                            legalId == null ?
                                            null :
                                            legalId.attribute("schemeID"));
    payeeIdentifier(builder,
                    payee,
                    context);
    return builder.build();
  }

  /**
   * Sets the payee identifier (BT-60) with its scheme (BT-60-1). The scheme is stated on
   * {@code ram:ID} or on {@code ram:GlobalID}; the scheme SEPA is reserved for the creditor
   * identifier (BT-90), so it is not kept and reported.
   *
   * @param builder the payee under construction
   * @param payee   the payee element
   * @param context the state of the read that receives the warning, or null
   */
  static void payeeIdentifier(Payee.Builder builder,
                              XmlElement payee,
                              ReadContext context) {
    var local = payee.findWithText("ram:ID");
    var id    = local != null ?
                local :
                payee.findWithText("ram:GlobalID");
    String scheme = id == null ?
                    null :
                    id.attribute("schemeID");
    if (local != null && "SEPA".equals(scheme)) {
      if (context != null) {
        context.lost(ReadWarning.IDENTIFIER,
                     "Payee identifier " + local.text() + " at " + payee.location() + " states the scheme SEPA, which the model reserves for the creditor identifier (BT-90); the scheme is not kept");
      }
      scheme = null;
    }
    builder.identifier(id == null ?
                       null :
                       id.text(),
                       scheme);
  }

  /**
   * Sequence number and base quantity of an EXTENDED document allowance or charge, or null.
   */
  private static AdjustmentExtension adjustmentExtension(XmlElement adjustment) {
    String sequence = adjustment.text("ram:SequenceNumeric");
    var    quantity = adjustment.find("ram:BasisQuantity");
    if (sequence == null && quantity == null) {
      return null;
    }
    try {
      return new AdjustmentExtension(sequence == null ?
                                     null :
                                     Integer.valueOf(sequence),
                                     quantity == null ?
                                     null :
                                     quantity.decimal(),
                                     quantity == null ?
                                     null :
                                     XmlElement.code(quantity.attribute("unitCode"),
                                                     UnitCode::of,
                                                     "unit code"));
    } catch (NumberFormatException e) {
      throw new IllegalArgumentException("Invalid sequence number or base quantity of an allowance or charge: " + e.getMessage(),
                                         e);
    }
  }

  @Override
  public ReadResult read(Document document,
                         ReadMode mode) {
    Objects.requireNonNull(document,
                           "document");
    return ReadContext.requiredValues(() -> readDocument(document,
                                                         mode));
  }

  private ReadResult readDocument(Document document,
                                  ReadMode mode) {
    var readContext = new ReadContext(mode);
    var root = XmlElement.of(document.getDocumentElement(),
                             NAMESPACES);
    if (!"CrossIndustryInvoice".equals(root.localName()) || !RSM.equals(root.namespace())) {
      throw new IllegalArgumentException("Not a CII CrossIndustryInvoice: {" + root.namespace() + "}" + root.localName());
    }
    var context     = root.find("rsm:ExchangedDocumentContext");
    var header      = root.find("rsm:ExchangedDocument");
    var transaction = root.find("rsm:SupplyChainTradeTransaction");
    if (context == null || header == null || transaction == null) {
      throw new IllegalArgumentException("CII document context, header or transaction is missing");
    }
    var agreement  = transaction.find("ram:ApplicableHeaderTradeAgreement");
    var delivery   = transaction.find("ram:ApplicableHeaderTradeDelivery");
    var settlement = transaction.find("ram:ApplicableHeaderTradeSettlement");
    if (agreement == null || settlement == null) {
      throw new IllegalArgumentException("CII header trade agreement or settlement is missing");
    }
    String currency = settlement.text("ram:InvoiceCurrencyCode");
    var processControl = new ProcessControl(context.text("ram:BusinessProcessSpecifiedDocumentContextParameter/ram:ID"),
                                            context.text("ram:GuidelineSpecifiedDocumentContextParameter/ram:ID"));
    // Only EXTENDED states exemption reasons of lines, allowances, and charges (BT-X-96, BT-X-97);
    // elsewhere such an element is no business term and the breakdown applies without report.
    readContext.negativePrices(processControl.isExtended());
    var exemptions = processControl.isExtended() ?
                     readContext :
                     null;
    var builder = Invoice.create()
                         .number(header.text("ram:ID"))
                         .issueDate(header.basicDate("ram:IssueDateTime/udt:DateTimeString"))
                         .typeCode(XmlElement.code(header.text("ram:TypeCode"),
                                                   InvoiceTypeCode::of,
                                                   "invoice type code"))
                         .currencyCode(XmlElement.code(currency,
                                                       CurrencyCode::of,
                                                       "currency"))
                         .processControl(processControl)
                         .buyerReference(agreement.text("ram:BuyerReference"));
    for (var note : header.children("ram:IncludedNote")) {
      builder.addNote(new InvoiceNote(note.text("ram:SubjectCode"),
                                      note.text("ram:Content"),
                                      note.text("ram:ContentCode")));
    }

    var references = References.create()
                               .salesOrderReference(agreement.text("ram:SellerOrderReferencedDocument/ram:IssuerAssignedID"))
                               .purchaseOrderReference(agreement.text("ram:BuyerOrderReferencedDocument/ram:IssuerAssignedID"))
                               .contractReference(agreement.text("ram:ContractReferencedDocument/ram:IssuerAssignedID"))
                               .projectReference(agreement.text("ram:SpecifiedProcuringProject/ram:ID"))
                               .buyerAccountingReference(settlement.text("ram:ReceivableSpecifiedTradeAccountingAccount/ram:ID"));
    for (var referenced : agreement.children("ram:AdditionalReferencedDocument")) {
      String id = referenced.text("ram:IssuerAssignedID");
      switch (Objects.requireNonNullElse(referenced.text("ram:TypeCode"),
                                         "")) {
        case "50" -> references.tenderOrLotReference(id);
        case "130" -> references.invoicedObjectId(id)
                                .invoicedObjectSchemeId(referenced.text("ram:ReferenceTypeCode"));
        default -> {
          var embedded = referenced.find("ram:AttachmentBinaryObject");
          builder.addSupportingDocument(new AdditionalSupportingDocument(id,
                                                                         referenced.text("ram:Name"),
                                                                         referenced.text("ram:URIID"),
                                                                         // An empty binary object carries no attachment.
                                                                         embedded == null || embedded.text() == null ?
                                                                         null :
                                                                         new Attachment(embedded.base64(),
                                                                                        embedded.attribute("mimeCode"),
                                                                                        embedded.attribute("filename"))));
        }
      }
    }
    if (delivery != null) {
      references.despatchAdviceReference(delivery.text("ram:DespatchAdviceReferencedDocument/ram:IssuerAssignedID"))
                .receivingAdviceReference(delivery.text("ram:ReceivingAdviceReferencedDocument/ram:IssuerAssignedID"));
      builder.delivery(delivery(delivery,
                                readContext));
    }
    var builtReferences = references.build();
    builder.references(builtReferences.equals(References.create()
                                                        .build()) ?
                       null :
                       builtReferences);

    builder.seller(party(agreement.find("ram:SellerTradeParty"),
                         readContext))
           .buyer(party(agreement.find("ram:BuyerTradeParty"),
                        readContext));
    var representative = agreement.find("ram:SellerTaxRepresentativeTradeParty");
    if (representative != null) {
      builder.taxRepresentative(new SellerTaxRepresentativeParty(representative.text("ram:Name"),
                                                                 representative.text("ram:SpecifiedTaxRegistration/ram:ID"),
                                                                 address(representative.find("ram:PostalTradeAddress"))));
    }
    builder.payee(payee(settlement.find("ram:PayeeTradeParty"),
                        readContext));

    String     taxCurrency = settlement.text("ram:TaxCurrencyCode");
    var        summation   = settlement.find("ram:SpecifiedTradeSettlementHeaderMonetarySummation");
    BigDecimal statedTax   = null;
    BigDecimal taxInTaxCurrency = null;
    if (summation != null) {
      for (var amount : summation.children("ram:TaxTotalAmount")) {
        String amountCurrency = amount.attribute("currencyID");
        if (taxCurrency != null && taxCurrency.equals(amountCurrency) && !taxCurrency.equals(currency)) {
          taxInTaxCurrency = amount.decimal();
        } else if (amountCurrency == null || amountCurrency.equals(currency)) {
          statedTax = amount.decimal();
        }
      }
      BigDecimal prepaid = summation.decimal("ram:TotalPrepaidAmount");
      builder.paidAmount(prepaid == null ?
                         BigDecimal.ZERO :
                         prepaid)
             .roundingAmount(summation.decimal("ram:RoundingAmount"));
    }
    // With the same currency for tax and invoice the single TaxTotalAmount is both amounts.
    if (taxInTaxCurrency == null && taxCurrency != null && taxCurrency.equals(currency)) {
      taxInTaxCurrency = statedTax;
    }
    builder.taxAmountInTaxCurrency(taxInTaxCurrency);
    builder.taxCurrencyCode(XmlElement.code(taxCurrency,
                                            CurrencyCode::of,
                                            "currency"));

    var headerOtherTaxes = new ArrayList<OtherTax>();
    var headerTaxes = vatTaxes(settlement.children("ram:ApplicableTradeTax"),
                               null,
                               "header",
                               readContext,
                               headerOtherTaxes);
    var breakdowns = new ArrayList<TaxCategory>();
    var statedVat  = new StatedVatAmounts();
    for (var tax : headerTaxes) {
      var breakdown = tax(tax,
                          readContext,
                          null);
      breakdowns.add(breakdown);
      statedVat.add(breakdown,
                    tax.decimal("ram:CalculatedAmount"));
    }
    taxPoint(builder,
             headerTaxes);
    var categories = InvoiceConsistency.byCategoryAndRate(breakdowns,
                                                          exemptions);
    var period     = settlement.find("ram:BillingSpecifiedPeriod");
    if (period != null) {
      builder.invoicePeriod(readContext.period(period,
                                               false,
                                               null));
    }
    int adjustmentNumber = 0;
    for (var adjustment : settlement.children("ram:SpecifiedTradeAllowanceCharge")) {
      boolean charge = adjustment.booleanValue("ram:ChargeIndicator/udt:Indicator");
      adjustmentNumber++;
      builder.addAdjustment(new DocumentAdjustment(charge,
                                                   adjustment.decimal("ram:ActualAmount"),
                                                   adjustment.decimal("ram:BasisAmount"),
                                                   readContext.percentage(charge,
                                                                          adjustment.decimal("ram:CalculationPercent"),
                                                                          adjustment.decimal("ram:BasisAmount"),
                                                                          null),
                                                   adjustment.text("ram:Reason"),
                                                   readContext.reasonCode(charge,
                                                                          adjustment.text("ram:ReasonCode"),
                                                                          adjustment.text("ram:Reason"),
                                                                          null),
                                                   InvoiceConsistency.complete(tax(adjustment.find("ram:CategoryTradeTax"),
                                                                                   readContext,
                                                                                   null),
                                                                               categories,
                                                                               null,
                                                                               "Document " + (charge ?
                                                                                              "charge " :
                                                                                              "allowance ") + adjustmentNumber,
                                                                               exemptions),
                                                   adjustmentExtension(adjustment)));
    }
    // One plain term carries BT-20 and BT-9; terms with a partial amount, penalty, discount, or payee
    // and the further plain terms are EXTENDED terms.
    var extended = ExtendedInformation.create();
    headerOtherTaxes.forEach(extended::addOtherTax);
    var paymentTerms = settlement.children("ram:SpecifiedTradePaymentTerms");
    var plainTerms   = paymentTerms.stream()
                                   .filter(term -> !structured(term))
                                   .toList();
    var terms         = invoiceTerms(plainTerms);
    var cashDiscounts = new ArrayList<CashDiscount>();
    for (var term : paymentTerms) {
      if (term == terms) {
        var parsed = readContext.paymentTerms(term.text("ram:Description"));
        cashDiscounts.addAll(parsed.discounts());
        builder.paymentTerms(parsed.text())
               .dueDate(dueDate(term));
      } else if (structured(term)) {
        extended.addPaymentTerm(new PaymentTerm(term.text("ram:Description"),
                                                dueDate(term),
                                                term.decimal("ram:PartialPaymentAmount"),
                                                paymentTermsAdjustment(term.find("ram:ApplicableTradePaymentPenaltyTerms"),
                                                                       "ram:ActualPenaltyAmount",
                                                                       readContext),
                                                paymentTermsAdjustment(term.find("ram:ApplicableTradePaymentDiscountTerms"),
                                                                       "ram:ActualDiscountAmount",
                                                                       readContext),
                                                payee(term.find("ram:PayeeTradeParty"),
                                                      readContext)));
      } else {
        String description = term.text("ram:Description");
        if (term == plainTerms.getFirst()) {
          // The cash discount lines of the first plain term belong to the invoice, also if a later
          // term carries the due date.
          var parsed = readContext.paymentTerms(description);
          if (!parsed.discounts()
                     .isEmpty()) {
            cashDiscounts.addAll(parsed.discounts());
            description = parsed.text();
          }
        }
        // A repeated mandate reference (as Mustang writes it in every term) is no term of its own.
        if (description != null || term.find("ram:DueDateDateTime") != null) {
          extended.addPaymentTerm(new PaymentTerm(description,
                                                  dueDate(term),
                                                  null,
                                                  null,
                                                  null));
        }
      }
    }
    builder.cashDiscounts(cashDiscounts);
    String mandate = plainTerms.stream()
                               .map(term -> term.text("ram:DirectDebitMandateID"))
                               .filter(Objects::nonNull)
                               .findFirst()
                               .orElse(null);
    var means = settlement.children("ram:SpecifiedTradeSettlementPaymentMeans");
    if (!means.isEmpty()) {
      builder.paymentInstruction(paymentInstruction(means,
                                                    settlement,
                                                    mandate,
                                                    readContext));
    }
    for (var preceding : settlement.children("ram:InvoiceReferencedDocument")) {
      builder.addPrecedingInvoiceReference(new PrecedingInvoiceReference(preceding.text("ram:IssuerAssignedID"),
                                                                         preceding.basicDate("ram:FormattedIssueDateTime/qdt:DateTimeString")));
    }

    var items = transaction.children("ram:IncludedSupplyChainTradeLineItem");
    for (var item : items) {
      builder.addLine(invoiceLine(item,
                                  categories,
                                  exemptions,
                                  readContext));
    }
    if (items.isEmpty()) {
      // Factur-X MINIMUM and BASIC WL carry no lines but state their totals.
      if (summation == null) {
        throw new IllegalArgumentException("CII monetary summation is missing");
      }
      builder.statedTotals(statedTotals(headerTaxes,
                                        summation,
                                        statedTax,
                                        readContext));
      if (summation.find("ram:TotalPrepaidAmount") == null) {
        // MINIMUM has no paid amount (BT-113); a lower amount due implies one.
        BigDecimal grand = summation.decimal("ram:GrandTotalAmount");
        BigDecimal due   = summation.decimal("ram:DuePayableAmount");
        if (grand != null && due != null && grand.compareTo(due) > 0) {
          builder.paidAmount(grand.subtract(due));
        }
      }
    }
    extended(extended,
             context,
             header,
             agreement,
             delivery,
             settlement,
             categories,
             exemptions,
             readContext);
    builder.extended(extended.build());
    return readContext.result(statedVat.build(builder),
                              statedAmounts(summation,
                                            statedTax));
  }

  /**
   * Returns the totals of a CII or ZUGFeRD 1.0 monetary summation as they are stated.
   *
   * @param summation the monetary summation, or null
   * @param statedTax the stated total VAT amount in the invoice currency, or null
   * @return the stated totals
   */
  static StatedAmounts statedAmounts(XmlElement summation,
                                     BigDecimal statedTax) {
    if (summation == null) {
      return StatedAmounts.NONE;
    }
    return new StatedAmounts(summation.decimal("ram:LineTotalAmount"),
                             summation.decimal("ram:AllowanceTotalAmount"),
                             summation.decimal("ram:ChargeTotalAmount"),
                             summation.decimal("ram:TaxBasisTotalAmount"),
                             statedTax,
                             summation.decimal("ram:GrandTotalAmount"),
                             summation.decimal("ram:TotalPrepaidAmount"),
                             summation.decimal("ram:RoundingAmount"),
                             summation.decimal("ram:DuePayableAmount"),
                             List.of());
  }
}
