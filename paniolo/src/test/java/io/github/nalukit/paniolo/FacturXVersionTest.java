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
import io.github.nalukit.paniolo.model.common.InvoiceLine;
import io.github.nalukit.paniolo.model.common.ProcessControl;
import io.github.nalukit.paniolo.model.common.TaxCategory;
import io.github.nalukit.paniolo.model.common.value.DutyTaxFeeCategory;
import io.github.nalukit.paniolo.model.common.value.InvoiceTypeCode;
import io.github.nalukit.paniolo.model.extended.GrossPriceAdjustment;
import io.github.nalukit.paniolo.model.extended.LineExtension;
import io.github.nalukit.paniolo.model.extended.LineSubtype;
import io.github.nalukit.paniolo.model.extended.PriceType;
import io.github.nalukit.paniolo.model.extended.PriceVariant;
import io.github.nalukit.paniolo.rules.facturx.FacturXRules;
import io.github.nalukit.paniolo.validation.Severity;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The Factur-X / ZUGFeRD release of an instance: writer and rules follow the same release, so what an
 * instance writes is valid with its own rules.
 */
class FacturXVersionTest {
  private static final Paniolo CURRENT  = Paniolo.create();
  private static final Paniolo PREVIOUS = Paniolo.builder()
                                                 .facturXVersion(FacturXVersion.ZUGFERD_2_5)
                                                 .build();

  private static List<String> errors(Paniolo paniolo,
                                     byte[] xml) {
    return paniolo.validate(xml,
                            FacturXProfile.EXTENDED)
                  .messages()
                  .stream()
                  .filter(message -> message.severity() == Severity.ERROR || message.severity() == Severity.FATAL)
                  .map(message -> message.ruleId() + " " + message.message())
                  .toList();
  }

  private static InvoiceLine line(String id,
                                  LineExtension extended,
                                  TaxCategory tax) {
    return InvoiceLine.create()
                      .id(id)
                      .name("Position " + id)
                      .quantity(BigDecimal.ONE)
                      .unitCode("H87")
                      .netUnitPrice(BigDecimal.ZERO)
                      .tax(tax)
                      .extended(extended)
                      .build();
  }

  private static Invoice.Builder extendedInvoice() {
    return TestInvoices.builder(InvoiceTypeCode.CODE_380,
                                "V-1")
                       .processControl(ProcessControl.facturXExtended());
  }

  private static TaxCategory exempt() {
    return new TaxCategory(DutyTaxFeeCategory.E,
                           BigDecimal.ZERO,
                           "Umsatzsteuerfrei",
                           null);
  }

  private static LineExtension subtype(LineSubtype subtype) {
    return LineExtension.create()
                        .subtype(subtype)
                        .build();
  }

  private static byte[] write(Paniolo paniolo,
                              Invoice invoice) {
    return paniolo.toBytes(invoice,
                           InvoiceSyntax.CII);
  }

  /**
   * The VAT breakdowns of the document settlement.
   */
  private static int breakdowns(byte[] xml) {
    String text = new String(xml,
                             StandardCharsets.UTF_8);
    return text.substring(text.indexOf("<ram:ApplicableHeaderTradeSettlement>"))
               .split("<ram:ApplicableTradeTax>",
                      -1).length - 1;
  }

  @ParameterizedTest
  @EnumSource(value = LineSubtype.class, names = { "INFORMATION", "GROUP" })
  void writesTheBreakdownOfALineThatDoesNotCountForZugferd25Only(LineSubtype subtype) {
    var invoice = extendedInvoice().addLine(line("9",
                                                 subtype(subtype),
                                                 exempt()))
                                   .build();
    byte[] current  = write(CURRENT,
                            invoice);
    byte[] previous = write(PREVIOUS,
                            invoice);
    assertEquals(1,
                 breakdowns(current));
    assertEquals(2,
                 breakdowns(previous));
    // Each instance accepts what it writes; the rules of the two releases exclude each other here.
    assertEquals(List.of(),
                 errors(CURRENT,
                        current));
    assertEquals(List.of(),
                 errors(PREVIOUS,
                        previous));
    assertTrue(errors(PREVIOUS,
                      current).stream()
                              .anyMatch(error -> error.startsWith("BR-FXEXT-E-01")));
    assertTrue(errors(CURRENT,
                      previous).stream()
                               .anyMatch(error -> error.startsWith("BR-FXEXT-E-01")));
    // The breakdown without amount changes nothing in the model.
    assertEquals(invoice,
                 PREVIOUS.read(previous));
    assertEquals(invoice,
                 CURRENT.read(previous));
  }

