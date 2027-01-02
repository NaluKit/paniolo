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
package io.github.nalukit.paniolo.mustang;

import io.github.nalukit.paniolo.model.Invoice;
import io.github.nalukit.paniolo.model.common.AdditionalSupportingDocument;
import io.github.nalukit.paniolo.model.common.Address;
import io.github.nalukit.paniolo.model.common.Attachment;
import io.github.nalukit.paniolo.model.common.CashDiscount;
import io.github.nalukit.paniolo.model.common.Contact;
import io.github.nalukit.paniolo.model.common.CreditTransfer;
import io.github.nalukit.paniolo.model.common.DeliveryInformation;
import io.github.nalukit.paniolo.model.common.DirectDebit;
import io.github.nalukit.paniolo.model.common.DocumentAdjustment;
import io.github.nalukit.paniolo.model.common.ElectronicAddress;
import io.github.nalukit.paniolo.model.common.InvoiceLine;
import io.github.nalukit.paniolo.model.common.InvoiceNote;
import io.github.nalukit.paniolo.model.common.InvoicePeriod;
import io.github.nalukit.paniolo.model.common.ItemClassification;
import io.github.nalukit.paniolo.model.common.LineAdjustment;
import io.github.nalukit.paniolo.model.common.Party;
import io.github.nalukit.paniolo.model.common.PartyIdentifier;
import io.github.nalukit.paniolo.model.common.Payee;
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
import io.github.nalukit.paniolo.model.common.value.PaymentMeansCode;
import io.github.nalukit.paniolo.model.common.value.UnitCode;
import io.github.nalukit.paniolo.model.extended.AdjustmentExtension;
import io.github.nalukit.paniolo.model.extended.DocumentReference;
import io.github.nalukit.paniolo.model.extended.ExtendedContact;
import io.github.nalukit.paniolo.model.extended.ExtendedInformation;
import io.github.nalukit.paniolo.model.extended.GrossPriceAdjustment;
import io.github.nalukit.paniolo.model.extended.LineExtension;
import io.github.nalukit.paniolo.model.extended.LineSubtype;
import io.github.nalukit.paniolo.model.extended.LogisticsServiceCharge;
import io.github.nalukit.paniolo.model.extended.PartyExtension;
import io.github.nalukit.paniolo.model.extended.PaymentTerm;
import io.github.nalukit.paniolo.model.extended.PaymentTermsAdjustment;
import io.github.nalukit.paniolo.model.extended.ProductCharacteristic;
import io.github.nalukit.paniolo.model.extended.ProductInstance;
import io.github.nalukit.paniolo.model.extended.TaxExchangeRate;
import io.github.nalukit.paniolo.model.extended.TypedDocumentReference;
import org.mustangproject.BankDetails;
import org.mustangproject.FileAttachment;
import org.mustangproject.IncludedNote;
import org.mustangproject.ReferencedDocument;
import org.mustangproject.SchemedID;
import org.mustangproject.TradeParty;
import org.mustangproject.ZUGFeRD.IAbsoluteValueProvider;
import org.mustangproject.ZUGFeRD.IExportableTransaction;
import org.mustangproject.ZUGFeRD.IReferencedDocument;
import org.mustangproject.ZUGFeRD.IZUGFeRDAllowanceCharge;
import org.mustangproject.ZUGFeRD.IZUGFeRDExportableContact;
import org.mustangproject.ZUGFeRD.IZUGFeRDExportableItem;
import org.mustangproject.ZUGFeRD.IZUGFeRDExportableProduct;
import org.mustangproject.ZUGFeRD.IZUGFeRDExportableTradeParty;
import org.mustangproject.ZUGFeRD.IZUGFeRDLegalOrganisation;
import org.mustangproject.ZUGFeRD.IZUGFeRDLogisticsServiceCharge;
import org.mustangproject.ZUGFeRD.IZUGFeRDCashDiscount;
import org.mustangproject.ZUGFeRD.IZUGFeRDPaymentDiscountTerms;
import org.mustangproject.ZUGFeRD.IZUGFeRDPaymentTerms;
import org.mustangproject.ZUGFeRD.IZUGFeRDTradeSettlementDebit;
import org.mustangproject.ZUGFeRD.IZUGFeRDTradeSettlementPayment;
import org.mustangproject.ZUGFeRD.LineCalculator;
import org.mustangproject.ZUGFeRD.TransactionCalculator;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Date;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Predicate;

/**
 * Maps a Mustang invoice ({@code org.mustangproject.Invoice}, or any other
 * {@link IExportableTransaction}) to a Paniolo {@link Invoice}, so that an existing Mustang
 * integration can switch to Paniolo step by step: it keeps building its Mustang objects and lets
 * Paniolo write, validate, and embed the invoice.
 *
 * <pre>{@code
 * MustangInvoiceAdapter adapter = MustangInvoiceAdapter.create();             // XRechnung 3
 * MustangMapping mapping = adapter.map(mustangInvoice);
 * mapping.losses().forEach(loss -> log.warn("not carried over: {}", loss.getter()));   // the loss has the value
 * byte[] xml = Paniolo.create().toBytes(mapping.invoice(), InvoiceSyntax.UBL);
 *
 * Invoice invoice = adapter.toInvoice(mustangInvoice);   // fails if a value would be lost
 * }</pre>
 *
 * <p>The mapping follows Mustang's own export: amounts of percentage allowances and charges, net
 * prices, and price allowances are calculated with Mustang's {@link LineCalculator} and
 * {@link TransactionCalculator}, so Paniolo writes the same amounts as Mustang. Line net amounts
 * and totals are calculated by the Paniolo model; a stated line amount
 * ({@code getLineTotalAmount}) must agree with it.
 *
 * <p>No value is dropped silently: every value without Paniolo counterpart in the target profile is
 * listed in {@link MustangMapping#losses()}, and {@link #toInvoice} refuses to map such an invoice.
 * What Mustang itself does not state cannot be reported, e.g. that an account next to a direct debit
 * has two roles, see {@link Builder#recipientAccountsAsPayee(boolean)}.
 * {@link #FIELDS} documents the mapping of every getter. Content of the Factur-X profile EXTENDED
 * (fax numbers, invoicer and invoicee, ship-to party of a line, line hierarchy, several price
 * allowances, product characteristics, ...) is carried over only if the target profile is EXTENDED.
 *
 * <p>Compiled and tested against Mustang 2.27.0; the application brings its own Mustang library.
 * Getters that the adapter maps and that Mustang 2.26.0 does not have (BT-19
 * {@code getAccountingReference}, BT-7 {@code getTaxPointDate}, {@code getIndustryAssignedID},
 * {@code getProprietaryID} of a credit transfer) are read by reflection, so 2.26.0 still works. The same
 * applies to {@code TradeParty.getIdentifiers} (every identifier of a party), {@code getLineShipTo} (ship-to
 * party of a line), and {@code getReceivingAdviceReferencedDocument} (BT-15) of versions after 2.27.0. Such a
 * getter that fails is reported as loss. Every other getter of the export interfaces the adapter does not
 * know is reported as loss if it carries a value.
 * Instances are immutable and thread-safe; the Mustang objects are only read.
 */
public final class MustangInvoiceAdapter {
  /**
   * The mapping of every getter of Mustang's export interfaces, for migration reviews.
   */
  public static final List<FieldMapping> FIELDS = MustangFields.ALL;

  private final ProcessControl processControl;
  private final ZoneId         zone;
  private final boolean        extended;
  private final boolean        recipientAccountsAsPayee;

  private MustangInvoiceAdapter(ProcessControl processControl,
                                ZoneId zone,
                                boolean recipientAccountsAsPayee) {
    this.processControl           = processControl;
    this.zone                     = zone;
    this.extended                 = processControl.isExtended();
    this.recipientAccountsAsPayee = recipientAccountsAsPayee;
  }

  /**
   * An adapter for XRechnung 3 (CIUS of EN 16931) in the default time zone of the JVM.
   *
   * @return the adapter
   */
  public static MustangInvoiceAdapter create() {
    return builder().build();
  }

  /**
   * Starts the configuration of an adapter.
   *
   * @return a new builder
   */
  public static Builder builder() {
    return new Builder();
  }

  /**
   * Maps the invoice and lists the values that the Paniolo invoice does not carry.
   *
   * @param transaction the Mustang invoice; must not be {@code null}
   * @return the invoice and the losses
   * @throws IllegalArgumentException if the Mustang invoice violates a check of the Paniolo model,
   *                                  e.g. a missing invoice number, a missing VAT rate, a
   *                                  missing country of the seller, the buyer, or the tax
   *                                  representative, or an unknown code
   */
  public MustangMapping map(IExportableTransaction transaction) {
    Objects.requireNonNull(transaction,
                           "transaction");
    var run     = new Run(transaction);
    var invoice = run.invoice();
    return new MustangMapping(invoice,
                              run.losses);
  }

  /**
   * Maps the invoice and refuses invoices with values that the Paniolo invoice would not carry.
   *
   * @param transaction the Mustang invoice; must not be {@code null}
   * @return the invoice
   * @throws IllegalArgumentException if a value would be lost (the message lists every lost value),
   *                                  or if the Mustang invoice violates a check of the Paniolo model
   */
  public Invoice toInvoice(IExportableTransaction transaction) {
    var mapping = map(transaction);
    if (!mapping.isLossless()) {
      throw new IllegalArgumentException("The Mustang invoice " + mapping.invoice()
                                                                         .number() + " has values without counterpart in " + processControl.specificationId() + ": " + mapping.losses());
    }
    return mapping.invoice();
  }

  /**
   * The target profile: specification identifier (BT-24) and default business process (BT-23).
   *
   * @return the process control of the mapped invoices
   */
  public ProcessControl processControl() {
    return processControl;
  }

  /**
   * One mapping; collects the losses.
   */
  private final class Run {
    private final IExportableTransaction t;
    private final List<MappingLoss>      losses = new ArrayList<>();
    private       TransactionCalculator  calculator;

    Run(IExportableTransaction transaction) {
      this.t = transaction;
    }

    private Invoice invoice() {
      unsupported(t,
                  IExportableTransaction.class,
                  "the invoice");
      var info    = ExtendedInformation.create();
      var builder = Invoice.create()
                           .number(t.getNumber())
                           .issueDate(date(t.getIssueDate()))
                           .processControl(new ProcessControl(t.getBusinessProcessId() != null ?
                                                              t.getBusinessProcessId() :
                                                              processControl.businessProcessId(),
                                                              processControl.specificationId()))
                           .buyerReference(t.getReferenceNumber());
      if (t.getDocumentCode() != null) {
        builder.typeCode(InvoiceTypeCode.of(t.getDocumentCode()));
      }
      if (t.getCurrency() != null) {
        builder.currencyCode(CurrencyCode.of(t.getCurrency()));
      }
      onlyExtended("IExportableTransaction.getDocumentName",
                   t.getDocumentName(),
                   "the document name",
                   () -> info.documentName(t.getDocumentName()));
      onlyExtended("IExportableTransaction.getTestIndicator",
                   t.getTestIndicator() ?
                   Boolean.TRUE :
                   null,
                   "the test indicator",
                   () -> info.testIndicator(true));

      builder.seller(t.getSender() == null ?
                     legacySeller() :
                     party(t.getSender(),
                           "seller",
                           true));
      builder.buyer(party(t.getRecipient(),
                          "buyer",
                          false));
      if (t.getPayee() != null) {
        builder.payee(payee(t.getPayee()));
      }
      if (t.getTaxRepresentative() != null) {
        builder.taxRepresentative(taxRepresentative(t.getTaxRepresentative()));
      }
      onlyExtended("IExportableTransaction.getInvoicer",
                   t.getInvoicer(),
                   "the invoicer",
                   () -> info.invoicer(extendedParty(t.getInvoicer(),
                                                     "invoicer")));
      onlyExtended("IExportableTransaction.getInvoicee",
                   t.getInvoicee(),
                   "the invoicee",
                   () -> info.invoicee(extendedParty(t.getInvoicee(),
                                                     "invoicee")));
      onlyExtended("IExportableTransaction.getEndCustomerDeliveryAddress",
                   t.getEndCustomerDeliveryAddress(),
                   "the ultimate ship-to party",
                   () -> info.ultimateShipTo(extendedParty(t.getEndCustomerDeliveryAddress(),
                                                           "ultimate ship-to party")));
      builder.delivery(delivery());
      onlyExtended("IExportableTransaction.getDeliveryTypeCode",
                   t.getDeliveryTypeCode(),
                   "the delivery terms",
                   () -> info.deliveryTermsCode(t.getDeliveryTypeCode()));

      var items = list(t.getZFItems());
      for (int index = 0; index < items.size(); index++) {
        builder.addLine(line(items.get(index),
                             index + 1));
      }
      for (var allowance : list(t.getZFAllowances())) {
        builder.addAdjustment(adjustment(allowance));
      }
      for (var charge : list(t.getZFCharges())) {
        builder.addAdjustment(adjustment(charge));
      }
      for (var logistics : list(t.getZFLogisticsServiceCharges())) {
        unsupported(logistics,
                    IZUGFeRDLogisticsServiceCharge.class,
                    "the logistics service charge " + logistics.getDescription());
        var tax = tax(logistics.getTaxCategoryCode(),
                      logistics.getTaxRateApplicablePercent(),
                      logistics.getTaxExemptionReason(),
                      logistics.getTaxExemptionReasonCode());
        if (extended) {
          info.addLogisticsServiceCharge(new LogisticsServiceCharge(logistics.getDescription(),
                                                                    logistics.getAppliedAmount(),
                                                                    tax));
        } else {
          // EN 16931 has no logistics service charges; the amount stays a document charge.
          builder.addAdjustment(DocumentAdjustment.createCharge()
                                                  .amount(logistics.getAppliedAmount())
                                                  .reason(logistics.getDescription())
                                                  .tax(tax)
                                                  .build());
        }
      }

      builder.paymentInstruction(payment());
      terms(builder,
            info);
      if (t.getTotalPrepaidAmount() != null && t.getTotalPrepaidAmount()
                                                .signum() != 0) {
        builder.paidAmount(t.getTotalPrepaidAmount());
      }
      if (t.getRoundingAmount() != null && t.getRoundingAmount()
                                            .signum() != 0) {
        builder.roundingAmount(t.getRoundingAmount());
      }

      builder.references(references());
      precedingInvoices(builder);
      onlyExtended("IExportableTransaction.getDeliveryNoteReferencedDocument",
                   deliveryNote(),
                   "the delivery note reference",
                   () -> info.deliveryNoteReference(deliveryNote()));
      if (t.getDetailedDeliveryPeriodFrom() != null || t.getDetailedDeliveryPeriodTo() != null) {
        builder.invoicePeriod(new InvoicePeriod(date(t.getDetailedDeliveryPeriodFrom()),
                                                date(t.getDetailedDeliveryPeriodTo())));
      }
      if (t.getVATDueDateTypeCode() != null) {
        // CII codes of the VAT due date to UNTDID 2005 (BT-8).
        builder.taxPointDateCode(switch (t.getVATDueDateTypeCode()) {
          case "5" -> DateTimeQualifier.CODE_3;
          case "29" -> DateTimeQualifier.CODE_35;
          case "72" -> DateTimeQualifier.CODE_432;
          default -> DateTimeQualifier.of(t.getVATDueDateTypeCode());
        });
      }
      // Mustang after 2.26.0: the VAT point date (BT-7).
      Date taxPoint = newer(t,
                            IExportableTransaction.class,
                            "getTaxPointDate",
                            Date.class,
                            "the invoice");
      if (taxPoint != null && t.getVATDueDateTypeCode() != null) {
        lost("IExportableTransaction.getTaxPointDate",
             taxPoint,
             "the VAT point date (BT-7) and the VAT point date code (BT-8) exclude each other (BR-CO-3); the code is kept");
      } else if (taxPoint != null) {
        builder.taxPointDate(date(taxPoint));
      }

      notes(builder);
      supportingDocuments(builder);
      taxCurrency(builder,
                  info);
      if (extended) {
        builder.extended(info.build());
      }
      return builder.build();
    }

