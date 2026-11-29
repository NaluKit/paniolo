# Performance comparison: Paniolo 1.3.0 and Mustangproject 2.26.0

Measured on **29 November 2026** (Europe/Berlin) with the official release binaries
`paniolo-cli-1.3.0-all.jar` and `Mustang-CLI-2.26.0.jar`. The study calls the Java libraries
directly; it does not start a CLI process per invoice. It repeats the studies of 27 November
(Paniolo 1.0.1) and 28 November 2026 (Paniolo 1.1.0) on identical input bytes; both libraries were
run again. It complements the [feature comparison](../Comparsion.md), which does not contain
performance figures.

This page summarizes the study. The raw data of the main series are in
[`performance-comparison/`](performance-comparison/): [`jmh-results.csv`](performance-comparison/jmh-results.csv),
[`load-results.csv`](performance-comparison/load-results.csv),
[`large-invoices.csv`](performance-comparison/large-invoices.csv),
[`corpus-2gib.csv`](performance-comparison/corpus-2gib.csv) and
[`release-comparison.csv`](performance-comparison/release-comparison.csv) (1.2.0 against 1.3.0).

## Summary

- In **14 of 15** measured task/size combinations Paniolo needs less time, and in **15 of 15** it
  allocates less heap. With 100 lines, CII import takes 1.121 ms (Paniolo) against 20.770 ms
  (Mustang), XML validation including the XML report 10.297 ms against 73.889 ms.
- The one exception is XML extraction from a one-line PDF (0.166 ms against 0.162 ms).
- Under parallel load (24 real CII invoices; validate, or read, write and validate again) Paniolo
  reaches 3.9 to 5.3 times the throughput of Mustang with the same heap size. All 36 load phases
  completed without errors.
