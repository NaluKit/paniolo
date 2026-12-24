# Factur-X 1.10.0 (ZUGFeRD 2.6) examples

One XML example per profile from the official ZUGFeRD 2.6.0 package of FeRD (released 8 December
2026), unchanged, for `FacturX110PackageTest`. The data is fictitious. The examples of MINIMUM and
BASIC WL are marked "no longer supported" by the publisher; they serve as reference documents.

| File           | Profile  | Original                                                      |
|----------------|----------|---------------------------------------------------------------|
| `minimum.xml`  | MINIMUM  | `Beispiele/0. MINIMUM…/MINIMUM_Rechnung/MINIMUM_Rechnung.xml` |
| `basic-wl.xml` | BASIC WL | `Beispiele/1. BASIC-WL…/BASIC-WL_Einfach/BASIC-WL_Einfach.xml` |
| `basic.xml`    | BASIC    | `Beispiele/2. BASIC/B02_Rechnungskorrektur/BASIC_Rechnungskorrektur.xml` |
| `en16931.xml`  | EN 16931 | `Beispiele/3. EN16931/E05_Einfach/E05_01_Einfach.xml`         |
| `extended.xml` | EXTENDED | `Beispiele/4. EXTENDED/X19_Warenrechnung/X19_01_Warenrechnung.xml` |

Package: `ZUGFeRD_2.6.0_DE.zip`, SHA-256
`9d0ef87845a3cf5b710bfb0cbb10406e7412d417e95c05bad3d15cbaf3b8fd9e`.

`upstream-minimum.xml` is a MINIMUM invoice with fictitious data from the test corpus of the Mustang
project (SHA-256 `784cb0e869e2b52bc6ee739c54f03fa83f91393b65e211714bca1503beda41b1`), unchanged.
Valid against the schema, it makes five reports of the 1.10.0 rules fire (`FX-SCH-R-001535`,
`-001540`, `-001581`, `-001569`, `-001568`), each flagged `warning`; `FacturXRuleVersionTest` uses it.
The rules themselves are the default `FacturXRules.bundle()`; `FacturXRules.zugferd25()` gives the previous release for comparison.
