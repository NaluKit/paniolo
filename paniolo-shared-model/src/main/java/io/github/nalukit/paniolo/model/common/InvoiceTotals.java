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
package io.github.nalukit.paniolo.model.common;

import io.github.nalukit.paniolo.model.Invoice;
import io.github.nalukit.paniolo.model.common.validation.ModelChecks;
import io.github.nalukit.paniolo.model.common.validation.ModelException;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * EN 16931 totals of an invoice, calculated with decimal arithmetic or derived from
 * {@link DocumentTotals} for an invoice without lines. Calculated totals include document
 * allowances and charges, EXTENDED logistics service charges, and any permitted stated line
 * and VAT amounts. EXTENDED financial adjustments and XRechnung third party payments affect
 * the amount due only.
 *
 * <p>VAT is grouped by category and rate, additionally by sub-invoice for French multi-vendor
 * invoices. For MINIMUM invoices without a stated line total, line, allowance, and charge totals
 * are null; the rounding adjustment may be null for any invoice.
 *
 * @param lineTotal          sum of invoice line net amounts (BT-106)
 * @param allowanceTotal     sum of document allowances (BT-107)
 * @param chargeTotal        sum of document charges (BT-108)
 * @param taxExclusiveAmount invoice total without VAT (BT-109)
 * @param taxAmount          invoice total tax amount in the invoice currency (BT-110): the VAT and the
 *                           EXTENDED taxes of another type, e.g. the insurance tax AAM
 * @param taxInclusiveAmount invoice total with VAT (BT-112)
 * @param paidAmount         paid amount (BT-113)
 * @param roundingAmount     rounding adjustment (BT-114), or null
 * @param payableAmount      amount due for payment (BT-115), including financial adjustments and third party payments where applicable
 * @param vatBreakdowns      VAT breakdowns by category and rate (BG-23); copied on construction
 */
