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
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Moves document-wide path expressions of compiled Schematron stylesheets out of the rules into
 * global variables, before the stylesheet is compiled.
 * <p>
 * The official rule files state paths such as
 * {@code //rsm:SupplyChainTradeTransaction/ram:ApplicableHeaderTradeSettlement/ram:ApplicableTradeTax}
 * in the rule of every invoice line. Saxon evaluates such a path again for every line, and in the
 * CII syntax the header elements follow all lines: each evaluation walks over all lines, so the
 * time grows with the square of the number of lines (a 133 MB CII invoice with 63,404 lines needed
 * about 4 minutes for the two XSLT files). A path that starts at the document root does not depend
 * on the context of the rule, so it has the same value in every evaluation; a global variable
 * evaluates it once.
 * <p>
 * Two rewrites are made, and nothing else is changed:
 * <ul>
 *   <li>In the {@code test} and {@code select} attributes of XSLT instructions, the longest prefix
 *   of a root-relative path that consists only of prefixed element names is replaced by a
 *   variable. A step with a predicate ends the prefix, so positions in predicates keep their
 *   meaning.</li>
 *   <li>In the {@code match} pattern of a template, the predicate of a step on the document
 *   element or the transaction element, if it is a plain path of element names (for example
 *   {@code rsm:SupplyChainTradeTransaction[ram:ApplicableHeaderTradeSettlement/ram:BillingSpecifiedPeriod/ram:StartDateTime]}),
 *   is evaluated once for the document and tested by identity.</li>
 * </ul>
 * Findings, their order and their locations are unchanged; only the evaluation is shared.
 */
final class SchematronHoisting {
  private static final String XSL = "http://www.w3.org/1999/XSL/Transform";

  /** Attributes of XSLT instructions that hold an XPath expression and are rewritten. */
  private static final Set<String> EXPRESSIONS = Set.of("test",
                                                        "select");
  /** Words after which a {@code /} begins a new path instead of continuing one. */
  private static final Set<String> OPERATOR_WORDS = Set.of("and",
                                                           "or",
                                                           "then",
                                                           "else",
                                                           "in",
                                                           "return",
                                                           "satisfies",
                                                           "union",
                                                           "intersect",
                                                           "except",
                                                           "eq",
                                                           "ne",
                                                           "lt",
                                                           "le",
                                                           "gt",
                                                           "ge",
                                                           "is",
                                                           "to",
                                                           "div",
                                                           "idiv",
                                                           "mod");
  /** Instructions whose content is evaluated with another context node than their own. */
  private static final Set<String> SHIFTING = Set.of("for-each",
                                                     "for-each-group",
                                                     "analyze-string",
                                                     "copy",
                                                     "merge",
                                                     "merge-source",
                                                     "fork",
                                                     "source-document",
                                                     "on-completion");
  /** Names that stand for a step or a function of the context node when they begin a path. */
  private static final Set<String> KIND_TESTS = Set.of("text",
                                                       "node",
                                                       "comment",
                                                       "element",
                                                       "attribute",
                                                       "processing-instruction",
                                                       "document-node",
                                                       "schema-element",
                                                       "schema-attribute",
                                                       "namespace-node");
  /** Functions that read the context, with any number of arguments. */
  private static final Set<String> CONTEXT_FUNCTIONS = Set.of("current",
                                                              "current-group",
                                                              "current-grouping-key",
                                                              "key",
                                                              "id",
                                                              "idref",
                                                              "position",
                                                              "last");
  /** Functions that read the context when they have no argument. */
  private static final Set<String> CONTEXT_WITHOUT_ARGUMENT = Set.of("string",
                                                                     "normalize-space",
                                                                     "number",
                                                                     "string-length",
                                                                     "name",
                                                                     "local-name",
                                                                     "namespace-uri",
                                                                     "base-uri",
                                                                     "document-uri",
                                                                     "root",
                                                                     "lang",
                                                                     "data",
                                                                     "nilled",
                                                                     "generate-id",
                                                                     "path",
                                                                     "node-name",
                                                                     "has-children");
  /** The words of XPath that are no names. */
  private static final Set<String> KEYWORDS = Set.of("for",
                                                     "in",
                                                     "some",
                                                     "every",
                                                     "satisfies",
                                                     "return",
                                                     "if",
                                                     "then",
                                                     "else",
                                                     "and",
                                                     "or",
                                                     "div",
                                                     "mod",
                                                     "idiv",
                                                     "eq",
                                                     "ne",
                                                     "lt",
                                                     "le",
                                                     "gt",
                                                     "ge",
                                                     "is",
                                                     "to",
                                                     "union",
                                                     "intersect",
                                                     "except",
                                                     "instance",
                                                     "of",
                                                     "cast",
                                                     "castable",
                                                     "treat",
                                                     "as",
                                                     "let");
  private static final Pattern LOOP = Pattern.compile("\\b(?:for|some|every)\\s+\\$");
  private static final Pattern BOUND = Pattern.compile("\\$([\\w.:-]+)\\s+in\\b|\\blet\\s+\\$([\\w.:-]+)\\s*:=");
  private static final Pattern VARIABLE = Pattern.compile("\\$([\\w.:-]+)");
  /** Elements that exist once in a document; a pattern predicate on them is evaluated once. */
  private static final Set<String> SINGLETONS = Set.of("SupplyChainTradeTransaction",
                                                       "CrossIndustryInvoice",
                                                       "Invoice",
                                                       "CreditNote");
  private static final String NAME = "[A-Za-z_][\\w.-]*";
  private static final String QNAME = NAME + ":" + NAME;
  private static final Pattern QNAME_AT = Pattern.compile(QNAME);
  private static final Pattern PLAIN_PATH = Pattern.compile(QNAME + "(?:/" + QNAME + ")*");
  private static final Pattern SINGLETON_PREDICATE = Pattern.compile("(?<![\\w:.@$-])(" + NAME + ":(?:" + String.join("|",
                                                                                                                         SINGLETONS) + "))\\[\\s*(" + PLAIN_PATH.pattern() + ")\\s*]");
  private static final Pattern ALTERNATIVE = Pattern.compile("\\s*(" + QNAME + ")\\s*(\\[.*])?\\s*((?:/" + QNAME + ")+)\\s*",
                                                           Pattern.DOTALL);
  private static final String PREFIX = "paniolo_shared_";

  private final Element stylesheet;
  private final Map<String, String> variables = new LinkedHashMap<>();
  /** The way up from the context of the template being visited to its singleton element. */
  private Ascent ascent;

  /**
   * @param steps the number of steps from the singleton element down to the context node
   * @param root  an expression for the singleton element
   */
  private record Ascent(int steps,
                        String root) {
  }

  private SchematronHoisting(Element stylesheet) {
    this.stylesheet = stylesheet;
  }

  /**
   * Rewrites the stylesheet in place. A stylesheet that has nothing to move is left as it is.
   *
   * @param stylesheet the {@code xsl:stylesheet} element of a Schematron stylesheet
   * @return the number of shared expressions that were introduced
   */
  static int hoist(Element stylesheet) {
    if (!XSL.equals(stylesheet.getNamespaceURI()) ||
        stylesheet.getTextContent()
                  .contains(PREFIX)) {
      return 0;
    }
    var hoisting = new SchematronHoisting(stylesheet);
    hoisting.visit(stylesheet);
    hoisting.declare();
    return hoisting.variables.size();
  }

  private void visit(Element element) {
    boolean topLevel = element.getParentNode() == stylesheet;
    if (XSL.equals(element.getNamespaceURI()) && !topLevel) {
      for (var name : EXPRESSIONS) {
        if (element.hasAttributeNS(null,
                                   name)) {
          String value = element.getAttributeNS(null,
                                                name);
          String result = shareWhole(element,
                                     rewrite(element,
                                             value));
          if (!result.equals(value)) {
            element.setAttributeNS(null,
                                   name,
                                   result);
          }
        }
      }
    }
    if (XSL.equals(element.getNamespaceURI()) &&
        topLevel &&
        "template".equals(element.getLocalName()) &&
        element.hasAttributeNS(null,
                               "match")) {
      String value  = element.getAttributeNS(null,
                                             "match");
      String result = rewritePattern(element,
                                     value);
      if (!result.equals(value)) {
        element.setAttributeNS(null,
                               "match",
                               result);
      }
    }
    var outer = ascent;
    if (XSL.equals(element.getNamespaceURI()) && SHIFTING.contains(element.getLocalName())) {
      // The attributes of the instruction itself are done; its content has another context node.
      ascent = null;
    }
    if (topLevel &&
        XSL.equals(element.getNamespaceURI()) &&
        "template".equals(element.getLocalName())) {
      ascent = ascent(element);
    }
    // The children are taken first: the rewrite never adds or removes children, but this keeps
    // the walk independent of the live node list.
    var children = new ArrayList<Element>();
    for (Node child = element.getFirstChild(); child != null; child = child.getNextSibling()) {
      if (child instanceof Element childElement) {
        children.add(childElement);
      }
    }
    for (var child : children) {
      visit(child);
    }
    ascent = outer;
  }

  /**
   * Replaces, in an XPath expression, the prefix of each path that starts at the document root.
   */
  private String rewrite(Element owner,
                         String expression) {
    var out = new StringBuilder(expression.length());
    int i   = 0;
    int n   = expression.length();
    // The context node is the one of the template only outside of predicates and of the steps of a
    // path ("a/(../b)"); there the steps up lead somewhere else than the pattern says.
    int                   brackets = 0;
    java.util.ArrayDeque<Boolean> parentheses = new java.util.ArrayDeque<>();
    int                   shifted  = 0;
    while (i < n) {
      char c = expression.charAt(i);
      if (c == '\'' || c == '"') {
        int end = expression.indexOf(c,
                                     i + 1);
        // A doubled quote is an escaped quote and ends one literal and starts the next.
        if (end < 0) {
          out.append(expression,
                     i,
                     n);
          return out.toString();
        }
        out.append(expression,
                   i,
                   end + 1);
        i = end + 1;
      } else if (c == '(' && i + 1 < n && expression.charAt(i + 1) == ':') {
        int end = expression.indexOf(":)",
                                     i + 2);
        if (end < 0) {
          // Comments are not used by the rule files; an unclosed one is left untouched.
          out.append(expression,
                     i,
                     n);
          return out.toString();
        }
        out.append(expression,
                   i,
                   end + 2);
        i = end + 2;
      } else if (c == '.' && ascent != null && brackets == 0 && shifted == 0 && startsPath(expression,
                                                                                            i) && ascends(expression,
                                                                                                          i)) {
        int end = ascentEnd(expression,
                            i);
        String name = end < 0 ? null : ascentVariable(owner,
                                                      expression.substring(i + 3 * ascent.steps(),
                                                                           end));
        if (name == null) {
          out.append(c);
          i++;
        } else {
          out.append('$')
             .append(name);
          i = end;
        }
      } else if (c == '/' && startsPath(expression,
                                         i)) {
        int end = prefixEnd(expression,
                            i);
        String path = end < 0 ? null : expression.substring(i,
                                                            end);
        String name = path == null ? null : variable(owner,
                                                     path);
        if (name == null) {
          out.append(c);
          i++;
        } else {
          out.append('$')
             .append(name);
          i = end;
        }
      } else {
        if (c == '[') {
          brackets++;
        } else if (c == ']') {
          brackets--;
        } else if (c == '(') {
          int j = i - 1;
          while (j >= 0 && Character.isWhitespace(expression.charAt(j))) {
            j--;
          }
          boolean step = j >= 0 && expression.charAt(j) == '/';
          parentheses.push(step);
          shifted += step ? 1 : 0;
        } else if (c == ')' && !parentheses.isEmpty()) {
          shifted -= parentheses.pop() ? 1 : 0;
        }
        out.append(c);
        i++;
      }
    }
    return out.toString();
  }

  /**
   * Whether the {@code /} at the position begins a path, as opposed to continuing one.
   */
  private static boolean startsPath(String expression,
                                    int position) {
    if (position > 0 && expression.charAt(position - 1) == '/') {
      return false;
    }
    int j = position - 1;
    while (j >= 0 && Character.isWhitespace(expression.charAt(j))) {
      j--;
    }
    if (j < 0) {
      return true;
    }
    char c = expression.charAt(j);
    if ("(,[|=<>!+{".indexOf(c) >= 0) {
      return true;
    }
    if (!Character.isLetter(c)) {
      return false;
    }
    // Directly after a name the slash is a step separator.
    if (j == position - 1) {
      return false;
    }
    int start = j;
    while (start > 0 &&
           (Character.isLetterOrDigit(expression.charAt(start - 1)) ||
            "-_.:".indexOf(expression.charAt(start - 1)) >= 0)) {
      start--;
    }
    return OPERATOR_WORDS.contains(expression.substring(start,
                                                        j + 1));
  }

  /**
   * The end of the prefix of the path at the position that is made of prefixed element names
   * only, or -1 if there is nothing worth sharing: a single step below the root is cheap.
   */
  private static int prefixEnd(String expression,
                               int start) {
    int     k           = start;
    int     end         = -1;
    int     steps       = 0;
    boolean descendants = false;
    int     n           = expression.length();
    while (k < n && expression.charAt(k) == '/') {
      boolean deep = k + 1 < n && expression.charAt(k + 1) == '/';
      int     name = k + (deep ? 2 : 1);
      var     m    = QNAME_AT.matcher(expression);
      m.region(name,
               n);
      if (!m.lookingAt()) {
        break;
      }
      int after = m.end();
      int look  = after;
      while (look < n && Character.isWhitespace(expression.charAt(look))) {
        look++;
      }
      // A predicate, a function or kind test and an axis end the prefix before this step.
      if (look < n && (expression.charAt(look) == '[' ||
                       expression.charAt(look) == '(' ||
                       expression.startsWith("::",
                                             look))) {
        break;
      }
      steps++;
      descendants |= deep;
      end = after;
      k   = after;
    }
    return steps >= 2 || (steps == 1 && descendants) ? end : -1;
  }

  /**
   * The name of the variable for the path, declared on the first use. The path is not moved if a
   * prefix means something else at the place of use than at the stylesheet element.
   */
  private String variable(Element owner,
                          String path) {
    var names = QNAME_AT.matcher(path);
    while (names.find()) {
      String prefix = names.group()
                           .substring(0,
                                      names.group()
                                           .indexOf(':'));
      String atRoot = stylesheet.lookupNamespaceURI(prefix);
      if (atRoot == null || !atRoot.equals(owner.lookupNamespaceURI(prefix))) {
        return null;
      }
    }
    // One space between the tokens: a loop expression needs them, a path does not mind.
    String key = path.replaceAll("\\s+",
                                 " ")
                     .strip();
    return variables.computeIfAbsent(key,
                                     ignored -> PREFIX + (variables.size() + 1));
  }

  /**
   * Rewrites the predicates of the singleton steps of a match pattern.
   */
  private String rewritePattern(Element template,
                                String pattern) {
    var matcher = SINGLETON_PREDICATE.matcher(pattern);
    var out     = new StringBuilder();
    int last    = 0;
    while (matcher.find()) {
      String step = matcher.group(1);
      String name = patternVariable(template,
                                    step,
                                    matcher.group(2));
      if (name == null) {
        continue;
      }
      out.append(pattern,
                 last,
                 matcher.start())
         .append(step)
         .append("[. intersect $")
         .append(name)
         .append(']');
      last = matcher.end();
    }
    return last == 0 ? pattern : out.append(pattern,
                                            last,
                                            pattern.length())
                                    .toString();
  }

  private String patternVariable(Element template,
                                 String step,
                                 String predicate) {
    String prefix = step.substring(0,
                                   step.indexOf(':'));
    String atRoot = stylesheet.lookupNamespaceURI(prefix);
    if (atRoot == null || !atRoot.equals(template.lookupNamespaceURI(prefix))) {
      return null;
    }
    var names = QNAME_AT.matcher(predicate);
    while (names.find()) {
      String used = names.group()
                         .substring(0,
                                    names.group()
                                         .indexOf(':'));
      String uri = stylesheet.lookupNamespaceURI(used);
      if (uri == null || !uri.equals(template.lookupNamespaceURI(used))) {
        return null;
      }
    }
    String key = "//" + step + "[" + predicate.replaceAll("\\s+",
                                                          "") + "]";
    return variables.computeIfAbsent(key,
                                     ignored -> PREFIX + (variables.size() + 1));
  }


  /**
   * Moves a whole expression into a variable if it loops over document-wide paths and does not
   * depend on the context node, the position, or a variable of the rule. Every rule of a Schematron
   * stylesheet evaluates its tests for every context node of the rule, and the loop would run
   * again each time, over all lines for every line.
   */
  private String shareWhole(Element owner,
                            String expression) {
    if (!(expression.contains("//") || expression.contains("$" + PREFIX)) ||
        !LOOP.matcher(expression)
             .find() ||
        !independent(expression)) {
      return expression;
    }
    var bound = new java.util.HashSet<String>();
    var found = BOUND.matcher(expression);
    while (found.find()) {
      bound.add(found.group(1) != null ?
                found.group(1) :
                found.group(2));
    }
    var used = VARIABLE.matcher(expression);
    while (used.find()) {
      if (!bound.contains(used.group(1)) && !used.group(1)
                                                 .startsWith(PREFIX)) {
        return expression;
      }
    }
    String name = variable(owner,
                           expression.strip());
    return name == null ?
           expression :
           "$" + name;
  }

  /**
   * Whether the expression has the same value for every context node: every path in it starts at
   * the document or at a variable, and no function reads the context. Whatever is inside a
   * predicate has the node of its step as context and is not looked at.
   */
  static boolean independent(String e) {
    int     n       = e.length();
    int     i       = 0;
    boolean operand = false;
    while (i < n) {
      char c = e.charAt(i);
      if (Character.isWhitespace(c)) {
        i++;
      } else if (c == '\'' || c == '"') {
        int end = e.indexOf(c,
                            i + 1);
        if (end < 0) {
          return false;
        }
        i       = end + 1;
        operand = true;
      } else if (c == '(' && i + 1 < n && e.charAt(i + 1) == ':') {
        int end = e.indexOf(":)",
                            i + 2);
        if (end < 0) {
          return false;
        }
        i = end + 2;
      } else if (Character.isDigit(c) || (c == '.' && i + 1 < n && Character.isDigit(e.charAt(i + 1)))) {
        while (i < n && (Character.isLetterOrDigit(e.charAt(i)) || e.charAt(i) == '.')) {
          i++;
        }
        operand = true;
      } else if (c == '$') {
        i++;
        while (i < n && (Character.isLetterOrDigit(e.charAt(i)) || "_.:-".indexOf(e.charAt(i)) >= 0)) {
          i++;
        }
        operand = true;
      } else if (c == '[') {
        i = closing(e,
                    i);
        if (i < 0) {
          return false;
        }
        operand = true;
      } else if (c == '/') {
        i++;
        if (i < n && e.charAt(i) == '/') {
          i++;
        }
        while (i < n && Character.isWhitespace(e.charAt(i))) {
          i++;
        }
        i       = step(e,
                       i);
        operand = i >= 0;
        if (i < 0) {
          return false;
        }
      } else if (c == ')') {
        i++;
        operand = true;
      } else if (Character.isLetter(c) || c == '_') {
        int start = i;
        while (i < n && (Character.isLetterOrDigit(e.charAt(i)) || "_.:-".indexOf(e.charAt(i)) >= 0)) {
          i++;
        }
        String word = e.substring(start,
                                  i);
        int    look = i;
        while (look < n && Character.isWhitespace(e.charAt(look))) {
          look++;
        }
        if (look < n && e.charAt(look) == '(') {
          int    colon = word.indexOf(':');
          String local = colon < 0 ? word : word.substring(colon + 1);
          int    after = look + 1;
          while (after < n && Character.isWhitespace(e.charAt(after))) {
            after++;
          }
          boolean none = after < n && e.charAt(after) == ')';
          if (KIND_TESTS.contains(word) ||
              (colon < 0 && CONTEXT_FUNCTIONS.contains(local)) ||
              (colon < 0 && none && CONTEXT_WITHOUT_ARGUMENT.contains(local))) {
            return false;
          }
          operand = false;
        } else if (e.startsWith("::",
                                look) || !KEYWORDS.contains(word)) {
          return false;
        } else {
          operand = false;
        }
      } else if (c == '*') {
        if (!operand) {
          return false;
        }
        i++;
        operand = false;
      } else if (c == '.' || c == '@') {
        return false;
      } else {
        i++;
        operand = false;
      }
    }
    return true;
  }

  /** The position behind the step that starts at the position; -1 for a step this does not know. */
  private static int step(String e,
                          int position) {
    int n = e.length();
    int i = position;
    if (i < n && e.charAt(i) == '@') {
      i++;
    }
    if (i < n && e.charAt(i) == '*') {
      return i + 1;
    }
    if (i < n && e.charAt(i) == '.') {
      return -1;
    }
    int start = i;
    while (i < n && (Character.isLetterOrDigit(e.charAt(i)) || "_.:-".indexOf(e.charAt(i)) >= 0)) {
      i++;
    }
    if (i == start) {
      return -1;
    }
    int look = i;
    while (look < n && Character.isWhitespace(e.charAt(look))) {
      look++;
    }
    if (look < n && e.charAt(look) == '(') {
      // A kind test such as text() or element(ram:X) ends at its closing parenthesis.
      int depth = 0;
      for (int k = look; k < n; k++) {
        if (e.charAt(k) == '(') {
          depth++;
        } else if (e.charAt(k) == ')' && --depth == 0) {
          return k + 1;
        }
      }
      return -1;
    }
    return e.startsWith("::",
                        look) ? -1 : i;
  }

  /** The position behind the bracket that closes the one at the position, or -1. */
  private static int closing(String e,
                             int position) {
    int  depth = 0;
    char quote = 0;
    for (int k = position; k < e.length(); k++) {
      char c = e.charAt(k);
      if (quote != 0) {
        quote = c == quote ? 0 : quote;
      } else if (c == '\'' || c == '"') {
        quote = c;
      } else if (c == '[') {
        depth++;
      } else if (c == ']' && --depth == 0) {
        return k + 1;
      }
    }
    return -1;
  }

  /**
   * The way up from the context node to the singleton element for a template whose pattern is
   * only plain child steps below a singleton element, in every alternative and with the same
   * number of steps; null for any other pattern.
   */
  private Ascent ascent(Element template) {
    if (!template.hasAttributeNS(null,
                                 "match")) {
      return null;
    }
    int          steps = -1;
    var          roots = new java.util.TreeSet<String>();
    for (var alternative : alternatives(template.getAttributeNS(null,
                                                                "match"))) {
      var m = ALTERNATIVE.matcher(alternative);
      if (!m.matches()) {
        return null;
      }
      String root  = m.group(1);
      int    depth = m.group(3)
                      .split("/").length - 1;
      String local = root.substring(root.indexOf(':') + 1);
      String prefix = root.substring(0,
                                     root.indexOf(':'));
      String uri    = stylesheet.lookupNamespaceURI(prefix);
      if (!SINGLETONS.contains(local) ||
          uri == null ||
          !uri.equals(template.lookupNamespaceURI(prefix)) ||
          (steps >= 0 && steps != depth)) {
        return null;
      }
      var names = QNAME_AT.matcher(m.group(3));
      while (names.find()) {
        String used = names.group()
                           .substring(0,
                                      names.group()
                                           .indexOf(':'));
        String usedUri = stylesheet.lookupNamespaceURI(used);
        if (usedUri == null || !usedUri.equals(template.lookupNamespaceURI(used))) {
          return null;
        }
      }
      steps = depth;
      roots.add("//" + root);
    }
    if (steps < 1) {
      return null;
    }
    return new Ascent(steps,
                      roots.size() == 1 ?
                      roots.first() :
                      "(" + String.join("|",
                                        roots) + ")");
  }

  /** The alternatives of a pattern, split at the {@code |} outside predicates and literals. */
  private static List<String> alternatives(String pattern) {
    var result = new ArrayList<String>();
    int depth  = 0;
    int start  = 0;
    char quote = 0;
    for (int i = 0; i < pattern.length(); i++) {
      char c = pattern.charAt(i);
      if (quote != 0) {
        quote = c == quote ? 0 : quote;
      } else if (c == '\'' || c == '"') {
        quote = c;
      } else if (c == '[' || c == '(') {
        depth++;
      } else if (c == ']' || c == ')') {
        depth--;
      } else if (c == '|' && depth == 0) {
        result.add(pattern.substring(start,
                                     i));
        start = i + 1;
      }
    }
    result.add(pattern.substring(start));
    return result;
  }

  /** Whether the expression at the position begins with exactly the steps up of the template. */
  private boolean ascends(String expression,
                          int position) {
    int n = ascent.steps();
    for (int k = 0; k < n; k++) {
      if (!expression.startsWith("../",
                                 position + 3 * k)) {
        return false;
      }
    }
    return !expression.startsWith("..",
                                  position + 3 * n);
  }

  /**
   * The end of the plain path of element names behind the steps up, or -1 if there is none.
   */
  private int ascentEnd(String expression,
                        int position) {
    int k   = position + 3 * ascent.steps();
    int end = -1;
    int n   = expression.length();
    while (k <= n) {
      var m = QNAME_AT.matcher(expression);
      m.region(k,
               n);
      if (!m.lookingAt()) {
        break;
      }
      int look = m.end();
      while (look < n && Character.isWhitespace(expression.charAt(look))) {
        look++;
      }
      if (look < n && (expression.charAt(look) == '[' ||
                       expression.charAt(look) == '(' ||
                       expression.startsWith("::",
                                             look))) {
        break;
      }
      end = m.end();
      if (end < n && expression.charAt(end) == '/' && !expression.startsWith("//",
                                                                              end)) {
        k = end + 1;
      } else {
        break;
      }
    }
    return end;
  }

  /**
   * The variable for the path below the singleton element of the template. Like the singleton
   * element itself the document has the path once, so the path is evaluated from the document.
   */
  private String ascentVariable(Element owner,
                                String path) {
    return variable(owner,
                    ascent.root() + "/" + path);
  }

  /**
   * Declares the variables after the imports, which must come first.
   */
  private void declare() {
    if (variables.isEmpty()) {
      return;
    }
    Node anchor = stylesheet.getFirstChild();
    while (anchor != null &&
           !(anchor instanceof Element element &&
             !(XSL.equals(element.getNamespaceURI()) && "import".equals(element.getLocalName())))) {
      anchor = anchor.getNextSibling();
    }
    String prefix = stylesheet.getPrefix();
    String qname  = prefix == null ? "variable" : prefix + ":variable";
    List<Map.Entry<String, String>> entries = new ArrayList<>(variables.entrySet());
    for (var entry : entries) {
      var variable = stylesheet.getOwnerDocument()
                               .createElementNS(XSL,
                                                qname);
      variable.setAttributeNS(null,
                              "name",
                              entry.getValue());
      variable.setAttributeNS(null,
                              "select",
                              entry.getKey());
      stylesheet.insertBefore(variable,
                              anchor);
    }
  }
}
