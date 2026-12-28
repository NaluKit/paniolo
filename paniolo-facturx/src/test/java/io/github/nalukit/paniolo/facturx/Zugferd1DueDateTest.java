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
package io.github.nalukit.paniolo.facturx;

import io.github.nalukit.paniolo.Paniolo;
import io.github.nalukit.paniolo.config.FacturXProfile;
import io.github.nalukit.paniolo.model.Invoice;
import io.github.nalukit.paniolo.model.common.CashDiscount;
import io.github.nalukit.paniolo.model.common.ProcessControl;
import io.github.nalukit.paniolo.model.extended.PaymentTerm;
import io.github.nalukit.paniolo.xml.ReadMode;
import io.github.nalukit.paniolo.xml.ReadWarning;
import io.github.nalukit.paniolo.xml.cii.ZugferdV1InvoiceReader;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;
import java.util.regex.Matcher;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The due date (BT-9) of a ZUGFeRD 1.0 document with several payment terms does not depend on their
 * order, and no due date is dropped silently. The last date of the document was taken, also the one
 * until which a cash discount applies.
 */
class Zugferd1DueDateTest {
  private static final Paniolo   PANIOLO  = Paniolo.create();
  private static final LocalDate DUE      = LocalDate.of(2014,
                                                         11,
                                                         19);
  private static final LocalDate LATER    = LocalDate.of(2014,
                                                         12,
                                                         19);
  private static final LocalDate END      = LocalDate.of(2014,
                                                         11,
                                                         3);
  private static final String    NET      = term("net",
                                                 "20141119",
                                                 false);
  private static final String    NET_TOO  = term("net again",
                                                 "20141119",
                                                 false);
  private static final String    NEXT     = term("later",
                                                 "20141219",
                                                 false);
  private static final String    TEXT     = term("text",
                                                 null,
                                                 false);
  private static final String    DISCOUNT = term("discount",
                                                 null,
                                                 true);
  private static final String    DATED    = term("discount",
                                                 "20141103",
                                                 true);

  private static String term(String description,
                             String dueDate,
                             boolean discount) {
    return "<ram:SpecifiedTradePaymentTerms><ram:Description>" + description + "</ram:Description>" + (dueDate == null ?
                                                                                                       "" :
                                                                                                       "<ram:DueDateDateTime><udt:DateTimeString format=\"102\">" + dueDate + "</udt:DateTimeString></ram:DueDateDateTime>") + (discount ?
                                                                                                                                                                                                                             "<ram:ApplicableTradePaymentDiscountTerms><ram:BasisPeriodMeasure unitCode=\"DAY\">14</ram:BasisPeriodMeasure><ram:CalculationPercent>2.00</ram:CalculationPercent></ram:ApplicableTradePaymentDiscountTerms>" :
                                                                                                                                                                                                                             "") + "</ram:SpecifiedTradePaymentTerms>";
  }

  private static byte[] document(String... terms) {
    String sample = new String(Zugferd1Test.sample("comfort.xml"),
                               StandardCharsets.UTF_8);
    String xml = sample.replaceFirst("(?s)<ram:SpecifiedTradePaymentTerms>.*</ram:SpecifiedTradePaymentTerms>",
                                     Matcher.quoteReplacement(String.join("",
                                                                          terms)));
    assertNotEquals(sample,
                    xml);
    return xml.getBytes(StandardCharsets.UTF_8);
  }

  private static Invoice extended(String... terms) {
    byte[] document = document(terms);
    var result = ZugferdV1InvoiceReader.withSpecificationId(ProcessControl.FACTURX_EXTENDED)
                                       .fromXml(new String(document,
                                                           StandardCharsets.UTF_8),
                                                ReadMode.STRICT);
    assertEquals(List.of(),
                 dueDateWarnings(result.warnings()));
    // The migrated document states the same payment terms.
    byte[] migrated = PANIOLO.migrateZugferd1(document,
                                              FacturXProfile.EXTENDED);
    var validation = PANIOLO.validate(migrated);
    assertTrue(validation.isValid(),
               validation::toString);
    var read = PANIOLO.read(migrated);
    assertEquals(result.invoice()
                       .dueDate(),
                 read.dueDate());
    assertEquals(result.invoice()
                       .extended()
                       .paymentTerms(),
                 read.extended()
                     .paymentTerms());
    return result.invoice();
  }

  private static List<ReadWarning> dueDateWarnings(List<ReadWarning> warnings) {
    return warnings.stream()
                   .filter(warning -> warning.code()
                                             .equals(ReadWarning.DUE_DATE))
                   .toList();
  }

  private static PaymentTerm plain(String description,
                                   LocalDate dueDate) {
    return new PaymentTerm(description,
                           dueDate,
                           null,
                           null,
                           null);
  }

  @Test
  void readsTheOnlyDueDateInEveryOrder() {
    for (var terms : List.of(List.of(NET),
                             List.of(NET,
                                     TEXT),
                             List.of(TEXT,
                                     NET),
                             List.of(NET,
                                     DISCOUNT),
                             List.of(DISCOUNT,
                                     NET),
                             List.of(TEXT,
                                     NET,
                                     NET_TOO))) {
      String[] array  = terms.toArray(String[]::new);
      var      result = PANIOLO.read(document(array),
                                     ReadMode.STRICT);
      assertEquals(DUE,
                   result.invoice()
                         .dueDate());
      assertEquals(List.of(),
                   dueDateWarnings(result.warnings()));
      assertEquals(DUE,
                   extended(array).dueDate());
    }
    assertNull(PANIOLO.read(document(TEXT,
                                     DISCOUNT))
                      .dueDate());
  }

