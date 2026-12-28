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

import org.w3c.dom.Element;

import java.util.regex.Pattern;

/**
 * Corrects expressions of compiled Schematron stylesheets whose result depends on how a document is
 * written instead of what it contains, before the stylesheet is compiled. Unlike
 * {@link SchematronExpressions}, this changes findings. The packaged rule files stay as they were
 * published. Remove a correction when no packaged release needs it any longer.
 */
final class SchematronCorrections {
  /**
   * PEPPOL-EN16931-R008 of XRechnung 3.0.2 (KoSIT release 2026-08-31): the exemption of the empty, but
   * mandatory delivery group compares the name with the prefix {@code ram}. A document with another
   * prefix or a default namespace for the same namespace is rejected. The replacement compares the
   * namespace, to which the stylesheet binds {@code ram}, and the local name.
   */
  static final SchematronExpressions.Replacement EMPTY_DELIVERY = new SchematronExpressions.Replacement(Pattern.compile("(?<![\\w.:/-])name\\(\\)\\s*=\\s*'ram:ApplicableHeaderTradeDelivery'"),
                                                                                                        "self::ram:ApplicableHeaderTradeDelivery",
                                                                                                        null,
                                                                                                        null);

  /**
   * UBL-SR-43 of XRechnung 1.2.2 and 2.0.1: a credit note may state its project as document of type 50,
   * but only if the document element is written without prefix. The replacement is the expression of the
   * same rule since XRechnung 2.1.1; the schema has checked the namespace.
   */
  static final SchematronExpressions.Replacement CREDIT_NOTE = new SchematronExpressions.Replacement(Pattern.compile("(?<![\\w.:/-])name\\(/\\*\\)\\s*=\\s*'CreditNote'"),
                                                                                                     "local-name(/*) = 'CreditNote'",
                                                                                                     null,
                                                                                                     null);

  private SchematronCorrections() {
  }

  /**
   * Makes all corrections.
   *
   * @param stylesheet the root element of the stylesheet
   * @return the number of changed attributes
   */
  static int correct(Element stylesheet) {
    int changed = SchematronExpressions.replace(stylesheet,
                                                CREDIT_NOTE);
    // The published expression is a text, so a stylesheet can have it without binding the prefix.
    if (stylesheet.lookupNamespaceURI("ram") != null) {
      changed += SchematronExpressions.replace(stylesheet,
                                               EMPTY_DELIVERY);
    }
    return changed;
  }
}
