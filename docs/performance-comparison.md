# Performance comparison: Paniolo and Mustangproject

**Current results: Paniolo 3.0.1 / Mustangproject 2.27.0, 31 December 2026, afternoon repeat.**
Earlier runs and versions are grouped under [Historical studies](#historical-studies).

## Repeat study: Paniolo 3.0.1 and Mustangproject 2.27.0 (31 December 2026, afternoon)

**Complete repeat of both official releases on 31 December 2026 (afternoon).** Measurement window: 2026-12-31T14:05:25.441771+01:00 to 2026-12-31T14:48:40.625010+01:00 (Europe/Berlin). No earlier execution time is labelled as a fresh result. [Paniolo 3.0.1](https://github.com/NaluKit/paniolo/releases/tag/3.0.1) is compared with [Mustangproject 2.27.0](https://github.com/ZUGFeRD/mustangproject/releases/tag/core-2.27.0), the exact same frozen releases as in the first run that day. Release metadata retain their original retrieval dates.

Paniolo has a lower time mean in **14/15** task/size cells and lower allocated heap in **15/15**. At 100 lines, XML validation including an XML report takes **10.286 ms/op** against Mustang **79.631 ms/op**.

Eight own instances, 512 MiB: **4,189.3 / 830.9 validations/s** (Paniolo / Mustang). **36/36** load phases complete without execution errors; failed or partial phases, if any, remain in the tables and CSVs.

### Configuration and fixed inputs

The existing release protocol is retained: five native tasks, 1/100/1,000 positions, separate classpaths, two independent forks in alternating engine order, three warmup and five measurement intervals of 1 s, one thread and 512 MiB heap. The main tasks and the reference extraction add up to 72 new measurement JVMs. All seven native Java drivers are byte-identical to the 3.0.0 study; compilation-only adaptations inherited for Mustang do not change the measured methods.

The 2,423 source files, 608 PDF candidates, 2,076 XML IDs/hashes and the exact bytes/order of all 24 load documents are fixed. Earlier extracted XMLs remain explicit fixtures under `frozen-embedded-xml/`; fresh PDF extraction does not remove refused documents from the XML or load workload.

Paniolo uses Factur-X 1.10.0 / ZUGFeRD 2.6 natively. The additional `calculationCheck` and `en16931Check` remain off, as does Mustang's optional arithmetic check. Each engine uses its own shipped rule scope. All 13 Paniolo rule payloads are byte-identical to 3.0.0. Paniolo 3.0.1 retains document digests and resource/security checks, and corrects payment-term reading and two namespace-dependent rule expressions at compilation time. Identical packaged payloads do not imply identical effective validation behavior. The optional `strictPdfTemplates` remains at its default.

Only the two large Paniolo JVMs raise `paniolo.xml.maxBytes` to 268435456 (256 MiB); their maximum heap is 12 GiB, initial heap 512 MiB, total process deadline 300 s. Both source documents exceed the 20 MiB XML default. Separate default-limit controls verify their refusal, including STRICT/LENIENT reads; this is a policy refusal, not an invoice validity verdict or a speed gain. Other protection limits stay active.

### Time and allocation

Smaller is better. M/P = Mustang time / Paniolo time. KiB/op is newly allocated heap, not retained heap or RSS. XML validation includes XML report serialization. PDF embedding includes XML generation plus embedding into the same prepared PDF/A template, without layout rendering or file I/O. Extraction in the primary table uses identical frozen reference PDF bytes; measurements of each library's own output container remain supplementary.

| Task | Lines | Paniolo 3.0.1 ms/op | Mustang 2.27.0 ms/op | M/P | Paniolo KiB/op | Mustang KiB/op |
| --- | --- | --- | --- | --- | --- | --- |
| CII import | 1 | 0.101 | 1.567 | 15.49 | 337.0 | 16,451.5 |
| CII import | 100 | 1.167 | 21.999 | 18.85 | 3,758.9 | 29,137.9 |
| CII import | 1000 | 10.930 | 207.520 | 18.99 | 34,762.3 | 153,161.6 |
| CII generation | 1 | 0.049 | 0.077 | 1.59 | 185.9 | 207.3 |
| CII generation | 100 | 0.590 | 1.094 | 1.86 | 2,215.8 | 3,637.5 |
| CII generation | 1000 | 5.661 | 10.594 | 1.87 | 19,805.3 | 35,832.9 |
| XML validation + XML report | 1 | 0.606 | 6.933 | 11.44 | 1,511.7 | 15,619.2 |
| XML validation + XML report | 100 | 10.286 | 79.631 | 7.74 | 19,746.6 | 205,430.0 |
| XML validation + XML report | 1000 | 96.723 | 997.113 | 10.31 | 181,148.3 | 2,090,049.4 |
| XML from PDF | 1 | 0.167 | 0.158 | 0.95 | 442.8 | 541.5 |
| XML from PDF | 100 | 0.239 | 0.731 | 3.06 | 1,391.6 | 2,817.8 |
| XML from PDF | 1000 | 0.933 | 5.906 | 6.33 | 9,114.9 | 21,668.5 |
| XML + PDF embedding | 1 | 0.297 | 0.603 | 2.03 | 917.1 | 1,640.2 |
| XML + PDF embedding | 100 | 1.352 | 2.200 | 1.63 | 3,403.1 | 5,413.7 |
| XML + PDF embedding | 1000 | 11.015 | 16.277 | 1.48 | 25,213.4 | 40,673.1 |

These are means of two independent forks. Complete fork means/ranges are retained in the CSVs and raw JMH JSON. Small differences are descriptive, not a statistical non-regression guarantee.

### Repeatability: the same releases, earlier versus afternoon run

The first run used these exact same release JARs, drivers and inputs from 2026-12-31T12:40:39.900636+01:00 to 2026-12-31T13:24:07.287929+01:00. Positive time changes mean slower execution; positive throughput changes mean more completed operations per second.

| Task, 100 lines | Paniolo first ms | Paniolo repeat ms | Time change % | Mustang first ms | Mustang repeat ms | Time change % |
| --- | --- | --- | --- | --- | --- | --- |
| CII import | 1.308 | 1.167 | -10.81 | 22.173 | 21.999 | -0.78 |
| CII generation | 0.604 | 0.590 | -2.35 | 1.110 | 1.094 | -1.44 |
| Validation + report | 10.649 | 10.286 | -3.41 | 81.317 | 79.631 | -2.07 |
| Frozen PDF extraction | 0.254 | 0.239 | -5.92 | 0.749 | 0.731 | -2.38 |
| XML + PDF embedding | 1.405 | 1.352 | -3.73 | 2.338 | 2.200 | -5.93 |

| Eight own instances, 512 MiB | Engine | First ops/s | Repeat ops/s | Throughput change % |
| --- | --- | --- | --- | --- |
| pipeline | Mustang | 598.1 | 525.7 | -12.10 |
| pipeline | Paniolo | 3,407.1 | 3,546.8 | 4.10 |
| validate | Mustang | 772.8 | 830.9 | 7.53 |
| validate | Paniolo | 4,066.1 | 4,189.3 | 3.03 |

The listed corpus/extraction observations change in 0 values across 0 engine/document observations. Missing or inapplicable fields are counted separately (2892 comparisons: 2892 absent on both sides, 0 absent on only one side); they are not equality evidence. Timeouts remain incomplete observations. Both engines have unchanged binaries: differences between these runs reflect run-to-run conditions, including JIT, GC and host activity, rather than a code change. Two forks on a shared workstation do not establish statistical equivalence or isolate a particular cause.

All 15 cells per engine, allocation and fork ranges: [same-version JMH comparison](performance-comparison/repeat-2026-12-31-3.0.1-jmh.csv). All load configurations: [load comparison](performance-comparison/repeat-2026-12-31-3.0.1-load.csv). Complete large-process outcomes: [large-invoice comparison](performance-comparison/repeat-2026-12-31-3.0.1-large.csv).

Observed host load (one-minute average), first versus repeat min/median/max: 4.04 / 10.40 / 22.09 versus 4.24 / 14.31 / 69.53. At 14:20:30, during the first eight-worker Mustang pipeline stage, the load peaked at 69.53 while sampled Spotlight indexing and file-provider processes used 171.0% and 110.1% CPU, alongside the benchmark JVM. This is recorded concurrent activity, not an isolated cause or a quantified penalty. Host load also includes the benchmark itself.


### Historical baseline: 3.0.0 versus 3.0.1

| Task, 100 lines | Paniolo 3.0.0, 26 Dec ms | Paniolo 3.0.1, 31 Dec ms | Paniolo change % | Mustang, 26 Dec ms | Mustang, 31 Dec ms |
| --- | --- | --- | --- | --- | --- |
| CII import | 1.140 | 1.167 | 2.41 | 21.630 | 21.999 |
| CII generation | 0.584 | 0.590 | 0.96 | 1.060 | 1.094 |
| XML validation + XML report | 10.408 | 10.286 | -1.18 | 77.370 | 79.631 |
| XML from PDF | 0.239 | 0.239 | 0.00 | 0.753 | 0.731 |
| XML + PDF embedding | 1.341 | 1.352 | 0.82 | 2.156 | 2.200 |

The dated release comparison is context only. A shared workstation and changes in the unchanged Mustang measurements prevent attributing cross-date differences entirely to Paniolo code changes.

### Parallel load

A fixed mix of 24 invoices, five seconds warmup and a requested 20 s measurement per JVM, two repeats per configuration. Pipeline = STRICT read → CII generation → validation including XML report. Throughput divides successful operations by actual elapsed time, including completion of started operations. P95/P99 come from merged histograms with about 2% resolution. Separate instances per worker are the matched comparison; a shared Paniolo facade is supplementary. Peak RSS includes warmup and native memory.

| Task | Workers | Heap MiB | Instance mode | Engine | Successful repeats | ops/s | P95 ms | P99 ms | Peak RSS MiB |
| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |
| pipeline | 1 | 512 | per-thread | Mustang | 2/2 | 104.9 | 22.11 | 24.90 | 715.7 |
| pipeline | 1 | 512 | per-thread | Paniolo | 2/2 | 510.3 | 7.15 | 7.74 | 715.8 |
| pipeline | 4 | 512 | per-thread | Mustang | 2/2 | 352.5 | 27.49 | 32.21 | 816.9 |
| pipeline | 4 | 512 | per-thread | Paniolo | 2/2 | 1,848.1 | 7.89 | 8.72 | 718.0 |
| pipeline | 8 | 512 | per-thread | Mustang | 2/2 | 525.7 | 37.74 | 48.82 | 815.6 |
| pipeline | 8 | 2048 | per-thread | Mustang | 2/2 | 605.6 | 31.58 | 42.50 | 1,774.7 |
| pipeline | 8 | 512 | per-thread | Paniolo | 2/2 | 3,546.8 | 8.38 | 9.07 | 747.0 |
| pipeline | 8 | 512 | shared | Paniolo | 2/2 | 3,577.1 | 8.21 | 9.07 | 774.3 |
| pipeline | 8 | 2048 | per-thread | Paniolo | 2/2 | 3,568.6 | 8.21 | 9.07 | 1,097.1 |
| validate | 1 | 512 | per-thread | Mustang | 2/2 | 141.0 | 17.43 | 18.87 | 720.6 |
| validate | 1 | 512 | per-thread | Paniolo | 2/2 | 614.3 | 6.22 | 7.15 | 686.6 |
| validate | 4 | 512 | per-thread | Mustang | 2/2 | 487.5 | 20.42 | 25.39 | 776.6 |
| validate | 4 | 512 | per-thread | Paniolo | 2/2 | 2,180.0 | 7.01 | 8.05 | 687.4 |
| validate | 8 | 512 | per-thread | Mustang | 2/2 | 830.9 | 22.55 | 32.21 | 811.9 |
| validate | 8 | 2048 | per-thread | Mustang | 2/2 | 833.8 | 23.93 | 32.21 | 1,589.6 |
| validate | 8 | 512 | per-thread | Paniolo | 2/2 | 4,189.3 | 7.44 | 8.38 | 735.8 |
| validate | 8 | 512 | shared | Paniolo | 2/2 | 4,144.8 | 7.44 | 8.55 | 728.5 |
| validate | 8 | 2048 | per-thread | Paniolo | 2/2 | 4,189.0 | 7.44 | 8.55 | 1,158.3 |

![Eight-worker capacity and resident process memory](performance-comparison/3.0.1-8-worker-capacity.svg)

### Corpus, resource policies and large invoices

| Observation | Paniolo 3.0.1 | Mustang 2.27.0 |
| --- | --- | --- |
| xml_documents | 2076 | 2076 |
| invoice_candidates | 2052 | 2052 |
| noninvoice_controls | 24 | 24 |
| valid | 980 | 993 |
| invalid | 1066 | 1058 |
| without_verdict | 6 | 1 |
| strict | 1399 | 1683 |
| lenient | 1912 | 2037 |
| written | 1654 | 2035 |
| roundtrip_valid | 1244 | 786 |
| timeouts | 0 | 2 |
| invoice_extracted | 404 | 408 |
| extracted | 404 | 432 |
| Order-X via supported API | 24 | 24 |
| PDFs via any supported API | 428 | 432 |

API `valid=false`, policy refusal and failure to observe a verdict are distinct. Acceptance counters are not a quality ranking; shared core facts are not proof of full model fidelity. 24 Order-X PDFs are handled with the order-specific Paniolo extraction API; all 24 XML results equal the fresh Mustang extractions. Counts above retain the invoice API observations separately.

Against 3.0.0, nine selected Paniolo observations differ in **0 values across 0 documents**. Missing observations are recorded separately. Fresh PDF extraction loses 0 acceptances, gains 0 and changes 0 accepted XML hashes. These selected observations do not cover every field or adapter behavior.

Both normal corpora are additionally repeated with matched 2 GiB heaps to distinguish bounded-JVM pressure from isolated document behavior. The following table counts 2,050 normal invoice candidates per engine; the 24 Order-X controls are excluded from these invoice counters:

| Engine | Documents | Valid | API valid=false | Validation errors | OOM | Written | Valid output |
| --- | --- | --- | --- | --- | --- | --- | --- |
| Paniolo | 2050 | 978 | 1066 | 6 | 0 | 1652 | 1242 |
| Mustang | 2050 | 992 | 1058 | 0 | 0 | 2034 | 786 |

| Document | MiB | Engine | Original valid | STRICT read | Written | Output valid | Controller s | OS real s | Last result |
| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |
| DOC-708e3f478bf5aad1557afd55 | 58.29 | Paniolo | True | True | True | True | 21.564 | 21.200 | output valid |
| DOC-708e3f478bf5aad1557afd55 | 58.29 | Mustang | None | None | None | None | 300.206 | – | timeout: validate |
| DOC-f213a95021d373395efc4223 | 24.50 | Paniolo | True | True | True | True | 9.759 | 9.290 | output valid |
| DOC-f213a95021d373395efc4223 | 24.50 | Mustang | True | True | True | None | 300.276 | – | timeout: roundtrip_validate |

| Document | Engine | Validate original ms | STRICT ms | Write ms | Validate output ms |
| --- | --- | --- | --- | --- | --- |
| DOC-708e3f478bf5aad1557afd55 | Paniolo | 9,124.520 | 821.526 | 864.478 | 9,438.244 |
| DOC-708e3f478bf5aad1557afd55 | Mustang | – | – | – | – |
| DOC-f213a95021d373395efc4223 | Paniolo | 4,170.131 | 398.127 | 337.731 | 3,882.066 |
| DOC-f213a95021d373395efc4223 | Mustang | 181,209.396 | 6,756.506 | 646.322 | – |

The large-invoice duration is controller wall time for the complete JVM, not just validation. The native driver also performs LENIENT reading, report/hash calculation and writes outputs; listed native phase times do not sum to total wall time. OS process time is separate. A 300 s timeout is an incomplete observation of the indicated operation, not a completed invalidity judgment. Polling is every 500 ms.

The post-measurement native evidence inventory identifies 0 policy-observation groups and 0 operation-rejection groups; 0 successful extraction hashes have no frozen XML match. Original native reports are inspected where present. Output validation reports are not archived by the unchanged driver, so negative output verdicts cannot all be classified after the fact.

### Additional controls and environment

Fresh controls cover generated XML/PDF samples, both cross-validators, arithmetic checks, PDF/A, the historical issue/contact/credit-note probes, Order-X and F01. They supplement the timing tasks; they are not a new complete issue inventory or a full adapter fidelity audit. Two further Paniolo cache/GC runs use eight own instances and 60 s measurement, with JFR outside the main timing sequence:

| Run | Creations initial/before/after | Cache before/after | GC pause % | Full GC |
| --- | --- | --- | --- | --- |
| cache-validate-8-Paniolo-1 | 0/5/5 | 5/5 | 3.618 | 0 |
| cache-validate-8-Paniolo-2 | 0/5/5 | 5/5 | 3.658 | 0 |

Cache counters observe actual shared-cache creations, capacity 8 and compilation limit 1. No JFR data loss is accepted. These diagnostic values do not replace the main load results.

Published release CI evidence is independently hashed and recounted; this is not a fresh local Maven reactor test run:

| Published CI job | Tests | Failures | Errors | Skipped |
| --- | --- | --- | --- | --- |
| test-reports-jdk21 | 2250 | 0 | 0 | 5 |
| test-reports-jdk25 | 2250 | 0 | 0 | 5 |
| visualizer-browser-reports | 80 | 0 | 0 | 0 |

Release/CI commit `d3b71ee9e4289f97eb56238e4a5627f5a570f22f`, CI run `52954072397`, 827 inner files verified. Workflow jobs that were skipped are retained in the archived job metadata.

```text
macOS-27.3.1-arm64-arm-64bit
hw.model: Mac16,9
hw.memsize: 137438953472
hw.ncpu: 16
machdep.cpu.brand_string: Apple M4 Max
Picked up JAVA_TOOL_OPTIONS: -Duser.language=en
openjdk version "21.0.12.1" 2026-08-18 LTS
OpenJDK Runtime Environment Temurin-21.0.12.1+1 (build 21.0.12.1+1-LTS)
OpenJDK 64-Bit Server VM Temurin-21.0.12.1+1 (build 21.0.12.1+1-LTS, mixed mode, sharing)
JAVA_TOOL_OPTIONS=-Duser.language=en
```

Observed one-minute host load min/median/max: 4.24 / 14.31 / 69.53. The workstation was not isolated; process observations and complete commands are archived.

### Data and reproduction

[`3.0.1-jmh-results.csv`](performance-comparison/3.0.1-jmh-results.csv), [`3.0.1-load-results.csv`](performance-comparison/3.0.1-load-results.csv), [`3.0.1-large-invoices.csv`](performance-comparison/3.0.1-large-invoices.csv), [`3.0.1-corpus-summary.csv`](performance-comparison/3.0.1-corpus-summary.csv), [`3.0.1-release-comparison.csv`](performance-comparison/3.0.1-release-comparison.csv), [`3.0.1-corpus-changes.csv`](performance-comparison/3.0.1-corpus-changes.csv). Earlier values are preserved. The first 3.0.1 study links to its byte-identical CSVs and figures in `performance-comparison/2026-12-31-first-run/`; the canonical 3.0.1 files contain this repeat. Older version files and study bodies are unchanged.

The complete external run archive `Leistungsvergleich-2026-12-31-1405-3.0.1-2.27.0-repeat` contains frozen JARs/input bytes, raw outputs, native reports, commands/resources, CI evidence, independent acceptance checks and `tools/repeat301.py`. Repeat into a fresh path with no whitespace; the helper verifies the manifest and never updates product documentation. The archive has an additional locally hash-verified iCloud copy; transfer to another Mac is not claimed.

Paniolo CLI SHA256: `1a17fb6d11d8dd1d7355426899d9753c767f91b3681f988528b1abb015b0d792`; Mustang CLI SHA256: `731ec37f62048202ca28b0d05c4e66ec96363acd547ae0c39fec1d979a83bb70`.

## Historical studies

The current comparison is Paniolo 3.0.1 / Mustangproject 2.27.0 above. The following
studies retain their original versions, dates, settings and measurements.

<details>
<summary>Show the first 3.0.1 run and earlier release/SNAPSHOT studies</summary>

## Release study: Paniolo 3.0.1 and Mustangproject 2.27.0 (31 December 2026)

**Both official releases were measured anew on 31 December 2026.** Measurement window: 2026-12-31T12:40:39.900636+01:00 to 2026-12-31T13:24:07.287929+01:00 (Europe/Berlin). No earlier execution time is labelled as a fresh result. [Paniolo 3.0.1](https://github.com/NaluKit/paniolo/releases/tag/3.0.1) is compared with [Mustangproject 2.27.0](https://github.com/ZUGFeRD/mustangproject/releases/tag/core-2.27.0), the latest Mustang release checked for this study.

Paniolo has a lower time mean in **14/15** task/size cells and lower allocated heap in **15/15**. At 100 lines, XML validation including an XML report takes **10.649 ms/op** against Mustang **81.317 ms/op**.

Eight own instances, 512 MiB: **4,066.1 / 772.8 validations/s** (Paniolo / Mustang). **36/36** load phases complete without execution errors; failed or partial phases, if any, remain in the tables and CSVs.

### Configuration and fixed inputs

The existing release protocol is retained: five native tasks, 1/100/1,000 positions, separate classpaths, two independent forks in alternating engine order, three warmup and five measurement intervals of 1 s, one thread and 512 MiB heap. The main tasks and the reference extraction add up to 72 new measurement JVMs. All seven native Java drivers are byte-identical to the 3.0.0 study; compilation-only adaptations inherited for Mustang do not change the measured methods.

The 2,423 source files, 608 PDF candidates, 2,076 XML IDs/hashes and the exact bytes/order of all 24 load documents are fixed. Earlier extracted XMLs remain explicit fixtures under `frozen-embedded-xml/`; fresh PDF extraction does not remove refused documents from the XML or load workload.

Paniolo uses Factur-X 1.10.0 / ZUGFeRD 2.6 natively. The additional `calculationCheck` and `en16931Check` remain off, as does Mustang's optional arithmetic check. Each engine uses its own shipped rule scope. All 13 Paniolo rule payloads are byte-identical to 3.0.0. Paniolo 3.0.1 retains document digests and resource/security checks, and corrects payment-term reading and two namespace-dependent rule expressions at compilation time. Identical packaged payloads do not imply identical effective validation behavior. The optional `strictPdfTemplates` remains at its default.

Only the two large Paniolo JVMs raise `paniolo.xml.maxBytes` to 268435456 (256 MiB); their maximum heap is 12 GiB, initial heap 512 MiB, total process deadline 300 s. Both source documents exceed the 20 MiB XML default. Separate default-limit controls verify their refusal, including STRICT/LENIENT reads; this is a policy refusal, not an invoice validity verdict or a speed gain. Other protection limits stay active.

### Time and allocation

Smaller is better. M/P = Mustang time / Paniolo time. KiB/op is newly allocated heap, not retained heap or RSS. XML validation includes XML report serialization. PDF embedding includes XML generation plus embedding into the same prepared PDF/A template, without layout rendering or file I/O. Extraction in the primary table uses identical frozen reference PDF bytes; measurements of each library's own output container remain supplementary.

| Task | Lines | Paniolo 3.0.1 ms/op | Mustang 2.27.0 ms/op | M/P | Paniolo KiB/op | Mustang KiB/op |
| --- | --- | --- | --- | --- | --- | --- |
| CII import | 1 | 0.106 | 1.620 | 15.23 | 337.0 | 16,451.3 |
| CII import | 100 | 1.308 | 22.173 | 16.95 | 3,758.9 | 29,137.8 |
| CII import | 1000 | 12.381 | 213.247 | 17.22 | 34,762.4 | 153,098.5 |
| CII generation | 1 | 0.049 | 0.078 | 1.58 | 185.8 | 207.3 |
| CII generation | 100 | 0.604 | 1.110 | 1.84 | 2,235.6 | 3,608.1 |
| CII generation | 1000 | 5.655 | 10.875 | 1.92 | 19,593.3 | 36,047.7 |
| XML validation + XML report | 1 | 0.760 | 7.116 | 9.37 | 1,505.9 | 15,615.4 |
| XML validation + XML report | 100 | 10.649 | 81.317 | 7.64 | 19,747.6 | 205,425.5 |
| XML validation + XML report | 1000 | 98.139 | 1,012.640 | 10.32 | 182,110.8 | 2,089,822.0 |
| XML from PDF | 1 | 0.174 | 0.160 | 0.92 | 442.7 | 541.5 |
| XML from PDF | 100 | 0.254 | 0.749 | 2.95 | 1,391.5 | 2,817.8 |
| XML from PDF | 1000 | 0.991 | 6.184 | 6.24 | 9,115.0 | 21,668.5 |
| XML + PDF embedding | 1 | 0.325 | 0.620 | 1.91 | 919.5 | 1,638.8 |
| XML + PDF embedding | 100 | 1.405 | 2.338 | 1.66 | 3,412.1 | 5,408.9 |
| XML + PDF embedding | 1000 | 11.126 | 16.875 | 1.52 | 25,313.1 | 40,872.0 |

These are means of two independent forks. Complete fork means/ranges are retained in the CSVs and raw JMH JSON. Small differences are descriptive, not a statistical non-regression guarantee.

### Historical baseline: 3.0.0 versus 3.0.1

| Task, 100 lines | Paniolo 3.0.0, 26 Dec ms | Paniolo 3.0.1, 31 Dec ms | Paniolo change % | Mustang, 26 Dec ms | Mustang, 31 Dec ms |
| --- | --- | --- | --- | --- | --- |
| CII import | 1.140 | 1.308 | 14.83 | 21.630 | 22.173 |
| CII generation | 0.584 | 0.604 | 3.40 | 1.060 | 1.110 |
| XML validation + XML report | 10.408 | 10.649 | 2.31 | 77.370 | 81.317 |
| XML from PDF | 0.239 | 0.254 | 6.29 | 0.753 | 0.749 |
| XML + PDF embedding | 1.341 | 1.405 | 4.72 | 2.156 | 2.338 |

The dated release comparison is context only. A shared workstation and changes in the unchanged Mustang measurements prevent attributing cross-date differences entirely to Paniolo code changes.

### Parallel load

A fixed mix of 24 invoices, five seconds warmup and a requested 20 s measurement per JVM, two repeats per configuration. Pipeline = STRICT read → CII generation → validation including XML report. Throughput divides successful operations by actual elapsed time, including completion of started operations. P95/P99 come from merged histograms with about 2% resolution. Separate instances per worker are the matched comparison; a shared Paniolo facade is supplementary. Peak RSS includes warmup and native memory.

| Task | Workers | Heap MiB | Instance mode | Engine | Successful repeats | ops/s | P95 ms | P99 ms | Peak RSS MiB |
| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |
| pipeline | 1 | 512 | per-thread | Mustang | 2/2 | 96.7 | 23.46 | 26.42 | 716.9 |
| pipeline | 1 | 512 | per-thread | Paniolo | 2/2 | 468.7 | 7.59 | 8.38 | 719.1 |
| pipeline | 4 | 512 | per-thread | Mustang | 2/2 | 344.0 | 26.95 | 37.74 | 845.3 |
| pipeline | 4 | 512 | per-thread | Paniolo | 2/2 | 1,809.5 | 8.05 | 8.89 | 732.5 |
| pipeline | 8 | 512 | per-thread | Mustang | 2/2 | 598.1 | 30.96 | 40.85 | 819.0 |
| pipeline | 8 | 2048 | per-thread | Mustang | 2/2 | 574.0 | 32.85 | 44.21 | 1,612.7 |
| pipeline | 8 | 512 | per-thread | Paniolo | 2/2 | 3,407.1 | 8.72 | 9.62 | 748.7 |
| pipeline | 8 | 512 | shared | Paniolo | 2/2 | 3,410.5 | 8.72 | 9.62 | 739.0 |
| pipeline | 8 | 2048 | per-thread | Paniolo | 2/2 | 3,218.1 | 8.55 | 10.42 | 916.6 |
| validate | 1 | 512 | per-thread | Mustang | 2/2 | 129.3 | 18.50 | 19.63 | 722.4 |
| validate | 1 | 512 | per-thread | Paniolo | 2/2 | 542.9 | 6.87 | 7.89 | 677.8 |
| validate | 4 | 512 | per-thread | Mustang | 2/2 | 467.9 | 21.67 | 25.90 | 774.2 |
| validate | 4 | 512 | per-thread | Paniolo | 2/2 | 2,150.3 | 7.15 | 8.21 | 731.5 |
| validate | 8 | 512 | per-thread | Mustang | 2/2 | 772.8 | 24.90 | 34.86 | 841.2 |
| validate | 8 | 2048 | per-thread | Mustang | 2/2 | 818.6 | 23.46 | 32.85 | 1,591.7 |
| validate | 8 | 512 | per-thread | Paniolo | 2/2 | 4,066.1 | 7.74 | 8.89 | 746.4 |
| validate | 8 | 512 | shared | Paniolo | 2/2 | 4,040.4 | 7.59 | 8.72 | 760.9 |
| validate | 8 | 2048 | per-thread | Paniolo | 2/2 | 3,977.1 | 7.74 | 8.89 | 868.5 |

![Eight-worker capacity and resident process memory](performance-comparison/2026-12-31-first-run/3.0.1-8-worker-capacity.svg)

### Corpus, resource policies and large invoices

| Observation | Paniolo 3.0.1 | Mustang 2.27.0 |
| --- | --- | --- |
| xml_documents | 2076 | 2076 |
| invoice_candidates | 2052 | 2052 |
| noninvoice_controls | 24 | 24 |
| valid | 980 | 993 |
| invalid | 1066 | 1058 |
| without_verdict | 6 | 1 |
| strict | 1399 | 1683 |
| lenient | 1912 | 2037 |
| written | 1654 | 2035 |
| roundtrip_valid | 1244 | 786 |
| timeouts | 0 | 2 |
| invoice_extracted | 404 | 408 |
| extracted | 404 | 432 |
| Order-X via supported API | 24 | 24 |
| PDFs via any supported API | 428 | 432 |

API `valid=false`, policy refusal and failure to observe a verdict are distinct. Acceptance counters are not a quality ranking; shared core facts are not proof of full model fidelity. 24 Order-X PDFs are handled with the order-specific Paniolo extraction API; all 24 XML results equal the fresh Mustang extractions. Counts above retain the invoice API observations separately.

Against 3.0.0, nine selected Paniolo observations differ in **0 values across 0 documents**. Missing observations are recorded separately. Fresh PDF extraction loses 0 acceptances, gains 0 and changes 0 accepted XML hashes. These selected observations do not cover every field or adapter behavior.

Both normal corpora are additionally repeated with matched 2 GiB heaps to distinguish bounded-JVM pressure from isolated document behavior:

| Engine | Documents | Valid | API valid=false | Validation errors | OOM | Written | Valid output |
| --- | --- | --- | --- | --- | --- | --- | --- |
| Paniolo | 2050 | 978 | 1066 | 6 | 0 | 1652 | 1242 |
| Mustang | 2050 | 992 | 1058 | 0 | 0 | 2034 | 786 |

| Document | MiB | Engine | Original valid | STRICT read | Written | Output valid | Controller s | OS real s | Last result |
| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |
| DOC-708e3f478bf5aad1557afd55 | 58.29 | Paniolo | True | True | True | True | 20.863 | 20.460 | output valid |
| DOC-708e3f478bf5aad1557afd55 | 58.29 | Mustang | None | None | None | None | 300.044 | – | timeout: validate |
| DOC-f213a95021d373395efc4223 | 24.50 | Paniolo | True | True | True | True | 10.183 | 9.720 | output valid |
| DOC-f213a95021d373395efc4223 | 24.50 | Mustang | True | True | True | None | 300.074 | – | timeout: roundtrip_validate |

| Document | Engine | Validate original ms | STRICT ms | Write ms | Validate output ms |
| --- | --- | --- | --- | --- | --- |
| DOC-708e3f478bf5aad1557afd55 | Paniolo | 8,783.610 | 805.250 | 697.470 | 9,224.364 |
| DOC-708e3f478bf5aad1557afd55 | Mustang | – | – | – | – |
| DOC-f213a95021d373395efc4223 | Paniolo | 4,340.230 | 416.729 | 349.068 | 4,079.094 |
| DOC-f213a95021d373395efc4223 | Mustang | 169,118.960 | 7,021.684 | 464.951 | – |

The large-invoice duration is controller wall time for the complete JVM, not just validation. The native driver also performs LENIENT reading, report/hash calculation and writes outputs; listed native phase times do not sum to total wall time. OS process time is separate. A 300 s timeout is an incomplete observation of the indicated operation, not a completed invalidity judgment. Polling is every 500 ms.

The post-measurement native evidence inventory identifies 0 policy-observation groups and 0 operation-rejection groups; 0 successful extraction hashes have no frozen XML match. Original native reports are inspected where present. Output validation reports are not archived by the unchanged driver, so negative output verdicts cannot all be classified after the fact.

### Additional controls and environment

Fresh controls cover generated XML/PDF samples, both cross-validators, arithmetic checks, PDF/A, the historical issue/contact/credit-note probes, Order-X and F01. They supplement the timing tasks; they are not a new complete issue inventory or a full adapter fidelity audit. Two further Paniolo cache/GC runs use eight own instances and 60 s measurement, with JFR outside the main timing sequence:

| Run | Creations initial/before/after | Cache before/after | GC pause % | Full GC |
| --- | --- | --- | --- | --- |
| cache-validate-8-Paniolo-1 | 0/5/5 | 5/5 | 3.647 | 0 |
| cache-validate-8-Paniolo-2 | 0/5/5 | 5/5 | 3.672 | 0 |

Cache counters observe actual shared-cache creations, capacity 8 and compilation limit 1. No JFR data loss is accepted. These diagnostic values do not replace the main load results.

Published release CI evidence is independently hashed and recounted; this is not a fresh local Maven reactor test run:

| Published CI job | Tests | Failures | Errors | Skipped |
| --- | --- | --- | --- | --- |
| test-reports-jdk21 | 2250 | 0 | 0 | 5 |
| test-reports-jdk25 | 2250 | 0 | 0 | 5 |
| visualizer-browser-reports | 80 | 0 | 0 | 0 |

Release/CI commit `d3b71ee9e4289f97eb56238e4a5627f5a570f22f`, CI run `52954072397`, 827 inner files verified. Workflow jobs that were skipped are retained in the archived job metadata.

```text
macOS-27.3.1-arm64-arm-64bit
hw.model: Mac16,9
hw.memsize: 137438953472
hw.ncpu: 16
machdep.cpu.brand_string: Apple M4 Max
Picked up JAVA_TOOL_OPTIONS: -Duser.language=en
openjdk version "21.0.12.1" 2026-08-18 LTS
OpenJDK Runtime Environment Temurin-21.0.12.1+1 (build 21.0.12.1+1-LTS)
OpenJDK 64-Bit Server VM Temurin-21.0.12.1+1 (build 21.0.12.1+1-LTS, mixed mode, sharing)
JAVA_TOOL_OPTIONS=-Duser.language=en
```

Observed one-minute host load min/median/max: 4.04 / 10.40 / 22.09. The workstation was not isolated; process observations and complete commands are archived.

### Data and reproduction

[`3.0.1-jmh-results.csv`](performance-comparison/2026-12-31-first-run/3.0.1-jmh-results.csv), [`3.0.1-load-results.csv`](performance-comparison/2026-12-31-first-run/3.0.1-load-results.csv), [`3.0.1-large-invoices.csv`](performance-comparison/2026-12-31-first-run/3.0.1-large-invoices.csv), [`3.0.1-corpus-summary.csv`](performance-comparison/2026-12-31-first-run/3.0.1-corpus-summary.csv), [`3.0.1-release-comparison.csv`](performance-comparison/2026-12-31-first-run/3.0.1-release-comparison.csv), [`3.0.1-corpus-changes.csv`](performance-comparison/2026-12-31-first-run/3.0.1-corpus-changes.csv). Earlier CSVs and study sections remain unchanged.

The complete external run archive `Leistungsvergleich-2026-12-31-3.0.1-2.27.0` contains frozen JARs/input bytes, raw outputs, native reports, commands/resources, CI evidence, independent acceptance checks and `tools/repeat301.py`. Repeat into a fresh path with no whitespace; the helper verifies the manifest and never updates product documentation. The archive has an additional locally hash-verified iCloud copy; transfer to another Mac is not claimed.

Paniolo CLI SHA256: `1a17fb6d11d8dd1d7355426899d9753c767f91b3681f988528b1abb015b0d792`; Mustang CLI SHA256: `731ec37f62048202ca28b0d05c4e66ec96363acd547ae0c39fec1d979a83bb70`.



## Release study: Paniolo 3.0.0 and Mustangproject 2.27.0 (26 December 2026)

**Both official releases were measured anew on 26 December 2026.** Measurement window: 2026-12-26T13:43:55.510859+01:00 to 2026-12-26T14:27:09.012355+01:00 (Europe/Berlin). No earlier execution time is labelled as a fresh result. [Paniolo 3.0.0](https://github.com/NaluKit/paniolo/releases/tag/3.0.0) is compared with [Mustangproject 2.27.0](https://github.com/ZUGFeRD/mustangproject/releases/tag/core-2.27.0), the latest Mustang release checked for this study.

Paniolo has a lower time mean in **14/15** task/size cells and lower allocated heap in **15/15**. At 100 lines, XML validation including an XML report takes **10.408 ms/op** against Mustang **77.370 ms/op**.

Eight own instances, 512 MiB: **4,247.8 / 846.9 validations/s** (Paniolo / Mustang). **36/36** load phases complete without execution errors; failed or partial phases, if any, remain in the tables and CSVs.

### Configuration and fixed inputs

The existing release protocol is retained: five native tasks, 1/100/1,000 positions, separate classpaths, two independent forks in alternating engine order, three warmup and five measurement intervals of 1 s, one thread and 512 MiB heap. The main tasks and the reference extraction add up to 72 new measurement JVMs. All seven native Java drivers are byte-identical to the 2.0.1 study; compilation-only adaptations inherited for Mustang do not change the measured methods.

The 2,423 source files, 608 PDF candidates, 2,076 XML IDs/hashes and the exact bytes/order of all 24 load documents are fixed. Earlier extracted XMLs remain explicit fixtures under `frozen-embedded-xml/`; fresh PDF extraction does not remove refused documents from the XML or load workload.

Paniolo uses Factur-X 1.10.0 / ZUGFeRD 2.6 natively. The additional `calculationCheck` and `en16931Check` remain off, as does Mustang's optional arithmetic check. Each engine uses its own shipped rule scope. All 13 Paniolo rule payloads are byte-identical to 2.0.1. Paniolo 3.0.0 adds document digests to validation reports and resource/security checks; the measured native API includes this released behavior. The optional `strictPdfTemplates` remains at its default.

Only the two large Paniolo JVMs raise `paniolo.xml.maxBytes` to 268435456 (256 MiB); their maximum heap is 12 GiB, initial heap 512 MiB, total process deadline 300 s. Both source documents exceed the 20 MiB XML default. Separate default-limit controls verify their refusal, including STRICT/LENIENT reads; this is a policy refusal, not an invoice validity verdict or a speed gain. Other protection limits stay active.

### Time and allocation

Smaller is better. M/P = Mustang time / Paniolo time. KiB/op is newly allocated heap, not retained heap or RSS. XML validation includes XML report serialization. PDF embedding includes XML generation plus embedding into the same prepared PDF/A template, without layout rendering or file I/O. Extraction in the primary table uses identical frozen reference PDF bytes; measurements of each library's own output container remain supplementary.

| Task | Lines | Paniolo 3.0.0 ms/op | Mustang 2.27.0 ms/op | M/P | Paniolo KiB/op | Mustang KiB/op |
| --- | --- | --- | --- | --- | --- | --- |
| CII import | 1 | 0.101 | 1.549 | 15.33 | 335.7 | 16,451.3 |
| CII import | 100 | 1.140 | 21.630 | 18.98 | 3,768.8 | 29,137.6 |
| CII import | 1000 | 10.878 | 206.098 | 18.95 | 34,760.5 | 153,137.5 |
| CII generation | 1 | 0.048 | 0.076 | 1.58 | 185.8 | 207.3 |
| CII generation | 100 | 0.584 | 1.060 | 1.82 | 2,210.9 | 3,637.4 |
| CII generation | 1000 | 5.454 | 10.181 | 1.87 | 19,569.8 | 36,262.5 |
| XML validation + XML report | 1 | 0.600 | 6.753 | 11.26 | 1,518.7 | 15,615.3 |
| XML validation + XML report | 100 | 10.408 | 77.370 | 7.43 | 20,084.3 | 205,425.3 |
| XML validation + XML report | 1000 | 98.378 | 966.341 | 9.82 | 185,169.0 | 2,090,122.1 |
| XML from PDF | 1 | 0.168 | 0.159 | 0.95 | 442.8 | 541.7 |
| XML from PDF | 100 | 0.239 | 0.753 | 3.15 | 1,391.5 | 2,817.9 |
| XML from PDF | 1000 | 1.000 | 6.264 | 6.27 | 9,115.0 | 21,668.5 |
| XML + PDF embedding | 1 | 0.296 | 0.591 | 2.00 | 917.1 | 1,638.7 |
| XML + PDF embedding | 100 | 1.341 | 2.156 | 1.61 | 3,406.0 | 5,413.8 |
| XML + PDF embedding | 1000 | 10.609 | 16.159 | 1.52 | 24,851.4 | 40,601.8 |

These are means of two independent forks. Complete fork means/ranges are retained in the CSVs and raw JMH JSON. Small differences are descriptive, not a statistical non-regression guarantee.

### Historical baseline: 2.0.1 versus 3.0.0

The following table explicitly compares two different dated releases.

| Task, 100 lines | Paniolo 2.0.1, 25 Dec ms | Paniolo 3.0.0, 26 Dec ms | Paniolo change % | Mustang, 25 Dec ms | Mustang, 26 Dec ms |
| --- | --- | --- | --- | --- | --- |
| CII import | 1.357 | 1.140 | -16.02 | 25.368 | 21.630 |
| CII generation | 0.660 | 0.584 | -11.49 | 1.228 | 1.060 |
| XML validation + XML report | 12.716 | 10.408 | -18.15 | 91.021 | 77.370 |
| XML from PDF | 0.265 | 0.239 | -10.00 | 0.810 | 0.753 |
| XML + PDF embedding | 1.509 | 1.341 | -11.08 | 2.679 | 2.156 |

The dated release comparison is context only. A shared workstation and changes in the unchanged Mustang measurements prevent attributing cross-date differences entirely to Paniolo code changes.

### Parallel load

A fixed mix of 24 invoices, five seconds warmup and a requested 20 s measurement per JVM, two repeats per configuration. Pipeline = STRICT read → CII generation → validation including XML report. Throughput divides successful operations by actual elapsed time, including completion of started operations. P95/P99 come from merged histograms with about 2% resolution. Separate instances per worker are the matched comparison; a shared Paniolo facade is supplementary. Peak RSS includes warmup and native memory.

| Task | Workers | Heap MiB | Instance mode | Engine | Successful repeats | ops/s | P95 ms | P99 ms | Peak RSS MiB |
| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |
| pipeline | 1 | 512 | per-thread | Mustang | 2/2 | 107.6 | 21.25 | 23.93 | 706.3 |
| pipeline | 1 | 512 | per-thread | Paniolo | 2/2 | 525.3 | 6.87 | 7.44 | 720.9 |
| pipeline | 4 | 512 | per-thread | Mustang | 2/2 | 357.1 | 25.90 | 37.00 | 833.0 |
| pipeline | 4 | 512 | per-thread | Paniolo | 2/2 | 1,843.3 | 8.21 | 8.89 | 716.0 |
| pipeline | 8 | 512 | per-thread | Mustang | 2/2 | 570.2 | 34.18 | 44.21 | 838.6 |
| pipeline | 8 | 2048 | per-thread | Mustang | 2/2 | 566.5 | 34.86 | 44.21 | 1,917.0 |
| pipeline | 8 | 512 | per-thread | Paniolo | 2/2 | 3,579.4 | 8.21 | 9.07 | 755.9 |
| pipeline | 8 | 512 | shared | Paniolo | 2/2 | 3,550.5 | 8.21 | 9.07 | 751.0 |
| pipeline | 8 | 2048 | per-thread | Paniolo | 2/2 | 3,593.1 | 8.21 | 9.07 | 1,070.5 |
| validate | 1 | 512 | per-thread | Mustang | 2/2 | 146.5 | 17.09 | 17.78 | 719.5 |
| validate | 1 | 512 | per-thread | Paniolo | 2/2 | 629.5 | 5.87 | 6.74 | 711.2 |
| validate | 4 | 512 | per-thread | Mustang | 2/2 | 478.6 | 21.67 | 24.90 | 768.6 |
| validate | 4 | 512 | per-thread | Paniolo | 2/2 | 2,173.7 | 7.15 | 8.21 | 733.8 |
| validate | 8 | 512 | per-thread | Mustang | 2/2 | 846.9 | 22.11 | 30.96 | 857.0 |
| validate | 8 | 2048 | per-thread | Mustang | 2/2 | 832.4 | 23.00 | 33.51 | 1,761.9 |
| validate | 8 | 512 | per-thread | Paniolo | 2/2 | 4,247.8 | 7.29 | 8.38 | 734.2 |
| validate | 8 | 512 | shared | Paniolo | 2/2 | 4,146.0 | 7.44 | 8.55 | 755.6 |
| validate | 8 | 2048 | per-thread | Paniolo | 2/2 | 4,267.7 | 7.29 | 8.38 | 1,192.2 |

![Eight-worker capacity and resident process memory](performance-comparison/3.0.0-8-worker-capacity.svg)

### Corpus, resource policies and large invoices

| Observation | Paniolo 3.0.0 | Mustang 2.27.0 |
| --- | --- | --- |
| xml_documents | 2076 | 2076 |
| invoice_candidates | 2052 | 2052 |
| noninvoice_controls | 24 | 24 |
| valid | 980 | 993 |
| invalid | 1066 | 1058 |
| without_verdict | 6 | 1 |
| strict | 1399 | 1683 |
| lenient | 1912 | 2037 |
| written | 1654 | 2035 |
| roundtrip_valid | 1244 | 786 |
| timeouts | 0 | 2 |
| invoice_extracted | 404 | 408 |
| extracted | 404 | 432 |
| Order-X via supported API | 24 | 24 |
| PDFs via any supported API | 428 | 432 |

API `valid=false`, policy refusal and failure to observe a verdict are distinct. Acceptance counters are not a quality ranking; shared core facts are not proof of full model fidelity. 24 Order-X PDFs are handled with the order-specific Paniolo extraction API; all 24 XML results equal the fresh Mustang extractions. Counts above retain the invoice API observations separately.

Against 2.0.1, nine selected Paniolo observations differ in **0 values across 0 documents**. Missing observations are recorded separately. Fresh PDF extraction loses 0 acceptances, gains 0 and changes 0 accepted XML hashes. These selected observations do not cover every field or adapter behavior.

Both normal corpora are additionally repeated with matched 2 GiB heaps to distinguish bounded-JVM pressure from isolated document behavior:

| Engine | Documents | Valid | API valid=false | Validation errors | OOM | Written | Valid output |
| --- | --- | --- | --- | --- | --- | --- | --- |
| Paniolo | 2050 | 978 | 1066 | 6 | 0 | 1652 | 1242 |
| Mustang | 2050 | 992 | 1058 | 0 | 0 | 2034 | 786 |

| Document | MiB | Engine | Original valid | STRICT read | Written | Output valid | Controller s | OS real s | Last result |
| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |
| DOC-708e3f478bf5aad1557afd55 | 58.29 | Paniolo | True | True | True | True | 19.982 | 19.840 | output valid |
| DOC-708e3f478bf5aad1557afd55 | 58.29 | Mustang | None | None | None | None | 300.298 | – | timeout: validate |
| DOC-f213a95021d373395efc4223 | 24.50 | Paniolo | True | True | True | True | 9.237 | 9.190 | output valid |
| DOC-f213a95021d373395efc4223 | 24.50 | Mustang | True | True | True | None | 300.274 | – | timeout: roundtrip_validate |

| Document | Engine | Validate original ms | STRICT ms | Write ms | Validate output ms |
| --- | --- | --- | --- | --- | --- |
| DOC-708e3f478bf5aad1557afd55 | Paniolo | 8,523.995 | 734.592 | 682.820 | 8,994.496 |
| DOC-708e3f478bf5aad1557afd55 | Mustang | – | – | – | – |
| DOC-f213a95021d373395efc4223 | Paniolo | 4,211.632 | 398.913 | 310.322 | 3,805.858 |
| DOC-f213a95021d373395efc4223 | Mustang | 182,747.560 | 6,649.269 | 460.745 | – |

The large-invoice duration is controller wall time for the complete JVM, not just validation. The native driver also performs LENIENT reading, report/hash calculation and writes outputs; listed native phase times do not sum to total wall time. OS process time is separate. A 300 s timeout is an incomplete observation of the indicated operation, not a completed invalidity judgment. Polling is every 500 ms.

The post-measurement native evidence inventory identifies 0 policy-observation groups and 0 operation-rejection groups; 0 successful extraction hashes have no frozen XML match. Original native reports are inspected where present. Output validation reports are not archived by the unchanged driver, so negative output verdicts cannot all be classified after the fact.

### Additional controls and environment

Fresh controls cover generated XML/PDF samples, both cross-validators, arithmetic checks, PDF/A, the historical issue/contact/credit-note probes, Order-X and F01. They supplement the timing tasks; they are not a new complete issue inventory or a full adapter fidelity audit. Two further Paniolo cache/GC runs use eight own instances and 60 s measurement, with JFR outside the main timing sequence:

| Run | Creations initial/before/after | Cache before/after | GC pause % | Full GC |
| --- | --- | --- | --- | --- |
| cache-validate-8-Paniolo-1 | 0/5/5 | 5/5 | 3.658 | 0 |
| cache-validate-8-Paniolo-2 | 0/5/5 | 5/5 | 3.736 | 0 |

Cache counters observe actual shared-cache creations, capacity 8 and compilation limit 1. No JFR data loss is accepted. These diagnostic values do not replace the main load results.

Published release CI evidence is independently hashed and recounted; this is not a fresh local Maven reactor test run:

| Published CI job | Tests | Failures | Errors | Skipped |
| --- | --- | --- | --- | --- |
| test-reports-jdk21 | 2132 | 0 | 0 | 1 |
| test-reports-jdk25 | 2132 | 0 | 0 | 1 |
| visualizer-browser-reports | 78 | 0 | 0 | 0 |

Release/CI commit `2868ec46fbfbea56002e086d0ae88747de730387`, CI run `51944665728`, 799 inner files verified. Workflow jobs that were skipped are retained in the archived job metadata.

```text
macOS-27.3.1-arm64-arm-64bit
hw.model: Mac16,9
hw.memsize: 137438953472
hw.ncpu: 16
machdep.cpu.brand_string: Apple M4 Max
Picked up JAVA_TOOL_OPTIONS: -Duser.language=en
openjdk version "21.0.12.1" 2026-08-18 LTS
OpenJDK Runtime Environment Temurin-21.0.12.1+1 (build 21.0.12.1+1-LTS)
OpenJDK 64-Bit Server VM Temurin-21.0.12.1+1 (build 21.0.12.1+1-LTS, mixed mode, sharing)
JAVA_TOOL_OPTIONS=-Duser.language=en
```

Observed one-minute host load min/median/max: 3.87 / 8.27 / 34.47. The workstation was not isolated; process observations and complete commands are archived.

### Data and reproduction

[`3.0.0-jmh-results.csv`](performance-comparison/3.0.0-jmh-results.csv), [`3.0.0-load-results.csv`](performance-comparison/3.0.0-load-results.csv), [`3.0.0-large-invoices.csv`](performance-comparison/3.0.0-large-invoices.csv), [`3.0.0-corpus-summary.csv`](performance-comparison/3.0.0-corpus-summary.csv), [`3.0.0-release-comparison.csv`](performance-comparison/3.0.0-release-comparison.csv), [`3.0.0-corpus-changes.csv`](performance-comparison/3.0.0-corpus-changes.csv). Earlier CSVs and study sections remain unchanged.

The complete external run archive `Leistungsvergleich-2026-12-26-3.0.0-2.27.0` contains frozen JARs/input bytes, raw outputs, native reports, commands/resources, CI evidence, independent acceptance checks and `tools/repeat300.py`. Repeat into a fresh path with no whitespace; the helper verifies the manifest and never updates product documentation. The archive has an additional locally hash-verified iCloud copy; transfer to another Mac is not claimed.

Paniolo CLI SHA256: `68e4ec3043db069ecf63c35d270f16935a159d4d782448b76d1b63880f6e4b3d`; Mustang CLI SHA256: `731ec37f62048202ca28b0d05c4e66ec96363acd547ae0c39fec1d979a83bb70`.



## Release study: Paniolo 2.0.1 and Mustangproject 2.27.0 (25 December 2026)

**Both official releases were measured anew on 25 December 2026, 13:40:43 to 14:24:15 CET.** No historical time is presented as a fresh result. The study retains the earlier tasks, input bytes and timing protocol. Paniolo 2.0.1 optimizes PDF extraction and CII/UBL reading while retaining the default rules and document limits introduced in 2.0.0. The configuration of the comparable large-invoice runs remains explicit below. Earlier release and SNAPSHOT studies retain their own dates.

- Paniolo has a lower time mean in **14/15** task/size cells and lower allocated heap in **15/15**.
- At 100 lines, XML validation including an XML report takes **12.716 ms/op** against Mustang **91.021 ms/op**.
- Eight own instances, 512 MiB: **4,072.5 / 785.7 validations/s** (Paniolo / Mustang). **36/36** load phases complete without execution errors; all repeat statuses and ranges are retained.
- With the documented **256 MiB XML limit**, the 58.29 MiB invoice is **valid in 20.316 s** with Paniolo and the 24.50 MiB invoice **valid in 9.670 s**. These are configured processing results, not the default 20 MiB rejection path.
- Nine selected Paniolo API observations differ from 2.0.0 in **0 values across 0 documents**. Missing observations are recorded separately. The release keeps the 2.0.0 acceptance policies; these selected observations do not prove full model fidelity or every new adapter behavior.

### Configuration and fixed inputs

Paniolo 2.0.1 retains **Factur-X 1.10.0 / ZUGFeRD 2.6 by default**, as in 2.0.0. The release [optimizes single-invoice PDF decoding, CII price-group lookups and decimal checks](https://github.com/NaluKit/paniolo/blob/2.0.1/CHANGELOG.md); this study measures the released implementation without isolating the contributions of those individual changes. The additional `calculationCheck` and `en16931Check` remain off; Mustang's optional arithmetic check is off as before. Each engine has a separate classpath and uses its own shipped rules and report scope. All seven native Java drivers are byte-identical to the 2.0.0 study. Mustang's compilation-only `throws` adaptation from that study is retained; measured method bodies are unchanged.

The **2,423 source files, 2,076 XML document IDs/hashes, and the exact bytes and order of all 24 load documents are fixed**. Previously extracted XML inputs remain stored under `frozen-embedded-xml/`; they are test fixtures and are not reported as fresh extractions. Fresh extraction of all 608 PDFs is evaluated independently. The ambiguity policy introduced in 2.0.0 remains active: PDFs containing different invoices are refused. Reduced extraction acceptance must not silently remove XML workload from this study. [`2.0.0` and older results](#release-study-paniolo-200-and-mustangproject-2270-24-december-2026) remain historical.

**Large-invoice setting:** the standalone/PDF XML default remains 20 MiB, as in 2.0.0. Both historical large sources, and the 132.8 MB CII output of the larger one, exceed it. Only the two large Paniolo JVMs therefore receive `-Dpaniolo.xml.maxBytes=268435456` (256 MiB). Their 512 MiB initial / 12 GiB maximum heap and 300-s whole-process limit remain unchanged; ordinary XML, PDF, JMH and load runs retain the 20 MiB default. The derived node budget (elements, attributes, comments and processing instructions) therefore rises from 1,310,720 to 16,777,216; the depth limit stays 256 and other validation bounds remain active. A size-policy rejection is neither a faster completed round trip nor an invalidity verdict on the invoice content. The separate default-limit results are shown below when available.

### Setup and provenance

Same workstation: Apple M4 Max, 16 cores, 128 GiB, macOS 27.3.1; Temurin 21.0.12.1, JMH 1.37. The workstation was not isolated: one-minute load min/median/max **4.12 / 9.07 / 26.23**. Engine order is reversed for the second repeat; all phases run serially. The 2.0.0 study used macOS 27.3.1; this run uses macOS 27.3.1. The older 1.6.0 study used macOS 27.2.1. Historical differences can reflect load, CPU placement, JIT, GC and, for earlier releases, changed OS/native rules, so they do not isolate a causal release effect.

72 new JMH measurement JVMs: 60 for 5 tasks x 3 sizes x 2 engines x 2 repeats, plus 12 for extraction of identical frozen reference PDFs. Each uses 3 warm-up and 5 measurement intervals of 1 s, one worker and 512 MiB heap. Load uses the same 24 CII inputs, 1/4/8 workers, 5 s warm-up and 20 s measurement with two independent JVM repeats: 36 load JVMs including 2 GiB and shared-Paniolo-facade variants. The normal corpus runs with 512 MiB and 2 GiB; two separate 60-s Paniolo cache/GC diagnostics follow the unprofiled measurements.

Measured CLI SHA-256: Paniolo `d56266e2125ef4d7c6cacdfb7236104fe5ead5de162e265cf82f5363358aa018`, Mustang `731ec37f62048202ca28b0d05c4e66ec96363acd547ae0c39fec1d979a83bb70`. Release tag commit `d05563133c75c66c7685e8aa4624abcf8c08a29e`; published evidence commit `d05563133c75c66c7685e8aa4624abcf8c08a29e`. The evidence commit matches the release tag. The [successful release run](https://github.com/NaluKit/paniolo/actions/runs/51781701084) and **743 inner evidence file hashes** were checked, with suite totals independently recounted. These are published reports, not a fresh local Maven reactor run:

| Report group | Tests | Errors | Failures | Skips |
| --- | --- | --- | --- | --- |
| test-reports-jdk21 | 1982 | 0 | 0 | 1 |
| test-reports-jdk25 | 1982 | 0 | 0 | 1 |
| visualizer-browser-reports | 52 | 0 | 0 | 0 |

New data: [`2.0.1-jmh-results.csv`](performance-comparison/2.0.1-jmh-results.csv), [`2.0.1-load-results.csv`](performance-comparison/2.0.1-load-results.csv), [`2.0.1-large-invoices.csv`](performance-comparison/2.0.1-large-invoices.csv), [`2.0.1-corpus-2gib.csv`](performance-comparison/2.0.1-corpus-2gib.csv), [`2.0.1-release-comparison.csv`](performance-comparison/2.0.1-release-comparison.csv), [`2.0.1-corpus-changes.csv`](performance-comparison/2.0.1-corpus-changes.csv). Previous CSVs are preserved.

### Time and allocation

Smaller is better. M/P = Mustang time / Paniolo time. KiB/op is newly allocated heap, not retained heap or RSS. PDF embedding uses the same prepared PDF/A templates and includes XML generation plus embedding, without layout rendering or file I/O. Extraction uses identical frozen reference PDF bytes; measurements of each library's own output container remain supplementary. The PDF text-rendering limit is outside this embedding task.

| Task | Lines | Paniolo 2.0.1 ms/op | Mustang 2.27.0 ms/op | M/P | Paniolo KiB/op | Mustang KiB/op |
| --- | --- | --- | --- | --- | --- | --- |
| CII import | 1 | 0.117 | 1.781 | 15.18 | 335.3 | 16,451.3 |
| CII import | 100 | 1.357 | 25.368 | 18.70 | 3,768.9 | 29,138.9 |
| CII import | 1000 | 12.908 | 239.420 | 18.55 | 34,760.6 | 153,129.7 |
| CII generation | 1 | 0.054 | 0.090 | 1.65 | 184.6 | 207.2 |
| CII generation | 100 | 0.660 | 1.228 | 1.86 | 2,197.7 | 3,637.6 |
| CII generation | 1000 | 6.075 | 12.160 | 2.00 | 19,437.2 | 36,047.7 |
| XML validation + XML report | 1 | 0.784 | 8.404 | 10.72 | 1,512.1 | 15,630.5 |
| XML validation + XML report | 100 | 12.716 | 91.021 | 7.16 | 19,890.0 | 205,745.5 |
| XML validation + XML report | 1000 | 111.217 | 1,151.114 | 10.35 | 183,677.7 | 2,093,213.2 |
| XML from PDF | 1 | 0.183 | 0.171 | 0.94 | 442.7 | 541.6 |
| XML from PDF | 100 | 0.265 | 0.810 | 3.05 | 1,391.4 | 2,817.9 |
| XML from PDF | 1000 | 1.054 | 6.640 | 6.30 | 9,115.1 | 21,668.6 |
| XML + PDF embedding | 1 | 0.319 | 0.734 | 2.30 | 895.9 | 1,639.2 |
| XML + PDF embedding | 100 | 1.509 | 2.679 | 1.78 | 3,348.9 | 5,414.0 |
| XML + PDF embedding | 1000 | 12.964 | 19.073 | 1.47 | 24,591.2 | 40,690.4 |

| Task, 100 lines | Paniolo 1.6.0, 11 Dec ms | Paniolo 2.0.0, 24 Dec ms | Paniolo 2.0.1, 25 Dec ms | Mustang 2.27.0, 24 Dec ms | Mustang 2.27.0, 25 Dec ms |
| --- | --- | --- | --- | --- | --- |
| CII import | 1.117 | 1.246 | 1.357 | 21.762 | 25.368 |
| CII generation | 0.581 | 0.585 | 0.660 | 1.076 | 1.228 |
| XML validation + XML report | 10.366 | 10.872 | 12.716 | 79.750 | 91.021 |
| XML from PDF | 0.236 | 0.321 | 0.265 | 0.756 | 0.810 |
| XML + PDF embedding | 1.348 | 1.408 | 1.509 | 2.138 | 2.679 |

For reference-PDF extraction at 100 / 1,000 lines, Paniolo's dated means are **17.2% / 33.3% lower** than on 24 December, with **34.2% / 38.1% less allocation**. CII import at 100 lines allocates 6.6% less with Paniolo, while elapsed means rise by 8.9% for Paniolo and 16.6% for unchanged Mustang. These observations distinguish allocation changes from elapsed time; different days and workstation conditions limit causal release attribution.

The full CSV also retains the older 1.5.0 and SNAPSHOT observations. The repeated Mustang version is a dated workstation observation, not a contemporaneous control for the earlier Paniolo run.

### Parallel load and cache

One engine per worker and one total JVM heap. Throughput divides successes by actual measurement duration, including completion of begun work. P95/P99 combine the two histograms (about 2% resolution). Process CPU includes JVM/GC work; allocation covers workers; peak RSS includes warm-up and native memory. Failed phases are recorded rather than silently averaged as zero.

| Flow | Worker | Paniolo ops/s | Mustang ops/s | Paniolo P95 ms | Mustang P95 ms |
| --- | --- | --- | --- | --- | --- |
| Validate | 1 | 536.3 | 128.1 | 7.01 | 18.87 |
| Validate | 4 | 2,109.9 | 485.4 | 7.29 | 20.42 |
| Validate | 8 | 4,072.5 | 785.7 | 7.74 | 24.41 |
| Read, write, validate | 1 | 464.2 | 92.3 | 7.74 | 24.41 |
| Read, write, validate | 4 | 1,796.2 | 346.3 | 8.21 | 26.42 |
| Read, write, validate | 8 | 3,471.1 | 577.3 | 8.55 | 32.21 |

| Configuration | Flow | Paniolo ops/s | Mustang ops/s |
| --- | --- | --- | --- |
| 8 workers, 2048 MiB, one instance per worker | validate | 4,056.7 | 757.1 |
| 8 workers, 2048 MiB, one instance per worker | pipeline | 3,525.1 | 544.5 |
| 8 workers, 512 MiB, shared Paniolo facade | validate | 3,920.8 | n/a |
| 8 workers, 512 MiB, shared Paniolo facade | pipeline | 3,238.1 | n/a |

Separate profiled Paniolo cache/GC diagnostics with eight own instances and 512 MiB:

| Run | Creations initial / warm-up / end | GC pause % | Full GC |
| --- | --- | --- | --- |
| 1 | 0 / 5 / 5 | 4.065 | 0 |
| 2 | 0 / 5 / 5 | 4.066 | 0 |

Cache capacity / concurrent compilation limit: 8 / 1. Warm-up/end counters describe recompilation in this mix; full-GC and JFR data-loss counts are retained in the raw diagnostics. These short intervals establish neither leak freedom nor long-term isolation.

### Fixed XML corpus, fresh PDF extraction and large invoices

The fixed XML manifest contains 2076 files: 2052 invoice candidates and 24 other controls. It is independent of the current extraction successes. Native rule generation, warning policy, decimal/structural limits and PDF ambiguity handling can change acceptance. A higher accepted count is not a correctness ranking; import success is not a full-fidelity claim.

| Observation | Paniolo 2.0.1 | Mustang 2.27.0 |
| --- | --- | --- |
| PDFs with invoice XML | 404 | 408 |
| Order-X XML (separate Paniolo API) | 24 | 24 |
| PDFs extracted by the matching API (of 608) | 428 | 432 |
| Fixed invoice XML candidates | 2052 | 2052 |
| Original valid | 980 | 993 |
| Original API valid=false | 1066 | 1058 |
| No original verdict | 6 | 1 |
| Strict import | 1399 | 1683 |
| Lenient import | 1912 | 2037 |
| CII written | 1654 | 2035 |
| Output valid | 1244 | 786 |
| Timeouts | 0 | 2 |

The counters are native API observations. A post-run pattern-based inspection of available original validation reports found **0 recognized resource-policy refusals**. This does not classify every FATAL as a content error. The unchanged driver does not retain output-validation reports, so unsuccessful output verdicts cannot be fully classified retrospectively. Detailed native findings and diagnostic patterns are retained in the archive's `evidence/native-policy-inventory.json`; the separate default-limit control and 5 ambiguous-PDF refusals remain distinct.

Compared with 2.0.0, the PDF invoice API has **0 previously accepted files now refused, 0 newly accepted files and 0 changed XML hashes among mutually accepted files**. The current native ambiguity diagnostic occurs for 5 PDFs. Order-X controls remain separate (24/24 byte-equal to Mustang), and every XML fixture stays in the fixed workload. Original API verdict changes comprise **0 false-to-true and 0 true-to-false** observations. The raw original reports retain rule IDs and severity; API `valid=false`, policy refusal and an absent verdict are distinct observations. Written-output validation reports were not archived by the frozen driver, so changed output verdicts retain their flags without an invented rule-level explanation.

Normal-corpus OutOfMemoryError observations (512 MiB / 2 GiB): Paniolo 0 / 0, Mustang 0 / 0. Whole normal-corpus process time, including I/O, rejected inputs and reports: Paniolo 24.9 / 19.3 s; Mustang 71.6 / 69.5 s.

**Comparable large-case runs, with Paniolo's XML limit explicitly raised to 256 MiB:**

| Source MiB / lines | Library | Original s | Strict read s | CII write s | Validate output s | Total s | Result |
| --- | --- | --- | --- | --- | --- | --- | --- |
| 58.29 / 63404 | Mustang | – | – | – | – | 300.469 | timeout: validate |
| 58.29 / 63404 | Paniolo | 8.533 | 0.765 | 0.667 | 9.295 | 20.316 | valid round trip |
| 24.50 / 26813 | Mustang | 197.950 | 6.728 | 0.462 | – | 300.020 | timeout: roundtrip_validate |
| 24.50 / 26813 | Paniolo | 4.300 | 0.417 | 0.335 | 4.105 | 9.670 | valid round trip |

Totals include strict and lenient reading, serialization, hashing and file I/O. The controller polls at 500 ms; OS process wall time is retained separately and native phase times use `System.nanoTime()`. These scopes differ from the earlier short optimization program and instrumented diagnosis. A timeout is an incomplete observation; missing times stay missing. RSS samples from killed processes are lower bounds. The large Paniolo CII output is byte-identical to the 2.0.0 output; SHA-256 `8b2ee7291509ce84eeed5361e9c7e9a2df8f72608e1fdd6dbc928dc0686948ba`.

The separate default-limit check used the unmodified 20971520-byte limit and no XML-size override; its policy results are outside the performance ranking.

| Source MiB | Size-policy refusal | Content verdict observed | STRICT / LENIENT rejected | Policy control passed |
| --- | --- | --- | --- | --- |
| 58.29 | true | false | true / true | true |
| 24.50 | true | false | true / true | true |

Before timing, 21 prior helper sources compiled against the new release. The separate default-limit control is recorded separately. Correctness logs record 6/6 XML cross-check passes with Paniolo, 6/6 with Mustang, 12/12 additional Paniolo arithmetic checks and 6/6 PDF/A sample checks. Additional scope includes the 37 Paniolo issue probes, contact JSON controls, 24 Order-X cases (24 byte-equal to current Mustang) and F01 controls. All results and any changed expectations are retained; the historical issue inventory is not a fresh current issue audit.

The full German report, raw data, commands, fixed-input mapping, artifact/driver hashes, default-limit check and repeat helper are stored in `Leistungsvergleich-2026-12-25-2.0.1-2.27.0`. Its completion checks and SHA-256 manifest accompany the archive.

## Release study: Paniolo 2.0.0 and Mustangproject 2.27.0 (24 December 2026)

**Both official releases were measured anew on 24 December 2026, 11:57:51 to 12:41:08 CET.** No historical time is presented as a fresh result. The study retains the earlier tasks, input bytes and timing protocol. Paniolo 2.0.0 changes its default rules and document limits; the configuration of the comparable large-invoice runs is stated explicitly below. Earlier release and SNAPSHOT studies retain their own dates.

- Paniolo has a lower time mean in **14/15** task/size cells and lower allocated heap in **15/15**.
- At 100 lines, XML validation including an XML report takes **10.872 ms/op** against Mustang **79.750 ms/op**.
- Eight own instances, 512 MiB: **4,133.5 / 831.6 validations/s** (Paniolo / Mustang). **36/36** load phases complete without execution errors; all repeat statuses and ranges are retained.
- With the documented **256 MiB XML limit**, the 58.29 MiB invoice is **valid in 20.324 s** with Paniolo and the 24.50 MiB invoice **valid in 9.665 s**. These are configured processing results, not the default 20 MiB rejection path.
- Nine selected Paniolo API observations differ from 1.6.0 in **19 values across 12 documents**. Missing observations are recorded separately. Default rule and reader-policy changes are part of the native behavior comparison, not proof of an isolated engine speed change or full model fidelity.

### Configuration and fixed inputs

Paniolo 2.0.0 uses **Factur-X 1.10.0 / ZUGFeRD 2.6 by default**; 1.6.0 used 1.09.2. The benchmark keeps the new native default. The additional `calculationCheck` and `en16931Check` remain off; Mustang's optional arithmetic check is off as before. Each engine has a separate classpath and uses its own shipped rules and report scope. All seven native Java drivers are byte-identical to the 1.6.0 study. Mustang's compilation-only `throws` adaptation from that study is retained; measured method bodies are unchanged.

The **2,423 source files, 2,076 XML document IDs/hashes, and the exact bytes and order of all 24 load documents are fixed**. Previously extracted XML inputs are now stored under `frozen-embedded-xml/`; they are test fixtures and are not reported as fresh extractions. Fresh extraction of all 608 PDFs is evaluated independently. This matters because 2.0.0 rejects PDFs containing different invoices instead of choosing one from their metadata. Reduced extraction acceptance must not silently remove XML workload from this study. [`1.6.0` and older results](#release-study-paniolo-160-and-mustangproject-2270-11-december-2026) remain historical.

**Large-invoice setting:** the new standalone/PDF XML default is 20 MiB. Both historical large sources, and the 132.8 MB CII output of the larger one, exceed it. Only the two large Paniolo JVMs therefore receive `-Dpaniolo.xml.maxBytes=268435456` (256 MiB). Their 512 MiB initial / 12 GiB maximum heap and 300-s whole-process limit remain unchanged; ordinary XML, PDF, JMH and load runs retain the 20 MiB default. The derived node budget (elements, attributes, comments and processing instructions) therefore rises from 1,310,720 to 16,777,216; the depth limit stays 256 and other validation bounds remain active. A size-policy rejection is neither a faster completed round trip nor an invalidity verdict on the invoice content. The separate default-limit results are shown below when available.

### Setup and provenance

Same workstation: Apple M4 Max, 16 cores, 128 GiB, macOS 27.3.1; Temurin 21.0.12.1, JMH 1.37. The workstation was not isolated: one-minute load min/median/max **3.91 / 8.94 / 16.83**. Engine order is reversed for the second repeat; all phases run serially. The 1.6.0 study used macOS 27.2.1; this run uses macOS 27.3.1. Historical differences can reflect this OS change, load, CPU placement, JIT, GC and changed native rules, so they do not isolate a causal release effect.

72 new JMH measurement JVMs: 60 for 5 tasks x 3 sizes x 2 engines x 2 repeats, plus 12 for extraction of identical frozen reference PDFs. Each uses 3 warm-up and 5 measurement intervals of 1 s, one worker and 512 MiB heap. Load uses the same 24 CII inputs, 1/4/8 workers, 5 s warm-up and 20 s measurement with two independent JVM repeats: 36 load JVMs including 2 GiB and shared-Paniolo-facade variants. The normal corpus runs with 512 MiB and 2 GiB; two separate 60-s Paniolo cache/GC diagnostics follow the unprofiled measurements.

Measured CLI SHA-256: Paniolo `c93c0f1a64c724be54b88fc55a6c11e962f63f38e778ff4764901b16603ad0f9`, Mustang `731ec37f62048202ca28b0d05c4e66ec96363acd547ae0c39fec1d979a83bb70`. Release tag commit `8c4736cd6d12ad21c5e215b17e1a77ae40aac647`; published evidence commit `8c4736cd6d12ad21c5e215b17e1a77ae40aac647`. The evidence commit matches the release tag. The [successful release run](https://github.com/NaluKit/paniolo/actions/runs/51565105358) and **735 inner evidence file hashes** were checked, with suite totals independently recounted. These are published reports, not a fresh local Maven reactor run:

| Report group | Tests | Errors | Failures | Skips |
| --- | --- | --- | --- | --- |
| test-reports-jdk21 | 1971 | 0 | 0 | 1 |
| test-reports-jdk25 | 1971 | 0 | 0 | 1 |
| visualizer-browser-reports | 52 | 0 | 0 | 0 |

New data: [`2.0.0-jmh-results.csv`](performance-comparison/2.0.0-jmh-results.csv), [`2.0.0-load-results.csv`](performance-comparison/2.0.0-load-results.csv), [`2.0.0-large-invoices.csv`](performance-comparison/2.0.0-large-invoices.csv), [`2.0.0-corpus-2gib.csv`](performance-comparison/2.0.0-corpus-2gib.csv), [`2.0.0-release-comparison.csv`](performance-comparison/2.0.0-release-comparison.csv), [`2.0.0-corpus-changes.csv`](performance-comparison/2.0.0-corpus-changes.csv). Previous CSVs are preserved.

### Time and allocation

Smaller is better. M/P = Mustang time / Paniolo time. KiB/op is newly allocated heap, not retained heap or RSS. PDF embedding uses the same prepared PDF/A templates and includes XML generation plus embedding, without layout rendering or file I/O. Extraction uses identical frozen reference PDF bytes; measurements of each library's own output container remain supplementary. The PDF text-rendering limit is outside this embedding task.

| Task | Lines | Paniolo 2.0.0 ms/op | Mustang 2.27.0 ms/op | M/P | Paniolo KiB/op | Mustang KiB/op |
| --- | --- | --- | --- | --- | --- | --- |
| CII import | 1 | 0.103 | 1.527 | 14.81 | 340.0 | 16,451.3 |
| CII import | 100 | 1.246 | 21.762 | 17.46 | 4,034.1 | 29,137.7 |
| CII import | 1000 | 11.766 | 204.667 | 17.39 | 37,325.8 | 153,223.5 |
| CII generation | 1 | 0.048 | 0.077 | 1.59 | 184.5 | 207.3 |
| CII generation | 100 | 0.585 | 1.076 | 1.84 | 2,197.7 | 3,640.8 |
| CII generation | 1000 | 4.787 | 10.416 | 2.18 | 19,224.7 | 36,032.0 |
| XML validation + XML report | 1 | 0.631 | 6.851 | 10.86 | 1,511.6 | 15,629.7 |
| XML validation + XML report | 100 | 10.872 | 79.750 | 7.34 | 19,845.3 | 205,749.0 |
| XML validation + XML report | 1000 | 97.802 | 995.244 | 10.18 | 183,970.2 | 2,093,158.4 |
| XML from PDF | 1 | 0.188 | 0.166 | 0.88 | 527.9 | 541.5 |
| XML from PDF | 100 | 0.321 | 0.756 | 2.36 | 2,114.6 | 2,817.9 |
| XML from PDF | 1000 | 1.579 | 6.344 | 4.02 | 14,730.0 | 21,668.6 |
| XML + PDF embedding | 1 | 0.290 | 0.591 | 2.04 | 893.5 | 1,638.9 |
| XML + PDF embedding | 100 | 1.408 | 2.138 | 1.52 | 3,360.5 | 5,411.3 |
| XML + PDF embedding | 1000 | 10.764 | 16.208 | 1.51 | 24,398.9 | 40,442.0 |

| Task, 100 lines | Paniolo 1.6.0, 11 Dec ms | Paniolo 2.0.0, 24 Dec ms | Mustang 2.27.0, 11 Dec ms | Mustang 2.27.0, 24 Dec ms |
| --- | --- | --- | --- | --- |
| CII import | 1.117 | 1.246 | 21.509 | 21.762 |
| CII generation | 0.581 | 0.585 | 1.076 | 1.076 |
| XML validation + XML report | 10.366 | 10.872 | 78.619 | 79.750 |
| XML from PDF | 0.236 | 0.321 | 0.740 | 0.756 |
| XML + PDF embedding | 1.348 | 1.408 | 2.198 | 2.138 |

The full CSV also retains the older 1.5.0 and SNAPSHOT observations. The repeated Mustang version is a dated workstation observation, not a contemporaneous control for the earlier Paniolo run.

### Parallel load and cache

One engine per worker and one total JVM heap. Throughput divides successes by actual measurement duration, including completion of begun work. P95/P99 combine the two histograms (about 2% resolution). Process CPU includes JVM/GC work; allocation covers workers; peak RSS includes warm-up and native memory. Failed phases are recorded rather than silently averaged as zero.

| Flow | Worker | Paniolo ops/s | Mustang ops/s | Paniolo P95 ms | Mustang P95 ms |
| --- | --- | --- | --- | --- | --- |
| Validate | 1 | 585.7 | 136.4 | 6.48 | 17.43 |
| Validate | 4 | 2,159.8 | 495.3 | 7.15 | 20.02 |
| Validate | 8 | 4,133.5 | 831.6 | 7.59 | 23.00 |
| Read, write, validate | 1 | 487.1 | 98.5 | 7.44 | 23.46 |
| Read, write, validate | 4 | 1,830.4 | 351.5 | 8.05 | 25.90 |
| Read, write, validate | 8 | 3,520.4 | 600.0 | 8.38 | 29.75 |

| Configuration | Flow | Paniolo ops/s | Mustang ops/s |
| --- | --- | --- | --- |
| 8 workers, 2048 MiB, one instance per worker | validate | 4,087.3 | 786.4 |
| 8 workers, 2048 MiB, one instance per worker | pipeline | 3,441.0 | 543.4 |
| 8 workers, 512 MiB, shared Paniolo facade | validate | 4,027.5 | n/a |
| 8 workers, 512 MiB, shared Paniolo facade | pipeline | 3,440.6 | n/a |

Separate profiled Paniolo cache/GC diagnostics with eight own instances and 512 MiB:

| Run | Creations initial / warm-up / end | GC pause % | Full GC |
| --- | --- | --- | --- |
| 1 | 0 / 5 / 5 | 3.833 | 0 |
| 2 | 0 / 5 / 5 | 3.669 | 0 |

Cache capacity / concurrent compilation limit: 8 / 1. Warm-up/end counters describe recompilation in this mix; full-GC and JFR data-loss counts are retained in the raw diagnostics. These short intervals establish neither leak freedom nor long-term isolation.

### Fixed XML corpus, fresh PDF extraction and large invoices

The fixed XML manifest contains 2076 files: 2052 invoice candidates and 24 other controls. It is independent of the current extraction successes. Native rule generation, warning policy, decimal/structural limits and PDF ambiguity handling can change acceptance. A higher accepted count is not a correctness ranking; import success is not a full-fidelity claim.

| Observation | Paniolo 2.0.0 | Mustang 2.27.0 |
| --- | --- | --- |
| PDFs with invoice XML | 404 | 408 |
| Order-X XML (separate Paniolo API) | 24 | 24 |
| PDFs extracted by the matching API (of 608) | 428 | 432 |
| Fixed invoice XML candidates | 2052 | 2052 |
| Original valid | 980 | 993 |
| Original API valid=false | 1066 | 1058 |
| No original verdict | 6 | 1 |
| Strict import | 1399 | 1683 |
| Lenient import | 1912 | 2037 |
| CII written | 1654 | 2035 |
| Output valid | 1244 | 786 |
| Timeouts | 0 | 2 |

The counters are native API observations. A post-run pattern-based inspection of available original validation reports found **0 recognized resource-policy refusals**. This does not classify every FATAL as a content error. The unchanged driver does not retain output-validation reports, so unsuccessful output verdicts cannot be fully classified retrospectively. Detailed native findings and diagnostic patterns are retained in the archive's `evidence/native-policy-inventory.json`; the separate default-limit control and five ambiguous-PDF refusals remain distinct.

Compared with 1.6.0, **5 previously accepted PDFs are now refused**, each with the native message that several different invoices make the PDF ambiguous. This explains the invoice-extraction change from 409 to 404; all 24 Order-X controls remain byte-equal to Mustang. Every corresponding XML remains in the fixed workload. Original API verdict changes comprise **6 false-to-true and 3 true-to-false** observations under the new native defaults. The raw original reports retain rule IDs and severity; API `valid=false`, policy refusal and an absent verdict are distinct observations. Written-output validation reports were not archived by the frozen driver, so changed output verdicts retain their flags without an invented rule-level explanation.

Normal-corpus OutOfMemoryError observations (512 MiB / 2 GiB): Paniolo 0 / 0, Mustang 0 / 0. Whole normal-corpus process time, including I/O, rejected inputs and reports: Paniolo 25.9 / 18.3 s; Mustang 69.4 / 64.0 s.

**Comparable large-case runs, with Paniolo's XML limit explicitly raised to 256 MiB:**

| Source MiB / lines | Library | Original s | Strict read s | CII write s | Validate output s | Total s | Result |
| --- | --- | --- | --- | --- | --- | --- | --- |
| 58.29 / 63404 | Mustang | – | – | – | – | 300.525 | timeout: validate |
| 58.29 / 63404 | Paniolo | 8.501 | 0.789 | 0.731 | 9.191 | 20.324 | valid round trip |
| 24.50 / 26813 | Mustang | 189.674 | 6.805 | 0.525 | – | 300.104 | timeout: roundtrip_validate |
| 24.50 / 26813 | Paniolo | 4.238 | 0.405 | 0.318 | 3.864 | 9.665 | valid round trip |

Totals include strict and lenient reading, serialization, hashing and file I/O. The controller polls at 500 ms; OS process wall time is retained separately and native phase times use `System.nanoTime()`. These scopes differ from the earlier short optimization program and instrumented diagnosis. A timeout is an incomplete observation; missing times stay missing. RSS samples from killed processes are lower bounds. The large Paniolo CII output is byte-identical to the 1.6.0 output; SHA-256 `8b2ee7291509ce84eeed5361e9c7e9a2df8f72608e1fdd6dbc928dc0686948ba`.

The separate default-limit check used the unmodified 20971520-byte limit and no XML-size override; its policy results are outside the performance ranking.

| Source MiB | Size-policy refusal | Content verdict observed | STRICT / LENIENT rejected | Policy control passed |
| --- | --- | --- | --- | --- |
| 58.29 | true | false | true / true | true |
| 24.50 | true | false | true / true | true |

Before timing, 21 unchanged helper sources compiled against the new release; the contact-generation/check and F01 controls also exited successfully. Correctness logs record 6/6 XML cross-check passes with Paniolo, 6/6 with Mustang, 12/12 additional Paniolo arithmetic checks and 6/6 PDF/A sample checks. Additional scope includes the 37 Paniolo issue probes, contact JSON controls, 24 Order-X cases (24 byte-equal to current Mustang) and F01 controls. All results and any changed expectations are retained; the historical issue inventory is not a fresh current issue audit.

The full German report, raw data, commands, fixed-input mapping, artifact/driver hashes, default-limit check and repeat helper are stored in `Leistungsvergleich-2026-12-24-2.0.0-2.27.0`. Its completion checks and SHA-256 manifest accompany the archive.

## Release study: Paniolo 1.6.0 and Mustangproject 2.27.0 (11 December 2026)

**Both libraries were measured anew on 11 December 2026, 16:37:01 to 17:20:26 CET**, using the official release CLI JARs as library classpaths. No previous timing result is reused as current. Input bytes, native API tasks and resource limits follow the earlier studies. The historical SNAPSHOT and 1.5.0 results remain below with their own dates.

- Paniolo has a lower mean in **14/15** task/size cells and lower allocated heap in **15/15**.
- At 100 lines, XML validation including an XML report takes **10.366 ms/op** against Mustang **78.619 ms/op**.
- At eight workers and 512 MiB, validation reaches **3,694.7 / 801.8 successes/s** (Paniolo / Mustang). Full repeat status, P95/P99, CPU, allocation and RSS are in the load CSV.
- The 58.29 MiB invoice is **valid in 20.324 s** with Paniolo; the 24.50 MiB invoice is **valid in 9.225 s**. The total-process limit remains 300 s with 12 GiB maximum heap.
- Across the same XML inputs, nine selected Paniolo API observations differ from 1.5.0 in **1 changed value across 1 document**. This compares selected behavior, not all model fields.

Against the 10 December SNAPSHOT (`dda4c4a`), the same selected observations differ in **0 values across 0 documents**. This frozen corpus does not individually test every feature added in 1.6.0.

### Release setup and provenance

Apple M4 Max, 16 cores, 128 GiB, macOS 27.2.1; Temurin 21.0.12.1, JMH 1.37. The workstation was not isolated: one-minute load min/median/max 2.76 / 6.88 / 17.61. The libraries run serially, with engine order reversed for the second repeat. This controls order but does not isolate a causal version effect or guarantee a general speed factor.

The seven native Java drivers retain their method bodies and inputs from the earlier study. For Mustang 2.27.0 only the obsolete `ParseException` is removed from the extraction override's `throws` declaration; the other six files are byte-identical. Each engine has a separate classpath. Paniolo's additional arithmetic check and Mustang's optional arithmetic check are off in timings. Native packaged rule/report scopes differ; rules are not forced to an identical release. Paniolo 1.6.0 adds the optional Factur-X 1.10 / ZUGFeRD 2.6 bundle; this benchmark uses the unchanged default configuration (Factur-X 1.09.2), while Mustang uses its own shipped defaults.

72 new JMH measurement JVMs: 60 for 5 tasks x 3 sizes x 2 engines x 2 repeats, plus 12 for extraction of the same frozen reference PDFs. Each uses 3 warm-up and 5 measurement intervals of 1 s, one worker and 512 MiB heap. Load: 24 unchanged CII files, 1/4/8 workers, 5 s warm-up, 20 s measurement and two JVM repeats. There are 36 load JVMs including 2 GiB and shared-Paniolo-facade variants. Normal corpus: 512 MiB plus 2 GiB controls; very large invoices: 512 MiB initial / 12 GiB maximum heap and a 300-s process limit. Two separate 60-s Paniolo cache/GC diagnostics follow the unprofiled measurements.

Measured CLI SHA-256: Paniolo `19d7cc2efdfa43807af891e7b08955e34982b4f0aecf619e46912937a0204762`, Mustang `731ec37f62048202ca28b0d05c4e66ec96363acd547ae0c39fec1d979a83bb70`. Digests match the official release metadata. Paniolo's release tag identifies `ad843bf231c931c0f603dc09682496de00c917c1`; the published test-evidence metadata identifies release-assets workflow commit `db1809deed784dd5d0fe3922d9ccd48745388f77`. This discrepancy is retained explicitly. Main source files are unchanged between those commits; the pinned asset digests identify the actual binaries used. The successful [release-assets run](https://github.com/NaluKit/paniolo/actions/runs/48811780197) and the published evidence are recorded separately. All **619** inner file hashes were checked and the suite totals recounted: **1,599 tests per Java 21/25 report group, 5 skipped, 0 failures/errors; 49 browser tests**. These are published reports, not a fresh local Maven reactor run, and the differing evidence metadata is not treated as an independent proof of the tag's CI commit.

The new files are [`1.6.0-jmh-results.csv`](performance-comparison/1.6.0-jmh-results.csv), [`1.6.0-load-results.csv`](performance-comparison/1.6.0-load-results.csv), [`1.6.0-large-invoices.csv`](performance-comparison/1.6.0-large-invoices.csv), [`1.6.0-corpus-2gib.csv`](performance-comparison/1.6.0-corpus-2gib.csv), [`1.6.0-release-comparison.csv`](performance-comparison/1.6.0-release-comparison.csv) and [`1.6.0-corpus-changes.csv`](performance-comparison/1.6.0-corpus-changes.csv). Earlier CSVs are preserved.

### Release time and allocation

Smaller is better. M/P = Mustang time / Paniolo time. KiB/op is newly allocated heap, not retained heap or RSS. PDF embedding uses the same prepared PDF/A templates and includes XML generation plus embedding, without layout rendering or file I/O. Extraction uses identical frozen reference PDF bytes; measurements of each library's own output container remain supplementary.

| Task | Lines | Paniolo 1.6.0 ms/op | Mustang 2.27.0 ms/op | M/P | Paniolo KiB/op | Mustang KiB/op |
| --- | --- | --- | --- | --- | --- | --- |
| CII import | 1 | 0.101 | 1.563 | 15.42 | 311.8 | 16,451.3 |
| CII import | 100 | 1.117 | 21.509 | 19.25 | 3,232.1 | 29,136.8 |
| CII import | 1000 | 10.967 | 205.156 | 18.71 | 29,803.8 | 153,129.6 |
| CII generation | 1 | 0.048 | 0.076 | 1.57 | 183.1 | 207.3 |
| CII generation | 100 | 0.581 | 1.076 | 1.85 | 2,145.0 | 3,634.1 |
| CII generation | 1000 | 5.119 | 10.491 | 2.05 | 18,887.2 | 36,063.4 |
| XML validation + XML report | 1 | 0.596 | 6.970 | 11.69 | 1,460.4 | 15,629.4 |
| XML validation + XML report | 100 | 10.366 | 78.619 | 7.58 | 19,012.7 | 205,743.8 |
| XML validation + XML report | 1000 | 94.951 | 993.823 | 10.47 | 174,903.5 | 2,092,803.2 |
| XML from PDF | 1 | 0.162 | 0.158 | 0.97 | 370.1 | 541.4 |
| XML from PDF | 100 | 0.236 | 0.740 | 3.13 | 1,318.3 | 2,817.8 |
| XML from PDF | 1000 | 0.926 | 5.983 | 6.46 | 9,028.2 | 21,668.4 |
| XML + PDF embedding | 1 | 0.287 | 0.599 | 2.09 | 825.2 | 1,638.8 |
| XML + PDF embedding | 100 | 1.348 | 2.198 | 1.63 | 3,236.7 | 5,413.6 |
| XML + PDF embedding | 1000 | 10.504 | 16.778 | 1.60 | 23,965.3 | 40,473.6 |

| Task, 100 lines | Paniolo 1.5.0 (9 Dec) ms | SNAPSHOT dda4c4a (10 Dec) ms | Paniolo 1.6.0 (11 Dec) ms | Mustang 2.27.0 (11 Dec) ms |
| --- | --- | --- | --- | --- |
| CII import | 1.244 | 1.125 | 1.117 | 21.509 |
| CII generation | 0.639 | 0.599 | 0.581 | 1.076 |
| XML validation + XML report | 12.264 | 10.728 | 10.366 | 78.619 |
| XML from PDF | 0.247 | 0.241 | 0.236 | 0.740 |
| XML + PDF embedding | 1.568 | 1.376 | 1.348 | 2.198 |

Historical means are dated observations on the same workstation. Small differences can reflect machine load, CPU placement, JIT or GC; they are not isolated release regressions.

### Release parallel load and cache

One engine per worker and one total JVM heap. Throughput divides successes by the actual elapsed measurement time, including completion of begun work. P95/P99 combine the two histograms (about 2% resolution). Process CPU includes JVM/GC work; allocation covers workers; peak RSS includes warm-up and native memory. Counts of successful/failed repeats and repeat ranges are in the CSV; failed phases are not silently averaged as zero.

| Flow | Worker | Paniolo ops/s | Mustang ops/s | Paniolo P95 ms | Mustang P95 ms |
| --- | --- | --- | --- | --- | --- |
| Validate | 1 | 537.0 | 139.0 | 7.59 | 17.78 |
| Validate | 4 | 1,946.7 | 477.7 | 8.72 | 20.42 |
| Validate | 8 | 3,694.7 | 801.8 | 9.25 | 24.41 |
| Read, write, validate | 1 | 450.9 | 103.4 | 8.89 | 22.55 |
| Read, write, validate | 4 | 1,663.2 | 347.4 | 10.01 | 26.42 |
| Read, write, validate | 8 | 3,189.5 | 522.0 | 10.42 | 36.27 |

| Configuration | Flow | Paniolo ops/s | Mustang ops/s |
| --- | --- | --- | --- |
| 8 workers, 2048 MiB, one instance per worker | validate | 3,682.3 | 820.0 |
| 8 workers, 2048 MiB, one instance per worker | pipeline | 3,194.5 | 578.2 |
| 8 workers, 512 MiB, shared Paniolo facade | validate | 3,708.6 | n/a |
| 8 workers, 512 MiB, shared Paniolo facade | pipeline | 3,157.3 | n/a |

Separate profiled cache/GC diagnostics with eight own Paniolo instances and 512 MiB:

| Run | Creations initial / warm-up / end | GC pause % | Full GC |
| --- | --- | --- | --- |
| 1 | 0 / 5 / 5 | 3.553 | 0 |
| 2 | 0 / 5 / 5 | 3.613 | 0 |

Cache capacity / concurrent compilation limit is 8 / 1. Initial positive creation counts show actual builds; compare warm-up/end counters to detect rebuilding. These short intervals establish neither leak freedom nor long-term isolation. JFR data-loss/full-GC counts are in the raw diagnostic results.

### Release corpus and very large invoices

The frozen source corpus contains 2423 distinct candidates, including 608 PDFs. The combined XML manifest contains 2076 files, including 2052 invoice candidates and 24 non-invoice controls. The input file hashes and the exact manifest are retained. Native rule generation and warning policy affect validity counts; these counts do not rank correctness. Import success does not establish full field fidelity.

| Observation | Paniolo 1.6.0 | Mustang 2.27.0 |
| --- | --- | --- |
| PDFs with invoice XML | 409 | 408 |
| Order-X XML (separate Paniolo API) | 24 | 24 |
| PDFs extracted by the matching API (of 608) | 433 | 432 |
| Invoice XML candidates | 2052 | 2052 |
| Original valid | 977 | 993 |
| Original invalid | 1069 | 1058 |
| No original verdict | 6 | 1 |
| Strict import | 1399 | 1683 |
| Lenient import | 1911 | 2037 |
| CII written | 1653 | 2035 |
| Output valid | 1244 | 786 |
| Timeouts | 0 | 2 |

Normal-corpus OutOfMemoryError observations (512 MiB / 2 GiB): Paniolo 0 / 0, Mustang 0 / 0. Normal corpus process times, including file I/O, rejected inputs and reports: Paniolo 29.4 / 23.0 s; Mustang 68.0 / 64.5 s.

| Source MiB / lines | Library | Original s | Strict read s | CII write s | Validate output s | Total s | Result |
| --- | --- | --- | --- | --- | --- | --- | --- |
| 58.29 / 63404 | Mustang | – | – | – | – | 300.338 | timeout: validate |
| 58.29 / 63404 | Paniolo | 8.362 | 0.762 | 0.719 | 8.990 | 20.324 | valid round trip |
| 24.50 / 26813 | Mustang | 183.085 | 6.722 | 0.540 | – | 300.122 | timeout: roundtrip_validate |
| 24.50 / 26813 | Paniolo | 4.119 | 0.398 | 0.319 | 3.839 | 9.225 | valid round trip |

Whole-process totals include strict and lenient reading, serialization, hashing and file I/O, as in the release study. The controller polls at 500 ms; OS-reported process wall time is retained separately, and native phase times use `System.nanoTime()`. They differ in scope from the earlier short optimization program and instrumented phase diagnosis. A timeout is an incomplete observation, not an invalidity verdict; missing partial times stay missing. RSS samples from killed processes are lower bounds. The large Paniolo CII output is byte-identical to the 1.5.0 output; its SHA-256 is `8b2ee7291509ce84eeed5361e9c7e9a2df8f72608e1fdd6dbc928dc0686948ba`.

Correctness controls outside timings cover both engines' generated sample XMLs, independent Paniolo arithmetic checks of 12 XML/PDF samples, PDF/A on six PDFs, 37 targeted Paniolo issue probes, contact JSON (16 accepted, 4 expected BASIC rejections, 4 negative XSD controls), 24 Order-X byte comparisons and F01 (6 imports, 12 round trips, 3 conflict controls). These checks and any changed behavior are recorded in the complete report; the historical issue inventory is not a new current issue audit.

Full German report, raw data, commands, input manifests, artifact/driver hashes and a repeat helper are stored in `Leistungsvergleich-2026-12-11-1.6.0-2.27.0`. The archive contains its completion checks and SHA-256 manifest. The comparison measures native public API work, not the XSLT engine alone, and is no universal speed or correctness guarantee.

## Historical SNAPSHOT study: 10 December 2026

Paniolo **HEAD-SNAPSHOT** was built from clean commit [`dda4c4a33e18`](https://github.com/NaluKit/paniolo/commit/dda4c4a33e1835f4abff6668d2eebc8df80c18b6) and measured anew on **10 December 2026, 17:00:38 to 17:20:40 CET**. Mustangproject **2.26.0 was not run again**: every Mustang time, allocation, load and corpus result below is retained from the **9 December 2026** main series. The same machine, Java version, seven native Java drivers, input bytes and limits are used. This is a comparison of observations from different dates; ratios do not isolate a causal version effect or simultaneous machine conditions. The [1.5.0 study](#release-150-study-9-december-2026) and its CSVs below remain historical.

The SNAPSHOT includes the [XSLT optimization](#xslt-optimization-on-10-december-2026). It is a local development build, not a published release. CLI SHA-256: `5b7d31e0302f942d1201f3e0af01e08ff96b77c1200b0f7cba74f0c833eeb2b9`. The Maven package build succeeded with unit tests skipped; the fresh correctness controls listed below are separate. The published 1.5.0 CI evidence does not establish a successful CI run for this SNAPSHOT.

- Paniolo has a lower mean in **14/15** task/size cells and lower allocation in **15/15**, compared with the retained Mustang observations.
- At 100 lines, validation including the XML report takes **10.728 ms/op**, against Paniolo 1.5.0's 12.264 ms/op and the retained Mustang 81.507 ms/op.
- With eight separate instances and 512 MiB, validation reaches **3,662.7 successes/s**, P95 **9.43 ms**; read/write/validate reaches **3,107.1/s**. All **20 fresh Paniolo load JVMs** complete without errors. The 16 Mustang load JVMs are retained observations.
- The **58.29 MiB / 63,404-line** invoice completes a valid round trip in **19.834 s**, including both reads and process start-up. Original validation takes 8.516 s, output validation 8.785 s. The **24.50 MiB** invoice completes in **9.653 s**. Both previously used five-minute limits are unchanged; the 1.5.0 main-series timeout remains a timeout, without an invented completion time or exact speed factor.
- Across 2,076 XML inputs, nine selected API observations differ from 1.5.0 in **1 changed value across 1 document**. Missing observations are counted separately; this checks selected behavior, not all model fields.

### SNAPSHOT setup and data

Apple M4 Max, 16 cores, 128 GiB, macOS 27.2.1; Temurin 21.0.12.1, JMH 1.37. The workstation was not isolated: the current run's one-minute system load ranged from 5.45 to 21.71, median 10.55. These host observations belong to the fresh Paniolo run only.

Fresh Paniolo: 30 main JMH JVMs plus 6 for extraction of the shared frozen reference PDFs; 3 warm-up and 5 measurement intervals of 1 s, one worker, two independent JVMs per cell. The 36 Mustang JMH JVM observations are retained. Heap: 512 MiB; 2 GiB corpus/headroom controls; 12 GiB and 300 s per very large document. Load uses the same 24 CII inputs, 1/4/8 workers, 5 s warm-up and 20 s measurement with two repeats. Calls use native Java APIs; optional additional arithmetic checking is off in timing runs. The seven native drivers are byte-identical to the release comparison; only orchestration selects Paniolo and reuses Mustang data.

The dated aggregate files are [`snapshot-jmh-results.csv`](performance-comparison/snapshot-jmh-results.csv), [`snapshot-load-results.csv`](performance-comparison/snapshot-load-results.csv), [`snapshot-large-invoices.csv`](performance-comparison/snapshot-large-invoices.csv), [`snapshot-corpus-2gib.csv`](performance-comparison/snapshot-corpus-2gib.csv) and [`snapshot-release-comparison.csv`](performance-comparison/snapshot-release-comparison.csv). Observation dates and reuse flags are included. Import, report scope and native rule packages differ between libraries. The 12 packaged rule payloads are byte-identical to 1.5.0. The optimization rewrites eligible XPath expressions before compilation; rule-file bytes are unchanged.

One batch-duration anomaly is retained: reference-extraction repeat 1 took 95.037 s for the full three-size batch, repeat 2 took 25.408 s. Both contain all warm-up and measurement intervals and stable per-operation results (one-line fork means 0.168 / 0.165 ms). The extra batch time was not localized by profiling; no observations were discarded or replaced.

### SNAPSHOT time and allocation

Smaller is better. M/P divides the retained Mustang time by the fresh Paniolo time. KiB/op is allocated heap, not retained memory. PDF embedding uses the same prepared PDF/A templates; extraction uses the same frozen reference PDF bytes. It includes no layout rendering or file I/O.

| Task | Lines | Paniolo ms/op | Mustang ms/op | M/P | Paniolo KiB/op | Mustang KiB/op |
| --- | --- | --- | --- | --- | --- | --- |
| CII import | 1 | 0.101 | 1.705 | 16.90 | 311.1 | 16,094.4 |
| CII import | 100 | 1.125 | 22.887 | 20.34 | 3,214.9 | 28,860.1 |
| CII import | 1000 | 11.038 | 215.994 | 19.57 | 29,632.0 | 153,429.4 |
| CII generation | 1 | 0.050 | 0.081 | 1.61 | 183.0 | 205.7 |
| CII generation | 100 | 0.599 | 1.042 | 1.74 | 2,152.1 | 3,590.7 |
| CII generation | 1000 | 5.715 | 10.042 | 1.76 | 18,887.5 | 35,523.3 |
| XML validation + XML report | 1 | 0.619 | 7.436 | 12.00 | 1,458.0 | 14,351.2 |
| XML validation + XML report | 100 | 10.728 | 81.507 | 7.60 | 19,010.8 | 187,712.7 |
| XML validation + XML report | 1000 | 97.791 | 945.544 | 9.67 | 174,926.2 | 1,788,100.6 |
| XML from PDF | 1 | 0.167 | 0.162 | 0.97 | 370.2 | 529.6 |
| XML from PDF | 100 | 0.241 | 0.755 | 3.13 | 1,318.4 | 2,804.2 |
| XML from PDF | 1000 | 0.961 | 6.155 | 6.41 | 9,028.2 | 21,641.0 |
| XML + PDF embedding | 1 | 0.294 | 0.590 | 2.00 | 827.4 | 1,405.3 |
| XML + PDF embedding | 100 | 1.376 | 2.248 | 1.63 | 3,248.0 | 5,129.4 |
| XML + PDF embedding | 1000 | 10.799 | 16.475 | 1.53 | 24,041.0 | 39,729.9 |

| Task, 100 lines | Paniolo 1.5.0, 9 Dec ms/op | Paniolo SNAPSHOT, 10 Dec ms/op | Change % |
| --- | --- | --- | --- |
| CII import | 1.244 | 1.125 | -9.6 |
| CII generation | 0.639 | 0.599 | -6.4 |
| XML validation + XML report | 12.264 | 10.728 | -12.5 |
| XML from PDF | 0.247 | 0.241 | -2.3 |
| XML + PDF embedding | 1.568 | 1.376 | -12.2 |

The release comparison is historical and has no contemporaneous Mustang control run. Short operations remain sensitive to load, JIT and CPU placement. No universal acceleration factor follows.

### SNAPSHOT parallel load and memory

One engine per worker, one 512 MiB heap shared by the JVM. Throughput divides total successes by total actual measured seconds; P95/P99 merge both 2% histograms. Peak RSS includes warm-up and native memory; CPU includes JVM/GC work, allocation covers workers. Repeat ranges, CPU and peak RSS are in the dated CSV.

| Flow | Worker | Paniolo ops/s | Mustang ops/s | Paniolo P95 ms | Mustang P95 ms |
| --- | --- | --- | --- | --- | --- |
| Validate | 1 | 510.7 | 119.8 | 8.05 | 20.42 |
| Validate | 4 | 1,972.2 | 472.2 | 8.55 | 21.25 |
| Validate | 8 | 3,662.7 | 790.7 | 9.43 | 24.90 |
| Read, write, validate | 1 | 432.4 | 91.6 | 9.25 | 24.90 |
| Read, write, validate | 4 | 1,673.7 | 340.6 | 9.82 | 26.42 |
| Read, write, validate | 8 | 3,107.1 | 626.6 | 10.63 | 29.17 |

| Setup | Flow | Paniolo ops/s | Mustang ops/s |
| --- | --- | --- | --- |
| 8 workers, 2048 MiB, one instance per worker | validate | 3,608.4 | 813.9 |
| 8 workers, 2048 MiB, one instance per worker | pipeline | 3,090.7 | 626.1 |
| 8 workers, 512 MiB, shared Paniolo facade | validate | 3,655.9 | n/a |
| 8 workers, 512 MiB, shared Paniolo facade | pipeline | 3,083.9 | n/a |

Two additional 60-s Paniolo cache/GC diagnostics (eight separate instances, 512 MiB) follow the timing measurements:

| Run | Creations initial / after warm-up / after measurement | GC pause % | Full GC |
| --- | --- | --- | --- |
| 1 | 0 / 5 / 5 | 3.665 | 0 |
| 2 | 0 / 5 / 5 | 3.755 | 0 |

Cache capacity / concurrent compilation limit: 8 / 1. No JFR data-loss event or full GC in these two recordings. Unchanged counters after warm-up show no extra compilation in this mix. The profile observations are separate from the unprofiled main measurements. These 20-s and 60-s intervals are not a soak or leak test.

### SNAPSHOT corpus and very large invoices

The same 2,423 distinct source candidates include 608 PDFs and yield 2,076 XML inputs (2,052 invoice candidates and 24 Order-X controls); 2,074 XML inputs are at most 8 MiB. Paniolo uses separate invoice and Order-X extraction APIs. The 24 Order-X outputs match the retained Mustang bytes. Valid/invalid counts reflect native rule policies and do not rank correctness.

| Observation | Paniolo SNAPSHOT, 10 Dec | Mustang 2.26.0, 9 Dec |
| --- | --- | --- |
| Invoice XML candidates | 2052 | 2052 |
| Original valid | 977 | 987 |
| Original invalid | 1069 | 1064 |
| Original without verdict | 6 | 1 |
| Strict import | 1399 | 1681 |
| Lenient import | 1911 | 2034 |
| CII written | 1653 | 2024 |
| Output valid | 1244 | 615 |
| Timeout | 0 | 2 |

For the 58.29 MiB case, the written CII remains byte-identical to the 1.5.0 output (132,803,754 bytes, SHA-256 `8b2ee7291509ce84eeed5361e9c7e9a2df8f72608e1fdd6dbc928dc0686948ba`). The selected API differences are listed in [`snapshot-corpus-changes.csv`](performance-comparison/snapshot-corpus-changes.csv); a newly completed output verdict is distinct from changed output bytes.

No normal-corpus document runs out of memory with 512 MiB or 2 GiB (fresh Paniolo and retained Mustang). Normal-corpus process time is 29.9 s at 512 MiB and 24.9 s at 2 GiB; Mustang's dated times remain 73.3 / 73.9 s. These processes include rejected documents, I/O and report writing.

| MiB / lines | Library | Original s | Strict read s | CII write s | Validate output s | Total s | Result |
| --- | --- | --- | --- | --- | --- | --- | --- |
| 58.29 / – | Mustang | – | – | – | – | 300.285 | timeout: validate |
| 58.29 / 63404 | Paniolo | 8.516 | 0.802 | 0.699 | 8.785 | 19.834 | valid round trip |
| 24.50 / 26813 | Mustang | 187.598 | 6.579 | 0.430 | – | 300.100 | timeout: roundtrip_validate |
| 24.50 / 26813 | Paniolo | 4.201 | 0.417 | 0.306 | 3.878 | 9.653 | valid round trip |

Large-case totals are whole process times and include lenient reading, serialization, hashing and file I/O as in the release study. They differ in scope from the earlier short optimization program, whose three runs and document-period variant remain in the [optimization section](#xslt-optimization-on-10-december-2026). The new measurements are unprofiled and retain the original input bytes and limits. A retained Mustang timeout supplies no invalidity verdict; sampled RSS for killed processes is a lower bound.

Faster validation does not establish lower live memory. Original validation of the 58.29 MiB file allocates 10.46 GiB on the measured main thread over the call (1.5.0: 10.48 GiB). This is cumulative allocation, not peak or retained heap. The measured improvement is principally elapsed/CPU time; memory sizing remains a separate concern.

Fresh Paniolo checks: 37 issue probes; contact JSON controls (16 accepted, 4 expected BASIC rejections, 4 negative XSD controls); 24 Order-X extractions byte-equal to retained Mustang XML; F01 (6 imports, 12 round trips, 3 conflict controls). Paniolo validates the six sample XMLs (three newly generated Paniolo files and three retained Mustang files); 12 XML/PDF sample outputs pass the arithmetic check and six PDFs pass PDF/A. Mustang sample generation and its validator results are dated 9 December, not rerun.

The full German report, raw results, commands, source/build hashes, unchanged input manifests and reproduction helper are stored with the result archive `Leistungsvergleich-2026-12-10-HEAD-SNAPSHOT-dda4c4a`. Its hash manifest and local copy verification accompany the archive. No new Mustang execution or current issue inventory is implied.

## Release 1.5.0 study (9 December 2026)

Measured on **9 December 2026** (Europe/Berlin) with the official release binaries
`paniolo-cli-1.5.0-all.jar` and `Mustang-CLI-2.26.0.jar`. The study calls the Java libraries
directly; it does not start a CLI process per invoice. It repeats the study of 6 December 2026
(Paniolo 1.4.0) on identical input bytes; both libraries were run again. It complements the
[feature comparison](../Comparsion.md), which does not contain performance figures.

This page summarizes the study. The aggregate results of the main series are in
[`performance-comparison/`](performance-comparison/): [`jmh-results.csv`](performance-comparison/jmh-results.csv),
[`load-results.csv`](performance-comparison/load-results.csv),
[`large-invoices.csv`](performance-comparison/large-invoices.csv),
[`corpus-2gib.csv`](performance-comparison/corpus-2gib.csv) and
[`release-comparison.csv`](performance-comparison/release-comparison.csv) (1.4.0 against 1.5.0).

The follow-up investigation covers only the 58.29 MiB invoice. Its
[`recheck results`](performance-comparison/large-invoice-recheck.csv),
[`phase timings`](performance-comparison/large-invoice-phases.csv),
[`validator scopes`](performance-comparison/large-invoice-validation-scopes.csv) and
[`JFR sample summary`](performance-comparison/large-invoice-hotspots.csv) are separate from
the main-series aggregates. See the [phase diagnosis](#phase-diagnosis-on-9-december-2026). The
[`optimization results`](performance-comparison/large-invoice-optimization.csv) of 10 December 2026
belong to the [XSLT optimization](#xslt-optimization-on-10-december-2026), not to the 1.5.0 release.

### Summary

- In **14 of 15** measured task/size combinations Paniolo has a lower mean time, and in **15 of 15** it
  allocates less heap. With 100 lines, CII import takes 1.244 ms (Paniolo) against 22.887 ms
  (Mustang), XML validation including the XML report 12.264 ms against 81.507 ms.
- The exception is XML extraction from a one-line PDF (0.168 ms against 0.162 ms).
- Under parallel load (24 real CII invoices; validate, or read, write and validate again) Paniolo
  reaches 4.0 to 4.9 times the throughput of Mustang at 512 MiB. All 36 load phases
  completed without errors.
- **Eight separate Paniolo instances in one 512 MiB JVM completed both repeats.** Since 1.3.0 the
  compiled packaged rules are shared by all instances of a class loader. Validation reaches
  3,633.6 successes/s with a P95 of 9.43 ms (Mustang: 790.7/s, 24.90 ms). Two separate diagnostic
  runs counted no compilation during the measurement phase. See
  [memory and heap sizing](../README.md#memory-and-heap-sizing).
- **Order-X:** both libraries extract all 24 Order-X documents with byte-identical XML. Paniolo
  uses `extractOrderXml(byte[])`; the invoice method `extractXml(byte[])` rejects them.
- **Memory:** no document of either library ran out of memory in the normal corpus runs with
  512 MiB or 2 GiB heaps.
- **Very large invoices, main series:** Paniolo completed the 24.50 MiB round trip in 56.1 s; the 58.29 MiB
  invoice reached the five-minute limit during output validation. Mustang reached the limit on both.
- **Targeted phase diagnosis:** the same 58.29 MiB invoice completed a valid round trip in
  **296.407 s** with instrumentation. CII validation spent **226.584 s** in its two XSLTs,
  **99.383%** of the validator `check` scope. The measured hot path is repeated XPath child
  traversal; period-pattern predicates R110/R111 are a concrete optimization target.
  Phase timings are complete; JFR covers the first roughly 240 s. Release 1.5.0 applies no
  optimization.
- **XSLT optimization (10 December 2026, not yet released):** with the repeated document-wide paths of
  the Schematron stylesheets evaluated once, the same invoice completes the round trip in
  **18.06 s** (median of three runs, original validation 8.18 s, output validation 8.52 s); the
  results are in the [XSLT optimization](#xslt-optimization-on-10-december-2026). With an invoice
  period and a line period on each of the 63,404 lines, validating the written CII takes
  8.5 to 9.2 s instead of 323.0 s with 1.5.0. These are workstation measurements of a working tree,
  not of a published release.
- In the main-series comparison with 1.4.0, the only difference in nine selected API observations across **2,076** XML
  inputs is the missing output verdict for the 58.29 MiB invoice after the timeout.
- Speed advantages of single tasks are not a general speed guarantee. The figures apply to the
  tasks, sizes and configuration described below.

### Setup

| | |
| --- | --- |
| Hardware | Apple M4 Max, 16 cores, 128 GiB, macOS 27.2.1 (arm64) |
| Java | Temurin 21.0.12.1, JMH 1.37, UTF-8, headless AWT |
| Heap | `-Xms512m -Xmx512m` for corpus, microbenchmark and load runs; additional 2 GiB runs for both libraries; 12 GiB for the two very large invoices |
| Microbenchmarks | 5 functions x 3 sizes (1, 100, 1,000 lines) x 2 libraries x 2 independent JVMs, plus 12 JVMs for extraction from shared PDF references: 72 measurement JVMs; 3 warm-up and 5 measurement intervals of 1 s; heap allocation per operation from the GC profiler |
| Load | 24 CII invoices (2.2 to 69.3 KiB, unchanged selection), 1, 4 and 8 workers, 2 JVM repeats with alternating library order, 5 s warm-up, 20 s measurement |
| Corpus | 2,423 distinct XML and PDF candidates (1,815 XML files and 608 PDFs, unchanged), from public corpora, older originals, local regression inputs and attachments of known Mustang issues |
| Validation | Each library with its own packaged rules; the optional additional arithmetic check is off for both in the timing runs |

The validators are not reconfigured to an identical rule package. The figures compare the native
API task with the rules and pre-checks each library ships, not the XSLT engine alone. The
workstation was not isolated (one-minute load 3.1 to 14.5, median 5.9); the results are
workstation measurements with the stated spread, not a hardware benchmark. The seven native Java
drivers and all benchmark and load input bytes are unchanged from the 1.4.0 study.

### Time and heap allocation

Smaller is better. **Factor M/P = Mustang time / Paniolo time**; above 1 favours Paniolo. KiB/op is
newly allocated heap, not retained memory.

| Task | Lines | Paniolo ms/op | Mustang ms/op | Factor M/P | Paniolo KiB/op | Mustang KiB/op |
| --- | ---: | ---: | ---: | ---: | ---: | ---: |
| CII import | 1 | 0.112 | 1.705 | 15.25 | 311.4 | 16,094.4 |
| CII import | 100 | 1.244 | 22.887 | 18.39 | 3,225.2 | 28,860.1 |
| CII import | 1,000 | 12.377 | 215.994 | 17.45 | 29,632.0 | 153,429.4 |
| CII generation | 1 | 0.053 | 0.081 | 1.51 | 183.1 | 205.7 |
| CII generation | 100 | 0.639 | 1.042 | 1.63 | 2,144.9 | 3,590.7 |
| CII generation | 1,000 | 6.184 | 10.042 | 1.62 | 18,911.2 | 35,523.3 |
| XML validation + XML report | 1 | 0.681 | 7.436 | 10.92 | 1,451.0 | 14,351.2 |
| XML validation + XML report | 100 | 12.264 | 81.507 | 6.65 | 19,149.8 | 187,712.7 |
| XML validation + XML report | 1,000 | 119.320 | 945.544 | 7.92 | 176,655.8 | 1,788,100.6 |
| XML from PDF | 1 | 0.168 | 0.162 | 0.96 | 370.1 | 529.6 |
| XML from PDF | 100 | 0.247 | 0.755 | 3.06 | 1,318.3 | 2,804.2 |
| XML from PDF | 1,000 | 0.987 | 6.155 | 6.24 | 9,028.3 | 21,641.0 |
| XML + PDF embedding | 1 | 0.318 | 0.590 | 1.85 | 827.8 | 1,405.3 |
| XML + PDF embedding | 100 | 1.568 | 2.248 | 1.43 | 3,242.9 | 5,129.4 |
| XML + PDF embedding | 1,000 | 12.669 | 16.475 | 1.30 | 24,216.4 | 39,729.9 |

The PDF tasks use the same prepared PDF/A templates (1, 4 and 31 pages) for both libraries.
The extraction table uses identical frozen reference PDF bytes for both libraries; measurements
of each library's own output container are supplementary.
"XML + PDF embedding" covers XML creation and embedding into an existing template, without layout
rendering or file I/O. The report of Paniolo's validation result is serialized to XML inside the
measurement; the scope of both reports is similar but not identical. Quotients of very short
operations are sensitive to workstation load and JIT effects.

#### Against Paniolo 1.4.0

100 lines, ms per operation. The 1.4.0 values are from 6 December 2026 and were not measured
again; the new study is from 9 December. Mustang was measured in both studies.

| Task | Paniolo 1.4.0 | Paniolo 1.5.0 | Mustang, earlier / now |
| --- | ---: | ---: | ---: |
| CII import | 1.096 | 1.244 | 20.478 / 22.887 |
| CII generation | 0.578 | 0.639 | 0.937 / 1.042 |
| XML validation + XML report | 10.516 | 12.264 | 74.531 / 81.507 |
| XML from PDF | 0.235 | 0.247 | 0.719 / 0.755 |
| XML + PDF embedding | 1.306 | 1.568 | 1.893 / 2.248 |

These historical workstation runs do not isolate a causal release effect. Version 1.5.0 adds
seller representatives and their display in the PDF footer; this benchmark does not render PDF
layouts. The twelve packaged rule payloads are byte-identical to 1.4.0. The complete comparison
is in [`release-comparison.csv`](performance-comparison/release-comparison.csv).

### Parallel load

24 original CII invoices, one 512 MiB heap per JVM shared by all workers, one engine per worker.
A: validate. B: read strictly, write CII, validate the written CII. Throughput in successful
operations per second.

| Flow | Workers | Paniolo ops/s | Mustang ops/s | Paniolo P95 ms | Mustang P95 ms |
| --- | ---: | ---: | ---: | ---: | ---: |
| A: validate | 1 | 481.6 | 119.8 | 8.55 | 20.42 |
| A: validate | 4 | 1,969.5 | 472.2 | 8.55 | 21.25 |
| A: validate | 8 | 3,633.6 | 790.7 | 9.43 | 24.90 |
| B: read, write, validate | 1 | 399.2 | 91.6 | 9.82 | 24.90 |
| B: read, write, validate | 4 | 1,641.2 | 340.6 | 10.01 | 26.42 |
| B: read, write, validate | 8 | 3,090.1 | 626.6 | 10.63 | 29.17 |

With eight separate instances in one 512 MiB JVM, the historical 1.1.0 study lost one measurement
phase to an `OutOfMemoryError` and showed second-long latencies, because every instance compiled
and held its own copy of the rules. Since 1.3.0 the instances share the compiled packaged rules.
Two additional diagnostic runs of 60 s with 1.5.0 read the counters of the shared cache:

| Run | Compilations initial / after warm-up / after measurement | GC pause % | Full GC |
| ---: | --- | ---: | ---: |
| 1 | 0 / 5 / 5 | 3.63 | 0 |
| 2 | 0 / 5 / 5 | 3.54 | 0 |

Neither recording lost JFR data. The cache holds at most eight validators strongly at 512 MiB and
compiles one at a time; rules configured with a custom directory stay with their instance.
Other configurations, each with separately stated total JVM heap and instance setup:

| Setup | Flow | Paniolo ops/s | Mustang ops/s |
| --- | --- | ---: | ---: |
| 8 workers, 2 GiB, one instance per worker | A: validate | 3,598.7 | 813.9 |
| 8 workers, 2 GiB, one instance per worker | B: read, write, validate | 3,091.2 | 626.1 |
| 8 workers, 512 MiB, **one shared Paniolo facade** | A: validate | 3,670.8 | n/a |
| 8 workers, 512 MiB, **one shared Paniolo facade** | B: read, write, validate | 3,105.5 | n/a |

The facade remains thread-safe and can be reused as a singleton. These alternatives describe
this 24-document mix; a larger heap does not imply a higher throughput.
CPU per success, peak RSS and the spread of both repeats are in
[`load-results.csv`](performance-comparison/load-results.csv). This is a time-limited parallel run,
not a soak test.

Throughput uses total successful operations divided by the total actual measurement duration.
P95/P99 use merged histograms with about 2% resolution. Process CPU includes JVM and GC work;
allocation covers the workers. Peak RSS includes warm-up and native memory as well as the heap.

### Corpus runs

Both libraries were run again on the unchanged inputs.

|  | Paniolo 1.5.0 | Mustang 2.26.0 |
| --- | ---: | ---: |
| PDFs where the matching API returns XML (of 608) | 433 | 432 |
| of these, invoice XML | 409 | 408 |
| of these, Order-X XML (separate API) | 24 | 24 |
| Invoice XML candidates validated | 2,046 | 2,051 |
| valid / invalid by each library's own rules | 977 / 1,069 | 987 / 1,064 |
| Original verdict missing | 6 | 1 |
| Strict import succeeded | 1,399 | 1,681 |
| Lenient import succeeded | 1,911 | 2,034 |
| CII output written | 1,653 | 2,024 |
| Written CII valid by the library's own validator | 1,243 | 615 |
| Aborted documents (very large invoices, time limit) | 1 | 2 |

The 24 Order-X documents are eight orders, 14 order responses and two order changes. The
extraction of both libraries is byte-identical; the check covers extraction only, not the full
field fidelity of orders or Order-X performance. A higher number of accepted documents does not
prove higher correctness: rule generations, legacy profiles and the handling of warnings differ.
This study does not arbitrate every individual difference; all differing verdicts are in the raw
data of the study. Compared with 1.4.0 on identical input bytes, nine selected functional features
(original verdict, import flags, warning counts, common core values, output success, exact output
hash and output verdict) differ in 1 value across 1 XML document. Missing observations after
rejection or timeout are tracked separately in the study's raw data. This comparison does not
establish full fidelity of every model field.

The difference is the missing output-validation verdict after the five-minute limit on the
58.29 MiB invoice. Its original validation, import and CII generation succeeded. The timeout
is an incomplete observation and gives no invalidity verdict for the output.

The six generated XMLs passed both validators. Twelve generated XML/PDF outputs passed
Paniolo with the arithmetic check enabled; the six PDFs also passed PDF/A validation. These
correctness controls run outside the timing measurements.

Run time of the full normal corpus (up to 8 MiB):

| Heap | Paniolo | Mustang |
| --- | ---: | ---: |
| 512 MiB | 28.4 s | 73.3 s |
| 2 GiB | 24.8 s | 73.9 s |

The runs contain successful and rejected inputs, file I/O and report writing, so no isolated
speed factor is derived from them. Logger settings are the same for both heap sizes in this
study, as in the historical 1.4.0 corpus runs. With 512 MiB and with 2 GiB no document
of either library ran out of memory
([`corpus-2gib.csv`](performance-comparison/corpus-2gib.csv)).

### Very large invoices

Main series: two public UBL examples, each library with 12 GiB heap and a five-minute limit
per document. The single-case follow-ups below retain their own results and methodology.

| Size / lines | Library | Validation s | Strict read s | CII write s | Validate written s | Total s | Status |
| --- | --- | ---: | ---: | ---: | ---: | ---: | --- |
| 58.29 MiB / 63,404 | Paniolo | 72.94 | 0.82 | 0.71 | – | 300.4 | timeout during validation of the written CII |
| 58.29 MiB / 63,404 | Mustang | – | – | – | – | 300.3 | timeout during original validation |
| 24.50 MiB / 26,813 | Paniolo | 13.73 | 0.39 | 0.36 | 41.05 | 56.1 | valid round trip |
| 24.50 MiB / 26,813 | Mustang | 187.60 | 6.58 | 0.43 | – | 300.1 | timeout during validation of the written CII |

A timeout describes this configuration and gives no completion verdict. It does not show that the
document cannot be processed with other limits. The historical 1.4.0 study completed both Paniolo
round trips (48.7 s and 265.6 s); Mustang timed out on both documents. These workstation runs do
not isolate an effect of the library version. For processes ended by the limit, RSS samples are
lower bounds when no final operating-system measurement is available. Timings, allocations and
RSS are in [`large-invoices.csv`](performance-comparison/large-invoices.csv).

#### Targeted recheck on 9 December 2026

Only the 58.29 MiB case was repeated once with Paniolo 1.5.0, in a cold JVM with the same
512 MiB initial / 12 GiB maximum heap and 300 s total-process limit. The earlier series remains
unchanged. The new process again timed out during output validation; original validation,
both imports and CII generation succeeded. All three runs produced byte-identical CII.

| Observation | Original validation s | Output validation s | Total s | Median 1-min system load | Result |
| --- | ---: | ---: | ---: | ---: | --- |
| 1.4.0, 6 December (historical) | 62.53 | 200.47 | 265.62 | 8.84 | valid round trip |
| 1.5.0, 9 December 14:41 (main series) | 72.94 | – | 300.36 | 3.90 | timeout |
| 1.5.0, 9 December 15:35 (single recheck) | 75.97 | – | 300.25 | 6.96 | timeout |

The faster historical run had a higher median system load, so a simple higher-load explanation
is not established. The new original validation used 75.50 s of main-thread CPU time in 75.97 s
of wall time. CPU frequency, core placement, JIT and GC effects were not separately measured.
The 1.4.0 process had only 34.38 s of reserve: a 12.94% uniform slowdown would cross the limit.
The limit covers the complete process, rather than granting another 300 s to output validation.

The two releases have byte-identical validation classes (23), XML classes (40), core-package
classes (25), Saxon classes (2,730) and rule resources. This case provides no evidence of changed
validation logic in 1.5.0. The precise machine/JVM cause remains open.
[`large-invoice-recheck.csv`](performance-comparison/large-invoice-recheck.csv) contains the
three observations, partial timings, load statistics and input/output hashes.

This recheck initially left XSD, individual XSLTs, document-wide lookups such as `BR-CO-18`,
and the DOM/Saxon/SchXslt trees as profiling candidates. The phase diagnosis below now measures
their time contributions and gives repeated XPath searches priority for elapsed-time work.

#### Phase diagnosis on 9 December 2026

One further run of this same invoice used the official 1.5.0 binary with an external timing agent
and JFR sampling. The heap stayed at 512 MiB initial / 12 GiB maximum. The diagnostic limit was
600 s to allow a previously interrupted phase to finish. The process completed in **296.407 s**
with a valid original and valid, byte-identical CII output. This instrumented run is separate from
the unprofiled main series; profiling overhead was not independently calibrated.

| Phase | Original UBL wall s | UBL main-thread CPU s | Written CII wall s | CII main-thread CPU s |
| --- | ---: | ---: | ---: | ---: |
| XML parsing | 0.251 | 0.232 | 0.379 | 0.379 |
| XSD validation | 0.449 | 0.424 | 0.533 | 0.532 |
| Saxon tree construction | 0.369 | 0.353 | 0.494 | 0.427 |
| EN16931 XSLT | 4.627 | 4.599 | 117.193 | 117.002 |
| XRechnung XSLT | 58.774 | 58.697 | 109.390 | 109.234 |

The two CII XSLTs consumed **226.584 s**, or **99.383%** of the 227.991 s validator `check`
scope. Parsing, XSD and tree construction together consumed 1.405 s. The outer CII validation
API took 228.230 s including profile selection, validator construction and report handling.
The measured time bottleneck is XSLT execution, rather than parsing or XSD.
[`large-invoice-phases.csv`](performance-comparison/large-invoice-phases.csv) contains all
14 phase records, including transformer setup, CPU times and thread allocation.

The validator construction and complete `check` scopes are recorded separately in
[`large-invoice-validation-scopes.csv`](performance-comparison/large-invoice-validation-scopes.csv):

| Scope | Original UBL wall s | UBL main-thread CPU s | Written CII wall s | CII main-thread CPU s |
| --- | ---: | ---: | ---: | ---: |
| Validator construction | 0.643 | 0.614 | 0.213 | 0.202 |
| Complete validator `check` | 64.481 | 64.316 | 227.991 | 227.575 |

In the secured JFR samples, `TinyTree.getNode` and `NamedElementChildIterator.next` account
for 96–99% of leaf frames in the three slow stylesheets. The XRechnung stacks lead through
`BasePatternWithPredicate` and `AncestorQualifiedPattern` during template selection. Both formats
contain 63,404 line periods with start/end dates and no document-level period. The ancestor
predicates of period rules R110/R111 are therefore a concrete target for document-wide caching;
the two rules were not timed individually. EN16931-CII shows child searches during boolean
filter/exists evaluation; BR-CO-18 has not been isolated as its sole cause.

The percentages below count leaf samples in `TinyTree.getNode` or
`NamedElementChildIterator.next`; they are not separately measured method durations.
[`large-invoice-hotspots.csv`](performance-comparison/large-invoice-hotspots.csv) contains the
counts and sampling coverage.

| Stylesheet | Main-thread samples | Child-iteration leaf samples | Leaf-sample share | Sampling coverage |
| --- | ---: | ---: | ---: | --- |
| EN16931-UBL-validation.xsl | 122 | 24 | 19.67% | whole phase |
| XRechnung-UBL-validation.xsl | 2,095 | 2,067 | 98.66% | whole phase |
| EN16931-CII-validation.xsl | 4,192 | 4,031 | 96.16% | whole phase |
| XRechnung-CII-validation.xsl | 1,953 | 1,927 | 98.67% | first roughly 54 of 109 s |

All phase timings are complete. The last secured JFR snapshot covers only the first roughly
240 of 296 s because the final shutdown dump was not written. Sampling claims are limited to
that window; it contains 0.403 s of GC pauses and no full GC or data-loss events. The last roughly
56 s of XRechnung-CII are outside that snapshot. No optimization or further invoice run was
performed. Runtime work should first target repeated XPath searches and period-pattern
predicates; tree/memory construction is secondary for this case's elapsed time.

#### Optimization targets supported by the diagnosis

| Priority | Observed cost and target | Next change to evaluate | Acceptance evidence |
| --- | --- | --- | --- |
| P1 | XRechnung pattern matching scans children while checking ancestor predicates; 63,404 line periods, no document period | Evaluate the R110/R111 document-period predicates once per document | Preserve rule coverage, messages, severities, locations, order and statistics for present, missing and invalid period cases; reduce the affected XSLT CPU and wall times |
| P1 | EN16931-CII takes 117.193 s, with child searches during boolean filter/exists evaluation | Identify and cache document/header invariants; BR-CO-18 remains one candidate | Identify the expressions responsible, preserve positive and negative validation results, then demonstrate lower CPU and wall times |
| P2 | Parsing, XSD and Saxon construction together take 1.405 s for CII | Reduce intermediate trees only for a separately measured memory goal | Preserve validation behavior and demonstrate lower allocation or live heap; measure any runtime effect separately |

These were the candidates for the next implementation when the diagnosis was written. The
[next section](#xslt-optimization-on-10-december-2026) reports the implementation and the
measured effect. Official rule resources and the coverage of the native validation task remain the
reference for equivalence.

#### XSLT optimization on 10 December 2026

The three rows of the table above are addressed in a change that is not part of release 1.5.0.
Before compiling a Schematron stylesheet, Paniolo evaluates paths that start at the document root
once in global variables, instead of once per invoice line, and tests the period predicates of
PEPPOL-EN16931-R110/R111 once per document. For the line period rules R110/R111 itself, the way up
from the line period to the invoice period is replaced by the path below the one transaction (CII)
or document element (UBL), which the document has once. The rules, messages, severities, locations and
their order are unchanged. In the CII syntax the header follows all lines, so every evaluation of
such a path walked over all lines and the time grew with the square of the number of lines; this
is the repeated child search that the phase diagnosis measured.

**Method.** The working tree is the commit of 10 December 2026 with the change applied; the CLI jar
was built from it. Same workstation, Temurin 21.0.12.1, 512 MiB initial and 12 GiB maximum heap, and
the same 58.29 MiB UBL invoice with 63,404 lines as above. A short program calls the library directly: validate the
original, read it, write CII, validate the written CII. The workstation was not isolated: the
one-minute load was 12.1 to 14.0 at the start of the three runs, higher than in the earlier
runs of this page (median 3.90 to 8.84). No JFR or timing agent was attached, which differs from the
phase diagnosis. The written CII has 132,803,749 characters.

| Phase | 1.5.0, 9 December (phase diagnosis, with timing agent) | Working tree, 10 December, median of 3 | Range of the 3 runs |
| --- | ---: | ---: | --- |
| Original validation (UBL) s | 64.481 | 8.178 | 8.053 to 8.185 |
| Strict read s | 0.82 | 0.752 | 0.742 to 0.761 |
| CII write s | 0.71 | 0.627 | 0.579 to 0.703 |
| Validation of the written CII s | 227.991 | 8.515 | 8.426 to 8.645 |
| Whole round trip s | 296.407 | 18.059 | 18.041 to 18.067 |

All three runs reported the original and the written CII as valid. The 1.5.0 column is the
single instrumented run of the phase diagnosis (validator `check` scopes; read and write from
the main series). The original validation of 1.5.0 is the validator `check` scope; the new figure
is the whole `validate` call including parsing, XSD and tree construction, which together took about
1.1 s in the diagnosis. The comparison therefore combines different measuring methods and loads. The
speedup is far larger than the plausible spread of these influences, but the ratio is no precise
factor. The 24.50 MiB invoice was not measured again.

**Invoice with a document period.** The 58.29 MiB invoice has no invoice period, so the period
rules R110/R111 compare nothing in the run above. To measure them, one `BillingSpecifiedPeriod`
from the earliest start to the latest end of the 63,404 line periods (20231222 to 20240125) was
added to the written CII in the position the schema requires; no other byte was changed (SHA-256
`9f33ee68430c1250ae1e9f1a17d6acae7e539b830c8f184b9ce1c13fbc3b5d5b`, 132,804,009 bytes). Every line then
has its period compared with the invoice period. Validation of this file alone takes 1.5.0 longer
than the five-minute limit of the main series, for the validation step only.

| Build | Validation of the CII with a document period s | Result |
| --- | ---: | --- |
| Working tree, 10 December, three runs | 8.526, 8.990, 9.185 | valid |
| Release 1.5.0, one run (one-minute load 13.15 at the start) | 323.023 | valid |

In a separate check of the XRechnung CII stylesheet alone (Saxon without Paniolo, not part of the
table) on the first 16,000 lines of a variant with an invoice period and an extra period on every
line, sharing only the root-relative paths took 14 s and the further step for the way up in R110/R111 took
3 s. This shows the remaining quadratic part that the further step removes.

**Equivalence.** The findings of the SVRL reports (kind, rule identifier and location) of the official
and of the rewritten stylesheets were compared with Saxon alone: on the written CII (XRechnung: one
finding, EN16931: none; identical), on its first 16,000 lines (identical), and on the variant with an
extra period on every line of all 63,404 lines (13,439 findings; identical; this variant is not valid
against the XSD and was used for the XSLT only). The tests of all modules (544 in the module `paniolo`, including the French EXTENDED-CTC-FR examples) and
the 387 checks of the public invoice corpus pass, including the 106 expected rejections. This establishes equal results for
these inputs, not for every possible document.

**Limits of this measurement.** One invoice, one workstation, three runs of the current tree and a
single run of 1.5.0 on the document-period file. The remaining time of about 8 s per validation was
not profiled again. The rewrite assumes what the schema guarantees, that the transaction (CII) or the
document element (UBL) exists once; documents that violate it are rejected by the XSD check before
the Schematron stylesheets run. Path expressions that are not root-relative or not a plain sequence of
element names are left as they are, so other quadratic patterns in future rule releases are not covered.
[`large-invoice-optimization.csv`](performance-comparison/large-invoice-optimization.csv) holds the runs.

##### Loops over the whole document: Factur-X EXTENDED (11 December 2026)

The check of further large cases found one that the optimization above did not reach. A generated invoice with 63,404 lines, an invoice period and a period on every line (written as CII; about 118.3 million characters) was validated through the API under its XRechnung specification identifier and under that of Factur-X EXTENDED (`urn:cen.eu:en16931:2017#conformant#urn:factur-x.eu:1p0:extended`). Under the Factur-X EXTENDED identifier the validation took **237.405 s**; under the XRechnung identifier 8.695 s. The profile of the stylesheet `FACTUR-X_EXTENDED.xslt` pointed to the rule BR-FXEXT-08. Its test is a loop over all lines (`every $item in //ram:IncludedSupplyChainTradeLineItem[…] satisfies … sum(for $child in //…)`) that does not depend on the context, but the rule of every line evaluates it again, so the time grows with the square of the lines.

Paniolo now also moves a whole test or select expression into a global variable if it loops (`for`, `some`, `every`) over a path from the document root and does not depend on the context: no relative path, no `.`, no function that reads the context node or the position, and no variable that is not bound inside the expression. The 16,000-line check with Saxon alone fell from 22 s to 9 s when the loop was moved by hand. The same invoice with 63,404 lines now takes **36.962 s** through Paniolo; with 16,000 lines the API takes 9.595 and 9.724 s (two runs), so the growth is linear in the lines (3.96 times the lines, 3.8 times the time).

| Build | Factur-X EXTENDED, 63,404 lines s | XRechnung identifier, same invoice s |
| --- | ---: | ---: |
| Optimization of 10 December, one run | 237.405 | 8.695 |
| With the shared loops, one run | 36.962 | 8.756 |
| With the shared loops, 16,000 lines, two runs | 9.724, 9.595 | – |

The other Factur-X stylesheets were checked with Saxon alone on the same invoice, after the rewrite: EN16931 and BASIC 27 s, BASIC-WL 15 s for 63,404 lines (wall time in whole seconds). EN16931 takes 7 s for 16,000 lines, so it is linear, and its original stylesheet takes 10 s for 16,000 lines, so it was not quadratic before. The identifier of Factur-X EN16931 is not mapped to its own rule set for XML documents in Paniolo; the figures for EN16931 and BASIC are Saxon-alone figures and not API timings. The 24.50 MiB invoice of the main series was measured again with the same program as above: round trips of 8.399, 8.570 and 8.743 s (original validation 3.9 to 4.2 s, output validation 3.8 s, one-minute load 6.5 to 7.1), in line with the 9.653 s whole-process time of the SNAPSHOT study.

The findings of the official and of the rewritten EXTENDED stylesheet are equal where the rule fires: the French example UC12 (1 finding), `invalidSubInvoiceLineHierarchy.xml` of the corpus (6 findings, BR-FXEXT-08) and a copy of UC12 with the total of a line changed (5 findings, BR-FXEXT-08 and FX-SCH-A-000636). Tests of all modules and the 387 checks of the corpus pass.

A new test, `ValidationScalingTest`, builds an invoice with an invoice period and a period on every line in CII and in UBL and validates 5,000 and 20,000 lines in one JVM. The factor of the times must stay below 5.5 (linear growth gives 4, quadratic growth 16). On the author's workstation it is 3.3 (CII) and 3.9 (UBL); with the sharing of the paths switched off, 11.0 (CII) and 6.7 (UBL), so the test fails without the optimization. It checks the paths of the XRechnung rules, not the Factur-X EXTENDED rule; a growth of another stylesheet is not covered by it.

**Limits.** One generated invoice; one API run per row; the one-minute load of the runs with 63,404 lines was not recorded (11.5 at the 16,000-line runs). The remaining 37 s of the EXTENDED validation were not profiled further (the profile of the 16,000-line run shows 60 million calls of the template for text nodes, which grow linearly, and the shared loop itself). The recognition of expressions that do not depend on the context is deliberately strict; a loop that reads a variable of its rule, such as a local `xsl:variable`, stays in the rule. [`facturx-extended-optimization.csv`](performance-comparison/facturx-extended-optimization.csv) holds the runs.

### Known Mustang issues

The open and closed Mustang issues (783 at the review day of 27 November, 147 open) were indexed,
and 37 targeted Paniolo probes for the issues #1354 to #1359 (UBL party names, VAT and tax
identifiers, payment means, payment text, attachment description, multiple seller identifiers) all
passed again against Paniolo 1.5.0. The probes show how Paniolo behaves for these documents; they
do not claim a separate new reproduction run for each Mustang report. Mustang's CII-to-UBL
conversion of a valid single-reference credit note (#1362) produced a document that an independent
validation did not accept, whereas Paniolo writes UBL credit notes directly. An index entry is not
an individually reproduced or fixed defect.

**Structured due date (F01):** a UBL credit note with only `PaymentTerms/PaymentDueDate` is read
with its due date by Paniolo since 1.1.0; with 1.5.0 again in all three read modes (six imports,
twelve date-preserving round trips, three conflict controls checked). Conflicting dates are
rejected by strict reading and reported as `READ-DUE-DATE` by the lenient modes; the official
warning `UBL-CR-463` stays in the validation report. Mustang 2.26.0 still accepts the document and
reads no due date.

Documented limits, unchanged: Paniolo does not implement VAT category B (Italian split payment),
does not yet select the language of official Schematron messages, and does not claim support for
EN 16931:2026 or XRechnung 4.0.

### Releasing and CI

Paniolo's [release run of 1.5.0](https://github.com/NaluKit/paniolo/actions/runs/48303447453) covers
verify on Java 21 and 25, the invoice corpus, browser tests, security scan (build breaks at CVSS 7,
data at most 14 days old), release dry run, deployment to Maven Central and GitHub Packages, SBOMs,
checksums, provenance and published test evidence (1,327 test cases per Java job including 3
skipped, 0 failures; 48 browser test cases). The 599 files of the published evidence were
hash-checked and the test counts independently recounted. These are published CI results, not
new local module-test runs. The Mustang workflow reviewed in the earlier study of 29 November
builds and tests with one Java version and has no comparable public release job; non-public
Mustang processes are not assessed. A workflow shows traceable steps; it does not prove fewer
production defects. Release immutability is off for both releases.

### Limits of the results

- The figures describe the stated tasks, input sizes, heap sizes and the workstation. They are no
  universal factor and no statement about every profile or document.
- Different rule releases, report scope and warning handling mean that validity counts are not a
  correctness ranking. Whether a document is "readable" is neither "valid" nor "lossless".
- The shared rule cache introduced in 1.3.0 removes the duplicate copies of separate instances.
  It does not remove the memory demand of the active validators; a heap that does not hold the
  rule sets in use still leads to repeated compilation.
- Two load repeats of 20 s and two diagnostic runs of 60 s are no soak test and no isolation or
  leak test.
- The XSLT optimization figures are measurements of a working tree on one invoice. They do not show
  the same factor for every document: invoices with few lines never had the quadratic part.
- For capacity planning, repeat the measurements with the document sizes and profiles of the target
  application. Large documents and unexplained corpus differences deserve their own acceptance
  criteria.
- For the choice between the libraries by functions, Java baseline and migration effort, see the
  [feature comparison](../Comparsion.md).



</details>
