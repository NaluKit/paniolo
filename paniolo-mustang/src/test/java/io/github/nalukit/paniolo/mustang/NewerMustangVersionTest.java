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

import io.github.nalukit.paniolo.Paniolo;
import org.junit.jupiter.api.Test;
import org.mustangproject.BankDetails;
import org.mustangproject.Contact;
import org.mustangproject.Invoice;
import org.mustangproject.Item;
import org.mustangproject.Product;
import org.mustangproject.TradeParty;
import org.mustangproject.ZUGFeRD.IExportableTransaction;
import org.mustangproject.ZUGFeRD.IZUGFeRDAllowanceCharge;
import org.mustangproject.ZUGFeRD.IZUGFeRDExportableContact;
import org.mustangproject.ZUGFeRD.IZUGFeRDExportableItem;
import org.mustangproject.ZUGFeRD.IZUGFeRDExportableProduct;
import org.mustangproject.ZUGFeRD.IZUGFeRDExportableTradeParty;
import org.mustangproject.ZUGFeRD.IZUGFeRDLegalOrganisation;
import org.mustangproject.ZUGFeRD.IZUGFeRDLogisticsServiceCharge;
import org.mustangproject.ZUGFeRD.IZUGFeRDPaymentDiscountTerms;
import org.mustangproject.ZUGFeRD.IZUGFeRDPaymentTerms;
import org.mustangproject.ZUGFeRD.IZUGFeRDTradeSettlementDebit;
import org.mustangproject.ZUGFeRD.IZUGFeRDTradeSettlementPayment;