    // Parties

    private Party party(IZUGFeRDExportableTradeParty party,
                        String role,
                        boolean seller) {
      return party(party,
                   role,
                   seller,
                   seller,
                   address(party.getStreet(),
                           party.getAdditionalAddress(),
                           party.getAdditionalAddressExtension(),
                           party.getZIP(),
                           party.getLocation(),
                           requiredCountry(party.getCountry(),
                                           seller ?
                                           "BT-40" :
                                           "BT-55",
                                           named(role,
                                                 party))));
    }

    /**
     * @param severalLocal true if the party may have several identifiers without scheme: the seller and,
     *                     in EXTENDED, the item seller; Factur-X EXTENDED allows one for every other party
     * @param address      the address, or null for a party that needs none
     */
    private Party party(IZUGFeRDExportableTradeParty party,
                        String role,
                        boolean seller,
                        boolean severalLocal,
                        Address address) {
      var builder = Party.create()
                         .name(party.getName())
                         .address(address)
                         .vatId(party.getVATID());
      String name    = named(role,
                             party);
      String subject = "the " + name;
      unsupported(party,
                  IZUGFeRDExportableTradeParty.class,
                  subject);
      if (seller) {
        builder.taxId(party.getTaxID())
               .additionalLegalInformation(party.getDescription());
      } else {
        lost("IZUGFeRDExportableTradeParty.getTaxID",
             party.getTaxID(),
             subject,
             "EN 16931 has a tax number for the seller only, not for the " + name);
        lost("IZUGFeRDExportableTradeParty.getDescription",
             party.getDescription(),
             subject,
             "EN 16931 has additional legal information for the seller only, not for the " + name);
      }
      var     identifiers = identifiers(party,
                                        subject);
      boolean several     = seller || extended;
      if (several && !identifiers.complete()
                                 .isEmpty()) {
        allIdentifiers(builder,
                       identifiers.complete(),
                       severalLocal ?
                       null :
                       localIdentifier(identifiers.complete(),
                                       party.getID()),
                       name);
      } else if (identifiers.single() != null) {
        builder.identifier(identifiers.single()
                                      .id(),
                           identifiers.single()
                                      .schemeId());
      } else if (party.getGlobalID() != null) {
        String  local  = party.getID();
        boolean second = local != null && !local.equals(party.getGlobalID());
        if (second && several) {
          // The seller identifier (BT-29) is repeatable; EXTENDED keeps several identifiers of
          // every party.
          builder.identifier(local)
                 .addAdditionalIdentifier(new PartyIdentifier(party.getGlobalID(),
                                                              party.getGlobalIDScheme()));
        } else {
          builder.identifier(party.getGlobalID(),
                             party.getGlobalIDScheme());
          lost("IZUGFeRDExportableTradeParty.getID",
               second ?
               local :
               null,
               subject,
               "EN 16931 has one identifier of the " + name + ", the global identifier; a second one needs the profile EXTENDED");
        }
      } else {
        builder.identifier(party.getID());
      }
      if (!several || identifiers.complete()
                                 .isEmpty()) {
        furtherIdentifiers(identifiers,
                           subject,
                           several ?
                           "getID or getGlobalID of the " + name + " states another identifier than getIdentifiers, which Mustang does not change with them; the identifiers of getID and getGlobalID are used, as in Mustang's export" :
                           "EN 16931 has one identifier of the " + name + "; a further one needs the profile EXTENDED");
      }
      if (party.getUriUniversalCommunicationID() != null) {
        builder.electronicAddress(new ElectronicAddress(party.getUriUniversalCommunicationID(),
                                                        party.getUriUniversalCommunicationIDScheme()));
      }
      ExtendedContact extendedContact = null;
      var             contact         = party.getContact();
      if (contact != null) {
        unsupported(contact,
                    IZUGFeRDExportableContact.class,
                    "the contact of the " + name);
        String owner = contactName(contact,
                                   subject);
        if (contact.getFax() != null && extended) {
          extendedContact = new ExtendedContact(contact.getName(),
                                                null,
                                                null,
                                                contact.getPhone(),
                                                contact.getFax(),
                                                contact.getEMail());
        } else {
          lost("IZUGFeRDExportableContact.getFax",
               contact.getFax(),
               owner,
               "the fax number of the " + name + " needs the profile EXTENDED");
          builder.contact(new Contact(contact.getName(),
                                      contact.getPhone(),
                                      contact.getEMail()));
        }
        contactDetails(contact,
                       owner);
      }
      if (extendedContact != null) {
        builder.extended(new PartyExtension(null,
                                            null,
                                            extendedContact));
      }
      var legal = party.getLegalOrganisation();
      if (legal != null) {
        unsupported(legal,
                    IZUGFeRDLegalOrganisation.class,
                    "the legal organisation of the " + name);
        if (legal.getSchemedID() != null) {
          builder.legalRegistrationId(legal.getSchemedID()
                                           .getID(),
                                      legal.getSchemedID()
                                           .getScheme());
        }
        builder.tradingName(legal.getTradingBusinessName());
      }
      return builder.build();
    }

    /**
     * The identifiers that {@code TradeParty.getIdentifiers} of a Mustang version after
     * {@value MustangGetters#RELEASE} states.
     *
     * @param complete all of them in the order of the invoice; empty if there are none, or if getID or
     *                 getGlobalID states an identifier that is not among them
     * @param single   the identifier for a target that has only one, if neither getID nor getGlobalID
     *                 states any; otherwise null, and the target takes theirs
     * @param further  those that neither getID, getGlobalID, nor {@code single} states
     */
    private record Identifiers(List<PartyIdentifier> complete, PartyIdentifier single, List<PartyIdentifier> further) {
    }

    /**
     * Reads {@code TradeParty.getIdentifiers}, which is not part of the export interfaces. Mustang's
     * import fills the list with every identifier of the party; getID and getGlobalID return only the
     * last one without and with scheme, and their setters do not change the list.
     */
    private Identifiers identifiers(IZUGFeRDExportableTradeParty party,
                                    String subject) {
      List<?> list = party instanceof TradeParty ?
                     newer(party,
                           TradeParty.class,
                           "getIdentifiers",
                           List.class,
                           subject) :
                     null;
      var complete = new ArrayList<PartyIdentifier>();
      if (list != null) {
        for (Object entry : list) {
          if (!(entry instanceof SchemedID identifier)) {
            lost("TradeParty.getIdentifiers",
                 entry,
                 subject,
                 "the adapter does not know the type of this entry");
            continue;
          }
          if (hasValue(identifier.getID())) {
            complete.add(identifier(identifier.getID(),
                                    identifier.getScheme()));
          } else if (hasValue(identifier.getScheme())) {
            lost("TradeParty.getIdentifiers",
                 identifier.getScheme(),
                 subject,
                 "an entry has a scheme, but no identifier");
          }
        }
      }
      String  local   = party.getID();
      String  global  = party.getGlobalID();
      var     further = new ArrayList<>(complete);
      boolean agrees  = true;
      if (hasValue(global)) {
        agrees = further.remove(identifier(global,
                                           party.getGlobalIDScheme()));
      }
      if (hasValue(local)) {
        // The same value in both getters is one identifier.
        agrees &= further.remove(identifier(local,
                                            null)) || local.equals(global);
      }
      PartyIdentifier single = null;
      if (!hasValue(local) && !hasValue(global) && !further.isEmpty()) {
        // As the getters would state it: the last one with scheme, otherwise the last one.
        single = further.reversed()
                        .stream()
                        .filter(identifier -> identifier.schemeId() != null)
                        .findFirst()
                        .orElse(further.getLast());
        further.remove(single);
      }
      return new Identifiers(agrees ?
                             complete :
                             List.of(),
                             single,
                             further);
    }

    private static PartyIdentifier identifier(String id,
                                              String scheme) {
      return new PartyIdentifier(id,
                                 hasValue(scheme) ?
                                 scheme :
                                 null);
    }

    /**
     * The identifier without scheme that a party keeps if it may have only one: that of getID, otherwise
     * the last one, or null.
     */
    private static PartyIdentifier localIdentifier(List<PartyIdentifier> identifiers,
                                                   String id) {
      var local = identifiers.stream()
                             .filter(identifier -> identifier.schemeId() == null)
                             .toList();
      return local.stream()
                  .filter(identifier -> identifier.id()
                                                  .equals(id))
                  .findFirst()
                  .orElse(local.isEmpty() ?
                          null :
                          local.getLast());
    }

    /**
     * Maps the identifiers in the order of the invoice, as reading the invoice with Paniolo does. An
     * identifier with the scheme SEPA is the creditor identifier (BT-90) and none of the party.
     *
     * @param onlyLocal the only identifier without scheme to map, the others are reported; null to map
     *                  all of them
     */
    private void allIdentifiers(Party.Builder builder,
                                List<PartyIdentifier> identifiers,
                                PartyIdentifier onlyLocal,
                                String name) {
      String subject = "the " + name;
      var    mapped  = new ArrayList<PartyIdentifier>();
      for (var identifier : identifiers) {
        if ("SEPA".equals(identifier.schemeId())) {
          if (!identifier.id()
                         .equals(t.getCreditorReferenceID())) {
            lost("TradeParty.getIdentifiers",
                 text(identifier),
                 subject,
                 "the scheme SEPA marks the creditor identifier (BT-90), which getCreditorReferenceID does not state");
          }
        } else if (onlyLocal != null && identifier.schemeId() == null && (!identifier.equals(onlyLocal) || mapped.contains(onlyLocal))) {
          lost("TradeParty.getIdentifiers",
               text(identifier),
               subject,
               "Factur-X EXTENDED has one identifier without scheme of the " + name);
        } else {
          mapped.add(identifier);
        }
      }
      if (!mapped.isEmpty()) {
        builder.identifier(mapped.getFirst()
                                 .id(),
                           mapped.getFirst()
                                 .schemeId());
        mapped.subList(1,
                       mapped.size())
              .forEach(builder::addAdditionalIdentifier);
      }
    }

    private void furtherIdentifiers(Identifiers identifiers,
                                    String subject,
                                    String reason) {
      for (var identifier : identifiers.further()) {
        lost("TradeParty.getIdentifiers",
             text(identifier),
             subject,
             reason);
      }
    }

    private static String text(PartyIdentifier identifier) {
      return identifier.schemeId() == null ?
             identifier.id() :
             identifier.id() + " (scheme " + identifier.schemeId() + ")";
    }

    /**
     * The seller of implementations that still use the {@code getOwn...} getters.
     */
    private Party legacySeller() {
      return Party.create()
                  .name(t.getOwnOrganisationName())
                  .address(address(t.getOwnStreet(),
                                   null,
                                   null,
                                   t.getOwnZIP(),
                                   t.getOwnLocation(),
                                   requiredCountry(t.getOwnCountry(),
                                                   "BT-40",
                                                   t.getOwnOrganisationName() == null ?
                                                   "seller" :
                                                   "seller " + t.getOwnOrganisationName())))
                  .vatId(t.getOwnVATID())
                  .taxId(t.getOwnTaxID())
                  .identifier(t.getOwnForeignOrganisationID())
                  .build();
    }

    private Payee payee(IZUGFeRDExportableTradeParty party) {
      unsupported(party,
                  IZUGFeRDExportableTradeParty.class,
                  "the payee " + party.getName());
      var  legal  = party.getLegalOrganisation();
      var  schemed = legal == null ?
                     null :
                     legal.getSchemedID();
      boolean global = party.getGlobalID() != null;
      var mapped = new HashSet<>(Set.of("getName",
                                        "getSchemedID"));
      mapped.addAll(global ?
                    Set.of("getGlobalID",
                           "getGlobalIDScheme") :
                    Set.of("getID"));
      if (global && party.getGlobalID()
                         .equals(party.getID())) {
        mapped.add("getID");
      }
      String subject = "the payee " + party.getName();
      String reason  = "EN 16931 keeps name, one identifier, and legal registration of the payee " + party.getName() + " only";
      unmapped(party,
               subject,
               reason,
               mapped);
      var identifiers = identifiers(party,
                                    subject);
      var single      = identifiers.single();
      furtherIdentifiers(identifiers,
                         subject,
                         reason);
      return Payee.create()
                  .name(party.getName())
                  .identifier(single != null ?
                              single.id() :
                              global ?
                              party.getGlobalID() :
                              party.getID(),
                              single != null ?
                              single.schemeId() :
                              global ?
                              party.getGlobalIDScheme() :
                              null)
                  .legalRegistrationId(schemed == null ?
                                       null :
                                       schemed.getID(),
                                       schemed == null ?
                                       null :
                                       schemed.getScheme())
                  .build();
    }

    private SellerTaxRepresentativeParty taxRepresentative(IZUGFeRDExportableTradeParty party) {
      unsupported(party,
                  IZUGFeRDExportableTradeParty.class,
                  "the tax representative " + party.getName());
      String subject = "the tax representative " + party.getName();
      String reason  = "EN 16931 keeps name, VAT ID, and address of the tax representative " + party.getName() + " only";
      unmapped(party,
               subject,
               reason,
               Set.of("getName",
                      "getVATID",
                      "getStreet",
                      "getAdditionalAddress",
                      "getAdditionalAddressExtension",
                      "getZIP",
                      "getLocation",
                      "getCountry"));
      var identifiers = identifiers(party,
                                    subject);
      if (identifiers.single() != null) {
        lost("TradeParty.getIdentifiers",
             text(identifiers.single()),
             subject,
             reason);
      }
      furtherIdentifiers(identifiers,
                         subject,
                         reason);
      return SellerTaxRepresentativeParty.create()
                                         .name(party.getName())
                                         .vatId(party.getVATID())
                                         .address(address(party.getStreet(),
                                                          party.getAdditionalAddress(),
                                                          party.getAdditionalAddressExtension(),
                                                          party.getZIP(),
                                                          party.getLocation(),
                                                          requiredCountry(party.getCountry(),
                                                                          "BT-69",
                                                                          named("tax representative",
                                                                                party))))
                                         .build();
    }

