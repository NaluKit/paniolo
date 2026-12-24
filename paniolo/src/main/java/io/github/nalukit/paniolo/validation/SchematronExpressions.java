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

import org.w3c.dom.Attr;
import org.w3c.dom.Element;

import java.util.List;
import java.util.regex.Pattern;

/**
 * Replaces expressions of compiled Schematron stylesheets by equivalent ones that Saxon evaluates
 * faster, before the stylesheet is compiled. The packaged rule files stay as they were published, and
 * findings, their order and their locations are unchanged.
 * <ul>
 *   <li>Regular expressions: {@code matches} finds an expression anywhere in the text, so an
 *   expression does not have to describe what surrounds it.</li>
 *   <li>Lines of the profile EXTENDED: a rule that looks for the lines below a line, or for the parent
 *   of a line, takes them from an {@code xsl:key} instead of comparing all lines each time.</li>
 * </ul>
 */
final class SchematronExpressions {
  private static final String XSL       = "http://www.w3.org/1999/XSL/Transform";
  private static final String LINE      = "ram:IncludedSupplyChainTradeLineItem";
  private static final String LINE_ID   = "ram:AssociatedDocumentLineDocument/ram:LineID";
  private static final String PARENT_ID = "ram:AssociatedDocumentLineDocument/ram:ParentLineID";

  /**
   * An expression in the rules and what replaces it.
   *
   * @param published the expression as published
   * @param simpler   the replacement for {@link java.util.regex.Matcher#replaceAll(String)}
   * @param key       the name of the key it uses, or null
   * @param use       the value of the key for a line, or null
   */
  record Replacement(Pattern published, String simpler, String key, String use) {
    private static Replacement of(String published,
                                  String simpler) {
      return new Replacement(Pattern.compile(Pattern.quote(published)),
                             java.util.regex.Matcher.quoteReplacement(simpler),
                             null,
                             null);
    }
  }

  /**
   * BR-DE-27 of XRechnung 2.2.0 to 3.0.2: at least three digits.
   */
  static final Replacement THREE_DIGITS        = Replacement.of("'.*([0-9].*){3,}.*'",
                                                                "'[0-9].*[0-9].*[0-9]'");
  /**
   * BR-DE-18 of XRechnung 2.0.1: only white space after a line break. If so, it is true for the last
   * line break, which no other one follows.
   */
  static final Replacement LAST_LINE_BREAK     = Replacement.of("'\\n\\s*$'",
                                                                "'\\n[ \\t\\r]*$'");
  /**
   * The lines below a line, by the normalized identifier.
   */
  static final Replacement CHILDREN            = new Replacement(Pattern.compile("//" + LINE + "\\[\\s*normalize-space\\(" + PARENT_ID + "\\)\\s*=\\s*(\\$lineID|normalize-space\\(\\$item/" + LINE_ID + "\\))\\s+and\\s"),
                                                                 "key('paniolo-children', $1)[",
                                                                 "paniolo-children",
                                                                 "normalize-space(" + PARENT_ID + ")");
  /**
   * The lines below a line, by the identifier as it is written.
   */
  static final Replacement CHILDREN_AS_WRITTEN = new Replacement(Pattern.compile("//?rsm:CrossIndustryInvoice/rsm:SupplyChainTradeTransaction/" + LINE + "\\[\\s*" + PARENT_ID + "\\s*=\\s*\\$lineID\\s+and\\s"),
                                                                 "key('paniolo-children-as-written', \\$lineID)[",
                                                                 "paniolo-children-as-written",
                                                                 PARENT_ID);
  /**
   * Whether the parent of a line exists.
   */
  static final Replacement PARENT              = new Replacement(Pattern.compile("some\\s+\\$p\\s+in\\s+//" + LINE + "/" + LINE_ID + "\\s+satisfies\\s+normalize-space\\(\\$p\\)\\s*=\\s*normalize-space\\(" + PARENT_ID + "\\)"),
                                                                 "exists(key('paniolo-lines', normalize-space(" + PARENT_ID + ")))",
                                                                 "paniolo-lines",
                                                                 LINE_ID + "/normalize-space(.)");

  private static final List<Replacement> ALL = List.of(THREE_DIGITS,
                                                       LAST_LINE_BREAK,
                                                       CHILDREN,
                                                       CHILDREN_AS_WRITTEN,
                                                       PARENT);

  private SchematronExpressions() {
  }

  /**
   * Makes all replacements.
   *
   * @param stylesheet the root element of the stylesheet
   */
  static void simplify(Element stylesheet) {
    for (var replacement : ALL) {
      replace(stylesheet,
              replacement);
    }
  }

  /**
   * Makes one replacement in the attributes of the instructions and declares its key if it is used.
   *
   * @return the number of changed attributes
   */
  static int replace(Element stylesheet,
                     Replacement replacement) {
    int changed      = 0;
    var instructions = stylesheet.getElementsByTagNameNS(XSL,
                                                         "*");
    for (int i = 0; instructions.item(i) instanceof Element instruction; i++) {
      var attributes = instruction.getAttributes();
      for (int j = 0; j < attributes.getLength(); j++) {
        var attribute = (Attr) attributes.item(j);
        var matcher   = replacement.published()
                                   .matcher(attribute.getValue());
        if (matcher.find()) {
          attribute.setValue(matcher.replaceAll(replacement.simpler()));
          changed++;
        }
      }
    }
    if (changed > 0 && replacement.key() != null) {
      var key = stylesheet.getOwnerDocument()
                          .createElementNS(XSL,
                                           "xsl:key");
      key.setAttribute("name",
                       replacement.key());
      key.setAttribute("match",
                       LINE);
      key.setAttribute("use",
                       replacement.use());
      stylesheet.appendChild(key);
    }
    return changed;
  }
}
