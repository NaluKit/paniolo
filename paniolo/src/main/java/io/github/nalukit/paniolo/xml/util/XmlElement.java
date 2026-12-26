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
package io.github.nalukit.paniolo.xml.util;

import io.github.nalukit.paniolo.model.common.validation.ModelChecks;
import org.w3c.dom.Element;
import org.w3c.dom.Node;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.regex.Pattern;

/**
 * Internal namespace-aware DOM navigation shared by the syntax readers; paths use prefixed names.
 */
public final class XmlElement {
  private static final DateTimeFormatter DATE_TIME_203 = DateTimeFormatter.ofPattern("uuuuMMddHHmm")
                                                                          .withResolverStyle(ResolverStyle.STRICT);
  private static final DateTimeFormatter DATE_TIME_204 = DateTimeFormatter.ofPattern("uuuuMMddHHmmss")
                                                                          .withResolverStyle(ResolverStyle.STRICT);

  /**
   * The white space XML allows in {@code xs:base64Binary}: space, tab, carriage return, line feed.
   */
  private static final Pattern XML_WHITE_SPACE = Pattern.compile("[ \\t\\r\\n]");

  /**
   * Longest text of a decimal, far above any amount, quantity, or rate of a document.
   */
  public static final int MAX_DECIMAL_LENGTH = ModelChecks.MAX_DECIMAL_LENGTH;

  /**
   * Most characters of a value and of a location that a message about a decimal quotes.
   */
  private static final int MAX_QUOTED_VALUE    = 80;
  private static final int MAX_QUOTED_LOCATION = 250;

  private final Element             element;
  private final Map<String, String> namespaces;

  private XmlElement(Element element,
                     Map<String, String> namespaces) {
    this.element    = element;
    this.namespaces = namespaces;
  }

  /**
   * Wraps a DOM element.
   *
   * @param element    the DOM element
   * @param namespaces namespace URIs by prefix used in paths; the empty prefix is for unprefixed
   *                   names
   * @return the element
   */
  public static XmlElement of(Element element,
                              Map<String, String> namespaces) {
    return new XmlElement(element,
                          Map.copyOf(namespaces));
  }

  /**
   * Maps a code with a lookup returning null for unknown codes; null input stays null, and an
   * unknown code is rejected.
   *
   * @param <T>    the code type
   * @param code   the code, or null
   * @param lookup returns the value of a code, or null if the code is unknown
   * @param kind   name of the code list for the error message
   * @return the value, or null if the code is null
   * @throws IllegalArgumentException if the code is unknown
   */
  public static <T> T code(String code,
                           Function<String, T> lookup,
                           String kind) {
    if (code == null) {
      return null;
    }
    T value = lookup.apply(code);
    if (value == null) {
      throw new IllegalArgumentException("Unknown " + kind + ": " + code);
    }
    return value;
  }

  /**
   * Parses a date; the location of the element is only computed for the error message, because it
   * scans the siblings on every level and would make reading many lines quadratic.
   */
  private static LocalDate parseDate(String text,
                                     DateTimeFormatter format,
                                     XmlElement at) {
    try {
      return text == null ?
             null :
             LocalDate.parse(text,
                             format);
    } catch (DateTimeParseException e) {
      throw new IllegalArgumentException("Invalid date \"" + text + "\" at " + at.location(),
                                         e);
    }
  }

  /**
   * Local name of the element.
   *
   * @return the local name
   */
  public String localName() {
    return element.getLocalName();
  }

  /**
   * Namespace URI of the element.
   *
   * @return the namespace URI, or null
   */
  public String namespace() {
    return element.getNamespaceURI();
  }

  /**
   * Direct child elements matching one prefixed name.
   *
   * @param name prefixed element name
   * @return the matching children in document order
   */
  public List<XmlElement> children(String name) {
    String prefix = name.contains(":") ?
                    name.substring(0,
                                   name.indexOf(':')) :
                    "";
    String namespace = namespaces.get(prefix);
    String local     = name.substring(name.indexOf(':') + 1);
    var    result    = new ArrayList<XmlElement>();
    for (Node node = element.getFirstChild(); node != null; node = node.getNextSibling()) {
      if (node instanceof Element child && local.equals(child.getLocalName()) && java.util.Objects.equals(namespace,
                                                                                                          child.getNamespaceURI())) {
        result.add(new XmlElement(child,
                                  namespaces));
      }
    }
    return result;
  }

