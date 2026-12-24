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
import org.w3c.dom.Node;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Lets the patterns of compiled Schematron stylesheets begin at the elements they are for, before the
 * stylesheet is compiled.
 * <p>
 * The compiled rule files walk over the complete document for every pattern. The rules of ZUGFeRD 1.0
 * have more than 4,000 patterns with one rule each, whose context is a path from the document element
 * such as {@code /rsm:CrossIndustryDocument/rsm:HeaderExchangedDocument/ram:ID[@schemeID]}. All
 * elements of that context are, or are inside of, the elements of the path without predicates, so the
 * walk begins there. The paths are global variables, each of which continues the one of its parent.
 * <p>
 * The compiler also writes a call without a mode into every pattern. It walks over the document once
 * more and does nothing, as long as the only templates without a mode are the one for the document and
 * an empty one for texts; in this case it is removed.
 * <p>
 * Patterns with several rules, other contexts, or other templates than those of the usual compiler
 * are left as they are, as are stylesheets of several files. Findings, their order and their locations
 * are unchanged.
 */
final class SchematronContexts {
  private static final String  XSL         = "http://www.w3.org/1999/XSL/Transform";
  private static final String  CHILDREN    = "*|comment()|processing-instruction()";
  private static final String  NAME        = "[A-Za-z_][\\w.-]*:[A-Za-z_][\\w.-]*";
  /** A path from the document element, up to the first predicate or the end. */
  private static final Pattern PATH        = Pattern.compile("((?:/" + NAME + ")+)(?:\\[.*)?",
                                                             Pattern.DOTALL);

  /** Several modes, or one of the special names such as {@code #all}. */
  private static final Pattern OTHER_MODES = Pattern.compile("[#\\s]");

  private SchematronContexts() {
  }

  /**
   * Changes the calls of all patterns for which this is possible.
   *
   * @param stylesheet the root element of the stylesheet
   * @return the number of changed and removed calls
   */
  static int select(Element stylesheet) {
    var templates = new LinkedHashMap<String, List<Element>>();
    for (Node node = stylesheet.getFirstChild(); node != null; node = node.getNextSibling()) {
      if (!(node instanceof Element template)) {
        continue;
      }
      if (is(template,
             "import") || is(template,
                             "include") || template.hasAttribute("default-mode")) {
        return 0;
      }
      if (is(template,
             "template") && template.hasAttribute("match")) {
        if (OTHER_MODES.matcher(template.getAttribute("mode"))
                       .find()) {
          return 0;
        }
        templates.computeIfAbsent(template.getAttribute("mode"),
                                  mode -> new ArrayList<>())
                 .add(template);
      }
    }
    // The list is live and walks over the tree again after every change, so it is read first.
    var all   = stylesheet.getElementsByTagNameNS(XSL,
                                                  "apply-templates");
    var calls = new ArrayList<Element>();
    var walks = new ArrayList<Element>();
    for (int i = 0; all.item(i) instanceof Element call; i++) {
      if (call.getAttribute("select")
              .equals("/")) {
        calls.add(call);
      } else if (!call.hasAttributes() && !call.hasChildNodes()) {
        walks.add(call);
      }
    }
    int changed = 0;
    if (!stylesheet.hasAttribute("default-mode") && doNothing(templates.getOrDefault("",
                                                                                     List.of()))) {
      for (var walk : walks) {
        walk.getParentNode()
            .removeChild(walk);
      }
      changed = walks.size();
    }
    var variables = new LinkedHashMap<String, String>();
    for (var call : calls) {
      String path = path(call.getAttribute("mode"),
                         templates.getOrDefault(call.getAttribute("mode"),
                                                List.of()));
      if (path != null) {
        call.setAttribute("select",
                          "$" + variable(path,
                                         variables));
        changed++;
      }
    }
    declare(stylesheet,
            variables);
    return changed;
  }

  /**
   * Whether a walk that begins below the document finds no template with content: there is an empty one
   * for texts, which would otherwise be copied, and else only the one for the document.
   */
  private static boolean doNothing(List<Element> templates) {
    boolean texts = false;
    for (var template : templates) {
      String match = template.getAttribute("match")
                             .strip();
      if (match.equals("text()") && !template.hasChildNodes()) {
        texts = true;
      } else if (!match.equals("/")) {
        return false;
      }
    }
    return texts;
  }

  /**
   * The path of the elements that contain the context of a pattern, or null if the pattern has not
   * exactly one rule with such a path and the two templates that walk over the rest.
   */
  private static String path(String mode,
                             List<Element> templates) {
    if (templates.size() != 3) {
      return null;
    }
    String  path  = null;
    boolean texts = false;
    boolean rest  = false;
    for (var template : templates) {
      String match = template.getAttribute("match")
                             .strip();
      if (match.equals("text()")) {
        texts = !template.hasChildNodes();
      } else if (match.equals("@*|node()")) {
        rest = onlyWalks(template,
                         mode);
      } else if (match.indexOf('|') < 0) {
        var matcher = PATH.matcher(match);
        path = matcher.matches() ?
               matcher.group(1) :
               null;
      }
    }
    return texts && rest ?
           path :
           null;
  }

  private static boolean onlyWalks(Element template,
                                   String mode) {
    boolean walks = false;
    for (Node node = template.getFirstChild(); node != null; node = node.getNextSibling()) {
      if (node instanceof Element call) {
        if (walks ||
            !is(call,
                "apply-templates") ||
            !call.getAttribute("mode")
                 .equals(mode) ||
            !call.getAttribute("select")
                 .equals(CHILDREN) ||
            call.hasChildNodes()) {
          return false;
        }
        walks = true;
      } else if (node.getNodeType() == Node.TEXT_NODE && !node.getNodeValue()
                                                             .isBlank()) {
        return false;
      }
    }
    return walks;
  }

  /**
   * The name of the variable for a path; the variables of its parents come before it.
   */
  private static String variable(String path,
                                 Map<String, String> variables) {
    String known = variables.get(path);
    if (known != null) {
      return known;
    }
    int step = path.lastIndexOf('/');
    if (step > 0) {
      variable(path.substring(0,
                              step),
               variables);
    }
    String name = "paniolo-context-" + (variables.size() + 1);
    variables.put(path,
                  name);
    return name;
  }

  private static void declare(Element stylesheet,
                              Map<String, String> variables) {
    variables.forEach((path, name) -> {
      int step     = path.lastIndexOf('/');
      var variable = stylesheet.getOwnerDocument()
                               .createElementNS(XSL,
                                                "xsl:variable");
      variable.setAttribute("name",
                            name);
      variable.setAttribute("select",
                            step == 0 ?
                            path :
                            "$" + variables.get(path.substring(0,
                                                               step)) + path.substring(step));
      stylesheet.appendChild(variable);
    });
  }

  private static boolean is(Element element,
                            String name) {
    return XSL.equals(element.getNamespaceURI()) && element.getLocalName()
                                                           .equals(name);
  }
}
