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
import org.w3c.dom.Document;
import org.w3c.dom.Element;

import javax.xml.transform.dom.DOMSource;
import javax.xml.transform.stream.StreamResult;
import java.io.IOException;
import java.io.InputStream;
import java.io.StringReader;
import java.io.StringWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Sharing document-wide paths of the Schematron stylesheets in global variables changes the
 * evaluation, not the result.
 */
class SchematronHoistingTest {
  private static final String HEAD = """
      <xsl:stylesheet version="2.0" xmlns:xsl="http://www.w3.org/1999/XSL/Transform"
                      xmlns:rsm="urn:rsm" xmlns:ram="urn:ram">
        <xsl:output method="text"/>
      """;
  private static final String XML  = """
      <rsm:C xmlns:rsm="urn:rsm" xmlns:ram="urn:ram">
        <rsm:SupplyChainTradeTransaction>
          <ram:L><ram:S>1</ram:S></ram:L>
          <ram:L><ram:S>2</ram:S></ram:L>
          <ram:H><ram:P><ram:Start>1</ram:Start></ram:P><ram:Y>a</ram:Y><ram:Y>b</ram:Y></ram:H>
        </rsm:SupplyChainTradeTransaction>
      </rsm:C>
      """;

  @Test
  void movesTheRootPrefixOfAPathIntoAVariable() throws Exception {
    var stylesheet = stylesheet("""
                                  <xsl:template match="/"><xsl:value-of select="count(//rsm:SupplyChainTradeTransaction/ram:H/ram:Y)"/></xsl:template>
                                  """);
    assertEquals(1,
                 SchematronHoisting.hoist(stylesheet.getDocumentElement()));
    assertEquals("count($paniolo_shared_1)",
                 select(stylesheet,
                        "value-of"));
    assertEquals("//rsm:SupplyChainTradeTransaction/ram:H/ram:Y",
                 select(stylesheet,
                        "variable"));
  }

  @Test
  void stopsBeforeAStepWithAPredicateAndKeepsPositions() throws Exception {
    var stylesheet = stylesheet("""
                                  <xsl:template match="/"><xsl:value-of select="/rsm:C/rsm:SupplyChainTradeTransaction/ram:H/ram:Y[2]"/></xsl:template>
                                  """);
    SchematronHoisting.hoist(stylesheet.getDocumentElement());
    assertEquals("$paniolo_shared_1/ram:Y[2]",
                 select(stylesheet,
                        "value-of"));
    assertEquals("/rsm:C/rsm:SupplyChainTradeTransaction/ram:H",
                 select(stylesheet,
                        "variable"));
  }

  @Test
  void leavesCheapAndRelativePathsAndLiteralsAlone() throws Exception {
    var stylesheet = stylesheet("""
                                  <xsl:template match="ram:L"><xsl:value-of select="concat('//rsm:A/rsm:B', /rsm:C, ../ram:H/ram:Y, ram:S/@x)"/></xsl:template>
                                  """);
    assertEquals(0,
                 SchematronHoisting.hoist(stylesheet.getDocumentElement()));
    assertEquals("concat('//rsm:A/rsm:B', /rsm:C, ../ram:H/ram:Y, ram:S/@x)",
                 select(stylesheet,
                        "value-of"));
  }

  @Test
  void leavesAPathAloneWhosePrefixIsRedeclaredAtTheUse() throws Exception {
    var stylesheet = stylesheet("""
                                  <xsl:template match="/"><xsl:value-of xmlns:ram="urn:other" select="//rsm:SupplyChainTradeTransaction/ram:H/ram:Y"/></xsl:template>
                                  """);
    assertEquals(0,
                 SchematronHoisting.hoist(stylesheet.getDocumentElement()));
  }

  @Test
  void evaluatesAPatternPredicateOfTheTransactionOnce() throws Exception {
    var stylesheet = stylesheet("""
                                  <xsl:template match="rsm:SupplyChainTradeTransaction[ram:H/ram:P/ram:Start]/ram:L/ram:S">S<xsl:value-of select="."/>;</xsl:template>
                                  <xsl:template match="rsm:SupplyChainTradeTransaction[ram:H/ram:P/ram:End]/ram:L/ram:S">E<xsl:value-of select="."/>;</xsl:template>
                                  <xsl:template match="text()"/>
                                  """);
    SchematronHoisting.hoist(stylesheet.getDocumentElement());
    var matches = new ArrayList<String>();
    var templates = stylesheet.getElementsByTagNameNS("http://www.w3.org/1999/XSL/Transform",
                                                      "template");
    for (int i = 0; i < templates.getLength(); i++) {
      matches.add(((Element) templates.item(i)).getAttribute("match"));
    }
    assertEquals("rsm:SupplyChainTradeTransaction[. intersect $paniolo_shared_1]/ram:L/ram:S",
                 matches.get(0));
    assertEquals("rsm:SupplyChainTradeTransaction[. intersect $paniolo_shared_2]/ram:L/ram:S",
                 matches.get(1));
  }

