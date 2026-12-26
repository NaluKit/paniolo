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
package io.github.nalukit.paniolo.facturx;

import org.apache.pdfbox.cos.COSArray;
import org.apache.pdfbox.cos.COSBase;
import org.apache.pdfbox.cos.COSDictionary;
import org.apache.pdfbox.cos.COSName;
import org.apache.pdfbox.cos.COSString;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;

/**
 * Refuses a PDF that does something by itself or that does more on a click than to show another place
 * or a web address. Such content would be taken over into the document that is written.
 *
 * <p>Allowed are links and bookmarks that go to a place in the document ({@code GoTo}, {@code Thread},
 * and {@code Named} for the next, previous, first, and last page) or to an address ({@code URI}), and
 * a place to show when the document is opened. Every other type of action is refused, also an unknown
 * one, and every action that is not started by a click. Embedded files are not looked into.
 *
 * <p>Everything the document refers to is looked at, because all of it is written. Names in
 * dictionaries like the resources of a page are free, so an entry counts as an action only if its
 * value is one.
 */
final class ActiveContent {
  private static final COSName      S            = COSName.S;
  private static final COSName      NEXT         = COSName.getPDFName("Next");
  private static final COSName      JAVA_SCRIPT  = COSName.getPDFName("JavaScript");
  private static final COSName      XFA          = COSName.getPDFName("XFA");
  private static final COSName      ANNOTS       = COSName.ANNOTS;
  private static final COSName      AA           = COSName.AA;
  /**
   * Entries with an action that a click starts, or the actions that follow it.
   */
  private static final Set<COSName> ACTIONS      = Set.of(COSName.A,
                                                          COSName.getPDFName("PA"),
                                                          COSName.getPDFName("NA"),
                                                          NEXT);
  /**
   * Events of an annotation, a page, a form field, and the document.
   */
  private static final Set<String>  EVENTS       = Set.of("E",
                                                          "X",
                                                          "D",
                                                          "U",
                                                          "Fo",
                                                          "Bl",
                                                          "PO",
                                                          "PC",
                                                          "PV",
                                                          "PI",
                                                          "O",
                                                          "C",
                                                          "K",
                                                          "F",
                                                          "V",
                                                          "WC",
                                                          "WS",
                                                          "DS",
                                                          "WP",
                                                          "DP");
  private static final Set<String>  ALLOWED      = Set.of("GoTo",
                                                          "Thread",
                                                          "URI");
  private static final Set<String>  NAMED        = Set.of("NextPage",
                                                          "PrevPage",
                                                          "FirstPage",
                                                          "LastPage");
  private static final Set<String>  MEDIA        = Set.of("Screen",
                                                          "Movie",
                                                          "Sound",
                                                          "3D",
                                                          "RichMedia");
  private static final int          MAX_NAME     = 40;
  private static final int          MAX_LOCATION = 200;

  private ActiveContent() {
  }

  /**
   * Looks at everything that belongs to the document.
   *
   * @param trailer the trailer of the document
   * @throws IllegalArgumentException if the document has active content; names it and its location
   */
  static void refuse(COSDictionary trailer) {
    refuseOfDocument(trailer.getCOSDictionary(COSName.ROOT));

    Set<COSBase> seen = Collections.newSetFromMap(new IdentityHashMap<>());
    var          open = new ArrayDeque<Node>();
    seen.add(trailer);
    open.add(new Node(trailer,
                      null,
                      ""));
    while (!open.isEmpty()) {
      Node node = open.poll();
      if (node.object() instanceof COSDictionary dictionary) {
        for (COSName key : List.copyOf(dictionary.keySet())) {
          COSBase value = dictionary.getDictionaryObject(key);
          var next = new Node(value,
                              node,
                              key.getName());
          refuse(key,
                 value,
                 next);
          if (isContainer(value) && seen.add(value)) {
            open.add(next);
          }
        }
      } else if (node.object() instanceof COSArray array) {
        for (int i = 0; i < array.size(); i++) {
          COSBase value = array.getObject(i);
          if (isContainer(value) && seen.add(value)) {
            open.add(new Node(value,
                              node,
                              "" + i));
          }
        }
      }
    }
  }

