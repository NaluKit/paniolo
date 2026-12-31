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
import net.sf.saxon.Configuration;
import net.sf.saxon.TransformerFactoryImpl;
import net.sf.saxon.jaxp.TransformerImpl;
import net.sf.saxon.lib.Feature;
import net.sf.saxon.om.NodeInfo;
import net.sf.saxon.trans.XPathException;
import net.sf.saxon.tree.util.Navigator;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.Text;
import org.w3c.dom.ls.DOMImplementationLS;
import org.xml.sax.Attributes;
import org.xml.sax.ErrorHandler;
import org.xml.sax.SAXException;
import org.xml.sax.SAXParseException;
import org.xml.sax.helpers.DefaultHandler;

import javax.xml.XMLConstants;
import javax.xml.transform.ErrorListener;
import javax.xml.transform.Source;
import javax.xml.transform.Templates;
import javax.xml.transform.TransformerException;
import javax.xml.transform.dom.DOMSource;
import javax.xml.transform.sax.SAXResult;
import javax.xml.validation.Schema;
import javax.xml.validation.SchemaFactory;
import javax.xml.validation.Validator;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.StringReader;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Reusable, thread-safe XSD and Schematron validator for the XML documents supported by a
 * {@link ValidationProfile}. Compiles the profile's artifacts at construction, once per instance.
 * Malformed or invalid documents produce findings, as do documents for whose values the rules cannot
 * be evaluated; configuration and other execution failures throw {@link ValidationException}. Compiled Schematron XSLT is supported; raw {@code .sch} sources
 * must be compiled by their publisher or toolchain.
 *
 * <p>The schema, if present, runs first, up to 1,000 findings. Schema errors prevent Schematron
 * execution; otherwise all configured stylesheets run in order, even if an earlier stylesheet reports
 * errors. They end with the {@code FATAL} finding {@value #FINDINGS} when they have reported more
 * findings together than {@link Paniolo#MAX_FINDINGS} allows.
 *
 * <p>Two official KoSIT rules compare an element name with its prefix, so their result depends on how the
 * document is written: {@code PEPPOL-EN16931-R008} for the empty delivery group in CII, and
 * {@code UBL-SR-43} of the releases for XRechnung 1.2 and 2.0. The validator compares the namespace or the
 * local name instead; the files of the profile are not changed.
 *
 * <p>Created with {@link #InvoiceValidator(ValidationProfile, boolean)} and {@code true}, every result
 * also carries {@link ValidationStatistics}; its stylesheet list is empty if none ran.
 */
public final class InvoiceValidator {
  /**
   * Identifier of the finding that says that the check ended early because of too many findings.
   */
  public static final  String              FINDINGS = "PANIOLO-FINDINGS";
  private static final System.Logger       LOGGER = System.getLogger(InvoiceValidator.class.getName());
  private static final String              SVRL   = "http://purl.oclc.org/dsdl/svrl";
  /**
   * Ends of the names of all elements with a number in the packaged schemas of UBL, CII, ZUGFeRD 1.0
   * and Order-X.
   */
  private static final List<String>        NUMBER_FIELDS = List.of("Amount",
                                                                   "Quantity",
                                                                   "Percent",
                                                                   "Rate",
                                                                   "Measure",
                                                                   "Numeric",
                                                                   "IndexValue");
  /**
   * After this many findings of the schema the check of a document ends.
   */
  static final         int                 MAX_SCHEMA_FINDINGS = 1_000;
  /**
   * Characters a finding of the rules may have on average, with its location; usual ones have 200 to
   * 400.
   */
  static final         int                 FINDING_LENGTH      = 1_000;
  /**
   * Beginnings of the codes of XPath errors that depend on the values of the document: types and
   * numbers of items, casts, arithmetic, dates, and arguments of functions.
   */
  private static final List<String>        CONTENT_ERRORS = List.of("XPTY0004",
                                                                    "FORG",
                                                                    "FOAR",
                                                                    "FOCA",
                                                                    "FODT");
  private static final int                 MAX_ERROR_LENGTH = 300;
  /**
   * Property of the schema validator with the element it checks, if the document is a tree.
   */
  private static final String              CURRENT_ELEMENT  = "http://apache.org/xml/properties/dom/current-element-node";
  private final        ValidationProfile   profile;
  private final        Schema              schema;
  private final        List<Templates>     rules;
  private final        List<String>        ruleNames;
  private final        boolean             ruleStatistics;
  private final        LocalResources      resources;
  private final        Map<Path, NodeInfo> documents;
  private final        Configuration       configuration;

  /**
   * Loads and compiles the schema and stylesheets of a profile. The validator is reusable and
   * thread-safe; create it once per profile.
   *
   * @param profile the validation profile
   * @throws ValidationException if a schema or stylesheet cannot be loaded or compiled
   */
  public InvoiceValidator(ValidationProfile profile) {
    this(profile,
         false);
  }

  /**
   * Loads and compiles the schema and stylesheets of a profile; with {@code ruleStatistics} every
   * result carries {@link ValidationStatistics} with the active patterns, fired rules, failed
   * asserts, and successful reports of each Schematron stylesheet.
   *
   * <p>Statistics cost time: the stylesheets then report every matched rule context, which the
   * validator otherwise removes before compiling. Use them for audits and diagnosis, not for the
   * regular processing of incoming documents.
   *
   * @param profile        the validation profile
   * @param ruleStatistics whether results carry rule execution statistics
   * @throws ValidationException if a schema or stylesheet cannot be loaded or compiled
   */
  public InvoiceValidator(ValidationProfile profile,
                          boolean ruleStatistics) {
    this.profile        = java.util.Objects.requireNonNull(profile,
                                                           "profile");
    this.ruleStatistics = ruleStatistics;
    long start = System.nanoTime();
    try {
      resources = new LocalResources(profile.resourceRoot());
      var schemaFactory = SchemaFactory.newDefaultInstance();
      schemaFactory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING,
                               true);
      schemaFactory.setProperty(XMLConstants.ACCESS_EXTERNAL_DTD,
                                "");
      schemaFactory.setProperty(XMLConstants.ACCESS_EXTERNAL_SCHEMA,
                                "");
      schemaFactory.setResourceResolver((type, ns, publicId, systemId, base) -> {
        try {
          var path = resources.resolve(systemId,
                                       base);
          var implementation = (DOMImplementationLS) XmlDocuments.create()
                                                                 .getImplementation()
                                                                 .getFeature("LS",
                                                                             "3.0");
          var input = implementation.createLSInput();
          input.setSystemId(path.toUri()
                                .toString());
          input.setBaseURI(path.toUri()
                               .toString());
          input.setStringData(java.nio.file.Files.readString(path));
          return input;
        } catch (IOException e) {
          throw new ValidationException("Cannot resolve schema import",
                                        e);
        }
      });
      schema = profile.schema() == null ?
               null :
               schemaFactory.newSchema(resources.source(profile.schema()));
      var factory = new TransformerFactoryImpl();
      factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING,
                         true);
      factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD,
                           "");
      factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_STYLESHEET,
                           "");
      factory.getConfiguration()
             .setConfigurationProperty(Feature.ALLOW_EXTERNAL_FUNCTIONS,
                                       false);
      factory.getConfiguration()
             .setUnparsedTextURIResolver((uri, encoding, config, ignored) -> {
               throw new XPathException("External text access is disabled");
             });
      factory.getConfiguration()
             .setCollectionFinder((context, uri) -> {
               throw new XPathException("External collection access is disabled");
             });
      factory.setURIResolver((href, base) -> {
        try {
          return resources.source(resources.resolve(href,
                                                    base));
        } catch (Exception e) {
          throw new javax.xml.transform.TransformerException("Cannot resolve stylesheet import",
                                                             e);
        }
      });
      var compiled = new ArrayList<Templates>();
      var names    = new ArrayList<String>();
      for (var stylesheet : profile.schematronStylesheets()) {
        var     source = resources.source(stylesheet);
        Element root   = ((Document) ((DOMSource) source).getNode()).getDocumentElement();
        if (!"http://www.w3.org/1999/XSL/Transform".equals(root.getNamespaceURI())) {
          throw new IllegalArgumentException("Expected compiled Schematron XSLT: " + stylesheet);
        }
        streamline(root,
                   ruleStatistics);
        SchematronCorrections.correct(root);
        SchematronExpressions.simplify(root);
        SchematronHoisting.hoist(root);
        SchematronContexts.select(root);
        compiled.add(factory.newTemplates(source));
        names.add(stylesheet.getFileName()
                            .toString());
      }
      rules     = List.copyOf(compiled);
      ruleNames = List.copyOf(names);
      // Lookup documents are parsed once into immutable Saxon trees, which threads can share.
      var lookups = new HashMap<Path, NodeInfo>();
      for (var document : profile.documents()) {
        Path safe = resources.resolve(document.toUri()
                                              .toString(),
                                      null);
        lookups.put(safe,
                    factory.getConfiguration()
                           .buildDocumentTree(resources.source(safe))
                           .getRootNode());
      }
      documents     = Map.copyOf(lookups);
      configuration = factory.getConfiguration();
      LOGGER.log(System.Logger.Level.DEBUG,
                 "Compiled validation profile {0} ({1} Schematron stylesheets) in {2} ms",
                 profile.name(),
                 rules.size(),
                 (System.nanoTime() - start) / 1_000_000);
    } catch (Exception e) {
      throw new ValidationException("Cannot compile validation profile: " + profile.name(),
                                    e);
    }
  }

  /**
   * Drops SVRL output that is never read, before compiling: the namespace declarations copied
   * into every report element, and, unless rule statistics count it, svrl:fired-rule, which is
   * written for every matched rule context (thousands per large invoice). Asserts, reports and
   * their texts are unchanged.
   */
  static void streamline(Element stylesheet,
                         boolean keepFiredRules) {
    stylesheet.setAttributeNS(null,
                              "exclude-result-prefixes",
                              "#all");
    if (keepFiredRules) {
      return;
    }
    // The node list is live: every removal invalidates it, and the next access walks the tree
    // again from the start. Taking the elements in one pass first keeps this linear (about 2 ms
    // instead of 170 ms for the Factur-X EXTENDED stylesheet with about 1,000 elements).
    var fired    = stylesheet.getElementsByTagNameNS(SVRL,
                                                     "fired-rule");
    var elements = new ArrayList<Node>(fired.getLength());
    for (int i = 0; i < fired.getLength(); i++) {
      elements.add(fired.item(i));
    }
    for (var element : elements) {
      element.getParentNode()
             .removeChild(element);
    }
  }

  /**
   * Whether the rules failed because of the values of the document: an element that the schema allows
   * more than once but a rule expects once, or a value a rule cannot calculate with.
   */
  private static boolean isCausedByContent(Exception e) {
    if (!(e instanceof XPathException failure) || failure.getErrorCodeQName() == null) {
      return false;
    }
    String code = failure.getErrorCodeQName()
                         .getLocalPart();
    return CONTENT_ERRORS.stream()
                         .anyMatch(code::startsWith);
  }

  private static String shortened(String text) {
    return text == null || text.length() <= MAX_ERROR_LENGTH ?
           text :
           text.substring(0,
                          MAX_ERROR_LENGTH) + "...";
  }

  /**
   * The node for which a rule failed, as far as Saxon tells it.
   */
  private static String location(XPathException e) {
    var context = e.getXPathContext();
    return context != null && context.getContextItem() instanceof NodeInfo node ?
           Navigator.getPath(node) :
           "";
  }

  /**
   * The element that the validator checks at the moment, or null if it does not tell.
   */
  private static Element currentElement(Validator validator) {
    try {
      return validator.getProperty(CURRENT_ELEMENT) instanceof Element element ?
             element :
             null;
    } catch (SAXException e) {
      return null;
    }
  }

  /**
   * Adds the locations of their elements to the findings of the schema: a document tree has no lines.
   */
  private static void locate(List<ValidationMessage> messages,
                             List<Element> elements) {
    var locations = XmlElement.locations(elements);
    for (int i = 0; i < elements.size(); i++) {
      String location = locations.get(elements.get(i));
      if (location != null) {
        var message = messages.get(i);
        messages.set(i,
                     new ValidationMessage(message.ruleId(),
                                           message.severity(),
                                           message.message(),
                                           location,
                                           message.stage()));
      }
    }
  }

  private static String location(SAXParseException e) {
    // Without a position, e.g. when the XML is too large.
    return e.getLineNumber() < 0 ?
           "" :
           "line " + e.getLineNumber() + ", column " + e.getColumnNumber();
  }

  /**
   * Validates XML text; the encoding named in the XML declaration is ignored. XML that is not
   * well-formed is reported as fatal finding.
   *
   * @param xml the XML document
   * @return the findings with the measured duration
   * @throws ValidationException if the validation cannot be executed
   */
  public ValidationResult validate(String xml) {
    return parseAndValidate(() -> XmlDocuments.parse(new StringReader(xml)));
  }

  /**
   * Validates encoded XML. XML that is not well-formed is reported as fatal finding.
   *
   * @param xml the XML document; copied, so a later change does not affect the result
   * @return the findings with the measured duration, and the digest of the document unless it is larger than
   *         {@link Paniolo#maxXmlBytes()}
   * @throws ValidationException if the validation cannot be executed
   */
  public ValidationResult validate(byte[] xml) {
    if (xml.length > Paniolo.maxXmlBytes()) {
      return validate(new ByteArrayInputStream(xml));
    }
    byte[] content = xml.clone();
    return validate(new ByteArrayInputStream(content)).withDocument(ValidatedDocument.of(content));
  }

  /**
   * Validates XML from a stream. XML that is not well-formed is reported as fatal finding. The
   * caller retains ownership of the input stream.
   *
   * @param input the XML document; not closed
   * @return the findings with the measured duration
   * @throws ValidationException if the stream cannot be read or the validation cannot be executed
   */
  public ValidationResult validate(InputStream input) {
    return parseAndValidate(() -> XmlDocuments.parse(input));
  }

  private ValidationResult parseAndValidate(InvoiceSource source) {
    long start = System.nanoTime();
    return check(source).withDuration(Duration.ofNanos(System.nanoTime() - start));
  }

  /**
   * The first element with a number of more than {@link XmlElement#MAX_DECIMAL_LENGTH} characters, or
   * null. The schema accepts numbers of any length. Elements with other content are left to the schema.
   */
  private static Element longNumber(Document document) {
    Node root = document.getDocumentElement();
    for (Node node = root; node != null; node = DocumentLimits.next(node,
                                                                    root)) {
      if (node instanceof Element element && isNumberField(element.getLocalName()) && hasLongNumber(element)) {
        return element;
      }
    }
    return null;
  }

  private static boolean isNumberField(String name) {
    return name != null && NUMBER_FIELDS.stream()
                                        .anyMatch(name::endsWith);
  }

  private static boolean hasLongNumber(Element element) {
    int length = 0;
    for (Node child = element.getFirstChild(); child != null; child = child.getNextSibling()) {
      if (child instanceof Element) {
        return false;
      }
      if (child instanceof Text) {
        String text = child.getNodeValue();
        for (int i = 0; i < text.length(); i++) {
          char c = text.charAt(i);
          if (c >= '0' && c <= '9' || c == '.' || c == '+' || c == '-') {
            length++;
          } else if (!Character.isWhitespace(c)) {
            return false;
          }
        }
      }
    }
    return length > XmlElement.MAX_DECIMAL_LENGTH;
  }

  private ValidationResult check(InvoiceSource source) {
    var            messages = new ArrayList<ValidationMessage>();
    final Document document;
    try {
      document = source.read();
    } catch (SAXException e) {
      String location = e instanceof SAXParseException p ?
                        location(p) :
                        "";
      messages.add(new ValidationMessage("XML-PARSE",
                                         Severity.FATAL,
                                         e.getMessage(),
                                         location,
                                         ValidationMessage.Stage.XML));
      return result(messages,
                    List.of());
    } catch (IOException e) {
      throw new ValidationException("Cannot read invoice XML",
                                    e);
    }
    Element number = longNumber(document);
    if (number != null) {
      messages.add(new ValidationMessage("PANIOLO-NUMBER-LENGTH",
                                         Severity.FATAL,
                                         "The number in " + number.getNodeName() + " has more than " + XmlElement.MAX_DECIMAL_LENGTH + " characters",
                                         XmlElement.location(number),
                                         ValidationMessage.Stage.XML));
      return result(messages,
                    List.of());
    }
    var exceeded = DocumentLimits.check(document);
    if (exceeded != null) {
      messages.add(exceeded);
      return result(messages,
                    List.of());
    }
    if (schema != null) {
      var validator = schema.newValidator();
      // The findings of the schema are the first ones; their elements in the same order.
      var elements  = new ArrayList<Element>();
      validator.setErrorHandler(new ErrorHandler() {
        @Override
        public void warning(SAXParseException e)
            throws SAXException {
          add(e,
              Severity.WARNING);
        }

        @Override
        public void error(SAXParseException e)
            throws SAXException {
          add(e,
              Severity.ERROR);
        }

        @Override
        public void fatalError(SAXParseException e)
            throws SAXException {
          add(e,
              Severity.FATAL);
        }

        private void add(SAXParseException e,
                         Severity severity)
            throws SAXException {
          if (messages.size() == MAX_SCHEMA_FINDINGS) {
            messages.add(new ValidationMessage(FINDINGS,
                                               Severity.FATAL,
                                               "The document has more than " + MAX_SCHEMA_FINDINGS + " findings of the schema; the check ended and further findings are not listed",
                                               "",
                                               ValidationMessage.Stage.XSD));
            throw new SAXException("More than " + MAX_SCHEMA_FINDINGS + " findings");
          }
          messages.add(new ValidationMessage("XSD",
                                             severity,
                                             e.getMessage(),
                                             location(e),
                                             ValidationMessage.Stage.XSD));
          elements.add(currentElement(validator));
        }
      });
      try {
        validator.validate(new DOMSource(document));
      } catch (SAXException e) {
        if (messages.stream()
                    .noneMatch(m -> m.severity() == Severity.ERROR || m.severity() == Severity.FATAL)) {
          messages.add(new ValidationMessage("XSD",
                                             Severity.FATAL,
                                             e.getMessage(),
                                             "",
                                             ValidationMessage.Stage.XSD));
        }
      } catch (IOException e) {
        throw new ValidationException("Cannot validate XML schema",
                                      e);
      }
      locate(messages,
             elements);
    }
    var statistics = new ArrayList<SchematronStatistics>();
    if (!result(messages,
                statistics).isValid() || rules.isEmpty()) {
      return result(messages,
                    statistics);
    }
    // One Saxon tree for all stylesheets; Saxon evaluates DOM input through a slow wrapper.
    final NodeInfo invoice;
    try {
      invoice = configuration.buildDocumentTree(new DOMSource(document))
                             .getRootNode();
    } catch (XPathException e) {
      throw new ValidationException("Cannot prepare invoice XML for Schematron",
                                    e);
    }
    var budget = new FindingBudget(XmlDocuments.positiveProperty(Paniolo.MAX_FINDINGS,
                                                                 Paniolo.DEFAULT_MAX_FINDINGS));
    for (int index = 0; index < rules.size() && !budget.exceeded; index++) {
      Templates rule = rules.get(index);
      try {
        var transformer = rule.newTransformer();
        transformer.setURIResolver(this::lookupDocument);
        // Saxon would print errors and messages to the error output, with values of the document. An
        // error that matters ends the transformation and is a finding or an exception.
        transformer.setErrorListener(new Silent());
        if (transformer instanceof TransformerImpl saxon) {
          saxon.getUnderlyingController()
               .setMessageHandler(message -> {
               });
        }
        var report = new SvrlHandler(budget);
        try {
          transformer.transform(invoice,
                                new SAXResult(report));
        } catch (TransformerException e) {
          // The handler ends the transformation; its findings so far are reported.
          if (!budget.exceeded) {
            throw e;
          }
        }
        if (!report.isSvrl()) {
          throw new IllegalStateException("Schematron stylesheet did not return an SVRL report");
        }
        statistics.add(new SchematronStatistics(ruleNames.get(index),
                                                report.activePatterns,
                                                report.firedRules,
                                                report.failedAsserts,
                                                report.successfulReports));
        for (var finding : report.findings()) {
          Severity flagged = finding.report() &&
                             finding.flag()
                                    .isEmpty() ?
                             profile.severityOverrides()
                                    .getOrDefault(ValidationProfile.UNFLAGGED_REPORTS,
                                                  Severity.fromFlag(finding.flag())) :
                             Severity.fromFlag(finding.flag());
          // Some official Schematron files state asserts and reports without id (for example the
          // "not used in the given context" reports of Factur-X); they get a Paniolo identifier.
          String ruleId = !finding.id()
                                  .isEmpty() ?
                          finding.id() :
                          finding.report() ?
                          ValidationMessage.RULE_SCHEMATRON_REPORT :
                          ValidationMessage.RULE_SCHEMATRON_ASSERT;
          Severity severity = profile.severityOverrides()
                                     .getOrDefault(ruleId,
                                                   flagged);
          messages.add(new ValidationMessage(ruleId,
                                             severity,
                                             finding.text(),
                                             finding.location(),
                                             ValidationMessage.Stage.SCHEMATRON));
        }
      } catch (Exception e) {
        if (!isCausedByContent(e)) {
          throw new ValidationException("Schematron execution failed for " + profile.name(),
                                        e);
        }
        messages.add(new ValidationMessage("PANIOLO-RULES",
                                           Severity.FATAL,
                                           "The rules " + ruleNames.get(index) + " cannot be evaluated for this document: " + shortened(e.getMessage()),
                                           location((XPathException) e),
                                           ValidationMessage.Stage.SCHEMATRON));
      }
    }
    if (budget.exceeded) {
      messages.add(new ValidationMessage(FINDINGS,
                                         Severity.FATAL,
                                         "The document has more than " + budget.findings + " findings of the rules, or their texts have more than " + budget.characters + " characters (system property " + Paniolo.MAX_FINDINGS + "); the check ended and further findings are not listed",
                                         "",
                                         ValidationMessage.Stage.SCHEMATRON));
    }
    return result(messages,
                  statistics);
  }

  /**
   * Serves only the lookup documents declared in the profile; every other document is refused.
   */
  private Source lookupDocument(String href,
                                String base)
      throws TransformerException {
    try {
      var document = documents.get(resources.resolve(href,
                                                     base));
      if (document != null) {
        return document;
      }
    } catch (IOException e) {
      throw new TransformerException("External document access is disabled",
                                     e);
    }
    throw new TransformerException("External document access is disabled: " + href);
  }

  private ValidationResult result(List<ValidationMessage> messages,
                                  List<SchematronStatistics> statistics) {
    var result = new ValidationResult(profile.name(),
                                      messages,
                                      null,
                                      ruleStatistics ?
                                      new ValidationStatistics(statistics,
                                                               List.of()) :
                                      null);
    // Rule IDs and counts only; messages may quote invoice content.
    LOGGER.log(System.Logger.Level.TRACE,
               () -> "Validated against " +
                     profile.name() +
                     ": valid=" +
                     result.isValid() +
                     ", findings=" +
                     messages.size() +
                     " " +
                     messages.stream()
                             .map(ValidationMessage::ruleId)
                             .distinct()
                             .toList());
    return result;
  }

  @FunctionalInterface
  private interface InvoiceSource {
    Document read()
        throws IOException, SAXException;
  }



  private record Finding(String id, String flag, String text, String location, boolean report) {
  }



  /**
   * The findings and characters that all stylesheets together may report for one document.
   */
  private static final class FindingBudget {
    private final int     findings;
    private final long    characters;
    private       int     usedFindings;
    private       long    usedCharacters;
    private       boolean exceeded;

    private FindingBudget(int findings) {
      this.findings   = findings;
      this.characters = (long) findings * FINDING_LENGTH;
    }

    private void finding()
        throws SAXException {
      usedFindings++;
      check();
    }

    private void characters(int length)
        throws SAXException {
      usedCharacters += length;
      check();
    }

    private void check()
        throws SAXException {
      if (usedFindings > findings || usedCharacters > characters) {
        exceeded = true;
        throw new SAXException("Too many findings");
      }
    }
  }



  /**
   * Prints nothing.
   */
  private static final class Silent
      implements ErrorListener {
    @Override
    public void warning(TransformerException e) {
    }

    @Override
    public void error(TransformerException e) {
    }

    @Override
    public void fatalError(TransformerException e) {
    }
  }



  /**
   * Collects failed asserts and successful reports while the SVRL report is written, without
   * building a tree. The text of a finding is its first svrl:text, trimmed. Ends the transformation
   * when the budget is exceeded; the finding that exceeds it is neither kept nor counted.
   */
  private static final class SvrlHandler
      extends DefaultHandler {
    private final List<Finding> findings = new ArrayList<>();
    private final FindingBudget budget;
    private       int           activePatterns;
    private       int           firedRules;
    private       int           failedAsserts;
    private       int           successfulReports;
    private       Boolean       svrl;
    private       Attributes    finding;
    private       StringBuilder text;
    private       boolean       hasText;
    private       int           textDepth;

    private SvrlHandler(FindingBudget budget) {
      this.budget = budget;
    }

    private static String value(Attributes attributes,
                                String name) {
      String value = attributes.getValue(name);
      return value == null ?
             "" :
             value;
    }

    boolean isSvrl() {
      return Boolean.TRUE.equals(svrl);
    }

    List<Finding> findings() {
      return findings;
    }

    @Override
    public void startElement(String uri,
                             String localName,
                             String qName,
                             Attributes attributes)
        throws SAXException {
      if (svrl == null) {
        svrl = SVRL.equals(uri) && "schematron-output".equals(localName);
        return;
      }
      if (textDepth > 0) {
        textDepth++;
        return;
      }
      if (!SVRL.equals(uri)) {
        return;
      }
      switch (localName) {
        case "active-pattern" -> activePatterns++;
        case "fired-rule" -> firedRules++;
        default -> {
        }
      }
      if (finding == null && ("failed-assert".equals(localName) || "successful-report".equals(localName))) {
        budget.finding();
        budget.characters(value(attributes,
                                "location").length());
        finding = new org.xml.sax.helpers.AttributesImpl(attributes);
        text    = new StringBuilder();
        hasText = false;
      } else if (finding != null && !hasText && "text".equals(localName)) {
        hasText   = true;
        textDepth = 1;
      }
    }

    @Override
    public void characters(char[] ch,
                           int start,
                           int length)
        throws SAXException {
      if (textDepth > 0) {
        budget.characters(length);
        text.append(ch,
                    start,
                    length);
      }
    }

    @Override
    public void endElement(String uri,
                           String localName,
                           String qName) {
      if (textDepth > 0) {
        textDepth--;
        return;
      }
      if (finding != null && SVRL.equals(uri) && ("failed-assert".equals(localName) || "successful-report".equals(localName))) {
        boolean successful = "successful-report".equals(localName);
        if (successful) {
          successfulReports++;
        } else {
          failedAsserts++;
        }
        String flag = finding.getIndex("flag") >= 0 ?
                      finding.getValue("flag") :
                      value(finding,
                            "role");
        findings.add(new Finding(value(finding,
                                       "id"),
                                 flag,
                                 text.toString()
                                     .trim(),
                                 value(finding,
                                       "location"),
                                 successful));
        finding = null;
      }
    }
  }
}