  /**
   * All elements reached by a slash separated path of prefixed names.
   *
   * @param path slash separated prefixed names
   * @return the elements in document order
   */
  public List<XmlElement> all(String path) {
    List<XmlElement> current = List.of(this);
    for (String step : path.split("/")) {
      var next = new ArrayList<XmlElement>();
      current.forEach(e -> next.addAll(e.children(step)));
      current = next;
    }
    return current;
  }

  /**
   * First element reached by the path, or null.
   *
   * @param path slash separated prefixed names
   * @return the first element, or null
   */
  public XmlElement find(String path) {
    return first(element,
                 path.split("/"),
                 0,
                 false);
  }

  /**
   * First element reached by the steps from {@code index} on, in the order of {@link #all(String)};
   * stops at the first match instead of collecting all of them. A parent whose children do not
   * complete the path is passed over for the next one.
   */
  private XmlElement first(Element parent,
                           String[] steps,
                           int index,
                           boolean withText) {
    String name = steps[index];
    String prefix = name.contains(":") ?
                    name.substring(0,
                                   name.indexOf(':')) :
                    "";
    String namespace = namespaces.get(prefix);
    String local     = name.substring(name.indexOf(':') + 1);
    boolean last     = index == steps.length - 1;
    for (Node node = parent.getFirstChild(); node != null; node = node.getNextSibling()) {
      if (node instanceof Element child && local.equals(child.getLocalName()) && java.util.Objects.equals(namespace,
                                                                                                          child.getNamespaceURI())) {
        XmlElement found = last ?
                           new XmlElement(child,
                                          namespaces) :
                           first(child,
                                 steps,
                                 index + 1,
                                 withText);
        if (found != null && (!last || !withText || found.text() != null)) {
          return found;
        }
      }
    }
    return null;
  }

  /**
   * First element reached by the path that carries text, or null. An empty element such as
   * {@code <ram:ID/>} counts as absent, so an optional identifier written empty is not read.
   *
   * @param path slash separated prefixed names
   * @return the first element with non-blank text, or null
   */
  public XmlElement findWithText(String path) {
    return first(element,
                 path.split("/"),
                 0,
                 true);
  }

  /**
   * Trimmed text content; null for blank content.
   *
   * @return the text, or null
   */
  public String text() {
    String text = element.getTextContent()
                         .strip();
    return text.isEmpty() ?
           null :
           text;
  }

  /**
   * Trimmed text of the first element reached by the path, or null.
   *
   * @param path slash separated prefixed names
   * @return the text, or null
   */
  public String text(String path) {
    var found = find(path);
    return found == null ?
           null :
           found.text();
  }

  /**
   * Decimal of the first element reached by the path, or null.
   *
   * @param path slash separated prefixed names
   * @return the decimal, or null
   * @throws IllegalArgumentException if the text is not a decimal
   */
  public BigDecimal decimal(String path) {
    var found = find(path);
    return found == null ?
           null :
           found.decimal();
  }

  /**
   * Decimal of the text of this element, or null for blank text. EN 16931 decimals use a point as
   * decimal separator and no thousands separators or units; anything else is rejected, never
   * guessed. As in {@code xs:decimal}, an exponent is not allowed. The text may have up to 64
   * characters.
   *
   * @return the decimal, or null
   * @throws IllegalArgumentException if the text is not a decimal or is too long; the message names
   *                                  the text and the {@link #location() location} of the element,
   *                                  both shortened if they are long
   */
  public BigDecimal decimal() {
    String text = text();
    if (text == null) {
      return null;
    }
    // The length comes first: matching and parsing cost time that grows with it.
    if (text.length() > MAX_DECIMAL_LENGTH) {
      throw invalidDecimal(text,
                           text.length() + " characters, at most " + MAX_DECIMAL_LENGTH + " are allowed");
    }
    if (!isDecimal(text)) {
      throw invalidDecimal(text,
                           text.contains(",") ?
                           "a comma is no decimal separator, a point is" :
                           "only digits, an optional sign, and a point as decimal separator are allowed");
    }
    return new BigDecimal(text);
  }

  /**
   * Whether the text has the lexical form of {@code xs:decimal}: ASCII digits, an optional sign, and
   * an optional point; no exponent. A loop instead of a regular expression, because a document has
   * several decimals per line.
   */
  private static boolean isDecimal(String text) {
    boolean digit = false;
    boolean point = false;
    for (int i = 0; i < text.length(); i++) {
      char c = text.charAt(i);
      if (c >= '0' && c <= '9') {
        digit = true;
      } else if (c == '.' && !point) {
        point = true;
      } else if (i > 0 || c != '+' && c != '-') {
        return false;
      }
    }
    return digit;
  }

