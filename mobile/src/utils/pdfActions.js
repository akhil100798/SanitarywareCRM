import { savePdfWithStorageAccessFramework } from './pdfStorage.js';
import { normalizeIndianWhatsAppDigits } from './quickSale.js';

export const sanitizeDownloadPdfName = (fileName, fallback = 'document.pdf') => {
  const cleaned = String(fileName || fallback)
    .replace(/[^\x20-\x7E]/g, '')
    .replace(/[^a-zA-Z0-9._-]/g, '_');
  if (!cleaned) return fallback;
  return cleaned.toLowerCase().endsWith('.pdf') ? cleaned : `${cleaned}.pdf`;
};

export const persistAndroidPdf = async ({
  pdfBridge,
  fileSystem,
  sourceUri,
  fileName
}) => {
  const safeName = sanitizeDownloadPdfName(fileName);
  if (pdfBridge && typeof pdfBridge.saveToDownloads === 'function') {
    try {
      const savedUri = await pdfBridge.saveToDownloads(sourceUri, safeName);
      return {
        uri: savedUri,
        localUri: sourceUri,
        fileName: safeName,
        locationLabel: `Downloads/SanitarywareCRM/${safeName}`
      };
    } catch {
      // Fall back to SAF folder picker if MediaStore write fails (e.g. legacy external permission denial).
    }
  }

  const safUri = await savePdfWithStorageAccessFramework(fileSystem, sourceUri, safeName);
  return {
    uri: safUri,
    localUri: sourceUri,
    fileName: safeName,
    locationLabel: safeName
  };
};

export const dispatchPdfToWhatsApp = async ({
  pdfBridge,
  localUri,
  phoneNumber,
  caption
}) => {
  if (!pdfBridge || typeof pdfBridge.sharePdfOnWhatsApp !== 'function') {
    throw new Error('Native WhatsApp PDF sharing is unavailable on this build.');
  }
  const digits = normalizeIndianWhatsAppDigits(phoneNumber);
  return pdfBridge.sharePdfOnWhatsApp(localUri, digits, caption || '');
};
