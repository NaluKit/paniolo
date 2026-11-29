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
package io.github.nalukit.paniolo.validation;

import io.github.nalukit.paniolo.rules.facturx.FacturXRules;
import io.github.nalukit.paniolo.rules.xrechnung.XrechnungRules;
import io.github.nalukit.paniolo.xml.util.XmlDocuments;
import org.junit.jupiter.api.Test;
import org.w3c.dom.Document;
import org.w3c.dom.Element;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The preparation of the compiled Schematron stylesheets produces exactly the stylesheets the
 * earlier element-by-element removal produced, for every packaged stylesheet.
 */
class StreamlineTest {
  private static final String SVRL = "http://purl.oclc.org/dsdl/svrl";
  private static final String XSL  = "http://www.w3.org/1999/XSL/Transform";

  @Test
  void producesTheSameStylesheetsAsTheEarlierRemoval() throws Exception {
    int checked = 0;
    int removed = 0;
    for (var stylesheet : packagedStylesheets()) {
      var expected = parse(stylesheet);
      var actual   = parse(stylesheet);
      int fired = count(actual,
                        "fired-rule");
      int asserts = count(actual,
                          "failed-assert") + count(actual,
                                                   "successful-report");
      earlierStreamline(expected.getDocumentElement());
      InvoiceValidator.streamline(actual.getDocumentElement(),
                                  false);
      assertTrue(expected.isEqualNode(actual),
                 stylesheet.toString());
      assertEquals(0,
                   count(actual,
                         "fired-rule"),
                   stylesheet.toString());
      assertEquals(asserts,
                   count(actual,
                         "failed-assert") + count(actual,
                                                  "successful-report"),
                   stylesheet.toString());
      assertEquals("#all",
                   actual.getDocumentElement()
                         .getAttribute("exclude-result-prefixes"));
      checked++;
      removed += fired;
    }
    // XRechnung (current and older), Factur-X, ZUGFeRD 1.0, Order-X and EXTENDED-CTC-FR.
    assertTrue(checked >= 20,
               "stylesheets checked: " + checked);
    assertTrue(removed >= 2_000,
               "fired-rule elements removed: " + removed);
  }

  @Test
  void ruleStatisticsKeepTheFiredRules() throws Exception {
    var stylesheet = packagedStylesheets().stream()
                                          .filter(path -> path.getFileName()
                                                              .toString()
                                                              .equals("FACTUR-X_EXTENDED.xslt"))
                                          .findFirst()
                                          .orElseThrow();
    var document = parse(stylesheet);
    int fired    = count(document,
                         "fired-rule");
    assertTrue(fired > 0);
    InvoiceValidator.streamline(document.getDocumentElement(),
                                true);
    assertEquals(fired,
                 count(document,
                       "fired-rule"));
    assertEquals("#all",
                 document.getDocumentElement()
                         .getAttribute("exclude-result-prefixes"));
  }

  /**
   * The removal as it was before: element by element from the end of the live node list.
   */
  private static void earlierStreamline(Element stylesheet) {
    stylesheet.setAttributeNS(null,
                              "exclude-result-prefixes",
                              "#all");
    var fired = stylesheet.getElementsByTagNameNS(SVRL,
                                                  "fired-rule");
    for (int i = fired.getLength() - 1; i >= 0; i--) {
      var element = fired.item(i);
      element.getParentNode()
             .removeChild(element);
    }
  }

  private static List<Path> packagedStylesheets() throws IOException, org.xml.sax.SAXException {
    var roots = new ArrayList<Path>();
    roots.add(XrechnungRules.bundle());
    for (var version : XrechnungRules.LEGACY_VERSIONS) {
      roots.add(XrechnungRules.legacyBundle(version));
    }
    roots.add(FacturXRules.bundle());
    roots.add(FacturXRules.zugferd1());
    roots.add(FacturXRules.orderX());
    roots.add(FacturXRules.france());
    var stylesheets = new ArrayList<Path>();
    for (var root : roots) {
      try (Stream<Path> files = Files.walk(root)) {
        for (var file : files.filter(Files::isRegularFile)
                             .filter(path -> path.toString()
                                                 .endsWith(".xsl") || path.toString()
                                                                          .endsWith(".xslt"))
                             .sorted()
                             .toList()) {
          var document = parse(file);
          if (XSL.equals(document.getDocumentElement()
                                 .getNamespaceURI()) && count(document,
                                                              "fired-rule") > 0) {
            stylesheets.add(file);
          }
        }
      }
    }
    return stylesheets;
  }

  private static Document parse(Path file) throws IOException, org.xml.sax.SAXException {
    try (InputStream input = Files.newInputStream(file)) {
      return XmlDocuments.parse(input);
    }
  }

  private static int count(Document document,
                           String name) {
    return document.getElementsByTagNameNS(SVRL,
                                           name)
                   .getLength();
  }

}
