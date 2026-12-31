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
package io.github.nalukit.paniolo;

import io.github.nalukit.paniolo.config.FacturXProfile;
import io.github.nalukit.paniolo.config.FacturXVersion;
import io.github.nalukit.paniolo.config.InvoiceSyntax;
import io.github.nalukit.paniolo.model.Invoice;
import io.github.nalukit.paniolo.model.common.Address;
import io.github.nalukit.paniolo.model.common.CreditTransfer;
import io.github.nalukit.paniolo.model.common.DeliveryInformation;
import io.github.nalukit.paniolo.model.common.InvoicePeriod;
import io.github.nalukit.paniolo.model.common.Party;
import io.github.nalukit.paniolo.model.common.PaymentInstruction;
import io.github.nalukit.paniolo.model.common.ProcessControl;
import io.github.nalukit.paniolo.model.common.value.Country;
import io.github.nalukit.paniolo.model.common.value.InvoiceTypeCode;
import io.github.nalukit.paniolo.model.common.value.PaymentMeansCode;
import io.github.nalukit.paniolo.validation.Severity;
import io.github.nalukit.paniolo.validation.ValidatedDocument;
import io.github.nalukit.paniolo.validation.ValidationMessage;
import io.github.nalukit.paniolo.validation.ValidationResult;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Without delivery information (BG-13) the CII output still carries one empty
 * {@code ram:ApplicableHeaderTradeDelivery}: the element is mandatory in the CII schema, so it cannot
 * be omitted. For services billed for a period, the invoicing period (BT-73/BT-74) replaces the
 * delivery date (BT-72); Paniolo does not derive a delivery date from it. The Factur-X rules report
 * this element as empty (PEPPOL-EN16931-R008, warning), the KoSIT rules exempt it. The finding cannot
 * be avoided without inventing data or breaking the CII schema D16B, so it stays as reported.
 */
class EmptyDeliveryElementTest {
  private static final Paniolo PANIOLO = Paniolo.create();
  private static final String  R008    = "PEPPOL-EN16931-R008";
  private static final String  EMPTY   = "<ram:ApplicableHeaderTradeDelivery/>";

  private static final InvoicePeriod PERIOD = new InvoicePeriod(LocalDate.of(2026,
                                                                             10,
                                                                             1),
                                                                LocalDate.of(2026,
                                                                             10,
                                                                             31));

  private static Invoice invoice(FacturXProfile profile,
                                 DeliveryInformation delivery) {
    var builder = TestInvoices.builder(InvoiceTypeCode.CODE_380,
                                       "R008-PERIOD-001")
                              .delivery(delivery)
                              .invoicePeriod(PERIOD);
    return switch (profile) {
      case EXTENDED -> builder.processControl(ProcessControl.facturXExtended())
                              .build();
      // BASIC has no seller contact, account name or BIC.
      case BASIC -> builder.processControl(ProcessControl.facturXBasic())
                           .seller(Party.create()
                                        .name("Muster GmbH")
                                        .address(Address.create()
                                                        .street("Musterstraße 1")
                                                        .city("Berlin")
                                                        .postalCode("10115")
                                                        .country(Country.DE)
                                                        .build())
                                        .vatId("DE123456788")
                                        .build())
                           .paymentInstruction(PaymentInstruction.create()
                                                                 .meansCode(PaymentMeansCode.CODE_58)
                                                                 .addCreditTransfer(CreditTransfer.create()
                                                                                                  .iban("DE89370400440532013000")
                                                                                                  .build())
                                                                 .build())
                           .build();
      default -> builder.processControl(ProcessControl.en16931())
                        .build();
    };
  }

  private static ValidationResult validate(FacturXVersion version,
                                           boolean en16931Check,
                                           FacturXProfile profile,
                                           String xml) {
    return Paniolo.builder()
                  .facturXVersion(version)
                  .en16931Check(en16931Check)
                  .build()
                  .validate(xml.getBytes(StandardCharsets.UTF_8),
                            profile);
  }

  private static List<Severity> emptyElements(ValidationResult result) {
    return result.messages()
                 .stream()
                 .filter(message -> R008.equals(message.ruleId()))
                 .map(ValidationMessage::severity)
                 .toList();
  }

