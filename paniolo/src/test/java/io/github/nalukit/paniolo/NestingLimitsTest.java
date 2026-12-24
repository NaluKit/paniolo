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
import io.github.nalukit.paniolo.xml.ReadMode;
import io.github.nalukit.paniolo.validation.ValidationProfile;
import io.github.nalukit.paniolo.validation.ValidationResult;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;

import static io.github.nalukit.paniolo.LimitSamples.PANIOLO;
import static io.github.nalukit.paniolo.LimitSamples.bytes;
import static io.github.nalukit.paniolo.LimitSamples.inTime;
import static io.github.nalukit.paniolo.LimitSamples.nested;
import static io.github.nalukit.paniolo.LimitSamples.rejectedInTime;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * XML whose elements are nested far deeper than in any invoice is rejected with that reason.
 */
class NestingLimitsTest {
  private static final List<String> INVOICES = List.of(LimitSamples.invoice(InvoiceSyntax.CII),
                                                       LimitSamples.invoice(InvoiceSyntax.UBL));

  /**
   * Control: the unchanged documents are valid. It also compiles the rules before time is measured.
   */
  @BeforeAll
  static void theUnchangedDocumentsAreValid() {
    for (String xml : INVOICES) {
      assertTrue(PANIOLO.validate(xml)
                        .isValid());
      PANIOLO.validate(frenchProfile(xml));
      PANIOLO.read(xml);
    }
    PANIOLO.validateDespatchAdvice(PANIOLO.toDespatchAdviceBytes(DespatchAdviceTest.advice()
                                                                                   .build()));
  }

  private static String frenchProfile(String xml) {
    return xml.replaceFirst("(<ram:GuidelineSpecifiedDocumentContextParameter>\\s*<ram:ID>)[^<]*",
                            "$1urn:cen.eu:en16931:2017#conformant#urn.cpro.gouv.fr:1p0:extended-ctc-fr");
  }

  private static void assertInvalid(ValidationResult result) {
    assertFalse(result.isValid());
    assertTrue(result.messages()
                     .stream()
                     .anyMatch(message -> message.message()
                                                 .contains("nesting depth")),
               () -> result.messages()
                           .toString());
  }

  private static void assertReason(IllegalArgumentException e) {
    assertTrue(e.getMessage()
                .contains("nesting depth"),
               e.getMessage());
  }

  @ParameterizedTest
  @ValueSource(ints = { 257,
                        10_000,
                        300_000 })
  void invoicesAreRejected(int levels) {
    for (String xml : INVOICES) {
      String deep = nested(xml,
                           levels);
      assertReason(rejectedInTime(() -> PANIOLO.read(deep)));
      assertReason(rejectedInTime(() -> PANIOLO.read(bytes(deep),
                                                     ReadMode.LENIENT)));
      assertReason(rejectedInTime(() -> PANIOLO.importInvoice(bytes(deep),
                                                              ReadMode.LENIENT)));
      assertInvalid(inTime(() -> PANIOLO.validate(deep)));
      assertInvalid(inTime(() -> PANIOLO.validate(bytes(deep))));
      assertInvalid(inTime(() -> PANIOLO.validate(bytes(deep),
                                                  ValidationProfile.Syntax.CII)));
      // The French rules need the countries of the parties, which are looked up first.
      assertInvalid(inTime(() -> PANIOLO.validate(frenchProfile(deep))));
      inTime(() -> PANIOLO.isEInvoice(bytes(deep)));
    }
  }

  /**
   * The probe reads the start of a document only; there the elements can be nested as well.
   */
  @Test
  void theProbeAnswersForNestingAtTheStart() {
    String deep = LimitSamples.invoice(InvoiceSyntax.CII)
                              .replaceFirst("(<rsm:ExchangedDocumentContext>)",
                                            "$1" + "<x>".repeat(300_000) + "</x>".repeat(300_000));
    inTime(() -> PANIOLO.isEInvoice(bytes(deep)));
    assertInvalid(inTime(() -> PANIOLO.validate(deep)));
  }

  @ParameterizedTest
  @ValueSource(ints = { 10_000,
                        300_000 })
  void despatchAdvicesAreRejected(int levels) {
    for (String xml : List.of(PANIOLO.toDespatchAdvice(DespatchAdviceTest.advice()
                                                                         .build()),
                              PANIOLO.toCiiDespatchAdvice(DespatchAdviceTest.cida()))) {
      byte[] deep = bytes(nested(xml,
                                 levels));
      assertReason(rejectedInTime(() -> PANIOLO.readDespatchAdvice(deep)));
      assertReason(rejectedInTime(() -> PANIOLO.readDespatchAdvice(deep,
                                                                   true)));
    }
    assertInvalid(inTime(() -> PANIOLO.validateDespatchAdvice(bytes(nested(PANIOLO.toDespatchAdvice(DespatchAdviceTest.advice()
                                                                                                                      .build()),
                                                                           levels)))));
  }

  /**
   * Control: sub invoice lines of the XRechnung extension are nested and read.
   */
  @Test
  void nestedSubInvoiceLinesAreRead() {
    String ubl   = LimitSamples.invoice(InvoiceSyntax.UBL);
    int    start = ubl.indexOf("<cac:InvoiceLine>");
    int    end   = ubl.indexOf("</cac:InvoiceLine>");
    String line  = ubl.substring(start + "<cac:InvoiceLine>".length(),
                                 end);
    String sub = "";
    for (int i = 0; i < 5; i++) {
      sub = "<cac:SubInvoiceLine>" + line + sub + "</cac:SubInvoiceLine>";
    }
    String nested = ubl.substring(0,
                                  end) + sub + ubl.substring(end);
    assertDoesNotThrow(() -> PANIOLO.read(LimitSamples.with(nested,
                                                            "cbc:CustomizationID",
                                                            io.github.nalukit.paniolo.model.common.ProcessControl.XRECHNUNG_3_EXTENSION),
                                          ReadMode.LENIENT));
  }
}