public record InvoiceTotals(BigDecimal lineTotal, BigDecimal allowanceTotal, BigDecimal chargeTotal, BigDecimal taxExclusiveAmount, BigDecimal taxAmount, BigDecimal taxInclusiveAmount, BigDecimal paidAmount, BigDecimal roundingAmount,
                            BigDecimal payableAmount, List<VatBreakdown> vatBreakdowns) {

  /**
   * Copies the VAT breakdowns.
   */
  public InvoiceTotals {
    vatBreakdowns = List.copyOf(vatBreakdowns);
  }

  /**
   * Totals of an invoice without lines from its stated totals; allowances and charges come from
   * the document level, the amount with VAT and the amount due are derived (BR-CO-15, BR-CO-16).
   * For MINIMUM, which states no line total, the line, allowance, and charge totals are null.
   *
   * @param invoice the invoice with stated totals
   * @return the totals
   */
  public static InvoiceTotals stated(Invoice invoice) {
    var        stated     = invoice.statedTotals();
    BigDecimal allowances = null;
    BigDecimal charges    = null;
    if (stated.lineTotal() != null) {
      allowances = BigDecimal.ZERO;
      charges    = BigDecimal.ZERO;
      for (var adjustment : invoice.adjustments()) {
        if (adjustment.charge()) {
          charges = charges.add(adjustment.amount());
        } else {
          allowances = allowances.add(adjustment.amount());
        }
      }
      allowances = ModelChecks.money(allowances);
      charges    = ModelChecks.money(charges);
    }
    BigDecimal gross = stated.taxBasisTotal()
                             .add(stated.taxTotal());
    BigDecimal rounding = invoice.roundingAmount();
    BigDecimal payable = gross.subtract(invoice.paidAmount())
                              .add(rounding == null ?
                                   BigDecimal.ZERO :
                                   rounding);
    return new InvoiceTotals(stated.lineTotal(),
                             allowances,
                             charges,
                             stated.taxBasisTotal(),
                             stated.taxTotal(),
                             gross,
                             invoice.paidAmount(),
                             rounding,
                             payable,
                             stated.vatBreakdowns());
  }

  /**
   * Totals calculated from the lines, allowances, and charges of an invoice, with the VAT breakdown
   * per category and rate; a French multi-vendor invoice has one per sub-invoice, category, and rate
   * (BR-FR-MV-09, see {@link ProcessControl#isFrenchMultiVendor()}).
   *
   * @param invoice the invoice
   * @return the totals
   */
  public static InvoiceTotals calculate(Invoice invoice) {
    for (var vatAmount : invoice.vatAmounts()) {
      if (!hasAmounts(invoice,
                      vatAmount.tax())) {
        throw ModelException.of("Stated VAT amount {} of category {} has no line, allowance, or charge of that category",
                                vatAmount.amount().toPlainString(),
                                describe(vatAmount.tax()));
      }
    }
    Map<TaxCategory, BigDecimal> bases      = new LinkedHashMap<>();
    BigDecimal                   lines      = BigDecimal.ZERO;
    BigDecimal                   allowances = BigDecimal.ZERO;
    BigDecimal                   charges    = BigDecimal.ZERO;
    for (var line : invoice.lines()) {
      // EXTENDED subtotal and information lines do not count (BR-FXEXT-CO-10), and they give no VAT
      // breakdown either. BR-FXEXT-E-01 and its siblings of Factur-X 1.10.0 (ZUGFeRD 2.6) take only
      // lines of subtype DETAIL, allowances, and charges into account and reject a breakdown that
      // only such a line justifies; the rules of 1.09.2 counted every line and required it.
      if (line.extended() != null &&
          !line.extended()
               .counts()) {
        continue;
      }
      lines = lines.add(line.netAmount());
      bases.merge(line.tax(),
                  line.netAmount(),
                  BigDecimal::add);
    }
    for (var adjustment : invoice.adjustments()) {
      if (adjustment.charge()) {
        charges = charges.add(adjustment.amount());
      } else {
        allowances = allowances.add(adjustment.amount());
      }
      bases.merge(adjustment.tax(),
                  adjustment.charge() ?
                  adjustment.amount() :
                  adjustment.amount()
                            .negate(),
                  BigDecimal::add);
    }
    // EXTENDED logistics service charges count like document level charges.
    if (invoice.extended() != null) {
      for (var service : invoice.extended()
                                .logisticsServiceCharges()) {
        charges = charges.add(service.amount());
        bases.merge(service.tax(),
                    service.amount(),
                    BigDecimal::add);
      }
    }
    // One breakdown per category/rate; reject conflicting exemption descriptions. A French
    // multi-vendor invoice has one breakdown per sub-invoice as well (BR-FR-MV-09).
    boolean    subInvoices = invoice.processControl()
                                    .isFrenchMultiVendor();
    var        groupIds    = new java.util.HashSet<String>();
    var        breakdowns  = new ArrayList<VatBreakdown>();
    BigDecimal tax         = BigDecimal.ZERO;
    for (var entry : bases.entrySet()) {
      TaxCategory category = entry.getKey();
      if (!groupIds.add(category.code()
                                .getCode() + ":" + category.rate() + (subInvoices ?
                                                                       "#" + category.subInvoiceNumber() :
                                                                       ""))) {
        throw new ModelException("Conflicting exemption information for VAT category/rate");
      }
      BigDecimal amount = category.rate() == null ?
                          ModelChecks.money(BigDecimal.ZERO) :
                          ModelChecks.money(entry.getValue()
                                                 .multiply(category.rate())
                                                 .movePointLeft(2));
      BigDecimal stated = stated(invoice,
                                 category);
      if (stated != null) {
        BigDecimal tolerance = roundingTolerance(invoice,
                                                 category);
        if (stated.subtract(amount)
                  .abs()
                  .compareTo(tolerance) > 0) {
          throw ModelException.of("Stated VAT amount {} of category {} differs from {} by more than the rounding of its amounts, {} (0.01 per line, allowance, and charge)",
                                  stated.toPlainString(),
                                  describe(category),
                                  amount.toPlainString(),
                                  tolerance.toPlainString());
        }
        amount = stated;
      }
      breakdowns.add(new VatBreakdown(category,
                                      ModelChecks.money(entry.getValue()),
                                      amount));
      tax = tax.add(amount);
    }
    // Taxes of another type than VAT (e.g. the insurance tax AAM) count on the document level only;
    // the ones a line states describe the line and are never added again.
    if (invoice.extended() != null) {
      for (var other : invoice.extended()
                              .otherTaxes()) {
        tax = tax.add(other.amount());
      }
    }
    BigDecimal net = ModelChecks.money(lines.subtract(allowances)
                                            .add(charges));
    BigDecimal gross    = net.add(tax);
    BigDecimal rounding = invoice.roundingAmount();
    BigDecimal payable = gross.subtract(invoice.paidAmount())
                              .add(rounding == null ?
                                   BigDecimal.ZERO :
                                   rounding);
    // EXTENDED financial adjustments change the amount due only (BR-FXEXT-CO-16).
    if (invoice.extended() != null) {
      for (var adjustment : invoice.extended()
                                   .financialAdjustments()) {
        payable = payable.add(adjustment.amount());
      }
    }
    // XRechnung extension: third party payments are added to the amount due (BR-DEX-09).
    for (var payment : invoice.thirdPartyPayments()) {
      payable = payable.add(payment.amount());
    }
    return new InvoiceTotals(ModelChecks.money(lines),
                             ModelChecks.money(allowances),
                             ModelChecks.money(charges),
                             net,
                             ModelChecks.money(tax),
                             gross,
                             invoice.paidAmount(),
                             rounding,
                             payable,
                             breakdowns);
  }

  /**
   * The rounding tolerance of a stated VAT category tax amount (see {@link VatAmount}): 0.01 per
   * counting invoice line, document allowance, document charge, and EXTENDED logistics service
   * charge of the category, as BR-FXEXT-S-09 allows.
   *
   * @param invoice  the invoice
   * @param category the VAT category of the breakdown
   * @return the tolerance, zero if the category has no amounts
   */
  public static BigDecimal roundingTolerance(Invoice invoice,
                                             TaxCategory category) {
    long count = invoice.lines()
                        .stream()
                        .filter(line -> line.extended() == null || line.extended()
                                                                       .counts())
                        .filter(line -> category.equals(line.tax()))
                        .count() + invoice.adjustments()
                                          .stream()
                                          .filter(adjustment -> category.equals(adjustment.tax()))
                                          .count();
    if (invoice.extended() != null) {
      count += invoice.extended()
                      .logisticsServiceCharges()
                      .stream()
                      .filter(service -> category.equals(service.tax()))
                      .count();
    }
    return new BigDecimal("0.01").multiply(BigDecimal.valueOf(count));
  }

  private static boolean hasAmounts(Invoice invoice,
                                    TaxCategory category) {
    return roundingTolerance(invoice,
                             category).signum() > 0;
  }

  private static BigDecimal stated(Invoice invoice,
                                   TaxCategory category) {
    return invoice.vatAmounts()
                  .stream()
                  .filter(vatAmount -> vatAmount.tax()
                                                .equals(category))
                  .map(VatAmount::amount)
                  .findFirst()
                  .orElse(null);
  }

  private static String describe(TaxCategory category) {
    return category.code()
                   .getCode() + " " + (category.rate() == null ?
                                       "-" :
                                       category.rate()
                                               .toPlainString() + " %") + (category.exemptionReason() == null ?
                                                                           "" :
                                                                           " (" + category.exemptionReason() + ")");
  }
}
