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

import io.github.nalukit.paniolo.Paniolo;
import io.github.nalukit.paniolo.config.FacturXProfile;
import io.github.nalukit.paniolo.config.InvoiceSyntax;
import io.github.nalukit.paniolo.model.common.value.InvoiceTypeCode;
import io.github.nalukit.paniolo.model.order.OrderTypeCode;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.cos.COSArray;
import org.apache.pdfbox.cos.COSBase;
import org.apache.pdfbox.cos.COSDictionary;
import org.apache.pdfbox.cos.COSName;
import org.apache.pdfbox.cos.COSObject;
import org.apache.pdfbox.cos.COSObjectKey;
import org.apache.pdfbox.cos.COSString;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.function.Executable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.verapdf.pdfa.flavours.PDFAFlavour;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.List;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * A visual PDF with active content is not taken over, whatever is embedded into it; links and
 * bookmarks are.
 */
@Timeout(value = 60, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
class ActiveContentTest {
  private static final Paniolo PANIOLO = Paniolo.create();

  private static COSName name(String name) {
    return COSName.getPDFName(name);
  }

  private static COSArray array(COSBase... values) {
    var array = new COSArray();
    for (COSBase value : values) {
      array.add(value);
    }
    return array;
  }

  private static COSDictionary dictionary(String key,
                                          COSBase value) {
    var dictionary = new COSDictionary();
    dictionary.setItem(name(key),
                       value);
    return dictionary;
  }

  private static COSDictionary action(String type) {
    return dictionary("S",
                      name(type));
  }

  private static COSDictionary javaScript() {
    var action = action("JavaScript");
    action.setItem(name("JS"),
                   new COSString("app.alert('x')"));
    return action;
  }

  /**
   * The PDF/A document of the other tests with a change that its metadata do not tell.
   */
  private static byte[] pdf(Consumer<PDDocument> change) {
    try (PDDocument document = Loader.loadPDF(TestPdfs.pdfA2b())) {
      change.accept(document);
      var out = new ByteArrayOutputStream();
      document.save(out);
      return out.toByteArray();
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  private static byte[] catalog(String key,
                                COSBase value) {
    return pdf(document -> document.getDocumentCatalog()
                                   .getCOSObject()
                                   .setItem(name(key),
                                            value));
  }

  private static byte[] page(String key,
                             COSBase value) {
    return pdf(document -> document.getPage(0)
                                   .getCOSObject()
                                   .setItem(name(key),
                                            value));
  }

  private static COSDictionary annotation(String subtype,
                                          String key,
                                          COSBase value) {
    var annotation = dictionary("Type",
                                name("Annot"));
    annotation.setItem(COSName.SUBTYPE,
                       name(subtype));
    annotation.setInt(COSName.F,
                      4);
    annotation.setItem(COSName.RECT,
                       new PDRectangle(50,
                                       50,
                                       100,
                                       20).getCOSArray());
    if (key != null) {
      annotation.setItem(name(key),
                         value);
    }
    return annotation;
  }

  private static byte[] link(COSBase action) {
    return page("Annots",
                array(annotation("Link",
                                 "A",
                                 action)));
  }

  private static byte[] embed(byte[] pdf) {
    return PANIOLO.toFacturX(FacturXInvoices.invoice(FacturXProfile.EN16931,
                                                     InvoiceTypeCode.CODE_380)
                                            .build(),
                             pdf,
                             FacturXProfile.EN16931);
  }

  private static void assertRefused(String content,
                                    String location,
                                    Executable call) {
    assertEquals("The PDF has active content that is not taken over: " +
                 content +
                 " at " +
                 location +
                 "; remove it from the PDF before embedding",
                 assertThrows(IllegalArgumentException.class,
                              call).getMessage());
  }

  private static void assertRefused(String content,
                                    String location,
                                    byte[] pdf) {
    assertRefused(content,
                  location,
                  () -> embed(pdf));
  }

  @Test
  void everyMethodRefusesIt() {
    byte[] pdf = catalog("OpenAction",
                         javaScript());
    byte[] xml = PANIOLO.toBytes(FacturXInvoices.invoice(FacturXProfile.EN16931,
                                                         InvoiceTypeCode.CODE_380)
                                                .build(),
                                 InvoiceSyntax.CII);
    for (Executable call : List.<Executable>of(() -> embed(pdf),
                                               () -> PANIOLO.embedXml(pdf,
                                                                      xml,
                                                                      FacturXProfile.EN16931),
                                               () -> PANIOLO.toOrderXPdf(OrderSamples.basic(OrderTypeCode.ORDER)
                                                                                     .build(),
                                                                         pdf),
                                               () -> PANIOLO.toDespatchAdvicePdf(DespatchAdvicePdfTest.advice(),
                                                                                 pdf),
                                               () -> new PdfBoxFacturXSupport().replaceInvoice(pdf,
                                                                                               xml,
                                                                                               FacturXProfile.EN16931))) {
      assertRefused("an action JavaScript that starts by itself",
                    "/Root/OpenAction",
                    call);
    }
  }

  @ParameterizedTest
  @ValueSource(strings = { "JavaScript",
                           "Launch",
                           "SubmitForm",
                           "ResetForm",
                           "ImportData",
                           "GoToR",
                           "GoToE",
                           "Hide",
                           "SetOCGState",
                           "Rendition",
                           "Movie",
                           "Sound",
                           "Trans",
                           "GoTo3DView",
                           "RichMediaExecute",
                           "Unknown" })
  void actionsOfALinkAreRefused(String type) {
    assertRefused("an action " + type,
                  "/Root/Pages/Kids/0/Annots/0/A",
                  link(action(type)));
  }

  @ParameterizedTest
  @CsvSource({ "Print,     false",
               "SaveAs,    false",
               "NextPage,  true",
               "PrevPage,  true",
               "FirstPage, true",
               "LastPage,  true" })
  void namedActionsMayOnlyTurnPages(String command,
                                    boolean allowed) {
    var action = action("Named");
    action.setItem(COSName.N,
                   name(command));
    if (allowed) {
      embed(link(action));
    } else {
      assertRefused("an action Named",
                    "/Root/Pages/Kids/0/Annots/0/A",
                    link(action));
    }
  }

  @Test
  void whatStartsByItselfIsRefused() {
    // Even an address: opening the document would report it.
    assertRefused("an action URI that starts by itself",
                  "/Root/OpenAction",
                  catalog("OpenAction",
                          action("URI")));
    var chain = action("GoTo");
    chain.setItem(name("Next"),
                  array(action("GoTo"),
                        action("URI")));
    assertRefused("an action URI that starts by itself",
                  "/Root/OpenAction",
                  catalog("OpenAction",
                          chain));
    assertRefused("an action JavaScript that starts by itself",
                  "/Root/AA",
                  catalog("AA",
                          dictionary("WP",
                                     javaScript())));
    assertRefused("an action URI that starts by itself",
                  "/Root/Pages/Kids/0/AA",
                  page("AA",
                       dictionary("O",
                                  action("URI"))));
    assertRefused("an action JavaScript that starts by itself",
                  "/Root/Pages/Kids/0/Annots/0/AA",
                  page("Annots",
                       array(annotation("Widget",
                                        "AA",
                                        dictionary("Fo",
                                                   javaScript())))));
    assertRefused("an action JavaScript that starts by itself",
                  "/Root/AcroForm/Fields/0/AA",
                  catalog("AcroForm",
                          dictionary("Fields",
                                     array(dictionary("AA",
                                                      dictionary("K",
                                                                 javaScript()))))));
  }

  @Test
  void scriptsAndFormsOfTheDocumentAreRefused() {
    assertRefused("JavaScript",
                  "/Root/Names/JavaScript",
                  catalog("Names",
                          dictionary("JavaScript",
                                     dictionary("Names",
                                                array(new COSString("x"),
                                                      javaScript())))));
    assertRefused("an XFA form",
                  "/Root/AcroForm/XFA",
                  catalog("AcroForm",
                          dictionary("XFA",
                                     new COSString("<xdp/>"))));
  }

  @ParameterizedTest
  @ValueSource(strings = { "Screen",
                           "Movie",
                           "Sound",
                           "3D",
                           "RichMedia" })
  void mediaAreRefused(String subtype) {
    assertRefused("an annotation " + subtype,
                  "/Root/Pages/Kids/0/Annots",
                  page("Annots",
                       array(annotation(subtype,
                                        null,
                                        null))));
  }

  @Test
  void bookmarksAndFollowingActionsAreLookedAt() {
    var item = dictionary("Title",
                          new COSString("x"));
    item.setItem(COSName.A,
                 action("Launch"));
    assertRefused("an action Launch",
                  "/Root/Outlines/First/A",
                  catalog("Outlines",
                          dictionary("First",
                                     item)));

    var last  = javaScript();
    var first = action("URI");
    first.setItem(name("Next"),
                  array(action("GoTo"),
                        last));
    assertRefused("an action JavaScript",
                  "/Root/Pages/Kids/0/Annots/0/A/Next",
                  link(first));
  }

  @Test
  void aCycleOfActionsEnds() {
    var first  = action("GoTo");
    var second = action("GoTo");
    first.setItem(name("Next"),
                  new COSObject(second,
                                new COSObjectKey(9_001,
                                                 0)));
    second.setItem(name("Next"),
                   new COSObject(first,
                                 new COSObjectKey(9_000,
                                                  0)));
    var trailer = dictionary("Root",
                             dictionary("OpenAction",
                                        first));
    ActiveContent.refuse(trailer);
    second.setItem(COSName.S,
                   name("Launch"));
    assertRefused("an action Launch that starts by itself",
                  "/Root/OpenAction",
                  () -> ActiveContent.refuse(trailer));
  }

  @Test
  void aLongChainOfActionsIsFollowedToItsEnd() {
    COSDictionary action = action("Launch");
    for (int i = 0; i < 100_000; i++) {
      var previous = action("URI");
      previous.setItem(name("Next"),
                       action);
      action = previous;
    }
    var trailer = dictionary("Root",
                             dictionary("A",
                                        action));
    String message = assertThrows(IllegalArgumentException.class,
                                  () -> ActiveContent.refuse(trailer)).getMessage();
    assertTrue(message.contains("an action Launch at .../Next/Next/") && message.length() < 500,
               message);
  }

  @Test
  void longNamesAreShortened() {
    String message = assertThrows(IllegalArgumentException.class,
                                  () -> embed(link(action("x".repeat(100))))).getMessage();
    assertTrue(message.contains("an action " + "x".repeat(40) + "... at "),
               message);
  }

  /**
   * Names in resources and the attributes of the structure are no actions.
   */
  @Test
  void entriesWithTheSameNamesAreNoActions() {
    var form = action("Transparency");
    embed(page("Resources",
               dictionary("XObject",
                          dictionary("AA",
                                     dictionary("Group",
                                                form)))));
    embed(page("Resources",
               dictionary("Font",
                          dictionary("A",
                                     dictionary("Type",
                                                COSName.FONT)))));
    var element = dictionary("S",
                             name("Sound"));
    element.setItem(COSName.A,
                    dictionary("O",
                               name("Layout")));
    embed(catalog("StructTreeRoot",
                  dictionary("K",
                             array(element))));
  }

  @Test
  void linksAndBookmarksAreTakenOver()
      throws IOException {
    byte[] pdf = pdf(document -> {
      var page = document.getPage(0)
                         .getCOSObject();
      var place = array(page,
                        name("Fit"));
      var goTo = action("GoTo");
      goTo.setItem(COSName.D,
                   place);
      var uri = action("URI");
      uri.setItem(COSName.URI,
                  new COSString("https://example.org/"));
      uri.setItem(name("Next"),
                  goTo);
      page.setItem(COSName.ANNOTS,
                   array(annotation("Link",
                                    "A",
                                    uri),
                         annotation("Link",
                                    "Dest",
                                    place)));
      var catalog = document.getDocumentCatalog()
                            .getCOSObject();
      catalog.setItem(COSName.OPEN_ACTION,
                      goTo);
    });

    byte[] facturX = embed(pdf);

    assertEquals(List.of(),
                 TestPdfs.pdfaFailures(facturX,
                                       PDFAFlavour.PDFA_3_B));
    try (PDDocument document = Loader.loadPDF(facturX)) {
      assertEquals(2,
                   document.getPage(0)
                           .getAnnotations()
                           .size());
      assertTrue(document.getDocumentCatalog()
                         .getCOSObject()
                         .containsKey(COSName.OPEN_ACTION));
    }
    // An array is a place as well.
    embed(pdf(document -> document.getDocumentCatalog()
                                  .getCOSObject()
                                  .setItem(COSName.OPEN_ACTION,
                                           array(document.getPage(0)
                                                         .getCOSObject(),
                                                 name("Fit")))));
  }
}