  @Test
  void givesTheSameOutputForRewrittenStylesheets() throws Exception {
    String body = """
        <xsl:template match="/">
          <xsl:value-of select="count(//rsm:SupplyChainTradeTransaction/ram:H/ram:Y)"/>|<xsl:value-of select="/rsm:C/rsm:SupplyChainTradeTransaction/ram:H/ram:Y[2]"/>|<xsl:apply-templates select="//ram:S"/>
        </xsl:template>
        <xsl:template match="rsm:SupplyChainTradeTransaction[ram:H/ram:P/ram:Start]/ram:L/ram:S">S<xsl:value-of select="."/>;</xsl:template>
        <xsl:template match="rsm:SupplyChainTradeTransaction[ram:H/ram:P/ram:End]/ram:L/ram:S">E<xsl:value-of select="."/>;</xsl:template>
        """;
    var original  = stylesheet(body);
    var rewritten = stylesheet(body);
    assertTrue(SchematronHoisting.hoist(rewritten.getDocumentElement()) >= 3);
    assertEquals(transform(original),
                 transform(rewritten));
    assertEquals("2|b|S1;S2;",
                 transform(rewritten).replaceAll("\\s+",
                                                 ""));
  }

  @Test
  void evaluatesThePathBehindTheStepsUpOnce() throws Exception {
    String body = """
        <xsl:template match="/"><xsl:apply-templates select="//ram:Start"/></xsl:template>
        <xsl:template match="rsm:SupplyChainTradeTransaction[ram:H/ram:P/ram:Start]/ram:H/ram:P/ram:Start">
          <xsl:value-of select="concat('start=', ../../ram:H/ram:Y[2], '|', ../../ram:H/ram:P/ram:Start, '|', ../ram:Start, '|', ../../../ram:H/ram:Y[1])"/>
        </xsl:template>
        """;
    var original  = stylesheet(body);
    var rewritten = stylesheet(body);
    SchematronHoisting.hoist(rewritten.getDocumentElement());
    // Three steps up reach the transaction: the path behind them is shared; the shorter ways up stay.
    var selects = new ArrayList<String>();
    var values  = rewritten.getElementsByTagNameNS("http://www.w3.org/1999/XSL/Transform",
                                                   "value-of");
    for (int i = 0; i < values.getLength(); i++) {
      selects.add(((Element) values.item(i)).getAttribute("select"));
    }
    assertEquals(1,
                 selects.size());
    assertTrue(selects.get(0)
                      .contains("$paniolo_shared_"),
               selects.get(0));
    assertTrue(selects.get(0)
                      .contains("../ram:Start"),
               "a single step up stays: " + selects.get(0));
    assertEquals(transform(original),
                 transform(rewritten));
  }

  @Test
  void keepsTheStepsUpInPredicatesAndInsideOtherContexts() throws Exception {
    // The pattern has one step below the singleton element; "../" in a predicate or below a
    // for-each leads from the line to the transaction, not from the transaction to the invoice.
    String body = """
        <xsl:template match="/"><xsl:apply-templates select="//rsm:SupplyChainTradeTransaction"/></xsl:template>
        <xsl:template match="rsm:CrossIndustryInvoice/rsm:SupplyChainTradeTransaction">
          <xsl:value-of select="count(ram:L[ram:S = ../ram:H/ram:Y])"/>|<xsl:for-each select="ram:L"><xsl:value-of select="../ram:H/ram:Y[1]"/>,</xsl:for-each>|<xsl:value-of select="count(ram:L/(../ram:H))"/>|<xsl:value-of select="count(../rsm:SupplyChainTradeTransaction/ram:H/ram:Y)"/>
        </xsl:template>
        """;
    String xml = """
        <rsm:CrossIndustryInvoice xmlns:rsm="urn:rsm" xmlns:ram="urn:ram">
          <rsm:SupplyChainTradeTransaction>
            <ram:L><ram:S>1</ram:S></ram:L>
            <ram:L><ram:S>2</ram:S></ram:L>
            <ram:H><ram:Y>2</ram:Y></ram:H>
          </rsm:SupplyChainTradeTransaction>
        </rsm:CrossIndustryInvoice>
        """;
    var original  = stylesheet(body);
    var rewritten = stylesheet(body);
    SchematronHoisting.hoist(rewritten.getDocumentElement());
    assertEquals(transform(original,
                           xml),
                 transform(rewritten,
                           xml));
    assertEquals("1|2,2,|1|1",
                 transform(rewritten,
                           xml).replaceAll("\\s+",
                                           ""));
  }

