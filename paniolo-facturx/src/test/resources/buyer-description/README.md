# Buyer description samples

Written for the Paniolo tests of the buyer description (BT-X-334,
`ram:BuyerTradeParty/ram:Description`); the data is fictitious. All files share one invoice and
differ only where named:

- `extended-without-description.xml`: Factur-X EXTENDED, valid, no buyer description.
- `extended-with-description.xml`: as above with the buyer description `BUYER-LEGAL-EXTENDED`; valid.
- `extended-buyer-tax-number-invalid.xml`: as `extended-without-description.xml` with a national tax
  number (FC) of the buyer; invalid on purpose (BR-FXEXT-03, FX-SCH-A-000703).
- `en16931-with-description.xml`: `extended-with-description.xml` with the specification identifier
  (BT-24) of EN 16931; valid with the warning CII-SR-250.
- `xrechnung-with-description.xml`: as above with the identifier of XRechnung 3.0 and the business
  process (BT-23); valid with the warning CII-SR-250.
