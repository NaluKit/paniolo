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
import org.junit.jupiter.api.function.Executable;
import org.junit.jupiter.api.function.ThrowingSupplier;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Valid documents and the changes the tests of the limits make to them. The large documents are
 * built in memory, none is stored in the repository.
 */
final class LimitSamples {
  static final Paniolo  PANIOLO = Paniolo.create();
  /**
   * Fails a call that takes longer instead of blocking the build. A call takes a few hundred
   * milliseconds at most; the rest is for a slow machine of the CI.
   */
  static final Duration LIMIT   = Duration.ofSeconds(3);

  private LimitSamples() {
  }

  static String invoice(InvoiceSyntax syntax) {
    return PANIOLO.toXml(TestInvoices.invoice(InvoiceTypeCode.CODE_380,
                                              "LIMIT-1"),
                         syntax);
  }

  static String zugferd1() {
    try (InputStream input = LimitSamples.class.getResourceAsStream("/regression/zugferd1-party-identifiers.xml")) {
      return new String(input.readAllBytes(),
                        StandardCharsets.UTF_8);
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  static byte[] bytes(String xml) {
    return xml.getBytes(StandardCharsets.UTF_8);
  }

  /**
   * The document with another text in the first element of the name.
   */
  static String with(String xml,
                     String element,
                     String text) {
    var matcher = Pattern.compile("(<" + element + "(?: [^>]*)?>)[^<]*(</" + element + ">)")
                         .matcher(xml);
    assertTrue(matcher.find(),
               () -> "no " + element + " in the sample");
    return matcher.replaceFirst("$1" + Matcher.quoteReplacement(text) + "$2");
  }

  /**
   * The UBL document with other payment terms, before the totals.
   */
  static String withUblTerms(String xml,
                             String terms) {
    String without = xml.replaceFirst("(?s)<cac:PaymentTerms>.*?</cac:PaymentTerms>\\s*",
                                      "");
    int    total   = without.indexOf("<cac:TaxTotal>");
    int    change  = without.indexOf("<cac:AllowanceCharge>");
    int    end     = change > 0 && change < total ?
                     change :
                     total;
    return without.substring(0,
                             end) + "<cac:PaymentTerms><cbc:Note>" + terms + "</cbc:Note></cac:PaymentTerms>" + without.substring(end);
  }

  /**
   * The document with nested elements at the end of the root element.
   */
  static String nested(String xml,
                       int levels) {
    int end = xml.lastIndexOf("</");
    return xml.substring(0,
                         end) + "<x>".repeat(levels) + "</x>".repeat(levels) + xml.substring(end);
  }

  static <T> T inTime(ThrowingSupplier<T> call) {
    return inTime(LIMIT,
                  call);
  }

  static <T> T inTime(Duration limit,
                      ThrowingSupplier<T> call) {
    return assertTimeoutPreemptively(limit,
                                     call);
  }

  static IllegalArgumentException rejectedInTime(Executable call) {
    return rejectedInTime(LIMIT,
                          call);
  }

  static IllegalArgumentException rejectedInTime(Duration limit,
                                                 Executable call) {
    return inTime(limit,
                  () -> assertThrows(IllegalArgumentException.class,
                                     call));
  }
}
