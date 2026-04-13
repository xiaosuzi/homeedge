const crypto = require('crypto');
console.log('crypto.randomBytes type:', typeof crypto.randomBytes);
console.log('crypto.randomBytes:', crypto.randomBytes);

try {
  const result = crypto.randomBytes(8);
  console.log('Success:', result.toString('hex'));
} catch (err) {
  console.error('Error:', err.message);
}

process.exit(0);