  @Test
  void invoicePeriodWithoutDeliveryWritesOneEmptyDeliveryElementAndNoDeliveryDate() {
    var invoice = TestInvoices.builder(InvoiceTypeCode.CODE_380,
                                       "T-58")
                              .delivery(null)
                              .invoicePeriod(InvoicePeriod.create()
                                                          .startDate(LocalDate.of(2025,
                                                                                  12,
                                                                                  1))
                                                          .endDate(LocalDate.of(2025,
                                                                                12,
                                                                                31))
                                                          .build())
                              .build();

    String xml = PANIOLO.toXml(invoice,
                               InvoiceSyntax.CII);

    assertEquals(1,
                 xml.split("<ram:ApplicableHeaderTradeDelivery/>",
                           -1).length - 1,
                 "mandatory element is written once, empty");
    assertTrue(!xml.contains("ram:ActualDeliverySupplyChainEvent"),
               "no delivery date is derived from the invoicing period");
    assertTrue(xml.contains("<ram:BillingSpecifiedPeriod>"),
               "the invoicing period stays in the settlement");
    var result = PANIOLO.validate(xml);
    assertTrue(result.isValid(),
               () -> result.messages().toString());
  }

  @ParameterizedTest
  @CsvSource({ "ZUGFERD_2_5, false, EN16931", "ZUGFERD_2_5, true, EN16931", "ZUGFERD_2_5, false, EXTENDED",
               "ZUGFERD_2_5, false, BASIC",
               "ZUGFERD_2_6, false, EN16931", "ZUGFERD_2_6, true, EN16931", "ZUGFERD_2_6, false, EXTENDED" })
  void facturXRulesWarnAboutTheEmptyDeliveryElementOnly(FacturXVersion version,
                                                        boolean en16931Check,
                                                        FacturXProfile profile) {
    String xml = PANIOLO.toXml(invoice(profile,
                                       null),
                               InvoiceSyntax.CII);
    assertTrue(xml.contains(EMPTY),
               xml);
    var result = validate(version,
                          en16931Check,
                          profile,
                          xml);
    assertTrue(result.isValid(),
               () -> result.messages().toString());
    assertEquals(List.of(Severity.WARNING),
                 emptyElements(result));
    assertTrue(result.messages()
                     .stream()
                     .filter(message -> R008.equals(message.ruleId()))
                     .allMatch(message -> message.location()
                                                 .contains("ApplicableHeaderTradeDelivery")),
               () -> result.messages().toString());

    // A stated delivery date fills the element; another empty element is still reported.
    assertEquals(List.of(),
                 emptyElements(validate(version,
                                        en16931Check,
                                        profile,
                                        PANIOLO.toXml(invoice(profile,
                                                              DeliveryInformation.create()
                                                                                 .actualDeliveryDate(LocalDate.of(2026,
                                                                                                            10,
                                                                                                            26))
                                                                                 .build()),
                                                      InvoiceSyntax.CII))));
    assertEquals(List.of(Severity.WARNING),
                 emptyElements(validate(version,
                                        en16931Check,
                                        profile,
                                        xml.replace(EMPTY,
                                                    "<ram:ApplicableHeaderTradeDelivery><ram:ShipToTradeParty/></ram:ApplicableHeaderTradeDelivery>"))));
  }

  @Test
  void rulesOfBasicNoLongerReportEmptyElementsInZugferd26() {
    var result = validate(FacturXVersion.ZUGFERD_2_6,
                          false,
                          FacturXProfile.BASIC,
                          PANIOLO.toXml(invoice(FacturXProfile.BASIC,
                                                null),
                                        InvoiceSyntax.CII));
    assertTrue(result.isValid(),
               () -> result.messages().toString());
    assertEquals(List.of(),
                 emptyElements(result));
  }

  @Test
  void automaticValidationExemptsTheEmptyDeliveryElement() {
    var invoice = invoice(FacturXProfile.EN16931,
                          null);
    String xml = PANIOLO.toXml(invoice,
                               InvoiceSyntax.CII);
    var result = PANIOLO.validate(xml);
    assertTrue(result.isValid(),
               () -> result.messages().toString());
    assertEquals(List.of(),
                 emptyElements(result));

    var read = PANIOLO.read(xml);
    assertNull(read.delivery(),
               "no delivery information is invented");
    assertEquals(PERIOD,
                 read.invoicePeriod());

    assertFalse(PANIOLO.validate(xml.replace(EMPTY,
                                             ""))
                       .isValid(),
                "the CII schema D16B requires the element");
  }

  /**
   * The same document with another prefix for the elements of the namespace {@code ram}; without prefix
   * if it is empty.
   */
  private static String withPrefix(String xml,
                                   String prefix) {
    String name = prefix.isEmpty() ?
                  "" :
                  prefix + ":";
    String changed = xml.replace("xmlns:ram=",
                                 prefix.isEmpty() ?
                                 "xmlns=" :
                                 "xmlns:" + prefix + "=")
                        .replace("<ram:",
                                 "<" + name)
                        .replace("</ram:",
                                 "</" + name);
    assertFalse(changed.contains("ram:"),
                changed);
    return changed;
  }

  private static Invoice invoice(ProcessControl processControl,
                                 DeliveryInformation delivery) {
    return TestInvoices.builder(InvoiceTypeCode.CODE_380,
                                "R008-PREFIX-001")
                       .processControl(processControl)
                       .delivery(delivery)
                       .invoicePeriod(PERIOD)
                       .build();
  }

