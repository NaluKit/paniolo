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
package io.github.nalukit.paniolo.json;

import io.github.nalukit.paniolo.model.Invoice;
import io.github.nalukit.paniolo.model.common.AdditionalSupportingDocument;
import io.github.nalukit.paniolo.model.common.Address;
import io.github.nalukit.paniolo.model.common.Attachment;
import io.github.nalukit.paniolo.model.common.Contact;
import io.github.nalukit.paniolo.model.common.AccountIdType;
import io.github.nalukit.paniolo.model.common.CreditTransfer;
import io.github.nalukit.paniolo.model.common.DeliveryInformation;
import io.github.nalukit.paniolo.model.common.DocumentTotals;
import io.github.nalukit.paniolo.model.common.ElectronicAddress;
import io.github.nalukit.paniolo.model.common.InvoiceLine;
import io.github.nalukit.paniolo.model.common.Party;
import io.github.nalukit.paniolo.model.common.Payee;
import io.github.nalukit.paniolo.model.common.PaymentInstruction;
import io.github.nalukit.paniolo.model.common.TaxCategory;
import io.github.nalukit.paniolo.model.common.value.AllowanceChargeIdentification;
import io.github.nalukit.paniolo.model.common.value.Country;
import io.github.nalukit.paniolo.model.common.value.CurrencyCode;
import io.github.nalukit.paniolo.model.common.value.DateTimeQualifier;
import io.github.nalukit.paniolo.model.common.value.DutyTaxFeeCategory;
import io.github.nalukit.paniolo.model.common.value.InvoiceTypeCode;
import io.github.nalukit.paniolo.model.common.value.PaymentMeansCode;
import io.github.nalukit.paniolo.model.common.value.TextSubjectQualifier;
import io.github.nalukit.paniolo.model.common.value.UnitCode;
import io.github.nalukit.paniolo.model.extended.ExtendedInformation;
import io.github.nalukit.paniolo.model.extended.LineExtension;
import io.github.nalukit.paniolo.model.extended.LineSubtype;
import io.github.nalukit.paniolo.model.extended.OtherTax;
import io.github.nalukit.paniolo.model.extended.PaymentTerm;
import io.github.nalukit.paniolo.model.extended.PaymentTermsAdjustment;
import io.github.nalukit.paniolo.model.extended.PriceType;
import io.github.nalukit.paniolo.model.extended.TaxExchangeRate;
import io.github.nalukit.paniolo.model.order.OrderTypeCode;
import io.github.nalukit.paniolo.model.order.OrderXProfile;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDate;
import java.util.List;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PanioloJsonTest {
  private static final PanioloJson JSON = PanioloJson.create();

  static Invoice invoice() {
    var seller = Party.create()
                      .name("Muster GmbH")
                      .address(Address.create()
                                      .street("Musterstraße 1")
                                      .city("Berlin")
                                      .postalCode("10115")
                                      .country(Country.DE)
                                      .build())
                      .vatId("DE123456788")
                      .electronicAddress(ElectronicAddress.create()
                                                          .value("rechnung@example.org")
                                                          .schemeId("EM")
                                                          .build())
                      .contact(Contact.create()
                                      .name("Erika Muster")
                                      .telephone("+49 30 123456")
                                      .email("rechnung@example.org")
                                      .build())
                      .build();
    var buyer = Party.create()
                     .name("Kunde GmbH")
                     .address(Address.create()
                                     .street("Kundenweg 2")
                                     .city("Hamburg")
                                     .postalCode("20095")
                                     .country(Country.DE)
                                     .build())
                     .electronicAddress(ElectronicAddress.create()
                                                         .value("einkauf@example.org")
                                                         .schemeId("EM")
                                                         .build())
                     .build();
    return Invoice.create()
                  .number("R-2026-1")
                  .issueDate(LocalDate.of(2026,
                                          10,
                                          27))
                  .dueDate(LocalDate.of(2026,
                                        11,
                                        10))
                  .buyerReference("04011000-12345-03")
                  .seller(seller)
                  .buyer(buyer)
                  .delivery(DeliveryInformation.create()
                                               .actualDeliveryDate(LocalDate.of(2026,
                                                                                10,
                                                                                26))
                                               .build())
                  .paymentInstruction(PaymentInstruction.create()
                                                        .meansCode(PaymentMeansCode.CODE_58)
                                                        .addCreditTransfer(CreditTransfer.create()
                                                                                         .iban("DE89370400440532013000")
                                                                                         .accountName("Muster GmbH")
                                                                                         .build())
                                                        .build())
                  .addSupportingDocument(new AdditionalSupportingDocument("Stundenzettel",
                                                                          "Oktober",
                                                                          null,
                                                                          new Attachment(new byte[] { 1,
                                                                                                      2,
                                                                                                      3 },
                                                                                         "application/pdf",
                                                                                         "stunden.pdf")))
                  .addLine(InvoiceLine.create()
                                      .id("1")
                                      .name("Beratung")
                                      .quantity(new BigDecimal("2.5"))
                                      .unitCode("HUR")
                                      .netUnitPrice(new BigDecimal("100.10"))
                                      .tax(TaxCategory.standard(new BigDecimal("19")))
                                      .build())
                  .build();
  }

  @Test
  void keepsTheInsuranceTaxApartFromVat() {
    var tax = OtherTax.insuranceTax("S",
                                    new BigDecimal("19"),
                                    new BigDecimal("137.58"));
    var extended = ExtendedInformation.create()
                                      .addOtherTax(tax)
                                      .build();
    var read = JSON.read(JSON.toJson(extended),
                         ExtendedInformation.class);
    assertEquals(extended,
                 read);
    assertEquals(List.of(tax),
                 read.otherTaxes());
    assertEquals(new BigDecimal("26.14"),
                 read.otherTaxes()
                     .get(0)
                     .amount());
    var line = LineExtension.create()
                            .addOtherTax(tax)
                            .build();
    assertEquals(line,
                 JSON.read(JSON.toJson(line),
                           LineExtension.class));
    // JSON written before other taxes existed has no such member.
    assertEquals(List.of(),
                 JSON.read("{}",
                           ExtendedInformation.class)
                     .otherTaxes());
  }

  @Test
  void keepsTheCalculatedDiscountAmount() {
    var term = new PaymentTerm("Skonto",
                               null,
                               null,
                               null,
                               new PaymentTermsAdjustment(null,
                                                          14,
                                                          new BigDecimal("1190.00"),
                                                          new BigDecimal("3"),
                                                          null).withComputedAmount());
    var read = JSON.read(JSON.toJson(term),
                         PaymentTerm.class);
    assertEquals(term,
                 read);
    assertEquals(new BigDecimal("35.70"),
                 read.discount()
                     .amount());
  }

  @Test
  void storesAndLoadsAnInvoice() {
    var    invoice = invoice();
    String json    = JSON.toJson(invoice);
    assertEquals(invoice,
                 JSON.read(json,
                           Invoice.class));
    assertEquals(invoice,
                 JSON.read(JSON.toBytes(invoice),
                           Invoice.class));
    assertEquals(invoice,
                 JSON.read(new ByteArrayInputStream(JSON.toBytes(invoice)),
                           Invoice.class));
    assertEquals(invoice,
                 JSON.read(JSON.toPrettyJson(invoice),
                           Invoice.class));
    assertEquals(invoice.totals(),
                 JSON.read(json,
                           Invoice.class)
                     .totals());
    // Codes, ISO dates, exact decimals; no derived values and no nulls.
    for (String expected : List.of("\"typeCode\":\"380\"",
                                   "\"unitCode\":\"HUR\"",
                                   "\"currencyCode\":\"EUR\"",
                                   "\"code\":\"S\"",
                                   "\"meansCode\":\"58\"",
                                   "\"country\":\"DE\"",
                                   "\"issueDate\":\"2026-10-27\"",
                                   "\"quantity\":2.5",
                                   "\"netUnitPrice\":100.10",
                                   "\"content\":\"AQID\"")) {
      assertTrue(json.contains(expected),
                 () -> expected + " in " + json);
    }
    for (String absent : List.of("null",
                                 "countryOnly",
                                 "totals",
                                 "payableAmount")) {
      assertFalse(json.contains(absent),
                  () -> absent + " in " + json);
    }
  }

  @Test
  void keepsTheKindOfThePaymentAccount() {
    var iban        = new CreditTransfer("DE89370400440532013000",
                                         "Muster GmbH",
                                         "COBADEFFXXX");
    var proprietary = CreditTransfer.proprietary("EXAMPLE-ACCOUNT",
                                                 "Muster GmbH",
                                                 null);
    // The kind is stored only for a proprietary account.
    String ibanJson = JSON.toJson(iban);
    assertFalse(ibanJson.contains("idType"),
                ibanJson);
    assertEquals(iban,
                 JSON.read(ibanJson,
                           CreditTransfer.class));
    String proprietaryJson = JSON.toJson(proprietary);
    assertTrue(proprietaryJson.contains("\"idType\":\"PROPRIETARY\""),
               proprietaryJson);
    assertEquals(proprietary,
                 JSON.read(proprietaryJson,
                           CreditTransfer.class));
    // Stored before the kind existed: an IBAN, as the writer always wrote it.
    var legacy = JSON.read("{\"iban\":\"EXAMPLE-ACCOUNT\",\"accountName\":\"Muster GmbH\"}",
                           CreditTransfer.class);
    assertEquals(AccountIdType.IBAN,
                 legacy.idType());
    assertEquals(new CreditTransfer("EXAMPLE-ACCOUNT",
                                    "Muster GmbH",
                                    null),
                 legacy);
  }

  @Test
  void storesPayeeIdentifierSchemes() {
    var payee = Payee.create()
                     .name("Factoring AG")
                     .identifier("4000001000029",
                                 "0088")
                     .legalRegistrationId("123456782",
                                          "0002")
                     .build();
    // Payee (BG-10) as stored, followed by the payee written by earlier versions without schemes.
    String stored = JSON.toJson(invoice())
                        .replaceFirst("\\{",
                                      "{\"payee\":{\"name\":\"Factoring AG\",\"identifier\":\"4000001000029\",\"identifierSchemeId\":\"0088\",\"legalRegistrationId\":\"123456782\",\"legalRegistrationSchemeId\":\"0002\"},");
    var invoice = JSON.read(stored,
                            Invoice.class);
    assertEquals(payee,
                 invoice.payee());
    String json = JSON.toJson(invoice);
    assertTrue(json.contains("\"identifierSchemeId\":\"0088\""),
               json);
    assertTrue(json.contains("\"legalRegistrationSchemeId\":\"0002\""),
               json);
    assertEquals(invoice,
                 JSON.read(json,
                           Invoice.class));
    // JSON stored before the schemes existed still loads; the schemes are null then.
    String old = json.replace(",\"identifierSchemeId\":\"0088\"",
                              "")
                     .replace(",\"legalRegistrationSchemeId\":\"0002\"",
                              "");
    assertEquals(new Payee("Factoring AG",
                           "4000001000029",
                           "123456782"),
                 JSON.read(old,
                           Invoice.class)
                     .payee());
  }

  @Test
  void writesEveryCodeAsItsCode() {
    var mapper = PanioloJson.configure(tools.jackson.databind.json.JsonMapper.builder())
                            .build();
    for (Enum<?>[] values : new Enum<?>[][] { UnitCode.values(),
                                              CurrencyCode.values(),
                                              InvoiceTypeCode.values(),
                                              PaymentMeansCode.values(),
                                              DutyTaxFeeCategory.values(),
                                              TextSubjectQualifier.values(),
                                              DateTimeQualifier.values(),
                                              AllowanceChargeIdentification.values(),
                                              OrderTypeCode.values(),
                                              Country.values() }) {
      for (Enum<?> value : values) {
        try {
          String json = mapper.writeValueAsString(value);
          Object read = mapper.readValue(json,
                                         value.getDeclaringClass());
          assertEquals(value,
                       read,
                       json);
        } catch (Exception e) {
          throw new AssertionError(value.toString(),
                                   e);
        }
      }
    }
  }

  @Test
  void rejectsInvalidDocumentsWithTheMessageOfTheModel() {
    String json = JSON.toJson(invoice());
    var unknownUnit = assertThrows(IllegalArgumentException.class,
                                   () -> JSON.read(json.replace("\"HUR\"",
                                                                "\"NO-UNIT\""),
                                                   Invoice.class));
    assertTrue(unknownUnit.getMessage()
                          .contains("Unknown unit code: NO-UNIT"),
               unknownUnit::getMessage);
    var unknownProperty = assertThrows(IllegalArgumentException.class,
                                       () -> JSON.read(json.replace("\"number\":",
                                                                    "\"nummer\":\"R-2026-1\",\"number\":"),
                                                       Invoice.class));
    assertTrue(unknownProperty.getMessage()
                              .contains("nummer"),
               unknownProperty::getMessage);
    var model = assertThrows(IllegalArgumentException.class,
                             () -> JSON.read(json.replace("\"postalCode\":\"10115\",",
                                                          "\"postalCode\":\" \","),
                                             Invoice.class));
    assertTrue(model.getMessage()
                    .contains("postalCode must not be blank (Address)"),
               model::getMessage);
    // A missing post code is allowed; EN 16931 requires the country of an address only.
    assertNull(JSON.read(json.replace("\"postalCode\":\"10115\",",
                                      ""),
                         Invoice.class)
                   .seller()
                   .address()
                   .postalCode());
    assertThrows(IllegalArgumentException.class,
                 () -> JSON.read("{",
                                 Invoice.class));
    assertThrows(IllegalArgumentException.class,
                 () -> JSON.read(json + "{}",
                                 Invoice.class));
  }

  /**
   * Jackson takes a number, also as text, for the position of the constant by default: the country 1
   * would be Egypt.
   */
  @Test
  void rejectsNumbersForEnums() {
    String json = JSON.toJson(invoice());
    for (String number : List.of("0",
                                 "1",
                                 "\"1\"")) {
      var country = assertThrows(IllegalArgumentException.class,
                                 () -> JSON.read(json.replaceFirst("\"country\":\"DE\"",
                                                                   "\"country\":" + number),
                                                 Invoice.class),
                                 number);
      assertTrue(country.getMessage()
                        .startsWith("Invalid Paniolo JSON: Unknown Country: " + number.replace("\"",
                                                                                              "") + " at ") && country.getMessage()
                                                                                                                      .contains("[\"country\"]"),
                 country::getMessage);
      // All enums that are stored by their constant name.
      for (var type : List.of(Country.class,
                              AccountIdType.class,
                              LineSubtype.class,
                              PriceType.class,
                              OrderXProfile.class)) {
        assertThrows(IllegalArgumentException.class,
                     () -> JSON.read(number,
                                     type),
                     type.getSimpleName() + " " + number);
        for (var constant : type.getEnumConstants()) {
          assertEquals(constant,
                       JSON.read(JSON.toJson(constant),
                                 type));
        }
      }
    }
  }

  @Test
  void loadsHandWrittenJson() {
    // Empty lists and defaults may be left out; decimals may be strings.
    String json = """
                  {
                    "number": "R-2026-2",
                    "issueDate": "2026-10-27",
                    "typeCode": "380",
                    "currencyCode": "EUR",
                    "processControl": {
                      "businessProcessId": "urn:fdc:peppol.eu:2017:poacc:billing:01:1.0",
                      "specificationId": "urn:cen.eu:en16931:2017#compliant#urn:xeinkauf.de:kosit:xrechnung_3.0"
                    },
                    "buyerReference": "04011000-12345-03",
                    "seller": {
                      "name": "Muster GmbH",
                      "address": { "street": "Musterstraße 1", "city": "Berlin", "postalCode": "10115", "country": "DE" },
                      "vatId": "DE123456788"
                    },
                    "buyer": {
                      "name": "Kunde GmbH",
                      "address": { "street": "Kundenweg 2", "city": "Hamburg", "postalCode": "20095", "country": "DE" }
                    },
                    "lines": [
                      {
                        "id": "1",
                        "name": "Beratung",
                        "quantity": 2,
                        "unitCode": "HUR",
                        "netUnitPrice": "100.00",
                        "priceBaseQuantity": 1,
                        "tax": { "code": "S", "rate": 19 }
                      }
                    ],
                    "paidAmount": 0
                  }
                  """;
    var invoice = JSON.read(json,
                            Invoice.class);
    assertEquals(new BigDecimal("238.00"),
                 invoice.totals()
                        .payableAmount());
    assertTrue(invoice.notes()
                      .isEmpty());
    assertEquals(invoice,
                 JSON.read(JSON.toJson(invoice),
                           Invoice.class));
  }

  private static String fixture(String name) {
    try (InputStream input = PanioloJsonTest.class.getResourceAsStream("/json/" + name)) {
      return new String(input.readAllBytes(),
                        StandardCharsets.UTF_8);
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  @Test
  void storesRepresentativesOnlyWhenThereAreSome() {
    var party = Party.create()
                     .name("Muster GmbH")
                     .address(Address.create()
                                     .street("Musterstraße 1")
                                     .city("Berlin")
                                     .postalCode("10115")
                                     .country(Country.DE)
                                     .build());
    String without = JSON.toJson(party.build());
    assertFalse(without.contains("representatives"),
                without);
    assertFalse(without.contains("representativesLabel"),
                without);
    var with = party.addRepresentative("Erika Muster")
                    .addRepresentative("Max Beispiel")
                    .representativesLabel("Vorstand")
                    .build();
    String json = JSON.toJson(with);
    assertTrue(json.contains("\"representatives\":[\"Erika Muster\",\"Max Beispiel\"]"),
               json);
    assertEquals(with,
                 JSON.read(json,
                           Party.class));
    assertEquals(List.of(),
                 JSON.read(without,
                           Party.class)
                     .representatives());
  }

  @Test
  void loadsAndWritesStoredJsonUnchanged() {
    // Written by Paniolo 1.0.0-rc01 (Jackson 2): codes, decimals with scale, dates, Base64.
    String stored  = fixture("invoice.json");
    var    invoice = JSON.read(stored,
                               Invoice.class);
    assertEquals(invoice(),
                 invoice);
    assertEquals(stored,
                 JSON.toJson(invoice));
    assertEquals(new BigDecimal("100.10"),
                 invoice.lines()
                        .getFirst()
                        .netUnitPrice());
    assertEquals(new BigDecimal("0.00"),
                 invoice.paidAmount());
    assertArrayEquals(new byte[] { 1,
                                   2,
                                   3 },
                      invoice.supportingDocuments()
                             .getFirst()
                             .attachment()
                             .content());
  }

  @Test
  void readsNullListsAndNullPrimitivesAsDefaults() {
    String stored = fixture("invoice.json")
        .replace("\"notes\":[],",
                 "\"notes\":null,")
        .replace("\"cashDiscounts\":[],",
                 "")
        .replace("\"adjustments\":[],\"supportingDocuments\"",
                 "\"adjustments\":[{\"charge\":null,\"amount\":5.00,\"reason\":\"Rabatt\",\"tax\":{\"code\":\"S\",\"rate\":19}}],\"supportingDocuments\"");
    var invoice = JSON.read(stored,
                            Invoice.class);
    assertTrue(invoice.notes()
                      .isEmpty());
    assertTrue(invoice.cashDiscounts()
                      .isEmpty());
    // A null primitive is its default value, as with Paniolo 1.0.0-rc01: false is an allowance.
    assertFalse(invoice.adjustments()
                       .getFirst()
                       .charge());
  }

  @Test
  void namesTheLocationOfAnError() {
    String stored = fixture("invoice.json");
    var unknownUnit = assertThrows(IllegalArgumentException.class,
                                   () -> JSON.read(stored.replace("\"HUR\"",
                                                                  "\"NO-UNIT\""),
                                                   Invoice.class));
    assertTrue(unknownUnit.getMessage()
                          .startsWith("Invalid Paniolo JSON: Unknown unit code: NO-UNIT at ") &&
               unknownUnit.getMessage()
                          .contains("[\"lines\"]") &&
               unknownUnit.getMessage()
                          .contains("[\"unitCode\"]"),
               unknownUnit::getMessage);
    var unknownProperty = assertThrows(IllegalArgumentException.class,
                                       () -> JSON.read(stored.replace("\"number\":",
                                                                      "\"nummer\":\"R-2026-1\",\"number\":"),
                                                       Invoice.class));
    assertTrue(unknownProperty.getMessage()
                              .contains("[\"nummer\"]"),
               unknownProperty::getMessage);
    var trailing = assertThrows(IllegalArgumentException.class,
                                () -> JSON.read(stored + "\n{}",
                                                Invoice.class));
    assertTrue(trailing.getMessage()
                       .startsWith("Invalid Paniolo JSON: ") &&
               trailing.getMessage()
                       .contains("line 2, column"),
               trailing::getMessage);
    var malformed = assertThrows(IllegalArgumentException.class,
                                 () -> JSON.read("{\n\"number\": ",
                                                 Invoice.class));
    assertTrue(malformed.getMessage()
                        .contains("line 2"),
               malformed::getMessage);
    var notAString = assertThrows(IllegalArgumentException.class,
                                  () -> JSON.read(stored.replace("\"typeCode\":\"380\"",
                                                                 "\"typeCode\":380"),
                                                  Invoice.class));
    assertTrue(notAString.getMessage()
                         .contains("A invoice type code must be a string") &&
               notAString.getMessage()
                         .contains("[\"typeCode\"]"),
               notAString::getMessage);
    var model = assertThrows(IllegalArgumentException.class,
                             () -> JSON.read(stored.replace("\"postalCode\":\"10115\",",
                                                            "\"postalCode\":\" \",")
                                                   .getBytes(StandardCharsets.UTF_8),
                                             Invoice.class));
    assertTrue(model.getMessage()
                    .startsWith("postalCode must not be blank (Address) at ") &&
               model.getMessage()
                    .contains("[\"seller\"]") &&
               model.getMessage()
                    .contains("[\"address\"] (line 1, column "),
               model::getMessage);
  }

  /**
   * Reads a changed invoice from a string, bytes, and a stream; every way must fail with the same
   * message, and nothing a log would show may contain the secret. Returns the message.
   */
  private static String failureOf(String json) {
    String text = null;
    for (var read : List.<Supplier<Invoice>>of(() -> JSON.read(json,
                                                               Invoice.class),
                                               () -> JSON.read(json.getBytes(StandardCharsets.UTF_8),
                                                               Invoice.class),
                                               () -> JSON.read(new ByteArrayInputStream(json.getBytes(StandardCharsets.UTF_8)),
                                                               Invoice.class))) {
      var error = assertTimeoutPreemptively(Duration.ofSeconds(5),
                                            () -> assertThrows(IllegalArgumentException.class,
                                                               read::get));
      if (text == null) {
        text = error.getMessage();
      }
      // Jackson counts the column in characters for a string, otherwise in bytes.
      assertEquals(text.replaceAll("column \\d+",
                                   "column"),
                   error.getMessage()
                        .replaceAll("column \\d+",
                                    "column"));
      var log = new StringWriter();
      error.printStackTrace(new PrintWriter(log,
                                            true));
      assertFalse(log.toString()
                     .contains("SECRET"),
                  log::toString);
      assertFalse(log.toString()
                     .contains("DE89370400440532013000"),
                  log::toString);
      assertFalse(log.toString()
                     .contains("98765"),
                  log::toString);
      assertNull(error.getCause());
    }
    return text;
  }

  /**
   * The model names the values it rejects; the JSON says the same without them, with the type, path, and
   * position.
   */
  @Test
  void messagesOfTheModelDoNotQuoteTheDocument() {
    String stored = fixture("invoice.json").replace("{\"id\":\"1\"",
                                                    "{\"id\":\"SECRET: 1\"");
    assertTrue(stored.contains("SECRET"));
    var changes = List.of(List.of("\"netUnitPrice\":100.10",
                                  "\"netUnitPrice\":-98765.43",
                                  "Line ...: netUnitPrice must not be negative (BR-27); only the Factur-X profiles EXTENDED and EXTENDED-CTC-FR allow negative prices (Invoice) at line 1, column "),
                          List.of("\"netUnitPrice\":100.10",
                                  "\"netUnitPrice\":100.10,\"statedNetAmount\":98765.43",
                                  "Line ...: stated net amount ... differs from quantity x net price by more than the rounding of the net price explains (InvoiceLine) at "),
                          List.of("\"unitCode\":\"HUR\",",
                                  "",
                                  "unitCode (BT-130) is missing (Invoice) at "),
                          List.of("\"quantity\":2.5,",
                                  "",
                                  "quantity (BT-129) is missing (InvoiceLine) at "),
                          List.of("\"mimeCode\":\"application/pdf\"",
                                  "\"mimeCode\":\"SECRET\"",
                                  "Unsupported attachment MIME code: ... (Attachment) at "),
                          List.of("\"notes\":[]",
                                  "\"notes\":[{\"subjectCode\":\"SECRET\",\"text\":\"SECRET\"}]",
                                  "Note subject code must be a UNTDID 4451 code: ... (InvoiceNote) at "));
    for (var change : changes) {
      assertTrue(stored.contains(change.get(0)),
                 change.get(0));
      String message = failureOf(stored.replace(change.get(0),
                                                change.get(1)));
      assertTrue(message.startsWith(change.get(2)),
                 message);
    }
    // Without JSON, the message names the values.
    assertEquals("Line SECRET: 1: quantity (BT-129)",
                 assertThrows(NullPointerException.class,
                              () -> InvoiceLine.create()
                                               .id("SECRET: 1")
                                               .name("Beratung")
                                               .netUnitPrice(java.math.BigDecimal.ONE)
                                               .build()).getMessage());
    var totals = assertThrows(IllegalArgumentException.class,
                              () -> JSON.read("""
                                              {"lineTotal": 1, "taxBasisTotal": 1, "taxTotal": 98765.43,
                                               "vatBreakdowns": [{"tax": {"code": "S", "rate": 19}, "taxableAmount": 1, "taxAmount": 0.19}]}
                                              """,
                                              DocumentTotals.class));
    assertTrue(totals.getMessage()
                     .startsWith("Total VAT amount ... differs from the sum of the VAT breakdown ... (BR-CO-14) (DocumentTotals) at "),
               totals::getMessage);
  }

  /**
   * Another parser may take the first of two values, so a document with both is ambiguous.
   */
  @Test
  void rejectsPropertiesThatAreGivenTwice() {
    String stored = fixture("invoice.json").strip();
    String number = "\"number\":\"R-2026-1\"";
    assertTrue(stored.startsWith("{" + number));
    String root = "Invalid Paniolo JSON: The property \"number\" is given more than once at line 1, column ";
    for (String json : List.of("{\"number\":\"SECRET\"," + stored.substring(1),
                               stored.replace(number,
                                              number + ",\"number\":\"SECRET\""),
                               stored.substring(0,
                                                stored.length() - 1) + ",\"number\":\"SECRET\"}",
                               stored.substring(0,
                                                stored.length() - 1) + ",\"num\\u0062er\":\"SECRET\"}",
                               // Also the same value twice, and null.
                               "{" + number + "," + stored.substring(1),
                               "{\"number\":null," + stored.substring(1))) {
      String message = failureOf(json);
      assertTrue(message.startsWith(root),
                 message);
    }
    String name = "\"name\":\"Muster GmbH\"";
    assertTrue(stored.contains(name));
    for (String json : List.of(stored.replaceFirst(name,
                                                   "\"name\":\"SECRET\"," + name),
                               stored.replaceFirst(name,
                                                   name + ",\"name\":\"SECRET\""))) {
      String message = failureOf(json);
      assertTrue(message.startsWith("Invalid Paniolo JSON: The property \"name\" is given more than once at ") &&
                 message.contains("[\"seller\"] (line 1, column "),
                 message);
    }
    String line = failureOf(stored.replace("\"netUnitPrice\":100.10",
                                           "\"netUnitPrice\":100.10,\"netUnitPrice\":98765.43"));
    assertTrue(line.contains("[\"lines\"]") && line.contains("The property \"netUnitPrice\""),
               line);
  }

  @Test
  void rejectsDecimalsThatAreTooLongWithoutExponent() {
    String stored = fixture("invoice.json");
    for (String number : List.of("8E+200000000",
                                 "8E200000000",
                                 "8E-200000000",
                                 "\"8E+200000000\"",
                                 "0E-200000000",
                                 "1E+64",
                                 "1".repeat(65),
                                 "\"" + "1".repeat(65) + "\"",
                                 "-" + "1".repeat(64),
                                 "0." + "1".repeat(63))) {
      String message = failureOf(stored.replace("\"quantity\":2.5",
                                                "\"quantity\":" + number));
      assertTrue(message.startsWith("Invalid Paniolo JSON: A number has ") &&
                 message.contains(" characters without exponent, at most 64 are allowed at ") &&
                 message.contains("[\"quantity\"]"),
                 () -> number + ": " + message);
    }
    // Amounts at the top level and rates deep in the model.
    assertTrue(failureOf(stored.replace("\"paidAmount\":0.00",
                                        "\"paidAmount\":1E+200000000")).contains("[\"paidAmount\"]"));
    assertTrue(failureOf(stored.replace("\"rate\":19",
                                        "\"rate\":1E+200000000")).contains("[\"rate\"]"));
    var rate = assertThrows(IllegalArgumentException.class,
                            () -> JSON.read("{\"rate\":1E+400000000}",
                                            TaxExchangeRate.class));
    assertTrue(rate.getMessage()
                   .contains("[\"rate\"]"),
               rate::getMessage);
    // The own mapper of an application has the same limit.
    var mapper = PanioloJson.configure(tools.jackson.databind.json.JsonMapper.builder())
                            .build();
    assertThrows(tools.jackson.core.JacksonException.class,
                 () -> mapper.readValue("{\"rate\":1E+400000000}",
                                        TaxExchangeRate.class));
  }

  @Test
  void keepsDecimalsUpToTheLimit() {
    for (String number : List.of("1.0843",
                                 "\"1.0843\"",
                                 "12E-1",
                                 "1E+2",
                                 "1".repeat(64),
                                 "0." + "1".repeat(62))) {
      var expected = new BigDecimal(number.replace("\"",
                                                   ""));
      var rate = JSON.read("{\"rate\":" + number + "}",
                           TaxExchangeRate.class);
      assertEquals(expected,
                   rate.rate());
      assertEquals(0,
                   expected.compareTo(JSON.read(JSON.toJson(rate),
                                                TaxExchangeRate.class)
                                          .rate()),
                   number);
    }
  }

  @Test
  void messagesDoNotQuoteTheDocument() {
    String stored = fixture("invoice.json");
    // Syntax: the position, but nothing of the text before or after it.
    String syntax = failureOf(stored.replace("\"iban\":\"DE89370400440532013000\"",
                                             "\"iban\":\"SECRET\" X"));
    assertTrue(syntax.contains("Unexpected character ('X'") &&
               syntax.contains("(line 1, column "),
               syntax);
    String token = failureOf(stored.replace("\"iban\":\"DE89370400440532013000\"",
                                            "\"iban\":SECRET"));
    assertTrue(token.contains("The JSON is malformed at ") &&
               token.contains("[\"creditTransfers\"]") &&
               token.contains("(line 1, column "),
               token);
    assertTrue(failureOf("SECRET").startsWith("Invalid Paniolo JSON: The JSON is malformed at line 1"));
    // Types: the property and the expected type, but not the value.
    String number = failureOf(stored.replace("\"quantity\":2.5",
                                             "\"quantity\":\"SECRET\""));
    assertTrue(number.startsWith("Invalid Paniolo JSON: The value is no valid BigDecimal at ") && number.contains("[\"quantity\"]"),
               number);
    String object = failureOf(stored.replaceFirst("\"contact\":\\{[^}]*}",
                                                  "\"contact\":\"SECRET\""));
    assertTrue(object.startsWith("Invalid Paniolo JSON: The value is no valid Contact at ") && object.contains("[\"contact\"]"),
               object);
    String content = failureOf(stored.replace("\"content\":\"AQID\"",
                                              "\"content\":\"SECRET-1?\""));
    assertTrue(content.contains("[\"content\"]"),
               content);
    // Model checks and codes keep their message; a code is quoted up to 40 characters.
    String blank = failureOf(stored.replace("\"postalCode\":\"10115\",",
                                            "\"postalCode\":\" \","));
    assertTrue(blank.startsWith("postalCode must not be blank (Address) at ") && blank.contains("[\"address\"]"),
               blank);
    String country = failureOf(stored.replace("\"country\":\"DE\"",
                                              "\"country\":\"XX\""));
    assertTrue(country.startsWith("Invalid Paniolo JSON: Unknown Country: XX at "),
               country);
    String unit = failureOf(stored.replace("\"HUR\"",
                                           "\"" + "U".repeat(1_000) + "\""));
    assertTrue(unit.contains("Unknown unit code: " + "U".repeat(40) + "... at "),
               unit);
  }

  @Test
  void reportsAFailingStreamAsIoError() {
    var failing = new InputStream() {
      @Override
      public int read()
          throws IOException {
        throw new IOException("disk gone");
      }
    };
    var error = assertThrows(UncheckedIOException.class,
                             () -> JSON.read(failing,
                                             Invoice.class));
    assertEquals("disk gone",
                 error.getCause()
                      .getMessage());
    assertInstanceOf(IOException.class,
                     error.getCause());
  }
}
