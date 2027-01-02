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
package io.github.nalukit.paniolo.xml;

import java.util.Objects;

/**
 * A deviation or conversion reported while reading an invoice. Amount deviations accepted in
 * {@link ReadMode#LENIENT} and {@link ReadMode#LENIENT_KEEP_LINES} produce warnings; conversions
 * and values the model does not keep can produce warnings in any mode, e.g. {@link #IDENTIFIER} or {@link #SPECIFICATION_VERSION}.
 * These warnings describe the import and are separate from XML validation findings.
 *
 * @param code    warning identifier, e.g. {@link #LINE_NET_PRICE}
 * @param lineId  identifier of the affected line (BT-126), or null for the document level
 * @param message description of the deviation, conversion, or value not kept
 */
public record ReadWarning(String code, String lineId, String message) {
  /**
   * The net price of a line was recalculated from its stated net amount (BT-131). The price
   * discount (BT-147) follows the new net price; stated parts of the old discount (EXTENDED gross
   * price adjustments) no longer add up and are dropped.
   */
  public static final String LINE_NET_PRICE = "READ-LINE-NET-PRICE";
  /**
   * The stated total VAT amount (BT-110) differs from the calculated one.
   */
  public static final String TAX_TOTAL      = "READ-TAX-TOTAL";
  /**
   * The stated amount due for payment (BT-115) differs from the calculated one.
   */
  public static final String PAYABLE_AMOUNT = "READ-PAYABLE-AMOUNT";
  /**
   * An allowance stated a reason code (BT-98 / BT-140) outside UNTDID 5189; it was dropped and the
   * reason text kept.
   */
  public static final String REASON_CODE    = "READ-REASON-CODE";
  /**
   * An allowance or charge stated a percentage (BT-94 / BT-101 / BT-138 / BT-143) without its base
   * amount; the percentage was dropped and the amount kept. The message names the percentage.
   */
  public static final String PERCENTAGE     = "READ-PERCENTAGE";
  /**
   * A payment terms line (BT-20) starts like an XRechnung cash discount but cannot be read as one,
   * e.g. with empty values or zero days; it was kept as text. The message names the line.
   *
   * <p>Also given for a cash discount of a ZUGFeRD 1.0 document, unless it is read into EXTENDED,
   * whose base date is not the issue date, from which the period of the model counts, or whose amount
   * is not the percentage of its base amount: the date or amount was not kept, and the message names it.
   *
   * <p>A period of a structured cash discount or late payment penalty (EXTENDED, ZUGFeRD 1.0) in another
   * unit than days or weeks, e.g. a month, is not converted. The period was not kept, and for a ZUGFeRD
   * 1.0 document not read into EXTENDED the whole cash discount; strict reading rejects the document
   * instead.
   */
  public static final String CASH_DISCOUNT  = "READ-CASH-DISCOUNT";
  /**
   * The document states more identifiers than the model keeps for a business term with one
   * identifier, e.g. the deliver-to location (BT-71), VAT identifier or tax number of a party.
   * A payee identifier with the reserved scheme {@code SEPA} is also reported. The message names
   * the location and identifier not kept; repeated identical values and empty repetitions are not
   * reported by the CII and ZUGFeRD 1.0 readers.
   */
  public static final String IDENTIFIER     = "READ-IDENTIFIER";
  /**
   * A further payment means block states another payment means, text, card, or mandate than the
   * first one; the model keeps one payment instruction (BG-16), so the block was not merged. The
   * message names its values.
   *
   * <p>Also given for a UBL document whose payment means blocks state different payment references
   * (BT-83): the first one is kept, and the message names both. Strict reading rejects the document
   * instead.
   */
  public static final String PAYMENT_MEANS  = "READ-PAYMENT-MEANS";
  /**
   * A ZUGFeRD 1.0 line carried a text only, without item and quantity; the model has no such line,
   * so the text became an invoice note (BG-1). The message names the position and the text.
   */
  public static final String TEXT_LINE      = "READ-TEXT-LINE";
  /**
   * The document states EN 16931:2026 (e.g. XRechnung 4.0) in its specification identifier
   * (BT-24), which Paniolo does not support yet; it was read with the business terms of
   * EN 16931:2017, and terms new in EN 16931:2026 were not read.
   */
  public static final String SPECIFICATION_VERSION = "READ-SPECIFICATION-VERSION";
  /**
   * The document states a tax of a type the model does not keep (tax type code other than
   * {@code VAT} and {@code AAM}); the insurance tax {@code AAM} of Factur-X EXTENDED is read, see
   * {@code OtherTax}. The tax was not read: the calculated totals lack its amount, and a normalized export would drop
   * it and change the amount due. The message names the tax type, its location, and its amounts.
   */
  public static final String OTHER_TAX      = "READ-OTHER-TAX";
  /**
   * A ZUGFeRD 1.0 document states no VAT category code where the model needs one, and the document
   * leaves no doubt about it: a VAT block with a rate above zero is the standard rate (S), and a line,
   * allowance, charge, or logistics service charge without a VAT block belongs to the only VAT
   * breakdown of the document. The message names the element and the category taken. A VAT block with
   * rate zero, or several breakdowns to choose from, is not guessed but rejected with the location.
   */
  public static final String TAX_CATEGORY   = "READ-TAX-CATEGORY";
  /**
   * A VAT category that has no rate other than zero (Z, E, AE, K, G) states another rate or none,
   * e.g. an exempt breakdown (E) with 19 percent and a VAT amount of zero, which EN 16931 does not
   * forbid for the VAT breakdown (BG-23). The model keeps the rate zero of the category; the message
   * names the location and the stated rate. Strict reading rejects the document instead.
   */
  public static final String TAX_RATE       = "READ-TAX-RATE";
  /**
   * An invoicing period (BG-14, BG-26) states a date that is no calendar date, e.g. {@code 20139102},
   * or an end date before its start date. The period was not read; the message names the location
   * and the reason. Strict reading rejects the document instead.
   */
  public static final String PERIOD         = "READ-PERIOD";
  /**
   * A UBL document states the due date (BT-9) in more than one place with different dates: the
   * {@code DueDate} of the document header, the {@code PaymentDueDate} of the payment terms, or the
   * date in the text of the payment terms that Paniolo writes for credit notes. The model keeps one
   * due date: the header date before the structured {@code PaymentDueDate} before the text date. The
   * message names the location and both dates. Strict reading rejects the document instead.
   *
   * <p>The same applies to a ZUGFeRD 1.0 document with several payment terms that state different due
   * dates, unless it is read into EXTENDED, which keeps them all; the first date is kept. A date until
   * which a cash discount of such a document applies is reported in all modes if it differs from the
   * due date, as the cash discount of the model keeps its period in days only.
   */
  public static final String DUE_DATE       = "READ-DUE-DATE";
  /**
   * In a Factur-X EXTENDED document, a line, allowance, or charge states another VAT exemption reason
   * or code (BT-X-96, BT-X-97) than the VAT breakdown (BG-23) of its category and rate, or a further
   * breakdown repeats category and rate with another exemption reason. The model keeps one breakdown
   * per category and rate (per sub-invoice for French multi-vendor invoices), so the text of the
   * (first) breakdown is kept. The message names the location, the stated and the kept value.
   */
  public static final String TAX_EXEMPTION  = "READ-TAX-EXEMPTION";

