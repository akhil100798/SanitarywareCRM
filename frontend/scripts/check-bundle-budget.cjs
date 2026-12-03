const fs = require('node:fs');
const path = require('node:path');
const zlib = require('node:zlib');

const assetsDirectory = path.join(__dirname, '..', 'dist', 'assets');
const maxJavaScriptBytes = 500 * 1024;
const maxGzipJavaScriptBytes = 150 * 1024;

if (!fs.existsSync(assetsDirectory)) {
  console.error('Bundle budget check failed: Vite assets directory is missing.');
  process.exit(1);
}

const chunks = fs.readdirSync(assetsDirectory)
  .filter((file) => file.endsWith('.js'))
  .map((file) => {
    const buffer = fs.readFileSync(path.join(assetsDirectory, file));
    return {
      file,
      bytes: buffer.length,
      gzipBytes: zlib.gzipSync(buffer).length,
    };
  });

const oversized = chunks.filter((asset) => asset.bytes > maxJavaScriptBytes);
const oversizedGzip = chunks.filter((asset) => asset.gzipBytes > maxGzipJavaScriptBytes);

if (oversized.length > 0 || oversizedGzip.length > 0) {
  if (oversized.length > 0) {
    console.error(`Bundle budget exceeded: JavaScript chunks must be at most ${maxJavaScriptBytes} bytes.`);
    for (const asset of oversized) {
      console.error(`- ${asset.file}: ${asset.bytes} bytes`);
    }
  }
  if (oversizedGzip.length > 0) {
    console.error(`Gzip budget exceeded: JavaScript chunks must be at most ${maxGzipJavaScriptBytes} bytes gzipped.`);
    for (const asset of oversizedGzip) {
      console.error(`- ${asset.file}: ${asset.gzipBytes} bytes gzipped`);
    }
  }
  process.exit(1);
}

console.log(
  `Bundle budget passed: all ${chunks.length} JS chunks are <= ${maxJavaScriptBytes} bytes raw and <= ${maxGzipJavaScriptBytes} bytes gzipped.`
);
