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
import io.github.nalukit.paniolo.config.InvoiceSyntax;
import io.github.nalukit.paniolo.model.Invoice;
import io.github.nalukit.paniolo.validation.Severity;
import io.github.nalukit.paniolo.validation.ValidationMessage;
import io.github.nalukit.paniolo.validation.ValidationResult;
import io.github.nalukit.paniolo.xml.ReadMode;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The description of the buyer (BT-X-334, {@code ram:BuyerTradeParty/ram:Description}) of the
 * Factur-X profile EXTENDED (task P-EXT-01, Mustang issue #1331). The reader kept it as
 * {@code Party.additionalLegalInformation()}, but the CII writer rejected it in every profile, so a
 * valid EXTENDED invoice could not be written again. The writer now keeps it in EXTENDED and
 * EXTENDED-CTC-FR and still rejects it outside, where EN 16931 has no buyer counterpart of BT-33
 * (CII-SR-250). The national tax number of the buyer stays rejected in every profile (BR-FXEXT-03).
 */
class ExtendedBuyerDescriptionTest {
  private static final Paniolo PANIOLO     = Paniolo.create();
  private static final String  DESCRIPTION = "BUYER-LEGAL-EXTENDED";
  private static final String  UC12        = "/extended-ctc-fr/UC12_F202600025_SOUS-LIGNE_EXTENDED-CTC-FR_CII_Commentee.xml";

  private static byte[] resource(String name)
      throws IOException {
    try (InputStream input = ExtendedBuyerDescriptionTest.class.getResourceAsStream(name)) {
      assertNotNull(input,
                    name);
      return input.readAllBytes();
    }
  }

  private static byte[] sample(String name)
      throws IOException {
    return resource("/buyer-description/" + name);
  }

  private static List<String> rules(ValidationResult result,
                                    Severity severity) {
    return result.messages()
                 .stream()
                 .filter(message -> message.severity() == severity)
                 .map(ValidationMessage::ruleId)
                 .toList();
  }

  private static void assertValid(byte[] xml) {
    var result = PANIOLO.validate(xml);
    assertTrue(result.isValid(),
               () -> result.messages()
                           .toString());
  }

  /**
   * Writes the invoice as CII, checks the result with the official rules, and reads it again.
   */
  private static Invoice roundTrip(Invoice invoice) {
    byte[] written = PANIOLO.toBytes(invoice,
                                     InvoiceSyntax.CII);
    assertValid(written);
    return PANIOLO.read(written);
  }

  @ParameterizedTest
  @EnumSource(ReadMode.class)
  void keepsTheBuyerDescriptionInExtended(ReadMode mode)
      throws IOException {
    byte[] xml = sample("extended-with-description.xml");
    assertValid(xml);
    var read = PANIOLO.read(xml,
                            mode);
    assertEquals(List.of(),
                 read.warnings());
    var invoice = read.invoice();
    assertEquals(DESCRIPTION,
                 invoice.buyer()
                        .additionalLegalInformation());

    var again = roundTrip(invoice);
    assertEquals(DESCRIPTION,
                 again.buyer()
                      .additionalLegalInformation());
    // Neither moved to the seller nor into a note.
    assertNull(again.seller()
                    .additionalLegalInformation());
    assertTrue(again.notes()
                    .stream()
                    .noneMatch(note -> note.text()
                                           .contains(DESCRIPTION)));
    assertEquals(invoice,
                 again);
  }

  @ParameterizedTest
  @EnumSource(ReadMode.class)
  void addsNoBuyerDescriptionToAnInvoiceWithout(ReadMode mode)
      throws IOException {
    byte[] xml = sample("extended-without-description.xml");
    assertValid(xml);
    var read = PANIOLO.read(xml,
                            mode);
    assertEquals(List.of(),
                 read.warnings());
    assertNull(read.invoice()
                   .buyer()
                   .additionalLegalInformation());
    var again = roundTrip(read.invoice());
    assertNull(again.buyer()
                    .additionalLegalInformation());
    assertEquals(read.invoice(),
                 again);
  }

  @ParameterizedTest
  @EnumSource(ReadMode.class)
  void keepsTheBuyerDescriptionInExtendedCtcFr(ReadMode mode)
      throws IOException {
    String uc12   = new String(resource(UC12),
                               StandardCharsets.UTF_8);
    String marker = "<ram:Name>LE CLIENT</ram:Name>";
    assertTrue(uc12.contains(marker));
    byte[] xml = uc12.replace(marker,
                              marker + "<ram:Description>" + DESCRIPTION + "</ram:Description>")
                     .getBytes(StandardCharsets.UTF_8);
    assertValid(xml);
    var invoice = PANIOLO.read(xml,
                               mode)
                         .invoice();
    assertEquals(DESCRIPTION,
                 invoice.buyer()
                        .additionalLegalInformation());
    assertEquals(DESCRIPTION,
                 roundTrip(invoice).buyer()
                                   .additionalLegalInformation());
  }

  /**
   * EN 16931 and XRechnung accept the element with the warning CII-SR-250 only; the writer keeps
   * rejecting it there instead of writing what these profiles say should not be present.
   */
  @ParameterizedTest
  @ValueSource(strings = { "en16931-with-description.xml",
                           "xrechnung-with-description.xml" })
  void rejectsTheBuyerDescriptionOutsideExtended(String name)
      throws IOException {
    var result = PANIOLO.validate(sample(name));
    assertTrue(result.isValid(),
               () -> result.messages()
                           .toString());
    assertTrue(rules(result,
                     Severity.WARNING).contains("CII-SR-250"),
               () -> result.messages()
                           .toString());
    var invoice = PANIOLO.read(sample(name),
                               ReadMode.STRICT)
                         .invoice();
    assertEquals(DESCRIPTION,
                 invoice.buyer()
                        .additionalLegalInformation());
    var rejected = assertThrows(IllegalArgumentException.class,
                                () -> PANIOLO.toXml(invoice,
                                                    InvoiceSyntax.CII));
    assertTrue(rejected.getMessage()
                       .startsWith("Buyer additional legal information has no EN 16931 mapping"),
               rejected::getMessage);
    assertThrows(IllegalArgumentException.class,
                 () -> PANIOLO.toXml(invoice,
                                     InvoiceSyntax.UBL));
  }

  /**
   * The national tax number of the buyer (FC) is not allowed in EXTENDED either; the fix for the
   * description must not let it through.
   */
  @ParameterizedTest
  @EnumSource(value = ReadMode.class,
              names = { "LENIENT",
                        "LENIENT_KEEP_LINES" })
  void keepsRejectingTheBuyerTaxNumberInExtended(ReadMode mode)
      throws IOException {
    byte[] xml    = sample("extended-buyer-tax-number-invalid.xml");
    var    result = PANIOLO.validate(xml);
    assertFalse(result.isValid());
    // The rules of Factur-X 1.10.0 flag these findings fatal, those of 1.09.2 give them no flag (error).
    var errors = new java.util.ArrayList<>(rules(result,
                                                 Severity.ERROR));
    errors.addAll(rules(result,
                        Severity.FATAL));
    assertTrue(errors.contains("BR-FXEXT-03") && errors.contains("FX-SCH-A-000703"),
               errors::toString);
    var invoice = PANIOLO.read(xml,
                               mode)
                         .invoice();
    assertEquals("12/345/67890",
                 invoice.buyer()
                        .taxId());
    var rejected = assertThrows(IllegalArgumentException.class,
                                () -> PANIOLO.toXml(invoice,
                                                    InvoiceSyntax.CII));
    assertEquals("Buyer national tax identifier has no EN 16931 mapping",
                 rejected.getMessage());
  }
}
