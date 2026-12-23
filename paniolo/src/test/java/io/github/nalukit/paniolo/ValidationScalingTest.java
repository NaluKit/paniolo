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
import io.github.nalukit.paniolo.model.Invoice;
import io.github.nalukit.paniolo.model.common.InvoiceLine;
import io.github.nalukit.paniolo.model.common.InvoicePeriod;
import io.github.nalukit.paniolo.model.common.TaxCategory;
import io.github.nalukit.paniolo.model.common.value.InvoiceTypeCode;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.math.BigDecimal;
import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The time to validate an invoice grows about linearly with its number of lines. The official
 * Schematron stylesheets look up document-wide paths in the rule of every line; evaluated for every
 * line, the time grows with the square of the lines (a 58 MiB invoice needed more than five minutes).
 * Four times the lines must take clearly less than the 16 times of a quadratic growth. The limit is a
 * ratio of two runs in one JVM, so the speed of the machine does not matter, but a heavily loaded
 * machine can disturb it.
 */
class ValidationScalingTest {
  private static final int SMALL = 5_000;
  private static final int LARGE = 20_000;
  /**
   * Linear growth gives 4 and quadratic growth 16. Measured on the author's workstation: 3.3 (CII) and
   * 3.9 (UBL) as it is, 11.0 (CII) and 6.7 (UBL) without sharing the paths of the Schematron rules.
   */
  private static final double LIMIT = 5.5;

  /**
   * 20,000 lines in CII are larger than the default limit of 20 MiB.
   */
  @BeforeAll
  static void raiseTheSizeLimit() {
    System.setProperty(Paniolo.MAX_XML_BYTES,
                       Integer.toString(100 * 1024 * 1024));
  }

  @AfterAll
  static void restoreTheSizeLimit() {
    System.clearProperty(Paniolo.MAX_XML_BYTES);
  }

  @Test
  @Timeout(600)
  void validationTimeOfAnInvoiceInCiiGrowsLinearlyWithItsLines() {
    assertLinear(InvoiceSyntax.CII);
  }

  @Test
  @Timeout(600)
  void validationTimeOfAnInvoiceInUblGrowsLinearlyWithItsLines() {
    assertLinear(InvoiceSyntax.UBL);
  }

  private static void assertLinear(InvoiceSyntax syntax) {
    var paniolo = Paniolo.create();
    // Compiles the rules and warms up the JIT before anything is measured.
    validate(paniolo,
             syntax,
             500);
    double small = validate(paniolo,
                            syntax,
                            SMALL);
    double large = validate(paniolo,
                            syntax,
                            LARGE);
    assertTrue(large / small < LIMIT,
               () -> syntax + ": " + SMALL + " lines took " + small + " s, " + LARGE + " lines took " + large + " s (factor " + large / small + ", limit " + LIMIT + ")");
  }

  /**
   * Validates a valid invoice with the given number of lines, each with its own period inside the
   * period of the invoice, so the period rules compare every line with the invoice. Returns the
   * time in seconds.
   */
  private static double validate(Paniolo paniolo,
                                 InvoiceSyntax syntax,
                                 int lines) {
    var builder = TestInvoices.builder(InvoiceTypeCode.CODE_380,
                                       "SCALE-" + lines)
                              .invoicePeriod(new InvoicePeriod(LocalDate.of(2026,
                                                                            9,
                                                                            1),
                                                               LocalDate.of(2026,
                                                                            10,
                                                                            31)));
    var standard = TaxCategory.standard(new BigDecimal("19"));
    var reduced  = TaxCategory.standard(new BigDecimal("7"));
    for (int i = 2; i <= lines; i++) {
      builder.addLine(InvoiceLine.create()
                                 .id(Integer.toString(i))
                                 .name("Position " + i)
                                 .quantity(new BigDecimal(1 + i % 5))
                                 .unitCode("HUR")
                                 .netUnitPrice(new BigDecimal("100.00").add(new BigDecimal(i % 50)))
                                 .tax(i % 3 == 0 ?
                                      reduced :
                                      standard)
                                 .period(new InvoicePeriod(LocalDate.of(2026,
                                                                        9,
                                                                        1 + i % 28),
                                                           LocalDate.of(2026,
                                                                        10,
                                                                        1 + i % 28)))
                                 .build());
    }
    Invoice invoice = builder.build();
    String  xml     = paniolo.toXml(invoice,
                                    syntax);
    long    start   = System.nanoTime();
    var     result  = paniolo.validate(xml);
    double  seconds = (System.nanoTime() - start) / 1e9;
    assertTrue(result.isValid(),
               () -> syntax + " with " + lines + " lines: " + result.messages());
    return seconds;
  }
}
