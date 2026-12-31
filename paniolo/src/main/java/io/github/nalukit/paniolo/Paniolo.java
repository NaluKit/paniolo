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
package io.github.nalukit.paniolo;

import io.github.nalukit.paniolo.config.FacturXProfile;
import io.github.nalukit.paniolo.config.FacturXResult;
import io.github.nalukit.paniolo.config.FacturXVersion;
import io.github.nalukit.paniolo.config.InvoiceSyntax;
import io.github.nalukit.paniolo.config.PdfAttachment;
import io.github.nalukit.paniolo.config.PdfAttachmentLimits;
import io.github.nalukit.paniolo.config.PdfLayout;
import io.github.nalukit.paniolo.config.PdfProfile;
import io.github.nalukit.paniolo.config.PdfaScriptCache;
import io.github.nalukit.paniolo.config.PdfProducer;
import io.github.nalukit.paniolo.config.UnknownDocumentHandling;
import io.github.nalukit.paniolo.model.Invoice;
import io.github.nalukit.paniolo.model.base.PanioloBase;
import io.github.nalukit.paniolo.model.common.ProcessControl;
import io.github.nalukit.paniolo.model.despatch.DespatchAdvice;
import io.github.nalukit.paniolo.model.order.Order;
import io.github.nalukit.paniolo.model.quotation.Quotation;
import io.github.nalukit.paniolo.model.order.OrderXProfile;
import io.github.nalukit.paniolo.model.util.PanioloStopWatch;
import io.github.nalukit.paniolo.rules.facturx.FacturXRules;
import io.github.nalukit.paniolo.rules.xrechnung.XrechnungRules;
import io.github.nalukit.paniolo.spi.FacturXSupport;
import io.github.nalukit.paniolo.spi.PdfLayoutSupport;
import io.github.nalukit.paniolo.spi.PdfaSupport;
import io.github.nalukit.paniolo.validation.InvoiceValidator;
import io.github.nalukit.paniolo.validation.Severity;
import io.github.nalukit.paniolo.validation.ValidatedDocument;
import io.github.nalukit.paniolo.validation.ValidationException;
import io.github.nalukit.paniolo.validation.ValidationMessage;
import io.github.nalukit.paniolo.validation.ValidationProfile;
import io.github.nalukit.paniolo.validation.ValidationResult;
import io.github.nalukit.paniolo.validation.ValidationStatistics;
import io.github.nalukit.paniolo.validation.XrechnungScenario;
import io.github.nalukit.paniolo.validation.XrechnungSpecification;
import io.github.nalukit.paniolo.xml.ExportVariant;
import io.github.nalukit.paniolo.xml.ImportResult;
import io.github.nalukit.paniolo.xml.InvoiceXmlReader;
import io.github.nalukit.paniolo.xml.InvoiceXmlWriter;
import io.github.nalukit.paniolo.xml.ReadMode;
import io.github.nalukit.paniolo.xml.ReadResult;
import io.github.nalukit.paniolo.xml.cii.CiiDespatchAdviceReader;
import io.github.nalukit.paniolo.xml.cii.CiiDespatchAdviceWriter;
import io.github.nalukit.paniolo.xml.cii.CiiInvoiceReader;
import io.github.nalukit.paniolo.xml.cii.CiiInvoiceWriter;
import io.github.nalukit.paniolo.xml.cii.OrderXReader;
import io.github.nalukit.paniolo.xml.cii.OrderXWriter;
import io.github.nalukit.paniolo.xml.cii.ZugferdV1InvoiceReader;
import io.github.nalukit.paniolo.xml.ubl.DespatchAdviceReader;
import io.github.nalukit.paniolo.xml.ubl.DespatchAdviceWriter;
import io.github.nalukit.paniolo.xml.ubl.UblInvoiceReader;
import io.github.nalukit.paniolo.xml.ubl.UblInvoiceWriter;
import io.github.nalukit.paniolo.xml.util.SpecificationGenerations;
import io.github.nalukit.paniolo.xml.util.XmlDocuments;

import javax.xml.namespace.QName;
import javax.xml.stream.XMLStreamConstants;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamReader;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.Reader;
import java.io.StringReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.ServiceLoader;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.function.UnaryOperator;

/**
 * Single entry point (facade) for writing, reading, converting and validating electronic business
 * documents: XRechnung / EN 16931 invoices in UBL and CII, Factur-X / ZUGFeRD hybrid PDFs, Order-X
 * orders and despatch advices (delivery notes) in UBL and CIDA. Quotations are rendered as PDF;
 * their model provides conversion to invoices and has no XML syntax.
 *
 * <h2>Getting started</h2>
 *
 * <p>Create one instance and share it across your application. Instances are immutable and
 * thread-safe; the expensive part, compiling the XML schemas and Schematron rules, happens lazily on
 * the first validation of each document type and is cached afterwards; see
 * <em>Compiled rules</em> below and the section on memory and heap sizing in the README. Reading and
 * writing never compile anything and are cheap from the first call.
 *
 * <pre>{@code
 * Paniolo paniolo = Paniolo.create();                        // official XRechnung rules, packaged
 *
 * String xml = paniolo.toXml(invoice, InvoiceSyntax.UBL);    // model -> XML
 * ValidationResult result = paniolo.validate(xml);           // document type detected automatically
 * if (!result.isValid()) {
 *   result.messages().forEach(m -> System.out.println(m.ruleId() + ": " + m.message()));
 * }
 * Invoice read = paniolo.read(xml);                          // XML -> model, UBL or CII detected
 * }</pre>
 *
 * <h2>Overview of the convenience methods</h2>
 *
 * <table>
 *   <caption>Methods by task</caption>
 *   <tr><th>Task</th><th>Methods</th></tr>
 *   <tr><td>Create an instance</td>
 *       <td>{@link #create()}, {@link #builder()}, {@link #warmUp()}</td></tr>
 *   <tr><td>Write an invoice (UBL / CII)</td>
 *       <td>{@link #toXml(Invoice, InvoiceSyntax)}, {@link #toBytes(Invoice, InvoiceSyntax)}</td></tr>
 *   <tr><td>Read an invoice (UBL, CII, ZUGFeRD 1.0, Factur-X PDF)</td>
 *       <td>{@link #read(String)}, {@link #read(byte[])}, {@link #read(InputStream)} and the
 *           variants with {@link ReadMode}</td></tr>
 *   <tr><td>Import a received invoice with its original XML and stated amounts</td>
 *       <td>{@link #importInvoice(byte[], ReadMode)},
 *           {@link #export(ImportResult, ExportVariant, InvoiceSyntax)}</td></tr>
 *   <tr><td>Validate an invoice</td>
 *       <td>{@link #validate(String)}, {@link #validate(byte[])}, {@link #validate(InputStream)},
 *           {@link #validate(byte[], ValidationProfile.Syntax)},
 *           {@link #validate(byte[], FacturXProfile)}, {@link #validate(Invoice, InvoiceSyntax)}</td></tr>
 *   <tr><td>Inspect a document</td>
 *       <td>{@link #detect(String)}, {@link #detect(byte[])}, {@link #isPdf(byte[])},
 *           {@link #isEInvoice(byte[])}, {@link #probe(byte[])}</td></tr>
 *   <tr><td>Factur-X / ZUGFeRD PDF</td>
 *       <td>{@link #toFacturX(Invoice, byte[], FacturXProfile)},
 *           {@link #embedXml(byte[], byte[], FacturXProfile)} and
 *           {@link #embedXml(byte[], byte[], FacturXProfile, List)} for existing XML,
 *           {@link #toFacturX(Invoice, byte[], FacturXProfile, List)},
 *           {@link #toFacturX(Invoice, FacturXProfile)},
 *           {@link #toFacturX(Invoice, FacturXProfile, PdfLayout, List)}, {@link #extractXml(byte[])},
 *           {@link #attachments(byte[])}, {@link #producer(byte[])}</td></tr>
 *   <tr><td>Visual PDF (rendered, PDF/A-3b by default)</td>
 *       <td>{@link #toPdf(Invoice)}, {@link #toPdf(Invoice, PdfLayout)}, {@link #toPdf(Order)},
 *           {@link #toPdf(Order, PdfLayout)}, {@link #toPdf(Quotation)},
 *           {@link #toPdf(Quotation, PdfLayout)}, {@link #toPdf(DespatchAdvice)},
 *           {@link #toPdf(DespatchAdvice, PdfLayout)}, {@link #toOrderXPdf(Order)},
 *           {@link #toOrderXPdf(Order, PdfLayout, List)}, {@link #toDespatchAdvicePdf(DespatchAdvice)},
 *           {@link #toDespatchAdvicePdf(DespatchAdvice, PdfLayout, List)}</td></tr>
 *   <tr><td>Validation report as PDF</td>
 *       <td>{@link #toReportPdf(ValidationResult, String, byte[])},
 *           {@link #toReportPdf(ValidationResult, String, byte[], PdfLayout)}</td></tr>
 *   <tr><td>ZUGFeRD 1.0 migration</td>
 *       <td>{@link #migrateZugferd1(byte[])}, {@link #migrateZugferd1(byte[], FacturXProfile)}</td></tr>
 *   <tr><td>Order-X</td>
 *       <td>{@link #toOrderX(Order)}, {@link #toOrderXBytes(Order)}, {@link #toOrderXPdf(Order, byte[])},
 *           {@link #toOrderXPdf(Order, byte[], List)}, {@link #readOrder(byte[])},
 *           {@link #readOrder(byte[], boolean)}, {@link #readOrder(String)},
 *           {@link #validateOrder(byte[])}, {@link #extractOrderXml(byte[])}</td></tr>
 *   <tr><td>Despatch advice (delivery note)</td>
 *       <td>{@link #toDespatchAdvice(DespatchAdvice)}, {@link #toDespatchAdviceBytes(DespatchAdvice)},
 *           {@link #toCiiDespatchAdvice(DespatchAdvice)},
 *           {@link #toCiiDespatchAdviceBytes(DespatchAdvice)},
 *           {@link #toDespatchAdvicePdf(DespatchAdvice, byte[])},
 *           {@link #toDespatchAdvicePdf(DespatchAdvice, byte[], List)},
 *           {@link #readDespatchAdvice(byte[])}, {@link #readDespatchAdvice(byte[], boolean)},
 *           {@link #validateDespatchAdvice(byte[])},
 *           {@link #extractDespatchAdviceXml(byte[])}</td></tr>
 * </table>
 *
 * <h2>Optional modules</h2>
 *
 * <p>The facade itself has no PDF dependency. PDF features are discovered at runtime with
 * {@link ServiceLoader}; add the modules you need to the classpath:
 * <ul>
 *   <li>{@code io.github.nalukit:paniolo-facturx} &ndash; required by every method that reads, writes,
 *       inspects, or renders a PDF (Factur-X / ZUGFeRD, Order-X PDF, PDF delivery note); also renders
 *       the visual PDF/A document of invoices, orders, quotations, and despatch advices for the
 *       {@code toPdf} methods, {@link #toFacturX(Invoice, FacturXProfile, PdfLayout, List)},
 *       {@link #toOrderXPdf(Order, PdfLayout, List)}, and
 *       {@link #toDespatchAdvicePdf(DespatchAdvice, PdfLayout, List)}. Without it these methods
 *       throw an {@link IllegalStateException} naming the missing dependency.</li>
 *   <li>{@code io.github.nalukit:paniolo-pdfa} &ndash; optional; adds the PDF/A conformance check
 *       (ISO 19005) to the validation of PDFs. Without it the result carries the information
 *       {@code PDFA-NOT-CHECKED}.</li>
 * </ul>
 *
 * <h2>PDFs of your own</h2>
 *
 * <p>The methods that embed XML into a given PDF ({@code toFacturX}, {@code embedXml},
 * {@code toOrderXPdf}, {@code toDespatchAdvicePdf}) and {@link #migrateZugferd1(byte[])} take its pages
 * and everything that belongs to them over into the result:
 * <ul>
 *   <li><b>Active content is rejected</b> with an {@link IllegalArgumentException} that names it and its
 *       location: JavaScript, actions that start by themselves, for example when the document is opened
 *       or printed, actions that start programs, open other files, send or change forms, or play media,
 *       every unknown type of action, XFA forms, and annotations with sound, video, or 3D. Links and
 *       bookmarks to a place in the document or to a web address are allowed, as is a place to show
 *       when the document is opened. Files embedded in the PDF and attachments are not looked into.</li>
 *   <li><b>PDF/A is only read from the metadata.</b> The PDF must declare PDF/A-1, -2, or -3; whether it
 *       conforms is not checked. This is meant for PDFs from a source you trust. For others, use
 *       {@link Builder#strictPdfTemplates(boolean)}, which checks the PDF and the result.</li>
 * </ul>
 *
 * <p>Pass on a result only if its validation says that it is valid: {@link #validate(byte[])} for an
 * invoice, {@link #validateOrder(byte[])}, {@link #validateDespatchAdvice(byte[])}, or for
 * {@code embedXml} the {@link FacturXResult}. Have {@code paniolo-pdfa} on the classpath: without the
 * module the result can be valid although PDF/A was not checked ({@code PDFA-NOT-CHECKED}).
 *
 * <h2>Rules</h2>
 *
 * <p>The official KoSIT XRechnung validator configuration (which also contains the EN 16931 rules and
 * the UBL / CII schemas) is packaged in {@code paniolo-rules} and used by default, together
 * with the official Factur-X / ZUGFeRD, ZUGFeRD 1.0, French EXTENDED-CTC-FR and Order-X rules.
 * Alternative rule bundles can be configured with the {@link Builder}. Peppol BIS Despatch Advice
 * rules are not packaged and must be supplied through {@link Builder#despatchAdviceRules(Path)}.
 *
 * <h2>Optional checks</h2>
 *
 * <p>The {@link Builder} switches on behavior that is off by default: an additional recalculation
 * of invoice amounts ({@link Builder#calculationCheck(boolean)}), the rules of EN 16931 in addition
 * to those of the Factur-X profiles BASIC and EN 16931 ({@link Builder#en16931Check(boolean)}),
 * execution statistics of the rules for audits ({@link Builder#ruleStatistics(boolean)}), the PDF/A
 * check of PDFs into which XML is embedded ({@link Builder#strictPdfTemplates(boolean)}), and a
 * compatibility mode that reports documents of unknown type as invalid instead of throwing
 * ({@link Builder#unknownDocuments(UnknownDocumentHandling)}). Only the check against EN 16931 can
 * make a supported document invalid that is valid without it.
 *
 * <h2>Compiled rules</h2>
 *
 * <p>Rules are compiled on first use. The validators of the <em>packaged</em> rules are shared by all
 * instances of the same class loader, so several separately built instances with the same
 * configuration compile each rule set once and hold it once. Instances share a validator only if
 * it is equal in every respect that affects compilation and results: document type, rule set,
 * XRechnung version and scenario, severity mode and {@link Builder#ruleStatistics(boolean)}.
 * Invoices, documents and reports are never shared. The shared validators are held strongly up to
 * a capacity ({@link #validatorCacheCapacity()}, system property {@value #VALIDATOR_CACHE_CAPACITY});
 * beyond it the validator used least recently is dropped and compiled again when it is next needed.
 * The default capacity is one validator per 64 MiB of maximum heap, at least 4 and at most 32: a
 * compiled validator of the packaged rules retains about 20 MiB, so the cache stays below about a
 * third of the heap. At most {@value #DEFAULT_VALIDATOR_COMPILATION_LIMIT} different validators are
 * compiled at the same time ({@link #validatorCompilationLimit()}, system property
 * {@value #VALIDATOR_COMPILATION_LIMIT}), so the temporary memory of compilations does not add up;
 * concurrent requests of the same validator wait for one compilation. Validation with compiled
 * validators is not limited. Both properties are read once, when the class is loaded.
 *
 * <p>Rules configured with the {@link Builder} ({@link Builder#rules(Path)},
 * {@link Builder#facturXRules(Path)}, {@link Builder#extendedCtcFrRules(Path)},
 * {@link Builder#orderXRules(Path)}, {@link Builder#despatchAdviceRules(Path)}) are not shared:
 * each instance compiles them for itself and holds them softly, so the JVM may reclaim them under
 * heap pressure. To share them, share the instance.
 *
 * <h2>Document sizes and settings</h2>
 *
 * <p>The defaults are far above the sizes of usual invoices, orders, and despatch advices. System
 * properties change some of them, as stated below; they are read for every document.
 * <ul>
 *   <li><b>XML:</b> up to {@link #maxXmlBytes()} bytes, by default {@value #DEFAULT_MAX_XML_BYTES}
 *       (20 MiB), for a byte array, a string (counted in UTF-8), a stream, and the XML in a PDF.
 *       Attachments inside the XML count. The system property {@value #MAX_XML_BYTES} changes the
 *       value, e.g. {@code -Dpaniolo.xml.maxBytes=52428800} for 50 MiB. Elements may be nested up to
 *       256 levels deep.</li>
 *   <li><b>File size of a PDF:</b> up to {@link #maxPdfBytes()} bytes, by default
 *       {@value #DEFAULT_MAX_PDF_BYTES} (100 MiB), for a byte array and a stream; the system property
 *       {@value #MAX_PDF_BYTES} changes the value. A larger PDF is not parsed. Of a stream, at most one
 *       byte more is read; only if the header {@code %PDF-} does not begin and end within that range, up to
 *       1,029 bytes are read to find it. {@link #validate(byte[])} reports the {@code FATAL} finding
 *       {@code PANIOLO-PDF-SIZE}, and {@link #probe(byte[])} returns an empty result.</li>
 *   <li><b>Attachments of a PDF:</b> up to {@value PdfAttachmentLimits#MAX_COUNT} files with up to
 *       {@value PdfAttachmentLimits#MAX_BYTES} bytes (100 MiB) each and
 *       {@value PdfAttachmentLimits#MAX_TOTAL_BYTES} bytes (256 MiB) together, for embedding and for
 *       {@link #attachments(byte[])}. More are refused before the PDF is parsed or rendered.</li>
 *   <li><b>Numbers:</b> amounts and quantities have the form of {@code xs:decimal}, i.e. no exponent,
 *       and up to 64 characters. {@link #validate(byte[])} reports a longer one as {@code FATAL}
 *       finding {@code PANIOLO-NUMBER-LENGTH}. Writing XML rejects a number of the model that has more
 *       characters without exponent.</li>
 *   <li><b>VAT breakdowns:</b> up to {@value #DEFAULT_MAX_VAT_BREAKDOWNS} in a document to validate
 *       (system property {@value #MAX_VAT_BREAKDOWNS}). With more than 10, their number multiplied by
 *       the number of lines, allowances, and charges may be up to
 *       {@value #DEFAULT_MAX_VAT_COMPARISONS} (system property {@value #MAX_VAT_COMPARISONS}).
 *       Otherwise {@link #validate(byte[])} reports the {@code FATAL} finding
 *       {@code PANIOLO-VAT-BREAKDOWNS}.</li>
 *   <li><b>Lines:</b> any number. Sub-lines of the profile EXTENDED may be nested up to 100 levels
 *       deep; the finding is {@code PANIOLO-LINE-DEPTH}.</li>
 *   <li><b>PDF:</b> a PDF contains exactly one invoice. If it contains several different ones, it is not
 *       read, and {@link #validate(byte[])} reports {@code FX-MULTIPLE-INVOICES}. Reading and the PDF/A
 *       check support PDFs with the extent of business documents; a PDF whose structure, contents,
 *       fonts, or metadata are far more extensive is rejected or reported as {@code PDFA-LIMIT}. PDFs
 *       embedded in it count as well.</li>
 *   <li><b>Findings:</b> the validation ends after 1,000 findings of the XML schema, or after
 *       {@value #DEFAULT_MAX_FINDINGS} findings of the Schematron rules (system property
 *       {@value #MAX_FINDINGS}), whatever their severity, with the {@code FATAL} finding
 *       {@code PANIOLO-FINDINGS}: the findings before it are listed, further ones are unknown. It also
 *       ends if the texts of the findings of the rules have more than 1,000 characters for each finding
 *       allowed. A report as PDF shows at most 1,000 findings, chosen by severity, shortens very long
 *       ones, and says so.</li>
 *   <li><b>Rules:</b> if the rules cannot be evaluated for the values of a document, for example because
 *       an amount is stated twice, the validation reports the {@code FATAL} finding
 *       {@code PANIOLO-RULES}.</li>
 *   <li><b>Texts of a visual document:</b> the methods that render an invoice, order, quotation, or
 *       despatch advice as PDF, such as {@link #toPdf(Invoice)}, accept texts of up to
 *       {@link #maxPdfTextLength()} characters together, by default
 *       {@value #DEFAULT_MAX_PDF_TEXT_LENGTH}, about 300 pages. All texts of the document count, such as
 *       notes, payment terms, names, and descriptions, but not the content of attachments. The system
 *       property {@value #MAX_PDF_TEXT_LENGTH} changes the value. The details of the sender must fit
 *       into the page footer. A longer document is not shortened but rejected; reading, importing, and
 *       validating it is not affected.</li>
 * </ul>
 *
 * <p>For a document beyond these values, methods that return the model, the XML, or a PDF throw an
 * {@link IllegalArgumentException} that names the value; the validation methods report the finding
 * named above, or {@code XML-PARSE} for the size and nesting of the XML.
 *
 * <p>The PDF/A check of a large PDF can need several hundred megabytes of heap. If the memory is not
 * sufficient, the validation reports the {@code FATAL} finding {@code PDFA-MEMORY}; the conformance is
 * unknown then. The time to validate grows with the size of the document and the number of its
 * findings, and Paniolo sets no time limit. An application with a time budget runs the call in an
 * executor with a timeout.
 *
 * <h2>Errors</h2>
 *
 * <p>All methods follow the same conventions, so they are not repeated in every method:
 * <ul>
 *   <li>{@code null} arguments are rejected with a {@link NullPointerException} naming the
 *       parameter, unless a parameter is documented as nullable.</li>
 *   <li>Content that cannot be processed (unknown root element, malformed XML when detecting the
 *       type, content the model cannot carry) is rejected with an {@link IllegalArgumentException}
 *       whose message says what is wrong. The validation methods that detect the type report such
 *       documents as invalid instead with {@link UnknownDocumentHandling#REPORT_INVALID}.</li>
 *   <li>Business rule violations are <em>not</em> exceptions: validation methods return a
 *       {@link ValidationResult}; check {@link ValidationResult#isValid()}.</li>
 *   <li>I/O errors while reading an {@link InputStream} are thrown as {@link UncheckedIOException}.</li>
 * </ul>
 */