    /**
     * The delivery (BG-13), or null if the invoice has neither a delivery date nor a ship-to party,
     * e.g. for services billed for a period. Mustang's UBL import creates a ship-to party for every
     * delivery, also without any value if only the delivery date is stated.
     */
    private DeliveryInformation delivery() {
      var builder = DeliveryInformation.create()
                                       .actualDeliveryDate(date(t.getDeliveryDate()));
      var shipTo  = t.getDeliveryAddress();
      if (shipTo != null) {
        unsupported(shipTo,
                    IZUGFeRDExportableTradeParty.class,
                    "the ship-to party " + shipTo.getName());
        String subject     = "the ship-to party " + shipTo.getName();
        String reason      = "EN 16931 keeps name, location identifier, and address of the ship-to party " + shipTo.getName() + " only";
        var    identifiers = identifiers(shipTo,
                                         subject);
        var    single      = identifiers.single();
        String locationId  = single != null ?
                             single.id() :
                             shipTo.getGlobalID() != null ?
                             shipTo.getGlobalID() :
                             shipTo.getID();
        String schemeId    = single != null ?
                             single.schemeId() :
                             shipTo.getGlobalID() != null ?
                             shipTo.getGlobalIDScheme() :
                             null;
        Address address    = optionalAddress("IZUGFeRDExportableTradeParty.get",
                                             "the address of the ship-to party",
                                             shipTo.getStreet(),
                                             shipTo.getAdditionalAddress(),
                                             shipTo.getAdditionalAddressExtension(),
                                             shipTo.getZIP(),
                                             shipTo.getLocation(),
                                             shipTo.getCountry());
        builder.partyName(shipTo.getName())
               .locationId(locationId,
                           schemeId)
               .address(address);
        var mapped = new HashSet<>(Set.of("getName",
                                          "getStreet",
                                          "getAdditionalAddress",
                                          "getAdditionalAddressExtension",
                                          "getZIP",
                                          "getLocation",
                                          "getCountry",
                                          shipTo.getGlobalID() != null ?
                                          "getGlobalID" :
                                          "getID"));
        if (shipTo.getGlobalID() != null) {
          mapped.add("getGlobalIDScheme");
          if (shipTo.getGlobalID()
                    .equals(shipTo.getID())) {
            mapped.add("getID");
          }
        }
        unmapped(shipTo,
                 subject,
                 reason,
                 mapped);
        furtherIdentifiers(identifiers,
                           subject,
                           reason);
        if (t.getDeliveryDate() == null && shipTo.getName() == null && locationId == null && address == null) {
          return null;
        }
      } else if (t.getShipToOrganisationName() != null || t.getShipToStreet() != null) {
        builder.partyName(t.getShipToOrganisationName())
               .locationId(t.getShipToOrganisationID())
               .address(optionalAddress("IExportableTransaction.getShipTo",
                                        "the address of the ship-to party",
                                        t.getShipToStreet(),
                                        null,
                                        null,
                                        t.getShipToZIP(),
                                        t.getShipToLocation(),
                                        t.getShipToCountry()));
        if (t.getDeliveryDate() == null && t.getShipToOrganisationName() == null && t.getShipToOrganisationID() == null && t.getShipToCountry() == null) {
          return null;
        }
      } else {
        String reason = "a ship-to party needs a name or a street";
        lost("IExportableTransaction.getShipToOrganisationID",
             t.getShipToOrganisationID(),
             reason);
        lost("IExportableTransaction.getShipToZIP",
             t.getShipToZIP(),
             reason);
        lost("IExportableTransaction.getShipToLocation",
             t.getShipToLocation(),
             reason);
        lost("IExportableTransaction.getShipToCountry",
             t.getShipToCountry(),
             reason);
        if (t.getDeliveryDate() == null) {
          return null;
        }
      }
      return builder.build();
    }

    /**
     * The address of a party that needs none, e.g. the deliver-to address (BG-15), or null without
     * country, which every address needs. The other values of an address without country are reported.
     */
    private Address optionalAddress(String getters,
                                    String subject,
                                    String street,
                                    String additionalStreet,
                                    String additionalLine,
                                    String postalCode,
                                    String city,
                                    String country) {
      if (country != null) {
        return address(street,
                       additionalStreet,
                       additionalLine,
                       postalCode,
                       city,
                       country);
      }
      String reason = "an address needs a country, e.g. BT-80 of the deliver-to address";
      lost(getters + "Street",
           street,
           subject,
           reason);
      lost(getters + "AdditionalAddress",
           additionalStreet,
           subject,
           reason);
      lost(getters + "AdditionalAddressExtension",
           additionalLine,
           subject,
           reason);
      lost(getters + "ZIP",
           postalCode,
           subject,
           reason);
      lost(getters + "Location",
           city,
           subject,
           reason);
      return null;
    }

    private static Address address(String street,
                                   String additionalStreet,
                                   String additionalLine,
                                   String postalCode,
                                   String city,
                                   String country) {
      return Address.create()
                    .street(street)
                    .additionalStreet(additionalStreet)
                    .additionalLine(additionalLine)
                    .postalCode(postalCode)
                    .city(city)
                    .country(Country.of(country))
                    .build();
    }

    /**
     * The country of a party whose address EN 16931 requires: seller, buyer, and tax representative.
     */
    private static String requiredCountry(String country,
                                          String term,
                                          String party) {
      if (country == null) {
        throw new IllegalArgumentException("The country (" + term + ") of the " + party + " is missing; EN 16931 requires it");
      }
      return country;
    }

    // Lines

    private InvoiceLine line(IZUGFeRDExportableItem item,
                             int position) {
      var    product   = item.getProduct();
      // Mustang numbers lines without identifier by position.
      String id        = item.getId() != null ?
                         item.getId() :
                         String.valueOf(position);
      String name      = "line " + id;
      var    calculated = new LineCalculator(item);
      BigDecimal basis = item.getBasisQuantity() == null || item.getBasisQuantity()
                                                                .signum() == 0 ?
                         BigDecimal.ONE :
                         item.getBasisQuantity();
      var builder = InvoiceLine.create()
                               .id(id)
                               .name(product.getName())
                               .description(product.getDescription())
                               .quantity(item.getQuantity())
                               .unitCode(product.getUnit() == null ?
                                         null :
                                         UnitCode.of(product.getUnit()))
                               .netUnitPrice(price(calculated.getPrice()))
                               .priceBaseQuantity(basis)
                               .tax(lineTax(item,
                                            product,
                                            name))
                               .sellerItemId(product.getSellerAssignedID())
                               .buyerItemId(product.getBuyerAssignedID())
                               .orderLineReference(orderLine(item))
                               .buyerAccountingReference(item.getAccountingReference());
      if (item.getLineTotalAmount() != null) {
        builder.netAmount(item.getLineTotalAmount());
      }
      if (product.getGlobalID() != null) {
        builder.standardItemId(product.getGlobalID(),
                               product.getGlobalIDScheme());
      }
      if (product.getCountryOfOrigin() != null) {
        builder.originCountry(Country.of(product.getCountryOfOrigin()));
      }
      if (product.getAttributes() != null) {
        product.getAttributes()
               .forEach(builder::addAttribute);
      }
      unsupported(item,
                  IZUGFeRDExportableItem.class,
                  name);
      unsupported(product,
                  IZUGFeRDExportableProduct.class,
                  "the product of " + name);
      var lineExtension = LineExtension.create();
      // Mustang after 2.26.0: the manufacturer's or industry item identifier.
      String industryId = newer(product,
                                IZUGFeRDExportableProduct.class,
                                "getIndustryAssignedID",
                                String.class,
                                "the product of " + name);
      onlyExtended("IZUGFeRDExportableProduct.getIndustryAssignedID",
                   industryId,
                   "the industry item identifier of " + name,
                   () -> lineExtension.industryItemId(industryId));
      prices(item,
             calculated,
             builder,
             lineExtension,
             name);
      for (var classification : list(product.getClassifications())) {
        var    code      = classification.getClassCode();
        String className = classification.getClassName();
        if (className != null && !extended) {
          lost("IDesignatedProductClassification.getClassName",
               className,
               "the class name of the classification of " + name + " needs the profile EXTENDED");
          className = null;
        }
        builder.addClassification(new ItemClassification(code.getCode(),
                                                         code.getListID(),
                                                         code.getListVersionID(),
                                                         className));
      }
      for (var characteristic : list(product.getCharacteristics())) {
        var type = characteristic.getTypeCode();
        if (type == null && characteristic.getValueMeasure() == null) {
          builder.addAttribute(characteristic.getDescription(),
                               characteristic.getValue());
        } else {
          onlyExtended("IZUGFeRDExportableProduct.getCharacteristics",
                       characteristic.getDescription(),
                       "the characteristic " + characteristic.getDescription() + " of " + name + " with type code or measure",
                       () -> lineExtension.addCharacteristic(new ProductCharacteristic(type == null ?
                                                                                      null :
                                                                                      type.getCode(),
                                                                                      characteristic.getDescription(),
                                                                                      characteristic.getValue(),
                                                                                      characteristic.getValueMeasure(),
                                                                                      characteristic.getUnitCode() == null ?
                                                                                      null :
                                                                                      UnitCode.of(characteristic.getUnitCode()))));
        }
      }
      for (var instance : list(product.getIndividualTradeProductInstances())) {
        String batch  = instance.getBatchID() == null ?
                        null :
                        instance.getBatchID()
                                .getID();
        String serial = instance.getSupplierAssignedSerialID() == null ?
                        null :
                        instance.getSupplierAssignedSerialID()
                                .getID();
        onlyExtended("IZUGFeRDExportableProduct.getIndividualTradeProductInstances",
                     firstOf(batch,
                             serial),
                     "the product instances of " + name,
                     () -> lineExtension.addInstance(new ProductInstance(batch,
                                                                         serial)));
      }
      lineNotes(item,
                builder,
                lineExtension,
                name);
      if (item.getDetailedDeliveryPeriodFrom() != null || item.getDetailedDeliveryPeriodTo() != null) {
        builder.period(new InvoicePeriod(date(item.getDetailedDeliveryPeriodFrom()),
                                         date(item.getDetailedDeliveryPeriodTo())));
      }
      // Line allowances and charges refer to price / base quantity x quantity, as in Mustang.
      IAbsoluteValueProvider line = new IAbsoluteValueProvider() {
        @Override
        public BigDecimal getValue() {
          return item.getPrice()
                     .divide(basis,
                             18,
                             RoundingMode.HALF_UP);
        }

        @Override
        public BigDecimal getQuantity() {
          return item.getQuantity();
        }
      };
      for (var adjustment : concat(item.getItemAllowances(),
                                   item.getItemCharges())) {
        unsupported(adjustment,
                    IZUGFeRDAllowanceCharge.class,
                    "a line allowance or charge of " + name);
        BigDecimal base = adjustment.getBasisAmount();
        if (base == null && adjustment.getPercent() != null) {
          base = line.getValue()
                     .multiply(line.getQuantity())
                     .setScale(2,
                               RoundingMode.HALF_UP);
        }
        lost("IZUGFeRDAllowanceCharge.getCategoryCode",
             adjustment.getCategoryCode() != null && !adjustment.getCategoryCode()
                                                                .equals(product.getTaxCategoryCode()) ?
             adjustment.getCategoryCode() :
             null,
             "a line allowance or charge of " + name + " takes the VAT category of its line");
        builder.addAdjustment(new LineAdjustment(adjustment.isCharge(),
                                                 adjustment.getTotalAmount(line)
                                                           .setScale(2,
                                                                     RoundingMode.HALF_UP),
                                                 base,
                                                 adjustment.getPercent(),
                                                 adjustment.getReason(),
                                                 adjustment.getReasonCode()));
      }
      lineReferences(item,
                     lineExtension,
                     name);
      hierarchy(item,
                lineExtension,
                name);
      if (extended) {
        builder.extended(lineExtension.build());
      }
      return builder.build();
    }

    /**
     * Gross price, price discount (BT-147), and net price as Mustang calculates them; in EXTENDED
     * every price allowance and charge is kept.
     */
    private void prices(IZUGFeRDExportableItem item,
                        LineCalculator calculated,
                        InvoiceLine.Builder builder,
                        LineExtension.Builder lineExtension,
                        String name) {
      var product = item.getProduct();
      // Price allowances and charges refer to the price of one base quantity, as in Mustang.
      IAbsoluteValueProvider unit = new IAbsoluteValueProvider() {
        @Override
        public BigDecimal getValue() {
          return item.getPrice();
        }

        @Override
        public BigDecimal getQuantity() {
          return BigDecimal.ONE;
        }
      };
      var adjustments = concat(product.getAllowances(),
                               product.getCharges());
      if (adjustments.isEmpty()) {
        return;
      }
      // EN 16931 has one price discount: several allowances, or details of one, are summed up.
      boolean summed = adjustments.size() > 1 || adjustments.stream()
                                                            .anyMatch(adjustment -> adjustment.getReason() != null || adjustment.getReasonCode() != null || adjustment.getPercent() != null);
      BigDecimal discount    = BigDecimal.ZERO;
      boolean    charges     = false;
      int        allowanceNo = 0;
      int        chargeNo    = 0;
      var        parts       = new ArrayList<GrossPriceAdjustment>();
      for (var adjustment : adjustments) {
        unsupported(adjustment,
                    IZUGFeRDAllowanceCharge.class,
                    "a price allowance or charge of " + name);
        BigDecimal amount  = price(adjustment.getTotalAmount(unit));
        String     subject = adjustment.isCharge() ?
                             "the price charge " + ++chargeNo + " of " + name :
                             "the price allowance " + ++allowanceNo + " of " + name;
        if (adjustment.isCharge()) {
          charges = true;
          if (extended) {
            discount = discount.subtract(amount);
            parts.add(new GrossPriceAdjustment(true,
                                               amount,
                                               adjustment.getReasonCode(),
                                               adjustment.getReason()));
          } else {
            lost("IZUGFeRDExportableProduct.getCharges",
                 amount,
                 subject,
                 "EN 16931 has no charge on the gross price: the charge " + amount.toPlainString() + " of " + name + " is part of the net price");
          }
        } else {
          discount = discount.add(amount);
          if (extended) {
            parts.add(new GrossPriceAdjustment(false,
                                               amount,
                                               adjustment.getReasonCode(),
                                               adjustment.getReason()));
          } else if (summed) {
            lost("IZUGFeRDExportableProduct.getAllowances",
                 amount,
                 subject,
                 "EN 16931 has one price discount: the price allowances of " + name + " are summed up, their amounts, reasons, and percentages need the profile EXTENDED");
          }
        }
        if (extended) {
          lost("IZUGFeRDAllowanceCharge.getPercent",
               adjustment.getPercent(),
               subject,
               "the gross price adjustments of EXTENDED have no percentage: " + subject + " keeps its calculated amount " + amount.toPlainString() + " only");
        } else if (adjustment.isCharge() || summed) {
          String reason = "EN 16931 has no reason or percentage of " + subject + ", which needs the profile EXTENDED";
          lost("IZUGFeRDAllowanceCharge.getReason",
               adjustment.getReason(),
               subject,
               reason);
          lost("IZUGFeRDAllowanceCharge.getReasonCode",
               adjustment.getReasonCode(),
               subject,
               reason);
          lost("IZUGFeRDAllowanceCharge.getPercent",
               adjustment.getPercent(),
               subject,
               reason);
        }
      }
      // A single allowance without reason is the plain price discount (BT-147), as when reading.
      boolean plain = parts.size() == 1 && !parts.getFirst()
                                                .charge() && parts.getFirst()
                                                                  .reason() == null && parts.getFirst()
                                                                                            .reasonCode() == null;
      if (!plain) {
        parts.forEach(lineExtension::addPriceAdjustment);
      }
      if (!extended && discount.signum() == 0) {
        return;
      }
      if (!extended && charges) {
        // The gross price is the net price plus the discount (BT-148 = BT-146 + BT-147).
        builder.grossPrice(price(calculated.getPrice()
                                           .add(discount)))
               .priceDiscount(discount);
        return;
      }
      builder.grossPrice(item.getPrice())
             .priceDiscount(discount);
    }

