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
import io.github.nalukit.paniolo.xml.util.XmlDocuments;
import net.sf.saxon.TransformerFactoryImpl;
import org.junit.jupiter.api.Test;
import org.w3c.dom.Element;

import javax.xml.transform.dom.DOMSource;
import javax.xml.transform.stream.StreamResult;
import javax.xml.transform.stream.StreamSource;
import java.io.StringReader;
import java.io.StringWriter;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Patterns that begin at the elements they are for find the same as patterns that walk over the document.
 */
class SchematronContextsTest {
  private static final String INVOICE = """
      <a:Invoice xmlns:a="urn:a">text
        <a:Line id="1"><a:Name>x</a:Name><a:Name kind="k">y</a:Name><!-- c --></a:Line>
        <a:Other><a:Line id="2"><a:Name kind="k">z</a:Name></a:Line></a:Other>
        <a:Line id="3"><a:Line id="4"><a:Name/></a:Line><a:Name kind="l"/></a:Line>
      </a:Invoice>""";

  /**
   * A stylesheet with one pattern as the usual compiler writes it.
   *
   * @param rules   the templates of the rules; # stands for the mode
   * @param further further elements of the stylesheet
   */
  private static String stylesheet(String rules,
                                   String further) {
    return """
        <xsl:stylesheet version="2.0" xmlns:xsl="http://www.w3.org/1999/XSL/Transform" xmlns:a="urn:a">
          <xsl:template match="text()" priority="-1"/>
          <xsl:template match="/">
            <report>
              <pattern><xsl:apply-templates/></pattern>
              <xsl:apply-templates select="/" mode="M1"/>
            </report>
          </xsl:template>
          @RULES
          <xsl:template match="text()" mode="M1" priority="-1"/>
          <xsl:template match="@*|node()" mode="M1" priority="-2">
            <xsl:apply-templates select="*|comment()|processing-instruction()" mode="M1"/>
          </xsl:template>
          @FURTHER
        </xsl:stylesheet>""".replace("@RULES",
                                     rules)
                            .replace("@FURTHER",
                                     further);
  }

  private static String rule(String context) {
    return """
        <xsl:template match="CONTEXT" mode="M1" priority="1000">
          <found context="CONTEXT"><xsl:value-of select="string-join((name(), @id, @kind, string(count(preceding::*))), ' ')"/></found>
          <xsl:apply-templates select="*|comment()|processing-instruction()" mode="M1"/>
        </xsl:template>""".replace("CONTEXT",
                                   context);
  }

  private static Element parse(String stylesheet) throws Exception {
    return XmlDocuments.parse(new StringReader(stylesheet))
                       .getDocumentElement();
  }

  private static String run(Element stylesheet) throws Exception {
    var out = new StringWriter();
    new TransformerFactoryImpl().newTemplates(new DOMSource(stylesheet.getOwnerDocument()))
                                .newTransformer()
                                .transform(new StreamSource(new StringReader(INVOICE)),
                                           new StreamResult(out));
    return out.toString();
  }

  private static void assertSameResult(int changes,
                                       int found,
                                       String stylesheet) throws Exception {
    var    root     = parse(stylesheet);
    String expected = run(root);
    assertEquals(changes,
                 SchematronContexts.select(root),
                 stylesheet);
    assertEquals(expected,
                 run(root),
                 stylesheet);
    assertEquals(found,
                 expected.split("<found",
                                -1).length - 1,
                 expected);
  }

  @Test
  void pathsBeginAtTheirElements() throws Exception {
    assertSameResult(2,
                     2,
                     stylesheet(rule("/a:Invoice/a:Line"),
                                ""));
    assertSameResult(2,
                     3,
                     stylesheet(rule("/a:Invoice/a:Line/a:Name"),
                                ""));
    assertSameResult(2,
                     1,
                     stylesheet(rule("/a:Invoice"),
                                ""));
    assertSameResult(2,
                     0,
                     stylesheet(rule("/a:Invoice/a:Missing/a:Name"),
                                ""));
  }

  @Test
  void predicatesAreStillTested() throws Exception {
    assertSameResult(2,
                     1,
                     stylesheet(rule("/a:Invoice/a:Line/a:Name[@kind='k']"),
                                ""));
    assertSameResult(2,
                     1,
                     stylesheet(rule("/a:Invoice/a:Line[a:Line]/a:Line/a:Name"),
                                ""));
    assertSameResult(2,
                     1,
                     stylesheet(rule("/a:Invoice/a:Line[2]"),
                                ""));
  }

  @Test
  void otherPatternsStillWalkOverTheDocument() throws Exception {
    // only the call without a mode is removed
    assertSameResult(1,
                     4,
                     stylesheet(rule("a:Line"),
                                ""));
    assertSameResult(1,
                     4,
                     stylesheet(rule("//a:Line"),
                                ""));
    assertSameResult(1,
                     3,
                     stylesheet(rule("/a:Invoice/a:Line|/a:Invoice/a:Other"),
                                ""));
    assertSameResult(1,
                     3,
                     stylesheet(rule("/a:Invoice/a:Line") + rule("/a:Invoice/a:Other"),
                                ""));
  }

  @Test
  void aCallWithoutModeIsKeptIfATemplateAnswersIt() throws Exception {
    assertSameResult(1,
                     6,
                     stylesheet(rule("/a:Invoice/a:Line"),
                                "<xsl:template match='a:Line'><found/><xsl:apply-templates/></xsl:template>"));
    assertSameResult(0,
                     5,
                     stylesheet(rule("/a:Invoice/a:Line"),
                                "<xsl:template match='a:Other' mode='#all'><found/><xsl:apply-templates mode='#current'/></xsl:template>" +
                                "<xsl:template match='a:Name[@kind=\"l\"]' mode='#default'><found/></xsl:template>"));
  }

  @Test
  void allPatternsOfZugferd1BeginAtTheirElements() throws Exception {
    Path file;
    try (var files = Files.walk(FacturXRules.zugferd1())) {
      file = files.filter(path -> path.toString()
                                      .endsWith(".xslt"))
                  .findFirst()
                  .orElseThrow();
    }
    var root = parse(Files.readString(file));
    assertEquals(2 * 4140,
                 SchematronContexts.select(root));
    var calls = root.getElementsByTagNameNS("http://www.w3.org/1999/XSL/Transform",
                                            "apply-templates");
    for (int i = 0; calls.item(i) instanceof Element call; i++) {
      assertTrue(!call.getAttribute("select")
                      .equals("/") && call.hasAttributes());
    }
  }
}