- **Eight separate Paniolo instances with 512 MiB are no longer a critical configuration.** Since
  1.3.0 the compiled packaged rules are shared by all instances of a class loader. Validation reaches
  3,729.6 successes/s with a P95 of 9.25 ms (Mustang: 813.3/s, 23.93 ms). With 1.1.0 the same
  configuration reached 64.8/s with a P95 of 1,050.95 ms and lost one of its phases to an
  `OutOfMemoryError`; with 1.2.0 it reached 82.8/s with a P95 of 735.83 ms. A separate diagnostic run
  counted no compilation during the measurement phase. See
  [memory and heap sizing](../README.md#memory-and-heap-sizing).
- **Order-X:** both libraries extract all 24 Order-X documents of the corpus, with byte-identical
  XML. Paniolo uses `extractOrderXml(byte[])` for this; the invoice method `extractXml(byte[])`
  rejects them on purpose.
- **Memory:** in the full corpus run with a 512 MiB heap, no document of either library ran out of
  memory.
- **Very large invoices:** Paniolo validated, read, wrote and validated again the UBL invoice of
  24.5 MiB in 52.1 s; Mustang exceeded the five-minute limit of this setup. On the invoice of
  58.3 MiB both libraries exceeded the limit; Paniolo validated the original, read and wrote it and
  ran out of time while validating the written CII. With 1.1.0 this document had finished in 269.1 s.
- Compared with 1.2.0, nine selected functional features did not change for any of the 2,076 XML
  documents.
- Speed advantages of single tasks are not a general speed guarantee. The figures apply to the
  tasks, sizes and configuration described below.

## Setup

| | |
| --- | --- |
| Hardware | Apple M4 Max, 16 cores, 128 GiB, macOS 27.2.1 (arm64) |
| Java | Temurin 21.0.12.1, JMH 1.37, UTF-8, headless AWT |
| Heap | `-Xms512m -Xmx512m` for corpus, microbenchmark and load runs; additional 2 GiB runs for both libraries; 12 GiB for the two very large invoices |
| Microbenchmarks | 5 functions x 3 sizes (1, 100, 1,000 lines) x 2 libraries x 2 independent JVMs; 3 warm-up and 5 measurement intervals of 1 s; heap allocation per operation from the GC profiler |
| Load | 24 CII invoices (2.2 to 69.3 KiB, unchanged selection), 1, 4 and 8 workers, 2 JVM repeats with alternating library order, 5 s warm-up, 20 s measurement |
| Corpus | 2,423 distinct XML and PDF candidates (1,815 XML files and 608 PDFs, unchanged), from public corpora, older originals, local regression inputs and attachments of known Mustang issues |
| Validation | Each library with its own packaged rules; the optional additional arithmetic check is off for both in the timing runs |

The validators are not reconfigured to an identical rule package. The figures compare the native
API task with the rules and pre-checks each library ships, not the XSLT engine alone. The
workstation was not isolated (one-minute load 4.2 to 46.9, median 9.8, higher than in the previous
study); the results are repeatable workstation measurements with the stated spread, not a hardware
benchmark.

## Time and heap allocation

Smaller is better. **Factor M/P = Mustang time / Paniolo time**; above 1 favours Paniolo. KiB/op is
newly allocated heap, not retained memory.

| Task | Lines | Paniolo ms/op | Mustang ms/op | Factor M/P | Paniolo KiB/op | Mustang KiB/op |
| --- | ---: | ---: | ---: | ---: | ---: | ---: |
| CII import | 1 | 0.100 | 1.636 | 16.38 | 310.4 | 16,094.5 |
| CII import | 100 | 1.121 | 20.770 | 18.53 | 3,224.2 | 28,860.2 |
| CII import | 1,000 | 10.792 | 198.411 | 18.38 | 29,584.2 | 153,341.8 |
| CII generation | 1 | 0.049 | 0.071 | 1.46 | 183.1 | 205.7 |
| CII generation | 100 | 0.575 | 0.956 | 1.66 | 2,146.2 | 3,590.6 |
| CII generation | 1,000 | 5.425 | 9.266 | 1.71 | 18,910.9 | 35,984.2 |
| XML validation + XML report | 1 | 0.578 | 6.180 | 10.69 | 1,448.7 | 14,350.5 |
| XML validation + XML report | 100 | 10.297 | 73.889 | 7.18 | 19,151.4 | 187,711.6 |
| XML validation + XML report | 1,000 | 108.123 | 867.219 | 8.02 | 176,674.6 | 1,820,571.5 |
| XML from PDF | 1 | 0.166 | 0.162 | 0.98 | 370.2 | 529.6 |
| XML from PDF | 100 | 0.241 | 0.767 | 3.19 | 1,318.4 | 2,804.2 |
| XML from PDF | 1,000 | 0.947 | 6.322 | 6.68 | 9,028.3 | 21,641.1 |
| XML + PDF embedding | 1 | 0.282 | 0.489 | 1.73 | 825.3 | 1,404.7 |
| XML + PDF embedding | 100 | 1.314 | 1.888 | 1.44 | 3,236.7 | 5,128.6 |
| XML + PDF embedding | 1,000 | 10.295 | 14.516 | 1.41 | 24,003.4 | 39,958.2 |

The PDF tasks use the same prepared PDF/A templates (1, 4 and 31 pages) for both libraries.
"XML + PDF embedding" covers XML creation and embedding into an existing template, without layout
rendering or file I/O. The report of Paniolo's validation result is serialized to XML inside the
measurement; the scope of both reports is similar but not identical. Quotients of very short
operations are sensitive to workstation load and JIT effects.

### Against Paniolo 1.2.0

100 lines, ms per operation. The 1.2.0 values are from a study earlier on the same day with the
same inputs and were not measured again; the Mustang values were measured in both studies.

| Task | Paniolo 1.2.0 | Paniolo 1.3.0 | Mustang, earlier / now |
| --- | ---: | ---: | ---: |
| CII import | 1.136 | 1.121 | 21.127 / 20.770 |
| CII generation | 0.592 | 0.575 | 0.966 / 0.956 |
| XML validation + XML report | 10.704 | 10.297 | 75.921 / 73.889 |
| XML from PDF | 0.240 | 0.241 | 0.720 / 0.767 |
| XML + PDF embedding | 1.357 | 1.314 | 2.020 / 1.888 |

The differences are within the range that workstation and JVM effects also produce; they are no
isolated proof of a speed change between the releases. The single-operation figures do not cover
what 1.3.0 changes, the sharing of compiled rules between instances; that shows under parallel load.
The complete table is in [`release-comparison.csv`](performance-comparison/release-comparison.csv).

## Parallel load

24 original CII invoices, 512 MiB heap, one engine per worker. A: validate. B: read strictly, write
CII, validate the written CII. Throughput in successful operations per second.

| Flow | Workers | Paniolo ops/s | Mustang ops/s | Paniolo P95 ms | Mustang P95 ms |
| --- | ---: | ---: | ---: | ---: | ---: |
| A: validate | 1 | 545.7 | 137.9 | 7.44 | 18.14 |
| A: validate | 4 | 1,909.5 | 485.5 | 8.89 | 20.42 |
| A: validate | 8 | 3,729.6 | 813.3 | 9.25 | 23.93 |
| B: read, write, validate | 1 | 454.9 | 105.1 | 8.89 | 22.11 |
| B: read, write, validate | 4 | 1,625.4 | 337.6 | 10.01 | 26.95 |
| B: read, write, validate | 8 | 3,166.4 | 596.8 | 10.42 | 30.96 |

With eight separate Paniolo instances of 512 MiB each, 1.1.0 lost one measurement phase to an
`OutOfMemoryError` and showed second-long latencies, because every instance compiled and held its
own copy of the rules. In 1.3.0 the instances share the compiled packaged rules. Two additional
diagnostic runs of 60 s in this configuration read the counters of the shared cache: five
compilations during warm-up, none during the measurement phase, 3.7 % of the time in GC pauses and
no full GC. The cache holds at most eight validators strongly at 512 MiB and compiles one at a
time; rules configured with a custom directory stay with their instance. Other configurations,
each with separately stated heap and instance setup:

| Setup | Flow | Paniolo ops/s | Mustang ops/s |
| --- | --- | ---: | ---: |
| 8 workers, 2 GiB, one instance per worker | A: validate | 3,603.5 | 829.3 |
| 8 workers, 2 GiB, one instance per worker | B: read, write, validate | 3,155.3 | 613.1 |
| 8 workers, 512 MiB, **one shared Paniolo facade** | A: validate | 3,668.2 | n/a |
| 8 workers, 512 MiB, **one shared Paniolo facade** | B: read, write, validate | 3,113.4 | n/a |

With 1.3.0, separate instances, a shared facade and a larger heap reach the same throughput within
the spread of the repeats. The facade remains thread-safe and can still be reused as a singleton.
CPU per success, peak RSS and the spread of both repeats are in
[`load-results.csv`](performance-comparison/load-results.csv). This is a time-limited parallel run,
not a soak test.

## Corpus runs

Both libraries were run again on the unchanged inputs.

| | Paniolo 1.3.0 | Mustang 2.26.0 |
| --- | ---: | ---: |
| PDFs where the matching API returns XML (of 608) | 433 | 432 |
| of these, invoice XML | 409 | 408 |
| of these, Order-X XML (separate API) | 24 | 24 |
| Invoice XML candidates validated | 2,046 | 2,051 |
| valid / invalid by each library's own rules | 977 / 1,069 | 987 / 1,064 |
| Strict import succeeded | 1,399 | 1,681 |
| Lenient import succeeded | 1,911 | 2,034 |
| CII output written | 1,652 | 2,024 |
| Written CII valid by the library's own validator | 1,242 | 615 |
| Aborted documents (very large invoices, time limit) | 1 | 2 |

The 24 Order-X documents are eight orders, 14 order responses and two order changes. The
extraction of both libraries is byte-identical; the check covers extraction only, not the full
field fidelity of orders or Order-X performance. A higher number of accepted documents does not
prove higher correctness: rule generations, legacy profiles and the handling of warnings differ.
This study does not arbitrate every individual difference; all differing verdicts are in the raw
data of the study. Compared with 1.2.0 on identical input bytes, nine selected functional features
(original verdict, import flags, warning counts, common core values, output success, exact output
hash and output verdict) changed for no document.

Run time of the full normal corpus (up to 8 MiB):

| Heap | Paniolo | Mustang |
| --- | ---: | ---: |
| 512 MiB | 28.4 s | 74.7 s |
| 2 GiB | 25.3 s | 78.7 s |

The runs contain different successful and rejected inputs, file I/O and report writing, and the
2 GiB runs suppress diagnostic logging, so no speed factor is derived from them. With 512 MiB and
with 2 GiB no document of either library ran out of memory
([`corpus-2gib.csv`](performance-comparison/corpus-2gib.csv)).

## Very large invoices

Two public UBL examples, each library with 12 GiB heap and a five-minute limit per document.

| Size / lines | Library | Validation s | Strict read s | CII write s | Validate written s | Total s | Status |
| --- | --- | ---: | ---: | ---: | ---: | ---: | --- |
| 58.29 MiB / 63,404 | Paniolo | 73.14 | 0.76 | 0.72 | - | 300.5 | timeout in the validation of the written CII |
| 58.29 MiB | Mustang | - | - | - | - | 300.4 | timeout during validation |
| 24.50 MiB / 26,813 | Paniolo | 12.99 | 0.38 | 0.36 | 37.77 | 52.1 | valid round trip |
| 24.50 MiB / 26,813 | Mustang | 166.73 | 6.20 | 0.42 | - | 300.3 | timeout in the validation of the written CII |

A timeout describes this configuration and is not a statement that the document cannot be
processed with other limits; it gives no verdict, not an invalid one. With 1.1.0 Paniolo finished
the 58.29 MiB invoice in 269.1 s, of which 204.3 s were the validation of the written CII. This run
had a higher workstation load and stays without a final result; it is no isolated proof of a
slowdown. Peak RSS of Paniolo was 3.0 GiB for the smaller invoice; for runs ended by the limit only
a sampled lower bound is known.

## Known Mustang issues

The open and closed Mustang issues (783 at the review day of 27 November, 147 open) were indexed,
and 37 targeted Paniolo probes for the issues #1354 to #1359 (UBL party names, VAT and tax
identifiers, payment means, payment text, attachment description, multiple seller identifiers) all
passed against Paniolo 1.3.0. The probes show how Paniolo behaves for these documents; they do not
claim a separate new reproduction run for each Mustang report. Mustang's CII-to-UBL conversion of a
valid single-reference credit note (#1362) produced a document that an independent validation did
not accept, whereas Paniolo writes UBL credit notes directly. An index entry is not an individually
reproduced or fixed defect.

**Structured due date (F01):** a UBL credit note with only `PaymentTerms/PaymentDueDate` is read
with its due date by Paniolo since 1.1.0; with 1.3.0 again in all three read modes (six imports,
twelve date-preserving round trips, three conflict controls checked). Conflicting dates are
rejected by strict reading and reported as `READ-DUE-DATE` by the lenient modes; the official
warning `UBL-CR-463` stays in the validation report. Mustang 2.26.0 still accepts the document and
reads no due date.

Documented limits, unchanged: Paniolo does not implement VAT category B (Italian split payment),
does not yet select the language of official Schematron messages, and does not claim support for
EN 16931:2026 or XRechnung 4.0.

## Releasing and CI

For the reviewed workflows, Paniolo's release run of 1.3.0 covers verify on Java 21 and 25, the
invoice corpus, browser tests, security scan (build breaks at CVSS 7, data at most 14 days old),
release dry run, deployment to Maven Central and GitHub Packages, SBOMs, checksums, provenance and
published test evidence (1,303 test cases per Java job including 3 skipped, 0 failures; 44 browser
test cases). The checked-in Mustang workflow builds and tests with one Java version and has no
comparable public release job; non-public Mustang processes are not assessed. A workflow shows
traceable steps; it does not prove fewer production defects. Release immutability is off for both
releases.

## Limits of the results

- The figures describe the stated tasks, input sizes, heap sizes and the workstation. They are no
  universal factor and no statement about every profile or document.
- Different rule releases, report scope and warning handling mean that validity counts are not a
  correctness ranking. Whether a document is "readable" is neither "valid" nor "lossless".
- The shared rule cache of 1.3.0 removes the duplicate copies of separate instances. It does not
  remove the memory demand of the active validators; a heap that does not hold the rule sets in use
  still leads to repeated compilation.
- Two load repeats of 20 s and two diagnostic runs of 60 s are no soak test and no isolation or
  leak test.
- For capacity planning, repeat the measurements with the document sizes and profiles of the target
  application. Large documents and unexplained corpus differences deserve their own acceptance
  criteria.
- For the choice between the libraries by functions, Java baseline and migration effort, see the
  [feature comparison](../Comparsion.md).