    /**
     * A price as exact as Mustang calculates it (up to 18 decimals), without trailing zeros, at
     * least in cents.
     */
    private static BigDecimal price(BigDecimal value) {
      BigDecimal exact = value.stripTrailingZeros();
      return exact.scale() < 2 ?
             exact.setScale(2) :
             exact;
    }

    private void lineNotes(IZUGFeRDExportableItem item,
                           InvoiceLine.Builder builder,
                           LineExtension.Builder lineExtension,
                           String name) {
      var texts = new ArrayList<>(list(item.getNotes()));
      var coded = new ArrayList<IncludedNote>();
      for (IncludedNote note : list(item.getNotesWithSubjectCode())) {
        texts.add(note.getContent());
        if (note.getSubjectCode() != null) {
          coded.add(note);
        }
      }
      if (texts.isEmpty()) {
        return;
      }
      // EN 16931 has one line note (BT-127), EXTENDED one subject code for it.
      builder.note(String.join("\n",
                               texts));
      // The code belongs to the joined note only if every text has it.
      boolean single = coded.size() == texts.size() && coded.stream()
                                                            .map(IncludedNote::getSubjectCode)
                                                            .distinct()
                                                            .count() == 1;
      if (single) {
        String subjectCode = coded.getFirst()
                                  .getSubjectCode()
                                  .name();
        onlyExtended("IZUGFeRDExportableItem.getNotesWithSubjectCode",
                     subjectCode,
                     "the subject code of the note of " + name,
                     () -> lineExtension.noteSubjectCode(subjectCode));
        return;
      }
      for (IncludedNote note : coded) {
        lost("IZUGFeRDExportableItem.getNotesWithSubjectCode",
             note.getSubjectCode()
                 .name(),
             "the note \"" + note.getContent() + "\" of " + name,
             "the notes of " + name + " are joined into one line note, which has one subject code for its whole text");
      }
    }

    private void lineReferences(IZUGFeRDExportableItem item,
                                LineExtension.Builder lineExtension,
                                String name) {
      onlyExtended("IZUGFeRDExportableItem.getSellerOrderReferencedDocument",
                   reference(item.getSellerOrderReferencedDocument()),
                   "the seller order of " + name,
                   () -> lineExtension.sellerOrderReference(reference(item.getSellerOrderReferencedDocument())));
      onlyExtended("IZUGFeRDExportableItem.getContractReferencedDocument",
                   reference(item.getContractReferencedDocument()),
                   "the contract of " + name,
                   () -> lineExtension.contractReference(reference(item.getContractReferencedDocument())));
      onlyExtended("IZUGFeRDExportableItem.getDespatchAdviceReferencedDocument",
                   reference(item.getDespatchAdviceReferencedDocument()),
                   "the despatch advice of " + name,
                   () -> lineExtension.despatchAdviceReference(reference(item.getDespatchAdviceReferencedDocument())));
      DocumentReference deliveryNote = reference(item.getDeliveryNoteReferencedDocument());
      if (deliveryNote == null && item.getDeliveryNoteReferencedDocumentID() != null) {
        deliveryNote = new DocumentReference(item.getDeliveryNoteReferencedDocumentID(),
                                             item.getDeliveryNoteReferencedDocumentLineID(),
                                             date(item.getDeliveryNoteReferencedDocumentDate()));
      }
      DocumentReference note = deliveryNote;
      onlyExtended("IZUGFeRDExportableItem.getDeliveryNoteReferencedDocument",
                   note,
                   "the delivery note of " + name,
                   () -> lineExtension.deliveryNoteReference(note));
      for (var reference : concat(item.getAdditionalReferences(),
                                  item.getReferencedDocuments())) {
        onlyExtended("IZUGFeRDExportableItem.getAdditionalReferences",
                     reference.getIssuerAssignedID(),
                     "the referenced document " + reference.getIssuerAssignedID() + " of " + name,
                     () -> lineExtension.addAdditionalReference(new TypedDocumentReference(reference.getIssuerAssignedID(),
                                                                                           reference.getTypeCode(),
                                                                                           reference.getReferenceTypeCode())));
      }
      var lineSeller = item.getLineSeller();
      onlyExtended("IZUGFeRDExportableItem.getLineSeller",
                   lineSeller,
                   "the item seller of " + name,
                   () -> lineExtension.itemSeller(extendedParty(lineSeller,
                                                                "item seller of " + name,
                                                                true)));
      // Mustang after 2.27.0: the ship-to party of the line.
      var lineShipTo = newer(item,
                             IZUGFeRDExportableItem.class,
                             "getLineShipTo",
                             IZUGFeRDExportableTradeParty.class,
                             name);
      onlyExtended("IZUGFeRDExportableItem.getLineShipTo",
                   lineShipTo,
                   "the ship-to party of " + name,
                   () -> lineExtension.shipTo(extendedParty(lineShipTo,
                                                            "ship-to party of " + name)));
    }

    /**
     * A further party of the profile EXTENDED, e.g. the invoicer or the ship-to party of a line, or null
     * if it has neither a name nor an identifier; its other values are reported then. Other than seller
     * and buyer it needs no address, and nothing is taken from another party.
     */
    private Party extendedParty(IZUGFeRDExportableTradeParty party,
                                String role) {
      return extendedParty(party,
                           role,
                           false);
    }

    private Party extendedParty(IZUGFeRDExportableTradeParty party,
                                String role,
                                boolean severalLocal) {
      String  subject = "the " + named(role,
                                       party);
      var     legal   = party.getLegalOrganisation();
      boolean legalId = legal != null && legal.getSchemedID() != null && legal.getSchemedID()
                                                                              .getID() != null;
      if (party.getName() == null && party.getID() == null && party.getGlobalID() == null && !legalId && identifiers(party,
                                                                                                                     subject).complete()
                                                                                                                             .isEmpty()) {
        unsupported(party,
                    IZUGFeRDExportableTradeParty.class,
                    subject);
        unmapped(party,
                 subject,
                 subject + " needs a name or an identifier",
                 Set.of());
        return null;
      }
      return party(party,
                   role,
                   false,
                   severalLocal,
                   optionalAddress("IZUGFeRDExportableTradeParty.get",
                                   "the address of " + subject,
                                   party.getStreet(),
                                   party.getAdditionalAddress(),
                                   party.getAdditionalAddressExtension(),
                                   party.getZIP(),
                                   party.getLocation(),
                                   party.getCountry()));
    }

    private static String named(String role,
                                IZUGFeRDExportableTradeParty party) {
      return party.getName() == null ?
             role :
             role + " " + party.getName();
    }

    private void hierarchy(IZUGFeRDExportableItem item,
                           LineExtension.Builder lineExtension,
                           String name) {
      LineSubtype result = subtype(item);
      onlyExtended("IZUGFeRDExportableItem.getParentLineID",
                   firstOf(item.getParentLineID(),
                           result),
                   "the line hierarchy of " + name + " (XRechnung sub-lines are nested lines instead)",
                   () -> lineExtension.parentLineId(item.getParentLineID())
                                      .subtype(result));
    }

    private static LineSubtype subtype(IZUGFeRDExportableItem item) {
      String code = item.getLineStatusReasonCode();
      if (code != null) {
        return LineSubtype.valueOf(code);
      }
      return item.isCalculationRelevant() ?
             null :
             LineSubtype.INFORMATION;
    }

    private String orderLine(IZUGFeRDExportableItem item) {
      if (item.getBuyerOrderReferencedDocumentLineID() != null) {
        return item.getBuyerOrderReferencedDocumentLineID();
      }
      var order = item.getBuyerOrderReferencedDocument();
      return order == null ?
             null :
             order.getLineID();
    }

    // Allowances, charges, payment

    private DocumentAdjustment adjustment(IZUGFeRDAllowanceCharge adjustment) {
      unsupported(adjustment,
                  IZUGFeRDAllowanceCharge.class,
                  "the document allowance or charge " + adjustment.getReason());
      var builder = DocumentAdjustment.create()
                                      .charge(adjustment.isCharge())
                                      .amount(adjustment.getTotalAmount(calculator())
                                                        .setScale(2,
                                                                  RoundingMode.HALF_UP))
                                      .baseAmount(adjustment.getBasisAmount())
                                      .percentage(adjustment.getBasisAmount() == null ?
                                                  null :
                                                  adjustment.getPercent())
                                      .reason(adjustment.getReason())
                                      .reasonCode(adjustment.getReasonCode())
                                      .tax(tax(adjustment.getCategoryCode(),
                                               adjustment.getTaxPercent(),
                                               adjustment.getTaxExemptionReason(),
                                               adjustment.getTaxExemptionReasonCode()));
      var    built   = builder.build();
      String subject = "the document " + (adjustment.isCharge() ?
                                          "charge " :
                                          "allowance ") + (adjustment.getReason() == null ?
                                                           built.amount()
                                                                .toPlainString() :
                                                           adjustment.getReason());
      // EN 16931 states a percentage with its base amount only (BR-CO-21); no base is invented.
      lost("IZUGFeRDAllowanceCharge.getPercent",
           adjustment.getBasisAmount() == null ?
           adjustment.getPercent() :
           null,
           subject,
           "the percentage of " + subject + " needs its base amount; the calculated amount " + built.amount()
                                                                                                   .toPlainString() + " is kept");
      if (adjustment.getSequenceNumeric() != null || adjustment.getBasisQuantity() != null) {
        if (extended) {
          builder.extended(new AdjustmentExtension(adjustment.getSequenceNumeric(),
                                                   adjustment.getBasisQuantity(),
                                                   null));
          return builder.build();
        }
        String reason = "sequence number and base quantity of " + subject + " need the profile EXTENDED";
        lost("IZUGFeRDAllowanceCharge.getSequenceNumeric",
             adjustment.getSequenceNumeric(),
             subject,
             reason);
        lost("IZUGFeRDAllowanceCharge.getBasisQuantity",
             adjustment.getBasisQuantity(),
             subject,
             reason);
      }
      return built;
    }

    private TransactionCalculator calculator() {
      if (calculator == null) {
        calculator = new TransactionCalculator(t);
      }
      return calculator;
    }

    private PaymentInstruction payment() {
      var settlements = list(t.getTradeSettlement());
      var payments    = settlements.stream()
                                   .filter(IZUGFeRDTradeSettlementPayment.class::isInstance)
                                   .map(IZUGFeRDTradeSettlementPayment.class::cast)
                                   .toList();
      var debits      = settlements.stream()
                                   .filter(IZUGFeRDTradeSettlementDebit.class::isInstance)
                                   .map(IZUGFeRDTradeSettlementDebit.class::cast)
                                   .toList();
      for (var other : settlements) {
        if (!(other instanceof IZUGFeRDTradeSettlementPayment) && !(other instanceof IZUGFeRDTradeSettlementDebit)) {
          lost("IExportableTransaction.getTradeSettlement",
               other.getClass()
                    .getSimpleName(),
               "the settlement " + other.getClass()
                                         .getSimpleName() + " has no counterpart; supported are credit transfers and direct debits");
        }
      }
      if (payments.isEmpty() && debits.isEmpty()) {
        lost("IExportableTransaction.getCreditorReferenceID",
             t.getCreditorReferenceID(),
             "a creditor identifier needs a direct debit");
        return null;
      }
      var builder = PaymentInstruction.create()
                                      .remittanceInformation(t.getPaymentReference());
      if (!payments.isEmpty() && !nextToDirectDebit(payments,
                                                    debits)) {
        var first = payments.getFirst();
        builder.meansCode(PaymentMeansCode.of(first.getPaymentMeansCode()))
               .meansText(meansText(first));
        for (var payment : payments) {
          unsupported(payment,
                      IZUGFeRDTradeSettlementPayment.class,
                      "a credit transfer");
          payeeAccount(builder,
                       payment);
          if (payment != first && !Objects.equals(payment.getPaymentMeansCode(),
                                                  first.getPaymentMeansCode())) {
            lost("IZUGFeRDTradeSettlementPayment.getPaymentMeansCode",
                 payment.getPaymentMeansCode(),
                 "EN 16931 has one payment means code per invoice; " + first.getPaymentMeansCode() + " is used");
          }
          if (payment != first && !hasPresetText(payment) && differs(meansText(payment),
                                                                     meansText(first))) {
            Object number = accountNumber(payment);
            lost(payment.getPaymentMeansInformation() != null ?
                 "IZUGFeRDTradeSettlementPayment.getPaymentMeansInformation" :
                 "IZUGFeRDTradeSettlementPayment.getOwnPaymentInfoText",
                 meansText(payment),
                 number == null ?
                 "a credit transfer" :
                 "the credit transfer account " + number,
                 "EN 16931 has one payment means text per invoice; that of the first credit transfer is used");
          }
        }
        for (var debit : debits) {
          lost("IExportableTransaction.getTradeSettlement",
               firstOf(debit.getMandate(),
                       debit.getIBAN()),
               "the invoice has a credit transfer with another payment means code; EN 16931 has one payment means per invoice, the direct debit is lost");
        }
        lost("IExportableTransaction.getCreditorReferenceID",
             t.getCreditorReferenceID(),
             "a creditor identifier needs a direct debit");
        return builder.build();
      }
      var debit = debits.getFirst();
      unsupported(debit,
                  IZUGFeRDTradeSettlementDebit.class,
                  "the direct debit");
      for (var other : debits.subList(1,
                                      debits.size())) {
        lost("IExportableTransaction.getTradeSettlement",
             firstOf(other.getMandate(),
                     other.getIBAN()),
             "EN 16931 has one direct debit per invoice; the first one is used");
      }
      for (var payment : payments) {
        sellerAccount(builder,
                      payment,
                      debit);
      }
      recipientAccounts(builder,
                        debit);
      return builder.meansCode(PaymentMeansCode.of(debit.getPaymentMeansCode()))
                    .meansText(debit.getPaymentMeansInformation())
                    .directDebit(new DirectDebit(debit.getMandate(),
                                                 t.getCreditorReferenceID(),
                                                 debit.getIBAN()))
                    .build();
    }

    /**
     * Whether the accounts of the seller are accounts of the payee (BG-17) next to the direct debit (BG-19):
     * at least one of them has the payment means code of the direct debit or none. If all state another code,
     * e.g. {@code 58}, the invoice has two payment means, and EN 16931 has one.
     */
    private static boolean nextToDirectDebit(List<IZUGFeRDTradeSettlementPayment> payments,
                                             List<IZUGFeRDTradeSettlementDebit> debits) {
      return !debits.isEmpty() && payments.stream()
                                          .anyMatch(payment -> !differs(payment.getPaymentMeansCode(),
                                                                        debits.getFirst()
                                                                              .getPaymentMeansCode()));
    }

