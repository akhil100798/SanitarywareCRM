import test from 'node:test';
import assert from 'node:assert/strict';
import { savePdfWithStorageAccessFramework } from './pdfStorage.js';

test('saves a PDF through Android Storage Access Framework', async () => {
  const calls = [];
  const fs = {
    EncodingType: { Base64: 'base64' },
    StorageAccessFramework: {
      async requestDirectoryPermissionsAsync() { calls.push('permission'); return { granted: true, directoryUri: 'content://folder' }; },
      async createFileAsync(folder, name, mime) { calls.push([folder, name, mime]); return 'content://pdf'; },
      async writeAsStringAsync(uri, content, options) { calls.push([uri, content, options.encoding]); }
    },
    async readAsStringAsync(uri, options) { calls.push([uri, options.encoding]); return 'cGRm'; }
  };
  assert.equal(await savePdfWithStorageAccessFramework(fs, 'file:///cache/a.pdf', 'a.pdf'), 'content://pdf');
  assert.deepEqual(calls, [
    'permission', ['content://folder', 'a.pdf', 'application/pdf'],
    ['file:///cache/a.pdf', 'base64'], ['content://pdf', 'cGRm', 'base64']
  ]);
});

test('reports when the user cancels Android folder selection', async () => {
  const fs = { StorageAccessFramework: { async requestDirectoryPermissionsAsync() { return { granted: false }; } } };
  await assert.rejects(savePdfWithStorageAccessFramework(fs, 'file:///cache/a.pdf', 'a.pdf'), /Choose a folder/);
});
