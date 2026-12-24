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

import io.github.nalukit.paniolo.Paniolo;
import io.github.nalukit.paniolo.xml.util.XmlDocuments;
import io.github.nalukit.paniolo.xml.util.XmlElement;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Limits for the structure of an invoice or order, checked before the schema and the rules. The rules
 * compare each VAT breakdown of the document with all lines, allowances, and charges.
 */
final class DocumentLimits {
  /**
   * Up to this number of VAT breakdowns the number of lines is not limited.
   */
  static final int USUAL_VAT_BREAKDOWNS = 10;
  /**
   * Most levels of lines that refer to a parent line.
   */
  static final int MAX_LINE_DEPTH       = 100;

  private static final Set<String> LINES       = Set.of("IncludedSupplyChainTradeLineItem",
                                                        "InvoiceLine",
                                                        "CreditNoteLine",
                                                        "SubInvoiceLine",
                                                        "SubCreditNoteLine");
  private static final Set<String> ADJUSTMENTS = Set.of("AllowanceCharge",
                                                        "SpecifiedTradeAllowanceCharge",
                                                        "SpecifiedLogisticsServiceCharge");
  /**
   * The settlement of the document in CII, Order-X and ZUGFeRD 1.0; that of a line has another name.
   */
  private static final Set<String> SETTLEMENTS = Set.of("ApplicableHeaderTradeSettlement",
                                                        "ApplicableSupplyChainTradeSettlement");

  private final Map<String, List<String>> parents = new HashMap<>();
  private       int                       breakdowns;
  private       int                       compared;

  private DocumentLimits() {
  }

  /**
   * The finding for a document that exceeds a limit, or null.
   *
   * @throws IllegalArgumentException if a system property is not a positive integer
   */
  static ValidationMessage check(Document document) {
    return new DocumentLimits().checked(document.getDocumentElement());
  }

  private ValidationMessage checked(Element root) {
    for (Node node = root; node != null; node = next(node,
                                                     root)) {
      if (node instanceof Element element) {
        count(element,
              root);
      }
    }
    int maxBreakdowns = XmlDocuments.positiveProperty(Paniolo.MAX_VAT_BREAKDOWNS,
                                                      Paniolo.DEFAULT_MAX_VAT_BREAKDOWNS);
    if (breakdowns > maxBreakdowns) {
      return message("PANIOLO-VAT-BREAKDOWNS",
                     "The document has " + breakdowns + " VAT breakdowns, more than " + maxBreakdowns + " (system property " + Paniolo.MAX_VAT_BREAKDOWNS + "); the rules were not applied",
                     root);
    }
    int maxProduct = XmlDocuments.positiveProperty(Paniolo.MAX_VAT_COMPARISONS,
                                                   Paniolo.DEFAULT_MAX_VAT_COMPARISONS);
    if (breakdowns > USUAL_VAT_BREAKDOWNS && (long) breakdowns * compared > maxProduct) {
      return message("PANIOLO-VAT-BREAKDOWNS",
                     "The document has " + breakdowns + " VAT breakdowns for " + compared + " lines, allowances, and charges; the product is more than " + maxProduct + " (system property " + Paniolo.MAX_VAT_COMPARISONS + "); the rules were not applied",
                     root);
    }
    if (nestedTooDeeply()) {
      return message("PANIOLO-LINE-DEPTH",
                     "The lines are nested more than " + MAX_LINE_DEPTH + " levels deep by their parent lines; the rules were not applied",
                     root);
    }
    return null;
  }

  private static ValidationMessage message(String rule,
                                           String text,
                                           Element root) {
    return new ValidationMessage(rule,
                                 Severity.FATAL,
                                 text,
                                 XmlElement.location(root),
                                 ValidationMessage.Stage.XML);
  }

  /**
   * The next node in document order; not recursive, because the nesting comes from the document.
   */
  static Node next(Node node,
                   Node root) {
    if (node.getFirstChild() != null) {
      return node.getFirstChild();
    }
    Node current = node;
    while (current != root && current.getNextSibling() == null) {
      current = current.getParentNode();
    }
    return current == root ?
           null :
           current.getNextSibling();
  }

  private void count(Element element,
                     Element root) {
    String name   = element.getLocalName();
    Node   parent = element.getParentNode();
    if (LINES.contains(name)) {
      compared++;
    } else if (ADJUSTMENTS.contains(name)) {
      if (parent == root || SETTLEMENTS.contains(parent.getLocalName())) {
        compared++;
      }
    } else if ("ApplicableTradeTax".equals(name)) {
      if (SETTLEMENTS.contains(parent.getLocalName())) {
        breakdowns++;
      }
    } else if ("TaxSubtotal".equals(name)) {
      if (parent.getParentNode() == root) {
        breakdowns++;
      }
    } else if ("ParentLineID".equals(name)) {
      String line = lineId(parent);
      if (line != null) {
        parents.computeIfAbsent(line,
                                id -> new ArrayList<>())
               .add(element.getTextContent()
                           .strip());
      }
    }
  }

  private static String lineId(Node line) {
    for (Node child = line.getFirstChild(); child != null; child = child.getNextSibling()) {
      if ("LineID".equals(child.getLocalName())) {
        return child.getTextContent()
                    .strip();
      }
    }
    return null;
  }

  /**
   * Whether a line has more than {@link #MAX_LINE_DEPTH} lines above it, itself included. Lines that
   * are their own parent over others do not count; the rules look at them.
   */
  private boolean nestedTooDeeply() {
    if (parents.size() < MAX_LINE_DEPTH) {
      return false;
    }
    // From the innermost lines outwards: a line follows when all lines below it are done.
    var below = new HashMap<String, Integer>();
    parents.values()
           .forEach(above -> above.forEach(id -> below.merge(id,
                                                             1,
                                                             Integer::sum)));
    var levels = new HashMap<String, Integer>();
    var open   = new ArrayDeque<String>();
    for (String line : parents.keySet()) {
      if (!below.containsKey(line)) {
        open.add(line);
      }
    }
    while (!open.isEmpty()) {
      String line  = open.poll();
      int    level = levels.getOrDefault(line,
                                         1);
      if (level > MAX_LINE_DEPTH) {
        return true;
      }
      for (String above : parents.getOrDefault(line,
                                               List.of())) {
        levels.merge(above,
                     level + 1,
                     Math::max);
        if (below.merge(above,
                        -1,
                        Integer::sum) == 0) {
          open.add(above);
        }
      }
    }
    return false;
  }
}