    /**
     * Adds an account of the seller next to a direct debit as account of the payee (BG-17). A payment means
     * code (BT-81) or text (BT-82) that differs from the direct debit is reported.
     */
    private void sellerAccount(PaymentInstruction.Builder builder,
                               IZUGFeRDTradeSettlementPayment account,
                               IZUGFeRDTradeSettlementDebit debit) {
      unsupported(account,
                  IZUGFeRDTradeSettlementPayment.class,
                  "a credit transfer");
      Object number  = accountNumber(account);
      String subject = number == null ?
                       "a credit transfer" :
                       "the credit transfer account " + number;
      payeeAccount(builder,
                   account);
      if (differs(account.getPaymentMeansCode(),
                  debit.getPaymentMeansCode())) {
        lost("IZUGFeRDTradeSettlementPayment.getPaymentMeansCode",
             account.getPaymentMeansCode(),
             subject,
             "EN 16931 has one payment means code per invoice; " + debit.getPaymentMeansCode() + " of the direct debit is used");
      }
      if (!hasPresetText(account) && differs(meansText(account),
                                             debit.getPaymentMeansInformation())) {
        lost(account.getPaymentMeansInformation() != null ?
             "IZUGFeRDTradeSettlementPayment.getPaymentMeansInformation" :
             "IZUGFeRDTradeSettlementPayment.getOwnPaymentInfoText",
             meansText(account),
             subject,
             "EN 16931 has one payment means text per invoice; that of the direct debit is used");
      }
    }

    /**
     * Adds an account of the seller as account of the payee (BG-17). Without a number it is no account, and
     * its name and BIC are reported.
     */
    private void payeeAccount(PaymentInstruction.Builder builder,
                              IZUGFeRDTradeSettlementPayment account) {
      if (creditTransfer(builder,
                         account,
                         "IZUGFeRDTradeSettlementPayment")) {
        return;
      }
      String subject = "a credit transfer";
      String reason  = "an account of the payee needs an IBAN or a proprietary account number";
      lost("IZUGFeRDTradeSettlementPayment.getAccountName",
           account.getAccountName(),
           subject,
           reason);
      lost("IZUGFeRDTradeSettlementPayment.getOwnBIC",
           account.getOwnBIC(),
           subject,
           reason);
    }

    /**
     * Adds the account as account of the payee (BG-17).
     *
     * @return whether the account has a number and was added
     */
    private boolean creditTransfer(PaymentInstruction.Builder builder,
                                   IZUGFeRDTradeSettlementPayment account,
                                   String getters) {
      String proprietary = proprietaryId(account);
      if (proprietary != null && proprietary.isBlank()) {
        proprietary = null;
      }
      if (account.getOwnIBAN() != null) {
        builder.addCreditTransfer(new CreditTransfer(account.getOwnIBAN(),
                                                     account.getAccountName(),
                                                     account.getOwnBIC()));
        // An account of BG-17 is either an IBAN or a proprietary number: the IBAN wins.
        lost(getters + ".getProprietaryID",
             proprietary,
             "a credit transfer account",
             "an account of a credit transfer has either an IBAN or a proprietary account number; the IBAN is used");
        return true;
      }
      if (proprietary != null) {
        builder.addCreditTransfer(CreditTransfer.proprietary(proprietary,
                                                             account.getAccountName(),
                                                             account.getOwnBIC()));
        return true;
      }
      return false;
    }

    /**
     * Handles the accounts that Mustang's import keeps at the recipient of an invoice with a direct
     * debit. The list is not part of the export interfaces and mixes both roles: the debited account
     * (BT-91) of a CII invoice as well as an account of the payee (BG-17). Without
     * {@link Builder#recipientAccountsAsPayee(boolean)}, an account other than the debited one is
     * therefore reported and not mapped, and the same account is taken as a copy of the debited one.
     */
    private void recipientAccounts(PaymentInstruction.Builder builder,
                                   IZUGFeRDTradeSettlementDebit debit) {
      if (!(t.getRecipient() instanceof TradeParty recipient) || recipient.getBankDetails() == null) {
        return;
      }
      String subject = "a bank account of the recipient " + recipient.getName();
      String reason  = "Mustang's import keeps the debited account and accounts of the payee at the recipient without their role; only the debited account of the direct debit is used";
      for (var account : recipient.getBankDetails()) {
        if (account == null) {
          continue;
        }
        otherPaymentMeans(account,
                          debit,
                          recipient);
        if (recipientAccountsAsPayee && creditTransfer(builder,
                                                       account,
                                                       "TradeParty.getBankDetails")) {
          continue;
        }
        if (!sameAccount(account.getOwnIBAN(),
                         debit.getIBAN())) {
          lost("TradeParty.getBankDetails.getOwnIBAN",
               account.getOwnIBAN(),
               subject,
               reason);
        }
        lost("TradeParty.getBankDetails.getProprietaryID",
             proprietaryId(account),
             subject,
             reason);
        lost("TradeParty.getBankDetails.getAccountName",
             account.getAccountName(),
             subject,
             reason);
        lost("TradeParty.getBankDetails.getOwnBIC",
             account.getOwnBIC(),
             subject,
             reason);
      }
    }

    /**
     * Reports the payment means code (BT-81) and text (BT-82) of an account at the recipient that differ
     * from those of the direct debit, which the invoice states. The values that Mustang gives every new
     * {@link BankDetails} are not reported: its import leaves them if it does not read the source's.
     */
    private void otherPaymentMeans(BankDetails account,
                                   IZUGFeRDTradeSettlementDebit debit,
                                   TradeParty recipient) {
      String  code       = account.getPaymentMeansCode();
      String  text       = account.getPaymentMeansInformation();
      boolean presetText = hasPresetText(account);
      boolean presetCode = presetText && Objects.equals(code,
                                                        new BankDetails().getPaymentMeansCode());
      Object  number     = accountNumber(account);
      String  subject    = "the bank account " + (number == null ?
                                                  "" :
                                                  number + " ") + "of the recipient " + recipient.getName();
      if (!presetCode && differs(code,
                                 debit.getPaymentMeansCode())) {
        lost("TradeParty.getBankDetails.getPaymentMeansCode",
             code,
             subject,
             "EN 16931 has one payment means code per invoice; " + debit.getPaymentMeansCode() + " of the direct debit is used");
      }
      if (!presetText && differs(text,
                                 debit.getPaymentMeansInformation())) {
        lost("TradeParty.getBankDetails.getPaymentMeansInformation",
             text,
             subject,
             "EN 16931 has one payment means text per invoice; that of the direct debit is used");
      }
    }

    /**
     * Whether the payment means text is the one that Mustang gives every new {@link BankDetails}, so that
     * nobody may have stated it.
     */
    private static boolean hasPresetText(IZUGFeRDTradeSettlementPayment account) {
      return account instanceof BankDetails && Objects.equals(account.getPaymentMeansInformation(),
                                                              new BankDetails().getPaymentMeansInformation());
    }

    /**
     * The payment means text (BT-82) of a credit transfer.
     */
    private static String meansText(IZUGFeRDTradeSettlementPayment payment) {
      return payment.getPaymentMeansInformation() != null ?
             payment.getPaymentMeansInformation() :
             payment.getOwnPaymentInfoText();
    }

    private Object accountNumber(IZUGFeRDTradeSettlementPayment account) {
      return firstOf(account.getOwnIBAN(),
                     proprietaryId(account));
    }

    private String proprietaryId(IZUGFeRDTradeSettlementPayment account) {
      return newer(account,
                   IZUGFeRDTradeSettlementPayment.class,
                   "getProprietaryID",
                   String.class,
                   "a credit transfer account");
    }

    private static boolean differs(String value,
                                   String used) {
      return value != null && !value.isBlank() && (used == null || !value.strip()
                                                                         .equals(used.strip()));
    }

    private static boolean sameAccount(String first,
                                       String second) {
      return first != null && second != null && first.replaceAll("\\s",
                                                                 "")
                                                     .equalsIgnoreCase(second.replaceAll("\\s",
                                                                                         ""));
    }

    private void terms(Invoice.Builder builder,
                       ExtendedInformation.Builder info) {
      var    terms       = t.getPaymentTerms();
      if (terms != null) {
        unsupported(terms,
                    IZUGFeRDPaymentTerms.class,
                    "the payment terms");
      }
      // Mustang's extended payment terms start with getPaymentTerms; Mustang writes the further ones
      // as additional payment terms, which only the profile EXTENDED has.
      var extendedTerms = list(t.getExtendedPaymentTerms());
      // The dates that are only the end of a cash discount, never the due date of the invoice.
      var     discountEnds = discountEnds(extendedTerms);
      boolean firstEnds    = terms != null && discountEnds.contains(date(terms.getDueDate())) && importedTerms(extendedTerms);
      // The index of the term of the invoice; 0 is getPaymentTerms.
      int invoiceIndex = invoiceTerms(terms,
                                      extendedTerms,
                                      discountEnds,
                                      firstEnds);
      var invoiceTerms = invoiceIndex == 0 ?
                         terms :
                         extendedTerms.get(invoiceIndex);
      // As in Mustang's export: the payment terms object wins over description and due date.
      String description = terms == null ?
                           t.getPaymentTermDescription() :
                           invoiceTerms.getDescription();
      Date   due         = terms == null ?
                           t.getDueDate() :
                           invoiceIndex == 0 && firstEnds ?
                           null :
                           invoiceTerms.getDueDate();
      if (terms != null) {
        lost("IExportableTransaction.getPaymentTermDescription",
             t.getPaymentTermDescription() != null && !t.getPaymentTermDescription()
                                                       .equals(terms.getDescription()) && !t.getPaymentTermDescription()
                                                                                            .equals(description) ?
             t.getPaymentTermDescription() :
             null,
             "the payment terms object (getPaymentTerms) has another description, which Mustang writes instead");
        lost("IExportableTransaction.getDueDate",
             t.getDueDate() != null && !Objects.equals(date(t.getDueDate()),
                                                       date(due)) && !importedBaseDate(extendedTerms) ?
             t.getDueDate() :
             null,
             (invoiceIndex == 0 ?
              "the payment terms object (getPaymentTerms)" :
              "the only payment term with a due date (getExtendedPaymentTerms)") + " has another due date, which Mustang writes instead");
      }
      builder.dueDate(date(due));
      var stated = statedCashDiscounts(description,
                                       terms == null ?
                                       "IExportableTransaction.getPaymentTermDescription" :
                                       "IExportableTransaction.getPaymentTerms");
      var statedDiscounts = new ArrayList<CashDiscount>();
      // The cash discount lines of the first term belong to the invoice, also if a later term
      // carries the due date.
      String firstText = null;
      if (invoiceIndex > 0) {
        var first = statedCashDiscounts(terms.getDescription(),
                                        "IExportableTransaction.getPaymentTerms");
        statedDiscounts.addAll(first.discounts());
        firstText = first.discounts()
                         .isEmpty() ?
                    terms.getDescription() :
                    first.text();
      }
      statedDiscounts.addAll(stated.discounts());
      var discounts = new ArrayList<CashDiscount>();
      if (terms != null && invoiceTerms.getDiscountTerms() != null) {
        var discount = invoiceTerms.getDiscountTerms();
        unsupported(discount,
                    IZUGFeRDPaymentDiscountTerms.class,
                    "the cash discount terms");
        cashDiscount(discount,
                     discounts);
      }
      for (var discount : list(t.getCashDiscounts())) {
        cashDiscountLine(discount,
                         discounts);
      }
      var droppedEnds = new HashSet<LocalDate>();
      if (invoiceIndex == 0 && firstEnds) {
        droppedEnds.add(date(terms.getDueDate()));
      }
      for (int index = 0; index < extendedTerms.size(); index++) {
        var term = extendedTerms.get(index);
        if (index == 0) {
          // Implementations may return a new object on every call: compare the values, not the
          // instances. Values of unknown getters of a copy are reported by unsupported.
          if (term != null && term != terms) {
            unsupported(term,
                        IZUGFeRDPaymentTerms.class,
                        "the first extended payment term");
          }
          lost("IExportableTransaction.getExtendedPaymentTerms",
               term != null && !sameTerms(term,
                                          terms) ?
               firstOf(term.getDescription(),
                       term.getDueDate(),
                       term.getDiscountTerms(),
                       "-") :
               null,
               "Mustang writes the first extended payment term as getPaymentTerms; this one differs from getPaymentTerms and is not written by Mustang either");
          if (invoiceIndex == 0) {
            continue;
          }
          if (firstText == null && terms.getDueDate() == null && terms.getDiscountTerms() == null) {
            continue;
          }
          // Another term is the one of the invoice: the first one is an additional term.
          term = terms;
        }
        String text = index == 0 ?
                      firstText :
                      term.getDescription();
        String name = "the payment term " + (index + 1) + (text == null ?
                                                           "" :
                                                           " (" + text + ")");
        if (index > 0) {
          unsupported(term,
                      IZUGFeRDPaymentTerms.class,
                      name);
        }
        if (index > 0 && index == invoiceIndex) {
          continue;
        }
        if (!extended) {
          lost("IExportableTransaction.getExtendedPaymentTerms",
               name,
               name + " is an additional payment term, which needs the profile EXTENDED");
          continue;
        }
        var adjustment = paymentTermsDiscount(term.getDiscountTerms(),
                                              name);
        LocalDate termDue = date(term.getDueDate());
        if (due == null && term.getDiscountTerms() == null && discountEnds.contains(termDue)) {
          // Without a due date of the invoice, a reader would take this date as the due date.
          droppedEnds.add(termDue);
          termDue = null;
        }
        if (text == null && termDue == null && adjustment == null) {
          continue;
        }
        info.addPaymentTerm(new PaymentTerm(text,
                                            termDue,
                                            null,
                                            null,
                                            adjustment));
      }
      reportDroppedEnds(droppedEnds);
      // A description without cash discount lines stays as it is; otherwise its lines become
      // structured cash discounts, as a reader of the written invoice gets them.
      builder.paymentTerms(stated.discounts()
                                 .isEmpty() ?
                           description :
                           stated.text())
             .cashDiscounts(mergedCashDiscounts(statedDiscounts,
                                                discounts));
    }

    /**
     * The payment term of the invoice (BT-20, BT-9): getPaymentTerms, as in Mustang's export. If it
     * states no due date, or only the end of a cash discount, and the further terms without cash
     * discount state exactly one due date, the first term with this date, as a reader of the written
     * invoice takes it. Several different due dates give no reason to choose one of them.
     *
     * @param terms         getPaymentTerms, or null
     * @param extendedTerms getExtendedPaymentTerms, whose first entry is getPaymentTerms
     * @param discountEnds  the dates that are only the end of a cash discount
     * @param firstEnds     whether the date of getPaymentTerms is one of them
     * @return the index of the payment term in extendedTerms, 0 for getPaymentTerms
     */
    private int invoiceTerms(IZUGFeRDPaymentTerms terms,
                             List<IZUGFeRDPaymentTerms> extendedTerms,
                             Set<LocalDate> discountEnds,
                             boolean firstEnds) {
      if (terms == null || terms.getDueDate() != null && !firstEnds) {
        return 0;
      }
      int       result  = 0;
      LocalDate dueDate = null;
      for (int index = 1; index < extendedTerms.size(); index++) {
        var term = extendedTerms.get(index);
        var due  = date(term.getDueDate());
        if (due == null || term.getDiscountTerms() != null || discountEnds.contains(due) || due.equals(dueDate)) {
          continue;
        }
        if (dueDate != null) {
          return 0;
        }
        result  = index;
        dueDate = due;
      }
      return result;
    }

