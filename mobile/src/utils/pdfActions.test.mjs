import test from 'node:test';
import assert from 'node:assert/strict';
import {
  dispatchPdfToWhatsApp,
  persistAndroidPdf,
  sanitizeDownloadPdfName
} from './pdfActions.js';

test('sanitizeDownloadPdfName cleans unsafe chars and ensures .pdf extension', () => {
  assert.equal(sanitizeDownloadPdfName('Invoice #ORD/101'), 'Invoice__ORD_101.pdf');
  assert.equal(sanitizeDownloadPdfName('catalog-2026.PDF'), 'catalog-2026.PDF');
  assert.equal(sanitizeDownloadPdfName(''), 'document.pdf');
});

test('persistAndroidPdf prefers native MediaStore Downloads bridge over SAF', async () => {
  let safCalled = false;
  const pdfBridge = {
    async saveToDownloads(sourceUri, fileName) {
      assert.equal(sourceUri, 'file:///cache/invoice-12.pdf');
      assert.equal(fileName, 'invoice-12.pdf');
      return 'content://media/external/downloads/99';
    }
  };
  const fileSystem = {
    StorageAccessFramework: {
      async requestDirectoryPermissionsAsync() {
        safCalled = true;
        return { granted: false };
      }
    }
  };

  const res = await persistAndroidPdf({
    pdfBridge,
    fileSystem,
    sourceUri: 'file:///cache/invoice-12.pdf',
    fileName: 'invoice-12.pdf'
  });

  assert.equal(safCalled, false);
  assert.equal(res.uri, 'content://media/external/downloads/99');
  assert.equal(res.locationLabel, 'Downloads/SanitarywareCRM/invoice-12.pdf');
});

test('persistAndroidPdf falls back to SAF when native bridge is unavailable or throws', async () => {
  const fileSystem = {
    EncodingType: { Base64: 'base64' },
    StorageAccessFramework: {
      async requestDirectoryPermissionsAsync() {
        return { granted: true, directoryUri: 'content://folder' };
      },
      async createFileAsync(dir, name, mime) {
        assert.equal(dir, 'content://folder');
        assert.equal(name, 'invoice-12.pdf');
        assert.equal(mime, 'application/pdf');
        return 'content://saf/invoice-12.pdf';
      },
      async writeAsStringAsync() {}
    },
    async readAsStringAsync() {
      return 'cGRm';
    }
  };

  const res = await persistAndroidPdf({
    pdfBridge: {
      async saveToDownloads() {
        throw new Error('Legacy permission missing');
      }
    },
    fileSystem,
    sourceUri: 'file:///cache/invoice-12.pdf',
    fileName: 'invoice-12.pdf'
  });

  assert.equal(res.uri, 'content://saf/invoice-12.pdf');
});

test('dispatchPdfToWhatsApp normalizes 10-digit Indian phone and forwards local PDF uri', async () => {
  let captured = null;
  const pdfBridge = {
    async sharePdfOnWhatsApp(uri, digits, caption) {
      captured = { uri, digits, caption };
      return true;
    }
  };

  const ok = await dispatchPdfToWhatsApp({
    pdfBridge,
    localUri: 'file:///cache/invoice-101.pdf',
    phoneNumber: '98765 43210',
    caption: 'GST Invoice #ORD-101'
  });

  assert.equal(ok, true);
  assert.deepEqual(captured, {
    uri: 'file:///cache/invoice-101.pdf',
    digits: '919876543210',
    caption: 'GST Invoice #ORD-101'
  });
});