public final class Paniolo
    extends PanioloBase {
  /**
   * System property with the number of compiled validators of the packaged rules that all instances
   * hold together; by default one per 64 MiB of maximum heap, at least 4 and at most 32.
   */
  public static final  String                               VALIDATOR_CACHE_CAPACITY            = "paniolo.validatorCache.capacity";
  /**
   * System property with the number of different validators of the packaged rules that are
   * compiled at the same time; default {@value #DEFAULT_VALIDATOR_COMPILATION_LIMIT}.
   */
  public static final  String                               VALIDATOR_COMPILATION_LIMIT         = "paniolo.validatorCache.compilationLimit";
  /**
   * Default of {@link #VALIDATOR_COMPILATION_LIMIT}.
   */
  public static final  int                                  DEFAULT_VALIDATOR_COMPILATION_LIMIT = 1;
  /**
   * System property with the largest XML of a received document in bytes; default
   * {@value #DEFAULT_MAX_XML_BYTES}. It is read for every document.
   */
  public static final  String                               MAX_XML_BYTES                       = XmlDocuments.MAX_BYTES_PROPERTY;
  /**
   * Default of {@link #MAX_XML_BYTES}: 20 MiB.
   */
  public static final  int                                  DEFAULT_MAX_XML_BYTES               = XmlDocuments.DEFAULT_MAX_BYTES;
  /**
   * System property with the largest PDF that is read, in bytes; default
   * {@value #DEFAULT_MAX_PDF_BYTES}. It is read for every document.
   */
  public static final  String                               MAX_PDF_BYTES                       = "paniolo.pdf.maxBytes";
  /**
   * Default of {@link #MAX_PDF_BYTES}: 100 MiB.
   */
  public static final  int                                  DEFAULT_MAX_PDF_BYTES               = 100 * 1024 * 1024;
  /**
   * System property with the most characters that all texts of a document may have together to be
   * rendered as PDF; default {@value #DEFAULT_MAX_PDF_TEXT_LENGTH}. It is read for every document.
   */
  public static final  String                               MAX_PDF_TEXT_LENGTH                 = "paniolo.pdf.maxTextLength";
  /**
   * Default of {@link #MAX_PDF_TEXT_LENGTH}, about 300 pages of text.
   */
  public static final  int                                  DEFAULT_MAX_PDF_TEXT_LENGTH         = 2_000_000;
  /**
   * System property with the most VAT breakdowns of a document to validate; default
   * {@value #DEFAULT_MAX_VAT_BREAKDOWNS}. It is read for every document.
   */
  public static final  String                               MAX_VAT_BREAKDOWNS                  = "paniolo.validation.maxVatBreakdowns";
  /**
   * Default of {@link #MAX_VAT_BREAKDOWNS}. Real invoices have up to about five.
   */
  public static final  int                                  DEFAULT_MAX_VAT_BREAKDOWNS          = 200;
  /**
   * System property with the largest number of VAT breakdowns multiplied by the number of lines,
   * allowances, and charges of a document to validate; default {@value #DEFAULT_MAX_VAT_COMPARISONS}.
   * It applies to documents with more than 10 breakdowns and is read for every document.
   */
  public static final  String                               MAX_VAT_COMPARISONS                 = "paniolo.validation.maxVatComparisons";
  /**
   * Default of {@link #MAX_VAT_COMPARISONS}, e.g. 40 breakdowns and 5,000 lines.
   */
  public static final  int                                  DEFAULT_MAX_VAT_COMPARISONS         = 200_000;
  /**
   * System property with the most findings of the Schematron rules for one document; default
   * {@value #DEFAULT_MAX_FINDINGS}. The texts of the findings may have 1,000 characters each on
   * average. It is read for every document.
   */
  public static final  String                               MAX_FINDINGS                        = "paniolo.validation.maxFindings";
  /**
   * Default of {@link #MAX_FINDINGS}.
   */
  public static final  int                                  DEFAULT_MAX_FINDINGS                = 10_000;
  /**
   * The largest limit of a stream; an array cannot have {@link Integer#MAX_VALUE} elements.
   */
  private static final int                                  LARGEST_ARRAY                       = Integer.MAX_VALUE - 16;
  /**
   * The PDF header may follow up to 1024 bytes of leading garbage.
   */
  private static final int                                  PDF_HEADER_RANGE                    = 1024 + 5;
  private static final String                               UBL                   ="urn:oasis:names:specification:ubl:schema:xsd:";
  private static final String                               CII                   = "urn:un:unece:uncefact:data:standard:CrossIndustryInvoice:100";
  private static final String                               RAM                   = "urn:un:unece:uncefact:data:standard:ReusableAggregateBusinessInformationEntity:100";
  private static final ZugferdV1InvoiceReader               ZUGFERD_1             = new ZugferdV1InvoiceReader();
  private static final OrderXWriter                         ORDER_WRITER          = new OrderXWriter();
  private static final OrderXReader                         ORDER_READER          = new OrderXReader();
  private static final DespatchAdviceWriter                 DESPATCH_WRITER       = new DespatchAdviceWriter();
  private static final DespatchAdviceReader                 DESPATCH_READER       = new DespatchAdviceReader();
  private static final CiiDespatchAdviceWriter              CIDA_WRITER           = new CiiDespatchAdviceWriter();
  private static final CiiDespatchAdviceReader              CIDA_READER           = new CiiDespatchAdviceReader();
  /**
   * Profile name of the result of an undetectable document with
   * {@link UnknownDocumentHandling#REPORT_INVALID}.
   */
  static final         String                               UNKNOWN_DOCUMENT      = "Unknown document";
  /**
   * Position of the specification identifier (BT-24) in a CII invoice.
   */
  private static final String                               GUIDELINE_LOCATION    = "/rsm:CrossIndustryInvoice/rsm:ExchangedDocumentContext/ram:GuidelineSpecifiedDocumentContextParameter/ram:ID";
  /**
   * End of the profile name of a result that contains the findings of
   * {@link Builder#en16931Check(boolean)}.
   */
  private static final String                               EN16931_CHECK_NAME    = " + EN 16931";
  private final        Supplier<Path>                       rules;
  private final        Supplier<List<XrechnungSpecification>> xrechnungSpecificationsSource;
  private volatile     List<XrechnungSpecification>         xrechnungSpecifications;
  private final        Supplier<Path>                       facturXRules;
  private final        Supplier<Path>                       franceRules;
  private final        Supplier<Path>                       orderXRules;
  private final        Path                                 despatchAdviceRules;
  private final        boolean                              calculationCheck;
  private final        boolean                              en16931Check;
  private final        boolean                              ruleStatistics;
  private final        boolean                              strictPdfTemplates;
  private final        UnknownDocumentHandling              unknownDocuments;
  private final        PdfaScriptCache                      pdfaScriptCache;
  private final        String                               xrechnungRelease;
  private final        String                               facturXRelease;
  private final        String                               orderXRelease;
  private final        FacturXVersion                       facturXVersion;
  private final        Map<InvoiceSyntax, InvoiceXmlWriter> writers;
  private final        Map<InvoiceSyntax, InvoiceXmlReader> readers               = new EnumMap<>(Map.of(InvoiceSyntax.UBL,
                                                                                                         new UblInvoiceReader(),
                                                                                                         InvoiceSyntax.CII,
                                                                                                         new CiiInvoiceReader()));
  private final        Map<Object, SoftLazy<InvoiceValidator>> validators            = new ConcurrentHashMap<>();
  private final        Set<RuleSource>                      packagedSources;
  /**
   * Validators of the packaged rules, shared by all instances of this class loader; see
   * {@link #VALIDATOR_CACHE_CAPACITY} and {@link #VALIDATOR_COMPILATION_LIMIT}.
   */
  private static final SharedCache<SharedValidatorKey, InvoiceValidator> SHARED_VALIDATORS =
      new SharedCache<>(XmlDocuments.positiveProperty(Paniolo.VALIDATOR_CACHE_CAPACITY,
                                                      defaultValidatorCacheCapacity(Runtime.getRuntime()
                                                                                           .maxMemory())),
                        XmlDocuments.positiveProperty(Paniolo.VALIDATOR_COMPILATION_LIMIT,
                                                      Paniolo.DEFAULT_VALIDATOR_COMPILATION_LIMIT));

  private Paniolo(Supplier<Path> rules,
                  Supplier<List<XrechnungSpecification>> xrechnungSpecifications,
                  FacturXVersion facturXVersion,
                  Supplier<Path> facturXRules,
                  Supplier<Path> franceRules,
                  Supplier<Path> orderXRules,
                  Path despatchAdviceRules,
                  boolean calculationCheck,
                  boolean en16931Check,
                  boolean ruleStatistics,
                  boolean strictPdfTemplates,
                  UnknownDocumentHandling unknownDocuments,
                  PdfaScriptCache pdfaScriptCache,
                  String xrechnungRelease,
                  String facturXRelease,
                  String orderXRelease,
                  Set<RuleSource> packagedSources) {
    this.packagedSources     = Set.copyOf(packagedSources);
    this.rules               = rules;
    this.xrechnungSpecificationsSource = xrechnungSpecifications;
    this.facturXVersion      = facturXVersion;
    this.writers             = new EnumMap<>(Map.of(InvoiceSyntax.UBL,
                                                    new UblInvoiceWriter(),
                                                    InvoiceSyntax.CII,
                                                    new CiiInvoiceWriter(facturXVersion)));
    this.facturXRules        = facturXRules;
    this.franceRules         = franceRules;
    this.orderXRules         = orderXRules;
    this.despatchAdviceRules = despatchAdviceRules;
    this.calculationCheck    = calculationCheck;
    this.en16931Check        = en16931Check;
    this.ruleStatistics      = ruleStatistics;
    this.strictPdfTemplates  = strictPdfTemplates;
    this.unknownDocuments    = unknownDocuments;
    this.pdfaScriptCache     = pdfaScriptCache;
    this.xrechnungRelease    = xrechnungRelease;
    this.facturXRelease      = facturXRelease;
    this.orderXRelease       = orderXRelease;
  }

  /**
   * Releases the PDF/A rules veraPDF compiled and cached for the <em>calling</em> thread, e.g. at
   * the end of a batch or before a worker thread is returned to its pool. Later PDF/A checks on the
   * thread compile them again.
   *
   * <pre>{@code
   * try {
   *   for (byte[] pdf : batch) {
   *     results.add(paniolo.validate(pdf));
   *   }
   * } finally {
   *   Paniolo.releasePdfaScriptCache();   // on the thread that validated the batch
   * }
   * }</pre>
   *
   * <p>veraPDF keeps the compiled rules per thread, so the method must run on the thread that ran
   * the checks; it cannot release the caches of other threads, and a separate cleanup thread
   * releases nothing. It is safe to call at any time, also with empty caches or without
   * {@code paniolo-pdfa}, where it does nothing. It also clears rules compiled by other veraPDF
   * validations on the same thread. To release after every check, configure
   * {@link Builder#pdfaScriptCache(PdfaScriptCache)} with
   * {@link PdfaScriptCache#CLEAR_AFTER_CHECK} instead.
   */
  public static void releasePdfaScriptCache() {
    PdfaHolder.SUPPORT.ifPresent(PdfaSupport::releaseThreadCaches);
  }

  /**
   * Returns whether the given bytes are a PDF document, judged by the PDF header {@code %PDF-}.
   *
   * <p>Like PDF readers, the check tolerates up to 1024 bytes of leading garbage before the header.
   * It looks at the header only; it does not prove that the document is complete, readable or
   * PDF/A. The method is cheap and needs no optional module, so it is a good way to dispatch
   * incoming files:
   *
   * <pre>{@code
   * byte[] received = Files.readAllBytes(path);
   * if (Paniolo.isPdf(received)) {
   *   byte[] xml = paniolo.extractXml(received);   // hybrid invoice, needs paniolo-facturx
   * }
   * }</pre>
   *
   * <p>The methods of this class that accept "XML or PDF" use this check internally, so you do not
   * need to call it before {@link #read(byte[])} or {@link #validate(byte[])}.
   *
   * @param content the document content; must not be {@code null}
   * @return {@code true} if the content starts with a PDF header, {@code false} otherwise (also for
   * empty content)
   * @throws NullPointerException if {@code content} is {@code null}
   */
  public static boolean isPdf(byte[] content) {
    // The PDF header may follow up to 1024 bytes of leading garbage.
    int limit = Math.min(content.length,
                         PDF_HEADER_RANGE);
    for (int i = 0; i + 5 <= limit; i++) {
      if (content[i] == '%' && content[i + 1] == 'P' && content[i + 2] == 'D' && content[i + 3] == 'F' && content[i + 4] == '-') {
        return true;
      }
    }
    return false;
  }

  private static void checkFacturXProfile(Invoice invoice,
                                          FacturXProfile profile) {
    if (!profile.isPdfWritable()) {
      throw new IllegalArgumentException("Profile " + profile.getConformanceLevel() + " is exchanged as CII XML; write it with toXml(invoice, InvoiceSyntax.CII), or use the profile EXTENDED for a Factur-X PDF");
    }
    if (!profile.getSpecificationId()
                .equals(invoice.processControl()
                               .specificationId())) {
      throw new IllegalArgumentException("Factur-X profile " +
                                         profile +
                                         " requires specification identifier (BT-24) " +
                                         profile.getSpecificationId() +
                                         ", but the invoice has another one");
    }
  }

  private static PdfLayoutSupport pdfLayout() {
    return PdfLayoutHolder.SUPPORT.orElseThrow(() -> new IllegalStateException("Rendering a PDF requires the dependency io.github.nalukit:paniolo-facturx"));
  }

  private static FacturXSupport facturX() {
    return FacturXHolder.SUPPORT.orElseThrow(() -> new IllegalStateException("Factur-X / ZUGFeRD support requires the dependency io.github.nalukit:paniolo-facturx"));
  }

  private static ValidationProfile.Syntax detect(String namespace,
                                                 String localName) {
    var syntax = syntax(namespace,
                        localName);
    if (syntax != null) {
      return syntax;
    }
    if (ZugferdV1InvoiceReader.RSM.equals(namespace)) {
      throw new IllegalArgumentException("ZUGFeRD 1.0 is no EN 16931 invoice; validate it with Paniolo.validate(byte[]) or migrate it with Paniolo.migrateZugferd1");
    }
    throw new IllegalArgumentException("Unsupported invoice document: {" + namespace + "}" + localName);
  }

  /**
   * Returns the EN 16931 document type of a root element, or null if it is none.
   */
  private static ValidationProfile.Syntax syntax(String namespace,
                                                 String localName) {
    if ((UBL + "Invoice-2").equals(namespace) && "Invoice".equals(localName)) {
      return ValidationProfile.Syntax.UBL_INVOICE;
    }
    if ((UBL + "CreditNote-2").equals(namespace) && "CreditNote".equals(localName)) {
      return ValidationProfile.Syntax.UBL_CREDIT_NOTE;
    }
    if (CII.equals(namespace) && "CrossIndustryInvoice".equals(localName)) {
      return ValidationProfile.Syntax.CII;
    }
    return null;
  }

  /**
   * The content of a stream. At most one byte more than {@link #maxXmlBytes()} or
   * {@link #maxPdfBytes()} is read, so that the limit is reported like for a byte array. Only the first
   * {@value #PDF_HEADER_RANGE} bytes are read in any case if there is no PDF header within the limits,
   * because they tell the format.
   */
  private static byte[] readAll(InputStream input) {
    Objects.requireNonNull(input,
                           "input");
    try {
      int pdfLimit = Math.min(maxPdfBytes(),
                              LARGEST_ARRAY);
      byte[] start = input.readNBytes(Math.min(PDF_HEADER_RANGE,
                                               pdfLimit + 1));
      if (!isPdf(start)) {
        // Without a header so far it may be XML, or a PDF whose header follows later.
        start = readUpTo(input,
                         start,
                         PDF_HEADER_RANGE);
      }
      return readUpTo(input,
                      start,
                      (isPdf(start) ?
                       pdfLimit :
                       Math.min(maxXmlBytes(),
                                LARGEST_ARRAY)) + 1);
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  /**
   * The start of a stream and what follows, up to the given length in total.
   */
  private static byte[] readUpTo(InputStream input,
                                 byte[] start,
                                 int length)
      throws IOException {
    if (start.length >= length) {
      return start;
    }
    byte[] rest = input.readNBytes(length - start.length);
    byte[] content = Arrays.copyOf(start,
                                   start.length + rest.length);
    System.arraycopy(rest,
                     0,
                     content,
                     start.length,
                     rest.length);
    return content;
  }

  /**
   * The content of a document that is validated: what is checked, shown in findings, and identified in the
   * result are the same bytes, also if the application changes its array meanwhile.
   *
   * @param bytes    a copy of the document, or the array itself if it is too large to be checked
   * @param complete whether the document is within the limits; otherwise the result does not identify it,
   *                 because a stream is not read to its end
   */
  private record Content(byte[] bytes, boolean complete) {
    /**
     * Copies the array of a caller. The limits apply before: nothing larger is copied.
     */
    static Content copyOf(byte[] document) {
      return of(document,
                true);
    }

    /**
     * Takes an array that nobody else has.
     */
    static Content own(byte[] document) {
      return of(document,
                false);
    }

    private static Content of(byte[] document,
                              boolean copy) {
      if (document.length > limit(document)) {
        return new Content(document,
                           false);
      }
      byte[] bytes = copy ?
                     document.clone() :
                     document;
      // The copy decides: the array may have changed since.
      return new Content(bytes,
                         bytes.length <= limit(bytes));
    }

    private static int limit(byte[] document) {
      return isPdf(document) ?
             maxPdfBytes() :
             maxXmlBytes();
    }
  }

  private static InputStream stream(byte[] content) {
    return new ByteArrayInputStream(content);
  }

  /**
   * Refuses a PDF beyond {@link #maxPdfBytes()} before it is parsed.
   *
   * @throws NullPointerException     if the PDF is null
   * @throws IllegalArgumentException if the PDF is too large
   */
  private static byte[] checkedPdf(byte[] pdf) {
    if (isTooLarge(Objects.requireNonNull(pdf,
                                          "pdf"))) {
      throw new IllegalArgumentException(pdfTooLarge());
    }
    return pdf;
  }

  private static boolean isTooLarge(byte[] pdf) {
    return pdf.length > maxPdfBytes();
  }

  private static String pdfTooLarge() {
    return "The PDF is larger than " + maxPdfBytes() + " bytes (system property " + MAX_PDF_BYTES + ")";
  }

  /**
   * The result of a PDF beyond {@link #maxPdfBytes()}, which is not parsed.
   */
  private ValidationResult pdfNotChecked(String name) {
    return new ValidationResult(name,
                                List.of(new ValidationMessage("PANIOLO-PDF-SIZE",
                                                              Severity.FATAL,
                                                              pdfTooLarge() + "; it was not checked",
                                                              "",
                                                              ValidationMessage.Stage.HYBRID))).withStatistics(noStatistics());
  }

  /**
   * Creates an instance with the default configuration: validation against the official KoSIT
   * XRechnung rules (current and older versions) and the official Factur-X / ZUGFeRD rules (incl.
   * ZUGFeRD 1.0), the French EXTENDED-CTC-FR rules and the Order-X rules, all packaged in
   * {@code paniolo-rules}. The Peppol Despatch Advice rules are not packaged; see
   * {@link Builder#despatchAdviceRules(Path)}. CII is written and validated for ZUGFeRD 2.6 /
   * Factur-X 1.10.0; {@link Builder#facturXVersion(FacturXVersion)} selects the previous release.
   *
   * <p>This is the right choice for most applications. Creating the instance is cheap; the packaged
   * rules are extracted and compiled only when the first validation needs them. Create the instance
   * once and reuse it, e.g. as a singleton or a Spring bean:
   *
   * <pre>{@code
   * private static final Paniolo PANIOLO = Paniolo.create();
   * }</pre>
   *
   * <p>Shortcut for {@code Paniolo.builder().build()}; use {@link #builder()} to configure further
   * rules or optional checks.
   *
   * @return a new, thread-safe instance
   */
  public static Paniolo create() {
    return builder().build();
  }

  /**
   * Starts the configuration of an instance with custom or additional rules, or with optional
   * checks.
   *
   * <pre>{@code
   * Paniolo paniolo = Paniolo.builder()
   *                          .rules(Path.of("/opt/kosit/xrechnung-3.0.2"))          // optional: other KoSIT bundle
   *                          .facturXVersion(FacturXVersion.ZUGFERD_2_5)           // optional: previous Factur-X release
   *                          .orderXRules(Path.of("/opt/order-x/1.0"))             // optional: Order-X
   *                          .despatchAdviceRules(Path.of("/opt/peppol/despatch.xslt")) // optional
   *                          .calculationCheck(true)                               // optional: recalculate amounts
   *                          .unknownDocuments(UnknownDocumentHandling.REPORT_INVALID) // optional: Mustang compatible
   *                          .build();
   * }</pre>
   *
   * <p>Every setting is optional; a builder without settings yields the same instance as
   * {@link #create()}.
   *
   * @return a new builder
   */
  public static Builder builder() {
    return new Builder();
  }

  /**
   * Returns true if the document is ZUGFeRD 1.0 XML.
   */
  private static boolean isZugferd1(byte[] xml) {
    return ZugferdV1InvoiceReader.RSM.equals(rootNamespace(xml));
  }

  /**
   * Returns the namespace of the root element, or null for malformed XML.
   */
  private static String rootNamespace(byte[] xml) {
    var root = rootName(xml);
    return root == null ?
           null :
           root.getNamespaceURI();
  }

  /**
   * Returns true if the document is a CIDA despatch advice.
   */
  private static boolean isCida(byte[] xml) {
    var root = rootName(xml);
    return root != null && CiiDespatchAdviceReader.isCida(root.getNamespaceURI()
                                                              .isEmpty() ?
                                                          null :
                                                          root.getNamespaceURI(),
                                                          root.getLocalPart());
  }

  /**
   * Returns the name of the root element, or null for malformed XML.
   */
  private static QName rootName(byte[] xml) {
    return XmlDocuments.rootName(new ByteArrayInputStream(xml));
  }


  /**
   * Returns the Factur-X profile a standalone CII document is validated with: MINIMUM, BASIC WL,
   * BASIC, or EXTENDED from BT-24; null for UBL and all other documents, which are validated
   * against EN 16931 and XRechnung.
   */
  private static FacturXProfile facturXProfile(ValidationProfile.Syntax type,
                                               String specificationId) {
    if (type != ValidationProfile.Syntax.CII) {
      return null;
    }
    var profile = FacturXProfile.ofSpecificationId(specificationId);
    return profile == null || profile == FacturXProfile.EN16931 || profile == FacturXProfile.XRECHNUNG ?
           null :
           profile;
  }

  /**
   * Prefixes of the rule identifiers of the XRechnung CIUS: the German rules, those of the
   * extension, the temporary rules, and the Peppol rules XRechnung adopts. The EN 16931 rules
   * (e.g. {@code BR-DEC-01}) do not start with any of them.
   */
  private static final List<String> XRECHNUNG_RULE_PREFIXES = List.of("BR-DE-",
                                                                      "BR-DEX-",
                                                                      "BR-TMP-",
                                                                      "PEPPOL-EN16931-");

  /**
   * Returns true if a specification identifier states XRechnung, its extension or an older version
   * of it, e.g. {@code urn:cen.eu:en16931:2017#compliant#urn:xeinkauf.de:kosit:xrechnung_3.0},
   * whether supported or not.
   */
  private static boolean statesXrechnung(String specificationId) {
    return XrechnungIdentifiers.claimsXrechnung(specificationId);
  }

  /**
   * Reports the findings of the XRechnung rules of a document that does not state XRechnung as
   * information: XRechnung is a CIUS of EN 16931, and its rules (e.g. {@code BR-DE-15}, buyer
   * reference) do not apply to a plain EN 16931 invoice. The findings stay visible, e.g. for
   * deciding whether the document could be sent as XRechnung; a recipient that requires XRechnung
   * rejects on them with an {@link io.github.nalukit.paniolo.validation.AcceptancePolicy}. The
   * Peppol rules stay as they are for a document that states Peppol BIS Billing. If any finding
   * was changed, the information {@code XR-NOT-STATED} explains why.
   */
  private static ValidationResult xrechnungRulesInformative(String specificationId,
                                                            ValidationResult result) {
    var     messages   = new ArrayList<ValidationMessage>();
    boolean downgraded = false;
    for (var message : result.messages()) {
      if (message.severity() != Severity.INFO && isXrechnungRule(message.ruleId(),
                                                                 specificationId)) {
        messages.add(new ValidationMessage(message.ruleId(),
                                           Severity.INFO,
                                           message.message(),
                                           message.location(),
                                           message.stage()));
        downgraded = true;
      } else {
        messages.add(message);
      }
    }
    if (!downgraded) {
      return result;
    }
    messages.add(new ValidationMessage("XR-NOT-STATED",
                                       Severity.INFO,
                                       "The document states " +
                                       (specificationId == null ?
                                        "no specification identifier" :
                                        specificationId) +
                                       ", not XRechnung; the findings of the XRechnung rules are reported as information and do not make it invalid",
                                       "",
                                       ValidationMessage.Stage.SCHEMATRON));
    return result.withMessages(messages);
  }

  /**
   * Returns true if a rule belongs to the XRechnung CIUS and does not apply to a document of the
   * specification identifier. The Peppol rules {@code PEPPOL-EN16931} apply to a document that
   * states Peppol BIS Billing.
   */
  private static boolean isXrechnungRule(String ruleId,
                                         String specificationId) {
    if (ruleId == null) {
      return false;
    }
    if (ruleId.startsWith("PEPPOL-EN16931-") && specificationId != null && specificationId.toLowerCase(Locale.ROOT)
                                                                                      .contains("peppol")) {
      return false;
    }
    return XRECHNUNG_RULE_PREFIXES.stream()
                                  .anyMatch(ruleId::startsWith);
  }

  /**
   * Reads the specification identifier (BT-24) of a UBL or CII invoice, or null.
   */
  private static String specificationId(ValidationProfile.Syntax type,
                                        Supplier<Reader> xml) {
    return type == ValidationProfile.Syntax.CII ?
           guideline(xml.get()) :
           customizationId(xml.get());
  }

  /**
   * The characters of XML bytes, decoded like the XML parser does it for the document itself: the
   * byte order mark, the UTF-16 prolog, and the encoding of the XML declaration decide. Bytes that
   * cannot be decoded as stated are read as UTF-8, and the malformed document is reported by the
   * validation itself.
   */
  private static Supplier<Reader> reader(byte[] xml) {
    return () -> new java.io.StringReader(decodedXml(xml));
  }

  private static String decodedXml(byte[] xml) {
    java.nio.charset.Charset charset = StandardCharsets.UTF_8;
    try {
      var reader = XmlDocuments.streamReader(new ByteArrayInputStream(xml));
      try {
        if (reader.getEncoding() != null) {
          charset = java.nio.charset.Charset.forName(reader.getEncoding());
        }
      } finally {
        reader.close();
      }
    } catch (XMLStreamException | java.nio.charset.UnsupportedCharsetException | java.nio.charset.IllegalCharsetNameException e) {
      charset = StandardCharsets.UTF_8;
    }
    // XML beyond the limit is rejected by the validation itself and need not be decoded.
    String text = new String(xml,
                             0,
                             Math.min(xml.length,
                                      maxXmlBytes()),
                             charset);
    // A byte order mark would reach the XML parser as content before the prolog.
    return text.startsWith("\uFEFF") ?
           text.substring(1) :
           text;
  }

  /**
   * Reads the UBL customization identifier (BT-24), a direct child of the root element, or null.
   */
  private static String customizationId(Reader xml) {
    try {
      var reader = XmlDocuments.searchReader(xml);
      try {
        int depth = 0;
        while (reader.hasNext()) {
          int event = reader.next();
          if (event == XMLStreamConstants.START_ELEMENT) {
            depth++;
            if (depth == 2 && "CustomizationID".equals(reader.getLocalName())) {
              return reader.getElementText();
            }
          } else if (event == XMLStreamConstants.END_ELEMENT) {
            depth--;
          }
        }
      } finally {
        reader.close();
      }
    } catch (XMLStreamException e) {
      // Malformed XML and too many elements are reported by the validation itself.
      return null;
    }
    return null;
  }

  /**
   * Reads the specification identifier (BT-24) from the document context, or null.
   */
  private static String guideline(Reader xml) {
    try {
      var reader = XmlDocuments.searchReader(xml);
      try {
        boolean guideline = false;
        while (reader.hasNext()) {
          if (reader.next() != XMLStreamConstants.START_ELEMENT) {
            continue;
          }
          String name = reader.getLocalName();
          if ("ExchangedDocument".equals(name)) {
            return null;
          }
          if ("GuidelineSpecifiedDocumentContextParameter".equals(name)) {
            guideline = true;
          } else if (guideline && "ID".equals(name)) {
            return reader.getElementText();
          }
        }
      } finally {
        reader.close();
      }
    } catch (XMLStreamException e) {
      // Malformed XML and too many elements are reported by the validation itself.
      return null;
    }
    return null;
  }

  /**
   * The producing software as information, so that systematic errors can be traced to the
   * software that produced the document.
   */
  private static ValidationMessage producerMessage(PdfProducer producer) {
    return new ValidationMessage("FX-PRODUCER",
                                 Severity.INFO,
                                 "Produced by " + producer.describe(),
                                 "/Info",
                                 ValidationMessage.Stage.HYBRID);
  }

  /**
   * Detects the document type from the root element; see {@link #detect(byte[])}.
   */
  /**
   * Detects the document type for a validation. With {@link UnknownDocumentHandling#THROW} an
   * undetectable document throws; with {@link UnknownDocumentHandling#REPORT_INVALID} its finding is
   * added to {@code findings} and the result is null.
   */
  private ValidationProfile.Syntax detect(byte[] xml,
                                          List<ValidationMessage> findings,
                                          ValidationMessage.Stage stage) {
    try {
      return detectRoot(xml);
    } catch (IllegalArgumentException e) {
      if (unknownDocuments == UnknownDocumentHandling.THROW) {
        throw e;
      }
      if (e.getCause() instanceof XMLStreamException parse) {
        var location = parse.getLocation();
        // StAX puts the position before the text; the position goes into the location instead.
        String text  = parse.getMessage() == null ?
                       "" :
                       parse.getMessage();
        int    start = text.indexOf("Message: ");
        findings.add(new ValidationMessage("XML-PARSE",
                                           Severity.FATAL,
                                           e.getMessage() + ": " + (start < 0 ?
                                                                    text :
                                                                    text.substring(start + "Message: ".length())).strip(),
                                           location == null ?
                                           "" :
                                           "line " + location.getLineNumber() + ", column " + location.getColumnNumber(),
                                           stage));
      } else {
        findings.add(new ValidationMessage("PANIOLO-UNKNOWN-DOCUMENT",
                                           Severity.FATAL,
                                           e.getMessage(),
                                           "",
                                           stage));
      }
      return null;
    }
  }

  /**
   * The invalid result of a document whose type cannot be detected.
   */
  private ValidationResult unknownDocument(List<ValidationMessage> findings) {
    return ValidationResult.combine(UNKNOWN_DOCUMENT,
                                    findings)
                           .withStatistics(noStatistics());
  }

  /**
   * Empty statistics if they are collected: no rule ran.
   */
  private ValidationStatistics noStatistics() {
    return ruleStatistics ?
           new ValidationStatistics(List.of(),
                                    List.of()) :
           null;
  }

  private static ValidationProfile.Syntax detectRoot(byte[] xml) {
    try {
      var reader = XmlDocuments.streamReader(new ByteArrayInputStream(xml));
      try {
        while (reader.hasNext()) {
          if (reader.next() == XMLStreamConstants.START_ELEMENT) {
            return detect(reader.getNamespaceURI(),
                          reader.getLocalName());
          }
        }
      } finally {
        reader.close();
      }
    } catch (XMLStreamException e) {
      throw new IllegalArgumentException("Invoice XML is not well-formed",
                                         e);
    }
    throw new IllegalArgumentException("Invoice XML has no root element");
  }

  /**
   * Adds the warning {@code FX-ZUGFERD-1} to the result of standalone ZUGFeRD 1.0 XML.
   */
  private static ValidationResult validateZugferd1(ValidationResult result) {
    var messages = new ArrayList<>(result.messages());
    messages.add(zugferd1Outdated("",
                                  ValidationMessage.Stage.XML));
    return result.withMessages(messages);
  }

  private static ValidationMessage zugferd1Outdated(String location,
                                                    ValidationMessage.Stage stage) {
    return new ValidationMessage("FX-ZUGFERD-1",
                                 Severity.WARNING,
                                 "ZUGFeRD 1.0 does not meet EN 16931 and is no longer accepted as an electronic invoice; migrate the document with Paniolo.migrateZugferd1",
                                 location,
                                 stage);
  }

  /**
   * The rules of a scenario of the packaged release of an older XRechnung version, named after that
   * release.
   */
  private static ValidationProfile olderXrechnung(ValidationProfile.Syntax type,
                                                  String version,
                                                  XrechnungScenario scenario) {
    var profile = ValidationProfile.xrechnung(XrechnungRules.legacyBundle(version),
                                              type,
                                              scenario);
    return new ValidationProfile(profile.name() + ", XRechnung " + XrechnungRules.legacyVersion(version),
                                 profile.resourceRoot(),
                                 profile.schema(),
                                 profile.schematronStylesheets(),
                                 profile.severityOverrides(),
                                 profile.documents());
  }

  /**
   * Returns true if the seller and the buyer of a CII invoice both have a French postal address
   * (BT-40, BT-55), which makes the French rules BR-FR (flux 2) apply.
   */
  private static boolean isFrenchDomestic(Reader xml) {
    String seller = null;
    String buyer  = null;
    try {
      var reader = XmlDocuments.searchReader(xml);
      try {
        var path = new ArrayDeque<String>();
        while (reader.hasNext()) {
          int event = reader.next();
          if (event == XMLStreamConstants.START_ELEMENT) {
            path.addLast(reader.getLocalName());
            String current = String.join("/",
                                         path);
            if (current.endsWith("ApplicableHeaderTradeAgreement/SellerTradeParty/PostalTradeAddress/CountryID")) {
              seller = reader.getElementText()
                             .strip();
              path.removeLast();
            } else if (current.endsWith("ApplicableHeaderTradeAgreement/BuyerTradeParty/PostalTradeAddress/CountryID")) {
              buyer = reader.getElementText()
                            .strip();
              path.removeLast();
            }
          } else if (event == XMLStreamConstants.END_ELEMENT) {
            path.removeLast();
          }
        }
      } finally {
        reader.close();
      }
    } catch (XMLStreamException e) {
      // Malformed XML and too many elements are reported by the validation itself.
      return false;
    }
    return "FR".equals(seller) && "FR".equals(buyer);
  }

  /**
   * Compiles the XRechnung validators for UBL Invoice, UBL CreditNote and CII now instead of on the
   * first validation, so the first request of a server does not pay for it.
   *
   * <p>Compiling is the expensive part of the first validation of each document type. Call this
   * method once at application start, optionally in a background thread; validations running
   * meanwhile wait only for the document type they need:
   *
   * <pre>{@code
   * private static final Paniolo PANIOLO = Paniolo.create()
   *                                               .warmUp();
   * }</pre>
   *
   * <p>Other rules (EN 16931 for Factur-X profiles, the XRechnung extension, Factur-X, Order-X and
   * Peppol rules) are still compiled on their first use. Calling the method again does nothing.
   *
   * @return this instance
   * @throws ValidationException if the configured rules cannot be compiled
   */
  public Paniolo warmUp() {
    PanioloStopWatch watch = super.logStart("Paniolo.warmUp");
    for (var type : ValidationProfile.Syntax.values()) {
      validator(type);
    }
    super.logStop(watch);
    return this;
  }

  /**
   * Validates a Factur-X / ZUGFeRD PDF in three stages and combines the findings: the container
   * (embedded file and XMP metadata), PDF/A conformance if {@code paniolo-pdfa} is present, and the
   * embedded invoice XML.
   */
  private ValidationResult validateHybrid(byte[] pdf) {
    if (isTooLarge(pdf)) {
      return pdfNotChecked("Factur-X");
    }
    var support  = facturX();
    var messages = new ArrayList<ValidationMessage>(support.checkContainer(pdf));
    var pdfa     = pdfa(pdf);
    messages.addAll(pdfa.messages());
    if (messages.stream()
                .noneMatch(message -> "FX-NOT-PDF".equals(message.ruleId()))) {
      try {
        messages.add(producerMessage(support.producer(pdf)));
      } catch (IllegalArgumentException | UncheckedIOException | UnsupportedOperationException e) {
        // The producer is information only; unreadable documents are reported by the other stages.
      }
    }
    String               name          = "Factur-X";
    ValidationStatistics xmlStatistics = null;
    ValidatedDocument    checked       = null;
    boolean embedded = messages.stream()
                               .noneMatch(message -> "FX-NO-INVOICE".equals(message.ruleId()) ||
                                                     "FX-NOT-PDF".equals(message.ruleId()) ||
                                                     "FX-NO-CONTENT".equals(message.ruleId()) ||
                                                     "FX-MULTIPLE-INVOICES".equals(message.ruleId()) && message.severity() == Severity.FATAL);
    // Several invoices are reported above; the selected one is checked nevertheless, unless there are too many.
    var invoice = embedded ?
                  invoiceForValidation(support,
                                       pdf,
                                       messages) :
                  null;
    if (invoice != null) {
      var xml = invoice.xml();
      if (isZugferd1(xml)) {
        messages.add(zugferd1Outdated("/Root/Names/EmbeddedFiles/" + invoice.fileName(),
                                      ValidationMessage.Stage.HYBRID));
        var result = zugferd1Validator().validate(stream(xml));
        messages.addAll(result.messages());
        return ValidationResult.combine("ZUGFeRD 1.0 / " + result.profileName(),
                                        messages)
                               .withDocument(ValidatedDocument.of(xml))
                               .withStatistics(ValidationStatistics.merge(pdfa.statistics(),
                                                                          result.statistics()));
      }
      var type = detect(xml,
                        messages,
                        ValidationMessage.Stage.HYBRID);
      if (type == null) {
        return ValidationResult.combine(name,
                                        messages)
                               .withStatistics(ValidationStatistics.merge(pdfa.statistics(),
                                                                          noStatistics()));
      }
      var result = validateFacturX(invoice.profile(),
                                   type,
                                   specificationId(type,
                                                   reader(xml)),
                                   reader(xml),
                                   validator -> validator.validate(stream(xml)));
      messages.addAll(result.messages());
      xmlStatistics = result.statistics();
      checked       = ValidatedDocument.of(xml);
      name          = "Factur-X " +
             (invoice.profile() == null ?
              invoice.fileName() :
              invoice.profile()
                     .getConformanceLevel()) +
             " / " +
             result.profileName();
    }
    return ValidationResult.combine(name,
                                    messages)
                           .withDocument(checked)
                           .withStatistics(ValidationStatistics.merge(pdfa.statistics(),
                                                                      xmlStatistics));
  }

  /**
   * The embedded invoice, or null if it cannot be read; the reason is then added to the messages.
   */
  private static FacturXSupport.EmbeddedInvoice invoiceForValidation(FacturXSupport support,
                                                                     byte[] pdf,
                                                                     List<ValidationMessage> messages) {
    try {
      return support.extractForValidation(pdf);
    } catch (IllegalArgumentException e) {
      messages.add(new ValidationMessage("FX-NOT-READABLE",
                                         Severity.FATAL,
                                         "The embedded invoice cannot be read: " + e.getMessage(),
                                         "/Root/Names/EmbeddedFiles",
                                         ValidationMessage.Stage.HYBRID));
      return null;
    }
  }

  /**
   * Writes an invoice as XML in the given syntax.
   *
   * <pre>{@code
   * String ubl = paniolo.toXml(invoice, InvoiceSyntax.UBL);   // OASIS UBL 2.1 Invoice or CreditNote
   * String cii = paniolo.toXml(invoice, InvoiceSyntax.CII);   // UN/CEFACT CII D16B
   * }</pre>
   *
   * <p><b>Which syntax?</b> Both carry the same EN 16931 content and are accepted for XRechnung.
   * <ul>
   *   <li>{@link InvoiceSyntax#UBL} &ndash; common for Peppol and German public authorities. An
   *       invoice with type code 381 (credit note) is written as UBL {@code CreditNote}, all others as
   *       {@code Invoice}. UBL needs invoice lines; invoices with stated totals only (Factur-X MINIMUM /
   *       BASIC WL) and EXTENDED content cannot be written as UBL.</li>
   *   <li>{@link InvoiceSyntax#CII} &ndash; the syntax of Factur-X / ZUGFeRD; required for
   *       {@link #toFacturX(Invoice, byte[], FacturXProfile)} and for all Factur-X profiles.</li>
   * </ul>
   *
   * <p><b>Writing does not validate.</b> The writer only rejects content that the syntax cannot
   * express. Call {@link #validate(String)} (or {@link #validate(Invoice, InvoiceSyntax)}) before
   * sending the document to check the EN 16931 and XRechnung business rules.
   *
   * <p>The XML declaration states UTF-8; when writing the string to a file or stream, encode it as
   * UTF-8, or use {@link #toBytes(Invoice, InvoiceSyntax)} directly.
   *
   * <p>Paniolo writes EN 16931:2017 (XRechnung up to 3.0, Factur-X / ZUGFeRD 2.x). An invoice whose
   * specification identifier (BT-24) states EN 16931:2026, e.g. XRechnung 4.0, is rejected until the
   * official artefacts of that version are published; use the factories of {@link ProcessControl}.
   *
   * @param invoice the invoice to write; must not be {@code null}
   * @param syntax  the target syntax; must not be {@code null}
   * @return the invoice XML
   * @throws IllegalArgumentException if the invoice contains content the chosen syntax cannot
   *                                  express, e.g. stated totals without lines in UBL, or XRechnung
   *                                  extension content without the extension specification identifier,
   *                                  or if its specification identifier states EN 16931:2026
   * @see #toBytes(Invoice, InvoiceSyntax)
   * @see #read(String)
   */
  public String toXml(Invoice invoice,
                      InvoiceSyntax syntax) {
    PanioloStopWatch watch  = super.logStart("Paniolo.toXml");
    String           result = writer(syntax).toXml(invoice);
    super.logStop(watch);
    return result;
  }

  /**
   * Writes an invoice as UTF-8 encoded XML in the given syntax.
   *
   * <p>Same as {@link #toXml(Invoice, InvoiceSyntax)}, but returns the bytes ready to be stored,
   * sent or embedded, without any risk of a wrong character encoding:
   *
   * <pre>{@code
   * Files.write(Path.of("invoice.xml"), paniolo.toBytes(invoice, InvoiceSyntax.UBL));
   * }</pre>
   *
   * @param invoice the invoice to write; must not be {@code null}
   * @param syntax  the target syntax; must not be {@code null}
   * @return the invoice XML encoded as UTF-8
   * @throws IllegalArgumentException if the invoice contains content the chosen syntax cannot
   *                                  express, or its specification identifier states EN 16931:2026
   *                                  (see {@link #toXml(Invoice, InvoiceSyntax)})
   * @see #toXml(Invoice, InvoiceSyntax)
   */
  public byte[] toBytes(Invoice invoice,
                        InvoiceSyntax syntax) {
    PanioloStopWatch watch  = super.logStart("Paniolo.toBytes");
    byte[]           result = writer(syntax).toBytes(invoice);
    super.logStop(watch);
    return result;
  }

  /**
   * Reads invoice XML into the invoice model; the syntax is detected from the root element.
   *
   * <p>Supported documents:
   * <ul>
   *   <li>UBL 2.1 {@code Invoice} and {@code CreditNote}</li>
   *   <li>UN/CEFACT CII {@code CrossIndustryInvoice} (XRechnung, EN 16931 and all Factur-X /
   *       ZUGFeRD 2.x profiles)</li>
   *   <li>ZUGFeRD 1.0 {@code CrossIndustryDocument}; the invoice is mapped to the current model
   *       (see also {@link #migrateZugferd1(byte[])})</li>
   * </ul>
   *
   * <pre>{@code
   * Invoice invoice = paniolo.read(xml);
   * String number = invoice.number();
   * }</pre>
   *
   * <p>The document is read in {@link ReadMode#STRICT}: if line amounts or totals of the document
   * exceed the model's rounding tolerances, the checks described in {@link ReadMode#STRICT}
   * reject the document. Strict reading can still report warnings and amount deviations. Use
   * {@link #read(String, ReadMode)} with {@link ReadMode#LENIENT} to accept supported deviations.
   *
   * <p>Reading does not validate. A document can be readable and still violate business rules; call
   * {@link #validate(String)} to check them.
   *
   * <p>This method returns the model only. A few values the model cannot keep are not rejected but
   * reported as warnings, e.g. a payment terms line that looks like a cash discount but is kept as
   * text ({@code READ-CASH-DISCOUNT}), a second identifier of the deliver-to location
   * ({@code READ-IDENTIFIER}), or a document of EN 16931:2026 such as XRechnung 4.0, which is read
   * with the business terms of EN 16931:2017 ({@code READ-SPECIFICATION-VERSION}). These warnings are
   * dropped here; use {@link #read(String, ReadMode)} to see them.
   *
   * <p>A structured cash discount or late payment penalty (Factur-X EXTENDED, ZUGFeRD 1.0) whose period
   * is neither in days nor in weeks, e.g. a month, is rejected, although the document can be valid: the
   * model keeps the period in days. {@link ReadMode#LENIENT} reports it instead.
   *
   * @param xml the invoice XML; must not be {@code null}
   * @return the invoice
   * @throws IllegalArgumentException if the XML is malformed, has an unsupported root element,
   *                                  contains content the model does not carry, or its amounts
   *                                  deviate from the calculated ones
   * @see #read(byte[])
   * @see #read(String, ReadMode)
   */
  public Invoice read(String xml) {
    PanioloStopWatch watch = super.logStart("Paniolo.read");
    Invoice result = read(xml,
                          ReadMode.STRICT).invoice();
    super.logStop(watch);
    return result;
  }

  /**
   * Reads invoice XML in the given mode and returns the invoice, import warnings, stated amounts
   * and amount deviations.
   *
   * <p>The model calculates line net amounts (quantity &times; net price) and document totals
   * itself, including price base quantity and line allowances and charges. Stated line and VAT
   * amounts within the model's rounding tolerances are retained in every mode. A retained line
   * amount (BT-131) that differs from the calculation is still listed in
   * {@link ReadResult#deviations()}. For larger differences, the mode decides what happens:
   * <ul>
   *   <li>{@link ReadMode#STRICT} &ndash; rejects a line beyond price-rounding tolerance, or a
   *       differing VAT total or amount due, with an {@link IllegalArgumentException}, and also the
   *       period of a structured cash discount or late payment penalty that is neither in days nor in
   *       weeks. Other totals are compared and listed as deviations. This is what {@link #read(String)} does.</li>
   *   <li>{@link ReadMode#LENIENT} &ndash; the document is read anyway: the net price of a line is
   *       recalculated from its stated net amount, or its quantity negated, and calculated totals
   *       are kept. Every supported change
   *       is reported as a {@link io.github.nalukit.paniolo.xml.ReadWarning}. Structural errors are
   *       still rejected.</li>
   *   <li>{@link ReadMode#LENIENT_KEEP_LINES} &ndash; like {@code LENIENT}, but a line whose stated
   *       net amount would need another net price or quantity is rejected, so that no unit price of
   *       the document is changed.</li>
   * </ul>
   *
   * <p>In every mode, {@link ReadResult#warnings()} also reports values the model does not keep or
   * interpret, without changing any amount:
   * {@link io.github.nalukit.paniolo.xml.ReadWarning#CASH_DISCOUNT} for a payment terms line that
   * looks like a cash discount but is kept as text, or for a base date or amount of a ZUGFeRD 1.0 cash
   * discount that is not kept,
   * {@link io.github.nalukit.paniolo.xml.ReadWarning#IDENTIFIER} for an identifier beyond the one the
   * model keeps, and {@link io.github.nalukit.paniolo.xml.ReadWarning#SPECIFICATION_VERSION} for a
   * document of EN 16931:2026 (e.g. XRechnung 4.0), which is read with the business terms of
   * EN 16931:2017. So
   * {@link ReadResult#isExact()} can be {@code false} in {@link ReadMode#STRICT} as well.
   *
   * <pre>{@code
   * ReadResult result = paniolo.read(xml, ReadMode.LENIENT);
   * Invoice invoice = result.invoice();
   * if (!result.isExact()) {
   *   result.warnings().forEach(w -> log.warn("{} (line {})", w.code(), w.lineId()));
   * }
   * }</pre>
   *
   * <p>Use {@link ReadMode#LENIENT} when you must process received documents (e.g. for booking)
   * and want to review supported changes. Use {@link ReadMode#STRICT} to reject changes checked
   * by strict reading, and {@link ReadResult#requireNoDeviations()} to reject every listed amount
   * difference, including a retained BT-131 within rounding tolerance. Neither strict reading nor
   * {@link ReadResult#isExact()} guarantees lossless import. Keep the original XML with
   * {@link #importInvoice(byte[], ReadMode)} for archiving.
   *
   * @param xml  the invoice XML; must not be {@code null}
   * @param mode how deviating amounts are treated; must not be {@code null}
   * @return the invoice, warnings, stated amounts and amount deviations
   * @throws IllegalArgumentException if the XML is malformed, has an unsupported root element,
   *                                  contains content the model does not carry, or has amounts
   *                                  rejected by the selected mode
   * @see #read(byte[], ReadMode)
   */
  public ReadResult read(String xml,
                         ReadMode mode) {
    Objects.requireNonNull(xml,
                           "xml");
    PanioloStopWatch watch = super.logStart("Paniolo.read");
    ReadResult result = read(xml.getBytes(StandardCharsets.UTF_8),
                             xml,
                             mode);
    super.logStop(watch);
    return result;
  }

  /**
   * Reads an invoice from XML or from a Factur-X / ZUGFeRD PDF; the format is detected from the
   * content.
   *
   * <p>This is the most convenient method for received files, because you do not need to know what
   * you got:
   *
   * <pre>{@code
   * byte[] received = Files.readAllBytes(path);   // invoice.xml, xrechnung.xml or a hybrid PDF
   * Invoice invoice = paniolo.read(received);
   * }</pre>
   *
   * <ul>
   *   <li>XML &ndash; UBL, CII and ZUGFeRD 1.0 as described in {@link #read(String)}. The encoding is
   *       taken from the XML declaration, so prefer this method over {@link #read(String)} for files
   *       that are not UTF-8.</li>
   *   <li>PDF &ndash; the embedded invoice XML ({@code factur-x.xml}, {@code zugferd-invoice.xml},
   *       {@code xrechnung.xml}, ...) is extracted and read. Requires {@code paniolo-facturx}.
   *       Further attachments are ignored; get them with {@link #attachments(byte[])}. A PDF with
   *       several different invoices is rejected.</li>
   * </ul>
   *
   * <p>The document is read in {@link ReadMode#STRICT}; see {@link #read(byte[], ReadMode)}.
   *
   * @param xml the invoice XML or PDF; must not be {@code null}
   * @return the invoice
   * @throws IllegalArgumentException if the document is not a supported invoice, the PDF contains
   *                                  no invoice XML, or the content cannot be read strictly
   * @throws IllegalStateException    if the document is a PDF and {@code paniolo-facturx} is missing
   */
  public Invoice read(byte[] xml) {
    PanioloStopWatch watch = super.logStart("Paniolo.read");
    Invoice result = read(xml,
                          ReadMode.STRICT).invoice();
    super.logStop(watch);
    return result;
  }

  /**
   * Reads an invoice from XML or from a Factur-X / ZUGFeRD PDF in the given mode; the format is
   * detected from the content.
   *
   * <p>Combines the format detection of {@link #read(byte[])} with the modes of
   * {@link #read(String, ReadMode)}:
   *
   * <pre>{@code
   * ReadResult result = paniolo.read(Files.readAllBytes(path), ReadMode.LENIENT);
   * }</pre>
   *
   * @param xml  the invoice XML or PDF; must not be {@code null}
   * @param mode how deviating amounts are treated; must not be {@code null}
   * @return the invoice, warnings, stated amounts and amount deviations
   * @throws IllegalArgumentException if the document is not a supported invoice, the PDF contains
   *                                  no invoice XML, or has amounts rejected by the selected mode
   * @throws IllegalStateException    if the document is a PDF and {@code paniolo-facturx} is missing
   */
  public ReadResult read(byte[] xml,
                         ReadMode mode) {
    Objects.requireNonNull(xml,
                           "xml");
    PanioloStopWatch watch = super.logStart("Paniolo.read");
    ReadResult result = read(isPdf(xml) ?
                             facturX().extract(checkedPdf(xml))
                                      .xml() :
                             xml,
                             null,
                             mode);
    super.logStop(watch);
    return result;
  }

  /**
   * Reads an invoice from a stream of XML or a Factur-X / ZUGFeRD PDF; the format is detected from
   * the content.
   *
   * <p>The stream is read into memory, up to {@link #maxXmlBytes()} for XML and
   * {@link #maxPdfBytes()} for a PDF, and then handled like
   * {@link #read(byte[])}. The stream is <em>not</em> closed; the caller keeps ownership:
   *
   * <pre>{@code
   * try (InputStream in = Files.newInputStream(path)) {
   *   Invoice invoice = paniolo.read(in);
   * }
   * }</pre>
   *
   * @param xml the stream with the invoice XML or PDF; must not be {@code null}
   * @return the invoice
   * @throws UncheckedIOException     if reading the stream fails
   * @throws IllegalArgumentException if the document is not a supported invoice or cannot be read strictly
   * @throws IllegalStateException    if the document is a PDF and {@code paniolo-facturx} is missing
   */
  public Invoice read(InputStream xml) {
    PanioloStopWatch watch  = super.logStart("Paniolo.read");
    Invoice          result = read(readAll(xml));
    super.logStop(watch);
    return result;
  }

  /**
   * Reads an invoice from a stream of XML or a Factur-X / ZUGFeRD PDF in the given mode.
   *
   * <p>The stream is read, up to {@link #maxXmlBytes()} for XML and {@link #maxPdfBytes()} for a PDF,
   * and handled like
   * {@link #read(byte[], ReadMode)}; see {@link #read(String, ReadMode)} for the modes. The stream is <em>not</em> closed.
   *
   * @param xml  the stream with the invoice XML or PDF; must not be {@code null}
   * @param mode how deviating amounts are treated; must not be {@code null}
   * @return the invoice, warnings, stated amounts and amount deviations
   * @throws UncheckedIOException     if reading the stream fails
   * @throws IllegalArgumentException if the document is not a supported invoice or has amounts
   *                                  rejected by the selected mode
   * @throws IllegalStateException    if the document is a PDF and {@code paniolo-facturx} is missing
   */
  public ReadResult read(InputStream xml,
                         ReadMode mode) {
    PanioloStopWatch watch = super.logStart("Paniolo.read");
    ReadResult result = read(readAll(xml),
                             mode);
    super.logStop(watch);
    return result;
  }

  /**
   * Imports a received invoice from XML or from a Factur-X / ZUGFeRD PDF and keeps what the sender
   * stated next to the invoice model.
   *
   * <p>{@link #read(byte[], ReadMode)} returns the invoice model, warnings, stated amounts and
   * deviations, but no original XML. In {@link ReadMode#LENIENT}, a line amount beyond
   * price-rounding tolerance can change the net price or quantity, and
   * deviating totals are replaced by the calculated ones. For received invoices that must be booked
   * or archived as stated, the import result keeps
   * <ul>
   *   <li>the original XML, unchanged ({@link ImportResult#originalXml()}); for a PDF the embedded
   *       invoice XML,</li>
   *   <li>the amounts as stated: document totals BT-106 to BT-115 and the net price and net amount
   *       of every line ({@link ImportResult#stated()}),</li>
   *   <li>the invoice model with the calculated amounts ({@link ImportResult#invoice()}),</li>
   *   <li>each stated amount that differs from the model ({@link ImportResult#deviations()}).</li>
   * </ul>
   *
   * <pre>{@code
   * ImportResult received = paniolo.importInvoice(Files.readAllBytes(path), ReadMode.LENIENT);
   * if (received.isNormalized()) {
   *   // d.stated() and d.calculated() are amounts of the invoice, for the user and not for a log
   *   received.deviations().forEach(d -> log.warn("{} line {} differs", d.businessTerm(), d.lineId()));
   * }
   * byte[] archive = paniolo.export(received, ExportVariant.ORIGINAL, null);
   * }</pre>
   *
   * @param document the invoice XML or PDF; must not be {@code null}
   * @param mode     how deviating amounts are treated; must not be {@code null}
   * @return the original XML, the stated amounts, the invoice and their deviations
   * @throws IllegalArgumentException if the document is not a supported invoice, the PDF contains
   *                                  no invoice XML, or has amounts rejected by the selected mode
   * @throws IllegalStateException    if the document is a PDF and {@code paniolo-facturx} is missing
   * @see #export(ImportResult, ExportVariant, InvoiceSyntax)
   */
  public ImportResult importInvoice(byte[] document,
                                    ReadMode mode) {
    Objects.requireNonNull(document,
                           "document");
    PanioloStopWatch watch = super.logStart("Paniolo.importInvoice");
    byte[] xml = isPdf(document) ?
                 facturX().extract(checkedPdf(document))
                          .xml() :
                 document;
    ImportResult result = invoiceReader(xml).importXml(xml,
                                                       mode);
    super.logStop(watch);
    return result;
  }

  /**
   * Exports an imported invoice in the explicitly chosen variant.
   *
   * <ul>
   *   <li>{@link ExportVariant#ORIGINAL} &ndash; the received XML, byte for byte. A syntax, if given,
   *       must be the syntax of the received XML; the original is never converted.</li>
   *   <li>{@link ExportVariant#NORMALIZED} &ndash; the invoice model written in the given syntax. If
   *       {@link ImportResult#isNormalized()} is true, the amounts differ from the received ones. It
   *       is refused if the document states taxes of a type the model does not keep (not VAT and not AAM)
   *       ({@link io.github.nalukit.paniolo.xml.ReadWarning#OTHER_TAX}).</li>
   *   <li>{@link ExportVariant#NORMALIZED_DROPPING_OTHER_TAXES} &ndash; like
   *       {@link ExportVariant#NORMALIZED}, but explicitly without those taxes; the amount due is
   *       lower than the received one.</li>
   * </ul>
   *
   * @param imported the import result; must not be {@code null}
   * @param variant  the variant to export; must not be {@code null}
   * @param syntax   the target syntax; required for {@link ExportVariant#NORMALIZED}, optional for
   *                 {@link ExportVariant#ORIGINAL}
   * @return the exported XML
   * @throws NullPointerException     if imported or variant is null, or syntax is null for
   *                                  {@link ExportVariant#NORMALIZED}
   * @throws IllegalArgumentException if the original is requested in another syntax, or the invoice
   *                                  contains content the chosen syntax cannot express
   * @see #importInvoice(byte[], ReadMode)
   */
  public byte[] export(ImportResult imported,
                       ExportVariant variant,
                       InvoiceSyntax syntax) {
    Objects.requireNonNull(imported,
                           "imported");
    PanioloStopWatch watch = super.logStart("Paniolo.export");
    if (variant == ExportVariant.ORIGINAL && syntax != null) {
      byte[] original = imported.originalXml();
      if (isZugferd1(original) || syntax(original) != syntax) {
        throw new IllegalArgumentException("The original invoice is not " + syntax + " XML; export it as " + ExportVariant.NORMALIZED + " to convert it");
      }
    }
    byte[] result = imported.export(variant,
                                    variant.isNormalized() ?
                                    writer(syntax) :
                                    null);
    super.logStop(watch);
    return result;
  }

  /**
   * Detects the document type of invoice XML from its root element, without reading or validating
   * the document.
   *
   * <p>Only the root element is parsed, so the call is fast even for large documents. Useful to route
   * documents or to log what was received:
   *
   * <pre>{@code
   * switch (paniolo.detect(xml)) {
   *   case UBL_INVOICE     -> ...;   // urn:oasis:names:specification:ubl:schema:xsd:Invoice-2
   *   case UBL_CREDIT_NOTE -> ...;   // urn:oasis:names:specification:ubl:schema:xsd:CreditNote-2
   *   case CII             -> ...;   // CrossIndustryInvoice, incl. all Factur-X / ZUGFeRD 2.x profiles
   * }
   * }</pre>
   *
   * <p>The type does not tell the profile (XRechnung, Factur-X BASIC, ...); the profile is stated in
   * the specification identifier (BT-24) of the document.
   *
   * @param xml the invoice XML; must not be {@code null}
   * @return the document type
   * @throws IllegalArgumentException if the XML is not well-formed, has no root element, or the root
   *                                  element is not a supported invoice; also for ZUGFeRD 1.0, which
   *                                  is no {@link ValidationProfile.Syntax} (validate it with
   *                                  {@link #validate(byte[])})
   * @see #detect(byte[])
   */
  public ValidationProfile.Syntax detect(String xml) {
    Objects.requireNonNull(xml,
                           "xml");
    PanioloStopWatch         watch  = super.logStart("Paniolo.detect");
    ValidationProfile.Syntax result = detect(xml.getBytes(StandardCharsets.UTF_8));
    super.logStop(watch);
    return result;
  }

  /**
   * Detects the document type of invoice XML bytes from its root element; see
   * {@link #detect(String)}.
   *
   * <p>The encoding is taken from the XML declaration. PDFs are not supported here; extract the XML
   * first with {@link #extractXml(byte[])}.
   *
   * @param xml the invoice XML; must not be {@code null}
   * @return the document type
   * @throws IllegalArgumentException if the XML is not well-formed, has no root element, or the root
   *                                  element is not a supported invoice
   */
  public ValidationProfile.Syntax detect(byte[] xml) {
    Objects.requireNonNull(xml,
                           "xml");
    PanioloStopWatch         watch  = super.logStart("Paniolo.detect");
    ValidationProfile.Syntax result = detectRoot(xml);
    super.logStop(watch);
    return result;
  }

  /**
   * Checks cheaply whether a document is an electronic invoice according to EN 16931: UBL Invoice,
   * UBL CreditNote or CII XML, or a Factur-X / ZUGFeRD 2.x PDF with such an XML embedded. Never
   * throws for unsuitable content.
   *
   * <p>Only the start of the XML is read: the root element and, for CII, the specification
   * identifier (BT-24) in the document context. For a PDF, only the cross-reference table, the
   * catalog with the embedded files and the start of the embedded invoice XML are read, without XMP
   * metadata, page content or PDF/A checks. Validity is not checked; use {@link #validate(byte[])}
   * for that.
   *
   * <pre>{@code
   * byte[] received = Files.readAllBytes(path);
   * if (paniolo.isEInvoice(received)) {
   *   ValidationResult result = paniolo.validate(received);
   * }
   * }</pre>
   *
   * <p>The Factur-X / ZUGFeRD profiles MINIMUM and BASIC WL carry no invoice lines and are no
   * electronic invoices in Germany; like ZUGFeRD 1.0, Order-X and despatch advices they yield
   * {@code false}. A CII document without BT-24 counts as an electronic invoice.
   *
   * @param xmlOrPdf invoice XML or PDF; must not be {@code null}
   * @return {@code true} if the document is an electronic invoice
   * @throws IllegalStateException if the content is a PDF and {@code paniolo-facturx} is missing
   * @see #probe(byte[])
   */
  public boolean isEInvoice(byte[] xmlOrPdf) {
    return probe(xmlOrPdf).isPresent();
  }

  /**
   * Determines cheaply the document type of an electronic invoice in XML or PDF form, like
   * {@link #isEInvoice(byte[])}, and returns it. Unlike {@link #detect(byte[])}, it accepts PDFs
   * and reports unsuitable content as empty result instead of an exception.
   *
   * @param xmlOrPdf invoice XML or PDF; must not be {@code null}
   * @return the document type, or empty if the content is no electronic invoice (also for malformed
   * XML, PDFs that are unreadable, encrypted, or larger than {@link #maxPdfBytes()}, ZUGFeRD 1.0, and
   * the profiles MINIMUM and BASIC WL)
   * @throws IllegalStateException if the content is a PDF and {@code paniolo-facturx} is missing
   */
  public Optional<ValidationProfile.Syntax> probe(byte[] xmlOrPdf) {
    Objects.requireNonNull(xmlOrPdf,
                           "xmlOrPdf");
    PanioloStopWatch watch = super.logStart("Paniolo.probe");
    ValidationProfile.Syntax result = isPdf(xmlOrPdf) ?
                                      isTooLarge(xmlOrPdf) ?
                                      null :
                                      facturX().probeInvoice(xmlOrPdf,
                                                             Paniolo::probeXml) :
                                      probeXml(new ByteArrayInputStream(xmlOrPdf));
    super.logStop(watch);
    return Optional.ofNullable(result);
  }

  /**
   * Reads the start of invoice XML: the root element and, for CII, BT-24 up to the end of the
   * document context. Returns null for no electronic invoice, MINIMUM and BASIC WL.
   */
  private static ValidationProfile.Syntax probeXml(InputStream input) {
    try {
      var reader = XmlDocuments.streamReader(input);
      try {
        while (reader.hasNext()) {
          if (reader.next() == XMLStreamConstants.START_ELEMENT) {
            var syntax = syntax(reader.getNamespaceURI(),
                                reader.getLocalName());
            if (syntax != ValidationProfile.Syntax.CII) {
              return syntax;
            }
            var profile = FacturXProfile.ofSpecificationId(ciiSpecificationId(reader));
            return profile == FacturXProfile.MINIMUM || profile == FacturXProfile.BASIC_WL ?
                   null :
                   syntax;
          }
        }
      } finally {
        reader.close();
      }
    } catch (XMLStreamException e) {
      return null;
    }
    return null;
  }

  /**
   * BT-24 of a CII invoice whose root element the reader is positioned on, or null if the document
   * context has none. Stops at the end of the document context.
   */
  private static String ciiSpecificationId(XMLStreamReader reader)
      throws XMLStreamException {
    boolean guideline = false;
    while (reader.hasNext()) {
      int event = reader.next();
      if (event == XMLStreamConstants.START_ELEMENT) {
        if (!guideline && RAM.equals(reader.getNamespaceURI()) && "GuidelineSpecifiedDocumentContextParameter".equals(reader.getLocalName())) {
          guideline = true;
        } else if (guideline && RAM.equals(reader.getNamespaceURI()) && "ID".equals(reader.getLocalName())) {
          return reader.getElementText()
                       .strip();
        } else if (CII.equals(reader.getNamespaceURI()) && "ExchangedDocument".equals(reader.getLocalName())) {
          // The document context precedes the document; without context there is no BT-24.
          return null;
        }
      } else if (event == XMLStreamConstants.END_ELEMENT) {
        if ("ExchangedDocumentContext".equals(reader.getLocalName())) {
          return null;
        }
        if (RAM.equals(reader.getNamespaceURI()) && "GuidelineSpecifiedDocumentContextParameter".equals(reader.getLocalName())) {
          guideline = false;
        }
      }
    }
    return null;
  }

  /**
   * Validates invoice XML; the document type and the rules to apply are detected from the content.
   *
   * <p>The validation runs the official checks in stages and reports every finding as a
   * {@link ValidationMessage} with the original rule identifier (e.g. {@code BR-DE-15}), severity,
   * XPath location and {@link ValidationMessage.Stage stage}: XML parsing, XML schema, Schematron.
   *
   * <pre>{@code
   * ValidationResult result = paniolo.validate(xml);
   * System.out.println(result.profileName());        // e.g. "EN16931 XRechnung (UBL Invoice)"
   * if (!result.isValid()) {                         // ERROR or FATAL findings
   *   for (ValidationMessage m : result.messages()) {
   *     System.out.printf("%s %s at %s: %s%n", m.severity(), m.ruleId(), m.location(), m.message());
   *   }
   * }
   * String report = result.toXml();                  // machine-readable report, e.g. for archiving
   * }</pre>
   *
   * <p><b>Which rules are applied?</b> They are chosen from the specification identifier (BT-24):
   * <ul>
   *   <li>XRechnung &ndash; the EN 16931 and XRechnung rules of the configured KoSIT bundle, in the
   *       scenario the identifier selects: standard, extension, or CVD (Clean Vehicles Directive).
   *       The identifier must match one of the {@code scenarios.xml} of the bundle exactly, as in the
   *       KoSIT validator.</li>
   *   <li>An identifier that states XRechnung (contains {@code xrechnung} in any spelling) but that
   *       no supported version and scenario accepts for the document type, e.g. an unknown version
   *       {@code ...xrechnung_9.9}, the XRechnung 3.0 version under the namespace of XRechnung 2
   *       ({@code urn:xoev-de:kosit:standard:xrechnung_3.0}), appended parts
   *       ({@code ...xrechnung_3.0#garbage}), or the extension for UBL CreditNote &ndash; checked
   *       against the configured XRechnung rules, so the other findings stay visible, and
   *       <em>invalid</em> with the error {@code XR-SPECIFICATION-UNSUPPORTED} at BT-24. Its message
   *       names the identifier, the reason and the supported identifiers.</li>
   *   <li>Plain EN 16931, Peppol BIS Billing and other identifiers that do not state XRechnung
   *       &ndash; the same rules, but the
   *       findings of the XRechnung CIUS ({@code BR-DE}, {@code BR-DEX}, {@code BR-TMP} and, except
   *       for Peppol, {@code PEPPOL-EN16931}) are information, e.g. a missing buyer reference
   *       {@code BR-DE-15}: they do not apply to a document that does not state XRechnung. The
   *       information {@code XR-NOT-STATED} says so. A recipient that requires XRechnung rejects
   *       on them with an {@link io.github.nalukit.paniolo.validation.AcceptancePolicy}, e.g.
   *       {@code AcceptancePolicy.officialRules().rejectOn("BR-DE-15")}. The rules of EN 16931
   *       keep their original severities; the severity overrides of the XRechnung scenario do not
   *       apply to such a document.</li>
   *   <li>An older XRechnung version 1.2, 2.0, 2.1, 2.2 or 2.3 &ndash; the packaged KoSIT release of
   *       that version (see {@code XrechnungRules.LEGACY_VERSIONS}), with the information
   *       {@code XR-OLDER-VERSION}.</li>
   *   <li>The XRechnung extension ({@link ProcessControl#XRECHNUNG_3_EXTENSION}, or that of an older
   *       version) &ndash; the rules of the extension scenario, e.g. allowing sub invoice lines; only
   *       for the document types the version defines it for (XRechnung 3.0, 2.3 and 2.2: UBL Invoice
   *       and CII; 2.1 and 2.0: UBL Invoice; 1.2: none).</li>
   *   <li>CII with a Factur-X profile MINIMUM, BASIC WL, BASIC or EXTENDED (also in the ZUGFeRD 2.0 /
   *       2.1 notation) &ndash; validated like {@link #validate(byte[], FacturXProfile)}, i.e. with
   *       the official Factur-X rules of the profile.</li>
   *   <li>ZUGFeRD 1.0 ({@code rsm:CrossIndustryDocument}) &ndash; the schema and Schematron of
   *       ZUGFeRD 1.0, plus the warning {@code FX-ZUGFERD-1}: ZUGFeRD 1.0 does not meet EN 16931,
   *       migrate it with {@link #migrateZugferd1(byte[])}.</li>
   *   <li>EN 16931:2026, e.g. XRechnung 4.0 ({@code urn:cen.eu:en16931:2026...}) &ndash; not
   *       checked: its official rules are not published yet, and the rules of EN 16931:2017 would
   *       report findings that do not apply and miss those that do. The result is invalid with the
   *       single error {@code EN16931-2026-NOT-SUPPORTED}.</li>
   * </ul>
   *
   * <p><b>Performance:</b> the first validation of a document type compiles the schema and Schematron;
   * later validations reuse the compiled validator and are fast. Call {@link #warmUp()} at
   * application start if the first request must be fast.
   *
   * <p>Malformed XML is reported by an {@link IllegalArgumentException}, because the document type
   * cannot be detected. To get malformed XML as a {@code FATAL} finding instead, use
   * {@link #validate(byte[], ValidationProfile.Syntax)}, or configure
   * {@link Builder#unknownDocuments(UnknownDocumentHandling)} with
   * {@link UnknownDocumentHandling#REPORT_INVALID} for every undetectable document.
   *
   * @param xml the invoice XML; must not be {@code null}
   * @return the findings; never {@code null}
   * @throws IllegalArgumentException if the XML is not well-formed or is not a supported invoice; with
   *                                  {@link UnknownDocumentHandling#REPORT_INVALID} an invalid result
   *                                  instead
   * @see #validate(byte[])
   */
  public ValidationResult validate(String xml) {
    PanioloStopWatch watch = super.logStart("Paniolo.validate");
    // Converted once for detection and the calculation check; the rules still validate the
    // characters, so the encoding of the XML declaration stays ignored.
    byte[] bytes = xml.getBytes(StandardCharsets.UTF_8);
    if (isZugferd1(bytes)) {
      ValidationResult result = validateZugferd1(zugferd1Validator().validate(xml));
      return measured(watch,
                      calculated(bytes,
                                 result));
    }
    var unknown = new ArrayList<ValidationMessage>();
    var type    = detect(bytes,
                         unknown,
                         ValidationMessage.Stage.XML);
    if (type == null) {
      return measured(watch,
                      unknownDocument(unknown));
    }
    String specificationId = specificationId(type,
                                             () -> new StringReader(xml));
    ValidationResult result = validateFacturX(facturXProfile(type,
                                                             specificationId),
                                              type,
                                              specificationId,
                                              () -> new StringReader(xml),
                                              validator -> validator.validate(xml));
    return measured(watch,
                    calculated(bytes,
                               result));
  }

  /**
   * Validates invoice XML or a complete Factur-X / ZUGFeRD PDF; the format, document type and rules
   * are detected from the content.
   *
   * <p>This is the method to use for received files:
   *
   * <pre>{@code
   * ValidationResult result = paniolo.validate(Files.readAllBytes(path));   // XML or PDF
   * List<ValidationMessage> pdfaFindings = result.messages(ValidationMessage.Stage.PDF_A);
   * }</pre>
   *
   * <p><b>XML</b> is validated like {@link #validate(String)}; the encoding is taken from the XML
   * declaration.
   *
   * <p><b>PDF</b> (requires {@code paniolo-facturx}) is checked in three stages, whose findings are
   * combined in one result:
   * <ol>
   *   <li>{@link ValidationMessage.Stage#HYBRID HYBRID} &ndash; the Factur-X container: embedded invoice
   *       file, its relationship and MIME type, and the XMP metadata. The producing software is added
   *       as information {@code FX-PRODUCER} to help tracing systematic errors.</li>
   *   <li>{@link ValidationMessage.Stage#PDF_A PDF_A} &ndash; PDF/A conformance (ISO 19005), if
   *       {@code paniolo-pdfa} is on the classpath; otherwise the information
   *       {@code PDFA-NOT-CHECKED}.</li>
   *   <li>The embedded invoice XML, validated like {@link #validate(byte[], FacturXProfile)} for the
   *       profile stated in the XMP metadata or the file name. An embedded ZUGFeRD 1.0 invoice is
   *       checked against the ZUGFeRD 1.0 rules and yields the warning {@code FX-ZUGFERD-1}.</li>
   * </ol>
   *
   * <p>Container errors that make the XML unreachable (e.g. {@code FX-NOT-PDF},
   * {@code FX-NO-INVOICE}) are reported as findings; the XML stage is then skipped.
   *
   * @param xml the invoice XML or PDF; must not be {@code null}
   * @return the findings of all stages; never {@code null}
   * @throws IllegalArgumentException if standalone XML is not well-formed or not a supported invoice;
   *                                  with {@link UnknownDocumentHandling#REPORT_INVALID} an invalid
   *                                  result instead
   * @throws IllegalStateException    if the document is a PDF and {@code paniolo-facturx} is missing
   */
  public ValidationResult validate(byte[] xml) {
    return validate(Content.copyOf(Objects.requireNonNull(xml,
                                                          "xml")));
  }

  private ValidationResult validate(Content content) {
    byte[]           xml    = content.bytes();
    PanioloStopWatch watch  = super.logStart("Paniolo.validate");
    ValidationResult result = isPdf(xml) ?
                              validateHybrid(xml) :
                              validateXml(xml);
    return measured(watch,
                    content,
                    result.profileName()
                          .equals(UNKNOWN_DOCUMENT) ?
                    result :
                    calculated(xml,
                               result));
  }

  /**
   * Validates standalone invoice XML; see {@link #validate(byte[])}.
   */
  private ValidationResult validateXml(byte[] xml) {
    if (isZugferd1(xml)) {
      return validateZugferd1(zugferd1Validator().validate(stream(xml)));
    }
    var unknown = new ArrayList<ValidationMessage>();
    var type    = detect(xml,
                         unknown,
                         ValidationMessage.Stage.XML);
    if (type == null) {
      return unknownDocument(unknown);
    }
    String specificationId = specificationId(type,
                                             reader(xml));
    return validateFacturX(facturXProfile(type,
                                          specificationId),
                           type,
                           specificationId,
                           reader(xml),
                           validator -> validator.validate(stream(xml)));
  }

  /**
   * Validates XML against the EN 16931 and XRechnung rules of an explicitly chosen document type,
   * without any detection.
   *
   * <p>Use this method when you need a {@link ValidationResult} for <em>every</em> input, e.g. in an
   * upload endpoint or a batch job: malformed XML is not thrown as an exception but reported as a
   * {@code FATAL} finding of stage {@link ValidationMessage.Stage#XML XML}, and a document of another
   * type fails the schema check.
   *
   * <pre>{@code
   * // The channel only accepts UBL invoices; report everything else as findings.
   * ValidationResult result = paniolo.validate(upload, ValidationProfile.Syntax.UBL_INVOICE);
   * }</pre>
   *
   * <p>No profile detection takes place: Factur-X profiles and the XRechnung extension are
   * <em>not</em> recognized; the document is always checked against EN 16931 and XRechnung. Use
   * {@link #validate(byte[])} for automatic rule selection. A document whose specification
   * identifier (BT-24) states XRechnung but is not supported for the document type is invalid with
   * the error {@code XR-SPECIFICATION-UNSUPPORTED}, as in {@link #validate(String)}.
   *
   * @param xml  the XML; must not be {@code null}
   * @param type the document type to validate against; must not be {@code null}
   * @return the findings; never {@code null}
   */
  public ValidationResult validate(byte[] xml,
                                   ValidationProfile.Syntax type) {
    return validate(Content.copyOf(Objects.requireNonNull(xml,
                                                          "xml")),
                    type);
  }

  private ValidationResult validate(Content content,
                                    ValidationProfile.Syntax type) {
    byte[]           xml    = content.bytes();
    PanioloStopWatch watch  = super.logStart("Paniolo.validate");
    String specificationId = specificationId(type,
                                             reader(xml));
    ValidationResult result = (statesXrechnung(specificationId) ?
                               validator(type) :
                               validatorOriginalSeverities(type)).validate(stream(xml));
    if (statesXrechnung(specificationId) &&
        !SpecificationGenerations.isEn16931Of2026(specificationId) &&
        selectXrechnung(type,
                        specificationId) == null) {
      result = unsupportedXrechnung(type,
                                    specificationId,
                                    result);
    }
    return measured(watch,
                    content,
                    calculated(xml,
                               result));
  }

  /**
   * Validates invoice XML or a Factur-X / ZUGFeRD PDF read from a stream.
   *
   * <p>The stream is read into memory, up to {@link #maxXmlBytes()} for XML and
   * {@link #maxPdfBytes()} for a PDF, and handled like
   * {@link #validate(byte[])}. The stream is <em>not</em> closed; the caller keeps ownership:
   *
   * <pre>{@code
   * try (InputStream in = request.getInputStream()) {
   *   ValidationResult result = paniolo.validate(in);
   * }
   * }</pre>
   *
   * @param xml the stream with the invoice XML or PDF; must not be {@code null}
   * @return the findings; never {@code null}
   * @throws UncheckedIOException     if reading the stream fails
   * @throws IllegalArgumentException if standalone XML is not well-formed or not a supported invoice;
   *                                  with {@link UnknownDocumentHandling#REPORT_INVALID} an invalid
   *                                  result instead
   * @throws IllegalStateException    if the document is a PDF and {@code paniolo-facturx} is missing
   */
  public ValidationResult validate(InputStream xml) {
    PanioloStopWatch watch  = super.logStart("Paniolo.validate");
    ValidationResult result = validate(Content.own(readAll(xml)));
    return measured(watch,
                    result);
  }

  /**
   * Validates invoice XML against the rules of an explicitly given Factur-X / ZUGFeRD profile, e.g.
   * an extracted {@code factur-x.xml} whose profile you know from the XMP metadata.
   *
   * <pre>{@code
   * ValidationResult result = paniolo.validate(paniolo.extractXml(pdf), FacturXProfile.BASIC);
   * }</pre>
   *
   * <p>CII is checked against the official Factur-X schema and Schematron of the profile: those
   * packaged in {@code paniolo-rules} (FeRD release ZUGFeRD 2.6.0 / Factur-X 1.10.0), or the
   * release configured with {@link Builder#facturXVersion(FacturXVersion)} or
   * {@link Builder#facturXRules(Path)}. Profile XRECHNUNG is always checked
   * against EN 16931 and XRechnung. With {@link Builder#en16931Check(boolean)} the profiles BASIC and
   * EN 16931 are checked against the rules of EN 16931 as well.
   *
   * <p>The Factur-X schemas describe CII only. UBL XML with a Factur-X profile is checked against
   * EN 16931: MINIMUM and BASIC WL are not checked (warning {@code FX-RULES-REQUIRED}, because
   * EN 16931 does not apply to documents without lines), EXTENDED yields the information
   * {@code FX-EXTENDED-NOT-CHECKED}. If you do not know the profile, use {@link #validate(byte[])},
   * which takes it from BT-24.
   *
   * @param xml     the invoice XML; must not be {@code null}
   * @param profile the Factur-X profile whose rules apply; must not be {@code null}
   * @return the findings; never {@code null}
   * @throws IllegalArgumentException if the XML is not well-formed or not a supported invoice; with
   *                                  {@link UnknownDocumentHandling#REPORT_INVALID} an invalid result
   *                                  instead
   */
  public ValidationResult validate(byte[] xml,
                                   FacturXProfile profile) {
    Objects.requireNonNull(profile,
                           "profile");
    return validate(Content.copyOf(Objects.requireNonNull(xml,
                                                          "xml")),
                    profile);
  }

  private ValidationResult validate(Content content,
                                    FacturXProfile profile) {
    byte[]           xml   = content.bytes();
    PanioloStopWatch watch = super.logStart("Paniolo.validate");
    var unknown = new ArrayList<ValidationMessage>();
    var type    = detect(xml,
                         unknown,
                         ValidationMessage.Stage.XML);
    if (type == null) {
      return measured(watch,
                      content,
                      unknownDocument(unknown));
    }
    ValidationResult result = validateFacturX(profile,
                                              type,
                                              specificationId(type,
                                                              reader(xml)),
                                              reader(xml),
                                              validator -> validator.validate(stream(xml)));
    return measured(watch,
                    content,
                    calculated(xml,
                               result));
  }

  /**
   * Writes the invoice in the given syntax and validates the result in one step.
   *
   * <p>Ideal as a final check before sending an invoice you created with the model, or in unit
   * tests of your invoice mapping:
   *
   * <pre>{@code
   * ValidationResult result = paniolo.validate(invoice, InvoiceSyntax.UBL);
   * if (result.isValid()) {
   *   send(paniolo.toBytes(invoice, InvoiceSyntax.UBL));
   * }
   * }</pre>
   *
   * <p>Equivalent to {@code validate(toBytes(invoice, syntax))}; the rules are selected from the
   * specification identifier (BT-24) of the invoice as described in {@link #validate(String)}. If you
   * need the XML anyway, write it once with {@link #toBytes(Invoice, InvoiceSyntax)} and validate the
   * bytes to avoid writing twice.
   *
   * @param invoice the invoice; must not be {@code null}
   * @param syntax  the syntax to write and validate; must not be {@code null}
   * @return the findings; never {@code null}
   * @throws IllegalArgumentException if the invoice contains content the syntax cannot express, or
   *                                  its specification identifier states EN 16931:2026 (writing
   *                                  rejects it, see {@link #toXml(Invoice, InvoiceSyntax)})
   */
  public ValidationResult validate(Invoice invoice,
                                   InvoiceSyntax syntax) {
    PanioloStopWatch watch = super.logStart("Paniolo.validate");
    ValidationResult result = validate(Content.own(toBytes(invoice,
                                                           syntax)));
    return measured(watch,
                    result);
  }

  /**
   * Creates a Factur-X / ZUGFeRD hybrid invoice: the invoice is written as CII and embedded into
   * the given PDF/A document, which becomes a PDF/A-3 document with the matching XMP metadata.
   * Requires {@code paniolo-facturx}.
   *
   * <p>Paniolo does not render the invoice. You create the visual PDF yourself (e.g. with your
   * reporting tool, as PDF/A-1, -2 or -3) and Paniolo adds the machine-readable XML:
   *
   * <pre>{@code
   * Invoice invoice = Invoice.create()
   *                          .processControl(ProcessControl.en16931())   // must match the profile
   *                          ...
   *                          .build();
   * byte[] pdfA    = report.renderAsPdfA(invoice);                       // your visual invoice
   * byte[] facturX = paniolo.toFacturX(invoice, pdfA, FacturXProfile.EN16931);
   * }</pre>
   *
   * <p><b>Profile and specification identifier.</b> The specification identifier (BT-24) of the
   * invoice must be the one of the profile ({@link FacturXProfile#getSpecificationId()}); use the
   * matching factory of {@link ProcessControl}:
   *
   * <table>
   *   <caption>Profile and process control</caption>
   *   <tr><th>Profile</th><th>Process control</th><th>Embedded as</th></tr>
   *   <tr><td>{@link FacturXProfile#MINIMUM}</td><td>{@link ProcessControl#facturXMinimum()}</td>
   *       <td>{@code factur-x.xml}</td></tr>
   *   <tr><td>{@link FacturXProfile#BASIC_WL}</td><td>{@link ProcessControl#facturXBasicWl()}</td>
   *       <td>{@code factur-x.xml}</td></tr>
   *   <tr><td>{@link FacturXProfile#BASIC}</td><td>{@link ProcessControl#facturXBasic()}</td>
   *       <td>{@code factur-x.xml}</td></tr>
   *   <tr><td>{@link FacturXProfile#EN16931}</td><td>{@link ProcessControl#en16931()}</td>
   *       <td>{@code factur-x.xml}</td></tr>
   *   <tr><td>{@link FacturXProfile#EXTENDED}</td><td>{@link ProcessControl#facturXExtended()}</td>
   *       <td>{@code factur-x.xml}</td></tr>
   *   <tr><td>{@link FacturXProfile#XRECHNUNG}</td><td>{@link ProcessControl#xrechnung()}</td>
   *       <td>{@code xrechnung.xml}</td></tr>
   * </table>
   *
   * <p>MINIMUM and BASIC WL carry no invoice lines; build the invoice without lines and with stated
   * totals ({@code Invoice.Builder.statedTotals}). In Germany both are only booking aids, not
   * invoices in the sense of the VAT law; use BASIC or higher for real invoices.
   *
   * <p>The result is not validated. Check it with {@link #validate(byte[])} before you pass it on,
   * with {@code paniolo-pdfa} on the classpath to cover the PDF/A conformance as well. A PDF with active
   * content such as JavaScript is rejected. If the PDF comes from somebody else, use
   * {@link Builder#strictPdfTemplates(boolean)}; see <em>PDFs of your own</em> in {@link Paniolo}.
   *
   * <p>The embedded XML is compressed and the PDF is saved with object streams; the streams of
   * {@code pdf} are taken as they are, so pass a compressed PDF to get a small file.
   *
   * @param invoice the invoice to embed; must not be {@code null}
   * @param pdf     PDF/A-1, -2 or -3 document with the visual representation of the invoice; must
   *                not be {@code null}
   * @param profile Factur-X profile; must not be {@code null}
   * @return the Factur-X PDF/A-3 document
   * @throws IllegalArgumentException if the specification identifier does not match the profile, the
   *                                  invoice content does not fit the profile, or the PDF is not
   *                                  PDF/A, encrypted, has active content, or already contains an
   *                                  invoice
   * @throws IllegalStateException    if {@code paniolo-facturx} is missing
   * @see #toFacturX(Invoice, byte[], FacturXProfile, List)
   */
  public byte[] toFacturX(Invoice invoice,
                          byte[] pdf,
                          FacturXProfile profile) {
    PanioloStopWatch watch = super.logStart("Paniolo.toFacturX");
    byte[] result = toFacturX(invoice,
                              pdf,
                              profile,
                              List.of());
    super.logStop(watch);
    return result;
  }

  /**
   * Creates a Factur-X / ZUGFeRD hybrid invoice like
   * {@link #toFacturX(Invoice, byte[], FacturXProfile)} and embeds further files next to the
   * invoice XML, e.g. a time sheet, a delivery note or a signed contract.
   *
   * <pre>{@code
   * byte[] facturX = paniolo.toFacturX(invoice,
   *                                    pdfA,
   *                                    FacturXProfile.EN16931,
   *                                    List.of(PdfAttachment.of("timesheet.pdf",
   *                                                             timesheet,
   *                                                             "application/pdf")));
   * }</pre>
   *
   * <p>Each attachment is associated with the document as PDF/A-3 requires, with the relationship of
   * the {@link PdfAttachment} ({@link io.github.nalukit.paniolo.config.AfRelationship#SUPPLEMENT} for
   * {@link PdfAttachment#of(String, byte[], String)}). Supporting documents of the invoice (BG-24) can
   * be passed with {@link PdfAttachment#of(io.github.nalukit.paniolo.model.common.Attachment)}.
   *
   * <p>Files already embedded in the PDF are kept. Every file name may occur only once in the PDF,
   * and the reserved names of the invoice XML ({@link PdfAttachment#INVOICE_FILE_NAMES}) cannot be
   * used. {@link PdfAttachmentLimits} states how many files can be embedded and how large they may be.
   * Read the attachments back with {@link #attachments(byte[])}.
   *
   * @param invoice     the invoice to embed; must not be {@code null}
   * @param pdf         PDF/A-1, -2 or -3 document with the visual invoice; must not be {@code null}
   * @param profile     Factur-X profile; must not be {@code null}
   * @param attachments further files; may be empty, must not be {@code null}
   * @return the Factur-X PDF/A-3 document
   * @throws IllegalArgumentException if the specification identifier does not match the profile, the
   *                                  PDF is not PDF/A, encrypted, has active content, or already
   *                                  contains an invoice, an attachment name is used twice or already
   *                                  in the PDF, or the attachments exceed {@link PdfAttachmentLimits}
   * @throws IllegalStateException    if {@code paniolo-facturx} is missing
   */
  public byte[] toFacturX(Invoice invoice,
                          byte[] pdf,
                          FacturXProfile profile,
                          List<PdfAttachment> attachments) {
    Objects.requireNonNull(attachments,
                           "attachments");
    Objects.requireNonNull(invoice,
                           "invoice");
    Objects.requireNonNull(pdf,
                           "pdf");
    Objects.requireNonNull(profile,
                           "profile");
    PdfAttachmentLimits.check(attachments);
    checkFacturXProfile(invoice,
                        profile);
    PanioloStopWatch watch = super.logStart("Paniolo.toFacturX");
    byte[] xml = toBytes(invoice,
                         InvoiceSyntax.CII);
    byte[] result = embedChecked(pdf,
                                 template -> facturX().embed(template,
                                                             xml,
                                                             profile,
                                                             List.copyOf(attachments)));
    super.logStop(watch);
    return result;
  }

  /**
   * Embeds existing invoice XML into a PDF/A document, byte for byte, and validates the result.
   * Requires {@code paniolo-facturx}.
   *
   * <p>Unlike {@link #toFacturX(Invoice, byte[], FacturXProfile)} the XML is not read into the
   * invoice model and written again, so content of other producers stays exactly as it is:
   * {@link #extractXml(byte[])} returns the same bytes.
   *
   * <pre>{@code
   * FacturXResult result = paniolo.embedXml(pdfA, Files.readAllBytes(xml), FacturXProfile.EN16931);
   * if (result.isValid()) {
   *   Files.write(target, result.pdf());
   * } else {
   *   result.validation().messages().forEach(m -> log.error(m.toLogString()));   // do not pass the PDF on
   * }
   * }</pre>
   *
   * <p><b>Checked before embedding</b> &ndash; rejected with an {@link IllegalArgumentException}:
   * <ul>
   *   <li>the profile can be embedded into a PDF ({@link FacturXProfile#isPdfWritable()}),</li>
   *   <li>the XML has at most {@link #maxXmlBytes()} bytes, and the attachments are within
   *       {@link PdfAttachmentLimits},</li>
   *   <li>the PDF is a PDF; the container checks of embedding reject PDFs that do not declare PDF/A or
   *       state another conformance level than A, B, or U, are encrypted, have active content such
   *       as JavaScript, or already contain an invoice; with
   *       {@link Builder#strictPdfTemplates(boolean)} also PDFs that do not conform to PDF/A,</li>
   *   <li>the XML is a well-formed UN/CEFACT CII {@code CrossIndustryInvoice}; UBL and ZUGFeRD 1.0
   *       cannot be embedded as Factur-X,</li>
   *   <li>the specification identifier (BT-24) of the XML belongs to the profile.</li>
   * </ul>
   *
   * <p><b>Checked after embedding</b> &ndash; reported in {@link FacturXResult#validation()}, like
   * {@link #validate(byte[])} for a PDF: the container, PDF/A conformance if {@code paniolo-pdfa} is
   * present, and the XML with the rules of the profile. An invalid XML is embedded anyway, so the
   * caller decides what to do with the findings: an invalid result still has a PDF, which is meant for
   * examining the findings and must not be sent as invoice. The validation does not check that the visual PDF
   * shows the content of the XML.
   *
   * <p>As with {@link #toFacturX(Invoice, byte[], FacturXProfile)}, the embedded XML is compressed
   * (its content stays byte for byte the same) and the PDF is saved with object streams.
   *
   * @param pdf         PDF/A-1, -2 or -3 document with the visual invoice; must not be {@code null}
   * @param xml         the CII invoice XML to embed unchanged; must not be {@code null}
   * @param profile     Factur-X profile; must not be {@code null}
   * @param attachments further files; may be empty, must not be {@code null}
   * @return the Factur-X PDF/A-3 document and its validation
   * @throws IllegalArgumentException if the profile cannot be embedded, the PDF is no PDF/A, is
   *                                  encrypted, has active content, or already contains an invoice,
   *                                  the XML is not CII or larger than {@link #maxXmlBytes()},
   *                                  its specification identifier does not match the profile, or the
   *                                  attachments exceed {@link PdfAttachmentLimits}
   * @throws IllegalStateException    if {@code paniolo-facturx} is missing
   * @see #embedXml(byte[], byte[], FacturXProfile)
   */
  public FacturXResult embedXml(byte[] pdf,
                                byte[] xml,
                                FacturXProfile profile,
                                List<PdfAttachment> attachments) {
    Objects.requireNonNull(pdf,
                           "pdf");
    Objects.requireNonNull(xml,
                           "xml");
    Objects.requireNonNull(profile,
                           "profile");
    Objects.requireNonNull(attachments,
                           "attachments");
    // Before the XML is copied, parsed, or compressed; the validation would refuse it only in the result.
    XmlDocuments.checkSize(xml);
    PdfAttachmentLimits.check(attachments);
    PanioloStopWatch watch = super.logStart("Paniolo.embedXml");
    if (!profile.isPdfWritable()) {
      throw new IllegalArgumentException("Profile " + profile.getConformanceLevel() + " is exchanged as CII XML and cannot be embedded into a PDF");
    }
    if (!isPdf(pdf)) {
      throw new IllegalArgumentException("The visual document is not a PDF");
    }
    byte[] content = xml.clone();
    if (isZugferd1(content)) {
      throw new IllegalArgumentException("ZUGFeRD 1.0 XML cannot be embedded as Factur-X; migrate it with migrateZugferd1(xml) first");
    }
    // The messages are for logs as well, so they do not quote the XML.
    var root = rootName(content);
    if (root == null) {
      throw new IllegalArgumentException("Invoice XML is not well-formed");
    }
    if (syntax(root.getNamespaceURI(),
               root.getLocalPart()) != ValidationProfile.Syntax.CII) {
      throw new IllegalArgumentException("Factur-X embeds UN/CEFACT CII XML, but the root element of the XML is not rsm:CrossIndustryInvoice");
    }
    String specificationId = guideline(reader(content).get());
    if (FacturXProfile.ofSpecificationId(specificationId) != profile) {
      throw new IllegalArgumentException("Factur-X profile " +
                                         profile +
                                         " requires specification identifier (BT-24) " +
                                         profile.getSpecificationId() +
                                         " at " +
                                         GUIDELINE_LOCATION +
                                         ", but the XML states " +
                                         (specificationId == null ?
                                          "none" :
                                          "another one"));
    }
    byte[] result = embedTemplate(pdf,
                                  template -> facturX().embed(template,
                                                              content,
                                                              profile,
                                                              List.copyOf(attachments)));
    var validation = validate(result);
    if (strictPdfTemplates) {
      requirePdfa("The PDF with the embedded XML",
                  validation.messages(ValidationMessage.Stage.PDF_A));
    }
    super.logStop(watch);
    return new FacturXResult(result,
                             validation);
  }

  /**
   * Embeds existing invoice XML into a PDF/A document without further files; see
   * {@link #embedXml(byte[], byte[], FacturXProfile, List)}.
   *
   * @param pdf     PDF/A-1, -2 or -3 document with the visual invoice; must not be {@code null}
   * @param xml     the CII invoice XML to embed unchanged; must not be {@code null}
   * @param profile Factur-X profile; must not be {@code null}
   * @return the Factur-X PDF/A-3 document and its validation
   * @throws IllegalArgumentException if the profile, the PDF or the XML is rejected
   * @throws IllegalStateException    if {@code paniolo-facturx} is missing
   */
  public FacturXResult embedXml(byte[] pdf,
                                byte[] xml,
                                FacturXProfile profile) {
    return embedXml(pdf,
                    xml,
                    profile,
                    List.of());
  }

  /**
   * Renders an invoice as visual PDF/A-3b document (PDF 1.7) with the default layout (German
   * labels). Requires {@code paniolo-facturx}.
   *
   * @param invoice the invoice; must not be {@code null}
   * @return the PDF/A-3b document, without embedded XML
   * @throws IllegalStateException if {@code paniolo-facturx} is missing
   * @see #toPdf(Invoice, PdfLayout)
   */
  public byte[] toPdf(Invoice invoice) {
    return toPdf(invoice,
                 PdfLayout.defaults());
  }

  /**
   * Renders a validation report as PDF/A-3b document (PDF 1.7) in the default layout (German labels); see
   * {@link #toReportPdf(ValidationResult, String, byte[], PdfLayout)}.
   *
   * @param result   the validation result; must not be {@code null}
   * @param fileName name of the validated file, or {@code null}
   * @param document the validated content, for its size and SHA-256, or {@code null}
   * @return the PDF/A-3b report
   * @throws IllegalStateException if {@code paniolo-facturx} is missing
   */
  public byte[] toReportPdf(ValidationResult result,
                            String fileName,
                            byte[] document) {
    return toReportPdf(result,
                       fileName,
                       document,
                       PdfLayout.defaults());
  }

  /**
   * Renders a validation report as PDF/A-3b by default or using the {@link PdfLayout#profile()
   * profile} of the layout, e.g. for departments that work with documents rather than XML.
   * Requires {@code paniolo-facturx}.
   *
   * <pre>{@code
   * byte[] received = Files.readAllBytes(path);
   * ValidationResult result = paniolo.validate(received);
   * byte[] pdf = paniolo.toReportPdf(result, path.getFileName().toString(), received);
   * }</pre>
   *
   * <p>The report is laid out as conformance report: a verdict in the color of the result (conform,
   * conform with warnings, not conform with the recommendation to reject the document), the number
   * of findings per severity, the time of rendering as validation time (UTC), the validated file with
   * its size and SHA-256, the profile and the rule releases of this instance, the validation stages
   * with their findings and result, the Schematron and PDF/A statistics if collected, and every
   * finding as a block with severity, complete rule identifier, message and location: the findings
   * of {@link ValidationResult#toXml()} and the CLI JSON, grouped by stage like the XML report. A
   * result without findings is rendered with the conform verdict. The machine-readable report
   * remains the basis; the PDF is a rendering of it.
   *
   * @param result   the validation result; must not be {@code null}
   * @param fileName name of the validated file, or {@code null}
   * @param document the validated content, for its size and SHA-256, or {@code null}
   * @param layout   language, fonts, accent color and footer; logo and sender address are not used
   * @return the PDF report in the profile of the layout
   * @throws IllegalArgumentException if a font of the layout cannot be read or embedded
   * @throws IllegalStateException    if {@code paniolo-facturx} is missing
   */
  public byte[] toReportPdf(ValidationResult result,
                            String fileName,
                            byte[] document,
                            PdfLayout layout) {
    Objects.requireNonNull(result,
                           "result");
    Objects.requireNonNull(layout,
                           "layout");
    PanioloStopWatch watch = super.logStart("Paniolo.toReportPdf");
    String profile = result.profileName() == null ?
                     "" :
                     result.profileName();
    String rules = profile.contains("Factur-X") || profile.contains("ZUGFeRD") ?
                   facturXRelease :
                   profile.contains("Order-X") ?
                   orderXRelease :
                   xrechnungRelease;
    if (profile.endsWith(EN16931_CHECK_NAME)) {
      rules += "; EN 16931 rules of " + xrechnungRelease;
    }
    if (calculationCheck) {
      rules += "; Paniolo calculation check";
    }
    byte[] pdf = pdfLayout().render(new PdfLayoutSupport.Report(result,
                                                                fileName,
                                                                document == null ?
                                                                null :
                                                                sha256(document),
                                                                document == null ?
                                                                -1 :
                                                                document.length,
                                                                Instant.now(),
                                                                rules),
                                    layout);
    super.logStop(watch);
    return pdf;
  }

  /**
   * Rejects a layout with watermark or the preview profile for a hybrid document: its embedded XML
   * would be valid while the visual part says it is not, or is no PDF/A.
   */
  private static void requireHybridLayout(PdfLayout layout) {
    Objects.requireNonNull(layout,
                           "layout");
    if (layout.watermark() != null) {
      throw new IllegalArgumentException("A watermark is only allowed for PDFs without embedded XML; use toPdf for a preview");
    }
    if (layout.profile().isPreview()) {
      throw new IllegalArgumentException("A preview profile is only allowed for PDFs without embedded XML; use toPdf");
    }
  }

  private static String sha256(byte[] content) {
    try {
      return HexFormat.of()
                      .formatHex(MessageDigest.getInstance("SHA-256")
                                              .digest(content));
    } catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException("SHA-256 is not available",
                                      e);
    }
  }

  /**
   * Renders an invoice as visual document: PDF/A-3b (PDF 1.7) by default, or the PDF/A-1b,
   * PDF 1.7, or PDF 2.0 preview that the {@link PdfLayout#withProfile(PdfProfile) profile} of the
   * layout selects. The document has a letterhead with seller and logo, recipient,
   * document data, lines with sub-lines and line allowances and charges, document allowances and
   * charges, totals with the VAT breakdown, payment details, notes, and the seller's legal details
   * in the footer of every page. Requires {@code paniolo-facturx}.
   *
   * <p>EXTENDED content (Factur-X EXTENDED and EXTENDED-CTC-FR) is shown as well: the document
   * status of a test or copy, further references, delivery terms and parties, line details such as
   * subtotal and information lines, product data, line parties and references, logistics service
   * charges, and the financial adjustments that lead to the amount due. Codes that only qualify
   * another value are not shown.
   *
   * <pre>{@code
   * byte[] pdf = paniolo.toPdf(invoice, PdfLayout.of(Locale.ENGLISH).withLogo(logo));
   * }</pre>
   *
   * <p>The document carries no XML; use {@link #toFacturX(Invoice, FacturXProfile, PdfLayout, List)}
   * for a hybrid invoice.
   *
   * <p>The profile of the layout selects the kind of PDF: {@link PdfProfile#PDF_A_3B} (the
   * default, PDF 1.7), {@link PdfProfile#PDF_A_1B} (PDF 1.4, e.g. as the visual part for
   * {@link #toFacturX(Invoice, byte[], FacturXProfile)}, which makes PDF/A-3 of it),
   * {@link PdfProfile#PREVIEW} (plain PDF 1.7, e.g. with a watermark), or
   * {@link PdfProfile#PREVIEW_2_0} (plain PDF 2.0). PDF/A-3 is based on PDF 1.7 and does not allow
   * PDF 2.0.
   *
   * @param invoice the invoice; must not be {@code null}
   * @param layout  language, logo, fonts, colors, and PDF profile; must not be {@code null}
   * @return the PDF document: PDF/A-3b by default, otherwise as the profile of the layout says
   * @throws IllegalArgumentException if the logo or a font of the layout cannot be read or embedded, or
   *                                  if the texts are longer than {@link #maxPdfTextLength()} or do
   *                                  not fit into the footer
   * @throws IllegalStateException    if {@code paniolo-facturx} is missing
   */
  public byte[] toPdf(Invoice invoice,
                      PdfLayout layout) {
    Objects.requireNonNull(invoice,
                           "invoice");
    Objects.requireNonNull(layout,
                           "layout");
    PanioloStopWatch watch = super.logStart("Paniolo.toPdf");
    byte[] result = pdfLayout().render(invoice,
                                       layout);
    super.logStop(watch);
    return result;
  }

  /**
   * Creates a Factur-X / ZUGFeRD hybrid invoice whose visual part Paniolo renders itself, with the
   * default layout and without further attachments. Requires {@code paniolo-facturx}.
   *
   * <pre>{@code
   * byte[] facturX = paniolo.toFacturX(invoice, FacturXProfile.EN16931);
   * }</pre>
   *
   * @param invoice the invoice; must not be {@code null}
   * @param profile Factur-X profile; must not be {@code null}
   * @return the Factur-X PDF/A-3 document
   * @throws IllegalArgumentException if the specification identifier does not match the profile or
   *                                  the invoice content does not fit the profile
   * @throws IllegalStateException    if {@code paniolo-facturx} is missing
   * @see #toFacturX(Invoice, FacturXProfile, PdfLayout, List)
   */
  public byte[] toFacturX(Invoice invoice,
                          FacturXProfile profile) {
    return toFacturX(invoice,
                     profile,
                     PdfLayout.defaults(),
                     List.of());
  }

  /**
   * Creates a Factur-X / ZUGFeRD hybrid invoice whose visual part Paniolo renders with
   * {@link #toPdf(Invoice, PdfLayout)}, and embeds the CII XML and further files like
   * {@link #toFacturX(Invoice, byte[], FacturXProfile, List)}. Requires {@code paniolo-facturx}.
   *
   * <pre>{@code
   * byte[] facturX = paniolo.toFacturX(invoice,
   *                                    FacturXProfile.XRECHNUNG,
   *                                    PdfLayout.defaults().withLogo(logo),
   *                                    List.of(PdfAttachment.of("timesheet.pdf", timesheet, "application/pdf")));
   * }</pre>
   *
   * @param invoice     the invoice; must not be {@code null}
   * @param profile     Factur-X profile; must not be {@code null}
   * @param layout      language, logo, fonts, and colors; must not be {@code null}
   * @param attachments further files; may be empty, must not be {@code null}
   * @return the Factur-X PDF/A-3 document
   * @throws IllegalArgumentException if the specification identifier does not match the profile, the
   *                                  invoice content does not fit the profile, an attachment name is
   *                                  used twice, the attachments exceed {@link PdfAttachmentLimits}, or
   *                                  the layout has a watermark
   * @throws IllegalStateException    if {@code paniolo-facturx} is missing
   */
  public byte[] toFacturX(Invoice invoice,
                          FacturXProfile profile,
                          PdfLayout layout,
                          List<PdfAttachment> attachments) {
    Objects.requireNonNull(invoice,
                           "invoice");
    Objects.requireNonNull(profile,
                           "profile");
    Objects.requireNonNull(layout,
                           "layout");
    Objects.requireNonNull(attachments,
                           "attachments");
    requireHybridLayout(layout);
    // Check the attachments and the profile before rendering, so a wrong invoice fails fast.
    PdfAttachmentLimits.check(attachments);
    checkFacturXProfile(invoice,
                        profile);
    return toFacturX(invoice,
                     toPdf(invoice,
                           layout),
                     profile,
                     attachments);
  }

  /**
   * Tells which software produced a PDF: producer and creator from the document information and XMP
   * metadata, and the e-invoicing software recognized from known signatures (as the Mustang project
   * recognizes them). Requires {@code paniolo-facturx}.
   *
   * <p>Useful to trace systematic errors in received invoices back to the software of the sender:
   *
   * <pre>{@code
   * PdfProducer producer = paniolo.producer(pdf);
   * log.info("Invoice produced by {}", producer.describe());   // e.g. Mustang (producer "PDFBox", creator "Mustang 2.27")
   * if (producer.isUnknown()) { ... }
   * }</pre>
   *
   * <p>{@link #validate(byte[])} adds the same information to its result as {@code FX-PRODUCER}.
   *
   * @param pdf the PDF document; must not be {@code null}
   * @return the producing software; fields are {@code null} where the document tells nothing
   * @throws IllegalArgumentException if the content is not a readable PDF
   * @throws IllegalStateException    if {@code paniolo-facturx} is missing
   */
  public PdfProducer producer(byte[] pdf) {
    PanioloStopWatch watch = super.logStart("Paniolo.producer");
    PdfProducer result = facturX().producer(checkedPdf(pdf));
    super.logStop(watch);
    return result;
  }

  /**
   * Returns the files embedded in a PDF apart from the invoice XML, e.g. time sheets or other
   * supplementary documents a sender attached to a Factur-X / ZUGFeRD invoice. Requires
   * {@code paniolo-facturx}.
   *
   * <pre>{@code
   * for (PdfAttachment file : paniolo.attachments(pdf)) {
   *   Files.write(target.resolve(file.fileName()), file.content());
   * }
   * }</pre>
   *
   * <p>The invoice XML itself is not part of the list; get it with {@link #extractXml(byte[])} or read
   * it directly with {@link #read(byte[])}. Each attachment carries file name, content, MIME type,
   * {@link io.github.nalukit.paniolo.config.AfRelationship relationship} and description as stated in
   * the PDF.
   *
   * <p>The files are read into memory. A PDF may have up to 1,000 attachments of up to 100 MiB each
   * and 256 MiB together, measured by their decoded content. The filters Flate, LZW, ASCII85,
   * ASCIIHex, and RunLength are supported, which are those usual for attachments.
   *
   * @param pdf the PDF document; must not be {@code null}
   * @return the attachments in document order; empty if there are none
   * @throws IllegalArgumentException if the content is not a readable PDF, or if the attachments
   *                                  are larger or use another filter than stated above
   * @throws IllegalStateException    if {@code paniolo-facturx} is missing
   */
  public List<PdfAttachment> attachments(byte[] pdf) {
    PanioloStopWatch watch = super.logStart("Paniolo.attachments");
    List<PdfAttachment> result = facturX().attachments(checkedPdf(pdf));
    super.logStop(watch);
    return result;
  }

  /**
   * Returns the invoice XML embedded in a Factur-X / ZUGFeRD PDF, unchanged. Requires
   * {@code paniolo-facturx}.
   *
   * <p>Use it to archive or forward the XML part of a hybrid invoice, or to process it with other
   * tools:
   *
   * <pre>{@code
   * byte[] xml = paniolo.extractXml(pdf);   // factur-x.xml, zugferd-invoice.xml or xrechnung.xml
   * Files.write(Path.of("invoice.xml"), xml);
   * }</pre>
   *
   * <p>To get the invoice model, call {@link #read(byte[])} with the PDF directly; to validate,
   * call {@link #validate(byte[])} with the PDF, which also checks the container and PDF/A.
   *
   * @param pdf the Factur-X / ZUGFeRD PDF; must not be {@code null}
   * @return the embedded XML bytes in their original encoding
   * @throws IllegalArgumentException if the PDF contains no supported invoice XML
   * @throws IllegalStateException    if {@code paniolo-facturx} is missing
   */
  public byte[] extractXml(byte[] pdf) {
    PanioloStopWatch watch = super.logStart("Paniolo.extractXml");
    byte[] result = facturX().extract(checkedPdf(pdf))
                             .xml();
    super.logStop(watch);
    return result;
  }

  /**
   * Returns the Order-X XML ({@code order-x.xml}) embedded in an Order-X PDF, unchanged. Requires
   * {@code paniolo-facturx}.
   *
   * @param pdf the Order-X PDF; must not be {@code null}
   * @return the embedded XML bytes in their original encoding
   * @throws IllegalArgumentException if the PDF contains no Order-X document
   * @throws IllegalStateException    if {@code paniolo-facturx} is missing
   */
  public byte[] extractOrderXml(byte[] pdf) {
    PanioloStopWatch watch = super.logStart("Paniolo.extractOrderXml");
    byte[] result = facturX().extractOrder(checkedPdf(pdf));
    super.logStop(watch);
    return result;
  }

  /**
   * Returns the despatch advice XML ({@code cida.xml}) embedded in a PDF, unchanged. Requires
   * {@code paniolo-facturx}.
   *
   * @param pdf the PDF with the despatch advice; must not be {@code null}
   * @return the embedded XML bytes in their original encoding
   * @throws IllegalArgumentException if the PDF contains no despatch advice
   * @throws IllegalStateException    if {@code paniolo-facturx} is missing
   */
  public byte[] extractDespatchAdviceXml(byte[] pdf) {
    PanioloStopWatch watch = super.logStart("Paniolo.extractDespatchAdviceXml");
    byte[] result = facturX().extractDespatchAdvice(checkedPdf(pdf));
    super.logStop(watch);
    return result;
  }

  private ReadResult read(byte[] bytes,
                          String text,
                          ReadMode mode) {
    InvoiceXmlReader reader = invoiceReader(bytes);
    return text == null ?
           reader.fromBytes(bytes,
                            mode) :
           reader.fromXml(text,
                          mode);
  }

  /**
   * Returns the reader of invoice XML, chosen by its root element.
   */
  private InvoiceXmlReader invoiceReader(byte[] xml) {
    if (isZugferd1(xml)) {
      return ZUGFERD_1;
    }
    return readers.get(syntax(xml));
  }

  /**
   * Returns the syntax of UBL or CII invoice XML, chosen by its root element.
   */
  private static InvoiceSyntax syntax(byte[] xml) {
    return detectRoot(xml) == ValidationProfile.Syntax.CII ?
           InvoiceSyntax.CII :
           InvoiceSyntax.UBL;
  }

  /**
   * Writes an order as Order-X XML (UN/CEFACT Cross Industry Order) in the profile of the order.
   *
   * <p>The document kind follows the type code of the order ({@link Order#typeCode()}): purchase
   * order, order change or order response. The profile (BASIC, COMFORT, EXTENDED) follows
   * {@link Order#profile()}; it is written as specification identifier and decides which content is
   * allowed.
   *
   * <pre>{@code
   * String xml = paniolo.toOrderX(order);
   * }</pre>
   *
   * <p>Writing does not validate; use {@link #validateOrder(byte[])}.
   *
   * @param order the order; must not be {@code null}
   * @return the Order-X XML
   * @throws IllegalArgumentException if the order contains content its profile does not allow
   * @see #toOrderXBytes(Order)
   * @see #toOrderXPdf(Order, byte[])
   */
  public String toOrderX(Order order) {
    PanioloStopWatch watch  = super.logStart("Paniolo.toOrderX");
    String           result = ORDER_WRITER.toXml(order);
    super.logStop(watch);
    return result;
  }

  /**
   * Writes an order as UTF-8 encoded Order-X XML; same as {@link #toOrderX(Order)}, but ready to
   * be stored or sent.
   *
   * @param order the order; must not be {@code null}
   * @return the Order-X XML encoded as UTF-8
   * @throws IllegalArgumentException if the order contains content its profile does not allow
   */
  public byte[] toOrderXBytes(Order order) {
    PanioloStopWatch watch  = super.logStart("Paniolo.toOrderXBytes");
    byte[]           result = ORDER_WRITER.toBytes(order);
    super.logStop(watch);
    return result;
  }

  /**
   * Creates a hybrid Order-X PDF: the order is written as Order-X XML and embedded as
   * {@code order-x.xml} into the given PDF/A document, which becomes PDF/A-3 with the Order-X XMP
   * metadata (profile and document type). Requires {@code paniolo-facturx}.
   *
   * <p>Like for Factur-X, you provide the visual PDF/A document showing the order:
   *
   * <pre>{@code
   * byte[] orderPdf = paniolo.toOrderXPdf(order, pdfA);
   * }</pre>
   *
   * @param order the order; must not be {@code null}
   * @param pdf   PDF/A-1, -2 or -3 document with the visual order; must not be {@code null}
   * @return the Order-X PDF/A-3 document
   * @throws IllegalArgumentException if the order does not fit its profile, or the PDF is not PDF/A,
   *                                  encrypted, has active content, or already contains an order
   * @throws IllegalStateException    if {@code paniolo-facturx} is missing
   * @see #toOrderXPdf(Order, byte[], List)
   */
  public byte[] toOrderXPdf(Order order,
                            byte[] pdf) {
    PanioloStopWatch watch = super.logStart("Paniolo.toOrderXPdf");
    byte[] result = toOrderXPdf(order,
                                pdf,
                                List.of());
    super.logStop(watch);
    return result;
  }

  /**
   * Creates a hybrid Order-X PDF like {@link #toOrderXPdf(Order, byte[])} and embeds further files,
   * e.g. technical drawings or specifications belonging to the order.
   *
   * <pre>{@code
   * byte[] orderPdf = paniolo.toOrderXPdf(order,
   *                                       pdfA,
   *                                       List.of(PdfAttachment.of("drawing.pdf", drawing, "application/pdf")));
   * }</pre>
   *
   * <p>The rules for attachments are the same as for
   * {@link #toFacturX(Invoice, byte[], FacturXProfile, List)}: unique file names, no reserved names,
   * existing attachments of the PDF are kept.
   *
   * @param order       the order; must not be {@code null}
   * @param pdf         PDF/A-1, -2 or -3 document with the visual order; must not be {@code null}
   * @param attachments further files; may be empty, must not be {@code null}
   * @return the Order-X PDF/A-3 document
   * @throws IllegalArgumentException if the order does not fit its profile, the PDF is not suitable,
   *                                  an attachment name is used twice or already in the PDF, or the
   *                                  attachments exceed {@link PdfAttachmentLimits}
   * @throws IllegalStateException    if {@code paniolo-facturx} is missing
   */
  public byte[] toOrderXPdf(Order order,
                            byte[] pdf,
                            List<PdfAttachment> attachments) {
    Objects.requireNonNull(order,
                           "order");
    PdfAttachmentLimits.check(attachments);
    PanioloStopWatch watch = super.logStart("Paniolo.toOrderXPdf");
    byte[] result = embedChecked(pdf,
                                 template -> facturX().embedOrder(template,
                                                                  toOrderXBytes(order),
                                                                  order.profile(),
                                                                  order.typeCode(),
                                                                  List.copyOf(attachments)));
    super.logStop(watch);
    return result;
  }

  /**
   * Renders an order, order change, or order response as visual PDF/A-3b document (PDF 1.7) with
   * the default layout (German labels), without embedded XML. Requires {@code paniolo-facturx}.
   *
   * @param order the order; must not be {@code null}
   * @return the PDF/A-3b document
   * @throws IllegalStateException if {@code paniolo-facturx} is missing
   * @see #toPdf(Order, PdfLayout)
   */
  public byte[] toPdf(Order order) {
    return toPdf(order,
                 PdfLayout.defaults());
  }

  /**
   * Renders an order, order change, or order response as visual document, PDF/A-3b (PDF 1.7) by
   * default or as the {@link PdfLayout#withProfile(PdfProfile) profile} of the layout says: the buyer's
   * letterhead for orders and changes, the seller's for responses; requested delivery, lines with
   * the ordered and, in a response, the confirmed quantity and the line status; totals; delivery
   * parties; delivery and payment terms. Requires {@code paniolo-facturx}.
   *
   * @param order  the order; must not be {@code null}
   * @param layout language, logo, fonts, colors, and PDF profile; must not be {@code null}
   * @return the PDF document without embedded XML: PDF/A-3b by default, otherwise as the profile of
   *     the layout says
   * @throws IllegalArgumentException if the logo or a font of the layout cannot be read or embedded, or
   *                                  if the texts are longer than {@link #maxPdfTextLength()} or do
   *                                  not fit into the footer
   * @throws IllegalStateException    if {@code paniolo-facturx} is missing
   */
  public byte[] toPdf(Order order,
                      PdfLayout layout) {
    Objects.requireNonNull(order,
                           "order");
    Objects.requireNonNull(layout,
                           "layout");
    PanioloStopWatch watch = super.logStart("Paniolo.toPdf");
    byte[] result = pdfLayout().render(order,
                                       layout);
    super.logStop(watch);
    return result;
  }

  /**
   * Renders a quotation as visual PDF/A-3b document (PDF 1.7) with the default layout (German
   * labels), without embedded XML. Requires {@code paniolo-facturx}.
   *
   * @param quotation the quotation; must not be {@code null}
   * @return the PDF/A-3b document
   * @throws IllegalStateException if {@code paniolo-facturx} is missing
   * @see #toPdf(Quotation, PdfLayout)
   */
  public byte[] toPdf(Quotation quotation) {
    return toPdf(quotation,
                 PdfLayout.defaults());
  }

  /**
   * Renders a quotation as visual document, PDF/A-3b (PDF 1.7) by default or as the
   * {@link PdfLayout#withProfile(PdfProfile) profile} of the layout says: the letterhead of the
   * seller, the validity, the lines of the standard offer with totals, the optional lines apart
   * from the totals, and delivery and payment terms. It shows no payment instruction and no amount
   * due. A quotation has no XML syntax, so the PDF carries no embedded XML. Requires
   * {@code paniolo-facturx}.
   *
   * @param quotation the quotation; must not be {@code null}
   * @param layout    language, logo, fonts, colors, and PDF profile; must not be {@code null}
   * @return the PDF document: PDF/A-3b by default, otherwise as the profile of the layout says
   * @throws IllegalArgumentException if the logo or a font of the layout cannot be read or embedded, or
   *                                  if the texts are longer than {@link #maxPdfTextLength()} or do
   *                                  not fit into the footer
   * @throws IllegalStateException    if {@code paniolo-facturx} is missing
   */
  public byte[] toPdf(Quotation quotation,
                      PdfLayout layout) {
    Objects.requireNonNull(quotation,
                           "quotation");
    Objects.requireNonNull(layout,
                           "layout");
    PanioloStopWatch watch = super.logStart("Paniolo.toPdf");
    byte[] result = pdfLayout().render(quotation,
                                       layout);
    super.logStop(watch);
    return result;
  }

  /**
   * Creates an Order-X PDF/A-3 whose visual part Paniolo renders itself, with the default layout.
   * Requires {@code paniolo-facturx}.
   *
   * <pre>{@code
   * byte[] pdf = paniolo.toOrderXPdf(order);
   * }</pre>
   *
   * @param order the order; must not be {@code null}
   * @return the Order-X PDF/A-3 document
   * @throws IllegalStateException if {@code paniolo-facturx} is missing
   * @see #toOrderXPdf(Order, PdfLayout, List)
   */
  public byte[] toOrderXPdf(Order order) {
    return toOrderXPdf(order,
                       PdfLayout.defaults(),
                       List.of());
  }

  /**
   * Creates an Order-X PDF/A-3 whose visual part Paniolo renders with
   * {@link #toPdf(Order, PdfLayout)}, and embeds the Order-X XML and further files like
   * {@link #toOrderXPdf(Order, byte[], List)}. Requires {@code paniolo-facturx}.
   *
   * @param order       the order; must not be {@code null}
   * @param layout      language, logo, fonts, and colors; must not be {@code null}
   * @param attachments further files; may be empty, must not be {@code null}
   * @return the Order-X PDF/A-3 document
   * @throws IllegalArgumentException if the order content does not fit its profile, an attachment
   *                                  name is used twice, the attachments exceed
   *                                  {@link PdfAttachmentLimits}, or the layout has a watermark
   * @throws IllegalStateException    if {@code paniolo-facturx} is missing
   */
  public byte[] toOrderXPdf(Order order,
                            PdfLayout layout,
                            List<PdfAttachment> attachments) {
    Objects.requireNonNull(attachments,
                           "attachments");
    requireHybridLayout(layout);
    PdfAttachmentLimits.check(attachments);
    return toOrderXPdf(order,
                       toPdf(order,
                             layout),
                       attachments);
  }

  /**
   * Reads an order from Order-X XML or from a hybrid Order-X PDF; the format is detected from the
   * content.
   *
   * <pre>{@code
   * Order order = paniolo.readOrder(Files.readAllBytes(path));   // order-x.xml or Order-X PDF
   * switch (order.typeCode()) { ... }                             // order, change or response
   * }</pre>
   *
   * <p>For a PDF, the embedded {@code order-x.xml} is extracted and read; this requires
   * {@code paniolo-facturx}.
   *
   * <p>The read is strict: content the order model does not carry is rejected with an exception that
   * names it, so no information is lost silently. Use {@link #readOrder(byte[], boolean)} to drop such
   * content instead.
   *
   * @param xmlOrPdf the Order-X XML or PDF; must not be {@code null}
   * @return the order
   * @throws IllegalArgumentException if the document is not Order-X, the PDF contains no order, or the
   *                                  document has content the model does not carry
   * @throws IllegalStateException    if the document is a PDF and {@code paniolo-facturx} is missing
   */
  public Order readOrder(byte[] xmlOrPdf) {
    Objects.requireNonNull(xmlOrPdf,
                           "xmlOrPdf");
    PanioloStopWatch watch = super.logStart("Paniolo.readOrder");
    Order result = ORDER_READER.fromBytes(isPdf(xmlOrPdf) ?
                                          facturX().extractOrder(checkedPdf(xmlOrPdf)) :
                                          xmlOrPdf);
    super.logStop(watch);
    return result;
  }

  /**
   * Reads an order from Order-X XML or from a hybrid Order-X PDF, optionally ignoring content the
   * order model does not carry.
   *
   * <pre>{@code
   * Order order = paniolo.readOrder(received, true);   // accept orders with unsupported extras
   * }</pre>
   *
   * <p>With {@code ignoreUnsupported = false} this is the same as {@link #readOrder(byte[])}. With
   * {@code true}, unsupported elements are dropped silently; use it only if your process does not
   * depend on them, e.g. when you keep the original document anyway.
   *
   * @param xmlOrPdf          the Order-X XML or PDF; must not be {@code null}
   * @param ignoreUnsupported {@code true} to drop content the model does not carry, {@code false} to
   *                          reject it
   * @return the order
   * @throws IllegalArgumentException if the document is not Order-X, the PDF contains no order, or
   *                                  (with {@code ignoreUnsupported = false}) has unsupported content
   * @throws IllegalStateException    if the document is a PDF and {@code paniolo-facturx} is missing
   */
  public Order readOrder(byte[] xmlOrPdf,
                         boolean ignoreUnsupported) {
    Objects.requireNonNull(xmlOrPdf,
                           "xmlOrPdf");
    PanioloStopWatch watch = super.logStart("Paniolo.readOrder");
    Order result = ignoreUnsupported ?
                   OrderXReader.lenient()
                               .fromBytes(isPdf(xmlOrPdf) ?
                                          facturX().extractOrder(checkedPdf(xmlOrPdf)) :
                                          xmlOrPdf) :
                   readOrder(xmlOrPdf);
    super.logStop(watch);
    return result;
  }

  /**
   * Reads an order from Order-X XML given as string.
   *
   * <p>Strict like {@link #readOrder(byte[])}; PDFs cannot be passed as string, use
   * {@link #readOrder(byte[])} for them.
   *
   * @param xml the Order-X XML; must not be {@code null}
   * @return the order
   * @throws IllegalArgumentException if the XML is not Order-X or has content the model does not carry
   */
  public Order readOrder(String xml) {
    PanioloStopWatch watch = super.logStart("Paniolo.readOrder");
    Order result = ORDER_READER.fromXml(Objects.requireNonNull(xml,
                                                               "xml"));
    super.logStop(watch);
    return result;
  }

  /**
   * Validates Order-X XML or a hybrid Order-X PDF against the official Order-X schema and
   * Schematron of its profile.
   *
   * <pre>{@code
   * ValidationResult result = paniolo.validateOrder(received);
   * }</pre>
   *
   * <p>The profile (BASIC, COMFORT, EXTENDED) is taken from the specification identifier of the
   * document. A PDF is additionally checked for PDF/A conformance if {@code paniolo-pdfa} is on the
   * classpath (otherwise information {@code PDFA-NOT-CHECKED}); the findings of both stages are
   * combined.
   *
   * <p>The rules are the Order-X 1.0 rules of FNFE-MPE and FeRD packaged in
   * {@code paniolo-rules}, or the release configured with {@link Builder#orderXRules(Path)}.
   *
   * @param xmlOrPdf the Order-X XML or PDF; must not be {@code null}
   * @return the findings; never {@code null}
   * @throws IllegalArgumentException if the document is not Order-X or states an unknown Order-X profile
   * @throws IllegalStateException    if the document is a PDF and {@code paniolo-facturx} is missing
   */
  public ValidationResult validateOrder(byte[] xmlOrPdf) {
    Content content = Content.copyOf(Objects.requireNonNull(xmlOrPdf,
                                                            "xmlOrPdf"));
    byte[]           order  = content.bytes();
    PanioloStopWatch watch  = super.logStart("Paniolo.validateOrder");
    ValidationResult result = isPdf(order) ?
                              validateOrderPdf(order) :
                              validateOrderXml(order);
    return measured(watch,
                    content,
                    result);
  }

  /**
   * Validates an Order-X PDF: PDF/A conformance and the embedded XML.
   */
  private ValidationResult validateOrderPdf(byte[] xmlOrPdf) {
    if (isTooLarge(xmlOrPdf)) {
      return pdfNotChecked("Order-X PDF");
    }
    var    pdfa     = pdfa(xmlOrPdf);
    var    messages = new ArrayList<>(pdfa.messages());
    byte[] xml      = facturX().extractOrder(xmlOrPdf);
    var    result   = validateOrderXml(xml);
    messages.addAll(result.messages());
    return ValidationResult.combine("Order-X PDF / " + result.profileName(),
                                    messages)
                           .withDocument(ValidatedDocument.of(xml))
                           .withStatistics(ValidationStatistics.merge(pdfa.statistics(),
                                                                      result.statistics()));
  }

  /**
   * Writes a despatch advice (delivery note, advance shipping notice) as UBL 2.1
   * {@code DespatchAdvice} following Peppol BIS Despatch Advice 3.
   *
   * <p>Paniolo supports two XML syntaxes for despatch advices:
   * <ul>
   *   <li>UBL (this method) &ndash; the Peppol format, with published schema and rules; the right
   *       choice for exchange over Peppol. With {@link DespatchAdvice.Builder#oneLieferschein()} the
   *       advice is written as 1Lieferschein instead, without the Peppol restrictions.</li>
   *   <li>CIDA ({@link #toCiiDespatchAdvice(DespatchAdvice)}) &ndash; the UN/CEFACT format of the
   *       digital delivery note, which can be embedded into a PDF.</li>
   * </ul>
   *
   * <pre>{@code
   * String xml = paniolo.toDespatchAdvice(advice);
   * }</pre>
   *
   * <p>Writing does not validate; use {@link #validateDespatchAdvice(byte[])}.
   *
   * <p>Content UBL has no place for is rejected with an exception naming it, e.g. a VAT identifier
   * or tax number of a party, a contact or electronic address where the party's role has none,
   * shipment details without shipment id, a line without order line id, or (Peppol only) an actual
   * delivery date.
   *
   * @param advice the despatch advice; must not be {@code null}
   * @return the UBL DespatchAdvice XML
   * @throws IllegalArgumentException if the despatch advice has content UBL (or Peppol) cannot express
   * @see #toDespatchAdviceBytes(DespatchAdvice)
   */
  public String toDespatchAdvice(DespatchAdvice advice) {
    PanioloStopWatch watch  = super.logStart("Paniolo.toDespatchAdvice");
    String           result = DESPATCH_WRITER.toXml(advice);
    super.logStop(watch);
    return result;
  }

  /**
   * Writes a despatch advice as UTF-8 encoded UBL 2.1 {@code DespatchAdvice}; same as
   * {@link #toDespatchAdvice(DespatchAdvice)}, but ready to be stored or sent.
   *
   * @param advice the despatch advice; must not be {@code null}
   * @return the UBL DespatchAdvice XML encoded as UTF-8
   * @throws IllegalArgumentException if the despatch advice has content UBL (or Peppol) cannot express
   */
  public byte[] toDespatchAdviceBytes(DespatchAdvice advice) {
    PanioloStopWatch watch  = super.logStart("Paniolo.toDespatchAdviceBytes");
    byte[]           result = DESPATCH_WRITER.toBytes(advice);
    super.logStop(watch);
    return result;
  }

  /**
   * Writes a despatch advice as UN/CEFACT Cross Industry Despatch Advice (CIDA), the XML of the
   * digital delivery note, as the Mustang project writes it.
   *
   * <pre>{@code
   * String cida = paniolo.toCiiDespatchAdvice(advice);
   * }</pre>
   *
   * <p>CIDA covers less than UBL: content CIDA has no element for, such as shipment details, is
   * rejected with an exception naming it, so nothing is lost silently. To get a PDF delivery note with
   * the CIDA XML embedded, use {@link #toDespatchAdvicePdf(DespatchAdvice, byte[])}.
   *
   * @param advice the despatch advice; must not be {@code null}
   * @return the CIDA XML
   * @throws IllegalArgumentException if the despatch advice has content CIDA cannot express
   * @see #toCiiDespatchAdviceBytes(DespatchAdvice)
   */
  public String toCiiDespatchAdvice(DespatchAdvice advice) {
    PanioloStopWatch watch  = super.logStart("Paniolo.toCiiDespatchAdvice");
    String           result = CIDA_WRITER.toXml(advice);
    super.logStop(watch);
    return result;
  }

  /**
   * Writes a despatch advice as UTF-8 encoded CIDA XML; same as
   * {@link #toCiiDespatchAdvice(DespatchAdvice)}, but ready to be stored, sent or embedded.
   *
   * @param advice the despatch advice; must not be {@code null}
   * @return the CIDA XML encoded as UTF-8
   * @throws IllegalArgumentException if the despatch advice has content CIDA cannot express
   */
  public byte[] toCiiDespatchAdviceBytes(DespatchAdvice advice) {
    PanioloStopWatch watch  = super.logStart("Paniolo.toCiiDespatchAdviceBytes");
    byte[]           result = CIDA_WRITER.toBytes(advice);
    super.logStop(watch);
    return result;
  }

  /**
   * Creates a hybrid PDF delivery note: the despatch advice is written as CIDA and embedded as
   * {@code cida.xml} into the given PDF/A document, which becomes PDF/A-3. Requires
   * {@code paniolo-facturx}.
   *
   * <pre>{@code
   * byte[] deliveryNote = paniolo.toDespatchAdvicePdf(advice, pdfA);   // pdfA shows the delivery note
   * }</pre>
   *
   * @param advice the despatch advice; must not be {@code null}
   * @param pdf    PDF/A-1, -2 or -3 document with the visual delivery note; must not be {@code null}
   * @return the PDF/A-3 delivery note
   * @throws IllegalArgumentException if the despatch advice has content CIDA cannot express, or the
   *                                  PDF is not suitable
   * @throws IllegalStateException    if {@code paniolo-facturx} is missing
   * @see #toDespatchAdvicePdf(DespatchAdvice, byte[], List)
   */
  public byte[] toDespatchAdvicePdf(DespatchAdvice advice,
                                    byte[] pdf) {
    PanioloStopWatch watch = super.logStart("Paniolo.toDespatchAdvicePdf");
    byte[] result = toDespatchAdvicePdf(advice,
                                        pdf,
                                        List.of());
    super.logStop(watch);
    return result;
  }

  /**
   * Creates a hybrid PDF delivery note like {@link #toDespatchAdvicePdf(DespatchAdvice, byte[])} and
   * embeds further files, e.g. certificates of conformity or packing lists.
   *
   * <pre>{@code
   * byte[] deliveryNote = paniolo.toDespatchAdvicePdf(advice,
   *                                                   pdfA,
   *                                                   List.of(PdfAttachment.of("certificate.pdf", cert, "application/pdf")));
   * }</pre>
   *
   * <p>The rules for attachments are the same as for
   * {@link #toFacturX(Invoice, byte[], FacturXProfile, List)}.
   *
   * @param advice      the despatch advice; must not be {@code null}
   * @param pdf         PDF/A-1, -2 or -3 document with the visual delivery note; must not be {@code null}
   * @param attachments further files; may be empty, must not be {@code null}
   * @return the PDF/A-3 delivery note
   * @throws IllegalArgumentException if the despatch advice has content CIDA cannot express, the PDF
   *                                  is not suitable, an attachment name is used twice, or the
   *                                  attachments exceed {@link PdfAttachmentLimits}
   * @throws IllegalStateException    if {@code paniolo-facturx} is missing
   */
  public byte[] toDespatchAdvicePdf(DespatchAdvice advice,
                                    byte[] pdf,
                                    List<PdfAttachment> attachments) {
    Objects.requireNonNull(advice,
                           "advice");
    PdfAttachmentLimits.check(attachments);
    PanioloStopWatch watch = super.logStart("Paniolo.toDespatchAdvicePdf");
    byte[] result = embedChecked(pdf,
                                 template -> facturX().embedDespatchAdvice(template,
                                                                           toCiiDespatchAdviceBytes(advice),
                                                                           List.copyOf(attachments)));
    super.logStop(watch);
    return result;
  }

  /**
   * Renders a despatch advice as delivery note with the default layout (German labels), a visual
   * PDF/A-3b document (PDF 1.7) without embedded XML. Requires {@code paniolo-facturx}.
   *
   * @param advice the despatch advice; must not be {@code null}
   * @return the PDF/A-3b document
   * @throws IllegalStateException if {@code paniolo-facturx} is missing
   * @see #toPdf(DespatchAdvice, PdfLayout)
   */
  public byte[] toPdf(DespatchAdvice advice) {
    return toPdf(advice,
                 PdfLayout.defaults());
  }

  /**
   * Renders a despatch advice as delivery note, a visual document, PDF/A-3b (PDF 1.7) by default or
   * as the {@link PdfLayout#withProfile(PdfProfile) profile} of the layout says: the despatching
   * party's letterhead, the delivery customer in the window, despatch and delivery dates, order
   * and shipment numbers, lines with delivered and outstanding quantities, batches and serial
   * numbers, shipment details, and a receipt confirmation to sign. Requires
   * {@code paniolo-facturx}.
   *
   * @param advice the despatch advice; must not be {@code null}
   * @param layout language, logo, fonts, colors, and PDF profile; must not be {@code null}
   * @return the PDF document without embedded XML: PDF/A-3b by default, otherwise as the profile of
   *     the layout says
   * @throws IllegalArgumentException if the logo or a font of the layout cannot be read or embedded, or
   *                                  if the texts are longer than {@link #maxPdfTextLength()} or do
   *                                  not fit into the footer
   * @throws IllegalStateException    if {@code paniolo-facturx} is missing
   */
  public byte[] toPdf(DespatchAdvice advice,
                      PdfLayout layout) {
    Objects.requireNonNull(advice,
                           "advice");
    Objects.requireNonNull(layout,
                           "layout");
    PanioloStopWatch watch = super.logStart("Paniolo.toPdf");
    byte[] result = pdfLayout().render(advice,
                                       layout);
    super.logStop(watch);
    return result;
  }

  /**
   * Creates a PDF/A-3 delivery note with the embedded CIDA XML whose visual part Paniolo renders
   * itself, with the default layout. Requires {@code paniolo-facturx}.
   *
   * @param advice the despatch advice; must not be {@code null}
   * @return the PDF/A-3 delivery note
   * @throws IllegalStateException if {@code paniolo-facturx} is missing
   * @see #toDespatchAdvicePdf(DespatchAdvice, PdfLayout, List)
   */
  public byte[] toDespatchAdvicePdf(DespatchAdvice advice) {
    return toDespatchAdvicePdf(advice,
                               PdfLayout.defaults(),
                               List.of());
  }

  /**
   * Creates a PDF/A-3 delivery note whose visual part Paniolo renders with
   * {@link #toPdf(DespatchAdvice, PdfLayout)}, and embeds the CIDA XML and further files like
   * {@link #toDespatchAdvicePdf(DespatchAdvice, byte[], List)}. Requires
   * {@code paniolo-facturx}.
   *
   * @param advice      the despatch advice; must not be {@code null}
   * @param layout      language, logo, fonts, and colors; must not be {@code null}
   * @param attachments further files; may be empty, must not be {@code null}
   * @return the PDF/A-3 delivery note
   * @throws IllegalArgumentException if the despatch advice has content CIDA cannot carry, an
   *                                  attachment name is used twice, the attachments exceed
   *                                  {@link PdfAttachmentLimits}, or the layout has a watermark
   * @throws IllegalStateException    if {@code paniolo-facturx} is missing
   */
  public byte[] toDespatchAdvicePdf(DespatchAdvice advice,
                                    PdfLayout layout,
                                    List<PdfAttachment> attachments) {
    Objects.requireNonNull(attachments,
                           "attachments");
    requireHybridLayout(layout);
    PdfAttachmentLimits.check(attachments);
    return toDespatchAdvicePdf(advice,
                               toPdf(advice,
                                     layout),
                               attachments);
  }

  /**
   * Reads a despatch advice from UBL {@code DespatchAdvice} XML, CIDA XML or a hybrid PDF delivery
   * note; the format is detected from the content.
   *
   * <pre>{@code
   * DespatchAdvice advice = paniolo.readDespatchAdvice(Files.readAllBytes(path));
   * List<String> orders = advice.orderReferences();
   * }</pre>
   *
   * <ul>
   *   <li>PDF &ndash; the embedded {@code cida.xml} is extracted and read; requires
   *       {@code paniolo-facturx}.</li>
   *   <li>CIDA XML &ndash; recognized from its root element.</li>
   *   <li>Everything else is read as UBL DespatchAdvice.</li>
   * </ul>
   *
   * <p>The read is strict: content the model does not carry is rejected with an exception that names
   * it. Use {@link #readDespatchAdvice(byte[], boolean)} to drop such content instead.
   *
   * @param xmlOrPdf the UBL or CIDA XML, or the PDF delivery note; must not be {@code null}
   * @return the despatch advice
   * @throws IllegalArgumentException if the document is no supported despatch advice or has content
   *                                  the model does not carry
   * @throws IllegalStateException    if the document is a PDF and {@code paniolo-facturx} is missing
   */
  public DespatchAdvice readDespatchAdvice(byte[] xmlOrPdf) {
    PanioloStopWatch watch = super.logStart("Paniolo.readDespatchAdvice");
    DespatchAdvice result = readDespatchAdvice(xmlOrPdf,
                                               false);
    super.logStop(watch);
    return result;
  }

  /**
   * Reads a despatch advice from UBL, CIDA or a PDF delivery note like
   * {@link #readDespatchAdvice(byte[])}, optionally ignoring content the model does not carry.
   *
   * <pre>{@code
   * DespatchAdvice advice = paniolo.readDespatchAdvice(received, true);
   * }</pre>
   *
   * @param xmlOrPdf          the UBL or CIDA XML, or the PDF delivery note; must not be {@code null}
   * @param ignoreUnsupported {@code true} to drop content the model does not carry, {@code false} to
   *                          reject it
   * @return the despatch advice
   * @throws IllegalArgumentException if the document is no supported despatch advice, or (with
   *                                  {@code ignoreUnsupported = false}) has unsupported content
   * @throws IllegalStateException    if the document is a PDF and {@code paniolo-facturx} is missing
   */
  public DespatchAdvice readDespatchAdvice(byte[] xmlOrPdf,
                                           boolean ignoreUnsupported) {
    Objects.requireNonNull(xmlOrPdf,
                           "xmlOrPdf");
    PanioloStopWatch watch = super.logStart("Paniolo.readDespatchAdvice");
    DespatchAdvice   result;
    if (isPdf(xmlOrPdf)) {
      result = (ignoreUnsupported ?
                CiiDespatchAdviceReader.lenient() :
                CIDA_READER).fromBytes(facturX().extractDespatchAdvice(checkedPdf(xmlOrPdf)));
    } else if (isCida(xmlOrPdf)) {
      result = (ignoreUnsupported ?
                CiiDespatchAdviceReader.lenient() :
                CIDA_READER).fromBytes(xmlOrPdf);
    } else {
      result = (ignoreUnsupported ?
                DespatchAdviceReader.lenient() :
                DESPATCH_READER).fromBytes(xmlOrPdf);
    }
    super.logStop(watch);
    return result;
  }

  /**
   * Validates a despatch advice in UBL or CIDA, or a hybrid PDF delivery note.
   *
   * <pre>{@code
   * Paniolo paniolo = Paniolo.builder()
   *                          .despatchAdviceRules(Path.of("/opt/peppol/peppol-despatch-advice.xslt"))
   *                          .build();
   * ValidationResult result = paniolo.validateDespatchAdvice(xml);
   * }</pre>
   *
   * <p><b>UBL DespatchAdvice</b> is validated in two stages:
   * <ol>
   *   <li>The UBL 2.1 schema from the configured KoSIT bundle. If the schema fails, the Schematron stage
   *       is skipped.</li>
   *   <li>The Peppol BIS Despatch Advice 3 Schematron, if configured with
   *       {@link Builder#despatchAdviceRules(Path)}; otherwise the result carries the information
   *       {@code PEPPOL-RULES-NOT-CHECKED}.</li>
   * </ol>
   *
   * <p>A <b>1Lieferschein</b> (customization identifier
   * {@link DespatchAdvice#ONE_LIEFERSCHEIN_CUSTOMIZATION}) has no published rules: only the UBL
   * schema is checked, and the result carries the information {@code 1LIEFERSCHEIN-NOT-CHECKED}.
   *
   * <p><b>CIDA</b> has no published schema or rules. CIDA XML is therefore only read with the model
   * (unreadable content is reported as {@code FATAL} finding {@code CIDA-READ}), and the result always
   * carries the warning {@code CIDA-NOT-CHECKED}. A PDF delivery note is in addition checked for PDF/A
   * conformance if {@code paniolo-pdfa} is on the classpath.
   *
   * @param xml the UBL or CIDA XML, or the PDF delivery note; must not be {@code null}
   * @return the findings; never {@code null}
   * @throws IllegalArgumentException if the document is neither a UBL DespatchAdvice nor CIDA
   * @throws IllegalStateException    if the document is a PDF and {@code paniolo-facturx} is missing
   */
  public ValidationResult validateDespatchAdvice(byte[] xml) {
    Content content = Content.copyOf(Objects.requireNonNull(xml,
                                                            "xml"));
    byte[]           advice = content.bytes();
    PanioloStopWatch watch  = super.logStart("Paniolo.validateDespatchAdvice");
    ValidationResult result = isPdf(advice) || isCida(advice) ?
                              validateCida(advice) :
                              validateUblDespatchAdvice(advice);
    return measured(watch,
                    content,
                    result);
  }

  /**
   * Validates a UBL DespatchAdvice: UBL schema and, if configured, the Peppol Schematron.
   */
  private ValidationResult validateUblDespatchAdvice(byte[] xml) {
    if (!DespatchAdviceWriter.NAMESPACE.equals(rootNamespace(xml))) {
      throw new IllegalArgumentException("Not a UBL DespatchAdvice or CIDA despatch advice");
    }
    InvoiceValidator schema = compiled(new DespatchKey(false),
                                       () -> newValidator(new ValidationProfile("UBL 2.1 DespatchAdvice",
                                                                                        rules.get(),
                                                                                        rules.get()
                                                                                             .resolve("resources/ubl/2.1/xsd/maindoc/UBL-DespatchAdvice-2.1.xsd"),
                                                                                        List.of(),
                                                                                        Map.of())));
    InvoiceValidator peppol = despatchAdviceRules == null ?
                              null :
                              compiled(new DespatchKey(true),
                                       () -> newValidator(new ValidationProfile("Peppol BIS Despatch Advice 3",
                                                                                        despatchAdviceRules.getParent(),
                                                                                        null,
                                                                                        List.of(despatchAdviceRules),
                                                                                        Map.of())));
    var result   = schema.validate(stream(xml));
    var messages = new ArrayList<>(result.messages());
    if (!result.isValid()) {
      return ValidationResult.combine(result.profileName(),
                                      messages)
                             .withStatistics(result.statistics());
    }
    String customization = customizationId(reader(xml).get());
    if (customization != null && DespatchAdvice.ONE_LIEFERSCHEIN_CUSTOMIZATION.equals(customization.strip())) {
      messages.add(new ValidationMessage("1LIEFERSCHEIN-NOT-CHECKED",
                                         Severity.INFO,
                                         "Only the UBL schema was checked; 1Lieferschein has no published rules",
                                         "",
                                         ValidationMessage.Stage.SCHEMATRON));
      return ValidationResult.combine(result.profileName(),
                                      messages)
                             .withStatistics(result.statistics());
    }
    if (peppol == null) {
      messages.add(new ValidationMessage("PEPPOL-RULES-NOT-CHECKED",
                                         Severity.INFO,
                                         "Only the UBL schema was checked; configure the Peppol BIS Despatch Advice rules with Paniolo.builder().despatchAdviceRules(path)",
                                         "",
                                         ValidationMessage.Stage.SCHEMATRON));
      return ValidationResult.combine(result.profileName(),
                                      messages)
                             .withStatistics(result.statistics());
    }
    var rules = peppol.validate(stream(xml));
    messages.addAll(rules.messages());
    return ValidationResult.combine("Peppol BIS Despatch Advice 3",
                                    messages)
                           .withStatistics(ValidationStatistics.merge(result.statistics(),
                                                                      rules.statistics()));
  }

  private ValidationResult validateCida(byte[] xmlOrPdf) {
    var     messages = new ArrayList<ValidationMessage>();
    boolean pdf      = isPdf(xmlOrPdf);
    ValidationStatistics statistics = null;
    ValidatedDocument    checked    = null;
    if (pdf && isTooLarge(xmlOrPdf)) {
      return pdfNotChecked("CIDA despatch advice");
    }
    if (pdf) {
      var pdfa = pdfa(xmlOrPdf);
      messages.addAll(pdfa.messages());
      statistics = pdfa.statistics();
    }
    try {
      byte[] xml = pdf ?
                   facturX().extractDespatchAdvice(xmlOrPdf) :
                   xmlOrPdf;
      checked = ValidatedDocument.of(xml);
      CiiDespatchAdviceReader.lenient()
                             .fromBytes(xml);
      messages.add(new ValidationMessage("CIDA-NOT-CHECKED",
                                         Severity.WARNING,
                                         "CIDA has no published schema or rules; the despatch advice was only read with the Paniolo model",
                                         "",
                                         ValidationMessage.Stage.XSD));
    } catch (IllegalArgumentException e) {
      messages.add(new ValidationMessage("CIDA-READ",
                                         Severity.FATAL,
                                         e.getMessage(),
                                         "",
                                         ValidationMessage.Stage.XML));
    }
    return ValidationResult.combine("CIDA despatch advice",
                                    messages)
                           .withDocument(checked)
                           .withStatistics(statistics);
  }

  private ValidationResult validateOrderXml(byte[] xml) {
    if (!OrderXWriter.RSM.equals(rootNamespace(xml))) {
      throw new IllegalArgumentException("Not an Order-X document");
    }
    String guideline = guideline(reader(xml).get());
    var    profile   = OrderXProfile.ofSpecificationId(guideline);
    if (profile == null) {
      throw new IllegalArgumentException("Unknown Order-X profile: " + guideline);
    }
    return compiled(new OrderXKey(profile),
                    () -> newValidator(ValidationProfile.orderX(orderXRules.get(),
                                                                        profile.name()))).validate(stream(xml));
  }

  /**
   * Migrates a ZUGFeRD 1.0 document, which is no longer valid, to ZUGFeRD 2 / Factur-X in the
   * corresponding profile.
   *
   * <table>
   *   <caption>Profile mapping</caption>
   *   <tr><th>ZUGFeRD 1.0</th><th>Factur-X / ZUGFeRD 2</th></tr>
   *   <tr><td>BASIC</td><td>{@link FacturXProfile#BASIC}</td></tr>
   *   <tr><td>COMFORT</td><td>{@link FacturXProfile#EN16931}</td></tr>
   *   <tr><td>EXTENDED</td><td>{@link FacturXProfile#EXTENDED}</td></tr>
   * </table>
   *
   * <p>The result has the same format as the input:
   * <ul>
   *   <li>XML in, CII XML out.</li>
   *   <li>PDF in, Factur-X PDF/A-3 out: the embedded {@code ZUGFeRD-invoice.xml} is replaced by
   *       {@code factur-x.xml}, the XMP metadata is rewritten and all other attachments are kept.
   *       Requires {@code paniolo-facturx}.</li>
   * </ul>
   *
   * <pre>{@code
   * byte[] migrated = paniolo.migrateZugferd1(oldPdf);
   * ValidationResult result = paniolo.validate(migrated);   // against the Factur-X rules of the profile
   * }</pre>
   *
   * <p>If a document has content its corresponding profile does not allow (e.g. a BASIC document with
   * contacts), migrate it into a higher profile with {@link #migrateZugferd1(byte[], FacturXProfile)}.
   *
   * <p>The document is read in {@link ReadMode#STRICT}. Payment terms with several different due dates are
   * kept only by {@link FacturXProfile#EXTENDED}; for another profile the document is rejected. The period
   * of a cash discount in another unit than days or weeks, e.g. a month, is rejected for every profile.
   *
   * @param document the ZUGFeRD 1.0 XML or PDF; must not be {@code null}
   * @return the migrated CII XML or Factur-X PDF
   * @throws IllegalArgumentException if the document is not ZUGFeRD 1.0, has content the model or
   *                                  the target profile cannot carry, or is a PDF with active content
   * @throws IllegalStateException    if the document is a PDF and {@code paniolo-facturx} is missing
   */
  public byte[] migrateZugferd1(byte[] document) {
    PanioloStopWatch watch = super.logStart("Paniolo.migrateZugferd1");
    byte[] result = migrateZugferd1(document,
                                    null);
    super.logStop(watch);
    return result;
  }

  /**
   * Migrates a ZUGFeRD 1.0 document like {@link #migrateZugferd1(byte[])}, but into an explicitly
   * chosen profile, e.g. a BASIC document with contacts into {@link FacturXProfile#EN16931}.
   *
   * <pre>{@code
   * byte[] migrated = paniolo.migrateZugferd1(oldPdf, FacturXProfile.EN16931);
   * }</pre>
   *
   * @param document the ZUGFeRD 1.0 XML or PDF; must not be {@code null}
   * @param target   {@link FacturXProfile#BASIC}, {@link FacturXProfile#EN16931} or
   *                 {@link FacturXProfile#EXTENDED}; {@code null} for the corresponding profile
   * @return the migrated CII XML or Factur-X PDF
   * @throws IllegalArgumentException if the target is another profile, the document is not
   *                                  ZUGFeRD 1.0, or it has content the target profile cannot carry
   * @throws IllegalStateException    if the document is a PDF and {@code paniolo-facturx} is missing
   */
  public byte[] migrateZugferd1(byte[] document,
                                FacturXProfile target) {
    Objects.requireNonNull(document,
                           "document");
    if (target != null && !List.of(FacturXProfile.BASIC,
                                   FacturXProfile.EN16931,
                                   FacturXProfile.EXTENDED)
                               .contains(target)) {
      throw new IllegalArgumentException("ZUGFeRD 1.0 migrates to BASIC, EN 16931 or EXTENDED, not " + target);
    }
    PanioloStopWatch watch = super.logStart("Paniolo.migrateZugferd1");
    boolean          pdf   = isPdf(document);
    byte[] xml = pdf ?
                 facturX().extract(checkedPdf(document))
                          .xml() :
                 document;
    if (!isZugferd1(xml)) {
      throw new IllegalArgumentException("The document is not ZUGFeRD 1.0");
    }
    var reader = target == null ?
                 ZUGFERD_1 :
                 ZugferdV1InvoiceReader.withSpecificationId(target.getSpecificationId());
    var invoice = reader.fromBytes(xml);
    var profile = FacturXProfile.ofSpecificationId(invoice.processControl()
                                                          .specificationId());
    byte[] migrated = toBytes(invoice,
                              InvoiceSyntax.CII);
    byte[] result = pdf ?
                    embedChecked(document,
                                 template -> facturX().replaceInvoice(template,
                                                                      migrated,
                                                                      profile)) :
                    migrated;
    super.logStop(watch);
    return result;
  }

  private InvoiceXmlWriter writer(InvoiceSyntax syntax) {
    return writers.get(Objects.requireNonNull(syntax,
                                              "syntax"));
  }

  /**
   * The validator of a scenario of the configured XRechnung rules, compiled once per document type
   * and scenario.
   */
  private InvoiceValidator scenarioValidator(ValidationProfile.Syntax type,
                                             XrechnungScenario scenario) {
    if (scenario == XrechnungScenario.STANDARD) {
      return validator(type);
    }
    return compiled(new ScenarioKey(type,
                                    scenario),
                    () -> newValidator(ValidationProfile.xrechnung(rules.get(),
                                                                   type,
                                                                   scenario)));
  }

  /**
   * The specification identifiers the configured XRechnung rules accept, determined once.
   */
  private List<XrechnungSpecification> xrechnungSpecifications() {
    var specifications = xrechnungSpecifications;
    if (specifications == null) {
      synchronized (this) {
        specifications = xrechnungSpecifications;
        if (specifications == null) {
          specifications          = List.copyOf(xrechnungSpecificationsSource.get());
          xrechnungSpecifications = specifications;
        }
      }
    }
    return specifications;
  }

  /**
   * The older packaged XRechnung versions with their identifiers, in the order of
   * {@link XrechnungRules#LEGACY_VERSIONS}.
   */
  private static Map<String, List<XrechnungSpecification>> olderXrechnungSpecifications() {
    var older = new LinkedHashMap<String, List<XrechnungSpecification>>();
    for (var version : XrechnungRules.LEGACY_VERSIONS) {
      older.put(version,
                XrechnungIdentifiers.PACKAGED.getOrDefault(version,
                                                           List.of()));
    }
    return older;
  }

  /**
   * Adds the error {@code XR-SPECIFICATION-UNSUPPORTED} to the result of a document that states
   * XRechnung with an identifier the configured rules and the older packaged releases do not accept
   * for its document type.
   */
  private ValidationResult unsupportedXrechnung(ValidationProfile.Syntax type,
                                                String specificationId,
                                                ValidationResult result) {
    var messages = new ArrayList<>(result.messages());
    messages.add(new ValidationMessage(XrechnungIdentifiers.UNSUPPORTED,
                                       Severity.ERROR,
                                       XrechnungIdentifiers.explain(specificationId,
                                                                    type,
                                                                    xrechnungSpecifications(),
                                                                    olderXrechnungSpecifications()),
                                       XrechnungIdentifiers.location(type),
                                       ValidationMessage.Stage.SCHEMATRON));
    return result.withMessages(messages);
  }

  /**
   * The validator of ZUGFeRD 1.0, compiled once.
   */
  private InvoiceValidator zugferd1Validator() {
    return compiled(new Zugferd1Key(),
                    () -> newValidator(ValidationProfile.zugferd1(FacturXRules.zugferd1())));
  }

  /**
   * Logs the end of a validation and adds the duration it took to the result.
   */
  /**
   * Adds the findings of the calculation check if it is enabled; see
   * {@link Builder#calculationCheck(boolean)}. A PDF whose invoice XML cannot be extracted already
   * carries the container findings and is not recalculated.
   */
  private ValidationResult calculated(byte[] document,
                                      ValidationResult result) {
    byte[] xml = document;
    if (isPdf(document)) {
      if (isTooLarge(document)) {
        return result;
      }
      try {
        xml = facturX().extractForValidation(document)
                       .xml();
      } catch (IllegalArgumentException | IllegalStateException | UnsupportedOperationException | UncheckedIOException e) {
        return result;
      }
    }
    // The notice for prices including VAT runs without the calculation check, but only reads
    // documents that contain a price element with a tax group.
    boolean notice = !calculationCheck && mayStatePriceInclVat(xml);
    if (!calculationCheck && !notice) {
      return result;
    }
    var messages = new ArrayList<>(result.messages());
    try {
      // Only the read result is needed; importXml would also keep a copy of the XML.
      var read = invoiceReader(xml).fromBytes(xml,
                                              ReadMode.LENIENT);
      if (calculationCheck) {
        messages.addAll(CalculationCheck.check(read,
                                               result.messages()));
      }
      messages.addAll(CalculationCheck.priceInclVatNotice(read));
    } catch (IllegalArgumentException | UncheckedIOException e) {
      if (calculationCheck) {
        messages.add(CalculationCheck.notChecked(e.getMessage()));
      }
    }
    return result.withMessages(messages);
  }

  /**
   * Cheap test before the notice for prices including VAT reads a document: Factur-X 1.10.0 states
   * them in a tax group of the price or of a price allowance or charge.
   */
  private static boolean mayStatePriceInclVat(byte[] xml) {
    String text = new String(xml,
                             StandardCharsets.UTF_8);
    return text.contains("ram:GrandTotalAmount") && (text.contains("<ram:IncludedTradeTax>") || text.contains("<ram:CategoryTradeTax>"));
  }

  /**
   * The measured result of a file, with its identification.
   *
   * @param result the result; for a PDF, its document is the XML in the PDF that was validated
   */
  private ValidationResult measured(PanioloStopWatch watch,
                                    Content content,
                                    ValidationResult result) {
    if (!content.complete()) {
      return measured(watch,
                      result.withDocument(null));
    }
    var document = ValidatedDocument.of(content.bytes());
    return measured(watch,
                    result.withDocument(isPdf(content.bytes()) ?
                                        document.withXml(result.document()) :
                                        document));
  }

  private ValidationResult measured(PanioloStopWatch watch,
                                    ValidationResult result) {
    super.logStop(watch);
    return result.withDuration(Duration.ofNanos(watch.getTotalTimeNanos()));
  }

  /**
   * Validates an invoice by the XRechnung version and scenario its specification identifier
   * states. The identifier is compared exactly with those the configured XRechnung rules accept
   * (their {@code scenarios.xml}), then with those of the older packaged releases: the matching
   * scenario of the configured rules, or of the packaged release of an older version with the
   * information {@code XR-OLDER-VERSION}. An identifier that states XRechnung but matches no
   * version and scenario for the document type is checked against the configured XRechnung rules
   * and made invalid with the error {@code XR-SPECIFICATION-UNSUPPORTED}. A document that does not
   * state XRechnung is checked against the configured XRechnung rules with the original severities of
   * the EN 16931 rules, not with the overrides of the XRechnung scenario. A document of
   * EN 16931:2026 (e.g. XRechnung 4.0) is not checked and reported with the error
   * {@code EN16931-2026-NOT-SUPPORTED}: the rules of EN 16931:2017 would report findings that do
   * not apply to it and miss those that do.
   */
  private ValidationResult validateXrechnung(ValidationProfile.Syntax type,
                                             String specificationId,
                                             Function<InvoiceValidator, ValidationResult> validation) {
    if (SpecificationGenerations.isEn16931Of2026(specificationId)) {
      return new ValidationResult("EN 16931:2026 (not checked)",
                                  List.of(new ValidationMessage("EN16931-2026-NOT-SUPPORTED",
                                                                Severity.ERROR,
                                                                "The document states " + specificationId + "; " + SpecificationGenerations.NOT_SUPPORTED + ", so it was not checked",
                                                                "",
                                                                ValidationMessage.Stage.SCHEMATRON)));
    }
    if (!statesXrechnung(specificationId)) {
      return validation.apply(validatorOriginalSeverities(type));
    }
    var selected = selectXrechnung(type,
                                   specificationId);
    if (selected == null) {
      return unsupportedXrechnung(type,
                                  specificationId,
                                  validation.apply(validator(type)));
    }
    return selected.version() == null ?
           validation.apply(scenarioValidator(type,
                                              selected.scenario())) :
           validateOlderXrechnung(type,
                                  selected.version(),
                                  selected.scenario(),
                                  validation);
  }

  /**
   * Selects the XRechnung rules of an identifier for a document type: a scenario of the configured
   * rules (version null) or of an older packaged release; null if none accepts it.
   */
  private XrechnungSelection selectXrechnung(ValidationProfile.Syntax type,
                                             String specificationId) {
    for (var specification : xrechnungSpecifications()) {
      if (specification.accepts(specificationId,
                                type)) {
        return new XrechnungSelection(null,
                                      specification.scenario());
      }
    }
    for (var older : olderXrechnungSpecifications().entrySet()) {
      for (var specification : older.getValue()) {
        if (specification.accepts(specificationId,
                                  type)) {
          return new XrechnungSelection(older.getKey(),
                                        specification.scenario());
        }
      }
    }
    return null;
  }

  private ValidationResult validateOlderXrechnung(ValidationProfile.Syntax type,
                                                  String version,
                                                  XrechnungScenario scenario,
                                                  Function<InvoiceValidator, ValidationResult> validation) {
    var result = validation.apply(compiled(new OlderXrechnungKey(type,
                                                                 version,
                                                                 scenario),
                                           () -> newValidator(olderXrechnung(type,
                                                                                     version,
                                                                                     scenario))));
    var messages = new ArrayList<>(result.messages());
    messages.add(new ValidationMessage("XR-OLDER-VERSION",
                                       Severity.INFO,
                                       "The document states XRechnung " +
                                       version +
                                       " and was checked against the rules of XRechnung " +
                                       XrechnungRules.legacyVersion(version) +
                                       "; the current version packaged with Paniolo is XRechnung " +
                                       XrechnungRules.VERSION,
                                       "",
                                       ValidationMessage.Stage.SCHEMATRON));
    return result.withMessages(messages);
  }

  /**
   * Compiles each validator once; compilation takes noticeable time, validation is cheap.
   */
  private InvoiceValidator validator(ValidationProfile.Syntax type) {
    return validator(type,
                     ValidatorMode.XRECHNUNG);
  }

  /**
   * The validator for a document that does not state XRechnung: the rules of the XRechnung CIUS
   * report their findings, but the rules of EN 16931 keep their original severities instead of the
   * overrides of the XRechnung scenario.
   */
  private InvoiceValidator validatorOriginalSeverities(ValidationProfile.Syntax type) {
    return validator(type,
                     ValidatorMode.EN16931_WITH_XRECHNUNG_RULES);
  }

  private InvoiceValidator validator(ValidationProfile.Syntax type,
                                     boolean xrechnung) {
    return validator(type,
                     xrechnung ?
                     ValidatorMode.XRECHNUNG :
                     ValidatorMode.EN16931);
  }

  private InvoiceValidator validator(ValidationProfile.Syntax type,
                                     ValidatorMode mode) {
    Objects.requireNonNull(type,
                           "type");
    return compiled(new ValidatorKey(type,
                                     mode),
                    () -> newValidator(switch (mode) {
                      case XRECHNUNG -> ValidationProfile.xrechnung(rules.get(),
                                                                    type);
                      case EN16931_WITH_XRECHNUNG_RULES -> ValidationProfile.xrechnung(rules.get(),
                                                                                       type)
                                                                             .withoutSeverityOverrides();
                      case EN16931 -> ValidationProfile.en16931(rules.get(),
                                                                type);
                    }));
  }

  /**
   * Validates an invoice with the rules of its Factur-X profile; a null profile is unknown and,
   * like XRECHNUNG, checked by {@link #validateXrechnung}.
   */
  private ValidationResult validateFacturX(FacturXProfile profile,
                                           ValidationProfile.Syntax type,
                                           String specificationId,
                                           Supplier<Reader> content,
                                           Function<InvoiceValidator, ValidationResult> validation) {
    if (profile == FacturXProfile.XRECHNUNG) {
      return validateXrechnung(type,
                               specificationId,
                               validation);
    }
    if (profile == null) {
      var result = validateXrechnung(type,
                                     specificationId,
                                     validation);
      return statesXrechnung(specificationId) ?
             result :
             xrechnungRulesInformative(specificationId,
                                       result);
    }
    if (profile == FacturXProfile.EXTENDED_CTC_FR && type == ValidationProfile.Syntax.CII) {
      return validateExtendedCtcFr(isFrenchDomestic(content.get()),
                                   validation);
    }
    // The Factur-X schemas describe CII only; UBL falls back to EN 16931.
    if (type == ValidationProfile.Syntax.CII) {
      String level = profile.getRulesLevel();
      var    result = validation.apply(compiled(new FacturXKey(level,
                                                               facturXVersion),
                                                () -> newValidator(ValidationProfile.facturX(facturXRules.get(),
                                                                                             level))));
      return en16931Check && (profile == FacturXProfile.BASIC || profile == FacturXProfile.EN16931) ?
             en16931Checked(result,
                            validation) :
             result;
    }
    String rules = "the Factur-X rules describe CII only";
    if (!profile.hasLines()) {
      // EN 16931 does not apply to documents without lines.
      return new ValidationResult("Factur-X " + profile.getRulesLevel() + " (not checked)",
                                  List.of(new ValidationMessage("FX-RULES-REQUIRED",
                                                                Severity.WARNING,
                                                                "Profile " + profile.getConformanceLevel() + " is not an EN 16931 invoice and was not checked; " + rules,
                                                                "",
                                                                ValidationMessage.Stage.SCHEMATRON)));
    }
    var result = validation.apply(validator(type,
                                            false));
    if (profile != FacturXProfile.EXTENDED && profile != FacturXProfile.EXTENDED_CTC_FR) {
      return result;
    }
    var messages = new ArrayList<>(result.messages());
    messages.add(new ValidationMessage("FX-EXTENDED-NOT-CHECKED",
                                       Severity.INFO,
                                       "Profile " + profile.getConformanceLevel() + " was checked against CII D16B and EN 16931 only, which reject some EXTENDED content such as logistics service charges; " + rules,
                                       "",
                                       ValidationMessage.Stage.SCHEMATRON));
    return result.withMessages(messages);
  }

  /**
   * Adds the findings of the EN 16931 rules to the result of a Factur-X profile that is a subset of
   * EN 16931; see {@link Builder#en16931Check(boolean)}. The findings of the profile stay as they
   * are. A rule both rule sets contain is reported once, unless EN 16931 rates it more severely
   * (ERROR and FATAL count the same). A document that does not match the schema of the profile is
   * not checked further.
   */
  private ValidationResult en16931Checked(ValidationResult profile,
                                          Function<InvoiceValidator, ValidationResult> validation) {
    if (profile.messages()
               .stream()
               .anyMatch(message -> (message.stage() != ValidationMessage.Stage.SCHEMATRON || InvoiceValidator.FINDINGS.equals(message.ruleId())) && invalidates(message.severity()))) {
      return profile;
    }
    var reported = new HashMap<String, Severity>();
    for (var message : profile.messages()) {
      if (message.ruleId() != null) {
        reported.merge(message.ruleId(),
                       message.severity(),
                       (first, second) -> first.compareTo(second) >= 0 ?
                                          first :
                                          second);
      }
    }
    var en16931  = validation.apply(validator(ValidationProfile.Syntax.CII,
                                              ValidatorMode.EN16931));
    var messages = new ArrayList<>(profile.messages());
    for (var message : en16931.messages()) {
      var known = message.ruleId() == null ?
                  null :
                  reported.get(message.ruleId());
      if (known == null || !invalidates(known) && known.compareTo(message.severity()) < 0) {
        messages.add(message);
      }
    }
    return ValidationResult.combine(profile.profileName() + EN16931_CHECK_NAME,
                                    messages)
                           .withStatistics(ValidationStatistics.merge(profile.statistics(),
                                                                      en16931.statistics()));
  }

  private static boolean invalidates(Severity severity) {
    return severity == Severity.ERROR || severity == Severity.FATAL;
  }

  /**
   * Validates CII of the French profile EXTENDED-CTC-FR: the Factur-X EXTENDED schema, then the
   * EXTENDED-CTC-FR Schematron of FNFE-MPE and, for invoices between French parties, the rules BR-FR
   * (flux 2).
   */
  private ValidationResult validateExtendedCtcFr(boolean frenchDomestic,
                                                 Function<InvoiceValidator, ValidationResult> validation) {
    var schema = validation.apply(compiled(new FacturXSchemaKey("EXTENDED",
                                                                facturXVersion),
                                           () -> newValidator(ValidationProfile.facturXSchema(facturXRules.get(),
                                                                                                      "EXTENDED"))));
    if (!schema.isValid()) {
      return ValidationResult.combine("EXTENDED-CTC-FR",
                                      schema.messages())
                             .withStatistics(schema.statistics());
    }
    var rules = validation.apply(compiled(new ExtendedCtcFrKey(frenchDomestic),
                                          () -> newValidator(ValidationProfile.extendedCtcFr(franceRules.get(),
                                                                                                     frenchDomestic))));
    var messages = new ArrayList<>(schema.messages());
    messages.addAll(rules.messages());
    if (!frenchDomestic) {
      messages.add(new ValidationMessage("BR-FR-NOT-APPLICABLE",
                                         Severity.INFO,
                                         "The French rules BR-FR (flux 2) apply to invoices between a French seller and a French buyer and were not checked",
                                         "",
                                         ValidationMessage.Stage.SCHEMATRON));
    }
    return ValidationResult.combine(rules.profileName(),
                                    messages)
                           .withStatistics(ValidationStatistics.merge(schema.statistics(),
                                                                      rules.statistics()));
  }

  /**
   * Returns the validator of the key, compiling it on first use. Compilation takes noticeable time
   * and is locked per key, so threads using other, already compiled validators are not blocked.
   * A failed compilation is not cached and is retried on the next call.
   *
   * <p>Validators of packaged rules are taken from the cache all instances share, bounded in size
   * and in concurrent compilations. Validators of rules configured for this instance are held by
   * this instance, softly: under heap pressure the JVM may reclaim them, and they are compiled
   * again on the next use, instead of the heap running out when many different profiles were used.
   */
  private InvoiceValidator compiled(Object key,
                                    Supplier<InvoiceValidator> compiler) {
    if (packagedSources.contains(source(key))) {
      return SHARED_VALIDATORS.get(new SharedValidatorKey(key,
                                                          ruleStatistics),
                                   compiler);
    }
    return validators.computeIfAbsent(key,
                                      k -> new SoftLazy<>())
                     .get(compiler);
  }

  /**
   * The rules a validator key is compiled from; an unknown key counts as configured rules, which
   * are never shared.
   */
  private static RuleSource source(Object key) {
    return switch (key) {
      case ValidatorKey ignored -> RuleSource.XRECHNUNG;
      case ScenarioKey ignored -> RuleSource.XRECHNUNG;
      case DespatchKey despatch -> despatch.peppol() ?
                                   RuleSource.CONFIGURED :
                                   RuleSource.XRECHNUNG;
      case OlderXrechnungKey ignored -> RuleSource.PACKAGED;
      case Zugferd1Key ignored -> RuleSource.PACKAGED;
      case FacturXKey ignored -> RuleSource.FACTURX;
      case FacturXSchemaKey ignored -> RuleSource.FACTURX;
      case ExtendedCtcFrKey ignored -> RuleSource.FRANCE;
      case OrderXKey ignored -> RuleSource.ORDERX;
      default -> RuleSource.CONFIGURED;
    };
  }

  /**
   * The cache of the validators of the packaged rules that all instances share; for tests.
   */
  static SharedCache<SharedValidatorKey, InvoiceValidator> sharedValidators() {
    return SHARED_VALIDATORS;
  }

  /**
   * The number of compiled validators of the packaged rules that all instances of this class loader
   * hold together; see the class documentation and {@link #VALIDATOR_CACHE_CAPACITY}.
   *
   * @return the capacity of the shared validator cache
   */
  public static int validatorCacheCapacity() {
    return SHARED_VALIDATORS.capacity();
  }

  /**
   * The number of different validators of the packaged rules that are compiled at the same time;
   * see the class documentation and {@link #VALIDATOR_COMPILATION_LIMIT}.
   *
   * @return the compilation limit of the shared validator cache
   */
  public static int validatorCompilationLimit() {
    return SHARED_VALIDATORS.compilationLimit();
  }

  /**
   * The largest XML of a received document in bytes; see the section on document sizes in the class
   * documentation and {@link #MAX_XML_BYTES}.
   *
   * @return the limit in bytes, inclusive
   * @throws IllegalArgumentException if the system property is not a positive integer
   */
  public static int maxXmlBytes() {
    return XmlDocuments.maxBytes();
  }

  /**
   * The largest PDF that is read, in bytes; see the section on document sizes in the class
   * documentation and {@link #MAX_PDF_BYTES}.
   *
   * @return the limit in bytes, inclusive
   * @throws IllegalArgumentException if the system property is not a positive integer
   */
  public static int maxPdfBytes() {
    return XmlDocuments.positiveProperty(MAX_PDF_BYTES,
                                         DEFAULT_MAX_PDF_BYTES);
  }

  /**
   * The most characters that all texts of a document may have together to be rendered as PDF; see the
   * section on document sizes in the class documentation and {@link #MAX_PDF_TEXT_LENGTH}.
   *
   * @return the limit in characters ({@link String#length()}), inclusive
   * @throws IllegalArgumentException if the system property is not a positive integer
   */
  public static int maxPdfTextLength() {
    return XmlDocuments.positiveProperty(MAX_PDF_TEXT_LENGTH,
                                         DEFAULT_MAX_PDF_TEXT_LENGTH);
  }

  /**
   * One validator per 64 MiB of maximum heap, at least 4 and at most 32.
   */
  static int defaultValidatorCacheCapacity(long maxMemory) {
    if (maxMemory == Long.MAX_VALUE) {
      return 32;
    }
    return (int) Math.clamp(maxMemory / (64L * 1024 * 1024),
                            4,
                            32);
  }

  /**
   * Compiles a validator of this instance, with rule statistics if configured.
   */
  private InvoiceValidator newValidator(ValidationProfile profile) {
    return new InvoiceValidator(profile,
                                ruleStatistics);
  }

  /**
   * Checks the PDF/A conformance with paniolo-pdfa, with its statistics if configured; without the
   * module, an information says that PDF/A was not checked.
   */
  private ValidationResult pdfa(byte[] pdf) {
    return PdfaHolder.SUPPORT.map(support -> support.check(pdf,
                                                           ruleStatistics,
                                                           pdfaScriptCache))
                             .orElseGet(() -> new ValidationResult("PDF/A",
                                                                   List.of(new ValidationMessage("PDFA-NOT-CHECKED",
                                                                                                 Severity.INFO,
                                                                                                 "PDF/A conformance was not checked; add the dependency io.github.nalukit:paniolo-pdfa",
                                                                                                 "",
                                                                                                 ValidationMessage.Stage.PDF_A))));
  }

  /**
   * Embeds into a PDF like {@link #embedTemplate(byte[], UnaryOperator)}; with
   * {@link Builder#strictPdfTemplates(boolean)}, the result must be PDF/A as well.
   */
  private byte[] embedChecked(byte[] pdf,
                              UnaryOperator<byte[]> embedding) {
    byte[] result = embedTemplate(pdf,
                                  embedding);
    if (strictPdfTemplates) {
      requirePdfa("The PDF with the embedded XML",
                  pdfa(result).messages());
    }
    return result;
  }

  /**
   * Embeds into a PDF of the caller; with {@link Builder#strictPdfTemplates(boolean)}, the PDF must
   * conform to the part of PDF/A that it declares.
   */
  private byte[] embedTemplate(byte[] pdf,
                               UnaryOperator<byte[]> embedding) {
    byte[] template = checkedPdf(pdf);
    if (!strictPdfTemplates) {
      return embedding.apply(template);
    }
    if (PdfaHolder.SUPPORT.isEmpty()) {
      throw new IllegalStateException("Strict PDF templates require the dependency io.github.nalukit:paniolo-pdfa");
    }
    // The embedding refuses what can be told without the PDF/A check, which is slower.
    byte[] result = embedding.apply(template);
    requirePdfa("The PDF",
                pdfa(template).messages()
                              .stream()
                              // Part 1 or 2 is allowed for the template.
                              .filter(message -> !"PDFA-PART".equals(message.ruleId()))
                              .toList());
    return result;
  }

  private static void requirePdfa(String document,
                                  List<ValidationMessage> findings) {
    var violations = findings.stream()
                             .filter(message -> message.severity() == Severity.ERROR || message.severity() == Severity.FATAL)
                             .toList();
    if (!violations.isEmpty()) {
      // The texts may quote the PDF; validate reports them.
      var first = violations.get(0)
                            .withoutText();
      throw new IllegalArgumentException(document +
                                         " does not conform to PDF/A: " +
                                         first.ruleId() +
                                         (first.location() == null || first.location()
                                                                           .isEmpty() ?
                                          "" :
                                          " at " + first.location()) +
                                         (violations.size() > 1 ?
                                          " (and " + (violations.size() - 1) + " more)" :
                                          ""));
    }
  }

  private record XrechnungSelection(String version, XrechnungScenario scenario) {
  }



  private record ScenarioKey(ValidationProfile.Syntax type, XrechnungScenario scenario) {
  }



  private enum ValidatorMode {
    XRECHNUNG,
    EN16931_WITH_XRECHNUNG_RULES,
    EN16931
  }

  private record ValidatorKey(ValidationProfile.Syntax type, ValidatorMode mode) {
  }



  private record OlderXrechnungKey(ValidationProfile.Syntax type, String version, XrechnungScenario scenario) {
  }



  private record Zugferd1Key() {
  }



  private record FacturXKey(String level, FacturXVersion version) {
  }



  private record FacturXSchemaKey(String level, FacturXVersion version) {
  }



  private record ExtendedCtcFrKey(boolean frenchRules) {
  }



  private record OrderXKey(OrderXProfile profile) {
  }



  private record DespatchKey(boolean peppol) {
  }



  /**
   * Where the rules of a validator come from. Only the packaged rules are shared between instances:
   * within a class loader they cannot change, while rules configured for an instance may differ
   * between instances under the same path.
   */
  enum RuleSource {
    /**
     * Rules that are always packaged: ZUGFeRD 1.0 and the older XRechnung versions.
     */
    PACKAGED,
    /**
     * The XRechnung bundle, packaged unless {@link Builder#rules(Path)} is configured.
     */
    XRECHNUNG,
    /**
     * The Factur-X rules, packaged unless {@link Builder#facturXRules(Path)} is configured.
     */
    FACTURX,
    /**
     * The EXTENDED-CTC-FR rules, packaged unless {@link Builder#extendedCtcFrRules(Path)} is
     * configured.
     */
    FRANCE,
    /**
     * The Order-X rules, packaged unless {@link Builder#orderXRules(Path)} is configured.
     */
    ORDERX,
    /**
     * Rules that are only configured, never packaged: Peppol BIS Despatch Advice.
     */
    CONFIGURED
  }



  /**
   * The key of a shared validator: the key within an instance, which names document type, rule set,
   * version, scenario and severity mode, together with the rule statistics setting, the only other
   * setting that changes a compiled validator. The packaged rules themselves are fixed per class
   * loader, which the cache belongs to.
   */
  record SharedValidatorKey(Object key, boolean ruleStatistics) {
  }



  /**
   * Looks up the optional PDF/A implementation once, on first use.
   */
  private static final class PdfaHolder {
    private static final Optional<PdfaSupport> SUPPORT = ServiceLoader.load(PdfaSupport.class,
                                                                            Paniolo.class.getClassLoader())
                                                                      .findFirst();
  }



  /**
   * Looks up the optional PDF layout implementation once, on first use.
   */
  private static final class PdfLayoutHolder {
    private static final Optional<PdfLayoutSupport> SUPPORT = ServiceLoader.load(PdfLayoutSupport.class,
                                                                                 Paniolo.class.getClassLoader())
                                                                           .findFirst();
  }



  /**
   * Looks up the optional Factur-X implementation once, on first use.
   */
  private static final class FacturXHolder {
    private static final Optional<FacturXSupport> SUPPORT = ServiceLoader.load(FacturXSupport.class,
                                                                               Paniolo.class.getClassLoader())
                                                                         .findFirst();
  }



  /**
   * Configures a {@link Paniolo} instance; obtained from {@link Paniolo#builder()}.
   *
   * <p>All settings are optional. The paths of the Factur-X, EXTENDED-CTC-FR, Order-X and Peppol
   * rules are checked when they are set, so a wrong path fails at application start. The KoSIT
   * bundle of {@link #rules(Path)} is loaded on the first validation; call {@link Paniolo#warmUp()}
   * to detect a wrong bundle at start-up as well. The builder is not thread-safe, the built
   * {@link Paniolo} is.
   *
   * <pre>{@code
   * Paniolo paniolo = Paniolo.builder()
   *                          .facturXRules(Path.of("/opt/factur-x"))
   *                          .build();
   * }</pre>
   */
  public static final class Builder {
    private Path rules;
    private Path facturXRules;
    private FacturXVersion facturXVersion = FacturXVersion.ZUGFERD_2_6;
    private Path franceRules;
    private Path orderXRules;
    private Path    despatchAdviceRules;
    private boolean calculationCheck;
    private boolean en16931Check;
    private boolean ruleStatistics;
    private boolean strictPdfTemplates;
    private UnknownDocumentHandling unknownDocuments = UnknownDocumentHandling.THROW;
    private PdfaScriptCache         pdfaScriptCache  = PdfaScriptCache.REUSE;

    private Builder() {
    }

    /**
     * Selects what the validation methods that detect the document type do with a document whose
     * type cannot be detected: XML that is not well-formed, has no root element or an unsupported
     * one, also as XML embedded in a PDF. This concerns {@link Paniolo#validate(String)},
     * {@link Paniolo#validate(byte[])}, {@link Paniolo#validate(InputStream)}, and
     * {@link Paniolo#validate(byte[], FacturXProfile)}.
     *
     * <pre>{@code
     * Paniolo paniolo = Paniolo.builder()
     *                          .unknownDocuments(UnknownDocumentHandling.REPORT_INVALID)
     *                          .build();
     * ValidationResult result = paniolo.validate(upload);   // never throws for unknown documents
     * result.isValid();                                     // false, FATAL PANIOLO-UNKNOWN-DOCUMENT
     * }</pre>
     *
     * <p>{@link UnknownDocumentHandling#THROW} (default) throws an
     * {@link IllegalArgumentException}, so "no supported invoice" stays distinguishable from "invalid
     * invoice". {@link UnknownDocumentHandling#REPORT_INVALID} is the compatibility mode that behaves
     * like Mustang: a {@code FATAL} finding {@code XML-PARSE} or {@code PANIOLO-UNKNOWN-DOCUMENT}, so
     * upload and batch interfaces get a result for every input.
     *
     * @param handling what to do with undetectable documents; must not be {@code null}
     * @return this builder
     */
    public Builder unknownDocuments(UnknownDocumentHandling handling) {
      this.unknownDocuments = Objects.requireNonNull(handling,
                                                     "handling");
      return this;
    }

    /**
     * Selects what the PDF/A check of {@code paniolo-pdfa} does with the rules veraPDF compiles and
     * caches for the thread that runs the check; see {@link PdfaScriptCache}.
     *
     * <pre>{@code
     * Paniolo paniolo = Paniolo.builder()
     *                          .pdfaScriptCache(PdfaScriptCache.CLEAR_AFTER_CHECK)
     *                          .build();
     * paniolo.validate(pdf);   // the compiled rules are released on this thread afterwards
     * }</pre>
     *
     * <p>{@link PdfaScriptCache#REUSE} (default) keeps them for later checks on the same thread,
     * which is fastest for a fixed pool of worker threads. {@link PdfaScriptCache#CLEAR_AFTER_CHECK}
     * releases them on the validating thread after every PDF/A check, also when it fails, at the
     * cost of compiling them for every check. To release them at the end of a batch instead, keep
     * {@code REUSE} and call {@link Paniolo#releasePdfaScriptCache()} on the worker thread. The
     * setting applies to every PDF/A check of the instance ({@code validate} of a PDF,
     * {@code validateOrder} and {@code validateDespatchAdvice} of a PDF) and never changes the
     * findings. Without {@code paniolo-pdfa} it has no effect.
     *
     * @param cache the strategy; must not be {@code null}
     * @return this builder
     */
    public Builder pdfaScriptCache(PdfaScriptCache cache) {
      this.pdfaScriptCache = Objects.requireNonNull(cache,
                                                    "cache");
      return this;
    }

    /**
     * Adds execution statistics to every validation result: per Schematron stylesheet the active
     * patterns, fired rules, failed asserts, and successful reports, and per PDF/A check the flavour,
     * the number of checks, and the failures per rule.
     *
     * <pre>{@code
     * Paniolo paniolo = Paniolo.builder()
     *                          .ruleStatistics(true)
     *                          .build();
     * ValidationResult result = paniolo.validate(xml);
     * result.statistics().firedRules();     // rule contexts the official rules applied
     * result.toXml();                       // with an element statistics after the summary
     * }</pre>
     *
     * <p>The statistics document how much of the rules was applied, e.g. for audits; they do not
     * change findings or validity. They cost time, because the Schematron stylesheets then report
     * every matched rule context: use a separate instance for audits and keep the regular one
     * without statistics. Off by default; {@link ValidationResult#statistics()} is null then.
     *
     * @param enabled whether validation results carry execution statistics
     * @return this builder
     */
    public Builder ruleStatistics(boolean enabled) {
      this.ruleStatistics = enabled;
      return this;
    }

    /**
     * Adds the optional calculation check to every invoice validation: after the official rules, the
     * amounts are recalculated with the invoice model and reported in the stage
     * {@link ValidationMessage.Stage#CALCULATION}.
     *
     * <pre>{@code
     * Paniolo paniolo = Paniolo.builder()
     *                          .calculationCheck(true)
     *                          .build();
     * ValidationResult result = paniolo.validate(xml);
     * result.isValid();                                            // official rules only
     * result.messages(ValidationMessage.Stage.CALCULATION);        // PANIOLO-CALC-... hints
     * }</pre>
     *
     * <p>The findings are warnings, so they never change {@link ValidationResult#isValid()}; a
     * finding whose relationship an official rule of the same result already reports is lowered to
     * information and names that rule. The check is worthwhile mainly for Factur-X profiles, whose
     * rules do not check line net amounts, net prices from gross prices, or allowance percentages;
     * XRechnung covers these with the Peppol rules it includes. See {@link CalculationCheck} for the
     * rules and their official counterparts. Off by default.
     *
     * @param enabled whether invoice validations recalculate the amounts
     * @return this builder
     */
    public Builder calculationCheck(boolean enabled) {
      this.calculationCheck = enabled;
      return this;
    }

    /**
     * Checks CII of the Factur-X / ZUGFeRD profiles BASIC and EN 16931 against the rules of
     * EN 16931 as well, in addition to the official rules of the profile, which rate some violations
     * of EN 16931 as warnings or do not report them. This concerns PDFs, standalone BASIC XML, and
     * {@link Paniolo#validate(byte[], FacturXProfile)}.
     *
     * <pre>{@code
     * Paniolo paniolo = Paniolo.builder()
     *                          .en16931Check(true)
     *                          .build();
     * // currencyID at a price: warning FX-SCH-R-001746 of Factur-X 1.10.0 and FATAL CII-DT-031
     * ValidationResult result = paniolo.validate(xml, FacturXProfile.BASIC);
     * }</pre>
     *
     * <p>The findings of the profile keep their severity. Those of EN 16931 follow in the stage
     * {@link ValidationMessage.Stage#SCHEMATRON} with their own severity, so an {@code ERROR} or
     * {@code FATAL} makes the document invalid ({@link ValidationResult#isValid()}). A rule that the
     * profile already reports is not repeated, unless EN 16931 rates it more severely. The
     * rules are those of the KoSIT bundle ({@link #rules(Path)}) without the XRechnung rules, for
     * every {@link FacturXVersion}; the profile name of the result ends with {@code + EN 16931}.
     *
     * <p>Not affected: MINIMUM and BASIC WL, which are no EN 16931 invoices, EXTENDED and
     * EXTENDED-CTC-FR, whose content goes beyond EN 16931, and documents that are checked against
     * EN 16931 anyway, i.e. XRechnung, UBL, and standalone XML that states plain EN 16931. Off by
     * default.
     *
     * @param enabled whether BASIC and EN 16931 are checked against the rules of EN 16931 as well
     * @return this builder
     */
    public Builder en16931Check(boolean enabled) {
      this.en16931Check = enabled;
      return this;
    }

    /**
     * Requires that a PDF into which XML is embedded really is PDF/A. Meant for a visual PDF that comes
     * from somebody else, e.g. an upload. Needs {@code paniolo-pdfa}.
     *
     * <pre>{@code
     * Paniolo paniolo = Paniolo.builder()
     *                          .strictPdfTemplates(true)
     *                          .build();
     * byte[] facturX = paniolo.toFacturX(invoice, upload, FacturXProfile.EN16931);   // PDF/A-3, checked
     * }</pre>
     *
     * <p>Without it, embedding only reads from the metadata that the PDF <em>declares</em> PDF/A, which
     * is sufficient for PDFs of your own that are known to conform. With it, two more checks run:
     * <ul>
     *   <li>the given PDF must conform to the part of PDF/A it declares,</li>
     *   <li>the PDF with the embedded files must conform to PDF/A-3.</li>
     * </ul>
     *
     * <p>A PDF that fails, or that cannot be checked because of its extent, is rejected with an
     * {@link IllegalArgumentException}; without {@code paniolo-pdfa}, every embedding throws an
     * {@link IllegalStateException}. This concerns {@code toFacturX}, {@code embedXml},
     * {@code toOrderXPdf}, {@code toDespatchAdvicePdf}, also with a rendered page, and
     * {@code migrateZugferd1} for a PDF. The invoice itself is not checked: {@code embedXml} still
     * returns the findings of the rules, and the other results can be passed to the validation methods.
     * Each check takes about as long as the PDF/A check of a validation. Off by default.
     *
     * <p>PDFs with active content, such as JavaScript, are rejected in any case; see
     * <em>PDFs of your own</em> in the documentation of {@link Paniolo}.
     *
     * @param enabled whether PDFs are checked for PDF/A before and after embedding
     * @return this builder
     */
    public Builder strictPdfTemplates(boolean enabled) {
      this.strictPdfTemplates = enabled;
      return this;
    }

    /**
     * Uses an extracted KoSIT XRechnung validator configuration instead of the rules packaged in
     * {@code paniolo-rules}.
     *
     * <p>Typical use cases: validating against a newer KoSIT release before Paniolo ships it, or
     * against an older one during an XRechnung version change.
     *
     * <pre>{@code
     * Paniolo paniolo = Paniolo.builder()
     *                          .rules(Path.of("/opt/kosit/xrechnung-3.0.2"))
     *                          .build();
     * }</pre>
     *
     * <p>Pass the root directory of the unzipped {@code validator-configuration-xrechnung} release,
     * i.e. the directory that contains {@code scenarios.xml} and {@code resources/}. The bundle
     * provides the UBL / CII schemas and the EN 16931 and XRechnung Schematron for all invoice
     * validations, and the UBL schema for {@link Paniolo#validateDespatchAdvice(byte[])}.
     *
     * <p>Unlike the other rule settings, the directory is not checked here: the bundle is loaded on
     * the first validation (or by {@link Paniolo#warmUp()}), which throws a
     * {@link ValidationException} if it cannot be loaded. Older XRechnung versions (1.2 to 2.3) are
     * still validated against their packaged releases.
     *
     * <p>The specification identifiers (BT-24) the bundle accepts are read from the {@code match}
     * expressions of its XRechnung scenarios in {@code scenarios.xml}, the same description the
     * KoSIT validator selects the scenario by; see
     * {@link ValidationProfile#xrechnungSpecifications(Path)}. To accept another identifier, e.g. of a
     * newer XRechnung version, the bundle's {@code scenarios.xml} names it; no change of Paniolo is
     * needed. These identifiers take precedence over those of the older packaged releases. A
     * document that states XRechnung with any other identifier is invalid with
     * {@code XR-SPECIFICATION-UNSUPPORTED}.
     *
     * @param bundle directory of the extracted KoSIT validator configuration; must not be {@code null}
     * @return this builder
     */
    public Builder rules(Path bundle) {
      this.rules = Objects.requireNonNull(bundle,
                                          "bundle");
      return this;
    }

    /**
     * Selects the Factur-X / ZUGFeRD release the instance writes CII for and validates against,
     * {@link FacturXVersion#ZUGFERD_2_6} by default. Use {@link FacturXVersion#ZUGFERD_2_5} for
     * receivers that still check against the rules of the previous release.
     *
     * <pre>{@code
     * Paniolo paniolo = Paniolo.builder()
     *                          .facturXVersion(FacturXVersion.ZUGFERD_2_5)
     *                          .build();
     * }</pre>
     *
     * <p>The release concerns writing and validation together: the packaged rules of the release are
     * used, and the writer follows them where the releases contradict each other in the profile
     * EXTENDED. With {@link FacturXVersion#ZUGFERD_2_5}, writing the prices that only ZUGFeRD 2.6 knows
     * throws an {@link IllegalArgumentException}. The written document does not name the release.
     * {@link #facturXRules(Path)} replaces the rules only; the writer still follows this version.
     *
     * @param version the release; must not be {@code null}
     * @return this builder
     * @see FacturXVersion
     */
    public Builder facturXVersion(FacturXVersion version) {
      this.facturXVersion = Objects.requireNonNull(version,
                                                   "version");
      return this;
    }

    /**
     * Uses an extracted Factur-X / ZUGFeRD release instead of the rules packaged in
     * {@code paniolo-rules} for the {@link #facturXVersion(FacturXVersion) version} of the instance.
     *
     * <p>Typical use case: validating against a newer release before Paniolo ships it. The rules do
     * not change what is written; to write and validate for ZUGFeRD 2.5, use
     * {@link #facturXVersion(FacturXVersion)}. For another release, download the package from FeRD
     * or FNFE-MPE, extract it, and pass the directory; see {@link ValidationProfile#facturX(Path, String)} for the expected file
     * names.
     *
     * <pre>{@code
     * Paniolo paniolo = Paniolo.builder()
     *                          .facturXRules(Path.of("/opt/factur-x/1.10.0"))
     *                          .build();
     * }</pre>
     *
     * <p>The rules apply to CII only; profile XRECHNUNG is still validated against EN 16931 and
     * XRechnung.
     *
     * @param packageDirectory directory of the extracted Factur-X package; must not be {@code null}
     * @return this builder
     * @throws IllegalArgumentException if the directory does not exist
     */
    public Builder facturXRules(Path packageDirectory) {
      Path directory = Objects.requireNonNull(packageDirectory,
                                              "packageDirectory");
      if (!Files.isDirectory(directory)) {
        throw new IllegalArgumentException("Factur-X rules directory does not exist: " + directory);
      }
      this.facturXRules = directory;
      return this;
    }

    /**
     * Uses other CII rules of the French profile EXTENDED-CTC-FR instead of those packaged in
     * {@code paniolo-rules} (FNFE-MPE France_RFE 1.4.0.04).
     *
     * <p>Download a release of <a href="https://github.com/fnfempe/France_RFE">France_RFE</a> and
     * pass its root directory or its folder {@code FNFE_RFE_INVOICE/CII/EXTENDED-CTC-FR}; see
     * {@link ValidationProfile#extendedCtcFr(Path, boolean)} for the expected file names.
     *
     * <pre>{@code
     * Paniolo paniolo = Paniolo.builder()
     *                          .extendedCtcFrRules(Path.of("/opt/france-rfe/1.4.0.05"))
     *                          .build();
     * }</pre>
     *
     * @param directory directory with the French CII rules; must not be {@code null}
     * @return this builder
     * @throws IllegalArgumentException if the directory does not exist
     */
    public Builder extendedCtcFrRules(Path directory) {
      Path rulesDirectory = Objects.requireNonNull(directory,
                                                   "directory");
      if (!Files.isDirectory(rulesDirectory)) {
        throw new IllegalArgumentException("EXTENDED-CTC-FR rules directory does not exist: " + rulesDirectory);
      }
      this.franceRules = rulesDirectory;
      return this;
    }

    /**
     * Uses another Order-X release in {@link Paniolo#validateOrder(byte[])} instead of the Order-X 1.0
     * rules packaged in {@code paniolo-rules}.
     *
     * <p>The directory needs per profile the XSDs and the Schematron compiled to SVRL; see
     * {@link ValidationProfile#orderX(Path, String)} for the expected file names. The
     * {@code -compiled.xsl} files of the official package report with {@code xsl:message} and cannot
     * be used; {@code scripts/package-orderx-rules.sh} compiles the {@code .sch} files.
     *
     * <pre>{@code
     * Paniolo paniolo = Paniolo.builder()
     *                          .orderXRules(Path.of("/opt/order-x"))
     *                          .build();
     * }</pre>
     *
     * @param packageDirectory directory of the extracted Order-X package; must not be {@code null}
     * @return this builder
     * @throws IllegalArgumentException if the directory does not exist
     */
    public Builder orderXRules(Path packageDirectory) {
      Path directory = Objects.requireNonNull(packageDirectory,
                                              "packageDirectory");
      if (!Files.isDirectory(directory)) {
        throw new IllegalArgumentException("Order-X rules directory does not exist: " + directory);
      }
      this.orderXRules = directory;
      return this;
    }

    /**
     * Enables the Peppol BIS Despatch Advice 3 business rules in
     * {@link Paniolo#validateDespatchAdvice(byte[])}, in addition to the UBL schema.
     *
     * <p>Pass the <em>compiled</em> Schematron, i.e. the XSLT file published by OpenPeppol, not the
     * {@code .sch} source. Paniolo does not distribute it. Stylesheets it imports are resolved relative
     * to the file, so keep them in the same directory. Without this setting, despatch advice validation
     * checks the schema only and adds the information {@code PEPPOL-RULES-NOT-CHECKED}.
     *
     * <pre>{@code
     * Paniolo paniolo = Paniolo.builder()
     *                          .despatchAdviceRules(Path.of("/opt/peppol/peppol-despatch-advice.xslt"))
     *                          .build();
     * }</pre>
     *
     * @param compiledSchematron the compiled Schematron XSLT file; must not be {@code null}
     * @return this builder
     * @throws IllegalArgumentException if the file does not exist
     */
    public Builder despatchAdviceRules(Path compiledSchematron) {
      Path file = Objects.requireNonNull(compiledSchematron,
                                         "compiledSchematron");
      if (!Files.isRegularFile(file)) {
        throw new IllegalArgumentException("Despatch advice rules file does not exist: " + file);
      }
      this.despatchAdviceRules = file.toAbsolutePath();
      return this;
    }

    /**
     * Creates the configured instance.
     *
     * <p>Building is cheap: the packaged rules are extracted and the validators compiled only when the
     * first validation needs them. The builder can be reused; later changes do not affect instances
     * already built.
     *
     * @return a new, immutable and thread-safe {@link Paniolo}
     */
    public Paniolo build() {
      Path configured = rules;
      // The packaged rules are only extracted when the first validation needs them.
      Path configuredFacturX = facturXRules;
      FacturXVersion version = facturXVersion;
      Path configuredFrance  = franceRules;
      Path configuredOrderX  = orderXRules;
      List<XrechnungSpecification> packaged = XrechnungIdentifiers.packagedCurrent();
      return new Paniolo(configured == null ?
                         XrechnungRules::bundle :
                         () -> configured,
                         configured != null ?
                         () -> ValidationProfile.xrechnungSpecifications(configured) :
                         packaged != null ?
                         () -> packaged :
                         () -> ValidationProfile.xrechnungSpecifications(XrechnungRules.bundle()),
                         version,
                         configuredFacturX != null ?
                         () -> configuredFacturX :
                         version == FacturXVersion.ZUGFERD_2_5 ?
                         FacturXRules::zugferd25 :
                         FacturXRules::bundle,
                         configuredFrance == null ?
                         FacturXRules::france :
                         () -> configuredFrance,
                         configuredOrderX == null ?
                         FacturXRules::orderX :
                         () -> configuredOrderX,
                         despatchAdviceRules,
                         calculationCheck,
                         en16931Check,
                         ruleStatistics,
                         strictPdfTemplates,
                         unknownDocuments,
                         pdfaScriptCache,
                         configured == null ?
                         "KoSIT XRechnung " + XrechnungRules.VERSION + " (" + XrechnungRules.RELEASE + ")" :
                         "XRechnung rules from " + configured,
                         configuredFacturX != null ?
                         "Factur-X rules from " + configuredFacturX :
                         version == FacturXVersion.ZUGFERD_2_5 ?
                         "Factur-X " + FacturXRules.VERSION_25 + " / ZUGFeRD " + FacturXRules.ZUGFERD_25 + " (" + FacturXRules.RELEASE_25 + ")" :
                         "Factur-X " + FacturXRules.VERSION + " / ZUGFeRD " + FacturXRules.ZUGFERD + " (" + FacturXRules.RELEASE + ")",
                         configuredOrderX == null ?
                         "Order-X 1.0 (packaged)" :
                         "Order-X rules from " + configuredOrderX,
                         packagedSources(configured,
                                         configuredFacturX,
                                         configuredFrance,
                                         configuredOrderX));
    }

    private static Set<RuleSource> packagedSources(Path xrechnung,
                                                   Path facturX,
                                                   Path france,
                                                   Path orderX) {
      var sources = EnumSet.of(RuleSource.PACKAGED);
      if (xrechnung == null) {
        sources.add(RuleSource.XRECHNUNG);
      }
      if (facturX == null) {
        sources.add(RuleSource.FACTURX);
      }
      if (france == null) {
        sources.add(RuleSource.FRANCE);
      }
      if (orderX == null) {
        sources.add(RuleSource.ORDERX);
      }
      return sources;
    }
  }
}
