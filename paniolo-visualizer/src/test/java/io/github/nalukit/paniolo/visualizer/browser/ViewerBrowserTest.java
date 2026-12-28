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
package io.github.nalukit.paniolo.visualizer.browser;

import com.microsoft.playwright.Browser;
import com.microsoft.playwright.BrowserType;
import com.microsoft.playwright.Download;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import io.github.nalukit.paniolo.visualizer.PanioloVisualizer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
                         import java.nio.file.Files;
import java.util.regex.Matcher;
import java.util.zip.Deflater;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Runs the real parser and the web component {@code <paniolo-viewer>} in a browser (Playwright):
 * UBL, CII, and PDF documents load; sub-lines, attachments, and the validation report are shown; the
 * language switches; text from an invoice is rendered as text; broken input ends in the error view.
 * Compiled and run with {@code -P browser-tests} only, see the pom.
 */
class ViewerBrowserTest {
  private static final String SCRIPT = "/META-INF/resources/paniolo-visualizer/paniolo-visualizer.js";
  private static final String PAGE   = """
      <!doctype html><html lang="de"><meta charset="utf-8"><body>
      <paniolo-viewer id="v" lang="de" dropzone></paniolo-viewer>
      <script type="module">
        import '/paniolo-visualizer.js';
        await customElements.whenDefined('paniolo-viewer');
        const v = document.getElementById('v');
        window.events = [];
        v.addEventListener('paniolo-error', e => window.events.push('error:' + e.detail.code));
        v.addEventListener('paniolo-load', e => window.events.push('load:' + e.detail.model.number));
        window.fetchBytes = async url => new Uint8Array(await (await fetch(url)).arrayBuffer());
        window.loadUrl = async (url, reportUrl) => {
          try {
            await v.load(await window.fetchBytes(url), reportUrl ? {report: await window.fetchBytes(reportUrl)} : undefined);
            return 'ok';
          } catch (e) {
            return 'error:' + (e.code || e.message);
          }
        };
        window.realFetch = window.fetch.bind(window);
        // answers of fetch under the control of the test: nothing arrives before window.answer or window.fail
        window.stubFetch = () => {
          window.pending = {};
          window.fetchCalls = [];
          window.fetch = url => new Promise((resolve, reject) => {
            window.fetchCalls.push(String(url));
            window.pending[url] = {resolve, reject};
          });
        };
        window.answer = (url, bytes) => window.pending[url].resolve(new Response(bytes));
        window.answerStatus = (url, status) => window.pending[url].resolve(new Response('', {status}));
        window.fail = url => window.pending[url].reject(new TypeError('network down'));
        window.invoice = async number => {
          const text = await (await window.realFetch('/samples/invoice-ubl.xml')).text();
          return new TextEncoder().encode(text.replace('<cbc:ID>000008.24.06</cbc:ID>', '<cbc:ID>' + number + '</cbc:ID>'));
        };
        window.reportOf = async profile => {
          const text = await (await window.realFetch('/samples/validation-report.xml')).text();
          return new TextEncoder().encode(text.replace('<profile>EN16931 XRechnung (CII)</profile>', '<profile>' + profile + '</profile>'));
        };
        // a report of the given file, digested by the browser and not by the viewer
        window.sha256 = async bytes => [...new Uint8Array(await crypto.subtle.digest('SHA-256', bytes))]
          .map(b => b.toString(16).padStart(2, '0')).join('');
        window.boundReport = async (bytes, {valid = true, fatals = 0, stage = true, message = '', size = bytes.length, xml = null} = {}) => {
          const sha256 = await window.sha256(bytes);
          const embedded = xml ? '<xml sha256="' + await window.sha256(xml) + '" size="' + xml.length + '"/>' : '';
          return new TextEncoder().encode('<report xmlns="urn:io:github:nalukit:paniolo:validation-report:1" created="2026-11-14T10:00:00Z" generator="test">' +
            '<profile>test</profile><document sha256="' + sha256 + '" size="' + size + '">' + embedded + '</document>' +
            '<summary valid="' + valid + '" fatals="' + fatals + '" errors="0" warnings="0" infos="0"/>' +
            '<stage name="SCHEMATRON" valid="' + stage + '">' + message + '</stage></report>');
        };
        // what the viewer says about the report: its relation to the document, the chip, and the panel
        window.shownReport = viewer => {
          const status = viewer.reportStatus;
          const chip = viewer.shadowRoot.querySelector('.chip.report');
          const card = viewer.shadowRoot.querySelector('.verdict');
          return [status.binding, status.trusted, status.verdict, chip.textContent.replace(/\\s+/g, ' ').trim(),
                  ['ok', 'bad', 'warn', 'neutral'].filter(c => chip.classList.contains(c) && card.classList.contains(c)).join()].join('|');
        };
        window.later = bytes => {
          let release;
          const body = new ReadableStream({
            start(controller) {
              release = () => {
                controller.enqueue(bytes);
                controller.close();
              };
            }
          });
          return {response: new Response(body), release};
        };
        window.setLimits = async (documentBytes, reportBytes) => {
          const m = await import('/paniolo-visualizer.js');
          Object.assign(m.inputLimits, {documentBytes, reportBytes});
        };
        window.drop = (viewer, ...files) => {
          const transfer = new DataTransfer();
          files.forEach(f => transfer.items.add(f));
          viewer.dispatchEvent(new DragEvent('drop', {dataTransfer: transfer, bubbles: true, cancelable: true}));
        };
        window.tick = () => new Promise(resolve => setTimeout(resolve, 50));
        window.ready = true;
      </script></body></html>
      """;

  /**
   * The answers without end by their path. Every test uses paths of its own.
   */
  private static final Map<String, Endless> ENDLESS = new ConcurrentHashMap<>();
  private static final AtomicInteger        PATHS   = new AtomicInteger();

  private static ExecutorService threads;

  private static HttpServer server;
  private static String     base;
  private static Playwright  playwright;
  private static Browser     browser;

  private Page         page;
  private List<String> problems;

