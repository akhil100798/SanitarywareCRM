const fs = require('node:fs');
const path = require('node:path');

const assetsDirectory = path.join(__dirname, '..', 'dist', 'assets');
const maxJavaScriptBytes = 500 * 1024;

if (!fs.existsSync(assetsDirectory)) {
  console.error('Bundle budget check failed: Vite assets directory is missing.');
  process.exit(1);
}

const oversized = fs.readdirSync(assetsDirectory)
  .filter((file) => file.endsWith('.js'))
  .map((file) => ({ file, bytes: fs.statSync(path.join(assetsDirectory, file)).size }))
  .filter((asset) => asset.bytes > maxJavaScriptBytes);

if (oversized.length > 0) {
  console.error(`Bundle budget exceeded: JavaScript chunks must be at most ${maxJavaScriptBytes} bytes.`);
  for (const asset of oversized) {
    console.error(`- ${asset.file}: ${asset.bytes} bytes`);
  }
  process.exit(1);
}

console.log(`Bundle budget passed: all JavaScript chunks are at most ${maxJavaScriptBytes} bytes.`);
