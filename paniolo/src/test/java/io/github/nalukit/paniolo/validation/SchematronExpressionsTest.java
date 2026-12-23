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
import io.github.nalukit.paniolo.validation.SchematronExpressions.Replacement;
import io.github.nalukit.paniolo.xml.util.XmlDocuments;
import net.sf.saxon.TransformerFactoryImpl;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.w3c.dom.Document;

import javax.xml.transform.dom.DOMSource;
import javax.xml.transform.stream.StreamResult;
import javax.xml.transform.stream.StreamSource;
import java.io.IOException;
import java.io.StringReader;
import java.io.StringWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The replaced expressions occur in the packaged rules and mean the same as the published ones. A new
 * release that states a rule in another way fails here, so that the replacement is adapted.
 */
class SchematronExpressionsTest {
  private static final String HEAD = """
      <xsl:stylesheet version="2.0" xmlns:xsl="http://www.w3.org/1999/XSL/Transform"
                      xmlns:rsm="urn:rsm" xmlns:ram="urn:ram">
        <xsl:output method="text"/>
      """;

  private static List<Path> stylesheets(Path root,
                                        String name)
      throws IOException {
    try (Stream<Path> files = Files.walk(root)) {
      return files.filter(Files::isRegularFile)
                  .filter(path -> path.getFileName()
                                      .toString()
                                      .matches(name))
                  .sorted()
                  .toList();
    }
  }

  private static int replaced(Path stylesheet,
                              Replacement replacement)
      throws Exception {
    try (var input = Files.newInputStream(stylesheet)) {
      return SchematronExpressions.replace(XmlDocuments.parse(input)
                                                       .getDocumentElement(),
                                           replacement);
    }
  }

  private static Path xrechnung(String version) {
    return version.isEmpty() ?
           XrechnungRules.bundle() :
           XrechnungRules.legacyBundle(version);
  }

  @Test
  void theRuleForTelephoneNumbersIsReplacedInEveryReleaseThatHasIt()
      throws Exception {
    var versions = new ArrayList<String>(XrechnungRules.LEGACY_VERSIONS);
    versions.add("");
    var with = new ArrayList<String>();
    for (String version : versions) {
      for (var stylesheet : stylesheets(xrechnung(version),
                                        "XRechnung-(CII|UBL)-validation.*\\.xsl")) {
        String text = Files.readString(stylesheet);
        if (text.contains("BR-DE-27")) {
          with.add(version);
          assertEquals(1,
                       replaced(stylesheet,
                                SchematronExpressions.THREE_DIGITS),
                       stylesheet::toString);
        }
      }
    }
    assertTrue(with.stream()
                   .distinct()
                   .count() >= 3 && with.contains(""),
               with::toString);
  }

  @Test
  void theRuleForPaymentTermsIsReplacedInTheReleaseThatHasIt()
      throws Exception {
    var stylesheets = stylesheets(xrechnung("2.0"),
                                  "XRechnung-(CII|UBL)-validation.*\\.xsl");
    assertEquals(3,
                 stylesheets.size());
    for (var stylesheet : stylesheets) {
      assertTrue(replaced(stylesheet,
                          SchematronExpressions.LAST_LINE_BREAK) > 0,
                 stylesheet::toString);
    }
  }

  @Test
  void theRulesForSubLinesAreReplaced()
      throws Exception {
    for (var root : List.of(FacturXRules.bundle(),
                            FacturXRules.zugferd25())) {
      var stylesheet = stylesheets(root,
                                   "FACTUR-X_EXTENDED\\.xslt").get(0);
      for (var replacement : List.of(SchematronExpressions.CHILDREN,
                                     SchematronExpressions.CHILDREN_AS_WRITTEN,
                                     SchematronExpressions.PARENT)) {
        assertTrue(replaced(stylesheet,
                            replacement) > 0,
                   () -> stylesheet + " " + replacement);
      }
      assertNoComparisonOfAllLines(stylesheet);
    }
    var french = stylesheets(FacturXRules.france(),
                             "EXTENDED-CTC-FR-CII\\.xslt").get(0);
    assertTrue(replaced(french,
                        SchematronExpressions.CHILDREN_AS_WRITTEN) > 0);
    assertNoComparisonOfAllLines(french);
  }

  /**
   * No path over all lines is left that selects by the parent line.
   */
  private static void assertNoComparisonOfAllLines(Path stylesheet)
      throws Exception {
    Document document;
    try (var input = Files.newInputStream(stylesheet)) {
      document = XmlDocuments.parse(input);
    }
    SchematronExpressions.simplify(document.getDocumentElement());
    // Other elements repeat the published expression in the report.
    var instructions = document.getElementsByTagNameNS("http://www.w3.org/1999/XSL/Transform",
                                                       "*");
    for (int i = 0; i < instructions.getLength(); i++) {
      var attributes = instructions.item(i)
                                   .getAttributes();
      for (String name : List.of("test",
                                 "select")) {
        var attribute = attributes.getNamedItem(name);
        if (attribute != null) {
          assertFalse(attribute.getNodeValue()
                               .matches("(?s).*//?(rsm:[A-Za-z]+/){0,2}ram:IncludedSupplyChainTradeLineItem\\[\\s*(normalize-space\\()?ram:AssociatedDocumentLineDocument/ram:ParentLineID.*"),
                      attribute::getNodeValue);
        }
      }
    }
  }