    /**
     * The dates of the payment terms that are only the end of a cash discount: Mustang's import drops
     * the cash discount of a term, but the list of cash discounts keeps the date until which it
     * applies. A date that more terms than cash discounts state is also a due date, and so is one that
     * getDueDate states, unless it is there as the base date of a cash discount.
     */
    private Set<LocalDate> discountEnds(List<IZUGFeRDPaymentTerms> extendedTerms) {
      var stated = new ArrayList<LocalDate>();
      for (var term : extendedTerms) {
        if (term != null && term.getDueDate() != null) {
          stated.add(date(term.getDueDate()));
        }
      }
      var result = new HashSet<LocalDate>();
      for (var discount : list(t.getCashDiscounts())) {
        var end = date(value(discount,
                             "getDueDate",
                             Date.class));
        if (end != null) {
          result.add(end);
          stated.remove(end);
        }
      }
      // What is left has no cash discount.
      stated.forEach(result::remove);
      if (t.getDueDate() != null && !importedBaseDate(extendedTerms)) {
        result.remove(date(t.getDueDate()));
      }
      return result;
    }

    /**
     * Returns true if the payment terms look as Mustang's import of CII leaves them: an invoice of
     * Mustang, whose terms have no cash discount, and whose description is the first one of the terms.
     * Otherwise the due date of getPaymentTerms is the one that the application states.
     */
    private boolean importedTerms(List<IZUGFeRDPaymentTerms> extendedTerms) {
      if (!(t instanceof org.mustangproject.Invoice) || extendedTerms.stream()
                                                                     .anyMatch(term -> term == null || term.getDiscountTerms() != null)) {
        return false;
      }
      String first = extendedTerms.stream()
                                  .map(IZUGFeRDPaymentTerms::getDescription)
                                  .filter(Objects::nonNull)
                                  .findFirst()
                                  .orElse("");
      return first.equals(Objects.requireNonNullElse(t.getPaymentTermDescription(),
                                                     ""));
    }

    /**
     * Reports the ends of cash discounts that no payment term of the invoice holds, unless the period
     * of the cash discount, which counts from the issue date, ends on the same day.
     */
    private void reportDroppedEnds(Set<LocalDate> ends) {
      LocalDate issue = date(t.getIssueDate());
      for (var discount : list(t.getCashDiscounts())) {
        LocalDate end = date(value(discount,
                                   "getDueDate",
                                   Date.class));
        if (end == null || !ends.contains(end)) {
          continue;
        }
        Integer days = value(discount,
                             "getDays",
                             Integer.class);
        if (issue == null || days == null || !end.equals(issue.plusDays(days))) {
          lost("IExportableTransaction.getCashDiscounts",
               end,
               "the cash discount of the list of cash discounts",
               "the cash discount applies until this date, but its period in the payment terms (BT-20), " + days + " days from the issue date, does not end on it");
        }
      }
    }

    /**
     * Returns true if getDueDate is not the due date of the invoice but the base date of a cash
     * discount: Mustang's import of CII (2.27, issue 1410) sets it so if the last payment term has a
     * cash discount. It is recognized narrowly: an invoice of Mustang, whose payment terms have no
     * cash discount, as the import drops it there, and the last base date of the list of cash
     * discounts. The base date itself is not lost by that, see {@link #cashDiscountLine}.
     */
    private boolean importedBaseDate(List<IZUGFeRDPaymentTerms> extendedTerms) {
      if (!(t instanceof org.mustangproject.Invoice) || extendedTerms.stream()
                                                                     .anyMatch(term -> term == null || term.getDiscountTerms() != null)) {
        return false;
      }
      LocalDate base = null;
      for (var discount : list(t.getCashDiscounts())) {
        var stated = date(value(discount,
                                "getBasisDateTime",
                                Date.class));
        if (stated != null) {
          base = stated;
        }
      }
      return base != null && base.equals(date(t.getDueDate()));
    }

    /**
     * Splits the description of the payment terms into free text and the cash discount lines it
     * states. Mustang's import keeps the cash discount lines of BT-20 in the description and adds
     * them to the list of cash discounts as well. A line that names a cash discount but cannot be
     * read as one, e.g. one that does not start its own line or lacks the two decimals of the
     * percentage, stays in the text and is reported: Mustang may read it as a cash discount, a
     * reader of the written invoice does not.
     */
    private CashDiscount.Terms statedCashDiscounts(String description,
                                                   String getter) {
      var    stated  = CashDiscount.parse(description);
      String subject = "the description of the payment terms (BT-20)";
      for (var line : stated.unreadable()) {
        lost(getter,
             line.line(),
             subject,
             "the line is no cash discount, " + line.reason() + "; it stays in the text");
      }
      if (stated.text() != null) {
        for (String line : stated.text()
                                 .split("\n")) {
          String stripped = line.strip();
          String upper    = stripped.toUpperCase(Locale.ROOT);
          // Lines that start with #SKONTO# are the unreadable ones above.
          if (!stripped.startsWith("#SKONTO#") && upper.contains("#SKONTO#")) {
            lost(getter,
                 stripped,
                 subject,
                 upper.startsWith("#SKONTO#") ?
                 "the line is no cash discount, not of the form #SKONTO#TAGE=n#PROZENT=n.nn# (BR-DE-18); it stays in the text" :
                 "the cash discount does not start its own line, as BR-DE-18 requires, and is no cash discount; it stays in the text");
          }
        }
      }
      return stated;
    }

    /**
     * The cash discounts of the invoice from the lines of the payment terms description and the
     * structured cash discounts (list and payment terms object), each stated discount once. A
     * structured discount that repeats a line of the description is the same discount: Mustang's
     * import adds every line of the description to the list, Mustang's export writes the list
     * after the description. A structured discount without base amount also repeats a line with
     * the same days and percentage and a base amount, as Mustang's import does not read the base
     * amount of a line. The pairing is one to one: equal discounts stated more often in the list
     * than in the description stay as often as the list states them. The order is the description
     * first, then the further structured discounts, as Mustang writes them.
     */
    private static List<CashDiscount> mergedCashDiscounts(List<CashDiscount> stated,
                                                          List<CashDiscount> structured) {
      var result  = new ArrayList<>(stated);
      var paired  = new boolean[stated.size()];
      var further = new ArrayList<CashDiscount>();
      for (var discount : structured) {
        int index = unpaired(stated,
                             paired,
                             line -> sameCashDiscount(line,
                                                      discount));
        if (index < 0) {
          further.add(discount);
        } else {
          paired[index] = true;
        }
      }
      for (var discount : further) {
        int index = discount.baseAmount() != null ?
                    -1 :
                    unpaired(stated,
                             paired,
                             line -> line.baseAmount() != null && line.days() == discount.days() && line.percent()
                                                                                                         .compareTo(discount.percent()) == 0);
        if (index < 0) {
          result.add(discount);
        } else {
          paired[index] = true;
        }
      }
      return result;
    }

    private static int unpaired(List<CashDiscount> stated,
                                boolean[] paired,
                                Predicate<CashDiscount> matches) {
      for (int index = 0; index < stated.size(); index++) {
        if (!paired[index] && matches.test(stated.get(index))) {
          return index;
        }
      }
      return -1;
    }

    private static boolean sameCashDiscount(CashDiscount one,
                                            CashDiscount other) {
      return one.days() == other.days() && one.percent()
                                              .compareTo(other.percent()) == 0 && (one.baseAmount() == null ?
                                                                                   other.baseAmount() == null :
                                                                                   other.baseAmount() != null && one.baseAmount()
                                                                                                                    .compareTo(other.baseAmount()) == 0);
    }

    /**
     * A cash discount of Mustang's list. Its XRechnung text lacks the base amount in some Mustang
     * versions, so the base amount is read from the object itself; a base amount that cannot be
     * assigned to exactly one parsed discount is reported as loss, never dropped silently. A text
     * without readable cash discount is reported as well.
     */
    private void cashDiscountLine(IZUGFeRDCashDiscount discount,
                                  List<CashDiscount> discounts) {
      String     text    = discount.getAsXRechnung();
      var        terms   = CashDiscount.parse(text);
      var        parsed  = terms.discounts();
      String     subject = "the cash discount of the list of cash discounts";
      if (parsed.isEmpty()) {
        lost("IExportableTransaction.getCashDiscounts",
             text == null ?
             discount.getClass()
                     .getName() :
             text.strip(),
             subject,
             terms.unreadable()
                  .isEmpty() ?
             "its cash discount text (getAsXRechnung) states no cash discount" :
             "its cash discount text (getAsXRechnung) is no cash discount, " + terms.unreadable()
                                                                                    .get(0)
                                                                                    .reason());
      }
      BigDecimal basis   = value(discount,
                                 "getBasisAmount",
                                 BigDecimal.class);
      baseDateAndAmount(discount,
                        basis,
                        subject);
      if (basis == null) {
        discounts.addAll(parsed);
        return;
      }
      if (parsed.size() != 1) {
        discounts.addAll(parsed);
        lost("IExportableTransaction.getCashDiscounts",
             basis,
             subject,
             "the base amount cannot be assigned: its cash discount text has " + parsed.size() + " readable cash discounts instead of one");
        return;
      }
      var one = parsed.get(0);
      if (one.baseAmount() != null) {
        discounts.add(one);
        if (one.baseAmount()
               .compareTo(basis) != 0) {
          lost("IExportableTransaction.getCashDiscounts",
               basis,
               subject,
               "the base amount differs from " + one.baseAmount() + " of its cash discount text");
        }
        return;
      }
      try {
        var withBasis = new CashDiscount(one.days(),
                                         one.percent(),
                                         basis);
        discounts.add(withBasis);
        if (withBasis.baseAmount()
                     .compareTo(basis) != 0) {
          lost("IExportableTransaction.getCashDiscounts",
               basis,
               subject,
               "the base amount has more than two decimals and is rounded to " + withBasis.baseAmount());
        }
      } catch (IllegalArgumentException e) {
        discounts.add(one);
        lost("IExportableTransaction.getCashDiscounts",
             basis,
             subject,
             "the base amount is not a valid amount of the model: " + e.getMessage());
      }
    }

    /**
     * Reports what the cash discount of the model does not hold: a base date other than the issue
     * date, from which its period counts, and an amount other than the percentage of the base amount.
     */
    private void baseDateAndAmount(IZUGFeRDCashDiscount discount,
                                   BigDecimal basis,
                                   String subject) {
      LocalDate base = date(value(discount,
                                  "getBasisDateTime",
                                  Date.class));
      if (base != null && !base.equals(date(t.getIssueDate()))) {
        lost("IExportableTransaction.getCashDiscounts",
             base,
             subject,
             "the cash discount period of the payment terms (BT-20) counts from the issue date, not from this base date");
      }
      // Asked only if it is set: otherwise the getter calculates the amount and stores it in the object.
      if (!Boolean.TRUE.equals(value(discount,
                                     "hasSetActualAmount",
                                     Boolean.class))) {
        return;
      }
      BigDecimal amount  = value(discount,
                                 "getActualAmount",
                                 BigDecimal.class);
      BigDecimal percent = value(discount,
                                 "getPercent",
                                 BigDecimal.class);
      if (amount != null && (basis == null || percent == null || basis.multiply(percent)
                                                                      .movePointLeft(2)
                                                                      .setScale(2,
                                                                                RoundingMode.HALF_UP)
                                                                      .compareTo(amount) != 0)) {
        lost("IExportableTransaction.getCashDiscounts",
             amount,
             subject,
             "the cash discount of the payment terms (BT-20) has no amount, and this one is not the percentage of the base amount");
      }
    }

    /**
     * A value of a cash discount object that is not part of the interface, or null if it has none or
     * its class has no such getter (older Mustang versions). The getter is called through the nearest
     * public class that declares it, so a non-public subclass does not hide it; a getter that cannot
     * be called is reported as loss, never treated as a missing value.
     */
    private <T> T value(IZUGFeRDCashDiscount discount,
                        String name,
                        Class<T> valueType) {
      Method getter = null;
      for (Class<?> type = discount.getClass(); type != null && getter == null; type = type.getSuperclass()) {
        if (Modifier.isPublic(type.getModifiers())) {
          try {
            getter = type.getMethod(name);
          } catch (NoSuchMethodException e) {
            // Not declared by this class: try its superclass.
          }
        }
      }
      if (getter == null) {
        return null;
      }
      try {
        Object value = getter.invoke(discount);
        return valueType.isInstance(value) ?
               valueType.cast(value) :
               null;
      } catch (ReflectiveOperationException | RuntimeException e) {
        lost("IExportableTransaction.getCashDiscounts",
             discount.getClass()
                     .getName(),
             "the cash discount of the list of cash discounts",
             name + " cannot be read: " + e);
        return null;
      }
    }

    /**
     * The cash discount of the payment terms (BT-20), whose period counts from the issue date. A
     * period from another base date keeps its end; a period in another unit than days or weeks is
     * not converted.
     */
    private void cashDiscount(IZUGFeRDPaymentDiscountTerms discount,
                              List<CashDiscount> discounts) {
      String     subject = "the cash discount of the payment terms";
      int        period  = discount.getBasePeriodMeasure();
      String     unit    = discount.getBasePeriodUnitCode();
      BigDecimal percent = discount.getCalculationPercentage();
      LocalDate  base    = date(discount.getBaseDate());
      LocalDate  issue   = date(t.getIssueDate());
      if (unit == null && period == 0 && base == null) {
        lost("IZUGFeRDPaymentDiscountTerms.getCalculationPercentage",
             percent,
             subject,
             "the cash discount has no period; a cash discount of the payment terms (BT-20) needs one in days");
        return;
      }
      Integer periodDays = periodDays(discount);
      if (periodDays == null) {
        String reason = "cash discount periods are counted in days; the period of " + period + " " + unit + " is not converted";
        lost("IZUGFeRDPaymentDiscountTerms.getBasePeriodUnitCode",
             unit,
             subject,
             reason);
        lost("IZUGFeRDPaymentDiscountTerms.getBasePeriodMeasure",
             period,
             subject,
             reason);
        lost("IZUGFeRDPaymentDiscountTerms.getCalculationPercentage",
             percent,
             subject,
             reason);
        lost("IZUGFeRDPaymentDiscountTerms.getBaseDate",
             base,
             subject,
             reason);
        return;
      }
      if (base == null || base.equals(issue)) {
        discounts.add(CashDiscount.of(periodDays,
                                      percent));
        return;
      }
      LocalDate end  = base.plusDays(periodDays);
      long      days = issue == null ?
                       -1 :
                       ChronoUnit.DAYS.between(issue,
                                               end);
      if (days >= 0) {
        // The same end of the period, counted from the issue date.
        discounts.add(CashDiscount.of(Math.toIntExact(days),
                                      percent));
        lost("IZUGFeRDPaymentDiscountTerms.getBaseDate",
             base,
             subject,
             "the cash discount period counts from the issue date: " + periodDays + " days from " + base + " end on " + end + " and are written as " + days + " days from the issue date " + issue);
        return;
      }
      String reason = "the cash discount period of " + periodDays + " days from " + base + " ends before the issue date and cannot count from it";
      lost("IZUGFeRDPaymentDiscountTerms.getBaseDate",
           base,
           subject,
           reason);
      lost("IZUGFeRDPaymentDiscountTerms.getBasePeriodMeasure",
           period,
           subject,
           reason);
      lost("IZUGFeRDPaymentDiscountTerms.getCalculationPercentage",
           percent,
           subject,
           reason);
    }