  private static void refuse(COSName key,
                             COSBase value,
                             Node location) {
    if (ACTIONS.contains(key)) {
      for (COSBase action : each(value)) {
        String type = type(action);
        if (type != null && !isAllowed(type,
                                       (COSDictionary) action)) {
          throw refused("an action " + shortened(type),
                        location);
        }
      }
    } else if (AA.equals(key) && value instanceof COSDictionary events) {
      for (COSName event : List.copyOf(events.keySet())) {
        if (EVENTS.contains(event.getName())) {
          for (COSBase action : each(events.getDictionaryObject(event))) {
            String type = type(action);
            if (type != null) {
              throw refused("an action " + shortened(type) + " that starts by itself",
                            location);
            }
          }
        }
      }
    } else if (ANNOTS.equals(key)) {
      for (COSBase annotation : each(value)) {
        if (annotation instanceof COSDictionary dictionary) {
          String subtype = text(dictionary.getDictionaryObject(COSName.SUBTYPE));
          if (subtype != null && MEDIA.contains(subtype)) {
            throw refused("an annotation " + subtype,
                          location);
          }
        }
      }
    }
  }

  /**
   * What only the catalog can have.
   */
  private static void refuseOfDocument(COSDictionary catalog) {
    if (catalog == null) {
      return;
    }
    var root = new Node(catalog,
                        null,
                        "Root");
    if (catalog.getDictionaryObject(COSName.NAMES) instanceof COSDictionary names && !isEmpty(names.getDictionaryObject(JAVA_SCRIPT))) {
      throw refused("JavaScript",
                    new Node(null,
                             new Node(names,
                                      root,
                                      "Names"),
                             "JavaScript"));
    }
    if (catalog.getDictionaryObject(COSName.ACRO_FORM) instanceof COSDictionary form && !isEmpty(form.getDictionaryObject(XFA))) {
      throw refused("an XFA form",
                    new Node(null,
                             new Node(form,
                                      root,
                                      "AcroForm"),
                             "XFA"));
    }
    // An array is a place in the document, not a list of actions.
    if (catalog.getDictionaryObject(COSName.OPEN_ACTION) instanceof COSDictionary first) {
      Set<COSBase> seen = Collections.newSetFromMap(new IdentityHashMap<>());
      var          open = new ArrayDeque<COSBase>();
      open.add(first);
      while (!open.isEmpty()) {
        COSBase action = open.poll();
        if (!seen.add(action)) {
          continue;
        }
        String type = type(action);
        if (type != null && !type.equals("GoTo")) {
          throw refused("an action " + shortened(type) + " that starts by itself",
                        new Node(action,
                                 root,
                                 "OpenAction"));
        }
        if (action instanceof COSDictionary dictionary) {
          open.addAll(each(dictionary.getDictionaryObject(NEXT)));
        }
      }
    }
  }

  private static boolean isAllowed(String type,
                                   COSDictionary action) {
    return ALLOWED.contains(type) || type.equals("Named") && NAMED.contains(String.valueOf(text(action.getDictionaryObject(COSName.N))));
  }

  /**
   * The type of an action, or null if the object is none.
   */
  private static String type(COSBase action) {
    return action instanceof COSDictionary dictionary ?
           text(dictionary.getDictionaryObject(S)) :
           null;
  }

  private static String text(COSBase value) {
    return value instanceof COSName name ?
           name.getName() :
           value instanceof COSString string ?
           string.getString() :
           null;
  }

  /**
   * The elements of an array, otherwise the value itself; empty if there is none.
   */
  private static List<COSBase> each(COSBase value) {
    if (!(value instanceof COSArray array)) {
      return value == null ?
             List.of() :
             List.of(value);
    }
    var elements = new ArrayList<COSBase>();
    for (int i = 0; i < array.size(); i++) {
      COSBase element = array.getObject(i);
      if (element != null) {
        elements.add(element);
      }
    }
    return elements;
  }

  private static boolean isEmpty(COSBase value) {
    return value == null ||
           value instanceof COSDictionary dictionary && dictionary.size() == 0 ||
           value instanceof COSArray array && array.size() == 0;
  }

  private static boolean isContainer(COSBase value) {
    return value instanceof COSDictionary || value instanceof COSArray;
  }

  private static String shortened(String name) {
    return name.length() > MAX_NAME ?
           name.substring(0,
                          MAX_NAME) + "..." :
           name;
  }

  private static IllegalArgumentException refused(String content,
                                                  Node location) {
    return new IllegalArgumentException("The PDF has active content that is not taken over: " +
                                        content +
                                        " at " +
                                        location.path() +
                                        "; remove it from the PDF before embedding");
  }

  /**
   * An object and how it was reached.
   */
  private record Node(COSBase object, Node parent, String name) {
    /**
     * The names from the trailer to the object; of a long path the end.
     */
    private String path() {
      var path = new StringBuilder();
      for (Node node = this; node != null && !node.name()
                                                  .isEmpty(); node = node.parent()) {
        path.insert(0,
                    "/" + shortened(node.name()));
        if (path.length() > MAX_LOCATION) {
          return path.insert(0,
                             "...")
                     .toString();
        }
      }
      return path.toString();
    }
  }
}
