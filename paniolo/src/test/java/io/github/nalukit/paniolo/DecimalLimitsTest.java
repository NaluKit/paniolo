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

import io.github.nalukit.paniolo.config.InvoiceSyntax;
import io.github.nalukit.paniolo.model.common.InvoiceLine;
import io.github.nalukit.paniolo.model.common.ProcessControl;
import io.github.nalukit.paniolo.model.common.TaxCategory;
import io.github.nalukit.paniolo.model.common.value.CurrencyCode;
import io.github.nalukit.paniolo.model.common.value.InvoiceTypeCode;
import io.github.nalukit.paniolo.model.extended.ExtendedInformation;
import io.github.nalukit.paniolo.model.extended.TaxExchangeRate;
import io.github.nalukit.paniolo.xml.ReadMode;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

import static io.github.nalukit.paniolo.LimitSamples.PANIOLO;
import static io.github.nalukit.paniolo.LimitSamples.bytes;
import static io.github.nalukit.paniolo.LimitSamples.inTime;
import static io.github.nalukit.paniolo.LimitSamples.rejectedInTime;
import static io.github.nalukit.paniolo.LimitSamples.with;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Decimals of received documents: only the form of {@code xs:decimal} with at most 64 characters is
 * read, in every syntax and mode, and a rejected value costs neither time nor memory.
 */
class DecimalLimitsTest {
  private static final List<String> REJECTED = List.of("1E999999999",
                                                       "1E-999999999",
                                                       "1E99999999",
                                                       "1E9999999",
                                                       "1E5",
                                                       "1e-3",
                                                       "1,5",
                                                       "1.2.3",
                                                       ".",
                                                       "\u0661\u0662",
                                                       "1".repeat(65),
                                                       "1".repeat(1_000_000),
                                                       "1".repeat(1_000_000) + ",5");

  private static final Map<String, List<String>> ELEMENTS =
      Map.of(LimitSamples.invoice(InvoiceSyntax.CII),
             List.of("ram:ChargeAmount",
                     "ram:BilledQuantity",
                     "ram:RateApplicablePercent",
                     "ram:LineTotalAmount",
                     "ram:TaxTotalAmount",
                     "ram:AllowanceTotalAmount",
                     "ram:DuePayableAmount"),
             LimitSamples.invoice(InvoiceSyntax.UBL),
             List.of("cbc:PriceAmount",
                     "cbc:InvoicedQuantity",
                     "cbc:Percent",
                     "cbc:LineExtensionAmount",
                     "cbc:TaxAmount",
                     "cbc:PayableAmount"),
             LimitSamples.zugferd1(),
             List.of("ram:ChargeAmount",
                     "ram:BilledQuantity",
                     "ram:ApplicablePercent",
                     "ram:GrandTotalAmount"));

  /**
   * Control: the unchanged documents are read. It also loads the classes before time is measured.
   */
  @BeforeAll
  static void theUnchangedDocumentsAreRead() {
    for (String xml : ELEMENTS.keySet()) {
      assertDoesNotThrow(() -> PANIOLO.read(xml,
                                            ReadMode.LENIENT));
    }
    assertDoesNotThrow(() -> PANIOLO.readDespatchAdvice(PANIOLO.toDespatchAdviceBytes(DespatchAdviceTest.advice()
                                                                                                        .build())));
    assertDoesNotThrow(() -> PANIOLO.readDespatchAdvice(PANIOLO.toCiiDespatchAdviceBytes(DespatchAdviceTest.cida())));
  }

  @ParameterizedTest
  @EnumSource(ReadMode.class)
  void otherFormsAreRejectedInEveryAmountOfAnInvoice(ReadMode mode) {
    ELEMENTS.forEach((document, elements) -> {
      for (String element : elements) {
        // Every invoice has a total of allowances as an option only.
        String xml = document.contains("<" + element) ?
                     document :
                     document.replaceFirst("(<ram:TaxBasisTotalAmount)",
                                           "<" + element + ">0.00</" + element + ">$1");
        for (String value : REJECTED) {
          String changed = with(xml,
                                element,
                                value);
          assertMessage(element,
                        rejectedInTime(() -> PANIOLO.read(changed,
                                                          mode)));
          assertMessage(element,
                        rejectedInTime(() -> PANIOLO.importInvoice(bytes(changed),
                                                                   mode)));
        }
      }
    });
  }