    /**
     * The period of a cash discount in days, or null if its unit is not converted: a week has seven
     * days, but e.g. a month has no fixed number of days.
     */
    private static Integer periodDays(IZUGFeRDPaymentDiscountTerms discount) {
      String unit = discount.getBasePeriodUnitCode();
      if ("DAY".equals(unit)) {
        return discount.getBasePeriodMeasure();
      }
      return "WEE".equals(unit) ?
             Math.multiplyExact(discount.getBasePeriodMeasure(),
                                7) :
             null;
    }

    /**
     * Returns true if two payment terms state the same values, as Mustang writes them:
     * description, due date, and cash discount (percentage, base date, period, and unit). Dates
     * are compared as the dates of the invoice, i.e. in the configured time zone.
     */
    private boolean sameTerms(IZUGFeRDPaymentTerms term,
                              IZUGFeRDPaymentTerms other) {
      if (term == other) {
        return true;
      }
      if (term == null || other == null) {
        return false;
      }
      return Objects.equals(term.getDescription(),
                            other.getDescription()) && Objects.equals(date(term.getDueDate()),
                                                                      date(other.getDueDate())) && sameDiscount(term.getDiscountTerms(),
                                                                                                                other.getDiscountTerms());
    }

    private boolean sameDiscount(IZUGFeRDPaymentDiscountTerms discount,
                                 IZUGFeRDPaymentDiscountTerms other) {
      if (discount == other) {
        return true;
      }
      if (discount == null || other == null) {
        return false;
      }
      BigDecimal percent      = discount.getCalculationPercentage();
      BigDecimal otherPercent = other.getCalculationPercentage();
      boolean    samePercent  = percent == null ?
                                otherPercent == null :
                                otherPercent != null && percent.compareTo(otherPercent) == 0;
      return samePercent && Objects.equals(date(discount.getBaseDate()),
                                           date(other.getBaseDate())) && discount.getBasePeriodMeasure() == other.getBasePeriodMeasure() && Objects.equals(discount.getBasePeriodUnitCode(),
                                                                                                                                                         other.getBasePeriodUnitCode());
    }

    /**
     * The cash discount of an additional payment term as Mustang writes it: base date, period, the
     * grand total as base amount, and the percentage. The period is kept without base date, too, which
     * Mustang does not write.
     */
    private PaymentTermsAdjustment paymentTermsDiscount(IZUGFeRDPaymentDiscountTerms discount,
                                                        String name) {
      if (discount == null) {
        return null;
      }
      unsupported(discount,
                  IZUGFeRDPaymentDiscountTerms.class,
                  "the cash discount of " + name);
      Integer days = null;
      if (discount.getBaseDate() != null || discount.getBasePeriodMeasure() != 0) {
        days = periodDays(discount);
        if (days == null) {
          String reason = "the cash discount period of " + name + " is counted in days; " + discount.getBasePeriodMeasure() + " " + discount.getBasePeriodUnitCode() + " are not converted";
          lost("IZUGFeRDPaymentDiscountTerms.getBasePeriodUnitCode",
               discount.getBasePeriodUnitCode(),
               "the cash discount of " + name,
               reason);
          lost("IZUGFeRDPaymentDiscountTerms.getBasePeriodMeasure",
               discount.getBasePeriodMeasure(),
               "the cash discount of " + name,
               reason);
        }
      }
      return new PaymentTermsAdjustment(date(discount.getBaseDate()),
                                        days,
                                        calculator().getGrandTotal()
                                                    .setScale(2,
                                                              RoundingMode.HALF_UP),
                                        discount.getCalculationPercentage(),
                                        null);
    }

    // References, notes, attachments

    private References references() {
      var object   = t.getObjectIdentifierReferencedDocument();
      var objectId = referenceId("IExportableTransaction.getObjectIdentifierReferencedDocument",
                                 object,
                                 "the invoiced object reference",
                                 "BT-18",
                                 "130",
                                 true);
      var builder = References.create()
                              .purchaseOrderReference(referenceId("IExportableTransaction.getBuyerOrderReferencedDocument",
                                                                  t.getBuyerOrderReferencedDocument(),
                                                                  "the purchase order reference",
                                                                  "BT-13"))
                              .salesOrderReference(referenceId("IExportableTransaction.getSellerOrderReferencedDocument",
                                                               t.getSellerOrderReferencedDocument(),
                                                               "the sales order reference",
                                                               "BT-14"))
                              .contractReference(referenceId("IExportableTransaction.getContractReferencedDocument",
                                                             t.getContractReferencedDocument(),
                                                             "the contract reference",
                                                             "BT-12"))
                              .projectReference(t.getSpecifiedProcuringProjectID())
                              .despatchAdviceReference(despatchAdvice())
                              // Mustang after 2.27.0: the receiving advice reference (BT-15).
                              .receivingAdviceReference(referenceId("IExportableTransaction.getReceivingAdviceReferencedDocument",
                                                                    newer(t,
                                                                          IExportableTransaction.class,
                                                                          "getReceivingAdviceReferencedDocument",
                                                                          IReferencedDocument.class,
                                                                          "the invoice"),
                                                                    "the receiving advice reference",
                                                                    "BT-15"))
                              .tenderOrLotReference(referenceId("IExportableTransaction.getTenderReferencedDocument",
                                                                t.getTenderReferencedDocument(),
                                                                "the tender or lot reference",
                                                                "BT-17",
                                                                "50",
                                                                false))
                              .invoicedObjectId(objectId)
                              .invoicedObjectSchemeId(objectId != null && hasValue(object.getReferenceTypeCode()) ?
                                                      object.getReferenceTypeCode() :
                                                      null)
                              // Mustang after 2.26.0: the buyer accounting reference (BT-19).
                              .buyerAccountingReference(newer(t,
                                                              IExportableTransaction.class,
                                                              "getAccountingReference",
                                                              String.class,
                                                              "the invoice"));
      lost("IExportableTransaction.getBuyerOrderReferencedDocumentIssueDateTime",
           t.getBuyerOrderReferencedDocumentIssueDateTime(),
           ("the purchase order reference " + Objects.requireNonNullElse(id(t.getBuyerOrderReferencedDocument()),
                                                                         "")).strip(),
           "EN 16931 has no date of the purchase order reference");
      lost("IExportableTransaction.getSpecifiedProcuringProjectName",
           t.getSpecifiedProcuringProjectName(),
           ("the project " + Objects.requireNonNullElse(t.getSpecifiedProcuringProjectID(),
                                                        "")).strip(),
           "EN 16931 has no project name");
      var references = builder.build();
      return references.equals(References.create()
                                         .build()) ?
             null :
             references;
    }

    /**
     * The despatch advice reference (BT-16), or null. Without an ID in the document, the deprecated getter
     * states it; a differing value of that getter is reported as loss.
     */
    private String despatchAdvice() {
      String id     = referenceId("IExportableTransaction.getDespatchAdviceReferencedDocument",
                                  t.getDespatchAdviceReferencedDocument(),
                                  "the despatch advice reference",
                                  "BT-16");
      String single = t.getDespatchAdviceReferencedDocumentID();
      if (!hasValue(single)) {
        return id;
      }
      if (id != null && !id.equals(single)) {
        lost("IExportableTransaction.getDespatchAdviceReferencedDocumentID",
             single,
             "the despatch advice reference " + id,
             "the document states another ID of the despatch advice reference (BT-16), which is kept");
      }
      return id == null ?
             single :
             id;
    }

    private String referenceId(String getter,
                               IReferencedDocument document,
                               String subject,
                               String term) {
      return referenceId(getter,
                         document,
                         subject,
                         term,
                         null,
                         false);
    }

    /**
     * The ID of a document of which the model keeps nothing else, or null if it states none. Every other
     * value of the document is reported as loss.
     *
     * @param typeCode the type code that follows from the business term and that Mustang's setter and its
     *                 import always set, so that it is no loss, or null
     * @param scheme   whether the model keeps the reference type code as scheme of the ID
     */
    private String referenceId(String getter,
                               IReferencedDocument document,
                               String subject,
                               String term,
                               String typeCode,
                               boolean scheme) {
      if (document == null) {
        return null;
      }
      String id = hasValue(document.getIssuerAssignedID()) ?
                  document.getIssuerAssignedID() :
                  null;
      var others = new LinkedHashMap<String, Object>();
      others.put("date",
                 document.getFormattedIssueDateTime());
      others.put("line ID",
                 document.getLineID());
      if (typeCode == null || !typeCode.equals(document.getTypeCode())) {
        others.put("type code",
                   document.getTypeCode());
      }
      others.put("name",
                 document.getName());
      if (!scheme || id == null) {
        others.put("reference type code",
                   document.getReferenceTypeCode());
      }
      if (document instanceof ReferencedDocument mustang) {
        // Not part of the interface.
        others.put("URI",
                   mustang.getUriID());
        others.put("attachment",
                   mustang.getAttachmentBinaryObject());
      }
      others.forEach((name, value) -> {
        if (hasValue(value)) {
          lost(getter,
               value,
               id == null ?
               subject + " without ID" :
               subject + " " + id,
               subject + " (" + term + ") of the model has an ID" + (scheme ?
                                                                       " and its scheme" :
                                                                       "") + " only; its " + name + " is not kept");
        }
      });
      return id;
    }

    private void precedingInvoices(Invoice.Builder builder) {
      var documents = list(t.getInvoiceReferencedDocuments());
      if (documents.isEmpty() && t.getInvoiceReferencedDocumentID() != null) {
        builder.addPrecedingInvoiceReference(new PrecedingInvoiceReference(t.getInvoiceReferencedDocumentID(),
                                                                           date(t.getInvoiceReferencedIssueDate())));
      }
      for (var document : documents) {
        builder.addPrecedingInvoiceReference(new PrecedingInvoiceReference(document.getIssuerAssignedID(),
                                                                           date(document.getFormattedIssueDateTime())));
      }
    }

    private DocumentReference deliveryNote() {
      var document = reference(t.getDeliveryNoteReferencedDocument());
      if (document == null && t.getDeliveryNoteReferencedDocumentID() != null) {
        document = new DocumentReference(t.getDeliveryNoteReferencedDocumentID(),
                                         null,
                                         date(t.getDeliveryNoteReferencedDocumentDate()));
      }
      return document;
    }

    private void notes(Invoice.Builder builder) {
      for (String note : list(t.getNotes())) {
        builder.addNote(note);
      }
      for (IncludedNote note : list(t.getNotesWithSubjectCode())) {
        builder.addNote(new InvoiceNote(note.getSubjectCode() == null ?
                                        null :
                                        note.getSubjectCode()
                                            .name(),
                                        note.getContent(),
                                        null));
      }
      if (t.rebateAgreementExists()) {
        // The note Mustang writes for rebate agreements.
        builder.addNote(new InvoiceNote("AAK",
                                        "Es bestehen Rabatt- und Bonusvereinbarungen.",
                                        null));
      }
      if (t.getOwnOrganisationFullPlaintextInfo() != null) {
        builder.addNote(new InvoiceNote("REG",
                                        t.getOwnOrganisationFullPlaintextInfo(),
                                        null));
      }
      if (t.getSubjectNote() != null) {
        builder.addNote(t.getSubjectNote());
      }
    }

    private void supportingDocuments(Invoice.Builder builder) {
      for (FileAttachment file : list(t.getAdditionalReferencedDocuments())) {
        builder.addSupportingDocument(AdditionalSupportingDocument.create()
                                                                  .reference(file.getFilename())
                                                                  .description(file.getDescription())
                                                                  .attachment(Attachment.create()
                                                                                        .content(file.getData())
                                                                                        .mimeCode(file.getMimetype())
                                                                                        .filename(file.getFilename())
                                                                                        .build())
                                                                  .build());
        lost("FileAttachment.getRelation",
             file.getRelation(),
             "the attachment " + file.getFilename(),
             "embedded in the XML, the attachment" + file.getFilename() + " has no relationship; embed it as PdfAttachment to keep it");
      }
      var related = t.getRelatedReferencedDocument();
      if (related != null && related.getIssuerAssignedID() != null) {
        // Mustang writes it as additional referenced document (BG-24) with type code 916.
        builder.addSupportingDocument(AdditionalSupportingDocument.create()
                                                                  .reference(related.getIssuerAssignedID())
                                                                  .description(related.getName())
                                                                  .build());
      }
    }

    // Tax and dates

    private void taxCurrency(Invoice.Builder builder,
                             ExtendedInformation.Builder info) {
      if (t.getTaxCurrency() == null || t.getTaxCurrency()
                                         .equals(t.getCurrency())) {
        return;
      }
      BigDecimal rate = t.getTaxConversionRate();
      if (rate == null) {
        lost("IExportableTransaction.getTaxCurrency",
             t.getTaxCurrency(),
             "the VAT accounting currency",
             "the VAT accounting currency needs the conversion rate for the VAT amount in that currency (BT-111)");
        return;
      }
      // BT-111: the VAT total converted with the rate of the Mustang invoice.
      BigDecimal vat = builder.build()
                              .totals()
                              .taxAmount();
      builder.taxCurrencyCode(CurrencyCode.of(t.getTaxCurrency()))
             .taxAmountInTaxCurrency(vat.multiply(rate)
                                        .setScale(2,
                                                  RoundingMode.HALF_UP));
      // EN 16931 has no conversion rate; EXTENDED keeps rate and date.
      if (extended) {
        info.taxExchangeRate(new TaxExchangeRate(rate,
                                                 date(t.getTaxConversionRateDateTime())));
      } else {
        lost("IExportableTransaction.getTaxConversionRateDateTime",
             t.getTaxConversionRateDateTime(),
             "the conversion rate " + rate.toPlainString() + " from " + t.getCurrency() + " to " + t.getTaxCurrency(),
             "EN 16931 has no date of the conversion rate; it needs the profile EXTENDED");
      }
    }

    /**
     * The VAT of a line as Mustang exports it. A product without rate is written with rate 0 in
     * category Z, the category Mustang gives a product without rate, and without VAT in every other
     * category. EXTENDED allows that for a subtotal (GROUP) or information line only; any other line
     * needs its rate, which is not guessed.
     */
    private TaxCategory lineTax(IZUGFeRDExportableItem item,
                                IZUGFeRDExportableProduct product,
                                String name) {
      String     code = product.getTaxCategoryCode();
      BigDecimal rate = product.getVATPercent();
      if (rate == null && DutyTaxFeeCategory.Z.getCode()
                                              .equals(code)) {
        rate = BigDecimal.ZERO;
      }
      if (rate == null && !DutyTaxFeeCategory.O.getCode()
                                               .equals(code)) {
        var subtype = subtype(item);
        if (!extended || subtype == null || subtype.counts()) {
          throw new IllegalArgumentException("The VAT rate (BT-152) of " + name + " is missing for the VAT category " + (code == null ?
                                                                                                                         "S" :
                                                                                                                         code) + "; only a GROUP or INFORMATION line of the profile EXTENDED may omit it");
        }
        lost("IZUGFeRDExportableProduct.getTaxExemptionReason",
             product.getTaxExemptionReason(),
             "the VAT exemption reason of " + name + " needs a VAT rate");
        lost("IZUGFeRDExportableProduct.getTaxExemptionReasonCode",
             product.getTaxExemptionReasonCode(),
             "the VAT exemption reason code of " + name + " needs a VAT rate");
        return null;
      }
      return tax(code,
                 rate,
                 product.getTaxExemptionReason(),
                 product.getTaxExemptionReasonCode());
    }