  /**
   * The end of a cash discount period does not replace the due date. The model keeps the period in
   * days only, so the date is reported; the document is read in both modes.
   */
  @Test
  void theEndOfACashDiscountIsNotTheDueDate() {
    for (var terms : List.of(List.of(NET,
                                     DATED),
                             List.of(DATED,
                                     NET))) {
      String[] array = terms.toArray(String[]::new);
      for (var mode : ReadMode.values()) {
        var result = PANIOLO.read(document(array),
                                  mode);
        assertEquals(DUE,
                     result.invoice()
                           .dueDate());
        assertEquals(List.of(CashDiscount.of(14,
                                             new BigDecimal("2"))),
                     result.invoice()
                           .cashDiscounts());
        var warnings = dueDateWarnings(result.warnings());
        assertEquals(1,
                     warnings.size());
        assertTrue(warnings.getFirst()
                           .message()
                           .contains("2014-11-03"),
                   warnings::toString);
      }
      var invoice = extended(array);
      assertEquals(DUE,
                   invoice.dueDate());
      assertEquals(END,
                   invoice.extended()
                          .paymentTerms()
                          .getFirst()
                          .dueDate());
    }
    // The only date of the document is kept as before.
    var only = PANIOLO.read(document(DATED),
                            ReadMode.STRICT);
    assertEquals(END,
                 only.invoice()
                     .dueDate());
    assertEquals(List.of(),
                 dueDateWarnings(only.warnings()));
  }

  /**
   * Only EXTENDED holds several due dates.
   */
  @Test
  void refusesOrReportsDifferentDueDatesOutsideExtended() {
    byte[] document = document(TEXT,
                               NET,
                               NEXT);
    var refused = assertThrows(IllegalArgumentException.class,
                               () -> PANIOLO.read(document,
                                                  ReadMode.STRICT));
    assertTrue(refused.getMessage()
                      .contains("2014-12-19") && refused.getMessage()
                                                        .contains("2014-11-19") && refused.getMessage()
                                                                                          .contains("EXTENDED"),
               refused::getMessage);
    assertThrows(IllegalArgumentException.class,
                 () -> PANIOLO.migrateZugferd1(document));
    var result = PANIOLO.read(document,
                              ReadMode.LENIENT);
    assertEquals(DUE,
                 result.invoice()
                       .dueDate());
    assertEquals("text\nnet\nlater",
                 result.invoice()
                       .paymentTerms());
    assertEquals(1,
                 dueDateWarnings(result.warnings()).size());
  }

  /**
   * As in the CII reader: the first plain term is the one of the invoice, the other dates are kept.
   */
  @Test
  void keepsDifferentDueDatesInExtended() {
    var first = extended(NET,
                         TEXT,
                         NEXT);
    assertEquals(DUE,
                 first.dueDate());
    assertEquals("net\ntext",
                 first.paymentTerms());
    assertEquals(List.of(plain("later",
                               LATER)),
                 first.extended()
                      .paymentTerms());

    var none = extended(TEXT,
                        NET,
                        NEXT);
    assertNull(none.dueDate());
    assertEquals("text",
                 none.paymentTerms());
    assertEquals(List.of(plain("net",
                               DUE),
                         plain("later",
                               LATER)),
                 none.extended()
                     .paymentTerms());
  }

  /**
   * The period of a cash discount of the model counts from the issue date (20 October 2014), so
   * another base date is reported in both modes. EXTENDED keeps it.
   */
  @Test
  void reportsABaseDateOfACashDiscountOtherThanTheIssueDate() {
    String other = DISCOUNT.replace("<ram:BasisPeriodMeasure",
                                    "<ram:BasisDateTime><udt:DateTimeString format=\"102\">20141025</udt:DateTimeString></ram:BasisDateTime><ram:BasisPeriodMeasure");
    String issue = other.replace("20141025",
                                 "20141020");
    for (var mode : ReadMode.values()) {
      var result = PANIOLO.read(document(NET,
                                         other),
                                mode);
      assertEquals(DUE,
                   result.invoice()
                         .dueDate());
      assertEquals(List.of(CashDiscount.of(14,
                                           new BigDecimal("2"))),
                   result.invoice()
                         .cashDiscounts());
      var warnings = cashDiscountWarnings(result.warnings());
      assertEquals(1,
                   warnings.size());
      assertTrue(warnings.getFirst()
                         .message()
                         .contains("2014-10-25") && warnings.getFirst()
                                                            .message()
                                                            .contains("2014-10-20"),
                 warnings::toString);
      assertEquals(List.of(),
                   cashDiscountWarnings(PANIOLO.read(document(NET,
                                                              issue),
                                                     mode)
                                               .warnings()));
    }
    assertEquals(LocalDate.of(2014,
                              10,
                              25),
                 extended(NET,
                          other).extended()
                                .paymentTerms()
                                .getFirst()
                                .discount()
                                .basisDate());
  }

  private static List<ReadWarning> cashDiscountWarnings(List<ReadWarning> warnings) {
    return warnings.stream()
                   .filter(warning -> warning.code()
                                             .equals(ReadWarning.CASH_DISCOUNT))
                   .toList();
  }
}
