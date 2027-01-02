/*
 * Drishti Elements
 *
 * Copyright (c) 2026 Ashutosh Sinha <ajsinha@gmail.com>.
 * All rights reserved.
 *
 * PROPRIETARY.
 *
 * This file is the proprietary property of Ashutosh Sinha.
 * Copying, use, modification or distribution of this file, via any medium,
 * is not permitted except with the express prior written permission of the
 * copyright holder.
 *
 * See the LICENSE file in the root of this repository.
 */
/* drishti-math-finance: risk maths in the browser, for previews and what-if. Every official figure (stored, exported, reported, used for a
   limit) is the server's; a figure computed here is a preview, and a page that shows one labels it "Preview" in words. The definitions are
   those of the server's risk maths (VarMath, ParametricForms): a P&L vector has gains positive, and value at risk and expected shortfall come
   back as positive losses. Checked against shared test vectors written from the server's implementation. */
export {
  RANK_RULES, tailRank, historicalVar, expectedShortfall, normalPortfolioVar, componentNormalVar, studentTVar, studentTExpectedShortfall,
  cornishFisherVar, yearFraction
} from './drishti_math-finance.js';
