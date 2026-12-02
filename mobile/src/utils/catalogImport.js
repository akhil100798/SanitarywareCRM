/**
 * Helpers for catalog PDF import workflow UI state.
 */

/**
 * Determines whether the PDF Import confirmation CTA should be disabled.
 * Disables when no creatable/updatable SKUs remain or preview explicitly disallows import.
 *
 * @param {object|null|undefined} pdfPreview
 * @returns {boolean}
 */
export const isCatalogPdfImportDisabled = (pdfPreview) => {
  if (!pdfPreview) return false;
  const eligibleCount = (pdfPreview.createCount || 0) + (pdfPreview.updateCount || 0);
  return eligibleCount === 0 || pdfPreview.importAllowed === false;
};