  /**
   * A line states a price discount (BT-147) but no gross price (BT-148). The net price is the one
   * stated, so the gross price was derived as net price plus discount; the original document keeps
   * its form, a normalized export states the derived gross price. The message names both values.
   */
  public static final String GROSS_PRICE    = "READ-GROSS-PRICE";
  /**
   * A line states an allowance or charge on the gross price (EXTENDED) with an amount below zero,
   * which the model does not keep: the sign does not say whether an allowance or a charge was meant.
   * All gross price adjustments of the line were dropped; the gross and net price were kept. The
   * message names the line and the amount.
   */
  public static final String GROSS_PRICE_ADJUSTMENT = "READ-GROSS-PRICE-ADJUSTMENT";
  /**
   * The stated line net amount (BT-131) has the opposite sign of quantity x net price, e.g. a returned
   * quantity stated with a positive quantity and a positive price. Outside the profiles that allow a
   * negative net price (BR-27) the quantity (BT-129) took the sign of the amount, so that quantity x
   * net price explains it; the original document keeps its form. The message names both quantities.
   */
  public static final String LINE_QUANTITY  = "READ-LINE-QUANTITY";
  /**
   * The document states a total of allowances (BT-107) or charges (BT-108) that the allowances and
   * charges the document lists do not explain, for example the total alone of a ZUGFeRD 1.0 BASIC
   * invoice, which has no allowance or charge elements. The model has no allowance or charge to hold
   * it and does not invent one with an amount, sign and reason of its own, so the totals of the model
   * (and of an invoice written from it) differ from the stated ones: the message names both values.
   */
  public static final String ALLOWANCE_CHARGE_TOTAL = "READ-ALLOWANCE-CHARGE-TOTAL";

  /**
   * Creates the warning.
   *
   * @throws NullPointerException if code or message is null
   */
  public ReadWarning {
    Objects.requireNonNull(code,
                           "code");
    Objects.requireNonNull(message,
                           "message");
  }
}