  @BeforeAll
  static void start() throws IOException {
    server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(),
                                                     0),
                               0);
    server.createContext("/",
                         exchange -> {
                           String path = exchange.getRequestURI()
                                                 .getPath();
                           byte[] body;
                           String type;
                           if (path.equals("/favicon.ico")) {
                             exchange.sendResponseHeaders(204,
                                                          -1);
                             exchange.close();
                             return;
                           }
                           if (path.startsWith("/endless/")) {
                             ENDLESS.get(path)
                                    .answer(exchange);
                             return;
                           }
                           if (path.equals("/")) {
                             body = PAGE.getBytes(StandardCharsets.UTF_8);
                             type = "text/html; charset=utf-8";
                           } else if (path.equals("/paniolo-visualizer.js")) {
                             body = resource(SCRIPT);
                             type = "text/javascript; charset=utf-8";
                           } else if (path.equals("/samples/xss.xml")) {
                             body = untrusted();
                             type = "application/xml";
                           } else if (path.startsWith("/standalone/")) {
                             body = standalone(path.substring(12));
                             type = "text/html; charset=utf-8";
                           } else if (path.startsWith("/pdf/")) {
                             body = pdfVariant(path.substring(5));
                             type = "application/pdf";
                           } else if (path.startsWith("/invoices/")) {
                             body = invoicesPdf(path.substring(10));
                             type = "application/pdf";
                           } else if (path.startsWith("/budget/")) {
                             body = budgetPdf(path.substring(8));
                             type = "application/pdf";
                           } else if (path.startsWith("/work/")) {
                             body = work(path.substring(6));
                             type = "application/octet-stream";
                           } else if (path.startsWith("/enc/")) {
                             body = encoded(path.substring(5));
                             type = "application/octet-stream";
                           } else if (path.startsWith("/typecode/")) {
                             body = new String(resource("/samples/invoice-cii.xml"),
                                               StandardCharsets.UTF_8).replaceFirst("<ram:TypeCode>380</ram:TypeCode>",
                                                                                    "<ram:TypeCode>" + path.substring(10) + "</ram:TypeCode>")
                                                                      .getBytes(StandardCharsets.UTF_8);
                             type = "application/xml";
                           } else if (path.startsWith("/bt8/")) {
                             body = withTaxPointCode(path.substring(5));
                             type = "application/xml";
                           } else if (path.startsWith("/typecode-ubl/")) {
                             body = ublWithTypeCode(path.substring(14));
                             type = "application/xml";
                           } else if (path.startsWith("/formats/")) {
                             body = formats(path.substring(9));
                             type = "application/xml";
                           } else if (path.startsWith("/bad/")) {
                             body = bad(path.substring(5));
                             type = "application/octet-stream";
                           } else if (path.startsWith("/samples/") && !path.contains("..")) {
                             body = resource(path);
                             type = "application/octet-stream";
                           } else {
                             body = null;
                             type = null;
                           }
                           if (body == null) {
                             exchange.sendResponseHeaders(404,
                                                          -1);
                           } else {
                             exchange.getResponseHeaders()
                                     .add("Content-Type",
                                          type);
                             exchange.sendResponseHeaders(200,
                                                          body.length);
                             exchange.getResponseBody()
                                     .write(body);
                           }
                           exchange.close();
                         });
    // An answer without end must not keep the other requests waiting.
    threads = Executors.newCachedThreadPool();
    server.setExecutor(threads);
    server.start();
    base       = "http://127.0.0.1:" + server.getAddress()
                                             .getPort();
    playwright = Playwright.create();
    var options = new BrowserType.LaunchOptions();
    String channel = System.getProperty("paniolo.browser.channel");
    if (channel != null && !channel.isBlank() && !channel.startsWith("${")) {
      options.setChannel(channel);
    }
    browser = playwright.chromium()
                        .launch(options);
  }

  @AfterAll
  static void stop() {
    if (browser != null) {
      browser.close();
    }
    if (playwright != null) {
      playwright.close();
    }
    if (server != null) {
      server.stop(0);
      threads.shutdownNow();
    }
  }

  @BeforeEach
  void open() {
    problems = new ArrayList<>();
    page     = browser.newPage();
    page.onPageError(error -> problems.add("page error: " + error));
    page.onConsoleMessage(message -> {
      if ("error".equals(message.type())) {
        problems.add("console: " + message.text());
      }
    });
    page.navigate(base + "/");
    page.waitForFunction("window.ready === true");
  }

  @AfterEach
  void close() {
    page.close();
  }

  /**
   * An answer without a length that goes on until the browser ends the connection.
   */
  private static final class Endless {
    /**
     * Sent as fast as possible; what follows is sent slowly, so that no buffer gets full.
     */
    private static final int            FAST    = 8 << 20;
    private final        String         path    = "/endless/" + PATHS.incrementAndGet();
    private final        CountDownLatch started = new CountDownLatch(1);
    private final        CountDownLatch ended   = new CountDownLatch(1);
    private final        AtomicLong     written = new AtomicLong();

    static Endless create() {
      var answer = new Endless();
      ENDLESS.put(answer.path,
                  answer);
      return answer;
    }

    private static void await(CountDownLatch event,
                              String name) throws InterruptedException {
      assertTrue(event.await(30,
                             TimeUnit.SECONDS),
                 name);
    }

    void answer(HttpExchange exchange) {
      byte[] block = " ".repeat(1 << 16)
                        .getBytes(StandardCharsets.US_ASCII);
      try {
        exchange.sendResponseHeaders(200,
                                     0);
        while (true) {
          exchange.getResponseBody()
                  .write(block);
          started.countDown();
          if (written.addAndGet(block.length) > FAST) {
            Thread.sleep(5);
          }
        }
      } catch (IOException e) {
        ended.countDown();
      } catch (InterruptedException e) {
        // the server is stopped
      } finally {
        exchange.close();
      }
    }

    void awaitStart() throws InterruptedException {
      await(started,
            "the browser requests " + path);
    }

    void awaitEnd() throws InterruptedException {
      await(ended,
            "the browser ends " + path);
    }
  }

  /**
   * A page of the Java API; its limits are changed in the page, because Java refuses such a page.
   */
  private static byte[] standalone(String kind) throws IOException {
    String html = PanioloVisualizer.create()
                                   .toHtml(resource(kind.startsWith("bound") ?
                                                    "/samples/invoice-invalid-cii.xml" :
                                                    "/samples/invoice-ubl.xml"),
                                           resource("/samples/validation-report.xml"),
                                           kind.equals("bound-trusted"),
                                           Locale.GERMAN);
    String page = switch (kind) {
      case "document" -> html.replace("inputLimits.documentBytes = 104857600;",
                                      "inputLimits.documentBytes = 100;");
      case "report" -> html.replace("inputLimits.reportBytes = 67108864;",
                                    "inputLimits.reportBytes = 100;");
      default -> html;
    };
    return page.getBytes(StandardCharsets.UTF_8);
  }

  private static byte[] resource(String name) throws IOException {
    try (InputStream input = ViewerBrowserTest.class.getResourceAsStream(name)) {
      return input == null ?
             null :
             input.readAllBytes();
    }
  }

  /**
   * An invoice whose names carry markup and a script; as text they must stay text.
   */
  private static byte[] untrusted() throws IOException {
    String xml = new String(resource("/samples/invoice-ubl.xml"),
                            StandardCharsets.UTF_8);
    return xml.replace("Coder's Heaven Wear GmbH",
                       "&lt;img src=x onerror=&quot;window.__xss=1&quot;&gt;Evil &amp; Co")
              .replaceFirst("(?s)(<cac:Item>.*?<cbc:Name>).*?(</cbc:Name>)",
                            "$1&lt;script&gt;window.__xss=2&lt;/script&gt;$2")
              .getBytes(StandardCharsets.UTF_8);
  }

  /**
   * The Factur-X sample with a harmless /Encrypt text, and minimal PDFs that do declare encryption in
   * the trailer or in a cross-reference stream.
   */
  private static byte[] pdfVariant(String kind) throws IOException {
    String pdf = new String(resource("/samples/invoice-facturx.pdf"),
                            StandardCharsets.ISO_8859_1);
    String changed = switch (kind) {
      case "comment" -> pdf.substring(0,
                                      pdf.lastIndexOf("%%EOF")) + "% harmless comment: /Encrypt 12 0 R\n%%EOF\n";
      case "comment-trailer" -> pdf.substring(0,
                                              pdf.lastIndexOf("%%EOF")) + "% trailer << /Encrypt 12 0 R >>\n%%EOF\n";
      case "trailer" -> "%PDF-1.7\n1 0 obj\n<</Type/Catalog/Pages 2 0 R>>\nendobj\n2 0 obj\n<</Type/Pages/Kids[]/Count 0>>\nendobj\n" +
                        "trailer\n<</Root 1 0 R/Size 8/Encrypt 7 0 R>>\n%%EOF\n";
      case "xref-stream" -> "%PDF-1.7\n1 0 obj\n<</Type/Catalog/Pages 2 0 R>>\nendobj\n2 0 obj\n<</Type/Pages/Kids[]/Count 0>>\nendobj\n" +
                            "5 0 obj\n<</Type/XRef/Size 8/W[1 2 1]/Root 1 0 R/Encrypt 7 0 R/Length 0>>\nstream\n\nendstream\nendobj\nstartxref\n0\n%%EOF\n";
      default -> null;
    };
    return changed == null ?
           null :
           changed.getBytes(StandardCharsets.ISO_8859_1);
  }

  private static final String NAME = "Müller &amp; Söhne GmbH";

  /**
   * One invoice (or report) with a declared encoding, as bytes of exactly that encoding.
   */
  private static byte[] encoded(String kind) throws IOException {
    String ubl = new String(resource("/samples/invoice-ubl.xml"),
                            StandardCharsets.UTF_8).replace("Coder's Heaven Wear GmbH",
                                                            NAME);
    String report = new String(resource("/samples/validation-report.xml"),
                               StandardCharsets.UTF_8).replace("<profile>EN16931 XRechnung (CII)</profile>",
                                                               "<profile>Prüfung &amp; Bericht</profile>");
    return switch (kind) {
      case "latin1" -> declared(ubl,
                                "ISO-8859-1").getBytes(StandardCharsets.ISO_8859_1);
      case "utf16le" -> declared(ubl,
                                 "UTF-16LE").getBytes(StandardCharsets.UTF_16LE);
      case "utf16be" -> declared(ubl,
                                 "UTF-16BE").getBytes(StandardCharsets.UTF_16BE);
      case "utf8" -> ubl.getBytes(StandardCharsets.UTF_8);
      case "unsupported" -> declared(ubl,
                                     "x-not-an-encoding").getBytes(StandardCharsets.ISO_8859_1);
      case "report-latin1" -> declared(report,
                                       "ISO-8859-1").getBytes(StandardCharsets.ISO_8859_1);
      case "report-utf16le" -> declared(report,
                                        "UTF-16LE").getBytes(StandardCharsets.UTF_16LE);
      // PDF strings: \200 and \240 are bullet and euro in PDFDocEncoding, neither is Latin-1
      case "pdf-latin1" -> pdfWith("(\\200-\\240-x.xml)",
                                   encoded("latin1"));
      case "pdf-utf16" -> pdfWith("<FEFF20AC002D2022002E0078006D006C>",
                                  encoded("utf8"));
      case "bad-utf8" -> corrupt(ubl.getBytes(StandardCharsets.UTF_8),
                                 0xff);
      case "bad-utf16" -> {
        // a lone high surrogate, little endian
        yield corrupt(declared(ubl,
                               "UTF-16LE").getBytes(StandardCharsets.UTF_16LE),
                      0x00,
                      0xd8);
      }
      case "bad-bom" -> {
        byte[] bytes = corrupt(ubl.getBytes(StandardCharsets.UTF_8),
                               0xc3,
                               0x28);
        byte[] bom = new byte[bytes.length + 3];
        bom[0] = (byte) 0xef;
        bom[1] = (byte) 0xbb;
        bom[2] = (byte) 0xbf;
        System.arraycopy(bytes,
                         0,
                         bom,
                         3,
                         bytes.length);
        yield bom;
      }
      case "fffd" -> ubl.replace(NAME,
                                 "M\ufffdller &amp; S\u00f6hne GmbH")
                        .getBytes(StandardCharsets.UTF_8);
      case "report-bad" -> corrupt(report.getBytes(StandardCharsets.UTF_8),
                                   0xff);
      case "pdf-bad" -> pdfWith("(x.xml)",
                                encoded("bad-utf8"));
      // streams: direct length, indirect length defined later, and the word endstream in the data
      case "pdf-direct" -> pdfWith("(x.xml)",
                                   endstreamInvoice(),
                                   null);
      case "pdf-indirect" -> pdfWith("(x.xml)",
                                     endstreamInvoice(),
                                     "6 0 R");
      case "pdf-binary" -> pdfWith("(x.xml)",
                                   endstreamInvoice(),
                                   "6 0 R",
                                   "a endstream b\nendstream\u0000".getBytes(StandardCharsets.ISO_8859_1));
      case "pdf-wrong-length" -> pdfWith("(x.xml)",
                                         endstreamInvoice(),
                                         "99999");
      case "pdf-no-end" -> {
        byte[] pdf = pdfWith("(x.xml)",
                             endstreamInvoice(),
                             "99999");
        String text = new String(pdf,
                                 StandardCharsets.ISO_8859_1);
        yield text.replace("endstream",
                           "endstrea_")
                  .getBytes(StandardCharsets.ISO_8859_1);
      }
      default -> null;
    };
  }

  private static byte[] endstreamInvoice() throws IOException {
    return new String(resource("/samples/invoice-ubl.xml"),
                      StandardCharsets.UTF_8).replace("Coder's Heaven Wear GmbH",
                                                      "A endstream B")
                                             .getBytes(StandardCharsets.UTF_8);
  }

  /**
   * Overwrites the bytes at the first "ller" (in the buyer name) or, in the report, after "<profile>".
   */
  private static byte[] corrupt(byte[] bytes,
                                int... replacement) {
    int at = indexOf(bytes,
                     "ller".getBytes(StandardCharsets.ISO_8859_1));
    if (at < 0) {
      at = indexOf(bytes,
                   "ller".getBytes(StandardCharsets.UTF_16LE));
    }
    if (at < 0) {
      at = indexOf(bytes,
                   "<profile>".getBytes(StandardCharsets.ISO_8859_1)) + 9;
    }
    byte[] out = bytes.clone();
    for (int i = 0; i < replacement.length; i++) {
      out[at + i] = (byte) replacement[i];
    }
    return out;
  }

  private static int indexOf(byte[] data,
                             byte[] pattern) {
    outer:
    for (int i = 0; i + pattern.length <= data.length; i++) {
      for (int j = 0; j < pattern.length; j++) {
        if (data[i + j] != pattern[j]) {
          continue outer;
        }
      }
      return i;
    }
    return -1;
  }

  private static String declared(String xml,
                                 String encoding) {
    return xml.replace("encoding=\"UTF-8\"",
                       "encoding=\"" + encoding + "\"");
  }

  /**
   * A minimal PDF with one embedded file whose file name is the given PDF string.
   */
  private static byte[] pdfWith(String fileName,
                                byte[] data) throws IOException {
    return pdfWith(fileName,
                   data,
                   null);
  }

  private static byte[] pdfWith(String fileName,
                                byte[] data,
                                String length) throws IOException {
    return pdfWith(fileName,
                   data,
                   length,
                   null);
  }

  /**
   * A PDF with the invoice as embedded file; length is null (direct, exact), "6 0 R" (an integer
   * object after the stream), or the text given. With binary, a second file follows.
   */
  private static byte[] pdfWith(String fileName,
                                byte[] data,
                                String length,
                                byte[] binary) throws IOException {
    boolean indirect = length != null && length.endsWith(" R");
    var     out      = new java.io.ByteArrayOutputStream();
    String names = binary == null ?
                   "(a) 4 0 R" :
                   "(a) 4 0 R (b) 7 0 R";
    out.write(("%PDF-1.7\n1 0 obj\n<</Type/Catalog/Pages 2 0 R/Names<</EmbeddedFiles<</Names[" + names + "]>>>>>>\nendobj\n" +
               "2 0 obj\n<</Type/Pages/Kids[]/Count 0>>\nendobj\n" +
               "4 0 obj\n<</Type/Filespec/F " + fileName + "/UF " + fileName + "/EF<</F 5 0 R>>>>\nendobj\n" +
               "5 0 obj\n<</Type/EmbeddedFile/Subtype/text#2Fxml/Length " + (length == null ?
                                                                              data.length :
                                                                              length) + ">>\nstream\n").getBytes(StandardCharsets.ISO_8859_1));
    out.write(data);
    out.write("\nendstream\nendobj\n".getBytes(StandardCharsets.ISO_8859_1));
    if (binary != null) {
      out.write(("7 0 obj\n<</Type/Filespec/F (blob.bin)/UF (blob.bin)/EF<</F 8 0 R>>>>\nendobj\n" +
                 "8 0 obj\n<</Type/EmbeddedFile/Subtype/application#2Foctet-stream/Length 9 0 R>>\nstream\n").getBytes(StandardCharsets.ISO_8859_1));
      out.write(binary);
      out.write(("\nendstream\nendobj\n9 0 obj\n" + binary.length + "\nendobj\n").getBytes(StandardCharsets.ISO_8859_1));
    }
    if (indirect) {
      out.write(("6 0 obj\n" + data.length + "\nendobj\n").getBytes(StandardCharsets.ISO_8859_1));
    }
    out.write("trailer\n<</Root 1 0 R/Size 10>>\n%%EOF\n".getBytes(StandardCharsets.ISO_8859_1));
    return out.toByteArray();
  }

  /**
   * An embedded file: its key in the name tree, its file name, the content for /UF, and the content for
   * /F, which is the same stream if null.
   */
  private record Embedded(String key,
                          String name,
                          byte[] content,
                          byte[] other) {
    static Embedded of(String name,
                       byte[] content) {
      return new Embedded(name,
                          name,
                          content,
                          null);
    }
  }

  private static byte[] invoice(String number) throws IOException {
    return new String(resource("/samples/invoice-ubl.xml"),
                      StandardCharsets.UTF_8).replace("<cbc:ID>000008.24.06</cbc:ID>",
                                                      "<cbc:ID>" + number + "</cbc:ID>")
                                             .getBytes(StandardCharsets.UTF_8);
  }

  /**
   * PDFs with several embedded files. The expected results are those of Paniolo.read for the same
   * structure, see InvoiceFilesLimitsTest of paniolo-facturx.
   */
  private static byte[] invoicesPdf(String kind) throws IOException {
    byte[] a     = invoice("INV-A");
    byte[] b     = invoice("INV-B");
    byte[] note  = "<?xml version=\"1.0\"?><!-- <Invoice> --><note/>".getBytes(StandardCharsets.UTF_8);
    byte[] order = resource("/samples/order-x.xml");
    return switch (kind) {
      case "different" -> embeddedPdf(Embedded.of("factur-x.xml",
                                                  a),
                                      Embedded.of("xrechnung.xml",
                                                  b));
      case "different-swapped" -> embeddedPdf(Embedded.of("xrechnung.xml",
                                                          b),
                                              Embedded.of("factur-x.xml",
                                                          a));
      case "same-name" -> embeddedPdf(Embedded.of("factur-x.xml",
                                                  a),
                                      Embedded.of("factur-x.xml",
                                                  b));
      case "uf-and-f" -> embeddedPdf(new Embedded("factur-x.xml",
                                                  "factur-x.xml",
                                                  a,
                                                  b));
      case "key-only" -> embeddedPdf(new Embedded("xrechnung.xml",
                                                  "data.xml",
                                                  b,
                                                  null),
                                     Embedded.of("factur-x.xml",
                                                 a));
      case "unreadable-copy" -> replaced(embeddedPdf(Embedded.of("factur-x.xml",
                                                                 a),
                                                     Embedded.of("xrechnung.xml",
                                                                 "UNREADABLE".getBytes(StandardCharsets.ISO_8859_1))),
                                         "/Length 10>>",
                                         "/Filter/DCTDecode/Length 10>>");
      case "unnamed" -> embeddedPdf(Embedded.of("a.xml",
                                                a),
                                    Embedded.of("b.xml",
                                                b));
      case "too-many" -> {
        var files = new Embedded[11];
        java.util.Arrays.fill(files,
                              Embedded.of("factur-x.xml",
                                          a));
        yield embeddedPdf(files);
      }
      case "copies" -> embeddedPdf(Embedded.of("factur-x.xml",
                                               a),
                                   Embedded.of("xrechnung.xml",
                                               a),
                                   new Embedded("ZUGFeRD-invoice.xml",
                                                "ZUGFeRD-invoice.xml",
                                                a,
                                                a.clone()));
      case "attachments" -> embeddedPdf(Embedded.of("another-invoice.xml",
                                                    b),
                                        Embedded.of("note.xml",
                                                    note),
                                        Embedded.of("factur-x.xml",
                                                    a));
      case "no-invoice" -> embeddedPdf(Embedded.of("xrechnung.xml",
                                                   note),
                                       Embedded.of("factur-x.xml",
                                                   a));
      case "order" -> embeddedPdf(Embedded.of("a.xml",
                                              a),
                                  Embedded.of("order-x.xml",
                                              order),
                                  Embedded.of("b.xml",
                                              b));
      case "damaged" -> embeddedPdf(Embedded.of("factur-x.xml",
                                                "<Invoice><broken></Invoice>".getBytes(StandardCharsets.UTF_8)),
                                    Embedded.of("another-invoice.xml",
                                                b));
      case "revision" -> revised(embeddedPdf(Embedded.of("factur-x.xml",
                                                         b)),
                                 a,
                                 false);
      case "revision-object-stream" -> revised(embeddedPdf(Embedded.of("factur-x.xml",
                                                                       b)),
                                               a,
                                               true);
      default -> null;
    };
  }

  private static byte[] replaced(byte[] pdf,
                                 String text,
                                 String replacement) {
    return new String(pdf,
                      StandardCharsets.ISO_8859_1).replace(text,
                                                           replacement)
                                                  .getBytes(StandardCharsets.ISO_8859_1);
  }

  private static void stream(java.io.ByteArrayOutputStream out,
                             int number,
                             String entries,
                             byte[] data) throws IOException {
    out.write((number + " 0 obj\n<<" + entries + "/Length " + data.length + ">>\nstream\n").getBytes(StandardCharsets.ISO_8859_1));
    out.write(data);
    out.write("\nendstream\nendobj\n".getBytes(StandardCharsets.ISO_8859_1));
  }

  private static byte[] embeddedPdf(Embedded... files) throws IOException {
    var out   = new java.io.ByteArrayOutputStream();
    var names = new StringBuilder();
    for (int i = 0; i < files.length; i++) {
      names.append("(")
           .append(files[i].key())
           .append(") ")
           .append(10 + 3 * i)
           .append(" 0 R ");
    }
    out.write(("%PDF-1.7\n1 0 obj\n<</Type/Catalog/Pages 2 0 R/Names<</EmbeddedFiles 3 0 R>>>>\nendobj\n" +
               "2 0 obj\n<</Type/Pages/Kids[]/Count 0>>\nendobj\n3 0 obj\n<</Kids[4 0 R]>>\nendobj\n" +
               "4 0 obj\n<</Names[" + names + "]>>\nendobj\n").getBytes(StandardCharsets.ISO_8859_1));
    for (int i = 0; i < files.length; i++) {
      int    number = 10 + 3 * i;
      String name   = files[i].name();
      out.write((number + " 0 obj\n<</Type/Filespec/F(" + name + ")/UF(" + name + ")/EF<</UF " + (number + 1) + " 0 R/F " + (files[i].other() == null ?
                                                                                                                             number + 1 :
                                                                                                                             number + 2) +
                 " 0 R>>>>\nendobj\n").getBytes(StandardCharsets.ISO_8859_1));
      stream(out,
             number + 1,
             "/Type/EmbeddedFile/Subtype/text#2Fxml",
             files[i].content());
      if (files[i].other() != null) {
        stream(out,
               number + 2,
               "/Type/EmbeddedFile/Subtype/text#2Fxml",
               files[i].other());
      }
    }
    out.write("trailer\n<</Root 1 0 R/Size 100>>\n%%EOF\n".getBytes(StandardCharsets.ISO_8859_1));
    return out.toByteArray();
  }

  /**
   * Appends an update that names another invoice, as programs do that save a PDF incrementally. The
   * file of the earlier revision stays in the document.
   */
  private static byte[] revised(byte[] pdf,
                                byte[] invoice,
                                boolean objectStream) throws IOException {
    var out = new java.io.ByteArrayOutputStream();
    out.write(pdf);
    String names = "<</Names[(factur-x.xml) 50 0 R]>>";
    String spec  = "<</Type/Filespec/F(factur-x.xml)/UF(factur-x.xml)/EF<</F 51 0 R/UF 51 0 R>>>>";
    if (objectStream) {
      String numbers = "4 0 50 " + (names.length() + 1) + " ";
      stream(out,
             52,
             "/Type/ObjStm/N 2/First " + numbers.length(),
             (numbers + names + " " + spec).getBytes(StandardCharsets.ISO_8859_1));
    } else {
      out.write(("4 0 obj\n" + names + "\nendobj\n50 0 obj\n" + spec + "\nendobj\n").getBytes(StandardCharsets.ISO_8859_1));
    }
    stream(out,
           51,
           "/Type/EmbeddedFile/Subtype/text#2Fxml",
           invoice);
    out.write("trailer\n<</Root 1 0 R/Size 100>>\n%%EOF\n".getBytes(StandardCharsets.ISO_8859_1));
    return out.toByteArray();
  }

  /**
   * The sample invoices with calendar values and decimals that the display must not change.
   */
  private static byte[] formats(String kind) throws IOException {
    String ubl = new String(resource("/samples/invoice-ubl.xml"),
                            StandardCharsets.UTF_8);
    String cii = new String(resource("/samples/invoice-cii.xml"),
                            StandardCharsets.UTF_8);
    String xml = switch (kind) {
      // 30 February, and year 26: shown as written, not as 2 March 2026 or 1 January 1926
      case "invalid-dates" -> ubl.replace("<cbc:IssueDate>2024-08-28</cbc:IssueDate>",
                                         "<cbc:IssueDate>2026-02-30</cbc:IssueDate>")
                                 .replace("<cbc:DueDate>2024-09-27</cbc:DueDate>",
                                          "<cbc:DueDate>0026-01-01</cbc:DueDate>");
      case "leap-day" -> ubl.replace("<cbc:IssueDate>2024-08-28</cbc:IssueDate>",
                                     "<cbc:IssueDate>2028-02-29</cbc:IssueDate>")
                            .replace("<cbc:DueDate>2024-09-27</cbc:DueDate>",
                                     "<cbc:DueDate>2027-02-29</cbc:DueDate>");
      case "cii-204" -> cii.replaceFirst("<udt:DateTimeString format=\"102\">20240828</udt:DateTimeString>",
                                         "<udt:DateTimeString format=\"204\">20261114153045</udt:DateTimeString>");
      case "cii-203" -> cii.replaceFirst("<udt:DateTimeString format=\"102\">20240828</udt:DateTimeString>",
                                         "<udt:DateTimeString format=\"203\">202611141530</udt:DateTimeString>");
      case "cii-bad-hour" -> cii.replaceFirst("<udt:DateTimeString format=\"102\">20240828</udt:DateTimeString>",
                                              "<udt:DateTimeString format=\"204\">20261114253045</udt:DateTimeString>");
      case "terms-n", "terms-nt", "terms-tn", "terms-nd", "terms-dn", "terms-t", "terms-d", "terms-nl", "terms-tnl" -> paymentTerms(kind.substring(6));
      case "effective-net-price" -> new String(resource("/samples/invoice-extended-display.xml"),
                                               StandardCharsets.UTF_8).replaceFirst("(</ram:UltimateCustomerOrderReferencedDocument>)(\\s*</ram:SpecifiedLineTradeAgreement>)",
                                                                                    "$1<ram:EffectiveNetProductTradePrice><ram:ChargeAmount>47.25</ram:ChargeAmount>"
                                                                                    + "<ram:BasisQuantity unitCode=\"H87\">10</ram:BasisQuantity></ram:EffectiveNetProductTradePrice>$2");
      case "price-groups" -> new String(resource("/samples/invoice-extended-display.xml"),
                                        StandardCharsets.UTF_8).replaceFirst("<ram:GrossPriceProductTradePrice>",
                                                                             "<ram:GrossPriceProductTradePrice><ram:TypeCode>AAL</ram:TypeCode><ram:ChargeAmount>120.00</ram:ChargeAmount></ram:GrossPriceProductTradePrice>"
                                                                             + "<ram:GrossPriceProductTradePrice>")
                                                               .replaceFirst("(</ram:NetPriceProductTradePrice>)",
                                                                             "$1<ram:NetPriceProductTradePrice><ram:TypeCode>AAK</ram:TypeCode><ram:ChargeAmount>95.00</ram:ChargeAmount>"
                                                                             + "<ram:IncludedTradeTax><ram:TypeCode>VAT</ram:TypeCode><ram:GrandTotalAmount>113.05</ram:GrandTotalAmount></ram:IncludedTradeTax></ram:NetPriceProductTradePrice>");
      case "indicators-numeric" -> display("1");
      case "indicators-zero" -> display("0");
      case "indicators-bad" -> display("TRUE");
      case "charge-numeric" -> charge("1");
      case "charge-bad" -> charge("yes");
      case "sublines-ubl" -> {
        String sub = "<cac:SubInvoiceLine><cbc:ID>X</cbc:ID><cbc:LineExtensionAmount currencyID=\"EUR\">1.00</cbc:LineExtensionAmount>" +
                     "<cac:Item><cbc:Name>Sub %s</cbc:Name></cac:Item>%s</cac:SubInvoiceLine>";
        String nested = sub.formatted("2.1",
                                      "");
        yield ubl.replaceFirst("</cac:InvoiceLine>",
                               Matcher.quoteReplacement(sub.formatted("1",
                                                                      "") + sub.formatted("2",
                                                                                          nested) + "</cac:InvoiceLine>"));
      }
      case "sublines-report" -> """
          <report xmlns="urn:io:github:nalukit:paniolo:validation-report:1" created="2026-11-14T10:00:00Z" generator="test">
            <profile>test</profile>
            <summary errors="3" fatals="0" infos="0" valid="false" warnings="0"/>
            <stage name="SCHEMATRON" valid="false">
              <message location="/Invoice/InvoiceLine[1]/SubInvoiceLine[2]/Item[1]" rule="X-SUB" severity="ERROR">finding of the second sub-line</message>
              <message location="/Q{urn:x}Invoice[1]/Q{urn:y}InvoiceLine[1]/Q{urn:y}SubInvoiceLine[2]/Q{urn:y}SubInvoiceLine[1]" rule="X-SUBSUB" severity="ERROR">finding of the nested sub-line</message>
              <message location="/Invoice/InvoiceLine[2]" rule="X-TOP" severity="ERROR">finding of the second line</message>
            </stage>
          </report>
          """;
      case "hierarchy-ok" -> subLines();
      case "hierarchy-self" -> subLines().replaceFirst("<ram:ParentLineID>1</ram:ParentLineID>",
                                                       "<ram:ParentLineID>2</ram:ParentLineID>");
      case "hierarchy-cycle" -> subLines().replaceFirst("<ram:LineID>1</ram:LineID>",
                                                        "<ram:LineID>1</ram:LineID><ram:ParentLineID>2</ram:ParentLineID>");
      case "hierarchy-missing" -> subLines().replaceFirst("<ram:ParentLineID>1</ram:ParentLineID>",
                                                          "<ram:ParentLineID>99</ram:ParentLineID>");
      case "hierarchy-ambiguous" -> subLines().replaceFirst("<ram:LineID>4</ram:LineID>",
                                                            "<ram:LineID>1</ram:LineID>");
      case "decimals" -> ubl.replace("<cbc:PriceAmount currencyID=\"EUR\">46.0000</cbc:PriceAmount>",
                                     "<cbc:PriceAmount currencyID=\"EUR\">46.000000000000000000000001</cbc:PriceAmount>")
                            .replace("<cbc:InvoicedQuantity unitCode=\"HUR\">8.0000</cbc:InvoicedQuantity>",
                                     "<cbc:InvoicedQuantity unitCode=\"HUR\">8.123456789012345678901234</cbc:InvoicedQuantity>")
                            .replace("<cbc:PriceAmount currencyID=\"EUR\">125.0000</cbc:PriceAmount>",
                                     "<cbc:PriceAmount currencyID=\"EUR\">12345678901234567890123.45</cbc:PriceAmount>");
      default -> null;
    };
    return xml == null ?
           null :
           xml.getBytes(StandardCharsets.UTF_8);
  }

  /**
   * The UBL sample with the given type code; the credit note codes get the UBL CreditNote document.
   */
  private static byte[] ublWithTypeCode(String code) throws IOException {
    String xml = new String(resource("/samples/invoice-ubl.xml"),
                            StandardCharsets.UTF_8);
    if (!code.equals("380")) {
      xml = xml.replace("Invoice-2",
                        "CreditNote-2")
               .replace("<Invoice ",
                        "<CreditNote ")
               .replace("</Invoice>",
                        "</CreditNote>")
               .replace("cac:InvoiceLine",
                        "cac:CreditNoteLine")
               .replace("cbc:InvoicedQuantity",
                        "cbc:CreditedQuantity")
               .replace("cbc:InvoiceTypeCode",
                        "cbc:CreditNoteTypeCode");
    }
    return xml.replaceFirst("(TypeCode>)380(</)",
                            "$1" + code + "$2")
              .getBytes(StandardCharsets.UTF_8);
  }

  /**
   * The CII or UBL sample with BT-8; the path is "cii/5" (UNTDID 2475) or "ubl/3" (UNTDID 2005).
   */
  private static byte[] withTaxPointCode(String path) throws IOException {
    String[] parts = path.split("/");
    String xml;
    if (parts[0].equals("cii")) {
      xml = new String(resource("/samples/invoice-cii.xml"),
                       StandardCharsets.UTF_8);
      int settlement = xml.indexOf("<ram:ApplicableHeaderTradeSettlement>");
      String tax = "<ram:ApplicableTradeTax>";
      int at = xml.indexOf(tax, settlement) + tax.length();
      xml = xml.substring(0, at) + "<ram:DueDateTypeCode>" + parts[1] + "</ram:DueDateTypeCode>" + xml.substring(at);
    } else {
      xml = new String(resource("/samples/invoice-ubl.xml"),
                       StandardCharsets.UTF_8);
      String period = "<cac:InvoicePeriod>";
      int at = xml.indexOf(period) + period.length();
      xml = xml.substring(0, at) + "<cbc:DescriptionCode>" + parts[1] + "</cbc:DescriptionCode>" + xml.substring(at);
    }
    return xml.getBytes(StandardCharsets.UTF_8);
  }

  private static String subLines() throws IOException {
    return new String(resource("/samples/invoice-extended-sub-lines.xml"),
                      StandardCharsets.UTF_8);
  }

  private static String charge(String value) throws IOException {
    return new String(resource("/samples/invoice-extended-display.xml"),
                      StandardCharsets.UTF_8).replaceFirst("(<ram:ChargeIndicator>\\s*<udt:Indicator>)false(</udt:Indicator>)",
                                                           "$1" + value + "$2");
  }

  /**
   * The payment terms of the EXTENDED sample in the order of the letters: (n)et term, (l)ater net term,
   * (t)ext, and cash (d)iscount.
   */
  private static String paymentTerms(String order) throws IOException {
    String due   = "<ram:DueDateDateTime><udt:DateTimeString format=\"102\">%s</udt:DateTimeString></ram:DueDateDateTime>";
    var    terms = new StringBuilder();
    for (char kind : order.toCharArray()) {
      terms.append("<ram:SpecifiedTradePaymentTerms>")
           .append(switch (kind) {
             case 'n' -> "<ram:Description>net</ram:Description>" + due.formatted("20250224");
             case 'l' -> "<ram:Description>later</ram:Description>" + due.formatted("20250303");
             case 't' -> "<ram:Description>text</ram:Description>";
             default -> "<ram:Description>discount</ram:Description><ram:ApplicableTradePaymentDiscountTerms><ram:BasisDateTime>" +
                        "<udt:DateTimeString format=\"102\">20250109</udt:DateTimeString></ram:BasisDateTime>" +
                        "<ram:CalculationPercent>3.00</ram:CalculationPercent></ram:ApplicableTradePaymentDiscountTerms>";
           })
           .append("</ram:SpecifiedTradePaymentTerms>");
    }
    return new String(resource("/samples/invoice-extended-display.xml"),
                      StandardCharsets.UTF_8).replaceFirst("(?s)<ram:SpecifiedTradePaymentTerms>.*</ram:SpecifiedTradePaymentTerms>",
                                                           Matcher.quoteReplacement(terms.toString()));
  }

  private static String display(String value) throws IOException {
    return new String(resource("/samples/invoice-extended-display.xml"),
                      StandardCharsets.UTF_8).replace("<udt:Indicator>true</udt:Indicator>",
                                                      "<udt:Indicator>" + value + "</udt:Indicator>");
  }

  private static byte[] zlib(byte[] input) {
    var deflater = new Deflater(Deflater.BEST_COMPRESSION);
    deflater.setInput(input);
    deflater.finish();
    var out    = new java.io.ByteArrayOutputStream();
    var buffer = new byte[8192];
    while (!deflater.finished()) {
      out.write(buffer,
                0,
                deflater.deflate(buffer));
    }
    deflater.end();
    return out.toByteArray();
  }

  /**
   * A small PDF whose Flate streams inflate to a given size. Kinds: {@code single/N} one embedded file of
   * N bytes; {@code multi/N/K} K embedded files of N bytes each; {@code objstm/N} an object stream of N
   * bytes; {@code chain/N} an embedded file with two Flate filters whose first stage inflates to N bytes
   * (trailing bytes after the inner zlib stream) and whose final result is tiny.
   */
  private static byte[] budgetPdf(String kind) {
    String[] part = kind.split("/");
    int      size = Integer.parseInt(part[1]);
    var      out  = new java.io.ByteArrayOutputStream();
    var      text = (java.util.function.Consumer<String>) value -> out.writeBytes(value.getBytes(StandardCharsets.ISO_8859_1));
    text.accept("%PDF-1.7\n1 0 obj\n<< /Type /Catalog >>\nendobj\n");
    int count = switch (part[0]) {
      case "multi" -> Integer.parseInt(part[2]);
      case "single", "objstm", "chain" -> 1;
      default -> -1;
    };
    if (count < 0) {
      return null;
    }
    for (int i = 0; i < count; i++) {
      byte[] data;
      String dictionary;
      switch (part[0]) {
        case "objstm" -> {
          data       = zlib(new byte[size]);
          dictionary = "/Type /ObjStm /N 1 /First 4 /Filter /FlateDecode";
        }
        case "chain" -> {
          byte[] inner = zlib("tiny".getBytes(StandardCharsets.ISO_8859_1));
          byte[] wide  = new byte[size];
          System.arraycopy(inner,
                           0,
                           wide,
                           0,
                           inner.length);
          data       = zlib(wide);
          dictionary = "/Type /EmbeddedFile /Filter [/FlateDecode /FlateDecode]";
        }
        default -> {
          data       = zlib(new byte[size]);
          dictionary = "/Type /EmbeddedFile /Filter /FlateDecode";
        }
      }
      text.accept((i + 2) + " 0 obj\n<< " + dictionary + " /Length " + data.length + " >>\nstream\n");
      out.writeBytes(data);
      text.accept("\nendstream\nendobj\n");
    }
    text.accept("trailer\n<< /Root 1 0 R >>\n%%EOF\n");
    return out.toByteArray();
  }

  /**
   * A document of an unusual structure or extent.
   */
  private static byte[] work(String kind) throws IOException {
    String objects = switch (kind) {
      // a negative length
      case "length" -> {
        String first  = "1 0 obj\n<</Length 1>>\nstream\nx";
        String second = "\nendstream\nendobj\n2 0 obj\n<</Length -LEN>>\nstream\n";
        yield first + second.replace("LEN",
                                     String.valueOf(second.length() - 1)) + "y\nendstream\nendobj\n";
      }
      case "digits" -> "1".repeat(1_000_000);
      case "integers" -> "1 0 obj\n<</Length 3 0 R>>\nstream\nx\nendstream\nendobj\n" + "1".repeat(1_000_000);
      case "trailers" -> "trailer ".repeat(200_000);
      case "strings" -> "1 0 obj (".repeat(100_000);
      case "count" -> objectStream("1000000000000",
                                   "9 0 ",
                                   "null");
      case "offsets" -> {
        var numbers = new StringBuilder();
        for (int i = 10; i < 50_010; i++) {
          numbers.append(i)
                 .append(" 0 ");
        }
        yield objectStream("50000",
                           numbers.toString(),
                           "(" + "x".repeat(500_000) + ")");
      }
      default -> null;
    };
    if (kind.equals("hex")) {
      // no trailer, because its end would end the first text as well
      return ("%PDF-1.7\n" + "1 0 obj <".repeat(100_000)).getBytes(StandardCharsets.ISO_8859_1);
    }
    if (objects != null) {
      return ("%PDF-1.7\n" + objects + "\ntrailer\n<</Root 1 0 R>>\n%%EOF\n").getBytes(StandardCharsets.ISO_8859_1);
    }
    if (kind.startsWith("number")) {
      String number = switch (kind) {
        case "number-fraction" -> "1." + "0".repeat(300_000) + "1";
        case "number-integer" -> "9".repeat(300_000);
        // the longest number that is still formatted
        default -> "1" + "0".repeat(59) + ".55";
      };
      return new String(resource("/samples/invoice-ubl.xml"),
                        StandardCharsets.UTF_8).replaceFirst("(<cbc:PayableAmount[^>]*>)[^<]*",
                                                             "$1" + number)
                                               .getBytes(StandardCharsets.UTF_8);
    }
    // a chain of lines, each below the one before it
    int    levels = Integer.parseInt(kind.substring(6));
    String xml    = subLines();
    int    start  = xml.indexOf("<ram:IncludedSupplyChainTradeLineItem>");
    int    end    = xml.indexOf("</ram:IncludedSupplyChainTradeLineItem>") + "</ram:IncludedSupplyChainTradeLineItem>".length();
    int    rest   = xml.lastIndexOf("</ram:IncludedSupplyChainTradeLineItem>") + "</ram:IncludedSupplyChainTradeLineItem>".length();
    String line   = xml.substring(start,
                                  end);
    var    lines  = new StringBuilder();
    for (int i = 1; i <= levels; i++) {
      lines.append(line.replaceFirst("<ram:LineID>[^<]*</ram:LineID>",
                                     "<ram:LineID>L" + i + "</ram:LineID>" + (i == 1 ?
                                                                              "" :
                                                                              "<ram:ParentLineID>L" + (i - 1) + "</ram:ParentLineID>")));
    }
    return (xml.substring(0,
                          start) + lines + xml.substring(rest)).getBytes(StandardCharsets.UTF_8);
  }

  private static String objectStream(String count,
                                     String numbers,
                                     String content) {
    byte[] data = zlib((numbers + content).getBytes(StandardCharsets.ISO_8859_1));
    return "1 0 obj\n<</Type/ObjStm/N " + count + "/First " + numbers.length() + "/Filter/FlateDecode/Length " + data.length +
           ">>\nstream\n" + new String(data,
                                      StandardCharsets.ISO_8859_1) + "\nendstream\nendobj\n";
  }

  private static byte[] bad(String kind) {
    return switch (kind) {
      case "empty" -> new byte[0];
      case "notxml" -> "this is <not xml".getBytes(StandardCharsets.UTF_8);
      case "unknown" -> "<foo><bar/></foo>".getBytes(StandardCharsets.UTF_8);
      case "pdf" -> "%PDF-1.4\n1 0 obj\n<< /Type /Catalog >>\nendobj\ntrailer\n<< /Root 1 0 R >>\n%%EOF\n".getBytes(StandardCharsets.UTF_8);
      default -> null;
    };
  }

  private String load(String sample) {
    return (String) page.evaluate("url => window.loadUrl(url)",
                                  base + "/samples/" + sample);
  }

  private String viewerText() {
    return (String) page.evaluate("() => document.getElementById('v').shadowRoot.textContent");
  }

  private void assertNoProblems() {
    assertEquals(List.of(),
                 problems);
  }

  @Test
  void loadsUblCiiAndPdfWithTheRealParser() {
    var expected = Map.of("invoice-ubl.xml",
                          "Coder's Heaven Wear GmbH",
                          "invoice-cii.xml",
                          "Test Mandant 03 - 01",
                          "invoice-facturx.pdf",
                          "");
    for (var sample : expected.keySet()) {
      assertEquals("ok",
                   load(sample),
                   sample);
      assertFalse(((String) page.evaluate("() => document.getElementById('v').model.number || ''")).isBlank(),
                  sample);
      long lines = ((Number) page.evaluate("() => document.getElementById('v').model.lines.length")).longValue();
      assertTrue(lines > 0,
                 sample + " has lines");
      assertTrue(page.locator("paniolo-viewer [role=tab]")
                     .count() >= 3,
                 sample);
      String number = (String) page.evaluate("() => document.getElementById('v').model.number");
      assertTrue(viewerText().contains(number),
                 sample + " shows its number " + number);
    }
    assertTrue(viewerText().length() > 100);
    assertTrue(((Boolean) page.evaluate("() => window.events.filter(e => e.startsWith('load:')).length === 3")));
    assertNoProblems();
  }

  @Test
  void ciiCreditNoteTypeCodesAreCreditNotesLikeTheCoreModel() {
    for (var code : List.of("261", "262", "381", "396", "502", "503", "380")) {
      boolean credit = !code.equals("380");
      assertEquals("ok",
                   page.evaluate("url => window.loadUrl(url)",
                                 "/typecode/" + code),
                   code);
      assertEquals(credit ? "creditNote" : "invoice",
                   page.evaluate("() => document.getElementById('v').model.kind"),
                   code);
    }
    assertNoProblems();
  }

  /**
   * Seven type codes x CII and UBL x German, English and French: the kind of document and the
   * title shown in the header agree between the syntaxes.
   */
  @Test
  void typeCodeMatrixShowsTheSameDocumentKindInBothSyntaxesAndAllLanguages() {
    var codes = List.of("261", "262", "381", "396", "502", "503", "380");
    var titles = Map.of("de", List.of("Gutschrift", "Rechnung"),
                        "en", List.of("Credit note", "Invoice"),
                        "fr", List.of("Avoir", "Facture"));
    int cases = 0;
    for (var syntax : List.of("typecode", "typecode-ubl")) {
      for (var lang : List.of("de", "en", "fr")) {
        page.evaluate("l => document.getElementById('v').setAttribute('lang', l)",
                      lang);
        for (var code : codes) {
          boolean credit = !code.equals("380");
          String label = syntax + "/" + code + "/" + lang;
          assertEquals("ok",
                       page.evaluate("url => window.loadUrl(url)",
                                     "/" + syntax + "/" + code),
                       label);
          assertEquals(credit ? "creditNote" : "invoice",
                       page.evaluate("() => document.getElementById('v').model.kind"),
                       label);
          String eyebrow = (String) page.evaluate("() => document.getElementById('v').shadowRoot.querySelector('.eyebrow').textContent");
          assertTrue(eyebrow.strip()
                            .startsWith(titles.get(lang)
                                              .get(credit ? 0 : 1)),
                     label + ": " + eyebrow);
          cases++;
        }
      }
    }
    assertEquals(42,
                 cases);
    assertNoProblems();
  }

  /**
   * BT-8 is UNTDID 2475 in CII (5, 29, 72) and UNTDID 2005 in UBL (3, 35, 432): both syntaxes show
   * the same meaning in every language, and the raw CII code is never labelled with the 2005 list.
   */
  @Test
  void showsTheTaxPointBasisOfBt8InBothSyntaxesAndAllLanguages() {
    var labels = Map.of("de", List.of("Steuerzeitpunkt", "Rechnungsdatum", "Lieferdatum", "Zahlungsdatum"),
                        "en", List.of("Tax point basis", "Invoice date", "Delivery date", "Payment date"),
                        "fr", List.of("Exigibilité de la TVA", "Date de facture", "Date de livraison", "Date de paiement"));
    var cases = List.of(List.of("cii/5", "3", "1"), List.of("cii/29", "35", "2"), List.of("cii/72", "432", "3"),
                        List.of("ubl/3", "3", "1"), List.of("ubl/35", "35", "2"), List.of("ubl/432", "432", "3"));
    int checked = 0;
    for (var language : List.of("de", "en", "fr")) {
      page.evaluate("l => document.getElementById('v').setAttribute('lang', l)",
                    language);
      for (var c : cases) {
        assertEquals("ok",
                     page.evaluate("url => window.loadUrl(url)",
                                   "/bt8/" + c.get(0)),
                     c.get(0));
        assertEquals(c.get(1),
                     page.evaluate("() => document.getElementById('v').model.taxPointCode"),
                     c.get(0));
        String text = viewerText();
        var words = labels.get(language);
        assertTrue(text.contains(words.get(0)),
                   language + " " + c.get(0) + " label");
        assertTrue(text.contains(words.get(Integer.parseInt(c.get(2)))),
                   language + " " + c.get(0) + " meaning");
        checked++;
      }
    }
    assertEquals(18,
                 checked);
    assertNoProblems();
  }

  @Test
  void showsNoTaxPointBasisWithoutBt8() {
    assertEquals("ok",
                 load("invoice-cii.xml"));
    assertFalse(viewerText().contains("Steuerzeitpunkt"));
    assertNoProblems();
  }

  @Test
  void showsSubLinesAndTheirHierarchy() {
    assertEquals("ok",
                 load("invoice-extended-sub-lines.xml"));
    page.locator("paniolo-viewer [role=tab][data-tab=lines]")
        .click();
    long rows = ((Number) page.evaluate("() => document.getElementById('v').shadowRoot.querySelectorAll('#panel-lines tbody tr, #panel-lines .card').length")).longValue();
    long lines = ((Number) page.evaluate("() => document.getElementById('v').model.lines.length")).longValue();
    assertTrue(lines > 1,
               "lines " + lines);
    assertTrue(rows >= lines,
               "rows " + rows + " for " + lines + " lines");
    assertTrue(((Boolean) page.evaluate("() => document.getElementById('v').model.lines.some(l => l.parentId || l.parent || (l.subLines && l.subLines.length) || l.depth > 0 || l.level > 0)")),
               "a line states its place in the hierarchy");
    assertNoProblems();
  }

  @Test
  void showsAttachmentsOfThePdfAndOfTheXml() {
    assertEquals("ok",
                 load("invoice-facturx.pdf"));
    long attachments = ((Number) page.evaluate("() => document.getElementById('v').model.attachments.length")).longValue();
    assertTrue(attachments >= 1,
               "attachments " + attachments);
    page.locator("paniolo-viewer [role=tab][data-tab=attachments]")
        .click();
    assertTrue(page.locator("paniolo-viewer #panel-attachments")
                   .isVisible());
    assertFalse(page.locator("paniolo-viewer #panel-attachments")
                    .innerText()
                    .isBlank());
    assertNoProblems();
  }

  @Test
  void showsTheValidationReport() {
    assertEquals("ok",
                 page.evaluate("([a, b]) => window.loadUrl(a, b)",
                               List.of(base + "/samples/invoice-invalid-cii.xml",
                                       base + "/samples/validation-report.xml")));
    // The sample states the digest of its invoice; loadUrl does not vouch for its source.
    assertEquals("document|false||Prüfbericht separat geladen|neutral",
                 page.evaluate("() => window.shownReport(document.getElementById('v'))"));
    page.locator("paniolo-viewer [role=tab][data-tab=validation]")
        .click();
    String panel = page.locator("paniolo-viewer #panel-validation")
                       .innerText();
    assertTrue(panel.contains("SCHEMATRON") || panel.toLowerCase()
                                                  .contains("schematron") || panel.contains("BR-"),
               panel);
    // The report of the sample states 19 findings in its stages; the tab counts them.
    long findings = ((Number) page.evaluate("() => document.getElementById('v').report.stages.reduce((n, s) => n + s.messages.length, 0)")).longValue();
    assertEquals(19,
                 findings);
    assertEquals(Boolean.FALSE,
                 page.evaluate("() => document.getElementById('v').report.valid"));
    assertTrue(page.locator("paniolo-viewer [role=tab][data-tab=validation]")
                   .innerText()
                   .contains("19"));
    assertNoProblems();
  }

  @Test
  void switchesTheLanguage() {
    assertEquals("ok",
                 load("invoice-ubl.xml"));
    var tabs = page.locator("paniolo-viewer [role=tab][data-tab=lines]");
    assertEquals("Positionen",
                 tabs.innerText()
                     .replaceAll("\\d+$",
                                 "")
                     .strip());
    page.evaluate("() => document.getElementById('v').setAttribute('lang', 'en')");
    assertTrue(tabs.innerText()
                   .startsWith("Lines"),
               tabs.innerText());
    page.evaluate("() => document.getElementById('v').setAttribute('lang', 'fr')");
    assertFalse(tabs.innerText()
                    .startsWith("Lines") || tabs.innerText()
                                                .startsWith("Positionen"),
                tabs.innerText());
    page.evaluate("() => document.getElementById('v').setAttribute('lang', 'de')");
    assertTrue(tabs.innerText()
                   .startsWith("Positionen"));
    assertNoProblems();
  }

  @Test
  void rendersUntrustedTextAsText() {
    assertEquals("ok",
                 load("xss.xml"));
    page.locator("paniolo-viewer [role=tab][data-tab=lines]")
        .click();
    page.waitForTimeout(200);
    assertTrue(viewerText().contains("<img src=x onerror=\"window.__xss=1\">Evil & Co"),
               "the seller name is shown as text");
    assertTrue(viewerText().contains("<script>window.__xss=2</script>"),
               "the item name is shown as text");
    assertEquals(0,
                 ((Number) page.evaluate("() => document.getElementById('v').shadowRoot.querySelectorAll('img[src=x], script').length")).intValue());
    assertEquals(Boolean.TRUE,
                 page.evaluate("() => typeof window.__xss === 'undefined'"));
    assertNoProblems();
  }

  private String shown(String kind) {
    assertEquals("ok",
                 page.evaluate("url => window.loadUrl(url)",
                               "/formats/" + kind));
    return (String) page.evaluate("() => document.getElementById('v').shadowRoot.textContent");
  }

  @Test
  void showsCalendarValuesAsWrittenWhenTheyDoNotExist() {
    String text = shown("invalid-dates");
    assertTrue(text.contains("2026-02-30"),
               "30 February stays as written");
    assertFalse(text.contains("02.03.2026") || text.contains("2. März 2026"),
                "no shift to March");
    assertTrue(text.contains("0026-01-01"),
               "year 26 stays as written");
    assertFalse(text.contains("1926"),
                "no shift to 1926");
    assertNoProblems();
  }

  @Test
  void formatsRealLeapDaysAndRejectsTheNonLeapOne() {
    String text = shown("leap-day");
    assertTrue(text.contains("29.02.2028") || text.contains("29. Feb. 2028"),
               "29 February 2028 exists");
    assertTrue(text.contains("2027-02-29"),
               "29 February 2027 does not exist and stays as written");
    assertNoProblems();
  }

  @Test
  void readsAndFormatsTheDateTimeFormats203And204() {
    String withSeconds = shown("cii-204");
    assertTrue(withSeconds.contains("14.11.2026") && withSeconds.contains("15:30:45"),
               "format 204 with seconds");
    String withoutSeconds = shown("cii-203");
    assertTrue(withoutSeconds.contains("14.11.2026") && withoutSeconds.contains("15:30") && !withoutSeconds.contains("15:30:"),
               "format 203");
    String bad = shown("cii-bad-hour");
    assertTrue(bad.contains("2026-11-14T25:30:45"),
               "hour 25 stays as written");
    assertNoProblems();
  }

  @Test
  void keepsEveryDigitOfLongDecimals() {
    String text = shown("decimals");
    assertTrue(text.contains("46,000000000000000000000001"),
               "price with 24 decimals");
    assertTrue(text.contains("8,123456789012345678901234"),
               "quantity with 24 decimals");
    assertTrue(text.contains("12.345.678.901.234.567.890.123,45"),
               "large integer part");
    assertNoProblems();
  }

  @Test
  void showsTheOldAndNewPriceGroupsAndKeepsTheAppliedPrices() {
    String shown = shown("price-groups");
    assertTrue(shown.contains("Alter Bruttopreis") && shown.contains("120,00"),
               "old gross price");
    assertTrue(shown.contains("Neuer Nettopreis") && shown.contains("113,05"),
               "new net price with price including VAT");
    assertEquals("100.00",
                 page.evaluate("() => document.getElementById('v').model.lines.find(l => l.priceVariants).netPrice"));
    assertEquals("110.00",
                 page.evaluate("() => document.getElementById('v').model.lines.find(l => l.priceVariants).grossPrice"));
    assertNoProblems();
  }

  /**
   * The due date does not depend on the order of the payment terms, as in the Java reader.
   */
  @Test
  void showsTheOnlyDueDateInEveryOrderOfThePaymentTerms() {
    var expected = Map.of("n",
                          "2025-02-24|net|",
                          "nt",
                          "2025-02-24|net|text",
                          "tn",
                          "2025-02-24|net|text",
                          "nd",
                          "2025-02-24|net|discount",
                          "dn",
                          "2025-02-24|net|discount",
                          "t",
                          "|text|",
                          "d",
                          "||discount",
                          "nl",
                          "2025-02-24|net|later",
                          "tnl",
                          "|text|net,later");
    expected.forEach((order, view) -> {
      shown("terms-" + order);
      assertEquals(view,
                   page.evaluate("""
                       () => {
                         const m = document.getElementById('v').model;
                         return [m.dueDate, m.payment.terms, (m.payment.additionalTerms || []).map(t => t.description).join()].join('|');
                       }"""),
                   order);
    });
    assertNoProblems();
  }

  /**
   * A line break of the template before a closing parenthesis would be shown as a space, "(58 )".
   */
  @Test
  void codesInParenthesesHaveNoSpaceBeforeTheClosingOne() {
    assertEquals("ok",
                 load("invoice-facturx.pdf"));
    assertCodes("(380)",
                "(58)",
                "(S)",
                "(" + page.evaluate("() => document.getElementById('v').model.xmlFileName") + ")");
    page.evaluate("""
        async url => {
          const xml = await (await fetch(url)).text();
          const allowance = '<cac:AllowanceCharge><cbc:ChargeIndicator>false</cbc:ChargeIndicator>' +
            '<cbc:AllowanceChargeReasonCode>95</cbc:AllowanceChargeReasonCode>' +
            '<cbc:AllowanceChargeReason>Rabatt</cbc:AllowanceChargeReason>' +
            '<cbc:Amount currencyID="EUR">1.00</cbc:Amount></cac:AllowanceCharge>';
          await document.getElementById('v').load(xml.replace('<cac:TaxTotal>', allowance + '<cac:TaxTotal>'));
        }""",
                  base + "/samples/invoice-ubl.xml");
    assertCodes("(95)");
    assertNoProblems();
  }

  private void assertCodes(String... codes) {
    @SuppressWarnings("unchecked")
    var shown = (List<String>) page.evaluate("""
        () => [...document.getElementById('v').shadowRoot.querySelectorAll('.muted')].map(e => e.textContent)""");
    for (String code : codes) {
      assertTrue(shown.contains(code),
                 code + " in " + shown);
    }
    assertEquals(List.of(),
                 shown.stream()
                      .filter(text -> text.matches("(?s).*\\s\\).*"))
                      .toList());
  }

  @Test
  void showsTheEffectiveNetPriceOfALineOfRelease110() {
    String shown = shown("effective-net-price");
    assertTrue(shown.contains("Effektiver Nettopreis"),
               "label of the effective net price");
    assertTrue(shown.contains("47,25") && shown.contains("/ 10"),
               "price and base quantity");
    assertEquals("47.25",
                 page.evaluate("() => document.getElementById('v').model.lines.find(l => l.effectiveNetPrice).effectiveNetPrice"));
    assertEquals("10",
                 page.evaluate("() => document.getElementById('v').model.lines.find(l => l.effectiveNetPrice).effectiveNetBaseQuantity"));
    assertNoProblems();
  }

  @Test
  void numericIndicatorsKeepTheirMeaningAndOtherTextsAreRefused() {
    String shown = shown("indicators-numeric");
    assertTrue(((Boolean) page.evaluate("() => document.getElementById('v').model.testDocument === true && document.getElementById('v').model.copy === true")),
               "1 is true for the test and the copy indicator");
    assertTrue(shown.contains("Testdokument") && shown.contains("Kopie"),
               "the warnings stay visible in the viewer");
    assertEquals("ok",
                 page.evaluate("url => window.loadUrl(url)",
                               "/formats/indicators-zero"));
    assertTrue(((Boolean) page.evaluate("() => document.getElementById('v').model.testDocument === false && document.getElementById('v').model.copy === false")),
               "0 is false");
    assertEquals("error:invalidBoolean",
                 page.evaluate("url => window.loadUrl(url)",
                               "/formats/indicators-bad"));
    assertEquals("ok",
                 page.evaluate("url => window.loadUrl(url)",
                               "/formats/charge-numeric"));
    assertTrue(((Boolean) page.evaluate("() => JSON.stringify(document.getElementById('v').model).includes('\"charge\":true')")),
               "1 is a charge");
    assertEquals("error:invalidBoolean",
                 page.evaluate("url => window.loadUrl(url)",
                               "/formats/charge-bad"));
  }

  @Test
  void aDocumentReadsTheSameFromTextBytesBlobAndResponse() {
    for (String kind : new String[] { "latin1", "utf16le", "utf16be", "utf8" }) {
      assertEquals("true,true,true,true",
                   page.evaluate("""
                                 async url => {
                                   const v = document.getElementById('v');
                                   const wanted = 'M\\u00fcller & S\\u00f6hne GmbH';
                                   const has = () => JSON.stringify(v.model).includes(wanted);
                                   const bytes = await window.fetchBytes(url);
                                   const seen = [];
                                   await v.load(bytes);
                                   seen.push(has());
                                   await v.load(new Blob([bytes]));
                                   seen.push(has());
                                   await v.load(bytes.buffer.slice(0));
                                   seen.push(has());
                                   await v.load(await fetch(url));
                                   seen.push(has());
                                   return seen.join();
                                 }
                                 """,
                                 base + "/enc/" + kind),
                   kind);
    }
    // text that is decoded already is not read again by its declaration
    assertEquals(Boolean.TRUE,
                 page.evaluate("""
                               async url => {
                                 const v = document.getElementById('v');
                                 const text = new TextDecoder('iso-8859-1').decode(await window.fetchBytes(url));
                                 await v.load(text);
                                 return JSON.stringify(v.model).includes('M\\u00fcller & S\\u00f6hne GmbH');
                               }
                               """,
                               base + "/enc/latin1"));
    assertNoProblems();
  }

  @Test
  void anUnsupportedEncodingIsRefusedAndReportsAndPdfXmlUseTheirDeclaration() {
    assertEquals("error:xml",
                 page.evaluate("url => window.loadUrl(url)",
                               base + "/enc/unsupported"));
    for (String kind : new String[] { "report-latin1", "report-utf16le" }) {
      assertEquals(Boolean.TRUE,
                   page.evaluate("""
                                 async url => {
                                   const v = document.getElementById('v');
                                   await v.load(await window.fetchBytes('/samples/invoice-cii.xml'));
                                   await v.loadReport(await window.fetchBytes(url));
                                   return JSON.stringify(v.report).includes('Pr\\u00fcfung & Bericht');
                                 }
                                 """,
                                 base + "/enc/" + kind),
                   kind);
    }
    assertEquals("ok",
                 page.evaluate("url => window.loadUrl(url)",
                               base + "/enc/pdf-latin1"));
    assertEquals(Boolean.TRUE,
                 page.evaluate("() => JSON.stringify(document.getElementById('v').model).includes('M\\u00fcller & S\\u00f6hne GmbH')"),
                 "the XML inside the PDF is decoded with its declaration");
  }

  @Test
  void pdfTextStringsUsePdfDocEncodingAndUnicodeMarks() {
    assertEquals("ok",
                 page.evaluate("url => window.loadUrl(url)",
                               base + "/enc/pdf-latin1"));
    assertEquals("•-€-x.xml",
                 page.evaluate("() => document.getElementById('v').model.xmlFileName"));
    assertEquals("ok",
                 page.evaluate("url => window.loadUrl(url)",
                               base + "/enc/pdf-utf16"));
    assertEquals("€-•.xml",
                 page.evaluate("() => document.getElementById('v').model.xmlFileName"));
    Download download = page.waitForDownload(() -> page.locator("paniolo-viewer [data-action=download-xml]")
                                                       .first()
                                                       .click());
    assertEquals("€-•.xml",
                 download.suggestedFilename());
  }

  @Test
  void damagedUnicodeSequencesAreRefusedButAGenuineReplacementCharacterIsNot() {
    for (String kind : new String[] { "bad-utf8", "bad-utf16", "bad-bom", "pdf-bad" }) {
      assertEquals("error:xml",
                   page.evaluate("url => window.loadUrl(url)",
                                 base + "/enc/" + kind),
                   kind);
    }
    assertEquals("ok",
                 page.evaluate("url => window.loadUrl(url)",
                               base + "/enc/fffd"));
    assertEquals(Boolean.TRUE,
                 page.evaluate("() => JSON.stringify(document.getElementById('v').model).includes('M\\ufffdller')"));
    assertEquals("xml",
                 page.evaluate("""
                               async url => {
                                 const v = document.getElementById('v');
                                 await v.load(await window.fetchBytes('/samples/invoice-cii.xml'));
                                 try {
                                   await v.loadReport(await window.fetchBytes(url));
                                   return 'loaded';
                                 } catch (e) {
                                   return e.code;
                                 }
                               }
                               """,
                               base + "/enc/report-bad"));
  }

  @Test
  void pdfStreamLengthsAreResolvedBeforeTheWordEndstreamIsTrusted() {
    for (String kind : new String[] { "pdf-direct", "pdf-indirect", "pdf-binary" }) {
      assertEquals("ok",
                   page.evaluate("url => window.loadUrl(url)",
                                 base + "/enc/" + kind),
                   kind);
      assertEquals(Boolean.TRUE,
                   page.evaluate("() => JSON.stringify(document.getElementById('v').model).includes('A endstream B')"),
                   kind);
    }
    // the binary file keeps every byte, also those that look like the end of the stream
    assertEquals("a endstream b\nendstream\u0000".length(),
                 ((Number) page.evaluate("() => document.getElementById('v').model.attachments.find(a => a.name === 'blob.bin').data.length")).intValue());
    assertEquals("error:pdf",
                 page.evaluate("url => window.loadUrl(url)",
                               base + "/enc/pdf-no-end"));
  }

  private void limits(long stream,
                      long document) {
    page.evaluate("""
                  async ([stream, document]) => {
                    const m = await import('/paniolo-visualizer.js');
                    m.pdfLimits.streamBytes = stream;
                    m.pdfLimits.documentBytes = document;
                  }
                  """,
                  List.of((double) stream,
                          (double) document));
  }

  private Object loadBudget(String kind) {
    return page.evaluate("url => window.loadUrl(url)",
                         base + "/budget/" + kind);
  }

  @Test
  void aStreamIsInflatedUpToTheStreamLimitAndNoFurther() {
    limits(1000,
           1_000_000);
    // inflated without error; the PDF has no invoice, so it ends in pdfNoXml
    assertEquals("error:pdfNoXml",
                 loadBudget("single/999"));
    assertEquals("error:pdfNoXml",
                 loadBudget("single/1000"));
    assertEquals("error:pdfTooLarge",
                 loadBudget("single/1001"));
    assertEquals("error:pdfTooLarge",
                 loadBudget("single/5000000"));
    assertNoProblems();
  }

  @Test
  void severalStreamsShareTheDocumentLimit() {
    limits(1000,
           2500);
    assertEquals("error:pdfNoXml",
                 loadBudget("multi/500/5"));
    assertEquals("error:pdfTooLarge",
                 loadBudget("multi/501/5"));
    assertEquals("error:pdfTooLarge",
                 loadBudget("multi/1000/3"));
    assertNoProblems();
  }

  @Test
  void anOversizedIntermediateStageOfAFilterChainIsStopped() {
    limits(1000,
           1_000_000);
    // the final result is tiny, but the first stage inflates to more than the limit
    assertEquals("error:pdfNoXml",
                 loadBudget("chain/900"));
    assertEquals("error:pdfTooLarge",
                 loadBudget("chain/1001"));
    // the stages together count against the document limit
    limits(1_000_000,
           1500);
    assertEquals("error:pdfTooLarge",
                 loadBudget("chain/1499"));
    assertNoProblems();
  }

  @Test
  void objectStreamsRespectTheLimitsAndAreNotSkippedSilently() {
    limits(1000,
           1_000_000);
    assertEquals("error:pdfNoXml",
                 loadBudget("objstm/1000"));
    assertEquals("error:pdfTooLarge",
                 loadBudget("objstm/1001"));
    assertNoProblems();
  }

  @Test
  void documentsOfAnUnusualStructureAreReadQuickly() {
    var expected = new java.util.TreeMap<>(Map.of("length",
                                                  "error:pdfNoXml",
                                                  "digits",
                                                  "error:pdfNoXml",
                                                  "integers",
                                                  "error:pdfNoXml",
                                                  "trailers",
                                                  "error:pdfNoXml",
                                                  "strings",
                                                  "error:pdfTooLarge",
                                                  "hex",
                                                  "error:pdfTooLarge",
                                                  "count",
                                                  "error:pdfNoXml",
                                                  "offsets",
                                                  "error:pdfTooLarge"));
    expected.putAll(Map.of("number-fraction",
                           "ok",
                           "number-integer",
                           "ok",
                           "lines-5000",
                           "error:lineHierarchy"));
    expected.forEach((kind, result) -> {
      long start = System.nanoTime();
      assertEquals(result,
                   page.evaluate("url => window.loadUrl(url)",
                                 base + "/work/" + kind),
                   kind);
      long millis = (System.nanoTime() - start) / 1_000_000;
      assertTrue(millis < 5_000,
                 kind + ": " + millis + " ms");
    });
    assertNoProblems();
  }

  @Test
  void longNumbersAndDeepLinesWithinTheLimitsAreShown() {
    assertEquals("ok",
                 page.evaluate("url => window.loadUrl(url)",
                               base + "/work/number-longest"));
    assertTrue(viewerText().replaceAll("[^0-9,]",
                                       "")
                           .contains("1" + "0".repeat(59) + ",55"),
               viewerText());
    assertEquals("ok",
                 page.evaluate("url => window.loadUrl(url)",
                               base + "/work/lines-100"));
    assertEquals("error:lineHierarchy",
                 page.evaluate("url => window.loadUrl(url)",
                               base + "/work/lines-101"));
    assertNoProblems();
  }

  @Test
  void theDefaultLimitsStopAStreamThatInflatesFarBeyondThem() {
    // 80 MiB of zeros are a stream of about 80 KiB, above the default of 64 MiB for one stream
    assertEquals("error:pdfTooLarge",
                 loadBudget("single/" + 80 * 1024 * 1024));
    assertNoProblems();
  }

  @Test
  void aRejectedPdfShowsTheErrorAndTheViewerLoadsTheNextDocument() {
    limits(1000,
           1_000_000);
    assertEquals("error:pdfTooLarge",
                 loadBudget("single/5000"));
    assertTrue(viewerText().contains("zu große komprimierte Daten"),
               viewerText());
    assertEquals(Boolean.TRUE,
                 page.evaluate("() => window.events.includes('error:pdfTooLarge')"));
    limits(64L * 1024 * 1024,
           256L * 1024 * 1024);
    assertEquals("ok",
                 page.evaluate("url => window.loadUrl(url)",
                               base + "/samples/invoice-facturx.pdf"));
    assertFalse(viewerText().contains("zu große komprimierte Daten"));
    assertNoProblems();
  }

  @Test
  void anOlderDocumentRequestNeverReplacesTheNewerChoice() {
    assertEquals("INVOICE-B|INVOICE-B|0 errors|true",
                 page.evaluate("""
                               async () => {
                                 window.stubFetch();
                                 const w = document.createElement('paniolo-viewer');
                                 const errors = [];
                                 w.addEventListener('paniolo-error', e => errors.push(e.detail.code));
                                 document.body.appendChild(w);
                                 w.setAttribute('src', '/A');
                                 w.setAttribute('src', '/B');
                                 window.answer('/B', await window.invoice('INVOICE-B'));
                                 await window.tick();
                                 const first = w.model.number;
                                 window.answer('/A', await window.invoice('INVOICE-A'));
                                 await window.tick();
                                 // a late failure of the older request shows nothing either
                                 w.setAttribute('src', '/C');
                                 w.setAttribute('src', '/D');
                                 window.answer('/D', await window.invoice('INVOICE-B'));
                                 await window.tick();
                                 window.fail('/C');
                                 await window.tick();
                                 return [first, w.model.number, errors.length + ' errors',
                                         w.shadowRoot.textContent.includes('INVOICE-B')].join('|');
                               }
                               """));
    assertEquals("empty|false",
                 page.evaluate("""
                               async () => {
                                 window.stubFetch();
                                 const w = document.createElement('paniolo-viewer');
                                 document.body.appendChild(w);
                                 w.setAttribute('src', '/E');
                                 w.clear();
                                 window.answer('/E', await window.invoice('INVOICE-E'));
                                 await window.tick();
                                 return [w.model === null ? 'empty' : 'model', w.shadowRoot.textContent.includes('INVOICE-E')].join('|');
                               }
                               """));
    assertNoProblems();
  }

  @Test
  void aReportBelongsToTheDocumentItWasStartedFor() {
    assertEquals("INVOICE-B|null",
                 page.evaluate("""
                               async () => {
                                 const w = document.getElementById('v');
                                 await w.load(await window.invoice('INVOICE-A'));
                                 const slow = window.later(await window.reportOf('REPORT-A'));
                                 const pending = w.loadReport(slow.response).catch(e => e);
                                 await w.load(await window.invoice('INVOICE-B'));
                                 slow.release();
                                 await pending;
                                 await window.tick();
                                 return w.model.number + '|' + (w.report && JSON.stringify(w.report));
                               }
                               """));
    assertEquals("REPORT-2",
                 page.evaluate("""
                               async () => {
                                 const w = document.getElementById('v');
                                 await w.load(await window.invoice('INVOICE-C'));
                                 const one = window.later(await window.reportOf('REPORT-1'));
                                 const two = window.later(await window.reportOf('REPORT-2'));
                                 const first = w.loadReport(one.response);
                                 const second = w.loadReport(two.response);
                                 two.release();
                                 await second;
                                 one.release();
                                 await first;
                                 await window.tick();
                                 return JSON.stringify(w.report).includes('REPORT-2') && !JSON.stringify(w.report).includes('REPORT-1') ?
                                        'REPORT-2' : JSON.stringify(w.report);
                               }
                               """));
    // clear() and a removed report make the late answer ineffective, and so does its late failure
    assertEquals("none|none|0",
                 page.evaluate("""
                               async () => {
                                 const w = document.getElementById('v');
                                 const errors = [];
                                 w.addEventListener('paniolo-error', e => errors.push(e.detail.code));
                                 await w.load(await window.invoice('INVOICE-D'));
                                 const slow = window.later(await window.reportOf('REPORT-D'));
                                 const pending = w.loadReport(slow.response);
                                 w.clear();
                                 slow.release();
                                 await pending;
                                 const afterClear = w.report;
                                 await w.load(await window.invoice('INVOICE-E'));
                                 const bad = window.later(new TextEncoder().encode('<nonsense'));
                                 const failing = w.loadReport(bad.response).catch(e => e);
                                 await w.loadReport(null);
                                 bad.release();
                                 await failing;
                                 await window.tick();
                                 return [afterClear === null ? 'none' : 'report', w.report === null ? 'none' : 'report', errors.length].join('|');
                               }
                               """));
  }

  /**
   * A report of another invoice gives no verdict, whatever way it gets into the viewer and also if the
   * page vouches for its source.
   */
  @Test
  void aReportOfAnotherInvoiceGivesNoVerdict() {
    assertEquals("[]",
                 page.evaluate("""
                               async () => {
                                 const wrong = [];
                                 const check = (way, viewer, trusted) => {
                                   const shown = window.shownReport(viewer);
                                   if (shown !== 'mismatch|' + trusted + '||Prüfbericht gehört nicht zu diesem Dokument|warn') {
                                     wrong.push(way + ': ' + shown);
                                   }
                                   const panel = viewer.shadowRoot.querySelector('#panel-validation').textContent;
                                   if (/Gültig|gültig/.test(panel) || viewer.shadowRoot.querySelector('[data-action="goto-line"]')) {
                                     wrong.push(way + ': verdict or line in the panel');
                                   }
                                 };
                                 const shownInvoice = await window.invoice('INVOICE-1');
                                 const message = '<message severity="WARNING" rule="X" location="/Invoice/InvoiceLine[1]">w</message>';
                                 const report = await window.boundReport(await window.invoice('INVOICE-2'), {message});
                                 const v = document.getElementById('v');
                                 for (const trusted of [false, true]) {
                                   await v.load(shownInvoice, {report, trusted});
                                   check('load', v, trusted);
                                   await v.load(shownInvoice);
                                   await v.loadReport(report, {trusted});
                                   check('loadReport', v, trusted);
                                   window.stubFetch();
                                   const w = document.createElement('paniolo-viewer');
                                   w.lang = 'de';
                                   w.setAttribute('src', '/doc');
                                   w.setAttribute('report-src', '/report');
                                   w.toggleAttribute('report-trusted', trusted);
                                   document.body.appendChild(w);
                                   window.answer('/doc', shownInvoice);
                                   window.answer('/report', report);
                                   await window.tick();
                                   check('report-src', w, trusted);
                                 }
                                 v.clear();
                                 window.drop(v, new File([shownInvoice], 'invoice.xml'), new File([report], 'report.xml'));
                                 await window.tick();
                                 check('files', v, false);
                                 // the same digest with another size is contradictory and belongs to no file
                                 await v.load(shownInvoice, {report: await window.boundReport(shownInvoice, {message, size: 1}), trusted: true});
                                 check('size', v, true);
                                 return JSON.stringify(wrong);
                               }
                               """));
    assertNoProblems();
  }

  @Test
  void aReportOfTheDocumentGivesAVerdictOnlyIfThePageVouchesForIt() {
    String separate = "document|false||Prüfbericht separat geladen|neutral";
    String valid    = "document|true|valid|Gültig|ok";
    assertEquals(List.of(separate,
                         valid,
                         separate,
                         valid,
                         separate,
                         separate,
                         separate,
                         valid,
                         separate,
                         separate),
                 page.evaluate("""
                               async () => {
                                 const shown = [];
                                 const v = document.getElementById('v');
                                 const invoice = await window.invoice('INVOICE-1');
                                 const report = await window.boundReport(invoice);
                                 await v.load(invoice, {report});
                                 shown.push(window.shownReport(v));
                                 await v.load(invoice, {report, trusted: true});
                                 shown.push(window.shownReport(v));
                                 // the confirmation belongs to the report and not to the viewer
                                 await v.loadReport(report);
                                 shown.push(window.shownReport(v));
                                 await v.loadReport(report, {trusted: true});
                                 shown.push(window.shownReport(v));
                                 v.report = report;
                                 await window.tick();
                                 shown.push(window.shownReport(v));
                                 // only true confirms
                                 await v.loadReport(report, {trusted: 'false'});
                                 shown.push(window.shownReport(v));

                                 window.stubFetch();
                                 const w = document.createElement('paniolo-viewer');
                                 w.lang = 'de';
                                 w.setAttribute('src', '/doc');
                                 w.setAttribute('report-src', '/report');
                                 document.body.appendChild(w);
                                 // in the other order
                                 window.answer('/report', report);
                                 await window.tick();
                                 window.answer('/doc', invoice);
                                 await window.tick();
                                 shown.push(window.shownReport(w));
                                 w.setAttribute('report-trusted', '');
                                 shown.push(window.shownReport(w));
                                 w.setAttribute('report-trusted', 'false');
                                 shown.push(window.shownReport(w));

                                 // report-trusted confirms report-src, not the files of a user
                                 w.setAttribute('report-trusted', '');
                                 w.setAttribute('dropzone', '');
                                 window.drop(w, new File([invoice], 'invoice.xml'), new File([report], 'report.xml'));
                                 await window.tick();
                                 shown.push(window.shownReport(w));
                                 return shown;
                               }
                               """));
    assertNoProblems();
  }

  @Test
  void aReportWithoutADigestCannotBeAssigned() {
    assertEquals("[]",
                 page.evaluate("""
                               async () => {
                                 const wrong = [];
                                 const v = document.getElementById('v');
                                 const invoice = await window.invoice('INVOICE-1');
                                 const bound = new TextDecoder().decode(await window.boundReport(invoice));
                                 const reports = {
                                   older: bound.replace(/<document[^>]*><.document>/, ''),
                                   damaged: bound.replace(/sha256="[^"]*"/, 'sha256="abc"'),
                                   svrl: '<svrl:schematron-output xmlns:svrl="http://purl.oclc.org/dsdl/svrl"/>',
                                   kosit: '<rep:report xmlns:rep="http://www.xoev.de/de/validator/varl/1" valid="true"><rep:assessment><rep:accept/></rep:assessment></rep:report>'
                                 };
                                 for (const [kind, report] of Object.entries(reports)) {
                                   await v.load(invoice, {report, trusted: true});
                                   const shown = window.shownReport(v);
                                   if (shown !== 'unknown|true||Prüfbericht nicht zuordenbar|neutral') {
                                     wrong.push(kind + ': ' + shown);
                                   }
                                 }
                                 // text: its file may have had other bytes, so only a match is certain
                                 const text = new TextDecoder().decode(invoice);
                                 await v.load(text, {report: bound, trusted: true});
                                 wrong.push(...(v.reportStatus.binding === 'document' ? [] : ['text: ' + v.reportStatus.binding]));
                                 await v.load(text + ' ', {report: bound, trusted: true});
                                 wrong.push(...(v.reportStatus.binding === 'unknown' ? [] : ['changed text: ' + v.reportStatus.binding]));
                                 await v.load(btoa(String.fromCharCode(...invoice)), {report: bound, trusted: true});
                                 wrong.push(...(v.reportStatus.binding === 'document' ? [] : ['Base64: ' + v.reportStatus.binding]));
                                 return JSON.stringify(wrong);
                               }
                               """));
    assertNoProblems();
  }

  /**
   * Whatever part of a report says that the document failed, the document is not shown as valid.
   */
  @Test
  void aContradictoryReportIsNeverValid() {
    assertEquals("[]",
                 page.evaluate("""
                               async () => {
                                 const wrong = [];
                                 const v = document.getElementById('v');
                                 const invoice = await window.invoice('INVOICE-1');
                                 const message = severity => '<message severity="' + severity + '" rule="X">text</message>';
                                 const cases = {
                                   fatal: {message: message('FATAL')},
                                   error: {message: message('ERROR')},
                                   'unknown severity': {message: message('CRITICAL')},
                                   summary: {fatals: 1},
                                   stage: {stage: false}
                                 };
                                 for (const [kind, content] of Object.entries(cases)) {
                                   const report = await window.boundReport(invoice, content);
                                   await v.load(invoice, {report, trusted: true});
                                   const panel = v.shadowRoot.querySelector('#panel-validation').textContent;
                                   if (v.report.valid || v.reportStatus.verdict !== 'invalid' || !window.shownReport(v).includes('Ungültig') ||
                                       !panel.includes('widerspricht sich')) {
                                     wrong.push(kind + ': ' + window.shownReport(v));
                                   }
                                 }
                                 // no contradiction: warnings are allowed, and a failed result needs no finding
                                 await v.load(invoice, {report: await window.boundReport(invoice, {message: message('WARNING')}), trusted: true});
                                 wrong.push(...(v.reportStatus.verdict === 'valid' ? [] : ['warning']));
                                 await v.load(invoice, {report: await window.boundReport(invoice, {valid: false}), trusted: true});
                                 wrong.push(...(v.reportStatus.verdict === 'invalid' && !v.report.contradictory ? [] : ['failed']));
                                 return JSON.stringify(wrong);
                               }
                               """));
    assertNoProblems();
  }

  /**
   * The digest of a PDF does not tell which XML in it was validated: the shown data is confirmed only by
   * the digest of that XML.
   */
  @Test
  void aReportOfAPdfConfirmsOnlyTheXmlThatWasValidated() {
    assertEquals(List.of("document|true|valid|Gültig|ok",
                         "Geprüft wurden die PDF-Datei und das angezeigte XML.",
                         "document|true|invalid|Ungültig|bad",
                         "Geprüft wurden die PDF-Datei und das angezeigte XML.",
                         "xml|true|valid|XML gültig|ok",
                         "Geprüft wurde nur das enthaltene XML, nicht die PDF-Datei.",
                         "pdf|true||Angezeigte Daten nicht bestätigt|neutral",
                         "Der Bericht gehört zur PDF-Datei. Er nennt nicht, welches XML darin geprüft wurde.",
                         "pdf|true|invalid|PDF ungültig|bad",
                         "Der Bericht gehört zur PDF-Datei. Er nennt nicht, welches XML darin geprüft wurde.",
                         "otherXml|true||Angezeigte Daten wurden nicht geprüft|warn",
                         "Der Bericht gehört zur PDF-Datei. Geprüft wurde darin aber ein anderes XML als das angezeigte.",
                         "otherXml|true||Angezeigte Daten wurden nicht geprüft|warn",
                         "Der Bericht gehört zur PDF-Datei. Geprüft wurde darin aber ein anderes XML als das angezeigte."),
                 page.evaluate("""
                               async () => {
                                 const v = document.getElementById('v');
                                 const pdf = await window.fetchBytes('/samples/invoice-facturx.pdf');
                                 await v.load(pdf);
                                 // the embedded XML is UTF-8 without BOM
                                 const xml = new TextEncoder().encode(v.model.xml);
                                 const other = await window.invoice('INVOICE-1');
                                 const shown = [];
                                 for (const [bytes, content] of [[pdf, {xml}], [pdf, {xml, valid: false}], [xml, {}],
                                                                 [pdf, {}], [pdf, {valid: false}],
                                                                 [pdf, {xml: other}], [pdf, {xml: other, valid: false}]]) {
                                   await v.loadReport(await window.boundReport(bytes, content), {trusted: true});
                                   shown.push(window.shownReport(v), v.shadowRoot.querySelector('.verdict-note').textContent);
                                 }
                                 return shown;
                               }
                               """));
    assertNoProblems();
  }

  /**
   * Supporting documents that an invoice contains as Base64 (BT-125).
   */
  @Test
  void anInvoiceWithEmbeddedDocumentsIsShown() {
    assertEquals(List.of("invoice-ubl.xml: times.csv = a;b",
                         "invoice-cii.xml: times.csv = a;b"),
                 page.evaluate("""
                               async () => {
                                 const v = document.getElementById('v');
                                 const content = btoa('a;b');
                                 const documents = {
                                   'invoice-ubl.xml': ['<cac:AccountingSupplierParty>',
                                     '<cac:AdditionalDocumentReference><cbc:ID>T1</cbc:ID><cac:Attachment>' +
                                     '<cbc:EmbeddedDocumentBinaryObject mimeCode="text/csv" filename="times.csv">' + content +
                                     '</cbc:EmbeddedDocumentBinaryObject></cac:Attachment></cac:AdditionalDocumentReference>'],
                                   'invoice-cii.xml': ['</ram:ApplicableHeaderTradeAgreement>',
                                     '<ram:AdditionalReferencedDocument><ram:IssuerAssignedID>T1</ram:IssuerAssignedID>' +
                                     '<ram:TypeCode>916</ram:TypeCode><ram:AttachmentBinaryObject mimeCode="text/csv" ' +
                                     'filename="times.csv">' + content + '</ram:AttachmentBinaryObject>' +
                                     '</ram:AdditionalReferencedDocument>']
                                 };
                                 const shown = [];
                                 for (const [name, [before, embedded]] of Object.entries(documents)) {
                                   const xml = await (await fetch('/samples/' + name)).text();
                                   await v.load(xml.replace(before, embedded + before));
                                   for (const file of v.model.attachments.filter(a => a.data)) {
                                     shown.push(name + ': ' + (file.name || file.filename) + ' = ' + new TextDecoder().decode(file.data));
                                   }
                                 }
                                 return shown;
                               }
                               """));
    assertNoProblems();
  }

  /**
   * The report of a source ends with the attribute that names it: at once, for the shown page and for
   * reportStatus, and whatever becomes of the next source.
   */
  @Test
  void theVerdictOfAReportSourceEndsWithTheSource() {
    String valid = "document|true|valid|Gültig|ok";
    assertEquals(List.of("shown: " + valid,
                         "removed: none",
                         "late: none",
                         "again: " + valid,
                         "changed: none",
                         "outdated: none",
                         "loaded: " + valid,
                         "failing: none",
                         "failed: none",
                         "failed and removed: none, no error",
                         "untrusted: document|false||Prüfbericht separat geladen|neutral",
                         "detached: none",
                         "attached: none",
                         "attached and loaded: " + valid,
                         "passed by the page: " + valid,
                         "source removed: " + valid),
                 page.evaluate("""
                               async () => {
                                 const log = [];
                                 window.stubFetch();
                                 const invoice = await window.invoice('INVOICE-1');
                                 const report = await window.boundReport(invoice);
                                 const w = document.createElement('paniolo-viewer');
                                 w.lang = 'de';
                                 w.setAttribute('src', '/doc');
                                 w.setAttribute('report-src', '/r1');
                                 w.setAttribute('report-trusted', '');
                                 document.body.appendChild(w);
                                 const show = step => log.push(step + ': ' + (w.report ? window.shownReport(w) :
                                   w.reportStatus.verdict === null && w.reportStatus.binding === null &&
                                   !w.shadowRoot.querySelector('.chip.report, .verdict') ? 'none' : 'left over'));
                                 const answer = async (url, bytes) => {
                                   window.answer(url, bytes);
                                   await window.tick();
                                 };
                                 await answer('/doc', invoice);
                                 await answer('/r1', report);
                                 show('shown');
                                 w.removeAttribute('report-src');
                                 show('removed');
                                 // removed while the report is on its way
                                 w.setAttribute('report-src', '/r2');
                                 w.removeAttribute('report-src');
                                 await answer('/r2', report);
                                 show('late');
                                 w.setAttribute('report-src', '/r3');
                                 await answer('/r3', report);
                                 show('again');
                                 w.setAttribute('report-src', '/r4');
                                 show('changed');
                                 w.setAttribute('report-src', '/r5');
                                 await answer('/r4', report);
                                 show('outdated');
                                 await answer('/r5', report);
                                 show('loaded');
                                 w.setAttribute('report-src', '/r6');
                                 show('failing');
                                 window.fail('/r6');
                                 await window.tick();
                                 show('failed');
                                 w.removeAttribute('report-src');
                                 show('failed and removed');
                                 log.push(log.pop() + (w.shadowRoot.querySelector('[role=alert]') ? ', error' : ', no error'));
                                 w.setAttribute('report-src', '/r7');
                                 await answer('/r7', report);
                                 w.removeAttribute('report-trusted');
                                 show('untrusted');
                                 w.setAttribute('report-trusted', '');
                                 // a change while the viewer is not in the page counts as well
                                 w.remove();
                                 w.setAttribute('report-src', '/r8');
                                 log.push('detached: ' + (w.report || w.reportStatus.verdict ? 'left over' : 'none'));
                                 document.body.appendChild(w);
                                 show('attached');
                                 await answer('/r8', report);
                                 show('attached and loaded');
                                 // a report that the page passes itself does not depend on the attributes
                                 await w.loadReport(report, {trusted: true});
                                 w.removeAttribute('report-trusted');
                                 show('passed by the page');
                                 w.removeAttribute('report-src');
                                 show('source removed');
                                 return log;
                               }
                               """));
    assertNoProblems();
  }

  /**
   * The page may change every model and report that it gets, by whatever way: what is shown, previewed, printed, and
   * downloaded, and the verdict, stay those of the loaded files until something else is loaded.
   */
  @Test
  void whatThePageGetsIsNotWhatIsShown() {
    assertEquals("[]",
                 page.evaluate("""
                               async () => {
                                 const wrong = [];
                                 const v = document.getElementById('v');
                                 v.setAttribute('lang', 'en');
                                 const pdf = await window.fetchBytes('/samples/invoice-facturx.pdf');
                                 await v.load(pdf);
                                 const inner = new TextEncoder().encode(v.model.xml);
                                 const invoice = await window.invoice('INVOICE-1');
                                 // everything reachable, also bytes
                                 const spoil = (value, seen = new Set()) => {
                                   if (!value || typeof value !== 'object' || seen.has(value)) {
                                     return;
                                   }
                                   seen.add(value);
                                   if (ArrayBuffer.isView(value)) {
                                     value.fill(88);
                                     return;
                                   }
                                   for (const key of Object.keys(value)) {
                                     const content = value[key];
                                     if (content && typeof content === 'object') {
                                       spoil(content, seen);
                                     } else {
                                       value[key] = typeof content === 'boolean' ? !content : typeof content === 'number' ? 666 : 'SPOILED';
                                     }
                                   }
                                   if (Array.isArray(value)) {
                                     value.length = 0;
                                   }
                                 };
                                 const blobs = [];
                                 const create = URL.createObjectURL;
                                 URL.createObjectURL = blob => {
                                   blobs.push(blob);
                                   return create.call(URL, blob);
                                 };
                                 const click = HTMLAnchorElement.prototype.click;
                                 HTMLAnchorElement.prototype.click = function () {};
                                 // what the user sees and gets; previews have a new address each time
                                 const state = async () => {
                                   v.setAttribute('lang', 'de');
                                   v.setAttribute('lang', 'en');
                                   const texts = [v.shadowRoot.querySelector('.root').innerHTML, JSON.stringify(v.reportStatus)];
                                   blobs.length = 0;
                                   for (const action of ['download-xml', 'download-pdf', 'download-attachment', 'preview']) {
                                     const button = v.shadowRoot.querySelector('[data-action="' + action + '"]');
                                     if (button) {
                                       button.click();
                                     }
                                   }
                                   for (const blob of blobs) {
                                     texts.push(await window.sha256(new Uint8Array(await blob.arrayBuffer())));
                                   }
                                   const opened = v.shadowRoot.querySelector('[data-action="preview"]');
                                   if (opened) {
                                     opened.click();
                                   }
                                   return texts.join('|');
                                 };
                                 const received = [];
                                 v.addEventListener('paniolo-load', e => received.push(e.detail.model));
                                 const documents = {
                                   xml: [invoice, await window.boundReport(invoice, {message: 'finding'})],
                                   pdf: [pdf, await window.boundReport(pdf, {xml: inner, message: 'finding'})]
                                 };
                                 for (const [kind, [bytes, report]] of Object.entries(documents)) {
                                   received.push(await v.load(bytes));
                                   received.push(await v.loadReport(report, {trusted: true}));
                                   received.push(v.model, v.report);
                                   if (v.model !== v.model || v.report !== v.report || !v.model.number || !v.report.stages) {
                                     wrong.push(kind + ': not readable');
                                   }
                                   const before = await state();
                                   if (!before.includes('"verdict":"valid"') || blobs.length < (kind === 'pdf' ? 3 : 1)) {
                                     wrong.push(kind + ': ' + blobs.length + ' files, ' + JSON.stringify(v.reportStatus));
                                   }
                                   received.forEach(value => spoil(value));
                                   if (await state() !== before) {
                                     wrong.push(kind + ': changed');
                                   }
                                   // loading brings a new model and a new verdict together
                                   await v.load(bytes, {report, trusted: true});
                                   if (await state() !== before || v.model.number === 'SPOILED' || !v.model.number) {
                                     wrong.push(kind + ': not loaded again');
                                   }
                                   received.length = 0;
                                 }
                                 await v.load(await window.invoice('INVOICE-2'));
                                 if (v.model.number !== 'INVOICE-2' || v.report !== null || v.reportStatus.verdict !== null) {
                                   wrong.push('next: ' + v.model.number);
                                 }
                                 URL.createObjectURL = create;
                                 HTMLAnchorElement.prototype.click = click;
                                 return JSON.stringify(wrong);
                               }
                               """));
    assertNoProblems();
  }

  /**
   * The page may reuse its buffer and change what the model hands out: the report stays compared with the
   * document that was read.
   */
  @Test
  void theDocumentStaysTheOneThatWasRead() {
    assertEquals("[]",
                 page.evaluate("""
                               async () => {
                                 const wrong = [];
                                 const v = document.getElementById('v');
                                 const pdf = await window.fetchBytes('/samples/invoice-facturx.pdf');
                                 await v.load(pdf);
                                 const xml = new TextEncoder().encode(v.model.xml);
                                 const invoice = await window.invoice('INVOICE-1');
                                 const documents = {
                                   xml: [invoice, await window.boundReport(invoice)],
                                   pdf: [pdf, await window.boundReport(pdf, {xml})]
                                 };
                                 const inputs = {
                                   Uint8Array: buffer => new Uint8Array(buffer),
                                   ArrayBuffer: buffer => buffer,
                                   DataView: buffer => new DataView(buffer)
                                 };
                                 for (const [kind, [bytes, report]] of Object.entries(documents)) {
                                   for (const [type, input] of Object.entries(inputs)) {
                                     const buffer = bytes.slice().buffer;
                                     const reportBuffer = report.slice().buffer;
                                     const options = {report: input(reportBuffer), trusted: false};
                                     const loading = v.load(input(buffer), options);
                                     // before anything is read
                                     new Uint8Array(buffer).fill(0);
                                     new Uint8Array(reportBuffer).fill(0);
                                     options.trusted = true;
                                     await loading.catch(e => wrong.push(kind + ' ' + type + ': ' + e));
                                     if (v.reportStatus.binding !== 'document' || v.reportStatus.trusted) {
                                       wrong.push(kind + ' ' + type + ': ' + JSON.stringify(v.reportStatus));
                                     }
                                     if (v.model.pdf) {
                                       v.model.pdf.fill(0);
                                     }
                                     const later = report.slice();
                                     const reading = v.loadReport(later, {trusted: true});
                                     later.fill(0);
                                     await reading.catch(e => wrong.push(kind + ' ' + type + ' report: ' + e));
                                     if (v.reportStatus.verdict !== 'valid') {
                                       wrong.push(kind + ' ' + type + ' after a change: ' + JSON.stringify(v.reportStatus));
                                     }
                                   }
                                 }
                                 // a view shows only a part of its buffer
                                 const large = new Uint8Array(invoice.length + 20);
                                 large.set(invoice, 10);
                                 await v.load(large.subarray(10, 10 + invoice.length), {report: documents.xml[1]});
                                 wrong.push(...(v.reportStatus.binding === 'document' ? [] : ['view']));
                                 return JSON.stringify(wrong);
                               }
                               """));
    assertNoProblems();
  }

  /**
   * The viewer has a digest of its own, because pages without https have no crypto.subtle: compared for
   * every length of the last block.
   */
  @Test
  void theDigestIsSha256ForEveryLength() {
    assertEquals("0|xml|mismatch",
                 page.evaluate("""
                               async () => {
                                 const v = document.getElementById('v');
                                 const text = new TextDecoder().decode(await window.invoice('INVOICE-1'));
                                 let wrong = 0;
                                 for (let i = 0; i < 130; i++) {
                                   const bytes = new TextEncoder().encode(text + ' '.repeat(i));
                                   await v.load(bytes, {report: await window.boundReport(bytes)});
                                   wrong += v.reportStatus.binding === 'document' ? 0 : 1;
                                 }
                                 const pdf = await window.fetchBytes('/samples/invoice-facturx.pdf');
                                 await v.load(pdf);
                                 const xml = new TextEncoder().encode(v.model.xml);
                                 await v.loadReport(await window.boundReport(xml));
                                 const embedded = v.reportStatus.binding;
                                 xml[xml.length - 1] ^= 1;
                                 await v.loadReport(await window.boundReport(xml));
                                 return [wrong, embedded, v.reportStatus.binding].join('|');
                               }
                               """));
    assertNoProblems();
  }

  @Test
  void initialSourceAndReportSourceAreLoadedInAnyOrderAndAfterwardsToo() {
    for (String order : new String[] { "doc-first", "report-first" }) {
      assertEquals("INVOICE-S|REPORT-S",
                   page.evaluate("""
                                 async order => {
                                   window.stubFetch();
                                   const w = document.createElement('paniolo-viewer');
                                   w.setAttribute('src', '/doc');
                                   w.setAttribute('report-src', '/report');
                                   document.body.appendChild(w);
                                   const answers = {
                                     'doc-first': ['/doc', '/report'],
                                     'report-first': ['/report', '/doc']
                                   }[order];
                                   for (const url of answers) {
                                     window.answer(url, url === '/doc' ? await window.invoice('INVOICE-S') : await window.reportOf('REPORT-S'));
                                     await window.tick();
                                   }
                                   return w.model.number + '|' + (JSON.stringify(w.report).includes('REPORT-S') ? 'REPORT-S' : 'none');
                                 }
                                 """,
                                 order),
                   order);
    }
    // complete markup, reconnecting, and a later change of the attribute
    assertEquals("INVOICE-M|REPORT-M|2|REPORT-N",
                 page.evaluate("""
                               async () => {
                                 window.stubFetch();
                                 const host = document.createElement('div');
                                 host.innerHTML = '<paniolo-viewer src="/doc" report-src="/report"></paniolo-viewer>';
                                 document.body.appendChild(host);
                                 const w = host.firstElementChild;
                                 window.answer('/doc', await window.invoice('INVOICE-M'));
                                 window.answer('/report', await window.reportOf('REPORT-M'));
                                 await window.tick();
                                 const shown = w.model.number + '|' + (JSON.stringify(w.report).includes('REPORT-M') ? 'REPORT-M' : 'none');
                                 host.removeChild(w);
                                 host.appendChild(w);
                                 await window.tick();
                                 const calls = window.fetchCalls.length;
                                 w.setAttribute('report-src', '/report2');
                                 window.answer('/report2', await window.reportOf('REPORT-N'));
                                 await window.tick();
                                 return shown + '|' + calls + '|' + (JSON.stringify(w.report).includes('REPORT-N') ? 'REPORT-N' : 'none');
                               }
                               """));
    assertNoProblems();
  }

  @Test
  void downloadedXmlCanBeReadAgainWithItsDeclaration() throws IOException {
    for (String kind : new String[] { "latin1", "utf16le", "utf16be", "utf8", "pdf-latin1" }) {
      assertEquals("ok",
                   page.evaluate("url => window.loadUrl(url)",
                                 base + "/enc/" + kind),
                   kind);
      Download download = page.waitForDownload(() -> page.locator("paniolo-viewer [data-action=download-xml]")
                                                         .first()
                                                         .click());
      String saved = Files.readString(download.path(),
                                      StandardCharsets.UTF_8);
      assertTrue(saved.contains("Müller &amp; Söhne GmbH"),
                 kind + " keeps the name");
      assertTrue(saved.startsWith("<?xml") && saved.contains("encoding=\"UTF-8\""),
                 kind + " declares what it is: " + saved.substring(0,
                                                                   60));
      // the saved file is a document again, with the same buyer
      assertEquals(Boolean.TRUE,
                   page.evaluate("""
                                 async text => {
                                   const v = document.getElementById('v');
                                   await v.load(new TextEncoder().encode(text));
                                   return JSON.stringify(v.model).includes('M\\u00fcller & S\\u00f6hne GmbH');
                                 }
                                 """,
                                 saved),
                   kind);
    }
  }

  @Test
  void anOlderFileSelectionNeverReplacesANewerChoice() {
    String setup = """
        window.fileOf = (name, bytes, slow) => {
          const file = new File([bytes], name);
          let release = () => {};
          if (slow) {
            const body = new Promise(resolve => release = () => resolve(bytes.buffer));
            file.arrayBuffer = () => body;
          }
          return {file, release};
        };
        window.drop = (v, ...files) => {
          const transfer = new DataTransfer();
          files.forEach(f => transfer.items.add(f));
          v.dispatchEvent(new DragEvent('drop', {dataTransfer: transfer, bubbles: true, cancelable: true}));
        };
        """;
    page.evaluate("() => {" + setup + "}");
    // two drops, the first one is read last
    assertEquals("INVOICE-B",
                 page.evaluate("""
                               async () => {
                                 const v = document.getElementById('v');
                                 const slow = window.fileOf('slow.xml', await window.invoice('INVOICE-A'), true);
                                 const fast = window.fileOf('fast.xml', await window.invoice('INVOICE-B'), false);
                                 window.drop(v, slow.file);
                                 window.drop(v, fast.file);
                                 await window.tick();
                                 slow.release();
                                 await window.tick();
                                 return v.model.number;
                               }
                               """));
    // clear() and a document chosen by the API win over a file that is still read
    assertEquals("empty|INVOICE-API",
                 page.evaluate("""
                               async () => {
                                 const v = document.getElementById('v');
                                 const one = window.fileOf('one.xml', await window.invoice('INVOICE-F'), true);
                                 window.drop(v, one.file);
                                 v.clear();
                                 one.release();
                                 await window.tick();
                                 const cleared = v.model === null ? 'empty' : v.model.number;
                                 const two = window.fileOf('two.xml', await window.invoice('INVOICE-G'), true);
                                 window.drop(v, two.file);
                                 await v.load(await window.invoice('INVOICE-API'));
                                 two.release();
                                 await window.tick();
                                 return cleared + '|' + v.model.number;
                               }
                               """));
    // the file input behaves in the same way, and a document with its report still works together
    assertEquals("INVOICE-I|REPORT-I|INVOICE-I|REPORT-J",
                 page.evaluate("""
                               async () => {
                                 const v = document.getElementById('v');
                                 v.clear();
                                 const choose = (...files) => {
                                   // the picker exists while nothing is shown; later selections take the same path
                                   const input = v.shadowRoot.querySelector('input[type=file]');
                                   if (!input) {
                                     return v._loadFiles(files);
                                   }
                                   const transfer = new DataTransfer();
                                   files.forEach(f => transfer.items.add(f));
                                   input.files = transfer.files;
                                   input.dispatchEvent(new Event('change', {bubbles: true}));
                                 };
                                 const old = window.fileOf('old.xml', await window.invoice('INVOICE-H'), true);
                                 choose(old.file);
                                 const doc = window.fileOf('doc.xml', await window.invoice('INVOICE-I'), false);
                                 const report = window.fileOf('report.xml', await window.reportOf('REPORT-I'), false);
                                 choose(doc.file, report.file);
                                 await window.tick();
                                 old.release();
                                 await window.tick();
                                 const both = v.model.number + '|' + (JSON.stringify(v.report).includes('REPORT-I') ? 'REPORT-I' : 'none');
                                 // only a report: it goes to the shown document
                                 const next = window.fileOf('next.xml', await window.reportOf('REPORT-J'), false);
                                 choose(next.file);
                                 await window.tick();
                                 return both + '|' + v.model.number + '|' + (JSON.stringify(v.report).includes('REPORT-J') ? 'REPORT-J' : 'none');
                               }
                               """));
    assertNoProblems();
  }

  @Test
  void aCorrectReportOrItsRemovalEndsTheErrorOfAFailedReport() {
    assertEquals("INVOICE-R|error|GOOD-REPORT|INVOICE-R|false",
                 page.evaluate("""
                               async () => {
                                 const v = document.getElementById('v');
                                 await v.load(await window.invoice('INVOICE-R'));
                                 await v.loadReport('<broken').catch(() => {});
                                 const failed = v.shadowRoot.querySelector('.state.error') ? 'error' : 'no error';
                                 const report = await v.loadReport(await window.reportOf('GOOD-REPORT'));
                                 return [v.model.number, failed, report.profile, v.shadowRoot.textContent.includes('INVOICE-R') ? v.model.number : 'missing',
                                         !!v.shadowRoot.querySelector('.state.error')].join('|');
                               }
                               """));
    assertEquals("error|INVOICE-S|false",
                 page.evaluate("""
                               async () => {
                                 const v = document.getElementById('v');
                                 await v.load(await window.invoice('INVOICE-S'));
                                 await v.loadReport('<broken').catch(() => {});
                                 const failed = v.shadowRoot.querySelector('.state.error') ? 'error' : 'no error';
                                 await v.loadReport(null);
                                 return [failed, v.shadowRoot.textContent.includes('INVOICE-S') ? v.model.number : 'missing',
                                         !!v.shadowRoot.querySelector('.state.error')].join('|');
                               }
                               """));
    // a document that cannot be read stays an error, also when a report is removed or loaded
    assertEquals("error|error",
                 page.evaluate("""
                               async () => {
                                 const v = document.getElementById('v');
                                 await v.load('<nonsense/>').catch(() => {});
                                 await v.loadReport(null);
                                 const one = v.shadowRoot.querySelector('.state.error') ? 'error' : 'gone';
                                 await v.loadReport(await window.reportOf('X')).catch(() => {});
                                 return one + '|' + (v.shadowRoot.querySelector('.state.error') ? 'error' : 'gone');
                               }
                               """));
  }

  @Test
  void aSupersededReportOfTheCombinedLoadNeitherFailsNorReplacesAnything() {
    for (String body : new String[] { "<broken", "good" }) {
      assertEquals("INVOICE-K|NEW-REPORT|0",
                   page.evaluate("""
                                 async body => {
                                   const v = document.getElementById('v');
                                   const errors = [];
                                   v.addEventListener('paniolo-error', e => errors.push(e.detail.code));
                                   const bytes = body === 'good' ? await window.reportOf('OLD-REPORT') : new TextEncoder().encode(body);
                                   const slow = window.later(bytes);
                                   const loading = v.load(await window.invoice('INVOICE-K'), {report: slow.response});
                                   await window.tick();
                                   await v.loadReport(await window.reportOf('NEW-REPORT'));
                                   slow.release();
                                   await loading;
                                   await window.tick();
                                   return [v.model && v.model.number, JSON.stringify(v.report).includes('NEW-REPORT') ? 'NEW-REPORT' : 'other',
                                           errors.length].join('|');
                                 }
                                 """,
                                 body),
                   body);
    }
  }

  @Test
  void failuresOfAReportRequestEndWithACorrectReport() {
    // network failure, HTTP failure, and an unreadable report: each is an error of the report only
    for (String kind : new String[] { "network", "http", "syntax" }) {
      assertEquals("error|INVOICE-L|GOOD|false",
                   page.evaluate("""
                                 async kind => {
                                   window.stubFetch();
                                   const w = document.createElement('paniolo-viewer');
                                   w.setAttribute('src', '/doc');
                                   w.setAttribute('report-src', '/report');
                                   document.body.appendChild(w);
                                   window.answer('/doc', await window.invoice('INVOICE-L'));
                                   await window.tick();
                                   if (kind === 'network') {
                                     window.fail('/report');
                                   } else if (kind === 'http') {
                                     window.answerStatus('/report', 503);
                                   } else {
                                     window.answer('/report', new TextEncoder().encode('<broken'));
                                   }
                                   await window.tick();
                                   const failed = w.shadowRoot.querySelector('.state.error') ? 'error' : 'no error';
                                   await w.loadReport(await window.reportOf('GOOD'));
                                   return [failed, w.model.number, JSON.stringify(w.report).includes('GOOD') ? 'GOOD' : 'none',
                                           !!w.shadowRoot.querySelector('.state.error')].join('|');
                                 }
                                 """,
                                 kind),
                   kind);
    }
  }

  @Test
  void onlyTheTrailerDeclaresEncryption() {
    assertEquals("ok",
                 page.evaluate("url => window.loadUrl(url)",
                               "/samples/invoice-facturx.pdf"));
    assertEquals("ok",
                 page.evaluate("url => window.loadUrl(url)",
                               "/pdf/comment"),
                 "a comment with /Encrypt");
    assertEquals("ok",
                 page.evaluate("url => window.loadUrl(url)",
                               "/pdf/comment-trailer"),
                 "a comment with trailer and /Encrypt");
    assertEquals("error:pdfEncrypted",
                 page.evaluate("url => window.loadUrl(url)",
                               "/pdf/trailer"),
                 "classic trailer");
    assertEquals("error:pdfEncrypted",
                 page.evaluate("url => window.loadUrl(url)",
                               "/pdf/xref-stream"),
                 "cross-reference stream");
  }

  @Test
  void aBrokenLineHierarchyIsRefusedAndNeverDropsALine() {
    assertEquals("ok",
                 page.evaluate("url => window.loadUrl(url)",
                               "/formats/hierarchy-ok"));
    // 4 lines in the file, 2 of them below line 1: all 4 are in the model, 2 on the top level
    assertEquals(4L,
                 ((Number) page.evaluate("() => document.getElementById('v').model.lines.reduce((n, l) => n + 1 + (l.subLines || []).length, 0)")).longValue());
    for (String kind : new String[] { "self",
                                      "cycle",
                                      "missing",
                                      "ambiguous" }) {
      assertEquals("error:lineHierarchy",
                   page.evaluate("url => window.loadUrl(url)",
                                 "/formats/hierarchy-" + kind),
                   kind);
    }
  }

  @Test
  void findingsOfSubLinesMarkTheirOwnRowAndNavigateThere() {
    // without the digest of the document, the lines of the report are not lines of this document
    assertEquals("unknown,0,0",
                 page.evaluate("""
                               async () => {
                                 const v = document.getElementById('v');
                                 const report = await window.fetchBytes('/formats/sublines-report');
                                 await v.load(await window.fetchBytes('/formats/sublines-ubl'), {report, trusted: true});
                                 return [v.reportStatus.binding, v.shadowRoot.querySelectorAll('tr.line.has-findings').length,
                                         v.shadowRoot.querySelectorAll('button[data-action="goto-line"]').length].join();
                               }
                               """));
    page.evaluate("""
                  async () => {
                    const bytes = await window.fetchBytes('/formats/sublines-ubl');
                    const digest = new Uint8Array(await crypto.subtle.digest('SHA-256', bytes));
                    const sha256 = [...digest].map(b => b.toString(16).padStart(2, '0')).join('');
                    const report = new TextDecoder().decode(await window.fetchBytes('/formats/sublines-report'));
                    await document.getElementById('v').load(bytes, {
                      report: report.replace('<summary', '<document sha256="' + sha256 + '" size="' + bytes.length + '"/><summary')
                    });
                  }
                  """);
    // line 1 has two sub-lines that share the business id X, the second has a sub-line again
    String marked = (String) page.evaluate("""
        () => [...document.getElementById('v').shadowRoot.querySelectorAll('tr.line')]
            .filter(r => r.classList.contains('has-findings')).map(r => r.dataset.line).sort().join(',')
        """);
    assertEquals("1/2,1/2/1,2",
                 marked,
                 "only the lines that the findings name are marked, not the top-level line 1");
    // the finding of the nested sub-line leads to that very row
    page.evaluate("""
        () => document.getElementById('v').shadowRoot.querySelector('button[data-action="goto-line"][data-line="1/2/1"]').click()
        """);
    assertTrue(((Boolean) page.evaluate("""
        () => { const row = document.getElementById('v').shadowRoot.querySelector('tr.line[data-line="1/2/1"]');
                return !!row && row.classList.contains('flash'); }
        """)),
               "the link flashes the nested sub-line");
    assertFalse(((Boolean) page.evaluate("""
        () => document.getElementById('v').shadowRoot.querySelector('tr.line[data-line="1"]').classList.contains('flash')
        """)),
                "not the top-level line");
    assertNoProblems();
  }

  @Test
  void brokenInputEndsInTheErrorView() {
    var expected = Map.of("empty",
                          "empty",
                          "notxml",
                          "xml",
                          "unknown",
                          "unknownRoot",
                          "pdf",
                          "pdf");
    for (var entry : expected.entrySet()) {
      Object result = page.evaluate("url => window.loadUrl(url)",
                                    base + "/bad/" + entry.getKey());
      String text = String.valueOf(result);
      assertTrue(text.startsWith("error:"),
                 entry.getKey() + " -> " + text);
      assertTrue(page.locator("paniolo-viewer [role=alert]")
                     .isVisible(),
                 entry.getKey());
      assertFalse(page.locator("paniolo-viewer [role=alert]")
                      .innerText()
                      .isBlank(),
                  entry.getKey());
      assertTrue(((Boolean) page.evaluate("() => window.events.some(e => e.startsWith('error:'))")),
                 entry.getKey());
    }
    // The viewer recovers: a good document loads after the errors.
    assertEquals("ok",
                 load("invoice-ubl.xml"));
    assertEquals(0L,
                 page.locator("paniolo-viewer [role=alert]")
                     .count());
    assertNoProblems();
  }

  private Object loadInvoices(String kind) {
    return page.evaluate("url => window.loadUrl(url)",
                         base + "/invoices/" + kind);
  }

  @Test
  void severalDifferentInvoicesAreRefusedLikeInJava() {
    var messages = Map.of("de",
                          "mehrere unterschiedliche Rechnungen",
                          "en",
                          "several different invoices",
                          "fr",
                          "plusieurs factures différentes");
    for (String kind : List.of("different",
                               "different-swapped",
                               "same-name",
                               "uf-and-f",
                               "key-only",
                               "unreadable-copy",
                               "unnamed",
                               "too-many")) {
      assertEquals("error:multipleInvoices",
                   loadInvoices(kind),
                   kind);
      for (var message : messages.entrySet()) {
        page.evaluate("lang => document.getElementById('v').setAttribute('lang', lang)",
                      message.getKey());
        String shown = page.locator("paniolo-viewer [role=alert]")
                           .innerText();
        assertTrue(shown.contains(message.getValue()),
                   kind + ": " + shown);
      }
      // Nothing of any of the invoices is shown.
      assertFalse(viewerText().contains("INV-") || viewerText().contains("DE02120300000000202051"),
                  kind);
      assertEquals(0,
                   page.locator("paniolo-viewer [role=tab]")
                       .count(),
                   kind);
    }
    assertEquals("ok",
                 load("invoice-facturx.pdf"));
    assertNoProblems();
  }

  @Test
  void oneInvoiceIsShownWhateverElseThePdfContains() {
    for (String kind : List.of("copies",
                               "attachments",
                               "no-invoice",
                               "revision",
                               "revision-object-stream")) {
      assertEquals("ok",
                   loadInvoices(kind),
                   kind);
      assertEquals("INV-A",
                   page.evaluate("() => document.getElementById('v').model.number"),
                   kind);
      assertEquals("factur-x.xml",
                   page.evaluate("() => document.getElementById('v').model.xmlFileName"),
                   kind);
    }
    // An order is shown, also with invoices as attachments.
    assertEquals("ok",
                 loadInvoices("order"));
    assertEquals("order-x.xml",
                 page.evaluate("() => document.getElementById('v').model.xmlFileName"));
    // A damaged invoice is not replaced by another file.
    assertEquals("error:xml",
                 loadInvoices("damaged"));
    assertNoProblems();
  }

  /**
   * Every kind of input at the limit and one byte beyond; text and Base64 count as the bytes they are.
   */
  @Test
  void everyKindOfInputHasTheLimit() {
    for (String kind : new String[] { "document", "report" }) {
      assertEquals("[]",
                   page.evaluate("""
                                 async kind => {
                                   const m = await import('/paniolo-visualizer.js');
                                   const text = new TextDecoder().decode(kind === 'document' ? await window.invoice('R-\u00e4\u20ac\ud83d\ude00')
                                                                                             : await window.reportOf('P-\u00e4\u20ac\ud83d\ude00')).trim();
                                   const bytes = new TextEncoder().encode(text);
                                   const base64 = btoa(Array.from(bytes, b => String.fromCharCode(b)).join(''));
                                   const inputs = {
                                     bytes: () => bytes,
                                     buffer: () => bytes.buffer.slice(0),
                                     view: () => new DataView(bytes.buffer.slice(0)),
                                     blob: () => new Blob([bytes]),
                                     response: () => new Response(bytes),
                                     numbers: () => Array.from(bytes, b => b << 24 >> 24),
                                     text: () => ' ' + text + ' ',
                                     base64: () => base64,
                                     lines: () => base64.replace(/.{76}/g, '$&\\r\\n')
                                   };
                                   const read = kind === 'document' ? m.parse : m.parseReport;
                                   const wrong = [];
                                   for (const [name, input] of Object.entries(inputs)) {
                                     for (const [less, expected] of [[0, 'ok'], [1, 'tooLarge']]) {
                                       m.inputLimits[kind + 'Bytes'] = bytes.length - less;
                                       const result = await read(input()).then(() => 'ok', e => e.code || e.message);
                                       if (result !== expected) {
                                         wrong.push(name + ' ' + less + ' ' + result);
                                       }
                                     }
                                   }
                                   return JSON.stringify(wrong);
                                 }
                                 """,
                                 kind),
                   kind);
    }
    assertNoProblems();
  }

  @Test
  void theDefaultLimitsAreThoseOfTheJavaApi() {
    assertEquals(PanioloVisualizer.DEFAULT_MAX_DOCUMENT_BYTES + "," + PanioloVisualizer.DEFAULT_MAX_REPORT_BYTES,
                 page.evaluate("""
                               async () => {
                                 const {inputLimits} = await import('/paniolo-visualizer.js');
                                 return inputLimits.documentBytes + ',' + inputLimits.reportBytes;
                               }
                               """));
  }

  /**
   * Whatever way a large document or report gets into the viewer, it says so and shows the next one.
   */
  @Test
  void everyWayIntoTheViewerHasTheLimit() {
    for (String way : new String[] { "load", "src", "drop", "choose" }) {
      assertEquals("Die Datei ist zu groß und wird nicht gelesen.|tooLarge|INVOICE-NEXT",
                   page.evaluate("""
                                 async way => {
                                   const v = document.getElementById('v');
                                   v.clear();
                                   window.events.length = 0;
                                   window.stubFetch();
                                   const pass = async bytes => {
                                     const file = new File([bytes], 'invoice.xml');
                                     if (way === 'load') {
                                       await v.load(bytes).catch(() => {});
                                     } else if (way === 'src') {
                                       const url = '/' + bytes.length + '-' + Math.random();
                                       v.setAttribute('src', url);
                                       window.answer(url, bytes);
                                     } else if (way === 'drop') {
                                       window.drop(v, file);
                                     } else {
                                       const transfer = new DataTransfer();
                                       transfer.items.add(file);
                                       const input = v.shadowRoot.querySelector('input[type=file]');
                                       input.files = transfer.files;
                                       input.dispatchEvent(new Event('change', {bubbles: true}));
                                     }
                                     await window.tick();
                                   };
                                   const bytes = await window.invoice('INVOICE-NEXT');
                                   await window.setLimits(bytes.length - 1, 1000000);
                                   await pass(bytes);
                                   const message = v.shadowRoot.querySelector('[role=alert] strong').textContent;
                                   const codes = window.events.map(e => e.replace('error:', '')).join();
                                   await window.setLimits(bytes.length, 1000000);
                                   await pass(bytes);
                                   window.fetch = window.realFetch;
                                   return [message, codes, v.model && v.model.number].join('|');
                                 }
                                 """,
                                 way),
                   way);
    }
    assertNoProblems();
  }

  @Test
  void aRefusedReportCanBeLoadedAgain() {
    for (String way : new String[] { "loadReport", "report-src", "drop", "together" }) {
      assertEquals("tooLarge|INVOICE-Q|REPORT-Q|false",
                   page.evaluate("""
                                 async way => {
                                   const v = document.createElement('paniolo-viewer');
                                   v.setAttribute('dropzone', '');
                                   document.body.appendChild(v);
                                   const codes = [];
                                   v.addEventListener('paniolo-error', e => codes.push(e.detail.code));
                                   window.stubFetch();
                                   const invoice = await window.invoice('INVOICE-Q');
                                   const report = await window.reportOf('REPORT-Q');
                                   await window.setLimits(1000000, report.length - 1);
                                   if (way === 'together') {
                                     await v.load(invoice, {report}).catch(() => {});
                                   } else {
                                     await v.load(invoice);
                                   }
                                   if (way === 'loadReport') {
                                     await v.loadReport(report).catch(() => {});
                                   } else if (way === 'report-src') {
                                     v.setAttribute('report-src', '/large');
                                     window.answer('/large', report);
                                   } else if (way === 'drop') {
                                     window.drop(v, new File([report], 'report.xml'));
                                   }
                                   await window.tick();
                                   await window.setLimits(1000000, report.length);
                                   await v.loadReport(report);
                                   window.fetch = window.realFetch;
                                   return [codes.join(), v.shadowRoot.textContent.includes('INVOICE-Q') ? v.model.number : 'missing',
                                           v.report.profile, !!v.shadowRoot.querySelector('.state.error')].join('|');
                                 }
                                 """,
                                 way),
                   way);
    }
    assertNoProblems();
  }

  /**
   * The content tells which file is the report, so all files are read; together they have a limit, too.
   */
  @Test
  void filesDroppedTogetherAreLimitedBeforeTheyAreRead() {
    assertEquals("tooLarge|3 files: more than 150 bytes|0",
                 page.evaluate("""
                               async () => {
                                 const v = document.getElementById('v');
                                 await window.setLimits(100, 50);
                                 let reads = 0;
                                 let detail = '';
                                 v.addEventListener('paniolo-error', e => detail = e.detail.code + '|' + e.detail.error.detail);
                                 const files = [60, 60, 60].map(size => new File([new Uint8Array(size)], 'x.xml'));
                                 const original = Blob.prototype.arrayBuffer;
                                 Blob.prototype.arrayBuffer = function () {
                                   reads++;
                                   return original.call(this);
                                 };
                                 window.drop(v, ...files);
                                 await window.tick();
                                 Blob.prototype.arrayBuffer = original;
                                 return detail + '|' + reads;
                               }
                               """));
  }

  @Test
  void anAnnouncedLengthBeyondTheLimitIsNotRead() {
    assertEquals("tooLarge|0|true",
                 page.evaluate("""
                               async () => {
                                 const {parse} = await import('/paniolo-visualizer.js');
                                 await window.setLimits(1000, 1000);
                                 let pulled = 0;
                                 let cancelled = false;
                                 const body = new ReadableStream({
                                   pull(controller) {
                                     pulled++;
                                     controller.enqueue(new Uint8Array(10));
                                   },
                                   cancel() {
                                     cancelled = true;
                                   }
                                 }, {highWaterMark: 0});
                                 const response = new Response(body, {headers: {'content-length': '1001'}});
                                 const code = await parse(response).then(() => 'ok', e => e.code);
                                 return [code, pulled, cancelled].join('|');
                               }
                               """));
  }

  @Test
  void anAnswerWithoutLengthEndsAtTheLimit() throws InterruptedException {
    var document = Endless.create();
    page.evaluate("() => window.setLimits(1048576, 1048576)");
    page.evaluate("url => document.getElementById('v').setAttribute('src', url)",
                  document.path);
    page.waitForFunction("window.events.includes('error:tooLarge')");
    document.awaitEnd();
    // The buffers of the connection hold some more than the viewer reads.
    assertTrue(document.written.get() < 64L << 20,
               "" + document.written.get());

    var report = Endless.create();
    page.evaluate("url => document.getElementById('v').setAttribute('report-src', url)",
                  report.path);
    page.waitForFunction("window.events.filter(e => e === 'error:tooLarge').length === 2");
    report.awaitEnd();
    assertEquals("ok",
                 load("invoice-ubl.xml"));
    assertNoProblems();
  }

  @Test
  void aNewChoiceAbortsAnOutdatedDownload() throws InterruptedException {
    String[] choices = { "v => v.setAttribute('src', '/samples/invoice-ubl.xml')",
                         "async v => v.load(await window.invoice('NEW'))",
                         "v => v.clear()",
                         "async v => window.drop(v, new File([await window.invoice('NEW')], 'new.xml'))" };
    page.evaluate("() => window.setLimits(1e12, 1e12)");
    for (String choice : choices) {
      var download = Endless.create();
      page.evaluate("url => { const v = document.getElementById('v'); v.removeAttribute('src'); v.clear(); window.events.length = 0; v.setAttribute('src', url); }",
                    download.path);
      download.awaitStart();
      page.evaluate("async () => (" + choice + ")(document.getElementById('v'))");
      download.awaitEnd();
      if (!choice.contains("clear")) {
        page.waitForFunction("window.events.length > 0");
        assertTrue(String.valueOf(page.evaluate("() => window.events.join()"))
                         .matches("load:[^,]+"),
                   choice);
      } else {
        assertEquals("",
                     page.evaluate("() => window.events.join()"));
      }
    }
    // Another report, or none, ends the download of a report, but not that of the document.
    for (String choice : new String[] { "async v => v.loadReport(await window.reportOf('NEW'))", "v => v.loadReport(null)" }) {
      var download = Endless.create();
      page.evaluate("async url => { const v = document.getElementById('v'); await v.load(await window.invoice('DOC')); window.events.length = 0; v.removeAttribute('report-src'); v.setAttribute('report-src', url); }",
                    download.path);
      download.awaitStart();
      page.evaluate("async () => { await (" + choice + ")(document.getElementById('v')); }");
      download.awaitEnd();
      assertEquals("|DOC",
                   page.evaluate("() => window.events.join() + '|' + document.getElementById('v').model.number"));
    }
    assertNoProblems();
  }

  /**
   * The size of a report is known before it is read; only its start is read to tell what it is.
   */
  @Test
  void aLargeReportFileIsRefusedBeforeItIsRead() {
    for (String kind : new String[] { "plain", "utf16", "late-root", "no-root" }) {
      assertEquals("true|0|tooLarge|INVOICE-Q|GOOD",
                   page.evaluate("""
                                 async kind => {
                                   const v = document.getElementById('v');
                                   await window.setLimits(10000000, 1000000);
                                   v.clear();
                                   await v.load(await window.invoice('INVOICE-Q'));
                                   window.events.length = 0;
                                   const text = new TextDecoder().decode(await window.reportOf('LARGE'));
                                   const at = text.indexOf('<report');
                                   const parts = {
                                     plain: () => [text, ' '.repeat(3000000)],
                                     utf16: () => [Uint8Array.of(0xff, 0xfe), new Uint8Array(Uint16Array.from(text.replace('UTF-8', 'UTF-16'), c => c.charCodeAt(0)).buffer),
                                                   new Uint8Array(Uint16Array.from(' '.repeat(1500000), c => c.charCodeAt(0)).buffer)],
                                     // the 65536th byte is within a character
                                     'late-root': () => [text.slice(0, at), '<!' + '--' + '\u20ac'.repeat(100000) + '-->', text.slice(at), ' '.repeat(3000000)],
                                     'no-root': () => [text.slice(0, at), '<!' + '--' + ' '.repeat(3000000) + '-->', text.slice(at)]
                                   }[kind]();
                                   let read = 0;
                                   let parsed = 0;
                                   const arrayBuffer = Blob.prototype.arrayBuffer;
                                   const parseFromString = DOMParser.prototype.parseFromString;
                                   Blob.prototype.arrayBuffer = function () {
                                     read += this.size;
                                     return arrayBuffer.call(this);
                                   };
                                   DOMParser.prototype.parseFromString = function (...args) {
                                     parsed++;
                                     return parseFromString.apply(this, args);
                                   };
                                   window.drop(v, new File(parts, 'report.xml'));
                                   for (let i = 0; i < 100 && !window.events.length; i++) {
                                     await window.tick();
                                   }
                                   Blob.prototype.arrayBuffer = arrayBuffer;
                                   DOMParser.prototype.parseFromString = parseFromString;
                                   const codes = window.events.map(e => e.replace('error:', '')).join();
                                   const small = kind === 'plain' ? read <= 65536 : read <= 65536 + 1000000;
                                   // the document is still there if the file is known to be a report
                                   if (kind === 'no-root') {
                                     await v.load(await window.invoice('INVOICE-Q'));
                                   }
                                   await v.loadReport(await window.reportOf('GOOD'));
                                   return [small, parsed, codes, v.model.number, v.report.profile].join('|');
                                 }
                                 """,
                                 kind),
                   kind);
    }
    assertNoProblems();
  }

  @Test
  void aLargeReportFileDoesNotHideTheDocumentChosenWithIt() {
    assertEquals("tooLarge|INVOICE-T|LARGE",
                 page.evaluate("""
                               async () => {
                                 const v = document.getElementById('v');
                                 const report = await window.reportOf('LARGE');
                                 const invoice = await window.invoice('INVOICE-T');
                                 await window.setLimits(1000000, report.length - 1);
                                 window.events.length = 0;
                                 window.drop(v, new File([report], 'report.xml'), new File([invoice], 'invoice.xml'));
                                 await window.tick();
                                 const codes = window.events.map(e => e.replace('error:', '')).join();
                                 await window.setLimits(1000000, report.length);
                                 await v.loadReport(report);
                                 return [codes, v.model.number, v.report.profile].join('|');
                               }
                               """));
    // A document may be larger than a report.
    assertEquals("load:INVOICE-U",
                 page.evaluate("""
                               async () => {
                                 const v = document.getElementById('v');
                                 await window.setLimits(1000000, 1000);
                                 window.events.length = 0;
                                 window.drop(v, new File([await window.invoice('INVOICE-U')], 'invoice.xml'));
                                 await window.tick();
                                 return window.events.join();
                               }
                               """));
    assertNoProblems();
  }

  /**
   * The files are read by InvoiceNamesTest of paniolo-facturx with the same results.
   */
  @Test
  void aFileWithSeveralNamesIsAnInvoiceByAnyOfThem() {
    for (String order : new String[] { "1", "2" }) {
      page.evaluate("() => document.getElementById('v').clear()");
      assertEquals("error:multipleInvoices",
                   load("two-names-different-" + order + ".pdf"),
                   order);
      assertFalse(viewerText().contains("INV-"),
                  order);
      assertEquals("ok",
                   load("two-names-attachment-" + order + ".pdf"),
                   order);
      assertEquals("INV-A",
                   page.evaluate("() => document.getElementById('v').model.number"),
                   order);
    }
    assertNoProblems();
  }

  @Test
  void aStandalonePageHasTheLimits() {
    page.navigate(base + "/standalone/valid");
    page.waitForFunction("document.querySelector('paniolo-viewer').report !== null");
    assertEquals(0L,
                 page.locator("paniolo-viewer [role=alert]")
                     .count());
    for (String kind : new String[] { "document", "report" }) {
      page.navigate(base + "/standalone/" + kind);
      page.locator("paniolo-viewer [role=alert]")
          .waitFor();
      String text = page.locator("paniolo-viewer [role=alert]")
                        .innerText();
      assertTrue(text.contains("Die Datei ist zu groß") && text.contains(kind + ": more than 100 bytes"),
                 text);
    }
    assertNoProblems();
  }

  @Test
  void aStandalonePageShowsAVerdictOnlyForATrustedReportOfItsDocument() {
    var expected = Map.of("foreign",
                          "Prüfbericht gehört nicht zu diesem Dokument",
                          "bound",
                          "Prüfbericht separat geladen",
                          "bound-trusted",
                          "Ungültig · 19");
    for (var entry : expected.entrySet()) {
      page.navigate(base + "/standalone/" + entry.getKey());
      page.locator("paniolo-viewer .chip.report")
          .waitFor();
      assertEquals(entry.getValue(),
                   page.locator("paniolo-viewer .chip.report")
                       .innerText()
                       .strip(),
                   entry.getKey());
    }
    assertNoProblems();
  }
}