import java.lang.reflect.Method;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Date;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Mustang versions after {@link MustangGetters#RELEASE}, reproduced with a sub-interface: a new
 * getter with a value that the adapter does not know is a {@link MappingLoss}. The newer getters
 * the adapter maps are checked against the real classes in {@link MustangLatestTest}.
 */
class NewerMustangVersionTest {
  private static final Paniolo PANIOLO = Paniolo.create();
  private static final ZoneId  ZONE    = ZoneId.of("Europe/Berlin");
  private static final String  BT19    = "CURRENT-MUSTANG-BT19-20261030";

  /**
   * A getter a newer Mustang adds to IExportableTransaction, which the adapter does not know.
   */
  interface NewerTransaction
      extends IExportableTransaction {
    default String getFutureField() {
      return null;
    }
  }

  static final class NewerInvoice
      extends Invoice
      implements NewerTransaction {
    String futureField;

    @Override
    public String getFutureField() {
      return futureField;
    }
  }

  private static Date date(int year,
                           int month,
                           int day) {
    return Date.from(LocalDate.of(year,
                                  month,
                                  day)
                              .atStartOfDay(ZONE)
                              .toInstant());
  }

  private static NewerInvoice invoice(Product product) {
    var invoice = new NewerInvoice();
    invoice.setNumber("R-2026-0816")
           .setIssueDate(date(2026,
                              10,
                              30))
           .setDueDate(date(2026,
                            11,
                            13))
           .setDeliveryDate(date(2026,
                                 10,
                                 29))
           .setReferenceNumber("04011000-12345-03")
           .setSender(new TradeParty("Muster GmbH",
                                     "Musterstraße 1",
                                     "10115",
                                     "Berlin",
                                     "DE").setVATID("DE123456788")
                                          .setEmail("rechnung@example.org")
                                          .setContact(new Contact("Erika Muster",
                                                                  "+49 30 123456",
                                                                  "rechnung@example.org"))
                                          .addBankDetails(new BankDetails("DE89370400440532013000",
                                                                          "COBADEFFXXX")))
           .setRecipient(new TradeParty("Kunde GmbH",
                                        "Kundenweg 2",
                                        "20095",
                                        "Hamburg",
                                        "DE").setEmail("einkauf@example.org"))
           .addItem(new Item(product,
                             new BigDecimal("100.00"),
                             new BigDecimal("2")));
    return invoice;
  }

  private static Product product() {
    return new Product("Beratung",
                       null,
                       "HUR",
                       new BigDecimal("19"));
  }

  private static MustangInvoiceAdapter adapter() {
    return MustangInvoiceAdapter.builder()
                                .zone(ZONE)
                                .build();
  }

  @Test
  void reportsGettersTheAdapterDoesNotKnow() {
    var invoice = invoice(product());
    // An unknown getter without value loses nothing.
    assertTrue(adapter().map(invoice)
                        .isLossless());
    invoice.futureField = "a value of a newer Mustang version";
    var mapping = adapter().map(invoice);
    assertFalse(mapping.isLossless());
    assertEquals(List.of("IExportableTransaction.getFutureField"),
                 mapping.losses()
                        .stream()
                        .map(MappingLoss::getter)
                        .toList());
    assertTrue(mapping.losses()
                      .getFirst()
                      .reason()
                      .contains("built for Mustang " + MustangGetters.RELEASE),
               mapping.losses()::toString);
    var refused = assertThrows(IllegalArgumentException.class,
                               () -> adapter().toInvoice(invoice));
    assertTrue(refused.getMessage()
                      .contains("getFutureField"),
               refused::getMessage);
  }

  /**
   * The getters that the adapter reads by reflection exist but fail: each is a loss, not a missing value.
   */
  @Test
  void reportsMappedGettersThatCannotBeRead() {
    var failure = new IllegalStateException("not available");
    // Without @Override: Mustang 2.26.0 does not have these getters.
    var product = new Product("Beratung",
                              null,
                              "HUR",
                              new BigDecimal("19")) {
      public String getIndustryAssignedID() {
        throw failure;
      }
    };
    var invoice = new Invoice() {
      public Date getTaxPointDate() {
        throw failure;
      }

      public String getAccountingReference() {
        throw failure;
      }
    };
    var source = invoice(product);
    invoice.setNumber(source.getNumber())
           .setIssueDate(source.getIssueDate())
           .setDueDate(source.getDueDate())
           .setDeliveryDate(source.getDeliveryDate())
           .setReferenceNumber(source.getReferenceNumber())
           .setSender((TradeParty) source.getSender())
           .setRecipient((TradeParty) source.getRecipient())
           .addItem(new Item(product,
                             new BigDecimal("100.00"),
                             new BigDecimal("2")));
    ((TradeParty) invoice.getSender()).getBankDetails()
                                      .set(0,
                                           new BankDetails("DE89370400440532013000",
                                                           "COBADEFFXXX") {
                                             public String getProprietaryID() {
                                               throw failure;
                                             }
                                           });
    var mapping = adapter().map(invoice);
    // Each getter once, although the number of an account is read several times.
    assertEquals(List.of("IExportableTransaction.getAccountingReference",
                         "IExportableTransaction.getTaxPointDate",
                         "IZUGFeRDExportableProduct.getIndustryAssignedID",
                         "IZUGFeRDTradeSettlementPayment.getProprietaryID"),
                 mapping.losses()
                        .stream()
                        .map(MappingLoss::getter)
                        .sorted()
                        .toList(),
                 mapping.losses()::toString);
    assertTrue(mapping.losses()
                      .stream()
                      .allMatch(loss -> loss.reason()
                                            .contains("cannot be read") && loss.subject() != null),
               mapping.losses()::toString);
    assertThrows(IllegalArgumentException.class,
                 () -> adapter().toInvoice(invoice));
  }

  /**
   * The export interfaces whose getters the adapter checks.
   */
  static final List<Class<?>> EXPORT_INTERFACES = List.of(IExportableTransaction.class,
                                                          IZUGFeRDExportableTradeParty.class,
                                                          IZUGFeRDExportableContact.class,
                                                          IZUGFeRDLegalOrganisation.class,
                                                          IZUGFeRDExportableItem.class,
                                                          IZUGFeRDExportableProduct.class,
                                                          IZUGFeRDAllowanceCharge.class,
                                                          IZUGFeRDLogisticsServiceCharge.class,
                                                          IZUGFeRDTradeSettlementPayment.class,
                                                          IZUGFeRDTradeSettlementDebit.class,
                                                          IZUGFeRDPaymentTerms.class,
                                                          IZUGFeRDPaymentDiscountTerms.class);

  /**
   * Getters of newer Mustang versions that were reviewed and are deliberately not mapped; a set
   * value is reported as loss by the adapter. Empty: every new getter found so far is mapped.
   */
  static final Set<String> REVIEWED_UNMAPPED = Set.of();

  static Set<String> getters(Class<?> type) {
    Set<String> getters = new TreeSet<>();
    for (Method method : type.getMethods()) {
      String name = method.getName();
      if (method.getParameterCount() == 0 && method.getReturnType() != void.class && (name.startsWith("get") || name.startsWith("is") || name.equals("rebateAgreementExists"))) {
        getters.add(name);
      }
    }
    return getters;
  }

  /**
   * Runs against every Mustang version of the test matrix (see the module README): with the
   * release the adapter is built for, the getters are exactly the known ones; with a newer version,
   * no known getter is gone, and every new one is mapped or reviewed.
   */
  @Test
  void knowsTheGettersOfTheMustangVersionAtRuntime() {
    var problems = new java.util.ArrayList<String>();
    for (Class<?> type : EXPORT_INTERFACES) {
      Set<String> runtime = getters(type);
      Set<String> release = new TreeSet<>(MustangGetters.RELEASE_GETTERS.get(type.getSimpleName()));
      Set<String> newer   = MustangGetters.NEWER_GETTERS.getOrDefault(type.getSimpleName(),
                                                                      Set.of());
      // A removed getter would fail the adapter at runtime (NoSuchMethodError).
      for (String getter : release) {
        if (!runtime.contains(getter)) {
          problems.add("removed: " + type.getSimpleName() + "." + getter);
        }
      }
      for (String getter : runtime) {
        String qualified = type.getSimpleName() + "." + getter;
        if (!release.contains(getter) && !newer.contains(getter) && !REVIEWED_UNMAPPED.contains(qualified)) {
          problems.add("new and not reviewed: " + qualified);
        }
      }
    }
    assertEquals(List.of(),
                 problems,
                 "Mustang " + MustangLatestTest.version() + ": map the new getters (MustangGetters.NEWER_GETTERS) or review them (REVIEWED_UNMAPPED)");
    // Every getter of a newer version that the adapter maps is documented.
    MustangGetters.NEWER_GETTERS.forEach((type, names) -> names.forEach(getter -> assertTrue(MustangInvoiceAdapter.FIELDS.stream()
                                                                                                                   .anyMatch(field -> field.getter()
                                                                                                                                           .equals(type + "." + getter)),
                                                                                                type + "." + getter)));
  }

  @Test
  void theKnownGettersAreThoseOfTheRelease() {
    // Meaningful with the release only; a newer version has more getters.
    org.junit.jupiter.api.Assumptions.assumeFalse(MustangLatestTest.newer(),
                                                  "runs with Mustang " + MustangGetters.RELEASE + " only");
    for (Class<?> type : EXPORT_INTERFACES) {
      assertEquals(getters(type),
                   new TreeSet<>(MustangGetters.RELEASE_GETTERS.get(type.getSimpleName())),
                   type::getSimpleName);
    }
  }
}