  @Test
  void otherFormsAreRejectedInDespatchAdvices() {
    var ubl  = PANIOLO.toDespatchAdvice(DespatchAdviceTest.advice()
                                                          .build());
    var cida = PANIOLO.toCiiDespatchAdvice(DespatchAdviceTest.cida());
    for (String value : REJECTED) {
      for (boolean lenient : new boolean[] { false,
                                             true }) {
        assertMessage("cbc:DeliveredQuantity",
                      rejectedInTime(() -> PANIOLO.readDespatchAdvice(bytes(with(ubl,
                                                                                 "cbc:DeliveredQuantity",
                                                                                 value)),
                                                                      lenient)));
        assertMessage("ram:DespatchedQuantity",
                      rejectedInTime(() -> PANIOLO.readDespatchAdvice(bytes(with(cida,
                                                                                 "ram:DespatchedQuantity",
                                                                                 value)),
                                                                      lenient)));
      }
    }
  }

  /**
   * The strict reading compares numbers by value, also in fields that are no decimals of the model.
   */
  @Test
  void aTextOfManyDigitsIsComparedInTime() {
    String digits = "1".repeat(1_000_000);
    String xml = with(PANIOLO.toDespatchAdvice(DespatchAdviceTest.advice()
                                                                 .build()),
                      "cbc:Note",
                      digits);
    assertEquals(digits,
                 inTime(() -> PANIOLO.readDespatchAdvice(bytes(xml))).note());
  }

  @Test
  void theFormsOfXsDecimalAreRead() {
    String cii = LimitSamples.invoice(InvoiceSyntax.CII);
    for (String value : List.of("1",
                                "-1.50",
                                "+3",
                                "5.",
                                ".5",
                                "0." + "0".repeat(61) + "1")) {
      var read = PANIOLO.read(with(cii,
                                   "ram:DuePayableAmount",
                                   value),
                              ReadMode.LENIENT);
      assertEquals(0,
                   new BigDecimal(value).compareTo(read.stated()
                                                       .payableAmount()),
                   value);
    }
  }

  @Test
  void sixtyFourCharactersAreReadAndOneMoreIsNot() {
    String cii  = LimitSamples.invoice(InvoiceSyntax.CII);
    String most = "1." + "0".repeat(62);
    assertEquals(64,
                 most.length());
    assertDoesNotThrow(() -> PANIOLO.read(with(cii,
                                               "ram:DuePayableAmount",
                                               most),
                                          ReadMode.LENIENT));
    rejectedInTime(() -> PANIOLO.read(with(cii,
                                           "ram:DuePayableAmount",
                                           most + "0"),
                                      ReadMode.LENIENT));
  }

  @Test
  void anEmptyElementIsNoValue() {
    var read = PANIOLO.read(with(LimitSamples.invoice(InvoiceSyntax.CII),
                                 "ram:DuePayableAmount",
                                 " "),
                            ReadMode.LENIENT);
    assertEquals(null,
                 read.stated()
                     .payableAmount());
  }

  private static void assertMessage(String element,
                                    IllegalArgumentException e) {
    assertTrue(e.getMessage()
                .contains(element),
               e.getMessage());
    assertTrue(e.getMessage()
                .length() < 500,
               () -> e.getMessage()
                      .length() + " characters");
  }

  @Test
  void aModelWithAHugeExponentIsNotWritten() {
    for (String number : List.of("1E+400000000",
                                 "1E-400000000",
                                 "1".repeat(65))) {
      var invoice = TestInvoices.builder(InvoiceTypeCode.CODE_380,
                                         "R-1")
                                .processControl(ProcessControl.facturXExtended())
                                .taxCurrencyCode(CurrencyCode.USD)
                                .taxAmountInTaxCurrency(BigDecimal.ONE)
                                .extended(ExtendedInformation.create()
                                                             .taxExchangeRate(new TaxExchangeRate(new BigDecimal(number),
                                                                                                  null))
                                                             .build())
                                .build();
      String message = rejectedInTime(() -> PANIOLO.toXml(invoice,
                                                          InvoiceSyntax.CII)).getMessage();
      assertTrue(message.startsWith("The number of ram:ConversionRate has ") && message.endsWith(" characters without exponent, at most 64 are allowed"),
                 message);
    }
  }

  @Test
  void aLineWithAHugeQuantityIsNotWritten() {
    for (InvoiceSyntax syntax : InvoiceSyntax.values()) {
      String message = rejectedInTime(() -> PANIOLO.toXml(TestInvoices.builder(InvoiceTypeCode.CODE_380,
                                                                               "R-1")
                                                                      .addLine(InvoiceLine.create()
                                                                                          .id("huge")
                                                                                          .name("Beratung")
                                                                                          .quantity(new BigDecimal("8E+200000000"))
                                                                                          .unitCode("HUR")
                                                                                          .netUnitPrice(BigDecimal.TEN)
                                                                                          .tax(TaxCategory.standard(new BigDecimal("19")))
                                                                                          .build())
                                                                      .build(),
                                                          syntax)).getMessage();
      assertTrue(message.contains(" has 200000001 characters without exponent, at most "),
                 message);
    }
  }
}
