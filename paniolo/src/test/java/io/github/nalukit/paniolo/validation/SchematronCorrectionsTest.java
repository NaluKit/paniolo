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
import net.sf.saxon.TransformerFactoryImpl;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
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
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * The corrected expression occurs in the packaged rules only where it is expected. A new release that
 * corrects or changes the rule, or compares another name with its prefix, fails here.
 */
class SchematronCorrectionsTest {
  private static final String  RAM         = "urn:un:unece:uncefact:data:standard:ReusableAggregateBusinessInformationEntity:100";
  /** An expression that compares a complete name with one that has a prefix. */
  private static final Pattern PREFIX_NAME = Pattern.compile("(?<![\\w.-])name\\([^()]*\\)\\s*!?=\\s*['\"][\\w.-]+:");
  private static final String  TEMPLATE    = """
      <xsl:stylesheet version="2.0" xmlns:xsl="http://www.w3.org/1999/XSL/Transform" %s>
        <xsl:output method="text"/>
        <xsl:template match="/"><xsl:value-of select="//*[not(name() = 'ram:ApplicableHeaderTradeDelivery') and not(*) and not(normalize-space())]/local-name()"/></xsl:template>
      </xsl:stylesheet>
      """;

  private static List<Path> stylesheets()
      throws IOException {
    var roots = new ArrayList<Path>(List.of(XrechnungRules.bundle(),
                                            FacturXRules.bundle(),
                                            FacturXRules.zugferd25(),
                                            FacturXRules.france(),
                                            FacturXRules.orderX()));
    for (String version : XrechnungRules.LEGACY_VERSIONS) {
      roots.add(XrechnungRules.legacyBundle(version));
    }
    var stylesheets = new ArrayList<Path>();
    for (var root : roots) {
      try (Stream<Path> files = Files.walk(root)) {
        files.filter(path -> path.getFileName()
                                 .toString()
                                 .matches(".*\\.xslt?"))
             .forEach(stylesheets::add);
      }
    }
    return stylesheets;
  }

  private static int prefixNames(Document stylesheet) {
    int count        = 0;
    var instructions = stylesheet.getElementsByTagNameNS("http://www.w3.org/1999/XSL/Transform",
                                                         "*");
    for (int i = 0; i < instructions.getLength(); i++) {
      var attributes = instructions.item(i)
                                   .getAttributes();
      for (int j = 0; j < attributes.getLength(); j++) {
        if (PREFIX_NAME.matcher(attributes.item(j)
                                          .getNodeValue())
                       .find()) {
          count++;
        }
      }
    }
    return count;
  }

  @Test
  void onlyTheCurrentRulesOfXrechnungNeedTheCorrection()
      throws Exception {
    var corrected = new ArrayList<String>();
    for (var path : stylesheets()) {
      Document stylesheet;
      try (var input = Files.newInputStream(path)) {
        stylesheet = XmlDocuments.parse(input);
      }
      int published = prefixNames(stylesheet);
      assertEquals(published,
                   SchematronCorrections.correct(stylesheet.getDocumentElement()),
                   path::toString);
      assertEquals(0,
                   prefixNames(stylesheet),
                   path::toString);
      if (published > 0) {
        assertEquals(1,
                     published,
                     path::toString);
        corrected.add(path.getFileName()
                          .toString());
      }
    }
    assertEquals(List.of("XRechnung-CII-validation.xsl"),
                 corrected);
  }

  /**
   * Only the element of the namespace is exempt, whatever its prefix is.
   */
  @ParameterizedTest
  @CsvSource({ "<ram:ApplicableHeaderTradeDelivery xmlns:ram='" + RAM + "'/>, ''",
               "<biz:ApplicableHeaderTradeDelivery xmlns:biz='" + RAM + "'/>, ''",
               "<ApplicableHeaderTradeDelivery xmlns='" + RAM + "'/>, ''",
               "<ApplicableHeaderTradeDelivery/>, ApplicableHeaderTradeDelivery",
               "<biz:ApplicableHeaderTradeDelivery xmlns:biz='urn:other'/>, ApplicableHeaderTradeDelivery",
               "<ram:ApplicableHeaderTradeDelivery xmlns:ram='urn:other'/>, ApplicableHeaderTradeDelivery",
               "<ram:ApplicableHeaderTradeAgreement xmlns:ram='" + RAM + "'/>, ApplicableHeaderTradeAgreement",
               "<ram:ApplicableHeaderTradeDelivery xmlns:ram='" + RAM + "'><ram:ShipToTradeParty/></ram:ApplicableHeaderTradeDelivery>, ShipToTradeParty" })
  void theNamespaceDecides(String xml,
                           String reported)
      throws Exception {
    var stylesheet = XmlDocuments.parse(new StringReader(TEMPLATE.formatted("xmlns:ram='" + RAM + "'")));
    assertEquals(1,
                 SchematronCorrections.correct(stylesheet.getDocumentElement()));
    var out = new StringWriter();
    new TransformerFactoryImpl().newTemplates(new DOMSource(stylesheet))
                                .newTransformer()
                                .transform(new StreamSource(new StringReader(xml)),
                                           new StreamResult(out));
    assertEquals(reported,
                 out.toString());
  }

  @Test
  void aStylesheetThatDoesNotBindThePrefixIsLeftAsItIs()
      throws Exception {
    var stylesheet = XmlDocuments.parse(new StringReader(TEMPLATE.formatted("")));
    assertEquals(0,
                 SchematronCorrections.correct(stylesheet.getDocumentElement()));
  }
}
