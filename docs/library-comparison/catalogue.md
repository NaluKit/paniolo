# Java-Bibliotheken für E-Rechnungen: Funktionsvergleich

Stand: **11. Dezember 2026**. Referenzen: **Paniolo 1.6.0** und
**Mustangproject 2.27.0**. Beide Veröffentlichungen wurden über die Release-API geprüft:
[Paniolo](https://github.com/NaluKit/paniolo/releases/tag/1.6.0),
[Mustang](https://github.com/ZUGFeRD/mustangproject/releases/tag/core-2.27.0).
Die zugehörigen Quellstände sind `ad843bf231c931c0f603dc09682496de00c917c1`
und `41bbf47dcd72590bb01e8308ae3defaeb8134d64`.

Der Katalog erfasst die gefundenen öffentlich dokumentierten Java-Bibliotheken und
Java-SDKs mit überlappenden Aufgaben im deutschen und europäischen E-Rechnungsumfeld:
EN 16931, XRechnung, UBL/CII, Factur-X/ZUGFeRD, verwandte Länderformate, Validierung,
Darstellung und Übertragung. Module derselben Produktfamilie werden zusammengefasst.
Eine weltweit vollständige Liste aller privaten Bibliotheken, ERP-Erweiterungen und
nationalen Steuer-API-Clients lässt sich daraus nicht ableiten.

Dies ist eine **Recherche anhand von Dokumentation, Release-Metadaten und ausgewählten
Quellen**, keine neue Laufzeit-, Last- oder Konformitätsprüfung aller Kandidaten.
Herstellerangaben zu Tests und Geschwindigkeit sind keine eigenen Messergebnisse.
Die [bisherigen Messreihen](../performance-comparison.md) behalten ihre ursprünglichen
Versionen und Daten; sie sind kein Benchmark von 1.6.0 gegen 2.27.0.

Zur Navigation: [deutsche interaktive Matrix](index.html),
[englische Matrix](feature-matrix.html), [Paniolo/Mustang im Detail](../../Comparsion.md).
Das [Quellenregister](sources-2026-12-11.json) hält Abrufdatum, Release-Tags und die
Git-Blob-IDs der gelesenen Dateien fest. Bei Einträgen ohne Release-Basis beziehen sich
die Aussagen ausdrücklich auf die am Prüftag gelesene Projektdokumentation.

## Die engsten Alternativen

**Mustangproject, ESJ und invoice4j** überschneiden sich am stärksten mit dem gesamten
Rechnungsablauf aus Modell, XML, Berechnung, Validierung und hybriden PDFs. **Imixs**
ist eine Alternative für schlanke XML-Verarbeitung einschließlich KSeF; **Gallop**
schreibt bereits berechnete CII-Daten. **phlox** ist eine besonders relevante Alternative
für Darstellung und zugängliche PDFs, ergänzt aber keine Rechnungsvalidierung.
Die gemeinsame Nennung bedeutet keine Austauschbarkeit aller Felder und Profile.

Legende: **✓** dokumentiert vorhanden; **T** Teilumfang oder zusätzliche Komponenten;
**–** außerhalb des beschriebenen Angebots; **?** nicht ausreichend belegt;
**P** ausdrücklich geplant. Ein Fragezeichen ist kein nachgewiesenes Fehlen.
Bei Konik beziehen sich positive Angaben ausschließlich auf die ältere ZUGFeRD-Generation.

| Fähigkeit | Paniolo 1.6.0 | Mustang 2.27.0 | ESJ 1.0.2 | invoice4j 0.5.0 | Imixs 1.0.3 | Gallop | phlox 0.7.0 | Konik (EOL) |
| --- | --- | --- | --- | --- | --- | --- | --- | --- |
| Fachliches Rechnungsmodell | ✓ unveränderlich | ✓ Klassen/Interfaces | ✓ semantisches JSON | ✓ unveränderlich | ✓ Template-/DOM-Modell | ✓ Eingabemodell | ✓ Darstellungsmodell | ✓ Legacy |
| CII-Rechnungsdaten lesen | ✓ | ✓ | ✓ | ✓ | ✓ | – | ✓ | T ältere Syntax |
| CII-Rechnungsdaten schreiben | ✓ | ✓ | ✓ | ✓ | ✓ | ✓ | – Quell-XML einbetten | T ältere Syntax |
| UBL-Rechnungen lesen | ✓ | ✓ | ✓ | ✓ | ✓ | – | ✓ | – |
| UBL aus dem Modell schreiben | ✓ direkt | T CII-Konverter | ✓ | ✓ | – | – | – | – |
| Berechnung von Rechnungsbeträgen | ✓ | ✓ | ✓ abgeleitete Summen | ✓ | T Kopfsummen aus Positionen | – ausdrücklich | – Visualisierung | ? |
| XML-Schema- und EN-/CIUS-Regeln | ✓ Regelpakete | ✓ Validator | ✓ offizielle Artefakte + eigene Prüfungen | ✓ XSD/KoSIT | T extern | T extern | T extern | T Legacy-Regeln |
| XML aus hybriden PDFs extrahieren | ✓ | ✓ | ✓ | ✓ | – | – | ? | ✓ Carriage |
| Rechnungs-XML in PDF einbetten | ✓ | ✓ | ✓ | ✓ | – | – | ✓ CII-Quelle | ✓ Carriage |
| Sichtbare Rechnungs-PDFs erzeugen | ✓ | ✓ XSLT/FOP | ✓ | ? Beispiele mit vorhandenem PDF | – | – | ✓ Templates | ? |
| PDF/A-Konformität unabhängig prüfen | T veraPDF-Modul | ✓ PDF-Validator | T externes veraPDF | ? | – | – | T Tests mit veraPDF dokumentiert | ? |
| Factur-X 1.10 / ZUGFeRD 2.6 | ✓ explizit auswählbar | ✓ Release-Neuerung | ? | ? | ? | ? | T Containerregeln dokumentiert | – |
| Neue ZUGFeRD-1.0-Ausgabe | – | ✓ | ? | ? | – | – | T Legacy-Container, kein neuer XML-Writer | ✓ |
| Order-X und Lieferscheine | T dokumentierte Feldgrenzen | T abweichender Feldumfang | ? | ? | – | – | – | – |
| Angebotsmodell, PDF, Übernahme in Rechnung | ✓ | ? | ? | ? | – | – | – | – |
| Original-XML, erklärte und berechnete Beträge, Abweichungen gemeinsam | ✓ Import-API | T anderer Importansatz | ? Gleichwertigkeit offen | ? | ? | – | – keine Berechnung | ? |
| Interaktiver einbettbarer XML/PDF-Browser-Viewer | ✓ | T HTML-Darstellung | T Browseransicht, gleiche Komponente nicht belegt | ? | – | – | T HTML-Ausgabe | ? |
| JSON-Verarbeitung | ✓ | ✓ | ✓ Kernformat | ? | ? | ? | T Themes, kein gleichgesetztes Speicherformat | ? |
| KSeF-FA(3)-XML lesen/schreiben | – | ? | ? | ? | ✓ | – | – | – |
| Peppol AS4 senden/empfangen | – | ? | – | P Peppol, Transport nicht zugesagt | – | – | – | – |
| Frei austauschbare Darstellungstemplates | – begrenzte Layoutoptionen | T XSLT-Pipeline | ✓ Templateablauf | ? | – | – | ✓ | ? |
| PDF/A-3a und PDF/UA | – eingebautes Layout | ? | ? | ? | – | – | ✓ mit geeigneten Fonts/Optionen | ? |

Quellen dieser Matrix: [Paniolo 1.6.0](https://github.com/NaluKit/paniolo/blob/1.6.0/README.md),
[Mustang 2.27.0](https://github.com/ZUGFeRD/mustangproject/tree/core-2.27.0),
[ESJ 1.0.2](https://github.com/bsnsoft/esj/blob/v1.0.2/README.md),
[invoice4j 0.5.0](https://github.com/jcodeforge/invoice4j/blob/v0.5.0/README.md),
[Imixs 1.0.3](https://github.com/imixs/e-invoice/blob/imixs-e-invoice-1.0.3/README.md),
[Gallop](https://github.com/codebarista-de/gallop),
[phlox 0.7.0](https://github.com/phax/phlox/blob/phlox-parent-pom-0.7.0/README.md),
[Konik](https://github.com/konik-io/konik).

## Bibliotheks- und SDK-Katalog

### Rechnungsmodell und Erzeugung

| Projekt / geprüfte Basis | Verfügbarkeit, Java, Lizenz | Abgleich mit Paniolo |
| --- | --- | --- |
| [Paniolo 1.6.0](https://github.com/NaluKit/paniolo/releases/tag/1.6.0) | Veröffentlicht; Java 21; Apache-2.0 | Gemeinsames unveränderliches Modell; direkte UBL-/CII-Wege, Berechnung, Regeln, optionale PDF-/Viewer-/JSON-/Adaptermodule; auch Aufträge, Angebote und Lieferscheine. |
| [Mustangproject 2.27.0](https://github.com/ZUGFeRD/mustangproject/releases/tag/core-2.27.0) | Veröffentlicht; Java-11-Compilerziel; Apache-2.0 | Sehr breite Überschneidung; Exportinterfaces für vorhandene Anwendungsobjekte, ZUGFeRD-1-Ausgabe. UBL-Ausgabe über Konvertierung. Neue CII-Visualisierung und ZUGFeRD 2.6. |
| [ESJ 1.0.2](https://github.com/bsnsoft/esj/tree/v1.0.2) | Veröffentlicht; Java-17-Compilerziel; Apache-2.0 | BT/BG-orientiertes semantisches JSON, CII/UBL lesen/schreiben, Berechnung, offizielle und eigene Validierung, PDF/A-3b, HTML, CLI. Eigenes Validitätsmodell einschließlich unvollständiger Prüfung; keine festgestellte vollständige Feldgleichheit. |
| [invoice4j 0.5.0](https://github.com/jcodeforge/invoice4j/tree/v0.5.0) | Veröffentlicht; Java 23; Apache-2.0 | Rechnungsmodell, Berechnung, CII/UBL, XSD/KoSIT/Genericode, PDF-Integration. Peppol und Signaturen sind Roadmap. Sichtbare PDF-Seiten nicht allein durch ein Einbettungsbeispiel belegt. |
| [Imixs e-invoice 1.0.3](https://github.com/imixs/e-invoice/tree/imixs-e-invoice-1.0.3) | Veröffentlicht; Java-11-Ziel; MIT | XML ohne externe Abhängigkeiten; CII und KSeF FA(3) lesen/schreiben, UBL nur lesen. Kopfsummen werden aus Positionen abgeleitet. PDF-Verarbeitung und gebündelte offizielle Regelprüfung fehlen im beschriebenen Ablauf. |
| [Gallop](https://github.com/codebarista-de/gallop) | Quellcode verfügbar; README nennt 3.0.0, kein GitHub-Release gefunden; MIT | CII-Writer für vorgegebene Beträge. Rechnet und validiert ausdrücklich nicht; kein belegter XML-Reader oder PDF-Ablauf. Ein aktueller Maven-Binärstand wurde nicht unabhängig aufgelöst. |
| [klst-de/e-invoice 4.0.0](https://github.com/klst-de/e-invoice/releases/tag/v4.0.0) | Historisches Release vom 04.05.2021 mit JARs; Apache-2.0 | API/Implementierung für EN16931-/XRechnung-XML, UBL/CII-Bezug. Validator ausdrücklich außerhalb des Ziels. Nicht als nachgewiesene aktuelle Profilunterstützung oder vollständiger Ersatz einstufen. |
| [Ponyproject](https://github.com/toherrmann/ponyproject) | Quellcode; kein GitHub-Release gefunden; Build-Toolchain Java 26; MIT | JAXB-Bindings für ZUGFeRD 2.3.2 EN16931 und XML-Erzeugungs-/Prüfbeispiele. Keine nachgewiesene vergleichbare Rechen-, Import-, PDF- oder Dokumentfamilien-API. |

Ein Java-Compilerziel ersetzt keine Prüfung der gewählten Laufzeit und ihrer transitiven
Abhängigkeiten. Die Java-26-Angabe von Ponyproject stammt aus dem aktuellen
[Gradle-Build](https://github.com/toherrmann/ponyproject/blob/master/zfbinding/build.gradle.kts),
nicht aus einem geprüften veröffentlichten JAR.

### XML-Modelle, Länderformate und Konverter

| Projekt / Release-Basis | Dokumentierter Umfang | Mehrumfang bzw. Grenze gegenüber Paniolo |
| --- | --- | --- |
| [ph-ubl 10.3.0](https://github.com/phax/ph-ubl/releases/tag/ph-ubl-parent-pom-10.3.0) | Java/JAXB-Modelle, Lesen/Schreiben UBL 2.0–2.5 und nationale Erweiterungen | Wesentlich breitere XML-Dokumentfamilien; kein fertiges fachliches Rechen-/PDF-System. |
| [ph-cii 4.1.4](https://github.com/phax/ph-cii/releases/tag/ph-cii-parent-pom-4.1.4) | CII D16A.1, D16B, D22B, D25A | Mehr Schemarevisionen; nicht gleichbedeutend mit vollständiger EN-/CIUS-Prüfung. |
| [ph-ebinterface 8.1.1](https://github.com/phax/ph-ebinterface/releases/tag/ph-ebinterface-8.1.1) | Österreichisches ebInterface 3.0 bis 6.1 lesen/schreiben; Darstellung und Signaturprüfung | Zusätzliche Länderformatfamilie; kein gemeinsamer Ersatz für alle Paniolo-Abläufe. |
| [ph-fatturapa 3.1.2](https://github.com/phax/ph-fatturapa/releases/tag/ph-fatturapa-3.1.2) | FatturaPA mit schemaorientierten Lese-/Schreib-APIs | Italienisches Format zusätzlich. Versionsbezogene Schemas sind von aktuell geltenden Austauschregeln zu unterscheiden. |
| [en16931-cii2ubl 4.0.3](https://github.com/phax/en16931-cii2ubl/releases/tag/en16931-cii2ubl-parent-pom-4.0.3) | EN16931:2017 CII → UBL 2.1; Syntaxbindung 2026 CII D25A → UBL 2.5 | Spezialisierte Konvertierung; kein Beleg für neue offizielle 2026-Geschäftsregelartefakte. |
| [en16931-ubl2cii 3.0.1](https://github.com/phax/en16931-ubl2cii/releases/tag/en16931-ubl2cii-parent-pom-3.0.1) | UBL Invoice/CreditNote → CII; Bindungen 2017 und 2026 | Gegenrichtung als eigene Bibliothek; Feldverluste und zulässige Quellprofile gezielt prüfen. |
| [en16931-basics 1.0.5](https://github.com/phax/en16931-basics/releases/tag/en16931-basics-1.0.5) | Editionserkennung, Code-Listen und gemeinsame Standardmetadaten | Grundlage ohne eigene Rechnungskonvertierung, Modellberechnung oder PDF-Verarbeitung. |
| [en16931-purifier 1.1.0](https://github.com/phax/en16931-purifier/releases/tag/en16931-purifier-parent-pom-1.1.0) | Entfernt Inhalte außerhalb des EN-Kerns aus UBL/CII; gleiche Ausgabesyntax | Bewusst reduzierende Verarbeitung, kein verlustfreier Import. |
| [en16931-update 0.9.0](https://github.com/phax/en16931-update/releases/tag/en16931-update-parent-pom-0.9.0) | Aktualisiert innerhalb derselben Syntax 2017 → 2026: UBL 2.1 → 2.5, CII D16B → D25A | Release vorhanden, obwohl README noch „not released yet“ sagt. XSD-Prüfung ist keine vollständige 2026-Schematron-Konformitätsprüfung; mehrdeutige Daten werden gemeldet. |
| [ebinterface-xrechnung-mapping](https://github.com/austriapro/ebinterface-xrechnung-mapping) | Konverter zwischen ebInterface und XRechnung, auch CII-Eingang dokumentiert | Österreich-/Deutschland-Brücke; eigene Integrations- und Regelpflege erforderlich. |
| [EeISI Mapper / eIGOR](https://github.com/AgID/EeISI-mapper) | UBL/CII/FatturaPA-Mapping, getrennte Validierungsstufen; Java 8, EUPL | Historischer dokumentierter Stand 4.5.0 von 2019; nicht als aktueller Regelkatalog behandeln. |
| [vgupta-git/en16931-ubl2cii](https://github.com/vgupta-git/en16931-ubl2cii) | Eigenständiger älterer UBL-2.1→CII-D16B-Konverter; Java 8+, Apache-2.0 | Nicht mit dem gleichnamigen phax-Projekt verwechseln; aktuelle Profile und Artefaktverfügbarkeit hier nicht bestätigt. |

### Validierung, Darstellung und hybride Dokumente

| Projekt / Basis | Dokumentierte Fähigkeiten | Abgleich und Grenze |
| --- | --- | --- |
| [phive 13.0.2 + phive-rules 5.1.2](https://github.com/phax/phive-rules/releases/tag/phive-rules-parent-pom-5.1.2) | Java-Prüfengine, umfangreiche nationale/Peppol-/PINT-Kataloge, strukturierte Ergebnisse und Berichtsmodule | Breiterer Regelkatalog als Paniolo. Engine und Regeln sind getrennt; Regelpakete haben eigene Herkunft, Lizenz und Gültigkeitsdaten. Keine Rechnungserzeugung oder Betragsberechnung. |
| [KoSIT Validator](https://github.com/itplr-kosit/validator) | Einbettbare XML-Prüfengine, XSD/Schematron-Szenarien, Berichte, CLI, HTTP-Daemon | XRechnung-Konfiguration separat. Gut für unabhängige Szenarioprüfung; kein Geschäftsmodell oder PDF-Erzeuger. |
| [VEFA Validator](https://github.com/anskaffelser/vefa-validator) | Einbettbare eProcurement-Validierung; eigene Regelkonfigurationen | Enthält selbst keine Dokumentregeln; aktueller Maven-Bezug laut README über GitHub Packages mit Anmeldung. Nicht mit dem gleichnamigen Drittanbieter-Fork gleichsetzen. |
| [Kaltblut 1.1.0](https://github.com/phax/kaltblut/releases/tag/kaltblut-parent-pom-1.1.0) | Hybrid-Erkennung, XML/Anhänge extrahieren, versionsbezogene Containerregeln bis ZUGFeRD 2.6, optional veraPDF | Empfangs-/Containerspezialist. XML-Geschäftsregeln und Erstellung ausdrücklich außerhalb des Ziels. Dokumentiert ebenfalls Ressourcenlimits; diese sind kein Paniolo-Alleinstellungsmerkmal. |
| [phlox 0.7.0](https://github.com/phax/phlox/releases/tag/phlox-parent-pom-0.7.0) | UBL/CII → Zwischenmodell → HTML/Text/PDF; Templates, fünf Sprachen, PDF/A-2/3, PDF/UA-1, Hybrid-CII-PDF | Mehr Templatefreiheit und zugängliche PDFs als Paniolos eingebautes Layout. Kein XML-Geschäftsregelvalidator und kein allgemeiner Rechnungs-XML-Writer. |
| [zugferd-to-peppol-bis 1.0.1](https://github.com/phax/zugferd-to-peppol-bis/releases/tag/zugferd-to-peppol-bis-parent-pom-1.0.1) | Hybrid-PDF → Peppol-UBL mit eingebettetem Original-PDF; passende CII-Dokumenttypen können CII bleiben | Zusammengesetzter Konvertierungsablauf, keine AS4-Übertragung. Ein beibehaltenes CII wird mit seinen ZUGFeRD-/XRechnung-Regeln geprüft, nicht mit UBL-Peppol-Regeln. |
| [peppol-bis-to-zugferd 1.0.0](https://github.com/phax/peppol-bis-to-zugferd/releases/tag/peppol-bis-to-zugferd-parent-pom-1.0.0) | Peppol-UBL → CII → gerendertes PDF/A-3 im XRECHNUNG-Profil, inklusive Anhängen | Fertige Gegenrichtung mit phlox und phive; kein Zugangspunkt und kein Nachweis verlustfreier Konvertierung aller Erweiterungen. |
| [Swiss QR Bill](https://github.com/manuelbl/SwissQRBill) | Schweizer QR-Zahlteil erzeugen/lesen, Daten prüfen, PDF/SVG/PNG; MIT | Zahlungsformat als Ergänzung; keine EN16931-/CII-/UBL-Rechnungsengine. |

### PDF-SDKs mit Java-API

Diese SDKs lösen vor allem PDF-Aufgaben. Das Einbetten von XML belegt weder die
fachliche Richtigkeit des XML noch einen vollständigen XRechnung-/Factur-X-Ablauf.
Allgemeine PDF/A-Konvertierung und digitale Signaturen sind getrennte Fähigkeiten.

| SDK / Primärquelle | Fähigkeiten | Betriebsform / Grenze |
| --- | --- | --- |
| [iText Core, optional pdfHTML](https://www.itextpdf.com/blog/technical-notes/creating-zugferd-itext) | PDF-Layout/-Bearbeitung, PDF/A, XML-Einbettung, Signaturen; HTML/CSS über Zusatzmodul | Lokal; AGPL-/kommerzielle Lizenzierung. Die alten archivierten pdfInvoice-/ZUGFeRD-Module nicht als aktuelle Rechnungsmodell-API von Core ausweisen. |
| [Aspose.PDF for Java](https://docs.aspose.com/pdf/java/working-with-zugferd/) | PDF-Verarbeitung, invoice-XML anhängen, nach PDF/A-3A konvertieren | Kommerziell, lokal. Kein durch dieses Java-Beispiel belegtes fachliches Rechnungsmodell oder EN-Regelwerk. |
| [DevExpress PDF Document API for Java](https://docs.devexpress.com/OfficeFileApiJava/406014/pdf-document-api/accessibility-and-compliance/generate-zugferd-compliant-invoices) | ZUGFeRD-XML anhängen, PDF-Erstellung/-Bearbeitung, PDF/A-/Zugänglichkeitsfunktionen | Kommerziell; Java-API belegt. Rechnungsdaten und XML müssen bereitgestellt werden. |
| [PDFlib / PDI / pCOS](https://www.pdflib.com/pdflib-cookbook/pdfa/zugferd2_invoice_pdfa3b/) | Java-Beispiele für PDF/A-3 mit ZUGFeRD, Layout/Import; XML-Extraktion über pCOS | Kommerzielle native Bibliothek mit Java-Bindings; Java-API bedeutet hier nicht reine JVM-Implementierung. |
| [Pdftools SDK](https://api-reference.pdf-tools.com/pdfsdk/1.10/javadoc/com/pdftools/pdfa/conversion/Converter.html) | PDF/A-Konvertierung, `addInvoiceXml` und zugehörige PDF-Funktionen | Kommerziell, native Engine mit Java-API. Keine durch diese API belegte EN16931-Modellberechnung. |
| [Lpdf Java SDK](https://github.com/lpdfio/lpdf-java) | Layout aus XML/Code, Datenbindung, PDF/A, PDF/UA, PDF/X, Factur-X/ZUGFeRD | Java 17+, JVM-Ausführung mit Endive; eigene Lpdf-Lizenz. Rechnungs-Geschäftsregeln und Modellparität nicht belegt. |
| [CIB ZUGFeRD SDK](https://elearning.cib.de/mod/book/tool/print/index.php?id=203) | Hybrid-PDF erkennen, XML extrahieren/einbetten; Java-Schnittstelle zur C-API | Herstellerdokumentation nennt Windows 32/64 Bit und ZUGFeRD bis 2.1. Aktueller Auslieferungs-/Versionsstand und 2.6-Unterstützung offen; kein bestätigter aktueller Vollersatz. |

### Übertragung, Dienste und Java-Clients

| Projekt | Was vorhanden ist | Abgrenzung zu Paniolo |
| --- | --- | --- |
| [phase4](https://github.com/phax/phase4) | Einbettbarer Java-AS4-Client und -Server, unter anderem Peppol; Apache-2.0 | Übertragung als zusätzliche Ebene. Rechnungsdatenmodell, Berechnung und fachliche Prüfung müssen ergänzt werden. |
| [Oxalis-NG](https://github.com/OxalisCommunity/oxalis-ng) | Java-Peppol-Zugangspunkt, sendende CLI und integrierbare API | Aktuelle Nachfolge des eingefrorenen [Oxalis](https://github.com/OxalisCommunity/oxalis). Kein Ersatz für Rechnungserzeugung und Layout. |
| [ksef-client-java (CIRFMF)](https://github.com/CIRFMF/ksef-client-java) | Offizieller KSeF-API-Client, Authentifizierung, Kryptografie, Requests/Antwortmodelle; SDK Java 11, Demo Java 21; MIT | Polnische Steuerplattform anbinden. Kein gemeinsamer UBL/CII-/Factur-X-Modellablauf; Netzwerkzugriff ist Teil der Aufgabe. |
| [InvoiceXML Java SDKs](https://www.invoicexml.com/docs/sdk) | Typisierte Java-Clients, Erstellung, Konvertierung, Validierung, Rendering, Extraktion im Dienst; deutsche und französische Pakete | Java 11+, HTTP-Dienst und Zugang erforderlich. Das [deutsche SDK](https://github.com/InvoiceXML/invoicexml-java-zugferd-xrechnung) ist keine lokale Rechnungsengine. |
| [Dokmatiq DocGen Java SDK](https://github.com/dokmatiq/docgen-sdks/tree/main/java) | Client für Dokumenterzeugung, E-Rechnungen und PDF-Werkzeuge der DocGen-API | Dienstverarbeitung; keine nachgewiesene lokale Java-Konvertierungs-/Validierungsengine. |
| [Kontelio Java SDK](https://github.com/Balmer-Systeme/kontelio-sdk/tree/main/java) | Java 17+-Client für Rechnungen/Kunden und XRechnung/ZUGFeRD der Kontelio-Plattform; Apache-2.0 für den Client | Verbindet ein Buchhaltungssystem. Client-Lizenz und API-Betrieb sind zu unterscheiden. |
| [easybill EN16931-/Peppol-Validatoren](https://github.com/easybill/en16931-validator) | Selbst betreibbare Java-/Docker-HTTP-Prüfdienste; [Peppol-Projekt](https://github.com/easybill/peppol-bis-billing-validator) separat | Im beschriebenen Angebot REST-Dienste, keine gleichwertige eingebettete Rechnungsbibliothek; kein Modell, keine PDF-Erstellung. |

### Legacy, Bausteine und ausgeschlossene Treffer

| Projekt | Einordnung |
| --- | --- |
| [Konik](https://github.com/konik-io/konik) | Offiziell EOL/archiviert, AGPL v3 oder später. ZUGFeRD-1-Modell, Validierung und PDF-Carriage; kein belegter aktueller Factur-X-/XRechnung-Ersatz. |
| [opendatalab-de/zugferd](https://github.com/opendatalab-de/zugferd) | Historische Java-Werkzeuge zum Lesen und Extrahieren; aktuelle Profile, Pflege und veröffentlichter Binärstand nicht bestätigt. |
| [java-en16931 / SMETOOLS](https://github.com/invinet/java-en16931) | Suchindex führt das Projekt, README-Abruf jedoch 404. Historisch relevant; derzeit nicht als verifiziert verfügbare Alternative zählen. |
| [Apache PDFBox](https://pdfbox.apache.org/), [Apache FOP](https://xmlgraphics.apache.org/fop/), [OpenPDF](https://github.com/LibrePDF/OpenPDF), [veraPDF](https://github.com/veraPDF/veraPDF-library) | Allgemeine PDF-Erstellung/-Verarbeitung bzw. PDF/A-Prüfung. Sinnvolle Bausteine; keine eigenständigen fachlichen E-Rechnungsbibliotheken. |
| [XRechnung Visualization](https://github.com/itplr-kosit/xrechnung-visualization) | Offizielle XSLT-Darstellung, mit Java-Prozessoren integrierbar; nicht als weiteres vollständiges Java-Rechnungsmodell zählen. |
| [ZUGFeRD/ZOX](https://github.com/ZUGFeRD/ZOX), [easy-erechnung](https://github.com/kyr0/easy-erechnung), einvoice-at | Protokoll-Prototyp bzw. Anwendungen/Plattformen. [einvoice-at](https://github.com/Stoicera/einvoice_at) ist eine selbst betreibbare Java-25-Plattform, keine gleichgesetzte Bibliotheks-API. |
| [en16931-data-extractor](https://github.com/svanteschubert/en16931-data-extractor) | Extrahiert Standard-/Syntaxbindungstabellen; kein Reader für eingehende Rechnungen. |
| [e-invoice-eu](https://github.com/gflohr/e-invoice-eu), [Appky/einvoice](https://github.com/Appky/einvoice), [horstoeko/zugferd](https://github.com/horstoeko/zugferd) | TypeScript beziehungsweise PHP; fallen trotz ähnlicher Features nicht unter Java-Bibliotheken. |

## Paniolo 1.6.0 gegenüber Mustangproject 2.27.0

Beide bieten Erstellung, Lesen, Validierung, Berechnung, XML/PDF, Order-X und Lieferscheine.
**Die früheren 24 zusätzlichen Mustang-Extraktionen waren Order-X-Dokumente; Paniolo
kann alle 24 ebenfalls extrahieren. Daraus besteht kein Extraktionsnachteil.** Diese
historische Nachprüfung beweist keine vollständige Order-X-EXTENDED-Feldparität und
ist keine neue Ausführung mit den jetzigen Releases. Die damaligen Messreihen und
Extraktionsabgrenzung bleiben im [Performancebericht](../performance-comparison.md).

Paniolo verbindet direkte UBL-/CII-Writer mit einem unveränderlichen Modell, getrennten
PDF-Abhängigkeiten, expliziten Importabweichungen und dem Browser-Viewer. Mustang
erlaubt die Weiterverwendung eigener Exportinterfaces, benötigt einen älteren Java-Zielstand
und kann neue ZUGFeRD-1-Dokumente schreiben. Der Paniolo-Adapter bleibt gegen 2.26.0
gebaut; 1.6.0 dokumentiert zusätzlich die Prüfung mit 2.27.0 und übernimmt dessen
proprietäre Kontonummern mit ausdrücklicher Verlustmeldung bei konkurrierender IBAN.

Die [Paniolo-Releaseänderungen](https://github.com/NaluKit/paniolo/blob/1.6.0/CHANGELOG.md)
umfassen auswählbare Factur-X-1.10-Regeln, effektive EXTENDED-Nettopreise, Import partieller
EXTENDED-Parteien ohne Postanschrift, feste automatische Modulnamen und Regel-IDs für
Schematron-Befunde ohne eigene ID. Der Default bleibt Factur-X 1.09.2 / ZUGFeRD 2.5.2.
ZUGFeRD 2.6 ist laut Paket ab 04.01.2027 wirksam. Die dokumentierte XSLT-Optimierung
großer Rechnungen stammt aus datierten Arbeitsplatzmessungen; sie ersetzt keinen neuen
Vergleich beider Releases.

Die [Mustang-Releaseänderungen](https://github.com/ZUGFeRD/mustangproject/releases/tag/core-2.27.0)
umfassen ebenfalls ZUGFeRD 2.6, eine neue CII-HTML-/PDF-Visualisierung, eine Option zum
Scheitern an Warnungen und mehrere Import-/Exportkorrekturen. Die frühere Lücke einer
HTML-Skripteinschleusung ist laut Release in 2.27.0 behoben; sie ist kein fortbestehender
Nachteil dieser Vergleichsversion. Nicht alle früher gemeldeten Mustang-Probleme dürfen
ungeprüft als aktuelle Paniolo-Vorteile übernommen werden.

Paniolo bleibt seinerseits begrenzt: kein AS4-Zugangspunkt, keine KSeF-/FatturaPA-/ebInterface-
Modellfamilie, kein freies PDF-Template und keine eingebaute PDF/UA-Erstellung; Order-X
EXTENDED nur mit dem dokumentierten COMFORT-Inhalt. Der veröffentlichte
[386-Dateien-Korpus](https://github.com/NaluKit/paniolo/blob/1.6.0/test-paniolo-invoice-corpus/README.md)
nennt 280 angenommene und 106 abgewiesene Dateien sowie **vier gültige, nicht importierbare
Dateien** (Steuerkategorie B und drei ZUGFeRD-1-COMFORT-Fälle ohne Positionssteuerblock).
Positionsanhänge in EXTENDED sind eine dokumentierte Fidelity-Ausnahme. Ein grüner
Regressionstest bedeutet hier, dass auch bekannte Grenzen korrekt dokumentiert bleiben.

## Release-Prozess und CI/CD

Paniolo hat die **deutlich umfangreicher dokumentierte und automatisierte Release-
Absicherung**. Mustang besitzt ebenfalls CI; die Aussage „Mustang hat keine CI/CD“ wäre
falsch. Der Unterschied liegt im sichtbaren Umfang der Prüfungen, Veröffentlichungsstufen
und dauerhaft mitgelieferten Nachweise.

| Kriterium | Paniolo | Mustangproject |
| --- | --- | --- |
| Build und Regressionen | Java 21/25, Maven verify mit öffentlichem Rechnungskorpus; separater Browserlauf | Im Tag 2.27.0: GitHub Actions mit Java 11 und Maven verify bei Push/PR |
| Release-Vorprüfung | Konsistenz-/Skriptprüfungen, Release-Probelauf, Abhängigkeitsprüfung mit Prüfung des Datenbankalters | Kein gleichwertiger Gate-Verbund im gelesenen einzelnen Workflow belegt |
| Veröffentlichung | Maven-Deployment, Signierung, GitHub-Release-Erzeugung und Sammlung der Nachweise im Workflow | Maven-Artefakte und GitHub-CLI-JAR verfügbar; keine gleichwertige GitHub-Deployment-Pipeline im Tag gefunden |
| Nachweise am Release | Modul-SBOMs, SHA-256, Dependency-Check, Test-Evidence, Build-Provenance | GitHub-Release 2.27.0 führt ein CLI-JAR; entsprechendes Nachweispaket dort nicht vorhanden |
| Reproduzierbarkeit | Zeitstempel-/Rebuild-Verfahren und Vergleich mit Central; Ausnahme für nicht byteidentische Javadoc-JARs offengelegt | Entsprechender automatisierter Bytevergleich in den gelesenen Quellen nicht belegt |
| Tatsächlicher Ablauf 1.6.0 | GitHub-Assets über erfolgreichen, manuell gestarteten Wiederherstellungsworkflow; Central-Abgleich und Attestierung als erfolgreiche Schritte sichtbar | Daraus keine Aussage über interne oder außerhalb GitHubs ausgeführte Release-Automation ableiten |

Quellen: [Paniolo Build & Deploy im Release-Tag](https://github.com/NaluKit/paniolo/blob/1.6.0/.github/workflows/build.yaml),
[Release-Assets-Lauf](https://github.com/NaluKit/paniolo/actions/runs/48811780197),
[Paniolo-Release mit Dateien](https://github.com/NaluKit/paniolo/releases/tag/1.6.0),
[Mustang-CI im Release-Tag](https://github.com/ZUGFeRD/mustangproject/blob/core-2.27.0/.github/workflows/maven.yml),
[Mustang-Release mit Dateien](https://github.com/ZUGFeRD/mustangproject/releases/tag/core-2.27.0).
Die Pipeline-Einordnung belegt Nachvollziehbarkeit und Automation, keine allgemeine
Fehlerfreiheit oder höhere Laufzeitgeschwindigkeit.

## Auswahl nach Anforderung und Vorgehen

| Anforderung | Besonders passende Kandidaten |
| --- | --- |
| Gesamtablauf, Java 21, unveränderliches Modell und explizite Importabweichungen | Paniolo; reale Dokumente und Verlustberichte vor einer Migration prüfen |
| Bestehende Exportinterfaces, Java-11-Ziel oder neue ZUGFeRD-1-Ausgabe | Mustangproject |
| Semantisches BT/BG-JSON als dauerhaftes Rechnungsformat, Java 17 | ESJ; dessen Validitätsstufen und ergänzende native Regeln berücksichtigen |
| Weitere Rechnungskomplettbibliothek auf Java 23 | invoice4j; konkrete Profile und Feldabbildungen prüfen |
| Schlankes XML, insbesondere KSeF FA(3) | Imixs; für UBL-Ausgabe oder PDF weitere Komponenten |
| Exakte Durchgabe extern berechneter CII-Beträge | Gallop plus unabhängiger Validator |
| Breite Länderformate, UBL-Versionen oder nationale Regeln | ph-ubl/ph-cii, Länderformatbibliotheken, phive/phive-rules |
| Empfang hybrider Dokumente und Containerprüfung | Kaltblut plus XML-Geschäftsregelvalidator |
| Freie Darstellungstemplates, PDF/A-3a oder PDF/UA | phlox oder geeignetes allgemeines PDF-SDK |
| Peppol-Zugangspunkt bzw. KSeF-Übermittlung | phase4/Oxalis-NG bzw. ksef-client-java zusätzlich zur Rechnungsbibliothek |
| Verarbeitung als externer Dienst | InvoiceXML, Dokmatiq oder Kontelio; Netzabhängigkeit und Dienstumfang separat bewerten |

Gesucht wurde über GitHub nach Java-Projekten zu ZUGFeRD, XRechnung und EN16931, über
die Projektverweise des bestehenden Vergleichs sowie über Herstellerquellen zu Java-SDKs.
Suchtreffer wurden an README, POM/Build, Release und offiziellen Java-APIs abgeglichen.
Der Quellenstand ist datiert; spätere Default-Branch-Änderungen sind keine rückwirkend
bestätigten Release-Funktionen. Für eine belastbare Produktauswahl folgt auf diesen
Funktionsabgleich eine Probe mit identischen Rechnungen, festen Regeln, identischen
Prüfoptionen und einer Prüfung erhaltener Felder zusätzlich zum Gültigkeitsurteil.