  @Test
  void recognizesExpressionsThatDoNotDependOnTheContext() {
    assertTrue(SchematronHoisting.independent("every $a in //ram:L[ram:S = '1'] satisfies number(normalize-space($a/ram:S)) = 1"));
    assertTrue(SchematronHoisting.independent("count(//ram:L) * 2 = sum(for $l in //ram:L return xs:decimal($l/ram:S))"));
    assertTrue(SchematronHoisting.independent("not(some $a in /rsm:C//ram:L satisfies $a/@x = ('a', 'b'))"));
    // Relative paths, the context node, positions and functions of the context depend on it.
    assertEquals(false,
                 SchematronHoisting.independent("every $a in //ram:L satisfies ram:S = '1'"));
    assertEquals(false,
                 SchematronHoisting.independent("every $a in //ram:L satisfies . = '1'"));
    assertEquals(false,
                 SchematronHoisting.independent("every $a in //ram:L satisfies ../ram:S = '1'"));
    assertEquals(false,
                 SchematronHoisting.independent("some $a in //ram:L satisfies @x = '1'"));
    assertEquals(false,
                 SchematronHoisting.independent("some $a in //ram:L satisfies normalize-space() = '1'"));
    assertEquals(false,
                 SchematronHoisting.independent("some $a in //ram:L satisfies position() = 1"));
    assertEquals(false,
                 SchematronHoisting.independent("some $a in //ram:L satisfies text() = '1'"));
    assertEquals(false,
                 SchematronHoisting.independent("some $a in //ram:L satisfies self::ram:L"));
  }

  @Test
  void movesALoopOverTheDocumentIntoAVariableOnlyIfItIgnoresTheContext() throws Exception {
    String body = """
        <xsl:template match="/"><xsl:apply-templates select="//ram:L"/></xsl:template>
        <xsl:template match="ram:L">
          <xsl:if test="every $a in //ram:L[ram:S &gt; 0] satisfies number($a/ram:S) &lt; 10">A</xsl:if>
          <xsl:if test="some $a in //ram:L satisfies number($a/ram:S) = number(ram:S) + 1">B</xsl:if>
          <xsl:if test="count(//ram:L) = sum(for $a in //ram:L return 1)">C</xsl:if>;
        </xsl:template>
        """;
    var original  = stylesheet(body);
    var rewritten = stylesheet(body);
    SchematronHoisting.hoist(rewritten.getDocumentElement());
    var tests = new ArrayList<String>();
    var ifs   = rewritten.getElementsByTagNameNS("http://www.w3.org/1999/XSL/Transform",
                                                 "if");
    for (int i = 0; i < ifs.getLength(); i++) {
      tests.add(((Element) ifs.item(i)).getAttribute("test"));
    }
    assertTrue(tests.get(0)
                    .startsWith("$paniolo_shared_"),
               tests.get(0));
    assertTrue(tests.get(1)
                    .contains("ram:S)"),
               "depends on the context: " + tests.get(1));
    assertTrue(tests.get(2)
                    .startsWith("$paniolo_shared_"),
               tests.get(2));
    assertEquals(transform(original),
                 transform(rewritten));
  }

  @Test
  void packagedStylesheetsStillCompileAndShareTheirPaths() throws Exception {
    int shared = 0;
    int checked = 0;
    for (var path : packagedStylesheets()) {
      Document document;
      try (InputStream input = Files.newInputStream(path)) {
        document = XmlDocuments.parse(input);
      }
      shared += SchematronHoisting.hoist(document.getDocumentElement());
      new TransformerFactoryImpl().newTemplates(new DOMSource(document));
      checked++;
    }
    assertTrue(checked >= 20,
               "stylesheets checked: " + checked);
    assertTrue(shared >= 20,
               "shared paths: " + shared);
  }

  private static String select(Document stylesheet,
                               String element) {
    return ((Element) stylesheet.getElementsByTagNameNS("http://www.w3.org/1999/XSL/Transform",
                                                        element)
                                .item(0)).getAttribute("select");
  }

  private static Document stylesheet(String body) throws IOException, org.xml.sax.SAXException {
    return XmlDocuments.parse(new StringReader(HEAD + body + "</xsl:stylesheet>"));
  }

  private static String transform(Document stylesheet) throws Exception {
    return transform(stylesheet,
                     XML);
  }

  private static String transform(Document stylesheet,
                                  String xml) throws Exception {
    var templates = new TransformerFactoryImpl().newTemplates(new DOMSource(stylesheet));
    var out       = new StringWriter();
    templates.newTransformer()
             .transform(new javax.xml.transform.stream.StreamSource(new StringReader(xml)),
                        new StreamResult(out));
    return out.toString();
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
        stylesheets.addAll(files.filter(Files::isRegularFile)
                                .filter(path -> path.toString()
                                                    .endsWith("-validation.xsl") || path.toString()
                                                                                        .endsWith(".xslt"))
                                .sorted()
                                .toList());
      }
    }
    return stylesheets;
  }
}
