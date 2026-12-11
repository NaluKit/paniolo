# Factur-X 1.10.0 (ZUGFeRD 2.6) MINIMUM rules

The official MINIMUM files of Factur-X 1.10.0 / ZUGFeRD 2.6, unchanged, for the tests of the rule
version selection (`FacturXRuleVersionTest`). FeRD publishes its technical artifacts under the
Apache License 2.0. The files come from the directories `schema/ZF_260/MINIMUM` and `xslt/ZF_260`
of the Mustang 2.27.0 command line JAR; only the folder layout was adapted to the one of the
official package. Not included: the profiles BASIC WL, BASIC, EN 16931 and EXTENDED.

| File                                                 | SHA-256                                                            |
|------------------------------------------------------|--------------------------------------------------------------------|
| `schema/MINIMUM/Factur-X_MINIMUM.xsd` and its three imported schemas | see the files                                      |
| `schematron/FACTUR-X_MINIMUM.xslt`                   | `3c12764cc6b934ed4d1dfa3276bf9cbd7def58ea9727347b50b8c727139f06bc` |
| `schematron/FACTUR-X_MINIMUM_codedb.xml`             | `e72aa72b4ffaa968032e7d23153780da1c50872f7d643f84f53458d506367853` |
| `upstream-minimum.xml`                               | `784cb0e869e2b52bc6ee739c54f03fa83f91393b65e211714bca1503beda41b1` |

`upstream-minimum.xml` is a MINIMUM invoice with fictitious data. Valid against the schema, it makes
five reports of the 1.10.0 rules fire (`FX-SCH-R-001535`, `-001540`, `-001581`, `-001569`,
`-001568`), each flagged `warning`.