  @Test
  void statesACategoryOnce() {
    var counted = TestInvoices.builder(InvoiceTypeCode.CODE_380,
                                       "V-1")
                              .build()
                              .lines()
                              .getFirst()
                              .tax();
    var invoice = extendedInvoice().addLine(line("8",
                                                 subtype(LineSubtype.INFORMATION),
                                                 counted))
                                   .addLine(line("9",
                                                 subtype(LineSubtype.INFORMATION),
                                                 exempt()))
                                   .addLine(line("10",
                                                 subtype(LineSubtype.GROUP),
                                                 exempt()))
                                   .addLine(line("11",
                                                 subtype(LineSubtype.GROUP),
                                                 null))
                                   .build();
    byte[] xml = write(PREVIOUS,
                       invoice);
    assertEquals(2,
                 breakdowns(xml));
    assertEquals(List.of(),
                 errors(PREVIOUS,
                        xml));
  }

  @Test
  void writesOtherInvoicesTheSameForBothReleases() {
    for (var control : List.of(ProcessControl.xrechnung(),
                               ProcessControl.en16931(),
                               ProcessControl.facturXExtended())) {
      var invoice = TestInvoices.builder(InvoiceTypeCode.CODE_380,
                                         "V-2")
                                .processControl(control)
                                .build();
      assertArrayEquals(write(CURRENT,
                              invoice),
                        write(PREVIOUS,
                              invoice),
                        control.specificationId());
      assertArrayEquals(CURRENT.toBytes(invoice,
                                        InvoiceSyntax.UBL),
                        PREVIOUS.toBytes(invoice,
                                         InvoiceSyntax.UBL),
                        control.specificationId());
    }
  }

  @Test
  void rejectsThePricesOf26ForZugferd25() {
    var extensions = Map.of("prices including VAT",
                            List.of(LineExtension.create()
                                                 .netUnitPriceInclVat(BigDecimal.ONE)
                                                 .build(),
                                    LineExtension.create()
                                                 .grossUnitPriceInclVat(BigDecimal.ONE)
                                                 .build()),
                            "the effective net price",
                            List.of(LineExtension.create()
                                                 .effectiveNetUnitPrice(BigDecimal.ONE)
                                                 .build()),
                            "old and new prices",
                            List.of(LineExtension.create()
                                                 .addPriceVariant(new PriceVariant(false,
                                                                                   PriceType.OLD,
                                                                                   BigDecimal.ONE))
                                                 .build()));
    extensions.forEach((name, lines) -> lines.forEach(extended -> {
      var invoice = extendedInvoice().addLine(line("9",
                                                   extended,
                                                   exempt()))
                                     .build();
      var rejected = assertThrows(IllegalArgumentException.class,
                                  () -> write(PREVIOUS,
                                              invoice));
      assertTrue(rejected.getMessage()
                         .startsWith("Line 9: " + name),
                 rejected.getMessage());
      assertTrue(rejected.getMessage()
                         .contains("ZUGFeRD 2.6"),
                 rejected.getMessage());
      assertFalse(write(CURRENT,
                        invoice).length == 0);
    }));
  }

  @Test
  void rejectsAnAllowanceIncludingVatForZugferd25() {
    var discounted = InvoiceLine.create()
                                .id("9")
                                .name("Rabatt")
                                .quantity(BigDecimal.ONE)
                                .unitCode("H87")
                                .grossPrice(new BigDecimal("12.00"))
                                .priceDiscount(new BigDecimal("2.00"))
                                .netUnitPrice(new BigDecimal("10.00"))
                                .tax(exempt())
                                .extended(LineExtension.create()
                                                       .addPriceAdjustment(new GrossPriceAdjustment(false,
                                                                                                    new BigDecimal("2.00"),
                                                                                                    null,
                                                                                                    null,
                                                                                                    new BigDecimal("2.38")))
                                                       .build())
                                .build();
    var invoice = extendedInvoice().addLine(discounted)
                                   .build();
    assertThrows(IllegalArgumentException.class,
                 () -> write(PREVIOUS,
                             invoice));
  }

  @Test
  void otherRulesDoNotChangeWhatIsWritten() {
    var invoice = extendedInvoice().addLine(line("9",
                                                 subtype(LineSubtype.INFORMATION),
                                                 exempt()))
                                   .build();
    var oldRules = Paniolo.builder()
                          .facturXRules(FacturXRules.zugferd25())
                          .build();
    assertArrayEquals(write(CURRENT,
                            invoice),
                      write(oldRules,
                            invoice));
    // Configured rules replace those of the version, in any order of the calls.
    var newRules = Paniolo.builder()
                          .facturXRules(FacturXRules.bundle())
                          .facturXVersion(FacturXVersion.ZUGFERD_2_5)
                          .build();
    byte[] previous = write(newRules,
                            invoice);
    assertArrayEquals(write(PREVIOUS,
                            invoice),
                      previous);
    assertFalse(errors(newRules,
                       previous).isEmpty());
  }

  @Test
  void rejectsNoVersion() {
    var builder = Paniolo.builder();
    assertThrows(NullPointerException.class,
                 () -> builder.facturXVersion(null));
  }
}