  /**
   * The published KoSIT rule compares the name with its prefix; a prefix has no meaning in XML.
   */
  @ParameterizedTest
  @ValueSource(strings = { "biz", "" })
  void automaticValidationDoesNotDependOnThePrefix(String prefix) {
    for (var processControl : List.of(ProcessControl.xrechnung(),
                                      ProcessControl.en16931())) {
      for (var delivery : Arrays.asList(null,
                                        DeliveryInformation.create()
                                                           .actualDeliveryDate(LocalDate.of(2026,
                                                                                            10,
                                                                                            26))
                                                           .build())) {
        String xml = PANIOLO.toXml(invoice(processControl,
                                           delivery),
                                   InvoiceSyntax.CII);
        assertEquals(delivery == null,
                     xml.contains(EMPTY));
        byte[] changed  = withPrefix(xml,
                                     prefix).getBytes(StandardCharsets.UTF_8);
        var    expected = PANIOLO.validate(xml);
        var    result   = PANIOLO.validate(changed);
        assertTrue(result.isValid(),
                   () -> result.messages().toString());
        assertEquals(List.of(),
                     emptyElements(result));
        assertEquals(expected.messages(),
                     result.messages());
        assertEquals(PANIOLO.read(xml),
                     PANIOLO.read(changed));
        assertEquals(ValidatedDocument.of(changed),
                     result.document(),
                     "the result belongs to the document as it was passed");
      }
    }
  }

  @ParameterizedTest
  @ValueSource(strings = { "ram", "biz", "" })
  void otherEmptyElementsAreRejectedWithEveryPrefix(String prefix) {
    String xml = PANIOLO.toXml(invoice(ProcessControl.xrechnung(),
                                       null),
                               InvoiceSyntax.CII)
                        .replace(EMPTY,
                                 "<ram:ApplicableHeaderTradeDelivery><ram:ShipToTradeParty/></ram:ApplicableHeaderTradeDelivery>");
    var result = PANIOLO.validate(prefix.equals("ram") ?
                                  xml :
                                  withPrefix(xml,
                                             prefix));
    assertFalse(result.isValid());
    assertEquals(List.of(Severity.FATAL),
                 emptyElements(result));
    assertTrue(result.messages()
                     .stream()
                     .filter(message -> R008.equals(message.ruleId()))
                     .allMatch(message -> message.location()
                                                 .contains("ShipToTradeParty")),
               () -> result.messages().toString());
  }

  /**
   * The warning of the Factur-X rules has another reason than the prefix and stays as reported.
   */
  @ParameterizedTest
  @CsvSource({ "ZUGFERD_2_5, false, biz", "ZUGFERD_2_6, false, biz", "ZUGFERD_2_6, true, biz",
               "ZUGFERD_2_5, false, ''", "ZUGFERD_2_6, false, ''", "ZUGFERD_2_6, true, ''" })
  void facturXRulesWarnWithEveryPrefix(FacturXVersion version,
                                       boolean en16931Check,
                                       String prefix) {
    var result = validate(version,
                          en16931Check,
                          FacturXProfile.EN16931,
                          withPrefix(PANIOLO.toXml(invoice(FacturXProfile.EN16931,
                                                           null),
                                                   InvoiceSyntax.CII),
                                     prefix));
    assertTrue(result.isValid(),
               () -> result.messages().toString());
    assertEquals(List.of(Severity.WARNING),
                 emptyElements(result));
  }

  /**
   * Only the profile schemas of Factur-X 1.10.0 allow leaving the element out, so the writer keeps it.
   */
  @ParameterizedTest
  @CsvSource({ "ZUGFERD_2_5, false, EN16931, false", "ZUGFERD_2_5, true, EN16931, false",
               "ZUGFERD_2_5, false, BASIC, false", "ZUGFERD_2_5, false, EXTENDED, false",
               "ZUGFERD_2_6, false, EN16931, true", "ZUGFERD_2_6, true, EN16931, false",
               "ZUGFERD_2_6, false, BASIC, true", "ZUGFERD_2_6, false, EXTENDED, true" })
  void onlyTheProfileSchemaOfZugferd26AllowsLeavingTheElementOut(FacturXVersion version,
                                                                 boolean en16931Check,
                                                                 FacturXProfile profile,
                                                                 boolean valid) {
    String xml = PANIOLO.toXml(invoice(profile,
                                       null),
                               InvoiceSyntax.CII)
                        .replace(EMPTY,
                                 "");
    var result = validate(version,
                          en16931Check,
                          profile,
                          xml);
    assertEquals(valid,
                 result.isValid(),
                 () -> result.messages().toString());
  }
}
