const crypto = require('crypto');

// Test the exact line from security.js
const testId = crypto.randomBytes(8).toString('hex');
console.log('Test ID:', testId);

// Check if randomBytes is a function
console.log('crypto.randomBytes is function:', typeof crypto.randomBytes === 'function');

// Test calling it
try {
  const result = crypto.randomBytes(8);
  console.log('crypto.randomBytes(8) works:', result.toString('hex'));
} catch (err) {
  console.error('crypto.randomBytes(8) failed:', err.message);
  console.error('crypto object:', crypto);
}

process.exit(0);