  @ParameterizedTest
  @ValueSource(strings = { "",
                           "1",
                           "a1b2",
                           "123",
                           "1a2\nb3",
                           "x1y2z3w4",
                           "+49 (0) 30",
                           "\u0661\u0662\u0663" })
  void threeDigitsMeanTheSame(String text)
      throws Exception {
    assertSame("<xsl:template match=\"/\"><xsl:value-of select=\"matches(string(/x), '.*([0-9].*){3,}.*')\"/></xsl:template>",
               SchematronExpressions.THREE_DIGITS,
               "<x>" + text + "</x>");
  }

  @ParameterizedTest
  @ValueSource(strings = { "",
                           "a",
                           "a\n",
                           "a\n \t",
                           "a\n\n\n",
                           "a\n\nb",
                           "a\nb\n",
                           "\n",
                           "a\n\u00a0" })
  void aLastLineBreakMeansTheSame(String text)
      throws Exception {
    assertSame("<xsl:template match=\"/\"><xsl:value-of select=\"matches(string(/x), '\\n\\s*$')\"/></xsl:template>",
               SchematronExpressions.LAST_LINE_BREAK,
               "<x>" + text + "</x>");
  }

  /**
   * Lines without parent, with an unknown one, with white space around the identifier, with equal and
   * with empty identifiers.
   */
  @Test
  void theLinesBelowALineAreTheSame()
      throws Exception {
    String line = "ram:IncludedSupplyChainTradeLineItem";
    String xml  = "<rsm:CrossIndustryInvoice xmlns:rsm='urn:rsm' xmlns:ram='urn:ram'><rsm:SupplyChainTradeTransaction>" +
                  line("1",
                       null,
                       "GROUP") +
                  line("2",
                       "1",
                       "GROUP") +
                  line(" 3 ",
                       " 2 ",
                       "DETAIL") +
                  line("4",
                       "3",
                       "DETAIL") +
                  line("4",
                       "9",
                       "GROUP") +
                  line("",
                       "",
                       "DETAIL") +
                  line("5",
                       "4",
                       "DETAIL") +
                  "</rsm:SupplyChainTradeTransaction></rsm:CrossIndustryInvoice>";
    String id     = "ram:AssociatedDocumentLineDocument/ram:LineID";
    String parent = "ram:AssociatedDocumentLineDocument/ram:ParentLineID";
    String status = "ram:AssociatedDocumentLineDocument/ram:LineStatusReasonCode";
    String each   = "<xsl:template match=\"/\"><xsl:for-each select=\"//" + line + "\"><xsl:value-of select=\"@\"/>;</xsl:for-each></xsl:template>";
    assertSame(each.replace("@",
                            "for $lineID in normalize-space(" + id + ") return count(//" + line + "[normalize-space(" + parent + ") = $lineID and " + status + " = 'DETAIL'])"),
               SchematronExpressions.CHILDREN,
               xml);
    assertSame(each.replace("@",
                            "for $item in . return count(//" + line + "[ normalize-space(" + parent + ") = normalize-space($item/" + id + ") and " + status + " = 'DETAIL'])"),
               SchematronExpressions.CHILDREN,
               xml);
    for (String root : List.of("/",
                               "//")) {
      assertSame(each.replace("@",
                              "for $lineID in " + id + " return count(" + root + "rsm:CrossIndustryInvoice/rsm:SupplyChainTradeTransaction/" + line + "[" + parent + " = $lineID and " + status + " = 'GROUP'])"),
                 SchematronExpressions.CHILDREN_AS_WRITTEN,
                 xml);
    }
    assertSame(each.replace("@",
                            "some $p in //" + line + "/" + id + " satisfies normalize-space($p) = normalize-space(" + parent + ") "),
               SchematronExpressions.PARENT,
               xml);
  }

  private static String line(String id,
                             String parent,
                             String status) {
    return "<ram:IncludedSupplyChainTradeLineItem><ram:AssociatedDocumentLineDocument><ram:LineID>" + id + "</ram:LineID>" +
           (parent == null ?
            "" :
            "<ram:ParentLineID>" + parent + "</ram:ParentLineID>") +
           "<ram:LineStatusReasonCode>" + status + "</ram:LineStatusReasonCode></ram:AssociatedDocumentLineDocument></ram:IncludedSupplyChainTradeLineItem>";
  }

  private static void assertSame(String template,
                                 Replacement replacement,
                                 String xml)
      throws Exception {
    var published = XmlDocuments.parse(new StringReader(HEAD + template + "</xsl:stylesheet>"));
    var changed   = XmlDocuments.parse(new StringReader(HEAD + template + "</xsl:stylesheet>"));
    assertEquals(1,
                 SchematronExpressions.replace(changed.getDocumentElement(),
                                               replacement));
    assertEquals(transform(published,
                           xml),
                 transform(changed,
                           xml));
  }

  private static String transform(Document stylesheet,
                                  String xml)
      throws Exception {
    var out = new StringWriter();
    new TransformerFactoryImpl().newTemplates(new DOMSource(stylesheet))
                                .newTransformer()
                                .transform(new StreamSource(new StringReader(xml)),
                                           new StreamResult(out));
    return out.toString();
  }
}
