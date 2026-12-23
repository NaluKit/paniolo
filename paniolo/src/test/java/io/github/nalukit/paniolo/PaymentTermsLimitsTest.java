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
import io.github.nalukit.paniolo.model.common.value.InvoiceTypeCode;
import io.github.nalukit.paniolo.xml.ReadMode;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;

import static io.github.nalukit.paniolo.LimitSamples.PANIOLO;
import static io.github.nalukit.paniolo.LimitSamples.inTime;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * UBL credit notes have the due date at the end of the payment terms.
 */
class PaymentTermsLimitsTest {
  private static final LocalDate DUE    = LocalDate.of(2026,
                                                       1,
                                                       31);
  private static final String    SUFFIX = "Due date: 2026-01-31";
  private static final String    CREDIT = PANIOLO.toXml(TestInvoices.invoice(InvoiceTypeCode.CODE_381,
                                                                             "LIMIT-2"),
                                                        InvoiceSyntax.UBL);

  private static String creditNote(String terms) {
    return LimitSamples.withUblTerms(CREDIT,
                                     terms);
  }

  private static void assertTerms(String expected,
                                  LocalDate due,
                                  String terms) {
    var invoice = inTime(() -> PANIOLO.read(creditNote(terms)));
    assertEquals(expected,
                 invoice.paymentTerms());
    assertEquals(due,
                 invoice.dueDate());
  }

  @BeforeAll
  static void theCreditNoteIsRead() {
    assertTrue(CREDIT.contains("CreditNote"));
    PANIOLO.read(CREDIT);
  }

  @Test
  void manySpacesAreRead() {
    String spaces = " ".repeat(200_000);
    assertTerms("a" + spaces + "b",
                null,
                "a" + spaces + "b");
    assertTerms("a",
                DUE,
                "a" + spaces + SUFFIX);
    assertTerms("a" + spaces + "b",
                DUE,
                "a" + spaces + "b " + SUFFIX);
  }

  @Test
  void theDueDateIsRemovedFromTheTerms() {
    assertTerms(null,
                DUE,
                SUFFIX);
    assertTerms("Net 30 days",
                DUE,
                "Net 30 days\n" + SUFFIX);
    assertTerms("Net 30 days",
                DUE,
                "Net 30 days" + SUFFIX);
    assertTerms("first\nsecond",
                DUE,
                "first\nsecond \t\n" + SUFFIX);
    // Only the last one counts, and only at the end.
    assertTerms("Due date: 2025-12-24",
                DUE,
                "Due date: 2025-12-24\n" + SUFFIX);
    assertTerms(SUFFIX + " at noon",
                null,
                SUFFIX + " at noon");
    // An ideographic space is no white space of the pattern.
    assertTerms("a\u3000",
                DUE,
                "a\u3000" + SUFFIX);
  }

  /**
   * A day the calendar does not have is no due date; the terms stay complete.
   */
  @ParameterizedTest
  @ValueSource(strings = { "2026-99-99", "2026-02-29", "2026-00-10", "2026-01-32", "0000-00-00" })
  void anImpossibleDateStaysInTheTerms(String date) {
    assertTerms("Net 30 days\nDue date: " + date,
                null,
                "Net 30 days\nDue date: " + date);
    assertTerms("Due date: " + date,
                null,
                "Due date: " + date);
    for (var mode : ReadMode.values()) {
      assertEquals("Due date: " + date,
                   PANIOLO.importInvoice(creditNote("Due date: " + date).getBytes(StandardCharsets.UTF_8),
                                         mode)
                          .invoice()
                          .paymentTerms());
    }
  }

  @Test
  void aLeapDayIsADueDate() {
    assertTerms("Net 30 days",
                LocalDate.of(2028,
                             2,
                             29),
                "Net 30 days\nDue date: 2028-02-29");
  }

  @Test
  void otherTermsStayAsTheyAre() {
    assertTerms("due",
                null,
                "due");
    assertTerms("Due date: 31.01.2026",
                null,
                "Due date: 31.01.2026");
    assertNull(PANIOLO.read(creditNote("Due date: 31.01.2026"))
                      .dueDate());
  }
}