  private IllegalArgumentException invalidDecimal(String text,
                                                  String reason) {
    String value = text.length() <= MAX_QUOTED_VALUE ?
                   text :
                   text.substring(0,
                                  MAX_QUOTED_VALUE) + "...";
    // The end of a location tells more than its start.
    String location = location();
    if (location.length() > MAX_QUOTED_LOCATION) {
      location = "..." + location.substring(location.length() - MAX_QUOTED_LOCATION);
    }
    return new IllegalArgumentException("Invalid decimal \"" + value + "\" at " + location + ": " + reason);
  }

  /**
   * The location of this element in its document, e.g.
   * {@code /rsm:CrossIndustryInvoice/rsm:SupplyChainTradeTransaction/ram:IncludedSupplyChainTradeLineItem[2]/...};
   * a position is given where an element has siblings of the same name.
   *
   * @return the location
   */
  public String location() {
    return location(element);
  }

  /**
   * The location of an element in its document, see {@link #location()}.
   *
   * @param element the element
   * @return the location
   */
  public static String location(Element element) {
    var steps = new ArrayList<String>();
    for (Node node = element; node instanceof Element current; node = node.getParentNode()) {
      int position = 0;
      int count    = 0;
      for (Node sibling = current.getParentNode() == null ?
                          current :
                          current.getParentNode()
                                 .getFirstChild(); sibling != null; sibling = sibling.getNextSibling()) {
        if (sibling instanceof Element other && other.getNodeName()
                                                     .equals(current.getNodeName())) {
          count++;
          if (other == current) {
            position = count;
          }
        }
      }
      steps.addFirst(current.getNodeName() + (count > 1 ?
                                              "[" + position + "]" :
                                              ""));
    }
    return "/" + String.join("/",
                             steps);
  }

  /**
   * The locations of several elements, as {@link #location(Element)} gives them. The children of an element
   * are counted once, however many of the elements are among them.
   *
   * @param elements the elements; null entries are ignored
   * @return the location of each element, by identity
   */
  public static Map<Element, String> locations(Collection<Element> elements) {
    // The elements and those that contain them; each parent is walked once.
    Map<Node, String> steps   = new IdentityHashMap<>();
    Set<Node>         parents = Collections.newSetFromMap(new IdentityHashMap<>());
    for (Element element : elements) {
      for (Node node = element; node instanceof Element && steps.putIfAbsent(node,
                                                                             "") == null; node = node.getParentNode()) {
        if (node.getParentNode() == null) {
          steps.put(node,
                    node.getNodeName());
        } else {
          parents.add(node.getParentNode());
        }
      }
    }
    for (Node parent : parents) {
      var count     = new HashMap<String, Integer>();
      var positions = new IdentityHashMap<Node, Integer>();
      for (Node child = parent.getFirstChild(); child != null; child = child.getNextSibling()) {
        if (child instanceof Element) {
          int position = count.merge(child.getNodeName(),
                                     1,
                                     Integer::sum);
          if (steps.containsKey(child)) {
            positions.put(child,
                          position);
          }
        }
      }
      positions.forEach((child, position) -> steps.put(child,
                                                       child.getNodeName() + (count.get(child.getNodeName()) > 1 ?
                                                                              "[" + position + "]" :
                                                                              "")));
    }
    Map<Element, String> locations = new IdentityHashMap<>();
    for (Element element : elements) {
      if (element != null && !locations.containsKey(element)) {
        var path = new ArrayList<String>();
        for (Node node = element; node instanceof Element; node = node.getParentNode()) {
          path.addFirst(steps.get(node));
        }
        locations.put(element,
                      "/" + String.join("/",
                                        path));
      }
    }
    return locations;
  }

  /**
   * The bytes of the Base64 text of this element ({@code xs:base64Binary}). XML white space (space,
   * tab, carriage return, line feed) is allowed anywhere in it, also between the padding
   * characters, and is removed first; the rest must be valid Base64 with its padding. Nothing else
   * is removed, so a wrong character, wrong padding, or cut off data is reported.
   *
   * @return the decoded bytes, or null if the element has no content
   * @throws IllegalArgumentException if the text is not valid Base64; the message names the location
   *                                  of the element
   */
  public byte[] base64() {
    String text = XML_WHITE_SPACE.matcher(element.getTextContent())
                                 .replaceAll("");
    if (text.isEmpty()) {
      return null;
    }
    if (text.length() % 4 != 0) {
      throw new IllegalArgumentException("Invalid Base64 in " + location() + ": " + text.length() + " characters without white space are not a multiple of 4; the padding is missing or the data is cut off");
    }
    try {
      return Base64.getDecoder()
                   .decode(text);
    } catch (IllegalArgumentException e) {
      throw new IllegalArgumentException("Invalid Base64 in " + location() + ": " + e.getMessage(),
                                         e);
    }
  }