    private static TaxCategory tax(String code,
                                   BigDecimal rate,
                                   String exemptionReason,
                                   String exemptionReasonCode) {
      var category = DutyTaxFeeCategory.of(code == null ?
                                           "S" :
                                           code);
      return new TaxCategory(category,
                             category == DutyTaxFeeCategory.O ?
                             null :
                             rate,
                             exemptionReason,
                             exemptionReasonCode);
    }

    private DocumentReference reference(IReferencedDocument document) {
      return document == null || document.getIssuerAssignedID() == null ?
             null :
             new DocumentReference(document.getIssuerAssignedID(),
                                   document.getLineID(),
                                   date(document.getFormattedIssueDateTime()));
    }

    private static String id(IReferencedDocument document) {
      return document == null ?
             null :
             document.getIssuerAssignedID();
    }

    private LocalDate date(Date date) {
      if (date == null) {
        return null;
      }
      // java.sql.Date does not support toInstant.
      return Instant.ofEpochMilli(date.getTime())
                    .atZone(zone)
                    .toLocalDate();
    }

    // Losses

    private void onlyExtended(String getter,
                              Object value,
                              String what,
                              Runnable mapping) {
      if (value == null) {
        return;
      }
      if (extended) {
        mapping.run();
      } else {
        losses.add(new MappingLoss(getter,
                                   what + " needs the profile EXTENDED",
                                   what,
                                   original(value)));
      }
    }

    /**
     * The value of a getter that only Mustang versions after {@value MustangGetters#RELEASE} have,
     * or null if the Mustang version at runtime has no such getter. A getter that exists but cannot be
     * read, or returns another type, is reported as loss and never treated as a missing value.
     */
    private <T> T newer(Object target,
                        Class<?> type,
                        String getter,
                        Class<T> result,
                        String subject) {
      Method method;
      try {
        method = type.getMethod(getter);
      } catch (NoSuchMethodException e) {
        // Not (yet) in the interface, but possibly in the class of the newer Mustang version.
        try {
          method = target.getClass()
                         .getMethod(getter);
        } catch (NoSuchMethodException missing) {
          return null;
        }
      }
      String name = type.getSimpleName() + "." + getter;
      Object value;
      try {
        value = invoke(method,
                       target);
      } catch (RuntimeException e) {
        var loss = new MappingLoss(name,
                                   "the getter of " + subject + " cannot be read: " + e,
                                   subject,
                                   null);
        // The number of an account is read several times.
        if (!losses.contains(loss)) {
          losses.add(loss);
        }
        return null;
      }
      if (result.isInstance(value)) {
        return result.cast(value);
      }
      if (hasValue(value)) {
        lost(name,
             value,
             subject,
             "the adapter expects " + result.getSimpleName() + ", not " + value.getClass()
                                                                               .getName());
      }
      return null;
    }

    /**
     * Reports every getter of the Mustang interface at runtime that the adapter does not know and
     * that carries a value: a newer Mustang version may have added it, and its value would be lost.
     */
    private void unsupported(Object target,
                             Class<?> type,
                             String context) {
      var seen = new java.util.HashSet<String>();
      for (Method method : getters(target,
                                   type)) {
        String getter = method.getName();
        if (!seen.add(getter) || MustangGetters.known(type,
                                                      getter) || MustangGetters.known(method.getDeclaringClass(),
                                                                                      getter)) {
          continue;
        }
        Object value;
        try {
          value = invoke(method,
                         target);
        } catch (RuntimeException e) {
          losses.add(new MappingLoss(type.getSimpleName() + "." + getter,
                                     "the adapter, built for Mustang " + MustangGetters.RELEASE + ", does not know this getter of " + context + ", which cannot be read: " + e));
          continue;
        }
        if (hasValue(value)) {
          losses.add(new MappingLoss(type.getSimpleName() + "." + getter,
                                     "the adapter, built for Mustang " + MustangGetters.RELEASE + ", does not know this getter; the value of " + context + " is not carried over"));
        }
      }
    }

    /**
     * The getters of the interface and of its sub-interfaces that the object implements, e.g. of a
     * newer Mustang version.
     */
    private static List<Method> getters(Object target,
                                        Class<?> type) {
      var types = new ArrayList<Class<?>>();
      types.add(type);
      for (Class<?> current = target.getClass(); current != null; current = current.getSuperclass()) {
        addInterfaces(current,
                      type,
                      types);
      }
      var result = new ArrayList<Method>();
      for (Class<?> each : types) {
        for (Method method : each.getMethods()) {
          String name = method.getName();
          if (method.getParameterCount() == 0 && method.getReturnType() != void.class && (name.startsWith("get") || name.startsWith("is"))) {
            result.add(method);
          }
        }
      }
      return result;
    }

    private static void addInterfaces(Class<?> current,
                                      Class<?> type,
                                      List<Class<?>> types) {
      for (Class<?> each : current.getInterfaces()) {
        if (type.isAssignableFrom(each) && !types.contains(each)) {
          types.add(each);
        }
        addInterfaces(each,
                      type,
                      types);
      }
    }

    private static Object invoke(Method method,
                                 Object target) {
      try {
        return method.invoke(target);
      } catch (InvocationTargetException e) {
        throw e.getCause() instanceof RuntimeException runtime ?
              runtime :
              new IllegalStateException(e.getCause());
      } catch (IllegalAccessException e) {
        throw new IllegalStateException(e);
      }
    }

    private static boolean hasValue(Object value) {
      return switch (value) {
        case null -> false;
        case Boolean flag -> flag;
        case String text -> !text.isBlank();
        case BigDecimal number -> number.signum() != 0;
        case Collection<?> values -> !values.isEmpty();
        case Map<?, ?> values -> !values.isEmpty();
        case Object[] values -> values.length > 0;
        default -> true;
      };
    }

    private void lost(String getter,
                      Object value,
                      String reason) {
      lost(getter,
           value,
           null,
           reason);
    }

    /**
     * Reports a value without counterpart, keeping the original value and what it belongs to.
     */
    private void lost(String getter,
                      Object value,
                      String subject,
                      String reason) {
      if (value != null) {
        losses.add(new MappingLoss(getter,
                                   reason,
                                   subject,
                                   original(value)));
      }
    }

    /**
     * The value as a loss keeps it: a date as the date of the invoice, i.e. in the time zone of the
     * adapter.
     */
    private Object original(Object value) {
      return value instanceof Date date ?
             date(date) :
             value;
    }

    /**
     * Reports every value of a party that the target does not carry, each with its own getter:
     * address, identifiers, tax registrations, contact, and legal organization.
     *
     * @param mapped the getters of the party, its contact, and its legal organization that the target
     *               carries
     */
    private void unmapped(IZUGFeRDExportableTradeParty party,
                          String subject,
                          String reason,
                          Set<String> mapped) {
      var values = new LinkedHashMap<String, Object>();
      values.put("getName",
                 party.getName());
      values.put("getStreet",
                 party.getStreet());
      values.put("getAdditionalAddress",
                 party.getAdditionalAddress());
      values.put("getAdditionalAddressExtension",
                 party.getAdditionalAddressExtension());
      values.put("getZIP",
                 party.getZIP());
      values.put("getLocation",
                 party.getLocation());
      values.put("getCountry",
                 party.getCountry());
      values.put("getVATID",
                 party.getVATID());
      values.put("getTaxID",
                 party.getTaxID());
      values.put("getID",
                 party.getID());
      values.put("getGlobalID",
                 party.getGlobalID());
      values.put("getGlobalIDScheme",
                 party.getGlobalIDScheme());
      values.put("getDescription",
                 party.getDescription());
      values.put("getUriUniversalCommunicationID",
                 party.getUriUniversalCommunicationID());
      values.put("getUriUniversalCommunicationIDScheme",
                 party.getUriUniversalCommunicationIDScheme());
      values.forEach((getter, value) -> {
        if (!mapped.contains(getter)) {
          lost("IZUGFeRDExportableTradeParty." + getter,
               value,
               subject,
               reason);
        }
      });
      var contact = party.getContact();
      if (contact != null && !mapped.contains("getContact")) {
        unsupported(contact,
                    IZUGFeRDExportableContact.class,
                    "the contact of " + subject);
        String owner = contactName(contact,
                                   subject);
        lost("IZUGFeRDExportableContact.getName",
             contact.getName(),
             owner,
             reason);
        lost("IZUGFeRDExportableContact.getPhone",
             contact.getPhone(),
             owner,
             reason);
        lost("IZUGFeRDExportableContact.getEMail",
             contact.getEMail(),
             owner,
             reason);
        lost("IZUGFeRDExportableContact.getFax",
             contact.getFax(),
             owner,
             reason);
        contactDetails(contact,
                       owner);
      }
      var legal = party.getLegalOrganisation();
      if (legal != null) {
        unsupported(legal,
                    IZUGFeRDLegalOrganisation.class,
                    "the legal organisation of " + subject);
        if (!mapped.contains("getSchemedID") && legal.getSchemedID() != null) {
          lost("IZUGFeRDLegalOrganisation.getSchemedID",
               legal.getSchemedID()
                    .getID() + (legal.getSchemedID()
                                     .getScheme() == null ?
                                "" :
                                " (scheme " + legal.getSchemedID()
                                                   .getScheme() + ")"),
               subject,
               reason);
        }
        if (!mapped.contains("getTradingBusinessName")) {
          lost("IZUGFeRDLegalOrganisation.getTradingBusinessName",
               legal.getTradingBusinessName(),
               subject,
               reason);
        }
      }
    }

    /**
     * Reports address, VAT ID, and identifier of a contact, which EN 16931 does not have.
     */
    private void contactDetails(IZUGFeRDExportableContact contact,
                                String owner) {
      String reason = "EN 16931 has no address, VAT ID, or identifier of " + owner;
      lost("IZUGFeRDExportableContact.getStreet",
           contact.getStreet(),
           owner,
           reason);
      lost("IZUGFeRDExportableContact.getZIP",
           contact.getZIP(),
           owner,
           reason);
      lost("IZUGFeRDExportableContact.getLocation",
           contact.getLocation(),
           owner,
           reason);
      lost("IZUGFeRDExportableContact.getCountry",
           contact.getCountry(),
           owner,
           reason);
      lost("IZUGFeRDExportableContact.getAdditionalAddress",
           contact.getAdditionalAddress(),
           owner,
           reason);
      lost("IZUGFeRDExportableContact.getVATID",
           contact.getVATID(),
           owner,
           reason);
      lost("IZUGFeRDExportableContact.getID",
           contact.getID(),
           owner,
           reason);
    }

    private static String contactName(IZUGFeRDExportableContact contact,
                                      String subject) {
      return "the contact " + (contact.getName() == null ?
                               "" :
                               contact.getName() + " ") + "of " + subject;
    }
  }

  private static Object firstOf(Object... values) {
    for (Object value : values) {
      if (value != null) {
        return value;
      }
    }
    return null;
  }

  private static <T> List<T> list(T[] values) {
    return values == null ?
           List.of() :
           Arrays.asList(values);
  }

  private static <T> List<T> list(Collection<T> values) {
    return values == null ?
           List.of() :
           List.copyOf(values);
  }

  @SafeVarargs
  private static <T> List<T> concat(T[]... arrays) {
    var result = new ArrayList<T>();
    for (T[] array : arrays) {
      result.addAll(list(array));
    }
    return result;
  }

  /**
   * Configuration of an adapter.
   */
  public static final class Builder {
    private ProcessControl processControl = ProcessControl.xrechnung();
    private ZoneId         zone           = ZoneId.systemDefault();
    private boolean        recipientAccountsAsPayee;

    private Builder() {
    }

    /**
     * The target profile, e.g. {@link ProcessControl#en16931()} or
     * {@link ProcessControl#facturXExtended()}; default XRechnung 3. Its specification identifier
     * becomes BT-24; its business process is used if the Mustang invoice has none.
     *
     * @param processControl the target profile; must not be {@code null}
     * @return this builder
     */
    public Builder processControl(ProcessControl processControl) {
      this.processControl = Objects.requireNonNull(processControl,
                                                   "processControl");
      return this;
    }

    /**
     * The time zone the {@code java.util.Date} values of the application refer to; default the
     * time zone of the JVM, which Mustang uses when it writes dates.
     *
     * @param zone the time zone; must not be {@code null}
     * @return this builder
     */
    public Builder zone(ZoneId zone) {
      this.zone = Objects.requireNonNull(zone,
                                         "zone");
      return this;
    }

    /**
     * States the role of the accounts at the recipient ({@code TradeParty.getBankDetails}) of an
     * invoice with a direct debit. Mustang's import keeps them there without their role: after
     * reading CII, the debited account (BT-91) again; after reading UBL, the accounts of the payee
     * ({@code cac:PayeeFinancialAccount}, BG-17).
     *
     * <ul>
     *   <li>{@code false} (default): the role is unknown. An account with the IBAN of the debited
     *       account is taken as its copy and is <em>not</em> reported, even if the source stated it
     *       as account of the payee, too; every other account is reported as loss.
     *   <li>{@code true}: every account is an account of the payee and is mapped to BG-17 next to the
     *       direct debit (BG-19), also if both have the same IBAN.
     * </ul>
     *
     * <p>Set it only if the application knows the role, e.g. in an adapter for invoices that Mustang
     * read from UBL; for CII, the account of the buyer would become an account of the payee. The
     * debited account is taken from Mustang as it is: Mustang 2.27.0 does not read
     * {@code cac:PayerFinancialAccount} and states the account of the payee instead. XRechnung does
     * not allow accounts of the payee next to a direct debit ({@code BR-DE-25-b}); the adapter maps
     * them anyway, and the validation reports it. Without a direct debit the option has no effect.
     * Accounts at the seller are not concerned: next to a direct debit with the same payment means code,
     * they are accounts of the payee whatever the option says.
     *
     * <p>An invoice has one payment means code (BT-81) and text (BT-82), those of the direct debit. Whatever
     * the option says, a different code or text of an account is reported as loss, except for the values
     * that Mustang gives every new {@code BankDetails}, code 58 with "SEPA credit transfer".
     *
     * @param recipientAccountsAsPayee whether the accounts at the recipient are those of the payee
     * @return this builder
     */
    public Builder recipientAccountsAsPayee(boolean recipientAccountsAsPayee) {
      this.recipientAccountsAsPayee = recipientAccountsAsPayee;
      return this;
    }

    /**
     * Creates the adapter.
     *
     * @return the immutable adapter
     */
    public MustangInvoiceAdapter build() {
      return new MustangInvoiceAdapter(processControl,
                                       zone,
                                       recipientAccountsAsPayee);
    }
  }
}