  /**
   * ISO date (yyyy-MM-dd) of the first element reached by the path, or null. The optional time zone
   * of the lexical form of {@code xs:date}, e.g. {@code 2016-04-04+01:00} or {@code 2016-04-04Z},
   * is allowed; the model keeps the date as stated.
   *
   * @param path slash separated prefixed names
   * @return the date, or null
   * @throws IllegalArgumentException if the text is not an ISO date
   */
  public LocalDate isoDate(String path) {
    var found = find(path);
    return found == null ?
           null :
           parseDate(found.text(),
                     DateTimeFormatter.ISO_DATE,
                     found);
  }

  /**
   * Date in UNTDID 2379 format 102 (yyyyMMdd) of the first element reached by the path, or null.
   *
   * @param path slash separated prefixed names
   * @return the date, or null
   * @throws IllegalArgumentException if the format is not 102 or the text is not a date
   */
  public LocalDate basicDate(String path) {
    var    found = find(path);
    String text  = found == null ?
                   null :
                   found.text();
    if (text == null) {
      return null;
    }
    String format = found.attribute("format");
    if (format != null && !format.equals("102")) {
      throw new IllegalArgumentException("Unsupported date format " + format + " at " + found.location());
    }
    return parseDate(text,
                     DateTimeFormatter.BASIC_ISO_DATE,
                     found);
  }

  /**
   * Date of a date or date-time in UNTDID 2379 format 102 (yyyyMMdd), 203 (yyyyMMddHHmm), or 204
   * (yyyyMMddHHmmss) of the first element reached by the path, or null. The time is not kept.
   *
   * @param path slash separated prefixed names
   * @return the date, or null
   * @throws IllegalArgumentException if the format is not supported or the text does not match it
   */
  public LocalDate dateOfDateTime(String path) {
    var    found = find(path);
    String text  = found == null ?
                   null :
                   found.text();
    if (text == null) {
      return null;
    }
    String format = found.attribute("format");
    int length = format == null ?
                 8 :
                 switch (format) {
                   case "102" -> 8;
                   case "203" -> 12;
                   case "204" -> 14;
                   default -> throw new IllegalArgumentException("Unsupported date format " + format + " at " + found.location());
                 };
    if (text.length() != length ||
        !text.chars()
             .allMatch(Character::isDigit)) {
      throw new IllegalArgumentException("Invalid date \"" + text + "\" at " + found.location());
    }
    if (length == 8) {
      return parseDate(text,
                       DateTimeFormatter.BASIC_ISO_DATE,
                       found);
    }
    // Formats 203 and 204 carry a time: check all of it, then keep the date.
    try {
      return LocalDateTime.parse(text,
                                 length == 12 ?
                                 DATE_TIME_203 :
                                 DATE_TIME_204)
                          .toLocalDate();
    } catch (DateTimeParseException e) {
      throw new IllegalArgumentException("Invalid date \"" + text + "\" at " + found.location(),
                                         e);
    }
  }

  /**
   * Boolean of the first element reached by the path in the lexical form of {@code xs:boolean}:
   * {@code true}, {@code false}, {@code 1}, or {@code 0}, white space around it ignored.
   *
   * @param path slash separated prefixed names
   * @return the value; false when the element is absent or empty
   * @throws IllegalArgumentException with the position if the text is another value
   */
  public boolean booleanValue(String path) {
    return Boolean.TRUE.equals(booleanOrNull(path));
  }

  /**
   * Like {@link #booleanValue(String)}, but null when the element is absent or empty.
   *
   * @param path slash separated prefixed names
   * @return the value, or null
   * @throws IllegalArgumentException with the position if the text is another value
   */
  public Boolean booleanOrNull(String path) {
    var    found = find(path);
    String text  = found == null ?
                   null :
                   found.text();
    if (text == null) {
      return null;
    }
    return switch (text.strip()) {
      case "true", "1" -> Boolean.TRUE;
      case "false", "0" -> Boolean.FALSE;
      default -> throw new IllegalArgumentException("Invalid boolean \"" + text + "\" at " + found.location() + ": expected true, false, 1, or 0");
    };
  }

  /**
   * Attribute value without namespace; null when absent or blank.
   *
   * @param name attribute name
   * @return the trimmed value, or null
   */
  public String attribute(String name) {
    String value = element.getAttribute(name)
                          .strip();
    return value.isEmpty() ?
           null :
           value;
  }
}
